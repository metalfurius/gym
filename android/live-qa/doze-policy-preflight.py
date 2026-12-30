#!/usr/bin/env python3
"""Read-only local-API36 policy planner, NOT Doze or alarm-delivery acceptance.

Supported text is pinned to Android 16 AOSP, not a guessed device transcript.
Only policy values and current idle flags are parsed; Alarm/notification identities
and IDLE -> prewake -> delivery are deliberately NOT inferred by this tool.
See DOZE-PLAN.md. --collect requires exactly one disposable emulator and issues
read-only adb commands only. Unknown/duplicate formats fail closed.
"""
import argparse
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

MAX_BYTES = 4 * 1024 * 1024
MAX_POLICY_MS = 86_400_000
MARGIN_MS = 180_000
SETUP_RESERVE_MS = 600_000
STATES = {'ACTIVE', 'INACTIVE', 'IDLE_PENDING', 'SENSING', 'LOCATING', 'IDLE',
          'IDLE_MAINTENANCE', 'QUICK_DOZE_DELAY'}
LIGHT_STATES = {'ACTIVE', 'INACTIVE', 'IDLE', 'WAITING_FOR_NETWORK',
                'IDLE_MAINTENANCE', 'OVERRIDE'}
# Pinned primary-source identities; literals are Android diagnostic field names.
SOURCE = {
    'tag': 'android-16.0.0_r1',
    'deviceIdleController': '41fd4a29cfd1af59c127ad918cf3a7a5b7bd918b',
    'alarmManagerService': '44e4999ccf44dd1e7a4bcaf72cf43ca44134a29e',
    'timeUtils': 'bff8db13ad142afaaf3c1debc2b34ca16fac96b1',
}

class Rejected(ValueError):
    """Fixed reason; never echo raw dumpsys, command stderr, serial or paths."""


def require(condition, reason):
    if not condition:
        raise Rejected(reason)


def text(raw):
    require(type(raw) is str and 0 < len(raw.encode('utf-8')) <= MAX_BYTES,
            'invalid-text-size')
    require(not any(ord(c) < 32 and c not in '\n\r\t' for c in raw),
            'control-character')
    return raw.replace('\r\n', '\n').replace('\r', '\n')


def one_matches(pattern, raw, reason):
    rows = re.findall(pattern, raw, re.MULTILINE)
    require(len(rows) == 1, reason)
    return rows[0]


def duration(raw):
    """Nonnegative canonical TimeUtils.formatDuration(value, pw), fieldLen=0.

    Positive output includes '+' and a final 'ms'. Once a larger unit is
    printed, all smaller units appear, including zero components. Raw numeric
    milliseconds, negative values, padded/duplicate/out-of-order units and
    alternative human-readable formats are not accepted as equivalent.
    """
    require(type(raw) is str and len(raw) <= 64, 'invalid-duration-type')
    if raw == '0':
        return 0
    match = re.fullmatch(r'\+(?:([0-9]+)d)?(?:([0-9]+)h)?(?:([0-9]+)m)?(?:([0-9]+)s)?([0-9]+)ms', raw)
    require(match is not None, 'invalid-duration-format')
    groups = match.groups()
    amounts = [int(v) if v is not None else 0 for v in groups]
    require(amounts[1] < 24 and amounts[2] < 60 and amounts[3] < 60 and amounts[4] < 1000,
            'invalid-duration-unit-range')
    value = sum(a * unit for a, unit in zip(amounts, [86400000, 3600000, 60000, 1000, 1]))
    require(0 < value <= MAX_POLICY_MS, 'invalid-duration-range')
    # Re-render pinned TimeUtils spelling to reject aliases such as '+0h1m0s0ms'.
    remainder = value
    rendered = '+'
    started = False
    for divisor, suffix in [(86400000, 'd'), (3600000, 'h'), (60000, 'm'), (1000, 's')]:
        amount, remainder = divmod(remainder, divisor)
        if amount or started:
            rendered += str(amount) + suffix
            started = True
    rendered += str(remainder) + 'ms'
    require(rendered == raw, 'noncanonical-duration')
    return value


