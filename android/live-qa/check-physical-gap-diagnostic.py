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


def verify_local_row_correction(attempt):
    m=attempt['localSecondPhysicalRowCorrection'];assert type(m) is dict and m['expectedRow']==1 and type(m['expectedRow']) is int
    assert attempt['kind']=='SWIPE_CANDIDATE' and attempt['derivedGap'] is False
    assert all(attempt[k] is True for k in ('startEndClear','higherWindowClear','dismissibleOverlayClear','sameFreshWindowAndGeometry'))
    def rect(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]
    def within(a,b):return rect(a) and rect(b) and a[0]<=b[0]<b[2]<=a[2] and a[1]<=b[1]<b[3]<=a[3]
    def absent(r):return type(r) is dict and r['present'] is False and all(r[k] is None for k in ('edge','labelBounds','actionBounds','listBounds'))
    integer(attempt['steps'],1,48);integer(attempt['minimumTravelPx'],1,2048);integer(attempt['travelPx'],attempt['minimumTravelPx'],2048)
    assert attempt['fromY']-attempt['toY']==attempt['travelPx'] and rect(attempt['safeBounds'])
    safe=attempt['safeBounds'];x=attempt['actualX'];assert safe[0]<=x-1 and x+2<=safe[2] and safe[1]<=attempt['toY']<attempt['fromY']<safe[3]
    if m['mode']=='ABSENT_FIXED_CADENCE':
        flags={'bothSnapshotsExactAbsent','sameOriginalFixedLane','forwardDown','paddedEndpointsBoth'}
        assert set(m)==flags|{'mode','expectedRow'} and all(m[k] is True for k in flags)
        assert attempt['shallowBottomCorrection'] is False and attempt['steps']==24 and attempt['matches']==0
        assert absent(attempt['row']) and absent(attempt['freshRow']) and attempt['correctiveDirection'] is None
    else:
        assert m['mode']=='MARGIN_ONLY_SHALLOW'
        assert set(m)=={'mode','expectedRow','fullActionLabelContained','deficitPx','rowMarginPx','paddedEndpointsBoth'}
        assert m['fullActionLabelContained'] is True and m['paddedEndpointsBoth'] is True
        integer(m['rowMarginPx'],1,2048);integer(m['deficitPx'],1,m['rowMarginPx'])
        assert attempt['shallowBottomCorrection'] is True and attempt['steps']==16 and attempt['correctiveDirection']=='BOTTOM'
        assert attempt['shallowDeficitPx']==attempt['freshShallowDeficitPx']==m['deficitPx']
        before=attempt['row'];after=attempt['freshRow']
        for row in (before,after):
            assert row['present'] is True and row['edge']=='BOTTOM' and row['marginPx']==m['rowMarginPx']
            integer(row['stableMs'],200,5000)
            assert within(row['listBounds'],row['actionBounds']) and within(row['actionBounds'],row['labelBounds'])
            assert row['listBounds']==attempt['listBounds'] and row['actionBounds'][3]-(row['listBounds'][3]-m['rowMarginPx'])==m['deficitPx']
        assert all(before[k]==after[k] for k in ('actionBounds','labelBounds','listBounds','marginPx'))
    reserve=60
    if 'localSecondRowBudgetMs' in attempt:
        assert type(attempt['localSecondRowBudgetMs']) is int and attempt['localSecondRowBudgetMs']==10000
        reserve=80
    assert attempt['nominalGestureMs']==attempt['steps']*5 and attempt['measuredReserveMs']==attempt['steps']*reserve
    if 'actualGestureMs' in attempt:
        integer(attempt['actualGestureMs'],0,2**63-1)
        assert attempt['remainingBeforeGestureMs']>=attempt['measuredReserveMs']+300
    # Candidate/gesture receipt is diagnostic, never a reached-row or timer proof.

