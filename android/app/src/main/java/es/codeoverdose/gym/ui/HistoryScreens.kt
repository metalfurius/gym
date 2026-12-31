package es.codeoverdose.gym.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.codeoverdose.gym.GymViewModel
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import kotlinx.serialization.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable fun HistoryScreen(vm:GymViewModel,onEdit:(WireDocument)->Unit) {
    val s=vm.state;val l:(String,String)->String=vm::copy
    var search by rememberSaveable { mutableStateOf("") };var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var calendar by rememberSaveable { mutableStateOf(false) };var month by remember { mutableStateOf(YearMonth.now()) };var day by remember { mutableStateOf<LocalDate?>(null) }
    var deleting by remember { mutableStateOf<WireDocument?>(null) }
    val filtered=s.sessions.filter { it.fields.string("nombreEntrenamiento").contains(search,ignoreCase=true) && (day==null || sessionDate(it)==day) }
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { SectionTitle(l("Tu constancia, guardada","Your consistency, saved"),l("${s.confirmed.size} entrenamientos confirmados","${s.confirmed.size} confirmed workouts")) }
        item { OutlinedTextField(search,{ search=it },label={ Text(l("Buscar entrenamiento","Search workouts")) },leadingIcon={Icon(Icons.Default.Search,null)},modifier=Modifier.fillMaxWidth(),singleLine=true) }
        item { Row(verticalAlignment=Alignment.CenterVertically) { FilterChip(selected=calendar,onClick={calendar=!calendar},label={Text(l("Calendario","Calendar"))});if(day!=null) TextButton(onClick={day=null}){Text(l("Ver todos","Show all"))} } }
        if(calendar) item { ActivityCalendar(s.confirmed,month,s.language,day,onMonth={month=it;day=null},onDay={day=if(day==it)null else it}) }
        item { SyncNotice(vm) }
        if(filtered.isEmpty()) item { EmptyState(l("Sin entrenamientos aquí","No workouts here yet"),l("Tus entrenamientos guardados aparecerán aquí.","Your saved workouts will appear here.")) }
        items(filtered,key={it.id}) { document ->
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                SessionSummary(document,s.language,s.pending.any{it.entity==document.id},onClick={expanded=if(expanded==document.id)null else document.id})
                if(expanded==document.id) Panel {
                    val date=sessionInstant(document)?.atZone(ZoneId.systemDefault())
                    Text(date?.format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm",Locale.forLanguageTag(s.language))) ?: "—",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    document.fields["pesoUsuario"].scalar()?.let { Text(l("Peso corporal: $it kg","Bodyweight: $it kg")) }
                    if(document.fields.string("notas").isNotBlank()) Text(document.fields.string("notas"))
                    document.fields["ejercicios"].values().forEach { value -> val ex=value.fields()
                        HorizontalDivider();Text(ex.string("nombreEjercicio",ex.string("name")),fontWeight=FontWeight.Bold)
                        if(ex.string("notasEjercicio").isNotBlank()) Text(ex.string("notasEjercicio"))
                        ex["duracionRegistradaSegundos"].scalar()?.let { Text("$it "+l("segundos medidos","measured seconds")) }
                        ex["sets"].values().forEachIndexed { index,set -> val f=set.fields()
                            Text("${index+1}  ·  ${f["peso"].scalar() ?: f["weight"].scalar() ?: "—"} kg  ×  ${f["reps"].scalar() ?: f["repeticiones"].scalar() ?: "—"}  ·  ${f.string("tiempoDescanso","00:00")}",fontSize=13.sp)
                        }
                    }
                    Row { TextButton(onClick={onEdit(document)},enabled=document.updateTime!=null && !s.busy) { Icon(Icons.Default.Edit,null);Text(l("Corregir","Edit")) }
                        TextButton(onClick={deleting=document},enabled=!s.busy) { Icon(Icons.Default.Delete,null);Text(l("Eliminar","Delete")) } }
                }
            }
        }
    }
    deleting?.let { document -> AlertDialog(onDismissRequest={deleting=null},title={Text(l("¿Eliminar el entrenamiento?","Delete this workout?"))},text={Text(l("Se sincronizará también con la web. El historial restante se conserva.","This deletion also syncs to the web. Other workouts will remain."))},
        confirmButton={TextButton(onClick={vm.deleteSession(document);deleting=null}){Text(l("Eliminar","Delete"))}},dismissButton={TextButton(onClick={deleting=null}){Text(l("Cancelar","Cancel"))}}) }
}

