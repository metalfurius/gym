package es.codeoverdose.gym.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.codeoverdose.gym.GymState
import es.codeoverdose.gym.data.PendingOperation
import es.codeoverdose.gym.data.contentOrNull
import es.codeoverdose.gym.domain.WorkoutMetrics
import es.codeoverdose.gym.domain.sessionDate
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Home is a read-only presentation of the existing state and actions.
 * No timer, queue, navigation, authentication or snackbar policy lives here. */
@Composable internal fun CronoHomeContent(
    state:GymState,onStart:()->Unit,onQuick:()->Unit,onHistory:()->Unit,today:LocalDate=LocalDate.now()
) {
    val l:(String,String)->String={es,en->if(state.language=="es")es else en}
    val stats=WorkoutMetrics.weekly(state.confirmed,state.preferences,today)
    val month=state.confirmed.count { sessionDate(it)?.let { date -> YearMonth.from(date)==YearMonth.from(today) && date<=today }==true }
    val draftName=state.draft?.get("routineName").contentOrNull()
    val sync=homeSyncPresentation(state.pending,state.complete,state.language)
    val training=homeTrainingLabels(state.draft!=null,state.draft?.get("submitted").contentOrNull()=="true",state.language)
    LazyColumn(modifier=Modifier.fillMaxSize().testTag("home-content"),
        contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=20.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM",Locale.forLanguageTag(state.language))).replaceFirstChar { it.titlecase() },
            color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=13.sp,lineHeight=18.sp) }
        item {
            Surface(modifier=Modifier.fillMaxWidth().testTag("home-training-hero"),
                color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(training.first,
                        fontSize=11.sp,lineHeight=16.sp,fontWeight=FontWeight.Medium,letterSpacing=.6.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick=onStart,modifier=Modifier.fillMaxWidth().heightIn(min=64.dp).testTag("home-training-action"),
                        shape=RoundedCornerShape(14.dp),contentPadding=PaddingValues(horizontal=16.dp,vertical=14.dp)) {
                        Text(training.second,
                            modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                        Spacer(Modifier.width(8.dp));Icon(Icons.Default.PlayArrow,null)
                    }
                    // Action + persistent status come before the unbounded real
                    // name. Long names wrap in the same hero without moving a
                    // critical action/status down or silently truncating data.
                    if(sync!=null) HomeSyncNotice(sync)
                    if(!draftName.isNullOrBlank()) {
                        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                        Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text(l("Rutina","Routine"),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(draftName,modifier=Modifier.testTag("home-routine-name"),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text(l("TU SEMANA","YOUR WEEK"),letterSpacing=1.2.sp,fontSize=11.sp,fontWeight=FontWeight.Medium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${stats.current.count.toString().padStart(2,'0')} / ${stats.current.target.toString().padStart(2,'0')}",
                    style=cronoDigits(32),color=MaterialTheme.colorScheme.onSurface)
                Text(if(stats.current.count==1)l("entrenamiento guardado","saved workout") else l("entrenamientos guardados","saved workouts"),
                    style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                HomeWeeklyProgress(stats.current.count,stats.current.target,l("Progreso semanal","Weekly progress"))
                Text(homeWeekSummary(stats.current.count,stats.current.met,state.language),fontSize=12.sp,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { HomeSecondaryMetrics(l("Este mes","This month"),"$month",l("Racha semanal","Weekly streak"),"${stats.currentStreak}") }
        item { OutlinedButton(onClick=onQuick,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(12.dp)) {
            Icon(Icons.Default.Add,null);Text(l("Registro rápido","Quick Log"),Modifier.padding(start=8.dp))
        } }
        item { SectionTitle(l("Últimos entrenamientos","Recent workouts"),action={ TextButton(onClick=onHistory) { Text(l("Ver todos","See all")) } }) }
        if(state.sessions.isEmpty())item { EmptyState(l("Tu próximo paso empieza aquí","Your next step starts here"),l("Elige una rutina o añade un registro rápido.","Choose a routine or add a quick log.")) }
        items(state.sessions.take(3),key={it.id}) { session -> SessionSummary(session,state.language,state.pending.any{it.entity==session.id},onClick=onHistory) }
    }
}

/** Heading and action of the one training button. A saved workout that still
 * waits for its cloud verification is not shown as one in progress. */
internal fun homeTrainingLabels(hasDraft:Boolean,submitted:Boolean,language:String):Pair<String,String> {
    val l:(String,String)->String={es,en->if(language=="es")es else en}
    return when {
        !hasDraft->l("TU ENTRENAMIENTO","YOUR WORKOUT") to l("Empezar entrenamiento","Start workout")
        submitted->l("ENTRENAMIENTO GUARDADO","WORKOUT SAVED") to l("Ver entrenamiento guardado","View saved workout")
        else->l("ENTRENAMIENTO EN CURSO","WORKOUT IN PROGRESS") to l("Continuar entrenamiento","Resume workout")
    }
}

internal data class HomeSyncPresentation(val text:String,val requiresAttention:Boolean,val incompleteHistory:String?)

/** Existing statuses only. Never infer connectivity or acknowledge an operation. */
internal fun homeSyncPresentation(pending:List<PendingOperation>,complete:Boolean,language:String):HomeSyncPresentation? {
    val l:(String,String)->String={es,en->if(language=="es")es else en}
    if(pending.isEmpty() && complete)return null
    val attention=pending.any{it.status in listOf("conflict","dependency","blocked")}
    val text=when {
        attention && pending.size==1->l("1 cambio local · revisa la sincronización en Ajustes","1 local change · review sync in Settings")
        attention->l("${pending.size} cambios locales · revisa la sincronización en Ajustes","${pending.size} local changes · review sync in Settings")
        pending.size==1->l("1 cambio local · sincronización pendiente","1 local change · awaiting sync")
        pending.isNotEmpty()->l("${pending.size} cambios locales · sincronización pendiente","${pending.size} local changes · awaiting sync")
        else->l("Mostrando los datos disponibles en este dispositivo","Showing data available on this device")
    }
    // A pending queue is not proof that the cached confirmed history is
    // complete, nor does a complete observation prove current server freshness.
    return HomeSyncPresentation(text,attention,if(complete)null else l("Historial incompleto","Incomplete history"))
}

@Composable private fun HomeSyncNotice(notice:HomeSyncPresentation) {
    Surface(modifier=Modifier.fillMaxWidth().testTag("home-sync-notice"),color=MaterialTheme.colorScheme.surfaceVariant,
        border=if(notice.requiresAttention)BorderStroke(1.dp,MaterialTheme.colorScheme.error) else null,shape=RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(horizontal=10.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Icon(if(notice.requiresAttention)Icons.Default.Info else Icons.Default.CloudQueue,null,Modifier.size(18.dp),
                tint=if(notice.requiresAttention)MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                Text(notice.text,fontSize=12.sp,lineHeight=16.sp,color=MaterialTheme.colorScheme.onSurface)
                notice.incompleteHistory?.let {
                    Text(it,fontSize=12.sp,lineHeight=16.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** A complete cached observation may still be stale after a failed refresh.
 * Both empty cases describe only the actual confirmed data available locally. */
internal fun homeWeekSummary(count:Int,met:Boolean,language:String):String {
    val l:(String,String)->String={es,en->if(language=="es")es else en}
    return when {
        met->l("Objetivo alcanzado. Sigue a tu ritmo.","Target reached. Keep your own pace.")
        count==0->l("Ningún entrenamiento confirmado en los datos disponibles esta semana.","No confirmed workouts in the available data this week.")
        else->l("Cada entrenamiento suma.","Every workout adds up.")
    }
}

internal fun homeWeeklyProgress(count:Int,target:Int):Float =
    if(target<=0)0f else (count.toDouble()/target.toDouble()).coerceIn(0.0,1.0).toFloat()

/** No stock stop-dot and no zero-width rounded stroke: zero is only track.
 * Real-state changes are immediate, including when system motion is disabled. */
@Composable internal fun HomeWeeklyProgress(count:Int,target:Int,label:String) {
    val fraction=homeWeeklyProgress(count,target)
    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant).progressSemantics(fraction)
        .semantics{contentDescription=label}.testTag("home-week-progress")) {
        if(fraction>0f)Box(Modifier.fillMaxWidth(fraction).fillMaxHeight()
            .background(MaterialTheme.colorScheme.primary).testTag("home-week-progress-fill"))
    }
}

@Composable private fun HomeSecondaryMetrics(monthLabel:String,monthValue:String,streakLabel:String,streakValue:String) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("home-secondary-metrics")) {
        val stacked=maxWidth<340.dp || LocalDensity.current.fontScale>1.3f
        if(stacked)Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            HomeMetricRow(monthLabel,monthValue)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            HomeMetricRow(streakLabel,streakValue)
        } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(20.dp)) {
            HomeMetric(Modifier.weight(1f),monthLabel,monthValue)
            HomeMetric(Modifier.weight(1f),streakLabel,streakValue)
        }
    }
}
@Composable private fun HomeMetric(modifier:Modifier,label:String,value:String) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,style=cronoDigits(22),color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable private fun HomeMetricRow(label:String,value:String) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label,modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value,style=cronoDigits(22),color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
