package es.codeoverdose.gym.data

import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.Instant

val json = Json { ignoreUnknownKeys = false; isLenient = false }
fun obj(vararg pairs: Pair<String, JsonElement>) = JsonObject(linkedMapOf(*pairs))
fun str(value: String) = JsonPrimitive(value)
fun int(value: Long) = obj("integerValue" to str(value.toString()))
fun text(value: String) = obj("stringValue" to str(value))
fun number(value: Double): JsonObject {
    require(value.isFinite())
    return obj("doubleValue" to JsonPrimitive(value))
}
fun bool(value: Boolean) = obj("booleanValue" to JsonPrimitive(value))
fun nil() = obj("nullValue" to JsonNull)
fun timestamp(value: Instant) = obj("timestampValue" to str(value.toString()))
fun mapValue(fields: JsonObject) = obj("mapValue" to obj("fields" to fields))
fun arrayValue(values: List<JsonElement>) = obj("arrayValue" to obj("values" to JsonArray(values)))
fun JsonElement?.objectOrEmpty() = this as? JsonObject ?: JsonObject(emptyMap())
fun JsonElement?.contentOrNull() = (this as? JsonPrimitive)?.contentOrNull
fun JsonElement?.fields() = objectOrEmpty()["mapValue"].objectOrEmpty()["fields"].objectOrEmpty()
fun JsonElement?.values() = (objectOrEmpty()["arrayValue"].objectOrEmpty()["values"] as? JsonArray)?.toList() ?: emptyList()
fun JsonElement?.scalar(): String? {
    val value = this as? JsonObject ?: return null
    return listOf("stringValue", "integerValue", "doubleValue", "timestampValue").firstNotNullOfOrNull { value[it].contentOrNull() }
}
fun JsonObject.string(key: String, fallback: String = "") = this[key].scalar() ?: fallback
fun JsonObject.long(key: String, fallback: Long = 0L) = this[key].scalar()?.toLongOrNull() ?: fallback
fun JsonObject.double(key: String, fallback: Double = 0.0) = this[key].scalar()?.toDoubleOrNull() ?: fallback
fun JsonObject.with(vararg entries: Pair<String, JsonElement>): JsonObject = JsonObject(toMutableMap().apply { putAll(entries) })
fun JsonObject.without(vararg keys: String) = JsonObject(filterKeys { it !in keys })

data class WireDocument(val name: String, val fields: JsonObject, val updateTime: String? = null, val createTime: String? = null,
    // Local provenance travels with an opened editor, never into a Firestore document.
    val projectedOperationId: String? = null) {
    val id: String get() = name.substringAfterLast('/')
    fun raw() = JsonObject(buildMap {
        put("name", str(name)); put("fields", fields)
        updateTime?.let { put("updateTime", str(it)) }; createTime?.let { put("createTime", str(it)) }
    })
    fun encoded() = raw().with("fields" to encodeFields(fields))
    companion object {
        fun parse(raw: JsonObject):WireDocument {
            require(raw["fields"]==null || raw["fields"] is JsonObject)
            return WireDocument(requireNotNull(raw["name"].contentOrNull()), raw["fields"].objectOrEmpty(),raw["updateTime"].contentOrNull(), raw["createTime"].contentOrNull())
        }
        fun decode(raw: JsonObject) = parse(raw.with("fields" to decodeFields(raw["fields"].objectOrEmpty())))
    }
}

/** ECMAScript's shortest round-tripping decimal representation, including its exponent thresholds. */
fun jsNumber(value: Double): String {
    require(value.isFinite())
    if (value == 0.0) return "0"
    val exact = BigDecimal(value)
    var shortest: BigDecimal? = null
    for (precision in 1..17) {
        val candidates = listOf(RoundingMode.HALF_EVEN, RoundingMode.DOWN, RoundingMode.UP)
            .map { exact.round(MathContext(precision, it)).stripTrailingZeros() }
            .distinct().filter { it.toDouble().toBits() == value.toBits() }
        if (candidates.isNotEmpty()) {
            shortest = candidates.minWith(compareBy<BigDecimal> { it.subtract(exact).abs() }
                .thenBy { it.unscaledValue().abs().mod(BigInteger.valueOf(2)).toInt() })
            break
        }
    }
    val result = requireNotNull(shortest)
    val magnitude = kotlin.math.abs(value)
    if (magnitude >= 1e-6 && magnitude < 1e21) return result.toPlainString()
    val digits = result.unscaledValue().abs().toString()
    val exponent = digits.length - result.scale() - 1
    val mantissa = digits.take(1) + if (digits.length > 1) "." + digits.drop(1) else ""
    return (if (value < 0) "-" else "") + mantissa + "e" + (if (exponent >= 0) "+" else "") + exponent
}

