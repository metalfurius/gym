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
    var leaveTo by remember { mutableStateOf<String?>(null) }
    fun leave(target:String) { if(screen=="routine-edit" && vm.editors.routineChanged())leaveTo=target else screen=target }
    LaunchedEffect(screen) { leaveTo=null }
    LaunchedEffect(requestedEvent,state.account?.uid,state.draft?.get("captureId")) {
        if(requestedCapture!=null && requestedCapture==state.draft?.get("captureId").contentOrNull() && vm.handledRestEvent!=requestedEvent) {
            leave("session");vm.handledRestEvent=requestedEvent
        }
    }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it);vm.message(null) } }
    MaterialTheme(colorScheme=if(state.dark) CronoDark else CronoLight,shapes=Shapes(medium=RoundedCornerShape(12.dp),large=RoundedCornerShape(18.dp))) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            if(state.account==null) {
                Box { AboveKeyboard(Modifier.fillMaxSize()) { LoginScreen(vm) };SnackbarHost(snackbar,Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) }
            } else {
                val tabs=listOf("home","routines","history","progress","settings")
                val labels=listOf(l("Hoy","Today"),l("Rutinas","Routines"),l("Historial","History"),l("Progreso","Progress"),l("Ajustes","Settings"))
                val icons=listOf(Icons.Default.Home,Icons.Default.FitnessCenter,Icons.Default.DateRange,Icons.Default.Insights,Icons.Default.Settings)
                BackHandler(screen !in tabs) { leave(if(screen=="routine-edit") "routines" else "home") }
                if(screen=="routine-edit")leaveTo?.let { target -> AlertDialog(onDismissRequest={ leaveTo=null },title={ Text(l("¿Salir sin guardar?","Leave without saving?")) },
                    text={ Text(l("Perderás los cambios de esta rutina.","Your changes to this routine will be lost.")) },
                    confirmButton={ TextButton(onClick={ leaveTo=null;screen=target }) { Text(l("Salir sin guardar","Leave")) } },
                    dismissButton={ TextButton(onClick={ leaveTo=null }) { Text(l("Seguir editando","Keep editing")) } }) }
                Scaffold(containerColor=MaterialTheme.colorScheme.background,snackbarHost={ SnackbarHost(snackbar) },
                    topBar={ TopAppBar(title={ Text(if(screen=="session") l("Entrenamiento","Workout") else if(screen=="routine-edit") l("Editar rutina","Edit routine") else "Gym",style=if(screen in tabs)MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold) },
                        expandedHeight=if(LocalDensity.current.fontScale>1.5f) maxOf(56.dp,with(LocalDensity.current){(48.sp).toDp()}+12.dp) else 56.dp,
                        navigationIcon={ if(screen !in tabs) IconButton(onClick={ leave("home") },modifier=Modifier.size(48.dp).semantics{contentDescription=l("Volver","Back")}) {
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
                            "routines" -> RoutinesScreen(vm,onStart={ routine -> if(state.draft==null || state.draft["routineId"].contentOrNull()!=routine.id || state.draft["submitted"].contentOrNull()=="true") vm.start(routine);screen="session" },onEdit={ vm.editors.routine(it);screen="routine-edit" },onAdd={ vm.editors.routine(null);screen="routine-edit" },exportFile=exportFile,importRoutines=importRoutines)
                            // Its fields go down to the last exercise's notes.
                            "routine-edit" -> AboveKeyboard(Modifier.fillMaxSize().consumeWindowInsets(padding)) { RoutineEditor(vm,selected,onDone={ screen="routines" }) }
                            "session" -> SessionScreen(vm,requestNotifications,requestExact,onDone={ screen="home" })
                            "history" -> AboveKeyboard(Modifier.fillMaxSize().consumeWindowInsets(padding)) { HistoryScreen(vm,onEdit=vm.editors::session) }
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
        Button(onClick=closingKeyboard { vm.signIn(email,password,signup) },enabled=!vm.state.busy,modifier=Modifier.fillMaxWidth().height(54.dp)) { Text(if(signup) l("Crear cuenta","Create account") else l("Entrar","Sign in"),fontWeight=FontWeight.Bold) }
        TextButton(onClick={ signup=!signup },modifier=Modifier.align(Alignment.CenterHorizontally)) { Text(if(signup) l("Ya tengo cuenta","I already have an account") else l("Crear cuenta","Create account")) }
        if(!signup) TextButton(onClick=closingKeyboard { vm.reset(email) },enabled=!vm.state.busy,modifier=Modifier.align(Alignment.CenterHorizontally)) { Text(l("Recuperar contraseña","Reset password")) }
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
    CronoHomeContent(vm.state,onStart,onQuick,onHistory)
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
    // A touch outside never discards a typed note; Cancel still does.
    AlertDialog(onDismissRequest={ if(label.isBlank() && notes.isBlank())onClose() },title={ Text(l("Registro rápido","Quick Log")) },text={ Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(label,{ label=it },enabled=!vm.state.busy,label={ Text(l("Nombre (opcional)","Name (optional)")) })
        OutlinedTextField(date,{ date=it },enabled=!vm.state.busy,label={ Text(l("Fecha y hora local","Local date and time")) },supportingText={ Text("yyyy-MM-dd'T'HH:mm") })
        OutlinedTextField(notes,{ notes=it },enabled=!vm.state.busy,label={ Text(l("Una nota por línea","One note per line")) },minLines=3)
    } },confirmButton={ TextButton(enabled=!vm.state.busy,onClick={ runCatching { LocalDateTime.parse(date).atZone(ZoneId.systemDefault()).toInstant() }.onSuccess { vm.quick(label,notes,it,onClose) }.onFailure { vm.message(l("Revisa la fecha y hora","Check date and time")) } }) { Text(l("Guardar","Save")) } },dismissButton={ TextButton(onClick=onClose) { Text(l("Cancelar","Cancel")) } })
}
