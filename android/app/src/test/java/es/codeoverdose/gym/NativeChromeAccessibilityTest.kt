package es.codeoverdose.gym

import android.content.res.Configuration
import android.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Synthetic/offline only, using the same test application as the editor journeys. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=EditorRecreationTest.EditorApplication::class)
class NativeChromeAccessibilityTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private fun model()=ViewModelProvider(compose.activity)[GymViewModel::class.java]
    @Before fun initialLoad() {
        lateinit var vm:GymViewModel
        compose.runOnUiThread{
            vm=model();check(vm.app is EditorRecreationTest.EditorApplication){"Unexpected synthetic chrome fixture: ${vm.app.javaClass.simpleName}"}
            assertSame(RuntimeEnvironment.getApplication(),vm.app)
            assertEquals("owner",vm.app.auth.account?.uid)
            println("Synthetic chrome fixture worker=${System.getProperty("org.gradle.test.worker")} app=${vm.app.javaClass.simpleName}")
            // Baseline only, before the real theme toggles/recreation checks.
            vm.language("es");vm.dark(true)
        }
        compose.waitUntil(5000){!vm.state.syncing}
        compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
        compose.runOnIdle {
            assertEquals("es",vm.state.language);assertTrue(vm.state.dark)
            assertEquals("es",vm.app.database.local("language"));assertEquals("dark",vm.app.database.local("theme"))
        }
    }
    @After fun restoreSyntheticPreferences() {
        val previous=compose.mainClock.autoAdvance;compose.mainClock.autoAdvance=false
        try {compose.runOnUiThread{val vm=model();check(vm.app is EditorRecreationTest.EditorApplication);vm.language("es");vm.dark(true)}}
        finally {compose.mainClock.autoAdvance=previous}
    }
    private fun tab(label:String)=compose.onNode(hasText(label) and
        SemanticsMatcher.expectValue(SemanticsProperties.Role,Role.Tab))
    private fun recreate() {
        compose.waitForIdle();compose.mainClock.advanceTimeBy(1000);compose.waitForIdle()
        val previous=compose.mainClock.autoAdvance;compose.mainClock.autoAdvance=false
        try {compose.activityRule.scenario.recreate()} finally {compose.mainClock.autoAdvance=previous}
        compose.waitForIdle()
    }
    private fun assertBars(dark:Boolean) {
        compose.runOnIdle {
            assertEquals(dark,model().state.dark)
            val window=compose.activity.window
            val controller=WindowCompat.getInsetsController(window,window.decorView)
            assertEquals(!dark,controller.isAppearanceLightStatusBars)
            assertEquals(!dark,controller.isAppearanceLightNavigationBars)
            assertEquals(Color.TRANSPARENT,window.statusBarColor)
            // API 28 must retain the exact AndroidX navigation contrast scrims.
            assertEquals(if(dark)Color.argb(0x80,0x1b,0x1b,0x1b) else Color.argb(0xe6,255,255,255),window.navigationBarColor)
        }
    }
    private fun revealSetting(title:String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
        compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
    }
    private fun exerciseThemeToggleAndRecreation() {
        assertBars(true)
        tab("Ajustes").assertIsDisplayed().performTouchInput {click(center)}
        revealSetting("Tema oscuro")
        compose.onNode(isToggleable()).performScrollTo().assertIsDisplayed().assertIsOn().performTouchInput {click(center)}
        compose.waitForIdle();assertBars(false)
        recreate();assertBars(false)
        revealSetting("Tema oscuro")
        compose.onNode(isToggleable()).performScrollTo().assertIsDisplayed().assertIsOff().performTouchInput {click(center)}
        compose.waitForIdle();assertBars(true)
    }
    @Test @Config(qualifiers="notnight")
    fun `system bars follow app theme and recreation while device theme is light`() {
        assertEquals(Configuration.UI_MODE_NIGHT_NO,compose.activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
        exerciseThemeToggleAndRecreation()
    }
    @Test @Config(qualifiers="night")
    fun `system bars follow app theme and recreation while device theme is dark`() {
        assertEquals(Configuration.UI_MODE_NIGHT_YES,compose.activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
        exerciseThemeToggleAndRecreation()
    }
    @Test @Config(qualifiers="w320dp-h640dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `compact large text navigation retains complete labels and real tab targets in both languages and themes`()=exerciseNavigation(320f,1.5f)
    @Test @Config(qualifiers="w411dp-h891dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `default navigation retains complete labels and real tab targets in both languages and themes`()=exerciseNavigation(411f,1f)
    @Test @Config(qualifiers="w360dp-h740dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `standard compact breakpoint still adapts for scaled long labels`()=exerciseNavigation(360f,1.5f)
    private fun exerciseNavigation(expectedWidth:Float,expectedScale:Float) {
        val originalScale=RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(expectedScale);recreate()
            compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
            assertEquals(expectedWidth,compose.onRoot().fetchSemanticsNode().boundsInRoot.width/compose.density.density,.5f)
            assertEquals(expectedScale,compose.density.fontScale,.001f)
            val keys=listOf("home","routines","history","progress","settings")
            fun inspectAndTouch(labels:List<String>,dark:Boolean) {
                assertBars(dark)
                val root=compose.onRoot().fetchSemanticsNode().boundsInRoot
                val textFailures=mutableListOf<String>()
                val rectangles=labels.map { title ->
                    val item=tab(title).assertIsDisplayed().assertIsEnabled()
                    val bounds=item.fetchSemanticsNode().boundsInRoot
                    assertTrue("Small navigation target $title: $bounds",bounds.width/compose.density.density>=48f && bounds.height/compose.density.density>=48f)
                    assertTrue(bounds.left>=root.left && bounds.right<=root.right && bounds.top>=root.top && bounds.bottom<=root.bottom)
                    val label=compose.onNode(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true)
                    val results=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    label.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(results)}
                    assertTrue(results.isNotEmpty())
                    val detail=results.joinToString { result ->
                        "text=${result.layoutInput.text.text}, size=${result.size}, constraints=${result.layoutInput.constraints}, " +
                            "fontSize=${result.layoutInput.style.fontSize}, lineHeight=${result.layoutInput.style.lineHeight}, " +
                            "density=${result.layoutInput.density.density}, fontScale=${result.layoutInput.density.fontScale}, " +
                            "lines=${result.lineCount}, widthOverflow=${result.didOverflowWidth}, heightOverflow=${result.didOverflowHeight}, " +
                            "paragraph=${result.multiParagraph.width}x${result.multiParagraph.height}, maxIntrinsicWidth=${result.multiParagraph.maxIntrinsicWidth}, " +
                            "visibleEnds=${(0 until result.lineCount).map{result.getLineEnd(it,visibleEnd=true)}}, ellipsis=${(0 until result.lineCount).map{result.isLineEllipsized(it)}}, " +
                            "lineBounds=${(0 until result.lineCount).map{line->listOf(result.getLineLeft(line),result.getLineTop(line),result.getLineRight(line),result.getLineBottom(line))}}"
                    }
                    println("GYM_NAV_LABEL_NATIVE: title=$title, target=$bounds, label=${label.fetchSemanticsNode().boundsInRoot}; $detail")
                    if(!results.all{it.lineCount==1 && !it.hasVisualOverflow && it.layoutInput.density.fontScale==expectedScale &&
                        !it.isLineEllipsized(0) && it.getLineEnd(0,visibleEnd=true)==title.length &&
                        it.getLineLeft(0)>=0f && it.getLineRight(0)<=it.size.width && it.getLineTop(0)>=0f && it.getLineBottom(0)<=it.size.height})
                        textFailures.add("$title; target=$bounds; $detail")
                    val labelBounds=label.fetchSemanticsNode().boundsInRoot
                    assertTrue(labelBounds.left>=bounds.left && labelBounds.right<=bounds.right && labelBounds.top>=bounds.top && labelBounds.bottom<=bounds.bottom)
                    bounds
                }
                assertTrue("Navigation labels must fit completely on one line: ${textFailures.joinToString("\n")}",textFailures.isEmpty())
                rectangles.zipWithNext().forEach{(a,b)->assertTrue("Navigation targets overlap",a.right<=b.left+.5f)}
                labels.forEachIndexed { index,title ->
                    val item=tab(title)
                    val bounds=item.fetchSemanticsNode().boundsInRoot
                    val overlays=compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes()
                    assertTrue(overlays.none{it.boundsInRoot.contains(bounds.center)})
                    item.performTouchInput {click(center)}
                    compose.waitForIdle();tab(title).assertIsSelected()
                    compose.runOnIdle{assertEquals(keys[index],model().editors.screen.value)}
                }
            }
            val spanish=listOf("Hoy","Rutinas","Historial","Progreso","Ajustes")
            val english=listOf("Today","Routines","History","Progress","Settings")
            inspectAndTouch(spanish,true)
            revealSetting("Tema oscuro")
            compose.onNode(isToggleable()).performScrollTo().assertIsDisplayed().assertIsOn().performTouchInput{click(center)}
            compose.waitForIdle();tab("Hoy").performTouchInput{click(center)}
            inspectAndTouch(spanish,false)
            revealSetting("Idioma: Español")
            compose.onNodeWithText("Idioma: Español").performTouchInput{click(center)}
            compose.onNodeWithText("English").assertIsDisplayed().performTouchInput{click(center)};compose.waitForIdle()
            inspectAndTouch(english,false)
            revealSetting("Dark theme")
            compose.onNode(isToggleable()).performScrollTo().assertIsDisplayed().assertIsOff().performTouchInput{click(center)}
            compose.waitForIdle();tab("Today").performTouchInput{click(center)}
            inspectAndTouch(english,true)
            revealSetting("Language: English")
            compose.onNodeWithText("Language: English").performTouchInput{click(center)}
            compose.onNodeWithText("Español").assertIsDisplayed().performTouchInput{click(center)};compose.waitForIdle()
            tab("Hoy").performTouchInput {click(center)};tab("Hoy").assertIsSelected()
        } finally {RuntimeEnvironment.setFontScale(originalScale)}
    }
}
