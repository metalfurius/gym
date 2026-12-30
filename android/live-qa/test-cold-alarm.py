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


    def boundary_fixture(self):
        f=copy.deepcopy(FIXTURE);f['rest']['duration']=cold.DURATION
        f['dueEpoch']=f['rest']['startEpoch']+cold.DURATION*1000
        due=f['dueEpoch'];app_due=f['rest']['startElapsed']+cold.DURATION*1000
        venue={'deviceIdle':{'deepEnabled':True,'lightEnabled':True,'forceIdle':False,'screenOn':True,
            'charging':True,'deepState':'ACTIVE','lightState':'ACTIVE'},
            'power':{'idle':False,'powered':True,'wakefulness':'Awake'},
            'battery':{'updatesStopped':False,'AC':False,'USB':True,'Wireless':False,'Dock':False},
            'cmdDeep':'ACTIVE'}
        def row(rtc,elapsed,host,absent):
            return {'rtcFromDueMs':rtc,'elapsedFromDueMs':elapsed,'hostBeforeMs':host,'hostAfterMs':host+10,
                'processAbsent':absent,'activeVenueUnchanged':True,'bootUnchanged':True,
                'alarmIdentitySame':True if rtc<0 else None}
        report=cold.empty_receipt()
        report.update(normalKillAttempted=True,normalKillAbsent=True,registrationIdentityPreserved=True,
            continuousLaunchMarker=True,activeVenueBefore=venue,activeVenueAfter=copy.deepcopy(venue),
            timeline=[row(-170000,-170000,0,True),row(-282,-282,169718,True),row(990,991,170991,False)],
            initialFuturityMs=177000,remainingAfterHostMs=300000,wakeBitCategory='EXACT_ZERO')
        ev={'wake':[due-1],'processStarts':[(due+10,124,'broadcast',alarm.RECEIVER)],'enqueue':[(due+407,124)]}
        return f,app_due,report,ev

    def test_exceptional_minus_one_requires_exact_elapsed_boundary(self):
        f,app_due,report,ev=self.boundary_fixture();due=f['dueEpoch']
        self.reject(lambda:alarm.event_proof(ev,f,124,due+407)) # unchanged original gate
        proof=cold.cold_event_proof(report,ev,f,124,due+407,app_due,[0])
        self.assertEqual(proof['wakeFromDueMs'],-1)
        self.assertNotIn('eventFailureDiagnostic',report)
        report['events']=proof
        self.assertTrue(cold.replay(report))
        self.assertEqual(report['clockBoundary']['registeredElapsedFromAppDueMs'],0)
        self.assertIs(report['clockBoundary']['constantClockOffsetProven'],False)
        ff,dd,r,ee=self.boundary_fixture()
        r['events']=cold.cold_event_proof(r,ee,ff,124,due+407,dd+100,[0])
        self.assertTrue(cold.replay(r));self.assertEqual(r['clockBoundary']['registeredElapsedFromAppDueMs'],100)
        normal=copy.deepcopy(ev);normal['wake']=[due]
        old=cold.empty_receipt()
        self.assertEqual(cold.cold_event_proof(old,normal,f,124,due+407,app_due-100,[0]),
                         alarm.event_proof(normal,f,124,due+407))
        self.assertNotIn('clockBoundary',old)
        for offset in (-1,101):
            ff,dd,r,ee=self.boundary_fixture()
            self.reject(lambda:cold.cold_event_proof(r,ee,ff,124,due+407,dd+offset,[0]))
            self.assertEqual(r['clockBoundaryRejection']['registeredElapsedFromAppDueMs'],offset)
            self.assertIn('eventFailureDiagnostic',r);self.assertNotIn('clockBoundary',r)
        for bad in ([1],[],[0,0]):
            ff,dd,r,ee=self.boundary_fixture()
            self.reject(lambda:cold.cold_event_proof(r,ee,ff,124,due+407,dd,bad))
        for key,value in (('wake',[due-2]),('wake',[due-1,due-1]),
                          ('processStarts',[(due-1,124,'broadcast',alarm.RECEIVER)]),
                          ('processStarts',[(due+10,125,'broadcast',alarm.RECEIVER)]),
                          ('processStarts',[(due+10,124,'activity',alarm.RECEIVER)]),
                          ('processStarts',[(due+10,124,'broadcast',alarm.ACTIVITY)]),
                          ('enqueue',[(due+407,125)]),('enqueue',[(due+5001,124)])):
            ff,dd,r,ee=self.boundary_fixture();ee[key]=value
            self.reject(lambda:cold.cold_event_proof(r,ee,ff,124,due+407,dd,[0]))
            self.assertNotIn('clockBoundary',r)
        ff,dd,r,ee=self.boundary_fixture()
        self.reject(lambda:cold.cold_event_proof(r,ee,ff,124,due-1,dd,[0]))

        for key,value in (('registeredElapsedFromAppDueMs',-1),('registeredElapsedFromAppDueMs',101),
                          ('registeredElapsedFromAppDueMs',True),('preIndex',0),('postIndex',1),
                          ('offsetMinusOneSamples',0),('constantClockOffsetProven',True),('source','unknown')):
            bad=copy.deepcopy(report);bad['clockBoundary'][key]=value;self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);del bad['clockBoundary'];self.reject(lambda:cold.replay(bad))
        bad=copy.deepcopy(report);bad['events']['wakeFromDueMs']=0;self.reject(lambda:cold.replay(bad))
        for i,key,value in ((0,'rtcFromDueMs',-170002),(1,'alarmIdentitySame',False),(1,'processAbsent',False),
                            (1,'elapsedFromDueMs',0),(2,'processAbsent',True),(2,'elapsedFromDueMs',990),
                            (2,'hostBeforeMs',100)):
            bad=copy.deepcopy(report);bad['timeline'][i][key]=value;self.reject(lambda:cold.replay(bad))

    def test_exceptional_post_rechecks_same_actual_events_and_full_measurement(self):
        f,app_due,host,ev=self.boundary_fixture();due=f['dueEpoch']
        host['events']=cold.cold_event_proof(host,ev,f,124,due+407,app_due,[0])
        delivery={'receiverPid':124,'notificationEpoch':due+407,'killEpoch':due-170000,'wakeEpoch':due-1,
                  'processEpoch':due+10,'enqueueEpoch':due+407,
                  'boundaryRegisteredElapsed':app_due,'boundaryHostReceipt':host}
        old,validated=cold.boundary_delivery(delivery,f)
        self.assertEqual(validated,host)
        for key,value in (('boundaryRegisteredElapsed',app_due-1),('wakeEpoch',due),('receiverPid',123),
                          ('notificationEpoch',due+408),('killEpoch',due)):
            bad=copy.deepcopy(delivery);bad[key]=value;self.reject(lambda:cold.boundary_delivery(bad,f))
        bad=copy.deepcopy(delivery);del bad['boundaryHostReceipt'];self.reject(lambda:cold.boundary_delivery(bad,f))

        class Device:
            def __init__(self):
                self.pid=124;self.boot_value=f['rest']['boot'];self.timestamp=due+407;self.active41=None
                self.events_value=copy.deepcopy(ev);self.wake_bit=0
            def pids(self):return [self.pid]
            def boot(self):return self.boot_value
            def offline(self):pass
            def note(self,i=42):return self.timestamp if i==42 else self.active41
            def raw_event_rows(self):
                rows=[]
                for stamp in self.events_value['wake']:
                    rows.append((stamp,1,1,'I','device_idle_wake_from_idle',f'[{self.wake_bit},{TAG}]'))
                for stamp,pid,hosting,component in self.events_value['processStarts']:
                    rows.append((stamp,1,1,'I','am_proc_start',f'[0,{pid},{f["appUid"]},{alarm.PKG},{hosting},{component}]'))
                for stamp,pid in self.events_value['enqueue']:
                    rows.append((stamp,1,1,'I','notification_enqueue',f'[{f["appUid"]},{pid},{alarm.PKG},42,NULL,0,private,0,1]'))
                return rows
        app={'schemaVersion':1,'sameGenerationDelivered':True,'receiverProcess':124,
             'notificationEpoch':due+407,'measurementSeconds':cold.DURATION,'actualAndroidNetworkAbsent':True}
        receipt=cold.post_boundary_inspection(Device(),f,old,host,app)
        self.assertEqual(receipt['events'],host['events']);self.assertEqual(receipt['measurementSeconds'],cold.DURATION)
        self.assertEqual(receipt['clockBoundary'],host['clockBoundary'])
        for key,value in (('measurementSeconds',cold.DURATION-1),('measurementSeconds',cold.DURATION+6),
                          ('notificationEpoch',due+406),('receiverProcess',125),
                          ('sameGenerationDelivered',False),('actualAndroidNetworkAbsent',False)):
            bad=copy.deepcopy(app);bad[key]=value
            self.reject(lambda:cold.post_boundary_inspection(Device(),f,old,host,bad))
        for key,value in (('pid',125),('boot_value',2),('timestamp',due+408),('active41',due),('wake_bit',1),
                          ('events_value',{'wake':[due-2],'processStarts':ev['processStarts'],'enqueue':ev['enqueue']})):
            dev=Device();setattr(dev,key,value);self.reject(lambda:cold.post_boundary_inspection(dev,f,old,host,app))
        marker=cold.boundary_inspection_marker(old,host,receipt['measurementSeconds'])
        self.assertTrue(cold.replay_boundary_inspection_marker(marker,old,host))
        for key,value in (('measurementSeconds',179),('notificationEpoch',due+408),('receiverPid',123),
                          ('schemaVersion',True),('kind','unknown')):
            bad=copy.deepcopy(marker);bad[key]=value
            self.reject(lambda:cold.replay_boundary_inspection_marker(bad,old,host))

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
