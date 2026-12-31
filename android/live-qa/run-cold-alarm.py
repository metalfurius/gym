#!/usr/bin/env python3
"""Actual ordinary cold AlarmClock baseline, fixed 180s. NEVER a Doze proof.

Same local app start, registration, continuous events and original aggregate.
Only ordinary background process kill is allowed; do not touch screen, charging,
idle policy, force-idle, wall clock or elapsed clock. Private raw stays private.
"""
import argparse
import importlib.util
import json
import os
import signal
import sys
import time
from pathlib import Path

spec=importlib.util.spec_from_file_location('alarm',Path(__file__).with_name('run-doze-alarm.py'))
alarm=importlib.util.module_from_spec(spec);spec.loader.exec_module(alarm)
policy=alarm.policy
venue=alarm.venue
Rejected=alarm.Rejected
require=alarm.require
DURATION=180
POST_RESERVE=policy.POST_DUE_RESERVE_SECONDS*1000


class ColdDevice(alarm.Device):
    """Actual API36 read-only observation, never a long alarm plan."""
    def __init__(self,serial):
        self.adb=venue.VenueAdb(serial)
        policy.replay_inspection(self.adb.inspection)
        self.serial=serial
        self.prefix=['adb','-s',serial,'shell']


def active(sample):
    i,p,b,state=sample
    return (i['deepEnabled'] and not i['forceIdle'] and i['screenOn'] and i['charging'] and
            i['deepState']==state=='ACTIVE' and i['lightState']=='ACTIVE' and
            p['wakefulness']=='Awake' and not p['idle'] and p['powered'] and
            not b['updatesStopped'] and any(b[x] for x in ('AC','USB','Wireless','Dock')))


def owned_wake_bits(rows,since,f):
    """Same exact tag/body grammar as the long parser; no raw identities."""
    target=alarm.TAG_PREFIX+f['rest']['generation']
    bits=[]
    for stamp,_,__,___,name,body in rows:
        if stamp<since or name!='device_idle_wake_from_idle' or target not in body:continue
        match=next((bit for bit in (0,1) if body in (f'[{bit},{target}]',f'[{bit},"{target}"]')),None)
        require(match is not None,'cold-unknown-owned-wake')
        bits.append(match)
    return bits


def exact_alert(device,f):
    raw=device.cmd('cmd','notification','list')
    ids=alarm.owned_notification_ids(raw)
    require(ids=={42},'cold-alert-not-exact')
    own=[row for row in policy.text(raw).splitlines() if row.split('|',2)[1]==alarm.PKG]
    require(own==[f'0|{alarm.PKG}|42|null|{f["appUid"]}'],'cold-alert-key-not-exact')


def empty_receipt():
    return {'schemaVersion':1,'kind':'local-ordinary-cold-alarm-host-only','durationSeconds':DURATION,
            'actualDozeProven':False,'prewakeProven':False,'screenBatteryForceMutationAttempted':False,
            'appPersistedProofRequired':True,'normalKillAttempted':False,'normalKillAbsent':False,
            'registrationIdentityPreserved':False,'continuousLaunchMarker':False,
            'activeVenueBefore':None,'activeVenueAfter':None,'timeline':[],
            'initialFuturityMs':None,'remainingAfterHostMs':None,
            'wakeBitCategory':None,'events':None,'failure':None}


