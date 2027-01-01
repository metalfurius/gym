package es.codeoverdose.gym.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.codeoverdose.gym.GymViewModel
import es.codeoverdose.gym.RoutineExerciseForm
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import es.codeoverdose.gym.timer.*
import es.codeoverdose.gym.ui.RestAnchorTracePoint as AnchorPoint
import es.codeoverdose.gym.ui.RestAnchorTraceReason as AnchorReason
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.view.View
import android.view.ViewTreeObserver
import android.os.IBinder
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import java.time.Instant
import kotlin.math.ceil

@Composable fun Choice(value: String,options: List<Pair<String,String>>,label: String,onChange:(String)->Unit,enabled: Boolean=true) {
    var open by remember { mutableStateOf(false) }
    Box { OutlinedButton(onClick={ open=true },enabled=enabled) { Text(label+": "+(options.firstOrNull { it.first==value }?.second ?: value));Icon(Icons.Default.ArrowDropDown,null) }
        DropdownMenu(expanded=open,onDismissRequest={ open=false }) { options.forEach { (key,title) -> DropdownMenuItem(text={ Text(title) },onClick={ open=false;onChange(key) }) } }
    }
}
internal fun modes(l:(String,String)->String)=listOf("two_hand" to l("Dos manos","Two hands"),"one_hand" to l("Una mano","One hand"),"machine" to l("Máquina","Machine"),"pulley" to l("Polea","Cable"),"other" to l("Otro","Other"))
internal fun loads(l:(String,String)->String)=listOf("external" to l("Carga externa","External load"),"bodyweight" to l("Peso corporal","Bodyweight"))

@Composable fun RoutinesScreen(vm: GymViewModel,onStart:(WireDocument)->Unit,onEdit:(WireDocument)->Unit,onAdd:()->Unit,
    exportFile:(String,String)->Unit,importRoutines:()->Unit) {
    val s=vm.state;val l:(String,String)->String=vm::copy;var deleting by remember { mutableStateOf<WireDocument?>(null) }
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { SectionTitle(l("Tus rutinas","Your routines"),l("Un plan para cada día","A plan for every day"),action={ FilledTonalIconButton(onClick=onAdd) { Icon(Icons.Default.Add,l("Crear rutina","Create routine")) } }) }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={ exportFile("gym-routines.json",vm.exportRoutines()) },enabled=s.routines.isNotEmpty()) { Text(l("Exportar","Export")) }
            OutlinedButton(onClick=importRoutines) { Text(l("Importar","Import")) }
        } }
        item { SyncNotice(vm) }
        if(s.routines.isEmpty()) item { EmptyState(l("Diseña tu primera rutina","Build your first routine"),l("Añade ejercicios, series y objetivos. También puedes importar tus rutinas de la web.","Add exercises, sets and goals. You can also import your web routines.")) }
        itemsIndexed(s.routines,key={ _,it->it.id }) { _,routine ->
            Panel {
                Text(routine.fields.string("name"),fontSize=22.sp,fontWeight=FontWeight.Bold)
                Text(routine.fields["exercises"].values().map { it.fields().string("name") }.joinToString(" · "),color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(s.pending.any { it.entity==routine.id }) Text(l("Cambios pendientes","Changes pending"),fontSize=12.sp,color=MaterialTheme.colorScheme.primary)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Button(onClick={ onStart(routine) },modifier=Modifier.weight(1f).heightIn(min=48.dp)) { Icon(Icons.Default.PlayArrow,null);Text(l("Entrenar","Train")) }
                    IconButton(onClick={ onEdit(routine) },enabled=!s.busy) { Icon(Icons.Default.Edit,l("Editar rutina","Edit routine")) }
                    IconButton(onClick={ deleting=routine },enabled=!s.busy) { Icon(Icons.Default.Delete,l("Eliminar rutina","Delete routine")) }
                }
            }
        }
    }
    deleting?.let { routine -> AlertDialog(onDismissRequest={ deleting=null },title={ Text(l("¿Eliminar esta rutina?","Delete this routine?")) },text={ Text(l("El historial de entrenamientos guardados se conserva.","Saved workout history will remain.")) },
        confirmButton={ TextButton(onClick={ vm.deleteRoutine(routine);deleting=null }) { Text(l("Eliminar","Delete")) } },dismissButton={ TextButton(onClick={ deleting=null }) { Text(l("Cancelar","Cancel")) } }) }
}

@Composable fun RoutineEditor(vm:GymViewModel,baseline:WireDocument?,onDone:()->Unit) {
    val l:(String,String)->String=vm::copy
    var name by vm.editors.routineName
    var rows by vm.editors.routineRows
    fun update(index:Int,change:(RoutineExerciseForm)->RoutineExerciseForm) { if(!vm.state.busy)rows=rows.mapIndexed { at,row -> if(at==index) change(row) else row } }
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { OutlinedTextField(name,{ name=it },enabled=!vm.state.busy,label={ Text(l("Nombre de la rutina","Routine name")) },modifier=Modifier.fillMaxWidth(),singleLine=true) }
        itemsIndexed(rows) { index,row -> Panel {
            Row(verticalAlignment=Alignment.CenterVertically) { Text(l("EJERCICIO ${index+1}","EXERCISE ${index+1}"),fontSize=11.sp,modifier=Modifier.weight(1f));if(rows.size>1) IconButton(enabled=!vm.state.busy,onClick={ rows=rows.filterIndexed { i,_->i!=index } }) { Icon(Icons.Default.Close,l("Quitar ejercicio","Remove exercise")) } }
            OutlinedTextField(row.name,{ value->update(index){it.copy(name=value)} },enabled=!vm.state.busy,label={ Text(l("Nombre del ejercicio","Exercise name")) },modifier=Modifier.fillMaxWidth())
            Choice(row.type,listOf("strength" to l("Fuerza","Strength"),"cardio" to "Cardio","other" to l("Otro","Other")),l("Tipo","Type"),{ value->update(index){it.copy(type=value)} },enabled=!vm.state.busy)
            if(row.type=="strength") {
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(row.sets,{ value->update(index){it.copy(sets=value)} },enabled=!vm.state.busy,label={ Text(l("Series","Sets")) },modifier=Modifier.weight(1f),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                    OutlinedTextField(row.reps,{ value->update(index){it.copy(reps=value)} },enabled=!vm.state.busy,label={ Text(l("Objetivo reps","Rep goal")) },modifier=Modifier.weight(1f))
                }
                Choice(row.mode,modes(l),l("Modo","Mode"),{ value->update(index){it.copy(mode=value)} },enabled=!vm.state.busy)
                Choice(row.load,loads(l),l("Carga","Load"),{ value->update(index){it.copy(load=value)} },enabled=!vm.state.busy)
            } else OutlinedTextField(row.duration,{ value->update(index){it.copy(duration=value)} },enabled=!vm.state.busy,label={ Text(l("Objetivo de duración","Duration goal")) },modifier=Modifier.fillMaxWidth())
            OutlinedTextField(row.notes,{ value->update(index){it.copy(notes=value)} },enabled=!vm.state.busy,label={ Text(l("Notas","Notes")) },modifier=Modifier.fillMaxWidth())
        } }
        item { OutlinedButton(onClick={ rows=rows+RoutineExerciseForm() },modifier=Modifier.fillMaxWidth(),enabled=rows.size<100&&!vm.state.busy) { Icon(Icons.Default.Add,null);Text(l("Añadir ejercicio","Add exercise")) } }
        item { Button(onClick={ runCatching {
            require(name.trim().isNotEmpty() && rows.all { it.name.trim().isNotEmpty() }) { l("Da un nombre a la rutina y a cada ejercicio","Name the routine and every exercise") }
            val exercises=rows.map { row ->
                var f=row.raw.with("name" to text(row.name.trim()),"type" to text(row.type),"notes" to text(row.notes.trim()),
                    "sets" to (if(row.type=="strength") int(runCatching{integerInput(row.sets.trim(),20)}.getOrNull()?.takeIf{it>=1}
                        ?: error(l("Las series deben ser un número del 1 al 20","Sets must be a number from 1 to 20"))) else text("")),
                    "reps" to text(if(row.type=="strength") row.reps.trim() else ""),"duration" to text(if(row.type!="strength") row.duration.trim() else ""))
                if(row.type=="strength") f=f.with("executionMode" to text(row.mode),"loadType" to text(row.load)) else f=f.without("executionMode","loadType")
                mapValue(f)
            }
            val now=timestamp(Instant.now());val f=(baseline?.fields ?: obj()).with("name" to text(name.trim()),"exercises" to arrayValue(exercises),"updatedAt" to now)
            vm.saveRoutine(baseline?.id,if(baseline==null) f.with("createdAt" to now) else f,baseline,onDone)
        }.onFailure { vm.message(it.message) } },enabled=!vm.state.busy,modifier=Modifier.fillMaxWidth().height(54.dp)) { Text(l("Guardar rutina","Save routine")) } }
    }
}

