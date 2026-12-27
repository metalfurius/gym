package es.codeoverdose.gym

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModelProvider
import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The actual screen and persisted capture, with the existing synthetic loopback-only app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=EditorRecreationTest.EditorApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoTrainingTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var model:GymViewModel
    private fun vm()=model
    private fun settle() {compose.runOnIdle{model=ViewModelProvider(compose.activity)[GymViewModel::class.java]};compose.waitUntil(5000){!model.state.syncing};compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()}
    private fun show(title:String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title,substring=true))
    }
    private fun touch(node:SemanticsNodeInteraction) {
        node.performScrollTo().assertIsDisplayed().assertIsEnabled()
        val b=node.fetchSemanticsNode().boundsInRoot
        val root=compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("Touch target must be at least 48dp: $b",b.width>=48*compose.density.density && b.height>=48*compose.density.density)
        assertTrue(b.left>=root.left && b.top>=root.top && b.right<=root.right && b.bottom<=root.bottom)
        val overlays=compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes()
        assertTrue(overlays.none{it.boundsInRoot.contains(b.center)})
        node.performTouchInput{click(center)};compose.waitForIdle()
    }
    private fun input(description:String)=compose.onNode(hasSetTextAction() and hasContentDescription(description))
    private fun body(title:String)=compose.onNode(hasSetTextAction() and hasText(title))
    private fun verifyValue(node:SemanticsNodeInteraction,value:String) {
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(value)))
    }
    private fun replace(node:SemanticsNodeInteraction,value:String) {
        touch(node);node.assertIsFocused().performTextReplacement(value);verifyValue(node,value)
    }
    private fun hideIme() {
        compose.activityRule.scenario.onActivity { a->a.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(a.window.decorView.windowToken,0) }
        compose.waitForIdle()
    }
    private fun scopedCapture():JsonObject=vm().app.database.draft("owner")!!
    private fun exerciseTraining(width:Float,scale:Float,english:Boolean=false) {
        fun l(es:String,en:String)=if(english)en else es
        val bodyTitle=l("Peso corporal, kg (opcional)","Bodyweight, kg (optional)")
        val original=RuntimeEnvironment.getFontScale()
        try {
            settle()
            compose.mainClock.advanceTimeBy(1000);compose.waitForIdle()
            RuntimeEnvironment.setFontScale(scale)
            val auto=compose.mainClock.autoAdvance;compose.mainClock.autoAdvance=false
            try{compose.activityRule.scenario.recreate()}finally{compose.mainClock.autoAdvance=auto}
            settle()
            assertEquals(width,compose.onRoot().fetchSemanticsNode().boundsInRoot.width/compose.density.density,.5f)
            assertEquals(scale,compose.density.fontScale,.001f)
            if(english) {
                compose.onNodeWithText("Ajustes").performTouchInput{click(center)}
                show("Tema oscuro");compose.onNode(isToggleable()).performScrollTo().assertIsOn().performTouchInput{click(center)}
                show("Idioma: Español");compose.onNodeWithText("Idioma: Español").performScrollTo().assertIsDisplayed().performTouchInput{click(center)}
                compose.onNodeWithText("English").assertIsDisplayed().performTouchInput{click(center)};compose.waitForIdle()
                compose.runOnIdle{assertEquals("en",vm().state.language);assertFalse(vm().state.dark)}
            }
            compose.onNodeWithText(l("Rutinas","Routines")).performTouchInput{click(center)}
            show(l("Entrenar","Train"));touch(compose.onNodeWithText(l("Entrenar","Train")))
            val capture=scopedCapture()["captureId"]
            show(bodyTitle);replace(body(bodyTitle),"70");hideIme()
            show("Sentadilla")
            val load=input(l("Ejercicio 1, Serie 1, Carga kg","Exercise 1, Set 1, Load kg"));val reps=input(l("Ejercicio 1, Serie 1, Repeticiones","Exercise 1, Set 1, Repetitions"))
            replace(load,"12,5");hideIme();replace(reps,"8");hideIme()
            verifyValue(load,"12,5");verifyValue(reps,"8")
            compose.runOnIdle {
                val d=scopedCapture();val row=d.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject
                assertEquals(capture,d["captureId"]);assertEquals(str("70"),d["bodyweight"]);assertEquals(str("12,5"),row["weight"]);assertEquals(str("8"),row["reps"])
            }
            // Actual rest row, not a fake control or inferred visual arc.
            touch(compose.onNode(hasClickAction() and hasText("00:00")))
            compose.onNode(hasSetTextAction() and hasText(l("Duración, segundos","Duration, seconds"))).performTextReplacement("45")
            compose.onNodeWithText(l("Iniciar descanso","Start rest")).assertIsDisplayed().performTouchInput{click(center)}
            compose.waitUntil(5000){vm().state.rest?.duration==45L}
            show(l("Descanso en curso","Rest in progress"))
            val gauge=compose.onNodeWithContentDescription(l("Descanso restante","Remaining rest")).assertIsDisplayed()
            fun fraction()=gauge.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            assertTrue(fraction()>0f && fraction()<=1f)
            touch(compose.onNodeWithContentDescription(l("Pausar o reanudar","Pause or resume")))
            compose.waitUntil(5000){vm().state.rest?.running==false}
            compose.onNodeWithText(l("Descanso en pausa","Rest paused")).assertIsDisplayed()
            val frozen=fraction();compose.mainClock.advanceTimeBy(1000);compose.waitForIdle();assertEquals(frozen,fraction(),.0001f)
            touch(compose.onNodeWithContentDescription(l("Pausar o reanudar","Pause or resume")))
            compose.waitUntil(5000){vm().state.rest?.running==true}
            compose.onNodeWithText(l("Descanso en curso","Rest in progress")).assertIsDisplayed()
            touch(compose.onNodeWithContentDescription(l("Cancelar descanso","Cancel rest")))
            compose.waitUntil(5000){vm().state.rest==null}
            assertEquals(capture,scopedCapture()["captureId"])
            show(bodyTitle);body(bodyTitle).performScrollTo().assertIsDisplayed();verifyValue(body(bodyTitle),"70")
        } finally {RuntimeEnvironment.setFontScale(original)}
    }
    @Test @Config(qualifiers="w320dp-h640dp-port-mdpi")
    fun `compact Crono real load reps bodyweight and timer controls remain usable at large text`()=exerciseTraining(320f,1.5f)
    @Test @Config(qualifiers="w411dp-h891dp-port-mdpi")
    fun `normal light English Crono real load reps bodyweight and timer controls remain usable`()=exerciseTraining(411f,1f,english=true)
}
