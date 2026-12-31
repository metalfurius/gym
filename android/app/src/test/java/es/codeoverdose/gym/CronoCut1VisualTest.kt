package es.codeoverdose.gym

import android.app.Application
import android.content.ContextWrapper
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.ViewModelProvider
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.Capture
import es.codeoverdose.gym.domain.elapsedText
import es.codeoverdose.gym.timer.*
import kotlinx.serialization.json.*
import es.codeoverdose.gym.ui.*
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

/** Own physical SQLite fixture, never delete/close another app's DB. */
class CronoCut1FixtureApplication:GymApplication() {
    private var ownedDatabase:GymDatabase?=null
    lateinit var fixtureDirectory:File;private set
    override fun createAuth()=AuthStore(object:CredentialVault {
        override fun read()=Account("owner","crono-cut1@example.invalid","emulator-only","test",Long.MAX_VALUE)
        override fun write(value:Account){};override fun clear(){}
    })
    override fun createCloud(auth:AuthStore)=CloudClient(auth,"demo-gym-sync","http://127.0.0.1:1/v1")
    override fun createDatabase():GymDatabase {
        check(ownedDatabase==null)
        fixtureDirectory=File(cacheDir,"crono-cut1-${UUID.randomUUID()}").apply{check(mkdirs())}
        val isolated=object:ContextWrapper(this){override fun getDatabasePath(name:String)=File(fixtureDirectory,name)}
        return GymDatabase(isolated).also{db->
            ownedDatabase=db
            check(File(db.writableDatabase.path).parentFile?.canonicalFile==fixtureDirectory.canonicalFile)
            db.local("language","es");db.local("theme","dark")
            db.replace("owner","routines",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/routines/crono-routine",
                obj("name" to text("Rutina Crono"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Sentadilla"),"type" to text("strength"),"sets" to int(1)))))),"2026-12-01T10:00:00Z")),true)
            db.replace("owner","sessions",emptyList(),true)
        }
    }
    // Test Application teardown, after Activity rule cleanup; close only
    // the helper this Application constructed, not a fixed/shared path.
    override fun onTerminate(){try{ownedDatabase?.close();ownedDatabase=null}finally{super.onTerminate()}}
}

/** Real Compose components, synthetic readings, no installed/physical claim.
 * One case per concrete class using the current forkEvery=1 policy. */
abstract class CronoCut1VisualJourney {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val initial=RestState("owner","cut1-synthetic",0,0,"cut1-generation",86400,0,0,0,true,false,1,true)
    private lateinit var vm:GymViewModel
    private lateinit var fixtureRoutine:WireDocument
    private var matrix="fixture setup"
    private fun facts(vm:GymViewModel,expectedDraft:JsonObject?,expectedPending:List<PendingOperation>,
        expectedComplete:Boolean,expectedConfirmed:List<WireDocument>):Map<String,Boolean> {
        val state=vm.state;val app=vm.app;val generation=state.ownerGeneration
        val actual:Application=RuntimeEnvironment.getApplication()
        val correctApp=app is CronoCut1FixtureApplication && app===actual
        val rawRoutines=if(correctApp)app.database.documents("owner","routines") else emptyList()
        val snapshot=if(correctApp)app.database.snapshot("owner","sessions") else null
        return linkedMapOf("actualApplication" to correctApp,"actualOwnDatabase" to (correctApp &&
            File(app.database.writableDatabase.path).parentFile?.canonicalFile==(app as CronoCut1FixtureApplication).fixtureDirectory.canonicalFile),
            "account" to (state.account?.uid=="owner" && app.auth.account?.uid=="owner"),
            "generation" to (generation!=null && app.auth.isCurrent("owner",generation)),
            "syncSettled" to !state.syncing,"notBusy" to !state.busy,
            "rawRoutine" to (rawRoutines.singleOrNull()?.let{it.id=="crono-routine" && it.fields.string("name")=="Rutina Crono"}==true),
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
        } catch(failure:Throwable){throw AssertionError("Cut1 readiness $phase: $latest",failure)}
    }
    private fun cut1Facts(draft:JsonObject?=null)=facts(vm,draft,emptyList(),true,emptyList())
    private fun awaitCut1(phase:String,draft:JsonObject?=null)=awaitFacts(phase,vm,draft,emptyList(),true,emptyList())
    @Before fun settleApplication() {
        compose.runOnUiThread{vm=ViewModelProvider(compose.activity)[GymViewModel::class.java]}
        awaitCut1("initial owner/routine/raw and VM state")
        drainDueMain();compose.mainClock.advanceTimeBy(5000);drainDueMain();compose.waitForIdle()
        compose.runOnIdle {
            val observed=cut1Facts();assertTrue("Cut1 settled: $observed",observed.values.all{it})
            fixtureRoutine=vm.state.routines.single();assertEquals("crono-routine",fixtureRoutine.id)
        }
    }
    private fun render(width:Int,scale:Float=1f,english:Boolean=false,dark:Boolean=true,content:@Composable ((String,String)->String)->Unit) {
        matrix="width=${width}dp scale=$scale language=${if(english)"EN" else "ES"} theme=${if(dark)"dark" else "light"}"
        compose.runOnUiThread {
            compose.activity.setContent {
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,scale)) {
                    MaterialTheme(colorScheme=if(dark)CronoDark else CronoLight) {
                        Surface(Modifier.width(width.dp)) { content { es,en->if(english)en else es } }
                    }
                }
            }
        }
        compose.waitForIdle()
    }
    private fun completeText(node:SemanticsNodeInteraction,scale:Float,singleLine:Boolean=false):TextLayoutResult {
        val text=node.fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        val layouts=mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
        assertEquals(1,layouts.size)
        val result=layouts.single()
        val detail="$matrix; text=$text; size=${result.size}; constraints=${result.layoutInput.constraints}; " +
            "fontSize=${result.layoutInput.style.fontSize}; density=${result.layoutInput.density.density}; " +
            "fontScale=${result.layoutInput.density.fontScale}; lines=${result.lineCount}; " +
            "widthOverflow=${result.didOverflowWidth}; heightOverflow=${result.didOverflowHeight}; " +
            "paragraph=${result.multiParagraph.width}x${result.multiParagraph.height}; intrinsic=${result.multiParagraph.maxIntrinsicWidth}; " +
            "lineBounds=${(0 until result.lineCount).map{listOf(result.getLineLeft(it),result.getLineTop(it),result.getLineRight(it),result.getLineBottom(it))}}"
        assertFalse("Text must not overflow: $detail",result.hasVisualOverflow)
        assertEquals(scale,result.layoutInput.density.fontScale,.001f)
        assertEquals(text.length,result.getLineEnd(result.lineCount-1,true))
        assertTrue((0 until result.lineCount).none{result.isLineEllipsized(it)})
        if(singleLine)assertEquals(1,result.lineCount)
        return result
    }
    @OptIn(ExperimentalTestApi::class)
    private fun fullyVisibleBounds(node:SemanticsNodeInteraction):DpRect {
        node.assertIsDisplayed()
        val clipped=node.getBoundsInRoot()
        val unclipped=node.getUnclippedBoundsInRoot()
        assertEquals("Actual component must be fully visible, not just a stable clipped rectangle",unclipped,clipped)
        return unclipped
    }
    private fun target(label:String) {
        val bounds=fullyVisibleBounds(compose.onNodeWithContentDescription(label).assertIsEnabled())
        assertTrue(bounds.width>=48.dp && bounds.height>=48.dp)
    }
    protected fun collapsedConfiguration() {
        var mode by mutableStateOf("two_hand");var load by mutableStateOf("external")
        val changes=mutableListOf<Pair<String,String>>()
        render(411) { l->
            Column(Modifier.padding(14.dp)) {
                // Source-equivalent baseline: two original 40dp Material
                // choices, in the original panel's 12dp-spaced Column.
                Column(Modifier.testTag("configuration-source-baseline"),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Choice("two_hand",listOf("two_hand" to "Dos manos"),"Modo",{})
                    Choice("external",listOf("external" to "Carga externa"),"Carga",{})
                }
                CronoExerciseConfiguration("cut1",0,mode,load,l,true,
                    onMode={mode=it;changes.add("mode" to it)},onLoad={load=it;changes.add("load" to it)})
            }
        }
        val baseline=compose.onNodeWithTag("configuration-source-baseline").fetchSemanticsNode().boundsInRoot.height
        val collapsed=compose.onNodeWithTag("exercise-configuration-0").fetchSemanticsNode().boundsInRoot.height
        assertTrue("Configuration must recover at least 40dp at 411/100",(baseline-collapsed)/compose.density.density>=40f)
        val toggle=compose.onNodeWithTag("exercise-configuration-toggle-0")
        repeat(2){toggle.performTouchInput{click(center)}}
        assertTrue(changes.isEmpty());assertEquals("two_hand",mode);assertEquals("external",load)
        toggle.performTouchInput{click(center)}
        // Only selecting the same original Choice actions changes a value.
        compose.onNode(hasText("Modo: Dos manos") and hasAnyAncestor(hasTestTag("exercise-configuration-0")))
            .performTouchInput{click(center)}
        compose.onNodeWithText("Una mano").performTouchInput{click(center)}
        // The old source baseline has this label too; scope the actual
        // original Choice inside the new disclosure, not its summary.
        compose.onNode(hasText("Carga: Carga externa") and hasAnyAncestor(hasTestTag("exercise-configuration-0")))
            .performTouchInput{click(center)}
        compose.onNodeWithText("Peso corporal").performTouchInput{click(center)}
        assertEquals(listOf("mode" to "one_hand","load" to "bodyweight"),changes)
        toggle.performTouchInput{click(center)}
        assertEquals("one_hand",mode);assertEquals("bodyweight",load)
    }
    protected fun persistedDisclosure() {
        fun draft()=checkNotNull(vm.app.database.draft("owner"))
        fun checkDraft(expected:JsonObject) {
            compose.runOnIdle {
                assertEquals(expected,draft())
                assertEquals(expected,vm.state.draft)
            }
        }
        listOf(false,true).forEach { english->listOf(false,true).forEach { dark->
            fun l(es:String,en:String)=if(english)en else es
            compose.runOnIdle {
                val observed=cut1Facts();assertTrue("Cut1 start ready: $observed",observed.values.all{it});assertNull(vm.state.draft)
                vm.start(fixtureRoutine)
            }
            val initialDraft=compose.runOnUiThread{draft()}
            assertEquals("owner",initialDraft.getValue("userId").jsonPrimitive.content)
            assertEquals("crono-routine",initialDraft.getValue("routineId").jsonPrimitive.content)
            awaitCut1("initial exact draft publication",initialDraft)
            try {
                compose.runOnIdle {
                    vm.set(0,0,"weight","12,5");vm.set(0,0,"reps","8")
                }
                val before=draft()
                val capture=before.getValue("captureId").jsonPrimitive.content
                checkDraft(before)
                render(320,1.5f,english,dark) { label->
                    // The fixture stays mounted through discard's null
                    // publication. Never dereference a removed/new draft.
                    vm.state.draft?.takeIf{it["captureId"]?.jsonPrimitive?.contentOrNull==capture}?.let{current->
                        val exercise=current.getValue("exercises").jsonArray[0].jsonObject
                        Column(Modifier.padding(horizontal=34.dp)) {
                            CronoExerciseConfiguration(capture,0,exercise.getValue("mode").jsonPrimitive.content,exercise.getValue("load").jsonPrimitive.content,
                                label,true,onMode={vm.exercise(0,"mode",it)},onLoad={vm.exercise(0,"load",it)})
                        }
                    }
                }
                val toggle=compose.onNodeWithTag("exercise-configuration-toggle-0").assertIsDisplayed().assertIsEnabled()
                val collapsedBounds=toggle.fetchSemanticsNode().boundsInRoot
                assertTrue(collapsedBounds.width/compose.density.density>=48f && collapsedBounds.height/compose.density.density>=48f)
                completeText(compose.onNodeWithText(l("Modo: Dos manos · Carga: Carga externa","Mode: Two hands · Load: External load"),useUnmergedTree=true),1.5f)
                checkDraft(before)
                toggle.performTouchInput{click(center)};checkDraft(before)
                toggle.performTouchInput{click(center)};checkDraft(before)
                toggle.performTouchInput{click(center)};checkDraft(before)
                val mode=compose.onNodeWithText(l("Modo: Dos manos","Mode: Two hands")).assertIsDisplayed().assertIsEnabled()
                val load=compose.onNodeWithText(l("Carga: Carga externa","Load: External load")).assertIsDisplayed().assertIsEnabled()
                listOf(mode,load).forEach { node->
                    val bounds=node.fetchSemanticsNode().boundsInRoot
                    assertTrue(bounds.width/compose.density.density>=48f && bounds.height/compose.density.density>=48f)
                }
                mode.performTouchInput{click(center)};checkDraft(before)
                compose.onNodeWithText(l("Una mano","One hand")).performTouchInput{click(center)}
                val afterMode=Capture.editExercise(before,0){it.with("mode" to str("one_hand"))}
                checkDraft(afterMode)
                load.performTouchInput{click(center)};checkDraft(afterMode)
                compose.onNodeWithText(l("Peso corporal","Bodyweight")).performTouchInput{click(center)}
                val afterLoad=Capture.editExercise(afterMode,0){it.with("load" to str("bodyweight"))}
                checkDraft(afterLoad)
                toggle.performTouchInput{click(center)};checkDraft(afterLoad)
                completeText(compose.onNodeWithText(l("Modo: Una mano · Carga: Peso corporal","Mode: One hand · Load: Bodyweight"),useUnmergedTree=true),1.5f)
            } finally {
                compose.runOnIdle{assertTrue(vm.discardDraft());assertNull(vm.app.database.draft("owner"))}
                awaitCut1("discard publication")
                compose.waitForIdle()
                compose.onNodeWithTag("exercise-configuration-toggle-0").assertDoesNotExist()
            }
        }}
    }
    protected fun maximumTime() {
        listOf(Triple(411,1f,36f),Triple(320,1.5f,26f),Triple(320,2f,28f)).forEach { (width,scale,minSize)->
            listOf(false,true).forEach { english->listOf(false,true).forEach { dark->
                val actions=mutableListOf<RestOperation>()
                render(width,scale,english,dark) { l->
                    CronoRestConsole(initial,RestReading(0,86400000),l,true,actions::add,{fail("No adjust without tap")},{fail("No default without tap")})
                }
                val counter=compose.onNodeWithTag("rest-pinned-counter",useUnmergedTree=true).assertIsDisplayed().assertTextEquals("1440:00")
                assertTrue(completeText(counter,scale,true).layoutInput.style.fontSize.value>=minSize)
                completeText(compose.onNodeWithTag("rest-pinned-measured",useUnmergedTree=true),scale)
                target(if(english)"Pause rest" else "Pausar descanso")
                target(if(english)"Rest options" else "Opciones de descanso")
                val c=counter.fetchSemanticsNode().boundsInRoot
                val controls=compose.onNodeWithTag("rest-pinned-controls").fetchSemanticsNode().boundsInRoot
                if(scale>1.5f)assertTrue("Large text must wrap the control layout",controls.top>=c.bottom)
                else assertTrue("Supported ordinary/compact sizes keep one numeric/action row",controls.top<c.bottom && controls.bottom>c.top)
                assertTrue(actions.isEmpty())
            }}
        }
    }
    protected fun missingAlertPermission() {
        listOf(1.5f to false,1.5f to true,2f to false,1f to true).forEach { (scale,english)->
            fun l(es:String,en:String)=if(english)en else es
            var issue by mutableStateOf<RestAlertIssue?>(RestAlertIssue.NOTIFICATIONS);var fixes=0
            val sample=RestReading(3000,42000)
            render(320,scale,english) { label->
                CronoRestConsole(initial.copy(duration=45),sample,label,true,{},{},{},issue,{fixes++})
            }
            val silent=l("Sin notificaciones: el descanso no avisará al terminar.","Notifications are off: the rest will end silently.")
            val shown=completeText(compose.onNodeWithText(silent,useUnmergedTree=true),scale)
            // Lines may wrap only between words, never inside one.
            (0 until shown.lineCount-1).forEach{line->assertTrue("$matrix: broken word",silent[shown.getLineEnd(line)-1]==' ')}
            val action=compose.onNodeWithText(l("Activar","Turn on")).assertIsEnabled()
            val bounds=fullyVisibleBounds(action);assertTrue(bounds.width>=48.dp && bounds.height>=48.dp)
            action.performTouchInput{click(center)};compose.runOnIdle{assertEquals(1,fixes)}
            // The counter and its controls stay complete beside the notice.
            completeText(compose.onNodeWithTag("rest-pinned-counter"),scale,true)
            target(l("Pausar descanso","Pause rest"));target(l("Opciones de descanso","Rest options"))
            compose.runOnUiThread{issue=RestAlertIssue.EXACT_ALARMS};compose.waitForIdle()
            completeText(compose.onNodeWithText(l("Sin alarmas exactas: el aviso puede retrasarse.","Exact alarms are off: the alert may be late."),useUnmergedTree=true),scale)
            compose.runOnUiThread{issue=null};compose.waitForIdle()
            compose.onNodeWithTag("rest-alert-notice").assertDoesNotExist()
        }
    }
    protected fun sharedPinRow() {
        listOf(false,true).forEach { english->listOf(false,true).forEach { dark->
            fun l(es:String,en:String)=if(english)en else es
            var rest by mutableStateOf(initial.copy(duration=45))
            var sample by mutableStateOf(RestReading(0,45000))
            val actions=mutableListOf<RestOperation>();var adjusted=0;var defaultEdits=0
            compose.runOnIdle{vm.language(if(english)"en" else "es")}
            render(320,1.5f,english,dark) { label->
                Column {
                    CronoRestConsole(rest,sample,label,true,actions::add,{adjusted++},{defaultEdits++})
                    Column(Modifier.padding(horizontal=34.dp)) {
                        // Real production row plus same immutable sample; no
                        // new clock, no writes and no invented running timer.
                        CronoSetRow(vm,0,0,obj("weight" to str("12,5"),"reps" to str("8"),"rest" to str("00:00")),
                            bodyLoad=false,enabled=true,restEnabled=true,active=rest,reading=rememberUpdatedState<RestReading?>(sample),
                            onRest={operation,_->actions.add(operation)})
                    }
                }
            }
            val pin=compose.onNodeWithTag("rest-pinned-console")
            val row=compose.onNodeWithTag("crono-set-row-0-0")
            val rowAction=l("Ejercicio 1, Serie 1, Control descanso","Exercise 1, Set 1, Rest control")
            val control=compose.onNodeWithContentDescription(rowAction).assertIsEnabled()
            val firstPin=fullyVisibleBounds(pin)
            val firstRow=fullyVisibleBounds(row)
            val firstControl=fullyVisibleBounds(control)
            val states=listOf(
                Triple(rest,RestReading(8000,37000),l("Descanso en curso","Rest in progress")),
                Triple(rest.copy(running=false),RestReading(8000,37000),l("Descanso en pausa","Rest paused")),
                Triple(rest,RestReading(45000,0),l("Descanso cumplido","Rest complete")),
                Triple(rest,RestReading(58000,0),l("Descanso cumplido","Rest complete")))
            states.forEach { (next,reading,status)->
                compose.runOnUiThread{rest=next;sample=reading};compose.waitForIdle()
                compose.onNodeWithText(status).assertIsDisplayed()
                assertEquals(firstPin,fullyVisibleBounds(pin))
                assertEquals(firstRow,fullyVisibleBounds(row))
                assertEquals(firstControl,fullyVisibleBounds(control))
                val remaining=elapsedText(reading.remainingSeconds)
                val measured=elapsedText(reading.measuredSeconds)
                listOf("rest-pinned-counter","rest-row-counter-0-0").forEach { tag->
                    val node=compose.onNodeWithTag(tag,useUnmergedTree=true).assertIsDisplayed().assertTextEquals(remaining)
                    completeText(node,1.5f,true)
                }
                val rowMeasured=compose.onNodeWithTag("rest-row-measured-0-0",useUnmergedTree=true)
                    .assertTextEquals(l("Medido: ","Measured: ")+measured)
                completeText(rowMeasured,1.5f)
                compose.onNodeWithTag("rest-pinned-measured",useUnmergedTree=true)
                    .assertTextEquals(l("Medido: ","Measured: ")+measured+l(" · Ej. 1, serie 1"," · Ex. 1, set 1"))
                target(rowAction)
                assertTrue(actions.isEmpty())
            }
            assertEquals(0,adjusted);assertEquals(0,defaultEdits)
            control.performTouchInput{click(center)}
            compose.onNodeWithContentDescription(l("Finalizar descanso","Finish rest")).performTouchInput{click(center)}
            assertEquals(listOf(RestOperation.FINISH,RestOperation.FINISH),actions)
            fun menu(label:String) {
                compose.onNodeWithContentDescription(l("Opciones de descanso","Rest options")).performTouchInput{click(center)}
                compose.onNodeWithText(label).performTouchInput{click(center)}
            }
            menu(l("Cambiar duración de este descanso","Change this rest duration"));menu(l("Cambiar predeterminado","Change default"))
            menu(l("Reiniciar descanso","Restart rest"));menu(l("Cancelar descanso","Cancel rest"))
            assertEquals(1,adjusted);assertEquals(1,defaultEdits)
            assertEquals(listOf(RestOperation.FINISH,RestOperation.FINISH,RestOperation.RESTART,RestOperation.CANCEL),actions)
        }}
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoCut1FixtureApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoCut1VisualTest:CronoCut1VisualJourney() {
    @Test fun `collapsed configuration recovers space and disclosure never changes captured values`()=collapsedConfiguration()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoCut1FixtureApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoCut1DisclosureVisualTest:CronoCut1VisualJourney() {
    @Test fun `compact disclosure preserves the whole persisted capture until an explicit original choice`()=persistedDisclosure()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoCut1FixtureApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoCut1MaximumTimeVisualTest:CronoCut1VisualJourney() {
    @Test fun `console preserves every maximum-time digit targets and true large-text wrapping in both schemes and languages`()=maximumTime()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoCut1FixtureApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoCut1SharedRowVisualTest:CronoCut1VisualJourney() {
    @Test fun `pin and actual row stay equal and comparable geometry stays stable through expiry`()=sharedPinRow()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoCut1FixtureApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoCut1AlertPermissionVisualTest:CronoCut1VisualJourney() {
    @Test fun `a rest that cannot alert says so beside its complete counter`()=missingAlertPermission()
}
