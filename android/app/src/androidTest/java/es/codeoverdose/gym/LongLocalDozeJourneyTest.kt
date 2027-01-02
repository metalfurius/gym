package es.codeoverdose.gym

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.graphics.Rect
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.runner.RunWith
import java.io.File

/**
 * Long-start-only local synthetic QA. Bind the actual already normal-launched
 * Activity in the same --no-restart PID. No ActivityScenario/Compose test
 * rule, new Activity, virtual frame clock, test coroutine or semantic click.
 * Actual read-only app accessibility geometry and one physical input per
 * action port the strict NativeRealTimerJourneyTest normal-device helpers.
 */
@RunWith(AndroidJUnit4::class)
class LongLocalDozeJourneyTest {
    private enum class DozeStartStage {
        CONSTRUCTOR_ENTER, DIRECT_BINDER_CREATED, RULE_ENTER, BEFORE_ENTER,
        BEFORE_VENUE_CHECKED, BEFORE_ACTIVITY_BOUND, BEFORE_LANGUAGE_DONE, BODY_ENTER,
        VENUE_CHECKED, PID_CHECKED, DISPLAY_CHECKED, DURATION_PERMISSIONS_CHECKED,
        OWNER_CHECKED, BASELINE_CHECKED, PRIVATE_ABSENCE_CHECKED, DEFAULT_SEEDED,
        DEFAULT_OBSERVED, OFFLINE_OBSERVED, OVERLAY_CLEAR, ROUTINES_OPEN,
        WORKOUT_STARTED, DRAFT_BOUND, WORKOUT_READY, NOTIFICATION_ABSENCE,
        START_TOUCHED, TIMER_PERSISTENCE, COUNTER_VISIBLE, PENDING_INTENT_FOUND,
        ALARM_CLOCK_BOUND, OFFLINE_PERSISTENCE_CHECKED, PRIVATE_FIXTURE_WRITTEN, REGISTRATION_DUMP_WRITTEN,
        HOME_PRESSED, BODY_COMPLETE,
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
    // This long-only test actually consumes UiAutomation.windows. The
    // interactive-window flag is opt-in (AOSP16 UiAutomation.java/getWindows).
    // Save and restore every service flag, never change the device policy.
    private val interactiveWindowFlag=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
    private var originalInteractiveWindowFlags:Int?=null
    private val windowFacts=linkedSetOf<String>()
    private var windowFactsOverflow=false
    private fun reportWindowFact(fact:String) {
        if(!BuildConfig.LOCAL_TIMER_QA)return
        try {
            if(InstrumentationRegistry.getArguments().getString("gymLocalDozeScenario")!="long-alarm")return
            if(fact in windowFacts || windowFactsOverflow)return
            val value=if(windowFacts.size<16){windowFacts.add(fact);fact}else{windowFactsOverflow=true;"OVERFLOW"}
            val result=android.os.Bundle()
            result.putString(android.app.Instrumentation.REPORT_KEY_STREAMRESULT,"\nGYM_LONG_DOZE_WINDOW=$value\n")
            instrumentation.sendStatus(7781,result)
        }catch(_:RuntimeException) {
            // Fixed diagnostic side channel only; never determine test success.
        }
    }
    private fun enableInteractiveWindows() {
        check(originalInteractiveWindowFlags==null)
        val info=automation.serviceInfo
        val original=info.flags
        originalInteractiveWindowFlags=original // saved before any mutation
        reportWindowFact(if(original and interactiveWindowFlag!=0)"FLAG_INITIAL_ON" else "FLAG_INITIAL_OFF")
        val expected=original or interactiveWindowFlag
        info.flags=expected
        automation.serviceInfo=info
        val exact=automation.serviceInfo.flags==expected
        reportWindowFact(if(exact)"FLAG_VERIFIED_EXACT" else "FLAG_VERIFIED_MISMATCH")
        check(exact)
    }
    private fun restoreInteractiveWindows() {
        val original=originalInteractiveWindowFlags?:return
        val info=automation.serviceInfo
        info.flags=original
        automation.serviceInfo=info
        val exact=automation.serviceInfo.flags==original
        reportWindowFact(if(exact)"FLAG_RESTORED_EXACT" else "FLAG_RESTORED_MISMATCH")
        check(exact)
    }
    init { dozeStartStage(DozeStartStage.CONSTRUCTOR_ENTER) }
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val automation get()=instrumentation.uiAutomation
    private val app get()=instrumentation.targetContext.applicationContext as GymApplication
    private val device get()=UiDevice.getInstance(instrumentation)
    private val density get()=app.resources.displayMetrics.density
    private val timerPattern=Regex("[0-9]{2,8}:[0-9]{2}")
    private data class Binding(val activity:MainActivity,val window:android.view.Window,val decor:View,val token:IBinder) {
        fun same(other:Binding)=activity===other.activity && window===other.window && decor===other.decor && token===other.token
    }
    private lateinit var binding:Binding
    init { dozeStartStage(DozeStartStage.DIRECT_BINDER_CREATED) }
    @get:Rule(order=Int.MIN_VALUE) val dozeOuterTrace=org.junit.rules.TestRule { base, description ->
        if(!BuildConfig.LOCAL_TIMER_QA || description.methodName!="startLocalDozeAlarm")base
        else object:org.junit.runners.model.Statement() {
            override fun evaluate() {
                dozeStartStage(DozeStartStage.RULE_ENTER)
                var failure:Throwable?=null
                try{base.evaluate()}catch(t:Throwable){failure=t;throw t}
                finally{
                    try{restoreInteractiveWindows()}
                    catch(restore:Throwable){if(failure!=null)failure!!.addSuppressed(restore) else throw restore}
                    finally{dozeStartStage(DozeStartStage.RULE_EXIT)}
                }
            }
        }
    }

