#!/usr/bin/env python3
"""Source scope and immutable earlier recovery controls, not installed acceptance."""
from hashlib import sha256
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt').read_text()
v=(ROOT/'android/live-qa/validate-local-timer-evidence.py').read_text()
controls=0

def check(ok):
    global controls
    assert ok
    controls+=1

# Pinned exact focused-only short drag for an already partly visible later
# row. Removed first, so every older source control sees its original bytes.
import json
partial_row_projection=(ROOT/'android/live-qa/focused-partial-row-source-projection.json').read_bytes()
check(sha256(partial_row_projection).hexdigest()=='1aaf503dd91ba2b5e28101f33eadd8b327e547377bc38b6cde7ed4361c880c9c')
partial_row=json.loads(partial_row_projection);check(set(partial_row)=={'kotlin','validator'})
for old,new,count in reversed(partial_row['kotlin']):
    check(bool(new) and s.count(new)==count);s=s.replace(new,old)
for old,new,count in reversed(partial_row['validator']):
    check(bool(new) and v.count(new)==count);v=v.replace(new,old)
check(sha256(s.encode()).hexdigest()=='487188af85998ecca565ad5c90b5a78e8c09f0f3fe07d0895372d8f7b5590c98')
check(sha256(v.encode()).hexdigest()=='cd4128cc36d239a31586ac304742c553f5e8a08858b4e994c23858f1d0d3a1fd')

# Pinned exact physical post-removal terminal reverse projection. All old
# source and validator contracts remain byte-identical before their checks.
import json
terminal_reverse_projection=(ROOT/'android/live-qa/physical-terminal-reverse-source-projection.json').read_bytes()
check(sha256(terminal_reverse_projection).hexdigest()=='8d26d80e733463bc6408687be649fa7610b624646514cbe688e7662b8c4621f5')
terminal_reverse_actual_s=s;terminal_reverse_actual_v=v
terminal_projection=json.loads(terminal_reverse_projection);check(set(terminal_projection)=={'kotlin','validator'})
for old,new,count in reversed(terminal_projection['kotlin']):
    check(bool(new) and s.count(new)==count);s=s.replace(new,old)
for old,new,count in reversed(terminal_projection['validator']):
    check(bool(new) and v.count(new)==count);v=v.replace(new,old)
check(sha256(s.encode()).hexdigest()=='0de3d21e7b2ce43af6840df501333f5f22f5ebd6ac5ce214a17e833a7253b5e6')
check(sha256(v.encode()).hexdigest()=='68ef4d3ad94c97d611353f67c818aabd68541a161e5a8175e0e3144f2635c68c')

# Pinned exact independent physical second-row budget source projection.
# All earlier source checks still run against the byte-identical old tree.
import json
row_navigation_projection=(ROOT/'android/live-qa/second-row-navigation-source-projection.json').read_bytes()
check(sha256(row_navigation_projection).hexdigest()=='7d263a8e92835f88b55e946fff1c3668679666a2a0471f13c11770c173d453e6')
row_navigation_actual_s=s;row_navigation_actual_v=v
row_projection=json.loads(row_navigation_projection);check(set(row_projection)=={'kotlin','validator'})
for old,new,count in reversed(row_projection['kotlin']):
    check(bool(new) and s.count(new)==count);s=s.replace(new,old)
for old,new,count in reversed(row_projection['validator']):
    check(bool(new) and v.count(new)==count);v=v.replace(new,old)
check(sha256(s.encode()).hexdigest()=='eace835a55b26994ebb45ea2ae5fd69e8031690030e647272f24812d86e092dd')
check(sha256(v.encode()).hexdigest()=='0ea3109bfe42307940042f36911f206c448f4d1ea0824ef794e29eadc9d35727')

# Pinned exact session IME product/physical numeric QA projection; all
# previous source contracts remain byte-identical, never re-pin old hashes.
import json
session_ime_projection=(ROOT/'android/live-qa/session-ime-source-projection.json').read_bytes()
check(sha256(session_ime_projection).hexdigest()=='0f92db16443f4a586c9ba5590d5de5d49be656d2ec23355da23a1ca37c3d855b')
projection=json.loads(session_ime_projection);check(set(projection)=={'kotlin','validator'})
session_ime_actual_s=s;session_ime_actual_v=v
for old,new,count in reversed(projection['kotlin']):
    check(bool(new) and s.count(new)==count);s=s.replace(new,old)
for old,new,count in reversed(projection['validator']):
    check(bool(new) and v.count(new)==count);v=v.replace(new,old)
check(sha256(s.encode()).hexdigest()=='2d428a037008fed97e1206db57e80a4e3a9d0dd1eb9ce19dabc878ba0d13614a')
check(sha256(v.encode()).hexdigest()=='673477e27c10afb2c49dcccf3e85174b81e0a9027ffa6188ad4c3634e532ea10')

# Exact correction-only post-action stale text discard inverse. All previous
# source/validator assertions run on byte-identical old inputs.
CORRECTION_STALE_SOURCE_PROJECTION=[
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
]
CORRECTION_STALE_VALIDATOR_PROJECTION=[
  [
    "def verify_local_invalid_load_input(m,reveal,correction=False):",
    "CORRECTION_STALE_READBACK_PROOF=frozenset({'exactCorrectionPostActionStage','priorArmedKeyRetained','oneDiscardBudgetUnused',\n    'oldDirectExactlyArmed','currentExactlyArmedTextEdited','directTextOnlyEqualsCurrent','originalMismatchNotReady',\n    'sameActualRetainedSources','exactRootListContext','exactDirectGeometry','exactCurrentEditableValueFocus','uniqueActualLabelContinuity',\n    'noNestedActions','ownedFullGeometry','siblingHigherClear','uniqueOwnedWindow','sameBoundNativeDualIme','sameHandleOrAbsent',\n    'wholeRawVmEditedScope','withinOriginalReadbackBudget'})\nCORRECTION_STALE_READBACK_FLAGS=frozenset({'entireIncoherentObservationDiscarded','oneDiscardOnly','noAdditionalInputOrNavigation',\n    'completeEqualReadbackPair','finalExactEditedScope'})\n\ndef verify_correction_stale_readback(m,readback_elapsed):\n    assert type(m) is dict and set(m)==CORRECTION_STALE_READBACK_FLAGS|{'mode','discardAt','priorReadyStage','proof',\n        'discardElapsedMs','completedPairElapsedMs'}\n    assert m['mode']=='CORRECTION_501_TO_14_POST_ACTION' and m['discardAt'] in ('READBACK','FRESH_READBACK') and m['priorReadyStage']=='ARMED'\n    assert all(m[k] is True for k in CORRECTION_STALE_READBACK_FLAGS)\n    p=m['proof'];assert type(p) is dict and set(p)==CORRECTION_STALE_READBACK_PROOF\n    assert all(p[k] is True for k in CORRECTION_STALE_READBACK_PROOF)\n    assert all(type(m[k]) is int for k in ('discardElapsedMs','completedPairElapsedMs'))\n    assert 0<=m['discardElapsedMs']<m['completedPairElapsedMs']==readback_elapsed<=5000\n\ndef verify_local_invalid_load_input(m,reveal,correction=False):",
    1
  ],
  [
    "    assert not (readback_discard_used and readback_passive_used)\n    assert type(m) is dict and set(m)==flags|fields and all(m[k] is True for k in flags)",
    "    correction_stale_used=correction and 'correctionStaleReadbackDiscard' in m\n    if correction_stale_used:fields.add('correctionStaleReadbackDiscard')\n    assert not (readback_discard_used and readback_passive_used)\n    assert sum((readback_discard_used,readback_passive_used,correction_stale_used))<=1\n    assert type(m) is dict and set(m)==flags|fields and all(m[k] is True for k in flags)",
    1
  ],
  [
    "    if readback_passive_used:verify_readback_passive(m['readbackPassiveDiscard'],m['readbackElapsedMs'])\n    verify_higher_region(m['higherBeforeSetText']);verify_higher_region(m['higherReadback'])",
    "    if readback_passive_used:verify_readback_passive(m['readbackPassiveDiscard'],m['readbackElapsedMs'])\n    if correction_stale_used:verify_correction_stale_readback(m['correctionStaleReadbackDiscard'],m['readbackElapsedMs'])\n    verify_higher_region(m['higherBeforeSetText']);verify_higher_region(m['higherReadback'])",
    1
  ],
  [
    "    bad_correction=deepcopy(correction)\n    wrong_passive_correction=deepcopy(correction);wrong_passive_correction['readbackPassiveDiscard']=readback_passive",
    "    stale_proof=dict.fromkeys(CORRECTION_STALE_READBACK_PROOF,True)\n    stale_receipt={**dict.fromkeys(CORRECTION_STALE_READBACK_FLAGS,True),'mode':'CORRECTION_501_TO_14_POST_ACTION',\n        'discardAt':'READBACK','priorReadyStage':'ARMED','proof':stale_proof,'discardElapsedMs':40,\n        'completedPairElapsedMs':correction['readbackElapsedMs']}\n    stale_correction={**deepcopy(correction),'correctionStaleReadbackDiscard':stale_receipt}\n    verify_local_invalid_load_input(stale_correction,drag,correction=True);tests+=1\n    fresh_stale=deepcopy(stale_correction);fresh_stale['correctionStaleReadbackDiscard']['discardAt']='FRESH_READBACK'\n    verify_local_invalid_load_input(fresh_stale,drag,correction=True);tests+=1\n    stale_bads=[]\n    for key in CORRECTION_STALE_READBACK_PROOF:\n        for value in (False,1,None):\n            bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard']['proof'][key]=value;stale_bads.append(bad)\n        bad=deepcopy(stale_correction);del bad['correctionStaleReadbackDiscard']['proof'][key];stale_bads.append(bad)\n    for key in CORRECTION_STALE_READBACK_FLAGS:\n        for value in (False,1,None):\n            bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard'][key]=value;stale_bads.append(bad)\n        bad=deepcopy(stale_correction);del bad['correctionStaleReadbackDiscard'][key];stale_bads.append(bad)\n    for key,value in [('mode','INITIAL_INVALID_501_POST_ACTION'),('discardAt','ARMED'),('discardAt','FINAL'),\n        ('discardAt','FOCUS'),('discardAt',None),('priorReadyStage','FOCUS'),('priorReadyStage','FINAL'),('priorReadyStage',None),\n        ('proof',{}),('proof',None),('discardElapsedMs',-1),('discardElapsedMs',True),('discardElapsedMs',100),('discardElapsedMs',5000),\n        ('completedPairElapsedMs',99),('completedPairElapsedMs',5001),('completedPairElapsedMs',True),('unknown',True)]:\n        bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard'][key]=value;stale_bads.append(bad)\n    for key in ('mode','discardAt','priorReadyStage','proof','discardElapsedMs','completedPairElapsedMs'):\n        bad=deepcopy(stale_correction);del bad['correctionStaleReadbackDiscard'][key];stale_bads.append(bad)\n    bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard']['proof']['unknown']=True;stale_bads.append(bad)\n    for key,value in [('readbackNullChildDiscard',readback_null),('readbackPassiveDiscard',readback_passive),\n        ('exact14SourceReadback',False),('oneActualSetText',False),('noAdditionalNavigation',False),('readbackElapsedMs',5001)]:\n        bad=deepcopy(stale_correction);bad[key]=value;stale_bads.append(bad)\n    for value in (None,[],{},[stale_receipt,stale_receipt]):\n        bad=deepcopy(stale_correction);bad['correctionStaleReadbackDiscard']=value;stale_bads.append(bad)\n    for bad in stale_bads:\n        try:verify_local_invalid_load_input(bad,drag,correction=True)\n        except (AssertionError,KeyError,TypeError):tests+=1\n        else:raise AssertionError('Correction stale readback accepted without exact sole text mismatch and completed pair')\n    wrong_stale_initial={**deepcopy(invalid),'correctionStaleReadbackDiscard':stale_receipt}\n    try:verify_local_invalid_load_input(wrong_stale_initial,drag)\n    except (AssertionError,KeyError,TypeError):tests+=1\n    else:raise AssertionError('Correction stale readback discard accepted for initial501')\n    bad_correction=deepcopy(correction)\n    wrong_passive_correction=deepcopy(correction);wrong_passive_correction['readbackPassiveDiscard']=readback_passive",
    1
  ]
]
correction_stale_actual_s=s
correction_stale_actual_v=v
for old,new,count in reversed(CORRECTION_STALE_SOURCE_PROJECTION):
    check(s.count(new)==count)
    s=s.replace(new,old)
for old,new,count in reversed(CORRECTION_STALE_VALIDATOR_PROJECTION):
    check(v.count(new)==count)
    v=v.replace(new,old)
check(sha256(s.encode()).hexdigest()=='bd46d60473399190bad0b1d1d09bc6393f6b12fef6e3ac8591e9afd72a8cac96')
check(sha256(v.encode()).hexdigest()=='94753b7b71e4c5545065a8bc04ac14f7563364f64e3210f1f163b4077c8b1670')

# Exact same-lane physical second-row cadence and pure margin-only shallow
# mode inverse, preserving every prior source gate.
ROW_CADENCE_PROJECTION=[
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
]
row_cadence_actual=s
for old,new,count in reversed(ROW_CADENCE_PROJECTION):
    check(s.count(new)==count)
    s=s.replace(new,old)
check(sha256(s.encode()).hexdigest()=='9a39de2dd77d5d07cb808c040f376ee978f2034cd984450f8d4750ee5a9407e3')

# Exact post-action passive refresh-only readback inverse, preserving all
# original readback/null-slot, pre-action, physical and Doze gates.
READBACK_PASSIVE_SOURCE_PROJECTION=[
  [
    "    private class ScopedPeripheralScan(val prior:ScopedOwnedInventory?,val allow:Boolean,\n        val focusChains:(()->Map<String,Set<Int>>)?=null,val focusSharedRecoveries:Int=0){",
    "    private class ScopedPeripheralScan(val prior:ScopedOwnedInventory?,val allow:Boolean,\n        val focusChains:(()->Map<String,Set<Int>>)?=null,val focusSharedRecoveries:Int=0,\n        val readback:Boolean=false,val readbackProtected:Set<Int>?=null,val readbackAlreadyDiscarded:Boolean=false){",
    1
  ],
  [
    "    private class ScopedPeripheralMiss(val source:AccessibilityNodeInfo,val receipt:JsonObject):IllegalStateException(\"Known passive peripheral refresh returned false\")",
    "    private class ScopedReadbackPassiveMiss(val priorIndex:Int,val receipt:JsonObject):\n        IllegalStateException(\"Known passive initial501 post-action refresh returned false\")\n    private class ScopedPeripheralMiss(val source:AccessibilityNodeInfo,val receipt:JsonObject):IllegalStateException(\"Known passive peripheral refresh returned false\")",
    1
  ],
  [
    "                fun nonActionParent(node:Node):Boolean{\n                    val r=node.postDragRole?:return false\n                    val allowed=setOf(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS,\n                        AccessibilityNodeInfo.ACTION_SET_SELECTION,AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY,\n                        AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY)\n                    return !node.editable && !node.focused && !node.clickable && !node.actionClick && !node.dismissable && !node.scrollable &&\n                        !r.longClickable && !r.inputFocusable && !r.accessibilityFocused && r.actions.distinct().size==r.actions.size &&\n                        r.actions.all{it in allowed}\n                }\n                scoped.failure=diagnostic(refreshed,same,ownedAfter,known,passive,outside)",
    "                scoped.failure=diagnostic(refreshed,same,ownedAfter,known,passive,outside)",
    1
  ],
  [
    "    private fun samePeripheralRole(before:Node,current:Node):Boolean=peripheralPassiveLeaf(before) && peripheralPassiveLeaf(current) &&\n        dragRole(before,current) && before.postDragRole==current.postDragRole && before.focused==current.focused\n",
    "    private fun samePeripheralRole(before:Node,current:Node):Boolean=peripheralPassiveLeaf(before) && peripheralPassiveLeaf(current) &&\n        dragRole(before,current) && before.postDragRole==current.postDragRole && before.focused==current.focused\n    private fun nonActionParent(node:Node):Boolean{\n        val r=node.postDragRole?:return false\n        val allowed=setOf(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS,\n            AccessibilityNodeInfo.ACTION_SET_SELECTION,AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY,\n            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY)\n        return !node.editable && !node.focused && !node.clickable && !node.actionClick && !node.dismissable && !node.scrollable &&\n            !r.longClickable && !r.inputFocusable && !r.accessibilityFocused && r.actions.distinct().size==r.actions.size &&\n            r.actions.all{it in allowed}\n    }\n",
    1
  ],
  [
    "                    \"independentChildRefreshTrue\" to JsonPrimitive(independentChildRefresh),\"uniqueActualChildIndex\" to JsonPrimitive(uniqueChildIndex),\n                    \"eligibleReadOnlyDiscard\" to JsonPrimitive(eligible))",
    "                    \"independentChildRefreshTrue\" to JsonPrimitive(independentChildRefresh),\"uniqueActualChildIndex\" to JsonPrimitive(uniqueChildIndex),\n                    \"eligibleReadOnlyDiscard\" to JsonPrimitive(eligible)).let{proof->\n                        if(!scoped.readback)proof else proof.with(\"mode\" to str(\"INITIAL_INVALID_501_POST_ACTION\"),\n                            \"priorSixChainProof\" to JsonPrimitive(scoped.readbackProtected!=null),\n                            \"readbackCategory\" to str(when{\n                                !ownedBefore || !ownedAfter->\"FOREIGN_OR_OWNERSHIP_CHANGED\"\n                                refreshed==null->\"REFRESH_UNKNOWN\"\n                                !same || refreshed==true->\"IDENTITY_OR_REFRESH_MISMATCH\"\n                                scoped.readbackAlreadyDiscarded->\"SECOND_DISCARD_FORBIDDEN\"\n                                !known->\"UNKNOWN_PRIOR_SOURCE\"\n                                !passive->\"NOT_KNOWN_PASSIVE_LEAF\"\n                                !outsideCritical || scoped.readbackProtected==null->\"PROTECTED_OR_UNKNOWN_CHAIN\"\n                                !scoped.allow->\"SCOPE_NOT_ELIGIBLE\"\n                                eligible->\"EXACT_PASSIVE_REBOUND\"\n                                else->\"PARENT_CHILD_REPROOF_FAILED\"\n                            }))\n                    }",
    1
  ],
  [
    "                val passive=known && same && ownedAfter && samePeripheralRole(checkNotNull(priorNode).node,dragNode(n,path))\n                val outside=known && index !in checkNotNull(prior).critical && kept.values.none{it.source==n}\n                var reciprocal=false;var currentParentNonAction=false;var independentChildRefresh=false;var uniqueChildIndex=false",
    "                val passive=known && same && ownedAfter && (if(scoped.readback)peripheralPassiveLeaf(checkNotNull(priorNode).node)\n                    else samePeripheralRole(checkNotNull(priorNode).node,dragNode(n,path)))\n                val outside=known && index !in checkNotNull(prior).critical && kept.values.none{it.source==n} &&\n                    (!scoped.readback || scoped.readbackProtected?.let{index !in it}==true)\n                var reciprocal=false;var currentParentNonAction=false;var independentChildRefresh=false;var uniqueChildIndex=false\n                var readbackCount:Int?=null;var readbackIndex:Int?=null",
    1
  ],
  [
    "                    if(priorParent!=null && priorParent.source==parent && nonActionParent(priorParent.node)){",
    "                    if(priorParent!=null && priorParent.source==parent && nonActionParent(priorParent.node) &&\n                        (!scoped.readback || checkNotNull(priorNode).node.path==path && priorParent.node.path==path.dropLast(1))){",
    1
  ],
  [
    "                        if(currentParentNonAction && childCount in 1..2048 && i in 0 until childCount){",
    "                        if(currentParentNonAction && childCount in 1..2048 && i in 0 until childCount &&\n                            (!scoped.readback || priorParent.node.postDragRole?.childCount==childCount && parentNow.postDragRole?.childCount==childCount)){",
    1
  ],
  [
    "                                        if(currentParentNonAction && finalCount in 1..2048 && i in 0 until finalCount){",
    "                                        if(currentParentNonAction && finalCount in 1..2048 && i in 0 until finalCount &&\n                                            (!scoped.readback || finalCount==childCount && lastParent.postDragRole?.childCount==finalCount)){",
    1
  ],
  [
    "                                            uniqueChildIndex=matches==1 && actualIndex==i",
    "                                            uniqueChildIndex=matches==1 && actualIndex==i\n                                            if(scoped.readback && uniqueChildIndex){readbackCount=finalCount;readbackIndex=actualIndex}",
    1
  ],
  [
    "                if(eligible)throw ScopedPeripheralMiss(AccessibilityNodeInfo.obtain(n),receipt)\n                error(\"Retained actual node refresh/identity failed\")",
    "                if(eligible){\n                    if(scoped.readback){\n                        val count=checkNotNull(readbackCount);val childIndex=checkNotNull(readbackIndex)\n                        val elapsed=SystemClock.elapsedRealtime()-(deadline-5000L)\n                        check(!scoped.readbackAlreadyDiscarded && scoped.readbackProtected!=null && index !in scoped.readbackProtected &&\n                            count in 1..2048 && childIndex in 0 until count && path.size in 1..40 && elapsed in 0L until 5000L)\n                        throw ScopedReadbackPassiveMiss(index,obj(\"mode\" to str(\"INITIAL_INVALID_501_POST_ACTION\"),\"providerProof\" to receipt,\n                            \"priorCompletePassiveLeafOutsideAllSixChains\" to JsonPrimitive(true),\"samePriorParentPathIndexCount\" to JsonPrimitive(true),\n                            \"priorInventoryCount\" to JsonPrimitive(checkNotNull(prior).entries.size),\"parentChildCount\" to JsonPrimitive(count),\n                            \"childIndex\" to JsonPrimitive(childIndex),\"depth\" to JsonPrimitive(path.size),\"discardElapsedMs\" to JsonPrimitive(elapsed)))\n                    }\n                    throw ScopedPeripheralMiss(AccessibilityNodeInfo.obtain(n),receipt)\n                }\n                error(\"Retained actual node refresh/identity failed\")",
    1
  ],
  [
    "            var readbackNullChildDiscard:JsonObject?=null\n            var enumerationFailure:JsonObject?=null",
    "            var readbackNullChildDiscard:JsonObject?=null\n            var readbackPassiveDiscard:JsonObject?=null;var readbackPassivePriorIndex:Int?=null\n            var readbackPassiveFailure:JsonObject?=null\n            var readbackPassiveFirstReproved=false;var readbackPassiveFreshReproved=false\n            fun alreadyReadbackDiscarded()=readbackNullChildDiscard!=null || readbackPassiveDiscard!=null\n            var enumerationFailure:JsonObject?=null",
    1
  ],
  [
    "            fun recoverFocusRefresh(miss:ScopedFocusRefreshMiss,deadline:Long,stage:String):Nothing{",
    "            // The missed prior passive source may never be hidden by the\n            // next complete tree. The actual current inventory must contain\n            // its same reciprocal parent/index and stable nonaction role.\n            fun completeReadbackPassiveSource(complete:ScopedOwnedInventory,missedIndex:Int):Int{\n                val prior=checkNotNull(priorInventory);val old=prior.entries[missedIndex]\n                val currentIndex=complete.index(old.source);check(currentIndex>=0 && currentIndex !in complete.critical)\n                val current=complete.entries[currentIndex]\n                val oldParent=prior.entries[checkNotNull(old.parentIndex)]\n                val currentParent=complete.entries[checkNotNull(current.parentIndex)]\n                val count=checkNotNull(oldParent.node.postDragRole).childCount\n                val childIndex=old.node.path.last()\n                check(current.source==old.source && samePeripheralRole(old.node,current.node) && current.node.path==old.node.path &&\n                    currentParent.source==oldParent.source && currentParent.node.path==oldParent.node.path &&\n                    current.node.path.dropLast(1)==currentParent.node.path && nonActionParent(oldParent.node) && nonActionParent(currentParent.node) &&\n                    dragRole(oldParent.node,currentParent.node) && oldParent.node.postDragRole?.actions==currentParent.node.postDragRole?.actions &&\n                    count in 1..2048 && childIndex in 0 until count && currentParent.node.postDragRole?.childCount==count &&\n                    complete.entries.count{it.source==old.source}==1 && complete.entries.count{it.source==oldParent.source}==1)\n                return currentIndex\n            }\n            fun recoverFocusRefresh(miss:ScopedFocusRefreshMiss,deadline:Long,stage:String):Nothing{",
    1
  ],
  [
    "                val eligibleReadback=edit==LocalLoadEdit.INVALID && reading && acted && scopeReady &&\n                    expectedValue==edit.after && stage in setOf(\"READBACK\",\"FRESH_READBACK\") &&\n                    readbackNullChildDiscard==null && readbackAnchor!=null && readbackAnchor==priorReadyKey &&",
    "                val readbackMode=edit==LocalLoadEdit.INVALID && reading && acted && expectedValue==edit.after && stage in setOf(\"READBACK\",\"FRESH_READBACK\")\n                val eligibleReadback=readbackMode && scopeReady && !alreadyReadbackDiscarded() &&\n                    readbackAnchor!=null && readbackAnchor==priorReadyKey &&",
    1
  ],
  [
    "                    check(eligibleReadback && readbackNullChildDiscard==null && SystemClock.elapsedRealtime()<deadline)",
    "                    check(eligibleReadback && !alreadyReadbackDiscarded() && SystemClock.elapsedRealtime()<deadline)",
    1
  ],
  [
    "                val scan=if(!reading)ScopedPeripheralScan(priorInventory,stage in setOf(\"FINAL\",\"ARMED\") && accepted!=null &&\n                    accepted==priorReadyKey && readOnlyRecoveryCount()<3 && finalViewportLock==null,focusRecoveryChains,readOnlyRecoveryCount())else null",
    "                val readbackProtected=if(readbackMode && priorReadbackInventory!=null && priorReadyKey!=null)runCatching{\n                    val chains=focusChains(priorReadbackInventory,checkNotNull(priorReadyKey))\n                    check(chains.keys==setOf(\"root\",\"list\",\"load\",\"loadLabel\",\"reps\",\"repsLabel\"));chains.values.flatten().toSet()\n                }.getOrNull()else null\n                val scan=if(!reading)ScopedPeripheralScan(priorInventory,stage in setOf(\"FINAL\",\"ARMED\") && accepted!=null &&\n                    accepted==priorReadyKey && readOnlyRecoveryCount()<3 && finalViewportLock==null,focusRecoveryChains,readOnlyRecoveryCount())\n                else if(readbackMode)ScopedPeripheralScan(priorReadbackInventory,eligibleReadback && readbackProtected!=null,\n                    readback=true,readbackProtected=readbackProtected,readbackAlreadyDiscarded=alreadyReadbackDiscarded())else null",
    1
  ],
  [
    "                    val enumeration=try{freshDragTree(kept,window,deadline,imeAllowed=true,labelKind=\"load\",labelField=key,peripheralScan=scan)}\n                    catch(miss:ScopedPeripheralMiss){recoverPeripheral(miss,deadline,stage)}",
    "                    val enumeration=try{freshDragTree(kept,window,deadline,imeAllowed=true,labelKind=\"load\",labelField=key,peripheralScan=scan)}\n                    catch(miss:ScopedReadbackPassiveMiss){\n                        check(readbackMode && eligibleReadback && readbackProtected!=null && miss.priorIndex !in readbackProtected &&\n                            !alreadyReadbackDiscarded() && SystemClock.elapsedRealtime()<deadline)\n                        // The failed complete-tree construction recycled all\n                        // partial identities. The enclosing finally releases\n                        // the direct map too: no partial result can be used.\n                        readbackPassivePriorIndex=miss.priorIndex\n                        readbackPassiveDiscard=miss.receipt.with(\"discardAt\" to str(stage),\"priorCompleteReadyKeyExact\" to JsonPrimitive(true),\n                            \"sameBoundNativeDualImeAndEditedScope\" to JsonPrimitive(true),\"entirePartialReadDiscarded\" to JsonPrimitive(true))\n                        return null\n                    }\n                    catch(miss:ScopedPeripheralMiss){recoverPeripheral(miss,deadline,stage)}",
    1
  ],
  [
    "                    actualLabelCopy=enumeration.repsChildLabel;val t=enumeration.tree\n                    val own=t.windows.singleOrNull{it.id==window}",
    "                    actualLabelCopy=enumeration.repsChildLabel;val t=enumeration.tree\n                    val recoveredReadbackIndex=if(readbackMode && readbackPassivePriorIndex!=null)\n                        completeReadbackPassiveSource(checkNotNull(scan?.next),checkNotNull(readbackPassivePriorIndex))else null\n                    val own=t.windows.singleOrNull{it.id==window}",
    1
  ],
  [
    "                    if(scan!=null){\n                        finalViewportLock?.let{lock->",
    "                    if(recoveredReadbackIndex!=null){\n                        val complete=checkNotNull(scan?.next)\n                        val chains=focusChains(complete,readyKey)\n                        check(chains.keys==setOf(\"root\",\"list\",\"load\",\"loadLabel\",\"reps\",\"repsLabel\") &&\n                            chains.values.none{recoveredReadbackIndex in it})\n                        if(stage==\"READBACK\")readbackPassiveFirstReproved=true\n                        else{check(stage==\"FRESH_READBACK\");readbackPassiveFreshReproved=true}\n                    }\n                    if(scan!=null && !reading){\n                        finalViewportLock?.let{lock->",
    1
  ],
  [
    "                    if(scan?.failure!=null)enumerationFailure=scan.failure\n                    if(scan?.focusFailure!=null)focusRefreshFailure=scan.focusFailure",
    "                    if(scan?.failure!=null){\n                        if(scan.readback)readbackPassiveFailure=scan.failure else enumerationFailure=scan.failure\n                    }\n                    if(scan?.focusFailure!=null)focusRefreshFailure=scan.focusFailure",
    1
  ],
  [
    "                waitReal{\n                    val first=observe(edit.after,true,rbDeadline,\"READBACK\")",
    "                waitReal{\n                    readbackPassiveFirstReproved=false;readbackPassiveFreshReproved=false\n                    val first=observe(edit.after,true,rbDeadline,\"READBACK\")",
    1
  ],
  [
    "                        if(fresh!=null && fresh==first && fresh.imeWindow==checkNotNull(accepted).imeWindow){\n                            finalRead=fresh;readbackHigher=lastHigher;true",
    "                        if(fresh!=null && fresh==first && fresh.imeWindow==checkNotNull(accepted).imeWindow){\n                            check(readbackPassiveDiscard==null || readbackPassiveFirstReproved && readbackPassiveFreshReproved)\n                            finalRead=fresh;readbackHigher=lastHigher;true",
    1
  ],
  [
    "                record(edit.stage+\"-input-verified\",edit.inputReceipt to completeReadbackReceipt)",
    "                val completePassiveReceipt=readbackPassiveDiscard?.let{receipt->\n                    check(edit==LocalLoadEdit.INVALID && acted && readbackNullChildDiscard==null && readbackPassivePriorIndex!=null && finalRead==read &&\n                        readbackPassiveFirstReproved && readbackPassiveFreshReproved &&\n                        readbackElapsed>(receipt[\"discardElapsedMs\"]?.jsonPrimitive?.longOrNull?:5000L) && readbackElapsed<=5000L)\n                    completeReadbackReceipt.with(\"readbackPassiveDiscard\" to receipt.with(\n                        \"oneDiscardOnly\" to JsonPrimitive(true),\"noAdditionalInputOrNavigation\" to JsonPrimitive(true),\n                        \"completeReadbackSamePassiveSourceParentAndChains\" to JsonPrimitive(true),\n                        \"completeFreshReadbackSamePassiveSourceParentAndChains\" to JsonPrimitive(true),\n                        \"completeEqualReadbackPair\" to JsonPrimitive(true),\"finalExactEditedScope\" to JsonPrimitive(true),\n                        \"completedPairElapsedMs\" to JsonPrimitive(readbackElapsed)))\n                }?:completeReadbackReceipt\n                record(edit.stage+\"-input-verified\",edit.inputReceipt to completePassiveReceipt)",
    1
  ],
  [
    "                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to readbackFailure)}",
    "                    val passiveFailure=if(readbackPassiveFailure!=null || readbackPassiveDiscard!=null)readbackFailure.with(\n                        \"readbackPassiveFailure\" to (readbackPassiveFailure?:JsonNull),\"readbackPassiveDiscardDiagnostic\" to (readbackPassiveDiscard?:JsonNull))else readbackFailure\n                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to passiveFailure)}",
    1
  ]
]
READBACK_PASSIVE_VALIDATOR_PROJECTION=[
  [
    "def verify_local_invalid_load_input(m,reveal,correction=False):",
    "READBACK_PASSIVE_FLAGS=frozenset({'priorCompletePassiveLeafOutsideAllSixChains','samePriorParentPathIndexCount','priorCompleteReadyKeyExact',\n    'sameBoundNativeDualImeAndEditedScope','entirePartialReadDiscarded','oneDiscardOnly','noAdditionalInputOrNavigation',\n    'completeReadbackSamePassiveSourceParentAndChains','completeFreshReadbackSamePassiveSourceParentAndChains',\n    'completeEqualReadbackPair','finalExactEditedScope'})\nREADBACK_PASSIVE_PROVIDER_FLAGS=frozenset({'ownedBefore','sameActualSource','ownedAfter','knownPriorSource','sameKnownPassiveLeafRole',\n    'outsidePriorCriticalChains','freshParentReciprocalChild','currentParentNonAction','independentChildRefreshTrue',\n    'uniqueActualChildIndex','eligibleReadOnlyDiscard','priorSixChainProof'})\n\ndef verify_readback_passive(m,readback_elapsed):\n    numbers={'priorInventoryCount','parentChildCount','childIndex','depth','discardElapsedMs','completedPairElapsedMs'}\n    assert type(m) is dict and set(m)==READBACK_PASSIVE_FLAGS|numbers|{'mode','discardAt','providerProof'}\n    assert all(m[k] is True for k in READBACK_PASSIVE_FLAGS) and all(type(m[k]) is int for k in numbers)\n    assert m['mode']=='INITIAL_INVALID_501_POST_ACTION' and m['discardAt'] in ('READBACK','FRESH_READBACK')\n    assert 2<=m['priorInventoryCount']<=256 and 1<=m['parentChildCount']<=2048 and 0<=m['childIndex']<m['parentChildCount']\n    assert 1<=m['depth']<=40 and 0<=m['discardElapsedMs']<m['completedPairElapsedMs']==readback_elapsed<=5000\n    p=m['providerProof'];assert type(p) is dict and set(p)==READBACK_PASSIVE_PROVIDER_FLAGS|{'depth','refreshReturned','mode','readbackCategory'}\n    assert all(p[k] is True for k in READBACK_PASSIVE_PROVIDER_FLAGS) and p['refreshReturned'] is False\n    assert p['mode']==m['mode'] and p['readbackCategory']=='EXACT_PASSIVE_REBOUND' and type(p['depth']) is int and p['depth']==m['depth']\n\ndef verify_local_invalid_load_input(m,reveal,correction=False):",
    1
  ],
  [
    "    if readback_discard_used:fields.add('readbackNullChildDiscard')\n    assert type(m) is dict",
    "    if readback_discard_used:fields.add('readbackNullChildDiscard')\n    readback_passive_used=not correction and 'readbackPassiveDiscard' in m\n    if readback_passive_used:fields.add('readbackPassiveDiscard')\n    assert not (readback_discard_used and readback_passive_used)\n    assert type(m) is dict",
    1
  ],
  [
    "    if readback_discard_used:verify_readback_null_child(m['readbackNullChildDiscard'],m['readbackElapsedMs'])\n    verify_higher_region",
    "    if readback_discard_used:verify_readback_null_child(m['readbackNullChildDiscard'],m['readbackElapsedMs'])\n    if readback_passive_used:verify_readback_passive(m['readbackPassiveDiscard'],m['readbackElapsedMs'])\n    verify_higher_region",
    1
  ],
  [
    "    refresh_flags={'entireIncompleteEnumerationDiscarded','sameCriticalRetainedRootListLoad','sameActualAppRoot',",
    "    # Post-action actual passive rebound and two independently complete\n    # exact readback scans; one shared discard budget with direct-null.\n    readback_passive={**dict.fromkeys(READBACK_PASSIVE_FLAGS,True),'mode':'INITIAL_INVALID_501_POST_ACTION','discardAt':'READBACK',\n        'priorInventoryCount':32,'parentChildCount':4,'childIndex':2,'depth':7,'discardElapsedMs':10,'completedPairElapsedMs':100,\n        'providerProof':{**dict.fromkeys(READBACK_PASSIVE_PROVIDER_FLAGS,True),'depth':7,'refreshReturned':False,\n            'mode':'INITIAL_INVALID_501_POST_ACTION','readbackCategory':'EXACT_PASSIVE_REBOUND'}}\n    passive_readback=deepcopy(invalid);passive_readback['readbackPassiveDiscard']=readback_passive\n    verify_local_invalid_load_input(passive_readback,drag);tests+=1\n    fresh_passive=deepcopy(passive_readback);fresh_passive['readbackPassiveDiscard']['discardAt']='FRESH_READBACK'\n    verify_local_invalid_load_input(fresh_passive,drag);tests+=1\n    passive_readback_bads=[]\n    for key in READBACK_PASSIVE_FLAGS:\n        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard'][key]=False;passive_readback_bads.append(bad)\n        bad=deepcopy(passive_readback);del bad['readbackPassiveDiscard'][key];passive_readback_bads.append(bad)\n    for key in READBACK_PASSIVE_PROVIDER_FLAGS:\n        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard']['providerProof'][key]=False;passive_readback_bads.append(bad)\n    for key,value in [('mode','CORRECTION_501_TO_14'),('discardAt','FOCUS'),('discardAt','ARMED'),('priorInventoryCount',257),\n        ('parentChildCount',0),('parentChildCount',2049),('childIndex',-1),('childIndex',4),('depth',0),('depth',41),\n        ('discardElapsedMs',100),('completedPairElapsedMs',101),('completedPairElapsedMs',5001),('unexpected',True)]:\n        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard'][key]=value;passive_readback_bads.append(bad)\n    for key,value in [('refreshReturned',True),('refreshReturned',None),('depth',8),('mode','OTHER'),('readbackCategory','UNKNOWN_PRIOR_SOURCE'),\n        ('readbackCategory','SECOND_DISCARD_FORBIDDEN'),('readbackCategory','PROTECTED_OR_UNKNOWN_CHAIN'),('readbackCategory','FOREIGN_OR_OWNERSHIP_CHANGED'),\n        ('readbackCategory','IDENTITY_OR_REFRESH_MISMATCH'),('readbackCategory','PARENT_CHILD_REPROOF_FAILED')]:\n        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard']['providerProof'][key]=value;passive_readback_bads.append(bad)\n    for value in (None,[],[readback_passive,readback_passive]):\n        bad=deepcopy(passive_readback);bad['readbackPassiveDiscard']=value;passive_readback_bads.append(bad)\n    mixed=deepcopy(passive_readback);mixed['readbackNullChildDiscard']=readback_null;passive_readback_bads.append(mixed)\n    for bad in passive_readback_bads:\n        try:verify_local_invalid_load_input(bad,drag)\n        except (AssertionError,KeyError,TypeError):tests+=1\n        else:raise AssertionError('Unknown, protected, repeated or unproved post-action passive readback accepted')\n    refresh_flags={'entireIncompleteEnumerationDiscarded','sameCriticalRetainedRootListLoad','sameActualAppRoot',",
    1
  ],
  [
    "    wrong_readback_correction=deepcopy(correction);wrong_readback_correction['readbackNullChildDiscard']=readback_null",
    "    wrong_passive_correction=deepcopy(correction);wrong_passive_correction['readbackPassiveDiscard']=readback_passive\n    try:verify_local_invalid_load_input(wrong_passive_correction,drag,correction=True)\n    except (AssertionError,KeyError,TypeError):tests+=1\n    else:raise AssertionError('Initial501 passive readback discard accepted for correction input')\n    wrong_readback_correction=deepcopy(correction);wrong_readback_correction['readbackNullChildDiscard']=readback_null",
    1
  ]
]
readback_passive_actual_s=s
readback_passive_actual_v=v
for old,new,count in reversed(READBACK_PASSIVE_SOURCE_PROJECTION):
    check(s.count(new)==count)
    s=s.replace(new,old)
