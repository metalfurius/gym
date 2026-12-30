#!/usr/bin/env python3
"""Source-shaped positive/negative controls. Never actual device evidence."""
import importlib.util
import sys
import unittest
from pathlib import Path

spec=importlib.util.spec_from_file_location('preflight',Path(__file__).with_name('event-format-preflight.py'))
preflight=importlib.util.module_from_spec(spec);spec.loader.exec_module(preflight)

def record(sec=1798000000,ms=123,pid=234,tid=567,tag='device_idle',body='[0,alarm]'):
    return f'{sec:19d}.{ms:03d} {pid:5d} {tid:5d} I {tag}: {body}'

def raw(*rows,header=True):
    return (('\n'.join(([preflight.HEADER] if header else [])+list(rows)))+'\n').encode()

class Tests(unittest.TestCase):
    def canonical(self,text,mode='default-dump'):
        result,records=preflight.inspect(text,mode)
        self.assertEqual(result['structureStatus'],'canonical')
        self.assertIsNotNone(records)
        return result,records

    def reject(self,text,reason,mode='default-dump'):
        result,records=preflight.inspect(text,mode)
        self.assertEqual(result['structureStatus'],'unsupported')
        self.assertEqual(result['firstFailure'],reason)
        self.assertIsNone(records)

    def test_exact_width_and_multiplicity(self):
        r=record();s=record(ms=124,pid=7654321,tid=99999,tag='am_proc_start',body='[0,1,2,private,activity,{private/.private}]')
        report,records=self.canonical(raw(r,r,s))
        self.assertEqual(report['canonicalRecords'],3)
        self.assertEqual(report['legacyAcceptedRecords'],0)
        self.assertEqual(report['tagCounts']['device_idle'],2)
        self.assertEqual(records[0],records[1])
        self.assertEqual(report['headerCount'],1)
        self.assertEqual(self.canonical(raw(r,header=False))[0]['headerCount'],0)
        self.assertNotIn('private',str(report))

    def test_no_arbitrary_normalisation(self):
        r=record()
        self.reject(raw(r.lstrip(' ')),'legacy-unpadded')
        for bad in (r[1:],' '+r,r.replace('  234',' 234'),r.replace('  234','   234'),
                    r.replace('1798000000','0798000000'),r.replace('.123','.1234')):
            result,records=preflight.inspect(raw(bad),'default-dump')
            self.assertEqual(result['structureStatus'],'unsupported')
            self.assertIsNone(records)
        self.reject(raw(r.replace('  234','\t234')),'unknown-complete-line')
        self.reject(raw(r.replace(' I ',' W ')),'unsupported-priority-or-tag')
        self.reject(raw(r.replace('device_idle','untrusted_event')),'unsupported-priority-or-tag')
        self.reject(raw(r.replace('[0,alarm]','private')),'unsupported-array-body')
        self.reject(raw(r.replace('[0,alarm]','[0,\tprivate]')),'unsupported-array-body')
        self.reject(raw(record(ms=125),r),'timestamp-regression')
        self.reject(raw(r,'--------- ending of events'),'unexpected-header')
        self.reject(raw(r,preflight.HEADER),'unexpected-header')
        self.reject(raw(r,''),'unknown-complete-line')
        self.reject(raw(r+'\x00'),'unsupported-array-body')
        self.reject(raw(r)+b'\xff\n','non-utf8-row')
        self.reject(b'','empty-capture')
        self.reject(raw(),'empty-capture')

    def test_stream_only_partial(self):
        r=record()
        data=raw(r)+b'   partial'
        self.reject(data,'incomplete-dump')
        row,records=self.canonical(data,'default-stream')
        self.assertEqual(row['trailingPartialBytes'],len(b'   partial'))
        self.assertEqual(len(records),1)
        self.reject(b'partial','empty-capture','explicit-stream')
        self.reject(raw(r)+b'unknown complete\n','unknown-complete-line','explicit-stream')

    def test_exact_ordered_prefix(self):
        _,a=self.canonical(raw(record(),record()))
        _,b=self.canonical(raw(record(),record(),record(ms=125)))
        self.assertTrue(preflight.ordered_prefix(a,b))
        self.assertFalse(preflight.ordered_prefix(b,a))
        self.assertFalse(preflight.ordered_prefix(a,b[1:]))
        self.assertFalse(preflight.ordered_prefix(a,[a[0],b[-1],a[1]]))
        self.assertIsNone(preflight.ordered_prefix(a,None))
        self.assertFalse(preflight.ordered_prefix([],b))

    def test_commands(self):
        base=['adb','-s','emulator-5554','shell','logcat','-b','events']
        for mode in preflight.MODES:
            fmt=['-v','threadtime','-v','epoch'] if mode.startswith('explicit-') else ['-v','epoch']
            dump=['-d'] if mode.endswith('-dump') else []
            self.assertEqual(preflight.command('emulator-5554',mode),base+fmt+dump+['-s',*preflight.alarm.EVENT_TAGS])

    def test_bounded_owned_process(self):
        def command(code):return [sys.executable,'-u','-c',code]
        self.assertEqual(preflight.capture(command('print("read")'),False,cap=64),b'read\n')
        self.assertEqual(preflight.capture(command('import time; print("read",flush=True); time.sleep(5)'),True,cap=64,stream_seconds=.3),b'read\n')
        tests=(('print("x"*100)',False,8,1.,1.,'capture-overflow'),
               ('import sys; print("private",file=sys.stderr)',False,64,1.,1.,'capture-stderr'),
               ('import time; time.sleep(5)',False,64,.1,1.,'capture-timeout'),
               ('raise SystemExit(4)',False,64,1.,1.,'dump-nonzero'),
               ('print("read")',True,64,1.,1.,'stream-ended'))
        for code,stream,cap,dump_s,stream_s,reason in tests:
            with self.assertRaisesRegex(preflight.CaptureRejected,'^'+reason+'$'):
                preflight.capture(command(code),stream,cap=cap,dump_seconds=dump_s,stream_seconds=stream_s)

    def test_receipt_replay_and_privacy(self):
        r=preflight.empty_receipt()
        r['venueProofReplayed']=True;r['restoredDeviceReadback']=True
        r['modes']=[self.canonical(raw(record()),mode)[0] for mode in preflight.MODES]
        r['orderedPrefix']={k:True for k in r['orderedPrefix']}
        r['canonicalFormatObserved']=True;r['legacyParserCompatible']=False
        self.assertTrue(preflight.replay(r))
        for key in ('appOrFixtureAccessed','ownedEventBodyProof','alarmDeliveryProven','rawRowsPublished'):
            r[key]=True
            with self.assertRaises(preflight.policy.Rejected):preflight.replay(r)
            r[key]=False
        # Each mode is independently well formed and the claimed prefix
        # booleans remain true; a disappearing total or a same-total tag
        # substitution must still fail public-count replay.
        original=r['modes']
        # The same-record and appended multiplicity/tag-count cases remain
        # admissible structural receipts.
        r['modes']=[self.canonical(raw(*([record()]+[record(tag='am_proc_start')]*ix)),mode)[0]
                    for ix,mode in enumerate(preflight.MODES)]
        self.assertTrue(preflight.replay(r))
        for contradictory in (
            [self.canonical(raw(record(),record()),mode)[0] if ix==0 else original[ix]
             for ix,mode in enumerate(preflight.MODES)],
            [original[ix] if ix==0 else self.canonical(raw(record(tag='am_proc_start')),mode)[0]
             for ix,mode in enumerate(preflight.MODES)]):
            r['modes']=contradictory
            with self.assertRaisesRegex(preflight.policy.Rejected,'^event-format-prefix-count-contradiction$'):
                preflight.replay(r)
        r['modes']=original
        r['modes'][0]['canonicalRecords']=0
        with self.assertRaises(preflight.policy.Rejected):preflight.replay(r)

    def test_workflow_scope(self):
        root=Path(__file__).parent.parent.parent
        source=(root/'.github/workflows/android-local-doze-venue.yml').read_text()
        old='python3 -B android/live-qa/run-doze-venue.py --serial "$serial" > "$RUNNER_TEMP/gym-local-doze-venue/result.json"'
        new='python3 -B android/live-qa/event-format-preflight.py --serial "$serial" --venue-receipt "$RUNNER_TEMP/gym-local-doze-venue/result.json" > "$RUNNER_TEMP/gym-local-doze-venue/event-format.json"'
        self.assertEqual(source.count(old),1);self.assertEqual(source.count(new),1)
        self.assertLess(source.index(old),source.index(new))
        self.assertIn('test-event-format-preflight.py',source)
        self.assertIn('gym-local-doze-venue/result.json',source)
        self.assertIn('gym-local-doze-venue/event-format.json',source)
        self.assertNotIn('run-doze-alarm.py --',source)
        self.assertNotIn('apk',source.lower().replace('no apk',''))

if __name__=='__main__':unittest.main()
