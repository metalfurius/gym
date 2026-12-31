#!/usr/bin/env python3
"""Pure closed controls for the ordinary 180-second cold alarm gate."""
import contextlib
import copy
import importlib.util
import io
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest import mock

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

    def test_red_run_explains_itself_with_closed_numbers_only(self):
        report=cold.empty_receipt();report['failure']='cold-delivery-missing'
        report['timeline']=[{'rtcFromDueMs':n,'elapsedFromDueMs':n,'processAbsent':True,'hostBeforeMs':1,'secret':'x'} for n in range(6)]
        line=cold.alarm.failure_line(report)
        self.assertTrue(line.startswith('Closed alarm failure: '))
        shown=json.loads(line.split(': ',1)[1])
        self.assertEqual(shown['failure'],'cold-delivery-missing');self.assertEqual(shown['samples'],6)
        self.assertEqual([x['rtcFromDueMs'] for x in shown['lastSamples']],[2,3,4,5])
        self.assertNotIn('secret',line);self.assertNotIn('hostBeforeMs',line)
        self.assertEqual(shown['clockLabelOffsets'],{'0':6})

    def test_one_ms_label_needs_its_own_witness_but_not_beside_the_due_time(self):
        def timeline(offsets):
            elapsed=[-3000,-2000,-1000,-400,300]
            return [{'rtcFromDueMs':e+o,'elapsedFromDueMs':e,'processAbsent':e<0,'alarmIdentitySame':True if e<0 else None}
                    for e,o in zip(elapsed,offsets)]
        for witness in range(5):
            offsets=[0]*5;offsets[witness]=-1
            proof=cold.boundary_evidence(0,timeline(offsets))
            self.assertEqual((proof['offsetMinusOneSamples'],proof['offsetZeroSamples']),(1,4))
            self.assertTrue(cold.replay_boundary(proof,timeline(offsets)))
        for offsets in ([0]*5,[0,-2,0,-1,0],[1,-1,0,0,0]):self.reject(lambda:cold.boundary_evidence(0,timeline(offsets)))
        late=timeline([-1,0,0,0,0]);late[3]['processAbsent']=False;self.reject(lambda:cold.boundary_evidence(0,late))
        late=timeline([-1,0,0,0,0]);late[2]['alarmIdentitySame']=None;self.reject(lambda:cold.boundary_evidence(0,late))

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


