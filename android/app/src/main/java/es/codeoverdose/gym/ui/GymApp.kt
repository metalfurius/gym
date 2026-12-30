package es.codeoverdose.gym.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.codeoverdose.gym.*
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun GymApp(vm: GymViewModel,requestedCapture: String?,requestedEvent: Long,requestNotifications: ()->Unit,requestExact: ()->Unit,
    exportFile: (String,String)->Unit,importRoutines: ()->Unit) {
    val state=vm.state;var screen by vm.editors.screen;var quick by vm.editors.quickVisible
    var selected by vm.editors.selection;var editor by vm.editors.sessionVisible
    val l: (String,String)->String = vm::copy
    val snackbar=remember { SnackbarHostState() }
    LaunchedEffect(state.account?.uid) { if(vm.editors.owner!=state.account?.uid) {
        screen="home";vm.editors.clear();quick=false;vm.editors.owner=state.account?.uid
    } }
    LaunchedEffect(requestedEvent,state.account?.uid,state.draft?.get("captureId")) {
        if(requestedCapture!=null && requestedCapture==state.draft?.get("captureId").contentOrNull() && vm.handledRestEvent!=requestedEvent) {
            screen="session";vm.handledRestEvent=requestedEvent
        }
    }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it);vm.message(null) } }
    MaterialTheme(colorScheme=if(state.dark) CronoDark else CronoLight,shapes=Shapes(medium=RoundedCornerShape(12.dp),large=RoundedCornerShape(18.dp))) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            if(state.account==null) {
                Box { LoginScreen(vm);SnackbarHost(snackbar,Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) }
            } else {
                val tabs=listOf("home","routines","history","progress","settings")
                val labels=listOf(l("Hoy","Today"),l("Rutinas","Routines"),l("Historial","History"),l("Progreso","Progress"),l("Ajustes","Settings"))
                val icons=listOf(Icons.Default.Home,Icons.Default.FitnessCenter,Icons.Default.DateRange,Icons.Default.Insights,Icons.Default.Settings)
                BackHandler(screen !in tabs) { screen=if(screen=="routine-edit") "routines" else "home" }
                Scaffold(containerColor=MaterialTheme.colorScheme.background,snackbarHost={ SnackbarHost(snackbar) },
                    topBar={ TopAppBar(title={ Text(if(screen=="session") l("Entrenamiento","Workout") else if(screen=="routine-edit") l("Editar rutina","Edit routine") else "Gym",style=if(screen in tabs)MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) },
                        expandedHeight=if(LocalDensity.current.fontScale>1.5f) maxOf(56.dp,with(LocalDensity.current){(48.sp).toDp()}+12.dp) else 56.dp,
                        navigationIcon={ if(screen !in tabs) IconButton(onClick={ screen="home" },modifier=Modifier.size(48.dp).semantics{contentDescription=l("Volver","Back")}) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack,null,Modifier.size(24.dp))
                        } },
                        actions={ if(state.syncing) CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp) else IconButton(onClick=vm::refresh) { Icon(Icons.Default.Sync,l("Sincronizar","Sync")) };Spacer(Modifier.width(8.dp)) },
                        colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background)) },
                    bottomBar={ if(screen in tabs) GymNavigationBar(labels) { index ->
                        val tab=tabs[index]
                        NavigationBarItem(selected=screen==tab,onClick={ screen=tab },icon={ Icon(icons[index],labels[index]) },
                            colors=NavigationBarItemDefaults.colors(selectedIconColor=MaterialTheme.colorScheme.primary,
                                selectedTextColor=MaterialTheme.colorScheme.primary,indicatorColor=Color.Transparent,
                                unselectedIconColor=MaterialTheme.colorScheme.onSurfaceVariant,unselectedTextColor=MaterialTheme.colorScheme.onSurfaceVariant),
                            label={ Text(labels[index],Modifier.fillMaxWidth(),style=MaterialTheme.typography.labelMedium.copy(fontSize=10.sp,textAlign=TextAlign.Center,
                                textDecoration=if(screen==tab)TextDecoration.Underline else TextDecoration.None)) })
                    } }) { padding ->
                    // Scaffold has physically applied its safe content
                    // padding. Only the workout consumes it before the
                    // scrolling slot handles the remaining actual IME.
                    val workoutInsets=if(screen=="session")Modifier.consumeWindowInsets(padding)else Modifier
                    Box(Modifier.padding(padding).then(workoutInsets).fillMaxSize()) {
                        when(screen) {
                            "home" -> HomeScreen(vm,onStart={ screen=if(state.draft!=null) "session" else "routines" },onQuick={ quick=true },onHistory={ screen="history" })
                            "routines" -> RoutinesScreen(vm,onStart={ routine -> if(state.draft==null) vm.start(routine);screen="session" },onEdit={ vm.editors.routine(it);screen="routine-edit" },onAdd={ vm.editors.routine(null);screen="routine-edit" },exportFile=exportFile,importRoutines=importRoutines)
                            "routine-edit" -> RoutineEditor(vm,selected,onDone={ screen="routines" })
                            "session" -> SessionScreen(vm,requestNotifications,requestExact,onDone={ screen="home" })
                            "history" -> HistoryScreen(vm,onEdit=vm.editors::session)
                            "progress" -> ProgressScreen(vm)
                            "settings" -> SettingsScreen(vm,requestNotifications,requestExact,exportFile)
                        }
                        if(state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                    }
                }
                if(quick) QuickDialog(vm,onClose={ quick=false })
                if(editor && selected!=null) SessionEditor(vm,selected!!,onClose={ editor=false })
                vm.routineImportPreview?.let { preview -> AlertDialog(onDismissRequest=vm::cancelImport,title={Text(l("Importar rutinas","Import routines"))},
                    text={Text(l("Se crearán ${preview.getValue("routines").jsonArray.size} copias nuevas. Volver a importar el mismo archivo crea más copias.","This creates ${preview.getValue("routines").jsonArray.size} new copies. Importing the same file again creates more copies."))},
                    confirmButton={TextButton(onClick=vm::confirmImport,enabled=!state.busy){Text(l("Importar copias","Import copies"))}},dismissButton={TextButton(onClick=vm::cancelImport){Text(l("Cancelar","Cancel"))}}) }
            }
        }
    }
}

