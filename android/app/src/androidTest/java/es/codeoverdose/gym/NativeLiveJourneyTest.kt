package es.codeoverdose.gym

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import es.codeoverdose.gym.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Explicit manual tier on installed release APKs. Creates only synthetic QA
 * accounts; ordinary CI never dispatches this production-service journey. */
@RunWith(AndroidJUnit4::class)
class NativeLiveJourneyTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val app get()=instrumentation.targetContext.applicationContext as GymApplication
    private val device get()=UiDevice.getInstance(instrumentation)
    private val fixtureFile get()=File(app.filesDir,"native-live-qa-fixture.json")
    private fun model()=ViewModelProvider(compose.activity)[GymViewModel::class.java]
    private fun fixture()=json.parseToJsonElement(fixtureFile.readText()).jsonObject
    private fun installedVersionCode()=androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName,0))
    private fun shell(command:String):String=android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use{it.readText()}
    private fun waitFor(timeout:Long=45000,condition:()->Boolean){val end=SystemClock.elapsedRealtime()+timeout;while(!condition()){check(SystemClock.elapsedRealtime()<end){"Native live QA timed out"};SystemClock.sleep(250)}}
    private fun tap(text:String){compose.onNodeWithText(text).performClick()}
    private fun scrollTo(text:String){compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))}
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
                println("Activity touch extra root view=${otherView.javaClass.name} windowRoot=${otherView.rootView.javaClass.name} parent=${otherView.parent?.javaClass?.name} attached=${otherView.isAttachedToWindow} shown=${otherView.isShown} focus=${otherView.hasWindowFocus()} windowCoverage=$actual composeBounds=$composeBounds semanticBounds=${other.boundsInRoot} children=${other.children.take(2).map{it.config.toString().take(180)}} target=$targetScreen")
                check(actual==null || !actual.contains(targetScreen.center)){"Other actual root intercepts Activity touch: $actual / $targetScreen"}
            }
            for(overlay in dismiss) {
                val overlayRoot=overlay.root as? ViewRootForTest ?: error("Unknown Dismiss root")
                if(visible(overlayRoot.view)) {
                    val actual=screen(overlay.boundsInRoot,overlayRoot.view)
                    check(!actual.contains(targetScreen.center)){"Dismiss overlay intercepts Activity touch: $actual"}
                }
            }
            if(model().editors.screen.value=="session") {
                val owner=app.auth.account?.uid ?: error("Missing synthetic owner")
                val capture=model().state.draft?.get("captureId").contentOrNull() ?: error("Missing active capture")
                check(model().state.account?.uid==owner && app.database.draft(owner)?.get("captureId")==str(capture))
            }
        }
        val final=node.fetchSemanticsNode()
        check(final.root===root && final.boundsInRoot==b){"Target root/geometry changed before its single touch"}
        return b
    }
    private fun offline(value:Boolean){
        shell("cmd connectivity airplane-mode ${if(value)"enable" else "disable"}");shell("svc wifi ${if(value)"disable" else "enable"}")
        val manager=app.getSystemService(ConnectivityManager::class.java)
        waitFor(30000){
            val airplane=Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
            if(value)airplane==1 && manager.activeNetwork==null
            else airplane==0 && manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
        }
        if(value)check(shell("cmd wifi status").contains("disabled",ignoreCase=true))
    }
    // Screenshot readiness is separate from the existing Compose semantic
    // gates: observe the actual Android accessibility window and a hardware
    // frame submitted by that same Activity. Do not modify any screenshot.
    private fun visualRemaining(deadline:Long):Long=(deadline-SystemClock.elapsedRealtime()).also{check(it>0){"Actual screenshot readiness exceeded 5 seconds"}}
    private fun visualWait(deadline:Long,description:String,condition:()->Boolean) {
        while(true) {
            visualRemaining(deadline)
            val ready=condition()
            check(SystemClock.elapsedRealtime()<deadline){"Actual screenshot readiness failed: $description"}
            if(ready)return
            SystemClock.sleep(minOf(100L,visualRemaining(deadline)))
        }
    }
    private fun sameWorkout(uid:String,capture:String):Boolean=compose.runOnUiThread {
        compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED && compose.activity.hasWindowFocus() &&
            model().editors.screen.value=="session" && model().state.account?.uid==uid && app.auth.account?.uid==uid &&
            model().state.draft?.get("captureId")==str(capture) && app.database.draft(uid)?.get("captureId")==str(capture)
    }
    private fun platformTextBounds(expected:Map<String,Boolean>):Map<String,String> {
        val result=linkedMapOf<String,String>()
        val root=instrumentation.uiAutomation.rootInActiveWindow ?: return result
        // Never traverse an IME or other app's active accessibility tree.
        if(root.packageName?.toString()!=app.packageName){root.recycle();return result}
        val ambiguous=mutableSetOf<String>()
        val width=device.displayWidth;val height=device.displayHeight
        fun visit(node:android.view.accessibility.AccessibilityNodeInfo) {
            try {
                val label=node.text?.toString();val editable=label?.let{expected[it]}
                if(label!=null && editable!=null && node.packageName?.toString()==app.packageName && node.isVisibleToUser && (!editable || node.isEditable)) {
                    val b=android.graphics.Rect();node.getBoundsInScreen(b)
                    if(!b.isEmpty && b.left>=0 && b.top>=0 && b.right<=width && b.bottom<=height) {
                        val position=b.toShortString();val previous=result.putIfAbsent(label,position)
                        if(previous!=null && previous!=position)ambiguous.add(label)
                    }
                }
                for(i in 0 until node.childCount)node.getChild(i)?.let{visit(it)}
            }finally{node.recycle()}
        }
        visit(root);ambiguous.forEach{result.remove(it)};return result
    }
    private fun stablePlatformText(deadline:Long,uid:String,capture:String,expected:Map<String,Boolean>):Map<String,String> {
        var previous:Map<String,String>?=null
        visualWait(deadline,"visible actual app text $expected") {
            val current=platformTextBounds(expected)
            if(!sameWorkout(uid,capture) || current.keys!=expected.keys){previous=null;false}
            else {val stable=current==previous;previous=current;stable}
        }
        return requireNotNull(previous)
    }
    private fun committedWorkoutFrame(deadline:Long,uid:String,capture:String) {
        check(android.os.Build.VERSION.SDK_INT>=29 && android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())
        check(sameWorkout(uid,capture))
        val latch=java.util.concurrent.CountDownLatch(1);val callback=Runnable{latch.countDown()}
        val view=compose.runOnUiThread{compose.activity.window.decorView}
        val observer=compose.runOnUiThread {
            check(view===compose.activity.window.decorView && view.isAttachedToWindow && view.isShown && view.isHardwareAccelerated)
            view.viewTreeObserver.also{check(it.isAlive)}
        }
        try {
            compose.runOnUiThread {
                check(observer.isAlive && view===compose.activity.window.decorView && view.isAttachedToWindow)
                observer.registerFrameCommitCallback(callback);view.postInvalidateOnAnimation()
            }
            check(latch.await(visualRemaining(deadline),java.util.concurrent.TimeUnit.MILLISECONDS)){"Actual workout frame was not committed"}
        }finally{compose.runOnUiThread{if(observer.isAlive)observer.unregisterFrameCommitCallback(callback)}}
        // Frame submission is not proof of display scanout. Allow the real
        // UI to settle, recheck visibility, then capture the full display.
        device.waitForIdle(minOf(750L,visualRemaining(deadline)))
        check(sameWorkout(uid,capture) && compose.runOnUiThread{view===compose.activity.window.decorView && view.isAttachedToWindow && view.isShown})
        visualRemaining(deadline)
    }
    @Before fun consentAndLanguage(){
        check(InstrumentationRegistry.getArguments().getString("gymLiveQa")=="isolated-gymm-178fb")
        check(BuildConfig.FIREBASE_PROJECT=="gymm-178fb")
        compose.runOnIdle{model().language("es")}
    }
    @Test fun prepareBaseline() {
        check(installedVersionCode()==1L)
        check(app.auth.account==null)
        val email="gym-android-pilot-${UUID.randomUUID().toString().replace("-","")}@example.invalid"
        val password=UUID.randomUUID().toString()+UUID.randomUUID().toString()
        // The host can redact assertion output even if typing/login fails.
        fixtureFile.writeText(obj("email" to str(email),"password" to str(password),"createdAt" to str(Instant.now().toString())).toString())
        compose.onNodeWithText("Crear cuenta").performScrollTo().performClick()
        compose.onNodeWithText("Crear una cuenta").assertExists()
        compose.onNode(hasSetTextAction() and hasText("Correo electrónico")).performScrollTo().performTextInput(email)
        compose.onNode(hasSetTextAction() and hasText("Contraseña")).performScrollTo().performTextInput(password)
        compose.activityRule.scenario.onActivity { activity ->
            activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .hideSoftInputFromWindow(activity.window.decorView.windowToken,0)
        }
        compose.onNodeWithText("Crear cuenta").performScrollTo().performClick()
        waitFor{app.auth.account!=null || (!model().state.busy && model().state.message!=null)}
        check(app.auth.account!=null){"Synthetic signup failed: ${model().state.message}"}
        compose.waitUntil(45000){compose.onAllNodesWithText("Rutinas").fetchSemanticsNodes().isNotEmpty()}
        val uid=app.auth.account!!.uid
        // Reproduce the shipped 0.1 failure in the actual installed binary.
        val failure=runCatching{runBlocking{app.repository.refresh(app.auth.scope())}}.exceptionOrNull()
        check(failure is ApiFailure && failure.status==403)
        compose.mainClock.advanceTimeBy(6000);compose.waitForIdle()
        offline(true)
        tap("Rutinas");compose.onNodeWithContentDescription("Crear rutina").performClick()
        compose.onNode(hasSetTextAction() and hasText("Nombre de la rutina")).performTextInput("APK device QA")
        compose.onNode(hasSetTextAction() and hasText("Nombre del ejercicio")).performTextInput("APK strength QA")
        compose.onNode(hasSetTextAction() and hasText("Series")).performTextReplacement("1")
        scrollTo("Guardar rutina");tap("Guardar rutina")
        compose.waitUntil(30000){compose.onAllNodesWithText("Tus rutinas").fetchSemanticsNodes().isNotEmpty()}
        compose.mainClock.advanceTimeBy(6000);compose.waitForIdle();SystemClock.sleep(4500)
        val routine=app.database.pending(uid).single{it.kind=="routine.save"}.entity
        scrollTo("Entrenar");tap("Entrenar")
        compose.waitUntil(30000){compose.onAllNodesWithText("Peso corporal, kg (opcional)").fetchSemanticsNodes().isNotEmpty()}
        compose.onNode(hasSetTextAction() and hasText("Peso corporal, kg (opcional)")).performTextReplacement("70")
        val blank=hasSetTextAction() and SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(""))
        compose.onAllNodes(blank)[0].performTextReplacement("12,5")
        compose.onAllNodes(blank)[0].performTextReplacement("8")
        compose.onNode(hasText("00:00") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Duración, segundos")).performTextReplacement("120")
        tap("Iniciar descanso")
        val rest=app.timer.state()!!;check(rest.scheduled)
        fixtureFile.writeText(obj("email" to str(email),"password" to str(password),"uid" to str(uid),"createdAt" to str(Instant.now().toString()),
            "routine" to str(routine),"capture" to str(rest.capture),"dueEpoch" to JsonPrimitive(rest.startEpoch+120000)).toString())
        device.pressHome();device.sleep()
    }
    @Test fun verifyCompactChrome()=verifyChrome(compact=true)
    private fun verifyChrome(compact:Boolean) {
        check(installedVersionCode()==5L)
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content;val capture=f.getValue("capture").jsonPrimitive.content
        check(app.auth.account?.uid==uid && f.getValue("email").jsonPrimitive.content.startsWith("gym-android-pilot-"))
        offline(true)
        val expectedScale=if(compact)1.5f else 1f
        check(if(compact)compose.activity.resources.configuration.screenWidthDp==320 else compose.activity.resources.configuration.screenWidthDp>=360)
        check(kotlin.math.abs(compose.density.fontScale-expectedScale)<.001f)
        val imagePrefix=if(compact)"native-live-qa-compact" else "native-live-qa-default"
        val screenWidthDp=compose.onRoot().fetchSemanticsNode().boundsInRoot.width/compose.density.density
        val tabRole=SemanticsMatcher.expectValue(SemanticsProperties.Role,androidx.compose.ui.semantics.Role.Tab)
        fun tab(title:String)=compose.onNode(hasText(title) and tabRole)
        val stages=mutableListOf<JsonObject>()
        val evidenceFile=File(app.filesDir,if(compact)"native-live-qa-chrome.json" else "native-live-qa-default-chrome.json")
        fun record(stage:JsonObject) {
            stages.add(stage)
            evidenceFile.writeText(obj("stage" to str("chrome-observed"),"compact" to JsonPrimitive(compact),"screenWidthDp" to JsonPrimitive(screenWidthDp),
                "fontScale" to JsonPrimitive(compose.density.fontScale),"observations" to JsonArray(stages)).toString())
        }
        fun bars(dark:Boolean):JsonObject {
            var result=obj()
            compose.runOnIdle {
                check(compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED && compose.activity.hasWindowFocus())
                check(model().state.dark==dark && model().state.account?.uid==uid && model().state.draft?.get("captureId")==str(capture))
                val window=compose.activity.window
                val controller=androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
                check(controller.isAppearanceLightStatusBars==!dark && controller.isAppearanceLightNavigationBars==!dark)
                val contrastPreserved=if(android.os.Build.VERSION.SDK_INT>=29)window.isNavigationBarContrastEnforced else false
                check(contrastPreserved)
                result=obj("darkAppTheme" to JsonPrimitive(dark),
                    "lightStatusBarAppearance" to JsonPrimitive(controller.isAppearanceLightStatusBars),
                    "lightNavigationBarAppearance" to JsonPrimitive(controller.isAppearanceLightNavigationBars),
                    "platformNavigationContrastPreserved" to JsonPrimitive(contrastPreserved))
            }
            return result
        }
        fun inspect(labels:List<String>):JsonArray {
            val root=compose.onRoot().fetchSemanticsNode().boundsInRoot
            val width=root.width/compose.density.density
            check(if(compact)kotlin.math.abs(width-320f)<.5f else width>=360f)
            var previous:androidx.compose.ui.geometry.Rect?=null
            val textFailures=mutableListOf<String>()
            val observations=labels.map { title ->
                val item=tab(title).assertIsDisplayed().assertIsEnabled()
                val bounds=item.fetchSemanticsNode().boundsInRoot
                check(bounds.width/compose.density.density>=48f && bounds.height/compose.density.density>=48f)
                check(bounds.left>=root.left && bounds.right<=root.right && bounds.top>=root.top && bounds.bottom<=root.bottom)
                check(previous?.let{it.right<=bounds.left+.5f} ?: true);previous=bounds
                val label=compose.onNode(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true)
                val results=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                label.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(results)}
                val labelBounds=label.fetchSemanticsNode().boundsInRoot
                val metrics=JsonArray(results.map{ result -> obj(
                    "text" to str(result.layoutInput.text.text),"width" to JsonPrimitive(result.size.width),"height" to JsonPrimitive(result.size.height),
                    "constraints" to str(result.layoutInput.constraints.toString()),"fontSize" to str(result.layoutInput.style.fontSize.toString()),
                    "lineHeight" to str(result.layoutInput.style.lineHeight.toString()),"density" to JsonPrimitive(result.layoutInput.density.density),
                    "fontScale" to JsonPrimitive(result.layoutInput.density.fontScale),"lineCount" to JsonPrimitive(result.lineCount),
                    "widthOverflow" to JsonPrimitive(result.didOverflowWidth),"heightOverflow" to JsonPrimitive(result.didOverflowHeight),
                    "paragraphWidth" to JsonPrimitive(result.multiParagraph.width),"paragraphHeight" to JsonPrimitive(result.multiParagraph.height),
                    "maxIntrinsicWidth" to JsonPrimitive(result.multiParagraph.maxIntrinsicWidth),
                    "visibleLineEnds" to JsonArray((0 until result.lineCount).map{JsonPrimitive(result.getLineEnd(it,visibleEnd=true))}),
                    "ellipsizedLines" to JsonArray((0 until result.lineCount).map{JsonPrimitive(result.isLineEllipsized(it))}),
                    "lineBounds" to JsonArray((0 until result.lineCount).map{line->JsonArray(listOf(result.getLineLeft(line),result.getLineTop(line),result.getLineRight(line),result.getLineBottom(line)).map{JsonPrimitive(it)})}))})
                record(obj("diagnosticLabel" to str(title),"targetBounds" to str(bounds.toString()),"labelBounds" to str(labelBounds.toString()),"textMetrics" to metrics))
                val fits=results.isNotEmpty() && results.all{it.lineCount==1 && !it.hasVisualOverflow && kotlin.math.abs(it.layoutInput.density.fontScale-expectedScale)<.001f &&
                    !it.isLineEllipsized(0) && it.getLineEnd(0,visibleEnd=true)==title.length &&
                    it.getLineLeft(0)>=0f && it.getLineRight(0)<=it.size.width && it.getLineTop(0)>=0f && it.getLineBottom(0)<=it.size.height}
                if(!fits)textFailures.add("$title; $metrics")
                check(labelBounds.left>=bounds.left && labelBounds.right<=bounds.right && labelBounds.top>=bounds.top && labelBounds.bottom<=bounds.bottom)
                obj("label" to str(title),"targetBounds" to str(bounds.toString()),"labelBounds" to str(labelBounds.toString()),
                    "singleLineFits" to JsonPrimitive(fits),"fontScale" to JsonPrimitive(compose.density.fontScale))
            }
            check(textFailures.isEmpty()){ "Compact tab labels must fit on one line: ${textFailures.joinToString("\n")}" }
            return JsonArray(observations)
        }
        val keys=listOf("home","routines","history","progress","settings")
        fun touchTab(title:String,screen:String) {
            val item=tab(title).assertIsDisplayed().assertIsEnabled();val bounds=item.fetchSemanticsNode().boundsInRoot
            val overlays=compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes()
            check(overlays.none{it.boundsInRoot.contains(bounds.center)})
            item.performTouchInput{click(center)}
            compose.waitUntil(5000){
                var accepted=false
                compose.runOnIdle{accepted=model().editors.screen.value==screen && model().state.account?.uid==uid && model().state.draft?.get("captureId")==str(capture)}
                accepted
            }
            tab(title).assertIsSelected()
        }
        fun revealSetting(title:String) {
            scrollTo(title);compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        }
        fun touchControl(node:SemanticsNodeInteraction) {
            node.assertIsDisplayed().assertIsEnabled()
            val bounds=node.fetchSemanticsNode().boundsInRoot
            val viewport=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
            check(bounds.left>=viewport.left && bounds.right<=viewport.right && bounds.top>=viewport.top && bounds.bottom<=viewport.bottom)
            val overlays=compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes()
            check(overlays.none{it.boundsInRoot.contains(bounds.center)})
            node.performTouchInput{click(center)}
        }
        val spanish=listOf("Hoy","Rutinas","Historial","Progreso","Ajustes")
        val english=listOf("Today","Routines","History","Progress","Settings")
        compose.waitUntil(5000){
            var ready=false
            compose.runOnIdle{ready=model().editors.screen.value=="home" && model().state.account?.uid==uid && model().state.draft?.get("captureId")==str(capture)}
            ready && compose.onAllNodes(hasText("Hoy") and tabRole).fetchSemanticsNodes().isNotEmpty()
        }
        // The separate chrome tour waits for the ordinary transient notice to
        // finish naturally. The original Home-entry phase still requires it
        // actively visible during its single Resume touch, without dismissal.
        compose.waitUntil(5000){compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes().isEmpty()}
        check(device.takeScreenshot(File(app.filesDir,"$imagePrefix-dark.png")))
        record(bars(true).with("language" to str("es")))
        record(obj("language" to str("es"),"labels" to inspect(spanish)))
        spanish.forEachIndexed{index,title->touchTab(title,keys[index])}
        revealSetting("Tema oscuro")
        touchControl(compose.onNode(isToggleable()).performScrollTo().assertIsOn())
        compose.waitForIdle();touchTab("Hoy","home")
        check(device.takeScreenshot(File(app.filesDir,"$imagePrefix-light.png")))
        record(bars(false).with("language" to str("es"),"labels" to inspect(spanish)))
        spanish.forEachIndexed{index,title->touchTab(title,keys[index])}
        revealSetting("Idioma: Español")
        touchControl(compose.onNodeWithText("Idioma: Español"))
        compose.onNodeWithText("English").assertIsDisplayed().performTouchInput{click(center)};compose.waitForIdle()
        touchTab("Today","home")
        check(device.takeScreenshot(File(app.filesDir,"$imagePrefix-en-light.png")))
        record(bars(false).with("language" to str("en"),"labels" to inspect(english)))
        english.forEachIndexed{index,title->touchTab(title,keys[index])}
        revealSetting("Dark theme")
        touchControl(compose.onNode(isToggleable()).performScrollTo().assertIsOff())
        compose.waitForIdle();touchTab("Today","home")
        check(device.takeScreenshot(File(app.filesDir,"$imagePrefix-en-dark.png")))
        record(bars(true).with("language" to str("en"),"labels" to inspect(english)))
        english.forEachIndexed{index,title->touchTab(title,keys[index])}
        revealSetting("Language: English")
        touchControl(compose.onNodeWithText("Language: English"))
        compose.onNodeWithText("Español").assertIsDisplayed().performTouchInput{click(center)};compose.waitForIdle()
        touchTab("Hoy","home");bars(true)
        compose.runOnIdle{check(model().state.language=="es")}
        evidenceFile.writeText(obj("stage" to str("chrome-touch-verified"),"compact" to JsonPrimitive(compact),"screenWidthDp" to JsonPrimitive(screenWidthDp),
                "fontScale" to JsonPrimitive(compose.density.fontScale),"observations" to JsonArray(stages),
            "allTabsPhysicalTouchVerified" to JsonPrimitive(true),"devicePreferencesRestored" to JsonPrimitive(true),
            "preservedCaptureVerified" to JsonPrimitive(true)).toString())
    }
    private fun verifyCronoSetInputs(compact:Boolean,uid:String,capture:String) {
        val prefix=if(compact)"native-live-qa-compact" else "native-live-qa-default"
        // The original exposed Resume + notice gate has already passed. Allow
        // its normal transient notice to expire before touching numeric fields.
        val dismiss=SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        compose.waitUntil(5000){compose.onAllNodes(dismiss).fetchSemanticsNodes().isEmpty()}
        scrollTo("1. APK strength QA")
        val observations=mutableListOf<JsonObject>()
        fun verifyInput(label:String,description:String,field:String,expected:String,temporary:String):SemanticsNodeInteraction {
            val node=compose.onNode(hasSetTextAction() and hasContentDescription(description))
            val labelNode=compose.onNode(hasText(label) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true)
            labelNode.performScrollTo()
            node.performScrollTo().assertIsDisplayed().assertIsEnabled()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(expected)))
            val bounds=node.fetchSemanticsNode().boundsInRoot
            val viewport=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
            check(bounds.width/compose.density.density>=48f && bounds.height/compose.density.density>=48f)
            check(bounds.left>=viewport.left && bounds.right<=viewport.right && bounds.top>=viewport.top && bounds.bottom<=viewport.bottom)
            check(compose.onAllNodes(dismiss).fetchSemanticsNodes().none{it.boundsInRoot.contains(bounds.center)})
            labelNode.assertIsDisplayed()
            val labelBounds=labelNode.fetchSemanticsNode().boundsInRoot
            check(labelBounds.left>=viewport.left && labelBounds.right<=viewport.right && labelBounds.top>=viewport.top && labelBounds.bottom<=viewport.bottom)
            val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            labelNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            check(layouts.isNotEmpty() && layouts.all{!it.hasVisualOverflow && !it.isLineEllipsized(it.lineCount-1) && it.getLineEnd(it.lineCount-1,visibleEnd=true)==label.length})
            compose.runOnIdle {check(model().state.draft?.get("captureId")==str(capture) && model().state.account?.uid==uid && compose.activity.hasWindowFocus())}
            node.performTouchInput{click(center)};node.assertIsFocused()
            // A real edit, not a no-op re-entry, exercises the new callback.
            // Restore the original typed intent before any later alarm/save gate.
            fun assertStored(value:String) {
                val saved=app.database.draft(uid)!!
                val row=saved.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject
                check(saved["captureId"]==str(capture) && saved["bodyweight"]==str("70") && row[field]==str(value))
            }
            node.performTextReplacement(temporary)
            node.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(temporary)))
            assertStored(temporary)
            node.performTextReplacement(expected)
            node.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(expected)))
            assertStored(expected)
            compose.activityRule.scenario.onActivity{activity -> activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .hideSoftInputFromWindow(activity.window.decorView.windowToken,0)}
            compose.waitUntil(5000){
                var hidden=false
                compose.runOnIdle{hidden=androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                    ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==false}
                hidden
            }
            compose.waitForIdle()
            observations.add(obj("label" to str(label),"bounds" to str(bounds.toString()),"labelBounds" to str(labelBounds.toString()),"focusedByPhysicalTouch" to JsonPrimitive(true),
                "temporaryEditPersisted" to JsonPrimitive(true),"originalValueRestored" to JsonPrimitive(true),"labelFits" to JsonPrimitive(true)))
            return node
        }
        val load=verifyInput("Carga kg","Ejercicio 1, Serie 1, Carga kg","weight","12,5","13,5")
        val reps=verifyInput("Repeticiones","Ejercicio 1, Serie 1, Repeticiones","reps","8","9")
        load.performScrollTo().assertIsDisplayed();reps.performScrollTo().assertIsDisplayed();load.assertIsDisplayed()
        // Both fields must be visibly reachable; the image contains only this
        // isolated synthetic workout. No account/settings imagery is captured.
        check(device.takeScreenshot(File(app.filesDir,"$prefix-set.png")))
        val saved=app.database.draft(uid)!!;val set=saved.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject
        check(saved["captureId"]==str(capture) && saved["bodyweight"]==str("70") && set["weight"]==str("12,5") && set["reps"]==str("8"))
        File(app.filesDir,"$prefix-set.json").writeText(obj("screenWidthDp" to JsonPrimitive(compose.activity.resources.configuration.screenWidthDp),
            "fontScale" to JsonPrimitive(compose.density.fontScale),"inputs" to JsonArray(observations),
            "captureAndTypedValuesPreserved" to JsonPrimitive(true),"bodyweightSeparate" to JsonPrimitive(true)).toString())
    }
    @Test fun verifyCompactHomeEntry() {
        check(installedVersionCode()==5L)
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content;val capture=f.getValue("capture").jsonPrimitive.content
        check(app.auth.account?.uid==uid && f.getValue("email").jsonPrimitive.content.startsWith("gym-android-pilot-"))
        offline(true)
        check(compose.activity.resources.configuration.screenWidthDp==320)
        check(kotlin.math.abs(compose.density.fontScale-1.5f)<.001f)
        val rootWidth=compose.onRoot().fetchSemanticsNode().boundsInRoot.width/compose.density.density
        check(kotlin.math.abs(rootWidth-320f)<.5f)
        val dismiss=SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        compose.waitUntil(5000){compose.onAllNodes(dismiss).fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Sin conexión. Tus cambios se conservan en este dispositivo.").assertIsDisplayed()
        compose.onNodeWithText("Hoy").assertIsSelected()
        val resume=compose.onNodeWithText("Continuar entrenamiento")
        var previous:androidx.compose.ui.geometry.Rect?=null
        var compactPreflightFailure:Throwable?=null
        try { compose.waitUntil(5000) {
            runCatching {
                resume.assertIsDisplayed().assertIsEnabled()
                val bounds=resume.fetchSemanticsNode().boundsInRoot
                val list=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
                val viewport=list.boundsInRoot
                check(list.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()==0f) { "Compact Home list has scrolled" }
                check(bounds.width>0 && bounds.height>0 && bounds.left>=viewport.left && bounds.right<=viewport.right &&
                    bounds.top>=viewport.top && bounds.bottom<=viewport.bottom) { "Compact action is not fully in its viewport" }
                val overlays=compose.onAllNodes(dismiss).fetchSemanticsNodes().map { it.boundsInRoot }
                check(overlays.isNotEmpty() && overlays.none { it.width>0 && it.height>0 && it.contains(bounds.center) }) { "Compact action hit point is not exposed under an active notice" }
                compose.runOnIdle {
                    check(compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED && compose.activity.hasWindowFocus()) { "Compact Activity is not resumed/focused" }
                    check(model().editors.screen.value=="home" && model().state.draft?.get("captureId")==str(capture)) { "Compact Home capture mismatch" }
                }
                val stable=bounds==previous;previous=bounds;stable
            }.onFailure { compactPreflightFailure=it }.getOrDefault(false)
        } } catch(failure:Throwable) {
            throw AssertionError("Compact Home preflight failed; last=${compactPreflightFailure?.message}\n${compose.onRoot().printToString()}",failure)
        }
        val buttonBounds=resume.fetchSemanticsNode().boundsInRoot
        val overlayBounds=compose.onAllNodes(dismiss).fetchSemanticsNodes().map { it.boundsInRoot }
        check(buttonBounds==previous && overlayBounds.isNotEmpty() && overlayBounds.none { it.contains(buttonBounds.center) })
        check(buttonBounds.height/compose.density.density>=64f)
        val pendingNotice=compose.onNodeWithText("1 cambio local · sincronización pendiente").assertIsDisplayed()
        val noticeBounds=pendingNotice.fetchSemanticsNode().boundsInRoot
        val viewBounds=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
        check(noticeBounds.top>=buttonBounds.bottom && noticeBounds.left>=viewBounds.left && noticeBounds.right<=viewBounds.right && noticeBounds.bottom<=viewBounds.bottom)
        check(overlayBounds.none{it.width>0 && it.height>0 && it.overlaps(noticeBounds)})
        check(device.takeScreenshot(File(app.filesDir,"native-live-qa-compact-home.png")))
        val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        resume.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        check(layouts.isNotEmpty())
        val metrics=JsonArray(layouts.map { result -> obj("text" to str(result.layoutInput.text.text),
            "width" to JsonPrimitive(result.size.width),"height" to JsonPrimitive(result.size.height),
            "paragraphWidth" to JsonPrimitive(result.multiParagraph.width),"paragraphHeight" to JsonPrimitive(result.multiParagraph.height),
            "lineCount" to JsonPrimitive(result.lineCount),"widthOverflow" to JsonPrimitive(result.didOverflowWidth),
            "heightOverflow" to JsonPrimitive(result.didOverflowHeight),"fontScale" to JsonPrimitive(result.layoutInput.density.fontScale)) })
        val compactFile=File(app.filesDir,"native-live-qa-compact.json")
        var compact=obj("stage" to str("compact-layout-observed"),"screenWidthDp" to JsonPrimitive(rootWidth),
            "fontScale" to JsonPrimitive(compose.density.fontScale),"buttonBounds" to str(buttonBounds.toString()),
            "overlayBounds" to JsonArray(overlayBounds.map { str(it.toString()) }),"persistentNoticeBounds" to str(noticeBounds.toString()),
            "persistentNoticeExposed" to JsonPrimitive(true),"homeScrolled" to JsonPrimitive(false),"textMetrics" to metrics)
        compactFile.writeText(compact.toString())
        check(layouts.none { it.hasVisualOverflow }) { "Real compact action text overflow: $metrics" }
        compose.onNodeWithText("Sin conexión. Tus cambios se conservan en este dispositivo.").assertIsDisplayed()
        check(resume.fetchSemanticsNode().boundsInRoot==buttonBounds)
        val finalList=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode()
        val finalOverlays=compose.onAllNodes(dismiss).fetchSemanticsNodes().map { it.boundsInRoot }
        check(finalList.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()==0f)
        check(finalOverlays.isNotEmpty() && finalOverlays.none { it.width>0 && it.height>0 && it.contains(buttonBounds.center) })
        compose.runOnIdle {
            check(compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED && compose.activity.hasWindowFocus())
            check(model().editors.screen.value=="home" && model().state.account?.uid==uid && model().state.draft?.get("captureId")==str(capture))
        }
        check(resume.fetchSemanticsNode().boundsInRoot==buttonBounds)
        resume.performTouchInput { click(center) }
        var compactDestinationFailure:Throwable?=null
        try { compose.waitUntil(15000) {
            runCatching {
                compose.runOnIdle {
                    check(compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED && compose.activity.hasWindowFocus())
                    check(model().editors.screen.value=="session" && model().state.account?.uid==uid &&
                        model().state.draft?.get("captureId")==str(capture))
                }
                compose.onNodeWithText("Entrenamiento").assertIsDisplayed();true
            }.onFailure { compactDestinationFailure=it }.getOrDefault(false)
        } } catch(failure:Throwable) {
            throw AssertionError("Compact Resume destination failed; last=${compactDestinationFailure?.message}\n${compose.onRoot().printToString()}",failure)
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Peso corporal, kg (opcional)"))
        compose.onNode(hasSetTextAction() and hasText("Peso corporal, kg (opcional)"))
            .performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("70")))
        check(app.database.draft(uid)?.get("captureId")==str(capture))
        val visualDeadline=SystemClock.elapsedRealtime()+5000L
        val expectedVisual=mapOf("Entrenamiento" to false,"70" to true)
        val platformBounds=stablePlatformText(visualDeadline,uid,capture,expectedVisual)
        committedWorkoutFrame(visualDeadline,uid,capture)
        compose.onNodeWithText("Entrenamiento").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("Peso corporal, kg (opcional)")).assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("70")))
        check(platformTextBounds(expectedVisual)==platformBounds && platformTextBounds(mapOf("Continuar entrenamiento" to false)).isEmpty())
        check(sameWorkout(uid,capture));visualRemaining(visualDeadline)
        check(device.takeScreenshot(File(app.filesDir,"native-live-qa-compact-workout.png")))
        compact=compact.with("stage" to str("compact-touch-verified"),"singlePhysicalResumeTap" to JsonPrimitive(true),
            "preservedCaptureAndBodyweightVerified" to JsonPrimitive(true),"textFits" to JsonPrimitive(true),
            "workoutFrameCommitted" to JsonPrimitive(true),"actualWorkoutTextBounds" to JsonObject(platformBounds.mapValues{str(it.value)}))
        compactFile.writeText(compact.toString())
        verifyCronoSetInputs(compact=true,uid=uid,capture=capture)
    }
    @Test fun verifyUpgradeAndSync() {
        check(installedVersionCode()==5L)
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content
        check(f.getValue("email").jsonPrimitive.content.startsWith("gym-android-pilot-"));check(app.auth.account?.uid==uid)
        val capture=f.getValue("capture").jsonPrimitive.content
        val draft=app.database.draft(uid)!!;check(draft["captureId"]==str(capture))
        val set=draft.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject
        check(set["weight"]==str("12,5") && set["reps"]==str("8"))
        check(app.database.pending(uid).any{it.kind=="routine.save"})
        // The host observes the cold notification before starting this second
        // instrumentation process (which may clear notifications on startup).
        val observed=json.parseToJsonElement(File("/data/local/tmp/gym-cold-alarm-observed.json").readText()).jsonObject
        val late=observed.getValue("postTime").jsonPrimitive.long-f.getValue("dueEpoch").jsonPrimitive.long
        check(late in 0..5000){"Cold offline alarm exceeded the five-second target"}
        check(app.timer.state()!!.notified)
        // Original display/font overrides have been restored by the host. The
        // extra default-width chrome prelude precedes the second alarm timing;
        // all original upgrade, single Resume and round-trip assertions follow.
        verifyChrome(compact=false)
        offline(false)
        compose.waitUntil(45000){compose.onAllNodesWithContentDescription("Sincronizar").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Sincronizar").performClick()
        waitFor{app.database.pending(uid).isEmpty()}
        compose.waitUntil(30000){compose.onAllNodesWithText("Continuar entrenamiento").fetchSemanticsNodes().isNotEmpty()}
        val resume=compose.onNodeWithText("Continuar entrenamiento")
        // The workout-first Home action must be usable without scrolling.
        val dismissOverlay=SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        fun hitEvidence():JsonObject {
            val bounds=resume.fetchSemanticsNode().boundsInRoot
            val overlays=compose.onAllNodes(dismissOverlay).fetchSemanticsNodes().map { it.boundsInRoot }
            var resumed=false;var focused=false
            compose.runOnIdle {
                resumed=compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED
                focused=compose.activity.hasWindowFocus()
            }
            return obj("buttonBounds" to str(bounds.toString()),
                "dismissOverlayBounds" to JsonArray(overlays.map { str(it.toString()) }),
                "buttonCenterCovered" to JsonPrimitive(overlays.any { it.width>0 && it.height>0 && it.contains(bounds.center) }),
                "activityResumed" to JsonPrimitive(resumed),"windowFocused" to JsonPrimitive(focused))
        }
        val initialHitEvidence=hitEvidence()
        fun navigationFailure(stage:String,failure:Throwable):AssertionError {
            var state="unavailable"
            runCatching {
                compose.runOnIdle {
                    val vm=model()
                    state="screen=${vm.editors.screen.value}, ownerMatches=${vm.editors.owner==uid}, " +
                        "accountMatches=${vm.state.account?.uid==uid}, captureMatches=${vm.state.draft?.get("captureId")==str(capture)}, " +
                        "draftPresent=${vm.state.draft!=null}, lifecycle=${compose.activity.lifecycle.currentState}, " +
                        "windowFocused=${compose.activity.hasWindowFocus()}"
                }
            }.onFailure { state="Activity diagnostic unavailable: ${it.javaClass.simpleName}" }
            val tree=runCatching { compose.onRoot().printToString() }
                .getOrElse { "Root diagnostic unavailable: ${it.javaClass.simpleName}" }
            val currentHit=runCatching { hitEvidence().toString() }
                .getOrElse { "Hit diagnostic unavailable: ${it.javaClass.simpleName}" }
            return AssertionError("$stage; $state; initialHit=$initialHitEvidence; currentHit=$currentHit\n$tree",failure)
        }
        var priorResumeBounds:androidx.compose.ui.geometry.Rect?=null
        var preflightFailure:Throwable?=null
        try {
            compose.waitUntil(5000) {
                runCatching {
                    resume.assertIsDisplayed().assertIsEnabled()
                    val bounds=resume.fetchSemanticsNode().boundsInRoot
                    val viewport=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
                    check(bounds.width>0 && bounds.height>0 && bounds.left>=viewport.left && bounds.right<=viewport.right &&
                        bounds.top>=viewport.top && bounds.bottom<=viewport.bottom) { "Resume is not fully in its viewport" }
                    val hit=hitEvidence()
                    check(hit.getValue("activityResumed").jsonPrimitive.boolean) { "Activity is not resumed" }
                    check(hit.getValue("windowFocused").jsonPrimitive.boolean) { "Activity window is not focused" }
                    check(!hit.getValue("buttonCenterCovered").jsonPrimitive.boolean) { "A dismissible overlay covers the actual Resume hit point" }
                    val settled=bounds==priorResumeBounds
                    priorResumeBounds=bounds
                    settled
                }.onFailure { preflightFailure=it }.getOrDefault(false)
            }
        } catch(failure:Throwable) {
            throw navigationFailure("Resume preflight failed; last=${preflightFailure?.message}",failure)
        }
        val acceptedHitEvidence=hitEvidence()
        if(!acceptedHitEvidence.getValue("activityResumed").jsonPrimitive.boolean ||
            !acceptedHitEvidence.getValue("windowFocused").jsonPrimitive.boolean ||
            acceptedHitEvidence.getValue("buttonCenterCovered").jsonPrimitive.boolean ||
            resume.fetchSemanticsNode().boundsInRoot!=priorResumeBounds) {
            throw navigationFailure("Resume hit point changed before the single touch: $acceptedHitEvidence",
                IllegalStateException("Resume hit point is no longer usable"))
        }
        // One ordinary physical tap, only after its real hit point is usable.
        // Never set navigation or change the preserved workout from this test.
        resume.performTouchInput { click(center) }
        var destinationFailure:Throwable?=null
        var navigationStage="destination"
        try {
            compose.waitUntil(15000) {
                runCatching {
                    compose.runOnIdle {
                        check(compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED) { "Activity is not resumed after Resume" }
                        check(model().editors.screen.value=="session") { "Destination is not session" }
                        check(model().state.draft?.get("captureId")==str(capture)) { "Destination does not contain the preserved capture" }
                    }
                    compose.onNodeWithText("Entrenamiento").assertIsDisplayed()
                    true
                }.onFailure { destinationFailure=it }.getOrDefault(false)
            }
            destinationFailure=null
            navigationStage="preserved bodyweight layout/value"
            // This field follows the rest banner and may be below the fold.
            // Scroll normally, then verify its actual preserved editable value.
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Peso corporal, kg (opcional)"))
            compose.onNode(hasSetTextAction() and hasText("Peso corporal, kg (opcional)"))
                .performScrollTo().assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("70")))
        } catch(failure:Throwable) {
            throw navigationFailure("Resume $navigationStage failed; last=${destinationFailure?.message}; acceptedHit=$acceptedHitEvidence",failure)
        }
        val progressFile=File(app.filesDir,"native-live-qa-progress.json")
        var phaseProgress=obj("stage" to str("resume-verified"),"candidateVersion" to JsonPrimitive(installedVersionCode()),
            "coldOfflineAlarmLateMs" to JsonPrimitive(late),"singlePhysicalResumeTap" to JsonPrimitive(true),
            "resumeHomeScrolled" to JsonPrimitive(false),"resumeDestinationAndPreservedBodyweightVerified" to JsonPrimitive(true),
            "resumeInitialHit" to initialHitEvidence,"resumeAcceptedHit" to acceptedHitEvidence)
        progressFile.writeText(phaseProgress.toString())
        verifyCronoSetInputs(compact=false,uid=uid,capture=capture)
        // Lazy scrolling searches descendants before their semantics are merged.
        // Find the exercise text first, then its single merged rest control.
        val restButton=hasClickAction() and SemanticsMatcher("clickable rest duration") { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { Regex("\\d+:\\d{2}").matches(it.text) }==true
        }
        try {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("APK strength QA",substring=true))
            val control=compose.onNode(restButton).performScrollTo().assertIsDisplayed().assertIsEnabled()
            val bounds=control.fetchSemanticsNode().boundsInRoot
            check(bounds.width/compose.density.density>=48f && bounds.height/compose.density.density>=48f)
            check(compose.onAllNodes(dismissOverlay).fetchSemanticsNodes().none{it.boundsInRoot.contains(bounds.center)})
            control.performTouchInput{click(center)}
        } catch(failure:AssertionError) {
            throw AssertionError("Rest control unavailable after scrolling to its exercise:\n${compose.onRoot().printToString()}",failure)
        }
        val duration=compose.onNode(hasSetTextAction() and hasText("Duración, segundos")).performScrollTo().assertIsDisplayed()
        duration.performTouchInput{click(center)};duration.assertIsFocused().performTextReplacement("60")
        duration.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("60")))
        // A Material Dialog owns its own window, not the Activity token.
        val dialogView=(duration.fetchSemanticsNode().root as ViewRootForTest).view
        compose.runOnIdle{dialogView.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            .hideSoftInputFromWindow(dialogView.windowToken,0)}
        compose.waitUntil(5000){var hidden=false;compose.runOnIdle{hidden=androidx.core.view.ViewCompat.getRootWindowInsets(dialogView)
            ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==false};hidden}
        val confirm=compose.onNodeWithText("Iniciar descanso").assertIsDisplayed().assertIsEnabled()
        val confirmBounds=confirm.fetchSemanticsNode().boundsInRoot
        val dialogMatcher=SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)
        val dialogNode=compose.onNode(dialogMatcher).fetchSemanticsNode();val dialog=dialogNode.boundsInRoot
        check(confirm.fetchSemanticsNode().root==dialogNode.root)
        check(confirmBounds.width/compose.density.density>=48f && confirmBounds.height/compose.density.density>=48f){"Rest confirm target below 48dp: $confirmBounds"}
        check(confirmBounds.left>=dialog.left && confirmBounds.right<=dialog.right && confirmBounds.top>=dialog.top && confirmBounds.bottom<=dialog.bottom){"Rest confirm $confirmBounds clipped by dialog $dialog"}
        compose.runOnIdle{check(dialogView.hasWindowFocus()){ "Rest confirmation dialog is not focused" }}
        val previousGeneration=app.timer.state()?.generation
        confirm.performTouchInput{click(center)}
        try {compose.waitUntil(5000){
            val persisted=app.timer.state()
            var published=false;compose.runOnIdle{published=model().state.rest?.generation==persisted?.generation}
            persisted?.let{it.duration==60L && it.generation!=previousGeneration && it.running && it.owner==uid && it.capture==capture}==true &&
                published && compose.onAllNodes(dialogMatcher).fetchSemanticsNodes().isEmpty()
        }} catch(failure:Throwable) {
            val persisted=app.timer.state();val tree=runCatching{compose.onNode(dialogMatcher).printToString()}
                .getOrElse{runCatching{compose.onRoot().printToString()}.getOrDefault("No stable root")}
            throw AssertionError("Second real rest confirmation did not establish new timer: bounds=$confirmBounds dialog=$dialog duration=${persisted?.duration} running=${persisted?.running} samePreviousGeneration=${persisted?.generation==previousGeneration} message=${model().state.message}\n$tree",failure)
        }
        val next=app.timer.state()!!;val due=next.startEpoch+60000
        // Capture the new actual running gauge in the existing second rest.
        // Do not start a third alarm, reset its clock or change the deadline.
        scrollTo("Descanso en curso");compose.onNodeWithText("Descanso en curso").performScrollTo().assertIsDisplayed()
        val gauge=compose.onNodeWithContentDescription("Descanso restante").assertIsDisplayed()
        val fraction=gauge.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        check(fraction>0f && fraction<=1f && app.timer.state()?.generation==next.generation)
        check(device.takeScreenshot(File(app.filesDir,"native-live-qa-default-rest-active.png")))
        File(app.filesDir,"native-live-qa-default-rest-active.json").writeText(obj("remainingFraction" to JsonPrimitive(fraction),
            "durationSeconds" to JsonPrimitive(next.duration),"running" to JsonPrimitive(next.running),"existingAlarm" to JsonPrimitive(true)).toString())
        check(app.timer.remaining(next)>=45000L){"Running-rest visual check consumed too much of the existing alarm window"}
        offline(true);device.pressHome();device.sleep()
        waitFor(75000){app.getSystemService(NotificationManager::class.java).activeNotifications.any{it.id==42 && it.postTime>=due}}
        val second=app.getSystemService(NotificationManager::class.java).activeNotifications.single{it.id==42}
        check(second.postTime-due in 0..5000){"Repeated offline alarm exceeded the five-second target"}
        phaseProgress=phaseProgress.with("stage" to str("repeated-alarm-verified"),
            "repeatedOfflineAlarmLateMs" to JsonPrimitive(second.postTime-due),"secondAlarmProcess" to str("warm-instrumented"))
        progressFile.writeText(phaseProgress.toString())
        device.wakeUp();shell("wm dismiss-keyguard")
        // Waking the display leaves Launcher foreground after pressHome. Use
        // the app's registered launcher entry, not a synthetic lifecycle setter.
        // No capture extras or task-clearing flags are injected.
        val launcherResult=shell("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n es.codeoverdose.gym/.MainActivity")
        try {
            check(launcherResult.contains("Status: ok") && !launcherResult.contains("Error",ignoreCase=true)) { "Launcher entry failed: $launcherResult" }
            waitFor(15000){device.currentPackageName==app.packageName}
            compose.waitUntil(15000) {
                runCatching {
                    compose.runOnIdle {
                        check(compose.activity.lifecycle.currentState==Lifecycle.State.RESUMED && compose.activity.hasWindowFocus())
                        val acceptedIntent=compose.activity.intent
                        check(acceptedIntent.action==android.content.Intent.ACTION_MAIN &&
                            acceptedIntent.hasCategory(android.content.Intent.CATEGORY_LAUNCHER) &&
                            acceptedIntent.component?.className==MainActivity::class.java.name && !acceptedIntent.hasExtra("capture"))
                        check(model().editors.screen.value=="session")
                        check(model().state.account?.uid==uid && model().state.draft?.get("captureId")==str(capture))
                    }
                    compose.onNodeWithText("Entrenamiento").assertIsDisplayed()
                    true
                }.getOrDefault(false)
            }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Peso corporal, kg (opcional)"))
            compose.onNode(hasSetTextAction() and hasText("Peso corporal, kg (opcional)"))
                .performScrollTo().assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("70")))
        } catch(failure:Throwable) {
            throw navigationFailure("Launcher re-entry failed; currentPackage=${device.currentPackageName}; result=$launcherResult",failure)
        }
        phaseProgress=phaseProgress.with("stage" to str("launcher-reopened"),"launcherReentryVerified" to JsonPrimitive(true))
        progressFile.writeText(phaseProgress.toString())
        compose.mainClock.advanceTimeBy(6000);compose.waitForIdle();SystemClock.sleep(4500)
        scrollTo("Guardar entrenamiento");tap("Guardar entrenamiento")
        waitFor{app.database.pending(uid).any{it.kind=="session.create"&&it.entity==capture}}
        check(app.database.draft(uid)!!.getValue("submitted").jsonPrimitive.boolean)
        val queued=app.database.pending(uid).single{it.kind=="session.create"&&it.entity==capture}
        val expected=queued.payload.getValue("fields").jsonObject.let{fields->
            // Firestore stores Timestamp values at microsecond precision.
            fields.with("fecha" to timestamp(Instant.parse(requireNotNull(fields["fecha"].scalar())).truncatedTo(ChronoUnit.MICROS)))
        }
        val expectedHash=hash(encodeFields(expected))
        File(app.filesDir,"native-live-qa-expected.json").writeText(obj("captureId" to str(capture),"fieldsHash" to str(expectedHash),"fields" to encodeFields(expected)).toString())
        offline(false)
        compose.waitUntil(45000){compose.onAllNodesWithContentDescription("Sincronizar").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Sincronizar").performClick()
        waitFor{app.database.pending(uid).isEmpty()&&app.database.draft(uid)==null}
        val session=app.repository.sessions(uid,false).single{it.id==capture}
        check(hash(encodeFields(session.fields))==expectedHash){"Full typed session differs from the frozen offline intent"}
        check(session.fields["ejercicios"].values()[0].fields()["sets"].values()[0].fields().double("peso")==12.5)
        val report=obj("baselineVersion" to JsonPrimitive(1),"candidateVersion" to JsonPrimitive(installedVersionCode()),"preservedDraftAndQueue" to JsonPrimitive(true),
            "coldOfflineAlarmLateMs" to JsonPrimitive(late),"repeatedOfflineAlarmLateMs" to JsonPrimitive(second.postTime-due),"secondAlarmProcess" to str("warm-instrumented"),"fullTypedOfflineIntentMatched" to JsonPrimitive(true),"savedAndSynchronized" to JsonPrimitive(true),
            "resumeInitialHit" to initialHitEvidence,"resumeAcceptedHit" to acceptedHitEvidence,
            "resumeHomeScrolled" to JsonPrimitive(false),"launcherReentryVerified" to JsonPrimitive(true),
            "singlePhysicalResumeTap" to JsonPrimitive(true),"resumeDestinationAndPreservedBodyweightVerified" to JsonPrimitive(true))
        File(app.filesDir,"native-live-qa-result.json").writeText(report.toString())
    }

    /** Additional compact proof after the original confirmed save. Uses only
     * the existing synthetic account and a distinct unsent local capture. */
    @Test fun verifyCompactPreviousSession() {
        check(installedVersionCode()==5L && compose.activity.resources.configuration.screenWidthDp==320)
        check(kotlin.math.abs(compose.density.fontScale-1.5f)<.001f)
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content
        val original=f.getValue("capture").jsonPrimitive.content;val routine=f.getValue("routine").jsonPrimitive.content
        val email=f.getValue("email").jsonPrimitive.content
        check(email.startsWith("gym-android-pilot-") && app.auth.account?.uid==uid && app.auth.account?.email==email)
        check(app.database.draft(uid)==null && app.timer.state()==null && app.database.pending(uid).isEmpty())
        val file=File(app.filesDir,"native-live-qa-expected.json");val frozen=file.readBytes()
        val expected=json.parseToJsonElement(file.readText()).jsonObject.getValue("fieldsHash").jsonPrimitive.content
        val sessions=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        check(sessions.size==1 && sessions[original]==expected)
        val preferences=app.database.local("language") to app.database.local("theme")
        val restDuration=app.database.setting(uid,"rest.duration")
        check(preferences==("es" to "dark"))
        val reportFile=File(app.filesDir,"native-live-qa-previous-compact.json")
        var report=obj("stage" to str("preflight"),"screenWidthDp" to JsonPrimitive(320),"fontScale" to JsonPrimitive(compose.density.fontScale))
        fun record(stage:String,vararg values:Pair<String,JsonElement>){report=report.with("stage" to str(stage),*values);reportFile.writeText(report.toString())}
        record("preflight")
        val dismiss=SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        fun contained(b:androidx.compose.ui.geometry.Rect,within:androidx.compose.ui.geometry.Rect)=
            b.width>0 && b.height>0 && b.left>=within.left && b.top>=within.top && b.right<=within.right && b.bottom<=within.bottom
        fun touch(node:SemanticsNodeInteraction,viewport:Boolean=true,minSize:Boolean=true):androidx.compose.ui.geometry.Rect {
            if(viewport)node.performScrollTo()
            val bounds=activityTouchBounds(node,viewport,minSize)
            node.performTouchInput{click(center)};compose.waitForIdle();return bounds
        }
        fun visibleLabel(text:String):SemanticsNodeInteraction {
            val node=compose.onNode(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true)
            node.performScrollTo().assertIsDisplayed()
            val layout=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layout)}
            check(layout.isNotEmpty() && layout.all{!it.hasVisualOverflow && !it.isLineEllipsized(it.lineCount-1) && it.getLineEnd(it.lineCount-1,visibleEnd=true)==text.length})
            check(contained(node.fetchSemanticsNode().boundsInRoot,compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot))
            return node
        }
        var localCapture:String?=null;var failure:Throwable?=null
        try {
            offline(true)
            compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
            compose.waitUntil(5000){compose.onAllNodes(dismiss).fetchSemanticsNodes().isEmpty()}
            touch(compose.onNodeWithText("Rutinas"),viewport=false)
            scrollTo("Entrenar");touch(compose.onNodeWithText("Entrenar"))
            val initial=checkNotNull(app.database.draft(uid));val capture=initial.getValue("captureId").jsonPrimitive.content
            check(capture!=original && initial["routineId"]==str(routine) && initial["userId"]==str(uid) && initial["submitted"]==JsonPrimitive(false))
            localCapture=capture
            compose.waitUntil(5000){sameWorkout(uid,capture)}
            val offer=compose.runOnIdle{model().state.previousHistory?.offer(initial,0)}
            check(offer!=null && offer.source.document.id==original && offer.source.rows?.firstOrNull()==es.codeoverdose.gym.domain.PreviousSet("12.5","8"))
            val date=java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(java.util.Locale.forLanguageTag("es-ES"))
                .withZone(java.time.ZoneId.systemDefault()).format(offer.source.instant)
            val title="Última confirmada disponible: $date";val hint="Anterior: 12,5 kg · 8 reps"
            scrollTo("1. APK strength QA")
            visibleLabel(title)
            val fill=compose.onNodeWithText("Rellenar huecos")
            fill.performScrollTo().assertIsDisplayed().assertIsEnabled()
            visibleLabel(title);fill.assertIsDisplayed()
            val deadline=SystemClock.elapsedRealtime()+5000L
            val expectedText=mapOf(title to false,"Rellenar huecos" to false)
            val textBounds=stablePlatformText(deadline,uid,capture,expectedText)
            committedWorkoutFrame(deadline,uid,capture)
            check(platformTextBounds(expectedText)==textBounds && sameWorkout(uid,capture));visualRemaining(deadline)
            check(device.takeScreenshot(File(app.filesDir,"native-live-qa-previous-compact-reference.png")))
            // Seeing the date and values never mutates the new draft.
            visibleLabel(hint)
            val load=compose.onNode(hasSetTextAction() and hasContentDescription("Ejercicio 1, Serie 1, Carga kg"))
            val reps=compose.onNode(hasSetTextAction() and hasContentDescription("Ejercicio 1, Serie 1, Repeticiones"))
            load.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("")))
            reps.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("")))
            check(app.database.draft(uid)==initial)
            record("reference-visible","sourceIsOriginalConfirmed" to JsonPrimitive(true),"visibleDateAndHint" to JsonPrimitive(true),"noImplicitFill" to JsonPrimitive(true))
            fill.performScrollTo()
            check(sameWorkout(uid,capture))
            val tapBounds=touch(fill)
            val updated=es.codeoverdose.gym.domain.Capture.editSet(es.codeoverdose.gym.domain.Capture.editSet(initial,0,0,"weight","12.5"),0,0,"reps","8")
            compose.waitUntil(5000){app.database.draft(uid)==updated && compose.runOnUiThread{model().state.draft==updated}}
            fill.performScrollTo().assertIsNotEnabled()
            load.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("12.5")))
            reps.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("8")))
            load.assertIsDisplayed()
            val valuesDeadline=SystemClock.elapsedRealtime()+5000L
            val expectedValues=mapOf("12.5" to true,"8" to true)
            val valuesBounds=stablePlatformText(valuesDeadline,uid,capture,expectedValues)
            committedWorkoutFrame(valuesDeadline,uid,capture)
            check(platformTextBounds(expectedValues)==valuesBounds);visualRemaining(valuesDeadline)
            check(device.takeScreenshot(File(app.filesDir,"native-live-qa-previous-compact-filled.png")))
            check(app.database.draft(uid)==updated && app.timer.state()==null && app.database.pending(uid).isEmpty())
            record("filled","singlePhysicalFillTap" to JsonPrimitive(true),"fillTouchBounds" to str(tapBounds.toString()),
                "onlyExpectedFieldsChanged" to JsonPrimitive(true),"actualReferenceFrame" to JsonPrimitive(true),"actualFilledFrame" to JsonPrimitive(true))
            scrollTo("Descartar entrenamiento en curso");touch(compose.onNodeWithText("Descartar entrenamiento en curso"),minSize=false)
            val discard=compose.onNodeWithText("Descartar").assertIsDisplayed().assertIsEnabled()
            val dialog=compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)).fetchSemanticsNode()
            check(discard.fetchSemanticsNode().root==dialog.root && contained(discard.fetchSemanticsNode().boundsInRoot,dialog.boundsInRoot))
            discard.performTouchInput{click(center)}
            compose.waitUntil(5000){app.database.draft(uid)==null && compose.runOnUiThread{model().state.draft==null}}
            record("discarded","realDiscardVerified" to JsonPrimitive(true))
        }catch(e:Throwable){
            failure=e;runCatching{record("failed","failedAt" to report.getValue("stage"),"failureType" to str(e.javaClass.simpleName))};throw e
        }finally {
            try {
                check(app.auth.account?.uid==uid && app.auth.account?.email==email)
                app.database.draft(uid)?.let{remaining->
                    check(failure!=null && remaining["userId"]==str(uid) && remaining["routineId"]==str(routine)
                        && remaining["captureId"]!=str(original) && remaining["submitted"]==JsonPrimitive(false)
                        && (localCapture==null || remaining["captureId"]==str(localCapture!!)))
                    check(app.timer.state()==null)
                    app.database.saveDraft(uid,null)
                }
                check(app.database.draft(uid)==null && app.timer.state()==null && app.database.pending(uid).isEmpty())
                check(app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==sessions && file.readBytes().contentEquals(frozen))
                check((app.database.local("language") to app.database.local("theme"))==preferences && app.database.setting(uid,"rest.duration")==restDuration)
            }catch(cleanup:Throwable){if(failure!=null)failure!!.addSuppressed(cleanup) else throw cleanup}
            finally{try{offline(false)}catch(network:Throwable){if(failure!=null)failure!!.addSuppressed(network) else throw network}}
        }
        record("verified","originalSavedSessionAndQueueUnchanged" to JsonPrimitive(true),"restAndPreferencesUnchanged" to JsonPrimitive(true),"networkRestored" to JsonPrimitive(true))
    }
    /** Separate real EN/light diagnostic: after both original delivered alarm
     * gates and the original saved session, before its unchanged web roundtrip.
     * No second account or saved workout, and no change to original alarm timing. */
    @Test fun verifyNormalEnglishCrono() {
        check(installedVersionCode()==5L)
        check(compose.activity.resources.configuration.screenWidthDp>=360 && kotlin.math.abs(compose.density.fontScale-1f)<.001f)
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content
        val originalCapture=f.getValue("capture").jsonPrimitive.content;val routine=f.getValue("routine").jsonPrimitive.content
        val fixtureEmail=f.getValue("email").jsonPrimitive.content
        check(fixtureEmail.startsWith("gym-android-pilot-") && app.auth.account?.uid==uid && app.auth.account?.email==fixtureEmail)
        check(app.repository.routines(uid,false).single().id==routine)
        compose.runOnIdle{check(model().app===app && model().state.account?.uid==uid && model().state.account?.email==fixtureEmail)}
        check(app.database.draft(uid)==null && app.timer.state()==null && app.database.pending(uid).isEmpty())
        val beforeDuration=app.database.setting(uid,"rest.duration")
        val beforeLanguage=app.database.local("language");val beforeTheme=app.database.local("theme")
        check(beforeLanguage=="es" && beforeTheme=="dark" && beforeDuration=="60")
        val expectedFile=File(app.filesDir,"native-live-qa-expected.json")
        val expectedBytes=expectedFile.readBytes()
        val expected=json.parseToJsonElement(expectedFile.readText()).jsonObject.getValue("fieldsHash").jsonPrimitive.content
        val recordedSessions=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        check(recordedSessions[originalCapture]==expected && recordedSessions.size==1)
        val reportFile=File(app.filesDir,"native-live-qa-en-crono.json")
        var report=obj("stage" to str("preflight"),"screenWidthDp" to JsonPrimitive(compose.activity.resources.configuration.screenWidthDp),
            "fontScale" to JsonPrimitive(compose.density.fontScale),"originalSavedSessionVerified" to JsonPrimitive(true))
        fun record(stage:String,vararg values:Pair<String,JsonElement>) {
            report=report.with("stage" to str(stage),*values)
            reportFile.writeText(report.toString())
        }
        fun image(suffix:String)=check(device.takeScreenshot(File(app.filesDir,"native-live-qa-en-crono-$suffix.png")))
        record("preflight")
        val dismiss=SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)
        val dialogMatcher=SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)
        fun contained(b:androidx.compose.ui.geometry.Rect,within:androidx.compose.ui.geometry.Rect)=
            b.width>0 && b.height>0 && b.left>=within.left && b.top>=within.top && b.right<=within.right && b.bottom<=within.bottom
        fun target(node:SemanticsNodeInteraction,viewport:Boolean=true,minSize:Boolean=true):androidx.compose.ui.geometry.Rect {
            if(viewport)node.performScrollTo()
            return activityTouchBounds(node,viewport,minSize)
        }
        fun touch(node:SemanticsNodeInteraction,viewport:Boolean=true,minSize:Boolean=true):androidx.compose.ui.geometry.Rect {
            val b=target(node,viewport,minSize);node.performTouchInput{click(center)};compose.waitForIdle();return b
        }
        fun hideIme(field:SemanticsNodeInteraction?=null) {
            val view=if(field==null)compose.activity.window.decorView else (field.fetchSemanticsNode().root as ViewRootForTest).view
            compose.runOnIdle{view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken,0)}
            compose.waitUntil(5000){compose.runOnUiThread{androidx.core.view.ViewCompat.getRootWindowInsets(view)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==false}}
        }
        fun typed(node:SemanticsNodeInteraction,value:String):androidx.compose.ui.geometry.Rect {
            val b=touch(node);node.assertIsFocused().performTextReplacement(value)
            node.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(value)));hideIme();return b
        }
        fun selectLanguage(title:String) {
            // The open dropdown has its own root, not the Activity list.
            val item=compose.onNodeWithText(title).assertIsDisplayed().assertIsEnabled()
            val view=(item.fetchSemanticsNode().root as ViewRootForTest).view
            val b=item.fetchSemanticsNode().boundsInRoot
            check(contained(b,androidx.compose.ui.geometry.Rect(0f,0f,view.width.toFloat(),view.height.toFloat())))
            item.performTouchInput{click(center)};compose.waitForIdle()
        }
        fun restoreViaUi() {
            touch(compose.onNodeWithText("Settings"),false)
            scrollTo("Dark theme");touch(compose.onNode(isToggleable()).assertIsOff(),minSize=false)
            scrollTo("Language: English");touch(compose.onNodeWithText("Language: English"),minSize=false)
            selectLanguage("Español")
            touch(compose.onNodeWithText("Hoy"),false)
            compose.runOnIdle{check(model().state.language=="es" && model().state.dark)}
        }
        var diagnosticCapture:String?=null
        var failure:Throwable?=null
        try {
            offline(true)
            compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
            compose.waitUntil(5000){compose.onAllNodes(dismiss).fetchSemanticsNodes().isEmpty()}
            touch(compose.onNodeWithText("Ajustes"),false)
            scrollTo("Tema oscuro");touch(compose.onNode(isToggleable()).assertIsOn(),minSize=false)
            scrollTo("Idioma: Español");touch(compose.onNodeWithText("Idioma: Español"),minSize=false)
            selectLanguage("English")
            compose.runOnIdle{check(model().state.language=="en" && !model().state.dark)}
            touch(compose.onNodeWithText("Routines"),false)
            scrollTo("Train");val trainBounds=touch(compose.onNodeWithText("Train"))
            val body=compose.onNode(hasSetTextAction() and hasText("Bodyweight, kg (optional)"))
            compose.waitUntil(5000){compose.onAllNodes(hasSetTextAction() and hasText("Bodyweight, kg (optional)")).fetchSemanticsNodes().isNotEmpty()}
            val newDraft=app.database.draft(uid)!!;val capture=newDraft.getValue("captureId").jsonPrimitive.content
            check(capture!=originalCapture && newDraft["routineId"]==str(routine) && newDraft["userId"]==str(uid) && newDraft["submitted"]?.jsonPrimitive?.booleanOrNull!=true)
            diagnosticCapture=capture
            // Enter a distinct temporary bodyweight through the real field,
            // then set 70 as in the ordinary EN journey.
            typed(body,"71");check(app.database.draft(uid)?.get("bodyweight")==str("71"))
            val bodyBounds=typed(body,"70")
            scrollTo("1. APK strength QA")
            val load=compose.onNode(hasSetTextAction() and hasContentDescription("Exercise 1, Set 1, Load kg"))
            val reps=compose.onNode(hasSetTextAction() and hasContentDescription("Exercise 1, Set 1, Repetitions"))
            // Exercise the new reference with a real confirmed source and
            // a manual edit before the original EN/light field/rest journey.
            val previous=compose.runOnIdle{model().state.previousHistory?.offer(app.database.draft(uid)!!,0)}
            check(previous!=null && previous.source.document.id==originalCapture && previous.source.rows?.firstOrNull()==es.codeoverdose.gym.domain.PreviousSet("12.5","8"))
            val priorDate=java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(java.util.Locale.ENGLISH)
                .withZone(java.time.ZoneId.systemDefault()).format(previous.source.instant)
            val previousTitle="Latest confirmed available: $priorDate"
            val previousHint="Previous: 12.5 kg · 8 reps"
            fun previousText(text:String) {
                val label=compose.onNode(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),useUnmergedTree=true)
                label.performScrollTo().assertIsDisplayed()
                val metrics=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                label.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(metrics)}
                val bounds=label.fetchSemanticsNode().boundsInRoot
                check(contained(bounds,compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot))
                check(metrics.isNotEmpty() && metrics.all{!it.hasVisualOverflow && !it.isLineEllipsized(it.lineCount-1) && it.getLineEnd(it.lineCount-1,visibleEnd=true)==text.length})
            }
            val beforeReference=app.database.draft(uid)!!
            previousText(previousTitle);previousText(previousHint)
            check(app.database.draft(uid)==beforeReference)
            typed(load,"13,25")
            val beforeFill=app.database.draft(uid)!!
            val fill=compose.onNodeWithText("Fill empty fields")
            val fillBounds=touch(fill)
            val expectedFill=es.codeoverdose.gym.domain.Capture.editSet(beforeFill,0,0,"reps","8")
            compose.waitUntil(5000){app.database.draft(uid)==expectedFill && compose.runOnUiThread{model().state.draft==expectedFill}}
            fill.performScrollTo().assertIsNotEnabled()
            load.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("13,25")))
            reps.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("8")))
            check(app.database.pending(uid).isEmpty() && app.timer.state()==null)
            record("previous-filled","previousSourceConfirmed" to JsonPrimitive(true),"previousDateAndHintFit" to JsonPrimitive(true),"noImplicitPreviousFill" to JsonPrimitive(true),
                "singlePreviousFillTap" to JsonPrimitive(true),"manualWeightPreserved" to JsonPrimitive(true),"previousFillOnlyRepetitions" to JsonPrimitive(true),"previousFillTouchBounds" to str(fillBounds.toString()))
            val loadBounds=typed(load,"12,5");val repsBounds=typed(reps,"8")
            fun preservedFields() {
                val saved=app.database.draft(uid)!!;val row=saved.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject
                check(saved["captureId"]==str(capture) && saved["bodyweight"]==str("70") && row["weight"]==str("12,5") && row["reps"]==str("8"))
            }
            preservedFields()
            record("fields-typed-before-visual","typedFieldsVerified" to JsonPrimitive(true),"newUnsavedCapture" to JsonPrimitive(true),
                "touchBoundsPx" to obj("train" to str(trainBounds.toString()),"bodyweight" to str(bodyBounds.toString()),
                    "load" to str(loadBounds.toString()),"repetitions" to str(repsBounds.toString())),"density" to JsonPrimitive(compose.density.density))
            val visualDeadline=SystemClock.elapsedRealtime()+5000L
            val automation=instrumentation.uiAutomation
            val info=requireNotNull(automation.serviceInfo);val originalFlags=info.flags
            val retrieve=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            check((info.capabilities and android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT)!=0)
            data class Windows(val appVisible:Boolean,val imePresent:Boolean,val imeVisible:Boolean,val visibleImeBounds:List<String>)
            fun windows():Windows {
                check((automation.serviceInfo.flags and retrieve)!=0)
                var matchingApp=false;var present=false;var visible=false;val bounds=mutableListOf<String>()
                for(window in automation.windows)try {
                    if(window.type!=android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && window.type!=android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD)continue
                    val root=window.root
                    try {
                        if(window.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION && root!=null && root.packageName?.toString()==app.packageName && root.isVisibleToUser)matchingApp=true
                        if(window.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                            present=true
                            val b=android.graphics.Rect();window.getBoundsInScreen(b)
                            if(!b.isEmpty && android.graphics.Rect.intersects(b,android.graphics.Rect(0,0,device.displayWidth,device.displayHeight)) && root?.isVisibleToUser==true){visible=true;bounds.add(b.toShortString())}
                        }
                    }finally{root?.recycle()}
                }finally{window.recycle()}
                return Windows(matchingApp,present,visible,bounds.sorted())
            }
            fun imeInsetsVisible():Boolean?=compose.runOnUiThread{androidx.core.view.ViewCompat.getRootWindowInsets(compose.activity.window.decorView)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())}
            fun noKeyboard():Boolean {
                val w=windows();return w.appVisible && !w.imePresent && imeInsetsVisible()==false
            }
            fun windowReceipt(w:Windows,insets:Boolean?)=obj("appVisible" to JsonPrimitive(w.appVisible),"imePresent" to JsonPrimitive(w.imePresent),
                "imeVisible" to JsonPrimitive(w.imeVisible),"imeInsetsVisible" to (insets?.let{JsonPrimitive(it)} ?: JsonNull),
                "visibleImeBounds" to JsonArray(w.visibleImeBounds.map{str(it)}))
            var visualFailure:Throwable?=null;var backForIme=false
            var backDownInjected:Boolean?=null;var backUpInjected:Boolean?=null
            var platformFields:Map<String,String> = emptyMap()
            try {
                info.flags=originalFlags or retrieve;automation.serviceInfo=info
                check((automation.serviceInfo.flags and retrieve)!=0)
                // Insets may already say hidden while accessibility still
                // reports the outgoing IME window. Back at that transition is
                // unsafe: it could navigate out of the real workout. Wait for
                // actual window removal, and use one Back only when BOTH
                // actual window visibility and current insets confirm an IME.
                device.waitForIdle(minOf(750L,visualRemaining(visualDeadline)))
                check(sameWorkout(uid,capture))
                val firstWindows=windows();val firstInsets=imeInsetsVisible()
                record("ime-visual-preflight","imeBefore" to windowReceipt(firstWindows,firstInsets))
                var lastWindows=firstWindows;var lastInsets=firstInsets
                var previousVisible:Windows?=null;var stableVisible=false
                try {
                    // Natural wait under the original shared visual deadline.
                    // A late keyboard opening must itself become observably
                    // stable; a disappearing accessibility window alone is
                    // never enough to trigger Back.
                    visualWait(visualDeadline,"actual IME absent or stably visible") {
                        lastWindows=windows();lastInsets=imeInsetsVisible()
                        val same=sameWorkout(uid,capture)
                        val visible=same && lastWindows.appVisible && lastWindows.imeVisible && lastInsets==true
                        stableVisible=visible && previousVisible?.visibleImeBounds==lastWindows.visibleImeBounds
                        previousVisible=lastWindows.takeIf{visible}
                        (same && lastWindows.appVisible && !lastWindows.imePresent && lastInsets==false) || stableVisible
                    }
                    if(stableVisible) {
                        val candidate=lastWindows
                        record("ime-back-candidate","imeCandidate" to windowReceipt(candidate,lastInsets))
                        // Fresh guard immediately before the only optional
                        // real key; if transition progressed, just wait.
                        val before=windows();val beforeInsets=imeInsetsVisible()
                        if(before.appVisible && before.imeVisible && before.visibleImeBounds==candidate.visibleImeBounds && beforeInsets==true && sameWorkout(uid,capture)) {
                            visualRemaining(visualDeadline)
                            // One ordinary BACK key, down/up using supported
                            // synchronous public API (not UiDevice's event ack).
                            val at=SystemClock.uptimeMillis();val code=android.view.KeyEvent.KEYCODE_BACK
                            fun key(action:Int)=android.view.KeyEvent(at,SystemClock.uptimeMillis(),action,code,0,0,
                                android.view.KeyCharacterMap.VIRTUAL_KEYBOARD,0,0,android.view.InputDevice.SOURCE_KEYBOARD)
                            backForIme=true
                            var downFailure:Throwable?=null
                            try{backDownInjected=automation.injectInputEvent(key(android.view.KeyEvent.ACTION_DOWN),true)}
                            catch(e:Throwable){downFailure=e;throw e}
                            finally {
                                // Complete this same key with UP (not a retry),
                                // even if sending DOWN threw or consumed time.
                                try{backUpInjected=automation.injectInputEvent(key(android.view.KeyEvent.ACTION_UP),true)}
                                catch(release:Throwable){if(downFailure!=null)downFailure!!.addSuppressed(release) else throw release}
                            }
                            record("ime-back-sent","imeBeforeBack" to windowReceipt(before,beforeInsets),
                                "backDownInjected" to JsonPrimitive(backDownInjected!!),"backUpInjected" to JsonPrimitive(backUpInjected!!))
                            visualRemaining(visualDeadline)
                            check(backDownInjected==true && backUpInjected==true && sameWorkout(uid,capture))
                        }else record("ime-wait-natural","imeFinalGuard" to windowReceipt(before,beforeInsets))
                    }
                    visualWait(visualDeadline,"actual keyboard window absent"){
                        lastWindows=windows();lastInsets=imeInsetsVisible()
                        lastWindows.appVisible && !lastWindows.imePresent && lastInsets==false && sameWorkout(uid,capture)
                    }
                }catch(e:Throwable){runCatching{record("ime-absence-failed","imeLast" to windowReceipt(lastWindows,lastInsets))};throw e}
                record("ime-absent","imeAfter" to windowReceipt(lastWindows,lastInsets),"backForVisibleIme" to JsonPrimitive(backForIme),
                    "backDownInjected" to (backDownInjected?.let{JsonPrimitive(it)} ?: JsonNull),
                    "backUpInjected" to (backUpInjected?.let{JsonPrimitive(it)} ?: JsonNull))
                load.performScrollTo().assertIsDisplayed();reps.performScrollTo().assertIsDisplayed();load.assertIsDisplayed()
                load.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("12,5")))
                reps.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("8")))
                val expected=mapOf("Workout" to false,"12,5" to true,"8" to true)
                platformFields=stablePlatformText(visualDeadline,uid,capture,expected)
                committedWorkoutFrame(visualDeadline,uid,capture)
                check(noKeyboard() && sameWorkout(uid,capture) && platformTextBounds(expected)==platformFields)
                load.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("12,5")))
                reps.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("8")))
                val viewport=compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
                check(contained(load.fetchSemanticsNode().boundsInRoot,viewport) && contained(reps.fetchSemanticsNode().boundsInRoot,viewport))
                preservedFields();visualRemaining(visualDeadline);image("fields")
            }catch(e:Throwable){
                visualFailure=e
                runCatching { record("ime-visual-failed","imeFailureStage" to report.getValue("stage"),"backForVisibleIme" to JsonPrimitive(backForIme),
                    "backDownInjected" to (backDownInjected?.let{JsonPrimitive(it)} ?: JsonNull),
                    "backUpInjected" to (backUpInjected?.let{JsonPrimitive(it)} ?: JsonNull)) }
                throw e
            }
            finally {
                try{val current=requireNotNull(automation.serviceInfo);current.flags=originalFlags;automation.serviceInfo=current;check(automation.serviceInfo.flags==originalFlags)}
                catch(restore:Throwable){if(visualFailure!=null)visualFailure!!.addSuppressed(restore) else throw restore}
            }
            record("typed", "typedFieldsVerified" to JsonPrimitive(true),"newUnsavedCapture" to JsonPrimitive(true),
                "touchBoundsPx" to obj("train" to str(trainBounds.toString()),"bodyweight" to str(bodyBounds.toString()),
                    "load" to str(loadBounds.toString()),"repetitions" to str(repsBounds.toString())),"density" to JsonPrimitive(compose.density.density),
                "actualFieldsFrameCommitted" to JsonPrimitive(true),"actualImeWindowAbsent" to JsonPrimitive(true),
                "interactiveWindowsFlagsRestored" to JsonPrimitive(true),"backForVisibleIme" to JsonPrimitive(backForIme),
                "backDownInjected" to (backDownInjected?.let{JsonPrimitive(it)} ?: JsonNull),
                "backUpInjected" to (backUpInjected?.let{JsonPrimitive(it)} ?: JsonNull),"actualFieldTextBounds" to JsonObject(platformFields.mapValues{str(it.value)}))
            val rest=compose.onNode(hasText("00:00") and hasClickAction())
            // Opening exactly once, with the real target visible and unoccluded.
            val restBounds=target(rest);rest.performTouchInput{click(center)}
            record("rest-open-tapped","restRowBounds" to str(restBounds.toString()))
            val initial=compose.onNode(dialogMatcher).fetchSemanticsNode()
            val dialogView=(initial.root as ViewRootForTest).view
            val duration=compose.onNode(hasSetTextAction() and hasText("Duration, seconds")).assertIsDisplayed().assertIsEnabled()
            check(duration.fetchSemanticsNode().root==initial.root)
            val durationBounds=duration.fetchSemanticsNode().boundsInRoot
            check(contained(durationBounds,initial.boundsInRoot) && durationBounds.width/compose.density.density>=48f && durationBounds.height/compose.density.density>=48f)
            compose.runOnIdle{check(dialogView.hasWindowFocus())}
            duration.performTouchInput{click(center)};duration.assertIsFocused().performTextReplacement("45")
            duration.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("45")));hideIme(duration)
            val dialog=compose.onNode(dialogMatcher).fetchSemanticsNode()
            val confirm=compose.onNodeWithText("Start rest").assertIsDisplayed().assertIsEnabled()
            val confirmBounds=confirm.fetchSemanticsNode().boundsInRoot
            check(confirm.fetchSemanticsNode().root==dialog.root && dialog.root==initial.root && contained(confirmBounds,dialog.boundsInRoot))
            check(confirmBounds.width/compose.density.density>=48f && confirmBounds.height/compose.density.density>=48f)
            compose.runOnIdle{check(dialogView.hasWindowFocus())}
            image("dialog")
            record("dialog-ready","actualDialogFocused" to JsonPrimitive(true),"durationBounds" to str(durationBounds.toString()),"confirmBounds" to str(confirmBounds.toString()))
            confirm.performTouchInput{click(center)}
            var condition=""
            fun restMatches(running:Boolean,previous:String?=null,closed:Boolean=false):Boolean=compose.runOnUiThread {
                val p=app.timer.state();val v=model().state.rest
                condition="persisted=${p!=null}, owner=${p?.owner==uid}, capture=${p?.capture==capture}, running=${p?.running}, vmMatches=${p!=null && v?.generation==p.generation}, detached=${!dialogView.isAttachedToWindow}"
                p!=null && p.owner==uid && p.capture==capture && p.running==running && p.duration==45L &&
                    v!=null && v.generation==p.generation && v.running==running && v.duration==45L && v.owner==uid && v.capture==capture &&
                    (previous==null || p.generation!=previous) && (!closed || !dialogView.isAttachedToWindow)
            }
            fun awaitRest(running:Boolean,previous:String?=null,closed:Boolean=false) {
                try{compose.waitUntil(5000){restMatches(running,previous,closed)}}catch(e:Throwable){throw AssertionError("EN rest failed: $condition",e)}
            }
            awaitRest(true,closed=true);compose.onNode(dialogMatcher).assertDoesNotExist()
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
            compose.onNodeWithText("Rest in progress").assertIsDisplayed()
            val gauge=compose.onNodeWithContentDescription("Remaining rest").assertIsDisplayed()
            fun fraction()=gauge.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            val running=app.timer.state()!!;val actual=fraction()
            val expectedFraction=es.codeoverdose.gym.ui.cronoRestFraction(app.timer.remaining(running),running.duration)
            check(actual>0f && actual<=1f && kotlin.math.abs(actual-expectedFraction)<=.08f)
            image("running");record("running","rawAndVmTimerVerified" to JsonPrimitive(true),"actualFraction" to JsonPrimitive(actual),"sampledFraction" to JsonPrimitive(expectedFraction))
            val toggle=compose.onNodeWithContentDescription("Pause or resume")
            touch(toggle);awaitRest(false);compose.onNodeWithText("Rest paused").assertIsDisplayed()
            val pausedFraction=fraction();val pausedRemaining=app.timer.remaining(app.timer.state()!!)
            check(kotlin.math.abs(pausedFraction-es.codeoverdose.gym.ui.cronoRestFraction(pausedRemaining,45L))<=.08f)
            SystemClock.sleep(1100);compose.mainClock.advanceTimeBy(1000);compose.waitForIdle()
            check(kotlin.math.abs(pausedFraction-fraction())<=.0001f && app.timer.remaining(app.timer.state()!!)==pausedRemaining)
            image("paused");record("paused","pausedStableRealSecond" to JsonPrimitive(true))
            touch(toggle);awaitRest(true,running.generation);compose.onNodeWithText("Rest in progress").assertIsDisplayed()
            check(!app.timer.state()!!.notified)
            touch(compose.onNodeWithContentDescription("Cancel rest"))
            compose.waitUntil(5000){compose.runOnUiThread{app.timer.state()==null && model().state.rest==null}}
            compose.waitUntil(5000){app.getSystemService(NotificationManager::class.java).activeNotifications.none{it.id==41 || it.id==42}}
            preservedFields();body.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("70")))
            record("cancelled","resumeNewGenerationVerified" to JsonPrimitive(true),"cancelledRawAndVm" to JsonPrimitive(true),"preservedCaptureAndValues" to JsonPrimitive(true))
            scrollTo("Discard current workout");touch(compose.onNodeWithText("Discard current workout"),minSize=false)
            val discard=compose.onNodeWithText("Discard").assertIsDisplayed().assertIsEnabled()
            val discardDialog=compose.onNode(dialogMatcher).fetchSemanticsNode()
            check(discard.fetchSemanticsNode().root==discardDialog.root && contained(discard.fetchSemanticsNode().boundsInRoot,discardDialog.boundsInRoot))
            discard.performTouchInput{click(center)}
            compose.waitUntil(5000){compose.runOnUiThread{app.database.draft(uid)==null && model().state.draft==null && app.timer.state()==null}}
            restoreViaUi()
            record("discarded","realDiscardVerified" to JsonPrimitive(true),"preferencesRestoredByUi" to JsonPrimitive(true))
        }catch(e:Throwable){
            failure=e
            // Never screenshot Settings, auth or account data even when
            // synthetic: only the distinct, owned workout screen is safe.
            runCatching {
                val workout=compose.runOnUiThread{diagnosticCapture!=null && model().editors.screen.value=="session" &&
                    model().state.account?.uid==uid && model().state.draft?.get("captureId")==str(diagnosticCapture!!)}
                if(workout)image("failure")
            }
            runCatching{record("failed","failedAt" to report.getValue("stage"),"failureType" to str(e.javaClass.simpleName))}
            throw e
        }
        finally {
            try {
                check(app.auth.account?.uid==uid && app.auth.account?.email==fixtureEmail)
                val remaining=app.database.draft(uid)
                if(remaining!=null) {
                    // Failure-only cleanup of a distinct local, unsubmitted
                    // synthetic capture. Never touch the original saved record.
                    check(failure!=null && remaining["userId"]==str(uid) && remaining["routineId"]==str(routine) &&
                        remaining["captureId"]!=str(originalCapture) && remaining["submitted"]?.jsonPrimitive?.booleanOrNull!=true &&
                        (diagnosticCapture==null || remaining["captureId"]==str(diagnosticCapture!!)))
                    app.timer.state()?.let{check(it.owner==uid && it.capture==remaining["captureId"]?.jsonPrimitive?.content)}
                    app.timer.cancel(uid);app.database.saveDraft(uid,null)
                }
                if(failure!=null)app.timer.state()?.let { stale ->
                    check(diagnosticCapture!=null && stale.owner==uid && stale.capture==diagnosticCapture)
                    app.timer.cancel(uid)
                }
                check(app.timer.state()==null && app.database.draft(uid)==null)
                if(failure!=null)compose.runOnUiThread{model().language("es");model().dark(true)}
                app.database.setting(uid,"rest.duration",beforeDuration,true)
                check(app.database.setting(uid,"rest.duration")==beforeDuration && app.database.local("language")==beforeLanguage && app.database.local("theme")==beforeTheme)
                check(app.database.pending(uid).isEmpty() && app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==recordedSessions && expectedFile.readBytes().contentEquals(expectedBytes))
            }catch(cleanup:Throwable){if(failure!=null)failure!!.addSuppressed(cleanup) else throw cleanup}
            finally {try{offline(false)}catch(network:Throwable){if(failure!=null)failure!!.addSuppressed(network) else throw network}}
        }
        record("verified","restDurationRestored" to JsonPrimitive(true),"originalSavedSessionAndQueueUnchanged" to JsonPrimitive(true),"networkRestored" to JsonPrimitive(true))
    }
    @Test fun verifyWebEditAndCleanup() {
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content;val capture=f.getValue("capture").jsonPrimitive.content
        check(app.auth.account?.uid==uid)
        waitFor{app.repository.sessions(uid,false).any{it.id==capture && it.fields.string("nombreEntrenamiento")=="Web APK QA"}}
        tap("Historial");compose.onNodeWithText("Web APK QA").performScrollTo().performClick()
        compose.onNodeWithText("Corregir").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Web APK QA")).performTextReplacement("APK final QA")
        tap("Guardar cambios")
        waitFor{app.database.pending(uid).isEmpty() && app.repository.sessions(uid,false).any{it.id==capture&&it.fields.string("nombreEntrenamiento")=="APK final QA"}}
        // Only this newly created account and its recorded fixtures are touched.
        runBlocking {
            app.repository.deleteSession(app.auth.scope(),capture);app.repository.sync(app.auth.scope())
            val routine=app.repository.routines(uid,false).single{it.id==f.getValue("routine").jsonPrimitive.content}
            app.repository.deleteRoutine(app.auth.scope(),routine);app.repository.sync(app.auth.scope())
        }
        check(app.database.pending(uid).isEmpty())
        val result=File(app.filesDir,"native-live-qa-result.json")
        result.writeText(json.parseToJsonElement(result.readText()).jsonObject.with("webEditRoundTrip" to JsonPrimitive(true),"fixtureCleanup" to JsonPrimitive(true)).toString())
        app.auth.logout()
    }
}
