package es.codeoverdose.gym

import android.app.NotificationManager
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.timer.*
import es.codeoverdose.gym.ui.AboveKeyboard
import es.codeoverdose.gym.ui.KeyboardLeftover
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

    /** Hands its content a keyboard height that the window itself denies: what
     * Compose is left with when Android cancels the keyboard's animation. */
    private class StaleKeyboard(context:android.content.Context):AbstractComposeView(context) {
        private var keyboard=0
        fun report(height:Int){keyboard=height;dispatchApplyWindowInsets(checkNotNull(rootWindowInsets))}
        @Composable override fun Content()=AboveKeyboard(Modifier.fillMaxSize(),gap=4.dp){Box(Modifier.fillMaxSize().testTag("above-keyboard"))}
        override fun dispatchApplyWindowInsets(insets:android.view.WindowInsets):android.view.WindowInsets {
            val stale=WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(),Insets.of(0,0,0,keyboard)).build()
            return super.dispatchApplyWindowInsets(checkNotNull(stale.toWindowInsets()))
        }
    }
    @Test fun `content stays above the keyboard and takes back the space of one that left`() {
        lateinit var host:StaleKeyboard
        fun bottom()=compose.onNodeWithTag("above-keyboard").fetchSemanticsNode().boundsInWindow.bottom
        fun frames(count:Int)=repeat(count){compose.mainClock.advanceTimeByFrame();drain()}
        compose.mainClock.autoAdvance=false
        compose.runOnUiThread{host=StaleKeyboard(compose.activity);compose.activity.setContentView(host)}
        drain();frames(3);val full=bottom()
        assertEquals(false,ViewCompat.getRootWindowInsets(host)?.isVisible(WindowInsetsCompat.Type.ime()))
        compose.runOnUiThread{host.report(300)};drain();frames(3)
        assertEquals("room for the keyboard and its gap",full-304f,bottom(),0.5f)
        repeat(12){compose.mainClock.advanceTimeBy(50);drain()}
        assertEquals("space taken back",full,bottom(),0.5f)
        // A new height is a new keyboard, until it also proves to be stale.
        compose.runOnUiThread{host.report(200)};drain();frames(3)
        assertEquals("room for the next one",full-204f,bottom(),0.5f)
        compose.runOnUiThread{host.report(0)};drain();frames(3)
        assertEquals("no keyboard",full,bottom(),0.5f)
    }
    @Test fun `a keyboard that comes back at the same height is never covered`() {
        val reads=KeyboardLeftover()
        assertEquals(listOf(false,false,true,true,false,false,false,true,false,false),
            listOf(false,false,false,false,true,false,false,false,null,false).map(reads::read))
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
        // Place the row 250 px below the list top whatever a card measures:
        // more room below than the pinned timer takes, less than one card
        // above. It proves the list position, not the separate anchor hint.
        val list=compose.onNode(hasScrollToIndexAction());val listTop=list.fetchSemanticsNode().boundsInRoot.top
        val offset=row.fetchSemanticsNode().boundsInRoot.top-listTop-250f
        list.performSemanticsAction(SemanticsActions.ScrollBy){it(0f,offset)};compose.waitForIdle()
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
            done.importance=NotificationManager.IMPORTANCE_LOW;assertFalse(vm.app.timer.alertsAllowed())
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

    @Test fun `the last session is shown beside its exercise and fills only the gaps`() {
        fun set(weight:Double,reps:Long)=mapValue(obj("peso" to obj("doubleValue" to JsonPrimitive(weight)),"reps" to int(reps)))
        val exercise=mapValue(obj("nombreEjercicio" to text("Movimiento 1"),"tipoEjercicio" to text("strength"),
            "sets" to arrayValue(listOf(set(60.0,10),set(62.5,8)))))
        val last=WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/sesiones_entrenamiento/last",
            obj("fecha" to text("2025-12-01T10:00:00Z"),"ejercicios" to arrayValue(listOf(exercise))),"2025-12-01T11:00:00Z")
        compose.runOnUiThread{vm.app.database.replace("owner","sessions",listOf(last),true)}
        until{vm.state.previous.firstOrNull()!=null}
        compose.runOnUiThread{vm.set(0,1,"weight","70");vm.editors.screen.value="session"};compose.waitForIdle()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("1. Movimiento 1"))
        compose.onNodeWithTag("previous-session-0").performScrollTo().assertIsDisplayed()
            .assert(hasText("60 kg × 10 · 62,5 kg × 8",substring=true))
        compose.onNodeWithTag("previous-session-1").assertDoesNotExist()
        compose.onNodeWithText("Usar valores anteriores").performScrollTo().performClick()
        fun saved(index:Int,field:String)=vm.app.database.draft("owner")!!.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[index].jsonObject[field].contentOrNull()
        until{saved(0,"weight")=="60"}
        compose.runOnUiThread {
            assertEquals(listOf("10","70","8",""),listOf(saved(0,"reps"),saved(1,"weight"),saved(1,"reps"),saved(2,"weight")))
            // A workout this phone saved without network already counts.
            val newer=mapValue(obj("nombreEjercicio" to text("Movimiento 1"),"tipoEjercicio" to text("strength"),"sets" to arrayValue(listOf(set(65.0,9)))))
            vm.app.database.enqueue("owner","offline-op","session.create","offline",obj("userId" to str("owner"),
                "fields" to obj("fecha" to text("2025-12-08T10:00:00Z"),"ejercicios" to arrayValue(listOf(newer)))))
        }
        until{vm.state.previous.firstOrNull()?.sessionId=="offline"}
        compose.onNodeWithTag("previous-session-0").performScrollTo().assert(hasText("65 kg × 9",substring=true))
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