check(sha256(s.encode()).hexdigest()=='d332e8096c6d4a55b4e8f527fb95978a3f5d6d763c21df48b83efcfc5965d494')
for old,new,count in reversed(READBACK_PASSIVE_VALIDATOR_PROJECTION):
    check(v.count(new)==count)
    v=v.replace(new,old)
check(sha256(v.encode()).hexdigest()=='20274b005ec76e06d06352f02b4adc870ed1c6e5efc5b159189f523098909dc4')

# Closed local physical second-row shallow clip correction; preserve every
# previous source gate and the entire exact prior Kotlin source.
ROW_SHALLOW_LEGACY="                val deficit=maxOf(action.bottom,label.bottom)-(list.bottom-rowMargin)\n                return deficit.takeIf{it in 1..kotlin.math.ceil(16*density.toDouble()).toInt()}"
ROW_SHALLOW_LOCAL="                val deficit=maxOf(action.bottom,label.bottom)-(list.bottom-rowMargin)\n                val shallowLimit=kotlin.math.ceil(16*density.toDouble()).toInt()\n                // The exact local physical second-row clip and the required\n                // clearance are distinct: 14dp clipped + the existing 4dp\n                // row margin is 18dp, still a shallow actual clip. Only this\n                // route uses the expanded clearance budget; all old shallow\n                // cases retain their exact prior admission.\n                val localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault &&\n                    expectedRow==1 && app.packageName==\"es.codeoverdose.gym.timerqa\" &&\n                    InstrumentationRegistry.getArguments().getString(\"gymLocalTimerQa\")==\"demo-gym-sync-local-only\"\n                val actualClip=action.bottom-list.bottom\n                return deficit.takeIf{it in 1..shallowLimit || localSecondPhysical && actualClip in 1..shallowLimit &&\n                    it==actualClip+rowMargin && it in 1..(shallowLimit+rowMargin)}"
check(s.count(ROW_SHALLOW_LOCAL)==1)
s=s.replace(ROW_SHALLOW_LOCAL,ROW_SHALLOW_LEGACY)
check(sha256(s.encode()).hexdigest()=='24e1b09361013b910466426b47487c7ff9243836dd4c7760200612d85ee8901a')