def boundary_evidence(offset,timeline):
    """Only the observed one-ms-compatible ordinary elapsed boundary.

    AOSP16 r1 LazyAlarmStore removes an alarm only at getWhenElapsed <=
    nowElapsed, before its owned WakeFromIdle event. The sampled RTC/elapsed
    labels are compatible with a one-ms conversion boundary; they do not
    establish a continuously constant clock offset.

    Both clocks are truncated to whole ms on their own, so one fixed offset
    shows as 0 or -1 depending only on where inside a ms each read falls. The
    run must have shown that -1 itself, but any of its samples proves it: the
    two next to the due time are no better witnesses than the others, and
    asking only them rejected alarms delivered on time by chance.
    """
    require(type(offset) is int and 0<=offset<=100,'cold-boundary-registered-app-due-offset')
    require(type(timeline) is list and 3<=len(timeline)<=100,'cold-boundary-timeline')
    diffs=[row['rtcFromDueMs']-row['elapsedFromDueMs'] for row in timeline]
    require(all(v in (-1,0) for v in diffs),'cold-boundary-offset-incompatible')
    index=next((i for i,row in enumerate(timeline) if row['rtcFromDueMs']>=0 and row['elapsedFromDueMs']>=0),None)
    require(index is not None and index>0,'cold-boundary-bracket-missing')
    pre,post=timeline[index-1],timeline[index]
    require(pre['rtcFromDueMs']<=-1<=post['rtcFromDueMs'] and pre['elapsedFromDueMs']<0<=post['elapsedFromDueMs'] and
            pre['processAbsent'] is True and pre['alarmIdentitySame'] is True and post['processAbsent'] is False and
            post['alarmIdentitySame'] is None and all(row['processAbsent'] is True and row['alarmIdentitySame'] is True
                and row['rtcFromDueMs']<0 and row['elapsedFromDueMs']<0 for row in timeline[:index]) and
            -1 in diffs,'cold-boundary-bracket-incompatible')
    return {'schemaVersion':1,'kind':'source-compatible-raw-minus-one-ms',
            'source':'AOSP16_R1_LAZY_ALARM_STORE_ELAPSED_ADMISSION','constantClockOffsetProven':False,
            'registeredElapsedFromAppDueMs':offset,'preIndex':index-1,'postIndex':index,
            'preRtcFromDueMs':pre['rtcFromDueMs'],'preElapsedFromDueMs':pre['elapsedFromDueMs'],
            'postRtcFromDueMs':post['rtcFromDueMs'],'postElapsedFromDueMs':post['elapsedFromDueMs'],
            'offsetMinusOneSamples':diffs.count(-1),'offsetZeroSamples':diffs.count(0)}


def replay_boundary(receipt,timeline):
    require(type(receipt) is dict and type(receipt.get('registeredElapsedFromAppDueMs')) is int,
            'cold-boundary-receipt-schema')
    expected=boundary_evidence(receipt['registeredElapsedFromAppDueMs'],timeline)
    require(set(receipt)==set(expected) and all(type(receipt[k]) is type(v) and receipt[k]==v for k,v in expected.items()),
            'cold-boundary-receipt-mismatch')
    return True


def boundary_aggregate(ev,f,receiver_pid,delivered):
    """Unchanged original identity/order/limits, solely raw wake == due−1.

    The caller must independently prove the exact elapsed boundary. Never
    normalize the timestamp or use this as a long/ordinary fallback.
    """
    due=f['dueEpoch']
    require(len(ev['wake'])==len(ev['enqueue'])==len(ev['processStarts'])==1,'cold-boundary-event-count')
    wake=ev['wake'][0]
    event_epoch,event_pid,hosting,component=ev['processStarts'][0]
    enqueue_epoch,enqueue_pid=ev['enqueue'][0]
    require(wake==due-1 and due<=event_epoch<=enqueue_epoch<=delivered+alarm.LATE_MS and
            event_epoch-due<=alarm.LATE_MS and enqueue_epoch-due<=alarm.LATE_MS and
            0<=delivered-due<=alarm.LATE_MS and abs(enqueue_epoch-delivered)<=alarm.LATE_MS and
            receiver_pid!=f['startProcess'] and receiver_pid==event_pid==enqueue_pid and
            hosting=='broadcast' and component==alarm.RECEIVER,'cold-boundary-original-aggregate')
    return {'wakeFromDueMs':wake-due,'receiverStartFromDueMs':event_epoch-due,
            'enqueueFromDueMs':enqueue_epoch-due,'notificationFromDueMs':delivered-due,
            'wakeCount':1,'receiverStartCount':1,'newAppProvidedEnqueueCount':1,'receiverUidAndPidBound':True}