    private fun assertExpectedPid() {
        check(InstrumentationRegistry.getArguments().getString("gymLocalDozeExpectedPid")?.toIntOrNull()==android.os.Process.myPid())
    }
    private fun <T> runMain(block:()->T):T {
        var result:Result<T>?=null
        instrumentation.runOnMainSync{result=runCatching{block()}}
        return checkNotNull(result).getOrThrow()
    }
    private fun viewBounds(v:View):Rect {
        val xy=IntArray(2){Int.MIN_VALUE};v.getLocationOnScreen(xy)
        check(xy.none{it==Int.MIN_VALUE} && v.width>0 && v.height>0)
        return Rect(xy[0],xy[1],xy[0]+v.width,xy[1]+v.height)
    }
    private fun ownedBinding():Binding? {
        // ComponentActivity1.10.1 installs its public ViewTree lifecycle owner
        // on the decor. The activity already exists; never launch another.
        check(android.os.Build.VERSION.SDK_INT==36)
        assertExpectedPid()
        val candidates=WindowInspector.getGlobalWindowViews().mapNotNull{decor->
            if(decor.context.packageName!=app.packageName)return@mapNotNull null
            val activity=decor.findViewTreeLifecycleOwner() as? MainActivity?:return@mapNotNull null
            if(activity.window.decorView!==decor)return@mapNotNull null
            check(activity.application===app && activity.packageName==app.packageName)
            if(decor.rootView!==decor || !decor.isAttachedToWindow || !decor.isShown || !decor.hasWindowFocus() ||
                !activity.hasWindowFocus() || activity.lifecycle.currentState!=Lifecycle.State.RESUMED)return@mapNotNull null
            val token=decor.windowToken?:return@mapNotNull null
            Binding(activity,activity.window,decor,token)
        }
        check(candidates.size<=1){"Ambiguous actual MainActivity decor"}
        return candidates.singleOrNull()
    }
    private fun boundActivity():MainActivity {
        assertExpectedPid()
        val b=binding;val a=b.activity
        check(a.application===app && a.packageName==app.packageName && a.window===b.window && a.window.decorView===b.decor &&
            b.decor.rootView===b.decor && b.decor.findViewTreeLifecycleOwner()===a && b.decor.windowToken===b.token &&
            WindowInspector.getGlobalWindowViews().count{it===b.decor}==1)
        return a
    }
    private fun <T> onMain(block:(MainActivity,GymViewModel)->T):T=runMain{
        val a=boundActivity();block(a,ViewModelProvider(a)[GymViewModel::class.java])
    }
    private fun shell(command:String):String=android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use{it.readText()}
    private fun waitReal(timeout:Long=5000,condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+timeout
        while(true){
            val ready=condition();val remaining=deadline-SystemClock.elapsedRealtime()
            check(remaining>=0L){"Actual normal-window readiness timed out"}
            if(ready)return
            check(remaining>0L){"Actual normal-window readiness timed out"}
            SystemClock.sleep(minOf(50L,remaining))
        }
    }
    private fun offline(value:Boolean){
        shell("cmd connectivity airplane-mode "+if(value)"enable" else "disable")
        shell("svc wifi "+if(value)"disable" else "enable")
        val manager=app.getSystemService(ConnectivityManager::class.java)
        waitReal(30000){
            val airplane=Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
            if(value)airplane==1 && manager.activeNetwork==null
            else airplane==0 && manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
        }
        if(value)check(shell("cmd wifi status").contains("disabled",ignoreCase=true))
    }
    private fun fixture()=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
    private fun installedVersionCode()=androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName,0))

    private data class Node(val path:List<Int>,val text:String?,val desc:String?,val rect:Rect,
        val visible:Boolean,val enabled:Boolean,val clickable:Boolean,val editable:Boolean,val scrollable:Boolean,
        val dismissable:Boolean,val actionClick:Boolean,val rows:Int?,val columns:Int?)
    private data class Window(val id:Int,val layer:Int,val type:Int,val active:Boolean,val focused:Boolean,val rect:Rect)
    private data class Tree(val windowId:Int,val rootBounds:Rect,val nodes:List<Node>,val windows:List<Window>)
    private class RootUnavailable:IllegalStateException("Actual owned app window not active")
    private fun tree(expected:Binding):Tree {
        val root=automation.rootInActiveWindow?:throw RootUnavailable()
        if(root.packageName?.toString()!=app.packageName || !root.isVisibleToUser){root.recycle();throw RootUnavailable()}
        val nativeMatches=try{
            runMain{
                val actual=ownedBinding()
                if(actual==null || !expected.same(actual))false else {
                    val native=actual.decor.createAccessibilityNodeInfo()
                    try{native!=null && native.packageName?.toString()==app.packageName &&
                        native.windowId==root.windowId && native==root}finally{native?.recycle()}
                }
            }
        }catch(e:Throwable){root.recycle();throw e}
        if(!nativeMatches){root.recycle();throw RootUnavailable()}
        val nodes=mutableListOf<Node>();val rootRect=Rect();root.getBoundsInScreen(rootRect);val windowId=root.windowId
        fun walk(n:AccessibilityNodeInfo,path:List<Int>){
            check(path.size<=40 && nodes.size<2048){"Actual app tree exceeds bound"}
            // Never inspect strings/actions in a foreign or unknown package.
            if(n.packageName?.toString()!=app.packageName || n.windowId!=windowId)return
            val r=Rect();n.getBoundsInScreen(r)
            nodes+=Node(path,n.text?.toString(),n.contentDescription?.toString(),r,n.isVisibleToUser,n.isEnabled,
                n.isClickable,n.isEditable,n.isScrollable,
                n.isDismissable || n.actionList.any{it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id},
                n.actionList.any{it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.id},
                n.collectionInfo?.rowCount,n.collectionInfo?.columnCount)
            for(i in 0 until n.childCount)n.getChild(i)?.let{child->try{walk(child,path+i)}finally{child.recycle()}}
        }
        try{walk(root,emptyList())}finally{root.recycle()}
        val flagEnabled=automation.serviceInfo.flags and interactiveWindowFlag!=0
        reportWindowFact(if(flagEnabled)"FLAG_AT_WINDOW_ON" else "FLAG_AT_WINDOW_OFF")
        check(flagEnabled)
        val windows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r);Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
        return Tree(windowId,rootRect,nodes,windows)
    }
    private fun contained(r:Rect,within:Rect)=r.width()>0 && r.height()>0 && within.contains(r)
    private fun Tree.ownWindow():Window {
        // No raw IDs, bounds, packages or text in this fixed diagnostic.
        // Report the actual sampled rows even when the exact gate below fails.
        val matches=windows.filter{it.id==windowId}
        val row=matches.singleOrNull()
        fun count(n:Int)=when(n){0->"ZERO";1->"ONE";else->"MULTIPLE"}
        fun bit(b:Boolean?)=when(b){true->"YES";false->"NO";null->"NA"}
        val type=if(row==null)"NA" else if(row.type==AccessibilityWindowInfo.TYPE_APPLICATION)"APPLICATION" else "OTHER"
        val qualified=windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && (it.active || it.focused)}
        reportWindowFact(listOf("WINDOW",count(matches.size),type,bit(row?.active),bit(row?.focused),
            count(qualified),bit(row?.let{contained(rootBounds,it.rect)})).joinToString("|"))
        val own=windows.single{it.id==windowId}
        check(own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
            windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && (it.active || it.focused)}==1)
        return own
    }
    private data class Context(val binding:Binding,val bounds:Rect,val gestures:androidx.core.graphics.Insets) {
        fun same(other:Context)=binding.same(other.binding) && bounds==other.bounds && gestures==other.gestures
    }
    private data class Sample(val context:Context,val tree:Tree)
    private fun ownedContext(uid:String,routine:String,generation:Long,screen:String,capture:String?,preStart:Boolean=false):Context?=onMain{a,vm->
        val b=binding
        val current=ownedBinding()
        val d=app.database.draft(uid)
        val sameDraft=if(capture==null)d==null && vm.state.draft==null else
            d!=null && d["captureId"]==str(capture) && d["userId"]==str(uid) && d["routineId"]==str(routine) &&
                d["submitted"]==JsonPrimitive(false) && vm.state.draft==d
        if(current==null || !b.same(current) || !app.auth.isCurrent(uid,generation) ||
            vm.state.account?.uid!=uid || vm.state.ownerGeneration!=generation || vm.editors.screen.value!=screen || !sameDraft ||
            app.database.pending(uid).isNotEmpty() || (preStart && (app.timer.state()!=null || vm.state.rest!=null)) ||
            (capture==null && vm.state.routines.singleOrNull()?.id!=routine) || a!==b.activity)return@onMain null
        val insets=ViewCompat.getRootWindowInsets(b.decor)?:return@onMain null
        if(insets.isVisible(WindowInsetsCompat.Type.ime()))return@onMain null
        Context(b,viewBounds(b.decor),insets.getInsets(WindowInsetsCompat.Type.systemGestures()))
    }
    private fun sample(uid:String,routine:String,generation:Long,screen:String,capture:String?,preStart:Boolean=false):Sample? {
        val a=ownedContext(uid,routine,generation,screen,capture,preStart)?:return null
        val t=try{tree(a.binding)}catch(_:RootUnavailable){return null}
        val b=ownedContext(uid,routine,generation,screen,capture,preStart)?:return null
        if(!a.same(b) || !contained(t.rootBounds,b.bounds))return null
        t.ownWindow()
        return Sample(b,t)
    }
    private enum class Button(val literal:String,val textOnly:Boolean,val screen:String,val list:Boolean) {
        ROUTINES("Rutinas",true,"home",false),
        TRAIN("Entrenar",true,"routines",true),
        REST("Ejercicio 1, Serie 1, Control descanso",false,"session",true);
        fun matches(n:Node)=if(textOnly)n.text==literal else n.desc==literal
    }
    private data class ResolvedButton(val label:Node,val action:Node)
    private data class StableButton(val windowId:Int,val labelPath:List<Int>,val labelRect:Rect,
        val actionPath:List<Int>,val actionRect:Rect,val listPath:List<Int>?,val listRect:Rect?)
    private fun Tree.exactLabel(button:Button):Node? {
        val labels=nodes.filter{it.visible && it.enabled && button.matches(it)}
        check(labels.size<=1){"Ambiguous actual literal long-start button"}
        return labels.singleOrNull()
    }
    private fun Tree.resolve(button:Button):ResolvedButton? {
        val label=exactLabel(button)?:return null
        fun isAction(n:Node)=n.visible && n.enabled && n.clickable && n.actionClick && !n.editable && !n.scrollable && !n.dismissable
        val action=if(isAction(label))label else {
            if(label.clickable || label.actionClick || label.editable || label.scrollable || label.dismissable || label.path.isEmpty())return null
            val parent=nodes.singleOrNull{it.path==label.path.dropLast(1)}?:return null
            if(!isAction(parent) || !contained(label.rect,parent.rect))return null
            parent
        }
        if(!contained(action.rect,rootBounds) || !contained(label.rect,action.rect))return null
        if(nodes.any{it.path.size>action.path.size && it.path.take(action.path.size)==action.path &&
            it.visible && (it.dismissable || it.enabled && (it.clickable || it.actionClick || it.editable || it.scrollable))})return null
        return ResolvedButton(label,action)
    }
    private fun Tree.listNode(allowFit:Boolean):Node? {
        val possible=nodes.filter{it.visible && it.enabled && !it.editable && !it.clickable && !it.actionClick && !it.dismissable &&
            it.rect.width()>=rootBounds.width()*.6f && it.rect.height()>=48*density && contained(it.rect,rootBounds)}
        val scrollable=possible.filter{it.scrollable}
        check(scrollable.size<=1){"Unique actual list viewport required"}
        if(scrollable.isNotEmpty())return scrollable.single()
        if(!allowFit)return null
        // Foundation1.8 LazyColumn always emits collection(-1,1); the
        // accessibility isScrollable flag is true only when max scroll >0.
        // Fit-only exact collection viewport admits a full contained tap,
        // never a gesture on a non-scrollable or generic root.
        val fitting=possible.filter{!it.scrollable && it.rows==-1 && it.columns==1}
        check(fitting.size<=1){"Unique actual fit-only LazyColumn required"}
        return fitting.singleOrNull()
    }
    private fun Tree.ready(button:Button):StableButton? {
        val r=resolve(button)?:return null
        val n=r.action;val list=if(button.list)listNode(true)?:return null else null
        if(list!=null && (!contained(n.rect,list.rect) || !contained(r.label.rect,list.rect) ||
            n.path.size<=list.path.size || n.path.take(list.path.size)!=list.path))return null
        if(n.rect.width()/density<48f || n.rect.height()/density<48f)return null
        val own=ownWindow()
        if(!contained(n.rect,own.rect) || windows.any{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,n.rect)} ||
            nodes.any{it.visible && it.dismissable && n.path.take(it.path.size)!=it.path &&
                Rect.intersects(it.rect,n.rect)})return null
        return StableButton(windowId,r.label.path,Rect(r.label.rect),n.path,Rect(n.rect),list?.path,list?.rect?.let{Rect(it)})
    }
    private data class Lane(val x:Int,val upper:Int,val lower:Int) {
        val path get()=Rect(x-1,upper,x+2,lower+1)
    }
    private fun safeRegion(s:Sample,list:Node):Rect {
        val t=s.tree;val c=s.context;val margin=kotlin.math.ceil(24*density.toDouble()).toInt()
        return Rect(maxOf(list.rect.left+margin,t.rootBounds.left+margin,c.bounds.left+c.gestures.left+margin),
            maxOf(list.rect.top+margin,t.rootBounds.top+margin,c.bounds.top+c.gestures.top+margin),
            minOf(list.rect.right-margin,t.rootBounds.right-margin,c.bounds.right-c.gestures.right-margin),
            minOf(list.rect.bottom-margin,t.rootBounds.bottom-margin,c.bounds.bottom-c.gestures.bottom-margin))
    }
    private fun safeLane(s:Sample,list:Node,lane:Lane):Boolean {
        val t=s.tree;val safe=safeRegion(s,list);val own=t.ownWindow()
        fun action(n:Node)=n.visible && n.enabled && (n.clickable || n.actionClick || n.editable)
        return list.scrollable && lane.lower-lane.upper>=kotlin.math.ceil(96*density.toDouble()).toInt() &&
            contained(lane.path,safe) && contained(lane.path,list.rect) && contained(lane.path,t.rootBounds) && contained(lane.path,own.rect) &&
            t.nodes.none{action(it) && (it.rect.contains(lane.x,lane.upper) || it.rect.contains(lane.x,lane.lower))} &&
            t.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,lane.path)} &&
            t.nodes.none{it.visible && it.dismissable && Rect.intersects(it.rect,lane.path)}
    }
    private fun chooseLane(s:Sample,list:Node):Lane? {
        // Same measured central candidates as the normal physical reveal,
        // never a sequence of coordinate probes or a semantic scroll.
        val r=safeRegion(s,list)
        if(r.isEmpty)return null
        for(x in listOf(50,42,58,34,66,26,74,18,82))
            for(upper in listOf(25,30,20,35))for(lower in listOf(75,70,80,65)){
                val lane=Lane(r.left+r.width()*x/100,r.top+r.height()*upper/100,r.top+r.height()*lower/100)
                if(safeLane(s,list,lane))return lane
            }
        return null
    }
    private fun revealDirection(t:Tree,button:Button,list:Node):Boolean? {
        val label=t.exactLabel(button)?:return true // exact absent later target, normal initial list
        val rect=t.resolve(button)?.action?.rect?:label.rect
        if(rect.top<list.rect.top && rect.bottom>list.rect.top && rect.bottom<=list.rect.bottom)return false
        if(rect.bottom>list.rect.bottom && rect.top<list.rect.bottom && rect.top>=list.rect.top)return true
        return null
    }
    private fun sameTree(a:Sample,b:Sample)=a.context.same(b.context) &&
        a.tree.windowId==b.tree.windowId && a.tree.rootBounds==b.tree.rootBounds && a.tree.ownWindow()==b.tree.ownWindow()
    private fun longTap(button:Button,uid:String,routine:String,generation:Long,capture:String?) {
        val deadline=SystemClock.elapsedRealtime()+5000L
        var swipes=0
        while(SystemClock.elapsedRealtime()<deadline) {
            val a=sample(uid,routine,generation,button.screen,capture,preStart=true)
            if(a!=null) {
                val target=a.tree.ready(button)
                val b=sample(uid,routine,generation,button.screen,capture,preStart=true)
                if(b!=null && sameTree(a,b)){
                    val again=b.tree.ready(button)
                    if(target!=null && again==target &&
                        ownedContext(uid,routine,generation,button.screen,capture,preStart=true)?.same(b.context)==true){
                        check(SystemClock.elapsedRealtime()<deadline)
                        check(device.click(target.actionRect.centerX(),target.actionRect.centerY()))
                        return // exactly one actual click, never retry input
                    }
                    if(button.list && target==null && again==null && swipes<3) {
                        val listA=a.tree.listNode(false);val listB=b.tree.listNode(false)
                        if(listA!=null && listB!=null && listA.path==listB.path && listA.rect==listB.rect){
                            val forward=revealDirection(a.tree,button,listA)
                            if(forward!=null && revealDirection(b.tree,button,listB)==forward){
                                val lane=chooseLane(a,listA)
                                if(lane!=null && safeLane(b,listB,lane) &&
                                    ownedContext(uid,routine,generation,button.screen,capture,preStart=true)?.same(b.context)==true){
                                    // Same conservative measured physical reserve and 300ms
                                    // settle as the original real reveal; do not renew 5s.
                                    val steps=24
                                    val settleMs=300L
                                    if(deadline-SystemClock.elapsedRealtime()>=steps*60L+settleMs){
                                        val from=if(forward)lane.lower else lane.upper
                                        val to=if(forward)lane.upper else lane.lower
                                        check(device.swipe(lane.x,from,lane.x,to,steps))
                                        swipes++
                                        check(deadline-SystemClock.elapsedRealtime()>=settleMs)
                                        SystemClock.sleep(settleMs)
                                        check(SystemClock.elapsedRealtime()<=deadline)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val left=deadline-SystemClock.elapsedRealtime()
            if(left>0)SystemClock.sleep(minOf(50L,left))
        }
        error("Actual owned long-start control not ready within bound")
    }
    private fun parseTime(value:String):Long {
        check(timerPattern.matches(value));val p=value.split(":");return p[0].toLong()*60+p[1].toLong().also{check(it in 0..59)}
    }
    private fun pinnedVisible(t:Tree,duration:Long):Boolean {
        // Port NativeRealTimerJourneyTest.readTimer(set=0,requireRow=false);
        // actual pin/caption/status above the unique actual list, not a tag.
        val list=t.listNode(true)?.rect?:return false
        fun above(n:Node)=n.visible && contained(n.rect,t.rootBounds) && n.rect.bottom<=list.top && n.rect.top<list.top
        val pins=t.nodes.filter{above(it) && it.text?.let(timerPattern::matches)==true}
            .distinctBy{it.rect.flattenToString() to it.text}
        val measure=Regex("Medido: ([0-9]{2,8}:[0-9]{2}) · Ej\\. 1, serie 1")
        val measures=t.nodes.filter{above(it) && it.text?.let(measure::matches)==true}
            .distinctBy{it.rect.flattenToString() to it.text}
        val statuses=t.nodes.filter{above(it) && it.text in setOf("Descanso en curso","Descanso en pausa","Descanso cumplido")}.mapNotNull{it.text}.distinct()
        check(pins.size<=1 && measures.size<=1 && statuses.size<=1){"Ambiguous actual pinned rest state"}
        if(pins.size!=1 || measures.size!=1 || statuses.singleOrNull()!="Descanso en curso")return false
        val remaining=parseTime(checkNotNull(pins.single().text))
        val measured=parseTime(checkNotNull(measure.matchEntire(checkNotNull(measures.single().text))).groupValues[1])
        return remaining in 1..duration && measured>=0
    }

    @Before fun consentAndLanguage(){
        dozeStartStage(DozeStartStage.BEFORE_ENTER)
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA &&
            InstrumentationRegistry.getArguments().getString("gymLocalDozeScenario")=="long-alarm")
        assertExpectedPid()
        dozeStartStage(DozeStartStage.BEFORE_VENUE_CHECKED)
        LocalDozeHomeProof.selfTest() // pure source-shaped controls, not device evidence
        enableInteractiveWindows()
        waitReal(5000){
            val a=runMain{ownedBinding()}?:return@waitReal false
            val t=try{tree(a)}catch(_:RootUnavailable){return@waitReal false}
            val b=runMain{ownedBinding()}?:return@waitReal false
            if(!a.same(b) || !contained(t.rootBounds,runMain{viewBounds(b.decor)}))false
            else {t.ownWindow();binding=b;true}
        }
        dozeStartStage(DozeStartStage.BEFORE_ACTIVITY_BOUND)
        onMain{_,vm->vm.language("es")}
        dozeStartStage(DozeStartStage.BEFORE_LANGUAGE_DONE)
    }

    private enum class HomeRead(val command:String,val cap:Int) {
        USER("am get-current-user",1024),
        RESOLVE("cmd package resolve-activity --components --user 0 --query-flags 65536 -a android.intent.action.MAIN -c android.intent.category.HOME",8192),
        ELIGIBLE("cmd package query-activities --components --user 0 --query-flags 65536 -a android.intent.action.MAIN -c android.intent.category.HOME",32768),
        ATM("dumpsys activity activities",4*1024*1024),
        WMS("dumpsys window visible-apps",4*1024*1024)
    }
    private fun homeRead(read:HomeRead,deadline:Long):String? {
        // UiAutomationConnection API36 Runtime.exec(String) does not parse a
        // shell script. Public executeShellCommandRw("sh") provides stdout
        // and stdin; send ONLY the fixed read command and exit sentinel.
        // Bound pipe readiness and bytes; never save/report raw shell text.
        if(SystemClock.elapsedRealtime()>=deadline)return null
        val script=read.command+" 2>/dev/null; rc=\$?; printf '\\nGYM_HOME_READ_RC=%s\\n' \"\$rc\"; exit\n"
        val descriptors=automation.executeShellCommandRw("sh")
        if(descriptors.size!=2){descriptors.forEach{runCatching{it.close()}};return null}
        val output=java.io.ByteArrayOutputStream()
        try {
            if(SystemClock.elapsedRealtime()>=deadline)return null
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptors[0]).use{input->
                android.os.ParcelFileDescriptor.AutoCloseOutputStream(descriptors[1]).use{stdin->
                    stdin.write(script.toByteArray(Charsets.UTF_8));stdin.flush()
                }
                val poll=android.system.StructPollfd()
                poll.fd=descriptors[0].fileDescriptor
                val readable=android.system.OsConstants.POLLIN or android.system.OsConstants.POLLHUP
                val errors=android.system.OsConstants.POLLERR or android.system.OsConstants.POLLNVAL
                poll.events=readable.toShort()
                val buffer=ByteArray(8192)
                while(true){
                    val remaining=deadline-SystemClock.elapsedRealtime()
                    if(remaining<=0L)return null
                    poll.revents=0
                    if(android.system.Os.poll(arrayOf(poll),minOf(remaining,Int.MAX_VALUE.toLong()).toInt())!=1)return null
                    val events=poll.revents.toInt()
                    if((events and errors)!=0 || (events and readable)==0)return null
                    val n=input.read(buffer)
                    if(n<0)break
                    if(n==0 || output.size()+n>read.cap)return null
                    output.write(buffer,0,n)
                }
            }
        }finally{descriptors.forEach{runCatching{it.close()}}}
        val text=output.toString(Charsets.UTF_8.name())
        val sentinel="\nGYM_HOME_READ_RC=0\n"
        if(SystemClock.elapsedRealtime()>deadline || !text.endsWith(sentinel) ||
            text.indexOf("GYM_HOME_READ_RC=")!=text.lastIndexOf("GYM_HOME_READ_RC="))return null
        return text.removeSuffix(sentinel)
    }
    private fun resolveHome():LocalDozeHomeProof.Home {
        // Instrumentation PackageManager can see different HOME handlers.
        // Resolve current user0's real default from the shell and require
        // membership in the actual HOME-intent handler list, not a resolver.
        val deadline=SystemClock.elapsedRealtime()+5000L
        val home=LocalDozeHomeProof.resolve(homeRead(HomeRead.USER,deadline),homeRead(HomeRead.RESOLVE,deadline),
            homeRead(HomeRead.ELIGIBLE,deadline),app.packageName)
        reportWindowFact(if(home==null)"HOME_OS_RESOLVE_INVALID" else "HOME_OS_RESOLVE_OK")
        return checkNotNull(home)
    }
    private fun appBackgroundState():Triple<Boolean,Boolean,Boolean> = runMain{
        assertExpectedPid()
        val a=binding.activity
        Triple(a.window.decorView===binding.decor,!a.hasWindowFocus(),a.lifecycle.currentState!=Lifecycle.State.RESUMED)
    }
    private fun launcherBackground(launcher:LocalDozeHomeProof.Home,deadline:Long):Boolean {
        // Accessibility active window is not necessarily the actual focused
        // top-resumed Home Activity. Use only source-pinned OS foreground
        // facts inside the SAME absolute5s after the single real Home input.
        val before=SystemClock.elapsedRealtime()
        if(before>=deadline)return false
        val native=appBackgroundState()
        fun background(s:Triple<Boolean,Boolean,Boolean>?)=s?.let{it.first && it.second && it.third}==true
        val observed=if(!background(native))LocalDozeHomeProof.Result.NATIVE_NOT_READY else {
            val atm=homeRead(HomeRead.ATM,deadline)
            val wms=if(atm!=null)homeRead(HomeRead.WMS,deadline) else null
            if(atm==null || wms==null)LocalDozeHomeProof.Result.READ_FAILED
            else LocalDozeHomeProof.foreground(atm,wms,launcher,app.applicationInfo.uid)
        }
        val observation=if(observed==LocalDozeHomeProof.Result.PROVED && SystemClock.elapsedRealtime()>=deadline)
            LocalDozeHomeProof.Result.READ_FAILED else observed
        val finalNative=if(observation==LocalDozeHomeProof.Result.PROVED)appBackgroundState() else null
        fun bit(value:Boolean?)=when(value){true->"YES";false->"NO";null->"NA"}
        fun duration(ms:Long)=when{
            ms<=100L->"LE100";ms<=500L->"LE500";ms<=1000L->"LE1000"
            ms<=2500L->"LE2500";ms<=5000L->"LE5000";else->"GT5000"
        }
        reportWindowFact(listOf("HOME_OS",observation.name,bit(native.first),bit(native.second),bit(native.third),
            bit(finalNative?.first),bit(finalNative?.second),bit(finalNative?.third),
            duration(SystemClock.elapsedRealtime()-before)).joinToString("|"))
        return observation==LocalDozeHomeProof.Result.PROVED && background(native) && background(finalNative) &&
            SystemClock.elapsedRealtime()<=deadline
    }

    @Test fun startLocalDozeAlarm() {
        dozeStartStage(DozeStartStage.BODY_ENTER)
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA &&
            InstrumentationRegistry.getArguments().getString("gymLocalDozeScenario")=="long-alarm")
        val probeArg=InstrumentationRegistry.getArguments().getString("gymLocalDozeStartProbe")
        check(probeArg==null || probeArg=="true")
        val startProbe=probeArg=="true"
        val coldArg=InstrumentationRegistry.getArguments().getString("gymLocalColdAlarm")
        check(coldArg==null || coldArg=="true")
        val coldAlarm=coldArg=="true"
        check(!coldAlarm || !startProbe)
        dozeStartStage(DozeStartStage.VENUE_CHECKED)
        check(InstrumentationRegistry.getArguments().getString("gymLocalDozeExpectedPid")?.toIntOrNull()==android.os.Process.myPid())
        dozeStartStage(DozeStartStage.PID_CHECKED)
        check(installedVersionCode()==5L && onMain{a,_->
            a.resources.configuration.screenWidthDp>=360 && kotlin.math.abs(a.resources.configuration.fontScale-1f)<.001f})
        dozeStartStage(DozeStartStage.DISPLAY_CHECKED)
        val duration=checkNotNull(InstrumentationRegistry.getArguments().getString("gymLocalDozeDuration")?.toLongOrNull())
        check(duration in 180L..86400L && app.timer.exactAllowed() && app.timer.notificationsAllowed())
        check(!coldAlarm || duration==180L)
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
            waitReal(5000){onMain{_,vm->vm.state.restDefaultDuration==duration}}
            dozeStartStage(DozeStartStage.DEFAULT_OBSERVED)
            offline(true)
            dozeStartStage(DozeStartStage.OFFLINE_OBSERVED)
            waitReal(5000){sample(uid,routine,scope.generation,"home",null)?.tree?.nodes?.none{it.visible && it.dismissable}==true}
            dozeStartStage(DozeStartStage.OVERLAY_CLEAR)
            longTap(Button.ROUTINES,uid,routine,scope.generation,null)
            waitReal(5000){sample(uid,routine,scope.generation,"routines",null)!=null}
            dozeStartStage(DozeStartStage.ROUTINES_OPEN)
            longTap(Button.TRAIN,uid,routine,scope.generation,null)
            waitReal(5000){app.database.draft(uid)!=null}
            dozeStartStage(DozeStartStage.WORKOUT_STARTED)
            val draft=checkNotNull(app.database.draft(uid));val newCapture=draft.getValue("captureId").jsonPrimitive.content
            capture=newCapture
            check(newCapture!=original && draft["userId"]==str(uid) && draft["routineId"]==str(routine) &&
                draft["submitted"]==JsonPrimitive(false) && app.database.pending(uid).isEmpty())
            dozeStartStage(DozeStartStage.DRAFT_BOUND)
            waitReal(5000){sample(uid,routine,scope.generation,"session",newCapture)!=null}
            dozeStartStage(DozeStartStage.WORKOUT_READY)
            val manager=app.getSystemService(NotificationManager::class.java)
            check(manager.activeNotifications.none{it.id==41 || it.id==42})
            dozeStartStage(DozeStartStage.NOTIFICATION_ABSENCE)
            val before=SystemClock.elapsedRealtime()
            longTap(Button.REST,uid,routine,scope.generation,newCapture)
            dozeStartStage(DozeStartStage.START_TOUCHED)
            waitReal(5000){
                val r=app.timer.state()
                r!=null && r.owner==uid && r.capture==newCapture && r.exercise==0 && r.set==0 &&
                    r.duration==duration && r.running && r.scheduled && !r.notified && r.accumulated==0L &&
                    onMain{_,vm->vm.state.rest==r && vm.state.ownerGeneration==scope.generation}
            }
            val r=checkNotNull(app.timer.state()); val after=SystemClock.elapsedRealtime()
            check(r.startElapsed in before..after && r.boot==app.timer.boot() && app.auth.isCurrent(uid,scope.generation))
            dozeStartStage(DozeStartStage.TIMER_PERSISTENCE)
            waitReal(5000){
                val observed=sample(uid,routine,scope.generation,"session",newCapture)
                observed!=null && pinnedVisible(observed.tree,duration) && app.timer.state()==r && onMain{_,vm->vm.state.rest==r}
            }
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
            if(startProbe){
                // Probe-only private full state snapshot for scoped cancellation
                // of this exact still-running alarm. Long fixture schema is unchanged.
                val d=checkNotNull(app.database.draft(uid))
                val routineDoc=app.repository.routines(uid,false).single()
                check(routineDoc.id==routine && d["captureId"]==str(newCapture) &&
                    app.timer.state()==r && app.auth.isCurrent(uid,scope.generation) &&
                    onMain{_,vm->vm.state.draft==d && vm.state.rest==r && vm.state.ownerGeneration==scope.generation})
                val probeFile=File(app.filesDir,"native-local-doze-start-probe.json")
                check(!probeFile.exists())
                probeFile.writeText(obj("schemaVersion" to JsonPrimitive(1),
                    "capture" to str(newCapture),"generation" to str(r.generation),
                    "ownerGeneration" to JsonPrimitive(scope.generation),
                    "draftHash" to str(hash(d)),
                    "routineHash" to str(hash(encodeFields(routineDoc.fields))),
                    "defaultNow" to str(checkNotNull(app.database.setting(uid,"rest.default.duration"))),
                    "lastNow" to str(checkNotNull(app.database.setting(uid,"rest.duration"))),
                    "startProcess" to JsonPrimitive(android.os.Process.myPid())).toString())
            }
            // Stay offline. Host independently proves normal background kill,
            // actual deep idle and natural prewake on the same pending alarm.
            val launcher=resolveHome()
            check(device.pressHome())
            val homeDeadline=SystemClock.elapsedRealtime()+5000L
            waitReal(5000){launcherBackground(launcher,homeDeadline)}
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
}