class ColdMainPhases(unittest.TestCase):
    """Actual main() host, inspection and cleanup phases over one simulated
    device and clock. Pure control: never an emulator or delivery proof."""
    ENV={'GYM_LOCAL_COLD_ALARM':'disposable-api36-cold-180-only','GYM_LOCAL_TIMER_SCENARIO':'ordinary-cold-alarm',
         'GYM_LOCAL_DOZE_ALARM':'disposable-api36-demo-only','GYM_LOCAL_DOZE_START_PROBE':'','GCLOUD_PROJECT':'demo-gym-sync',
         'FIREBASE_AUTH_EMULATOR_HOST':'127.0.0.1:9099','FIRESTORE_EMULATOR_HOST':'127.0.0.1:8189'}

    def journey(self,wake=-1,offset=0,skew=-1,bit=0,measurement=180,edit_delivery=None,inspect=True,edit_marker=None):
        f=copy.deepcopy(FIXTURE);f['rest']['duration']=cold.DURATION
        start,boot_start=f['rest']['startEpoch'],f['rest']['startElapsed']
        due=f['dueEpoch']=start+cold.DURATION*1000;end=boot_start+cold.DURATION*1000+offset
        sim=SimpleNamespace(ms=2000.0,killed=False,cleaned=False)
        relative=lambda:boot_start+sim.ms-end
        venue=({'deepEnabled':True,'lightEnabled':True,'forceIdle':False,'screenOn':True,'charging':True,
                'deepState':'ACTIVE','lightState':'ACTIVE'},{'idle':False,'powered':True,'wakefulness':'Awake'},
               {'updatesStopped':False,'AC':False,'USB':True,'Wireless':False,'Dock':False},'ACTIVE')
        def rows():
            out=[(start-1000,1,1,'I','am_proc_start',f'[0,{f["startProcess"]},{f["appUid"]},{alarm.PKG},top-activity,{alarm.ACTIVITY}]')]
            if relative()>=0:out.append((due+wake,1,1,'I','device_idle_wake_from_idle',f'[{bit},{TAG}]'))
            if relative()>=10:out.append((due+10,1,1,'I','am_proc_start',f'[0,124,{f["appUid"]},{alarm.PKG},broadcast,{alarm.RECEIVER}]'))
            if relative()>=407:out.append((due+407,1,1,'I','notification_enqueue',f'[{f["appUid"]},124,{alarm.PKG},42,NULL,0,private,0,1]'))
            return out
        class Device:
            def __init__(self,serial=None):self.adb=SimpleNamespace(inspection={'policy':{}},snapshot=lambda:copy.deepcopy(venue))
            def alarm(self):
                sim.ms+=1;elapsed=int(boot_start+sim.ms);head=f'  nowRTC={elapsed-end+due+skew}=x nowELAPSED={elapsed}\n\n'
                if relative()>=0 or sim.cleaned:return head
                return head+(f'  Next wake from idle: Alarm{{b34ca type 0 origWhen {due} whenElapsed {end} {alarm.PKG}}}\n'
                    f'    tag={TAG}\n    type=RTC_WAKEUP origWhen=x window=0 exactAllowReason=permission repeatInterval=0 count=0 flags=0x3\n'
                    f'    whenElapsed=+3m maxWhenElapsed=+3m\n    Alarm clock:\n      triggerTime=x\n'
                    f'      showIntent=PendingIntent{{abc: PendingIntentRecord{{a012 {alarm.PKG} startActivity}}}}\n'
                    f'    operation=PendingIntent{{def: PendingIntentRecord{{b012 {alarm.PKG} broadcastIntent}}}}\n\n')
            def cmd(self,*args,**_):
                if args[:2]==('am','kill'):sim.killed=True
                if args[:3]!=('cmd','notification','list') or sim.cleaned:return ''
                return f'0|{alarm.PKG}|{42 if relative()>=407 else 41}|null|{f["appUid"]}\n'
            def pids(self):return [124] if relative()>=10 else [] if sim.killed else [f['startProcess']]
            def pid(self):return bool(self.pids())
            def boot(self):return f['rest']['boot']
            def offline(self):pass
            def note(self,i=42):return due+407 if i==42 and relative()>=407 and not sim.cleaned else None
            def own_notification_ids(self):return alarm.owned_notification_ids(self.cmd('cmd','notification','list'))
            def raw_event_rows(self,timeout=20):return rows()
            def events(self,since,fixture):return alarm.events_from_rows(rows(),since,fixture)
        stream=lambda device,path:SimpleNamespace(complete_rows=rows,close=lambda:None)
        def sleep(seconds):sim.ms+=max(0,seconds)*1000
        result={}
        with tempfile.TemporaryDirectory() as root,mock.patch.dict(os.environ,self.ENV), \
                mock.patch.object(cold,'time',SimpleNamespace(monotonic=lambda:sim.ms/1000,sleep=sleep)), \
                mock.patch.object(cold,'ColdDevice',Device),mock.patch.object(alarm,'EventStream',stream), \
                mock.patch.object(alarm,'require_job_remaining',lambda window,need:600000), \
                mock.patch.object(cold.policy,'read_job_window',lambda path:{}), \
                mock.patch.object(cold.policy,'policy_facts',lambda a,b:{'policy':{}}):
            root=Path(root);delivery=root/'delivery';marker=root/'delivery.boundary-inspection.json'
            def main(name,*extra):
                out=io.StringIO();code=0
                argv=['run-cold-alarm.py','--serial','fake','--private-fixture',str(root/'fixture'),
                      '--private-job-window','unused','--private-delivery',str(delivery),*extra]
                with mock.patch.object(sys,'argv',argv),contextlib.redirect_stdout(out),contextlib.redirect_stderr(io.StringIO()):
                    try:cold.main()
                    except SystemExit as stop:code=stop.code
                result[name]=json.loads(out.getvalue());self.assertEqual(code,1 if result[name].get('failure') else 0)
                return code==0
            def write(name,value):(root/name).write_text(json.dumps(value));return str(root/name)
            write('fixture',f);(root/'registration').write_text(Device().alarm())
            if not main('host','--private-registration',str(root/'registration')):return result
            self.assertEqual(result['host']['failure'],None)
            if edit_delivery:
                private=json.loads(delivery.read_text());edit_delivery(private);delivery.write_text(json.dumps(private))
            app=write('app',{'schemaVersion':1,'sameGenerationDelivered':True,'receiverProcess':124,'notificationEpoch':due+407,
                'measurementSeconds':measurement,'actualAndroidNetworkAbsent':True})
            if inspect and not main('inspection','--post-inspection','--private-app-proof',app):return result
            result['marker']=marker.exists()
            if edit_marker:
                private=json.loads(marker.read_text());edit_marker(private);marker.write_text(json.dumps(private))
            sim.cleaned=True
            main('cleanup','--post-cleanup','--private-app-proof',write('cleanup',{'schemaVersion':1,'ownedDraftCleaned':True,
                'settingsRestored':True,'notificationsRemoved':True,'receiverProcess':124}))
            printed=json.dumps([result[k] for k in ('host','inspection','cleanup') if k in result])
            for private in (TAG,f['rest']['generation'],f['rest']['owner'],alarm.PKG,str(due),str(due+407),'"receiverPid"'):
                self.assertNotIn(private,printed)
        return result

    def test_minus_one_completes_all_phases_with_its_own_proof(self):
        r=self.journey()
        self.assertEqual([r[k].get('failure') for k in ('host','inspection','cleanup')],[None]*3)
        self.assertEqual(r['host']['events']['wakeFromDueMs'],-1)
        self.assertEqual(r['inspection']['clockBoundary'],r['host']['clockBoundary'])
        self.assertIs(r['marker'],True);self.assertIs(r['cleanup']['clockBoundaryInspectionVerified'],True)

    def test_nonnegative_keeps_the_original_receipts(self):
        for wake in (0,5):
            r=self.journey(wake=wake,measurement=179) # original allowance, unchanged
            self.assertEqual([r[k].get('failure') for k in ('host','inspection','cleanup')],[None]*3)
            self.assertIs(r['marker'],False)
            for phase in ('host','inspection','cleanup'):self.assertNotIn('clockBoundary',r[phase])

    def test_host_rejections_keep_original_red_and_exact_reason(self):
        for change,reason in (({'offset':-1},'cold-boundary-registered-app-due-offset'),
                              ({'skew':-2},'cold-boundary-offset-incompatible'),
                              ({'skew':1},'cold-boundary-offset-incompatible'),
                              ({'skew':0},'cold-boundary-bracket-incompatible'),
                              ({'bit':1},'cold-boundary-wake-bit')):
            r=self.journey(**change);self.assertEqual(set(r),{'host'})
            self.assertEqual(r['host']['failure'],'cold-receiver-order-or-identity')
            self.assertEqual(r['host']['clockBoundaryRejection']['reason'],reason,change)
            self.assertNotIn('clockBoundary',r['host'])
        # Beyond +100 ms the unchanged original registration check rejects first.
        self.assertEqual(self.journey(offset=101)['host']['failure'],'not-owned-exact-alarm-clock')
        self.assertIsNone(self.journey(offset=100)['cleanup'].get('failure'))
        r=self.journey(wake=-2);self.assertEqual(r['host']['failure'],'cold-receiver-order-or-identity')
        self.assertNotIn('clockBoundaryRejection',r['host'])

    def test_later_phases_cannot_skip_or_replace_the_boundary_proof(self):
        self.assertEqual(self.journey(measurement=179)['inspection']['failure'],'cold-boundary-persisted-inspection-invalid')
        r=self.journey(edit_delivery=lambda d:d.update(boundaryRegisteredElapsed=d['boundaryRegisteredElapsed']+1))
        self.assertEqual(r['inspection']['failure'],'cold-boundary-private-delivery-replay')
        r=self.journey(edit_delivery=lambda d:(d.pop('boundaryRegisteredElapsed'),d.pop('boundaryHostReceipt')))
        self.assertEqual(r['inspection']['failure'],'cold-receiver-order-or-identity')
        self.assertIsNotNone(self.journey(inspect=False)['cleanup']['failure'])
        r=self.journey(edit_marker=lambda m:m.update(measurementSeconds=179))
        self.assertEqual(r['cleanup']['failure'],'cold-boundary-inspection-marker')


if __name__=='__main__':unittest.main()