def cold_event_proof(report,ev,f,receiver_pid,delivered,registered_elapsed,bits):
    # All original nonnegative deliveries keep the exact original path and
    # successful schema. Only a source-qualified raw -1 may take this branch.
    try:return alarm.prove_event_with_diagnostic(report,ev,f,receiver_pid,delivered)
    except Rejected as original:
        if ev['wake']!=[f['dueEpoch']-1]:raise
        offset=registered_elapsed-(f['rest']['startElapsed']+f['rest']['duration']*1000)
        try:
            diagnostic=report.get('eventFailureDiagnostic')
            require(type(diagnostic) is dict and alarm.replay_event_failure_diagnostic(diagnostic,str(original)) and
                    diagnostic['clauses']['wakeAtOrAfterDue'] is False and
                    all(v is True for k,v in diagnostic['clauses'].items() if k!='wakeAtOrAfterDue'),
                    'cold-boundary-not-sole-wake-clause')
            require(bits==[0],'cold-boundary-wake-bit')
            boundary=boundary_evidence(offset,report['timeline'])
            proof=boundary_aggregate(ev,f,receiver_pid,delivered)
        except Rejected as qualification:
            # Preserve the original aggregate red and its closed diagnostic.
            # Only fixed redacted relative registration and reason are added.
            report['clockBoundaryRejection']={'registeredElapsedFromAppDueMs':offset,
                                              'reason':str(qualification)}
            raise original
        report.pop('eventFailureDiagnostic')
        report['clockBoundary']=boundary
        return proof


