package es.codeoverdose.gym

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import es.codeoverdose.gym.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.UUID

/** Executed against the verified historical version 1 APK, before upgrade.
 * Its test class deliberately contains only the original baseline-compatible
 * actions/API references; all candidate-only verification is separate. */
@RunWith(AndroidJUnit4::class)
class NativeBaselineJourneyTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val app get()=instrumentation.targetContext.applicationContext as GymApplication
    private val device get()=UiDevice.getInstance(instrumentation)
    private val fixtureFile get()=File(app.filesDir,"native-live-qa-fixture.json")
    private fun model()=ViewModelProvider(compose.activity)[GymViewModel::class.java]
    private fun installedVersionCode()=androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName,0))
    private fun shell(command:String):String=android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use{it.readText()}
    private fun waitFor(timeout:Long=45000,condition:()->Boolean){val end=SystemClock.elapsedRealtime()+timeout;while(!condition()){check(SystemClock.elapsedRealtime()<end){"Native live QA timed out"};SystemClock.sleep(250)}}
    private fun tap(text:String){compose.onNodeWithText(text).performClick()}
    private fun scrollTo(text:String){compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))}
    private fun offline(value:Boolean){
        shell("cmd connectivity airplane-mode ${if(value)"enable" else "disable"}");shell("svc wifi ${if(value)"disable" else "enable"}")
        val manager=app.getSystemService(ConnectivityManager::class.java)
        waitFor(30000){
            val airplane=Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
            if(value)airplane==1 && manager.activeNetwork==null
            else airplane==0 && manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
        }
        if(value)check(shell("cmd wifi status").contains("disabled",ignoreCase=true))
    }
    @Before fun consentAndLanguage(){
        check(InstrumentationRegistry.getArguments().getString("gymLiveQa")=="isolated-gymm-178fb")
        check(BuildConfig.FIREBASE_PROJECT=="gymm-178fb")
        compose.runOnIdle{model().language("es")}
    }
    @Test fun prepareBaseline() {
        check(installedVersionCode()==1L)
        check(app.auth.account==null)
        val email="gym-android-pilot-${UUID.randomUUID().toString().replace("-","")}@example.invalid"
        val password=UUID.randomUUID().toString()+UUID.randomUUID().toString()
        // The host can redact assertion output even if typing/login fails.
        fixtureFile.writeText(obj("email" to str(email),"password" to str(password),"createdAt" to str(Instant.now().toString())).toString())
        compose.onNodeWithText("Crear cuenta").performScrollTo().performClick()
        compose.onNodeWithText("Crear una cuenta").assertExists()
        compose.onNode(hasSetTextAction() and hasText("Correo electrónico")).performScrollTo().performTextInput(email)
        compose.onNode(hasSetTextAction() and hasText("Contraseña")).performScrollTo().performTextInput(password)
        compose.activityRule.scenario.onActivity { activity ->
            activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .hideSoftInputFromWindow(activity.window.decorView.windowToken,0)
        }
        compose.onNodeWithText("Crear cuenta").performScrollTo().performClick()
        waitFor{app.auth.account!=null || (!model().state.busy && model().state.message!=null)}
        check(app.auth.account!=null){"Synthetic signup failed: ${model().state.message}"}
        compose.waitUntil(45000){compose.onAllNodesWithText("Rutinas").fetchSemanticsNodes().isNotEmpty()}
        val uid=app.auth.account!!.uid
        // Reproduce the shipped 0.1 failure in the actual installed binary.
        val failure=runCatching{runBlocking{app.repository.refresh(app.auth.scope())}}.exceptionOrNull()
        check(failure is ApiFailure && failure.status==403)
        compose.mainClock.advanceTimeBy(6000);compose.waitForIdle()
        offline(true)
        tap("Rutinas");compose.onNodeWithContentDescription("Crear rutina").performClick()
        compose.onNode(hasSetTextAction() and hasText("Nombre de la rutina")).performTextInput("APK device QA")
        compose.onNode(hasSetTextAction() and hasText("Nombre del ejercicio")).performTextInput("APK strength QA")
        compose.onNode(hasSetTextAction() and hasText("Series")).performTextReplacement("1")
        scrollTo("Guardar rutina");tap("Guardar rutina")
        compose.waitUntil(30000){compose.onAllNodesWithText("Tus rutinas").fetchSemanticsNodes().isNotEmpty()}
        compose.mainClock.advanceTimeBy(6000);compose.waitForIdle();SystemClock.sleep(4500)
        val routine=app.database.pending(uid).single{it.kind=="routine.save"}.entity
        scrollTo("Entrenar");tap("Entrenar")
        compose.waitUntil(30000){compose.onAllNodesWithText("Peso corporal, kg (opcional)").fetchSemanticsNodes().isNotEmpty()}
        compose.onNode(hasSetTextAction() and hasText("Peso corporal, kg (opcional)")).performTextReplacement("70")
        val blank=hasSetTextAction() and SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(""))
        compose.onAllNodes(blank)[0].performTextReplacement("12,5")
        compose.onAllNodes(blank)[0].performTextReplacement("8")
        compose.onNode(hasText("00:00") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Duración, segundos")).performTextReplacement("120")
        tap("Iniciar descanso")
        val rest=app.timer.state()!!;check(rest.scheduled)
        fixtureFile.writeText(obj("email" to str(email),"password" to str(password),"uid" to str(uid),"createdAt" to str(Instant.now().toString()),
            "routine" to str(routine),"capture" to str(rest.capture),"dueEpoch" to JsonPrimitive(rest.startEpoch+120000)).toString())
        device.pressHome();device.sleep()
    }
}
