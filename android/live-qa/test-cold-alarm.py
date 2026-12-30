#!/usr/bin/env python3
"""Pure closed controls for the ordinary 180-second cold alarm gate."""
import copy
import importlib.util
import unittest
from pathlib import Path

spec=importlib.util.spec_from_file_location('cold',Path(__file__).with_name('run-cold-alarm.py'))
cold=importlib.util.module_from_spec(spec);spec.loader.exec_module(cold)
alarm=cold.alarm
spec=importlib.util.spec_from_file_location('oldtests',Path(__file__).with_name('test-doze-alarm.py'))
oldtests=importlib.util.module_from_spec(spec);spec.loader.exec_module(oldtests)
FIXTURE=oldtests.FIXTURE
DUE=oldtests.DUE
TAG=alarm.TAG_PREFIX+FIXTURE['rest']['generation']


class ColdControls(unittest.TestCase):
    def reject(self,fn):
        with self.assertRaises(alarm.Rejected):fn()

    def test_exact_zero_owned_wake(self):
        def row(bit,tag=TAG,stamp=DUE):
            return (stamp,1,1,'I','device_idle_wake_from_idle',f'[{bit},{tag}]')
        self.assertEqual(cold.owned_wake_bits([row(0)],DUE,FIXTURE),[0])
        self.assertEqual(cold.owned_wake_bits([row(1)],DUE,FIXTURE),[1])
        self.assertEqual(cold.owned_wake_bits([row(0),row(1)],DUE,FIXTURE),[0,1])
        self.assertEqual(cold.owned_wake_bits([row(0,'foreign'),row(1,stamp=DUE-1)],DUE,FIXTURE),[])
        self.reject(lambda:cold.owned_wake_bits([row(2)],DUE,FIXTURE))
        self.reject(lambda:cold.owned_wake_bits([row(0,TAG+'extra')],DUE,FIXTURE))

    def test_closed_replay(self):
        before={'deviceIdle':{'deepEnabled':True,'lightEnabled':True,'forceIdle':False,'screenOn':True,
            'charging':True,'deepState':'ACTIVE','lightState':'ACTIVE'},
            'power':{'idle':False,'powered':True,'wakefulness':'Awake'},
            'battery':{'updatesStopped':False,'AC':False,'USB':True,'Wireless':False,'Dock':False},
            'cmdDeep':'ACTIVE'}
        def row(t,absent):
            return {'rtcFromDueMs':t,'elapsedFromDueMs':t,'hostBeforeMs':t+120000,'hostAfterMs':t+120010,
                    'processAbsent':absent,'activeVenueUnchanged':True,
                    'bootUnchanged':True,'alarmIdentitySame':True if t<0 else None}
        report=cold.empty_receipt()
        report.update(normalKillAttempted=True,normalKillAbsent=True,registrationIdentityPreserved=True,
            continuousLaunchMarker=True,activeVenueBefore=before,activeVenueAfter=copy.deepcopy(before),
            timeline=[row(-120000,True),row(-10000,True),row(10,False)],
            initialFuturityMs=170000,remainingAfterHostMs=300000,wakeBitCategory='EXACT_ZERO',
            events={'wakeFromDueMs':0,'receiverStartFromDueMs':1,'enqueueFromDueMs':2,
                    'notificationFromDueMs':3,'wakeCount':1,'receiverStartCount':1,
                    'newAppProvidedEnqueueCount':1,'receiverUidAndPidBound':True})
        self.assertTrue(cold.replay(report))
        for key,value in (('actualDozeProven',True),('prewakeProven',True),('screenBatteryForceMutationAttempted',True),
                          ('durationSeconds',3780),('wakeBitCategory','EXACT_ONE'),('normalKillAbsent',False),
                          ('initialFuturityMs',60000),('continuousLaunchMarker',False),('appPersistedProofRequired',False)):
            bad=copy.deepcopy(report);bad[key]=value;self.reject(lambda:cold.replay(bad))
        for key,value in (('wakeCount',2),('receiverStartFromDueMs',-1),('receiverUidAndPidBound',False),
                          ('enqueueFromDueMs',5001),('notificationFromDueMs',-1)):
            bad=copy.deepcopy(report);bad['events'][key]=value;self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['activeVenueAfter']['power']['idle']=True;self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['activeVenueAfter']['power']['idle']=0;self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'][0]['processAbsent']=False;self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'][1]['alarmIdentitySame']=False;self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'][1]['bootUnchanged']=False;self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'][1]['activeVenueUnchanged']=False;self.reject(lambda:cold.replay(bad))
        # Both guest clocks jump together: their mutual offset still passes,
        # but the unchanged host monotonic bracket must reject the shortcut.
        bad=copy.deepcopy(report);bad['timeline'][1].update(rtcFromDueMs=-5000,elapsedFromDueMs=-5000)
        self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'][0].update(rtcFromDueMs=-171000,elapsedFromDueMs=-171000)
        self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'][1]['hostBeforeMs']=0;self.reject(lambda:cold.replay(bad))

    def test_closed_short_scope_source(self):
        path=Path(__file__).parent
        src=(path/'run-cold-alarm.py').read_text()
        self.assertIn("self.adb=venue.VenueAdb(serial)",src)
        self.assertIn("device.cmd('am','kill',alarm.PKG)",src)
        self.assertEqual(src.count("device.cmd('am','kill',alarm.PKG)"),1)
        for token in ('device.adb.act(', 'policy.plan(', 'KEYCODE_SLEEP', 'KEYCODE_WAKEUP',
                      "'force-stop'", "'unplug'", "'force-idle'", "'set-time'", "'date'"):
            self.assertNotIn(token,src)
        self.assertIn("alarm.prove_event_with_diagnostic(report,ev,f,receiver_pid,delivered)",src)
        self.assertIn("require(bits==[0]",src)
        self.assertIn("alarm.post_check(device,f,delivery,proof,args.post_cleanup)",src)
        self.assertIn("alarm.fixture(policy.read_file(args.private_fixture),DURATION)",src)
        self.assertIn("DURATION=180",src)
        shell=(path/'run-timer-local-qa.sh').read_text()
        self.assertIn('if [ "$scenario" = ordinary-cold-alarm ]; then',shell)
        self.assertIn('doze_duration=180',shell)
        self.assertIn('gymLocalColdAlarm true',shell)
        self.assertEqual(shell.count('phase startLocalDozeAlarm LongLocalDozeJourneyTest'),1)


if __name__=='__main__':unittest.main()