def replay(report):
    boundary=type(report) is dict and 'clockBoundary' in report
    require(type(report) is dict and set(report)==set(empty_receipt()) | ({'clockBoundary'} if boundary else set()) and
            type(report['schemaVersion']) is int and report['schemaVersion']==1 and report['kind']=='local-ordinary-cold-alarm-host-only' and
            type(report['durationSeconds']) is int and report['durationSeconds']==DURATION and
            report['failure'] is None and all(report[k] is True for k in ('appPersistedProofRequired',
                'normalKillAttempted','normalKillAbsent','registrationIdentityPreserved','continuousLaunchMarker')) and
            all(report[k] is False for k in ('actualDozeProven','prewakeProven','screenBatteryForceMutationAttempted')) and
            report['wakeBitCategory']=='EXACT_ZERO','cold-replay-scope')
    def snap(row):
        require(type(row) is dict and set(row)=={'deviceIdle','power','battery','cmdDeep'},'cold-replay-venue')
        i,p,b,c=row['deviceIdle'],row['power'],row['battery'],row['cmdDeep']
        require(type(i) is dict and set(i)=={'deepEnabled','lightEnabled','forceIdle','screenOn','charging','deepState','lightState'} and
                all(type(i[k]) is bool for k in ('deepEnabled','lightEnabled','forceIdle','screenOn','charging')) and
                i['deepState'] in policy.STATES and i['lightState'] in policy.LIGHT_STATES and c==i['deepState'] and
                type(p) is dict and set(p)=={'idle','powered','wakefulness'} and
                type(p['idle']) is bool and type(p['powered']) is bool and
                p['wakefulness'] in ('Awake','Asleep','Dreaming','Dozing') and
                type(b) is dict and set(b)=={'updatesStopped','AC','USB','Wireless','Dock'} and
                all(type(v) is bool for v in b.values()),'cold-replay-venue-shape')
        return i,p,b,c
    require(active(snap(report['activeVenueBefore'])) and active(snap(report['activeVenueAfter'])) and
            report['activeVenueAfter']==report['activeVenueBefore'] and
            type(report['initialFuturityMs']) is int and 60000<report['initialFuturityMs']<=DURATION*1000+100 and
            type(report['remainingAfterHostMs']) is int and report['remainingAfterHostMs']>0,'cold-replay-venue')
    t=report['timeline']
    require(type(t) is list and 3<=len(t)<=100,'cold-replay-timeline-count')
    prev=None
    for row in t:
        require(type(row) is dict and set(row)=={'rtcFromDueMs','elapsedFromDueMs','hostBeforeMs','hostAfterMs','processAbsent','activeVenueUnchanged',
                'bootUnchanged','alarmIdentitySame'} and
                all(type(row[k]) is int and -DURATION*1000-1000<=row[k]<=20000 for k in ('rtcFromDueMs','elapsedFromDueMs')) and
                all(type(row[k]) is int for k in ('hostBeforeMs','hostAfterMs')) and
                0<=row['hostBeforeMs']<=row['hostAfterMs'] and
                abs(row['rtcFromDueMs']-row['elapsedFromDueMs'])<=350 and
                type(row['processAbsent']) is bool and row['activeVenueUnchanged'] is True and row['bootUnchanged'] is True and
                (row['alarmIdentitySame'] is True if row['rtcFromDueMs']<0 else row['alarmIdentitySame'] is None) and
                (row['processAbsent'] or row['rtcFromDueMs']>=-alarm.NEAR_DUE_MS),
                'cold-replay-timeline-row')
        if prev is not None:
            delta=row['elapsedFromDueMs']-prev['elapsedFromDueMs']
            require(row['rtcFromDueMs']>=prev['rtcFromDueMs'] and delta>=0 and
                    (prev['processAbsent'] or not row['processAbsent']),'cold-replay-timeline-order')
            require(row['hostBeforeMs']>=prev['hostAfterMs'] and
                    row['hostBeforeMs']-prev['hostAfterMs']-500<=delta<=row['hostAfterMs']-prev['hostBeforeMs']+500,
                    'cold-replay-monotonic-clock')
        prev=row
    require(t[0]['processAbsent'] and t[0]['rtcFromDueMs']<-alarm.NEAR_DUE_MS and
            t[0]['elapsedFromDueMs']>=-report['initialFuturityMs'] and not t[-1]['processAbsent'],
            'cold-replay-process-boundary')
    e=report['events']
    require(type(e) is dict and set(e)=={'wakeFromDueMs','receiverStartFromDueMs','enqueueFromDueMs',
            'notificationFromDueMs','wakeCount','receiverStartCount','newAppProvidedEnqueueCount','receiverUidAndPidBound'} and
            all(type(e[k]) is int for k in ('wakeFromDueMs','receiverStartFromDueMs','enqueueFromDueMs','notificationFromDueMs',
                'wakeCount','receiverStartCount','newAppProvidedEnqueueCount')) and
            e['wakeCount']==e['receiverStartCount']==e['newAppProvidedEnqueueCount']==1 and
            e['receiverUidAndPidBound'] is True and
            (e['wakeFromDueMs']==-1 and 0<=e['receiverStartFromDueMs']<=e['enqueueFromDueMs']<=alarm.LATE_MS
             if boundary else 0<=e['wakeFromDueMs']<=e['receiverStartFromDueMs']<=e['enqueueFromDueMs']<=alarm.LATE_MS) and
            0<=e['notificationFromDueMs']<=alarm.LATE_MS and
            e['enqueueFromDueMs']<=e['notificationFromDueMs']+alarm.LATE_MS and
            abs(e['enqueueFromDueMs']-e['notificationFromDueMs'])<=alarm.LATE_MS,'cold-replay-events')
    if boundary:replay_boundary(report['clockBoundary'],t)
    return True


