package es.codeoverdose.gym.timer

import android.app.Application
import android.app.NotificationManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import es.codeoverdose.gym.GymApplication
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlinx.serialization.json.*
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=RestTimerTest.AlarmApplication::class)
class RestTimerTest {
    class AlarmApplication:GymApplication(){
        override fun createAuth()=AuthStore(object:CredentialVault{var account:Account?=Account("owner","test@example.invalid","fake","fake",Long.MAX_VALUE);override fun read()=account;override fun write(value:Account){account=value};override fun clear(){account=null}})
    }
    private lateinit var app:Application;private lateinit var db:GymDatabase;private lateinit var auth:AuthStore;private lateinit var timer:RestTimer
    @Before fun setup(){app=RuntimeEnvironment.getApplication();app.deleteDatabase("gym-native-v1.db");db=GymDatabase(app)
        auth=AuthStore(object:CredentialVault{var account:Account?=Account("owner","test@example.invalid","fake","fake",Long.MAX_VALUE);override fun read()=account;override fun write(value:Account){account=value};override fun clear(){account=null}},
            object:AuthTransport{
                override fun json(url:String,body:JsonObject):JsonObject {
                    val email=body["email"].contentOrNull()!!;val uid=if(email=="other@example.invalid")"other" else "owner"
                    return obj("localId" to str(uid),"email" to str(email),"idToken" to str("fake"),"refreshToken" to str("fake"),"expiresIn" to str("3600"))
                }
                override fun refresh(url:String,token:String)=error("No remote transport in timer unit tests")
            })
        timer=RestTimer(app,auth,db);timer.channels()
        db.saveDraft("owner",Capture.start("owner",WireDocument("projects/test/databases/(default)/documents/users/owner/routines/r",obj("name" to text("Test"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Squat"),"type" to text("strength"),"sets" to int(1)))))))))
    }
    @After fun close(){db.close()}
    private fun start():String{timer.start(auth.scope(),db.draft("owner")!!.getValue("captureId").jsonPrimitive.content,0,0,1);return timer.state()!!.generation}
    @Test fun `cold timer instance delivers due alarm without UI restore consuming it`() {
        val generation=start();ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        val cold=RestTimer(app,auth,db);cold.channels();cold.due(generation)
        assertTrue(cold.state()!!.notified)
        assertNotNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42))
        assertEquals("00:02",db.draft("owner")!!.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[0].jsonObject["rest"].contentOrNull())
    }
    @Test fun `application creation for a cold broadcast does not consume its due alarm`() {
        val generation=start();ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        val cold=app as AlarmApplication
        cold.onCreate()
        assertFalse(cold.timer.state()!!.notified)
        RestAlarmReceiver().onReceive(cold,Intent().putExtra("generation",generation))
        assertNotNull(Shadows.shadowOf(cold.getSystemService(NotificationManager::class.java)).getNotification(42))
        cold.database.close()
    }
    private fun cancelOsOnly(generation:String) {
        val pending=requireNotNull(PendingIntent.getBroadcast(app,41,
            Intent(app,RestAlarmReceiver::class.java).setAction("es.codeoverdose.gym.REST.$generation").putExtra("generation",generation),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE))
        app.getSystemService(AlarmManager::class.java).cancel(pending);pending.cancel()
        assertNull(app.getSystemService(AlarmManager::class.java).nextAlarmClock)
    }
    @Test fun `same boot timely reopen recovers lost alarm via one valid generation delivery`() {
        val generation=start();cancelOsOnly(generation)
        assertTrue(timer.state()!!.scheduled) // persisted bit alone is not OS scheduling proof
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2));val cold=RestTimer(app,auth,db);cold.restore()
        assertEquals(generation,cold.state()!!.generation)
        val notifications=app.getSystemService(NotificationManager::class.java)
        assertNotNull(Shadows.shadowOf(notifications).getNotification(42));assertTrue(cold.state()!!.notified)
        notifications.cancel(42);cold.restore();cold.due(generation)
        assertNull(Shadows.shadowOf(notifications).getNotification(42))
    }
    @Test fun `old or explicit boot and package overdue recovery cannot replay a stale alarm`() {
        for(reason in listOf(RestRestoreReason.UI,RestRestoreReason.BOOT,RestRestoreReason.PACKAGE_REPLACED)){
            val generation=start();cancelOsOnly(generation);assertTrue(timer.state()!!.scheduled)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(if(reason==RestRestoreReason.UI)7 else 2))
            timer.restore(reason)
            assertTrue(timer.state()!!.notified);assertFalse(timer.state()!!.scheduled)
            timer.due(generation)
            assertNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42))
        }
    }
    @Test fun `fresh one-second committed generation overdue before scheduling delivers immediately once`() {
        val firstElapsed=android.os.SystemClock.elapsedRealtime();val firstEpoch=System.currentTimeMillis();val boot=timer.boot()
        var calls=0
        val slow=RestTimer(app,auth,db,clockSource={
            val delay=if(calls++==0)0L else 2000L
            RestClock(firstElapsed+delay,firstEpoch+delay,boot)
        })
        slow.channels();slow.start(auth.scope(),capture(),0,0,1)
        val state=slow.state()!!
        assertTrue(state.notified);assertFalse(state.scheduled);assertEquals("00:02",row(0)["rest"].contentOrNull())
        val notices=app.getSystemService(NotificationManager::class.java)
        assertNotNull(Shadows.shadowOf(notices).getNotification(42))
        assertNull(app.getSystemService(AlarmManager::class.java).nextAlarmClock)
        notices.cancel(42);slow.due(state.generation);assertNull(Shadows.shadowOf(notices).getNotification(42))
    }
    @Test fun `voluntary UI reopen after unscheduled overdue rest does not replay a stale alarm`() {
        start();db.local("rest.active",timer.state()!!.copy(scheduled=false).raw().toString())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2));RestTimer(app,auth,db).restore()
        assertTrue(timer.state()!!.notified);assertNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42))
    }
    @Test fun `measurement persistence failure cannot suppress due notification`() {
        val generation=start();db.writableDatabase.execSQL("CREATE TRIGGER fail_measurement BEFORE INSERT ON drafts BEGIN SELECT RAISE(IGNORE); END")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2));timer.due(generation)
        assertNotNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42));assertTrue(timer.state()!!.notified)
    }
    @Test fun `failed replacement persistence leaves previous timer intact`() {
        val generation=start();db.writableDatabase.execSQL("CREATE TRIGGER fail_setting BEFORE INSERT ON settings BEGIN SELECT RAISE(IGNORE); END")
        assertTrue(runCatching{timer.start(auth.scope(),timer.state()!!.capture,0,0,20)}.isFailure)
        assertEquals(generation,timer.state()!!.generation);assertTrue(timer.state()!!.running)
    }
    @Test fun `old generation and departed account cannot display a rest alert`() {
        val old=start();timer.start(auth.scope(),timer.state()!!.capture,0,0,2);ShadowSystemClock.advanceBy(Duration.ofSeconds(3));timer.due(old)
        assertNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42))
        val current=timer.state()!!.generation;auth.logout();timer.due(current)
        assertNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42))
    }
    @Test fun `elapsed duration survives pause and reboot independently of target`() {
        val s=RestState("owner","capture",0,0,"generation",90,1000,10000,20000,true,false,1)
        assertEquals(25000,s.elapsed(6000,15000,1));assertEquals(25000,s.elapsed(10,15000,2))
        assertEquals(65000,s.remaining(6000,15000,1));assertEquals(20000,s.copy(running=false).elapsed(100000,100000,1))
        assertEquals(65000,s.remaining(6000,3600015000,1));assertEquals(65000,s.remaining(6000,-3600015000,1))
    }
    @Test fun `manual rest uses visible alarm clock and clock reconcile retains generation`() {
        start();val current=timer.state()!!
        val scheduled=app.getSystemService(AlarmManager::class.java).nextAlarmClock
        assertNotNull(scheduled);assertNotNull(scheduled.showIntent)
        timer.reconcileClock()
        assertEquals(current.generation,timer.state()!!.generation);assertFalse(timer.state()!!.notified)
        timer.pause(auth.scope());assertNull(app.getSystemService(AlarmManager::class.java).nextAlarmClock)
    }
    @Test fun `clock reconcile at deadline delivers instead of consuming due alarm`() {
        start();ShadowSystemClock.advanceBy(Duration.ofSeconds(2));timer.reconcileClock()
        assertTrue(timer.state()!!.notified)
        assertNotNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42))
    }
    @Test fun `clock jump followed by reboot uses reanchored epoch and preserves elapsed rest`() {
        for(jump in listOf(-3600000L,3600000L)) {
            timer.start(auth.scope(),db.draft("owner")!!.getValue("captureId").jsonPrimitive.content,0,0,180)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(30))
            val current=timer.state()!!
            db.local("rest.active",current.copy(startEpoch=current.startEpoch+jump).raw().toString())
            timer.reconcileClock();val anchored=timer.state()!!
            assertEquals(140000L,anchored.remaining(10,anchored.startEpoch+10000,anchored.boot+1))
            assertEquals(current.generation,anchored.generation)
        }
    }
    private fun capture()=db.draft("owner")!!.getValue("captureId").jsonPrimitive.content
    private fun target(set:Int=0,scope:OwnerScope=auth.scope(),capture:String=capture())=RestTarget(scope.uid,scope.generation,capture,0,set)
    private fun row(set:Int)=db.draft("owner")!!.getValue("exercises").jsonArray[0].jsonObject.getValue("sets").jsonArray[set].jsonObject
    private fun addSets(count:Int){
        db.saveDraft("owner",Capture.editExercise(db.draft("owner")!!,0){ex->ex.with("sets" to JsonArray(List(count){Capture.blankSet()}))})
    }
    private fun enterSet(set:Int,weight:String="12.5",reps:String="8"){
        db.saveDraft("owner",Capture.editSet(Capture.editSet(db.draft("owner")!!,0,set,"weight",weight),0,set,"reps",reps))
    }
    private fun action(set:Int,op:RestOperation,duration:Long?=null,first:Boolean=false)=
        RestAction(target(set),timer.state()?.fence(),op,duration,first)
    @Test fun `single reading countdown floor measured and expiry overrun never write on ticks`() {
        val start=action(0,RestOperation.START,8,true);assertTrue(timer.apply(auth.scope(),start))
        val state=timer.state()!!;val changes=db.changes.value
        for(i in 0L..12){
            if(i>0)ShadowSystemClock.advanceBy(Duration.ofMillis(977))
            val sample=timer.sample(state);val elapsed=i*977
            assertEquals(elapsed/1000,sample.measuredSeconds)
            assertEquals(((8000-elapsed).coerceAtLeast(0)+999)/1000,sample.remainingSeconds)
            assertEquals(elapsed>=8000,sample.expired)
        }
        assertEquals(changes,db.changes.value);assertEquals("00:00",row(0)["rest"].contentOrNull())
    }
    @Test fun `first setup default and direct row commands fence duplicate taps and preserve next set previous measurement`() {
        addSets(3);enterSet(0);enterSet(1);enterSet(2)
        val first=action(0,RestOperation.START,10,true)
        assertNull(timer.defaultDuration(auth.scope()));assertTrue(timer.apply(auth.scope(),first))
        assertFalse(timer.apply(auth.scope(),first));assertEquals(10L,timer.defaultDuration(auth.scope()))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
        val pause=action(0,RestOperation.PAUSE);val generation=timer.state()!!.generation
        assertTrue(timer.apply(auth.scope(),pause));assertFalse(timer.apply(auth.scope(),pause))
        val paused=timer.sample(timer.state()!!);assertEquals(7L,paused.remainingSeconds);assertEquals("00:03",row(0)["rest"].contentOrNull())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3));assertEquals(paused,timer.sample(timer.state()!!))
        val resume=action(0,RestOperation.RESUME);assertTrue(timer.apply(auth.scope(),resume));assertFalse(timer.apply(auth.scope(),resume));assertNotEquals(generation,timer.state()!!.generation)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2));timer.setDefault(auth.scope(),12)
        assertEquals(10L,timer.state()!!.duration)
        assertTrue(timer.apply(auth.scope(),action(1,RestOperation.START)))
        assertEquals("00:05",row(0)["rest"].contentOrNull());assertEquals(12L,timer.state()!!.duration)
        assertEquals("00:00",row(1)["rest"].contentOrNull())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(4));assertTrue(timer.apply(auth.scope(),action(1,RestOperation.RESTART,9)))
        assertEquals("00:00",row(1)["rest"].contentOrNull());assertEquals(12L,timer.defaultDuration(auth.scope()))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(11));val expired=timer.sample(timer.state()!!)
        assertEquals(0L,expired.remainingSeconds);assertEquals(11L,expired.measuredSeconds)
        assertTrue(timer.apply(auth.scope(),action(1,RestOperation.FINISH)));assertNull(timer.state());assertEquals("00:11",row(1)["rest"].contentOrNull())
        assertTrue(timer.apply(auth.scope(),action(2,RestOperation.START)));assertEquals(12L,timer.state()!!.duration)
        assertEquals("00:05",row(0)["rest"].contentOrNull());assertEquals("00:11",row(1)["rest"].contentOrNull())
    }
    @Test fun `a tap made as the alert goes off still counts and older taps stay refused`() {
        addSets(3);enterSet(0);enterSet(1);enterSet(2)
        for(operation in listOf(RestOperation.START,RestOperation.FINISH,RestOperation.RESTART,RestOperation.CANCEL)) {
            assertTrue(timer.apply(auth.scope(),action(0,RestOperation.START,2)));ShadowSystemClock.advanceBy(Duration.ofSeconds(3))
            val set=if(operation==RestOperation.START)1 else 0
            // Drawn before the alert, delivered to the timer just after it.
            val tap=action(set,operation,5);val rest=timer.state()!!;val pause=action(0,RestOperation.PAUSE)
            timer.due(rest.generation);assertTrue(timer.state()!!.notified)
            assertFalse(timer.apply(auth.scope(),pause))
            assertFalse(timer.apply(auth.scope(),tap.copy(observed=tap.observed!!.copy(generation="older"))))
            assertFalse(timer.apply(auth.scope(),tap.copy(observed=tap.observed!!.copy(running=false))))
            assertFalse(timer.apply(auth.scope(),tap.copy(observed=null)));assertEquals(rest.generation,timer.state()!!.generation)
            assertTrue(timer.apply(auth.scope(),tap));if(operation!=RestOperation.RESTART)assertEquals("00:03",row(0)["rest"].contentOrNull())
            val next=timer.state()
            if(operation==RestOperation.START || operation==RestOperation.RESTART){
                assertEquals(set,next!!.set);assertEquals(5L,next.duration);assertFalse(next.notified)
                assertFalse(timer.apply(auth.scope(),tap));assertEquals(next.generation,timer.state()!!.generation)
                assertTrue(timer.apply(auth.scope(),action(set,RestOperation.CANCEL)))
            }else assertNull(next)
        }
        // An alert may be delivered a few milliseconds early; a pause drawn
        // before it must not turn that rest into a paused, silent one.
        assertTrue(timer.apply(auth.scope(),action(0,RestOperation.START,2)));val early=action(0,RestOperation.PAUSE)
        ShadowSystemClock.advanceBy(Duration.ofMillis(1950));timer.due(timer.state()!!.generation)
        assertTrue(timer.state()!!.notified);assertFalse(timer.apply(auth.scope(),early));assertTrue(timer.state()!!.running)
        assertTrue(timer.apply(auth.scope(),action(1,RestOperation.START,5)));assertEquals(1,timer.state()!!.set)
        // The other direction is a real change, never an accepted tap.
        val seen=RestFence("same",true,true);assertFalse(seen.stands(seen.copy(notified=false)));assertTrue(seen.stands(seen))
        assertFalse(null.stands(seen));assertFalse(seen.stands(null));assertTrue(null.stands(null))
    }
    @Test fun `legacy default seeding is owner local and survives A B A process replacement`()=runBlocking {
        db.setting("owner","rest.duration","75",true);assertEquals(75L,timer.defaultDuration(auth.scope()))
        db.setting("owner","rest.duration","20",true);assertEquals(75L,timer.defaultDuration(auth.scope()))
        val old=action(0,RestOperation.START)
        val original=db.draft("owner")
        assertTrue(timer.discard(auth.scope(),null,logout=true))
        auth.signIn("other@example.invalid","fake-password")
        assertNull(timer.defaultDuration(auth.scope()));timer.setDefault(auth.scope(),30)
        auth.logout();auth.signIn("test@example.invalid","fake-password")
        db.saveDraft("owner",original)
        val fresh=RestTimer(app,auth,db)
        assertEquals(75L,fresh.defaultDuration(auth.scope()))
        assertFalse(fresh.apply(auth.scope(),old));assertNull(fresh.state())
        assertEquals("30",db.setting("other","rest.default.duration"))
        assertTrue(fresh.apply(auth.scope(),RestAction(target(),null,RestOperation.START)))
        assertEquals(75L,fresh.state()!!.duration)
    }
    @Test fun `dangling other owner rest rejects invalid next start and atomically admits valid new owner without foreign measurement`()=runBlocking {
        val oldScope=auth.scope();timer.start(oldScope,capture(),0,0,20)
        val orphan=timer.state()!!;val oldDraft=db.draft("owner")
        val oldAction=RestAction(target(scope=oldScope),orphan.fence(),RestOperation.PAUSE)
        val oldSetting=db.setting("owner","rest.default.duration")
        ShadowSystemClock.advanceBy(Duration.ofSeconds(4))
        // Simulate credential reset outside the ordinary UI discard: A's raw
        // timer survives but its scoped UI and admission are gone.
        auth.logout();auth.signIn("other@example.invalid","fake-password")
        val other=auth.scope()
        val b=Capture.start("other",WireDocument("projects/test/databases/(default)/documents/users/other/routines/r",
            obj("name" to text("Other routine"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Other exercise"),"type" to text("strength"),"sets" to int(1))))))))
        db.saveDraft("other",b)
        val next=RestTarget("other",other.generation,b["captureId"].contentOrNull()!!,0,0)
        assertFalse(timer.apply(other,RestAction(next.copy(set=5),null,RestOperation.START,15,true)))
        assertFalse(timer.apply(other,oldAction));assertEquals(orphan,timer.state());assertEquals(b,db.draft("other"))
        assertTrue(timer.apply(other,RestAction(next,null,RestOperation.START,15,true)))
        val active=timer.state()!!;assertEquals("other",active.owner);assertEquals(15L,active.duration);assertNotEquals(orphan.generation,active.generation)
        assertEquals(oldDraft,db.draft("owner"));assertEquals(oldSetting,db.setting("owner","rest.default.duration"))
        timer.due(orphan.generation)
        assertNull(Shadows.shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(42));assertEquals(active,timer.state())
        auth.logout();auth.signIn("test@example.invalid","fake-password")
        assertFalse(timer.apply(auth.scope(),oldAction));assertEquals(active,timer.state());assertEquals(oldDraft,db.draft("owner"))
    }
    @Test fun `dangling same owner different capture never records prior measurement into replacement`() {
        timer.start(auth.scope(),capture(),0,0,20);val old=timer.state()!!
        ShadowSystemClock.advanceBy(Duration.ofSeconds(4))
        val newDraft=db.draft("owner")!!.with("captureId" to str(newId()))
        db.saveDraft("owner",newDraft)
        assertTrue(timer.apply(auth.scope(),RestAction(target(),null,RestOperation.START)))
        assertEquals(newDraft,db.draft("owner"));assertEquals("00:00",row(0)["rest"].contentOrNull())
        assertEquals(newDraft["captureId"].contentOrNull(),timer.state()!!.capture)
        timer.due(old.generation);assertNotEquals(old.generation,timer.state()!!.generation)
    }
    @Test fun `unrelated or refused removal cannot stop a running rest actual target removal can`() {
        addSets(3);assertTrue(timer.apply(auth.scope(),action(0,RestOperation.START,10,true)))
        val before=timer.state()!!;val beforeDraft=db.draft("owner")
        assertFalse(timer.removeLast(auth.scope(),capture(),0,0));assertEquals(beforeDraft,db.draft("owner"));assertEquals(before,timer.state())
        assertTrue(timer.removeLast(auth.scope(),capture(),0,2));assertEquals(before,timer.state())
        assertTrue(timer.removeLast(auth.scope(),capture(),0,1));assertEquals(before,timer.state())
        assertFalse(timer.removeLast(auth.scope(),capture(),0,0));assertEquals(before,timer.state())
        addSets(2);assertTrue(timer.apply(auth.scope(),action(1,RestOperation.START)))
        assertTrue(timer.removeLast(auth.scope(),capture(),0,1));assertNull(timer.state())
        assertNull(app.getSystemService(AlarmManager::class.java).nextAlarmClock)
    }
    @Test fun `refused invalid save and failed outbox or timer clear preserve exact draft alarm and identity`()=runBlocking {
        val id=capture();assertTrue(timer.apply(auth.scope(),action(0,RestOperation.START,20,true)))
        ShadowSystemClock.advanceBy(Duration.ofSeconds(4));val before=timer.state()!!
        val repo=GymRepository(auth,db,CloudClient(auth));var queued=0;repo.onQueued={queued++}
        val blank=db.draft("owner")
        assertTrue(runCatching{repo.queueCapture(auth.scope(),id,timer)}.isFailure)
        assertEquals(blank,db.draft("owner"));assertEquals(before,timer.state());assertTrue(db.pending("owner").isEmpty());assertEquals(0,queued)
        enterSet(0);val typed=db.draft("owner")
        db.writableDatabase.execSQL("CREATE TRIGGER fail_outbox BEFORE INSERT ON outbox BEGIN SELECT RAISE(IGNORE); END")
        assertTrue(runCatching{repo.queueCapture(auth.scope(),id,timer)}.isFailure)
        assertEquals(typed,db.draft("owner"));assertEquals(before,timer.state());assertTrue(db.pending("owner").isEmpty());assertEquals(0,queued)
        db.writableDatabase.execSQL("DROP TRIGGER fail_outbox")
        db.writableDatabase.execSQL("CREATE TRIGGER fail_timer_clear BEFORE DELETE ON local_state WHEN OLD.key='rest.active' BEGIN SELECT RAISE(IGNORE); END")
        assertTrue(runCatching{repo.queueCapture(auth.scope(),id,timer)}.isFailure)
        assertEquals(typed,db.draft("owner"));assertEquals(before,timer.state());assertTrue(db.pending("owner").isEmpty());assertEquals(0,queued)
        assertNotNull(app.getSystemService(AlarmManager::class.java).nextAlarmClock)
        db.writableDatabase.execSQL("DROP TRIGGER fail_timer_clear")
        val saved=repo.queueCapture(auth.scope(),id,timer)
        assertEquals("00:04",saved["ejercicios"].values()[0].fields()["sets"].values()[0].fields().string("tiempoDescanso"))
        assertEquals(id,db.pending("owner").single().id);assertEquals(saved,db.pending("owner").single().payload["fields"])
        assertEquals(true,db.draft("owner")!!["submitted"]!!.jsonPrimitive.boolean)
        assertNull(timer.state());assertEquals(1,queued)
        assertNull(app.getSystemService(AlarmManager::class.java).nextAlarmClock)
        assertTrue(runCatching{repo.queueCapture(auth.scope(),id,timer)}.isFailure);assertEquals(1,db.pending("owner").size)
    }

}