internal class RestAnchorPosition { var coordinates:LayoutCoordinates?=null }
private class PendingRestAnchor {
    var armed:ArmedRestAnchor? by mutableStateOf<ArmedRestAnchor?>(null,referentialEqualityPolicy())
    var windowEpoch:Any by mutableStateOf(Any(),referentialEqualityPolicy())
    var focusTree:ViewTreeObserver?=null
    fun invalidate(){armed=null;windowEpoch=Any()}
}
private data class RestAnchorWindow(val width:Int,val height:Int,val x:Int,val y:Int,val orientation:Int,val density:Int,val fontScale:Float,
    val systemAndCutout:androidx.core.graphics.Insets,val view:View,val token:IBinder,val epoch:Any)
private data class StartRestAnchor(val target:RestTarget,val row:RestAnchorPosition,val frame:RestAnchorFrame,val window:RestAnchorWindow)
private data class ArmedRestAnchor(val candidate:StartRestAnchor,val restGeneration:String)
private fun unclippedRestBounds(position:RestAnchorPosition,reject:(AnchorReason)->Unit):RestAnchorRect? {
    val coords=position.coordinates?:run{reject(AnchorReason.COORDINATES_MISSING);return null}
    if(!coords.isAttached){reject(AnchorReason.COORDINATES_DETACHED);return null}
    val origin=coords.positionInRoot();val size=coords.size
    val rect=RestAnchorRect(origin.x,origin.y,origin.x+size.width,origin.y+size.height)
    return rect.takeIf{it.valid()}?:run{reject(AnchorReason.COORDINATES_INVALID);null}
}

/** Android can cancel the keyboard's animation, as it does when the phone is
 * unlocked inside a workout. Compose then keeps the last height it was told and
 * leaves an empty band under the list. The window's own insets are the truth:
 * the same height with no keyboard for 300 ms is that leftover. A keyboard
 * that is really closing changes its height all the time and is not touched. */
