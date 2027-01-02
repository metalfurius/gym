#!/usr/bin/env python3
"""Long local app-alarm observer. No production service, clock/policy overrides,
reschedule or forced exit during observation. Unknown AOSP output fails closed.
Raw device/fixture text remains private. Not an ordinary per-commit gate."""
import argparse
import importlib.util
import json
import os
import re
import signal
import subprocess
import sys
import time
from pathlib import Path

def load_module(name, filename):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(filename))
    module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
    return module

venue = load_module('venue', 'run-doze-venue.py')
policy = venue.policy
Rejected = policy.Rejected
require = policy.require
PKG = 'es.codeoverdose.gym.timerqa'
TAG_PREFIX = '*walarm*:es.codeoverdose.gym.REST.'
SETUP_MARGIN_MS = 60_000
NEAR_DUE_MS = 2_000
LATE_MS = 5_000
# Source-defined exact record header; OEM/system-image variation is not guessed.
ALARM_SUMMARY = r'Alarm\{([0-9a-f]+) type ([0-3]) origWhen ([0-9]+) whenElapsed ([0-9]+) ([A-Za-z0-9_.]+)\}'
# Actual API36 venue #261 observed width19 epoch seconds (left ASCII pad),
# .%03ld, minwidth5 PID/TID, one events divider, explicit threadtime base.
EVENT = re.compile(r'^([ ]*[0-9]+)\.([0-9]{3}) ([ ]*[0-9]+) ([ ]*[0-9]+) ([A-Z]) ([a-z_]+): (.*)$')
EVENT_HEADER = '--------- beginning of events'
EVENT_FORMAT = ('-v','threadtime','-v','epoch')
FIXTURE_KEYS = {'rest','dueEpoch','appUid','originalCapture','originalHash','routine',
                'restoreDefault','restoreLast','startProcess'}
REST_KEYS = {'owner','capture','exercise','set','generation','duration','startElapsed','startEpoch',
             'accumulated','running','notified','boot','scheduled'}
UUID = re.compile(r'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}')


def unique(pairs):
    out = {}
    for key, value in pairs:
        require(key not in out, 'duplicate-fixture-key')
        out[key] = value
    return out


def fixture(raw, planned):
    try:
        f = json.loads(raw, object_pairs_hook=unique)
    except (ValueError, TypeError):
        raise Rejected('invalid-private-fixture') from None
    require(type(f) is dict and set(f) == FIXTURE_KEYS, 'invalid-fixture-keys')
    r = f['rest']
    require(type(r) is dict and set(r) == REST_KEYS, 'invalid-rest-keys')
    for key in ('capture','generation'):
        require(type(r[key]) is str and UUID.fullmatch(r[key]), 'invalid-owned-rest-id')
    for key in ('originalCapture','routine'):
        require(type(f[key]) is str and UUID.fullmatch(f[key]), 'invalid-fixture-id')
    require(type(r['owner']) is str and re.fullmatch(r'[A-Za-z0-9_-]{20,128}',r['owner']) and
            r['capture'] != f['originalCapture'], 'invalid-fixture-owner')
    require(type(f['originalHash']) is str and re.fullmatch(r'[a-f0-9]{64}', f['originalHash']),
            'invalid-original-hash')
    for k in ('dueEpoch','appUid','startProcess'):
        require(type(f[k]) is int and f[k]>0, 'invalid-fixture-number')
    for k in ('exercise','set','duration','startElapsed','startEpoch','accumulated','boot'):
        require(type(r[k]) is int and r[k]>=0, 'invalid-rest-number')
    require(f['restoreDefault']==f['restoreLast']=='60' and r['exercise']==r['set']==r['accumulated']==0 and
            r['duration']==planned and 180<=planned<=86400 and r['running'] is True and
            r['notified'] is False and r['scheduled'] is True and
            abs(f['dueEpoch']-(r['startEpoch']+r['duration']*1000))<=100,
            'invalid-planned-rest')
    require(f['appUid']>=10000 and f['appUid']<=19999, 'not-disposable-app-uid')
    return f


def clock(raw):
    a,b = policy.one_matches(r'^  nowRTC=([0-9]+)=[^\n]+ nowELAPSED=([0-9]+)$',policy.text(raw),'ambiguous-clock')
    return int(a),int(b)


def alarm_section(raw, heading, optional=False):
    data = policy.text(raw)
    lines = data.splitlines()
    matches = [i for i,line in enumerate(lines) if line.lstrip().startswith(heading+':')]
    if optional and not matches: return None
    require(len(matches)==1,'alarm-section-not-unique')
    i=matches[0]
    line=lines[i]
    prefix=len(line)-len(line.lstrip())
    m=re.fullmatch(re.escape(' '*prefix+heading+': ')+ALARM_SUMMARY,line)
    require(m is not None, 'unsupported-alarm-summary')
    # AOSP prints Idle mode state with increased indentation of the header
    # and its dumped details at that same indent; next-wake details one deeper.
    section=[]
    for item in lines[i+1:]:
        if not item.strip(): break
        if len(item)-len(item.lstrip())<prefix: break
        section.append(item)
    require(bool(section),'alarm-details-missing')
    result={'alarmIdentity':m[1],'type':int(m[2]),'origWhen':int(m[3]),'whenElapsed':int(m[4]),'package':m[5]}
    body='\n'.join(section)
    result['tag']=policy.one_matches(r'^[ ]+tag=(\S+)$',body,'alarm-tag-not-unique')
    flags=policy.one_matches(r'^[ ]+type=\S+ origWhen=.* flags=0x([0-9a-f]+)$',body,'alarm-flags-not-unique')
    result['flags']=int(flags,16)
    result['details']=body
    return result


def pending_identity(body, field, kind):
    # API36 PendingIntent.toString delegates to the local binder's
    # PendingIntentRecord.toString; retain the exact object/record privately.
    pattern=(r'^ +' + re.escape(field) + r'=PendingIntent\{([0-9a-f]+): PendingIntentRecord\{([0-9a-f]+) ' +
             re.escape(PKG) + r' ' + kind + r'(?: \(allowlist: [^\r\n{}]+\))?\}\}$')
    return policy.one_matches(pattern,body,'owned-pending-intent-identity-unsupported')


def same_alarm(raw, f, optional=False, original=None):
    a=alarm_section(raw,'Next wake from idle',optional)
    if a is None:return None
    r=f['rest'];tag=TAG_PREFIX+r['generation']
    require(a['package']==PKG and a['type']==0 and a['origWhen']==f['dueEpoch'] and
            a['tag']==tag and a['flags']&2 and
            abs(a['whenElapsed']-(r['startElapsed']+r['duration']*1000))<=100 and
            bool(re.search(r'^ +Alarm clock:$',a['details'],re.M)) and
            bool(re.search(r'^ +operation=PendingIntent\{',a['details'],re.M)) and
            bool(re.search(r'^ +type=RTC_WAKEUP .* window=0 .* repeatInterval=0 ',a['details'],re.M)),
            'not-owned-exact-alarm-clock')
    a['operationIdentity']=pending_identity(a['details'],'operation','broadcastIntent')
    a['showIdentity']=pending_identity(a['details'],'showIntent','startActivity')
    if original is not None:
        require(all(a[key]==original[key] for key in ('alarmIdentity','operationIdentity','showIdentity','tag','package',
                    'type','origWhen','whenElapsed','flags')),'owned-alarm-replaced')
    return a


def idle_target(raw, optional=False):
    a=alarm_section(raw,'Idling until',optional)
    if a is None:return None
    require(a['package']=='android' and a['type']==2 and a['tag']=='*walarm*:DeviceIdleController.deep' and
            a['flags']&16, 'not-system-idle-until')
    return a['whenElapsed']


RECEIVER='{'+PKG+'/es.codeoverdose.gym.timer.RestAlarmReceiver}'
ACTIVITY='{'+PKG+'/es.codeoverdose.gym.MainActivity}'
# API36 ActivityTaskSupervisor and TaskFragment have four exact activity
# hosting labels (top/next variants depend on current task lifecycle).
ACTIVITY_HOSTS={'activity','top-activity','next-activity','next-top-activity'}
EVENT_TAGS=('device_idle:I','device_idle_wake_from_idle:I','notification_enqueue:I','am_proc_start:I')


def unquote(text):
    return text[1:-1] if text.startswith('"') and text.endswith('"') else text


def event_rows(raw):
    """Exact actual API36 selected binary event records, in printed order.
    One optional initial divider only; no broad whitespace/dash skip, legacy
    guessing, deduplication or discarding a complete line."""
    if raw=='':return []
    require(type(raw) is str and raw.endswith('\n') and '\r' not in raw and '\t' not in raw and
            len(raw.encode('utf-8'))<=policy.MAX_BYTES,'unsupported-event-log-format')
    records=[];previous=None
    for ix,line in enumerate(raw[:-1].split('\n')):
        if ix==0 and line==EVENT_HEADER:continue
        parsed=EVENT.fullmatch(line)
        require(parsed is not None,'unsupported-event-log-format')
        epoch_field,ms,pid_field,tid_field,priority,name,body=parsed.groups()
        require(len(epoch_field)==19 and len(pid_field)<=10 and len(tid_field)<=10,'unsupported-event-log-format')
        epoch,pid,tid=int(epoch_field),int(pid_field),int(tid_field)
        require(epoch_field==f'{epoch:19d}' and pid_field==f'{pid:5d}' and tid_field==f'{tid:5d}' and
                0<pid<=2147483647 and 0<tid<=2147483647 and priority=='I' and
                name+':I' in EVENT_TAGS and body.startswith('[') and body.endswith(']') and
                all(ord(c)>=32 and ord(c)!=127 for c in body),'unsupported-event-log-format')
        stamp=epoch*1000+int(ms)
        require(previous is None or stamp>=previous,'event-log-timestamp-regression')
        previous=stamp
        records.append((stamp,pid,tid,priority,name,body))
    return records