def settings(raw):
    """Both pinned services emit one two-space Settings section, four-space keys."""
    lines = text(raw).splitlines()
    headers = [i for i, line in enumerate(lines) if line == '  Settings:']
    require(len(headers) == 1, 'settings-section-not-unique')
    result = []
    for line in lines[headers[0] + 1:]:
        if line.strip() and not line.startswith('    '):
            break
        result.append(line)
    require(result, 'empty-settings-section')
    return '\n'.join(result)


def policy_value(raw, key):
    section = settings(raw)
    # Any malformed or duplicate occurrence of this exact key is rejected.
    appearances = re.findall(r'^\s*' + re.escape(key) + r'\s*=.*$', text(raw), re.MULTILINE)
    require(len(appearances) == 1, 'policy-key-not-unique')
    value = one_matches(r'^    ' + re.escape(key) + r'=([^\n]+)$', section,
                        'unsupported-policy-line')
    return duration(value)


def idle_snapshot(raw):
    raw = text(raw)
    for key in ('mLightEnabled', 'mDeepEnabled', 'mForceIdle', 'mScreenOn', 'mCharging', 'mState', 'mLightState'):
        require(len(re.findall(r'(?:^|[ \t])' + key + r'\s*=', raw, re.MULTILINE)) == 1,
                'idle-field-not-unique')
    light, deep = one_matches(r'^  mLightEnabled=(true|false)  mDeepEnabled=(true|false)$',
                             raw, 'enabled-line-not-unique')
    force = one_matches(r'^  mForceIdle=(true|false)$', raw, 'force-idle-line-not-unique')
    screen = one_matches(r'^  mScreenOn=(true|false)$', raw, 'screen-line-not-unique')
    charging = one_matches(r'^  mCharging=(true|false)$', raw, 'charging-line-not-unique')
    state, light_state = one_matches(r'^  mState=([A-Z_]+) mLightState=([A-Z_]+)$',
                                    raw, 'state-line-not-unique')
    require(state in STATES and light_state in LIGHT_STATES, 'unknown-idle-state')
    return {'lightEnabled': light == 'true', 'deepEnabled': deep == 'true',
            'forceIdle': force == 'true', 'screenOn': screen == 'true',
            'charging': charging == 'true', 'deepState': state, 'lightState': light_state}


def policy_facts(deviceidle, alarm):
    """Same strict canonical read-only parsing for venue inspection and planning."""
    idle_hash = hashlib.sha256(text(deviceidle).encode()).hexdigest()
    alarm_hash = hashlib.sha256(text(alarm).encode()).hexdigest()
    deviceidle, alarm = text(deviceidle), text(alarm)
    require(alarm.startswith('Current Alarm Manager state:\n'), 'unsupported-alarm-header')
    observed = idle_snapshot(deviceidle)
    require(observed['deepEnabled'], 'deep-idle-disabled')
    horizon = policy_value(deviceidle, 'min_time_to_alarm')
    fuzz_min = policy_value(alarm, 'min_device_idle_fuzz')
    fuzz_max = policy_value(alarm, 'max_device_idle_fuzz')
    require(fuzz_min <= fuzz_max, 'invalid-fuzz-order')
    return {'policy': {'horizonMs': horizon, 'minimumFuzzMs': fuzz_min, 'maximumFuzzMs': fuzz_max},
            'observedIdle': observed, 'normalizedDeviceIdleDumpSha256': idle_hash,
            'normalizedAlarmDumpSha256': alarm_hash}


