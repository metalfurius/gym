#!/usr/bin/env python3
"""Manual-only, no-app/no-account disposable-emulator Doze venue diagnostic.

Uses one actual force-idle attempt and independent DeviceIdle / PowerManager
readback. Only fixed positive facts are emitted. Never claims alarm delivery.
"""
import argparse
import importlib.util
import json
import re
import subprocess
import sys
import os
import signal
import time
from pathlib import Path

spec = importlib.util.spec_from_file_location('policy', Path(__file__).with_name('doze-policy-preflight.py'))
policy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(policy)
require = policy.require
Rejected = policy.Rejected


def flag(raw, name):
    occurrences = re.findall(r'^[ \t]*' + re.escape(name) + r'\s*=.*$', policy.text(raw), re.M)
    require(len(occurrences) == 1, 'state-field-not-unique')
    return policy.one_matches(r'^  ' + re.escape(name) + r'=(true|false)$', raw,
                              'unsupported-state-format') == 'true'


def power(raw):
    raw = policy.text(raw)
    wake = policy.one_matches(r'^  mWakefulness=(Awake|Asleep|Dreaming|Dozing)$', raw,
                              'power-wakefulness-not-unique')
    return {'idle': flag(raw, 'mDeviceIdleMode'), 'powered': flag(raw, 'mIsPowered'),
            'wakefulness': wake}


def battery(raw):
    raw = policy.text(raw)
    require(raw.lstrip().startswith('Current Battery Service state:'), 'battery-header')
    # Only begin from real/default battery updates. Do not silently erase an
    # existing synthetic override. AOSP prints this exact marker when stopped.
    stopped = len(re.findall(r'^  \(UPDATES STOPPED -- use \'reset\' to restart\)$', raw, re.M))
    require(raw.count('UPDATES STOPPED') == stopped, 'unsupported-battery-override')
    require(stopped <= 1, 'ambiguous-battery-override')
    out = {'updatesStopped': stopped == 1}
    for key in ('AC', 'USB', 'Wireless', 'Dock'):
        out[key] = policy.one_matches(r'^  ' + key + r' powered: (true|false)$', raw,
                                      'battery-power-field-not-unique') == 'true'
    return out


def no_upcoming_wake(alarm):
    raw = policy.text(alarm)
    require(raw.startswith('Current Alarm Manager state:\n'), 'unsupported-alarm-header')
    # A fixture-free venue has no reason to force around anybody's pending alarm.
    require(not re.search(r'\bNext wake from idle:', raw), 'foreign-next-wake-present')
    require(not re.search(r'\bIdling until:', raw), 'prior-idle-alarm-present')


def observed_idle(idle, power_state, deep_readback):
    return (idle['deepEnabled'] and idle['deepState'] == 'IDLE' and idle['forceIdle']
            and not idle['screenOn'] and not idle['charging'] and deep_readback == 'IDLE'
            and power_state['idle'] and not power_state['powered']
            and power_state['wakefulness'] in ('Asleep', 'Dozing'))


class Adb:
    # Exact command allowlist for the disposable device. No shell interpolation.
    READS = {('dumpsys', 'deviceidle'), ('dumpsys', 'power'), ('dumpsys', 'battery'),
             ('dumpsys', 'alarm'), ('cmd', 'deviceidle', 'get', 'deep')}
    MUTATIONS = {('input', 'keyevent', 'KEYCODE_SLEEP'), ('input', 'keyevent', 'KEYCODE_WAKEUP'),
                 ('dumpsys', 'battery', 'unplug'), ('dumpsys', 'battery', 'reset'),
                 ('cmd', 'deviceidle', 'force-idle', 'deep'), ('cmd', 'deviceidle', 'unforce')}

    def __init__(self, serial, reader=policy.run_readonly):
        self.serial = serial
        self.reader = reader
        self.plan = policy.collect(serial, 3600, reader)
        self.prefix = ['adb', '-s', serial, 'shell']

    def read(self, *args):
        require(tuple(args) in self.READS, 'unapproved-read')
        return self.reader(self.prefix + list(args))

    def act(self, *args):
        require(tuple(args) in self.MUTATIONS, 'unapproved-device-action')
        # run_readonly validates bounded command and stderr; despite its name
        # no assumptions about side-effects arise here, only our fixed allowlist.
        return self.reader(self.prefix + list(args)).strip()

    def snapshot(self):
        return (policy.idle_snapshot(self.read('dumpsys', 'deviceidle')),
                power(self.read('dumpsys', 'power')), battery(self.read('dumpsys', 'battery')),
                self.read('cmd', 'deviceidle', 'get', 'deep').strip())


