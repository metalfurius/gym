package es.codeoverdose.gym

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=EditorRecreationTest.EditorApplication::class)
class EditorRecreationTest {
    // Only the previously stalled compact Home test writes receipts. Fixed
    // stage names and host JVM monotonic time (not the Compose clock).
    // Flush before each potentially blocking call, including the Activity
    // rule itself. No fixture contents, text, exceptions, or stacks.
    private enum class HomeStage {
        RULE_ENTER,RULE_EXIT,FIXTURE_UI_BEGIN,FIXTURE_UI_ENTER,FIXTURE_ACTIVITY_BEGIN,FIXTURE_ACTIVITY_END,
        FIXTURE_VM_BEGIN,FIXTURE_VM_END,FIXTURE_IDENTITY_BEGIN,FIXTURE_IDENTITY_END,FIXTURE_PRINT_BEGIN,FIXTURE_PRINT_END,
        FIXTURE_LANGUAGE_BEGIN,FIXTURE_LANGUAGE_END,FIXTURE_DARK_BEGIN,FIXTURE_DARK_END,
        FIXTURE_DB_PREFS_BEGIN,FIXTURE_DB_PREFS_END,FIXTURE_VM_PREFS_BEGIN,FIXTURE_VM_PREFS_END,FIXTURE_UI_EXIT,
        FIXTURE_UI_END,FIXTURE_END,
        INITIAL_VM_BEGIN,INITIAL_VM_END,INITIAL_SYNC_BEGIN,INITIAL_SYNC_END,
        INITIAL_IDLE_BEGIN,INITIAL_IDLE_END,INITIAL_ADVANCE_BEGIN,INITIAL_ADVANCE_END,
        INITIAL_POST_IDLE_BEGIN,INITIAL_POST_IDLE_END,
        FONT_SET_BEGIN,FONT_SET_END,RECREATE_PRE_IDLE_BEGIN,RECREATE_PRE_IDLE_END,
        RECREATE_VM_BEGIN,RECREATE_VM_END,RECREATE_ADVANCE_BEGIN,RECREATE_ADVANCE_END,
        RECREATE_SECOND_IDLE_BEGIN,RECREATE_SECOND_IDLE_END,
        RECREATE_FREEZE_BEGIN,RECREATE_FREEZE_END,RECREATE_SCENARIO_BEGIN,RECREATE_SCENARIO_END,
        RECREATE_CLOCK_RESTORE_BEGIN,RECREATE_CLOCK_RESTORE_END,
        RECREATE_POST_IDLE_BEGIN,RECREATE_POST_IDLE_END,RECREATE_CHECK_BEGIN,RECREATE_CHECK_END,
        CONFIG_BEGIN,CONFIG_END,ROUTINES_TAP_BEGIN,ROUTINES_TAP_END,ROUTINES_VISIBLE,
        TRAIN_TAP_BEGIN,TRAIN_TAP_END,WORKOUT_VISIBLE,BODYWEIGHT_BEGIN,BODYWEIGHT_END,
        CAPTURE_BEGIN,CAPTURE_END,BACK_BEGIN,BACK_END,NOTICE_BEGIN,NOTICE_END,SNACKBAR_VISIBLE,
        GEOMETRY_BEGIN,LAYOUTS_BEGIN,LAYOUTS_END,RESUME_BEGIN,RESUME_END,
        RETURN_VISIBLE,DRAFT_BEGIN,DRAFT_END,FONT_RESTORE_BEGIN,FONT_RESTORE_END
    }
    private class HomeTrace(val testThread:Thread,val start:TimeMark) {
        val active=AtomicBoolean(true)
        val stage=AtomicReference(HomeStage.RULE_ENTER)
        val uiThread=AtomicReference<Thread?>(null)
        var scheduler:ScheduledExecutorService?=null
        var scheduled:ScheduledFuture<*>?=null
        fun elapsed()=start.elapsedNow().inWholeMilliseconds.coerceAtLeast(0L)
        fun file(suffix:String):File {
            val root=File(requireNotNull(System.getProperty("gym.repositoryRoot")))
            return File(root,"android/app/build/test-results/testDebugUnitTest/home-a11y"+suffix)
                .also{it.parentFile!!.mkdirs()}
        }
    }
    private var homeTraceState:HomeTrace?=null
    private fun homeStage(stage:HomeStage) {
        val receipt=homeTraceState?:return
        if(!receipt.active.get())return
        receipt.stage.set(stage)
        // A receipt write failure must never prevent genuine UI assertions
        // or the existing clock/font restoration in finally.
        runCatching{
            FileOutputStream(receipt.file("-stages.jsonl"),stage!=HomeStage.RULE_ENTER).use{stream->
                stream.write(("{\"stage\":\""+stage.name+"\",\"elapsedJvmMs\":"+receipt.elapsed()+"}\n").toByteArray(Charsets.UTF_8))
                stream.flush();stream.fd.sync()
            }
        }
    }
    // Only two specific already-observed threads, fixed class/method
    // aliases and positive source lines. No global/raw stacks, thread
    // names/IDs, exception messages, arguments or synthetic fixture values.
    private val homeWatchdogClasses=mapOf(
        "es.codeoverdose.gym.EditorRecreationTest" to "EditorRecreation",
        "es.codeoverdose.gym.GymViewModel" to "GymViewModel",
        "es.codeoverdose.gym.GymApplication" to "GymApplication",
        "es.codeoverdose.gym.MainActivity" to "MainActivity",
        "es.codeoverdose.gym.data.GymDatabase" to "GymDatabase",
        "es.codeoverdose.gym.data.GymRepository" to "GymRepository",
        "es.codeoverdose.gym.data.AuthStore" to "AuthStore",
        "es.codeoverdose.gym.timer.RestTimer" to "RestTimer",
        "androidx.compose.ui.test.AndroidComposeUiTestEnvironment" to "ComposeEnvironment",
        "androidx.compose.ui.test.junit4.AndroidComposeTestRule" to "ComposeRule",
        "androidx.compose.ui.test.ComposeIdlingResource" to "ComposeIdle",
        "androidx.compose.ui.test.RobolectricIdlingStrategy" to "RobolectricIdle",
        "androidx.compose.ui.test.IdlingStrategy" to "IdlingStrategy",
        "androidx.compose.ui.test.EspressoLink" to "EspressoLink",
        "androidx.compose.ui.test.IdlingResourceRegistry" to "IdlingRegistry",
        "androidx.compose.ui.test.MainTestClockImpl" to "ComposeClock",
        "androidx.compose.ui.platform.AndroidComposeView" to "ComposeView",
        "androidx.compose.runtime.Recomposer" to "Recomposer",
        "androidx.lifecycle.ViewModelProvider" to "ViewModelProvider",
        "androidx.lifecycle.LifecycleRegistry" to "Lifecycle",
        "androidx.test.core.app.ActivityScenario" to "ActivityScenario",
        "org.robolectric.RobolectricTestRunner" to "RobolectricRunner",
        "org.robolectric.internal.SandboxTestRunner" to "SandboxRunner",
        "org.robolectric.android.internal.LocalActivityInvoker" to "ActivityInvoker",
        "org.robolectric.android.internal.RoboMonitoringInstrumentation" to "RoboInstrumentation",
        "org.robolectric.shadows.ShadowPausedLooper" to "PausedLooper",
        "org.robolectric.shadows.ShadowLooper" to "ShadowLooper",
        "android.os.Looper" to "Looper",
        "android.os.Handler" to "Handler",
        "android.database.sqlite.SQLiteDatabase" to "SQLiteDatabase",
        "android.database.sqlite.SQLiteConnectionPool" to "SQLitePool",
        "android.database.sqlite.SQLiteSession" to "SQLiteSession",
        "kotlinx.coroutines.flow.StateFlowImpl" to "StateFlow",
        "kotlinx.coroutines.flow.internal.SafeCollector" to "SafeCollector",
        "kotlinx.coroutines.DispatchedTask" to "DispatchedTask",
        "kotlinx.coroutines.DispatchedTaskKt" to "DispatchedTaskHelper",
        "kotlinx.coroutines.internal.DispatchedContinuation" to "DispatchedContinuation",
        "kotlinx.coroutines.android.HandlerContext" to "HandlerContext",
        "kotlin.coroutines.jvm.internal.BaseContinuationImpl" to "BaseContinuation",
        "java.lang.Thread" to "Thread",
        "java.lang.Object" to "Object",
        "java.io.PrintStream" to "PrintStream",
        "java.util.concurrent.CountDownLatch" to "Latch",
        "java.util.concurrent.FutureTask" to "Future",
        "java.util.concurrent.CompletableFuture" to "CompletableFuture",
        "java.util.concurrent.locks.AbstractQueuedSynchronizer" to "QueuedSync",
        "java.util.concurrent.locks.AbstractQueuedSynchronizer.ConditionObject" to "QueuedCondition",
        "java.util.concurrent.locks.LockSupport" to "LockSupport",
        "java.util.concurrent.locks.ReentrantLock" to "Lock",
        "java.util.concurrent.locks.ReentrantReadWriteLock" to "ReadWriteLock",
        "jdk.internal.misc.Unsafe" to "Unsafe"
    )
    private val homeWatchdogMethods=setOf(
        "initializeEditorFixture","letInitialOfflineNoticeFinish","recreateActivity","homeStage",
        "reload","refresh","task","state","changed","language","dark","defaultDuration","atomic","scope","withScope","isCurrent",
        "documents","snapshot","draft","saveDraft","setting","local","getActivity",
        "onCreate","onStart","onResume","onStop","onDestroy","recreate","launch","moveToState","onActivity",
        "waitForIdle","waitForIdleSync","waitUntil","runOnIdle","runOnUiThread","runOnMainSync","runOnMainThread",
        "runUntilIdle","isIdleNow","getIsIdleNow","waitForComposeRoots","waitForRoots","ensureRootIsDisplayed",
        "advanceTimeBy","advanceTimeByFrame","runRecomposeAndApplyChanges",
        "updateState","collect","emit","setValue","tryEmit","resumeWith","resumeCancellableWith","dispatch","isDispatchNeeded",
        "dispatchMessage","handleMessage","idle","loop","loopOnce","executeOnMainThread","call","invoke","invokeSuspend",
        "run","get","getValue","await","awaitNanos","join","println","write",
        "wait","sleep","park","parkNanos","parkUntil","lock","lockInterruptibly","acquire","acquireShared",
        "acquireSharedInterruptibly","tryAcquire","tryAcquireShared","awaitConnection","acquireConnection",
        "beginTransaction","endTransaction","execute","nativeExecute","executeForCursorWindow"
    )
    private fun homeWatchdogMethod(name:String)=when(name){
        "Home resume stays exposed under an active offline snackbar with large text"->"testMethod"
        in homeWatchdogMethods->name
        else->null
    }
    private fun homeThreadReceipt(thread:Thread?,collectStack:Boolean)=buildJsonObject{
        put("available",thread!=null)
        if(thread!=null){
            put("state",thread.state.name)
            if(collectStack){
                val stack=thread.stackTrace
                val accepted=stack.mapNotNull{frame->
                    val alias=homeWatchdogClasses[frame.className]?:homeWatchdogClasses[frame.className.substringBefore('$')]
                    val method=homeWatchdogMethod(frame.methodName)
                    if(alias==null || method==null || frame.lineNumber<=0)null else buildJsonObject{
                        put("class",alias);put("method",method);put("line",frame.lineNumber)
                    }
                }
                put("totalFrames",stack.size)
                put("omittedFrames",stack.size-minOf(accepted.size,20))
                put("frames",JsonArray(accepted.take(20)))
            }
        }
    }
    private fun homeWatchdog(receipt:HomeTrace){
        if(!receipt.active.get())return
        val ui=receipt.uiThread.get()
        val same=ui===receipt.testThread
        fun snapshot(stack:Boolean)=buildJsonObject{
            put("stage",receipt.stage.get().name);put("elapsedJvmMs",receipt.elapsed())
            put("stackCollected",stack);put("sameThread",same)
            put("test",homeThreadReceipt(receipt.testThread,stack))
            put("ui",if(same)buildJsonObject{put("available",true);put("sameAsTest",true)}else homeThreadReceipt(ui,stack))
        }
        fun write(path:File,value:JsonObject){
            FileOutputStream(path).use{stream->
                stream.write(value.toString().toByteArray(Charsets.UTF_8))
                stream.flush();stream.fd.sync()
            }
        }
        val path=receipt.file("-watchdog.json")
        write(path,snapshot(false))
        if(!receipt.active.get())return
        val detail=snapshot(true)
        if(!receipt.active.get())return
        val pending=receipt.file("-watchdog.json.tmp")
        write(pending,detail)
        if(receipt.active.get()){
            java.nio.file.Files.move(pending.toPath(),path.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }else pending.delete()
    }
    // JUnit 4.13.2 applies smaller-order rules outside higher-order rules.
    // The same exact Home case only; no new UI callbacks or test time limit.
    @get:Rule(order=Int.MIN_VALUE) val homeTrace:TestWatcher=object:TestWatcher(){
        override fun starting(description:Description){
            if(description.className!="es.codeoverdose.gym.EditorRecreationTest" ||
                description.methodName!="Home resume stays exposed under an active offline snackbar with large text")return
            runCatching{
                val receipt=HomeTrace(Thread.currentThread(),TimeSource.Monotonic.markNow())
                homeTraceState=receipt
                homeStage(HomeStage.RULE_ENTER)
                val scheduler=Executors.newSingleThreadScheduledExecutor{r->Thread(r).apply{isDaemon=true}}
                receipt.scheduler=scheduler
                receipt.scheduled=scheduler.schedule({runCatching{homeWatchdog(receipt)}},60,TimeUnit.SECONDS)
            }
        }
        override fun finished(description:Description){
            homeStage(HomeStage.RULE_EXIT)
            homeTraceState?.let{receipt->
                receipt.active.set(false)
                runCatching{receipt.scheduled?.cancel(false);receipt.scheduler?.shutdown()}
            }
        }
    }
    class EditorApplication:GymApplication() {
        override fun createAuth()=AuthStore(object:CredentialVault {
            override fun read()=Account("owner","test@example.invalid","emulator-only","test",Long.MAX_VALUE)
            override fun write(value:Account){};override fun clear(){}
        })
        // These UI journeys never contact the production project.
        override fun createCloud(auth:AuthStore)=CloudClient(auth,"demo-gym-sync","http://127.0.0.1:1/v1")
        override fun createDatabase():GymDatabase {
            deleteDatabase("gym-native-v1.db")
            return GymDatabase(this).also { db ->
                db.local("language","es");db.local("theme","dark")
                db.replace("owner","routines",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/routines/routine",
                    obj("name" to text("Rutina original"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Sentadilla"),"type" to text("strength"),"sets" to int(1)))))),"2026-12-01T10:00:00Z")),true)
                db.replace("owner","sessions",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/sesiones_entrenamiento/session",
                    obj("userId" to text("owner"),"sessionId" to text("session"),"nombreEntrenamiento" to text("Sesión original"),"fecha" to timestamp(Instant.now()),"ejercicios" to arrayValue(emptyList())),"2026-12-01T10:00:00Z")),true)
            }
        }
    }
    // ActivityScenario matches lifecycle callbacks against its launch Intent.
    // Use the real notification filter from the start so setIntent(gym.rest)
    // in onNewIntent still lets Scenario observe the recreated Activity.
    private val nativeRule=ActivityScenarioRule<MainActivity>(
        android.content.Intent(ApplicationProvider.getApplicationContext(),MainActivity::class.java).setAction("gym.rest")
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
    @get:Rule val compose=AndroidComposeTestRule(nativeRule) { rule ->
        var current:MainActivity?=null;rule.scenario.onActivity{current=it};requireNotNull(current)
    }
    @Before fun initializeEditorFixture() {
        homeStage(HomeStage.FIXTURE_UI_BEGIN)
        compose.runOnUiThread {
            homeTraceState?.uiThread?.set(Thread.currentThread())
            homeStage(HomeStage.FIXTURE_UI_ENTER)
            homeStage(HomeStage.FIXTURE_ACTIVITY_BEGIN)
            val activity=compose.activity
            homeStage(HomeStage.FIXTURE_ACTIVITY_END);homeStage(HomeStage.FIXTURE_VM_BEGIN)
            val vm=androidx.lifecycle.ViewModelProvider(activity)[GymViewModel::class.java]
            homeStage(HomeStage.FIXTURE_VM_END);homeStage(HomeStage.FIXTURE_IDENTITY_BEGIN)
            check(vm.app is EditorApplication){"Unexpected synthetic editor fixture: ${vm.app.javaClass.simpleName}"}
            assertSame(org.robolectric.RuntimeEnvironment.getApplication(),vm.app)
            assertEquals("owner",vm.app.auth.account?.uid)
            homeStage(HomeStage.FIXTURE_IDENTITY_END);homeStage(HomeStage.FIXTURE_PRINT_BEGIN)
            println("Synthetic editor fixture worker=${System.getProperty("org.gradle.test.worker")} app=${vm.app.javaClass.simpleName}")
            homeStage(HomeStage.FIXTURE_PRINT_END);homeStage(HomeStage.FIXTURE_LANGUAGE_BEGIN)
            vm.language("es")
            homeStage(HomeStage.FIXTURE_LANGUAGE_END);homeStage(HomeStage.FIXTURE_DARK_BEGIN)
            vm.dark(true)
            homeStage(HomeStage.FIXTURE_DARK_END);homeStage(HomeStage.FIXTURE_DB_PREFS_BEGIN)
            assertEquals("es",vm.app.database.local("language"));assertEquals("dark",vm.app.database.local("theme"))
            homeStage(HomeStage.FIXTURE_DB_PREFS_END);homeStage(HomeStage.FIXTURE_VM_PREFS_BEGIN)
            assertEquals("es",vm.state.language);assertTrue(vm.state.dark)
            homeStage(HomeStage.FIXTURE_VM_PREFS_END);homeStage(HomeStage.FIXTURE_UI_EXIT)
        }
        homeStage(HomeStage.FIXTURE_UI_END)
        letInitialOfflineNoticeFinish()
        homeStage(HomeStage.FIXTURE_END)
    }
    // Called also after recreation: deliberately does not reset preferences.
    private fun letInitialOfflineNoticeFinish() {
        lateinit var vm:GymViewModel
        homeStage(HomeStage.INITIAL_VM_BEGIN)
        compose.runOnIdle {vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]}
        homeStage(HomeStage.INITIAL_VM_END);homeStage(HomeStage.INITIAL_SYNC_BEGIN)
        compose.waitUntil(5000){!vm.state.syncing}
        homeStage(HomeStage.INITIAL_SYNC_END);homeStage(HomeStage.INITIAL_IDLE_BEGIN)
        compose.waitForIdle()
        homeStage(HomeStage.INITIAL_IDLE_END)
        // These journeys intentionally have no server. Let the ordinary
        // transient offline snackbar finish before injecting touch gestures.
        homeStage(HomeStage.INITIAL_ADVANCE_BEGIN)
        compose.mainClock.advanceTimeBy(5000)
        homeStage(HomeStage.INITIAL_ADVANCE_END);homeStage(HomeStage.INITIAL_POST_IDLE_BEGIN)
        compose.waitForIdle()
        homeStage(HomeStage.INITIAL_POST_IDLE_END)
    }
    private fun recreateActivity() {
        homeStage(HomeStage.RECREATE_PRE_IDLE_BEGIN)
        compose.waitForIdle()
        homeStage(HomeStage.RECREATE_PRE_IDLE_END);homeStage(HomeStage.RECREATE_VM_BEGIN)
        val retained=compose.runOnIdle{androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]}
        homeStage(HomeStage.RECREATE_VM_END);homeStage(HomeStage.RECREATE_ADVANCE_BEGIN)
        compose.mainClock.advanceTimeBy(1000)
        homeStage(HomeStage.RECREATE_ADVANCE_END);homeStage(HomeStage.RECREATE_SECOND_IDLE_BEGIN)
        compose.waitForIdle()
        homeStage(HomeStage.RECREATE_SECOND_IDLE_END)
        // ActivityScenario drains the Android looper itself. Freeze Compose's
        // virtual frame clock while it does so, including active progress ripples.
        homeStage(HomeStage.RECREATE_FREEZE_BEGIN)
        val previous=compose.mainClock.autoAdvance;compose.mainClock.autoAdvance=false
        homeStage(HomeStage.RECREATE_FREEZE_END)
        try {
            homeStage(HomeStage.RECREATE_SCENARIO_BEGIN)
            compose.activityRule.scenario.recreate()
            homeStage(HomeStage.RECREATE_SCENARIO_END)
        } finally {
            homeStage(HomeStage.RECREATE_CLOCK_RESTORE_BEGIN)
            compose.mainClock.autoAdvance=previous
            homeStage(HomeStage.RECREATE_CLOCK_RESTORE_END)
        }
        homeStage(HomeStage.RECREATE_POST_IDLE_BEGIN)
        compose.waitForIdle()
        homeStage(HomeStage.RECREATE_POST_IDLE_END);homeStage(HomeStage.RECREATE_CHECK_BEGIN)
        compose.runOnIdle {
            assertSame(retained,androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java])
            assertSame(org.robolectric.RuntimeEnvironment.getApplication(),retained.app)
            assertEquals("owner",retained.app.auth.account?.uid)
        }
        homeStage(HomeStage.RECREATE_CHECK_END)
    }
    @Test fun `existing routine baseline and unsaved form survive Activity recreation`() {
        compose.onNodeWithText("Rutinas").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithContentDescription("Editar rutina").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Editar rutina").performClick()
        compose.onNode(hasSetTextAction() and hasText("Rutina original")).performTextReplacement("Rutina tras rotar")
        recreateActivity()
        compose.onNode(hasSetTextAction() and hasText("Rutina tras rotar")).assertExists()
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            assertEquals("routine",vm.editors.selection.value!!.id)
        }
    }
    @Test fun `leaving a changed routine asks first and leaving an untouched one does not`() {
        fun open() {
            compose.waitUntil(5000){compose.onAllNodesWithContentDescription("Editar rutina").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithContentDescription("Editar rutina").performClick()
        }
        compose.onNodeWithText("Rutinas").performClick();open()
        compose.onNode(hasSetTextAction() and hasText("Rutina original")).assertExists()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("¿Salir sin guardar?").assertDoesNotExist()
        compose.onNodeWithText("Rutinas").performClick();open()
        compose.onNode(hasSetTextAction() and hasText("Rutina original")).performTextReplacement("Rutina a medias")
        compose.runOnUiThread{compose.activity.onBackPressedDispatcher.onBackPressed()};compose.waitForIdle()
        compose.onNodeWithText("Seguir editando").performClick()
        compose.onNode(hasSetTextAction() and hasText("Rutina a medias")).assertExists()
        compose.runOnUiThread{compose.activity.onBackPressedDispatcher.onBackPressed()};compose.waitForIdle()
        compose.onNodeWithText("Salir sin guardar").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithText("Tus rutinas").fetchSemanticsNodes().isNotEmpty()}
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            assertEquals(0,vm.app.database.pending("owner").size)
        }
    }
    @Test fun `a rest notification never discards a changed routine without asking`() {
        lateinit var vm:GymViewModel
        compose.runOnIdle {
            vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            vm.start(vm.app.repository.routines("owner").single())
        }
        // Reading the screen also lets the paused main looper publish the draft.
        compose.waitUntil(5000){compose.onAllNodesWithText("Continuar entrenamiento").fetchSemanticsNodes().isNotEmpty()}
        compose.runOnIdle{assertNotNull(vm.state.draft)}
        compose.onNodeWithText("Rutinas").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithContentDescription("Editar rutina").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Editar rutina").performClick()
        compose.onNode(hasSetTextAction() and hasText("Rutina original")).performTextReplacement("Rutina a medias")
        compose.activityRule.scenario.onActivity {
            val intent=android.content.Intent(it,MainActivity::class.java).setAction("gym.rest")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("capture",vm.app.database.draft("owner")!!.getValue("captureId").jsonPrimitive.content)
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it,intent)
        }
        compose.waitUntil(5000){compose.onAllNodesWithText("¿Salir sin guardar?").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Seguir editando").performClick()
        compose.onNode(hasSetTextAction() and hasText("Rutina a medias")).assertExists()
        compose.runOnIdle{assertEquals("routine-edit",vm.editors.screen.value)}
    }
    @Test fun `saved session correction text survives Activity recreation`() {
        compose.onNodeWithText("Historial").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithText("Sesión original").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Sesión original").performScrollTo().performClick()
        compose.onNodeWithText("Corregir").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Sesión original")).performTextReplacement("Corrección tras rotar")
        recreateActivity()
        compose.onNodeWithText("Corregir entrenamiento").assertExists()
        compose.onNode(hasSetTextAction() and hasText("Corrección tras rotar")).assertExists()
    }
    @Test fun `repeated alarm clicks route once per event and rotation preserves later navigation`() {
        var capture=""
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            vm.start(vm.app.repository.routines("owner").single())
            capture=vm.app.database.draft("owner")!!.getValue("captureId").jsonPrimitive.content
        }
        repeat(2) {
            compose.activityRule.scenario.onActivity {
                val intent=android.content.Intent(it,MainActivity::class.java).setAction("gym.rest")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("capture",capture)
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it,intent)
            }
            compose.waitUntil(5000){compose.onAllNodesWithText("Entrenamiento").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Entrenamiento").assertExists()
            compose.onNodeWithContentDescription("Volver").performClick()
        }
        compose.onNodeWithText("Rutinas").performClick()
        compose.onNodeWithText("Tus rutinas").assertExists()
        recreateActivity()
        compose.onNodeWithText("Tus rutinas").assertExists()
    }
    @Test fun `preserved draft resumes from Home after reload and recreation`() {
        compose.onNodeWithText("Rutinas").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithText("Entrenar").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Entrenar").performScrollTo().performClick()
        val bodyweight=hasSetTextAction() and hasText("Peso corporal, kg (opcional)")
        compose.waitUntil(5000){compose.onAllNodes(bodyweight).fetchSemanticsNodes().isNotEmpty()}
        compose.onNode(bodyweight).performScrollTo().performTextReplacement("70")
        var capture=""
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            capture=vm.app.database.draft("owner")!!.getValue("captureId").jsonPrimitive.content
        }
        compose.onNodeWithContentDescription("Volver").performClick()
        recreateActivity()
        letInitialOfflineNoticeFinish()
        compose.onNodeWithText("Hoy").assertIsSelected()
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            assertEquals("home",vm.editors.screen.value)
            assertEquals(str(capture),vm.state.draft?.get("captureId"))
            assertEquals(str(capture),vm.app.database.draft("owner")?.get("captureId"))
        }
        // The primary action can be below the initially composed Home items.
        // Discover it through the actual LazyColumn before using its node.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Continuar entrenamiento"))
        compose.onNodeWithText("Continuar entrenamiento").performScrollTo().assertIsDisplayed()
            .performTouchInput { click(center) }
        compose.waitUntil(5000){compose.onAllNodesWithText("Entrenamiento").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Entrenamiento").assertIsDisplayed()
        compose.onNode(bodyweight).performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText,
                androidx.compose.ui.text.AnnotatedString("70")))
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            assertEquals("session",vm.editors.screen.value)
            assertEquals(str(capture),vm.state.draft?.get("captureId"))
            vm.refresh()
        }
        letInitialOfflineNoticeFinish()
        recreateActivity()
        letInitialOfflineNoticeFinish()
        compose.onNodeWithText("Entrenamiento").assertIsDisplayed()
        compose.onNode(bodyweight).performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText,
                androidx.compose.ui.text.AnnotatedString("70")))
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            assertEquals("session",vm.editors.screen.value)
            assertEquals(str(capture),vm.app.database.draft("owner")?.get("captureId"))
        }
    }
    @Test @Config(qualifiers="w320dp-h640dp-port-mdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun `Home resume stays exposed under an active offline snackbar with large text`() {
        val originalScale=org.robolectric.RuntimeEnvironment.getFontScale()
        try {
            homeStage(HomeStage.FONT_SET_BEGIN)
            org.robolectric.RuntimeEnvironment.setFontScale(1.5f)
            homeStage(HomeStage.FONT_SET_END)
            recreateActivity()
            letInitialOfflineNoticeFinish()
            homeStage(HomeStage.CONFIG_BEGIN)
            assertEquals(320,compose.activity.resources.configuration.screenWidthDp)
            assertEquals(320f,compose.onRoot().fetchSemanticsNode().boundsInRoot.width/compose.density.density,0.5f)
            assertEquals(1.5f,compose.density.fontScale,0.001f)
            homeStage(HomeStage.CONFIG_END);homeStage(HomeStage.ROUTINES_TAP_BEGIN)
            compose.onNodeWithText("Rutinas").performClick()
            homeStage(HomeStage.ROUTINES_TAP_END)
            compose.waitUntil(5000){compose.onAllNodesWithText("Tus rutinas").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Tus rutinas").assertIsDisplayed()
            homeStage(HomeStage.ROUTINES_VISIBLE);homeStage(HomeStage.TRAIN_TAP_BEGIN)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Entrenar"))
            compose.onNodeWithText("Entrenar").performScrollTo().assertIsDisplayed().performClick()
            homeStage(HomeStage.TRAIN_TAP_END)
            val bodyweight=hasSetTextAction() and hasText("Peso corporal, kg (opcional)")
            compose.waitUntil(5000){compose.onAllNodesWithText("Entrenamiento").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Entrenamiento").assertIsDisplayed()
            homeStage(HomeStage.WORKOUT_VISIBLE);homeStage(HomeStage.BODYWEIGHT_BEGIN)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Peso corporal, kg (opcional)"))
            compose.onNode(bodyweight).performScrollTo().assertIsDisplayed().performTextReplacement("70")
            homeStage(HomeStage.BODYWEIGHT_END);homeStage(HomeStage.CAPTURE_BEGIN)
            var capture=""
            compose.runOnIdle {
                val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
                capture=vm.app.database.draft("owner")!!.getValue("captureId").jsonPrimitive.content
            }
            homeStage(HomeStage.CAPTURE_END);homeStage(HomeStage.BACK_BEGIN)
            compose.onNodeWithContentDescription("Volver").performClick()
            homeStage(HomeStage.BACK_END);homeStage(HomeStage.NOTICE_BEGIN)
            val notice="Sin conexión. Tus cambios se conservan en este dispositivo."
            compose.runOnIdle {
                androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java].message(notice)
            }
            homeStage(HomeStage.NOTICE_END)
            val dismiss=SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)
            compose.waitUntil(5000){compose.onAllNodes(dismiss).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Hoy").assertIsSelected()
            compose.onNodeWithText(notice).assertIsDisplayed()
            homeStage(HomeStage.SNACKBAR_VISIBLE);homeStage(HomeStage.GEOMETRY_BEGIN)
            val resume=compose.onNodeWithText("Continuar entrenamiento").assertIsDisplayed().assertIsEnabled()
            val bounds=resume.fetchSemanticsNode().boundsInRoot
            val viewport=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.width>0 && bounds.height>0 && bounds.left>=viewport.left && bounds.right<=viewport.right &&
                bounds.top>=viewport.top && bounds.bottom<=viewport.bottom)
            val overlays=compose.onAllNodes(dismiss).fetchSemanticsNodes().map { it.boundsInRoot }
            assertTrue(overlays.isNotEmpty())
            assertTrue(overlays.none { it.width>0 && it.height>0 && it.contains(bounds.center) })
            homeStage(HomeStage.LAYOUTS_BEGIN)
            val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            resume.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue(layouts.isNotEmpty())
            val labelLayouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            val label=compose.onNode(hasText("Continuar entrenamiento") and
                SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult),useUnmergedTree=true)
            label.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(labelLayouts) }
            fun layoutEvidence(results:List<androidx.compose.ui.text.TextLayoutResult>)=results.joinToString { result ->
                "text=${result.layoutInput.text.text}, size=${result.size}, constraints=${result.layoutInput.constraints}, " +
                    "fontSize=${result.layoutInput.style.fontSize}, lineHeight=${result.layoutInput.style.lineHeight}, " +
                    "density=${result.layoutInput.density.density}, fontScale=${result.layoutInput.density.fontScale}, " +
                    "lines=${result.lineCount}, widthOverflow=${result.didOverflowWidth}, heightOverflow=${result.didOverflowHeight}, " +
                    "paragraph=${result.multiParagraph.width}x${result.multiParagraph.height}, " +
                    "lineBounds=${(0 until result.lineCount).map { line -> listOf(result.getLineLeft(line),result.getLineTop(line),result.getLineRight(line),result.getLineBottom(line)) }}"
            }
            println("GYM_HOME_A11Y_NATIVE: ${layoutEvidence(layouts)}")
            assertTrue("Workout action text overflow; button=$bounds, viewport=$viewport, label=${label.fetchSemanticsNode().boundsInRoot}; " +
                "merged=${layoutEvidence(layouts)}; unmerged=${layoutEvidence(labelLayouts)}\n${compose.onRoot().printToString()}",
                layouts.none { it.hasVisualOverflow })
            homeStage(HomeStage.LAYOUTS_END)
            // One real Resume touch while the notice is still visible. No scroll
            // or test-only dismissal is used to expose this primary action.
            compose.onNodeWithText(notice).assertIsDisplayed()
            homeStage(HomeStage.RESUME_BEGIN)
            resume.performTouchInput { click(center) }
            homeStage(HomeStage.RESUME_END)
            compose.waitUntil(5000){compose.onAllNodesWithText("Entrenamiento").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Entrenamiento").assertIsDisplayed()
            homeStage(HomeStage.RETURN_VISIBLE);homeStage(HomeStage.DRAFT_BEGIN)
            compose.onNode(bodyweight).performScrollTo().assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText,
                    androidx.compose.ui.text.AnnotatedString("70")))
            compose.runOnIdle {
                val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
                assertEquals("session",vm.editors.screen.value)
                assertEquals(str(capture),vm.state.draft?.get("captureId"))
                assertEquals(str(capture),vm.app.database.draft("owner")?.get("captureId"))
            }
            homeStage(HomeStage.DRAFT_END)
        } finally {
            homeStage(HomeStage.FONT_RESTORE_BEGIN)
            org.robolectric.RuntimeEnvironment.setFontScale(originalScale)
            homeStage(HomeStage.FONT_RESTORE_END)
        }
    }
    @Test fun `database invalidation does not reenter auth while a UI write holds the database monitor`() {
        val vm=compose.runOnIdle{androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]}
        val app=vm.app
        val db=app.database
        val scope=app.auth.scope()
        assertEquals("owner",scope.uid)
        val pendingBefore=db.pending(scope.uid)
        // Prove the actual production subscriber is registered and has
        // delivered a DB-only invalidation, not an explicit VM refresh.
        val actualMain=compose.runOnUiThread{
            val looper=checkNotNull(android.os.Looper.myLooper())
            assertSame(android.os.Looper.getMainLooper(),looper)
            db.setting(scope.uid,"rest.default.duration","37",true)
            looper
        }
        fun awaitMarker(expected:Long,requireSubscription:Boolean){
            check(expected in setOf(37L,43L) && requireSubscription==(expected==37L))
            val started=TimeSource.Monotonic.markNow()
            val states=mutableListOf<JsonObject>()
            val previous=mutableMapOf<String,JsonObject>()
            var last:JsonObject?=null
            var polls=0
            fun observe(phase:String):Boolean{
                check(phase in setOf("before-due-main","after-due-main"))
                val state=vm.state
                val count=db.changes.subscriptionCount.value
                val main=android.os.Looper.getMainLooper()===actualMain
                val shape=buildJsonObject{
                    put("phase",phase);put("subscriptionCount",count)
                    put("subscriptionMatch",count==1)
                    put("dbMarkerMatch",db.setting(scope.uid,"rest.default.duration")==expected.toString())
                    put("vmMarkerMatch",state.restDefaultDuration==expected)
                    put("vmKnownDuration",state.restDefaultDuration?.takeIf{it in setOf(37L,41L,43L)}?.let(::JsonPrimitive)?:JsonNull)
                    put("ownerMatch",state.account?.uid==scope.uid)
                    put("generationMatch",state.ownerGeneration==scope.generation)
                    put("busy",state.busy);put("syncing",state.syncing);put("actualMain",main)
                }
                val receipt=shape.with("elapsedJvmMs" to JsonPrimitive(started.elapsedNow().inWholeMilliseconds.coerceAtLeast(0L)))
                last=receipt
                if(previous[phase]!=shape && states.size<7)states+=receipt
                previous[phase]=shape
                // The original exact predicates, including count=1 for the
                // pre-rendezvous marker; no explicit reload or weaker gate.
                return (!requireSubscription || count==1) && state.restDefaultDuration==expected &&
                    state.ownerGeneration==scope.generation && !state.busy && !state.syncing
            }
            try{
                compose.waitUntil(5000){
                    polls++;observe("before-due-main")
                    assertSame(actualMain,android.os.Looper.getMainLooper())
                    // In this paused Robolectric venue only, service tasks
                    // already due on the actual main Handler. No time advance,
                    // frames, runToEndOfTasks, or drain during the lock test.
                    org.robolectric.Shadows.shadowOf(actualMain).idle()
                    observe("after-due-main")
                }
            }catch(failure:Throwable){
                runCatching{
                    val trace=states.toMutableList().apply{last?.let{if(lastOrNull()!=it)add(it)}}
                    val root=File(requireNotNull(System.getProperty("gym.repositoryRoot")))
                    val file=File(root,"android/app/build/test-results/testDebugUnitTest/db-invalidation-marker-"+expected+".json")
                    file.parentFile!!.mkdirs()
                    val diagnostic=buildJsonObject{
                        put("expectedMarker",expected);put("polls",polls)
                        put("elapsedJvmMs",started.elapsedNow().inWholeMilliseconds.coerceAtLeast(0L))
                        put("states",JsonArray(trace))
                    }
                    FileOutputStream(file).use{stream->
                        stream.write(diagnostic.toString().toByteArray(Charsets.UTF_8));stream.flush();stream.fd.sync()
                    }
                }
                throw failure
            }
        }
        awaitMarker(37L,requireSubscription=true)
        compose.waitForIdle()
        assertEquals(1,db.changes.subscriptionCount.value)
        val authHeld=CountDownLatch(1)
        val returned=CountDownLatch(1)
        val finished=CountDownLatch(1)
        val writerCompleted=AtomicBoolean(false)
        val returnedWhileHeld=AtomicBoolean(false)
        val observed=AtomicReference<Pair<String?,String>?>(null)
        val workerFailure=AtomicReference<Throwable?>(null)
        val helper=Thread {
            try {
                app.auth.withScope(scope){
                    authHeld.countDown()
                    // On the old inline collector the UI writer blocks
                    // acquiring auth. Release on timeout WITHOUT entering
                    // DB, so this regression fails safely, not by deadlock.
                    if(returned.await(5,TimeUnit.SECONDS) && writerCompleted.get()){
                        returnedWhileHeld.set(true)
                        observed.set(db.atomic{
                            db.local("theme") to db.setting(scope.uid,"rest.default.duration")
                        })
                    }
                }
            }catch(failure:Throwable){workerFailure.set(failure)}
            finally{finished.countDown()}
        }.apply{isDaemon=true}
        try {
            compose.runOnUiThread{
                // Start the helper from the existing actual UI callback:
                // no unrelated queued UI callback can run before the write.
                helper.start()
                assertTrue("Synthetic auth holder did not acquire scope",authHeld.await(5,TimeUnit.SECONDS))
                synchronized(db){
                    vm.dark(false)
                    assertFalse(vm.state.dark)
                    // Multiple DB-only invalidations may conflate, but the
                    // queued reload must observe the final committed value.
                    db.setting(scope.uid,"rest.default.duration","41",true)
                    db.setting(scope.uid,"rest.default.duration","43",true)
                }
                // Signal only after the actual DB monitor was released.
                writerCompleted.set(true)
                returned.countDown()
            }
            assertTrue("Synthetic auth holder did not finish",finished.await(6,TimeUnit.SECONDS))
            workerFailure.get()?.let{throw AssertionError("Synthetic auth holder failed",it)}
            assertTrue("UI DB writer reentered auth instead of returning while auth was held",returnedWhileHeld.get())
            assertEquals("light" to "43",observed.get())
            // Helper has finished and released auth before servicing the
            // due Main Handler here; the actual rendezvous was unchanged.
            awaitMarker(43L,requireSubscription=false)
            compose.runOnIdle{
                assertEquals(scope.uid,vm.state.account?.uid)
                assertEquals(scope.generation,vm.state.ownerGeneration)
                assertTrue(app.auth.isCurrent(scope.uid,scope.generation))
                assertFalse(vm.state.dark)
                assertEquals("light",db.local("theme"))
                assertEquals("43",db.setting(scope.uid,"rest.default.duration"))
                assertEquals(43L,vm.state.restDefaultDuration)
                assertEquals(pendingBefore,db.pending(scope.uid))
            }
        }finally{
            // Do not strand the helper if a prior UI assertion failed.
            returned.countDown()
            if(helper.isAlive)helper.join(6000)
            assertFalse("Synthetic auth helper remained alive",helper.isAlive)
        }
    }
    @Test fun `save completion after recreation leaves one new routine intent`() {
        val queued=CountDownLatch(1);val release=CountDownLatch(1)
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            vm.app.repository.onQueued={queued.countDown();check(release.await(30,TimeUnit.SECONDS))}
        }
        try {
            compose.onNodeWithText("Rutinas").performClick()
            compose.onNodeWithContentDescription("Crear rutina").performClick()
            compose.onNode(hasSetTextAction() and hasText("Nombre de la rutina")).performTextInput("Nueva persistente")
            compose.onNode(hasSetTextAction() and hasText("Nombre del ejercicio")).performTextInput("Sentadilla")
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Guardar rutina"))
            compose.onNodeWithText("Guardar rutina").performClick()
            assertTrue(queued.await(10,TimeUnit.SECONDS))
            recreateActivity()
            release.countDown()
            compose.waitUntil(5000){compose.onAllNodesWithText("Tus rutinas").fetchSemanticsNodes().isNotEmpty()}
            compose.runOnIdle {
                val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
                assertEquals(1,vm.app.database.pending("owner").count{it.kind=="routine.save"})
            }
        } finally {release.countDown()}
    }
}
