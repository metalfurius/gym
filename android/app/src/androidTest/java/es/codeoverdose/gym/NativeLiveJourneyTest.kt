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
    // Phase-only best-effort diagnostic. Never emit values, messages or IDs.
    // API36 am instrument -w prints REPORT_KEY_STREAMRESULT as a stream.
    private enum class DozeStartStage {
        CONSTRUCTOR_ENTER, COMPOSE_RULE_CREATED, RULE_ENTER, BEFORE_ENTER,
        BEFORE_VENUE_CHECKED, BEFORE_LANGUAGE_DONE, BODY_ENTER, VENUE_CHECKED,
        PID_CHECKED, DISPLAY_CHECKED, DURATION_PERMISSIONS_CHECKED, OWNER_CHECKED,
        BASELINE_CHECKED, PRIVATE_ABSENCE_CHECKED, DEFAULT_SEEDED, DEFAULT_OBSERVED,
        OFFLINE_OBSERVED, OVERLAY_CLEAR, ROUTINES_OPEN, WORKOUT_STARTED,
        DRAFT_BOUND, WORKOUT_READY, NOTIFICATION_ABSENCE, START_TOUCHED,
        TIMER_PERSISTENCE, COUNTER_VISIBLE, PENDING_INTENT_FOUND, ALARM_CLOCK_BOUND,
        OFFLINE_PERSISTENCE_CHECKED, PRIVATE_FIXTURE_WRITTEN, REGISTRATION_DUMP_WRITTEN, HOME_PRESSED,
        BODY_COMPLETE,
        CLEANUP_ENTER, CLEANUP_COMPLETE, RULE_EXIT,
    }
    private fun dozeStartStage(stage:DozeStartStage) {
        if(!BuildConfig.LOCAL_TIMER_QA)return
        try {
            if(InstrumentationRegistry.getArguments().getString("gymLocalDozeScenario")!="long-alarm")return
            val result=android.os.Bundle()
            result.putString(android.app.Instrumentation.REPORT_KEY_STREAMRESULT,"\nGYM_LONG_DOZE_STAGE=${stage.name}\n")
            InstrumentationRegistry.getInstrumentation().sendStatus(7781,result)
        }catch(_:RuntimeException) {
            // Missing/partial telemetry is unknown, never a new assertion.
        }
    }
    init { dozeStartStage(DozeStartStage.CONSTRUCTOR_ENTER) }
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    init { dozeStartStage(DozeStartStage.COMPOSE_RULE_CREATED) }
    @get:Rule val currentCase=org.junit.rules.TestName()
    @get:Rule(order=Int.MIN_VALUE) val dozeOuterTrace=org.junit.rules.TestRule { base, description ->
        if(!BuildConfig.LOCAL_TIMER_QA || description.methodName!="startLocalDozeAlarm")base
        else object:org.junit.runners.model.Statement() {
            override fun evaluate() {
                dozeStartStage(DozeStartStage.RULE_ENTER)
                try{base.evaluate()}finally{dozeStartStage(DozeStartStage.RULE_EXIT)}
            }
        }
    }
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
    private fun actualTouch(node:SemanticsNodeInteraction,viewport:Boolean=true,minSize:Boolean=true):androidx.compose.ui.geometry.Rect {
        // A dialog or menu that has just closed gives the focus back to this
        // window a moment later. The exact check before the touch is unchanged.
        val closed=SystemClock.elapsedRealtime();var late=false
        compose.waitUntil(5000){compose.runOnUiThread{compose.activity.hasWindowFocus()}.also{if(!it)late=true}}
        if(late)println("Window focus returned after ms=${SystemClock.elapsedRealtime()-closed}")
        if(viewport)node.performScrollTo()
        val b=activityTouchBounds(node,viewport,minSize)
        node.performTouchInput{click(center)};compose.waitForIdle()
        return b
    }
    private fun chooseRestMenu(text:String){
        actualTouch(compose.onNodeWithContentDescription(if(model().state.language=="es")"Opciones de descanso" else "Rest options"),viewport=false)
        val item=compose.onNodeWithText(text).assertIsDisplayed().assertIsEnabled()
        val node=item.fetchSemanticsNode();val bounds=node.boundsInRoot
        val root=compose.onAllNodes(isRoot()).fetchSemanticsNodes().single{it.root===node.root}
        val popup=(node.root as ViewRootForTest).view
        check(popup.isAttachedToWindow && popup.isShown && popup.rootView!==compose.activity.window.decorView.rootView)
        check(bounds.width/compose.density.density>=48f && bounds.height/compose.density.density>=48f &&
            bounds.left>=root.boundsInRoot.left && bounds.top>=root.boundsInRoot.top && bounds.right<=root.boundsInRoot.right && bounds.bottom<=root.boundsInRoot.bottom)
        compose.runOnIdle{check(popup.hasWindowFocus()){"Rest options popup is not focused"}}
        item.performTouchInput{click(center)};compose.waitForIdle()
    }
    private data class DurationReceipt(val field:androidx.compose.ui.geometry.Rect,val confirm:androidx.compose.ui.geometry.Rect)
    private fun setRestDialog(seconds:Long,confirmText:String,english:Boolean=false,beforeConfirm:()->Unit={}):DurationReceipt {
        val matcher=SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)
        val dialog=compose.onNode(matcher).fetchSemanticsNode();val view=(dialog.root as ViewRootForTest).view
        val field=compose.onNode(hasSetTextAction() and hasText(if(english)"Duration, seconds" else "Duración, segundos")).assertIsDisplayed().assertIsEnabled()
        fun contained(b:androidx.compose.ui.geometry.Rect,root:androidx.compose.ui.geometry.Rect)=b.width>0 && b.height>0 &&
            b.left>=root.left && b.top>=root.top && b.right<=root.right && b.bottom<=root.bottom
        val fb=field.fetchSemanticsNode().boundsInRoot
        check(field.fetchSemanticsNode().root===dialog.root && contained(fb,dialog.boundsInRoot) && fb.width/compose.density.density>=48f && fb.height/compose.density.density>=48f)
        compose.runOnIdle{check(view.hasWindowFocus())}
        field.performTouchInput{click(center)};field.assertIsFocused().performTextReplacement(seconds.toString())
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(seconds.toString())))
        compose.runOnIdle{view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken,0)}
        compose.waitUntil(5000){compose.runOnUiThread{androidx.core.view.ViewCompat.getRootWindowInsets(view)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==false}}
        val latest=compose.onNode(matcher).fetchSemanticsNode()
        val confirm=compose.onNodeWithText(confirmText).assertIsDisplayed().assertIsEnabled()
        val cb=confirm.fetchSemanticsNode().boundsInRoot
        check(latest.root===dialog.root && confirm.fetchSemanticsNode().root===dialog.root && contained(cb,latest.boundsInRoot) &&
            cb.width/compose.density.density>=48f && cb.height/compose.density.density>=48f)
        compose.runOnIdle{check(view.hasWindowFocus())}
        beforeConfirm()
        confirm.performTouchInput{click(center)}
        compose.waitUntil(5000){compose.runOnUiThread{!view.isAttachedToWindow} && compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()}
        return DurationReceipt(fb,cb)
    }
    private fun editDefaultOnSettings(uid:String,seconds:Long,english:Boolean=false){
        check(compose.runOnUiThread{model().editors.screen.value=="settings" && model().state.account?.uid==uid})
        scrollTo(if(english)"Default rest" else "Descanso predeterminado")
        actualTouch(compose.onNodeWithText(if(english)"Edit default" else "Editar predeterminado"))
        setRestDialog(seconds,if(english)"Save default" else "Guardar predeterminado",english)
        compose.waitUntil(5000){app.database.setting(uid,"rest.default.duration")==seconds.toString() &&
            compose.runOnUiThread{model().state.restDefaultDuration==seconds}}
    }
    private fun offline(value:Boolean){
        // Opening the app starts one synchronisation. Cut in the middle, its
        // request waits for an answer that cannot arrive and its notice then
        // covers a later control. Let it finish, as any wait for the cloud.
        if(value)waitFor(45000){compose.runOnUiThread{!model().state.busy && !model().state.syncing}}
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
        dozeStartStage(DozeStartStage.BEFORE_ENTER)
        val local=checkNativeTimerQaVenue(app)
        if(local)check(currentCase.methodName in setOf("verifyTimerMultiSet","verifyTimerSessionCleanup","startLocalDozeAlarm"))
        dozeStartStage(DozeStartStage.BEFORE_VENUE_CHECKED)
        compose.runOnIdle{model().language("es")}
        dozeStartStage(DozeStartStage.BEFORE_LANGUAGE_DONE)
    }

    /** Seed only synthetic default via the isolated fixture, then use the
     * actual rendered normal-device routine and rest controls. The Compose
     * rule is used for reliable physical touch/geometry only: no elapsed
     * countdown / idle / notification acceptance until the host cold phase. */
    @Test fun startLocalDozeAlarm() {
        dozeStartStage(DozeStartStage.BODY_ENTER)
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA &&
            InstrumentationRegistry.getArguments().getString("gymLocalDozeScenario")=="long-alarm")
        dozeStartStage(DozeStartStage.VENUE_CHECKED)
        check(InstrumentationRegistry.getArguments().getString("gymLocalDozeExpectedPid")?.toIntOrNull()==android.os.Process.myPid())
        dozeStartStage(DozeStartStage.PID_CHECKED)
        check(installedVersionCode()==5L && compose.activity.resources.configuration.screenWidthDp>=360 &&
            kotlin.math.abs(compose.density.fontScale-1f)<.001f)
        dozeStartStage(DozeStartStage.DISPLAY_CHECKED)
        val duration=checkNotNull(InstrumentationRegistry.getArguments().getString("gymLocalDozeDuration")?.toLongOrNull())
        check(duration in 180L..86400L && app.timer.exactAllowed() && app.timer.notificationsAllowed())
        dozeStartStage(DozeStartStage.DURATION_PERMISSIONS_CHECKED)
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content
        val original=f.getValue("capture").jsonPrimitive.content;val routine=f.getValue("routine").jsonPrimitive.content
        val scope=app.auth.scope()
        check(scope.uid==uid && app.auth.account?.email==f["email"].contentOrNull() &&
            f["email"].contentOrNull()?.matches(Regex("gym-android-pilot-[a-f0-9]{32}@example\\.invalid"))==true)
        dozeStartStage(DozeStartStage.OWNER_CHECKED)
        val originalFile=File(app.filesDir,"native-live-qa-expected.json")
        val originalHash=json.parseToJsonElement(originalFile.readText()).jsonObject["fieldsHash"].contentOrNull()!!
        fun confirmed()=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        val priorDefault=app.database.setting(uid,"rest.default.duration")
        val priorLast=app.database.setting(uid,"rest.duration")
        check(priorDefault=="60" && priorLast=="60" && confirmed()==mapOf(original to originalHash) &&
            app.repository.routines(uid,false).single().id==routine && app.database.pending(uid).isEmpty() &&
            app.database.draft(uid)==null && app.timer.state()==null)
        dozeStartStage(DozeStartStage.BASELINE_CHECKED)
        val privateFile=File(app.filesDir,"native-local-doze-private.json")
        check(!privateFile.exists())
        dozeStartStage(DozeStartStage.PRIVATE_ABSENCE_CHECKED)
        var capture:String?=null
        var succeeded=false
        try {
            // Synthetic setup only; the user-facing actual rest click below
            // issues the real fenced START and registers the production alarm.
            app.database.setting(uid,"rest.default.duration",duration.toString(),true)
            dozeStartStage(DozeStartStage.DEFAULT_SEEDED)
            compose.waitUntil(5000){compose.runOnUiThread{model().state.restDefaultDuration==duration}}
            dozeStartStage(DozeStartStage.DEFAULT_OBSERVED)
            offline(true)
            dozeStartStage(DozeStartStage.OFFLINE_OBSERVED)
            compose.waitUntil(5000){compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes().isEmpty()}
            dozeStartStage(DozeStartStage.OVERLAY_CLEAR)
            actualTouch(compose.onNodeWithText("Rutinas"),viewport=false)
            dozeStartStage(DozeStartStage.ROUTINES_OPEN)
            scrollTo("Entrenar");actualTouch(compose.onNodeWithText("Entrenar"))
            dozeStartStage(DozeStartStage.WORKOUT_STARTED)
            val draft=checkNotNull(app.database.draft(uid));val newCapture=draft.getValue("captureId").jsonPrimitive.content
            capture=newCapture
            check(newCapture!=original && draft["userId"]==str(uid) && draft["routineId"]==str(routine) &&
                draft["submitted"]==JsonPrimitive(false) && app.database.pending(uid).isEmpty())
            dozeStartStage(DozeStartStage.DRAFT_BOUND)
            compose.waitUntil(5000){sameWorkout(uid,newCapture)}
            dozeStartStage(DozeStartStage.WORKOUT_READY)
            val manager=app.getSystemService(NotificationManager::class.java)
            check(manager.activeNotifications.none{it.id==41 || it.id==42})
            dozeStartStage(DozeStartStage.NOTIFICATION_ABSENCE)
            val before=SystemClock.elapsedRealtime()
            actualTouch(compose.onNode(hasClickAction() and hasContentDescription("Ejercicio 1, Serie 1, Control descanso")))
            dozeStartStage(DozeStartStage.START_TOUCHED)
            compose.waitUntil(5000){
                val r=app.timer.state()
                r!=null && r.owner==uid && r.capture==newCapture && r.exercise==0 && r.set==0 &&
                    r.duration==duration && r.running && r.scheduled && !r.notified && r.accumulated==0L &&
                    compose.runOnUiThread{model().state.rest==r && model().state.ownerGeneration==scope.generation}
            }
            val r=checkNotNull(app.timer.state()); val after=SystemClock.elapsedRealtime()
            check(r.startElapsed in before..after && r.boot==app.timer.boot() && app.auth.isCurrent(uid,scope.generation))
            dozeStartStage(DozeStartStage.TIMER_PERSISTENCE)
            compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed()
            dozeStartStage(DozeStartStage.COUNTER_VISIBLE)
            // Verify an EXISTING exact immutable broadcast PendingIntent only;
            // FLAG_NO_CREATE forbids inventing an absent registration.
            val alarm=app.getSystemService(android.app.AlarmManager::class.java)
            val operation=checkNotNull(android.app.PendingIntent.getBroadcast(app,41,
                android.content.Intent(app,es.codeoverdose.gym.timer.RestAlarmReceiver::class.java)
                    .setAction("es.codeoverdose.gym.REST."+r.generation).putExtra("generation",r.generation),
                android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE))
            dozeStartStage(DozeStartStage.PENDING_INTENT_FOUND)
            val clock=checkNotNull(alarm.nextAlarmClock)
            val due=r.startEpoch+duration*1000
            check(operation.creatorPackage==app.packageName && operation.creatorUid==app.applicationInfo.uid &&
                clock.showIntent.creatorPackage==app.packageName && clock.showIntent.creatorUid==app.applicationInfo.uid &&
                kotlin.math.abs(clock.triggerTime-due)<=100L && app.timer.exactAllowed() && app.timer.notificationsAllowed())
            dozeStartStage(DozeStartStage.ALARM_CLOCK_BOUND)
            check(manager.activeNotifications.count{it.id==41}==1 && manager.activeNotifications.none{it.id==42} &&
                app.getSystemService(ConnectivityManager::class.java).activeNetwork==null &&
                Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==1 &&
                app.database.pending(uid).isEmpty() && confirmed()==mapOf(original to originalHash))
            dozeStartStage(DozeStartStage.OFFLINE_PERSISTENCE_CHECKED)
            // Private only; never upload state/uid/generation or fixture data.
            privateFile.writeText(obj("rest" to r.raw(),"dueEpoch" to JsonPrimitive(clock.triggerTime),
                "appUid" to JsonPrimitive(app.applicationInfo.uid),"originalCapture" to str(original),
                "originalHash" to str(originalHash),"routine" to str(routine),
                "restoreDefault" to str(priorDefault),"restoreLast" to str(priorLast),
                "startProcess" to JsonPrimitive(android.os.Process.myPid())).toString())
            dozeStartStage(DozeStartStage.PRIVATE_FIXTURE_WRITTEN)
            val registration=File(app.filesDir,"native-local-doze-registration.txt")
            check(!registration.exists())
            val dump=shell("dumpsys alarm")
            check(dump.startsWith("Current Alarm Manager state:") && dump.length in 1..4*1024*1024)
            registration.writeText(dump) // private only; never publish raw system dump
            dozeStartStage(DozeStartStage.REGISTRATION_DUMP_WRITTEN)
            // Stay offline. Host independently proves normal background kill,
            // actual deep idle and natural prewake on the same pending alarm.
            check(device.pressHome())
            dozeStartStage(DozeStartStage.HOME_PRESSED)
            succeeded=true
            dozeStartStage(DozeStartStage.BODY_COMPLETE)
        } finally {
            if(!succeeded){
                dozeStartStage(DozeStartStage.CLEANUP_ENTER)
                try {
                    check(app.auth.account?.uid==uid)
                    capture?.let{own->
                        check(own!=original)
                        val d=app.database.draft(uid)
                        check(d==null || d["captureId"]==str(own) && d["submitted"]==JsonPrimitive(false))
                        app.timer.state()?.let{check(it.owner==uid && it.capture==own)}
                        if(d!=null)check(app.timer.discard(scope,own))
                    }
                    app.database.setting(uid,"rest.default.duration",priorDefault,true)
                    app.database.setting(uid,"rest.duration",priorLast,true)
                } finally {offline(false)}
                dozeStartStage(DozeStartStage.CLEANUP_COMPLETE)
            }
        }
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
        val backBounds=activityTouchBounds(compose.onNode(hasClickAction() and hasContentDescription("Volver")),viewport=false)
        compact=compact.with("stage" to str("compact-touch-verified"),"singlePhysicalResumeTap" to JsonPrimitive(true),
            "preservedCaptureAndBodyweightVerified" to JsonPrimitive(true),"textFits" to JsonPrimitive(true),
            "workoutFrameCommitted" to JsonPrimitive(true),"actualWorkoutTextBounds" to JsonObject(platformBounds.mapValues{str(it.value)}),
            "backTargetGeometryVerified" to JsonPrimitive(true),"backTargetBounds" to str(backBounds.toString()),
            "backTargetWidthDp" to JsonPrimitive(backBounds.width/compose.density.density),"backTargetHeightDp" to JsonPrimitive(backBounds.height/compose.density.density))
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
        // The historical alarm has already completed. Finish that exact
        // generation normally, choose the account-local default in Settings
        // once, then the next row starts it in one real tap.
        val previousGeneration=app.timer.state()!!.generation
        actualTouch(compose.onNodeWithContentDescription("Finalizar descanso"),viewport=false)
        compose.waitUntil(5000){app.timer.state()==null && compose.runOnUiThread{model().state.rest==null}}
        val backBounds=actualTouch(compose.onNode(hasClickAction() and hasContentDescription("Volver")),viewport=false)
        compose.waitUntil(5000){compose.runOnUiThread{
            model().editors.screen.value=="home" && model().state.account?.uid==uid &&
                model().state.draft?.get("captureId")==str(capture) && app.database.draft(uid)?.get("captureId")==str(capture)
        }}
        phaseProgress=phaseProgress.with("stage" to str("back-verified"),"backSingleTapVerified" to JsonPrimitive(true),
            "backTargetBounds" to str(backBounds.toString()),"backTargetWidthDp" to JsonPrimitive(backBounds.width/compose.density.density),
            "backTargetHeightDp" to JsonPrimitive(backBounds.height/compose.density.density))
        progressFile.writeText(phaseProgress.toString())
        actualTouch(compose.onNodeWithText("Ajustes"),viewport=false)
        editDefaultOnSettings(uid,60)
        actualTouch(compose.onNodeWithText("Hoy"),viewport=false)
        actualTouch(compose.onNodeWithText("Continuar entrenamiento"),viewport=false)
        compose.waitUntil(5000){sameWorkout(uid,capture)}
        scrollTo("1. APK strength QA")
        val restButton=compose.onNode(hasClickAction() and hasContentDescription("Ejercicio 1, Serie 1, Control descanso"))
        actualTouch(restButton)
        val dialogMatcher=SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)
        compose.waitUntil(5000){
            val persisted=app.timer.state();persisted!=null && persisted.duration==60L && persisted.generation!=previousGeneration &&
                persisted.running && persisted.owner==uid && persisted.capture==capture &&
                compose.runOnUiThread{model().state.rest?.generation==persisted.generation} &&
                compose.onAllNodes(dialogMatcher).fetchSemanticsNodes().isEmpty()
        }
        val next=app.timer.state()!!;val due=next.startEpoch+60000
        // Capture the new actual running gauge in the existing second rest.
        // Do not start a third alarm, reset its clock or change the deadline.
        // No forced scroll: the real counter belongs to the reserved screen slot.
        compose.onNodeWithText("Descanso en curso").assertIsDisplayed()
        compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed()
        val gauge=compose.onNodeWithContentDescription("Descanso restante").assertIsDisplayed()
        val fraction=gauge.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        check(fraction>0f && fraction<=1f && app.timer.state()?.generation==next.generation)
        check(device.takeScreenshot(File(app.filesDir,"native-live-qa-default-rest-active.png")))
        File(app.filesDir,"native-live-qa-default-rest-active.json").writeText(obj("remainingFraction" to JsonPrimitive(fraction),
            "durationSeconds" to JsonPrimitive(next.duration),"running" to JsonPrimitive(next.running),"existingAlarm" to JsonPrimitive(true)).toString())
        check(app.timer.remaining(next)>=45000L){"Running-rest visual check consumed too much of the existing alarm window"}
        offline(true)
        // The cut may have waited for a synchronisation: still well before it.
        check(app.timer.remaining(next)>=15000L){"Cutting the network consumed the existing alarm window"}
        device.pressHome();device.sleep()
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
        val launcherResult=shell("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${app.packageName}/es.codeoverdose.gym.MainActivity")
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
            "singlePhysicalResumeTap" to JsonPrimitive(true),"resumeDestinationAndPreservedBodyweightVerified" to JsonPrimitive(true),
            "backSingleTapVerified" to JsonPrimitive(true),"backTargetBounds" to str(backBounds.toString()),
            "backTargetWidthDp" to JsonPrimitive(backBounds.width/compose.density.density),"backTargetHeightDp" to JsonPrimitive(backBounds.height/compose.density.density))
        File(app.filesDir,"native-live-qa-result.json").writeText(report.toString())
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
        val beforeDefault=app.database.setting(uid,"rest.default.duration")
        val beforeLanguage=app.database.local("language");val beforeTheme=app.database.local("theme")
        check(beforeLanguage=="es" && beforeTheme=="dark" && beforeDuration=="60" && beforeDefault=="60")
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
            editDefaultOnSettings(uid,45,english=true)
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
            val rest=compose.onNode(hasContentDescription("Exercise 1, Set 1, Rest control") and hasClickAction())
            val restBounds=touch(rest)
            compose.waitUntil(5000){app.timer.state()?.let{it.duration==45L && it.running && it.capture==capture && it.owner==uid}==true &&
                compose.runOnUiThread{model().state.rest?.generation==app.timer.state()?.generation}}
            compose.onNode(dialogMatcher).assertDoesNotExist()
            compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed()
            val directGeneration=app.timer.state()!!.generation
            record("direct-rest-tapped","restRowBounds" to str(restBounds.toString()),"directDefaultStart" to JsonPrimitive(true))
            // Retain actual focused/typed/confirmed modal coverage through the
            // real explicit override, not a modal shown for every new rest.
            chooseRestMenu("Change this rest duration")
            val receipt=setRestDialog(45,"Restart",english=true){image("dialog")}
            record("dialog-ready","actualDialogFocused" to JsonPrimitive(true),"durationBounds" to str(receipt.field.toString()),"confirmBounds" to str(receipt.confirm.toString()))
            var condition=""
            fun restMatches(running:Boolean,previous:String?=null):Boolean=compose.runOnUiThread {
                val p=app.timer.state();val v=model().state.rest
                condition="persisted=${p!=null}, owner=${p?.owner==uid}, capture=${p?.capture==capture}, running=${p?.running}, vmMatches=${p!=null && v?.generation==p.generation}"
                p!=null && p.owner==uid && p.capture==capture && p.running==running && p.duration==45L &&
                    v!=null && v.generation==p.generation && v.running==running && v.duration==45L && v.owner==uid && v.capture==capture &&
                    (previous==null || p.generation!=previous)
            }
            fun awaitRest(running:Boolean,previous:String?=null) {
                try{compose.waitUntil(5000){restMatches(running,previous)}}catch(e:Throwable){throw AssertionError("EN rest failed: $condition",e)}
            }
            awaitRest(true,directGeneration);compose.onNode(dialogMatcher).assertDoesNotExist()
            compose.onNodeWithText("Rest in progress").assertIsDisplayed()
            val gauge=compose.onNodeWithContentDescription("Remaining rest").assertIsDisplayed()
            fun fraction()=gauge.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
            val running=app.timer.state()!!;val actual=fraction()
            val expectedFraction=es.codeoverdose.gym.ui.cronoRestFraction(app.timer.remaining(running),running.duration)
            check(actual>0f && actual<=1f && kotlin.math.abs(actual-expectedFraction)<=.08f)
            // Real EN/light/default-size layout of the current row, not just
            // its sticky gauge. Reveal the row as a user would; the pinned
            // counter must remain visible and generation unchanged.
            rest.performScrollTo().assertIsDisplayed();activityTouchBounds(rest)
            val activeCounter=compose.onNodeWithTag("rest-row-counter-0-0",useUnmergedTree=true).assertIsDisplayed()
            val counterNode=activeCounter.fetchSemanticsNode()
            val counterValue=counterNode.config[SemanticsProperties.Text].single().text
            check(Regex("[0-9]{2,}:[0-9]{2}").matches(counterValue))
            val counterLayouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            activeCounter.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(counterLayouts)}
            val counterBounds=counterNode.boundsInRoot
            val counterList=compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().single{it.root===counterNode.root}
            check(contained(counterBounds,counterList.boundsInRoot) && counterLayouts.isNotEmpty() &&
                counterLayouts.all{it.lineCount==1 && !it.hasVisualOverflow && !it.isLineEllipsized(0) &&
                    it.getLineEnd(0,true)==counterValue.length && counterBounds.width>=it.size.width-.5f && counterBounds.height>=it.size.height-.5f})
            compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed()
            check(app.timer.state()?.generation==running.generation && sameWorkout(uid,capture))
            image("running");record("running","rawAndVmTimerVerified" to JsonPrimitive(true),"actualFraction" to JsonPrimitive(actual),"sampledFraction" to JsonPrimitive(expectedFraction),
                "activeRowCounterFullLayout" to JsonPrimitive(true))
            touch(compose.onNodeWithContentDescription("Pause rest"),viewport=false);awaitRest(false);compose.onNodeWithText("Rest paused").assertIsDisplayed()
            val pausedFraction=fraction();val pausedRemaining=app.timer.remaining(app.timer.state()!!)
            check(kotlin.math.abs(pausedFraction-es.codeoverdose.gym.ui.cronoRestFraction(pausedRemaining,45L))<=.08f)
            SystemClock.sleep(1100);compose.mainClock.advanceTimeBy(1000);compose.waitForIdle()
            check(kotlin.math.abs(pausedFraction-fraction())<=.0001f && app.timer.remaining(app.timer.state()!!)==pausedRemaining)
            image("paused");record("paused","pausedStableRealSecond" to JsonPrimitive(true))
            touch(compose.onNodeWithContentDescription("Resume rest"),viewport=false);awaitRest(true,running.generation);compose.onNodeWithText("Rest in progress").assertIsDisplayed()
            check(!app.timer.state()!!.notified)
            chooseRestMenu("Cancel rest")
            compose.waitUntil(5000){compose.runOnUiThread{app.timer.state()==null && model().state.rest==null}}
            compose.waitUntil(5000){app.getSystemService(NotificationManager::class.java).activeNotifications.none{it.id==41 || it.id==42}}
            // The taller workout list may have disposed this first field.
            preservedFields();scrollTo("Bodyweight, kg (optional)");body.performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString("70")))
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
                app.database.setting(uid,"rest.default.duration",beforeDefault,true)
                check(app.database.setting(uid,"rest.default.duration")==beforeDefault && app.database.setting(uid,"rest.duration")==beforeDuration && app.database.local("language")==beforeLanguage && app.database.local("theme")==beforeTheme)
                check(app.database.pending(uid).isEmpty() && app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==recordedSessions && expectedFile.readBytes().contentEquals(expectedBytes))
            }catch(cleanup:Throwable){if(failure!=null)failure!!.addSuppressed(cleanup) else throw cleanup}
            finally {try{offline(false)}catch(network:Throwable){if(failure!=null)failure!!.addSuppressed(network) else throw network}}
        }
        record("verified","restDurationRestored" to JsonPrimitive(true),"originalSavedSessionAndQueueUnchanged" to JsonPrimitive(true),"networkRestored" to JsonPrimitive(true))
    }
    /** Installed native layout preparation at 320dp/150%. Compose test
     * synchronization uses a virtual recomposer, so this invocation does not
     * claim real elapsed-second cadence. The separate ordinary Activity
     * instrumentation continues the same exact unsent synthetic capture. */
    @Test fun verifyTimerMultiSet() {
        check(installedVersionCode()==5L && compose.activity.resources.configuration.screenWidthDp==320)
        check(kotlin.math.abs(compose.density.fontScale-1.5f)<.001f)
        val f=fixture();val uid=f.getValue("uid").jsonPrimitive.content
        val original=f.getValue("capture").jsonPrimitive.content;val routine=f.getValue("routine").jsonPrimitive.content
        check(app.auth.account?.uid==uid && app.auth.account?.email==f["email"].contentOrNull() && f["email"].contentOrNull()!!.startsWith("gym-android-pilot-"))
        val originalFile=File(app.filesDir,"native-live-qa-expected.json");val frozenOriginal=originalFile.readBytes()
        val originalHash=json.parseToJsonElement(originalFile.readText()).jsonObject["fieldsHash"].contentOrNull()!!
        fun confirmed()=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        check(confirmed()==mapOf(original to originalHash) && app.repository.routines(uid,false).single().id==routine)
        check(app.database.draft(uid)==null && app.timer.state()==null && app.database.pending(uid).isEmpty())
        val priorDefault=app.database.setting(uid,"rest.default.duration");val priorLast=app.database.setting(uid,"rest.duration")
        check(priorDefault=="60" && priorLast=="60" && app.database.local("language")=="es" && app.database.local("theme")=="dark")
        val reportFile=File(app.filesDir,"native-live-qa-timer-multi.json")
        var report=obj("stage" to str("preflight"),"screenWidthDp" to JsonPrimitive(320),"fontScale" to JsonPrimitive(compose.density.fontScale),
            "originalSessionVerified" to JsonPrimitive(true),"testProcess" to JsonPrimitive(android.os.Process.myPid()))
        fun record(stage:String,vararg entries:Pair<String,JsonElement>){report=report.with("stage" to str(stage),*entries);reportFile.writeText(report.toString())}
        record("preflight")
        var newCapture:String?=null
        var failure:Throwable?=null
        val samples=mutableListOf<JsonElement>()
        fun nodeFor(set:Int)=compose.onNode(hasClickAction() and hasContentDescription("Ejercicio 1, Serie ${set+1}, Control descanso"))
        fun draft()=checkNotNull(app.database.draft(uid))
        fun row(set:Int)=draft().getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[set].jsonObject
        fun waitCurrent(set:Int,duration:Long,previous:String?=null):es.codeoverdose.gym.timer.RestState {
            compose.waitUntil(5000){
                val r=app.timer.state()
                r!=null && r.owner==uid && r.capture==newCapture && r.exercise==0 && r.set==set && r.duration==duration &&
                    r.running && (previous==null || r.generation!=previous) &&
                    compose.runOnUiThread{model().state.rest?.generation==r.generation && model().state.rest?.running==true}
            }
            return checkNotNull(app.timer.state())
        }
        fun readText(tag:String,expected:es.codeoverdose.gym.timer.RestState?=null):String {
            val begin=SystemClock.elapsedRealtime()
            var stage="visibility"
            var node:androidx.compose.ui.semantics.SemanticsNode?=null
            var value:String?=null
            var actionResult:Boolean?=null
            val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            try {
                val text=compose.onNodeWithTag(tag,useUnmergedTree=true).assertIsDisplayed()
                stage="semantics"
                val n=text.fetchSemanticsNode();node=n
                val actual=n.config[SemanticsProperties.Text].single().text;value=actual
                stage="layout-action"
                text.performSemanticsAction(SemanticsActions.GetTextLayoutResult){actionResult=it(layouts)}
                stage="layout-predicate"
                check(layouts.isNotEmpty() && layouts.all{!it.hasVisualOverflow && !it.isLineEllipsized(it.lineCount-1) && it.getLineEnd(it.lineCount-1,true)==actual.length}){"Counter text did not fit its actual layout"}
                if(tag=="rest-row-counter-0-0")check(layouts.all{it.lineCount==1}){"Active row counter must fit a complete line"}
                stage="root-containment"
                val root=compose.onAllNodes(isRoot()).fetchSemanticsNodes().single{it.root===n.root}
                val b=n.boundsInRoot;val viewport=root.boundsInRoot
                check(b.width>0 && b.height>0 && b.left>=viewport.left && b.top>=viewport.top && b.right<=viewport.right && b.bottom<=viewport.bottom)
                if(tag=="rest-row-counter-0-0") {
                    stage="list-containment"
                    val list=compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().single{it.root===n.root}.boundsInRoot
                    check(b.left>=list.left && b.top>=list.top && b.right<=list.right && b.bottom<=list.bottom){"Active row counter outside actual list"}
                }
                stage="layout-containment"
                check(layouts.all{b.width>=it.size.width-.5f && b.height>=it.size.height-.5f}){"Actual counter layout is clipped"}
                return actual
            } catch(failure:Throwable) {
                // Keep the exact failed assertion and real cadence unchanged.
                // Only on failure, save allowlisted timer text and real numeric
                // layout data from the attempted read; no arbitrary node text,
                // owner/capture identifiers, stack/messages, or fixture data.
                val end=SystemClock.elapsedRealtime()
                val safeTag=when(tag) {
                    "rest-pinned-counter"->"pinned-counter"
                    "rest-pinned-measured"->"pinned-measured"
                    "rest-row-counter-0-0"->"active-row-1"
                    else->"other-timer-tag"
                }
                fun safeTime(text:String?):JsonElement=if(text!=null && text.length<=48 &&
                    (Regex("[0-9]{2,8}:[0-9]{2}").matches(text) ||
                    Regex("Medido: [0-9]{2,8}:[0-9]{2} · Ej\\. [0-9]{1,3}, serie [0-9]{1,3}").matches(text)))str(text) else JsonNull
                fun number(v:Float):JsonElement=if(v.isFinite())JsonPrimitive(v) else JsonNull
                fun bounds(r:androidx.compose.ui.geometry.Rect?):JsonElement=if(r==null)JsonNull else
                    JsonArray(listOf(r.left,r.top,r.right,r.bottom).map(::number))
                runCatching {
                    val layoutReceipts=layouts.map { layout ->
                        runCatching {
                        val input=layout.layoutInput;val inputText=input.text.text
                        obj("text" to safeTime(inputText),"textLength" to JsonPrimitive(inputText.length),
                            "matchesSemantics" to JsonPrimitive(inputText==value),
                            "visualOverflow" to JsonPrimitive(layout.hasVisualOverflow),"widthOverflow" to JsonPrimitive(layout.didOverflowWidth),
                            "heightOverflow" to JsonPrimitive(layout.didOverflowHeight),"lineCount" to JsonPrimitive(layout.lineCount),
                            "lineEnds" to JsonArray((0 until minOf(layout.lineCount,16)).map { line ->
                                obj("end" to JsonPrimitive(layout.getLineEnd(line,true)),"ellipsized" to JsonPrimitive(layout.isLineEllipsized(line)))
                            }),
                            "constraintWidth" to JsonArray(listOf(JsonPrimitive(input.constraints.minWidth),JsonPrimitive(input.constraints.maxWidth))),
                            "constraintHeight" to JsonArray(listOf(JsonPrimitive(input.constraints.minHeight),JsonPrimitive(input.constraints.maxHeight))),
                            "layoutSize" to JsonArray(listOf(JsonPrimitive(layout.size.width),JsonPrimitive(layout.size.height))),
                            "paragraphWidth" to number(layout.multiParagraph.width),"maxIntrinsicWidth" to number(layout.multiParagraph.maxIntrinsicWidth),
                            "fontScale" to number(input.density.fontScale),"density" to number(input.density.density),
                            "fontSizeSp" to number(input.style.fontSize.value),"lineHeightSp" to number(input.style.lineHeight.value))
                        }.getOrElse{obj("layoutReceiptAvailable" to JsonPrimitive(false))}
                    }
                    val file=File(app.filesDir,"native-live-qa-timer-layout-failure.json")
                    var diagnostic=obj("tag" to str(safeTag),"failedCheck" to str(stage),"successfulSamples" to JsonPrimitive(samples.size),
                        "priorSamples" to JsonArray(samples.toList()),"beginElapsedMs" to JsonPrimitive(begin),"failedElapsedMs" to JsonPrimitive(end),
                        "semanticText" to safeTime(value),"semanticLength" to (value?.length?.let{JsonPrimitive(it)}?:JsonNull),
                        "layoutActionResult" to (actionResult?.let{JsonPrimitive(it)}?:JsonNull),"layoutCount" to JsonPrimitive(layouts.size),
                        "layouts" to JsonArray(layoutReceipts))
                    // Save the initial attempted read before any additional
                    // UI/DB lookup, which could itself be unavailable on error.
                    file.writeText(diagnostic.toString())
                    val rootBounds=runCatching { node?.let { n->compose.onAllNodes(isRoot()).fetchSemanticsNodes().singleOrNull{it.root===n.root}?.boundsInRoot } }.getOrNull()
                    val listBounds=runCatching { node?.let { n->compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().singleOrNull{it.root===n.root}?.boundsInRoot } }.getOrNull()
                    val raw=runCatching{app.timer.state()}.getOrNull()
                    val capture=newCapture
                    val owned=runCatching{capture!=null && sameWorkout(uid,capture)}.getOrDefault(false)
                    val vmMatches=runCatching{compose.runOnUiThread{raw!=null && model().state.rest?.generation==raw.generation}}.getOrDefault(false)
                    diagnostic=diagnostic.with("nodeBounds" to bounds(runCatching{node?.boundsInRoot}.getOrNull()),
                        "activityRootBounds" to bounds(rootBounds),"listBounds" to bounds(listBounds),
                        "screenDensity" to number(compose.density.density),"screenFontScale" to number(compose.density.fontScale),
                        "sameOwnedWorkout" to JsonPrimitive(owned),"rawOwnerMatches" to JsonPrimitive(raw!=null && raw.owner==uid),
                        "rawCaptureMatches" to JsonPrimitive(raw!=null && capture!=null && raw.capture==capture),
                        "vmGenerationMatchesRaw" to JsonPrimitive(vmMatches),
                        "expectedGenerationMatchesRaw" to (expected?.let{JsonPrimitive(raw?.generation==it.generation)}?:JsonNull))
                    file.writeText(diagnostic.toString())
                    // Do not scroll, wait/advance a frame, interact again, or
                    // capture another screen. Photograph the current failure
                    // only if the same synthetic workout is still foreground.
                    val screenshot=runCatching{owned && capture!=null && sameWorkout(uid,capture) &&
                        device.takeScreenshot(File(app.filesDir,"native-live-qa-timer-layout-failure.png"))}.getOrDefault(false)
                    diagnostic=diagnostic.with("sameWorkoutFailureScreenshot" to JsonPrimitive(screenshot),
                        "screenshotReceiptElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()))
                    file.writeText(diagnostic.toString())
                }
                throw failure
            }
        }
        fun parseTime(value:String):Long {
            check(Regex("[0-9]{2,}:[0-9]{2}").matches(value))
            val pair=value.split(":")
            return pair[0].toLong()*60+pair[1].toLong().also{check(it in 0..59)}
        }
        fun pinned(expected:es.codeoverdose.gym.timer.RestState?=null)=parseTime(readText("rest-pinned-counter",expected))
        fun measured():Long {
            val text=readText("rest-pinned-measured")
            check(text.startsWith("Medido: "))
            return parseTime(text.removePrefix("Medido: ").substringBefore(" · "))
        }
        fun screenshot(name:String) {
            val capture=checkNotNull(newCapture);check(sameWorkout(uid,capture))
            committedWorkoutFrame(SystemClock.elapsedRealtime()+5000L,uid,capture)
            check(device.takeScreenshot(File(app.filesDir,"native-live-qa-timer-$name.png")))
        }
        fun direct(set:Int,duration:Long,previous:String?=null):es.codeoverdose.gym.timer.RestState {
            val before=SystemClock.elapsedRealtime()
            actualTouch(nodeFor(set))
            val current=waitCurrent(set,duration,previous)
            val after=SystemClock.elapsedRealtime()
            check(current.startElapsed in before..after && current.accumulated==0L)
            compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.IsDialog)).assertDoesNotExist()
            // This must be visible immediately after a normal row touch,
            // without scrolling to a banner, even if the row moved below it.
            compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed();pinned()
            return current
        }
        fun hideIme(view:android.view.View) {
            compose.runOnIdle{view.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken,0)}
            compose.waitUntil(5000){compose.runOnUiThread{androidx.core.view.ViewCompat.getRootWindowInsets(view)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==false}}
        }
        fun typed(set:Int,load:Boolean,value:String,proveIme:Boolean=false) {
            val label="Ejercicio 1, Serie ${set+1}, "+if(load)"Carga kg" else "Repeticiones"
            val field=compose.onNode(hasSetTextAction() and hasContentDescription(label))
            actualTouch(field);field.assertIsFocused().performTextReplacement(value)
            field.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText,AnnotatedString(value)))
            val view=(field.fetchSemanticsNode().root as ViewRootForTest).view
            if(proveIme) {
                compose.waitUntil(5000){compose.runOnUiThread{androidx.core.view.ViewCompat.getRootWindowInsets(view)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())==true}}
                compose.onNodeWithTag("rest-pinned-counter").assertIsDisplayed();pinned()
            }
            hideIme(view)
            compose.waitUntil(5000){row(set)[if(load)"weight" else "reps"]==str(value)}
        }
        try {
            offline(true);compose.mainClock.advanceTimeBy(5000);compose.waitForIdle()
            compose.waitUntil(5000){compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes().isEmpty()}
            actualTouch(compose.onNodeWithText("Ajustes"),viewport=false)
            editDefaultOnSettings(uid,86400)
            actualTouch(compose.onNodeWithText("Rutinas"),viewport=false)
            scrollTo("Entrenar");actualTouch(compose.onNodeWithText("Entrenar"))
            val initial=draft();val capture=initial["captureId"].contentOrNull()!!;newCapture=capture
            check(capture!=original && initial["userId"]==str(uid) && initial["routineId"]==str(routine) && initial["submitted"]==JsonPrimitive(false))
            compose.waitUntil(5000){sameWorkout(uid,capture)}
            scrollTo("1. APK strength QA")
            actualTouch(compose.onNodeWithText("+ Serie"));actualTouch(compose.onNodeWithText("+ Serie"))
            check(draft().getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray.size==3)
            for(set in 0..2){typed(set,true,(12+set).toString());typed(set,false,(8+set).toString())}
            // Worst supported counter width at real compact large font.
            val long=direct(0,86400)
            val longText=readText("rest-pinned-counter");check(longText.length>=7 && parseTime(longText) in 86390..86400)
            compose.onNodeWithContentDescription("Pausar descanso").assertIsDisplayed()
            val longPrimary=activityTouchBounds(compose.onNodeWithContentDescription("Pausar descanso"),viewport=false)
            val longOptions=activityTouchBounds(compose.onNodeWithContentDescription("Opciones de descanso"),viewport=false)
            nodeFor(0).performScrollTo().assertIsDisplayed();activityTouchBounds(nodeFor(0))
            val longRow=readText("rest-row-counter-0-0",long)
            check(longRow.length>=7 && kotlin.math.abs(parseTime(longRow)-pinned(long))<=1)
            val longRowWidth=compose.onNodeWithTag("rest-row-counter-0-0",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.width
            screenshot("long")
            chooseRestMenu("Cambiar predeterminado")
            setRestDialog(12,"Guardar predeterminado")
            compose.waitUntil(5000){app.database.setting(uid,"rest.default.duration")=="12"}
            check(app.timer.state()?.let{it.generation==long.generation && it.duration==86400L}==true)
            chooseRestMenu("Cancelar descanso")
            compose.waitUntil(5000){app.timer.state()==null && compose.runOnUiThread{model().state.rest==null}}
            record("long-and-default-verified","longCounterTextFit" to JsonPrimitive(true),"longActiveRowTextFit" to JsonPrimitive(true),
                "defaultEditDidNotChangeActiveRest" to JsonPrimitive(true))

            val one=direct(0,12)
            check(activityTouchBounds(compose.onNodeWithContentDescription("Pausar descanso"),viewport=false)==longPrimary &&
                activityTouchBounds(compose.onNodeWithContentDescription("Opciones de descanso"),viewport=false)==longOptions){"Counter digit count moved the pinned controls"}
            record("fixed-width-verified","counterWidthKeepsControlsStable" to JsonPrimitive(true))
            // The user can scroll the active row into view; the pinned counter
            // stays visible. No navigation to the countdown itself.
            nodeFor(0).performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("rest-row-counter-0-0",useUnmergedTree=true).assertIsDisplayed()
            activityTouchBounds(nodeFor(0))
            check(kotlin.math.abs(compose.onNodeWithTag("rest-row-counter-0-0",useUnmergedTree=true).fetchSemanticsNode().boundsInRoot.width-longRowWidth)<=.5f){"Active row counter reservation changed with the digit count"}
            record("fixed-row-width-verified","activeRowCounterWidthStable" to JsonPrimitive(true))
            // The Compose test rule intentionally owns a virtual recomposer.
            // This invocation proves native text/geometry, not real elapsed
            // seconds. Cancel the preparatory rest through the user's control,
            // and pass this same unsent capture to the ordinary-recomposer
            // instrumentation process. No second training record or account.
            readText("rest-row-counter-0-0",one);pinned(one)
            chooseRestMenu("Cancelar descanso")
            compose.waitUntil(5000){app.timer.state()==null && compose.runOnUiThread{model().state.rest==null}}
            val prepared=draft()
            check(prepared["captureId"]==str(capture) && prepared["submitted"]==JsonPrimitive(false) &&
                prepared["userId"]==str(uid) && prepared["routineId"]==str(routine) &&
                app.database.setting(uid,"rest.default.duration")=="12" && app.database.pending(uid).isEmpty())
            val rows=prepared.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray.map{it.jsonObject}
            check(rows.size==3 && rows.map{it["weight"]}==listOf(str("12"),str("13"),str("14")) &&
                rows.map{it["reps"]}==listOf(str("8"),str("9"),str("10")))
            check(confirmed()==mapOf(original to originalHash) && originalFile.readBytes().contentEquals(frozenOriginal))
            File(app.filesDir,"native-live-qa-timer-prepared.json").writeText(obj(
                "captureId" to str(capture),"draftHash" to str(hash(prepared)),
                "originalHash" to str(originalHash),"restoreDefault" to str(priorDefault),"restoreLast" to str(priorLast),
                "layoutProcess" to JsonPrimitive(android.os.Process.myPid())).toString())
            record("layout-verified","layoutOnlyCapturePreserved" to JsonPrimitive(true),"preparatoryTimerCancelled" to JsonPrimitive(true))
        }catch(e:Throwable){failure=e;runCatching{record("failed","failedAt" to report.getValue("stage"),"failureType" to str(e.javaClass.simpleName))};throw e}
        finally {
            // Cleanup only a distinct unsent test draft on failure; never
            // delete the original or a submitted/uncertain durable intent.
            try {
                check(app.auth.account?.uid==uid)
                if(failure!=null){
                    app.database.draft(uid)?.let{remaining->
                        if(remaining["submitted"]==JsonPrimitive(false) && newCapture!=null && remaining["captureId"]==str(newCapture!!) && newCapture!=original){
                            app.timer.state()?.let{check(it.owner==uid && it.capture==newCapture)}
                            app.timer.cancel(uid);app.database.saveDraft(uid,null)
                        }
                    }
                }
            }catch(cleanup:Throwable){if(failure!=null)failure!!.addSuppressed(cleanup) else throw cleanup}
            finally{try{offline(false)}catch(network:Throwable){if(failure!=null)failure!!.addSuppressed(network) else throw network}}
        }
    }
    /** Continuation of the same logical gate, after independent web readback.
     * The exact new synthetic ID is the only session deleted here. */
    @Test fun verifyTimerSessionCleanup(){
        val f=fixture();val uid=f["uid"].contentOrNull()!!;val original=f["capture"].contentOrNull()!!;val routine=f["routine"].contentOrNull()!!
        check(app.auth.account?.uid==uid && app.auth.account?.email==f["email"].contentOrNull() && f["email"].contentOrNull()!!.startsWith("gym-android-pilot-"))
        val expected=json.parseToJsonElement(File(app.filesDir,"native-live-qa-timer-expected.json").readText()).jsonObject
        val added=expected["captureId"].contentOrNull()!!;UUID.fromString(added)
        val addedHash=expected["fieldsHash"].contentOrNull()!!;val originalHash=expected["originalHash"].contentOrNull()!!
        check(added!=original && app.database.pending(uid).isEmpty() && app.database.draft(uid)==null && app.timer.state()==null)
        check(android.os.Process.myPid()!=expected["process"]!!.jsonPrimitive.int){"Default persistence requires a new actual process"}
        check(app.database.setting(uid,"rest.default.duration")==expected["defaultDuration"].contentOrNull())
        fun hashes()=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        check(hashes()==mapOf(original to originalHash,added to addedHash) && app.repository.routines(uid,false).single().id==routine)
        actualTouch(compose.onNodeWithText("Ajustes"),viewport=false)
        scrollTo("Descanso predeterminado")
        val default=compose.onNodeWithText("00:10").performScrollTo().assertIsDisplayed()
        check(default.fetchSemanticsNode().config[SemanticsProperties.Text].any{it.text=="00:10"})
        editDefaultOnSettings(uid,expected["restoreDefault"].contentOrNull()!!.toLong())
        actualTouch(compose.onNodeWithText("Hoy"),viewport=false)
        val scope=app.auth.scope();runBlocking {
            app.repository.deleteSession(scope,added);app.repository.sync(scope)
        }
        check(app.database.pending(uid).isEmpty() && hashes()==mapOf(original to originalHash) && app.repository.routines(uid,false).single().id==routine)
        app.database.setting(uid,"rest.duration",expected["restoreLast"].contentOrNull()!!,true)
        check(app.database.setting(uid,"rest.default.duration")==expected["restoreDefault"].contentOrNull())
        File(app.filesDir,"native-live-qa-timer-cleanup.json").writeText(obj("stage" to str("verified"),
            "newProcessDefaultVisible" to JsonPrimitive(true),"onlyAddedSessionDeleted" to JsonPrimitive(true),"originalHashAndRoutineUnchanged" to JsonPrimitive(true),"queueEmpty" to JsonPrimitive(true),"defaultRestored" to JsonPrimitive(true)).toString())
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