class VenueAdb(Adb):
    """Fixture-free venue uses observation, never alarm duration admission.

    The alarm Device continues to use Adb with its original strict plan.
    Inherit only the same fixed command allowlists and state reads here.
    """
    def __init__(self, serial, reader=policy.run_readonly):
        self.serial = serial
        self.reader = reader
        self.inspection = policy.collect_inspection(serial, reader)
        self.prefix = ['adb', '-s', serial, 'shell']


def await_stable(adb, predicate, budget=20, sleeper=time.sleep, clock=time.monotonic, samples=None):
    end = clock() + budget
    first = None
    while clock() < end:
        sample = adb.snapshot()
        now = clock()
        require(now < end, 'state-observation-deadline')
        if predicate(sample):
            if samples is not None:samples.append((now,sample))
            first = now if first is None else first
            if now - first >= .5:
                return first, now
        else:
            first = None
            if samples is not None:samples.clear()
        sleeper(.1)
    raise Rejected('state-observation-timeout')


def fixed_snapshot(sample):
    return {'deviceIdle':sample[0],'power':sample[1],'battery':sample[2],'cmdDeep':sample[3]}


def replay(receipt):
    def decode(s):
        require(type(s) is dict and set(s)=={'deviceIdle','power','battery','cmdDeep'},'venue-replay-schema')
        i,p,b,c=s['deviceIdle'],s['power'],s['battery'],s['cmdDeep']
        require(set(i)=={'deepEnabled','lightEnabled','forceIdle','screenOn','charging','deepState','lightState'} and
                all(type(i[k]) is bool for k in ('deepEnabled','lightEnabled','forceIdle','screenOn','charging')) and
                i['deepState'] in policy.STATES and i['lightState'] in policy.LIGHT_STATES and c==i['deepState'] and
                set(p)=={'idle','powered','wakefulness'} and type(p['idle']) is bool and type(p['powered']) is bool and
                p['wakefulness'] in ('Awake','Asleep','Dreaming','Dozing') and set(b)=={'updatesStopped','AC','USB','Wireless','Dock'} and
                all(type(v) is bool for v in b.values()),'venue-replay-state')
        return i,p,b,c
    before=decode(receipt['before']);restored=decode(receipt['restored']);i,p,b,c=before
    require(before==restored and i['deepEnabled'] and not i['forceIdle'] and i['screenOn'] and i['charging'] and
            c=='ACTIVE' and not p['idle'] and p['wakefulness']=='Awake' and p['powered'] and
            not b['updatesStopped'] and any(b[k] for k in ('AC','USB','Wireless','Dock')) and
            receipt['forceResult']=='acknowledged' and receipt['forceAttempted'] is True and
            receipt['restorationVerified'] is True,'venue-replay-admission')
    samples=receipt['idleSamples']
    require(type(samples) is list and 2<=len(samples)<=100,'venue-replay-samples')
    for row in samples:
        require(type(row) is dict and set(row)=={'relativeMs','snapshot'} and type(row['relativeMs']) is int and row['relativeMs']>=0,
                'venue-replay-sample')
        ii,pp,bb,cc=decode(row['snapshot'])
        require(observed_idle(ii,pp,cc) and bb['updatesStopped'] and not any(bb[k] for k in ('AC','USB','Wireless','Dock')),
                'venue-replay-not-idle')
    stamps=[x['relativeMs'] for x in samples]
    require(stamps==sorted(stamps) and stamps[0]==0 and stamps[-1]>=500 and
            receipt['stableIdleMs']==stamps[-1],'venue-replay-stability')
    return True


def empty_receipt():
    # Receipt has no arbitrary strings, packages, serial, fixture IDs or dumps.
    return {'schemaVersion': 2, 'kind': 'local-doze-venue-only', 'preflightPassed': False,
            'forceAttempted': False, 'forceAcknowledged': False, 'deepIdleObserved': False,
            'stableIdleMs': None, 'restorationVerified': False, 'alarmDeliveryProven': False,
            'appOrFixtureAccessed': False, 'failure': None, 'before':None,'restored':None,
            'idleSamples':[],'forceResult':'not-attempted','policyInspection':None}


def replay_venue_report(receipt):
    """Standalone venue receipt; the alarm's nested state replay is unchanged."""
    require(type(receipt) is dict and set(receipt)==set(empty_receipt()) and
            type(receipt['schemaVersion']) is int and receipt['schemaVersion']==2 and
            receipt['kind']=='local-doze-venue-only' and receipt['failure'] is None and
            all(receipt[k] is True for k in ('preflightPassed','forceAttempted',
                'forceAcknowledged','deepIdleObserved','restorationVerified')) and
            all(receipt[k] is False for k in ('alarmDeliveryProven','appOrFixtureAccessed')) and
            type(receipt['stableIdleMs']) is int, 'venue-report-schema')
    policy.replay_inspection(receipt['policyInspection'])
    try:
        return replay(receipt)
    except (KeyError, TypeError, AttributeError):
        raise Rejected('venue-report-state-schema') from None


