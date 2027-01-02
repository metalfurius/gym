#!/usr/bin/env python3
"""Synthetic source-shaped parser/replay controls; not device evidence."""
import ast
import copy
import importlib.util
import json
import re
import unittest
from pathlib import Path
from unittest import mock

spec=importlib.util.spec_from_file_location('alarm_qa',Path(__file__).with_name('run-doze-alarm.py'))
alarm=importlib.util.module_from_spec(spec);spec.loader.exec_module(alarm)
FIXTURE={'rest':{'owner':'SyntheticOwnerIdentifier123456','capture':'00000000-0000-0000-0000-000000000001',
                 'exercise':0,'set':0,'generation':'00000000-0000-0000-0000-000000000002',
                 'duration':1980,'startElapsed':10000,'startEpoch':1700000000000,'accumulated':0,
                 'running':True,'notified':False,'boot':1,'scheduled':True},
         'dueEpoch':1700001980000,'appUid':10123,'originalCapture':'00000000-0000-0000-0000-000000000003',
         'originalHash':'a'*64,'routine':'00000000-0000-0000-0000-000000000004',
         'restoreDefault':'60','restoreLast':'60','startProcess':123}
DUE=FIXTURE['dueEpoch'];END=FIXTURE['rest']['startElapsed']+1980000; TAG=alarm.TAG_PREFIX+FIXTURE['rest']['generation']
SRC=f"""Current Alarm Manager state:
  nowRTC=1700000000000=2023-01-01 00:00:00.000 nowELAPSED=10000

  Idle mode state:
    Idling until: Alarm{{a24bc type 2 origWhen 1300000 whenElapsed 1300000 android}}
    tag=*walarm*:DeviceIdleController.deep
    type=ELAPSED_REALTIME_WAKEUP origWhen=+21m30s0ms window=0 repeatInterval=0 count=0 flags=0x10
    whenElapsed=+21m30s0ms maxWhenElapsed=+21m30s0ms
    listener=synthetic

  Next wake from idle: Alarm{{b34ca type 0 origWhen {DUE} whenElapsed {END} {alarm.PKG}}}
    tag={TAG}
    type=RTC_WAKEUP origWhen=2023-01-01 00:33:00.000 window=0 exactAllowReason=permission repeatInterval=0 count=0 flags=0x3
    whenElapsed=+33m0s0ms maxWhenElapsed=+33m0s0ms
    Alarm clock:
      triggerTime=2023-01-01 00:33:00.000
      showIntent=PendingIntent{{abc: PendingIntentRecord{{a012 {alarm.PKG} startActivity}}}}
    operation=PendingIntent{{def: PendingIntentRecord{{b012 {alarm.PKG} broadcastIntent}}}}

  Past-due non-wakeup alarms: (none)
"""

def event(t,tag,body):return f'{t//1000:19d}.{t%1000:03d} {1234:5d} {5678:5d} I {tag}: {body}'

