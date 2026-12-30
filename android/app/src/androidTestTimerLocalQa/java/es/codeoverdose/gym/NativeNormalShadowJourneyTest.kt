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
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import androidx.compose.ui.window.isPopupLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.Capture
import es.codeoverdose.gym.domain.elapsedText
import es.codeoverdose.gym.timer.RestState
import es.codeoverdose.gym.ui.RestAnchorTraceSink
import es.codeoverdose.gym.ui.RestAnchorTraceSnapshot
import es.codeoverdose.gym.ui.RestAnchorTraceRect
import es.codeoverdose.gym.ui.RestAnchorTraceFrame
import es.codeoverdose.gym.ui.RestAnchorTraceWindow
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Independent local-only shadow. Ordinary MainActivity/real recomposer,
 * actual platform windows and monotonic clock. No product action injected
 * through a model, semantic PerformAction, Compose test clock or old journey. */
@RunWith(AndroidJUnit4::class)
class NativeNormalShadowJourneyTest {
    @get:Rule val activityRule=ActivityScenarioRule(MainActivity::class.java)
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val automation get()=instrumentation.uiAutomation
    private val app get()=instrumentation.targetContext.applicationContext as GymApplication
    private val device get()=UiDevice.getInstance(instrumentation)
    private val density get()=app.resources.displayMetrics.density
    private val timerPattern=Regex("[0-9]{2,8}:[0-9]{2}")
    private lateinit var uid:String
    private lateinit var capture:String
    private lateinit var routine:String
    private lateinit var scope:OwnerScope
    private lateinit var prepared:JsonObject
    private lateinit var startedDraft:JsonObject
    private lateinit var ownerActivity:MainActivity
    private lateinit var ownerDecor:View
    private lateinit var ownerToken:IBinder
    private var swipes=0
    private var started=false
    private var rowAttemptLow:Long?=null
    private val taps=mutableListOf<JsonObject>()
    private val swipeProofs=mutableListOf<JsonObject>()

