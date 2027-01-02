package es.codeoverdose.gym

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.compose.runtime.*
import es.codeoverdose.gym.ui.GymApp

class MainActivity : ComponentActivity() {
    // Bind this Application without the default process-singleton factory
    // capturing a previous Application. The Activity's ViewModelStore still
    // owns retention (GymViewModel has no SavedStateHandle constructor).
    private val model: GymViewModel by viewModels { androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(application) }
    var requestedCapture by mutableStateOf<String?>(null); private set
    var requestedEvent by mutableLongStateOf(0L); private set
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState);applySystemBarTheme(model.state.dark)
        requestedCapture=if(savedInstanceState?.containsKey("rest.capture")==true)savedInstanceState.getString("rest.capture") else intent?.getStringExtra("capture")
        requestedEvent=savedInstanceState?.getLong("rest.event") ?: 1L
        setContent {
            val dark=model.state.dark
            LaunchedEffect(dark) { applySystemBarTheme(dark) }
            GymApp(model,requestedCapture,requestedEvent,
            requestNotifications=::requestNotificationAccess,
            requestExact={ if(Build.VERSION.SDK_INT>=31) runCatching{startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))}
                .onFailure{model.message(model.copy("Abre los ajustes de Android para permitir las alarmas de Gym","Open Android settings to allow Gym alarms"))} },
            exportFile={ name,data -> runCatching{model.prepareExport(name,data);createDocument.launch(name)}.onFailure{model.message(it.message)} },
            importRoutines={ importDocument.launch(arrayOf("application/json","text/plain")) }) }
    }
    // Android shows its own prompt at most twice. Afterwards, before Android 13
    // or when the app switch is off, only the system settings can restore it.
    // A dismissed prompt looks the same to the app and also opens the settings.
    private fun requestNotificationAccess() {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),33)
        else openNotificationSettings()
    }
    private fun openNotificationSettings() {
        runCatching{startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))}
            .onFailure{model.message(model.copy("Abre los ajustes de Android para permitir las notificaciones de Gym","Open Android settings to allow Gym notifications"))}
    }
    @Deprecated("Activity result kept for the platform permission prompt")
    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(requestCode:Int,permissions:Array<String>,grantResults:IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults)
        if(requestCode==33 && Build.VERSION.SDK_INT>=33 && grantResults.firstOrNull()==PackageManager.PERMISSION_DENIED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))openNotificationSettings()
    }
    private fun applySystemBarTheme(dark:Boolean) {
        // Preserve AndroidX auto contrast protection, including legacy navigation
        // scrims, but detect Gym's persisted theme rather than the device theme.
        enableEdgeToEdge(
            statusBarStyle=SystemBarStyle.auto(Color.TRANSPARENT,Color.TRANSPARENT) { dark },
            navigationBarStyle=SystemBarStyle.auto(
                Color.argb(0xe6,255,255,255),Color.argb(0x80,0x1b,0x1b,0x1b)
            ) { dark })
    }
    private val createDocument=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        model.completeExport(uri)
    }
    private val importDocument=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val chars=CharArray(4*1024*1024+1);var used=0
                while(used<chars.size) { val count=reader.read(chars,used,chars.size-used);if(count<0) break;used+=count }
                require(used<=4*1024*1024) { "El archivo supera 4 MiB" };String(chars,0,used)
            } ?: error("No se pudo abrir el archivo")
        }.onSuccess { model.importRoutines(it) }.onFailure { model.message(it.message) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent);setIntent(intent);requestedCapture=intent.getStringExtra("capture");requestedEvent++ }
    override fun onSaveInstanceState(outState:Bundle){outState.putLong("rest.event",requestedEvent);outState.putString("rest.capture",requestedCapture);super.onSaveInstanceState(outState)}
    override fun onResume() { super.onResume();if(model.state.account!=null) {
        runCatching { (application as GymApplication).timer.restore() }.onFailure { model.message(it.message) };model.refresh()
    } }
}
