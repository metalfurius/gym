package es.codeoverdose.gym.timer

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import es.codeoverdose.gym.MainActivity
import es.codeoverdose.gym.R
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.Capture
import es.codeoverdose.gym.domain.elapsedText
import es.codeoverdose.gym.domain.newId
import kotlinx.serialization.json.*

/** Why a started rest might not alert the user. Never blocks the timer. */
enum class RestAlertIssue { NOTIFICATIONS,EXACT_ALARMS }
fun restAlertIssue(notifications:Boolean,exact:Boolean):RestAlertIssue? =
    if(!notifications)RestAlertIssue.NOTIFICATIONS else if(!exact)RestAlertIssue.EXACT_ALARMS else null

data class RestState(val owner: String, val capture: String, val exercise: Int, val set: Int, val generation: String,
    val duration: Long, val startElapsed: Long, val startEpoch: Long, val accumulated: Long,
    val running: Boolean, val notified: Boolean, val boot: Int, val scheduled:Boolean=false) {
    fun elapsed(nowElapsed: Long, nowEpoch: Long, currentBoot: Int): Long = accumulated +
        if (!running) 0 else if (boot == currentBoot) (nowElapsed-startElapsed).coerceAtLeast(0) else (nowEpoch-startEpoch).coerceAtLeast(0)
    fun remaining(nowElapsed: Long, nowEpoch: Long, currentBoot: Int) = (duration*1000-elapsed(nowElapsed,nowEpoch,currentBoot)).coerceAtLeast(0)
    fun raw() = obj("owner" to str(owner),"capture" to str(capture),"exercise" to JsonPrimitive(exercise),"set" to JsonPrimitive(set),
        "generation" to str(generation),"duration" to JsonPrimitive(duration),"startElapsed" to JsonPrimitive(startElapsed),"startEpoch" to JsonPrimitive(startEpoch),
        "accumulated" to JsonPrimitive(accumulated),"running" to JsonPrimitive(running),"notified" to JsonPrimitive(notified),"boot" to JsonPrimitive(boot),"scheduled" to JsonPrimitive(scheduled))
    companion object {
        fun parse(raw: JsonObject) = RestState(raw.getValue("owner").jsonPrimitive.content,raw.getValue("capture").jsonPrimitive.content,
            raw.getValue("exercise").jsonPrimitive.int,raw.getValue("set").jsonPrimitive.int,raw.getValue("generation").jsonPrimitive.content,
            raw.getValue("duration").jsonPrimitive.long,raw.getValue("startElapsed").jsonPrimitive.long,raw.getValue("startEpoch").jsonPrimitive.long,
            raw.getValue("accumulated").jsonPrimitive.long,raw.getValue("running").jsonPrimitive.boolean,raw.getValue("notified").jsonPrimitive.boolean,raw.getValue("boot").jsonPrimitive.int,raw["scheduled"]?.jsonPrimitive?.booleanOrNull ?: false)
    }
}

/** One immutable reading drives both the pinned counter and the active set.
 * Count down with ceil, measured rest with floor; expiry is not completion of
 * measured elapsed time. No caller writes on display ticks. */
data class RestReading(val elapsedMs:Long,val remainingMs:Long) {
    val measuredSeconds get()=elapsedMs/1000
    val remainingSeconds get()=(remainingMs+999)/1000
    val expired get()=remainingMs==0L
}
data class RestClock(val elapsed:Long,val epoch:Long,val boot:Int)
data class RestFence(val generation:String,val running:Boolean,val notified:Boolean)
fun RestState.fence()=RestFence(generation,running,notified)
/** What the user saw still stands when only this same rest's alert went off
 * between the last drawn frame and the tap. Reaching for the next set as the
 * alert sounds must never be dropped. Any other difference stays stale. */
