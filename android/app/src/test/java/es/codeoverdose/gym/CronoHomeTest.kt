package es.codeoverdose.gym

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.height
import androidx.lifecycle.ViewModelProvider
import es.codeoverdose.gym.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Actual MainActivity/Home with the existing isolated, loopback-only account.
 * These component geometry/touch checks do not substitute for installed QA. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=EditorRecreationTest.EditorApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoHomeTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val originalScale=RuntimeEnvironment.getFontScale()
    private fun model()=ViewModelProvider(compose.activity)[GymViewModel::class.java]
    private val longName="Rutina real de fuerza con un nombre deliberadamente largo · espalda, piernas y movilidad. ".repeat(5)
    private fun settle() {
        lateinit var vm:GymViewModel
        compose.runOnUiThread {vm=model()}
        compose.waitUntil(5000){!vm.state.syncing}
        compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
    }
    @Before fun prepare() {
        settle()
        val vm=compose.runOnIdle{model()}
        // The refresh completion flag alone does not guarantee that asynchronous
        // DB reload has applied the expected routine to this exact model.
        compose.waitUntil(5000){vm.state.routines.singleOrNull()?.let {
            it.id=="routine" && it.fields.string("name")=="Rutina original"
        }==true}
        compose.runOnIdle {
            check(vm.app is EditorRecreationTest.EditorApplication)
            assertSame(RuntimeEnvironment.getApplication(),vm.app)
            assertEquals("owner",vm.app.auth.account?.uid)
            val routine=vm.state.routines.single()
            assertEquals("routine",routine.id)
            vm.app.database.replace("owner","sessions",emptyList(),true)
            vm.app.database.atomic {
                // Complete wire payload; the synthetic operation is a conflict,
                // not a malformed pending routine accidentally seen by reload.
                vm.app.database.enqueue("owner","home-pending","routine.save","routine",obj("userId" to str("owner"),"fields" to routine.fields))
                vm.app.database.stateOperation("home-pending","owner","conflict","Synthetic review required")
            }
            vm.start(routine)
        }
        compose.waitUntil(5000){vm.state.draft!=null && vm.state.pending.singleOrNull()?.status=="conflict" && vm.state.confirmed.isEmpty() && vm.state.complete}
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
        compose.waitUntil(5000){vm.state.complete==complete && vm.state.confirmed.isEmpty()}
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
    private fun exercise(width:Float,fontScale:Float) {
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
    @Test @Config(qualifiers="w320dp-h640dp-port-mdpi")
    fun `compact Home keeps actual action and review visible with long names in both languages and themes`()=exercise(320f,1.5f)
    @Test @Config(qualifiers="w411dp-h891dp-port-mdpi")
    fun `normal Home preserves real resume and truthful empty week in both languages and themes`()=exercise(411f,1f)
    @Test @Config(qualifiers="w320dp-h740dp-port-mdpi")
    fun `Home at two hundred percent wraps actual names rather than clipping critical actions`()=exercise(320f,2f)
}
