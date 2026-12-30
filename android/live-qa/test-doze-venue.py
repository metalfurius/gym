#!/usr/bin/env python3
import copy
import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('venue', Path(__file__).with_name('run-doze-venue.py'))
venue = importlib.util.module_from_spec(spec); spec.loader.exec_module(venue)


# Synthetic canonical inputs only; no actual emulator claim.
IDLE = '''  Settings:
    min_time_to_alarm=+1h0m0s0ms

  Idling history:
  mLightEnabled=true  mDeepEnabled=true
  mForceIdle=false
  mScreenOn=true
  mCharging=true
  mState=ACTIVE mLightState=ACTIVE
'''
ALARM = '''Current Alarm Manager state:
  Settings:
    min_device_idle_fuzz=+2m0s0ms
    max_device_idle_fuzz=+15m0s0ms
'''


def state(screen=True, plugged=True, idle=False, force=False):
    return ({'deepEnabled': True, 'lightEnabled': True, 'forceIdle': force,
             'screenOn': screen, 'charging': plugged, 'deepState': 'IDLE' if idle else ('ACTIVE' if screen else 'INACTIVE'),
             'lightState': 'OVERRIDE' if idle else ('ACTIVE' if screen else 'INACTIVE')},
            {'idle': idle, 'powered': plugged, 'wakefulness': 'Awake' if screen else 'Asleep'},
            {'updatesStopped': not plugged, 'AC': False, 'USB': plugged, 'Wireless': False, 'Dock': False},
            'IDLE' if idle else ('ACTIVE' if screen else 'INACTIVE'))


class Fake:
    def __init__(self, fail=None):
        self.screen = self.plugged = True
        self.idle = self.force = False
        self.log = []
        self.fail = fail
        self.time = 0
        self.inspection = venue.policy.inspect_policy(IDLE,ALARM,{'emulator':True,'api':36})

    def read(self, *args):
        self.log.append(args)
        if self.fail == 'foreign':
            return 'Current Alarm Manager state:\n  Next wake from idle: Alarm{some}\n'
        return 'Current Alarm Manager state:\n'

    def act(self, *args):
        self.log.append(args)
        if args == ('input','keyevent','KEYCODE_SLEEP'):
            self.screen = False
        elif args == ('dumpsys','battery','unplug'):
            self.plugged = False
            if self.fail == 'unplug-error':
                raise venue.Rejected('adb-read-failed')  # state may already have changed
        elif args == ('cmd','deviceidle','force-idle','deep'):
            self.force = True
            if self.fail == 'force-error':
                return 'Unable to go deep idle; stopped at INACTIVE'
            self.idle = True
            return 'Now forced in to deep idle mode'
        elif args == ('cmd','deviceidle','unforce'):
            self.force = self.idle = False
        elif args == ('dumpsys','battery','reset'):
            if self.fail == 'restore-error':
                raise venue.Rejected('adb-read-failed')
            self.plugged = True
        elif args == ('input','keyevent','KEYCODE_WAKEUP'):
            self.screen = True
        else:
            assert False, args
        return ''

    def snapshot(self):
        s = state(self.screen,self.plugged,self.idle,self.force)
        if self.fail == 'false-ack' and self.idle:
            s[1]['idle'] = False
        if self.fail == 'wrong-force' and self.idle:
            s[0]['forceIdle'] = False
        if self.fail == 'wrong-cmd' and self.idle:
            s = (s[0],s[1],s[2],'INACTIVE')
        return s

    def sleep(self, seconds): self.time += seconds
    def clock(self): return self.time