fun RestFence?.stands(actual:RestFence?)=this==actual || (this!=null && !notified && copy(notified=true)==actual)
data class RestTarget(val owner:String,val ownerGeneration:Long,val capture:String,val exercise:Int,val set:Int)
enum class RestOperation { START, RESTART, PAUSE, RESUME, FINISH, CANCEL }
enum class RestRestoreReason { UI, BOOT, PACKAGE_REPLACED }
data class RestAction(val target:RestTarget,val observed:RestFence?,val operation:RestOperation,
    val duration:Long?=null,val firstDefault:Boolean=false)

class RestTimer(private val context: Context, private val auth: AuthStore, private val db: GymDatabase,
    private val clockSource:(()->RestClock)?=null) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = NotificationManagerCompat.from(context)
    private var deliveredInProcess:String?=null
    fun boot(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    fun exactAllowed(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
    fun notificationsAllowed() = notifications.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    /** The user can also block or silence only this app's end-of-rest channel. */
    private fun doneChannelSilent()=runCatching{notifications.getNotificationChannel("rest-done")?.let{it.importance<NotificationManager.IMPORTANCE_DEFAULT}==true}.getOrDefault(false)
    fun alertsAllowed()=notificationsAllowed() && !doneChannelSilent()
    fun alertIssue()=restAlertIssue(alertsAllowed(),exactAllowed())
    // A language read can never suppress or delay an already due alert.
    // Without an explicit choice it follows the phone, exactly as the app does.
    private fun notice(es:String,en:String)=if((runCatching{db.local("language")}.getOrNull() ?: if(java.util.Locale.getDefault().language=="es")"es" else "en")=="en")en else es
    @Synchronized fun state(): RestState? = db.local("rest.active")?.let { runCatching { RestState.parse(json.parseToJsonElement(it).jsonObject) }.getOrNull() }
    private fun persist(state: RestState?) = db.local("rest.active",state?.raw()?.toString())
    private fun clock()=clockSource?.invoke() ?: RestClock(SystemClock.elapsedRealtime(),System.currentTimeMillis(),boot())
    private fun reading(state:RestState,now:RestClock):RestReading {
        val elapsed=state.elapsed(now.elapsed,now.epoch,now.boot)
        return RestReading(elapsed,(state.duration*1000-elapsed).coerceAtLeast(0))
    }
    fun sample(state:RestState)=reading(state,clock())
    fun elapsed(state: RestState)=sample(state).elapsedMs
    fun remaining(state: RestState)=sample(state).remainingMs

    private fun validDuration(raw:String)=raw.toLongOrNull()?.takeIf{it in 1..86400}
    private fun defaultLocked(owner:String,seed:Boolean):Long? {
        val persisted=db.setting(owner,"rest.default.duration")
        if(persisted.isNotEmpty())return validDuration(persisted)
        val legacy=validDuration(db.setting(owner,"rest.duration"))
        if(seed && legacy!=null)db.setting(owner,"rest.default.duration",legacy.toString(),true)
        return legacy
    }
    /** Local to this account on this Android device. Legacy last-use is seeded
     * once, before a subsequent ad-hoc start can change it. */
    fun defaultDuration(scope:OwnerScope):Long?=auth.withScope(scope){db.atomic{defaultLocked(scope.uid,true)}}
    fun setDefault(scope:OwnerScope,duration:Long) {
        require(duration in 1..86400)
        auth.withScope(scope){db.atomic{
            if(db.setting(scope.uid,"rest.default.duration")!=duration.toString())
                db.setting(scope.uid,"rest.default.duration",duration.toString(),true)
        }}
    }
    fun channels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("rest-progress","Descanso en curso",NotificationManager.IMPORTANCE_LOW).apply { setSound(null,null) })
        manager.createNotificationChannel(NotificationChannel("rest-done","Fin del descanso",NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Aviso al alcanzar el descanso elegido entre series"; enableVibration(true); lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
    }
    private fun pending(state: RestState): PendingIntent = PendingIntent.getBroadcast(context,41,
        Intent(context,RestAlarmReceiver::class.java).setAction("es.codeoverdose.gym.REST.${state.generation}").putExtra("generation",state.generation),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun click(state: RestState): PendingIntent = PendingIntent.getActivity(context,42,
        Intent(context,MainActivity::class.java).setAction("gym.rest").putExtra("capture",state.capture)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    /** Existing OS alarm path. A fresh, committed generation can reach its
     * deadline before registration (notably a one-second rest); deliver that
     * same valid generation immediately instead of dropping the alert. */
    private fun schedule(state: RestState) {
        if(!state.running || state.notified)return
        val now=clock();val left=reading(state,now).remainingMs
        if(left==0L){deliverDue(state,now);return}
        val at=now.elapsed+left;val dueEpoch=now.epoch+left
        try {
            // An explicitly started, visible user alarm, not hidden periodic work.
            // AlarmClockInfo wakes from idle without the allow-while-idle quota.
            if(exactAllowed())alarms.setAlarmClock(AlarmManager.AlarmClockInfo(dueEpoch,click(state)),pending(state))
            else alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,pending(state))
        }catch(_:SecurityException){
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,pending(state))
        }
        persist(state.copy(scheduled=true))
        if(notificationsAllowed()){
            val notification=NotificationCompat.Builder(context,"rest-progress").setSmallIcon(R.drawable.ic_gym)
                .setContentTitle(notice("Descanso entre series","Rest between sets")).setContentText(notice("Gym · vuelve a tu entrenamiento","Gym · back to your workout"))
                .setWhen(dueEpoch).setUsesChronometer(true).setChronometerCountDown(true)
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(click(state)).build()
            try{notifications.notify(41,notification)}catch(_:SecurityException){/* Permission can change after the check. */}
        }
    }
    private fun draftFor(owner:String,capture:String):JsonObject?=db.draft(owner)?.takeIf {
        it["userId"].contentOrNull()==owner && it["captureId"].contentOrNull()==capture &&
            it["submitted"]?.jsonPrimitive?.booleanOrNull!=true
    }
    private fun measured(draft:JsonObject,state:RestState,now:RestClock):JsonObject =
        Capture.editSet(draft,state.exercise,state.set,"rest",elapsedText(reading(state,now).measuredSeconds))
    private fun saveMeasurement(state: RestState,now:RestClock=clock()) {
        val draft=draftFor(state.owner,state.capture) ?: return
        val updated=measured(draft,state,now)
        if(updated!=draft)db.saveDraft(state.owner,updated)
    }
    private fun clearPersisted() { persist(null);check(state()==null){"No se pudo cerrar el descanso local"} }
    private fun stopAlarm(state:RestState) {
        runCatching { alarms.cancel(pending(state)) }
        runCatching{notifications.cancel(41)};runCatching{notifications.cancel(42)}
    }
    private fun restTargetExists(draft:JsonObject,target:RestTarget):Boolean =
        draft["exercises"]?.jsonArray?.getOrNull(target.exercise)?.jsonObject?.let {
            it["type"].contentOrNull()=="strength" && it["sets"]?.jsonArray?.getOrNull(target.set)!=null
        }==true
    private fun matches(state:RestState?,target:RestTarget)=state!=null && state.owner==target.owner && state.capture==target.capture &&
        state.exercise==target.exercise && state.set==target.set
    private data class Transition(val old:RestState?,val next:RestState?,val schedule:Boolean=false)
    /** All user actions are explicit and fenced to the rendered owner, capture,
     * target and timer generation/state. Repeated stale taps never toggle a
     * newer state or restart its alarm. No suspended work under these locks. */
    @Synchronized fun apply(scope:OwnerScope,action:RestAction):Boolean=auth.withScope(scope) {
        val target=action.target
        if(target.owner!=scope.uid || target.ownerGeneration!=scope.generation)return@withScope false
        val transition=db.atomic {
            val persisted=state()
            // A previous owner/capture can leave an orphan after a credential
            // or process reset. It is never the rendered current timer and
            // cannot block a valid new owner/capture's direct START. Do not
            // write its draft/measurement; replace only on a successful commit.
            val current=persisted?.takeIf{it.owner==scope.uid && it.capture==target.capture}
            // Pausing a rest whose alert already went off would leave a paused
            // rest that never alerts again, so a pause needs the exact state.
            val standing=if(action.operation==RestOperation.PAUSE)action.observed==current?.fence() else action.observed.stands(current?.fence())
            if(!standing || (persisted!=null && current==null && action.operation!=RestOperation.START))
                return@atomic null
            val draft=draftFor(scope.uid,target.capture) ?: return@atomic null
            if(!restTargetExists(draft,target))return@atomic null
            val same=matches(current,target);val now=clock()
            when(action.operation) {
                RestOperation.START,RestOperation.RESTART -> {
                    if((action.operation==RestOperation.START && same) ||
                        (action.operation==RestOperation.RESTART && !same))return@atomic null
                    val configured=defaultLocked(scope.uid,false)
                    if(action.firstDefault && (configured!=null || action.operation!=RestOperation.START))return@atomic null
                    val duration=action.duration ?: configured ?: return@atomic null
                    require(duration in 1..86400)
                    // Reset this exact row only after recording any previous
                    // matching capture. A restart never leaves its old measurement.
                    val prior=if(current!=null)measured(draft,current,now) else draft
                    val nextDraft=Capture.editSet(prior,target.exercise,target.set,"rest","00:00")
                    if(nextDraft!=draft)db.saveDraft(scope.uid,nextDraft)
                    if(action.firstDefault)db.setting(scope.uid,"rest.default.duration",duration.toString(),true)
                    else if(configured!=null && db.setting(scope.uid,"rest.default.duration").isEmpty())
                        db.setting(scope.uid,"rest.default.duration",configured.toString(),true)
                    // Retain historical last-use separately. Ad-hoc restarts
                    // never change the configured default duration.
                    db.setting(scope.uid,"rest.duration",duration.toString(),true)
                    val next=RestState(scope.uid,target.capture,target.exercise,target.set,newId(),duration,now.elapsed,now.epoch,0,true,false,now.boot)
                    persist(next);Transition(persisted,next,true)
                }
                RestOperation.PAUSE -> {
                    if(!same || current==null || !current.running || reading(current,now).expired)return@atomic null
                    saveMeasurement(current,now)
                    val next=current.copy(accumulated=reading(current,now).elapsedMs,running=false,scheduled=false,startElapsed=now.elapsed,startEpoch=now.epoch,boot=now.boot)
                    persist(next);Transition(current,next)
                }
                RestOperation.RESUME -> {
                    if(!same || current==null || current.running || reading(current,now).expired)return@atomic null
                    val next=current.copy(generation=newId(),running=true,scheduled=false,startElapsed=now.elapsed,startEpoch=now.epoch,boot=now.boot)
                    persist(next);Transition(current,next,true)
                }
                RestOperation.FINISH,RestOperation.CANCEL -> {
                    if(!same || current==null || (action.operation==RestOperation.FINISH && !reading(current,now).expired))return@atomic null
                    saveMeasurement(current,now);clearPersisted();Transition(current,null)
                }
            }
        } ?: return@withScope false
        transition.old?.let(::stopAlarm)
        if(transition.schedule) schedule(requireNotNull(transition.next))
        true
    }
    // Explicit legacy/test entry points. Product controls always issue the
    // rendered fenced commands above.
    @Synchronized fun start(scope: OwnerScope,capture:String,exercise:Int,set:Int,duration:Long) {
        val current=state()?.takeIf{it.owner==scope.uid && it.capture==capture};val target=RestTarget(scope.uid,scope.generation,capture,exercise,set)
        check(apply(scope,RestAction(target,current?.fence(),if(matches(current,target))RestOperation.RESTART else RestOperation.START,duration)))
    }
    @Synchronized fun pause(scope:OwnerScope) {
        val current=state() ?: return
        apply(scope,RestAction(RestTarget(scope.uid,scope.generation,current.capture,current.exercise,current.set),current.fence(),RestOperation.PAUSE))
    }
    @Synchronized fun resume(scope:OwnerScope) {
        val current=state() ?: return
        apply(scope,RestAction(RestTarget(scope.uid,scope.generation,current.capture,current.exercise,current.set),current.fence(),RestOperation.RESUME))
    }
    @Synchronized fun cancel(owner:String?=null) {
        val current=state() ?: return
        if(owner!=null && owner!=current.owner)return
        val scope=runCatching{auth.scope()}.getOrNull()?.takeIf{it.uid==current.owner}
        if(scope!=null)auth.withScope(scope){db.atomic{saveMeasurement(current);clearPersisted()}}
        else db.atomic{clearPersisted()}
        stopAlarm(current)
    }
    /** Only a successful removal of the actual last set can clear its timer.
     * Refused/stale/unrelated removals leave the alarm and its generation alone. */
    @Synchronized fun removeLast(scope:OwnerScope,capture:String,exercise:Int,index:Int):Boolean=auth.withScope(scope){
        var stopped:RestState?=null
        val changed=db.atomic {
            val draft=draftFor(scope.uid,capture) ?: return@atomic false
            val target=RestTarget(scope.uid,scope.generation,capture,exercise,index)
            if(!restTargetExists(draft,target))return@atomic false
            val rows=draft.getValue("exercises").jsonArray[exercise].jsonObject.getValue("sets").jsonArray
            if(rows.size<=1 || index!=rows.lastIndex)return@atomic false
            val updated=Capture.editExercise(draft,exercise){it.with("sets" to JsonArray(rows.dropLast(1)))}
            db.saveDraft(scope.uid,updated)
            state()?.takeIf{matches(it,target)}?.let{clearPersisted();stopped=it}
            true
        }
        stopped?.let(::stopAlarm);changed
    }
    /** Called only with the repository local mutex already held. The callback
     * validates, encodes and submits the EXACT latest measured draft using
     * the existing durable outbox. Clearing rest is in the same outer SQLite
     * transaction; any validation/submit/clear failure rolls everything back.
     * OS side-effects happen only once that outer commit returned. */
    @Synchronized fun submitCapture(scope:OwnerScope,capture:String,submit:(JsonObject,JsonObject)->JsonObject):JsonObject=auth.withScope(scope){
        var stopped:RestState?=null
        val fields=db.atomic {
            val initial=draftFor(scope.uid,capture) ?: error("El entrenamiento cambió antes de guardar")
            val current=state()?.takeIf{it.owner==scope.uid && it.capture==capture}
            val result=submit(initial,if(current==null)initial else measured(initial,current,clock()))
            if(current!=null){clearPersisted();stopped=current}
            result
        }
        stopped?.let(::stopAlarm);fields
    }
    /** UI-only synchronous admission also serializes discard/logout with a
     * save already waiting on the repository mutex. No queued stale start. */
    @Synchronized fun discard(scope:OwnerScope,capture:String?,logout:Boolean=false):Boolean=auth.withScope(scope){
        var stopped:RestState?=null
        val removed=db.atomic {
            val draft=db.draft(scope.uid)
            if(!logout && (capture==null || draft?.get("captureId").contentOrNull()!=capture ||
                    draft?.get("submitted")?.jsonPrimitive?.booleanOrNull==true))return@atomic false
            state()?.takeIf{it.owner==scope.uid && (logout || it.capture==capture)}?.let{clearPersisted();stopped=it}
            if(draft!=null){db.saveDraft(scope.uid,null);check(db.draft(scope.uid)==null){"No se pudo descartar el borrador local"}}
            true
        }
        stopped?.let(::stopAlarm)
        if(removed && logout)auth.logout()
        removed
    }
    /** Called only under the timer monitor and current owner scope. One
     * receiver/delivery path, exact generation; a later receiver is a no-op. */
    private fun deliverDue(expected:RestState,now:RestClock) {
        val current=state() ?: return
        if(current.generation!=expected.generation || current.generation==deliveredInProcess ||
            !current.running || current.notified || auth.account?.uid!=current.owner ||
            reading(current,now).remainingMs>100)return
        runCatching{persist(current.copy(notified=true,scheduled=false))}
        notifications.cancel(41)
        if(notificationsAllowed())try{
            notifications.notify(42,NotificationCompat.Builder(context,"rest-done").setSmallIcon(R.drawable.ic_gym)
                .setContentTitle(notice("Descanso terminado","Rest finished")).setContentText(notice("Cuando estés listo, continúa tu entrenamiento.","Continue your workout when you are ready."))
                .setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
                .setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(click(current)).build())
            deliveredInProcess=current.generation
        }catch(_:SecurityException){/* Revocation must not crash the receiver. */}
        // Measurement persistence failure cannot suppress an already due alert.
        runCatching{saveMeasurement(current,now)}
    }
    @Synchronized fun due(generation: String?) {
        val current=state() ?: return
        if(current.generation!=generation || current.generation==deliveredInProcess || !current.running || current.notified || auth.account?.uid!=current.owner)return
        val scope=runCatching{auth.scope()}.getOrNull()?.takeIf{it.uid==current.owner} ?: return
        auth.withScope(scope){
            val now=clock()
            if(reading(current,now).remainingMs>100)schedule(current)
            else deliverDue(current,now)
        }
    }
    @Synchronized fun restore(reason:RestRestoreReason=RestRestoreReason.UI) {
        val current=state() ?: return
        val scope=runCatching{auth.scope()}.getOrNull()?.takeIf{it.uid==current.owner}
        if(scope==null){db.atomic{clearPersisted()};stopAlarm(current);return}
        auth.withScope(scope) {
            if(draftFor(current.owner,current.capture)==null){db.atomic{clearPersisted()};stopAlarm(current);return@withScope}
            val now=clock();val sample=reading(current,now)
            if(sample.expired) {
                // The persisted scheduled bit is not proof Android still holds
                // an alarm (force-stop/update may remove it). A same-boot
                // ordinary UI return within the existing five-second delivery
                // window recovers the valid generation through the SAME due
                // path. The OS receiver later cannot duplicate it. Older
                // overdue or explicitly boot/replaced/unscheduled generations
                // are stale recovery, not an invitation to replay an old alert.
                val timelyUi=reason==RestRestoreReason.UI && current.running && current.scheduled &&
                    !current.notified && current.boot==now.boot && sample.elapsedMs-current.duration*1000<=5000L
                if(timelyUi){deliverDue(current,now);return@withScope}
                if(!current.notified){
                    db.atomic{persist(current.copy(notified=true,scheduled=false));saveMeasurement(current,now)}
                    stopAlarm(current)
                }else notifications.cancel(41)
                return@withScope
            }
            val next=if(current.boot!=now.boot)current.copy(accumulated=sample.elapsedMs,startElapsed=now.elapsed,startEpoch=now.epoch,boot=now.boot) else current
            persist(next);schedule(next)
        }
    }
    @Synchronized fun reconcileClock() {
        val current=state() ?: return
        val scope=runCatching{auth.scope()}.getOrNull()?.takeIf{it.uid==current.owner} ?: return
        auth.withScope(scope) {
            val now=clock()
            val next=current.copy(accumulated=reading(current,now).elapsedMs,startElapsed=now.elapsed,startEpoch=now.epoch,boot=now.boot)
            // Re-anchor epoch as well as the OS alarm: a later reboot must not use
            // the wall-clock anchor from before the user's clock adjustment.
            persist(next)
            if(next.running && !next.notified) {
                if(remaining(next)<=100)due(next.generation) else schedule(next)
            }
        }
    }
}

class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { (context.applicationContext as es.codeoverdose.gym.GymApplication).timer.due(intent.getStringExtra("generation")) }
    }
}
class RestBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if(intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_MY_PACKAGE_REPLACED,Intent.ACTION_TIME_CHANGED,"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"))return
        runCatching {
            val timer=(context.applicationContext as es.codeoverdose.gym.GymApplication).timer
            if(intent.action==Intent.ACTION_TIME_CHANGED || intent.action=="android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")timer.reconcileClock()
            else timer.restore(if(intent.action==Intent.ACTION_BOOT_COMPLETED)RestRestoreReason.BOOT else RestRestoreReason.PACKAGE_REPLACED)
        }
    }
}
