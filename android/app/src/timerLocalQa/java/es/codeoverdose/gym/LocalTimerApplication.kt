package es.codeoverdose.gym

import android.content.Context
import android.net.ConnectivityManager
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.ui.RestAnchorTraceSink
import es.codeoverdose.gym.ui.RestAnchorTraceEvent
import es.codeoverdose.gym.ui.RestAnchorTraceSnapshot
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicLong

/** Only this separately installed, opt-in debug variant can use these routes.
 * Both the effective project and API key are demo-only. No production mode,
 * DNS address, redirects, proxy, alternate endpoint, or fallback exists. */
internal object LocalTimerRoute {
    const val project="demo-gym-sync"
    const val key="gym-local-timer-qa"
    const val firestore="http://127.0.0.1:8189/v1"
    private const val auth="http://127.0.0.1:9099"
    private const val root="/v1/projects/demo-gym-sync/databases/(default)/documents"
    private val uid="[A-Za-z0-9_-]{20,128}"
    private val id="[A-Za-z0-9_-]{1,128}"
    private val collection="(?:routines/$id|sesiones_entrenamiento/$id|session_mutations/$id/receipts/(?:create|delete)|session_edits/$id|session_edit_heads/$id|app_data/(?:sync_protocol|session_revision|user_preferences(?:/weekly_operations/$id)?))"
    fun authRoute(source:String,refresh:Boolean=false):String {
        val uri=URI(source)
        require(uri.scheme=="https" && uri.rawUserInfo==null && uri.rawFragment==null && uri.port==-1 && uri.rawQuery=="key=$key")
        val prefix=if(refresh){
            require(uri.rawAuthority=="securetoken.googleapis.com" && uri.rawPath=="/v1/token")
            "securetoken.googleapis.com"
        }else{
            require(uri.rawAuthority=="identitytoolkit.googleapis.com" && uri.rawPath in listOf("/v1/accounts:signUp","/v1/accounts:signInWithPassword"))
            "identitytoolkit.googleapis.com"
        }
        return "$auth/$prefix${uri.rawPath}?key=$key"
    }
    fun checked(method:String,value:String):URI {
        val uri=URI(value)
        require(uri.scheme=="http" && uri.host=="127.0.0.1" && uri.rawUserInfo==null && uri.rawFragment==null)
        require(uri.rawAuthority=="127.0.0.1:${uri.port}" && uri.rawPath==uri.path)
        when(uri.port){
            9099->require(method=="POST" && uri.rawQuery=="key=$key" && uri.rawPath in listOf(
                "/identitytoolkit.googleapis.com/v1/accounts:signUp","/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword","/securetoken.googleapis.com/v1/token"))
            8189->{
                require(uri.rawQuery==null)
                val suffix=uri.rawPath.removePrefix(root)
                require(uri.rawPath.startsWith(root) && when(method){
                    "GET"->suffix in listOf("/runtime_config/sync_protocol","/runtime_config/saved_edit_protocol") ||
                        Regex("/users/$uid/$collection").matches(suffix)
                    "POST"->suffix==":commit" || Regex("/users/$uid:runQuery").matches(suffix)
                    else->false
                })
            }
            else->error("Local timer QA port denied")
        }
        return uri
    }
    private val opened=AtomicLong()
    fun openCount():Long=opened.get()
    fun connection(method:String,value:String):HttpURLConnection {
        val url=checked(method,value).toURL()
        opened.incrementAndGet()
        return (url.openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply { instanceFollowRedirects=false }
    }
}

private class LocalTimerWire(private val context:Context):AuthTransport {
    private fun open(method:String,value:String,observedSignup:Boolean=false):HttpURLConnection {
        LocalTimerRoute.checked(method,value)
        if(observedSignup)LocalFixtureSignupTrace.openRouteChecked()
        // ADB reverse can remain reachable during real airplane mode. Enforce
        // only this local transport's actual Android connectivity condition;
        // do not claim live radio isolation or modify the clock/production app.
        val activeNetwork=context.getSystemService(ConnectivityManager::class.java).activeNetwork
        if(observedSignup)LocalFixtureSignupTrace.network(activeNetwork!=null)
        if(activeNetwork==null)
            throw ApiFailure(0,"UNAVAILABLE","Sin conexión. Tus cambios se conservan en este dispositivo.")
        val before=if(observedSignup)LocalTimerRoute.openCount() else null
        if(observedSignup)LocalFixtureSignupTrace.connectionCallEntered()
        try{return LocalTimerRoute.connection(method,value).also{if(observedSignup)LocalFixtureSignupTrace.connectionReturned()}}
        finally{if(before!=null)LocalFixtureSignupTrace.connectionCallFinished(LocalTimerRoute.openCount()-before)}
    }
    override fun json(url:String,body:JsonObject):JsonObject {
        val observing=LocalFixtureSignupTrace.request(LocalFixtureSignupTrace.WireKind.AUTH_JSON)
        var failure:Throwable?=null
        try{
            val route=LocalTimerRoute.authRoute(url)
            if(observing)LocalFixtureSignupTrace.routeChecked(
                route=="http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=${LocalTimerRoute.key}")
            return Http.sendUsingConnection("POST",route,body,null){open("POST",it,observing)} as JsonObject
        }catch(e:Throwable){failure=e;throw e}
        finally{if(observing)LocalFixtureSignupTrace.wireFinished(failure)}
    }
    override fun refresh(url:String,token:String):JsonObject {
        LocalFixtureSignupTrace.request(LocalFixtureSignupTrace.WireKind.REFRESH)
        val route=LocalTimerRoute.authRoute(url,refresh=true)
        return Http.sendFormUsingConnection(route,"grant_type=refresh_token&refresh_token="+URLEncoder.encode(token,"UTF-8")){open("POST",it)} as JsonObject
    }
    fun firestore(method:String,url:String,body:JsonElement?,token:String?):JsonElement {
        LocalFixtureSignupTrace.request(LocalFixtureSignupTrace.WireKind.FIRESTORE)
        check(token!=null && url.startsWith(LocalTimerRoute.firestore+"/"))
        LocalTimerRoute.checked(method,url)
        return Http.sendUsingConnection(method,url,body,token){open(method,it)}
    }
}

class LocalTimerApplication:GymApplication(),RestAnchorTraceSink {
    private var traceArmed=false
    private val anchorTrace=ArrayList<RestAnchorTraceEvent>(32)
    private var omittedAnchorEvents=0
    @Synchronized override fun beginRestAnchorTrace(){
        check(BuildConfig.LOCAL_TIMER_QA && packageName=="es.codeoverdose.gym.timerqa" && !traceArmed)
        anchorTrace.clear();omittedAnchorEvents=0;traceArmed=true
    }
    @Synchronized override fun recordRestAnchorTrace(event:RestAnchorTraceEvent){
        if(!traceArmed || anchorTrace.lastOrNull()==event)return
        if(anchorTrace.size<32)anchorTrace.add(event)
        else {anchorTrace[31]=event;omittedAnchorEvents++}
    }
    @Synchronized override fun endRestAnchorTrace():RestAnchorTraceSnapshot {
        check(traceArmed)
        traceArmed=false
        return RestAnchorTraceSnapshot(anchorTrace.toList(),omittedAnchorEvents).also{anchorTrace.clear();omittedAnchorEvents=0}
    }
    private val wire by lazy{LocalTimerWire(this)}
    override fun createAuth():AuthStore {
        check(BuildConfig.DEBUG && BuildConfig.LOCAL_TIMER_QA && BuildConfig.BUILD_TYPE=="timerLocalQa" && packageName=="es.codeoverdose.gym.timerqa" &&
            BuildConfig.FIREBASE_PROJECT==LocalTimerRoute.project && BuildConfig.FIREBASE_API_KEY==LocalTimerRoute.key)
        // Same encrypted vault implementation, separate app UID/keystore/data.
        return AuthStore(this,wire)
    }
    override fun createCloud(auth:AuthStore)=CloudClient(auth,LocalTimerRoute.project,LocalTimerRoute.firestore,wire::firestore)
}
