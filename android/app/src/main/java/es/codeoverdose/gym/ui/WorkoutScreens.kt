package es.codeoverdose.gym.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.codeoverdose.gym.GymViewModel
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import java.time.Instant

@Composable fun Choice(value: String,options: List<Pair<String,String>>,label: String,onChange:(String)->Unit,enabled: Boolean=true) {
    var open by remember { mutableStateOf(false) }
    Box { OutlinedButton(onClick={ open=true },enabled=enabled) { Text(label+": "+(options.firstOrNull { it.first==value }?.second ?: value));Icon(Icons.Default.ArrowDropDown,null) }
        DropdownMenu(expanded=open,onDismissRequest={ open=false }) { options.forEach { (key,title) -> DropdownMenuItem(text={ Text(title) },onClick={ open=false;onChange(key) }) } }
    }
}
private fun modes(l:(String,String)->String)=listOf("two_hand" to l("Dos manos","Two hands"),"one_hand" to l("Una mano","One hand"),"machine" to l("Máquina","Machine"),"pulley" to l("Polea","Cable"),"other" to l("Otro","Other"))
private fun loads(l:(String,String)->String)=listOf("external" to l("Carga externa","External load"),"bodyweight" to l("Peso corporal","Bodyweight"))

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
                    Button(onClick={ onStart(routine) },modifier=Modifier.weight(1f)) { Icon(Icons.Default.PlayArrow,null);Text(l("Entrenar","Train")) }
                    IconButton(onClick={ onEdit(routine) },enabled=!s.busy) { Icon(Icons.Default.Edit,l("Editar rutina","Edit routine")) }
                    IconButton(onClick={ deleting=routine },enabled=!s.busy) { Icon(Icons.Default.Delete,l("Eliminar rutina","Delete routine")) }
                }
            }
        }
    }
    deleting?.let { routine -> AlertDialog(onDismissRequest={ deleting=null },title={ Text(l("¿Eliminar esta rutina?","Delete this routine?")) },text={ Text(l("El historial de entrenamientos guardados se conserva.","Saved workout history will remain.")) },
        confirmButton={ TextButton(onClick={ vm.deleteRoutine(routine);deleting=null }) { Text(l("Eliminar","Delete")) } },dismissButton={ TextButton(onClick={ deleting=null }) { Text(l("Cancelar","Cancel")) } }) }
}

private data class ExerciseForm(val raw: JsonObject=obj(),val name:String="",val type:String="strength",val sets:String="3",val reps:String="",val duration:String="",val notes:String="",val mode:String="two_hand",val load:String="external")
@Composable fun RoutineEditor(vm:GymViewModel,baseline:WireDocument?,onDone:()->Unit) {
    val l:(String,String)->String=vm::copy
    var name by remember(baseline?.id) { mutableStateOf(baseline?.fields?.string("name").orEmpty()) }
    var rows by remember(baseline?.id) { mutableStateOf(baseline?.fields?.get("exercises").values().map { value ->
        val f=value.fields();ExerciseForm(f,f.string("name"),f.string("type","strength"),f.string("sets","3"),f.string("reps"),f.string("duration"),f.string("notes"),f.string("executionMode","two_hand"),f.string("loadType","external"))
    }.ifEmpty { listOf(ExerciseForm()) }) }
    fun update(index:Int,change:(ExerciseForm)->ExerciseForm) { if(!vm.state.busy)rows=rows.mapIndexed { at,row -> if(at==index) change(row) else row } }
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
        item { OutlinedButton(onClick={ rows=rows+ExerciseForm() },modifier=Modifier.fillMaxWidth(),enabled=rows.size<100&&!vm.state.busy) { Icon(Icons.Default.Add,null);Text(l("Añadir ejercicio","Add exercise")) } }
        item { Button(onClick={ runCatching {
            require(name.trim().isNotEmpty() && rows.all { it.name.trim().isNotEmpty() }) { l("Da un nombre a la rutina y a cada ejercicio","Name the routine and every exercise") }
            val exercises=rows.map { row ->
                var f=row.raw.with("name" to text(row.name.trim()),"type" to text(row.type),"notes" to text(row.notes.trim()),
                    "sets" to (if(row.type=="strength") int(integerInput(row.sets,20).also { require(it>=1) }) else text("")),
                    "reps" to text(if(row.type=="strength") row.reps.trim() else ""),"duration" to text(if(row.type!="strength") row.duration.trim() else ""))
                if(row.type=="strength") f=f.with("executionMode" to text(row.mode),"loadType" to text(row.load)) else f=f.without("executionMode","loadType")
                mapValue(f)
            }
            val now=timestamp(Instant.now());val f=(baseline?.fields ?: obj()).with("name" to text(name.trim()),"exercises" to arrayValue(exercises),"updatedAt" to now)
            vm.saveRoutine(baseline?.id,if(baseline==null) f.with("createdAt" to now) else f,baseline,onDone)
        }.onFailure { vm.message(it.message) } },enabled=!vm.state.busy,modifier=Modifier.fillMaxWidth().height(54.dp)) { Text(l("Guardar rutina","Save routine")) } }
    }
}