# Exact physical-first-only reuse inverse: preserve the entire prior source.
PHYSICAL_FIRST_SOURCE_PROJECTION = [
  [
    "    private data class LocalOrdinaryTypedOrigin(val native:LocalActivityImeRoot,val window:AndroidWindow,\n        val rootSource:AccessibilityNodeInfo,val fieldSource:AccessibilityNodeInfo,val before:JsonObject,\n        val edited:JsonObject,val expected:RestState,val defaultDuration:Long){\n        fun recycle(){fieldSource.recycle();rootSource.recycle()}\n    }",
    "    private data class PhysicalFirstTypedBinding(val auth:OwnerScope,val listSource:AccessibilityNodeInfo,\n        val navigationBefore:Int,val physicalBefore:Int)\n    private data class LocalOrdinaryTypedOrigin(val native:LocalActivityImeRoot,val window:AndroidWindow,\n        val rootSource:AccessibilityNodeInfo,val fieldSource:AccessibilityNodeInfo,val before:JsonObject,\n        val edited:JsonObject,val expected:RestState,val defaultDuration:Long,val physicalFirst:PhysicalFirstTypedBinding?=null){\n        fun recycle(){physicalFirst?.listSource?.recycle();fieldSource.recycle();rootSource.recycle()}\n    }",
    1
  ],
  [
    "            fun actualField(t:Tree,field:FocusedWorkoutField):ActualField{\n                val root=appRoot(true,workoutWindow);val chain=mutableListOf(root)\n                try{\n                    refreshedDragNode(root,workoutWindow,deadline)\n                    val rootRect=Rect();root.getBoundsInScreen(rootRect)\n                    check(root==origin.rootSource && rootRect==t.rootBounds)\n                    for(i in field.parent.path){\n                        val parent=chain.last()\n                        check(i in 0 until parent.childCount)\n                        val child=checkNotNull(parent.getChild(i));chain+=child\n                        refreshedDragNode(child,workoutWindow,deadline)\n                        val back=checkNotNull(child.parent)\n                        try{check(back==parent && ownedDragNode(back,workoutWindow))}finally{back.recycle()}\n                    }\n                    val node=chain.last()\n                    val current=dragNode(node,field.parent.path)\n                    val source=node==origin.fieldSource && current.path==input.pre.path && current.rect==input.pre.rect\n                    val role=dragExact(current,field.parent) && current.rect==field.parent.rect && current.text==value &&\n                        current.editable && current.enabled && current.visible && current.clickable && current.actionClick\n                    val exactLabel=if(field.direct)current.desc==input.key.literal else {\n                        val label=checkNotNull(node.getChild(field.label.path.last()))\n                        try{\n                            refreshedDragNode(label,workoutWindow,deadline)\n                            val parent=checkNotNull(label.parent)\n                            try{check(parent==node && ownedDragNode(parent,workoutWindow))}finally{parent.recycle()}\n                            val actual=dragNode(label,field.label.path)\n                            dragExact(actual,field.label) && actual.rect==current.rect &&\n                                passiveDragLabel(actual,input.key.literal)\n                        }finally{label.recycle()}\n                    }\n                    val focus=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)\n                    try{\n                        if(focus==null)return ActualField(source,role && exactLabel,false,!current.focused)\n                        refreshedDragNode(focus,workoutWindow,deadline)\n                        val same=focus==node && focus==origin.fieldSource && current.focused && focus.isFocused &&\n                            focus.isEditable && focus.isEnabled && focus.isVisibleToUser && focus.text?.toString()==value &&\n                            focus.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}\n                        return ActualField(source,role && exactLabel,same,false)\n                    }finally{focus?.recycle()}\n                }finally{chain.asReversed().forEach{it.recycle()}}\n            }\n",
    "            fun actualField(t:Tree,field:FocusedWorkoutField)=actualOrdinaryTypedField(t,field,origin,input.pre,input.key,value,deadline)\n",
    1
  ],
  [
    "            data class ActualField(val sameSource:Boolean,val exactRoleAndLabel:Boolean,val sameFocus:Boolean,val noFocus:Boolean)\n            data class QuietKey",
    "            data class QuietKey",
    1
  ],
  [
    "    private fun setFocusedText(target:Node,value:String,windowId:Int,workout:FocusedWorkoutField?=null,",
    "    private fun physicalFirstEditableRole(n:Node):Boolean{\n        val role=n.postDragRole?:return false\n        return n.visible && n.enabled && n.editable && n.clickable && n.actionClick && !n.scrollable && !n.dismissable &&\n            role.actions.contains(AccessibilityNodeInfo.ACTION_SET_TEXT) && role.actions.none{it in setOf(\n                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,\n                android.R.id.accessibilityActionScrollUp,android.R.id.accessibilityActionScrollDown,\n                android.R.id.accessibilityActionScrollLeft,android.R.id.accessibilityActionScrollRight,AccessibilityNodeInfo.ACTION_DISMISS)}\n    }\n    private data class OrdinaryActualField(val sameSource:Boolean,val exactRoleAndLabel:Boolean,val sameFocus:Boolean,val noFocus:Boolean)\n    private fun actualOrdinaryTypedField(t:Tree,field:FocusedWorkoutField,origin:LocalOrdinaryTypedOrigin,\n        pre:FieldTapTarget,key:LocalWorkoutField,value:String,deadline:Long):OrdinaryActualField{\n        val workoutWindow=pre.windowId\n        val root=appRoot(true,workoutWindow);val chain=mutableListOf(root)\n        try{\n            refreshedDragNode(root,workoutWindow,deadline)\n            val rootRect=Rect();root.getBoundsInScreen(rootRect)\n            check(root==origin.rootSource && rootRect==t.rootBounds)\n            for(i in field.parent.path){\n                val parent=chain.last()\n                check(i in 0 until parent.childCount)\n                val child=checkNotNull(parent.getChild(i));chain+=child\n                refreshedDragNode(child,workoutWindow,deadline)\n                val back=checkNotNull(child.parent)\n                try{check(back==parent && ownedDragNode(back,workoutWindow))}finally{back.recycle()}\n            }\n            val node=chain.last()\n            val current=dragNode(node,field.parent.path)\n            val physical=origin.physicalFirst\n            val exactList=if(physical==null)true else {\n                val list=t.listNode();val actual=chain.getOrNull(list.path.size)\n                actual!=null && actual==physical.listSource && field.parent.path.take(list.path.size)==list.path && dragNode(actual,list.path)==list\n            }\n            val source=node==origin.fieldSource && current.path==pre.path && current.rect==pre.rect && exactList\n            val role=dragExact(current,field.parent) && current.rect==field.parent.rect && current.text==value &&\n                current.editable && current.enabled && current.visible && current.clickable && current.actionClick &&\n                (physical==null || physicalFirstEditableRole(current))\n            val exactLabel=if(field.direct)current.desc==key.literal else {\n                val label=checkNotNull(node.getChild(field.label.path.last()))\n                try{\n                    refreshedDragNode(label,workoutWindow,deadline)\n                    val parent=checkNotNull(label.parent)\n                    try{check(parent==node && ownedDragNode(parent,workoutWindow))}finally{parent.recycle()}\n                    val actual=dragNode(label,field.label.path)\n                    dragExact(actual,field.label) && actual.rect==current.rect &&\n                        passiveDragLabel(actual,key.literal)\n                }finally{label.recycle()}\n            }\n            val focus=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)\n            try{\n                if(focus==null)return OrdinaryActualField(source,role && exactLabel,false,!current.focused)\n                refreshedDragNode(focus,workoutWindow,deadline)\n                val same=focus==node && focus==origin.fieldSource && current.focused && focus.isFocused &&\n                    focus.isEditable && focus.isEnabled && focus.isVisibleToUser && focus.text?.toString()==value &&\n                    focus.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}\n                return OrdinaryActualField(source,role && exactLabel,same,false)\n            }finally{focus?.recycle()}\n        }finally{chain.asReversed().forEach{it.recycle()}}\n    }\n    private fun setFocusedText(target:Node,value:String,windowId:Int,workout:FocusedWorkoutField?=null,",
    1
  ],
  [
    "            scopedPhysicalArm:((Long)->Unit)?=null){\n            val correctionSelector=predicate as? ExactCorrectionLoad",
    "            scopedPhysicalArm:((Long)->Unit)?=null,physicalFirstLoad:Boolean=false){\n            if(physicalFirstLoad)check(BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !focusedDefault && !normalProbe &&\n                fieldTapTrace!=null && workoutField==null && !modal && !homeDiagnostic && listTarget && minSize)\n            val correctionSelector=predicate as? ExactCorrectionLoad",
    1
  ],
  [
    "            val first=(if(correctionSelector!=null)tree(postDragRoles=true)else tree()).also{lastTapTree=it}",
    "            val first=(if(correctionSelector!=null || physicalFirstLoad)tree(postDragRoles=true)else tree()).also{lastTapTree=it}",
    1
  ],
  [
    "            val last=(if(correctionSelector!=null)tree(postDragRoles=true)else tree()).also{lastTapTree=it}",
    "            val last=(if(correctionSelector!=null || physicalFirstLoad)tree(postDragRoles=true)else tree()).also{lastTapTree=it}",
    1
  ],
  [
    "            if(homeDiagnostic || predicate is ExactButton){\n                check(firstResolved",
    "            if(physicalFirstLoad)check(target.path==n.path && first.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,target) &&\n                last.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,n))\n            if(homeDiagnostic || predicate is ExactButton){\n                check(firstResolved",
    1
  ],
  [
    "            if(workoutField!=null)checkNotNull(fieldTapTrace).invoke(last,n)\n            else if(fieldTapTrace!=null)runCatching{fieldTapTrace(last,n)}",
    "            if(workoutField!=null || physicalFirstLoad)checkNotNull(fieldTapTrace).invoke(last,n)\n            else if(fieldTapTrace!=null)runCatching{fieldTapTrace(last,n)}",
    1
  ],
  [
    "            workoutField:LocalWorkoutField?=null,invalidHandoff:LocalInvalidLoadHandoff?=null,correction:LocalCorrectionOrigin?=null):VerifiedWorkoutInput? {\n            check(workoutField==null || accessibilityNavigation && !modal)",
    "            workoutField:LocalWorkoutField?=null,invalidHandoff:LocalInvalidLoadHandoff?=null,correction:LocalCorrectionOrigin?=null,\n            physicalFirstExpected:RestState?=null):VerifiedWorkoutInput? {\n            val physicalFirst=physicalFirstExpected!=null\n            check(!physicalFirst || BuildConfig.LOCAL_TIMER_QA && tracePhysicalThirdLoad && !accessibilityNavigation && !normalProbe && !focusedDefault &&\n                app.packageName==\"es.codeoverdose.gym.timerqa\" && InstrumentationRegistry.getArguments().getString(\"gymLocalTimerQa\")==\"demo-gym-sync-local-only\" &&\n                physicalFirstExpected?.let{it.owner==uid && it.capture==capture && it.exercise==0 && it.set==1 && it.duration==12L && it.running}==true)\n            check(workoutField==null || accessibilityNavigation && !modal)",
    1
  ],
  [
    "            val physicalStarted=if(scopedLoad)SystemClock.elapsedRealtime() else 0L\n            val physicalDeadline=if(scopedLoad)physicalStarted+5000L else 0L",
    "            val physicalStarted=if(scopedLoad || physicalFirst)SystemClock.elapsedRealtime() else 0L\n            val physicalDeadline=if(scopedLoad || physicalFirst)physicalStarted+5000L else 0L",
    1
  ],
  [
    "            val physicalScopeBefore=if(tracePhysicalThirdLoad)physicalFocusScope()else null\n            var tap:FieldTapTarget?=null\n            var admitted:FocusedWorkoutField?=null\n            try{\n            click(predicate,modal=modal,listTarget=!modal,workoutField=workoutField,\n                postPhysicalTap=if(scopedLoad) ({",
    "            val physicalScopeBefore=if(tracePhysicalThirdLoad)physicalFocusScope()else null\n            data class PhysicalFirstPreTap(val auth:OwnerScope,val draft:JsonObject,val expected:RestState,val native:LocalActivityImeRoot,\n                val window:AndroidWindow,val sources:Map<String,RetainedDragSource>,val navigationBefore:Int,val physicalBefore:Int){\n                fun recycle(){sources.values.forEach{it.source.recycle()}}\n            }\n            data class PhysicalFirstFocusAdmission(val field:FocusedWorkoutField,val ime:LocalImeWindow,val geometry:JsonObject)\n            var physicalHand:PhysicalFirstPreTap?=null\n            var physicalFocusDeadline:Long?=null\n            var physicalFocusAdmission:PhysicalFirstFocusAdmission?=null\n            var physicalArmedGeometry:JsonObject?=null\n            var physicalArmedLabelMode:String?=null\n            var physicalArmedPassiveActions:JsonObject?=null\n            // Values from an already admitted same-tree/native/IME sample;\n            // this helper performs no provider read or action.\n            fun physicalShownGeometry(t:Tree,native:LocalActivityImeRoot,own:Window,keyboard:Window,field:FocusedWorkoutField,elapsed:Long)=obj(\n                \"rootBounds\" to bounds(t.rootBounds),\"nativeBounds\" to bounds(native.bounds),\"ownBounds\" to bounds(own.rect),\n                \"listBounds\" to bounds(t.listViewport()),\"fieldBounds\" to bounds(field.parent.rect),\"labelBounds\" to bounds(field.label.rect),\n                \"imeBounds\" to bounds(keyboard.rect),\"elapsedMs\" to JsonPrimitive(elapsed),\"bothImeShown\" to JsonPrimitive(true),\n                \"sameBoundNative\" to JsonPrimitive(true),\"uniqueOwnedImeAndWindow\" to JsonPrimitive(true),\"higherClear\" to JsonPrimitive(true))\n            var tap:FieldTapTarget?=null\n            var admitted:FocusedWorkoutField?=null\n            try{\n            try{\n            click(predicate,modal=modal,listTarget=!modal,workoutField=workoutField,physicalFirstLoad=physicalFirst,\n                postPhysicalTap=if(scopedLoad || physicalFirst) ({",
    1
  ],
  [
    "                    if(correction!=null){\n                        check(correctionHand==null)",
    "                    if(physicalFirst){\n                        check(physicalHand==null && tree.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,node) && physicalFirstEditableRole(node))\n                        val expected=checkNotNull(physicalFirstExpected)\n                        val auth=app.auth.scope();val before=draft();val native=checkNotNull(localActivityImeRoot(originalWindow))\n                        val nativeWindow=onMain{a,_->check(a.window.decorView===native.decor && native.decor.windowToken===native.token);a.window}\n                        val list=tree.listNode();val own=tree.windows.single{it.id==originalWindow}\n                        fun exactPreScope():Boolean{\n                            val rows=before[\"exercises\"]?.jsonArray?.singleOrNull()?.jsonObject?.get(\"sets\")?.jsonArray\n                            return app.auth.scope()==auth && auth.uid==uid && app.database.draft(uid)==before && rows?.size==3 &&\n                                before[\"userId\"]==str(uid) && before[\"captureId\"]==str(capture) && before[\"routineId\"]==str(routine) &&\n                                before[\"submitted\"]==JsonPrimitive(false) && app.database.pending(uid).isEmpty() &&\n                                app.database.setting(uid,\"rest.default.duration\")==\"12\" && app.timer.state()?.let{focusedTimeline(it,expected)}==true &&\n                                onMain{a,vm->a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus() && a.window===nativeWindow &&\n                                    a.window.decorView===native.decor && native.decor.windowToken===native.token && vm.editors.screen.value==\"session\" &&\n                                    vm.state.account?.uid==uid && vm.state.ownerGeneration==auth.generation && vm.state.draft==before &&\n                                    !vm.state.busy && vm.state.restDefaultDuration==12L && vm.state.rest?.let{focusedTimeline(it,expected)}==true}\n                        }\n                        check(exactPreScope() && native.ime==false && localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} &&\n                            own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&\n                            tree.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                            contained(tree.rootBounds,native.bounds) && contained(tree.rootBounds,own.rect) && contained(list.rect,tree.rootBounds) &&\n                            contained(node.rect,list.rect) && tree.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,node.rect)} &&\n                            tree.nodes.none{it.visible && it.dismissable && node.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,node.rect)})\n                        checkTarget(tree,node,minSize=true,listTarget=true)\n                        val nav=accessibilityActionCount;val reveals=physicalRevealCount\n                        val sources=retainDragSources(tree,linkedMapOf(\"root\" to tree.nodes.single{it.path.isEmpty()},\"list\" to list,\"load\" to node),physicalDeadline)\n                        try{\n                            check(exactPreScope() && nav==accessibilityActionCount && reveals==physicalRevealCount &&\n                                ordinaryDragSourceAgrees(tree,node,sources,physicalDeadline))\n                            val lastWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)\n                                Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}\n                            check(lastWindows.singleOrNull{it.id==own.id}==own && lastWindows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                                lastWindows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,node.rect)} &&\n                                localActivityImeRoot(originalWindow)?.let{it.ime==false && it.bounds==native.bounds &&\n                                    LocalModalAdmission.sameNative(native.decor,native.token,it.decor,it.token)}==true &&\n                                localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} && SystemClock.elapsedRealtime()<physicalDeadline)\n                            physicalHand=PhysicalFirstPreTap(auth,before,expected,native,nativeWindow,sources,nav,reveals)\n                        }catch(e:Throwable){sources.values.forEach{it.source.recycle()};throw e}\n                    }\n                    if(correction!=null){\n                        check(correctionHand==null)",
    1
  ],
  [
    "                        }.onFailure{diagnosticErrors++}\n                        actualReady\n                    }\n                    passed=true\n                }finally{\n                    observeFieldRoot=priorObserve;fieldRootReceipt=priorRootReceipt",
    "                        }.onFailure{diagnosticErrors++}\n                        if(physicalFirst){\n                            // A settled editable/label can precede the real\n                            // keyboard. Do not exit this existing wait until\n                            // both actual IME signals and this same tree agree.\n                            val coherent=runCatching{\n                                val snapshot=checkNotNull(observed);val hand=checkNotNull(physicalHand)\n                                val field=checkNotNull(snapshot.focusedWorkoutField(LocalWorkoutField.THIRD_LOAD,checkNotNull(tap)))\n                                val native=checkNotNull(localActivityImeRoot(originalWindow));val ime=localImeWindow()\n                                val own=snapshot.windows.single{it.id==originalWindow}\n                                val keyboard=snapshot.windows.single{it.id==ime.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}\n                                val list=snapshot.listNode()\n                                check(native.ime==true && ime.shown==true && ime.count==1 && ime.windowId!=null && !keyboard.rect.isEmpty &&\n                                    snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}==1 &&\n                                    own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&\n                                    snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                                    LocalModalAdmission.sameNative(hand.native.decor,hand.native.token,native.decor,native.token) && native.windowId==originalWindow &&\n                                    onMain{a,_->a.window===hand.window && a.window.decorView===native.decor && native.decor.windowToken===native.token} &&\n                                    contained(snapshot.rootBounds,native.bounds) && contained(snapshot.rootBounds,own.rect) && contained(list.rect,snapshot.rootBounds) &&\n                                    contained(field.parent.rect,list.rect) && !Rect.intersects(keyboard.rect,field.parent.rect) &&\n                                    snapshot.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,field.parent.rect)})\n                                val elapsed=SystemClock.elapsedRealtime()-started;check(elapsed in 0L until 5000L)\n                                PhysicalFirstFocusAdmission(field,ime,physicalShownGeometry(snapshot,native,own,keyboard,field,elapsed))\n                            }.getOrNull()\n                            admitted=coherent?.field\n                            if(coherent!=null){\n                                physicalFocusAdmission=coherent;strictOriginalPredicate=actualReady;physicalFocusDeadline=started+5000L\n                            }\n                            coherent!=null\n                        }else actualReady\n                    }\n                    if(physicalFirst){strictPassed=true;passed=strictOriginalPredicate}else passed=true\n                }finally{\n                    observeFieldRoot=priorObserve;fieldRootReceipt=priorRootReceipt",
    1
  ],
  [
    "            val t=tree(true,originalWindow)\n            if(workoutField==null){\n                val focused=t.nodes.single{it.visible && it.editable && it.focused && predicate(it)}\n                check(owned(focus=!modal && !imeVisible()))\n                setFocusedText(focused,value,t.windowId)\n                waitReal{runCatching{tree(true,originalWindow).nodes.any{it.visible && it.editable && predicate(it) && it.text==value}}.getOrDefault(false)}\n                return null\n            }\n            val pre=checkNotNull(tap)\n            val focused=checkNotNull(t.focusedWorkoutField(workoutField,pre))\n            check(checkNotNull(admitted).identity()==focused.identity()){\"Exact focused workout field changed before text input\"}\n            check(owned(focus=!modal && !imeVisible()))\n            check(BuildConfig.LOCAL_TIMER_QA && accessibilityNavigation && !focusedDefault && !normalProbe &&\n                ((workoutField==LocalWorkoutField.THIRD_LOAD && value==\"14\") ||\n                    (workoutField==LocalWorkoutField.THIRD_REPS && value==\"10\")))\n            val native=checkNotNull(localActivityImeRoot(originalWindow))\n            val nativeWindow=onMain{a,_->check(a.window.decorView===native.decor && native.decor.windowToken===native.token);a.window}\n            val original=draft()\n            val edited=es.codeoverdose.gym.domain.Capture.editSet(original,0,2,\n                if(workoutField==LocalWorkoutField.THIRD_LOAD)\"weight\" else \"reps\",value)\n            val timeline=checkNotNull(app.timer.state())\n            val defaultDuration=checkNotNull(app.database.setting(uid,\"rest.default.duration\")).toLong()\n            check(timeline.owner==uid && timeline.capture==capture && timeline.running && defaultDuration in setOf(10L,12L) &&\n                original[\"captureId\"]==str(capture) && original[\"userId\"]==str(uid) && original[\"routineId\"]==str(routine) &&\n                original[\"submitted\"]==JsonPrimitive(false))\n            var origin:LocalOrdinaryTypedOrigin?=null\n            var exactBeforeAction=false\n            fun originalTypedScope():Boolean{\n                val auth=app.auth.scope()\n                val rawOwner=auth==accessibilityScope && auth.uid==uid\n                val rawDraft=app.database.draft(uid)==original\n                val queue=app.database.pending(uid).isEmpty()\n                val rawDefault=app.database.setting(uid,\"rest.default.duration\")==defaultDuration.toString()\n                val rawTimeline=app.timer.state()?.let{focusedTimeline(it,timeline)}==true\n                val vm=onMain{a,v->listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===nativeWindow &&\n                    a.window.decorView===native.decor && native.decor.windowToken===native.token &&\n                    v.editors.screen.value==\"session\",v.state.account?.uid==uid && v.state.ownerGeneration==auth.generation,\n                    v.state.draft==original,v.state.restDefaultDuration==defaultDuration,v.state.rest?.let{focusedTimeline(it,timeline)}==true)}\n                return LocalKeyboardAdmission.ordinaryTypedPreScope(rawOwner,rawDraft,queue,rawDefault,rawTimeline,\n                    vm[0],vm[1],vm[2],vm[3],vm[4])\n            }\n            fun sameOriginalTypedNative(root:LocalActivityImeRoot):Boolean=\n                LocalModalAdmission.sameNative(native.decor,native.token,root.decor,root.token) && root.windowId==originalWindow &&\n                    onMain{a,_->a.window===nativeWindow && a.window.decorView===root.decor && root.decor.windowToken===root.token}\n            fun refreshExactActionNode(n:AccessibilityNodeInfo){\n                val copy=AccessibilityNodeInfo.obtain(n)\n                try{check(ownedDragNode(n,originalWindow) && n.refresh() && n==copy && ownedDragNode(n,originalWindow))}\n                finally{copy.recycle()}\n            }\n            fun exactOrdinaryPreAction(root:AccessibilityNodeInfo,node:AccessibilityNodeInfo){\n                // Independent full raw/VM pre-edit origin, then a single\n                // fresh actual read; no new wait, retry, clock or action.\n                check(originalTypedScope())\n                val snapshot=tree(true,originalWindow,postDragRoles=true)\n                val current=checkNotNull(snapshot.focusedWorkoutField(workoutField,pre))\n                check(current.identity()==focused.identity() && current.parent.copy(postDragRole=null)==focused.parent &&\n                    current.label.copy(postDragRole=null)==focused.label)\n                val nativeNow=checkNotNull(localActivityImeRoot(originalWindow))\n                val own=snapshot.windows.single{it.id==originalWindow}\n                check(contained(snapshot.rootBounds,nativeNow.bounds) && contained(snapshot.rootBounds,own.rect) &&\n                    sameOriginalTypedNative(nativeNow) && snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                    own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused)\n                val actualRoot=appRoot(true,originalWindow)\n                val chain=mutableListOf(actualRoot)\n                fun exactCurrentRoleAndLabel(actual:AccessibilityNodeInfo):Boolean{\n                    refreshExactActionNode(actual)\n                    val field=dragNode(actual,current.parent.path)\n                    if(actual!=node || !dragExact(field,current.parent) || field.rect!=current.parent.rect ||\n                        !field.visible || !field.enabled || !field.editable || !field.focused ||\n                        !field.clickable || !field.actionClick || field.scrollable)return false\n                    if(current.direct)return field.desc==workoutField.literal\n                    val child=checkNotNull(actual.getChild(current.label.path.last()))\n                    try{\n                        refreshExactActionNode(child)\n                        val parent=checkNotNull(child.parent)\n                        try{check(parent==actual && ownedDragNode(parent,originalWindow))}finally{parent.recycle()}\n                        val label=dragNode(child,current.label.path)\n                        return dragExact(label,current.label) && label.rect==field.rect && passiveDragLabel(label,workoutField.literal)\n                    }finally{child.recycle()}\n                }\n                fun exactCurrentInputFocus(actualRoot:AccessibilityNodeInfo):Boolean{\n                    val focus=actualRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?:return false\n                    try{\n                        refreshExactActionNode(focus)\n                        return focus==node && focus.isFocused && focus.isEditable && focus.isEnabled && focus.isVisibleToUser &&\n                            focus.text?.toString()==current.parent.text && focus.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}\n                    }finally{focus.recycle()}\n                }\n                try{\n                    refreshExactActionNode(root);refreshExactActionNode(actualRoot)\n                    val actualBounds=Rect();actualRoot.getBoundsInScreen(actualBounds)\n                    val sameRoot=root==actualRoot && actualBounds==snapshot.rootBounds\n                    for(i in current.parent.path){\n                        val parent=chain.last();check(i in 0 until parent.childCount)\n                        val child=checkNotNull(parent.getChild(i));chain+=child\n                        refreshExactActionNode(child)\n                        val back=checkNotNull(child.parent)\n                        try{check(back==parent && ownedDragNode(back,originalWindow))}finally{back.recycle()}\n                    }\n                    val actual=chain.last()\n                    val sameField=actual==node\n                    val exactRole=exactCurrentRoleAndLabel(actual)\n                    val exactFocus=exactCurrentInputFocus(actualRoot)\n                    val lastNative=checkNotNull(localActivityImeRoot(originalWindow))\n                    val windows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)\n                        Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}\n                    val geometry=windows.size<=64 && windows.map{it.id}.distinct().size==windows.size &&\n                        windows.singleOrNull{it.id==originalWindow}==own &&\n                        windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                        windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,current.parent.rect)}\n                    check(LocalKeyboardAdmission.ordinaryTypedPreSource(sameRoot,sameField,exactRole,exactFocus,\n                        sameOriginalTypedNative(lastNative) && lastNative.bounds==nativeNow.bounds,geometry))\n                    // Last full scope reproof after native/actual source\n                    // and focus checks, then refresh the SAME object that\n                    // the unchanged following actual SET_TEXT will use.\n                    check(originalTypedScope())\n                    refreshExactActionNode(root);refreshExactActionNode(actualRoot)\n                    val rootBounds=Rect();actualRoot.getBoundsInScreen(rootBounds)\n                    check(root==actualRoot && rootBounds==snapshot.rootBounds)\n                    // The already-proven actual source path must still be\n                    // the same reciprocal index chain after final scope.\n                    for((depth,index) in current.parent.path.withIndex()){\n                        val parent=chain[depth];val expectedChild=chain[depth+1]\n                        refreshExactActionNode(parent);check(index in 0 until parent.childCount)\n                        val child=checkNotNull(parent.getChild(index))\n                        try{\n                            refreshExactActionNode(child);check(child==expectedChild)\n                            val back=checkNotNull(child.parent)\n                            try{check(back==parent && ownedDragNode(back,originalWindow))}finally{back.recycle()}\n                        }finally{child.recycle()}\n                    }\n                    check(chain.last()==node && exactCurrentRoleAndLabel(node) && exactCurrentInputFocus(actualRoot))\n                    refreshExactActionNode(node)\n                    check(dragNode(node,current.parent.path)==current.parent)\n                    exactBeforeAction=true\n                }finally{chain.asReversed().forEach{it.recycle()}}\n            }\n            try{\n                setFocusedText(focused.parent,value,t.windowId,workout=focused,\n                    beforeWorkoutAction=::exactOrdinaryPreAction,onWorkoutAction={root,node->\n                    check(exactBeforeAction && origin==null && ownedDragNode(root,originalWindow) && ownedDragNode(node,originalWindow))\n                    val heldRoot=AccessibilityNodeInfo.obtain(root)\n                    try{origin=LocalOrdinaryTypedOrigin(native,nativeWindow,heldRoot,AccessibilityNodeInfo.obtain(node),\n                        original,edited,timeline,defaultDuration)}\n                    catch(e:Throwable){heldRoot.recycle();throw e}\n                }){\n                    owned(focus=!imeVisible()) && runCatching{\n                        tree(true,originalWindow).focusedWorkoutField(workoutField,pre)?.identity()==focused.identity()\n                    }.getOrDefault(false)\n                }\n                waitReal{runCatching{tree(true,originalWindow).focusedWorkoutField(workoutField,pre)?.parent?.text==value}.getOrDefault(false)}\n                return VerifiedWorkoutInput(workoutField,pre,obj(\"field\" to str(workoutField.name),\"mode\" to str(if(focused.direct)\"same-node\" else \"immediate-passive-child\"),\n                    \"physicalTap\" to JsonPrimitive(true),\"sameFreshPreTap\" to JsonPrimitive(true),\n                    \"sameFocusedPreTapParent\" to JsonPrimitive(true),\"sameFreshFocusAndLabel\" to JsonPrimitive(true),\n                    \"actualSetText\" to JsonPrimitive(true),\"exactVisibleValue\" to JsonPrimitive(true),\n                    \"preActionWholeRawVmOriginAndSource\" to JsonPrimitive(exactBeforeAction),\n                    \"parentRect\" to bounds(focused.parent.rect),\"labelRect\" to bounds(focused.label.rect)),typedOrigin=checkNotNull(origin))\n            }catch(e:Throwable){origin?.recycle();throw e}\n        }\n",
    "            val t=tree(true,originalWindow)\n            val effectiveField=if(physicalFirst)LocalWorkoutField.THIRD_LOAD else workoutField\n            if(effectiveField==null){\n                val focused=t.nodes.single{it.visible && it.editable && it.focused && predicate(it)}\n                check(owned(focus=!modal && !imeVisible()))\n                setFocusedText(focused,value,t.windowId)\n                waitReal{runCatching{tree(true,originalWindow).nodes.any{it.visible && it.editable && predicate(it) && it.text==value}}.getOrDefault(false)}\n                return null\n            }\n            val pre=checkNotNull(tap)\n            val focused=checkNotNull(t.focusedWorkoutField(effectiveField,pre))\n            check(checkNotNull(admitted).identity()==focused.identity()){\"Exact focused workout field changed before text input\"}\n            check(owned(focus=!modal && !imeVisible()))\n            check(BuildConfig.LOCAL_TIMER_QA && (accessibilityNavigation || physicalFirst && !accessibilityNavigation) && !focusedDefault && !normalProbe &&\n                ((effectiveField==LocalWorkoutField.THIRD_LOAD && value==\"14\") ||\n                    (!physicalFirst && effectiveField==LocalWorkoutField.THIRD_REPS && value==\"10\")))\n            val physical=if(physicalFirst)checkNotNull(physicalHand)else null\n            val native=checkNotNull(localActivityImeRoot(originalWindow))\n            val nativeWindow=onMain{a,_->check(a.window.decorView===native.decor && native.decor.windowToken===native.token);a.window}\n            val original=physical?.draft?:draft()\n            val edited=es.codeoverdose.gym.domain.Capture.editSet(original,0,2,\n                if(effectiveField==LocalWorkoutField.THIRD_LOAD)\"weight\" else \"reps\",value)\n            val timeline=physical?.expected?:checkNotNull(app.timer.state())\n            val defaultDuration=if(physicalFirst)12L else checkNotNull(app.database.setting(uid,\"rest.default.duration\")).toLong()\n            if(physical!=null)check(edited!=original && nativeWindow===physical.window &&\n                LocalModalAdmission.sameNative(physical.native.decor,physical.native.token,native.decor,native.token) &&\n                timeline.set==1 && timeline.duration==12L && timeline.exercise==0 && checkNotNull(physicalTapElapsedMs)<=5000L)\n            check(timeline.owner==uid && timeline.capture==capture && timeline.running && defaultDuration in setOf(10L,12L) &&\n                original[\"captureId\"]==str(capture) && original[\"userId\"]==str(uid) && original[\"routineId\"]==str(routine) &&\n                original[\"submitted\"]==JsonPrimitive(false))\n            var origin:LocalOrdinaryTypedOrigin?=null\n            var exactBeforeAction=false\n            fun originalTypedScope(readback:Boolean=false):Boolean{\n                check(!readback || physicalFirst)\n                val auth=app.auth.scope()\n                val rawOwner=(if(physical!=null)auth==physical.auth else auth==accessibilityScope) && auth.uid==uid\n                val expectedDraft=if(readback)edited else original\n                val rawDraft=app.database.draft(uid)==expectedDraft\n                val queue=app.database.pending(uid).isEmpty()\n                val rawDefault=app.database.setting(uid,\"rest.default.duration\")==defaultDuration.toString()\n                val rawTimeline=app.timer.state()?.let{focusedTimeline(it,timeline)}==true\n                val vm=onMain{a,v->listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===nativeWindow &&\n                    a.window.decorView===native.decor && native.decor.windowToken===native.token &&\n                    v.editors.screen.value==\"session\",v.state.account?.uid==uid && v.state.ownerGeneration==auth.generation,\n                    v.state.draft==expectedDraft,v.state.restDefaultDuration==defaultDuration,v.state.rest?.let{focusedTimeline(it,timeline)}==true,\n                    physical==null || !v.state.busy)}\n                return LocalKeyboardAdmission.ordinaryTypedPreScope(rawOwner,rawDraft,queue,rawDefault,rawTimeline,\n                    vm[0],vm[1],vm[2],vm[3],vm[4]) && vm[5] && (physical==null ||\n                    physical.navigationBefore==accessibilityActionCount && physical.physicalBefore==physicalRevealCount)\n            }\n            fun sameOriginalTypedNative(root:LocalActivityImeRoot):Boolean=\n                LocalModalAdmission.sameNative(native.decor,native.token,root.decor,root.token) && root.windowId==originalWindow &&\n                    onMain{a,_->a.window===nativeWindow && a.window.decorView===root.decor && root.decor.windowToken===root.token}\n            fun refreshExactActionNode(n:AccessibilityNodeInfo){\n                val copy=AccessibilityNodeInfo.obtain(n)\n                try{check(ownedDragNode(n,originalWindow) && n.refresh() && n==copy && ownedDragNode(n,originalWindow))}\n                finally{copy.recycle()}\n            }\n            fun exactOrdinaryPreAction(root:AccessibilityNodeInfo,node:AccessibilityNodeInfo){\n                // Independent full raw/VM pre-edit origin, then a single\n                // fresh actual read; no new wait, retry, clock or action.\n                check(originalTypedScope())\n                val snapshot=tree(true,originalWindow,postDragRoles=true)\n                val current=checkNotNull(snapshot.focusedWorkoutField(effectiveField,pre))\n                check(current.identity()==focused.identity() && current.parent.copy(postDragRole=null)==focused.parent &&\n                    current.label.copy(postDragRole=null)==focused.label)\n                val nativeNow=checkNotNull(localActivityImeRoot(originalWindow))\n                val own=snapshot.windows.single{it.id==originalWindow}\n                val physicalIme=if(physical!=null)localImeWindow()else null\n                val physicalKeyboard=if(physical!=null)snapshot.windows.singleOrNull{it.id==physicalIme?.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}else null\n                if(physical!=null)check(nativeNow.ime==true && physicalIme!=null && physicalIme.shown==true && physicalIme.count==1 &&\n                    physicalIme==checkNotNull(physicalFocusAdmission).ime && physicalKeyboard!=null && !physicalKeyboard.rect.isEmpty &&\n                    snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}==1 &&\n                    contained(snapshot.listViewport(),snapshot.rootBounds) && !Rect.intersects(physicalKeyboard.rect,current.parent.rect))\n                check(contained(snapshot.rootBounds,nativeNow.bounds) && contained(snapshot.rootBounds,own.rect) &&\n                    sameOriginalTypedNative(nativeNow) && snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                    own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused)\n                val actualRoot=appRoot(true,originalWindow)\n                val chain=mutableListOf(actualRoot)\n                fun exactPhysicalPreTapChain():Boolean{\n                    if(physical==null)return true\n                    val list=snapshot.listNode();val actualList=chain.getOrNull(list.path.size)\n                    return actualRoot==checkNotNull(physical.sources[\"root\"]).source && node==checkNotNull(physical.sources[\"load\"]).source &&\n                        actualList!=null && actualList==checkNotNull(physical.sources[\"list\"]).source && current.parent.path.take(list.path.size)==list.path &&\n                        dragNode(actualList,list.path)==list\n                }\n                fun exactCurrentRoleAndLabel(actual:AccessibilityNodeInfo):Boolean{\n                    refreshExactActionNode(actual)\n                    val field=dragNode(actual,current.parent.path)\n                    if(actual!=node || !dragExact(field,current.parent) || field.rect!=current.parent.rect ||\n                        !field.visible || !field.enabled || !field.editable || !field.focused ||\n                        !field.clickable || !field.actionClick || field.scrollable || physical!=null && !physicalFirstEditableRole(field))return false\n                    if(current.direct)return field.desc==effectiveField.literal\n                    val child=checkNotNull(actual.getChild(current.label.path.last()))\n                    try{\n                        refreshExactActionNode(child)\n                        val parent=checkNotNull(child.parent)\n                        try{check(parent==actual && ownedDragNode(parent,originalWindow))}finally{parent.recycle()}\n                        val label=dragNode(child,current.label.path)\n                        return dragExact(label,current.label) && label.rect==field.rect && passiveDragLabel(label,effectiveField.literal)\n                    }finally{child.recycle()}\n                }\n                fun exactCurrentInputFocus(actualRoot:AccessibilityNodeInfo):Boolean{\n                    val focus=actualRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?:return false\n                    try{\n                        refreshExactActionNode(focus)\n                        return focus==node && focus.isFocused && focus.isEditable && focus.isEnabled && focus.isVisibleToUser &&\n                            focus.text?.toString()==current.parent.text && focus.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}\n                    }finally{focus.recycle()}\n                }\n                try{\n                    refreshExactActionNode(root);refreshExactActionNode(actualRoot)\n                    val actualBounds=Rect();actualRoot.getBoundsInScreen(actualBounds)\n                    val sameRoot=root==actualRoot && actualBounds==snapshot.rootBounds\n                    for(i in current.parent.path){\n                        val parent=chain.last();check(i in 0 until parent.childCount)\n                        val child=checkNotNull(parent.getChild(i));chain+=child\n                        refreshExactActionNode(child)\n                        val back=checkNotNull(child.parent)\n                        try{check(back==parent && ownedDragNode(back,originalWindow))}finally{back.recycle()}\n                    }\n                    val actual=chain.last()\n                    val sameField=actual==node\n                    if(physical!=null)check(exactPhysicalPreTapChain())\n                    val exactRole=exactCurrentRoleAndLabel(actual)\n                    val exactFocus=exactCurrentInputFocus(actualRoot)\n                    val lastNative=checkNotNull(localActivityImeRoot(originalWindow))\n                    val windows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)\n                        Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}\n                    val geometry=windows.size<=64 && windows.map{it.id}.distinct().size==windows.size &&\n                        windows.singleOrNull{it.id==originalWindow}==own &&\n                        windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                        windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,current.parent.rect)}\n                    check(LocalKeyboardAdmission.ordinaryTypedPreSource(sameRoot,sameField,exactRole,exactFocus,\n                        sameOriginalTypedNative(lastNative) && lastNative.bounds==nativeNow.bounds,geometry))\n                    if(physical!=null)check(lastNative.ime==true && localImeWindow()==physicalIme &&\n                        windows.singleOrNull{it.id==physicalIme?.windowId}==physicalKeyboard)\n                    // Last full scope reproof after native/actual source\n                    // and focus checks, then refresh the SAME object that\n                    // the unchanged following actual SET_TEXT will use.\n                    check(originalTypedScope())\n                    refreshExactActionNode(root);refreshExactActionNode(actualRoot)\n                    val rootBounds=Rect();actualRoot.getBoundsInScreen(rootBounds)\n                    check(root==actualRoot && rootBounds==snapshot.rootBounds)\n                    // The already-proven actual source path must still be\n                    // the same reciprocal index chain after final scope.\n                    for((depth,index) in current.parent.path.withIndex()){\n                        val parent=chain[depth];val expectedChild=chain[depth+1]\n                        refreshExactActionNode(parent);check(index in 0 until parent.childCount)\n                        val child=checkNotNull(parent.getChild(index))\n                        try{\n                            refreshExactActionNode(child);check(child==expectedChild)\n                            val back=checkNotNull(child.parent)\n                            try{check(back==parent && ownedDragNode(back,originalWindow))}finally{back.recycle()}\n                        }finally{child.recycle()}\n                    }\n                    check(chain.last()==node && exactCurrentRoleAndLabel(node) && exactCurrentInputFocus(actualRoot))\n                    if(physical!=null){\n                        val finalWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)\n                            Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}\n                        check(exactPhysicalPreTapChain() && finalWindows.toSet()==windows.toSet() && finalWindows.size==windows.size &&\n                            localActivityImeRoot(originalWindow)?.let{sameOriginalTypedNative(it) && it.ime==true && it.bounds==lastNative.bounds}==true &&\n                            localImeWindow()==physicalIme && SystemClock.elapsedRealtime()<checkNotNull(physicalFocusDeadline))\n                    }\n                    refreshExactActionNode(node)\n                    check(dragNode(node,current.parent.path)==current.parent)\n                    if(physical!=null){\n                        val deadline=checkNotNull(physicalFocusDeadline)\n                        val elapsed=SystemClock.elapsedRealtime()-(deadline-5000L);check(elapsed in 0L until 5000L)\n                        physicalArmedGeometry=physicalShownGeometry(snapshot,nativeNow,own,checkNotNull(physicalKeyboard),current,elapsed)\n                        physicalArmedLabelMode=if(current.direct)\"same-node\"else \"immediate-passive-child\"\n                        if(!current.direct)physicalArmedPassiveActions=passiveDragActionProof(current.label,effectiveField.literal)\n                        check(SystemClock.elapsedRealtime()<deadline)\n                    }\n                    exactBeforeAction=true\n                }finally{chain.asReversed().forEach{it.recycle()}}\n            }\n            try{\n                setFocusedText(focused.parent,value,t.windowId,workout=focused,\n                    beforeWorkoutAction=::exactOrdinaryPreAction,onWorkoutAction={root,node->\n                    check(exactBeforeAction && origin==null && ownedDragNode(root,originalWindow) && ownedDragNode(node,originalWindow))\n                    val heldRoot=AccessibilityNodeInfo.obtain(root)\n                    var physicalBinding:PhysicalFirstTypedBinding?=null\n                    try{\n                        if(physical!=null)physicalBinding=PhysicalFirstTypedBinding(physical.auth,\n                            AccessibilityNodeInfo.obtain(checkNotNull(physical.sources[\"list\"]).source),physical.navigationBefore,physical.physicalBefore)\n                        origin=LocalOrdinaryTypedOrigin(native,nativeWindow,heldRoot,AccessibilityNodeInfo.obtain(node),\n                            original,edited,timeline,defaultDuration,physicalBinding)\n                    }catch(e:Throwable){physicalBinding?.listSource?.recycle();heldRoot.recycle();throw e}\n                }){\n                    owned(focus=!imeVisible()) && runCatching{\n                        tree(true,originalWindow).focusedWorkoutField(effectiveField,pre)?.identity()==focused.identity()\n                    }.getOrDefault(false)\n                }\n                var physicalReadback:FocusedWorkoutField?=null\n                var physicalReadbackGeometry:JsonObject?=null\n                var physicalReadbackElapsed:Long?=null\n                if(physical!=null){\n                    val rbStarted=SystemClock.elapsedRealtime();val rbDeadline=rbStarted+5000L\n                    waitReal{runCatching{\n                        val snapshot=tree(true,originalWindow,postDragRoles=true)\n                        val field=checkNotNull(snapshot.focusedWorkoutField(effectiveField,pre))\n                        val currentNative=checkNotNull(localActivityImeRoot(originalWindow));val keyboard=localImeWindow()\n                        val own=snapshot.windows.single{it.id==originalWindow}\n                        val ime=snapshot.windows.singleOrNull{it.id==keyboard.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}\n                        val actual=actualOrdinaryTypedField(snapshot,field,checkNotNull(origin),pre,effectiveField,value,rbDeadline)\n                        val editedScope=originalTypedScope(true)\n                        val latestWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)\n                            Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}\n                        val list=snapshot.listNode()\n                        val ready=field.parent.text==value && actual.sameSource && actual.exactRoleAndLabel && actual.sameFocus && !actual.noFocus &&\n                            sameOriginalTypedNative(currentNative) && currentNative.ime==true && keyboard.shown==true && keyboard.count==1 && ime!=null &&\n                            own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&\n                            snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                            contained(snapshot.rootBounds,currentNative.bounds) && contained(snapshot.rootBounds,own.rect) &&\n                            contained(list.rect,snapshot.rootBounds) && contained(field.parent.rect,list.rect) &&\n                            !Rect.intersects(ime.rect,field.parent.rect) && editedScope && latestWindows.size<=64 &&\n                            latestWindows.map{it.id}.distinct().size==latestWindows.size && latestWindows.singleOrNull{it.id==own.id}==own &&\n                            latestWindows.singleOrNull{it.id==ime.id}==ime && latestWindows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n                            latestWindows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,field.parent.rect)} &&\n                            localActivityImeRoot(originalWindow)?.let{sameOriginalTypedNative(it) && it.ime==true && it.bounds==currentNative.bounds}==true &&\n                            localImeWindow()==keyboard && SystemClock.elapsedRealtime()<rbDeadline\n                        if(ready){\n                            physicalReadback=field\n                            physicalReadbackGeometry=obj(\"rootBounds\" to bounds(snapshot.rootBounds),\"listBounds\" to bounds(list.rect),\n                                \"imeBounds\" to bounds(checkNotNull(ime).rect))\n                        }\n                        ready\n                    }.getOrDefault(false)}\n                    physicalReadbackElapsed=SystemClock.elapsedRealtime()-rbStarted\n                    check(checkNotNull(physicalReadbackElapsed)<=5000L)\n                }else waitReal{runCatching{tree(true,originalWindow).focusedWorkoutField(effectiveField,pre)?.parent?.text==value}.getOrDefault(false)}\n                val proof=obj(\"field\" to str(effectiveField.name),\"mode\" to str(if(focused.direct)\"same-node\" else \"immediate-passive-child\"),\n                    \"physicalTap\" to JsonPrimitive(true),\"sameFreshPreTap\" to JsonPrimitive(true),\n                    \"sameFocusedPreTapParent\" to JsonPrimitive(true),\"sameFreshFocusAndLabel\" to JsonPrimitive(true),\n                    \"actualSetText\" to JsonPrimitive(true),\"exactVisibleValue\" to JsonPrimitive(true),\n                    \"preActionWholeRawVmOriginAndSource\" to JsonPrimitive(exactBeforeAction),\n                    \"parentRect\" to bounds(focused.parent.rect),\"labelRect\" to bounds(focused.label.rect))\n                val physicalProof=if(physical!=null){\n                    val read=checkNotNull(physicalReadback)\n                    proof.with(\"physicalFirstLoadBinding\" to obj(\"mode\" to str(\"PHYSICAL_FIRST_LOAD14\"),\n                        \"actualSameRetainedRootListEditable\" to JsonPrimitive(true),\"exactWholePreTapRawVmAndAuth\" to JsonPrimitive(true),\n                        \"secondRestTwelveAndDefaultTwelve\" to JsonPrimitive(true),\"threeRowsQueueEmpty\" to JsonPrimitive(true),\n                        \"actualDualImeClearBeforeTap\" to JsonPrimitive(true),\"actualDualImeShownBeforeAndReadback\" to JsonPrimitive(true),\n                        \"exactVisible14AndWholeRawVmEditReadback\" to JsonPrimitive(true),\"noAdditionalNavigationOrInput\" to JsonPrimitive(true),\n                        \"actualReciprocalLabelAndFocus\" to JsonPrimitive(true),\"physicalTapElapsedMs\" to JsonPrimitive(checkNotNull(physicalTapElapsedMs)),\n                        \"density\" to JsonPrimitive(density),\"preTapRootBounds\" to bounds(checkNotNull(physical.sources[\"root\"]).original.rect),\n                        \"preTapListBounds\" to bounds(checkNotNull(physical.sources[\"list\"]).original.rect),\"preTapFieldBounds\" to bounds(pre.rect),\n                        \"focusReadyGeometry\" to checkNotNull(physicalFocusAdmission).geometry,\"armedGeometry\" to checkNotNull(physicalArmedGeometry),\n                        \"armedLabelMode\" to str(checkNotNull(physicalArmedLabelMode)),\"armedPassiveActions\" to (physicalArmedPassiveActions?:JsonNull),\n                        \"readbackElapsedMs\" to JsonPrimitive(checkNotNull(physicalReadbackElapsed)),\"readbackGeometry\" to checkNotNull(physicalReadbackGeometry),\n                        \"readbackFieldBounds\" to bounds(read.parent.rect),\"readbackLabelBounds\" to bounds(read.label.rect),\n                        \"readbackMode\" to str(if(read.direct)\"same-node\"else \"immediate-passive-child\"),\n                        \"readbackPassiveActions\" to (if(read.direct)JsonNull else passiveDragActionProof(read.label,effectiveField.literal))))\n                }else proof\n                return VerifiedWorkoutInput(effectiveField,pre,physicalProof,typedOrigin=checkNotNull(origin))\n            }catch(e:Throwable){origin?.recycle();throw e}\n            }finally{physicalHand?.recycle()}\n        }\n",
    1
  ],
  [
    "            check(BuildConfig.LOCAL_TIMER_QA && accessibilityNavigation && !focusedDefault && !normalProbe &&\n                input.proof[\"preActionWholeRawVmOriginAndSource\"]==JsonPrimitive(true) &&",
    "            val origin=checkNotNull(input.typedOrigin)\n            val physical=origin.physicalFirst\n            check(BuildConfig.LOCAL_TIMER_QA && (accessibilityNavigation && physical==null || !accessibilityNavigation && physical!=null &&\n                set==2 && load && value==\"14\" && input.proof[\"physicalFirstLoadBinding\"]?.jsonObject?.get(\"mode\")==str(\"PHYSICAL_FIRST_LOAD14\")) &&\n                !focusedDefault && !normalProbe && input.proof[\"preActionWholeRawVmOriginAndSource\"]==JsonPrimitive(true) &&",
    1
  ],
  [
    "            val origin=checkNotNull(input.typedOrigin)\n            val started=SystemClock.elapsedRealtime();val quiet=LocalKeyboardAdmission.TypedClearStability(started)",
    "            val started=SystemClock.elapsedRealtime();val quiet=LocalKeyboardAdmission.TypedClearStability(started)",
    1
  ],
  [
    "                origin.expected.running && origin.defaultDuration in setOf(10L,12L))\n            val navBefore=accessibilityActionCount;val physicalBefore=physicalRevealCount",
    "                origin.expected.running && origin.defaultDuration in setOf(10L,12L))\n            if(physical!=null)check(origin.expected.exercise==0 && origin.expected.set==1 && origin.expected.duration==12L &&\n                origin.defaultDuration==12L && physical.navigationBefore==accessibilityActionCount && physical.physicalBefore==physicalRevealCount)\n            val navBefore=accessibilityActionCount;val physicalBefore=physicalRevealCount",
    1
  ],
  [
    "                val owner=auth==accessibilityScope && auth.uid==uid\n                val queue=app.database.pending(uid).isEmpty()\n                val default=app.database.setting(uid,\"rest.default.duration\")==origin.defaultDuration.toString()",
    "                val owner=(if(physical!=null)auth==physical.auth else auth==accessibilityScope) && auth.uid==uid\n                val queue=app.database.pending(uid).isEmpty()\n                val default=app.database.setting(uid,\"rest.default.duration\")==origin.defaultDuration.toString()",
    1
  ],
  [
    "                    v.state.restDefaultDuration==origin.defaultDuration,v.state.rest?.let{focusedTimeline(it,origin.expected)}==true)}\n                val nav=navBefore==accessibilityActionCount && physicalBefore==physicalRevealCount",
    "                    v.state.restDefaultDuration==origin.defaultDuration,v.state.rest?.let{focusedTimeline(it,origin.expected)}==true,\n                    physical==null || !v.state.busy)}\n                val nav=navBefore==accessibilityActionCount && physicalBefore==physicalRevealCount &&\n                    (physical==null || physical.navigationBefore==accessibilityActionCount && physical.physicalBefore==physicalRevealCount)",
    1
  ],
  [
    "                check(owner && rawDraftAllowed && default && timer && queue && vm[0] && vm[1] && vm[2] && vm[4] && vm[5] && nav)",
    "                check(owner && rawDraftAllowed && default && timer && queue && vm[0] && vm[1] && vm[2] && vm[4] && vm[5] && vm[6] && nav)",
    1
  ],
  [
    "            correction:LocalCorrectionOrigin?=null){\n            check(!traceThirdLoad",
    "            correction:LocalCorrectionOrigin?=null,physicalFirstExpected:RestState?=null){\n            check(physicalFirstExpected==null || BuildConfig.LOCAL_TIMER_QA && tracePhysicalThirdLoad && !accessibilityNavigation &&\n                set==2 && load && value==\"14\" && !proveIme && localInvalid==null && correction==null)\n            check(!traceThirdLoad",
    1
  ],
  [
    "                workoutField=localField,invalidHandoff=invalidHandoff,correction=correction)",
    "                workoutField=localField,invalidHandoff=invalidHandoff,correction=correction,physicalFirstExpected=physicalFirstExpected)",
    1
  ],
  [
    "            if(fieldProof!=null)report=report.with(\"pendingLocalWorkoutField\" to fieldProof.proof)",
    "            if(fieldProof!=null)report=report.with((if(physicalFirstExpected!=null)\"pendingPhysicalFirstLoadInput\"else \"pendingLocalWorkoutField\") to fieldProof.proof)",
    1
  ],
  [
    "            if(fieldProof!=null){\n                check(workoutFieldProofs.size<4)",
    "            if(fieldProof!=null && physicalFirstExpected!=null){\n                check(!accessibilityNavigation && fieldProof.typedOrigin?.physicalFirst!=null && \"physicalFirstLoadInput\" !in report)\n                report=report.with(\"physicalFirstLoadInput\" to fieldProof.proof.with(\"exactDraftValue\" to JsonPrimitive(true)),\n                    \"physicalFirstLoadBack\" to obj(\"mode\" to str(\"PHYSICAL_FIRST_LOAD14\"),\n                        \"samePreTapActualRootListEditableAndAuth\" to JsonPrimitive(true),\"noAdditionalNavigationOrInput\" to JsonPrimitive(true),\n                        \"exactWholeRawVmEdit\" to JsonPrimitive(true),\"imeDismissal\" to checkNotNull(imeProof))).without(\"pendingPhysicalFirstLoadInput\")\n            }else if(fieldProof!=null){\n                check(workoutFieldProofs.size<4)",
    1
  ],
  [
    "            typed(2,true,\"14\",traceThirdLoad=accessibilityNavigation,tracePhysicalThirdLoad=!accessibilityNavigation);typed(2,false,\"10\")",
    "            typed(2,true,\"14\",traceThirdLoad=accessibilityNavigation,tracePhysicalThirdLoad=!accessibilityNavigation,\n                physicalFirstExpected=if(BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation)two else null);typed(2,false,\"10\")",
    1
  ],
  [
    "                var polls=0;var diagnosticErrors=0;var passed=false\n                val priorObserve=observeFieldRoot;val priorRootReceipt=fieldRootReceipt",
    "                var polls=0;var diagnosticErrors=0;var passed=false\n                var strictPassed=false;var strictOriginalPredicate=false\n                val priorObserve=observeFieldRoot;val priorRootReceipt=fieldRootReceipt",
    1
  ],
  [
    "                    // Same one snapshot and exact original generic predicate\n                    // in the original five-second wait. No extra poll/tree,\n                    // input, fallback or disk write inside this clock.",
    "                    // Keep the exact original generic predicate diagnostic\n                    // on this one snapshot. The explicitly scoped physical\n                    // first input additionally needs its actual shown IME\n                    // and bound native context in the SAME old five-second\n                    // wait, with no second tree/poll/input/fallback.",
    1
  ],
  [
    "                        record(if(passed)\"physical-third-load-focus-ready\" else \"physical-third-load-focus-failed\",\n                            \"physicalThirdLoadFocusReadiness\" to receipt)",
    "                        record(if(physicalFirst){if(strictPassed)\"physical-third-load-strict-focus-ready\"else \"physical-third-load-strict-focus-failed\"}\n                            else if(passed)\"physical-third-load-focus-ready\" else \"physical-third-load-focus-failed\",\n                            \"physicalThirdLoadFocusReadiness\" to receipt)",
    1
  ]
]
PHYSICAL_FIRST_VALIDATOR_PROJECTION = [
  [
    "def verify_post_return_ime(m):",
    "PHYSICAL_FIRST_INPUT_FLAGS=frozenset({'physicalTap','sameFreshPreTap','sameFocusedPreTapParent','sameFreshFocusAndLabel',\n    'actualSetText','exactVisibleValue','preActionWholeRawVmOriginAndSource','exactDraftValue'})\nPHYSICAL_FIRST_BINDING_FLAGS=frozenset({'actualSameRetainedRootListEditable','exactWholePreTapRawVmAndAuth','secondRestTwelveAndDefaultTwelve',\n    'threeRowsQueueEmpty','actualDualImeClearBeforeTap','actualDualImeShownBeforeAndReadback','exactVisible14AndWholeRawVmEditReadback',\n    'noAdditionalNavigationOrInput','actualReciprocalLabelAndFocus'})\nPHYSICAL_FIRST_BACK_FLAGS=frozenset({'samePreTapActualRootListEditableAndAuth','noAdditionalNavigationOrInput','exactWholeRawVmEdit'})\n\ndef verify_physical_first_load(input_receipt,back_receipt):\n    assert type(input_receipt) is dict and set(input_receipt)==PHYSICAL_FIRST_INPUT_FLAGS|{'field','mode','parentRect','labelRect','physicalFirstLoadBinding'}\n    assert input_receipt['field']=='THIRD_LOAD' and all(input_receipt[k] is True for k in PHYSICAL_FIRST_INPUT_FLAGS)\n    assert input_receipt['mode'] in ('same-node','immediate-passive-child')\n    m=input_receipt['physicalFirstLoadBinding']\n    fields={'mode','physicalTapElapsedMs','density','preTapRootBounds','preTapListBounds','preTapFieldBounds','readbackFieldBounds',\n        'readbackLabelBounds','readbackMode','readbackPassiveActions','readbackElapsedMs','readbackGeometry',\n        'focusReadyGeometry','armedGeometry','armedLabelMode','armedPassiveActions'}\n    assert type(m) is dict and set(m)==PHYSICAL_FIRST_BINDING_FLAGS|fields and all(m[k] is True for k in PHYSICAL_FIRST_BINDING_FLAGS)\n    assert m['mode']=='PHYSICAL_FIRST_LOAD14' and type(m['physicalTapElapsedMs']) is int and 0<=m['physicalTapElapsedMs']<=5000\n    assert type(m['density']) in (int,float) and 0<m['density']<=10\n    def positive(r):return type(r) is list and len(r)==4 and all(type(x) is int for x in r) and r[0]<r[2] and r[1]<r[3]\n    def contains(outer,inner):return positive(outer) and positive(inner) and outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]\n    r=m['preTapFieldBounds']\n    assert contains(m['preTapRootBounds'],m['preTapListBounds']) and contains(m['preTapListBounds'],r)\n    assert (r[2]-r[0])/m['density']>=48 and (r[3]-r[1])/m['density']>=48\n    assert input_receipt['parentRect']==input_receipt['labelRect']==r==m['readbackFieldBounds']==m['readbackLabelBounds']\n    geometry_flags={'bothImeShown','sameBoundNative','uniqueOwnedImeAndWindow','higherClear'}\n    geometry_fields={'rootBounds','nativeBounds','ownBounds','listBounds','fieldBounds','labelBounds','imeBounds','elapsedMs'}\n    for phase in ('focusReadyGeometry','armedGeometry'):\n        g=m[phase];assert type(g) is dict and set(g)==geometry_fields|geometry_flags and all(g[x] is True for x in geometry_flags)\n        assert contains(g['nativeBounds'],g['rootBounds']) and contains(g['ownBounds'],g['rootBounds'])\n        assert contains(g['rootBounds'],g['listBounds']) and contains(g['listBounds'],r) and g['fieldBounds']==g['labelBounds']==r\n        k=g['imeBounds'];assert positive(k) and (r[2]<=k[0] or k[2]<=r[0] or r[3]<=k[1] or k[3]<=r[1])\n        assert type(g['elapsedMs']) is int and 0<=g['elapsedMs']<5000\n    assert m['focusReadyGeometry']['elapsedMs']<=m['armedGeometry']['elapsedMs']\n    assert m['armedLabelMode']==input_receipt['mode']\n    if m['armedLabelMode']=='immediate-passive-child':verify_passive_description_actions(m['armedPassiveActions'])\n    else:assert m['armedPassiveActions'] is None\n    assert type(m['readbackElapsedMs']) is int and 0<=m['readbackElapsedMs']<=5000\n    g=m['readbackGeometry'];assert type(g) is dict and set(g)=={'rootBounds','listBounds','imeBounds'}\n    assert contains(g['rootBounds'],g['listBounds']) and contains(g['listBounds'],r) and positive(g['imeBounds'])\n    k=g['imeBounds'];assert r[2]<=k[0] or k[2]<=r[0] or r[3]<=k[1] or k[3]<=r[1]\n    assert m['readbackMode'] in ('same-node','immediate-passive-child')\n    if m['readbackMode']=='immediate-passive-child':verify_passive_description_actions(m['readbackPassiveActions'])\n    else:assert m['readbackPassiveActions'] is None\n    assert type(back_receipt) is dict and set(back_receipt)==PHYSICAL_FIRST_BACK_FLAGS|{'mode','imeDismissal'}\n    assert back_receipt['mode']=='PHYSICAL_FIRST_LOAD14' and all(back_receipt[k] is True for k in PHYSICAL_FIRST_BACK_FLAGS)\n    verify_ordinary_typed_ime(back_receipt['imeDismissal'])\n\ndef verify_post_return_ime(m):",
    1
  ],
  [
    "    # The scoped Back consumes the same retained 501 source. No extra",
    "    shown_geometry={**dict.fromkeys(('bothImeShown','sameBoundNative','uniqueOwnedImeAndWindow','higherClear'),True),\n        'rootBounds':root,'nativeBounds':root,'ownBounds':root,'listBounds':vp,'fieldBounds':new,'labelBounds':new,\n        'imeBounds':[0,new[3],root[2],root[3]],'elapsedMs':400}\n    physical_input={**dict.fromkeys(PHYSICAL_FIRST_INPUT_FLAGS,True),'field':'THIRD_LOAD','mode':'immediate-passive-child',\n        'parentRect':new,'labelRect':new,'physicalFirstLoadBinding':{**dict.fromkeys(PHYSICAL_FIRST_BINDING_FLAGS,True),\n            'mode':'PHYSICAL_FIRST_LOAD14','physicalTapElapsedMs':400,'density':1,'preTapRootBounds':root,'preTapListBounds':vp,\n            'preTapFieldBounds':new,'readbackFieldBounds':new,'readbackLabelBounds':new,'readbackMode':'immediate-passive-child',\n            'focusReadyGeometry':shown_geometry,'armedGeometry':{**shown_geometry,'elapsedMs':900},\n            'armedLabelMode':'immediate-passive-child','armedPassiveActions':selection_proof,\n            'readbackElapsedMs':400,'readbackGeometry':{'rootBounds':root,'listBounds':vp,'imeBounds':[0,new[3],root[2],root[3]]},\n            'readbackPassiveActions':selection_proof}}\n    physical_back={**dict.fromkeys(PHYSICAL_FIRST_BACK_FLAGS,True),'mode':'PHYSICAL_FIRST_LOAD14','imeDismissal':typed_ime}\n    verify_physical_first_load(physical_input,physical_back);tests+=1\n    direct_physical=deepcopy(physical_input);direct_physical['mode']='same-node';direct_physical['physicalFirstLoadBinding'].update(\n        readbackMode='same-node',readbackPassiveActions=None,armedLabelMode='same-node',armedPassiveActions=None)\n    verify_physical_first_load(direct_physical,physical_back);tests+=1\n    physical_bads=[]\n    for key in PHYSICAL_FIRST_INPUT_FLAGS:\n        bad=deepcopy(physical_input);bad[key]=False;physical_bads.append((bad,physical_back))\n    for key in PHYSICAL_FIRST_BINDING_FLAGS:\n        bad=deepcopy(physical_input);bad['physicalFirstLoadBinding'][key]=False;physical_bads.append((bad,physical_back))\n    for key,value in [('mode','CORRECTION_501_TO_14'),('physicalTapElapsedMs',5001),('density',0),('preTapListBounds',[0,0,1,1]),\n        ('readbackLabelBounds',[new[0]+1,new[1],new[2],new[3]]),('readbackMode','unknown'),('readbackPassiveActions',None),\n        ('readbackElapsedMs',5001),('readbackGeometry',{'rootBounds':root,'listBounds':vp,'imeBounds':new}),\n        ('focusReadyGeometry',None),('armedGeometry',None),('armedLabelMode','same-node'),('armedPassiveActions',None),('unexpected',True)]:\n        bad=deepcopy(physical_input);bad['physicalFirstLoadBinding'][key]=value;physical_bads.append((bad,physical_back))\n    for phase in ('focusReadyGeometry','armedGeometry'):\n        for key,value in [('bothImeShown',False),('sameBoundNative',False),('uniqueOwnedImeAndWindow',False),('higherClear',False),\n            ('nativeBounds',[0,0,1,1]),('ownBounds',[0,0,1,1]),('listBounds',[0,0,1,1]),('imeBounds',new),\n            ('fieldBounds',[new[0]+1,new[1],new[2],new[3]]),('labelBounds',[new[0],new[1],new[2]-1,new[3]]),\n            ('elapsedMs',5000),('elapsedMs',True),('unexpected',True)]:\n            bad=deepcopy(physical_input);bad['physicalFirstLoadBinding'][phase][key]=value;physical_bads.append((bad,physical_back))\n    late_ready=deepcopy(physical_input);late_ready['physicalFirstLoadBinding']['focusReadyGeometry']['elapsedMs']=901;physical_bads.append((late_ready,physical_back))\n    for key in PHYSICAL_FIRST_BACK_FLAGS:\n        bad=deepcopy(physical_back);bad[key]=False;physical_bads.append((physical_input,bad))\n    for key,value in [('mode','INITIAL_INVALID_501'),('imeDismissal',None),('unknown',True)]:\n        bad=deepcopy(physical_back);bad[key]=value;physical_bads.append((physical_input,bad))\n    bad=deepcopy(physical_input);bad['field']='THIRD_REPS';physical_bads.append((bad,physical_back))\n    bad=deepcopy(physical_input);del bad['physicalFirstLoadBinding'];physical_bads.append((bad,physical_back))\n    for bad_input,bad_back in physical_bads:\n        try:verify_physical_first_load(bad_input,bad_back)\n        except (AssertionError,KeyError,TypeError):tests+=1\n        else:raise AssertionError('Physical first14 accepted without exact bound input/readback/Back scope')\n    # The scoped Back consumes the same retained 501 source. No extra",
    1
  ],
  [
    "        assert not any(k in a for k in ('localInvalidRefusal','localLoadCorrectionPhysical','localLoadCorrectionInput','localLoadCorrectionBack'))\n    else:\n        assert json.loads",
    "        assert not any(k in a for k in ('localInvalidRefusal','localLoadCorrectionPhysical','localLoadCorrectionInput','localLoadCorrectionBack','localWorkoutFieldProofs'))\n        verify_physical_first_load(a['physicalFirstLoadInput'],a['physicalFirstLoadBack'])\n    else:\n        assert not any(k in a for k in ('physicalFirstLoadInput','physicalFirstLoadBack','pendingPhysicalFirstLoadInput'))\n        assert json.loads",
    1
  ]
]
physical_first_actual_s=s
physical_first_actual_v=v
for old,new,count in reversed(PHYSICAL_FIRST_SOURCE_PROJECTION):
    check(s.count(new)==count)
    s=s.replace(new,old)
