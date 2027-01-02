package es.codeoverdose.gym.data

import es.codeoverdose.gym.domain.*
import es.codeoverdose.gym.timer.RestTimer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.LocalDate

class IntentConflict(message: String, val current: WireDocument? = null) : Exception(message)

class GymRepository(val auth: AuthStore, val local: GymDatabase, private val cloud: CloudClient) {
    private val syncLock = Mutex()
    private val localLock = Mutex()
    var onQueued: () -> Unit = {}
    private fun notifyQueued() { runCatching { onQueued() } /* Scheduling cannot undo a durable submission. */ }
    private fun projectable(uid:String):List<PendingOperation> {
        val accepted=mutableSetOf<String>()
        return local.pending(uid).filter { op ->
            (op.status in listOf("pending","blocked") && (op.parent==null || op.parent in accepted || local.outcome(uid,op.parent)=="applied"))
                .also { if(it)accepted+=op.id }
        }
    }
    fun preferences(uid: String, projected: Boolean = true): JsonObject {
        var state = local.documents(uid, "preferences").firstOrNull()?.fields ?: obj()
        if(projected) projectable(uid).filter { it.kind=="target.change" }.forEach { op ->
            val previous=state["weeklyTargetsByWeek"].fields()[op.entity]?.fields() ?: obj()
            val record=JsonObject(previous+op.payload.getValue("weekRecord").jsonObject).with("revision" to int(op.payload.getValue("baseRevision").jsonPrimitive.long+1),"operationId" to text(op.id),"pending" to bool(true))
            state=state.with("weeklyTargetsByWeek" to mapValue(state["weeklyTargetsByWeek"].fields().with(op.entity to mapValue(record))))
        }
        return state
    }
    fun routines(uid: String, projected: Boolean = true): List<WireDocument> {
        val values = local.documents(uid, "routines").associateBy { it.id }.toMutableMap()
        if (projected) projectable(uid).forEach { operation ->
            when (operation.kind) {
                "routine.save" -> values[operation.entity] = WireDocument(cloud.documents + "/users/$uid/routines/${operation.entity}", operation.payload.getValue("fields").jsonObject)
                "routine.delete" -> values.remove(operation.entity)
            }
        }
        return values.values.sortedBy { it.fields.string("name").lowercase() }
    }
    fun sessions(uid: String, projected: Boolean = true): List<WireDocument> {
        val values = local.documents(uid, "sessions").associateBy { it.id }.toMutableMap()
        if (projected) projectable(uid).forEach { operation ->
            when (operation.kind) {
                "session.create" -> values[operation.entity] = WireDocument(cloud.documents + "/users/$uid/sesiones_entrenamiento/${operation.entity}", operation.payload.getValue("fields").jsonObject)
                "session.delete" -> values.remove(operation.entity)
                "session.edit" -> if(values.containsKey(operation.entity)) runCatching { WorkoutEdit.project(operation.payload) }.getOrNull()?.let {
                    values[operation.entity] = it.copy(projectedOperationId=operation.id)
                }
            }
        }
        return values.values.sortedByDescending { sessionInstant(it) ?: Instant.EPOCH }
    }
    private fun policy(document: WireDocument?) = document?.fields == obj("version" to int(1), "epoch" to text("gym-sync-v1-2026-11"))
    private fun revision(document: WireDocument?): Long {
        require(document != null && document.fields.keys == setOf("revision", "lastSessionId")) { "Contador de sincronización inválido" }
        val value = document.fields["revision"].objectOrEmpty()["integerValue"].contentOrNull()?.toLongOrNull()
        require(value != null && value >= 0 && value < Long.MAX_VALUE)
        require(document.fields["lastSessionId"] == nil() || document.fields.string("lastSessionId").isNotBlank())
        return value
    }
    private suspend fun verifyPolicy(tx: CloudClient.Transaction) {
        require(policy(tx.get("runtime_config/sync_protocol", global = true)) && policy(tx.get("app_data/sync_protocol"))) { "Se requiere el protocolo de sincronización del servidor" }
    }
    private suspend fun ensureProtocol(scope: OwnerScope) {
        cloud.transaction(scope) {
            val global = get("runtime_config/sync_protocol", global = true)
            val account = get("app_data/sync_protocol"); val counter = get("app_data/session_revision")
            require(policy(global)) { "El servidor no ha confirmado el protocolo compatible" }
            if (account == null) {
                set("app_data/sync_protocol", requireNotNull(global).fields, null)
                val previous = counter?.fields?.get("revision").scalar()?.toLongOrNull()?.coerceAtLeast(0) ?: 0
                set("app_data/session_revision", obj("revision" to int(previous), "lastSessionId" to nil()), counter)
            } else { require(policy(account)); revision(counter) }
        }
    }
    suspend fun refresh(scope: OwnerScope): String? = syncLock.withLock {
        scope.check(); ensureProtocol(scope)
        val warning = runCatching { flushInternal(scope) }.exceptionOrNull()?.also { if (it is OwnerChanged) throw it }?.message
        val routines = cloud.list(scope, "routines"); scope.check()
        auth.withScope(scope) { local.replace(scope.uid, "routines", routines, true) }
        val cached=local.snapshot(scope.uid,"sessions")
        val probe=revision(cloud.get(scope,"app_data/session_revision"))
        var stable = cached.complete && cached.revision==probe; var observedRevision = probe
        var sessions = if(stable) local.documents(scope.uid,"sessions") else emptyList<WireDocument>()
        repeat(3) {
            if (!stable) {
                val before = revision(cloud.get(scope, "app_data/session_revision"))
                val listed = cloud.list(scope, "sesiones_entrenamiento")
                val after = revision(cloud.get(scope, "app_data/session_revision"))
                scope.check(); sessions = listed; observedRevision = after; stable = before == after
            }
        }
        // A changed enumeration is never installed over an older complete observation.
        if (stable && (!cached.complete || cached.revision!=observedRevision)) auth.withScope(scope) { local.replace(scope.uid, "sessions", sessions, true, observedRevision) }
        val preference = cloud.get(scope, "app_data/user_preferences"); scope.check()
        auth.withScope(scope) { local.replace(scope.uid, "preferences", listOfNotNull(preference), true) }
        // Only reading the local queue needs its lock. Closing past weeks waits
        // for the server, and holding the lock there made "save workout" wait
        // for a network that had just been lost.
        val nothingPending = localLock.withLock { local.pending(scope.uid).isEmpty() }
        if (stable && nothingPending) finalizeWeeks(scope, sessions, preference, observedRevision)
        if (!stable) "El historial cambió durante la carga. Se conserva la última vista verificada." else warning
    }
    suspend fun sync(scope: OwnerScope) = syncLock.withLock { ensureProtocol(scope); flushInternal(scope) }
    internal suspend fun claim(scope:OwnerScope,id:String):PendingOperation?=localLock.withLock {
        scope.check()
        val current=local.pending(scope.uid).firstOrNull{it.id==id} ?: return@withLock null
        if(current.status !in listOf("pending","dependency"))return@withLock null
        val parent=current.parent
        if(parent!=null && local.outcome(scope.uid,parent)!="applied"){
            if(current.status!="dependency")auth.withScope(scope){local.stateOperation(current.id,scope.uid,"dependency","El cambio anterior debe resolverse antes de enviar este intento")}
            return@withLock null
        }
        if(current.status=="dependency")auth.withScope(scope){local.stateOperation(current.id,scope.uid,"pending",null)}
        current.copy(status="pending")
    }
    private suspend fun flushInternal(scope: OwnerScope) {
        local.pending(scope.uid).filter { it.status in listOf("pending","dependency") }.forEach { observed ->
            val operation=claim(scope,observed.id) ?: return@forEach
            scope.check(); require(operation.payload["userId"].contentOrNull() == scope.uid)
            try {
                when (operation.kind) {
                    "session.create", "session.delete" -> {
                        mutateSession(scope, operation)
                        val current = cloud.get(scope, "sesiones_entrenamiento/${operation.entity}"); scope.check()
                        auth.withScope(scope) { local.acknowledge(operation, current, "sessions") }
                    }
                    "session.edit" -> {
                        val result = commitEdit(scope, operation.payload)
                        val current = cloud.get(scope, "sesiones_entrenamiento/${operation.entity}"); scope.check()
                        if (result != "applied") throw IntentConflict(if (result == "deleted") "El entrenamiento se eliminó en otro cliente" else "El entrenamiento cambió en otro cliente; revisa el cambio",current)
                        auth.withScope(scope) { local.acknowledge(operation, current, "sessions") }
                    }
                    "routine.save", "routine.delete" -> {
                        mutateRoutine(scope, operation)
                        val current = cloud.get(scope, "routines/${operation.entity}"); scope.check()
                        auth.withScope(scope) { local.acknowledge(operation, current, "routines") }
                    }
                    "target.change" -> {
                        val status = mutateTarget(scope, operation)
                        val current = cloud.get(scope, "app_data/user_preferences"); scope.check()
                        if (status == "conflict") throw IntentConflict("El objetivo semanal cambió en otro cliente. Revisa el valor actual.",current)
                        auth.withScope(scope) { local.acknowledge(operation, current, "preferences") }
                    }
                    else -> error("Tipo de operación no compatible")
                }
            } catch (changed: OwnerChanged) { throw changed }
            catch (conflict: IntentConflict) {
                auth.withScope(scope) { local.atomic {
                    val kind=when(operation.kind){"session.edit"->"sessions";"target.change"->"preferences";else->"routines"}
                    local.putDocument(scope.uid,kind,conflict.current,if(kind=="preferences")"user_preferences" else operation.entity)
                    local.invalidateBackup(scope.uid)
                    local.stateOperation(operation.id,scope.uid,"conflict",conflict.message)
                } }
            }
            catch (failure: Exception) {
                scope.check()
                val state = if (failure is ApiFailure && failure.retryable) "pending" else "blocked"
                local.stateOperation(operation.id, scope.uid, state, failure.message)
                throw failure
            }
        }
    }
    private fun validSessionReceipt(document: WireDocument?, id: String, kind: String): Boolean {
        val fields = document?.fields ?: return false
        return fields.keys == setOf("sessionId", "kind", "changed", "revision") && fields.string("sessionId") == id && fields.string("kind") == kind
            && (fields["changed"].objectOrEmpty()["booleanValue"] as? JsonPrimitive)?.let { !it.isString && it.booleanOrNull != null } == true
            && fields["revision"].objectOrEmpty()["integerValue"].contentOrNull()?.toLongOrNull()?.let { it >= 0 } == true
    }
    private suspend fun mutateSession(scope: OwnerScope, operation: PendingOperation) {
        val id = operation.entity; require(id.isNotBlank() && '/' !in id)
        val remove = operation.kind == "session.delete"
        var observed = -1L
        repeat(3) { permissionAttempt ->
            try {
                cloud.transaction(scope) {
                    verifyPolicy(this)
                    val current = get("sesiones_entrenamiento/$id"); val counter = get("app_data/session_revision")
                    val created = get("session_mutations/$id/receipts/create"); val deleted = get("session_mutations/$id/receipts/delete")
                    observed = revision(counter)
                    if (created != null) require(validSessionReceipt(created,id,"create"))
                    if (deleted != null) require(validSessionReceipt(deleted,id,"delete"))
                    if (deleted != null || (!remove && created != null)) return@transaction
                    val changed = if (remove) current != null else current == null
                    val next = observed + if (changed) 1 else 0
                    val kind = if (remove) "delete" else "create"
                    set("session_mutations/$id/receipts/$kind", obj("sessionId" to text(id), "kind" to text(kind), "changed" to bool(changed), "revision" to int(next)), null)
                    if (changed) {
                        if (remove) delete("sesiones_entrenamiento/$id", requireNotNull(current)) else {
                            val fields = operation.payload.getValue("fields").jsonObject
                            require(fields.string("userId") == scope.uid && fields.string("sessionId", id) == id)
                            encodeFields(fields); set("sesiones_entrenamiento/$id", fields, null)
                        }
                        set("app_data/session_revision", obj("revision" to int(next), "lastSessionId" to text(id)), counter)
                    }
                }
                return
            } catch (failure: ApiFailure) {
                if (failure.status != 403 || permissionAttempt == 2) throw failure
                val after = revision(cloud.get(scope,"app_data/session_revision"))
                require(policy(cloud.get(scope,"runtime_config/sync_protocol",global=true)) && policy(cloud.get(scope,"app_data/sync_protocol")))
                if (observed < 0 || after <= observed) throw failure
            }
        }
    }
    private suspend fun mutateRoutine(scope: OwnerScope, operation: PendingOperation) {
        cloud.transaction(scope) {
            val path = "routines/${operation.entity}"; val current = get(path)
            val baseline = operation.payload["baseUpdateTime"].contentOrNull()
            if (operation.kind == "routine.delete" && current == null) return@transaction
            val proposed = operation.payload["fields"] as? JsonObject
            if (proposed != null && current != null && canonical(current.fields) == canonical(proposed)) return@transaction
            if (current?.updateTime != baseline) throw IntentConflict("La rutina cambió en otro cliente. Revisa la versión actual.", current)
            if (operation.kind == "routine.delete") delete(path,requireNotNull(current))
            else set(path, requireNotNull(proposed), current)
        }
    }
    suspend fun queueSession(scope: OwnerScope, id: String, fields: JsonObject, draft: JsonObject? = null) = localLock.withLock {
        scope.check(); require(fields.string("userId") == scope.uid); encodeFields(fields)
        auth.withScope(scope) { local.submit(scope.uid,id,obj("userId" to str(scope.uid),"fields" to fields),draft) }; notifyQueued()
    }
    /** Capture submission shares the existing queue contract. Mutex first;
     * timer -> owner -> local transaction inside it. No cloud or suspension
     * under the timer/owner/database monitors. */
    suspend fun queueCapture(scope:OwnerScope,capture:String,timer:RestTimer):JsonObject {
        val fields=localLock.withLock {
            scope.check()
            timer.submitCapture(scope,capture){initial,measured->
                val value=Capture.session(measured,fallbackBodyweight=local.setting(scope.uid,"bodyweight").toDoubleOrNull())
                require(value.string("userId")==scope.uid && value.string("sessionId")==capture)
                encodeFields(value)
                if(measured!=initial)local.saveDraft(scope.uid,measured)
                val payload=obj("userId" to str(scope.uid),"fields" to value)
                local.submit(scope.uid,capture,payload,measured)
                // Prove a row really exists even if SQLite ignored an INSERT
                // through a failing trigger; never clear an active rest
                // without the exact local queue intent and submitted draft.
                val operation=local.pending(scope.uid).singleOrNull{it.id==capture}
                check(operation!=null && operation.kind=="session.create" && operation.entity==capture && operation.payload==payload &&
                    local.draft(scope.uid)==measured.with("submitted" to JsonPrimitive(true))){"No se pudo conservar el entrenamiento en la cola local"}
                value
            }
        }
        notifyQueued()
        return fields
    }
    suspend fun deleteSession(scope: OwnerScope, id: String) = enqueue(scope,"session.delete",id,obj())
    suspend fun saveRoutine(scope: OwnerScope, id: String?, fields: JsonObject, baseline: WireDocument?) = localLock.withLock {
        scope.check()
        val entity = id ?: newId()
        require(local.pending(scope.uid).none { it.entity == entity && it.kind.startsWith("routine.") }) { "Espera a resolver el cambio anterior de esta rutina" }
        auth.withScope(scope) { local.enqueue(scope.uid,newId(),"routine.save",entity,obj("userId" to str(scope.uid),"fields" to fields,"baseUpdateTime" to (baseline?.updateTime?.let(::str) ?: JsonNull))) };notifyQueued()
    }
    suspend fun deleteRoutine(scope: OwnerScope, document: WireDocument) = enqueue(scope,"routine.delete",document.id,obj("baseUpdateTime" to (document.updateTime?.let(::str) ?: JsonNull)))
    suspend fun editSession(scope: OwnerScope, document: WireDocument, changes: JsonArray) = localLock.withLock {
        scope.check()
        val pending = local.pending(scope.uid).filter { it.entity == document.id && it.kind.startsWith("session.") }
        require(pending.none { it.status in listOf("conflict","dependency") }) { "Revisa primero los cambios pendientes de este entrenamiento" }
        require(pending.none { it.kind != "session.edit" }) { "Primero sincroniza el entrenamiento guardado" }
        val predecessor=document.projectedOperationId
        require(if(pending.isNotEmpty()) pending.last().id==predecessor else predecessor==null || local.outcome(scope.uid,predecessor)=="applied") { "La versión abierta cambió. Conserva tu texto y revisa la versión actual antes de guardar." }
        val operationId = newId()
        val payload = WorkoutEdit.prepare(document,scope.uid,document.id,operationId,changes,predecessor)
        auth.withScope(scope) { local.enqueue(scope.uid,operationId,"session.edit",document.id,payload,predecessor) }; notifyQueued()
    }
    private suspend fun enqueue(scope: OwnerScope, kind: String, entity: String, payload: JsonObject) = localLock.withLock {
        scope.check(); require(entity.isNotBlank() && '/' !in entity)
        auth.withScope(scope) { local.enqueue(scope.uid,newId(),kind,entity,payload.with("userId" to str(scope.uid))) }; notifyQueued()
    }
    suspend fun retry(scope: OwnerScope) = localLock.withLock {
        scope.check(); local.pending(scope.uid).filter { it.status == "blocked" }.forEach { local.stateOperation(it.id,scope.uid,"pending",null) }; notifyQueued()
    }
    suspend fun dismissConflict(scope: OwnerScope, id: String) = localLock.withLock {
        scope.check(); val operation = local.pending(scope.uid).first { it.id == id }
        require(operation.status in listOf("conflict","dependency")) { "Una operación con resultado incierto se debe verificar antes de descartarla" }
        local.stateOperation(id,scope.uid,"dismissed",null)
    }

