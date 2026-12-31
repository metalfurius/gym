package es.codeoverdose.gym.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.codeoverdose.gym.*
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun pendingChangeTitle(kind:String,l:(String,String)->String):String=when(kind) {
    "session.create"->l("Entrenamiento nuevo","New workout")
    "session.edit"->l("Corrección de un entrenamiento","Workout correction")
    "session.delete"->l("Entrenamiento eliminado","Deleted workout")
    "routine.save"->l("Rutina guardada","Saved routine")
    "routine.delete"->l("Rutina eliminada","Deleted routine")
    "target.change"->l("Objetivo semanal","Weekly target")
    else->l("Otro cambio","Other change")
}

internal fun changedFieldTitle(field:String?,l:(String,String)->String):String=when(field) {
    "label"->l("Nombre","Name")
    "notes"->l("Notas","Notes")
    "exerciseNotes"->l("Notas del ejercicio","Exercise notes")
    "recordedDurationSeconds"->l("Segundos medidos","Measured seconds")
    "weight"->l("Carga, kg","Load, kg")
    "reps"->l("Repeticiones","Repetitions")
    else->l("Otro dato","Other value")
}

@Composable fun SettingsScreen(vm:GymViewModel,requestNotifications:()->Unit,requestExact:()->Unit,exportFile:(String,String)->Unit) {
    val s=vm.state;val l:(String,String)->String=vm::copy
    val weekly=WorkoutMetrics.weekly(s.confirmed,s.preferences)
    var target by remember(weekly.current.target){mutableIntStateOf(weekly.current.target)}
    var notifications by remember{mutableStateOf(vm.app.timer.notificationsAllowed())};var exact by remember{mutableStateOf(vm.app.timer.exactAllowed())}
    var logout by remember{mutableStateOf(false)}
    var editRestDefault by remember(s.account?.uid,s.ownerGeneration){mutableStateOf(false)}
    LaunchedEffect(Unit){while(true){notifications=vm.app.timer.notificationsAllowed();exact=vm.app.timer.exactAllowed();delay(1000)}}
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        item{SectionTitle(l("A tu manera","Make it yours"),s.account?.email)}
        item{Panel{
            Text(l("Preferencias del dispositivo","Device preferences"),fontWeight=FontWeight.Bold)
            Choice(s.language,listOf("es" to "Español","en" to "English"),l("Idioma","Language"),vm::language)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(l("Tema oscuro","Dark theme"),Modifier.weight(1f));Switch(checked=s.dark,onCheckedChange=vm::dark)}
        }}
        item{Panel{
            Text(l("Objetivo semanal de la cuenta","Account weekly target"),fontWeight=FontWeight.Bold)
            Text(l("Cuenta entrenamientos guardados, también si haces varios el mismo día.","Counts saved workouts, including several on the same day."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment=Alignment.CenterVertically){OutlinedButton(onClick={target--},enabled=target>1){Text("−")};Text("$target",fontSize=28.sp,modifier=Modifier.padding(horizontal=24.dp));OutlinedButton(onClick={target++},enabled=target<7){Text("+")}}
            Button(onClick={vm.target(target)},enabled=!s.busy){Text(l("Guardar objetivo","Save target"))}
            Text(l("Se sincroniza con la web y conserva los resultados históricos.","Syncs to the web and preserves historical outcomes."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}
        item{Panel{
            Text(l("Descanso predeterminado","Default rest"),fontWeight=FontWeight.Bold)
            Text(s.restDefaultDuration?.let{elapsedText(it)} ?: l("Sin configurar","Not configured"),style=cronoDigits(28))
            Text(l("Para esta cuenta en este dispositivo. Se usa al iniciar cada descanso; no cambia el que esté en curso.","For this account on this device. Used when starting each rest; does not change an active rest."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick={editRestDefault=true},enabled=!s.busy && s.ownerGeneration!=null,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(l("Editar predeterminado","Edit default"))}
        }}
        item{Panel{
            Text(l("Avisos de descanso","Rest alerts"),fontWeight=FontWeight.Bold)
            Text(l("Notificaciones: ","Notifications: ")+if(notifications)l("permitidas","allowed")else l("no permitidas","not allowed"))
            if(!notifications)OutlinedButton(onClick=requestNotifications){Text(l("Permitir notificaciones","Allow notifications"))}
            Text(l("Alarmas exactas: ","Exact alarms: ")+if(exact)l("permitidas","allowed")else l("no permitidas · pueden retrasarse","not allowed · alerts may be delayed"))
            if(!exact)OutlinedButton(onClick=requestExact){Text(l("Configurar alarmas","Configure alarms"))}
            Text(l("El sonido, la vibración y No molestar siguen los ajustes de Android. El temporizador permanece en este dispositivo.","Sound, vibration and Do Not Disturb follow Android settings. The timer stays on this device."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }}
        item{Panel{
            Text(l("Copia de tu historial","Workout history backup"),fontWeight=FontWeight.Bold)
            Text(l("Exporta sesiones, rutinas y preferencias guardadas. La restauración del historial no está implementada.","Export saved sessions, routines and preferences. History restoration is not implemented."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick={vm.exportBackup(true){data->exportFile("gym-history-backup.json",data)}},enabled=!s.busy){Text(l("Exportar desde la nube","Export from cloud"))}
            OutlinedButton(onClick={vm.exportBackup(false){data->exportFile("gym-history-local.json",data)}},enabled=!s.busy){Text(l("Exportar datos locales (incompletos)","Export local data (incomplete)"))}
        }}
        item{SectionTitle(l("Sincronización","Synchronization"))}
        item{Panel{
            Text(l("${s.pending.size} cambios pendientes","${s.pending.size} changes pending"),fontWeight=FontWeight.Bold)
            Text(if(s.observed>0)l("Última observación: ","Last observation: ")+Instant.ofEpochMilli(s.observed).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))else l("Todavía no hay una carga verificada","No verified load yet"),fontSize=12.sp)
            Text(l("Los entrenamientos guardados se comparten cuando el servidor confirma su sincronización. Los borradores no pasan al PC.","Saved workouts are shared once the server confirms synchronization. Drafts do not move to the PC."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Button(onClick=vm::refresh){Text(l("Sincronizar","Sync"))};OutlinedButton(onClick=vm::retry){Text(l("Reintentar","Retry"))}}
        }}
        s.pending.forEach{op->item(key=op.id){Panel{
            Text(pendingChangeTitle(op.kind,l),fontWeight=FontWeight.Bold);Text(op.error ?: l("Conservado para sincronizar","Retained for synchronization"),fontSize=12.sp)
            if(op.kind=="session.edit")op.payload["changes"]?.jsonArray?.take(12)?.forEach{change->Text("${changedFieldTitle(change.jsonObject["field"].contentOrNull(),l)}: ${change.jsonObject["value"].contentOrNull()}",fontSize=12.sp)}
            if(op.status in listOf("conflict","dependency"))TextButton(onClick={vm.discardOperation(op.id)}){Text(l("Descartar este intento y conservar la nube","Discard this attempt and keep cloud data"))}
        }}}
        item{Text("Gym Android · ${BuildConfig.VERSION_NAME}",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        item{OutlinedButton(onClick={logout=true},modifier=Modifier.fillMaxWidth()){Text(l("Cerrar sesión","Sign out"))}}
    }
    if(editRestDefault)RestDurationDialog(l,RestDurationMode.DEFAULT,s.restDefaultDuration,requestNotifications,requestExact,notifications,exact,
        onDismiss={editRestDefault=false},onConfirm={duration->
            val owner=s.account?.uid;val generation=s.ownerGeneration
            val changed=owner!=null && generation!=null && vm.restDefault(owner,generation,duration)
            if(changed)editRestDefault=false
            changed
        })
    if(logout)AlertDialog(onDismissRequest={logout=false},title={Text(l("¿Cerrar sesión?","Sign out?"))},text={Text(l("El borrador activo y el descanso se cierran. Los envíos pendientes se conservan para esta cuenta y no se envían bajo otra.","The active draft and rest are cleared. Pending submissions remain owned by this account and cannot be sent under another account."))},confirmButton={TextButton(onClick={vm.logout();logout=false}){Text(l("Cerrar sesión","Sign out"))}},dismissButton={TextButton(onClick={logout=false}){Text(l("Cancelar","Cancel"))}})
}
