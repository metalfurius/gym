package es.codeoverdose.gym

import android.util.Base64
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.Capture
import es.codeoverdose.gym.domain.newId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Fixture setup only. The real stopwatch journey runs MainActivity in the
 * unchanged ordinary Android recomposer and its actual native clock/controls. */
@RunWith(AndroidJUnit4::class)
class LocalTimerFixtureTest {
    private val app get()=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as GymApplication
    @Test fun guardLocalTransport(){
        check(checkNativeTimerQaVenue(app))
        val policy=android.security.NetworkSecurityPolicy.getInstance()
        check(policy.isCleartextTrafficPermitted("127.0.0.1") && !policy.isCleartextTrafficPermitted("example.invalid") &&
            !policy.isCleartextTrafficPermitted("10.0.2.2"))
        val key=LocalTimerRoute.key
        val root="/v1/projects/demo-gym-sync/databases/(default)/documents"
        val valid="http://127.0.0.1:8189$root/runtime_config/sync_protocol"
        val auth="https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$key"
        val refresh="https://securetoken.googleapis.com/v1/token?key=$key"
        check(LocalTimerRoute.authRoute(auth)=="http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=$key")
        check(LocalTimerRoute.authRoute(refresh,true)=="http://127.0.0.1:9099/securetoken.googleapis.com/v1/token?key=$key")
        check(LocalTimerRoute.checked("GET",valid).port==8189)
        val opensBeforeNegative=LocalTimerRoute.openCount()
        // Both legacy default entry points must reject before URL parsing or
        // connection open. Use production-shaped paths with actual authority
        // confined to closed loopback: even a regressed guard cannot contact
        // a production host or any real project.
        val prodShapedRead="https://firestore.googleapis.com@127.0.0.1:1/v1/projects/gymm-178fb/databases/(default)/documents/runtime_config/sync_protocol"
        val prodShapedRefresh="https://securetoken.googleapis.com@127.0.0.1:1/v1/token"
        val defaultRead=runCatching{Http.send("GET",prodShapedRead)}.exceptionOrNull()
        val defaultRefresh=runCatching{Http.sendForm(prodShapedRefresh,"grant_type=refresh_token")}.exceptionOrNull()
        check(defaultRead is IllegalStateException && defaultRead.message=="Default HTTP transport denied in isolated timer QA" &&
            defaultRefresh is IllegalStateException && defaultRefresh.message==defaultRead.message)
        for(bad in listOf(auth.replace("https://","http://"),auth.replace("identitytoolkit.googleapis.com","example.invalid"),
            auth.replace("identitytoolkit.googleapis.com","identitytoolkit.googleapis.com:443"),auth.replace("identitytoolkit.googleapis.com","a@identitytoolkit.googleapis.com"),
            auth.replace("signUp","delete"),auth+"&extra=x",auth+"#fragment",auth.replace(key,"other"))){
            check(runCatching{LocalTimerRoute.authRoute(bad)}.isFailure)
        }
        for(bad in listOf(valid.replace("127.0.0.1","localhost"),valid.replace("127.0.0.1","10.0.2.2"),valid.replace("127.0.0.1","a@127.0.0.1"),
            valid.replace("8189","9099"),valid.replace("http:","https:"),valid.replace("demo-gym-sync","gymm-178fb"),
            valid.replace("/sync_protocol","/unknown"),valid.replace("/runtime_config","/%2e%2e/runtime_config"),valid+"?redirect=1",valid+"#fragment")){
            check(runCatching{LocalTimerRoute.connection("GET",bad)}.isFailure)
        }
        check(runCatching{LocalTimerRoute.connection("DELETE",valid)}.isFailure)
        check(LocalTimerRoute.openCount()==opensBeforeNegative)
        val connection=LocalTimerRoute.connection("GET",valid)
        try { check(!connection.instanceFollowRedirects && !connection.usingProxy()) } finally { connection.disconnect() }
        File(app.filesDir,"local-timer-guard.json").writeText(obj("strictLocalRoutes" to JsonPrimitive(true),"wrongRoutesDeniedBeforeOpen" to JsonPrimitive(true),
            "redirectsAndProxyDisabled" to JsonPrimitive(true),"loopbackOnlyCleartext" to JsonPrimitive(true),"defaultTransportDeniedBeforeOpen" to JsonPrimitive(true),"localVenue" to JsonPrimitive(true)).toString())
    }
    private data class FixtureOnlineSample(val index:Int,val readStartMs:Long,val observedMs:Long,
        val airplane:String,val networkPresent:Boolean,val sameNetworkAsPrevious:Boolean?) {
        fun encoded()=obj("index" to JsonPrimitive(index),"readStartMs" to JsonPrimitive(readStartMs),
            "observedMs" to JsonPrimitive(observedMs),"airplane" to str(airplane),"networkPresent" to JsonPrimitive(networkPresent),
            "sameNetworkAsPrevious" to (sameNetworkAsPrevious?.let{JsonPrimitive(it)}?:JsonNull))
    }
    // Read-only local fixture admission before generating credentials or
    // entering the single existing signup. The actual LocalTimerRoute open
    // guard remains authoritative: sampled readiness is not a request,
    // a socket proof, or a promise of availability during that later call.
    private fun awaitFixtureOnline():JsonObject {
        val started=SystemClock.elapsedRealtime()
        val manager=app.getSystemService(ConnectivityManager::class.java)
        val stable=mutableListOf<FixtureOnlineSample>()
        var previousNetwork:android.net.Network?=null
        var last:FixtureOnlineSample?=null
        var count=0
        fun receipt(ready:Boolean,elapsed:Long)=obj("state" to str(if(ready)"READY" else "TIMEOUT"),
            "deadlineMs" to JsonPrimitive(30000),"stableRequiredMs" to JsonPrimitive(500),
            "maxReadMs" to JsonPrimitive(250),"maxGapMs" to JsonPrimitive(250),"pollSleepMs" to JsonPrimitive(100),
            "elapsedMs" to JsonPrimitive(elapsed),"sampleCount" to JsonPrimitive(count),
            "stableSamples" to JsonArray(stable.map{it.encoded()}),"lastSample" to (last?.encoded()?:JsonNull))
        while(true){
            val readStart=SystemClock.elapsedRealtime()-started
            if(readStart>=30000L)return receipt(false,readStart)
            val airplane=when(Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,-1)){
                0->"OFF";1->"ON";else->"UNKNOWN"
            }
            val network=manager.activeNetwork
            val observed=SystemClock.elapsedRealtime()-started
            val sameNetwork=if(network!=null&&previousNetwork!=null)network==previousNetwork else null
            val sample=FixtureOnlineSample(count++,readStart,observed,airplane,network!=null,sameNetwork)
            previousNetwork=network;last=sample
            if(airplane!="OFF"||network==null||observed-readStart !in 0L..250L||observed>30000L){
                stable.clear()
            }else{
                val prior=stable.lastOrNull()
                if(prior==null||sameNetwork!=true||readStart<prior.observedMs||observed-prior.observedMs !in 0L..250L)
                    stable.clear()
                stable+=sample
                check(stable.size<=7)
                if(observed-stable.first().observedMs>=500L)return receipt(true,observed)
            }
            if(observed>=30000L)return receipt(false,observed)
            SystemClock.sleep(minOf(100L,30000L-observed))
        }
    }
    @Test fun prepareLocalTimerFixture()=runBlocking {
        val stages=mutableListOf<String>()
        fun stage(name:String){stages.add(name)}
        var signup:JsonObject?=null
        var onlineReadiness:JsonObject?=null
        var venueConfirmed=false
        var failure:Throwable?=null
        try{
            stage("VENUE")
            check(checkNativeTimerQaVenue(app) && app.auth.account==null)
            venueConfirmed=true
            stage("PRIVATE_FIXTURE_ABSENCE")
            val fixture=File(app.filesDir,"native-live-qa-fixture.json")
            check(!fixture.exists())
            stage("ONLINE_READINESS")
            val networkReadiness=awaitFixtureOnline()
            onlineReadiness=networkReadiness
            check(networkReadiness["state"]==str("READY")){"Initial local fixture network readiness timed out"}
            val email="gym-android-pilot-${UUID.randomUUID().toString().replace("-","")}@example.invalid"
            val password=UUID.randomUUID().toString()+UUID.randomUUID().toString()
            val created=Instant.now().toString()
            // No fake account or selected UID: actual local Auth service mints it.
            stage("PRIVATE_FIXTURE_SEED")
            fixture.writeText(obj("email" to str(email),"password" to str(password),"createdAt" to str(created)).toString())
            stage("AUTH_SIGNUP")
            check(app.auth.account==null)
            LocalFixtureSignupTrace.begin()
            try{app.auth.signIn(email,password,signup=true)}finally{signup=LocalFixtureSignupTrace.end()}
            stage("DEMO_TOKEN")
            val account=checkNotNull(app.auth.account);val scope=app.auth.scope();val uid=scope.uid
            val jwt=account.idToken.split('.')
            check(jwt.size==3 && jwt.last().isEmpty())
            val claims=json.parseToJsonElement(String(Base64.decode(jwt[1],Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),Charsets.UTF_8)).jsonObject
            check(claims["aud"].contentOrNull()==LocalTimerRoute.project && claims["sub"].contentOrNull()==uid &&
                claims["iss"].contentOrNull()=="https://securetoken.google.com/${LocalTimerRoute.project}" && account.email==email)
            stage("EMPTY_REPOSITORY")
            app.repository.refresh(scope)
            check(app.repository.sessions(uid,false).isEmpty() && app.repository.routines(uid,false).isEmpty() && app.database.pending(uid).isEmpty())
            stage("ROUTINE_SYNC")
            val routine=newId();val now=timestamp(Instant.now().truncatedTo(ChronoUnit.MICROS))
            val routineFields=obj("name" to text("APK device QA"),"exercises" to arrayValue(listOf(mapValue(obj(
                "name" to text("APK strength QA"),"type" to text("strength"),"notes" to text(""),"sets" to int(1),"reps" to text(""),
                "duration" to text(""),"executionMode" to text("two_hand"),"loadType" to text("external"))))),"createdAt" to now,"updatedAt" to now)
            app.repository.saveRoutine(scope,routine,routineFields,null);app.repository.sync(scope);app.repository.refresh(scope)
            val savedRoutine=app.repository.routines(uid,false).single();check(savedRoutine.id==routine)
            stage("SESSION_SYNC")
            val initial=Capture.start(uid,savedRoutine).with("bodyweight" to str("70"))
            val capture=initial["captureId"].contentOrNull()!!
            val draft=Capture.editSet(Capture.editSet(initial,0,0,"weight","12,5"),0,0,"reps","8")
            val fields=Capture.session(draft,Instant.now().truncatedTo(ChronoUnit.MICROS))
            app.repository.queueSession(scope,capture,fields);app.repository.sync(scope);app.repository.refresh(scope)
            val confirmed=app.repository.sessions(uid,false).single();val h=hash(encodeFields(confirmed.fields))
            check(confirmed.id==capture && h==hash(encodeFields(fields)) && app.database.pending(uid).isEmpty() && app.database.draft(uid)==null && app.timer.state()==null)
            stage("LOCAL_SETTINGS")
            app.database.setting(uid,"bodyweight","70",true);app.database.setting(uid,"rest.duration","60",true);app.database.setting(uid,"rest.default.duration","60",true)
            app.database.local("language","es");app.database.local("theme","dark")
            stage("PRIVATE_OUTPUT")
            fixture.writeText(obj("email" to str(email),"password" to str(password),"createdAt" to str(created),"uid" to str(uid),
                "routine" to str(routine),"capture" to str(capture)).toString())
            File(app.filesDir,"native-live-qa-expected.json").writeText(obj("fieldsHash" to str(h),"captureId" to str(capture),"fields" to encodeFields(fields)).toString())
            File(app.filesDir,"local-timer-fixture.json").writeText(obj("actualLocalAuth" to JsonPrimitive(true),"demoTokenScope" to JsonPrimitive(true),
                "originalSessionConfirmed" to JsonPrimitive(true),"originalHashVerified" to JsonPrimitive(true),"queueEmpty" to JsonPrimitive(true),"localVenue" to JsonPrimitive(true)).toString())
            stage("COMPLETE")
        }catch(e:Throwable){failure=e;throw e}
        finally{
            // The original failure remains authoritative; a missing receipt
            // on a passing isolated run is rejected by the host validator.
            if(venueConfirmed)runCatching{
                File(app.filesDir,"local-timer-fixture-observation.json").writeText(obj(
                    "schemaVersion" to JsonPrimitive(2),
                    "stages" to JsonArray(stages.map(::str)),
                    "outcome" to LocalFixtureSignupTrace.outcome(failure),
                    "onlineReadiness" to (onlineReadiness?:JsonNull),
                    "signup" to (signup?:JsonNull)).toString())
            }
        }
        Unit
    }
    @Test fun verifyLocalOfflineTransport()=runBlocking {
        check(checkNativeTimerQaVenue(app));val scope=app.auth.scope()
        val manager=app.getSystemService(ConnectivityManager::class.java)
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        fun shell(value:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(value)).bufferedReader().use{it.readText()}
        fun awaitNetwork(offline:Boolean){
            val started=SystemClock.elapsedRealtime()
            if(offline){
                // Local setup only: one matching sample can be a transient
                // disconnect. Require 500 ms of matching sampled state within
                // the same absolute 30 s; any failed clause resets the window.
                val readiness=LocalOfflineReadiness(started)
                while(true){
                    val readStarted=SystemClock.elapsedRealtime()
                    readiness.checkBeforeRead(readStarted)
                    // Use existing instrumentation shell access, not a new
                    // app permission. Bound the private pipe by the remaining
                    // absolute deadline, reject errors/oversized/incomplete output.
                    if(android.os.Build.VERSION.SDK_INT<31)error("Local WiFi readiness requires API 31 or later")
                    // UiAutomation runs an argv command, not an implicit shell.
                    // Send the one fixed read-only command to sh over stdin.
                    val descriptors=automation.executeShellCommandRw("sh")
                    val wifiStatus=try {
                        check(descriptors.size==2)
                        readiness.checkBeforeRead(SystemClock.elapsedRealtime())
                        android.os.ParcelFileDescriptor.AutoCloseOutputStream(descriptors[1]).use { input->
                            input.write(LocalOfflineReadiness.WIFI_SCRIPT.toByteArray(Charsets.UTF_8))
                        }
                        readiness.checkBeforeRead(SystemClock.elapsedRealtime())
                        val descriptor=descriptors[0]
                        android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input->
                            val output=java.io.ByteArrayOutputStream()
                            val buffer=ByteArray(4096)
                            val poll=android.system.StructPollfd().apply {
                                fd=descriptor.fileDescriptor
                                events=(android.system.OsConstants.POLLIN or android.system.OsConstants.POLLHUP).toShort()
                            }
                            while(true){
                                val remaining=readiness.remainingMs(SystemClock.elapsedRealtime())
                                val count=android.system.Os.poll(arrayOf(poll),remaining.toInt())
                                readiness.checkBeforeRead(SystemClock.elapsedRealtime())
                                check(count>0 && (poll.revents.toInt() and (android.system.OsConstants.POLLERR or android.system.OsConstants.POLLNVAL))==0)
                                check((poll.revents.toInt() and (android.system.OsConstants.POLLIN or android.system.OsConstants.POLLHUP))!=0)
                                val read=input.read(buffer)
                                readiness.checkBeforeRead(SystemClock.elapsedRealtime())
                                if(read<0)break
                                check(read>0 && output.size()+read<=16384)
                                output.write(buffer,0,read)
                            }
                            output.toString("UTF-8")
                        }
                    } finally {
                        // Try every close, including if setup or stdin write
                        // failed. Double-close after AutoClose streams is safe.
                        val closed=descriptors.map { runCatching{it.close()}.isSuccess }
                        check(closed.all{it}){"Local WiFi command pipe close failed"}
                    }
                    val wifiDisabled=LocalOfflineReadiness.wifiDisabled(wifiStatus)
                    // Sample airplane after the possibly slow shell read, not
                    // before it, so an old setting cannot establish readiness.
                    val airplane=Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==1
                    val networkAbsent=manager.activeNetwork==null
                    if(readiness.observe(readStarted,SystemClock.elapsedRealtime(),airplane,wifiDisabled,networkAbsent))return
                    SystemClock.sleep(readiness.sleepMs(SystemClock.elapsedRealtime()))
                }
            }
            // Preserve the existing online restore predicate and polling.
            val end=started+30000
            while(true){
                val airplane=Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)
                if(airplane==0 && manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)==true)return
                check(SystemClock.elapsedRealtime()<end);SystemClock.sleep(100)
            }
        }
        awaitNetwork(false)
        try{
            shell("cmd connectivity airplane-mode enable");shell("svc wifi disable");awaitNetwork(true)
            val before=LocalTimerRoute.openCount()
            val observations=mutableListOf<JsonObject>()
            fun observe(operation:String,started:Long,opens:Long,failure:Throwable?) {
                check(operation in setOf("AUTH_FORCE_TOKEN","REPOSITORY_REFRESH"))
                val knownStatus=setOf(0,400,401,403,404,408,409,429,500,502,503,504)
                val knownRpc=setOf("UNAVAILABLE","DEADLINE_EXCEEDED","UNAUTHENTICATED","PERMISSION_DENIED","ABORTED",
                    "FAILED_PRECONDITION","INVALID_ARGUMENT","NOT_FOUND","ALREADY_EXISTS","RESOURCE_EXHAUSTED","INTERNAL","UNKNOWN")
                // Fixed labels only: never export exception text, raw class
                // names, response bodies, tokens or fixture identities.
                val kind=when(failure){
                    null->"NONE"
                    is ApiFailure->"API_FAILURE"
                    is TimeoutCancellationException->"TIMEOUT"
                    is CancellationException->"CANCELLATION"
                    else->"OTHER"
                }
                val api=failure as? ApiFailure
                observations+=obj("operation" to str(operation),"kind" to str(kind),
                    "status" to (api?.status?.takeIf{it in knownStatus}?.let{JsonPrimitive(it)}?:JsonNull),
                    "rpc" to (api?.rpc?.takeIf{it in knownRpc}?.let(::str)?:JsonNull),
                    "statusAllowed" to JsonPrimitive(api!=null && api.status in knownStatus),
                    "rpcAllowed" to JsonPrimitive(api!=null && api.rpc in knownRpc),
                    "elapsedMs" to JsonPrimitive(SystemClock.elapsedRealtime()-started),
                    "openDelta" to JsonPrimitive(LocalTimerRoute.openCount()-opens),
                    "networkAbsent" to JsonPrimitive(manager.activeNetwork==null),
                    "sameScope" to JsonPrimitive(app.auth.isCurrent(scope.uid,scope.generation)))
            }
            val authStarted=SystemClock.elapsedRealtime();val authOpens=LocalTimerRoute.openCount()
            val authFailure=runCatching{withTimeout(5000){app.auth.token(scope,true)}}.exceptionOrNull()
            observe("AUTH_FORCE_TOKEN",authStarted,authOpens,authFailure)
            val repositoryStarted=SystemClock.elapsedRealtime();val repositoryOpens=LocalTimerRoute.openCount()
            val firestoreFailure=runCatching{withTimeout(5000){app.repository.refresh(scope)}}.exceptionOrNull()
            observe("REPOSITORY_REFRESH",repositoryStarted,repositoryOpens,firestoreFailure)
            // Persist before the unchanged assertion, including on a red
            // result. The original success-only model remains separate.
            File(app.filesDir,"local-timer-offline-observation.json").writeText(obj("schemaVersion" to JsonPrimitive(1),
                "operations" to JsonArray(observations),"networkAbsent" to JsonPrimitive(manager.activeNetwork==null),
                "openDelta" to JsonPrimitive(LocalTimerRoute.openCount()-before),
                "sameScope" to JsonPrimitive(app.auth.isCurrent(scope.uid,scope.generation))).toString())
            check(authFailure is ApiFailure && authFailure.status==0 && authFailure.rpc=="UNAVAILABLE" &&
                firestoreFailure is ApiFailure && firestoreFailure.status==0 && firestoreFailure.rpc=="UNAVAILABLE")
            check(manager.activeNetwork==null && LocalTimerRoute.openCount()==before && app.auth.isCurrent(scope.uid,scope.generation))
        }finally{
            shell("cmd connectivity airplane-mode disable");shell("svc wifi enable");awaitNetwork(false)
        }
        val beforeOnline=LocalTimerRoute.openCount()
        app.auth.token(scope,true);app.repository.refresh(scope)
        check(LocalTimerRoute.openCount()>beforeOnline && app.auth.isCurrent(scope.uid,scope.generation) && app.database.pending(scope.uid).isEmpty())
        File(app.filesDir,"local-timer-offline-model.json").writeText(obj("actualAndroidNetworkAbsent" to JsonPrimitive(true),
            "localAuthAndFirestoreDeniedBeforeConnection" to JsonPrimitive(true),"realLocalServicesRestored" to JsonPrimitive(true),
            "localTransportModelNotLiveRadioProof" to JsonPrimitive(true)).toString())
        Unit
    }

    // Attach to the independently observed receiver process only; no Activity
    // rule, no app restore, no timer operation before inspection completes.
    private fun checkDozeAttach() {
        check(checkNativeTimerQaVenue(app) &&
            InstrumentationRegistry.getArguments().getString("gymLocalDozeScenario")=="long-alarm" &&
            InstrumentationRegistry.getArguments().getString("gymLocalDozeExpectedPid")?.toIntOrNull()==android.os.Process.myPid())
        val cold=InstrumentationRegistry.getArguments().getString("gymLocalColdAlarm")
        check(cold==null || cold=="true" &&
            InstrumentationRegistry.getArguments().getString("gymLocalDozeDuration")=="180" &&
            InstrumentationRegistry.getArguments().getString("gymLocalDozeStartProbe")==null)
    }

    /** Read-only persisted-state/notification observation. Host independently
     * brackets this call on both sides, before a separate scoped discard. */
    @Test fun verifyLocalDozeDelivery() {
        checkDozeAttach()
        val expected=json.parseToJsonElement(File(app.filesDir,"native-local-doze-private.json").readText()).jsonObject
        val prior=es.codeoverdose.gym.timer.RestState.parse(expected.getValue("rest").jsonObject)
        val fixture=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
        val uid=fixture.getValue("uid").jsonPrimitive.content;val scope=app.auth.scope()
        val original=fixture.getValue("capture").jsonPrimitive.content
        val routine=fixture.getValue("routine").jsonPrimitive.content
        val originalHash=expected.getValue("originalHash").jsonPrimitive.content
        check(prior.owner==uid && scope.uid==uid && prior.capture!=original &&
            expected["originalCapture"]==str(original) && expected["routine"]==str(routine) &&
            app.auth.account?.email==fixture["email"].contentOrNull() &&
            fixture["email"].contentOrNull()?.matches(Regex("gym-android-pilot-[a-f0-9]{32}@example\\.invalid"))==true)
        val report=File(app.filesDir,"native-local-doze-delivery.json")
        check(!report.exists())
        val after=checkNotNull(app.timer.state())
        check(after==prior.copy(notified=true,scheduled=false) && prior.boot==app.timer.boot() &&
            app.timer.sample(after).expired && app.database.pending(uid).isEmpty() &&
            app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==mapOf(original to originalHash) &&
            app.repository.routines(uid,false).single().id==routine)
        val draft=checkNotNull(app.database.draft(uid))
        check(draft["captureId"]==str(prior.capture) && draft["userId"]==str(uid) &&
            draft["routineId"]==str(routine) && draft["submitted"]==JsonPrimitive(false))
        val row=draft.getValue("exercises").jsonArray[prior.exercise].jsonObject
            .getValue("sets").jsonArray[prior.set].jsonObject
        val parts=row.getValue("rest").jsonPrimitive.content.split(":")
        check(parts.size==2 && parts[0].matches(Regex("[0-9]{2,}")) && parts[1].matches(Regex("[0-9]{2}")))
        val measurement=parts[0].toLong()*60+parts[1].toLong()
        check(measurement in prior.duration-1..prior.duration+5 && parts[1].toInt()<60)
        val manager=app.getSystemService(android.app.NotificationManager::class.java)
        val alarms=manager.activeNotifications.filter{it.id==42}
        val due=expected.getValue("dueEpoch").jsonPrimitive.long
        check(alarms.size==1 && manager.activeNotifications.none{it.id==41} &&
            alarms.single().postTime-due in 0L..5000L &&
            app.getSystemService(ConnectivityManager::class.java).activeNetwork==null &&
            Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==1 &&
            app.auth.isCurrent(uid,scope.generation))
        report.writeText(obj("schemaVersion" to JsonPrimitive(1),"sameGenerationDelivered" to JsonPrimitive(true),
            "receiverProcess" to JsonPrimitive(android.os.Process.myPid()),"notificationEpoch" to JsonPrimitive(alarms.single().postTime),
            "measurementSeconds" to JsonPrimitive(measurement),"actualAndroidNetworkAbsent" to JsonPrimitive(true)).toString())
    }

    @Test fun discardLocalDozeFixture() {
        checkDozeAttach()
        val expected=json.parseToJsonElement(File(app.filesDir,"native-local-doze-private.json").readText()).jsonObject
        val prior=es.codeoverdose.gym.timer.RestState.parse(expected.getValue("rest").jsonObject)
        val fixture=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
        val uid=fixture.getValue("uid").jsonPrimitive.content;val scope=app.auth.scope()
        val original=fixture.getValue("capture").jsonPrimitive.content
        val routine=fixture.getValue("routine").jsonPrimitive.content
        val originalHash=expected.getValue("originalHash").jsonPrimitive.content
        check(prior.owner==uid && scope.uid==uid && prior.capture!=original &&
            expected["originalCapture"]==str(original) && expected["routine"]==str(routine) &&
            app.auth.account?.email==fixture["email"].contentOrNull())
        val proof=json.parseToJsonElement(File(app.filesDir,"native-local-doze-delivery.json").readText()).jsonObject
        val report=File(app.filesDir,"native-local-doze-cleanup.json")
        check(!report.exists() && proof["sameGenerationDelivered"]==JsonPrimitive(true) &&
            proof["receiverProcess"]==JsonPrimitive(android.os.Process.myPid()) &&
            app.timer.state()==prior.copy(notified=true,scheduled=false) && prior.boot==app.timer.boot())
        val draft=checkNotNull(app.database.draft(uid))
        check(draft["captureId"]==str(prior.capture) && draft["userId"]==str(uid) &&
            draft["routineId"]==str(routine) && draft["submitted"]==JsonPrimitive(false))
        check(app.auth.isCurrent(uid,scope.generation) && app.database.pending(uid).isEmpty() &&
            app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==mapOf(original to originalHash))
        check(app.timer.discard(scope,prior.capture))
        val default=expected.getValue("restoreDefault").jsonPrimitive.content
        val last=expected.getValue("restoreLast").jsonPrimitive.content
        app.database.setting(uid,"rest.default.duration",default,true)
        app.database.setting(uid,"rest.duration",last,true)
        val manager=app.getSystemService(android.app.NotificationManager::class.java)
        val deadline=SystemClock.elapsedRealtime()+2000
        while(manager.activeNotifications.any{it.id==41 || it.id==42} && SystemClock.elapsedRealtime()<deadline)
            SystemClock.sleep(50)
        check(app.timer.state()==null && app.database.draft(uid)==null && app.database.pending(uid).isEmpty() &&
            app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==mapOf(original to originalHash) &&
            app.repository.routines(uid,false).single().id==routine &&
            app.database.setting(uid,"rest.default.duration")==default && app.database.setting(uid,"rest.duration")==last &&
            manager.activeNotifications.none{it.id==41 || it.id==42} && app.auth.isCurrent(uid,scope.generation))
        report.writeText(obj("schemaVersion" to JsonPrimitive(1),"ownedDraftCleaned" to JsonPrimitive(true),
            "settingsRestored" to JsonPrimitive(true),"notificationsRemoved" to JsonPrimitive(true),
            "receiverProcess" to JsonPrimitive(android.os.Process.myPid())).toString())
    }

    /** Start-only probe cancellation, never a delivered alarm proof. Attach
     * only to the same already running process, no Activity or restore. */
    @Test fun cancelLocalDozeStartProbe() {
        checkDozeAttach()
        check(InstrumentationRegistry.getArguments().getString("gymLocalDozeStartProbe")=="true")
        val expected=json.parseToJsonElement(File(app.filesDir,"native-local-doze-private.json").readText()).jsonObject
        val probe=json.parseToJsonElement(File(app.filesDir,"native-local-doze-start-probe.json").readText()).jsonObject
        val prior=es.codeoverdose.gym.timer.RestState.parse(expected.getValue("rest").jsonObject)
        val fixture=json.parseToJsonElement(File(app.filesDir,"native-live-qa-fixture.json").readText()).jsonObject
        val uid=fixture.getValue("uid").jsonPrimitive.content;val scope=app.auth.scope()
        val original=fixture.getValue("capture").jsonPrimitive.content
        val routine=fixture.getValue("routine").jsonPrimitive.content
        val originalHash=expected.getValue("originalHash").jsonPrimitive.content
        val report=File(app.filesDir,"native-local-doze-start-cleanup.json")
        check(!report.exists() && !File(app.filesDir,"native-local-doze-delivery.json").exists() &&
            !File(app.filesDir,"native-local-doze-cleanup.json").exists() &&
            probe.keys==setOf("schemaVersion","capture","generation","ownerGeneration","draftHash","routineHash","defaultNow","lastNow","startProcess") &&
            probe["schemaVersion"]==JsonPrimitive(1) && probe["capture"]==str(prior.capture) &&
            probe["generation"]==str(prior.generation) && probe["ownerGeneration"]==JsonPrimitive(scope.generation) &&
            probe["startProcess"]==JsonPrimitive(android.os.Process.myPid()) &&
            expected["startProcess"]==JsonPrimitive(android.os.Process.myPid()) &&
            prior.owner==uid && scope.uid==uid && prior.capture!=original &&
            expected["originalCapture"]==str(original) && expected["routine"]==str(routine) &&
            app.auth.account?.email==fixture["email"].contentOrNull() &&
            fixture["email"].contentOrNull()?.matches(Regex("gym-android-pilot-[a-f0-9]{32}@example\\.invalid"))==true)
        val draft=checkNotNull(app.database.draft(uid))
        fun exactRoutine()=app.repository.routines(uid,false).single().let{it.id==routine && str(hash(encodeFields(it.fields)))==probe["routineHash"]}
        fun exactOriginal()=app.repository.sessions(uid,false).associate{it.id to hash(encodeFields(it.fields))}==mapOf(original to originalHash)
        fun offlineNow()=app.getSystemService(ConnectivityManager::class.java).activeNetwork==null &&
            Settings.Global.getInt(app.contentResolver,Settings.Global.AIRPLANE_MODE_ON,0)==1
        val default=expected.getValue("restoreDefault").jsonPrimitive.content
        val last=expected.getValue("restoreLast").jsonPrimitive.content
        val manager=app.getSystemService(android.app.NotificationManager::class.java)
        val notes=manager.activeNotifications
        check(prior.running && prior.scheduled && !prior.notified && prior.accumulated==0L &&
            prior.exercise==0 && prior.set==0 && prior.boot==app.timer.boot() &&
            app.timer.state()==prior && !app.timer.sample(prior).expired && app.timer.sample(prior).remainingMs>60_000L &&
            draft["captureId"]==str(prior.capture) && draft["userId"]==str(uid) &&
            draft["routineId"]==str(routine) && draft["submitted"]==JsonPrimitive(false) &&
            str(hash(draft))==probe["draftHash"] &&
            default=="60" && last=="60" &&
            str(checkNotNull(app.database.setting(uid,"rest.default.duration")))==probe["defaultNow"] &&
            str(checkNotNull(app.database.setting(uid,"rest.duration")))==probe["lastNow"] &&
            app.auth.isCurrent(uid,scope.generation) && app.database.pending(uid).isEmpty() &&
            exactOriginal() && exactRoutine() && offlineNow() &&
            notes.size==1 && notes.single().let{it.id==41 && it.tag==null && it.notification.channelId=="rest-progress"})
        check(app.timer.discard(scope,prior.capture))
        app.database.setting(uid,"rest.default.duration",default,true)
        app.database.setting(uid,"rest.duration",last,true)
        val deadline=SystemClock.elapsedRealtime()+2000
        while(manager.activeNotifications.isNotEmpty() && SystemClock.elapsedRealtime()<deadline)
            SystemClock.sleep(50)
        checkDozeAttach()
        check(app.timer.state()==null && app.database.draft(uid)==null && app.database.pending(uid).isEmpty() &&
            exactOriginal() && exactRoutine() && prior.boot==app.timer.boot() && offlineNow() &&
            app.database.setting(uid,"rest.default.duration")==default && app.database.setting(uid,"rest.duration")==last &&
            manager.activeNotifications.isEmpty() && app.auth.isCurrent(uid,scope.generation))
        report.writeText(obj("schemaVersion" to JsonPrimitive(1),"ownedDraftCleaned" to JsonPrimitive(true),
            "settingsRestored" to JsonPrimitive(true),"notificationsRemoved" to JsonPrimitive(true),
            "originalPreserved" to JsonPrimitive(true),"startingProcess" to JsonPrimitive(android.os.Process.myPid())).toString())
    }

}