@Composable private fun keyboardLeftover(reported:Int):Boolean {
    val view=LocalView.current
    var gone by remember(reported) { mutableStateOf(false) }
    LaunchedEffect(view,reported) {
        var misses=0
        while(reported>0 && !gone) {
            delay(100)
            if(ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime())!=false)misses=0
            else if(++misses==3)gone=true
        }
    }
    return gone
}
@Composable fun SessionScreen(vm:GymViewModel,requestNotifications:()->Unit,requestExact:()->Unit,onDone:()->Unit) {
    val s=vm.state;val l:(String,String)->String=vm::copy;val draft=s.draft
    if(draft==null) { Column(Modifier.padding(20.dp)) { EmptyState(l("No hay entrenamiento activo","No active workout"),l("Elige una rutina para empezar.","Choose a routine to get started."));TextButton(onClick=onDone){Text(l("Volver","Back"))} };return }
    val submitted=draft["submitted"]?.jsonPrimitive?.booleanOrNull==true
    val capture=draft.getValue("captureId").jsonPrimitive.content
    val owner=s.account?.uid;val generation=s.ownerGeneration
    val active=s.rest?.takeIf{it.owner==owner && it.capture==capture && !submitted}
    fun target(exercise:Int,set:Int)=if(owner!=null && generation!=null)RestTarget(owner,generation,capture,exercise,set) else null
    var prompt by remember(owner,generation,capture){mutableStateOf<RestPrompt?>(null)}
    var cancel by remember(owner,generation,capture){mutableStateOf(false)}
    // Exactly one real monotonic sample, shared by the pinned control and the
    // active row. Neither animation nor list scrolling owns the timer.
    val reading=remember(active){mutableStateOf(active?.let(vm.app.timer::sample))}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    // Android can change these permissions while Gym is paused or, from the
    // notification shade or split screen, only unfocused. One read per return
    // of either is enough; no polling beside the running timer.
    val windowInfo=LocalWindowInfo.current
    var alertIssue by remember{mutableStateOf(vm.app.timer.alertIssue())}
    LaunchedEffect(lifecycle,windowInfo){lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
        snapshotFlow{windowInfo.isWindowFocused}.collect{alertIssue=vm.app.timer.alertIssue()}
    }}
    val fixAlert={if(alertIssue==RestAlertIssue.NOTIFICATIONS)requestNotifications() else requestExact()}
    val view=LocalView.current
    val listState=rememberLazyListState()
    val listPosition=remember(owner,generation,capture){RestAnchorPosition()}
    val pendingAnchor=remember(owner,generation,capture){PendingRestAnchor()}
    var armedGeneration by remember(owner,generation,capture){mutableStateOf<String?>(null)}
    var measuredPin by remember(owner,generation,capture){mutableStateOf<RestAnchorPinMeasurement?>(null,referentialEqualityPolicy())}
    val anchorMargin=with(LocalDensity.current){kotlin.math.ceil(4.dp.toPx()).toInt()}
    val minimumTarget=with(LocalDensity.current){48.dp.toPx()}
    // A generic optional observation seam. Ordinary/release Application has
    // no sink: no trace data is retained, logged or transmitted.
    val anchorTraceSink=vm.app as? RestAnchorTraceSink
    fun trace(point:AnchorPoint,reason:AnchorReason,part:RestAnchorTracePart?=null,knownList:RestAnchorRect?=null,
        frame:RestAnchorFrame?=null,previous:RestAnchorFrame?=null,window:RestAnchorWindow?=null,
        viewportWidth:Int?=null,viewportHeight:Int?=null,sameView:Boolean?=null,sameToken:Boolean?=null,sameEpoch:Boolean?=null,
        accepted:Boolean?=null,newGeneration:Boolean?=null,pin:Int?=null,margin:Int?=null,minimum:Float?=null,
        requested:Float?=null,consumed:Float?=null,partialFrame:RestAnchorTraceFrame?=null,
        samePinGeneration:Boolean?=null,sameEffectGeneration:Boolean?=null) {
        anchorTraceSink?.let{sink->runCatching{
            sink.recordRestAnchorTrace(RestAnchorTraceEvent(point,reason,part,knownList?.traceRect(),frame?.traceFrame()?:partialFrame,
                previous?.traceFrame(),window?.let{RestAnchorTraceWindow(it.x,it.y,it.width,it.height,it.orientation,it.density,it.fontScale,
                    it.systemAndCutout.left,it.systemAndCutout.top,it.systemAndCutout.right,it.systemAndCutout.bottom)},
                viewportWidth,viewportHeight,sameView,sameToken,sameEpoch,accepted,newGeneration,pin,margin,minimum,requested,consumed,
                samePinGeneration,sameEffectGeneration))
        }}
    }
    // A lost focus/pause invalidates even an already consumed in-flight
    // hint: resuming the same view/token must not replay an old correction.
    DisposableEffect(lifecycle,view,pendingAnchor) {
        fun invalidate(reason:AnchorReason){pendingAnchor.invalidate();trace(AnchorPoint.INVALIDATION,reason)}
        val lifecycleObserver=LifecycleEventObserver{_,event->
            when(event){
                Lifecycle.Event.ON_PAUSE->invalidate(AnchorReason.LIFECYCLE_PAUSE)
                Lifecycle.Event.ON_STOP->invalidate(AnchorReason.LIFECYCLE_STOP)
                Lifecycle.Event.ON_DESTROY->invalidate(AnchorReason.LIFECYCLE_DESTROY)
                else->Unit
            }
        }
        val focusListener=ViewTreeObserver.OnWindowFocusChangeListener{focused->if(!focused)invalidate(AnchorReason.FOCUS_LOST)}
        fun unbindFocus(){
            pendingAnchor.focusTree?.takeIf{it.isAlive}?.removeOnWindowFocusChangeListener(focusListener)
            pendingAnchor.focusTree=null
        }
        fun bindFocus(){
            unbindFocus()
            val tree=view.viewTreeObserver
            if(view.isAttachedToWindow && tree.isAlive){tree.addOnWindowFocusChangeListener(focusListener);pendingAnchor.focusTree=tree}
        }
        val attachment=object:View.OnAttachStateChangeListener{
            override fun onViewAttachedToWindow(v:View){invalidate(AnchorReason.VIEW_ATTACHED);bindFocus()}
            override fun onViewDetachedFromWindow(v:View){invalidate(AnchorReason.VIEW_DETACHED);unbindFocus()}
        }
        lifecycle.addObserver(lifecycleObserver);view.addOnAttachStateChangeListener(attachment);bindFocus()
        onDispose {
            invalidate(AnchorReason.DISPOSED);unbindFocus();view.removeOnAttachStateChangeListener(attachment);lifecycle.removeObserver(lifecycleObserver)
        }
    }
    fun anchorWindow(point:AnchorPoint):RestAnchorWindow? {
        fun no(reason:AnchorReason):RestAnchorWindow?{trace(point,reason);return null}
        if(lifecycle.currentState!=Lifecycle.State.RESUMED)return no(AnchorReason.NOT_RESUMED)
        if(!view.isAttachedToWindow)return no(AnchorReason.VIEW_DETACHED)
        if(!view.isShown)return no(AnchorReason.VIEW_HIDDEN)
        if(!view.hasWindowFocus())return no(AnchorReason.WINDOW_UNFOCUSED)
        if(view.width<=0 || view.height<=0)return no(AnchorReason.WINDOW_EMPTY)
        if(pendingAnchor.focusTree!==view.viewTreeObserver || pendingAnchor.focusTree?.isAlive!=true)return no(AnchorReason.FOCUS_OBSERVER_INVALID)
        val token=view.windowToken?:return no(AnchorReason.TOKEN_MISSING)
        val insets=ViewCompat.getRootWindowInsets(view)?:return no(AnchorReason.INSETS_MISSING)
        if(insets.isVisible(WindowInsetsCompat.Type.ime()))return no(AnchorReason.IME_VISIBLE)
        val config=view.resources.configuration;val xy=IntArray(2);view.getLocationOnScreen(xy)
        return RestAnchorWindow(view.width,view.height,xy[0],xy[1],config.orientation,config.densityDpi,config.fontScale,
            insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()),view,token,pendingAnchor.windowEpoch)
            .also{trace(point,AnchorReason.OK,window=it)}
    }
    fun sameAnchorWindow(expected:RestAnchorWindow,point:AnchorPoint):Boolean {
        val actual=anchorWindow(point)?:return false
        val sameView=actual.view===expected.view;val sameToken=actual.token===expected.token
        val same=sameView && sameToken && actual==expected
        if(!same)trace(point,AnchorReason.WINDOW_CHANGED,window=actual,sameView=sameView,sameToken=sameToken,sameEpoch=actual.epoch===expected.epoch)
        return same
    }
    fun anchorFrame(row:RestAnchorPosition,point:AnchorPoint):RestAnchorFrame? {
        val viewport=unclippedRestBounds(listPosition){trace(point,it,part=RestAnchorTracePart.LIST)}?:return null
        val control=unclippedRestBounds(row){trace(point,it,part=RestAnchorTracePart.ROW,knownList=viewport)}?:return null
        val actual=listState.layoutInfo.viewportSize
        if(kotlin.math.abs(actual.width-viewport.width)>1f || kotlin.math.abs(actual.height-viewport.height)>1f){
            trace(point,AnchorReason.VIEWPORT_SIZE_MISMATCH,viewportWidth=actual.width,viewportHeight=actual.height,
                partialFrame=if(anchorTraceSink!=null)RestAnchorTraceFrame(control.traceRect(),viewport.traceRect(),null,null) else null)
            return null
        }
        return RestAnchorFrame(control,viewport,listState.firstVisibleItemIndex,listState.firstVisibleItemScrollOffset)
            .also{trace(point,AnchorReason.OK,frame=it,viewportWidth=actual.width,viewportHeight=actual.height)}
    }
    fun scopeCurrent(target:RestTarget,point:AnchorPoint):Boolean {
        fun no(reason:AnchorReason):Boolean{trace(point,reason);return false}
        if(!vm.app.auth.isCurrent(target.owner,target.ownerGeneration))return no(AnchorReason.AUTH_SCOPE)
        if(vm.state.account?.uid!=target.owner)return no(AnchorReason.VM_OWNER)
        if(vm.state.ownerGeneration!=target.ownerGeneration)return no(AnchorReason.VM_GENERATION)
        if(vm.state.draft?.get("captureId").contentOrNull()!=target.capture)return no(AnchorReason.VM_CAPTURE)
        if(vm.editors.screen.value!="session")return no(AnchorReason.SCREEN)
        trace(point,AnchorReason.OK);return true
    }
    fun captureAnchor(action:RestAction,row:RestAnchorPosition):StartRestAnchor? {
        fun no(reason:AnchorReason):StartRestAnchor?{trace(AnchorPoint.CAPTURE,reason);return null}
        if(action.operation!=RestOperation.START)return no(AnchorReason.WRONG_OPERATION)
        if(action.observed!=null)return no(AnchorReason.OBSERVED_REST)
        if(vm.state.rest!=null)return no(AnchorReason.EXISTING_REST)
        if(listState.isScrollInProgress)return no(AnchorReason.LIST_SCROLLING)
        if(!scopeCurrent(action.target,AnchorPoint.CAPTURE_SCOPE))return null
        val window=anchorWindow(AnchorPoint.CAPTURE_WINDOW)?:return null
        val frame=anchorFrame(row,AnchorPoint.CAPTURE_FRAME)?:return null
        if(!frame.row.inside(frame.list)){
            trace(AnchorPoint.CAPTURE,AnchorReason.BOUNDS_NOT_FULL,frame=frame);return null
        }
        if(frame.row.width<minimumTarget || frame.row.height<minimumTarget){
            trace(AnchorPoint.CAPTURE,AnchorReason.TARGET_TOO_SMALL,frame=frame,minimum=minimumTarget);return null
        }
        trace(AnchorPoint.CAPTURE,AnchorReason.OK,frame=frame,minimum=minimumTarget)
        return StartRestAnchor(action.target,row,frame,window)
    }
    fun admitRestAction(action:RestAction,candidate:StartRestAnchor?):Boolean {
        // Snapshot is only a visual hint for an already-visible exact row.
        // A stale/offscreen/IME/dialog/list-change hint never blocks the
        // actual timer action and can never seek an unrelated row.
        fun admissible(value:StartRestAnchor):Boolean {
            fun no(reason:AnchorReason):Boolean{trace(AnchorPoint.ADMIT,reason);return false}
            if(value.target!=action.target)return no(AnchorReason.TARGET_CHANGED)
            if(vm.state.rest!=null)return no(AnchorReason.EXISTING_REST)
            if(!scopeCurrent(action.target,AnchorPoint.ADMIT_SCOPE))return false
            if(listState.isScrollInProgress)return no(AnchorReason.LIST_SCROLLING)
            if(!sameAnchorWindow(value.window,AnchorPoint.ADMIT_WINDOW))return false
            val currentFrame=anchorFrame(value.row,AnchorPoint.ADMIT_FRAME)
            if(currentFrame!=value.frame){
                trace(AnchorPoint.ADMIT,AnchorReason.FRAME_CHANGED,frame=currentFrame,previous=value.frame);return false
            }
            return true
        }
        if(candidate==null)trace(AnchorPoint.ADMIT,AnchorReason.NO_CANDIDATE)
        val valid=candidate?.takeIf(::admissible)
        val accepted=vm.restAction(action)
        val generation=acceptedRestAnchorGeneration(action,accepted,vm.state.rest,vm.state.account?.uid,vm.state.ownerGeneration,
            vm.state.draft?.get("captureId").contentOrNull())
        trace(AnchorPoint.ADMIT,if(accepted)AnchorReason.OK else AnchorReason.ACTION_REJECTED,accepted=accepted,newGeneration=generation!=null)
        if(valid!=null && generation!=null && scopeCurrent(action.target,AnchorPoint.ARM_SCOPE)) {
            pendingAnchor.armed=ArmedRestAnchor(valid,generation)
            measuredPin=null;armedGeneration=generation
            trace(AnchorPoint.ARM,AnchorReason.ARMED,frame=valid.frame,newGeneration=true)
        }else trace(AnchorPoint.ARM,when {valid==null->AnchorReason.NO_CANDIDATE;generation==null->AnchorReason.NEW_GENERATION_MISSING;else->AnchorReason.AUTH_SCOPE})
        return accepted
    }
    // The request identity is immutable for this composition. A real size
    // callback can publish a height before the next recomposition: using that
    // mutable height as a LaunchedEffect key cancelled the already-consumed
    // request at its frame wait. Keep the one coroutine tied to the request,
    // not to the size update or a clock tick.
    val effectGeneration=armedGeneration
    val effectActiveGeneration=active?.generation
    LaunchedEffect(effectGeneration,effectActiveGeneration,pendingAnchor) {
        val armed=pendingAnchor.armed?:run{trace(AnchorPoint.EFFECT,AnchorReason.NO_ARM,pin=measuredPin?.height);return@LaunchedEffect}
        if(effectGeneration!=armed.restGeneration){
            trace(AnchorPoint.EFFECT,AnchorReason.STALE_EFFECT_KEY,sameEffectGeneration=false)
            return@LaunchedEffect // an old scheduled effect must not consume/clear a newer arm
        }
        fun clearOwnArm(){if(pendingAnchor.armed===armed)pendingAnchor.armed=null}
        if(effectActiveGeneration!=armed.restGeneration){
            trace(AnchorPoint.EFFECT,AnchorReason.ACTIVE_GENERATION_CHANGED,sameEffectGeneration=true)
            // A stale composition may still describe the previous state.
            // Let its correct key run; do not clear the current accepted arm.
            if(vm.state.rest?.generation!=armed.restGeneration)clearOwnArm()
            return@LaunchedEffect
        }
        val target=armed.candidate.target
        fun exactScope(point:AnchorPoint):Boolean {
            fun no(reason:AnchorReason):Boolean{trace(point,reason);return false}
            val current=vm.state.rest?:return no(AnchorReason.REST_ABSENT)
            if(!scopeCurrent(target,point))return false
            if(!sameRestAnchorTarget(target,current,vm.state.account?.uid,vm.state.ownerGeneration,
                    vm.state.draft?.get("captureId").contentOrNull()))return no(AnchorReason.REST_TARGET_CHANGED)
            if(current.generation!=armed.restGeneration)return no(AnchorReason.REST_GENERATION_CHANGED)
            if(!current.running)return no(AnchorReason.REST_PAUSED)
            if(current.notified)return no(AnchorReason.REST_NOTIFIED)
            if(current.accumulated!=0L)return no(AnchorReason.REST_ACCUMULATED)
            if(vm.app.timer.sample(current).expired)return no(AnchorReason.REST_EXPIRED)
            trace(point,AnchorReason.OK);return true
        }
        fun measurementState():Pair<RestAnchorPinReadiness,RestAnchorPinMeasurement?> {
            val measurement=measuredPin
            return restAnchorPinReadiness(armed.restGeneration,pendingAnchor.armed===armed,
                pendingAnchor.windowEpoch===armed.candidate.window.epoch,measurement) to measurement
        }
        try {
            if(!exactScope(AnchorPoint.EFFECT_SCOPE))return@LaunchedEffect
            val initial=measurementState()
            val waited=initial.first==RestAnchorPinReadiness.WAITING
            val ready=if(waited){
                trace(AnchorPoint.EFFECT,AnchorReason.PIN_WAIT_STARTED,pin=initial.second?.height,
                    samePinGeneration=initial.second?.generation==armed.restGeneration)
                // Only a visual readiness bound: no reset of the clock or
                // altered timer deadline. Epoch/pending are observable, so
                // focus/lifecycle/owner invalidation ends this wait early.
                val observed=try {
                    withTimeoutOrNull(1000L){snapshotFlow{measurementState()}.first{it.first!=RestAnchorPinReadiness.WAITING}}
                }catch(e:CancellationException){trace(AnchorPoint.EFFECT,AnchorReason.PIN_WAIT_CANCELLED);throw e}
                if(observed==null){trace(AnchorPoint.EFFECT,AnchorReason.PIN_WAIT_TIMED_OUT);return@LaunchedEffect}
                observed
            }else initial
            if(ready.first!=RestAnchorPinReadiness.READY){
                trace(AnchorPoint.EFFECT,AnchorReason.PIN_INVALIDATED);return@LaunchedEffect
            }
            val measurement=ready.second?:run{trace(AnchorPoint.EFFECT,AnchorReason.PIN_INVALIDATED);return@LaunchedEffect}
            if(waited && !exactScope(AnchorPoint.EFFECT_SCOPE))return@LaunchedEffect
            if(listState.isScrollInProgress){trace(AnchorPoint.EFFECT,AnchorReason.LIST_SCROLLING);return@LaunchedEffect}
            if(!sameAnchorWindow(armed.candidate.window,AnchorPoint.EFFECT_WINDOW))return@LaunchedEffect
            if(pendingAnchor.armed!==armed){trace(AnchorPoint.EFFECT,AnchorReason.ARM_REPLACED);return@LaunchedEffect}
            if(!sameRestAnchorPin(measurement,measuredPin)){
                trace(AnchorPoint.EFFECT,AnchorReason.PIN_MEASUREMENT_CHANGED,pin=measurement.height);return@LaunchedEffect
            }
            // Consume only the exact request, once, before waiting for a
            // committed/coherent frame. Height is no longer an effect key;
            // a later measurement invalidates motion explicitly instead.
            pendingAnchor.armed=null
            trace(AnchorPoint.EFFECT,AnchorReason.CONSUMED_HINT,pin=measurement.height,samePinGeneration=true,sameEffectGeneration=true)
            try{withFrameNanos{}}catch(e:CancellationException){trace(AnchorPoint.AFTER_FRAME,AnchorReason.FRAME_CANCELLED);throw e}
            trace(AnchorPoint.AFTER_FRAME,AnchorReason.FRAME_RESUMED)
            if(!exactScope(AnchorPoint.AFTER_FRAME_SCOPE))return@LaunchedEffect
            if(listState.isScrollInProgress){trace(AnchorPoint.AFTER_FRAME,AnchorReason.LIST_SCROLLING);return@LaunchedEffect}
            if(!sameAnchorWindow(armed.candidate.window,AnchorPoint.AFTER_FRAME_WINDOW))return@LaunchedEffect
            if(!sameRestAnchorPin(measurement,measuredPin)){
                trace(AnchorPoint.AFTER_FRAME,AnchorReason.PIN_MEASUREMENT_CHANGED,pin=measurement.height);return@LaunchedEffect
            }
            val after=anchorFrame(armed.candidate.row,AnchorPoint.AFTER_FRAME)?:return@LaunchedEffect
            val reject:((AnchorReason)->Unit)?=if(anchorTraceSink!=null) {
                {reason:AnchorReason->
                    trace(AnchorPoint.CORRECTION,reason,frame=after,previous=armed.candidate.frame,pin=measurement.height,margin=anchorMargin)
                }
            }else null
            val correction=restAnchorScroll(armed.candidate.frame,after,measurement.height,anchorMargin,reject)?:return@LaunchedEffect
            trace(AnchorPoint.CORRECTION,AnchorReason.OK,frame=after,previous=armed.candidate.frame,pin=measurement.height,margin=anchorMargin,requested=correction)
            try{
                listState.scroll(MutatePriority.Default){
                    if(exactScope(AnchorPoint.SCROLL_SCOPE) && sameAnchorWindow(armed.candidate.window,AnchorPoint.SCROLL_WINDOW)){
                        if(!sameRestAnchorPin(measurement,measuredPin)){
                            trace(AnchorPoint.SCROLL,AnchorReason.PIN_MEASUREMENT_CHANGED,pin=measurement.height)
                            return@scroll
                        }
                        val currentFrame=anchorFrame(armed.candidate.row,AnchorPoint.SCROLL_FRAME)
                        if(currentFrame==after){
                            val consumed=scrollBy(correction)
                            trace(AnchorPoint.SCROLL,AnchorReason.SCROLL_CONSUMED,requested=correction,consumed=consumed)
                        }else trace(AnchorPoint.SCROLL,AnchorReason.FRAME_CHANGED,frame=currentFrame,previous=after)
                    }
                }
            }catch(e:CancellationException){trace(AnchorPoint.SCROLL,AnchorReason.SCROLL_CANCELLED,requested=correction);throw e}
        }finally{
            // Cancellation/timeout before consumption invalidates only this
            // still-pending object; never tear down a newer accepted request.
            clearOwnArm()
        }
    }
    LaunchedEffect(active,lifecycle) {
        if(active!=null)lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            // Immediate independent monotonic resample on actual Activity
            // return, then sample only while resumed; no background loop.
            reading.value=vm.app.timer.sample(active)
            if(active.running)while(true){delay(250);reading.value=vm.app.timer.sample(active)}
        }
    }
    val activeTarget=active?.let{target(it.exercise,it.set)}
    Column(Modifier.fillMaxSize()) {
        if(active!=null && activeTarget!=null)Box(Modifier.fillMaxWidth().onSizeChanged{
            measuredPin=RestAnchorPinMeasurement(active.generation,it.height)
            trace(AnchorPoint.PIN_HEIGHT,AnchorReason.PIN_MEASURED,pin=it.height)
        }) {
            RestBanner(vm,active,reading,activeTarget,enabled=!s.busy,alertIssue=alertIssue,onFixAlert=fixAlert,
                onAdjust={prompt=RestPrompt(RestAction(activeTarget,active.fence(),RestOperation.RESTART),active.duration,false)},
                onDefault={prompt=RestPrompt(null,s.restDefaultDuration,false)})
        }
        // A reserved, independent layout slot, not a sheet/overlay nor a Lazy
        // item. The counter remains visible beside the current set.
        // Only the scrolling slot shrinks below the same fixed rest
        // banner. Scaffold already consumed the navigation-bar padding.
        // The extra four dp exists only with a real bottom IME inset, so
        // a fully contained focused field keeps its entire lower border.
        val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)
        val leftover=keyboardLeftover(imeBottom)
        Box(Modifier.weight(1f).then(if(leftover)Modifier else Modifier.imePadding().padding(bottom=if(imeBottom>0)4.dp else 0.dp))) {
        LazyColumn(state=listState,modifier=Modifier.fillMaxSize().onGloballyPositioned{listPosition.coordinates=it},contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        // The permission notice belongs to this first item. A list item of its
        // own would shift every following index when a rest starts or ends,
        // moving the user to another exercise.
        item { Column(verticalArrangement=Arrangement.spacedBy(14.dp)) {
            SectionTitle(draft.getValue("routineName").jsonPrimitive.content,if(submitted) l("Guardado localmente · pendiente de verificar en la nube","Saved locally · awaiting cloud verification") else l("El progreso se conserva en este dispositivo","Progress is saved on this device"))
            if(!submitted && active==null)alertIssue?.let{issue->Panel{RestAlertNotice(issue,l,fixAlert)}}
        } }
        if(submitted) item { Panel { Text(l("Este envío conserva su identidad y sus valores originales. Sincroniza para verificar el resultado.","This submission keeps its original identity and values. Sync to verify its outcome."));Button(onClick=vm::refresh){Text(l("Sincronizar","Sync"))} } }
        item { OutlinedTextField(draft["bodyweight"].contentOrNull().orEmpty(),{ value->vm.draftChange { it.with("bodyweight" to str(value)) } },label={ Text(l("Peso corporal, kg (opcional)","Bodyweight, kg (optional)")) },keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth(),enabled=!submitted && !s.busy,textStyle=cronoDigits(24)) }
        itemsIndexed(draft.getValue("exercises").jsonArray) { index,value ->
            val ex=value.jsonObject;val strength=ex["type"].contentOrNull()=="strength"
            CronoWorkoutPanel {
                Text("${index+1}. ${ex["name"].contentOrNull()}",fontWeight=FontWeight.Bold,fontSize=21.sp)
                val goal=ex["routine"].objectOrEmpty();val notes=goal.string("notes")
                if(notes.isNotBlank()) Text(notes,fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(strength) {
                    val goalReps=goal.string("reps").trim()
                    Text(l("Objetivo: ${goal.string("sets")} series","Goal: ${goal.string("sets")} sets")+if(goalReps.isEmpty())"" else " · $goalReps reps",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    val prior=s.previous.getOrNull(index)?.takeIf{it.matches(ex)}
                    val last=remember(prior,s.language){prior?.summary(s.language)}
                    if(last!=null)Text(l("Última vez, ","Last time, ")+last,Modifier.testTag("previous-session-$index"),
                        style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurface)
                    // Disclosure is presentation-only: the same two Choice
                    // controls still own every explicit variant change.
                    CronoExerciseConfiguration(capture,index,ex["mode"].contentOrNull() ?: "two_hand",ex["load"].contentOrNull() ?: "external",
                        l,enabled=!submitted,onMode={vm.exercise(index,"mode",it)},onLoad={vm.exercise(index,"load",it)})
                    // Offered only when there is something to copy.
                    if(last!=null)TextButton(onClick={ vm.previous(index) },enabled=!submitted && !s.busy,modifier=Modifier.heightIn(min=48.dp),
                        colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.onSurfaceVariant)) {
                        Icon(Icons.Default.History,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp))
                        Text(l("Usar valores anteriores","Use previous values"))
                    }
                    ex.getValue("sets").jsonArray.forEachIndexed { setIndex,row ->
                        val rowTarget=target(index,setIndex)
                        val rowActive=active?.takeIf{it.exercise==index && it.set==setIndex}
                        CronoSetRow(vm,index,setIndex,row.jsonObject,bodyLoad=ex["load"].contentOrNull()=="bodyweight",enabled=!submitted && !s.busy,
                            restEnabled=rowTarget!=null && !submitted && !s.busy,active=rowActive,reading=reading,
                            onRest={operation,rowPosition->
                                rowTarget?.let {
                                    val action=RestAction(it,active?.fence(),operation)
                                    val anchor=captureAnchor(action,rowPosition)
                                    if(operation==RestOperation.START && s.restDefaultDuration==null)
                                        prompt=RestPrompt(action,null,true,anchor)
                                    else admitRestAction(action,anchor)
                                }
                            })
                    }
                    Row { TextButton(onClick={ vm.addSet(index) },enabled=!submitted && !s.busy && ex.getValue("sets").jsonArray.size<20) { Text(l("+ Serie","+ Set")) }
                        if(ex.getValue("sets").jsonArray.size>1) TextButton(onClick={target(index,ex.getValue("sets").jsonArray.lastIndex)?.let(vm::removeSet)},enabled=!submitted && !s.busy && generation!=null,modifier=Modifier.heightIn(min=48.dp)) { Text(l("Quitar última","Remove last")) } }
                } else {
                    if(goal.string("duration").isNotBlank()) Text(l("Objetivo: ","Goal: ")+goal.string("duration"),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(ex["duration"].contentOrNull().orEmpty(),{ vm.exercise(index,"duration",it) },label={ Text(l("Duración medida en segundos","Measured duration in seconds")) },enabled=!submitted && !s.busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
                }
                OutlinedTextField(ex["notes"].contentOrNull().orEmpty(),{ vm.exercise(index,"notes",it) },label={ Text(l("Notas del ejercicio","Exercise notes")) },modifier=Modifier.fillMaxWidth(),enabled=!submitted && !s.busy)
            }
        }
        item { OutlinedTextField(draft["notes"].contentOrNull().orEmpty(),{ value->vm.draftChange { it.with("notes" to str(value)) } },label={ Text(l("Notas del entrenamiento","Workout notes")) },modifier=Modifier.fillMaxWidth(),enabled=!submitted && !s.busy) }
        item { Button(onClick={ vm.saveCapture(onDone) },enabled=!s.busy && !submitted,modifier=Modifier.fillMaxWidth().heightIn(min=64.dp),shape=RoundedCornerShape(14.dp)) { Text(l("Guardar entrenamiento","Save workout"),fontWeight=FontWeight.Bold) } }
        if(!submitted) item { TextButton(onClick={ cancel=true },modifier=Modifier.fillMaxWidth()) { Text(l("Descartar entrenamiento en curso","Discard current workout"),color=MaterialTheme.colorScheme.error) } }
        }
    }
    }
    if(cancel) AlertDialog(onDismissRequest={ cancel=false },title={ Text(l("¿Descartar el entrenamiento?","Discard this workout?")) },text={ Text(l("Se borrará este borrador local y se cancelará su descanso.","This local draft will be removed and its rest alarm cancelled.")) },
        confirmButton={ TextButton(onClick={if(vm.discardDraft()){cancel=false;onDone()}}) { Text(l("Descartar","Discard")) } },dismissButton={ TextButton(onClick={ cancel=false }) { Text(l("Continuar entrenando","Keep training")) } })
    prompt?.let { request ->
        val mode=when {request.firstDefault->RestDurationMode.FIRST;request.action!=null->RestDurationMode.OVERRIDE;else->RestDurationMode.DEFAULT}
        RestDurationDialog(l,mode,request.initial,requestNotifications,requestExact,vm.app.timer.alertsAllowed(),vm.app.timer.exactAllowed(),
            onDismiss={prompt=null},onConfirm={seconds->
                val ok=if(request.action!=null)admitRestAction(request.action.copy(duration=seconds,firstDefault=request.firstDefault),request.anchor)
                    else if(owner!=null && generation!=null)vm.restDefault(owner,generation,seconds) else false
                if(ok)prompt=null
                else if(request.action!=null && !request.action.observed.stands(vm.app.timer.state()?.fence())){
                    prompt=null;vm.message(l("El descanso cambió. Abre de nuevo sus opciones.","The rest changed. Open its options again."))
                }
                ok
            })
    }
}
private data class RestPrompt(val action:RestAction?,val initial:Long?,val firstDefault:Boolean,val anchor:StartRestAnchor?=null)
enum class RestDurationMode { FIRST,DEFAULT,OVERRIDE }

