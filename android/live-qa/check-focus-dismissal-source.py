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
print(f'Local initial FOCUS dismissible absence source: {controls} checks passed')
