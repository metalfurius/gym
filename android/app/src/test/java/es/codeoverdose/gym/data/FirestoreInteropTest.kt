package es.codeoverdose.gym.data

import android.app.Application
import es.codeoverdose.gym.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.*
import java.net.Proxy

/** Real REST + SQLite + existing web editor + unchanged security rules, local only.
 * The emulator is a required fixture, never an optional/skipped test dependency. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=Application::class)
class FirestoreInteropTest {
    private lateinit var uid:String
    private lateinit var auth:AuthStore
    private lateinit var db:GymDatabase
    private lateinit var cloud:CloudClient
    private lateinit var repo:GymRepository
    private val week get()=weekKey(LocalDate.now())
    private fun peer(action:String,id:String=week,value:String=""):JsonElement {
        val root=File(requireNotNull(System.getProperty("gym.repositoryRoot")))
        val process=ProcessBuilder("node","tests/firestore/android-web-peer.mjs",action,uid,id,value)
            .directory(root).redirectError(ProcessBuilder.Redirect.INHERIT).apply {
                environment()["FIRESTORE_EMULATOR_HOST"]="127.0.0.1:8189"
            }.start()
        val output=process.inputStream.bufferedReader().readText()
        check(process.waitFor(90,TimeUnit.SECONDS)) { process.destroyForcibly();"Local web peer timed out" }
        check(process.exitValue()==0) { "Local web peer failed: $action (see stderr)" }
        return json.parseToJsonElement(output)
    }
    @Before fun setup() {
        uid="android-test-${newId()}"
        val token=peer("seed").jsonObject.getValue("token").jsonPrimitive.content
        auth=AuthStore(object:CredentialVault {
            override fun read()=Account(uid,"emulator@example.invalid",token,"test-only",Long.MAX_VALUE)
            override fun write(value:Account){};override fun clear(){}
        })
        val context=RuntimeEnvironment.getApplication();context.deleteDatabase("gym-native-v1.db");db=GymDatabase(context)
        cloud=CloudClient(auth,"demo-gym-sync","http://127.0.0.1:8189/v1")
        repo=GymRepository(auth,db,cloud)
    }
    @After fun close(){if(::db.isInitialized)db.close()}
    private fun fields(id:String)=obj("userId" to text(uid),"sessionId" to text(id),"nombreEntrenamiento" to text("Native"),
        "fecha" to timestamp(Instant.now()),"unknown" to mapValue(obj("exact" to int(Long.MAX_VALUE),"nanos" to timestamp(Instant.parse("2026-12-01T10:00:00.123456789Z")))),
        "ejercicios" to arrayValue(emptyList()))
    private suspend fun created():WireDocument {
        val id=newId();repo.queueSession(auth.scope(),id,fields(id));repo.sync(auth.scope())
        assertTrue(db.pending(uid).isEmpty());return requireNotNull(cloud.get(auth.scope(),"sesiones_entrenamiento/$id"))
    }
    private fun label(value:String)=JsonArray(listOf(obj("field" to str("label"),"value" to str(value))))
    @Test fun `native create cold replay web edit native read and delete tombstone interoperate`()=runBlocking {
        val scope=auth.scope();val id=newId();val original=fields(id)
        repo.queueSession(scope,id,original)
        db.close();db=GymDatabase(RuntimeEnvironment.getApplication());repo=GymRepository(auth,db,cloud)
        repo.sync(scope)
        assertEquals(id,peer("read",id).jsonObject.getValue("name").jsonPrimitive.content.substringAfterLast('/'))
        val stored=requireNotNull(cloud.get(scope,"sesiones_entrenamiento/$id"))
        peer("edit",id,"From actual web editor")
        val edited=requireNotNull(cloud.get(scope,"sesiones_entrenamiento/$id"))
        assertEquals("From actual web editor",edited.fields.string("nombreEntrenamiento"))
        // Firestore stores timestamps at microsecond precision; preserve its
        // acknowledged baseline, rather than reconstructing discarded nanos.
        assertEquals(stored.fields["unknown"],edited.fields["unknown"])
        repo.deleteSession(scope,id);repo.sync(scope)
        assertNull(cloud.get(scope,"sesiones_entrenamiento/$id"))
        repo.queueSession(scope,id,original);repo.sync(scope)
        assertNull(cloud.get(scope,"sesiones_entrenamiento/$id"));assertTrue(db.pending(uid).isEmpty())
        assertNotNull(cloud.get(scope,"session_mutations/$id/receipts/delete"))
    }
    @Test fun `native edit chain receipts match web contract and preserve unknown fields`()=runBlocking {
        val original=created();repo.editSession(auth.scope(),original,label("First native"))
        val projected=repo.sessions(uid).single()
        repo.editSession(auth.scope(),projected,label("Second native"))
        val queued=db.pending(uid);assertEquals(2,queued.size)
        repo.sync(auth.scope());assertTrue(db.pending(uid).isEmpty())
        val current=requireNotNull(cloud.get(auth.scope(),"sesiones_entrenamiento/${original.id}"))
        assertEquals("Second native",current.fields.string("nombreEntrenamiento"));assertEquals(original.fields["unknown"],current.fields["unknown"])
        for(op in queued){val receipt=requireNotNull(cloud.get(auth.scope(),"session_edits/${op.id}"));assertEquals(hash(op.payload),receipt.fields.string("intentHash"));assertEquals("applied",receipt.fields.string("status"))}
        assertEquals("Second native",peer("read",original.id).jsonObject.getValue("fields").jsonObject.string("nombreEntrenamiento"))
    }
    @Test fun `concurrent web edit retains native parent conflict and never sends dependent child`()=runBlocking {
        val original=created();repo.editSession(auth.scope(),original,label("Queued parent"))
        repo.editSession(auth.scope(),repo.sessions(uid).single(),label("Queued child"))
        val operations=db.pending(uid);peer("edit",original.id,"Concurrent web")
        repo.sync(auth.scope())
        assertEquals(listOf("conflict","dependency"),db.pending(uid).map{it.status})
        assertNull(cloud.get(auth.scope(),"session_edits/${operations.last().id}"))
        assertEquals("Concurrent web",cloud.get(auth.scope(),"sesiones_entrenamiento/${original.id}")!!.fields.string("nombreEntrenamiento"))
        assertEquals("Concurrent web",repo.sessions(uid).single().fields.string("nombreEntrenamiento"))
    }
    @Test fun `opened projected baseline retains predecessor after its acknowledgement`()=runBlocking {
        val original=created();repo.editSession(auth.scope(),original,label("Parent"))
        val opened=repo.sessions(uid).single();val parent=db.pending(uid).single().id
        repo.sync(auth.scope());repo.editSession(auth.scope(),opened,label("Child opened before acknowledgement"))
        assertEquals(parent,db.pending(uid).single().parent)
        repo.sync(auth.scope());assertTrue(db.pending(uid).isEmpty())
        assertEquals("Child opened before acknowledgement",repo.sessions(uid).single().fields.string("nombreEntrenamiento"))
    }
    @Test fun `parent queued after opening baseline cannot be silently assigned`()=runBlocking {
        val opened=created();repo.editSession(auth.scope(),opened,label("Parent from another form"))
        assertTrue(runCatching{repo.editSession(auth.scope(),opened,label("Stale form"))}.isFailure)
        assertEquals(1,db.pending(uid).size)
    }
    @Test fun `deleted conflicted parent and child never resurrect a history row`()=runBlocking {
        val original=created();repo.editSession(auth.scope(),original,label("Parent"))
        repo.editSession(auth.scope(),repo.sessions(uid).single(),label("Child"))
        val counter=requireNotNull(cloud.get(auth.scope(),"app_data/session_revision"))
        cloud.transaction(auth.scope()) {
            val current=requireNotNull(get("sesiones_entrenamiento/${original.id}"))
            delete("sesiones_entrenamiento/${original.id}",current)
            set("app_data/session_revision",obj("revision" to int(counter.fields.long("revision")+1),"lastSessionId" to text(original.id)),counter)
            set("session_mutations/${original.id}/receipts/delete",obj("sessionId" to text(original.id),"kind" to text("delete"),"changed" to bool(true),"revision" to int(counter.fields.long("revision")+1)),null)
        }
        repo.refresh(auth.scope())
        assertTrue(repo.sessions(uid).isEmpty());assertEquals(listOf("conflict","dependency"),db.pending(uid).map{it.status})
    }
    @Test fun `verified cloud backup survives optional local cache write failure`()=runBlocking {
        created()
        db.writableDatabase.execSQL("CREATE TRIGGER fail_backup BEFORE INSERT ON local_state WHEN NEW.key LIKE 'backup.%' BEGIN SELECT RAISE(ABORT,'cache unavailable'); END")
        val export=json.parseToJsonElement(repo.exportBackup(auth.scope(),true)).jsonObject
        assertEquals(JsonPrimitive(true),export["complete"])
        assertEquals(1,export.getValue("collections").jsonObject.getValue("sesiones_entrenamiento").jsonObject.getValue("count").jsonPrimitive.int)
        assertNull(db.local("backup.$uid"))
    }
    @Test fun `weekly update preserves metadata added by web after native enqueue`()=runBlocking {
        val scope=auth.scope();repo.refresh(scope);repo.changeTarget(scope,4)
        peer("metadata")
        repo.sync(scope);assertTrue(db.pending(uid).isEmpty())
        val prefs=requireNotNull(cloud.get(scope,"app_data/user_preferences"))
        val record=prefs.fields["weeklyTargetsByWeek"].fields()[week].fields()
        assertEquals(4L,record.long("targetSessions"));assertEquals("new",record.string("futureMetadata"))
        assertEquals(bool(true),record["newlyAdded"].fields()["retained"])
    }
    @Test fun `empty account never freezes past before its first backdated workout`()=runBlocking {
        val scope=auth.scope();repo.refresh(scope)
        assertTrue(cloud.get(scope,"app_data/user_preferences")!!.fields["weeklyOutcomesByWeek"].fields().isEmpty())
        val past=LocalDate.now().minusWeeks(1);val id=newId()
        repo.queueSession(scope,id,Capture.quick(uid,"First backdated workout","Synthetic first workout note",past.atTime(12,0).atZone(java.time.ZoneId.systemDefault()).toInstant(),id))
        repo.refresh(scope)
        val previous=cloud.get(scope,"app_data/user_preferences")!!.fields["weeklyOutcomesByWeek"].fields()[weekKey(past)].fields()
        assertEquals(1L,previous.long("sessionCount"))
    }
    @Test fun `foreign owner cannot read authenticated native sessions`()=runBlocking {
        val current=created()
        // Direct global path does not inherit the current user's collection scope.
        val other=runCatching{cloud.get(auth.scope(),"users/android-test-other/sesiones_entrenamiento/${current.id}",global=true)}.exceptionOrNull()
        assertTrue(other is ApiFailure && other.status==403)
    }
    @Test fun `lost accepted commit response replays same durable identity without duplicate`()=runBlocking {
        val proxy=MockWebServer();val transport=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()
        var dropped=false
        proxy.dispatcher=object:Dispatcher(){override fun dispatch(request:RecordedRequest):MockResponse {
            val path=requireNotNull(request.path)
            require(path.startsWith("/v1/projects/demo-gym-sync/"))
            val body=request.body.readUtf8();val method=requireNotNull(request.method)
            val forwarded=Request.Builder().url("http://127.0.0.1:8189$path")
                .header("Authorization",requireNotNull(request.getHeader("Authorization")))
                .method(method,if(method=="GET")null else body.toRequestBody("application/json".toMediaType())).build()
            transport.newCall(forwarded).execute().use { response ->
                val acknowledgement=response.body!!.string()
                if(!dropped && response.isSuccessful && path.endsWith(":commit") && body.contains("session_mutations/")) {
                    dropped=true;return MockResponse().setResponseCode(503).setBody("lost acknowledgement")
                }
                return MockResponse().setResponseCode(response.code).setBody(acknowledgement)
            }
        }}
        proxy.start()
        try {
            val uncertain=GymRepository(auth,db,CloudClient(auth,"demo-gym-sync",proxy.url("/v1/").toString()))
            val id=newId();uncertain.queueSession(auth.scope(),id,fields(id))
            assertTrue(runCatching{uncertain.sync(auth.scope())}.isFailure);assertTrue(dropped)
            assertEquals(id,db.pending(uid).single().id)
            assertEquals(1L,cloud.get(auth.scope(),"app_data/session_revision")!!.fields.long("revision"))
            repo.sync(auth.scope())
            assertTrue(db.pending(uid).isEmpty());assertEquals(1,cloud.list(auth.scope(),"sesiones_entrenamiento").size)
            assertEquals(1L,cloud.get(auth.scope(),"app_data/session_revision")!!.fields.long("revision"))
        } finally {proxy.shutdown();transport.connectionPool.evictAll();transport.dispatcher.executorService.shutdown()}
    }
}
