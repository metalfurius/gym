package es.codeoverdose.gym.data

import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class HttpProtocolTest {
    private fun account()=AuthStore(object:CredentialVault {
        var value:Account?=Account("owner","test@example.invalid","fake-test-token","fake-test-refresh",Long.MAX_VALUE)
        override fun read()=value;override fun write(value:Account){this.value=value};override fun clear(){value=null}
    })
    private fun serve(body:String,status:Int=200,action:suspend(CloudClient,AuthStore)->Unit)=runBlocking {
        val server=MockWebServer()
        server.dispatcher=object:Dispatcher(){override fun dispatch(request:RecordedRequest)=MockResponse().setResponseCode(status).setBody(body)}
        server.start()
        try{val auth=account();action(CloudClient(auth,"demo-gym-sync",server.url("/v1/").toString()),auth)}finally{server.shutdown()}
    }
    @Test fun `malformed and incomplete commit acknowledgements never report success`() {
        for(body in listOf("not-json","", "{}","{\"commitTime\":\"2026-12-01T10:00:00Z\",\"writeResults\":[]}")) serve(body){cloud,auth->
            val write=obj("update" to obj("name" to str(cloud.name(auth.scope(),"routines/r")),"fields" to obj("name" to text("routine"))))
            assertTrue("Must retain on invalid ack $body",runCatching{cloud.commit(auth.scope(),listOf(write))}.isFailure)
        }
    }
    @Test fun `empty query requires valid readTime and array envelope`() {
        for(body in listOf("{}","[]","[{\"document\":{}}]"))serve(body){cloud,auth->assertTrue(runCatching{cloud.list(auth.scope(),"routines")}.isFailure)}
        serve("[{\"readTime\":\"2026-12-01T10:00:00Z\"}]"){cloud,auth->assertTrue(cloud.list(auth.scope(),"routines").isEmpty())}
    }
    @Test fun `document name and malformed fields are rejected`() {
        for(body in listOf("{\"name\":\"projects/demo-gym-sync/databases/(default)/documents/users/other/routines/r\",\"updateTime\":\"2026-12-01T10:00:00Z\",\"fields\":{}}",
            "{\"name\":\"projects/demo-gym-sync/databases/(default)/documents/users/owner/routines/r\",\"updateTime\":\"2026-12-01T10:00:00Z\",\"fields\":[]}"))serve(body){cloud,auth->assertTrue(runCatching{cloud.get(auth.scope(),"routines/r")}.isFailure)}
    }
    @Test fun `non-json HTTP rejection is still a rejection`() {
        serve("denied",403){cloud,auth->val failure=runCatching{cloud.get(auth.scope(),"routines/r")}.exceptionOrNull();assertTrue(failure is ApiFailure);assertEquals(403,(failure as ApiFailure).status)}
    }
    @Test fun `client transaction verifies all reads and retries compare-and-set without server transaction RPC`()=runBlocking {
        val server=MockWebServer();val attempts=AtomicInteger();val reductions=AtomicInteger()
        val commits=mutableListOf<JsonObject>();val paths=mutableListOf<String>()
        val root="projects/demo-gym-sync/databases/(default)/documents"
        server.dispatcher=object:Dispatcher(){override fun dispatch(request:RecordedRequest):MockResponse {
            val path=request.path!!;paths+=path
            if(path.endsWith(":commit")) {
                val body=json.parseToJsonElement(request.body.readUtf8()).jsonObject;commits+=body
                if(attempts.getAndIncrement()==0)return MockResponse().setResponseCode(400).setBody("{\"error\":{\"status\":\"FAILED_PRECONDITION\"}}")
                val results=body.getValue("writes").jsonArray.map{obj("updateTime" to str("2026-12-02T10:00:00Z"))}
                return MockResponse().setBody(obj("commitTime" to str("2026-12-02T10:00:00Z"),"writeResults" to JsonArray(results)).toString())
            }
            if(path.endsWith("/routines/missing"))return MockResponse().setResponseCode(404).setBody("{}")
            if(request.method!="GET")return MockResponse().setResponseCode(403).setBody("{\"error\":{\"status\":\"PERMISSION_DENIED\"}}")
            val name=path.removePrefix("/v1/")
            val time=if(attempts.get()==0)"2026-12-01T10:00:00Z" else "2026-12-01T11:00:00Z"
            val fields=if(path.endsWith("session_revision"))obj("revision" to int(4L+attempts.get()))else obj("version" to int(1))
            return MockResponse().setBody(WireDocument(name,fields,time).raw().toString())
        }}
        server.start()
        try {
            val auth=account();val cloud=CloudClient(auth,"demo-gym-sync",server.url("/v1/").toString())
            val revision=cloud.transaction(auth.scope()) {
                reductions.incrementAndGet()
                get("runtime_config/sync_protocol",global=true)
                val counter=get("app_data/session_revision")!!
                get("routines/missing")
                val prefs=get("app_data/user_preferences")!!
                set("app_data/user_preferences",prefs.fields.with("newValue" to int(2)),prefs)
                counter.fields.long("revision")
            }
            assertEquals(5L,revision);assertEquals(2,reductions.get());assertEquals(2,commits.size)
            assertTrue(paths.none{it.endsWith(":beginTransaction")||it.endsWith(":rollback")})
            for((index,body) in commits.withIndex()) {
                assertFalse(body.containsKey("transaction"))
                val writes=body.getValue("writes").jsonArray.map{it.jsonObject}
                assertEquals(4,writes.size)
                val verify=writes.filter{it.containsKey("verify")}.associateBy{it.getValue("verify").jsonPrimitive.content}
                assertEquals(setOf("$root/runtime_config/sync_protocol","$root/users/owner/app_data/session_revision","$root/users/owner/routines/missing"),verify.keys)
                assertEquals(JsonPrimitive(false),verify.getValue("$root/users/owner/routines/missing").getValue("currentDocument").jsonObject["exists"])
                assertEquals(if(index==0)"2026-12-01T10:00:00Z" else "2026-12-01T11:00:00Z",verify.getValue("$root/users/owner/app_data/session_revision").getValue("currentDocument").jsonObject["updateTime"].contentOrNull())
            }
        } finally {server.shutdown()}
    }
}
