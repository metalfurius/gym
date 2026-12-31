package es.codeoverdose.gym

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Independent local-only 320dp/150% everyday journey: two real rests, one
 * edit with the real keyboard open, one Back, offline save, sync and cleanup.
 * Real injected touches and the real clock; no model write replaces a gesture.
 * The text itself arrives through the platform's single SET_TEXT action on the
 * focused editor, as in the older gates: individual keyboard keys are not proven.
 * It adds to the older normal/compact/integrated gates and replaces none. */
@RunWith(AndroidJUnit4::class)
class NativeCompactShadowJourneyTest {
    @get:Rule val activityRule=ActivityScenarioRule(MainActivity::class.java)
    private val automation get()=InstrumentationRegistry.getInstrumentation().uiAutomation
    private val app get()=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as GymApplication
    private val density get()=app.resources.displayMetrics.density
    private val margin get()=kotlin.math.ceil(4*density.toDouble()).toInt()
    private val reportFile get()=File(app.filesDir,"native-local-compact-shadow.json")
    private val expectedFile get()=File(app.filesDir,"native-local-compact-expected.json")
    private lateinit var uid:String
    private lateinit var scope:OwnerScope
    private lateinit var capture:String
    private var drags=0
    private var touches=0

    private fun <T> onMain(block:(MainActivity,GymViewModel)->T):T {
        var result:Result<T>?=null
        activityRule.scenario.onActivity{a->result=runCatching{block(a,ViewModelProvider(a)[GymViewModel::class.java])}}
        return checkNotNull(result).getOrThrow()
    }
    private fun shell(command:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use{it.readText()}
    private fun waitReal(timeout:Long=5000,condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+timeout
        while(!condition()){
            check(SystemClock.elapsedRealtime()<deadline){"Compact shadow readiness timed out"}
            SystemClock.sleep(50)
        }
    }
    private fun offline(value:Boolean) {
        shell("cmd connectivity airplane-mode "+if(value)"enable" else "disable")
        shell("svc wifi "+if(value)"disable" else "enable")
        val manager=app.getSystemService(ConnectivityManager::class.java)
        waitReal(30000){
            val airplane=Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
            if(value)airplane==1 && manager.activeNetwork==null
            else airplane==0 && manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true
        }
    }
    private fun interactiveWindows(value:Int) {
        val info=automation.serviceInfo;info.flags=value;automation.serviceInfo=info
        check(automation.serviceInfo.flags==value)
    }
    private fun noNetwork()=app.getSystemService(ConnectivityManager::class.java).activeNetwork==null

    private class Node(val path:List<Int>,val rect:Rect,val text:String?,val desc:String?,val visible:Boolean,val enabled:Boolean,
        val clickable:Boolean,val editable:Boolean,val scrollable:Boolean,val dismissable:Boolean,val focused:Boolean)
    private class Tree(val root:Rect,val nodes:List<Node>,val covering:List<Rect>,val keyboard:Rect?) {
        val list:Node? get()=nodes.filter{it.visible && it.scrollable && !it.editable && it.rect.width()>=root.width()*.6f}
            .maxByOrNull{it.rect.width()*it.rect.height()}
    }
    /** One bounded read of the app's own active window. Null means that it is
     * not readable now; callers wait within their own unchanged deadline. */
    private fun tree():Tree? {
        val root=automation.rootInActiveWindow?:return null
        if(root.packageName?.toString()!=app.packageName)return null
        val nodes=mutableListOf<Node>()
        fun walk(n:AccessibilityNodeInfo,path:List<Int>):Boolean {
            check(path.size<=40 && nodes.size<2048)
            val r=Rect();n.getBoundsInScreen(r)
            nodes+=Node(path,r,n.text?.toString(),n.contentDescription?.toString(),n.isVisibleToUser,n.isEnabled,n.isClickable,n.isEditable,
                n.isScrollable,n.isDismissable,n.isFocused)
            for(i in 0 until n.childCount){val child=n.getChild(i)?:return false;if(!walk(child,path+i))return false}
            return true
        }
        if(!walk(root,emptyList()))return null
        val windows=automation.windows;val own=windows.singleOrNull{it.id==root.windowId}?:return null
        fun rect(w:AccessibilityWindowInfo)=Rect().also(w::getBoundsInScreen)
        val keyboards=windows.filter{it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD}.map(::rect).filter{it.width()>0 && it.height()>0}
        check(keyboards.size<=1)
        return Tree(Rect(nodes.first().rect),nodes,windows.filter{it.layer>own.layer}.map(::rect),keyboards.singleOrNull())
    }
    /** The label may be the control itself or a descendant of the control. */
    private fun Tree.control(literal:String,editable:Boolean):Node? {
        val labels=nodes.filter{it.visible && (it.desc==literal || !editable && it.text==literal)}
        val found=labels.mapNotNull{label->
            generateSequence(label.path){if(it.isEmpty())null else it.dropLast(1)}.take(3)
                .mapNotNull{p->nodes.singleOrNull{it.path==p}}.firstOrNull{it.enabled && (if(editable)it.editable else (it.clickable && !it.scrollable))}
        }.distinctBy{it.path}
        check(found.size<=1){"Ambiguous compact control"}
        return found.singleOrNull()
    }
    private fun Tree.placed(n:Node,inList:Boolean):Boolean {
        if(!inList)return root.contains(n.rect)
        val area=Rect(list?.rect?:return false);area.inset(0,margin)
        return area.contains(n.rect) && n.rect.width()>=48*density && n.rect.height()>=48*density
    }
    private fun Tree.usable(n:Node,inList:Boolean):Boolean {
        return placed(n,inList) &&
            covering.none{Rect.intersects(it,n.rect)} &&
            nodes.none{it.visible && it.dismissable && n.path.take(it.path.size)!=it.path && Rect.intersects(it.rect,n.rect)}
    }
    private fun motion(action:Int,down:Long,x:Float,y:Float) {
        val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0).apply{source=InputDevice.SOURCE_TOUCHSCREEN}
        try{check(automation.injectInputEvent(event,true))}finally{event.recycle()}
    }
    private fun touch(r:Rect) {
        val down=SystemClock.uptimeMillis()
        motion(MotionEvent.ACTION_DOWN,down,r.exactCenterX(),r.exactCenterY());SystemClock.sleep(40)
        motion(MotionEvent.ACTION_UP,down,r.exactCenterX(),r.exactCenterY());touches++
    }
    /** One finger drag that rests before lifting, so it never flings past. */
    private fun drag(x:Float,from:Float,to:Float) {
        val down=SystemClock.uptimeMillis();motion(MotionEvent.ACTION_DOWN,down,x,from)
        for(step in 1..12){SystemClock.sleep(12);motion(MotionEvent.ACTION_MOVE,down,x,from+(to-from)*step/12)}
        repeat(3){SystemClock.sleep(40);motion(MotionEvent.ACTION_MOVE,down,x,to)}
        motion(MotionEvent.ACTION_UP,down,x,to);drags++
    }
    private fun back() {
        val now=SystemClock.uptimeMillis()
        for(action in listOf(KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP))
            check(automation.injectInputEvent(KeyEvent(now,SystemClock.uptimeMillis(),action,KeyEvent.KEYCODE_BACK,0),true))
    }
    /** Two equal reads at least 150 ms apart, then the caller's real touch. */
    private fun reach(literal:String,editable:Boolean=false,inList:Boolean=true,timeout:Long=8000,unchanged:()->Boolean):Rect {
        val deadline=SystemClock.elapsedRealtime()+timeout;var prior:Rect?=null;var priorAt=0L
        while(true){
            check(SystemClock.elapsedRealtime()<deadline){"Compact control not reachable within bound"}
            check(unchanged()){"Reaching a control changed captured data"}
            val t=tree();val target=t?.control(literal,editable)
            if(t!=null && target!=null && t.usable(target,inList)){
                val now=SystemClock.elapsedRealtime()
                if(prior==target.rect && now-priorAt>=150)return Rect(target.rect)
                if(prior!=target.rect){prior=Rect(target.rect);priorAt=now}
                SystemClock.sleep(60);continue
            }
            prior=null
            val list=t?.list?.rect
            // A placed but covered control only waits; it is never dragged away.
            if(inList && t!=null && list!=null && (target==null || !t.placed(target,true)) && t.nodes.none{it.visible && it.dismissable}){
                val room=list.height()*.45f;val slop=ViewConfiguration.get(app).scaledTouchSlop
                val below=target==null || target.rect.bottom>list.bottom-margin
                val missing=when{target==null->room;below->(target.rect.bottom-(list.bottom-margin)).toFloat();else->(list.top+margin-target.rect.top).toFloat()}
                val distance=(missing+slop+2*margin).coerceIn(slop+24*density,room+slop)
                val middle=list.exactCenterY();val half=distance/2
                if(below)drag(list.exactCenterX(),middle+half,middle-half) else drag(list.exactCenterX(),middle-half,middle+half)
            }
            SystemClock.sleep(120)
        }
    }
    private class Pin(val remaining:Long,val rect:Rect)
    private fun Tree.pin():Pin? {
        val top=list?.rect?.top?:return null
        val pins=nodes.filter{it.visible && it.rect.bottom<=top && root.contains(it.rect) && covering.none{w->Rect.intersects(w,it.rect)}}
        if(pins.none{it.text=="Descanso en curso"})return null
        val value=pins.filter{it.text?.matches(Regex("[0-9]{2,8}:[0-9]{2}"))==true}.distinctBy{it.rect.flattenToString()}.singleOrNull()?:return null
        return Pin(seconds(checkNotNull(value.text)),Rect(value.rect))
    }
    private fun seconds(value:String):Long {val p=value.split(":");check(p.size==2);return p[0].toLong()*60+p[1].toLong()}
    private fun nativeKeyboardTop():Int?=onMain{a,_->
        val decor=a.window.decorView;val insets=ViewCompat.getRootWindowInsets(decor)
        if(insets?.isVisible(WindowInsetsCompat.Type.ime())==true)decor.height-insets.getInsets(WindowInsetsCompat.Type.ime()).bottom else null
    }
    private fun screen()=onMain{a,v->if(a.lifecycle.currentState==Lifecycle.State.RESUMED && a.hasWindowFocus())v.editors.screen.value else null}
    private fun fixture()=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
    private fun confirmed()=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}
    private fun bounds(r:Rect)=JsonArray(listOf(r.left,r.top,r.right,r.bottom).map{JsonPrimitive(it)})
    private fun bind(scenario:String):JsonObject {
        check(checkNativeTimerQaVenue(app) && BuildConfig.LOCAL_TIMER_QA &&
            InstrumentationRegistry.getArguments().getString("gymLocalTimerScenario")==scenario)
        val f=fixture();uid=f.getValue("uid").jsonPrimitive.content;scope=app.auth.scope()
        check(scope.uid==uid && f["email"].contentOrNull()?.matches(Regex("gym-android-pilot-[a-f0-9]{32}@example\\.invalid"))==true &&
            app.auth.account?.email==f["email"].contentOrNull())
        return f
    }

    /** The host has really revoked notifications. A one-touch rest must say
     * on screen that it will end silently, with a complete button that opens
     * the Android screen where it can be fixed. */
    @Test fun verifyMissingAlertNotice() {
        bind("compact-shadow");val file=File(app.filesDir,"native-local-missing-alert.json")
        val prepared=checkNotNull(app.database.draft(uid));capture=checkNotNull(prepared["captureId"].contentOrNull())
        check(!file.exists() && !app.timer.notificationsAllowed() && app.timer.state()==null && app.database.pending(uid).isEmpty() &&
            app.database.setting(uid,"rest.default.duration")=="12")
        val text="Sin notificaciones: el descanso no avisará al terminar.";val button="Activar";val row="Ejercicio 1, Serie 1, Control descanso"
        val flags=automation.serviceInfo.flags;var stage="preflight";var failure:Throwable?=null
        try{
            interactiveWindows(flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS)
            offline(true);waitReal(15000){screen()=="home" && tree()?.nodes?.none{it.visible && it.dismissable}==true}
            touch(reach("Continuar entrenamiento"){app.database.draft(uid)==prepared});waitReal{screen()=="session"}
            stage="before-start";waitReal{tree()?.let{t->t.nodes.any{it.visible && it.text==text} && t.control(button,false)!=null}==true}
            stage="start";touch(reach(row){app.database.draft(uid)==prepared})
            waitReal{app.timer.state()?.let{it.owner==uid && it.capture==capture && it.running && it.set==0}==true}
            stage="pinned-notice";waitReal(3000){tree()?.let{t->
                val top=t.list?.rect?.top;val fix=t.control(button,false);val counter=t.pin()
                top!=null && fix!=null && counter!=null && counter.remaining>0 && t.usable(fix,false) && fix.rect.bottom<=top && fix.rect.height()>=48*density &&
                    t.nodes.any{it.visible && it.text==text && it.rect.bottom<=top && t.root.contains(it.rect)}
            }==true}
            // The button really leads to an Android screen that can restore the
            // permission; ordinary Backs return to the same rest (this short
            // one may already have expired while that screen was open).
            stage="android-screen";val generation=checkNotNull(app.timer.state()).generation
            fun foreground()=automation.rootInActiveWindow?.packageName?.toString()
            touch(reach(button,inList=false){app.timer.state()?.generation==generation})
            waitReal(10000){foreground()?.let{it!=app.packageName && (it.endsWith("permissioncontroller") || it=="com.android.settings")}==true}
            stage="return";var ownSince=0L;var lastBack=0L
            waitReal(20000){
                val now=SystemClock.elapsedRealtime();val name=foreground()
                if(name==app.packageName){if(ownSince==0L)ownSince=now} else {ownSince=0L;if(name!=null && now-lastBack>=1500){lastBack=now;back()}}
                ownSince!=0L && now-ownSince>=1500 && screen()=="session"
            }
            check(app.timer.state()?.generation==generation && !app.timer.notificationsAllowed())
            stage="verified"
        }catch(e:Throwable){failure=e;throw e}
        finally{
            for(step in listOf<()->Unit>({app.timer.state()?.let{check(it.owner==uid && it.capture==capture);app.timer.cancel(uid)}},
                {app.auth.withScope(scope){app.database.saveDraft(uid,prepared)};check(app.timer.state()==null && app.database.draft(uid)==prepared)},
                {interactiveWindows(flags)},{offline(false)}))
                try{step()}catch(e:Throwable){failure?.addSuppressed(e)?:throw e}
            file.writeText(obj("schemaVersion" to JsonPrimitive(1),"stage" to str(if(failure==null)"verified" else "failed"),"failedAt" to str(stage),
                "failureType" to str(failure?.javaClass?.simpleName?:"None"),"screenWidthDp" to JsonPrimitive(app.resources.configuration.screenWidthDp),
                "fontScale" to JsonPrimitive(app.resources.configuration.fontScale)).toString())
        }
    }

    @Test fun verifyCompactShadow() {
        val f=bind("compact-shadow");val original=f.getValue("capture").jsonPrimitive.content;val routine=f.getValue("routine").jsonPrimitive.content
        val p=json.parseToJsonElement(File(app.filesDir,"native-live-qa-timer-prepared.json").readText()).jsonObject
        capture=p.getValue("captureId").jsonPrimitive.content;val originalHash=p.getValue("originalHash").jsonPrimitive.content
        check(!reportFile.exists() && !expectedFile.exists() && capture!=original)
        val prepared=checkNotNull(app.database.draft(uid))
        check(hash(prepared)==p.getValue("draftHash").jsonPrimitive.content && prepared["captureId"]==str(capture) && prepared["routineId"]==str(routine) &&
            app.database.setting(uid,"rest.default.duration")=="12" && app.timer.state()==null && app.database.pending(uid).isEmpty() &&
            app.timer.alertIssue()==null && confirmed()==mapOf(original to originalHash))
        check(onMain{a,_->a.resources.configuration.screenWidthDp==320 && kotlin.math.abs(a.resources.configuration.fontScale-1.5f)<.001f})
        var report=obj("schemaVersion" to JsonPrimitive(1),"scenario" to str("compact-shadow"),"stage" to str("preflight"),
            "screenWidthDp" to JsonPrimitive(320),"fontScale" to JsonPrimitive(1.5),"density" to JsonPrimitive(density),
            "process" to JsonPrimitive(android.os.Process.myPid()))
        fun record(stage:String,vararg entries:Pair<String,JsonElement>){report=report.with("stage" to str(stage),*entries);reportFile.writeText(report.toString())}
        fun rowText(set:Int)="Ejercicio 1, Serie ${set+1}, Control descanso"
        fun raw()=app.database.draft(uid)
        fun shown()=onMain{_,v->v.state.draft}
        fun exact(d:JsonObject)=raw()==d && shown()==d && noNetwork() && app.database.pending(uid).isEmpty()
        fun started(set:Int,after:Long,previous:RestState?):RestState {
            waitReal{app.timer.state()?.let{t->t.owner==uid && t.capture==capture && t.exercise==0 && t.set==set && t.duration==12L && t.running &&
                t.scheduled && !t.notified && t.startElapsed>=after && t.generation!=previous?.generation && onMain{_,v->v.state.rest==t}}==true}
            return checkNotNull(app.timer.state())
        }
        record("preflight")
        // Names and booleans of the last keyboard observation, for a red receipt.
        val facts=linkedMapOf<String,Boolean>()
        val initialFlags=automation.serviceInfo.flags;var failure:Throwable?=null;var saved=false
        try{
            interactiveWindows(initialFlags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS)
            offline(true);waitReal{exact(prepared) && screen()=="home"}
            waitReal(15000){tree()?.let{t->t.nodes.none{it.visible && it.dismissable}}==true}
            touch(reach("Continuar entrenamiento"){exact(prepared)});waitReal{screen()=="session"}
            record("workout-open")

            val firstRow=reach(rowText(0)){exact(prepared)}
            var low=SystemClock.elapsedRealtime();touch(firstRow)
            val one=started(0,low,null);val first=Capture.editSet(prepared,0,0,"rest","00:00")
            waitReal{exact(first)};record("first-rest-started")
            val secondRow=reach(rowText(1)){exact(first)}
            low=SystemClock.elapsedRealtime();touch(secondRow)
            val two=started(1,low,one);val measured=(two.startElapsed-one.startElapsed)/1000
            val second=Capture.editSet(Capture.editSet(first,0,0,"rest",elapsedText(measured)),0,1,"rest","00:00")
            waitReal(1000){tree()?.pin()?.let{it.remaining>0}==true}
            val pinAfter=SystemClock.elapsedRealtime()-two.startElapsed
            check(exact(second) && app.timer.state()==two)
            record("second-rest-started","firstMeasuredSeconds" to JsonPrimitive(measured),"secondDurationSeconds" to JsonPrimitive(two.duration),
                "secondStartToPinMs" to JsonPrimitive(pinAfter))

            val label="Ejercicio 1, Serie 3, Carga kg"
            fun running()=app.timer.state()==two && onMain{_,v->v.state.rest==two}
            val whole=reach(label,editable=true){exact(second) && running()};touch(whole)
            class Typing(val field:Node,val pin:Pin,val keyboard:Rect,val nativeTop:Int,val list:Rect,val lowMs:Long,val highMs:Long)
            fun left(elapsedMs:Long)=((two.duration*1000-elapsedMs).coerceAtLeast(0)+999)/1000
            // Contract: whole field inside the shrunken list, 4 dp above both the
            // keyboard window and the native inset, with the pinned timer visible.
            fun typing(text:String,draft:JsonObject):Typing? {
                facts.clear()
                fun fact(name:String,value:Boolean)=value.also{facts[name]=it}
                val lowMs=SystemClock.elapsedRealtime()-two.startElapsed
                val top=nativeKeyboardTop();val t=tree()
                val highMs=SystemClock.elapsedRealtime()-two.startElapsed
                val keyboard=t?.keyboard;val list=t?.list?.rect;val pin=t?.pin();val field=t?.control(label,true)
                if(!fact("nativeKeyboard",top!=null) || !fact("tree",t!=null) || !fact("keyboardWindow",keyboard!=null) || !fact("list",list!=null) ||
                    !fact("pin",pin!=null) || !fact("field",field!=null) || top==null || t==null || keyboard==null || list==null || pin==null || field==null)return null
                val placed=listOf(fact("focused",field.focused),fact("text",field.text==text),
                    fact("fieldInsideList",field.rect.top>=list.top && field.rect.bottom<=list.bottom && t.root.contains(field.rect)),
                    fact("aboveKeyboardWindow",field.rect.bottom+margin<=keyboard.top),fact("aboveNativeKeyboard",field.rect.bottom+margin<=top),
                    fact("fieldFullSize",field.rect.height()>=48*density && kotlin.math.abs(field.rect.height()-whole.height())<=1),
                    fact("quickRead",highMs-lowMs<=3000 && highMs<=12000),
                    // The counter samples the past, so it can lag but never lead.
                    fact("realClock",pin.remaining in left(highMs)..(left(lowMs)+1)),fact("pinClear",!Rect.intersects(pin.rect,keyboard) && pin.remaining>0),
                    fact("exactDraft",exact(draft)),fact("sameRest",running()),fact("stableKeyboard",nativeKeyboardTop()==top))
                return if(placed.all{it})Typing(field,pin,Rect(keyboard),top,Rect(list),lowMs,highMs) else null
            }
            var ready:Typing?=null
            waitReal{ready=typing("14",second);ready!=null}
            val opened=checkNotNull(ready)
            record("keyboard-open","keyboardOpen" to obj("remaining" to JsonPrimitive(opened.pin.remaining),"field" to bounds(opened.field.rect),
                "keyboard" to bounds(opened.keyboard),"nativeKeyboardTop" to JsonPrimitive(opened.nativeTop),"list" to bounds(opened.list),"pin" to bounds(opened.pin.rect),
                "elapsedLowMs" to JsonPrimitive(opened.lowMs),"elapsedHighMs" to JsonPrimitive(opened.highMs),"wholeFieldHeight" to JsonPrimitive(whole.height())))
            // Exactly one input action on the real focused editor.
            val editor=checkNotNull(automation.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT))
            check(editor.isEditable && editor.packageName?.toString()==app.packageName && editor.text?.toString()=="14" &&
                Rect().also(editor::getBoundsInScreen)==opened.field.rect)
            check(editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply{
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"15")}))
            val edited=Capture.editSet(second,0,2,"weight","15");val seen=mutableListOf<Typing>()
            waitReal(6000){
                typing("15",edited)?.let{if(seen.lastOrNull()?.pin?.remaining!=it.pin.remaining)seen+=it}
                seen.zipWithNext().any{(a,b)->a.pin.remaining-b.pin.remaining==1L}
            }
            val pair=seen.zipWithNext().first{(a,b)->a.pin.remaining-b.pin.remaining==1L}.toList()
            record("edited-with-keyboard","visibleUnderKeyboard" to JsonArray(pair.map{obj("remaining" to JsonPrimitive(it.pin.remaining),
                "field" to bounds(it.field.rect),"keyboard" to bounds(it.keyboard),"nativeKeyboardTop" to JsonPrimitive(it.nativeTop),
                "list" to bounds(it.list),"pin" to bounds(it.pin.rect),"elapsedLowMs" to JsonPrimitive(it.lowMs),
                "elapsedHighMs" to JsonPrimitive(it.highMs),"wholeFieldHeight" to JsonPrimitive(whole.height()))}),"inputActions" to JsonPrimitive(1))

            // From here the rest may finish normally: only its own measured
            // leaf may then change, never another captured value.
            fun sameCapture():Boolean {
                val d=raw()?:return false
                val rest=d.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[1].jsonObject["rest"].contentOrNull()?:return false
                return Regex("[0-9]{2}:[0-9]{2}").matches(rest) && d==Capture.editSet(edited,0,1,"rest",rest) && noNetwork() && app.database.pending(uid).isEmpty()
            }
            back();val backAt=SystemClock.elapsedRealtime()
            var stableFrom=0L
            waitReal{
                val t=tree();val now=SystemClock.elapsedRealtime()
                val clear=nativeKeyboardTop()==null && t!=null && t.keyboard==null && screen()=="session" && sameCapture()
                if(!clear)stableFrom=0L else if(stableFrom==0L)stableFrom=now
                clear && now-stableFrom>=500
            }
            record("one-back-stable","backActions" to JsonPrimitive(1),"clearAfterBackMs" to JsonPrimitive(stableFrom-backAt),
                "stableMs" to JsonPrimitive(SystemClock.elapsedRealtime()-stableFrom))

            touch(reach("Guardar entrenamiento",timeout=12000,unchanged=::sameCapture))
            waitReal(15000){app.database.pending(uid).singleOrNull()?.let{it.kind=="session.create" && it.entity==capture}==true && app.timer.state()==null}
            val savedAt=SystemClock.elapsedRealtime();check(noNetwork() && raw()?.get("submitted")==JsonPrimitive(true))
            val fields=app.database.pending(uid).single().payload.getValue("fields").jsonObject.let{
                it.with("fecha" to timestamp(Instant.parse(requireNotNull(it["fecha"].scalar())).truncatedTo(ChronoUnit.MICROS)))}
            val sets=fields["ejercicios"].values().single().fields()["sets"].values().map{it.fields()}
            val rests=sets.map{it.string("tiempoDescanso")}
            check(sets.map{it.double("peso")}==listOf(12.0,13.0,15.0) && sets.map{it.string("reps")}==listOf("8","9","10") &&
                seconds(rests[0])==measured && seconds(rests[1]) in 1..(savedAt-two.startElapsed)/1000)
            val savedHash=hash(encodeFields(fields));saved=true
            expectedFile.writeText(obj("captureId" to str(capture),"fieldsHash" to str(savedHash),"originalHash" to str(originalHash),
                "process" to JsonPrimitive(android.os.Process.myPid()),"restoreDefault" to p.getValue("restoreDefault"),"restoreLast" to p.getValue("restoreLast")).toString())
            record("saved-offline","savedOffline" to JsonPrimitive(true),"savedRestSeconds" to JsonArray(rests.map{JsonPrimitive(seconds(it))}))

            offline(false)
            fun synced()=app.database.pending(uid).isEmpty() && app.database.draft(uid)==null
            waitReal(45000){synced() || tree()?.let{t->t.control("Sincronizar",false)?.let{t.usable(it,false)}}==true}
            // The app may finish its own sync first and hide the button; the exact
            // hash below decides in both cases and the receipt says which one ran.
            val before=touches
            if(!synced())try{touch(reach("Sincronizar",inList=false,timeout=8000){!synced()})}catch(e:IllegalStateException){if(!synced())throw e}
            val tapSync=touches!=before
            waitReal(45000){synced() && confirmed()==mapOf(original to originalHash,capture to savedHash)}
            record("verified","syncedExactHash" to JsonPrimitive(true),"syncTouchNeeded" to JsonPrimitive(tapSync),"originalUnchanged" to JsonPrimitive(true),
                "drags" to JsonPrimitive(drags),"touches" to JsonPrimitive(touches))
        }catch(e:Throwable){
            failure=e
            runCatching{record("failed","failedAt" to report.getValue("stage"),"failureType" to str(e.javaClass.simpleName),
                "lastKeyboardFacts" to JsonObject(facts.mapValues{JsonPrimitive(it.value)}))}
            runCatching{UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).takeScreenshot(File(app.filesDir,"native-local-compact-shadow-failure.png"))}
            throw e
        }finally{
            // Never touches another capture or a saved intent.
            for(step in listOf<()->Unit>(
                {if(!saved)app.timer.state()?.let{check(it.owner==uid && it.capture==capture);app.timer.cancel(uid)}},
                {interactiveWindows(initialFlags)},{offline(false)}))
                try{step()}catch(e:Throwable){failure?.addSuppressed(e)?:throw e}
        }
    }

    /** Separate process, after the independent web read of the exact hash. */
    @Test fun verifyCompactShadowCleanup() {
        val f=bind("compact-shadow");val original=f.getValue("capture").jsonPrimitive.content
        val expected=json.parseToJsonElement(expectedFile.readText()).jsonObject
        capture=expected.getValue("captureId").jsonPrimitive.content;val originalHash=expected.getValue("originalHash").jsonPrimitive.content
        check(capture!=original && android.os.Process.myPid()!=expected.getValue("process").jsonPrimitive.int && app.timer.state()==null &&
            app.database.draft(uid)==null && app.database.pending(uid).isEmpty() &&
            confirmed()==mapOf(original to originalHash,capture to expected.getValue("fieldsHash").jsonPrimitive.content))
        runBlocking{app.repository.deleteSession(scope,capture);app.repository.sync(scope)}
        app.database.setting(uid,"rest.default.duration",expected.getValue("restoreDefault").jsonPrimitive.content,true)
        app.database.setting(uid,"rest.duration",expected.getValue("restoreLast").jsonPrimitive.content,true)
        check(app.database.pending(uid).isEmpty() && confirmed()==mapOf(original to originalHash) &&
            app.database.setting(uid,"rest.default.duration")==expected.getValue("restoreDefault").jsonPrimitive.content &&
            app.database.setting(uid,"rest.duration")==expected.getValue("restoreLast").jsonPrimitive.content)
        File(app.filesDir,"native-local-compact-cleanup.json").writeText(obj("schemaVersion" to JsonPrimitive(1),"stage" to str("verified"),
            "newProcess" to JsonPrimitive(true),"onlyAddedSessionDeleted" to JsonPrimitive(true),"originalUnchanged" to JsonPrimitive(true),
            "settingsRestored" to JsonPrimitive(true)).toString())
    }
}
