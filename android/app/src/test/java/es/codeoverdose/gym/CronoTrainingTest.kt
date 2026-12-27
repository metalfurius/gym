package es.codeoverdose.gym

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.ViewRootForTest
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModelProvider
import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import android.os.Looper
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** The actual screen and persisted capture, with a dedicated synthetic loopback-only app. */
abstract class CronoTrainingJourney {
    // The already isolated compact worker was STARTED with no terminal
    // result. Locate the actual stage, not an inferred product failure.
    private enum class CompactStage {
        RULE_ENTER,RULE_EXIT,INITIAL_SETTLE_BEGIN,INITIAL_SETTLE_END,SETTLE_VM_BEGIN,SETTLE_VM_END,SETTLE_SYNC_BEGIN,SETTLE_SYNC_END,
        SETTLE_ADVANCE_BEGIN,SETTLE_ADVANCE_END,SETTLE_IDLE_BEGIN,SETTLE_IDLE_END,PRE_RECREATE_IDLE_BEGIN,PRE_RECREATE_IDLE_END,
        FONT_BEGIN,FONT_END,RECREATE_BEGIN,RECREATE_END,SECOND_SETTLE_BEGIN,SECOND_SETTLE_END,CONFIG_BEGIN,CONFIG_END,
        ROUTINES_BEGIN,ROUTINES_END,TRAIN_BEGIN,TRAIN_END,BODY_BEGIN,BODY_END,LOAD_BEGIN,LOAD_END,REPS_BEGIN,REPS_END,
        DRAFT_BEGIN,DRAFT_END,ROW_REVEAL_BEGIN,ROW_REVEAL_END,INACTIVE_LAYOUT_BEGIN,INACTIVE_LAYOUT_END,
        ROW_LAYOUT_NODE_BEGIN,ROW_LAYOUT_NODE_END,ROW_LAYOUT_ACTION_BEGIN,ROW_LAYOUT_ACTION_END,ROW_LAYOUT_ASSERT_END,
        FREEZE_BEGIN,FREEZE_END,REST_TAP_BEGIN,REST_TAP_END,OPEN_FRAMES_BEGIN,OPEN_FRAMES_END,DIALOG_BEGIN,DIALOG_END,
        DURATION_FOCUS_BEGIN,DURATION_FOCUS_END,DURATION_EDIT_BEGIN,DURATION_EDIT_END,IME_BEGIN,IME_END,
        CONFIRM_GEOMETRY_BEGIN,CONFIRM_GEOMETRY_END,CONFIRM_BEGIN,CONFIRM_END,REST_READY_BEGIN,REST_READY_END,
        DETACH_BEGIN,DETACH_END,PIN_BEGIN,PIN_END,ACTIVE_LAYOUT_BEGIN,ACTIVE_LAYOUT_END,GAUGE_BEGIN,GAUGE_END,
        PAUSE_BEGIN,PAUSE_END,RESUME_BEGIN,RESUME_END,OPTIONS_BEGIN,OPTIONS_END,CANCEL_BEGIN,CANCEL_END,
        FINAL_CAPTURE_BEGIN,FINAL_CAPTURE_END,CLEANUP_BEGIN,CLEANUP_END,RESTORE_BEGIN,RESTORE_END
    }
    private var compactTraceActive=false
    private var compactTraceStart:TimeMark?=null
    private fun compactStage(stage:CompactStage) {
        if(!compactTraceActive)return
        // Failure of this read-only diagnostic cannot alter the existing
        // assertions or restoration; the ordinary timeout remains enforced.
        runCatching {
            val root=File(requireNotNull(System.getProperty("gym.repositoryRoot")))
            val file=File(root,"android/app/build/test-results/testDebugUnitTest/crono-compact-stages.jsonl")
            file.parentFile!!.mkdirs()
            val elapsed=requireNotNull(compactTraceStart).elapsedNow().inWholeMilliseconds.coerceAtLeast(0L)
            FileOutputStream(file,stage!=CompactStage.RULE_ENTER).use{stream->
                stream.write(("{\"stage\":\""+stage.name+"\",\"elapsedJvmMs\":"+elapsed+"}\n").toByteArray(Charsets.UTF_8))
                stream.flush();stream.fd.sync()
            }
        }
    }
    @get:Rule(order=Int.MIN_VALUE) val compactTrace:TestWatcher=object:TestWatcher(){
        override fun starting(description:Description) {
            compactTraceActive=description.methodName=="compact Crono real load reps bodyweight and timer controls remain usable at large text"
            if(compactTraceActive)runCatching{compactTraceStart=TimeSource.Monotonic.markNow();compactStage(CompactStage.RULE_ENTER)}
                .onFailure{compactTraceActive=false}
        }
        override fun finished(description:Description){compactStage(CompactStage.RULE_EXIT)}
    }
    // Use a distinct Robolectric application to avoid reusing the older editor
    // suite's sandbox/DB. Still loopback-only, never production data or auth.
    class CronoApplication:GymApplication() {
        override fun createAuth()=AuthStore(object:CredentialVault {
            override fun read()=Account("owner","crono-test@example.invalid","emulator-only","test",Long.MAX_VALUE)
            override fun write(value:Account){};override fun clear(){}
        })
        override fun createCloud(auth:AuthStore)=CloudClient(auth,"demo-gym-sync","http://127.0.0.1:1/v1")
        override fun createDatabase():GymDatabase {
            // Independent physical DB directory as well as Application class.
            // Never delete or reopen another test application's fixed DB path.
            val directory=java.io.File(cacheDir,"crono-fixture-${java.util.UUID.randomUUID()}").apply{check(mkdirs())}
            val isolated=object:android.content.ContextWrapper(this) {
                override fun getDatabasePath(name:String)=java.io.File(directory,name)
            }
            return GymDatabase(isolated).also { db ->
                check(java.io.File(db.writableDatabase.path).parentFile?.canonicalFile==directory.canonicalFile)
                db.local("language","es");db.local("theme","dark")
                db.replace("owner","routines",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/routines/crono-routine",
                    obj("name" to text("Rutina Crono"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Sentadilla"),"type" to text("strength"),"sets" to int(1)))))),"2026-12-01T10:00:00Z")),true)
                db.replace("owner","sessions",emptyList(),true)
            }
        }
    }
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private lateinit var model:GymViewModel
    private fun vm()=model
    private fun settle() {
        compactStage(CompactStage.SETTLE_VM_BEGIN)
        compose.runOnIdle{model=ViewModelProvider(compose.activity)[GymViewModel::class.java]}
        compactStage(CompactStage.SETTLE_VM_END);compactStage(CompactStage.SETTLE_SYNC_BEGIN)
        compose.waitUntil(5000){!model.state.syncing}
        compactStage(CompactStage.SETTLE_SYNC_END);compactStage(CompactStage.SETTLE_ADVANCE_BEGIN)
        compose.mainClock.advanceTimeBy(5000)
        compactStage(CompactStage.SETTLE_ADVANCE_END);compactStage(CompactStage.SETTLE_IDLE_BEGIN)
        compose.waitForIdle()
        compactStage(CompactStage.SETTLE_IDLE_END)
    }
    private fun show(title:String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title,substring=true))
    }
    // Robolectric tests run on its main looper. IO reload publishes through
    // Android Dispatcher.Main; advancing Compose frames alone would not drain
    // those already-due posts. Never advance the Android looper's time or run
    // future tasks, and never pump unbounded virtual frames.
    private fun drainDueMain()=Shadows.shadowOf(Looper.getMainLooper()).idle()
    private fun frame() {
        if(!compose.mainClock.autoAdvance){drainDueMain();compose.mainClock.advanceTimeByFrame();drainDueMain()}
    }
    private fun finiteFrames(milliseconds:Long) {
        drainDueMain();compose.mainClock.advanceTimeBy(milliseconds);drainDueMain()
    }
    /** Select the actual Activity-owned root of the target, not an arbitrary
     * global root. Text-field handles/popups may have separate semantics
     * roots. They are checked conservatively in real screen coordinates. */
    private fun activityTouchBounds(node:SemanticsNodeInteraction,viewport:Boolean=true,minSize:Boolean=true):androidx.compose.ui.geometry.Rect {
        node.assertIsDisplayed().assertIsEnabled()
        val target=node.fetchSemanticsNode()
        val b=target.boundsInRoot
        val root=target.root as? ViewRootForTest ?: error("Target has no Android ViewRootForTest")
        val roots=compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        val activityRoot=roots.single{it.root===root}
        fun contained(bounds:androidx.compose.ui.geometry.Rect,within:androidx.compose.ui.geometry.Rect)=
            bounds.width>0 && bounds.height>0 && bounds.left>=within.left && bounds.top>=within.top && bounds.right<=within.right && bounds.bottom<=within.bottom
        check(contained(b,activityRoot.boundsInRoot)){"Control outside Activity root: $b / ${activityRoot.boundsInRoot}"}
        if(minSize)check(b.width/compose.density.density>=48f && b.height/compose.density.density>=48f){"Control below 48dp: $b"}
        if(viewport) {
            val list=compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().single{it.root===root}
            check(contained(b,list.boundsInRoot)){"Control outside own list: $b / ${list.boundsInRoot}"}
        }
        val dismiss=compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes()
        compose.runOnUiThread {
            val activity=compose.activity
            val view=root.view
            fun visible(v:android.view.View)=v.isAttachedToWindow && v.isShown && v.windowVisibility==android.view.View.VISIBLE
            fun screen(local:androidx.compose.ui.geometry.Rect,v:android.view.View):androidx.compose.ui.geometry.Rect {
                check(visible(v) && v.width>0 && v.height>0){"Unknown shown-root geometry: ${v.javaClass.name}"}
                val xy=IntArray(2){Int.MIN_VALUE};v.getLocationOnScreen(xy)
                check(xy.none{it==Int.MIN_VALUE}){"Unknown shown-root origin: ${v.javaClass.name}"}
                return androidx.compose.ui.geometry.Rect(local.left+xy[0],local.top+xy[1],local.right+xy[0],local.bottom+xy[1])
            }
            fun viewBounds(v:android.view.View)=screen(androidx.compose.ui.geometry.Rect(0f,0f,v.width.toFloat(),v.height.toFloat()),v)
            check(visible(view) && view.parent!=null && view.rootView===activity.window.decorView.rootView && root.isLifecycleInResumedState)
            check(activity.hasWindowFocus() && activity.lifecycle.currentState==androidx.lifecycle.Lifecycle.State.RESUMED){"Activity not focused/resumed"}
            val targetScreen=screen(b,view)
            check(contained(targetScreen,viewBounds(view))){"Target outside actual root view: $targetScreen"}
            for(other in roots.filter{it.root!==root}) {
                val foreign=other.root as? ViewRootForTest ?: error("Unknown other root; cannot prove touch coverage")
                val otherView=foreign.view
                val active=visible(otherView)
                // Full actual shown view rectangle is conservative even if
                // part of the other window is clipped by the display.
                val composeBounds=if(active)viewBounds(otherView) else null
                val foreignWindow=otherView.rootView
                val actual=if(active && foreignWindow!==activity.window.decorView.rootView) {
                    val windowBounds=viewBounds(foreignWindow)
                    check(contained(requireNotNull(composeBounds),windowBounds)){"Foreign Compose root outside its actual window"}
                    windowBounds
                } else composeBounds
                println("Activity touch extra root view=${otherView.javaClass.name} windowRoot=${otherView.rootView.javaClass.name} parent=${otherView.parent?.javaClass?.name} attached=${otherView.isAttachedToWindow} shown=${otherView.isShown} focus=${otherView.hasWindowFocus()} windowCoverage=$actual composeBounds=$composeBounds semanticBounds=${other.boundsInRoot} target=$targetScreen")
                check(actual==null || !actual.contains(targetScreen.center)){"Other actual root intercepts Activity touch: $actual / $targetScreen"}
            }
            for(overlay in dismiss) {
                val overlayRoot=overlay.root as? ViewRootForTest ?: error("Unknown Dismiss root")
                if(visible(overlayRoot.view)) {
                    val actual=screen(overlay.boundsInRoot,overlayRoot.view)
                    check(!actual.contains(targetScreen.center)){"Dismiss overlay intercepts Activity touch: $actual"}
                }
            }
            if(vm().editors.screen.value=="session") {
                val owner=vm().app.auth.account?.uid ?: error("Missing synthetic owner")
                val capture=vm().state.draft?.get("captureId").contentOrNull() ?: error("Missing active capture")
                check(vm().state.account?.uid==owner && vm().app.database.draft(owner)?.get("captureId")==str(capture))
            }
        }
        val final=node.fetchSemanticsNode()
        check(final.root===root && final.boundsInRoot==b){"Target root/geometry changed before its single touch"}
        return b
    }

