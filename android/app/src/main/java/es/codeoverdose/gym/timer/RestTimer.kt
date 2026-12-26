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

class RestTimer(private val context: Context, private val auth: AuthStore, private val db: GymDatabase) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = NotificationManagerCompat.from(context)
    private var deliveredInProcess:String?=null
    fun boot(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    fun exactAllowed(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
    fun notificationsAllowed() = notifications.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    @Synchronized fun state(): RestState? = db.local("rest.active")?.let { runCatching { RestState.parse(json.parseToJsonElement(it).jsonObject) }.getOrNull() }
    private fun persist(state: RestState?) = db.local("rest.active",state?.raw()?.toString())
    fun elapsed(state: RestState) = state.elapsed(SystemClock.elapsedRealtime(),System.currentTimeMillis(),boot())
    fun remaining(state: RestState) = state.remaining(SystemClock.elapsedRealtime(),System.currentTimeMillis(),boot())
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
    private fun schedule(state: RestState) {
        if (!state.running || state.notified || remaining(state) <= 0) return
        val at = SystemClock.elapsedRealtime()+remaining(state)
        try {
            // An explicitly started, visible user alarm, not hidden periodic work.
            // AlarmClockInfo wakes from idle without the allow-while-idle quota
            // that can delay consecutive short rests. Android shows its next-alarm indicator.
            if (exactAllowed()) alarms.setAlarmClock(AlarmManager.AlarmClockInfo(System.currentTimeMillis()+remaining(state),click(state)),pending(state))
            else alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,pending(state))
        } catch(_:SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,pending(state))
        }
        persist(state.copy(scheduled=true))
        if (notificationsAllowed()) {
            val notification = NotificationCompat.Builder(context,"rest-progress").setSmallIcon(R.drawable.ic_gym)
                .setContentTitle("Descanso entre series").setContentText("Gym · vuelve a tu entrenamiento")
                .setWhen(System.currentTimeMillis()+remaining(state)).setUsesChronometer(true).setChronometerCountDown(true)
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(click(state)).build()
            try { notifications.notify(41,notification) } catch(_:SecurityException) { /* Permission may change after the check. */ }
        }
    }
    private fun saveMeasurement(state: RestState) {
        val draft = db.draft(state.owner) ?: return
        if (draft["captureId"].contentOrNull() != state.capture || draft["submitted"]?.jsonPrimitive?.booleanOrNull == true) return
        val updated = Capture.editSet(draft,state.exercise,state.set,"rest",elapsedText(elapsed(state)/1000))
        db.saveDraft(state.owner,updated)
    }
    @Synchronized fun start(scope: OwnerScope, capture: String, exercise: Int, set: Int, duration: Long) {
        require(duration in 1..86400)
        auth.withScope(scope) {
            val draft = db.draft(scope.uid) ?: error("No hay entrenamiento activo")
            require(draft["captureId"].contentOrNull() == capture && draft["submitted"]?.jsonPrimitive?.booleanOrNull != true)
            // Validate the target row before replacing the previous alarm.
            Capture.editSet(draft,exercise,set,"rest", "00:00")
            val previous=state()
            val next = RestState(scope.uid,capture,exercise,set,newId(),duration,SystemClock.elapsedRealtime(),System.currentTimeMillis(),0,true,false,boot())
            db.atomic {
                previous?.let{saveMeasurement(it)}
                persist(next); db.setting(scope.uid,"rest.duration",duration.toString(),true)
            }
            previous?.let { runCatching { alarms.cancel(pending(it)) } }
            notifications.cancel(42); schedule(next)
        }
    }
    @Synchronized fun pause(scope: OwnerScope) = auth.withScope(scope) {
        val current = state()?.takeIf { it.owner == scope.uid } ?: return@withScope
        db.atomic {
            saveMeasurement(current)
            persist(current.copy(accumulated=elapsed(current),running=false,scheduled=false,startElapsed=SystemClock.elapsedRealtime(),startEpoch=System.currentTimeMillis()))
        }
        runCatching { alarms.cancel(pending(current)) }
        notifications.cancel(41)
    }
    @Synchronized fun resume(scope: OwnerScope) = auth.withScope(scope) {
        val current = state()?.takeIf { it.owner == scope.uid && !it.running } ?: return@withScope
        val next = current.copy(generation=newId(),running=true,scheduled=false,startElapsed=SystemClock.elapsedRealtime(),startEpoch=System.currentTimeMillis(),boot=boot(),
            notified=current.notified || current.accumulated >= current.duration*1000)
        persist(next); schedule(next)
    }
    @Synchronized fun cancel(owner: String? = null) {
        val current = state() ?: return
        if (owner != null && owner != current.owner) return
        db.atomic { saveMeasurement(current); persist(null) }
        runCatching { alarms.cancel(pending(current)) }; notifications.cancel(41); notifications.cancel(42)
    }
    @Synchronized fun due(generation: String?) {
        val current = state() ?: return
        if (current.generation != generation || generation==deliveredInProcess || !current.running || current.notified || auth.account?.uid != current.owner) return
        val scope=runCatching{auth.scope()}.getOrNull() ?: return
        if(scope.uid!=current.owner)return
        auth.withScope(scope) {
        if (remaining(current) > 100) { schedule(current); return@withScope }
        runCatching { persist(current.copy(notified=true,scheduled=false)) };notifications.cancel(41)
        if (notificationsAllowed()) try { notifications.notify(42,NotificationCompat.Builder(context,"rest-done").setSmallIcon(R.drawable.ic_gym)
            .setContentTitle("Descanso terminado").setContentText("Cuando estés listo, continúa tu entrenamiento.")
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setOnlyAlertOnce(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(click(current)).build());deliveredInProcess=generation }
        catch(_:SecurityException) { /* A revoked permission does not crash the alarm receiver. */ }
        // Recording measured rest must never suppress the already-due alert.
        runCatching { saveMeasurement(current) }
        }
    }
    @Synchronized fun restore() {
        val current = state() ?: return
        if (auth.account?.uid != current.owner || db.draft(current.owner)?.get("captureId").contentOrNull() != current.capture) { cancel(); return }
        if (remaining(current) <= 0) { persist(current.copy(notified=true)); notifications.cancel(41); saveMeasurement(current); return }
        val next = if (current.boot != boot()) current.copy(accumulated=elapsed(current),startElapsed=SystemClock.elapsedRealtime(),startEpoch=System.currentTimeMillis(),boot=boot()) else current
        persist(next); schedule(next)
    }
    @Synchronized fun reconcileClock() {
        val current=state() ?: return
        if(auth.account?.uid!=current.owner)return
        val next=current.copy(accumulated=elapsed(current),startElapsed=SystemClock.elapsedRealtime(),startEpoch=System.currentTimeMillis(),boot=boot())
        // Re-anchor epoch as well as the OS alarm: a later reboot must not use
        // the wall-clock anchor from before the user's clock adjustment.
        persist(next)
        // A clock-change broadcast must not consume a due alarm as a stale UI reopen.
        if(next.running && !next.notified) {
            if(remaining(next)<=100)due(next.generation) else schedule(next)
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
            if(intent.action==Intent.ACTION_TIME_CHANGED || intent.action=="android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED")timer.reconcileClock() else timer.restore()
        }
    }
}
