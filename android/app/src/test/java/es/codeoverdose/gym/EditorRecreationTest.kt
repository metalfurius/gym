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
import java.util.concurrent.TimeUnit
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
        RULE_ENTER,RULE_EXIT,FIXTURE_UI_BEGIN,FIXTURE_UI_END,FIXTURE_END,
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
    private var homeTraceActive=false
    private var homeTraceStart:TimeMark?=null
    private fun homeStage(stage:HomeStage) {
        if(!homeTraceActive)return
        // A receipt write failure must never prevent genuine UI assertions
        // or the existing clock/font restoration in finally.
        runCatching {
            val root=File(requireNotNull(System.getProperty("gym.repositoryRoot")))
            val file=File(root,"android/app/build/test-results/testDebugUnitTest/home-a11y-stages.jsonl")
            file.parentFile!!.mkdirs()
            val elapsed=requireNotNull(homeTraceStart).elapsedNow().inWholeMilliseconds.coerceAtLeast(0L)
            FileOutputStream(file,stage!=HomeStage.RULE_ENTER).use { stream ->
                stream.write(("{\"stage\":\""+stage.name+"\",\"elapsedJvmMs\":"+elapsed+"}\n").toByteArray(Charsets.UTF_8))
                stream.flush();stream.fd.sync()
            }
        }
    }
    // JUnit 4.13.2 applies smaller-order rules outside higher-order rules.
    // Enter before the unchanged Compose/Activity rule, exit after teardown.
    @get:Rule(order=Int.MIN_VALUE) val homeTrace:TestWatcher=object:TestWatcher() {
        override fun starting(description:Description) {
            homeTraceActive=description.methodName=="Home resume stays exposed under an active offline snackbar with large text"
            if(homeTraceActive)runCatching{homeTraceStart=TimeSource.Monotonic.markNow();homeStage(HomeStage.RULE_ENTER)}
                .onFailure{homeTraceActive=false}
        }
        override fun finished(description:Description) {homeStage(HomeStage.RULE_EXIT)}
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
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            check(vm.app is EditorApplication){"Unexpected synthetic editor fixture: ${vm.app.javaClass.simpleName}"}
            assertSame(org.robolectric.RuntimeEnvironment.getApplication(),vm.app)
            assertEquals("owner",vm.app.auth.account?.uid)
            println("Synthetic editor fixture worker=${System.getProperty("org.gradle.test.worker")} app=${vm.app.javaClass.simpleName}")
            vm.language("es");vm.dark(true)
            assertEquals("es",vm.app.database.local("language"));assertEquals("dark",vm.app.database.local("theme"))
            assertEquals("es",vm.state.language);assertTrue(vm.state.dark)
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
