#!/usr/bin/env python3
"""Synthetic source-shaped parser/replay controls; not device evidence."""
import copy
import importlib.util
import json
import unittest
from pathlib import Path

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

def event(t,tag,body):return f'{t//1000}.{t%1000:03d}  1234  5678 I {tag}: {body}'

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
              event(DUE+5,'notification_enqueue',f'[10123,124,{alarm.PKG},42,NULL,0,private,0,1]'),
              event(DUE+1,'am_proc_start',f'[0,124,10123,{alarm.PKG},broadcast,{alarm.RECEIVER}]')]
        expected={'alarmActive':[DUE-100000],'wake':[DUE],'enqueue':[(DUE+5,124)],
                  'processStarts':[(DUE+1,124,'broadcast',alarm.RECEIVER)]}
        self.assertEqual(alarm.events('\n'.join(rows),DUE-200000,FIXTURE),expected)
        self.assertEqual(alarm.events('\n'.join(rows),DUE+6,FIXTURE),{k:[] for k in expected})
        proof=alarm.event_proof(expected,FIXTURE,124,DUE+6)
        self.assertEqual(proof['receiverStartFromDueMs'],1)
        for bad in (rows[1].replace('[0,','[2,'),rows[2].replace('10123','10124'),rows[3].replace('10123','10124'),
                    rows[2].replace('NULL','non-null'),rows[2].replace(',0,1]',',1,1]'),rows[2].replace(',0,1]',',0,0]'),'bogus raw secret'):
            self.reject(lambda:alarm.events(bad,DUE-200000,FIXTURE))
        for key,value in [('wake',[]),('wake',[DUE-1]),('enqueue',[(DUE+5,123)]),('enqueue',[(DUE+5,124),(DUE+6,124)]),
                          ('processStarts',[(DUE+1,124,'activity',alarm.ACTIVITY)]),('processStarts',[(DUE+1,125,'broadcast',alarm.RECEIVER)]),
                          ('processStarts',[(DUE-1,124,'broadcast',alarm.RECEIVER)])]:
            broken=copy.deepcopy(expected);broken[key]=value
            self.reject(lambda:alarm.event_proof(broken,FIXTURE,124,DUE+6))
        self.reject(lambda:alarm.event_proof(expected,FIXTURE,FIXTURE['startProcess'],DUE+6))

    def test_replay_transition_and_negative_controls(self):
        def sample(t,deep,pid_absent=True,target=None):
            return {'rtcFromDueMs':t,'elapsedFromDueMs':t,'hostBeforeMs':t+2000000,'hostAfterMs':t+2000001,
                    'bootUnchanged':True,'policyUnchanged':True,'alarmIdentitySame':True if t<0 else None,
                    'deepState':deep,'cmdDeep':deep,'powerIdle':deep=='IDLE','screenOff':True,
                    'unpowered':True,'processAbsent':pid_absent,'idleTargetFromDueMs':target}
        report={'schemaVersion':2,'kind':'local-doze-alarm-host-only','appPersistedProofRequired':True,'failure':None,'effectivePolicy':{'horizonMs':1800000,'minimumFuzzMs':120000,'maximumFuzzMs':900000},
                'plannedDurationMs':1980000,'initialFuturityMs':1970000,'forceFuturityMs':1900000,
                'idleStableMs':650,'restorationVerified':True,'normalKillAbsent':True,'eventStreamCoveredKill':True,
                'timeline':[sample(-1890000,'IDLE',target=-150000),sample(-150050,'IDLE',target=-150000),
                            sample(-149900,'ACTIVE'),sample(100,'ACTIVE',False)],
                'prewakeFromDueMs':-150000,'prewakeTargetFromDueMs':-150000,'prewakeReason':'alarm','prewakeEventCount':1,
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
        for key,value in [('restorationVerified',False),('eventStreamCoveredKill',False),('prewakeReason','motion'),
                          ('prewakeEventCount',0),('prewakeTargetFromDueMs',-240000),('prewakeFromDueMs',-1000),
                          ('forceFuturityMs',1800000),('idleStableMs',499),('registrationIdentityPreserved',False),
                          ('alarmActiveFromDueMs',[-150000,-149999]),('schemaVersion',True),('appPersistedProofRequired',False),
                          ('failure','prewake failed'),('kind','other'),('prewakeEventCount',True)]:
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
    def test_actual_notification_shape(self):
        sample=f'  Notification List:\n    NotificationRecord(abc pkg={alarm.PKG} id=42 x)\n      mUpdateTimeMs={DUE+2}\n  Other section:\n'
        self.assertEqual(alarm.notification42(sample),DUE+2)
        self.assertIsNone(alarm.notification42(sample.replace('id=42','id=41')))
        self.reject(lambda:alarm.notification42(sample.replace('mUpdateTimeMs','unknown')))
        self.reject(lambda:alarm.notification42(sample+sample))

if __name__=='__main__':unittest.main()
