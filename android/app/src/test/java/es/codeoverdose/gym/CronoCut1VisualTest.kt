package es.codeoverdose.gym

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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real Compose presentation, synthetic immutable readings. These component
 * cases do NOT claim an IME, lifecycle, alarm, saved-workout or Pixel journey.
 * The existing CronoTraining/NativeRealTimerJourney gates remain unchanged. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoTrainingJourney.CronoApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoCut1VisualTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val initial=RestState("owner","cut1-synthetic",0,0,"cut1-generation",86400,0,0,0,true,false,1,true)
    private lateinit var vm:GymViewModel
    private lateinit var fixtureRoutine:WireDocument
    private fun fixtureReady():Boolean {
        val state=vm.state
        val generation=state.ownerGeneration ?: return false
        return vm.app is CronoTrainingJourney.CronoApplication && state.account?.uid=="owner" &&
            vm.app.auth.isCurrent("owner",generation) && !state.syncing && !state.busy &&
            state.routines.map{it.id}==listOf("crono-routine")
    }
    @Before fun settleApplication() {
        compose.runOnUiThread{vm=ViewModelProvider(compose.activity)[GymViewModel::class.java]}
        // A completed sync flag is not proof of the owner-scoped async
        // routine load. Wait for the exact known fixture and current scope.
        compose.waitUntil(5000){fixtureReady()}
        compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(fixtureReady())
            fixtureRoutine=vm.state.routines.single()
            assertEquals("crono-routine",fixtureRoutine.id)
        }
    }
    private fun render(width:Int,scale:Float=1f,english:Boolean=false,dark:Boolean=true,content:@Composable ((String,String)->String)->Unit) {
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
        assertFalse("Text must not overflow: $text",result.hasVisualOverflow)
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
    @Test fun `collapsed configuration recovers space and disclosure never changes captured values`() {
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
    @Test fun `compact disclosure preserves the whole persisted capture until an explicit original choice`() {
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
                assertTrue(fixtureReady());assertNull(vm.state.draft)
                vm.start(fixtureRoutine)
            }
            compose.waitUntil(5000){vm.state.draft!=null}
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
                compose.waitUntil(5000){vm.state.draft==null && fixtureReady()}
                compose.waitForIdle()
                compose.onNodeWithTag("exercise-configuration-toggle-0").assertDoesNotExist()
            }
        }}
    }
    @Test fun `console preserves every maximum-time digit targets and true large-text wrapping in both schemes and languages`() {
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
    @Test fun `pin and actual row stay equal and comparable geometry stays stable through expiry`() {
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
