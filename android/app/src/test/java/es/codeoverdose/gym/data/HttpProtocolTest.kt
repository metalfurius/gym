package es.codeoverdose.gym.data

import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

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
}
