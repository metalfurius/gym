#!/usr/bin/env python3
"""Closed scope/source and passive receipt controls, not scroll or timer acceptance."""
from copy import deepcopy
from hashlib import sha256
import json
import math
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt'
KINDS = {'DOWN', 'MOVE', 'UP', 'CANCEL', 'OTHER'}
CONTEXT = {'available','sameOwner','sameCapture','sameGeneration','resumed','focused','screenSession','decorReady'}
RECEIPT = {'diagnosticOnly','observerInstalled','callbackRestored','captureFailed','overflow','attempted',
           'injectionReturned','eventCount','sampleCount','actionCounts','events','before','after'}
EVENT = {'kind','pointerCount','x','y','fromArmMs','historySize','originalHandled'}


def integer(value, low, high):
    assert type(value) is int and low <= value <= high

def boolean(value, nullable=False):
    assert type(value) is bool or (nullable and value is None)

def context(value):
    assert set(value)==CONTEXT
    for v in value.values():boolean(v)
    if not value['available']:assert not any(value.values())

def verify(receipt):
    assert set(receipt)==RECEIPT and receipt['diagnosticOnly'] is True
    for k in ('observerInstalled','attempted'):boolean(receipt[k])
    for k in ('callbackRestored','captureFailed','overflow','injectionReturned'):boolean(receipt[k],True)
    if not receipt['attempted']:assert receipt['injectionReturned'] is None
    if not receipt['observerInstalled']:
        assert receipt['callbackRestored'] is None and receipt['captureFailed'] is None and receipt['overflow'] is None
        assert receipt['eventCount']==receipt['sampleCount']==0
    integer(receipt['eventCount'],0,128)
    integer(receipt['sampleCount'],receipt['eventCount'],256)
    counts=receipt['actionCounts']
    assert set(counts)==KINDS
    for v in counts.values():integer(v,0,128)
    assert sum(counts.values())==receipt['eventCount']
    events=receipt['events']
    assert type(events) is list and len(events)==min(receipt['eventCount'],32)
    sampled={k:0 for k in KINDS}
    for e in events:
        assert set(e)==EVENT and e['kind'] in KINDS
        sampled[e['kind']]+=1
        integer(e['pointerCount'],0,32);integer(e['historySize'],0,128)
        integer(e['fromArmMs'],-2**63,2**63-1)
        for k in ('x','y'):
            v=e[k]
            assert v is None or (type(v) in (float,int) and math.isfinite(v))
        boolean(e['originalHandled'])
    assert all(sampled[k]<=counts[k] for k in KINDS)
    context(receipt['before']);context(receipt['after'])
    # Do NOT infer successful delivery, scrolling, focus, OS interception or
    # timer acceptance from the receipt, absent events, or false/unknown flags.