@Composable private fun ActivityCalendar(sessions:List<WireDocument>,month:YearMonth,language:String,selected:LocalDate?,onMonth:(YearMonth)->Unit,onDay:(LocalDate)->Unit) {
    val counts=sessions.groupingBy { sessionDate(it) }.eachCount()
    Panel {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={onMonth(month.minusMonths(1))}){Icon(Icons.Default.ChevronLeft,if(language=="es")"Mes anterior" else "Previous month")}
            Text(month.atDay(1).format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.forLanguageTag(language))),Modifier.weight(1f),fontWeight=FontWeight.Bold)
            IconButton(onClick={onMonth(month.plusMonths(1))}){Icon(Icons.Default.ChevronRight,if(language=="es")"Mes siguiente" else "Next month")}
        }
        Row { (if(language=="es") listOf("L","M","X","J","V","S","D") else listOf("M","T","W","T","F","S","S")).forEach { Text(it,modifier=Modifier.weight(1f),textAlign=androidx.compose.ui.text.style.TextAlign.Center,fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
        val start=month.atDay(1).dayOfWeek.value-1;val cells=((start+month.lengthOfMonth()+6)/7)*7
        (0 until cells step 7).forEach { week -> Row {
            (week until week+7).forEach { cell -> val number=cell-start+1
                Box(Modifier.weight(1f).aspectRatio(1f),contentAlignment=Alignment.Center) {
                    if(number in 1..month.lengthOfMonth()) { val date=month.atDay(number);val count=counts[date] ?: 0
                        Surface(onClick={onDay(date)},shape=RoundedCornerShape(10.dp),color=if(selected==date)MaterialTheme.colorScheme.primary else if(count>0)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                            Column(Modifier.fillMaxSize().padding(2.dp).semantics { contentDescription="$date: $count "+if(language=="es")"entrenamientos" else "workouts" },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                                Text("$number",fontSize=12.sp);if(count>0)Text("$count",fontSize=9.sp)
                            }
                        }
                    }
                }
            }
        } }
    }
}

@Composable fun SessionEditor(vm:GymViewModel,document:WireDocument,onClose:()->Unit) {
    val l:(String,String)->String=vm::copy;var changes by vm.editors.changes
    fun change(field:String,original:String,value:String,exercise:Int?=null,set:Int?=null) {
        val key="$field:$exercise:$set"
        changes=changes.toMutableMap().apply {
            if(value==original)remove(key) else put(key,JsonObject(buildMap {
                put("field",str(field));put("value",str(value));exercise?.let{put("exerciseIndex",JsonPrimitive(it))};set?.let{put("setIndex",JsonPrimitive(it))}
            }))
        }
    }
    @Composable fun field(title:String,key:String,original:String,exercise:Int?=null,set:Int?=null,numeric:Boolean=false) {
        val value=changes["$key:$exercise:$set"]?.get("value").contentOrNull() ?: original
        OutlinedTextField(value,{change(key,original,it,exercise,set)},enabled=!vm.state.busy,label={Text(title)},modifier=Modifier.fillMaxWidth(),keyboardOptions=KeyboardOptions(keyboardType=if(numeric)KeyboardType.Text else KeyboardType.Text))
    }
    // A touch outside never discards typed corrections; Cancel still does.
    AlertDialog(onDismissRequest={if(changes.isEmpty())onClose()},title={Text(l("Corregir entrenamiento","Edit saved workout"))},text={Column(Modifier.heightIn(max=520.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(l("La fecha, identidad y rutina originales se conservan.","Original date, identity and routine are preserved."),fontSize=12.sp)
        field(l("Nombre","Name"),"label",document.fields.string("nombreEntrenamiento"))
        field(l("Notas","Notes"),"notes",document.fields.string("notas"))
        document.fields["ejercicios"].values().forEachIndexed { index,value -> val ex=value.fields()
            Text(ex.string("nombreEjercicio"),fontWeight=FontWeight.Bold)
            field(l("Notas del ejercicio","Exercise notes"),"exerciseNotes",ex.string("notasEjercicio"),index)
            if(ex.string("tipoEjercicio")=="cardio" || ex["duracionRegistradaSegundos"]!=null)field(l("Segundos medidos","Measured seconds"),"recordedDurationSeconds",ex["duracionRegistradaSegundos"].scalar().orEmpty(),index,numeric=true)
            ex["sets"].values().forEachIndexed { setIndex,set -> val f=set.fields()
                field(l("Serie ${setIndex+1} · Carga kg","Set ${setIndex+1} · Load kg"),"weight",f["peso"].scalar() ?: f["weight"].scalar().orEmpty(),index,setIndex,true)
                field(l("Serie ${setIndex+1} · Repeticiones","Set ${setIndex+1} · Reps"),"reps",f["reps"].scalar() ?: f["repeticiones"].scalar().orEmpty(),index,setIndex,true)
            }
        }
    }},confirmButton={TextButton(enabled=changes.isNotEmpty()&&!vm.state.busy,onClick={vm.editSession(document,JsonArray(changes.values.toList()),onClose)}){Text(l("Guardar cambios","Save changes"))}},dismissButton={TextButton(onClick=onClose){Text(l("Cancelar","Cancel"))}})
}

@Composable fun ProgressScreen(vm:GymViewModel) {
    val s=vm.state;val l:(String,String)->String=vm::copy
    val exercises=s.confirmed.flatMap{it.fields["ejercicios"].values().map{e->e.fields()}}.filter{it.string("tipoEjercicio")=="strength"}.distinctBy{WorkoutMetrics.exerciseKey(it)}
    var selected by rememberSaveable{mutableStateOf("")};var period by rememberSaveable{mutableStateOf("all")};var metric by rememberSaveable{mutableStateOf("weight")}
    val key=selected.takeIf{value->exercises.any{WorkoutMetrics.exerciseKey(it)==value}} ?: exercises.firstOrNull()?.let{WorkoutMetrics.exerciseKey(it)}.orEmpty()
    val start=when(period){"3m"->LocalDate.now().minusMonths(3);"6m"->LocalDate.now().minusMonths(6);"1y"->LocalDate.now().minusYears(1);else->LocalDate.of(1970,1,1)}
    val points=WorkoutMetrics.progress(s.confirmed,key).filter{it.instant.atZone(ZoneId.systemDefault()).toLocalDate()>=start}
    fun value(point:WorkoutMetrics.ProgressPoint):Double?=when(metric){"volume"->point.volume;"reps"->point.reps?.toDouble();else->point.maxLoad}
    LazyColumn(contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        item{SectionTitle(l("Tu evolución","Your progress"),l("Basado en entrenamientos confirmados","Based on confirmed workouts"))}
        item{SyncNotice(vm)}
        if(exercises.isEmpty())item{EmptyState(l("Cada serie construye tu progreso","Every set builds progress"),l("Guarda un entrenamiento de fuerza para ver tu evolución.","Save a strength workout to see your progress."))}
        else {
            item{Choice(key,exercises.map{WorkoutMetrics.exerciseKey(it) to (it.string("nombreEjercicio")+" · "+it.string("modoEjecucion","two_hand").let{mode->modes(l).firstOrNull{known->known.first==mode}?.second ?: mode}+
                " · "+loadType(it).let{load->loads(l).firstOrNull{known->known.first==load}?.second ?: load})},l("Ejercicio","Exercise"),{selected=it})}
            item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Choice(period,listOf("all" to l("Todo","All"),"3m" to "3m","6m" to "6m","1y" to "1y"),l("Período","Period"),{period=it});Choice(metric,listOf("weight" to l("Carga","Load"),"volume" to l("Volumen","Volume"),"reps" to "Reps"),l("Métrica","Metric"),{metric=it})}}
            item{Panel{
                val values=points.mapNotNull(::value)
                Text(l("MEJOR REGISTRO","BEST RECORD"),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(values.maxOrNull()?.let{String.format(Locale.ROOT,"%.1f",it)} ?: "—",fontSize=36.sp,fontWeight=FontWeight.Bold)
                Text(l("${points.size} entrenamientos en este período","${points.size} workouts in this period"),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                val color=MaterialTheme.colorScheme.primary;val grid=MaterialTheme.colorScheme.outline
                val data=points.mapNotNull(::value)
                if(data.size>=2)Canvas(Modifier.fillMaxWidth().height(170.dp).padding(vertical=12.dp).semantics{contentDescription=l("Gráfico de evolución; datos completos debajo","Progress chart; full data table follows")}){
                    val low=minOf(0.0,data.min());val high=maxOf(low+1,data.max());val span=high-low
                    repeat(4){i->val y=size.height*i/3;drawLine(grid.copy(alpha=.4f),Offset(0f,y),Offset(size.width,y),1f)}
                    val path=Path();data.forEachIndexed{index,v->val x=size.width*index/(data.size-1);val y=size.height*((high-v)/span).toFloat();if(index==0)path.moveTo(x,y)else path.lineTo(x,y);drawCircle(color,4.dp.toPx(),Offset(x,y))};drawPath(path,color,style=Stroke(3.dp.toPx(),cap=StrokeCap.Round))
                }else Text(l("Registra dos sesiones para dibujar una tendencia.","Log two sessions to draw a trend."),color=MaterialTheme.colorScheme.onSurfaceVariant)
            }}
            item{SectionTitle(l("Datos del gráfico","Chart data"))}
            items(points,key={it.sessionId}){point->Panel{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(point.instant.atZone(ZoneId.systemDefault()).toLocalDate().toString());Text(value(point)?.let{String.format(Locale.ROOT,"%.1f",it)} ?: "—",fontWeight=FontWeight.Bold)}}}
        }
    }
}