    private fun normalizedPreferences(fields: JsonObject): JsonObject {
        val targets = JsonObject(fields["weeklyTargetsByWeek"].fields().mapValues { (_, value) ->
            val record = value.fields(); val n = WorkoutMetrics.target(record)
            mapValue(record.with("targetSessions" to int(n.toLong()), "targetDays" to int((record["targetDays"].scalar() ?: record["targetSessions"].scalar())?.toLongOrNull()?.coerceIn(1,7) ?: 3),
                "savesUsed" to int(record.long("savesUsed").coerceAtLeast(0)), "revision" to int(record.long("revision").coerceAtLeast(0))))
        })
        val latest = targets.keys.maxOrNull()?.let { WorkoutMetrics.target(targets[it].fields()) }
            ?: (fields["weeklyTargetSessions"].scalar() ?: fields["weeklyTargetDays"].scalar())?.toIntOrNull()?.coerceIn(1,7) ?: 3
        return fields.with("weeklyTargetBaselineSessions" to int(WorkoutMetrics.baseline(fields).toLong()),
            "weeklyTargetsByWeek" to mapValue(targets), "weeklyOutcomesByWeek" to (fields["weeklyOutcomesByWeek"] ?: mapValue(obj())),
            "weeklyTargetSessions" to int(latest.toLong()), "weeklyTargetDays" to int(latest.toLong()))
    }
    suspend fun changeTarget(scope: OwnerScope, target: Int) = localLock.withLock {
        scope.check(); require(target in 1..7)
        val week = weekKey(LocalDate.now()); var record = preferences(scope.uid,false)["weeklyTargetsByWeek"].fields()[week]?.fields()
        var parent: String? = null
        val previous=local.pending(scope.uid).filter { it.kind == "target.change" && it.entity == week }
        require(previous.none{it.status in listOf("conflict","dependency")}) { "Revisa primero el objetivo pendiente" }
        previous.forEach { op ->
            record = JsonObject((record ?: obj())+op.payload.getValue("weekRecord").jsonObject).with("revision" to int(op.payload.getValue("baseRevision").jsonPrimitive.long + 1),"operationId" to text(op.id))
            parent=op.id
        }
        val id = newId(); val time = Instant.now().toString()
        val payload = obj("userId" to str(scope.uid),"weekKey" to str(week),"operationId" to str(id),"updatedAtIso" to str(time),
            "baseRevision" to JsonPrimitive(record?.long("revision") ?: 0),"baseOperationId" to (record?.get("operationId").scalar()?.let(::str) ?: JsonNull),
            "baseFingerprint" to str(WorkoutMetrics.fingerprint(record)),
            "weekRecord" to obj("targetSessions" to int(target.toLong()),"targetDays" to int(target.toLong()),
                "savesUsed" to int((record?.long("savesUsed") ?: 0) + 1),"updatedAtIso" to text(time)))
        auth.withScope(scope) { local.enqueue(scope.uid,id,"target.change",week,payload,parent) }; notifyQueued()
    }
    private suspend fun mutateTarget(scope: OwnerScope, operation: PendingOperation): String = cloud.transaction(scope) {
        verifyPolicy(this)
        val path = "app_data/user_preferences"; val receiptPath = "$path/weekly_operations/${operation.id}"
        val current = get(path); val receipt = get(receiptPath); val payload = operation.payload
        if (receipt != null) {
            require(receipt.fields.string("weekKey") == operation.entity && receipt.fields.string("updatedAtIso") == payload["updatedAtIso"].contentOrNull()
                && receipt.fields.long("targetSessions") == payload.getValue("weekRecord").jsonObject.long("targetSessions"))
            return@transaction receipt.fields.string("status")
        }
        var state = normalizedPreferences(current?.fields ?: obj())
        var targets = state["weeklyTargetsByWeek"].fields(); val record = targets[operation.entity]?.fields()
        val matches = (record?.long("revision") ?: 0) == payload.getValue("baseRevision").jsonPrimitive.long
            && record?.get("operationId").scalar() == payload["baseOperationId"].contentOrNull()
            && WorkoutMetrics.fingerprint(record) == payload["baseFingerprint"].contentOrNull()
            && state["weeklyOutcomesByWeek"].fields()[operation.entity] == null
        val fields = obj("status" to text(if(matches) "applied" else "conflict"),"operationId" to text(operation.id),"weekKey" to text(operation.entity),
            "targetSessions" to payload.getValue("weekRecord").jsonObject.getValue("targetSessions"),"updatedAtIso" to text(payload.getValue("updatedAtIso").jsonPrimitive.content))
        if (!matches) {
            set(receiptPath,fields.with("currentRevision" to int(record?.long("revision") ?: 0)),null); return@transaction "conflict"
        }
        val next = state.long("preferencesRevision") + 1
        targets = targets.with(operation.entity to mapValue(JsonObject((record ?: obj())+payload.getValue("weekRecord").jsonObject).with("revision" to int((record?.long("revision") ?: 0)+1),
            "operationId" to text(operation.id),"commitRevision" to int(next),"pending" to bool(false))))
        state = normalizedPreferences(state.with("weeklyTargetsByWeek" to mapValue(targets),
            "weeklyOutcomesByWeek" to mapValue(state["weeklyOutcomesByWeek"].fields().without(operation.entity))))
            .with("preferencesRevision" to int(next),"schemaVersion" to int(3),"updatedAtIso" to text(payload.getValue("updatedAtIso").jsonPrimitive.content),
                "updatedAt" to timestamp(Instant.parse(payload.getValue("updatedAtIso").jsonPrimitive.content)))
        set(path,state,current); set(receiptPath,fields.with("revision" to int((record?.long("revision") ?: 0)+1)),null); "applied"
    }
    private suspend fun finalizeWeeks(scope: OwnerScope, sessions: List<WireDocument>, observed: WireDocument?, observedRevision: Long) {
        // Match the web: observing a new empty account must not freeze its past
        // before the owner has saved their first (possibly backdated) workout.
        if(sessions.isEmpty())return
        val expected = normalizedPreferences(observed?.fields ?: obj()); val stats = WorkoutMetrics.weekly(sessions,expected)
        val candidates = stats.timeline.filter { !it.current && !it.frozen }
        if (candidates.isEmpty()) return
        auth.withScope(scope){local.invalidateBackup(scope.uid)}
        cloud.transaction(scope) {
            verifyPolicy(this)
            val current = get("app_data/user_preferences"); val counter = get("app_data/session_revision")
            if (revision(counter) != observedRevision) return@transaction
            // Whatever this phone saved meanwhile is counted before closing a week.
            if (local.pending(scope.uid).isNotEmpty()) return@transaction
            val state = normalizedPreferences(current?.fields ?: obj()); val serverTargets = state["weeklyTargetsByWeek"].fields()
            val expectedTargets = expected["weeklyTargetsByWeek"].fields(); var outcomes = state["weeklyOutcomesByWeek"].fields(); var changed = false
            candidates.forEach { row ->
                if (outcomes[row.key] != null) return@forEach
                val sk = serverTargets.keys.filter { it <= row.key }.maxOrNull(); val ek = expectedTargets.keys.filter { it <= row.key }.maxOrNull()
                val sr = sk?.let { serverTargets[it].fields() }; val er = ek?.let { expectedTargets[it].fields() }
                if (sk != ek || sr?.long("revision") != er?.long("revision") || sr?.get("operationId").scalar() != er?.get("operationId").scalar()
                    || WorkoutMetrics.fingerprint(sr) != WorkoutMetrics.fingerprint(er) || (sr?.let { WorkoutMetrics.target(it) } ?: WorkoutMetrics.baseline(state)) != row.target) return@forEach
                outcomes = outcomes.with(row.key to mapValue(obj("sessionCount" to int(row.count.toLong()),"activeSessions" to int(row.count.toLong()),
                    "activeDays" to int(row.activeDays.toLong()),"targetSessions" to int(row.target.toLong()),"targetDays" to int(row.target.toLong()),
                    "met" to bool(row.met),"lockedAtIso" to text(Instant.now().toString())))); changed = true
            }
            if (changed) set("app_data/user_preferences",state.with("weeklyOutcomesByWeek" to mapValue(outcomes),"preferencesRevision" to int(state.long("preferencesRevision")+1),"schemaVersion" to int(3)),current)
        }
        val current = cloud.get(scope,"app_data/user_preferences"); scope.check(); auth.withScope(scope) { local.replace(scope.uid,"preferences",listOfNotNull(current),true) }
    }

