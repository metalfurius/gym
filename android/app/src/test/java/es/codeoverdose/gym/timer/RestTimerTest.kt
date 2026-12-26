package es.codeoverdose.gym.timer

import android.app.Application
import android.app.NotificationManager
import android.app.AlarmManager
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=RestTimerTest.AlarmApplication::class)
class RestTimerTest {
    class AlarmApplication:GymApplication(){
        override fun createAuth()=AuthStore(object:CredentialVault{var account:Account?=Account("owner","test@example.invalid","fake","fake",Long.MAX_VALUE);override fun read()=account;override fun write(value:Account){account=value};override fun clear(){account=null}})
    }
    private lateinit var app:Application;private lateinit var db:GymDatabase;private lateinit var auth:AuthStore;private lateinit var timer:RestTimer
    @Before fun setup(){app=RuntimeEnvironment.getApplication();app.deleteDatabase("gym-native-v1.db");db=GymDatabase(app)
        auth=AuthStore(object:CredentialVault{var account:Account?=Account("owner","test@example.invalid","fake","fake",Long.MAX_VALUE);override fun read()=account;override fun write(value:Account){account=value};override fun clear(){account=null}})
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
    @Test fun `voluntary UI reopen after expiration does not replay a stale alarm`() {
        start();ShadowSystemClock.advanceBy(Duration.ofSeconds(2));RestTimer(app,auth,db).restore()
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
}