/** Preserve stock items and ripple/selection semantics. Compact slots use the
 * actual scaled label widths, not five equal cells that split longer words. */
@Composable private fun GymNavigationBar(labels:List<String>,content:@Composable RowScope.(Int)->Unit) {
    val density=LocalDensity.current;val direction=LocalLayoutDirection.current
    val insets=NavigationBarDefaults.windowInsets
    val measurer=rememberTextMeasurer()
    val style=MaterialTheme.typography.labelMedium.copy(fontSize=10.sp,textAlign=TextAlign.Center)
    val minimum=with(density){48.dp.roundToPx()}
    val measured=labels.map{measurer.measure(it,style=style,softWrap=false).size.width}
    BoxWithConstraints {
        val usableWidth=(with(density){maxWidth.roundToPx()}-insets.getLeft(density,direction)-insets.getRight(density,direction)).coerceAtLeast(0)
        val gaps=with(density){8.dp.roundToPx()}*(labels.size-1).coerceAtLeast(0)
        val stockSlot=(usableWidth-gaps).coerceAtLeast(0)/labels.size.coerceAtLeast(1)
        if(usableWidth<with(density){360.dp.roundToPx()} || measured.any{maxOf(minimum,it)>stockSlot}) {
            Surface(color=MaterialTheme.colorScheme.surface,
                contentColor=contentColorFor(MaterialTheme.colorScheme.surface),
                tonalElevation=NavigationBarDefaults.Elevation) {
                BoxWithConstraints(Modifier.windowInsetsPadding(insets)) {
                    val available=with(density){maxWidth.roundToPx()}
                    val slots=nativeNavigationWidths(measured,available,minimum)
                    // Only an exceptionally narrow window scrolls; ordinary
                    // larger fonts wrap honestly inside >=48 dp targets.
                    val scroll=rememberScrollState()
                    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight=80.dp).selectableGroup()
                        .then(if(slots.sum()>available)Modifier.horizontalScroll(scroll) else Modifier),
                        verticalAlignment=Alignment.CenterVertically) {
                        labels.indices.forEach { index ->
                            // The wrapper owns its width; the original item's
                            // internal weight(1f) fills that slot unchanged.
                            Row(Modifier.width(with(density){slots[index].toDp()})) {content(index)}
                        }
                    }
                }
            }
        } else NavigationBar(containerColor=MaterialTheme.colorScheme.surface) {
            labels.indices.forEach{content(it)}
        }
    }
}