def run(device,f,window,path,registration):
    report=empty_receipt();stream=None;delivery=None
    try:
        before=device.adb.snapshot()
        require(active(before),'cold-device-not-active')
        report['activeVenueBefore']=venue.fixed_snapshot(before)
        registered=alarm.same_alarm(registration,f);reg_rtc,reg_elapsed=alarm.clock(registration)
        require(f['rest']['startEpoch']<=reg_rtc<f['dueEpoch'] and
                f['rest']['startElapsed']<=reg_elapsed<registered['whenElapsed'],'registration-dump-outside-start')
        raw=device.alarm();owned=alarm.same_alarm(raw,f,original=registered);rtc,elapsed=alarm.clock(raw)
        report['registrationIdentityPreserved']=True
        futurity=owned['whenElapsed']-elapsed;report['initialFuturityMs']=futurity
        require(60000<futurity<=DURATION*1000+100 and device.boot()==f['rest']['boot'] and
                device.pids()==[f['startProcess']] and device.note() is None,'cold-start-admission')
        alarm.require_job_remaining(window,futurity+POST_RESERVE)
        device.offline();alarm.probe_progress_note(device,f)
        stream=alarm.EventStream(device,path)
        until=time.monotonic()+15
        while time.monotonic()<until:
            rows=stream.complete_rows()
            marker=alarm.probe_marker(rows,f)
            if marker is not None:break
            time.sleep(.25)
        else:raise Rejected('cold-launch-marker-missing')
        report['continuousLaunchMarker']=True
        require(device.adb.snapshot()==before and device.pids()==[f['startProcess']] and
                device.boot()==f['rest']['boot'],'cold-before-kill-changed')
        raw=device.alarm();kill_epoch,kill_elapsed=alarm.clock(raw);alarm.same_alarm(raw,f,original=owned)
        require(owned['whenElapsed']-kill_elapsed>30000,'cold-kill-too-late')
        device.offline();alarm.probe_progress_note(device,f)
        report['normalKillAttempted']=True
        device.cmd('am','kill',alarm.PKG) # one ordinary kill, never force-stop
        deadline=time.monotonic()+30
        while time.monotonic()<deadline:
            if not device.pid():break
            time.sleep(.25)
        else:raise Rejected('cold-normal-process-kill-not-observed')
        report['normalKillAbsent']=True
        due=f['dueEpoch'];due_elapsed=owned['whenElapsed']
        raw=device.alarm();rtc,elapsed=alarm.clock(raw);alarm.same_alarm(raw,f,original=owned)
        require(due_elapsed-elapsed>5000 and device.adb.snapshot()==before,'cold-after-kill-admission')
        origin=time.monotonic();deadline=origin+(due_elapsed-elapsed)/1000+20
        previous=rows;delivered=receiver_pid=None
        while time.monotonic()<deadline:
            host_before=round((time.monotonic()-origin)*1000)
            raw=device.alarm();rtc,elapsed=alarm.clock(raw)
            alarm.require_job_remaining(window,max(0,due_elapsed-elapsed)+POST_RESERVE)
            host_after=round((time.monotonic()-origin)*1000)
            require(abs((rtc-due)-(elapsed-due_elapsed))<=350 and device.boot()==f['rest']['boot'],
                    'cold-clock-or-boot-changed')
            sample=device.adb.snapshot()
            require(sample==before and active(sample) and
                    policy.policy_facts(device.cmd('dumpsys','deviceidle'),raw)['policy']==device.adb.inspection['policy'],
                    'cold-active-venue-or-policy-changed')
            device.offline()
            pids=device.pids()
            require(len(pids)<=1 and (not pids or rtc>=due-alarm.NEAR_DUE_MS),'cold-early-or-multiple-process')
            if rtc<due:alarm.same_alarm(raw,f,original=owned)
            report['timeline'].append({'rtcFromDueMs':rtc-due,'elapsedFromDueMs':elapsed-due_elapsed,
                'hostBeforeMs':host_before,'hostAfterMs':host_after,'processAbsent':not pids,'activeVenueUnchanged':True,'bootUnchanged':True,
                'alarmIdentitySame':True if rtc<due else None})
            require(len(report['timeline'])<=100,'cold-observation-limit')
            current=stream.complete_rows()
            require(alarm.ordered_prefix(previous,current),'cold-event-stream-prefix-lost')
            previous=current
            ev=alarm.events_from_rows(current,kill_epoch,f)
            require(not any(x[0]<due-alarm.NEAR_DUE_MS for x in ev['processStarts']),'cold-early-process-event')
            note=device.note()
            if note is not None:
                require(0<=note-due<=alarm.LATE_MS and len(pids)==1 and device.note(41) is None,
                        'cold-invalid-alert-or-process')
                exact_alert(device,f);delivered=note;receiver_pid=pids[0];break
            near=max(0,due-rtc)
            time.sleep(1 if near<=15000 else min(5,near/1000-5))
        require(delivered is not None,'cold-delivery-missing')
        time.sleep(5)
        require(device.note()==delivered and device.pids()==[receiver_pid],'cold-delivery-not-preserved')
        observed_after=device.adb.snapshot()
        require(observed_after==before and device.boot()==f['rest']['boot'],'cold-delivery-not-preserved')
        report['activeVenueAfter']=venue.fixed_snapshot(observed_after)
        device.offline();exact_alert(device,f)
        rows=stream.complete_rows();require(alarm.ordered_prefix(previous,rows),'cold-event-stream-prefix-lost')
        ev=alarm.events_from_rows(rows,kill_epoch,f);bits=owned_wake_bits(rows,kill_epoch,f)
        report['wakeBitCategory']='EXACT_ZERO' if bits==[0] else 'EXACT_ONE' if bits==[1] else 'OTHER_COUNT'
        report['events']=cold_event_proof(report,ev,f,receiver_pid,delivered,owned['whenElapsed'],bits)
        require(bits==[0],'cold-wake-bit-not-zero')
        report['activeVenueAfter']=venue.fixed_snapshot(device.adb.snapshot())
        report['remainingAfterHostMs']=alarm.require_job_remaining(window,1)
        replay(report)
        delivery={'receiverPid':receiver_pid,'notificationEpoch':delivered,'killEpoch':kill_epoch,
                  'wakeEpoch':ev['wake'][0],'processEpoch':ev['processStarts'][0][0],
                  'enqueueEpoch':ev['enqueue'][0][0]}
        if 'clockBoundary' in report:
            delivery.update(boundaryRegisteredElapsed=owned['whenElapsed'],boundaryHostReceipt=report)
    except Rejected as e:report['failure']=str(e)
    finally:
        if stream is not None:stream.close()
    return report,delivery


