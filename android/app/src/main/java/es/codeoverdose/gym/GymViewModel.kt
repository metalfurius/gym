package es.codeoverdose.gym

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.*
import es.codeoverdose.gym.timer.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.json.*
import java.time.Instant
import java.util.Locale

// Kotlin's own check texts are for developers; never show them as a reason.
private val internalFailures=setOf("Failed requirement.","Check failed.","Required value was null.")
data class GymState(val account: Account?=null,val routines: List<WireDocument> = emptyList(),val sessions: List<WireDocument> = emptyList(),
    val confirmed: List<WireDocument> = emptyList(),val preferences: JsonObject=obj(),val draft: JsonObject?=null,
    val pending: List<PendingOperation> = emptyList(),val complete: Boolean=false,val observed: Long=0,val rest: RestState?=null,
    val ownerGeneration:Long?=null,val restDefaultDuration:Long?=null,val previous:List<PreviousExercise?> = emptyList(),
    val busy: Boolean=false,val syncing: Boolean=false,val message: String?=null,val language: String="es",val dark: Boolean=true)
data class PreparedExport(val name:String,val data:String,val scope:OwnerScope,val dataGeneration:Long)

class GymViewModel(application: Application) : AndroidViewModel(application) {
    val app=application as GymApplication
    val editors=EditorState()
    var handledRestEvent:Long?=null
    var state by mutableStateOf(GymState(account=app.auth.account,
        language=app.database.local("language") ?: if(Locale.getDefault().language=="es") "es" else "en",
        dark=app.database.local("theme")!="light")); private set
    private var readVersion=0L
    private var syncJob: Job?=null
    var routineImportPreview by mutableStateOf<JsonObject?>(null); private set
    private var preparedExport:PreparedExport?=null
    private var preparedGeneration:Long?=null
    init {
        // DB changes are emitted while its monitor may still be held.
        // The default Main.immediate viewModelScope can reenter reload()
        // synchronously from that writer and acquire auth in DB->auth order.
        // Keep this subscriber on non-immediate Main so it runs after the
        // emitting UI writer returns; auth->DB transactions stay unchanged.
        viewModelScope.launch(Dispatchers.Main) { app.database.changes.collectLatest { reload() } }
        reload(); if(app.auth.account!=null) refresh()
    }
    fun copy(es: String,en: String) = if(state.language=="es") es else en
    fun readable(value:String?)=if(value in internalFailures)copy("No se pudo completar la acción. Revisa los datos.","The action could not be completed. Check the values.") else value
    fun message(value: String?) { state=state.copy(message=readable(value)) }
    private fun reload() {
        if(app.auth.account==null) { state=GymState(language=state.language,dark=state.dark,message=state.message); return }
        val scope=runCatching { app.auth.scope() }.getOrNull() ?: return
        val account=app.auth.withScope(scope) { requireNotNull(app.auth.account) }; val version=++readVersion
        viewModelScope.launch {
            try {
            val loaded=withContext(Dispatchers.IO) {
                scope.check()
                val snapshot=app.database.snapshot(scope.uid,"sessions")
                val sessions=app.repository.sessions(scope.uid);val draft=app.database.draft(scope.uid)
                // Searched here, off the main thread, never while drawing. It
                // includes what this phone saved or corrected without network.
                val exercises=draft?.get("exercises")?.jsonArray?.map{it.jsonObject}.orEmpty()
                val previous=exercises.indices.map{previousExercise(sessions,exercises,it,draft?.get("captureId").contentOrNull())}
                GymState(account=account,ownerGeneration=scope.generation,restDefaultDuration=app.timer.defaultDuration(scope),routines=app.repository.routines(scope.uid),sessions=sessions,
                    confirmed=app.repository.sessions(scope.uid,false),preferences=app.repository.preferences(scope.uid),draft=draft,previous=previous,
                    pending=app.database.pending(scope.uid),complete=snapshot.complete,observed=snapshot.observedAt,rest=app.timer.state()?.takeIf { it.owner==scope.uid })
            }
            if(version==readVersion && app.auth.isCurrent(scope.uid,scope.generation)) state=loaded.copy(busy=state.busy,syncing=state.syncing,
                message=state.message,language=state.language,dark=state.dark)
            } catch(_:OwnerChanged) { }
            catch(cancelled:CancellationException) { throw cancelled }
            catch(failure:Exception) { if(app.auth.isCurrent(scope.uid,scope.generation)) message(failure.message ?: "No se pudo leer el almacenamiento local") }
        }
    }
    fun refresh() {
        if(syncJob?.isActive==true || app.auth.account==null) return
        val scope=app.auth.scope(); state=state.copy(syncing=true)
        syncJob=viewModelScope.launch {
            try {
                val warning=withContext(Dispatchers.IO) { app.repository.refresh(scope) }
                scope.check(); if(warning!=null) message(warning)
            } catch (_: OwnerChanged) { /* Results belong to the departed account. */ }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { if(app.auth.isCurrent(scope.uid,scope.generation)) message(failure.message ?: copy("No se pudo sincronizar","Sync unavailable")) }
            finally { if(app.auth.isCurrent(scope.uid,scope.generation)) { state=state.copy(syncing=false); reload() } }
        }
    }
    private fun task(action: suspend (OwnerScope) -> Unit, after: () -> Unit = {}) {
        if(state.busy) return
        val scope=app.auth.scope(); state=state.copy(busy=true,message=null)
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { action(scope) }; scope.check(); after(); reload(); refresh() }
            catch (_: OwnerChanged) { }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { if(app.auth.isCurrent(scope.uid,scope.generation)) message(failure.message ?: "Error") }
            finally { if(app.auth.isCurrent(scope.uid,scope.generation)) state=state.copy(busy=false) }
        }
    }
    fun signIn(email: String,password: String,signup: Boolean) {
        if(state.busy) return
        state=state.copy(busy=true,message=null)
        viewModelScope.launch {
            try { app.auth.signIn(email,password,signup); reload(); refresh() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { message(failure.message ?: "Error") }
            finally { state=state.copy(busy=false) }
        }
    }
    fun reset(email: String) {
        if(state.busy) return;state=state.copy(busy=true,message=null)
        viewModelScope.launch {
            try { app.auth.resetPassword(email); message(copy("Si la cuenta existe, recibirás un correo para recuperar la contraseña.","If the account exists, you will receive a password reset email.")) }
            catch (failure: Exception) { message(failure.message) };state=state.copy(busy=false)
        }
    }
    fun logout() {
        val scope=runCatching{app.auth.scope()}.getOrNull() ?: return
        try {
        preparedExport=null;preparedGeneration=null
        syncJob?.cancel();check(app.timer.discard(scope,null,logout=true));++readVersion
        routineImportPreview=null;editors.clear();editors.owner=null;state=GymState(language=state.language,dark=state.dark)
        } catch(failure:Exception) { message(copy("No se pudo cerrar la sesión. Inténtalo de nuevo.","Could not sign out. Please try again.")) }
    }
    fun language(value: String) { require(value in listOf("es","en")); app.database.local("language",value);state=state.copy(language=value) }
    fun dark(value: Boolean) { app.database.local("theme",if(value) "dark" else "light");state=state.copy(dark=value) }
    fun start(routine: WireDocument) {
        val scope=app.auth.scope();if(state.draft!=null) return message(if(state.draft?.get("submitted").contentOrNull()=="true")copy("El entrenamiento guardado aún se está sincronizando","The saved workout is still syncing") else copy("Ya hay un entrenamiento en curso","A workout is already in progress"))
        app.auth.withScope(scope) { app.database.saveDraft(scope.uid,Capture.start(scope.uid,routine)) };reload()
    }
    fun draftChange(change: (JsonObject) -> JsonObject) {
        if(state.busy)return
        val scope=app.auth.scope()
        app.auth.withScope(scope) {
            val current=app.database.draft(scope.uid) ?: return@withScope
            require(current["submitted"]?.jsonPrimitive?.booleanOrNull!=true)
            val next=change(current);++readVersion;app.database.saveDraft(scope.uid,next);state=state.copy(draft=next)
        }
    }
    fun exercise(index: Int,field: String,value: String) = draftChange { Capture.editExercise(it,index) { ex -> ex.with(field to str(value)) } }
    fun set(exercise: Int,index: Int,field: String,value: String) = draftChange { Capture.editSet(it,exercise,index,field,value) }
    fun addSet(exercise: Int) = draftChange { Capture.editExercise(it,exercise) { ex ->
        val sets=ex.getValue("sets").jsonArray;require(sets.size<20);ex.with("sets" to JsonArray(sets+Capture.blankSet()))
    } }
    fun removeSet(target:RestTarget) {
        if(state.busy)return
        runCatching {
            val scope=scopeFor(target) ?: return
            if(app.timer.removeLast(scope,target.capture,target.exercise,target.set))publishRestMutation(scope)
        }.onFailure{message(it.message)}
    }
    fun previous(exercise: Int) {
        val draft=state.draft ?: return
        val prior=previousExercise(state.sessions,draft.getValue("exercises").jsonArray.map{it.jsonObject},exercise,draft["captureId"].contentOrNull())?.fields ?: return message(copy("No hay una sesión anterior para esta variante","No previous session for this variant"))
        val decimal=if(state.language=="es")',' else '.'
        if(Capture.fillEmpty(draft,exercise,prior,decimal)==draft)return message(copy("No hay valores anteriores para los campos vacíos","No previous values for the empty fields"))
        draftChange { Capture.fillEmpty(it,exercise,prior,decimal) }
    }
    fun discardDraft():Boolean {
        if(state.busy)return false
        val scope=app.auth.scope();val capture=state.draft?.get("captureId").contentOrNull()
        if(state.account?.uid!=scope.uid || state.ownerGeneration!=scope.generation)return false
        return runCatching {
            app.timer.discard(scope,capture).also{if(it)publishRestMutation(scope)}
        }.onFailure{message(it.message)}.getOrDefault(false)
    }
    fun saveCapture(after: () -> Unit) {
        val capture=state.draft?.get("captureId").contentOrNull() ?: return
        val owner=state.account?.uid ?: return;val generation=state.ownerGeneration ?: return
        task({ scope ->
            require(scope.uid==owner && scope.generation==generation)
            val fields=app.repository.queueCapture(scope,capture,app.timer)
            fields["pesoUsuario"].scalar()?.let { value -> runCatching { app.auth.withScope(scope) { app.database.setting(scope.uid,"bodyweight",value,true) } } }
        },after)
    }
    fun quick(label: String,notes: String,date: Instant,after: () -> Unit) = task({ scope ->
        val id=newId();app.repository.queueSession(scope,id,Capture.quick(scope.uid,label,notes,date,id))
    },after)
    fun deleteSession(document: WireDocument) = task({ app.repository.deleteSession(it,document.id) })
    fun editSession(document: WireDocument,changes: JsonArray,after: () -> Unit) = task({ app.repository.editSession(it,document,changes) },after)
    fun saveRoutine(id: String?,fields: JsonObject,baseline: WireDocument?,after: () -> Unit) = task({ app.repository.saveRoutine(it,id,fields,baseline) },after)
    fun deleteRoutine(document: WireDocument) = task({ app.repository.deleteRoutine(it,document) })
    fun target(value: Int) = task({ app.repository.changeTarget(it,value) })
    fun retry() = task({ app.repository.retry(it) })
    fun discardOperation(id: String) = task({ app.repository.dismissConflict(it,id) })
    private fun scopeFor(target:RestTarget):OwnerScope?=runCatching{app.auth.scope()}.getOrNull()?.takeIf {
        it.uid==target.owner && it.generation==target.ownerGeneration
    }
    /** Publish the local timer/draft immediately, not after a full history
     * reload, so the new normal-flow counter starts as soon as the tap commits.
     * A previous asynchronous read cannot replace this newer state. */
    private fun publishRestMutation(scope:OwnerScope) {
        if(!app.auth.isCurrent(scope.uid,scope.generation))return
        ++readVersion
        val draft=app.database.draft(scope.uid)
        val rest=app.timer.state()?.takeIf{it.owner==scope.uid && it.capture==draft?.get("captureId").contentOrNull()}
        val default=app.timer.defaultDuration(scope)
        if(app.auth.isCurrent(scope.uid,scope.generation))state=state.copy(draft=draft,rest=rest,restDefaultDuration=default)
        reload()
    }
    fun restAction(action:RestAction):Boolean {
        if(state.busy)return false
        val scope=scopeFor(action.target) ?: return false
        return runCatching {
            app.timer.apply(scope,action).also{if(it)publishRestMutation(scope) else reload()}
        }.onFailure{message(it.message)}.getOrDefault(false)
    }
    fun restDefault(owner:String,generation:Long,duration:Long):Boolean {
        if(state.busy)return false
        val scope=runCatching{app.auth.scope()}.getOrNull()?.takeIf{it.uid==owner && it.generation==generation} ?: return false
        return runCatching {
            app.timer.setDefault(scope,duration)
            if(app.auth.isCurrent(scope.uid,scope.generation)){++readVersion;state=state.copy(restDefaultDuration=duration);reload()}
            true
        }.onFailure{message(it.message)}.getOrDefault(false)
    }
    fun exportRoutines():String {
        val scope=app.auth.scope()
        return app.auth.withScope(scope) {
            preparedGeneration=app.database.domainGeneration(scope.uid)
            val routines=app.repository.routines(scope.uid,false).map { document ->
                val f=document.fields
                obj("name" to str(f.string("name")),"exercises" to JsonArray(f["exercises"].values().map(::plainValue)),
                    "createdAt" to (f["createdAt"].scalar()?.let(::str) ?: JsonNull),"updatedAt" to (f["updatedAt"].scalar()?.let(::str) ?: JsonNull))
            }
            obj("exportDate" to str(Instant.now().toString()),"totalRoutines" to JsonPrimitive(routines.size),"routines" to JsonArray(routines)).toString()
        }
    }
    fun importRoutines(source:String) {
        runCatching {
            require(source.toByteArray().size<=4*1024*1024)
            val payload=json.parseToJsonElement(source).jsonObject;val routines=payload.getValue("routines").jsonArray
            require(routines.isNotEmpty() && routines.size<=1000)
            routines.forEach { item -> val r=item.jsonObject
                require((r["name"] as? JsonPrimitive)?.isString==true && r.getValue("name").jsonPrimitive.content.isNotBlank())
                val exercises=r.getValue("exercises").jsonArray;require(exercises.size<=100)
                exercises.forEach { ex->require((ex.jsonObject["name"] as? JsonPrimitive)?.let{it.isString && it.content.isNotBlank()}==true) }
                listOf("createdAt","updatedAt").forEach { key->r[key].contentOrNull()?.let { date->
                    require(Regex("\\d{4}-\\d{2}-\\d{2}T(?:[01]\\d|2[0-3]):[0-5]\\d:[0-5]\\d(?:\\.\\d{1,3})?(?:Z|[+-](?:[01]\\d|2[0-3]):[0-5]\\d)").matches(date))
                    java.time.OffsetDateTime.parse(date)
                } }
            }
            routineImportPreview=payload
        }.onFailure { message(copy("El archivo de rutinas no es válido","Invalid routine file")) }
    }
    fun cancelImport(){routineImportPreview=null}
    fun confirmImport(){val payload=routineImportPreview ?: return;task({app.repository.importRoutines(it,payload)}){routineImportPreview=null}}
    fun exportBackup(online:Boolean,onReady:(String)->Unit) {
        if(state.busy)return
        val scope=app.auth.scope();val expected=app.database.domainGeneration(scope.uid);state=state.copy(busy=true,message=null)
        viewModelScope.launch {
            try { val data=withContext(Dispatchers.IO){app.repository.exportBackup(scope,online)};scope.check();check(expected==app.database.domainGeneration(scope.uid)){"Los datos cambiaron durante la exportación. Prepárala de nuevo."};preparedGeneration=expected;onReady(data) }
            catch(_:OwnerChanged){} catch(cancelled:CancellationException){throw cancelled}
            catch(failure:Exception){if(app.auth.isCurrent(scope.uid,scope.generation))message(failure.message)}
            finally{if(app.auth.isCurrent(scope.uid,scope.generation))state=state.copy(busy=false)}
        }
    }
    fun prepareExport(name:String,data:String) {
        val scope=app.auth.scope();val expected=preparedGeneration ?: app.database.domainGeneration(scope.uid)
        preparedGeneration=null;scope.check();check(expected==app.database.domainGeneration(scope.uid)) { "Los datos cambiaron. Prepara el archivo de nuevo." }
        preparedExport=PreparedExport(name,data,scope,expected)
    }
    fun completeExport(uri:Uri?) {
        val prepared=preparedExport;preparedExport=null
        if(uri==null)return
        viewModelScope.launch {
            if(prepared==null){withContext(Dispatchers.IO){runCatching{app.contentResolver.delete(uri,null,null)}};message(copy("Exportación cancelada al reiniciarse la app. Prepárala de nuevo.","Export cancelled after app restart. Prepare it again."));return@launch}
            try {
                withContext(Dispatchers.IO){
                    prepared.scope.check();check(prepared.dataGeneration==app.database.domainGeneration(prepared.scope.uid)) { "Los datos cambiaron. Prepara el archivo de nuevo." }
                    app.contentResolver.openOutputStream(uri)?.use{it.write(prepared.data.toByteArray())} ?: error("No se pudo abrir el archivo")
                    prepared.scope.check();check(prepared.dataGeneration==app.database.domainGeneration(prepared.scope.uid)) { "Los datos cambiaron durante el guardado" }
                    val observed=app.contentResolver.openInputStream(uri)?.bufferedReader()?.use{it.readText()}
                    check(observed==prepared.data){"El archivo no se pudo verificar"}
                }
                message(copy("Archivo guardado y verificado","File saved and verified"))
            }catch(cancelled:CancellationException){throw cancelled}
            catch(failure:Exception){withContext(Dispatchers.IO){runCatching{app.contentResolver.delete(uri,null,null)}};message(failure.message ?: copy("Exportación cancelada","Export cancelled"))}
        }
    }
}