check(sha256(s.encode()).hexdigest()=='cd5de1481581e68a28da638d85c1b3dfeb11f793bc34e2c659ec72b0e7afec99')
for old,new,count in reversed(PHYSICAL_FIRST_VALIDATOR_PROJECTION):
    check(v.count(new)==count)
    v=v.replace(new,old)
check(sha256(v.encode()).hexdigest()=='be00ad6dd0ec6ac7b91578dc7cc0a129816615f7341761e08166987d236b423c')

# Closed inverse of the single initial501 post-action null-child discard and
# bounded focused failure diagnostics. Preserve the complete prior source,
# including all previous declaration-order, recovery and action constraints.
READBACK_SOURCE_PROJECTION = [
  [
    "    private class ScopedPeripheralMiss(val source:",
    "    private class ScopedReadbackNullChild(val receipt:JsonObject):\n        IllegalStateException(\"Discarded entire initial501 readback with a known actual ancestry and unavailable child slot\")\n    private class ScopedPeripheralMiss(val source:",
    1
  ],
  [
    "        observeActualAncestor:((AccessibilityNodeInfo)->Unit)?=null):List<Int> {",
    "        observeActualAncestor:((AccessibilityNodeInfo)->Unit)?=null,\n        observeMissingChild:((AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=null):List<Int> {",
    1
  ],
  [
    "                    val candidate=checkNotNull(parent.getChild(i))\n                    try{\n                        check(ownedDragNode(candidate,window))\n                        if(candidate==child){",
    "                    val currentChild=parent.getChild(i)\n                    if(currentChild==null)observeMissingChild?.invoke(child,parent,count,i,indices.size)\n                    val candidate=checkNotNull(currentChild)\n                    try{\n                        check(ownedDragNode(candidate,window))\n                        if(candidate==child){",
    1
  ],
  [
    "    private fun readRetainedDragSources(kept:Map<String,RetainedDragSource>,window:Int,deadline:Long):Map<String,FreshDragSource>{",
    "    private fun readRetainedDragSources(kept:Map<String,RetainedDragSource>,window:Int,deadline:Long,\n        observeMissingChild:((String,AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=null):Map<String,FreshDragSource>{",
    1
  ],
  [
    "                    val path=dragCurrentPath(fresh,root,list,window,deadline,kind !in setOf(\"root\",\"list\"))\n                    refreshedDragNode(fresh,window,deadline)",
    "                    val missing:((AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=\n                        observeMissingChild?.let{observer->{child,parent,count,index,depth->observer(kind,child,parent,count,index,depth)}}\n                    val path=dragCurrentPath(fresh,root,list,window,deadline,kind !in setOf(\"root\",\"list\"),observeMissingChild=missing)\n                    refreshedDragNode(fresh,window,deadline)",
    1
  ],
  [
    "            var priorReadyKey:LocalInvalidInputKey?=null\n            var enumerationFailure:JsonObject?=null",
    "            var priorReadyKey:LocalInvalidInputKey?=null\n            var readbackNullChildDiscard:JsonObject?=null\n            var enumerationFailure:JsonObject?=null",
    1
  ],
  [
    "                val direct=readRetainedDragSources(kept,window,deadline)\n                var actualLabelCopy:AccessibilityNodeInfo?=null\n                val focusRecoveryChains:",
    "                // Only an already-edited initial501 readback may discard one\n                // incomplete identity read. No unavailable slot is inferred\n                // from its index; every original reciprocal proof remains.\n                val readbackAnchor=accepted\n                val priorReadbackInventory=priorInventory\n                val eligibleReadback=edit==LocalLoadEdit.INVALID && reading && acted && scopeReady &&\n                    expectedValue==edit.after && stage in setOf(\"READBACK\",\"FRESH_READBACK\") &&\n                    readbackNullChildDiscard==null && readbackAnchor!=null && readbackAnchor==priorReadyKey &&\n                    lastReadyStage==InitialViewportReadyStage.ARMED && priorReadbackInventory!=null &&\n                    readbackAnchor.ownerWindow==window && readbackAnchor.nativeBounds==native.bounds &&\n                    imeShown && ime.windowId==readbackAnchor.imeWindow\n                val missingReadbackChild:((String,AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=\n                    if(eligibleReadback)({kind,child,parent,count,index,depth->\n                        val prior=checkNotNull(priorReadbackInventory)\n                        val childIndex=prior.index(child);val parentIndex=prior.index(parent)\n                        val originIndex=kept[kind]?.source?.let{prior.index(it)}?:-1\n                        val childEntry=prior.entries.getOrNull(childIndex)\n                        val parentEntry=prior.entries.getOrNull(parentIndex)\n                        val origin=prior.entries.getOrNull(originIndex)\n                        val priorCount=parentEntry?.node?.postDragRole?.childCount\n                        val priorChildSlot=childEntry?.node?.path?.lastOrNull()\n                        val relativeElapsed=SystemClock.elapsedRealtime()-(deadline-5000L)\n                        val knownRelation=kind in setOf(\"list\",\"load\") && child!=parent &&\n                            ownedDragNode(child,window) && ownedDragNode(parent,window) &&\n                            prior.entries.size in 2..256 && childEntry!=null && parentEntry!=null && origin!=null &&\n                            prior.entries.count{it.source==child}==1 && prior.entries.count{it.source==parent}==1 &&\n                            childEntry.parentIndex==parentIndex && childEntry.node.path.dropLast(1)==parentEntry.node.path &&\n                            depth in 0..39 && origin.node.path.size-childEntry.node.path.size==depth &&\n                            origin.node.path.take(childEntry.node.path.size)==childEntry.node.path &&\n                            count in 1..2048 && priorCount==count && priorChildSlot!=null && priorChildSlot in 0 until count &&\n                            index in 0 until count && relativeElapsed in 0L until 5000L\n                        if(knownRelation)throw ScopedReadbackNullChild(obj(\n                            \"mode\" to str(\"INITIAL_INVALID_501\"),\"discardAt\" to str(stage),\"retainedTarget\" to str(kind),\n                            \"priorCompleteReadyKeyExact\" to JsonPrimitive(true),\"sameActualRefreshedChildAndParent\" to JsonPrimitive(true),\n                            \"priorReciprocalRelationExact\" to JsonPrimitive(true),\"sameBoundNativeDualImeAndEditedScope\" to JsonPrimitive(true),\n                            \"nullSlotIdentityNotInferred\" to JsonPrimitive(true),\"priorInventoryCount\" to JsonPrimitive(prior.entries.size),\n                            \"ascendedDepth\" to JsonPrimitive(depth),\"parentChildCount\" to JsonPrimitive(count),\n                            \"priorChildIndex\" to JsonPrimitive(checkNotNull(priorChildSlot)),\"missingChildIndex\" to JsonPrimitive(index),\n                            \"discardElapsedMs\" to JsonPrimitive(relativeElapsed)))\n                    })else null\n                val direct=try{readRetainedDragSources(kept,window,deadline,observeMissingChild=missingReadbackChild)}\n                catch(miss:ScopedReadbackNullChild){\n                    check(eligibleReadback && readbackNullChildDiscard==null && SystemClock.elapsedRealtime()<deadline)\n                    // The existing reader has already recycled every partial\n                    // map/source. Return only non-readiness to the old wait.\n                    readbackNullChildDiscard=miss.receipt.with(\"entirePartialReadDiscarded\" to JsonPrimitive(true))\n                    return null\n                }\n                var actualLabelCopy:AccessibilityNodeInfo?=null\n                val focusRecoveryChains:",
    1
  ],
  [
    "                record(edit.stage+\"-input-verified\",edit.inputReceipt to correctionReceipt)",
    "                val completeReadbackReceipt=readbackNullChildDiscard?.let{receipt->\n                    check(edit==LocalLoadEdit.INVALID && acted && finalRead==read &&\n                        readbackElapsed>(receipt[\"discardElapsedMs\"]?.jsonPrimitive?.longOrNull?:5000L) && readbackElapsed<=5000L)\n                    correctionReceipt.with(\"readbackNullChildDiscard\" to receipt.with(\n                        \"oneDiscardOnly\" to JsonPrimitive(true),\"noAdditionalInputOrNavigation\" to JsonPrimitive(true),\n                        \"completeEqualReadbackPair\" to JsonPrimitive(true),\"finalExactEditedScope\" to JsonPrimitive(true),\n                        \"completedPairElapsedMs\" to JsonPrimitive(readbackElapsed)))\n                }?:correctionReceipt\n                record(edit.stage+\"-input-verified\",edit.inputReceipt to completeReadbackReceipt)",
    1
  ],
  [
    "                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to finalFailure)}",
    "                    val readbackFailure=readbackNullChildDiscard?.let{finalFailure.with(\"readbackNullChildDiscardDiagnostic\" to it)}?:finalFailure\n                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to readbackFailure)}",
    1
  ],
  [
    "            var lastHigherProof:JsonObject?=null;var armedHigherProof:JsonObject?=null",
    "            var lastHigherProof:JsonObject?=null;var armedHigherProof:JsonObject?=null\n            val focusedFailureGeometry=mutableListOf<JsonObject>()\n            var lastFocusedGeometry:JsonObject?=null;var lastFocusedGeometryShape:JsonObject?=null",
    1
  ],
  [
    "                note(if(ready)kind+\"_READY\" else kind+\"_NOT_READY\",obj(\n                    \"rawEditableCount\" to JsonPrimitive(rawFields.size),",
    "                if(focusedDefault && !ready){\n                    // Diagnostic only, from this already captured sample.\n                    // Keep original note sampling and readiness unchanged.\n                    val shape=obj(\"rootBounds\" to bounds(t.rootBounds),\n                        \"nativeBounds\" to (native?.let{bounds(it.bounds)}?:JsonNull),\n                        \"ownWindowBounds\" to (own?.let{bounds(it.rect)}?:JsonNull),\n                        \"fieldBounds\" to (field?.let{bounds(it.rect)}?:JsonNull),\n                        \"clipBounds\" to (clip?.let{bounds(it)}?:JsonNull),\n                        \"imeBounds\" to (imeWindow?.let{bounds(it.rect)}?:JsonNull),\n                        \"rootInNative\" to (native?.let{JsonPrimitive(contained(t.rootBounds,it.bounds))}?:JsonNull),\n                        \"rootInOwnWindow\" to (own?.let{JsonPrimitive(contained(t.rootBounds,it.rect))}?:JsonNull),\n                        \"freshOwnedNode\" to JsonPrimitive(freshNode),\"diagnosticOnly\" to JsonPrimitive(true))\n                    val sample=shape.with(\"elapsedMs\" to JsonPrimitive(SystemClock.elapsedRealtime()-started))\n                    if(shape!=lastFocusedGeometryShape && focusedFailureGeometry.size<7)focusedFailureGeometry+=sample\n                    lastFocusedGeometry=sample;lastFocusedGeometryShape=shape\n                }\n                note(if(ready)kind+\"_READY\" else kind+\"_NOT_READY\",obj(\n                    \"rawEditableCount\" to JsonPrimitive(rawFields.size),",
    1
  ],
  [
    "                        \"genuineDualImeAtReadback\" to JsonPrimitive(integratedDualImeReadback))else failure),failure=true)}",
    "                        \"genuineDualImeAtReadback\" to JsonPrimitive(integratedDualImeReadback))\n                        else if(focusedDefault && lastFocusedGeometry!=null)failure.with(\"focusedFailureGeometry\" to JsonArray(\n                            focusedFailureGeometry.toMutableList().apply{lastFocusedGeometry?.let{if(lastOrNull()!=it)add(it)}}))\n                        else failure),failure=true)}",
    1
  ]
]
READBACK_VALIDATOR_PROJECTION = [
  [
    "def verify_local_invalid_load_input(m,reveal,correction=False):",
    "READBACK_NULL_CHILD_FLAGS=frozenset({'priorCompleteReadyKeyExact','sameActualRefreshedChildAndParent',\n    'priorReciprocalRelationExact','sameBoundNativeDualImeAndEditedScope','nullSlotIdentityNotInferred',\n    'entirePartialReadDiscarded','oneDiscardOnly','noAdditionalInputOrNavigation',\n    'completeEqualReadbackPair','finalExactEditedScope'})\n\ndef verify_readback_null_child(m,readback_elapsed):\n    numbers={'priorInventoryCount','ascendedDepth','parentChildCount','priorChildIndex','missingChildIndex',\n        'discardElapsedMs','completedPairElapsedMs'}\n    assert type(m) is dict and set(m)==READBACK_NULL_CHILD_FLAGS|numbers|{'mode','discardAt','retainedTarget'}\n    assert all(m[k] is True for k in READBACK_NULL_CHILD_FLAGS) and all(type(m[k]) is int for k in numbers)\n    assert m['mode']=='INITIAL_INVALID_501' and m['discardAt'] in ('READBACK','FRESH_READBACK') and m['retainedTarget'] in ('list','load')\n    assert 2<=m['priorInventoryCount']<=256 and 0<=m['ascendedDepth']<40 and 1<=m['parentChildCount']<=2048\n    assert 0<=m['priorChildIndex']<m['parentChildCount'] and 0<=m['missingChildIndex']<m['parentChildCount']\n    assert 0<=m['discardElapsedMs']<m['completedPairElapsedMs']==readback_elapsed<=5000\n\ndef verify_local_invalid_load_input(m,reveal,correction=False):",
    1
  ],
  [
    "    if passive_correction_used:fields.add('correctionPassiveLabelContinuity')\n    assert type(m) is dict",
    "    if passive_correction_used:fields.add('correctionPassiveLabelContinuity')\n    readback_discard_used=not correction and 'readbackNullChildDiscard' in m\n    if readback_discard_used:fields.add('readbackNullChildDiscard')\n    assert type(m) is dict",
    1
  ],
  [
    "    if passive_correction_used:verify_correction_passive_continuity(m['correctionPassiveLabelContinuity'],m)\n    verify_higher_region",
    "    if passive_correction_used:verify_correction_passive_continuity(m['correctionPassiveLabelContinuity'],m)\n    if readback_discard_used:verify_readback_null_child(m['readbackNullChildDiscard'],m['readbackElapsedMs'])\n    verify_higher_region",
    1
  ],
  [
    "    verify_local_invalid_load_input(invalid,drag);tests+=1\n    refresh_flags=",
    "    verify_local_invalid_load_input(invalid,drag);tests+=1\n    # Missing slot is not presumed to be the known prior child. Only a\n    # completed exact later pair can validate this single read-only discard.\n    readback_null={**dict.fromkeys(READBACK_NULL_CHILD_FLAGS,True),'mode':'INITIAL_INVALID_501','discardAt':'READBACK',\n        'retainedTarget':'list','priorInventoryCount':32,'ascendedDepth':2,'parentChildCount':4,\n        'priorChildIndex':1,'missingChildIndex':3,'discardElapsedMs':10,'completedPairElapsedMs':100}\n    readback_complete=deepcopy(invalid);readback_complete['readbackNullChildDiscard']=readback_null\n    verify_local_invalid_load_input(readback_complete,drag);tests+=1\n    readback_fresh=deepcopy(readback_complete);readback_fresh['readbackNullChildDiscard'].update(\n        discardAt='FRESH_READBACK',retainedTarget='load',missingChildIndex=1)\n    verify_local_invalid_load_input(readback_fresh,drag);tests+=1\n    readback_bads=[]\n    for key in READBACK_NULL_CHILD_FLAGS:\n        bad=deepcopy(readback_complete);bad['readbackNullChildDiscard'][key]=False;readback_bads.append(bad)\n        bad=deepcopy(readback_complete);del bad['readbackNullChildDiscard'][key];readback_bads.append(bad)\n    for key,value in [('mode','CORRECTION_501_TO_14'),('discardAt','FOCUS'),('discardAt','ARMED'),('retainedTarget','root'),\n        ('retainedTarget','unknown'),('priorInventoryCount',257),('priorInventoryCount',1),('ascendedDepth',40),('ascendedDepth',-1),\n        ('parentChildCount',0),('parentChildCount',2049),('priorChildIndex',4),('missingChildIndex',-1),('missingChildIndex',4),\n        ('discardElapsedMs',100),('discardElapsedMs',-1),('completedPairElapsedMs',101),('completedPairElapsedMs',5001),\n        ('ascendedDepth',True),('unexpected',True)]:\n        bad=deepcopy(readback_complete);bad['readbackNullChildDiscard'][key]=value;readback_bads.append(bad)\n    for value in (None,[],[readback_null,readback_null]):\n        bad=deepcopy(readback_complete);bad['readbackNullChildDiscard']=value;readback_bads.append(bad)\n    for bad in readback_bads:\n        try:verify_local_invalid_load_input(bad,drag)\n        except (AssertionError,KeyError,TypeError):tests+=1\n        else:raise AssertionError('Incomplete, repeated or out-of-scope readback null-child discard accepted')\n    refresh_flags=",
    1
  ],
  [
    "    bad_correction=deepcopy(correction)\n    wrong_final_correction=deepcopy(correction)",
    "    bad_correction=deepcopy(correction)\n    wrong_readback_correction=deepcopy(correction);wrong_readback_correction['readbackNullChildDiscard']=readback_null\n    try:verify_local_invalid_load_input(wrong_readback_correction,drag,correction=True)\n    except (AssertionError,KeyError,TypeError):tests+=1\n    else:raise AssertionError('Initial501 readback discard accepted for correction input')\n    wrong_final_correction=deepcopy(correction)",
    1
  ]
]
readback_actual_s=s
readback_actual_v=v
for old,new,count in reversed(READBACK_SOURCE_PROJECTION):
    check(s.count(new)==count)
    s=s.replace(new,old)
check(sha256(s.encode()).hexdigest()=='0d47572cf37e6799f6689554288303df1a2f48f6297c6822dee8e2574f5a6218')
for old,new,count in reversed(READBACK_VALIDATOR_PROJECTION):
    check(v.count(new)==count)
    v=v.replace(new,old)
check(sha256(v.encode()).hexdigest()=='fc1e3b1a8a629ead47bb880422934d2dcdd490e461028aba56fca32605c59422')