def observation_fields(facts, device):
    if device is not None:
        require(type(device) is dict and set(device) == {'emulator', 'api'}
                and type(device['emulator']) is bool and device['emulator'] is True
                and type(device['api']) is int and device['api'] == 36,
                'unsupported-device')
    return {
        'schemaVersion': 1,
        'provenance': 'read-only-emulator' if device is not None else 'offline-unattested-input',
        'source': SOURCE.copy(),
        'emulatorVerified': device is not None, 'api': 36 if device is not None else None,
        **facts,
        # Even an input that says IDLE does not establish PowerManager agreement,
        # duration, generation, same pending alarm, prewake, delivery or cleanup.
        'actualDozeProven': False, 'alarmDeliveryProven': False,
        'appOrFixtureAccessed': False, 'deviceMutated': False,
    }


def inspect_policy(deviceidle, alarm, device=None):
    """Policy observation only: not a proposed duration or alarm admission."""
    return dict(observation_fields(policy_facts(deviceidle, alarm), device),
                kind='local-doze-policy-inspection', alarmBudgetEvaluated=False, alarmBudgetAdmitted=False)


def replay_inspection(receipt):
    """Independently validate a closed redacted, actual-emulator observation."""
    keys = {'schemaVersion','kind','provenance','source','emulatorVerified','api',
            'policy','observedIdle','normalizedDeviceIdleDumpSha256','normalizedAlarmDumpSha256',
            'actualDozeProven','alarmDeliveryProven','appOrFixtureAccessed','deviceMutated',
            'alarmBudgetEvaluated','alarmBudgetAdmitted'}
    require(type(receipt) is dict and set(receipt)==keys and
            type(receipt['schemaVersion']) is int and receipt['schemaVersion']==1 and
            receipt['kind']=='local-doze-policy-inspection' and receipt['provenance']=='read-only-emulator' and
            receipt['source']==SOURCE and receipt['emulatorVerified'] is True and
            type(receipt['api']) is int and receipt['api']==36 and
            all(receipt[k] is False for k in ('actualDozeProven','alarmDeliveryProven',
                'appOrFixtureAccessed','deviceMutated','alarmBudgetEvaluated','alarmBudgetAdmitted')),
            'venue-policy-inspection-schema')
    numbers = receipt['policy']
    require(type(numbers) is dict and set(numbers)=={'horizonMs','minimumFuzzMs','maximumFuzzMs'} and
            all(type(v) is int and 0<=v<=MAX_POLICY_MS for v in numbers.values()) and
            numbers['minimumFuzzMs']<=numbers['maximumFuzzMs'],'venue-policy-inspection-values')
    idle = receipt['observedIdle']
    require(type(idle) is dict and set(idle)=={'lightEnabled','deepEnabled','forceIdle','screenOn',
            'charging','deepState','lightState'} and idle['deepEnabled'] is True and
            all(type(idle[k]) is bool for k in ('lightEnabled','forceIdle','screenOn','charging')) and
            type(idle['deepState']) is str and idle['deepState'] in STATES and
            type(idle['lightState']) is str and idle['lightState'] in LIGHT_STATES,
            'venue-policy-inspection-idle')
    require(all(type(receipt[k]) is str and re.fullmatch(r'[0-9a-f]{64}',receipt[k]) is not None
                for k in ('normalizedDeviceIdleDumpSha256','normalizedAlarmDumpSha256')),
            'venue-policy-inspection-hashes')
    return True


def plan(deviceidle, alarm, budget_seconds=3600, device=None):
    require(type(budget_seconds) is int and 900 <= budget_seconds <= 3600,
            'unsupported-budget')
    facts = policy_facts(deviceidle, alarm)
    numbers = facts['policy']
    # Unchanged alarm admission. Venue inspection cannot substitute for a plan.
    duration_seconds = (max(numbers['horizonMs'], numbers['maximumFuzzMs']) + MARGIN_MS + 999) // 1000
    require(1 <= duration_seconds <= 86400, 'unsupported-rest-duration')
    require(duration_seconds * 1000 + SETUP_RESERVE_MS <= budget_seconds * 1000,
            'policy-exceeds-job-budget')
    return dict(observation_fields(facts, device), kind='local-doze-policy-plan',
                proposedRestSeconds=duration_seconds, setupReserveMs=SETUP_RESERVE_MS,
                jobBudgetSeconds=budget_seconds)


