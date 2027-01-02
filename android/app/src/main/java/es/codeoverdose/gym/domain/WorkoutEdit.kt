package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import kotlin.math.floor

fun roundedTenth(value: Double): Double {
    val rounded = floor(value * 10.0 + 0.5) / 10.0
    return if (rounded == 0.0 && (value < 0 || value.toRawBits() == (-0.0).toRawBits())) -0.0 else rounded
}
fun decimalInput(source: String, min: Double = 0.0, max: Double = 500.0, round: Boolean = false): Double {
    require(Regex((if (min < 0) "[+-]?" else "") + "(?:\\d+(?:[.,]\\d{1,2})?|[.,]\\d{1,2})").matches(source)) { "Introduce un número completo, con hasta dos decimales" }
    val value = source.replace(',', '.').toDouble()
    require(value.isFinite() && value in min..max) { "Valor fuera del intervalo $min–$max" }
    return if (round) roundedTenth(value) else value
}
fun integerInput(source: String, max: Long = 1000): Long {
    require(Regex("\\d+").matches(source)) { "Las repeticiones deben ser enteras" }
    return (source.toLongOrNull() ?: error("Número demasiado grande")).also { require(it in 0..max) { "Valor fuera del intervalo 0–$max" } }
}
fun firstValue(fields: JsonObject, keys: List<String>): JsonElement? = keys.firstOrNull { fields[it] != null && fields[it] != nil() }?.let { fields[it] }
fun loadType(exercise: JsonObject): String = firstValue(exercise,listOf("tipoCarga", "loadType", "load_type", "tipo_carga"))
    .scalar()?.trim()?.lowercase()?.takeIf { it == "bodyweight" } ?: "external"

object WorkoutEdit {
    private val operationPattern = Regex("[a-zA-Z0-9_-]{20,128}")
    fun assertDocument(document: WireDocument, uid: String, sessionId: String) {
        require(uid.isNotBlank() && '/' !in uid && sessionId.isNotBlank() && '/' !in sessionId)
        require(document.name.endsWith("/documents/users/$uid/sesiones_entrenamiento/$sessionId") && document.updateTime != null)
        require(Regex("projects/[^/]+/databases/[^/]+/documents/users/[^/]+/sesiones_entrenamiento/[^/]+").matches(document.name))
        encodeFields(document.fields)
    }
    fun prepare(document: WireDocument, uid: String, sessionId: String, operationId: String,
        changes: JsonArray, predecessor: String? = null): JsonObject {
        assertDocument(document, uid, sessionId); require(operationPattern.matches(operationId))
        require(changes.isNotEmpty() && changes.size <= 500)
        require(predecessor == null || (operationPattern.matches(predecessor) && predecessor != operationId))
        val baseline = WireDocument.decode(document.encoded())
        val seen = mutableSetOf<String>()
        var fields = baseline.fields
        changes.forEach { change ->
            val c = change.jsonObject
            listOf("exerciseIndex","setIndex").forEach { key -> c[key]?.let { require(it is JsonPrimitive && !it.isString && it.intOrNull?.let { n -> n >= 0 } == true) } }
            val path = listOf(c["field"].contentOrNull(), c["exerciseIndex"].contentOrNull(), c["setIndex"].contentOrNull()).joinToString("|")
            require(seen.add(path)) { "Cambio duplicado" }; fields = applyChange(fields, c)
        }
        require(canonical(encodeFields(fields)) != canonical(encodeFields(baseline.fields))) { "No hay cambios" }
        val proof = changes.map { it.jsonObject }.filter { it["exerciseIndex"] != null }
            .groupBy { it.getValue("exerciseIndex").jsonPrimitive.int }.toSortedMap().map { (exercise, list) ->
                obj("index" to JsonPrimitive(exercise), "sets" to JsonArray(list.mapNotNull { it["setIndex"]?.jsonPrimitive?.int }.distinct().sorted().map(::JsonPrimitive)))
            }
        require(proof.size <= 500 && proof.sumOf { (it["sets"] as JsonArray).size } <= 500)
        return obj("version" to JsonPrimitive(1), "userId" to str(uid), "sessionId" to str(sessionId), "operationId" to str(operationId),
            "predecessorOperationId" to (predecessor?.let(::str) ?: JsonNull), "baseline" to baseline.encoded(),
            "changes" to changes, "proof" to JsonArray(proof))
    }
    fun validate(payload: JsonObject): JsonObject {
        require(payload.keys == setOf("version", "userId", "sessionId", "operationId", "predecessorOperationId", "baseline", "changes", "proof"))
        require(payload["version"]?.jsonPrimitive?.int == 1)
        val expected = prepare(WireDocument.decode(payload.getValue("baseline").jsonObject), payload.getValue("userId").jsonPrimitive.content,
            payload.getValue("sessionId").jsonPrimitive.content, payload.getValue("operationId").jsonPrimitive.content,
            payload.getValue("changes").jsonArray, payload["predecessorOperationId"].contentOrNull())
        require(canonical(expected) == canonical(payload)) { "Intento de edición alterado" }; return payload
    }
    fun project(payload: JsonObject): WireDocument {
        validate(payload)
        val baseline = WireDocument.decode(payload.getValue("baseline").jsonObject)
        var fields = baseline.fields
        payload.getValue("changes").jsonArray.forEach { fields = applyChange(fields, it.jsonObject) }
        return baseline.copy(fields = fields)
    }
    fun fieldPaths(payload: JsonObject): List<String> = payload.getValue("changes").jsonArray.map { c ->
        when (c.jsonObject["field"].contentOrNull()) { "label" -> "nombreEntrenamiento"; "notes" -> "notas"; else -> "ejercicios" }
    }.distinct()