# Closed exact inverse of the narrowly scoped correction selector and
# actual pre-tap/continuity receipts. Entire c72 Kotlin and validator
# must reconstruct byte-for-byte before any previous golden checks.
CORRECTION_PASSIVE_SOURCE_PROJECTION = [
  [
    "    private data class LocalCorrectionOrigin(val expected:RestState,val draft:JsonObject,val physicalReveals:Int,val navigationBefore:Int)",
    "    private data class LocalCorrectionOrigin(val expected:RestState,val draft:JsonObject,val physicalReveals:Int,val navigationBefore:Int)\n    private data class ExactCorrectionLoad(val origin:LocalCorrectionOrigin):(Node)->Boolean{\n        override fun invoke(n:Node)=LocalWorkoutField.THIRD_LOAD.exact(n)\n    }",
    1
  ],
  [
    "        val expected:RestState,val draft:JsonObject,val sources:Map<String,RetainedDragSource>,val edit:LocalLoadEdit=LocalLoadEdit.INVALID) {\n        fun recycle(){sources.values.forEach{it.source.recycle()}}\n    }",
    "        val expected:RestState,val draft:JsonObject,val sources:Map<String,RetainedDragSource>,val edit:LocalLoadEdit=LocalLoadEdit.INVALID,\n        val correctionPreLabel:RetainedDragSource?=null) {\n        fun recycle(){sources.values.forEach{it.source.recycle()};correctionPreLabel?.source?.recycle()}\n    }",
    1
  ],
  [
    "    private fun Tree.focusedWorkoutField(key:LocalWorkoutField,tap:FieldTapTarget,requireFocus:Boolean=true):FocusedWorkoutField? {",
    "    // Correction-only, on the same observed role-aware tree. Preserve\n    // generic direct action; only a proven same-rect passive literal may\n    // nominate the actual immediate parent, never the description action.\n    private fun Tree.correctionLoadControl():FocusedWorkoutField? {\n        val key=LocalWorkoutField.THIRD_LOAD\n        val labels=nodes.filter{it.visible && key.exact(it)}\n        val label=labels.singleOrNull()?:return null\n        val direct=action{key.exact(it)}\n        if(direct!=null)return if(direct==label)FocusedWorkoutField(key,windowId,direct,label)else null\n        val parent=nodes.singleOrNull{label.path.isNotEmpty() && it.path==label.path.dropLast(1)}?:return null\n        val list=listNode();val own=windows.singleOrNull{it.id==windowId}?:return null\n        val root=nodes.singleOrNull{it.path.isEmpty()}?:return null\n        val passiveProof=passiveDragActionProof(label,key.literal)\n        val role=parent.postDragRole\n        val exactPassive=passiveProof[\"admitted\"]==JsonPrimitive(true) &&\n            listOf(\"basePassiveRole\",\"exactDescriptionOnly\",\"fakeDescriptionClass\",\"leaf\",\"uniqueActionIds\")\n                .all{passiveProof[it]==JsonPrimitive(true)} &&\n            passiveProof[\"unexpectedActionCount\"]==JsonPrimitive(0) && passiveProof[\"inputFocusable\"]==JsonPrimitive(false) &&\n            passiveProof[\"inputFocusActionAdvertised\"]==JsonPrimitive(false)\n        val r=parent.rect\n        val full=contained(r,list.rect)\n        val partial=contained(r,rootBounds) && r.left>=list.rect.left && r.right<=list.rect.right &&\n            Rect.intersects(r,list.rect) && (r.top<list.rect.top)!=(r.bottom>list.rect.bottom)\n        val nested=nodes.any{it.path.size>parent.path.size && it.path.take(parent.path.size)==parent.path &&\n            (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)}\n        val focused=nodes.filter{it.focused}\n        val exactOwner=own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&\n            windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&\n            windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD} &&\n            root.rect==rootBounds && contained(rootBounds,own.rect) && contained(list.rect,rootBounds) &&\n            list.enabled && parent.path.size>list.path.size && parent.path.take(list.path.size)==list.path\n        val clear=windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,r)} &&\n            nodes.none{it.visible && it.dismissable && parent.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,r)}\n        val admitted=LocalKeyboardAdmission.correctionPassiveParent(labels.size,label.visible && label.enabled,\n            exactPassive,label.path==parent.path+label.path.last() && label.rect==r,\n            parent.visible && parent.enabled && parent.editable && parent.clickable && parent.actionClick &&\n                parent.text==\"501\" && role?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true,\n            !parent.scrollable && !parent.dismissable && !nested,focused.isEmpty() || focused.singleOrNull()==parent,\n            exactOwner,contained(r,rootBounds) && (full || partial) && r.width()/density>=48f && r.height()/density>=48f,clear)\n        return if(admitted)FocusedWorkoutField(key,windowId,parent,label)else null\n    }\n    private fun Tree.correctionPreField(target:Node):FocusedWorkoutField?{\n        val resolved=correctionLoadControl()?:return null\n        if(resolved.parent!=target)return null\n        if(resolved.direct)return resolved.takeIf{exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,target)}\n        return resolved.takeIf{contained(target.rect,listViewport())}\n    }\n    private fun Tree.focusedWorkoutField(key:LocalWorkoutField,tap:FieldTapTarget,requireFocus:Boolean=true):FocusedWorkoutField? {",
    1
  ],
  [
    "    private fun retainedActualFocus(root:AccessibilityNodeInfo,reps:AccessibilityNodeInfo,\n        window:Int,deadline:Long,expected:Boolean):Boolean {",
    "    private fun retainedActualFocus(root:AccessibilityNodeInfo,reps:AccessibilityNodeInfo,\n        window:Int,deadline:Long,expected:Boolean,expectedValue:String=\"10\"):Boolean {\n        check(expectedValue==\"10\" || expectedValue==\"501\")",
    1
  ],
  [
    "                    focus.text?.toString()==\"10\"\n            }finally{focus?.recycle()}",
    "                    focus.text?.toString()==expectedValue\n            }finally{focus?.recycle()}",
    1
  ],
  [
    "            fun correctionScope(c:LocalCorrectionOrigin,native:LocalActivityImeRoot,window:AndroidWindow):Boolean{\n                val auth=app.auth.scope()\n                return auth==accessibilityScope && auth.uid==uid && app.database.draft(uid)==c.draft &&\n                    c.expected.owner==uid && c.expected.capture==capture && c.expected.exercise==0 && c.expected.set==2 &&\n                    c.expected.duration==45L && c.expected.running && c.draft[\"submitted\"]==JsonPrimitive(false) &&\n                    c.draft[\"userId\"]==str(uid) && c.draft[\"captureId\"]==str(capture) && c.draft[\"routineId\"]==str(routine) &&\n                    app.database.pending(uid).isEmpty() && app.database.setting(uid,\"rest.default.duration\")==\"10\" &&\n                    physicalRevealCount==c.physicalReveals && accessibilityActionCount>=c.navigationBefore &&\n                    app.timer.state()?.let{focusedTimeline(it,c.expected)}==true && owned() &&\n                    onMain{a,vm->a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===window &&\n                        a.window.decorView===native.decor && native.decor.windowToken===native.token &&\n                        vm.state.account?.uid==uid && vm.state.ownerGeneration==auth.generation &&\n                        vm.editors.screen.value==\"session\" && !vm.state.busy && vm.state.draft==c.draft &&\n                        vm.state.restDefaultDuration==10L && vm.state.rest?.let{focusedTimeline(it,c.expected)}==true}\n            }\n            var physicalTapElapsedMs:Long?=null",
    "            var physicalTapElapsedMs:Long?=null",
    1
  ],
  [
    "        fun click(predicate:(Node)->Boolean",
    "        fun correctionRawScope(c:LocalCorrectionOrigin,auth:OwnerScope):Boolean=\n            auth==accessibilityScope && auth.uid==uid && app.database.draft(uid)==c.draft &&\n                c.expected.owner==uid && c.expected.capture==capture && c.expected.exercise==0 && c.expected.set==2 &&\n                c.expected.duration==45L && c.expected.running && c.draft[\"submitted\"]==JsonPrimitive(false) &&\n                c.draft[\"userId\"]==str(uid) && c.draft[\"captureId\"]==str(capture) && c.draft[\"routineId\"]==str(routine) &&\n                app.database.pending(uid).isEmpty() && app.database.setting(uid,\"rest.default.duration\")==\"10\" &&\n                physicalRevealCount==c.physicalReveals && accessibilityActionCount>=c.navigationBefore &&\n                app.timer.state()?.let{focusedTimeline(it,c.expected)}==true\n        fun correctionVmScope(c:LocalCorrectionOrigin,auth:OwnerScope,vm:GymViewModel):Boolean=\n            vm.state.account?.uid==uid && vm.state.ownerGeneration==auth.generation &&\n                vm.editors.screen.value==\"session\" && !vm.state.busy && vm.state.draft==c.draft &&\n                vm.state.restDefaultDuration==10L && vm.state.rest?.let{focusedTimeline(it,c.expected)}==true\n        fun correctionScope(c:LocalCorrectionOrigin,native:LocalActivityImeRoot,window:AndroidWindow):Boolean{\n            val auth=app.auth.scope()\n            return correctionRawScope(c,auth) && owned() &&\n                onMain{a,vm->a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===window &&\n                    a.window.decorView===native.decor && native.decor.windowToken===native.token && correctionVmScope(c,auth,vm)}\n        }\n        // Already inside the single existing reveal context sample.\n        fun correctionRevealScope(c:LocalCorrectionOrigin,vm:GymViewModel):Boolean{\n            val auth=app.auth.scope()\n            return correctionRawScope(c,auth) && correctionVmScope(c,auth,vm)\n        }\n        fun click(predicate:(Node)->Boolean",
    1
  ],
  [
    "            val traceStart=SystemClock.elapsedRealtime()\n            var stableCandidate",
    "            val correctionSelector=predicate as? ExactCorrectionLoad\n            if(correctionSelector!=null)check(BuildConfig.LOCAL_TIMER_QA && accessibilityNavigation && !focusedDefault && !normalProbe &&\n                workoutField==LocalWorkoutField.THIRD_LOAD && fieldTapTrace!=null && !modal && !homeDiagnostic && listTarget && minSize &&\n                report[\"localInvalidRefusal\"]?.jsonObject?.get(\"actualRefusalAndErrorDismissed\")==JsonPrimitive(true))\n            val traceStart=SystemClock.elapsedRealtime()\n            var stableCandidate",
    1
  ],
  [
    "                    val t=tree().also{observed=it}\n                    if(!needsStable)t.action(predicate)?.let{gapButtonInterior(t,predicate,it)}==true else {",
    "                    val t=(if(correctionSelector!=null)tree(postDragRoles=true)else tree()).also{observed=it}\n                    if(!needsStable)(if(correctionSelector!=null)t.correctionLoadControl()?.parent else t.action(predicate))?.let{gapButtonInterior(t,predicate,it)}==true else {",
    1
  ],
  [
    "            val first=tree().also{lastTapTree=it}\n            val firstResolved",
    "            val first=(if(correctionSelector!=null)tree(postDragRoles=true)else tree()).also{lastTapTree=it}\n            val firstCorrection=correctionSelector?.let{checkNotNull(first.correctionLoadControl())}\n            val firstResolved",
    1
  ],
  [
    "val target=firstResolved?.action ?: checkNotNull(first.action(predicate))",
    "val target=firstResolved?.action ?: firstCorrection?.parent ?: checkNotNull(first.action(predicate))",
    1
  ],
  [
    "            val last=tree().also{lastTapTree=it}\n            val lastResolved",
    "            val last=(if(correctionSelector!=null)tree(postDragRoles=true)else tree()).also{lastTapTree=it}\n            val lastCorrection=correctionSelector?.let{checkNotNull(last.correctionLoadControl())}\n            val lastResolved",
    1
  ],
  [
    "val n=lastResolved?.action ?: checkNotNull(last.action(predicate))",
    "val n=lastResolved?.action ?: lastCorrection?.parent ?: checkNotNull(last.action(predicate))",
    1
  ],
  [
    "                check(target.path==n.path && first.exactPreWorkoutField(workoutField,target) &&\n                    last.exactPreWorkoutField(workoutField,n)){\"Exact workout field changed before single tap\"}",
    "                if(correctionSelector!=null && (firstCorrection?.direct==false || lastCorrection?.direct==false)){\n                    val before=checkNotNull(firstCorrection);val after=checkNotNull(lastCorrection)\n                    check(!before.direct && !after.direct && before==after &&\n                        first.correctionPreField(target)==before && last.correctionPreField(n)==after){\n                        \"Exact correction passive label/parent changed before single tap\"}\n                }else check(target.path==n.path && first.exactPreWorkoutField(workoutField,target) &&\n                    last.exactPreWorkoutField(workoutField,n)){\"Exact workout field changed before single tap\"}",
    1
  ],
  [
    "            check(postRemovalAddGeneration==null || accessibilityNavigation",
    "            val correctionSelector=predicate as? ExactCorrectionLoad\n            if(correctionSelector!=null)check(BuildConfig.LOCAL_TIMER_QA && accessibilityNavigation && !focusedDefault && !normalProbe &&\n                expectedRow==null && postRemovalAddGeneration==null &&\n                report[\"localInvalidRefusal\"]?.jsonObject?.get(\"actualRefusalAndErrorDismissed\")==JsonPrimitive(true))\n            check(postRemovalAddGeneration==null || accessibilityNavigation",
    1
  ],
  [
    "                RevealContext(vm.state.account?.uid==uid",
    "                val correctionReady=if(correctionSelector!=null)correctionRevealScope(correctionSelector.origin,vm)else true\n                RevealContext(vm.state.account?.uid==uid",
    1
  ],
  [
    "                    if(hardenedPhysicalGap)runCatching{physicalGapWindow(a,vm,rect)}.getOrNull()else null)\n            }",
    "                    if(hardenedPhysicalGap)runCatching{physicalGapWindow(a,vm,rect)}.getOrNull()else null,correctionReady)\n            }",
    1
  ],
  [
    "val t=try{tree()}catch(e:ActiveRootUnavailable){",
    "val t=try{if(correctionSelector!=null)tree(postDragRoles=true)else tree()}catch(e:ActiveRootUnavailable){",
    1
  ],
  [
    "val found=if(gapSelector!=null)gapBefore?.action else t.action(predicate)",
    "val found=if(gapSelector!=null)gapBefore?.action else if(correctionSelector!=null)t.correctionLoadControl()?.parent else t.action(predicate)",
    1
  ],
  [
    "val next=try{tree()}catch(e:ActiveRootUnavailable){",
    "val next=try{if(correctionSelector!=null)tree(postDragRoles=true)else tree()}catch(e:ActiveRootUnavailable){",
    1
  ],
  [
    "val nextFound=if(gapSelector!=null)nextGap?.action else next.action(predicate)",
    "val nextFound=if(gapSelector!=null)nextGap?.action else if(correctionSelector!=null)next.correctionLoadControl()?.parent else next.action(predicate)",
    1
  ],
  [
    "val after=try{tree()}catch(e:ActiveRootUnavailable){",
    "val after=try{if(correctionSelector!=null)tree(postDragRoles=true)else tree()}catch(e:ActiveRootUnavailable){",
    1
  ],
  [
    "val afterFound=if(gapSelector!=null)afterGap?.action else after.action(predicate)",
    "val afterFound=if(gapSelector!=null)afterGap?.action else if(correctionSelector!=null)after.correctionLoadControl()?.parent else after.action(predicate)",
    1
  ],
  [
    "val sameGeneration:Boolean=true,val imeClear:Boolean=true,val physicalGapWindow:PhysicalGapWindow?=null) {",
    "val sameGeneration:Boolean=true,val imeClear:Boolean=true,val physicalGapWindow:PhysicalGapWindow?=null,val correctionReady:Boolean=true) {",
    1
  ],
  [
    "val scoped get()=sameOwner && sameCapture && session && sameGeneration",
    "val scoped get()=sameOwner && sameCapture && session && sameGeneration && correctionReady",
    1
  ],
  [
    "            val field=label(\"Ejercicio 1, Serie \"+(set+1)+\", \"+if(load)\"Carga kg\" else \"Repeticiones\")",
    "            val field=if(correction!=null){\n                check(BuildConfig.LOCAL_TIMER_QA && report[\"localInvalidRefusal\"]?.jsonObject?.get(\"actualRefusalAndErrorDismissed\")==JsonPrimitive(true))\n                ExactCorrectionLoad(correction)\n            }else label(\"Ejercicio 1, Serie \"+(set+1)+\", \"+if(load)\"Carga kg\" else \"Repeticiones\")",
    1
  ],
  [
    "val current=runCatching{tree().action(field)}.getOrNull()",
    "val current=runCatching{if(correction!=null)tree(postDragRoles=true).correctionLoadControl()?.parent else tree().action(field)}.getOrNull()",
    1
  ],
  [
    "    private fun ordinaryDragSourceAgrees(t:Tree,target:Node,kept:Map<String,RetainedDragSource>,deadline:Long):Boolean{",
    "    // A pre-tap passive label is held apart from the root/list/editable.\n    // The later genuine focus representation is not required to keep\n    // this child in the retained-source map.\n    private fun correctionPassiveAgrees(t:Tree,field:FocusedWorkoutField,hand:LocalInvalidLoadHandoff,deadline:Long):Boolean{\n        val held=hand.correctionPreLabel?:return field.direct\n        if(hand.edit!=LocalLoadEdit.CORRECTION || field.direct || field.label!=held.original || field.key!=LocalWorkoutField.THIRD_LOAD)return false\n        val root=checkNotNull(hand.sources[\"root\"]);val load=checkNotNull(hand.sources[\"load\"])\n        if(!currentPassiveRepsLabel(load.source,held.source,field.label,t.windowId,deadline,t.listViewport(),true,LocalWorkoutField.THIRD_LOAD) ||\n            !retainedActualFocus(root.source,load.source,t.windowId,deadline,field.parent.focused,\"501\"))return false\n        val current=AccessibilityNodeInfo.obtain(load.source)\n        try{\n            refreshedDragNode(current,t.windowId,deadline)\n            return current==load.source && dragNode(current,field.parent.path)==field.parent\n        }finally{current.recycle()}\n    }\n    private fun ordinaryDragSourceAgrees(t:Tree,target:Node,kept:Map<String,RetainedDragSource>,deadline:Long):Boolean{",
    1
  ],
  [
    "            if(correction!=null)check(invalidHandoff==null && workoutField==LocalWorkoutField.THIRD_LOAD && value==\"14\" &&\n                !traceThirdLoad && !modal && accessibilityNavigation && !focusedDefault && !normalProbe && BuildConfig.LOCAL_TIMER_QA &&\n                report[\"localInvalidRefusal\"]?.jsonObject?.get(\"actualRefusalAndErrorDismissed\")==JsonPrimitive(true))",
    "            if(correction!=null)check(invalidHandoff==null && workoutField==LocalWorkoutField.THIRD_LOAD && value==\"14\" &&\n                !traceThirdLoad && !modal && accessibilityNavigation && !focusedDefault && !normalProbe && BuildConfig.LOCAL_TIMER_QA &&\n                predicate is ExactCorrectionLoad && predicate.origin===correction &&\n                report[\"localInvalidRefusal\"]?.jsonObject?.get(\"actualRefusalAndErrorDismissed\")==JsonPrimitive(true))\n            if(predicate is ExactCorrectionLoad)check(predicate.origin===correction)",
    1
  ],
  [
    "                        val key=LocalWorkoutField.THIRD_LOAD\n                        val exact=fresh.nodes.single{it.visible && key.exact(it)}\n                        val native=checkNotNull(localActivityImeRoot(originalWindow))",
    "                        val key=LocalWorkoutField.THIRD_LOAD\n                        val previous=checkNotNull(tree.correctionLoadControl())\n                        val resolved=checkNotNull(fresh.correctionLoadControl())\n                        val exact=if(resolved.direct)fresh.nodes.single{it.visible && key.exact(it)}else resolved.parent\n                        val exactPre=if(resolved.direct)previous.direct && fresh.exactPreWorkoutField(key,exact)\n                            else previous==resolved && fresh.correctionPreField(exact)==resolved\n                        val native=checkNotNull(localActivityImeRoot(originalWindow))",
    1
  ],
  [
    "                        check(fresh.exactPreWorkoutField(key,exact) && exact.path==node.path && exact.rect==node.rect &&",
    "                        check(exactPre && exact.path==node.path && exact.rect==node.rect &&",
    1
  ],
  [
    "                        val sources=retainDragSources(fresh,linkedMapOf(\"root\" to fresh.nodes.single{it.path.isEmpty()},\"list\" to list,\"load\" to exact),physicalDeadline)\n                        correctionHand=LocalInvalidLoadHandoff(native,nativeWindow,correction.expected,correction.draft,sources,LocalLoadEdit.CORRECTION)",
    "                        val targets=linkedMapOf(\"root\" to fresh.nodes.single{it.path.isEmpty()},\"list\" to list,\"load\" to exact)\n                        if(!resolved.direct)targets[\"correctionLabel\"]=resolved.label\n                        val sources=retainDragSources(fresh,targets,physicalDeadline)\n                        val candidate=LocalInvalidLoadHandoff(native,nativeWindow,correction.expected,correction.draft,\n                            sources.filterKeys{it!=\"correctionLabel\"},LocalLoadEdit.CORRECTION,sources[\"correctionLabel\"])\n                        try{\n                            check(correctionPassiveAgrees(fresh,resolved,candidate,physicalDeadline))\n                            correctionHand=candidate\n                        }catch(e:Throwable){candidate.recycle();throw e}",
    1
  ],
  [
    "                        val fresh=tree(false,originalWindow,postDragRoles=true)\n                        val exact=fresh.nodes.single{LocalWorkoutField.THIRD_LOAD.exact(it)}\n                        check(fresh.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,exact) && exact.path==node.path && exact.rect==node.rect &&\n                            exact.text==hand.edit.before && ordinaryDragSourceAgrees(fresh,exact,hand.sources,physicalDeadline))",
    "                        val fresh=tree(false,originalWindow,postDragRoles=true)\n                        val resolved=if(correction!=null)checkNotNull(fresh.correctionLoadControl())else null\n                        val exact=if(resolved?.direct==false)resolved.parent else fresh.nodes.single{LocalWorkoutField.THIRD_LOAD.exact(it)}\n                        val exactPre=if(resolved?.direct==false)fresh.correctionPreField(exact)==resolved\n                            else fresh.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,exact)\n                        check(exactPre && exact.path==node.path && exact.rect==node.rect &&\n                            exact.text==hand.edit.before && ordinaryDragSourceAgrees(fresh,exact,hand.sources,physicalDeadline) &&\n                            (resolved==null || correctionPassiveAgrees(fresh,resolved,hand,physicalDeadline)))",
    1
  ],
  [
    "                        val armedPhysical=tree(false,originalWindow,postDragRoles=true)\n                        val actual=armedPhysical.nodes.single{LocalWorkoutField.THIRD_LOAD.exact(it)}\n                        val actualWindow=armedPhysical.windows.single{it.id==originalWindow}\n                        check(armedPhysical.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,actual) &&\n                            actual.path==node.path && actual.rect==node.rect && actual.text==hand.edit.before &&\n                            ordinaryDragSourceAgrees(armedPhysical,actual,hand.sources,physicalDeadline) &&",
    "                        val armedPhysical=tree(false,originalWindow,postDragRoles=true)\n                        val armedResolved=if(correction!=null)checkNotNull(armedPhysical.correctionLoadControl())else null\n                        val actual=if(armedResolved?.direct==false)armedResolved.parent else armedPhysical.nodes.single{LocalWorkoutField.THIRD_LOAD.exact(it)}\n                        val armedExactPre=if(armedResolved?.direct==false)armedPhysical.correctionPreField(actual)==armedResolved\n                            else armedPhysical.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,actual)\n                        val actualWindow=armedPhysical.windows.single{it.id==originalWindow}\n                        check(armedExactPre &&\n                            actual.path==node.path && actual.rect==node.rect && actual.text==hand.edit.before &&\n                            ordinaryDragSourceAgrees(armedPhysical,actual,hand.sources,physicalDeadline) &&\n                            (armedResolved==null || correctionPassiveAgrees(armedPhysical,armedResolved,hand,physicalDeadline)) &&",
    1
  ],
  [
    "                                    checkNotNull(finalSources[\"load\"]).node==actual)\n                            }finally{finalSources.values.forEach{it.source.recycle()}}",
    "                                    checkNotNull(finalSources[\"load\"]).node==actual &&\n                                    correctionPassiveAgrees(armedPhysical,checkNotNull(armedResolved),hand,physicalDeadline))\n                            }finally{finalSources.values.forEach{it.source.recycle()}}",
    1
  ],
  [
    "                    report=report.with(\"localLoadCorrectionPhysical\" to obj(\n                        \"onePhysicalTap\"",
    "                    val correctionPhysical=obj(\n                        \"onePhysicalTap\"",
    1
  ],
  [
    "                        \"listBounds\" to bounds(checkNotNull(hand.sources[\"list\"]).original.rect),\"fieldBounds\" to bounds(actualTap.rect)))\n                }\n                val result=typeLocalInvalidLoad",
    "                        \"listBounds\" to bounds(checkNotNull(hand.sources[\"list\"]).original.rect),\"fieldBounds\" to bounds(actualTap.rect))\n                    val passive=hand.correctionPreLabel\n                    report=report.with(\"localLoadCorrectionPhysical\" to if(passive!=null)correctionPhysical.with(\n                        \"passiveCorrectionPreTap\" to obj(\"mode\" to str(\"CORRECTION_501_TO_14\"),\"exactUniqueImmediatePassiveLabel\" to JsonPrimitive(true),\n                            \"wholeSameRectParent501\" to JsonPrimitive(true),\"actualRetainedParentAndLabelAcrossPreTap\" to JsonPrimitive(true),\n                            \"actualNoOtherFocus\" to JsonPrimitive(true),\"actualReciprocalLabelAfterFinalScope\" to JsonPrimitive(true),\n                            \"onePhysicalParentTap\" to JsonPrimitive(true),\"noLabelAction\" to JsonPrimitive(true),\n                            \"labelBounds\" to bounds(passive.original.rect),\"parentBounds\" to bounds(actualTap.rect),\n                            \"passiveActions\" to passiveDragActionProof(passive.original,LocalWorkoutField.THIRD_LOAD.literal)))else correctionPhysical)\n                }\n                val result=typeLocalInvalidLoad",
    1
  ],
  [
    "            val labelCopies=mutableListOf<AccessibilityNodeInfo>()\n            var boundLabel:AccessibilityNodeInfo?=null;var boundPassive:Boolean?=null",
    "            val labelCopies=mutableListOf<AccessibilityNodeInfo>()\n            val correctionSeed=hand.correctionPreLabel\n            check(correctionSeed==null || edit==LocalLoadEdit.CORRECTION)\n            var boundLabel:AccessibilityNodeInfo?=correctionSeed?.let{AccessibilityNodeInfo.obtain(it.source).also{copy->labelCopies+=copy}}\n            var boundPassive:Boolean?=if(correctionSeed!=null)true else null\n            var correctionSeedFirstMode:String?=null",
    1
  ],
  [
    "                    lastTree=t;lastOwn=own;lastKeyboard=keyboard;lastClip=clip\n                    val readyKey=LocalInvalidInputKey",
    "                    if(correctionSeed!=null && correctionSeedFirstMode==null)\n                        correctionSeedFirstMode=if(passive)\"passive\"else \"direct\"\n                    lastTree=t;lastOwn=own;lastKeyboard=keyboard;lastClip=clip\n                    val readyKey=LocalInvalidInputKey",
    1
  ],
  [
    "                record(edit.stage+\"-input-verified\",edit.inputReceipt to if(checkedFinalReceipt!=null)dismissalReceipt.with(\n                    \"finalViewportDiscardCount\" to JsonPrimitive(1),\"finalViewportDiscard\" to checkedFinalReceipt)else dismissalReceipt)",
    "                val viewportReceipt=if(checkedFinalReceipt!=null)dismissalReceipt.with(\n                    \"finalViewportDiscardCount\" to JsonPrimitive(1),\"finalViewportDiscard\" to checkedFinalReceipt)else dismissalReceipt\n                val correctionReceipt=if(correctionSeed!=null)viewportReceipt.with(\"correctionPassiveLabelContinuity\" to obj(\n                    \"mode\" to str(\"CORRECTION_501_TO_14\"),\"seededFromExactRetainedPreTapPassiveLabel\" to JsonPrimitive(true),\n                    \"existingActualSameParentLabelContinuity\" to JsonPrimitive(true),\"sameModeSourceRequired\" to JsonPrimitive(true),\n                    \"firstObservedLabelMode\" to str(checkNotNull(correctionSeedFirstMode)),\n                    \"armedLabelMode\" to str(if(checkNotNull(accepted).label.path==checkNotNull(accepted).field.path)\"direct\"else \"passive\"),\n                    \"readbackLabelMode\" to str(if(read.label.path==read.field.path)\"direct\"else \"passive\")))else viewportReceipt\n                record(edit.stage+\"-input-verified\",edit.inputReceipt to correctionReceipt)",
    1
  ],
  [
    "        val admitted=LocalKeyboardAdmission.correctionPassiveParent(labels.size,label.visible && label.enabled,\n            exactPassive,label.path==parent.path+label.path.last() && label.rect==r,\n            parent.visible && parent.enabled && parent.editable && parent.clickable && parent.actionClick &&\n                parent.text==\"501\" && role?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true,\n            !parent.scrollable && !parent.dismissable && !nested,focused.isEmpty() || focused.singleOrNull()==parent,",
    "        val clearParentRole=role!=null && !parent.scrollable && !parent.dismissable && role.actions.none{it in setOf(\n            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,\n            android.R.id.accessibilityActionScrollUp,android.R.id.accessibilityActionScrollDown,\n            android.R.id.accessibilityActionScrollLeft,android.R.id.accessibilityActionScrollRight,AccessibilityNodeInfo.ACTION_DISMISS)}\n        val admitted=LocalKeyboardAdmission.correctionPassiveParent(labels.size,label.visible && label.enabled,\n            exactPassive,label.path==parent.path+label.path.last() && label.rect==r,\n            parent.visible && parent.enabled && parent.editable && parent.clickable && parent.actionClick &&\n                parent.text==\"501\" && role?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true,\n            clearParentRole && !nested,focused.isEmpty() || focused.singleOrNull()==parent,",
    1
  ]
]
CORRECTION_PASSIVE_VALIDATOR_PROJECTION = [
  [
    "def verify_local_invalid_load_input(m,reveal,correction=False):",
    "PASSIVE_CORRECTION_PHYSICAL_FLAGS=frozenset({'exactUniqueImmediatePassiveLabel','wholeSameRectParent501',\n    'actualRetainedParentAndLabelAcrossPreTap','actualNoOtherFocus','actualReciprocalLabelAfterFinalScope',\n    'onePhysicalParentTap','noLabelAction'})\nPASSIVE_CORRECTION_INPUT_FLAGS=frozenset({'seededFromExactRetainedPreTapPassiveLabel','existingActualSameParentLabelContinuity',\n    'sameModeSourceRequired'})\n\n\ndef verify_correction_passive_physical(m,target):\n    assert type(m) is dict and set(m)==PASSIVE_CORRECTION_PHYSICAL_FLAGS|{'mode','labelBounds','parentBounds','passiveActions'}\n    assert m['mode']=='CORRECTION_501_TO_14' and all(m[k] is True for k in PASSIVE_CORRECTION_PHYSICAL_FLAGS)\n    assert m['labelBounds']==m['parentBounds']==target\n    actions=m['passiveActions']\n    verify_passive_description_actions(actions)\n    assert all(actions[k] is True for k in ('basePassiveRole','exactDescriptionOnly','fakeDescriptionClass','leaf','uniqueActionIds'))\n    assert type(actions['unexpectedActionCount']) is int and actions['unexpectedActionCount']==0\n    assert actions['inputFocusable'] is False and actions['inputFocusActionAdvertised'] is False\n\n\ndef verify_correction_passive_continuity(m,input_receipt):\n    assert type(m) is dict and set(m)==PASSIVE_CORRECTION_INPUT_FLAGS|{'mode','firstObservedLabelMode','armedLabelMode','readbackLabelMode'}\n    assert m['mode']=='CORRECTION_501_TO_14' and all(m[k] is True for k in PASSIVE_CORRECTION_INPUT_FLAGS)\n    assert m['firstObservedLabelMode'] in ('direct','passive')\n    assert m['armedLabelMode']==input_receipt['armedLabelMode'] and m['readbackLabelMode']==input_receipt['readbackLabelMode']\n\n\ndef verify_local_invalid_load_input(m,reveal,correction=False):",
    1
  ],
  [
    "    if final_viewport_used:fields|=final_viewport_fields\n    assert type(m) is dict",
    "    if final_viewport_used:fields|=final_viewport_fields\n    passive_correction_used=correction and 'correctionPassiveLabelContinuity' in m\n    if passive_correction_used:fields.add('correctionPassiveLabelContinuity')\n    assert type(m) is dict",
    1
  ],
  [
    "    assert m['currentRectChangedFromPhysicalTap']==(m['readbackBounds']!=m['physicalTapBounds'])\n    verify_higher_region",
    "    assert m['currentRectChangedFromPhysicalTap']==(m['readbackBounds']!=m['physicalTapBounds'])\n    if passive_correction_used:verify_correction_passive_continuity(m['correctionPassiveLabelContinuity'],m)\n    verify_higher_region",
    1
  ],
  [
    "    assert type(physical) is dict and set(physical)==flags|fields and all(physical[k] is True for k in flags)\n    assert type(physical['elapsedMs'])",
    "    passive_used='passiveCorrectionPreTap' in physical\n    if passive_used:fields.add('passiveCorrectionPreTap')\n    assert type(physical) is dict and set(physical)==flags|fields and all(physical[k] is True for k in flags)\n    assert type(physical['elapsedMs'])",
    1
  ],
  [
    "    input_receipt=report['localLoadCorrectionInput']\n    anchor={'afterTarget':target,'density':density}\n    verify_local_invalid_load_input(input_receipt,anchor,correction=True)",
    "    input_receipt=report['localLoadCorrectionInput']\n    anchor={'afterTarget':target,'density':density}\n    assert passive_used==('correctionPassiveLabelContinuity' in input_receipt)\n    if passive_used:verify_correction_passive_physical(physical['passiveCorrectionPreTap'],target)\n    verify_local_invalid_load_input(input_receipt,anchor,correction=True)",
    1
  ],
  [
    "    correction_clear=deepcopy(correction_report)",
    "    passive_physical={**dict.fromkeys(PASSIVE_CORRECTION_PHYSICAL_FLAGS,True),'mode':'CORRECTION_501_TO_14',\n        'labelBounds':new,'parentBounds':new,'passiveActions':deepcopy(selection_proof)}\n    continuity={**dict.fromkeys(PASSIVE_CORRECTION_INPUT_FLAGS,True),'mode':'CORRECTION_501_TO_14',\n        'firstObservedLabelMode':'passive','armedLabelMode':correction['armedLabelMode'],'readbackLabelMode':correction['readbackLabelMode']}\n    passive_report=deepcopy(correction_report)\n    passive_report['localLoadCorrectionPhysical']['passiveCorrectionPreTap']=passive_physical\n    passive_report['localLoadCorrectionInput']['correctionPassiveLabelContinuity']=continuity\n    verify_local_load_correction(passive_report,correction_field);tests+=1\n    natural_transition=deepcopy(passive_report)\n    natural_transition['localLoadCorrectionInput']['correctionPassiveLabelContinuity']['firstObservedLabelMode']='direct'\n    verify_local_load_correction(natural_transition,correction_field);tests+=1\n    passive_bads=[]\n    for k in PASSIVE_CORRECTION_PHYSICAL_FLAGS:\n        bad=deepcopy(passive_report);bad['localLoadCorrectionPhysical']['passiveCorrectionPreTap'][k]=False;passive_bads.append(bad)\n    for k in PASSIVE_CORRECTION_INPUT_FLAGS:\n        bad=deepcopy(passive_report);bad['localLoadCorrectionInput']['correctionPassiveLabelContinuity'][k]=False;passive_bads.append(bad)\n    for k,val in [('mode','INVALID'),('labelBounds',[new[0]+1,new[1],new[2],new[3]]),('parentBounds',[new[0],new[1],new[2]-1,new[3]]),\n        ('passiveActions',None),('unexpected',True)]:\n        bad=deepcopy(passive_report);bad['localLoadCorrectionPhysical']['passiveCorrectionPreTap'][k]=val;passive_bads.append(bad)\n    for k,val in [('mode','INVALID'),('firstObservedLabelMode','unknown'),('armedLabelMode','direct' if continuity['armedLabelMode']=='passive' else 'passive'),\n        ('readbackLabelMode','direct' if continuity['readbackLabelMode']=='passive' else 'passive'),('unexpected',True)]:\n        bad=deepcopy(passive_report);bad['localLoadCorrectionInput']['correctionPassiveLabelContinuity'][k]=val;passive_bads.append(bad)\n    for k,val in [('exactDescriptionOnly',False),('fakeDescriptionClass',False),('leaf',False),('inputFocusable',True),\n        ('inputFocusActionAdvertised',True),('unexpectedActionCount',1),('forbiddenSetText',True),('forbiddenClickOrLongClick',True),\n        ('forbiddenClipboard',True),('forbiddenDismiss',True),('forbiddenScroll',True),('uniqueActionIds',False)]:\n        bad=deepcopy(passive_report);bad['localLoadCorrectionPhysical']['passiveCorrectionPreTap']['passiveActions'][k]=val;passive_bads.append(bad)\n    for receipt,key in [('localLoadCorrectionPhysical','passiveCorrectionPreTap'),('localLoadCorrectionInput','correctionPassiveLabelContinuity')]:\n        bad=deepcopy(passive_report);del bad[receipt][key];passive_bads.append(bad)\n        bad=deepcopy(passive_report);bad[receipt][key]=None;passive_bads.append(bad)\n    for bad in passive_bads:\n        try:verify_local_load_correction(bad,correction_field)\n        except (AssertionError,KeyError,TypeError):tests+=1\n        else:raise AssertionError('Incomplete/cross-mode passive correction identity or continuity accepted')\n    wrong_mode=deepcopy(invalid);wrong_mode['correctionPassiveLabelContinuity']=continuity\n    try:verify_local_invalid_load_input(wrong_mode,drag)\n    except (AssertionError,KeyError,TypeError):tests+=1\n    else:raise AssertionError('Initial INVALID input accepted correction-only passive proof')\n    correction_clear=deepcopy(correction_report)",
    1
  ]
]
correction_actual_s=s
correction_actual_v=v
# Kotlin function-body statement scopes bind local names in declaration
# order. Lift only the exact existing timeline helper before the first
# correction caller; restore its original location for the full inverse.
actual_timeline_start=s.index('        fun focusedTimeline(')
actual_timeline_end=s.index('        fun correctionRawScope(',actual_timeline_start)
exact_timeline=s[actual_timeline_start:actual_timeline_end]
check(s.count('        fun focusedTimeline(')==1)
check(sha256(exact_timeline.encode()).hexdigest()=="6e42e074426416ab707312c454d092ff22762fc7f952e66f057f0aeb9cd2a9ac")
check(actual_timeline_start<actual_timeline_end<s.index('        fun correctionVmScope('))
check(s.count('        // The only local input phase that follows a verified 501 reveal.\n')==1)
s=s[:actual_timeline_start]+s[actual_timeline_end:]
s=s.replace('        // The only local input phase that follows a verified 501 reveal.\n',
    exact_timeline+'        // The only local input phase that follows a verified 501 reveal.\n')