def read_file(path):
    try:
        with open(path, 'rb') as handle:
            data = handle.read(MAX_BYTES + 1)
        require(len(data) <= MAX_BYTES, 'invalid-text-size')
        return data.decode('utf-8')
    except (OSError, UnicodeError):
        raise Rejected('input-unreadable') from None


def run_readonly(argv):
    """No shell; fixed allowlist constructed by collect, no echo of failures."""
    try:
        result = subprocess.run(argv, check=False, capture_output=True, timeout=20)
    except (OSError, subprocess.SubprocessError):
        raise Rejected('adb-read-failed') from None
    require(result.returncode == 0 and not result.stderr.strip(), 'adb-read-failed')
    require(len(result.stdout) <= MAX_BYTES, 'invalid-text-size')
    try:
        return result.stdout.decode('utf-8')
    except UnicodeError:
        raise Rejected('adb-read-not-text') from None


def collect_snapshots(serial, reader):
    require(type(serial) is str and re.fullmatch(r'emulator-[0-9]+', serial) is not None,
            'not-disposable-emulator')
    # A successful adb lookup, not empty output/error as absence.
    devices = text(reader(['adb', 'devices'])).splitlines()
    devices = [line.strip() for line in devices if line.strip()]
    require(len(devices) == 2 and devices[0] == 'List of devices attached'
            and re.fullmatch(re.escape(serial) + r'\s+device', devices[1]) is not None,
            'device-inventory-not-exact')
    base = ['adb', '-s', serial]
    require(reader(base + ['get-serialno']).strip() == serial, 'device-identity-changed')
    require(reader(base + ['shell', 'getprop', 'ro.kernel.qemu']).strip() == '1',
            'not-disposable-emulator')
    require(reader(base + ['shell', 'getprop', 'ro.build.version.sdk']).strip() == '36',
            'unsupported-device')
    idle = reader(base + ['shell', 'dumpsys', 'deviceidle'])
    alarm = reader(base + ['shell', 'dumpsys', 'alarm'])
    # Reprove selection/SDK/qemu after both snapshots. No claims of a single
    # atomic policy snapshot or of unchanged runtime during the read interval.
    require(reader(base + ['get-serialno']).strip() == serial, 'device-identity-changed')
    require(reader(base + ['shell', 'getprop', 'ro.kernel.qemu']).strip() == '1',
            'not-disposable-emulator')
    require(reader(base + ['shell', 'getprop', 'ro.build.version.sdk']).strip() == '36',
            'unsupported-device')
    return idle, alarm


def collect(serial, budget_seconds, reader=run_readonly):
    idle, alarm = collect_snapshots(serial, reader)
    return plan(idle, alarm, budget_seconds, {'emulator': True, 'api': 36})


def collect_inspection(serial, reader=run_readonly):
    idle, alarm = collect_snapshots(serial, reader)
    return inspect_policy(idle, alarm, {'emulator': True, 'api': 36})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument('--policy-files', nargs=2, metavar=('DEVICEIDLE', 'ALARM'))
    source.add_argument('--collect', metavar='EMULATOR_SERIAL')
    parser.add_argument('--budget-seconds', type=int, default=3600)
    args = parser.parse_args()
    try:
        result = (plan(*(read_file(p) for p in args.policy_files), args.budget_seconds)
                  if args.policy_files else collect(args.collect, args.budget_seconds))
    except Rejected as failure:
        raise SystemExit('Doze policy preflight rejected: ' + str(failure)) from None
    print(json.dumps(result, sort_keys=True, indent=2))


if __name__ == '__main__':
    main()
