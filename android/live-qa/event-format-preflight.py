#!/usr/bin/env python3
"""Read-only API36 event record format observation after an accepted venue run.
No APK, account, fixture, log clear, event injection, alarm, kill or new device
mutation. Raw selected event rows exist only in bounded private process memory.
This diagnoses header/record compatibility, NOT owned event/delivery semantics.
"""
import argparse
import importlib.util
import json
import os
import re
import selectors
import subprocess
import time
from pathlib import Path

def load(name, filename):
    spec=importlib.util.spec_from_file_location(name,Path(__file__).with_name(filename))
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    return module

alarm=load('alarm','run-doze-alarm.py')
venue,policy=alarm.venue,alarm.policy
CAP=policy.MAX_BYTES
# Frozen pre-#261 header comparator: the long observer now uses canonical
# API36 columns; this actual format diagnostic must still test the old regex.
LEGACY_EVENT=re.compile(r'^([0-9]+)\.([0-9]{3})\s+[0-9]+\s+[0-9]+\s+[A-Z]\s+([a-z_]+)\s*:\s*(.*)$')
MODES=('default-dump','default-stream','explicit-dump','explicit-stream')
TAGS=tuple(x.split(':',1)[0] for x in alarm.EVENT_TAGS)
# Pinned AOSP16 r1 logcat.cpp sha256
# 9b2ae4d65e2fe6e690ceb1574f128ca0ea4b9c74e4d72f5f35d2d90c2239316c
# lines322-335 PrintDividers: first and only selected events buffer.
# No generic dashed skip. Epoch-only can inherit ANDROID_PRINTF_LOG
# (lines937-952); explicit threadtime selects the base independently.
HEADER='--------- beginning of events'
# AOSP16 liblog/logprint.cpp %19lld, .%03ld, FORMAT_THREADTIME
# "%s %s%5d %5d %c %-8.*s: ". No uid/usec/other buffer modifier.
ROW=re.compile(r'^([ ]*[0-9]+)\.([0-9]{3}) ([ ]*[0-9]+) ([ ]*[0-9]+) ([A-Z]) ([a-z_]+): (.*)$')
CAPTURE_FAILURES={'capture-start-failed','capture-timeout','capture-overflow','capture-stderr',
                  'capture-read-failed','dump-nonzero','stream-ended','collector-stop-failed'}
STRUCTURE_FAILURES={'incomplete-dump','non-utf8-row','empty-capture','unexpected-header','legacy-unpadded',
                    'unknown-complete-line','noncanonical-columns','unsupported-priority-or-tag',
                    'unsupported-array-body','timestamp-regression'}

class CaptureRejected(Exception):
    pass

def command(serial, mode):
    if mode not in MODES:raise CaptureRejected('capture-start-failed')
    cmd=['adb','-s',serial,'shell','logcat','-b','events']
    cmd+=['-v','threadtime','-v','epoch'] if mode.startswith('explicit-') else ['-v','epoch']
    if mode.endswith('-dump'):cmd+=['-d']
    return cmd+['-s',*alarm.EVENT_TAGS]

