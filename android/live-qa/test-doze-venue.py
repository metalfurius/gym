#!/usr/bin/env python3
import copy
import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('venue', Path(__file__).with_name('run-doze-venue.py'))
venue = importlib.util.module_from_spec(spec); spec.loader.exec_module(venue)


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
        p = '  mWakefulness=Awake\n  mIsPowered=true\n  mDeviceIdleMode=false\n'
        self.assertEqual(venue.power(p), {'idle':False,'powered':True,'wakefulness':'Awake'})
        for raw in ('',p+'  mDeviceIdleMode=true\n',p.replace('false','unknown'),p.replace('Awake','IDLE')):
            with self.assertRaises(venue.Rejected): venue.power(raw)
        b = 'Current Battery Service state:\n  AC powered: false\n  USB powered: true\n  Wireless powered: false\n  Dock powered: false\n'
        self.assertFalse(venue.battery(b)['updatesStopped'])
        self.assertTrue(venue.battery(b.replace('  AC','  (UPDATES STOPPED -- use \'reset\' to restart)\n  AC'))['updatesStopped'])
        for raw in ('',b.replace('Dock','Unknown'),b+'  USB powered: false\n',b+'UPDATES STOPPED\nUPDATES STOPPED\n'):
            with self.assertRaises(venue.Rejected): venue.battery(raw)

    def test_positive_state_not_alarm(self):
        f=Fake();r=venue.run(f,f.sleep,f.clock)
        self.assertTrue(r['deepIdleObserved'] and r['restorationVerified'])
        self.assertGreaterEqual(r['stableIdleMs'],500)
        self.assertFalse(r['alarmDeliveryProven'] or r['appOrFixtureAccessed'])
        self.assertTrue(venue.replay(r))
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
                self.assertFalse(r['alarmDeliveryProven'] or r['appOrFixtureAccessed'])
                self.assertLessEqual(f.log.count(('cmd','deviceidle','force-idle','deep')),1)
                if bad == 'restore-error': self.assertFalse(r['restorationVerified'])
                elif bad == 'foreign': self.assertFalse(r['forceAttempted']); self.assertEqual(f.log,[('dumpsys','alarm')])
                else:
                    self.assertFalse(r['deepIdleObserved'])
                    self.assertTrue(r['restorationVerified'])


if __name__ == '__main__': unittest.main()
