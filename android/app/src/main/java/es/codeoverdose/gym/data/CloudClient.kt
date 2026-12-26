package es.codeoverdose.gym.data

import es.codeoverdose.gym.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.URLEncoder
import java.time.Instant

class CloudClient(private val auth: AuthStore, projectId:String=BuildConfig.FIREBASE_PROJECT,
    private val endpoint:String="https://firestore.googleapis.com/v1/") {
    init {
        require(Regex("[a-z0-9][a-z0-9-]{0,62}").matches(projectId))
        require(BuildConfig.DEBUG || (projectId==BuildConfig.FIREBASE_PROJECT && endpoint=="https://firestore.googleapis.com/v1/"))
    }
    val database = "projects/$projectId/databases/(default)"
    val documents = "$database/documents"
    fun name(scope: OwnerScope, path: String) = "$documents/users/${scope.uid}/$path"
    private fun encoded(path: String) = path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    suspend fun request(scope: OwnerScope, method: String, resource: String, body: JsonElement? = null): JsonElement = withContext(Dispatchers.IO) {
        scope.check()
        val token = auth.token(scope)
        scope.check()
        val result = try { Http.send(method, endpoint.trimEnd('/')+"/$resource", body, token) }
        catch (failure: ApiFailure) {
            if (failure.status != 401) throw failure
            val renewed = auth.token(scope, force = true); scope.check()
            Http.send(method, endpoint.trimEnd('/')+"/$resource", body, renewed)
        }
        scope.check(); result
    }
    suspend fun get(scope: OwnerScope, path: String, transaction: String? = null, global: Boolean = false): WireDocument? {
        val resource = if (global) "$documents/${encoded(path)}" else "$documents/users/${encoded(scope.uid)}/${encoded(path)}"
        return try {
            val expected = if (global) "$documents/$path" else name(scope, path)
            val raw = if(transaction==null) request(scope,"GET",resource).jsonObject else {
                // BatchGet carries the transaction bytes in JSON and works with
                // both the production REST API and the actual local rules engine.
                val response=request(scope,"POST","$documents:batchGet",obj("documents" to JsonArray(listOf(str(expected))),"transaction" to str(transaction))) as? JsonArray
                    ?: error("Invalid transactional read acknowledgement")
                require(response.size==1)
                val result=response.single().jsonObject
                Instant.parse(requireNotNull(result["readTime"].contentOrNull()))
                if(result["missing"]!=null) {
                    require(result["missing"].contentOrNull()==expected && result["found"]==null)
                    return null
                }
                require(result["missing"]==null)
                result.getValue("found").jsonObject
            }
            require(raw["name"].contentOrNull() == expected && (raw["fields"] == null || raw["fields"] is JsonObject)) { "Invalid document acknowledgement" }
            Instant.parse(requireNotNull(raw["updateTime"].contentOrNull()))
            encodeFields(raw["fields"].objectOrEmpty())
            WireDocument.parse(raw)
        }
        catch (failure: ApiFailure) { if (failure.status == 404) null else throw failure }
    }
    suspend fun list(scope: OwnerScope, collection: String): List<WireDocument> {
        require(collection in listOf("routines", "sesiones_entrenamiento"))
        val result = mutableListOf<WireDocument>(); var cursor: String? = null; val seen = mutableSetOf<String>()
        do {
            scope.check()
            var query = obj("from" to JsonArray(listOf(obj("collectionId" to str(collection)))),
                "orderBy" to JsonArray(listOf(obj("field" to obj("fieldPath" to str("__name__")), "direction" to str("ASCENDING")))),
                "limit" to JsonPrimitive(100))
            cursor?.let { query = query.with("startAt" to obj("values" to JsonArray(listOf(obj("referenceValue" to str(it)))), "before" to JsonPrimitive(false))) }
            val response = request(scope, "POST", "$documents/users/${encoded(scope.uid)}:runQuery", obj("structuredQuery" to query)) as? JsonArray
                ?: throw ApiFailure(0, "INVALID_ACK", "Respuesta de historial inválida; se conserva la caché anterior.")
            require(response.isNotEmpty() && response.any { it.objectOrEmpty()["readTime"].contentOrNull()?.let { time -> runCatching { Instant.parse(time) }.isSuccess } == true }) { "Missing query read time" }
            val page = response.mapNotNull { item ->
                val raw = item.jsonObject["document"] ?: return@mapNotNull null
                val document = WireDocument.parse(raw.jsonObject)
                val prefix="${name(scope,collection)}/"
                require(document.name.startsWith(prefix) && document.name.removePrefix(prefix).let{it.isNotBlank() && '/' !in it} && seen.add(document.name)) { "Unexpected query document" }
                Instant.parse(requireNotNull(document.updateTime)); encodeFields(document.fields); document
            }
            result += page
            cursor = if (page.size == 100) page.last().name else null
        } while (cursor != null)
        return result
    }
    suspend fun commit(scope: OwnerScope, writes: List<JsonObject>, transaction: String? = null): JsonObject {
        val body = obj("writes" to JsonArray(writes)).let { if (transaction == null) it else it.with("transaction" to str(transaction)) }
        val raw = request(scope, "POST", "$documents:commit", body).jsonObject
        Instant.parse(requireNotNull(raw["commitTime"].contentOrNull()))
        val results = raw["writeResults"] as? JsonArray ?: if (writes.isEmpty()) JsonArray(emptyList()) else error("Missing commit acknowledgement")
        require(results.size == writes.size) { "Partial commit acknowledgement; intent retained" }
        results.forEachIndexed { index, result ->
            if (writes[index]["update"] != null) Instant.parse(requireNotNull(result.jsonObject["updateTime"].contentOrNull()))
        }
        return raw
    }
    inner class Transaction(val scope: OwnerScope, val id: String) {
        val writes = mutableListOf<JsonObject>()
        suspend fun get(path: String, global: Boolean = false) = this@CloudClient.get(scope, path, id, global)
        fun set(path: String, fields: JsonObject, current: WireDocument?, masks: List<String>? = null) {
            writes += write(name(scope, path), fields, current, masks)
        }
        fun delete(path: String, current: WireDocument) {
            writes += obj("delete" to str(name(scope, path)), "currentDocument" to obj("updateTime" to str(requireNotNull(current.updateTime))))
        }
    }
    suspend fun <T> transaction(scope: OwnerScope, block: suspend Transaction.() -> T): T {
        repeat(5) { attempt ->
            val id = request(scope, "POST", "$documents:beginTransaction", obj("options" to obj("readWrite" to obj()))).jsonObject.getValue("transaction").jsonPrimitive.content
            try {
                val tx = Transaction(scope, id)
                val result = tx.block(); scope.check()
                if(tx.writes.isEmpty()) {
                    // A verified read-only/no-op result has no writes to acknowledge.
                    // Release its transaction rather than expecting a Commit timestamp
                    // from an empty commit (the local engine correctly returns {}).
                    request(scope,"POST","$documents:rollback",obj("transaction" to str(id)))
                } else commit(scope,tx.writes,id)
                scope.check(); return result
            } catch (failure: Exception) {
                runCatching { request(scope, "POST", "$documents:rollback", obj("transaction" to str(id))) }
                if (failure is ApiFailure && (failure.status == 409 || failure.rpc == "ABORTED") && attempt < 4) return@repeat
                throw failure
            }
        }
        error("No se pudo completar la transacción")
    }
    companion object {
        fun write(name: String, fields: JsonObject, current: WireDocument?, masks: List<String>? = null): JsonObject {
            var result = obj("update" to obj("name" to str(name), "fields" to fields),
                "currentDocument" to (current?.updateTime?.let { obj("updateTime" to str(it)) } ?: obj("exists" to JsonPrimitive(false))))
            masks?.let { result = result.with("updateMask" to obj("fieldPaths" to JsonArray(it.map(::str)))) }
            return result
        }
    }
}