DELIVERY_KEYS={'receiverPid','notificationEpoch','killEpoch','wakeEpoch','processEpoch','enqueueEpoch'}


def boundary_delivery(delivery,f):
    """Private exact host proof is replayed before either post phase."""
    require(type(delivery) is dict and set(delivery)==DELIVERY_KEYS|{'boundaryRegisteredElapsed','boundaryHostReceipt'} and
            all(type(delivery[k]) is int and delivery[k]>0 for k in DELIVERY_KEYS|{'boundaryRegisteredElapsed'}),
            'cold-boundary-private-delivery-schema')
    old={key:delivery[key] for key in DELIVERY_KEYS};host=delivery['boundaryHostReceipt'];due=f['dueEpoch']
    require(type(host) is dict and 'clockBoundary' in host and replay(host) and
            old['receiverPid']!=f['startProcess'] and old['killEpoch']<old['wakeEpoch']==due-1 and
            host['clockBoundary']['registeredElapsedFromAppDueMs']==
                delivery['boundaryRegisteredElapsed']-(f['rest']['startElapsed']+f['rest']['duration']*1000),
            'cold-boundary-private-delivery-replay')
    require(all(old[k]-due==host['events'][v] for k,v in (
            ('wakeEpoch','wakeFromDueMs'),('processEpoch','receiverStartFromDueMs'),
            ('enqueueEpoch','enqueueFromDueMs'),('notificationEpoch','notificationFromDueMs'))),
            'cold-boundary-private-events')
    return old,host