/** Explicit one-time setup, default edit, or restart of just this rest.
 * Text never implies that an ad-hoc duration changes future rests. */
@Composable fun RestDurationDialog(l:(String,String)->String,mode:RestDurationMode,initial:Long?,
    requestNotifications:()->Unit,requestExact:()->Unit,notificationsAllowed:Boolean,exactAllowed:Boolean,
    onDismiss:()->Unit,onConfirm:(Long)->Boolean) {
    var duration by remember { mutableStateOf(initial?.toString().orEmpty()) }
    var error by remember { mutableStateOf(false) }
    val title=when(mode) {
        RestDurationMode.FIRST,RestDurationMode.DEFAULT->l("Descanso predeterminado","Default rest")
        RestDurationMode.OVERRIDE->l("Reiniciar este descanso","Restart this rest")
    }
    val description=when(mode) {
        RestDurationMode.FIRST->l("Guárdalo una vez para iniciar los siguientes descansos con un toque en esta cuenta y dispositivo.","Save it once, then start rests with one tap on this account and device.")
        RestDurationMode.DEFAULT->l("Solo se aplica a los próximos descansos de esta cuenta en este dispositivo; no cambia el que esté en curso.","Applies only to future rests on this account and device; does not change the active rest.")
        RestDurationMode.OVERRIDE->l("Reinicia solo el descanso actual; no cambia tu predeterminado.","Restarts only this rest; your default stays the same.")
    }
    AlertDialog(onDismissRequest=onDismiss,title={Text(title)},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(description,style=MaterialTheme.typography.bodySmall)
            OutlinedTextField(duration,{duration=it;error=false},label={Text(l("Duración, segundos","Duration, seconds"))},singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth(),isError=error,
                supportingText=if(error){{Text(l("Elige entre 1 y 86400 segundos","Choose between 1 and 86400 seconds"))}}else null)
            if(!notificationsAllowed)TextButton(onClick=requestNotifications,modifier=Modifier.heightIn(min=48.dp)){Text(l("Permitir notificaciones","Allow notifications"))}
            if(!exactAllowed){Text(l("Sin alarmas exactas, Android puede retrasar el aviso.","Without exact alarms, Android may delay the alert."),fontSize=12.sp);TextButton(onClick=requestExact,modifier=Modifier.heightIn(min=48.dp)){Text(l("Configurar alarmas exactas","Configure exact alarms"))}}
        }
    },confirmButton={TextButton(onClick={
        val seconds=duration.toLongOrNull()
        if(seconds==null || seconds !in 1..86400)error=true else onConfirm(seconds)
    },modifier=Modifier.heightIn(min=48.dp)){Text(when(mode){
        RestDurationMode.FIRST->l("Guardar e iniciar","Save and start")
        RestDurationMode.DEFAULT->l("Guardar predeterminado","Save default")
        RestDurationMode.OVERRIDE->l("Reiniciar","Restart")
    })}},dismissButton={TextButton(onClick=onDismiss,modifier=Modifier.heightIn(min=48.dp)){Text(l("Cancelar","Cancel"))}})
}