def events_from_rows(rows, since_epoch, f):
    result={'alarmActive':[],'wake':[],'enqueue':[],'processStarts':[]}
    target=TAG_PREFIX+f['rest']['generation']
    for stamp,_,__,___,name,body in rows:
        if stamp<since_epoch:continue
        if name=='device_idle':
            if body in ('[0,alarm]','[0,"alarm"]'):result['alarmActive'].append(stamp)
        elif name=='device_idle_wake_from_idle':
            if target in body:
                require(body in ('[0,'+target+']','[1,'+target+']','[0,"'+target+'"]','[1,"'+target+'"]'),
                        'unknown-owned-wake-event')
                result['wake'].append(stamp)
        elif name=='notification_enqueue':
            head=re.match(r'^\[([0-9]+),([0-9]+),([^,]+),([0-9]+),',body)
            if PKG in body:require(head is not None,'malformed-owned-notification-event')
            if head and unquote(head[3])==PKG and head[4]=='42':
                # NMS API36: callingUid, callingPid, pkg, id, tag, userId,
                # noteString, enqueueStatus (NEW=0), appProvided (1).
                tail=re.fullmatch(r'([^,]+),([0-9]+),(.+),([0-9]+),([0-9]+)\]',body[head.end():])
                require(tail is not None and int(head[1])==f['appUid'] and
                        unquote(tail[1])=='NULL' and tail[2]=='0' and tail[4]=='0' and tail[5]=='1',
                        'invalid-owned-notification-enqueue')
                result['enqueue'].append((stamp,int(head[2])))
        elif name=='am_proc_start':
            match=re.fullmatch(r'\[([0-9]+),([0-9]+),([0-9]+),([^,]+),([^,]+),([^,]+)\]',body)
            if PKG in body:require(match is not None,'malformed-owned-process-event')
            if match and unquote(match[4])==PKG:
                require(int(match[3])==f['appUid'] and match[1]=='0','foreign-process-uid')
                result['processStarts'].append((stamp,int(match[2]),unquote(match[5]),unquote(match[6])))
        else:
            raise Rejected('unexpected-event-tag')
    return result


def events(raw, since_epoch, f):
    return events_from_rows(event_rows(raw),since_epoch,f)


def activity_marker(rows,f):
    matches=[row for row in rows if row[1]==f['startProcess']]
    if not matches:return False # stream may still be catching up
    require(len(matches)==1,'ambiguous-initial-activity-marker')
    stamp,_,hosting,component=matches[0]
    require(f['rest']['startEpoch']-120000<=stamp<=f['rest']['startEpoch'] and
            hosting in ACTIVITY_HOSTS and component==ACTIVITY,'not-exact-initial-activity-marker')
    return True


NS_PER_MS = 1_000_000
WAKE_TAG = 'device_idle_wake_from_idle'


def boot_clock_offset(raw):
    """Exact wall clock minus boot clock in ns, as the kernel keeps it for its
    own timers (/proc/timer_list, root, read only). Every CPU has to agree."""
    bases={}
    for name,offset in re.findall(r'^  \.get_time:   (\w+)\n  \.offset:     ([0-9]+) nsecs$',policy.text(raw),re.M):
        bases.setdefault(name,[]).append(int(offset))
    names=('ktime_get','ktime_get_real','ktime_get_boottime')
    require(all(name in bases and len(set(bases[name]))==1 for name in names) and
            len({len(bases[name]) for name in names})==1 and bases['ktime_get'][0]==0 and
            bases['ktime_get_real'][0]>bases['ktime_get_boottime'][0],'kernel-clock-offset-unsupported')
    return bases['ktime_get_real'][0]-bases['ktime_get_boottime'][0]