def post_boundary_inspection(device,f,delivery,host,app_proof):
    """Same existing post readbacks, strictly stronger elapsed/notification
    proof on the isolated exceptional branch only."""
    pid=delivery['receiverPid'];due=f['dueEpoch']
    require(device.pids()==[pid] and pid!=f['startProcess'] and device.boot()==f['rest']['boot'],
            'cold-boundary-receiver-pid-not-preserved')
    device.offline()
    require(type(app_proof) is dict and set(app_proof)=={'schemaVersion','sameGenerationDelivered','receiverProcess',
            'notificationEpoch','measurementSeconds','actualAndroidNetworkAbsent'} and
            type(app_proof['schemaVersion']) is int and app_proof['schemaVersion']==1 and
            app_proof['sameGenerationDelivered'] is True and app_proof['actualAndroidNetworkAbsent'] is True and
            type(app_proof['receiverProcess']) is int and app_proof['receiverProcess']==pid and
            type(app_proof['notificationEpoch']) is int and app_proof['notificationEpoch']==delivery['notificationEpoch'] and
            0<=app_proof['notificationEpoch']-due<=alarm.LATE_MS and
            type(app_proof['measurementSeconds']) is int and f['rest']['duration']<=app_proof['measurementSeconds']<=f['rest']['duration']+5 and
            device.note()==delivery['notificationEpoch'] and device.note(41) is None,'cold-boundary-persisted-inspection-invalid')
    rows=device.raw_event_rows()
    require(owned_wake_bits(rows,delivery['killEpoch'],f)==[0],'cold-boundary-post-wake-bit-not-zero')
    ev=alarm.events_from_rows(rows,delivery['killEpoch'],f)
    proof=boundary_aggregate(ev,f,pid,delivery['notificationEpoch'])
    require(proof==host['events'] and ev['wake'][0]==delivery['wakeEpoch'] and
            ev['processStarts'][0][0]==delivery['processEpoch'] and ev['enqueue'][0][0]==delivery['enqueueEpoch'],
            'cold-boundary-post-events-changed')
    return {'schemaVersion':1,'kind':'local-ordinary-cold-alarm-inspection','sameGenerationDelivered':True,
            'receiverPidPreserved':True,'oneUnchangedNotification':True,'actualAndroidNetworkAbsent':True,
            'measurementSeconds':app_proof['measurementSeconds'],'appNotificationFromDueMs':app_proof['notificationEpoch']-due,
            'events':proof,'clockBoundary':host['clockBoundary']}


def boundary_inspection_marker(delivery,host,measurement):
    return {'schemaVersion':1,'kind':'ordinary-cold-boundary-inspected','receiverPid':delivery['receiverPid'],
            'notificationEpoch':delivery['notificationEpoch'],'measurementSeconds':measurement,
            'clockBoundary':host['clockBoundary']}