def source_contract():
    actual=SOURCE.read_text();s=actual
    # Exact inverse of the partial row drag and installed venue first; older pins unchanged.
    partial_row_projection=(ROOT/'android/live-qa/focused-partial-row-source-projection.json').read_bytes()
    assert sha256(partial_row_projection).hexdigest()=='1aaf503dd91ba2b5e28101f33eadd8b327e547377bc38b6cde7ed4361c880c9c'
    for old,new,count in reversed(json.loads(partial_row_projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    # The current source has exactly one extra drag, only inside that guard.
    current_reveal=actual[actual.index('        fun reveal('):actual.index('        fun typeLocalInvalidLoad(')]
    guard='if(focusedDefault && (expectedRow==1 || expectedRow==2) && row?.edge==RowEdge.BOTTOM && interiorSwipes==0){'
    assert current_reveal.count('device.swipe(')==2 and current_reveal.count(guard)==1
    block=current_reveal[current_reveal.index(guard):current_reveal.index('// Separate, explicit local-only navigation diagnostic.')]
    assert block.count('device.swipe(')==1 and 'interiorSwipes++' in block and 'captured()==values' in block
    actual=s
    terminal_projection=(ROOT/'android/live-qa/physical-terminal-reverse-source-projection.json').read_bytes()
    assert sha256(terminal_projection).hexdigest()=='8d26d80e733463bc6408687be649fa7610b624646514cbe688e7662b8c4621f5'
    for old,new,count in reversed(json.loads(terminal_projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='0de3d21e7b2ce43af6840df501333f5f22f5ebd6ac5ce214a17e833a7253b5e6'
    row_navigation_projection=(ROOT/'android/live-qa/second-row-navigation-source-projection.json').read_bytes()
    assert sha256(row_navigation_projection).hexdigest()=='7d263a8e92835f88b55e946fff1c3668679666a2a0471f13c11770c173d453e6'
    for old,new,count in reversed(json.loads(row_navigation_projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='eace835a55b26994ebb45ea2ae5fd69e8031690030e647272f24812d86e092dd'
    ime_projection=(ROOT/'android/live-qa/session-ime-source-projection.json').read_bytes()
    assert sha256(ime_projection).hexdigest()=='0f92db16443f4a586c9ba5590d5de5d49be656d2ec23355da23a1ca37c3d855b'
    for old,new,count in reversed(json.loads(ime_projection)['kotlin']):
        assert new and s.count(new)==count;s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='2d428a037008fed97e1206db57e80a4e3a9d0dd1eb9ce19dabc878ba0d13614a'
    # Exact unrelated correction-only source projection; preserve all old gap goldens.
    for old,new,count in reversed([
  [
    "            fun alreadyReadbackDiscarded()=readbackNullChildDiscard!=null || readbackPassiveDiscard!=null",
    "            var correctionStaleReadbackDiscard:JsonObject?=null\n            var correctionStaleReadbackDiagnostic:JsonObject?=null\n            fun alreadyReadbackDiscarded()=readbackNullChildDiscard!=null || readbackPassiveDiscard!=null ||\n                correctionStaleReadbackDiscard!=null",
    1
  ],
  [
    "                    check(sameContext && editableRole && knownValue && exactFocus && labelVerified && labels.size==1 && noNested && positive && clip!=null &&\n                        siblingClear && uniqueWindow && keyboard!=null && higher?.clear==true && sameHandleAfter && finalNative) {",
    "                    // CORRECTION post-action only: the two already complete\n                    // independent reads may differ by exactly the previous\n                    // ARMED text. A stale representation is never readiness.\n                    // Give one read-only discard to the existing pair wait\n                    // only if every other original proof is already positive.\n                    if(edit==LocalLoadEdit.CORRECTION && reading && acted && !sameFieldNongeometry){\n                        val old=accepted;val actualLabel=if(directLabel)loadSource else actualLabelCopy\n                        val priorLabel=boundLabel;val priorPassive=boundPassive\n                        val labelContinuity=labelVerified && labels.size==1 && actualLabel!=null &&\n                            priorLabel!=null && priorPassive!=null &&\n                            LocalKeyboardAdmission.currentLabelTransition(priorLabel,actualLabel,priorPassive,passive,true,true)!=LocalKeyboardAdmission.REJECTED\n                        val relativeElapsed=SystemClock.elapsedRealtime()-(deadline-5000L)\n                        val proof=obj(\n                            \"exactCorrectionPostActionStage\" to JsonPrimitive(edit.before==\"501\" && edit.after==\"14\" &&\n                                expectedValue==edit.after && stage in setOf(\"READBACK\",\"FRESH_READBACK\")),\n                            \"priorArmedKeyRetained\" to JsonPrimitive(old!=null && old==priorReadyKey && priorInventory!=null &&\n                                lastReadyStage==InitialViewportReadyStage.ARMED),\n                            \"oneDiscardBudgetUnused\" to JsonPrimitive(!alreadyReadbackDiscarded()),\n                            \"oldDirectExactlyArmed\" to JsonPrimitive(old!=null && old.field.text==edit.before && directField.node==old.field),\n                            \"currentExactlyArmedTextEdited\" to JsonPrimitive(old!=null && field==old.field.copy(text=edit.after)),\n                            \"directTextOnlyEqualsCurrent\" to JsonPrimitive(directField.node.copy(text=edit.after)==field),\n                            \"originalMismatchNotReady\" to JsonPrimitive(!sameFieldNongeometry && !sameContext && !sameNode && !ready),\n                            \"sameActualRetainedSources\" to JsonPrimitive(sameRetainedSources),\n                            \"exactRootListContext\" to JsonPrimitive(sameRootKey && sameListKey && sameResolvedList && exactCurrentRootBounds),\n                            \"exactDirectGeometry\" to JsonPrimitive(directFieldInCurrentList && directFieldInCurrentRoot && directFieldMin48 &&\n                                directField.node.path==field.path && directField.node.rect==field.rect),\n                            \"exactCurrentEditableValueFocus\" to JsonPrimitive(editableRole && exactValue && knownValue && exactFocus),\n                            \"uniqueActualLabelContinuity\" to JsonPrimitive(labelContinuity),\n                            \"noNestedActions\" to JsonPrimitive(noNested),\n                            \"ownedFullGeometry\" to JsonPrimitive(positive && clip!=null),\n                            \"siblingHigherClear\" to JsonPrimitive(siblingClear && higher?.clear==true),\n                            \"uniqueOwnedWindow\" to JsonPrimitive(uniqueWindow),\n                            \"sameBoundNativeDualIme\" to JsonPrimitive(old!=null && old.ownerWindow==window && old.nativeBounds==native.bounds &&\n                                old.imeWindow==ime.windowId && imeShown && keyboard!=null && !Rect.intersects(field.rect,keyboard.rect) && finalNative),\n                            \"sameHandleOrAbsent\" to JsonPrimitive(sameHandleAfter),\n                            \"wholeRawVmEditedScope\" to JsonPrimitive(scopeReady),\n                            \"withinOriginalReadbackBudget\" to JsonPrimitive(relativeElapsed in 0L until 5000L && SystemClock.elapsedRealtime()<deadline))\n                        val discard=proof.values.all{it==JsonPrimitive(true)}\n                        correctionStaleReadbackDiagnostic=obj(\"mode\" to str(\"CORRECTION_501_TO_14_POST_ACTION\"),\n                            \"discardAt\" to str(stage),\"priorReadyStage\" to (lastReadyStage?.name?.let{str(it)}?:JsonNull),\n                            \"proof\" to proof,\"eligible\" to JsonPrimitive(discard))\n                        if(discard){\n                            // Do not advance boundLabel, lastTree, readyKey\n                            // or any acceptance state from this mismatch.\n                            // The enclosing finally releases all actual\n                            // sources; the existing pair wait starts anew.\n                            correctionStaleReadbackDiscard=obj(\"mode\" to str(\"CORRECTION_501_TO_14_POST_ACTION\"),\n                                \"discardAt\" to str(stage),\"priorReadyStage\" to str(\"ARMED\"),\"proof\" to proof,\n                                \"discardElapsedMs\" to JsonPrimitive(relativeElapsed),\n                                \"entireIncoherentObservationDiscarded\" to JsonPrimitive(true))\n                            return null\n                        }\n                    }\n                    check(sameContext && editableRole && knownValue && exactFocus && labelVerified && labels.size==1 && noNested && positive && clip!=null &&\n                        siblingClear && uniqueWindow && keyboard!=null && higher?.clear==true && sameHandleAfter && finalNative) {",
    1
  ],
  [
    "                record(edit.stage+\"-input-verified\",edit.inputReceipt to completePassiveReceipt)",
    "                val completeCorrectionStaleReceipt=correctionStaleReadbackDiscard?.let{receipt->\n                    check(edit==LocalLoadEdit.CORRECTION && acted && readbackNullChildDiscard==null && readbackPassiveDiscard==null &&\n                        finalRead==read && read.field.text==edit.after && edit.after==\"14\" &&\n                        readbackElapsed>(receipt[\"discardElapsedMs\"]?.jsonPrimitive?.longOrNull?:5000L) && readbackElapsed<=5000L)\n                    completePassiveReceipt.with(\"correctionStaleReadbackDiscard\" to receipt.with(\n                        \"oneDiscardOnly\" to JsonPrimitive(true),\"noAdditionalInputOrNavigation\" to JsonPrimitive(true),\n                        \"completeEqualReadbackPair\" to JsonPrimitive(true),\"finalExactEditedScope\" to JsonPrimitive(true),\n                        \"completedPairElapsedMs\" to JsonPrimitive(readbackElapsed)))\n                }?:completePassiveReceipt\n                record(edit.stage+\"-input-verified\",edit.inputReceipt to completeCorrectionStaleReceipt)",
    1
  ],
  [
    "                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to passiveFailure)}",
    "                    val correctionStaleFailure=if(correctionStaleReadbackDiagnostic!=null || correctionStaleReadbackDiscard!=null)passiveFailure.with(\n                        \"correctionStaleReadbackDiagnostic\" to (correctionStaleReadbackDiagnostic?:JsonNull),\n                        \"correctionStaleReadbackDiscardDiagnostic\" to (correctionStaleReadbackDiscard?:JsonNull))else passiveFailure\n                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to correctionStaleFailure)}",
    1
  ]
]):
        assert s.count(new)==count
        s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='bd46d60473399190bad0b1d1d09bc6393f6b12fef6e3ac8591e9afd72a8cac96'
    for old,new,count in reversed([
  [
    "            val rowMargin=rowVerticalMargin\n            // Evidence was for the compact training list's Quitar \u00faltima",
    "            val rowMargin=rowVerticalMargin\n            val localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault &&\n                expectedRow==1 && app.packageName==\"es.codeoverdose.gym.timerqa\" &&\n                InstrumentationRegistry.getArguments().getString(\"gymLocalTimerQa\")==\"demo-gym-sync-local-only\"\n            // Evidence was for the compact training list's Quitar \u00faltima",
    1
  ],
  [
    "                val action=exact.button.actionRect;val label=exact.button.labelRect\n                if(action.bottom<=list.bottom || action.bottom>=t.rootBounds.bottom || !contained(action,t.rootBounds) ||\n                    action.width()/density<48f || action.height()/density<48f || action.top<list.top+rowMargin ||\n                    !contained(label,action) || !contained(label,list) || !Rect.intersects(action,list))return null\n                val deficit=maxOf(action.bottom,label.bottom)-(list.bottom-rowMargin)",
    "                val action=exact.button.actionRect;val label=exact.button.labelRect\n                val marginOnly=localSecondPhysical && action.bottom<=list.bottom && contained(action,list) && contained(label,list)\n                if(action.bottom<=list.bottom && !marginOnly || action.bottom>=t.rootBounds.bottom || !contained(action,t.rootBounds) ||\n                    action.width()/density<48f || action.height()/density<48f || action.top<list.top+rowMargin ||\n                    !contained(label,action) || !contained(label,list) || !Rect.intersects(action,list))return null\n                val deficit=maxOf(action.bottom,label.bottom)-(list.bottom-rowMargin)\n                // A fully contained action can still need the old row\n                // margin. Only the exact local second row gets the same\n                // small correction; final 4dp clearance is unchanged.\n                if(marginOnly)return deficit.takeIf{it in 1..rowMargin && it==action.bottom-(list.bottom-rowMargin)}",
    1
  ],
  [
    "                val localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault &&\n                    expectedRow==1 && app.packageName==\"es.codeoverdose.gym.timerqa\" &&\n                    InstrumentationRegistry.getArguments().getString(\"gymLocalTimerQa\")==\"demo-gym-sync-local-only\"\n                val actualClip=action.bottom-list.bottom",
    "                val actualClip=action.bottom-list.bottom",
    1
  ],
  [
    "                    val steps=if(shallowCorrection)16 else if(rowSelector!=null){if(normalProbe)48 else 32}else 24\n                    val nominalGestureMs=steps*5L\n                    val measuredReserveMs=if(shallowCorrection)steps*60L else if(rowSelector!=null)steps*(if(normalProbe)25L else 40L)\n                        else if(gapSelector!=null)steps*40L else 0L\n                    receipt(slot,RevealReadiness.SWIPE_CANDIDATE,fresh,*geometry,",
    "                    // Only the exact local, genuinely absent second row\n                    // in BOTH existing snapshots may use 24 steps on the\n                    // same measured safe fixed forward lane. Never speed\n                    // an ambiguous, visible, reverse or derived gesture.\n                    val localAbsentCadence=localSecondPhysical && !shallowCorrection && !derivedGap &&\n                        row==null && finalRow==null && found==null && finalFound==null &&\n                        t.nodes.none(predicate) && finalTree.nodes.none(predicate) && forward && down &&\n                        paddedEndpointsClear(t,lane) && paddedEndpointsClear(finalTree,lane)\n                    val localMarginCorrection=localSecondPhysical && shallowCorrection &&\n                        finalRow?.button?.actionRect?.let{it.bottom<=list.bottom && contained(it,list)}==true\n                    val steps=if(shallowCorrection)16 else if(localAbsentCadence)24 else if(rowSelector!=null){if(normalProbe)48 else 32}else 24\n                    val nominalGestureMs=steps*5L\n                    // 1848ms /32 actual steps is ~57.75ms/step. Reserve\n                    // 60ms/step plus the same 300ms, not a widened budget.\n                    val measuredReserveMs=if(shallowCorrection || localAbsentCadence)steps*60L else if(rowSelector!=null)steps*(if(normalProbe)25L else 40L)\n                        else if(gapSelector!=null)steps*40L else 0L\n                    val localRowCorrection=when{\n                        localAbsentCadence->obj(\"mode\" to str(\"ABSENT_FIXED_CADENCE\"),\"expectedRow\" to JsonPrimitive(1),\n                            \"bothSnapshotsExactAbsent\" to JsonPrimitive(true),\"sameOriginalFixedLane\" to JsonPrimitive(true),\n                            \"forwardDown\" to JsonPrimitive(true),\"paddedEndpointsBoth\" to JsonPrimitive(true))\n                        localMarginCorrection->obj(\"mode\" to str(\"MARGIN_ONLY_SHALLOW\"),\"expectedRow\" to JsonPrimitive(1),\n                            \"fullActionLabelContained\" to JsonPrimitive(true),\"deficitPx\" to JsonPrimitive(checkNotNull(finalSmallDeficit)),\n                            \"rowMarginPx\" to JsonPrimitive(rowMargin),\"paddedEndpointsBoth\" to JsonPrimitive(true))\n                        else->null\n                    }\n                    val actualGestureGeometry=if(localRowCorrection!=null)geometry+arrayOf(\"localSecondPhysicalRowCorrection\" to localRowCorrection)else geometry\n                    receipt(slot,RevealReadiness.SWIPE_CANDIDATE,fresh,*actualGestureGeometry,",
    1
  ]
]):
        assert s.count(new)==count
        s=s.replace(new,old)
    assert sha256(s.encode()).hexdigest()=='9a39de2dd77d5d07cb808c040f376ee978f2034cd984450f8d4750ee5a9407e3'
    actual_reveal=actual[actual.index('        fun reveal('):actual.index('        fun typeLocalInvalidLoad(')]
    assert 'localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault' in actual_reveal
    assert 'expectedRow==1 && app.packageName=="es.codeoverdose.gym.timerqa"' in actual_reveal
    assert 'marginOnly=localSecondPhysical && action.bottom<=list.bottom && contained(action,list) && contained(label,list)' in actual_reveal
    assert 'if(marginOnly)return deficit.takeIf{it in 1..rowMargin && it==action.bottom-(list.bottom-rowMargin)}' in actual_reveal
    assert 'localAbsentCadence=localSecondPhysical && !shallowCorrection && !derivedGap' in actual_reveal
    assert 'row==null && finalRow==null && found==null && finalFound==null' in actual_reveal
    assert 't.nodes.none(predicate) && finalTree.nodes.none(predicate) && forward && down' in actual_reveal
    assert 'paddedEndpointsClear(t,lane) && paddedEndpointsClear(finalTree,lane)' in actual_reveal
    assert 'val steps=if(shallowCorrection)16 else if(localAbsentCadence)24' in actual_reveal
    assert 'if(shallowCorrection || localAbsentCadence)steps*60L' in actual_reveal
    assert actual_reveal.count('device.swipe(')==1 and 'deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L' in actual_reveal
    assert 'localSecondPhysicalRowCorrection' in actual_reveal and 'if(localRowCorrection!=null)geometry+' in actual_reveal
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
    # Only the actual tiny second-row clip plus the original clearance
    # margin may select the already existing shorter physical correction.
    shallow=reveal[reveal.index('            fun shallowBottomDeficit('):reveal.index('            fun noteRow(')]
    old_shallow=shallow.replace("                val deficit=maxOf(action.bottom,label.bottom)-(list.bottom-rowMargin)\n                val shallowLimit=kotlin.math.ceil(16*density.toDouble()).toInt()\n                // The exact local physical second-row clip and the required\n                // clearance are distinct: 14dp clipped + the existing 4dp\n                // row margin is 18dp, still a shallow actual clip. Only this\n                // route uses the expanded clearance budget; all old shallow\n                // cases retain their exact prior admission.\n                val localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault &&\n                    expectedRow==1 && app.packageName==\"es.codeoverdose.gym.timerqa\" &&\n                    InstrumentationRegistry.getArguments().getString(\"gymLocalTimerQa\")==\"demo-gym-sync-local-only\"\n                val actualClip=action.bottom-list.bottom\n                return deficit.takeIf{it in 1..shallowLimit || localSecondPhysical && actualClip in 1..shallowLimit &&\n                    it==actualClip+rowMargin && it in 1..(shallowLimit+rowMargin)}","                val deficit=maxOf(action.bottom,label.bottom)-(list.bottom-rowMargin)\n                return deficit.takeIf{it in 1..kotlin.math.ceil(16*density.toDouble()).toInt()}")
    assert sha256(old_shallow.encode()).hexdigest()=='565641e8cc14e9b8b4bf96928fbff7fca447bb10def1d34a138d344cbc10db33'
    assert 'localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault' in shallow
    assert 'expectedRow==1 && app.packageName=="es.codeoverdose.gym.timerqa"' in shallow
    assert 'InstrumentationRegistry.getArguments().getString("gymLocalTimerQa")=="demo-gym-sync-local-only"' in shallow
    assert 'actualClip=action.bottom-list.bottom' in shallow
    assert 'it in 1..shallowLimit || localSecondPhysical && actualClip in 1..shallowLimit' in shallow
    assert 'it==actualClip+rowMargin && it in 1..(shallowLimit+rowMargin)' in shallow
    assert 'shallowCorrection && finalSmallDeficit!=smallDeficit' in reveal
    assert 'val steps=if(shallowCorrection)16' in reveal
    assert 'if(shallowCorrection)steps*60L' in reveal
    assert 'deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L' in reveal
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
    assert 'val revealBudgetMs=if(localSecondPhysical)10000L else 5000L' in actual_reveal
    assert 'if(localSecondPhysical)check(swipes<3 && deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L)' in actual_reveal
    assert 'if(localSecondPhysical)steps*80L else if(shallowCorrection || localAbsentCadence)steps*60L' in actual_reveal
    assert 'localSecondRowNavigationFailure" to secondRowNavigation(false)' in actual_reveal
    return 58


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
    def shallow(local,alt,normal,focused,row,demo,clip,deficit,limit,margin):
        if normal or row not in (1,2):return False
        # All original geometry prerequisites (actual bottom clip/full root,
        # action/label containment, exact row) precede this threshold.
        scope=local and not alt and not normal and not focused and row==1 and demo
        return 1<=deficit<=limit or scope and 1<=clip<=limit and deficit==clip+margin and 1<=deficit<=limit+margin
    # The observed 14px clip +4px original row margin, plus adversarial
    # boundaries, wrong routes, and contradictory clip/required clearance.
    rows=[(True,False,False,False,1,True,14,18,16,4,True),
          (True,False,False,False,1,True,16,20,16,4,True),
          (True,False,False,False,1,True,17,21,16,4,False),
          (True,False,False,False,1,True,13,18,16,4,False),
          (True,False,False,False,1,True,0,20,16,4,False),
          (True,False,False,False,1,True,-1,20,16,4,False),
          (True,False,False,False,1,True,14,21,16,4,False),
          (True,False,False,False,1,True,24,30,24,6,True),
          (True,False,False,False,1,True,25,31,24,6,False),
          (False,False,False,False,1,True,14,18,16,4,False),
          (True,True,False,False,1,True,14,18,16,4,False),
          (True,False,True,False,1,True,14,18,16,4,False),
          (True,False,False,True,1,True,14,18,16,4,False),
          (True,False,False,False,2,True,14,18,16,4,False),
          (True,False,False,False,1,False,14,18,16,4,False),
          (False,False,False,False,2,False,12,16,16,4,True),
          (True,True,False,False,1,True,12,16,16,4,True)]
    for *args,want in rows:assert shallow(*args)==want
    # Legacy admission remains numerically identical in every other route.
    cases=len(rows)
    for local in (False,True):
        for alt in (False,True):
            for normal in (False,True):
                for focused in (False,True):
                    for row in (0,1,2):
                        for demo in (False,True):
                            if local and not alt and not normal and not focused and row==1 and demo:continue
                            for deficit in range(-1,23):
                                assert shallow(local,alt,normal,focused,row,demo,deficit-4,deficit,16,4)==(not normal and row in (1,2) and 1<=deficit<=16)
                                cases+=1
    def exact_scope(local,alt,normal,focused,row,demo):return local and not alt and not normal and not focused and row==1 and demo
    def margin_only(scope,contained_parent,contained_label,clip,deficit,margin):
        return scope and contained_parent and contained_label and clip<=0 and 1<=deficit<=margin and deficit==clip+margin
    def cadence(scope,initial_absent,final_absent,initial_action_absent,final_action_absent,initial_literals_absent,final_literals_absent,
                forward,down,fixed,padded_before,padded_after,not_shallow):
        return all((scope,initial_absent,final_absent,initial_action_absent,final_action_absent,initial_literals_absent,final_literals_absent,
                    forward,down,fixed,padded_before,padded_after,not_shallow))
    scope_cases=0
    for local in (False,True):
        for alt in (False,True):
            for normal in (False,True):
                for focused in (False,True):
                    for row in (0,1,2):
                        for demo in (False,True):
                            scope=exact_scope(local,alt,normal,focused,row,demo)
                            assert margin_only(scope,True,True,-3,1,4)==scope
                            assert margin_only(scope,True,True,0,4,4)==scope
                            assert not margin_only(scope,True,True,-4,0,4)
                            assert not margin_only(scope,True,True,1,5,4)
                            assert not margin_only(scope,False,True,-3,1,4)
                            assert not margin_only(scope,True,False,-3,1,4)
                            assert not margin_only(scope,True,True,-3,2,4)
                            assert cadence(scope,*([True]*12))==scope
                            scope_cases+=8
    for i in range(13):
        args=[True]*13;args[i]=False;assert not cadence(*args);scope_cases+=1
    absent_row=dict(present=False,edge=None,labelBounds=None,actionBounds=None,listBounds=None,marginPx=4,stableMs=0)
    base=dict(kind='SWIPE_CANDIDATE',derivedGap=False,startEndClear=True,higherWindowClear=True,dismissibleOverlayClear=True,
        sameFreshWindowAndGeometry=True,safeBounds=[54,232,266,584],listBounds=[0,208,320,616],actualX=160,
        fromY=496,toY=337,travelPx=159,minimumTravelPx=96,steps=24,nominalGestureMs=120,measuredReserveMs=1440,
        remainingBeforeGestureMs=2500,actualGestureMs=1200,shallowBottomCorrection=False,matches=0,correctiveDirection=None,
        row=absent_row,freshRow=deepcopy(absent_row),localSecondPhysicalRowCorrection=dict(mode='ABSENT_FIXED_CADENCE',expectedRow=1,
            bothSnapshotsExactAbsent=True,sameOriginalFixedLane=True,forwardDown=True,paddedEndpointsBoth=True))
    verify_local_row_correction(base)
    margin=deepcopy(base);margin.update(fromY=468,toY=420,travelPx=48,minimumTravelPx=48,steps=16,nominalGestureMs=80,measuredReserveMs=960,
        remainingBeforeGestureMs=1500,actualGestureMs=900,shallowBottomCorrection=True,matches=1,correctiveDirection='BOTTOM',
        shallowDeficitPx=1,freshShallowDeficitPx=1,localSecondPhysicalRowCorrection=dict(mode='MARGIN_ONLY_SHALLOW',expectedRow=1,
            fullActionLabelContained=True,deficitPx=1,rowMarginPx=4,paddedEndpointsBoth=True))
    margin['row']=dict(present=True,edge='BOTTOM',labelBounds=[34,502,286,613],actionBounds=[34,502,286,613],listBounds=[0,208,320,616],marginPx=4,stableMs=300)
    margin['freshRow']=deepcopy(margin['row']);margin['freshRow']['stableMs']=329
    verify_local_row_correction(margin);receipt_cases=2
    for sample in (base,margin):
        for key,value in [('steps',32),('derivedGap',True),('higherWindowClear',False),('fromY',584),('measuredReserveMs',100),('remainingBeforeGestureMs',500)]:
            bad_row=deepcopy(sample);bad_row[key]=value
            try:verify_local_row_correction(bad_row)
            except (AssertionError,KeyError,TypeError):receipt_cases+=1
            else:raise AssertionError('Incomplete scoped row correction receipt accepted')
        for key in ('expectedRow','paddedEndpointsBoth','mode'):
            bad_row=deepcopy(sample);bad_row['localSecondPhysicalRowCorrection'][key]=False
            try:verify_local_row_correction(bad_row)
            except (AssertionError,KeyError,TypeError):receipt_cases+=1
            else:raise AssertionError('Wrong mode/padding/row receipt accepted')
    for key,value in [('matches',1),('row',margin['row']),('freshRow',margin['freshRow'])]:
        bad_row=deepcopy(base);bad_row[key]=value
        try:verify_local_row_correction(bad_row)
        except (AssertionError,KeyError,TypeError):receipt_cases+=1
        else:raise AssertionError('Ambiguous absent row cadence accepted')
    for key,value in [('freshShallowDeficitPx',2),('freshRow',absent_row),('row',dict(margin['row'],stableMs=199)),
                      ('freshRow',dict(margin['freshRow'],actionBounds=[34,502,286,618]))]:
        bad_row=deepcopy(margin);bad_row[key]=value
        try:verify_local_row_correction(bad_row)
        except (AssertionError,KeyError,TypeError):receipt_cases+=1
        else:raise AssertionError('Unstable, clipped or mismatched margin receipt accepted')
    for sample in (base,margin):
        scoped=deepcopy(sample);scoped['localSecondRowBudgetMs']=10000
        scoped['measuredReserveMs']=scoped['steps']*80
        scoped['remainingBeforeGestureMs']=max(scoped.get('remainingBeforeGestureMs',0),scoped['measuredReserveMs']+300)
        verify_local_row_correction(scoped);receipt_cases+=1
        for key,value in [('localSecondRowBudgetMs',5000),('localSecondRowBudgetMs',True),('measuredReserveMs',scoped['steps']*60),
                          ('remainingBeforeGestureMs',scoped['measuredReserveMs']+299)]:
            bad_row=deepcopy(scoped);bad_row[key]=value
            try:verify_local_row_correction(bad_row)
            except (AssertionError,KeyError,TypeError):receipt_cases+=1
            else:raise AssertionError('Scoped row correction reserve accepted without exact actual route/time')
        bad_row=deepcopy(scoped);del bad_row['localSecondRowBudgetMs']
        try:verify_local_row_correction(bad_row)
        except (AssertionError,KeyError,TypeError):receipt_cases+=1
        else:raise AssertionError('New reserve accepted without explicit local exact budget marker')
    print(f'Compact physical gap diagnostic: {source_contract()} source controls, {len(bad)+2} schema cases, {cases} shallow row threshold cases, {scope_cases} new scope cases, {receipt_cases} row correction receipt cases passed')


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
                if 'localSecondPhysicalRowCorrection' in v:
                    verify_local_row_correction(v)
                    yield 1
                for item in v.values():yield from walk(item)
            elif isinstance(v,list):
                for item in v:yield from walk(item)
        count=sum(walk(json.loads(Path(sys.argv[1]).read_text())))
        print(f'{count} closed diagnostic receipts verified (not acceptance)')
    else:raise SystemExit('Specify --self-test or an existing report')