private fun indexKey(key: String): Long? = key.toLongOrNull()?.takeIf { it in 0..4294967294L && it.toString() == key }
fun canonical(value: JsonElement): JsonElement = when (value) {
    is JsonObject -> JsonObject(value.keys.sortedWith { a, b ->
        val ai = indexKey(a); val bi = indexKey(b)
        when { ai != null && bi != null -> ai.compareTo(bi); ai != null -> -1; bi != null -> 1; else -> a.compareTo(b) }
    }.associateWith { canonical(value.getValue(it)) })
    is JsonArray -> JsonArray(value.map(::canonical))
    is JsonPrimitive -> if (!value.isString && value != JsonNull && value.booleanOrNull == null) {
        val n = value.content.toDoubleOrNull()
        if (n != null && n.isFinite()) json.parseToJsonElement(jsNumber(n)) else value
    } else value
}
fun hash(value: JsonElement): String = MessageDigest.getInstance("SHA-256")
    .digest(canonical(value).toString().toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

fun encodeFields(fields: JsonObject): JsonObject = transformFields(fields, false, 0)
fun decodeFields(fields: JsonObject): JsonObject = transformFields(fields, true, 0)
private fun transformFields(fields: JsonObject, decode: Boolean, depth: Int): JsonObject =
    JsonObject(fields.toSortedMap().mapValues { transformValue(it.value, decode, depth + 1) })
private fun transformValue(input: JsonElement, decode: Boolean, depth: Int): JsonElement {
    require(depth <= 100) { "Document nesting exceeds limit" }
    val value = input as? JsonObject ?: error("Invalid Firestore value")
    require(value.size == 1)
    val type = value.keys.single()
    val raw = value.getValue(type)
    val transformed: JsonElement = when (type) {
        "nullValue" -> { require(raw == JsonNull); JsonNull }
        "booleanValue" -> { require((raw as? JsonPrimitive)?.let { !it.isString && it.booleanOrNull != null } == true); raw }
        "integerValue" -> {
            val s = requireNotNull(raw.contentOrNull()); require((raw as JsonPrimitive).isString)
            require(Regex("-?(?:0|[1-9]\\d*)").matches(s)); require(s.toBigInteger() in BigInteger.valueOf(Long.MIN_VALUE)..BigInteger.valueOf(Long.MAX_VALUE)); raw
        }
        "doubleValue" -> {
            val primitive = raw as? JsonPrimitive ?: error("Invalid double")
            val s = primitive.content
            require(!decode || primitive.isString)
            if (s in listOf("NaN", "Infinity", "-Infinity")) str(s) else {
                require(Regex("-?(?:0|[1-9]\\d*)(?:\\.\\d+)?(?:[eE][+-]?\\d+)?").matches(s))
                val n = s.toDouble(); require(n.isFinite())
                require(n != 0.0 || !Regex("[1-9]").containsMatchIn(s.substringBefore('e').substringBefore('E'))) { "Double underflow" }
                if (decode) JsonPrimitive(n) else str(if (primitive.isString) s else if (n.toRawBits() == (-0.0).toRawBits()) "-0" else jsNumber(n))
            }
        }
        "timestampValue" -> {
            val s = requireNotNull(raw.contentOrNull()); require((raw as? JsonPrimitive)?.isString == true)
            require(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?Z").matches(s))
            require(s.take(4).toInt() in 1..9999 && s.substring(17,19).toInt() <= 59)
            java.time.LocalDateTime.parse(s.removeSuffix("Z")); Instant.parse(s); raw
        }
        "stringValue", "bytesValue", "referenceValue" -> {
            require((raw as? JsonPrimitive)?.isString == true)
            if (type == "bytesValue") require(Regex("(?:[A-Za-z0-9+/_-]{4})*(?:[A-Za-z0-9+/_-]{2}(?:==)?|[A-Za-z0-9+/_-]{3}=?)?").matches(raw.content))
            if (type == "referenceValue") require(Regex("projects/[^/]+/databases/[^/]+/documents/.+").matches(raw.content))
            raw
        }
        "arrayValue" -> {
            val a = raw as? JsonObject ?: error("Invalid array"); require(a.keys.all { it == "values" })
            if ("values" in a) obj("values" to JsonArray((a["values"] as JsonArray).map { transformValue(it, decode, depth + 1) })) else a
        }
        "mapValue" -> {
            val m = raw as? JsonObject ?: error("Invalid map"); require(m.keys.all { it == "fields" })
            if ("fields" in m) obj("fields" to transformFields(m["fields"] as JsonObject, decode, depth + 1)) else m
        }
        "geoPointValue" -> {
            val g = raw as? JsonObject ?: error("Invalid geo point"); require(g.keys.all { it in listOf("latitude", "longitude") })
            JsonObject(g.mapValues { (key, v) ->
                require(!decode || (v as? JsonPrimitive)?.isString == true)
                val n = v.contentOrNull()?.toDoubleOrNull() ?: error("Invalid coordinate")
                require(n.isFinite() && kotlin.math.abs(n) <= if (key == "latitude") 90 else 180)
                if (decode) JsonPrimitive(n) else str(if ((v as JsonPrimitive).isString) v.content else if(n.toRawBits()==(-0.0).toRawBits()) "-0" else jsNumber(n))
            })
        }
        else -> error("Unsupported Firestore type: $type")
    }
    return obj(type to transformed)
}