    private fun applyChange(fields: JsonObject, change: JsonObject): JsonObject {
        require(change.keys.all { it in listOf("field", "exerciseIndex", "setIndex", "value") })
        val field = requireNotNull(change["field"].contentOrNull())
        val value = requireNotNull(change["value"].contentOrNull())
        fun checkedText(max: Int, required: Boolean = false): JsonObject {
            require((change["value"] as? JsonPrimitive)?.isString == true && value.length <= max && (!required || value.isNotBlank()))
            return text(value)
        }
        if (field in listOf("label", "notes")) {
            require(change["exerciseIndex"] == null && change["setIndex"] == null)
            return fields.with((if (field == "label") "nombreEntrenamiento" else "notas") to checkedText(if (field == "label") 200 else 10000, field == "label"))
        }
        val index = change.getValue("exerciseIndex").jsonPrimitive.int
        val exercises = fields["ejercicios"].values().toMutableList(); require(index in exercises.indices)
        var exercise = exercises[index].fields(); require(exercise.isNotEmpty())
        when (field) {
            "exerciseNotes" -> { require(change["setIndex"] == null); exercise = exercise.with("notasEjercicio" to checkedText(10000)) }
            "recordedDurationSeconds" -> {
                require(change["setIndex"] == null); exercise = exercise.with("duracionRegistradaSegundos" to int(integerInput(value, 604800)))
            }
            "weight", "reps" -> {
                val setIndex = change.getValue("setIndex").jsonPrimitive.int
                val sets = exercise["sets"].values().toMutableList(); require(setIndex in sets.indices)
                var set = sets[setIndex].fields(); require(set.isNotEmpty())
                fun assign(primary: String, aliases: List<String>, v: JsonElement) {
                    set = set.with(primary to v)
                    aliases.filter { it in set }.forEach { set = set.with(it to v) }
                }
                if (field == "reps") assign("reps", listOf("repeticiones"), int(integerInput(value)))
                else {
                    val bodyweight = loadType(exercise) == "bodyweight"
                    val weight = decimalInput(value, if (bodyweight) -500.0 else 0.0, 500.0, true)
                    assign("peso", listOf("weight"), number(weight))
                    if (bodyweight) {
                        val bw = firstValue(fields,listOf("pesoUsuario","userWeight")).scalar()?.let { raw ->
                            if (!Regex("[+-]?(?:\\d+(?:[.,]\\d+)?|[.,]\\d+)").matches(raw)) null else raw.replace(',','.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
                        }
                        if (bw == null) set = set.without("pesoTotal", "totalWeight", "total_load")
                        else assign("pesoTotal", listOf("totalWeight", "total_load"), number(roundedTenth(roundedTenth(bw) + weight)))
                    }
                }
                sets[setIndex] = mapValue(set); exercise = exercise.with("sets" to arrayValue(sets))
            }
            else -> error("Campo no editable")
        }
        exercises[index] = mapValue(exercise)
        return fields.with("ejercicios" to arrayValue(exercises))
    }
}