/** Compact summary, not an implicit change or previous-value import. The
 * disclosure belongs to this capture/exercise, never to an account setting. */
@Composable internal fun CronoExerciseConfiguration(capture:String,index:Int,mode:String,load:String,l:(String,String)->String,
    enabled:Boolean,onMode:(String)->Unit,onLoad:(String)->Unit) {
    var expanded by rememberSaveable(capture,index){mutableStateOf(false)}
    val summary=l("Modo","Mode")+": "+(modes(l).firstOrNull{it.first==mode}?.second ?: mode)+" · "+
        l("Carga","Load")+": "+(loads(l).firstOrNull{it.first==load}?.second ?: load)
    Column(Modifier.fillMaxWidth().testTag("exercise-configuration-$index"),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        TextButton(onClick={expanded=!expanded},enabled=enabled,
            modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("exercise-configuration-toggle-$index")
                .semantics{stateDescription=if(expanded)l("Expandido","Expanded") else l("Plegado","Collapsed")},
            contentPadding=PaddingValues(horizontal=0.dp,vertical=8.dp),
            colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.onSurfaceVariant)) {
            Text(summary,Modifier.weight(1f),style=MaterialTheme.typography.bodySmall,textAlign=TextAlign.Start)
            Spacer(Modifier.width(8.dp))
            Icon(if(expanded)Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                if(expanded)l("Cerrar opciones de modo y carga","Close mode and load options") else l("Editar modo y carga","Edit mode and load"),Modifier.size(24.dp))
        }
        if(expanded) {
            Choice(mode,modes(l),l("Modo","Mode"),onMode,enabled)
            Choice(load,loads(l),l("Carga","Load"),onLoad,enabled)
        }
    }
}

