#!/usr/bin/env python3
"""Exact old input/confirm source invariants and integrated-only reuse controls."""
from hashlib import sha256
from pathlib import Path

ROOT=Path(__file__).resolve().parents[2]
s=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/NativeRealTimerJourneyTest.kt').read_text()
v=(ROOT/'android/live-qa/validate-local-timer-evidence.py').read_text()
# Pinned exact inverse of the reviewed test-only additions, removed first so
# this control keeps judging the same original integrated helper bytes.
import json
partial_row_projection=(ROOT/'android/live-qa/focused-partial-row-source-projection.json').read_bytes()
assert sha256(partial_row_projection).hexdigest()=='972d45385f8c83332befd5e0e93d9ee34bd5a052a2246c67925c61c8dde6fa0a'
for old,new,count in reversed(json.loads(partial_row_projection)['kotlin']):
    assert new and s.count(new)==count;s=s.replace(new,old)
# Restore only exact passive focused failure geometry before the immutable
# integrated input helper projection. No acceptance predicate is altered.
FOCUSED_GEOMETRY_PROJECTION = [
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
focused_geometry_actual=s
for old,new,count in reversed(FOCUSED_GEOMETRY_PROJECTION):
    assert s.count(new)==count
    s=s.replace(new,old)
assert sha256(s[s.index('        fun typeLocalFocusedDefault('):s.index('        fun dismissLocalPostReturnIme(')].encode()).hexdigest()=='533234d5ad291d27114fbb4d43269e0874ab92fabb2c4043cb8028fcf8d152f2'
actual_t=s[s.index('        fun typeLocalFocusedDefault('):s.index('        fun dismissLocalPostReturnIme(')]
actual_h=s[s.index('        fun hideDefaultModalIme('):s.index('        fun waitDefaultPostConfirm(')]
c=s[s.index('        fun focusedConfirm('):s.index('        fun restDialog(')]
actual_r=s[s.index('        fun restDialog('):s.index('        fun typed(')]
checks=0


def check(ok):
    global checks
    assert ok
    checks+=1


# Closed inverse projection of the exact reviewed expiry-scope branch.
# Old edca full helper and every earlier golden remain independently pinned.
EXPIRY_PROJECTION = [
  [
    "            var scopeClauses:JsonObject?=null;var integratedScopeClauses:JsonObject?=null\n            fun hardScope(){\n                scopeClauses=null;integratedScopeClauses=null\n                val scope=app.auth.scope()\n                val rawOwner=scope==accessibilityScope && scope.uid==uid\n                val rawDefault=app.database.setting(uid,\"rest.default.duration\")==mode.defaultBefore.toString()\n                val rawCurrent=draft()\n                val rawDraft=rawCurrent.let{it[\"captureId\"]==str(capture) && it[\"userId\"]==str(uid) && it[\"routineId\"]==str(routine) && it[\"submitted\"]==JsonPrimitive(false)}\n                val rawTimeline=app.timer.state()?.let{focusedTimeline(it,expected)}==true\n                val vm=onMain{a,v->val base=listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && v.editors.screen.value==\"session\",\n                    v.state.account?.uid==uid && v.state.ownerGeneration==scope.generation,v.state.restDefaultDuration==mode.defaultBefore,\n                    v.state.draft?.let{it[\"captureId\"]==str(capture) && it[\"userId\"]==str(uid) && it[\"routineId\"]==str(routine) && it[\"submitted\"]==JsonPrimitive(false)}==true,\n                    v.state.rest?.let{focusedTimeline(it,expected)}==true)\n                    if(integratedDefault || integratedOverride)base+listOf(v.state.draft==frozenIntegratedDraft,v.state.draft==rawCurrent)else base}\n                scopeClauses=obj(\"rawOwnerGeneration\" to JsonPrimitive(rawOwner),\"rawDefault\" to JsonPrimitive(rawDefault),\n                    \"rawDraftScope\" to JsonPrimitive(rawDraft),\"rawTimeline\" to JsonPrimitive(rawTimeline),\n                    \"vmResumedSession\" to JsonPrimitive(vm[0]),\"vmOwnerGeneration\" to JsonPrimitive(vm[1]),\n                    \"vmDefault\" to JsonPrimitive(vm[2]),\"vmDraftScope\" to JsonPrimitive(vm[3]),\"vmTimeline\" to JsonPrimitive(vm[4]))\n                if(integratedDefault || integratedOverride){\n                    val rows=((rawCurrent[\"exercises\"] as? JsonArray)?.singleOrNull() as? JsonObject)?.get(\"sets\") as? JsonArray\n                    val third=rows?.getOrNull(2) as? JsonObject\n                    val exactThird=rows?.size==3 && third?.get(\"weight\")==str(\"14\") && third?.get(\"reps\")==str(\"10\")\n                    val rawFrozen=frozenIntegratedDraft!=null && rawCurrent==frozenIntegratedDraft && app.database.draft(uid)==frozenIntegratedDraft\n                    val queueEmpty=app.database.pending(uid).isEmpty()\n                    val noNavigation=accessibilityActionCount==integratedNavigationBefore && physicalRevealCount==integratedRevealBefore\n                    integratedScopeClauses=obj(\"sameFrozenRawDraft\" to JsonPrimitive(rawFrozen),\n                        \"sameFrozenVmDraft\" to JsonPrimitive(vm[5]),\"sameRawVmDraft\" to JsonPrimitive(vm[6]),\n                        \"exactThirdLoad14Reps10\" to JsonPrimitive(exactThird),\"queueEmpty\" to JsonPrimitive(queueEmpty),\n                        \"navigationUnchanged\" to JsonPrimitive(noNavigation),\"rawOwnerDefaultTimelineAndVmScope\" to JsonPrimitive(\n                            rawOwner && rawDefault && rawDraft && rawTimeline && vm.take(5).all{it}))\n                    check(rawFrozen && exactThird && queueEmpty && noNavigation)\n                }\n                check(rawOwner && rawDefault && rawDraft && rawTimeline && vm.all{it})\n            }\n",
    "            var scopeClauses:JsonObject?=null;var integratedScopeClauses:JsonObject?=null\n            val integrated=integratedDefault || integratedOverride\n            // Only the two integrated modal inputs may see one legitimate\n            // autonomous expiry write. No action or additional waiting is\n            // authorized by this fence; every other draft change stays fatal.\n            var integratedBaseline=frozenIntegratedDraft\n            var priorCompleteScheduled=false\n            var lockedExpiryTimer:RestState?=null;var lockedAlertPostTime:Long?=null\n            var expiryTransition:JsonObject?=null;var expiryDiagnostic:JsonObject?=null\n            var subsequentLockedScopes=0\n            val dueElapsed=expected.startElapsed+expected.duration*1000-expected.accumulated\n            val dueEpoch=expected.startEpoch+expected.duration*1000-expected.accumulated\n            val notifiedExpected=expected.copy(notified=true,scheduled=false)\n            fun activeRest(d:JsonObject?):JsonElement?=\n                (((d?.get(\"exercises\") as? JsonArray)?.getOrNull(expected.exercise) as? JsonObject)\n                    ?.get(\"sets\") as? JsonArray)?.getOrNull(expected.set)?.let{(it as? JsonObject)?.get(\"rest\")}\n            // Bounded redacted classification: no keys, values, identifiers\n            // or arbitrary tree/draft text are written to the evidence.\n            fun changedFields(a:JsonElement?,b:JsonElement?,left:Int=8,depth:Int=0):Int{\n                if(a==b || left==0)return 0\n                if(depth>=12)return left\n                var count=0\n                when{\n                    a is JsonObject && b is JsonObject->for(key in a.keys+b.keys){\n                        count+=changedFields(a[key],b[key],left-count,depth+1);if(count==left)break\n                    }\n                    a is JsonArray && b is JsonArray && a.size==b.size->for(i in a.indices){\n                        count+=changedFields(a[i],b[i],left-count,depth+1);if(count==left)break\n                    }\n                    else->return 1\n                }\n                return count\n            }\n            fun recordModalScope(stage:String,entry:Pair<String,JsonElement>,failure:Boolean=false){\n                val extra=if(failure)expiryDiagnostic?.let{(receiptPrefix+\"ExpiryDraftDiagnostic\") to it}\n                else expiryTransition?.let{(receiptPrefix+\"ExpiryDraftTransition\") to\n                    it.with(\"subsequentLockedScopeChecks\" to JsonPrimitive(subsequentLockedScopes),\n                        \"lockedThroughLastCompleteScope\" to JsonPrimitive(true))}\n                if(extra==null)record(stage,entry)else record(stage,entry,extra)\n            }\n            data class ModalScopeVm(val clauses:List<Boolean>,val draft:JsonObject?,val timer:RestState?,val pendingEmpty:Boolean)\n            fun hardScope(){\n                scopeClauses=null;integratedScopeClauses=null\n                // RestTimer.state/due/restore use the same synchronized\n                // monitor. Bracket ALL integrated draft/VM/alert reads so a\n                // partially published deliverDue cannot mint a transition.\n                val timerBefore=if(integrated)app.timer.state()else null\n                val scope=app.auth.scope()\n                val rawOwner=scope==accessibilityScope && scope.uid==uid\n                val rawDefault=app.database.setting(uid,\"rest.default.duration\")==mode.defaultBefore.toString()\n                val rawCurrent=draft()\n                // The first raw draft is the earliest changed publication\n                // being proved. Later scope work must never enlarge its\n                // possible measured-seconds interval.\n                val rawDraftObservedElapsed=if(integrated)SystemClock.elapsedRealtime()else -1L\n                val rawDraft=rawCurrent.let{it[\"captureId\"]==str(capture) && it[\"userId\"]==str(uid) && it[\"routineId\"]==str(routine) && it[\"submitted\"]==JsonPrimitive(false)}\n                val rawTimeline=(if(integrated)timerBefore else app.timer.state())?.let{focusedTimeline(it,expected)}==true\n                val (vm,vmDraft,vmTimer,vmQueueEmpty)=onMain{a,v->val state=v.state\n                    val base=listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && v.editors.screen.value==\"session\",\n                    state.account?.uid==uid && state.ownerGeneration==scope.generation,state.restDefaultDuration==mode.defaultBefore,\n                    state.draft?.let{it[\"captureId\"]==str(capture) && it[\"userId\"]==str(uid) && it[\"routineId\"]==str(routine) && it[\"submitted\"]==JsonPrimitive(false)}==true,\n                    state.rest?.let{focusedTimeline(it,expected)}==true)\n                    ModalScopeVm(base,if(integrated)state.draft else null,if(integrated)state.rest else null,\n                        !integrated || state.pending.isEmpty())}\n                scopeClauses=obj(\"rawOwnerGeneration\" to JsonPrimitive(rawOwner),\"rawDefault\" to JsonPrimitive(rawDefault),\n                    \"rawDraftScope\" to JsonPrimitive(rawDraft),\"rawTimeline\" to JsonPrimitive(rawTimeline),\n                    \"vmResumedSession\" to JsonPrimitive(vm[0]),\"vmOwnerGeneration\" to JsonPrimitive(vm[1]),\n                    \"vmDefault\" to JsonPrimitive(vm[2]),\"vmDraftScope\" to JsonPrimitive(vm[3]),\"vmTimeline\" to JsonPrimitive(vm[4]))\n                if(integrated){\n                    val rows=((rawCurrent[\"exercises\"] as? JsonArray)?.singleOrNull() as? JsonObject)?.get(\"sets\") as? JsonArray\n                    val third=rows?.getOrNull(2) as? JsonObject\n                    val exactThird=rows?.size==3 && third?.get(\"weight\")==str(\"14\") && third?.get(\"reps\")==str(\"10\")\n                    val databaseDraft=app.database.draft(uid)\n                    val queueEmpty=app.database.pending(uid).isEmpty()\n                    val noNavigation=accessibilityActionCount==integratedNavigationBefore && physicalRevealCount==integratedRevealBefore\n                    val ownAlerts=app.getSystemService(NotificationManager::class.java).activeNotifications.filter{\n                        it.id==42 && it.packageName==app.packageName}\n                    val ownUntagged=ownAlerts.singleOrNull()?.let{it.tag==null}==true\n                    val alert=ownAlerts.singleOrNull()?.takeIf{\n                        LocalKeyboardAdmission.modalExpiryAlert(ownAlerts.size,it.notification.channelId,it.tag)}\n                    val sameBoot=app.timer.boot()==expected.boot\n                    val timerAfter=app.timer.state()\n                    val timerAfterObservedElapsed=SystemClock.elapsedRealtime()\n                    val rawTimelineAfter=timerAfter?.let{focusedTimeline(it,expected)}==true\n                    val rawTimelineBoth=LocalKeyboardAdmission.modalExpiryTimeline(rawTimeline,rawTimelineAfter)\n                    val clockOrder=timerAfterObservedElapsed>=rawDraftObservedElapsed\n                    scopeClauses=checkNotNull(scopeClauses).with(\"rawTimeline\" to JsonPrimitive(rawTimelineBoth))\n                    val rawVmSame=rawCurrent==vmDraft && rawCurrent==databaseDraft\n                    val basePass=rawOwner && rawDefault && rawDraft && rawTimelineBoth && clockOrder && vm.all{it}\n                    val oldScope=basePass && exactThird && queueEmpty && noNavigation\n                    val sameOwnerAfter=app.auth.scope()==scope\n                    val strictScope=oldScope && sameOwnerAfter && vmQueueEmpty\n                    val before=checkNotNull(integratedBaseline)\n                    val draftFrozen=rawCurrent==before && databaseDraft==before && vmDraft==before\n                    val exactMode=expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.running &&\n                        expected.scheduled && !expected.notified &&\n                        (integratedDefault && !integratedOverride && expected.set==1 && expected.duration==12L ||\n                         integratedOverride && !integratedDefault && expected.set==2 && expected.duration==10L)\n                    val exactNewBracket=timerBefore==notifiedExpected && timerAfter==notifiedExpected\n                    val exactNewVm=vmTimer==notifiedExpected\n                    val observedLate=rawDraftObservedElapsed-dueElapsed\n                    val bracketLate=timerAfterObservedElapsed-dueElapsed\n                    val alertLate=alert?.let{it.postTime-dueEpoch}\n                    val exactAlert=alert!=null && alertLate!=null && alertLate in 0L..5000L\n                    // Preserve the actual failing original clauses before\n                    // attempting any exceptional positive admission.\n                    integratedScopeClauses=obj(\"sameFrozenRawDraft\" to JsonPrimitive(rawCurrent==before && databaseDraft==before),\n                        \"sameFrozenVmDraft\" to JsonPrimitive(vmDraft==before),\"sameRawVmDraft\" to JsonPrimitive(vmDraft==rawCurrent),\n                        \"exactThirdLoad14Reps10\" to JsonPrimitive(exactThird),\"queueEmpty\" to JsonPrimitive(queueEmpty),\n                        \"navigationUnchanged\" to JsonPrimitive(noNavigation),\"rawOwnerDefaultTimelineAndVmScope\" to JsonPrimitive(basePass))\n                    val locked=lockedExpiryTimer\n                    if(locked!=null || !draftFrozen){\n                        val oldZero=activeRest(before)==str(\"00:00\")\n                        val changedRest=activeRest(rawCurrent)\n                        val actualRestChanged=changedRest!=null && changedRest!=activeRest(before)\n                        val literal=(changedRest as? JsonPrimitive)?.takeIf{it.isString}?.content\n                        val onlyActiveRest=literal!=null && actualRestChanged &&\n                            runCatching{rawCurrent==es.codeoverdose.gym.domain.Capture.editSet(before,expected.exercise,expected.set,\"rest\",literal)}.getOrDefault(false)\n                        val fieldCount=changedFields(before,rawCurrent)\n                        val candidateSeconds=if(locked==null)LocalKeyboardAdmission.modalExpiryCandidates(\n                            expected.duration,expected.accumulated,observedLate,bracketLate,alertLate?:-1L)else LongArray(0)\n                        // Independently use the actual production elapsed\n                        // formula/floor. The finite candidate interval is\n                        // at most seven integers, never parsed arbitrary text.\n                        val sourceBounds=candidateSeconds.isNotEmpty() &&\n                            candidateSeconds.first()==expected.elapsed(dueElapsed-100L,dueEpoch-100L,expected.boot)/1000L &&\n                            candidateSeconds.last()==expected.elapsed(rawDraftObservedElapsed,dueEpoch+observedLate,expected.boot)/1000L\n                        val matches=if(sourceBounds && oldZero && onlyActiveRest && fieldCount==1 && rawVmSame)\n                            candidateSeconds.filter{seconds->\n                                val value=es.codeoverdose.gym.domain.elapsedText(seconds)\n                                value!=\"00:00\" && runCatching{rawCurrent==es.codeoverdose.gym.domain.Capture.editSet(\n                                    before,expected.exercise,expected.set,\"rest\",value)}.getOrDefault(false)\n                            }else emptyList()\n                        val lockIntact=locked!=null && timerBefore==locked && timerAfter==locked && vmTimer==locked &&\n                            sameBoot && strictScope && draftFrozen && rawVmSame && alert!=null && alert.postTime==lockedAlertPostTime\n                        expiryDiagnostic=obj(\"diagnosticOnly\" to JsonPrimitive(true),\"mode\" to str(mode.name),\n                            \"priorCompleteScheduledNoAlert\" to JsonPrimitive(priorCompleteScheduled),\n                            \"exactMode\" to JsonPrimitive(exactMode),\"sameExactNewRawTimerBracket\" to JsonPrimitive(exactNewBracket),\n                            \"sameExactNewVmTimer\" to JsonPrimitive(exactNewVm),\"sameBoot\" to JsonPrimitive(sameBoot),\n                            \"sameRawTimelineAfter\" to JsonPrimitive(rawTimelineAfter),\"rawBeforeBracketClockOrder\" to JsonPrimitive(clockOrder),\n                            \"scopeAndOwnerUnchanged\" to JsonPrimitive(strictScope),\"rawVmQueueEmpty\" to JsonPrimitive(queueEmpty && vmQueueEmpty),\n                            \"rawDatabaseVmMatch\" to JsonPrimitive(rawVmSame),\"oldActiveRestZero\" to JsonPrimitive(oldZero),\n                            \"activeRestChanged\" to JsonPrimitive(actualRestChanged),\"onlyActiveRestChanged\" to JsonPrimitive(onlyActiveRest),\n                            \"differentFieldCountCappedAt8\" to JsonPrimitive(fieldCount),\"ownAlertCountCappedAt2\" to JsonPrimitive(minOf(2,ownAlerts.size)),\n                            \"exactOwnRestDoneAlert\" to JsonPrimitive(exactAlert),\"ownAlertUntagged\" to JsonPrimitive(ownUntagged),\n                            \"observerLateMs\" to JsonPrimitive(observedLate.coerceIn(-1L,5001L)),\n                            \"bracketLateMs\" to JsonPrimitive(bracketLate.coerceIn(-1L,5001L)),\n                            \"alertLateMs\" to (alertLate?.let{JsonPrimitive(it.coerceIn(-1L,5001L))}?:JsonNull),\n                            \"sourceCandidateBounds\" to JsonPrimitive(sourceBounds),\"candidateCount\" to JsonPrimitive(candidateSeconds.size),\n                            \"matchingCandidateCount\" to JsonPrimitive(matches.size),\"priorRebase\" to JsonPrimitive(locked!=null),\n                            \"lockedScopeIntact\" to JsonPrimitive(lockIntact))\n                        if(locked!=null){\n                            check(lockIntact){\"Integrated expiry draft lock changed\"}\n                            subsequentLockedScopes=minOf(255,subsequentLockedScopes+1)\n                        }else{\n                            check(LocalKeyboardAdmission.modalExpiryAdmission(priorCompleteScheduled,exactMode,exactNewBracket,exactNewVm,\n                                sameBoot,strictScope,rawVmSame,oldZero,actualRestChanged && onlyActiveRest && fieldCount==1,\n                                exactAlert,sourceBounds,candidateSeconds.size,matches.size)){\"Integrated draft changed without exact autonomous expiry proof\"}\n                            // Every current draft publication equals exactly\n                            // one production editSet result. Lock both the\n                            // new timer and actual alert; no second rebase.\n                            integratedBaseline=rawCurrent\n                            lockedExpiryTimer=checkNotNull(timerAfter);lockedAlertPostTime=checkNotNull(alert).postTime\n                            expiryTransition=obj(\"mode\" to str(mode.name),\"setIndex\" to JsonPrimitive(expected.set),\n                                \"durationSeconds\" to JsonPrimitive(expected.duration),\"priorCompleteScheduledNoAlert\" to JsonPrimitive(true),\n                                \"sameExactNewRawTimerBracket\" to JsonPrimitive(true),\"sameExactNewVmTimer\" to JsonPrimitive(true),\n                                \"sameRawTimelineAfter\" to JsonPrimitive(rawTimelineAfter),\"rawBeforeBracketClockOrder\" to JsonPrimitive(clockOrder),\n                                \"sameBoot\" to JsonPrimitive(true),\"scopeAndOwnerUnchanged\" to JsonPrimitive(true),\"rawVmQueueEmpty\" to JsonPrimitive(true),\n                                \"rawDatabaseVmMatch\" to JsonPrimitive(true),\"oldActiveRestZero\" to JsonPrimitive(true),\n                                \"onlyActiveRestChanged\" to JsonPrimitive(true),\"differentFieldCount\" to JsonPrimitive(fieldCount),\n                                \"exactOwnRestDoneAlert\" to JsonPrimitive(true),\"ownAlertUntagged\" to JsonPrimitive(ownUntagged),\n                                \"observerLateMs\" to JsonPrimitive(observedLate),\"bracketLateMs\" to JsonPrimitive(bracketLate),\n                                \"alertLateMs\" to JsonPrimitive(checkNotNull(alertLate)),\"sourceCandidateBounds\" to JsonPrimitive(true),\n                                \"lowerMeasuredSeconds\" to JsonPrimitive(candidateSeconds.first()),\"upperMeasuredSeconds\" to JsonPrimitive(candidateSeconds.last()),\n                                \"candidateCount\" to JsonPrimitive(candidateSeconds.size),\"matchingCandidateCount\" to JsonPrimitive(matches.size),\n                                \"measuredSeconds\" to JsonPrimitive(matches.single()),\"oneRebase\" to JsonPrimitive(true))\n                            priorCompleteScheduled=false\n                        }\n                    }\n                    val frozen=checkNotNull(integratedBaseline)\n                    val rawFrozen=rawCurrent==frozen && databaseDraft==frozen\n                    val vmFrozen=vmDraft==frozen\n                    integratedScopeClauses=obj(\"sameFrozenRawDraft\" to JsonPrimitive(rawFrozen),\n                        \"sameFrozenVmDraft\" to JsonPrimitive(vmFrozen),\"sameRawVmDraft\" to JsonPrimitive(vmDraft==rawCurrent),\n                        \"exactThirdLoad14Reps10\" to JsonPrimitive(exactThird),\"queueEmpty\" to JsonPrimitive(queueEmpty),\n                        \"navigationUnchanged\" to JsonPrimitive(noNavigation),\"rawOwnerDefaultTimelineAndVmScope\" to JsonPrimitive(basePass))\n                    check(rawFrozen && vmFrozen && vmDraft==rawCurrent && oldScope)\n                    // The last complete frozen sample alone can arm a\n                    // transition. No inferred notification or partial VM.\n                    if(lockedExpiryTimer==null)priorCompleteScheduled=exactMode && strictScope && sameBoot &&\n                        timerBefore==expected && timerAfter==expected && vmTimer==expected && ownAlerts.isEmpty()\n                }\n                check(rawOwner && rawDefault && rawDraft && rawTimeline && vm.all{it})\n            }\n",
    1
  ],
  [
    "record(stagePrefix+\"-pre-tap-failed\",(receiptPrefix+\"PreTapFailure\") to\n                        if(integratedDefault || integratedOverride)failure.with(\"integratedScope\" to (integratedScopeClauses?:JsonNull))else failure)",
    "recordModalScope(stagePrefix+\"-pre-tap-failed\",(receiptPrefix+\"PreTapFailure\") to\n                        (if(integratedDefault || integratedOverride)failure.with(\"integratedScope\" to (integratedScopeClauses?:JsonNull))else failure),failure=true)",
    1
  ],
  [
    "record(stagePrefix+\"-input-verified\",(receiptPrefix+\"Input\") to obj(\"mode\" to str(mode.name),",
    "recordModalScope(stagePrefix+\"-input-verified\",(receiptPrefix+\"Input\") to obj(\"mode\" to str(mode.name),",
    1
  ],
  [
    "record(stagePrefix+\"-input-failed\",(receiptPrefix+\"InputFailure\") to if(integratedDefault || integratedOverride)failure.with(\n                        \"integratedScope\" to (integratedScopeClauses?:JsonNull),\n                        \"genuineDualImeBeforeSetText\" to JsonPrimitive(integratedDualImeBeforeSetText),\n                        \"genuineDualImeAtReadback\" to JsonPrimitive(integratedDualImeReadback))else failure)",
    "recordModalScope(stagePrefix+\"-input-failed\",(receiptPrefix+\"InputFailure\") to (if(integratedDefault || integratedOverride)failure.with(\n                        \"integratedScope\" to (integratedScopeClauses?:JsonNull),\n                        \"genuineDualImeBeforeSetText\" to JsonPrimitive(integratedDualImeBeforeSetText),\n                        \"genuineDualImeAtReadback\" to JsonPrimitive(integratedDualImeReadback))else failure),failure=true)",
    1
  ]
]

def project_expiry(source):
    for old,new,count in reversed(EXPIRY_PROJECTION):
        check(source.count(new)==count)
        source=source.replace(new,old)
    check(sha256(source.encode()).hexdigest()=="ae0c13709b5e0ec2fc6df9ff0592a6a30c574087e71964b61ec80e3253982394")
    return source

expiry_actual_t=actual_t
actual_t=project_expiry(expiry_actual_t)

# The exact new OVERRIDE substitutions are reversible, closed string
# projections only. Reconstruct the entire previously reviewed d5de
# shared helper/hide/restDialog blocks before checking the earlier bb1
# goldens; no arbitrary whitespace/logic stripping or new body re-pin.
PROJECTION = {
    "t": {
        "old_sha": "6c593afda08c25a3b1f5ddf39810d31fca9b2aff9a5880976126d84094ccb562",
        "pairs": [
            [
                "        fun typeLocalFocusedDefault(windowId:Int,expected:RestState,integratedDefault:Boolean=false):DefaultModalImeRoot?{\n            check(accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && expected.set==1 && expected.duration==12L &&\n                (focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe))\n            val stagePrefix=if(integratedDefault)\"integrated-default\"else \"focused-default\"\n            val receiptPrefix=if(integratedDefault)\"integratedDefault\"else \"focusedDefault\"",
                "        fun typeLocalFocusedDefault(windowId:Int,expected:RestState,integratedDefault:Boolean=false,integratedOverride:Boolean=false):DefaultModalImeRoot?{\n            if(integratedOverride)check(!integratedDefault && !focusedDefault && !normalProbe && accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA &&\n                expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running)\n            else check(accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && expected.set==1 && expected.duration==12L &&\n                (focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe))\n            val stagePrefix=if(integratedOverride)\"integrated-override\"else if(integratedDefault)\"integrated-default\"else \"focused-default\"\n            val receiptPrefix=if(integratedOverride)\"integratedOverride\"else if(integratedDefault)\"integratedDefault\"else \"focusedDefault\"",
                1
            ],
            [
                "val frozenIntegratedDraft=if(integratedDefault)draft()else null",
                "val frozenIntegratedDraft=if(integratedDefault || integratedOverride)draft()else null",
                1
            ],
            [
                "val mode=LocalModalAdmission.Mode.DEFAULT_SAVE\n            val selector=button(mode.confirm)",
                "val mode=if(integratedOverride)LocalModalAdmission.Mode.OVERRIDE else LocalModalAdmission.Mode.DEFAULT_SAVE\n            val beforeValue=if(integratedOverride)\"10\"else \"12\";val requestedValue=if(integratedOverride)\"45\"else \"10\"\n            val selector=button(mode.confirm)",
                1
            ],
            [
                "val rawDefault=app.database.setting(uid,\"rest.default.duration\")==\"12\"",
                "val rawDefault=app.database.setting(uid,\"rest.default.duration\")==mode.defaultBefore.toString()",
                1
            ],
            [
                "v.state.ownerGeneration==scope.generation,v.state.restDefaultDuration==12L",
                "v.state.ownerGeneration==scope.generation,v.state.restDefaultDuration==mode.defaultBefore",
                1
            ],
            [
                "if(integratedDefault)base+listOf",
                "if(integratedDefault || integratedOverride)base+listOf",
                1
            ],
            [
                "if(integratedDefault){\n                    val rows=",
                "if(integratedDefault || integratedOverride){\n                    val rows=",
                1
            ],
            [
                "val valid=LocalKeyboardAdmission.defaultContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)",
                "val valid=if(integratedOverride)LocalKeyboardAdmission.overrideContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)\n                else LocalKeyboardAdmission.defaultContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)",
                1
            ],
            [
                "if(integratedDefault)failure.with(\"integratedScope\"",
                "if(integratedDefault || integratedOverride)failure.with(\"integratedScope\"",
                1
            ],
            [
                "check(integratedDefault && actual.ready",
                "check((integratedDefault || integratedOverride) && actual.ready",
                1
            ],
            [
                "fun observeShown(value:String,kind:String):Pair<LocalFocusedInputKey,Node>?",
                "fun observeShown(value:String,kind:String,readback:Boolean=false):Pair<LocalFocusedInputKey,Node>?",
                1
            ],
            [
                "val exactValue=LocalKeyboardAdmission.shownDialogValue(field?.text,value)",
                "val exactValue=if(integratedOverride)LocalKeyboardAdmission.overrideShownDialogValue(field?.text,value,readback)\n                else LocalKeyboardAdmission.shownDialogValue(field?.text,value)",
                1
            ],
            [
                "val sameHandleAfter=value!=\"10\" || localHandleReadback(acceptedKey?.selectionHandle,higher?.handle)",
                "val sameHandleAfter=if(integratedOverride)LocalKeyboardAdmission.overrideHandlePhase(readback,localHandleReadback(acceptedKey?.selectionHandle,higher?.handle))\n                else value!=\"10\" || localHandleReadback(acceptedKey?.selectionHandle,higher?.handle)",
                1
            ],
            [
                "if(integratedDefault){integratedShownRoot=root;integratedShownIme=ime}",
                "if(integratedDefault || integratedOverride){integratedShownRoot=root;integratedShownIme=ime}",
                1
            ],
            [
                "val observed=observeShown(\"12\",\"FOCUS\")",
                "val observed=observeShown(beforeValue,\"FOCUS\")",
                1
            ],
            [
                "observeShown(\"12\",\"FINAL_CONTEXT\")",
                "observeShown(beforeValue,\"FINAL_CONTEXT\")",
                1
            ],
            [
                "val value=node.text?.toString()==\"12\"",
                "val value=node.text?.toString()==beforeValue",
                1
            ],
            [
                "if(integratedDefault){shownInputRoot(armed.first.imeWindow);integratedDualImeBeforeSetText=true}",
                "if(integratedDefault || integratedOverride){shownInputRoot(armed.first.imeWindow);integratedDualImeBeforeSetText=true}",
                1
            ],
            [
                "putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,\"10\")",
                "putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,requestedValue)",
                1
            ],
            [
                "observeShown(\"10\",\"READBACK\")",
                "observeShown(requestedValue,\"READBACK\",readback=true)",
                1
            ],
            [
                "observeShown(\"10\",\"FRESH_READBACK\")",
                "observeShown(requestedValue,\"FRESH_READBACK\",readback=true)",
                1
            ],
            [
                "if(exact && integratedDefault){",
                "if(exact && (integratedDefault || integratedOverride)){",
                1
            ],
            [
                "\"sameOwnedTimeline\" to JsonPrimitive(true),\"exactTenReadback\" to JsonPrimitive(true)",
                "\"sameOwnedTimeline\" to JsonPrimitive(true),(if(integratedOverride)\"exactFortyFiveReadback\"else \"exactTenReadback\") to JsonPrimitive(true)",
                1
            ],
            [
                "if(integratedDefault){\n                    check(acted",
                "if(integratedDefault || integratedOverride){\n                    check(acted",
                1
            ],
            [
                "to if(integratedDefault)failure.with(\n                        \"integratedScope\"",
                "to if(integratedDefault || integratedOverride)failure.with(\n                        \"integratedScope\"",
                1
            ]
        ]
    },
    "h": {
        "old_sha": "e43a0fc29018d5e04bc66330bd6d04157c3a24a804a7719c86f00a3b5e435983",
        "pairs": [
            [
                "            check(shownInputRoot==null || mode==LocalModalAdmission.Mode.DEFAULT_SAVE && !focusedDefault && !normalProbe &&\n                shownInputRoot.ready && shownInputRoot.ime==true)",
                "            check(shownInputRoot==null || !focusedDefault && !normalProbe &&\n                (mode==LocalModalAdmission.Mode.DEFAULT_SAVE || mode==LocalModalAdmission.Mode.OVERRIDE &&\n                    expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running) &&\n                shownInputRoot.ready && shownInputRoot.ime==true)",
                1
            ],
            [
                "                    record(\"default-modal-ime-verified\",imeReceipt,\"integratedDefaultImeHandoff\" to obj(",
                "                    record(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)\"default-modal-ime-verified\"else \"override-modal-ime-verified\",\n                        imeReceipt,(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)\"integratedDefaultImeHandoff\"else \"integratedOverrideImeHandoff\") to obj(",
                1
            ]
        ]
    },
    "r": {
        "old_sha": "42911f25491a25bc9323eed3425435fca92cd055e22d7abd4aecd0a2fa1e2313",
        "pairs": [
            [
                "            val integratedDefault=localDefault && !focusedDefault && !normalProbe\n            val modalInput",
                "            val integratedDefault=localDefault && !focusedDefault && !normalProbe\n            val integratedOverride=localOverride && !normalProbe\n            val modalInput",
                1
            ],
            [
                "                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedDefault=true))\n            }else{fieldValue",
                "                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedDefault=true))\n            }else if(integratedOverride){\n                // Same exact provider-bound one-input gate, only for the\n                // audited current third rest 10 -> 45 override.\n                check(seconds==45L)\n                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedOverride=true))\n            }else{fieldValue",
                1
            ],
            [
                "val keyboardRoot=hideDefaultModalIme(modalWindow,before,mode)",
                "val keyboardRoot=hideDefaultModalIme(modalWindow,before,mode,shownInputRoot=shownInputRoot)",
                1
            ]
        ]
    }
}


def project_default(source, name):
    contract=PROJECTION[name]
    for old,new,count in reversed(contract['pairs']):
        check(source.count(new)==count)
        source=source.replace(new,old)
    check(sha256(source.encode()).hexdigest()==contract['old_sha'])
    return source


t=project_default(actual_t,'t')
h=project_default(actual_h,'h')
r=project_default(actual_r,'r')

# Golden blocks from exact bb1bbda. The helper body remains the same actual
# pre-tap snapshots, provider/marker/dual IME/geometry and SET_TEXT predicates,
# readback conjunction, original Back and confirm/post-confirm clocks/actions,
# and original focused keyboard and modal validators.
for text,a,b,expected in (
    (t,'            fun content(','            }catch(e:Throwable){','b50f012d4c3dd2fbb689324ff6b2513844d69da6ac71aeefdc8421e39d967ad2'),
    (t,'            data class Marker(','                if(!ready)return null','a24fc4ab097c75601e981dc54036e53b5e9d305d4abab4288ac1ef3886a394a5'),
    (t,'                    stable.arm(SystemClock.elapsedRealtime(),final.first);acted=true','                }finally{chain.asReversed()','a967fcb692553e481c0453ca2704f27f26f3d45eab4545797692723fcadc6855'),
    (t,'fresh!=null && fresh.first.imeWindow==acceptedKey?.imeWindow','\n                        if(exact && integratedDefault)','6b595c6b6f4468004147c765527ac51e26e46efe037d3ef2b3d3b2b854d54b32'),
    (h,'            fun hardScope(){','                val imeReceipt=','8611e5ed6ee5d3e574a29c59b8efafb69929ce66b25a3566692d967b9d539573'),
    (s,'        fun waitDefaultPostConfirm(','        fun focusedConfirm(','d1e1568b640c5317bc36977d43e240ee1550bdd672fc559b2a428f657cd6a035'),
    (c,'                if(!dialog.ready || dialog.ime!=false ||','            }catch(e:Throwable){','409d35fb045d2fb71fb7cc217e7f71d6dc2a7c258538d862e49f4c9842c7b6bd'),
    (v,'def verify_keyboard_input','def verify_invalid_final_pre_action','f4185e44cb41686c1f897e83fdfd06f0856e974035b8ec1181410c6a4b98dc97'),
    (v,'def verify_local_modal','def verify_integrated_default_input','87a3a9e3b45b3fa8027d00a772c28501e548c1dd09e98667de427cafc2eefb97'),
    (v,'def verify_integrated_default_input','def verify_integrated_override_input','309b6598f6d8d3c41f5cf0f7ed79b75ca72262fff4e25033a7c4d6b13ae04b08'),
):
    check(sha256(text[text.index(a):text.index(b,text.index(a))].encode()).hexdigest()==expected)

for ok in (
    'integratedDefault:Boolean=false):DefaultModalImeRoot?' in t,
    'accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && expected.set==1 && expected.duration==12L' in t,
    'focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe' in t,
    'val frozenIntegratedDraft=if(integratedDefault)draft()else null' in t,
    'third?.get("weight")==str("14") && third?.get("reps")==str("10")' in t,
    'rawCurrent==frozenIntegratedDraft && app.database.draft(uid)==frozenIntegratedDraft' in t,
    'v.state.draft==frozenIntegratedDraft,v.state.draft==rawCurrent' in t,
    'app.database.pending(uid).isEmpty()' in t,
    'accessibilityActionCount==integratedNavigationBefore && physicalRevealCount==integratedRevealBefore' in t,
    'check(rawFrozen && exactThird && queueEmpty && noNavigation)' in t,
    'actual.ready && actual.ime==true && ime.shown==true && ime.count==1 && ime.windowId==imeWindow' in t,
    'LocalModalAdmission.sameNative(bound.view,bound.token,actual.view,actual.token)' in t,
    'if(integratedDefault){integratedShownRoot=root;integratedShownIme=ime}' in t,
    'if(integratedDefault){shownInputRoot(armed.first.imeWindow);integratedDualImeBeforeSetText=true}' in t,
    'if(exact && integratedDefault)' in t,
    'hardScope();shownInputRoot(checkNotNull(fresh).first.imeWindow);integratedDualImeReadback=true' in t,
    'val inputRoot=shownInputRoot(checkNotNull(acceptedKey).imeWindow)' in t,
    'return inputRoot' in t,
    'receiptPrefix+"Input"' in t,
    'tapped' not in t, # no alternative shortcut through pre-tap
    t.count('device.click(')==1 and t.count('node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1,
    t.count('waitReal{')==1 and 'tapDeadline=tapStarted+5000L' in t and 'Stability(started)' in t,
    'shownInputRoot==null || mode==LocalModalAdmission.Mode.DEFAULT_SAVE && !focusedDefault && !normalProbe' in h,
    'shownInputRoot.ready && shownInputRoot.ime==true' in h,
    'var boundRoot:DefaultModalImeRoot?=shownInputRoot' in h,
    h.count('device.pressKeyCode(KeyEvent.KEYCODE_BACK)')==1,
    'LocalModalAdmission.sameNative(shownInputRoot.view,shownInputRoot.token,armed.view,armed.token)' in h,
    'LocalModalAdmission.sameNative(shownInputRoot.view,shownInputRoot.token,after.view,after.token)' in h,
    'sameAfter && postImeWindow==false && postImeInsets==false' in h,
    'integratedDefaultImeHandoff' in h,
    'val localDefault=accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA && confirm=="Guardar predeterminado"' in r,
    'val integratedDefault=localDefault && !focusedDefault && !normalProbe' in r,
    'checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedDefault=true))' in r,
    '}else{fieldValue(modalInput,seconds.toString(),modal=true);null}' in r,
    'hideDefaultModalIme(modalWindow,before,shownInputRoot=shownInputRoot)' in r,
    'focusedConfirm(before,modalWindow,keyboardRoot,integratedDefault=true)' in r,
    'waitDefaultPostConfirm(modalWindow,before,requireDefaults=true,integratedDefault=true)' in r,
    'typeLocalFocusedDefault(defaultModalWindow,second)' in s,
    'val defaultKeyboardRoot=hideDefaultModalIme(defaultModalWindow,second)' in s,
    'if(integratedDefault)noteNative(dialog)' in c,
    'if(shape!=nativeLastShape && nativeStates.size<7)' in c,
    'if(lastOrNull()!=it)add(it)' in c,
    'if(integratedDefault)failure.with(' in c,
    c.count('device.click(')==1,
    'verify_keyboard_input(m[\'input\'])' in v,
    'verify_integrated_default_input(report)' in v,
    "hand['oneBackAttempted']==ime['keyAttempted']" in v,
):
    check(ok)

native=c[c.index('            fun noteNative('):c.index('            fun note(')]
check(not any(x in native for x in ('defaultModalImeRoot(', 'localImeWindow(', 'tree(', 'device.', 'record(', 'sleep(', 'waitReal(')))
# The actual new branch must be mode/phase sealed, not a generic pair or
# broadened DEFAULT_SAVE helper. Both paths use the same one actual input.
java=(ROOT/'android/app/src/androidTest/java/es/codeoverdose/gym/LocalKeyboardAdmission.java').read_text()
production=(ROOT/'android/app/src/main/java/es/codeoverdose/gym/ui/WorkoutScreens.kt').read_text()
old_value_predicates=java[java.index('    static boolean defaultContent('):java.index('    // Distinct exact OVERRIDE')]
check(sha256(old_value_predicates.encode()).hexdigest()=='6f4488b0aa4afbcc77ce78560c1049666eeb457043860950e62907f20d4d4f99')
for ok in (
    'integratedOverride:Boolean=false' in actual_t,
    'if(integratedOverride)check(!integratedDefault && !focusedDefault && !normalProbe && accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA' in actual_t,
    'expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running' in actual_t,
    'val mode=if(integratedOverride)LocalModalAdmission.Mode.OVERRIDE else LocalModalAdmission.Mode.DEFAULT_SAVE' in actual_t,
    'val beforeValue=if(integratedOverride)"10"else "12";val requestedValue=if(integratedOverride)"45"else "10"' in actual_t,
    'val rawDefault=app.database.setting(uid,"rest.default.duration")==mode.defaultBefore.toString()' in actual_t,
    'v.state.restDefaultDuration==mode.defaultBefore' in actual_t,
    'if(integratedDefault || integratedOverride)draft()else null' in actual_t,
    'LocalKeyboardAdmission.overrideContent(' in actual_t,
    'LocalKeyboardAdmission.overrideShownDialogValue(field?.text,value,readback)' in actual_t,
    'else LocalKeyboardAdmission.shownDialogValue(field?.text,value)' in actual_t,
    'LocalKeyboardAdmission.overrideHandlePhase(readback,localHandleReadback(acceptedKey?.selectionHandle,higher?.handle))' in actual_t,
    'else value!="10" || localHandleReadback(acceptedKey?.selectionHandle,higher?.handle)' in actual_t,
    'val observed=observeShown(beforeValue,"FOCUS")' in actual_t,
    'observeShown(beforeValue,"FINAL_CONTEXT")' in actual_t,
    'val value=node.text?.toString()==beforeValue' in actual_t,
    'putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,requestedValue)' in actual_t,
    'observeShown(requestedValue,"READBACK",readback=true)' in actual_t,
    'observeShown(requestedValue,"FRESH_READBACK",readback=true)' in actual_t,
    '(if(integratedOverride)"exactFortyFiveReadback"else "exactTenReadback")' in actual_t,
    'if(exact && (integratedDefault || integratedOverride))' in actual_t,
    'if(integratedOverride)"integratedOverride"else if(integratedDefault)"integratedDefault"else "focusedDefault"' in actual_t,
    actual_t.count('device.click(')==1 and actual_t.count('node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1,
    actual_t.count('waitReal{')==1,
    'mode==LocalModalAdmission.Mode.OVERRIDE &&\n                    expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running' in actual_h,
    'if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"integratedDefaultImeHandoff"else "integratedOverrideImeHandoff"' in actual_h,
    actual_h.count('device.pressKeyCode(KeyEvent.KEYCODE_BACK)')==1,
    'val integratedOverride=localOverride && !normalProbe' in actual_r,
    'checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedOverride=true))' in actual_r,
    'hideDefaultModalIme(modalWindow,before,mode,shownInputRoot=shownInputRoot)' in actual_r,
    'focusedConfirm(before,modalWindow,keyboardRoot,mode)' in actual_r,
    'val longThird=current(2,45,three.generation);check(app.database.setting(uid,"rest.default.duration")=="10")' in s,
    'onAdjust={prompt=RestPrompt(RestAction(activeTarget,active.fence(),RestOperation.RESTART),active.duration,false)}' in production,
    'String required=readback?"45":"10";' in java,
    'return required.equals(expected) && required.equals(actual);' in java,
    'return !readback || sameOrAbsent;' in java,
    'verify_integrated_override_modal(a)' in v,
    "core.get('exactFortyFiveReadback') is True" in v,
    "projected['exactTenReadback']=projected.pop('exactFortyFiveReadback')" in v,
    "verify_keyboard_input(projected)" in v,
):
    check(ok)
# Current exact edit proof is intentionally narrow. Tie the finite
# interval and exact transition to the actual production code, not to the
# prior failed artifact's unknown mutation.
timer=(ROOT/'android/app/src/main/java/es/codeoverdose/gym/timer/RestTimer.kt').read_text()
domain=(ROOT/'android/app/src/main/java/es/codeoverdose/gym/domain/WorkoutData.kt').read_text()
scope=expiry_actual_t[expiry_actual_t.index('            fun hardScope(){'):expiry_actual_t.index('            fun content(')]
for ok in (
    '@Synchronized fun state(): RestState?' in timer,
    '@Synchronized fun due(generation:' in timer and '@Synchronized fun restore(reason:' in timer,
    'reading(current,now).remainingMs>100)return' in timer,
    'persist(current.copy(notified=true,scheduled=false))' in timer,
    'notifications.notify(42,NotificationCompat.Builder(context,"rest-done")' in timer,
    'runCatching{saveMeasurement(current,now)}' in timer,
    'Capture.editSet(draft,state.exercise,state.set,"rest",elapsedText(reading(state,now).measuredSeconds))' in timer,
    'val measuredSeconds get()=elapsedMs/1000' in timer,
    'if (boot == currentBoot) (nowElapsed-startElapsed).coerceAtLeast(0)' in timer,
    'sets[index] = sets[index].jsonObject.with(field to str(value)); ex.with("sets" to JsonArray(sets))' in domain,
    'val integrated=integratedDefault || integratedOverride' in expiry_actual_t,
    'val notifiedExpected=expected.copy(notified=true,scheduled=false)' in expiry_actual_t,
    scope.count('app.timer.state()')==3, # two integrated brackets, original focused read
    scope.index('val timerBefore=if(integrated)app.timer.state()')<scope.index('val rawCurrent=draft()')<scope.index('val rawDraftObservedElapsed=if(integrated)SystemClock.elapsedRealtime()')<
      scope.index('val (vm,vmDraft,vmTimer,vmQueueEmpty)=onMain')<scope.index('val databaseDraft=app.database.draft(uid)')<
      scope.index('val ownAlerts=app.getSystemService')<scope.index('val timerAfter=app.timer.state()')<
      scope.index('val timerAfterObservedElapsed=SystemClock.elapsedRealtime()'),
    'val state=v.state' in scope and '!integrated || state.pending.isEmpty()' in scope,
    'it.id==42 && it.packageName==app.packageName' in scope,
    'LocalKeyboardAdmission.modalExpiryAlert(ownAlerts.size,it.notification.channelId,it.tag)' in scope,
    'return ownCount==1 && "rest-done".equals(channel) && tag==null;' in java,
    'val sameBoot=app.timer.boot()==expected.boot' in scope,
    'val exactNewBracket=timerBefore==notifiedExpected && timerAfter==notifiedExpected' in scope,
    'val exactNewVm=vmTimer==notifiedExpected' in scope,
    'val rawVmSame=rawCurrent==vmDraft && rawCurrent==databaseDraft' in scope,
    'val strictScope=oldScope && sameOwnerAfter && vmQueueEmpty' in scope,
    'expected.scheduled && !expected.notified' in scope,
    'alertLate in 0L..5000L' in scope,
    'val oldZero=activeRest(before)==str("00:00")' in scope,
    'val fieldCount=changedFields(before,rawCurrent)' in scope,
    'val onlyActiveRest=literal!=null && actualRestChanged' in scope,
    'rawCurrent==es.codeoverdose.gym.domain.Capture.editSet(before,expected.exercise,expected.set,"rest",literal)' in scope,
    'candidateSeconds.first()==expected.elapsed(dueElapsed-100L,dueEpoch-100L,expected.boot)/1000L' in scope,
    'candidateSeconds.last()==expected.elapsed(rawDraftObservedElapsed,dueEpoch+observedLate,expected.boot)/1000L' in scope,
    'val observedLate=rawDraftObservedElapsed-dueElapsed' in scope,
    'val rawCurrent=draft()\n                // The first raw draft is the earliest changed publication\n                // being proved. Later scope work must never enlarge its\n                // possible measured-seconds interval.\n                val rawDraftObservedElapsed=if(integrated)SystemClock.elapsedRealtime()else -1L' in scope,
    'scopeClauses=checkNotNull(scopeClauses).with("rawTimeline" to JsonPrimitive(rawTimelineBoth))' in scope,
    "0<=x['observerLateMs']<=x['bracketLateMs']<=5000" in v,
    'val bracketLate=timerAfterObservedElapsed-dueElapsed' in scope,
    'val rawTimelineAfter=timerAfter?.let{focusedTimeline(it,expected)}==true' in scope,
    'val rawTimelineBoth=LocalKeyboardAdmission.modalExpiryTimeline(rawTimeline,rawTimelineAfter)' in scope,
    'val clockOrder=timerAfterObservedElapsed>=rawDraftObservedElapsed' in scope,
    'val basePass=rawOwner && rawDefault && rawDraft && rawTimelineBoth && clockOrder && vm.all{it}' in scope,
    'return rawTimelineBefore && rawTimelineAfter;' in java,
    'if(sourceBounds && oldZero && onlyActiveRest && fieldCount==1 && rawVmSame)' in scope,
    'val value=es.codeoverdose.gym.domain.elapsedText(seconds)' in scope,
    'value!="00:00" && runCatching{rawCurrent==es.codeoverdose.gym.domain.Capture.editSet(' in scope,
    'timerBefore==locked && timerAfter==locked && vmTimer==locked' in scope,
    'sameBoot && strictScope && draftFrozen && rawVmSame && alert!=null && alert.postTime==lockedAlertPostTime' in scope,
    'if(locked!=null){\n                            check(lockIntact)' in scope,
    scope.count('integratedBaseline=rawCurrent')==1 and scope.count('lockedExpiryTimer=checkNotNull(timerAfter)')==1,
    scope.index('check(LocalKeyboardAdmission.modalExpiryAdmission(')<scope.index('integratedBaseline=rawCurrent'),
    'priorCompleteScheduled=exactMode && strictScope && sameBoot &&\n                        timerBefore==expected && timerAfter==expected && vmTimer==expected && ownAlerts.isEmpty()' in scope,
    'priorCompleteScheduled=false' in scope,
    'check(rawFrozen && vmFrozen && vmDraft==rawCurrent && oldScope)' in scope,
    'candidateCount>=2 && candidateCount<=7 && matchingCandidateCount==1' in java,
    'observerLateMs<0 || observerLateMs>5000 || bracketLateMs<observerLateMs || bracketLateMs>5000' in java,
    'high=duration+observerLateMs/1000' in java,
    "verify_integrated_expiry_transition(report,'DEFAULT_SAVE')" in v and "verify_integrated_expiry_transition(report,'OVERRIDE')" in v,
    'if key not in report:return' in v,
    "x['differentFieldCount']==1 and x['matchingCandidateCount']==1" in v,
    "x['candidateCount']==x['upperMeasuredSeconds']-x['lowerMeasuredSeconds']+1" in v,
):
    check(ok)
check(not any(x in scope for x in ('device.','performAction(','waitReal(','SystemClock.sleep(','tree(','record(')))
check(expiry_actual_t.count('device.click(')==1 and expiry_actual_t.count('node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT')==1)
check(expiry_actual_t.count('waitReal{')==1 and 'tapDeadline=tapStarted+5000L' in expiry_actual_t and 'Stability(started)' in expiry_actual_t)

# Supplementary exact-equality model of the source-derived finite canonical
# editSet candidates. Android actual draft equality remains mandatory; this
# model is not runtime evidence. Wrong row/leaf, extra fields, malformed
# value, VM/DB disagreement and second mutation cannot match the set.
from copy import deepcopy
frozen={'submitted':False,'notes':'','exercises':[{'notes':'','sets':[
    {'weight':'12','reps':'8','rest':'00:12'}, {'weight':'','reps':'','rest':'00:00'},
    {'weight':'14','reps':'10','rest':'00:00'}]}]}
def edit(d,row,value):
    q=deepcopy(d);q['exercises'][0]['sets'][row]['rest']=value;return q
for idx,duration in ((1,12),(2,10)):
    for late in (0,99,999,1000,4999,5000):
        pool=[edit(frozen,idx,f'{sec//60:02}:{sec%60:02}') for sec in range(duration-1,duration+late//1000+1)]
        for actual in pool:
            check(sum(actual==candidate for candidate in pool)==1)
            for key,mutation in [('notes','different'),('submitted',True),('unknown','new')]:
                bad=deepcopy(actual);bad[key]=mutation;check(not any(bad==candidate for candidate in pool))
            for row in (0,1,2):
                bad=deepcopy(actual);bad['exercises'][0]['sets'][row]['weight']='99';check(not any(bad==candidate for candidate in pool))
                bad=deepcopy(actual);bad['exercises'][0]['sets'][row]['reps']='99';check(not any(bad==candidate for candidate in pool))
                if row!=idx:
                    bad=edit(actual,row,'00:45');check(not any(bad==candidate for candidate in pool))
            for literal in ('00:00','00:01','0:11','00:011','00:99','00:45'):
                check(not any(edit(actual,idx,literal)==candidate for candidate in pool))
            other=next(candidate for candidate in pool if candidate!=actual)
            check(not any(actual==other==actual==candidate for candidate in pool)) # raw/DB mismatch
            check(not any(actual==actual==other==candidate for candidate in pool)) # raw/VM mismatch
            # A second otherwise canonical measurement remains a changed
            # whole draft: only the already latched exact result may pass.
            def lock_matches(raw,db,vm,latched,raw_timer=True,vm_timer=True,same_alert=True,scope=True):
                return raw==db==vm==latched and raw_timer and vm_timer and same_alert and scope
            check(lock_matches(actual,actual,actual,actual))
            check(not lock_matches(other,other,other,actual))
            for flag in ('raw_timer','vm_timer','same_alert','scope'):
                pair={flag:False};check(not lock_matches(actual,actual,actual,actual,**pair))
            bad=deepcopy(actual);bad['exercises'][0]['sets'].append({'rest':'00:00'});check(not any(bad==candidate for candidate in pool))
check('lockedThroughLastCompleteScope' in expiry_actual_t and 'subsequentLockedScopeChecks' in expiry_actual_t)
print(f'Integrated DEFAULT_SAVE/OVERRIDE input reuse: {checks} exact source controls passed')

# The separate focused geometry trace has no additional UI sampling, no
# readiness/action changes and is attached only to failed focused input.
d=focused_geometry_actual[focused_geometry_actual.index('                if(focusedDefault && !ready){'):focused_geometry_actual.index('                note(if(ready)kind+"_READY"',focused_geometry_actual.index('                if(focusedDefault && !ready){'))]
assert 'focusedFailureGeometry.size<7' in d and 'lastFocusedGeometry=sample' in d
assert 'rootInNative' in d and 'rootInOwnWindow' in d and 'freshOwnedNode' in d
assert not any(x in d for x in ('tree(', 'freshLocalKeyboardNode(', 'localImeWindow(', 'actualLocalInputDialog(', 'performAction(', 'device.', 'SystemClock.sleep(', 'waitReal('))
assert 'else if(focusedDefault && lastFocusedGeometry!=null)failure.with("focusedFailureGeometry"' in focused_geometry_actual