def capture(argv, stream, *, cap=CAP, dump_seconds=6., stream_seconds=3.):
    """Bounded pipe capture. Stop only our host collector, never the app/device."""
    proc=None;sel=None
    data=bytearray()
    def pull(key):
        try:chunk=os.read(key.fd,min(65536,cap-len(data)+1) if key.data=='out' else 4096)
        except BlockingIOError:return
        except OSError:raise CaptureRejected('capture-read-failed') from None
        if not chunk:
            sel.unregister(key.fileobj)
            return
        if key.data=='err':raise CaptureRejected('capture-stderr')
        data.extend(chunk)
        if len(data)>cap:raise CaptureRejected('capture-overflow')
    def drain(deadline):
        while sel.get_map():
            remaining=deadline-time.monotonic()
            if remaining<=0:raise CaptureRejected('collector-stop-failed')
            for key,_ in sel.select(remaining):pull(key)
    def stop():
        try:
            if proc.poll() is None:
                proc.terminate()
                try:proc.wait(timeout=2)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    try:proc.wait(timeout=2)
                    except subprocess.TimeoutExpired:raise CaptureRejected('collector-stop-failed') from None
        except OSError:raise CaptureRejected('collector-stop-failed') from None
    try:
        try:proc=subprocess.Popen(argv,stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
        except OSError:raise CaptureRejected('capture-start-failed') from None
        sel=selectors.DefaultSelector()
        for pipe,kind in ((proc.stdout,'out'),(proc.stderr,'err')):
            os.set_blocking(pipe.fileno(),False)
            sel.register(pipe,selectors.EVENT_READ,kind)
        deadline=time.monotonic()+(stream_seconds if stream else dump_seconds)
        while sel.get_map():
            remaining=deadline-time.monotonic()
            if stream and proc.poll() is not None:raise CaptureRejected('stream-ended')
            if remaining<=0:
                if not stream:raise CaptureRejected('capture-timeout')
                break
            for key,_ in sel.select(min(remaining,.1)):pull(key)
        if stream:
            if proc.poll() is not None or not sel.get_map():raise CaptureRejected('stream-ended')
            stop()
            # Capture queued bytes as well, including a possible incomplete
            # trailing record caused by stopping the owned reader. Do not
            # silently discard a complete row or stderr from this capture.
            drain(time.monotonic()+2.)
        else:
            try:code=proc.wait(timeout=max(.01,deadline-time.monotonic()))
            except subprocess.TimeoutExpired:raise CaptureRejected('capture-timeout') from None
            if code!=0:raise CaptureRejected('dump-nonzero')
        return bytes(data)
    except CaptureRejected:
        raise
    except (OSError,ValueError,subprocess.SubprocessError):
        raise CaptureRejected('capture-read-failed') from None
    finally:
        if proc is not None:
            try:stop()
            finally:
                if sel is not None:sel.close()
                for pipe in (proc.stdout,proc.stderr):
                    if pipe is not None:pipe.close()

def empty_mode(mode):
    return {'mode':mode,'captureStatus':'not-attempted','structureStatus':'not-parsed',
            'completeLines':0,'headerCount':0,'canonicalRecords':0,'legacyAcceptedRecords':0,
            'unsupportedCompleteRows':0,'trailingPartialBytes':0,
            'tagCounts':{tag:0 for tag in TAGS},'firstFailure':None}

def inspect(raw, mode):
    """Return sanitized structural receipt and private ordered records, or no
    usable records if any complete line/format/order is unknown."""
    row=empty_mode(mode);row['captureStatus']='captured'
    stream=mode.endswith('-stream')
    records=[]
    def reject(reason):
        if row['firstFailure'] is None:row['firstFailure']=reason
        row['unsupportedCompleteRows']+=1
    if not raw:
        row['structureStatus']='unsupported';row['firstFailure']='empty-capture'
        return row,None
    if not raw.endswith(b'\n'):
        if not stream:
            row['structureStatus']='unsupported';row['firstFailure']='incomplete-dump'
            return row,None
        complete,sep,partial=raw.rpartition(b'\n')
        row['trailingPartialBytes']=len(partial)
        raw=complete+sep
    if not raw:
        row['structureStatus']='unsupported';row['firstFailure']='empty-capture'
        return row,None
    # Split bytes first; a partial UTF8 suffix is not interpreted as evidence.
    lines=raw[:-1].split(b'\n')
    row['completeLines']=len(lines)
    prev=None
    for ix,line_bytes in enumerate(lines):
        try:line=line_bytes.decode('utf-8')
        except UnicodeError:
            reject('non-utf8-row');continue
        if line==HEADER:
            row['headerCount']+=1
            if ix!=0 or row['headerCount']!=1:reject('unexpected-header')
            continue
        if line.startswith('---------'):
            reject('unexpected-header');continue
        legacy=LEGACY_EVENT.fullmatch(line)
        if legacy is not None:row['legacyAcceptedRecords']+=1
        m=ROW.fullmatch(line)
        if m is None:
            reject('unknown-complete-line');continue
        epoch_field,ms,pid_field,tid_field,priority,tag,body=m.groups()
        # Bounds before int conversion; format exact min-width decimal fields
        # (no sign, tabs, leading zeroes, arbitrary stripping, or extra pad).
        if len(epoch_field)>19 or len(pid_field)>10 or len(tid_field)>10:
            reject('noncanonical-columns');continue
        epoch,pid,tid=int(epoch_field),int(pid_field),int(tid_field)
        if (len(epoch_field)!=19 or epoch_field!=f'{epoch:19d}' or
                pid_field!=f'{pid:5d}' or tid_field!=f'{tid:5d}' or
                not 0<pid<=2147483647 or not 0<tid<=2147483647):
            reject('legacy-unpadded' if legacy is not None and not line.startswith(' ') else 'noncanonical-columns')
            continue
        if priority!='I' or tag not in TAGS:
            reject('unsupported-priority-or-tag');continue
        # Only selected binary event arrays. Their exact private text is
        # compared, not exported, and this is not fixture-owned body proof.
        if not(body.startswith('[') and body.endswith(']') and
               all(ord(c)>=32 and ord(c)!=127 for c in body)):
            reject('unsupported-array-body');continue
        stamp=epoch*1000+int(ms)
        if prev is not None and stamp<prev:
            reject('timestamp-regression')
        prev=stamp
        row['canonicalRecords']+=1
        row['tagCounts'][tag]+=1
        records.append((stamp,pid,tid,priority,tag,body))
    if not records and row['firstFailure'] is None:row['firstFailure']='empty-capture'
    if row['firstFailure'] is not None:
        row['structureStatus']='unsupported'
        return row,None
    row['structureStatus']='canonical'
    return row,records

def ordered_prefix(earlier,later):
    if earlier is None or later is None:return None
    return bool(earlier) and len(earlier)<=len(later) and earlier==later[:len(earlier)]

def empty_receipt():
    return {'schemaVersion':1,'kind':'local-api36-event-format-only','venueProofReplayed':False,
            'restoredDeviceReadback':False,'modes':[empty_mode(m) for m in MODES],
            'orderedPrefix':{f'{a}-in-{b}':None for a,b in zip(MODES,MODES[1:])},
            'canonicalFormatObserved':False,'legacyParserCompatible':None,
            'appOrFixtureAccessed':False,'ownedEventBodyProof':False,
            'alarmDeliveryProven':False,'rawRowsPublished':False,'failure':None}

def replay(receipt):
    policy.require(type(receipt) is dict and set(receipt)==set(empty_receipt()) and
                   type(receipt['schemaVersion']) is int and receipt['schemaVersion']==1 and receipt['kind']=='local-api36-event-format-only' and
                   receipt['failure'] is None and receipt['venueProofReplayed'] is True and
                   receipt['restoredDeviceReadback'] is True and
                   all(receipt[k] is False for k in ('appOrFixtureAccessed','ownedEventBodyProof','alarmDeliveryProven','rawRowsPublished')),
                   'event-format-receipt-schema')
    rows=receipt['modes']
    policy.require(type(rows) is list and len(rows)==len(MODES),'event-format-mode-schema')
    for mode,row in zip(MODES,rows):
        policy.require(type(row) is dict and set(row)==set(empty_mode(mode)) and row['mode']==mode and
                       row['captureStatus']=='captured' and row['structureStatus']=='canonical' and
                       row['firstFailure'] is None,'event-format-mode-schema')
        keys=('completeLines','headerCount','canonicalRecords','legacyAcceptedRecords','unsupportedCompleteRows','trailingPartialBytes')
        policy.require(all(type(row[k]) is int and 0<=row[k]<=CAP for k in keys) and
                       row['headerCount'] in (0,1) and row['canonicalRecords']>0 and
                       row['completeLines']==row['canonicalRecords']+row['headerCount'] and
                       row['unsupportedCompleteRows']==0 and row['legacyAcceptedRecords']<=row['canonicalRecords'] and
                       (mode.endswith('-stream') or row['trailingPartialBytes']==0),'event-format-counts')
        counts=row['tagCounts']
        policy.require(type(counts) is dict and set(counts)==set(TAGS) and
                       all(type(v) is int and v>=0 for v in counts.values()) and sum(counts.values())==row['canonicalRecords'],
                       'event-format-tag-counts')
    # A true ordered-prefix claim cannot lose a disclosed record or tag
    # occurrence. Exact private sequences are compared by observe(); replay
    # independently rejects contradictions in the public structural counts.
    for earlier,later in zip(rows,rows[1:]):
        policy.require(earlier['canonicalRecords']<=later['canonicalRecords'] and
                       all(earlier['tagCounts'][tag]<=later['tagCounts'][tag] for tag in TAGS),
                       'event-format-prefix-count-contradiction')
    comparisons=receipt['orderedPrefix']
    policy.require(type(comparisons) is dict and set(comparisons)==set(empty_receipt()['orderedPrefix']) and
                   all(v is True for v in comparisons.values()) and receipt['canonicalFormatObserved'] is True and
                   type(receipt['legacyParserCompatible']) is bool and
                   receipt['legacyParserCompatible']==all(r['legacyAcceptedRecords']==r['canonicalRecords'] for r in rows),
                   'event-format-comparison-schema')
    return True

def observe(serial, venue_receipt, *, runner=capture):
    report=empty_receipt()
    try:
        policy.require(os.environ.get('GYM_LOCAL_DOZE_VENUE')=='disposable-api36-only','venue-opt-in')
        venue.replay_venue_report(venue_receipt)
        report['venueProofReplayed']=True
        # Same one-emulator/API36 policy inspection and fixed restored state;
        # no new force, unplug, sleep or other mutation in this script.
        adb=venue.VenueAdb(serial)
        policy.replay_inspection(adb.inspection)
        policy.require(venue.fixed_snapshot(adb.snapshot())==venue_receipt['restored'],'venue-not-restored')
        report['restoredDeviceReadback']=True
    except (policy.Rejected,OSError,ValueError,KeyError,TypeError):
        report['failure']='venue-proof-not-accepted'
        return report
    private_records=[]
    for ix,mode in enumerate(MODES):
        try:
            raw=runner(command(serial,mode),mode.endswith('-stream'))
            row,rows=inspect(raw,mode)
            report['modes'][ix]=row
            private_records.append(rows)
            del raw
        except CaptureRejected as e:
            reason=str(e)
            report['modes'][ix]['captureStatus']=reason if reason in CAPTURE_FAILURES else 'capture-read-failed'
            private_records.append(None)
    for ix,(a,b) in enumerate(zip(MODES,MODES[1:])):
        report['orderedPrefix'][f'{a}-in-{b}']=ordered_prefix(private_records[ix],private_records[ix+1])
    if (all(r is not None for r in private_records) and all(v is True for v in report['orderedPrefix'].values())):
        report['canonicalFormatObserved']=True
        report['legacyParserCompatible']=all(r['legacyAcceptedRecords']==r['canonicalRecords'] for r in report['modes'])
        try:replay(report)
        except policy.Rejected:report['failure']='receipt-not-replayable';report['canonicalFormatObserved']=False
    else:
        report['failure']='format-or-comparison-failed'
    # Drop raw record sequences; only the closed structural result is returned.
    private_records.clear()
    return report

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial',required=True)
    p.add_argument('--venue-receipt',required=True)
    args=p.parse_args()
    try:
        with Path(args.venue_receipt).open('rb') as f:raw=f.read(CAP+1)
        if len(raw)>CAP:raise ValueError()
        report=observe(args.serial,json.loads(raw,object_pairs_hook=alarm.unique))
    except (OSError,ValueError,policy.Rejected,TypeError):
        report=empty_receipt();report['failure']='venue-proof-not-accepted'
    print(json.dumps(report,indent=2,sort_keys=True))
    if report['failure'] is not None or not report['canonicalFormatObserved']:raise SystemExit(1)

if __name__=='__main__':main()