    suspend fun exportBackup(scope:OwnerScope,online:Boolean):String=syncLock.withLock {
        localLock.withLock { PortableBackup(auth,local,cloud).export(scope,online) }
    }
    suspend fun importRoutines(scope:OwnerScope,payload:JsonObject)=localLock.withLock {
        scope.check();val time=Instant.now()
        val operations=payload.getValue("routines").jsonArray.map { item ->
            val source=item.jsonObject;val id=newId()
            val created=source["createdAt"].contentOrNull()?.let { java.time.OffsetDateTime.parse(it).toInstant() } ?: time
            val updated=source["updatedAt"].contentOrNull()?.let { java.time.OffsetDateTime.parse(it).toInstant() } ?: time
            val fields=obj("name" to text(source.getValue("name").jsonPrimitive.content),"exercises" to wireValue(source.getValue("exercises")),
                "createdAt" to timestamp(created),"updatedAt" to timestamp(updated))
            require(fields.toString().toByteArray().size<800000) { "La rutina supera el tamaño admitido" }
            PendingOperation(0,scope.uid,newId(),"routine.save",id,obj("userId" to str(scope.uid),"fields" to fields,"baseUpdateTime" to JsonNull),"pending",null)
        }
        auth.withScope(scope){local.enqueueBatch(scope.uid,operations)};notifyQueued()
    }