def source_contract():
    s=SOURCE.read_text()
    assert 'it.named in setOf(KnownButton.REMOVE_LAST,KnownButton.ADD_SET)' in s
    # focusedTimeline is now declared before its correction callers. Bound
    # the complete reveal function by the actual following local function.
    start='        fun reveal('
    end='        fun typeLocalInvalidLoad('
    assert s.count(start)==1 and s.count(end)==1
    assert s.index(start)<s.index(end)
    reveal=s[s.index(start):s.index(end,s.index(start))]
    # Immutable pre-candidate1fba99bcf safe-region, old path rejection, and
    # fixed-lane search. A new arbitrary body hash is not a valid migration.
    for a,b,want in (
        ('                    val inset=c.gestureInsets','                    fun laneRejection(','7c0c9efc0b69dbc8c2653df430951c5d5459c99772efa2c3cb2b37f792337fef'),
        ('                    fun laneRejection(','                    val gapClearance=','e0f2ccbbb7f0f6a27a387e5364e3164c4024b327b8fdd91f63c7d36c59392b10'),
        ('                    // Bounded measured candidate lanes:','                    var derivedGap=','b1c8e2c3b5a1d059b35ae482591de9660cdb8de7dfb41caaebbafba27bd2758e'),
    ):
        body=reveal[reveal.index(a):reveal.index(b,reveal.index(a))]
        assert sha256(body.encode()).hexdigest()==want, a
    assert 'val started=SystemClock.elapsedRealtime();val deadline=started+5000L' in reveal and 'repeat(7){slot->' in reveal
    assert 'PhysicalGapAdmission.scoped(normalProbe,accessibilityNavigation,expectedRow!=null,gapSelector!=null)' in reveal
    assert 'if(!hardenedPhysicalGap || rect.isEmpty)return null' in reveal
    assert 'val actual=ViewCompat.getRootWindowInsets(decor)?:return null' in reveal
    assert 'WindowInsetsCompat.Type.systemGestures(),WindowInsetsCompat.Type.mandatorySystemGestures(),\n                    WindowInsetsCompat.Type.tappableElement(),WindowInsetsCompat.Type.navigationBars()' in reveal
    assert 'val strongGapMargin=kotlin.math.ceil(48*density.toDouble()).toInt()' in reveal
    assert 'PhysicalGapAdmission.intersect(rectArray(safe),gapSystemSafe)' in reveal
    assert 'val free=freeIntervals(t,x,gapRegion)' in reveal
    assert 'lower-upper in minTravel..maxTravel' in reveal and 'ceil(240*density.toDouble())' in reveal
    assert 'possible.take(128)' in reveal and 'free.size>16' in reveal and '24*40+300L' in reveal
    assert 'if(gapBudgetExhausted)selected=null' in reveal
    assert 'PhysicalGapAdmission.prefer(clearance,candidate.lower-candidate.upper' in reveal
    assert 'if(selected==null && gapSelector!=null && !safe.isEmpty && gapRegion!=null)' in reveal
    assert 'c.physicalGapWindow?.same(fresh.physicalGapWindow)!=true' in reveal
    assert 'finalTree.windowId!=t.windowId || finalTree.rootBounds!=t.rootBounds' in reveal
    assert 'finalTree.listViewport()!=list' in reveal and 'gapTargetBefore!=gapTargetAfter' in reveal
    assert '(derivedGap || shallowCorrection) && !paddedEndpointsClear(finalTree,lane)' in reveal
    assert 'if(physicalGapDelivered && (!fresh.ready || lastDerivedWindow?.same(fresh.physicalGapWindow)!=true))' in reveal
    physical=reveal[reveal.index('                    val inset=c.gestureInsets'):]
    assert physical.count('device.swipe(')==1
    assert not any(x in physical for x in ('pressHome(', 'pressBack(', 'launchActivity(', 'performAction(', 'setFocusedText('))
    assert 'check(!accessibilityNavigation){"No physical reveal fallback in local accessibility diagnostic"}' in physical
    assert 'check(hardenedPhysicalGap && rowSelector==null && gapSelector!=null && steps==24)' in physical
    assert 'currentSafe?.contentEquals(gapSystemSafe)==true' in physical and 'deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L' in physical
    assert 'bindingCallback?.observer?.arm=ShortDragArm(SystemClock.uptimeMillis())' in physical
    assert 'binding.window.callback=binding.original' in physical and 'binding?.observer?.arm=null' in physical
    assert 'detail.take(31)+detail.last()' in physical and 'physicalGapAfterSettle' in physical
    assert 'lastDerivedWindow?.same(c.physicalGapWindow)==true' in reveal
    original=s[s.index('    private class ShortDragObserver'):s.index('    private data class ShortDragBinding')]
    assert original.count('original.dispatchTouchEvent(event)')==1 and 'return handled' in original
    assert 'events.size>=128 || sampleCount+captured.history.size+1>256' in original
    # Diagnostic delivery is strictly separate from the original real
    # actual gesture acceptance and all later workout/field/timer gates.
    assert 'check(accepted){"Actual list drag failed"}' in physical
    assert 'if(gestureFailure==null)check(gapPost?.ready==true' in physical
    return 32


def self_test():
    c={k:False for k in CONTEXT}
    r=dict(diagnosticOnly=True,observerInstalled=False,callbackRestored=None,captureFailed=None,overflow=None,
           attempted=True,injectionReturned=True,eventCount=0,sampleCount=0,actionCounts={k:0 for k in KINDS},
           events=[],before=deepcopy(c),after=deepcopy(c))
    verify(r) # completely unknown delivery remains valid diagnostic shape
    sample=dict(kind='CANCEL',pointerCount=1,x=160.0,y=553.0,fromArmMs=400,historySize=0,originalHandled=False)
    r.update(observerInstalled=True,callbackRestored=True,captureFailed=False,overflow=False,
             eventCount=1,sampleCount=1,events=[sample])
    r['actionCounts']['CANCEL']=1
    verify(r) # cancel and lost readiness do not mean successful delivery
    bad=[]
    for key,value in (('diagnosticOnly',False),('eventCount',129),('sampleCount',257),('observerInstalled',False),
                      ('unexpected','text'),('events',[dict(sample,text='private')]),('attempted',False)):
        row=deepcopy(r);row[key]=value;bad.append(row)
    row=deepcopy(r);row['events'][0]['x']=float('nan');bad.append(row)
    row=deepcopy(r);row['actionCounts']['CANCEL']=0;bad.append(row)
    row=deepcopy(r);row['before']['sameOwner']=True;bad.append(row)
    row=deepcopy(r);row['events'][0]['kind']='UNREVIEWED';bad.append(row)
    for row in bad:
        try:verify(row)
        except (AssertionError,TypeError,KeyError):continue
        raise AssertionError('Malformed physical gap receipt accepted')
    print(f'Compact physical gap diagnostic: {source_contract()} source controls, {len(bad)+2} schema cases passed')


if __name__=='__main__':
    if sys.argv[1:]==['--self-test']:self_test()
    elif len(sys.argv)==2:
        # Optional offline review of an existing redacted report. No receipt
        # can count as installed-workout acceptance, even if well formed.
        def walk(v):
            if isinstance(v,dict):
                if 'physicalGapDelivery' in v:
                    verify(v['physicalGapDelivery'])
                    yield 1
                for item in v.values():yield from walk(item)
            elif isinstance(v,list):
                for item in v:yield from walk(item)
        count=sum(walk(json.loads(Path(sys.argv[1]).read_text())))
        print(f'{count} closed diagnostic receipts verified (not acceptance)')
    else:raise SystemExit('Specify --self-test or an existing report')
