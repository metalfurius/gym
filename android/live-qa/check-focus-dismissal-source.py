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
