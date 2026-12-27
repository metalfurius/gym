package es.codeoverdose.gym.data

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class AuthRaceTest {
    private class GateVault(initial:Account?):CredentialVault {
        @Volatile var stored=initial;val entered=CountDownLatch(1);val release=CountDownLatch(1)
        override fun read()=stored
        override fun write(value:Account){entered.countDown();check(release.await(5,TimeUnit.SECONDS));stored=value}
        override fun clear(){stored=null}
    }
    private val transport=object:AuthTransport {
        override fun json(url:String,body:JsonObject)=obj("localId" to str("owner"),"email" to str("test@example.invalid"),"idToken" to str("test-id"),"refreshToken" to str("test-refresh"),"expiresIn" to str("3600"))
        override fun refresh(url:String,token:String)=obj("user_id" to str("owner"),"id_token" to str("test-id-new"),"refresh_token" to str("test-refresh-new"),"expires_in" to str("3600"))
    }
    @Test fun `logout after refresh commit starts cannot be undone by stale credentials`()=runBlocking {
        val vault=GateVault(Account("owner","test@example.invalid","old","old-refresh",0));val auth=AuthStore(vault,transport){1000L}
        val refresh=async(Dispatchers.Default){auth.token(auth.scope())}
        assertTrue(vault.entered.await(5,TimeUnit.SECONDS));val loggedOut=AtomicBoolean(false)
        val logout=launch(Dispatchers.Default){auth.logout();loggedOut.set(true)}
        delay(100);assertFalse(loggedOut.get());vault.release.countDown();refresh.await();logout.join()
        assertNull(auth.account);assertNull(vault.stored)
    }
    @Test fun `logout after sign in commit starts wins the final transition`()=runBlocking {
        val vault=GateVault(null);val auth=AuthStore(vault,transport){1000L}
        val signin=async(Dispatchers.Default){auth.signIn("test@example.invalid","test-password")}
        assertTrue(vault.entered.await(5,TimeUnit.SECONDS));val logout=launch(Dispatchers.Default){auth.logout()}
        delay(100);vault.release.countDown();signin.await();logout.join()
        assertNull(auth.account);assertNull(vault.stored)
    }
    @Test fun `late refresh response after logout is discarded before vault publication`()=runBlocking {
        val entered=CountDownLatch(1);val release=CountDownLatch(1)
        val network=object:AuthTransport {
            override fun json(url:String,body:JsonObject)=transport.json(url,body)
            override fun refresh(url:String,token:String):JsonObject{entered.countDown();check(release.await(5,TimeUnit.SECONDS));return transport.refresh(url,token)}
        }
        val vault=GateVault(Account("owner","test@example.invalid","old","refresh",0));vault.release.countDown()
        val auth=AuthStore(vault,network){1000L};val old=auth.scope()
        val result=async(Dispatchers.Default){runCatching{auth.token(old)}}
        assertTrue(entered.await(5,TimeUnit.SECONDS));auth.logout();release.countDown()
        assertTrue(result.await().exceptionOrNull() is OwnerChanged);assertNull(auth.account);assertNull(vault.stored)
    }
}