class Test(unittest.TestCase):
    def test_exact_parsers(self):
        p = ('POWER MANAGER (dumpsys power)\n\nPower Manager State:\n'
             '  mWakefulness=Awake\n  mIsPowered=true\n  mDeviceIdleMode=false\n\n'
             'Settings and Configuration:\n  other=true\n')
        expected={'idle':False,'powered':True,'wakefulness':'Awake'}
        self.assertEqual(venue.power(p), expected)
        # Exact source-shaped separate state machine, deliberately different
        # cached powered flag. It is not authoritative PowerManager evidence.
        saver=('\nBattery saver state machine:\n  Enabled=false\n'
               '  mIsPowered=false\nAttentionDetector:\n mRequested=false\n')
        self.assertEqual(venue.power(p+saver),expected)
        for raw in ('',p+'  mDeviceIdleMode=true\n',p.replace('false','unknown'),p.replace('Awake','IDLE'),
                    p.replace('Power Manager State:',' Power Manager State:'),
                    p.replace('Settings and Configuration:','Settings and Configuration: unknown'),
                    p.replace('Power Manager State:','Settings and Configuration:'),
                    p+'Power Manager State:\n',p+'Settings and Configuration:\n',
                    p.replace('  mIsPowered=true','  mIsPowered=true\n  mIsPowered=false'),
                    p.replace('  mIsPowered=true','  mIsPowered=true\n  mIsPowered : false'),
                    p.replace('  mIsPowered=true','   mIsPowered=true'),
                    p+'\nUnknown section:\n  mIsPowered=false\n',
                    p+saver+'  mIsPowered=true\n',p+saver.replace('mIsPowered=false','mIsPowered=unknown'),
                    p+saver.replace('  mIsPowered=false','  mIsPowered=false\n  mWakefulness=Asleep'),
                    p+saver.replace('  mIsPowered=false','Unexpected section:\n  mIsPowered=false'),
                    p+saver.replace('AttentionDetector:','Unknown:'),
                    p+saver+'Battery saver state machine:\n'):
            with self.subTest(raw=raw):
                with self.assertRaises(venue.Rejected): venue.power(raw)
        with self.assertRaisesRegex(venue.Rejected,'^power-primary-powered-count-2$'):
            venue.power(p.replace('  mIsPowered=true','  mIsPowered=true\n  mIsPowered=false'))
        with self.assertRaisesRegex(venue.Rejected,'^power-outside-powered-count-1$'):
            venue.power(p+'  mIsPowered=false\n')
        b = 'Current Battery Service state:\n  AC powered: false\n  USB powered: true\n  Wireless powered: false\n  Dock powered: false\n'
        self.assertFalse(venue.battery(b)['updatesStopped'])
        self.assertTrue(venue.battery(b.replace('  AC','  (UPDATES STOPPED -- use \'reset\' to restart)\n  AC'))['updatesStopped'])
        for raw in ('',b.replace('Dock','Unknown'),b+'  USB powered: false\n',b+'UPDATES STOPPED\nUPDATES STOPPED\n'):
            with self.assertRaises(venue.Rejected): venue.battery(raw)

    def test_venue_constructor_does_not_weaken_alarm_admission(self):
        calls=[]
        serial='emulator-5554'
        prefix=('adb','-s',serial)
        approved={('adb','devices'):'List of devices attached\nemulator-5554\tdevice\n',
                  prefix+('get-serialno',):serial+'\n',
                  prefix+('shell','getprop','ro.kernel.qemu'):'1\n',
                  prefix+('shell','getprop','ro.build.version.sdk'):'36\n',
                  prefix+('shell','dumpsys','deviceidle'):IDLE,
                  prefix+('shell','dumpsys','alarm'):ALARM}
        def reader(argv):
            calls.append(tuple(argv))
            self.assertIn(tuple(argv),approved)
            return approved[tuple(argv)]
        d=venue.VenueAdb(serial,reader)
        self.assertTrue(venue.policy.replay_inspection(d.inspection))
        self.assertEqual(d.inspection['policy']['horizonMs'],3600000)
        self.assertFalse(hasattr(d,'plan'))
        self.assertEqual(d.MUTATIONS,venue.Adb.MUTATIONS)
        self.assertEqual(d.READS,venue.Adb.READS)
        observed_calls=calls[:]
        calls.clear()
        with self.assertRaisesRegex(venue.Rejected,'^policy-exceeds-job-budget$'):
            venue.Adb(serial,reader)
        self.assertEqual(calls,observed_calls)
        self.assertEqual(len(calls),9)

    def test_invalid_or_plan_shaped_inspection_never_mutates(self):
        valid=Fake().inspection
        for invalid in (None, {}, dict(valid,alarmBudgetAdmitted=True),dict(valid,alarmBudgetEvaluated=True),
                        dict(valid,api=35), dict(valid,proposedRestSeconds=3600)):
            with self.subTest(invalid=invalid):
                f=Fake();f.inspection=invalid
                r=venue.run(f,f.sleep,f.clock)
                self.assertIsNotNone(r['failure'])
                self.assertIsNone(r['policyInspection'])
                self.assertFalse(r['preflightPassed'] or r['forceAttempted'])
                self.assertEqual(f.log,[])
                self.assertTrue(f.screen and f.plugged and not f.idle and not f.force)

    def test_positive_state_not_alarm(self):
        f=Fake();r=venue.run(f,f.sleep,f.clock)
        self.assertTrue(r['deepIdleObserved'] and r['restorationVerified'])
        self.assertGreaterEqual(r['stableIdleMs'],500)
        self.assertFalse(r['alarmDeliveryProven'] or r['appOrFixtureAccessed'])
        self.assertTrue(venue.replay(r))  # shared nested Stage C state replay
        self.assertTrue(venue.replay_venue_report(r))
        self.assertEqual(r['policyInspection']['policy']['horizonMs'],3600000)
        self.assertIs(r['policyInspection']['alarmBudgetAdmitted'],False)
        self.assertIs(r['policyInspection']['alarmBudgetEvaluated'],False)
        for key,value in [('extra',True),('schemaVersion',1),('failure','forced'),
                          ('preflightPassed',False),('forceAcknowledged',False),('deepIdleObserved',False),
                          ('alarmDeliveryProven',True),('appOrFixtureAccessed',True),('policyInspection',None)]:
            bad=copy.deepcopy(r);bad[key]=value
            with self.assertRaises(venue.Rejected):venue.replay_venue_report(bad)
        bad=copy.deepcopy(r);bad['policyInspection']['policy']['horizonMs']=True
        with self.assertRaises(venue.Rejected):venue.replay_venue_report(bad)
        for key,value in [('restored',r['idleSamples'][0]['snapshot']),('forceResult','not-acknowledged'),('idleSamples',r['idleSamples'][:1])]:
            bad=copy.deepcopy(r);bad[key]=value
            with self.assertRaises(venue.Rejected):venue.replay(bad)
        bad=copy.deepcopy(r);bad['idleSamples'][0]['snapshot']['power']['idle']=False
        with self.assertRaises(venue.Rejected):venue.replay(bad)
        self.assertEqual(f.log.count(('cmd','deviceidle','force-idle','deep')),1)
        self.assertTrue(f.screen and f.plugged and not f.idle and not f.force)

    def test_negative_state_and_restore(self):
        for bad in ('force-error','false-ack','wrong-force','wrong-cmd','unplug-error','restore-error','foreign'):
            with self.subTest(bad=bad):
                f=Fake(bad);r=venue.run(f,f.sleep,f.clock)
                self.assertIsNotNone(r['failure'])
                self.assertEqual(r['policyInspection'], f.inspection)
                self.assertFalse(r['alarmDeliveryProven'] or r['appOrFixtureAccessed'])
                self.assertLessEqual(f.log.count(('cmd','deviceidle','force-idle','deep')),1)
                if bad == 'restore-error': self.assertFalse(r['restorationVerified'])
                elif bad == 'foreign': self.assertFalse(r['forceAttempted']); self.assertEqual(f.log,[('dumpsys','alarm')])
                else:
                    self.assertFalse(r['deepIdleObserved'])
                    self.assertTrue(r['restorationVerified'])


if __name__ == '__main__': unittest.main()