    private fun <T> onMain(block:(MainActivity,GymViewModel)->T):T {
        var result:Result<T>?=null
        activityRule.scenario.onActivity{a->result=runCatching{block(a,ViewModelProvider(a)[GymViewModel::class.java])}}
        return checkNotNull(result).getOrThrow()
    }
    private fun shell(command:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use{it.readText()}
    // Fixed-field observation of the original first ROW confirmation.
    // Unknown/unreached remains null; no extra reads, input or polling.
    // Only the actual successful final sample can certify canonical START.
    // Failure still retains bounded complete first/changed/last samples.
    private class StartReadiness(val prepared:JsonObject,val reset:JsonObject,val tapDurationMs:Long) {
        val preparedResetWouldChange=prepared!=reset
        companion object {
            val clauses=listOf(
            "rawPresent","rawOwner","rawCapture","rawExercise","rawSet","rawDuration",
            "rawAccumulated","rawRunning","rawScheduled","rawUnnotified","rawBoot","rawBeforeDue",
            "rawStartAfterTap","sameActivity","sameDecor","sameDecorToken","resumed","sameDecorRoot",
            "decorAttached","decorShown","authCurrent","appOwner","vmOwner","vmGeneration",
            "queueEmpty","sessionScreen","notBusy","notSyncing","rawDraftExact","vmDraftExact",
            "rawDefault","vmDefault","airplaneOn","noNetwork","nativeRawSame","persistedSame",
            "vmTimerSame","innerOwner","innerCapture","innerExercise","innerSet","innerDuration",
            "innerAccumulated","innerRunning","innerScheduled","innerUnnotified","innerBoot","innerBeforeDue",
            "uniqueDecor","noOtherOwnShown","activityFocused","decorFocused","insetsPresent","imeClear",
            "nativeTokenPresent","providerPresent","providerOwned","viewGeometryValid"
            )
        }
        private val state=linkedMapOf<String,Boolean?>()
        private var rawReset:Boolean?=null
        private var vmReset:Boolean?=null
        private var rawPrepared:Boolean?=null
        private var vmPrepared:Boolean?=null
        private data class Observation(val index:Int,val elapsedMs:Long,val ready:Boolean,
            val clauses:Map<String,Boolean?>,val rawReset:Boolean?,val vmReset:Boolean?,val rawPrepared:Boolean?,val vmPrepared:Boolean?) {
            fun sameShape(other:Observation)=ready==other.ready&&clauses==other.clauses&&rawReset==other.rawReset&&vmReset==other.vmReset&&
                rawPrepared==other.rawPrepared&&vmPrepared==other.vmPrepared
            fun encoded()=obj("index" to JsonPrimitive(index),"elapsedMs" to JsonPrimitive(elapsedMs),"ready" to JsonPrimitive(ready),
                "clauses" to JsonObject(clauses.mapValues{(_,v)->v?.let{JsonPrimitive(it)}?:JsonNull}),
                "rawResetExact" to (rawReset?.let{JsonPrimitive(it)}?:JsonNull),"vmResetExact" to (vmReset?.let{JsonPrimitive(it)}?:JsonNull),
                "rawPreparedExact" to (rawPrepared?.let{JsonPrimitive(it)}?:JsonNull),"vmPreparedExact" to (vmPrepared?.let{JsonPrimitive(it)}?:JsonNull))
        }
        private val kept=mutableListOf<Observation>()
        private var last:Observation?=null
        private var count=0
        var timedOut=false
            private set
        fun begin(){state.clear();rawReset=null;vmReset=null;rawPrepared=null;vmPrepared=null}
        fun mark(name:String,value:Boolean):Boolean {state[name]=value;return value}
        fun draft(name:String,value:JsonObject?,expected:JsonObject):Boolean {
            val equal=value==expected
            if(name=="rawDraftExact"){rawReset=value==reset;rawPrepared=value==prepared}
            else{vmReset=value==reset;vmPrepared=value==prepared}
            return mark(name,equal)
        }
        fun complete(remaining:Long,ready:Boolean) {
            val sample=Observation(count++,5000L-remaining,ready,clauses.associateWith{state[it]},rawReset,vmReset,rawPrepared,vmPrepared)
            if(kept.isEmpty() || (kept.size<6 && last?.sameShape(sample)==false))kept+=sample
            last=sample
            timedOut=remaining<0L || (!ready&&remaining==0L)
        }
        fun successReceipt():JsonObject {
            val sample=checkNotNull(last)
            check(sample.ready&&!timedOut&&sample.clauses.values.all{it==true}&&sample.rawReset==true&&sample.vmReset==true&&
                sample.rawPrepared==!preparedResetWouldChange&&sample.vmPrepared==!preparedResetWouldChange)
            return obj("baseline" to str("START_RESET"),"preparedResetWouldChange" to JsonPrimitive(preparedResetWouldChange),
                "rawResetExact" to JsonPrimitive(checkNotNull(sample.rawReset)),"vmResetExact" to JsonPrimitive(checkNotNull(sample.vmReset)),
                "rawPreparedExact" to JsonPrimitive(checkNotNull(sample.rawPrepared)),"vmPreparedExact" to JsonPrimitive(checkNotNull(sample.vmPrepared)),
                "sameRawVmCanonicalReset" to JsonPrimitive(true),"observationIndex" to JsonPrimitive(sample.index),
                "observationCount" to JsonPrimitive(count),"readinessElapsedMs" to JsonPrimitive(sample.elapsedMs))
        }
        fun receipt(trace:JsonObject,physicalRowReturned:Boolean,noPostRowSwipe:Boolean):JsonObject {
            val terminal=checkNotNull(last)
            val reports=if(kept.last().index==terminal.index)kept.toList()else kept+terminal
            return obj("schemaVersion" to JsonPrimitive(2),"scenario" to str("normal-shadow"),
                "producer" to str("NativeNormalShadowJourneyTest"),"stage" to str("first-row-readiness-timeout"),
                "draftBaseline" to str("START_RESET"),
                "deadlineMs" to JsonPrimitive(5000),"pollSleepMs" to JsonPrimitive(50),
                "actualHomeAndRowTapsReturned" to JsonPrimitive(physicalRowReturned),"noPostRowSwipe" to JsonPrimitive(noPostRowSwipe),
                "rowTapDurationMs" to JsonPrimitive(tapDurationMs),"preparedResetWouldChange" to JsonPrimitive(preparedResetWouldChange),
                "observationCount" to JsonPrimitive(count),"omittedObservations" to JsonPrimitive(count-reports.size),
                "observations" to JsonArray(reports.map{it.encoded()}),"existingAnchorTrace" to trace)
        }
    }
    private fun observed(trace:StartReadiness?,name:String,value:Boolean)=trace?.mark(name,value)?:value
    private fun draftMatches(value:JsonObject?,expected:JsonObject,trace:StartReadiness?,name:String)=
        trace?.draft(name,value,expected)?: (value==expected)
    private fun waitReal(timeout:Long=5000,startTrace:StartReadiness?=null,condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+timeout
        while(true){
            startTrace?.begin()
            val ready=condition();val remaining=deadline-SystemClock.elapsedRealtime()
            startTrace?.complete(remaining,ready)
            check(remaining>=0L){"Shadow actual readiness timed out"}
            if(ready)return
            check(remaining>0L){"Shadow actual readiness timed out"}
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
    private fun contained(r:Rect,within:Rect)=r.width()>0 && r.height()>0 && within.contains(r)
    private fun bounds(r:Rect)=JsonArray(listOf(r.left,r.top,r.right,r.bottom).map{JsonPrimitive(it)})
    private fun viewBounds(v:View,trace:StartReadiness?=null):Rect {
        val xy=IntArray(2){Int.MIN_VALUE};v.getLocationOnScreen(xy)
        check(observed(trace,"viewGeometryValid",xy.none{it==Int.MIN_VALUE} && v.width>0 && v.height>0))
        return Rect(xy[0],xy[1],xy[0]+v.width,xy[1]+v.height)
    }
    private fun exactOwner(v:GymViewModel,trace:StartReadiness?=null)=observed(trace,"authCurrent",app.auth.isCurrent(uid,scope.generation)) &&
        observed(trace,"appOwner",app.auth.account?.uid==uid) && observed(trace,"vmOwner",v.state.account?.uid==uid) &&
        observed(trace,"vmGeneration",v.state.ownerGeneration==scope.generation) && observed(trace,"queueEmpty",app.database.pending(uid).isEmpty())
    private fun persistedTimer():RestState?=app.database.local("rest.active")?.let{RestState.parse(json.parseToJsonElement(it).jsonObject)}
    private fun stillRunning(t:RestState,trace:StartReadiness?=null,prefix:String="raw")=
        observed(trace,prefix+"Owner",t.owner==uid) && observed(trace,prefix+"Capture",t.capture==capture) &&
        observed(trace,prefix+"Exercise",t.exercise==0) && observed(trace,prefix+"Set",t.set==0) &&
        observed(trace,prefix+"Duration",t.duration==12L) && observed(trace,prefix+"Accumulated",t.accumulated==0L) &&
        observed(trace,prefix+"Running",t.running) && observed(trace,prefix+"Scheduled",t.scheduled) &&
        observed(trace,prefix+"Unnotified",!t.notified) && observed(trace,prefix+"Boot",t.boot==app.timer.boot()) &&
        observed(trace,prefix+"BeforeDue",SystemClock.elapsedRealtime()<t.startElapsed+t.duration*1000)
    private data class Native(val view:View,val token:IBinder,val rect:Rect,val windowId:Int,val gestures:Insets,val popup:Boolean) {
        fun same(other:Native)=view===other.view && token===other.token && rect==other.rect &&
            windowId==other.windowId && gestures==other.gestures && popup==other.popup
    }
    // Same native Activity and exact phase-specific whole DB/VM draft.
    // Home/initial ROW require pristine prepared; a bound running timer
    // requires the canonical START reset of that one measurement leaf.
    // A known app popup may own focus instead of the Activity; no generic
    // foreign-root or cached provider fallback.
    private fun native(screen:String,expected:RestState?,popup:Boolean=false,draftExpected:JsonObject=if(expected==null)prepared else startedDraft,
        trace:StartReadiness?=null):Native?=onMain{a,v->
        val decor=a.window.decorView
        if(!observed(trace,"sameActivity",a===ownerActivity) || !observed(trace,"sameDecor",decor===ownerDecor) ||
            !observed(trace,"sameDecorToken",decor.windowToken===ownerToken) ||
            !observed(trace,"resumed",a.lifecycle.currentState==Lifecycle.State.RESUMED) ||
            !observed(trace,"sameDecorRoot",decor.rootView===decor) || !observed(trace,"decorAttached",decor.isAttachedToWindow) ||
            !observed(trace,"decorShown",decor.isShown) || !exactOwner(v,trace) ||
            !observed(trace,"sessionScreen",v.editors.screen.value==screen) || !observed(trace,"notBusy",!v.state.busy) ||
            !observed(trace,"notSyncing",!v.state.syncing) ||
            !draftMatches(app.database.draft(uid),draftExpected,trace,"rawDraftExact") ||
            !draftMatches(v.state.draft,draftExpected,trace,"vmDraftExact") ||
            !observed(trace,"rawDefault",app.database.setting(uid,"rest.default.duration")=="12") ||
            !observed(trace,"vmDefault",v.state.restDefaultDuration==12L) ||
            !observed(trace,"airplaneOn",Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==1) ||
            !observed(trace,"noNetwork",app.getSystemService(ConnectivityManager::class.java).activeNetwork==null))return@onMain null
        val raw=app.timer.state()
        if(expected==null){
            if(raw!=null || app.database.local("rest.active")!=null || v.state.rest!=null)return@onMain null
        }else if(!observed(trace,"nativeRawSame",raw==expected) || !observed(trace,"persistedSame",persistedTimer()==expected) ||
            !observed(trace,"vmTimerSame",v.state.rest==expected) || !stillRunning(expected,trace,"inner"))return@onMain null
        val roots=WindowInspector.getGlobalWindowViews()
        if(!observed(trace,"uniqueDecor",roots.count{it===decor}==1))return@onMain null
        val others=roots.filter{it!==decor && it.context.packageName==app.packageName && it.isAttachedToWindow && it.isShown}
        val view=if(popup){
            val p=others.singleOrNull()?:return@onMain null
            val params=p.layoutParams as? WindowManager.LayoutParams?:return@onMain null
            if(!isPopupLayout(p) || p.rootView!==p || p.windowToken==null || p.windowToken===ownerToken ||
                params.type!=WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL ||
                decor.applicationWindowToken==null || params.token!==decor.applicationWindowToken)return@onMain null
            p
        }else{
            if(!observed(trace,"noOtherOwnShown",others.isEmpty()) || !observed(trace,"activityFocused",a.hasWindowFocus()) ||
                !observed(trace,"decorFocused",decor.hasWindowFocus()))return@onMain null
            decor
        }
        val insets=ViewCompat.getRootWindowInsets(decor).also{observed(trace,"insetsPresent",it!=null)}?:return@onMain null
        if(!observed(trace,"imeClear",!insets.isVisible(WindowInsetsCompat.Type.ime())))return@onMain null
        val token=view.windowToken.also{observed(trace,"nativeTokenPresent",it!=null)}?:return@onMain null
        val provider=view.createAccessibilityNodeInfo().also{observed(trace,"providerPresent",it!=null)}?:return@onMain null
        val id=try{if(!observed(trace,"providerOwned",provider.packageName?.toString()==app.packageName))return@onMain null else provider.windowId}finally{provider.recycle()}
        Native(view,token,viewBounds(view,trace),id,insets.getInsets(WindowInsetsCompat.Type.systemGestures()),popup)
    }
    private data class Node(val source:AccessibilityNodeInfo,val path:List<Int>,val rect:Rect,val text:String?,val desc:String?,
        val visible:Boolean,val enabled:Boolean,val clickable:Boolean,val actionClick:Boolean,val editable:Boolean,val scrollable:Boolean,val dismissable:Boolean,
        val longClick:Boolean,val focused:Boolean,val rows:Int?,val columns:Int?) {
        val direct get()=clickable&&actionClick
    }
    private fun readNode(value:AccessibilityNodeInfo,path:List<Int>,retained:AccessibilityNodeInfo=value):Node {
        val rect=Rect();value.getBoundsInScreen(rect)
        val actions=value.actionList.map{it.id}
        return Node(retained,path,rect,value.text?.toString(),value.contentDescription?.toString(),value.isVisibleToUser,value.isEnabled,
            value.isClickable,AccessibilityNodeInfo.ACTION_CLICK in actions,value.isEditable,value.isScrollable,
            value.isDismissable || AccessibilityNodeInfo.ACTION_DISMISS in actions,value.isLongClickable,value.isFocused,
            value.collectionInfo?.rowCount,value.collectionInfo?.columnCount)
    }
    private data class Win(val id:Int,val layer:Int,val type:Int,val active:Boolean,val focused:Boolean,val rect:Rect,val imeVisible:Boolean)
    private class Incomplete:IllegalStateException("Incomplete actual owned shadow tree")
    private class Tree(val native:Native,val root:Rect,val nodes:List<Node>,val windows:List<Win>):java.io.Closeable {
        override fun close(){nodes.forEach{it.source.recycle()}}
        fun own()=windows.single{it.id==native.windowId}
    }
    private fun tree(n:Native):Tree? {
        val root=automation.rootInActiveWindow?:return null
        val nodes=mutableListOf<Node>();val seen=hashSetOf<AccessibilityNodeInfo>()
        var retained=false
        try{
            if(root.packageName?.toString()!=app.packageName || root.windowId!=n.windowId || !root.isVisibleToUser)return null
            // Match the actual fresh native provider, not only a guessed
            // accessibility path or app package name.
            val same=onMain{_,_->
                if(n.view.windowToken!==n.token || !n.view.isAttachedToWindow || !n.view.isShown)false else {
                    val current=n.view.createAccessibilityNodeInfo()
                    try{current!=null && current==root && current.windowId==n.windowId}finally{current?.recycle()}
                }
            }
            if(!same)return null
            val rootRect=Rect();root.getBoundsInScreen(rootRect)
            if(!contained(rootRect,n.rect))return null
            fun walk(value:AccessibilityNodeInfo,path:List<Int>){
                check(path.size<=40 && nodes.size<2048){"Shadow actual tree exceeds bound"}
                if(value.packageName?.toString()!=app.packageName || value.windowId!=n.windowId)throw Incomplete()
                val copy=AccessibilityNodeInfo.obtain(value)
                if(!seen.add(copy)){copy.recycle();throw Incomplete()}
                nodes+=readNode(value,path,copy)
                for(i in 0 until value.childCount){
                    val child=value.getChild(i)?:throw Incomplete()
                    try{
                        val parent=child.parent?:throw Incomplete()
                        try{if(parent!=value)throw Incomplete()}finally{parent.recycle()}
                        walk(child,path+i)
                    }finally{child.recycle()}
                }
            }
            walk(root,emptyList())
            val wins=automation.windows.map{w->try{
                val r=Rect();w.getBoundsInScreen(r)
                val ime=if(w.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD && r.width()>0&&r.height()>0){
                    val k=w.root;try{k?.isVisibleToUser?:true}finally{k?.recycle()}
                }else false
                Win(w.id,w.layer,w.type,w.isActive,w.isFocused,r,ime)
            }finally{w.recycle()}}
            if(wins.size>64 || wins.map{it.id}.distinct().size!=wins.size)return null
            val own=wins.singleOrNull{it.id==n.windowId}?:return null
            if(own.type!=AccessibilityWindowInfo.TYPE_APPLICATION || !(own.active||own.focused) ||
                (!n.popup && !(own.active&&own.focused)) || !contained(rootRect,own.rect) ||
                wins.any{it.imeVisible})return null
            retained=true
            return Tree(n,rootRect,nodes.toList(),wins)
        }catch(_:Incomplete){return null}
        finally{
            root.recycle()
            if(!retained)seen.forEach{it.recycle()}
        }
    }
    private fun sample(screen:String,expected:RestState?,popup:Boolean=false,draftExpected:JsonObject=if(expected==null)prepared else startedDraft):Tree? {
        val a=native(screen,expected,popup,draftExpected)?:return null
        val t=tree(a)?:return null
        val b=native(screen,expected,popup,draftExpected)
        if(b==null || !a.same(b)){t.close();return null}
        return t
    }
    private enum class Button(val literal:String,val screen:String,val list:Boolean,val popup:Boolean=false) {
        HOME("Continuar entrenamiento","home",true), ROW("Ejercicio 1, Serie 1, Control descanso","session",true),
        OPTIONS("Opciones de descanso","session",false), CANCEL("Cancelar descanso","session",false,true);
        fun matches(n:Node)=if(this==ROW)n.desc==literal else n.desc==literal || n.text==literal
    }
    private data class Target(val label:Node,val action:Node,val list:Node?)
    private fun Tree.listNode(allowFit:Boolean=false):Node? {
        val suitable=nodes.filter{it.visible && !it.editable && !it.clickable && !it.actionClick && !it.dismissable &&
            it.rect.width()>=root.width()*.6f && it.rect.height()>=48*density && contained(it.rect,root)}
        val scroll=suitable.filter{it.scrollable};check(scroll.size<=1)
        if(scroll.isNotEmpty())return scroll.single()
        if(!allowFit)return null
        val fits=suitable.filter{!it.scrollable && it.rows==-1 && it.columns==1};check(fits.size<=1)
        return fits.singleOrNull()
    }
    private fun Tree.literal(button:Button):Node? {
        val matches=nodes.filter{it.visible && it.enabled && button.matches(it)}
        check(matches.size<=1){"Ambiguous actual shadow literal"}
        return matches.singleOrNull()
    }
    private fun Tree.resolve(button:Button):Target? {
        val label=literal(button)?:return null
        fun actionable(v:Node)=v.visible&&v.enabled&&v.direct&&!v.editable&&!v.scrollable&&!v.dismissable&&!v.longClick
        val action=if(actionable(label))label else {
            if(label.clickable||label.actionClick||label.editable||label.scrollable||label.dismissable||label.longClick||label.focused||label.path.isEmpty())return null
            val parent=nodes.singleOrNull{it.path==label.path.dropLast(1)}?:return null
            if(!actionable(parent) || !contained(label.rect,parent.rect))return null
            parent
        }
        if(!contained(action.rect,root) || !contained(label.rect,action.rect) ||
            action.rect.width()/density<48f || action.rect.height()/density<48f)return null
        if(nodes.any{it.path.size>action.path.size && it.path.take(action.path.size)==action.path && it.visible &&
            (it.dismissable || it.enabled && (it.clickable || it.actionClick || it.editable || it.scrollable))})return null
        val list=if(button.list)listNode(button==Button.HOME)?:return null else null
        if(list!=null && (!contained(action.rect,list.rect) || !contained(label.rect,list.rect) ||
            action.path.size<=list.path.size || action.path.take(list.path.size)!=list.path))return null
        if(button==Button.ROW){
            val margin=kotlin.math.ceil(4*density.toDouble()).toInt();val r=checkNotNull(list).rect
            if(action.rect.top<r.top+margin || action.rect.bottom>r.bottom-margin)return null
        }
        val own=own()
        if(!contained(action.rect,own.rect) || windows.any{it.id!=own.id && it.layer>own.layer && Rect.intersects(it.rect,action.rect)} ||
            nodes.any{it.visible && it.dismissable && action.path.take(it.path.size)!=it.path &&
                Rect.intersects(it.rect,action.rect)})return null
        return Target(label,action,list)
    }
    private fun sameNode(a:Node?,b:Node?)=if(a==null||b==null)a==null&&b==null else
        a.source==b.source && a.path==b.path && a.rect==b.rect && a.visible==b.visible && a.enabled==b.enabled &&
            a.clickable==b.clickable && a.actionClick==b.actionClick && a.editable==b.editable && a.scrollable==b.scrollable && a.dismissable==b.dismissable &&
            a.longClick==b.longClick && a.focused==b.focused && a.rows==b.rows && a.columns==b.columns
    private fun sameTree(a:Tree,b:Tree)=a.native.same(b.native) && a.root==b.root && a.own()==b.own() &&
        sameNode(a.nodes.first(),b.nodes.first())
    private fun samePayload(a:Node,b:Node)=a.text==b.text&&a.desc==b.desc
    private fun sameTarget(a:Target,b:Target)=sameNode(a.label,b.label)&&sameNode(a.action,b.action)&&sameNode(a.list,b.list)&&
        samePayload(a.label,b.label)&&samePayload(a.action,b.action)
    // Final targeted actual root/list/literal/action proof only. Reacquire
    // reciprocal provider paths and refresh the actual endpoints; unrelated
    // dynamic siblings do not enter the key. Never act on partial proof.
    private fun refreshTarget(t:Tree,target:Target,button:Button,expected:RestState?):Boolean {
        val root=automation.rootInActiveWindow?:return false
        try{
            fun owned(n:AccessibilityNodeInfo)=n.windowId==t.native.windowId&&n.packageName?.toString()==app.packageName
            if(!owned(root)||!root.refresh()||!owned(root)||!sameNode(t.nodes.first(),readNode(root,emptyList())))return false
            val provider=onMain{_,_->
                if(t.native.view.windowToken!==t.native.token||!t.native.view.isAttachedToWindow||!t.native.view.isShown)false
                else{val current=t.native.view.createAccessibilityNodeInfo()
                    try{current!=null&&owned(current)&&current==root}finally{current?.recycle()}}
            }
            if(!provider)return false
            fun endpoint(old:Node,exactPayload:Boolean):Boolean {
                var current=AccessibilityNodeInfo.obtain(root)
                try{
                    for(index in old.path){
                        if(index !in 0 until current.childCount)return false
                        val child=current.getChild(index)?:return false
                        var adopted=false
                        try{
                            if(!owned(child))return false
                            val parent=child.parent?:return false
                            try{if(parent!=current||!owned(parent))return false}finally{parent.recycle()}
                            if(!child.refresh()||!owned(child))return false
                            val refreshedParent=child.parent?:return false
                            try{if(refreshedParent!=current||!owned(refreshedParent))return false}finally{refreshedParent.recycle()}
                            current.recycle();current=child;adopted=true
                        }finally{if(!adopted)child.recycle()}
                    }
                    val live=readNode(current,old.path)
                    return sameNode(old,live)&&(!exactPayload||samePayload(old,live))
                }finally{current.recycle()}
            }
            return (target.list==null||endpoint(target.list,false))&&endpoint(target.label,true)&&
                (target.label.source==target.action.source||endpoint(target.action,true))&&
                native(button.screen,expected,button.popup)?.same(t.native)==true
        }finally{root.recycle()}
    }
    private data class Lane(val x:Int,val upper:Int,val lower:Int){val rect get()=Rect(x-1,upper,x+2,lower+1)}
    private fun safeRegion(t:Tree,list:Node):Rect {
        val m=kotlin.math.ceil(24*density.toDouble()).toInt();val n=t.native;val g=n.gestures
        return Rect(maxOf(list.rect.left+m,t.root.left+m,n.rect.left+g.left+m),
            maxOf(list.rect.top+m,t.root.top+m,n.rect.top+g.top+m),
            minOf(list.rect.right-m,t.root.right-m,n.rect.right-g.right-m),
            minOf(list.rect.bottom-m,t.root.bottom-m,n.rect.bottom-g.bottom-m))
    }
    private fun laneSafe(t:Tree,list:Node,lane:Lane):Boolean {
        val own=t.own()
        return list.scrollable && lane.lower-lane.upper>=kotlin.math.ceil(96*density.toDouble()).toInt() &&
            contained(lane.rect,safeRegion(t,list)) && contained(lane.rect,list.rect) && contained(lane.rect,own.rect) &&
            t.nodes.none{it.visible&&it.enabled&&(it.clickable||it.actionClick||it.editable)&&
                (it.rect.contains(lane.x,lane.upper)||it.rect.contains(lane.x,lane.lower))} &&
            t.windows.none{it.id!=own.id&&it.layer>own.layer&&Rect.intersects(it.rect,lane.rect)} &&
            t.nodes.none{it.visible&&it.dismissable&&Rect.intersects(it.rect,lane.rect)}
    }
    private fun chooseLane(t:Tree,list:Node):Lane? {
        val r=safeRegion(t,list);if(r.isEmpty)return null
        for(x in listOf(50,42,58,34,66,26,74,18,82))for(top in listOf(25,30,20,35))for(bottom in listOf(75,70,80,65)){
            val lane=Lane(r.left+r.width()*x/100,r.top+r.height()*top/100,r.top+r.height()*bottom/100)
            if(laneSafe(t,list,lane))return lane
        }
        return null
    }
    private fun edgeAction(t:Tree,label:Node):Node? {
        if(label.direct&&!label.editable&&!label.scrollable&&!label.dismissable&&!label.longClick)return label
        if(label.clickable||label.actionClick||label.editable||label.scrollable||label.dismissable||label.longClick||label.focused||label.path.isEmpty())return null
        return t.nodes.singleOrNull{it.path==label.path.dropLast(1)&&it.visible&&it.enabled&&it.direct&&
            !it.editable&&!it.scrollable&&!it.dismissable&&!it.longClick}
    }
    private fun direction(t:Tree,list:Node):Boolean? {
        val label=t.literal(Button.ROW)?:return true
        val r=edgeAction(t,label)?.rect?:return null
        val margin=kotlin.math.ceil(4*density.toDouble()).toInt()
        return when{
            r.top<list.rect.top+margin && r.bottom>list.rect.top && r.bottom<=list.rect.bottom->false
            r.bottom>list.rect.bottom-margin && r.top<list.rect.bottom && r.top>=list.rect.top->true
            else->null
        }
    }
    private data class Tap(val low:Long,val high:Long,val action:Rect,val list:Rect?,val native:Native)
    private fun tap(button:Button,expected:RestState?,before:((Target)->Unit)?=null):Tap {
        val searchStart=SystemClock.elapsedRealtime();val deadline=searchStart+5000L
        repeat(7){slot->
            val first=sample(button.screen,expected,button.popup)
            if(first!=null)first.use{a->
                val target=a.resolve(button)
                val observedAt=SystemClock.elapsedRealtime()
                if(target!=null){
                    check(deadline-SystemClock.elapsedRealtime()>=200L);SystemClock.sleep(200)
                }
                val second=sample(button.screen,expected,button.popup)
                if(second!=null)second.use{b->
                    if(sameTree(a,b)){
                        val current=b.resolve(button)
                        val secondAt=SystemClock.elapsedRealtime()
                        if(target!=null && current!=null && secondAt-observedAt>=200L && sameTarget(target,current) &&
                            refreshTarget(b,current,button,expected)){
                            val refreshedAt=SystemClock.elapsedRealtime();check(refreshedAt<deadline)
                            val stable=secondAt-observedAt
                            before?.invoke(current)
                            val low=SystemClock.elapsedRealtime();check(low<deadline)
                            if(button==Button.ROW){started=true;rowAttemptLow=low}
                            check(device.click(current.action.rect.centerX(),current.action.rect.centerY()))
                            val high=SystemClock.elapsedRealtime()
                            check(high<=deadline)
                            taps+=obj("kind" to str(button.name),"lowElapsedMs" to JsonPrimitive(low),"highElapsedMs" to JsonPrimitive(high),
                                "actualPhysicalTap" to JsonPrimitive(true),"sameFreshSource" to JsonPrimitive(true),
                                "freshGapMs" to JsonPrimitive(stable),"nativePopup" to JsonPrimitive(button.popup),
                                "targetRefreshedReciprocal" to JsonPrimitive(true),"searchStartMs" to JsonPrimitive(searchStart),
                                "searchDeadlineMs" to JsonPrimitive(deadline),"slot" to JsonPrimitive(slot),
                                "firstFreshMs" to JsonPrimitive(observedAt),"secondFreshMs" to JsonPrimitive(secondAt),
                                "targetRefreshMs" to JsonPrimitive(refreshedAt),"labelBounds" to bounds(current.label.rect),"actionBounds" to bounds(current.action.rect),
                                "rootBounds" to bounds(b.root),"listBounds" to (current.list?.rect?.let(::bounds)?:JsonNull))
                            return Tap(low,high,Rect(current.action.rect),current.list?.rect?.let{Rect(it)},b.native)
                        }
                        if(button==Button.ROW && target==null && current==null && !started && swipes<3){
                            val la=a.listNode();val lb=b.listNode()
                            if(la!=null && lb!=null && sameNode(la,lb)){
                                val labelA=a.literal(Button.ROW);val labelB=b.literal(Button.ROW)
                                val edgeA=labelA?.let{edgeAction(a,it)};val edgeB=labelB?.let{edgeAction(b,it)}
                                val exactEdge=sameNode(labelA,labelB)&&sameNode(edgeA,edgeB)&&(labelA==null||edgeA!=null)
                                val forward=direction(a,la)
                                val lane=chooseLane(a,la)
                                if(exactEdge&&forward!=null && direction(b,lb)==forward && lane!=null && laneSafe(b,lb,lane) &&
                                    native(button.screen,expected)?.same(b.native)==true && deadline-SystemClock.elapsedRealtime()>=1740L){
                                    val from=if(forward)lane.lower else lane.upper;val to=if(forward)lane.upper else lane.lower
                                    check(!started)
                                    val low=SystemClock.elapsedRealtime();check(deadline-low>=1740L)
                                    check(device.swipe(lane.x,from,lane.x,to,24));val high=SystemClock.elapsedRealtime();swipes++
                                    check(deadline-SystemClock.elapsedRealtime()>=300L);SystemClock.sleep(300)
                                    val settled=SystemClock.elapsedRealtime();check(settled<=deadline)
                                    swipeProofs+=obj("lowElapsedMs" to JsonPrimitive(low),"highElapsedMs" to JsonPrimitive(high),
                                        "settledMs" to JsonPrimitive(settled),"slot" to JsonPrimitive(slot),
                                        "searchStartMs" to JsonPrimitive(searchStart),"searchDeadlineMs" to JsonPrimitive(deadline),
                                        "x" to JsonPrimitive(lane.x),"fromY" to JsonPrimitive(from),"toY" to JsonPrimitive(to),
                                        "steps" to JsonPrimitive(24),"pathBounds" to bounds(lane.rect),"listBounds" to bounds(lb.rect),
                                        "safeBounds" to bounds(safeRegion(b,lb)),"sameFreshListSource" to JsonPrimitive(true))
                                }
                            }
                        }
                    }
                }
            }
            val left=deadline-SystemClock.elapsedRealtime();if(left>0)SystemClock.sleep(minOf(100L,left))
        }
        error("Actual shadow control not ready within bound")
    }
    private fun parseTime(value:String):Long {
        check(timerPattern.matches(value));val p=value.split(":");return p[0].toLong()*60+p[1].toLong().also{check(it in 0..59)}
    }
    private data class UiTimer(val remaining:Long,val rowRemaining:Long?,val measured:Long,val status:String,
        val pinBounds:Rect,val rowBounds:Rect?,val listBounds:Rect)
    private class TimerNotYetVisible:IllegalStateException("Actual shadow timer target not yet visible")
    // Only the two original bounded pin/anchor readiness loops may await an
    // absent target. Ambiguous/malformed targets, ticking and screenshot
    // samples continue to fail closed.
    private fun readyTimer(t:Tree,requireRow:Boolean=true):UiTimer?=try{readTimer(t,requireRow)}catch(_:TimerNotYetVisible){null}
    private fun readTimer(t:Tree,requireRow:Boolean=true):UiTimer {
        val list=(t.listNode()?:throw TimerNotYetVisible()).rect
        val own=t.own()
        fun above(n:Node)=n.visible&&contained(n.rect,t.root)&&contained(n.rect,own.rect)&&
            n.rect.bottom<=list.top&&n.rect.top<list.top&&
            t.windows.none{it.id!=own.id&&it.layer>own.layer&&Rect.intersects(it.rect,n.rect)}&&
            t.nodes.none{it.visible&&it.dismissable&&n.path.take(it.path.size)!=it.path&&Rect.intersects(it.rect,n.rect)}
        val pins=t.nodes.filter{above(it)&&it.text?.let(timerPattern::matches)==true}.distinctBy{it.rect.flattenToString() to it.text}
        check(pins.size<=1)
        val pin=pins.singleOrNull()?:throw TimerNotYetVisible()
        val measure=Regex("Medido: ([0-9]{2,8}:[0-9]{2}) · Ej\\. 1, serie 1")
        val measured=t.nodes.filter{above(it)&&it.text?.let(measure::matches)==true}.distinctBy{it.rect.flattenToString() to it.text}
        check(measured.size<=1 && t.nodes.none{above(it)&&it.text?.startsWith("Medido:")==true&&!measure.matches(checkNotNull(it.text))})
        val measuredNode=measured.singleOrNull()?:throw TimerNotYetVisible()
        val elapsed=parseTime(checkNotNull(measure.matchEntire(checkNotNull(measuredNode.text))).groupValues[1])
        val statuses=t.nodes.filter{above(it)&&it.text in setOf("Descanso en curso","Descanso en pausa","Descanso cumplido")}.mapNotNull{it.text}.distinct()
        if(statuses.isEmpty())throw TimerNotYetVisible()
        check(statuses.singleOrNull()=="Descanso en curso")
        var row:Long?=null;var rowBounds:Rect?=null
        if(requireRow){
            if(t.literal(Button.ROW)==null)throw TimerNotYetVisible()
            val control=checkNotNull(t.resolve(Button.ROW)).action
            val texts=t.nodes.filter{it.visible&&it.path.take(control.path.size)==control.path&&contained(it.rect,control.rect)}.mapNotNull{it.text}
            val values=texts.flatMap{v->timerPattern.findAll(v).map{it.value}.toList()}.distinct()
            check(values.size<=1)
            if(texts.none{it.contains("Restante")}||values.isEmpty())throw TimerNotYetVisible()
            row=parseTime(values.single());rowBounds=Rect(control.rect)
        }
        return UiTimer(parseTime(checkNotNull(pin.text)),row,elapsed,statuses.single(),Rect(pin.rect),rowBounds,Rect(list))
    }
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

    private fun screenshot(expected:RestState,file:File):JsonObject{
        val frameStart=SystemClock.elapsedRealtime();val deadline=frameStart+5000L
        fun left()=(deadline-SystemClock.elapsedRealtime()).also{check(it>0)}
        check(native("session",expected)!=null)
        val observer=onMain{a,_->check(a.window.decorView===ownerDecor&&ownerDecor.isHardwareAccelerated);ownerDecor.viewTreeObserver.also{check(it.isAlive)}}
        val latch=CountDownLatch(1);val frame=Runnable{latch.countDown()}
        try{
            onMain{a,_->check(a.window.decorView===ownerDecor&&observer.isAlive);observer.registerFrameCommitCallback(frame);ownerDecor.postInvalidateOnAnimation()}
            check(latch.await(left(),TimeUnit.MILLISECONDS))
        }finally{onMain{_,_->if(observer.isAlive)observer.unregisterFrameCommitCallback(frame)}}
        val temporary=File(file.parentFile,".shadow-running-frame.tmp")
        check(!file.exists()&&!temporary.exists())
        try{
            val pre=checkNotNull(sample("session",expected))
            pre.use{a->
                val first=readTimer(a);check(first.remaining>0&&checkNotNull(first.rowRemaining)>0);left()
                val low=SystemClock.elapsedRealtime()
                check(device.takeScreenshot(temporary)&&temporary.length()>0)
                val post=checkNotNull(sample("session",expected))
                post.use{b->
                    val second=readTimer(b);check(second.remaining>0&&checkNotNull(second.rowRemaining)>0&&sameTree(a,b));left()
                    val high=SystemClock.elapsedRealtime()
                    check(temporary.renameTo(file))
                    return obj("sameBoundRootWindow" to JsonPrimitive(true),"pinRowMeasuredVisible" to JsonPrimitive(true),
                        "committedFrame" to JsonPrimitive(true),"frameStartMs" to JsonPrimitive(frameStart),"frameDeadlineMs" to JsonPrimitive(deadline),
                        "beforeElapsedMs" to JsonPrimitive(low),"afterElapsedMs" to JsonPrimitive(high))
                }
            }
        }finally{if(temporary.exists())temporary.delete()}
    }
    private fun popupGone(popup:Native,main:Tree):Boolean {
        if(!popup.popup||main.native.popup||main.native.view!==ownerDecor||main.windows.any{it.id==popup.windowId})return false
        return onMain{a,_->
            val globals=WindowInspector.getGlobalWindowViews()
            a===ownerActivity&&a.window.decorView===ownerDecor&&ownerDecor.windowToken===ownerToken&&
                globals.count{it===ownerDecor}==1&&globals.none{it===popup.view||it.windowToken===popup.token}&&
                !popup.view.isAttachedToWindow&&!popup.view.isShown&&popup.view.windowToken!==popup.token&&
                globals.none{it!==ownerDecor&&it.context.packageName==app.packageName&&isPopupLayout(it)}
        }
    }

    @Test fun verifyTimerNormalProbe(){
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA &&
            InstrumentationRegistry.getArguments().getString("gymLocalTimerScenario")=="normal-shadow" &&
            androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName,0))==5L)
        val f=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
        uid=f.getValue("uid").jsonPrimitive.content;routine=f.getValue("routine").jsonPrimitive.content
        val original=f.getValue("capture").jsonPrimitive.content
        scope=app.auth.scope()
        check(scope.uid==uid && app.auth.account?.email==f["email"].contentOrNull() &&
            f["email"].contentOrNull()?.matches(Regex("gym-android-pilot-[a-f0-9]{32}@example\\.invalid"))==true)
        val preparedFile=File(app.filesDir,"native-live-qa-timer-prepared.json");val preparedBytes=preparedFile.readBytes()
        val p=json.parseToJsonElement(preparedFile.readText()).jsonObject
        capture=p.getValue("captureId").jsonPrimitive.content;java.util.UUID.fromString(capture)
        val originalHash=p.getValue("originalHash").jsonPrimitive.content
        val originalFile=File(app.filesDir,"native-live-qa-expected.json");val originalBytes=originalFile.readBytes()
        val layoutFile=File(app.filesDir,"native-live-qa-timer-multi.json");val layoutBytes=layoutFile.readBytes()
        val reportFile=File(app.filesDir,"native-live-qa-timer-normal-probe.json")
        val shadowFile=File(app.filesDir,"native-local-normal-shadow.json")
        val readinessFile=File(app.filesDir,"native-local-normal-shadow-start-failure.json")
        val running=File(app.filesDir,"native-live-qa-timer-normal-probe-running.png")
        check(!reportFile.exists()&&!shadowFile.exists()&&!running.exists()&&!readinessFile.exists())
        var report=json.parseToJsonElement(layoutFile.readText()).jsonObject
        check(report["stage"]==str("layout-verified")&&report["longActiveRowTextFit"]==JsonPrimitive(true)&&
            report["activeRowCounterWidthStable"]==JsonPrimitive(true)&&report["preparatoryTimerCancelled"]==JsonPrimitive(true)&&
            report["testProcess"]==p["layoutProcess"]&&android.os.Process.myPid()!=p.getValue("layoutProcess").jsonPrimitive.int)
        check(capture!=original&&p["restoreDefault"]==str("60")&&p["restoreLast"]==str("60")&&
            json.parseToJsonElement(originalFile.readText()).jsonObject["fieldsHash"]==str(originalHash))
        prepared=checkNotNull(app.database.draft(uid))
        val preparedSerialized=prepared.toString();val preparedHash=p.getValue("draftHash").jsonPrimitive.content
        val default=app.database.setting(uid,"rest.default.duration");val legacy=app.database.setting(uid,"rest.duration")
        check(hash(prepared)==preparedHash&&prepared["captureId"]==str(capture)&&prepared["userId"]==str(uid)&&
            prepared["routineId"]==str(routine)&&prepared["submitted"]==JsonPrimitive(false)&&default=="12"&&
            legacy.toLongOrNull()?.let{it in 1L..86400L}==true&&app.timer.state()==null&&app.database.local("rest.active")==null)
        val rows=prepared.getValue("exercises").jsonArray.single().jsonObject.getValue("sets").jsonArray
        check(rows.size==3&&rows.map{it.jsonObject["weight"]}==listOf(str("12"),str("13"),str("14"))&&
            rows.map{it.jsonObject["reps"]}==listOf(str("8"),str("9"),str("10")))
        // The real RestTimer START resets the active measurement to 00:00.
        // Derive its immutable exact whole-draft expectation once, without
        // changing the stored prepared bytes or any product state.
        startedDraft=Capture.editSet(prepared,0,0,"rest","00:00")
        fun confirmed()=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        fun routineHashes()=app.repository.routines(uid,false).associate{it.id to hash(encodeFields(it.fields))}
        val frozenRoutines=routineHashes()
        fun frozen(){
            check(app.auth.scope()==scope&&confirmed()==mapOf(original to originalHash)&&routineHashes()==frozenRoutines&&
                frozenRoutines.keys==setOf(routine)&&app.database.pending(uid).isEmpty()&&
                originalFile.readBytes().contentEquals(originalBytes)&&preparedFile.readBytes().contentEquals(preparedBytes)&&
                layoutFile.readBytes().contentEquals(layoutBytes)&&app.database.local("language")=="es"&&app.database.local("theme")=="dark")
        }
        fun exactLeaf(d:JsonObject?):Long? {
            if(d==null)return null
            val v=d.getValue("exercises").jsonArray.single().jsonObject.getValue("sets").jsonArray[0].jsonObject["rest"]?.contentOrNull()?:return null
            val seconds=runCatching{parseTime(v)}.getOrNull()?:return null
            return seconds.takeIf{elapsedText(it)==v&&d==Capture.editSet(startedDraft,0,0,"rest",v)}
        }
        fun knownDraft(d:JsonObject?)=d==prepared||runCatching{exactLeaf(d)!=null}.getOrDefault(false)
        fun record(stage:String,vararg entries:Pair<String,JsonElement>){report=report.with("stage" to str(stage),*entries);reportFile.writeText(report.toString())}
        fun noRestNotes()=app.getSystemService(NotificationManager::class.java).activeNotifications.none{
            it.packageName==app.packageName&&it.id in setOf(41,42)}
        frozen()
        check(noRestNotes()&&onMain{a,_->a.resources.configuration.screenWidthDp==411&&kotlin.math.abs(a.resources.configuration.fontScale-1f)<.001f})
        waitReal{
            onMain{a,_->
                val d=a.window.decorView;val token=d.windowToken
                if(token==null||!d.isAttachedToWindow||!d.isShown||a.lifecycle.currentState!=Lifecycle.State.RESUMED)false
                else{ownerActivity=a;ownerDecor=d;ownerToken=token;true}
            }
        }
        val manager=app.getSystemService(ConnectivityManager::class.java)
        check(Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==0&&
            manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true)
        val initialFlags=automation.serviceInfo.flags
        val sink=app as RestAnchorTraceSink
        var traceArmed=false
        var failure:Throwable?=null;var cleanupError:Throwable?=null
        var passed=false;var restored=false;var flagsRestored=false;var online=false
        var one:RestState?=null;var startSwipeCount:Int?=null
        var cancelProof:JsonObject?=null;var anchorProof:JsonObject?=null
        var frameProof:JsonObject?=null
        var startTrace:StartReadiness?=null
        var startProof:JsonObject?=null
        val samples=mutableListOf<JsonElement>()
        fun verifyRestored(){
            waitReal{onMain{_,v->exactOwner(v)&&!v.state.busy&&!v.state.syncing&&v.state.rest==null&&
                v.state.draft?.toString()==preparedSerialized&&v.state.restDefaultDuration==default.toLongOrNull()}}
            synchronized(app.timer){app.auth.withScope(scope){
                frozen()
                check(app.timer.state()==null&&app.database.local("rest.active")==null&&
                    app.database.draft(uid)?.toString()==preparedSerialized&&hash(checkNotNull(app.database.draft(uid)))==preparedHash&&
                    app.database.setting(uid,"rest.default.duration")==default&&app.database.setting(uid,"rest.duration")==legacy&&noRestNotes())
            }}
        }
        fun restore(){
            // Failure fallback is not a physical Cancel proof. It can touch
            // only the exact disposable prepared capture and the timer that
            // actually followed this one shadow row attempt.
            offline(true)
            synchronized(app.timer){app.auth.withScope(scope){
                frozen();check(knownDraft(app.database.draft(uid)))
                app.timer.state()?.let{t->
                    check(failure!=null&&started&&rowAttemptLow?.let{t.startElapsed>=it}==true&&t.owner==uid&&
                        t.capture==capture&&t.exercise==0&&t.set==0&&t.duration==12L&&(one==null||one!!.generation==t.generation))
                    app.timer.cancel(uid)
                }
                check(app.timer.state()==null&&app.database.local("rest.active")==null&&knownDraft(app.database.draft(uid)))
            }}
            waitReal{onMain{_,v->exactOwner(v)&&!v.state.busy&&!v.state.syncing&&v.state.rest==null&&knownDraft(v.state.draft)}}
            synchronized(app.timer){app.auth.withScope(scope){
                check(app.timer.state()==null&&app.database.local("rest.active")==null)
                app.database.atomic{
                    frozen();check(knownDraft(app.database.draft(uid)))
                    if(app.database.draft(uid)?.toString()!=preparedSerialized)app.database.saveDraft(uid,prepared)
                    if(app.database.setting(uid,"rest.default.duration")!=default)app.database.setting(uid,"rest.default.duration",default,true)
                    if(app.database.setting(uid,"rest.duration")!=legacy)app.database.setting(uid,"rest.duration",legacy,true)
                }
            }}
            verifyRestored()
        }
         try{
            val info=automation.serviceInfo
            info.flags=initialFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            automation.serviceInfo=info
            check(automation.serviceInfo.flags==info.flags)
            record("real-display-preflight","screenWidthDp" to JsonPrimitive(411),"fontScale" to JsonPrimitive(1),
                "realTestProcess" to JsonPrimitive(android.os.Process.myPid()),"normalDiagnostic" to JsonPrimitive(true),
                "ordinaryRecomposerVenue" to JsonPrimitive(true),"samePreparedCapture" to JsonPrimitive(true))
            offline(true)
            waitReal{native("home",null)!=null}
            tap(Button.HOME,null)
            waitReal{native("session",null)!=null}
            record("shadow-home-resumed","homeResumePhysicalTap" to JsonPrimitive(true))
            val firstTap=tap(Button.ROW,null){_->sink.beginRestAnchorTrace();traceArmed=true;startSwipeCount=swipes}
            val readiness=StartReadiness(prepared,startedDraft,firstTap.high-firstTap.low)
            startTrace=readiness
            waitReal(startTrace=readiness){
                val raw=app.timer.state()
                readiness.mark("rawPresent",raw!=null)
                if(raw==null||!stillRunning(raw,readiness)||!observed(readiness,"rawStartAfterTap",raw.startElapsed>=firstTap.low)||
                    native("session",raw,trace=readiness)==null)false
                else{one=raw;true}
            }
            val timer=checkNotNull(one);val confirmedAt=SystemClock.elapsedRealtime()
            check(timer.startElapsed in firstTap.low..confirmedAt&&timer.generation.isNotBlank())
            startProof=readiness.successReceipt()
            waitReal(1000){
                val t=sample("session",timer)
                t?.use{(readyTimer(it,false)?.remaining?:0)>0&&it.nodes.none{n->n.visible&&(n.text=="Guardar e iniciar"||n.text=="Duración, segundos")}}==true
            }
            val pinSeen=SystemClock.elapsedRealtime()
            check(pinSeen-confirmedAt in 0L..1000L&&native("session",timer)!=null)
            record("direct-pin-verified","directStartPins" to JsonArray(listOf(obj("set" to JsonPrimitive(1),"duration" to JsonPrimitive(12),
                "startToPinMs" to JsonPrimitive(pinSeen-timer.startElapsed),"afterRawVmToPinMs" to JsonPrimitive(pinSeen-confirmedAt),"sameGeneration" to JsonPrimitive(true)))))
            val preRow=firstTap.action;val preList=checkNotNull(firstTap.list);val anchorStarted=SystemClock.elapsedRealtime()
            waitReal{
                val t=sample("session",timer)?:return@waitReal false
                t.use{
                    val target=it.resolve(Button.ROW)?:return@use false
                    val list=checkNotNull(target.list).rect;val row=target.action.rect
                    val delta=list.top-preList.top
                    val ordinaryBottom=preRow.top+delta+row.height()
                    val margin=kotlin.math.ceil(4*density.toDouble()).toInt()
                    val minimal=if(ordinaryBottom>list.bottom)ordinaryBottom-list.bottom+margin else 0
                    val correction=preRow.top+delta-row.top
                    val sameList=delta>0&&preList.left==list.left&&preList.right==list.right&&preList.bottom==list.bottom&&preList.height()-list.height()==delta
                    val full=contained(row,list)&&contained(target.label.rect,row)&&row.top>=list.top+margin&&row.bottom<=list.bottom-margin&&
                        row.width()/density>=48f&&row.height()/density>=48f
                    val shift=kotlin.math.abs(correction-minimal)<=2
                    if(!sameList||!full||!shift||readyTimer(it)?.rowRemaining==null||swipes!=startSwipeCount)false
                    else{
                        anchorProof=obj("beforeRow" to bounds(preRow),"beforeList" to bounds(preList),"afterRow" to bounds(row),"afterList" to bounds(list),
                            "pinDisplacementPx" to JsonPrimitive(delta),"minimalCorrectionPx" to JsonPrimitive(minimal),"observedCorrectionPx" to JsonPrimitive(correction),
                            "sameOwnedGeneration" to JsonPrimitive(true),"sameListGeometry" to JsonPrimitive(true),"actualFullRow" to JsonPrimitive(true),
                            "minimalShiftMatches" to JsonPrimitive(true),"withoutTestSwipe" to JsonPrimitive(true),"elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-anchorStarted))
                        true
                    }
                }
            }
            val trace=sink.endRestAnchorTrace();traceArmed=false
            check(trace.events.isNotEmpty()&&trace.events.size<=32&&trace.omitted==0)
            record("start-anchor-verified","anchorAfterStart" to checkNotNull(anchorProof),"noPostStartTestSwipe" to JsonPrimitive(true),
                "restAnchorTrace" to anchorTraceJson(trace))
            var previous:Long?=null;var previousSample=0L;var lastChange=SystemClock.elapsedRealtime()
            val distinct=mutableSetOf<Long>();val deadline=SystemClock.elapsedRealtime()+8000L
            while(distinct.size<5){
                check(SystemClock.elapsedRealtime()<deadline)
                val low=SystemClock.elapsedRealtime()
                val tree=sample("session",timer)
                if(tree==null){SystemClock.sleep(50);continue}
                val observed=tree.use{readTimer(it)}
                val high=SystemClock.elapsedRealtime();check(high<=deadline)
                val shown=observed.remaining;val row=checkNotNull(observed.rowRemaining)
                val min=((timer.duration*1000-(high-timer.startElapsed)).coerceAtLeast(0)+999)/1000
                val max=((timer.duration*1000-(low-timer.startElapsed)).coerceAtLeast(0)+999)/1000
                val raw=app.timer.state();val rawLow=SystemClock.elapsedRealtime()
                check(raw==timer&&persistedTimer()==timer)
                val rawRemaining=app.timer.sample(timer).remainingSeconds;val rawHigh=SystemClock.elapsedRealtime()
                check(native("session",timer)!=null&&shown>0&&shown in (min-1).coerceAtLeast(0)..(max+1)&&kotlin.math.abs(shown-row)<=1)
                val measuredMin=((low-timer.startElapsed).coerceAtLeast(0)/1000-1).coerceAtLeast(0)
                val measuredMax=(high-timer.startElapsed).coerceAtLeast(0)/1000+1
                check(observed.measured in measuredMin..measuredMax&&observed.status=="Descanso en curso")
                if(previous!=null){
                    check(high-previousSample<=1500&&previous!!-shown in 0..1)
                    if(shown!=previous)lastChange=high else check(high-lastChange<=1500)
                }
                check(swipes==startSwipeCount&&samples.size<64)
                samples+=obj("sampleElapsedMs" to JsonPrimitive(high-timer.startElapsed),"visibleRemaining" to JsonPrimitive(shown),
                    "visibleActiveRowRemaining" to JsonPrimitive(row),"visibleMeasured" to JsonPrimitive(observed.measured),
                    "expectedMin" to JsonPrimitive(min),"expectedMax" to JsonPrimitive(max),"lowElapsedMs" to JsonPrimitive(low),"highElapsedMs" to JsonPrimitive(high),
                    "startElapsedMs" to JsonPrimitive(timer.startElapsed),"durationSeconds" to JsonPrimitive(timer.duration),"accumulatedMs" to JsonPrimitive(timer.accumulated),
                    "rawGenerationMatches" to JsonPrimitive(true),"rawOwnerCaptureMatches" to JsonPrimitive(true),"vmGenerationMatches" to JsonPrimitive(true),
                    "rawRemainingSeconds" to JsonPrimitive(rawRemaining),"rawSampleLow" to JsonPrimitive(rawLow),"rawSampleHigh" to JsonPrimitive(rawHigh),
                    "rawStartElapsedMs" to JsonPrimitive(timer.startElapsed),"rawAccumulatedMs" to JsonPrimitive(timer.accumulated),"rawDuration" to JsonPrimitive(timer.duration),
                    "sameBoot" to JsonPrimitive(true),"rawRunning" to JsonPrimitive(true),"rawNotified" to JsonPrimitive(false),"rawScheduled" to JsonPrimitive(true),
                    "resumedOwnedWorkout" to JsonPrimitive(true),"counterBounds" to bounds(observed.pinBounds),
                    "activeRowBounds" to bounds(checkNotNull(observed.rowBounds)),"listBounds" to bounds(observed.listBounds))
                distinct+=shown;previous=shown;previousSample=high
                if(distinct.size<5)SystemClock.sleep(250)
            }
            frameProof=screenshot(timer,running)
            record("ticking-verified","sampledSeconds" to JsonArray(samples),"distinctVisibleSeconds" to JsonPrimitive(distinct.size),
                "noScrollToBanner" to JsonPrimitive(true),"committedRealFrames" to JsonArray(listOf(str("running"))))
            // Still running and unnotified is required by both actual
            // pre-action snapshots, including the native Cancel popup.
            tap(Button.OPTIONS,timer)
            val chosen=tap(Button.CANCEL,timer)
            waitReal{
                val before=app.timer.state()==null&&app.database.local("rest.active")==null
                val d=app.database.draft(uid);val observed=SystemClock.elapsedRealtime()
                val after=app.timer.state()==null&&app.database.local("rest.active")==null
                if(!before||!after)return@waitReal false
                val measured=checkNotNull(exactLeaf(d))
                val lower=(chosen.low-timer.startElapsed).coerceAtLeast(0)/1000
                val upper=(observed-timer.startElapsed).coerceAtLeast(0)/1000
                check(d!=startedDraft&&measured in lower..upper&&measured<timer.duration)
                val t=sample("session",null,draftExpected=checkNotNull(d))
                if(t==null||!noRestNotes()||!popupGone(chosen.native,t)){t?.close();false}else{
                    t.close();frozen()
                    cancelProof=obj("sameOwnedRawVmTimerNull" to JsonPrimitive(true),"actualPopupGone" to JsonPrimitive(true),
                        "boundPopupViewTokenWindowAbsent" to JsonPrimitive(true),"noReplacementPopup" to JsonPrimitive(true),
                        "stillRunningBeforeRealCancel" to JsonPrimitive(true),
                        "exactMeasuredLeafOnly" to JsonPrimitive(true),"measurementFromCanonicalStartReset" to JsonPrimitive(true),
                        "notesAbsent" to JsonPrimitive(true),
                        "startElapsedMs" to JsonPrimitive(timer.startElapsed),"cancelTapLowMs" to JsonPrimitive(chosen.low),
                        "cancelTapHighMs" to JsonPrimitive(chosen.high),"rawNullObservedMs" to JsonPrimitive(observed),
                        "measuredSeconds" to JsonPrimitive(measured),"measurementMin" to JsonPrimitive(lower),"measurementMax" to JsonPrimitive(upper))
                    true
                }
            }
            check(taps.map{it["kind"].contentOrNull()}==listOf("HOME","ROW","OPTIONS","CANCEL")&&swipes==startSwipeCount)
            passed=true;record("normal-probe-cancelled","realCancelVerified" to JsonPrimitive(true))
        }catch(e:Throwable){
            failure=e;throw e
        }finally{
            fun attempt(action:()->Unit){
                try{action()}catch(e:Throwable){if(cleanupError==null)cleanupError=e else cleanupError!!.addSuppressed(e)}
            }
            if(traceArmed)attempt{
                val trace=sink.endRestAnchorTrace();traceArmed=false
                val readiness=startTrace
                if(failure!=null&&readiness?.timedOut==true){
                    readinessFile.writeText(readiness.receipt(anchorTraceJson(trace),
                        taps.map{it["kind"].contentOrNull()}==listOf("HOME","ROW"),
                        swipes==startSwipeCount).toString())
                }
            }
            attempt{restore();restored=true}
            attempt{val info=automation.serviceInfo;info.flags=initialFlags;automation.serviceInfo=info
                check(automation.serviceInfo.flags==initialFlags);flagsRestored=true}
            attempt{offline(false);online=true}
            if(restored&&flagsRestored&&online)attempt{
                verifyRestored()
                val success=passed&&failure==null
                record(if(success)"normal-probe-verified" else "normal-probe-failed-clean","normalProbePassed" to JsonPrimitive(success),
                    "cleanupVerified" to JsonPrimitive(true),"preparedHashRestored" to JsonPrimitive(true),"serializedDraftRestored" to JsonPrimitive(true),
                    "originalFilesRoutineQueueUnchanged" to JsonPrimitive(true),"ownerSettingsRestored" to JsonPrimitive(true),
                    "rawVmAbsentAndDraftRestored" to JsonPrimitive(true),"interactiveWindowFlagsRestored" to JsonPrimitive(true),"networkRestored" to JsonPrimitive(true))
                if(success)shadowFile.writeText(obj("schemaVersion" to JsonPrimitive(2),"scenario" to str("normal-shadow"),
                    "startReset" to checkNotNull(startProof),
                    "producer" to str("NativeNormalShadowJourneyTest"),"exactPreparedLayout" to JsonPrimitive(true),
                    "differentActualProcess" to JsonPrimitive(true),"taps" to JsonArray(taps),"preStartSwipes" to JsonPrimitive(checkNotNull(startSwipeCount)),
                    "swipeProofs" to JsonArray(swipeProofs),"density" to JsonPrimitive(density),
                    "postStartSwipes" to JsonPrimitive(swipes-checkNotNull(startSwipeCount)),
                    "cancel" to checkNotNull(cancelProof),"screenshot" to checkNotNull(frameProof),"legacyNormalEvidenceComplete" to JsonPrimitive(true)).toString())
            }
            cleanupError?.let{if(failure!=null)failure!!.addSuppressed(it)else throw it}
        }
    }
}
