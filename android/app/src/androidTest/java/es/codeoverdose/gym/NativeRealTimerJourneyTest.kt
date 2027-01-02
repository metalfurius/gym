package es.codeoverdose.gym

import android.app.NotificationManager
import android.graphics.Rect
import android.graphics.Region
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.view.Window as AndroidWindow
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.AccessibilityAction as ComposeAccessibilityAction
import androidx.compose.ui.window.isPopupLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.timer.RestState
import es.codeoverdose.gym.timer.fence
import es.codeoverdose.gym.ui.RestAnchorTraceSink
import es.codeoverdose.gym.ui.RestAnchorTraceSnapshot
import es.codeoverdose.gym.ui.RestAnchorTraceFrame
import es.codeoverdose.gym.ui.RestAnchorTraceRect
import es.codeoverdose.gym.ui.RestAnchorTraceWindow
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Real-time installed gate. Deliberately NO Compose test rule, test frame
 * clock, replacing WindowRecomposer, test dispatcher, or virtual-time API.
 * ActivityScenario launches the actual MainActivity normally; UiAutomation
 * samples its actual platform accessibility tree and UiDevice injects user
 * gestures. The previous Compose-only phase proves native layout and prepares
 * the exact same unsent synthetic capture, never a second training/account.
 */
@RunWith(AndroidJUnit4::class)
class NativeRealTimerJourneyTest {
    @get:Rule val activityRule=ActivityScenarioRule(MainActivity::class.java)
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val automation get()=instrumentation.uiAutomation
    private val app get()=instrumentation.targetContext.applicationContext as GymApplication
    private val device get()=UiDevice.getInstance(instrumentation)
    private val density get()=app.resources.displayMetrics.density
    private val timerPattern=Regex("[0-9]{2,8}:[0-9]{2}")
    private data class PostDragRole(val className:String?,val longClickable:Boolean,val actions:List<Int>,val childCount:Int,
        val accessibilityFocused:Boolean,val inputFocusable:Boolean)
    private data class Node(val path:List<Int>,val text:String?,val desc:String?,val hint:String?,val rect:Rect,
        val visible:Boolean,val enabled:Boolean,val clickable:Boolean,val editable:Boolean,val focused:Boolean,val scrollable:Boolean,
        val dismissable:Boolean,val actionClick:Boolean,val postDragRole:PostDragRole?=null)
    private data class Window(val id:Int,val layer:Int,val type:Int,val active:Boolean,val focused:Boolean,val rect:Rect)
    private data class Tree(val windowId:Int,val rootBounds:Rect,val nodes:List<Node>,val windows:List<Window>)
    private data class UiTimer(val remaining:Long,val rowRemaining:Long?,val measured:Long,val status:String,
        val pinBounds:Rect,val rowBounds:Rect?,val listBounds:Rect)
    private class ActiveRootUnavailable(val present:Boolean,val appPackage:Boolean,val expectedWindowMatches:Boolean):
        IllegalStateException("Actual app accessibility window not active")
    private enum class RevealReadiness { SCOPE_LOST, ACTIVITY_NOT_READY, ACTIVE_ROOT_NOT_READY, APP_WINDOW_NOT_READY, GEOMETRY_CHANGED, ROW_SETTLING, ROW_REACHED, ROW_EDGE_UNKNOWN, CONTROL_CONTEXT_NOT_READY, NO_SAFE_LANE, SWIPE_CANDIDATE,
        ACCESSIBILITY_CANDIDATE, ACCESSIBILITY_RESULT, ACCESSIBILITY_MOVED, ACCESSIBILITY_UNVERIFIED }
    private enum class RowEdge { INTERIOR, TOP, BOTTOM, UNKNOWN }
    // Only the compact physical REMOVE_LAST/ADD_SET derived fallback admits
    // this extra actual native-window snapshot. No nominal display geometry.
    private data class PhysicalGapWindow(val window:AndroidWindow,val decor:android.view.View,val token:android.os.IBinder,
        val insetSources:List<androidx.core.graphics.Insets>,val bounds:Rect,val ownerGenerationMatch:Boolean) {
        fun sourceArrays()=insetSources.map{intArrayOf(it.left,it.top,it.right,it.bottom)}.toTypedArray()
        fun same(other:PhysicalGapWindow?)=other!=null &&
            PhysicalGapAdmission.sameNative(window,decor,token,other.window,other.decor,other.token) &&
            insetSources==other.insetSources && bounds==other.bounds &&
            ownerGenerationMatch && other.ownerGenerationMatch
    }
    private data class RevealContext(val sameOwner:Boolean,val sameCapture:Boolean,val session:Boolean,val lifecycle:Lifecycle.State,
        val focused:Boolean,val decorReady:Boolean,val decorBounds:Rect,val gestureInsets:androidx.core.graphics.Insets?,
        val sameGeneration:Boolean=true,val imeClear:Boolean=true,val physicalGapWindow:PhysicalGapWindow?=null,val correctionReady:Boolean=true) {
        val resumed get()=lifecycle==Lifecycle.State.RESUMED
        val scoped get()=sameOwner && sameCapture && session && sameGeneration && correctionReady
        val ready get()=scoped && resumed && focused && decorReady && imeClear
    }
    private data class SwipeLane(val x:Int,val upper:Int,val lower:Int) {
        val path get()=Rect(x-1,upper,x+2,lower+1)
    }
    private var observeHomeRoot=false
    private var homeRootReceipt:JsonObject?=null
    private var observeFieldRoot=false
    private var fieldRootReceipt:JsonObject?=null
    private data class FieldTapTarget(val windowId:Int,val path:List<Int>,val rect:Rect,val shape:JsonObject)
    private enum class LocalWorkoutField(val literal:String) {
        THIRD_LOAD("Ejercicio 1, Serie 3, Carga kg"),THIRD_REPS("Ejercicio 1, Serie 3, Repeticiones");
        fun exact(n:Node)=n.desc==literal || n.text==literal
    }
    private val thirdLoadLiteral=LocalWorkoutField.THIRD_LOAD.literal
    private data class FocusedWorkoutField(val key:LocalWorkoutField,val windowId:Int,val parent:Node,val label:Node) {
        val direct get()=parent.path==label.path
        fun identity()=StableButton(windowId,label.path,Rect(label.rect),parent.path,Rect(parent.rect))
    }
    private data class VerifiedWorkoutInput(val key:LocalWorkoutField,val pre:FieldTapTarget,val proof:JsonObject,
        val invalidAfter:LocalInvalidAfterInput?=null,val typedOrigin:LocalOrdinaryTypedOrigin?=null)
    private fun <T> onMain(block:(MainActivity,GymViewModel)->T):T {
        var result:Result<T>?=null
        activityRule.scenario.onActivity{a->result=runCatching{block(a,ViewModelProvider(a)[GymViewModel::class.java])}}
        return checkNotNull(result).getOrThrow()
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
    // No non-app content is traversed, collected or exported. When an IME
    // owns the active window, inspect only the unique actual app window below
    // it; do not inspect keyboard text. All screenshots are same-owned workout.
    // UiAutomation answers from a client-side cache that waits for an event to
    // forget old nodes. A list that had already grown back under a closed
    // keyboard was still read at its old size a second later. Every reading
    // starts from the app's present state instead; nothing is accepted sooner.
    private fun forgetCachedNodes(){if(android.os.Build.VERSION.SDK_INT>=34)automation.clearCache()}
    private fun appRoot(imeAllowed:Boolean,expectedWindow:Int?=null):AccessibilityNodeInfo {
        forgetCachedNodes()
        val active=automation.rootInActiveWindow
        val matches=active?.packageName?.toString()==app.packageName
        val windowMatches=active!=null && (expectedWindow==null || active.windowId==expectedWindow)
        if(observeHomeRoot){
            val rect=if(matches)Rect().also{r->active?.getBoundsInScreen(r)} else null
            // No traversal or strings from a non-app active window.
            homeRootReceipt=obj("activeRootPresent" to JsonPrimitive(active!=null),"activeRootIsApp" to JsonPrimitive(matches),
                "activeAppRootBounds" to (rect?.let(::bounds)?:JsonNull),
                "activeAppRootVisible" to JsonPrimitive(matches && active?.isVisibleToUser==true))
        }
        if(observeFieldRoot)fieldRootReceipt=obj(
            "activeRootPresent" to JsonPrimitive(active!=null),"activeRootIsApp" to JsonPrimitive(matches),
            "activeExpectedWindowMatches" to JsonPrimitive(windowMatches),
            "fallbackRequested" to JsonPrimitive(!(active!=null && matches && windowMatches)),
            "expectedApplicationWindows" to JsonNull,"fallbackAppRoots" to JsonNull)
        if(active!=null && matches && windowMatches)return active
        val present=active!=null
        active?.recycle()
        if(!imeAllowed)throw ActiveRootUnavailable(present,matches,windowMatches)
        val roots=mutableListOf<AccessibilityNodeInfo>()
        var expectedApplicationWindows=0
        for(window in automation.windows){
            try {
                if(window.type==AccessibilityWindowInfo.TYPE_APPLICATION && (expectedWindow==null || window.id==expectedWindow)){
                    if(observeFieldRoot)expectedApplicationWindows++
                    val candidate=window.root
                    if(candidate?.packageName?.toString()==app.packageName)roots+=candidate else candidate?.recycle()
                }
            }finally{window.recycle()}
        }
        if(observeFieldRoot)fieldRootReceipt=fieldRootReceipt?.with(
            "expectedApplicationWindows" to JsonPrimitive(expectedApplicationWindows),
            "fallbackAppRoots" to JsonPrimitive(roots.size))
        if(roots.size!=1){roots.forEach{it.recycle()};error("Unique visible app window under IME required")}
        return roots.single()
    }
    private fun tree(imeAllowed:Boolean=false,expectedWindow:Int?=null,postDragRoles:Boolean=false):Tree {
        val root=appRoot(imeAllowed,expectedWindow);val nodes=mutableListOf<Node>()
        val rootRect=Rect();root.getBoundsInScreen(rootRect);val windowId=root.windowId
        fun walk(n:AccessibilityNodeInfo,path:List<Int>){
            check(path.size<=40 && nodes.size<2048){"Actual app accessibility tree exceeds bound"}
            val pkg=n.packageName?.toString()
            if(pkg!=null && pkg!=app.packageName)return
            val r=Rect();n.getBoundsInScreen(r)
            nodes+=Node(path,n.text?.toString(),n.contentDescription?.toString(),n.hintText?.toString(),r,n.isVisibleToUser,n.isEnabled,n.isClickable,n.isEditable,n.isFocused,n.isScrollable,
                n.isDismissable || n.actionList.any{it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id},
                n.actionList.any{it.id==AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.id},
                if(postDragRoles)PostDragRole(n.className?.toString(),n.isLongClickable,n.actionList.map{it.id}.sorted(),n.childCount,n.isAccessibilityFocused,n.isFocusable)else null)
            for(i in 0 until n.childCount)n.getChild(i)?.let{child->try{walk(child,path+i)}finally{child.recycle()}}
        }
        try{walk(root,emptyList())}finally{root.recycle()}
        val windows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r);Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
        return Tree(windowId,rootRect,nodes,windows)
    }
    private fun contained(r:Rect,inRect:Rect)=r.width()>0 && r.height()>0 && inRect.contains(r)
    private fun bounds(r:Rect)=JsonArray(listOf(r.left,r.top,r.right,r.bottom).map{JsonPrimitive(it)})
    private fun anchorTraceJson(snapshot:RestAnchorTraceSnapshot):JsonObject {
        fun num(value:Number?):JsonElement=if(value==null || (value is Float && !value.isFinite()))JsonNull else JsonPrimitive(value)
        fun bool(value:Boolean?):JsonElement=value?.let{JsonPrimitive(it)}?:JsonNull
        fun rect(value:RestAnchorTraceRect?):JsonElement=value?.let{JsonArray(listOf(it.left,it.top,it.right,it.bottom).map(::num))}?:JsonNull
        fun frame(value:RestAnchorTraceFrame?):JsonElement=value?.let{
            obj("row" to rect(it.row),"list" to rect(it.list),"index" to num(it.index),"offset" to num(it.offset))
        }?:JsonNull
        fun window(value:RestAnchorTraceWindow?):JsonElement=value?.let{
            obj("x" to num(it.x),"y" to num(it.y),"width" to num(it.width),"height" to num(it.height),
                "orientation" to num(it.orientation),"densityDpi" to num(it.density),"fontScale" to num(it.fontScale),
                "insets" to JsonArray(listOf(it.insetLeft,it.insetTop,it.insetRight,it.insetBottom).map(::num)))
        }?:JsonNull
        return obj("count" to JsonPrimitive(snapshot.events.size),"omitted" to JsonPrimitive(snapshot.omitted),
            "events" to JsonArray(snapshot.events.map{event->
                obj("point" to str(event.point.name),"reason" to str(event.reason.name),
                    "part" to (event.part?.name?.let(::str)?:JsonNull),"knownList" to rect(event.knownList),
                    "frame" to frame(event.frame),"previousFrame" to frame(event.previousFrame),"window" to window(event.window),
                    "viewportWidth" to num(event.viewportWidth),"viewportHeight" to num(event.viewportHeight),
                    "sameView" to bool(event.sameView),"sameToken" to bool(event.sameToken),"sameEpoch" to bool(event.sameEpoch),
                    "accepted" to bool(event.accepted),"newGeneration" to bool(event.newGeneration),
                    "pinHeight" to num(event.pinHeight),"marginPx" to num(event.marginPx),"minimumTargetPx" to num(event.minimumTargetPx),
                    "requestedPx" to num(event.requestedPx),"consumedPx" to num(event.consumedPx),
                    "samePinGeneration" to bool(event.samePinGeneration),"sameEffectGeneration" to bool(event.sameEffectGeneration))
            }))
    }

    private fun Tree.listNode():Node {
        // The actual scrollable vertical workout list; editable fields and
        // small horizontal controls cannot qualify as its viewport.
        val matches=nodes.filter{it.visible && it.scrollable && !it.editable && it.rect.width()>=rootBounds.width()*.6f && it.rect.height()>=48*density}
        check(matches.size==1){"Unique workout list viewport required"}
        return matches.single()
    }
    private fun Tree.listViewport():Rect=listNode().rect
    private enum class PageScrollAction { FORWARD,BACKWARD,DOWN,UP }
    private data class PageScrollResult(val action:PageScrollAction?,val accepted:Boolean,val terminalReverseOnly:Boolean?=null)
    private data class AddSetTerminalMarkers(val save:StableButton,val discardPath:List<Int>,val discardRect:Rect)
    /** A genuine platform accessibility page action, only on the exact
     * already-resolved list. No semantic click, target positioning, test
     * ScrollBy or indirect input. The caller rechecks the actual app tree
     * and current scope before/after this one action. */
    private fun performActualListPage(t:Tree,target:Node,forward:Boolean,terminalReverse:Boolean=false,finalGuard:()->Boolean):PageScrollResult {
        val root=appRoot(false,t.windowId);val chain=mutableListOf(root)
        try {
            val rootRect=Rect();root.getBoundsInScreen(rootRect)
            check(root.windowId==t.windowId && root.packageName?.toString()==app.packageName && rootRect==t.rootBounds)
            for(index in target.path){
                val child=checkNotNull(chain.last().getChild(index))
                chain+=child
                check(child.packageName?.toString()==app.packageName && child.windowId==t.windowId)
            }
            val node=chain.last();val rect=Rect();node.getBoundsInScreen(rect)
            check(rect==target.rect && node.isVisibleToUser && node.isEnabled && node.isScrollable && !node.isEditable &&
                node.packageName?.toString()==app.packageName && node.windowId==t.windowId)
            val supported=node.actionList.map{it.id}
            val terminalReverseOnly=if(terminalReverse){
                check(!forward)
                val backward=AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD.id in supported ||
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id in supported
                val onward=AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id in supported ||
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id in supported
                backward && !onward
            }else null
            if(terminalReverseOnly==false)return PageScrollResult(null,false,false)
            val candidates=if(forward)listOf(PageScrollAction.FORWARD to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id,
                PageScrollAction.DOWN to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id)
            else listOf(PageScrollAction.BACKWARD to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD.id,
                PageScrollAction.UP to AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id)
            val action=candidates.firstOrNull{it.second in supported}?:return PageScrollResult(null,false,terminalReverseOnly)
            check(finalGuard()){"Actual local accessibility list scope or budget changed"}
            return PageScrollResult(action.first,node.performAction(action.second),terminalReverseOnly)
        }finally{chain.asReversed().forEach{it.recycle()}}
    }
    // TalkBack's own "show on screen": the list moves only as much as the
    // partly hidden field needs. Same fresh path and ownership checks as a page.
    private fun performShowOnScreen(t:Tree,target:Node):Boolean {
        val root=appRoot(false,t.windowId);val chain=mutableListOf(root)
        try {
            for(index in target.path)chain+=checkNotNull(chain.last().getChild(index))
            val node=chain.last();val rect=Rect();node.getBoundsInScreen(rect)
            check(rect==target.rect && node.isEditable && node.isEnabled && node.packageName?.toString()==app.packageName && node.windowId==t.windowId)
            return node.performAction(android.R.id.accessibilityActionShowOnScreen)
        }finally{chain.asReversed().forEach{it.recycle()}}
    }
    // A focused text field may publish its label on one passive child covering
    // the same bounds instead of on the editable itself. Both name one field.
    private fun Tree.ordinaryField(name:(Node)->Boolean):Node?=nodes.filter{f->f.visible && f.enabled && f.editable && (name(f) ||
        nodes.count{c->c.visible && !c.editable && !c.clickable && !c.actionClick && !c.scrollable &&
            c.path.size==f.path.size+1 && c.path.dropLast(1)==f.path && c.rect==f.rect && name(c)}==1)}.singleOrNull()
    private data class PhysicalTerminalTree(val tree:Tree,val root:AccessibilityNodeInfo,val list:AccessibilityNodeInfo,val listNode:Node){
        fun sameList(other:PhysicalTerminalTree):Boolean=root==other.root && list==other.list &&
            tree.windowId==other.tree.windowId && tree.rootBounds==other.tree.rootBounds &&
            listNode.path==other.listNode.path && listNode.rect==other.listNode.rect
        fun held():PhysicalTerminalTree{
            val heldRoot=AccessibilityNodeInfo.obtain(root)
            try{return PhysicalTerminalTree(tree,heldRoot,AccessibilityNodeInfo.obtain(list),listNode)}
            catch(e:Throwable){heldRoot.recycle();throw e}
        }
        fun recycle(){list.recycle();root.recycle()}
        fun reverseOnly():Boolean{
            val target=listNode;val supported=target.postDragRole?.actions?:return false
            val backward=AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD.id in supported ||
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id in supported
            val onward=AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id in supported ||
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id in supported
            return target.enabled && target.visible && target.scrollable && !target.editable && backward && !onward
        }
    }
    // Only the two existing physical post-removal +Serie snapshots use
    // this complete owned reciprocal read. Unlike the generic diagnostic
    // tree, a null child or ambiguous/foreign actual source is fatal.
    // No action/scroll, hidden identity or extra deadline is introduced.
    private fun physicalTerminalTree(deadline:Long):PhysicalTerminalTree{
        val root=appRoot(false);val window=root.windowId
        val seen=linkedMapOf<AccessibilityNodeInfo,Node>()
        try{
            refreshedDragNode(root,window,deadline)
            val rootRect=Rect();root.getBoundsInScreen(rootRect)
            fun walk(n:AccessibilityNodeInfo,path:List<Int>,parent:AccessibilityNodeInfo?){
                check(SystemClock.elapsedRealtime()<deadline && path.size<=40 && seen.size<2048)
                refreshedDragNode(n,window,deadline)
                if(parent!=null){
                    val back=checkNotNull(n.parent)
                    try{check(ownedDragNode(back,window) && back==parent)}finally{back.recycle()}
                }
                val held=AccessibilityNodeInfo.obtain(n)
                if(held in seen){held.recycle();error("Duplicate actual terminal tree source")}
                val node=try{dragNode(n,path)}catch(e:Throwable){held.recycle();throw e}
                seen[held]=node
                val count=n.childCount;check(count in 0..2048 && node.postDragRole?.childCount==count)
                for(i in 0 until count){
                    val child=checkNotNull(n.getChild(i))
                    try{walk(child,path+i,n)}finally{child.recycle()}
                }
            }
            walk(root,emptyList(),null)
            val windows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
            val t=Tree(window,rootRect,seen.values.toList(),windows)
            val listNode=t.listNode();val listSource=seen.entries.single{it.value==listNode}.key
            check(seen.entries.single{it.value.path.isEmpty()}.key==root &&
                t.nodes.single{it.path.isEmpty()}.rect==rootRect &&
                contained(listNode.rect,rootRect) && windows.size<=64 && windows.map{it.id}.distinct().size==windows.size &&
                windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD} &&
                SystemClock.elapsedRealtime()<deadline)
            val heldRoot=AccessibilityNodeInfo.obtain(root)
            try{return PhysicalTerminalTree(t,heldRoot,AccessibilityNodeInfo.obtain(listSource),listNode)}
            catch(e:Throwable){heldRoot.recycle();throw e}
        }finally{seen.keys.forEach{it.recycle()};root.recycle()}
    }
    private enum class KnownButton(val literal:String) {
        REST_OPTIONS("Opciones de descanso"),CHANGE_DEFAULT("Cambiar predeterminado"),
        CHANGE_DURATION("Cambiar duración de este descanso"),REMOVE_LAST("Quitar última"),
        ADD_SET("+ Serie"),SAVE_WORKOUT("Guardar entrenamiento"),SAVE_DEFAULT("Guardar predeterminado"),
        RESTART("Reiniciar"),SYNC("Sincronizar"),CANCEL_REST("Cancelar descanso")
    }
    // Only source-audited actual buttons (not generic predicates or editable
    // inputs) can resolve a literal label to its immediate action parent.
    private data class ExactButton(val named:KnownButton?=null,val set:Int?=null):(Node)->Boolean {
        init{require((named==null)!=(set==null));require(set==null || set in 0..2)}
        override fun invoke(n:Node):Boolean {
            if(set!=null)return n.desc=="Ejercicio 1, Serie "+(set+1)+", Control descanso"
            val literal=checkNotNull(named).literal
            return n.text==literal || n.desc==literal
        }
    }
    private fun Tree.action(predicate:(Node)->Boolean):Node? {
        if(predicate is ExactButton)return exactButtonControl(predicate)?.action
        // Existing generic/field selector stays unchanged.
        val matches=nodes.filter{it.visible && it.enabled && (it.clickable||it.editable) && predicate(it)}
        check(matches.size<=1){"Ambiguous actual control"}
        return matches.singleOrNull()
    }
    private data class ResolvedButton(val label:Node,val action:Node)
    private data class StableButton(val windowId:Int,val labelPath:List<Int>,val labelRect:Rect,val actionPath:List<Int>,val actionRect:Rect)
    private fun stableButton(t:Tree,b:ResolvedButton)=StableButton(t.windowId,b.label.path,Rect(b.label.rect),b.action.path,Rect(b.action.rect))
    private data class RowRevealObservation(val button:StableButton,val list:Rect,val edge:RowEdge)
    private data class TapArm(val expected:Rect,val elapsed:Long,val uptime:Long)
    /** Test-only observer of actual Activity input delivery. The original
     * Window.Callback receives each event exactly once and its answer is
     * returned unchanged. This does not assert the Compose onClick callback. */
    private class FirstTapObserver(private val original:AndroidWindow.Callback):AndroidWindow.Callback by original {
        @Volatile var arm:TapArm?=null
        private val events=mutableListOf<JsonObject>()
        override fun dispatchTouchEvent(event:MotionEvent):Boolean {
            val observed=arm
            val detail=if(observed==null)null else runCatching {
                val kind=when(event.actionMasked){
                    MotionEvent.ACTION_DOWN->"DOWN"
                    MotionEvent.ACTION_UP->"UP"
                    MotionEvent.ACTION_CANCEL->"CANCEL"
                    else->null
                }
                if(kind==null)null else {
                    val x=event.rawX;val y=event.rawY
                    obj("kind" to str(kind),"pointerCount" to JsonPrimitive(event.pointerCount),
                        "x" to (if(x.isFinite())JsonPrimitive(x)else JsonNull),
                        "y" to (if(y.isFinite())JsonPrimitive(y)else JsonNull),
                        "insideExpected" to JsonPrimitive(x.isFinite() && y.isFinite() && observed.expected.contains(x.toInt(),y.toInt())),
                        "eventFromArmUptimeMs" to JsonPrimitive(event.eventTime-observed.uptime),
                        "deliveryFromArmElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-observed.elapsed))
                }
            }.getOrNull()
            val handled=original.dispatchTouchEvent(event)
            if(detail!=null)runCatching{synchronized(events){if(events.size<8)events+=detail.with("originalHandled" to JsonPrimitive(handled))}}
            return handled
        }
        fun receipt()=synchronized(events){JsonArray(events.toList())}
    }
    private data class ShortDragPoint(val x:Float,val y:Float,val fromArmMs:Long)
    private data class ShortDragEvent(val action:Int,val pointers:Int,val pointerId:Int,val downFromArmMs:Long,
        val current:ShortDragPoint,val historySize:Int,val history:List<ShortDragPoint>,val handled:Boolean)
    private data class ShortDragSample(val event:ShortDragEvent,val point:ShortDragPoint,val historical:Boolean)
    private data class ShortDragArm(val uptime:Long)
    // Passive actual Activity delivery receipt. The original callback is
    // invoked exactly once unchanged for every event. All batched MOVE
    // samples are copied in order using the actual local-to-raw offset.
    private class ShortDragObserver(private val original:AndroidWindow.Callback):AndroidWindow.Callback by original {
        @Volatile var arm:ShortDragArm?=null
        private val events=mutableListOf<ShortDragEvent>()
        private var captureFailed=false;private var overflow=false;private var sampleCount=0
        override fun dispatchTouchEvent(event:MotionEvent):Boolean {
            val active=arm
            val captured:ShortDragEvent?=if(active==null)null else try{
                val count=event.historySize
                if(count !in 0..128){synchronized(events){overflow=true};null}
                else{
                    val x=event.rawX;val y=event.rawY
                    val dx=x-event.getX(0);val dy=y-event.getY(0)
                    check(dx.isFinite() && dy.isFinite())
                    val history=(0 until count).map{i->ShortDragPoint(
                        event.getHistoricalX(0,i)+dx,event.getHistoricalY(0,i)+dy,event.getHistoricalEventTime(i)-active.uptime)}
                    ShortDragEvent(event.actionMasked,event.pointerCount,event.getPointerId(0),event.downTime-active.uptime,
                        ShortDragPoint(x,y,event.eventTime-active.uptime),count,history,false)
                }
            }catch(_:Throwable){synchronized(events){captureFailed=true};null}
            val handled=original.dispatchTouchEvent(event)
            if(captured!=null)synchronized(events){
                if(events.size>=128 || sampleCount+captured.history.size+1>256)overflow=true else {
                    events+=captured.copy(handled=handled);sampleCount+=captured.history.size+1
                }
            }
            return handled
        }
        data class Readback(val events:List<ShortDragEvent>,val captureFailed:Boolean,val overflow:Boolean,val sampleCount:Int)
        fun readback()=synchronized(events){Readback(events.toList(),captureFailed,overflow,sampleCount)}
    }
    private data class ShortDragBinding(val window:AndroidWindow,val original:AndroidWindow.Callback,val observer:ShortDragObserver)
    private data class TapBinding(val window:AndroidWindow,val original:AndroidWindow.Callback,val observer:FirstTapObserver)
    private fun Tree.exactButtonControl(predicate:ExactButton):ResolvedButton? = resolveExactButtonControl(predicate)
    // Scoped modal Cancel uses the same literal, same-node/immediate-parent
    // resolver without adding it to the ordinary workout navigation markers.
    private fun Tree.exactModalCancelControl():ResolvedButton? =
        resolveExactButtonControl{it.text=="Cancelar" || it.desc=="Cancelar"}
    private fun Tree.resolveExactButtonControl(predicate:(Node)->Boolean):ResolvedButton? {
        val labels=nodes.filter{it.visible && it.enabled && predicate(it)}
        check(labels.size<=1){"Ambiguous literal actual button"}
        val label=labels.singleOrNull() ?: return null
        fun button(n:Node)=n.visible && n.enabled && n.clickable && n.actionClick && !n.editable && !n.scrollable
        val action=if(button(label))label else {
            if(label.clickable || label.actionClick || label.editable || label.scrollable || label.path.isEmpty())return null
            val parent=nodes.singleOrNull{it.path==label.path.dropLast(1)} ?: return null
            // API36 actual row label and its action have identical full
            // bounds. Equality is legitimate for this unique immediate
            // parent, never a reason to search a higher ancestor.
            if(!button(parent) || !contained(label.rect,parent.rect))return null
            parent
        }
        if(!contained(action.rect,rootBounds) || !contained(label.rect,action.rect))return null
        if(nodes.any{it.path.size>action.path.size && it.path.take(action.path.size)==action.path &&
                it.visible && it.enabled && (it.clickable || it.actionClick || it.editable || it.scrollable)})return null
        return ResolvedButton(label,action)
    }
    private fun Tree.homeResumeControl():ResolvedButton? {
        // The actual Compose Home button on API36 exposes one literal text
        // leaf and its immediate clickable parent. Never climb the scroll
        // container or infer an action from a label substring or coordinate.
        val labels=nodes.filter{it.visible && it.enabled && (it.text=="Continuar entrenamiento" || it.desc=="Continuar entrenamiento")}
        check(labels.size<=1){"Ambiguous Home Resume label"}
        val label=labels.singleOrNull() ?: return null
        fun button(n:Node)=n.visible && n.enabled && n.clickable && n.actionClick && !n.editable && !n.scrollable
        val action=if(button(label))label else {
            if(label.clickable || label.actionClick || label.editable || label.scrollable || label.path.isEmpty())return null
            val parent=nodes.singleOrNull{it.path==label.path.dropLast(1)} ?: return null
            if(!button(parent) || !contained(label.rect,parent.rect) || label.rect==parent.rect)return null
            parent
        }
        if(!contained(action.rect,rootBounds) || !contained(label.rect,action.rect))return null
        // A nested independent action makes a center tap ambiguous.
        if(nodes.any{it.path.size>action.path.size && it.path.take(action.path.size)==action.path &&
                it.visible && it.enabled && (it.clickable || it.actionClick || it.editable || it.scrollable)})return null
        return ResolvedButton(label,action)
    }
    private enum class ControlReadiness { CLICK_READY, LIST_REVEAL }
    private fun controlFailureShape(t:Tree?,predicate:(Node)->Boolean,kind:ControlReadiness):JsonObject {
        // Only the last tree already observed by the original gate. No new
        // request, timing, selector fallback, or label/account export.
        val all=t?.nodes.orEmpty();val matched=all.filter(predicate)
        fun flags(n:Node)=obj("depth" to JsonPrimitive(n.path.size),"rect" to bounds(n.rect),
            "visible" to JsonPrimitive(n.visible),"enabled" to JsonPrimitive(n.enabled),"clickable" to JsonPrimitive(n.clickable),
            "actionClick" to JsonPrimitive(n.actionClick),"editable" to JsonPrimitive(n.editable),"scrollable" to JsonPrimitive(n.scrollable))
        val candidates=matched.take(8).map{n->
            val ancestors=all.filter{it.path.size<n.path.size && n.path.take(it.path.size)==it.path}.sortedByDescending{it.path.size}.take(6)
            flags(n).with("ancestors" to JsonArray(ancestors.map{a->flags(a).with("containsLabelBounds" to JsonPrimitive(contained(n.rect,a.rect)))}))
        }
        val window=t?.let{snap->snap.windows.singleOrNull{it.id==snap.windowId}}
        return obj("kind" to str(kind.name),"treeAvailable" to JsonPrimitive(t!=null),
            "nodeCount" to JsonPrimitive(all.size),"rootBounds" to (t?.rootBounds?.let(::bounds)?:JsonNull),
            "sameNodeActionCount" to JsonPrimitive(matched.count{it.visible && it.enabled && (it.clickable || it.editable)}),
            "exactPredicateMatches" to JsonPrimitive(matched.size),"candidates" to JsonArray(candidates),
            "listViewportCandidates" to JsonPrimitive(if(t==null)0 else all.count{it.visible && it.scrollable && !it.editable && it.rect.width()>=t.rootBounds.width()*.6f && it.rect.height()>=48*density}),
            "rootWindow" to (window?.let{obj("type" to JsonPrimitive(it.type),"layer" to JsonPrimitive(it.layer),
                "active" to JsonPrimitive(it.active),"focused" to JsonPrimitive(it.focused),"rect" to bounds(it.rect))}?:JsonNull))
    }
    private fun homeReadinessShape(t:Tree?,category:String):JsonObject {
        val target="Continuar entrenamiento"
        val spaces=Regex("\\s+")
        fun exact(s:String?)=s==target
        fun normalized(s:String?)=s?.trim()?.replace(spaces," ")==target
        fun contains(s:String?)=s?.contains(target)==true
        fun matched(n:Node)=listOf(n.text,n.desc,n.hint).any{exact(it)||normalized(it)||contains(it)}
        fun flags(n:Node)=obj("depth" to JsonPrimitive(n.path.size),"rect" to bounds(n.rect),"visible" to JsonPrimitive(n.visible),
            "enabled" to JsonPrimitive(n.enabled),"clickable" to JsonPrimitive(n.clickable),"editable" to JsonPrimitive(n.editable),
            "actionClick" to JsonPrimitive(n.actionClick),"scrollable" to JsonPrimitive(n.scrollable))
        val all=t?.nodes.orEmpty();val matches=all.filter(::matched)
        val candidates=matches.take(8).map{n->
            val ancestors=all.filter{a->a.path.size<n.path.size && n.path.take(a.path.size)==a.path}.sortedByDescending{it.path.size}.take(6)
            flags(n).with("exactText" to JsonPrimitive(exact(n.text)),"exactDescription" to JsonPrimitive(exact(n.desc)),"exactHint" to JsonPrimitive(exact(n.hint)),
                "normalizedText" to JsonPrimitive(normalized(n.text)),"normalizedDescription" to JsonPrimitive(normalized(n.desc)),"normalizedHint" to JsonPrimitive(normalized(n.hint)),
                "containsText" to JsonPrimitive(contains(n.text)),"containsDescription" to JsonPrimitive(contains(n.desc)),"containsHint" to JsonPrimitive(contains(n.hint)),
                "ancestors" to JsonArray(ancestors.map{a->flags(a).with("containsLabelBounds" to JsonPrimitive(contained(n.rect,a.rect)))}))
        }
        val window=t?.let{snapshot->snapshot.windows.singleOrNull{it.id==snapshot.windowId}}
        val listCandidates=if(t==null)0 else all.count{it.visible && it.scrollable && !it.editable && it.rect.width()>=t.rootBounds.width()*.6f && it.rect.height()>=48*density}
        return obj("category" to str(category),"root" to (homeRootReceipt?:JsonNull),"treeAvailable" to JsonPrimitive(t!=null),
            "nodeCount" to JsonPrimitive(all.size),"rootBounds" to (t?.rootBounds?.let(::bounds)?:JsonNull),
            "rootWindow" to (window?.let{obj("type" to JsonPrimitive(it.type),"layer" to JsonPrimitive(it.layer),"active" to JsonPrimitive(it.active),
                "focused" to JsonPrimitive(it.focused),"rect" to bounds(it.rect))}?:JsonNull),
            "listViewportCandidates" to JsonPrimitive(listCandidates),
            "exactTargetCount" to JsonPrimitive(all.count{exact(it.text)||exact(it.desc)||exact(it.hint)}),
            "sameNodeActionCount" to JsonPrimitive(all.count{it.visible&&it.enabled&&(it.clickable||it.editable)&&(it.text==target||it.desc==target)}),
            "matchedLabelCount" to JsonPrimitive(matches.size),"knownLabelCandidates" to JsonArray(candidates),
            "alternativeStartPresent" to JsonPrimitive(all.any{it.text=="Empezar entrenamiento"||it.desc=="Empezar entrenamiento"}),
            "englishResumePresent" to JsonPrimitive(all.any{it.text=="Resume workout"||it.desc=="Resume workout"}))
    }
    private fun rowReadinessShape(t:Tree?,set:Int):JsonObject {
        check(set in 0..2)
        val expected="Ejercicio 1, Serie "+(set+1)+", Control descanso"
        val series="Serie "+(set+1)
        val spaces=Regex("\\s+")
        fun exact(value:String?)=value==expected
        fun normalized(value:String?)=value?.trim()?.replace(spaces," ")==expected
        fun contains(value:String?)=value?.contains(expected)==true
        fun hasSeries(value:String?)=value?.contains(series)==true
        fun hasVerb(value:String?)=value?.let{v->listOf("Control descanso","Iniciar descanso","Pausar","Reanudar","Finalizar").any{v.contains(it)}}==true
        fun matched(n:Node)=listOf(n.text,n.desc,n.hint).any{exact(it)||normalized(it)||contains(it)||hasSeries(it)||hasVerb(it)}
        fun flags(n:Node)=obj("depth" to JsonPrimitive(n.path.size),"rect" to bounds(n.rect),
            "visible" to JsonPrimitive(n.visible),"enabled" to JsonPrimitive(n.enabled),"clickable" to JsonPrimitive(n.clickable),
            "actionClick" to JsonPrimitive(n.actionClick),"editable" to JsonPrimitive(n.editable),"scrollable" to JsonPrimitive(n.scrollable))
        val all=t?.nodes.orEmpty();val matches=all.filter(::matched)
        val candidates=matches.take(8).map{n->
            val ancestors=all.filter{it.path.size<n.path.size && n.path.take(it.path.size)==it.path}.sortedByDescending{it.path.size}.take(6)
            flags(n).with("exactText" to JsonPrimitive(exact(n.text)),"exactDescription" to JsonPrimitive(exact(n.desc)),
                "exactHint" to JsonPrimitive(exact(n.hint)),"normalizedText" to JsonPrimitive(normalized(n.text)),
                "normalizedDescription" to JsonPrimitive(normalized(n.desc)),"normalizedHint" to JsonPrimitive(normalized(n.hint)),
                "containsText" to JsonPrimitive(contains(n.text)),"containsDescription" to JsonPrimitive(contains(n.desc)),
                "containsHint" to JsonPrimitive(contains(n.hint)),"knownSeries" to JsonPrimitive(listOf(n.text,n.desc,n.hint).any(::hasSeries)),
                "knownRestVerb" to JsonPrimitive(listOf(n.text,n.desc,n.hint).any(::hasVerb)),
                "ancestors" to JsonArray(ancestors.map{a->flags(a).with("containsLabelBounds" to JsonPrimitive(contained(n.rect,a.rect)))}))
        }
        return obj("set" to JsonPrimitive(set),"exactDescriptionCount" to JsonPrimitive(all.count{exact(it.desc)}),
            "matchedContextCount" to JsonPrimitive(matches.size),"candidates" to JsonArray(candidates))
    }
    // Diagnostic only for the first exact third-series load tap in the
    // explicitly selected local alternate. Never acts on these observations.
    private fun thirdLoadNodeShape(n:Node,tap:FieldTapTarget?):JsonObject {
        fun exact(v:String?)=v==thirdLoadLiteral
        fun containsExact(v:String?)=v?.contains(thirdLoadLiteral)==true
        return obj("depth" to JsonPrimitive(n.path.size),"rect" to bounds(n.rect),
            "visible" to JsonPrimitive(n.visible),"enabled" to JsonPrimitive(n.enabled),
            "editable" to JsonPrimitive(n.editable),"focused" to JsonPrimitive(n.focused),
            "clickable" to JsonPrimitive(n.clickable),"actionClick" to JsonPrimitive(n.actionClick),
            "scrollable" to JsonPrimitive(n.scrollable),
            "exactText" to JsonPrimitive(exact(n.text)),"exactDescription" to JsonPrimitive(exact(n.desc)),
            "exactHint" to JsonPrimitive(exact(n.hint)),
            "containsLiteralText" to JsonPrimitive(containsExact(n.text)),
            "containsLiteralDescription" to JsonPrimitive(containsExact(n.desc)),
            "containsLiteralHint" to JsonPrimitive(containsExact(n.hint)),
            "samePreTapPath" to JsonPrimitive(tap!=null && n.path==tap.path),
            "samePreTapBounds" to JsonPrimitive(tap!=null && n.rect==tap.rect))
    }
    private fun thirdLoadFocusShape(t:Tree?,expectedWindow:Int,tap:FieldTapTarget?,category:String):JsonObject {
        val all=t?.nodes.orEmpty()
        fun exact(n:Node)=n.text==thirdLoadLiteral || n.desc==thirdLoadLiteral
        fun related(n:Node)=listOf(n.text,n.desc,n.hint).any{it?.contains(thirdLoadLiteral)==true}
        val matched=all.filter{related(it) || it.visible && it.editable && it.focused || tap!=null && it.path==tap.path}
        val candidates=matched.sortedByDescending{it.visible && it.editable && it.focused}.take(6).map{n->
            val ancestors=all.filter{it.path.size<n.path.size && n.path.take(it.path.size)==it.path}
                .sortedByDescending{it.path.size}.take(6)
            thirdLoadNodeShape(n,tap).with("ancestors" to JsonArray(ancestors.map{a->
                thirdLoadNodeShape(a,tap).with("containsNodeBounds" to JsonPrimitive(contained(n.rect,a.rect)))
            }))
        }
        val window=t?.windows?.singleOrNull{it.id==expectedWindow}
        val ime=t?.windows.orEmpty().filter{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
        return obj("category" to str(category),"root" to (fieldRootReceipt?:JsonNull),
            "treeAvailable" to JsonPrimitive(t!=null),"expectedTreeWindow" to JsonPrimitive(t?.windowId==expectedWindow),
            "preTapWindowMatches" to JsonPrimitive(tap!=null && t?.windowId==tap.windowId),
            "rootBounds" to (t?.rootBounds?.let(::bounds)?:JsonNull),"nodeCount" to JsonPrimitive(all.size),
            "expectedAppWindow" to (window?.let{obj("application" to JsonPrimitive(it.type==AccessibilityWindowInfo.TYPE_APPLICATION),
                "active" to JsonPrimitive(it.active),"focused" to JsonPrimitive(it.focused),"rect" to bounds(it.rect))}?:JsonNull),
            "imeWindowCount" to JsonPrimitive(ime.size),"imeWindows" to JsonArray(ime.take(4).map{w->
                obj("rect" to bounds(w.rect),"active" to JsonPrimitive(w.active),"focused" to JsonPrimitive(w.focused))}),
            "predicateMatchCount" to JsonPrimitive(all.count(::exact)),
            "visibleEditableMatchCount" to JsonPrimitive(all.count{it.visible && it.editable && exact(it)}),
            "visibleFocusedEditableMatchCount" to JsonPrimitive(all.count{it.visible && it.editable && it.focused && exact(it)}),
            "visibleFocusedEditableCount" to JsonPrimitive(all.count{it.visible && it.editable && it.focused}),
            "relatedCandidateCount" to JsonPrimitive(matched.size),"candidates" to JsonArray(candidates))
    }
    // Observation only: this reuses the already-read generic physical
    // readiness snapshot. It never supplies an editable or an input action.
    private fun physicalThirdLoadFocusShape(t:Tree?,expectedWindow:Int,tap:FieldTapTarget?,category:String,predicateReady:Boolean):JsonObject {
        val all=t?.nodes.orEmpty()
        val exact=all.filter{it.text==thirdLoadLiteral || it.desc==thirdLoadLiteral}
        val focused=all.filter{it.visible && it.editable && it.focused}
        val label=exact.singleOrNull();val field=focused.singleOrNull()
        val relation=when {
            t==null->"UNAVAILABLE"
            label==null || field==null->"AMBIGUOUS"
            label.path==field.path->"DIRECT"
            label.path.size==field.path.size+1 && label.path.dropLast(1)==field.path->"IMMEDIATE_CHILD"
            label.path.size>field.path.size && label.path.take(field.path.size)==field.path->"DESCENDANT"
            else->"DISJOINT"
        }
        val clauses=obj("treeAvailable" to JsonPrimitive(t!=null),
            "expectedTreeWindow" to JsonPrimitive(t?.windowId==expectedWindow),
            "exactLiteralPresent" to JsonPrimitive(exact.isNotEmpty()),
            "visibleExactLiteralPresent" to JsonPrimitive(exact.any{it.visible}),
            "visibleEditableExactLiteralPresent" to JsonPrimitive(exact.any{it.visible && it.editable}),
            "visibleFocusedEditableExactLiteralPresent" to JsonPrimitive(exact.any{it.visible && it.editable && it.focused}))
        val list=runCatching{t?.listNode()}.getOrNull()
        return thirdLoadFocusShape(t,expectedWindow,tap,category).with(
            "predicateReady" to JsonPrimitive(predicateReady),"clauses" to clauses,
            "failedClauses" to JsonArray(clauses.filterValues{it==JsonPrimitive(false)}.keys.map(::str)),
            "listBounds" to (list?.rect?.let(::bounds)?:JsonNull),
            "focusRelation" to str(relation),
            "singleExactAndFocused" to JsonPrimitive(label!=null && field!=null),
            "focusedAndLabelBoundsEqual" to JsonPrimitive(label!=null && field!=null && label.rect==field.rect),
            "labelImmediatePassiveChild" to JsonPrimitive(relation=="IMMEDIATE_CHILD" && label!=null &&
                !label.editable && !label.clickable && !label.actionClick && !label.scrollable && !label.dismissable),
            "focusedSamePreTapPath" to JsonPrimitive(field!=null && tap!=null && field.path==tap.path),
            "focusedSamePreTapBounds" to JsonPrimitive(field!=null && tap!=null && field.rect==tap.rect))
    }
    // Only the explicitly audited local third-set fields use this resolver.
    // Preserve the original exact label before physical input; after focus
    // the platform may expose that same literal on a passive direct child.
    private fun Tree.exactPreWorkoutField(key:LocalWorkoutField,target:Node):Boolean {
        val label=nodes.filter{it.visible && key.exact(it)}.singleOrNull()?:return false
        return label.path==target.path && label.rect==target.rect && label.desc==key.literal &&
            target.visible && target.enabled && target.editable && target.clickable &&
            target.actionClick && !target.scrollable
    }
    // Correction-only, on the same observed role-aware tree. Preserve
    // generic direct action; only a proven same-rect passive literal may
    // nominate the actual immediate parent, never the description action.
    private fun Tree.correctionLoadControl():FocusedWorkoutField? {
        val key=LocalWorkoutField.THIRD_LOAD
        val labels=nodes.filter{it.visible && key.exact(it)}
        val label=labels.singleOrNull()?:return null
        val direct=action{key.exact(it)}
        if(direct!=null)return if(direct==label)FocusedWorkoutField(key,windowId,direct,label)else null
        val parent=nodes.singleOrNull{label.path.isNotEmpty() && it.path==label.path.dropLast(1)}?:return null
        val list=listNode();val own=windows.singleOrNull{it.id==windowId}?:return null
        val root=nodes.singleOrNull{it.path.isEmpty()}?:return null
        val passiveProof=passiveDragActionProof(label,key.literal)
        val role=parent.postDragRole
        val exactPassive=passiveProof["admitted"]==JsonPrimitive(true) &&
            listOf("basePassiveRole","exactDescriptionOnly","fakeDescriptionClass","leaf","uniqueActionIds")
                .all{passiveProof[it]==JsonPrimitive(true)} &&
            passiveProof["unexpectedActionCount"]==JsonPrimitive(0) && passiveProof["inputFocusable"]==JsonPrimitive(false) &&
            passiveProof["inputFocusActionAdvertised"]==JsonPrimitive(false)
        val r=parent.rect
        val full=contained(r,list.rect)
        val partial=contained(r,rootBounds) && r.left>=list.rect.left && r.right<=list.rect.right &&
            Rect.intersects(r,list.rect) && (r.top<list.rect.top)!=(r.bottom>list.rect.bottom)
        val nested=nodes.any{it.path.size>parent.path.size && it.path.take(parent.path.size)==parent.path &&
            (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)}
        val focused=nodes.filter{it.focused}
        val exactOwner=own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
            windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
            windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD} &&
            root.rect==rootBounds && contained(rootBounds,own.rect) && contained(list.rect,rootBounds) &&
            list.enabled && parent.path.size>list.path.size && parent.path.take(list.path.size)==list.path
        val clear=windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,r)} &&
            nodes.none{it.visible && it.dismissable && parent.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,r)}
        val clearParentRole=role!=null && !parent.scrollable && !parent.dismissable && role.actions.none{it in setOf(
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
            android.R.id.accessibilityActionScrollUp,android.R.id.accessibilityActionScrollDown,
            android.R.id.accessibilityActionScrollLeft,android.R.id.accessibilityActionScrollRight,AccessibilityNodeInfo.ACTION_DISMISS)}
        val admitted=LocalKeyboardAdmission.correctionPassiveParent(labels.size,label.visible && label.enabled,
            exactPassive,label.path==parent.path+label.path.last() && label.rect==r,
            parent.visible && parent.enabled && parent.editable && parent.clickable && parent.actionClick &&
                parent.text=="501" && role?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true,
            clearParentRole && !nested,focused.isEmpty() || focused.singleOrNull()==parent,
            exactOwner,contained(r,rootBounds) && (full || partial) && r.width()/density>=48f && r.height()/density>=48f,clear)
        return if(admitted)FocusedWorkoutField(key,windowId,parent,label)else null
    }
    private fun Tree.correctionPreField(target:Node):FocusedWorkoutField?{
        val resolved=correctionLoadControl()?:return null
        if(resolved.parent!=target)return null
        if(resolved.direct)return resolved.takeIf{exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,target)}
        return resolved.takeIf{contained(target.rect,listViewport())}
    }
    private fun Tree.focusedWorkoutField(key:LocalWorkoutField,tap:FieldTapTarget,requireFocus:Boolean=true):FocusedWorkoutField? {
        if(windowId!=tap.windowId)return null
        val label=nodes.filter{it.visible && key.exact(it)}.singleOrNull()?:return null
        val focused=nodes.filter{it.visible && it.editable && it.focused}
        // Read-only after IME disappearance, not an input target: the same
        // precise editable may naturally no longer have input focus.
        val parent=if(requireFocus)focused.singleOrNull()?:return null else
            nodes.singleOrNull{it.visible && it.editable && it.path==tap.path && it.rect==tap.rect}?:return null
        if(focused.any{it.path!=parent.path})return null
        if(label.desc!=key.literal || !label.enabled || parent.path!=tap.path || parent.rect!=tap.rect ||
            !parent.enabled || !parent.clickable || !parent.actionClick || parent.scrollable ||
            label.rect!=parent.rect || !contained(parent.rect,rootBounds))return null
        val list=listNode()
        if(!contained(parent.rect,list.rect) || parent.path.size<=list.path.size ||
            parent.path.take(list.path.size)!=list.path || parent.rect.width()/density<48f || parent.rect.height()/density<48f)return null
        if(label.path!=parent.path && (label.path.size!=parent.path.size+1 ||
            label.path.dropLast(1)!=parent.path || label.editable || label.focused || label.clickable ||
            label.actionClick || label.scrollable || label.dismissable))return null
        if(nodes.any{it.visible && it.path.size>parent.path.size && it.path.take(parent.path.size)==parent.path &&
            (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)})return null
        val window=windows.singleOrNull{it.id==windowId}?:return null
        if(window.type!=AccessibilityWindowInfo.TYPE_APPLICATION || !window.active && !window.focused ||
            windows.any{it.id!=windowId && it.layer>window.layer && Rect.intersects(it.rect,parent.rect)} ||
            nodes.any{it.visible && it.dismissable && parent.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,parent.rect)})return null
        return FocusedWorkoutField(key,windowId,parent,label)
    }
    // The same already-read current tree proves the whole field
    // and pinned active second rest above the actual keyboard.
    // No timer sample/input or scroll is initiated here.
    private fun physicalViewport(t:Tree,field:FocusedWorkoutField,keyboard:Window?):JsonObject{
        val list=t.listViewport();val pin=readTimer(t,1,requireRow=false).pinBounds
        val margin=kotlin.math.ceil(4f*density).toInt()
        check(contained(field.parent.rect,list) && contained(list,t.rootBounds) && field.label.rect==field.parent.rect &&
            field.parent.rect.width()/density>=48f && field.parent.rect.height()/density>=48f &&
            contained(pin,t.rootBounds) && pin.bottom<=list.top && pin.width()>0 && pin.height()>0 &&
            (keyboard==null || keyboard.rect.width()>0 && keyboard.rect.height()>0 &&
                list.bottom+margin<=keyboard.rect.top && field.parent.rect.bottom+margin<=keyboard.rect.top &&
                !Rect.intersects(pin,keyboard.rect)))
        return obj("rootBounds" to bounds(t.rootBounds),"listBounds" to bounds(list),
            "fieldBounds" to bounds(field.parent.rect),"labelBounds" to bounds(field.label.rect),"pinBounds" to bounds(pin),
            "imeBounds" to (keyboard?.rect?.let(::bounds)?:JsonNull),"marginPx" to JsonPrimitive(margin))
    }
    private fun physicalImeVerticalGeometry(original:Rect,current:Rect):Boolean=
        original.width()>0 && original.height()>0 && current.left==original.left && current.right==original.right &&
            current.height()==original.height()
    // The physical numeric path retains actual sources before the sole tap.
    // The app may now scroll the same full field vertically on IME resize.
    // Keep the original strict resolver for all other callers, with the
    // freshly measured rect here only; actual source reproof is mandatory.
    private fun Tree.physicalImeField(key:LocalWorkoutField,tap:FieldTapTarget,requireFocus:Boolean=true):FocusedWorkoutField?{
        if(windowId!=tap.windowId || key !in setOf(LocalWorkoutField.THIRD_LOAD,LocalWorkoutField.THIRD_REPS))return null
        val current=nodes.singleOrNull{it.path==tap.path && it.visible && it.editable}?:return null
        if(!physicalImeVerticalGeometry(tap.rect,current.rect))return null
        return focusedWorkoutField(key,tap.copy(rect=Rect(current.rect)),requireFocus)
    }
    private fun label(value:String):(Node)->Boolean={n->n.desc==value || n.text==value}
    private fun button(value:String):ExactButton=ExactButton(named=KnownButton.entries.single{it.literal==value})
    private fun rowControl(set:Int):ExactButton=ExactButton(set=set)
    private fun parseTime(value:String):Long {
        check(timerPattern.matches(value));val p=value.split(":");return p[0].toLong()*60+p[1].toLong().also{check(it in 0..59)}
    }
    private fun readTimer(t:Tree,set:Int,requireRow:Boolean=true):UiTimer {
        val list=t.listViewport()
        fun above(n:Node)=n.visible && contained(n.rect,t.rootBounds) && n.rect.bottom<=list.top && n.rect.top<list.top
        val pins=t.nodes.filter{above(it) && it.text?.let(timerPattern::matches)==true}
            .distinctBy{it.rect.flattenToString() to it.text}
        check(pins.size==1){"Unique actual pinned clock text above list required"}
        val pin=pins.single()
        val measureRegex=Regex("Medido: ([0-9]{2,8}:[0-9]{2}) · Ej\\. 1, serie "+(set+1))
        val measures=t.nodes.filter{above(it) && it.text?.let(measureRegex::matches)==true}
            .distinctBy{it.rect.flattenToString() to it.text}
        check(measures.size==1){"Unique pinned measured caption for active series required"}
        val measured=parseTime(checkNotNull(measureRegex.matchEntire(checkNotNull(measures.single().text))).groupValues[1])
        val statuses=t.nodes.filter{above(it) && it.text in setOf("Descanso en curso","Descanso en pausa","Descanso cumplido")}.mapNotNull{it.text}.distinct()
        check(statuses.size==1){"Unique actual pinned rest status required"}
        var row:Long?=null;var rowBounds:Rect?=null
        if(requireRow) {
            val n=checkNotNull(t.exactButtonControl(rowControl(set))){"Active series contextual button not visible"}.action
            check(contained(n.rect,list) && n.rect.width()/density>=48f && n.rect.height()/density>=48f)
            val scope=t.nodes.filter{it.visible && it.path.take(n.path.size)==n.path && contained(it.rect,n.rect)}
            val texts=scope.mapNotNull{it.text}
            check(texts.any{it.contains("Restante")}){"Active series remaining label missing"}
            val values=texts.flatMap{value->timerPattern.findAll(value).map{it.value}.toList()}.distinct()
            check(values.size==1){"Unique contextual remaining time in active series required"}
            row=parseTime(values.single());rowBounds=n.rect
        }
        return UiTimer(parseTime(checkNotNull(pin.text)),row,measured,statuses.single(),pin.rect,rowBounds,list)
    }
    private fun timerStructure(t:Tree,set:Int):JsonObject {
        // Failure-only useful topology; export only timer-shaped values and
        // bounds, never arbitrary node strings/descriptions from the tree.
        val rows=t.nodes.filter{it.visible && rowControl(set)(it)}
        val resolved=runCatching{t.exactButtonControl(rowControl(set))}.getOrNull()
        // Diagnostic only: preserve exact label subtree evidence when
        // action proof fails; actual readTimer never uses this fallback.
        val rowRoots=resolved?.let{listOf(it.action)}?:rows
        val viewport=runCatching{t.listViewport()}.getOrNull()
        fun known(n:Node)=obj("bounds" to bounds(n.rect),"times" to JsonArray(
            n.text?.let{timerPattern.findAll(it).take(4).map{m->str(m.value)}.toList()}.orEmpty()),
            "remainingLabel" to JsonPrimitive(n.text?.contains("Restante")==true))
        val rowNodes=t.nodes.filter{n->n.visible && rowRoots.any{r->n.path.take(r.path.size)==r.path && contained(n.rect,r.rect)}}
        val above=t.nodes.filter{n->n.visible && viewport!=null && n.rect.bottom<=viewport.top && n.text?.let(timerPattern::matches)==true}
        return obj("rootBounds" to bounds(t.rootBounds),"listBounds" to (viewport?.let(::bounds)?:JsonNull),
            "visibleExactRowCount" to JsonPrimitive(rows.size),"resolvedRowAction" to JsonPrimitive(resolved!=null),"rowTimerNodes" to JsonArray(rowNodes.filter{it.text?.let{v->timerPattern.containsMatchIn(v)}==true || it.text?.contains("Restante")==true}.take(12).map(::known)),
            "pinnedTimeNodes" to JsonArray(above.take(8).map(::known)))
    }
    private fun imeVisible():Boolean=run{forgetCachedNodes();automation.windows}.map { w->try{
        val r=Rect();w.getBoundsInScreen(r)
        if(w.type!=AccessibilityWindowInfo.TYPE_INPUT_METHOD || r.width()<=0 || r.height()<=0)false
        else w.root?.let{root->try{root.isVisibleToUser}finally{root.recycle()}}==true
    }finally{w.recycle()}}.any{it}
    private fun imeInsets():Boolean=onMain{a,_->ViewCompat.getRootWindowInsets(a.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())==true}
    private data class DefaultModalImeRoot(val view:android.view.View?,val token:android.os.IBinder?,val count:Int,val own:Boolean,
        val nonActivity:Boolean,val attached:Boolean,val shown:Boolean,val focused:Boolean,val ime:Boolean?) {
        val ready get()=count==1 && view!=null && token!=null && own && nonActivity && attached && shown && focused && ime!=null
    }
    // Public process-local roots only. Match the *actual dialog* accessibility
    // window; Activity decor insets cannot establish a Compose dialog's IME.
    // Missing roots/insets stay unknown and fail closed, never "already clear".
    private fun defaultModalImeRoot(windowId:Int):DefaultModalImeRoot=onMain{a,_->
        val roots=if(android.os.Build.VERSION.SDK_INT>=29)WindowInspector.getGlobalWindowViews().filter{view->
            if(view.context.packageName!=app.packageName)false else {
                val node=view.createAccessibilityNodeInfo()
                try{node?.windowId==windowId}finally{node?.recycle()}
            }
        }else emptyList()
        val root=roots.singleOrNull()
        DefaultModalImeRoot(root,root?.windowToken,roots.size,root?.context?.packageName==app.packageName,
            root!=null && root!==a.window.decorView && root.rootView===root,
            root?.isAttachedToWindow==true,root?.isShown==true,root?.hasWindowFocus()==true,
            root?.let{ViewCompat.getRootWindowInsets(it)?.isVisible(WindowInsetsCompat.Type.ime())})
    }
    private data class LocalDialogIdentity(val decor:android.view.View,val token:android.os.IBinder,
        val bounds:Rect,val providerCount:Int)
    // The public Compose DialogWindowProvider binds this exact separate native
    // dialog decor; no reflection, generic Activity fallback, or guessed root.
    private fun actualLocalDialog(windowId:Int,keyboardRoot:DefaultModalImeRoot):LocalDialogIdentity?=onMain{a,_->
        if(!admittedVenue || a.lifecycle.currentState!=Lifecycle.State.RESUMED ||
            android.os.Build.VERSION.SDK_INT<29)return@onMain null
        val roots=WindowInspector.getGlobalWindowViews().filter{v->
            if(v.context.packageName!=app.packageName)false else {
                val n=v.createAccessibilityNodeInfo()
                try{n?.windowId==windowId}finally{n?.recycle()}
            }
        }
        val root=roots.singleOrNull()?:return@onMain null
        val token=root.windowToken?:return@onMain null
        if(root!==keyboardRoot.view || token!==keyboardRoot.token || root===a.window.decorView ||
            root.rootView!==root || !root.isAttachedToWindow || !root.isShown || !root.hasWindowFocus() ||
            ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime())!=false)return@onMain null
        val providers=mutableListOf<androidx.compose.ui.window.DialogWindowProvider>()
        var count=0
        fun walk(v:android.view.View,depth:Int){
            check(depth<=32 && ++count<=512){"Local dialog view hierarchy exceeds bound"}
            check(v.rootView===root && v.context.packageName==app.packageName){"Foreign or nested native dialog root"}
            if(v is androidx.compose.ui.window.DialogWindowProvider){
                check(v.isAttachedToWindow && v.isShown && v.windowToken===token)
                providers+=v
            }
            if(v is android.view.ViewGroup)for(i in 0 until v.childCount)walk(v.getChildAt(i),depth+1)
        }
        walk(root,0)
        val provider=providers.singleOrNull()?:return@onMain null
        if(provider.window.decorView!==root || provider.window===a.window)return@onMain null
        val xy=IntArray(2);root.getLocationOnScreen(xy)
        val rect=Rect(xy[0],xy[1],xy[0]+root.width,xy[1]+root.height)
        if(rect.width()<=0 || rect.height()<=0)return@onMain null
        LocalDialogIdentity(root,token,rect,providers.size)
    }
    // Distinct input phase: the confirmation resolver above STILL requires
    // clear insets. This binds the same real native dialog separately before
    // the one field tap (clear IME) and after focus (shown IME).
    private data class LocalInputDialogIdentity(val decor:android.view.View,val token:android.os.IBinder,val bounds:Rect,
        val provider:androidx.compose.ui.window.DialogWindowProvider,val window:AndroidWindow)
    private fun sameInputProvider(before:LocalInputDialogIdentity?,now:LocalInputDialogIdentity?):Boolean =
        before!=null && now!=null && before.decor===now.decor && before.token===now.token &&
            before.provider===now.provider && before.window===now.window
    private fun actualLocalInputDialog(windowId:Int,bound:DefaultModalImeRoot,imeShown:Boolean=true):LocalInputDialogIdentity?=onMain{a,_->
        if(!admittedVenue || a.lifecycle.currentState!=Lifecycle.State.RESUMED ||
            android.os.Build.VERSION.SDK_INT<29)return@onMain null
        val roots=WindowInspector.getGlobalWindowViews().filter{v->
            if(v.context.packageName!=app.packageName)false else {
                val node=v.createAccessibilityNodeInfo()
                try{node?.windowId==windowId}finally{node?.recycle()}
            }
        }
        val root=roots.singleOrNull()?:return@onMain null
        val token=root.windowToken?:return@onMain null
        if(!LocalModalAdmission.sameNative(bound.view,bound.token,root,token) || root===a.window.decorView || root.rootView!==root ||
            !root.isAttachedToWindow || !root.isShown || !root.hasWindowFocus() ||
            ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime())!=imeShown)return@onMain null
        val providers=mutableListOf<androidx.compose.ui.window.DialogWindowProvider>();var count=0
        fun walk(v:android.view.View,depth:Int){
            check(depth<=32 && ++count<=512 && v.rootView===root && v.context.packageName==app.packageName)
            if(v is androidx.compose.ui.window.DialogWindowProvider){
                check(v.isAttachedToWindow && v.isShown && v.windowToken===token);providers+=v
            }
            if(v is android.view.ViewGroup)for(i in 0 until v.childCount)walk(v.getChildAt(i),depth+1)
        }
        walk(root,0)
        val provider=providers.singleOrNull()?:return@onMain null
        if(provider.window.decorView!==root || provider.window===a.window)return@onMain null
        val xy=IntArray(2);root.getLocationOnScreen(xy)
        val bounds=Rect(xy[0],xy[1],xy[0]+root.width,xy[1]+root.height)
        if(bounds.width()<=0 || bounds.height()<=0)return@onMain null
        LocalInputDialogIdentity(root,token,bounds,provider,provider.window)
    }
    private data class LocalImeWindow(val shown:Boolean?,val windowId:Int?,val count:Int)
    private fun localImeWindow():LocalImeWindow {
        val ids=mutableListOf<Int>();var unknown=false
        forgetCachedNodes()
        for(w in automation.windows)try{
            if(w.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD){
                val bounds=Rect();w.getBoundsInScreen(bounds)
                if(bounds.width()>0 && bounds.height()>0){
                    val r=w.root
                    try{if(r==null)unknown=true else if(r.isVisibleToUser)ids+=w.id}finally{r?.recycle()}
                }
            }
        }finally{w.recycle()}
        return LocalImeWindow(if(unknown || ids.size>1)null else ids.size==1,ids.singleOrNull(),ids.size)
    }
    private data class LocalActivityImeRoot(val decor:android.view.View,val token:android.os.IBinder,
        val windowId:Int,val bounds:Rect,val ime:Boolean?)
    private fun localActivityImeRoot(windowId:Int):LocalActivityImeRoot?=onMain{a,_->
        if(!admittedVenue || android.os.Build.VERSION.SDK_INT<29 || a.lifecycle.currentState!=Lifecycle.State.RESUMED)return@onMain null
        val root=a.window.decorView;val token=root.windowToken?:return@onMain null
        val candidates=WindowInspector.getGlobalWindowViews().filter{v->
            if(v.context.packageName!=app.packageName)false else {
                val node=v.createAccessibilityNodeInfo()
                try{node?.windowId==windowId}finally{node?.recycle()}
            }
        }
        if(candidates.singleOrNull()!==root || root.rootView!==root || !root.isAttachedToWindow ||
            !root.isShown || !root.hasWindowFocus() || !a.hasWindowFocus())return@onMain null
        val xy=IntArray(2);root.getLocationOnScreen(xy)
        val bounds=Rect(xy[0],xy[1],xy[0]+root.width,xy[1]+root.height)
        if(bounds.width()<=0 || bounds.height()<=0)return@onMain null
        LocalActivityImeRoot(root,token,windowId,bounds,ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()))
    }
    private data class LocalPostReturnReveal(val root:LocalActivityImeRoot,val loadPath:List<Int>,
        val loadLabelPath:List<Int>,val repsPath:List<Int>,val repsLabelPath:List<Int>,val expected:RestState)
    private data class LocalHandleIdentity(val view:android.view.View,val token:android.os.IBinder,val windowId:Int,val rect:Rect)
    private fun localHandleReadback(before:LocalHandleIdentity?,after:LocalHandleIdentity?):Boolean =
        LocalKeyboardAdmission.selectionHandleReadback(before?.view,before?.token,before?.windowId,after?.view,after?.token,after?.windowId)
    private data class LocalFocusedInputKey(val window:Int,val imeWindow:Int,val rootBounds:Rect,val nativeBounds:Rect,
        val fieldPath:List<Int>,val fieldRect:Rect,val selectionHandle:LocalHandleIdentity?)
    // Non-coordinate keyboard observations only. A clipped but actually
    // visible target must intersect ALL owned viewports, not merely each one
    // separately. Neither this nor the semantic resolvers admit a tap.
    private fun visibleIntersection(rect:Rect,vararg viewports:Rect):Rect? {
        val clipped=Rect(rect)
        if(clipped.width()<=0 || clipped.height()<=0)return null
        for(v in viewports)if(!clipped.intersect(v))return null
        return clipped.takeIf{it.width()>0 && it.height()>0}
    }
    private data class HandleNativeProof(val identity:LocalHandleIdentity?,val popup:Boolean,val token:Boolean,
        val flags:Boolean,val anchor:Boolean,val marker:Boolean,val noCompetingSemantics:Boolean,val markerCount:Int)
    // BOM 2025.04.01 -> ui/foundation 1.8.0. The pinned HandlePopup
    // creates a non-focusable NO_LIMITS application subpanel, and the actual
    // selection/cursor node provides SelectionHandleInfo. Public inspector
    // and test interfaces observe the running View only (no layout, clock,
    // test rule, reflection, private fields or semantic action).
    private data class LocalHandleParent(val decor:android.view.View,val token:android.os.IBinder,val window:AndroidWindow)
    private fun actualSelectionHandle(windowId:Int,windowBounds:Rect,fieldClip:Rect,bound:LocalHandleParent):HandleNativeProof=onMain{a,_->
        val empty=HandleNativeProof(null,false,false,false,false,false,false,0)
        if(!admittedVenue || android.os.Build.VERSION.SDK_INT<29 ||
            a.lifecycle.currentState!=Lifecycle.State.RESUMED || bound.decor.windowToken!==bound.token)return@onMain empty
        val roots=WindowInspector.getGlobalWindowViews().filter{v->
            if(v.context.packageName!=app.packageName)false else {
                val node=v.createAccessibilityNodeInfo()
                try{node?.windowId==windowId}finally{node?.recycle()}
            }
        }
        val popup=roots.singleOrNull()?:return@onMain empty
        val token=popup.windowToken
        val nativePopup=popup!==bound.decor && popup!==a.window.decorView && popup.rootView===popup &&
            popup.isAttachedToWindow && popup.isShown && !popup.hasWindowFocus() && isPopupLayout(popup)
        val params=popup.layoutParams as? WindowManager.LayoutParams
        val sameParentToken=nativePopup && token!=null && token!==bound.token && params!=null &&
            params.type==WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL &&
            bound.decor.applicationWindowToken!=null && params.token===bound.decor.applicationWindowToken
        val baseFlags=WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        // NOT_TOUCH_MODAL implied by NOT_FOCUSABLE; hardware acceleration may
        // be inherited at attach. Secure must match the actual provider.
        val secure=bound.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE
        val allowed=baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or secure
        val exactFlags=params!=null && (params.flags and baseFlags)==baseFlags &&
            (params.flags and WindowManager.LayoutParams.FLAG_SECURE)==secure && (params.flags and allowed.inv())==0
        val xy=IntArray(2);popup.getLocationOnScreen(xy)
        val bounds=Rect(xy[0],xy[1],xy[0]+popup.width,xy[1]+popup.height)
        val anchor=contained(bounds,windowBounds) && Rect.intersects(bounds,fieldClip)
        if(!nativePopup || !sameParentToken || !exactFlags || !anchor)return@onMain empty.copy(
            popup=nativePopup,token=sameParentToken,flags=exactFlags,anchor=anchor)
        val hosts=mutableListOf<ViewRootForTest>();var viewCount=0
        fun visitView(v:android.view.View,depth:Int){
            check(depth<=12 && ++viewCount<=32 && v.rootView===popup && v.context.packageName==app.packageName && v.isAttachedToWindow)
            if(v is ViewRootForTest){check(v.view===v);hosts+=v}
            if(v is android.view.ViewGroup)for(i in 0 until v.childCount)visitView(v.getChildAt(i),depth+1)
        }
        visitView(popup,0)
        val host=hosts.singleOrNull()?:return@onMain empty.copy(popup=true,token=true,flags=true,anchor=true)
        var semCount=0;var markers=0;var exactMarkers=0;var competing=false
        fun visitSemantics(n:SemanticsNode,depth:Int){
            check(depth<=8 && ++semCount<=24)
            for(entry in n.config){
                val key=entry.key.name
                if(key=="SelectionHandleInfo"){
                    markers++
                    // Exact source-audited key/type only; never read the
                    // internal marker's value, coordinates, members or text.
                    if(LocalKeyboardAdmission.exactSelectionMarker(key,entry.value?.javaClass?.name))exactMarkers++
                }else if(entry.value is ComposeAccessibilityAction<*> || key in setOf("EditableText","Text","ContentDescription",
                    "Focused","TextSelectionRange","CustomActions","OnClick","OnLongClick","Dismiss","SetText","SetSelection","RequestFocus","IsDialog"))competing=true
            }
            for(child in n.children)visitSemantics(child,depth+1)
        }
        visitSemantics(host.semanticsOwner.unmergedRootSemanticsNode,0)
        val marker=LocalKeyboardAdmission.oneSelectionMarker(markers,exactMarkers)
        HandleNativeProof(if(marker && !competing)LocalHandleIdentity(popup,checkNotNull(token),windowId,Rect(bounds))else null,
            true,true,true,true,marker,!competing,markers)
    }
    private fun noCompetingHandleAccessibility(w:AccessibilityWindowInfo):Boolean=runCatching{
        val root=checkNotNull(w.root);var count=0
        fun visit(n:AccessibilityNodeInfo,depth:Int){
            check(depth<=8 && ++count<=24 && n.windowId==w.id && n.packageName?.toString()==app.packageName)
            check(!n.isFocused && !n.isEditable && !n.isClickable && !n.isLongClickable && !n.isDismissable && !n.isScrollable &&
                n.actionList.none{it.id in setOf(AccessibilityNodeInfo.ACTION_SET_TEXT,AccessibilityNodeInfo.ACTION_CLICK,
                    AccessibilityNodeInfo.ACTION_LONG_CLICK,AccessibilityNodeInfo.ACTION_DISMISS,AccessibilityNodeInfo.ACTION_FOCUS,
                    AccessibilityNodeInfo.ACTION_PASTE,AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)})
            for(i in 0 until n.childCount){
                val child=checkNotNull(n.getChild(i));try{visit(child,depth+1)}finally{child.recycle()}
            }
        }
        try{visit(root,0)}finally{root.recycle()}
        true
    }.getOrDefault(false)
    private data class HigherRegionProof(val clear:Boolean,val receipt:JsonObject,val handle:LocalHandleIdentity?)
    // Only the focused local input phase needs this actual Region proof.
    // Observe public window metadata, never traverse a foreign root or
    // expose package, window IDs, raw regions or arbitrary strings. A
    // Other higher windows require a valid disjoint region. Only the
    // exact actual own handle may coexist with non-coordinate SetText.
    private fun focusedHigherRegion(t:Tree,own:Window,ime:Window,clip:Rect,bound:LocalInputDialogIdentity):HigherRegionProof =
        nativeInputHigherRegion(t,own,ime,clip,LocalHandleParent(bound.decor,bound.token,bound.window))
    private fun nativeInputHigherRegion(t:Tree,own:Window,ime:Window,clip:Rect,bound:LocalHandleParent):HigherRegionProof {
        val expected=t.windows.filter{it.id!=own.id && it.id!=ime.id && it.layer>own.layer && Rect.intersects(it.rect,clip)}
        val receipts=mutableListOf<JsonElement>()
        var coherent=false;var freshCount=0;var allClear=false;var boundHandle:LocalHandleIdentity?=null
        val actual=automation.windows
        try{
            fun geometry(w:AccessibilityWindowInfo):Window{
                val b=Rect();w.getBoundsInScreen(b)
                return Window(w.id,w.layer,w.type,w.isActive,w.isFocused,b)
            }
            val metadata=actual.map(::geometry)
            val fresh=metadata.filter{it.id!=own.id && it.id!=ime.id && it.layer>own.layer && Rect.intersects(it.rect,clip)}
            freshCount=fresh.size
            coherent=metadata.size<=64 && metadata.map{it.id}.distinct().size==metadata.size &&
                t.windows.map{it.id}.distinct().size==t.windows.size &&
                metadata.singleOrNull{it.id==own.id}==own && metadata.singleOrNull{it.id==ime.id}==ime &&
                expected.size<=8 && fresh.size<=8 && expected.toSet()==fresh.toSet()
            val ownActual=actual.singleOrNull{it.id==own.id}
            var admitted=0
            for(w in actual.filter{a->fresh.any{it.id==a.id}}.take(8)){
                val m=metadata.singleOrNull{it.id==w.id}
                val before=expected.singleOrNull{it.id==w.id}
                val matches=m!=null && before==m && m.rect.width()>0 && m.rect.height()>0
                var rootPresent=false;var rootOwned=false;var rootProbeKnown=false
                runCatching{val r=w.root;try{rootPresent=r!=null;rootOwned=r?.packageName?.toString()==app.packageName;rootProbeKnown=true}finally{r?.recycle()}}
                var parentOwn=false;var parentIme=false;var childOwn=false;var childIme=false;var relationsKnown=false
                var reciprocal=false
                runCatching{
                    val parent=w.parent
                    try{parentOwn=parent?.id==own.id && parent?.let(::geometry)==own;parentIme=parent?.id==ime.id}finally{parent?.recycle()}
                    if(w.childCount<=32){
                        for(i in 0 until w.childCount){
                            val child=w.getChild(i)
                            try{childOwn=childOwn || child?.id==own.id;childIme=childIme || child?.id==ime.id}finally{child?.recycle()}
                        }
                        relationsKnown=true
                    }
                    if(ownActual!=null && ownActual.childCount<=32){
                        var exactChildren=0
                        for(i in 0 until ownActual.childCount){
                            val child=ownActual.getChild(i)
                            try{if(child?.id==w.id && child?.let(::geometry)==m)exactChildren++}finally{child?.recycle()}
                        }
                        reciprocal=exactChildren==1 && parentOwn
                    }
                }
                var available=false;var nonempty=false;var boundsAgree=false;var disjoint:Boolean?=null
                if(android.os.Build.VERSION.SDK_INT>=30 && matches)runCatching{
                    val region=Region();w.getRegionInScreen(region)
                    available=true;nonempty=!region.isEmpty;boundsAgree=region.bounds==m?.rect
                    if(nonempty && boundsAgree)disjoint=!Region(region).op(clip,Region.Op.INTERSECT)
                }
                val actualRegion=available && nonempty && boundsAgree && disjoint==false
                val application=w.type==AccessibilityWindowInfo.TYPE_APPLICATION
                val inactive=!w.isActive && !w.isFocused
                val eligible=coherent && matches && actualRegion && fresh.size==1 && application && inactive &&
                    rootProbeKnown && rootPresent && rootOwned && relationsKnown && reciprocal && !parentIme && !childOwn && !childIme
                val native=if(eligible)runCatching{actualSelectionHandle(w.id,checkNotNull(m).rect,clip,bound)}.getOrNull()else null
                val noNativeNodes=native?.identity!=null && noCompetingHandleAccessibility(w)
                val handleSafe=LocalKeyboardAdmission.ownedSelectionHandle(coherent && matches,actualRegion,fresh.size==1,
                    application,inactive,rootProbeKnown && rootPresent && rootOwned,relationsKnown && reciprocal && !parentIme && !childOwn && !childIme,
                    native?.popup==true,native?.token==true,native?.flags==true,native?.anchor==true,
                    native?.marker==true && native?.markerCount==1,noNativeNodes,native?.noCompetingSemantics==true) && native?.identity!=null
                val disjointSafe=LocalKeyboardAdmission.higherRegionSafe(coherent && matches,available,nonempty,boundsAgree,disjoint)
                val safe=disjointSafe || handleSafe
                if(handleSafe)boundHandle=checkNotNull(native?.identity)
                if(safe)admitted++
                val handleProof=if(native==null)JsonNull else obj("positiveNativePopup" to JsonPrimitive(native.popup),
                    "sameParentToken" to JsonPrimitive(native.token),"exactPinnedFlags" to JsonPrimitive(native.flags),
                    "nativeAnchor" to JsonPrimitive(native.anchor),"exactMarker" to JsonPrimitive(native.marker),"markerCount" to JsonPrimitive(native.markerCount),
                    "noCompetingAccessibility" to JsonPrimitive(noNativeNodes),"noCompetingSemantics" to JsonPrimitive(native.noCompetingSemantics),
                    "reciprocalParent" to JsonPrimitive(reciprocal),"semanticOnlyNotTouchExemption" to JsonPrimitive(true))
                receipts+=obj("windowType" to JsonPrimitive(w.type),"layerAbove" to JsonPrimitive(w.layer-own.layer),
                    "active" to JsonPrimitive(w.isActive),"focused" to JsonPrimitive(w.isFocused),
                    "rootProbeKnown" to JsonPrimitive(rootProbeKnown),"rootPresent" to JsonPrimitive(rootPresent),"rootOwnPackage" to JsonPrimitive(rootOwned),
                    "relationsKnown" to JsonPrimitive(relationsKnown),
                    "ownWindowIdentity" to JsonPrimitive(w.id==own.id),"boundImeIdentity" to JsonPrimitive(w.id==ime.id),
                    "parentIsOwn" to JsonPrimitive(parentOwn),"parentIsBoundIme" to JsonPrimitive(parentIme),
                    "childIsOwn" to JsonPrimitive(childOwn),"childIsBoundIme" to JsonPrimitive(childIme),
                    "freshIdentityAndBounds" to JsonPrimitive(matches),"regionAvailable" to JsonPrimitive(available),
                    "regionNonempty" to JsonPrimitive(nonempty),"regionBoundsAgree" to JsonPrimitive(boundsAgree),
                    "regionDisjoint" to (disjoint?.let{JsonPrimitive(it)}?:JsonNull),"admitted" to JsonPrimitive(safe),
                    "admission" to str(if(disjointSafe)"region-disjoint" else if(handleSafe)"owned-selection-handle" else "blocked"),
                    "handleProof" to handleProof)
            }
            allClear=coherent && admitted==fresh.size && receipts.size==fresh.size
        }finally{actual.forEach{it.recycle()}}
        return HigherRegionProof(allClear,obj("expectedBoundingOverlapCount" to JsonPrimitive(expected.size),
            "freshBoundingOverlapCount" to JsonPrimitive(freshCount),"coherentWindowSet" to JsonPrimitive(coherent),
            "higherClear" to JsonPrimitive(allClear),"candidates" to JsonArray(receipts)),boundHandle)
    }
    // Re-read the current actual owned node, not just a cached Tree entry.
    // This read-only check may NEVER perform an input or substitute a node.
    private fun freshLocalKeyboardNode(t:Tree,target:Node,sameText:(String?)->Boolean={it==target.text}):Boolean=runCatching{
        val root=appRoot(true,t.windowId);val chain=mutableListOf(root)
        try{
            val rootRect=Rect();root.getBoundsInScreen(rootRect)
            check(root.windowId==t.windowId && root.packageName?.toString()==app.packageName && rootRect==t.rootBounds)
            for(i in target.path){
                val child=checkNotNull(chain.last().getChild(i));chain+=child
                check(child.windowId==t.windowId && child.packageName?.toString()==app.packageName)
            }
            val n=chain.last();check(n.refresh())
            val rect=Rect();n.getBoundsInScreen(rect)
            n.windowId==t.windowId && n.packageName?.toString()==app.packageName && rect==target.rect &&
                sameText(n.text?.toString()) && n.contentDescription?.toString()==target.desc &&
                n.hintText?.toString()==target.hint && n.isVisibleToUser==target.visible &&
                n.isEnabled==target.enabled && n.isEditable==target.editable && n.isFocused==target.focused &&
                n.isScrollable==target.scrollable && n.isClickable==target.clickable &&
                (n.actionList.any{it.id==AccessibilityNodeInfo.ACTION_CLICK}==target.actionClick) &&
                ((n.isDismissable || n.actionList.any{it.id==AccessibilityNodeInfo.ACTION_DISMISS})==target.dismissable)
        }finally{chain.asReversed().forEach{it.recycle()}}
    }.getOrDefault(false)
    // The passive row under the short drag shows a real running clock. Its
    // path, bounds, role and flags stay exact; only its own seconds may have
    // moved forward, never back, between two reads of the same row.
    private fun sameRunningMeasure(before:String?,live:String?):Boolean {
        fun seconds(value:String?)=value?.let{Regex("Medido: ([0-9]{2,8}:[0-9]{2})").matchEntire(it)}?.let{parseTime(it.groupValues[1])}
        val old=seconds(before)?:return false;val now=seconds(live)?:return false
        return now-old in 0L..5L
    }
    // Public API 36 AccessibilityNodeInfo.refresh() bypasses the cache by
    // source/window; equals compares the exact source/window, not child
    // indices. Retain independent copies only within the scoped local drag.
    private data class RetainedDragSource(val source:AccessibilityNodeInfo,val original:Node)
    private data class FreshDragSource(val node:Node,val source:AccessibilityNodeInfo)
    // Retain the exact root/editable that the original actual SET_TEXT
    // used. Only the three ordinary local third-set fields carry this
    // private source receipt into their existing keyboard-dismissal clock.
    private data class PhysicalFirstTypedBinding(val auth:OwnerScope,val listSource:AccessibilityNodeInfo,
        val navigationBefore:Int,val physicalBefore:Int)
    private data class LocalOrdinaryTypedOrigin(val native:LocalActivityImeRoot,val window:AndroidWindow,
        val rootSource:AccessibilityNodeInfo,val fieldSource:AccessibilityNodeInfo,val before:JsonObject,
        val edited:JsonObject,val expected:RestState,val defaultDuration:Long,val physicalFirst:PhysicalFirstTypedBinding?=null){
        fun recycle(){physicalFirst?.listSource?.recycle();fieldSource.recycle();rootSource.recycle()}
    }
    private enum class LocalLoadEdit(val before:String,val after:String,val inputReceipt:String,val backReceipt:String,val stage:String){
        INVALID("14","501","localInvalidLoadInput","localInvalidLoadBack","local-invalid-load"),
        CORRECTION("501","14","localLoadCorrectionInput","localLoadCorrectionBack","local-load-correction");
        val readbackFlag get()=if(this==INVALID)"exact501SourceReadback"else "exact14SourceReadback"
        val editBackFlag get()=if(this==INVALID)"exact501AndWholeRawVmDraftQueue"else "exact14AndWholeRawVmDraftQueue"
    }
    private data class LocalCorrectionOrigin(val expected:RestState,val draft:JsonObject,val physicalReveals:Int,val navigationBefore:Int)
    private data class ExactCorrectionLoad(val origin:LocalCorrectionOrigin):(Node)->Boolean{
        override fun invoke(n:Node)=LocalWorkoutField.THIRD_LOAD.exact(n)
    }
    private data class LocalInvalidLoadHandoff(val root:LocalActivityImeRoot,val window:AndroidWindow,
        val expected:RestState,val draft:JsonObject,val sources:Map<String,RetainedDragSource>,val edit:LocalLoadEdit=LocalLoadEdit.INVALID,
        val correctionPreLabel:RetainedDragSource?=null) {
        fun recycle(){sources.values.forEach{it.source.recycle()};correctionPreLabel?.source?.recycle()}
    }
    private data class LocalInvalidInputKey(val root:Rect,val nativeBounds:Rect,val viewport:Rect,
        val ownerWindow:Int,val imeWindow:Int,val rootNode:Node,val listNode:Node,val field:Node,val label:Node,val labelSource:AccessibilityNodeInfo,
        val handle:LocalHandleIdentity?)
    private data class LocalInvalidAfterInput(val hand:LocalInvalidLoadHandoff,val edited:JsonObject,val readback:LocalInvalidInputKey){
        fun recycle(){readback.labelSource.recycle()}
    }
    private data class LocalInvalidBackKey(val nativeBounds:Rect,val root:Node,val list:Node,val field:Node,val label:Node,
        val labelSource:AccessibilityNodeInfo,val imeWindow:Int?,val handle:LocalHandleIdentity?)
    private data class HeldDragLabel(val mode:String,val source:AccessibilityNodeInfo){
        val passive get()=mode in setOf("retained-passive","same-parent-passive-now")
    }
    private data class DragStableKey(val retained:Map<String,Node>,val label:Node,val mode:String,
        val labelSource:AccessibilityNodeInfo)
    private data class FreshDragTree(val tree:Tree,val matches:Map<String,Node>,val nodeCount:Int,
        val repsChildLabel:AccessibilityNodeInfo?)
    // Private identity inventory only from a COMPLETE independently
    // refreshed local501 pre-action enumeration. No raw IDs are exported.
    private data class ScopedOwnedSource(val source:AccessibilityNodeInfo,val node:Node,val parentIndex:Int?)
    private data class ScopedOwnedInventory(val entries:List<ScopedOwnedSource>,val critical:Set<Int>){
        fun recycle(){entries.forEach{it.source.recycle()}}
        fun index(source:AccessibilityNodeInfo):Int=entries.indexOfFirst{it.source==source}
    }
    private class ScopedPeripheralScan(val prior:ScopedOwnedInventory?,val allow:Boolean,
        val focusChains:(()->Map<String,Set<Int>>)?=null,val focusSharedRecoveries:Int=0,
        val readback:Boolean=false,val readbackProtected:Set<Int>?=null,val readbackAlreadyDiscarded:Boolean=false){
        var next:ScopedOwnedInventory?=null
        var failure:JsonObject?=null
        var focusFailure:JsonObject?=null
        var focusDismissalFailure:JsonObject?=null
        fun recycleNext(){next?.recycle();next=null}
    }
    private class ScopedFocusRefreshMiss(val source:AccessibilityNodeInfo,val receipt:JsonObject):
        IllegalStateException("Independently reacquired exact initial FOCUS source")
    private class ScopedFocusRefreshReobserve(val exactKey:LocalInvalidInputKey,val missedPriorIndex:Int,val receipt:JsonObject):
        IllegalStateException("Discarded entire incomplete initial FOCUS scan")
    private class ScopedFocusDismissalMiss(val missedPriorIndex:Int,val receipt:JsonObject):
        IllegalStateException("Exactly proved prior dismissible child source absent from refreshed parent")
    private class ScopedFocusDismissalReobserve(val exactKey:LocalInvalidInputKey,val missedPriorIndex:Int,val receipt:JsonObject):
        IllegalStateException("Discarded entire initial FOCUS scan pending complete exact absence proof")
    private enum class InitialViewportReadyStage { FOCUS, FINAL, ARMED }
    private class ScopedFinalViewportReobserve(val exactKey:LocalInvalidInputKey,val receipt:JsonObject):
        IllegalStateException("Discarded entire paired initial FINAL/ARMED viewport mismatch before SET_TEXT")
    private class ScopedReadbackNullChild(val receipt:JsonObject):
        IllegalStateException("Discarded entire initial501 readback with a known actual ancestry and unavailable child slot")
    private class ScopedReadbackPassiveMiss(val priorIndex:Int,val receipt:JsonObject):
        IllegalStateException("Known passive initial501 post-action refresh returned false")
    private class ScopedPeripheralMiss(val source:AccessibilityNodeInfo,val receipt:JsonObject):IllegalStateException("Known passive peripheral refresh returned false")
    private class ScopedPeripheralReobserve(val exactKey:LocalInvalidInputKey,val receipt:JsonObject):IllegalStateException("Discarded entire peripheral-incomplete scan")
    private fun peripheralPassiveLeaf(n:Node):Boolean{
        val r=n.postDragRole?:return false
        val allowed=setOf(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS,
            AccessibilityNodeInfo.ACTION_SET_SELECTION,AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY,
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY)
        return r.className in setOf("android.view.View","android.widget.TextView") && r.childCount==0 &&
            !r.longClickable && !r.inputFocusable && !r.accessibilityFocused && !n.editable && !n.focused && !n.clickable &&
            !n.actionClick && !n.scrollable && !n.dismissable && n.enabled && !LocalWorkoutField.THIRD_LOAD.exact(n) &&
            !LocalWorkoutField.THIRD_REPS.exact(n) && r.actions.distinct().size==r.actions.size && r.actions.all{it in allowed}
    }
    private fun samePeripheralRole(before:Node,current:Node):Boolean=peripheralPassiveLeaf(before) && peripheralPassiveLeaf(current) &&
        dragRole(before,current) && before.postDragRole==current.postDragRole && before.focused==current.focused
    private fun nonActionParent(node:Node):Boolean{
        val r=node.postDragRole?:return false
        val allowed=setOf(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS,
            AccessibilityNodeInfo.ACTION_SET_SELECTION,AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY,
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY)
        return !node.editable && !node.focused && !node.clickable && !node.actionClick && !node.dismissable && !node.scrollable &&
            !r.longClickable && !r.inputFocusable && !r.accessibilityFocused && r.actions.distinct().size==r.actions.size &&
            r.actions.all{it in allowed}
    }

    // Distinct from the exact-rebound recovery: only a complete prior two-
    // source dismissible subtree, with no protected/input/action descendant,
    // can nominate a positive structural disappearance. All identity and
    // payload comparisons below remain private; receipts contain booleans.
    private data class FocusDismissibleSubtree(val rootIndex:Int,val childIndex:Int,val parentIndex:Int,
        val removedSiblingIndex:Int,val siblings:List<ScopedOwnedSource>)
    private fun priorDismissOnly(n:Node):Boolean{
        val role=n.postDragRole?:return false
        return LocalFocusDismissalAdmission.dismissOnly(role.className=="android.view.View",n.visible && n.enabled,
            n.dismissable,!n.editable && !n.focused && !n.clickable && !n.actionClick && !n.scrollable &&
                !role.longClickable && !role.inputFocusable && !role.accessibilityFocused &&
                !LocalWorkoutField.THIRD_LOAD.exact(n) && !LocalWorkoutField.THIRD_REPS.exact(n),
            role.childCount,role.actions.toIntArray(),AccessibilityNodeInfo.ACTION_DISMISS,AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
    }
    private fun focusDismissibleSubtree(inventory:ScopedOwnedInventory,index:Int):FocusDismissibleSubtree?{
        val item=inventory.entries.getOrNull(index)?:return null
        val parentIndex=item.parentIndex?:return null
        val parent=inventory.entries.getOrNull(parentIndex)?:return null
        if(!priorDismissOnly(item.node) || item.node.path.isEmpty())return null
        val direct=inventory.entries.withIndex().filter{it.value.parentIndex==index}.singleOrNull()?:return null
        val child=direct.value
        if(!peripheralPassiveLeaf(child.node) || child.node.path!=item.node.path+0 ||
            inventory.entries.any{it.parentIndex==direct.index})return null
        val siblings=inventory.entries.filter{it.parentIndex==parentIndex}
        val removed=item.node.path.last()
        if(parent.node.postDragRole?.childCount!=siblings.size || removed !in siblings.indices ||
            siblings[removed].source!=item.source ||
            siblings.withIndex().any{(i,sibling)->sibling.node.path!=parent.node.path+i} ||
            siblings.map{it.source}.distinct().size!=siblings.size)return null
        return FocusDismissibleSubtree(index,direct.index,parentIndex,removed,siblings)
    }
    private fun parentWithOneChildRemoved(n:Node):Node?{
        val role=n.postDragRole?:return null
        if(role.childCount !in 1..256)return null
        return n.copy(postDragRole=role.copy(childCount=role.childCount-1))
    }
    private fun focusDismissalParentProof(inventory:ScopedOwnedInventory,subtree:FocusDismissibleSubtree,
        actualParent:AccessibilityNodeInfo,root:AccessibilityNodeInfo,list:AccessibilityNodeInfo,window:Int,deadline:Long):Boolean{
        val savedParent=inventory.entries[subtree.parentIndex]
        val expectedParent=parentWithOneChildRemoved(savedParent.node)?:return false
        val children=mutableListOf<AccessibilityNodeInfo>()
        try{
            refreshedDragNode(actualParent,window,deadline)
            val actualPath=dragCurrentPath(actualParent,root,list,window,deadline,false)
            refreshedDragNode(actualParent,window,deadline)
            val initial=dragNode(actualParent,actualPath)
            if(!LocalFocusDismissalAdmission.parentDelta(actualParent==savedParent.source,initial==expectedParent,
                checkNotNull(savedParent.node.postDragRole).childCount,actualParent.childCount,subtree.removedSiblingIndex))return false
            val surviving=subtree.siblings.filterIndexed{i,_->i!=subtree.removedSiblingIndex}
            val count=actualParent.childCount
            for(i in 0 until count){
                check(SystemClock.elapsedRealtime()<deadline)
                val child=checkNotNull(actualParent.getChild(i));children+=child
                refreshedDragNode(child,window,deadline)
                val prior=surviving[i]
                val expectedPath=LocalFocusDismissalAdmission.survivorPath(prior.node.path.toIntArray(),
                    savedParent.node.path.toIntArray(),subtree.removedSiblingIndex)?.toList()?:return false
                val back=checkNotNull(child.parent)
                try{refreshedDragNode(back,window,deadline);if(back!=actualParent || back!=savedParent.source)return false}
                finally{back.recycle()}
                if(child!=prior.source || expectedPath!=actualPath+i ||
                    dragNode(child,expectedPath)!=prior.node.copy(path=expectedPath))return false
            }
            if(!LocalFocusDismissalAdmission.orderedSurvivors(subtree.siblings.map{it.source},subtree.removedSiblingIndex,children))return false
            refreshedDragNode(actualParent,window,deadline)
            return actualParent==savedParent.source && dragNode(actualParent,actualPath)==expectedParent &&
                actualParent.childCount==count && SystemClock.elapsedRealtime()<deadline
        }finally{children.forEach{it.recycle()}}
    }
    private fun exactFocusDismissalInventory(old:ScopedOwnedInventory,current:ScopedOwnedInventory,
        subtree:FocusDismissibleSubtree):Boolean{
        if(!LocalFocusDismissalAdmission.inventoryCount(old.entries.size,current.entries.size))return false
        val removed=setOf(subtree.rootIndex,subtree.childIndex)
        if(removed.any{current.index(old.entries[it].source)>=0})return false
        val parent=old.entries[subtree.parentIndex]
        val seen=mutableSetOf<Int>()
        for((i,prior) in old.entries.withIndex()){
            if(i in removed)continue
            val j=current.index(prior.source);if(j<0 || !seen.add(j))return false
            val item=current.entries[j]
            val previousParent=prior.parentIndex?.let{old.entries[it].source}
            val actualParent=item.parentIndex?.let{current.entries[it].source}
            if(previousParent!=actualParent || item.source!=prior.source)return false
            val path=LocalFocusDismissalAdmission.survivorPath(prior.node.path.toIntArray(),parent.node.path.toIntArray(),
                subtree.removedSiblingIndex)?.toList()?:return false
            val expected=if(i==subtree.parentIndex)parentWithOneChildRemoved(prior.node)?:return false else prior.node
            if(item.node!=expected.copy(path=path))return false
        }
        // Every actual current source accounted for, including unrelated
        // passive and critical nodes. No other omission, replacement, extra,
        // reordering or geometry/role/payload drift.
        return seen.size==current.entries.size
    }

    private fun dragNode(n:AccessibilityNodeInfo,path:List<Int>):Node {
        val r=Rect();n.getBoundsInScreen(r)
        return Node(path,n.text?.toString(),n.contentDescription?.toString(),n.hintText?.toString(),r,n.isVisibleToUser,
            n.isEnabled,n.isClickable,n.isEditable,n.isFocused,n.isScrollable,
            n.isDismissable || n.actionList.any{it.id==AccessibilityNodeInfo.ACTION_DISMISS},
            n.actionList.any{it.id==AccessibilityNodeInfo.ACTION_CLICK},
            PostDragRole(n.className?.toString(),n.isLongClickable,n.actionList.map{it.id}.sorted(),n.childCount,n.isAccessibilityFocused,n.isFocusable))
    }
    private fun dragRole(a:Node,b:Node):Boolean =
        !a.postDragRole?.className.isNullOrBlank() && a.postDragRole?.className==b.postDragRole?.className &&
            a.postDragRole?.longClickable==b.postDragRole?.longClickable && a.editable==b.editable && a.enabled==b.enabled &&
            a.clickable==b.clickable && a.actionClick==b.actionClick && a.scrollable==b.scrollable && a.dismissable==b.dismissable
    private fun dragPayload(a:Node,b:Node):Boolean=a.text==b.text && a.desc==b.desc && a.hint==b.hint
    private fun dragExact(a:Node,b:Node):Boolean=dragRole(a,b) && dragPayload(a,b) &&
        a.postDragRole?.actions==b.postDragRole?.actions &&
        a.postDragRole?.childCount==b.postDragRole?.childCount &&
        a.postDragRole?.accessibilityFocused==b.postDragRole?.accessibilityFocused &&
        a.postDragRole?.inputFocusable==b.postDragRole?.inputFocusable && a.focused==b.focused && a.visible==b.visible &&
        LocalKeyboardAdmission.expectedSetText(a.editable,a.postDragRole?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true) &&
        LocalKeyboardAdmission.expectedSetText(b.editable,b.postDragRole?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true)
    // Compose ui 1.8.0 SemanticsNode.kt 421–466 creates the
    // nonmerging fake description child with only ContentDescription.
    // Android delegate 794–811 adds SET_SELECTION and both traversal
    // actions for nonempty iterable accessibility text even without
    // SemanticsActions.SetSelection (virtual accessibility cursor only);
    // 630–637 adds exactly one accessibility-focus variant matching
    // actual accessibility focus, distinct from input focus. No extras.
    // This permits *observing* that one capability on the positively
    // bound exact passive description child, never invoking selection
    // or broadening any other editing/click/scroll role.
    private fun passiveDragActionProof(n:Node,literal:String=LocalWorkoutField.THIRD_REPS.literal):JsonObject {
        val role=n.postDragRole;val actions=role?.actions.orEmpty()
        val basePassive=role!=null && !role.longClickable && !n.editable && !n.focused && !n.clickable &&
            !n.actionClick && !n.scrollable && !n.dismissable
        val exactDescriptionOnly=n.desc==literal && n.text.isNullOrEmpty() && n.hint.isNullOrEmpty()
        val fakeClass=role?.className=="android.view.View"
        val leaf=role?.childCount==0
        val selection=AccessibilityNodeInfo.ACTION_SET_SELECTION in actions
        val next=AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY in actions
        val previous=AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY in actions
        val a11yFocus=AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS in actions
        val clearA11yFocus=AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS in actions
        val actualA11yFocused=role?.accessibilityFocused==true
        val inputFocusable=role?.inputFocusable==true
        val inputFocusAction=actions.any{it==AccessibilityNodeInfo.ACTION_FOCUS || it==AccessibilityNodeInfo.ACTION_CLEAR_FOCUS}
        val expectedActions=setOf(AccessibilityNodeInfo.ACTION_SET_SELECTION,AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY,
            AccessibilityNodeInfo.ACTION_PREVIOUS_AT_MOVEMENT_GRANULARITY,AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS,
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS)
        val unknown=actions.count{it !in expectedActions}
        val setText=AccessibilityNodeInfo.ACTION_SET_TEXT in actions
        val click=actions.any{it in setOf(AccessibilityNodeInfo.ACTION_CLICK,AccessibilityNodeInfo.ACTION_LONG_CLICK)}
        val clipboard=actions.any{it in setOf(AccessibilityNodeInfo.ACTION_PASTE,AccessibilityNodeInfo.ACTION_CUT)}
        val dismiss=AccessibilityNodeInfo.ACTION_DISMISS in actions
        val scroll=actions.any{it in setOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
            android.R.id.accessibilityActionScrollUp,android.R.id.accessibilityActionScrollDown,
            android.R.id.accessibilityActionScrollLeft,android.R.id.accessibilityActionScrollRight)}
        val admitted=LocalKeyboardAdmission.passiveDescriptionActions(actions.size,actions.distinct().size==actions.size,
            basePassive,exactDescriptionOnly,fakeClass,leaf,selection,next,previous,setText,click,clipboard,dismiss,scroll,
            a11yFocus,clearA11yFocus,actualA11yFocused,inputFocusable,inputFocusAction,unknown)
        return obj("basePassiveRole" to JsonPrimitive(basePassive),"exactDescriptionOnly" to JsonPrimitive(exactDescriptionOnly),
            "fakeDescriptionClass" to JsonPrimitive(fakeClass),"leaf" to JsonPrimitive(leaf),
            "selectionAdvertised" to JsonPrimitive(selection),"nextTraversalAdvertised" to JsonPrimitive(next),
            "previousTraversalAdvertised" to JsonPrimitive(previous),"actionCount" to JsonPrimitive(actions.size),
            "uniqueActionIds" to JsonPrimitive(actions.distinct().size==actions.size),
            "accessibilityFocusAdvertised" to JsonPrimitive(a11yFocus),"clearAccessibilityFocusAdvertised" to JsonPrimitive(clearA11yFocus),
            "actualAccessibilityFocused" to JsonPrimitive(actualA11yFocused),"inputFocusable" to JsonPrimitive(inputFocusable),
            "inputFocusActionAdvertised" to JsonPrimitive(inputFocusAction),"unexpectedActionCount" to JsonPrimitive(unknown),
            "forbiddenSetText" to JsonPrimitive(setText),"forbiddenClickOrLongClick" to JsonPrimitive(click),
            "forbiddenClipboard" to JsonPrimitive(clipboard),"forbiddenDismiss" to JsonPrimitive(dismiss),
            "forbiddenScroll" to JsonPrimitive(scroll),"admitted" to JsonPrimitive(admitted),
            "reason" to str(if(!admitted)"rejected" else if(selection)"source-audited-description-traversal" else "no-selection-capability"))
    }
    private fun passiveDragLabel(n:Node,literal:String=LocalWorkoutField.THIRD_REPS.literal):Boolean=passiveDragActionProof(n,literal)["admitted"]==JsonPrimitive(true)
    private fun ownedDragNode(n:AccessibilityNodeInfo,window:Int):Boolean=
        n.windowId==window && n.packageName?.toString()==app.packageName
    private fun refreshedDragNode(n:AccessibilityNodeInfo,window:Int,deadline:Long) {
        check(SystemClock.elapsedRealtime()<deadline && ownedDragNode(n,window))
        val previous=AccessibilityNodeInfo.obtain(n)
        try{
            val refreshed=n.refresh()
            check(LocalKeyboardAdmission.retainedDragIdentity(previous,n,refreshed,ownedDragNode(n,window),true,1,true)){"Retained actual node refresh/identity failed"}
        }
        finally{previous.recycle()}
    }
    // Resolve indices from actual refreshed parents, preserving source
    // identity. Every visited relationship is reciprocal and unique.
    // An old index may never nominate a new source.
    private fun dragCurrentPath(n:AccessibilityNodeInfo,root:AccessibilityNodeInfo,list:AccessibilityNodeInfo,
        window:Int,deadline:Long,requireList:Boolean,forbiddenSource:AccessibilityNodeInfo?=null,
        observeActualAncestor:((AccessibilityNodeInfo)->Unit)?=null,
        observeMissingChild:((AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=null):List<Int> {
        val held=mutableListOf<AccessibilityNodeInfo>();val indices=mutableListOf<Int>()
        var child=AccessibilityNodeInfo.obtain(n);held+=child
        var listSeen=child==list
        try{
            refreshedDragNode(child,window,deadline)
            observeActualAncestor?.invoke(child)
            if(forbiddenSource!=null)check(child!=forbiddenSource)
            while(child!=root){
                check(indices.size<40)
                val parent=checkNotNull(child.parent);held+=parent
                refreshedDragNode(parent,window,deadline)
                observeActualAncestor?.invoke(parent)
                if(forbiddenSource!=null)check(parent!=forbiddenSource)
                check(held.dropLast(1).none{it==parent}){"Actual source ancestry cycle"}
                val count=parent.childCount;check(count in 1..2048)
                var matches=0;var index=-1
                for(i in 0 until count){
                    check(SystemClock.elapsedRealtime()<deadline)
                    val currentChild=parent.getChild(i)
                    if(currentChild==null)observeMissingChild?.invoke(child,parent,count,i,indices.size)
                    val candidate=checkNotNull(currentChild)
                    try{
                        check(ownedDragNode(candidate,window))
                        if(candidate==child){
                            refreshedDragNode(candidate,window,deadline)
                            check(candidate==child)
                            val back=checkNotNull(candidate.parent)
                            try{check(ownedDragNode(back,window) && back==parent)}finally{back.recycle()}
                            matches++;index=i
                        }
                    }finally{candidate.recycle()}
                }
                check(matches==1 && index>=0){"Actual source has no unique reciprocal parent index"}
                indices+=index;child=parent;listSeen=listSeen || child==list
            }
            check(child==root && (!requireList || listSeen))
            return indices.asReversed().toList()
        }finally{held.asReversed().forEach{it.recycle()}}
    }
    private fun retainDragSources(t:Tree,targets:Map<String,Node>,deadline:Long):Map<String,RetainedDragSource>{
        val kept=linkedMapOf<String,RetainedDragSource>()
        val root=appRoot(false,t.windowId)
        try{
            refreshedDragNode(root,t.windowId,deadline)
            check(targets["root"]?.path==emptyList<Int>())
            for((kind,target) in targets){
                val chain=mutableListOf(AccessibilityNodeInfo.obtain(root))
                try{
                    for(i in target.path){
                        val parent=chain.last();refreshedDragNode(parent,t.windowId,deadline)
                        check(i in 0 until parent.childCount)
                        val child=checkNotNull(parent.getChild(i));chain+=child
                        refreshedDragNode(child,t.windowId,deadline)
                        val back=checkNotNull(child.parent)
                        try{check(ownedDragNode(back,t.windowId) && back==parent)}finally{back.recycle()}
                    }
                    val n=chain.last();refreshedDragNode(n,t.windowId,deadline)
                    val actual=dragNode(n,target.path)
                    check(dragExact(actual,target) && actual.rect==target.rect && kept.values.none{it.source==n})
                    kept[kind]=RetainedDragSource(AccessibilityNodeInfo.obtain(n),target)
                }finally{chain.asReversed().forEach{it.recycle()}}
            }
            val boundRoot=checkNotNull(kept["root"]).source;val boundList=checkNotNull(kept["list"]).source
            check(root==boundRoot)
            for((kind,item) in kept){
                check(dragCurrentPath(item.source,boundRoot,boundList,t.windowId,deadline,kind !in setOf("root","list"))==item.original.path)
            }
            return kept
        }catch(e:Throwable){kept.values.forEach{it.source.recycle()};throw e}
        finally{root.recycle()}
    }
    private fun readRetainedDragSources(kept:Map<String,RetainedDragSource>,window:Int,deadline:Long,
        observeMissingChild:((String,AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=null):Map<String,FreshDragSource>{
        val all=linkedMapOf<String,FreshDragSource>()
        try{
            val root=checkNotNull(kept["root"]).source;val list=checkNotNull(kept["list"]).source
            for((kind,item) in kept){
                val fresh=AccessibilityNodeInfo.obtain(item.source)
                try{
                    refreshedDragNode(fresh,window,deadline)
                    check(LocalKeyboardAdmission.retainedDragIdentity(item.source,fresh,true,ownedDragNode(fresh,window),true,1,true) && all.values.none{it.source==fresh})
                    val missing:((AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=
                        observeMissingChild?.let{observer->{child,parent,count,index,depth->observer(kind,child,parent,count,index,depth)}}
                    val path=dragCurrentPath(fresh,root,list,window,deadline,kind !in setOf("root","list"),observeMissingChild=missing)
                    refreshedDragNode(fresh,window,deadline)
                    check(fresh==item.source)
                    all[kind]=FreshDragSource(dragNode(fresh,path),fresh)
                }catch(e:Throwable){fresh.recycle();throw e}
            }
            return all
        }catch(e:Throwable){all.values.forEach{it.source.recycle()};throw e}
    }
    // Independently enumerate the actual owned virtual tree. Refresh EACH
    // node before using childCount/indices; compare source equality and
    // child-parent reciprocity. No cache clearing, hidden IDs, reflection,
    // focus action, or new input. Duplicate/missing/foreign sources fail.
    private fun freshDragTree(kept:Map<String,RetainedDragSource>,window:Int,deadline:Long,
        imeAllowed:Boolean=false,labelKind:String="reps",labelField:LocalWorkoutField=LocalWorkoutField.THIRD_REPS,
        peripheralScan:ScopedPeripheralScan?=null):FreshDragTree {
        val sourceRoot=checkNotNull(kept["root"]).source
        val root=appRoot(imeAllowed,window);val nodes=mutableListOf<Node>()
        val seen=mutableSetOf<AccessibilityNodeInfo>();val found=linkedMapOf<String,Node>()
        var currentLabel:AccessibilityNodeInfo?=null;var transferred=false
        val observed=mutableListOf<ScopedOwnedSource>()
        fun refreshInEnumeration(n:AccessibilityNodeInfo,path:List<Int>,parent:AccessibilityNodeInfo?){
            val scoped=peripheralScan
            if(scoped==null){refreshedDragNode(n,window,deadline);return}
            check(SystemClock.elapsedRealtime()<deadline)
            val ownedBefore=ownedDragNode(n,window)
            val before=AccessibilityNodeInfo.obtain(n)
            try{
                fun diagnostic(refreshed:Boolean?,same:Boolean,ownedAfter:Boolean,known:Boolean=false,passive:Boolean=false,
                    outsideCritical:Boolean=false,reciprocalParent:Boolean=false,currentParentNonAction:Boolean=false,
                    independentChildRefresh:Boolean=false,uniqueChildIndex:Boolean=false,eligible:Boolean=false)=obj(
                    "depth" to JsonPrimitive(path.size),"ownedBefore" to JsonPrimitive(ownedBefore),
                    "refreshReturned" to (refreshed?.let{JsonPrimitive(it)}?:JsonNull),"sameActualSource" to JsonPrimitive(same),
                    "ownedAfter" to JsonPrimitive(ownedAfter),"knownPriorSource" to JsonPrimitive(known),
                    "sameKnownPassiveLeafRole" to JsonPrimitive(passive),"outsidePriorCriticalChains" to JsonPrimitive(outsideCritical),
                    "freshParentReciprocalChild" to JsonPrimitive(reciprocalParent),"currentParentNonAction" to JsonPrimitive(currentParentNonAction),
                    "independentChildRefreshTrue" to JsonPrimitive(independentChildRefresh),"uniqueActualChildIndex" to JsonPrimitive(uniqueChildIndex),
                    "eligibleReadOnlyDiscard" to JsonPrimitive(eligible)).let{proof->
                        if(!scoped.readback)proof else proof.with("mode" to str("INITIAL_INVALID_501_POST_ACTION"),
                            "priorSixChainProof" to JsonPrimitive(scoped.readbackProtected!=null),
                            "readbackCategory" to str(when{
                                !ownedBefore || !ownedAfter->"FOREIGN_OR_OWNERSHIP_CHANGED"
                                refreshed==null->"REFRESH_UNKNOWN"
                                !same || refreshed==true->"IDENTITY_OR_REFRESH_MISMATCH"
                                scoped.readbackAlreadyDiscarded->"SECOND_DISCARD_FORBIDDEN"
                                !known->"UNKNOWN_PRIOR_SOURCE"
                                !passive->"NOT_KNOWN_PASSIVE_LEAF"
                                !outsideCritical || scoped.readbackProtected==null->"PROTECTED_OR_UNKNOWN_CHAIN"
                                !scoped.allow->"SCOPE_NOT_ELIGIBLE"
                                eligible->"EXACT_PASSIVE_REBOUND"
                                else->"PARENT_CHILD_REPROOF_FAILED"
                            }))
                    }
                if(!ownedBefore){scoped.failure=diagnostic(null,false,false);error("Foreign actual source in scoped enumeration")}
                val refreshed=try{n.refresh()}catch(e:Throwable){scoped.failure=diagnostic(null,before==n,ownedDragNode(n,window));throw e}
                val same=before==n;val ownedAfter=ownedDragNode(n,window)
                if(LocalKeyboardAdmission.retainedDragIdentity(before,n,refreshed,ownedAfter,true,1,true))return
                scoped.failure=diagnostic(refreshed,same,ownedAfter)
                val prior=scoped.prior;val index=prior?.index(before)?:-1
                val priorNode=if(index>=0)prior?.entries?.get(index)else null
                val known=priorNode!=null && ownedDragNode(priorNode.source,window) && priorNode.source==n
                val focusChains=scoped.focusChains
                if(focusChains!=null && !refreshed && ownedBefore && same && ownedAfter && known){
                    scoped.failure=diagnostic(refreshed,same,ownedAfter,known)
                    val saved=checkNotNull(priorNode);val inventory=checkNotNull(prior)
                    val priorParent=saved.parentIndex?.let{inventory.entries[it]}
                    val membership=focusChains().mapValues{(_,chain)->index in chain}
                    val protected=membership.values.any{it}
                    val role=checkNotNull(saved.node.postDragRole)
                    fun category()=obj("priorBroadCritical" to JsonPrimitive(index in inventory.critical),
                        "priorActualProtectedChain" to JsonPrimitive(protected),"actualPriorEndpointChains" to JsonObject(membership.mapValues{JsonPrimitive(it.value)}),
                        "priorEditable" to JsonPrimitive(saved.node.editable),"priorClickable" to JsonPrimitive(saved.node.clickable),
                        "priorActionClick" to JsonPrimitive(saved.node.actionClick),"priorScrollable" to JsonPrimitive(saved.node.scrollable),
                        "priorDismissable" to JsonPrimitive(saved.node.dismissable),"priorFocused" to JsonPrimitive(saved.node.focused),
                        "priorLongClickable" to JsonPrimitive(role.longClickable),"priorInputFocusable" to JsonPrimitive(role.inputFocusable),
                        "priorChildCount" to JsonPrimitive(role.childCount),"priorActionCount" to JsonPrimitive(role.actions.size))
                    var parentIdentity=false;var parentExact=false;var uniqueIndex=false;var independentRefresh=false
                    var sourceExact=false;var parentReciprocal=false;var finalParentExact=false;var finalSourceExact=false
                    var actualCurrent:Node?=null
                    fun roleFlag(value:Boolean?)=value?.let{JsonPrimitive(it)}?:JsonNull
                    fun roleCount(value:Int?)=value?.let{JsonPrimitive(it)}?:JsonNull
                    fun proof(allowed:Boolean)=category().with("currentEditable" to roleFlag(actualCurrent?.editable),
                        "currentClickable" to roleFlag(actualCurrent?.clickable),"currentActionClick" to roleFlag(actualCurrent?.actionClick),
                        "currentScrollable" to roleFlag(actualCurrent?.scrollable),"currentDismissable" to roleFlag(actualCurrent?.dismissable),
                        "currentFocused" to roleFlag(actualCurrent?.focused),"currentLongClickable" to roleFlag(actualCurrent?.postDragRole?.longClickable),
                        "currentInputFocusable" to roleFlag(actualCurrent?.postDragRole?.inputFocusable),
                        "currentChildCount" to roleCount(actualCurrent?.postDragRole?.childCount),
                        "currentActionCount" to roleCount(actualCurrent?.postDragRole?.actions?.size),"depth" to JsonPrimitive(path.size),"refreshReturned" to JsonPrimitive(false),
                        "ownedBefore" to JsonPrimitive(ownedBefore),"sameActualSource" to JsonPrimitive(same),"ownedAfter" to JsonPrimitive(ownedAfter),
                        "knownPriorSource" to JsonPrimitive(known),"actualSamePriorParent" to JsonPrimitive(parentIdentity),
                        "freshParentExactPriorRolePayloadGeometry" to JsonPrimitive(parentExact),"uniqueCurrentReciprocalIndex" to JsonPrimitive(uniqueIndex),
                        "independentChildRefreshTrue" to JsonPrimitive(independentRefresh),"samePriorCurrentSourceRolePayloadGeometry" to JsonPrimitive(sourceExact),
                        "actualChildParentReciprocal" to JsonPrimitive(parentReciprocal),"finalFreshParentExact" to JsonPrimitive(finalParentExact),
                        "finalFreshSourceExact" to JsonPrimitive(finalSourceExact),"eligibleReadOnlyDiscard" to JsonPrimitive(allowed))
                    scoped.focusFailure=proof(false)
                    if(parent!=null && path.isNotEmpty() && priorParent!=null && priorParent.source==parent){
                        refreshedDragNode(parent,window,deadline);parentIdentity=parent==priorParent.source
                        parentExact=dragNode(parent,path.dropLast(1))==priorParent.node
                        scoped.focusFailure=proof(false)
                        if(parentIdentity && parentExact){
                            val count=parent.childCount;check(count in 1..2048)
                            var matched:AccessibilityNodeInfo?=null;var matches=0;var foundIndex=-1
                            try{
                                // Locate by actual source equality, never use
                                // the failed node's previous child index to
                                // nominate a different current input target.
                                for(j in 0 until count){
                                    check(SystemClock.elapsedRealtime()<deadline)
                                    val child=checkNotNull(parent.getChild(j))
                                    try{
                                        check(ownedDragNode(child,window))
                                        if(child==before){matches++;foundIndex=j;if(matched==null)matched=AccessibilityNodeInfo.obtain(child)}
                                    }finally{child.recycle()}
                                }
                                uniqueIndex=matches==1 && foundIndex==path.last() && path==saved.node.path
                                scoped.focusFailure=proof(false)
                                val again=matched
                                if(uniqueIndex && again!=null){
                                    val previous=AccessibilityNodeInfo.obtain(again)
                                    try{
                                        independentRefresh=again.refresh() && again==previous && again==before &&
                                            ownedDragNode(again,window) && SystemClock.elapsedRealtime()<deadline
                                    }finally{previous.recycle()}
                                    if(independentRefresh)actualCurrent=dragNode(again,path)
                                    sourceExact=independentRefresh && actualCurrent?.let{it==saved.node && dragExact(it,saved.node)}==true
                                    val back=if(sourceExact)again.parent else null
                                    try{
                                        if(back!=null){refreshedDragNode(back,window,deadline);parentReciprocal=back==parent && back==priorParent.source}
                                    }finally{back?.recycle()}
                                    scoped.focusFailure=proof(false)
                                    if(sourceExact && parentReciprocal){
                                        refreshedDragNode(parent,window,deadline);finalParentExact=parent==priorParent.source &&
                                            dragNode(parent,path.dropLast(1))==priorParent.node && parent.childCount==count
                                        refreshedDragNode(again,window,deadline)
                                        finalSourceExact=again==before && dragNode(again,path)==saved.node
                                        // Reprove current unique reciprocal
                                        // parent index after both refreshes.
                                        var finalMatches=0;var finalIndex=-1
                                        for(j in 0 until parent.childCount){
                                            check(SystemClock.elapsedRealtime()<deadline)
                                            val child=checkNotNull(parent.getChild(j))
                                            try{
                                                check(ownedDragNode(child,window))
                                                if(child==again){
                                                    refreshedDragNode(child,window,deadline)
                                                    val p=checkNotNull(child.parent)
                                                    try{refreshedDragNode(p,window,deadline);check(p==parent)}finally{p.recycle()}
                                                    finalMatches++;finalIndex=j
                                                }
                                            }finally{child.recycle()}
                                        }
                                        uniqueIndex=uniqueIndex && finalMatches==1 && finalIndex==foundIndex
                                        refreshedDragNode(parent,window,deadline)
                                        finalParentExact=finalParentExact && parent==priorParent.source &&
                                            dragNode(parent,path.dropLast(1))==priorParent.node && parent.childCount==count
                                        refreshedDragNode(again,window,deadline)
                                        actualCurrent=dragNode(again,path)
                                        finalSourceExact=finalSourceExact && again==before && actualCurrent==saved.node
                                        val lastBack=checkNotNull(again.parent)
                                        try{refreshedDragNode(lastBack,window,deadline);parentReciprocal=parentReciprocal && lastBack==parent}
                                        finally{lastBack.recycle()}
                                        val allowed=parentIdentity && parentExact && uniqueIndex && independentRefresh && sourceExact &&
                                            parentReciprocal && finalParentExact && finalSourceExact && SystemClock.elapsedRealtime()<deadline
                                        scoped.focusFailure=proof(allowed)
                                        if(allowed)throw ScopedFocusRefreshMiss(AccessibilityNodeInfo.obtain(again),checkNotNull(scoped.focusFailure))
                                    }
                                }
                            }finally{matched?.recycle()}
                        }else if(parentIdentity && !parentExact && saved.node.dismissable){
                            // The old exact-rebound branch above is unchanged.
                            // This alternative admits only a source-specific
                            // child-count decrement, never parent equality
                            // relaxed for arbitrary missing or dismissable nodes.
                            val now=dragNode(parent,path.dropLast(1))
                            val oldParent=priorParent.node
                            val exactDismissRole=priorDismissOnly(saved.node)
                            val subtree=focusDismissibleSubtree(inventory,index)
                            val allChains=focusChains()
                            val outside=membership.values.none{it} && subtree!=null &&
                                allChains.values.none{chain->subtree.rootIndex in chain || subtree.childIndex in chain}
                            val oldCount=oldParent.postDragRole?.childCount
                            val newCount=now.postDragRole?.childCount
                            val onlyCount=oldCount!=null && newCount!=null &&
                                LocalFocusDismissalAdmission.parentDelta(parentIdentity,now==parentWithOneChildRemoved(oldParent),
                                    oldCount,newCount,saved.node.path.lastOrNull()?:-1)
                            val samePriorSnapshot=path==saved.node.path && dragNode(before,path)==saved.node
                            val priorSubtreeOwned=subtree!=null && listOf(subtree.rootIndex,subtree.childIndex).all{
                                ownedDragNode(inventory.entries[it].source,window)}
                            val parentProof=if(exactDismissRole && subtree!=null && outside && onlyCount && samePriorSnapshot && priorSubtreeOwned)
                                runCatching{focusDismissalParentProof(inventory,subtree,parent,sourceRoot,checkNotNull(kept["list"]).source,window,deadline)}.getOrDefault(false)
                                else false
                            val admitted=LocalFocusDismissalAdmission.candidate(true,known && samePriorSnapshot && priorSubtreeOwned,
                                exactDismissRole,subtree!=null,outside,onlyCount,parentProof,parentProof,
                                scoped.focusSharedRecoveries,SystemClock.elapsedRealtime()<deadline)
                            scoped.focusDismissalFailure=obj("priorDismissOnlyRole" to JsonPrimitive(exactDismissRole),
                                "oneKnownPassiveChild" to JsonPrimitive(subtree!=null),"outsideAllSixPriorChains" to JsonPrimitive(outside),
                                "priorSubtreeOwned" to JsonPrimitive(priorSubtreeOwned),"samePriorSourceSnapshot" to JsonPrimitive(samePriorSnapshot),
                                "sameRefreshedParent" to JsonPrimitive(parentIdentity),"parentPathSame" to JsonPrimitive(now.path==oldParent.path),
                                "parentBoundsSame" to JsonPrimitive(now.rect==oldParent.rect),"parentPayloadSame" to JsonPrimitive(dragPayload(now,oldParent)),
                                "parentRoleSame" to JsonPrimitive(dragRole(now,oldParent)),"parentActionsSame" to JsonPrimitive(now.postDragRole?.actions==oldParent.postDragRole?.actions),
                                "priorChildCount" to (oldCount?.let{JsonPrimitive(it)}?:JsonNull),"currentChildCount" to (newCount?.let{JsonPrimitive(it)}?:JsonNull),
                                "onlyExactChildCountDecrement" to JsonPrimitive(onlyCount),"freshReciprocalOrderedSurvivorsExact" to JsonPrimitive(parentProof),
                                "candidateReadOnlyDiscard" to JsonPrimitive(admitted))
                            if(admitted)throw ScopedFocusDismissalMiss(index,obj("knownOwnSameSourceRefreshFalse" to JsonPrimitive(true),
                                "priorDismissOnlyRole" to JsonPrimitive(true),"oneKnownPassiveChild" to JsonPrimitive(true),
                                "outsideAllSixPriorChains" to JsonPrimitive(true),"sameActualRefreshedParent" to JsonPrimitive(true),
                                "soleExactChildCountDecrement" to JsonPrimitive(true),"freshReciprocalOrderedSurvivorsExact" to JsonPrimitive(true),
                                "finalParentReprovedExact" to JsonPrimitive(true),"priorChildCount" to JsonPrimitive(checkNotNull(oldCount)),
                                "currentChildCount" to JsonPrimitive(checkNotNull(newCount))))
                        }
                    }
                    // A missing, replaced, unrefreshed or changed source is
                    // never silently skipped or retried as another node.
                    error("Exact initial FOCUS source could not be independently reacquired")
                }
                val passive=known && same && ownedAfter && (if(scoped.readback)peripheralPassiveLeaf(checkNotNull(priorNode).node)
                    else samePeripheralRole(checkNotNull(priorNode).node,dragNode(n,path)))
                val outside=known && index !in checkNotNull(prior).critical && kept.values.none{it.source==n} &&
                    (!scoped.readback || scoped.readbackProtected?.let{index !in it}==true)
                var reciprocal=false;var currentParentNonAction=false;var independentChildRefresh=false;var uniqueChildIndex=false
                var readbackCount:Int?=null;var readbackIndex:Int?=null
                scoped.failure=diagnostic(refreshed,same,ownedAfter,known,passive,outside)
                if(scoped.allow && !refreshed && ownedBefore && same && ownedAfter && known && passive && outside && parent!=null && path.isNotEmpty()){
                    val priorParent=priorNode?.parentIndex?.let{checkNotNull(prior).entries[it]}
                    if(priorParent!=null && priorParent.source==parent && nonActionParent(priorParent.node) &&
                        (!scoped.readback || checkNotNull(priorNode).node.path==path && priorParent.node.path==path.dropLast(1))){
                        refreshedDragNode(parent,window,deadline)
                        val parentNow=dragNode(parent,path.dropLast(1))
                        currentParentNonAction=nonActionParent(parentNow) && dragRole(priorParent.node,parentNow) &&
                            priorParent.node.postDragRole?.actions==parentNow.postDragRole?.actions
                        val i=path.last();val childCount=parent.childCount
                        if(currentParentNonAction && childCount in 1..2048 && i in 0 until childCount &&
                            (!scoped.readback || priorParent.node.postDragRole?.childCount==childCount && parentNow.postDragRole?.childCount==childCount)){
                            val again=parent.getChild(i)
                            try{
                                if(again!=null && again==n && ownedDragNode(again,window)){
                                    // A reacquired child can still be a cached
                                    // node. Prove a separate successful actual
                                    // provider refresh and exact source, never
                                    // use the failed object's cached role.
                                    check(SystemClock.elapsedRealtime()<deadline)
                                    val childBefore=AccessibilityNodeInfo.obtain(again)
                                    try{
                                        independentChildRefresh=again.refresh() && again==childBefore && again==n && ownedDragNode(again,window) &&
                                            SystemClock.elapsedRealtime()<deadline
                                    }finally{childBefore.recycle()}
                                    if(independentChildRefresh && samePeripheralRole(checkNotNull(priorNode).node,dragNode(again,path))){
                                        val back=again.parent
                                        try{reciprocal=back!=null && back==parent && ownedDragNode(back,window)}finally{back?.recycle()}
                                        // Re-read actual parent and count the
                                        // exact current reciprocal child index.
                                        refreshedDragNode(parent,window,deadline)
                                        val lastParent=dragNode(parent,path.dropLast(1))
                                        currentParentNonAction=nonActionParent(lastParent) && dragRole(parentNow,lastParent) &&
                                            parentNow.postDragRole?.actions==lastParent.postDragRole?.actions
                                        val finalCount=parent.childCount
                                        if(currentParentNonAction && finalCount in 1..2048 && i in 0 until finalCount &&
                                            (!scoped.readback || finalCount==childCount && lastParent.postDragRole?.childCount==finalCount)){
                                            var matches=0;var actualIndex=-1
                                            for(j in 0 until finalCount){
                                                check(SystemClock.elapsedRealtime()<deadline)
                                                val child=checkNotNull(parent.getChild(j))
                                                try{
                                                    check(ownedDragNode(child,window))
                                                    if(child==again){
                                                        val back=checkNotNull(child.parent)
                                                        try{check(back==parent && ownedDragNode(back,window))}finally{back.recycle()}
                                                        matches++;actualIndex=j
                                                    }
                                                }finally{child.recycle()}
                                            }
                                            uniqueChildIndex=matches==1 && actualIndex==i
                                            if(scoped.readback && uniqueChildIndex){readbackCount=finalCount;readbackIndex=actualIndex}
                                        }
                                    }
                                }
                            }finally{again?.recycle()}
                        }
                    }
                }
                val eligible=LocalKeyboardAdmission.peripheralRefreshDiscard(scoped.allow,!refreshed,ownedBefore,same,ownedAfter,
                    known,passive,outside,reciprocal,currentParentNonAction,independentChildRefresh,uniqueChildIndex)
                val receipt=diagnostic(refreshed,same,ownedAfter,known,passive,outside,reciprocal,currentParentNonAction,
                    independentChildRefresh,uniqueChildIndex,eligible)
                scoped.failure=receipt
                if(eligible){
                    if(scoped.readback){
                        val count=checkNotNull(readbackCount);val childIndex=checkNotNull(readbackIndex)
                        val elapsed=SystemClock.elapsedRealtime()-(deadline-5000L)
                        check(!scoped.readbackAlreadyDiscarded && scoped.readbackProtected!=null && index !in scoped.readbackProtected &&
                            count in 1..2048 && childIndex in 0 until count && path.size in 1..40 && elapsed in 0L until 5000L)
                        throw ScopedReadbackPassiveMiss(index,obj("mode" to str("INITIAL_INVALID_501_POST_ACTION"),"providerProof" to receipt,
                            "priorCompletePassiveLeafOutsideAllSixChains" to JsonPrimitive(true),"samePriorParentPathIndexCount" to JsonPrimitive(true),
                            "priorInventoryCount" to JsonPrimitive(checkNotNull(prior).entries.size),"parentChildCount" to JsonPrimitive(count),
                            "childIndex" to JsonPrimitive(childIndex),"depth" to JsonPrimitive(path.size),"discardElapsedMs" to JsonPrimitive(elapsed)))
                    }
                    throw ScopedPeripheralMiss(AccessibilityNodeInfo.obtain(n),receipt)
                }
                error("Retained actual node refresh/identity failed")
            }finally{before.recycle()}
        }
        try{
            refreshInEnumeration(root,emptyList(),null);check(root==sourceRoot)
            val rootRect=Rect();root.getBoundsInScreen(rootRect)
            fun walk(n:AccessibilityNodeInfo,path:List<Int>,parent:AccessibilityNodeInfo?){
                check(path.size<=40 && nodes.size<2048 && SystemClock.elapsedRealtime()<deadline)
                refreshInEnumeration(n,path,parent)
                if(parent!=null){
                    val back=checkNotNull(n.parent)
                    try{check(ownedDragNode(back,window) && back==parent)}finally{back.recycle()}
                }
                val identity=AccessibilityNodeInfo.obtain(n)
                if(!seen.add(identity)){identity.recycle();error("Duplicate actual source in owned enumeration")}
                val node=dragNode(n,path);nodes+=node
                if(peripheralScan!=null){
                    val parentIndex=parent?.let{p->observed.indexOfFirst{it.source==p}.also{check(it>=0)}}
                    observed+=ScopedOwnedSource(identity,node,parentIndex)
                }
                if(parent!=null && parent==checkNotNull(kept[labelKind]).source && labelField.exact(node)){
                    check(currentLabel==null);currentLabel=AccessibilityNodeInfo.obtain(n)
                }
                val hit=kept.entries.filter{it.value.source==n}
                check(hit.size<=1);hit.singleOrNull()?.let{check(found.put(it.key,node)==null)}
                val count=n.childCount;check(count in 0..2048)
                for(i in 0 until count){
                    val child=checkNotNull(n.getChild(i))
                    try{walk(child,path+i,n)}finally{child.recycle()}
                }
            }
            walk(root,emptyList(),null)
            check(found.keys==kept.keys){"Missing retained exact source in refreshed owned enumeration"}
            val windows=automation.windows.map{w->try{val b=Rect();w.getBoundsInScreen(b)
                Window(w.id,w.layer,w.type,w.isActive,w.isFocused,b)}finally{w.recycle()}}
            val result=FreshDragTree(Tree(window,rootRect,nodes,windows),found,nodes.size,currentLabel)
            if(peripheralScan!=null && observed.size<=256){
                // Source/ancestor membership comes from the positively
                // reciprocal actual enumeration, never from guessed paths.
                val critical=mutableSetOf<Int>()
                for((i,item) in observed.withIndex()){
                    val n=item.node
                    if(kept.values.any{it.source==item.source} || n.editable || n.focused || n.clickable || n.actionClick ||
                        n.dismissable || n.scrollable || LocalWorkoutField.THIRD_LOAD.exact(n) || LocalWorkoutField.THIRD_REPS.exact(n)){
                        var at:Int?=i
                        while(at!=null){val idx=checkNotNull(at);critical.add(idx);at=observed[idx].parentIndex}
                    }
                }
                val copies=mutableListOf<ScopedOwnedSource>()
                try{
                    for(item in observed)copies+=item.copy(source=AccessibilityNodeInfo.obtain(item.source))
                    peripheralScan.next=ScopedOwnedInventory(copies,critical)
                }catch(e:Throwable){copies.forEach{it.source.recycle()};throw e}
            }
            transferred=true;return result
        }finally{if(!transferred)currentLabel?.recycle();seen.forEach{it.recycle()};root.recycle()}
    }
    // Exact passive current label under the same retained editable.
    // Two independent current reads identify the SAME unique immediate
    // child source. A new passive representation must also be fully in
    // the list. A pre-existing separate label is never replaced.
    private fun currentPassiveRepsLabel(parentSource:AccessibilityNodeInfo,enumerated:AccessibilityNodeInfo,
        expected:Node,window:Int,deadline:Long,listRect:Rect,requireFullList:Boolean,
        key:LocalWorkoutField=LocalWorkoutField.THIRD_REPS):Boolean {
        val parent=AccessibilityNodeInfo.obtain(parentSource)
        try{
            refreshedDragNode(parent,window,deadline);check(parent==parentSource)
            val p=Rect();parent.getBoundsInScreen(p);var matches=0;var exact=false
            val count=parent.childCount;check(count in 1..2048)
            for(i in 0 until count){
                val child=checkNotNull(parent.getChild(i))
                try{
                    refreshedDragNode(child,window,deadline)
                    val back=checkNotNull(child.parent)
                    try{check(ownedDragNode(back,window) && back==parent)}finally{back.recycle()}
                    val n=dragNode(child,expected.path.dropLast(1)+i)
                    if(key.exact(n)){
                        matches++
                        exact=child==enumerated && n.path==expected.path && dragExact(n,expected) && n.rect==expected.rect &&
                            passiveDragLabel(n,key.literal) && visibleIntersection(n.rect,p,listRect)!=null && contained(n.rect,p) &&
                            (!requireFullList || contained(n.rect,listRect))
                    }
                }finally{child.recycle()}
            }
            return matches==1 && exact
        }finally{parent.recycle()}
    }
    private fun currentDirectRepsLabel(parentSource:AccessibilityNodeInfo,expected:Node,held:HeldDragLabel,
        window:Int,deadline:Long):Boolean{
        val parent=AccessibilityNodeInfo.obtain(parentSource)
        try{
            refreshedDragNode(parent,window,deadline);check(parent==parentSource)
            if(parent!=held.source || held.passive)return false
            val actual=dragNode(parent,expected.path)
            if(!dragExact(actual,expected) || actual.rect!=expected.rect || actual.desc!=LocalWorkoutField.THIRD_REPS.literal)return false
            val count=parent.childCount;check(count in 0..2048)
            for(i in 0 until count){
                val child=checkNotNull(parent.getChild(i))
                try{
                    refreshedDragNode(child,window,deadline)
                    val back=checkNotNull(child.parent)
                    try{check(ownedDragNode(back,window) && back==parent)}finally{back.recycle()}
                    if(LocalWorkoutField.THIRD_REPS.exact(dragNode(child,expected.path+i)))return false
                }finally{child.recycle()}
            }
            return true
        }finally{parent.recycle()}
    }
    // Complete final/armed revalidation from the retained sources, not
    // a check of load alone. Compare each exact current payload, action,
    // role, value, focus, index and rect. The label source is still held
    // through the final ordinary physical-target resolver.
    private fun verifiedDragStableKey(t:Tree,expected:Map<String,Node>,kept:Map<String,RetainedDragSource>,
        label:Node,held:HeldDragLabel,deadline:Long):DragStableKey {
        val direct=readRetainedDragSources(kept,t.windowId,deadline)
        try{
            check(direct.keys==kept.keys && expected.keys==kept.keys)
            for((kind,item) in direct){
                val target=checkNotNull(expected[kind])
                check(LocalKeyboardAdmission.retainedDragIdentity(checkNotNull(kept[kind]).source,item.source,true,
                    ownedDragNode(item.source,t.windowId),true,1,dragExact(item.node,target)) && item.node==target)
            }
            val root=checkNotNull(direct["root"]);val list=checkNotNull(direct["list"]);val reps=checkNotNull(direct["reps"])
            check(root.node.rect==t.rootBounds && list.node==t.listNode() && t.nodes.single{LocalWorkoutField.THIRD_REPS.exact(it)}==label)
            val focused=t.nodes.filter{it.focused}
            check((focused.isEmpty() && !reps.node.focused || focused.singleOrNull()==reps.node && reps.node.focused) &&
                retainedActualFocus(root.source,reps.source,t.windowId,deadline,reps.node.focused))
            val labelVerified=if(held.passive){
                check(label.path.size==reps.node.path.size+1 && label.path.dropLast(1)==reps.node.path && passiveDragLabel(label))
                val old=direct["repsLabel"]
                (if(held.mode=="retained-passive")old!=null && old.source==held.source && old.node==label else old==null) &&
                    currentPassiveRepsLabel(reps.source,held.source,label,t.windowId,deadline,list.node.rect,
                        held.mode=="same-parent-passive-now")
            }else label.path==reps.node.path && currentDirectRepsLabel(reps.source,label,held,t.windowId,deadline)
            check(labelVerified)
            return DragStableKey(direct.mapValues{it.value.node},label,held.mode,held.source)
        }finally{direct.values.forEach{it.source.recycle()}}
    }
    // A pre-tap passive label is held apart from the root/list/editable.
    // The later genuine focus representation is not required to keep
    // this child in the retained-source map.
    private fun correctionPassiveAgrees(t:Tree,field:FocusedWorkoutField,hand:LocalInvalidLoadHandoff,deadline:Long):Boolean{
        val held=hand.correctionPreLabel?:return field.direct
        if(hand.edit!=LocalLoadEdit.CORRECTION || field.direct || field.label!=held.original || field.key!=LocalWorkoutField.THIRD_LOAD)return false
        val root=checkNotNull(hand.sources["root"]);val load=checkNotNull(hand.sources["load"])
        if(!currentPassiveRepsLabel(load.source,held.source,field.label,t.windowId,deadline,t.listViewport(),true,LocalWorkoutField.THIRD_LOAD) ||
            !retainedActualFocus(root.source,load.source,t.windowId,deadline,field.parent.focused,"501"))return false
        val current=AccessibilityNodeInfo.obtain(load.source)
        try{
            refreshedDragNode(current,t.windowId,deadline)
            return current==load.source && dragNode(current,field.parent.path)==field.parent
        }finally{current.recycle()}
    }
    private fun ordinaryDragSourceAgrees(t:Tree,target:Node,kept:Map<String,RetainedDragSource>,deadline:Long):Boolean{
        val root=appRoot(false,t.windowId);val chain=mutableListOf(root)
        try{
            refreshedDragNode(root,t.windowId,deadline);check(root==checkNotNull(kept["root"]).source)
            for(i in target.path){
                val parent=chain.last();refreshedDragNode(parent,t.windowId,deadline)
                check(i in 0 until parent.childCount)
                val child=checkNotNull(parent.getChild(i));chain+=child;refreshedDragNode(child,t.windowId,deadline)
                val back=checkNotNull(child.parent)
                try{check(ownedDragNode(back,t.windowId) && back==parent)}finally{back.recycle()}
            }
            val n=chain.last();refreshedDragNode(n,t.windowId,deadline)
            val node=dragNode(n,target.path)
            return LocalKeyboardAdmission.retainedDragIdentity(checkNotNull(kept["load"]).source,n,true,
                ownedDragNode(n,t.windowId),chain.any{it==checkNotNull(kept["list"]).source},1,
                dragExact(node,target)) && node.rect==target.rect
        }finally{chain.asReversed().forEach{it.recycle()}}
    }
    private fun retainedActualFocus(root:AccessibilityNodeInfo,reps:AccessibilityNodeInfo,
        window:Int,deadline:Long,expected:Boolean,expectedValue:String="10"):Boolean {
        check(expectedValue=="10" || expectedValue=="501")
        val actualRoot=appRoot(false,window)
        try{
            refreshedDragNode(actualRoot,window,deadline);check(actualRoot==root)
            val focus=actualRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            try{
                if(!expected)return focus==null
                if(focus==null)return false
                refreshedDragNode(focus,window,deadline)
                return focus==reps && focus.isFocused && focus.isEditable && focus.isVisibleToUser && focus.isEnabled &&
                    focus.text?.toString()==expectedValue
            }finally{focus?.recycle()}
        }finally{actualRoot.recycle()}
    }
    private data class LocalModalKey(val root:Rect,val nativeBounds:Rect,val windowBounds:Rect,
        val confirm:StableButton,val cancel:StableButton,val titlePath:List<Int>,val titleRect:Rect,
        val fieldPath:List<Int>,val fieldRect:Rect)
    private data class LocalModalSnapshot(val tree:Tree,val control:ResolvedButton,val geometry:JsonObject,val key:LocalModalKey)
    private fun physicalFirstEditableRole(n:Node):Boolean{
        val role=n.postDragRole?:return false
        return n.visible && n.enabled && n.editable && n.clickable && n.actionClick && !n.scrollable && !n.dismissable &&
            role.actions.contains(AccessibilityNodeInfo.ACTION_SET_TEXT) && role.actions.none{it in setOf(
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD,AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
                android.R.id.accessibilityActionScrollUp,android.R.id.accessibilityActionScrollDown,
                android.R.id.accessibilityActionScrollLeft,android.R.id.accessibilityActionScrollRight,AccessibilityNodeInfo.ACTION_DISMISS)}
    }
    private data class OrdinaryActualField(val sameSource:Boolean,val exactRoleAndLabel:Boolean,val sameFocus:Boolean,val noFocus:Boolean)
    private fun actualOrdinaryTypedField(t:Tree,field:FocusedWorkoutField,origin:LocalOrdinaryTypedOrigin,
        pre:FieldTapTarget,key:LocalWorkoutField,value:String,deadline:Long):OrdinaryActualField=
        actualBoundOrdinaryField(t,field,origin.rootSource,origin.fieldSource,origin.physicalFirst?.listSource,pre,key,value,deadline)
    private fun actualBoundOrdinaryField(t:Tree,field:FocusedWorkoutField,rootSource:AccessibilityNodeInfo,
        fieldSource:AccessibilityNodeInfo,physicalListSource:AccessibilityNodeInfo?,
        pre:FieldTapTarget,key:LocalWorkoutField,value:String?,deadline:Long):OrdinaryActualField{
        val workoutWindow=pre.windowId
        val root=appRoot(true,workoutWindow);val chain=mutableListOf(root)
        try{
            refreshedDragNode(root,workoutWindow,deadline)
            val rootRect=Rect();root.getBoundsInScreen(rootRect)
            check(root==rootSource && rootRect==t.rootBounds)
            for(i in field.parent.path){
                val parent=chain.last()
                check(i in 0 until parent.childCount)
                val child=checkNotNull(parent.getChild(i));chain+=child
                refreshedDragNode(child,workoutWindow,deadline)
                val back=checkNotNull(child.parent)
                try{check(back==parent && ownedDragNode(back,workoutWindow))}finally{back.recycle()}
            }
            val node=chain.last()
            val current=dragNode(node,field.parent.path)
            val exactList=if(physicalListSource==null)true else {
                val list=t.listNode();val actual=chain.getOrNull(list.path.size)
                actual!=null && actual==physicalListSource && field.parent.path.take(list.path.size)==list.path && dragNode(actual,list.path)==list
            }
            val originalGeometry=if(physicalListSource==null)current.rect==pre.rect else physicalImeVerticalGeometry(pre.rect,current.rect)
            val source=node==fieldSource && current.path==pre.path && originalGeometry && exactList
            val role=dragExact(current,field.parent) && current.rect==field.parent.rect && current.text==value &&
                current.editable && current.enabled && current.visible && current.clickable && current.actionClick &&
                (physicalListSource==null || physicalFirstEditableRole(current))
            val exactLabel=if(field.direct)current.desc==key.literal else {
                val label=checkNotNull(node.getChild(field.label.path.last()))
                try{
                    refreshedDragNode(label,workoutWindow,deadline)
                    val parent=checkNotNull(label.parent)
                    try{check(parent==node && ownedDragNode(parent,workoutWindow))}finally{parent.recycle()}
                    val actual=dragNode(label,field.label.path)
                    dragExact(actual,field.label) && actual.rect==current.rect &&
                        passiveDragLabel(actual,key.literal)
                }finally{label.recycle()}
            }
            val focus=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            try{
                if(focus==null)return OrdinaryActualField(source,role && exactLabel,false,!current.focused)
                refreshedDragNode(focus,workoutWindow,deadline)
                val same=focus==node && focus==fieldSource && current.focused && focus.isFocused &&
                    focus.isEditable && focus.isEnabled && focus.isVisibleToUser && focus.text?.toString()==value &&
                    focus.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}
                return OrdinaryActualField(source,role && exactLabel,same,false)
            }finally{focus?.recycle()}
        }finally{chain.asReversed().forEach{it.recycle()}}
    }
    private fun setFocusedText(target:Node,value:String,windowId:Int,workout:FocusedWorkoutField?=null,
        beforeWorkoutAction:((AccessibilityNodeInfo,AccessibilityNodeInfo)->Unit)?=null,
        onWorkoutAction:((AccessibilityNodeInfo,AccessibilityNodeInfo)->Unit)?=null,finalOwned:(()->Boolean)?=null){
        val root=appRoot(true,windowId);val chain=mutableListOf(root)
        try {
            check(root.windowId==windowId)
            if(workout!=null)check(root.packageName?.toString()==app.packageName && workout.windowId==windowId)
            for(i in target.path){
                val child=checkNotNull(chain.last().getChild(i));chain+=child
                if(workout!=null)check(child.packageName?.toString()==app.packageName && child.windowId==windowId)
            }
            val node=chain.last();val rect=Rect();node.getBoundsInScreen(rect)
            check(node.isEditable && node.isFocused && node.isVisibleToUser && node.isEnabled && rect==target.rect)
            if(workout!=null){
                check(workout.parent.path==target.path && workout.parent.rect==rect &&
                    node.isClickable && !node.isScrollable &&
                    node.actionList.any{it.id==AccessibilityNodeInfo.ACTION_CLICK} &&
                    node.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT})
                if(workout.direct)check(node.contentDescription?.toString()==workout.key.literal)
                else {
                    check(workout.label.path.dropLast(1)==target.path && workout.label.path.size==target.path.size+1)
                    val label=checkNotNull(node.getChild(workout.label.path.last()))
                    try {
                        val labelRect=Rect();label.getBoundsInScreen(labelRect)
                        check(label.packageName?.toString()==app.packageName && label.windowId==windowId &&
                            labelRect==rect && labelRect==workout.label.rect &&
                            label.contentDescription?.toString()==workout.key.literal &&
                            label.isVisibleToUser && label.isEnabled && !label.isEditable && !label.isFocused &&
                            !label.isClickable && !label.isScrollable && !label.isDismissable &&
                            label.actionList.none{it.id==AccessibilityNodeInfo.ACTION_CLICK || it.id==AccessibilityNodeInfo.ACTION_DISMISS})
                    }finally{label.recycle()}
                }
                check(checkNotNull(finalOwned).invoke()){"Exact owned workout changed before focused text input"}
            }
            if(beforeWorkoutAction!=null){check(workout!=null);beforeWorkoutAction(root,node)}
            check(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value)}))
            if(onWorkoutAction!=null){check(workout!=null);onWorkoutAction(root,node)}
        }finally{chain.asReversed().forEach{it.recycle()}}
    }
    /** Accessibility paging changes only how the list is scrolled; taps, clock,
     * alert, keyboard, draft and save assertions stay the same. Admitted in the
     * isolated local variant and in the installed release journey, and only
     * after the exact package, build and arguments of one of them are proven. */
    private val admittedVenue by lazy{checkNativeTimerQaVenue(app);true}
    @Before fun consent(){
        checkNativeTimerQaVenue(app)
        check(androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName,0))==5L)
    }
    @Test fun verifyTimerRealClock()=verifyRealClock(normalProbe=false)
    @Test fun verifyTimerNormalProbe()=verifyRealClock(normalProbe=true)
    @Test fun verifyTimerDefaultFocused() {
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA)
        check(InstrumentationRegistry.getArguments().getString("gymLocalTimerScenario")=="default-focused")
        verifyRealClock(normalProbe=false,focusedDefault=true)
    }
    private fun verifyRealClock(normalProbe:Boolean,focusedDefault:Boolean=false){
        if(focusedDefault)check(!normalProbe && checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA &&
            InstrumentationRegistry.getArguments().getString("gymLocalTimerScenario")=="default-focused")
        val fixture=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
        val uid=fixture.getValue("uid").jsonPrimitive.content;val original=fixture.getValue("capture").jsonPrimitive.content
        val routine=fixture.getValue("routine").jsonPrimitive.content
        check(fixture.getValue("email").jsonPrimitive.content.matches(Regex("gym-android-pilot-[a-f0-9]{32}@example\\.invalid")) &&
            app.auth.account?.uid==uid && app.auth.account?.email==fixture.getValue("email").jsonPrimitive.content)
        val preparedFile=File(app.filesDir,"native-live-qa-timer-prepared.json")
        val preparedBytes=preparedFile.readBytes()
        val prepared=json.parseToJsonElement(preparedFile.readText()).jsonObject
        val capture=prepared.getValue("captureId").jsonPrimitive.content;java.util.UUID.fromString(capture)
        val originalHash=prepared.getValue("originalHash").jsonPrimitive.content
        val priorDefault=prepared.getValue("restoreDefault").jsonPrimitive.content;val priorLast=prepared.getValue("restoreLast").jsonPrimitive.content
        val originalFile=File(app.filesDir,"native-live-qa-expected.json");val frozenOriginal=originalFile.readBytes()
        check(capture!=original && priorDefault=="60" && priorLast=="60" && android.os.Process.myPid()!=prepared.getValue("layoutProcess").jsonPrimitive.int)
        check(json.parseToJsonElement(originalFile.readText()).jsonObject["fieldsHash"]==str(originalHash))
        fun confirmed()=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        fun draft()=checkNotNull(app.database.draft(uid))
        fun row(set:Int)=draft().getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[set].jsonObject
        val navigationArgument=InstrumentationRegistry.getArguments().getString("gymLocalNavigationMode")
        val accessibilityNavigation=navigationArgument!=null
        if(accessibilityNavigation)check(navigationArgument=="accessibility-page" && !normalProbe &&
            admittedVenue)
        // The installed release only borrows the paging. It types as a person
        // does, exactly as before: real tap, real keyboard, visible value and
        // saved draft. Following each accessibility node's identity while
        // typing belongs to the mandatory local gate.
        val strictLocalInput=accessibilityNavigation && BuildConfig.LOCAL_TIMER_QA
        if(focusedDefault)check(accessibilityNavigation)
        val accessibilityScope=if(accessibilityNavigation)app.auth.scope().also{check(it.uid==uid)} else null
        val preparedDraft=draft()
        val preparedSerialized=preparedDraft.toString()
        val preparedHash=prepared.getValue("draftHash").jsonPrimitive.content
        check(hash(preparedDraft)==preparedHash && preparedDraft["captureId"]==str(capture) &&
            preparedDraft["userId"]==str(uid) && preparedDraft["routineId"]==str(routine) && preparedDraft["submitted"]==JsonPrimitive(false))
        check(confirmed()==mapOf(original to originalHash) && app.repository.routines(uid,false).single().id==routine && app.database.pending(uid).isEmpty() &&
            app.timer.state()==null && app.database.setting(uid,"rest.default.duration")=="12" && app.database.local("language")=="es" && app.database.local("theme")=="dark")
        val layoutReport=File(app.filesDir,"native-live-qa-timer-multi.json")
        val normalReport=File(app.filesDir,"native-live-qa-timer-normal-probe.json")
        val reportFile=if(focusedDefault)File(app.filesDir,"native-local-default-focused.json") else if(normalProbe)normalReport else layoutReport
        var report=json.parseToJsonElement(layoutReport.readText()).jsonObject
        check(report["stage"]==str("layout-verified") && report["longActiveRowTextFit"]==JsonPrimitive(true) &&
            report["activeRowCounterWidthStable"]==JsonPrimitive(true) && report["preparatoryTimerCancelled"]==JsonPrimitive(true))
        if(!normalProbe && !focusedDefault){
            val restored=json.parseToJsonElement(normalReport.readText()).jsonObject
            check(restored["cleanupVerified"]==JsonPrimitive(true) && restored["preparedHashRestored"]==JsonPrimitive(true) &&
                restored["serializedDraftRestored"]==JsonPrimitive(true) && restored["testProcess"]==report["testProcess"] &&
                restored.getValue("realTestProcess").jsonPrimitive.int!=android.os.Process.myPid())
        }
        // The additional normal-display diagnostic reuses ONLY this
        // disposable unsent synthetic prepared capture. Its exact local
        // snapshot is frozen before the ordinary UI changes the measurement.
        val probeScope=if(normalProbe)app.auth.scope() else null
        val probeDefault=if(normalProbe)app.database.setting(uid,"rest.default.duration") else null
        val probeLegacy=if(normalProbe)app.database.setting(uid,"rest.duration") else null
        fun routineHashes()=app.repository.routines(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        val probeRoutines=if(normalProbe)routineHashes() else null
        val frozenLayoutReport=if(normalProbe)layoutReport.readBytes() else null
        if(normalProbe)check(probeScope?.uid==uid && probeDefault=="12" && probeLegacy?.toLongOrNull()?.let{it in 1L..86400L}==true &&
            probeRoutines?.keys==setOf(routine))
        val focusedStateFile=File(app.filesDir,"native-local-default-state.json")
        val focusedScope=if(focusedDefault)app.auth.scope() else null
        val focusedRoutines=if(focusedDefault)routineHashesForDefault(uid) else null
        if(focusedDefault){
            check(!focusedStateFile.exists() && focusedScope?.uid==uid)
            focusedStateFile.writeText(obj("owner" to str(uid),"capture" to str(capture),"routine" to str(routine),
                "original" to str(original),"originalHash" to str(originalHash),"draft" to str(preparedSerialized),
                "default" to str(app.database.setting(uid,"rest.default.duration")),"last" to str(app.database.setting(uid,"rest.duration")),
                "routines" to JsonObject(checkNotNull(focusedRoutines).mapValues{str(it.value)}),
                "preparedFileHash" to str(hash(str(String(preparedBytes,Charsets.UTF_8)))),
                "originalFileHash" to str(hash(str(String(frozenOriginal,Charsets.UTF_8)))),
                "layoutFileHash" to str(hash(str(layoutReport.readText()))),"process" to JsonPrimitive(android.os.Process.myPid())).toString())
        }
        fun record(stage:String,vararg entries:Pair<String,JsonElement>){report=report.with("stage" to str(stage),*entries);reportFile.writeText(report.toString())}
        fun owned(screen:String="session",focus:Boolean=true):Boolean=onMain { a,vm->
            a.lifecycle.currentState==Lifecycle.State.RESUMED && (!focus||a.hasWindowFocus()) &&
                vm.editors.screen.value==screen && vm.state.account?.uid==uid && app.auth.account?.uid==uid &&
                vm.state.draft?.get("captureId")==str(capture) && app.database.draft(uid)?.get("captureId")==str(capture) &&
                (accessibilityScope?.let{app.auth.isCurrent(it.uid,it.generation) && vm.state.ownerGeneration==it.generation}?:true)
        }
        fun checkTarget(t:Tree,n:Node,minSize:Boolean,listTarget:Boolean){
            check(contained(n.rect,t.rootBounds) && n.visible && n.enabled)
            if(listTarget)check(contained(n.rect,t.listViewport())){"Actual target outside own list viewport"}
            if(minSize)check(n.rect.width()/density>=48f && n.rect.height()/density>=48f){"Actual control below 48dp"}
            val own=t.windows.single{it.id==t.windowId}
            check(own.active||own.focused){"Actual app control window not interactive"}
            check(t.windows.none{it.layer>own.layer && it.id!=own.id && it.rect.contains(n.rect.centerX(),n.rect.centerY())}){"Actual other window intercepts control"}
            // A dialog's own dismissible ancestor owns its intended control;
            // only a separate dismissible node can obscure that control.
            check(t.nodes.none{it.visible && it.dismissable && n.path.take(it.path.size)!=it.path &&
                it.rect.contains(n.rect.centerX(),n.rect.centerY())}){"Actual dismissible overlay intercepts control"}
        }
        val rowVerticalMargin=kotlin.math.ceil(4*density.toDouble()).toInt()
        fun checkRowInterior(t:Tree,n:Node,predicate:(Node)->Boolean){
            if(predicate is ExactButton && predicate.set!=null){
                val list=t.listViewport()
                check(n.rect.top>=list.top+rowVerticalMargin && n.rect.bottom<=list.bottom-rowVerticalMargin){
                    "Actual row clipped at list edge"
                }
            }
        }
        val buttonProofs=mutableListOf<JsonElement>()
        val workoutFieldProofs=mutableListOf<JsonElement>()
        // In-memory only: proof of the exact actual pre-lock inputs that
        // subsequently survived their original physical/readback gates.
        val localPriorInputs=mutableMapOf<LocalWorkoutField,Pair<VerifiedWorkoutInput,String>>()
        var lastSwipeEndElapsed:Long?=null
        var firstTraceBoot:Int?=null
        fun restReceipt(raw:RestState?,set:Int,duration:Long,previous:String?,reference:Long):JsonObject {
            if(raw==null)return obj("present" to JsonPrimitive(false))
            return obj("present" to JsonPrimitive(true),"ownerMatch" to JsonPrimitive(raw.owner==uid),
                "captureMatch" to JsonPrimitive(raw.capture==capture),"exerciseMatch" to JsonPrimitive(raw.exercise==0),
                "setMatch" to JsonPrimitive(raw.set==set),"exercise" to JsonPrimitive(raw.exercise),"set" to JsonPrimitive(raw.set),
                "duration" to JsonPrimitive(raw.duration),"durationMatch" to JsonPrimitive(raw.duration==duration),
                "running" to JsonPrimitive(raw.running),"scheduled" to JsonPrimitive(raw.scheduled),"notified" to JsonPrimitive(raw.notified),
                "differentFromPrevious" to JsonPrimitive(previous==null || raw.generation!=previous),
                "startRelativeMs" to JsonPrimitive(raw.startElapsed-reference),"accumulatedMs" to JsonPrimitive(raw.accumulated),
                "sameBoot" to (firstTraceBoot?.let{JsonPrimitive(raw.boot==it)}?:JsonNull))
        }
        fun firstStartSnapshot(duration:Long,reference:Long)=onMain{a,vm->
            val raw=app.timer.state();val v=vm.state
            val dbDraft=app.database.draft(uid)
            val scope=runCatching{app.auth.scope()}.getOrNull()
            fun setting(key:String):JsonObject {
                val value=app.database.setting(uid,key)
                val numeric=value.toLongOrNull()?.takeIf{it in 1..86400}
                return obj("present" to JsonPrimitive(value.isNotEmpty()),"validDuration" to (numeric?.let{JsonPrimitive(it)}?:JsonNull))
            }
            fun draftFlags(d:JsonObject?):JsonObject {
                val exercise=d?.get("exercises")?.jsonArray?.getOrNull(0)?.jsonObject
                val row=exercise?.get("sets")?.jsonArray?.getOrNull(0)?.jsonObject
                val rest=row?.get("rest").contentOrNull()
                return obj("present" to JsonPrimitive(d!=null),"ownerMatch" to JsonPrimitive(d?.get("userId").contentOrNull()==uid),
                    "captureMatch" to JsonPrimitive(d?.get("captureId").contentOrNull()==capture),
                    "submitted" to JsonPrimitive(d?.get("submitted")?.jsonPrimitive?.booleanOrNull==true),
                    "strength" to JsonPrimitive(exercise?.get("type").contentOrNull()=="strength"),"rowExists" to JsonPrimitive(row!=null),
                    "knownLoad" to JsonPrimitive(row?.get("weight")==str("12")),"knownReps" to JsonPrimitive(row?.get("reps")==str("8")),
                    "measuredSeconds" to (rest?.takeIf(timerPattern::matches)?.let{runCatching{JsonPrimitive(parseTime(it))}.getOrNull()}?:JsonNull))
            }
            obj("relativeMs" to JsonPrimitive(SystemClock.elapsedRealtime()-reference),
                "resumed" to JsonPrimitive(a.lifecycle.currentState==Lifecycle.State.RESUMED),"focus" to JsonPrimitive(a.hasWindowFocus()),
                "screenSession" to JsonPrimitive(vm.editors.screen.value=="session"),
                "authOwnerMatch" to JsonPrimitive(app.auth.account?.uid==uid),"vmOwnerMatch" to JsonPrimitive(v.account?.uid==uid),
                "scopeOwnerMatch" to JsonPrimitive(scope?.uid==uid),"vmScopeGenerationMatch" to JsonPrimitive(scope!=null && v.ownerGeneration==scope.generation),
                "busy" to JsonPrimitive(v.busy),"syncing" to JsonPrimitive(v.syncing),"messagePresent" to JsonPrimitive(v.message!=null),
                "default" to setting("rest.default.duration"),"legacyLast" to setting("rest.duration"),
                "vmDefault" to (v.restDefaultDuration?.let{JsonPrimitive(it)}?:JsonNull),
                "rawRest" to restReceipt(raw,0,duration,null,reference),"vmRest" to restReceipt(v.rest,0,duration,null,reference),
                "rawVmGenerationMatch" to JsonPrimitive(raw!=null && v.rest?.generation==raw.generation),
                "dbDraft" to draftFlags(dbDraft),"vmDraft" to draftFlags(v.draft),"draftsEqual" to JsonPrimitive(dbDraft!=null && dbDraft==v.draft))
        }
        fun compactGapButton(predicate:(Node)->Boolean):ExactButton?=(predicate as? ExactButton)?.takeIf{!normalProbe &&
            it.named in setOf(KnownButton.REMOVE_LAST,KnownButton.ADD_SET)}
        fun gapButtonContext(t:Tree,b:ResolvedButton,list:Rect):Boolean {
            // Same actual context proof as the active row classifier: a
            // uniquely resolved action really descends from THIS scroll list,
            // with positive geometry/label and exactly the known root.
            val r=b.action.rect;val label=b.label.rect
            val horizontal=r.left>=list.left && r.right<=list.right
            val underList=t.nodes.singleOrNull{it.visible && it.scrollable && !it.editable && it.rect==list &&
                b.action.path.size>it.path.size && b.action.path.take(it.path.size)==it.path}!=null
            return horizontal && underList && contained(list,t.rootBounds) && contained(r,t.rootBounds) &&
                contained(label,r) && contained(label,list) && contained(label,t.rootBounds) &&
                Rect.intersects(r,list) && Rect.intersects(label,list)
        }
        fun gapButtonInterior(t:Tree,predicate:(Node)->Boolean,n:Node):Boolean {
            val selector=compactGapButton(predicate)?:return true
            val b=t.exactButtonControl(selector)?:return false
            val list=t.listViewport();val margin=rowVerticalMargin
            fun inside(r:Rect)=contained(r,list) && r.top>=list.top+margin && r.bottom<=list.bottom-margin
            return b.action.path==n.path && b.action.rect==n.rect && gapButtonContext(t,b,list) && inside(b.action.rect) && inside(b.label.rect) &&
                n.rect.width()/density>=48f && n.rect.height()/density>=48f
        }
        var beforeFirstPinRow:Rect?=null
        var beforeFirstPinList:Rect?=null
        var accessibilityActionCount=0
        var physicalRevealCount=0
        var navigationAtFirstTap:Int?=null
        val accessibilityProofs=mutableListOf<JsonElement>()
        val anchorTraceSink=if(BuildConfig.LOCAL_TIMER_QA)checkNotNull(app as? RestAnchorTraceSink) else null
        var anchorTraceArmed=false
        fun focusedTimeline(raw:RestState,expected:RestState):Boolean =
            raw.owner==expected.owner && raw.capture==expected.capture && raw.exercise==expected.exercise && raw.set==expected.set &&
                raw.generation==expected.generation && raw.startElapsed==expected.startElapsed && raw.startEpoch==expected.startEpoch &&
                raw.accumulated==expected.accumulated && raw.duration==expected.duration && raw.running==expected.running &&
                raw.boot==expected.boot && ((raw.scheduled==expected.scheduled && raw.notified==expected.notified) ||
                    (!expected.notified && expected.scheduled && raw.notified && !raw.scheduled &&
                        SystemClock.elapsedRealtime()>=expected.startElapsed+expected.duration*1000-expected.accumulated &&
                        app.getSystemService(NotificationManager::class.java).activeNotifications.any{it.id==42 &&
                            it.postTime>=expected.startEpoch+expected.duration*1000-expected.accumulated}))
        fun correctionRawScope(c:LocalCorrectionOrigin,auth:OwnerScope):Boolean=
            auth==accessibilityScope && auth.uid==uid && app.database.draft(uid)==c.draft &&
                c.expected.owner==uid && c.expected.capture==capture && c.expected.exercise==0 && c.expected.set==2 &&
                c.expected.duration==45L && c.expected.running && c.draft["submitted"]==JsonPrimitive(false) &&
                c.draft["userId"]==str(uid) && c.draft["captureId"]==str(capture) && c.draft["routineId"]==str(routine) &&
                app.database.pending(uid).isEmpty() && app.database.setting(uid,"rest.default.duration")=="10" &&
                physicalRevealCount==c.physicalReveals && accessibilityActionCount>=c.navigationBefore &&
                app.timer.state()?.let{focusedTimeline(it,c.expected)}==true
        fun correctionVmScope(c:LocalCorrectionOrigin,auth:OwnerScope,vm:GymViewModel):Boolean=
            vm.state.account?.uid==uid && vm.state.ownerGeneration==auth.generation &&
                vm.editors.screen.value=="session" && !vm.state.busy && vm.state.draft==c.draft &&
                vm.state.restDefaultDuration==10L && vm.state.rest?.let{focusedTimeline(it,c.expected)}==true
        fun correctionScope(c:LocalCorrectionOrigin,native:LocalActivityImeRoot,window:AndroidWindow):Boolean{
            val auth=app.auth.scope()
            return correctionRawScope(c,auth) && owned() &&
                onMain{a,vm->a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===window &&
                    a.window.decorView===native.decor && native.decor.windowToken===native.token && correctionVmScope(c,auth,vm)}
        }
        // Already inside the single existing reveal context sample.
        fun correctionRevealScope(c:LocalCorrectionOrigin,vm:GymViewModel):Boolean{
            val auth=app.auth.scope()
            return correctionRawScope(c,auth) && correctionVmScope(c,auth,vm)
        }
        // Actual window delivery of the last second or third row tap. Kept in
        // memory and written only when that start was not accepted.
        var laterRowTouch:JsonArray?=null
        // The same for the rest options in the installed app, with the other
        // windows on screen right after it. Written only if no menu appears.
        var optionsTouch:JsonObject?=null
        fun otherWindows()=JsonArray(automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
            obj("type" to JsonPrimitive(w.type),"layer" to JsonPrimitive(w.layer),"active" to JsonPrimitive(w.isActive),"focused" to JsonPrimitive(w.isFocused),"rect" to bounds(r))}finally{w.recycle()}})
        fun click(predicate:(Node)->Boolean,screen:String="session",modal:Boolean=false,minSize:Boolean=true,listTarget:Boolean=false,guard:(()->Boolean)?=null,homeDiagnostic:Boolean=false,firstRowDuration:Long?=null,
            fieldTapTrace:((Tree,Node)->Unit)?=null,workoutField:LocalWorkoutField?=null,postPhysicalTap:(()->Unit)?=null,
            requiredPrePhysicalTap:((Tree,Node)->Unit)?=null,requiredFinalPhysicalTap:((Tree,Node)->Unit)?=null,
            scopedPhysicalArm:((Long)->Unit)?=null,physicalFirstLoad:Boolean=false,
            physicalFirstField:LocalWorkoutField=LocalWorkoutField.THIRD_LOAD,settledRow:Boolean=false){
            if(physicalFirstLoad)check(BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !focusedDefault && !normalProbe &&
                fieldTapTrace!=null && workoutField==null && !modal && !homeDiagnostic && listTarget && minSize &&
                (physicalFirstField==LocalWorkoutField.THIRD_LOAD || physicalFirstField==LocalWorkoutField.THIRD_REPS &&
                    report["physicalFirstLoadInput"]?.jsonObject?.get("exactDraftValue")==JsonPrimitive(true) &&
                    report["physicalFirstLoadBack"]?.jsonObject?.get("exactWholeRawVmEdit")==JsonPrimitive(true)))
            val correctionSelector=predicate as? ExactCorrectionLoad
            if(correctionSelector!=null)check(admittedVenue && accessibilityNavigation && !focusedDefault && !normalProbe &&
                workoutField==LocalWorkoutField.THIRD_LOAD && fieldTapTrace!=null && !modal && !homeDiagnostic && listTarget && minSize &&
                report["localInvalidRefusal"]?.jsonObject?.get("actualRefusalAndErrorDismissed")==JsonPrimitive(true))
            val traceStart=SystemClock.elapsedRealtime()
            var stableCandidate:StableButton?=null
            var stableSince=0L
            var stableChanges=0
            // A real DropdownMenu can move/recreate its platform window after
            // Options. Only these audited menu choices need the same settled
            // literal action proof, never generic fields or dialog controls.
            val stableMenu=modal && predicate is ExactButton && predicate.named in setOf(KnownButton.CHANGE_DEFAULT,KnownButton.CHANGE_DURATION,KnownButton.CANCEL_REST)
            // Later rows need the same 200 ms settled proof as the first one:
            // a list or keyboard still moving would swallow the single tap.
            if(settledRow)check(predicate is ExactButton && predicate.set in 1..2 && firstRowDuration==null && !homeDiagnostic &&
                screen=="session" && !modal && minSize && listTarget && guard!=null)
            // Installed release: every named button, not only rows and menus,
            // must have stood still for 200 ms before its one tap.
            val settledInstalled=!BuildConfig.LOCAL_TIMER_QA && predicate is ExactButton && !homeDiagnostic
            val needsStable=firstRowDuration!=null || stableMenu || settledRow || settledInstalled
            val observedOptions=settledInstalled && (predicate as ExactButton).named==KnownButton.REST_OPTIONS
            var lastTapTree:Tree?=null
            if(firstRowDuration!=null)check(predicate is ExactButton && predicate.set==0 && !homeDiagnostic && screen=="session" && !modal && minSize && listTarget && guard==null)

            if(homeDiagnostic){
                // Home only: resolve the literal label's own action or the
                // observed immediate actionable parent. Keep the five-second
                // deadline and bounded first/changed/last safe receipts.
                check(screen=="home" && !modal && minSize && listTarget && guard==null)
                val traceStart=SystemClock.elapsedRealtime()
                val states=mutableListOf<JsonObject>();var last:JsonObject?=null;var lastShape:JsonObject?=null;var polls=0
                observeHomeRoot=true
                try {
                    waitReal{
                        polls++;homeRootReceipt=null;var t:Tree?=null;var category="no-exact-home-control"
                        val found=try{val snapshot=tree();t=snapshot;val control=snapshot.homeResumeControl()
                            if(control!=null)category=if(control.label.path==control.action.path)"same-node-action" else "immediate-parent-action"
                            control!=null
                        }catch(e:Throwable){
                            category=when(e.message){
                                "Actual app accessibility window not active"->"active-root-unavailable"
                                "Actual app accessibility tree exceeds bound"->"tree-bound"
                                "Ambiguous Home Resume label"->"ambiguous-action"
                                else->if(e is SecurityException)"security" else "tree-or-action-error"
                            };false
                        }
                        val shape=homeReadinessShape(t,category)
                        last=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-traceStart))
                        if(shape!=lastShape && states.size<7)states+=checkNotNull(last)
                        lastShape=shape
                        found
                    }
                }catch(e:Throwable){
                    val trace=states.toMutableList().apply{last?.let{if(lastOrNull()!=it)add(it)}}
                    val initial=obj("polls" to JsonPrimitive(polls),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-traceStart),
                        "serviceFlags" to (runCatching{JsonPrimitive(automation.serviceInfo.flags)}.getOrNull()?:JsonNull),"states" to JsonArray(trace))
                    // Preserve the actual readiness observations before any
                    // additional main-thread lookup on the failure path.
                    record("home-resume-readiness-failed","homeResumeReadiness" to initial)
                    val homeFlags=runCatching{onMain{a,vm->obj("resumed" to JsonPrimitive(a.lifecycle.currentState==Lifecycle.State.RESUMED),
                        "windowFocused" to JsonPrimitive(a.hasWindowFocus()),"screenHome" to JsonPrimitive(vm.editors.screen.value=="home"),
                        "sameOwner" to JsonPrimitive(vm.state.account?.uid==uid && app.auth.account?.uid==uid),
                        "sameCapture" to JsonPrimitive(vm.state.draft?.get("captureId")==str(capture) && app.database.draft(uid)?.get("captureId")==str(capture)),
                        "decorAttached" to JsonPrimitive(a.window.decorView.isAttachedToWindow),"decorShown" to JsonPrimitive(a.window.decorView.isShown),
                        "decorHardware" to JsonPrimitive(a.window.decorView.isHardwareAccelerated),
                        "decorWidth" to JsonPrimitive(a.window.decorView.width),"decorHeight" to JsonPrimitive(a.window.decorView.height))}}.getOrNull()
                    record("home-resume-readiness-failed","homeResumeReadiness" to initial.with("homeState" to (homeFlags?:JsonNull)))
                    throw e
                }finally{observeHomeRoot=false;homeRootReceipt=null}
            }else {
                var observed:Tree?=null
                try{waitReal{runCatching{
                    val t=(if(correctionSelector!=null)tree(postDragRoles=true)else tree()).also{observed=it}
                    if(!needsStable)(if(correctionSelector!=null)t.correctionLoadControl()?.parent else t.action(predicate))?.let{gapButtonInterior(t,predicate,it)}==true else {
                        val control=t.exactButtonControl(predicate as ExactButton)
                        if(control==null){stableCandidate=null;false}else {
                            checkTarget(t,control.action,minSize,listTarget)
                            checkRowInterior(t,control.action,predicate)
                            check(guard?.invoke()?:owned(screen,focus=!modal))
                            val actual=stableButton(t,control);val now=SystemClock.elapsedRealtime()
                            if(stableCandidate!=actual){stableCandidate=actual;stableSince=now;stableChanges++;false}
                            else now-stableSince>=200L
                        }
                    }
                }.getOrElse{stableCandidate=null;false}}}
                catch(e:Throwable){
                    runCatching{
                        if(needsStable)report=report.with((if(stableMenu)"menuStableReadiness" else "firstRowStableReadiness") to obj(
                            "candidateChanges" to JsonPrimitive(stableChanges),
                            "stableMs" to (if(stableCandidate!=null)JsonPrimitive(SystemClock.elapsedRealtime()-stableSince)else JsonNull),
                            "readinessElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-traceStart)))
                        if(stableMenu)optionsTouch?.let{report=report.with("optionsTouch" to it.with("windowsAtFailure" to otherWindows()))}
                        record("control-readiness-failed","controlReadiness" to controlFailureShape(observed,predicate,ControlReadiness.CLICK_READY))
                    }
                    throw e
                }
            }
            var binding:TapBinding?=null
            var tapFailure:Throwable?=null
            var tapArm:TapArm?=null
            try {
            if(firstRowDuration!=null) {
                firstTraceBoot=runCatching{app.timer.boot()}.getOrNull()
                val before=runCatching{firstStartSnapshot(firstRowDuration,traceStart)}.getOrNull()
                report=report.with("firstRowBeforeTap" to (before?:JsonNull),
                    "firstRowStableReadiness" to obj("candidateChanges" to JsonPrimitive(stableChanges),
                        "stableMs" to JsonPrimitive(SystemClock.elapsedRealtime()-stableSince),
                        "readinessElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-traceStart)))
                binding=onMain{a,_->
                    val w=a.window;val original=checkNotNull(w.callback)
                    val observer=FirstTapObserver(original);w.callback=observer
                    TapBinding(w,original,observer)
                }
            }
            if(settledRow || observedOptions){
                if(settledRow)laterRowTouch=null else optionsTouch=null
                binding=onMain{a,_->
                    val w=a.window;val original=checkNotNull(w.callback)
                    val observer=FirstTapObserver(original);w.callback=observer
                    TapBinding(w,original,observer)
                }
            }
            val first=(if(correctionSelector!=null || physicalFirstLoad)tree(postDragRoles=true)else tree()).also{lastTapTree=it}
            val firstCorrection=correctionSelector?.let{checkNotNull(first.correctionLoadControl())}
            val firstResolved=when {
                homeDiagnostic->checkNotNull(first.homeResumeControl())
                predicate is ExactButton->checkNotNull(first.exactButtonControl(predicate))
                else->null
            }
            val target=firstResolved?.action ?: firstCorrection?.parent ?: checkNotNull(first.action(predicate))
            checkTarget(first,target,minSize,listTarget)
            checkRowInterior(first,target,predicate)
            check(gapButtonInterior(first,predicate,target)){"Compact list control not fully interior"}
            check(guard?.invoke()?:owned(screen,focus=!modal))
            val last=(if(correctionSelector!=null || physicalFirstLoad)tree(postDragRoles=true)else tree()).also{lastTapTree=it}
            val lastCorrection=correctionSelector?.let{checkNotNull(last.correctionLoadControl())}
            val lastResolved=when {
                homeDiagnostic->checkNotNull(last.homeResumeControl())
                predicate is ExactButton->checkNotNull(last.exactButtonControl(predicate))
                else->null
            }
            val n=lastResolved?.action ?: lastCorrection?.parent ?: checkNotNull(last.action(predicate))
            checkTarget(last,n,minSize,listTarget)
            checkRowInterior(last,n,predicate)
            check(gapButtonInterior(last,predicate,n)){"Compact list control moved to viewport edge"}
            check(first.windowId==last.windowId && n.rect==target.rect){"Actual target changed before single tap"}
            if(workoutField!=null){
                check(accessibilityNavigation && !modal && !homeDiagnostic && listTarget && minSize && fieldTapTrace!=null)
                if(correctionSelector!=null && (firstCorrection?.direct==false || lastCorrection?.direct==false)){
                    val before=checkNotNull(firstCorrection);val after=checkNotNull(lastCorrection)
                    check(!before.direct && !after.direct && before==after &&
                        first.correctionPreField(target)==before && last.correctionPreField(n)==after){
                        "Exact correction passive label/parent changed before single tap"}
                }else check(target.path==n.path && first.exactPreWorkoutField(workoutField,target) &&
                    last.exactPreWorkoutField(workoutField,n)){"Exact workout field changed before single tap"}
            }
            if(physicalFirstLoad)check(target.path==n.path && first.exactPreWorkoutField(physicalFirstField,target) &&
                last.exactPreWorkoutField(physicalFirstField,n))
            if(homeDiagnostic || predicate is ExactButton){
                check(firstResolved!=null && lastResolved!=null && firstResolved.label.path==lastResolved.label.path &&
                    firstResolved.label.rect==lastResolved.label.rect && firstResolved.action.path==lastResolved.action.path &&
                    firstResolved.action.rect==lastResolved.action.rect){"Exact label/action geometry changed before single tap"}
            }
            if(needsStable){
                check(stableCandidate==stableButton(first,checkNotNull(firstResolved)) &&
                    stableCandidate==stableButton(last,checkNotNull(lastResolved))){"Settled exact control changed before single tap"}
                // Include the final fresh lookups in the existing readiness
                // budget for dropdown options; no additional click or wait.
                if(stableMenu)check(SystemClock.elapsedRealtime()-traceStart<=5000L){"Dropdown readiness budget exceeded"}
            }
            check(guard?.invoke()?:owned(screen,focus=!modal))
            if(stableMenu)check(SystemClock.elapsedRealtime()-traceStart<=5000L){"Dropdown readiness budget exceeded before physical tap"}
            if(firstRowDuration!=null){
                // Actual final target geometry directly before the one real
                // user tap, not the earlier discovery/semantic estimate.
                beforeFirstPinRow=Rect(n.rect);beforeFirstPinList=Rect(last.listViewport())
                if(accessibilityNavigation){check(physicalRevealCount==0);navigationAtFirstTap=accessibilityActionCount}
                // All exact owned fixture/window/target guards already passed.
                // Only the isolated local app implements this passive observer.
                anchorTraceSink?.let{it.beginRestAnchorTrace();anchorTraceArmed=true}
            }
            binding?.let{b->
                tapArm=TapArm(Rect(n.rect),SystemClock.elapsedRealtime(),SystemClock.uptimeMillis())
                b.observer.arm=tapArm
            }
            if(workoutField!=null || physicalFirstLoad)checkNotNull(fieldTapTrace).invoke(last,n)
            else if(fieldTapTrace!=null)runCatching{fieldTapTrace(last,n)}
            if(requiredPrePhysicalTap!=null){
                check(focusedDefault && accessibilityNavigation && stableMenu && predicate is ExactButton &&
                    predicate.named==KnownButton.CANCEL_REST && requiredFinalPhysicalTap!=null && scopedPhysicalArm!=null)
                requiredPrePhysicalTap(last,n)
                // The focused native popup/scope binding can take time.
                // Re-prove the original settled exact button AFTER it, in
                // the existing dropdown five-second budget and before the
                // one original physical press, with no new wait.
                val latest=tree().also{lastTapTree=it}
                val exact=checkNotNull(latest.exactButtonControl(predicate as ExactButton))
                val previous=checkNotNull(lastResolved)
                check(stableCandidate==stableButton(latest,exact) && latest.windowId==last.windowId &&
                    exact.action.path==n.path && exact.action.rect==n.rect &&
                    exact.label.path==previous.label.path && exact.label.rect==previous.label.rect)
                checkTarget(latest,exact.action,minSize,listTarget)
                check(guard?.invoke()?:owned(screen,focus=!modal))
                checkNotNull(requiredFinalPhysicalTap).invoke(latest,exact.action)
                // No expensive callback remains before this last read of
                // the same native-bound popup and original settled target.
                val immediately=tree().also{lastTapTree=it}
                val immediate=checkNotNull(immediately.exactButtonControl(predicate as ExactButton))
                check(immediately.windowId==latest.windowId && stableCandidate==stableButton(immediately,immediate) &&
                    immediate.action.path==n.path && immediate.action.rect==n.rect &&
                    immediate.label.path==previous.label.path && immediate.label.rect==previous.label.rect)
                checkTarget(immediately,immediate.action,minSize,listTarget)
                check(guard?.invoke()?:owned(screen,focus=!modal))
                val armedAt=SystemClock.elapsedRealtime()
                check(armedAt-traceStart<=5000L){"Focused Cancel deadline exceeded after native popup binding"}
                checkNotNull(scopedPhysicalArm).invoke(armedAt)
            }else check(requiredFinalPhysicalTap==null && scopedPhysicalArm==null)
            check(device.click(n.rect.centerX(),n.rect.centerY())){"Actual physical tap failed"}
            val besideOptions=if(observedOptions)otherWindows()else null
            postPhysicalTap?.invoke()
            if(homeDiagnostic){
                val control=checkNotNull(lastResolved)
                record("home-resume-tapped","homeResumePhysicalTap" to JsonPrimitive(true),"homeResumeControl" to obj(
                    "mode" to str(if(control.label.path==control.action.path)"same-node" else "immediate-parent"),
                    "labelDepth" to JsonPrimitive(control.label.path.size),"labelBounds" to bounds(control.label.rect),
                    "actionDepth" to JsonPrimitive(control.action.path.size),"actionBounds" to bounds(control.action.rect),
                    "sameFreshPathsAndGeometry" to JsonPrimitive(true),"actualViewportAnd48dp" to JsonPrimitive(true)))
            }else if(predicate is ExactButton && buttonProofs.size<32){
                val control=checkNotNull(lastResolved)
                buttonProofs+=obj("kind" to str(predicate.named?.name?:"ROW"),"set" to (predicate.set?.let{JsonPrimitive(it)}?:JsonNull),
                    "mode" to str(if(control.label.path==control.action.path)"same-node" else "immediate-parent"),
                    "labelDepth" to JsonPrimitive(control.label.path.size),"labelBounds" to bounds(control.label.rect),
                    "actionDepth" to JsonPrimitive(control.action.path.size),"actionBounds" to bounds(control.action.rect),
                    "viewportRequired" to JsonPrimitive(listTarget),"min48Required" to JsonPrimitive(minSize),
                    "sameFreshPathsAndGeometry" to JsonPrimitive(true),"physicalTap" to JsonPrimitive(true))
                // Only after the tap; keep the bounded receipt in memory until
                // an existing report write, with no extra clock/frame work.
                report=report.with("buttonProofs" to JsonArray(buttonProofs.toList()))
                besideOptions?.let{optionsTouch=obj("windowsAfterTap" to it)}
            }
            }catch(e:Throwable){
                tapFailure=e
                if(stableMenu)runCatching{record("menu-control-fresh-check-failed","menuStableReadiness" to obj(
                    "candidateChanges" to JsonPrimitive(stableChanges),"stableMs" to (if(stableCandidate!=null)JsonPrimitive(SystemClock.elapsedRealtime()-stableSince)else JsonNull),
                    "readinessElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-traceStart),
                    "freshTree" to controlFailureShape(lastTapTree,predicate,ControlReadiness.CLICK_READY)))}
                throw e
            }
            finally {
                binding?.let{b->
                    b.observer.arm=null
                    // Restore the known old window even if ActivityScenario
                    // can no longer obtain the current Activity. Never replace
                    // a different callback which is not our own wrapper.
                    val restored=runCatching{
                        var outcome:Result<Unit>?=null
                        // Catch inside the real main Runnable, then unwrap
                        // on the instrumentation thread, never crash Looper.
                        instrumentation.runOnMainSync{outcome=runCatching{
                            check(b.window.callback===b.observer){"Actual window callback changed during first tap"}
                            b.window.callback=b.original
                            check(b.window.callback===b.original)
                        }}
                        checkNotNull(outcome).getOrThrow()
                    }
                    val verified=restored.mapCatching{onMain{a,_->
                        check(a.window===b.window && b.window.callback===b.original){"Actual Activity window changed during first tap"}
                    }}
                    // No disk I/O before or during the touch. Next existing
                    // report/failure persists the bounded actual delivery.
                    if(settledRow)laterRowTouch=b.observer.receipt()
                    else if(observedOptions)optionsTouch=(optionsTouch?:JsonObject(emptyMap())).with("events" to b.observer.receipt())
                    else report=report.with("firstRowTouchDelivery" to obj(
                        "armed" to JsonPrimitive(tapArm!=null),"callbackRestored" to JsonPrimitive(restored.isSuccess),
                        "sameActivityWindow" to JsonPrimitive(verified.isSuccess),
                        "expectedBounds" to (tapArm?.let{bounds(it.expected)}?:JsonNull),
                        "tapRelativeMs" to (tapArm?.let{JsonPrimitive(it.elapsed-traceStart)}?:JsonNull),
                        "lastSwipeToTapMs" to (tapArm?.let{a->lastSwipeEndElapsed?.let{JsonPrimitive(a.elapsed-it)}}?:JsonNull),
                        "events" to b.observer.receipt()))
                    verified.exceptionOrNull()?.let{failure->tapFailure?.addSuppressed(failure)?:throw failure}
                }
            }
        }
        val revealProofs=mutableListOf<JsonElement>()
        var focusedPartialRowDrags=0
        fun reveal(predicate:(Node)->Boolean,forward:Boolean=true,expectedRow:Int?=null,postRemovalAddGeneration:String?=null){
            val correctionSelector=predicate as? ExactCorrectionLoad
            if(correctionSelector!=null)check(admittedVenue && accessibilityNavigation && !focusedDefault && !normalProbe &&
                expectedRow==null && postRemovalAddGeneration==null &&
                report["localInvalidRefusal"]?.jsonObject?.get("actualRefusalAndErrorDismissed")==JsonPrimitive(true))
            val physicalPostRemovalAdd=postRemovalAddGeneration!=null && BuildConfig.LOCAL_TIMER_QA &&
                !accessibilityNavigation && !normalProbe && !focusedDefault && expectedRow==null && predicate is ExactButton &&
                predicate.named==KnownButton.ADD_SET && app.packageName=="es.codeoverdose.gym.timerqa" &&
                InstrumentationRegistry.getArguments().getString("gymLocalTimerQa")=="demo-gym-sync-local-only"
            check(postRemovalAddGeneration==null || (accessibilityNavigation || physicalPostRemovalAdd) && predicate is ExactButton &&
                predicate.named==KnownButton.ADD_SET && expectedRow==null)
            val physicalAddAuth=if(physicalPostRemovalAdd)app.auth.scope().also{check(it.uid==uid)}else null
            var terminalAddReverseSent=false
            fun samePhysicalPostRemovalScope():Boolean{
                val auth=physicalAddAuth?:return false
                val generation=postRemovalAddGeneration?:return false
                val removal=buttonProofs.lastOrNull()?.jsonObject?:return false
                if(removal["kind"]!=str(KnownButton.REMOVE_LAST.name) || removal["physicalTap"]!=JsonPrimitive(true) ||
                    removal["sameFreshPathsAndGeometry"]!=JsonPrimitive(true) || removal["viewportRequired"]!=JsonPrimitive(true))return false
                return onMain{a,vm->
                    fun sameTimer(raw:RestState?)=raw?.let{it.owner==uid && it.capture==capture &&
                        it.generation==generation && it.exercise==0 && it.set==1 && it.duration==12L && it.running}==true
                    val raw=app.database.draft(uid)
                    val rows=raw?.get("exercises")?.jsonArray?.singleOrNull()?.jsonObject?.get("sets")?.jsonArray
                    app.auth.scope()==auth && auth.uid==uid && vm.state.account?.uid==uid &&
                        vm.state.ownerGeneration==auth.generation && raw!=null && vm.state.draft==raw && rows?.size==2 &&
                        raw["captureId"]==str(capture) && raw["userId"]==str(uid) && raw["routineId"]==str(routine) &&
                        raw["submitted"]==JsonPrimitive(false) && app.database.pending(uid).isEmpty() &&
                        app.database.setting(uid,"rest.default.duration")=="12" && vm.state.restDefaultDuration==12L &&
                        sameTimer(app.timer.state()) && sameTimer(vm.state.rest) && !vm.state.busy &&
                        vm.editors.screen.value=="session" && a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus() &&
                        ViewCompat.getRootWindowInsets(a.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())==false
                }
            }
            fun samePostRemovalTimerAndDraft():Boolean {
                val generation=postRemovalAddGeneration?:return false
                return onMain{_,vm->
                    fun sameTimer(raw:RestState?)=raw?.let{it.owner==uid && it.capture==capture &&
                        it.generation==generation && it.exercise==0 && it.set==1 && it.duration==12L && it.running}==true
                    fun twoRows(d:JsonObject?):Boolean {
                        val body=d?:return false
                        val ex=body["exercises"] as? JsonArray?:return false
                        val single=ex.singleOrNull() as? JsonObject?:return false
                        return body["captureId"]==str(capture) && body["userId"]==str(uid) &&
                            body["routineId"]==str(routine) && body["submitted"]==JsonPrimitive(false) &&
                            (single["sets"] as? JsonArray)?.size==2
                    }
                    sameTimer(app.timer.state()) && sameTimer(vm.state.rest) &&
                        twoRows(app.database.draft(uid)) && twoRows(vm.state.draft)
                }
            }
            fun terminalAddMarkers(t:Tree,list:Node):AddSetTerminalMarkers? {
                // In the single-exercise fixture only, + Serie precedes both
                // terminal workout controls (WorkoutScreens SessionScreen).
                // Discard is a read-only exact landmark, NEVER an action.
                val save=t.exactButtonControl(ExactButton(named=KnownButton.SAVE_WORKOUT))?:return null
                fun underList(n:Node)=n.path.size>list.path.size && n.path.take(list.path.size)==list.path &&
                    n.visible && n.enabled && contained(n.rect,list.rect) && contained(n.rect,t.rootBounds) &&
                    n.rect.width()>0 && n.rect.height()>0
                val discard=t.nodes.filter{it.visible &&
                    (it.text=="Descartar entrenamiento en curso" || it.desc=="Descartar entrenamiento en curso")}.singleOrNull()?:return null
                if(!underList(save.label) || !underList(save.action) || !underList(discard) ||
                    save.action.rect.width()/density<48f || save.action.rect.height()/density<48f ||
                    !contained(save.label.rect,save.action.rect) || discard.rect.top<save.action.rect.bottom)return null
                checkTarget(t,save.action,minSize=true,listTarget=true)
                return AddSetTerminalMarkers(stableButton(t,save),discard.path.toList(),Rect(discard.rect))
            }
            val localSecondPhysical=BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation && !normalProbe && !focusedDefault &&
                expectedRow==1 && app.packageName=="es.codeoverdose.gym.timerqa" &&
                InstrumentationRegistry.getArguments().getString("gymLocalTimerQa")=="demo-gym-sync-local-only"
            // Only the exact local physical second-row navigation receives
            // an independent bounded ten-second diagnostic clock. The
            // actual timer-start and pin clocks begin after this reveal.
            // Seven original slots, no alternate window or dismissal.
            val revealBudgetMs=if(localSecondPhysical)10000L else 5000L
            val started=SystemClock.elapsedRealtime();val deadline=started+revealBudgetMs
            val accessibilityAtRevealStart=accessibilityActionCount
            var accessibilityConsumedThroughSlot=-1
            var observed:Tree?=null
            val attempts=mutableListOf<JsonElement>()
            var swipes=0
            var interiorSwipes=0
            var readinessSlots=0
            val rowSelector=expectedRow?.let{set->
                check(predicate is ExactButton && predicate.set==set)
                predicate as ExactButton
            }
            val rowMargin=rowVerticalMargin
            // Evidence was for the compact training list's Quitar última
            // after a real active second series. Only these adjacent audited
            // non-row actions may use derived gaps, never a field or row.
            val gapSelector=compactGapButton(predicate)
            val hardenedPhysicalGap=PhysicalGapAdmission.scoped(normalProbe,accessibilityNavigation,expectedRow!=null,gapSelector!=null)
            val physicalGapScope=if(hardenedPhysicalGap)runCatching{app.auth.scope()}.getOrNull()?.takeIf{it.uid==uid}else null
            var physicalGapDelivered=false
            var lastDerivedWindow:PhysicalGapWindow?=null
            var terminalFirst:PhysicalTerminalTree?=null
            var terminalFinal:PhysicalTerminalTree?=null
            var terminalWitness:PhysicalTerminalTree?=null
            var terminalNative:PhysicalGapWindow?=null
            var terminalBefore: AddSetTerminalMarkers?=null
            var terminalReverseReceipt:JsonObject?=null
            var physicalTerminalReverseSent=false
            var terminalProgress=false;var terminalTargetAppeared=false
            var terminalPriorTarget:Rect?=null
            var terminalStable:StableButton?=null;var terminalStableSince=0L
            val terminalObservations=mutableListOf<JsonElement>()
            fun currentPhysicalTerminalTree(final:Boolean):Tree{
                check(physicalPostRemovalAdd)
                val snap=physicalTerminalTree(deadline)
                if(final){terminalFinal?.recycle();terminalFinal=snap}
                else{terminalFirst?.recycle();terminalFirst=snap}
                return snap.tree
            }
            var rowObserved:RowRevealObservation?=null
            var rowSince=0L
            var accessibilityNonRow:Triple<Int,List<Int>,Rect>?=null
            var accessibilityNonRowSince=0L
            fun resetRow(){
                rowObserved=null;rowSince=0L
                if(accessibilityNavigation){accessibilityNonRow=null;accessibilityNonRowSince=0L}
            }
            fun observeRow(t:Tree,list:Rect):RowRevealObservation? {
                val selector=rowSelector?:return null
                val control=t.exactButtonControl(selector)?:return null
                val r=control.action.rect
                val label=control.label.rect
                val top=r.top<list.top+rowMargin || label.top<list.top+rowMargin
                val bottom=r.bottom>list.bottom-rowMargin || label.bottom>list.bottom-rowMargin
                val horizontal=r.left>=list.left && r.right<=list.right
                val insideListAncestor=t.nodes.singleOrNull{it.visible && it.scrollable && !it.editable && it.rect==list &&
                    control.action.path.size>it.path.size && control.action.path.take(it.path.size)==it.path}!=null
                // Bounds of the actionable parent can extend beyond one
                // vertical list edge while the exact label has a positive
                // visible intersection. That proves a direction, NOT a hit.
                val edge=when{
                    !horizontal||!insideListAncestor||!contained(r,t.rootBounds)||!contained(label,r)||
                        !contained(label,list)||!contained(label,t.rootBounds)||!Rect.intersects(r,list)||
                        !Rect.intersects(label,list)||top&&bottom->RowEdge.UNKNOWN
                    top->RowEdge.TOP
                    bottom->RowEdge.BOTTOM
                    !contained(r,list)||r.width()/density<48f||r.height()/density<48f->RowEdge.UNKNOWN
                    else->RowEdge.INTERIOR
                }
                if(edge==RowEdge.INTERIOR)checkTarget(t,control.action,minSize=true,listTarget=true)
                return RowRevealObservation(stableButton(t,control),Rect(list),edge)
            }
            fun shallowBottomDeficit(t:Tree,row:RowRevealObservation?,list:Rect):Int? {
                // Only the later compact rows, and only an actual tiny
                // bottom clip of the complete exact actionable parent.
                // Never infer a direction from a hidden/root-clipped row.
                if(normalProbe || (expectedRow!=1 && expectedRow!=2))return null
                val exact=row?:return null
                if(exact.edge!=RowEdge.BOTTOM)return null
                val action=exact.button.actionRect;val label=exact.button.labelRect
                val marginOnly=localSecondPhysical && action.bottom<=list.bottom && contained(action,list) && contained(label,list)
                if(action.bottom<=list.bottom && !marginOnly || action.bottom>=t.rootBounds.bottom || !contained(action,t.rootBounds) ||
                    action.width()/density<48f || action.height()/density<48f || action.top<list.top+rowMargin ||
                    !contained(label,action) || !contained(label,list) || !Rect.intersects(action,list))return null
                val deficit=maxOf(action.bottom,label.bottom)-(list.bottom-rowMargin)
                // A fully contained action can still need the old row
                // margin. Only the exact local second row gets the same
                // small correction; final 4dp clearance is unchanged.
                if(marginOnly)return deficit.takeIf{it in 1..rowMargin && it==action.bottom-(list.bottom-rowMargin)}
                val shallowLimit=kotlin.math.ceil(16*density.toDouble()).toInt()
                // The exact local physical second-row clip and the required
                // clearance are distinct: 14dp clipped + the existing 4dp
                // row margin is 18dp, still a shallow actual clip. Only this
                // route uses the expanded clearance budget; all old shallow
                // cases retain their exact prior admission.
                val actualClip=action.bottom-list.bottom
                return deficit.takeIf{it in 1..shallowLimit || localSecondPhysical && actualClip in 1..shallowLimit &&
                    it==actualClip+rowMargin && it in 1..(shallowLimit+rowMargin)}
            }
            fun noteRow(row:RowRevealObservation?):Long {
                if(row==null){
                    if(rowSelector!=null)resetRow() else {rowObserved=null;rowSince=0L}
                    return 0L
                }
                val now=SystemClock.elapsedRealtime()
                if(rowObserved!=row){rowObserved=row;rowSince=now}
                return now-rowSince
            }
            fun rowShape(row:RowRevealObservation?,stable:Long)=obj(
                "present" to JsonPrimitive(row!=null),
                "edge" to (row?.let{str(it.edge.name)}?:JsonNull),
                "labelBounds" to (row?.let{bounds(it.button.labelRect)}?:JsonNull),
                "actionBounds" to (row?.let{bounds(it.button.actionRect)}?:JsonNull),
                "listBounds" to (row?.let{bounds(it.list)}?:JsonNull),
                "marginPx" to JsonPrimitive(rowMargin),"stableMs" to JsonPrimitive(stable))
            fun physicalGapWindow(a:MainActivity,vm:GymViewModel,rect:Rect):PhysicalGapWindow? {
                if(!hardenedPhysicalGap || rect.isEmpty)return null
                val window=a.window;val decor=window.decorView
                val token=decor.windowToken?:return null
                val actual=ViewCompat.getRootWindowInsets(decor)?:return null
                val types=listOf(WindowInsetsCompat.Type.systemGestures(),WindowInsetsCompat.Type.mandatorySystemGestures(),
                    WindowInsetsCompat.Type.tappableElement(),WindowInsetsCompat.Type.navigationBars())
                val sameGeneration=physicalGapScope?.let{app.auth.isCurrent(it.uid,it.generation) && vm.state.ownerGeneration==it.generation}==true
                return PhysicalGapWindow(window,decor,token,types.map{actual.getInsets(it)},Rect(rect),sameGeneration)
            }
            fun context()=onMain { a,vm->
                val decor=a.window.decorView
                val attached=decor.isAttachedToWindow && decor.isShown && decor.width>0 && decor.height>0
                val rect=if(attached)IntArray(2).let{xy->decor.getLocationOnScreen(xy);Rect(xy[0],xy[1],xy[0]+decor.width,xy[1]+decor.height)}else Rect()
                val correctionReady=if(correctionSelector!=null)correctionRevealScope(correctionSelector.origin,vm)else true
                RevealContext(vm.state.account?.uid==uid && app.auth.account?.uid==uid,
                    vm.state.draft?.get("captureId")==str(capture) && app.database.draft(uid)?.get("captureId")==str(capture),
                    vm.editors.screen.value=="session",a.lifecycle.currentState,a.hasWindowFocus(),attached,rect,
                    ViewCompat.getRootWindowInsets(decor)?.getInsets(WindowInsetsCompat.Type.systemGestures()),
                    accessibilityScope?.let{app.auth.isCurrent(it.uid,it.generation) && vm.state.ownerGeneration==it.generation}?:true,
                    !accessibilityNavigation || ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime())==false,
                    if(hardenedPhysicalGap)runCatching{physicalGapWindow(a,vm,rect)}.getOrNull()else null,correctionReady)
            }
            fun rectArray(r:Rect)=intArrayOf(r.left,r.top,r.right,r.bottom)
            fun intRect(a:IntArray)=Rect(a[0],a[1],a[2],a[3])
            val strongGapMargin=kotlin.math.ceil(48*density.toDouble()).toInt()
            fun strongSystemSafe(c:RevealContext):IntArray? {
                val native=c.physicalGapWindow?:return null
                if(!native.ownerGenerationMatch || native.bounds!=c.decorBounds)return null
                return PhysicalGapAdmission.systemSafe(rectArray(native.bounds),native.sourceArrays(),strongGapMargin)
            }
            fun gapContextShape(c:RevealContext?)=obj("available" to JsonPrimitive(c!=null),
                "sameOwner" to JsonPrimitive(c?.sameOwner==true),"sameCapture" to JsonPrimitive(c?.sameCapture==true),
                "sameGeneration" to JsonPrimitive(c?.physicalGapWindow?.ownerGenerationMatch==true),
                "resumed" to JsonPrimitive(c?.resumed==true),"focused" to JsonPrimitive(c?.focused==true),
                "screenSession" to JsonPrimitive(c?.session==true),"decorReady" to JsonPrimitive(c?.decorReady==true))
            fun gapInsetsShape(c:RevealContext)=c.physicalGapWindow?.let{w->JsonArray(w.sourceArrays().map{a->
                JsonArray(a.map{JsonPrimitive(it)})})}?:JsonNull
            fun receipt(slot:Int,kind:RevealReadiness,c:RevealContext,vararg extra:Pair<String,JsonElement>) {
                val insets=c.gestureInsets
                // If the actual Activity left the foreground, read only a
                // package-identity boolean, never another app's contents.
                val pkg=if(!c.ready)runCatching{device.currentPackageName}.getOrNull() else null
                attempts+=obj("slot" to JsonPrimitive(slot),"kind" to str(kind.name),
                    "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"swipes" to JsonPrimitive(swipes),
                    "sameOwner" to JsonPrimitive(c.sameOwner),"sameCapture" to JsonPrimitive(c.sameCapture),
                    "screenSession" to JsonPrimitive(c.session),"lifecycle" to str(c.lifecycle.name),
                    "resumed" to JsonPrimitive(c.resumed),"focused" to JsonPrimitive(c.focused),
                    "foregroundPackagePresent" to (if(c.ready)JsonNull else JsonPrimitive(pkg!=null)),
                    "foregroundIsApp" to (if(c.ready)JsonNull else JsonPrimitive(pkg==app.packageName)),
                    "decorReady" to JsonPrimitive(c.decorReady),"decorBounds" to bounds(c.decorBounds),
                    "systemGestureInsets" to (insets?.let{JsonArray(listOf(it.left,it.top,it.right,it.bottom).map{v->JsonPrimitive(v)})}?:JsonNull),*extra).let{
                    if(localSecondPhysical)it.with("localSecondRowBudgetMs" to JsonPrimitive(revealBudgetMs))else it
                }
            }
            fun secondRowNavigation(reached:Boolean):JsonObject{
                check(localSecondPhysical)
                val finished=SystemClock.elapsedRealtime()
                if(reached)check(finished in started until deadline && swipes in 0..3 && attempts.size in 1..7 &&
                    rowObserved?.edge==RowEdge.INTERIOR && attempts.last().jsonObject["kind"]==str(RevealReadiness.ROW_REACHED.name))
                return obj("mode" to str("LOCAL_PHYSICAL_SECOND_ROW_NAVIGATION"),"navigationOnly" to JsonPrimitive(true),
                    "expectedRow" to JsonPrimitive(1),"budgetMs" to JsonPrimitive(revealBudgetMs),
                    "maxSlots" to JsonPrimitive(7),"maxSwipes" to JsonPrimitive(3),"reserveMsPerStep" to JsonPrimitive(80),
                    "startElapsedMs" to JsonPrimitive(started),"deadlineElapsedMs" to JsonPrimitive(deadline),
                    "finishElapsedMs" to JsonPrimitive(finished),"elapsedMs" to JsonPrimitive(finished-started),
                    "density" to JsonPrimitive(density),"actualSwipes" to JsonPrimitive(swipes),
                    "interiorSwipes" to JsonPrimitive(interiorSwipes),"readinessSlots" to JsonPrimitive(readinessSlots),
                    "reached" to JsonPrimitive(reached),"attempts" to JsonArray(attempts))
            }
            fun settle(){
                check(deadline-SystemClock.elapsedRealtime()>=300L){"Shared reveal deadline exhausted"}
                SystemClock.sleep(300)
                if(localSecondPhysical)check(SystemClock.elapsedRealtime()<deadline){"Local second-row navigation deadline exceeded after settle"}
            }
            fun reached(){
                check(owned() && SystemClock.elapsedRealtime()<deadline)
                if(localSecondPhysical){
                    // Independent of the bounded old diagnostic list, even
                    // a real already-visible row gets the exact receipt.
                    check("localSecondRowNavigation" !in report)
                    report=report.with("localSecondRowNavigation" to secondRowNavigation(true))
                }
                if((interiorSwipes>0 || readinessSlots>0 || accessibilityNavigation && attempts.isNotEmpty()) && revealProofs.size<12){
                    val proof=obj("actualSwipes" to JsonPrimitive(swipes),"interiorSwipes" to JsonPrimitive(interiorSwipes),
                        "readinessSlots" to JsonPrimitive(readinessSlots),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                        "expectedRow" to (expectedRow?.let{JsonPrimitive(it)}?:JsonNull),"attempts" to JsonArray(attempts))
                    revealProofs+=if(accessibilityNavigation)proof.with("navigationVenue" to str("platform-accessibility-page"),
                        "actualAccessibilityActions" to JsonPrimitive(accessibilityActionCount-accessibilityAtRevealStart)) else proof
                    // Keep safe receipts in the existing report; the next
                    // original record/failure persists them.
                    report=report.with("revealProofs" to JsonArray(revealProofs.toList()))
                }
            }
            try {
                repeat(7){slot->
                    // A page can settle asynchronously. Read-only follow-up
                    // observations consume these very same slots before any
                    // subsequent permitted navigation or target tap.
                    if(accessibilityNavigation && slot<=accessibilityConsumedThroughSlot)return@repeat
                    check(SystemClock.elapsedRealtime()<deadline){"Shared reveal deadline exhausted"}
                    val c=context()
                    if(!c.scoped){receipt(slot,RevealReadiness.SCOPE_LOST,c);error("Workout scope changed during reveal")}
                    if(!c.ready){
                        resetRow();readinessSlots++;receipt(slot,RevealReadiness.ACTIVITY_NOT_READY,c)
                        check(!physicalGapDelivered){ "Actual Activity lost readiness after compact derived gap" }
                        settle();return@repeat
                    }
                    if(physicalGapDelivered)check(lastDerivedWindow?.same(c.physicalGapWindow)==true){
                        "Workout owner generation unavailable after compact derived gap"
                    }
                    val t=try{if(physicalPostRemovalAdd)currentPhysicalTerminalTree(false)
                        else if(correctionSelector!=null)tree(postDragRoles=true)else tree()}catch(e:ActiveRootUnavailable){
                        resetRow();readinessSlots++
                        receipt(slot,RevealReadiness.ACTIVE_ROOT_NOT_READY,c,"rootPresent" to JsonPrimitive(e.present),
                            "rootIsApp" to JsonPrimitive(e.appPackage),"expectedWindowMatches" to JsonPrimitive(e.expectedWindowMatches))
                        check(!physicalGapDelivered){ "Actual app root lost after compact derived gap" }
                        // A null/foreign root is not a license to click/scroll
                        // another app or window. Wait only this existing slot.
                        settle();return@repeat
                    }
                    observed=t
                    val own=t.windows.singleOrNull{it.id==t.windowId}
                    if(own==null || !own.active || !own.focused || own.type!=AccessibilityWindowInfo.TYPE_APPLICATION){
                        resetRow();readinessSlots++
                        receipt(slot,RevealReadiness.APP_WINDOW_NOT_READY,c,"windowPresent" to JsonPrimitive(own!=null),
                            "windowActive" to JsonPrimitive(own?.active==true),"windowFocused" to JsonPrimitive(own?.focused==true))
                        check(!physicalGapDelivered){ "Actual app window lost after compact derived gap" }
                        settle();return@repeat
                    }
                    val list=t.listViewport()
                    check(contained(list,t.rootBounds)){"Workout list outside app root"}
                    val gapBefore=gapSelector?.let{t.exactButtonControl(it)}
                    val gapLiterals=gapSelector?.let{selector->t.nodes.count{it.visible && selector(it)}}?:0
                    if(physicalPostRemovalAdd)check(samePhysicalPostRemovalScope() && c.physicalGapWindow?.ownerGenerationMatch==true &&
                        t.windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD})
                    if(physicalTerminalReverseSent){
                        // No second blind reverse/forward or accessibility
                        // fallback. Only these remaining original read-only
                        // slots may prove current real movement/full target.
                        val witness=checkNotNull(terminalWitness)
                        check(witness.sameList(checkNotNull(terminalFirst)) && terminalNative?.same(c.physicalGapWindow)==true &&
                            samePhysicalPostRemovalScope() && SystemClock.elapsedRealtime()<deadline)
                        val beforeMarkers=checkNotNull(terminalBefore)
                        val markers=terminalAddMarkers(t,t.listNode())
                        val markerMoved=if(markers!=null){
                            val saveDelta=markers.save.actionRect.top-beforeMarkers.save.actionRect.top
                            val discardDelta=markers.discardRect.top-beforeMarkers.discardRect.top
                            check(saveDelta>=-1 && discardDelta>=-1){"Physical terminal reverse moved opposite the proven direction"}
                            saveDelta>1 && discardDelta>1
                        }else false
                        check(gapBefore!=null || gapLiterals==0)
                        check(gapBefore==null || t.nodes.count(predicate)==1 && gapButtonContext(t,gapBefore,list))
                        check(!terminalTargetAppeared || gapBefore!=null){"Physical terminal reverse passed the known add target"}
                        val target=gapBefore?.action
                        if(target!=null){
                            check(terminalPriorTarget?.let{target.rect.top>=it.top-1}?:true){"Physical terminal reverse target moved opposite"}
                            terminalPriorTarget=Rect(target.rect);terminalTargetAppeared=true
                        }
                        terminalProgress=terminalProgress || markerMoved || terminalTargetAppeared
                        val full=target!=null && contained(target.rect,list) && target.rect.width()/density>=48f &&
                            target.rect.height()/density>=48f && gapButtonInterior(t,predicate,target)
                        val key=if(full)stableButton(t,checkNotNull(gapBefore))else null
                        val now=SystemClock.elapsedRealtime()
                        if(key==null || terminalStable!=key){terminalStable=key;terminalStableSince=now}
                        val stableMs=if(key!=null)now-terminalStableSince else 0L
                        if(full)checkTarget(t,checkNotNull(target),minSize=true,listTarget=true)
                        val observation=obj("slot" to JsonPrimitive(slot),"elapsedMs" to JsonPrimitive(now-started),
                            "sameActualRootListNativeScope" to JsonPrimitive(true),"knownMarkersMovedDown" to JsonPrimitive(markerMoved),
                            "targetAppeared" to JsonPrimitive(terminalTargetAppeared),"positiveMovement" to JsonPrimitive(terminalProgress),
                            "targetBounds" to (target?.let{bounds(it.rect)}?:JsonNull),"fullTarget" to JsonPrimitive(full),
                            "labelBounds" to (gapBefore?.let{bounds(it.label.rect)}?:JsonNull),"stableMs" to JsonPrimitive(stableMs))
                        terminalObservations+=observation
                        if(full && terminalProgress && stableMs>=200L){
                            val reverse=checkNotNull(terminalReverseReceipt)
                            check(owned() && samePhysicalPostRemovalScope() && SystemClock.elapsedRealtime()<deadline &&
                                reverse["swipesAtReverse"]==JsonPrimitive(swipes) && reverse["physicalRevealCountAtReverse"]==JsonPrimitive(physicalRevealCount) &&
                                accessibilityActionCount==accessibilityAtRevealStart && "localPhysicalTerminalAddReverse" !in report)
                            report=report.with("localPhysicalTerminalAddReverse" to reverse.with(
                                "observations" to JsonArray(terminalObservations.toList()),"actualFullUniqueTargetAfterReverse" to JsonPrimitive(true),
                                "actualMovementAndStable" to JsonPrimitive(true),"noFurtherInputAfterReverse" to JsonPrimitive(true),
                                "swipesAtCompletion" to JsonPrimitive(swipes),"physicalRevealCountAtCompletion" to JsonPrimitive(physicalRevealCount),
                                "targetBounds" to bounds(checkNotNull(target).rect),"labelBounds" to bounds(checkNotNull(gapBefore).label.rect),
                                "stableMs" to JsonPrimitive(stableMs),"completedElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started)))
                            reached();return
                        }
                        // Same remaining slot and ordinary 300ms settle;
                        // absence/partial/moving target cannot authorize input.
                        readinessSlots++;receipt(slot,RevealReadiness.ROW_SETTLING,c,"physicalTerminalReverseObservation" to observation)
                        settle();return@repeat
                    }
                    if(gapSelector!=null && (gapBefore==null && gapLiterals>0 || gapBefore!=null && !gapButtonContext(t,gapBefore,list))){
                        if(accessibilityNavigation)resetRow()
                        readinessSlots++;receipt(slot,RevealReadiness.CONTROL_CONTEXT_NOT_READY,c,
                            "gapVisibleLiteralCount" to JsonPrimitive(gapLiterals),"gapResolved" to JsonPrimitive(gapBefore!=null),
                            "gapContextValid" to JsonPrimitive(false))
                        settle();return@repeat
                    }
                    val found=if(gapSelector!=null)gapBefore?.action else if(correctionSelector!=null)t.correctionLoadControl()?.parent else t.action(predicate)
                    val row=observeRow(t,list)
                    val stable=noteRow(row)
                    if(rowSelector!=null){
                        if(row!=null){
                            if(row.edge==RowEdge.UNKNOWN){
                                receipt(slot,RevealReadiness.ROW_EDGE_UNKNOWN,c,"row" to rowShape(row,stable))
                                error("Actual row edge or full control geometry unknown")
                            }
                            // A clipped row can still report an apparently
                            // actionable rect. Let geometry settle in the
                            // already-budgeted slot instead of overshooting.
                            if(stable<200L){
                                readinessSlots++;receipt(slot,RevealReadiness.ROW_SETTLING,c,"row" to rowShape(row,stable))
                                settle();return@repeat
                            }
                            if(row.edge==RowEdge.INTERIOR){
                                receipt(slot,RevealReadiness.ROW_REACHED,c,"row" to rowShape(row,stable))
                                reached();return
                            }
                        }
                    }else if(found!=null && contained(found.rect,list) && found.rect.width()/density>=48f && found.rect.height()/density>=48f && gapButtonInterior(t,predicate,found)){
                        reached();return
                    }
                    // One accessibility page always moves a whole viewport, so a
                    // later row that already shows at the bottom is carried past
                    // the opposite edge. Focused default only, once per reveal:
                    // the ordinary short finger drag a user makes there. The
                    // same slots, deadline, full-row and stability gates follow.
                    if(focusedDefault && (expectedRow==1 || expectedRow==2) && row?.edge==RowEdge.BOTTOM && interiorSwipes==0){
                        fun captured()=draft().getValue("exercises").jsonArray.map{e->e.jsonObject.getValue("sets").jsonArray.map{s->
                            s.jsonObject["weight"] to s.jsonObject["reps"]}}
                        val generation=app.timer.state()?.generation;val values=captured();val travel=kotlin.math.ceil(120*density.toDouble()).toInt()
                        check(c.ready && list.height()>travel && deadline-SystemClock.elapsedRealtime()>=1600L &&
                            t.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,list)} &&
                            t.nodes.none{it.visible && it.dismissable && Rect.intersects(it.rect,list)}){"Focused partial row not ready for its one drag"}
                        check(device.swipe(list.centerX(),list.centerY()+travel/2,list.centerX(),list.centerY()-travel/2,32)){"Focused partial row drag failed"}
                        lastSwipeEndElapsed=SystemClock.elapsedRealtime();swipes++;interiorSwipes++;physicalRevealCount++;focusedPartialRowDrags++
                        report=report.with("localFocusedPartialRowDrags" to JsonPrimitive(focusedPartialRowDrags))
                        resetRow();settle()
                        check(owned() && app.timer.state()?.generation==generation && captured()==values){"Focused partial row drag changed captured data"}
                        return@repeat
                    }
                    if(accessibilityNavigation){
                        // Separate, explicit local-only navigation diagnostic.
                        // All actual workout controls still use physical taps.
                        // No scroll action is allowed on ambiguous/unresolved
                        // target, a covered list, or a foreign/stale window.
                        val listNode=t.listNode()
                        fun clearList(snap:Tree,window:Window,viewport:Rect)=
                            snap.windows.none{it.id!=window.id && it.layer>window.layer && Rect.intersects(it.rect,viewport)} &&
                                snap.nodes.none{it.visible && it.dismissable && Rect.intersects(it.rect,viewport)}
                        fun exactLiteralUnresolved(snap:Tree,observedRow:RowRevealObservation?,action:Node?):Boolean=
                            if(rowSelector!=null)observedRow==null && snap.nodes.any{it.visible && rowSelector(it)}
                            else action==null && snap.nodes.any{it.visible && predicate(it)}
                        fun validPartialNode(snap:Tree,node:Node?,viewport:Node):Boolean {
                            if(node==null)return true
                            val r=node.rect
                            val requiredMargin=if(gapSelector!=null)rowMargin else 0
                            val top=r.top<list.top+requiredMargin;val bottom=r.bottom>list.bottom-requiredMargin
                            return contained(r,snap.rootBounds) && r.left>=list.left && r.right<=list.right &&
                                Rect.intersects(r,list) && top!=bottom && node.path.size>viewport.path.size &&
                                node.path.take(viewport.path.size)==viewport.path
                        }
                        if(!listNode.enabled || !clearList(t,own,list) || exactLiteralUnresolved(t,row,found) ||
                            rowSelector==null && !validPartialNode(t,found,listNode)){
                            resetRow();readinessSlots++;receipt(slot,RevealReadiness.CONTROL_CONTEXT_NOT_READY,c,
                                "accessibilityNavigation" to JsonPrimitive(true),"actualListEnabled" to JsonPrimitive(listNode.enabled),
                                "actualListClear" to JsonPrimitive(clearList(t,own,list)),
                                "unresolvedLiteral" to JsonPrimitive(exactLiteralUnresolved(t,row,found)))
                            accessibilityNonRow=null
                            settle();return@repeat
                        }
                        if(rowSelector==null && found!=null){
                            val marker=Triple(t.windowId,found.path,Rect(found.rect))
                            val now=SystemClock.elapsedRealtime()
                            if(accessibilityNonRow!=marker){accessibilityNonRow=marker;accessibilityNonRowSince=now}
                            if(now-accessibilityNonRowSince<200L){
                                readinessSlots++;receipt(slot,RevealReadiness.ROW_SETTLING,c,
                                    "accessibilityNavigation" to JsonPrimitive(true),"targetBounds" to bounds(found.rect))
                                settle();return@repeat
                            }
                        }else accessibilityNonRow=null
                        val fresh=context()
                        if(!fresh.scoped){receipt(slot,RevealReadiness.SCOPE_LOST,fresh);error("Workout scope changed before accessibility page")}
                        if(!fresh.ready || fresh.decorBounds!=c.decorBounds || fresh.gestureInsets!=c.gestureInsets){
                            resetRow();readinessSlots++;receipt(slot,RevealReadiness.GEOMETRY_CHANGED,fresh);settle();return@repeat
                        }
                        val next=try{if(correctionSelector!=null)tree(postDragRoles=true)else tree()}catch(e:ActiveRootUnavailable){
                            resetRow();readinessSlots++;receipt(slot,RevealReadiness.ACTIVE_ROOT_NOT_READY,fresh,
                                "rootPresent" to JsonPrimitive(e.present),"rootIsApp" to JsonPrimitive(e.appPackage),"expectedWindowMatches" to JsonPrimitive(e.expectedWindowMatches))
                            settle();return@repeat
                        }
                        observed=next
                        val nextWindow=next.windows.singleOrNull{it.id==next.windowId}
                        val nextList=next.listNode()
                        if(nextWindow==null || !nextWindow.active || !nextWindow.focused || nextWindow.type!=AccessibilityWindowInfo.TYPE_APPLICATION ||
                            next.windowId!=t.windowId || next.rootBounds!=t.rootBounds || nextList.path!=listNode.path ||
                            nextList.rect!=list || !nextList.enabled || !clearList(next,nextWindow,list)){
                            resetRow();readinessSlots++;receipt(slot,RevealReadiness.GEOMETRY_CHANGED,fresh);settle();return@repeat
                        }
                        val nextGap=gapSelector?.let{next.exactButtonControl(it)}
                        val nextFound=if(gapSelector!=null)nextGap?.action else if(correctionSelector!=null)next.correctionLoadControl()?.parent else next.action(predicate)
                        val nextRow=observeRow(next,list);val nextStable=noteRow(nextRow)
                        if(exactLiteralUnresolved(next,nextRow,nextFound) ||
                            gapSelector!=null && nextGap!=null && !gapButtonContext(next,nextGap,list)){
                            resetRow();readinessSlots++;receipt(slot,RevealReadiness.CONTROL_CONTEXT_NOT_READY,fresh);settle();return@repeat
                        }
                        if(rowSelector!=null){
                            if(nextRow?.edge==RowEdge.UNKNOWN)error("Actual fresh accessibility row edge unknown")
                            if(nextRow!=row || nextRow!=null && (nextStable<200L || nextRow.edge==RowEdge.INTERIOR)){
                                readinessSlots++;receipt(slot,RevealReadiness.ROW_SETTLING,fresh,"freshRow" to rowShape(nextRow,nextStable));settle();return@repeat
                            }
                        }else{
                            if(nextFound!=null && contained(nextFound.rect,list) && nextFound.rect.width()/density>=48f &&
                                nextFound.rect.height()/density>=48f && gapButtonInterior(next,predicate,nextFound)){reached();return}
                            if(found?.path!=nextFound?.path || found?.rect!=nextFound?.rect ||
                                !validPartialNode(next,nextFound,nextList) || gapBefore?.let{stableButton(t,it)}!=nextGap?.let{stableButton(next,it)}){
                                resetRow();readinessSlots++;receipt(slot,RevealReadiness.GEOMETRY_CHANGED,fresh);settle();return@repeat
                            }
                        }
                        val gapDirection=if(gapSelector!=null && nextGap!=null){
                            check(gapButtonContext(next,nextGap,list))
                            val top=nextGap.action.rect.top<list.top+rowMargin || nextGap.label.rect.top<list.top+rowMargin
                            val bottom=nextGap.action.rect.bottom>list.bottom-rowMargin || nextGap.label.rect.bottom>list.bottom-rowMargin
                            check(top!=bottom){"Exact compact accessibility control has no unique clipped edge"}
                            bottom
                        }else null
                        val terminalAddReverse=postRemovalAddGeneration!=null && nextFound==null
                        val terminalMarkers=if(terminalAddReverse){
                            val before=terminalAddMarkers(t,listNode)
                            val after=terminalAddMarkers(next,nextList)
                            if(terminalAddReverseSent || before==null || before!=after || !samePostRemovalTimerAndDraft()){
                                resetRow();readinessSlots++;receipt(slot,RevealReadiness.CONTROL_CONTEXT_NOT_READY,fresh,
                                    "terminalAddReverseRequested" to JsonPrimitive(true),
                                    "sameFreshTerminalMarkers" to JsonPrimitive(before!=null && before==after),
                                    "terminalReverseAlreadySent" to JsonPrimitive(terminalAddReverseSent))
                                settle();return@repeat
                            }
                            after
                        }else null
                        val terminalShape=terminalMarkers?.let{m->obj(
                            "reason" to str("ADD_AFTER_REMOVE_TERMINAL_MARKERS"),
                            "sameFreshMarkers" to JsonPrimitive(true),"sameRemovalTimerAndDraft" to JsonPrimitive(true),
                            "saveAction" to bounds(m.save.actionRect),"saveLabel" to bounds(m.save.labelRect),
                            "discardLabel" to bounds(m.discardRect))}
                        val pageForward=when{
                            terminalAddReverse->false
                            nextRow?.edge==RowEdge.TOP->false
                            nextRow?.edge==RowEdge.BOTTOM->true
                            gapDirection!=null->gapDirection
                            nextFound!=null && nextFound.rect.top<=list.top->false
                            nextFound!=null && nextFound.rect.bottom>=list.bottom->true
                            else->forward
                        }
                        val beforeRect=nextRow?.button?.actionRect?:nextFound?.rect
                        receipt(slot,RevealReadiness.ACCESSIBILITY_CANDIDATE,fresh,
                            "accessibilityNavigation" to JsonPrimitive(true),"forward" to JsonPrimitive(pageForward),
                            "actualListBounds" to bounds(list),"actualListDepth" to JsonPrimitive(nextList.path.size),
                            "sameFreshListAndRoot" to JsonPrimitive(true),"actualListClear" to JsonPrimitive(true),
                            "sameOwnerGeneration" to JsonPrimitive(fresh.sameGeneration),"imeClear" to JsonPrimitive(fresh.imeClear),
                            "targetBounds" to (beforeRect?.let(::bounds)?:JsonNull))
                        if(terminalShape!=null)attempts[attempts.lastIndex]=attempts.last().jsonObject.with(
                            "terminalAddReverse" to terminalShape)
                        // Real page dispatch, not an input into Compose state.
                        // Reserve time for the same ordinary 300ms settle;
                        // every subsequent observation still shares the 5s cap.
                        val pageStarted=SystemClock.elapsedRealtime()
                        val result=performActualListPage(next,nextList,pageForward,terminalReverse=terminalAddReverse){
                            val current=context()
                            current.ready && current.decorBounds==fresh.decorBounds && current.gestureInsets==fresh.gestureInsets &&
                                (!terminalAddReverse || samePostRemovalTimerAndDraft()) &&
                                deadline-SystemClock.elapsedRealtime()>=1300L
                        }
                        val pageEnded=SystemClock.elapsedRealtime()
                        if(result.action!=null)accessibilityActionCount++
                        attempts[attempts.lastIndex]=attempts.last().jsonObject.with(
                            "supportedAction" to (result.action?.name?.let(::str)?:JsonNull),"actionAccepted" to JsonPrimitive(result.accepted),
                            "actualActionMs" to JsonPrimitive(pageEnded-pageStarted))
                        if(terminalAddReverse)attempts[attempts.lastIndex]=attempts.last().jsonObject.with(
                            "terminalAdvertisedReverseOnly" to JsonPrimitive(result.terminalReverseOnly==true))
                        report=report.with("localAccessibilityActionCount" to JsonPrimitive(accessibilityActionCount),
                            "localPhysicalRevealCount" to JsonPrimitive(physicalRevealCount))
                        check(result.action!=null && result.accepted){"Actual directional accessibility page action unavailable or refused"}
                        if(terminalAddReverse)terminalAddReverseSent=true
                        var observationSlot=slot
                        val observations=mutableListOf<JsonElement>()
                        var settledShape:Any?=null
                        var settledSince=0L
                        var priorTarget=beforeRect
                        var everVisible=beforeRect!=null
                        var firstEdge=nextRow?.edge
                        var everFull=false
                        // Same frozen pre-action tree and target. An accepted
                        // page can animate or publish semantics after 300ms.
                        // Do not send a second page merely because the first
                        // observation is still unchanged.
                        fun advanced(a:Rect,b:Rect):Boolean=if(pageForward)b.top<=a.top && b.bottom<=a.bottom && (b.top<a.top || b.bottom<a.bottom)
                            else b.top>=a.top && b.bottom>=a.bottom && (b.top>a.top || b.bottom>a.bottom)
                        val markers=(0..2).map(::rowControl)+KnownButton.entries.map{ExactButton(named=it)}
                        fun marker(snap:Tree,selector:ExactButton,node:Node):Node?=snap.nodes.filter{n->
                            n.visible && n.enabled && n.path.size>node.path.size && n.path.take(node.path.size)==node.path && selector(n)
                        }.singleOrNull()
                        while(true){
                            settle()
                            val afterContext=context()
                            attempts[attempts.lastIndex]=attempts.last().jsonObject.with(
                                "postResumed" to JsonPrimitive(afterContext.resumed),"postFocused" to JsonPrimitive(afterContext.focused),
                                "postSameOwnerGeneration" to JsonPrimitive(afterContext.sameGeneration),"postSameCapture" to JsonPrimitive(afterContext.sameCapture),
                                "postImeClear" to JsonPrimitive(afterContext.imeClear))
                            check(afterContext.ready && afterContext.decorBounds==fresh.decorBounds && afterContext.gestureInsets==fresh.gestureInsets &&
                                (!terminalAddReverse || samePostRemovalTimerAndDraft()) && SystemClock.elapsedRealtime()<deadline){"Accessibility page left the owned focused app or exhausted budget"}
                            val after=try{if(correctionSelector!=null)tree(postDragRoles=true)else tree()}catch(e:ActiveRootUnavailable){
                                attempts[attempts.lastIndex]=attempts.last().jsonObject.with("postRootPresent" to JsonPrimitive(e.present),
                                    "postRootIsApp" to JsonPrimitive(e.appPackage),"postExpectedWindowMatches" to JsonPrimitive(e.expectedWindowMatches))
                                throw e
                            };observed=after
                            val afterWindow=after.windows.singleOrNull{it.id==after.windowId};val afterList=after.listNode()
                            check(afterWindow!=null && afterWindow.active && afterWindow.focused && afterWindow.type==AccessibilityWindowInfo.TYPE_APPLICATION &&
                                after.windowId==next.windowId && after.rootBounds==next.rootBounds && afterList.path==nextList.path &&
                                afterList.rect==list && afterList.enabled && clearList(after,afterWindow,list)){"Accessibility page changed the owned list window"}
                            val afterRow=observeRow(after,list)
                            check(afterRow?.edge!=RowEdge.UNKNOWN){"Actual post-page row edge unknown"}
                            val afterGap=gapSelector?.let{after.exactButtonControl(it)}
                            val afterFound=if(gapSelector!=null)afterGap?.action else if(correctionSelector!=null)after.correctionLoadControl()?.parent else after.action(predicate)
                            check(!exactLiteralUnresolved(after,afterRow,afterFound) &&
                                (gapSelector==null || afterGap==null || gapButtonContext(after,afterGap,list))){"Actual post-page target unresolved"}
                            val afterRect=afterRow?.button?.actionRect?:afterFound?.rect
                            val full=if(rowSelector!=null)afterRow?.edge==RowEdge.INTERIOR else afterFound!=null &&
                                contained(afterFound.rect,list) && afterFound.rect.width()/density>=48f && afterFound.rect.height()/density>=48f &&
                                gapButtonInterior(after,predicate,afterFound)
                            val passedVisibleTarget=(everVisible && afterRect==null) || (everFull && !full)
                            val commonMarkers=markers.mapNotNull{selector->
                                val old=marker(next,selector,nextList);val new=marker(after,selector,afterList)
                                if(old!=null && new!=null)old.rect to new.rect else null
                            }
                            val movedMarkers=commonMarkers.count{(old,new)->advanced(old,new)}
                            val oppositeMarkers=commonMarkers.count{(old,new)->advanced(new,old)}
                            val wrongDirection=oppositeMarkers>0 || priorTarget!=null && afterRect!=null &&
                                advanced(afterRect,checkNotNull(priorTarget))
                            val crossedOppositeEdge=firstEdge==RowEdge.BOTTOM && afterRow?.edge==RowEdge.TOP ||
                                firstEdge==RowEdge.TOP && afterRow?.edge==RowEdge.BOTTOM ||
                                rowSelector==null && priorTarget!=null && afterRect!=null &&
                                (pageForward && checkNotNull(priorTarget).bottom>list.bottom && afterRect.top<list.top ||
                                    !pageForward && checkNotNull(priorTarget).top<list.top && afterRect.bottom>list.bottom)
                            if(afterRect!=null){everVisible=true;priorTarget=Rect(afterRect)}
                            if(firstEdge==null)firstEdge=afterRow?.edge
                            if(full)everFull=true
                            val targetProgress=!crossedOppositeEdge && !wrongDirection && (beforeRect==null && afterRect!=null ||
                                beforeRect!=null && afterRect!=null && (advanced(beforeRect,afterRect) || full && movedMarkers>0))
                            val movement=targetProgress || beforeRect==null && afterRect==null && movedMarkers>0
                            val markerGeometry=markers.mapIndexedNotNull{index,selector->marker(after,selector,afterList)?.let{Triple(index,it.path,Rect(it.rect))}}
                            val afterExact=if(predicate is ExactButton)after.exactButtonControl(predicate) else null
                            val shape:Any=afterRow ?: (afterGap?:afterExact)?.let{stableButton(after,it)} ?:
                                afterFound?.let{Triple(after.windowId,it.path,Rect(it.rect))} ?: markerGeometry
                            val now=SystemClock.elapsedRealtime()
                            if(!movement){settledShape=null;settledSince=0L}
                            else if(settledShape!=shape){settledShape=shape;settledSince=now}
                            val stableMs=if(movement)now-settledSince else 0L
                            val settled=movement && stableMs>=200L
                            noteRow(afterRow)
                            val observation=obj("slot" to JsonPrimitive(observationSlot),"elapsedAfterActionMs" to JsonPrimitive(now-pageEnded),
                                "targetBounds" to (afterRect?.let(::bounds)?:JsonNull),"targetProgress" to JsonPrimitive(targetProgress),
                                "movedKnownMarkers" to JsonPrimitive(movedMarkers),"oppositeKnownMarkers" to JsonPrimitive(oppositeMarkers),
                                "actualMovement" to JsonPrimitive(movement),
                                "stableMs" to JsonPrimitive(stableMs),"settled" to JsonPrimitive(settled),
                                "passedVisibleTarget" to JsonPrimitive(passedVisibleTarget),"wrongDirection" to JsonPrimitive(wrongDirection),
                                "crossedOppositeEdge" to JsonPrimitive(crossedOppositeEdge))
                            observations+=observation
                            attempts[attempts.lastIndex]=attempts.last().jsonObject.with("pendingPageObservations" to JsonArray(observations.toList()))
                            // The same five seconds always apply. The installed
                            // release may use all of them just looking at this one
                            // page; the local gate keeps its seven observations.
                            val lastObservation=if(accessibilityNavigation && !strictLocalInput)14 else 6
                            val canObserveAgain=observationSlot<lastObservation && deadline-SystemClock.elapsedRealtime()>=300L
                            if(!settled && !passedVisibleTarget && !wrongDirection && !crossedOppositeEdge && canObserveAgain){
                                // Consume one of the ORIGINAL remaining slots
                                // solely by observing. Absolutely no new page,
                                // gesture, button tap or fallback while pending.
                                observationSlot++
                                accessibilityConsumedThroughSlot=observationSlot
                                readinessSlots++
                                continue
                            }
                            val proofBase=obj("action" to str(checkNotNull(result.action).name),"forward" to JsonPrimitive(pageForward),
                                "sameAppWindowList" to JsonPrimitive(true),"sameOwnerGeneration" to JsonPrimitive(afterContext.sameGeneration),
                                "sameCapture" to JsonPrimitive(afterContext.sameCapture),"imeClear" to JsonPrimitive(afterContext.imeClear),
                                "actionAccepted" to JsonPrimitive(result.accepted),"actualActionMs" to JsonPrimitive(pageEnded-pageStarted),
                                "listBounds" to bounds(list),"targetBefore" to (beforeRect?.let(::bounds)?:JsonNull),
                                "targetAfter" to (afterRect?.let(::bounds)?:JsonNull),"targetProgress" to JsonPrimitive(targetProgress),
                                "movedKnownMarkers" to JsonPrimitive(movedMarkers),"oppositeKnownMarkers" to JsonPrimitive(oppositeMarkers),
                                "crossedOppositeEdge" to JsonPrimitive(crossedOppositeEdge),
                                "passedVisibleTarget" to JsonPrimitive(passedVisibleTarget),"wrongDirection" to JsonPrimitive(wrongDirection),
                                "actualMovement" to JsonPrimitive(movement),"settled" to JsonPrimitive(settled),"stableMs" to JsonPrimitive(stableMs),
                                "observations" to JsonArray(observations.toList()))
                            val proof=if(terminalShape!=null)proofBase.with("terminalAddReverse" to terminalShape.with(
                                "advertisedReverseOnly" to JsonPrimitive(result.terminalReverseOnly==true))) else proofBase
                            check(accessibilityProofs.size<84){"Local accessibility evidence exceeds bound"}
                            accessibilityProofs+=proof
                            report=report.with("localAccessibilityProofs" to JsonArray(accessibilityProofs.toList()))
                            attempts[attempts.lastIndex]=attempts.last().jsonObject.with("actualPageMovement" to proof)
                            check(settled && !passedVisibleTarget && !wrongDirection && !crossedOppositeEdge &&
                                SystemClock.elapsedRealtime()<deadline){"Accessibility page did not prove timely settled real list/target progression"}
                            // A fully visible target just proved stable in two
                            // actual post-page trees, including the same row
                            // margin/48dp checks. No extra slot/tap is invented.
                            if(full && (rowSelector==null || noteRow(afterRow)>=200L)){reached();return}
                            if(rowSelector==null && afterFound!=null){
                                accessibilityNonRow=Triple(after.windowId,afterFound.path,Rect(afterFound.rect))
                                accessibilityNonRowSince=settledSince
                            }else accessibilityNonRow=null
                            break
                        }
                        return@repeat
                    }
                    val inset=c.gestureInsets
                    val margin=kotlin.math.ceil(24*density.toDouble()).toInt()
                    if(inset==null){
                        receipt(slot,RevealReadiness.NO_SAFE_LANE,c,"listBounds" to bounds(list),"knownInsets" to JsonPrimitive(false))
                        error("Actual system gesture insets unavailable for interior drag")
                    }
                    // Real safe region, not an edge-adjacent drag based on
                    // a nominal threshold. Both endpoints and the entire
                    // lane must remain well inside actual system/list bounds.
                    val safe=Rect(maxOf(list.left+margin,t.rootBounds.left+margin,c.decorBounds.left+inset.left+margin),
                        maxOf(list.top+margin,t.rootBounds.top+margin,c.decorBounds.top+inset.top+margin),
                        minOf(list.right-margin,t.rootBounds.right-margin,c.decorBounds.right-inset.right-margin),
                        minOf(list.bottom-margin,t.rootBounds.bottom-margin,c.decorBounds.bottom-inset.bottom-margin))
                    val smallDeficit=shallowBottomDeficit(t,row,list)
                    val shallowCorrection=smallDeficit!=null
                    val minTravel=kotlin.math.ceil((if(shallowCorrection)48 else 96)*density.toDouble()).toInt()
                    fun actualAction(n:Node)=n.visible && n.enabled && (n.clickable||n.actionClick||n.editable)
                    fun laneRejection(snap:Tree,window:Window,lane:SwipeLane):String? {
                        val path=lane.path
                        return when {
                            lane.lower-lane.upper<minTravel->"short-travel"
                            !contained(path,safe)||!contained(path,list)||!contained(path,snap.rootBounds)->"outside-safe-list"
                            snap.nodes.any{actualAction(it) && it.rect.contains(lane.x,lane.upper)}->"upper-action"
                            snap.nodes.any{actualAction(it) && it.rect.contains(lane.x,lane.lower)}->"lower-action"
                            snap.windows.any{it.layer>window.layer && it.id!=window.id && Rect.intersects(it.rect,path)}->"higher-window"
                            snap.nodes.any{it.visible && it.dismissable && Rect.intersects(it.rect,path)}->"dismissible-overlay"
                            else->null
                        }
                    }
                    fun laneSafe(snap:Tree,window:Window,lane:SwipeLane)=laneRejection(snap,window,lane)==null
                    val gapClearance=kotlin.math.ceil(4*density.toDouble()).toInt()
                    fun padded(n:Node)=Rect(n.rect.left-gapClearance,n.rect.top-gapClearance,n.rect.right+gapClearance,n.rect.bottom+gapClearance)
                    fun paddedEndpointsClear(snap:Tree,lane:SwipeLane)=snap.nodes.none{n->actualAction(n) && padded(n).let{r->
                        r.contains(lane.x,lane.upper)||r.contains(lane.x,lane.lower)}}
                    fun freeIntervals(snap:Tree,x:Int,region:Rect):List<Pair<Int,Int>> {
                        // Union actual action bounds inflated in BOTH axes.
                        // Each free interval is bottom-exclusive and remains
                        // inside the already-inset safe region; never invent
                        // coordinates from the screenshot or target label.
                        val occupied=snap.nodes.filter(::actualAction).map(::padded)
                            .filter{x>=it.left && x<it.right}
                            .map{maxOf(region.top,it.top) to minOf(region.bottom,it.bottom)}
                            .filter{it.first<it.second}.sortedBy{it.first}
                        val free=mutableListOf<Pair<Int,Int>>();var cursor=region.top
                        for((top,bottom) in occupied){
                            if(top>cursor)free+=cursor to top
                            cursor=maxOf(cursor,bottom)
                        }
                        if(cursor<region.bottom)free+=cursor to region.bottom
                        return free.filter{it.second-it.first>=3}
                    }
                    // Bounded measured candidate lanes: prefer center, then
                    // nearby central x fractions; upper/lower bands, never
                    // a system edge. Search the existing tree read-only and
                    // select one actual gesture, not a sequence of probes.
                    var considered=0
                    var selected:SwipeLane?=null
                    val fixedRejects=linkedMapOf<String,Int>()
                    val xs=listOf(50,42,58,34,66,26,74,18,82)
                    fun tryFixed(lane:SwipeLane):Boolean {
                        val reason=laneRejection(t,own,lane)?:if(shallowCorrection && !paddedEndpointsClear(t,lane))"padded-action"else null
                        if(reason!=null)fixedRejects[reason]=(fixedRejects[reason]?:0)+1
                        return reason==null
                    }
                    val correction=row!=null && row.edge in listOf(RowEdge.TOP,RowEdge.BOTTOM)
                    if(!safe.isEmpty)candidate@ for(xFraction in xs){
                        val x=safe.left+safe.width()*xFraction/100
                        if(correction){
                            // Known stable edge: make one modest, slow
                            // correction, not another long blind fling.
                            // Actual later-row bottom clip was only 6px
                            // (+4 margin), yet a 120dp/32-step correction
                            // could not fit the remaining real budget. For
                            // this exact shallow edge use one small normal
                            // drag, still measured/padded in the same lane.
                            val travels=if(shallowCorrection)listOf(48,56,64)else listOf(120,112,104,96)
                            for(travelDp in travels)for(centerFraction in listOf(50,42,58,34,66,26,74,18,82)){
                                val travel=kotlin.math.ceil(travelDp*density.toDouble()).toInt()
                                val center=safe.top+safe.height()*centerFraction/100
                                val upper=center-travel/2
                                val lane=SwipeLane(x,upper,upper+travel)
                                considered++
                                if(tryFixed(lane)){selected=lane;break@candidate}
                            }
                        }else{
                            // Compact absent-row reveal: prefer a larger
                            // deliberate interior lane only after actual full
                            // viewport readiness. All endpoints/path guards
                            // still apply; never swipe to probe candidates.
                            val compactUnknown=rowSelector!=null && !normalProbe
                            val uppers=if(compactUnknown)listOf(20,25,30,35)else listOf(25,30,20,35)
                            val lowers=if(compactUnknown)listOf(80,75,70,65)else listOf(75,70,80,65)
                            for(upperFraction in uppers)for(lowerFraction in lowers){
                                val lane=SwipeLane(x,safe.top+safe.height()*upperFraction/100,safe.top+safe.height()*lowerFraction/100)
                                considered++
                                if(tryFixed(lane)){selected=lane;break@candidate}
                            }
                        }
                    }
                    var derivedGap=false;var gapCount=0;var gapConsidered=0;var gapXs=0;var excessiveGapSets=0;var gapBudgetExhausted=false
                    val gapRejects=linkedMapOf<String,Int>()
                    // Actual active row filled every old lower-band candidate
                    // in the failed compact reveal. Only after that original
                    // search has no valid lane, derive passive free gaps from
                    // the current tree: still select ONE physical drag.
                    val gapSystemSafe=if(selected==null && hardenedPhysicalGap)strongSystemSafe(c)else null
                    val gapRegion=if(gapSystemSafe!=null)PhysicalGapAdmission.intersect(rectArray(safe),gapSystemSafe)?.let(::intRect)else null
                    var bestClearance=-1
                    if(selected==null && gapSelector!=null && !safe.isEmpty && gapRegion!=null){
                        check(hardenedPhysicalGap && rowSelector==null)
                        val desired=(safe.height()/2).coerceIn(minTravel,maxOf(minTravel,kotlin.math.ceil(180*density.toDouble()).toInt()))
                        val maxTravel=kotlin.math.ceil(240*density.toDouble()).toInt()
                        gaps@ for(xFraction in xs){
                            check(SystemClock.elapsedRealtime()<deadline){"Shared reveal deadline exhausted"}
                            val x=safe.left+safe.width()*xFraction/100
                            val free=freeIntervals(t,x,gapRegion);gapXs++;gapCount+=free.size
                            // A bounded readable tree may still be crowded.
                            // Fail this x closed rather than scan unboundedly.
                            if(free.size>16){excessiveGapSets++;continue}
                            val endpoints=free.flatMap{(top,bottom)->listOf(top+1,(top+bottom)/2,bottom-2)}.distinct().sorted()
                            val possible=endpoints.flatMap{upper->endpoints.mapNotNull{lower->
                                if(lower-upper in minTravel..maxTravel)SwipeLane(x,upper,lower)else null
                            }}.sortedWith(compareByDescending<SwipeLane>{
                                PhysicalGapAdmission.clearance(gapSystemSafe,it.x,it.upper,it.lower)
                            }.thenBy{kotlin.math.abs(it.lower-it.upper-desired)}.thenBy{it.lower-it.upper}.thenBy{it.upper})
                            for(candidate in possible.take(128)){
                                if(deadline-SystemClock.elapsedRealtime()<24*40+300L){gapBudgetExhausted=true;break@gaps}
                                gapConsidered++
                                val clearance=PhysicalGapAdmission.clearance(gapSystemSafe,candidate.x,candidate.upper,candidate.lower)
                                val reason=laneRejection(t,own,candidate)?:when{
                                    clearance<0 || !contained(candidate.path,gapRegion)->"outside-strong-system-gap"
                                    !paddedEndpointsClear(t,candidate)->"padded-action"
                                    else->null
                                }
                                if(reason==null){
                                    val best=selected
                                    if(PhysicalGapAdmission.prefer(clearance,candidate.lower-candidate.upper,candidate.upper,
                                        bestClearance,best?.let{it.lower-it.upper}?:0,best?.upper?:0,desired)){
                                        selected=candidate;bestClearance=clearance
                                    }
                                    // Sorted in exact preference order within
                                    // this x; still compare other bounded x's.
                                    break
                                }
                                gapRejects[reason]=(gapRejects[reason]?:0)+1
                            }
                        }
                        // An incomplete search cannot prove the best bounded
                        // lane within the existing gesture reserve.
                        if(gapBudgetExhausted)selected=null
                        derivedGap=selected!=null
                    }
                    fun counts(values:Map<String,Int>)=JsonObject(values.mapValues{JsonPrimitive(it.value)})
                    val lane=selected
                    val gapTargetBefore=gapBefore?.let{stableButton(t,it)}
                    val geometry=arrayOf("listBounds" to bounds(list),"safeBounds" to bounds(safe),"marginPx" to JsonPrimitive(margin),
                        "minimumTravelPx" to JsonPrimitive(minTravel),"consideredLanes" to JsonPrimitive(considered),
                        "fixedRejections" to counts(fixedRejects),"derivedGap" to JsonPrimitive(derivedGap),"gapXs" to JsonPrimitive(gapXs),
                        "gapCount" to JsonPrimitive(gapCount),"gapConsideredLanes" to JsonPrimitive(gapConsidered),"gapExcessiveSets" to JsonPrimitive(excessiveGapSets),
                        "gapClearancePx" to JsonPrimitive(gapClearance),"gapBudgetExhausted" to JsonPrimitive(gapBudgetExhausted),"gapRejections" to counts(gapRejects),
                        "matches" to JsonPrimitive(t.nodes.count(predicate)),"row" to (if(rowSelector!=null)rowShape(row,stable)else JsonNull),
                        "shallowBottomCorrection" to JsonPrimitive(shallowCorrection),
                        "shallowDeficitPx" to (smallDeficit?.let{JsonPrimitive(it)}?:JsonNull))+
                        (if(hardenedPhysicalGap && (derivedGap || lane==null))arrayOf(
                            "strongGapMarginPx" to JsonPrimitive(strongGapMargin),"actualGapInsetSources" to gapInsetsShape(c),
                            "strongSystemSafe" to (gapSystemSafe?.let{bounds(intRect(it))}?:JsonNull),
                            "strongGapRegion" to (gapRegion?.let(::bounds)?:JsonNull),
                            "strongGapClearancePx" to (bestClearance.takeIf{derivedGap}?.let{JsonPrimitive(it)}?:JsonNull))else emptyArray())
                    if(lane==null){receipt(slot,RevealReadiness.NO_SAFE_LANE,c,*geometry);error("No safe natural interior list drag")}
                    val fresh=context()
                    if(!fresh.scoped){receipt(slot,RevealReadiness.SCOPE_LOST,fresh,*geometry);error("Workout scope changed before interior drag")}
                    if(physicalGapDelivered && (!fresh.ready || lastDerivedWindow?.same(fresh.physicalGapWindow)!=true)){
                        receipt(slot,RevealReadiness.ACTIVITY_NOT_READY,fresh,*geometry)
                        error("Actual window or owner scope changed after compact derived gap")
                    }
                    if(!fresh.ready || fresh.decorBounds!=c.decorBounds || fresh.gestureInsets!=inset ||
                        derivedGap && (c.physicalGapWindow?.same(fresh.physicalGapWindow)!=true ||
                            strongSystemSafe(fresh)?.contentEquals(gapSystemSafe)!=true)){
                        resetRow();readinessSlots++;receipt(slot,RevealReadiness.GEOMETRY_CHANGED,fresh,*geometry);settle();return@repeat
                    }
                    val finalTree=try{if(physicalPostRemovalAdd)currentPhysicalTerminalTree(true)else tree()}catch(e:ActiveRootUnavailable){
                        resetRow();readinessSlots++;receipt(slot,RevealReadiness.ACTIVE_ROOT_NOT_READY,fresh,*geometry,
                            "rootPresent" to JsonPrimitive(e.present),"rootIsApp" to JsonPrimitive(e.appPackage),
                            "expectedWindowMatches" to JsonPrimitive(e.expectedWindowMatches))
                        check(!physicalGapDelivered){"Actual app root lost after compact derived gap"}
                        settle();return@repeat
                    }
                    observed=finalTree
                    val finalOwn=finalTree.windows.singleOrNull{it.id==finalTree.windowId}
                    if(finalOwn==null || !finalOwn.active || !finalOwn.focused || finalOwn.type!=AccessibilityWindowInfo.TYPE_APPLICATION ||
                        finalTree.windowId!=t.windowId || finalTree.rootBounds!=t.rootBounds){
                        resetRow();readinessSlots++;receipt(slot,RevealReadiness.APP_WINDOW_NOT_READY,fresh,*geometry,
                            "windowPresent" to JsonPrimitive(finalOwn!=null),"windowActive" to JsonPrimitive(finalOwn?.active==true),
                            "windowFocused" to JsonPrimitive(finalOwn?.focused==true))
                        check(!physicalGapDelivered || finalOwn?.active==true && finalOwn.focused && finalTree.windowId==t.windowId){
                            "Actual app window lost after compact derived gap"
                        }
                        settle();return@repeat
                    }
                    if(finalTree.listViewport()!=list){
                        resetRow();readinessSlots++;receipt(slot,RevealReadiness.GEOMETRY_CHANGED,fresh,*geometry);settle();return@repeat
                    }
                    val gapAfter=gapSelector?.let{finalTree.exactButtonControl(it)}
                    val finalGapLiterals=gapSelector?.let{selector->finalTree.nodes.count{it.visible && selector(it)}}?:0
                    if(gapSelector!=null && (gapAfter==null && finalGapLiterals>0 || gapAfter!=null && !gapButtonContext(finalTree,gapAfter,list))){
                        readinessSlots++;receipt(slot,RevealReadiness.CONTROL_CONTEXT_NOT_READY,fresh,*geometry,
                            "gapVisibleLiteralCount" to JsonPrimitive(finalGapLiterals),"gapResolved" to JsonPrimitive(gapAfter!=null),
                            "gapContextValid" to JsonPrimitive(false))
                        settle();return@repeat
                    }
                    val finalFound=if(gapSelector!=null)gapAfter?.action else finalTree.action(predicate)
                    val finalRow=observeRow(finalTree,list)
                    val finalStable=noteRow(finalRow)
                    if(rowSelector!=null){
                        if(finalRow?.edge==RowEdge.UNKNOWN){
                            receipt(slot,RevealReadiness.ROW_EDGE_UNKNOWN,fresh,*geometry,"freshRow" to rowShape(finalRow,finalStable))
                            error("Actual fresh row edge or full control geometry unknown")
                        }
                        // No stale direction or second swipe into a row that
                        // has become visible/moved while preparing input.
                        if(finalRow!=row || finalRow!=null && (finalStable<200L || finalRow.edge==RowEdge.INTERIOR)){
                            readinessSlots++;receipt(slot,RevealReadiness.ROW_SETTLING,fresh,*geometry,"freshRow" to rowShape(finalRow,finalStable))
                            settle();return@repeat
                        }
                    }else if(finalFound!=null && contained(finalFound.rect,list) && finalFound.rect.width()/density>=48f && finalFound.rect.height()/density>=48f && gapButtonInterior(finalTree,predicate,finalFound)){
                        reached();return
                    }
                    val gapTargetAfter=gapAfter?.let{stableButton(finalTree,it)}
                    // A newly visible full target already returned above. A
                    // newly partial/moving exact control or changed passive
                    // gap instead consumes the existing settle slot; don't
                    // inject an old path/direction into the fresh viewport.
                    val finalSmallDeficit=shallowBottomDeficit(finalTree,finalRow,list)
                    if(!laneSafe(finalTree,finalOwn,lane) || gapSelector!=null && gapTargetBefore!=gapTargetAfter ||
                        (derivedGap || shallowCorrection) && !paddedEndpointsClear(finalTree,lane) ||
                        derivedGap && (gapRegion==null || !contained(lane.path,gapRegion) ||
                            PhysicalGapAdmission.clearance(gapSystemSafe,lane.x,lane.upper,lane.lower)<0) ||
                        shallowCorrection && finalSmallDeficit!=smallDeficit){
                        resetRow();readinessSlots++;receipt(slot,RevealReadiness.GEOMETRY_CHANGED,fresh,*geometry);settle();return@repeat
                    }
                    val gapDirection=if(gapSelector!=null && finalFound!=null){
                        val b=checkNotNull(gapAfter);check(gapButtonContext(finalTree,b,list))
                        val top=b.action.rect.top<list.top+rowMargin || b.label.rect.top<list.top+rowMargin
                        val bottom=b.action.rect.bottom>list.bottom-rowMargin || b.label.rect.bottom>list.bottom-rowMargin
                        check(top!=bottom){"Exact compact list control has no unique clipped edge"}
                        bottom
                    }else null
                    val terminalMarkersBefore=if(physicalPostRemovalAdd && found==null && finalFound==null)terminalAddMarkers(t,t.listNode())else null
                    val terminalMarkersAfter=if(physicalPostRemovalAdd && found==null && finalFound==null)terminalAddMarkers(finalTree,finalTree.listNode())else null
                    val terminalPhysicalCandidate=terminalMarkersBefore!=null || terminalMarkersAfter!=null
                    val terminalPhysicalReverse=if(terminalPhysicalCandidate){
                        val first=checkNotNull(terminalFirst);val last=checkNotNull(terminalFinal)
                        val proof=terminalMarkersBefore!=null && terminalMarkersBefore==terminalMarkersAfter &&
                            t.nodes.none(predicate) && finalTree.nodes.none(predicate) &&
                            first.sameList(last) && first.reverseOnly() && last.reverseOnly() &&
                            t.listNode().postDragRole?.actions==finalTree.listNode().postDragRole?.actions &&
                            c.physicalGapWindow?.same(fresh.physicalGapWindow)==true && samePhysicalPostRemovalScope() &&
                            !physicalTerminalReverseSent && SystemClock.elapsedRealtime()<deadline
                        if(!proof){
                            readinessSlots++;receipt(slot,RevealReadiness.CONTROL_CONTEXT_NOT_READY,fresh,*geometry,
                                "physicalTerminalReverseRequested" to JsonPrimitive(true),
                                "sameFreshTerminalMarkers" to JsonPrimitive(terminalMarkersBefore!=null && terminalMarkersBefore==terminalMarkersAfter),
                                "sameActualListAndBackwardOnly" to JsonPrimitive(first.sameList(last) && first.reverseOnly() && last.reverseOnly()))
                            settle();return@repeat
                        }
                        true
                    }else false
                    val down=when{
                        terminalPhysicalReverse->false
                        finalRow?.edge==RowEdge.TOP->false
                        finalRow?.edge==RowEdge.BOTTOM->true
                        gapDirection!=null->gapDirection
                        finalFound!=null && finalFound.rect.top<=list.top->false
                        finalFound!=null && finalFound.rect.bottom>=list.bottom->true
                        else->forward
                    }
                    val from=if(down)lane.lower else lane.upper
                    val to=if(down)lane.upper else lane.lower
                    // The latest compact actual 48-step drags cost 1387ms,
                    // and normal observations reached ~36ms/step. Compact
                    // 32 steps reserve a conservative 40ms/step plus the
                    // unchanged 300ms settle within the same 5s/max7 slots.
                    // The exact shallow later-row case needs only a small
                    // natural correction, not the prior 120dp distance.
                    // 16 steps at a conservative 60ms/step (observed worst
                    // 1544/32≈48.25) plus the SAME 300ms settle. No future
                    // slot/clock/deadline is granted by selecting it.
                    // Only the exact local, genuinely absent second row
                    // in BOTH existing snapshots may use 24 steps on the
                    // same measured safe fixed forward lane. Never speed
                    // an ambiguous, visible, reverse or derived gesture.
                    val localAbsentCadence=localSecondPhysical && !shallowCorrection && !derivedGap &&
                        row==null && finalRow==null && found==null && finalFound==null &&
                        t.nodes.none(predicate) && finalTree.nodes.none(predicate) && forward && down &&
                        paddedEndpointsClear(t,lane) && paddedEndpointsClear(finalTree,lane)
                    val localMarginCorrection=localSecondPhysical && shallowCorrection &&
                        finalRow?.button?.actionRect?.let{it.bottom<=list.bottom && contained(it,list)}==true
                    val steps=if(shallowCorrection)16 else if(localAbsentCadence)24 else if(rowSelector!=null){if(normalProbe)48 else 32}else 24
                    val nominalGestureMs=steps*5L
                    // Latest actual second-row 2310ms/32 (~72.2ms/step)
                    // warrants 80ms/step admission reserve only there,
                    // without changing the existing step count/safe route
                    // or the actual subsequent 300ms settle.
                    val measuredReserveMs=if(localSecondPhysical)steps*80L else if(shallowCorrection || localAbsentCadence)steps*60L else if(rowSelector!=null)steps*(if(normalProbe)25L else 40L)
                        else if(gapSelector!=null)steps*40L else 0L
                    val localRowCorrection=when{
                        localAbsentCadence->obj("mode" to str("ABSENT_FIXED_CADENCE"),"expectedRow" to JsonPrimitive(1),
                            "bothSnapshotsExactAbsent" to JsonPrimitive(true),"sameOriginalFixedLane" to JsonPrimitive(true),
                            "forwardDown" to JsonPrimitive(true),"paddedEndpointsBoth" to JsonPrimitive(true))
                        localMarginCorrection->obj("mode" to str("MARGIN_ONLY_SHALLOW"),"expectedRow" to JsonPrimitive(1),
                            "fullActionLabelContained" to JsonPrimitive(true),"deficitPx" to JsonPrimitive(checkNotNull(finalSmallDeficit)),
                            "rowMarginPx" to JsonPrimitive(rowMargin),"paddedEndpointsBoth" to JsonPrimitive(true))
                        else->null
                    }
                    val terminalCandidateReceipt=if(terminalPhysicalReverse){
                        val m=checkNotNull(terminalMarkersAfter)
                        obj("mode" to str("LOCAL_PHYSICAL_ADD_AFTER_REMOVE_TERMINAL_REVERSE"),
                            "sameCompleteFreshOwnedRootList" to JsonPrimitive(true),"sameActualBackwardOnlyInBoth" to JsonPrimitive(true),
                            "sameFreshTerminalMarkers" to JsonPrimitive(true),"exactTargetAbsentInBoth" to JsonPrimitive(true),
                            "sameRemovalTimerAndRawVmTwoRows" to JsonPrimitive(true),"actualOwnerGenerationAndImeClear" to JsonPrimitive(true),
                            "saveAction" to bounds(m.save.actionRect),"saveLabel" to bounds(m.save.labelRect),"discardLabel" to bounds(m.discardRect),
                            "listBounds" to bounds(list),"safeBounds" to bounds(safe),"density" to JsonPrimitive(density),
                            "slot" to JsonPrimitive(slot),"actualX" to JsonPrimitive(lane.x),"fromY" to JsonPrimitive(from),"toY" to JsonPrimitive(to),
                            "steps" to JsonPrimitive(steps),"minimumTravelPx" to JsonPrimitive(minTravel),"reserveMs" to JsonPrimitive(measuredReserveMs),
                            "budgetMs" to JsonPrimitive(revealBudgetMs),"maxSlots" to JsonPrimitive(7))
                    }else null
                    val rowGestureGeometry=if(localRowCorrection!=null)geometry+arrayOf("localSecondPhysicalRowCorrection" to localRowCorrection)else geometry
                    val actualGestureGeometry=if(terminalCandidateReceipt!=null)rowGestureGeometry+arrayOf("physicalTerminalReverseCandidate" to terminalCandidateReceipt)else rowGestureGeometry
                    receipt(slot,RevealReadiness.SWIPE_CANDIDATE,fresh,*actualGestureGeometry,
                        "actualX" to JsonPrimitive(lane.x),"fromY" to JsonPrimitive(from),"toY" to JsonPrimitive(to),
                        "travelPx" to JsonPrimitive(lane.lower-lane.upper),"startEndClear" to JsonPrimitive(true),
                        "higherWindowClear" to JsonPrimitive(true),"dismissibleOverlayClear" to JsonPrimitive(true),
                        "sameFreshWindowAndGeometry" to JsonPrimitive(true),"steps" to JsonPrimitive(steps),
                        "nominalGestureMs" to JsonPrimitive(nominalGestureMs),"measuredReserveMs" to JsonPrimitive(measuredReserveMs),"correctiveDirection" to (finalRow?.let{str(it.edge.name)}?:JsonNull),
                        "freshRow" to (if(rowSelector!=null)rowShape(finalRow,finalStable)else JsonNull),
                        "freshShallowDeficitPx" to (finalSmallDeficit?.let{JsonPrimitive(it)}?:JsonNull),
                        "remainingBeforeGestureMs" to JsonPrimitive(deadline-SystemClock.elapsedRealtime()))
                    check(owned() && deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L){"Workout not ready within shared reveal deadline"}
                    // Only the new derived compact gap has a passive
                    // Activity callback receipt. It is not proof of scroll
                    // progress or an alternate acceptance predicate.
                    var bindingCallback:ShortDragBinding?=null
                    var gapPre:RevealContext?=null
                    var gestureFailure:Throwable?=null
                    var gapAttempted=false
                    var delivered:Boolean?=null
                    if(derivedGap){
                        val admitted=checkNotNull(fresh.physicalGapWindow)
                        check(hardenedPhysicalGap && rowSelector==null && gapSelector!=null && steps==24)
                        // No observer on other gestures. If installing this
                        // passive observer is unavailable but the original
                        // callback remains untouched, the diagnostic is
                        // unknown; preserve the actual original input gate.
                        bindingCallback=onMain{a,_->
                            check(a.window===admitted.window && a.window.decorView===admitted.decor &&
                                a.window.decorView.windowToken===admitted.token)
                            val original=a.window.callback
                            if(original==null)null else {
                                val observer=ShortDragObserver(original)
                                val installed=runCatching{a.window.callback=observer;a.window.callback===observer}.getOrDefault(false)
                                if(installed)ShortDragBinding(a.window,original,observer) else {
                                    if(a.window.callback===observer)a.window.callback=original
                                    check(a.window.callback===original){"Actual gap callback changed"}
                                    null
                                }
                            }
                        }
                    }
                    try{
                        if(derivedGap){
                            val before=context();gapPre=before
                            val currentSafe=strongSystemSafe(before)
                            check(before.ready && c.physicalGapWindow?.same(before.physicalGapWindow)==true &&
                                currentSafe?.contentEquals(gapSystemSafe)==true &&
                                PhysicalGapAdmission.clearance(currentSafe,lane.x,lane.upper,lane.lower)>=0 &&
                                (bindingCallback?.let{binding->onMain{a,_->a.window===binding.window &&
                                    a.window.callback===binding.observer}}?:true) &&
                                deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L){
                                "Actual compact derived gap geometry or scope changed before gesture"
                            }
                            bindingCallback?.observer?.arm=ShortDragArm(SystemClock.uptimeMillis())
                            lastDerivedWindow=before.physicalGapWindow;physicalGapDelivered=true;gapAttempted=true
                        }
                        val dragStarted=SystemClock.elapsedRealtime()
                        check(!accessibilityNavigation){"No physical reveal fallback in local accessibility diagnostic"}
                        if(localSecondPhysical)check(swipes<3 && deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L){
                            "Local second-row navigation swipe cap or deadline exhausted"}
                        if(physicalPostRemovalAdd)check(!physicalTerminalReverseSent && samePhysicalPostRemovalScope())
                        if(terminalPhysicalReverse){
                            val actual=context()
                            check(steps==24 && !down && from<to && revealBudgetMs==5000L &&
                                actual.ready && fresh.physicalGapWindow?.same(actual.physicalGapWindow)==true &&
                                samePhysicalPostRemovalScope() && deadline-SystemClock.elapsedRealtime()>=measuredReserveMs+300L)
                        }
                        val accepted=device.swipe(lane.x,from,lane.x,to,steps)
                        if(derivedGap)delivered=accepted
                        check(accepted){"Actual list drag failed"}
                        physicalRevealCount++
                        val dragEnded=SystemClock.elapsedRealtime()
                        lastSwipeEndElapsed=dragEnded
                        attempts[attempts.lastIndex]=attempts.last().jsonObject.with("actualGestureMs" to JsonPrimitive(dragEnded-dragStarted))
                        swipes++;interiorSwipes++;resetRow()
                        if(terminalPhysicalReverse){
                            physicalTerminalReverseSent=true
                            terminalWitness=checkNotNull(terminalFinal).held()
                            terminalNative=checkNotNull(fresh.physicalGapWindow)
                            terminalBefore=checkNotNull(terminalMarkersAfter)
                            terminalReverseReceipt=checkNotNull(terminalCandidateReceipt).with(
                                "actualOneReverseGesture" to JsonPrimitive(true),"actualGestureMs" to JsonPrimitive(dragEnded-dragStarted),
                                "gestureEndedElapsedMs" to JsonPrimitive(dragEnded-started),"swipesAtReverse" to JsonPrimitive(swipes),
                                "physicalRevealCountAtReverse" to JsonPrimitive(physicalRevealCount))
                            check(SystemClock.elapsedRealtime()<deadline)
                        }
                        if(localSecondPhysical)check(SystemClock.elapsedRealtime()<deadline){"Local second-row navigation deadline exceeded after real swipe"}
                    }catch(e:Throwable){gestureFailure=e;throw e}
                    finally{
                        if(derivedGap){
                            val binding=bindingCallback
                            binding?.observer?.arm=null
                            // Restore the exact previous callback even if the
                            // Activity lost foreground; never launch another
                            // Activity or inspect a foreign window.
                            val restore=if(binding==null)null else runCatching{
                                var outcome:Result<Unit>?=null
                                instrumentation.runOnMainSync{outcome=runCatching{
                                    check(binding.window.callback===binding.observer)
                                    binding.window.callback=binding.original
                                    check(binding.window.callback===binding.original)
                                }}
                                checkNotNull(outcome).getOrThrow()
                            }
                            val restored=restore?.isSuccess
                            val gapPost=runCatching{context()}.getOrNull()
                            val read=runCatching{binding?.observer?.readback()}.getOrNull()
                            fun kind(action:Int)=when(action){
                                MotionEvent.ACTION_DOWN->"DOWN"
                                MotionEvent.ACTION_MOVE->"MOVE"
                                MotionEvent.ACTION_UP->"UP"
                                MotionEvent.ACTION_CANCEL->"CANCEL"
                                else->"OTHER"
                            }
                            val events=read?.events.orEmpty()
                            val detail=events.map{e->obj("kind" to str(kind(e.action)),
                                "pointerCount" to JsonPrimitive(e.pointers),
                                "x" to (e.current.x.takeIf{it.isFinite()}?.let{JsonPrimitive(it)}?:JsonNull),
                                "y" to (e.current.y.takeIf{it.isFinite()}?.let{JsonPrimitive(it)}?:JsonNull),
                                "fromArmMs" to JsonPrimitive(e.current.fromArmMs),
                                "historySize" to JsonPrimitive(e.historySize),"originalHandled" to JsonPrimitive(e.handled))}
                            // Bounded first 31 actual events + last, aggregate
                            // counts from the existing 128-event/256-sample
                            // cap. No input text, window title or foreign UI.
                            val sampled=if(detail.size<=32)detail else detail.take(31)+detail.last()
                            val passive=obj("diagnosticOnly" to JsonPrimitive(true),
                                "observerInstalled" to JsonPrimitive(binding!=null),
                                "callbackRestored" to (restored?.let{JsonPrimitive(it)}?:JsonNull),
                                "captureFailed" to (read?.let{JsonPrimitive(it.captureFailed)}?:JsonNull),
                                "overflow" to (read?.let{JsonPrimitive(it.overflow)}?:JsonNull),
                                "attempted" to JsonPrimitive(gapAttempted),
                                "injectionReturned" to (delivered?.let{JsonPrimitive(it)}?:JsonNull),
                                "eventCount" to JsonPrimitive(events.size),"sampleCount" to JsonPrimitive(read?.sampleCount?:0),
                                "actionCounts" to JsonObject(listOf("DOWN","MOVE","UP","CANCEL","OTHER").associateWith{k->
                                    JsonPrimitive(events.count{kind(it.action)==k})}),
                                "events" to JsonArray(sampled),"before" to gapContextShape(gapPre),"after" to gapContextShape(gapPost))
                            attempts[attempts.lastIndex]=attempts.last().jsonObject.with("physicalGapDelivery" to passive)
                            restore?.exceptionOrNull()?.let{e->gestureFailure?.addSuppressed(e)?:throw e}
                            // A missing event receipt is diagnostic unknown,
                            // not a fabricated success. Actual scope/focus loss
                            // however prohibits any subsequent input.
                            if(gestureFailure==null)check(gapPost?.ready==true &&
                                c.physicalGapWindow?.same(gapPost?.physicalGapWindow)==true){
                                "Actual Activity or owner scope lost after compact derived gap"
                            }
                        }
                    }
                    settle()
                    if(derivedGap){
                        val settledGap=runCatching{context()}.getOrNull()
                        attempts[attempts.lastIndex]=attempts.last().jsonObject.with("physicalGapAfterSettle" to gapContextShape(settledGap))
                        check(settledGap?.ready==true && c.physicalGapWindow?.same(settledGap.physicalGapWindow)==true){
                            "Actual Activity or owner scope lost while compact derived gap settled"
                        }
                    }
                }
                error("Actual workout action not reachable after bounded user scroll")
            }catch(e:Throwable){
                runCatching{record("control-readiness-failed","controlReadiness" to controlFailureShape(observed,predicate,ControlReadiness.LIST_REVEAL),
                    "revealReadiness" to obj("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"actualSwipes" to JsonPrimitive(swipes),
                        "attempts" to JsonArray(attempts),"expectedRow" to (expectedRow?.let{rowReadinessShape(observed,it)}?:JsonNull)).let{
                            if(localSecondPhysical)it.with("localSecondRowNavigationFailure" to secondRowNavigation(false))else it
                        })}
                throw e
            }finally{terminalFirst?.recycle();terminalFinal?.recycle();terminalWitness?.recycle()}
        }
        // The only local input phase that follows a verified 501 reveal.
        // The ordinary physical click has already succeeded. This replaces
        // the old wait-ready then fresh-probe race inside the original five
        // seconds; nothing here taps, scrolls, moves focus or opens IME.
        fun typeLocalInvalidLoad(pre:FieldTapTarget,hand:LocalInvalidLoadHandoff,physicalTapElapsedMs:Long):VerifiedWorkoutInput {
            val started=SystemClock.elapsedRealtime();val stable=LocalKeyboardAdmission.Stability(started)
            val edit=hand.edit
            check(admittedVenue && accessibilityNavigation && !focusedDefault && !normalProbe &&
                hand.expected.owner==uid && hand.expected.capture==capture && hand.expected.exercise==0 &&
                hand.expected.set==2 && hand.expected.duration==45L && pre.windowId==hand.root.windowId &&
                LocalKeyboardAdmission.physicalTapReturnedInTime(0L,physicalTapElapsedMs) &&
                (if(edit==LocalLoadEdit.INVALID)report["localInvalidLoadReveal"]?.jsonObject?.get("exactFullPhysicalTarget")==JsonPrimitive(true)
                 else report["localLoadCorrectionPhysical"]?.jsonObject?.get("onePhysicalTap")==JsonPrimitive(true) &&
                    report["localInvalidRefusal"]?.jsonObject?.get("actualRefusalAndErrorDismissed")==JsonPrimitive(true)))
            val window=pre.windowId;val key=LocalWorkoutField.THIRD_LOAD
            val kept=hand.sources
            val loadSource=checkNotNull(kept["load"]).source;val rootSource=checkNotNull(kept["root"]).source
            check(pre.path==checkNotNull(kept["load"]).original.path && pre.rect==checkNotNull(kept["load"]).original.rect)
            val original=hand.draft
            if(edit==LocalLoadEdit.CORRECTION)check(checkNotNull(kept["load"]).original.text==edit.before &&
                original.getValue("exercises").jsonArray.single().jsonObject.getValue("sets").jsonArray[2].jsonObject.let{
                    it["weight"]==str(edit.before) && it["reps"]==str("10")})
            // Pure expected-state calculation ONLY; no direct draft write.
            val edited=es.codeoverdose.gym.domain.Capture.editSet(original,0,2,"weight",edit.after)
            val navBefore=accessibilityActionCount;val physicalBefore=physicalRevealCount
            var acted=false;var stableMs=0L;var actionElapsed=0L;var readbackElapsed=0L
            var lastScope:JsonObject?=null;var last:JsonObject?=null;var lastShape:JsonObject?=null
            var lastHigher:JsonObject?=null;var armedHigher:JsonObject?=null;var readbackHigher:JsonObject?=null
            var accepted:LocalInvalidInputKey?=null;var finalRead:LocalInvalidInputKey?=null
            var finalPreActionClauses:JsonObject?=null
            val preActionRearms=mutableListOf<JsonObject>()
            var rearmedKey:LocalInvalidInputKey?=null
            var priorInventory:ScopedOwnedInventory?=null
            var priorReadyKey:LocalInvalidInputKey?=null
            var readbackNullChildDiscard:JsonObject?=null
            var readbackPassiveDiscard:JsonObject?=null;var readbackPassivePriorIndex:Int?=null
            var readbackPassiveFailure:JsonObject?=null
            var readbackPassiveFirstReproved=false;var readbackPassiveFreshReproved=false
            var correctionStaleReadbackDiscard:JsonObject?=null
            var correctionStaleReadbackDiagnostic:JsonObject?=null
            fun alreadyReadbackDiscarded()=readbackNullChildDiscard!=null || readbackPassiveDiscard!=null ||
                correctionStaleReadbackDiscard!=null
            var enumerationFailure:JsonObject?=null
            val peripheralRecoveries=mutableListOf<JsonObject>()
            val focusViewportDiscards=mutableListOf<JsonObject>()
            val focusRefreshRecoveries=mutableListOf<JsonObject>()
            var focusRefreshFailure:JsonObject?=null
            var pendingFocusRefreshKey:LocalInvalidInputKey?=null
            var pendingFocusRefreshIndex:Int?=null
            var pendingFocusRefreshComplete=false
            var pendingFocusDiscardKey:LocalInvalidInputKey?=null
            val focusDismissalDiscards=mutableListOf<JsonObject>()
            var focusDismissalFailure:JsonObject?=null
            var pendingFocusDismissalKey:LocalInvalidInputKey?=null
            var pendingFocusDismissalIndex:Int?=null
            var pendingFocusDismissalComplete=false
            val focusDismissalAbsentSources=mutableListOf<AccessibilityNodeInfo>()
            var lastReadyElapsed:Long?=null
            // The one exact prior complete ready inventory has a passive
            // checkpoint identity. Neither a mismatch nor another stage
            // can synthesize a coherent FOCUS/FINAL predecessor.
            var lastReadyStage:InitialViewportReadyStage?=null
            data class FinalViewportLock(val key:LocalInvalidInputKey,val inventory:ScopedOwnedInventory,
                val windows:Set<Window>,val clip:Rect)
            var finalViewportLock:FinalViewportLock?=null
            var finalViewportReceipt:JsonObject?=null;var finalViewportDiagnostic:JsonObject?=null
            var finalViewportLockChecks=0
            fun readOnlyRecoveryCount()=preActionRearms.size+peripheralRecoveries.size+focusViewportDiscards.size+
                focusRefreshRecoveries.size+focusDismissalDiscards.size+(if(finalViewportReceipt!=null)1 else 0)
            var lastTree:Tree?=null;var lastOwn:Window?=null;var lastKeyboard:Window?=null;var lastClip:Rect?=null
            val states=mutableListOf<JsonObject>();var stateCount=0
            val labelCopies=mutableListOf<AccessibilityNodeInfo>()
            val correctionSeed=hand.correctionPreLabel
            check(correctionSeed==null || edit==LocalLoadEdit.CORRECTION)
            var boundLabel:AccessibilityNodeInfo?=correctionSeed?.let{AccessibilityNodeInfo.obtain(it.source).also{copy->labelCopies+=copy}}
            var boundPassive:Boolean?=if(correctionSeed!=null)true else null
            var correctionSeedFirstMode:String?=null
            fun note(stage:String,clauses:JsonObject){
                stateCount++
                val shape=clauses.with("stage" to str(stage))
                last=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                if(shape!=lastShape && states.size<7)states+=checkNotNull(last)
                lastShape=shape
            }
            fun hardScope(reading:Boolean):Boolean {
                val auth=app.auth.scope();val rawDraft=app.database.draft(uid);val queueClear=app.database.pending(uid).isEmpty()
                val rawOwner=auth==accessibilityScope && auth.uid==uid
                val dbDraftAllowed=rawDraft==original || reading && rawDraft==edited
                val rawDefault=app.database.setting(uid,"rest.default.duration")=="10"
                val timer=app.timer.state()?.let{focusedTimeline(it,hand.expected)}==true
                val vm=onMain{a,v->listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===hand.window &&
                    a.window.decorView===hand.root.decor && a.window.decorView.windowToken===hand.root.token && v.editors.screen.value=="session",
                    v.state.account?.uid==uid && v.state.ownerGeneration==auth.generation,
                    v.state.draft==original || reading && v.state.draft==edited,
                    v.state.restDefaultDuration==10L,v.state.rest?.let{focusedTimeline(it,hand.expected)}==true,v.state.draft==edited)}
                lastScope=obj("rawOwnerGeneration" to JsonPrimitive(rawOwner),"rawDraftAllowed" to JsonPrimitive(dbDraftAllowed),
                    "rawDefaultTen" to JsonPrimitive(rawDefault),"rawTimeline" to JsonPrimitive(timer),"wholeQueueUnchanged" to JsonPrimitive(queueClear),
                    "vmResumedSessionWindow" to JsonPrimitive(vm[0]),"vmOwnerGeneration" to JsonPrimitive(vm[1]),
                    "vmDraftAllowed" to JsonPrimitive(vm[2]),"vmDefaultTen" to JsonPrimitive(vm[3]),"vmTimeline" to JsonPrimitive(vm[4]),
                    "rawVmExactlyEdited" to JsonPrimitive(rawDraft==edited && vm[5]),
                    "navigationUnchanged" to JsonPrimitive(accessibilityActionCount==navBefore && physicalRevealCount==physicalBefore))
                check(rawOwner && dbDraftAllowed && rawDefault && timer && queueClear && vm.take(5).all{it} &&
                    accessibilityActionCount==navBefore && physicalRevealCount==physicalBefore)
                return if(reading)rawDraft==edited && vm[5] else true
            }
            fun nativeParent(root:LocalActivityImeRoot):LocalHandleParent=onMain{a,_->
                check(a.window===hand.window && a.window.decorView===root.decor && root.decor===hand.root.decor &&
                    root.decor.windowToken===root.token && root.token===hand.root.token && root.windowId==window)
                LocalHandleParent(root.decor,root.token,a.window)
            }
            fun actualFocus(source:AccessibilityNodeInfo,deadline:Long,value:String):Boolean {
                val root=appRoot(true,window)
                try{
                    refreshedDragNode(root,window,deadline);check(root==rootSource)
                    val actual=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    try{
                        if(actual==null)return false
                        refreshedDragNode(actual,window,deadline)
                        return actual==source && actual.isFocused && actual.isEditable && actual.isVisibleToUser && actual.isEnabled &&
                            actual.text?.toString()==value && actual.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}
                    }finally{actual?.recycle()}
                }finally{root.recycle()}
            }
            fun recoverPeripheral(miss:ScopedPeripheralMiss,deadline:Long,stage:String):Nothing{
                try{
                    val prior=checkNotNull(priorInventory);val priorKey=checkNotNull(priorReadyKey)
                    check(stage in setOf("FINAL","ARMED") && !acted && accepted==priorKey &&
                        readOnlyRecoveryCount()<3 && hardScope(false))
                    val missedIndex=prior.index(miss.source)
                    check(missedIndex>=0 && missedIndex !in prior.critical &&
                        peripheralPassiveLeaf(prior.entries[missedIndex].node))
                    val critical=readRetainedDragSources(kept,window,deadline)
                    try{
                        val r=checkNotNull(critical["root"]);val l=checkNotNull(critical["list"]);val f=checkNotNull(critical["load"])
                        val exactRetained=r.source==rootSource && l.source==checkNotNull(kept["list"]).source &&
                            f.source==loadSource && r.node==priorKey.rootNode && l.node==priorKey.listNode &&
                            f.node==priorKey.field && f.node.text==edit.before && f.node.focused
                        // Prove the failed source is not ANY current
                        // critical source or its actual reciprocal ancestor.
                        for((kind,item) in critical)check(dragCurrentPath(item.source,r.source,l.source,window,deadline,
                            kind !in setOf("root","list"),forbiddenSource=miss.source)==item.node.path)
                        fun exactStored(item:ScopedOwnedSource):Boolean{
                            val actual=AccessibilityNodeInfo.obtain(item.source)
                            try{
                                refreshedDragNode(actual,window,deadline)
                                val currentPath=dragCurrentPath(actual,r.source,l.source,window,deadline,true,forbiddenSource=miss.source)
                                refreshedDragNode(actual,window,deadline)
                                return actual==item.source && currentPath==item.node.path && dragNode(actual,currentPath)==item.node
                            }finally{actual.recycle()}
                        }
                        val loadLabel=prior.entries.single{it.source==priorKey.labelSource}
                        val exactLoadLabel=exactStored(loadLabel) && (if(loadLabel.source==loadSource)
                            priorKey.label.path==priorKey.field.path && f.node.desc==key.literal
                            else currentPassiveRepsLabel(f.source,loadLabel.source,priorKey.label,window,deadline,priorKey.viewport,true,key))
                        val repsLabel=prior.entries.single{LocalWorkoutField.THIRD_REPS.exact(it.node)}
                        val repsField=if(repsLabel.node.editable)repsLabel else prior.entries[checkNotNull(repsLabel.parentIndex)]
                        val rep=repsField.node
                        val exactReps=rep.text=="10" && rep.visible && rep.enabled && rep.editable && !rep.focused &&
                            rep.clickable && rep.actionClick && contained(rep.rect,priorKey.viewport) && contained(rep.rect,priorKey.root) &&
                            exactStored(repsField) && exactStored(repsLabel) &&
                            (if(repsLabel.source==repsField.source)rep.desc==LocalWorkoutField.THIRD_REPS.literal
                             else currentPassiveRepsLabel(repsField.source,repsLabel.source,repsLabel.node,window,deadline,
                                 priorKey.viewport,true,LocalWorkoutField.THIRD_REPS))
                        val focus=actualFocus(loadSource,deadline,edit.before)
                        val native=checkNotNull(localActivityImeRoot(window));val ime=localImeWindow()
                        val exactNative=LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,native.decor,native.token) &&
                            nativeParent(native).window===hand.window && native.bounds==priorKey.nativeBounds
                        val exactIme=native.ime==true && ime.shown==true && ime.count==1 && ime.windowId==priorKey.imeWindow
                        val higher=nativeInputHigherRegion(checkNotNull(lastTree),checkNotNull(lastOwn),checkNotNull(lastKeyboard),
                            checkNotNull(lastClip),nativeParent(native))
                        val exactHigher=higher.clear && higher.handle==priorKey.handle
                        val scope=hardScope(false)
                        val freshNative=checkNotNull(localActivityImeRoot(window));val freshIme=localImeWindow()
                        val finalNativeIme=LocalModalAdmission.sameNative(native.decor,native.token,freshNative.decor,freshNative.token) &&
                            nativeParent(freshNative).window===hand.window && freshNative.bounds==native.bounds && freshNative.ime==true && freshIme==ime
                        val allow=exactRetained && exactLoadLabel && exactReps && focus && exactNative && exactIme &&
                            exactHigher && scope && finalNativeIme && SystemClock.elapsedRealtime()<deadline
                        val proof=obj("peripheralNode" to miss.receipt,"entireIncompleteEnumerationDiscarded" to JsonPrimitive(true),
                            "sameCriticalRetainedRootListLoad" to JsonPrimitive(exactRetained),
                            "currentCriticalChainsExcludeMissedSource" to JsonPrimitive(true),"sameExactLoadLabel" to JsonPrimitive(exactLoadLabel),
                            "sameActualRepsTenAndLabel" to JsonPrimitive(exactReps),"sameActualFocus" to JsonPrimitive(focus),
                            "sameNativeActivity" to JsonPrimitive(exactNative),"sameActualBoundIme" to JsonPrimitive(exactIme),
                            "sameActualHigherProof" to JsonPrimitive(exactHigher),"exactWholeRawVmScope" to JsonPrimitive(scope),
                            "finalNativeImeReproved" to JsonPrimitive(finalNativeIme),"allowed" to JsonPrimitive(allow),
                            "noSetTextAttempted" to JsonPrimitive(!acted))
                        note("PERIPHERAL_DISCARD_PROOF",proof)
                        check(allow){"Peripheral refresh miss did not have complete positive critical reproof"}
                        throw ScopedPeripheralReobserve(priorKey,proof)
                    }finally{critical.values.forEach{it.source.recycle()}}
                }finally{miss.source.recycle()}
            }
            fun focusEndpoints(prior:ScopedOwnedInventory,priorKey:LocalInvalidInputKey):Map<String,ScopedOwnedSource>{
                fun exact(source:AccessibilityNodeInfo)=prior.entries.single{it.source==source}
                val loadLabel=exact(priorKey.labelSource)
                val repsLabel=prior.entries.single{LocalWorkoutField.THIRD_REPS.exact(it.node)}
                val repsField=if(repsLabel.node.editable)repsLabel else prior.entries[checkNotNull(repsLabel.parentIndex)]
                return linkedMapOf("root" to exact(rootSource),"list" to exact(checkNotNull(kept["list"]).source),
                    "load" to exact(loadSource),"loadLabel" to loadLabel,"reps" to repsField,"repsLabel" to repsLabel)
            }
            fun focusChains(prior:ScopedOwnedInventory,priorKey:LocalInvalidInputKey):Map<String,Set<Int>> =
                focusEndpoints(prior,priorKey).mapValues{(_,item)->
                    val chain=mutableSetOf<Int>();var at:Int?=prior.index(item.source)
                    while(at!=null){val index=checkNotNull(at);check(index in prior.entries.indices && chain.add(index))
                        at=prior.entries[index].parentIndex}
                    chain.toSet()}
            // The missed prior passive source may never be hidden by the
            // next complete tree. The actual current inventory must contain
            // its same reciprocal parent/index and stable nonaction role.
            fun completeReadbackPassiveSource(complete:ScopedOwnedInventory,missedIndex:Int):Int{
                val prior=checkNotNull(priorInventory);val old=prior.entries[missedIndex]
                val currentIndex=complete.index(old.source);check(currentIndex>=0 && currentIndex !in complete.critical)
                val current=complete.entries[currentIndex]
                val oldParent=prior.entries[checkNotNull(old.parentIndex)]
                val currentParent=complete.entries[checkNotNull(current.parentIndex)]
                val count=checkNotNull(oldParent.node.postDragRole).childCount
                val childIndex=old.node.path.last()
                check(current.source==old.source && samePeripheralRole(old.node,current.node) && current.node.path==old.node.path &&
                    currentParent.source==oldParent.source && currentParent.node.path==oldParent.node.path &&
                    current.node.path.dropLast(1)==currentParent.node.path && nonActionParent(oldParent.node) && nonActionParent(currentParent.node) &&
                    dragRole(oldParent.node,currentParent.node) && oldParent.node.postDragRole?.actions==currentParent.node.postDragRole?.actions &&
                    count in 1..2048 && childIndex in 0 until count && currentParent.node.postDragRole?.childCount==count &&
                    complete.entries.count{it.source==old.source}==1 && complete.entries.count{it.source==oldParent.source}==1)
                return currentIndex
            }
            fun recoverFocusRefresh(miss:ScopedFocusRefreshMiss,deadline:Long,stage:String):Nothing{
                try{
                    val prior=checkNotNull(priorInventory);val priorKey=checkNotNull(priorReadyKey)
                    val priorElapsed=checkNotNull(lastReadyElapsed);val missedIndex=prior.index(miss.source)
                    check(edit==LocalLoadEdit.INVALID && stage=="FOCUS" && !acted && accepted==null && rearmedKey==null &&
                        pendingFocusDiscardKey==null && pendingFocusRefreshKey==null && readOnlyRecoveryCount()<3 &&
                        missedIndex>=0 && hardScope(false))
                    val endpointMap=focusEndpoints(prior,priorKey);val chains=focusChains(prior,priorKey)
                    val priorMembership=chains.mapValues{(_,chain)->missedIndex in chain}
                    val recordedMembership=miss.receipt["actualPriorEndpointChains"] as? JsonObject
                    check(recordedMembership==JsonObject(priorMembership.mapValues{JsonPrimitive(it.value)}))
                    val currentMembership=linkedMapOf<String,Boolean>()
                    val critical=readRetainedDragSources(kept,window,deadline)
                    try{
                        val r=checkNotNull(critical["root"]);val l=checkNotNull(critical["list"]);val f=checkNotNull(critical["load"])
                        val exactRetained=r.source==rootSource && l.source==checkNotNull(kept["list"]).source && f.source==loadSource &&
                            r.node==priorKey.rootNode && r.node.rect==priorKey.root && l.node==priorKey.listNode && l.node.rect==priorKey.viewport &&
                            f.node==priorKey.field && f.node.text==edit.before && f.node.focused
                        val actualRoot=appRoot(true,window)
                        val rootExact=try{refreshedDragNode(actualRoot,window,deadline);actualRoot==rootSource && dragNode(actualRoot,emptyList())==r.node}
                            finally{actualRoot.recycle()}
                        fun exactEndpoint(name:String,item:ScopedOwnedSource):Boolean{
                            val current=AccessibilityNodeInfo.obtain(item.source);var member=false
                            try{
                                refreshedDragNode(current,window,deadline)
                                val path=dragCurrentPath(current,r.source,l.source,window,deadline,name !in setOf("root","list"),
                                    observeActualAncestor={ancestor->if(ancestor==miss.source)member=true})
                                refreshedDragNode(current,window,deadline)
                                currentMembership[name]=member
                                return current==item.source && path==item.node.path && dragNode(current,path)==item.node
                            }finally{current.recycle()}
                        }
                        val endpointsExact=endpointMap.mapValues{(name,item)->exactEndpoint(name,item)}.values.all{it}
                        val actualMembershipMatches=currentMembership==priorMembership
                        val missed=prior.entries[missedIndex];val missedParent=prior.entries[checkNotNull(missed.parentIndex)]
                        val again=AccessibilityNodeInfo.obtain(miss.source)
                        val exactMissed=try{
                            refreshedDragNode(again,window,deadline)
                            val currentPath=dragCurrentPath(again,r.source,l.source,window,deadline,false)
                            refreshedDragNode(again,window,deadline)
                            val p=checkNotNull(again.parent)
                            try{refreshedDragNode(p,window,deadline)
                                again==missed.source && p==missedParent.source && currentPath==missed.node.path &&
                                    dragNode(again,currentPath)==missed.node && dragNode(p,currentPath.dropLast(1))==missedParent.node}
                            finally{p.recycle()}
                        }finally{again.recycle()}
                        val loadLabel=checkNotNull(endpointMap["loadLabel"]);val repsField=checkNotNull(endpointMap["reps"])
                        val repsLabel=checkNotNull(endpointMap["repsLabel"]);val rep=repsField.node
                        val exactLoadLabel=loadLabel.node==priorKey.label && (if(loadLabel.source==loadSource)
                            priorKey.label.path==priorKey.field.path && f.node.desc==key.literal
                            else currentPassiveRepsLabel(f.source,loadLabel.source,priorKey.label,window,deadline,priorKey.viewport,true,key))
                        val exactReps=rep.text=="10" && rep.visible && rep.enabled && rep.editable && !rep.focused &&
                            rep.clickable && rep.actionClick && contained(rep.rect,priorKey.viewport) && contained(rep.rect,priorKey.root) &&
                            (if(repsLabel.source==repsField.source)rep.desc==LocalWorkoutField.THIRD_REPS.literal
                             else currentPassiveRepsLabel(repsField.source,repsLabel.source,repsLabel.node,window,deadline,
                                 priorKey.viewport,true,LocalWorkoutField.THIRD_REPS))
                        val focus=actualFocus(loadSource,deadline,edit.before)
                        val native=checkNotNull(localActivityImeRoot(window));val ime=localImeWindow()
                        val exactNative=LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,native.decor,native.token) &&
                            nativeParent(native).window===hand.window && native.bounds==priorKey.nativeBounds &&
                            contained(r.node.rect,native.bounds) && contained(l.node.rect,r.node.rect) &&
                            contained(f.node.rect,l.node.rect) && f.node.rect.width()/density>=48f && f.node.rect.height()/density>=48f
                        val exactIme=native.ime==true && ime.shown==true && ime.count==1 && ime.windowId==priorKey.imeWindow
                        val higher=nativeInputHigherRegion(checkNotNull(lastTree),checkNotNull(lastOwn),checkNotNull(lastKeyboard),
                            checkNotNull(lastClip),nativeParent(native))
                        val exactHigher=higher.clear && higher.handle==priorKey.handle
                        val scope=hardScope(false)
                        val freshNative=checkNotNull(localActivityImeRoot(window));val freshIme=localImeWindow()
                        val finalNativeIme=LocalModalAdmission.sameNative(native.decor,native.token,freshNative.decor,freshNative.token) &&
                            nativeParent(freshNative).window===hand.window && freshNative.bounds==native.bounds && freshNative.ime==true && freshIme==ime
                        val allow=exactRetained && rootExact && endpointsExact && actualMembershipMatches && exactMissed &&
                            exactLoadLabel && exactReps && focus && exactNative && exactIme && exactHigher && scope && finalNativeIme &&
                            readOnlyRecoveryCount()<3 && SystemClock.elapsedRealtime()<deadline
                        val proof=obj("focusNode" to miss.receipt,"priorReadyElapsedMs" to JsonPrimitive(priorElapsed),
                            "entireIncompleteEnumerationDiscarded" to JsonPrimitive(true),"sameCriticalRetainedRootListLoad" to JsonPrimitive(exactRetained),
                            "sameActualAppRoot" to JsonPrimitive(rootExact),"allSixActualCriticalEndpointsExact" to JsonPrimitive(endpointsExact),
                            "currentActualEndpointChains" to JsonObject(currentMembership.mapValues{JsonPrimitive(it.value)}),
                            "samePriorCurrentActualChainMembership" to JsonPrimitive(actualMembershipMatches),
                            "failedActualSourceAndParentReproved" to JsonPrimitive(exactMissed),
                            "sameExactLoadLabel" to JsonPrimitive(exactLoadLabel),"sameActualRepsTenAndLabel" to JsonPrimitive(exactReps),
                            "sameActualFocus" to JsonPrimitive(focus),"sameNativeActivity" to JsonPrimitive(exactNative),
                            "sameActualBoundIme" to JsonPrimitive(exactIme),"sameActualHigherProof" to JsonPrimitive(exactHigher),
                            "exactWholeRawVmScope" to JsonPrimitive(scope),"finalNativeImeReproved" to JsonPrimitive(finalNativeIme),
                            "allowed" to JsonPrimitive(allow),"noSetTextAttempted" to JsonPrimitive(!acted))
                        note("FOCUS_REFRESH_DISCARD_PROOF",proof)
                        check(allow){"Initial FOCUS source recovery did not have complete actual critical reproof"}
                        throw ScopedFocusRefreshReobserve(priorKey,missedIndex,proof)
                    }finally{critical.values.forEach{it.source.recycle()}}
                }finally{miss.source.recycle()}
            }
            fun sameNonGeometry(a:Node,b:Node)=a.copy(path=b.path,rect=b.rect)==b
            fun sameListExceptCount(a:Node,b:Node):Boolean{
                val ar=a.postDragRole?:return false;val br=b.postDragRole?:return false
                return a.copy(path=b.path,rect=b.rect,postDragRole=ar.copy(childCount=br.childCount))==b
            }
            fun sameKnownHandle(a:LocalHandleIdentity?,b:LocalHandleIdentity?)=
                if(a==null)b==null else b!=null && a.view===b.view && a.token===b.token && a.windowId==b.windowId
            // The same complete reciprocal inventory and six endpoint
            // identities used by initial FOCUS recovery; only the one
            // independently proved list Node may differ. Never infer a
            // source/ancestor from geometry or replace a missing source.
            fun exactViewportChains(old:ScopedOwnedInventory,oldKey:LocalInvalidInputKey,
                current:ScopedOwnedInventory,currentKey:LocalInvalidInputKey):Boolean{
                val priorEndpoints=focusEndpoints(old,oldKey);val nextEndpoints=focusEndpoints(current,currentKey)
                val priorChains=focusChains(old,oldKey);val nextChains=focusChains(current,currentKey)
                val listSource=checkNotNull(kept["list"]).source
                if(priorEndpoints.size!=6 || priorEndpoints.keys!=nextEndpoints.keys || priorChains.keys!=nextChains.keys)return false
                return priorEndpoints.all{(name,endpoint)->
                    val oldChain=checkNotNull(priorChains[name]);val newChain=checkNotNull(nextChains[name])
                    endpoint.source==checkNotNull(nextEndpoints[name]).source &&
                        oldChain.map{old.entries[it].source}.toSet()==newChain.map{current.entries[it].source}.toSet() &&
                        oldChain.all{index->
                            val before=old.entries[index];val j=current.index(before.source)
                            if(j<0 || j !in newChain)false else{
                                val after=current.entries[j]
                                val listExact=before.source!=listSource || before.node==oldKey.listNode && after.node==currentKey.listNode
                                val expected=if(before.source==listSource)currentKey.listNode else before.node
                                listExact && before.source==after.source && after.node==expected &&
                                    before.parentIndex?.let{old.entries[it].source}==after.parentIndex?.let{current.entries[it].source}
                            }
                        }
                }
            }
            fun observe(expectedValue:String,reading:Boolean,deadline:Long,stage:String):LocalInvalidInputKey? {
                check(SystemClock.elapsedRealtime()<deadline)
                val scopeReady=hardScope(reading)
                val native=checkNotNull(localActivityImeRoot(window))
                check(LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,native.decor,native.token))
                val parent=nativeParent(native)
                val ime=localImeWindow()
                val imeShown=ime.shown==true && ime.count==1 && ime.windowId!=null && native.ime==true
                val imeClear=ime.shown==false && ime.count==0 && ime.windowId==null && native.ime==false
                if(!imeShown){
                    note("IME_PENDING",obj("sameNativeRootToken" to JsonPrimitive(true),
                        "imeWindowShown" to (ime.shown?.let{JsonPrimitive(it)}?:JsonNull),
                        "imeInsetsShown" to (native.ime?.let{JsonPrimitive(it)}?:JsonNull),"imeWindowCount" to JsonPrimitive(ime.count),
                        "bothImeClear" to JsonPrimitive(imeClear),"scope" to checkNotNull(lastScope)))
                    // Read-only natural transition. No input on clear,
                    // discordant or unknown IME or on a different source.
                    check(ime.shown!=null && native.ime!=null){"Unknown actual IME signal in local invalid load input"}
                    return null
                }
                // Only an already-edited initial501 readback may discard one
                // incomplete identity read. No unavailable slot is inferred
                // from its index; every original reciprocal proof remains.
                val readbackAnchor=accepted
                val priorReadbackInventory=priorInventory
                val readbackMode=edit==LocalLoadEdit.INVALID && reading && acted && expectedValue==edit.after && stage in setOf("READBACK","FRESH_READBACK")
                val eligibleReadback=readbackMode && scopeReady && !alreadyReadbackDiscarded() &&
                    readbackAnchor!=null && readbackAnchor==priorReadyKey &&
                    lastReadyStage==InitialViewportReadyStage.ARMED && priorReadbackInventory!=null &&
                    readbackAnchor.ownerWindow==window && readbackAnchor.nativeBounds==native.bounds &&
                    imeShown && ime.windowId==readbackAnchor.imeWindow
                val missingReadbackChild:((String,AccessibilityNodeInfo,AccessibilityNodeInfo,Int,Int,Int)->Unit)?=
                    if(eligibleReadback)({kind,child,parent,count,index,depth->
                        val prior=checkNotNull(priorReadbackInventory)
                        val childIndex=prior.index(child);val parentIndex=prior.index(parent)
                        val originIndex=kept[kind]?.source?.let{prior.index(it)}?:-1
                        val childEntry=prior.entries.getOrNull(childIndex)
                        val parentEntry=prior.entries.getOrNull(parentIndex)
                        val origin=prior.entries.getOrNull(originIndex)
                        val priorCount=parentEntry?.node?.postDragRole?.childCount
                        val priorChildSlot=childEntry?.node?.path?.lastOrNull()
                        val relativeElapsed=SystemClock.elapsedRealtime()-(deadline-5000L)
                        val knownRelation=kind in setOf("list","load") && child!=parent &&
                            ownedDragNode(child,window) && ownedDragNode(parent,window) &&
                            prior.entries.size in 2..256 && childEntry!=null && parentEntry!=null && origin!=null &&
                            prior.entries.count{it.source==child}==1 && prior.entries.count{it.source==parent}==1 &&
                            childEntry.parentIndex==parentIndex && childEntry.node.path.dropLast(1)==parentEntry.node.path &&
                            depth in 0..39 && origin.node.path.size-childEntry.node.path.size==depth &&
                            origin.node.path.take(childEntry.node.path.size)==childEntry.node.path &&
                            count in 1..2048 && priorCount==count && priorChildSlot!=null && priorChildSlot in 0 until count &&
                            index in 0 until count && relativeElapsed in 0L until 5000L
                        if(knownRelation)throw ScopedReadbackNullChild(obj(
                            "mode" to str("INITIAL_INVALID_501"),"discardAt" to str(stage),"retainedTarget" to str(kind),
                            "priorCompleteReadyKeyExact" to JsonPrimitive(true),"sameActualRefreshedChildAndParent" to JsonPrimitive(true),
                            "priorReciprocalRelationExact" to JsonPrimitive(true),"sameBoundNativeDualImeAndEditedScope" to JsonPrimitive(true),
                            "nullSlotIdentityNotInferred" to JsonPrimitive(true),"priorInventoryCount" to JsonPrimitive(prior.entries.size),
                            "ascendedDepth" to JsonPrimitive(depth),"parentChildCount" to JsonPrimitive(count),
                            "priorChildIndex" to JsonPrimitive(checkNotNull(priorChildSlot)),"missingChildIndex" to JsonPrimitive(index),
                            "discardElapsedMs" to JsonPrimitive(relativeElapsed)))
                    })else null
                val direct=try{readRetainedDragSources(kept,window,deadline,observeMissingChild=missingReadbackChild)}
                catch(miss:ScopedReadbackNullChild){
                    check(eligibleReadback && !alreadyReadbackDiscarded() && SystemClock.elapsedRealtime()<deadline)
                    // The existing reader has already recycled every partial
                    // map/source. Return only non-readiness to the old wait.
                    readbackNullChildDiscard=miss.receipt.with("entirePartialReadDiscarded" to JsonPrimitive(true))
                    return null
                }
                var actualLabelCopy:AccessibilityNodeInfo?=null
                val focusRecoveryChains:(()->Map<String,Set<Int>>)?=if(edit==LocalLoadEdit.INVALID && stage=="FOCUS" && !reading && !acted &&
                    accepted==null && rearmedKey==null && pendingFocusDiscardKey==null && pendingFocusRefreshKey==null &&
                    pendingFocusDismissalKey==null && readOnlyRecoveryCount()<3 && priorReadyKey!=null && priorInventory!=null && lastReadyElapsed!=null)
                    ({focusChains(checkNotNull(priorInventory),checkNotNull(priorReadyKey))})else null
                val readbackProtected=if(readbackMode && priorReadbackInventory!=null && priorReadyKey!=null)runCatching{
                    val chains=focusChains(priorReadbackInventory,checkNotNull(priorReadyKey))
                    check(chains.keys==setOf("root","list","load","loadLabel","reps","repsLabel"));chains.values.flatten().toSet()
                }.getOrNull()else null
                val scan=if(!reading)ScopedPeripheralScan(priorInventory,stage in setOf("FINAL","ARMED") && accepted!=null &&
                    accepted==priorReadyKey && readOnlyRecoveryCount()<3 && finalViewportLock==null,focusRecoveryChains,readOnlyRecoveryCount())
                else if(readbackMode)ScopedPeripheralScan(priorReadbackInventory,eligibleReadback && readbackProtected!=null,
                    readback=true,readbackProtected=readbackProtected,readbackAlreadyDiscarded=alreadyReadbackDiscarded())else null
                try{
                    val enumeration=try{freshDragTree(kept,window,deadline,imeAllowed=true,labelKind="load",labelField=key,peripheralScan=scan)}
                    catch(miss:ScopedReadbackPassiveMiss){
                        check(readbackMode && eligibleReadback && readbackProtected!=null && miss.priorIndex !in readbackProtected &&
                            !alreadyReadbackDiscarded() && SystemClock.elapsedRealtime()<deadline)
                        // The failed complete-tree construction recycled all
                        // partial identities. The enclosing finally releases
                        // the direct map too: no partial result can be used.
                        readbackPassivePriorIndex=miss.priorIndex
                        readbackPassiveDiscard=miss.receipt.with("discardAt" to str(stage),"priorCompleteReadyKeyExact" to JsonPrimitive(true),
                            "sameBoundNativeDualImeAndEditedScope" to JsonPrimitive(true),"entirePartialReadDiscarded" to JsonPrimitive(true))
                        return null
                    }
                    catch(miss:ScopedPeripheralMiss){recoverPeripheral(miss,deadline,stage)}
                    catch(miss:ScopedFocusRefreshMiss){recoverFocusRefresh(miss,deadline,stage)}
                    catch(miss:ScopedFocusDismissalMiss){
                        // No incomplete tree escapes freshDragTree. A positive
                        // refreshed-parent proof is only permission to discard,
                        // never to act, grant stable time or accept a new key.
                        val priorKey=checkNotNull(priorReadyKey);val prior=checkNotNull(priorInventory)
                        val subtree=checkNotNull(focusDismissibleSubtree(prior,miss.missedPriorIndex))
                        check(edit==LocalLoadEdit.INVALID && stage=="FOCUS" && !reading && !acted &&
                            accepted==null && rearmedKey==null && pendingFocusDiscardKey==null &&
                            pendingFocusRefreshKey==null && pendingFocusDismissalKey==null && readOnlyRecoveryCount()<3 &&
                            focusChains(prior,priorKey).values.none{chain->subtree.rootIndex in chain || subtree.childIndex in chain} &&
                            hardScope(false) && SystemClock.elapsedRealtime()<deadline)
                        val receipt=miss.receipt.with("priorReadyElapsedMs" to JsonPrimitive(checkNotNull(lastReadyElapsed)),
                            "entireIncompleteEnumerationDiscarded" to JsonPrimitive(true),"exactWholeRawVmScopeBeforeDiscard" to JsonPrimitive(true),
                            "noSetTextAttempted" to JsonPrimitive(!acted))
                        throw ScopedFocusDismissalReobserve(priorKey,miss.missedPriorIndex,receipt)
                    }
                    actualLabelCopy=enumeration.repsChildLabel;val t=enumeration.tree
                    val recoveredReadbackIndex=if(readbackMode && readbackPassivePriorIndex!=null)
                        completeReadbackPassiveSource(checkNotNull(scan?.next),checkNotNull(readbackPassivePriorIndex))else null
                    val own=t.windows.singleOrNull{it.id==window}
                    val keyboard=t.windows.singleOrNull{it.id==ime.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
                    val field=checkNotNull(enumeration.matches["load"])
                    val list=t.listNode()
                    val labels=t.nodes.filter{key.exact(it)};val label=labels.singleOrNull()
                    val focused=t.nodes.filter{it.focused}
                    val directField=checkNotNull(direct["load"]);val directRoot=checkNotNull(direct["root"]);val directList=checkNotNull(direct["list"])
                    val currentRoot=checkNotNull(enumeration.matches["root"])
                    val exactCurrentRootBounds=currentRoot.rect==t.rootBounds
                    val sameRetainedSources=directField.source==loadSource && directRoot.source==rootSource &&
                        directList.source==checkNotNull(kept["list"]).source
                    val sameRootKey=directRoot.node==currentRoot
                    val sameListKey=directList.node==enumeration.matches["list"]
                    val sameResolvedList=enumeration.matches["list"]==list
                    val sameFieldNongeometry=dragExact(directField.node,field)
                    val directFieldInCurrentList=contained(directField.node.rect,list.rect)
                    val directFieldInCurrentRoot=contained(directField.node.rect,t.rootBounds)
                    val directFieldMin48=directField.node.rect.width()/density>=48f && directField.node.rect.height()/density>=48f
                    // Keep the original strict conjunction unchanged.
                    val sameContext=directField.source==loadSource && sameRootKey && sameListKey && sameResolvedList &&
                        sameFieldNongeometry && directFieldInCurrentList && directFieldInCurrentRoot && directFieldMin48
                    val sameNode=sameContext && directField.node==field
                    val base=checkNotNull(kept["load"]).original
                    val editableRole=dragRole(base,field) && field.editable && field.enabled && field.visible && field.focused &&
                        field.clickable && field.actionClick && !field.scrollable && !field.dismissable &&
                        field.postDragRole?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true
                    val exactValue=field.text==expectedValue
                    val knownValue=field.text==edit.before || reading && field.text==edit.after
                    val exactFocus=focused.size==1 && focused.single()==field && knownValue &&
                        actualFocus(loadSource,deadline,checkNotNull(field.text))
                    val directLabel=label!=null && label.path==field.path && label.desc==key.literal && label.rect==field.rect
                    val passive=label!=null && label.path.size==field.path.size+1 && label.path.dropLast(1)==field.path &&
                        label.desc==key.literal && label.rect==field.rect && label.visible && label.enabled && passiveDragLabel(label,key.literal)
                    val labelVerified=directLabel || passive && actualLabelCopy!=null &&
                        currentPassiveRepsLabel(checkNotNull(direct["load"]).source,checkNotNull(actualLabelCopy),checkNotNull(label),
                            window,deadline,list.rect,true,key)
                    val noNested=t.nodes.none{it.visible && it.path.size>field.path.size && it.path.take(field.path.size)==field.path &&
                        (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)}
                    val positive=own!=null && contained(t.rootBounds,native.bounds) && contained(t.rootBounds,own.rect) &&
                        contained(list.rect,t.rootBounds) && contained(field.rect,list.rect) && contained(field.rect,t.rootBounds) &&
                        field.path.size>list.path.size && field.path.take(list.path.size)==list.path &&
                        field.rect.width()/density>=48f && field.rect.height()/density>=48f
                    val uniqueWindow=own!=null && own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                        t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1
                    val clip=if(positive)visibleIntersection(field.rect,t.rootBounds,native.bounds,checkNotNull(own).rect,list.rect)else null
                    val siblingClear=clip!=null && t.nodes.none{it.visible && it.dismissable && field.path.take(it.path.size)!=it.path &&
                        Rect.intersects(it.rect,clip)}
                    val higher=if(clip!=null && own!=null && keyboard!=null)nativeInputHigherRegion(t,own,keyboard,clip,parent)else null
                    lastHigher=higher?.receipt
                    val sameHandleAfter=!reading || localHandleReadback(accepted?.handle,higher?.handle)
                    val nativeAgain=localActivityImeRoot(window);val imeAgain=localImeWindow()
                    val finalNative=nativeAgain!=null && LocalModalAdmission.sameNative(native.decor,native.token,nativeAgain.decor,nativeAgain.token) &&
                        nativeAgain.bounds==native.bounds && nativeAgain.ime==true && nativeParent(nativeAgain).window===parent.window &&
                        imeAgain.shown==true && imeAgain.windowId==ime.windowId && imeAgain.count==1
                    val ready=LocalKeyboardAdmission.invalidLoadInputReady(true,sameNode,editableRole,exactValue,exactFocus,
                        labelVerified && labels.size==1,noNested,positive && clip!=null,siblingClear,uniqueWindow,keyboard!=null,
                        higher?.clear==true,sameHandleAfter,finalNative,scopeReady)
                    note(if(ready)stage+"_READY"else stage+"_NOT_READY",obj(
                        "sameRetainedSourceAndContext" to JsonPrimitive(sameContext),"sameRetainedSourceAndCurrentTree" to JsonPrimitive(sameNode),"exactEditableRole" to JsonPrimitive(editableRole),
                        "allDirectRetainedSources" to JsonPrimitive(sameRetainedSources),"exactDirectRootKey" to JsonPrimitive(sameRootKey),
                        "exactCurrentRootBounds" to JsonPrimitive(exactCurrentRootBounds),
                        "exactDirectListKey" to JsonPrimitive(sameListKey),"exactEnumeratedResolvedList" to JsonPrimitive(sameResolvedList),
                        "exactDirectFieldNongeometry" to JsonPrimitive(sameFieldNongeometry),"directFieldInCurrentList" to JsonPrimitive(directFieldInCurrentList),
                        "directFieldInCurrentRoot" to JsonPrimitive(directFieldInCurrentRoot),"directFieldMin48" to JsonPrimitive(directFieldMin48),
                        "sameDirectFieldPath" to JsonPrimitive(directField.node.path==field.path),"sameDirectFieldRect" to JsonPrimitive(directField.node.rect==field.rect),
                        "exactExpectedValue" to JsonPrimitive(exactValue),"uniqueActualInputFocus" to JsonPrimitive(exactFocus),
                        "labelCount" to JsonPrimitive(labels.size),"exactParentLabel" to JsonPrimitive(labelVerified),
                        "currentPassiveLabelActions" to (label?.takeIf{it.path!=field.path}?.let{passiveDragActionProof(it,key.literal)}?:JsonNull),
                        "samePreTapPath" to JsonPrimitive(field.path==pre.path),"samePreTapRect" to JsonPrimitive(field.rect==pre.rect),
                        "noNestedActions" to JsonPrimitive(noNested),"positiveFullOwnedGeometry" to JsonPrimitive(positive && clip!=null),
                        "higherClear" to JsonPrimitive(higher?.clear==true),"higherWindowProof" to (lastHigher?:JsonNull),
                        "dismissibleSiblingClear" to JsonPrimitive(siblingClear),"uniqueOwnWindow" to JsonPrimitive(uniqueWindow),
                        "sameNativeRootToken" to JsonPrimitive(true),"imeWindowShown" to JsonPrimitive(true),
                        "imeInsetsShown" to JsonPrimitive(true),"imeWindowBound" to JsonPrimitive(keyboard!=null),
                        "sameHandleOrAbsentAfter" to JsonPrimitive(sameHandleAfter),"finalNativeAndIme" to JsonPrimitive(finalNative),
                        "scopeReady" to JsonPrimitive(scopeReady),"scope" to checkNotNull(lastScope),"allClauses" to JsonPrimitive(ready),
                        "fieldBounds" to bounds(field.rect),"listBounds" to bounds(list.rect)))
                    // Exact source/role/ownership contradictions stop. If
                    // both independent views address that same proven
                    // source and only current path/rect is settling, it
                    // cannot become a candidate until they fully agree.
                    // Initial INVALID FOCUS only: two COMPLETE actual
                    // source-bound reads can straddle the IME viewport
                    // resize. A prior coherent ready key is mandatory;
                    // positively explain the entire mismatch, discard
                    // this whole observation, never grant movement,
                    // stability, or input on the mismatched tree.
                    if(edit==LocalLoadEdit.INVALID && stage=="FOCUS" && !reading)
                        check(exactCurrentRootBounds){"Current refreshed actual root rectangle differs from enumerated root bounds"}
                    val finalViewportScope=edit==LocalLoadEdit.INVALID &&
                        LocalKeyboardAdmission.finalViewportStagePair(stage,lastReadyStage?.name) && !reading && !acted &&
                        accepted!=null && accepted==priorReadyKey && rearmedKey==null && readOnlyRecoveryCount()==0 &&
                        pendingFocusDiscardKey==null && pendingFocusRefreshKey==null && pendingFocusDismissalKey==null &&
                        pendingFocusRefreshIndex==null && pendingFocusDismissalIndex==null &&
                        !pendingFocusRefreshComplete && !pendingFocusDismissalComplete && finalViewportLock==null && priorInventory!=null && lastReadyElapsed!=null
                    if(edit==LocalLoadEdit.INVALID && (stage=="FINAL" || stage=="ARMED") && !reading && !acted && !sameContext){
                        val old=priorReadyKey
                        // A single redacted last mismatch shape, even when
                        // not eligible for the narrow positive proof.
                        finalViewportDiagnostic=obj("diagnosticOnly" to JsonPrimitive(true),
                             "eligiblePairedInitialPreAction" to JsonPrimitive(finalViewportScope),"discardAt" to str(stage),
                            "priorReadyStage" to (lastReadyStage?.name?.let{str(it)}?:JsonNull),"sameRetainedListSource" to JsonPrimitive(directList.source==checkNotNull(kept["list"]).source),
                            "exactOldDirectList" to JsonPrimitive(old!=null && directList.node==old.listNode),
                            "sameDirectCurrentListPath" to JsonPrimitive(directList.node.path==list.path),
                            "directCurrentListKeyEqual" to JsonPrimitive(sameListKey),"directCurrentRootKeyEqual" to JsonPrimitive(sameRootKey),
                            "directCurrentFieldKeyEqual" to JsonPrimitive(directField.node==field),
                            "priorViewport" to (old?.viewport?.let{bounds(it)}?:JsonNull),"directViewport" to bounds(directList.node.rect),"currentViewport" to bounds(list.rect),
                            "priorListCount" to (old?.listNode?.postDragRole?.childCount?.let{JsonPrimitive(it.coerceIn(0,2048))}?:JsonNull),
                            "directListCount" to (directList.node.postDragRole?.childCount?.let{JsonPrimitive(it.coerceIn(0,2048))}?:JsonNull),
                            "currentListCount" to (list.postDragRole?.childCount?.let{JsonPrimitive(it.coerceIn(0,2048))}?:JsonNull),
                            "bottomOnlyViewportDelta" to JsonNull,"exactAllSixEndpointChains" to JsonNull,
                             "exactPriorCurrentRootNativeFieldLabel" to JsonNull,"sameWindowMetadataAndHandle" to JsonNull,"actualImeDisjointField" to JsonNull,
                            "lockedKeyAgreed" to JsonNull,"lockedChainsAgreed" to JsonNull,"lockedWindowImeAgreed" to JsonNull)
                    }
                    if(!sameContext && edit==LocalLoadEdit.INVALID && !reading && !acted &&
                        (stage=="FOCUS" && accepted==null && rearmedKey==null && priorReadyKey!=null && lastReadyElapsed!=null || finalViewportScope)){
                        val priorKey=checkNotNull(priorReadyKey);val priorElapsed=checkNotNull(lastReadyElapsed)
                        val rootGeometryChanged=directRoot.node.path!=currentRoot.path || directRoot.node.rect!=currentRoot.rect
                        val listGeometryChanged=directList.node.path!=list.path || directList.node.rect!=list.rect
                        val fieldGeometryChanged=directField.node.path!=field.path || directField.node.rect!=field.rect
                        val priorCount=checkNotNull(priorKey.listNode.postDragRole).childCount
                        val directCount=checkNotNull(directList.node.postDragRole).childCount
                        val currentCount=checkNotNull(list.postDragRole).childCount
                        val traversedCount=t.nodes.count{it.path.size==list.path.size+1 && it.path.dropLast(1)==list.path}
                        val childCountChanged=directCount!=currentCount
                        val positiveViewportChange=priorKey.viewport!=list.rect
                        val oldListExact=directList.node==priorKey.listNode
                        val listCountAllowed=!childCountChanged || oldListExact && positiveViewportChange && currentCount==traversedCount
                        val sameRootRole=sameNonGeometry(directRoot.node,currentRoot) && sameNonGeometry(priorKey.rootNode,currentRoot)
                        val sameListRole=sameListExceptCount(directList.node,list) && sameListExceptCount(priorKey.listNode,list) &&
                            listCountAllowed && currentCount==traversedCount &&
                            (priorCount==currentCount || positiveViewportChange)
                        val sameLoadRole=sameFieldNongeometry && sameNonGeometry(priorKey.field,field)
                        val actualLabel=if(directLabel)loadSource else actualLabelCopy
                        val sameLabel=label!=null && actualLabel!=null && actualLabel==priorKey.labelSource &&
                            (label.path==field.path)==(priorKey.label.path==priorKey.field.path) && sameNonGeometry(priorKey.label,label)
                        val currentOwn=checkNotNull(own)
                        val directPositive=contained(directRoot.node.rect,native.bounds) && contained(directRoot.node.rect,currentOwn.rect) &&
                            contained(directList.node.rect,directRoot.node.rect) && directField.node.path.size>directList.node.path.size &&
                            directField.node.path.take(directList.node.path.size)==directList.node.path && directFieldMin48
                        val bothFull=exactCurrentRootBounds && directPositive && positive && label!=null &&
                            listOf(directField.node.rect,field.rect,label.rect).all{r->
                                r.width()/density>=48f && r.height()/density>=48f &&
                                    contained(r,priorKey.viewport) && contained(r,priorKey.root) &&
                                    contained(r,directList.node.rect) && contained(r,directRoot.node.rect) &&
                                    contained(r,list.rect) && contained(r,t.rootBounds)}
                        val sameIme=priorKey.ownerWindow==window && priorKey.imeWindow==ime.windowId && finalNative
                        val sameHandle=sameKnownHandle(priorKey.handle,higher?.handle)
                        val allOther=editableRole && exactValue && knownValue && exactFocus && labelVerified && labels.size==1 &&
                            noNested && positive && clip!=null && siblingClear && uniqueWindow && keyboard!=null && higher?.clear==true &&
                            sameHandleAfter && finalNative && scopeReady
                        val mismatchExplained=(rootGeometryChanged || listGeometryChanged || fieldGeometryChanged || childCountChanged) &&
                            sameResolvedList && sameRetainedSources && sameRootRole && sameListRole && sameLoadRole && sameLabel && bothFull
                        val scope=hardScope(false)
                        val nativeLast=localActivityImeRoot(window);val imeLast=localImeWindow()
                        val finalReproof=nativeLast!=null && LocalModalAdmission.sameNative(native.decor,native.token,nativeLast.decor,nativeLast.token) &&
                            nativeLast.bounds==native.bounds && nativeLast.ime==true && nativeParent(nativeLast).window===parent.window && imeLast==ime
                        val allow=positiveViewportChange && mismatchExplained && allOther && sameIme && sameHandle && scope && finalReproof &&
                            readOnlyRecoveryCount()<3 && SystemClock.elapsedRealtime()<deadline
                        val proof=obj("priorCompleteReadyKey" to JsonPrimitive(true),"sameRetainedSources" to JsonPrimitive(sameRetainedSources),
                            "completeReciprocalCurrentTree" to JsonPrimitive(true),"sameResolvedList" to JsonPrimitive(sameResolvedList),
                            "exactCurrentRootBounds" to JsonPrimitive(exactCurrentRootBounds),
                            "sameRootNongeometry" to JsonPrimitive(sameRootRole),"sameLoadNongeometry" to JsonPrimitive(sameLoadRole),
                            "sameListNongeometryExceptProvenCount" to JsonPrimitive(sameListRole),"sameExactPriorLabelSourceRole" to JsonPrimitive(sameLabel),
                            "fullGeometryInPriorDirectAndCurrentViews" to JsonPrimitive(bothFull),"sameActualFocusAndValue" to JsonPrimitive(exactFocus && exactValue),
                            "sameNativeIme" to JsonPrimitive(sameIme),"sameKnownHandle" to JsonPrimitive(sameHandle),
                            "allOtherPredicatesPositive" to JsonPrimitive(allOther),"exactWholeRawVmScope" to JsonPrimitive(scope),
                            "finalNativeImeReproved" to JsonPrimitive(finalReproof),"positiveViewportChange" to JsonPrimitive(positiveViewportChange),
                            "mismatchFullyExplained" to JsonPrimitive(mismatchExplained),"rootGeometryChanged" to JsonPrimitive(rootGeometryChanged),
                            "listGeometryChanged" to JsonPrimitive(listGeometryChanged),"fieldGeometryChanged" to JsonPrimitive(fieldGeometryChanged),
                            "listChildCountChanged" to JsonPrimitive(childCountChanged),"oldDirectListExactlyPrior" to JsonPrimitive(oldListExact),
                            "priorListChildCount" to JsonPrimitive(priorCount),"directListChildCount" to JsonPrimitive(directCount),
                            "currentListChildCount" to JsonPrimitive(currentCount),"traversedListChildCount" to JsonPrimitive(traversedCount),
                            "priorViewport" to bounds(priorKey.viewport),"directViewport" to bounds(directList.node.rect),"currentViewport" to bounds(list.rect),
                            "priorRoot" to bounds(priorKey.root),"directRoot" to bounds(directRoot.node.rect),"currentRoot" to bounds(t.rootBounds),
                            "directField" to bounds(directField.node.rect),"currentField" to bounds(field.rect),
                            "priorReadyElapsedMs" to JsonPrimitive(priorElapsed),"allowed" to JsonPrimitive(allow),
                            "entireIncoherentObservationDiscarded" to JsonPrimitive(allow),"noSetTextAttempted" to JsonPrimitive(!acted))
                        if(finalViewportScope){
                            // The common FOCUS facts above are necessary but
                            // not sufficient at paired FINAL/ARMED after a stable key.
                            val old=checkNotNull(priorInventory);val complete=checkNotNull(scan?.next)
                            val listSource=checkNotNull(kept["list"]).source
                            val oldListIndex=old.index(listSource);val currentListIndex=complete.index(listSource)
                            check(oldListIndex>=0 && currentListIndex>=0)
                            val priorTraversed=old.entries.count{it.parentIndex==oldListIndex}
                            val currentTraversed=complete.entries.count{it.parentIndex==currentListIndex}
                            fun edges(r:Rect)=intArrayOf(r.left,r.top,r.right,r.bottom)
                            val bottomOnly=directList.node.path==list.path && priorKey.listNode.path==list.path &&
                                LocalKeyboardAdmission.finalViewportBottom(edges(priorKey.viewport),edges(directList.node.rect),edges(list.rect),
                                    priorCount,directCount,priorTraversed,currentCount,currentTraversed) &&
                                currentCount==traversedCount && priorKey.listNode.rect==priorKey.viewport
                            val exactRootFieldLabel=directRoot.node==priorKey.rootNode && currentRoot==priorKey.rootNode &&
                                t.rootBounds==priorKey.root && native.bounds==priorKey.nativeBounds &&
                                directField.node==priorKey.field && field==priorKey.field && label==priorKey.label && actualLabel==priorKey.labelSource
                            val exactKey=priorKey.copy(viewport=Rect(list.rect),listNode=list)
                            val chains=exactRootFieldLabel && exactViewportChains(old,priorKey,complete,exactKey)
                            val currentKeyboard=checkNotNull(keyboard);val oldTree=checkNotNull(lastTree)
                            val exactWindows=lastOwn==own && lastKeyboard==keyboard && lastClip==clip &&
                                oldTree.windows.toSet()==t.windows.toSet() && priorKey.handle==higher?.handle
                            val imeDisjoint=currentKeyboard.rect.width()>0 && currentKeyboard.rect.height()>0 &&
                                !Rect.intersects(field.rect,currentKeyboard.rect)
                            val admitted=LocalKeyboardAdmission.finalViewportDiscard(finalViewportScope,allow,oldListExact,!sameListKey,
                                bottomOnly,exactRootFieldLabel,chains,exactWindows,imeDisjoint,SystemClock.elapsedRealtime()<deadline)
                            finalViewportDiagnostic=checkNotNull(finalViewportDiagnostic).with(
                                "bottomOnlyViewportDelta" to JsonPrimitive(bottomOnly),"exactAllSixEndpointChains" to JsonPrimitive(chains),
                                "exactPriorCurrentRootNativeFieldLabel" to JsonPrimitive(exactRootFieldLabel),
                                "sameWindowMetadataAndHandle" to JsonPrimitive(exactWindows),"actualImeDisjointField" to JsonPrimitive(imeDisjoint))
                            val finalProof=obj("sharedViewportProof" to proof,"pairedInitialInvalidPreActionOnly" to JsonPrimitive(finalViewportScope),
                                "discardAt" to str(stage),"priorReadyStage" to str(checkNotNull(lastReadyStage).name),
                                "exactOldDirectList" to JsonPrimitive(oldListExact),"onlyDirectListKeyMismatched" to JsonPrimitive(!sameListKey && exactRootFieldLabel),
                                "bottomOnlyViewportDelta" to JsonPrimitive(bottomOnly),"exactPriorCurrentRootNativeFieldLabel" to JsonPrimitive(exactRootFieldLabel),
                                "exactAllSixEndpointChains" to JsonPrimitive(chains),"sameWindowMetadataAndHandle" to JsonPrimitive(exactWindows),
                                "actualImeDisjointField" to JsonPrimitive(imeDisjoint),"actualImeBounds" to bounds(currentKeyboard.rect),
                                "priorTraversedListChildCount" to JsonPrimitive(priorTraversed),"currentInventoryListChildCount" to JsonPrimitive(currentTraversed),
                                "priorInventoryCount" to JsonPrimitive(old.entries.size),"currentInventoryCount" to JsonPrimitive(complete.entries.size),
                                "allowed" to JsonPrimitive(admitted))
                            note(stage+"_VIEWPORT_DISCARD",finalProof)
                            check(admitted){"Local501 paired pre-action mismatch not solely a proven list bottom transition"}
                            // Keep the new complete inventory only as a
                            // private expected lock, never as a ready key.
                            finalViewportLock=FinalViewportLock(exactKey,complete,t.windows.toSet(),Rect(checkNotNull(clip)))
                            checkNotNull(scan).next=null
                            throw ScopedFinalViewportReobserve(exactKey,finalProof)
                        }
                        note("FOCUS_VIEWPORT_DISCARD",proof)
                        check(allow){"Local501 FOCUS mismatch not positively explained by actual viewport transition"}
                        focusViewportDiscards+=proof.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                            "stabilityReset" to JsonPrimitive(true))
                        pendingFocusDiscardKey=priorKey
                        return null
                    }
                    // CORRECTION post-action only: the two already complete
                    // independent reads may differ by exactly the previous
                    // ARMED text. A stale representation is never readiness.
                    // Give one read-only discard to the existing pair wait
                    // only if every other original proof is already positive.
                    if(edit==LocalLoadEdit.CORRECTION && reading && acted && !sameFieldNongeometry){
                        val old=accepted;val actualLabel=if(directLabel)loadSource else actualLabelCopy
                        val priorLabel=boundLabel;val priorPassive=boundPassive
                        val labelContinuity=labelVerified && labels.size==1 && actualLabel!=null &&
                            priorLabel!=null && priorPassive!=null &&
                            LocalKeyboardAdmission.currentLabelTransition(priorLabel,actualLabel,priorPassive,passive,true,true)!=LocalKeyboardAdmission.REJECTED
                        val relativeElapsed=SystemClock.elapsedRealtime()-(deadline-5000L)
                        val proof=obj(
                            "exactCorrectionPostActionStage" to JsonPrimitive(edit.before=="501" && edit.after=="14" &&
                                expectedValue==edit.after && stage in setOf("READBACK","FRESH_READBACK")),
                            "priorArmedKeyRetained" to JsonPrimitive(old!=null && old==priorReadyKey && priorInventory!=null &&
                                lastReadyStage==InitialViewportReadyStage.ARMED),
                            "oneDiscardBudgetUnused" to JsonPrimitive(!alreadyReadbackDiscarded()),
                            "oldDirectExactlyArmed" to JsonPrimitive(old!=null && old.field.text==edit.before && directField.node==old.field),
                            "currentExactlyArmedTextEdited" to JsonPrimitive(old!=null && field==old.field.copy(text=edit.after)),
                            "directTextOnlyEqualsCurrent" to JsonPrimitive(directField.node.copy(text=edit.after)==field),
                            "originalMismatchNotReady" to JsonPrimitive(!sameFieldNongeometry && !sameContext && !sameNode && !ready),
                            "sameActualRetainedSources" to JsonPrimitive(sameRetainedSources),
                            "exactRootListContext" to JsonPrimitive(sameRootKey && sameListKey && sameResolvedList && exactCurrentRootBounds),
                            "exactDirectGeometry" to JsonPrimitive(directFieldInCurrentList && directFieldInCurrentRoot && directFieldMin48 &&
                                directField.node.path==field.path && directField.node.rect==field.rect),
                            "exactCurrentEditableValueFocus" to JsonPrimitive(editableRole && exactValue && knownValue && exactFocus),
                            "uniqueActualLabelContinuity" to JsonPrimitive(labelContinuity),
                            "noNestedActions" to JsonPrimitive(noNested),
                            "ownedFullGeometry" to JsonPrimitive(positive && clip!=null),
                            "siblingHigherClear" to JsonPrimitive(siblingClear && higher?.clear==true),
                            "uniqueOwnedWindow" to JsonPrimitive(uniqueWindow),
                            "sameBoundNativeDualIme" to JsonPrimitive(old!=null && old.ownerWindow==window && old.nativeBounds==native.bounds &&
                                old.imeWindow==ime.windowId && imeShown && keyboard!=null && !Rect.intersects(field.rect,keyboard.rect) && finalNative),
                            "sameHandleOrAbsent" to JsonPrimitive(sameHandleAfter),
                            "wholeRawVmEditedScope" to JsonPrimitive(scopeReady),
                            "withinOriginalReadbackBudget" to JsonPrimitive(relativeElapsed in 0L until 5000L && SystemClock.elapsedRealtime()<deadline))
                        val discard=proof.values.all{it==JsonPrimitive(true)}
                        correctionStaleReadbackDiagnostic=obj("mode" to str("CORRECTION_501_TO_14_POST_ACTION"),
                            "discardAt" to str(stage),"priorReadyStage" to (lastReadyStage?.name?.let{str(it)}?:JsonNull),
                            "proof" to proof,"eligible" to JsonPrimitive(discard))
                        if(discard){
                            // Do not advance boundLabel, lastTree, readyKey
                            // or any acceptance state from this mismatch.
                            // The enclosing finally releases all actual
                            // sources; the existing pair wait starts anew.
                            correctionStaleReadbackDiscard=obj("mode" to str("CORRECTION_501_TO_14_POST_ACTION"),
                                "discardAt" to str(stage),"priorReadyStage" to str("ARMED"),"proof" to proof,
                                "discardElapsedMs" to JsonPrimitive(relativeElapsed),
                                "entireIncoherentObservationDiscarded" to JsonPrimitive(true))
                            return null
                        }
                    }
                    check(sameContext && editableRole && knownValue && exactFocus && labelVerified && labels.size==1 && noNested && positive && clip!=null &&
                        siblingClear && uniqueWindow && keyboard!=null && higher?.clear==true && sameHandleAfter && finalNative) {
                        "Exact local invalid load source/role/geometry/window proof failed"
                    }
                    if(!ready)return null
                    val current=if(directLabel)loadSource else checkNotNull(actualLabelCopy)
                    val prior=boundLabel
                    val held=if(prior==null){
                        AccessibilityNodeInfo.obtain(current).also{labelCopies+=it;boundLabel=it;boundPassive=passive}
                    }else{
                        val transition=LocalKeyboardAdmission.currentLabelTransition(prior,current,checkNotNull(boundPassive),passive,true,true)
                        check(transition!=LocalKeyboardAdmission.REJECTED){"Actual local invalid load label source changed without representation transition"}
                        if(transition==LocalKeyboardAdmission.LABEL_CHANGED){
                            check(labelCopies.size<8)
                            AccessibilityNodeInfo.obtain(current).also{labelCopies+=it;boundLabel=it;boundPassive=passive}
                        }else prior
                    }
                    if(correctionSeed!=null && correctionSeedFirstMode==null)
                        correctionSeedFirstMode=if(passive)"passive"else "direct"
                    lastTree=t;lastOwn=own;lastKeyboard=keyboard;lastClip=clip
                    val readyKey=LocalInvalidInputKey(Rect(t.rootBounds),Rect(native.bounds),Rect(list.rect),window,checkNotNull(ime.windowId),
                        checkNotNull(enumeration.matches["root"]),list,field,checkNotNull(label),held,higher?.handle)
                    if(recoveredReadbackIndex!=null){
                        val complete=checkNotNull(scan?.next)
                        val chains=focusChains(complete,readyKey)
                        check(chains.keys==setOf("root","list","load","loadLabel","reps","repsLabel") &&
                            chains.values.none{recoveredReadbackIndex in it})
                        if(stage=="READBACK")readbackPassiveFirstReproved=true
                        else{check(stage=="FRESH_READBACK");readbackPassiveFreshReproved=true}
                    }
                    if(scan!=null && !reading){
                        finalViewportLock?.let{lock->
                            val complete=checkNotNull(scan.next)
                            val keyExact=readyKey==lock.key
                            val chainsExact=keyExact && exactViewportChains(lock.inventory,lock.key,complete,readyKey)
                            val metadataExact=lock.windows==t.windows.toSet() && lock.clip==clip && keyboard!=null &&
                                !Rect.intersects(readyKey.field.rect,keyboard.rect)
                            finalViewportDiagnostic=checkNotNull(finalViewportDiagnostic).with("lockedKeyAgreed" to JsonPrimitive(keyExact),
                                "lockedChainsAgreed" to (if(keyExact)JsonPrimitive(chainsExact)else JsonNull),"lockedWindowImeAgreed" to JsonPrimitive(metadataExact))
                            check(keyExact && chainsExact && metadataExact && SystemClock.elapsedRealtime()<deadline){
                                "Local501 FINAL viewport lock changed on a complete pre-action scan"}
                            finalViewportLockChecks++
                            val receipt=checkNotNull(finalViewportReceipt)
                            if("nextCompleteActualTreeAgreed" !in receipt){
                                val common=checkNotNull(receipt["sharedViewportProof"] as? JsonObject).with(
                                    "nextCoherentKeyLocked" to JsonPrimitive(true),"nextCoherentRootBoundsExact" to JsonPrimitive(true),
                                    "nextCoherentElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"nextCoherentViewport" to bounds(readyKey.viewport),
                                    "nextCoherentRoot" to bounds(readyKey.root),"nextCoherentField" to bounds(readyKey.field.rect))
                                finalViewportReceipt=receipt.with("sharedViewportProof" to common,"nextCompleteActualTreeAgreed" to JsonPrimitive(true))
                            }
                        }
                        if(focusDismissalAbsentSources.isNotEmpty()){
                            val complete=checkNotNull(scan.next)
                            check(focusDismissalAbsentSources.size==2 && focusDismissalAbsentSources.none{complete.index(it)>=0}){
                                "An exactly absent prior FOCUS source reappeared before input"
                            }
                        }
                        if(pendingFocusDismissalKey!=null){
                            // Only the next COMPLETE independently refreshed
                            // reciprocal actual tree may close this discard.
                            // The old whole ready key and all six real source
                            // chains stay exact; removal of just two previous
                            // sources is the sole explained inventory delta.
                            val old=checkNotNull(priorInventory);val complete=checkNotNull(scan.next)
                            val oldKey=checkNotNull(pendingFocusDismissalKey)
                            val subtree=checkNotNull(focusDismissibleSubtree(old,checkNotNull(pendingFocusDismissalIndex)))
                            val absent=complete.index(old.entries[subtree.rootIndex].source)<0 &&
                                complete.index(old.entries[subtree.childIndex].source)<0
                            val exactInventory=exactFocusDismissalInventory(old,complete,subtree)
                            val previousEndpoints=focusEndpoints(old,oldKey);val currentEndpoints=focusEndpoints(complete,readyKey)
                            val allEndpoints=previousEndpoints.keys==currentEndpoints.keys && previousEndpoints.all{(name,item)->
                                val actual=checkNotNull(currentEndpoints[name]);actual.source==item.source && actual.node==item.node}
                            val previousChains=focusChains(old,oldKey)
                            val currentChains=focusChains(complete,readyKey)
                            val chainsExact=previousChains.keys==currentChains.keys && previousChains.all{(name,chain)->
                                subtree.rootIndex !in chain && subtree.childIndex !in chain &&
                                    chain.map{old.entries[it].source}.toSet()==checkNotNull(currentChains[name]).map{complete.entries[it].source}.toSet()}
                            val parentIndex=complete.index(old.entries[subtree.parentIndex].source)
                            val parentExact=if(parentIndex>=0 && absent && exactInventory){
                                val actualParent=AccessibilityNodeInfo.obtain(complete.entries[parentIndex].source)
                                try{focusDismissalParentProof(old,subtree,actualParent,rootSource,checkNotNull(kept["list"]).source,window,deadline)}
                                finally{actualParent.recycle()}
                            }else false
                            val structuralExact=absent && exactInventory && parentExact && allEndpoints && chainsExact && readyKey==oldKey
                            // A mismatch stops the discard immediately; do not
                            // keep probing a non-exact tree. On the one positive
                            // structural proof, re-read actual native/IME/higher
                            // metadata, focus and whole raw/VM scope.
                            val currentHigherExact=if(structuralExact){
                                val nativeNow=checkNotNull(localActivityImeRoot(window));val imeNow=localImeWindow()
                                val nativeImeExact=LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,nativeNow.decor,nativeNow.token) &&
                                    nativeParent(nativeNow).window===hand.window && nativeNow.bounds==oldKey.nativeBounds &&
                                    nativeNow.ime==true && imeNow.shown==true && imeNow.count==1 && imeNow.windowId==oldKey.imeWindow
                                val currentHigher=nativeInputHigherRegion(t,checkNotNull(own),checkNotNull(keyboard),checkNotNull(clip),nativeParent(nativeNow))
                                val focusExact=actualFocus(loadSource,deadline,edit.before)
                                val finalNative=checkNotNull(localActivityImeRoot(window));val finalIme=localImeWindow()
                                currentHigher.clear && currentHigher.handle==oldKey.handle && nativeImeExact && focusExact &&
                                    LocalModalAdmission.sameNative(nativeNow.decor,nativeNow.token,finalNative.decor,finalNative.token) &&
                                    nativeParent(finalNative).window===hand.window && finalNative.bounds==nativeNow.bounds &&
                                    finalNative.ime==true && finalIme==imeNow
                            }else false
                            val scope=structuralExact && currentHigherExact && hardScope(false)
                            val allowed=LocalFocusDismissalAdmission.complete(
                                LocalFocusDismissalAdmission.inventoryCount(old.entries.size,complete.entries.size),absent,
                                exactInventory,parentExact,allEndpoints && chainsExact,readyKey==oldKey,ready && siblingClear,
                                currentHigherExact,scope,SystemClock.elapsedRealtime()<deadline)
                            val proof=obj("completeFreshInventory" to JsonPrimitive(LocalFocusDismissalAdmission.inventoryCount(old.entries.size,complete.entries.size)),
                                "bothPriorSourcesPositivelyAbsent" to JsonPrimitive(absent),"allSurvivingSourcesParentLinksRolesPayloadGeometryExact" to JsonPrimitive(exactInventory),
                                "freshParentAndSurvivorsReproved" to JsonPrimitive(parentExact),"allSixEndpointSourcesExact" to JsonPrimitive(allEndpoints),
                                "allSixActualEndpointChainsExact" to JsonPrimitive(chainsExact),"samePriorReadyKey" to JsonPrimitive(readyKey==oldKey),
                                "originalReadyAndSiblingClear" to JsonPrimitive(ready && siblingClear),"freshNativeImeHigherFocusExact" to JsonPrimitive(currentHigherExact),
                                "exactWholeRawVmScopeAfter" to JsonPrimitive(scope),"priorInventoryCount" to JsonPrimitive(old.entries.size),
                                "currentInventoryCount" to JsonPrimitive(complete.entries.size),"allowed" to JsonPrimitive(allowed))
                            note("FOCUS_DISMISSAL_COMPLETE_PROOF",proof)
                            val i=focusDismissalDiscards.lastIndex
                            focusDismissalDiscards[i]=focusDismissalDiscards[i].with("completeProof" to proof)
                            check(allowed){"Initial FOCUS dismissible absence was not the sole complete exact source change"}
                            check(focusDismissalAbsentSources.isEmpty())
                            // Retain only the two exact removed identities so
                            // all later COMPLETE pre-action reads can reject
                            // reappearance, not just the first proof snapshot.
                            focusDismissalAbsentSources+=AccessibilityNodeInfo.obtain(old.entries[subtree.rootIndex].source)
                            focusDismissalAbsentSources+=AccessibilityNodeInfo.obtain(old.entries[subtree.childIndex].source)
                            pendingFocusDismissalComplete=true
                        }
                        if(pendingFocusRefreshKey!=null){
                            // This is the next COMPLETE, independently
                            // refreshed reciprocal enumeration. In addition
                            // to the ordinary exact critical key, positively
                            // find the recovered source/parent and every
                            // exact critical endpoint again by source
                            // equality. No silent disappearance/omission.
                            val old=checkNotNull(priorInventory);val complete=checkNotNull(scan.next)
                            val missedIndex=checkNotNull(pendingFocusRefreshIndex);val oldMissed=old.entries[missedIndex]
                            val currentIndex=complete.index(oldMissed.source);check(currentIndex>=0)
                            val currentMissed=complete.entries[currentIndex]
                            val oldParent=old.entries[checkNotNull(oldMissed.parentIndex)]
                            val currentParent=complete.entries[checkNotNull(currentMissed.parentIndex)]
                            val missedExact=currentMissed.source==oldMissed.source && currentMissed.node==oldMissed.node &&
                                currentParent.source==oldParent.source && currentParent.node==oldParent.node
                            val oldKey=checkNotNull(pendingFocusRefreshKey)
                            val previousEndpoints=focusEndpoints(old,oldKey);val currentEndpoints=focusEndpoints(complete,readyKey)
                            val endpointsExact=previousEndpoints.keys==currentEndpoints.keys && previousEndpoints.all{(name,item)->
                                val actual=checkNotNull(currentEndpoints[name]);actual.source==item.source && actual.node==item.node}
                            val oldMembership=focusChains(old,oldKey).mapValues{(_,chain)->missedIndex in chain}
                            val newMembership=focusChains(complete,readyKey).mapValues{(_,chain)->currentIndex in chain}
                            check(readyKey==oldKey && missedExact && endpointsExact && oldMembership==newMembership){
                                "Recovered FOCUS source or actual critical chains absent/changed in complete fresh enumeration"}
                            pendingFocusRefreshComplete=true
                        }
                        priorInventory?.recycle();priorInventory=scan.next;scan.next=null
                        priorReadyKey=if(priorInventory!=null)readyKey else null
                        if(priorReadyKey!=null){
                            lastReadyElapsed=SystemClock.elapsedRealtime()-started
                            lastReadyStage=when(stage){
                                "FOCUS"->InitialViewportReadyStage.FOCUS
                                "FINAL"->InitialViewportReadyStage.FINAL
                                "ARMED"->InitialViewportReadyStage.ARMED
                                else->null
                            }
                        }else lastReadyStage=null
                    }
                    return readyKey
                }finally{
                    if(scan?.failure!=null){
                        if(scan.readback)readbackPassiveFailure=scan.failure else enumerationFailure=scan.failure
                    }
                    if(scan?.focusFailure!=null)focusRefreshFailure=scan.focusFailure
                    if(scan?.focusDismissalFailure!=null)focusDismissalFailure=scan.focusDismissalFailure
                    scan?.recycleNext()
                    actualLabelCopy?.recycle();direct.values.forEach{it.source.recycle()}
                }
            }
            try{
                armLoop@ while(!acted){
                try{
                while(true){
                    stable.check(SystemClock.elapsedRealtime())
                    val next=observe(edit.before,false,stable.deadline,"FOCUS")
                    if(pendingFocusDiscardKey!=null && next!=null){
                        val prior=checkNotNull(pendingFocusDiscardKey)
                        val newRootExact=next.rootNode.rect==next.root && next.listNode.rect==next.viewport &&
                            contained(next.viewport,next.root) && contained(next.root,next.nativeBounds) &&
                            contained(next.field.rect,next.viewport) && contained(next.field.rect,next.root) &&
                            next.field.rect.width()/density>=48f && next.field.rect.height()/density>=48f &&
                            next.label.rect==next.field.rect && contained(next.label.rect,next.viewport) && contained(next.label.rect,next.root)
                        check(newRootExact && next.ownerWindow==prior.ownerWindow && next.imeWindow==prior.imeWindow &&
                            sameKnownHandle(prior.handle,next.handle) && prior.labelSource==next.labelSource &&
                            (prior.label.path==prior.field.path)==(next.label.path==next.field.path) &&
                            sameNonGeometry(prior.label,next.label) && sameNonGeometry(prior.rootNode,next.rootNode) &&
                            sameListExceptCount(prior.listNode,next.listNode) && sameNonGeometry(prior.field,next.field) &&
                            (prior.listNode.postDragRole?.childCount==next.listNode.postDragRole?.childCount || prior.viewport!=next.viewport))
                        val lockedAt=SystemClock.elapsedRealtime()-started
                        for(i in focusViewportDiscards.indices)if("nextCoherentKeyLocked" !in focusViewportDiscards[i])
                            focusViewportDiscards[i]=focusViewportDiscards[i].with("nextCoherentKeyLocked" to JsonPrimitive(true),
                                "nextCoherentRootBoundsExact" to JsonPrimitive(newRootExact),"nextCoherentElapsedMs" to JsonPrimitive(lockedAt),"nextCoherentViewport" to bounds(next.viewport),
                                "nextCoherentRoot" to bounds(next.root),"nextCoherentField" to bounds(next.field.rect))
                        pendingFocusDiscardKey=null;rearmedKey=next
                    }
                    if(pendingFocusRefreshKey!=null && next!=null){
                        check(pendingFocusRefreshComplete && pendingFocusRefreshIndex!=null &&
                            next==pendingFocusRefreshKey && next.rootNode.rect==next.root &&
                            next.listNode.rect==next.viewport && contained(next.viewport,next.root) &&
                            contained(next.field.rect,next.viewport) && next.field.rect==next.label.rect)
                        val i=focusRefreshRecoveries.lastIndex
                        focusRefreshRecoveries[i]=focusRefreshRecoveries[i].with(
                            "nextCompleteActualTreeAgreed" to JsonPrimitive(true),
                            "nextCompleteFailedSourceAndParentExact" to JsonPrimitive(pendingFocusRefreshComplete),
                            "nextCompleteEndpointSourcesAndChainsExact" to JsonPrimitive(pendingFocusRefreshComplete),
                            "nextCoherentElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                        pendingFocusRefreshKey=null;pendingFocusRefreshIndex=null;pendingFocusRefreshComplete=false
                    }
                    if(pendingFocusDismissalKey!=null && next!=null){
                        check(pendingFocusDismissalComplete && pendingFocusDismissalIndex!=null &&
                            next==pendingFocusDismissalKey && next.rootNode.rect==next.root &&
                            next.listNode.rect==next.viewport && contained(next.viewport,next.root) &&
                            contained(next.field.rect,next.viewport) && next.field.rect==next.label.rect)
                        val i=focusDismissalDiscards.lastIndex
                        focusDismissalDiscards[i]=focusDismissalDiscards[i].with(
                            "nextCompleteActualTreeAgreed" to JsonPrimitive(true),
                            "nextCoherentElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                        pendingFocusDismissalKey=null;pendingFocusDismissalIndex=null;pendingFocusDismissalComplete=false
                    }
                    // After a positively explained transition, only that
                    // exact newly proven key may earn fresh stability.
                    // A replacement or a second unproved transition cannot
                    // silently become a stable candidate.
                    if(rearmedKey!=null)check(next==rearmedKey){"Local invalid501 re-arm key changed without new positive proof"}
                    if(stable.observe(SystemClock.elapsedRealtime(),next,next!=null)){
                        accepted=checkNotNull(next);stableMs=stable.stableMs(SystemClock.elapsedRealtime());break
                    }
                    val left=stable.deadline-SystemClock.elapsedRealtime();check(left>0L);SystemClock.sleep(minOf(50L,left))
                }
                val final=checkNotNull(observe(edit.before,false,stable.deadline,"FINAL"))
                check(final==accepted)
                hardScope(false)
                val armed=checkNotNull(observe(edit.before,false,stable.deadline,"ARMED"));check(armed==final)
                val nativeBefore=checkNotNull(localActivityImeRoot(window))
                val finalHigher=nativeInputHigherRegion(checkNotNull(lastTree),checkNotNull(lastOwn),checkNotNull(lastKeyboard),
                    checkNotNull(lastClip),nativeParent(nativeBefore))
                check(finalHigher.clear && finalHigher.handle==armed.handle)
                // The public Region/popup proof takes real time. Refresh the
                // COMPLETE armed root/list/load source key after it; not a
                // stale node previously resolved by its old child index.
                hardScope(false)
                val direct=readRetainedDragSources(kept,window,stable.deadline)
                try{
                    val source=checkNotNull(direct["load"]);val node=source.source
                    val wholeKey=checkNotNull(direct["root"]).node==armed.rootNode &&
                        checkNotNull(direct["list"]).node==armed.listNode && source.node==armed.field &&
                        source.source==loadSource && source.node.text==edit.before && source.node.focused
                    val exactLabel=if(armed.label.path==armed.field.path)armed.labelSource==node && source.node.desc==key.literal else
                        currentPassiveRepsLabel(node,armed.labelSource,armed.label,window,stable.deadline,armed.viewport,true,key)
                    val exactFocus=actualFocus(loadSource,stable.deadline,edit.before)
                    val native=checkNotNull(localActivityImeRoot(window));val ime=localImeWindow()
                    val rootExact=LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,native.decor,native.token) &&
                        nativeParent(native).window===hand.window && native.bounds==armed.nativeBounds && native.ime==true &&
                        ime.shown==true && ime.windowId==armed.imeWindow && ime.count==1
                    note("FINAL_NODE",obj("sameActualRetainedSourceAndWholeKey" to JsonPrimitive(wholeKey),
                        "sameActualLabelSource" to JsonPrimitive(exactLabel),"exactActualInputFocus" to JsonPrimitive(exactFocus),
                        "sameNativeAndIme" to JsonPrimitive(rootExact),"scope" to checkNotNull(lastScope)))
                    check(wholeKey && exactLabel && exactFocus && rootExact)
                    val higherNow=nativeInputHigherRegion(checkNotNull(lastTree),checkNotNull(lastOwn),checkNotNull(lastKeyboard),
                        checkNotNull(lastClip),nativeParent(native))
                    armedHigher=higherNow.receipt
                    check(higherNow.clear && higherNow.handle==armed.handle)
                    // Immediately re-prove all live sources a final time
                    // after the last expensive higher proof. All reads
                    // still share the single original five-second clock.
                    hardScope(false)
                    val lastDirect=readRetainedDragSources(kept,window,stable.deadline)
                    try{
                        val actual=checkNotNull(lastDirect["load"])
                        val actualRoot=checkNotNull(lastDirect["root"]);val actualList=checkNotNull(lastDirect["list"])
                        val sameRootSource=actualRoot.source==rootSource
                        val sameListSource=actualList.source==checkNotNull(kept["list"]).source
                        val finalSource=actual.source==loadSource
                        val finalRoot=actualRoot.node==armed.rootNode
                        val finalList=actualList.node==armed.listNode
                        val finalField=actual.node==armed.field
                        val finalWhole=sameRootSource && sameListSource && finalSource && finalRoot && finalList && finalField
                        val finalLabel=if(armed.label.path==armed.field.path)armed.labelSource==actual.source && actual.node.desc==key.literal else
                            currentPassiveRepsLabel(actual.source,armed.labelSource,armed.label,window,stable.deadline,armed.viewport,true,key)
                        val finalNative=localActivityImeRoot(window);val finalIme=localImeWindow()
                        val finalNativeIdentity=finalNative!=null &&
                            LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,finalNative.decor,finalNative.token)
                        val finalActivityWindow=finalNative!=null && onMain{a,_->a.window===hand.window &&
                            a.window.decorView===finalNative.decor && finalNative.decor.windowToken===hand.root.token &&
                            finalNative.windowId==window}
                        val finalNativeBounds=finalNative?.bounds==armed.nativeBounds
                        val finalImeWindow=finalIme.shown==true && finalIme.windowId==armed.imeWindow && finalIme.count==1
                        val finalImeInsets=finalNative?.ime==true
                        val nowWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                            Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                        val metadata=checkNotNull(lastTree).windows
                        val oldOwn=checkNotNull(lastOwn);val oldKeyboard=checkNotNull(lastKeyboard);val oldClip=checkNotNull(lastClip)
                        val uniqueWindows=nowWindows.size<=64 && nowWindows.map{it.id}.distinct().size==nowWindows.size
                        val sameOwnMetadata=nowWindows.singleOrNull{it.id==window}==oldOwn
                        val sameImeMetadata=nowWindows.singleOrNull{it.id==armed.imeWindow}==oldKeyboard
                        fun overlapping(windows:List<Window>)=windows.filter{it.id!=window && it.id!=armed.imeWindow &&
                            it.layer>oldOwn.layer && Rect.intersects(it.rect,oldClip)}.toSet()
                        val oldHigher=overlapping(metadata);val currentHigher=overlapping(nowWindows)
                        val sameHigherMetadata=currentHigher==oldHigher
                        val unchangedHigher=uniqueWindows && sameOwnMetadata && sameImeMetadata && sameHigherMetadata
                        val exactFinalFocus=actualFocus(loadSource,stable.deadline,edit.before)
                        val finalReady=finalWhole && finalLabel && exactFinalFocus && finalNativeIdentity && finalActivityWindow &&
                            finalNativeBounds && finalImeWindow && finalImeInsets && unchangedHigher
                        val clauses=obj("sameRootSource" to JsonPrimitive(sameRootSource),"sameListSource" to JsonPrimitive(sameListSource),
                            "sameEditableSource" to JsonPrimitive(finalSource),"exactRootKey" to JsonPrimitive(finalRoot),
                            "exactListKey" to JsonPrimitive(finalList),"exactFieldKey" to JsonPrimitive(finalField),
                            "exactCurrentLabelSourceAndRole" to JsonPrimitive(finalLabel),
                            "labelMode" to str(if(armed.label.path==armed.field.path)"direct"else "passive"),
                            "sameActualInputFocus" to JsonPrimitive(exactFinalFocus),
                            "sameNativeDecorToken" to JsonPrimitive(finalNativeIdentity),"sameActivityWindow" to JsonPrimitive(finalActivityWindow),
                            "sameNativeBounds" to JsonPrimitive(finalNativeBounds),"actualImeWindowBound" to JsonPrimitive(finalImeWindow),
                            "actualImeWindowCount" to JsonPrimitive(finalIme.count),
                            "actualImeWindowShown" to (finalIme.shown?.let{JsonPrimitive(it)}?:JsonNull),
                            "actualImeInsetsShown" to (finalNative?.ime?.let{JsonPrimitive(it)}?:JsonNull),
                            "uniqueWindowMetadata" to JsonPrimitive(uniqueWindows),"exactOwnWindowMetadata" to JsonPrimitive(sameOwnMetadata),
                            "exactImeWindowMetadata" to JsonPrimitive(sameImeMetadata),"exactHigherWindowMetadata" to JsonPrimitive(sameHigherMetadata),
                            "oldHigherCount" to JsonPrimitive(oldHigher.size),"currentHigherCount" to JsonPrimitive(currentHigher.size),
                            "allClauses" to JsonPrimitive(finalReady),"scope" to checkNotNull(lastScope))
                        finalPreActionClauses=clauses
                        note("FINAL_COMPOUND",clauses)
                        if(!finalReady){
                            check(finalViewportLock==null){"No additional pre-action recovery after exact FINAL viewport lock"}
                            // Only a positively explained, current exact
                            // same-source geometry or previously proven
                            // handle transition can reset stability. No
                            // unexplained mismatch, foreign replacement,
                            // different IME, source, role, label or focus
                            // may produce a new arm. No action has run.
                            // The old label check has several failure causes;
                            // a later label geometry alone cannot explain it.
                            // Require the original exact live label proof.
                            check(sameRootSource && sameListSource && finalSource && finalLabel && exactFinalFocus &&
                                finalNativeIdentity && finalActivityWindow && finalImeWindow && finalImeInsets && uniqueWindows &&
                                sameNonGeometry(armed.rootNode,actualRoot.node) && sameNonGeometry(armed.listNode,actualList.node) &&
                                sameNonGeometry(armed.field,actual.node) && !acted && hardScope(false))
                            val current=checkNotNull(observe(edit.before,false,stable.deadline,"REARM_POSITIVE_CURRENT"))
                            val currentMeta=checkNotNull(lastTree).windows
                            val currentOwn=checkNotNull(lastOwn);val currentIme=checkNotNull(lastKeyboard)
                            val sameRoles=sameNonGeometry(armed.rootNode,current.rootNode) &&
                                sameNonGeometry(armed.listNode,current.listNode) && sameNonGeometry(armed.field,current.field) &&
                                sameNonGeometry(armed.label,current.label) && armed.labelSource==current.labelSource &&
                                (armed.label.path==armed.field.path)==(current.label.path==current.field.path)
                            val geometryChanged=armed.root!=current.root || armed.nativeBounds!=current.nativeBounds ||
                                armed.viewport!=current.viewport || armed.rootNode!=current.rootNode || armed.listNode!=current.listNode ||
                                armed.field!=current.field || armed.label!=current.label
                            val labelGeometryChanged=armed.label.path!=current.label.path || armed.label.rect!=current.label.rect
                            val handleChanged=armed.handle!=current.handle
                            val knownHandleTransition=localHandleReadback(armed.handle,current.handle)
                            val oldHandleId=armed.handle?.windowId;val newHandleId=current.handle?.windowId
                            val exactObservedDirect=actualRoot.node==current.rootNode && actualList.node==current.listNode &&
                                actual.node==current.field && finalNative?.bounds==current.nativeBounds &&
                                current.ownerWindow==armed.ownerWindow && current.imeWindow==armed.imeWindow
                            val exactObservedWindows=currentMeta.size<=64 &&
                                currentMeta.map{it.id}.distinct().size==currentMeta.size && currentMeta.toSet()==nowWindows.toSet()
                            val oldHandleWindow=metadata.singleOrNull{it.id==oldHandleId}
                            val newHandleWindow=currentMeta.singleOrNull{it.id==newHandleId}
                            // Absence means the previously proven actual
                            // popup is gone from both actual window metadata
                            // and native attached/shown roots, not merely
                            // omitted by one intersecting-window snapshot.
                            val priorNativeHandleAbsent=if(armed.handle!=null && current.handle==null)onMain{a,_->
                                val prior=checkNotNull(armed.handle)
                                check(a.window===hand.window && a.window.decorView===hand.root.decor &&
                                    hand.root.decor.windowToken===hand.root.token)
                                WindowInspector.getGlobalWindowViews().none{it===prior.view} &&
                                    !prior.view.isAttachedToWindow && !prior.view.isShown
                            }else null
                            val handleMetadata=when{
                                oldHandleId==null->newHandleId==null
                                newHandleId==null->oldHandleWindow!=null && currentMeta.none{it.id==oldHandleId} && priorNativeHandleAbsent==true
                                else->oldHandleWindow!=null && newHandleWindow!=null &&
                                    oldHandleWindow.copy(rect=newHandleWindow.rect)==newHandleWindow
                            }
                            fun normalized(windows:List<Window>,handleId:Int?)=windows.filter{it.id!=handleId}.map{
                                if(geometryChanged && (it.id==window || it.id==armed.imeWindow))it.copy(rect=Rect())else it
                            }.toSet()
                            val onlyAllowed=handleMetadata && normalized(metadata,oldHandleId)==normalized(currentMeta,newHandleId) &&
                                oldOwn.copy(rect=currentOwn.rect)==currentOwn && oldKeyboard.copy(rect=currentIme.rect)==currentIme &&
                                (geometryChanged || oldOwn==currentOwn && oldKeyboard==currentIme)
                            val failureExplained=finalLabel && (!finalRoot || !finalList || !finalField ||
                                !finalNativeBounds || !sameOwnMetadata || !sameImeMetadata || !sameHigherMetadata) &&
                                (finalRoot && finalList && finalField || geometryChanged) &&
                                (finalNativeBounds || armed.nativeBounds!=current.nativeBounds) &&
                                (sameOwnMetadata && sameImeMetadata || geometryChanged) && (sameHigherMetadata || handleChanged || geometryChanged)
                            val exactScope=hardScope(false)
                            val allow=LocalKeyboardAdmission.invalidLoadRearm(readOnlyRecoveryCount(),!acted,
                                SystemClock.elapsedRealtime()<stable.deadline,true,sameRoles,exactFinalFocus,
                                finalNativeIdentity && finalActivityWindow && finalImeWindow && finalImeInsets,
                                exactScope,exactObservedDirect,exactObservedWindows,knownHandleTransition,onlyAllowed,
                                failureExplained,geometryChanged,handleChanged)
                            val rearm=obj("sameRetainedSourcesAndRoles" to JsonPrimitive(sameRoles),
                                "exactCurrentPositive" to JsonPrimitive(true),"sameActualFocus" to JsonPrimitive(exactFinalFocus),
                                "sameNativeAndIme" to JsonPrimitive(finalNativeIdentity && finalActivityWindow && finalImeWindow && finalImeInsets),
                                "exactWholeScope" to JsonPrimitive(exactScope),"sameObservedDirectCurrentKey" to JsonPrimitive(exactObservedDirect),
                                "sameObservedWindowSet" to JsonPrimitive(exactObservedWindows),"knownHandleTransition" to JsonPrimitive(knownHandleTransition),
                                "onlyAllowedWindowMetadata" to JsonPrimitive(onlyAllowed),"failureExplained" to JsonPrimitive(failureExplained),
                                "geometryChanged" to JsonPrimitive(geometryChanged),"labelGeometryChanged" to JsonPrimitive(labelGeometryChanged),
                                "handleChanged" to JsonPrimitive(handleChanged),"priorHandlePresent" to JsonPrimitive(armed.handle!=null),
                                "currentHandlePresent" to JsonPrimitive(current.handle!=null),
                                "priorNativeHandleAbsent" to (priorNativeHandleAbsent?.let{JsonPrimitive(it)}?:JsonNull),"priorFinalClauses" to clauses,
                                "noSetTextAttempted" to JsonPrimitive(!acted),"readOnlyRearmAllowed" to JsonPrimitive(allow))
                            note("REARM_DECISION",rearm)
                            check(allow){"Local invalid501 pre-action change was not positively explained"}
                            stable.observe(SystemClock.elapsedRealtime(),null,false)
                            preActionRearms+=rearm.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                                "stabilityReset" to JsonPrimitive(true),"exactRearmKeyRequiredForRestabilization" to JsonPrimitive(true))
                            rearmedKey=current;accepted=null
                            continue@armLoop
                        }
                        // Scope must still be exact AFTER the final native/focus/window proof.
                        check(hardScope(false))
                        refreshedDragNode(actual.source,window,stable.deadline)
                        check(dragNode(actual.source,armed.field.path)==armed.field && actual.source==loadSource)
                        stable.arm(SystemClock.elapsedRealtime(),armed);acted=true
                        check(actual.source.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,edit.after)}))
                    }finally{lastDirect.values.forEach{it.source.recycle()}}
                    check(SystemClock.elapsedRealtime()<=stable.deadline)
                    actionElapsed=SystemClock.elapsedRealtime()-started
                }finally{direct.values.forEach{it.source.recycle()}}
                }catch(reobserve:ScopedFinalViewportReobserve){
                    check(edit==LocalLoadEdit.INVALID && !acted && readOnlyRecoveryCount()==0 && rearmedKey==null &&
                        accepted==priorReadyKey && finalViewportLock?.key==reobserve.exactKey &&
                        LocalKeyboardAdmission.finalViewportStagePair(reobserve.receipt["discardAt"]?.jsonPrimitive?.contentOrNull,lastReadyStage?.name) &&
                        reobserve.receipt["priorReadyStage"]==str(checkNotNull(lastReadyStage).name) && SystemClock.elapsedRealtime()<stable.deadline)
                    stable.observe(SystemClock.elapsedRealtime(),null,false)
                    val common=checkNotNull(reobserve.receipt["sharedViewportProof"] as? JsonObject).with(
                        "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"stabilityReset" to JsonPrimitive(true))
                    finalViewportReceipt=reobserve.receipt.with("sharedViewportProof" to common,"exactNewCopyKeyRequired" to JsonPrimitive(true))
                    rearmedKey=reobserve.exactKey;accepted=null
                    continue@armLoop
                }catch(reobserve:ScopedFocusRefreshReobserve){
                    check(edit==LocalLoadEdit.INVALID && !acted && readOnlyRecoveryCount()<3 &&
                        SystemClock.elapsedRealtime()<stable.deadline && pendingFocusRefreshKey==null && rearmedKey==null)
                    stable.observe(SystemClock.elapsedRealtime(),null,false)
                    focusRefreshRecoveries+=reobserve.receipt.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                        "stabilityReset" to JsonPrimitive(true),"exactPreviouslyProvenKeyRequired" to JsonPrimitive(true))
                    pendingFocusRefreshKey=reobserve.exactKey;pendingFocusRefreshIndex=reobserve.missedPriorIndex
                    pendingFocusRefreshComplete=false;rearmedKey=reobserve.exactKey;accepted=null
                    continue@armLoop
                }catch(reobserve:ScopedFocusDismissalReobserve){
                    check(edit==LocalLoadEdit.INVALID && !acted && readOnlyRecoveryCount()<3 &&
                        SystemClock.elapsedRealtime()<stable.deadline && pendingFocusDismissalKey==null && rearmedKey==null)
                    stable.observe(SystemClock.elapsedRealtime(),null,false)
                    focusDismissalDiscards+=reobserve.receipt.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                        "stabilityReset" to JsonPrimitive(true),"exactPreviouslyProvenKeyRequired" to JsonPrimitive(true))
                    pendingFocusDismissalKey=reobserve.exactKey;pendingFocusDismissalIndex=reobserve.missedPriorIndex
                    pendingFocusDismissalComplete=false;rearmedKey=reobserve.exactKey;accepted=null
                    continue@armLoop
                }catch(reobserve:ScopedPeripheralReobserve){
                    check(!acted && readOnlyRecoveryCount()<3 && SystemClock.elapsedRealtime()<stable.deadline)
                    stable.observe(SystemClock.elapsedRealtime(),null,false)
                    peripheralRecoveries+=reobserve.receipt.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                        "stabilityReset" to JsonPrimitive(true),"exactPreviouslyProvenKeyRequired" to JsonPrimitive(true))
                    rearmedKey=reobserve.exactKey;accepted=null
                    continue@armLoop
                }
                }
                // Separate EXISTING post-SET_TEXT five-second readback.
                val rbStart=SystemClock.elapsedRealtime();val rbDeadline=rbStart+5000L
                waitReal{
                    readbackPassiveFirstReproved=false;readbackPassiveFreshReproved=false
                    val first=observe(edit.after,true,rbDeadline,"READBACK")
                    if(first==null)false else {
                        val fresh=observe(edit.after,true,rbDeadline,"FRESH_READBACK")
                        if(fresh!=null && fresh==first && fresh.imeWindow==checkNotNull(accepted).imeWindow){
                            check(readbackPassiveDiscard==null || readbackPassiveFirstReproved && readbackPassiveFreshReproved)
                            finalRead=fresh;readbackHigher=lastHigher;true
                        }else false
                    }
                }
                readbackElapsed=SystemClock.elapsedRealtime()-rbStart;check(readbackElapsed<=5000L)
                val read=checkNotNull(finalRead);check(acted && hardScope(true))
                val inputReceipt=obj(
                    "onePhysicalFieldTap" to JsonPrimitive(true),"oneActualSetText" to JsonPrimitive(acted),
                    "physicalFullFieldHigherClear" to JsonPrimitive(true),"physicalDeadlineMet" to JsonPrimitive(true),
                    "physicalTapElapsedMs" to JsonPrimitive(physicalTapElapsedMs),"finalScopeReprovedBeforeSetText" to JsonPrimitive(true),
                    "sameNativeActivityRootTokenWindow" to JsonPrimitive(true),"sameRetainedEditableSource" to JsonPrimitive(true),
                    "freshReciprocalCurrentPath" to JsonPrimitive(true),"uniqueActualFocusAndLabel" to JsonPrimitive(true),
                    "ownedFullCurrentPhysicalGeometry" to JsonPrimitive(true),"sameRawVmDraftTimelineQueueBefore" to JsonPrimitive(true),
                    "exactExpectedRawVmEditOnlyAfter" to JsonPrimitive(true),"imeBothShownBeforeAndReadback" to JsonPrimitive(true),
                    "sameHandleOrAbsentReadback" to JsonPrimitive(true),edit.readbackFlag to JsonPrimitive(true),
                    "wholeFinalKeyRefreshedAfterHigher" to JsonPrimitive(true),
                    "finalPreActionClauses" to checkNotNull(finalPreActionClauses),
                    "preActionRearmCount" to JsonPrimitive(preActionRearms.size),"preActionRearms" to JsonArray(preActionRearms),
                    "peripheralRefreshRecoveryCount" to JsonPrimitive(peripheralRecoveries.size),"peripheralRefreshRecoveries" to JsonArray(peripheralRecoveries),
                    "noAdditionalNavigation" to JsonPrimitive(true),"currentPathChangedFromPhysicalTap" to JsonPrimitive(read.field.path!=pre.path),
                    "currentRectChangedFromPhysicalTap" to JsonPrimitive(read.field.rect!=pre.rect),"stableMs" to JsonPrimitive(stableMs),
                    "elapsedMs" to JsonPrimitive(actionElapsed),"readbackElapsedMs" to JsonPrimitive(readbackElapsed),
                    "physicalTapBounds" to bounds(pre.rect),"armedBounds" to bounds(checkNotNull(accepted).field.rect),
                    "armedListBounds" to bounds(checkNotNull(accepted).viewport),"armedRootBounds" to bounds(checkNotNull(accepted).root),
                    "readbackBounds" to bounds(read.field.rect),"readbackListBounds" to bounds(read.viewport),"readbackRootBounds" to bounds(read.root),"armedLabelMode" to str(if(checkNotNull(accepted).label.path==checkNotNull(accepted).field.path)"direct"else "passive"),
                    "readbackLabelMode" to str(if(read.label.path==read.field.path)"direct"else "passive"),
                    "armedPassiveLabelActions" to (checkNotNull(accepted).label.takeIf{it.path!=checkNotNull(accepted).field.path}?.let{passiveDragActionProof(it,key.literal)}?:JsonNull),
                    "readbackPassiveLabelActions" to (read.label.takeIf{it.path!=read.field.path}?.let{passiveDragActionProof(it,key.literal)}?:JsonNull),
                    "higherBeforeSetText" to checkNotNull(armedHigher),
                    "higherReadback" to checkNotNull(readbackHigher))
                check(pendingFocusDiscardKey==null && pendingFocusRefreshKey==null && pendingFocusRefreshIndex==null &&
                    pendingFocusDismissalKey==null && pendingFocusDismissalIndex==null)
                if(focusDismissalDiscards.isNotEmpty()){
                    check(focusDismissalDiscards.size==1 && focusDismissalAbsentSources.size==2)
                    focusDismissalDiscards[0]=focusDismissalDiscards.single().with("allSubsequentCompletePreActionScansExcludedSources" to JsonPrimitive(true))
                }
                val legacyReceipt=if(edit==LocalLoadEdit.INVALID)inputReceipt.with(
                    "focusViewportDiscardCount" to JsonPrimitive(focusViewportDiscards.size),"focusViewportDiscards" to JsonArray(focusViewportDiscards),
                    "focusRefreshRecoveryCount" to JsonPrimitive(focusRefreshRecoveries.size),"focusRefreshRecoveries" to JsonArray(focusRefreshRecoveries))else inputReceipt
                // Old receipt keys remain exact when the new proof was unused.
                val dismissalReceipt=if(focusDismissalDiscards.isNotEmpty())legacyReceipt.with(
                    "focusDismissalDiscardCount" to JsonPrimitive(focusDismissalDiscards.size),"focusDismissalDiscards" to JsonArray(focusDismissalDiscards))else legacyReceipt
                val checkedFinalReceipt=finalViewportReceipt?.let{receipt->
                    check(edit==LocalLoadEdit.INVALID && readOnlyRecoveryCount()==1 && finalViewportLockChecks>=4 &&
                        accepted==finalViewportLock?.key && receipt["nextCompleteActualTreeAgreed"]==JsonPrimitive(true))
                    receipt.with("allSubsequentCompletePreActionScansLocked" to JsonPrimitive(true),"completeLockChecks" to JsonPrimitive(finalViewportLockChecks))
                }
                val viewportReceipt=if(checkedFinalReceipt!=null)dismissalReceipt.with(
                    "finalViewportDiscardCount" to JsonPrimitive(1),"finalViewportDiscard" to checkedFinalReceipt)else dismissalReceipt
                val correctionReceipt=if(correctionSeed!=null)viewportReceipt.with("correctionPassiveLabelContinuity" to obj(
                    "mode" to str("CORRECTION_501_TO_14"),"seededFromExactRetainedPreTapPassiveLabel" to JsonPrimitive(true),
                    "existingActualSameParentLabelContinuity" to JsonPrimitive(true),"sameModeSourceRequired" to JsonPrimitive(true),
                    "firstObservedLabelMode" to str(checkNotNull(correctionSeedFirstMode)),
                    "armedLabelMode" to str(if(checkNotNull(accepted).label.path==checkNotNull(accepted).field.path)"direct"else "passive"),
                    "readbackLabelMode" to str(if(read.label.path==read.field.path)"direct"else "passive")))else viewportReceipt
                val completeReadbackReceipt=readbackNullChildDiscard?.let{receipt->
                    check(edit==LocalLoadEdit.INVALID && acted && finalRead==read &&
                        readbackElapsed>(receipt["discardElapsedMs"]?.jsonPrimitive?.longOrNull?:5000L) && readbackElapsed<=5000L)
                    correctionReceipt.with("readbackNullChildDiscard" to receipt.with(
                        "oneDiscardOnly" to JsonPrimitive(true),"noAdditionalInputOrNavigation" to JsonPrimitive(true),
                        "completeEqualReadbackPair" to JsonPrimitive(true),"finalExactEditedScope" to JsonPrimitive(true),
                        "completedPairElapsedMs" to JsonPrimitive(readbackElapsed)))
                }?:correctionReceipt
                val completePassiveReceipt=readbackPassiveDiscard?.let{receipt->
                    check(edit==LocalLoadEdit.INVALID && acted && readbackNullChildDiscard==null && readbackPassivePriorIndex!=null && finalRead==read &&
                        readbackPassiveFirstReproved && readbackPassiveFreshReproved &&
                        readbackElapsed>(receipt["discardElapsedMs"]?.jsonPrimitive?.longOrNull?:5000L) && readbackElapsed<=5000L)
                    completeReadbackReceipt.with("readbackPassiveDiscard" to receipt.with(
                        "oneDiscardOnly" to JsonPrimitive(true),"noAdditionalInputOrNavigation" to JsonPrimitive(true),
                        "completeReadbackSamePassiveSourceParentAndChains" to JsonPrimitive(true),
                        "completeFreshReadbackSamePassiveSourceParentAndChains" to JsonPrimitive(true),
                        "completeEqualReadbackPair" to JsonPrimitive(true),"finalExactEditedScope" to JsonPrimitive(true),
                        "completedPairElapsedMs" to JsonPrimitive(readbackElapsed)))
                }?:completeReadbackReceipt
                val completeCorrectionStaleReceipt=correctionStaleReadbackDiscard?.let{receipt->
                    check(edit==LocalLoadEdit.CORRECTION && acted && readbackNullChildDiscard==null && readbackPassiveDiscard==null &&
                        finalRead==read && read.field.text==edit.after && edit.after=="14" &&
                        readbackElapsed>(receipt["discardElapsedMs"]?.jsonPrimitive?.longOrNull?:5000L) && readbackElapsed<=5000L)
                    completePassiveReceipt.with("correctionStaleReadbackDiscard" to receipt.with(
                        "oneDiscardOnly" to JsonPrimitive(true),"noAdditionalInputOrNavigation" to JsonPrimitive(true),
                        "completeEqualReadbackPair" to JsonPrimitive(true),"finalExactEditedScope" to JsonPrimitive(true),
                        "completedPairElapsedMs" to JsonPrimitive(readbackElapsed)))
                }?:completePassiveReceipt
                record(edit.stage+"-input-verified",edit.inputReceipt to completeCorrectionStaleReceipt)
                val carried=LocalInvalidAfterInput(hand,edited,read.copy(labelSource=AccessibilityNodeInfo.obtain(read.labelSource)))
                try{
                    return VerifiedWorkoutInput(key,pre,obj("field" to str(key.name),"mode" to str(if(read.label.path==read.field.path)"same-node"else "immediate-passive-child"),
                        "physicalTap" to JsonPrimitive(true),"sameFreshPreTap" to JsonPrimitive(true),
                        "sameFocusedPreTapParent" to JsonPrimitive(true),"sameFreshFocusAndLabel" to JsonPrimitive(true),
                        "actualSetText" to JsonPrimitive(true),"exactVisibleValue" to JsonPrimitive(true),
                        "parentRect" to bounds(read.field.rect),"labelRect" to bounds(read.label.rect)),carried)
                }catch(e:Throwable){carried.recycle();throw e}
            }catch(e:Throwable){
                runCatching{val failure=obj(
                    "onePhysicalFieldTap" to JsonPrimitive(true),"setTextAttempted" to JsonPrimitive(acted),
                    "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"observations" to JsonPrimitive(stateCount),
                    "scope" to (lastScope?:JsonNull),"last" to (last?:JsonNull),
                    "states" to JsonArray(states.toList()),"physicalTapBounds" to bounds(pre.rect),
                    "finalPreActionClauses" to (finalPreActionClauses?:JsonNull),
                    "preActionRearmCount" to JsonPrimitive(preActionRearms.size),"preActionRearms" to JsonArray(preActionRearms),
                    "peripheralRefreshRecoveryCount" to JsonPrimitive(peripheralRecoveries.size),"peripheralRefreshRecoveries" to JsonArray(peripheralRecoveries),
                    "enumerationFailure" to (enumerationFailure?:JsonNull),
                    "focusViewportDiscardCount" to JsonPrimitive(focusViewportDiscards.size),"focusViewportDiscards" to JsonArray(focusViewportDiscards),
                    "focusRefreshRecoveryCount" to JsonPrimitive(focusRefreshRecoveries.size),"focusRefreshRecoveries" to JsonArray(focusRefreshRecoveries),
                    "focusRefreshFailure" to (focusRefreshFailure?:JsonNull))
                    val dismissalFailure=if(edit==LocalLoadEdit.INVALID &&
                        (focusDismissalFailure!=null || focusDismissalDiscards.isNotEmpty()))failure.with(
                        "focusDismissalDiscardCount" to JsonPrimitive(focusDismissalDiscards.size),"focusDismissalDiscards" to JsonArray(focusDismissalDiscards),
                        "focusDismissalFailure" to (focusDismissalFailure?:JsonNull))else failure
                    val finalFailure=if(edit==LocalLoadEdit.INVALID && finalViewportDiagnostic!=null) dismissalFailure.with(
                        "finalViewportDiagnostic" to checkNotNull(finalViewportDiagnostic),"finalViewportDiscard" to (finalViewportReceipt?:JsonNull))else dismissalFailure
                    val readbackFailure=readbackNullChildDiscard?.let{finalFailure.with("readbackNullChildDiscardDiagnostic" to it)}?:finalFailure
                    val passiveFailure=if(readbackPassiveFailure!=null || readbackPassiveDiscard!=null)readbackFailure.with(
                        "readbackPassiveFailure" to (readbackPassiveFailure?:JsonNull),"readbackPassiveDiscardDiagnostic" to (readbackPassiveDiscard?:JsonNull))else readbackFailure
                    val correctionStaleFailure=if(correctionStaleReadbackDiagnostic!=null || correctionStaleReadbackDiscard!=null)passiveFailure.with(
                        "correctionStaleReadbackDiagnostic" to (correctionStaleReadbackDiagnostic?:JsonNull),
                        "correctionStaleReadbackDiscardDiagnostic" to (correctionStaleReadbackDiscard?:JsonNull))else passiveFailure
                    record(edit.stage+"-input-failed",(edit.inputReceipt+"Failure") to correctionStaleFailure)}
                throw e
            }finally{priorInventory?.recycle();finalViewportLock?.inventory?.recycle();labelCopies.forEach{it.recycle()};focusDismissalAbsentSources.forEach{it.recycle()}}
        }
        fun fieldValue(predicate:(Node)->Boolean,value:String,modal:Boolean=false,traceThirdLoad:Boolean=false,tracePhysicalThirdLoad:Boolean=false,
            workoutField:LocalWorkoutField?=null,invalidHandoff:LocalInvalidLoadHandoff?=null,correction:LocalCorrectionOrigin?=null,
            physicalFirstExpected:RestState?=null,physicalFirstReps:Boolean=false):VerifiedWorkoutInput? {
            val physicalFirst=physicalFirstExpected!=null
            val physicalKey=if(physicalFirstReps)LocalWorkoutField.THIRD_REPS else LocalWorkoutField.THIRD_LOAD
            val physicalMode=if(physicalFirstReps)"PHYSICAL_FIRST_REPS10" else "PHYSICAL_FIRST_LOAD14"
            check(!physicalFirstReps || physicalFirst && !tracePhysicalThirdLoad && value=="10" &&
                report["physicalFirstLoadInput"]?.jsonObject?.get("exactDraftValue")==JsonPrimitive(true) &&
                report["physicalFirstLoadBack"]?.jsonObject?.get("exactWholeRawVmEdit")==JsonPrimitive(true))
            check(!physicalFirst || BuildConfig.LOCAL_TIMER_QA && (tracePhysicalThirdLoad && !physicalFirstReps && value=="14" || physicalFirstReps) &&
                !modal && !traceThirdLoad && workoutField==null && invalidHandoff==null && correction==null &&
                !accessibilityNavigation && !normalProbe && !focusedDefault &&
                app.packageName=="es.codeoverdose.gym.timerqa" && InstrumentationRegistry.getArguments().getString("gymLocalTimerQa")=="demo-gym-sync-local-only" &&
                physicalFirstExpected?.let{it.owner==uid && it.capture==capture && it.exercise==0 && it.set==1 && it.duration==12L && it.running}==true)
            check(workoutField==null || accessibilityNavigation && !modal)
            check(!tracePhysicalThirdLoad || !accessibilityNavigation && !normalProbe && !focusedDefault &&
                !modal && !traceThirdLoad && workoutField==null && invalidHandoff==null && correction==null && value=="14")
            check(!traceThirdLoad || workoutField==LocalWorkoutField.THIRD_LOAD)
            if(invalidHandoff!=null)check(workoutField==LocalWorkoutField.THIRD_LOAD && value=="501" && !traceThirdLoad &&
                !modal && accessibilityNavigation && !focusedDefault && !normalProbe && admittedVenue)
            if(correction!=null)check(invalidHandoff==null && workoutField==LocalWorkoutField.THIRD_LOAD && value=="14" &&
                !traceThirdLoad && !modal && accessibilityNavigation && !focusedDefault && !normalProbe && admittedVenue &&
                predicate is ExactCorrectionLoad && predicate.origin===correction &&
                report["localInvalidRefusal"]?.jsonObject?.get("actualRefusalAndErrorDismissed")==JsonPrimitive(true))
            if(predicate is ExactCorrectionLoad)check(predicate.origin===correction)
            val scopedLoad=invalidHandoff!=null || correction!=null
            val physicalStarted=if(scopedLoad || physicalFirst)SystemClock.elapsedRealtime() else 0L
            val physicalDeadline=if(scopedLoad || physicalFirst)physicalStarted+5000L else 0L
            var correctionHand:LocalInvalidLoadHandoff?=null
            var physicalTapElapsedMs:Long?=null
            val originalWindow=tree().windowId
            // Buffer exact pre-tap scope without exporting identities or
            // changing the physical action/readiness predicate. Scope reads
            // are diagnostic only and never decide admission.
            data class PhysicalFocusOrigin(val auth:OwnerScope,val draft:JsonObject,val rest:RestState,
                val window:AndroidWindow,val decor:android.view.View,val token:android.os.IBinder?)
            val physicalOrigin=if(tracePhysicalThirdLoad)runCatching{
                val auth=app.auth.scope();val before=draft();val rest=checkNotNull(app.timer.state())
                onMain{a,_->PhysicalFocusOrigin(auth,before,rest,a.window,a.window.decorView,a.window.decorView.windowToken)}
            }.getOrNull()else null
            fun physicalFocusScope():JsonObject?=runCatching{
                val origin=checkNotNull(physicalOrigin)
                val auth=app.auth.scope();val raw=app.database.draft(uid);val timer=app.timer.state()
                val queueEmpty=app.database.pending(uid).isEmpty()
                val defaultTwelve=app.database.setting(uid,"rest.default.duration")=="12"
                val rows=raw?.get("exercises")?.jsonArray?.getOrNull(0)?.jsonObject?.get("sets")?.jsonArray
                onMain{a,vm->
                    val decor=a.window.decorView;val xy=IntArray(2);decor.getLocationOnScreen(xy)
                    val node=decor.createAccessibilityNodeInfo()
                    val nativeWindowMatches=try{node?.windowId==originalWindow}finally{node?.recycle()}
                    obj("authOwnerMatches" to JsonPrimitive(auth.uid==uid),"authGenerationSame" to JsonPrimitive(auth==origin.auth),
                        "rawDraftMatchesPreTap" to JsonPrimitive(raw==origin.draft),
                        "rawDraftOwnedUnsubmitted" to JsonPrimitive(raw!=null && raw["userId"]==str(uid) && raw["captureId"]==str(capture) &&
                            raw["routineId"]==str(routine) && raw["submitted"]==JsonPrimitive(false)),
                        "rawThreeRows" to JsonPrimitive(rows?.size==3),"rawQueueEmpty" to JsonPrimitive(queueEmpty),
                        "rawDefaultTwelve" to JsonPrimitive(defaultTwelve),
                        "rawTimerSameTimeline" to JsonPrimitive(timer?.let{focusedTimeline(it,origin.rest)}==true),
                        "rawTimerSecondTwelve" to JsonPrimitive(timer?.let{it.owner==uid && it.capture==capture && it.exercise==0 &&
                            it.set==1 && it.duration==12L && it.running}==true),
                        "vmOwnerMatches" to JsonPrimitive(vm.state.account?.uid==uid),
                        "vmOwnerGenerationMatches" to JsonPrimitive(vm.state.ownerGeneration==auth.generation),
                        "vmDraftMatchesCurrentRaw" to JsonPrimitive(raw!=null && vm.state.draft==raw),
                        "vmDraftMatchesPreTap" to JsonPrimitive(vm.state.draft==origin.draft),
                        "vmDefaultTwelve" to JsonPrimitive(vm.state.restDefaultDuration==12L),
                        "vmTimerSameTimeline" to JsonPrimitive(vm.state.rest?.let{focusedTimeline(it,origin.rest)}==true),
                        "lifecycleResumed" to JsonPrimitive(a.lifecycle.currentState==Lifecycle.State.RESUMED),
                        "activityFocused" to JsonPrimitive(a.hasWindowFocus()),"screenSession" to JsonPrimitive(vm.editors.screen.value=="session"),
                        "vmBusy" to JsonPrimitive(vm.state.busy),"vmMessagePresent" to JsonPrimitive(vm.state.message!=null),
                        "sameNativeWindow" to JsonPrimitive(a.window===origin.window),
                        "sameNativeDecor" to JsonPrimitive(decor===origin.decor),
                        "sameNativeToken" to JsonPrimitive(origin.token!=null && decor.windowToken===origin.token),
                        "nativeAttached" to JsonPrimitive(decor.isAttachedToWindow),"nativeShown" to JsonPrimitive(decor.isShown),
                        "nativeFocused" to JsonPrimitive(decor.hasWindowFocus()),"nativeExpectedWindow" to JsonPrimitive(nativeWindowMatches),
                        "nativeImeShown" to (ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime())?.let{JsonPrimitive(it)}?:JsonNull),
                        "nativeRootBounds" to bounds(Rect(xy[0],xy[1],xy[0]+decor.width,xy[1]+decor.height)))
                }
            }.getOrNull()
            val physicalScopeBefore=if(tracePhysicalThirdLoad)physicalFocusScope()else null
            data class PhysicalFirstPreTap(val auth:OwnerScope,val draft:JsonObject,val expected:RestState,val native:LocalActivityImeRoot,
                val window:AndroidWindow,val sources:Map<String,RetainedDragSource>,val navigationBefore:Int,val physicalBefore:Int){
                fun recycle(){sources.values.forEach{it.source.recycle()}}
            }
            data class PhysicalFirstFocusAdmission(val field:FocusedWorkoutField,val ime:LocalImeWindow,val geometry:JsonObject)
            var physicalHand:PhysicalFirstPreTap?=null
            var physicalFocusDeadline:Long?=null
            var physicalFocusAdmission:PhysicalFirstFocusAdmission?=null
            var physicalArmedGeometry:JsonObject?=null
            var physicalArmedLabelMode:String?=null
            var physicalArmedPassiveActions:JsonObject?=null
            fun physicalShownGeometry(t:Tree,native:LocalActivityImeRoot,own:Window,keyboard:Window,field:FocusedWorkoutField,elapsed:Long)=
                physicalViewport(t,field,keyboard).with("nativeBounds" to bounds(native.bounds),"ownBounds" to bounds(own.rect),
                    "elapsedMs" to JsonPrimitive(elapsed),"bothImeShown" to JsonPrimitive(true),
                    "sameBoundNative" to JsonPrimitive(true),"uniqueOwnedImeAndWindow" to JsonPrimitive(true),"higherClear" to JsonPrimitive(true))
            var tap:FieldTapTarget?=null
            var admitted:FocusedWorkoutField?=null
            try{
            try{
            click(predicate,modal=modal,listTarget=!modal,workoutField=workoutField,physicalFirstLoad=physicalFirst,physicalFirstField=physicalKey,
                postPhysicalTap=if(scopedLoad || physicalFirst) ({
                    // Immediately after the sole actual click returns; a
                    // late return cannot enter the semantic input phase.
                    val returned=SystemClock.elapsedRealtime()
                    check(LocalKeyboardAdmission.physicalTapReturnedInTime(physicalStarted,returned) &&
                        returned<=physicalDeadline){"Actual scoped load physical tap returned outside its deadline"}
                    physicalTapElapsedMs=returned-physicalStarted
                })else null,
                fieldTapTrace=if(workoutField!=null || tracePhysicalThirdLoad || physicalFirstReps){tree,node->
                    check(tree.windowId==originalWindow)
                    tap=FieldTapTarget(tree.windowId,node.path.toList(),Rect(node.rect),
                        if(traceThirdLoad || tracePhysicalThirdLoad)thirdLoadNodeShape(node,null) else obj("rect" to bounds(node.rect)))
                    if(physicalFirst){
                        check(physicalHand==null && tree.exactPreWorkoutField(physicalKey,node) && physicalFirstEditableRole(node))
                        val expected=checkNotNull(physicalFirstExpected)
                        val auth=app.auth.scope();val before=draft();val native=checkNotNull(localActivityImeRoot(originalWindow))
                        val nativeWindow=onMain{a,_->check(a.window.decorView===native.decor && native.decor.windowToken===native.token);a.window}
                        val list=tree.listNode();val own=tree.windows.single{it.id==originalWindow}
                        fun exactPreScope():Boolean{
                            val rows=before["exercises"]?.jsonArray?.singleOrNull()?.jsonObject?.get("sets")?.jsonArray
                            return app.auth.scope()==auth && auth.uid==uid && app.database.draft(uid)==before && rows!=null && rows.size==3 &&
                                (!physicalFirstReps || rows[2].jsonObject["weight"]==str("14")) &&
                                before["userId"]==str(uid) && before["captureId"]==str(capture) && before["routineId"]==str(routine) &&
                                before["submitted"]==JsonPrimitive(false) && app.database.pending(uid).isEmpty() &&
                                app.database.setting(uid,"rest.default.duration")=="12" && app.timer.state()?.let{focusedTimeline(it,expected)}==true &&
                                onMain{a,vm->a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus() && a.window===nativeWindow &&
                                    a.window.decorView===native.decor && native.decor.windowToken===native.token && vm.editors.screen.value=="session" &&
                                    vm.state.account?.uid==uid && vm.state.ownerGeneration==auth.generation && vm.state.draft==before &&
                                    !vm.state.busy && vm.state.restDefaultDuration==12L && vm.state.rest?.let{focusedTimeline(it,expected)}==true}
                        }
                        check(exactPreScope() && native.ime==false && localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} &&
                            own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                            tree.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                            contained(tree.rootBounds,native.bounds) && contained(tree.rootBounds,own.rect) && contained(list.rect,tree.rootBounds) &&
                            contained(node.rect,list.rect) && tree.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,node.rect)} &&
                            tree.nodes.none{it.visible && it.dismissable && node.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,node.rect)})
                        checkTarget(tree,node,minSize=true,listTarget=true)
                        val nav=accessibilityActionCount;val reveals=physicalRevealCount
                        val sources=retainDragSources(tree,linkedMapOf("root" to tree.nodes.single{it.path.isEmpty()},"list" to list,"load" to node),physicalDeadline)
                        try{
                            check(exactPreScope() && nav==accessibilityActionCount && reveals==physicalRevealCount &&
                                ordinaryDragSourceAgrees(tree,node,sources,physicalDeadline))
                            val lastWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                                Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                            check(lastWindows.singleOrNull{it.id==own.id}==own && lastWindows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                                lastWindows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,node.rect)} &&
                                localActivityImeRoot(originalWindow)?.let{it.ime==false && it.bounds==native.bounds &&
                                    LocalModalAdmission.sameNative(native.decor,native.token,it.decor,it.token)}==true &&
                                localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} && SystemClock.elapsedRealtime()<physicalDeadline)
                            physicalHand=PhysicalFirstPreTap(auth,before,expected,native,nativeWindow,sources,nav,reveals)
                        }catch(e:Throwable){sources.values.forEach{it.source.recycle()};throw e}
                    }
                    if(correction!=null){
                        check(correctionHand==null)
                        // The refusal may recreate the Activity semantics.
                        // Capture ONLY a fresh current fully contained
                        // actual editable/root/list; never reuse old 501
                        // input identities or introduce another reveal.
                        val fresh=tree(false,originalWindow,postDragRoles=true)
                        val key=LocalWorkoutField.THIRD_LOAD
                        val previous=checkNotNull(tree.correctionLoadControl())
                        val resolved=checkNotNull(fresh.correctionLoadControl())
                        val exact=if(resolved.direct)fresh.nodes.single{it.visible && key.exact(it)}else resolved.parent
                        val exactPre=if(resolved.direct)previous.direct && fresh.exactPreWorkoutField(key,exact)
                            else previous==resolved && fresh.correctionPreField(exact)==resolved
                        val native=checkNotNull(localActivityImeRoot(originalWindow))
                        val own=fresh.windows.single{it.id==originalWindow}
                        val list=fresh.listNode()
                        val nativeWindow=onMain{a,_->check(a.window.decorView===native.decor && native.decor.windowToken===native.token);a.window}
                        check(exactPre && exact.path==node.path && exact.rect==node.rect &&
                            exact.text=="501" && !exact.dismissable && exact.postDragRole?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true &&
                            own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                            fresh.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                            contained(fresh.rootBounds,native.bounds) && contained(fresh.rootBounds,own.rect) &&
                            contained(list.rect,fresh.rootBounds) && contained(exact.rect,list.rect) &&
                            fresh.nodes.none{it.visible && (it.dismissable || it.text?.contains("Valor fuera del intervalo")==true)} &&
                            fresh.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,exact.rect)} &&
                            native.ime==false && localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} &&
                            correctionScope(correction,native,nativeWindow))
                        checkTarget(fresh,exact,minSize=true,listTarget=true)
                        val targets=linkedMapOf("root" to fresh.nodes.single{it.path.isEmpty()},"list" to list,"load" to exact)
                        if(!resolved.direct)targets["correctionLabel"]=resolved.label
                        val sources=retainDragSources(fresh,targets,physicalDeadline)
                        val candidate=LocalInvalidLoadHandoff(native,nativeWindow,correction.expected,correction.draft,
                            sources.filterKeys{it!="correctionLabel"},LocalLoadEdit.CORRECTION,sources["correctionLabel"])
                        try{
                            check(correctionPassiveAgrees(fresh,resolved,candidate,physicalDeadline))
                            correctionHand=candidate
                        }catch(e:Throwable){candidate.recycle();throw e}
                    }
                    if(scopedLoad){
                        val hand=checkNotNull(invalidHandoff?:correctionHand)
                        check(originalWindow==hand.root.windowId && node.path==checkNotNull(hand.sources["load"]).original.path &&
                            node.rect==checkNotNull(hand.sources["load"]).original.rect)
                        val fresh=tree(false,originalWindow,postDragRoles=true)
                        val resolved=if(correction!=null)checkNotNull(fresh.correctionLoadControl())else null
                        val exact=if(resolved?.direct==false)resolved.parent else fresh.nodes.single{LocalWorkoutField.THIRD_LOAD.exact(it)}
                        val exactPre=if(resolved?.direct==false)fresh.correctionPreField(exact)==resolved
                            else fresh.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,exact)
                        check(exactPre && exact.path==node.path && exact.rect==node.rect &&
                            exact.text==hand.edit.before && ordinaryDragSourceAgrees(fresh,exact,hand.sources,physicalDeadline) &&
                            (resolved==null || correctionPassiveAgrees(fresh,resolved,hand,physicalDeadline)))
                        checkTarget(fresh,exact,minSize=true,listTarget=true)
                        check(owned() && app.database.draft(uid)==hand.draft && app.database.pending(uid).isEmpty() &&
                            app.database.setting(uid,"rest.default.duration")=="10" &&
                            app.timer.state()?.let{focusedTimeline(it,hand.expected)}==true)
                        val native=checkNotNull(localActivityImeRoot(originalWindow))
                        check(LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,native.decor,native.token) &&
                            native.ime==false && localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} &&
                            onMain{a,vm->a.window===hand.window && vm.state.draft==hand.draft &&
                                vm.state.rest?.let{focusedTimeline(it,hand.expected)}==true && vm.state.restDefaultDuration==10L})
                        val armedPhysical=tree(false,originalWindow,postDragRoles=true)
                        val armedResolved=if(correction!=null)checkNotNull(armedPhysical.correctionLoadControl())else null
                        val actual=if(armedResolved?.direct==false)armedResolved.parent else armedPhysical.nodes.single{LocalWorkoutField.THIRD_LOAD.exact(it)}
                        val armedExactPre=if(armedResolved?.direct==false)armedPhysical.correctionPreField(actual)==armedResolved
                            else armedPhysical.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,actual)
                        val actualWindow=armedPhysical.windows.single{it.id==originalWindow}
                        check(armedExactPre &&
                            actual.path==node.path && actual.rect==node.rect && actual.text==hand.edit.before &&
                            ordinaryDragSourceAgrees(armedPhysical,actual,hand.sources,physicalDeadline) &&
                            (armedResolved==null || correctionPassiveAgrees(armedPhysical,armedResolved,hand,physicalDeadline)) &&
                            actualWindow.active && actualWindow.focused && contained(armedPhysical.rootBounds,native.bounds) &&
                            contained(armedPhysical.rootBounds,actualWindow.rect) &&
                            armedPhysical.windows.none{it.id!=actualWindow.id && it.layer>actualWindow.layer && Rect.intersects(it.rect,actual.rect)} &&
                            armedPhysical.nodes.none{it.visible && it.dismissable && actual.path.take(it.path.size)!=it.path &&
                                Rect.intersects(it.rect,actual.rect)})
                        checkTarget(armedPhysical,actual,minSize=true,listTarget=true)
                        val actualPhysicalSources=readRetainedDragSources(hand.sources,originalWindow,physicalDeadline)
                        try{
                            val rootNode=armedPhysical.nodes.single{it.path.isEmpty()}
                            val listNode=armedPhysical.listNode()
                            check(actualWindow.type==AccessibilityWindowInfo.TYPE_APPLICATION &&
                                armedPhysical.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                                rootNode.rect==checkNotNull(hand.sources["root"]).original.rect &&
                                listNode.rect==checkNotNull(hand.sources["list"]).original.rect &&
                                checkNotNull(actualPhysicalSources["root"]).node==rootNode &&
                                checkNotNull(actualPhysicalSources["list"]).node==listNode &&
                                checkNotNull(actualPhysicalSources["load"]).node==actual)
                        }finally{actualPhysicalSources.values.forEach{it.source.recycle()}}
                        if(correction!=null){
                            check(correctionScope(correction,hand.root,hand.window) &&
                                armedPhysical.nodes.none{it.visible && (it.dismissable || it.text?.contains("Valor fuera del intervalo")==true)})
                            // The last whole scope proof must not leave a
                            // stale physical field/root/list key at the tap.
                            val finalSources=readRetainedDragSources(hand.sources,originalWindow,physicalDeadline)
                            try{
                                check(checkNotNull(finalSources["root"]).node==armedPhysical.nodes.single{it.path.isEmpty()} &&
                                    checkNotNull(finalSources["list"]).node==armedPhysical.listNode() &&
                                    checkNotNull(finalSources["load"]).source==checkNotNull(hand.sources["load"]).source &&
                                    checkNotNull(finalSources["load"]).node==actual &&
                                    correctionPassiveAgrees(armedPhysical,checkNotNull(armedResolved),hand,physicalDeadline))
                            }finally{finalSources.values.forEach{it.source.recycle()}}
                        }
                        val lastWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                            Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                        check(lastWindows.singleOrNull{it.id==actualWindow.id}==actualWindow &&
                            lastWindows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                            lastWindows.none{it.id!=actualWindow.id && it.layer>actualWindow.layer && Rect.intersects(it.rect,actual.rect)} &&
                            localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} &&
                            localActivityImeRoot(originalWindow)?.let{it.ime==false && it.windowId==originalWindow && it.bounds==native.bounds &&
                                LocalModalAdmission.sameNative(hand.root.decor,hand.root.token,it.decor,it.token)}==true &&
                            SystemClock.elapsedRealtime()<physicalDeadline)
                    }
                }else null)
            if(scopedLoad){
                val hand=checkNotNull(invalidHandoff?:correctionHand)
                val actualTap=checkNotNull(tap);val elapsed=checkNotNull(physicalTapElapsedMs)
                if(correction!=null){
                    check(physicalRevealCount==correction.physicalReveals && accessibilityActionCount>=correction.navigationBefore)
                    // No disk write between this sole actual tap and the
                    // already-existing post-tap input clock. The next
                    // existing success/failure record persists this proof.
                    val correctionPhysical=obj(
                        "onePhysicalTap" to JsonPrimitive(true),"sameFreshCurrentRootListField" to JsonPrimitive(true),
                        "actualRefusalBeforeTap" to JsonPrimitive(true),"exact501PreTapWholeRawVm" to JsonPrimitive(true),
                        "actualBothImeClear" to JsonPrimitive(true),"strictFullHigherClear" to JsonPrimitive(true),
                        "physicalDeadlineMet" to JsonPrimitive(true),"noExtraPhysicalReveal" to JsonPrimitive(true),
                        "elapsedMs" to JsonPrimitive(elapsed),"density" to JsonPrimitive(density),
                        "physicalRevealCountBefore" to JsonPrimitive(correction.physicalReveals),
                        "physicalRevealCountAtTap" to JsonPrimitive(physicalRevealCount),
                        "accessibilityCountBeforeOrdinaryReveal" to JsonPrimitive(correction.navigationBefore),
                        "accessibilityCountAtTap" to JsonPrimitive(accessibilityActionCount),
                        "rootBounds" to bounds(checkNotNull(hand.sources["root"]).original.rect),
                        "listBounds" to bounds(checkNotNull(hand.sources["list"]).original.rect),"fieldBounds" to bounds(actualTap.rect))
                    val passive=hand.correctionPreLabel
                    report=report.with("localLoadCorrectionPhysical" to if(passive!=null)correctionPhysical.with(
                        "passiveCorrectionPreTap" to obj("mode" to str("CORRECTION_501_TO_14"),"exactUniqueImmediatePassiveLabel" to JsonPrimitive(true),
                            "wholeSameRectParent501" to JsonPrimitive(true),"actualRetainedParentAndLabelAcrossPreTap" to JsonPrimitive(true),
                            "actualNoOtherFocus" to JsonPrimitive(true),"actualReciprocalLabelAfterFinalScope" to JsonPrimitive(true),
                            "onePhysicalParentTap" to JsonPrimitive(true),"noLabelAction" to JsonPrimitive(true),
                            "labelBounds" to bounds(passive.original.rect),"parentBounds" to bounds(actualTap.rect),
                            "passiveActions" to passiveDragActionProof(passive.original,LocalWorkoutField.THIRD_LOAD.literal)))else correctionPhysical)
                }
                val result=typeLocalInvalidLoad(actualTap,hand,elapsed)
                correctionHand=null // ownership transferred with actual input receipt
                return result
            }
            }catch(e:Throwable){correctionHand?.recycle();throw e}
            fun physicalReady(snapshot:Tree,started:Long):PhysicalFirstFocusAdmission?=runCatching{
                val hand=checkNotNull(physicalHand)
                val field=checkNotNull(snapshot.physicalImeField(physicalKey,checkNotNull(tap)))
                val native=checkNotNull(localActivityImeRoot(originalWindow));val ime=localImeWindow()
                val own=snapshot.windows.single{it.id==originalWindow}
                val keyboard=snapshot.windows.single{it.id==ime.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
                val list=snapshot.listNode()
                check(native.ime==true && ime.shown==true && ime.count==1 && ime.windowId!=null && !keyboard.rect.isEmpty &&
                    snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}==1 &&
                    own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                    snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                    LocalModalAdmission.sameNative(hand.native.decor,hand.native.token,native.decor,native.token) && native.windowId==originalWindow &&
                    onMain{a,_->a.window===hand.window && a.window.decorView===native.decor && native.decor.windowToken===native.token} &&
                    contained(snapshot.rootBounds,native.bounds) && contained(snapshot.rootBounds,own.rect) && contained(list.rect,snapshot.rootBounds) &&
                    contained(field.parent.rect,list.rect) && !Rect.intersects(keyboard.rect,field.parent.rect) &&
                    snapshot.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,field.parent.rect)})
                val actual=actualBoundOrdinaryField(snapshot,field,checkNotNull(hand.sources["root"]).source,
                    checkNotNull(hand.sources["load"]).source,checkNotNull(hand.sources["list"]).source,
                    checkNotNull(tap),physicalKey,field.parent.text,started+5000L)
                check(actual.sameSource && actual.exactRoleAndLabel && actual.sameFocus && !actual.noFocus &&
                    dragRole(checkNotNull(hand.sources["load"]).original,field.parent) &&
                    field.parent.text==checkNotNull(hand.sources["load"]).original.text &&
                    app.auth.scope()==hand.auth && app.database.draft(uid)==hand.draft && app.database.pending(uid).isEmpty() &&
                    app.database.setting(uid,"rest.default.duration")=="12" && app.timer.state()?.let{focusedTimeline(it,hand.expected)}==true &&
                    hand.navigationBefore==accessibilityActionCount && hand.physicalBefore==physicalRevealCount &&
                    onMain{a,vm->a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===hand.window &&
                        vm.editors.screen.value=="session" && vm.state.account?.uid==uid &&
                        vm.state.ownerGeneration==hand.auth.generation && vm.state.draft==hand.draft && !vm.state.busy &&
                        vm.state.restDefaultDuration==12L && vm.state.rest?.let{focusedTimeline(it,hand.expected)}==true})
                val lastNative=checkNotNull(localActivityImeRoot(originalWindow))
                check(LocalModalAdmission.sameNative(native.decor,native.token,lastNative.decor,lastNative.token) &&
                    lastNative.windowId==originalWindow && lastNative.bounds==native.bounds && lastNative.ime==true && localImeWindow()==ime)
                val elapsed=SystemClock.elapsedRealtime()-started;check(elapsed in 0L until 5000L)
                PhysicalFirstFocusAdmission(field,ime,physicalShownGeometry(snapshot,native,own,keyboard,field,elapsed))
            }.getOrNull()
            fun ready(snapshot:Tree):Boolean {
                if(workoutField==null)return snapshot.nodes.any{it.visible && it.editable && it.focused && predicate(it)}
                admitted=snapshot.focusedWorkoutField(workoutField,checkNotNull(tap))
                return admitted!=null
            }
            if(tracePhysicalThirdLoad){
                val started=SystemClock.elapsedRealtime()
                val states=mutableListOf<JsonObject>();var last:JsonObject?=null;var lastShape:JsonObject?=null
                var polls=0;var diagnosticErrors=0;var passed=false
                var strictPassed=false;var strictOriginalPredicate=false
                val priorObserve=observeFieldRoot;val priorRootReceipt=fieldRootReceipt
                observeFieldRoot=true
                try{
                    // Keep the exact original generic predicate diagnostic
                    // on this one snapshot. The explicitly scoped physical
                    // first input additionally needs its actual shown IME
                    // and bound native context in the SAME old five-second
                    // wait, with no second tree/poll/input/fallback.
                    waitReal{
                        polls++;fieldRootReceipt=null
                        var observed:Tree?=null;var category="exact-focus-not-ready"
                        val actualReady=try{
                            val snapshot=tree(true,originalWindow,postDragRoles=physicalFirst);observed=snapshot
                            ready(snapshot).also{if(it)category="exact-focus-ready"}
                        }catch(e:Throwable){
                            category=when{
                                e is ActiveRootUnavailable->"active-root-unavailable"
                                e is SecurityException->"security"
                                e.message=="Unique visible app window under IME required"->"expected-app-window-not-unique"
                                e.message=="Actual app accessibility tree exceeds bound"->"tree-bound"
                                else->"tree-or-focus-error"
                            }
                            false
                        }
                        runCatching{
                            val shape=physicalThirdLoadFocusShape(observed,originalWindow,tap,category,actualReady)
                            last=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                            if(shape!=lastShape && states.size<7)states+=checkNotNull(last)
                            lastShape=shape
                        }.onFailure{diagnosticErrors++}
                        if(physicalFirst){
                            // A settled editable/label can precede the real
                            // keyboard. Do not exit this existing wait until
                            // both actual IME signals and this same tree agree.
                            val coherent=observed?.let{physicalReady(it,started)}
                            admitted=coherent?.field
                            if(coherent!=null){
                                physicalFocusAdmission=coherent;strictOriginalPredicate=actualReady;physicalFocusDeadline=started+5000L
                            }
                            coherent!=null
                        }else actualReady
                    }
                    if(physicalFirst){strictPassed=true;passed=strictOriginalPredicate}else passed=true
                }finally{
                    observeFieldRoot=priorObserve;fieldRootReceipt=priorRootReceipt
                    // One redacted buffer flush after success or the original
                    // timeout. A diagnostic failure cannot hide that timeout.
                    runCatching{
                        val trace=states.toMutableList().apply{last?.let{if(lastOrNull()!=it)add(it)}}
                        val receipt=obj("field" to str("THIRD_LOAD"),"mode" to str("PHYSICAL_FIRST_LOAD"),
                            "diagnosticOnly" to JsonPrimitive(true),"originalPredicatePassed" to JsonPrimitive(passed),
                            "originalWaitBudgetMs" to JsonPrimitive(5000),"actualPhysicalTapReturned" to JsonPrimitive(true),
                            "preTapExpectedWindow" to JsonPrimitive(tap?.windowId==originalWindow),
                            "preTap" to (tap?.shape?:JsonNull),"polls" to JsonPrimitive(polls),
                            "diagnosticErrors" to JsonPrimitive(diagnosticErrors),
                            "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                            "scopeBeforeTap" to (physicalScopeBefore?:JsonNull),
                            "scopeAfterWait" to (physicalFocusScope()?:JsonNull),"states" to JsonArray(trace))
                        record(if(physicalFirst){if(strictPassed)"physical-third-load-strict-focus-ready"else "physical-third-load-strict-focus-failed"}
                            else if(passed)"physical-third-load-focus-ready" else "physical-third-load-focus-failed",
                            "physicalThirdLoadFocusReadiness" to receipt)
                    }
                }
            }else if(physicalFirstReps){
                val started=SystemClock.elapsedRealtime()
                waitReal{
                    val coherent=runCatching{physicalReady(tree(true,originalWindow,postDragRoles=true),started)}.getOrNull()
                    admitted=coherent?.field
                    if(coherent!=null){physicalFocusAdmission=coherent;physicalFocusDeadline=started+5000L}
                    coherent!=null
                }
            }else if(!traceThirdLoad)waitReal{runCatching{ready(tree(true,originalWindow))}.getOrDefault(false)}
            else {
                val started=SystemClock.elapsedRealtime()
                val states=mutableListOf<JsonObject>();var last:JsonObject?=null;var lastShape:JsonObject?=null
                var polls=0;var diagnosticErrors=0
                observeFieldRoot=true
                try {
                    waitReal{
                        polls++;fieldRootReceipt=null
                        var observed:Tree?=null
                        var category="exact-focus-not-ready"
                        val ready=try{
                            val snapshot=tree(true,originalWindow,postDragRoles=physicalFirst);observed=snapshot
                            ready(snapshot).also{if(it)category="exact-focus-ready"}
                        }catch(e:Throwable){
                            category=when {
                                e is ActiveRootUnavailable->"active-root-unavailable"
                                e is SecurityException->"security"
                                e.message=="Unique visible app window under IME required"->"expected-app-window-not-unique"
                                e.message=="Actual app accessibility tree exceeds bound"->"tree-bound"
                                else->"tree-or-focus-error"
                            }
                            false
                        }
                        runCatching{
                            val shape=thirdLoadFocusShape(observed,originalWindow,tap,category)
                            last=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                            if(shape!=lastShape && states.size<7)states+=checkNotNull(last)
                            lastShape=shape
                        }.onFailure{diagnosticErrors++}
                        ready
                    }
                }catch(e:Throwable){
                    runCatching{
                        val trace=states.toMutableList().apply{last?.let{if(lastOrNull()!=it)add(it)}}
                        record("field-focus-readiness-failed","thirdLoadFocusReadiness" to obj(
                            "field" to str("THIRD_LOAD"),"actualPhysicalTapReturned" to JsonPrimitive(true),
                            "preTapExpectedWindow" to JsonPrimitive(tap?.windowId==originalWindow),
                            "preTap" to (tap?.shape?:JsonNull),"polls" to JsonPrimitive(polls),
                            "diagnosticErrors" to JsonPrimitive(diagnosticErrors),
                            "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"states" to JsonArray(trace)))
                    }
                    throw e
                }finally{observeFieldRoot=false;fieldRootReceipt=null}
            }
            val t=tree(true,originalWindow,postDragRoles=physicalFirst)
            val effectiveField=if(physicalFirst)physicalKey else workoutField
            if(effectiveField==null){
                val focused=t.nodes.single{it.visible && it.editable && it.focused && predicate(it)}
                check(owned(focus=!modal && !imeVisible()))
                setFocusedText(focused,value,t.windowId)
                waitReal{runCatching{tree(true,originalWindow).nodes.any{it.visible && it.editable && predicate(it) && it.text==value}}.getOrDefault(false)}
                return null
            }
            val pre=checkNotNull(tap)
            val focused=checkNotNull(if(physicalFirst)t.physicalImeField(effectiveField,pre)else t.focusedWorkoutField(effectiveField,pre))
            check(checkNotNull(admitted).identity()==focused.identity()){"Exact focused workout field changed before text input"}
            check(owned(focus=!modal && !imeVisible()))
            check(admittedVenue && (accessibilityNavigation || physicalFirst && !accessibilityNavigation) && !focusedDefault && !normalProbe &&
                ((effectiveField==LocalWorkoutField.THIRD_LOAD && value=="14") ||
                    ((!physicalFirst || physicalFirstReps) && effectiveField==LocalWorkoutField.THIRD_REPS && value=="10")))
            val physical=if(physicalFirst)checkNotNull(physicalHand)else null
            val native=checkNotNull(localActivityImeRoot(originalWindow))
            val nativeWindow=onMain{a,_->check(a.window.decorView===native.decor && native.decor.windowToken===native.token);a.window}
            val original=physical?.draft?:draft()
            val edited=es.codeoverdose.gym.domain.Capture.editSet(original,0,2,
                if(effectiveField==LocalWorkoutField.THIRD_LOAD)"weight" else "reps",value)
            val timeline=physical?.expected?:checkNotNull(app.timer.state())
            val defaultDuration=if(physicalFirst)12L else checkNotNull(app.database.setting(uid,"rest.default.duration")).toLong()
            if(physical!=null)check(edited!=original && (!physicalFirstReps ||
                original.getValue("exercises").jsonArray.single().jsonObject.getValue("sets").jsonArray[2].jsonObject["weight"]==str("14")) &&
                nativeWindow===physical.window &&
                LocalModalAdmission.sameNative(physical.native.decor,physical.native.token,native.decor,native.token) &&
                timeline.set==1 && timeline.duration==12L && timeline.exercise==0 && checkNotNull(physicalTapElapsedMs)<=5000L)
            check(timeline.owner==uid && timeline.capture==capture && timeline.running && defaultDuration in setOf(10L,12L) &&
                original["captureId"]==str(capture) && original["userId"]==str(uid) && original["routineId"]==str(routine) &&
                original["submitted"]==JsonPrimitive(false))
            var origin:LocalOrdinaryTypedOrigin?=null
            var exactBeforeAction=false
            fun originalTypedScope(readback:Boolean=false):Boolean{
                check(!readback || physicalFirst)
                val auth=app.auth.scope()
                val rawOwner=(if(physical!=null)auth==physical.auth else auth==accessibilityScope) && auth.uid==uid
                val expectedDraft=if(readback)edited else original
                val rawDraft=app.database.draft(uid)==expectedDraft
                val queue=app.database.pending(uid).isEmpty()
                val rawDefault=app.database.setting(uid,"rest.default.duration")==defaultDuration.toString()
                val rawTimeline=app.timer.state()?.let{focusedTimeline(it,timeline)}==true
                val vm=onMain{a,v->listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===nativeWindow &&
                    a.window.decorView===native.decor && native.decor.windowToken===native.token &&
                    v.editors.screen.value=="session",v.state.account?.uid==uid && v.state.ownerGeneration==auth.generation,
                    v.state.draft==expectedDraft,v.state.restDefaultDuration==defaultDuration,v.state.rest?.let{focusedTimeline(it,timeline)}==true,
                    physical==null || !v.state.busy)}
                return LocalKeyboardAdmission.ordinaryTypedPreScope(rawOwner,rawDraft,queue,rawDefault,rawTimeline,
                    vm[0],vm[1],vm[2],vm[3],vm[4]) && vm[5] && (physical==null ||
                    physical.navigationBefore==accessibilityActionCount && physical.physicalBefore==physicalRevealCount)
            }
            fun sameOriginalTypedNative(root:LocalActivityImeRoot):Boolean=
                LocalModalAdmission.sameNative(native.decor,native.token,root.decor,root.token) && root.windowId==originalWindow &&
                    onMain{a,_->a.window===nativeWindow && a.window.decorView===root.decor && root.decor.windowToken===root.token}
            fun refreshExactActionNode(n:AccessibilityNodeInfo){
                val copy=AccessibilityNodeInfo.obtain(n)
                try{check(ownedDragNode(n,originalWindow) && n.refresh() && n==copy && ownedDragNode(n,originalWindow))}
                finally{copy.recycle()}
            }
            fun exactOrdinaryPreAction(root:AccessibilityNodeInfo,node:AccessibilityNodeInfo){
                // Independent full raw/VM pre-edit origin, then a single
                // fresh actual read; no new wait, retry, clock or action.
                check(originalTypedScope())
                val snapshot=tree(true,originalWindow,postDragRoles=true)
                val current=checkNotNull(if(physical!=null)snapshot.physicalImeField(effectiveField,pre)else snapshot.focusedWorkoutField(effectiveField,pre))
                check(current.identity()==focused.identity() && (if(physical!=null)current.parent==focused.parent && current.label==focused.label
                    else current.parent.copy(postDragRole=null)==focused.parent && current.label.copy(postDragRole=null)==focused.label))
                val nativeNow=checkNotNull(localActivityImeRoot(originalWindow))
                val own=snapshot.windows.single{it.id==originalWindow}
                val physicalIme=if(physical!=null)localImeWindow()else null
                val physicalKeyboard=if(physical!=null)snapshot.windows.singleOrNull{it.id==physicalIme?.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}else null
                if(physical!=null)check(nativeNow.ime==true && physicalIme!=null && physicalIme.shown==true && physicalIme.count==1 &&
                    physicalIme==checkNotNull(physicalFocusAdmission).ime && physicalKeyboard!=null && !physicalKeyboard.rect.isEmpty &&
                    snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}==1 &&
                    contained(snapshot.listViewport(),snapshot.rootBounds) && !Rect.intersects(physicalKeyboard.rect,current.parent.rect))
                if(physical!=null)physicalViewport(snapshot,current,checkNotNull(physicalKeyboard))
                check(contained(snapshot.rootBounds,nativeNow.bounds) && contained(snapshot.rootBounds,own.rect) &&
                    sameOriginalTypedNative(nativeNow) && snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                    own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused)
                val actualRoot=appRoot(true,originalWindow)
                val chain=mutableListOf(actualRoot)
                fun exactPhysicalPreTapChain():Boolean{
                    if(physical==null)return true
                    val list=snapshot.listNode();val actualList=chain.getOrNull(list.path.size)
                    return actualRoot==checkNotNull(physical.sources["root"]).source && node==checkNotNull(physical.sources["load"]).source &&
                        actualList!=null && actualList==checkNotNull(physical.sources["list"]).source && current.parent.path.take(list.path.size)==list.path &&
                        dragNode(actualList,list.path)==list
                }
                fun exactCurrentRoleAndLabel(actual:AccessibilityNodeInfo):Boolean{
                    refreshExactActionNode(actual)
                    val field=dragNode(actual,current.parent.path)
                    if(actual!=node || !dragExact(field,current.parent) || field.rect!=current.parent.rect ||
                        !field.visible || !field.enabled || !field.editable || !field.focused ||
                        !field.clickable || !field.actionClick || field.scrollable || physical!=null && !physicalFirstEditableRole(field))return false
                    if(current.direct)return field.desc==effectiveField.literal
                    val child=checkNotNull(actual.getChild(current.label.path.last()))
                    try{
                        refreshExactActionNode(child)
                        val parent=checkNotNull(child.parent)
                        try{check(parent==actual && ownedDragNode(parent,originalWindow))}finally{parent.recycle()}
                        val label=dragNode(child,current.label.path)
                        return dragExact(label,current.label) && label.rect==field.rect && passiveDragLabel(label,effectiveField.literal)
                    }finally{child.recycle()}
                }
                fun exactCurrentInputFocus(actualRoot:AccessibilityNodeInfo):Boolean{
                    val focus=actualRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?:return false
                    try{
                        refreshExactActionNode(focus)
                        return focus==node && focus.isFocused && focus.isEditable && focus.isEnabled && focus.isVisibleToUser &&
                            focus.text?.toString()==current.parent.text && focus.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}
                    }finally{focus.recycle()}
                }
                try{
                    refreshExactActionNode(root);refreshExactActionNode(actualRoot)
                    val actualBounds=Rect();actualRoot.getBoundsInScreen(actualBounds)
                    val sameRoot=root==actualRoot && actualBounds==snapshot.rootBounds
                    for(i in current.parent.path){
                        val parent=chain.last();check(i in 0 until parent.childCount)
                        val child=checkNotNull(parent.getChild(i));chain+=child
                        refreshExactActionNode(child)
                        val back=checkNotNull(child.parent)
                        try{check(back==parent && ownedDragNode(back,originalWindow))}finally{back.recycle()}
                    }
                    val actual=chain.last()
                    val sameField=actual==node
                    if(physical!=null)check(exactPhysicalPreTapChain())
                    val exactRole=exactCurrentRoleAndLabel(actual)
                    val exactFocus=exactCurrentInputFocus(actualRoot)
                    val lastNative=checkNotNull(localActivityImeRoot(originalWindow))
                    val windows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                        Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                    val geometry=windows.size<=64 && windows.map{it.id}.distinct().size==windows.size &&
                        windows.singleOrNull{it.id==originalWindow}==own &&
                        windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                        windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,current.parent.rect)}
                    check(LocalKeyboardAdmission.ordinaryTypedPreSource(sameRoot,sameField,exactRole,exactFocus,
                        sameOriginalTypedNative(lastNative) && lastNative.bounds==nativeNow.bounds,geometry))
                    if(physical!=null)check(lastNative.ime==true && localImeWindow()==physicalIme &&
                        windows.singleOrNull{it.id==physicalIme?.windowId}==physicalKeyboard)
                    // Last full scope reproof after native/actual source
                    // and focus checks, then refresh the SAME object that
                    // the unchanged following actual SET_TEXT will use.
                    check(originalTypedScope())
                    refreshExactActionNode(root);refreshExactActionNode(actualRoot)
                    val rootBounds=Rect();actualRoot.getBoundsInScreen(rootBounds)
                    check(root==actualRoot && rootBounds==snapshot.rootBounds)
                    // The already-proven actual source path must still be
                    // the same reciprocal index chain after final scope.
                    for((depth,index) in current.parent.path.withIndex()){
                        val parent=chain[depth];val expectedChild=chain[depth+1]
                        refreshExactActionNode(parent);check(index in 0 until parent.childCount)
                        val child=checkNotNull(parent.getChild(index))
                        try{
                            refreshExactActionNode(child);check(child==expectedChild)
                            val back=checkNotNull(child.parent)
                            try{check(back==parent && ownedDragNode(back,originalWindow))}finally{back.recycle()}
                        }finally{child.recycle()}
                    }
                    check(chain.last()==node && exactCurrentRoleAndLabel(node) && exactCurrentInputFocus(actualRoot))
                    if(physical!=null){
                        val finalWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                            Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                        check(exactPhysicalPreTapChain() && finalWindows.toSet()==windows.toSet() && finalWindows.size==windows.size &&
                            localActivityImeRoot(originalWindow)?.let{sameOriginalTypedNative(it) && it.ime==true && it.bounds==lastNative.bounds}==true &&
                            localImeWindow()==physicalIme && SystemClock.elapsedRealtime()<checkNotNull(physicalFocusDeadline))
                    }
                    refreshExactActionNode(node)
                    check(dragNode(node,current.parent.path)==current.parent)
                    if(physical!=null){
                        val deadline=checkNotNull(physicalFocusDeadline)
                        val elapsed=SystemClock.elapsedRealtime()-(deadline-5000L);check(elapsed in 0L until 5000L)
                        physicalArmedGeometry=physicalShownGeometry(snapshot,nativeNow,own,checkNotNull(physicalKeyboard),current,elapsed)
                        physicalArmedLabelMode=if(current.direct)"same-node"else "immediate-passive-child"
                        if(!current.direct)physicalArmedPassiveActions=passiveDragActionProof(current.label,effectiveField.literal)
                        check(SystemClock.elapsedRealtime()<deadline)
                    }
                    exactBeforeAction=true
                }finally{chain.asReversed().forEach{it.recycle()}}
            }
            try{
                setFocusedText(focused.parent,value,t.windowId,workout=focused,
                    beforeWorkoutAction=::exactOrdinaryPreAction,onWorkoutAction={root,node->
                    check(exactBeforeAction && origin==null && ownedDragNode(root,originalWindow) && ownedDragNode(node,originalWindow))
                    val heldRoot=AccessibilityNodeInfo.obtain(root)
                    var physicalBinding:PhysicalFirstTypedBinding?=null
                    try{
                        if(physical!=null)physicalBinding=PhysicalFirstTypedBinding(physical.auth,
                            AccessibilityNodeInfo.obtain(checkNotNull(physical.sources["list"]).source),physical.navigationBefore,physical.physicalBefore)
                        origin=LocalOrdinaryTypedOrigin(native,nativeWindow,heldRoot,AccessibilityNodeInfo.obtain(node),
                            original,edited,timeline,defaultDuration,physicalBinding)
                    }catch(e:Throwable){physicalBinding?.listSource?.recycle();heldRoot.recycle();throw e}
                }){
                    owned(focus=!imeVisible()) && runCatching{
                        val current=tree(true,originalWindow)
                        (if(physical!=null)current.physicalImeField(effectiveField,pre)else current.focusedWorkoutField(effectiveField,pre))?.identity()==focused.identity()
                    }.getOrDefault(false)
                }
                var physicalReadback:FocusedWorkoutField?=null
                var physicalReadbackGeometry:JsonObject?=null
                var physicalReadbackElapsed:Long?=null
                if(physical!=null){
                    val rbStarted=SystemClock.elapsedRealtime();val rbDeadline=rbStarted+5000L
                    waitReal{runCatching{
                        val snapshot=tree(true,originalWindow,postDragRoles=true)
                        val field=checkNotNull(snapshot.physicalImeField(effectiveField,pre))
                        val currentNative=checkNotNull(localActivityImeRoot(originalWindow));val keyboard=localImeWindow()
                        val own=snapshot.windows.single{it.id==originalWindow}
                        val ime=snapshot.windows.singleOrNull{it.id==keyboard.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
                        val actual=actualOrdinaryTypedField(snapshot,field,checkNotNull(origin),pre,effectiveField,value,rbDeadline)
                        val editedScope=originalTypedScope(true)
                        val latestWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                            Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                        val list=snapshot.listNode()
                        val ready=field.parent.text==value && actual.sameSource && actual.exactRoleAndLabel && actual.sameFocus && !actual.noFocus &&
                            sameOriginalTypedNative(currentNative) && currentNative.ime==true && keyboard.shown==true && keyboard.count==1 && ime!=null &&
                            own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                            snapshot.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                            contained(snapshot.rootBounds,currentNative.bounds) && contained(snapshot.rootBounds,own.rect) &&
                            contained(list.rect,snapshot.rootBounds) && contained(field.parent.rect,list.rect) &&
                            !Rect.intersects(ime.rect,field.parent.rect) && editedScope && latestWindows.size<=64 &&
                            latestWindows.map{it.id}.distinct().size==latestWindows.size && latestWindows.singleOrNull{it.id==own.id}==own &&
                            latestWindows.singleOrNull{it.id==ime.id}==ime && latestWindows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                            latestWindows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,field.parent.rect)} &&
                            localActivityImeRoot(originalWindow)?.let{sameOriginalTypedNative(it) && it.ime==true && it.bounds==currentNative.bounds}==true &&
                            localImeWindow()==keyboard && SystemClock.elapsedRealtime()<rbDeadline
                        if(ready){
                            val viewport=physicalViewport(snapshot,field,checkNotNull(ime))
                            check(SystemClock.elapsedRealtime()<rbDeadline)
                            physicalReadback=field
                            physicalReadbackGeometry=viewport
                        }
                        ready
                    }.getOrDefault(false)}
                    physicalReadbackElapsed=SystemClock.elapsedRealtime()-rbStarted
                    check(checkNotNull(physicalReadbackElapsed)<=5000L)
                }else waitReal{runCatching{tree(true,originalWindow).focusedWorkoutField(effectiveField,pre)?.parent?.text==value}.getOrDefault(false)}
                val proof=obj("field" to str(effectiveField.name),"mode" to str(if(focused.direct)"same-node" else "immediate-passive-child"),
                    "physicalTap" to JsonPrimitive(true),"sameFreshPreTap" to JsonPrimitive(true),
                    "sameFocusedPreTapParent" to JsonPrimitive(true),"sameFreshFocusAndLabel" to JsonPrimitive(true),
                    "actualSetText" to JsonPrimitive(true),"exactVisibleValue" to JsonPrimitive(true),
                    "preActionWholeRawVmOriginAndSource" to JsonPrimitive(exactBeforeAction),
                    "parentRect" to bounds(focused.parent.rect),"labelRect" to bounds(focused.label.rect))
                val physicalProof=if(physical!=null){
                    val read=checkNotNull(physicalReadback)
                    proof.with((if(physicalFirstReps)"physicalFirstRepsBinding" else "physicalFirstLoadBinding") to obj("mode" to str(physicalMode),
                        "actualSameRetainedRootListEditable" to JsonPrimitive(true),"exactWholePreTapRawVmAndAuth" to JsonPrimitive(true),
                        "secondRestTwelveAndDefaultTwelve" to JsonPrimitive(true),"threeRowsQueueEmpty" to JsonPrimitive(true),
                        "actualDualImeClearBeforeTap" to JsonPrimitive(true),"actualDualImeShownBeforeAndReadback" to JsonPrimitive(true),
                        (if(physicalFirstReps)"exactVisible10AndWholeRawVmEditReadback" else "exactVisible14AndWholeRawVmEditReadback") to JsonPrimitive(true),
                        "sameRetainedSourceAtFocus" to JsonPrimitive(true),"sameOriginalPathVerticalGeometry" to JsonPrimitive(true),
                        "priorLoad14Verified" to JsonPrimitive(physicalFirstReps),"noAdditionalNavigationOrInput" to JsonPrimitive(true),
                        "actualReciprocalLabelAndFocus" to JsonPrimitive(true),"physicalTapElapsedMs" to JsonPrimitive(checkNotNull(physicalTapElapsedMs)),
                        "density" to JsonPrimitive(density),"preTapRootBounds" to bounds(checkNotNull(physical.sources["root"]).original.rect),
                        "preTapListBounds" to bounds(checkNotNull(physical.sources["list"]).original.rect),"preTapFieldBounds" to bounds(pre.rect),
                        "focusReadyGeometry" to checkNotNull(physicalFocusAdmission).geometry,"armedGeometry" to checkNotNull(physicalArmedGeometry),
                        "armedLabelMode" to str(checkNotNull(physicalArmedLabelMode)),"armedPassiveActions" to (physicalArmedPassiveActions?:JsonNull),
                        "readbackElapsedMs" to JsonPrimitive(checkNotNull(physicalReadbackElapsed)),"readbackGeometry" to checkNotNull(physicalReadbackGeometry),
                        "readbackFieldBounds" to bounds(read.parent.rect),"readbackLabelBounds" to bounds(read.label.rect),
                        "readbackMode" to str(if(read.direct)"same-node"else "immediate-passive-child"),
                        "readbackPassiveActions" to (if(read.direct)JsonNull else passiveDragActionProof(read.label,effectiveField.literal))))
                }else proof
                return VerifiedWorkoutInput(effectiveField,pre,physicalProof,typedOrigin=checkNotNull(origin))
            }catch(e:Throwable){origin?.recycle();throw e}
            }finally{physicalHand?.recycle()}
        }
        fun hideIme(workout:Boolean=true){
            val deadline=SystemClock.elapsedRealtime()+5000L
            // A departing IME window and insets can be transiently different.
            // Wait naturally, and only send one physical Back for a genuinely
            // shown keyboard; never press Back on the underlying workout.
            if(workout)while(imeVisible()!=imeInsets()){
                check(SystemClock.elapsedRealtime()<deadline){"IME transition did not settle"}
                SystemClock.sleep(50)
            }
            if(imeVisible() && (!workout||imeInsets())) {
                // UiAutomator's pressBack also reports failure when no content
                // event follows within a second. Installed: inject the same one
                // key; the wait below is what proves the keyboard really left.
                check(if(accessibilityNavigation && !strictLocalInput)device.pressKeyCode(KeyEvent.KEYCODE_BACK) else device.pressBack()){"Real keyboard Back failed"}
            }
            waitReal((deadline-SystemClock.elapsedRealtime()).coerceAtLeast(1L)){!imeVisible() && (!workout || !imeInsets())}
        }
        // The sole local invalid501 input may have a positively rebound
        // current path/geometry and the real owned cursor handle while the
        // IME is shown. Keep that exact source through the ORIGINAL one
        // optional physical Back and clear-IME gate. All other callers
        // still use the original strict hideLocalTypedIme below.
        fun hideLocalInvalidLoadIme(input:VerifiedWorkoutInput,after:LocalInvalidAfterInput):JsonObject {
            val started=SystemClock.elapsedRealtime();val deadline=started+5000L
            val hand=after.hand;val edit=hand.edit;val kept=hand.sources;val window=hand.root.windowId;val fieldKey=LocalWorkoutField.THIRD_LOAD
            val quiet=if(edit==LocalLoadEdit.CORRECTION)LocalKeyboardAdmission.TypedClearStability(started)else null
            check(admittedVenue && accessibilityNavigation && !focusedDefault && !normalProbe &&
                input.key==fieldKey && input.pre.windowId==window && hand.expected.owner==uid && hand.expected.capture==capture &&
                hand.expected.exercise==0 && hand.expected.set==2 && hand.expected.duration==45L &&
                report[edit.inputReceipt]?.jsonObject?.get(edit.readbackFlag)==JsonPrimitive(true))
            val rootSource=checkNotNull(kept["root"]).source;val loadSource=checkNotNull(kept["load"]).source
            val navBefore=accessibilityActionCount;val physicalBefore=physicalRevealCount
            var attempted=false;var injected:Boolean?=null;var verified=false;var beforeShown:Boolean?=null
            var stage="pre-ime-readiness";var lastScope:JsonObject?=null;var lastClauses:JsonObject?=null
            val observations=mutableListOf<JsonObject>();var polls=0
            val labelCopies=mutableListOf<AccessibilityNodeInfo>()
            var heldLabel=after.readback.labelSource
            var heldPassive=after.readback.label.path!=after.readback.field.path
            data class Snap(val key:LocalInvalidBackKey,val shown:Boolean,val higher:JsonObject?,val focusPresent:Boolean,val finalClosure:Boolean)
            var confirmedBefore:Snap?=null;var confirmedAfter:Snap?=null
            fun remaining()=deadline-SystemClock.elapsedRealtime()
            fun scope(){
                val auth=app.auth.scope();val raw=app.database.draft(uid)
                val owner=auth==accessibilityScope && auth.uid==uid
                val rawEdit=raw==after.edited;val queue=app.database.pending(uid).isEmpty()
                val rawDefault=app.database.setting(uid,"rest.default.duration")=="10"
                val timer=app.timer.state()?.let{focusedTimeline(it,hand.expected)}==true
                val vm=onMain{a,v->listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===hand.window &&
                    a.window.decorView===hand.root.decor && a.window.decorView.windowToken===hand.root.token && v.editors.screen.value=="session",
                    v.state.account?.uid==uid && v.state.ownerGeneration==auth.generation,v.state.draft==after.edited,
                    v.state.restDefaultDuration==10L,v.state.rest?.let{focusedTimeline(it,hand.expected)}==true)}
                lastScope=obj("sameOwnerGeneration" to JsonPrimitive(owner),"rawExactEditOnly" to JsonPrimitive(rawEdit),
                    "queueUnchanged" to JsonPrimitive(queue),"rawDefaultTen" to JsonPrimitive(rawDefault),"rawTimeline" to JsonPrimitive(timer),
                    "vmResumedOwnedSessionWindow" to JsonPrimitive(vm[0]),"vmOwnerGeneration" to JsonPrimitive(vm[1]),
                    "vmExactEditOnly" to JsonPrimitive(vm[2]),"vmDefaultTen" to JsonPrimitive(vm[3]),"vmTimeline" to JsonPrimitive(vm[4]),
                    "navigationUnchanged" to JsonPrimitive(accessibilityActionCount==navBefore && physicalRevealCount==physicalBefore))
                check(owner && rawEdit && queue && rawDefault && timer && vm.all{it} &&
                    accessibilityActionCount==navBefore && physicalRevealCount==physicalBefore)
            }
            fun boundNative(root:LocalActivityImeRoot):LocalHandleParent=onMain{a,_->
                check(a.window===hand.window && a.window.decorView===root.decor && root.decor===hand.root.decor &&
                    root.token===hand.root.token && root.decor.windowToken===root.token && root.windowId==window)
                LocalHandleParent(root.decor,root.token,a.window)
            }
            fun actualFocus(expectFocus:Boolean,imeShown:Boolean):Boolean{
                val root=appRoot(imeShown,window)
                try{
                    refreshedDragNode(root,window,deadline);check(root==rootSource)
                    val focus=root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    try{
                        if(!expectFocus)return focus==null
                        if(focus==null)return false
                        refreshedDragNode(focus,window,deadline)
                        return focus==loadSource && focus.isFocused && focus.isEditable && focus.isVisibleToUser && focus.isEnabled &&
                            focus.text?.toString()==edit.after && focus.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT}
                    }finally{focus?.recycle()}
                }finally{root.recycle()}
            }
            fun note(kind:String,shape:JsonObject){
                polls++;lastClauses=shape.with("stage" to str(kind),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                    "scope" to checkNotNull(lastScope))
                if(observations.size<7)observations+=checkNotNull(lastClauses)
            }
            fun snapshot(requireClear:Boolean,finalArm:Boolean=false):Snap?{
                check(remaining()>0);scope()
                val native=checkNotNull(localActivityImeRoot(window));val parent=boundNative(native)
                val ime=localImeWindow()
                val shown=ime.shown==true && native.ime==true && ime.count==1 && ime.windowId!=null
                val clear=ime.shown==false && native.ime==false && ime.count==0 && ime.windowId==null
                if(!shown && !clear || requireClear && !clear){
                    note("IME_PENDING",obj("imeWindowShown" to (ime.shown?.let{JsonPrimitive(it)}?:JsonNull),
                        "imeInsetsShown" to (native.ime?.let{JsonPrimitive(it)}?:JsonNull),"imeWindowCount" to JsonPrimitive(ime.count)))
                    return null
                }
                if(shown)check(ime.windowId==after.readback.imeWindow){"Actual input IME identity changed before Back"}
                val direct=readRetainedDragSources(kept,window,deadline)
                var labelCopy:AccessibilityNodeInfo?=null
                try{
                    val enumeration=freshDragTree(kept,window,deadline,imeAllowed=shown,labelKind="load",labelField=fieldKey)
                    labelCopy=enumeration.repsChildLabel
                    val t=enumeration.tree;val own=t.windows.singleOrNull{it.id==window}
                    val keyboard=t.windows.singleOrNull{it.id==ime.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
                    val field=checkNotNull(enumeration.matches["load"]);val list=t.listNode()
                    val dir=checkNotNull(direct["load"])
                    val sameSources=dir.source==loadSource && checkNotNull(direct["root"]).node==enumeration.matches["root"] &&
                        checkNotNull(direct["list"]).node==enumeration.matches["list"] && enumeration.matches["list"]==list &&
                        dragExact(dir.node,field) && contained(dir.node.rect,list.rect) && contained(dir.node.rect,t.rootBounds)
                    val currentCoherent=sameSources && dir.node==field
                    val exactRole=dragRole(after.readback.field,field) && field.editable && field.enabled && field.visible &&
                        field.clickable && field.actionClick && !field.dismissable && !field.scrollable &&
                        field.postDragRole?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true && field.text==edit.after
                    val labels=t.nodes.filter{fieldKey.exact(it)};val label=labels.singleOrNull()
                    val directLabel=label!=null && label.path==field.path && label.desc==fieldKey.literal && label.rect==field.rect
                    val passive=label!=null && label.path.size==field.path.size+1 && label.path.dropLast(1)==field.path &&
                        label.desc==fieldKey.literal && label.rect==field.rect && label.visible && label.enabled && passiveDragLabel(label,fieldKey.literal)
                    val labelExact=directLabel || passive && labelCopy!=null &&
                        currentPassiveRepsLabel(dir.source,checkNotNull(labelCopy),checkNotNull(label),window,deadline,list.rect,true,fieldKey)
                    val focused=t.nodes.filter{it.focused}
                    val focusPresent=focused.size==1 && focused.single()==field && field.focused
                    val focusClear=focused.isEmpty() && !field.focused
                    val exactFocus=(focusPresent || clear && focusClear) && actualFocus(focusPresent,shown)
                    val noNested=t.nodes.none{it.visible && it.path.size>field.path.size && it.path.take(field.path.size)==field.path &&
                        (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)}
                    val positive=own!=null && contained(t.rootBounds,native.bounds) && contained(t.rootBounds,own.rect) &&
                        contained(list.rect,t.rootBounds) && contained(field.rect,list.rect) && contained(field.rect,t.rootBounds) &&
                        field.path.size>list.path.size && field.path.take(list.path.size)==list.path &&
                        field.rect.width()/density>=48f && field.rect.height()/density>=48f
                    val unique=own!=null && own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                        t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1
                    val clip=if(positive)visibleIntersection(field.rect,t.rootBounds,native.bounds,checkNotNull(own).rect,list.rect)else null
                    val siblingClear=clip!=null && t.nodes.none{it.visible && it.dismissable &&
                        field.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,clip)}
                    val higher=if(shown && clip!=null && own!=null && keyboard!=null)
                        nativeInputHigherRegion(t,own,keyboard,clip,parent)else null
                    val handleProof=shown && higher!=null && higher.clear && localHandleReadback(after.readback.handle,higher.handle)
                    // Clear-IME phase has NO popup exception, including
                    // the old handle. Require actual full field clearance.
                    val strictClear=clear && own!=null && t.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,field.rect)}
                    // The last higher-window proof is expensive. For the
                    // actual Back/no-key decision and final clear gate,
                    // re-read the ENTIRE retained current key afterwards;
                    // no cached geometry, label, or input focus can arm it.
                    val finalFacts=if(finalArm){
                        val reread=readRetainedDragSources(kept,window,deadline)
                        try{
                            val actual=checkNotNull(reread["load"])
                            val whole=checkNotNull(reread["root"]).node==enumeration.matches["root"] &&
                                checkNotNull(reread["list"]).node==list && actual.source==loadSource && actual.node==field
                            val sameLabel=if(directLabel)actual.source==loadSource && actual.node.desc==fieldKey.literal
                                else passive && labelCopy!=null && currentPassiveRepsLabel(actual.source,checkNotNull(labelCopy),
                                    checkNotNull(label),window,deadline,list.rect,true,fieldKey)
                            val currentFocus=actualFocus(focusPresent,shown)
                            listOf(whole,sameLabel,currentFocus)
                        }finally{reread.values.forEach{it.source.recycle()}}
                    }else listOf(true,true,true)
                    scope()
                    val freshNative=checkNotNull(localActivityImeRoot(window));val freshIme=localImeWindow()
                    val windows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                        Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                    val sameNative=LocalModalAdmission.sameNative(native.decor,native.token,freshNative.decor,freshNative.token) &&
                        boundNative(freshNative).window===parent.window && freshNative.bounds==native.bounds
                    val sameIme=freshNative.ime==shown && freshIme.shown==shown && freshIme.windowId==ime.windowId &&
                        freshIme.count==ime.count
                    val freshWindow=own!=null && windows.size<=64 && windows.map{it.id}.distinct().size==windows.size &&
                        windows.singleOrNull{it.id==window}==own &&
                        windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                        (if(shown)windows.singleOrNull{it.id==ime.windowId}==keyboard &&
                            windows.filter{it.id!=window && it.id!=ime.windowId && it.layer>own.layer && Rect.intersects(it.rect,field.rect)}.toSet()==
                            t.windows.filter{it.id!=window && it.id!=ime.windowId && it.layer>own.layer && Rect.intersects(it.rect,field.rect)}.toSet()
                         else windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,field.rect)})
                    val finalClosure=finalArm && LocalKeyboardAdmission.invalidLoadFinalBackArm(finalFacts[0],finalFacts[1],finalFacts[2],
                        sameNative && sameIme && freshWindow,remaining()>0L)
                    val ready=LocalKeyboardAdmission.invalidLoadBackReady(true,sameSources,currentCoherent,exactRole,exactFocus,
                        labels.size==1 && labelExact,noNested,positive,siblingClear,unique,shown,clear,handleProof,strictClear,sameNative && sameIme && freshWindow) &&
                        (!finalArm || finalClosure)
                    note(if(ready)"READY"else "NOT_READY",obj("sameRetainedSources" to JsonPrimitive(sameSources),
                        "coherentCurrentPathGeometry" to JsonPrimitive(currentCoherent),(if(edit==LocalLoadEdit.INVALID)"exactValue501AndRole"else "exactValue14AndRole") to JsonPrimitive(exactRole),
                        "exactActualFocusOrClear" to JsonPrimitive(exactFocus),"uniqueExactLabel" to JsonPrimitive(labels.size==1 && labelExact),
                        "noNestedActions" to JsonPrimitive(noNested),"fullOwnedGeometry" to JsonPrimitive(positive),
                        "siblingClear" to JsonPrimitive(siblingClear),"uniqueOwnWindow" to JsonPrimitive(unique),
                        "imeShown" to JsonPrimitive(shown),"imeClear" to JsonPrimitive(clear),"sameHandleOrAbsent" to JsonPrimitive(handleProof),
                        "strictClearHigher" to JsonPrimitive(strictClear),"higherProof" to (higher?.receipt?:JsonNull),
                        "freshNativeImeWindows" to JsonPrimitive(sameNative && sameIme && freshWindow),
                        "finalClosureRequested" to JsonPrimitive(finalArm),
                        "finalWholeRetainedKey" to (if(finalArm)JsonPrimitive(finalFacts[0])else JsonNull),
                        "finalCurrentLabelSource" to (if(finalArm)JsonPrimitive(finalFacts[1])else JsonNull),
                        "finalActualInputFocus" to (if(finalArm)JsonPrimitive(finalFacts[2])else JsonNull),
                        "finalClosure" to (if(finalArm)JsonPrimitive(finalClosure)else JsonNull),
                        "sameOriginalTapPath" to JsonPrimitive(field.path==input.pre.path),"sameOriginalTapRect" to JsonPrimitive(field.rect==input.pre.rect),
                        "fieldBounds" to bounds(field.rect),"listBounds" to bounds(list.rect)))
                    // No new action on transitional geometry. Current exact
                    // source, role, label, ownership and focus are not
                    // negotiable; failed freshness/higher/IME never arms.
                    check(sameSources && exactRole && exactFocus && labels.size==1 && labelExact && noNested &&
                        positive && siblingClear && unique && sameNative && (if(shown)handleProof else strictClear) &&
                        (!finalArm || finalFacts.all{it}))
                    if(!ready)return null
                    val actualLabel=if(directLabel)loadSource else checkNotNull(labelCopy)
                    val transition=LocalKeyboardAdmission.currentLabelTransition(heldLabel,actualLabel,heldPassive,passive,true,true)
                    check(transition!=LocalKeyboardAdmission.REJECTED){"Local invalid501 label source changed without actual representation transition"}
                    if(transition==LocalKeyboardAdmission.LABEL_CHANGED){
                        check(labelCopies.size<8)
                        heldLabel=AccessibilityNodeInfo.obtain(actualLabel).also{labelCopies+=it};heldPassive=passive
                    }
                    return Snap(LocalInvalidBackKey(Rect(native.bounds),checkNotNull(enumeration.matches["root"]),list,field,
                        checkNotNull(label),heldLabel,ime.windowId,higher?.handle),shown,higher?.receipt,focusPresent,finalClosure)
                }finally{labelCopy?.recycle();direct.values.forEach{it.source.recycle()}}
            }
            fun settle(){val left=remaining();check(left>0L);SystemClock.sleep(minOf(50L,left))}
            fun proof()=obj("mode" to str(if(attempted)"one-back-key"else if(beforeShown==false)"already-clear"else "unverified"),
                "stage" to str(if(verified)"verified"else stage),"beforeImeWindow" to (beforeShown?.let{JsonPrimitive(it)}?:JsonNull),
                "beforeImeInsets" to (beforeShown?.let{JsonPrimitive(it)}?:JsonNull),"keyAttempted" to JsonPrimitive(attempted),
                "keyInjected" to (injected?.let{JsonPrimitive(it)}?:JsonNull),"imeWindowAbsent" to JsonPrimitive(verified),
                "imeInsetsAbsent" to JsonPrimitive(verified),"sameOwnedWindowAndTimer" to JsonPrimitive(verified),
                "exactVisibleValueAfter" to JsonPrimitive(verified),"exactDraftValueBeforeAndAfter" to JsonPrimitive(verified),
                "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
            try{
                if(quiet!=null){
                    // Correction keeps the ordinary typed-input quiet
                    // requirement, but uses the exact same retained-source
                    // shown-IME proof and one physical Back as invalid501.
                    while(true){
                        check(remaining()>0L)
                        val first=snapshot(false)
                        if(first!=null && first.shown && !attempted){
                            quiet.observe(SystemClock.elapsedRealtime(),null,false)
                            val fresh=snapshot(false)
                            if(fresh!=null && fresh.key==first.key && fresh.shown && fresh.focusPresent){
                                scope()
                                val armed=snapshot(false,finalArm=true)
                                if(armed!=null && armed.key==fresh.key && armed.shown && armed.focusPresent && armed.finalClosure){
                                    check(!attempted && remaining()>0L)
                                    confirmedBefore=armed;beforeShown=true;stage="one-back-key";attempted=true
                                    injected=device.pressKeyCode(KeyEvent.KEYCODE_BACK)
                                    check(injected==true){"Actual correction keyboard Back failed"}
                                    stage="post-ime-verification"
                                }
                            }
                        }else if(first!=null && !first.shown && (attempted || !first.focusPresent)){
                            if(quiet.observe(SystemClock.elapsedRealtime(),first.key,true)){
                                scope()
                                val fresh=snapshot(true,finalArm=true)
                                if(fresh!=null && fresh.key==first.key && !fresh.shown && fresh.finalClosure &&
                                    (attempted || !fresh.focusPresent) && quiet.observe(SystemClock.elapsedRealtime(),fresh.key,true)){
                                    check(remaining()>0L)
                                    if(!attempted){check(!fresh.focusPresent);confirmedBefore=fresh;beforeShown=false}
                                    confirmedAfter=fresh
                                    break
                                }
                                quiet.observe(SystemClock.elapsedRealtime(),null,false)
                            }
                        }else quiet.observe(SystemClock.elapsedRealtime(),null,false)
                        settle()
                    }
                }else{
                while(true){
                    val first=snapshot(false)
                    val fresh=if(first!=null)snapshot(false)else null
                    if(first==null || fresh==null || first.key!=fresh.key || first.shown!=fresh.shown){settle();continue}
                    scope()
                    val armed=snapshot(false,finalArm=true)
                    if(armed==null || armed.key!=fresh.key || armed.shown!=fresh.shown){settle();continue}
                    check(armed.finalClosure && remaining()>0)
                    confirmedBefore=armed;beforeShown=armed.shown
                    check(remaining()>0)
                    if(armed.shown){
                        stage="one-back-key";attempted=true
                        injected=device.pressKeyCode(KeyEvent.KEYCODE_BACK)
                        check(injected==true){"Actual local invalid501 keyboard Back failed"}
                    }
                    break
                }
                stage="post-ime-verification"
                val left=remaining();check(left>0L)
                waitReal(left){
                    val first=snapshot(true)
                    val fresh=if(first!=null)snapshot(true,finalArm=true)else null
                    if(first!=null && fresh!=null && first.key==fresh.key && !fresh.shown && fresh.finalClosure){confirmedAfter=fresh;true}else false
                }
                }
                check(remaining()>=0);scope();check(remaining()>=0);verified=true
                val before=checkNotNull(confirmedBefore);val end=checkNotNull(confirmedAfter)
                check(attempted==before.shown && !end.shown && end.key.imeWindow==null && end.key.handle==null && before.finalClosure && end.finalClosure)
                val result=proof()
                val backReceipt=obj(
                    "sameRetainedSourceBeforeAndAfter" to JsonPrimitive(true),"currentReciprocalOwnedPaths" to JsonPrimitive(true),
                    edit.editBackFlag to JsonPrimitive(true),"sameNativeActivityAnd45Timeline" to JsonPrimitive(true),
                    "inputFocusRequiredWhenShown" to JsonPrimitive(true),"noAlternateInputFocusAfter" to JsonPrimitive(true),
                    "exactCurrentLabelSource" to JsonPrimitive(true),"strictClearAfterNoHigherException" to JsonPrimitive(true),
                    "sameAcceptedReadbackHandleOrAbsentBefore" to JsonPrimitive(true),"oneBackMaximum" to JsonPrimitive(true),
                    "wholeFinalKeyRefreshedAfterHigher" to JsonPrimitive(before.finalClosure && end.finalClosure),
                    "finalScopeAndNativeImeWindowsReproved" to JsonPrimitive(before.finalClosure && end.finalClosure),
                    "beforeImeShown" to JsonPrimitive(before.shown),"afterImeClear" to JsonPrimitive(true),
                    "beforeFocusPresent" to JsonPrimitive(before.focusPresent),"afterFocusPresent" to JsonPrimitive(end.focusPresent),
                    "keyAttempted" to JsonPrimitive(attempted),"keyInjected" to (injected?.let{JsonPrimitive(it)}?:JsonNull),
                    "elapsedMs" to checkNotNull(result["elapsedMs"]),"beforeBounds" to bounds(before.key.field.rect),
                    "beforeListBounds" to bounds(before.key.list.rect),"beforeRootBounds" to bounds(before.key.root.rect),
                    "afterBounds" to bounds(end.key.field.rect),"afterListBounds" to bounds(end.key.list.rect),
                    "afterRootBounds" to bounds(end.key.root.rect),"beforePathChangedFromTap" to JsonPrimitive(before.key.field.path!=input.pre.path),
                    "afterPathChangedFromTap" to JsonPrimitive(end.key.field.path!=input.pre.path),
                    "higherBeforeBack" to (before.higher?:JsonNull),"clearAfterHigherWindowAbsent" to JsonPrimitive(true))
                record(edit.stage+"-back-verified",edit.backReceipt to if(quiet!=null)backReceipt.with(
                    "stableClearMs" to JsonPrimitive(quiet.stableMs()),"stableClearObservations" to JsonPrimitive(quiet.observations()),
                    "noKeyRequiresActualNoFocus" to JsonPrimitive(!attempted && !before.focusPresent || attempted),
                    "actualBothImeClearFinal" to JsonPrimitive(true))else backReceipt)
                return result
            }catch(e:Throwable){
                runCatching{record(edit.stage+"-back-failed",(edit.backReceipt+"Failure") to proof().with(
                    "scope" to (lastScope?:JsonNull),"last" to (lastClauses?:JsonNull),"polls" to JsonPrimitive(polls),
                    "observations" to JsonArray(observations.toList())))}
                throw e
            }finally{labelCopies.forEach{it.recycle()}}
        }
        fun hideLocalTypedIme(input:VerifiedWorkoutInput,set:Int,load:Boolean,value:String,workoutWindow:Int):JsonObject {
            if(input.invalidAfter!=null){
                check(set==2 && load && value==input.invalidAfter.hand.edit.after && workoutWindow==input.pre.windowId)
                return hideLocalInvalidLoadIme(input,input.invalidAfter)
            }
            val origin=checkNotNull(input.typedOrigin)
            val physical=origin.physicalFirst
            check(admittedVenue && (accessibilityNavigation && physical==null || !accessibilityNavigation && physical!=null &&
                set==2 && (load && value=="14" && input.proof["physicalFirstLoadBinding"]?.jsonObject?.get("mode")==str("PHYSICAL_FIRST_LOAD14") ||
                    !load && value=="10" && input.proof["physicalFirstRepsBinding"]?.jsonObject?.get("mode")==str("PHYSICAL_FIRST_REPS10"))) &&
                !focusedDefault && !normalProbe && input.proof["preActionWholeRawVmOriginAndSource"]==JsonPrimitive(true) &&
                set==2 && input.pre.windowId==workoutWindow &&
                input.key==(if(load)LocalWorkoutField.THIRD_LOAD else LocalWorkoutField.THIRD_REPS) &&
                value==(if(load)"14" else "10"))
            val started=SystemClock.elapsedRealtime();val quiet=LocalKeyboardAdmission.TypedClearStability(started)
            val deadline=quiet.deadline
            check(origin.native.windowId==workoutWindow && origin.expected.owner==uid && origin.expected.capture==capture &&
                origin.expected.running && origin.defaultDuration in setOf(10L,12L))
            if(physical!=null)check(origin.expected.exercise==0 && origin.expected.set==1 && origin.expected.duration==12L &&
                origin.defaultDuration==12L && physical.navigationBefore==accessibilityActionCount && physical.physicalBefore==physicalRevealCount)
            val navBefore=accessibilityActionCount;val physicalBefore=physicalRevealCount
            fun remaining()=deadline-SystemClock.elapsedRealtime()
            var stage="pre-ime-readiness";var keyAttempted=false;var keyInjected:Boolean?=null
            var beforeShown:Boolean?=null;var beforeFocus:Boolean?=null;var postVerified=false
            var endFocus:Boolean?=null;var stableMs=0L;var stableObservations=0;var observationCount=0
            var scopeClauses:JsonObject?=null;var last:JsonObject?=null
            val observations=mutableListOf<JsonObject>()
            data class QuietKey(val root:Rect,val nativeBounds:Rect,val list:Rect,val own:Window,
                val field:FocusedWorkoutField,val imeId:Int?,val sameFocus:Boolean,val noFocus:Boolean,
                val physicalViewport:JsonObject?=null)
            data class Snap(val key:QuietKey,val decision:Int,val ime:LocalImeWindow,val imeInsets:Boolean)
            var beforeSnap:Snap?=null
            fun hardScope():Boolean{
                val auth=app.auth.scope()
                val rawDraft=app.database.draft(uid);val rawDraftAllowed=rawDraft==origin.before || rawDraft==origin.edited
                val owner=(if(physical!=null)auth==physical.auth else auth==accessibilityScope) && auth.uid==uid
                val queue=app.database.pending(uid).isEmpty()
                val default=app.database.setting(uid,"rest.default.duration")==origin.defaultDuration.toString()
                val timer=app.timer.state()?.let{focusedTimeline(it,origin.expected)}==true
                val vm=onMain{a,v->listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===origin.window &&
                    a.window.decorView===origin.native.decor && a.window.decorView.windowToken===origin.native.token &&
                    v.editors.screen.value=="session",v.state.account?.uid==uid && v.state.ownerGeneration==auth.generation,
                    v.state.draft==origin.before || v.state.draft==origin.edited,v.state.draft==origin.edited,
                    v.state.restDefaultDuration==origin.defaultDuration,v.state.rest?.let{focusedTimeline(it,origin.expected)}==true,
                    physical==null || !v.state.busy)}
                val nav=navBefore==accessibilityActionCount && physicalBefore==physicalRevealCount &&
                    (physical==null || physical.navigationBefore==accessibilityActionCount && physical.physicalBefore==physicalRevealCount)
                scopeClauses=obj("rawOwnerGeneration" to JsonPrimitive(owner),"rawDraftAllowed" to JsonPrimitive(rawDraftAllowed),
                    "rawDefaultUnchanged" to JsonPrimitive(default),"rawTimeline" to JsonPrimitive(timer),"wholeQueueEmpty" to JsonPrimitive(queue),
                    "vmOwnedResumedSessionWindow" to JsonPrimitive(vm[0]),"vmOwnerGeneration" to JsonPrimitive(vm[1]),
                    "vmDraftAllowed" to JsonPrimitive(vm[2]),"vmDefaultUnchanged" to JsonPrimitive(vm[4]),"vmTimeline" to JsonPrimitive(vm[5]),
                    "rawVmExactExpectedEditOnly" to JsonPrimitive(rawDraft==origin.edited && vm[3]),"navigationUnchanged" to JsonPrimitive(nav))
                check(owner && rawDraftAllowed && default && timer && queue && vm[0] && vm[1] && vm[2] && vm[4] && vm[5] && vm[6] && nav)
                return rawDraft==origin.edited && vm[3]
            }
            fun sameNative(root:LocalActivityImeRoot)=LocalModalAdmission.sameNative(origin.native.decor,origin.native.token,root.decor,root.token) &&
                root.windowId==workoutWindow && onMain{a,_->a.window===origin.window && a.window.decorView===root.decor &&
                    root.decor.windowToken===root.token}
            fun actualField(t:Tree,field:FocusedWorkoutField)=actualOrdinaryTypedField(t,field,origin,input.pre,input.key,value,deadline)
            fun note(clauses:JsonObject):Snap?{
                observationCount++
                last=clauses.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"scope" to (scopeClauses?:JsonNull))
                if(observations.size<7)observations+=checkNotNull(last)
                return null
            }
            fun observe():Snap?{
                check(remaining()>0L)
                val rawVm=hardScope()
                val native=localActivityImeRoot(workoutWindow)
                val ime=localImeWindow()
                val nativeExact=native!=null && sameNative(native)
                val shown=ime.shown==true && ime.count==1 && ime.windowId!=null && native?.ime==true
                val clear=ime.shown==false && ime.count==0 && ime.windowId==null && native?.ime==false
                val signals=obj("sameNativeActivityRootTokenWindow" to JsonPrimitive(nativeExact),
                    "imeWindowShown" to (ime.shown?.let{JsonPrimitive(it)}?:JsonNull),
                    "imeInsetsShown" to (native?.ime?.let{JsonPrimitive(it)}?:JsonNull),"imeWindowCount" to JsonPrimitive(ime.count),
                    "imeIdentityPresent" to JsonPrimitive(ime.windowId!=null),"bothShown" to JsonPrimitive(shown),
                    "bothClear" to JsonPrimitive(clear),"rawVmExactExpectedEdit" to JsonPrimitive(rawVm))
                if(!nativeExact || !shown && !clear || !rawVm)return note(signals.with("reason" to str("NATIVE_IME_OR_EDIT_PENDING")))
                val bound=checkNotNull(native)
                val t=runCatching{tree(true,workoutWindow,postDragRoles=true)}.getOrNull()
                    ?:return note(signals.with("reason" to str("OWNED_TREE_PENDING")))
                val field=runCatching{if(physical!=null)t.physicalImeField(input.key,input.pre,requireFocus=shown)
                    else t.focusedWorkoutField(input.key,input.pre,requireFocus=shown)}.getOrNull()
                val own=t.windows.singleOrNull{it.id==workoutWindow}
                val keyboard=t.windows.singleOrNull{it.id==ime.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
                val list=runCatching{t.listNode()}.getOrNull()
                val geometry=field!=null && own!=null && list!=null && contained(t.rootBounds,bound.bounds) &&
                    contained(t.rootBounds,own.rect) && contained(list.rect,t.rootBounds) && contained(field.parent.rect,list.rect) &&
                    own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                    t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                    (if(shown)keyboard!=null else keyboard==null)
                if(!geometry)return note(signals.with("reason" to str("STRICT_ORIGINAL_TARGET_PENDING"),
                    "exactField" to JsonPrimitive(field!=null),"strictGeometry" to JsonPrimitive(geometry)))
                val exact=checkNotNull(field)
                val viewport=if(physical!=null)runCatching{physicalViewport(t,exact,keyboard)}.getOrNull()else null
                if(physical!=null && viewport==null)return note(signals.with("reason" to str("PHYSICAL_IME_VIEWPORT_PENDING")))
                val actual=runCatching{actualField(t,exact)}.getOrNull()
                val exactSource=actual?.let{it.sameSource && it.exactRoleAndLabel}==true
                val sameFocus=actual?.sameFocus==true;val noFocus=actual?.noFocus==true
                val draftReproof=hardScope()
                // Re-observe the native IME and actual window metadata
                // AFTER the complete field/source/focus and raw/VM scope.
                val latestNative=localActivityImeRoot(workoutWindow);val latestIme=localImeWindow()
                val latestWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                    Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                val ownerWindow=checkNotNull(own)
                val fresh=latestNative!=null && sameNative(latestNative) && latestNative.bounds==bound.bounds &&
                    latestNative.ime==bound.ime && latestIme==ime &&
                    latestWindows.size<=64 && latestWindows.map{it.id}.distinct().size==latestWindows.size &&
                    latestWindows.singleOrNull{it.id==workoutWindow}==ownerWindow &&
                    latestWindows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                    (if(shown)latestWindows.singleOrNull{it.id==ime.windowId}==keyboard else true) &&
                    latestWindows.none{it.id!=ownerWindow.id && it.layer>ownerWindow.layer && Rect.intersects(it.rect,exact.parent.rect)}
                val decision=LocalKeyboardAdmission.typedImeDecision(ime.shown,bound.ime,ime.count,ime.windowId!=null,
                    exactSource && draftReproof && fresh,sameFocus,noFocus,keyAttempted)
                note(signals.with("reason" to str(when(decision){
                    LocalKeyboardAdmission.BACK->"EXACT_BOUND_IME_SHOWN"
                    LocalKeyboardAdmission.CLEAR->"EXACT_CLEAR_CANDIDATE"
                    else->"NO_ACTION_PENDING_OR_FOCUS"
                }),"sameActedSourceAndExactRoleLabel" to JsonPrimitive(exactSource),"actualSameInputFocus" to JsonPrimitive(sameFocus),
                    "actualNoInputFocus" to JsonPrimitive(noFocus),"strictOriginalGeometry" to JsonPrimitive(true),
                    "wholeRawVmScopeReproved" to JsonPrimitive(draftReproof),"freshNativeImeWindows" to JsonPrimitive(fresh)))
                if(decision==LocalKeyboardAdmission.UNKNOWN)return null
                return Snap(QuietKey(Rect(t.rootBounds),Rect(bound.bounds),Rect(checkNotNull(list).rect),ownerWindow,
                    exact,ime.windowId,sameFocus,noFocus,viewport),decision,ime,checkNotNull(bound.ime))
            }
            fun proof(completedElapsed:Long?=null)=obj("mode" to str(when{
                keyAttempted->"one-back-key";beforeShown==false->"already-clear";else->"unverified"
            }),"stage" to str(stage),"beforeImeWindow" to (beforeShown?.let{JsonPrimitive(it)}?:JsonNull),
                "beforeImeInsets" to (beforeShown?.let{JsonPrimitive(it)}?:JsonNull),"keyAttempted" to JsonPrimitive(keyAttempted),
                "keyInjected" to (keyInjected?.let{JsonPrimitive(it)}?:JsonNull),"imeWindowAbsent" to JsonPrimitive(postVerified),
                "imeInsetsAbsent" to JsonPrimitive(postVerified),"sameOwnedWindowAndTimer" to JsonPrimitive(postVerified),
                "exactVisibleValueAfter" to JsonPrimitive(postVerified),"exactDraftValueBeforeAndAfter" to JsonPrimitive(postVerified),
                "elapsedMs" to JsonPrimitive(completedElapsed?:SystemClock.elapsedRealtime()-started))
            try{
                while(true){
                    check(remaining()>0L)
                    val snap=observe()
                    if(snap!=null && snap.decision==LocalKeyboardAdmission.BACK){
                        quiet.observe(SystemClock.elapsedRealtime(),null,false)
                        val armed=observe()
                        if(armed!=null && armed==snap && armed.decision==LocalKeyboardAdmission.BACK){
                            check(!keyAttempted && armed.key.sameFocus && !armed.key.noFocus && armed.key.imeId!=null && remaining()>0L)
                            beforeSnap=armed;beforeShown=true;beforeFocus=true;stage="one-back-key";keyAttempted=true
                            keyInjected=device.pressKeyCode(KeyEvent.KEYCODE_BACK)
                            check(keyInjected==true){"Actual keyboard Back key injection failed"}
                            stage="post-ime-verification"
                        }
                    }else if(snap!=null && snap.decision==LocalKeyboardAdmission.CLEAR){
                        if(quiet.observe(SystemClock.elapsedRealtime(),snap.key,true)){
                            val fresh=observe()
                            if(fresh!=null && fresh==snap && fresh.decision==LocalKeyboardAdmission.CLEAR &&
                                quiet.observe(SystemClock.elapsedRealtime(),fresh.key,true)){
                                check(remaining()>0L && fresh.key.imeId==null &&
                                    (fresh.key.noFocus || keyAttempted && fresh.key.sameFocus))
                                if(!keyAttempted){check(fresh.key.noFocus);beforeSnap=fresh;beforeShown=false;beforeFocus=false}
                                val initial=checkNotNull(beforeSnap)
                                endFocus=fresh.key.sameFocus;stableMs=quiet.stableMs();stableObservations=quiet.observations()
                                val completed=SystemClock.elapsedRealtime()-started
                                check(completed<=5000L)
                                postVerified=true;stage="verified"
                                val result=proof(completed)
                                return result.with("ordinaryTypedImeStability" to obj(
                                    "sameActedEditableAndRoot" to JsonPrimitive(true),"sameNativeActivityRootTokenWindow" to JsonPrimitive(true),
                                    "preActionWholeRawVmOriginAndSource" to checkNotNull(input.proof["preActionWholeRawVmOriginAndSource"]),
                                    "exactWholeRawVmEditOnly" to JsonPrimitive(true),"sameOwnerCaptureTimelineDefaultQueue" to JsonPrimitive(true),
                                    (if(physical!=null)"sameRetainedOriginalFieldPathAndCurrentGeometryRole" else "strictOriginalFieldPathGeometryRole") to JsonPrimitive(true),
                                    "actualUniqueInputFocusOrAbsent" to JsonPrimitive(true),
                                    "freshActualImeWindowInsetsMetadata" to JsonPrimitive(true),"finalClearKeyReproved" to JsonPrimitive(true),
                                    "oneBackMaximum" to JsonPrimitive(true),"noAdditionalNavigation" to JsonPrimitive(true),
                                    "beforeFocusOnActedField" to JsonPrimitive(checkNotNull(beforeFocus)),
                                    "afterFocusOnActedField" to JsonPrimitive(checkNotNull(endFocus)),"beforeBoundImeShown" to JsonPrimitive(checkNotNull(beforeShown)),
                                    "beforeNoInputFocus" to JsonPrimitive(initial.key.noFocus),"afterNoInputFocus" to JsonPrimitive(fresh.key.noFocus),
                                    "beforeImeWindowCount" to JsonPrimitive(initial.ime.count),"beforeImeIdPresent" to JsonPrimitive(initial.ime.windowId!=null),
                                    "afterImeWindowCount" to JsonPrimitive(fresh.ime.count),"afterImeIdPresent" to JsonPrimitive(fresh.ime.windowId!=null),
                                    "afterImeWindowShown" to JsonPrimitive(checkNotNull(fresh.ime.shown)),"afterImeInsetsShown" to JsonPrimitive(fresh.imeInsets),
                                    "stableClearMs" to JsonPrimitive(stableMs),"stableClearObservations" to JsonPrimitive(stableObservations),
                                    "elapsedMs" to checkNotNull(result["elapsedMs"])).let{receipt->
                                        if(physical==null)receipt else receipt.with("physicalImeViewport" to obj(
                                            "before" to checkNotNull(initial.key.physicalViewport),"after" to checkNotNull(fresh.key.physicalViewport)))
                                    })
                            }
                            quiet.observe(SystemClock.elapsedRealtime(),null,false)
                        }
                    }else quiet.observe(SystemClock.elapsedRealtime(),null,false)
                    val left=remaining();check(left>0L);SystemClock.sleep(minOf(50L,left))
                }
            }catch(e:Throwable){
                runCatching{record("local-typed-ime-failed","localTypedImeFailure" to proof().with(
                    "scope" to (scopeClauses?:JsonNull),"last" to (last?:JsonNull),"observations" to JsonArray(observations),
                    "observationCount" to JsonPrimitive(observationCount),"stableClearMs" to JsonPrimitive(quiet.stableMs()),
                    "stableClearObservations" to JsonPrimitive(quiet.observations())))}
                throw e
            }
        }
        // The end-of-rest alert drops over the pinned controls for a few
        // seconds, as any Android alert, and takes a touch meant for them. A
        // person lets it leave. Only the installed journey waits; still one tap.
        fun alertDue(rest:RestState)=rest.startEpoch+rest.duration*1000-rest.accumulated
        var replacedAlertDue:Long?=null
        fun clearOfAlert(){
            if(strictLocalInput)return
            val started=SystemClock.elapsedRealtime()
            while(true){
                val now=System.currentTimeMillis();val due=app.timer.state()?.takeIf{it.running}?.let{alertDue(it)}
                if((due==null || now !in due-1500..due+6000) && replacedAlertDue?.let{now in it..it+3000}!=true)break
                check(SystemClock.elapsedRealtime()-started<9000){"End-of-rest alert did not leave"}
                SystemClock.sleep(50)
            }
            val waited=SystemClock.elapsedRealtime()-started
            if(waited>=50)report=report.with("installedAlertWaitsMs" to JsonArray((report["installedAlertWaitsMs"]?.jsonArray?:JsonArray(emptyList()))+JsonPrimitive(waited)))
        }
        fun menu(value:String){clearOfAlert();click(button("Opciones de descanso"));click(button(value),modal=true)}
        fun typeLocalFocusedDefault(windowId:Int,expected:RestState,integratedDefault:Boolean=false,integratedOverride:Boolean=false):DefaultModalImeRoot?{
            if(integratedOverride)check(!integratedDefault && !focusedDefault && !normalProbe && accessibilityNavigation && admittedVenue &&
                expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running)
            else check(accessibilityNavigation && admittedVenue && expected.set==1 && expected.duration==12L &&
                (focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe))
            val stagePrefix=if(integratedOverride)"integrated-override"else if(integratedDefault)"integrated-default"else "focused-default"
            val receiptPrefix=if(integratedOverride)"integratedOverride"else if(integratedDefault)"integratedDefault"else "focusedDefault"
            // The integrated DEFAULT_SAVE starts after the exact third
            // 14/10 edit. Freeze the entire actual draft, not only labels.
            val frozenIntegratedDraft=if(integratedDefault || integratedOverride)draft()else null
            val integratedNavigationBefore=accessibilityActionCount;val integratedRevealBefore=physicalRevealCount
            val mode=if(integratedOverride)LocalModalAdmission.Mode.OVERRIDE else LocalModalAdmission.Mode.DEFAULT_SAVE
            val beforeValue=if(integratedOverride)"10"else "12";val requestedValue=if(integratedOverride)"45"else "10"
            val selector=button(mode.confirm)
            var scopeClauses:JsonObject?=null;var integratedScopeClauses:JsonObject?=null
            val integrated=integratedDefault || integratedOverride
            // Only the two integrated modal inputs may see one legitimate
            // autonomous expiry write. No action or additional waiting is
            // authorized by this fence; every other draft change stays fatal.
            var integratedBaseline=frozenIntegratedDraft
            var priorCompleteScheduled=false
            var lockedExpiryTimer:RestState?=null;var lockedAlertPostTime:Long?=null
            var expiryTransition:JsonObject?=null;var expiryDiagnostic:JsonObject?=null
            var subsequentLockedScopes=0
            val dueElapsed=expected.startElapsed+expected.duration*1000-expected.accumulated
            val dueEpoch=expected.startEpoch+expected.duration*1000-expected.accumulated
            val notifiedExpected=expected.copy(notified=true,scheduled=false)
            fun activeRest(d:JsonObject?):JsonElement?=
                (((d?.get("exercises") as? JsonArray)?.getOrNull(expected.exercise) as? JsonObject)
                    ?.get("sets") as? JsonArray)?.getOrNull(expected.set)?.let{(it as? JsonObject)?.get("rest")}
            // Bounded redacted classification: no keys, values, identifiers
            // or arbitrary tree/draft text are written to the evidence.
            fun changedFields(a:JsonElement?,b:JsonElement?,left:Int=8,depth:Int=0):Int{
                if(a==b || left==0)return 0
                if(depth>=12)return left
                var count=0
                when{
                    a is JsonObject && b is JsonObject->for(key in a.keys+b.keys){
                        count+=changedFields(a[key],b[key],left-count,depth+1);if(count==left)break
                    }
                    a is JsonArray && b is JsonArray && a.size==b.size->for(i in a.indices){
                        count+=changedFields(a[i],b[i],left-count,depth+1);if(count==left)break
                    }
                    else->return 1
                }
                return count
            }
            fun recordModalScope(stage:String,entry:Pair<String,JsonElement>,failure:Boolean=false){
                val extra=if(failure)expiryDiagnostic?.let{(receiptPrefix+"ExpiryDraftDiagnostic") to it}
                else expiryTransition?.let{(receiptPrefix+"ExpiryDraftTransition") to
                    it.with("subsequentLockedScopeChecks" to JsonPrimitive(subsequentLockedScopes),
                        "lockedThroughLastCompleteScope" to JsonPrimitive(true))}
                if(extra==null)record(stage,entry)else record(stage,entry,extra)
            }
            data class ModalScopeVm(val clauses:List<Boolean>,val draft:JsonObject?,val timer:RestState?,val pendingEmpty:Boolean)
            fun hardScope(){
                scopeClauses=null;integratedScopeClauses=null
                // RestTimer.state/due/restore use the same synchronized
                // monitor. Bracket ALL integrated draft/VM/alert reads so a
                // partially published deliverDue cannot mint a transition.
                val timerBefore=if(integrated)app.timer.state()else null
                val scope=app.auth.scope()
                val rawOwner=scope==accessibilityScope && scope.uid==uid
                val rawDefault=app.database.setting(uid,"rest.default.duration")==mode.defaultBefore.toString()
                val rawCurrent=draft()
                // The first raw draft is the earliest changed publication
                // being proved. Later scope work must never enlarge its
                // possible measured-seconds interval.
                val rawDraftObservedElapsed=if(integrated)SystemClock.elapsedRealtime()else -1L
                val rawDraft=rawCurrent.let{it["captureId"]==str(capture) && it["userId"]==str(uid) && it["routineId"]==str(routine) && it["submitted"]==JsonPrimitive(false)}
                val rawTimeline=(if(integrated)timerBefore else app.timer.state())?.let{focusedTimeline(it,expected)}==true
                val (vm,vmDraft,vmTimer,vmQueueEmpty)=onMain{a,v->val state=v.state
                    val base=listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && v.editors.screen.value=="session",
                    state.account?.uid==uid && state.ownerGeneration==scope.generation,state.restDefaultDuration==mode.defaultBefore,
                    state.draft?.let{it["captureId"]==str(capture) && it["userId"]==str(uid) && it["routineId"]==str(routine) && it["submitted"]==JsonPrimitive(false)}==true,
                    state.rest?.let{focusedTimeline(it,expected)}==true)
                    ModalScopeVm(base,if(integrated)state.draft else null,if(integrated)state.rest else null,
                        !integrated || state.pending.isEmpty())}
                scopeClauses=obj("rawOwnerGeneration" to JsonPrimitive(rawOwner),"rawDefault" to JsonPrimitive(rawDefault),
                    "rawDraftScope" to JsonPrimitive(rawDraft),"rawTimeline" to JsonPrimitive(rawTimeline),
                    "vmResumedSession" to JsonPrimitive(vm[0]),"vmOwnerGeneration" to JsonPrimitive(vm[1]),
                    "vmDefault" to JsonPrimitive(vm[2]),"vmDraftScope" to JsonPrimitive(vm[3]),"vmTimeline" to JsonPrimitive(vm[4]))
                if(integrated){
                    val rows=((rawCurrent["exercises"] as? JsonArray)?.singleOrNull() as? JsonObject)?.get("sets") as? JsonArray
                    val third=rows?.getOrNull(2) as? JsonObject
                    val exactThird=rows?.size==3 && third?.get("weight")==str("14") && third?.get("reps")==str("10")
                    val databaseDraft=app.database.draft(uid)
                    val queueEmpty=app.database.pending(uid).isEmpty()
                    val noNavigation=accessibilityActionCount==integratedNavigationBefore && physicalRevealCount==integratedRevealBefore
                    val ownAlerts=app.getSystemService(NotificationManager::class.java).activeNotifications.filter{
                        it.id==42 && it.packageName==app.packageName}
                    val ownUntagged=ownAlerts.singleOrNull()?.let{it.tag==null}==true
                    val alert=ownAlerts.singleOrNull()?.takeIf{
                        LocalKeyboardAdmission.modalExpiryAlert(ownAlerts.size,it.notification.channelId,it.tag)}
                    val sameBoot=app.timer.boot()==expected.boot
                    val timerAfter=app.timer.state()
                    val timerAfterObservedElapsed=SystemClock.elapsedRealtime()
                    val rawTimelineAfter=timerAfter?.let{focusedTimeline(it,expected)}==true
                    val rawTimelineBoth=LocalKeyboardAdmission.modalExpiryTimeline(rawTimeline,rawTimelineAfter)
                    val clockOrder=timerAfterObservedElapsed>=rawDraftObservedElapsed
                    scopeClauses=checkNotNull(scopeClauses).with("rawTimeline" to JsonPrimitive(rawTimelineBoth))
                    val rawVmSame=rawCurrent==vmDraft && rawCurrent==databaseDraft
                    val basePass=rawOwner && rawDefault && rawDraft && rawTimelineBoth && clockOrder && vm.all{it}
                    val oldScope=basePass && exactThird && queueEmpty && noNavigation
                    val sameOwnerAfter=app.auth.scope()==scope
                    val strictScope=oldScope && sameOwnerAfter && vmQueueEmpty
                    val before=checkNotNull(integratedBaseline)
                    val draftFrozen=rawCurrent==before && databaseDraft==before && vmDraft==before
                    val exactMode=expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.running &&
                        expected.scheduled && !expected.notified &&
                        (integratedDefault && !integratedOverride && expected.set==1 && expected.duration==12L ||
                         integratedOverride && !integratedDefault && expected.set==2 && expected.duration==10L)
                    val exactNewBracket=timerBefore==notifiedExpected && timerAfter==notifiedExpected
                    val exactNewVm=vmTimer==notifiedExpected
                    val observedLate=rawDraftObservedElapsed-dueElapsed
                    val bracketLate=timerAfterObservedElapsed-dueElapsed
                    val alertLate=alert?.let{it.postTime-dueEpoch}
                    val exactAlert=alert!=null && alertLate!=null && alertLate in 0L..5000L
                    // Preserve the actual failing original clauses before
                    // attempting any exceptional positive admission.
                    integratedScopeClauses=obj("sameFrozenRawDraft" to JsonPrimitive(rawCurrent==before && databaseDraft==before),
                        "sameFrozenVmDraft" to JsonPrimitive(vmDraft==before),"sameRawVmDraft" to JsonPrimitive(vmDraft==rawCurrent),
                        "exactThirdLoad14Reps10" to JsonPrimitive(exactThird),"queueEmpty" to JsonPrimitive(queueEmpty),
                        "navigationUnchanged" to JsonPrimitive(noNavigation),"rawOwnerDefaultTimelineAndVmScope" to JsonPrimitive(basePass))
                    val locked=lockedExpiryTimer
                    if(locked!=null || !draftFrozen){
                        val oldZero=activeRest(before)==str("00:00")
                        val changedRest=activeRest(rawCurrent)
                        val actualRestChanged=changedRest!=null && changedRest!=activeRest(before)
                        val literal=(changedRest as? JsonPrimitive)?.takeIf{it.isString}?.content
                        val onlyActiveRest=literal!=null && actualRestChanged &&
                            runCatching{rawCurrent==es.codeoverdose.gym.domain.Capture.editSet(before,expected.exercise,expected.set,"rest",literal)}.getOrDefault(false)
                        val fieldCount=changedFields(before,rawCurrent)
                        val candidateSeconds=if(locked==null)LocalKeyboardAdmission.modalExpiryCandidates(
                            expected.duration,expected.accumulated,observedLate,bracketLate,alertLate?:-1L)else LongArray(0)
                        // Independently use the actual production elapsed
                        // formula/floor. The finite candidate interval is
                        // at most seven integers, never parsed arbitrary text.
                        val sourceBounds=candidateSeconds.isNotEmpty() &&
                            candidateSeconds.first()==expected.elapsed(dueElapsed-100L,dueEpoch-100L,expected.boot)/1000L &&
                            candidateSeconds.last()==expected.elapsed(rawDraftObservedElapsed,dueEpoch+observedLate,expected.boot)/1000L
                        val matches=if(sourceBounds && oldZero && onlyActiveRest && fieldCount==1 && rawVmSame)
                            candidateSeconds.filter{seconds->
                                val value=es.codeoverdose.gym.domain.elapsedText(seconds)
                                value!="00:00" && runCatching{rawCurrent==es.codeoverdose.gym.domain.Capture.editSet(
                                    before,expected.exercise,expected.set,"rest",value)}.getOrDefault(false)
                            }else emptyList()
                        val lockIntact=locked!=null && timerBefore==locked && timerAfter==locked && vmTimer==locked &&
                            sameBoot && strictScope && draftFrozen && rawVmSame && alert!=null && alert.postTime==lockedAlertPostTime
                        expiryDiagnostic=obj("diagnosticOnly" to JsonPrimitive(true),"mode" to str(mode.name),
                            "priorCompleteScheduledNoAlert" to JsonPrimitive(priorCompleteScheduled),
                            "exactMode" to JsonPrimitive(exactMode),"sameExactNewRawTimerBracket" to JsonPrimitive(exactNewBracket),
                            "sameExactNewVmTimer" to JsonPrimitive(exactNewVm),"sameBoot" to JsonPrimitive(sameBoot),
                            "sameRawTimelineAfter" to JsonPrimitive(rawTimelineAfter),"rawBeforeBracketClockOrder" to JsonPrimitive(clockOrder),
                            "scopeAndOwnerUnchanged" to JsonPrimitive(strictScope),"rawVmQueueEmpty" to JsonPrimitive(queueEmpty && vmQueueEmpty),
                            "rawDatabaseVmMatch" to JsonPrimitive(rawVmSame),"oldActiveRestZero" to JsonPrimitive(oldZero),
                            "activeRestChanged" to JsonPrimitive(actualRestChanged),"onlyActiveRestChanged" to JsonPrimitive(onlyActiveRest),
                            "differentFieldCountCappedAt8" to JsonPrimitive(fieldCount),"ownAlertCountCappedAt2" to JsonPrimitive(minOf(2,ownAlerts.size)),
                            "exactOwnRestDoneAlert" to JsonPrimitive(exactAlert),"ownAlertUntagged" to JsonPrimitive(ownUntagged),
                            "observerLateMs" to JsonPrimitive(observedLate.coerceIn(-1L,5001L)),
                            "bracketLateMs" to JsonPrimitive(bracketLate.coerceIn(-1L,5001L)),
                            "alertLateMs" to (alertLate?.let{JsonPrimitive(it.coerceIn(-1L,5001L))}?:JsonNull),
                            "sourceCandidateBounds" to JsonPrimitive(sourceBounds),"candidateCount" to JsonPrimitive(candidateSeconds.size),
                            "matchingCandidateCount" to JsonPrimitive(matches.size),"priorRebase" to JsonPrimitive(locked!=null),
                            "lockedScopeIntact" to JsonPrimitive(lockIntact))
                        if(locked!=null){
                            check(lockIntact){"Integrated expiry draft lock changed"}
                            subsequentLockedScopes=minOf(255,subsequentLockedScopes+1)
                        }else{
                            check(LocalKeyboardAdmission.modalExpiryAdmission(priorCompleteScheduled,exactMode,exactNewBracket,exactNewVm,
                                sameBoot,strictScope,rawVmSame,oldZero,actualRestChanged && onlyActiveRest && fieldCount==1,
                                exactAlert,sourceBounds,candidateSeconds.size,matches.size)){"Integrated draft changed without exact autonomous expiry proof"}
                            // Every current draft publication equals exactly
                            // one production editSet result. Lock both the
                            // new timer and actual alert; no second rebase.
                            integratedBaseline=rawCurrent
                            lockedExpiryTimer=checkNotNull(timerAfter);lockedAlertPostTime=checkNotNull(alert).postTime
                            expiryTransition=obj("mode" to str(mode.name),"setIndex" to JsonPrimitive(expected.set),
                                "durationSeconds" to JsonPrimitive(expected.duration),"priorCompleteScheduledNoAlert" to JsonPrimitive(true),
                                "sameExactNewRawTimerBracket" to JsonPrimitive(true),"sameExactNewVmTimer" to JsonPrimitive(true),
                                "sameRawTimelineAfter" to JsonPrimitive(rawTimelineAfter),"rawBeforeBracketClockOrder" to JsonPrimitive(clockOrder),
                                "sameBoot" to JsonPrimitive(true),"scopeAndOwnerUnchanged" to JsonPrimitive(true),"rawVmQueueEmpty" to JsonPrimitive(true),
                                "rawDatabaseVmMatch" to JsonPrimitive(true),"oldActiveRestZero" to JsonPrimitive(true),
                                "onlyActiveRestChanged" to JsonPrimitive(true),"differentFieldCount" to JsonPrimitive(fieldCount),
                                "exactOwnRestDoneAlert" to JsonPrimitive(true),"ownAlertUntagged" to JsonPrimitive(ownUntagged),
                                "observerLateMs" to JsonPrimitive(observedLate),"bracketLateMs" to JsonPrimitive(bracketLate),
                                "alertLateMs" to JsonPrimitive(checkNotNull(alertLate)),"sourceCandidateBounds" to JsonPrimitive(true),
                                "lowerMeasuredSeconds" to JsonPrimitive(candidateSeconds.first()),"upperMeasuredSeconds" to JsonPrimitive(candidateSeconds.last()),
                                "candidateCount" to JsonPrimitive(candidateSeconds.size),"matchingCandidateCount" to JsonPrimitive(matches.size),
                                "measuredSeconds" to JsonPrimitive(matches.single()),"oneRebase" to JsonPrimitive(true))
                            priorCompleteScheduled=false
                        }
                    }
                    val frozen=checkNotNull(integratedBaseline)
                    val rawFrozen=rawCurrent==frozen && databaseDraft==frozen
                    val vmFrozen=vmDraft==frozen
                    integratedScopeClauses=obj("sameFrozenRawDraft" to JsonPrimitive(rawFrozen),
                        "sameFrozenVmDraft" to JsonPrimitive(vmFrozen),"sameRawVmDraft" to JsonPrimitive(vmDraft==rawCurrent),
                        "exactThirdLoad14Reps10" to JsonPrimitive(exactThird),"queueEmpty" to JsonPrimitive(queueEmpty),
                        "navigationUnchanged" to JsonPrimitive(noNavigation),"rawOwnerDefaultTimelineAndVmScope" to JsonPrimitive(basePass))
                    check(rawFrozen && vmFrozen && vmDraft==rawCurrent && oldScope)
                    // The last complete frozen sample alone can arm a
                    // transition. No inferred notification or partial VM.
                    if(lockedExpiryTimer==null)priorCompleteScheduled=exactMode && strictScope && sameBoot &&
                        timerBefore==expected && timerAfter==expected && vmTimer==expected && ownAlerts.isEmpty()
                }
                check(rawOwner && rawDefault && rawDraft && rawTimeline && vm.all{it})
            }
            fun content(t:Tree):Node?{
                val titles=t.nodes.filter{it.visible && it.text==mode.title}
                val fields=t.nodes.filter{it.visible && it.editable}
                val confirms=t.nodes.filter{it.visible && selector(it)}
                val cancels=t.nodes.filter{it.visible && (it.text=="Cancelar" || it.desc=="Cancelar")}
                check(titles.size<=1 && fields.size<=1 && confirms.size<=1 && cancels.size<=1){"Ambiguous local default input"}
                val valid=if(integratedOverride)LocalKeyboardAdmission.overrideContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)
                else LocalKeyboardAdmission.defaultContent(titles.size,fields.size,confirms.size,cancels.size,fields.singleOrNull()?.text)
                if(!valid)return null
                return fields.single().takeIf{it.visible && it.enabled && it.editable && contained(it.rect,t.rootBounds)}
            }
            // Replace the generic active-window field click only in this
            // local DEFAULT_SAVE scenario. Bind both snapshots to the same
            // native Compose provider and exact known dialog before input.
            val tapStarted=SystemClock.elapsedRealtime();val tapDeadline=tapStarted+5000L
            data class PreInput(val tree:Tree,val field:Node,val key:LocalModalKey,val root:DefaultModalImeRoot,val native:LocalInputDialogIdentity)
            var preBound:DefaultModalImeRoot?=null;var preNative:LocalInputDialogIdentity?=null;var preLast:JsonObject?=null;var tapAttempted=false
            fun preSnapshot():PreInput?{
                check(SystemClock.elapsedRealtime()<tapDeadline);hardScope()
                val root=defaultModalImeRoot(windowId)
                if(preBound!=null)check(LocalModalAdmission.sameNative(preBound?.view,preBound?.token,root.view,root.token))
                val keyboard=localImeWindow();val native=if(root.ready)actualLocalInputDialog(windowId,root,imeShown=false)else null
                val t=tree(true,windowId);val field=content(t)
                val own=t.windows.singleOrNull{it.id==windowId}
                val title=t.nodes.singleOrNull{it.visible && it.text==mode.title}
                val b=t.exactButtonControl(selector);val cancel=t.exactModalCancelControl()
                val rootMatches=native!=null && LocalModalAdmission.sameNative(root.view,root.token,native.decor,native.token) &&
                    (preNative==null || sameInputProvider(preNative,native))
                val fieldClickable=field!=null && field.clickable && field.actionClick && !field.scrollable
                val geometry=field!=null && native!=null && own!=null && title!=null && b!=null && cancel!=null &&
                    contained(t.rootBounds,native.bounds) && contained(t.rootBounds,own.rect) &&
                    listOf(field,title,b.action,b.label,cancel.action,cancel.label).all{it.visible && contained(it.rect,t.rootBounds)} &&
                    field.path!=b.action.path && field.path!=cancel.action.path && b.action.path!=cancel.action.path &&
                    !Rect.intersects(field.rect,b.action.rect) && !Rect.intersects(field.rect,cancel.action.rect) &&
                    field.rect.width()/density>=48f && field.rect.height()/density>=48f &&
                    t.windows.none{it.id!=windowId && it.layer>own.layer && Rect.intersects(it.rect,field.rect)} &&
                    t.nodes.none{it.visible && it.dismissable && field.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,field.rect)}
                val uniqueWindow=own!=null && own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                    t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1
                val exact=title!=null && field!=null && b!=null && cancel!=null
                val imeClear=LocalKeyboardAdmission.imeDecision(keyboard.shown,root.ime)==LocalKeyboardAdmission.CLEAR
                preLast=obj("sameNativeProvider" to JsonPrimitive(rootMatches),"exactDialogContent" to JsonPrimitive(exact),
                    "exactEditableAction" to JsonPrimitive(fieldClickable),"geometry" to JsonPrimitive(geometry),
                    "uniqueApplicationWindow" to JsonPrimitive(uniqueWindow),"imeWindow" to (keyboard.shown?.let{JsonPrimitive(it)}?:JsonNull),
                    "imeInsets" to (root.ime?.let{JsonPrimitive(it)}?:JsonNull),"imeClear" to JsonPrimitive(imeClear))
                if(!LocalKeyboardAdmission.preTap(rootMatches,exact,fieldClickable,geometry,uniqueWindow,imeClear))return null
                val input=checkNotNull(field);checkTarget(t,input,true,false)
                hardScope();check(SystemClock.elapsedRealtime()<tapDeadline)
                val actual=checkNotNull(native)
                if(preBound==null){preBound=root;preNative=actual}
                val key=LocalModalKey(Rect(t.rootBounds),Rect(actual.bounds),Rect(checkNotNull(own).rect),
                    stableButton(t,checkNotNull(b)),stableButton(t,checkNotNull(cancel)),checkNotNull(title).path,Rect(title.rect),
                    input.path,Rect(input.rect))
                return PreInput(t,input,key,root,actual)
            }
            val before:PreInput
            try{
                var admitted:PreInput?=null
                while(admitted==null){
                    val first=preSnapshot()
                    if(first!=null){
                        val fresh=preSnapshot()
                        if(fresh!=null && first.tree.windowId==fresh.tree.windowId && first.key==fresh.key &&
                            LocalModalAdmission.sameNative(first.root.view,first.root.token,fresh.root.view,fresh.root.token) &&
                            sameInputProvider(first.native,fresh.native))admitted=fresh
                    }
                    if(admitted==null){val left=tapDeadline-SystemClock.elapsedRealtime();check(left>0L);SystemClock.sleep(minOf(50L,left))}
                }
                before=checkNotNull(admitted)
                // The final two actual snapshots agree on the exact path,
                // rectangle and native root/token. No generic click fallback.
                hardScope();check(SystemClock.elapsedRealtime()<tapDeadline)
                val final=checkNotNull(preSnapshot());check(final.key==before.key &&
                    LocalModalAdmission.sameNative(before.root.view,before.root.token,final.root.view,final.root.token) &&
                    sameInputProvider(before.native,final.native))
                tapAttempted=true
                check(device.click(final.field.rect.centerX(),final.field.rect.centerY())){"Actual local default field tap failed"}
                check(SystemClock.elapsedRealtime()<=tapDeadline)
            }catch(e:Throwable){
                runCatching{val failure=obj(
                    "physicalTapAttempted" to JsonPrimitive(tapAttempted),"clauses" to (preLast?:JsonNull),"scope" to (scopeClauses?:JsonNull),
                    "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-tapStarted))
                    recordModalScope(stagePrefix+"-pre-tap-failed",(receiptPrefix+"PreTapFailure") to
                        (if(integratedDefault || integratedOverride)failure.with("integratedScope" to (integratedScopeClauses?:JsonNull))else failure),failure=true)};throw e
            }
            val tapElapsedMs=SystemClock.elapsedRealtime()-tapStarted
            val beforeField=before.field;val bound=before.root
            // IME may resize the field after the sole physical tap. Preserve
            // semantic path and bound native root, not its pre-IME rectangle.
            val started=SystemClock.elapsedRealtime();val stable=LocalKeyboardAdmission.Stability(started)
            var last:JsonObject?=null;val states=mutableListOf<JsonObject>();var lastShape:JsonObject?=null
            var acceptedKey:LocalFocusedInputKey?=null;var stableMs=0L;var acted=false;var actionElapsedMs=0L
            var lastHigherProof:JsonObject?=null;var armedHigherProof:JsonObject?=null
            val focusedFailureGeometry=mutableListOf<JsonObject>()
            var lastFocusedGeometry:JsonObject?=null;var lastFocusedGeometryShape:JsonObject?=null
            var integratedShownRoot:DefaultModalImeRoot?=null;var integratedShownIme:LocalImeWindow?=null
            var integratedDualImeBeforeSetText=false;var integratedDualImeReadback=false
            fun shownInputRoot(imeWindow:Int):DefaultModalImeRoot{
                val actual=checkNotNull(integratedShownRoot);val ime=checkNotNull(integratedShownIme)
                check((integratedDefault || integratedOverride) && actual.ready && actual.ime==true && ime.shown==true && ime.count==1 && ime.windowId==imeWindow &&
                    LocalModalAdmission.sameNative(bound.view,bound.token,actual.view,actual.token))
                return actual
            }
            fun note(kind:String,clauses:JsonObject){
                val shape=clauses.with("kind" to str(kind))
                last=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                if(shape!=lastShape && states.size<7)states+=checkNotNull(last)
                lastShape=shape
            }
            data class Marker(val count:Int,val visible:Int,val pathPresent:Boolean,val exactPath:Boolean,
                val uniqueOccupant:Boolean,val payloadCompatible:Boolean,val roleCompatible:Boolean,
                val actionContainerCompatible:Boolean=true){
                val noContradiction get()=uniqueOccupant && payloadCompatible && roleCompatible && actionContainerCompatible
                val admitted get()=LocalKeyboardAdmission.semanticMarker(count,exactPath,noContradiction)
                fun proof()=obj("semanticCount" to JsonPrimitive(count),"visibleCount" to JsonPrimitive(visible),
                    "expectedPathPresent" to JsonPrimitive(pathPresent),"exactPath" to JsonPrimitive(exactPath),
                    "uniqueOccupant" to JsonPrimitive(uniqueOccupant),"payloadCompatible" to JsonPrimitive(payloadCompatible),
                    "roleCompatible" to JsonPrimitive(roleCompatible),"actionContainerCompatible" to JsonPrimitive(actionContainerCompatible),
                    "noContradiction" to JsonPrimitive(noContradiction),"admitted" to JsonPrimitive(admitted))
            }
            // The pre-tap title/button labels were positively proven. While
            // IME is shown these *non-action* markers may be clipped or not
            // exported. Every exported channel must match the same pre-tap
            // channel or the known text/description literal; no extra role,
            // wrong path, changed hint, duplicate payload or new action.
            fun payload(old:Node,actual:Node,literal:String,knownLabel:Boolean)=
                LocalKeyboardAdmission.markerPayload(literal,knownLabel,old.text,old.desc,old.hint,actual.text,actual.desc,actual.hint)
            fun role(old:Node,actual:Node)=LocalKeyboardAdmission.markerRole(old.editable,old.scrollable,old.dismissable,
                old.clickable,old.actionClick,actual.editable,actual.scrollable,actual.dismissable,actual.clickable,actual.actionClick)
            fun marker(t:Tree,path:List<Int>,literal:String):Marker {
                val all=t.nodes.filter{it.text==literal || it.desc==literal || it.hint==literal}
                val occupants=t.nodes.filter{it.path==path}
                val occupant=occupants.singleOrNull()
                val old=before.tree.nodes.single{it.path==path}
                val exactPath=all.singleOrNull()?.path==path
                val payloadCompatible=occupant==null || payload(old,occupant,literal,true)
                val roleCompatible=occupant==null || role(old,occupant)
                return Marker(all.size,all.count{it.visible},occupant!=null,exactPath,occupants.size<=1,payloadCompatible,roleCompatible)
            }
            fun buttonMarker(t:Tree,prior:StableButton,literal:String):Marker {
                val label=marker(t,prior.labelPath,literal)
                if(prior.actionPath==prior.labelPath)return label
                val occupants=t.nodes.filter{it.path==prior.actionPath}
                val actual=occupants.singleOrNull()
                val old=before.tree.nodes.single{it.path==prior.actionPath}
                // Distinct action container must have the same exported
                // payload and role even when clipped and no click flags.
                val sameContainer=occupants.size<=1 && (actual==null || payload(old,actual,literal,false) && role(old,actual))
                return label.copy(actionContainerCompatible=sameContainer)
            }
            fun observeShown(value:String,kind:String,readback:Boolean=false):Pair<LocalFocusedInputKey,Node>? {
                val root=defaultModalImeRoot(windowId)
                val sameNative=LocalModalAdmission.sameNative(bound.view,bound.token,root.view,root.token)
                val ime=localImeWindow()
                val native=actualLocalInputDialog(windowId,bound)
                val t=tree(true,windowId)
                val own=t.windows.singleOrNull{it.id==windowId}
                val imeWindow=t.windows.singleOrNull{it.id==ime.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
                val title=marker(t,before.key.titlePath,mode.title)
                val confirm=buttonMarker(t,before.key.confirm,mode.confirm)
                val cancel=buttonMarker(t,before.key.cancel,"Cancelar")
                val rawFields=t.nodes.filter{it.editable}
                val visibleFields=rawFields.filter{it.visible}
                val focused=rawFields.filter{it.focused}
                val pathNodes=t.nodes.filter{it.path==beforeField.path}
                val field=focused.singleOrNull()
                val sameSemantic=field!=null && field.path==beforeField.path && pathNodes.singleOrNull()==field
                val exactValue=if(integratedOverride)LocalKeyboardAdmission.overrideShownDialogValue(field?.text,value,readback)
                else LocalKeyboardAdmission.shownDialogValue(field?.text,value)
                val nodeFlags=field?.let{it.visible && it.enabled && it.editable && it.focused && !it.scrollable}==true
                val freshNode=field!=null && sameSemantic && exactValue && nodeFlags && freshLocalKeyboardNode(t,field)
                val actualNode=nodeFlags && freshNode
                val clip=if(field!=null && native!=null && own!=null)visibleIntersection(field.rect,t.rootBounds,native.bounds,own.rect)else null
                val positive=clip!=null
                val rootContained=native!=null && own!=null && contained(t.rootBounds,native.bounds) && contained(t.rootBounds,own.rect)
                val higher=if(clip!=null && own!=null && imeWindow!=null)focusedHigherRegion(t,own,imeWindow,clip,checkNotNull(native))else null
                lastHigherProof=higher?.receipt
                // A previously bound handle may vanish or resize with the
                // value. A new view/token/window may not inherit it.
                val sameHandleAfter=if(integratedOverride)LocalKeyboardAdmission.overrideHandlePhase(readback,localHandleReadback(acceptedKey?.selectionHandle,higher?.handle))
                else value!="10" || localHandleReadback(acceptedKey?.selectionHandle,higher?.handle)
                if(!sameHandleAfter){
                    note("READBACK_HANDLE_CHANGED",obj("samePreActionHandleOrAbsent" to JsonPrimitive(false),
                        "preActionHandlePresent" to JsonPrimitive(acceptedKey?.selectionHandle!=null),
                        "currentHandlePresent" to JsonPrimitive(higher?.handle!=null)))
                    error("Different actual selection handle appeared after SET_TEXT")
                }
                val higherClear=higher?.clear==true
                val siblingClear=field!=null && clip!=null && t.nodes.none{it.visible && it.dismissable && field.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,clip)}
                val uniqueWindow=own!=null && own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                    t.windowId==windowId && t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1
                val imeBound=ime.shown==true && ime.count==1 && root.ime==true && imeWindow!=null
                val providerSame=sameInputProvider(before.native,native)
                val nativeBound=sameNative && providerSame
                val ready=LocalKeyboardAdmission.shownDialogField(focused.size,visibleFields.size,sameSemantic,exactValue,actualNode,positive,
                    higherClear && siblingClear,nativeBound,rootContained,uniqueWindow,imeBound,title.admitted,confirm.admitted,cancel.admitted)
                if(focusedDefault && !ready){
                    // Diagnostic only, from this already captured sample.
                    // Keep original note sampling and readiness unchanged.
                    val shape=obj("rootBounds" to bounds(t.rootBounds),
                        "nativeBounds" to (native?.let{bounds(it.bounds)}?:JsonNull),
                        "ownWindowBounds" to (own?.let{bounds(it.rect)}?:JsonNull),
                        "fieldBounds" to (field?.let{bounds(it.rect)}?:JsonNull),
                        "clipBounds" to (clip?.let{bounds(it)}?:JsonNull),
                        "imeBounds" to (imeWindow?.let{bounds(it.rect)}?:JsonNull),
                        "rootInNative" to (native?.let{JsonPrimitive(contained(t.rootBounds,it.bounds))}?:JsonNull),
                        "rootInOwnWindow" to (own?.let{JsonPrimitive(contained(t.rootBounds,it.rect))}?:JsonNull),
                        "freshOwnedNode" to JsonPrimitive(freshNode),"diagnosticOnly" to JsonPrimitive(true))
                    val sample=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                    if(shape!=lastFocusedGeometryShape && focusedFailureGeometry.size<7)focusedFailureGeometry+=sample
                    lastFocusedGeometry=sample;lastFocusedGeometryShape=shape
                }
                note(if(ready)kind+"_READY" else kind+"_NOT_READY",obj(
                    "rawEditableCount" to JsonPrimitive(rawFields.size),"visibleEditableCount" to JsonPrimitive(visibleFields.size),
                    "rawFocusedEditableCount" to JsonPrimitive(focused.size),"visibleFocusedEditableCount" to JsonPrimitive(focused.count{it.visible}),
                    "samePathCount" to JsonPrimitive(pathNodes.size),"sameSemanticField" to JsonPrimitive(sameSemantic),
                    "exactExpectedValue" to JsonPrimitive(exactValue),"rawFieldPresent" to JsonPrimitive(field!=null),
                    "editable" to JsonPrimitive(field?.editable==true),"focused" to JsonPrimitive(field?.focused==true),
                    "visible" to JsonPrimitive(field?.visible==true),"enabled" to JsonPrimitive(field?.enabled==true),
                    "freshOwnedNode" to JsonPrimitive(freshNode),"sameNativeProvider" to JsonPrimitive(providerSame),
                    "positiveOwnedIntersection" to JsonPrimitive(positive),
                    "imeBoundsContainIntersection" to JsonPrimitive(clip!=null && imeWindow!=null && imeWindow.rect.contains(clip)),
                    "heightAtLeast48Dp" to JsonPrimitive(field?.let{it.rect.height()/density>=48f}==true),
                    "fullyContainedInRoot" to JsonPrimitive(field?.let{contained(it.rect,t.rootBounds)}==true),
                    "higherClear" to JsonPrimitive(higherClear),"samePreActionHandleOrAbsent" to JsonPrimitive(sameHandleAfter),"higherWindowRegionProof" to (higher?.receipt?:JsonNull),
                    "siblingClear" to JsonPrimitive(siblingClear),"title" to title.proof(),"confirm" to confirm.proof(),"cancel" to cancel.proof(),
                    "sameNativeRootAndToken" to JsonPrimitive(sameNative),"nativeDialogBound" to JsonPrimitive(nativeBound),
                    "ownedRootContained" to JsonPrimitive(rootContained),"uniqueApplicationWindow" to JsonPrimitive(uniqueWindow),"imeWindowCount" to JsonPrimitive(ime.count),
                    "imeWindowShown" to (ime.shown?.let{JsonPrimitive(it)}?:JsonNull),"imeWindowBound" to JsonPrimitive(imeWindow!=null),
                    "imeInsetsShown" to (root.ime?.let{JsonPrimitive(it)}?:JsonNull),"scope" to (scopeClauses?:JsonNull),
                    "allContextClauses" to JsonPrimitive(ready)))
                check(sameNative){"Local default input native identity changed"}
                if(!ready)return null
                // Reuse the already positive native/IME sample, no extra
                // observation or separate readiness predicate.
                if(integratedDefault || integratedOverride){integratedShownRoot=root;integratedShownIme=ime}
                return LocalFocusedInputKey(windowId,checkNotNull(ime.windowId),Rect(t.rootBounds),Rect(checkNotNull(native).bounds),
                    checkNotNull(field).path,Rect(field.rect),higher?.handle) to field
            }
            fun snapshot():Pair<LocalFocusedInputKey,Node>?{
                stable.check(SystemClock.elapsedRealtime());hardScope()
                val observed=observeShown(beforeValue,"FOCUS")
                hardScope();stable.check(SystemClock.elapsedRealtime())
                return observed
            }
            try{
                while(true){
                    val next=snapshot()
                    if(stable.observe(SystemClock.elapsedRealtime(),next?.first,next!=null)){
                        acceptedKey=checkNotNull(next).first;stableMs=stable.stableMs(SystemClock.elapsedRealtime());break
                    }
                    val remaining=stable.deadline-SystemClock.elapsedRealtime();check(remaining>0L);SystemClock.sleep(minOf(50L,remaining))
                }
                val final=checkNotNull(snapshot());check(final.first==acceptedKey)
                val root=appRoot(true,windowId);val chain=mutableListOf(root)
                try{
                    val rootRect=Rect();root.getBoundsInScreen(rootRect)
                    check(root.windowId==windowId && root.packageName?.toString()==app.packageName && rootRect==final.first.rootBounds)
                    for(i in final.second.path){
                        val child=checkNotNull(chain.last().getChild(i));chain+=child
                        check(child.windowId==windowId && child.packageName?.toString()==app.packageName)
                    }
                    val node=chain.last()
                    hardScope()
                    val armed=checkNotNull(observeShown(beforeValue,"FINAL_CONTEXT"));check(armed.first==final.first)
                    armedHigherProof=checkNotNull(lastHigherProof)
                    val freshRoot=checkNotNull(actualLocalInputDialog(windowId,bound))
                    check(sameInputProvider(before.native,freshRoot) && freshRoot.bounds==final.first.nativeBounds &&
                        localImeWindow().let{it.shown==true && it.windowId==final.first.imeWindow})
                    check(node.refresh()){"Local exact focused input no longer exists"}
                    val rect=Rect();node.getBoundsInScreen(rect)
                    val editable=node.isEditable;val focused=node.isFocused;val visible=node.isVisibleToUser;val enabled=node.isEnabled
                    val sameRect=rect==final.second.rect;val samePath=final.second.path==beforeField.path
                    val own=node.packageName?.toString()==app.packageName;val sameWindow=node.windowId==windowId
                    val action=node.actionList.any{it.id==AccessibilityNodeInfo.ACTION_SET_TEXT};val value=node.text?.toString()==beforeValue
                    note("FINAL_NODE",obj("editable" to JsonPrimitive(editable),"focused" to JsonPrimitive(focused),
                        "visible" to JsonPrimitive(visible),"enabled" to JsonPrimitive(enabled),"sameRect" to JsonPrimitive(sameRect),
                        "samePath" to JsonPrimitive(samePath),"ownPackage" to JsonPrimitive(own),"sameWindow" to JsonPrimitive(sameWindow),
                        "setTextAction" to JsonPrimitive(action),"exactInitialValue" to JsonPrimitive(value)))
                    check(LocalKeyboardAdmission.field(editable,focused,visible,enabled,sameRect,samePath,own,sameWindow,action,value))
                    if(integratedDefault || integratedOverride){shownInputRoot(armed.first.imeWindow);integratedDualImeBeforeSetText=true}
                    stable.arm(SystemClock.elapsedRealtime(),final.first);acted=true
                    check(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,requestedValue)}))
                    check(SystemClock.elapsedRealtime()<=stable.deadline);actionElapsedMs=SystemClock.elapsedRealtime()-started
                }finally{chain.asReversed().forEach{it.recycle()}}
                val readbackStarted=SystemClock.elapsedRealtime()
                waitReal{
                    hardScope()
                    val observed=observeShown(requestedValue,"READBACK",readback=true)
                    if(observed==null)false else {
                        hardScope()
                        // Re-observe after scope reads; preserve the acted
                        // semantic path and native identity, not old geometry.
                        val fresh=observeShown(requestedValue,"FRESH_READBACK",readback=true)
                        val exact=fresh!=null && fresh.first.imeWindow==acceptedKey?.imeWindow &&
                            observed.first.imeWindow==fresh.first.imeWindow &&
                            localHandleReadback(acceptedKey?.selectionHandle,observed.first.selectionHandle) &&
                            localHandleReadback(acceptedKey?.selectionHandle,fresh.first.selectionHandle) &&
                            fresh.second.path==beforeField.path &&
                            sameInputProvider(before.native,actualLocalInputDialog(windowId,bound)) &&
                            localImeWindow().let{it.shown==true && it.windowId==fresh.first.imeWindow}
                        if(exact && (integratedDefault || integratedOverride)){
                            // Final whole-scope proof remains INSIDE the
                            // existing five-second actual readback wait.
                            hardScope();shownInputRoot(checkNotNull(fresh).first.imeWindow);integratedDualImeReadback=true
                        }
                        exact
                    }
                }
                val inputReceipt=obj("elapsedMs" to JsonPrimitive(actionElapsedMs),
                    "readbackElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-readbackStarted),
                    "preTapElapsedMs" to JsonPrimitive(tapElapsedMs),"exactFreshPreTapDialog" to JsonPrimitive(true),
                    "stableMs" to JsonPrimitive(stableMs),"onePhysicalFieldTap" to JsonPrimitive(true),"oneActualSetText" to JsonPrimitive(acted),
                    "sameNativeDialogAndToken" to JsonPrimitive(true),"sameSemanticField" to JsonPrimitive(true),
                    "postFocusGeometryStable" to JsonPrimitive(true),"allFinalNodePredicates" to JsonPrimitive(true),
                    "sameOwnedTimeline" to JsonPrimitive(true),(if(integratedOverride)"exactFortyFiveReadback"else "exactTenReadback") to JsonPrimitive(true),
                    "sameSemanticNativeReadback" to JsonPrimitive(true),"phaseAwareNonActionMarkers" to JsonPrimitive(true),
                    "positiveOwnedFieldIntersection" to JsonPrimitive(true),"sameSelectionHandleOrNaturallyAbsentReadback" to JsonPrimitive(true),
                    "higherWindowRegionBeforeSetText" to checkNotNull(armedHigherProof),
                    "higherWindowRegionReadback" to checkNotNull(lastHigherProof))
                if(integratedDefault || integratedOverride){
                    check(acted && integratedDualImeBeforeSetText && integratedDualImeReadback)
                    val inputRoot=shownInputRoot(checkNotNull(acceptedKey).imeWindow)
                    recordModalScope(stagePrefix+"-input-verified",(receiptPrefix+"Input") to obj("mode" to str(mode.name),
                        "integratedOnly" to JsonPrimitive(true),"input" to inputReceipt,
                        "genuineDualImeBeforeSetText" to JsonPrimitive(integratedDualImeBeforeSetText),
                        "genuineDualImeAtReadback" to JsonPrimitive(integratedDualImeReadback),
                        "sameReadbackNativeRootAndToken" to JsonPrimitive(true),
                        "scope" to checkNotNull(integratedScopeClauses)))
                    return inputRoot
                }
                record(stagePrefix+"-input-verified",(receiptPrefix+"Input") to inputReceipt)
                return null
            }catch(e:Throwable){
                val trace=states.toMutableList().apply{last?.let{if(lastOrNull()!=it)add(it)}}
                runCatching{val failure=obj("onePhysicalFieldTap" to JsonPrimitive(true),
                    "setTextAttempted" to JsonPrimitive(acted),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                    "scope" to (scopeClauses?:JsonNull),"states" to JsonArray(trace))
                    recordModalScope(stagePrefix+"-input-failed",(receiptPrefix+"InputFailure") to (if(integratedDefault || integratedOverride)failure.with(
                        "integratedScope" to (integratedScopeClauses?:JsonNull),
                        "genuineDualImeBeforeSetText" to JsonPrimitive(integratedDualImeBeforeSetText),
                        "genuineDualImeAtReadback" to JsonPrimitive(integratedDualImeReadback))
                        else if(focusedDefault && lastFocusedGeometry!=null)failure.with("focusedFailureGeometry" to JsonArray(
                            focusedFailureGeometry.toMutableList().apply{lastFocusedGeometry?.let{if(lastOrNull()!=it)add(it)}}))
                        else failure),failure=true)}
                throw e
            }
        }
        fun dismissLocalPostReturnIme(expected:RestState):LocalPostReturnReveal{
            check(accessibilityNavigation && !focusedDefault && !normalProbe && admittedVenue &&
                expected.owner==uid && expected.capture==capture && expected.set==2 && expected.duration==45L)
            val started=SystemClock.elapsedRealtime();val deadline=started+5000L
            var attempted=false;var injected:Boolean?=null;var verified=false
            var beforeWindow:Boolean?=null;var beforeInsets:Boolean?=null
            var bound:LocalActivityImeRoot?=null;var clearRoot:LocalActivityImeRoot?=null;var knownPaths:List<List<Int>>?=null
            var preImeId:Int?=null;var sameSemantic=false
            var scopeClauses:JsonObject?=null;var fieldClauses:JsonObject?=null;var rootClauses:JsonObject?=null
            var lastStage="scope"
            val priorReps=localPriorInputs[LocalWorkoutField.THIRD_REPS]
            val priorLoad=localPriorInputs[LocalWorkoutField.THIRD_LOAD]
            fun priorVerified(prior:Pair<VerifiedWorkoutInput,String>?,key:LocalWorkoutField,value:String)=
                prior!=null && prior.first.key==key && prior.second==value &&
                    listOf("physicalTap","sameFreshPreTap","sameFocusedPreTapParent","sameFreshFocusAndLabel","actualSetText","exactVisibleValue")
                        .all{prior.first.proof[it]==JsonPrimitive(true)}
            val priorRepsVerified=priorVerified(priorReps,LocalWorkoutField.THIRD_REPS,"10")
            val priorLoadVerified=priorVerified(priorLoad,LocalWorkoutField.THIRD_LOAD,"14")
            fun exactRow(d:JsonObject?):JsonObject?=runCatching{
                d?.getValue("exercises")?.jsonArray?.get(0)?.jsonObject?.getValue("sets")?.jsonArray?.get(2)?.jsonObject
            }.getOrNull()
            fun hardScope(){
                lastStage="scope";scopeClauses=null
                val scope=app.auth.scope();val frozen=draft();val rawRow=exactRow(frozen)
                val rawOwner=scope==accessibilityScope && scope.uid==uid
                val rawDefault=app.database.setting(uid,"rest.default.duration")=="10"
                val rawDraft=frozen["captureId"]==str(capture) && frozen["userId"]==str(uid) && frozen["routineId"]==str(routine) && frozen["submitted"]==JsonPrimitive(false)
                val rawLoad=rawRow?.get("weight")==str("14");val rawReps=rawRow?.get("reps")==str("10")
                val rawTimeline=app.timer.state()?.let{focusedTimeline(it,expected)}==true
                val vm=onMain{a,v->
                    val vmRow=exactRow(v.state.draft)
                    listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && v.editors.screen.value=="session",
                        v.state.account?.uid==uid && v.state.ownerGeneration==scope.generation,v.state.restDefaultDuration==10L,
                        v.state.draft==frozen,vmRow?.get("weight")==str("14"),vmRow?.get("reps")==str("10"),
                        v.state.rest?.let{focusedTimeline(it,expected)}==true)
                }
                scopeClauses=obj("rawOwnerGeneration" to JsonPrimitive(rawOwner),"rawDefault" to JsonPrimitive(rawDefault),
                    "rawDraftScope" to JsonPrimitive(rawDraft),"rawLoad14" to JsonPrimitive(rawLoad),"rawReps10" to JsonPrimitive(rawReps),
                    "rawTimeline" to JsonPrimitive(rawTimeline),"vmResumedSession" to JsonPrimitive(vm[0]),"vmOwnerGeneration" to JsonPrimitive(vm[1]),
                    "vmDefault" to JsonPrimitive(vm[2]),"vmDraftExact" to JsonPrimitive(vm[3]),"vmLoad14" to JsonPrimitive(vm[4]),
                    "vmReps10" to JsonPrimitive(vm[5]),"vmTimeline" to JsonPrimitive(vm[6]),
                    "priorRepsActualInput" to JsonPrimitive(priorRepsVerified),"priorLoadActualInput" to JsonPrimitive(priorLoadVerified))
                check(rawOwner && rawDefault && rawDraft && rawLoad && rawReps && rawTimeline && vm.all{it} &&
                    priorRepsVerified && priorLoadVerified)
            }
            data class ReturnField(val label:Node?,val parent:Node?,val count:Int,val visibleCount:Int,
                val semantic:Boolean,val clip:Rect?,val proof:JsonObject)
            // READ ONLY. Never used by reveal, a coordinate tap or SET_TEXT.
            // The actual restored keyboard can clip the exact existing row
            // and passive label. Resolve only the known literal and actual
            // immediate editable parent, never another focused editable.
            fun field(t:Tree,key:LocalWorkoutField,value:String,list:Node?,root:LocalActivityImeRoot?,own:Window?,
                      prior:Pair<VerifiedWorkoutInput,String>?):ReturnField {
                val labels=t.nodes.filter{key.exact(it)}
                val label=labels.singleOrNull()
                val parent=if(label?.editable==true)label else label?.let{l->t.nodes.singleOrNull{it.path==l.path.dropLast(1) && it.editable}}
                val direct=parent!=null && label!=null && parent.path==label.path
                val passive=parent!=null && label!=null && !direct && label.path.size==parent.path.size+1 &&
                    label.path.dropLast(1)==parent.path && !label.editable && !label.focused && !label.clickable &&
                    !label.actionClick && !label.scrollable && !label.dismissable
                val exactLabel=label!=null && (direct && label.desc==key.literal || passive && key.exact(label))
                val noNested=parent!=null && t.nodes.none{it.path.size>parent.path.size && it.path.take(parent.path.size)==parent.path &&
                    (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)}
                val exactParent=parent!=null && (key==LocalWorkoutField.THIRD_LOAD || parent.enabled) &&
                    parent.editable && !parent.scrollable && parent.text==value
                val listAncestor=list!=null && parent!=null && parent.path.size>list.path.size && parent.path.take(list.path.size)==list.path
                val clip=if(parent!=null && list!=null && root!=null && own!=null)
                    visibleIntersection(parent.rect,t.rootBounds,list.rect,root.bounds,own.rect)else null
                val labelClip=if(label!=null && parent!=null && clip!=null)visibleIntersection(label.rect,clip)else null
                val priorPath=parent!=null && prior?.first?.pre?.path==parent.path
                // For a clipped passive reps label, actual same-parent
                // provenance plus positive intersection OR the prior exact
                // physical field path is required. Load is semantic-only
                // (non-coordinate); its exact label/value must exist even if
                // fully outside the shown viewport.
                val labelProvenance=direct || passive && (labelClip!=null || priorPath)
                val semanticCandidate=labels.size==1 && exactLabel && exactParent && noNested && listAncestor &&
                    (key==LocalWorkoutField.THIRD_LOAD || labelProvenance)
                val freshParent=semanticCandidate && parent!=null && freshLocalKeyboardNode(t,parent)
                val freshLabel=freshParent && label!=null && (direct || freshLocalKeyboardNode(t,label))
                val semantic=semanticCandidate && freshParent && freshLabel
                return ReturnField(label,parent,labels.size,labels.count{it.visible},semantic,clip,obj(
                    "semanticCount" to JsonPrimitive(labels.size),"visibleSemanticCount" to JsonPrimitive(labels.count{it.visible}),
                    "rawLabelPresent" to JsonPrimitive(label!=null),"rawEditableParentPresent" to JsonPrimitive(parent!=null),
                    "directExactDescription" to JsonPrimitive(direct && exactLabel),"immediatePassiveLabel" to JsonPrimitive(passive),
                    "exactLiteral" to JsonPrimitive(exactLabel),"exactExpectedValue" to JsonPrimitive(parent?.text==value),
                    "editable" to JsonPrimitive(parent?.editable==true),"enabled" to JsonPrimitive(parent?.enabled==true),
                    "visible" to JsonPrimitive(parent?.visible==true),"focused" to JsonPrimitive(parent?.focused==true),
                    "noNestedAction" to JsonPrimitive(noNested),"listAncestor" to JsonPrimitive(listAncestor),
                    "positiveOwnedIntersection" to JsonPrimitive(clip!=null),"labelIntersectsParent" to JsonPrimitive(labelClip!=null),
                    "priorExactInputPath" to JsonPrimitive(priorPath),"labelProvenance" to JsonPrimitive(labelProvenance),
                    "heightAtLeast48Dp" to JsonPrimitive(parent?.let{it.rect.height()/density>=48f}==true),
                    "fullyContainedInList" to JsonPrimitive(parent!=null && list!=null && contained(parent.rect,list.rect)),
                    "sameLabelAndParentRect" to JsonPrimitive(label!=null && parent!=null && label.rect==parent.rect),
                    "freshOwnedEditable" to JsonPrimitive(freshParent),"freshOwnedLabel" to JsonPrimitive(freshLabel),
                    "semanticAdmitted" to JsonPrimitive(semantic)))
            }
            fun observe():Triple<Tree,LocalActivityImeRoot,LocalImeWindow>{
                check(SystemClock.elapsedRealtime()<deadline);lastStage="actual-root"
                fieldClauses=null
                rootClauses=obj("treeAvailable" to JsonPrimitive(false),"previousCurrentRootBound" to JsonPrimitive(bound!=null))
                val t=tree(true,bound?.windowId)
                rootClauses=obj("treeAvailable" to JsonPrimitive(true),"previousCurrentRootBound" to JsonPrimitive(bound!=null))
                val root=localActivityImeRoot(t.windowId)
                val own=t.windows.singleOrNull{it.id==t.windowId}
                val keyboard=localImeWindow()
                val imeWindow=t.windows.singleOrNull{it.id==keyboard.windowId && it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}
                val sameNative=root!=null && (bound==null || LocalModalAdmission.sameNative(bound?.decor,bound?.token,root.decor,root.token))
                val uniqueWindow=own!=null && own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                    t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1
                val imeDecision=LocalKeyboardAdmission.imeDecision(keyboard.shown,root?.ime)
                val imeIdentity=keyboard.shown==false && keyboard.count==0 ||
                    keyboard.shown==true && keyboard.count==1 && imeWindow!=null && (preImeId==null || preImeId==keyboard.windowId)
                val rootContained=root!=null && own!=null && contained(t.rootBounds,root.bounds) && contained(t.rootBounds,own.rect)
                rootClauses=obj("treeAvailable" to JsonPrimitive(true),"currentActivityRoot" to JsonPrimitive(root!=null),"sameRootAndToken" to JsonPrimitive(sameNative),
                    "ownedRootContained" to JsonPrimitive(rootContained),"uniqueApplicationWindow" to JsonPrimitive(uniqueWindow),
                    "imeWindowShown" to (keyboard.shown?.let{JsonPrimitive(it)}?:JsonNull),"imeWindowCount" to JsonPrimitive(keyboard.count),
                    "imeInsetsShown" to (root?.ime?.let{JsonPrimitive(it)}?:JsonNull),"imeIdentity" to JsonPrimitive(imeIdentity),
                    "imeSignalsAgree" to JsonPrimitive(imeDecision!=LocalKeyboardAdmission.UNKNOWN))
                // A scrollable actual workout list, not a guessed rect. This
                // read-only resolver does not require the old 48dp geometry.
                val lists=t.nodes.filter{it.visible && it.scrollable && !it.editable && it.rect.width()>=t.rootBounds.width()*.6f &&
                    it.rect.height()>0 && Rect.intersects(it.rect,t.rootBounds)}
                val list=lists.singleOrNull()
                val reps=field(t,LocalWorkoutField.THIRD_REPS,"10",list,root,own,priorReps)
                val load=field(t,LocalWorkoutField.THIRD_LOAD,"14",list,root,own,priorLoad)
                val focused=t.nodes.filter{it.editable && it.focused}
                val sameFocus=focused.all{it.path==reps.parent?.path}
                val visibleReps=reps.parent?.visible==true && reps.clip!=null
                // Unlike a known modal ancestor, any actual dismissible
                // workout overlay intersecting the exposed reps field blocks
                // this non-coordinate Back admission. No ancestor exception.
                val siblingClear=reps.parent!=null && reps.clip!=null && t.nodes.none{it.visible && it.dismissable &&
                    Rect.intersects(it.rect,reps.clip)}
                val higherClear=own!=null && reps.clip!=null && t.windows.none{it.id!=t.windowId && it.id!=keyboard.windowId &&
                    it.layer>own.layer && Rect.intersects(it.rect,reps.clip)}
                val distinctFields=load.parent!=null && reps.parent!=null && load.parent.path!=reps.parent.path
                val paths=if(reps.parent!=null && reps.label!=null && load.parent!=null && load.label!=null)
                    listOf(reps.parent.path,reps.label.path,load.parent.path,load.label.path)else null
                val samePaths=paths!=null && (knownPaths==null || knownPaths==paths)
                val exactFields=LocalKeyboardAdmission.postReturnFields(reps.count,load.count,focused.size,sameFocus,
                    load.parent?.text,reps.parent?.text,keyboard.shown==true,reps.semantic,load.semantic,visibleReps,
                    siblingClear && higherClear && distinctFields,priorRepsVerified && priorLoadVerified)
                fieldClauses=obj("reps" to reps.proof,"load" to load.proof,"actualListCandidateCount" to JsonPrimitive(lists.size),
                    "rawFocusedEditableCount" to JsonPrimitive(focused.size),"visibleFocusedEditableCount" to JsonPrimitive(focused.count{it.visible}),
                    "focusSameReps" to JsonPrimitive(sameFocus),"visibleReps" to JsonPrimitive(visibleReps),
                    "imeBoundsContainIntersection" to JsonPrimitive(reps.clip!=null && imeWindow!=null && imeWindow.rect.contains(reps.clip)),
                    "higherClear" to JsonPrimitive(higherClear),"siblingClear" to JsonPrimitive(siblingClear),
                    "distinctFields" to JsonPrimitive(distinctFields),"sameSemanticPaths" to JsonPrimitive(samePaths),
                    "exactFieldsAdmitted" to JsonPrimitive(exactFields))
                lastStage="root-and-field-admission"
                check(sameNative && uniqueWindow && rootContained && imeIdentity && imeDecision!=LocalKeyboardAdmission.UNKNOWN &&
                    exactFields && samePaths){"Current owned Activity keyboard/field admission failed"}
                if(knownPaths==null)knownPaths=paths
                sameSemantic=true
                return Triple(t,checkNotNull(root),keyboard)
            }
            fun snapshot():Triple<Tree,LocalActivityImeRoot,LocalImeWindow>{
                hardScope();val observed=observe();hardScope();check(SystemClock.elapsedRealtime()<deadline)
                return observed
            }
            fun proof()=obj("stage" to str(if(verified)"verified" else "unverified"),
                "mode" to str(if(attempted)"one-back-key" else if(verified)"already-clear" else "unverified"),
                "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                "beforeImeWindow" to (beforeWindow?.let{JsonPrimitive(it)}?:JsonNull),"beforeImeInsets" to (beforeInsets?.let{JsonPrimitive(it)}?:JsonNull),
                "keyAttempted" to JsonPrimitive(attempted),"keyInjected" to (injected?.let{JsonPrimitive(it)}?:JsonNull),
                "boundCurrentActivityRoot" to JsonPrimitive(bound!=null),"sameSemanticRepsField" to JsonPrimitive(sameSemantic),
                "freshPreActionScopeAndIme" to JsonPrimitive(verified),"sameOwnedTimeline" to JsonPrimitive(verified),"defaultTenUnchanged" to JsonPrimitive(verified),
                "exactLoadAndRepsPreserved" to JsonPrimitive(verified),"sameBoundRootAndToken" to JsonPrimitive(verified),
                "priorActualThirdInputs" to JsonPrimitive(priorRepsVerified && priorLoadVerified),
                "phaseAwareClippedReadOnlyFields" to JsonPrimitive(verified),"bothImeAbsent" to JsonPrimitive(verified))
            try{
                val initial=snapshot();bound=initial.second;preImeId=initial.third.windowId
                beforeWindow=initial.third.shown;beforeInsets=initial.second.ime
                val fresh=snapshot()
                check(fresh.third.shown==beforeWindow && fresh.second.ime==beforeInsets && fresh.third.windowId==preImeId)
                hardScope()
                // Scope checks include real database and VM reads; reacquire
                // exact field identity after them instead of acting on the
                // earlier tree. Then immediately re-observe the current root
                // and both actual keyboard signals after the final scope read.
                val final=snapshot();check(final.third.shown==beforeWindow && final.second.ime==beforeInsets && final.third.windowId==preImeId)
                // snapshot() ends with actual DB/VM proof. Reacquire the
                // field and current geometry immediately after that proof,
                // without another slow DB read before the final native/IME.
                val armed=observe()
                check(armed.third.shown==beforeWindow && armed.second.ime==beforeInsets && armed.third.windowId==preImeId)
                lastStage="armed-native-and-ime"
                val armedRoot=checkNotNull(localActivityImeRoot(armed.second.windowId))
                val armedKeyboard=localImeWindow()
                check(armedRoot.windowId==checkNotNull(bound).windowId &&
                    LocalModalAdmission.sameNative(bound?.decor,bound?.token,armedRoot.decor,armedRoot.token) &&
                    armedRoot.bounds==armed.second.bounds && armedRoot.ime==beforeInsets && armedKeyboard.shown==beforeWindow &&
                    armedKeyboard.windowId==preImeId && LocalKeyboardAdmission.imeDecision(armedKeyboard.shown,armedRoot.ime)!=LocalKeyboardAdmission.UNKNOWN &&
                    SystemClock.elapsedRealtime()<deadline)
                // Current post-launch decor, not a stale pre-lock token. One
                // ordinary user's Back only on two positively shown signals.
                if(LocalKeyboardAdmission.imeDecision(armedKeyboard.shown,armedRoot.ime)==LocalKeyboardAdmission.BACK){
                    attempted=true;injected=device.pressKeyCode(KeyEvent.KEYCODE_BACK)
                    check(injected==true){"Actual post-return keyboard Back failed"}
                }
                val left=deadline-SystemClock.elapsedRealtime();check(left>0L)
                waitReal(left){
                    // A single Back may cause normal animation/insets lag.
                    // Poll only: unknown/disagreement can never pass or inject
                    // another key. Root identity and scope stay hard failures.
                    hardScope()
                    val root=checkNotNull(localActivityImeRoot(checkNotNull(bound).windowId))
                    check(LocalModalAdmission.sameNative(bound?.decor,bound?.token,root.decor,root.token))
                    val keyboard=localImeWindow()
                    if(keyboard.shown!=false || root.ime!=false)false else {
                        val after=snapshot();val fresh=snapshot()
                        val clear=after.third.shown==false && after.second.ime==false && fresh.third.shown==false && fresh.second.ime==false
                        if(clear)clearRoot=fresh.second
                        clear
                    }
                }
                check(SystemClock.elapsedRealtime()<=deadline);verified=true
                record("post-return-ime-verified","postReturnIme" to proof())
                val paths=checkNotNull(knownPaths)
                return LocalPostReturnReveal(checkNotNull(clearRoot),paths[2],paths[3],paths[0],paths[1],expected)
            }catch(e:Throwable){runCatching{record("post-return-ime-failed","postReturnImeFailure" to proof().with(
                "lastStage" to str(lastStage),"scope" to (scopeClauses?:JsonNull),"rootClauses" to (rootClauses?:JsonNull),
                "fieldClauses" to (fieldClauses?:JsonNull)))};throw e}
        }
        // One specific local integrated fixture phase: the original
        // 501 reveal after verified real lock/launcher and IME Back.
        // It replaces that one original 5s/7-slot reveal, never precedes
        // an extra reveal. Every later field tap/typing remains original.
        fun revealLocalInvalidLoad(binding:LocalPostReturnReveal):LocalInvalidLoadHandoff{
            val expected=binding.expected
            check(accessibilityNavigation && !focusedDefault && !normalProbe && admittedVenue &&
                expected.owner==uid && expected.capture==capture && expected.exercise==0 && expected.set==2 && expected.duration==45L &&
                binding.root.ime==false && physicalRevealCount==0 && report["localInvalidLoadReveal"]==null)
            val previous=checkNotNull(report["postReturnIme"]).jsonObject
            check(previous["stage"]==str("verified") && listOf("bothImeAbsent","sameBoundRootAndToken","sameOwnedTimeline",
                "exactLoadAndRepsPreserved","defaultTenUnchanged","priorActualThirdInputs").all{previous[it]==JsonPrimitive(true)})
            val started=SystemClock.elapsedRealtime();val deadline=started+5000L
            val navBefore=accessibilityActionCount
            val frozenDraft=draft();val frozenQueue=app.database.pending(uid).toList()
            check(frozenQueue.isEmpty())
            val margin=rowVerticalMargin
            val minimum=kotlin.math.ceil(48*density.toDouble()).toInt()
            val maximum=kotlin.math.floor(64*density.toDouble()).toInt()
            val gestureSteps=32
            var attempted=false;var injected:Boolean?=null;var durationMs:Long?=null;var gestureSlot:Int?=null
            data class DragPlan(val lane:SwipeLane,val passivePath:List<Int>,val passiveRect:Rect,
                val endKind:KnownButton,val end:StableButton)
            var selected:DragPlan?=null;var stablePre=0L;var stablePost=0L;var usedSlots=0
            var delivery:JsonObject?=null;var restored=false
            var lastShape:JsonObject?=null;var lastScope:JsonObject?=null
            val postReadbacks=mutableListOf<JsonElement>()
            var pendingPostReadback:JsonObject?=null
            var retained:Map<String,RetainedDragSource>?=null
            val heldLabelSources=mutableListOf<HeldDragLabel>()
            var preLabel:HeldDragLabel?=null;var lastLabel:HeldDragLabel?=null
            var preArmPassiveLabelActions:JsonObject?=null
            data class Snap(val t:Tree,val root:LocalActivityImeRoot,val list:Node,val field:Node,val own:Window,
                val safe:Rect,val slop:Int,val full:Boolean,val topClip:Boolean,val deficit:Int,val slack:Int,val focusProof:JsonObject,
                val coherent:Boolean=true,val postKey:DragStableKey?=null,val postPaths:Map<String,List<Int>> = emptyMap(),
                val currentLabel:HeldDragLabel?=null){
                fun geometry()=listOf(t.rootBounds,root.bounds,own.rect,list.path,list.rect,field.path,field.rect,safe,slop,full,topClip,deficit,slack,postKey)
            }
            var initial:Snap?=null;var initialCandidate:Snap?=null;var initialSince=0L
            var postCandidate:Snap?=null;var postSince=0L;var previousPostRect:Rect?=null;var lastCoherent:Snap?=null
            fun hardScope(){
                val scope=app.auth.scope();val currentDraft=draft();val queueSame=app.database.pending(uid)==frozenQueue
                fun exactRow(body:JsonObject?)=runCatching{
                    val r=body?.getValue("exercises")?.jsonArray?.get(0)?.jsonObject?.getValue("sets")?.jsonArray?.get(2)?.jsonObject
                    r?.get("weight")==str("14") && r?.get("reps")==str("10")
                }.getOrDefault(false)
                val rawOwner=scope==accessibilityScope && scope.uid==uid
                val rawDraft=currentDraft==frozenDraft && currentDraft["captureId"]==str(capture) && currentDraft["userId"]==str(uid) &&
                    currentDraft["routineId"]==str(routine) && currentDraft["submitted"]==JsonPrimitive(false) && exactRow(currentDraft)
                val rawDefault=app.database.setting(uid,"rest.default.duration")=="10"
                val rawTimeline=app.timer.state()?.let{focusedTimeline(it,expected)}==true
                val vm=onMain{a,v->listOf(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus() && v.editors.screen.value=="session",
                    v.state.account?.uid==uid && v.state.ownerGeneration==scope.generation,
                    v.state.draft==frozenDraft && exactRow(v.state.draft),v.state.restDefaultDuration==10L,
                    v.state.rest?.let{focusedTimeline(it,expected)}==true)}
                lastScope=obj("rawOwnerGeneration" to JsonPrimitive(rawOwner),"rawDraftAndValues" to JsonPrimitive(rawDraft),
                    "rawDefaultTen" to JsonPrimitive(rawDefault),"rawTimeline" to JsonPrimitive(rawTimeline),
                    "vmResumedFocusSession" to JsonPrimitive(vm[0]),"vmOwnerGeneration" to JsonPrimitive(vm[1]),
                    "vmDraftAndValues" to JsonPrimitive(vm[2]),"vmDefaultTen" to JsonPrimitive(vm[3]),"vmTimeline" to JsonPrimitive(vm[4]),
                    "wholeQueueUnchanged" to JsonPrimitive(queueSame))
                check(rawOwner && rawDraft && rawDefault && rawTimeline && queueSame && vm.all{it} && accessibilityActionCount==navBefore)
            }
            fun observe():Snap{
                check(SystemClock.elapsedRealtime()<deadline)
                val t=tree(false,binding.root.windowId,postDragRoles=true)
                val root=checkNotNull(localActivityImeRoot(t.windowId))
                val own=t.windows.single{it.id==t.windowId}
                val sameNative=LocalModalAdmission.sameNative(binding.root.decor,binding.root.token,root.decor,root.token) &&
                    root.windowId==binding.root.windowId && root.bounds==binding.root.bounds
                val rootContained=contained(t.rootBounds,root.bounds) && contained(t.rootBounds,own.rect)
                val appWindow=own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                    t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1
                val ime=localImeWindow()
                val clearIme=ime.shown==false && ime.count==0 && root.ime==false
                val list=t.listNode()
                val focused=t.nodes.filter{it.focused}
                val focusedField=focused.singleOrNull()
                val repsLabels=t.nodes.filter{LocalWorkoutField.THIRD_REPS.exact(it)}
                val repsLabel=repsLabels.singleOrNull()
                // Same read-only exact parent/label semantics from the
                // just-verified post-return gate; path alone is not identity.
                val boundReps=focusedField!=null && focusedField.path==binding.repsPath
                val exactRepsValue=focusedField?.text=="10"
                val enabledReps=focusedField?.let{it.visible && it.enabled && it.editable && !it.scrollable}==true
                val directReps=focusedField!=null && repsLabel!=null && repsLabel.path==focusedField.path &&
                    repsLabel.desc==LocalWorkoutField.THIRD_REPS.literal
                val passiveReps=focusedField!=null && repsLabel!=null &&
                    repsLabel.path.size==focusedField.path.size+1 && repsLabel.path.dropLast(1)==focusedField.path &&
                    !repsLabel.editable && !repsLabel.focused && !repsLabel.clickable && !repsLabel.actionClick &&
                    !repsLabel.scrollable && !repsLabel.dismissable
                val exactRepsLabel=repsLabel!=null && repsLabel.path==binding.repsLabelPath && (directReps || passiveReps)
                val repsIntersection=focusedField!=null && focusedField.path.size>list.path.size &&
                    focusedField.path.take(list.path.size)==list.path &&
                    visibleIntersection(focusedField.rect,t.rootBounds,root.bounds,own.rect,list.rect)!=null
                val noNestedReps=focusedField!=null && t.nodes.none{it.path.size>focusedField.path.size &&
                    it.path.take(focusedField.path.size)==focusedField.path &&
                    (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)}
                val freshReps=focusedField!=null && repsLabel!=null && boundReps && exactRepsLabel &&
                    freshLocalKeyboardNode(t,focusedField) && (directReps || freshLocalKeyboardNode(t,repsLabel))
                val noAlternativeFocus=LocalKeyboardAdmission.focusedReps(focused.size,boundReps,exactRepsValue,enabledReps,
                    exactRepsLabel,repsIntersection,noNestedReps,freshReps)
                fun focusProof()=obj("focusedCandidateCount" to JsonPrimitive(focused.size),"exactRepsLabelCount" to JsonPrimitive(repsLabels.size),
                    "boundRepsPath" to JsonPrimitive(boundReps),"exactRepsTen" to JsonPrimitive(exactRepsValue),
                    "enabledEditableReps" to JsonPrimitive(enabledReps),"exactRepsLabel" to JsonPrimitive(exactRepsLabel),
                    "actualRepsIntersection" to JsonPrimitive(repsIntersection),"noNestedRepsAction" to JsonPrimitive(noNestedReps),
                    "freshActualReps" to JsonPrimitive(freshReps),"admitted" to JsonPrimitive(noAlternativeFocus))
                val labels=t.nodes.filter{LocalWorkoutField.THIRD_LOAD.exact(it)}
                val field=labels.singleOrNull()
                val actualField=field!=null && field.path==binding.loadPath && field.path==binding.loadLabelPath &&
                    t.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,field) && field.text=="14" &&
                    field.path.size>list.path.size && field.path.take(list.path.size)==list.path
                val positive=field!=null && field.rect.width()/density>=48f && field.rect.height()/density>=48f &&
                    contained(field.rect,t.rootBounds) && field.rect.left>=list.rect.left && field.rect.right<=list.rect.right &&
                    Rect.intersects(field.rect,list.rect)
                val listClear=list.enabled && contained(list.rect,t.rootBounds) &&
                    t.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,list.rect)} &&
                    t.nodes.none{it.visible && it.dismissable && Rect.intersects(it.rect,list.rect)}
                val fresh=actualField && field!=null && freshLocalKeyboardNode(t,field) && freshLocalKeyboardNode(t,list)
                val full=positive && field!=null && contained(field.rect,list.rect)
                val topClip=positive && field!=null && field.rect.top<list.rect.top && field.rect.bottom<=list.rect.bottom-margin
                fun shape()=obj("sameCurrentRootAndToken" to JsonPrimitive(sameNative),"rootContained" to JsonPrimitive(rootContained),
                    "uniqueApplicationWindow" to JsonPrimitive(appWindow),"bothImeClear" to JsonPrimitive(clearIme),
                    "exactFieldSemanticCount" to JsonPrimitive(labels.size),"actualField" to JsonPrimitive(actualField),
                    "nominalAndPositiveGeometry" to JsonPrimitive(positive),"actualListClear" to JsonPrimitive(listClear),
                    "freshActualFieldAndList" to JsonPrimitive(fresh),"noAlternateInputFocus" to JsonPrimitive(noAlternativeFocus),
                    "focusedCandidateCount" to JsonPrimitive(focused.size),"exactRepsLabelCount" to JsonPrimitive(repsLabels.size),
                    "boundRepsPath" to JsonPrimitive(boundReps),"exactRepsTen" to JsonPrimitive(exactRepsValue),
                    "enabledEditableReps" to JsonPrimitive(enabledReps),"exactRepsLabel" to JsonPrimitive(exactRepsLabel),
                    "actualRepsIntersection" to JsonPrimitive(repsIntersection),"noNestedRepsAction" to JsonPrimitive(noNestedReps),
                    "freshActualReps" to JsonPrimitive(freshReps),"fullContained" to JsonPrimitive(full),"topClipOnly" to JsonPrimitive(topClip),
                    "targetBounds" to (field?.rect?.let(::bounds)?:JsonNull),"listBounds" to bounds(list.rect))
                lastShape=shape()
                check(sameNative && rootContained && appWindow && clearIme && actualField && positive && listClear &&
                    (full || topClip)){"Exact owned local invalid load reveal is not a top-only clipped field"}
                check(fresh && noAlternativeFocus){"Exact owned local invalid load reveal is not fresh"}
                val insetSlop=onMain{a,_->
                    check(a.window.decorView===root.decor && root.decor.windowToken===root.token)
                    checkNotNull(ViewCompat.getRootWindowInsets(root.decor)).getInsets(WindowInsetsCompat.Type.systemGestures()) to
                        ViewConfiguration.get(a).scaledTouchSlop
                }
                val inset=insetSlop.first;val slop=insetSlop.second
                val pad=kotlin.math.ceil(24*density.toDouble()).toInt()
                val viewport=list.rect;val f=checkNotNull(field)
                val safe=Rect(maxOf(viewport.left+pad,t.rootBounds.left+pad,root.bounds.left+inset.left+pad),
                    maxOf(viewport.top+pad,t.rootBounds.top+pad,root.bounds.top+inset.top+pad),
                    minOf(viewport.right-pad,t.rootBounds.right-pad,root.bounds.right-inset.right-pad),
                    minOf(viewport.bottom-pad,t.rootBounds.bottom-pad,root.bounds.bottom-inset.bottom-pad))
                return Snap(t,root,list,f,own,safe,slop,full,topClip,
                    if(topClip)viewport.top+margin-f.rect.top else 0,viewport.bottom-margin-f.rect.bottom,focusProof())
            }
            fun observePost(stage:String):Snap{
                check(stage in setOf("sample","final") && attempted && injected==true && physicalRevealCount==1 && restored &&
                    delivery?.get("validActualDelivery")==JsonPrimitive(true) && SystemClock.elapsedRealtime()<deadline)
                val before=checkNotNull(initial);val reference=lastCoherent?:before
                val kept=checkNotNull(retained)
                lastShape=obj("stage" to str("retained-source-refresh"),"retainedSources" to JsonPrimitive(kept.size))
                val direct=readRetainedDragSources(kept,before.t.windowId,deadline)
                var liveLabel:AccessibilityNodeInfo?=null
                try{
                    lastShape=obj("stage" to str("fresh-owned-enumeration"),"retainedSources" to JsonPrimitive(kept.size),
                        "directSourceMatches" to JsonPrimitive(direct.size))
                    val live=freshDragTree(kept,before.t.windowId,deadline);liveLabel=live.repsChildLabel;val t=live.tree
                    val currentRoot=checkNotNull(localActivityImeRoot(t.windowId))
                    val own=t.windows.single{it.id==t.windowId}
                    val list=t.listNode();val field=checkNotNull(live.matches["load"])
                    val reps=checkNotNull(live.matches["reps"])
                    val labels=t.nodes.filter{LocalWorkoutField.THIRD_LOAD.exact(it)}
                    val repsLabels=t.nodes.filter{LocalWorkoutField.THIRD_REPS.exact(it)}
                    val label=repsLabels.singleOrNull()
                    val currentPassiveActions=label?.takeIf{it.path!=reps.path}?.let{passiveDragActionProof(it)}
                    val focused=t.nodes.filter{it.focused}
                    val directLabel=label!=null && label.path==reps.path && label.desc==LocalWorkoutField.THIRD_REPS.literal
                    val passive=label!=null && label.path.size==reps.path.size+1 && label.path.dropLast(1)==reps.path && passiveDragLabel(label)
                    // When a separate known label remains exported it is
                    // the retained source, not a new matching literal.
                    val newPassive=passive && label!=null && "repsLabel" !in kept && liveLabel!=null &&
                        checkNotNull(kept["reps"]).original.desc==LocalWorkoutField.THIRD_REPS.literal &&
                        currentPassiveRepsLabel(checkNotNull(direct["reps"]).source,checkNotNull(liveLabel),label,t.windowId,deadline,list.rect,true)
                    val directOldLabel=direct["repsLabel"]
                    val directReps=checkNotNull(direct["reps"]).node
                    val samePassive=passive && label!=null && liveLabel!=null && live.matches["repsLabel"]==label &&
                        kept["repsLabel"]?.source==liveLabel && directOldLabel!=null && directOldLabel.source==liveLabel &&
                        directOldLabel.node.path.dropLast(1)==directReps.path && passiveDragLabel(directOldLabel.node) &&
                        LocalWorkoutField.THIRD_REPS.exact(directOldLabel.node)
                    val labelBound=label!=null && (directLabel || samePassive || newPassive)
                    val labelMode=when{
                        newPassive->"same-parent-passive-now"
                        samePassive->"retained-passive"
                        directLabel && "repsLabel" in kept->"same-parent-direct-now"
                        directLabel->"retained-direct"
                        else->"unverified"
                    }
                    val noNested=t.nodes.none{it.path.size>reps.path.size && it.path.take(reps.path.size)==reps.path &&
                        (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)}
                    val exactReps=reps.editable && reps.enabled && reps.visible && !reps.scrollable && !reps.dismissable &&
                        reps.text=="10" && reps.path.size>list.path.size && reps.path.take(list.path.size)==list.path &&
                        labelBound && noNested && visibleIntersection(reps.rect,t.rootBounds,list.rect,currentRoot.bounds,own.rect)!=null
                    val exactLoad=labels.size==1 && labels.single()==field && t.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,field) &&
                        field.text=="14" && field.path.size>list.path.size && field.path.take(list.path.size)==list.path &&
                        field.rect.width()/density>=48f && field.rect.height()/density>=48f &&
                        contained(field.rect,t.rootBounds) && field.rect.left>=list.rect.left && field.rect.right<=list.rect.right &&
                        Rect.intersects(field.rect,list.rect)
                    val expectedFocus=focused.size==1 && focused.single()==reps && reps.focused
                    val exactFocus=(focused.isEmpty() && !reps.focused || expectedFocus) &&
                        retainedActualFocus(checkNotNull(kept["root"]).source,checkNotNull(kept["reps"]).source,
                            t.windowId,deadline,expectedFocus)
                    val stableContext=before.t.windowId==t.windowId && before.t.rootBounds==t.rootBounds &&
                        live.matches["root"]?.rect==t.rootBounds && live.matches["list"]==list && list.rect==before.list.rect &&
                        own==before.own && currentRoot.bounds==before.root.bounds &&
                        contained(t.rootBounds,currentRoot.bounds) && contained(t.rootBounds,own.rect) &&
                        LocalModalAdmission.sameNative(before.root.decor,before.root.token,currentRoot.decor,currentRoot.token)
                    val listClear=list.enabled && contained(list.rect,t.rootBounds) &&
                        t.nodes.none{it.visible && it.dismissable && Rect.intersects(it.rect,list.rect)} &&
                        t.windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,list.rect)}
                    val currentIme=localImeWindow()
                    val imeClear=currentRoot.ime==false && currentIme.shown==false && currentIme.count==0 && currentIme.windowId==null
                    val windowUnique=own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                        t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1
                    lastShape=obj("retainedSources" to JsonPrimitive(kept.size),"freshOwnedNodes" to JsonPrimitive(live.nodeCount),
                        "exactLoad" to JsonPrimitive(exactLoad),"exactReps" to JsonPrimitive(exactReps),"exactActualFocus" to JsonPrimitive(exactFocus),
                        "sameRootListWindow" to JsonPrimitive(stableContext),"noDismissibleOrHigher" to JsonPrimitive(listClear),
                        "bothImeClear" to JsonPrimitive(imeClear),"uniqueApplicationWindow" to JsonPrimitive(windowUnique),
                        "currentPassiveLabelActions" to (currentPassiveActions?:JsonNull))
                    check(exactLoad && exactReps && exactFocus && stableContext && listClear && imeClear && windowUnique)
                    val previousLabel=checkNotNull(lastLabel)
                    val currentSource=if(directLabel)checkNotNull(direct["reps"]).source else checkNotNull(liveLabel)
                    val currentPassive=labelMode in setOf("retained-passive","same-parent-passive-now")
                    val actualLabelProof=if(directLabel){
                        // Temporary same-source handle for an actual direct
                        // label; no transfer of identity from an old child.
                        currentDirectRepsLabel(checkNotNull(direct["reps"]).source,checkNotNull(direct["reps"]).node,
                            HeldDragLabel(labelMode,currentSource),t.windowId,deadline)
                    }else samePassive || newPassive
                    val transition=LocalKeyboardAdmission.currentLabelTransition(previousLabel.source,currentSource,
                        previousLabel.passive,currentPassive,actualLabelProof,labelBound && exactReps)
                    lastShape=checkNotNull(lastShape).with("currentLabelSourceAgreement" to JsonPrimitive(transition!=LocalKeyboardAdmission.REJECTED))
                    check(transition!=LocalKeyboardAdmission.REJECTED){"Current label source changed without real representation transition"}
                    val held=if(transition==LocalKeyboardAdmission.LABEL_CHANGED){
                        check(heldLabelSources.size<16)
                        HeldDragLabel(labelMode,AccessibilityNodeInfo.obtain(currentSource)).also{heldLabelSources+=it}
                    }else{
                        check(previousLabel.mode==labelMode && previousLabel.source==currentSource)
                        previousLabel
                    }
                    lastLabel=held
                    val referenceLabel=reference.currentLabel?:checkNotNull(preLabel)
                    val sameLabelAsLast=held.mode==referenceLabel.mode && held.source==referenceLabel.source
                    val receipts=linkedMapOf<String,JsonElement>()
                    var nonGeometry=true;var allBounds=true;var directional=true;var listBoundsSame=false;var topology=true
                    for((kind,item) in kept){
                        val old=item.original
                        val actual=checkNotNull(direct[kind]).node
                        val current=checkNotNull(live.matches[kind])
                        val last=if(reference===before)old else reference.t.nodes.single{it.path==checkNotNull(reference.postPaths[kind])}
                        val samePath=actual.path==current.path
                        // The exact editable source may carry the literal
                        // on itself or a proven immediate passive child;
                        // all other payload changes remain contradictions.
                        val boundRole=dragRole(old,current) && when(kind){
                            "reps"->old.text==current.text && old.hint==current.hint &&
                                (old.desc==current.desc || directLabel && current.desc==LocalWorkoutField.THIRD_REPS.literal ||
                                    newPassive && old.desc==LocalWorkoutField.THIRD_REPS.literal && current.desc.isNullOrEmpty())
                            // A retained passive label may lose its literal
                            // only if that SAME editable parent now has it
                            // directly and the old child's payload is empty.
                            "repsLabel"->dragPayload(old,current) || directLabel &&
                                current.text.isNullOrEmpty() && current.desc.isNullOrEmpty() && current.hint.isNullOrEmpty() &&
                                current.path.dropLast(1)==reps.path
                            else->dragPayload(old,current)
                        }
                        val setTextExact=LocalKeyboardAdmission.expectedSetText(actual.editable,
                            actual.postDragRole?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true) &&
                            LocalKeyboardAdmission.expectedSetText(current.editable,
                                current.postDragRole?.actions?.contains(AccessibilityNodeInfo.ACTION_SET_TEXT)==true)
                        val exactCurrentChildCount=actual.postDragRole?.childCount==current.postDragRole?.childCount
                        val exactCurrentAccessibilityFocus=actual.postDragRole?.accessibilityFocused==current.postDragRole?.accessibilityFocused &&
                            actual.postDragRole?.inputFocusable==current.postDragRole?.inputFocusable
                        val sameActual=dragExact(actual,current)
                        val positive=if(kind in setOf("root","list"))actual.rect==old.rect && current.rect==old.rect else
                            contained(actual.rect,t.rootBounds) && contained(current.rect,t.rootBounds) &&
                            contained(actual.rect,currentRoot.bounds) && contained(current.rect,currentRoot.bounds) &&
                            contained(actual.rect,own.rect) && contained(current.rect,own.rect) &&
                            visibleIntersection(actual.rect,list.rect)!=null && visibleIntersection(current.rect,list.rect)!=null
                        fun direction(r:Rect)=LocalKeyboardAdmission.postDragRect(old.rect.left,old.rect.top,old.rect.right,old.rect.bottom,
                            last.rect.left,last.rect.top,last.rect.right,last.rect.bottom,r.left,r.top,r.right,r.bottom,list.rect.top,list.rect.bottom)
                        fun labelDirection(r:Rect,p:Rect)=LocalKeyboardAdmission.postDragLabel(old.rect.left,old.rect.top,old.rect.right,old.rect.bottom,
                            last.rect.left,last.rect.top,last.rect.right,last.rect.bottom,r.left,r.top,r.right,r.bottom,
                            p.left,p.top,p.right,p.bottom,list.rect.top,list.rect.bottom)
                        val direction=when(kind){
                            "root","list"->actual.rect==old.rect && current.rect==old.rect && last.rect==old.rect
                            "repsLabel"->labelDirection(actual.rect,checkNotNull(direct["reps"]).node.rect) && labelDirection(current.rect,reps.rect)
                            else->direction(actual.rect) && direction(current.rect)
                        }
                        val equal=actual.rect==current.rect
                        receipts[kind]=obj("sameRetainedSource" to JsonPrimitive(true),"refreshed" to JsonPrimitive(true),
                            "reciprocalOwnedAncestors" to JsonPrimitive(true),"uniqueFreshEnumeration" to JsonPrimitive(true),
                            "sameCurrentPath" to JsonPrimitive(samePath),"pathChangedFromBefore" to JsonPrimitive(current.path!=old.path),
                            "boundPayloadRole" to JsonPrimitive(boundRole),"exactCurrentPayloadRoleActionsFocus" to JsonPrimitive(sameActual),
                            "exactSetTextMembership" to JsonPrimitive(setTextExact),"exactCurrentChildCount" to JsonPrimitive(exactCurrentChildCount),
                            "exactCurrentAccessibilityFocus" to JsonPrimitive(exactCurrentAccessibilityFocus),"positiveOwnedIntersection" to JsonPrimitive(positive),"directional" to JsonPrimitive(direction),
                            "sameBounds" to JsonPrimitive(equal),"treeBounds" to bounds(current.rect),"actualBounds" to bounds(actual.rect),
                            "beforeBounds" to bounds(old.rect),"lastCoherentBounds" to bounds(last.rect))
                        nonGeometry=nonGeometry && boundRole && sameActual && setTextExact && exactCurrentChildCount && exactCurrentAccessibilityFocus && positive
                        allBounds=allBounds && equal;directional=directional && direction;topology=topology && samePath
                        if(kind=="list")listBoundsSame=equal && direction
                    }
                    hardScope()
                    val liveRoot=localActivityImeRoot(t.windowId);val keyboard=localImeWindow()
                    val windows=automation.windows.map{w->try{val b=Rect();w.getBoundsInScreen(b)
                        Window(w.id,w.layer,w.type,w.isActive,w.isFocused,b)}finally{w.recycle()}}
                    val rootSame=liveRoot!=null && liveRoot.windowId==currentRoot.windowId && liveRoot.bounds==currentRoot.bounds &&
                        LocalModalAdmission.sameNative(currentRoot.decor,currentRoot.token,liveRoot.decor,liveRoot.token)
                    val clear=liveRoot?.ime==false && keyboard.shown==false && keyboard.count==0 && keyboard.windowId==null
                    val windowClear=windows.singleOrNull{it.id==own.id}==own &&
                        windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                        windows.none{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,list.rect)}
                    val paths=live.matches.mapValues{it.value.path}+("currentRepsLabel" to checkNotNull(label).path)
                    val referencePaths=if(reference===before)kept.mapValues{it.value.original.path}+
                        ("currentRepsLabel" to (kept["repsLabel"]?:checkNotNull(kept["reps"])).original.path)else reference.postPaths
                    val samePathsSinceLast=paths==referencePaths
                    val elapsed=SystemClock.elapsedRealtime()-started
                    val admission=LocalKeyboardAdmission.postDragReadback(attempted && injected==true && physicalRevealCount==1,
                        restored && delivery?.get("validActualDelivery")==JsonPrimitive(true),stableContext && topology,
                        nonGeometry,rootSame,clear,windowClear,exactReps && exactFocus,listBoundsSame,directional,allBounds,elapsed,usedSlots)
                    val readback=obj("slot" to JsonPrimitive(usedSlots),"stage" to str(stage),"elapsedMs" to JsonPrimitive(elapsed),
                        "scopeVerified" to JsonPrimitive(true),"sameRootListWindow" to JsonPrimitive(stableContext),
                        "freshNativeRoot" to JsonPrimitive(rootSame),"freshImeClear" to JsonPrimitive(clear),
                        "freshWindowClear" to JsonPrimitive(windowClear),"exactKnownRepsAndFocus" to JsonPrimitive(exactReps && exactFocus),
                        "listBoundsSame" to JsonPrimitive(listBoundsSame),"allNonGeometry" to JsonPrimitive(nonGeometry),
                        "allRetainedSourcesLocated" to JsonPrimitive(live.matches.keys==kept.keys),
                        "coherentCurrentTopology" to JsonPrimitive(topology),"freshOwnedNodeCount" to JsonPrimitive(live.nodeCount),
                        "samePathsAsLastCoherent" to JsonPrimitive(samePathsSinceLast),
                        "currentRepsLabelMode" to str(labelMode),"currentRepsLabelPositive" to JsonPrimitive(labelBound),
                        "sameCurrentLabelSource" to JsonPrimitive(actualLabelProof && transition!=LocalKeyboardAdmission.REJECTED),
                        "labelRepresentationChanged" to JsonPrimitive(transition==LocalKeyboardAdmission.LABEL_CHANGED),
                        "sameLabelSourceAsLastCoherent" to JsonPrimitive(sameLabelAsLast),
                        "currentRepsLabelBounds" to bounds(checkNotNull(label).rect),
                        "currentPassiveLabelActions" to (currentPassiveActions?:JsonNull),
                        "directional" to JsonPrimitive(directional),"allBoundsEqual" to JsonPrimitive(allBounds),
                        "classification" to str(when(admission){LocalKeyboardAdmission.COHERENT->"coherent"
                            LocalKeyboardAdmission.GEOMETRY_ONLY->"geometry-only";else->"rejected"}),"nodes" to JsonObject(receipts))
                    pendingPostReadback=readback;check(postReadbacks.size<14);postReadbacks+=readback
                    check(admission!=LocalKeyboardAdmission.REJECTED){"Post-drag retained source/geometry admission failed"}
                    val coherent=admission==LocalKeyboardAdmission.COHERENT
                    val full=contained(field.rect,list.rect)
                    val topClip=field.rect.top<list.rect.top && Rect.intersects(field.rect,list.rect) && field.rect.bottom<=list.rect.bottom-margin
                    check(full || topClip)
                    val focusProof=obj("focusedCandidateCount" to JsonPrimitive(focused.size),"exactRepsLabelCount" to JsonPrimitive(repsLabels.size),
                        "boundRepsPath" to JsonPrimitive(expectedFocus),"exactRepsTen" to JsonPrimitive(expectedFocus),
                        "enabledEditableReps" to JsonPrimitive(expectedFocus),"exactRepsLabel" to JsonPrimitive(expectedFocus),
                        "actualRepsIntersection" to JsonPrimitive(expectedFocus),"noNestedRepsAction" to JsonPrimitive(expectedFocus),
                        "freshActualReps" to JsonPrimitive(expectedFocus && coherent),"admitted" to JsonPrimitive(coherent))
                    return Snap(t,currentRoot,list,field,own,before.safe,before.slop,full,topClip,
                        if(topClip)list.rect.top+margin-field.rect.top else 0,list.rect.bottom-margin-field.rect.bottom,focusProof,coherent,
                        if(coherent)DragStableKey(live.matches,checkNotNull(label),held.mode,held.source)else null,
                        paths,held)
                }finally{liveLabel?.recycle();direct.values.forEach{it.source.recycle()}}
            }
            fun sameIdentity(a:Snap,b:Snap)=a.t.windowId==b.t.windowId && a.t.rootBounds==b.t.rootBounds &&
                a.list.path==b.list.path && a.list.rect==b.list.rect && a.field.path==b.field.path &&
                a.own==b.own && a.root.bounds==b.root.bounds && LocalModalAdmission.sameNative(a.root.decor,a.root.token,b.root.decor,b.root.token)
            fun sameGeometry(a:Snap,b:Snap)=sameIdentity(a,b) && a.geometry()==b.geometry()
            fun activeAction(n:Node)=n.visible && n.enabled && (n.clickable || n.actionClick || n.editable)
            fun padded(n:Node)=Rect(n.rect.left-margin,n.rect.top-margin,n.rect.right+margin,n.rect.bottom+margin)
            // Positive same-owned passive row measurement, not a guessed
            // blank area. It is source-audited Text after the exact third
            // active row control, before one exact footer control.
            fun passive(s:Snap):Node?{
                val rest=s.t.exactButtonControl(rowControl(2))?:return null
                return s.t.nodes.filter{n->n.visible && n.enabled && !n.clickable && !n.actionClick && !n.editable && !n.scrollable && !n.dismissable &&
                    n.text?.let{Regex("Medido: [0-9]{2,8}:[0-9]{2}").matches(it)}==true &&
                    n.path.size>s.list.path.size && n.path.take(s.list.path.size)==s.list.path &&
                    contained(n.rect,s.list.rect) && contained(n.rect,s.t.rootBounds) && n.rect.top>=rest.action.rect.bottom}.singleOrNull()
            }
            fun endpoint(s:Snap,kind:KnownButton):ResolvedButton?{
                check(kind==KnownButton.ADD_SET || kind==KnownButton.REMOVE_LAST)
                val button=s.t.exactButtonControl(ExactButton(named=kind))?:return null
                val action=button.action
                return button.takeIf{contained(action.rect,s.list.rect) && contained(action.rect,s.t.rootBounds) &&
                    contained(button.label.rect,action.rect) && action.rect.width()/density>=48f && action.rect.height()/density>=48f &&
                    action.path.size>s.list.path.size && action.path.take(s.list.path.size)==s.list.path}
            }
            fun laneSafe(s:Snap,plan:DragPlan):Boolean{
                val lane=plan.lane;val length=lane.lower-lane.upper
                val required=LocalKeyboardAdmission.topCorrectionTravel(minimum,maximum,s.deficit,s.slop,s.slack)
                val start=passive(s)?:return false;val end=endpoint(s,plan.endKind)?:return false
                return required>=0 && length>=required && length in minimum..maximum && length>s.deficit+s.slop && length<=s.slack &&
                    start.path==plan.passivePath && start.rect==plan.passiveRect && stableButton(s.t,end)==plan.end &&
                    start.rect.bottom<=end.action.rect.top && start.rect.contains(lane.x,lane.upper) && end.action.rect.contains(lane.x,lane.lower) &&
                    !s.safe.isEmpty && contained(lane.path,s.safe) && contained(lane.path,s.list.rect) &&
                    contained(lane.path,s.t.rootBounds) && freshLocalKeyboardNode(s.t,start){sameRunningMeasure(start.text,it)} && freshLocalKeyboardNode(s.t,end.action) &&
                    s.t.nodes.none{n->activeAction(n) && padded(n).contains(lane.x,lane.upper)} &&
                    s.t.nodes.none{n->activeAction(n) && n.path!=end.action.path && n.rect.contains(lane.x,lane.lower)} &&
                    s.t.windows.none{it.id!=s.own.id && it.layer>s.own.layer && Rect.intersects(it.rect,lane.path)} &&
                    s.t.nodes.none{it.visible && it.dismissable && Rect.intersects(it.rect,lane.path)}
            }
            fun resolveLane(s:Snap):DragPlan?{
                val startTravel=LocalKeyboardAdmission.topCorrectionTravel(minimum,maximum,s.deficit,s.slop,s.slack)
                val start=passive(s)?:return null
                if(startTravel<0 || s.safe.isEmpty)return null
                for(kind in listOf(KnownButton.ADD_SET,KnownButton.REMOVE_LAST)){
                    val end=endpoint(s,kind)?:continue
                    // Intersect actual start/end x ranges and safe region;
                    // no hardcoded screen coordinates or probing gesture.
                    val x0=maxOf(start.rect.left+1,end.action.rect.left+1,s.safe.left+1)
                    val x1=minOf(start.rect.right-2,end.action.rect.right-2,s.safe.right-2)
                    if(x0>x1)continue
                    for(travel in startTravel..minOf(maximum,s.slack)){
                        val lo=maxOf(start.rect.top+1,end.action.rect.top+1-travel,s.safe.top+1)
                        val hi=minOf(start.rect.bottom-2,end.action.rect.bottom-2-travel,s.safe.bottom-2-travel)
                        if(lo>hi)continue
                        for(x in listOf((x0+x1)/2,x0+(x1-x0)/4,x0+(x1-x0)*3/4,x0,x1).distinct()){
                            // Remove all padded actions from the actual
                            // possible DOWN y interval, never allow a DOWN
                            // merely because the destination is a known row.
                            val occupied=s.t.nodes.filter(::activeAction).map(::padded).filter{x>=it.left && x<it.right}
                                .map{maxOf(lo,it.top) to minOf(hi+1,it.bottom)}.filter{it.first<it.second}.sortedBy{it.first}
                            val free=mutableListOf<Pair<Int,Int>>();var cursor=lo
                            for((top,bottom) in occupied){if(top>cursor)free+=cursor to top;cursor=maxOf(cursor,bottom)}
                            if(cursor<=hi)free+=cursor to hi+1
                            for((top,bottom) in free){
                                check(SystemClock.elapsedRealtime()<deadline)
                                val upper=(top+bottom-1)/2
                                val candidate=DragPlan(SwipeLane(x,upper,upper+travel),start.path,Rect(start.rect),kind,stableButton(s.t,end))
                                if(laneSafe(s,candidate))return candidate
                            }
                        }
                    }
                }
                return null
            }
            fun deliver(plan:DragPlan,armed:Snap){
                val lane=plan.lane
                val bindingCallback=onMain{a,_->
                    check(a.window.decorView===armed.root.decor && a.window.decorView.windowToken===armed.root.token)
                    val original=checkNotNull(a.window.callback);val observer=ShortDragObserver(original)
                    try{
                        a.window.callback=observer
                        check(a.window.callback===observer)
                    }catch(e:Throwable){
                        if(a.window.callback===observer)a.window.callback=original
                        throw e
                    }
                    ShortDragBinding(a.window,original,observer)
                }
                var failure:Throwable?=null
                try{
                    hardScope();val final=observe()
                    check(sameGeometry(armed,final) && laneSafe(final,plan))
                    val preReps=final.t.nodes.single{it.path==binding.repsPath}
                    val preRepsLabel=final.t.nodes.single{LocalWorkoutField.THIRD_REPS.exact(it)}
                    val ownPreLabel=preRepsLabel.path==binding.repsLabelPath &&
                        (preRepsLabel.path==preReps.path && preRepsLabel.desc==LocalWorkoutField.THIRD_REPS.literal ||
                            preRepsLabel.path.size==preReps.path.size+1 && preRepsLabel.path.dropLast(1)==preReps.path &&
                            !preRepsLabel.editable && !preRepsLabel.focused && !preRepsLabel.clickable &&
                            !preRepsLabel.actionClick && !preRepsLabel.scrollable && !preRepsLabel.dismissable)
                    val preFocus=final.t.nodes.filter{it.focused}
                    check(ownPreLabel && preReps.text=="10" && preReps.visible && preReps.enabled && preReps.editable &&
                        !preReps.scrollable && !preReps.dismissable && preReps.path.size>final.list.path.size &&
                        preReps.path.take(final.list.path.size)==final.list.path &&
                        visibleIntersection(preReps.rect,final.t.rootBounds,final.list.rect,final.root.bounds,final.own.rect)!=null &&
                        visibleIntersection(preRepsLabel.rect,preReps.rect,final.list.rect)!=null &&
                        final.t.nodes.none{it.path.size>preReps.path.size && it.path.take(preReps.path.size)==preReps.path &&
                            (it.editable || it.clickable || it.actionClick || it.scrollable || it.dismissable)} &&
                        (preFocus.isEmpty() && !preReps.focused || preFocus.singleOrNull()==preReps))
                    val targets=linkedMapOf("root" to final.t.nodes.single{it.path.isEmpty()},"list" to final.list,
                        "load" to final.field,"reps" to preReps)
                    if(binding.repsLabelPath!=binding.repsPath)targets["repsLabel"]=preRepsLabel
                    check(retained==null);retained=retainDragSources(final.t,targets,deadline)
                    val kept=checkNotNull(retained)
                    val initialMode=if("repsLabel" in kept)"retained-passive"else "retained-direct"
                    val labelSource=checkNotNull(kept["repsLabel"]?:kept["reps"]).source
                    val initialLabel=HeldDragLabel(initialMode,AccessibilityNodeInfo.obtain(labelSource))
                    heldLabelSources+=initialLabel;preLabel=initialLabel;lastLabel=initialLabel
                    check(retainedActualFocus(checkNotNull(kept["root"]).source,checkNotNull(kept["reps"]).source,
                        final.t.windowId,deadline,preReps.focused))
                    hardScope()
                    // Retaining source objects is read-only but takes real
                    // time. Re-prove the untouched physical lane and its
                    // exact current source immediately before the gesture.
                    val armedFresh=observe()
                    check(sameGeometry(final,armedFresh) && laneSafe(armedFresh,plan) &&
                        ordinaryDragSourceAgrees(armedFresh.t,armedFresh.field,kept,deadline))
                    val armedMatches=kept.mapValues{(_,source)->armedFresh.t.nodes.single{it.path==source.original.path}}
                    val armedLabel=armedFresh.t.nodes.single{LocalWorkoutField.THIRD_REPS.exact(it)}
                    preArmPassiveLabelActions=if(initialLabel.passive)passiveDragActionProof(armedLabel)else null
                    check(armedMatches==kept.mapValues{it.value.original})
                    check(verifiedDragStableKey(armedFresh.t,armedMatches,kept,armedLabel,initialLabel,deadline)==
                        DragStableKey(armedMatches,armedLabel,initialMode,initialLabel.source) && laneSafe(armedFresh,plan))
                    val finalRoot=checkNotNull(localActivityImeRoot(final.t.windowId))
                    check(LocalModalAdmission.sameNative(binding.root.decor,binding.root.token,finalRoot.decor,finalRoot.token) &&
                        finalRoot.bounds==final.root.bounds && finalRoot.ime==false &&
                        localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null} &&
                        onMain{a,_->a.window===bindingCallback.window && a.window.callback===bindingCallback.observer} &&
                        deadline-SystemClock.elapsedRealtime()>=gestureSteps*60L+600L)
                    bindingCallback.observer.arm=ShortDragArm(SystemClock.uptimeMillis())
                    selected=plan;attempted=true;gestureSlot=usedSlots
                    val dragStarted=SystemClock.elapsedRealtime()
                    injected=device.swipe(lane.x,lane.upper,lane.x,lane.lower,gestureSteps)
                    check(injected==true){"Actual local short top drag failed"}
                    physicalRevealCount++
                    durationMs=SystemClock.elapsedRealtime()-dragStarted
                    lastSwipeEndElapsed=SystemClock.elapsedRealtime()
                    report=report.with("localPhysicalRevealCount" to JsonPrimitive(physicalRevealCount))
                }catch(e:Throwable){failure=e;throw e}
                finally{
                    bindingCallback.observer.arm=null
                    val restore=runCatching{
                        var outcome:Result<Unit>?=null
                        instrumentation.runOnMainSync{outcome=runCatching{
                            check(bindingCallback.window.callback===bindingCallback.observer)
                            bindingCallback.window.callback=bindingCallback.original
                            check(bindingCallback.window.callback===bindingCallback.original)
                        }}
                        checkNotNull(outcome).getOrThrow()
                        onMain{a,_->check(a.window===bindingCallback.window && a.window.callback===bindingCallback.original)}
                    }
                    restored=restore.isSuccess
                    val read=bindingCallback.observer.readback();val events=read.events
                    val complete=events.all{it.historySize==it.history.size && (it.action==MotionEvent.ACTION_MOVE || it.historySize==0)}
                    val samples=events.flatMap{e->e.history.map{ShortDragSample(e,it,true)}+ShortDragSample(e,e.current,false)}
                    val stationaryUnhandled=if(!read.captureFailed && !read.overflow && complete && samples.size==read.sampleCount)
                        LocalKeyboardAdmission.dragDeliveryStationaryUnhandledMoveCount(lane.x,lane.upper,lane.lower,armed.slop,
                            samples.map{it.event.action}.toIntArray(),samples.map{it.event.pointers}.toIntArray(),
                            samples.map{it.event.pointerId}.toIntArray(),samples.map{it.point.x}.toFloatArray(),
                            samples.map{it.point.y}.toFloatArray(),samples.map{it.point.fromArmMs}.toLongArray(),
                            samples.map{it.event.downFromArmMs}.toLongArray(),samples.map{it.historical}.toBooleanArray(),
                            samples.map{it.event.handled}.toBooleanArray())else -1
                    val valid=stationaryUnhandled>=0
                    fun point(p:ShortDragPoint)=obj("x" to (if(p.x.isFinite())JsonPrimitive(p.x)else JsonNull),
                        "y" to (if(p.y.isFinite())JsonPrimitive(p.y)else JsonNull),"fromArmMs" to JsonPrimitive(p.fromArmMs))
                    delivery=obj("callbackRestored" to JsonPrimitive(restored),"captureFailed" to JsonPrimitive(read.captureFailed),
                        "overflow" to JsonPrimitive(read.overflow),"validActualDelivery" to JsonPrimitive(valid),
                        "totalSampleCount" to JsonPrimitive(read.sampleCount),
                        "stationaryUnhandledMoveCount" to (if(valid)JsonPrimitive(stationaryUnhandled)else JsonNull),
                        "events" to JsonArray(events.map{e->obj(
                            "action" to JsonPrimitive(e.action),"pointers" to JsonPrimitive(e.pointers),"pointerId" to JsonPrimitive(e.pointerId),
                            "downFromArmMs" to JsonPrimitive(e.downFromArmMs),"current" to point(e.current),
                            "historySize" to JsonPrimitive(e.historySize),"history" to JsonArray(e.history.map(::point)),
                            "originalHandled" to JsonPrimitive(e.handled))}))
                    restore.exceptionOrNull()?.let{e->failure?.addSuppressed(e)?:throw e}
                    if(failure==null)check(valid && restored){"Actual passive-down drag delivery did not prove one monotonic gesture beyond touch slop"}
                }
            }
            fun settle(){check(deadline-SystemClock.elapsedRealtime()>=300L);SystemClock.sleep(300)}
            fun success(before:Snap,after:Snap):LocalInvalidLoadHandoff{
                check(physicalRevealCount==(if(attempted)1 else 0) && accessibilityActionCount==navBefore &&
                    stablePre>=200L && stablePost>=200L && SystemClock.elapsedRealtime()<=deadline &&
                    (if(attempted)restored && delivery?.get("validActualDelivery")==JsonPrimitive(true) else delivery==null))
                checkTarget(after.t,after.field,minSize=true,listTarget=true)
                if(attempted){
                    val kept=checkNotNull(retained);val label=checkNotNull(after.currentLabel)
                    val expected=kept.mapValues{(kind,_)->after.t.nodes.single{it.path==checkNotNull(after.postPaths[kind])}}
                    val expectedLabel=after.t.nodes.single{it.path==checkNotNull(after.postPaths["currentRepsLabel"])}
                    hardScope()
                    check(verifiedDragStableKey(after.t,expected,kept,expectedLabel,label,deadline)==after.postKey)
                    val ordinary=tree(false,after.t.windowId,postDragRoles=true)
                    val exact=ordinary.nodes.single{LocalWorkoutField.THIRD_LOAD.exact(it)}
                    check(ordinary.exactPreWorkoutField(LocalWorkoutField.THIRD_LOAD,exact) && exact.text=="14" &&
                        exact.path==after.field.path && exact.rect==after.field.rect && ordinary.listNode().rect==after.list.rect &&
                        ordinary.rootBounds==after.t.rootBounds && freshLocalKeyboardNode(ordinary,exact) && ordinaryDragSourceAgrees(ordinary,exact,kept,deadline))
                    checkTarget(ordinary,exact,minSize=true,listTarget=true)
                    hardScope()
                    val finalRoot=checkNotNull(localActivityImeRoot(after.t.windowId))
                    check(LocalModalAdmission.sameNative(after.root.decor,after.root.token,finalRoot.decor,finalRoot.token) &&
                        finalRoot.bounds==after.root.bounds && finalRoot.ime==false &&
                        localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null})
                    val finalWindows=automation.windows.map{w->try{val r=Rect();w.getBoundsInScreen(r)
                        Window(w.id,w.layer,w.type,w.isActive,w.isFocused,r)}finally{w.recycle()}}
                    check(finalWindows.singleOrNull{it.id==after.own.id}==after.own &&
                        finalWindows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                        finalWindows.none{it.id!=after.own.id && it.layer>after.own.layer && Rect.intersects(it.rect,after.list.rect)})
                }
                val targetNodes=linkedMapOf("root" to after.t.nodes.single{it.path.isEmpty()},"list" to after.list,"load" to after.field)
                val handoffSources=if(attempted){
                    val kept=checkNotNull(retained);val copied=linkedMapOf<String,RetainedDragSource>()
                    try{
                        for((kind,node) in targetNodes)copied[kind]=RetainedDragSource(
                            AccessibilityNodeInfo.obtain(checkNotNull(kept[kind]).source),node)
                        copied
                    }catch(e:Throwable){copied.values.forEach{it.source.recycle()};throw e}
                }else retainDragSources(after.t,targetNodes,deadline)
                val handed=try{
                    val nativeWindow=onMain{a,_->
                        check(a.window.decorView===after.root.decor && after.root.decor.windowToken===after.root.token)
                        a.window
                    }
                    LocalInvalidLoadHandoff(after.root,nativeWindow,expected,frozenDraft,handoffSources)
                }catch(e:Throwable){handoffSources.values.forEach{it.source.recycle()};throw e}
                try{
                val elapsed=SystemClock.elapsedRealtime()-started;check(elapsed<=5000L)
                record("local-invalid-load-reveal-verified","localInvalidLoadReveal" to obj(
                    "mode" to str(if(attempted)"one-top-drag" else "already-interior"),"elapsedMs" to JsonPrimitive(elapsed),
                    "preStableMs" to JsonPrimitive(stablePre),"postStableMs" to JsonPrimitive(stablePost),"slotsUsed" to JsonPrimitive(usedSlots),
                    "keyScopeVerified" to JsonPrimitive(true),"sameCurrentRootListField" to JsonPrimitive(true),
                    "bothImeClear" to JsonPrimitive(true),"sameRawVmTimelineAndValues" to JsonPrimitive(true),
                    "accessibilityActionsUnchanged" to JsonPrimitive(true),"exactFullPhysicalTarget" to JsonPrimitive(true),
                    "wholeDraftAndQueueFrozen" to JsonPrimitive(true),"noAlternateInputFocus" to JsonPrimitive(true),
                    "preFocusProof" to before.focusProof,"postFocusProof" to after.focusProof,
                    "postDragReadbacks" to JsonArray(postReadbacks.toList()),
                    "ordinaryExactSourceAgreed" to (if(attempted)JsonPrimitive(true)else JsonNull),
                    "fullFinalRetainedKeyAgreed" to (if(attempted)JsonPrimitive(true)else JsonNull),
                    "preArmedRetainedKeyAgreed" to (if(attempted)JsonPrimitive(true)else JsonNull),
                    "preGestureLabelMode" to (preLabel?.mode?.let(::str)?:JsonNull),
                    "preArmPassiveLabelActions" to (preArmPassiveLabelActions?:JsonNull),"gestureSlot" to (gestureSlot?.let{JsonPrimitive(it)}?:JsonNull),"physicalAttempted" to JsonPrimitive(attempted),"physicalInjected" to (injected?.let{JsonPrimitive(it)}?:JsonNull),
                    "physicalRevealCount" to JsonPrimitive(physicalRevealCount),"listBounds" to bounds(before.list.rect),
                    "beforeTarget" to bounds(before.field.rect),"afterTarget" to bounds(after.field.rect),
                    "safeBounds" to (selected?.let{bounds(before.safe)}?:JsonNull),
                    "passiveStartBounds" to (selected?.let{bounds(it.passiveRect)}?:JsonNull),
                    "ownedUpControl" to (selected?.let{str(it.endKind.name)}?:JsonNull),
                    "upControlBounds" to (selected?.let{bounds(it.end.actionRect)}?:JsonNull),
                    "actualTouchDelivery" to (delivery?:JsonNull),"density" to JsonPrimitive(density),
                    "marginPx" to JsonPrimitive(margin),"touchSlopPx" to JsonPrimitive(before.slop),
                    "minimumTravelPx" to JsonPrimitive(minimum),"maximumTravelPx" to JsonPrimitive(maximum),
                    "deficitPx" to JsonPrimitive(before.deficit),"opposingSlackPx" to JsonPrimitive(before.slack),
                    "travelPx" to JsonPrimitive(selected?.let{it.lane.lower-it.lane.upper}?:0),
                    "lane" to (selected?.let{JsonArray(listOf(it.lane.x,it.lane.upper,it.lane.lower).map{v->JsonPrimitive(v)})}?:JsonNull),
                    "steps" to JsonPrimitive(if(attempted)gestureSteps else 0),"gestureMs" to (durationMs?.let{JsonPrimitive(it)}?:JsonNull)),
                    "localPhysicalRevealCount" to JsonPrimitive(physicalRevealCount))
                return handed
                }catch(e:Throwable){handed.recycle();throw e}
            }
            try{
                repeat(7){slot->
                    usedSlots=slot+1
                    hardScope();val observed=if(attempted)observePost("sample")else observe()
                    if(!attempted){
                        val candidate=initialCandidate
                        if(candidate!=null)check(sameIdentity(candidate,observed)){"Local invalid reveal field/root/list identity changed"}
                        val now=SystemClock.elapsedRealtime()
                        if(candidate==null || !sameGeometry(candidate,observed)){initialCandidate=observed;initialSince=now}
                        if(now-initialSince<200L){settle();return@repeat}
                        stablePre=now-initialSince
                        hardScope();val fresh=observe()
                        check(sameGeometry(observed,fresh)){"Local invalid reveal fresh geometry changed"}
                        initial=fresh
                        if(fresh.full){stablePost=stablePre;return success(fresh,fresh)}
                        check(fresh.topClip)
                        val plan=checkNotNull(resolveLane(fresh)){"No safe positive passive-down / known owned-control-UP lane"}
                        selected=plan
                        hardScope();val armed=observe()
                        check(sameGeometry(fresh,armed) && laneSafe(armed,plan)){"Local short drag target/lane changed"}
                        deliver(plan,armed)
                        check(SystemClock.elapsedRealtime()<=deadline)
                        settle();return@repeat
                    }
                    val before=checkNotNull(initial);val r=observed.field.rect;val old=before.field.rect
                    check(before.t.windowId==observed.t.windowId && before.t.rootBounds==observed.t.rootBounds &&
                        before.list.rect==observed.list.rect && before.own==observed.own && r.left==old.left && r.right==old.right &&
                        r.top>=old.top && r.bottom>=old.bottom && r.top-old.top==r.bottom-old.bottom &&
                        r.bottom<=observed.list.rect.bottom){"Local short top correction crossed opposite edge or moved wrong way"}
                    // A positively classified geometry-only transition is not
                    // movement, stability or an action. It consumes only
                    // this already-budgeted 300ms read-only poll.
                    if(!observed.coherent){postCandidate=null;postSince=0L;stablePost=0L;settle();return@repeat}
                    lastCoherent=observed
                    val previousRect=previousPostRect
                    check(previousRect==null || r.top>=previousRect.top && r.bottom>=previousRect.bottom){"Local short top correction regressed"}
                    previousPostRect=Rect(r)
                    val progressed=LocalKeyboardAdmission.topProgress(old.top,old.bottom,r.top,r.bottom,
                        observed.list.rect.top,observed.list.rect.bottom,margin)
                    if(!progressed || !observed.full){postCandidate=null;postSince=0L;settle();return@repeat}
                    val now=SystemClock.elapsedRealtime()
                    if(postCandidate==null || !sameGeometry(checkNotNull(postCandidate),observed)){postCandidate=observed;postSince=now}
                    if(now-postSince<200L){settle();return@repeat}
                    stablePost=now-postSince
                    hardScope();val fresh=observePost("final")
                    if(!fresh.coherent){postCandidate=null;postSince=0L;stablePost=0L;settle();return@repeat}
                    // A real, independently re-proved direct/passive
                    // representation change is a new candidate, never
                    // inherited stability from the previous source.
                    if(fresh.currentLabel?.mode!=observed.currentLabel?.mode){
                        check(checkNotNull(fresh.currentLabel).passive!=checkNotNull(observed.currentLabel).passive)
                        lastCoherent=fresh;previousPostRect=Rect(fresh.field.rect)
                        postCandidate=null;postSince=0L;stablePost=0L;settle();return@repeat
                    }
                    check(sameGeometry(observed,fresh))
                    lastCoherent=fresh
                    return success(before,fresh)
                }
                error("Local short top correction did not prove stable full target within original reveal slots")
            }catch(e:Throwable){
                runCatching{record("local-invalid-load-reveal-failed","localInvalidLoadRevealFailure" to obj(
                    "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"slotsUsed" to JsonPrimitive(usedSlots),
                    "physicalAttempted" to JsonPrimitive(attempted),"physicalInjected" to (injected?.let{JsonPrimitive(it)}?:JsonNull),
                    "physicalRevealCount" to JsonPrimitive(physicalRevealCount),"scope" to (lastScope?:JsonNull),
                    "geometry" to (lastShape?:JsonNull),"laneSelected" to JsonPrimitive(selected!=null),
                    "lane" to (selected?.let{JsonArray(listOf(it.lane.x,it.lane.upper,it.lane.lower).map{v->JsonPrimitive(v)})}?:JsonNull),
                    "passiveStartBounds" to (selected?.let{bounds(it.passiveRect)}?:JsonNull),
                    "ownedUpControl" to (selected?.let{str(it.endKind.name)}?:JsonNull),
                    "upControlBounds" to (selected?.let{bounds(it.end.actionRect)}?:JsonNull),
                    "actualTouchDelivery" to (delivery?:JsonNull),"postDragReadbacks" to JsonArray(postReadbacks.toList()),
                    "gestureSlot" to (gestureSlot?.let{JsonPrimitive(it)}?:JsonNull),"preArmPassiveLabelActions" to (preArmPassiveLabelActions?:JsonNull),
                    "lastPostDragReadback" to (pendingPostReadback?:JsonNull)))}
                throw e
            }finally{heldLabelSources.forEach{it.source.recycle()};retained?.values?.forEach{it.source.recycle()}}
        }
        fun hideDefaultModalIme(windowId:Int,expected:RestState,mode:LocalModalAdmission.Mode=LocalModalAdmission.Mode.DEFAULT_SAVE,
            shownInputRoot:DefaultModalImeRoot?=null):DefaultModalImeRoot{
            check(accessibilityNavigation && admittedVenue && expected.owner==uid && expected.capture==capture)
            check(shownInputRoot==null || !focusedDefault && !normalProbe &&
                (mode==LocalModalAdmission.Mode.DEFAULT_SAVE || mode==LocalModalAdmission.Mode.OVERRIDE &&
                    expected.exercise==0 && expected.set==2 && expected.duration==10L && expected.running) &&
                shownInputRoot.ready && shownInputRoot.ime==true)
            val started=SystemClock.elapsedRealtime();val deadline=started+5000L
            val selector=button(mode.confirm)
            var stage="readiness";var beforeWindow:Boolean?=null;var beforeInsets:Boolean?=null
            var keyAttempted=false;var keyInjected:Boolean?=null;var verified=false
            var lastImeWindow:Boolean?=null
            var postImeWindow:Boolean?=null;var postImeInsets:Boolean?=null
            var postSameRoot:Boolean?=null;var postSameToken:Boolean?=null
            var boundRoot:DefaultModalImeRoot?=shownInputRoot;var lastRoot:DefaultModalImeRoot?=null
            fun remaining()=deadline-SystemClock.elapsedRealtime()
            fun hardScope(){
                check(owned(focus=false) && mode.matchesTimer(expected.set,expected.duration) && app.database.setting(uid,"rest.default.duration")==mode.defaultBefore.toString() &&
                    app.database.draft(uid)?.let{it["userId"]==str(uid) && it["routineId"]==str(routine) && it["submitted"]==JsonPrimitive(false)}==true &&
                    app.timer.state()?.let{focusedTimeline(it,expected)}==true)
                check(onMain{_,vm->vm.state.restDefaultDuration==mode.defaultBefore &&
                    vm.state.draft?.let{it["userId"]==str(uid) && it["routineId"]==str(routine) && it["submitted"]==JsonPrimitive(false)}==true &&
                    vm.state.rest?.let{focusedTimeline(it,expected)}==true})
            }
            fun snapshot():Pair<Boolean,DefaultModalImeRoot>? {
                hardScope()
                val t=runCatching{tree(true,windowId)}.getOrNull()?:return null
                val fields=t.nodes.filter{it.visible && it.editable}
                val titles=t.nodes.count{it.visible && it.text==mode.title}
                check(titles<=1 && fields.size<=1){"Ambiguous owned default modal"}
                if(titles!=1 || fields.singleOrNull()?.text!=mode.input || t.exactButtonControl(selector)==null)return null
                val own=t.windows.singleOrNull{it.id==windowId}?:return null
                if(own.type!=AccessibilityWindowInfo.TYPE_APPLICATION || !(own.active||own.focused))return null
                val root=defaultModalImeRoot(windowId);lastRoot=root
                if(!root.ready || boundRoot?.let{it.view!==root.view || it.token!==root.token}==true)return null
                val shown=imeVisible();lastImeWindow=shown
                hardScope()
                return shown to root
            }
            fun proof()=obj("stage" to str(stage),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                "beforeImeWindow" to (beforeWindow?.let{JsonPrimitive(it)}?:JsonNull),
                "beforeDialogImeInsets" to (beforeInsets?.let{JsonPrimitive(it)}?:JsonNull),
                "lastImeWindow" to (lastImeWindow?.let{JsonPrimitive(it)}?:JsonNull),
                "lastDialogImeInsets" to (lastRoot?.ime?.let{JsonPrimitive(it)}?:JsonNull),
                "postImeWindow" to (postImeWindow?.let{JsonPrimitive(it)}?:JsonNull),
                "postDialogImeInsets" to (postImeInsets?.let{JsonPrimitive(it)}?:JsonNull),
                "postSameBoundRoot" to (postSameRoot?.let{JsonPrimitive(it)}?:JsonNull),
                "postSameBoundToken" to (postSameToken?.let{JsonPrimitive(it)}?:JsonNull),
                "dialogRootCount" to (lastRoot?.let{JsonPrimitive(it.count)}?:JsonNull),
                "dialogRootNonActivity" to (lastRoot?.let{JsonPrimitive(it.nonActivity)}?:JsonNull),
                "dialogRootAttached" to (lastRoot?.let{JsonPrimitive(it.attached)}?:JsonNull),
                "dialogRootShown" to (lastRoot?.let{JsonPrimitive(it.shown)}?:JsonNull),
                "dialogRootFocused" to (lastRoot?.let{JsonPrimitive(it.focused)}?:JsonNull),
                "dialogInsetsAvailable" to (lastRoot?.let{JsonPrimitive(it.ime!=null)}?:JsonNull),
                "mode" to str(if(keyAttempted)"one-back-key" else if(verified)"already-clear" else "unverified"),
                "keyAttempted" to JsonPrimitive(keyAttempted),"keyInjected" to (keyInjected?.let{JsonPrimitive(it)}?:JsonNull),
                "sameDialogAndExactInput" to JsonPrimitive(verified),"bothImeAbsent" to JsonPrimitive(verified),
                "sameOwnedTimeline" to JsonPrimitive(verified))
            try {
                while(true){
                    check(remaining()>0L){"Default modal IME readiness exceeded original budget"}
                    val first=snapshot()
                    if(first!=null && first.first==first.second.ime){
                        val fresh=snapshot()
                        if(fresh!=null && fresh.first==first.first && fresh.second.ime==first.second.ime && fresh.second.view===first.second.view && fresh.second.token===first.second.token){
                            hardScope()
                            // Reobserve both actual IME signals after the last
                            // scope reads, immediately before the only key.
                            val armedRoot=defaultModalImeRoot(windowId);val armedShown=imeVisible()
                            lastRoot=armedRoot;lastImeWindow=armedShown
                            if(armedRoot.ready && armedRoot.view===fresh.second.view && armedRoot.token===fresh.second.token &&
                                armedRoot.ime==fresh.second.ime && armedShown==fresh.first){
                                check(remaining()>0L)
                                beforeWindow=armedShown;beforeInsets=armedRoot.ime;boundRoot=armedRoot
                                if(armedShown){
                                    stage="one-back-key";keyAttempted=true
                                    keyInjected=device.pressKeyCode(KeyEvent.KEYCODE_BACK)
                                    check(keyInjected==true){"Actual default modal Back key injection failed"}
                                }
                                break
                            }
                        }
                    }
                    val left=remaining();check(left>0L);SystemClock.sleep(minOf(50L,left))
                }
                stage="post-ime-verification"
                val left=remaining();check(left>0L)
                waitReal(left){
                    postImeWindow=runCatching{imeVisible()}.getOrNull()
                    val postRoot=runCatching{defaultModalImeRoot(windowId)}.getOrNull()
                    postImeInsets=postRoot?.ime
                    postSameRoot=postRoot?.let{it.view!=null && it.view===boundRoot?.view}
                    postSameToken=postRoot?.let{it.token!=null && it.token===boundRoot?.token}
                    val actual=snapshot()
                    if(actual!=null){
                        postImeWindow=actual.first;postImeInsets=actual.second.ime
                        postSameRoot=actual.second.view===boundRoot?.view;postSameToken=actual.second.token===boundRoot?.token
                    }
                    actual!=null && !actual.first && actual.second.ime==false && actual.second.view===boundRoot?.view && actual.second.token===boundRoot?.token
                }
                check(remaining()>=0L);verified=true;stage="verified"
                val imeReceipt=(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"defaultModalIme" else "overrideModalIme") to proof()
                if(shownInputRoot!=null){
                    val armed=checkNotNull(boundRoot);val after=checkNotNull(lastRoot)
                    val sameArmed=LocalModalAdmission.sameNative(shownInputRoot.view,shownInputRoot.token,armed.view,armed.token)
                    val sameAfter=LocalModalAdmission.sameNative(shownInputRoot.view,shownInputRoot.token,after.view,after.token)
                    check(sameArmed && sameAfter && postImeWindow==false && postImeInsets==false)
                    record(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"default-modal-ime-verified"else "override-modal-ime-verified",
                        imeReceipt,(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"integratedDefaultImeHandoff"else "integratedOverrideImeHandoff") to obj(
                        "priorInputGenuineDualImeShown" to JsonPrimitive(true),"sameInputRootAndTokenAtArm" to JsonPrimitive(sameArmed),
                        "sameInputRootAndTokenAfterHide" to JsonPrimitive(sameAfter),"bothImeAbsent" to JsonPrimitive(true),
                        "oneBackAttempted" to JsonPrimitive(keyAttempted),"naturallyAlreadyClear" to JsonPrimitive(!keyAttempted)))
                }else record(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"default-modal-ime-verified" else "override-modal-ime-verified",imeReceipt)
                return checkNotNull(lastRoot)
            }catch(e:Throwable){
                runCatching{record(if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"default-modal-ime-failed" else "override-modal-ime-failed",
                    (if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"defaultModalIme" else "overrideModalIme") to proof())};throw e
            }
        }
        fun waitDefaultPostConfirm(windowId:Int,expected:RestState,requireDefaults:Boolean,integratedDefault:Boolean=false){
            check(accessibilityNavigation && admittedVenue &&
                (!integratedDefault || requireDefaults && !focusedDefault && !normalProbe))
            val started=SystemClock.elapsedRealtime()
            val samples=mutableListOf<JsonObject>();var previous:JsonObject?=null;var last:JsonObject?=null;var passed=false
            fun nullable(value:Boolean?)=value?.let{JsonPrimitive(it)}?:JsonNull
            fun safe(block:()->Boolean)=nullable(runCatching(block).getOrNull())
            fun sample(){
                // Preserve the old predicates. Integrated-only success
                // also requires this same complete actual final sample,
                // not a later successful lookup after an incomplete trace.
                val activeFlags=runCatching{
                    val active=automation.rootInActiveWindow
                    try{Triple(active!=null,active?.packageName?.toString()==app.packageName,
                        if(integratedDefault)active?.windowId else null)}finally{active?.recycle()}
                }.getOrNull()
                val t=runCatching{tree()}.getOrNull()
                val windowFlags=runCatching{
                    var modalPresent=false;var ownRoots=0
                    for(w in automation.windows)try{
                        if(w.id==windowId)modalPresent=true
                        if(w.type==AccessibilityWindowInfo.TYPE_APPLICATION){val r=w.root;try{if(r?.packageName?.toString()==app.packageName)ownRoots++}finally{r?.recycle()}}
                    }finally{w.recycle()}
                    modalPresent to ownRoots
                }.getOrNull()
                val modalTree=if(windowFlags?.first==true)runCatching{tree(true,windowId)}.getOrNull()else null
                fun modalFlag(block:(Tree)->Boolean):JsonElement=when(windowFlags?.first){
                    false->JsonPrimitive(false)
                    true->nullable(modalTree?.let{runCatching{block(it)}.getOrNull()})
                    null->JsonNull
                }
                val rawDraft=if(integratedDefault)app.database.draft(uid)else null
                val vm=runCatching{onMain{a,v->val base=obj(
                    "lifecycleResumed" to JsonPrimitive(a.lifecycle.currentState==Lifecycle.State.RESUMED),
                    "activityFocused" to JsonPrimitive(a.hasWindowFocus()),"screenSession" to JsonPrimitive(v.editors.screen.value=="session"),
                    "vmBusy" to JsonPrimitive(v.state.busy),"vmMessagePresent" to JsonPrimitive(v.state.message!=null),
                    "vmOwnerMatches" to JsonPrimitive(v.state.account?.uid==uid),
                    "vmOwnerGenerationMatches" to JsonPrimitive(accessibilityScope?.let{v.state.ownerGeneration==it.generation}==true),
                    "vmCaptureMatches" to JsonPrimitive(v.state.draft?.get("captureId")==str(capture)),
                    "vmDefaultTen" to JsonPrimitive(v.state.restDefaultDuration==10L),
                    "vmTimelineContinuous" to JsonPrimitive(v.state.rest?.let{focusedTimeline(it,expected)}==true))
                    if(integratedDefault)base.with("vmExactCurrentRawUnsubmittedDraft" to JsonPrimitive(rawDraft!=null && v.state.draft==rawDraft &&
                        rawDraft["submitted"]==JsonPrimitive(false) && rawDraft["userId"]==str(uid) && rawDraft["captureId"]==str(capture) &&
                        rawDraft["routineId"]==str(routine)))else base}}.getOrNull()
                val base=obj("modalWindowPresent" to nullable(windowFlags?.first),"activeRootPresent" to nullable(activeFlags?.first),
                    "activeRootIsApp" to nullable(activeFlags?.second),"appRootCount" to (windowFlags?.second?.let{JsonPrimitive(it)}?:JsonNull),
                    "activeTreeAvailable" to JsonPrimitive(t!=null),
                    "activeActionAbsent" to safe{checkNotNull(t).action(button("Guardar predeterminado"))==null},
                    "boundModalTreeAvailable" to JsonPrimitive(modalTree!=null),
                    "modalConfirmPresent" to modalFlag{it.action(button("Guardar predeterminado"))!=null},
                    "modalTitlePresent" to modalFlag{it.nodes.any{n->n.visible && n.text=="Descanso predeterminado"}},
                    "modalExactTenPresent" to modalFlag{it.nodes.filter{n->n.visible && n.editable}.singleOrNull()?.text=="10"},
                    "modalValidationErrorPresent" to modalFlag{it.nodes.any{n->n.visible && n.text=="Elige entre 1 y 86400 segundos"}},
                    "owned" to safe{owned()},"dbDefaultTen" to safe{app.database.setting(uid,"rest.default.duration")=="10"},
                    "authOwnerMatches" to safe{app.auth.account?.uid==uid},
                    "authGenerationMatches" to safe{checkNotNull(accessibilityScope).let{app.auth.isCurrent(it.uid,it.generation)}},
                    "dbOwnerMatches" to safe{app.database.draft(uid)?.get("userId")==str(uid)},
                    "dbCaptureMatches" to safe{app.database.draft(uid)?.get("captureId")==str(capture)},
                    "dbTimelineContinuous" to safe{app.timer.state()?.let{focusedTimeline(it,expected)}==true},
                    "vm" to (vm?:JsonNull))
                val shape=if(integratedDefault){
                    val ownedActiveTree=safe{
                        val tree=checkNotNull(t);val native=checkNotNull(localActivityImeRoot(tree.windowId))
                        val own=tree.windows.single{it.id==tree.windowId}
                        activeFlags?.third==tree.windowId && tree.windowId!=windowId &&
                            own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused &&
                            tree.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}==1 &&
                            tree.windows.none{it.id==windowId} && native.windowId==tree.windowId &&
                            contained(tree.rootBounds,native.bounds) && contained(tree.rootBounds,own.rect)}
                    val actualContentAbsent=safe{checkNotNull(t).nodes.none{n->n.visible &&
                        (n.text in setOf("Descanso predeterminado","Guardar predeterminado","Elige entre 1 y 86400 segundos") ||
                            n.desc=="Guardar predeterminado")}}
                    val rawThirdExact=safe{val row=checkNotNull(rawDraft).getValue("exercises").jsonArray.single().jsonObject.getValue("sets").jsonArray[2].jsonObject
                        row["weight"]==str("14") && row["reps"]==str("10")}
                    base.with("actualOwnedActiveActivityTree" to ownedActiveTree,"actualModalContentAbsent" to actualContentAbsent,
                        "rawDraftStillSameSample" to safe{rawDraft!=null && app.database.draft(uid)==rawDraft},
                        "rawThirdLoadAndRepsExact" to rawThirdExact,"queueEmpty" to safe{app.database.pending(uid).isEmpty()})
                }else base
                val timed=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                if(previous!=shape && samples.size<7)samples+=timed
                previous=shape;last=timed
            }
            fun integratedComplete(sample:JsonObject):Boolean{
                val vm=sample["vm"] as? JsonObject?:return false
                return listOf("activeRootPresent","activeRootIsApp","activeTreeAvailable","activeActionAbsent","owned","dbDefaultTen",
                    "authOwnerMatches","authGenerationMatches","dbOwnerMatches","dbCaptureMatches","dbTimelineContinuous",
                    "actualOwnedActiveActivityTree","actualModalContentAbsent","rawDraftStillSameSample","rawThirdLoadAndRepsExact","queueEmpty")
                    .all{sample[it]==JsonPrimitive(true)} &&
                    listOf("modalWindowPresent","boundModalTreeAvailable","modalConfirmPresent","modalTitlePresent","modalExactTenPresent",
                        "modalValidationErrorPresent").all{sample[it]==JsonPrimitive(false)} && sample["appRootCount"]==JsonPrimitive(1) &&
                    listOf("lifecycleResumed","activityFocused","screenSession","vmOwnerMatches","vmOwnerGenerationMatches","vmCaptureMatches",
                        "vmDefaultTen","vmTimelineContinuous","vmExactCurrentRawUnsubmittedDraft").all{vm[it]==JsonPrimitive(true)} &&
                    listOf("vmBusy","vmMessagePresent").all{vm[it]==JsonPrimitive(false)}
            }
            try {
                waitReal{
                    sample()
                    // Exact old predicates, including original owned() focus.
                    val original=if(requireDefaults)app.database.setting(uid,"rest.default.duration")=="10" &&
                        onMain{_,vm->vm.state.restDefaultDuration==10L} && runCatching{tree().action(button("Guardar predeterminado"))==null && owned()}.getOrDefault(false)
                    else runCatching{tree().action(button("Guardar predeterminado"))==null && owned()}.getOrDefault(false)
                    original && (!integratedDefault || integratedComplete(checkNotNull(last)) && SystemClock.elapsedRealtime()-started<=5000L)
                }
                passed=true
            }finally{
                last?.let{if(samples.lastOrNull()!=it)samples+=it}
                val elapsed=SystemClock.elapsedRealtime()-started
                val trace=obj("originalPredicatePassed" to JsonPrimitive(passed),"focusedRequiresDefaults" to JsonPrimitive(requireDefaults),
                    "elapsedMs" to JsonPrimitive(elapsed),"samples" to JsonArray(samples))
                record(if(passed)"default-post-confirm-verified" else "default-post-confirm-failed","defaultPostConfirm" to
                    if(integratedDefault)trace.with("integratedFinalSample" to (last?:JsonNull),
                        "sameCompleteActualSampleAndOriginalPredicate" to JsonPrimitive(passed && last?.let{integratedComplete(it)}==true))else trace)
            }
        }
        fun focusedConfirm(expected:RestState,modalWindow:Int,keyboardRoot:DefaultModalImeRoot,
            mode:LocalModalAdmission.Mode=LocalModalAdmission.Mode.DEFAULT_SAVE,integratedDefault:Boolean=false){
            check(admittedVenue && accessibilityNavigation &&
                ((mode==LocalModalAdmission.Mode.DEFAULT_SAVE &&
                    (focusedDefault && !integratedDefault || integratedDefault && !focusedDefault && !normalProbe)) ||
                    (mode==LocalModalAdmission.Mode.OVERRIDE && !focusedDefault && !integratedDefault)))
            check(modalWindow>=0 && keyboardRoot.ready && mode.matchesTimer(expected.set,expected.duration) &&
                expected.owner==uid && expected.capture==capture && expected.exercise==0)
            val selector=button(mode.confirm)
            val receiptKey=if(integratedDefault)"integratedDefaultModal" else if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"focusedModal" else "overrideModal"
            val stagePrefix=if(integratedDefault)"integrated-default" else if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)"focused-default" else "override"
            val start=SystemClock.elapsedRealtime();val deadline=start+5000L
            var candidate:LocalModalKey?=null;var since=0L;var changes=0
            var settled:LocalModalSnapshot?=null
            var lastShape:JsonObject?=null;var last:JsonObject?=null;val states=mutableListOf<JsonObject>()
            // Integrated-only passive receipt from the ORIGINAL native sample.
            // No extra tree, root or IME lookup, and no new admission clause.
            var nativeObservations=0;var nativeLast:JsonObject?=null;var nativeLastShape:JsonObject?=null
            val nativeStates=mutableListOf<JsonObject>()
            fun noteNative(dialog:DefaultModalImeRoot){
                nativeObservations++
                val sameRoot=dialog.view!=null && dialog.view===keyboardRoot.view
                val sameToken=dialog.token!=null && dialog.token===keyboardRoot.token
                val sameIdentity=LocalModalAdmission.sameNative(keyboardRoot.view,keyboardRoot.token,dialog.view,dialog.token)
                val shape=obj("dialogRootCount" to JsonPrimitive(dialog.count),"rootPresent" to JsonPrimitive(dialog.view!=null),
                    "tokenPresent" to JsonPrimitive(dialog.token!=null),"dialogRootOwned" to JsonPrimitive(dialog.own),
                    "dialogRootNonActivity" to JsonPrimitive(dialog.nonActivity),"dialogRootAttached" to JsonPrimitive(dialog.attached),
                    "dialogRootShown" to JsonPrimitive(dialog.shown),"dialogRootFocused" to JsonPrimitive(dialog.focused),
                    "dialogInsetsAvailable" to JsonPrimitive(dialog.ime!=null),
                    "dialogImeInsetsShown" to (dialog.ime?.let{JsonPrimitive(it)}?:JsonNull),"rootReady" to JsonPrimitive(dialog.ready),
                    "sameBoundView" to JsonPrimitive(sameRoot),"sameBoundToken" to JsonPrimitive(sameToken),
                    "sameBoundIdentity" to JsonPrimitive(sameIdentity),
                    "originalGuardBlocked" to JsonPrimitive(!dialog.ready || dialog.ime!=false || !sameIdentity))
                nativeLast=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-start))
                if(shape!=nativeLastShape && nativeStates.size<7)nativeStates+=checkNotNull(nativeLast)
                nativeLastShape=shape
            }
            fun note(reason:String,t:Tree?=null,b:ResolvedButton?=null,sameFresh:Boolean=false,geometryClauses:JsonObject?=null){
                val shape=obj("reason" to str(reason),"windowSameAsCandidate" to JsonPrimitive(t!=null && candidate?.confirm?.windowId==t.windowId),
                    "rootBounds" to (t?.rootBounds?.let(::bounds)?:JsonNull),"labelRect" to (b?.label?.rect?.let(::bounds)?:JsonNull),
                    "actionRect" to (b?.action?.rect?.let(::bounds)?:JsonNull),"sameFreshIdentity" to JsonPrimitive(sameFresh),
                    "geometryClauses" to (geometryClauses?:JsonNull),"candidateChanges" to JsonPrimitive(changes))
                val sampled=SystemClock.elapsedRealtime()
                last=shape.with("stableMs" to JsonPrimitive(if(candidate==null)0L else sampled-since),"elapsedMs" to JsonPrimitive(sampled-start))
                if(shape!=lastShape && states.size<7)states+=checkNotNull(last)
                lastShape=shape
            }
            fun hardScope(){
                val scope=checkNotNull(accessibilityScope)
                val sameAuth=app.auth.isCurrent(scope.uid,scope.generation) && app.auth.account?.uid==uid && scope.uid==uid
                val db=app.database.draft(uid)
                val sameDbDraft=db?.let{it["captureId"]==str(capture) && it["userId"]==str(uid) &&
                    it["routineId"]==str(routine) && it["submitted"]==JsonPrimitive(false)}==true
                val sameDbDefault=app.database.setting(uid,"rest.default.duration")==mode.defaultBefore.toString()
                val sameDbTimer=app.timer.state()?.let{focusedTimeline(it,expected)}==true
                check(LocalModalAdmission.scope(sameAuth,sameDbDraft,sameDbDefault,sameDbTimer)){"Local modal database scope changed"}
                check(onMain{a,vm->LocalModalAdmission.scope(
                    a.lifecycle.currentState==Lifecycle.State.RESUMED && vm.state.account?.uid==uid &&
                        vm.state.ownerGeneration==scope.generation && vm.editors.screen.value=="session",
                    vm.state.draft?.let{it["captureId"]==str(capture) && it["userId"]==str(uid) && it["routineId"]==str(routine) &&
                        it["submitted"]==JsonPrimitive(false)}==true,vm.state.restDefaultDuration==mode.defaultBefore,
                    vm.state.rest?.let{focusedTimeline(it,expected)}==true)}){"Local modal view-model scope changed"}
            }
            fun notReady(reason:String,t:Tree?=null,b:ResolvedButton?=null,geometryClauses:JsonObject?=null):LocalModalSnapshot?{
                candidate=null;since=0L;note(reason,t,b,geometryClauses=geometryClauses);return null
            }
            fun snapshot():LocalModalSnapshot?{
                hardScope()
                val dialog=defaultModalImeRoot(modalWindow)
                if(integratedDefault)noteNative(dialog)
                if(!dialog.ready || dialog.ime!=false ||
                    !LocalModalAdmission.sameNative(keyboardRoot.view,keyboardRoot.token,dialog.view,dialog.token))
                    return notReady("DIALOG_IME_INSETS_NOT_CLEAR")
                val native=actualLocalDialog(modalWindow,keyboardRoot)?:return notReady("NATIVE_DIALOG_BINDING_NOT_READY")
                val t=try{tree(expectedWindow=modalWindow)}catch(e:ActiveRootUnavailable){return notReady("APP_ROOT_NOT_READY")}
                if(t.windowId!=modalWindow)return notReady("APP_ROOT_NOT_READY",t)
                if(t.windows.any{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD && it.rect.width()>0 && it.rect.height()>0})
                    return notReady("IME_WINDOW_NOT_CLEAR",t)
                val labels=t.nodes.filter{it.visible && selector(it)}
                val titles=t.nodes.filter{it.visible && it.text==mode.title}
                val fields=t.nodes.filter{it.visible && it.editable}
                val cancels=t.nodes.filter{it.visible && (it.text=="Cancelar" || it.desc=="Cancelar")}
                // A duplicate visible modal control is never resolved by
                // choosing one. Missing or wrong content cannot admit a tap.
                check(labels.size<=1 && titles.size<=1 && fields.size<=1 && cancels.size<=1){"Ambiguous local rest modal"}
                if(!LocalModalAdmission.exactContent(mode,titles.size,titles.singleOrNull()?.text,fields.size,fields.singleOrNull()?.text,
                    labels.size,labels.singleOrNull()?.let{if(it.text==mode.confirm)it.text else it.desc},cancels.size))
                    return notReady("MODAL_INPUT_NOT_READY",t)
                val b=t.exactButtonControl(selector)?:return notReady("EXACT_CONTROL_NOT_READY",t)
                val cancel=t.exactModalCancelControl()?:return notReady("EXACT_CANCEL_NOT_READY",t,b)
                val title=titles.single();val field=fields.single()
                if(!field.enabled)return notReady("MODAL_INPUT_NOT_READY",t,b)
                val own=t.windows.singleOrNull{it.id==t.windowId}?:return notReady("OWN_WINDOW_NOT_READY",t,b)
                val n=b.action
                val modalAncestor=t.nodes.any{it.visible && it.dismissable && n.path.size>it.path.size && n.path.take(it.path.size)==it.path && contained(n.rect,it.rect)}
                val higherWindowClear=t.windows.none{it.layer>own.layer && it.id!=own.id && it.rect.contains(n.rect.centerX(),n.rect.centerY())}
                val dismissibleSiblingClear=t.nodes.none{it.visible && it.dismissable && n.path.take(it.path.size)!=it.path && it.rect.contains(n.rect.centerX(),n.rect.centerY())}
                val activeFocusedCount=t.windows.count{it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active && it.focused}
                val rootContained=contained(t.rootBounds,native.bounds) && contained(t.rootBounds,own.rect)
                val pathsContained=listOf(title,field,b.label,b.action,cancel.label,cancel.action).all{it.visible && contained(it.rect,t.rootBounds)}
                val distinctControls=n.path!=cancel.action.path && n.path!=field.path && cancel.action.path!=field.path &&
                    !Rect.intersects(n.rect,cancel.action.rect) && !Rect.intersects(n.rect,field.rect)
                val actualDensity=density
                val widthOk=actualDensity.isFinite() && actualDensity>0 && n.rect.width()/actualDensity>=48f
                val heightOk=actualDensity.isFinite() && actualDensity>0 && n.rect.height()/actualDensity>=48f
                val sameNative=LocalModalAdmission.sameNative(keyboardRoot.view,keyboardRoot.token,native.decor,native.token)
                val geometryClauses=obj("modalAncestor" to JsonPrimitive(modalAncestor), // passive; not a substitute for native dialog binding
                    "separateNativeDialog" to JsonPrimitive(sameNative && native.providerCount==1),
                    "uniqueComposeDialogProvider" to JsonPrimitive(native.providerCount==1),"rootContainedInNativeWindow" to JsonPrimitive(rootContained),
                    "titleFieldButtonsContained" to JsonPrimitive(pathsContained),"distinctControls" to JsonPrimitive(distinctControls),
                    "higherWindowClear" to JsonPrimitive(higherWindowClear),"dismissibleSiblingClear" to JsonPrimitive(dismissibleSiblingClear),
                    "active" to JsonPrimitive(own.active),"focused" to JsonPrimitive(own.focused),
                    "uniqueActiveFocusedApplicationWindow" to JsonPrimitive(activeFocusedCount==1),
                    "applicationWindow" to JsonPrimitive(own.type==AccessibilityWindowInfo.TYPE_APPLICATION),
                    "containedInRoot" to JsonPrimitive(contained(n.rect,t.rootBounds)),
                    "density" to JsonPrimitive(actualDensity),"actionWidthPx" to JsonPrimitive(n.rect.width()),"actionHeightPx" to JsonPrimitive(n.rect.height()),
                    "widthAtLeast48Dp" to JsonPrimitive(widthOk),"heightAtLeast48Dp" to JsonPrimitive(heightOk))
                if(!LocalModalAdmission.geometry(sameNative,native.providerCount,own.type==AccessibilityWindowInfo.TYPE_APPLICATION,
                    own.active,own.focused,activeFocusedCount,rootContained,pathsContained,distinctControls,higherWindowClear,
                    dismissibleSiblingClear,widthOk,heightOk))return notReady("MODAL_GEOMETRY_NOT_READY",t,b,geometryClauses)
                checkTarget(t,n,true,false)
                hardScope()
                // Rebind again after the scope/geometry reads. Neither a
                // stale accessibility tree nor a replaced native root may tap.
                val freshNative=actualLocalDialog(modalWindow,keyboardRoot)?:return notReady("NATIVE_DIALOG_CHANGED",t,b,geometryClauses)
                if(!LocalModalAdmission.sameNative(native.decor,native.token,freshNative.decor,freshNative.token) ||
                    native.bounds!=freshNative.bounds)return notReady("NATIVE_DIALOG_CHANGED",t,b,geometryClauses)
                val key=LocalModalKey(Rect(t.rootBounds),Rect(native.bounds),Rect(own.rect),stableButton(t,b),stableButton(t,cancel),
                    title.path,Rect(title.rect),field.path,Rect(field.rect))
                return LocalModalSnapshot(t,b,geometryClauses,key)
            }
            try{
                // One absolute five-second budget, including the single tap;
                // not a new five seconds for each fresh readiness snapshot.
                while(settled==null){
                    check(SystemClock.elapsedRealtime()<deadline){"Local modal readiness exceeded original budget"}
                    val initial=snapshot()
                    if(initial!=null){
                        val now=SystemClock.elapsedRealtime()
                        if(candidate!=initial.key){candidate=initial.key;since=now;changes++}
                        var sameFresh=false
                        if(now-since>=200L){
                            val fresh=snapshot()
                            if(fresh!=null){
                                sameFresh=initial.key==fresh.key
                                if(sameFresh)settled=fresh else{
                                    note("FINAL_IDENTITY_CHANGED",fresh.tree,fresh.control,geometryClauses=fresh.geometry)
                                    candidate=fresh.key;since=SystemClock.elapsedRealtime();changes++
                                }
                            }
                        }
                        note(if(sameFresh)"READY" else "SETTLING",initial.tree,initial.control,sameFresh,initial.geometry)
                    }
                    if(settled==null){val left=deadline-SystemClock.elapsedRealtime();check(left>0L);SystemClock.sleep(minOf(50L,left))}
                }
                val final=checkNotNull(snapshot())
                check(final.key==checkNotNull(settled).key && candidate==final.key)
                val t=final.tree;val b=final.control
                check(SystemClock.elapsedRealtime()-since>=200L && SystemClock.elapsedRealtime()<deadline)
                check(device.click(b.action.rect.centerX(),b.action.rect.centerY()))
                check(SystemClock.elapsedRealtime()<=deadline)
                val evidence=obj("mode" to str(mode.name),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-start),
                    "stableMs" to JsonPrimitive(SystemClock.elapsedRealtime()-since),"candidateChanges" to JsonPrimitive(changes),
                    "rootBounds" to bounds(t.rootBounds),"labelRect" to bounds(b.label.rect),"actionRect" to bounds(b.action.rect),
                    "onePhysicalTap" to JsonPrimitive(true),"sameFreshIdentity" to JsonPrimitive(true),"exactInput" to JsonPrimitive(true),
                    "defaultBeforeVerified" to JsonPrimitive(true),"sameTimelineBeforeTap" to JsonPrimitive(true),"windowVerified" to JsonPrimitive(true),
                    "separateNativeDialog" to JsonPrimitive(true),"exactContentAndCancel" to JsonPrimitive(true),
                    "sameBoundNativeRootAndToken" to JsonPrimitive(true),"imeClear" to JsonPrimitive(true),"geometry" to final.geometry)
                record(stagePrefix+"-confirmed",receiptKey to if(mode==LocalModalAdmission.Mode.DEFAULT_SAVE)evidence.with(
                    "inputExactlyTen" to JsonPrimitive(true),"defaultBeforeTwelve" to JsonPrimitive(true))else evidence)
            }catch(e:Throwable){
                runCatching{if(last==null)note("HARD_SCOPE_OR_SECURITY_FAILURE")}
                runCatching{val failure=obj("mode" to str(mode.name),
                    "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-start),
                    "states" to JsonArray(states.toMutableList().apply{last?.let{if(lastOrNull()!=it)add(it)}}))
                    record(stagePrefix+"-modal-failed",(receiptKey+"Failure") to if(integratedDefault)failure.with(
                        "nativeReadiness" to obj("diagnosticOnly" to JsonPrimitive(true),"observations" to JsonPrimitive(nativeObservations),
                            "states" to JsonArray(nativeStates.toMutableList().apply{nativeLast?.let{if(lastOrNull()!=it)add(it)}})))else failure)}
                throw e
            }
        }
        // Installed release: after the one tap, the keyboard is really up and
        // the field has stopped moving above it before any text goes in.
        fun typeWhenSettled(window:Int,value:String,find:(Tree)->Node?){
            var rect:Rect?=null;var since=0L
            waitReal{runCatching{
                val shown=tree(true,window);val now=SystemClock.elapsedRealtime()
                // Reachable for a person: the keyboard never covers the field.
                val field=find(shown)?.takeIf{f->f.focused && imeVisible() &&
                    shown.windows.none{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD && Rect.intersects(it.rect,f.rect)}}
                if(field==null){rect=null;false}
                else if(field.rect!=rect){rect=Rect(field.rect);since=now;false}
                else now-since>=200L
            }.getOrDefault(false)}
            setFocusedText(checkNotNull(find(tree(true,window))).also{check(it.focused)},value,window)
            waitReal{runCatching{find(tree(true,window))?.text==value}.getOrDefault(false)}
        }
        // Android may bring the workout's keyboard back after a dialog or an
        // unlock. Close it once, if at all, and need half a second without it.
        fun settleReturnedKeyboard(){
            val settleBy=SystemClock.elapsedRealtime()+5000L;var clearSince=0L;var closed=false;var list:Rect?=null
            // Without a keyboard the list reaches the bottom it had on entry.
            // Rehearsals found it 133 dp short after unlocking, with an empty
            // band under it until something else moved the screen.
            val bottom=checkNotNull(report["sessionEntryViewport"]?.jsonObject?.get("availableBottomPx")?.jsonPrimitive?.intOrNull)
            while(true){
                val now=SystemClock.elapsedRealtime();check(now<settleBy){"Returned keyboard did not settle or left an empty band"}
                val nowList=runCatching{tree().listNode().rect}.getOrNull()
                if(imeVisible() || imeInsets()){check(!closed){"Keyboard returned twice"};hideIme();closed=true;clearSince=0L
                    report=report.with("installedKeyboardReturns" to JsonPrimitive((report["installedKeyboardReturns"]?.jsonPrimitive?.intOrNull?:0)+1))}
                else if(clearSince==0L || nowList==null || nowList!=list || kotlin.math.abs(nowList.bottom-bottom)>1){clearSince=now;list=nowList}
                else if(now-clearSince>=500L)break
                SystemClock.sleep(50)
            }
        }
        fun restDialog(seconds:Long,confirm:String){
            val field:(Node)->Boolean={n->n.text=="Duración, segundos" || n.desc=="Duración, segundos" ||
                n.text?.contains("Duración, segundos")==true || n.desc?.contains("Duración, segundos")==true ||
                n.hint?.contains("Duración, segundos")==true}
            // TextField's editable semantic text becomes the typed number.
            // Once focused, the sole editable input in the active app dialog
            // remains identifiable without its placeholder/label text.
            waitReal{runCatching{tree().nodes.any{it.visible && field(it)}}.getOrDefault(false)}
            val localDefault=strictLocalInput && admittedVenue && confirm=="Guardar predeterminado"
            val localOverride=strictLocalInput && admittedVenue && !focusedDefault && confirm=="Reiniciar"
            val modalWindow=if(localDefault || localOverride)tree().windowId else -1
            val expected=if(localDefault || localOverride)checkNotNull(app.timer.state()) else null
            val integratedDefault=localDefault && !focusedDefault && !normalProbe
            val integratedOverride=localOverride && !normalProbe
            val modalInput:(Node)->Boolean={n->n.editable && n.visible}
            // Only integrated local DEFAULT_SAVE reuses the exactly
            // provider-bound physical input gate from the focused route.
            val shownInputRoot=if(integratedDefault){
                check(seconds==10L)
                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedDefault=true))
            }else if(integratedOverride){
                // Same exact provider-bound one-input gate, only for the
                // audited current third rest 10 -> 45 override.
                check(seconds==45L)
                checkNotNull(typeLocalFocusedDefault(modalWindow,checkNotNull(expected),integratedOverride=true))
            }else if(accessibilityNavigation && !strictLocalInput){
                val window=tree().windowId;click(modalInput,modal=true)
                typeWhenSettled(window,seconds.toString()){t->t.nodes.filter(modalInput).singleOrNull()};null
            }else{fieldValue(modalInput,seconds.toString(),modal=true);null}
            if(localDefault){
                check(seconds==10L)
                val before=checkNotNull(expected)
                val keyboardRoot=hideDefaultModalIme(modalWindow,before,shownInputRoot=shownInputRoot)
                if(!focusedDefault && !normalProbe){
                    // The integrated local default uses the already proven
                    // exact native dialog confirmation, not the generic
                    // button's single potentially moving snapshot. Same
                    // five-second tap budget and exact original one tap.
                    focusedConfirm(before,modalWindow,keyboardRoot,integratedDefault=true)
                    waitDefaultPostConfirm(modalWindow,before,requireDefaults=true,integratedDefault=true)
                }else{
                    click(button(confirm),modal=true)
                    waitDefaultPostConfirm(modalWindow,before,requireDefaults=false)
                }
            }else if(localOverride){
                check(seconds==45L)
                val mode=LocalModalAdmission.Mode.OVERRIDE
                val before=checkNotNull(expected)
                val keyboardRoot=hideDefaultModalIme(modalWindow,before,mode,shownInputRoot=shownInputRoot)
                focusedConfirm(before,modalWindow,keyboardRoot,mode)
                // Same original modal-closure and owned workout predicate.
                waitReal{runCatching{tree().action(button(confirm))==null && owned()}.getOrDefault(false)}
            }else{
                val person=accessibilityNavigation && !strictLocalInput
                hideIme(workout=false);click(button(confirm),modal=true)
                waitReal{runCatching{tree().action(button(confirm))==null && owned()}.getOrDefault(false)}
                if(person)settleReturnedKeyboard()
            }
        }
        // Installed release only: look for the field, bring it into view, one
        // real tap, the real keyboard, then the text. Navigation may take as
        // many settled moves as the budget allows; the tap is never repeated.
        var personMoves=0
        fun typeAsPerson(name:(Node)->Boolean,value:String,forward:Boolean):Int {
            check(accessibilityNavigation && !strictLocalInput && !normalProbe && !focusedDefault)
            fun inside(t:Tree):List<Pair<List<Int>,Rect>>{
                val list=t.listNode()
                return t.nodes.filter{it.visible && it.path.size>list.path.size && it.path.take(list.path.size)==list.path}.map{it.path to it.rect}
            }
            val until=SystemClock.elapsedRealtime()+20000L
            var direction=forward;var turned=false
            var shape:List<Pair<List<Int>,Rect>>?=null;var since=0L
            var moved:List<Pair<List<Int>,Rect>>?=null;var movedAt=0L
            var target:Node?=null;var window=-1
            while(target==null){
                check(SystemClock.elapsedRealtime()<until && personMoves<60){"Named field not reached as a person"}
                check(owned() && !imeVisible() && !imeInsets()){"Workout or keyboard changed while looking for the field"}
                val t=tree();val now=SystemClock.elapsedRealtime();val current=inside(t)
                if(current!=shape){shape=current;since=now}
                val quiet=now-since>=300L
                // After a move, wait for the list to really change and stop.
                // One that changes nothing in three seconds was at its end.
                val still=moved!=null && current==moved
                if(quiet && !(still && now-movedAt<3000L)){
                    val list=t.listNode();val field=t.ordinaryField(name)
                    if(field!=null && contained(field.rect,list.rect)){checkTarget(t,field,minSize=true,listTarget=true);target=field;window=t.windowId}
                    else {
                        if(still && field==null){check(!turned){"Named field is nowhere in this workout"};turned=true;direction=!direction}
                        personMoves++;moved=current;movedAt=now;shape=null
                        if(field!=null)check(performShowOnScreen(t,field)){"Partly hidden field could not be shown"}
                        else performActualListPage(t,list,direction){owned()}
                    }
                }
                if(target==null)SystemClock.sleep(100)
            }
            val at=target
            check(device.click(at.rect.centerX(),at.rect.centerY())){"Actual field tap failed"}
            typeWhenSettled(window,value){t->t.ordinaryField(name)?.takeIf{imeInsets() && contained(it.rect,t.listNode().rect)}}
            check(owned(focus=false))
            return window
        }
        fun typed(set:Int,load:Boolean,value:String,proveIme:Boolean=false,traceThirdLoad:Boolean=false,tracePhysicalThirdLoad:Boolean=false,localInvalid:LocalPostReturnReveal?=null,
            correction:LocalCorrectionOrigin?=null,physicalFirstExpected:RestState?=null){
            val physicalReps=physicalFirstExpected!=null && !load
            check(physicalFirstExpected==null || BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation &&
                set==2 && (load && value=="14" && tracePhysicalThirdLoad || physicalReps && value=="10" && !tracePhysicalThirdLoad &&
                    report["physicalFirstLoadInput"]?.jsonObject?.get("exactDraftValue")==JsonPrimitive(true) &&
                    report["physicalFirstLoadBack"]?.jsonObject?.get("exactWholeRawVmEdit")==JsonPrimitive(true)) &&
                !proveIme && localInvalid==null && correction==null)
            check(!traceThirdLoad || strictLocalInput && set==2 && load && !proveIme)
            check(!tracePhysicalThirdLoad || !accessibilityNavigation && !focusedDefault && !normalProbe && set==2 && load && value=="14" && !proveIme && !traceThirdLoad)
            check((localInvalid!=null)==(strictLocalInput && !focusedDefault && !normalProbe && set==2 && load && value=="501" && proveIme && !traceThirdLoad))
            if(correction!=null)check(strictLocalInput && !focusedDefault && !normalProbe && set==2 && load && value=="14" &&
                !proveIme && !traceThirdLoad && localInvalid==null)
            val field=if(correction!=null){
                check(admittedVenue && report["localInvalidRefusal"]?.jsonObject?.get("actualRefusalAndErrorDismissed")==JsonPrimitive(true))
                ExactCorrectionLoad(correction)
            }else label("Ejercicio 1, Serie "+(set+1)+", "+if(load)"Carga kg" else "Repeticiones")
            if(accessibilityNavigation && !strictLocalInput){
                check(correction==null && localInvalid==null)
                val t=tree()
                val later=t.nodes.any{n->n.visible && (n.desc?.let{d->((set+2)..3).any{d.startsWith("Ejercicio 1, Serie "+it+",")}}==true ||
                    n.text=="Guardar entrenamiento" || n.text=="Quitar última")}
                val window=typeAsPerson(field,value,forward=!later)
                if(proveIme){
                    val observed=readTimer(tree(true,window),set,requireRow=false)
                    check(observed.remaining>=0 && owned(focus=false))
                }
                hideIme();settleReturnedKeyboard()
                waitReal{row(set)[if(load)"weight" else "reps"]==str(value)}
                check(owned())
                report=report.with("installedPersonInputs" to JsonPrimitive((report["installedPersonInputs"]?.jsonPrimitive?.intOrNull?:0)+1),
                    "installedPersonMoves" to JsonPrimitive(personMoves))
                return
            }
            // Determine direction from the same normal workout; the current
            // set may be above the viewport after the save action.
            val invalidHandoff=if(localInvalid!=null)revealLocalInvalidLoad(localInvalid) else {
                val current=runCatching{if(correction!=null)tree(postDragRoles=true).correctionLoadControl()?.parent else tree().action(field)}.getOrNull()
                if(current==null){
                    // The three rows are a single ordered scrollable exercise.
                    // First go forward if earlier rows are visible; otherwise
                    // move back from the footer/later series.
                    val t=tree()
                    val later=t.nodes.any{n->n.visible && (n.desc?.let{d->((set+2)..3).any{d.startsWith("Ejercicio 1, Serie "+it+",")}}==true ||
                        n.text=="Guardar entrenamiento" || n.text=="Quitar última")}
                    reveal(field,forward=!later)
                }else reveal(field)
                null
            }
            var invalidAfter:LocalInvalidAfterInput?=null
            var ordinaryOrigin:LocalOrdinaryTypedOrigin?=null
            try{
            val workoutWindow=tree().windowId
            val localField=if(strictLocalInput && set==2){
                if(load)LocalWorkoutField.THIRD_LOAD else LocalWorkoutField.THIRD_REPS
            }else null
            val fieldProof=fieldValue(field,value,traceThirdLoad=traceThirdLoad,tracePhysicalThirdLoad=tracePhysicalThirdLoad,
                workoutField=localField,invalidHandoff=invalidHandoff,correction=correction,physicalFirstExpected=physicalFirstExpected,
                physicalFirstReps=physicalReps)
            invalidAfter=fieldProof?.invalidAfter
            ordinaryOrigin=fieldProof?.typedOrigin
            val pendingPhysical=if(physicalReps)"pendingPhysicalFirstRepsInput" else "pendingPhysicalFirstLoadInput"
            if(fieldProof!=null)report=report.with((if(physicalFirstExpected!=null)pendingPhysical else "pendingLocalWorkoutField") to fieldProof.proof)
            if(proveIme){
                waitReal{imeVisible() && imeInsets()}
                val observed=readTimer(tree(true,workoutWindow),set,requireRow=false)
                check(observed.remaining>=0 && owned(focus=false))
            }
            val imeProof=if(fieldProof!=null){
                hideLocalTypedIme(fieldProof,set,load,value,workoutWindow)
            }else {
                hideIme();null
            }
            waitReal{row(set)[if(load)"weight" else "reps"]==str(value)}
            check(owned())
            if(fieldProof!=null && physicalFirstExpected!=null){
                val inputKey=if(physicalReps)"physicalFirstRepsInput" else "physicalFirstLoadInput"
                val backKey=if(physicalReps)"physicalFirstRepsBack" else "physicalFirstLoadBack"
                check(!accessibilityNavigation && fieldProof.typedOrigin?.physicalFirst!=null && inputKey !in report)
                report=report.with(inputKey to fieldProof.proof.with("exactDraftValue" to JsonPrimitive(true)),
                    backKey to obj("mode" to str(if(physicalReps)"PHYSICAL_FIRST_REPS10" else "PHYSICAL_FIRST_LOAD14"),
                        "samePreTapActualRootListEditableAndAuth" to JsonPrimitive(true),"noAdditionalNavigationOrInput" to JsonPrimitive(true),
                        "exactWholeRawVmEdit" to JsonPrimitive(true),"imeDismissal" to checkNotNull(imeProof))).without(pendingPhysical)
            }else if(fieldProof!=null){
                check(workoutFieldProofs.size<4)
                workoutFieldProofs+=fieldProof.proof.with("exactDraftValue" to JsonPrimitive(true),"imeDismissal" to checkNotNull(imeProof))
                localPriorInputs[fieldProof.key]=fieldProof.copy(invalidAfter=null,typedOrigin=null) to value
                report=report.with("localWorkoutFieldProofs" to JsonArray(workoutFieldProofs.toList())).without("pendingLocalWorkoutField")
            }
            }finally{
                ordinaryOrigin?.recycle();invalidAfter?.recycle()
                invalidAfter?.hand?.takeIf{it.edit==LocalLoadEdit.CORRECTION}?.recycle()
                invalidHandoff?.recycle()
            }
        }
        val committedRealFrames=mutableListOf<String>()
        fun screenshot(name:String){
            check(name in setOf("running","paused","expired","resumed"))
            // Equivalent to the preceding installed hardware-frame proof,
            // now on the ordinary Android recomposer. No virtual clock.
            val deadline=SystemClock.elapsedRealtime()+5000L
            fun left()=(deadline-SystemClock.elapsedRealtime()).also{check(it>0){"Actual screenshot readiness exceeded 5 seconds"}}
            check(android.os.Build.VERSION.SDK_INT>=29 && android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())
            check(owned());val window=tree().windowId
            val view=onMain{activity,_->activity.window.decorView}
            val observer=onMain{activity,_->
                check(view===activity.window.decorView && view.isAttachedToWindow && view.isShown && view.isHardwareAccelerated)
                view.viewTreeObserver.also{check(it.isAlive)}
            }
            val latch=CountDownLatch(1);val frame=Runnable{latch.countDown()}
            try{
                onMain{activity,_->
                    check(observer.isAlive && view===activity.window.decorView && view.isAttachedToWindow)
                    observer.registerFrameCommitCallback(frame);view.postInvalidateOnAnimation()
                }
                check(latch.await(left(),TimeUnit.MILLISECONDS)){"Actual workout frame was not committed"}
            }finally{onMain{_,_->if(observer.isAlive)observer.unregisterFrameCommitCallback(frame)}}
            device.waitForIdle(minOf(750L,left()))
            check(owned() && tree().windowId==window && onMain{activity,_->view===activity.window.decorView && view.isAttachedToWindow && view.isShown})
            left()
            val prefix=if(normalProbe)"native-live-qa-timer-normal-probe-" else "native-live-qa-timer-"
            check(device.takeScreenshot(File(app.filesDir,prefix+name+".png")))
            check(owned() && tree().windowId==window);left()
            committedRealFrames+=name
            record("hardware-frame-verified","committedRealFrames" to JsonArray(committedRealFrames.map(::str)))
        }
        fun current(set:Int,duration:Long,previous:String?=null,traceFirst:Boolean=false):RestState {
            val started=SystemClock.elapsedRealtime()
            val states=mutableListOf<JsonObject>();var last:JsonObject?=null;var lastShape:JsonObject?=null;var polls=0
            try {
                waitReal{
                    val raw=app.timer.state()
                    val rawReady=raw!=null && raw.owner==uid && raw.capture==capture && raw.exercise==0 && raw.set==set && raw.duration==duration &&
                        raw.running && (previous==null || raw.generation!=previous)
                    var vmShape:JsonElement=JsonNull
                    // Exactly the original short-circuit: no extra main
                    // callback when the persisted predicate is false.
                    val vmReady=if(rawReady)onMain{_,vm->
                        val value=vm.state.rest
                        val actual=checkNotNull(raw)
                        val ready=value?.generation==actual.generation && value?.running==true
                        if(traceFirst)vmShape=obj("rest" to restReceipt(value,set,duration,previous,started),
                            "generationMatch" to JsonPrimitive(value?.generation==actual.generation),"ready" to JsonPrimitive(ready))
                        ready
                    }else false
                    if(traceFirst){
                        polls++
                        val shape=obj("raw" to restReceipt(raw,set,duration,previous,started),"rawReady" to JsonPrimitive(rawReady),"vmWhenEvaluated" to vmShape)
                        last=shape.with("elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started))
                        if(shape!=lastShape && states.size<7)states+=checkNotNull(last)
                        lastShape=shape
                    }
                    rawReady && vmReady
                }
            }catch(e:Throwable){
                if(traceFirst){
                    val trace=states.toMutableList().apply{last?.let{if(lastOrNull()!=it)add(it)}}
                    // Persist the original poll evidence before optional
                    // read-only final Activity/draft/default/visible flags.
                    runCatching{record("first-row-start-failed","firstRowCurrentWait" to obj("polls" to JsonPrimitive(polls),
                        "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),"states" to JsonArray(trace)))}
                    val after=runCatching{firstStartSnapshot(duration,started)}.getOrNull()
                    val visible=runCatching{
                        val t=tree()
                        obj("exactRowCount" to JsonPrimitive(t.nodes.count{it.visible && rowControl(set)(it)}),
                            "startVerb" to JsonPrimitive(t.nodes.any{it.visible && it.text=="Iniciar descanso"}),
                            "remainingLabel" to JsonPrimitive(t.nodes.any{it.visible && it.text=="Restante"}),
                            "pinnedStatus" to JsonPrimitive(t.nodes.any{it.visible && it.text in setOf("Descanso en curso","Descanso en pausa","Descanso cumplido")}),
                            "firstDefaultModal" to JsonPrimitive(t.nodes.any{it.visible && it.text in setOf("Guardar e iniciar","Duración, segundos")}))
                    }.getOrNull()
                    runCatching{record("first-row-start-failed","firstRowAfterWait" to (after?:JsonNull),"firstRowVisibleAfter" to (visible?:JsonNull))}
                }else runCatching{
                    // Closed booleans of the refused start or restart, read only
                    // after the original wait already failed.
                    val now=app.timer.state();val v=onMain{_,vm->vm.state};val touch=laterRowTouch.orEmpty().map{it.jsonObject}
                    val facts=obj("restPresent" to JsonPrimitive(now!=null),"touchObserved" to JsonPrimitive(laterRowTouch!=null),
                        "touchDown" to JsonPrimitive(touch.any{it["kind"]==str("DOWN")}),"touchUp" to JsonPrimitive(touch.any{it["kind"]==str("UP")}),
                        "touchCancelled" to JsonPrimitive(touch.any{it["kind"]==str("CANCEL")}),
                        "touchInsideRow" to JsonPrimitive(touch.isNotEmpty() && touch.all{it["insideExpected"]==JsonPrimitive(true)}),
                        "touchHandled" to JsonPrimitive(touch.isNotEmpty() && touch.all{it["originalHandled"]==JsonPrimitive(true)}),
                        "samePreviousRest" to JsonPrimitive(now!=null && now.generation==previous),"setMatch" to JsonPrimitive(now?.set==set),
                        "durationMatch" to JsonPrimitive(now?.duration==duration),"running" to JsonPrimitive(now?.running==true),
                        "notified" to JsonPrimitive(now?.notified==true),"screenSawSameRest" to JsonPrimitive(v.rest?.fence()==now?.fence()),
                        "busy" to JsonPrimitive(v.busy),"messageShown" to JsonPrimitive(v.message!=null),
                        "defaultMatch" to JsonPrimitive(v.restDefaultDuration==duration),"owned" to JsonPrimitive(owned()),
                        "keyboardShown" to JsonPrimitive(localImeWindow().shown==true))
                    // Another active window can make the tree unreadable; the
                    // timer and touch facts must already be safe by then.
                    record("row-start-not-accepted","lastKeyboardFacts" to facts)
                    val t=tree();val exact=t.nodes.filter{it.visible && rowControl(set)(it)}
                    record("row-start-not-accepted","lastKeyboardFacts" to facts.with("oneExactRow" to JsonPrimitive(exact.size==1),
                        "rowInsideList" to JsonPrimitive(exact.singleOrNull()?.let{contained(it.rect,t.listViewport())}==true),
                        "startVerb" to JsonPrimitive(t.nodes.any{it.visible && it.text=="Iniciar descanso"}),
                        "dialogOpen" to JsonPrimitive(t.nodes.any{it.visible && it.text=="Duración, segundos"})))
                }
                throw e
            }
            return checkNotNull(app.timer.state())
        }
        val directPins=mutableListOf<JsonElement>()
        fun direct(set:Int,duration:Long,previous:String?=null,forward:Boolean=true):RestState {
            reveal(rowControl(set),forward,expectedRow=set)
            val traceFirst=set==0 && previous==null && !focusedDefault
            // A later start follows typing and a dialog. The keyboard must be
            // really gone up to the tap; it is still one tap, never a retry.
            val settled:(()->Boolean)?=if(set in 1..2){{owned() && localImeWindow().let{it.shown==false && it.count==0 && it.windowId==null}}}else null
            replacedAlertDue=app.timer.state()?.takeIf{it.running}?.let{alertDue(it)}
            val low=SystemClock.elapsedRealtime();click(rowControl(set),listTarget=true,firstRowDuration=if(traceFirst)duration else null,guard=settled,settledRow=settled!=null)
            val raw=current(set,duration,previous,traceFirst);val high=SystemClock.elapsedRealtime()
            laterRowTouch=null // accepted; a later wait must not show this touch
            check(raw.startElapsed in low..high && raw.accumulated==0L)
            check(tree().nodes.none{it.visible && (it.text=="Guardar e iniciar" || it.text=="Duración, segundos")})
            // Immediately see the pin before any subsequent scroll, proving
            // direct default action's reserved screen slot.
            waitReal(1000){runCatching{readTimer(tree(),set,false);true}.getOrDefault(false)}
            val pinSeen=SystemClock.elapsedRealtime()
            val same=app.timer.state()?.let{it.generation==raw.generation && it.owner==uid && it.capture==capture}==true
            check(pinSeen-high in 0..1000 && same && owned()){"Immediate actual pinned clock missing after direct start"}
            directPins+=obj("set" to JsonPrimitive(set+1),"duration" to JsonPrimitive(duration),
                "startToPinMs" to JsonPrimitive(pinSeen-raw.startElapsed),"afterRawVmToPinMs" to JsonPrimitive(pinSeen-high),
                "sameGeneration" to JsonPrimitive(same))
            record("direct-pin-verified","directStartPins" to JsonArray(directPins.toList()))
            return raw
        }
        var failure:Throwable?=null
        var focusedPassed=false
        var probePassed=false
        var probeRestored=false
        var flagsRestored=false
        var networkRestored=false
        val originalFlags=automation.serviceInfo.flags
        val samples=mutableListOf<JsonElement>()
        fun exactProbeDraft(d:JsonObject?)=d?.get("userId")==str(uid) && d?.get("captureId")==str(capture) &&
            d?.get("routineId")==str(routine) && d?.get("submitted")==JsonPrimitive(false) && capture!=original
        fun verifyProbeFrozen(){
            check(confirmed()==mapOf(original to originalHash) && routineHashes()==probeRoutines &&
                app.database.pending(uid).isEmpty() && originalFile.readBytes().contentEquals(frozenOriginal) &&
                preparedFile.readBytes().contentEquals(preparedBytes) &&
                layoutReport.readBytes().contentEquals(checkNotNull(frozenLayoutReport)) &&
                app.database.local("language")=="es" && app.database.local("theme")=="dark")
        }
        fun restoreNormalProbe(){
            check(normalProbe)
            val scope=checkNotNull(probeScope)
            // Keep the fixture offline through the entire local reset.
            offline(true)
            // Successful probe cancelled in the ordinary UI. Failure-only
            // fallback may cancel ONLY the matching unsent synthetic timer.
            synchronized(app.timer){app.auth.withScope(scope){
                check(app.auth.scope()==scope && exactProbeDraft(app.database.draft(uid)))
                verifyProbeFrozen()
                app.timer.state()?.let{raw->
                    check(failure!=null && raw.owner==uid && raw.capture==capture && raw.exercise==0 && raw.set==0)
                    app.timer.cancel(uid)
                }
                check(app.timer.state()==null)
            }}
            waitReal{onMain{_,vm->!vm.state.busy && !vm.state.syncing && vm.state.rest==null &&
                vm.state.account?.uid==uid && vm.state.ownerGeneration==scope.generation && exactProbeDraft(vm.state.draft)}}
            synchronized(app.timer){app.auth.withScope(scope){
                check(app.timer.state()==null && app.auth.scope()==scope)
                app.database.atomic{
                    check(exactProbeDraft(app.database.draft(uid)))
                    verifyProbeFrozen()
                    // Explicit isolated test-fixture restoration, not a
                    // product action, timing sample, cloud write or new data.
                    if(app.database.draft(uid)?.toString()!=preparedSerialized)app.database.saveDraft(uid,preparedDraft)
                    if(app.database.setting(uid,"rest.default.duration")!=probeDefault)
                        app.database.setting(uid,"rest.default.duration",checkNotNull(probeDefault),true)
                    if(app.database.setting(uid,"rest.duration")!=probeLegacy)
                        app.database.setting(uid,"rest.duration",checkNotNull(probeLegacy),true)
                }
            }}
            waitReal{onMain{_,vm->!vm.state.busy && !vm.state.syncing && vm.state.account?.uid==uid &&
                vm.state.ownerGeneration==scope.generation && vm.state.rest==null &&
                vm.state.draft?.toString()==preparedSerialized && vm.state.restDefaultDuration==probeDefault?.toLongOrNull()}}
            synchronized(app.timer){app.auth.withScope(scope){
                check(app.timer.state()==null && app.auth.scope()==scope && exactProbeDraft(app.database.draft(uid)) &&
                    draft().toString()==preparedSerialized && hash(draft())==preparedHash &&
                    app.database.setting(uid,"rest.default.duration")==probeDefault && app.database.setting(uid,"rest.duration")==probeLegacy)
                verifyProbeFrozen()
            }}
        }
        try {
            val info=automation.serviceInfo;info.flags=originalFlags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo=info;check(automation.serviceInfo.flags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS!=0)
            val expectedWidth=if(normalProbe)411 else 320
            val expectedScale=if(normalProbe)1f else 1.5f
            check(onMain{a,_->a.resources.configuration.screenWidthDp==expectedWidth && kotlin.math.abs(a.resources.configuration.fontScale-expectedScale)<.001f})
            record("real-display-preflight","screenWidthDp" to JsonPrimitive(expectedWidth),"fontScale" to JsonPrimitive(expectedScale),
                "realTestProcess" to JsonPrimitive(android.os.Process.myPid()),"normalDiagnostic" to JsonPrimitive(normalProbe))
            if(normalProbe){
                val manager=app.getSystemService(ConnectivityManager::class.java)
                check(Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==0 &&
                    manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true)
            }
            // Opening the app starts one synchronisation. Cutting the network in
            // the middle of it left the request waiting for an answer that
            // could no longer arrive, for longer than any screen wait below.
            // Let it finish, as every other wait for the cloud, and then cut.
            waitReal(45000){onMain{_,vm->!vm.state.busy && !vm.state.syncing}}
            offline(true)
            waitReal{owned("home")};click(label("Continuar entrenamiento"),screen="home",listTarget=true,homeDiagnostic=true)
            waitReal{owned()}
            // The initial compact list was obstructed/shortened (483 px),
            // then expanded to the actual available bottom (616 px). Before
            // the first reveal use the existing title-readiness 5s budget
            // to prove actual unobstructed, stable viewport geometry. Do not
            // dismiss an overlay, scroll, or introduce another timeout.
            var entryCandidate:List<Int>?=null;var entrySince=0L;var entryChanges=0
            var entryReceipt:JsonObject?=null
            val entryStarted=SystemClock.elapsedRealtime()
            if(normalProbe)waitReal{runCatching{tree().nodes.any{it.visible && it.text=="Entrenamiento"}}.getOrDefault(false)}
            else try{waitReal{runCatching{
                val t=tree()
                val actual=onMain{a,vm->
                    val decor=a.window.decorView;val xy=IntArray(2);decor.getLocationOnScreen(xy)
                    val insets=checkNotNull(ViewCompat.getRootWindowInsets(decor))
                    val nav=insets.getInsets(WindowInsetsCompat.Type.navigationBars())
                    val valid=a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus() && decor.isAttachedToWindow && decor.isShown &&
                        !insets.isVisible(WindowInsetsCompat.Type.ime()) && vm.editors.screen.value=="session" && vm.state.account?.uid==uid && app.auth.account?.uid==uid &&
                        vm.state.draft?.get("captureId")==str(capture) && app.database.draft(uid)?.get("captureId")==str(capture) && app.timer.state()==null
                    Triple(valid,Rect(xy[0],xy[1],xy[0]+decor.width,xy[1]+decor.height),nav.bottom)
                }
                val list=t.listViewport();val own=t.windows.single{it.id==t.windowId}
                val availableBottom=minOf(t.rootBounds.bottom,actual.second.bottom-actual.third)
                val title=t.nodes.any{it.visible && it.text=="Entrenamiento"}
                val clear=t.windows.none{it.layer>own.layer && it.id!=own.id && Rect.intersects(it.rect,list)} &&
                    t.nodes.none{it.visible && it.dismissable && Rect.intersects(it.rect,list)}
                val full=contained(list,t.rootBounds) && contained(list,actual.second) && kotlin.math.abs(list.bottom-availableBottom)<=1
                val ready=actual.first && title && own.type==AccessibilityWindowInfo.TYPE_APPLICATION && own.active && own.focused && clear && full
                val key=listOf(t.windowId,list.left,list.top,list.right,list.bottom,t.rootBounds.left,t.rootBounds.top,t.rootBounds.right,t.rootBounds.bottom,
                    actual.second.left,actual.second.top,actual.second.right,actual.second.bottom,actual.third)
                val now=SystemClock.elapsedRealtime()
                if(!ready){entryCandidate=null;entrySince=0L}
                else if(entryCandidate!=key){entryCandidate=key;entrySince=now;entryChanges++}
                val stable=if(ready)now-entrySince else 0L
                entryReceipt=obj("listBounds" to bounds(list),"rootBounds" to bounds(t.rootBounds),"decorBounds" to bounds(actual.second),
                    "navigationBottomPx" to JsonPrimitive(actual.third),"availableBottomPx" to JsonPrimitive(availableBottom),
                    "sameFocusedOwnedWorkout" to JsonPrimitive(actual.first),"titleVisible" to JsonPrimitive(title),"actualOverlayClear" to JsonPrimitive(clear),
                    "fullViewport" to JsonPrimitive(full),"stableMs" to JsonPrimitive(stable),"candidateChanges" to JsonPrimitive(entryChanges),
                    "elapsedMs" to JsonPrimitive(now-entryStarted))
                ready && stable>=200L
            }.getOrElse{entryCandidate=null;false}}}catch(e:Throwable){
                runCatching{record("session-entry-viewport-failed","sessionEntryViewport" to (entryReceipt?:JsonNull))};throw e
            }
            record("real-window-prepared","ordinaryRecomposerVenue" to JsonPrimitive(true),"samePreparedCapture" to JsonPrimitive(true),
                "sessionEntryViewport" to (if(normalProbe)JsonNull else checkNotNull(entryReceipt)))
            if(accessibilityNavigation)record("real-window-prepared","localNavigationVenue" to str("platform-accessibility-page"),
                "localAccessibilityActionCount" to JsonPrimitive(0),"localPhysicalRevealCount" to JsonPrimitive(0))
            if(focusedDefault){
                record("focused-default-started","focusedLocalOnly" to JsonPrimitive(true),"notIntegratedAcceptance" to JsonPrimitive(true))
                val first=direct(0,12)
                SystemClock.sleep(1100)
                val second=direct(1,12,first.generation)
                val measuredFirst=row(0)["rest"].contentOrNull()!!
                check(first.boot==second.boot && first.boot==app.timer.boot() && parseTime(measuredFirst)>0 &&
                    parseTime(measuredFirst)==(first.accumulated+second.startElapsed-first.startElapsed)/1000)
                menu("Cambiar predeterminado")
                waitReal{runCatching{tree().nodes.any{it.visible && (it.text=="Duración, segundos" || it.desc=="Duración, segundos" ||
                    it.hint?.contains("Duración, segundos")==true)}}.getOrDefault(false)}
                val defaultModalWindow=tree().windowId
                typeLocalFocusedDefault(defaultModalWindow,second)
                val defaultKeyboardRoot=hideDefaultModalIme(defaultModalWindow,second)
                focusedConfirm(second,defaultModalWindow,defaultKeyboardRoot)
                waitDefaultPostConfirm(defaultModalWindow,second,requireDefaults=true)
                check(app.timer.state()?.let{focusedTimeline(it,second)}==true &&
                    onMain{_,vm->vm.state.rest?.let{focusedTimeline(it,second)}==true})
                val third=direct(2,10,second.generation)
                val measuredSecond=row(1)["rest"].contentOrNull()!!
                check(third.boot==first.boot && parseTime(measuredSecond)>0 &&
                    parseTime(measuredSecond)==(second.accumulated+third.startElapsed-second.startElapsed)/1000 && row(0)["rest"]==str(measuredFirst))
                // Same two original physical menu actions. Bind the
                // actual native Activity before opening and the actual
                // owned dropdown on its final original Cancel tap.
                val cancelWindow=tree().windowId
                val cancelRoot=checkNotNull(localActivityImeRoot(cancelWindow))
                val cancelActivity=onMain{a,_->check(a.window.decorView===cancelRoot.decor);a.window}
                val cancelBefore=draft()
                check(focusedKnownRows(cancelBefore,measuredFirst,measuredSecond) && cancelBefore["submitted"]==JsonPrimitive(false) &&
                    cancelBefore["userId"]==str(uid) && cancelBefore["captureId"]==str(capture) && cancelBefore["routineId"]==str(routine) &&
                    app.timer.state()?.let{focusedTimeline(it,third)}==true && onMain{_,v->v.state.draft==cancelBefore &&
                        v.state.rest?.let{focusedTimeline(it,third)}==true && v.state.restDefaultDuration==10L})
                data class CancelPopup(val view:android.view.View,val token:android.os.IBinder,val windowId:Int)
                var popup:CancelPopup?=null;var beforeTap:Long?=null;var finalCancelPreTap=false
                fun hardCancelData()=app.auth.scope()==focusedScope && app.auth.isCurrent(uid,checkNotNull(focusedScope).generation) &&
                    confirmed()==mapOf(original to originalHash) && routineHashesForDefault(uid)==focusedRoutines &&
                    app.database.pending(uid).isEmpty() && app.database.setting(uid,"rest.default.duration")=="10" &&
                    app.timer.boot()==third.boot
                check(hardCancelData())
                click(button("Opciones de descanso"))
                click(button("Cancelar descanso"),modal=true,requiredPrePhysicalTap={t,n->
                    check(hardCancelData() && draft()==cancelBefore && app.timer.state()?.let{focusedTimeline(it,third)}==true &&
                        onMain{_,v->v.state.draft==cancelBefore && v.state.rest?.let{focusedTimeline(it,third)}==true && v.state.restDefaultDuration==10L})
                    val own=t.windows.single{it.id==t.windowId}
                    check(t.windowId!=cancelWindow && own.type==AccessibilityWindowInfo.TYPE_APPLICATION &&
                        (own.active || own.focused) && contained(n.rect,t.rootBounds))
                    popup=onMain{a,_->
                        check(a.window===cancelActivity && a.window.decorView===cancelRoot.decor && cancelRoot.decor.windowToken===cancelRoot.token)
                        val views=WindowInspector.getGlobalWindowViews().filter{v->
                            if(v.context.packageName!=app.packageName)false else {
                                val node=v.createAccessibilityNodeInfo()
                                try{node?.windowId==t.windowId}finally{node?.recycle()}
                            }
                        }
                        val v=views.single();val token=checkNotNull(v.windowToken)
                        val params=v.layoutParams as? WindowManager.LayoutParams
                        check(v!==cancelRoot.decor && v.rootView===v && v.isAttachedToWindow && v.isShown && isPopupLayout(v) &&
                            token!==cancelRoot.token && params!=null && params.type==WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL &&
                            cancelRoot.decor.applicationWindowToken!=null && params.token===cancelRoot.decor.applicationWindowToken)
                        CancelPopup(v,token,t.windowId)
                    }
                },requiredFinalPhysicalTap={t,n->
                    val bound=checkNotNull(popup)
                    check(t.windowId==bound.windowId && contained(n.rect,t.rootBounds) && hardCancelData() &&
                        draft()==cancelBefore && app.timer.state()?.let{focusedTimeline(it,third)}==true &&
                        onMain{_,v->v.state.draft==cancelBefore && v.state.rest?.let{focusedTimeline(it,third)}==true && v.state.restDefaultDuration==10L})
                    val actualOwner=t.windows.single{it.id==bound.windowId}
                    check(actualOwner.type==AccessibilityWindowInfo.TYPE_APPLICATION && (actualOwner.active || actualOwner.focused))
                    onMain{a,_->
                        val v=bound.view;val params=v.layoutParams as? WindowManager.LayoutParams
                        val d=v.createAccessibilityNodeInfo()
                        val sameId=try{d?.windowId==bound.windowId}finally{d?.recycle()}
                        check(a.window===cancelActivity && a.window.decorView===cancelRoot.decor && cancelRoot.decor.windowToken===cancelRoot.token &&
                            WindowInspector.getGlobalWindowViews().count{it===v}==1 && sameId && v.rootView===v &&
                            v.isAttachedToWindow && v.isShown && v.windowToken===bound.token && isPopupLayout(v) &&
                            params!=null && params.type==WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL &&
                            params.token===cancelRoot.decor.applicationWindowToken)
                    }
                    finalCancelPreTap=true
                },scopedPhysicalArm={armedAt->
                    check(finalCancelPreTap && beforeTap==null)
                    beforeTap=armedAt
                })
                val cancelStarted=SystemClock.elapsedRealtime()
                val boundPopup=checkNotNull(popup);val tapElapsed=checkNotNull(beforeTap)
                check(finalCancelPreTap)
                val minMeasured=third.elapsed(tapElapsed,System.currentTimeMillis(),third.boot)/1000
                var settledDraft:JsonObject?=null;var cancelLast:JsonObject?=null
                var exactExpiryDraft:JsonObject?=null;var vmMeasuredCandidate:JsonObject?=null;var vmPublicationPhase=0
                var rawNullSeen=false;var vmNullSeen=false
                var samples=0;val cancelSamples=mutableListOf<JsonObject>()
                fun measurementSeconds(d:JsonObject?):Long?{
                    if(d==null)return null
                    val row=d.getValue("exercises").jsonArray.single().jsonObject.getValue("sets").jsonArray[2].jsonObject
                    val value=row["rest"]?.jsonPrimitive?.contentOrNull?:return null
                    if(!timerPattern.matches(value))return null
                    val seconds=runCatching{parseTime(value)}.getOrNull()?:return null
                    return seconds.takeIf{es.codeoverdose.gym.domain.elapsedText(it)==value &&
                        d==es.codeoverdose.gym.domain.Capture.editSet(cancelBefore,0,2,"rest",value)}
                }
                fun exactMeasuredBetween(d:JsonObject,lower:Long,upper:Long):Boolean =
                    measurementSeconds(d)?.let{it in lower..upper}==true
                fun exactMeasured(d:JsonObject)=exactMeasuredBetween(d,minMeasured,
                    third.elapsed(SystemClock.elapsedRealtime(),System.currentTimeMillis(),third.boot)/1000)
                // deliverDue may legitimately persist a measurement while
                // the exact third timer survives. Admit it only with the
                // actual bound notified/unscheduled persisted state and
                // that timer's real due alert, never merely elapsed time.
                fun exactDueMeasurement(d:JsonObject,timer:RestState?,persisted:String?):Boolean{
                    if(timer==null || persisted==null || !timer.notified || timer.scheduled || !focusedTimeline(timer,third))return false
                    val stored=runCatching{RestState.parse(json.parseToJsonElement(persisted).jsonObject)}.getOrNull()
                    if(stored!=timer)return false
                    val dueElapsed=third.startElapsed+third.duration*1000-third.accumulated
                    val dueEpoch=third.startEpoch+third.duration*1000-third.accumulated
                    val now=SystemClock.elapsedRealtime()
                    val alert=app.getSystemService(NotificationManager::class.java).activeNotifications.singleOrNull{
                        it.id==42 && it.packageName==app.packageName && it.postTime>=dueEpoch}
                    if(now<dueElapsed || alert==null)return false
                    val latest=minOf(third.elapsed(now,System.currentTimeMillis(),third.boot)/1000,
                        (third.accumulated+(alert.postTime-third.startEpoch).coerceAtLeast(0))/1000)
                    // RestTimer.due can deliver within the final 100 ms.
                    return exactMeasuredBetween(d,(third.duration*1000-100).coerceAtLeast(0)/1000,latest)
                }
                fun exactRows(d:JsonObject)=d["userId"]==str(uid) && d["captureId"]==str(capture) && d["routineId"]==str(routine) &&
                    d["submitted"]==JsonPrimitive(false) && focusedKnownRows(d,measuredFirst,measuredSecond)
                try{
                    // Fold the original post-cancel compound and raw/VM
                    // absence into the SAME existing five-second wait.
                    // Hard data/identity contradictions never get a poll.
                    waitReal{
                        val auth=app.auth.scope()
                        val owner=auth==focusedScope && app.auth.isCurrent(uid,checkNotNull(focusedScope).generation)
                        val originalExact=confirmed()==mapOf(original to originalHash)
                        val routinesExact=routineHashesForDefault(uid)==focusedRoutines
                        val queueEmpty=app.database.pending(uid).isEmpty()
                        val defaultTen=app.database.setting(uid,"rest.default.duration")=="10"
                        val sameBoot=app.timer.boot()==third.boot
                        // The actual timer and its draft update are atomic
                        // in product code, but separate test reads may
                        // straddle that transition. Read the persisted
                        // timer state on both sides of the fresh raw draft,
                        // without holding a DB lock while calling timer.
                        val timerBefore=app.timer.state();val localBefore=app.database.local("rest.active")
                        val raw=app.database.draft(uid)
                        val timerAfter=app.timer.state();val localAfter=app.database.local("rest.active")
                        val beforeNull=timerBefore==null && localBefore==null
                        val afterNull=timerAfter==null && localAfter==null
                        val rawNullBracket=beforeNull && afterNull
                        fun admittedRawTimerSnapshot(timer:RestState?,persisted:String?):Boolean {
                            if(timer==null)return persisted==null
                            if(!focusedTimeline(timer,third))return false
                            // Separate reads may see the expected third
                            // timer and then the atomic clear. This is a
                            // one-direction transition, never a frozen
                            // draft until both complete brackets are null.
                            if(persisted==null)return true
                            val stored=runCatching{RestState.parse(json.parseToJsonElement(persisted).jsonObject)}.getOrNull()
                            return stored?.let{focusedTimeline(it,third)}==true
                        }
                        val rawTimerAllowed=admittedRawTimerSnapshot(timerBefore,localBefore) && admittedRawTimerSnapshot(timerAfter,localAfter) &&
                            (localBefore!=null || afterNull) && (!rawNullSeen || rawNullBracket)
                        val rawRows=raw?.let{runCatching{exactRows(it)}.getOrDefault(false)}==true
                        val rawMeasured=raw?.let{runCatching{exactMeasured(it)}.getOrDefault(false)}==true
                        val rawOriginal=raw==cancelBefore
                        val expiryProvedNow=rawRows && !rawOriginal && rawTimerAllowed &&
                            raw?.let{runCatching{exactDueMeasurement(it,timerAfter,localAfter)}.getOrDefault(false)}==true
                        val expiryPreviouslyKnown=exactExpiryDraft!=null
                        val expiryConsistent=!expiryProvedNow || exactExpiryDraft==null || exactExpiryDraft==raw
                        if(expiryProvedNow && expiryConsistent)exactExpiryDraft=raw
                        val rawKnownExpiry=exactExpiryDraft!=null && raw==exactExpiryDraft
                        val expirySeconds=measurementSeconds(exactExpiryDraft)
                        val rawSeconds=if(rawMeasured || rawKnownExpiry)measurementSeconds(raw)else null
                        fun dueOrNull(timer:RestState?)=timer==null || timer.notified && !timer.scheduled
                        fun localDueOrNull(persisted:String?)=persisted==null ||
                            runCatching{RestState.parse(json.parseToJsonElement(persisted).jsonObject)}.getOrNull()?.let{
                                it.notified && !it.scheduled}==true
                        val timerBeforeDueOrNull=dueOrNull(timerBefore);val localBeforeDueOrNull=localDueOrNull(localBefore)
                        val timerAfterDueOrNull=dueOrNull(timerAfter);val localAfterDueOrNull=localDueOrNull(localAfter)
                        val rawExpiryMonotonic=LocalKeyboardAdmission.focusedCancelExpiryRaw(expirySeconds,expiryPreviouslyKnown,
                            rawOriginal,rawSeconds,timerBeforeDueOrNull && localBeforeDueOrNull,timerAfterDueOrNull && localAfterDueOrNull) &&
                            (exactExpiryDraft==null || expirySeconds!=null)
                        val rawDraftAllowed=rawExpiryMonotonic && LocalKeyboardAdmission.focusedCancelRaw(rawRows,rawOriginal,rawMeasured,rawNullBracket,
                            timerAfter!=null,rawKnownExpiry,expiryConsistent,settledDraft==null || settledDraft==raw)
                        if(localAfter==null)rawNullSeen=true
                        if(rawNullBracket && rawDraftAllowed && rawTimerAllowed){
                            if(settledDraft==null)settledDraft=raw
                            else check(settledDraft==raw){"Focused cancel saved measurement changed after null"}
                        }
                        data class CancelNative(val rootBound:Boolean,val ownGlobal:Boolean,val nativeFocused:Boolean,
                            val popupKnown:Boolean,val popupGone:Boolean,val noOtherOwnedRoots:Boolean,val imeClear:Boolean,
                            val vmOwner:Boolean,val vmRows:Boolean,val vmDraft:JsonObject?,val vmTimerAllowed:Boolean,
                            val vmTimerNull:Boolean,val vmDraftMatchesRaw:Boolean,val vmDefault:Boolean)
                        val native=onMain{a,v->
                            val decor=a.window.decorView
                            val nativeNode=decor.createAccessibilityNodeInfo()
                            val nativeId=try{nativeNode?.windowId==cancelWindow}finally{nativeNode?.recycle()}
                            val rootBound=a.lifecycle.currentState==Lifecycle.State.RESUMED && a.window===cancelActivity && decor===cancelRoot.decor &&
                                decor.rootView===decor && decor.windowToken===cancelRoot.token && decor.isAttachedToWindow && decor.isShown && nativeId &&
                                v.editors.screen.value=="session"
                            val globals=WindowInspector.getGlobalWindowViews()
                            val ownGlobal=globals.count{it===decor}==1
                            val popupCount=globals.count{it===boundPopup.view}
                            val popupParams=boundPopup.view.layoutParams as? WindowManager.LayoutParams
                            val popupNode=if(popupCount==1)boundPopup.view.createAccessibilityNodeInfo()else null
                            val popupId=try{popupNode?.windowId==boundPopup.windowId}finally{popupNode?.recycle()}
                            val popupKnown=popupCount==1 && popupId && boundPopup.view.rootView===boundPopup.view &&
                                boundPopup.view.windowToken===boundPopup.token && boundPopup.view.isAttachedToWindow &&
                                isPopupLayout(boundPopup.view) && popupParams!=null &&
                                popupParams.type==WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL &&
                                popupParams.token===decor.applicationWindowToken
                            val popupGone=popupCount==0 && !boundPopup.view.isAttachedToWindow && !boundPopup.view.isShown
                            val noOther=globals.none{it!==decor && it!==boundPopup.view && it.context.packageName==app.packageName &&
                                it.isAttachedToWindow && it.isShown}
                            val vmDraft=v.state.draft
                            val vmRows=vmDraft?.let{runCatching{exactRows(it)}.getOrDefault(false)}==true
                            val vmTimer=v.state.rest
                            CancelNative(rootBound,ownGlobal,a.hasWindowFocus() && decor.hasWindowFocus(),popupKnown,popupGone,noOther,
                                ViewCompat.getRootWindowInsets(decor)?.isVisible(WindowInsetsCompat.Type.ime())==false,
                                v.state.account?.uid==uid && v.state.ownerGeneration==auth.generation,vmRows,vmDraft,
                                (vmTimer==null || focusedTimeline(vmTimer,third)) && (!vmNullSeen || vmTimer==null),
                                vmTimer==null,vmDraft==raw,v.state.restDefaultDuration==10L)
                        }
                        if(native.vmTimerNull)vmNullSeen=true
                        val observedVm=native.vmDraft
                        val vmOriginal=observedVm==cancelBefore
                        val vmKnownExpiry=exactExpiryDraft!=null && observedVm==exactExpiryDraft
                        val vmMeasured=observedVm?.let{runCatching{exactMeasured(it)}.getOrDefault(false)}==true
                        val vmFrozen=settledDraft!=null && observedVm==settledDraft
                        val vmCandidateConsistent=vmMeasuredCandidate==null ||
                            ((settledDraft==null || settledDraft==vmMeasuredCandidate) &&
                                ((!vmFrozen && (vmOriginal || vmKnownExpiry)) || observedVm==vmMeasuredCandidate))
                        val nextVmPhase=LocalKeyboardAdmission.focusedCancelPublication(vmPublicationPhase,native.vmRows,vmOriginal,
                            vmKnownExpiry,vmMeasured,settledDraft!=null,vmFrozen,vmCandidateConsistent)
                        val vmSeconds=if(vmMeasured || vmKnownExpiry)measurementSeconds(observedVm)else null
                        val vmExpiryMonotonic=LocalKeyboardAdmission.focusedCancelExpiryVm(expirySeconds,nextVmPhase>=2,vmSeconds)
                        val vmAllowed=nextVmPhase>=0 && vmExpiryMonotonic
                        if(vmAllowed){
                            vmPublicationPhase=nextVmPhase
                            if(nextVmPhase>=2 && vmMeasuredCandidate==null)vmMeasuredCandidate=observedVm
                        }
                        val ime=localImeWindow()
                        val imeClear=native.imeClear && ime.shown==false && ime.windowId==null && ime.count==0
                        val windows=automation.windows.map{w->try{val rect=Rect();w.getBoundsInScreen(rect)
                            Window(w.id,w.layer,w.type,w.isActive,w.isFocused,rect)}finally{w.recycle()}}
                        val unique=windows.size<=64 && windows.map{it.id}.distinct().size==windows.size
                        val own=windows.singleOrNull{it.id==cancelWindow}
                        val menu=windows.singleOrNull{it.id==boundPopup.windowId}
                        val ownedInteractive=own!=null && own.type==AccessibilityWindowInfo.TYPE_APPLICATION && (own.active || own.focused)
                        val popupInteractive=menu!=null && menu.type==AccessibilityWindowInfo.TYPE_APPLICATION && (menu.active || menu.focused) &&
                            native.popupKnown
                        val noForeign=windows.none{it.id!=cancelWindow && it.id!=boundPopup.windowId &&
                            (it.focused || it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.active)}
                        val knownTransition=native.rootBound && native.ownGlobal && native.noOtherOwnedRoots &&
                            (native.popupKnown || native.popupGone) && unique && noForeign &&
                            (ownedInteractive || popupInteractive) && (own==null || own.type==AccessibilityWindowInfo.TYPE_APPLICATION) &&
                            (menu==null || menu.type==AccessibilityWindowInfo.TYPE_APPLICATION && native.popupKnown)
                        val hard=LocalKeyboardAdmission.focusedCancelHard(owner,originalExact,routinesExact,queueEmpty,defaultTen,sameBoot,
                            rawDraftAllowed,rawTimerAllowed,native.vmOwner,native.vmRows,vmAllowed,native.vmTimerAllowed,
                            native.vmDefault,knownTransition,imeClear)
                        val actualOwnFocused=own!=null && own.active && own.focused && native.nativeFocused && owned()
                        val ready=hard && rawNullBracket && rawMeasured && settledDraft!=null && settledDraft==raw && native.vmTimerNull &&
                            native.vmDraftMatchesRaw && actualOwnFocused && native.popupGone && menu==null
                        val sample=obj("sameOwnerGeneration" to JsonPrimitive(owner),"originalSessionUnchanged" to JsonPrimitive(originalExact),
                            "routinesUnchanged" to JsonPrimitive(routinesExact),"queueEmpty" to JsonPrimitive(queueEmpty),
                            "rawDefaultTen" to JsonPrimitive(defaultTen),"sameBoot" to JsonPrimitive(sameBoot),
                            "rawRowsAndExpectedDraft" to JsonPrimitive(rawDraftAllowed),"rawTimerExpectedOrNull" to JsonPrimitive(rawTimerAllowed),
                            "rawTimerNull" to JsonPrimitive(rawNullBracket),"rawTimerBeforePersistedNull" to JsonPrimitive(beforeNull),
                            "rawTimerAfterPersistedNull" to JsonPrimitive(afterNull),"rawTimerBeforeNull" to JsonPrimitive(timerBefore==null),
                            "rawLocalBeforeNull" to JsonPrimitive(localBefore==null),"rawTimerAfterNull" to JsonPrimitive(timerAfter==null),
                            "rawLocalAfterNull" to JsonPrimitive(localAfter==null),"rawExactThirdMeasurement" to JsonPrimitive(rawMeasured),
                            "rawDraftOriginal" to JsonPrimitive(rawOriginal),"rawDraftMatchesKnownExpiry" to JsonPrimitive(rawKnownExpiry),
                            "rawExpiryProvedNow" to JsonPrimitive(expiryProvedNow),"knownExactExpiryDraft" to JsonPrimitive(exactExpiryDraft!=null),
                            "expiryDraftConsistent" to JsonPrimitive(expiryConsistent),"expiryPreviouslyKnown" to JsonPrimitive(expiryPreviouslyKnown),
                            "rawTimerBeforeDueOrNull" to JsonPrimitive(timerBeforeDueOrNull),"rawLocalBeforeDueOrNull" to JsonPrimitive(localBeforeDueOrNull),
                            "rawTimerAfterDueOrNull" to JsonPrimitive(timerAfterDueOrNull),"rawLocalAfterDueOrNull" to JsonPrimitive(localAfterDueOrNull),
                            "rawExpiryMonotonic" to JsonPrimitive(rawExpiryMonotonic),
                            "knownExpirySeconds" to (expirySeconds?.let{JsonPrimitive(it)}?:JsonNull),
                            "rawMeasurementSeconds" to (rawSeconds?.let{JsonPrimitive(it)}?:JsonNull),
                            "vmOwnerGeneration" to JsonPrimitive(native.vmOwner),"vmRowsExact" to JsonPrimitive(native.vmRows),
                            "vmExpectedDraft" to JsonPrimitive(vmAllowed),"vmTimerExpectedOrNull" to JsonPrimitive(native.vmTimerAllowed),
                            "vmTimerNull" to JsonPrimitive(native.vmTimerNull),"vmDraftMatchesRaw" to JsonPrimitive(native.vmDraftMatchesRaw),
                            "vmDraftOriginal" to JsonPrimitive(vmOriginal),"vmDraftMatchesKnownExpiry" to JsonPrimitive(vmKnownExpiry),
                            "vmExactFinalMeasurement" to JsonPrimitive(vmMeasured),"vmDraftMatchesFrozen" to JsonPrimitive(vmFrozen),
                            "vmFinalCandidateConsistent" to JsonPrimitive(vmCandidateConsistent),"vmPublicationPhase" to JsonPrimitive(nextVmPhase),
                            "vmExpiryMonotonic" to JsonPrimitive(vmExpiryMonotonic),"vmMeasurementSeconds" to (vmSeconds?.let{JsonPrimitive(it)}?:JsonNull),
                            "vmDefaultTen" to JsonPrimitive(native.vmDefault),"sameNativeActivityRoot" to JsonPrimitive(native.rootBound && native.ownGlobal),
                            "knownOwnedPopupOrAbsent" to JsonPrimitive(native.popupKnown || native.popupGone),"knownOwnedFocusTransition" to JsonPrimitive(knownTransition),
                            "actualOwnFocused" to JsonPrimitive(actualOwnFocused),"knownPopupAbsent" to JsonPrimitive(native.popupGone && menu==null),
                            "actualImeClear" to JsonPrimitive(imeClear),"finalDraftFrozen" to JsonPrimitive(rawNullBracket && rawMeasured && settledDraft!=null && settledDraft==raw),
                            "hardPredicates" to JsonPrimitive(hard),"simultaneouslyVerified" to JsonPrimitive(ready),
                            "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-cancelStarted))
                        cancelLast=sample;samples++
                        // Preserve the entire bounded chronology, including
                        // every positively proved expiry/publication edge.
                        check(samples<=128){"Focused Cancel evidence sample bound exceeded"}
                        cancelSamples+=sample
                        check(hard){"Focused real Cancel changed data, ownership, timer identity or actual native window scope"}
                        ready
                    }
                    // Fresh simultaneous bracket and immutable exact VM
                    // record immediately before persistence preparation.
                    // Encode this SAME frozen draft, not a new looser
                    // after-draft read. All checks use the old deadline.
                    val frozen=checkNotNull(settledDraft)
                    check(hardCancelData() && exactRows(frozen) && exactMeasured(frozen))
                    val beforeNull=app.timer.state()==null && app.database.local("rest.active")==null
                    val finalRaw=app.database.draft(uid)
                    val afterNull=app.timer.state()==null && app.database.local("rest.active")==null
                    val finalVm=onMain{a,v->
                        a.window===cancelActivity && a.window.decorView===cancelRoot.decor &&
                            cancelRoot.decor.windowToken===cancelRoot.token && a.lifecycle.currentState==Lifecycle.State.RESUMED &&
                            a.hasWindowFocus() && v.editors.screen.value=="session" && v.state.account?.uid==uid &&
                            v.state.ownerGeneration==checkNotNull(focusedScope).generation && v.state.draft==frozen &&
                            v.state.rest==null && v.state.restDefaultDuration==10L}
                    val finalScope=hardCancelData() && owned()
                    check(beforeNull && finalRaw==frozen && afterNull && finalVm && finalScope)
                    val elapsed=SystemClock.elapsedRealtime()-cancelStarted
                    check(elapsed<=5000L)
                    val verified=checkNotNull(cancelLast)
                    record("focused-cancel-settled","focusedCancelSettling" to obj("oneOriginalCancelTap" to JsonPrimitive(true),
                        "sameExistingWait" to JsonPrimitive(true),"sameFinalFreshCancelTarget" to JsonPrimitive(finalCancelPreTap),
                        "originalPreTapDeadlineMet" to JsonPrimitive(true),"sameBoundNativePopupBeforeTap" to JsonPrimitive(true),
                        "finalRawTimerNullBracket" to JsonPrimitive(beforeNull && afterNull),
                        "finalFrozenRawVmDraftExact" to JsonPrimitive(finalRaw==frozen && finalVm),"finalHardScopeReproved" to JsonPrimitive(finalScope),
                        "elapsedMs" to JsonPrimitive(elapsed),"samples" to JsonPrimitive(samples),"final" to verified,
                        "observations" to JsonArray(cancelSamples)))
                }catch(e:Throwable){
                    runCatching{record("focused-cancel-failed","focusedCancelSettlingFailure" to obj(
                        "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-cancelStarted),"samples" to JsonPrimitive(samples),
                        "last" to (cancelLast?:JsonNull),"observations" to JsonArray(cancelSamples)))}
                    throw e
                }
                val frozenAfterCancel=checkNotNull(settledDraft)
                check(focusedKnownRows(frozenAfterCancel,measuredFirst,measuredSecond))
                val state=json.parseToJsonElement(focusedStateFile.readText()).jsonObject
                focusedStateFile.writeText(state.with("afterDraft" to str(frozenAfterCancel.toString()),"afterDraftHash" to str(hash(frozenAfterCancel)),
                    "firstMeasured" to str(measuredFirst),"secondMeasured" to str(measuredSecond)).toString())
                focusedPassed=true
                record("focused-default-actions-verified","threePhysicalStarts" to JsonPrimitive(true),"timelineUnchangedDuringDefault" to JsonPrimitive(true),
                    "nextOnlyTen" to JsonPrimitive(true),"exactPriorMeasured" to JsonPrimitive(true),"realCancelVerified" to JsonPrimitive(true),
                    "noSessionSubmitted" to JsonPrimitive(true),"directStartPins" to JsonArray(directPins.toList()),
                    "forceStopPersistencePending" to JsonPrimitive(true),
                    "handoffMeasuredSeconds" to JsonArray(listOf(JsonPrimitive(parseTime(measuredFirst)),JsonPrimitive(parseTime(measuredSecond)))),
                    "handoffElapsedMs" to JsonArray(listOf(JsonPrimitive(first.accumulated+second.startElapsed-first.startElapsed),
                        JsonPrimitive(second.accumulated+third.startElapsed-second.startElapsed))),
                    "rowButtonProofs" to JsonArray(buttonProofs.filter{it.jsonObject["kind"]?.jsonPrimitive?.content=="ROW"}))
                return
            }
            val one:RestState
            var anchorFailure:Throwable?=null
            try {
                one=direct(0,12)
                // The old compact proof needed a post-start test swipe because
                // insertion of the pinned strip pushed the tapped row out of
                // sight. Now require actual preservation of that row WITHOUT
                // any such test drag, within the original five-second reveal
                // budget, checking real pin displacement/compensation first.
                val preRow=checkNotNull(beforeFirstPinRow);val preList=checkNotNull(beforeFirstPinList)
                val anchorStarted=SystemClock.elapsedRealtime()
                var anchorEvidence:JsonObject?=null
                var lastMissingRow:JsonObject?=null
                try{waitReal{runCatching{
                    val t=tree();val list=t.listViewport();val resolved=t.exactButtonControl(rowControl(0))
                    if(resolved==null && anchorTraceSink!=null){
                        // Same actual app tree already read by the readiness
                        // predicate; keep safe geometry even if row is absent.
                        lastMissingRow=obj("listBounds" to bounds(list),
                            "control" to controlFailureShape(t,rowControl(0),ControlReadiness.LIST_REVEAL))
                    }
                    val control=checkNotNull(resolved)
                    val n=control.action;val pinDelta=list.top-preList.top
                    val ordinaryBottom=preRow.top+pinDelta+n.rect.height()
                    val minimalCorrection=if(ordinaryBottom>list.bottom)ordinaryBottom-list.bottom+rowVerticalMargin else 0
                    val observedCorrection=preRow.top+pinDelta-n.rect.top
                    val sameList=pinDelta>0 && preList.left==list.left && preList.right==list.right && preList.bottom==list.bottom &&
                        preList.height()-list.height()==pinDelta
                    val full=contained(n.rect,list) && contained(control.label.rect,n.rect) &&
                        n.rect.top>=list.top+rowVerticalMargin && n.rect.bottom<=list.bottom-rowVerticalMargin &&
                        n.rect.width()/density>=48f && n.rect.height()/density>=48f
                    val sameGeneration=app.timer.state()?.let{it.generation==one.generation && it.capture==capture && it.owner==uid}==true
                    val same=owned() && sameGeneration
                    val shiftMatches=kotlin.math.abs(observedCorrection-minimalCorrection)<=2
                    anchorEvidence=obj("beforeRow" to bounds(preRow),"beforeList" to bounds(preList),"afterRow" to bounds(n.rect),"afterList" to bounds(list),
                        "pinDisplacementPx" to JsonPrimitive(pinDelta),"minimalCorrectionPx" to JsonPrimitive(minimalCorrection),"observedCorrectionPx" to JsonPrimitive(observedCorrection),
                        "sameOwnedGeneration" to JsonPrimitive(same),"sameListGeometry" to JsonPrimitive(sameList),"actualFullRow" to JsonPrimitive(full),
                        "minimalShiftMatches" to JsonPrimitive(shiftMatches),"withoutTestSwipe" to JsonPrimitive(true),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-anchorStarted))
                    if(full){
                        checkTarget(t,n,minSize=true,listTarget=true)
                        checkRowInterior(t,n,rowControl(0))
                    }
                    same && sameList && full && shiftMatches && (normalProbe || accessibilityNavigation || minimalCorrection>0) && readTimer(t,0).rowRemaining!=null
                }.getOrDefault(false)}}catch(e:Throwable){
                    runCatching{
                        if(anchorTraceSink==null)record("start-anchor-failed","anchorAfterStart" to (anchorEvidence?:JsonNull))
                        else record("start-anchor-failed","anchorAfterStart" to (anchorEvidence?:JsonNull),"missingAnchorRow" to (lastMissingRow?:JsonNull))
                    };throw e
                }
                record("start-anchor-verified","anchorAfterStart" to checkNotNull(anchorEvidence),"noPostStartTestSwipe" to JsonPrimitive(true))
                if(accessibilityNavigation){
                    check(navigationAtFirstTap==accessibilityActionCount && physicalRevealCount==0)
                    val positive=checkNotNull(anchorEvidence).getValue("minimalCorrectionPx").jsonPrimitive.int>0
                    record("start-anchor-verified","localAnchorEvidenceKind" to str(if(positive)"positive-correction" else "interior-already-visible"),
                        "noPostStartTestNavigation" to JsonPrimitive(true),
                        "navigationAtFirstTap" to JsonPrimitive(checkNotNull(navigationAtFirstTap)),
                        "navigationAfterAnchor" to JsonPrimitive(accessibilityActionCount))
                }
            }catch(e:Throwable){anchorFailure=e;throw e}
            finally{
                if(anchorTraceArmed){
                    try{
                        val snapshot=checkNotNull(anchorTraceSink).endRestAnchorTrace()
                        anchorTraceArmed=false
                        check(snapshot.events.size<=32 && snapshot.omitted>=0)
                        record(report.getValue("stage").jsonPrimitive.content,"restAnchorTrace" to anchorTraceJson(snapshot))
                        if(anchorFailure==null)check(snapshot.events.isNotEmpty()){"Actual local anchor trace missing"}
                    }catch(diagnostic:Throwable){if(anchorFailure!=null)anchorFailure!!.addSuppressed(diagnostic) else throw diagnostic}
                }
            }
            var previous:Long?=null;var previousSample=0L;var lastChange=SystemClock.elapsedRealtime()
            val distinct=mutableSetOf<Long>();val deadline=SystemClock.elapsedRealtime()+8000L
            while(distinct.size<5) {
                check(SystemClock.elapsedRealtime()<deadline){"Fewer than four real second transitions"}
                val low=SystemClock.elapsedRealtime()
                // Pin/row are from ONE real platform tree; the clock bracket
                // is wall elapsedRealtime, never a virtual test clock.
                val observedTree=tree()
                val observed=try{readTimer(observedTree,0)}catch(e:Throwable){
                    record("timer-read-failed","sampleOrdinal" to JsonPrimitive(samples.size+1),
                        "lowElapsedMs" to JsonPrimitive(low),"failedElapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()),
                        "acceptedSamples" to JsonArray(samples.toList()),"actualTreeReceipt" to timerStructure(observedTree,0))
                    throw e
                }
                val high=SystemClock.elapsedRealtime()
                val shown=observed.remaining;val rowShown=checkNotNull(observed.rowRemaining)
                val minimum=((one.duration*1000-(high-one.startElapsed)).coerceAtLeast(0)+999)/1000
                val maximum=((one.duration*1000-(low-one.startElapsed)).coerceAtLeast(0)+999)/1000
                val raw=app.timer.state();val vmMatches=onMain{_,vm->raw!=null && vm.state.rest?.generation==raw.generation}
                val sample=obj("sampleElapsedMs" to JsonPrimitive(high-one.startElapsed),"visibleRemaining" to JsonPrimitive(shown),
                    "visibleActiveRowRemaining" to JsonPrimitive(rowShown),"expectedMin" to JsonPrimitive(minimum),"expectedMax" to JsonPrimitive(maximum),
                    "lowElapsedMs" to JsonPrimitive(low),"highElapsedMs" to JsonPrimitive(high),"startElapsedMs" to JsonPrimitive(one.startElapsed),
                    "durationSeconds" to JsonPrimitive(one.duration),"accumulatedMs" to JsonPrimitive(one.accumulated),
                    "rawGenerationMatches" to JsonPrimitive(raw?.generation==one.generation),"rawOwnerCaptureMatches" to JsonPrimitive(raw!=null && raw.owner==uid && raw.capture==capture),
                    "vmGenerationMatches" to JsonPrimitive(vmMatches),"rawRemainingSeconds" to (raw?.let{JsonPrimitive(app.timer.sample(it).remainingSeconds)}?:JsonNull),
                    "rawStartElapsedMs" to (raw?.let{JsonPrimitive(it.startElapsed)}?:JsonNull),"rawAccumulatedMs" to (raw?.let{JsonPrimitive(it.accumulated)}?:JsonNull),
                    "rawDuration" to (raw?.let{JsonPrimitive(it.duration)}?:JsonNull),"sameBoot" to JsonPrimitive(raw?.boot==app.timer.boot()),
                    "rawRunning" to JsonPrimitive(raw?.running==true),"rawNotified" to JsonPrimitive(raw?.notified==true),
                    "resumedOwnedWorkout" to JsonPrimitive(owned()),
                    "counterBounds" to bounds(observed.pinBounds),"activeRowBounds" to bounds(checkNotNull(observed.rowBounds)),"listBounds" to bounds(observed.listBounds))
                record("sampling","attemptedSample" to sample,"acceptedSamples" to JsonArray(samples.toList()),"sampleOrdinal" to JsonPrimitive(samples.size+1))
                check(shown in (minimum-1).coerceAtLeast(0)..(maximum+1) && kotlin.math.abs(shown-rowShown)<=1){"Actual visible timer bracket or same-row agreement failed"}
                if(previous!=null){
                    check(high-previousSample<=1500){"Real UI sampling cadence exceeded 1.5 seconds"}
                    check(previous!!-shown in 0..1){"Counter jumped or increased during normal rest"}
                    if(shown!=previous)lastChange=high else check(high-lastChange<=1500){"Visible counter plateaued"}
                }
                check(shown>0 && raw!=null && raw.generation==one.generation && raw.owner==uid && raw.capture==capture && vmMatches && owned())
                samples+=sample;distinct+=shown;previous=shown;previousSample=high
                if(distinct.size<5)SystemClock.sleep(250)
            }
            screenshot("running");record("ticking-verified","sampledSeconds" to JsonArray(samples),"distinctVisibleSeconds" to JsonPrimitive(distinct.size),"noScrollToBanner" to JsonPrimitive(true))
            if(accessibilityNavigation){
                check(navigationAtFirstTap==accessibilityActionCount && physicalRevealCount==0)
                record("ticking-verified","noTestNavigationFirstStartThroughSamples" to JsonPrimitive(true),
                    "navigationAfterInitialSamples" to JsonPrimitive(accessibilityActionCount))
            }
            if(normalProbe){
                menu("Cancelar descanso")
                waitReal{app.timer.state()==null && onMain{_,vm->vm.state.rest==null}}
                // The closed menu gives the focus back a moment later.
                waitReal{onMain{a,_->a.hasWindowFocus()}}
                val ownWindow=owned();val ownWorkout=owned(focus=false)
                val sameDraft=exactProbeDraft(draft());val queueEmpty=app.database.pending(uid).isEmpty()
                record("ticking-verified","cancelRead" to obj("ownWindow" to JsonPrimitive(ownWindow),"ownWorkout" to JsonPrimitive(ownWorkout),
                    "sameDraft" to JsonPrimitive(sameDraft),"queueEmpty" to JsonPrimitive(queueEmpty),
                    "syncing" to JsonPrimitive(onMain{_,vm->vm.state.syncing})))
                check(ownWindow && sameDraft && queueEmpty)
                verifyProbeFrozen()
                probePassed=true
                record("normal-probe-cancelled","realCancelVerified" to JsonPrimitive(true))
                return
            }
            click(rowControl(0),listTarget=true);waitReal{app.timer.state()?.running==false && onMain{_,vm->vm.state.rest?.running==false}}
            val stopped=checkNotNull(app.timer.state());waitReal{runCatching{readTimer(tree(),0).status=="Descanso en pausa"}.getOrDefault(false)}
            val paused=readTimer(tree(),0);val pauseStart=SystemClock.elapsedRealtime()
            SystemClock.sleep(2200)
            val afterPause=readTimer(tree(),0);val pausedMs=SystemClock.elapsedRealtime()-pauseStart
            check(pausedMs>=2200 && afterPause.remaining==paused.remaining && afterPause.measured==paused.measured && app.timer.state()==stopped)
            screenshot("paused")
            click(rowControl(0),listTarget=true);val resumed=current(0,12,one.generation);check(resumed.accumulated==stopped.accumulated)
            val due=resumed.startEpoch+(resumed.duration*1000-resumed.accumulated)
            val notices=app.getSystemService(NotificationManager::class.java)
            waitReal(18000){app.timer.state()?.notified==true && notices.activeNotifications.any{it.id==42 && it.postTime>=due}}
            waitReal{runCatching{readTimer(tree(),0).status=="Descanso cumplido"}.getOrDefault(false)}
            val expired=readTimer(tree(),0);check(expired.remaining==0L && expired.measured>=12)
            val notice=notices.activeNotifications.single{it.id==42};check(notice.postTime-due in 0..5000)
            SystemClock.sleep(1600);val overrun=readTimer(tree(),0)
            check(overrun.remaining==0L && overrun.measured>expired.measured && notices.activeNotifications.single{it.id==42}.postTime==notice.postTime)
            screenshot("expired");record("pause-expiry-verified","pauseStableRealMs" to JsonPrimitive(pausedMs),"expiryRemaining" to JsonPrimitive(0),
                "measuredOverrunSeconds" to JsonPrimitive(overrun.measured),"alertLateMs" to JsonPrimitive(notice.postTime-due),"oneObservedAlert" to JsonPrimitive(true))
            val two=direct(1,12,resumed.generation)
            val oneMeasured=row(0)["rest"].contentOrNull()!!
            check(parseTime(oneMeasured)>=overrun.measured && parseTime(oneMeasured)==(resumed.accumulated+two.startElapsed-resumed.startElapsed)/1000 &&
                row(0)["weight"]==str("12") && row(0)["reps"]==str("8"))
            reveal(button("Quitar última"));click(button("Quitar última"),listTarget=true)
            waitReal{draft().getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray.size==2}
            check(app.timer.state()?.let{it.generation==two.generation && it.set==1 && it.duration==12L && it.running}==true)
            reveal(button("+ Serie"),postRemovalAddGeneration=if(accessibilityNavigation ||
                BuildConfig.LOCAL_TIMER_QA && !normalProbe && !focusedDefault &&
                app.packageName=="es.codeoverdose.gym.timerqa" && InstrumentationRegistry.getArguments().getString("gymLocalTimerQa")=="demo-gym-sync-local-only")
                two.generation else null)
            click(button("+ Serie"),listTarget=true);waitReal{draft().getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray.size==3}
            typed(2,true,"14",traceThirdLoad=strictLocalInput,tracePhysicalThirdLoad=!accessibilityNavigation,
                physicalFirstExpected=if(BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation)two else null)
            typed(2,false,"10",physicalFirstExpected=if(BuildConfig.LOCAL_TIMER_QA && !accessibilityNavigation)two else null)
            menu("Cambiar predeterminado");restDialog(10,"Guardar predeterminado")
            waitReal{app.database.setting(uid,"rest.default.duration")=="10"}
            check(app.timer.state()?.let{it.generation==two.generation && it.duration==12L && it.set==1}==true)
            val three=direct(2,10,two.generation)
            val twoMeasured=row(1)["rest"].contentOrNull()!!
            check(parseTime(twoMeasured)>0 && parseTime(twoMeasured)==(three.startElapsed-two.startElapsed)/1000 && row(0)["rest"]==str(oneMeasured))
            record("three-sets-verified","threeDistinctSetStarts" to JsonPrimitive(true),"sameDefaultTwoStarts" to JsonPrimitive(true),
                "changedDefaultAppliedNextOnly" to JsonPrimitive(true),"previousMeasuredRetained" to JsonPrimitive(true),"unrelatedRemovalPreservedTimer" to JsonPrimitive(true),
                "thirdStartFromSecondAlertMs" to JsonPrimitive(three.startEpoch-alertDue(two)))
            menu("Cambiar duración de este descanso");restDialog(45,"Reiniciar")
            val longThird=current(2,45,three.generation);check(app.database.setting(uid,"rest.default.duration")=="10")
            check(device.pressHome());device.sleep();SystemClock.sleep(2200);device.wakeUp();shell("wm dismiss-keyguard")
            val launcher=shell("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${app.packageName}/es.codeoverdose.gym.MainActivity")
            check(launcher.contains("Status: ok") && !launcher.contains("Error",ignoreCase=true))
            waitReal(15000){device.currentPackageName==app.packageName};waitReal(15000){runCatching{owned()}.getOrDefault(false)}
            val reopening=SystemClock.elapsedRealtime()
            val afterLock=readTimer(tree(),2,false).remaining
            val expected=((45000-(reopening-longThird.startElapsed)).coerceAtLeast(0)+999)/1000
            check(kotlin.math.abs(afterLock-expected)<=1 && app.timer.state()?.generation==longThird.generation)
            val localInvalid=if(strictLocalInput)dismissLocalPostReturnIme(longThird)else null
            if(accessibilityNavigation && !strictLocalInput){
                // Android may bring the keyboard back after unlocking. Close
                // it once, if at all, and require half a second without it.
                settleReturnedKeyboard()
                check(owned() && app.timer.state()?.generation==longThird.generation)
            }
            typed(2,true,"501",proveIme=true,localInvalid=localInvalid)
            reveal(button("Guardar entrenamiento"));click(button("Guardar entrenamiento"),listTarget=true)
            waitReal{tree().nodes.any{it.visible && it.text?.contains("Valor fuera del intervalo")==true}}
            waitReal{onMain{_,vm->!vm.state.busy}}
            check(app.timer.state()?.let{it.generation==longThird.generation && it.running && it.capture==capture && it.set==2}==true &&
                draft()["submitted"]==JsonPrimitive(false) && row(2)["weight"]==str("501") && app.database.pending(uid).isEmpty())
            waitReal{tree().nodes.none{it.visible && (it.dismissable || it.text?.contains("Valor fuera del intervalo")==true)}}
            val correction=if(strictLocalInput){
                check(admittedVenue && !focusedDefault && !normalProbe &&
                    report["localInvalidLoadInput"]?.jsonObject?.get("exact501SourceReadback")==JsonPrimitive(true) &&
                    report["localInvalidLoadBack"]?.jsonObject?.get("strictClearAfterNoHigherException")==JsonPrimitive(true) &&
                    workoutFieldProofs.size==3 && localPriorInputs[LocalWorkoutField.THIRD_LOAD]?.second=="501")
                val before=draft()
                val auth=app.auth.scope()
                check(auth==accessibilityScope && auth.uid==uid && owned() &&
                    before["captureId"]==str(capture) && before["userId"]==str(uid) && before["routineId"]==str(routine) &&
                    before["submitted"]==JsonPrimitive(false) && row(2)["weight"]==str("501") && row(2)["reps"]==str("10") &&
                    app.database.pending(uid).isEmpty() && app.database.setting(uid,"rest.default.duration")=="10" &&
                    app.timer.state()?.let{focusedTimeline(it,longThird)}==true &&
                    onMain{_,vm->vm.state.account?.uid==uid && vm.state.ownerGeneration==auth.generation &&
                        !vm.state.busy && vm.state.draft==before && vm.state.restDefaultDuration==10L &&
                        vm.state.rest?.let{focusedTimeline(it,longThird)}==true})
                record("actual-invalid-refusal-verified","localInvalidRefusal" to obj(
                    "actualRefusalAndErrorDismissed" to JsonPrimitive(true),"priorPhysical501InputAndBack" to JsonPrimitive(true),
                    "exactUnsubmittedRawVm501AndRepsTen" to JsonPrimitive(true),"sameOwnerCaptureTimeline45" to JsonPrimitive(true),
                    "rawVmDefaultTenAndEmptyQueue" to JsonPrimitive(true)))
                LocalCorrectionOrigin(longThird,before,physicalRevealCount,accessibilityActionCount)
            }else null
            typed(2,true,"14",correction=correction);screenshot("resumed")
            record("lock-and-refusal-verified","lockLauncherReentry" to JsonPrimitive(true),"imeCounterVisible" to JsonPrimitive(true),
                "invalidSavePreservedTimer" to JsonPrimitive(true),"overrideDidNotChangeDefault" to JsonPrimitive(true))
            val preSaveMeasured=readTimer(tree(),2,false).measured;check(preSaveMeasured>0 && app.timer.state()?.generation==longThird.generation)
            reveal(button("Guardar entrenamiento"));click(button("Guardar entrenamiento"),listTarget=true)
            waitReal(45000){app.database.pending(uid).any{it.kind=="session.create"&&it.entity==capture}}
            val queued=app.database.pending(uid).single{it.kind=="session.create"&&it.entity==capture}
            check(app.timer.state()==null && draft()["submitted"]==JsonPrimitive(true))
            val fields=queued.payload.getValue("fields").jsonObject.let{
                it.with("fecha" to timestamp(Instant.parse(requireNotNull(it["fecha"].scalar())).truncatedTo(ChronoUnit.MICROS)))
            }
            val saved=fields["ejercicios"].values()[0].fields()["sets"].values().map{it.fields()}
            check(saved.size==3 && saved[0].string("tiempoDescanso")==oneMeasured && saved[1].string("tiempoDescanso")==twoMeasured &&
                saved[0].double("peso")==12.0 && saved[1].double("peso")==13.0 && saved[2].double("peso")==14.0 &&
                saved.map{it.string("reps")}==listOf("8","9","10") && parseTime(saved[2].string("tiempoDescanso"))>=preSaveMeasured &&
                parseTime(saved[2].string("tiempoDescanso"))<=(SystemClock.elapsedRealtime()-longThird.startElapsed)/1000)
            val expectedHash=hash(encodeFields(fields))
            File(app.filesDir,"native-live-qa-timer-expected.json").writeText(obj("captureId" to str(capture),"fieldsHash" to str(expectedHash),
                "originalHash" to str(originalHash),"defaultDuration" to str("10"),"restoreDefault" to str(priorDefault),"restoreLast" to str(priorLast),
                "process" to JsonPrimitive(android.os.Process.myPid())).toString())
            offline(false)
            waitReal(45000){tree().action(button("Sincronizar"))!=null}
            // This is the existing native queued-save retry, not a test-only
            // repository call; the submitted capture may be back on Home.
            val destination=onMain{_,vm->vm.editors.screen.value}
            click(button("Sincronizar"),screen=destination,minSize=false,guard={
                onMain{a,vm->
                    val local=app.database.draft(uid)
                    // The saved workout may leave for Home while this one
                    // Sync button settles; it is the same action on both.
                    val here=vm.editors.screen.value
                    a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus() &&
                        (here==destination || accessibilityNavigation && !strictLocalInput && here in setOf("home","session")) &&
                        app.auth.account?.uid==uid && vm.state.account?.uid==uid &&
                        (local?.get("captureId")==str(capture) || (local==null && confirmed()[capture]==expectedHash))
                }
            })
            waitReal(45000){app.database.pending(uid).isEmpty() && app.database.draft(uid)==null}
            check(confirmed()==mapOf(original to originalHash,capture to expectedHash) && originalFile.readBytes().contentEquals(frozenOriginal))
            record("verified","actualMultiSetSave" to JsonPrimitive(true),"newSessionHash" to str(expectedHash),"originalHashUnchanged" to JsonPrimitive(true),
                "newSessionQueueEmpty" to JsonPrimitive(true),"savedMeasuredRests" to JsonArray(saved.map{str(it.string("tiempoDescanso"))}))
        }catch(e:Throwable){
            failure=e
            runCatching{record("failed","failedAt" to report.getValue("stage"),"failureType" to str(e.javaClass.simpleName))}
            runCatching{if(owned() && tree().windowId>=0)device.takeScreenshot(File(app.filesDir,
                if(normalProbe)"native-live-qa-timer-normal-probe-failure.png" else "native-live-qa-timer-real-failure.png"))}
            throw e
        }finally{
            try {
                check(app.auth.account?.uid==uid)
                if(focusedDefault){
                    if(failure!=null || !focusedPassed)restoreFocusedDefaultFixture()
                }else if(normalProbe){
                    restoreNormalProbe()
                    probeRestored=true
                }else if(failure!=null)app.database.draft(uid)?.let{remaining->
                    if(remaining["submitted"]==JsonPrimitive(false) && remaining["captureId"]==str(capture)){
                        app.timer.state()?.let{check(it.owner==uid && it.capture==capture)}
                        app.timer.cancel(uid);app.database.saveDraft(uid,null)
                    }
                }
            }catch(cleanup:Throwable){if(failure!=null)failure!!.addSuppressed(cleanup) else throw cleanup}
            finally{
                try{val info=automation.serviceInfo;info.flags=originalFlags;automation.serviceInfo=info;check(automation.serviceInfo.flags==originalFlags);flagsRestored=true}
                catch(restore:Throwable){if(failure!=null)failure!!.addSuppressed(restore) else throw restore}
                finally{try{offline(false);networkRestored=true}catch(network:Throwable){if(failure!=null)failure!!.addSuppressed(network) else throw network}}
            }
            if(focusedDefault && (!focusedPassed || failure!=null) && networkRestored){
                try{verifyFocusedDefaultRestored()}catch(cleanup:Throwable){if(failure!=null)failure!!.addSuppressed(cleanup) else throw cleanup}
            }
            if(focusedDefault && focusedPassed && failure==null && flagsRestored && networkRestored){
                record("focused-default-actions-verified","interactiveWindowFlagsRestored" to JsonPrimitive(true),"networkRestored" to JsonPrimitive(true))
            }
            if(normalProbe && probeRestored && flagsRestored && networkRestored){
                try {
                    // Verify again after restoring connectivity; no prepared
                    // capture was ever submitted or exposed to the web peer.
                    val scope=checkNotNull(probeScope)
                    waitReal{onMain{_,vm->!vm.state.busy && !vm.state.syncing && vm.state.account?.uid==uid &&
                        vm.state.ownerGeneration==scope.generation && vm.state.rest==null &&
                        vm.state.draft?.toString()==preparedSerialized && vm.state.restDefaultDuration==probeDefault?.toLongOrNull()}}
                    synchronized(app.timer){app.auth.withScope(scope){
                        check(app.timer.state()==null && draft().toString()==preparedSerialized && hash(draft())==preparedHash &&
                            app.database.setting(uid,"rest.default.duration")==probeDefault && app.database.setting(uid,"rest.duration")==probeLegacy)
                        verifyProbeFrozen()
                    }}
                    record(if(probePassed && failure==null)"normal-probe-verified" else "normal-probe-failed-clean",
                        "normalProbePassed" to JsonPrimitive(probePassed && failure==null),
                        "cleanupVerified" to JsonPrimitive(true),"preparedHashRestored" to JsonPrimitive(true),
                        "serializedDraftRestored" to JsonPrimitive(true),"originalFilesRoutineQueueUnchanged" to JsonPrimitive(true),
                        "ownerSettingsRestored" to JsonPrimitive(true),"rawVmAbsentAndDraftRestored" to JsonPrimitive(true),
                        "interactiveWindowFlagsRestored" to JsonPrimitive(true),"networkRestored" to JsonPrimitive(true))
                }catch(cleanup:Throwable){if(failure!=null)failure!!.addSuppressed(cleanup) else throw cleanup}
            }
        }
    }
    private fun focusedDefaultNetwork(offline:Boolean){
        shell("cmd connectivity airplane-mode "+if(offline)"enable" else "disable")
        shell("svc wifi "+if(offline)"disable" else "enable")
        val manager=app.getSystemService(ConnectivityManager::class.java)
        waitReal(30000){
            val airplane=Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
            if(offline)airplane==1 && manager.activeNetwork==null else airplane==0 &&
                manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
        }
    }
    private fun routineHashesForDefault(uid:String)=app.repository.routines(uid,false).associate{it.id to hash(encodeFields(it.fields))}
    private fun focusedKnownRows(d:JsonObject,first:String,second:String):Boolean {
        val rows=d.getValue("exercises").jsonArray.single().jsonObject.getValue("sets").jsonArray.map{it.jsonObject}
        return rows.size==3 && rows[0]["rest"]==str(first) && rows[1]["rest"]==str(second) &&
            rows.map{it["weight"]}==listOf(str("12"),str("13"),str("14")) &&
            rows.map{it["reps"]}==listOf(str("8"),str("9"),str("10"))
    }
    private fun focusedStoredState():JsonObject {
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA)
        val state=json.parseToJsonElement(File(app.filesDir,"native-local-default-state.json").readText()).jsonObject
        val fixture=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
        val record=json.parseToJsonElement(File(app.filesDir,"native-live-qa-timer-prepared.json").readText()).jsonObject
        val snapshot=state.getValue("draft").jsonPrimitive.content;val d=json.parseToJsonElement(snapshot).jsonObject
        check(state["owner"]==fixture["uid"] && state["original"]==fixture["capture"] && state["routine"]==fixture["routine"] &&
            state["capture"]==record["captureId"] && state["capture"]!=state["original"] && state["default"]==str("12") &&
            state.getValue("last").jsonPrimitive.content.toLongOrNull()?.let{it in 1L..86400L}==true && d.toString()==snapshot &&
            d["userId"]==state["owner"] && d["captureId"]==state["capture"] && d["routineId"]==state["routine"] &&
            d["submitted"]==JsonPrimitive(false) && hash(d)==record.getValue("draftHash").jsonPrimitive.content && state["originalHash"]==record["originalHash"])
        return state
    }
    private fun verifyFocusedDefaultRestored(){
        val state=focusedStoredState();val uid=state.getValue("owner").jsonPrimitive.content
        val scope=app.auth.scope();check(scope.uid==uid)
        val snapshot=state.getValue("draft").jsonPrimitive.content
        waitReal{onMain{_,vm->vm.state.account?.uid==uid && vm.state.ownerGeneration==scope.generation && vm.state.rest==null &&
            vm.state.draft?.toString()==snapshot && vm.state.restDefaultDuration==state.getValue("default").jsonPrimitive.content.toLong()}}
        check(app.auth.isCurrent(uid,scope.generation) && app.timer.state()==null && app.database.pending(uid).isEmpty() &&
            app.database.draft(uid)?.toString()==snapshot && app.database.setting(uid,"rest.default.duration")==state.getValue("default").jsonPrimitive.content &&
            app.database.setting(uid,"rest.duration")==state.getValue("last").jsonPrimitive.content &&
            routineHashesForDefault(uid)==state.getValue("routines").jsonObject.mapValues{it.value.jsonPrimitive.content} &&
            app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==mapOf(state.getValue("original").jsonPrimitive.content to state.getValue("originalHash").jsonPrimitive.content))
        for((file,key) in listOf("native-live-qa-expected.json" to "originalFileHash","native-live-qa-timer-prepared.json" to "preparedFileHash","native-live-qa-timer-multi.json" to "layoutFileHash"))
            check(hash(str(File(app.filesDir,file).readText()))==state.getValue(key).jsonPrimitive.content)
    }
    private fun restoreFocusedDefaultFixture(){
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA)
        val state=focusedStoredState()
        val uid=state.getValue("owner").jsonPrimitive.content;val capture=state.getValue("capture").jsonPrimitive.content
        val original=state.getValue("original").jsonPrimitive.content;val routine=state.getValue("routine").jsonPrimitive.content
        val snapshot=state.getValue("draft").jsonPrimitive.content
        val prepared=json.parseToJsonElement(snapshot).jsonObject
        val scope=app.auth.scope();check(scope.uid==uid && capture!=original)
        fun safe(){
            val d=checkNotNull(app.database.draft(uid))
            check(app.auth.scope()==scope && d["userId"]==str(uid) && d["captureId"]==str(capture) &&
                d["routineId"]==str(routine) && d["submitted"]==JsonPrimitive(false) && app.database.pending(uid).isEmpty())
            check(app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==mapOf(original to state.getValue("originalHash").jsonPrimitive.content))
            check(routineHashesForDefault(uid)==state.getValue("routines").jsonObject.mapValues{it.value.jsonPrimitive.content})
            for((file,key) in listOf("native-live-qa-expected.json" to "originalFileHash","native-live-qa-timer-prepared.json" to "preparedFileHash", "native-live-qa-timer-multi.json" to "layoutFileHash"))
                check(hash(str(File(app.filesDir,file).readText()))==state.getValue(key).jsonPrimitive.content)
        }
        focusedDefaultNetwork(true)
        // A scoped synthetic fixture reset only, never a product transition or
        // a measurement. No pending/submitted/unknown capture can be touched.
        synchronized(app.timer){app.auth.withScope(scope){
            safe();app.timer.state()?.let{check(it.owner==uid && it.capture==capture);app.timer.cancel(uid)}
            app.database.atomic{safe();app.database.saveDraft(uid,prepared)
                app.database.setting(uid,"rest.default.duration",state.getValue("default").jsonPrimitive.content,true)
                app.database.setting(uid,"rest.duration",state.getValue("last").jsonPrimitive.content,true)}
        }}
        waitReal{onMain{_,vm->vm.state.account?.uid==uid && vm.state.ownerGeneration==scope.generation && vm.state.rest==null &&
            vm.state.draft?.toString()==snapshot && vm.state.restDefaultDuration==state.getValue("default").jsonPrimitive.content.toLong()}}
        safe();check(app.timer.state()==null && app.database.draft(uid)?.toString()==snapshot &&
            app.database.setting(uid,"rest.default.duration")==state.getValue("default").jsonPrimitive.content &&
            app.database.setting(uid,"rest.duration")==state.getValue("last").jsonPrimitive.content)
    }
    @Test fun verifyTimerDefaultFocusedPersistence(){
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA &&
            InstrumentationRegistry.getArguments().getString("gymLocalTimerScenario")=="default-focused")
        val state=focusedStoredState()
        check(android.os.Process.myPid()!=state.getValue("process").jsonPrimitive.int)
        val uid=state.getValue("owner").jsonPrimitive.content;val scope=app.auth.scope();check(scope.uid==uid)
        val snapshot=state.getValue("afterDraft").jsonPrimitive.content
        var passed=false;var primary:Throwable?=null
        try {
            waitReal{onMain{a,vm->a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus() &&
                vm.state.account?.uid==uid && vm.state.ownerGeneration==scope.generation && app.auth.isCurrent(uid,scope.generation) &&
                vm.state.restDefaultDuration==10L && vm.state.rest==null && vm.state.draft?.toString()==snapshot}}
            check(app.database.setting(uid,"rest.default.duration")=="10" && app.timer.state()==null && app.database.pending(uid).isEmpty() &&
                app.database.draft(uid)?.toString()==snapshot && hash(checkNotNull(app.database.draft(uid)))==state.getValue("afterDraftHash").jsonPrimitive.content)
            check(focusedKnownRows(checkNotNull(app.database.draft(uid)),state.getValue("firstMeasured").jsonPrimitive.content,
                state.getValue("secondMeasured").jsonPrimitive.content))
            passed=true
        }catch(e:Throwable){primary=e;throw e}
        finally{
            var cleanupFailure:Throwable?=null
            fun clean(block:()->Unit){try{block()}catch(e:Throwable){if(cleanupFailure==null)cleanupFailure=e else cleanupFailure!!.addSuppressed(e)}}
            clean{restoreFocusedDefaultFixture()};clean{focusedDefaultNetwork(false)};clean{verifyFocusedDefaultRestored()}
            cleanupFailure?.let{if(primary!=null)primary!!.addSuppressed(it) else throw it}
        }
        check(passed)
        File(app.filesDir,"native-local-default-persistence.json").writeText(obj("forceStopNotNormalKill" to JsonPrimitive(true),
            "differentActualProcess" to JsonPrimitive(true),"sameActualOwner" to JsonPrimitive(true),"currentScopeMatchesVm" to JsonPrimitive(true),
            "defaultTenPersisted" to JsonPrimitive(true),"exactDraftAndMeasurementsPersisted" to JsonPrimitive(true),
            "fixtureRestored" to JsonPrimitive(true),"restoredAfterOnline" to JsonPrimitive(true),"rawVmTimerAbsent" to JsonPrimitive(true),"originalRoutineQueueUntouched" to JsonPrimitive(true)).toString())
    }

}