    private fun touch(node:SemanticsNodeInteraction,viewport:Boolean=true) {
        if(compose.mainClock.autoAdvance && viewport)node.performScrollTo()
        activityTouchBounds(node,viewport)
        node.performTouchInput{click(center)}
        if(compose.mainClock.autoAdvance)compose.waitForIdle() else frame()
    }
    private fun popupTouch(node:SemanticsNodeInteraction){
        node.assertIsDisplayed().assertIsEnabled()
        val target=node.fetchSemanticsNode();val bounds=target.boundsInRoot
        val root=compose.onAllNodes(isRoot()).fetchSemanticsNodes().single{it.root===target.root}
        val view=(target.root as ViewRootForTest).view
        assertTrue(view.isAttachedToWindow && view.isShown && view.rootView!==compose.activity.window.decorView.rootView)
        assertTrue(bounds.width>=48*compose.density.density && bounds.height>=48*compose.density.density)
        assertTrue(bounds.left>=root.boundsInRoot.left && bounds.top>=root.boundsInRoot.top && bounds.right<=root.boundsInRoot.right && bounds.bottom<=root.boundsInRoot.bottom)
        node.performTouchInput{click(center)};frame()
    }
    private fun input(description:String)=compose.onNode(hasSetTextAction() and hasContentDescription(description))
    private fun body(title:String)=compose.onNode(hasSetTextAction() and hasText(title))
    private fun verifyValue(node:SemanticsNodeInteraction,value:String) {
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(value)))
    }
    private fun replace(node:SemanticsNodeInteraction,value:String) {
        touch(node);node.assertIsFocused().performTextReplacement(value);verifyValue(node,value)
    }
    private fun hideIme(field:SemanticsNodeInteraction?=null) {
        val view=if(field==null)compose.activity.window.decorView else (field.fetchSemanticsNode().root as ViewRootForTest).view
        compose.runOnUiThread {view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken,0)}
        // API 28 Robolectric may return no insets for a test window. A real
        // device check separately requires non-null hidden IME insets.
        compose.waitUntil(5000){frame();compose.runOnUiThread{ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime())!=true}}
        if(compose.mainClock.autoAdvance)compose.waitForIdle() else frame()
    }
    private fun scopedCapture():JsonObject=vm().app.database.draft("owner")!!
    private fun assertRowCounterLayout(node:SemanticsNodeInteraction) {
        compactStage(CompactStage.ROW_LAYOUT_NODE_BEGIN)
        val n=node.fetchSemanticsNode()
        val value=n.config[SemanticsProperties.Text].single().text
        compactStage(CompactStage.ROW_LAYOUT_NODE_END)
        val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compactStage(CompactStage.ROW_LAYOUT_ACTION_BEGIN)
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
        compactStage(CompactStage.ROW_LAYOUT_ACTION_END)
        assertTrue("Full single-line native counter layout required",layouts.isNotEmpty() &&
            layouts.all{it.lineCount==1 && !it.hasVisualOverflow && !it.isLineEllipsized(0) &&
                it.getLineEnd(0,true)==value.length && it.layoutInput.text.text==value &&
                it.layoutInput.density.fontScale==compose.density.fontScale})
        compactStage(CompactStage.ROW_LAYOUT_ASSERT_END)
    }
    protected fun exerciseTraining(width:Float,scale:Float,english:Boolean=false) {
        fun l(es:String,en:String)=if(english)en else es
        val bodyTitle=l("Peso corporal, kg (opcional)","Bodyweight, kg (optional)")
        val original=RuntimeEnvironment.getFontScale()
        val originalAutoAdvance=compose.mainClock.autoAdvance
        var testFailure:Throwable?=null
        try {
            compactStage(CompactStage.INITIAL_SETTLE_BEGIN)
            settle()
            compactStage(CompactStage.INITIAL_SETTLE_END);compactStage(CompactStage.PRE_RECREATE_IDLE_BEGIN)
            compose.mainClock.advanceTimeBy(1000);compose.waitForIdle()
            compactStage(CompactStage.PRE_RECREATE_IDLE_END);compactStage(CompactStage.FONT_BEGIN)
            RuntimeEnvironment.setFontScale(scale)
            compactStage(CompactStage.FONT_END)
            val auto=compose.mainClock.autoAdvance;compose.mainClock.autoAdvance=false
            compactStage(CompactStage.RECREATE_BEGIN)
            try{compose.activityRule.scenario.recreate()}finally{compose.mainClock.autoAdvance=auto}
            compactStage(CompactStage.RECREATE_END);compactStage(CompactStage.SECOND_SETTLE_BEGIN)
            settle()
            compactStage(CompactStage.SECOND_SETTLE_END);compactStage(CompactStage.CONFIG_BEGIN)
            assertEquals(width,compose.onRoot().fetchSemanticsNode().boundsInRoot.width/compose.density.density,.5f)
            assertEquals(scale,compose.density.fontScale,.001f)
            compose.runOnIdle{
                check(vm().app is CronoApplication){"Unexpected synthetic Crono fixture: ${vm().app.javaClass.simpleName}"}
                assertSame(RuntimeEnvironment.getApplication(),vm().app)
                assertEquals("owner",vm().app.auth.account?.uid)
                println("Synthetic Crono fixture worker=${System.getProperty("org.gradle.test.worker")} app=${vm().app.javaClass.simpleName} width=$width scale=$scale")
                assertEquals("es",vm().state.language);assertTrue(vm().state.dark)
                assertNull(vm().app.database.draft("owner"));assertNull(vm().app.timer.state())
            }
            compactStage(CompactStage.CONFIG_END)
            if(english) {
                compose.onNodeWithText("Ajustes").performTouchInput{click(center)}
                show("Tema oscuro");compose.onNode(isToggleable()).performScrollTo().assertIsOn().performTouchInput{click(center)}
                show("Idioma: Español");compose.onNodeWithText("Idioma: Español").performScrollTo().assertIsDisplayed().performTouchInput{click(center)}
                compose.onNodeWithText("English").assertIsDisplayed().performTouchInput{click(center)};compose.waitForIdle()
                compose.runOnIdle{assertEquals("en",vm().state.language);assertFalse(vm().state.dark)}
            }
            compactStage(CompactStage.ROUTINES_BEGIN)
            compose.onNodeWithText(l("Rutinas","Routines")).performTouchInput{click(center)}
            compactStage(CompactStage.ROUTINES_END);compactStage(CompactStage.TRAIN_BEGIN)
            show(l("Entrenar","Train"));touch(compose.onNodeWithText(l("Entrenar","Train")))
            compactStage(CompactStage.TRAIN_END)
            val capture=scopedCapture()["captureId"]
            compactStage(CompactStage.BODY_BEGIN)
            show(bodyTitle);replace(body(bodyTitle),"70");hideIme()
            compactStage(CompactStage.BODY_END);compactStage(CompactStage.LOAD_BEGIN)
            show("Sentadilla")
            val load=input(l("Ejercicio 1, Serie 1, Carga kg","Exercise 1, Set 1, Load kg"));val reps=input(l("Ejercicio 1, Serie 1, Repeticiones","Exercise 1, Set 1, Repetitions"))
            replace(load,"12,5");hideIme()
            compactStage(CompactStage.LOAD_END);compactStage(CompactStage.REPS_BEGIN)
            replace(reps,"8");hideIme()
            compactStage(CompactStage.REPS_END);compactStage(CompactStage.DRAFT_BEGIN)
            verifyValue(load,"12,5");verifyValue(reps,"8")
            compose.runOnIdle {
                val d=scopedCapture();val row=d.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject
                assertEquals(capture,d["captureId"]);assertEquals(str("70"),d["bodyweight"]);assertEquals(str("12,5"),row["weight"]);assertEquals(str("8"),row["reps"])
            }
            compactStage(CompactStage.DRAFT_END)
            // Modal and active timer have their own frame work. A global
            // auto-advanced idle loop is not a readiness condition for them.
            // Keep every actual touch/assertion and drive finite test frames
            // within each original five-second wall-clock readiness bound.
            // Reveal the row using the real list scroll *before* freezing.
            // performScrollTo can itself wait for a scroll animation, so do
            // not call that looping helper while virtual frames are manual.
            compactStage(CompactStage.ROW_REVEAL_BEGIN)
            val restRow=compose.onNode(hasClickAction() and hasText("00:00")).performScrollTo().assertIsDisplayed()
            compactStage(CompactStage.ROW_REVEAL_END);compactStage(CompactStage.INACTIVE_LAYOUT_BEGIN)
            assertRowCounterLayout(compose.onNodeWithTag("rest-row-counter-0-0",useUnmergedTree=true).assertIsDisplayed())
            compactStage(CompactStage.INACTIVE_LAYOUT_END);compactStage(CompactStage.FREEZE_BEGIN)
            compose.mainClock.autoAdvance=false
            compactStage(CompactStage.FREEZE_END)
            val captureId=requireNotNull(capture?.jsonPrimitive?.content)
            val dialogMatcher=SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)
            val priorShadowDialog=org.robolectric.shadows.ShadowDialog.getLatestDialog()
            compactStage(CompactStage.REST_TAP_BEGIN)
            touch(restRow)
            compactStage(CompactStage.REST_TAP_END);compactStage(CompactStage.OPEN_FRAMES_BEGIN)
            finiteFrames(320)
            compactStage(CompactStage.OPEN_FRAMES_END);compactStage(CompactStage.DIALOG_BEGIN)
            // Capture actual created/root layout state before semantics idling
            // can fail. No registry override, timeout extension or fake roots.
            var realDialog:android.app.Dialog?=null
            var realDecor:android.view.View?=null
            var realRoot:ViewRootForTest?=null
            if(english)compose.runOnUiThread {
                val shown=org.robolectric.shadows.ShadowDialog.getLatestDialog()
                val dialogRoots=mutableListOf<ViewRootForTest>()
                fun inspect(view:android.view.View,where:String) {
                    if(view is ViewRootForTest) {
                        println("EN modal $where attached=${view.view.isAttachedToWindow} parent=${view.view.parent!=null} layoutRequested=${view.view.isLayoutRequested} pendingMeasureOrLayout=${view.hasPendingMeasureOrLayout} resumed=${view.isLifecycleInResumedState} size=${view.view.width}x${view.view.height} measured=${view.view.measuredWidth}x${view.view.measuredHeight}")
                        if(where=="dialog")dialogRoots.add(view)
                    }
                    if(view is android.view.ViewGroup)for(i in 0 until view.childCount)inspect(view.getChildAt(i),where)
                }
                println("EN modal newDialog=${shown!=null && shown!==priorShadowDialog} showing=${shown?.isShowing} focused=${shown?.window?.decorView?.hasWindowFocus()}")
                inspect(compose.activity.window.decorView,"activity")
                check(shown!=null && shown!==priorShadowDialog && shown.isShowing)
                val decor=requireNotNull(shown.window?.decorView)
                check(decor.isAttachedToWindow && decor.isShown)
                inspect(decor,"dialog")
                realDialog=shown;realDecor=decor;realRoot=dialogRoots.single()
            }
            // After each genuine modal mutation, Compose 1.8's documented
            // test method finishes real pending placement that Robolectric's
            // no-draw idling strategy leaves unprocessed. Explicitly one
            // potential call at open, focus, edit, and IME close; no loop,
            // synthetic focus, registry override, or extra clock advance.
            fun finishDialogPlacement(stage:String) {
                if(!english)return
                compose.runOnUiThread {
                    val shown=requireNotNull(realDialog);val decor=requireNotNull(realDecor);val root=requireNotNull(realRoot)
                    fun validRoot()=org.robolectric.shadows.ShadowDialog.getLatestDialog()===shown && shown.isShowing && shown.window?.decorView===decor &&
                        root.view.rootView===decor.rootView && root.view.isAttachedToWindow && root.view.isShown && root.view.parent!=null &&
                        root.isLifecycleInResumedState && root.view.width>0 && root.view.height>0 && root.view.measuredWidth>0 && root.view.measuredHeight>0
                    fun log(label:String) = println("EN modal stage=$stage $label pending=${root.hasPendingMeasureOrLayout} layoutRequested=${root.view.isLayoutRequested} size=${root.view.width}x${root.view.height} measured=${root.view.measuredWidth}x${root.view.measuredHeight}")
                    check(validRoot());log("before")
                    val pending=root.hasPendingMeasureOrLayout
                    if(pending)root.measureAndLayoutForTest()
                    check(validRoot() && !root.hasPendingMeasureOrLayout){"Shown EN dialog still has pending Compose layout at $stage"}
                    log("after public test API=$pending")
                }
            }
            finishDialogPlacement("open")
            val initialDialog=compose.onNode(dialogMatcher).fetchSemanticsNode()
            if(english)assertSame(realRoot,initialDialog.root)
            val duration=compose.onNode(hasSetTextAction() and hasText(l("Duración, segundos","Duration, seconds"))).assertIsDisplayed()
            val inputBounds=duration.fetchSemanticsNode().boundsInRoot;val dialogBounds=initialDialog.boundsInRoot
            assertEquals(initialDialog.root,duration.fetchSemanticsNode().root)
            assertTrue("Duration input target below 48dp: $inputBounds",inputBounds.width/compose.density.density>=48f && inputBounds.height/compose.density.density>=48f)
            assertTrue("Duration input $inputBounds outside actual dialog $dialogBounds",inputBounds.left>=dialogBounds.left && inputBounds.right<=dialogBounds.right && inputBounds.top>=dialogBounds.top && inputBounds.bottom<=dialogBounds.bottom)
            compactStage(CompactStage.DIALOG_END);compactStage(CompactStage.DURATION_FOCUS_BEGIN)
            duration.performTouchInput{click(center)};frame();finishDialogPlacement("focus")
            compactStage(CompactStage.DURATION_FOCUS_END);compactStage(CompactStage.DURATION_EDIT_BEGIN)
            duration.assertIsFocused().performTextReplacement("45");frame();finishDialogPlacement("edit");verifyValue(duration,"45")
            compactStage(CompactStage.DURATION_EDIT_END);compactStage(CompactStage.IME_BEGIN)
            hideIme(duration);finishDialogPlacement("ime-closed")
            compactStage(CompactStage.IME_END);compactStage(CompactStage.CONFIRM_GEOMETRY_BEGIN)
            val confirm=compose.onNodeWithText(l("Guardar e iniciar","Save and start")).assertIsDisplayed().assertIsEnabled()
            val confirmBounds=confirm.fetchSemanticsNode().boundsInRoot
            assertTrue("Rest confirm target must be >=48dp: $confirmBounds",confirmBounds.width/compose.density.density>=48f && confirmBounds.height/compose.density.density>=48f)
            val dialogNode=compose.onNode(dialogMatcher).fetchSemanticsNode();val dialog=dialogNode.boundsInRoot
            if(english)assertSame(realRoot,dialogNode.root)
            val dialogView=(dialogNode.root as ViewRootForTest).view
            assertEquals(dialogNode.root,confirm.fetchSemanticsNode().root)
            assertTrue("Rest confirm $confirmBounds is not fully inside dialog $dialog",confirmBounds.left>=dialog.left && confirmBounds.right<=dialog.right && confirmBounds.top>=dialog.top && confirmBounds.bottom<=dialog.bottom)
            compactStage(CompactStage.CONFIRM_GEOMETRY_END);compactStage(CompactStage.CONFIRM_BEGIN)
            confirm.performTouchInput{click(center)}
            compactStage(CompactStage.CONFIRM_END);compactStage(CompactStage.REST_READY_BEGIN)
            var last=emptyMap<String,Boolean>()
            try {compose.waitUntil(5000){
                frame()
                val snapshot=compose.runOnUiThread {
                    val persisted=vm().app.timer.state();val published=vm().state.rest
                    linkedMapOf("duration45" to (persisted?.duration==45L),"running" to (persisted?.running==true),
                        "owner" to (persisted?.owner=="owner"),"capture" to (persisted?.capture==captureId),
                        "publishedGeneration" to (persisted!=null && published?.generation==persisted.generation),
                        "publishedDuration45" to (published?.duration==45L),"publishedRunning" to (published?.running==true),
                        "publishedOwner" to (published?.owner=="owner"),"publishedCapture" to (published?.capture==captureId),
                        "originalDialogDetached" to !dialogView.isAttachedToWindow)
                }
                last=snapshot
                snapshot.values.all{it}
            }}catch(failure:Throwable){
                val persisted=vm().app.timer.state()
                val tree=runCatching{compose.onNode(dialogMatcher).printToString()}
                    .getOrElse{runCatching{compose.onRoot().printToString()}.getOrDefault("No stable root")}
                throw AssertionError("Rest confirm failed: bounds=$confirmBounds dialog=$dialog conditions=$last persistedDuration=${persisted?.duration} running=${persisted?.running} vmDuration=${vm().state.rest?.duration} busy=${vm().state.busy} message=${vm().state.message}\n$tree",failure)
            }
            compactStage(CompactStage.REST_READY_END)
            // The original window must really detach and also lose its
            // Compose dialog semantics. Inspect once, not in an idle loop.
            compactStage(CompactStage.DETACH_BEGIN)
            frame();compose.onNode(dialogMatcher).assertDoesNotExist()
            compactStage(CompactStage.DETACH_END);compactStage(CompactStage.PIN_BEGIN)
            // Normal row tap must expose the pinned counter without any
            // list jump or scroll-to-banner. This was missing from old QA.
            frame()
            compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed()
            fun awaitStatus(title:String) {
                finiteFrames(32)
                compose.onNodeWithText(title).assertIsDisplayed()
            }
            awaitStatus(l("Descanso en curso","Rest in progress"))
            compactStage(CompactStage.PIN_END);compactStage(CompactStage.ACTIVE_LAYOUT_BEGIN)
            // Native renderer layout proof of the same composed series.
            // Actual displayed active-row and pinned visibility together
            // are additionally required by the installed real-clock gate.
            assertRowCounterLayout(compose.onNodeWithTag("rest-row-counter-0-0",useUnmergedTree=true).assertExists())
            compactStage(CompactStage.ACTIVE_LAYOUT_END);compactStage(CompactStage.GAUGE_BEGIN)
            val gauge=compose.onNodeWithContentDescription(l("Descanso restante","Remaining rest")).assertIsDisplayed()
            fun fraction()=gauge.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            val activeFraction=fraction()
            assertTrue(activeFraction>0f && activeFraction<=1f)
            val expectedActive=compose.runOnUiThread { val r=vm().app.timer.state()!!;es.codeoverdose.gym.ui.cronoRestFraction(vm().app.timer.remaining(r),r.duration) }
            assertEquals("Gauge must reflect the actual sampled timer",expectedActive,activeFraction,.08f)
            val activeGeneration=compose.runOnUiThread{vm().app.timer.state()!!.generation}
            compactStage(CompactStage.GAUGE_END)
            fun awaitRest(running:Boolean,previous:String?=null) {
                var detail=""
                try {compose.waitUntil(5000){frame();compose.runOnUiThread {
                    val p=vm().app.timer.state();val v=vm().state.rest
                    detail="persisted=${p!=null}, owner=${p?.owner=="owner"}, capture=${p?.capture==captureId}, running=${p?.running}, vmMatches=${p!=null && v?.generation==p.generation}"
                    p!=null && p.owner=="owner" && p.capture==captureId && p.running==running &&
                        p.duration==45L && v!=null && v.generation==p.generation && v.running==running && v.duration==45L &&
                        v.owner=="owner" && v.capture==captureId && (previous==null || p.generation!=previous)
                }}}catch(failure:Throwable){throw AssertionError("Rest state after real control: $detail",failure)}
            }
            compactStage(CompactStage.PAUSE_BEGIN)
            touch(compose.onNodeWithContentDescription(l("Pausar descanso","Pause rest")),viewport=false)
            awaitRest(false);awaitStatus(l("Descanso en pausa","Rest paused"))
            val frozen=fraction();finiteFrames(1000);frame();assertEquals(frozen,fraction(),.0001f)
            compactStage(CompactStage.PAUSE_END);compactStage(CompactStage.RESUME_BEGIN)
            touch(compose.onNodeWithContentDescription(l("Reanudar descanso","Resume rest")),viewport=false)
            awaitRest(true,activeGeneration);awaitStatus(l("Descanso en curso","Rest in progress"))
            compactStage(CompactStage.RESUME_END);compactStage(CompactStage.OPTIONS_BEGIN)
            touch(compose.onNodeWithContentDescription(l("Opciones de descanso","Rest options")),viewport=false)
            finiteFrames(320)
            compactStage(CompactStage.OPTIONS_END);compactStage(CompactStage.CANCEL_BEGIN)
            popupTouch(compose.onNodeWithText(l("Cancelar descanso","Cancel rest")))
            compose.waitUntil(5000){frame();compose.runOnUiThread{vm().app.timer.state()==null && vm().state.rest==null}}
            compactStage(CompactStage.CANCEL_END);compactStage(CompactStage.FINAL_CAPTURE_BEGIN)
            compose.mainClock.autoAdvance=originalAutoAdvance;compose.waitForIdle()
            assertEquals(capture,scopedCapture()["captureId"])
            show(bodyTitle);body(bodyTitle).performScrollTo().assertIsDisplayed();verifyValue(body(bodyTitle),"70")
            compactStage(CompactStage.FINAL_CAPTURE_END)
        } catch(failure:Throwable) {testFailure=failure;throw failure}
        finally {
            try {
                compactStage(CompactStage.CLEANUP_BEGIN)
                compose.mainClock.autoAdvance=false
                // Cleanup must not wait on the very idle resource that may
                // have failed. Direct UI-thread DB/prefs reset is fixture-only.
                if(::model.isInitialized) compose.runOnUiThread {
                    check(model.app.auth.account?.uid=="owner")
                    // Restore only this synthetic fixture even if a test failed
                    // before the real Cancel action. Never affect another suite.
                    try{model.app.timer.cancel("owner")}
                    finally {
                        model.app.database.saveDraft("owner",null)
                        model.app.database.setting("owner","rest.duration","",true)
                        model.app.database.setting("owner","rest.default.duration","",true)
                        model.language("es");model.dark(true)
                    }
                    assertNull(model.app.database.draft("owner"));assertNull(model.app.timer.state())
                    assertEquals("es",model.app.database.local("language"));assertEquals("dark",model.app.database.local("theme"))
                }
                drainDueMain()
                compactStage(CompactStage.CLEANUP_END)
            } catch(cleanup:Throwable) {
                val originalFailure=testFailure
                if(originalFailure!=null)originalFailure.addSuppressed(cleanup) else throw cleanup
            } finally {
                compactStage(CompactStage.RESTORE_BEGIN)
                RuntimeEnvironment.setFontScale(original);compose.mainClock.autoAdvance=originalAutoAdvance
                compactStage(CompactStage.RESTORE_END)
            }
        }
    }
}

// A new JVM per concrete class excludes the previously observed cross-class
// Android application reuse, and isolates the two rendering/modal variants.
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoTrainingJourney.CronoApplication::class,qualifiers="w320dp-h640dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoTrainingTest:CronoTrainingJourney() {
    @Test fun `compact Crono real load reps bodyweight and timer controls remain usable at large text`()=exerciseTraining(320f,1.5f)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=CronoTrainingJourney.CronoApplication::class,qualifiers="w411dp-h891dp-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CronoNormalTrainingTest:CronoTrainingJourney() {
    @Test fun `normal light English Crono real load reps bodyweight and timer controls remain usable`()=exerciseTraining(411f,1f,english=true)
}
