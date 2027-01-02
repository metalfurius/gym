package es.codeoverdose.gym.data

import android.app.Application
import es.codeoverdose.gym.domain.*
import es.codeoverdose.gym.timer.RestTimer
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Closing past weeks waits for the server. A network that is lost right there
 * must never keep the phone from saving the workout that was just finished. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=Application::class)
class WeekClosingTest {
    private val root="projects/demo-gym-sync/databases/(default)/documents"
    private val time="2026-12-01T10:00:00Z"
    private val closings=CopyOnWriteArrayList<JsonObject>()
    private val preferenceReads=AtomicInteger()
    private val reached=CountDownLatch(1)
    private val answer=CountDownLatch(1)
    private val worker=Executors.newSingleThreadExecutor()
    private lateinit var db:GymDatabase
    private lateinit var auth:AuthStore
    @Before fun setup(){
        val context=RuntimeEnvironment.getApplication();context.deleteDatabase("gym-native-v1.db");db=GymDatabase(context)
        auth=AuthStore(object:CredentialVault {
            override fun read()=Account("owner","test@example.invalid","test","refresh",Long.MAX_VALUE)
            override fun write(value:Account){};override fun clear(){}
        })
    }
    @After fun close(){answer.countDown();worker.shutdown();worker.awaitTermination(10,TimeUnit.SECONDS);db.close()}
    private fun unanswered(){reached.countDown();check(answer.await(20,TimeUnit.SECONDS)){"The test never answered"}}
    private fun isClosing(body:JsonObject)=body.toString().contains("weeklyOutcomesByWeek")
    private fun repository(waitAtCommit:Boolean)=GymRepository(auth,db,CloudClient(auth,"demo-gym-sync","https://test.invalid/v1"){_,url,body,_->
        val path=url.removePrefix("https://test.invalid/v1/")
        when {
            path.endsWith(":commit") -> {
                val commit=body!!.jsonObject
                if(isClosing(commit)){closings+=commit;if(waitAtCommit)unanswered()}
                obj("commitTime" to str(time),"writeResults" to JsonArray(commit.getValue("writes").jsonArray.map{obj("updateTime" to str(time))}))
            }
            path.endsWith(":runQuery") -> {
                val history=body.toString().contains("sesiones_entrenamiento")
                val past=WireDocument("$root/users/owner/sesiones_entrenamiento/past-session",obj("userId" to text("owner"),"sessionId" to text("past-session"),
                    "fecha" to timestamp(Instant.now().minus(8,ChronoUnit.DAYS)),"ejercicios" to arrayValue(emptyList())),time)
                JsonArray(listOf(if(history)obj("document" to past.raw(),"readTime" to str(time)) else obj("readTime" to str(time))))
            }
            path.endsWith("/sync_protocol") -> WireDocument(path,obj("version" to int(1),"epoch" to text("gym-sync-v1-2026-11")),time).raw()
            path.endsWith("/session_revision") -> WireDocument(path,obj("revision" to int(1),"lastSessionId" to text("past-session")),time).raw()
            path.endsWith("/user_preferences") -> {
                // The second reading already belongs to closing the weeks.
                if(preferenceReads.incrementAndGet()==2 && !waitAtCommit)unanswered()
                WireDocument(path,obj("weeklyTargetBaselineSessions" to int(3)),time).raw()
            }
            else -> throw ApiFailure(404,"NOT_FOUND","missing")
        }
    })
    /** The same call as the "Save workout" button, with a real unfinished draft. */
    private fun saveWhileUnanswered(repo:GymRepository):String {
        val timer=RestTimer(RuntimeEnvironment.getApplication(),auth,db).also{it.channels()}
        val routine=WireDocument("$root/users/owner/routines/r",obj("name" to text("Test"),"exercises" to arrayValue(listOf(mapValue(
            obj("name" to text("Squat"),"type" to text("strength"),"sets" to int(1)))))))
        db.saveDraft("owner",Capture.editSet(Capture.editSet(Capture.start("owner",routine),0,0,"weight","12.5"),0,0,"reps","8"))
        val id=db.draft("owner")!!.getValue("captureId").jsonPrimitive.content
        val scope=auth.scope();val syncing=worker.submit<String?>{runBlocking{repo.refresh(scope)}}
        assertTrue("The weeks were never closed",reached.await(10,TimeUnit.SECONDS))
        runBlocking{withTimeout(5000){repo.queueCapture(scope,id,timer)}}
        assertEquals(id,db.pending("owner").single().id)
        answer.countDown();assertNull(syncing.get(10,TimeUnit.SECONDS))
        return id
    }
    @Test fun `a workout is saved while closing past weeks waits for the server`() {
        val id=saveWhileUnanswered(repository(waitAtCommit=true))
        assertEquals(id,db.pending("owner").single().id);assertEquals(1,closings.size)
    }
    @Test fun `a workout saved meanwhile is counted before any past week closes`() {
        val id=saveWhileUnanswered(repository(waitAtCommit=false))
        assertEquals(id,db.pending("owner").single().id);assertTrue(closings.isEmpty())
    }
}
