package es.codeoverdose.gym

import es.codeoverdose.gym.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.json.*

/** Passive observation only for the fresh, account-null local fixture signup.
 * No networking, identities, URLs, payloads, exception messages or raw classes
 * retained. The existing counter counts connection-object attempts, not TCP. */
internal object LocalFixtureSignupTrace {
    private enum class Network { NOT_OBSERVED, PRESENT, ABSENT }
    internal enum class WireKind { AUTH_JSON, REFRESH, FIRESTORE }
    private data class Attempt(
        val baseline:Long, var requests:Int=0, var invalid:Boolean=false,
        var exactSignup:Boolean=false, var openRouteChecked:Boolean=false,
        var network:Network=Network.NOT_OBSERVED, var connectionCallEntered:Boolean=false,
        var connectionCallDelta:Long?=null, var connectionReturned:Boolean=false,
        var wireOutcome:JsonObject?=null
    )
    private var active:Attempt?=null

    @Synchronized fun begin(){
        if(!BuildConfig.LOCAL_TIMER_QA)return
        active?.let{it.invalid=true;return}
        active=Attempt(LocalTimerRoute.openCount())
    }
    // Return true only to the initial AUTH_JSON call. A wrong kind or second
    // request proves ambiguity; retain no identity and never alter transport.
    @Synchronized fun request(kind:WireKind):Boolean {
        val a=active?:return false
        a.requests=(a.requests+1).coerceAtMost(2)
        if(a.requests!=1 || kind!=WireKind.AUTH_JSON){a.invalid=true;return false}
        return true
    }
    @Synchronized fun routeChecked(exactSignup:Boolean) {
        active?.let{a->
            if(!exactSignup || a.exactSignup)a.invalid=true
            a.exactSignup=exactSignup
        }
    }
    @Synchronized fun openRouteChecked(){
        active?.let{a->if(!a.exactSignup || a.openRouteChecked)a.invalid=true;a.openRouteChecked=true}
    }
    @Synchronized fun network(present:Boolean){
        active?.let{a->
            if(!a.openRouteChecked || a.network!=Network.NOT_OBSERVED)a.invalid=true
            a.network=if(present)Network.PRESENT else Network.ABSENT
        }
    }
    @Synchronized fun connectionCallEntered(){
        active?.let{a->
            if(a.network!=Network.PRESENT || a.connectionCallEntered)a.invalid=true
            a.connectionCallEntered=true
        }
    }
    @Synchronized fun connectionReturned(){
        active?.let{a->if(!a.connectionCallEntered || a.connectionReturned)a.invalid=true;a.connectionReturned=true}
    }
    @Synchronized fun connectionCallFinished(delta:Long){
        active?.let{a->
            if(!a.connectionCallEntered || a.connectionCallDelta!=null || delta !in 0L..1L)a.invalid=true
            a.connectionCallDelta=delta
        }
    }
    @Synchronized fun wireFinished(failure:Throwable?){
        active?.let{a->if(a.wireOutcome!=null)a.invalid=true;a.wireOutcome=outcome(failure)}
    }
    @Synchronized fun end():JsonObject? {
        val a=active?:return null
        active=null
        val delta=LocalTimerRoute.openCount()-a.baseline
        val valid=a.requests==1 && !a.invalid && delta in 0L..1L && a.wireOutcome!=null &&
            a.connectionCallEntered==(a.connectionCallDelta!=null) && delta==(a.connectionCallDelta?:0L) &&
            (!a.connectionCallEntered || a.network==Network.PRESENT) &&
            (!a.connectionReturned || a.connectionCallEntered && delta==1L) &&
            (delta==0L || a.network==Network.PRESENT && a.openRouteChecked && a.exactSignup) &&
            (a.network!=Network.ABSENT || delta==0L && !a.connectionReturned)
        return obj("valid" to JsonPrimitive(valid),"requestCount" to JsonPrimitive(a.requests),
            "exactSignupRoute" to JsonPrimitive(a.exactSignup),"openRouteChecked" to JsonPrimitive(a.openRouteChecked),
            "networkGate" to str(a.network.name),
            "connectionAttemptDelta" to (if(delta in 0L..1L)JsonPrimitive(delta) else JsonNull),
            "connectionCallEntered" to JsonPrimitive(a.connectionCallEntered),
            "connectionCallDelta" to (a.connectionCallDelta?.takeIf{it in 0L..1L}?.let{JsonPrimitive(it)}?:JsonNull),
            "connectionObjectReturned" to JsonPrimitive(a.connectionReturned),
            "wireOutcome" to (a.wireOutcome?:JsonNull))
    }
    fun outcome(failure:Throwable?):JsonObject {
        val kind=when(failure){
            null->"NONE"
            is ApiFailure->"API_FAILURE"
            is TimeoutCancellationException->"TIMEOUT"
            is CancellationException->"CANCELLATION"
            is java.net.SocketTimeoutException->"IO_TIMEOUT"
            is java.io.IOException->"IO"
            is SecurityException->"SECURITY"
            is IllegalArgumentException->"ILLEGAL_ARGUMENT"
            is IllegalStateException->"ILLEGAL_STATE"
            is AssertionError->"ASSERTION"
            else->"OTHER"
        }
        val api=failure as? ApiFailure
        val allowedRpc=setOf("UNAVAILABLE","INVALID_ACK","DEADLINE_EXCEEDED","UNAUTHENTICATED",
            "PERMISSION_DENIED","ABORTED","FAILED_PRECONDITION","INVALID_ARGUMENT","NOT_FOUND","ALREADY_EXISTS",
            "RESOURCE_EXHAUSTED","INTERNAL","UNKNOWN","EMAIL_EXISTS","INVALID_EMAIL","WEAK_PASSWORD",
            "OPERATION_NOT_ALLOWED","TOO_MANY_ATTEMPTS_TRY_LATER","INVALID_LOGIN_CREDENTIALS","INVALID_PASSWORD","EMAIL_NOT_FOUND")
        return obj("kind" to str(kind),
            "status" to (api?.status?.takeIf{it==0 || it in 100..599}?.let{JsonPrimitive(it)}?:JsonNull),
            "rpc" to (api?.rpc?.takeIf{it in allowedRpc}?.let(::str)?:JsonNull))
    }
}