    internal fun validEditReceipt(receipt: WireDocument?, payload: JsonObject, intentHash: String? = null): Boolean {
        val f = receipt?.fields ?: return false
        fun identity(value:String)=Regex("[a-zA-Z0-9_-]{20,128}").matches(value)
        fun index(value:JsonElement?):Boolean {
            val raw=value as? JsonObject ?: return false
            val integer=raw["integerValue"] as? JsonPrimitive ?: return false
            return raw.keys==setOf("integerValue") && integer.isString && integer.content.toLongOrNull()?.let{it in 0..9007199254740991L}==true
        }
        val proof=f["proof"]?.objectOrEmpty()?.get("arrayValue") as? JsonObject ?: return false
        val rows=proof["values"] as? JsonArray ?: if(proof.isEmpty())JsonArray(emptyList()) else return false
        if(rows.size>500 || rows.any { row ->
            val item=row.fields();val sets=item["sets"]?.objectOrEmpty()?.get("arrayValue") as? JsonObject
            val values=sets?.get("values") as? JsonArray ?: if(sets?.isEmpty()==true)JsonArray(emptyList())else null
            item.keys!=setOf("index","sets") || !index(item["index"]) || values==null || values.any{!index(it)}
        })return false
        return f.keys == setOf("sessionId","operationId","kind","status","intentHash","afterHash","revision","baseUpdateTime","predecessorOperationId","proof")
            && f.string("sessionId") == payload["sessionId"].contentOrNull() && f.string("operationId") == payload["operationId"].contentOrNull()
            && identity(f.string("operationId")) && (f["predecessorOperationId"]==nil() || identity(f.string("predecessorOperationId")))
            && f.string("kind") == "edit" && f.string("status") in listOf("applied","conflict","deleted")
            && Regex("[a-f0-9]{64}").matches(f.string("intentHash")) && (intentHash == null || f.string("intentHash") == intentHash)
            && f.long("revision",-1) >= 0 && f.string("baseUpdateTime").isNotBlank()
            && (if (f.string("status") == "applied") Regex("[a-f0-9]{64}").matches(f.string("afterHash")) else f["afterHash"] == nil())
    }
    private suspend fun commitEdit(scope: OwnerScope, payload: JsonObject): String {
        WorkoutEdit.validate(payload); require(payload["userId"].contentOrNull() == scope.uid)
        val id = payload.getValue("sessionId").jsonPrimitive.content; val operation = payload.getValue("operationId").jsonPrimitive.content
        val fingerprint = hash(payload)
        val global = cloud.get(scope,"runtime_config/saved_edit_protocol",global=true)
        require(global?.fields?.string("epoch") == "gym-saved-edit-v1" && global.fields.long("version") == 1L)
        repeat(4) { attempt ->
            var observed = -1L
            try {
                return cloud.transaction(scope) {
                    verifyPolicy(this)
                    val receipt = get("session_edits/$operation")
                    if (receipt != null) { require(validEditReceipt(receipt,payload,fingerprint)); return@transaction receipt.fields.string("status") }
                    val current = get("sesiones_entrenamiento/$id"); val counter = get("app_data/session_revision"); val head = get("session_edit_heads/$id")
                    observed = revision(counter)
                    val baseline = WireDocument.decode(payload.getValue("baseline").jsonObject)
                    var status = if (current == null) "deleted" else "applied"
                    val predecessor = payload["predecessorOperationId"].contentOrNull()
                    if (current != null) {
                        if (predecessor == null) {
                            if (current.updateTime != baseline.updateTime || canonical(encodeFields(current.fields)) != canonical(payload.getValue("baseline").jsonObject.getValue("fields"))) status = "conflict"
                        } else {
                            val previous = get("session_edits/$predecessor") ?: throw ApiFailure(0,"UNAVAILABLE","La edición anterior sigue pendiente")
                            if (!validEditReceipt(previous,obj("sessionId" to str(id),"operationId" to str(predecessor))) || previous.fields.string("status") != "applied"
                                || head?.fields?.string("lastOperationId") != predecessor || previous.fields.string("afterHash") != hash(encodeFields(current.fields))
                                || canonical(encodeFields(current.fields)) != canonical(payload.getValue("baseline").jsonObject.getValue("fields"))) status = "conflict"
                        }
                    }
                    var receiptFields = obj("sessionId" to text(id),"operationId" to text(operation),"kind" to text("edit"),"status" to text(status),
                        "intentHash" to text(fingerprint),"afterHash" to nil(),"revision" to int(observed),"baseUpdateTime" to text(requireNotNull(baseline.updateTime)),
                        "predecessorOperationId" to (predecessor?.let(::text) ?: nil()),"proof" to arrayValue(emptyList()))
                    if (status == "applied") {
                        val projected = WorkoutEdit.project(payload); val fields = encodeFields(projected.fields); val next = observed+1
                        receiptFields = receiptFields.with("afterHash" to text(hash(fields)),"revision" to int(next),"baseUpdateTime" to text(requireNotNull(current?.updateTime)),
                            "proof" to arrayValue(payload.getValue("proof").jsonArray.map { p ->
                                mapValue(obj("index" to int(p.jsonObject.getValue("index").jsonPrimitive.long),"sets" to arrayValue(p.jsonObject.getValue("sets").jsonArray.map { int(it.jsonPrimitive.long) })))
                            }))
                        set("sesiones_entrenamiento/$id",fields,current,WorkoutEdit.fieldPaths(payload))
                        set("app_data/session_revision",obj("revision" to int(next),"lastSessionId" to text(id)),counter)
                        set("session_edit_heads/$id",obj("sessionId" to text(id),"lastOperationId" to text(operation),"revision" to int(next)),head)
                    }
                    set("session_edits/$operation",receiptFields,null); status
                }
            } catch (failure: ApiFailure) {
                if (failure.status != 403 || attempt == 3) throw failure
                val after = revision(cloud.get(scope,"app_data/session_revision"))
                val receipt = cloud.get(scope,"session_edits/$operation")
                if (validEditReceipt(receipt,payload,fingerprint)) return requireNotNull(receipt).fields.string("status")
                if (observed < 0 || after <= observed) throw failure
            }
        }
        error("Edición conservada para reintento")
    }
}