class Tests(unittest.TestCase):
    def reject(self,fn):
        with self.assertRaises(alarm.Rejected):fn()
    def test_exact_private_fixture(self):
        self.assertEqual(alarm.fixture(json.dumps(FIXTURE),1980),FIXTURE)
        for key,value in [('startElapsed',True),('duration',1979),('owner',''),('capture',FIXTURE['originalCapture']),
                          ('generation','other'),('running',1),('scheduled',False),('notified',True),('accumulated',1)]:
            f=copy.deepcopy(FIXTURE);f['rest'][key]=value
            self.reject(lambda:alarm.fixture(json.dumps(f),1980))
        f=copy.deepcopy(FIXTURE);f['dueEpoch']+=101;self.reject(lambda:alarm.fixture(json.dumps(f),1980))
        self.reject(lambda:alarm.fixture(json.dumps(FIXTURE).replace('"appUid": 10123','"appUid": 10123,"appUid": 10124'),1980))
    def test_owned_alarm_and_idle_target(self):
        self.assertEqual(alarm.same_alarm(SRC,FIXTURE)['whenElapsed'],END)
        original=alarm.same_alarm(SRC,FIXTURE)
        for changed in (SRC.replace('b34ca type','b34cb type'),SRC.replace('def: PendingIntentRecord','dff: PendingIntentRecord'),
                        SRC.replace('b012 ', 'b013 '),SRC.replace('a012 ', 'a013 ')):
            self.reject(lambda:alarm.same_alarm(changed,FIXTURE,original=original))
        self.assertEqual(alarm.idle_target(SRC),1300000)
        self.assertEqual(alarm.clock(SRC),(1700000000000,10000))
        for changed in (SRC.replace(TAG,'*walarm*:foreign'),SRC.replace(alarm.PKG,'other.app'),
                        SRC.replace('flags=0x3','flags=0x1'), SRC.replace('type 0 origWhen','type 2 origWhen'),
                        SRC.replace('window=0 exact','window=+1s0ms exact'), SRC.replace('repeatInterval=0 count=0 flags=0x3','repeatInterval=5 count=0 flags=0x3'),
                        SRC.replace('Alarm clock:','Not an alarm clock:'),SRC.replace(f'origWhen {DUE}',f'origWhen {DUE+1}'),
                        SRC.replace(f'whenElapsed {END}',f'whenElapsed {END+101}'),SRC.replace('operation=PendingIntent','listener=PendingIntent'),
                        SRC+SRC):
            self.reject(lambda:alarm.same_alarm(changed,FIXTURE))
        self.reject(lambda:alarm.idle_target(SRC.replace('flags=0x10','flags=0x1')))
        self.reject(lambda:alarm.idle_target(SRC.replace('DeviceIdleController.deep','other')))
        self.reject(lambda:alarm.clock(SRC+SRC))
    def test_events_fixed_binding(self):
        rows=[event(DUE-100000,'device_idle','[0,alarm]'),
              event(DUE,'device_idle_wake_from_idle',f'[0,{TAG}]'),
              event(DUE+1,'am_proc_start',f'[0,124,10123,{alarm.PKG},broadcast,{alarm.RECEIVER}]'),
              event(DUE+5,'notification_enqueue',f'[10123,124,{alarm.PKG},42,NULL,0,private,0,1]')]
        expected={'alarmActive':[DUE-100000],'wake':[DUE],'enqueue':[(DUE+5,124)],
                  'processStarts':[(DUE+1,124,'broadcast',alarm.RECEIVER)]}
        self.assertEqual(alarm.events('\n'.join(rows)+'\n',DUE-200000,FIXTURE),expected)
        self.assertEqual(alarm.events('\n'.join(rows)+'\n',DUE+6,FIXTURE),{k:[] for k in expected})
        proof=alarm.event_proof(expected,FIXTURE,124,DUE+6)
        self.assertEqual(proof['receiverStartFromDueMs'],1)
        for bad in (rows[1].replace('[0,','[2,'),rows[2].replace('10123','10124'),rows[3].replace('10123','10124'),
                    rows[3].replace('NULL','non-null'),rows[3].replace(',0,1]',',1,1]'),rows[3].replace(',0,1]',',0,0]'),'bogus raw secret'):
            self.reject(lambda:alarm.events(bad+'\n',DUE-200000,FIXTURE))
        for key,value in [('wake',[]),('wake',[DUE-1]),('enqueue',[(DUE+5,123)]),('enqueue',[(DUE+5,124),(DUE+6,124)]),
                          ('processStarts',[(DUE+1,124,'activity',alarm.ACTIVITY)]),('processStarts',[(DUE+1,125,'broadcast',alarm.RECEIVER)]),
                          ('processStarts',[(DUE-1,124,'broadcast',alarm.RECEIVER)])]:
            broken=copy.deepcopy(expected);broken[key]=value
            self.reject(lambda:alarm.event_proof(broken,FIXTURE,124,DUE+6))
        self.reject(lambda:alarm.event_proof(expected,FIXTURE,FIXTURE['startProcess'],DUE+6))

    def test_wake_is_measured_on_the_clock_that_fires_the_alarm(self):
        ms=alarm.NS_PER_MS
        # Observed API36 shape (kernel 6.6): eight bases per CPU, four clocks.
        def bases(real,boot=0,mono=0,cpus=2,names=('ktime_get','ktime_get_real','ktime_get_boottime','ktime_get_clocktai')):
            value={'ktime_get':mono,'ktime_get_real':real,'ktime_get_boottime':boot,'ktime_get_clocktai':real}
            return 'Timer List Version: v0.9\n'+''.join(f'cpu: {cpu}\n'+''.join(
                f' clock {ix}:\n  .base:       0000000000000000\n  .index:      {ix}\n  .resolution: 1 nsecs\n'
                f'  .get_time:   {name}\n  .offset:     {value[name]} nsecs\nactive timers:\n' for ix,name in enumerate(names*2)) for cpu in range(cpus))
        actual=1798905541251087945
        self.assertEqual(alarm.boot_clock_offset(bases(actual)),actual)
        self.assertEqual(alarm.boot_clock_offset(bases(actual,boot=7*ms)),actual-7*ms)
        for bad in (bases(actual,mono=1),bases(actual,names=('ktime_get','ktime_get_real')),bases(5,boot=6),
                    bases(actual).replace(str(actual),str(actual+1),1),bases(actual).replace('ktime_get_boottime','ktime_get_other',1),'x'):
            self.reject(lambda:alarm.boot_clock_offset(bad))
        # The registration truncates both clocks: whenElapsed = due-(floor(wall)-floor(boot)).
        def row(ns,body=f'[0,{TAG}]',name='device_idle_wake_from_idle'):
            return f'{ns//10**9:19d}.{ns%10**9:09d}  1234  1235 I {name}: {body}'
        when=END;due=DUE
        def measured(fraction,late):
            """Wall clock ahead of its whole-ms relation by -fraction; wake late ns after whenElapsed."""
            offset=(due-when)*ms-fraction;wake=when*ms+late+offset
            raw=alarm.EVENT_HEADER+'\n'+row(wake-9*ms,'[0,*walarm*:foreign]')+'\n'+row(wake)+'\n'
            return wake,raw,alarm.wake_measure(FIXTURE,when,offset,wake)
        # On time on the boot clock although its wall label reads due-1.
        wake,raw,m=measured(400000,100000)
        self.assertEqual((m['wakeFromAlarmDueNs'],m['wallDueFromAlarmDueNs'],m['wakeLabelFromDueMs']),(100000,400000,-1))
        self.assertTrue(alarm.replay_wake_measure(m))
        self.assertEqual(alarm.owned_wake_ns(raw,FIXTURE,due-1),wake)
        # Exactly on time is the limit. One ns before is early, whatever its label.
        self.assertTrue(alarm.replay_wake_measure(measured(400000,0)[2]))
        self.reject(lambda:alarm.replay_wake_measure(measured(400000,-1)[2]))
        early=measured(-300000,-1)[2]
        self.assertEqual(early['wakeLabelFromDueMs'],0);self.reject(lambda:alarm.replay_wake_measure(early))
        # No registration can differ by one ms or more, so due-2 cannot pass.
        for fraction in (-ms,ms,2*ms):self.reject(lambda:alarm.replay_wake_measure(measured(fraction,1)[2]))
        self.assertTrue(alarm.replay_wake_measure(measured(ms-1,0)[2]))
        for late in range(0,2*ms,99991):
            for fraction in (-ms+1,-1,0,1,ms-1):self.assertGreaterEqual(measured(fraction,late)[2]['wakeLabelFromDueMs'],-1)
        for bad in (raw+row(wake+1)+'\n',raw.replace(TAG,TAG+'x'),raw.replace('[0,'+TAG,'[2,'+TAG),raw.replace(' I ',' W '),
                    alarm.EVENT_HEADER+'\n',re.sub(r'[0-9]{6}( +1234 )',r'\1',raw)):
            self.reject(lambda:alarm.owned_wake_ns(bad,FIXTURE,due-1))
        self.reject(lambda:alarm.owned_wake_ns(raw,FIXTURE,due)) # not the event of the stream
        # Only the wake clause moves to the boot clock; the rest stays as it was.
        ev={'alarmActive':[],'wake':[due-1],'enqueue':[(due+5,124)],'processStarts':[(due+1,124,'broadcast',alarm.RECEIVER)]}
        self.reject(lambda:alarm.event_proof(ev,FIXTURE,124,due+6))
        self.assertEqual(alarm.event_proof(ev,FIXTURE,124,due+6,m)['wakeFromDueMs'],-1)
        for changed in ({'wake':[due]},{'wake':[due-2]},{'processStarts':[(due-1,124,'broadcast',alarm.RECEIVER)]},
                        {'processStarts':[(due+1,124,'activity',alarm.ACTIVITY)]},{'enqueue':[(due,124)]},{'enqueue':[(due+5,125)]}):
            self.reject(lambda:alarm.event_proof({**ev,**changed},FIXTURE,124,due+6,m))
        self.reject(lambda:alarm.event_proof(ev,FIXTURE,124,due-1,m));self.reject(lambda:alarm.event_proof(ev,FIXTURE,FIXTURE['startProcess'],due+6,m))
        self.reject(lambda:alarm.event_proof(ev,FIXTURE,124,due+6,{**m,'wakeFromAlarmDueNs':-1}))
        # A process that started before the wake is not the one it woke.
        self.reject(lambda:alarm.event_proof({**ev,'wake':[due+2]},FIXTURE,124,due+6))
        self.reject(lambda:alarm.event_proof({**ev,'wake':[due+2]},FIXTURE,124,due+6,
            {**m,'wakeFromAlarmDueNs':2900000,'wakeLabelFromDueMs':2}))
        # The same wiring as the real run, with a device that answers from ns.
        class Device:
            def __init__(self,offset,ns):self.offset=offset;self.ns=ns
            def clock_offset(self):return self.offset
            def wake_ns(self,f,wake_ms):return alarm.owned_wake_ns(row(self.ns)+'\n',f,wake_ms)
        for fraction,late,good in ((400000,100000,True),(400000,-1,False),(-300000,-1,False),(-300000,0,True),(0,7*ms,True),(0,-5*ms,False)):
            offset=(due-when)*ms-fraction;ns=when*ms+late+offset;seen={**ev,'wake':[ns//ms]}
            got=alarm.measured_wake(Device(offset,ns),FIXTURE,when,offset,seen)
            self.assertEqual((got['wakeFromAlarmDueNs'],got['wallDueFromAlarmDueNs']),(late,fraction))
            if good:self.assertTrue(alarm.replay_wake_measure(got))
            else:self.reject(lambda:alarm.replay_wake_measure(got))
            self.reject(lambda:alarm.measured_wake(Device(offset+1,ns),FIXTURE,when,offset,seen))
            self.reject(lambda:alarm.measured_wake(Device(offset,ns+ms),FIXTURE,when,offset,seen))
            alarm.require_clock_relation(FIXTURE,when,offset)
        for count in ([],[due,due]):self.assertIsNone(alarm.measured_wake(Device(1,1),FIXTURE,when,1,{**ev,'wake':count}))
        for fraction in (ms,-ms):self.reject(lambda:alarm.require_clock_relation(FIXTURE,when,(due-when)*ms-fraction))
        source=Path(alarm.__file__).read_text()
        for line in ("clock_offset=device.clock_offset();require_clock_relation(f,owned['whenElapsed'],clock_offset)\n        kill_raw=",
                     "measure=report['wakeMeasure']=measured_wake(device,f,owned['whenElapsed'],clock_offset,ev)\n"
                     "        if measure is not None:replay_wake_measure(measure)\n"
                     "        report['events']=prove_event_with_diagnostic(report,ev,f,receiver_pid,delivered,measure)\n",
                     "'enqueueEpoch':ev['enqueue'][0][0],'wakeMeasure':measure}",
                     "delivery['receiverPid'],delivery['notificationEpoch'],delivery['wakeMeasure'])==report['events']",
                     "    try:return event_proof(ev,f,receiver_pid,delivered,measure)\n",
                     "self.cmd('su','0','cat','/proc/timer_list')","'-v','nsec','-d','-s',WAKE_TAG+':I')"):
            self.assertEqual(source.count(line),1)

    def test_inspection_after_delivery_keeps_the_same_measure(self):
        due=DUE;measure={'schemaVersion':1,'clock':'CLOCK_BOOTTIME','resolutionNs':1,'wakeFromAlarmDueNs':100000,
                         'wallDueFromAlarmDueNs':400000,'wakeLabelFromDueMs':-1,'registeredElapsedFromAppDueMs':0}
        ev={'alarmActive':[],'wake':[due-1],'enqueue':[(due+5,124)],'processStarts':[(due+1,124,'broadcast',alarm.RECEIVER)]}
        class Device:
            def pids(self):return [124]
            def boot(self):return FIXTURE['rest']['boot']
            def offline(self):pass
            def note(self,number=42):return due+6 if number==42 else None
            def events(self,since,f):return ev
        proof={'schemaVersion':1,'sameGenerationDelivered':True,'receiverProcess':124,'notificationEpoch':due+6,
               'measurementSeconds':1980,'actualAndroidNetworkAbsent':True}
        delivery={'receiverPid':124,'notificationEpoch':due+6,'killEpoch':due-100000,'wakeEpoch':due-1,'processEpoch':due+1,
                  'enqueueEpoch':due+5,'wakeMeasure':measure}
        self.assertEqual(alarm.post_check(Device(),FIXTURE,delivery,proof,False)['events']['wakeFromDueMs'],-1)
        # Without the measure, as the short gate calls it, the label still decides.
        plain={k:v for k,v in delivery.items() if k!='wakeMeasure'};self.reject(lambda:alarm.post_check(Device(),FIXTURE,plain,proof,False))
        for bad in ({**delivery,'wakeMeasure':None},{**delivery,'wakeMeasure':{**measure,'wakeFromAlarmDueNs':-1}},{**delivery,'other':1},
                    {**delivery,'wakeEpoch':due},None):
            self.reject(lambda:alarm.post_check(Device(),FIXTURE,bad,proof,False))

    def test_canonical_event_format(self):
        r=event(DUE,'device_idle','[0,alarm]')
        line=alarm.EVENT_HEADER+'\n'+r+'\n'+r+'\n'
        rows=alarm.event_rows(line)
        self.assertEqual(len(rows),2);self.assertEqual(rows[0],rows[1])
        for bad in (r.lstrip(' ')+'\n',r[1:]+'\n',' '+r+'\n',r.replace(' 1234','\t1234')+'\n',
                    r.replace(' I ',' W ')+'\n',r.replace('device_idle','other_event')+'\n',
                    r.replace('[0,alarm]','private')+'\n',r+'\n\n',r+'\n'+alarm.EVENT_HEADER+'\n',
                    '--------- unknown\n'+r+'\n',r,r+'\n'+event(DUE-1,'device_idle','[0,alarm]')+'\n'):
            self.reject(lambda:alarm.event_rows(bad))
        self.assertEqual(alarm.event_rows(''),[])

    def test_start_probe_marker_and_prefix(self):
        t=FIXTURE['rest']['startEpoch']
        earlier=event(t-1500,'am_proc_start',f'[0,122,10123,{alarm.PKG},activity,{alarm.ACTIVITY}]')
        marker=event(t-1000,'am_proc_start',f'[0,123,10123,{alarm.PKG},top-activity,{alarm.ACTIVITY}]')
        stream=alarm.event_rows(earlier+'\n'+marker+'\n')
        selected=alarm.probe_marker(stream,FIXTURE)
        self.assertEqual(selected,(t-1000,123,'top-activity',alarm.ACTIVITY))
        self.assertIsNone(alarm.probe_marker(alarm.event_rows(earlier+'\n'),FIXTURE))
        suffix=event(t,'device_idle','[0,alarm]')
        dump=alarm.event_rows(earlier+'\n'+marker+'\n'+suffix+'\n')
        final=alarm.event_rows(earlier+'\n'+marker+'\n'+suffix+'\n'+suffix+'\n')
        self.assertTrue(alarm.ordered_prefix(stream,dump));self.assertTrue(alarm.ordered_prefix(dump,final))
        self.assertFalse(alarm.ordered_prefix(dump,stream));self.assertFalse(alarm.ordered_prefix(stream,dump[1:]))
        self.assertFalse(alarm.ordered_prefix(final,dump))
        for bad in (marker,event(t,'am_proc_start',f'[0,124,10123,{alarm.PKG},activity,{alarm.ACTIVITY}]'),
                    event(t,'device_idle_wake_from_idle',f'[0,{TAG}]'),
                    event(t,'notification_enqueue',f'[10123,123,{alarm.PKG},42,NULL,0,private,0,1]')):
            self.reject(lambda:alarm.probe_marker(alarm.event_rows(earlier+'\n'+marker+'\n'+bad+'\n'),FIXTURE))

    def test_start_probe_receipt_and_cleanup(self):
        p={'horizonMs':1800000,'minimumFuzzMs':120000,'maximumFuzzMs':900000}
        report=alarm.empty_start_probe(FIXTURE,p,{'initialBudgetSeconds':3600})
        report.update(initialFuturityMs=1979000,finalFuturityMs=1978000,remainingJobMs=3000000,
                      registrationIdentityPreserved=True,finalRegistrationPreserved=True,startingPidPreserved=True,
                      bootUnchanged=True,progressNoteOnly=True,offlineBrackets=True,cleanDeviceUnchanged=True,
                      markerActivityCount=1,markerAgeMs=1000,markerHosting='top-activity',
                      markerStreamRecords=35,dumpRecords=36,finalStreamRecords=37,markerStreamInDump=True,
                      dumpInFinalStream=True,noLaterOwnedProcess=True,noOwnedWake=True,noOwnedAlert=True)
        self.assertTrue(alarm.replay_start_probe(report))
        for key,value in (('markerActivityCount',2),('markerAgeMs',120001),('markerHosting','broadcast'),
                          ('dumpRecords',34),('finalStreamRecords',35),('dumpInFinalStream',False),
                          ('noLaterOwnedProcess',False),('normalKillAttempted',True),('alarmDeliveryProven',True),
                          ('startingPidPreserved',False),('finalFuturityMs',1859000),('remainingJobMs',1)):
            bad=copy.deepcopy(report);bad[key]=value;self.reject(lambda:alarm.replay_start_probe(bad))
        class Fake:
            p=[123];b=1;notes=set();raw='Current Alarm Manager state:\n'
            def pids(self):return self.p
            def boot(self):return self.b
            def own_notification_ids(self):return self.notes
            def offline(self):pass
            def alarm(self):return self.raw
        proof={'schemaVersion':1,'ownedDraftCleaned':True,'settingsRestored':True,'notificationsRemoved':True,
               'originalPreserved':True,'startingProcess':123}
        d=Fake();self.assertFalse(alarm.post_start_probe_cleanup(d,FIXTURE,proof)['alarmDeliveryProven'])
        for key,value in (('p',[124]),('b',2),('notes',{41}),('notes',{43}),('raw','Current Alarm Manager state:\n    tag='+TAG+'\n')):
            d=Fake();setattr(d,key,value);self.reject(lambda:alarm.post_start_probe_cleanup(d,FIXTURE,proof))
        for key,value in (('startingProcess',124),('originalPreserved',False),('notificationsRemoved',False)):
            bad=dict(proof);bad[key]=value;self.reject(lambda:alarm.post_start_probe_cleanup(Fake(),FIXTURE,bad))

    def test_replay_transition_and_negative_controls(self):
        def sample(t,deep,pid_absent=True,target=None):
            return {'rtcFromDueMs':t,'elapsedFromDueMs':t,'hostBeforeMs':t+4000000,'hostAfterMs':t+4000001,
                    'bootUnchanged':True,'policyUnchanged':True,'alarmIdentitySame':True if t<0 else None,
                    'deepState':deep,'cmdDeep':deep,'powerIdle':deep=='IDLE','screenOff':True,
                    'unpowered':True,'processAbsent':pid_absent,'idleTargetFromDueMs':target}
        report={'schemaVersion':4,'kind':'local-doze-alarm-host-only','appPersistedProofRequired':True,'failure':None,'effectivePolicy':{'horizonMs':1800000,'minimumFuzzMs':120000,'maximumFuzzMs':900000},
                'plannedDurationMs':1980000,'initialFuturityMs':1970000,'forceFuturityMs':1900000,
                'initialJobBudgetSeconds':3600,'setupReserveMs':600000,'postDueReserveMs':240000,
                'remainingBeforeForceMs':2500000,'remainingAfterHostMs':500000,
                'idleStableMs':650,'restorationVerified':True,'normalKillAbsent':True,'eventStreamCoveredKill':True,
                'timeline':[sample(-1890000,'IDLE',target=-150000),sample(-150050,'IDLE',target=-150000),
                            sample(-149900,'ACTIVE'),sample(100,'ACTIVE',False)],
                'prewakeFromDueMs':-150000,'prewakeTargetFromDueMs':-150000,'prewakeReason':'alarm','prewakeEventCount':1,'idleRereads':0,
                'wakeMeasure':{'schemaVersion':1,'clock':'CLOCK_BOOTTIME','resolutionNs':1,'wakeFromAlarmDueNs':300000,
                               'wallDueFromAlarmDueNs':0,'wakeLabelFromDueMs':0,'registeredElapsedFromAppDueMs':0},
                'events':{'wakeFromDueMs':0,'receiverStartFromDueMs':1,'enqueueFromDueMs':5,'notificationFromDueMs':6,
                          'wakeCount':1,'receiverStartCount':1,'newAppProvidedEnqueueCount':1,'receiverUidAndPidBound':True}}
        before=alarm.venue.fixed_snapshot(
            ({'deepEnabled':True,'lightEnabled':True,'forceIdle':False,'screenOn':True,'charging':True,'deepState':'ACTIVE','lightState':'ACTIVE'},
             {'idle':False,'powered':True,'wakefulness':'Awake'},{'updatesStopped':False,'AC':False,'USB':True,'Wireless':False,'Dock':False},'ACTIVE'))
        idle=alarm.venue.fixed_snapshot(
            ({'deepEnabled':True,'lightEnabled':True,'forceIdle':True,'screenOn':False,'charging':False,'deepState':'IDLE','lightState':'OVERRIDE'},
             {'idle':True,'powered':False,'wakefulness':'Asleep'},{'updatesStopped':True,'AC':False,'USB':False,'Wireless':False,'Dock':False},'IDLE'))
        report['registrationIdentityPreserved']=True
        report['alarmActiveFromDueMs']=[-150000]
        report['venueProof']={'before':before,'restored':before,'forceAttempted':True,'forceResult':'acknowledged',
                              'restorationVerified':True,'stableIdleMs':650,
                              'idleSamples':[{'relativeMs':0,'snapshot':idle},{'relativeMs':650,'snapshot':idle}]}
        self.assertTrue(alarm.replay(report))
        # A wake 0.1 ms after its time on the boot clock, whose label stands one
        # ms before the wall due because the registration rounded it up.
        label=copy.deepcopy(report);label['wakeMeasure'].update(wakeFromAlarmDueNs=100000,wallDueFromAlarmDueNs=400000,wakeLabelFromDueMs=-1)
        self.reject(lambda:alarm.replay(label));label['events']['wakeFromDueMs']=-1
        self.assertTrue(alarm.replay(label))
        for key,value in (('wakeFromAlarmDueNs',-1),('wakeFromAlarmDueNs',5000000001),('wakeLabelFromDueMs',0),('wallDueFromAlarmDueNs',1000000),
                          ('wallDueFromAlarmDueNs',0),('registeredElapsedFromAppDueMs',101),('clock','CLOCK_REALTIME'),('resolutionNs',True)):
            bad=copy.deepcopy(label);bad['wakeMeasure'][key]=value;self.reject(lambda:alarm.replay(bad))
        for events in ({'wakeFromDueMs':-2},{'receiverStartFromDueMs':-1},{'wakeFromDueMs':False}):
            bad=copy.deepcopy(label);bad['events'].update(events);self.reject(lambda:alarm.replay(bad))
        bad=copy.deepcopy(report);bad['wakeMeasure']=None;self.reject(lambda:alarm.replay(bad))
        # Same exact replay with the actual measured 60min horizon and 63min rest.
        long=copy.deepcopy(report)
        long.update(effectivePolicy={'horizonMs':3600000,'minimumFuzzMs':120000,'maximumFuzzMs':900000},
                    plannedDurationMs=3780000,initialFuturityMs=3770000,forceFuturityMs=3700000,
                    initialJobBudgetSeconds=4380,remainingBeforeForceMs=4200000,remainingAfterHostMs=300000,
                    timeline=[sample(-3690000,'IDLE',target=-150000),sample(-150050,'IDLE',target=-150000),
                              sample(-149900,'ACTIVE'),sample(100,'ACTIVE',False)])
        self.assertTrue(alarm.replay(long))
        for key,value in (('initialJobBudgetSeconds',4379),('initialJobBudgetSeconds',6000),
                          ('plannedDurationMs',3779000),('plannedDurationMs',3781000),
                          ('setupReserveMs',599999),('postDueReserveMs',239999),
                          ('remainingBeforeForceMs',3939999),('remainingBeforeForceMs',4380001),
                          ('remainingAfterHostMs',0),('remainingAfterHostMs',4200001)):
            bad=copy.deepcopy(long);bad[key]=value;self.reject(lambda:alarm.replay(bad))
        for key,value in [('restorationVerified',False),('eventStreamCoveredKill',False),('prewakeReason','motion'),
                          ('prewakeEventCount',0),('prewakeTargetFromDueMs',-240000),('prewakeFromDueMs',-1000),
                          ('forceFuturityMs',1800000),('idleStableMs',499),('registrationIdentityPreserved',False),
                          ('alarmActiveFromDueMs',[-150000,-149999]),('schemaVersion',True),('appPersistedProofRequired',False),
                          ('failure','prewake failed'),('kind','other'),('prewakeEventCount',True),
                          ('idleRereads',2),('idleRereads',True),('idleRereads',None)]:
            bad=copy.deepcopy(report);bad[key]=value;self.reject(lambda:alarm.replay(bad))
        for key,value in [('alarmIdentitySame',False),('policyUnchanged',False),('bootUnchanged',False),
                          ('processAbsent',False),('cmdDeep','ACTIVE'),('rtcFromDueMs',-100),('hostBeforeMs',9000000)]:
            bad=copy.deepcopy(report);bad['timeline'][0][key]=value;self.reject(lambda:alarm.replay(bad))
        bad=copy.deepcopy(report);bad['events']['newAppProvidedEnqueueCount']=2;self.reject(lambda:alarm.replay(bad))
        bad=copy.deepcopy(report);bad['events']['receiverStartFromDueMs']=5001;self.reject(lambda:alarm.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'][2]=sample(-149900,'IDLE_MAINTENANCE');self.reject(lambda:alarm.replay(bad))
        bad=copy.deepcopy(report);bad['timeline'].insert(3,sample(-10000,'IDLE',target=-5));self.reject(lambda:alarm.replay(bad))
        bad=copy.deepcopy(report);bad['unexpected']=True;self.reject(lambda:alarm.replay(bad))
        bad=copy.deepcopy(report);del bad['failure'];self.reject(lambda:alarm.replay(bad))
    def test_fixed_job_cap_and_same_budget_call_path(self):
        # The source guard prevents a default or a fresh maximum allowance
        # from replacing the original admitted budget on a repeated plan.
        scripts=Path(__file__).parent
        root=scripts.parent.parent
        source=(scripts/'run-doze-alarm.py').read_text()
        calls=[node for node in ast.walk(ast.parse(source)) if isinstance(node,ast.Call)
               and isinstance(node.func,ast.Attribute) and isinstance(node.func.value,ast.Name)
               and node.func.value.id=='policy' and node.func.attr=='plan']
        # The fourth also proves the one reading a run may repeat.
        self.assertEqual(len(calls),4)
        self.assertTrue(all(len(c.args)==3 for c in calls))
        self.assertEqual(sum(isinstance(c.args[2],ast.Name) and c.args[2].id=='budget' for c in calls),3)
        self.assertEqual(sum(isinstance(c.args[2],ast.Subscript) and isinstance(c.args[2].value,ast.Name) and
                             c.args[2].value.id=='job_window' and isinstance(c.args[2].slice,ast.Constant) and
                             c.args[2].slice.value=='initialBudgetSeconds' for c in calls),1)
        self.assertIn("d=Device(args.serial,plan['jobBudgetSeconds'])",source)
        self.assertIn('venue.Adb(serial,budget_seconds=budget_seconds)',source)
        self.assertIn("plan['jobBudgetSeconds']==job_window['initialBudgetSeconds']",source)
        self.assertIn('max(0,due_elapsed-elapsed)+post_reserve',source)
        shell=(scripts/'run-timer-local-qa.sh').read_text()
        self.assertEqual(shell.count('--private-job-window "$private/doze-job-window.json"'),8)
        self.assertEqual(shell.count('--private-plan "$private/doze-plan.json" --private-job-window'),5)
        self.assertEqual(shell.count('python3 -B android/live-qa/run-cold-alarm.py --serial "$serial"'),3)
        self.assertEqual(shell.count('--current-job-window > "$private/doze-job-window.json"'),1)
        self.assertIn('--remaining-job-window "$private/doze-job-window.json"',shell)
        self.assertIn('timeout --foreground --signal=TERM --kill-after=5',shell)
        self.assertEqual(alarm.EVENT_FORMAT,('-v','threadtime','-v','epoch'))
        self.assertIn("['logcat','-b','events',*EVENT_FORMAT,'-s',*EVENT_TAGS]",source)
        self.assertIn("self.cmd('logcat','-b','events',*EVENT_FORMAT,'-d','-s',*EVENT_TAGS,timeout=timeout)",source)
        probe=source[source.index('def run_start_probe('):source.index('def post_start_probe_cleanup(')]
        for token in ('initial_start_admission','probe_progress_note','EventStream','ordered_prefix(s0,dump)',
                      'ordered_prefix(dump,s1)','same_alarm(current,f,original=owned)','probe_marker(final,f)==marker'):
            self.assertIn(token,probe)
        for token in ("device.adb.act(","'am','kill'","KEYCODE_SLEEP","force-idle"):
            self.assertNotIn(token,probe)
        self.assertIn('phase cancelLocalDozeStartProbe LocalTimerFixtureTest',shell)
        self.assertIn('--start-probe > "$evidence/local-doze-start-probe-host.json" || probe_status=$?',shell)
        self.assertIn('--post-start-probe-cleanup',shell)
        self.assertIn('(( probe_status == 0 ))',shell)
        self.assertEqual(shell.count('phase startLocalDozeAlarm LongLocalDozeJourneyTest'),1)
        self.assertNotIn('phase startLocalDozeAlarm NativeLiveJourneyTest',shell)
        actual=(root/'android/app/src/androidTest/java/es/codeoverdose/gym/LongLocalDozeJourneyTest.kt').read_text()
        # One normal prelaunch remains in the shell; the new test binds its
        # exact decor without launching/closing ActivityScenario or Compose.
        self.assertEqual(shell.count('adb shell am start -W -n "$pkg/es.codeoverdose.gym.MainActivity"'),1)
        for token in ('ActivityScenarioRule(', 'createAndroidComposeRule', 'performAction(', 'performClick(', 'startActivity(', 'launchActivity('):
            self.assertNotIn(token,actual)
        for token in ('WindowInspector.getGlobalWindowViews()', 'findViewTreeLifecycleOwner() as? MainActivity',
                      'activity.window.decorView!==decor','b.decor.windowToken===b.token','native.windowId==root.windowId && native==root',
                      'instrumentation.runOnMainSync','rootInActiveWindow','device.click(target.actionRect.centerX(),target.actionRect.centerY())',
                      'check(device.pressHome())','android.app.PendingIntent.FLAG_NO_CREATE',
                      'registration.writeText(dump)','app.auth.isCurrent(uid,scope.generation)'):
            self.assertIn(token,actual)
        for token in ('longTap(Button.ROUTINES,','longTap(Button.TRAIN,','longTap(Button.REST,','device.click(','device.swipe(','device.pressHome()'):
            self.assertEqual(actual.count(token),1)
        # UiAutomation's actual interactive-window list is opt-in. The long
        # start must establish the exact OR flags before its first owned-window
        # read, and restore all original flags on success or failure.
        for token in ('AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS',
                      'originalInteractiveWindowFlags=original // saved before any mutation',
                      'val expected=original or interactiveWindowFlag',
                      'val exact=automation.serviceInfo.flags==expected',
                      'val exact=automation.serviceInfo.flags==original',
                      'try{restoreInteractiveWindows()}',
                      'failure!!.addSuppressed(restore)',
                      'check(flagEnabled)',
                      'val own=windows.single{it.id==windowId}'):
            self.assertIn(token,actual)
        self.assertEqual(actual.count('automation.serviceInfo=info'),2)
        self.assertEqual(actual.count('enableInteractiveWindows()'),2)
        before=actual.index('dozeStartStage(DozeStartStage.BEFORE_VENUE_CHECKED)')
        self.assertLess(before,actual.index('enableInteractiveWindows()',before))
        self.assertLess(actual.index('enableInteractiveWindows()',before),actual.index('waitReal(5000)',before))
        self.assertLess(actual.index('check(flagEnabled)'),actual.index('automation.windows.map'))
        # The single real Home input and original absolute 5s poll remain.
        # The actual active accessibility root was OTHER_PACKAGE in #256;
        # use current-user default HOME + same actual top-resumed/focused
        # visible WindowState and native Activity background in this poll.
        home=actual[actual.index('private enum class HomeRead'):actual.index('@Test fun startLocalDozeAlarm()')]
        for token in ('am get-current-user','cmd package resolve-activity --components --user 0 --query-flags 65536',
                      'cmd package query-activities --components --user 0 --query-flags 65536',
                      'dumpsys activity activities','dumpsys window visible-apps',
                      'output.size()+n>read.cap','GYM_HOME_READ_RC=0',
                      'automation.executeShellCommandRw("sh")','AutoCloseOutputStream(descriptors[1])',
                      'android.system.Os.poll(arrayOf(poll)','deadline-SystemClock.elapsedRealtime()',
                      'finally{descriptors.forEach{runCatching{it.close()}}}',
                      'SystemClock.elapsedRealtime()<=deadline',
                      'LocalDozeHomeProof.resolve','LocalDozeHomeProof.foreground',
                      'assertExpectedPid()','Triple(a.window.decorView===binding.decor,!a.hasWindowFocus(),a.lifecycle.currentState!=Lifecycle.State.RESUMED)',
                      'background(native) && background(finalNative)'):
            self.assertIn(token,home)
        for token in ('device.currentPackageName','device.launcherPackageName','automation.rootInActiveWindow',
                      'automation.windows','SystemClock.sleep(','waitReal(','device.pressHome()'):
            self.assertNotIn(token,home)
        self.assertNotIn('device.currentPackageName',actual)
        self.assertNotIn('device.launcherPackageName',actual)
        self.assertIn('LocalDozeHomeProof.selfTest() // pure source-shaped controls',actual)
        self.assertIn('check(device.pressHome())\n            val homeDeadline=SystemClock.elapsedRealtime()+5000L\n            waitReal(5000){launcherBackground(launcher,homeDeadline)}\n            dozeStartStage(DozeStartStage.HOME_PRESSED)',actual)
        proof=(root/'android/app/src/androidTest/java/es/codeoverdose/gym/LocalDozeHomeProof.java').read_text()
        for token in ('unique.contains(home.shortName())','record(single(activities,"  ResumedActivity: "))',
                      'record(single(display,"  mFocusedApp="))','single(display,"  mCurrentFocus=")',
                      'resumed.same(focused)','focusRaw.equals(bm.group(2))','single(block,"    mDisplayId=")',
                      'single(block,"    mOwnerUid=")','owner==ownUid','home.pkg.equals(wo.group(3))',
                      'resumed.same(record(single(block,"    mActivityRecord=")))',
                      'WINDOW MANAGER WINDOWS (dumpsys window windows)','public static void selfTest()'):
            self.assertIn(token,proof)
        self.assertIn('swipes<3',actual)
        # Re-prove exact full target and live owner/VM before each real tap;
        # the source gate forbids reverting to center-only overlap or a
        # gesture with just a pre-input deadline check.
        for token in ('own.active && own.focused',
                      'windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && (it.active || it.focused)}==1',
                      'a.tree.ownWindow()==b.tree.ownWindow()',
                      'Rect.intersects(it.rect,n.rect)', '!n.dismissable',
                      'label.dismissable', 'it.visible && (it.dismissable ||',
                      'contained(lane.path,own.rect)', 'vm.state.draft==d',
                      'app.database.pending(uid).isNotEmpty()',
                      'preStart && (app.timer.state()!=null || vm.state.rest!=null)',
                      'deadline-SystemClock.elapsedRealtime()>=steps*60L+settleMs',
                      'check(deadline-SystemClock.elapsedRealtime()>=settleMs)',
                      'SystemClock.sleep(settleMs)',
                      'check(SystemClock.elapsedRealtime()<=deadline)'):
            self.assertIn(token,actual)
        self.assertEqual(actual.count('Rect.intersects(it.rect,n.rect)'),2)
        self.assertEqual(actual.count('preStart=true'),4)
        self.assertNotIn('it.rect.contains(n.rect.centerX()',actual)
        self.assertIn('listNode(false)',actual)
        self.assertIn('it.rows==-1 && it.columns==1',actual)
        workflow=(root/'.github/workflows/android-local-doze-alarm.yml').read_text()
        self.assertIn(f'timeout-minutes: {alarm.policy.MAX_JOB_SECONDS//60}',workflow)
        self.assertEqual(alarm.policy.DEFAULT_JOB_SECONDS,3600)
        self.assertEqual(alarm.policy.MAX_JOB_SECONDS,6000)


    def test_cold_aggregate_failure_observation(self):
        def event(w=DUE,p=DUE+1,e=DUE+2,pid=124,enqueue_pid=124,hosting='broadcast',component=alarm.RECEIVER):
            return {'wake':[w],'processStarts':[(p,pid,hosting,component)],'enqueue':[(e,enqueue_pid)]}
        accepted=event();report={}
        self.assertEqual(alarm.prove_event_with_diagnostic(report,accepted,FIXTURE,124,DUE+3),
                         alarm.event_proof(accepted,FIXTURE,124,DUE+3))
        self.assertEqual(report,{})
        samples=[
            (event(w=DUE-1),124,DUE+3,'wakeAtOrAfterDue'),
            (event(p=DUE-1),124,DUE+3,'receiverAtOrAfterWake'),
            (event(p=DUE+3,e=DUE+2),124,DUE+3,'enqueueAtOrAfterReceiver'),
            (event(e=DUE+5001),124,DUE,'enqueueByPostPlusLate'),
            (event(p=DUE+5001,e=DUE+5002),124,DUE+3,'receiverByDuePlusLate'),
            (event(e=DUE+5001),124,DUE+3,'enqueueByDuePlusLate'),
            (event(),124,DUE-1,'postWithinDueWindow'),
            (event(e=DUE+5001),124,DUE,'enqueuePostDeltaWithinLate'),
            (event(pid=123,enqueue_pid=123),123,DUE+3,'receiverNewPid'),
            (event(pid=125),124,DUE+3,'receiverMatchesEventPid'),
            (event(enqueue_pid=125),124,DUE+3,'receiverMatchesEnqueuePid'),
            (event(hosting='privateUnknownHosting'),124,DUE+3,'hostingBroadcast'),
            (event(component='privateUnknownComponent'),124,DUE+3,'componentExact'),
        ]
        for ev,pid,post,clause in samples:
            out={}
            self.reject(lambda:alarm.prove_event_with_diagnostic(out,ev,FIXTURE,pid,post))
            d=out['eventFailureDiagnostic'];self.assertIs(d['clauses'][clause],False)
            self.assertNotIn('privateUnknown',str(d));self.assertNotIn(alarm.PKG,str(d))
        ev=event();ev['wake']=[DUE]*3
        out={};self.reject(lambda:alarm.prove_event_with_diagnostic(out,ev,FIXTURE,124,DUE+3))
        self.assertEqual(out['eventFailureDiagnostic']['countsCappedAtTwo']['wake'],2)
        self.assertIsNone(out['eventFailureDiagnostic']['clauses']['hostingBroadcast'])
        extreme=alarm.event_failure_diagnostic(event(w=DUE-120001,p=DUE+120001),FIXTURE,124,DUE+3)
        self.assertEqual(extreme['wakeFromDueMs'],'BELOW');self.assertEqual(extreme['receiverStartFromDueMs'],'ABOVE')
        self.assertTrue(alarm.replay_event_failure_diagnostic(extreme,'cold-receiver-order-or-identity'))
        actual=alarm.event_failure_diagnostic(event(w=DUE-1),FIXTURE,124,DUE+3)
        self.assertTrue(alarm.replay_event_failure_diagnostic(actual,'cold-receiver-order-or-identity'))
        self.reject(lambda:alarm.replay_event_failure_diagnostic(actual,'event-count-not-exact'))
        for key,value in (('schemaVersion',True),('wakeFromDueMs','RAW'),('wakeFromDueMs',-120001),
                          ('notificationFromDueMs',None),('hostingCategory','arbitrary'),('componentCategory',None)):
            invalid=copy.deepcopy(actual);invalid[key]=value
            self.reject(lambda:alarm.replay_event_failure_diagnostic(invalid,'cold-receiver-order-or-identity'))
        for key,value in (('wakeAtOrAfterDue',True),('receiverAtOrAfterWake',False),
                          ('hostingBroadcast',False),('componentExact',False),('eventMatchesEnqueuePid',False),
                          ('receiverNewPid',None),('countsExact',False)):
            invalid=copy.deepcopy(actual);invalid['clauses'][key]=value
            self.reject(lambda:alarm.replay_event_failure_diagnostic(invalid,'cold-receiver-order-or-identity'))
        accepted_diag=alarm.event_failure_diagnostic(event(),FIXTURE,124,DUE+3)
        self.reject(lambda:alarm.replay_event_failure_diagnostic(accepted_diag,'cold-receiver-order-or-identity'))
        ev=event();ev['wake']=[]
        incomplete=alarm.event_failure_diagnostic(ev,FIXTURE,124,DUE+3)
        self.assertTrue(alarm.replay_event_failure_diagnostic(incomplete,'event-count-not-exact'))
        for key,value in (('wakeFromDueMs',0),('receiverStartFromDueMs',None),('countsCappedAtTwo',{'wake':3,'processStarts':1,'enqueue':1})):
            invalid=copy.deepcopy(incomplete);invalid[key]=value
            self.reject(lambda:alarm.replay_event_failure_diagnostic(invalid,'event-count-not-exact'))
        invalid=copy.deepcopy(incomplete);invalid['clauses']['hostingBroadcast']=True
        self.reject(lambda:alarm.replay_event_failure_diagnostic(invalid,'event-count-not-exact'))
        # Same clipped direction is non-deterministic; preserve actual flags.
        clipped=alarm.event_failure_diagnostic(event(w=DUE+120001,p=DUE+120002,e=DUE+120003),FIXTURE,124,DUE+3)
        self.assertTrue(alarm.replay_event_failure_diagnostic(clipped,'cold-receiver-order-or-identity'))
        contradictory=copy.deepcopy(clipped);contradictory['clauses']['receiverByDuePlusLate']=True
        self.reject(lambda:alarm.replay_event_failure_diagnostic(contradictory,'cold-receiver-order-or-identity'))
        extra=copy.deepcopy(actual);extra['unverifiedPayload']='privateUnknown'
        self.reject(lambda:alarm.replay_event_failure_diagnostic(extra,'cold-receiver-order-or-identity'))
        original_validator=alarm.replay_event_failure_diagnostic
        try:
            def reject_diagnostic(*_):raise alarm.Rejected('synthetic-diagnostic-rejection')
            alarm.replay_event_failure_diagnostic=reject_diagnostic
            out={}
            with self.assertRaisesRegex(alarm.Rejected,'cold-receiver-order-or-identity'):
                alarm.prove_event_with_diagnostic(out,event(w=DUE-1),FIXTURE,124,DUE+3)
            self.assertEqual(out,{'eventFailureDiagnosticRejected':True})
        finally:alarm.replay_event_failure_diagnostic=original_validator



    def test_exact_initial_activity_marker(self):
        stamp=FIXTURE['rest']['startEpoch']-20
        for hosting in alarm.ACTIVITY_HOSTS:
            row=(stamp,FIXTURE['startProcess'],hosting,alarm.ACTIVITY)
            self.assertTrue(alarm.activity_marker([row],FIXTURE))
            self.reject(lambda:alarm.activity_marker([row,row],FIXTURE))
        self.assertFalse(alarm.activity_marker([],FIXTURE))
        for row in ((stamp,FIXTURE['startProcess'],'broadcast',alarm.RECEIVER),
                    (stamp,FIXTURE['startProcess'],'activity',alarm.RECEIVER),
                    (stamp+21,FIXTURE['startProcess'],'activity',alarm.ACTIVITY)):
            self.reject(lambda:alarm.activity_marker([row],FIXTURE))

    def test_owned_notification_key_list(self):
        own=f'0|{alarm.PKG}|42|null|10123'
        other='0|other.app|42|null|10999'
        self.assertEqual(alarm.owned_notification_ids(''),set())
        self.assertEqual(alarm.owned_notification_ids(other+'\n'),set())
        self.assertEqual(alarm.owned_notification_ids(other.replace('|null|','||')+'\n'),set())
        self.assertEqual(alarm.owned_notification_ids(own+'\n'+other+'\n'),{42})
        self.assertEqual(alarm.owned_notification_ids(own.replace('|42|','|41|')+'\n'+own+'\n'),{41,42})
        self.assertEqual(alarm.owned_notification_ids(own.replace(alarm.PKG,alarm.PKG+'.test')+'\n'),set())
        for raw in ('\n','Error: service unavailable\n',own+'\n'+own+'\n','0|'+alarm.PKG+'|42\n'):
            self.reject(lambda:alarm.owned_notification_ids(raw))
    def test_idle_reread_covers_only_one_sleeping_exit(self):
        asleep={'idle':True,'powered':False,'wakefulness':'Dozing'};out={**asleep,'idle':False}
        idle={'deepState':'IDLE','screenOn':False,'charging':False};gone={**idle,'deepState':'INACTIVE'}
        for args,expected in (((idle,asleep,'IDLE'),False),((gone,out,'INACTIVE'),False),
                              ((idle,asleep,'INACTIVE'),True),((idle,out,'INACTIVE'),True),((idle,out,'IDLE'),True),
                              # Going back into idle is never an exit.
                              ((gone,out,'IDLE'),False),((gone,asleep,'IDLE'),False),((gone,asleep,'INACTIVE'),False)):
            self.assertIs(alarm.left_idle_between_reads(*args),expected)
        alarm.require_asleep(idle,asleep);alarm.require_asleep(gone,out)
        for i,p in (({**idle,'screenOn':True},asleep),({**idle,'charging':True},asleep),
                    (idle,{**asleep,'powered':True}),(idle,{**asleep,'wakefulness':'Awake'})):
            self.reject(lambda:alarm.require_asleep(i,p))
        class Device:
            def cmd(self,*args):return 'IDLE' if args[0]=='dumpsys' else 'INACTIVE\n'
            def power(self):return out
        with mock.patch.object(alarm.policy,'idle_snapshot',lambda raw:{**idle,'deepState':raw}):
            # Returned exactly as read: no value is rewritten to agree.
            self.assertEqual(alarm.idle_reading(Device()),('IDLE',idle,out,'INACTIVE'))
        source=Path(alarm.__file__).read_text()
        for line in ("if left_idle_between_reads(*reading[1:]) and last_idle is not None and prewake is None and not report['idleRereads']:\n"
                     "                require_asleep(*reading[1:3])\n",
                     "report['idleRereads']=1;reading=idle_reading(device)\n"
                     # A flicker that is back in deep idle was never that exit.
                     "                require(reading[1]['deepState']!='IDLE','policy-or-idle-readback-changed')\n"
                     "            raw_idle,i,p,deep=reading\n"
                     "            require(deep==i['deepState'] and policy.plan(raw_idle,raw,budget)['policy']==planned_policy,'policy-or-idle-readback-changed')\n"
                     "            require_asleep(i,p)\n",
                     "require((i['deepState']=='IDLE')==p['idle'],'idle-power-disagreement')"):
            self.assertEqual(source.count(line),1)
        self.assertEqual(source.count('idle_reading(device)'),3)
    def test_actual_notification_shape(self):
        sample=f'  Notification List:\n    NotificationRecord(abc pkg={alarm.PKG} id=42 x)\n      mUpdateTimeMs={DUE+2}\n  Other section:\n'
        self.assertEqual(alarm.notification42(sample),DUE+2)
        self.assertIsNone(alarm.notification42(sample.replace('id=42','id=41')))
        self.reject(lambda:alarm.notification42(sample.replace('mUpdateTimeMs','unknown')))
        self.reject(lambda:alarm.notification42(sample+sample))

if __name__=='__main__':unittest.main()