@Composable private fun LoginScreen(vm: GymViewModel) {
    var email by rememberSaveable { mutableStateOf("") };var password by rememberSaveable { mutableStateOf("") };var signup by rememberSaveable { mutableStateOf(false) }
    val l: (String,String)->String=vm::copy
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal=28.dp,vertical=32.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) { TextButton(onClick={ vm.language(if(vm.state.language=="es") "en" else "es") }) { Text(if(vm.state.language=="es") "EN" else "ES") } }
        Surface(color=MaterialTheme.colorScheme.primary,shape=RoundedCornerShape(24.dp)) { Icon(Icons.Default.FitnessCenter,null,Modifier.padding(20.dp).size(40.dp),tint=MaterialTheme.colorScheme.onPrimary) }
        Spacer(Modifier.height(12.dp));Text(l("Cada serie\ncuenta.","Every set\ncounts."),fontSize=42.sp,lineHeight=46.sp,fontWeight=FontWeight.Bold)
        Text(l("Tus entrenamientos y tu progreso, siempre contigo.","Your workouts and progress, always with you."),color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=17.sp)
        Spacer(Modifier.height(14.dp))
        Text(if(signup) l("Crear una cuenta","Create an account") else l("Bienvenido de nuevo","Welcome back"),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
        OutlinedTextField(email,{ email=it },label={ Text(l("Correo electrónico","Email address")) },modifier=Modifier.fillMaxWidth(),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email))
        OutlinedTextField(password,{ password=it },label={ Text(l("Contraseña","Password")) },modifier=Modifier.fillMaxWidth(),singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
        Button(onClick={ vm.signIn(email,password,signup) },enabled=!vm.state.busy,modifier=Modifier.fillMaxWidth().height(54.dp)) { Text(if(signup) l("Crear cuenta","Create account") else l("Entrar","Sign in"),fontWeight=FontWeight.Bold) }
        TextButton(onClick={ signup=!signup },modifier=Modifier.align(Alignment.CenterHorizontally)) { Text(if(signup) l("Ya tengo cuenta","I already have an account") else l("Crear cuenta","Create account")) }
        if(!signup) TextButton(onClick={ vm.reset(email) },enabled=!vm.state.busy,modifier=Modifier.align(Alignment.CenterHorizontally)) { Text(l("Recuperar contraseña","Reset password")) }
        Text(l("Usa tu misma cuenta de la web o PWA. Los datos guardados se sincronizan entre dispositivos.","Use your existing web or PWA account. Saved data syncs between your devices."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable fun SectionTitle(title: String,subtitle: String?=null,action: (@Composable ()->Unit)?=null) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);if(subtitle!=null) Text(subtitle,fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        action?.invoke()
    }
}
@Composable fun Panel(modifier: Modifier=Modifier,content: @Composable ColumnScope.()->Unit) {
    Card(modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),shape=RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}
@Composable fun EmptyState(title: String,description: String) {
    Panel { Icon(Icons.Default.FitnessCenter,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(32.dp));Text(title,fontWeight=FontWeight.Bold);Text(description,color=MaterialTheme.colorScheme.onSurfaceVariant) }
}
@Composable fun SyncNotice(vm: GymViewModel) {
    val state=vm.state;val l:(String,String)->String=vm::copy
    if(state.pending.isNotEmpty() || !state.complete) Surface(color=MaterialTheme.colorScheme.surfaceVariant,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Icon(if(state.pending.any { it.status in listOf("conflict","dependency","blocked") }) Icons.Default.Info else Icons.Default.CloudQueue,null,Modifier.size(18.dp))
            Text(if(state.pending.size==1) l("1 cambio local · sincronización pendiente","1 local change · awaiting sync") else if(state.pending.isNotEmpty()) l("${state.pending.size} cambios locales · sincronización pendiente","${state.pending.size} local changes · awaiting sync") else l("Mostrando los datos disponibles en este dispositivo","Showing data available on this device"),fontSize=12.sp,modifier=Modifier.weight(1f))
        }
    }
}
@Composable private fun HomeScreen(vm: GymViewModel,onStart:()->Unit,onQuick:()->Unit,onHistory:()->Unit) {
    val s=vm.state;val l:(String,String)->String=vm::copy;val today=LocalDate.now();val stats=WorkoutMetrics.weekly(s.confirmed,s.preferences)
    val month=s.confirmed.count { sessionDate(it)?.let { date -> YearMonth.from(date)==YearMonth.from(today) && date<=today }==true }
    val draftName=s.draft?.get("routineName").contentOrNull()
    LazyColumn(contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM",Locale.forLanguageTag(s.language))).replaceFirstChar { it.titlecase() },color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=13.sp) }
        // One visible training action precedes asynchronous status and secondary metrics.
        item {
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                Text(if(s.draft!=null) l("ENTRENAMIENTO EN CURSO","WORKOUT IN PROGRESS") else l("TU ENTRENAMIENTO","YOUR WORKOUT"),
                    fontSize=11.sp,fontWeight=FontWeight.Medium,letterSpacing=1.4.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick=onStart,modifier=Modifier.fillMaxWidth().heightIn(min=64.dp),shape=RoundedCornerShape(14.dp),
                    contentPadding=PaddingValues(horizontal=20.dp,vertical=14.dp)) {
                    Text(if(s.draft!=null) l("Continuar entrenamiento","Resume workout") else l("Empezar entrenamiento","Start workout"),
                        modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.width(8.dp));Icon(Icons.Default.PlayArrow,null)
                }
            }
        }
        item { SyncNotice(vm) }
        // A long user routine name cannot push the primary action or its
        // persistent sync status out of the first visible portion of Home.
        if(!draftName.isNullOrBlank()) item { Text(draftName,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurface) }
        item {
            Column(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                Text(l("TU SEMANA","YOUR WEEK"),letterSpacing=1.2.sp,fontSize=11.sp,fontWeight=FontWeight.Medium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${stats.current.count.toString().padStart(2,'0')} / ${stats.current.target.toString().padStart(2,'0')}",
                    style=cronoDigits(32),color=MaterialTheme.colorScheme.onSurface)
                Text(l("entrenamientos guardados","saved workouts"),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress={ (stats.current.count.toFloat()/stats.current.target).coerceIn(0f,1f) },
                    modifier=Modifier.fillMaxWidth().height(5.dp),color=MaterialTheme.colorScheme.primary,trackColor=MaterialTheme.colorScheme.surfaceVariant)
                Text(if(stats.current.met) l("Objetivo alcanzado. Sigue a tu ritmo.","Target reached. Keep your own pace.") else l("Cada entrenamiento suma.","Every workout adds up."),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                CronoHomeMetric(Modifier.weight(1f),l("ESTE MES","THIS MONTH"),"$month")
                CronoHomeMetric(Modifier.weight(1f),l("RACHA SEMANAL","WEEKLY STREAK"),"${stats.currentStreak}")
            }
        }
        item { OutlinedButton(onClick=onQuick,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(12.dp)) { Icon(Icons.Default.Add,null);Text(l("Registro rápido","Quick Log"),Modifier.padding(start=8.dp)) } }
        item { SectionTitle(l("Últimos entrenamientos","Recent workouts"),action={ TextButton(onClick=onHistory) { Text(l("Ver todos","See all")) } }) }
        if(s.sessions.isEmpty()) item { EmptyState(l("Tu próximo paso empieza aquí","Your next step starts here"),l("Elige una rutina o añade un registro rápido.","Choose a routine or add a quick log.")) }
        items(s.sessions.take(3),key={ it.id }) { session -> SessionSummary(session,s.language,s.pending.any { it.entity==session.id },onClick=onHistory) }
    }
}
@Composable private fun CronoHomeMetric(modifier:Modifier,label:String,value:String) {
    Surface(modifier=modifier,color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(label,fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value,style=cronoDigits(26))
        }
    }
}
@Composable fun SessionSummary(document: WireDocument,language: String,pending: Boolean,onClick:()->Unit) {
    val date=sessionInstant(document)?.atZone(ZoneId.systemDefault())
    Card(onClick=onClick,colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),shape=RoundedCornerShape(20.dp)) {
        Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surfaceVariant) { Column(Modifier.padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Text(date?.dayOfMonth?.toString() ?: "—",fontWeight=FontWeight.Bold,fontSize=20.sp)
                Text(date?.format(DateTimeFormatter.ofPattern("MMM",Locale.forLanguageTag(language)))?.uppercase() ?: "",fontSize=9.sp)
            } }
            Column(Modifier.weight(1f)) { Text(document.fields.string("nombreEntrenamiento","Entrenamiento"),fontWeight=FontWeight.SemiBold)
                Text(if(pending) (if(language=="es") "Pendiente de sincronizar" else "Awaiting sync") else "${document.fields["ejercicios"].values().size} "+if(language=="es") "ejercicios" else "exercises",fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant) }
            Icon(Icons.Default.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable private fun QuickDialog(vm: GymViewModel,onClose:()->Unit) {
    var label by rememberSaveable { mutableStateOf("") };var notes by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))) }
    val l:(String,String)->String=vm::copy
    AlertDialog(onDismissRequest=onClose,title={ Text(l("Registro rápido","Quick Log")) },text={ Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(label,{ label=it },enabled=!vm.state.busy,label={ Text(l("Nombre (opcional)","Name (optional)")) })
        OutlinedTextField(date,{ date=it },enabled=!vm.state.busy,label={ Text(l("Fecha y hora local","Local date and time")) },supportingText={ Text("yyyy-MM-dd'T'HH:mm") })
        OutlinedTextField(notes,{ notes=it },enabled=!vm.state.busy,label={ Text(l("Una nota por línea","One note per line")) },minLines=3)
    } },confirmButton={ TextButton(enabled=!vm.state.busy,onClick={ runCatching { LocalDateTime.parse(date).atZone(ZoneId.systemDefault()).toInstant() }.onSuccess { vm.quick(label,notes,it,onClose) }.onFailure { vm.message(l("Revisa la fecha y hora","Check date and time")) } }) { Text(l("Guardar","Save")) } },dismissButton={ TextButton(onClick=onClose) { Text(l("Cancelar","Cancel")) } })
}