/** Same capture values/actions as before, with a dedicated numeric console.
 * The persistent bodyweight input remains separate from each set's load. */
@Composable private fun CronoWorkoutPanel(content:@Composable ColumnScope.()->Unit) {
    Surface(modifier=Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(14.dp),
        border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}
@Composable internal fun CronoSetRow(vm:GymViewModel,exerciseIndex:Int,setIndex:Int,row:JsonObject,bodyLoad:Boolean,enabled:Boolean,
    restEnabled:Boolean,active:RestState?,reading:State<RestReading?>,onRest:(RestOperation,RestAnchorPosition)->Unit) {
    val actionPosition=remember(exerciseIndex,setIndex){RestAnchorPosition()}
    val l:(String,String)->String=vm::copy
    val setTitle=l("Serie ${setIndex+1}","Set ${setIndex+1}")
    val loadLabel=if(bodyLoad)l("Carga adicional kg","Extra load kg") else l("Carga kg","Load kg")
    val repsLabel=l("Repeticiones","Repetitions")
    val context=l("Ejercicio ${exerciseIndex+1}, $setTitle","Exercise ${exerciseIndex+1}, $setTitle")
    Column(Modifier.fillMaxWidth().testTag("crono-set-row-$exerciseIndex-$setIndex"),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color=if(active!=null)MaterialTheme.colorScheme.primary.copy(alpha=.55f) else MaterialTheme.colorScheme.outlineVariant)
        Text(setTitle,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.Bold,
            color=if(active!=null)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        @Composable fun LoadField(modifier:Modifier,digitSize:Int) {
            CronoSetField(loadLabel,"$context, $loadLabel",row["weight"].contentOrNull().orEmpty(),
                {vm.set(exerciseIndex,setIndex,"weight",it)},if(bodyLoad)KeyboardType.Text else KeyboardType.Decimal,enabled,modifier,digitSize)
        }
        @Composable fun RepsField(modifier:Modifier,digitSize:Int) {
            CronoSetField(repsLabel,"$context, $repsLabel",row["reps"].contentOrNull().orEmpty(),
                {vm.set(exerciseIndex,setIndex,"reps",it)},KeyboardType.Number,enabled,modifier,digitSize)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density=LocalDensity.current
            val stacked=maxWidth<248.dp || density.fontScale>1.5f
            val fieldWidth=if(stacked)maxWidth else (maxWidth-10.dp)/2
            // Reserve Material's horizontal text-field padding and a cursor
            // margin for a full three-digit decimal load. Retain the original 24sp on narrow
            // columns rather than enlarging the text until normal input
            // scrolls away. The choice depends on layout, never typed values.
            val measured=rememberTextMeasurer().measure("102,75",style=cronoDigits(28),softWrap=false)
            val needed=with(density){(ceil(maxOf(measured.size.width.toDouble(),measured.multiParagraph.width.toDouble())).toInt()+2).toDp()}+32.dp
            val digitSize=if(needed<=fieldWidth)28 else 24
            if(stacked) {
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    LoadField(Modifier.fillMaxWidth(),digitSize);RepsField(Modifier.fillMaxWidth(),digitSize)
                }
            } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                LoadField(Modifier.weight(1f),digitSize);RepsField(Modifier.weight(1f),digitSize)
            }
        }
        val live=if(active!=null)reading.value else null
        val operation=when{active==null||live==null->RestOperation.START;live.expired->RestOperation.FINISH;active.running->RestOperation.PAUSE;else->RestOperation.RESUME}
        val verb=when(operation){
            RestOperation.START->l("Iniciar descanso","Start rest")
            RestOperation.PAUSE->l("Pausar","Pause")
            RestOperation.RESUME->l("Reanudar","Resume")
            else->l("Finalizar","Finish")
        }
        val measured=if(live!=null)elapsedText(live.measuredSeconds) else row["rest"].contentOrNull() ?: "00:00"
        val shown=if(live!=null)elapsedText(live.remainingSeconds) else measured
        val readoutLabel=if(live==null)l("Medido","Measured") else l("Restante","Remaining")
        val density=LocalDensity.current;val measure=rememberTextMeasurer(cacheSize=16)
        val counterStyle=cronoDigits(16)
        val labelStyle=MaterialTheme.typography.labelSmall
        val verbStyle=MaterialTheme.typography.labelLarge
        // The real 320dp/150% API36 renderer reported width overflow even
        // with all five digits present. Reserve integer physical pixels for
        // the widest supported countdown, actual measurement and both labels.
        // The Text itself receives that full width, not merely its parent.
        fun widthPx(value:String,style:androidx.compose.ui.text.TextStyle):Int {
            val result=measure.measure(value,style=style,softWrap=false)
            return ceil(maxOf(result.size.width.toDouble(),result.multiParagraph.width.toDouble())).toInt()
        }
        val readoutWidth=with(density){(maxOf(widthPx(shown,counterStyle),widthPx("1440:00",counterStyle),
            widthPx(l("Medido","Measured"),labelStyle),widthPx(l("Restante","Remaining"),labelStyle))+2).toDp()}
        // Stable compact/stacked layout across the rest's action and digits.
        val verbWidth=with(density){(listOf(l("Iniciar descanso","Start rest"),l("Pausar","Pause"),l("Reanudar","Resume"),l("Finalizar","Finish"))
            .flatMap{it.split(" ")}.maxOf{widthPx(it,verbStyle)}+2).toDp()}
        @Composable fun Readout(modifier:Modifier) {
            Column(modifier,horizontalAlignment=Alignment.End) {
                Text(readoutLabel,Modifier.fillMaxWidth(),style=labelStyle,textAlign=TextAlign.End)
                Text(shown,Modifier.fillMaxWidth().testTag("rest-row-counter-$exerciseIndex-$setIndex"),style=counterStyle,textAlign=TextAlign.End,
                    color=if(live!=null)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OutlinedButton(onClick={onRest(operation,actionPosition)},enabled=restEnabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)
            .onGloballyPositioned{actionPosition.coordinates=it}.semantics{contentDescription="$context, ${l("Control descanso","Rest control")}"},shape=RoundedCornerShape(10.dp),
            border=BorderStroke(1.dp,if(active!=null)MaterialTheme.colorScheme.primary.copy(alpha=.55f) else MaterialTheme.colorScheme.outlineVariant),
            colors=ButtonDefaults.outlinedButtonColors(contentColor=MaterialTheme.colorScheme.onSurface)) {
            // Constraints here are the actual button interior after padding.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val interiorWidth=maxWidth
                if(18.dp+8.dp+4.dp+verbWidth+readoutWidth<=interiorWidth) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.Timer,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp))
                        Text(verb,Modifier.weight(1f));Spacer(Modifier.width(4.dp))
                        Readout(Modifier.width(readoutWidth))
                    }
                } else {
                    // At narrow/high-scale sizes keep one full accessible
                    // action. Use the whole interior rather than shrinking
                    // text or clipping a minimum-width readout.
                    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Icon(Icons.Default.Timer,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp))
                            Text(verb,Modifier.weight(1f))
                        }
                        Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd) {
                            Readout(if(interiorWidth>=readoutWidth)Modifier.width(readoutWidth) else Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        // The measured clock keeps accruing after the remaining time reaches
        // zero. Keep its original caption and comparable geometry; appending
        // an extra label only at expiry would shift the compact viewport.
        if(live!=null)Text(l("Medido: ","Measured: ")+measured,
            Modifier.fillMaxWidth().testTag("rest-row-measured-$exerciseIndex-$setIndex"),
            style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable private fun CronoSetField(label:String,accessibleLabel:String,value:String,onValueChange:(String)->Unit,keyboard:KeyboardType,enabled:Boolean,modifier:Modifier,digitSize:Int) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(label,Modifier.fillMaxWidth(),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value,onValueChange,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp).semantics{contentDescription=accessibleLabel},
            singleLine=true,enabled=enabled,textStyle=cronoDigits(digitSize),keyboardOptions=KeyboardOptions(keyboardType=keyboard),shape=RoundedCornerShape(10.dp))
    }
}