@Composable fun SessionScreen(vm:GymViewModel,requestNotifications:()->Unit,requestExact:()->Unit,onDone:()->Unit) {
    val s=vm.state;val l:(String,String)->String=vm::copy;val draft=s.draft
    var restTarget by remember { mutableStateOf<Pair<Int,Int>?>(null) };var cancel by remember { mutableStateOf(false) }
    if(draft==null) { Column(Modifier.padding(20.dp)) { EmptyState(l("No hay entrenamiento activo","No active workout"),l("Elige una rutina para empezar.","Choose a routine to get started."));TextButton(onClick=onDone){Text(l("Volver","Back"))} };return }
    val submitted=draft["submitted"]?.jsonPrimitive?.booleanOrNull==true
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        item { SectionTitle(draft.getValue("routineName").jsonPrimitive.content,if(submitted) l("Guardado localmente · pendiente de verificar en la nube","Saved locally · awaiting cloud verification") else l("El progreso se conserva en este dispositivo","Progress is saved on this device")) }
        if(s.rest!=null) item { RestBanner(vm) }
        if(submitted) item { Panel { Text(l("Este envío conserva su identidad y sus valores originales. Sincroniza para verificar el resultado.","This submission keeps its original identity and values. Sync to verify its outcome."));Button(onClick=vm::refresh){Text(l("Sincronizar","Sync"))} } }
        item { OutlinedTextField(draft["bodyweight"].contentOrNull().orEmpty(),{ value->vm.draftChange { it.with("bodyweight" to str(value)) } },label={ Text(l("Peso corporal, kg (opcional)","Bodyweight, kg (optional)")) },keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth(),enabled=!submitted && !s.busy) }
        itemsIndexed(draft.getValue("exercises").jsonArray) { index,value ->
            val ex=value.jsonObject;val strength=ex["type"].contentOrNull()=="strength"
            Panel {
                Text("${index+1}. ${ex["name"].contentOrNull()}",fontWeight=FontWeight.Bold,fontSize=21.sp)
                val goal=ex["routine"].objectOrEmpty();val notes=goal.string("notes")
                if(notes.isNotBlank()) Text(notes,fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(strength) {
                    Text(l("Objetivo: ${goal.string("sets")} series · ${goal.string("reps")} reps","Goal: ${goal.string("sets")} sets · ${goal.string("reps")} reps"),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Choice(ex["mode"].contentOrNull() ?: "two_hand",modes(l),l("Modo","Mode"),{ vm.exercise(index,"mode",it) },!submitted)
                    Choice(ex["load"].contentOrNull() ?: "external",loads(l),l("Carga","Load"),{ vm.exercise(index,"load",it) },!submitted)
                    TextButton(onClick={ vm.previous(index) },enabled=!submitted && !s.busy) { Text(l("Usar valores anteriores","Use previous values")) }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) { Text("#",Modifier.width(24.dp));Text(l("Carga kg","Load kg"),Modifier.weight(1f),fontSize=11.sp);Text("Reps",Modifier.weight(1f),fontSize=11.sp);Text(l("Descanso","Rest"),Modifier.width(66.dp),fontSize=11.sp) }
                    ex.getValue("sets").jsonArray.forEachIndexed { setIndex,row -> Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("${setIndex+1}",Modifier.width(24.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(row.jsonObject["weight"].contentOrNull().orEmpty(),{ vm.set(index,setIndex,"weight",it) },modifier=Modifier.weight(1f),singleLine=true,enabled=!submitted && !s.busy,
                            keyboardOptions=KeyboardOptions(keyboardType=if(ex["load"].contentOrNull()=="bodyweight") KeyboardType.Text else KeyboardType.Decimal))
                        OutlinedTextField(row.jsonObject["reps"].contentOrNull().orEmpty(),{ vm.set(index,setIndex,"reps",it) },modifier=Modifier.weight(1f),singleLine=true,enabled=!submitted && !s.busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                        TextButton(onClick={ restTarget=index to setIndex },enabled=!submitted && !s.busy,modifier=Modifier.width(66.dp)) { Text(row.jsonObject["rest"].contentOrNull() ?: "00:00",fontSize=11.sp) }
                    } }
                    Row { TextButton(onClick={ vm.addSet(index) },enabled=!submitted && !s.busy && ex.getValue("sets").jsonArray.size<20) { Text(l("+ Serie","+ Set")) }
                        if(ex.getValue("sets").jsonArray.size>1) TextButton(onClick={ vm.removeSet(index,ex.getValue("sets").jsonArray.lastIndex) },enabled=!submitted && !s.busy) { Text(l("Quitar última","Remove last")) } }
                } else {
                    if(goal.string("duration").isNotBlank()) Text(l("Objetivo: ","Goal: ")+goal.string("duration"),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(ex["duration"].contentOrNull().orEmpty(),{ vm.exercise(index,"duration",it) },label={ Text(l("Duración medida en segundos","Measured duration in seconds")) },enabled=!submitted && !s.busy,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
                }
                OutlinedTextField(ex["notes"].contentOrNull().orEmpty(),{ vm.exercise(index,"notes",it) },label={ Text(l("Notas del ejercicio","Exercise notes")) },modifier=Modifier.fillMaxWidth(),enabled=!submitted && !s.busy)
            }
        }
        item { OutlinedTextField(draft["notes"].contentOrNull().orEmpty(),{ value->vm.draftChange { it.with("notes" to str(value)) } },label={ Text(l("Notas del entrenamiento","Workout notes")) },modifier=Modifier.fillMaxWidth(),enabled=!submitted && !s.busy) }
        item { Button(onClick={ vm.saveCapture(onDone) },enabled=!s.busy && !submitted,modifier=Modifier.fillMaxWidth().height(54.dp)) { Text(l("Guardar entrenamiento","Save workout"),fontWeight=FontWeight.Bold) } }
        if(!submitted) item { TextButton(onClick={ cancel=true },modifier=Modifier.fillMaxWidth()) { Text(l("Descartar entrenamiento en curso","Discard current workout"),color=MaterialTheme.colorScheme.error) } }
    }
    if(cancel) AlertDialog(onDismissRequest={ cancel=false },title={ Text(l("¿Descartar el entrenamiento?","Discard this workout?")) },text={ Text(l("Se borrará este borrador local y se cancelará su descanso.","This local draft will be removed and its rest alarm cancelled.")) },
        confirmButton={ TextButton(onClick={ vm.discardDraft();cancel=false;onDone() }) { Text(l("Descartar","Discard")) } },dismissButton={ TextButton(onClick={ cancel=false }) { Text(l("Continuar entrenando","Keep training")) } })
    restTarget?.let { target ->
        var duration by remember(target) { mutableStateOf(vm.app.database.setting(s.account!!.uid,"rest.duration","")) }
        AlertDialog(onDismissRequest={ restTarget=null },title={ Text(l("Descanso entre series","Rest between sets")) },text={ Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(duration,{ duration=it },label={ Text(l("Duración, segundos","Duration, seconds")) },keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
            if(!vm.app.timer.notificationsAllowed()) TextButton(onClick=requestNotifications) { Text(l("Permitir notificaciones","Allow notifications")) }
            if(!vm.app.timer.exactAllowed()) { Text(l("Sin permiso de alarmas exactas el aviso puede retrasarse.","Without exact alarm permission, the alert may be delayed."),fontSize=12.sp);TextButton(onClick=requestExact) { Text(l("Configurar alarmas exactas","Configure exact alarms")) } }
            Text(l("Con alarmas exactas, Android mostrará este descanso como tu próxima alarma.","With exact alarms enabled, Android shows this rest as your next alarm."),fontSize=12.sp)
            Text(l("Se iniciará aquí. Sustituye cualquier descanso activo.","Starts on this device and replaces any active rest."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        } },confirmButton={ TextButton(onClick={ val seconds=duration.toLongOrNull();if(seconds==null || seconds !in 1..86400) vm.message(l("Elige entre 1 y 86400 segundos","Choose between 1 and 86400 seconds")) else { vm.rest(target.first,target.second,seconds);restTarget=null } }) { Text(l("Iniciar descanso","Start rest")) } },dismissButton={ TextButton(onClick={ restTarget=null }) { Text(l("Cancelar","Cancel")) } })
    }
}

@Composable fun RestBanner(vm:GymViewModel) {
    val rest=vm.state.rest ?: return;var elapsed by remember(rest.generation) { mutableLongStateOf(vm.app.timer.elapsed(rest)) };var remaining by remember(rest.generation) { mutableLongStateOf(vm.app.timer.remaining(rest)) }
    LaunchedEffect(rest) { while(true) { elapsed=vm.app.timer.elapsed(rest);remaining=vm.app.timer.remaining(rest);delay(500) } }
    Panel { Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(if(remaining==0L) vm.copy("Descanso cumplido","Rest complete") else vm.copy("Descanso en curso","Rest in progress"),color=MaterialTheme.colorScheme.primary)
            Text(elapsedText((remaining+999)/1000),fontSize=36.sp,fontWeight=FontWeight.Bold)
            Text(vm.copy("Medido: ","Measured: ")+elapsedText(elapsed/1000),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        if(rest.running && !rest.notified && !rest.scheduled) Text(vm.copy("Aviso sin confirmar","Alert not confirmed"),fontSize=10.sp)
        IconButton(onClick={ if(rest.running) vm.pauseRest() else vm.resumeRest() }) { Icon(if(rest.running) Icons.Default.Pause else Icons.Default.PlayArrow,vm.copy("Pausar o reanudar","Pause or resume")) }
        IconButton(onClick=vm::cancelRest) { Icon(Icons.Default.Close,vm.copy("Cancelar descanso","Cancel rest")) }
    } }
}
