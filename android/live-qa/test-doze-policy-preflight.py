#!/usr/bin/env python3
"""Synthetic pinned-format contract tests; never a transcript or device proof."""
import copy
import importlib.util
import json
import subprocess
from unittest.mock import patch
import sys
import unittest
from pathlib import Path

path = Path(__file__).with_name('doze-policy-preflight.py')
spec = importlib.util.spec_from_file_location('doze_policy_preflight', path)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

IDLE = '''  Settings:
    flex_time_short=+1m0s0ms
    min_time_to_alarm=+30m0s0ms

  Idling history:
  mLightEnabled=true  mDeepEnabled=true
  mForceIdle=false
  mScreenOn=true
  mCharging=true
  mState=ACTIVE mLightState=ACTIVE
'''
ALARM = '''Current Alarm Manager state:
  Settings:
    version=1
    min_device_idle_fuzz=+2m0s0ms
    max_device_idle_fuzz=+15m0s0ms

  Feature Flags:
    other_flag=true
'''


class Contract(unittest.TestCase):
    def reject(self, call):
        with self.assertRaises(module.Rejected):
            call()

    def test_pinned_duration_spelling(self):
        for raw, expected in [('0', 0), ('+1ms', 1), ('+999ms', 999),
                              ('+1s0ms', 1000), ('+1s1ms', 1001),
                              ('+30m0s0ms', 1800000), ('+1h0m0s0ms', 3600000),
                              ('+1d0h0m0s0ms', 86400000)]:
            with self.subTest(raw=raw):
                self.assertEqual(module.duration(raw), expected)
        for raw in ['', None, 1, True, 1.0, '1800000', '30m', '+30m', '-1ms',
                    '+0ms', '+1000ms', '+60s0ms', '+24h0m0s0ms', '+1m60s0ms',
                    '+1m0ms', '+01ms', '+0h1m0s0ms', '+1s+1ms', '+1ms1s',
                    '+1d1ms', ' +1ms', '+1ms ', '+2d0h0m0s0ms', '+1e6ms',
                    '+30m0s0ms\n', '+1s0s0ms', '+１ms', '+' + '9' * 5000 + 'ms']:
            with self.subTest(raw=raw):
                self.reject(lambda: module.duration(raw))

    def test_plan_is_proposal_never_pass(self):
        p = module.plan(IDLE, ALARM)
        self.assertEqual(p['proposedRestSeconds'], 1980)
        self.assertEqual(p['policy'], {'horizonMs': 1800000, 'minimumFuzzMs': 120000,
                                       'maximumFuzzMs': 900000})
        self.assertEqual(p['provenance'], 'offline-unattested-input')
        self.assertIsNone(p['api'])
        for field in ('actualDozeProven', 'alarmDeliveryProven', 'appOrFixtureAccessed',
                      'deviceMutated', 'emulatorVerified'):
            self.assertIs(p[field], False)
        actual_idle = IDLE.replace('mScreenOn=true', 'mScreenOn=false').replace('mCharging=true', 'mCharging=false').replace('mState=ACTIVE mLightState=ACTIVE', 'mState=IDLE mLightState=OVERRIDE')
        self.assertIs(module.plan(actual_idle, ALARM)['actualDozeProven'], False)

    def test_inspection_is_not_alarm_admission(self):
        for idle, alarm, expected in (
                (IDLE.replace('+30m0s0ms', '+1h0m0s0ms'), ALARM, 3600000),
                (IDLE, ALARM.replace('+15m0s0ms', '+50m0s0ms'), 3000000),
                (IDLE.replace('+30m0s0ms', '+1d0h0m0s0ms'), ALARM, 86400000)):
            with self.subTest(expected=expected):
                receipt=module.inspect_policy(idle, alarm, {'emulator':True,'api':36})
                self.assertTrue(module.replay_inspection(receipt))
                self.assertEqual(max(receipt['policy']['horizonMs'],receipt['policy']['maximumFuzzMs']),expected)
                self.assertIs(receipt['alarmBudgetAdmitted'],False)
                self.assertIs(receipt['alarmBudgetEvaluated'],False)
                self.assertFalse({'proposedRestSeconds','setupReserveMs','jobBudgetSeconds'} & set(receipt))
                self.reject(lambda:module.plan(idle,alarm))
        planned=module.plan(IDLE,ALARM,device={'emulator':True,'api':36})
        receipt=module.inspect_policy(IDLE,ALARM,{'emulator':True,'api':36})
        self.assertEqual({k:v for k,v in receipt.items() if k not in ('kind','alarmBudgetEvaluated','alarmBudgetAdmitted')},
                         {k:v for k,v in planned.items() if k not in
                          ('kind','proposedRestSeconds','jobBudgetSeconds','setupReserveMs')})
        self.assertEqual(planned['proposedRestSeconds'],1980)
        self.assertEqual(planned['jobBudgetSeconds'],3600)
        self.assertEqual(planned['setupReserveMs'],600000)
        self.assertNotIn('alarmBudgetAdmitted',planned)
        self.reject(lambda:module.replay_inspection(planned))
        self.reject(lambda:module.replay_inspection(module.inspect_policy(IDLE,ALARM)))

    def test_inspection_replay_rejects_noncanonical_evidence(self):
        good=module.inspect_policy(IDLE,ALARM,{'emulator':True,'api':36})
        for key,value in (
                ('alarmBudgetEvaluated',True),('alarmBudgetAdmitted',True),('actualDozeProven',True),('alarmDeliveryProven',True),
                ('appOrFixtureAccessed',True),('deviceMutated',True),('emulatorVerified',1),
                ('api','36'),('schemaVersion',True),('source',{}),('provenance','offline-unattested-input'),
                ('normalizedAlarmDumpSha256','x'*64),('normalizedDeviceIdleDumpSha256','0'*63),
                ('policy',{'horizonMs':True,'minimumFuzzMs':1,'maximumFuzzMs':2}),
                ('policy',{'horizonMs':86400001,'minimumFuzzMs':1,'maximumFuzzMs':2}),
                ('policy',{'horizonMs':1,'minimumFuzzMs':3,'maximumFuzzMs':2}),
                ('observedIdle',dict(good['observedIdle'],deepEnabled=False)),
                ('observedIdle',dict(good['observedIdle'],deepState=[])),
                ('proposedRestSeconds',42)):
            with self.subTest(key=key):
                bad=copy.deepcopy(good);bad[key]=value
                self.reject(lambda:module.replay_inspection(bad))
        for key in good:
            bad=copy.deepcopy(good);del bad[key]
            self.reject(lambda:module.replay_inspection(bad))

    def test_policy_not_hardcoded_to_default(self):
        p = module.plan(IDLE.replace('+30m0s0ms', '+6m0s0ms'), ALARM)
        self.assertEqual(p['proposedRestSeconds'], 1080)  # max fuzz15m + margin3m
        p = module.plan(IDLE.replace('+30m0s0ms', '0'), ALARM.replace('+15m0s0ms', '+2m0s0ms'))
        self.assertEqual(p['proposedRestSeconds'], 300)

    def test_reject_ambiguous_malformed_dump(self):
        changes = [
            IDLE.replace('  Settings:', ' Settings:'),
            IDLE + '\n  Settings:\n    min_time_to_alarm=+30m0s0ms\n',
            IDLE.replace('min_time_to_alarm', 'unknown'),
            IDLE.replace('min_time_to_alarm=', 'min_time_to_alarm ='),
            IDLE.replace('    min_time_to_alarm=', '  min_time_to_alarm='),
            IDLE.replace('    min_time_to_alarm=', '\tmin_time_to_alarm='),
            IDLE.replace('min_time_to_alarm=+30m0s0ms', 'min_time_to_alarm=1800000'),
            IDLE + '\n    min_time_to_alarm=+30m0s0ms\n',
            IDLE.replace('mDeepEnabled=true', 'mDeepEnabled=false'),
            IDLE.replace('mDeepEnabled=true', 'mDeepEnabled=1'),
            IDLE.replace('mForceIdle=false', 'mForceIdle=unknown'),
            IDLE.replace('mState=ACTIVE', 'mState=UNKNOWN'),
            IDLE.replace('mLightState=ACTIVE', 'mLightState=DOZE'),
            IDLE.replace('mCharging=true', 'mCharging=null'),
            IDLE + '\n  mForceIdle=false\n',
            IDLE + '\n  mForceIdle = false\n',
            IDLE + '\n  mState = UNKNOWN\n',
            IDLE + '\x00',
            'Permission denied',
            '<html>Settings: min_time_to_alarm=1800000</html>',
            'x' * (module.MAX_BYTES + 1),
        ]
        for raw in changes:
            with self.subTest(raw=raw[:90]):
                self.reject(lambda: module.plan(raw, ALARM))
                self.reject(lambda: module.inspect_policy(raw, ALARM))
        for raw in [ALARM.replace('Current Alarm Manager state:', 'Alarm Manager:'),
                    ALARM.replace('max_device_idle_fuzz', 'unknown'),
                    ALARM + '\n    min_device_idle_fuzz=+2m0s0ms\n',
                    ALARM.replace('max_device_idle_fuzz=+15m0s0ms', 'max_device_idle_fuzz=+1m0s0ms'),
                    ALARM.replace('    min_device_idle_fuzz=', '  min_device_idle_fuzz='),
                    ALARM + '\n  Settings:\n    max_device_idle_fuzz=+15m0s0ms\n']:
            with self.subTest(raw=raw[:90]):
                self.reject(lambda: module.plan(IDLE, raw))
                self.reject(lambda: module.inspect_policy(IDLE, raw))
        self.assertEqual(module.plan(IDLE.replace('\n', '\r\n'), ALARM)['policy'], module.plan(IDLE, ALARM)['policy'])

    def test_budget_and_types(self):
        for budget in (True, 899, 6001, 900.0, '3600', None):
            self.reject(lambda: module.plan(IDLE, ALARM, budget))
        self.reject(lambda: module.plan(IDLE, ALARM, 1800))
        self.reject(lambda: module.plan(IDLE.replace('+30m0s0ms', '+50m0s0ms'), ALARM))
        self.assertEqual(module.plan(IDLE.replace('+30m0s0ms', '+47m0s0ms'), ALARM)['proposedRestSeconds'], 3000)
        for device in ({'emulator': False, 'api': 36}, {'emulator': True, 'api': 35},
                       {'emulator': True, 'api': 36, 'extra': True}, {'emulator': 1, 'api': 36}):
            # Dict equality equates True/1; schema must not accept the latter.
            self.reject(lambda: module.plan(IDLE, ALARM, device=device))
            self.reject(lambda: module.inspect_policy(IDLE, ALARM, device))

    def test_measured_policy_long_manual_budget_exact_boundaries(self):
        actual=IDLE.replace('+30m0s0ms','+1h0m0s0ms')
        self.reject(lambda:module.plan(actual,ALARM))
        self.reject(lambda:module.plan(actual,ALARM,4379))
        p=module.plan(actual,ALARM,4380,{'emulator':True,'api':36})
        self.assertEqual(p['proposedRestSeconds'],3780)
        self.assertEqual(p['setupReserveMs'],600000)
        self.assertTrue(module.replay_alarm_plan(p))
        self.assertEqual(module.plan(actual,ALARM,6000)['proposedRestSeconds'],3780)
        for key,value in (('jobBudgetSeconds',4379),('jobBudgetSeconds',6001),
                          ('jobBudgetSeconds',True),('setupReserveMs',599999),
                          ('proposedRestSeconds',3779),('proposedRestSeconds',3781),
                          ('alarmBudgetEvaluated',False),('unknown',1),('source',{})):
            bad=copy.deepcopy(p);bad[key]=value
            self.reject(lambda:module.replay_alarm_plan(bad))
        for key in p:
            bad=copy.deepcopy(p);del bad[key];self.reject(lambda:module.replay_alarm_plan(bad))
        self.reject(lambda:module.replay_alarm_plan(module.inspect_policy(actual,ALARM,{'emulator':True,'api':36})))
        self.reject(lambda:module.plan(actual.replace('+1h0m0s0ms','+1h30m0s0ms'),ALARM,6000))

    def test_original_job_window_does_not_renew_after_planning(self):
        start=1760000000;anchor=(start+1560)*1000;mono=5000000
        w=module.make_job_window(start,anchor,mono)
        self.assertEqual(w['initialBudgetSeconds'],4380)
        self.assertEqual(w['postDueReserveSeconds'],240)
        self.assertEqual(module.remaining_job_ms(w,start,anchor,mono),4380000)
        self.assertEqual(module.remaining_job_ms(w,start,anchor+1000,mono+1000),4379000)
        # Later process uses same private monotonic anchor, never restarts budget.
        self.assertEqual(module.remaining_job_ms(w,start,anchor+3780000,mono+3780000),600000)
        self.assertEqual(module.remaining_job_ms(w,start,anchor+3780001,mono+3780002),599998)
        for wall,clock in ((anchor-1,mono),(anchor,mono-1),(anchor+3000,mono),
                           (anchor,mono+3000),(anchor+4380000,mono+4380000)):
            self.reject(lambda:module.remaining_job_ms(w,start,wall,clock))
        self.reject(lambda:module.remaining_job_ms(w,start+1,anchor,mono))
        self.reject(lambda:module.make_job_window(start,anchor-1560001,mono))
        self.reject(lambda:module.make_job_window(start,(start+5041)*1000,mono))
        for key,value in (('initialBudgetSeconds',4381),('jobMaxSeconds',6001),
                          ('jobStartedEpoch',start-1),('planEpochMs',anchor-1000),
                          ('schemaVersion',True),('terminalReserveSeconds',0),
                          ('postDueReserveSeconds',0),('extra',1)):
            bad=copy.deepcopy(w);bad[key]=value
            self.reject(lambda:module.remaining_job_ms(bad,start,anchor,mono))
        for key in w:
            bad=copy.deepcopy(w);del bad[key];self.reject(lambda:module.remaining_job_ms(bad,start,anchor,mono))
        self.assertEqual(module.make_job_window(start,anchor+1,mono)['initialBudgetSeconds'],4379)
        self.assertEqual(module.parse_job_start(str(start)),start)
        for raw in (None,True,'0','001','-1','1+2','x'):
            self.reject(lambda:module.parse_job_start(raw))

    def reader(self, mutate=None):
        calls = []
        prefix = ['adb', '-s', 'emulator-5554']
        allowed = {
            ('adb', 'devices'): 'List of devices attached\nemulator-5554\tdevice\n',
            tuple(prefix + ['get-serialno']): 'emulator-5554\n',
            tuple(prefix + ['shell', 'getprop', 'ro.kernel.qemu']): '1\n',
            tuple(prefix + ['shell', 'getprop', 'ro.build.version.sdk']): '36\n',
            tuple(prefix + ['shell', 'dumpsys', 'deviceidle']): IDLE,
            tuple(prefix + ['shell', 'dumpsys', 'alarm']): ALARM,
        }
        def read(argv):
            calls.append(argv)
            if mutate is not None:
                value = mutate(argv, len(calls))
                if value is not None:
                    return value
            self.assertIn(tuple(argv), allowed, 'Unexpected/mutating ADB command')
            return allowed[tuple(argv)]
        return read, calls

    def test_command_error_output_never_becomes_a_snapshot(self):
        rows = [subprocess.CompletedProcess([], 1, b'Permission denied secret', b''),
                subprocess.CompletedProcess([], 0, b'valid', b'warning secret'),
                subprocess.CompletedProcess([], 0, b'\xff', b''),
                subprocess.CompletedProcess([], 0, b'x' * (module.MAX_BYTES + 1), b'')]
        for row in rows:
            with patch.object(module.subprocess, 'run', return_value=row):
                self.reject(lambda: module.run_readonly(['adb', 'devices']))
        for err in (OSError('secret'), subprocess.TimeoutExpired(['adb'], 20)):
            with patch.object(module.subprocess, 'run', side_effect=err):
                self.reject(lambda: module.run_readonly(['adb', 'devices']))
        with patch.object(module.subprocess, 'run', return_value=subprocess.CompletedProcess([], 0, b'1\n', b'')) as mock:
            self.assertEqual(module.run_readonly(['adb', 'devices']), '1\n')
            self.assertEqual(mock.call_args.kwargs['timeout'], 20)
            self.assertNotIn('shell', mock.call_args.kwargs)

    def test_collector_fixed_readonly_trace(self):
        read, calls = self.reader()
        p = module.collect('emulator-5554', 3600, read)
        self.assertEqual(len(calls), 9)
        self.assertIs(p['emulatorVerified'], True)
        self.assertIs(p['deviceMutated'], False)
        self.assertEqual(p['api'], 36)
        self.assertFalse(any('force-idle' in x or 'put' in x or 'instrument' in x for call in calls for x in call))
        self.assertNotIn('emulator-5554', json.dumps(p))

    def test_inspection_exact_same_readonly_trace_at_oversized_horizon(self):
        def oversized(argv, n):
            if argv[-2:]==['dumpsys','deviceidle']:
                return IDLE.replace('+30m0s0ms', '+1h0m0s0ms')
        read, calls = self.reader(oversized)
        observed = module.collect_inspection('emulator-5554', read)
        self.assertTrue(module.replay_inspection(observed))
        self.assertEqual(observed['policy']['horizonMs'],3600000)
        self.assertNotIn('emulator-5554', json.dumps(observed))
        plan_read, plan_calls = self.reader(oversized)
        with self.assertRaisesRegex(module.Rejected,'^policy-exceeds-job-budget$'):
            module.collect('emulator-5554',3600,plan_read)
        self.assertEqual(calls,plan_calls)
        self.assertEqual(len(calls),9)

    def test_collector_rejects_bad_device_or_changed_selection(self):
        for serial in ('phone-123', 'emulator-5554; echo x', '', None, 5554):
            read, calls = self.reader()
            self.reject(lambda: module.collect(serial, 3600, read))
            self.assertEqual(calls, [])
            self.reject(lambda: module.collect_inspection(serial, read))
            self.assertEqual(calls, [])
        mutations = [
            lambda argv, n: 'List of devices attached\n' if n == 1 else None,
            lambda argv, n: 'List of devices attached\nemulator-5554\toffline\n' if n == 1 else None,
            lambda argv, n: 'List of devices attached\nemulator-5554\tdevice\nemulator-5556\tdevice\n' if n == 1 else None,
            lambda argv, n: 'List of devices attached\nphone\tdevice\n' if n == 1 else None,
            lambda argv, n: '1\n' if n == 2 else None,
            lambda argv, n: '0\n' if n == 3 else None,
            lambda argv, n: '35\n' if n == 4 else None,
            lambda argv, n: 'emulator-5556\n' if n == 7 else None,
            lambda argv, n: '0\n' if n == 8 else None,
            lambda argv, n: '35\n' if n == 9 else None,
        ]
        for mutation in mutations:
            read, _ = self.reader(mutation)
            self.reject(lambda: module.collect('emulator-5554', 3600, read))
            read, _ = self.reader(mutation)
            self.reject(lambda: module.collect_inspection('emulator-5554', read))


if __name__ == '__main__':
    unittest.main()