def run(adb, sleeper=time.sleep, clock=time.monotonic):
    receipt = empty_receipt()
    mutations = []
    before = None
    try:
        inspection = getattr(adb, 'inspection', None)
        policy.replay_inspection(inspection)
        # Keep valid numeric policy evidence even if later venue admission fails.
        receipt['policyInspection'] = inspection
        before = adb.snapshot()
        receipt['before']=fixed_snapshot(before)
        idle, pwr, bat, state = before
        require(idle['deepEnabled'] and not idle['forceIdle'] and idle['screenOn']
                and idle['charging'] and idle['deepState'] == 'ACTIVE' and state == 'ACTIVE'
                and not pwr['idle'] and pwr['wakefulness'] == 'Awake' and pwr['powered']
                and not bat['updatesStopped'] and any(bat[x] for x in ('AC', 'USB', 'Wireless', 'Dock')),
                'initial-device-not-disposable-ready')
        no_upcoming_wake(adb.read('dumpsys', 'alarm'))
        receipt['preflightPassed'] = True
        mutations.append('screen')  # treat uncertain mutation as requiring restore
        adb.act('input', 'keyevent', 'KEYCODE_SLEEP')
        mutations.append('battery')
        adb.act('dumpsys', 'battery', 'unplug')
        await_stable(adb, lambda x: (not x[0]['screenOn'] and not x[0]['charging']
                     and not x[1]['powered'] and x[1]['wakefulness'] in ('Asleep', 'Dozing')
                     and x[2]['updatesStopped'] and not any(x[2][k] for k in ('AC','USB','Wireless','Dock'))),
                     sleeper=sleeper, clock=clock)
        no_upcoming_wake(adb.read('dumpsys', 'alarm'))
        mutations.append('idle')
        receipt['forceAttempted'] = True
        receipt['forceResult']='not-acknowledged'
        require(adb.act('cmd', 'deviceidle', 'force-idle', 'deep') == 'Now forced in to deep idle mode',
                'force-idle-not-acknowledged')
        receipt['forceAcknowledged'] = True
        receipt['forceResult']='acknowledged'
        samples=[]
        first, last = await_stable(adb, lambda x: observed_idle(x[0], x[1], x[3]) and x[2]['updatesStopped'],
                                   sleeper=sleeper, clock=clock, samples=samples)
        receipt['idleSamples']=[{'relativeMs':round((at-first)*1000),'snapshot':fixed_snapshot(x)} for at,x in samples]
        receipt['deepIdleObserved'] = True
        receipt['stableIdleMs'] = round((last-first)*1000)
    except Rejected as e:
        receipt['failure'] = str(e)
    finally:
        if mutations:
            errors = False
            for key, command in [('idle', ('cmd','deviceidle','unforce')),
                                 ('battery', ('dumpsys','battery','reset')),
                                 ('screen', ('input','keyevent','KEYCODE_WAKEUP'))]:
                if key in mutations:
                    try:
                        adb.act(*command)
                    except Rejected:
                        errors = True
            try:
                def restored(s):
                    # exact original tracked state, including prior power rails,
                    # force, screen, charging, actual idle and battery override.
                    return s == before
                restored_samples=[]
                await_stable(adb, restored, sleeper=sleeper, clock=clock, samples=restored_samples)
                receipt['restored']=fixed_snapshot(restored_samples[-1][1])
                receipt['restorationVerified'] = not errors
            except Rejected:
                pass
        if mutations and not receipt['restorationVerified']:
            receipt['failure'] = 'restoration-unverified'
    if receipt['failure'] is None:
        try:replay_venue_report(receipt)
        except Rejected as e:receipt['failure']=str(e)
    return receipt


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial', required=True)
    args = p.parse_args()
    def interrupted(signum, frame):
        raise Rejected('interrupted')
    signal.signal(signal.SIGTERM, interrupted)
    signal.signal(signal.SIGINT, interrupted)
    try:
        require(os.environ.get('GYM_LOCAL_DOZE_VENUE') == 'disposable-api36-only',
                'explicit-disposable-venue-opt-in-required')
        adb = VenueAdb(args.serial)
        report = run(adb)
    except Rejected as e:
        report = empty_receipt()
        report['failure'] = str(e)
    print(json.dumps(report, sort_keys=True, indent=2))
    if report['failure'] or not (report['deepIdleObserved'] and report['restorationVerified']):
        raise SystemExit(1)


if __name__ == '__main__':
    main()