@Composable private fun RestBanner(vm:GymViewModel,rest:RestState,reading:State<RestReading?>,target:RestTarget,enabled:Boolean,
    alertIssue:RestAlertIssue?,onFixAlert:()->Unit,onAdjust:()->Unit,onDefault:()->Unit) {
    val sample=reading.value ?: return
    CronoRestConsole(rest,sample,vm::copy,enabled,
        onAction={operation->vm.restAction(RestAction(target,rest.fence(),operation,if(operation==RestOperation.RESTART)rest.duration else null))},
        onAdjust=onAdjust,onDefault=onDefault,alertIssue=alertIssue,onFixAlert=onFixAlert)
}

/** Visible exactly where the user starts a rest: a silent end must never be
 * a surprise. Nothing is drawn when both Android permissions are present. */
@Composable internal fun RestAlertNotice(issue:RestAlertIssue,l:(String,String)->String,onFix:()->Unit) {
    val silent=issue==RestAlertIssue.NOTIFICATIONS
    @Composable fun Message(modifier:Modifier)=Text(if(silent)l("Sin notificaciones: el descanso no avisará al terminar.","Notifications are off: the rest will end silently.")
        else l("Sin alarmas exactas: el aviso puede retrasarse.","Exact alarms are off: the alert may be late."),
        modifier,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurface)
    @Composable fun Fix(modifier:Modifier)=OutlinedButton(onClick=onFix,modifier=modifier.heightIn(min=48.dp),shape=RoundedCornerShape(10.dp),
        contentPadding=PaddingValues(horizontal=12.dp,vertical=4.dp)){Text(if(silent)l("Activar","Turn on") else l("Ajustar","Set up"))}
    // Very large text gets its own line instead of breaking words.
    if(LocalDensity.current.fontScale>1.5f)Column(Modifier.fillMaxWidth().testTag("rest-alert-notice"),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Message(Modifier.fillMaxWidth());Fix(Modifier.fillMaxWidth())
    } else Row(Modifier.fillMaxWidth().testTag("rest-alert-notice"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Message(Modifier.weight(1f));Fix(Modifier)
    }
}

/** One immutable reading, no timer/effect here. The fixed top slot and row
 * share SessionScreen's actual monotonic sample. Keep all original labels,
 * controls and measured-caption semantics used by the installed journeys. */
@Composable internal fun CronoRestConsole(rest:RestState,sample:RestReading,l:(String,String)->String,enabled:Boolean,
    onAction:(RestOperation)->Unit,onAdjust:()->Unit,onDefault:()->Unit,alertIssue:RestAlertIssue?=null,onFixAlert:()->Unit={}) {
    val status=when {
        sample.expired -> l("Descanso cumplido","Rest complete")
        !rest.running -> l("Descanso en pausa","Rest paused")
        else -> l("Descanso en curso","Rest in progress")
    }
    val fraction=cronoRestFraction(sample.remainingMs,rest.duration)
    val counter=elapsedText(sample.remainingSeconds)
    val verb=when {sample.expired->RestOperation.FINISH;rest.running->RestOperation.PAUSE;else->RestOperation.RESUME}
    val primaryLabel=when(verb){RestOperation.FINISH->l("Finalizar descanso","Finish rest");RestOperation.PAUSE->l("Pausar descanso","Pause rest");else->l("Reanudar descanso","Resume rest")}
    val density=LocalDensity.current;val measure=rememberTextMeasurer(cacheSize=16)
    val accent=MaterialTheme.colorScheme.primary;val track=MaterialTheme.colorScheme.outlineVariant
    var menu by remember(rest.generation){mutableStateOf(false)}
    @Composable fun Controls() {
        FilledTonalIconButton(onClick={onAction(verb)},enabled=enabled,modifier=Modifier.size(48.dp)){
            Icon(when(verb){RestOperation.FINISH->Icons.Default.Check;RestOperation.PAUSE->Icons.Default.Pause;else->Icons.Default.PlayArrow},primaryLabel)
        }
        Box {
            IconButton(onClick={menu=true},enabled=enabled,modifier=Modifier.size(48.dp)){Icon(Icons.Default.MoreVert,l("Opciones de descanso","Rest options"))}
            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                DropdownMenuItem(text={Text(l("Reiniciar descanso","Restart rest"))},onClick={menu=false;onAction(RestOperation.RESTART)})
                DropdownMenuItem(text={Text(l("Cambiar duración de este descanso","Change this rest duration"))},onClick={menu=false;onAdjust()})
                DropdownMenuItem(text={Text(l("Cambiar predeterminado","Change default"))},onClick={menu=false;onDefault()})
                DropdownMenuItem(text={Text(l("Cancelar descanso","Cancel rest"))},onClick={menu=false;onAction(RestOperation.CANCEL)})
            }
        }
    }
    Surface(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp).testTag("rest-pinned-console"),shape=RoundedCornerShape(12.dp),
        color=MaterialTheme.colorScheme.surface,border=BorderStroke(1.dp,if(sample.expired)accent else track)){
        Column(Modifier.padding(horizontal=10.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Icon(when{sample.expired->Icons.Default.CheckCircle;!rest.running->Icons.Default.PauseCircle;else->Icons.Default.Timer},
                    null,Modifier.size(16.dp),tint=if(!rest.running && !sample.expired)MaterialTheme.colorScheme.onSurfaceVariant else accent)
                Text(status,Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,
                    color=if(sample.expired)accent else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()){
                // Reserve every digit of the maximum 24-hour target, including
                // native fractional-pixel width. Never resize on each tick.
                // Removing the 38dp arc recovers width for the actual counter.
                val styles=listOf(36,32,28,26,24).map{it to cronoDigits(it)}
                fun needed(style:androidx.compose.ui.text.TextStyle):androidx.compose.ui.unit.Dp {
                    val width=listOf(counter,"1440:00").maxOf { value->
                        val result=measure.measure(value,style=style,softWrap=false)
                        ceil(maxOf(result.size.width.toDouble(),result.multiParagraph.width.toDouble())).toInt()
                    }+2
                    return with(density){width.toDp()}
                }
                val inline=if(density.fontScale<=1.5f)styles.dropLast(1).firstOrNull{needed(it.second)+96.dp+8.dp<=maxWidth} else null
                val style=(inline ?: styles.firstOrNull{needed(it.second)<=maxWidth} ?: styles.last()).second
                if(inline!=null) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Text(counter,Modifier.weight(1f).testTag("rest-pinned-counter"),style=style)
                        Row(Modifier.testTag("rest-pinned-controls"),verticalAlignment=Alignment.CenterVertically){Controls()}
                    }
                } else {
                    // Large text wraps the *layout*, not the time or targets.
                    Column(Modifier.fillMaxWidth()){
                        Text(counter,Modifier.fillMaxWidth().testTag("rest-pinned-counter"),style=style)
                        Row(Modifier.fillMaxWidth().testTag("rest-pinned-controls"),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){Controls()}
                    }
                }
            }
            Text(l("Medido: ","Measured: ")+elapsedText(sample.measuredSeconds)+
                l(" · Ej. ${rest.exercise+1}, serie ${rest.set+1}"," · Ex. ${rest.exercise+1}, set ${rest.set+1}"),
                Modifier.fillMaxWidth().testTag("rest-pinned-measured"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(alertIssue!=null && !sample.expired)RestAlertNotice(alertIssue,l,onFixAlert)
            else if(rest.running && !rest.notified && !rest.scheduled && !sample.expired)
                Text(l("Aviso sin confirmar","Alert not confirmed"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            // Quiet 3dp rail replaces the decorative arc. Same actual sample,
            // no animation clock or flash on completion/pause.
            Canvas(Modifier.fillMaxWidth().height(3.dp).semantics{
                contentDescription=l("Descanso restante","Remaining rest");progressBarRangeInfo=ProgressBarRangeInfo(fraction,0f..1f)
            }) {
                val y=size.height/2
                drawLine(track,Offset(0f,y),Offset(size.width,y),strokeWidth=size.height,cap=StrokeCap.Round)
                if(fraction>0f)drawLine(accent,Offset(0f,y),Offset(size.width*fraction,y),strokeWidth=size.height,cap=StrokeCap.Round)
            }
        }
    }
}
