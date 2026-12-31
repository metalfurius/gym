package es.codeoverdose.gym

import android.app.NotificationManager
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.timer.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real app screens with notifications off and only a synthetic owner. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoTrainingJourney.CronoApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RestWithoutPermissionTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var vm:GymViewModel
    private fun drain()=Shadows.shadowOf(Looper.getMainLooper()).idle()
    private fun until(condition:()->Boolean)=compose.waitUntil(5000){drain();compose.mainClock.advanceTimeByFrame();drain();compose.runOnUiThread(condition)}
    private fun notices()=Shadows.shadowOf(compose.activity.getSystemService(NotificationManager::class.java))
    private fun routine(exercises:Int)=WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/routines/long",
        obj("name" to text("Rutina larga"),"exercises" to arrayValue((1..exercises).map{
            mapValue(obj("name" to text("Movimiento $it"),"type" to text("strength"),"sets" to int(3)))})),"2026-12-01T10:00:00Z")
    @Before fun openSyntheticOwner() {
        compose.runOnIdle{vm=ViewModelProvider(compose.activity)[GymViewModel::class.java]}
        compose.waitUntil(5000){!vm.state.syncing}
        // Let the ordinary offline message of a fixture without server finish.
        compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
        compose.runOnUiThread {
            check(vm.app is CronoTrainingJourney.CronoApplication && vm.app.auth.account?.uid=="owner")
            notices().setNotificationsEnabled(false)
            assertFalse(vm.app.timer.notificationsAllowed())
            vm.app.database.setting("owner","rest.default.duration","45",true)
            vm.start(routine(6))
        }
        until{vm.state.draft!=null}
    }
    @After fun clearSyntheticOwner() {
        compose.mainClock.autoAdvance=false
        if(::vm.isInitialized)compose.runOnUiThread {
            vm.app.timer.cancel("owner");vm.app.database.saveDraft("owner",null)
            vm.app.database.setting("owner","rest.default.duration","",true);notices().setNotificationsEnabled(true)
        }
        drain()
    }

    @Test fun `starting and cancelling a silent rest keeps the exercise the user was on`() {
        compose.runOnUiThread{vm.editors.screen.value="session"};compose.waitForIdle()
        compose.onNodeWithTag("rest-alert-notice").assertIsDisplayed()
        // The notice button opens Android's own settings for this app.
        compose.onNodeWithText("Activar").performScrollTo().performTouchInput{click(center)};compose.waitForIdle()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS,Shadows.shadowOf(compose.activity).nextStartedActivity?.action)
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("4. Movimiento 4"))
        val row=compose.onNodeWithContentDescription("Ejercicio 4, Serie 1, Control descanso")
        row.performScrollTo()
        // Leave more room below the row than the pinned timer takes, so this
        // proves the list position itself and not the separate anchor hint.
        compose.onNode(hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy){it(0f,350f)};compose.waitForIdle()
        row.assertIsDisplayed()
        compose.onNodeWithTag("rest-alert-notice").assertDoesNotExist()
        compose.mainClock.autoAdvance=false
        row.performTouchInput{click(center)}
        until{vm.state.rest?.let{it.running && it.exercise==3 && it.set==0 && it.duration==45L}==true}
        compose.mainClock.advanceTimeBy(500);drain()
        compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed()
        compose.onNodeWithTag("rest-alert-notice").assertIsDisplayed()
        row.assertIsDisplayed()
        compose.runOnUiThread {
            val rest=checkNotNull(vm.state.rest);val target=RestTarget(rest.owner,checkNotNull(vm.state.ownerGeneration),rest.capture,rest.exercise,rest.set)
            assertTrue(vm.restAction(RestAction(target,rest.fence(),RestOperation.CANCEL)))
        }
        until{vm.state.rest==null}
        compose.mainClock.advanceTimeBy(500);drain()
        row.assertIsDisplayed()
    }

    @Test fun `a silenced end of rest channel counts as no alert and notices follow the language`() {
        compose.runOnUiThread {
            val manager=compose.activity.getSystemService(NotificationManager::class.java)
            notices().setNotificationsEnabled(true);assertNull(vm.app.timer.alertIssue())
            val done=checkNotNull(manager.getNotificationChannel("rest-done"));val importance=done.importance
            done.importance=NotificationManager.IMPORTANCE_NONE
            assertEquals(RestAlertIssue.NOTIFICATIONS,vm.app.timer.alertIssue())
            done.importance=importance;assertNull(vm.app.timer.alertIssue())
            fun title(language:String):String? {
                vm.language(language);vm.app.timer.cancel("owner")
                val target=RestTarget("owner",checkNotNull(vm.state.ownerGeneration),checkNotNull(vm.state.draft?.get("captureId").contentOrNull()),0,0)
                assertTrue(vm.restAction(RestAction(target,null,RestOperation.START,45)))
                return checkNotNull(notices().getNotification(41)).extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()
            }
            assertEquals("Rest between sets",title("en"));assertEquals("Descanso entre series",title("es"))
        }
    }

    @Test fun `training another routine keeps and explains the open workout`() {
        compose.onNodeWithText("Rutinas").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithText("Entrenar").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Entrenar").performScrollTo().performClick()
        until{vm.editors.screen.value=="session"}
        compose.waitUntil(5000){compose.onAllNodesWithText("Ya hay un entrenamiento en curso").fetchSemanticsNodes().isNotEmpty()}
        compose.runOnUiThread {
            assertEquals("long",vm.app.database.draft("owner")?.get("routineId").contentOrNull())
            vm.message("Failed requirement.");assertFalse(checkNotNull(vm.state.message).contains("requirement"))
        }
    }

    @Test fun `Home shows a saved workout waiting for the cloud as saved`() {
        compose.onNodeWithText("Continuar entrenamiento").assertExists()
        compose.runOnUiThread{vm.app.database.saveDraft("owner",checkNotNull(vm.app.database.draft("owner")).with("submitted" to JsonPrimitive(true)))}
        until{vm.state.draft?.get("submitted")==JsonPrimitive(true)}
        compose.onNodeWithText("ENTRENAMIENTO GUARDADO").assertExists()
        compose.onNodeWithText("Ver entrenamiento guardado").assertExists()
        compose.onNodeWithText("ENTRENAMIENTO EN CURSO").assertDoesNotExist()
    }
}