for old,new,count in reversed(CORRECTION_PASSIVE_SOURCE_PROJECTION):
    check(s.count(new)==count)
    s=s.replace(new,old)
check(sha256(s.encode()).hexdigest()=="5d8196e57a35b4310db8754d7387a3ac7694a1243fc94c44b2732de93f210279")
for old,new,count in reversed(CORRECTION_PASSIVE_VALIDATOR_PROJECTION):
    check(v.count(new)==count)
    v=v.replace(new,old)
check(sha256(v.encode()).hexdigest()=="147ae241b40385c739366db914d7e7f7907469bf41f5ec0c2836ed7b9e9db46b")

# Only the explicit paired checkpoint cut, with exact inverse projection
# to 5b0. All prior FINAL proof and immutable historical controls follow.
PAIRED_VIEWPORT_PROJECTION = [
  [
    "            var lastReadyElapsed:Long?=null\n            data class FinalViewportLock",
    "            var lastReadyElapsed:Long?=null\n            // The one exact prior complete ready inventory has a passive\n            // checkpoint identity. Neither a mismatch nor another stage\n            // can synthesize a coherent FOCUS/FINAL predecessor.\n            var lastReadyStage:InitialViewportReadyStage?=null\n            data class FinalViewportLock",
    1
  ],
  [
    "                    val finalViewportScope=edit==LocalLoadEdit.INVALID && stage==\"FINAL\" && !reading && !acted &&",
    "                    val finalViewportScope=edit==LocalLoadEdit.INVALID &&\n                        LocalKeyboardAdmission.finalViewportStagePair(stage,lastReadyStage?.name) && !reading && !acted &&",
    1
  ],
  [
    "                    if(edit==LocalLoadEdit.INVALID && stage==\"FINAL\" && !reading && !acted && !sameContext){",
    "                    if(edit==LocalLoadEdit.INVALID && (stage==\"FINAL\" || stage==\"ARMED\") && !reading && !acted && !sameContext){",
    1
  ],
  [
    "\"eligibleInitialFinal\" to JsonPrimitive(finalViewportScope),\"sameRetainedListSource\"",
    " \"eligiblePairedInitialPreAction\" to JsonPrimitive(finalViewportScope),\"discardAt\" to str(stage),\n                            \"priorReadyStage\" to (lastReadyStage?.name?.let{str(it)}?:JsonNull),\"sameRetainedListSource\"",
    1
  ],
  [
    "                            // not sufficient once FINAL had a stable key.",
    "                            // not sufficient at paired FINAL/ARMED after a stable key.",
    1
  ],
  [
    "val finalProof=obj(\"sharedViewportProof\" to proof,\"initialInvalidFinalOnly\" to JsonPrimitive(finalViewportScope),",
    "val finalProof=obj(\"sharedViewportProof\" to proof,\"pairedInitialInvalidPreActionOnly\" to JsonPrimitive(finalViewportScope),\n                                \"discardAt\" to str(stage),\"priorReadyStage\" to str(checkNotNull(lastReadyStage).name),",
    1
  ],
  [
    "note(\"FINAL_VIEWPORT_DISCARD\",finalProof)\n                            check(admitted){\"Local501 FINAL mismatch not solely a proven list bottom transition\"}",
    "note(stage+\"_VIEWPORT_DISCARD\",finalProof)\n                            check(admitted){\"Local501 paired pre-action mismatch not solely a proven list bottom transition\"}",
    1
  ],
  [
    "                        if(priorReadyKey!=null)lastReadyElapsed=SystemClock.elapsedRealtime()-started",
    "                        if(priorReadyKey!=null){\n                            lastReadyElapsed=SystemClock.elapsedRealtime()-started\n                            lastReadyStage=when(stage){\n                                \"FOCUS\"->InitialViewportReadyStage.FOCUS\n                                \"FINAL\"->InitialViewportReadyStage.FINAL\n                                \"ARMED\"->InitialViewportReadyStage.ARMED\n                                else->null\n                            }\n                        }else lastReadyStage=null",
    1
  ],
  [
    "                        accepted==priorReadyKey && finalViewportLock?.key==reobserve.exactKey && SystemClock.elapsedRealtime()<stable.deadline)",
    "                        accepted==priorReadyKey && finalViewportLock?.key==reobserve.exactKey &&\n                        LocalKeyboardAdmission.finalViewportStagePair(reobserve.receipt[\"discardAt\"]?.jsonPrimitive?.contentOrNull,lastReadyStage?.name) &&\n                        reobserve.receipt[\"priorReadyStage\"]==str(checkNotNull(lastReadyStage).name) && SystemClock.elapsedRealtime()<stable.deadline)",
    1
  ]
]
paired_actual_s=s
pa=s.index('        fun typeLocalInvalidLoad(');pb=s.index('        fun fieldValue(',pa)
paired_base=s[pa:pb]
for old,new,count in reversed(PAIRED_VIEWPORT_PROJECTION):
    check(paired_base.count(new)==count)
    paired_base=paired_base.replace(new,old)
check(sha256(paired_base.encode()).hexdigest()=="49efdaf121b71b03ce5affc0c2f651696b5769b121e393564992c55aecac77c8")
s=s[:pa]+paired_base+s[pb:]

# Closed inverse projection: every reviewed prior FOCUS, correction,
# timing, compound and action line must reconstruct exact 439ef.
FINAL_VIEWPORT_PROJECTION = [
  [
    "            var lastReadyElapsed:Long?=null\n            fun readOnlyRecoveryCount()=preActionRearms.size+peripheralRecoveries.size+focusViewportDiscards.size+\n                focusRefreshRecoveries.size+focusDismissalDiscards.size",
    "            var lastReadyElapsed:Long?=null\n            data class FinalViewportLock(val key:LocalInvalidInputKey,val inventory:ScopedOwnedInventory,\n                val windows:Set<Window>,val clip:Rect)\n            var finalViewportLock:FinalViewportLock?=null\n            var finalViewportReceipt:JsonObject?=null;var finalViewportDiagnostic:JsonObject?=null\n            var finalViewportLockChecks=0\n            fun readOnlyRecoveryCount()=preActionRearms.size+peripheralRecoveries.size+focusViewportDiscards.size+\n                focusRefreshRecoveries.size+focusDismissalDiscards.size+(if(finalViewportReceipt!=null)1 else 0)",
    1
  ],
  [
    "            fun observe(expectedValue:String,reading:Boolean,deadline:Long,stage:String):LocalInvalidInputKey? {",
    "            // The same complete reciprocal inventory and six endpoint\n            // identities used by initial FOCUS recovery; only the one\n            // independently proved list Node may differ. Never infer a\n            // source/ancestor from geometry or replace a missing source.\n            fun exactViewportChains(old:ScopedOwnedInventory,oldKey:LocalInvalidInputKey,\n                current:ScopedOwnedInventory,currentKey:LocalInvalidInputKey):Boolean{\n                val priorEndpoints=focusEndpoints(old,oldKey);val nextEndpoints=focusEndpoints(current,currentKey)\n                val priorChains=focusChains(old,oldKey);val nextChains=focusChains(current,currentKey)\n                val listSource=checkNotNull(kept[\"list\"]).source\n                if(priorEndpoints.size!=6 || priorEndpoints.keys!=nextEndpoints.keys || priorChains.keys!=nextChains.keys)return false\n                return priorEndpoints.all{(name,endpoint)->\n                    val oldChain=checkNotNull(priorChains[name]);val newChain=checkNotNull(nextChains[name])\n                    endpoint.source==checkNotNull(nextEndpoints[name]).source &&\n                        oldChain.map{old.entries[it].source}.toSet()==newChain.map{current.entries[it].source}.toSet() &&\n                        oldChain.all{index->\n                            val before=old.entries[index];val j=current.index(before.source)\n                            if(j<0 || j !in newChain)false else{\n                                val after=current.entries[j]\n                                val listExact=before.source!=listSource || before.node==oldKey.listNode && after.node==currentKey.listNode\n                                val expected=if(before.source==listSource)currentKey.listNode else before.node\n                                listExact && before.source==after.source && after.node==expected &&\n                                    before.parentIndex?.let{old.entries[it].source}==after.parentIndex?.let{current.entries[it].source}\n                            }\n                        }\n                }\n            }\n            fun observe(expectedValue:String,reading:Boolean,deadline:Long,stage:String):LocalInvalidInputKey? {",
    1
  ],
  [
    "                    accepted==priorReadyKey && readOnlyRecoveryCount()<3,focusRecoveryChains,readOnlyRecoveryCount())else null",
    "                    accepted==priorReadyKey && readOnlyRecoveryCount()<3 && finalViewportLock==null,focusRecoveryChains,readOnlyRecoveryCount())else null",
    1
  ],
  [
    "                    if(!sameContext && edit==LocalLoadEdit.INVALID && stage==\"FOCUS\" && !reading && !acted &&\n                        accepted==null && rearmedKey==null && priorReadyKey!=null && lastReadyElapsed!=null){",
    "                    val finalViewportScope=edit==LocalLoadEdit.INVALID && stage==\"FINAL\" && !reading && !acted &&\n                        accepted!=null && accepted==priorReadyKey && rearmedKey==null && readOnlyRecoveryCount()==0 &&\n                        pendingFocusDiscardKey==null && pendingFocusRefreshKey==null && pendingFocusDismissalKey==null &&\n                        pendingFocusRefreshIndex==null && pendingFocusDismissalIndex==null &&\n                        !pendingFocusRefreshComplete && !pendingFocusDismissalComplete && finalViewportLock==null && priorInventory!=null && lastReadyElapsed!=null\n                    if(edit==LocalLoadEdit.INVALID && stage==\"FINAL\" && !reading && !acted && !sameContext){\n                        val old=priorReadyKey\n                        // A single redacted last mismatch shape, even when\n                        // not eligible for the narrow positive proof.\n                        finalViewportDiagnostic=obj(\"diagnosticOnly\" to JsonPrimitive(true),\n                            \"eligibleInitialFinal\" to JsonPrimitive(finalViewportScope),\"sameRetainedListSource\" to JsonPrimitive(directList.source==checkNotNull(kept[\"list\"]).source),\n                            \"exactOldDirectList\" to JsonPrimitive(old!=null && directList.node==old.listNode),\n                            \"sameDirectCurrentListPath\" to JsonPrimitive(directList.node.path==list.path),\n                            \"directCurrentListKeyEqual\" to JsonPrimitive(sameListKey),\"directCurrentRootKeyEqual\" to JsonPrimitive(sameRootKey),\n                            \"directCurrentFieldKeyEqual\" to JsonPrimitive(directField.node==field),\n                            \"priorViewport\" to (old?.viewport?.let{bounds(it)}?:JsonNull),\"directViewport\" to bounds(directList.node.rect),\"currentViewport\" to bounds(list.rect),\n                            \"priorListCount\" to (old?.listNode?.postDragRole?.childCount?.let{JsonPrimitive(it.coerceIn(0,2048))}?:JsonNull),\n                            \"directListCount\" to (directList.node.postDragRole?.childCount?.let{JsonPrimitive(it.coerceIn(0,2048))}?:JsonNull),\n                            \"currentListCount\" to (list.postDragRole?.childCount?.let{JsonPrimitive(it.coerceIn(0,2048))}?:JsonNull),\n                            \"bottomOnlyViewportDelta\" to JsonNull,\"exactAllSixEndpointChains\" to JsonNull,\n                             \"exactPriorCurrentRootNativeFieldLabel\" to JsonNull,\"sameWindowMetadataAndHandle\" to JsonNull,\"actualImeDisjointField\" to JsonNull,\n                            \"lockedKeyAgreed\" to JsonNull,\"lockedChainsAgreed\" to JsonNull,\"lockedWindowImeAgreed\" to JsonNull)\n                    }\n                    if(!sameContext && edit==LocalLoadEdit.INVALID && !reading && !acted &&\n                        (stage==\"FOCUS\" && accepted==null && rearmedKey==null && priorReadyKey!=null && lastReadyElapsed!=null || finalViewportScope)){",
    1
  ],
  [
    "                        note(\"FOCUS_VIEWPORT_DISCARD\",proof)\n                        check(allow){\"Local501 FOCUS mismatch not positively explained by actual viewport transition\"}",
    "                        if(finalViewportScope){\n                            // The common FOCUS facts above are necessary but\n                            // not sufficient once FINAL had a stable key.\n                            val old=checkNotNull(priorInventory);val complete=checkNotNull(scan?.next)\n                            val listSource=checkNotNull(kept[\"list\"]).source\n                            val oldListIndex=old.index(listSource);val currentListIndex=complete.index(listSource)\n                            check(oldListIndex>=0 && currentListIndex>=0)\n                            val priorTraversed=old.entries.count{it.parentIndex==oldListIndex}\n                            val currentTraversed=complete.entries.count{it.parentIndex==currentListIndex}\n                            fun edges(r:Rect)=intArrayOf(r.left,r.top,r.right,r.bottom)\n                            val bottomOnly=directList.node.path==list.path && priorKey.listNode.path==list.path &&\n                                LocalKeyboardAdmission.finalViewportBottom(edges(priorKey.viewport),edges(directList.node.rect),edges(list.rect),\n                                    priorCount,directCount,priorTraversed,currentCount,currentTraversed) &&\n                                currentCount==traversedCount && priorKey.listNode.rect==priorKey.viewport\n                            val exactRootFieldLabel=directRoot.node==priorKey.rootNode && currentRoot==priorKey.rootNode &&\n                                t.rootBounds==priorKey.root && native.bounds==priorKey.nativeBounds &&\n                                directField.node==priorKey.field && field==priorKey.field && label==priorKey.label && actualLabel==priorKey.labelSource\n                            val exactKey=priorKey.copy(viewport=Rect(list.rect),listNode=list)\n                            val chains=exactRootFieldLabel && exactViewportChains(old,priorKey,complete,exactKey)\n                            val currentKeyboard=checkNotNull(keyboard);val oldTree=checkNotNull(lastTree)\n                            val exactWindows=lastOwn==own && lastKeyboard==keyboard && lastClip==clip &&\n                                oldTree.windows.toSet()==t.windows.toSet() && priorKey.handle==higher?.handle\n                            val imeDisjoint=currentKeyboard.rect.width()>0 && currentKeyboard.rect.height()>0 &&\n                                !Rect.intersects(field.rect,currentKeyboard.rect)\n                            val admitted=LocalKeyboardAdmission.finalViewportDiscard(finalViewportScope,allow,oldListExact,!sameListKey,\n                                bottomOnly,exactRootFieldLabel,chains,exactWindows,imeDisjoint,SystemClock.elapsedRealtime()<deadline)\n                            finalViewportDiagnostic=checkNotNull(finalViewportDiagnostic).with(\n                                \"bottomOnlyViewportDelta\" to JsonPrimitive(bottomOnly),\"exactAllSixEndpointChains\" to JsonPrimitive(chains),\n                                \"exactPriorCurrentRootNativeFieldLabel\" to JsonPrimitive(exactRootFieldLabel),\n                                \"sameWindowMetadataAndHandle\" to JsonPrimitive(exactWindows),\"actualImeDisjointField\" to JsonPrimitive(imeDisjoint))\n                            val finalProof=obj(\"sharedViewportProof\" to proof,\"initialInvalidFinalOnly\" to JsonPrimitive(finalViewportScope),\n                                \"exactOldDirectList\" to JsonPrimitive(oldListExact),\"onlyDirectListKeyMismatched\" to JsonPrimitive(!sameListKey && exactRootFieldLabel),\n                                \"bottomOnlyViewportDelta\" to JsonPrimitive(bottomOnly),\"exactPriorCurrentRootNativeFieldLabel\" to JsonPrimitive(exactRootFieldLabel),\n                                \"exactAllSixEndpointChains\" to JsonPrimitive(chains),\"sameWindowMetadataAndHandle\" to JsonPrimitive(exactWindows),\n                                \"actualImeDisjointField\" to JsonPrimitive(imeDisjoint),\"actualImeBounds\" to bounds(currentKeyboard.rect),\n                                \"priorTraversedListChildCount\" to JsonPrimitive(priorTraversed),\"currentInventoryListChildCount\" to JsonPrimitive(currentTraversed),\n                                \"priorInventoryCount\" to JsonPrimitive(old.entries.size),\"currentInventoryCount\" to JsonPrimitive(complete.entries.size),\n                                \"allowed\" to JsonPrimitive(admitted))\n                            note(\"FINAL_VIEWPORT_DISCARD\",finalProof)\n                            check(admitted){\"Local501 FINAL mismatch not solely a proven list bottom transition\"}\n                            // Keep the new complete inventory only as a\n                            // private expected lock, never as a ready key.\n                            finalViewportLock=FinalViewportLock(exactKey,complete,t.windows.toSet(),Rect(checkNotNull(clip)))\n                            checkNotNull(scan).next=null\n                            throw ScopedFinalViewportReobserve(exactKey,finalProof)\n                        }\n                        note(\"FOCUS_VIEWPORT_DISCARD\",proof)\n                        check(allow){\"Local501 FOCUS mismatch not positively explained by actual viewport transition\"}",
    1
  ],
  [
    "                    if(scan!=null){\n                        if(focusDismissalAbsentSources.isNotEmpty()){",
    "                    if(scan!=null){\n                        finalViewportLock?.let{lock->\n                            val complete=checkNotNull(scan.next)\n                            val keyExact=readyKey==lock.key\n                            val chainsExact=keyExact && exactViewportChains(lock.inventory,lock.key,complete,readyKey)\n                            val metadataExact=lock.windows==t.windows.toSet() && lock.clip==clip && keyboard!=null &&\n                                !Rect.intersects(readyKey.field.rect,keyboard.rect)\n                            finalViewportDiagnostic=checkNotNull(finalViewportDiagnostic).with(\"lockedKeyAgreed\" to JsonPrimitive(keyExact),\n                                \"lockedChainsAgreed\" to (if(keyExact)JsonPrimitive(chainsExact)else JsonNull),\"lockedWindowImeAgreed\" to JsonPrimitive(metadataExact))\n                            check(keyExact && chainsExact && metadataExact && SystemClock.elapsedRealtime()<deadline){\n                                \"Local501 FINAL viewport lock changed on a complete pre-action scan\"}\n                            finalViewportLockChecks++\n                            val receipt=checkNotNull(finalViewportReceipt)\n                            if(\"nextCompleteActualTreeAgreed\" !in receipt){\n                                val common=checkNotNull(receipt[\"sharedViewportProof\"] as? JsonObject).with(\n                                    \"nextCoherentKeyLocked\" to JsonPrimitive(true),\"nextCoherentRootBoundsExact\" to JsonPrimitive(true),\n                                    \"nextCoherentElapsedMs\" to JsonPrimitive(SystemClock.elapsedRealtime()-started),\"nextCoherentViewport\" to bounds(readyKey.viewport),\n                                    \"nextCoherentRoot\" to bounds(readyKey.root),\"nextCoherentField\" to bounds(readyKey.field.rect))\n                                finalViewportReceipt=receipt.with(\"sharedViewportProof\" to common,\"nextCompleteActualTreeAgreed\" to JsonPrimitive(true))\n                            }\n                        }\n                        if(focusDismissalAbsentSources.isNotEmpty()){",
    1
  ],
  [
    "                        if(!finalReady){\n                            // Only a positively explained",
    "                        if(!finalReady){\n                            check(finalViewportLock==null){\"No additional pre-action recovery after exact FINAL viewport lock\"}\n                            // Only a positively explained",
    1
  ],
  [
    "                }catch(reobserve:ScopedFocusRefreshReobserve){",
    "                }catch(reobserve:ScopedFinalViewportReobserve){\n                    check(edit==LocalLoadEdit.INVALID && !acted && readOnlyRecoveryCount()==0 && rearmedKey==null &&\n                        accepted==priorReadyKey && finalViewportLock?.key==reobserve.exactKey && SystemClock.elapsedRealtime()<stable.deadline)\n                    stable.observe(SystemClock.elapsedRealtime(),null,false)\n                    val common=checkNotNull(reobserve.receipt[\"sharedViewportProof\"] as? JsonObject).with(\n                        \"elapsedMs\" to JsonPrimitive(SystemClock.elapsedRealtime()-started),\"stabilityReset\" to JsonPrimitive(true))\n                    finalViewportReceipt=reobserve.receipt.with(\"sharedViewportProof\" to common,\"exactNewCopyKeyRequired\" to JsonPrimitive(true))\n                    rearmedKey=reobserve.exactKey;accepted=null\n                    continue@armLoop\n                }catch(reobserve:ScopedFocusRefreshReobserve){",
    1
  ],
  [
    "                record(edit.stage+\"-input-verified\",edit.inputReceipt to if(focusDismissalDiscards.isNotEmpty())legacyReceipt.with(\n                    \"focusDismissalDiscardCount\" to JsonPrimitive(focusDismissalDiscards.size),\"focusDismissalDiscards\" to JsonArray(focusDismissalDiscards))else legacyReceipt)",
    "                val dismissalReceipt=if(focusDismissalDiscards.isNotEmpty())legacyReceipt.with(\n                    \"focusDismissalDiscardCount\" to JsonPrimitive(focusDismissalDiscards.size),\"focusDismissalDiscards\" to JsonArray(focusDismissalDiscards))else legacyReceipt\n                val checkedFinalReceipt=finalViewportReceipt?.let{receipt->\n                    check(edit==LocalLoadEdit.INVALID && readOnlyRecoveryCount()==1 && finalViewportLockChecks>=4 &&\n                        accepted==finalViewportLock?.key && receipt[\"nextCompleteActualTreeAgreed\"]==JsonPrimitive(true))\n                    receipt.with(\"allSubsequentCompletePreActionScansLocked\" to JsonPrimitive(true),\"completeLockChecks\" to JsonPrimitive(finalViewportLockChecks))\n                }\n                record(edit.stage+\"-input-verified\",edit.inputReceipt to if(checkedFinalReceipt!=null)dismissalReceipt.with(\n                    \"finalViewportDiscardCount\" to JsonPrimitive(1),\"finalViewportDiscard\" to checkedFinalReceipt)else dismissalReceipt)",
    1
  ],
  [
    "                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to if(edit==LocalLoadEdit.INVALID &&\n                        (focusDismissalFailure!=null || focusDismissalDiscards.isNotEmpty()))failure.with(\n                        \"focusDismissalDiscardCount\" to JsonPrimitive(focusDismissalDiscards.size),\"focusDismissalDiscards\" to JsonArray(focusDismissalDiscards),\n                        \"focusDismissalFailure\" to (focusDismissalFailure?:JsonNull))else failure)}",
    "                    val dismissalFailure=if(edit==LocalLoadEdit.INVALID &&\n                        (focusDismissalFailure!=null || focusDismissalDiscards.isNotEmpty()))failure.with(\n                        \"focusDismissalDiscardCount\" to JsonPrimitive(focusDismissalDiscards.size),\"focusDismissalDiscards\" to JsonArray(focusDismissalDiscards),\n                        \"focusDismissalFailure\" to (focusDismissalFailure?:JsonNull))else failure\n                    val finalFailure=if(edit==LocalLoadEdit.INVALID && finalViewportDiagnostic!=null) dismissalFailure.with(\n                        \"finalViewportDiagnostic\" to checkNotNull(finalViewportDiagnostic),\"finalViewportDiscard\" to (finalViewportReceipt?:JsonNull))else dismissalFailure\n                    record(edit.stage+\"-input-failed\",(edit.inputReceipt+\"Failure\") to finalFailure)}",
    1
  ],
  [
    "            }finally{priorInventory?.recycle();labelCopies.forEach{it.recycle()};focusDismissalAbsentSources.forEach{it.recycle()}}",
    "            }finally{priorInventory?.recycle();finalViewportLock?.inventory?.recycle();labelCopies.forEach{it.recycle()};focusDismissalAbsentSources.forEach{it.recycle()}}",
    1
  ]
]

actual_s=s
a=s.index('        fun typeLocalInvalidLoad(');b=s.index('        fun fieldValue(',a)
base=s[a:b]
for old,new,count in reversed(FINAL_VIEWPORT_PROJECTION):
    check(base.count(new)==count)
    base=base.replace(new,old)
check(sha256(base.encode()).hexdigest()=="131c01f190cc4988d16a04b312b08ef640f42a0e2a090ee9ec7b4dfac3872263")
s=s[:a]+base+s[b:]

# The previous strict FINAL-specific verifier is reconstructed exactly;
# only the explicit paired checkpoint metadata/validation is new.
PAIRED_VIEWPORT_VALIDATOR_PROJECTION = [
  [
    "FINAL_VIEWPORT_FLAGS=frozenset({'initialInvalidFinalOnly'",
    "FINAL_VIEWPORT_FLAGS=frozenset({'pairedInitialInvalidPreActionOnly'",
    1
  ],
  [
    "'diagnosticOnly','eligibleInitialFinal','sameRetainedListSource'",
    "'diagnosticOnly','eligiblePairedInitialPreAction','sameRetainedListSource'",
    1
  ],
  [
    "assert type(x) is dict and set(x)==FINAL_VIEWPORT_FLAGS|FINAL_VIEWPORT_NUMBERS|{'sharedViewportProof','actualImeBounds'}",
    "assert type(x) is dict and set(x)==FINAL_VIEWPORT_FLAGS|FINAL_VIEWPORT_NUMBERS|{'sharedViewportProof','actualImeBounds','discardAt','priorReadyStage'}\n    assert type(x['discardAt']) is str and type(x['priorReadyStage']) is str\n    assert (x['discardAt'],x['priorReadyStage']) in (('FINAL','FOCUS'),('ARMED','FINAL'))",
    1
  ],
  [
    "assert type(x) is dict and set(x)==FINAL_VIEWPORT_DIAGNOSTIC_FLAGS|FINAL_VIEWPORT_DIAGNOSTIC_OPTIONAL_FLAGS|count_fields|rect_fields",
    "assert type(x) is dict and set(x)==FINAL_VIEWPORT_DIAGNOSTIC_FLAGS|FINAL_VIEWPORT_DIAGNOSTIC_OPTIONAL_FLAGS|count_fields|rect_fields|{'discardAt','priorReadyStage'}\n    assert type(x['discardAt']) is str and x['discardAt'] in ('FINAL','ARMED')\n    assert x['priorReadyStage'] is None or type(x['priorReadyStage']) is str and x['priorReadyStage'] in ('FOCUS','FINAL','ARMED')\n    if x['eligiblePairedInitialPreAction'] is True:\n        assert (x['discardAt'],x['priorReadyStage']) in (('FINAL','FOCUS'),('ARMED','FINAL'))",
    1
  ],
  [
    "    # A different proof, only after the stable initial INVALID FOCUS key;\n    # all original common FOCUS facts remain mandatory and no other recovery",
    "    # The same one proof only at FINAL after coherent FOCUS, or ARMED after\n    # coherent FINAL; all original common FOCUS facts remain mandatory and no other recovery",
    1
  ]
]
paired_actual_v=v
pva=v.index('FINAL_VIEWPORT_FLAGS=');pvb=v.index('def verify_local_invalid_load_input',pva)
paired_validator=v[pva:pvb]
for old,new,count in reversed(PAIRED_VIEWPORT_VALIDATOR_PROJECTION):
    check(paired_validator.count(new)==count)
    paired_validator=paired_validator.replace(new,old)
check(sha256(paired_validator.encode()).hexdigest()=="d937c4e8abc811a36294263344f7ea2b1bf62a1fe9c9f7a127418c5edfd84e01")
v=v[:pva]+paired_validator+v[pvb:]

# Original mandatory input validator remains exact; the new optional
# FINAL receipt is validated separately before any acceptance.
FINAL_VIEWPORT_VALIDATOR_PROJECTION = [
  [
    "    if dismissal_used:fields|=dismissal_fields\n    assert type(m) is dict",
    "    if dismissal_used:fields|=dismissal_fields\n    final_viewport_fields={'finalViewportDiscardCount','finalViewportDiscard'}\n    final_viewport_used=not correction and bool(final_viewport_fields & set(m))\n    if final_viewport_used:fields|=final_viewport_fields\n    assert type(m) is dict",
    1
  ],
  [
    "        if dismissal_used:verify_focus_dismissal_discards(m)",
    "        if dismissal_used:verify_focus_dismissal_discards(m)\n        if final_viewport_used:verify_final_viewport_discard(m,density)",
    1
  ]
]
actual_v=v
va=v.index('def verify_local_invalid_load_input');vb=v.index('def verify_local_invalid_load_back',va)
old_validator=v[va:vb]
for old,new,count in reversed(FINAL_VIEWPORT_VALIDATOR_PROJECTION):
    check(old_validator.count(new)==count)
    old_validator=old_validator.replace(new,old)
check(sha256(old_validator.encode()).hexdigest()=="1cb7267bcfdd71980d6c4dec59b9baf79c782f39c822fd8e33295568b291e6ac")
v=v[:va]+old_validator+v[vb:]

# Exact prior rebound, viewport validator, normal readiness and actual
# SET_TEXT admission stay byte-identical to reviewed 10bc2808.
for text,a,b,expected in (
    (s,'                        if(parentIdentity && parentExact){','                            }finally{matched?.recycle()}','179c13aa1cd8c77e1155dbb2b2bb4957b5bb79ec6126d280236184d371ff0060'),
    (s,'            fun recoverFocusRefresh(','            fun sameNonGeometry(','70575cdcd57162e9b4293dee3fcdcff64bd4081fe7ac9d0b2c0b29c27410e8a0'),
    (s,'                    val ready=LocalKeyboardAdmission.invalidLoadInputReady(','                    note(if(ready)','32d2f579bc893a09180c6f0a64fe264efb208dedab028cb65883cba9047ee31b'),
    (s,'                        // Scope must still be exact AFTER the final native/focus/window proof.','                    }finally{lastDirect.values.forEach','f25c9f43ae8dca77ac95628d51e34945525b04f448faa1899538b4a7482aeef3'),
    (v,'def verify_focus_viewport_discards','def verify_focus_refresh_recoveries','b9829c62d3b86f724f9fee3f16483824042e6691278a560f071b74c523337b36'),
    (v,'def verify_focus_refresh_recoveries','def verify_focus_dismissal_discards','50c39c6800078bc424e3a1c361d9a2dd9c50d7b50a9e6b26bbc416833df6cd78'),
):
    block=text[text.index(a):text.index(b,text.index(a))]
    check(sha256(block.encode()).hexdigest()==expected)