def replay_boundary_inspection_marker(marker,delivery,host):
    require(type(marker) is dict and type(marker.get('measurementSeconds')) is int and
            DURATION<=marker['measurementSeconds']<=DURATION+5,'cold-boundary-inspection-marker')
    expected=boundary_inspection_marker(delivery,host,marker['measurementSeconds'])
    require(set(marker)==set(expected) and all(type(marker[k]) is type(v) and marker[k]==v for k,v in expected.items()),
            'cold-boundary-inspection-marker')
    replay_boundary(marker['clockBoundary'],host['timeline'])
    return True


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial',required=True)
    parser.add_argument('--private-fixture',required=True)
    parser.add_argument('--private-job-window',required=True)
    parser.add_argument('--private-delivery',required=True)
    parser.add_argument('--private-registration')
    parser.add_argument('--private-app-proof')
    modes=parser.add_mutually_exclusive_group()
    modes.add_argument('--post-inspection',action='store_true')
    modes.add_argument('--post-cleanup',action='store_true')
    args=parser.parse_args()
    def interrupted(*_):raise Rejected('cold-interrupted')
    signal.signal(signal.SIGTERM,interrupted);signal.signal(signal.SIGINT,interrupted)
    try:
        require(os.environ.get('GYM_LOCAL_COLD_ALARM')=='disposable-api36-cold-180-only' and
                os.environ.get('GYM_LOCAL_TIMER_SCENARIO')=='ordinary-cold-alarm' and
                os.environ.get('GYM_LOCAL_DOZE_ALARM')=='disposable-api36-demo-only' and
                not os.environ.get('GYM_LOCAL_DOZE_START_PROBE','') and
                os.environ.get('GCLOUD_PROJECT')=='demo-gym-sync' and
                os.environ.get('FIREBASE_AUTH_EMULATOR_HOST')=='127.0.0.1:9099' and
                os.environ.get('FIRESTORE_EMULATOR_HOST')=='127.0.0.1:8189','explicit-cold-local-opt-in-required')
        window=policy.read_job_window(args.private_job_window)
        alarm.require_job_remaining(window,1)
        f=alarm.fixture(policy.read_file(args.private_fixture),DURATION)
        device=ColdDevice(args.serial)
        require(active(device.adb.snapshot()),'cold-device-not-active')
        if args.post_inspection or args.post_cleanup:
            require(args.private_registration is None and args.private_app_proof is not None,'cold-post-input-invalid')
            delivery=json.loads(policy.read_file(args.private_delivery),object_pairs_hook=alarm.unique)
            proof=json.loads(policy.read_file(args.private_app_proof),object_pairs_hook=alarm.unique)
            boundary_mode=type(delivery) is dict and bool({'boundaryRegisteredElapsed','boundaryHostReceipt'} & set(delivery))
            if boundary_mode:
                delivery,host=boundary_delivery(delivery,f)
                marker_path=Path(args.private_delivery+'.boundary-inspection.json')
                if args.post_inspection:require(not marker_path.exists(),'cold-boundary-inspection-marker-exists')
                else:
                    marker=json.loads(policy.read_file(marker_path),object_pairs_hook=alarm.unique)
                    replay_boundary_inspection_marker(marker,delivery,host)
            if args.post_inspection:
                require(owned_wake_bits(device.raw_event_rows(),delivery['killEpoch'],f)==[0],'cold-post-wake-bit-not-zero')
                exact_alert(device,f)
            if boundary_mode and args.post_inspection:
                report=post_boundary_inspection(device,f,delivery,host,proof)
            else:
                report=alarm.post_check(device,f,delivery,proof,args.post_cleanup)
            if args.post_cleanup:require(not device.own_notification_ids(),'cold-cleanup-not-exact')
            else:exact_alert(device,f)
            require(active(device.adb.snapshot()) and device.boot()==f['rest']['boot'],'cold-post-venue-changed')
            alarm.require_job_remaining(window,1)
            report.update(kind='local-ordinary-cold-alarm-cleanup' if args.post_cleanup else 'local-ordinary-cold-alarm-inspection',
                          actualDozeProven=False,prewakeProven=False)
            if boundary_mode:
                if args.post_inspection:
                    marker=boundary_inspection_marker(delivery,host,report['measurementSeconds'])
                    replay_boundary_inspection_marker(marker,delivery,host)
                    with marker_path.open('x') as out:json.dump(marker,out)
                else:
                    report.update(clockBoundary=host['clockBoundary'],clockBoundaryInspectionVerified=True)
        else:
            require(args.private_registration is not None and args.private_app_proof is None and
                    not Path(args.private_delivery).exists(),'cold-start-input-invalid')
            report,delivery=run(device,f,window,args.private_delivery+'.events.raw',policy.read_file(args.private_registration))
            if report['failure'] is None:
                require(delivery is not None,'cold-delivery-proof-missing')
                with open(args.private_delivery,'x') as out:json.dump(delivery,out)
    except Rejected as e:
        report={'schemaVersion':1,'kind':'local-ordinary-cold-alarm-rejected','actualDozeProven':False,'failure':str(e)}
    except (ValueError,TypeError,KeyError,OSError):
        report={'schemaVersion':1,'kind':'local-ordinary-cold-alarm-rejected','actualDozeProven':False,'failure':'cold-input-rejected'}
    print(json.dumps(report,indent=2,sort_keys=True))
    if report.get('failure'):
        print(alarm.failure_line(report),file=sys.stderr)
        raise SystemExit(1)


if __name__=='__main__':main()
