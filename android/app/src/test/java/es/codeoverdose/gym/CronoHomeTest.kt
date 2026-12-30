package es.codeoverdose.gym

import android.app.Application
import android.content.ContextWrapper
import android.os.Looper
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModelProvider
import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.JsonObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID
import java.time.Instant

/** Own physical SQLite fixture, never delete/close another app's DB. */
class CronoHomeFixtureApplication:GymApplication() {
    private var ownedDatabase:GymDatabase?=null
    lateinit var fixtureDirectory:File;private set
    override fun createAuth()=AuthStore(object:CredentialVault {
        override fun read()=Account("owner","crono-home@example.invalid","emulator-only","test",Long.MAX_VALUE)
        override fun write(value:Account){};override fun clear(){}
    })
    override fun createCloud(auth:AuthStore)=CloudClient(auth,"demo-gym-sync","http://127.0.0.1:1/v1")
    override fun createDatabase():GymDatabase {
        check(ownedDatabase==null)
        fixtureDirectory=File(cacheDir,"crono-home-${UUID.randomUUID()}").apply{check(mkdirs())}
        val isolated=object:ContextWrapper(this){override fun getDatabasePath(name:String)=File(fixtureDirectory,name)}
        return GymDatabase(isolated).also{db->
            ownedDatabase=db
            check(File(db.writableDatabase.path).parentFile?.canonicalFile==fixtureDirectory.canonicalFile)
            db.local("language","es");db.local("theme","dark")
            db.replace("owner","routines",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/routines/routine",
                obj("name" to text("Rutina original"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Sentadilla"),"type" to text("strength"),"sets" to int(1)))))),"2026-12-01T10:00:00Z")),true)
            db.replace("owner","sessions",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/sesiones_entrenamiento/session",
                obj("userId" to text("owner"),"sessionId" to text("session"),"nombreEntrenamiento" to text("Sesión original"),"fecha" to timestamp(Instant.now()),"ejercicios" to arrayValue(emptyList())),"2026-12-01T10:00:00Z")),true)
        }
    }
    // Test Application teardown, after Activity rule cleanup; close only
    // the helper this Application constructed, not a fixed/shared path.
    override fun onTerminate(){try{ownedDatabase?.close();ownedDatabase=null}finally{super.onTerminate()}}
}

/** Actual MainActivity/Home, own synthetic DB; one concrete case per worker.
 * Component checks do not substitute for installed QA. */
abstract class CronoHomeJourney {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val originalScale=RuntimeEnvironment.getFontScale()
    private fun model()=ViewModelProvider(compose.activity)[GymViewModel::class.java]
    private val longName="Rutina real de fuerza con un nombre deliberadamente largo · espalda, piernas y movilidad. ".repeat(5)
    private fun facts(vm:GymViewModel,expectedDraft:JsonObject?,expectedPending:List<PendingOperation>,
        expectedComplete:Boolean,expectedConfirmed:List<WireDocument>):Map<String,Boolean> {
        val state=vm.state;val app=vm.app;val generation=state.ownerGeneration
        val actual:Application=RuntimeEnvironment.getApplication()
        val correctApp=app is CronoHomeFixtureApplication && app===actual
        val rawRoutines=if(correctApp)app.database.documents("owner","routines") else emptyList()
        val snapshot=if(correctApp)app.database.snapshot("owner","sessions") else null
        return linkedMapOf("actualApplication" to correctApp,"actualOwnDatabase" to (correctApp &&
            File(app.database.writableDatabase.path).parentFile?.canonicalFile==(app as CronoHomeFixtureApplication).fixtureDirectory.canonicalFile),
            "account" to (state.account?.uid=="owner" && app.auth.account?.uid=="owner"),
            "generation" to (generation!=null && app.auth.isCurrent("owner",generation)),
            "syncSettled" to !state.syncing,"notBusy" to !state.busy,
            "rawRoutine" to (rawRoutines.singleOrNull()?.let{it.id=="routine" && it.fields.string("name")=="Rutina original"}==true),
            "vmRoutineEqualsRaw" to (state.routines==rawRoutines),
            "rawDraftExpected" to (correctApp && app.database.draft("owner")==expectedDraft),"vmDraftExpected" to (state.draft==expectedDraft),
            "rawPendingExpected" to (correctApp && app.database.pending("owner")==expectedPending),"vmPendingExpected" to (state.pending==expectedPending),
            "rawConfirmedExpected" to (correctApp && app.database.documents("owner","sessions")==expectedConfirmed),
            "vmConfirmedExpected" to (state.confirmed==expectedConfirmed),"vmSessionsExpected" to (state.sessions==expectedConfirmed),
            "rawCompletenessExpected" to (snapshot?.complete==expectedComplete),"vmCompletenessExpected" to (state.complete==expectedComplete),
            "observationMatches" to (snapshot!=null && state.observed==snapshot.observedAt),
            "noRest" to (correctApp && state.rest==null && app.timer.state()==null))
    }
    private fun drainDueMain()=Shadows.shadowOf(Looper.getMainLooper()).idle()
    private fun awaitFacts(phase:String,vm:GymViewModel,expectedDraft:JsonObject?,expectedPending:List<PendingOperation>,
        expectedComplete:Boolean,expectedConfirmed:List<WireDocument>) {
        var latest=emptyMap<String,Boolean>()
        try {
            // Existing five-second wall-clock budget. Compose waitUntil
            // advances finite frames; drain only already-due Android Main
            // posts as in the passing training journey (no future time).
            compose.waitUntil(5000){
                drainDueMain()
                latest=compose.runOnUiThread{facts(vm,expectedDraft,expectedPending,expectedComplete,expectedConfirmed)}
                latest.values.all{it}
            }
        } catch(failure:Throwable){throw AssertionError("Home readiness $phase: $latest",failure)}
    }
    private fun settle() {
        val vm=compose.runOnUiThread{model()}
        val expected=compose.runOnUiThread{
            val actual:Application=RuntimeEnvironment.getApplication()
            check(vm.app is CronoHomeFixtureApplication && vm.app===actual)
            val db=vm.app.database
            Triple(db.draft("owner"),db.pending("owner"),db.snapshot("owner","sessions").complete) to db.documents("owner","sessions")
        }
        awaitFacts("settle",vm,expected.first.first,expected.first.second,expected.first.third,expected.second)
        drainDueMain();compose.mainClock.advanceTimeBy(5000);drainDueMain();compose.waitForIdle()
        compose.runOnIdle {
            val observed=facts(vm,expected.first.first,expected.first.second,expected.first.third,expected.second)
            assertTrue("Home settled facts: $observed",observed.values.all{it})
        }
    }
    @Before fun prepare() {
        settle()
        val vm=compose.runOnIdle{model()}
        val expected=compose.runOnIdle {
            check(vm.app is CronoHomeFixtureApplication)
            assertSame(RuntimeEnvironment.getApplication(),vm.app);assertEquals("owner",vm.app.auth.account?.uid)
            val routine=vm.state.routines.single()
            assertEquals("routine",routine.id);assertEquals("Rutina original",routine.fields.string("name"))
            assertNull(vm.state.draft);assertTrue(vm.state.pending.isEmpty())
            vm.app.database.replace("owner","sessions",emptyList(),true)
            val payload=obj("userId" to str("owner"),"fields" to routine.fields)
            vm.app.database.atomic {
                vm.app.database.enqueue("owner","home-pending","routine.save","routine",payload)
                vm.app.database.stateOperation("home-pending","owner","conflict","Synthetic review required")
            }
            vm.start(routine)
            val db=vm.app.database;val captured=checkNotNull(db.draft("owner"));val queued=db.pending("owner")
            assertEquals("owner",captured["userId"].contentOrNull());assertEquals("Rutina original",captured["routineName"].contentOrNull())
            assertEquals("routine",captured["routineId"].contentOrNull())
            assertTrue(db.snapshot("owner","sessions").complete && db.documents("owner","sessions").isEmpty())
            assertEquals(1,queued.size);val op=queued.single()
            assertEquals("owner",op.owner);assertEquals("home-pending",op.id);assertEquals("routine.save",op.kind)
            assertEquals("routine",op.entity);assertEquals(payload,op.payload);assertEquals("conflict",op.status)
            captured to queued
        }
        awaitFacts("prepared exact draft/conflict/empty complete history",vm,expected.first,expected.second,true,emptyList())
        settle()
    }
    @After fun restoreFont() {RuntimeEnvironment.setFontScale(originalScale)}
    private fun scale(value:Float) {
        RuntimeEnvironment.setFontScale(value)
        compose.waitForIdle()
        val auto=compose.mainClock.autoAdvance;compose.mainClock.autoAdvance=false
        try {compose.activityRule.scenario.recreate()}finally {compose.mainClock.autoAdvance=auto}
        settle()
        assertEquals(value,compose.density.fontScale,.001f)
    }
    private fun textFits(tag:String) {
        val results=mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(tag,useUnmergedTree=true).performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(results)}
        assertTrue(results.isNotEmpty())
        results.forEach { result ->
            assertFalse("Text width overflow: $tag",result.didOverflowWidth)
            assertFalse("Text height overflow: $tag",result.didOverflowHeight)
            assertTrue((0 until result.lineCount).none{result.isLineEllipsized(it)})
            assertEquals(result.layoutInput.text.length,result.getLineEnd(result.lineCount-1,visibleEnd=false))
        }
    }
    private fun top() {compose.onNodeWithTag("home-content").performScrollToIndex(0);compose.waitForIdle()}
    private fun verifyHero(language:String,dark:Boolean,complete:Boolean,initialStatusFits:Boolean) {
        val vm=compose.runOnIdle{model()}
        compose.runOnIdle{
            vm.language(language);vm.dark(dark)
            // Two real cache observations with the same confirmed rows and
            // outstanding conflict: completeness must not be inferred from queue.
            vm.app.database.replace("owner","sessions",emptyList(),complete)
        }
        val expectedFixture=compose.runOnUiThread{checkNotNull(vm.app.database.draft("owner")) to vm.app.database.pending("owner")}
        assertEquals(1,expectedFixture.second.size);assertEquals("conflict",expectedFixture.second.single().status)
        awaitFacts("history completeness=$complete",vm,expectedFixture.first,expectedFixture.second,complete,emptyList())
        compose.waitForIdle();top()
        val action=compose.onNodeWithTag("home-training-action").assertIsDisplayed().assertIsEnabled()
        val before=action.fetchSemanticsNode().boundsInRoot
        val statusBefore=compose.onNodeWithTag("home-sync-notice").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.runOnIdle{model().draftChange{it.with("routineName" to str(longName))}}
        compose.waitForIdle()
        val after=action.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val statusNode=compose.onNodeWithTag("home-sync-notice").assertIsDisplayed()
        val status=statusNode.fetchSemanticsNode().boundsInRoot
        // Unclipped layout bounds catch content outside the viewport; clipped
        // semantic rectangles alone could turn a partial notice into a pass.
        val actionLayout=action.getUnclippedBoundsInRoot()
        val statusLayout=statusNode.getUnclippedBoundsInRoot()
        val viewport=compose.onNodeWithTag("home-content").getUnclippedBoundsInRoot()
        assertEquals(before,after);assertEquals(statusBefore,status)
        assertTrue(actionLayout.height.value>=64f)
        assertTrue(actionLayout.left>=viewport.left && actionLayout.right<=viewport.right &&
            actionLayout.top>=viewport.top && actionLayout.bottom<=viewport.bottom)
        assertTrue(statusLayout.top>=actionLayout.bottom)
        if(initialStatusFits)assertTrue(statusLayout.bottom<=viewport.bottom)
        val expected=if(language=="es")"1 cambio local · revisa la sincronización en Ajustes" else "1 local change · review sync in Settings"
        compose.onNodeWithText(expected).assertIsDisplayed()
        val incompleteLabel=if(language=="es")"Historial incompleto" else "Incomplete history"
        if(complete)compose.onNodeWithText(incompleteLabel).assertDoesNotExist()
        else compose.onNodeWithText(incompleteLabel).assertExists()
        // The real full string remains in the hero and wraps, not a placeholder
        // or a maxLines/ellipsis summary. It may naturally extend below the fold.
        compose.onNodeWithTag("home-routine-name",useUnmergedTree=true).assertTextEquals(longName)
        textFits("home-routine-name")
        if(!initialStatusFits) {
            // At 200% genuine wrapping may require ordinary vertical scrolling,
            // not a smaller font or a cap on the review message.
            statusNode.performScrollTo().assertIsDisplayed()
            val reached=statusNode.getUnclippedBoundsInRoot()
            assertTrue(reached.top>=viewport.top && reached.bottom<=viewport.bottom)
            top()
        }
        val manual=if(language=="es")"No se pudo sincronizar: error manual de prueba" else "Could not sync: synthetic manual error"
        compose.runOnIdle{model().message(manual)}
        compose.waitUntil(5000){compose.onAllNodesWithText(manual).fetchSemanticsNodes().isNotEmpty()}
        val message=compose.onNodeWithText(manual,useUnmergedTree=true).assertIsDisplayed()
        val messageBounds=message.fetchSemanticsNode().boundsInRoot
        assertTrue(messageBounds.width>0f && messageBounds.height>0f)
        val dismiss=SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        val overlays=compose.onAllNodes(dismiss).fetchSemanticsNodes().map{it.boundsInRoot}
        assertTrue("Actual nonempty dismissible snackbar enclosing the message is required",
            overlays.any{it.width>0f && it.height>0f && it.overlaps(messageBounds)})
        val currentAction=action.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val currentActionLayout=action.getUnclippedBoundsInRoot()
        assertEquals(currentActionLayout,action.getBoundsInRoot())
        assertTrue(currentActionLayout.top>=viewport.top && currentActionLayout.bottom<=viewport.bottom)
        assertTrue((overlays+messageBounds).none{it.overlaps(currentAction)})
        // At the required 320/150 and normal targets, both complete blocks
        // remain visible under the real error overlay, not just the hit point.
        if(initialStatusFits) {
            val currentStatus=statusNode.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val currentStatusLayout=statusNode.getUnclippedBoundsInRoot()
            assertEquals(currentStatusLayout,statusNode.getBoundsInRoot())
            assertTrue(currentStatusLayout.top>=viewport.top && currentStatusLayout.bottom<=viewport.bottom)
            assertTrue((overlays+messageBounds).none{it.overlaps(currentStatus)})
            if(!complete)compose.onNodeWithText(incompleteLabel).assertIsDisplayed()
        }
        compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
        compose.onNodeWithTag("home-content").performScrollToNode(hasTestTag("home-week-progress"))
        compose.onNodeWithTag("home-week-progress").assert(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo,ProgressBarRangeInfo(0f,0f..1f)))
        compose.onNodeWithTag("home-week-progress-fill",useUnmergedTree=true).assertDoesNotExist()
        val zeroCopy=if(language=="es")"Ningún entrenamiento confirmado en los datos disponibles esta semana."
            else "No confirmed workouts in the available data this week."
        compose.onNodeWithTag("home-content").performScrollToNode(hasText(zeroCopy))
        compose.onNodeWithText(zeroCopy).assertIsDisplayed()
        // Restore the short name before the next same-position comparison.
        top();compose.runOnIdle{model().draftChange{it.with("routineName" to str("Rutina original"))}};compose.waitForIdle()
    }
    protected fun exercise(width:Float,fontScale:Float) {
        scale(fontScale)
        assertEquals(width,compose.onRoot().fetchSemanticsNode().boundsInRoot.width/compose.density.density,.5f)
        listOf(Triple("es",true,false),Triple("es",false,true),Triple("en",false,false),Triple("en",true,true)).forEach{(language,dark,complete)->
            verifyHero(language,dark,complete,fontScale<2f)
        }
        top()
        val original=compose.runOnIdle{model().app.database.draft("owner")!!}
        compose.onNodeWithTag("home-training-action").performTouchInput{click(center)}
        compose.waitUntil(5000){model().editors.screen.value=="session"}
        compose.onNodeWithText("Workout").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(original,model().app.database.draft("owner"))
            assertEquals(original,model().state.draft)
            assertEquals(1,model().state.pending.size)
            assertEquals("conflict",model().state.pending.single().status)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoHomeFixtureApplication::class,qualifiers="w320dp-h640dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoHomeTest:CronoHomeJourney() {
    @Test fun `compact Home keeps actual action and review visible with long names in both languages and themes`()=exercise(320f,1.5f)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoHomeFixtureApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoHomeNormalTest:CronoHomeJourney() {
    @Test fun `normal Home preserves real resume and truthful empty week in both languages and themes`()=exercise(411f,1f)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoHomeFixtureApplication::class,qualifiers="w320dp-h740dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoHomeLargeTextTest:CronoHomeJourney() {
    @Test fun `Home at two hundred percent wraps actual names rather than clipping critical actions`()=exercise(320f,2f)
}