parent=s[s.index('    private fun focusDismissalParentProof('):s.index('    private fun exactFocusDismissalInventory(')]
inventory=s[s.index('    private fun exactFocusDismissalInventory('):s.index('    private fun dragNode(')]
candidate=s[s.index('                        }else if(parentIdentity && !parentExact && saved.node.dismissable){'):s.index('                    // A missing, replaced, unrefreshed or changed source')]
complete=s[s.index('                        if(pendingFocusDismissalKey!=null){'):s.index('                        if(pendingFocusRefreshKey!=null){',s.index('                        if(pendingFocusDismissalKey!=null){'))]
rearm=s[s.index('                }catch(reobserve:ScopedFocusDismissalReobserve){'):s.index('                }catch(reobserve:ScopedPeripheralReobserve){')]
checks=(
    'role.className=="android.view.View",n.visible && n.enabled' in s,
    'AccessibilityNodeInfo.ACTION_DISMISS,AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)' in s,
    '!role.longClickable && !role.inputFocusable && !role.accessibilityFocused' in s,
    'peripheralPassiveLeaf(child.node)' in s,
    'inventory.entries.any{it.parentIndex==direct.index}' in s,
    'if(focusChains!=null && !refreshed && ownedBefore && same && ownedAfter && known)' in s,
    'else if(parentIdentity && !parentExact && saved.node.dismissable)' in candidate,
    'subtree.rootIndex in chain || subtree.childIndex in chain' in candidate,
    'now==parentWithOneChildRemoved(oldParent)' in candidate,
    'samePriorSnapshot=path==saved.node.path && dragNode(before,path)==saved.node' in candidate,
    'LocalFocusDismissalAdmission.candidate(' in candidate,
    'throw ScopedFocusDismissalMiss(index' in candidate,
    'val actualPath=dragCurrentPath(actualParent,root,list,window,deadline,false)' in parent,
    'LocalFocusDismissalAdmission.parentDelta(actualParent==savedParent.source,initial==expectedParent' in parent,
    'refreshedDragNode(child,window,deadline)' in parent,
    'back!=actualParent || back!=savedParent.source' in parent,
    'child!=prior.source || expectedPath!=actualPath+i' in parent,
    'dragNode(child,expectedPath)!=prior.node.copy(path=expectedPath)' in parent,
    'LocalFocusDismissalAdmission.orderedSurvivors(' in parent,
    'actualParent==savedParent.source && dragNode(actualParent,actualPath)==expectedParent' in parent,
    'LocalFocusDismissalAdmission.inventoryCount(old.entries.size,current.entries.size)' in inventory,
    'removed.any{current.index(old.entries[it].source)>=0}' in inventory,
    'current.index(prior.source);if(j<0 || !seen.add(j))return false' in inventory,
    'previousParent!=actualParent || item.source!=prior.source' in inventory,
    'LocalFocusDismissalAdmission.survivorPath(prior.node.path.toIntArray()' in inventory,
    'item.node!=expected.copy(path=path)' in inventory,
    'seen.size==current.entries.size' in inventory,
    'edit==LocalLoadEdit.INVALID && stage=="FOCUS" && !reading && !acted' in s,
    'pendingFocusDismissalKey==null && readOnlyRecoveryCount()<3' in s,
    'focusRefreshRecoveries.size+focusDismissalDiscards.size' in s,
    'val old=checkNotNull(priorInventory);val complete=checkNotNull(scan.next)' in complete,
    'exactFocusDismissalInventory(old,complete,subtree)' in complete,
    'actual.source==item.source && actual.node==item.node' in complete,
    'chain.map{old.entries[it].source}.toSet()==checkNotNull(currentChains[name]).map{complete.entries[it].source}.toSet()' in complete,
    'focusDismissalParentProof(old,subtree,actualParent,rootSource' in complete,
    'nativeInputHigherRegion(t,checkNotNull(own),checkNotNull(keyboard),checkNotNull(clip),nativeParent(nativeNow))' in complete,
    'currentHigher.clear && currentHigher.handle==oldKey.handle' in complete,
    'readyKey==oldKey,ready && siblingClear' in complete,
    'currentHigherExact,scope,SystemClock.elapsedRealtime()<deadline' in complete,
    'check(allowed)' in complete,
    'focusDismissalAbsentSources+=AccessibilityNodeInfo.obtain(old.entries[subtree.rootIndex].source)' in complete,
    'focusDismissalAbsentSources.none{complete.index(it)>=0}' in s,
    'stable.observe(SystemClock.elapsedRealtime(),null,false)' in rearm,
    'pendingFocusDismissalComplete=false;rearmedKey=reobserve.exactKey;accepted=null' in rearm,
    'SystemClock.elapsedRealtime()<stable.deadline' in rearm,
    'allSubsequentCompletePreActionScansExcludedSources' in s,
    'focusDismissalAbsentSources.forEach{it.recycle()}' in s,
    'verify_focus_dismissal_discards(m)' in v,
    'if(focusDismissalDiscards.isNotEmpty())legacyReceipt.with(' in s,
    'dismissal_used=not correction and bool(dismissal_fields & set(m))' in v,
    'val structuralExact=absent && exactInventory && parentExact && allEndpoints && chainsExact && readyKey==oldKey' in complete,
    'finalNative.ime==true && finalIme==imeNow' in complete,
)
for ok in checks:check(ok)
# No additional physical or accessibility action or sleep in any new proof.
for branch in (parent,inventory,candidate,complete,rearm):
    check(not any(x in branch for x in ('performAction(', 'device.swipe(', 'device.click(', 'pressBack(', 'sleep(', 'waitReal(')))
# The exact source projection preserves every original FOCUS and actual
# SET_TEXT admission. The following now checks the actual new FINAL cut.
current=actual_s[actual_s.index('        fun typeLocalInvalidLoad('):actual_s.index('        fun fieldValue(')]
historical=s[s.index('        fun typeLocalInvalidLoad('):s.index('        fun fieldValue(')]
chain_proof=current[current.index('            fun exactViewportChains('):current.index('            fun observe(')]
final_proof=current[current.index('                        if(finalViewportScope){'):current.index('                        note("FOCUS_VIEWPORT_DISCARD"')]
lock=current[current.index('                        finalViewportLock?.let{lock->'):current.index('                        if(focusDismissalAbsentSources.isNotEmpty())')]
new_rearm=current[current.index('                }catch(reobserve:ScopedFinalViewportReobserve){'):current.index('                }catch(reobserve:ScopedFocusRefreshReobserve){')]
java=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/LocalKeyboardAdmission.java').read_text()
for ok in (
    'stage=="FINAL" && !reading && !acted' in current,
    'accepted!=null && accepted==priorReadyKey && rearmedKey==null && readOnlyRecoveryCount()==0' in current,
    'pendingFocusDiscardKey==null && pendingFocusRefreshKey==null && pendingFocusDismissalKey==null' in current,
    'pendingFocusRefreshIndex==null && pendingFocusDismissalIndex==null' in current,
    '!pendingFocusRefreshComplete && !pendingFocusDismissalComplete && finalViewportLock==null' in current,
    'val old=checkNotNull(priorInventory);val complete=checkNotNull(scan?.next)' in final_proof,
    'old.entries.count{it.parentIndex==oldListIndex}' in final_proof,
    'complete.entries.count{it.parentIndex==currentListIndex}' in final_proof,
    'directList.node.path==list.path && priorKey.listNode.path==list.path' in final_proof,
    'priorCount,directCount,priorTraversed,currentCount,currentTraversed)' in final_proof,
    'currentCount==traversedCount && priorKey.listNode.rect==priorKey.viewport' in final_proof,
    '!java.util.Arrays.equals(prior,direct)' in java,
    'prior[0]==current[0] && prior[1]==current[1] && prior[2]==current[2] && prior[3]!=current[3]' in java,
    'priorCount==directCount && priorCount==priorTraversed' in java,
    'currentCount==currentTraversed' in java,
    'directRoot.node==priorKey.rootNode && currentRoot==priorKey.rootNode' in final_proof,
    't.rootBounds==priorKey.root && native.bounds==priorKey.nativeBounds' in final_proof,
    'directField.node==priorKey.field && field==priorKey.field && label==priorKey.label && actualLabel==priorKey.labelSource' in final_proof,
    'val exactKey=priorKey.copy(viewport=Rect(list.rect),listNode=list)' in final_proof,
    'exactRootFieldLabel && exactViewportChains(old,priorKey,complete,exactKey)' in final_proof,
    'priorEndpoints.size!=6 || priorEndpoints.keys!=nextEndpoints.keys || priorChains.keys!=nextChains.keys' in chain_proof,
    'endpoint.source==checkNotNull(nextEndpoints[name]).source' in chain_proof,
    'oldChain.map{old.entries[it].source}.toSet()==newChain.map{current.entries[it].source}.toSet()' in chain_proof,
    'if(j<0 || j !in newChain)false' in chain_proof,
    'before.source!=listSource || before.node==oldKey.listNode && after.node==currentKey.listNode' in chain_proof,
    'before.source==after.source && after.node==expected' in chain_proof,
    'before.parentIndex?.let{old.entries[it].source}==after.parentIndex?.let{current.entries[it].source}' in chain_proof,
    'lastOwn==own && lastKeyboard==keyboard && lastClip==clip' in final_proof,
    'oldTree.windows.toSet()==t.windows.toSet() && priorKey.handle==higher?.handle' in final_proof,
    '!Rect.intersects(field.rect,currentKeyboard.rect)' in final_proof,
    'LocalKeyboardAdmission.finalViewportDiscard(finalViewportScope,allow,oldListExact,!sameListKey,' in final_proof,
    'bottomOnly,exactRootFieldLabel,chains,exactWindows,imeDisjoint,SystemClock.elapsedRealtime()<deadline)' in final_proof,
    final_proof.index('check(admitted)')<final_proof.index('finalViewportLock=FinalViewportLock(exactKey,complete')<final_proof.index('checkNotNull(scan).next=null')<final_proof.index('throw ScopedFinalViewportReobserve(exactKey,finalProof)'),
    'accepted==priorReadyKey && finalViewportLock?.key==reobserve.exactKey && SystemClock.elapsedRealtime()<stable.deadline' in new_rearm,
    'stable.observe(SystemClock.elapsedRealtime(),null,false)' in new_rearm,
    'rearmedKey=reobserve.exactKey;accepted=null' in new_rearm,
    'keyExact=readyKey==lock.key' in lock,
    'keyExact && exactViewportChains(lock.inventory,lock.key,complete,readyKey)' in lock,
    'lock.windows==t.windows.toSet() && lock.clip==clip && keyboard!=null' in lock,
    '!Rect.intersects(readyKey.field.rect,keyboard.rect)' in lock,
    'check(keyExact && chainsExact && metadataExact && SystemClock.elapsedRealtime()<deadline)' in lock,
    'finalViewportLockChecks++' in lock,
    'accepted==priorReadyKey && readOnlyRecoveryCount()<3 && finalViewportLock==null' in current,
    'if(rearmedKey!=null)check(next==rearmedKey)' in current,
    'check(finalViewportLock==null){"No additional pre-action recovery after exact FINAL viewport lock"}' in current,
    'finalViewportLock?.inventory?.recycle()' in current,
    'focusDismissalDiscards.size+(if(finalViewportReceipt!=null)1 else 0)' in current,
    'readOnlyRecoveryCount()==1 && finalViewportLockChecks>=4' in current,
    'accepted==finalViewportLock?.key' in current,
    '"finalViewportDiscardCount" to JsonPrimitive(1)' in current,
    '"finalViewportDiagnostic" to checkNotNull(finalViewportDiagnostic)' in current,
    'final_viewport_used=not correction and bool(final_viewport_fields & set(m))' in actual_v,
    "projected={**m,'focusViewportDiscardCount':1,'focusViewportDiscards':[common]}" in actual_v,
    'verify_focus_viewport_discards(projected,density)' in actual_v,
    'old==direct and old[:3]==current[:3] and old[3]!=current[3]' in actual_v,
    "assert 4<=x['completeLockChecks']<=256" in actual_v,
):
    check(ok)
for branch in (final_proof,chain_proof,lock,new_rearm):
    check(not any(x in branch for x in ('performAction(','device.','sleep(','waitReal(','freshDragTree(','tree(','refreshedDragNode(','localImeWindow(','hardScope(')))
for action in ('performAction(AccessibilityNodeInfo.ACTION_SET_TEXT','device.click(','device.swipe(','SystemClock.sleep(','waitReal{','freshDragTree('):
    check(current.count(action)==historical.count(action))

# Supplemental actual-chain model: source identity, parent links and
# entire node exact, except independently proved list node. This is not
# proof of an installed source or a substitute for the Kotlin predicate.
from copy import deepcopy
old_inventory=[
    dict(source='root',parent=None,node={'path':[],'rect':[0,0,320,640],'count':1,'role':'root'}),
    dict(source='list',parent='root',node={'path':[0],'rect':[0,208,320,483],'count':2,'role':'list'}),
    dict(source='load',parent='list',node={'path':[0,0],'rect':[34,228,155,298],'role':'edit','payload':'14','count':1}),
    dict(source='loadLabel',parent='load',node={'path':[0,0,0],'rect':[34,228,155,298],'role':'passive','payload':'load','count':0}),
    dict(source='reps',parent='list',node={'path':[0,1],'rect':[164,228,286,298],'role':'edit','payload':'10','count':1}),
    dict(source='repsLabel',parent='reps',node={'path':[0,1,0],'rect':[164,228,286,298],'role':'passive','payload':'reps','count':0}),
]
expected=deepcopy(old_inventory);expected[1]['node']['rect'][3]=616
def matching_chains(old,new,expected_list):
    prior={x['source']:x for x in old};fresh={x['source']:x for x in new}
    if len(prior)!=len(old) or len(fresh)!=len(new):return False
    def chain(items,source):
        result=set()
        while source is not None:
            if source not in items or source in result:return None
            result.add(source);source=items[source]['parent']
        return result
    for name in ('root','list','load','loadLabel','reps','repsLabel'):
        pc=chain(prior,name);nc=chain(fresh,name)
        if pc is None or nc is None or pc!=nc:return False
        for source in pc:
            before,after=prior[source],fresh[source]
            node=expected_list if source=='list' else before['node']
            if before['parent']!=after['parent'] or after['node']!=node:return False
    return True
check(matching_chains(old_inventory,expected,expected[1]['node']))
count_delta=deepcopy(expected);count_delta[1]['node']['count']=3
count_delta.append(dict(source='peripheral',parent='list',node={'path':[0,2],'rect':[0,300,10,310],'count':0,'role':'passive'}))
check(matching_chains(old_inventory,count_delta,count_delta[1]['node']))
for i in range(len(expected)):
    bad=deepcopy(expected);bad[i]['source']+='replacement';check(not matching_chains(old_inventory,bad,expected[1]['node']))
    bad=deepcopy(expected);bad.pop(i);check(not matching_chains(old_inventory,bad,expected[1]['node']))
    bad=deepcopy(expected);bad[i]['node']['role']+='changed';check(not matching_chains(old_inventory,bad,expected[1]['node']))
    bad=deepcopy(expected);bad[i]['node']['path'].append(9);check(not matching_chains(old_inventory,bad,expected[1]['node']))
    bad=deepcopy(expected);bad[i]['node']['rect'][0]+=1;check(not matching_chains(old_inventory,bad,expected[1]['node']))
    bad=deepcopy(expected);bad[i]['node']['count']+=1;check(not matching_chains(old_inventory,bad,expected[1]['node']))
    bad=deepcopy(expected);bad[i]['parent']='replaced';check(not matching_chains(old_inventory,bad,expected[1]['node']))
bad=deepcopy(expected);bad.append(deepcopy(bad[-1]));check(not matching_chains(old_inventory,bad,expected[1]['node']))
for i in (2,3,4,5):
    bad=deepcopy(expected);bad[i]['node']['payload']+='changed';check(not matching_chains(old_inventory,bad,expected[1]['node']))
locked=deepcopy(expected);check(matching_chains(locked,expected,locked[1]['node']))
bad=deepcopy(expected);bad[1]['node']['rect'][3]+=1;check(not matching_chains(locked,bad,locked[1]['node']))
bad=deepcopy(expected);bad[3]['source']='newLabel';check(not matching_chains(locked,bad,locked[1]['node']))
# Both actual checkpoints share one exact old positive lock and catch.
paired=paired_actual_s[paired_actual_s.index('        fun typeLocalInvalidLoad('):paired_actual_s.index('        fun fieldValue(')]
stamp=paired[paired.index('                        priorInventory?.recycle();priorInventory=scan.next;scan.next=null'):
    paired.index('                    return readyKey',paired.index('                        priorInventory?.recycle();priorInventory=scan.next;scan.next=null'))]
for ok in (
    'private enum class InitialViewportReadyStage { FOCUS, FINAL, ARMED }' in paired_actual_s,
    'var lastReadyStage:InitialViewportReadyStage?=null' in paired,
    'LocalKeyboardAdmission.finalViewportStagePair(stage,lastReadyStage?.name) && !reading && !acted' in paired,
    'accepted!=null && accepted==priorReadyKey && rearmedKey==null && readOnlyRecoveryCount()==0' in paired,
    'pendingFocusDiscardKey==null && pendingFocusRefreshKey==null && pendingFocusDismissalKey==null' in paired,
    'if(edit==LocalLoadEdit.INVALID && (stage=="FINAL" || stage=="ARMED") && !reading && !acted && !sameContext)' in paired,
    'if(priorReadyKey!=null){' in stamp,
    'lastReadyStage=when(stage)' in stamp,
    '"FOCUS"->InitialViewportReadyStage.FOCUS' in stamp,
    '"FINAL"->InitialViewportReadyStage.FINAL' in stamp,
    '"ARMED"->InitialViewportReadyStage.ARMED' in stamp,
    'else->null' in stamp and '}else lastReadyStage=null' in stamp,
    paired.count('lastReadyStage=when(stage)')==1,
    '"discardAt" to str(stage),"priorReadyStage" to str(checkNotNull(lastReadyStage).name)' in paired,
    'note(stage+"_VIEWPORT_DISCARD",finalProof)' in paired,
    'LocalKeyboardAdmission.finalViewportStagePair(reobserve.receipt["discardAt"]?.jsonPrimitive?.contentOrNull,lastReadyStage?.name)' in paired,
    'reobserve.receipt["priorReadyStage"]==str(checkNotNull(lastReadyStage).name)' in paired,
    'return "FINAL".equals(discardAt) && "FOCUS".equals(priorReadyStage) ||' in java,
    '"ARMED".equals(discardAt) && "FINAL".equals(priorReadyStage);' in java,
    "assert (x['discardAt'],x['priorReadyStage']) in (('FINAL','FOCUS'),('ARMED','FINAL'))" in paired_actual_v,
    "'discardAt','priorReadyStage'" in paired_actual_v,
    'pairedInitialInvalidPreActionOnly' in paired_actual_v and 'eligiblePairedInitialPreAction' in paired_actual_v,
):
    check(ok)
for action in ('performAction(AccessibilityNodeInfo.ACTION_SET_TEXT','device.click(','device.swipe(','SystemClock.sleep(','waitReal{','freshDragTree(','stable.observe(SystemClock.elapsedRealtime(),null,false)'):
    check(paired.count(action)==actual_s[actual_s.index('        fun typeLocalInvalidLoad('):actual_s.index('        fun fieldValue(')].count(action))
# Actual new correction source, independently checked after the full
# inverse to c72 retained every previous gate. No generic Tree.action
# change, no extra tree snapshot or navigation/input action.
raw=correction_actual_s
resolver=raw[raw.index('    private fun Tree.correctionLoadControl('):raw.index('    private fun Tree.focusedWorkoutField(')]
actual_source=raw[raw.index('    private fun correctionPassiveAgrees('):raw.index('    private fun ordinaryDragSourceAgrees(')]
click=raw[raw.index('        fun click('):raw.index('        fun reveal(')]
reveal=raw[raw.index('        fun reveal('):raw.index('        // The only local input phase that follows a verified 501 reveal.')]
field=raw[raw.index('        fun fieldValue('):raw.index('            fun ready(snapshot:Tree)',raw.index('        fun fieldValue('))]
typed=raw[raw.index('        fun typed('):raw.index('        val committedRealFrames')]
scoped=raw[raw.index('        fun typeLocalInvalidLoad('):raw.index('        fun fieldValue(')]
java_actual=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/LocalKeyboardAdmission.java').read_text()
for ok in (
    'private data class ExactCorrectionLoad(val origin:LocalCorrectionOrigin):(Node)->Boolean' in raw,
    'override fun invoke(n:Node)=LocalWorkoutField.THIRD_LOAD.exact(n)' in raw,
    raw[raw.index('    private fun Tree.action('):raw.index('    private data class ResolvedButton')]==s[s.index('    private fun Tree.action('):s.index('    private data class ResolvedButton')],
    'val labels=nodes.filter{it.visible && key.exact(it)}' in resolver,
    'val label=labels.singleOrNull()?:return null' in resolver,
    'val direct=action{key.exact(it)}' in resolver,
    'if(direct!=null)return if(direct==label)FocusedWorkoutField(key,windowId,direct,label)else null' in resolver,
    'nodes.singleOrNull{label.path.isNotEmpty() && it.path==label.path.dropLast(1)}' in resolver,
    'passiveDragActionProof(label,key.literal)' in resolver,
    '"basePassiveRole","exactDescriptionOnly","fakeDescriptionClass","leaf","uniqueActionIds"' in resolver,
    'passiveProof["unexpectedActionCount"]==JsonPrimitive(0)' in resolver,
    'passiveProof["inputFocusable"]==JsonPrimitive(false)' in resolver,
    'passiveProof["inputFocusActionAdvertised"]==JsonPrimitive(false)' in resolver,
    'label.path==parent.path+label.path.last() && label.rect==r' in resolver,
    'parent.visible && parent.enabled && parent.editable && parent.clickable && parent.actionClick' in resolver,
    'parent.text=="501" && role?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true' in resolver,
    'val clearParentRole=role!=null && !parent.scrollable && !parent.dismissable && role.actions.none' in resolver,
    'clearParentRole && !nested,focused.isEmpty() || focused.singleOrNull()==parent' in resolver,
    'windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}' in resolver,
    'root.rect==rootBounds && contained(rootBounds,own.rect) && contained(list.rect,rootBounds)' in resolver,
    'parent.path.take(list.path.size)==list.path' in resolver,
    'r.left>=list.rect.left && r.right<=list.rect.right' in resolver,
    'Rect.intersects(r,list.rect) && (r.top<list.rect.top)!=(r.bottom>list.rect.bottom)' in resolver,
    'contained(r,rootBounds) && (full || partial) && r.width()/density>=48f && r.height()/density>=48f' in resolver,
    'Rect.intersects(it.rect,r)' in resolver,
    'if(resolved.direct)return resolved.takeIf{exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,target)}' in resolver,
    'return resolved.takeIf{contained(target.rect,listViewport())}' in resolver,
    'val correctionSelector=predicate as? ExactCorrectionLoad' in click and 'val correctionSelector=predicate as? ExactCorrectionLoad' in reveal,
    'if(correctionSelector!=null)t.correctionLoadControl()?.parent else t.action(predicate)' in click,
    reveal.count('correctionLoadControl()?.parent')==3,
    reveal.count('if(correctionSelector!=null)tree(postDragRoles=true)else tree()')==3,
    'val correctionReady=if(correctionSelector!=null)correctionRevealScope(correctionSelector.origin,vm)else true' in reveal,
    'val scoped get()=sameOwner && sameCapture && session && sameGeneration && correctionReady' in raw,
    'correctionRawScope(c,auth) && correctionVmScope(c,auth,vm)' in raw,
    'correctionRawScope(c,auth) && owned()' in raw,
    'correctionVmScope(c,auth,vm)' in raw,
    'app.database.draft(uid)==c.draft' in raw and 'vm.state.draft==c.draft' in raw,
    'app.database.pending(uid).isEmpty() && app.database.setting(uid,"rest.default.duration")=="10"' in raw,
    'c.expected.duration==45L && c.expected.running' in raw,
    'val firstCorrection=correctionSelector?.let{checkNotNull(first.correctionLoadControl())}' in click,
    'val lastCorrection=correctionSelector?.let{checkNotNull(last.correctionLoadControl())}' in click,
    'check(!before.direct && !after.direct && before==after' in click,
    'first.correctionPreField(target)==before && last.correctionPreField(n)==after' in click,
    'first.exactPreWorkoutField(workoutField,target) &&' in click and 'last.exactPreWorkoutField(workoutField,n)' in click,
    'device.click(n.rect.centerX(),n.rect.centerY())' in click and click.count('device.click(')==1,
    'ExactCorrectionLoad(correction)' in typed,
    'if(correction!=null)tree(postDragRoles=true).correctionLoadControl()?.parent else tree().action(field)' in typed,
    'predicate is ExactCorrectionLoad && predicate.origin===correction' in field,
    'if(predicate is ExactCorrectionLoad)check(predicate.origin===correction)' in field,
    'val previous=checkNotNull(tree.correctionLoadControl())' in field,
    'val exact=if(resolved.direct)fresh.nodes.single{it.visible && key.exact(it)}else resolved.parent' in field,
    'previous.direct && fresh.exactPreWorkoutField(key,exact)' in field,
    'else previous==resolved && fresh.correctionPreField(exact)==resolved' in field,
    'if(!resolved.direct)targets["correctionLabel"]=resolved.label' in field,
    'retainDragSources(fresh,targets,physicalDeadline)' in field,
    'sources.filterKeys{it!="correctionLabel"},LocalLoadEdit.CORRECTION,sources["correctionLabel"]' in field,
    'check(correctionPassiveAgrees(fresh,resolved,candidate,physicalDeadline))' in field,
    '(resolved==null || correctionPassiveAgrees(fresh,resolved,hand,physicalDeadline))' in field,
    '(armedResolved==null || correctionPassiveAgrees(armedPhysical,armedResolved,hand,physicalDeadline))' in field,
    'correctionPassiveAgrees(armedPhysical,checkNotNull(armedResolved),hand,physicalDeadline)' in field,
    'val held=hand.correctionPreLabel?:return field.direct' in actual_source,
    'hand.edit!=LocalLoadEdit.CORRECTION || field.direct || field.label!=held.original' in actual_source,
    'currentPassiveRepsLabel(load.source,held.source,field.label,t.windowId,deadline,t.listViewport(),true,LocalWorkoutField.THIRD_LOAD)' in actual_source,
    'retainedActualFocus(root.source,load.source,t.windowId,deadline,field.parent.focused,"501")' in actual_source,
    'current==load.source && dragNode(current,field.parent.path)==field.parent' in actual_source,
    'correctionPreLabel?.source?.recycle()' in raw,
    'val correctionSeed=hand.correctionPreLabel' in scoped,
    'check(correctionSeed==null || edit==LocalLoadEdit.CORRECTION)' in scoped,
    'AccessibilityNodeInfo.obtain(it.source).also{copy->labelCopies+=copy}' in scoped,
    'var boundPassive:Boolean?=if(correctionSeed!=null)true else null' in scoped,
    'currentLabelTransition(prior,current,checkNotNull(boundPassive),passive,true,true)' in scoped,
    'correctionSeedFirstMode=if(passive)"passive"else "direct"' in scoped,
    '"correctionPassiveLabelContinuity" to obj(' in scoped,
    '"passiveCorrectionPreTap" to obj(' in field,
    '"onePhysicalParentTap" to JsonPrimitive(true),"noLabelAction" to JsonPrimitive(true)' in field,
    'exactVisibleLabels==1 && visibleEnabledLabel && exactPassiveRole && immediateSameRect' in java_actual,
    "passive_used==('correctionPassiveLabelContinuity' in input_receipt)" in correction_actual_v,
    "passive_correction_used=correction and 'correctionPassiveLabelContinuity' in m" in correction_actual_v,
    "verify_correction_passive_physical(physical['passiveCorrectionPreTap'],target)" in correction_actual_v,
):
    check(ok)
# No added tree/tap/page in the new pure resolution/actual retained source
# proof; only already scoped actual provider identity reads, no action.
for branch in (resolver,actual_source):
    check(not any(x in branch for x in ('performAction(','device.','sleep(','waitReal(','freshDragTree(','tree(')))
for fun_name,end,body in (('        fun click(','        fun reveal(',click),('        fun reveal(','        fun focusedTimeline(',reveal),
    ('        fun typeLocalInvalidLoad(','        fun fieldValue(',scoped)):
    old=s[s.index(fun_name):s.index(end,s.index(fun_name))]
    for action in ('performAction(','device.click(','device.swipe(','SystemClock.sleep(','waitReal{','repeat(7){slot->'):
        check(body.count(action)==old.count(action))
# Supplementary exact-label/parent geometry model: not installed evidence
# and not a substitute for reciprocal source/actual focus proof. The actual
# Kotlin guard above requires every corresponding clause and the original
# direct predicate when the literal is on the editable itself.
from copy import deepcopy
parent={'path':[0,2],'rect':[34,290,155,360],'text':'501','desc':None,'visible':True,
    'enabled':True,'editable':True,'clickable':True,'clickAction':True,'setText':True,'scroll':False,'dismiss':False,'focus':False}
child={'path':[0,2,0],'rect':[34,290,155,360],'text':None,'desc':'THIRD_LOAD','visible':True,
    'enabled':True,'editable':False,'clickable':False,'clickAction':False,'setText':False,'scroll':False,'dismiss':False,'focus':False,'passive':True}
def model(nodes,root=(0,0,320,640),viewport=(0,208,320,616),owner=True,ime_clear=True,higher_clear=True,scope=True):
    matches=[n for n in nodes if n['visible'] and n['desc']=='THIRD_LOAD']
    if len(matches)!=1:return None
    label=matches[0]
    if label['enabled'] and (label['clickable'] or label['editable']):return 'direct'
    parents=[n for n in nodes if n['path']==label['path'][:-1]]
    if len(parents)!=1:return None
    p=parents[0];r=p['rect']
    def contains(outer,inner):return outer[0]<=inner[0]<inner[2]<=outer[2] and outer[1]<=inner[1]<inner[3]<=outer[3]
    partial=viewport[0]<=r[0]<r[2]<=viewport[2] and r[1]<viewport[3] and r[3]>viewport[1] and ((r[1]<viewport[1])!=(r[3]>viewport[3]))
    nested=any(n['path'][:len(p['path'])]==p['path'] and len(n['path'])>len(p['path']) and
        any(n[k] for k in ('editable','clickable','clickAction','scroll','dismiss')) for n in nodes)
    focused=[n for n in nodes if n['focus']]
    return 'passive' if (label['enabled'] and label.get('passive') and not label['editable'] and not label['clickable'] and not label['clickAction'] and
        label['rect']==r and p['visible'] and p['enabled'] and p['editable'] and p['clickable'] and p['clickAction'] and p['setText'] and p['text']=='501' and
        not p['scroll'] and not p['dismiss'] and not nested and (not focused or focused==[p]) and contains(root,r) and
        (contains(viewport,r) or partial) and r[2]-r[0]>=48 and r[3]-r[1]>=48 and owner and ime_clear and higher_clear and scope) else None
check(model([parent,child])=='passive')
direct=deepcopy(parent);direct['desc']='THIRD_LOAD';check(model([direct])=='direct')
partial=deepcopy([parent,child]);partial[0]['rect']=[34,185,155,255];partial[1]['rect']=partial[0]['rect'];check(model(partial)=='passive')
for k,val in [('text','14'),('visible',False),('enabled',False),('editable',False),('clickable',False),('clickAction',False),
    ('setText',False),('scroll',True),('dismiss',True),('path',[0,3]),('rect',[35,290,155,360])]:
    bad=deepcopy([parent,child]);bad[0][k]=val;check(model(bad) is None)
for k,val in [('visible',False),('enabled',False),('passive',False),('path',[0,2,2,0]),('desc','OTHER_FIELD'),
    ('rect',[34,291,155,360]),('focus',True)]:
    bad=deepcopy([parent,child]);bad[1][k]=val;check(model(bad) is None)
for bounds_bad in ([34,10,155,70],[34,290,50,360],[34,290,155,310],[0,200,321,270],[34,100,155,650]):
    bad=deepcopy([parent,child]);bad[0]['rect']=bounds_bad;bad[1]['rect']=bounds_bad;check(model(bad) is None)
duplicate=deepcopy(child);duplicate['path']=[0,2,1];check(model([parent,child,duplicate]) is None)
check(model([direct,child]) is None);check(model([child]) is None)
nested=deepcopy(child);nested['path']=[0,2,1];nested['desc']=None;nested['clickable']=True
check(model([parent,child,nested]) is None)
other_focus=deepcopy(parent);other_focus.update(path=[0,3],focus=True,text='10')
check(model([parent,child,other_focus]) is None)
for flag in ('owner','ime_clear','higher_clear','scope'):
    check(model([parent,child],**{flag:False}) is None)
print(f'Local initial FOCUS dismissible absence source: {controls} checks passed')