def owned_wake_ns(raw,f,wake_ms):
    """The one owned wake event again, now with the nanoseconds logd stored.
    It has to be the very event of the continuous stream."""
    target=TAG_PREFIX+f['rest']['generation'];found=[]
    for ix,line in enumerate(policy.text(raw).splitlines()):
        if ix==0 and line==EVENT_HEADER:continue
        row=re.fullmatch(r'[ ]*([0-9]+)\.([0-9]{9})[ ]+[0-9]+[ ]+[0-9]+ I '+WAKE_TAG+r': (\[.*\])',line)
        require(row is not None,'wake-nanoseconds-unsupported')
        if target not in row[3]:continue
        require(row[3] in ('[0,'+target+']','[1,'+target+']','[0,"'+target+'"]','[1,"'+target+'"]'),
                'unknown-owned-wake-event')
        found.append(int(row[1])*1_000_000_000+int(row[2]))
    require(len(found)==1 and found[0]//NS_PER_MS==wake_ms,'wake-nanoseconds-not-same-event')
    return found[0]


def wake_measure(f,when_elapsed,offset,wake_ns):
    """Android fires this alarm when its boot clock reaches whenElapsed, not when
    the wall clock reads the due time. The wake is logged with the wall clock.
    With the kernel's own offset both stand on the boot clock, to the ns, so
    no tolerance is needed. The labels in ms stay as information: each clock
    drops its own fraction, so a wake on time can read one ms before due."""
    alarm_ns=when_elapsed*NS_PER_MS;rest=f['rest']
    return {'schemaVersion':1,'clock':'CLOCK_BOOTTIME','resolutionNs':1,
            'wakeFromAlarmDueNs':wake_ns-offset-alarm_ns,
            'wallDueFromAlarmDueNs':f['dueEpoch']*NS_PER_MS-offset-alarm_ns,
            'wakeLabelFromDueMs':wake_ns//NS_PER_MS-f['dueEpoch'],
            'registeredElapsedFromAppDueMs':when_elapsed-(rest['startElapsed']+rest['duration']*1000)}


def replay_wake_measure(m):
    require(type(m) is dict and set(m)=={'schemaVersion','clock','resolutionNs','wakeFromAlarmDueNs',
            'wallDueFromAlarmDueNs','wakeLabelFromDueMs','registeredElapsedFromAppDueMs'} and
            all(type(v) is int for k,v in m.items() if k!='clock') and m['schemaVersion']==1 and
            m['clock']=='CLOCK_BOOTTIME' and m['resolutionNs']==1,'wake-measure-schema')
    # The registration turned the wall due into a boot due in whole ms: both
    # differ by less than one, or the relation of the clocks has changed.
    require(abs(m['wallDueFromAlarmDueNs'])<NS_PER_MS and abs(m['registeredElapsedFromAppDueMs'])<=100 and
            m['wakeLabelFromDueMs']==(m['wakeFromAlarmDueNs']-m['wallDueFromAlarmDueNs'])//NS_PER_MS,
            'wake-measure-clock-relation')
    require(0<=m['wakeFromAlarmDueNs']<=LATE_MS*NS_PER_MS,'wake-not-within-alarm-clock-window')
    return True


def require_clock_relation(f,when_elapsed,offset):
    """Known before the long wait: a registration that Android rounded by one
    whole ms or more (a pause between its two clock reads) cannot be proved."""
    require(abs(f['dueEpoch']*NS_PER_MS-offset-when_elapsed*NS_PER_MS)<NS_PER_MS,'wake-measure-clock-relation')


def measured_wake(device,f,when_elapsed,offset,ev):
    if len(ev['wake'])!=1:return None # any other count is refused by the event proof
    require(device.clock_offset()==offset,'kernel-clock-offset-changed')
    return wake_measure(f,when_elapsed,offset,device.wake_ns(f,ev['wake'][0]))


def event_proof(ev,f,receiver_pid,delivered,measure=None):
    due=f['dueEpoch']
    require(len(ev['wake'])==len(ev['enqueue'])==len(ev['processStarts'])==1,'event-count-not-exact')
    wake=ev['wake'][0]
    event_epoch,event_pid,hosting,component=ev['processStarts'][0]
    enqueue_epoch,enqueue_pid=ev['enqueue'][0]
    # Without a measure on the boot clock the label itself has to be on time.
    on_time=due<=wake if measure is None else (replay_wake_measure(measure) and
                                              wake-due==measure['wakeLabelFromDueMs'])
    require(on_time and wake<=event_epoch and due<=event_epoch<=enqueue_epoch<=delivered+LATE_MS and
            event_epoch-due<=LATE_MS and enqueue_epoch-due<=LATE_MS and 0<=delivered-due<=LATE_MS and
            abs(enqueue_epoch-delivered)<=LATE_MS and receiver_pid!=f['startProcess'] and
            receiver_pid==event_pid==enqueue_pid and hosting=='broadcast' and component==RECEIVER,
            'cold-receiver-order-or-identity')
    return {'wakeFromDueMs':wake-due,'receiverStartFromDueMs':event_epoch-due,
            'enqueueFromDueMs':enqueue_epoch-due,'notificationFromDueMs':delivered-due,
            'wakeCount':1,'receiverStartCount':1,'newAppProvidedEnqueueCount':1,'receiverUidAndPidBound':True}


def event_failure_diagnostic(ev,f,receiver_pid,delivered):
    """Fixed redacted observation; never an alternative admission predicate."""
    due=f['dueEpoch']
    counts={k:min(len(ev[k]),2) for k in ('wake','processStarts','enqueue')}
    exact=all(v==1 for v in counts.values())
    def offset(value):
        if value is None:return None
        delta=value-due
        return 'BELOW' if delta < -120000 else 'ABOVE' if delta > 120000 else delta
    wake=process=enqueue=event_pid=enqueue_pid=hosting=component=None
    if counts['wake']==1:wake=ev['wake'][0]
    if counts['processStarts']==1:process,event_pid,hosting,component=ev['processStarts'][0]
    if counts['enqueue']==1:enqueue,enqueue_pid=ev['enqueue'][0]
    hosts={'broadcast':'BROADCAST','activity':'ACTIVITY','top-activity':'TOP_ACTIVITY',
           'next-activity':'NEXT_ACTIVITY','next-top-activity':'NEXT_TOP_ACTIVITY',
           'service':'SERVICE','content provider':'CONTENT_PROVIDER'}
    expected=RECEIVER[1:-1]
    short=PKG+'/.timer.RestAlarmReceiver'
    categories={RECEIVER:'EXPECTED_BRACED_FULL',expected:'EXPECTED_FLAT_FULL',
                '{'+short+'}':'PACKAGE_RELATIVE_BRACED',short:'PACKAGE_RELATIVE_FLAT',
                'ComponentInfo'+RECEIVER:'EXPECTED_COMPONENT_INFO',
                expected.split('/',1)[1]:'EXPECTED_CLASS_ONLY'}
    clauses={'countsExact':exact,'wakeAtOrAfterDue':None,'receiverAtOrAfterWake':None,
             'enqueueAtOrAfterReceiver':None,'enqueueByPostPlusLate':None,
             'receiverByDuePlusLate':None,'enqueueByDuePlusLate':None,
             'postWithinDueWindow':None,'enqueuePostDeltaWithinLate':None,
             'receiverNewPid':None,'receiverMatchesEventPid':None,
             'receiverMatchesEnqueuePid':None,'eventMatchesEnqueuePid':None,
             'hostingBroadcast':None,'componentExact':None}
    if exact:
        clauses.update(wakeAtOrAfterDue=due<=wake,receiverAtOrAfterWake=wake<=process,
            enqueueAtOrAfterReceiver=process<=enqueue,enqueueByPostPlusLate=enqueue<=delivered+LATE_MS,
            receiverByDuePlusLate=process-due<=LATE_MS,enqueueByDuePlusLate=enqueue-due<=LATE_MS,
            postWithinDueWindow=0<=delivered-due<=LATE_MS,enqueuePostDeltaWithinLate=abs(enqueue-delivered)<=LATE_MS,
            receiverNewPid=receiver_pid!=f['startProcess'],receiverMatchesEventPid=receiver_pid==event_pid,
            receiverMatchesEnqueuePid=receiver_pid==enqueue_pid,eventMatchesEnqueuePid=event_pid==enqueue_pid,
            hostingBroadcast=hosting=='broadcast',componentExact=component==RECEIVER)
    return {'schemaVersion':1,'kind':'cold-event-aggregate-observation','countsCappedAtTwo':counts,
            'wakeFromDueMs':offset(wake),'receiverStartFromDueMs':offset(process),
            'enqueueFromDueMs':offset(enqueue),'notificationFromDueMs':offset(delivered),
            'hostingCategory':None if hosting is None else hosts.get(hosting,'OTHER'),
            'componentCategory':None if component is None else categories.get(component,'OTHER'),
            'clauses':clauses}


def replay_event_failure_diagnostic(d,reason):
    """Closed redacted failure replay, never an alternative positive gate."""
    timing=('wakeAtOrAfterDue','receiverAtOrAfterWake','enqueueAtOrAfterReceiver','enqueueByPostPlusLate',
            'receiverByDuePlusLate','enqueueByDuePlusLate','postWithinDueWindow','enqueuePostDeltaWithinLate')
    identities=('receiverNewPid','receiverMatchesEventPid','receiverMatchesEnqueuePid','eventMatchesEnqueuePid',
                'hostingBroadcast','componentExact')
    require(type(d) is dict and set(d)=={'schemaVersion','kind','countsCappedAtTwo','wakeFromDueMs',
            'receiverStartFromDueMs','enqueueFromDueMs','notificationFromDueMs','hostingCategory',
            'componentCategory','clauses'} and type(d['schemaVersion']) is int and d['schemaVersion']==1 and
            d['kind']=='cold-event-aggregate-observation','event-diagnostic-schema')
    counts=d['countsCappedAtTwo'];clauses=d['clauses']
    require(type(counts) is dict and set(counts)=={'wake','processStarts','enqueue'} and
            all(type(v) is int and 0<=v<=2 for v in counts.values()) and
            type(clauses) is dict and set(clauses)=={'countsExact',*timing,*identities},
            'event-diagnostic-counts-or-clauses')
    exact=all(v==1 for v in counts.values())
    require(clauses['countsExact'] is exact and
            reason==('cold-receiver-order-or-identity' if exact else 'event-count-not-exact'),
            'event-diagnostic-cause')
    def valid_offset(v):
        return type(v) is int and -120000<=v<=120000 or type(v) is str and v in ('BELOW','ABOVE')
    for count,key in (('wake','wakeFromDueMs'),('processStarts','receiverStartFromDueMs'),('enqueue','enqueueFromDueMs')):
        require(valid_offset(d[key]) if counts[count]==1 else d[key] is None,'event-diagnostic-offset')
    require(valid_offset(d['notificationFromDueMs']),'event-diagnostic-offset')
    hosts={'BROADCAST','ACTIVITY','TOP_ACTIVITY','NEXT_ACTIVITY','NEXT_TOP_ACTIVITY','SERVICE','CONTENT_PROVIDER','OTHER'}
    components={'EXPECTED_BRACED_FULL','EXPECTED_FLAT_FULL','PACKAGE_RELATIVE_BRACED','PACKAGE_RELATIVE_FLAT',
                'EXPECTED_COMPONENT_INFO','EXPECTED_CLASS_ONLY','OTHER'}
    require((type(d['hostingCategory']) is str and d['hostingCategory'] in hosts and
             type(d['componentCategory']) is str and d['componentCategory'] in components)
            if counts['processStarts']==1 else d['hostingCategory'] is None and d['componentCategory'] is None,
            'event-diagnostic-category')
    if not exact:
        require(all(clauses[k] is None for k in (*timing,*identities)),'event-diagnostic-nullable')
        return True
    require(all(type(clauses[k]) is bool for k in (*timing,*identities)),'event-diagnostic-boolean')
    # A finite offset is exact. A clipped category represents a closed
    # one-sided integer interval. Derive only comparisons decided for every
    # possible value in those intervals; do not guess an uncaptured magnitude.
    def bounds(v):
        if v=='BELOW':return float('-inf'),-120001
        if v=='ABOVE':return 120001,float('inf')
        return v,v
    def le(a,b,shift=0):
        alo,ahi=bounds(a);blo,bhi=bounds(b)
        if ahi<=blo+shift:return True
        if alo>bhi+shift:return False
        return None
    def both(a,b):
        if a is False or b is False:return False
        if a is True and b is True:return True
        return None
    w,p,e,n=(d[k] for k in ('wakeFromDueMs','receiverStartFromDueMs','enqueueFromDueMs','notificationFromDueMs'))
    derived={'wakeAtOrAfterDue':le(0,w),'receiverAtOrAfterWake':le(w,p),
             'enqueueAtOrAfterReceiver':le(p,e),'enqueueByPostPlusLate':le(e,n,LATE_MS),
             'receiverByDuePlusLate':le(p,LATE_MS),'enqueueByDuePlusLate':le(e,LATE_MS),
             'postWithinDueWindow':both(le(0,n),le(n,LATE_MS)),
             'enqueuePostDeltaWithinLate':both(le(e,n,LATE_MS),le(n,e,LATE_MS))}
    require(all(v is None or clauses[k] is v for k,v in derived.items()),'event-diagnostic-timing')
    require(sum(clauses[k] for k in ('receiverMatchesEventPid','receiverMatchesEnqueuePid','eventMatchesEnqueuePid'))!=2 and
            clauses['hostingBroadcast'] is (d['hostingCategory']=='BROADCAST') and
            clauses['componentExact'] is (d['componentCategory']=='EXPECTED_BRACED_FULL'),
            'event-diagnostic-identity')
    require(any(clauses[k] is False for k in (*timing,'receiverNewPid','receiverMatchesEventPid',
            'receiverMatchesEnqueuePid','hostingBroadcast','componentExact')),'event-diagnostic-no-original-failure')
    return True


def failure_line(report):
    """One closed line for the job log when a run is red: the fixed reason
    and due-relative numbers already present in the redacted receipt. Never
    raw events, identities or anything that could turn a run green."""
    keep=('kind','failure','eventFailureDiagnostic','eventFailureDiagnosticRejected','clockBoundaryRejection',
          'wakeBitCategory','initialFuturityMs','forceFuturityMs','prewakeFromDueMs','prewakeTargetFromDueMs','prewakeReason',
          'prewakeEventCount','idleRereads','wakeMeasure','normalKillAbsent','registrationIdentityPreserved','restorationVerified')
    line={k:report[k] for k in keep if report.get(k) is not None}
    fields=('rtcFromDueMs','elapsedFromDueMs','deepState','processAbsent')
    samples=report.get('timeline') or []
    line['samples']=len(samples)
    offsets=[row['rtcFromDueMs']-row['elapsedFromDueMs'] for row in samples
             if type(row.get('rtcFromDueMs')) is int and type(row.get('elapsedFromDueMs')) is int]
    line['clockLabelOffsets']={str(v):offsets.count(v) for v in sorted(set(offsets))[:8]}
    line['lastSamples']=[{k:row[k] for k in fields if type(row.get(k)) in (int,bool,str)} for row in samples[-4:]]
    return 'Closed alarm failure: '+json.dumps(line,sort_keys=True)


def idle_reading(device):
    """Idle dump, power and deep state: three commands at three instants."""
    raw=device.cmd('dumpsys','deviceidle');idle=policy.idle_snapshot(raw);power=device.power()
    return raw,idle,power,device.cmd('cmd','deviceidle','get','deep').strip()


def left_idle_between_reads(idle,power,deep):
    """Only the exit from deep idle: the first instant still IDLE, a later one not."""
    return idle['deepState']=='IDLE' and (deep!='IDLE' or not power['idle'])


def require_asleep(idle,power):
    require(not idle['screenOn'] and not idle['charging'] and not power['powered'] and
            power['wakefulness'] in ('Asleep','Dozing'),'device-woke-externally')


def prove_event_with_diagnostic(report,ev,f,receiver_pid,delivered,measure=None):
    diagnostic=event_failure_diagnostic(ev,f,receiver_pid,delivered)
    try:return event_proof(ev,f,receiver_pid,delivered,measure)
    except Rejected as failure:
        try:replay_event_failure_diagnostic(diagnostic,str(failure))
        except Rejected:report['eventFailureDiagnosticRejected']=True
        else:report['eventFailureDiagnostic']=diagnostic
        raise


def notification(raw, notification_id=42):
    # Existing installed cold-alarm proof shape; private raw never published.
    raw=policy.text(raw)
    matches=re.findall(r'^  Notification List:[ \t]*\n(.*?)(?=^  \S|\Z)',raw,re.M|re.S)
    require(len(matches)==1,'notification-list-unsupported')
    active=matches[0].split('NotificationRecord(')[1:]
    result=[]
    for block in active:
        if not re.search(r'\bpkg='+re.escape(PKG)+r'(?:\s|,|\))',block[:500]) or not re.search(r'\bid='+str(notification_id)+r'\b',block[:500]):continue
        found=re.findall(r'\bmUpdateTimeMs=([0-9]+)',block)
        if not found:found=re.findall(r'\bpostTime=([0-9]+)',block)
        require(len(found)==1,'notification-time-ambiguous')
        result.append(int(found[0]))
    require(len(result)<=1,'multiple-active-owned-alerts')
    return result[0] if result else None


def notification42(raw):return notification(raw)


def owned_notification_ids(raw):
    """API36 NotificationShellCmd 'list' prints active keys, zero records
    is exactly empty output. StatusBarNotification key starts with
    user|package|id|tag|uid, plus an optional override group. Only the exact
    first three fields are needed for owned-ID absence. Unknown lines fail
    closed; private foreign keys are never printed or retained in evidence."""
    if raw=='':return set()
    rows=policy.text(raw).splitlines()
    require(bool(rows) and len(rows)==len(set(rows)),'notification-key-list-ambiguous')
    ids=set()
    for row in rows:
        key=re.fullmatch(r'(-?[0-9]+)\|([A-Za-z0-9_.]+)\|(-?[0-9]+)\|(.*)\|([0-9]+)(?:\|.+)?',row)
        require(key is not None,'notification-key-list-unsupported')
        if key[2]==PKG:ids.add(int(key[3]))
    return ids


class EventStream:
    """Continuous filtered private event capture. A historical app launch
    marker observed before kill also establishes that streaming began before
    our proof window. No ring-buffer-only evidence over the long interval."""
    def __init__(self,device,path):
        self.path=Path(path);self.error=Path(str(path)+'.stderr')
        self.out=self.path.open('xb');self.err=self.error.open('xb')
        try:
            self.proc=subprocess.Popen(device.prefix+['logcat','-b','events',*EVENT_FORMAT,'-s',*EVENT_TAGS],
                                       stdout=self.out,stderr=self.err)
        except OSError:
            self.out.close();self.err.close()
            raise Rejected('event-stream-start-failed') from None
    def complete_rows(self):
        require(self.proc.poll() is None and self.error.stat().st_size==0 and
                self.path.stat().st_size<=policy.MAX_BYTES,'event-stream-interrupted-or-overflow')
        try:
            with self.path.open('rb') as handle:raw=handle.read(policy.MAX_BYTES+1)
            require(len(raw)<=policy.MAX_BYTES and self.proc.poll() is None and self.error.stat().st_size==0 and
                    self.path.stat().st_size<=policy.MAX_BYTES,'event-stream-interrupted-or-overflow')
            # A concurrently written final fragment is never evidence and is
            # re-read later. Split BYTES before decoding possible partial UTF8.
            if raw and not raw.endswith(b'\n'):
                complete,sep,_=raw.rpartition(b'\n');raw=complete+sep
            return event_rows(raw.decode('utf-8'))
        except (OSError,UnicodeError):raise Rejected('event-stream-unreadable') from None
    def read(self,since,f):
        return events_from_rows(self.complete_rows(),since,f)
    def close(self):
        try:
            if self.proc.poll() is None:
                self.proc.terminate()
                try:self.proc.wait(timeout=5)
                except subprocess.TimeoutExpired:self.proc.kill();self.proc.wait(timeout=5)
        finally:self.out.close();self.err.close()


class Device:
    def __init__(self, serial, budget_seconds):
        self.adb=venue.Adb(serial,budget_seconds=budget_seconds)
        self.serial=serial
        self.prefix=['adb','-s',serial,'shell']
    def cmd(self,*args, absent=False, timeout=20):
        # Fixed commands at call sites; fixture values are not interpolated
        # into commands. Never invoke a shell string containing untrusted text.
        try:
            r=subprocess.run(self.prefix+list(args),capture_output=True,timeout=timeout,check=False)
        except (OSError,subprocess.SubprocessError):
            raise Rejected('adb-command-failed') from None
        require(not r.stderr.strip() and len(r.stdout)<=policy.MAX_BYTES,'adb-command-failed')
        if absent and r.returncode==1 and not r.stdout.strip():return ''
        require(r.returncode==0,'adb-command-failed')
        try:return r.stdout.decode('utf-8')
        except UnicodeError:raise Rejected('adb-nontext') from None
    def alarm(self):return self.cmd('dumpsys','alarm')
    def idle(self):return policy.idle_snapshot(self.cmd('dumpsys','deviceidle'))
    def power(self):return venue.power(self.cmd('dumpsys','power'))
    def pids(self):
        value=self.cmd('pidof',PKG,absent=True).strip()
        require(not value or re.fullmatch(r'[0-9]+(?: [0-9]+)*',value),'pid-unsupported')
        return [int(x) for x in value.split()]
    def pid(self):return bool(self.pids())
    def offline(self):
        rows=self.cmd('cmd','wifi','status').splitlines()
        require(bool(rows) and rows[0].strip().lower()=='wifi is disabled' and
                self.cmd('settings','get','global','airplane_mode_on').strip()=='1',
                'offline-state-lost')
    def note(self,notification_id=42):return notification(self.cmd('dumpsys','notification','--noredact'),notification_id)
    def own_notification_ids(self):return owned_notification_ids(self.cmd('cmd','notification','list'))
    def clock_offset(self):return boot_clock_offset(self.cmd('su','0','cat','/proc/timer_list'))
    def wake_ns(self,f,wake_ms):
        return owned_wake_ns(self.cmd('logcat','-b','events',*EVENT_FORMAT,'-v','nsec','-d','-s',WAKE_TAG+':I'),f,wake_ms)
    def boot(self):
        value=self.cmd('settings','get','global','boot_count').strip()
        require(re.fullmatch(r'[0-9]+',value),'boot-count-unsupported')
        return int(value)
    def raw_event_rows(self,timeout=20):
        return event_rows(self.cmd('logcat','-b','events',*EVENT_FORMAT,'-d','-s',*EVENT_TAGS,timeout=timeout))
    def events(self,since,f):
        return events_from_rows(self.raw_event_rows(),since,f)


def replay(report):
    """Independently replay fixed public values, never identities or raw dumps.
    Source-derived booleans alone cannot pass this gate."""
    keys={'schemaVersion','kind','effectivePolicy','plannedDurationMs','initialFuturityMs','forceFuturityMs',
          'initialJobBudgetSeconds','setupReserveMs','postDueReserveMs','remainingBeforeForceMs','remainingAfterHostMs',
          'idleStableMs','normalKillAbsent','eventStreamCoveredKill','registrationIdentityPreserved','venueProof',
          'alarmActiveFromDueMs','timeline','idleRereads','prewakeReason','prewakeEventCount','prewakeFromDueMs',
          'prewakeTargetFromDueMs','wakeMeasure','events','restorationVerified','appPersistedProofRequired','failure'}
    require(type(report) is dict and set(report)==keys and type(report['schemaVersion']) is int and
            report['schemaVersion']==4 and report['kind']=='local-doze-alarm-host-only' and
            report['appPersistedProofRequired'] is True and report['failure'] is None and
            all(type(report[k]) is int for k in ('plannedDurationMs','initialFuturityMs','forceFuturityMs',
                'initialJobBudgetSeconds','setupReserveMs','postDueReserveMs','remainingBeforeForceMs','remainingAfterHostMs',
                'idleStableMs','idleRereads','prewakeEventCount','prewakeFromDueMs','prewakeTargetFromDueMs')) and
            type(report['venueProof']) is dict and set(report['venueProof'])=={'before','restored','forceAttempted',
                'forceResult','restorationVerified','stableIdleMs','idleSamples'},'replay-top-level-schema')
    p=report['effectivePolicy'];t=report['timeline'];e=report['events']
    require(type(p) is dict and set(p)=={'horizonMs','minimumFuzzMs','maximumFuzzMs'} and
            all(type(v) is int and 0<=v<=policy.MAX_POLICY_MS for v in p.values()) and p['minimumFuzzMs']<=p['maximumFuzzMs'],
            'replay-policy')
    budget=report['initialJobBudgetSeconds']
    require(900<=budget<=policy.MAX_JOB_SECONDS-policy.TERMINAL_RESERVE_SECONDS and
            report['setupReserveMs']==policy.SETUP_RESERVE_MS and
            report['postDueReserveMs']==policy.POST_DUE_RESERVE_SECONDS*1000 and
            report['plannedDurationMs']==policy.planned_rest_seconds(p,budget)*1000 and
            report['forceFuturityMs']+report['postDueReserveMs']<=report['remainingBeforeForceMs']<=budget*1000 and
            0<report['remainingAfterHostMs']<=report['remainingBeforeForceMs'],
            'replay-job-budget')
    require(type(t) is list and 3<=len(t)<=1000 and report['idleRereads'] in (0,1) and
            report['idleStableMs']>=500 and report['restorationVerified'] is True and
            p['horizonMs']+SETUP_MARGIN_MS<report['forceFuturityMs']<=report['initialFuturityMs']<=report['plannedDurationMs']+100 and
            report['normalKillAbsent'] is True and report['eventStreamCoveredKill'] is True and
            report['registrationIdentityPreserved'] is True and venue.replay(report['venueProof']),
            'replay-admission')
    require(type(e) is dict and set(e)=={'wakeFromDueMs','receiverStartFromDueMs','enqueueFromDueMs','notificationFromDueMs',
                    'wakeCount','receiverStartCount','newAppProvidedEnqueueCount','receiverUidAndPidBound'} and
            all(type(e[k]) is int and 0<=e[k]<=LATE_MS for k in ('receiverStartFromDueMs','enqueueFromDueMs','notificationFromDueMs')) and
            replay_wake_measure(report['wakeMeasure']) and type(e['wakeFromDueMs']) is int and
            e['wakeFromDueMs']==report['wakeMeasure']['wakeLabelFromDueMs'] and
            e['wakeFromDueMs']<=e['receiverStartFromDueMs']<=e['enqueueFromDueMs']<=e['notificationFromDueMs']+LATE_MS and
            all(type(e[k]) is int and e[k]==1 for k in ('wakeCount','receiverStartCount','newAppProvidedEnqueueCount')) and
            e['receiverUidAndPidBound'] is True,'replay-delivery')
    previous=None;last_idle=None
    for sample in t:
        require(type(sample) is dict and set(sample)=={'rtcFromDueMs','elapsedFromDueMs','hostBeforeMs','hostAfterMs','bootUnchanged',
                             'policyUnchanged','alarmIdentitySame','deepState','cmdDeep','powerIdle','screenOff',
                             'unpowered','processAbsent','idleTargetFromDueMs'} and
                all(type(sample[k]) is int for k in ('rtcFromDueMs','elapsedFromDueMs','hostBeforeMs','hostAfterMs')) and
                all(sample[k] is True for k in ('bootUnchanged','policyUnchanged','screenOff','unpowered')) and
                type(sample['processAbsent']) is bool and type(sample['powerIdle']) is bool and
                sample['deepState'] in policy.STATES and sample['cmdDeep']==sample['deepState'] and
                0<=sample['hostBeforeMs']<=sample['hostAfterMs'] and
                abs(sample['rtcFromDueMs']-sample['elapsedFromDueMs'])<=350 and
                (sample['rtcFromDueMs']>=-NEAR_DUE_MS or sample['processAbsent']) and
                (sample['alarmIdentitySame'] is True if sample['rtcFromDueMs']<0 else sample['alarmIdentitySame'] is None) and
                (sample['deepState']=='IDLE')==sample['powerIdle'],'replay-sample')
        if previous is not None:
            delta=sample['elapsedFromDueMs']-previous['elapsedFromDueMs']
            require(delta>=0 and sample['hostBeforeMs']>=previous['hostAfterMs'] and
                    sample['hostBeforeMs']-previous['hostAfterMs']-500<=delta<=sample['hostAfterMs']-previous['hostBeforeMs']+500,
                    'replay-monotonic-clock')
        if sample['deepState']=='IDLE' and sample['powerIdle']:
            require(sample['rtcFromDueMs']<report['prewakeFromDueMs'],'replay-idle-reentry-after-prewake')
            require(type(sample['idleTargetFromDueMs']) is int and sample['elapsedFromDueMs']<sample['idleTargetFromDueMs']<=0,
                    'replay-idle-target')
            if sample['rtcFromDueMs']<report['prewakeFromDueMs']:last_idle=sample
        else:require(sample['idleTargetFromDueMs'] is None,'replay-unowned-idle-target')
        previous=sample
    pre=report['prewakeFromDueMs'];expected=report['prewakeTargetFromDueMs']
    evs=report['alarmActiveFromDueMs']
    require(type(evs) is list and 1<=len(evs)<=1000 and all(type(x) is int for x in evs) and evs==sorted(evs) and
            last_idle is not None and [x for x in evs if last_idle['rtcFromDueMs']<=x<0 and abs(x-expected)<=LATE_MS+350]==[pre],
            'replay-prewake-event-identity')
    require(type(pre) is int and -max(p['horizonMs'],p['maximumFuzzMs'])-LATE_MS<=pre<=-max(1,p['minimumFuzzMs']-LATE_MS) and
            report['prewakeReason']=='alarm' and report['prewakeEventCount']==1 and last_idle is not None and
            last_idle['idleTargetFromDueMs']==expected and abs(pre-expected)<=LATE_MS+350 and
            any(x['rtcFromDueMs']>=pre and x['rtcFromDueMs']<0 and x['deepState'] in ('ACTIVE','INACTIVE') and not x['powerIdle'] for x in t) and
            t[0]['deepState']=='IDLE' and t[0]['powerIdle'] and t[-1]['processAbsent'] is False,
            'replay-natural-prewake')
    return True


def require_job_remaining(window, minimum_ms):
    remaining=policy.actual_remaining_job_ms(window)
    require(remaining>=minimum_ms,'job-window-insufficient-remaining')
    return remaining


def initial_start_admission(device,f,planned_policy,job_window,registration,report):
    """Original shared read-only long registration/clean-device/PID/budget admission."""
    post_reserve=policy.POST_DUE_RESERVE_SECONDS*1000
    before=device.adb.snapshot();i,p,b,state=before
    report['venueProof']={'before':venue.fixed_snapshot(before),'restored':None,'forceAttempted':False,
                          'forceResult':'not-attempted','restorationVerified':False,'stableIdleMs':None,'idleSamples':[]}
    require(i['deepEnabled'] and not i['forceIdle'] and i['screenOn'] and i['charging'] and
            i['deepState']==state=='ACTIVE' and p['wakefulness']=='Awake' and not p['idle'] and p['powered'] and
            not b['updatesStopped'] and any(b[x] for x in ('AC','USB','Wireless','Dock')),
            'not-clean-device-before-alarm')
    registered=same_alarm(registration,f);reg_rtc,reg_elapsed=clock(registration)
    require(f['rest']['startEpoch']<=reg_rtc<f['dueEpoch'] and
            f['rest']['startElapsed']<=reg_elapsed<registered['whenElapsed'],'registration-dump-outside-start')
    initial=device.alarm();owned=same_alarm(initial,f,original=registered);rtc,elapsed=clock(initial)
    report['registrationIdentityPreserved']=True
    report['initialFuturityMs']=owned['whenElapsed']-elapsed
    require_job_remaining(job_window,report['initialFuturityMs']+post_reserve)
    require(report['initialFuturityMs']>planned_policy['horizonMs']+SETUP_MARGIN_MS and
            device.boot()==f['rest']['boot'] and device.pids()==[f['startProcess']] and device.note() is None,
            'initial-alarm-or-process-admission')
    device.offline()
    return before,owned


def run(device,f,planned_policy,job_window,stream_path,registration):
    """Host only. No instrumentation launches until receiver process/alert
    already observed. Keep private exact identities out of the evidence."""
    budget=job_window['initialBudgetSeconds']
    post_reserve=policy.POST_DUE_RESERVE_SECONDS*1000
    report={'schemaVersion':4,'kind':'local-doze-alarm-host-only','effectivePolicy':planned_policy,
            'plannedDurationMs':f['rest']['duration']*1000,'initialFuturityMs':None,'forceFuturityMs':None,
            'initialJobBudgetSeconds':budget,'setupReserveMs':policy.SETUP_RESERVE_MS,'postDueReserveMs':post_reserve,
            'remainingBeforeForceMs':None,'remainingAfterHostMs':None,
            'idleStableMs':None,'normalKillAbsent':False,'eventStreamCoveredKill':False,
            'registrationIdentityPreserved':False,'venueProof':None,'alarmActiveFromDueMs':[],
            'timeline':[],'idleRereads':0,'prewakeReason':None,'prewakeEventCount':0,'prewakeFromDueMs':None,
            'prewakeTargetFromDueMs':None,'wakeMeasure':None,'events':None,'restorationVerified':False,
            'appPersistedProofRequired':True,'failure':None}
    mutations=[];before=None;stream=None;delivery=None
    try:
        before,owned=initial_start_admission(device,f,planned_policy,job_window,registration,report)
        stream=EventStream(device,stream_path)
        # Require the known normal Activity launch marker before allowing a
        # normal kill; no log buffer continuity assumption after late read.
        until=time.monotonic()+15
        while time.monotonic()<until:
            old=stream.read(f['rest']['startEpoch']-120000,f)['processStarts']
            if activity_marker(old,f):break
            time.sleep(.25)
        else:raise Rejected('event-stream-launch-marker-missing')
        mutations.append('screen');device.adb.act('input','keyevent','KEYCODE_SLEEP')
        mutations.append('battery');device.adb.act('dumpsys','battery','unplug')
        venue.await_stable(device.adb,lambda s: not s[0]['screenOn'] and not s[0]['charging'] and
                           not s[1]['powered'] and s[1]['wakefulness'] in ('Asleep','Dozing') and s[2]['updatesStopped'])
        require(device.pids()==[f['startProcess']],'process-not-observed-before-normal-kill')
        clock_offset=device.clock_offset();require_clock_relation(f,owned['whenElapsed'],clock_offset)
        kill_raw=device.alarm();kill_epoch,_=clock(kill_raw);same_alarm(kill_raw,f,original=owned)
        deadline=time.monotonic()+30
        while time.monotonic()<deadline:
            device.cmd('am','kill',PKG);time.sleep(.4)
            if not device.pid():break
            time.sleep(.6)
        else:raise Rejected('normal-process-kill-not-observed')
        report['normalKillAbsent']=True
        current=device.alarm();_,now_elapsed=clock(current);same_alarm(current,f,original=owned)
        report['forceFuturityMs']=owned['whenElapsed']-now_elapsed
        require(policy.plan(device.cmd('dumpsys','deviceidle'),current,budget)['policy']==planned_policy and
                report['forceFuturityMs']>planned_policy['horizonMs']+SETUP_MARGIN_MS and not device.pid(),
                'force-admission-failed')
        report['remainingBeforeForceMs']=require_job_remaining(job_window,report['forceFuturityMs']+post_reserve)
        mutations.append('idle')
        report['venueProof'].update(forceAttempted=True,forceResult='not-acknowledged')
        require(device.adb.act('cmd','deviceidle','force-idle','deep')=='Now forced in to deep idle mode','force-idle-not-acknowledged')
        report['venueProof']['forceResult']='acknowledged'
        stable_samples=[]
        first,last=venue.await_stable(device.adb,lambda s: venue.observed_idle(s[0],s[1],s[3]) and s[2]['updatesStopped'],samples=stable_samples)
        report['idleStableMs']=round((last-first)*1000)
        report['venueProof'].update(stableIdleMs=report['idleStableMs'],
                                    idleSamples=[{'relativeMs':round((at-first)*1000),'snapshot':venue.fixed_snapshot(x)} for at,x in stable_samples])
        origin=time.monotonic();due=f['dueEpoch'];due_elapsed=owned['whenElapsed']
        deadline=origin+report['forceFuturityMs']/1000+20
        last_idle=None;prewake=None;delivered=None;receiver_pid=None
        while time.monotonic()<deadline:
            host_before=round((time.monotonic()-origin)*1000)
            raw=device.alarm();rtc,elapsed=clock(raw)
            require_job_remaining(job_window,max(0,due_elapsed-elapsed)+post_reserve)
            host_after=round((time.monotonic()-origin)*1000)
            require(abs((rtc-due)-(elapsed-due_elapsed))<=350 and device.boot()==f['rest']['boot'],'clock-or-boot-changed')
            reading=idle_reading(device)
            # Android leaves deep idle once, before the alarm. When that falls
            # between the three commands, read them again: one time in the whole
            # run, and only if the discarded instant was an unchanged sleep too.
            if left_idle_between_reads(*reading[1:]) and last_idle is not None and prewake is None and not report['idleRereads']:
                require_asleep(*reading[1:3])
                require(policy.plan(reading[0],raw,budget)['policy']==planned_policy,'policy-or-idle-readback-changed')
                report['idleRereads']=1;reading=idle_reading(device)
                require(reading[1]['deepState']!='IDLE','policy-or-idle-readback-changed')
            raw_idle,i,p,deep=reading
            require(deep==i['deepState'] and policy.plan(raw_idle,raw,budget)['policy']==planned_policy,'policy-or-idle-readback-changed')
            require_asleep(i,p)
            device.offline()
            pids=device.pids();require(len(pids)<=1 and (not pids or rtc>=due-NEAR_DUE_MS),'early-or-multiple-process')
            if rtc<due:same_alarm(raw,f,original=owned)
            target=None
            require((i['deepState']=='IDLE')==p['idle'],'idle-power-disagreement')
            require(prewake is None or i['deepState']!='IDLE','idle-reentry-after-prewake')
            if i['deepState']=='IDLE' and p['idle']:
                target=idle_target(raw)-due_elapsed
                require(elapsed-due_elapsed<target<=0,'invalid-idle-target')
            sample={'rtcFromDueMs':rtc-due,'elapsedFromDueMs':elapsed-due_elapsed,'hostBeforeMs':host_before,
                    'hostAfterMs':host_after,'bootUnchanged':True,'policyUnchanged':True,
                    'alarmIdentitySame':True if rtc<due else None,'deepState':i['deepState'],'cmdDeep':deep,
                    'powerIdle':p['idle'],'screenOff':not i['screenOn'],'unpowered':not i['charging'] and not p['powered'],
                    'processAbsent':not pids,'idleTargetFromDueMs':target}
            report['timeline'].append(sample)
            require(len(report['timeline'])<=1000,'observation-limit')
            if target is not None:last_idle=sample
            ev=stream.read(kill_epoch,f)
            require(not any(x[0]<due-NEAR_DUE_MS for x in ev['processStarts']),'early-process-event')
            if prewake is None and last_idle is not None and i['deepState'] in ('ACTIVE','INACTIVE') and not p['idle'] and rtc<due:
                expected=last_idle['idleTargetFromDueMs']
                candidates=[x for x in ev['alarmActive'] if due+last_idle['rtcFromDueMs']<=x<due and abs(x-due-expected)<=LATE_MS+350]
                if len(candidates)==1:
                    candidate=candidates[0];lead=due-candidate
                    if max(1,planned_policy['minimumFuzzMs']-LATE_MS)<=lead<=max(planned_policy['horizonMs'],planned_policy['maximumFuzzMs'])+LATE_MS:
                        prewake=candidate
                        report.update(prewakeReason='alarm',prewakeEventCount=1,prewakeFromDueMs=candidate-due,
                                      prewakeTargetFromDueMs=expected)
            note=device.note()
            if note is not None:
                require(0<=note-due<=LATE_MS and len(pids)==1 and device.note(41) is None,'invalid-alert-or-cold-process')
                delivered=note;receiver_pid=pids[0];break
            near=max(0,due-rtc if prewake is not None or last_idle is None else min(due-rtc,last_idle['idleTargetFromDueMs']-(elapsed-due_elapsed)))
            time.sleep(1 if near<=15000 else min(10,near/1000-5))
        require(delivered is not None and prewake is not None,'missing-delivery-or-prewake')
        time.sleep(5)
        require(device.note()==delivered and device.pids()==[receiver_pid],'duplicate-or-changed-notification')
        ev=stream.read(kill_epoch,f)
        measure=report['wakeMeasure']=measured_wake(device,f,owned['whenElapsed'],clock_offset,ev)
        if measure is not None:replay_wake_measure(measure)
        report['events']=prove_event_with_diagnostic(report,ev,f,receiver_pid,delivered,measure)
        require(prewake in ev['alarmActive'] and len(ev['alarmActive'])<=1000,'prewake-event-lost-or-overflow')
        report['alarmActiveFromDueMs']=[x-due for x in ev['alarmActive']]
        report['eventStreamCoveredKill']=True
        delivery={'receiverPid':receiver_pid,'notificationEpoch':delivered,'killEpoch':kill_epoch,
                  'wakeEpoch':ev['wake'][0],'processEpoch':ev['processStarts'][0][0],
                  'enqueueEpoch':ev['enqueue'][0][0],'wakeMeasure':measure}
    except Rejected as e:report['failure']=str(e)
    finally:
        if mutations:
            errors=False
            for key,cmd in [('idle',('cmd','deviceidle','unforce')),('battery',('dumpsys','battery','reset')),
                            ('screen',('input','keyevent','KEYCODE_WAKEUP'))]:
                if key in mutations:
                    try:device.adb.act(*cmd)
                    except Rejected:errors=True
            try:
                restored_samples=[]
                venue.await_stable(device.adb,lambda s: s==before,samples=restored_samples)
                report['restorationVerified']=not errors
                report['venueProof'].update(restored=venue.fixed_snapshot(restored_samples[-1][1]),restorationVerified=not errors)
            except Rejected:pass
            if not report['restorationVerified']:report['failure']='restoration-unverified'
        if stream is not None:
            try:
                if delivery is not None and report['failure'] is None:
                    ev=stream.read(delivery['killEpoch'],f)
                    require(prove_event_with_diagnostic(report,ev,f,delivery['receiverPid'],delivery['notificationEpoch'],delivery['wakeMeasure'])==report['events'] and
                            device.pids()==[delivery['receiverPid']] and device.note()==delivery['notificationEpoch'] and
                            device.note(41) is None and [x-f['dueEpoch'] for x in ev['alarmActive'] if x<=f['dueEpoch']]==
                            [x for x in report['alarmActiveFromDueMs'] if x<=0],'receiver-not-preserved-after-restoration')
            except Rejected as e:report['failure']=str(e)
            finally:stream.close()
    if report['failure'] is None:
        try:
            report['remainingAfterHostMs']=require_job_remaining(job_window,1)
            replay(report)
        except Rejected as e:report['failure']=str(e)
    return report,delivery


def probe_progress_note(device,f):
    """Exact actual untagged user0 note41 key and no other app notification."""
    raw=device.cmd('cmd','notification','list')
    ids=owned_notification_ids(raw)
    require(ids=={41},'probe-progress-note-missing-or-foreign')
    rows=policy.text(raw).splitlines()
    own=[row for row in rows if row.split('|',2)[1]==PKG]
    require(own==[f'0|{PKG}|41|null|{f["appUid"]}'],'probe-progress-note-key-invalid')


def probe_marker(records,f):
    ev=events_from_rows(records,f['rest']['startEpoch']-120000,f)
    if not activity_marker(ev['processStarts'],f):return None
    marker=next(row for row in ev['processStarts'] if row[1]==f['startProcess'])
    # Earlier ordinary fixture instrumentation starts may be in the buffer.
    # After the exact normal launch marker, no second owned process, owned
    # wake or completion notification is admissible in a start-only probe.
    require([row for row in ev['processStarts'] if row[0]>=marker[0]]==[marker] and
            not ev['wake'] and not ev['enqueue'],'probe-early-owned-event')
    return marker


def ordered_prefix(earlier,later):
    return bool(earlier) and len(earlier)<=len(later) and earlier==later[:len(earlier)]


def empty_start_probe(f,planned_policy,job_window):
    return {'schemaVersion':1,'kind':'local-doze-start-marker-probe',
            'effectivePolicy':planned_policy,'plannedDurationMs':f['rest']['duration']*1000,
            'initialJobBudgetSeconds':job_window['initialBudgetSeconds'],
            'postDueReserveMs':policy.POST_DUE_RESERVE_SECONDS*1000,
            'initialFuturityMs':None,'finalFuturityMs':None,'remainingJobMs':None,
            'registrationIdentityPreserved':False,'finalRegistrationPreserved':False,
            'startingPidPreserved':False,'bootUnchanged':False,'progressNoteOnly':False,
            'offlineBrackets':False,'cleanDeviceUnchanged':False,
            'markerActivityCount':0,'markerAgeMs':None,'markerHosting':None,
            'markerStreamRecords':0,'dumpRecords':0,'finalStreamRecords':0,
            'markerStreamInDump':False,'dumpInFinalStream':False,
            'noLaterOwnedProcess':False,'noOwnedWake':False,'noOwnedAlert':False,
            'screenMutationAttempted':False,'batteryMutationAttempted':False,
            'normalKillAttempted':False,'forceAttempted':False,'alarmDeliveryProven':False,
            'appPersistedProofRequired':True,'failure':None}


def replay_start_probe(report):
    keys={'schemaVersion','kind','effectivePolicy','plannedDurationMs','initialJobBudgetSeconds','postDueReserveMs',
          'initialFuturityMs','finalFuturityMs','remainingJobMs','registrationIdentityPreserved','finalRegistrationPreserved',
          'startingPidPreserved','bootUnchanged','progressNoteOnly','offlineBrackets','cleanDeviceUnchanged',
          'markerActivityCount','markerAgeMs','markerHosting','markerStreamRecords','dumpRecords','finalStreamRecords',
          'markerStreamInDump','dumpInFinalStream','noLaterOwnedProcess','noOwnedWake','noOwnedAlert',
          'screenMutationAttempted','batteryMutationAttempted','normalKillAttempted','forceAttempted',
          'alarmDeliveryProven','appPersistedProofRequired','failure'}
    require(type(report) is dict and set(report)==keys and type(report['schemaVersion']) is int and
            report['schemaVersion']==1 and report['kind']=='local-doze-start-marker-probe' and report['failure'] is None,
            'probe-receipt-schema')
    positive=('registrationIdentityPreserved','finalRegistrationPreserved','startingPidPreserved','bootUnchanged',
              'progressNoteOnly','offlineBrackets','cleanDeviceUnchanged','markerStreamInDump','dumpInFinalStream',
              'noLaterOwnedProcess','noOwnedWake','noOwnedAlert','appPersistedProofRequired')
    negative=('screenMutationAttempted','batteryMutationAttempted','normalKillAttempted','forceAttempted','alarmDeliveryProven')
    require(all(report[k] is True for k in positive) and all(report[k] is False for k in negative),'probe-receipt-scope')
    p=report['effectivePolicy']
    require(type(p) is dict and set(p)=={'horizonMs','minimumFuzzMs','maximumFuzzMs'} and
            all(type(v) is int and 0<=v<=policy.MAX_POLICY_MS for v in p.values()) and
            p['minimumFuzzMs']<=p['maximumFuzzMs'],'probe-policy-schema')
    # Use the same exact admission arithmetic as the existing alarm planner.
    duration=policy.planned_rest_seconds(p,report['initialJobBudgetSeconds'])*1000
    require(all(type(report[k]) is int for k in ('plannedDurationMs','initialJobBudgetSeconds','postDueReserveMs',
            'initialFuturityMs','finalFuturityMs','remainingJobMs','markerActivityCount','markerAgeMs',
            'markerStreamRecords','dumpRecords','finalStreamRecords')) and
            report['plannedDurationMs']==duration and report['postDueReserveMs']==policy.POST_DUE_RESERVE_SECONDS*1000 and
            900<=report['initialJobBudgetSeconds']<=policy.MAX_JOB_SECONDS-policy.TERMINAL_RESERVE_SECONDS and
            duration+policy.SETUP_RESERVE_MS<=report['initialJobBudgetSeconds']*1000 and
            p['horizonMs']+SETUP_MARGIN_MS<report['finalFuturityMs']<=report['initialFuturityMs']<=duration+100 and
            report['remainingJobMs']>=report['finalFuturityMs']+report['postDueReserveMs'] and
            report['remainingJobMs']<=report['initialJobBudgetSeconds']*1000,'probe-futurity-replay')
    require(report['markerActivityCount']==1 and 0<=report['markerAgeMs']<=120000 and
            report['markerHosting'] in ACTIVITY_HOSTS and
            0<report['markerStreamRecords']<=report['dumpRecords']<=report['finalStreamRecords']<=policy.MAX_BYTES,
            'probe-marker-replay')
    return True


def run_start_probe(device,f,planned_policy,job_window,stream_path,registration):
    """Actual start/registration/live event marker probe, no device mutation."""
    report=empty_start_probe(f,planned_policy,job_window);admission={};stream=None
    try:
        before,owned=initial_start_admission(device,f,planned_policy,job_window,registration,admission)
        report.update(registrationIdentityPreserved=True,initialFuturityMs=admission['initialFuturityMs'])
        probe_progress_note(device,f)
        stream=EventStream(device,stream_path)
        until=time.monotonic()+15
        while time.monotonic()<until:
            s0=stream.complete_rows()
            marker=probe_marker(s0,f)
            if marker is not None:break
            time.sleep(min(.25,max(0,until-time.monotonic())))
        else:raise Rejected('event-stream-launch-marker-missing')
        remaining=until-time.monotonic()
        require(remaining>0,'probe-marker-budget-expired')
        dump=device.raw_event_rows(timeout=remaining)
        require(time.monotonic()<until and ordered_prefix(s0,dump) and probe_marker(dump,f)==marker,
                'probe-marker-dump-prefix-lost')
        while time.monotonic()<until:
            s1=stream.complete_rows()
            n=min(len(s1),len(dump))
            require(ordered_prefix(s0,s1) and s1[:n]==dump[:n],'probe-stream-prefix-lost')
            if ordered_prefix(dump,s1) and probe_marker(s1,f)==marker:break
            time.sleep(min(.25,max(0,until-time.monotonic())))
        else:raise Rejected('probe-stream-dump-catchup-expired')
        require(time.monotonic()<=until,'probe-marker-budget-expired')
        # Reprove the still-running exact alarm and process, original clean
        # active venue and offline bracket after the actual marker. No sleep,
        # unplug, kill, force, clock changes, reschedule or delivery attempt.
        current=device.alarm();_,elapsed=clock(current);same_alarm(current,f,original=owned)
        report['finalFuturityMs']=owned['whenElapsed']-elapsed
        require(report['finalFuturityMs']>planned_policy['horizonMs']+SETUP_MARGIN_MS and
                device.boot()==f['rest']['boot'] and device.pids()==[f['startProcess']] and
                device.adb.snapshot()==before and
                policy.plan(device.cmd('dumpsys','deviceidle'),current,job_window['initialBudgetSeconds'])['policy']==planned_policy,
                'probe-final-registration-or-device-lost')
        device.offline();probe_progress_note(device,f)
        final=stream.complete_rows()
        require(ordered_prefix(s1,final) and probe_marker(final,f)==marker,'probe-final-stream-marker-lost')
        report.update(finalRegistrationPreserved=True,startingPidPreserved=True,bootUnchanged=True,
                      progressNoteOnly=True,offlineBrackets=True,cleanDeviceUnchanged=True,
                      markerActivityCount=1,markerAgeMs=f['rest']['startEpoch']-marker[0],markerHosting=marker[2],
                      markerStreamRecords=len(s0),dumpRecords=len(dump),finalStreamRecords=len(final),
                      markerStreamInDump=True,dumpInFinalStream=True,noLaterOwnedProcess=True,noOwnedWake=True,noOwnedAlert=True,
                      remainingJobMs=require_job_remaining(job_window,report['finalFuturityMs']+report['postDueReserveMs']))
        replay_start_probe(report)
    except Rejected as e:report['failure']=str(e)
    finally:
        if stream is not None:stream.close()
    return report


def post_start_probe_cleanup(device,f,app_proof):
    require(type(app_proof) is dict and set(app_proof)=={'schemaVersion','ownedDraftCleaned','settingsRestored',
            'notificationsRemoved','originalPreserved','startingProcess'} and type(app_proof['schemaVersion']) is int and
            app_proof['schemaVersion']==1 and type(app_proof['startingProcess']) is int and app_proof['startingProcess']==f['startProcess'] and
            all(app_proof[k] is True for k in ('ownedDraftCleaned','settingsRestored','notificationsRemoved','originalPreserved')) and
            device.pids()==[f['startProcess']] and device.boot()==f['rest']['boot'] and
            not device.own_notification_ids(),'probe-cleanup-proof-invalid')
    device.offline()
    require(not re.search(r'^ +tag='+re.escape(TAG_PREFIX+f['rest']['generation'])+r'$',device.alarm(),re.M),
            'owned-generation-alarm-remains')
    return {'schemaVersion':1,'kind':'local-doze-start-probe-cleanup','ownedDraftCleaned':True,'settingsRestored':True,
            'ownedAlarmAbsent':True,'notificationsRemoved':True,'startingPidPreserved':True,'originalPreserved':True,
            'alarmDeliveryProven':False}


def post_check(device,f,delivery,app_proof,cleanup):
    # The short gate hands no measure over and keeps its own label criterion.
    measure=delivery.get('wakeMeasure') if type(delivery) is dict else None
    numbers={k:v for k,v in delivery.items() if k!='wakeMeasure'} if type(delivery) is dict else {}
    require(set(numbers)=={'receiverPid','notificationEpoch','killEpoch','wakeEpoch','processEpoch','enqueueEpoch'}
            and all(type(v) is int and v>0 for v in numbers.values()) and
            ('wakeMeasure' not in delivery or replay_wake_measure(measure)),'private-host-proof-invalid')
    pid=delivery['receiverPid'];due=f['dueEpoch']
    require(device.pids()==[pid] and pid!=f['startProcess'] and device.boot()==f['rest']['boot'],'receiver-pid-not-preserved')
    device.offline()
    if cleanup:
        require(set(app_proof)=={'schemaVersion','ownedDraftCleaned','settingsRestored','notificationsRemoved','receiverProcess'} and
                app_proof['schemaVersion']==1 and app_proof['receiverProcess']==pid and
                all(app_proof[k] is True for k in ('ownedDraftCleaned','settingsRestored','notificationsRemoved')) and
                not (device.own_notification_ids() & {41,42}),'owned-cleanup-proof-invalid')
        # Exact tag cannot remain in any actual alarm detail. Never dump raw.
        raw=device.alarm()
        require(not re.search(r'^ +tag='+re.escape(TAG_PREFIX+f['rest']['generation'])+r'$',raw,re.M),
                'owned-generation-alarm-remains')
        return {'schemaVersion':1,'kind':'local-doze-cleanup','ownedDraftCleaned':True,'settingsRestored':True,
                'ownedAlarmAbsent':True,'notificationsRemoved':True,'receiverPidPreserved':True}
    require(set(app_proof)=={'schemaVersion','sameGenerationDelivered','receiverProcess','notificationEpoch','measurementSeconds','actualAndroidNetworkAbsent'} and
            app_proof['schemaVersion']==1 and app_proof['sameGenerationDelivered'] is True and
            app_proof['actualAndroidNetworkAbsent'] is True and app_proof['receiverProcess']==pid and
            type(app_proof['notificationEpoch']) is int and 0<=app_proof['notificationEpoch']-due<=LATE_MS and
            type(app_proof['measurementSeconds']) is int and f['rest']['duration']-1<=app_proof['measurementSeconds']<=f['rest']['duration']+5 and
            device.note()==delivery['notificationEpoch'] and device.note(41) is None,'persisted-inspection-proof-invalid')
    ev=device.events(delivery['wakeEpoch'],f)
    proof=event_proof(ev,f,pid,delivery['notificationEpoch'],measure)
    require(ev['wake'][0]==delivery['wakeEpoch'] and ev['processStarts'][0][0]==delivery['processEpoch'] and
            ev['enqueue'][0][0]==delivery['enqueueEpoch'],'post-inspection-events-changed')
    return {'schemaVersion':1,'kind':'local-doze-inspection','sameGenerationDelivered':True,'receiverPidPreserved':True,
            'oneUnchangedNotification':True,'actualAndroidNetworkAbsent':True,
            'measurementSeconds':app_proof['measurementSeconds'],'appNotificationFromDueMs':app_proof['notificationEpoch']-due,
            'events':proof}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial',required=True)
    parser.add_argument('--private-fixture',required=True)
    parser.add_argument('--private-plan',required=True)
    parser.add_argument('--private-job-window',required=True)
    parser.add_argument('--private-delivery',required=True)
    parser.add_argument('--private-registration')
    modes=parser.add_mutually_exclusive_group()
    modes.add_argument('--post-inspection',action='store_true')
    modes.add_argument('--post-cleanup',action='store_true')
    modes.add_argument('--start-probe',action='store_true')
    modes.add_argument('--post-start-probe-cleanup',action='store_true')
    parser.add_argument('--private-app-proof')
    args=parser.parse_args()
    is_probe=args.start_probe or args.post_start_probe_cleanup
    def interrupted(*_):raise Rejected('interrupted')
    signal.signal(signal.SIGTERM,interrupted);signal.signal(signal.SIGINT,interrupted)
    try:
        require(os.environ.get('GYM_LOCAL_DOZE_ALARM')=='disposable-api36-demo-only' and
                os.environ.get('GCLOUD_PROJECT')=='demo-gym-sync' and
                os.environ.get('FIREBASE_AUTH_EMULATOR_HOST')=='127.0.0.1:9099' and
                os.environ.get('FIRESTORE_EMULATOR_HOST')=='127.0.0.1:8189','explicit-local-opt-in-required')
        require(not os.environ.get('GYM_LOCAL_COLD_ALARM',''),'cold-mode-not-long-alarm')
        marker=os.environ.get('GYM_LOCAL_DOZE_START_PROBE','')
        require((os.environ.get('GYM_LOCAL_TIMER_SCENARIO')=='long-doze-start-probe')==is_probe and
                marker==('disposable-api36-start-only' if is_probe else ''),
                'explicit-start-probe-mode-required')
        job_window=policy.read_job_window(args.private_job_window)
        require_job_remaining(job_window,1)
        plan=json.loads(policy.read_file(args.private_plan),object_pairs_hook=unique)
        policy.replay_alarm_plan(plan)
        require(plan['jobBudgetSeconds']==job_window['initialBudgetSeconds'],'alarm-plan-window-budget-mismatch')
        d=Device(args.serial,plan['jobBudgetSeconds'])
        policy.replay_alarm_plan(d.adb.plan)
        require(plan['policy']==d.adb.plan['policy'] and plan['proposedRestSeconds']==d.adb.plan['proposedRestSeconds'] and
                plan['jobBudgetSeconds']==d.adb.plan['jobBudgetSeconds'],'policy-changed-before-run')
        f=fixture(policy.read_file(args.private_fixture),plan['proposedRestSeconds'])
        if args.start_probe:
            require(args.private_app_proof is None and args.private_registration is not None and
                    not Path(args.private_delivery).exists(),'private-probe-registration-invalid')
            report=run_start_probe(d,f,plan['policy'],job_window,args.private_delivery+'.probe.events.raw',
                                   policy.read_file(args.private_registration))
        elif args.post_start_probe_cleanup:
            require(args.private_app_proof is not None and args.private_registration is None and
                    not Path(args.private_delivery).exists(),'private-probe-cleanup-invalid')
            require_job_remaining(job_window,1)
            report=post_start_probe_cleanup(d,f,json.loads(policy.read_file(args.private_app_proof),object_pairs_hook=unique))
            require_job_remaining(job_window,1)
        elif args.post_inspection or args.post_cleanup:
            require(args.private_app_proof is not None and args.private_registration is None,'private-proof-missing')
            require_job_remaining(job_window,1)
            report=post_check(d,f,json.loads(policy.read_file(args.private_delivery),object_pairs_hook=unique),
                              json.loads(policy.read_file(args.private_app_proof),object_pairs_hook=unique),args.post_cleanup)
            require_job_remaining(job_window,1)
        else:
            require(args.private_app_proof is None and args.private_registration is not None and not Path(args.private_delivery).exists(),'private-delivery-or-registration-invalid')
            report,delivery=run(d,f,plan['policy'],job_window,args.private_delivery+'.events.raw',policy.read_file(args.private_registration))
            if report['failure'] is None:
                require(delivery is not None,'private-delivery-missing')
                with open(args.private_delivery,'x') as out:json.dump(delivery,out)
    except Rejected as e:
        report={'schemaVersion':1 if is_probe else 4,
                'kind':'local-doze-start-marker-probe' if args.start_probe else 'local-doze-start-probe-cleanup' if args.post_start_probe_cleanup else 'local-doze-alarm-host-only',
                'failure':str(e),'appPersistedProofRequired':True}
        if is_probe:report['alarmDeliveryProven']=False
    except (ValueError,KeyError,TypeError,OSError):
        report={'schemaVersion':1 if is_probe else 4,
                'kind':'local-doze-start-marker-probe' if args.start_probe else 'local-doze-start-probe-cleanup' if args.post_start_probe_cleanup else 'local-doze-alarm-host-only',
                'failure':'preflight-or-input-rejected','appPersistedProofRequired':True}
        if is_probe:report['alarmDeliveryProven']=False
    print(json.dumps(report,indent=2,sort_keys=True))
    if report.get('failure'):
        print(failure_line(report),file=sys.stderr)
        raise SystemExit(1)


if __name__=='__main__':main()
