package es.codeoverdose.gym.live

import android.app.Application
import es.codeoverdose.gym.BuildConfig
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Opt-in service acceptance against Firebase, using only a dedicated synthetic
 * account. No admin access, emulator, response rewrite or production-user data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=Application::class)
class LiveFirebaseTest {
    private val passed=mutableListOf<String>()
    private var current="setup"
    private lateinit var output:File
    private suspend fun phase(name:String,block:suspend()->Unit){current=name;block();passed+=name;report(false)}
    private fun report(complete:Boolean,failure:String?=null) {
        output.writeText(obj("complete" to JsonPrimitive(complete),"passed" to JsonArray(passed.map(::str)),
            "current" to str(current),"failureType" to (failure?.let(::str) ?: JsonNull)).toString())
    }
    private fun peer(config:File,action:String,id:String="",label:String="",input:String?=null):JsonObject {
        val repo=File(requireNotNull(System.getProperty("gym.repositoryRoot")))
        val process=ProcessBuilder("node","android/live-qa/web-peer.mjs",config.path,action,id,label)
            .directory(repo).redirectError(ProcessBuilder.Redirect.INHERIT).apply {
                environment()["NODE_USE_ENV_PROXY"]="1"
                environment()["NODE_EXTRA_CA_CERTS"]="/etc/ssl/certs/ca-certificates.crt"
            }.start()
        process.outputStream.bufferedWriter().use{if(input!=null)it.write(input)}
        val response=process.inputStream.bufferedReader().readText()
        check(process.waitFor(90,TimeUnit.SECONDS)){process.destroyForcibly();"QA web peer timeout"}
        check(process.exitValue()==0){"QA web peer failed; credentials are not logged"}
        return json.parseToJsonElement(response).jsonObject
    }
    private fun label(value:String)=JsonArray(listOf(obj("field" to str("label"),"value" to str(value))))
    @Test fun `dedicated account full native service and existing web editor journey`()=runBlocking {
        check(BuildConfig.FIREBASE_PROJECT=="gymm-178fb")
        val config=File(requireNotNull(System.getProperty("gym.liveQaConfig")))
        val credentials=json.parseToJsonElement(config.readText()).jsonObject
        val email=credentials.getValue("email").jsonPrimitive.content
        check(Regex("gym-android-pilot-[a-z0-9]+@example\\.invalid").matches(email))
        check(credentials["createdAt"].contentOrNull()!=null)
        val uid=credentials.getValue("uid").jsonPrimitive.content
        val dir=File(requireNotNull(System.getProperty("gym.liveQaOutput")));check(!dir.exists());check(dir.mkdirs());output=File(dir,"result.json")
        val vault=object:CredentialVault{var stored:Account?=null;override fun read()=stored;override fun write(value:Account){stored=value};override fun clear(){stored=null}}
        val auth=AuthStore(vault)
        val context=RuntimeEnvironment.getApplication();context.deleteDatabase("gym-native-v1.db")
        var db=GymDatabase(context)
        var repo=GymRepository(auth,db,CloudClient(auth));val cloud=CloudClient(auth)
        val prefix="native-live-${newId()}"
        val routineId="$prefix-routine"
        var routine:WireDocument?=null;var saved:WireDocument?=null
        var original=obj();var captureId="";var quickId=""
        try {
            phase("real-native-login-and-token-refresh") {
                auth.signIn(email,credentials.getValue("password").jsonPrimitive.content)
                check(auth.account?.uid==uid);auth.token(auth.scope(),force=true)
            }
            phase("first-account-open-and-policy-activation") {
                repo.refresh(auth.scope());check(db.snapshot(uid,"sessions").complete)
                check(cloud.get(auth.scope(),"app_data/sync_protocol")!!.fields.string("epoch")=="gym-sync-v1-2026-11")
            }
            phase("second-open-read-only-protocol-verification") {repo.refresh(auth.scope())}
            phase("create-and-read-routine") {
                val fields=obj("name" to text("Native live QA"),"createdAt" to timestamp(Instant.now()),"updatedAt" to timestamp(Instant.now()),
                    "unknown" to mapValue(obj("retained" to bool(true))),"exercises" to arrayValue(listOf(
                        mapValue(obj("name" to text("QA strength"),"type" to text("strength"),"sets" to int(1),"reps" to text("8"),"loadType" to text("external"),"executionMode" to text("two_hand"))),
                        mapValue(obj("name" to text("QA cardio"),"type" to text("cardio"),"duration" to text("120"))))))
                repo.saveRoutine(auth.scope(),routineId,fields,null);repo.sync(auth.scope());check(db.pending(uid).isEmpty())
                routine=cloud.get(auth.scope(),"routines/$routineId");check(routine!!.fields.string("name")=="Native live QA")
            }
            phase("edit-routine-preserves-unknown-fields") {
                val before=routine!!;repo.saveRoutine(auth.scope(),routineId,before.fields.with("name" to text("Native live QA updated")),before)
                repo.sync(auth.scope());routine=cloud.get(auth.scope(),"routines/$routineId")
                check(routine!!.fields["unknown"]==before.fields["unknown"])
            }
            phase("capture-strength-cardio-and-cold-local-draft") {
                var draft=Capture.start(uid,routine!!).with("bodyweight" to str("70,25"))
                draft=Capture.editSet(draft,0,0,"weight","12,5");draft=Capture.editSet(draft,0,0,"reps","8")
                draft=Capture.editSet(draft,0,0,"rest","01:30")
                draft=Capture.editExercise(draft,1){it.with("duration" to str("120"))}
                db.saveDraft(uid,draft);db.close();db=GymDatabase(context);repo=GymRepository(auth,db,cloud)
                check(db.draft(uid)==draft);captureId=draft.getValue("captureId").jsonPrimitive.content
                original=Capture.session(draft);repo.queueSession(auth.scope(),captureId,original,draft)
                db.close();db=GymDatabase(context);repo=GymRepository(auth,db,cloud)
                check(db.pending(uid).single().entity==captureId)
            }
            phase("reconnect-durable-capture-with-one-server-identity") {
                repo.sync(auth.scope());check(db.pending(uid).isEmpty())
                saved=cloud.get(auth.scope(),"sesiones_entrenamiento/$captureId");check(saved!=null)
                check(saved!!.fields["ejercicios"].values()[1].fields().long("duracionRegistradaSegundos")==120L)
            }
            phase("native-to-actual-web-editor-raw-read") {
                val web=peer(config,"read",captureId)
                check(web.getValue("fieldsHash").jsonPrimitive.content==hash(encodeFields(saved!!.fields)))
            }
            phase("native-saved-edit-and-real-receipt") {
                repo.editSession(auth.scope(),saved!!,label("Native corrected QA"));repo.sync(auth.scope())
                saved=cloud.get(auth.scope(),"sesiones_entrenamiento/$captureId")
                check(saved!!.fields.string("nombreEntrenamiento")=="Native corrected QA")
            }
            phase("actual-web-edit-to-native-refresh") {
                check(peer(config,"edit",captureId,"Web corrected QA").getValue("status").jsonPrimitive.content=="applied")
                repo.refresh(auth.scope());saved=repo.sessions(uid,false).first{it.id==captureId}
                check(saved!!.fields.string("nombreEntrenamiento")=="Web corrected QA")
            }
            phase("chained-native-edits") {
                repo.editSession(auth.scope(),saved!!,label("Native parent QA"))
                repo.editSession(auth.scope(),repo.sessions(uid).first{it.id==captureId},label("Native child QA"))
                repo.sync(auth.scope());check(db.pending(uid).isEmpty())
                saved=cloud.get(auth.scope(),"sesiones_entrenamiento/$captureId");check(saved!!.fields.string("nombreEntrenamiento")=="Native child QA")
            }
            phase("web-conflict-retains-parent-and-dependent-without-overwrite") {
                repo.editSession(auth.scope(),saved!!,label("Queued parent QA"))
                repo.editSession(auth.scope(),repo.sessions(uid).first{it.id==captureId},label("Queued child QA"))
                peer(config,"edit",captureId,"Web winner QA");repo.sync(auth.scope())
                check(db.pending(uid).map{it.status}==listOf("conflict","dependency"))
                check(repo.sessions(uid).first{it.id==captureId}.fields.string("nombreEntrenamiento")=="Web winner QA")
                db.pending(uid).forEach{repo.dismissConflict(auth.scope(),it.id)}
            }
            phase("quick-log-and-weekly-preferences") {
                quickId="$prefix-quick";repo.queueSession(auth.scope(),quickId,Capture.quick(uid,"QA quick log","Synthetic QA note",Instant.now(),quickId))
                repo.sync(auth.scope());repo.refresh(auth.scope());repo.changeTarget(auth.scope(),4);repo.sync(auth.scope())
                check(repo.preferences(uid,false)["weeklyTargetsByWeek"].fields()[weekKey(java.time.LocalDate.now())].fields().long("targetSessions")==4L)
                check(WorkoutMetrics.weekly(repo.sessions(uid,false),repo.preferences(uid,false)).current.count>=2)
            }
            phase("cloud-and-local-backup-accepted-by-web-codec") {
                val backup=repo.exportBackup(auth.scope(),true);check(json.parseToJsonElement(backup).jsonObject["complete"]==JsonPrimitive(true))
                check(peer(config,"validate-backup",input=backup)["valid"]==JsonPrimitive(true))
                val local=json.parseToJsonElement(repo.exportBackup(auth.scope(),false)).jsonObject
                check(local["complete"]==JsonPrimitive(false)&&local["source"]==str("local-only"))
            }
            phase("foreign-owner-denied") {
                val denied=runCatching{cloud.get(auth.scope(),"users/qa-unowned/sesiones_entrenamiento/qa",global=true)}.exceptionOrNull()
                check(denied is ApiFailure && denied.status==403)
            }
            phase("delete-and-replay-cannot-resurrect-saved-workout") {
                repo.deleteSession(auth.scope(),captureId);repo.deleteSession(auth.scope(),quickId);repo.sync(auth.scope())
                check(cloud.get(auth.scope(),"sesiones_entrenamiento/$captureId")==null)
                repo.queueSession(auth.scope(),captureId,original);repo.sync(auth.scope())
                check(cloud.get(auth.scope(),"sesiones_entrenamiento/$captureId")==null)
            }
            phase("routine-delete-and-account-reentry") {
                repo.deleteRoutine(auth.scope(),cloud.get(auth.scope(),"routines/$routineId")!!);repo.sync(auth.scope())
                check(cloud.get(auth.scope(),"routines/$routineId")==null)
                auth.logout();check(auth.account==null);auth.signIn(email,credentials.getValue("password").jsonPrimitive.content)
                repo.refresh(auth.scope());check(db.pending(uid).isEmpty())
            }
            report(true)
        } catch(failure:Throwable) {
            report(false,failure.javaClass.simpleName)
            throw AssertionError("Isolated real Firebase QA failed at $current",failure)
        } finally {db.close()}
    }
}