# Exact actual post-action scope; no generic null-child skip or retry.
rb=readback_actual_s
path=rb[rb.index('    private fun dragCurrentPath('):rb.index('    private fun retainDragSources(')]
reader=rb[rb.index('    private fun readRetainedDragSources('):rb.index('    private fun freshDragTree(')]
input_phase=rb[rb.index('        fun typeLocalInvalidLoad('):rb.index('        fun fieldValue(')]
cut=input_phase[input_phase.index('                val readbackAnchor=accepted'):input_phase.index('                var actualLabelCopy:')]
for clause in (
    'observeMissingChild:((AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=null' in path,
    'if(currentChild==null)observeMissingChild?.invoke(child,parent,count,i,indices.size)' in path,
    'val candidate=checkNotNull(currentChild)' in path,
    'refreshedDragNode(child,window,deadline)' in path and 'refreshedDragNode(parent,window,deadline)' in path,
    'matches==1 && index>=0' in path and 'back==parent' in path,
    'observeMissingChild:((String,AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=null' in reader,
    'all.values.forEach{it.source.recycle()};throw e' in reader,
    'edit==LocalLoadEdit.INVALID && reading && acted && scopeReady' in cut,
    'expectedValue==edit.after && stage in setOf("READBACK","FRESH_READBACK")' in cut,
    'readbackNullChildDiscard==null && readbackAnchor!=null && readbackAnchor==priorReadyKey' in cut,
    'lastReadyStage==InitialViewportReadyStage.ARMED && priorReadbackInventory!=null' in cut,
    'readbackAnchor.nativeBounds==native.bounds' in cut and 'imeShown && ime.windowId==readbackAnchor.imeWindow' in cut,
    'kind in setOf("list","load") && child!=parent' in cut,
    'ownedDragNode(child,window) && ownedDragNode(parent,window)' in cut,
    'childEntry.parentIndex==parentIndex && childEntry.node.path.dropLast(1)==parentEntry.node.path' in cut,
    'prior.entries.count{it.source==child}==1 && prior.entries.count{it.source==parent}==1' in cut,
    'priorCount==count && priorChildSlot!=null && priorChildSlot in 0 until count' in cut,
    'origin.node.path.size-childEntry.node.path.size==depth' in cut,
    'relativeElapsed in 0L until 5000L' in cut,
    'catch(miss:ScopedReadbackNullChild)' in cut and 'return null' in cut,
    'entirePartialReadDiscarded' in cut and 'readbackNullChildDiscard==null' in cut,
    'val first=observe(edit.after,true,rbDeadline,"READBACK")' in input_phase,
    'val fresh=observe(edit.after,true,rbDeadline,"FRESH_READBACK")' in input_phase,
    'fresh!=null && fresh==first && fresh.imeWindow==checkNotNull(accepted).imeWindow' in input_phase,
    'val read=checkNotNull(finalRead);check(acted && hardScope(true))' in input_phase,
    'completeReadbackReceipt' in input_phase and 'completeEqualReadbackPair' in input_phase,
    'readbackNullChildDiscardDiagnostic' in input_phase,
    not any(token in cut for token in ('performAction(', 'device.', 'SystemClock.sleep(', 'waitReal(', 'tree(', 'hardScope(', 'freshDragTree(')),
    input_phase.count('performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1,
    'readback_discard_used=not correction' in readback_actual_v,
    '0<=m[\'discardElapsedMs\']<m[\'completedPairElapsedMs\']==readback_elapsed<=5000' in readback_actual_v,
):check(clause)
print(f'Initial501 post-action readback null-child exact source: {controls} total checks passed')

# Physical-first exact mode source constraints, independently of prior hashes.
physical=physical_first_actual_s
field=physical[physical.index('        fun fieldValue('):physical.index('        fun hideIme(')]
click_physical=physical[physical.index('        fun click('):physical.index('        fun reveal(')]
hide=physical[physical.index('        fun hideLocalTypedIme('):physical.index('        fun menu(')]
actual=physical[physical.index('    private fun actualOrdinaryTypedField('):physical.index('    private fun setFocusedText(')]
typed_physical=physical[physical.index('        fun typed('):physical.index('        val committedRealFrames')]
for clause in (
    'physicalFirstExpected=if(BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation)two else null' in physical,
    'if(workoutField!=null || physicalFirstLoad)checkNotNull(fieldTapTrace).invoke(last,n)' in click_physical,
    'first.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,target)' in click_physical,
    'tree.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,node) && physicalFirstEditableRole(node)' in field,
    'val sources=retainDragSources(tree,linkedMapOf("root"' in field,
    'ordinaryDragSourceAgrees(tree,node,sources,physicalDeadline)' in field,
    'native.ime==false' in field and 'rows?.size==3' in field,
    'auth==physical.auth else auth==accessibilityScope' in field and 'auth==physical.auth else auth==accessibilityScope' in hide,
    'if(workoutField==null)return snapshot.nodes.any{it.visible && it.editable && it.focused && predicate(it)}' in field,
    'val field=checkNotNull(snapshot.focusedWorkoutField(LocalWorkoutField.THIRD_LOAD,checkNotNull(tap)))' in field and 'physicalFocusAdmission=coherent;strictOriginalPredicate=actualReady;physicalFocusDeadline=started+5000L' in field,
    'if(physicalFirst){strictPassed=true;passed=strictOriginalPredicate}else passed=true' in field,
    'native.ime==true && ime.shown==true && ime.count==1 && ime.windowId!=null' in field,
    'snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}==1' in field,
    'physicalIme==checkNotNull(physicalFocusAdmission).ime' in field,
    'physicalArmedGeometry=physicalShownGeometry' in field and 'physicalArmedPassiveActions=passiveDragActionProof' in field,
    'physical-third-load-strict-focus-ready' in field,
    'focusReadyGeometry' in physical_first_actual_v and 'armedGeometry' in physical_first_actual_v,
    'actualRoot==checkNotNull(physical.sources["root"]).source' in field and 'node==checkNotNull(physical.sources["load"]).source' in field,
    'actualList==checkNotNull(physical.sources["list"]).source' in field,
    'PhysicalFirstTypedBinding(physical.auth' in field and 'physicalFirst?.listSource?.recycle()' in physical,
    'actualOrdinaryTypedField(snapshot,field,checkNotNull(origin),pre,effectiveField,value,rbDeadline)' in field,
    'actualOrdinaryTypedField(t,field,origin,input.pre,input.key,value,deadline)' in hide,
    'actual==physical.listSource' in actual and 'dragNode(actual,list.path)==list' in actual,
    'focus==node && focus==origin.fieldSource' in actual and 'passiveDragLabel(actual,key.literal)' in actual,
    'originalTypedScope(true)' in field and 'physicalReadback=field' in field,
    'physicalFirstLoadBinding' in field and 'physicalFirstLoadBinding' in hide,
    'if(fieldProof!=null && physicalFirstExpected!=null)' in typed_physical,
    'else if(fieldProof!=null)' in typed_physical and 'localPriorInputs[fieldProof.key]' in typed_physical,
    'verify_physical_first_load(a[\'physicalFirstLoadInput\'],a[\'physicalFirstLoadBack\'])' in physical_first_actual_v,
    'setFocusedText(focused,value,t.windowId)' in field and field.count('setFocusedText(focused.parent,value,t.windowId')==1,
    hide.count('device.pressKeyCode(KeyEvent.KEYCODE_BACK)')==1,
):check(clause)
print(f'Physical first third-load strict reuse: {controls} total source checks passed')

# Actual post-action passive refresh: one common discard, exact known source,
# complete current reciprocal source/parent and original equal pair.
passive=readback_passive_actual_s
scan=passive[passive.index('    private fun freshDragTree('):passive.index('    // Exact passive current label under the same retained editable.') ]
input_phase=passive[passive.index('        fun typeLocalInvalidLoad('):passive.index('        fun fieldValue(')]
for ok in (
    'val readback:Boolean=false,val readbackProtected:Set<Int>?=null,val readbackAlreadyDiscarded:Boolean=false' in passive,
    'fun alreadyReadbackDiscarded()=readbackNullChildDiscard!=null || readbackPassiveDiscard!=null' in input_phase,
    'eligibleReadback=readbackMode && scopeReady && !alreadyReadbackDiscarded()' in input_phase,
    'edit==LocalLoadEdit.INVALID && reading && acted && expectedValue==edit.after' in input_phase,
    'priorReadbackInventory,eligibleReadback && readbackProtected!=null' in input_phase,
    'chains.keys==setOf("root","list","load","loadLabel","reps","repsLabel")' in input_phase,
    'scoped.readbackProtected?.let{index !in it}==true' in scan,
    'if(scoped.readback)peripheralPassiveLeaf(checkNotNull(priorNode).node)' in scan,
    'scoped.allow && !refreshed && ownedBefore && same && ownedAfter && known && passive && outside' in scan,
    'priorParent.source==parent && nonActionParent(priorParent.node)' in scan,
    'checkNotNull(priorNode).node.path==path && priorParent.node.path==path.dropLast(1)' in scan,
    'priorParent.node.postDragRole?.childCount==childCount' in scan,
    'again.refresh() && again==childBefore && again==n && ownedDragNode(again,window)' in scan,
    'samePeripheralRole(checkNotNull(priorNode).node,dragNode(again,path))' in scan,
    'finalCount==childCount && lastParent.postDragRole?.childCount==finalCount' in scan,
    'uniqueChildIndex=matches==1 && actualIndex==i' in scan,
    'throw ScopedReadbackPassiveMiss(index,obj(' in scan,
    'if(!transferred)currentLabel?.recycle();seen.forEach{it.recycle()};root.recycle()' in scan,
    'catch(miss:ScopedReadbackPassiveMiss)' in input_phase and 'entirePartialReadDiscarded' in input_phase,
    'completeReadbackPassiveSource(checkNotNull(scan?.next),checkNotNull(readbackPassivePriorIndex))' in input_phase,
    'currentIndex>=0 && currentIndex !in complete.critical' in input_phase,
    'current.source==old.source && samePeripheralRole(old.node,current.node) && current.node.path==old.node.path' in input_phase,
    'currentParent.source==oldParent.source && currentParent.node.path==oldParent.node.path' in input_phase,
    'chains.values.none{recoveredReadbackIndex in it}' in input_phase,
    'if(scan!=null && !reading)' in input_phase,
    'if(scan.readback)readbackPassiveFailure=scan.failure else enumerationFailure=scan.failure' in input_phase,
    'readbackPassiveFirstReproved=false;readbackPassiveFreshReproved=false' in input_phase,
    'check(readbackPassiveDiscard==null || readbackPassiveFirstReproved && readbackPassiveFreshReproved)' in input_phase,
    'readbackPassiveDiscard?.let' in input_phase and 'readbackNullChildDiscard==null' in input_phase,
    'assert not (readback_discard_used and readback_passive_used)' in readback_passive_actual_v,
    'readback_passive_used=not correction' in readback_passive_actual_v,
    input_phase.count('performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1,
    input_phase.count('val rbStart=SystemClock.elapsedRealtime();val rbDeadline=rbStart+5000L')==1,
):check(ok)
print(f'Initial501 post-action passive complete readback: {controls} total source checks passed')

# Old full source exactly reconstructed above; actual new branch only.
row_cadence=row_cadence_actual[row_cadence_actual.index('        fun reveal('):row_cadence_actual.index('        fun typeLocalInvalidLoad(')]
for ok in (
    'val localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault' in row_cadence,
    'expectedRow==1 && app.packageName=="es.codeoverdose.gym.timerqa"' in row_cadence,
    'marginOnly=localSecondPhysical && action.bottom<=list.bottom && contained(action,list) && contained(label,list)' in row_cadence,
    'if(marginOnly)return deficit.takeIf{it in 1..rowMargin && it==action.bottom-(list.bottom-rowMargin)}' in row_cadence,
    'row==null && finalRow==null && found==null && finalFound==null' in row_cadence,
    't.nodes.none(predicate) && finalTree.nodes.none(predicate) && forward && down' in row_cadence,
    'paddedEndpointsClear(t,lane) && paddedEndpointsClear(finalTree,lane)' in row_cadence,
    'localAbsentCadence=localSecondPhysical && !shallowCorrection && !derivedGap' in row_cadence,
    'val steps=if(shallowCorrection)16 else if(localAbsentCadence)24' in row_cadence,
    'if(shallowCorrection || localAbsentCadence)steps*60L' in row_cadence,
    'deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L' in row_cadence,
    'localSecondPhysicalRowCorrection' in row_cadence and 'if(localRowCorrection!=null)geometry+' in row_cadence,
    row_cadence.count('device.swipe(')==1,
):check(ok)
print(f'Physical second-row cadence and margin: {controls} total source checks passed')

# Only the exact post-action correction branch can discard this complete
# disagreement, once. Never grant readiness to it.
correction_input=correction_stale_actual_s[correction_stale_actual_s.index('        fun typeLocalInvalidLoad('):
    correction_stale_actual_s.index('        fun fieldValue(')]
start=correction_input.index('                    // CORRECTION post-action only:')
end=correction_input.index('                    check(sameContext && editableRole',start)
cut=correction_input[start:end]
for clause in (
    'if(edit==LocalLoadEdit.CORRECTION && reading && acted && !sameFieldNongeometry)' in cut,
    'edit.before=="501" && edit.after=="14"' in cut,
    'expectedValue==edit.after && stage in setOf("READBACK","FRESH_READBACK")' in cut,
    'old!=null && old==priorReadyKey && priorInventory!=null' in cut and 'lastReadyStage==InitialViewportReadyStage.ARMED' in cut,
    '!alreadyReadbackDiscarded()' in cut,
    'old.field.text==edit.before && directField.node==old.field' in cut,
    'field==old.field.copy(text=edit.after)' in cut,
    'directField.node.copy(text=edit.after)==field' in cut,
    '!sameFieldNongeometry && !sameContext && !sameNode && !ready' in cut,
    'sameRetainedSources' in cut and 'sameRootKey && sameListKey && sameResolvedList && exactCurrentRootBounds' in cut,
    'directFieldInCurrentList && directFieldInCurrentRoot && directFieldMin48' in cut,
    'directField.node.path==field.path && directField.node.rect==field.rect' in cut,
    'editableRole && exactValue && knownValue && exactFocus' in cut,
    'labelVerified && labels.size==1 && actualLabel!=null' in cut and 'currentLabelTransition(priorLabel,actualLabel,priorPassive,passive,true,true)' in cut,
    'noNestedActions" to JsonPrimitive(noNested)' in cut,
    'positive && clip!=null' in cut and 'siblingClear && higher?.clear==true' in cut,
    'uniqueOwnedWindow" to JsonPrimitive(uniqueWindow)' in cut,
    'old.ownerWindow==window && old.nativeBounds==native.bounds' in cut and 'old.imeWindow==ime.windowId' in cut,
    'imeShown && keyboard!=null && !Rect.intersects(field.rect,keyboard.rect) && finalNative' in cut,
    'sameHandleOrAbsent" to JsonPrimitive(sameHandleAfter)' in cut,
    'wholeRawVmEditedScope" to JsonPrimitive(scopeReady)' in cut,
    'relativeElapsed in 0L until 5000L && SystemClock.elapsedRealtime()<deadline' in cut,
    'val discard=proof.values.all{it==JsonPrimitive(true)}' in cut,
    cut.count('return null')==1 and 'if(discard)' in cut and 'entireIncoherentObservationDiscarded' in cut,
    not any(token in cut for token in ('performAction(', 'device.', 'SystemClock.sleep(', 'waitReal(', 'tree(', 'hardScope(', 'freshDragTree(', 'boundLabel=', 'boundPassive=', 'lastTree=', 'accepted=', 'readyKey=')),
    'correctionStaleReadbackDiscard!=null' in correction_input,
    correction_input.count('performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1,
    correction_input.count('val rbStart=SystemClock.elapsedRealtime();val rbDeadline=rbStart+5000L')==1,
    'val first=observe(edit.after,true,rbDeadline,"READBACK")' in correction_input,
    'val fresh=observe(edit.after,true,rbDeadline,"FRESH_READBACK")' in correction_input,
    'fresh!=null && fresh==first && fresh.imeWindow==checkNotNull(accepted).imeWindow' in correction_input,
    'val read=checkNotNull(finalRead);check(acted && hardScope(true))' in correction_input,
    'readbackNullChildDiscard==null && readbackPassiveDiscard==null' in correction_input,
    'finalRead==read && read.field.text==edit.after && edit.after=="14"' in correction_input,
    'correctionStaleReadbackDiscardDiagnostic' in correction_input,
    "correction_stale_used=correction and 'correctionStaleReadbackDiscard' in m" in correction_stale_actual_v,
    "assert sum((readback_discard_used,readback_passive_used,correction_stale_used))<=1" in correction_stale_actual_v,
    "0<=m['discardElapsedMs']<m['completedPairElapsedMs']==readback_elapsed<=5000" in correction_stale_actual_v,
):check(clause)
print(f'Correction-only stale text post-action readback: {controls} total source checks passed')

# Product layout precise inverse proves no other production changes.
app_layout=(ROOT/'android/app/src/main/java/es/codeoverdose/gym/ui/GymApp.kt').read_text()
workout_layout=(ROOT/'android/app/src/main/java/es/codeoverdose/gym/ui/WorkoutScreens.kt').read_text()
# Pinned exact Crono design inverse. The reviewed design is removed first, so
# every earlier product layout control still runs on byte-identical old files.
design_projection=(ROOT/'android/live-qa/crono-design-source-projection.json').read_bytes()
check(sha256(design_projection).hexdigest()=='6b751376476091b72308d2543f59d49191bfb46d91a38a323f8810404cf2a910')
check(sha256((ROOT/'android/app/src/main/java/es/codeoverdose/gym/ui/HomeScreen.kt').read_bytes()).hexdigest()=='50cafb160efa9374896f385afd3804d5341d779e995d94b1605be35e6e91b912')
design=json.loads(design_projection);check(set(design)=={'app','workout'})
for old,new,count in reversed(design['app']):
    check(bool(new) and app_layout.count(new)==count);app_layout=app_layout.replace(new,old)
for old,new,count in reversed(design['workout']):
    check(bool(new) and workout_layout.count(new)==count);workout_layout=workout_layout.replace(new,old)
check('CronoHomeContent' not in app_layout and 'CronoRestConsole' not in workout_layout)
check(app_layout.count('                    // Scaffold has physically applied its safe content\n                    // padding. Only the workout consumes it before the\n                    // scrolling slot handles the remaining actual IME.\n                    val workoutInsets=if(screen=="session")Modifier.consumeWindowInsets(padding)else Modifier\n                    Box(Modifier.padding(padding).then(workoutInsets).fillMaxSize()) {')==1)
app_layout=app_layout.replace('                    // Scaffold has physically applied its safe content\n                    // padding. Only the workout consumes it before the\n                    // scrolling slot handles the remaining actual IME.\n                    val workoutInsets=if(screen=="session")Modifier.consumeWindowInsets(padding)else Modifier\n                    Box(Modifier.padding(padding).then(workoutInsets).fillMaxSize()) {','                    Box(Modifier.padding(padding).fillMaxSize()) {')
check(workout_layout.count('        // Only the scrolling slot shrinks below the same fixed rest\n        // banner. Scaffold already consumed the navigation-bar padding.\n        // The extra four dp exists only with a real bottom IME inset, so\n        // a fully contained focused field keeps its entire lower border.\n        val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)\n        Box(Modifier.weight(1f).imePadding().padding(bottom=if(imeBottom>0)4.dp else 0.dp)) {\n        LazyColumn(state=listState,modifier=Modifier.fillMaxSize().onGloballyPositioned{listPosition.coordinates=it},contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {')==1)
workout_layout=workout_layout.replace('        // Only the scrolling slot shrinks below the same fixed rest\n        // banner. Scaffold already consumed the navigation-bar padding.\n        // The extra four dp exists only with a real bottom IME inset, so\n        // a fully contained focused field keeps its entire lower border.\n        val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)\n        Box(Modifier.weight(1f).imePadding().padding(bottom=if(imeBottom>0)4.dp else 0.dp)) {\n        LazyColumn(state=listState,modifier=Modifier.fillMaxSize().onGloballyPositioned{listPosition.coordinates=it},contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {','        LazyColumn(state=listState,modifier=Modifier.weight(1f).onGloballyPositioned{listPosition.coordinates=it},contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {')
check(workout_layout.count('        if(!submitted) item { TextButton(onClick={ cancel=true },modifier=Modifier.fillMaxWidth()) { Text(l("Descartar entrenamiento en curso","Discard current workout"),color=MaterialTheme.colorScheme.error) } }\n        }\n    }\n    }\n    if(cancel)')==1)
workout_layout=workout_layout.replace('        if(!submitted) item { TextButton(onClick={ cancel=true },modifier=Modifier.fillMaxWidth()) { Text(l("Descartar entrenamiento en curso","Discard current workout"),color=MaterialTheme.colorScheme.error) } }\n        }\n    }\n    }\n    if(cancel)','        if(!submitted) item { TextButton(onClick={ cancel=true },modifier=Modifier.fillMaxWidth()) { Text(l("Descartar entrenamiento en curso","Discard current workout"),color=MaterialTheme.colorScheme.error) } }\n    }\n    }\n    if(cancel)')
check(sha256(app_layout.encode()).hexdigest()=='c0a6440e127223adb6519f89795555a142940e98bf4271065604cb4fe4716c58')
check(sha256(workout_layout.encode()).hexdigest()=='36b5ff8d5cdafd77c618a6103935f3c9df89bd9ddd8c4e0a98711e426eec8840')
# Current source-only contract; actual installed geometry remains required.
cur=session_ime_actual_s
helper=cur[cur.index('    private fun physicalViewport('):cur.index('    private fun label(value:String)')]
actual=cur[cur.index('    private fun actualBoundOrdinaryField('):cur.index('    private fun setFocusedText(')]
field=cur[cur.index('        fun fieldValue('):cur.index('        fun hideIme(')]
back=cur[cur.index('        fun hideLocalTypedIme('):cur.index('        fun menu(')]
focus=field[field.index('            fun physicalReady('):field.index('            fun ready(snapshot:Tree)')]
for fact in (
    'val list=t.listViewport();val pin=readTimer(t,1,requireRow=false).pinBounds' in helper,
    'kotlin.math.ceil(4f*density).toInt()' in helper,
    'list.bottom+margin<=keyboard.rect.top && field.parent.rect.bottom+margin<=keyboard.rect.top' in helper,
    'contained(pin,t.rootBounds) && pin.bottom<=list.top' in helper,
    '!Rect.intersects(pin,keyboard.rect)' in helper,
    'field.parent.rect.width()/density>=48f && field.parent.rect.height()/density>=48f' in helper,
    'current.left==original.left && current.right==original.right' in helper and 'current.height()==original.height()' in helper,
    'it.path==tap.path && it.visible && it.editable' in helper,
    'focusedWorkoutField(key,tap.copy(rect=Rect(current.rect)),requireFocus)' in helper,
    'if(physicalListSource==null)current.rect==pre.rect else physicalImeVerticalGeometry(pre.rect,current.rect)' in actual,
    'node==fieldSource && current.path==pre.path && originalGeometry && exactList' in actual,
    'actual==physicalListSource' in actual and 'dragNode(actual,list.path)==list' in actual,
    'ownedDragNode(back,workoutWindow) && back==parent' in actual or 'back==parent && ownedDragNode(back,workoutWindow)' in actual,
    'dragExact(current,field.parent)' in actual and 'passiveDragLabel(actual,key.literal)' in actual,
    'focus==node && focus==fieldSource' in actual,
    'physicalFirstReps || physicalFirst && !tracePhysicalThirdLoad && value=="10"' in field,
    'report["physicalFirstLoadInput"]?.jsonObject?.get("exactDraftValue")==JsonPrimitive(true)' in field,
    'report["physicalFirstLoadBack"]?.jsonObject?.get("exactWholeRawVmEdit")==JsonPrimitive(true)' in field,
    'rows[2].jsonObject["weight"]==str("14")' in field,
    'physicalFirstField=physicalKey' in field,
    'actualBoundOrdinaryField(snapshot,field,checkNotNull(hand.sources["root"]).source' in focus,
    'actual.sameSource && actual.exactRoleAndLabel && actual.sameFocus && !actual.noFocus' in focus,
    'dragRole(checkNotNull(hand.sources["load"]).original,field.parent)' in focus,
    'app.auth.scope()==hand.auth && app.database.draft(uid)==hand.draft' in focus,
    'vm.state.ownerGeneration==hand.auth.generation && vm.state.draft==hand.draft' in focus,
    'native.ime==true && ime.shown==true && ime.count==1' in focus,
    'lastNative.ime==true && localImeWindow()==ime' in focus,
    'val elapsed=SystemClock.elapsedRealtime()-started;check(elapsed in 0L until 5000L)' in focus,
    not any(token in focus for token in ('performAction(', 'device.', 'SystemClock.sleep(', 'waitReal(', 'tree(', 'setFocusedText(')),
    'physicalReady(tree(true,originalWindow,postDragRoles=true),started)' in field,
    'physicalFocusDeadline=started+5000L' in field,
    'exactPhysicalPreTapChain()' in field and 'current.identity()==focused.identity()' in field,
    'check(SystemClock.elapsedRealtime()<deadline)' in field,
    'val viewport=physicalViewport(snapshot,field,checkNotNull(ime))' in field,
    'check(SystemClock.elapsedRealtime()<rbDeadline)' in field,
    'val rbStarted=SystemClock.elapsedRealtime();val rbDeadline=rbStarted+5000L' in field,
    field.count('setFocusedText(focused.parent,value,t.windowId')==1,
    'physicalFirstRepsBinding' in field and 'physicalFirstLoadBinding' in field,
    'physicalImeField(input.key,input.pre,requireFocus=shown)' in back,
    'physicalViewport(t,exact,keyboard)' in back and 'if(physical!=null && viewport==null)return note' in back,
    'val quiet=LocalKeyboardAdmission.TypedClearStability(started)' in back and back.count('device.pressKeyCode(KeyEvent.KEYCODE_BACK)')==1,
    'sameRetainedOriginalFieldPathAndCurrentGeometryRole' in back and 'physicalImeViewport' in back,
    "verify_physical_first_load(a['physicalFirstRepsInput'],a['physicalFirstRepsBack'],reps=True)" in session_ime_actual_v,
):check(fact)
print(f'Session-only IME and actual retained physical load/reps: {controls} total source checks passed')

# Current exact local second-row independent real navigation clock. Actual
# timer-start and pin gates remain the exact old source by full projection.
nav_reveal=row_navigation_actual_s[row_navigation_actual_s.index('        fun reveal('):row_navigation_actual_s.index('        fun typeLocalInvalidLoad(')]
nav_scope=nav_reveal[nav_reveal.index('            val localSecondPhysical='):nav_reveal.index('            val accessibilityAtRevealStart=')]
for fact in (
    'BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault' in nav_scope,
    'expectedRow==1 && app.packageName=="es.codeoverdose.gym.timerqa"' in nav_scope,
    'InstrumentationRegistry.getArguments().getString("gymLocalTimerQa")=="demo-gym-sync-local-only"' in nav_scope,
    'val revealBudgetMs=if(localSecondPhysical)10000L else 5000L' in nav_scope,
    'val started=SystemClock.elapsedRealtime();val deadline=started+revealBudgetMs' in nav_scope,
    nav_reveal.count('repeat(7){slot->')==1 and nav_reveal.count('device.swipe(')==1,
    'check(predicate is ExactButton && predicate.set==set)' in nav_reveal,
    'if(localSecondPhysical)check(swipes<3 && deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L)' in nav_reveal,
    nav_reveal.index('check(swipes<3')<nav_reveal.index('val accepted=device.swipe('),
    'if(localSecondPhysical)steps*80L else if(shallowCorrection || localAbsentCadence)steps*60L' in nav_reveal,
    'val steps=if(shallowCorrection)16 else if(localAbsentCadence)24 else if(rowSelector!=null){if(normalProbe)48 else 32}else 24' in nav_reveal,
    'check(deadline-SystemClock.elapsedRealtime()>=300L)' in nav_reveal and 'SystemClock.sleep(300)' in nav_reveal,
    'Local second-row navigation deadline exceeded after settle' in nav_reveal and 'Local second-row navigation deadline exceeded after real swipe' in nav_reveal,
    'if(localSecondPhysical)it.with("localSecondRowBudgetMs" to JsonPrimitive(revealBudgetMs))else it' in nav_reveal,
    'if(reached)check(finished in started until deadline && swipes in 0..3 && attempts.size in 1..7' in nav_reveal,
    'rowObserved?.edge==RowEdge.INTERIOR && attempts.last().jsonObject["kind"]==str(RevealReadiness.ROW_REACHED.name)' in nav_reveal,
    'report=report.with("localSecondRowNavigation" to secondRowNavigation(true))' in nav_reveal,
    nav_reveal.index('report=report.with("localSecondRowNavigation"')<nav_reveal.index('revealProofs.size<12'),
    'localSecondRowNavigationFailure" to secondRowNavigation(false)' in nav_reveal,
    'val two=direct(1,12,resumed.generation)' in row_navigation_actual_s,
    'reveal(rowControl(set),forward,expectedRow=set)\n            val traceFirst=' in row_navigation_actual_s,
    'val low=SystemClock.elapsedRealtime();click(rowControl(set),listTarget=true' in row_navigation_actual_s,
    "verify_local_second_row_navigation(a['localSecondRowNavigation'])" in row_navigation_actual_v,
    "a['elapsedMs']+a['actualGestureMs']+300<=attempts[i+1]['elapsedMs']" in row_navigation_actual_v,
    "attempts[i-1]['kind']=='ROW_SETTLING'" in row_navigation_actual_v,
    "m['expectedRow'],m['budgetMs'],m['maxSlots'],m['maxSwipes'],m['reserveMsPerStep']" in row_navigation_actual_v,
):check(fact)
print(f'Exact local physical second-row independent navigation: {controls} total source checks passed')

# Current exact post-removal local physical reverse scope and complete source
# traversal. No extra action, navigation clock, generic or alternate edit.
cur=terminal_reverse_actual_s
snap=cur[cur.index('    private data class PhysicalTerminalTree('):cur.index('    private enum class KnownButton(')]
reveal=cur[cur.index('        fun reveal('):cur.index('        fun typeLocalInvalidLoad(')]
reverse=cur[cur.index('                    val terminalMarkersBefore='):cur.index('                    val from=if(down)')]
observations=cur[cur.index('                    if(physicalTerminalReverseSent){'):cur.index('                    if(gapSelector!=null && (gapBefore==null')]
for fact in (
    'root==other.root && list==other.list' in snap and 'listNode.path==other.listNode.path && listNode.rect==other.listNode.rect' in snap,
    'ACTION_SCROLL_BACKWARD.id in supported' in snap and 'ACTION_SCROLL_UP.id in supported' in snap,
    'ACTION_SCROLL_FORWARD.id in supported' in snap and 'ACTION_SCROLL_DOWN.id in supported' in snap and 'backward && !onward' in snap,
    'refreshedDragNode(n,window,deadline)' in snap and 'ownedDragNode(back,window) && back==parent' in snap,
    'if(held in seen)' in snap and 'val child=checkNotNull(n.getChild(i))' in snap,
    'seen.size<2048' in snap and 'path.size<=40' in snap and 'SystemClock.elapsedRealtime()<deadline' in snap,
    'windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}' in snap and 'seen.keys.forEach{it.recycle()};root.recycle()' in snap,
    not any(token in snap for token in ('performAction(', 'device.', 'SystemClock.sleep(', 'waitReal(')),
    'physicalPostRemovalAdd=postRemovalAddGeneration!=null && BuildConfig.LOCAL_TIMER_QA' in reveal,
    '!accessibilityNavigation && !normalProbe && !focusedDefault && expectedRow==null && predicate is ExactButton' in reveal,
    'predicate.named==KnownButton.ADD_SET && app.packageName=="es.codeoverdose.gym.timerqa"' in reveal,
    'removal["kind"]!=str(KnownButton.REMOVE_LAST.name)' in reveal,
    'app.auth.scope()==auth && auth.uid==uid && vm.state.account?.uid==uid' in reveal,
    'raw!=null && vm.state.draft==raw && rows?.size==2' in reveal and 'app.database.pending(uid).isEmpty()' in reveal,
    'it.generation==generation && it.exercise==0 && it.set==1 && it.duration==12L && it.running' in reveal,
    'if(physicalPostRemovalAdd)currentPhysicalTerminalTree(false)' in reveal and 'if(physicalPostRemovalAdd)currentPhysicalTerminalTree(true)' in reveal,
    reveal.count('physicalTerminalTree(deadline)')==1,
    'terminalMarkersBefore==terminalMarkersAfter' in reverse and 't.nodes.none(predicate) && finalTree.nodes.none(predicate)' in reverse,
    'first.sameList(last) && first.reverseOnly() && last.reverseOnly()' in reverse,
    'c.physicalGapWindow?.same(fresh.physicalGapWindow)==true && samePhysicalPostRemovalScope()' in reverse,
    'terminalPhysicalReverse->false' in reverse,
    'check(steps==24 && !down && from<to && revealBudgetMs==5000L' in reveal,
    reveal.count('device.swipe(')==1 and reveal.count('repeat(7){slot->')==1,
    'physicalTerminalReverseSent=true' in reveal and 'if(physicalPostRemovalAdd)check(!physicalTerminalReverseSent && samePhysicalPostRemovalScope())' in reveal,
    'witness.sameList(checkNotNull(terminalFirst)) && terminalNative?.same(c.physicalGapWindow)==true' in observations,
    'saveDelta>=-1 && discardDelta>=-1' in observations and 'saveDelta>1 && discardDelta>1' in observations,
    'terminalProgress=terminalProgress || markerMoved || terminalTargetAppeared' in observations,
    'check(!terminalTargetAppeared || gapBefore!=null)' in observations,
    't.nodes.count(predicate)==1 && gapButtonContext(t,gapBefore,list)' in observations,
    'gapButtonInterior(t,predicate,target)' in observations and 'terminalStable!=key' in observations,
    'full && terminalProgress && stableMs>=200L' in observations,
    'reverse["swipesAtReverse"]==JsonPrimitive(swipes)' in observations and 'accessibilityActionCount==accessibilityAtRevealStart' in observations,
    'settle();return@repeat' in observations and not any(token in observations for token in ('performAction(', 'device.', 'waitReal(')),
    'terminalFirst?.recycle();terminalFinal?.recycle();terminalWitness?.recycle()' in reveal,
    "verify_physical_terminal_add_reverse(a['localPhysicalTerminalAddReverse'],a['buttonProofs'])" in terminal_reverse_actual_v,
):check(fact)
print(f'Physical post-removal terminal reverse exact source: {controls} total source checks passed')
