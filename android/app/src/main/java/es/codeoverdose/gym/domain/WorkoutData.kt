package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import java.time.*
import java.time.temporal.TemporalAdjusters
import java.util.UUID

fun newId() = UUID.randomUUID().toString()
fun weekKey(date: LocalDate) = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
fun sessionInstant(document: WireDocument): Instant? = listOf("fecha", "fechaIso", "date").firstNotNullOfOrNull { key ->
    runCatching { Instant.parse(document.fields[key].scalar()) }.getOrNull()
}
fun sessionDate(document: WireDocument, zone: ZoneId = ZoneId.systemDefault()) = sessionInstant(document)?.atZone(zone)?.toLocalDate()
fun elapsedText(seconds: Long): String = "%02d:%02d".format(seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)

data class WeekRow(val key: String, val count: Int, val activeDays: Int, val target: Int, val met: Boolean, val current: Boolean, val frozen: Boolean)
data class WeeklyStats(val timeline: List<WeekRow>, val currentStreak: Int, val bestStreak: Int) {
    val current get() = timeline.last()
}
object WorkoutMetrics {
    fun target(record: JsonObject?, fallback: Int = 3): Int =
        (record?.get("targetSessions").scalar() ?: record?.get("targetDays").scalar())?.toIntOrNull()?.coerceIn(1, 7) ?: fallback.coerceIn(1, 7)
    fun baseline(state: JsonObject): Int = state["weeklyTargetBaselineSessions"].scalar()?.toIntOrNull()?.coerceIn(1,7)
        ?: if (state["weeklyTargetsByWeek"].fields().isNotEmpty()) 3 else (state["weeklyTargetSessions"].scalar() ?: state["weeklyTargetDays"].scalar())?.toIntOrNull()?.coerceIn(1,7) ?: 3
    fun fingerprint(record: JsonObject?): String = if (record == null) "absent" else JsonArray(listOf(
        JsonPrimitive(target(record)), JsonPrimitive((record["targetDays"].scalar() ?: record["targetSessions"].scalar())?.toIntOrNull()?.coerceIn(1,7) ?: 3),
        JsonPrimitive(record.long("savesUsed").coerceAtLeast(0)), record["updatedAtIso"].scalar()?.let(::str) ?: JsonNull)).toString()
    fun weekly(sessions: List<WireDocument>, preferences: JsonObject, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): WeeklyStats {
        val current = LocalDate.parse(weekKey(today)); val start = current.minusWeeks(51)
        val targets = preferences["weeklyTargetsByWeek"].fields()
        val outcomes = preferences["weeklyOutcomesByWeek"].fields()
        val dates = sessions.distinctBy { it.id }.mapNotNull { document -> sessionDate(document, zone)?.takeIf { it >= start && it <= today }?.let { document.id to it } }
        var effective = targets.keys.filter { it < start.toString() }.maxOrNull()?.let { target(targets[it].fields()) } ?: baseline(preferences)
        val rows = (0L..51L).map { offset ->
            val date = start.plusWeeks(offset); val key = date.toString()
            targets[key]?.let { effective = target(it.fields(), effective) }
            val weekDates = dates.filter { weekKey(it.second) == key }
            val stored = if (date == current) null else outcomes[key]?.fields()?.takeIf {
                val count = it["sessionCount"].scalar() ?: it["activeSessions"].scalar() ?: it["activeDays"].scalar()
                count?.toIntOrNull()?.let { n -> n >= 0 } == true && it["met"].objectOrEmpty()["booleanValue"]?.jsonPrimitive?.booleanOrNull != null
            }
            val count = stored?.let { (it["sessionCount"].scalar() ?: it["activeSessions"].scalar() ?: it["activeDays"].scalar())!!.toInt() } ?: weekDates.size
            val active = stored?.let { it["activeDays"].scalar()?.toIntOrNull() ?: count } ?: weekDates.map { it.second }.distinct().size
            val met = stored?.get("met").objectOrEmpty()["booleanValue"]?.jsonPrimitive?.booleanOrNull ?: (count >= effective)
            WeekRow(key, count, active.coerceAtLeast(0), effective, met, date == current, stored != null)
        }
        var best = 0; var running = 0
        rows.forEach { running = if (it.met) running + 1 else 0; best = maxOf(best, running) }
        var at = if (rows.last().met) rows.lastIndex else rows.lastIndex - 1; var streak = 0
        while (at >= 0 && rows[at].met) { streak++; at-- }
        return WeeklyStats(rows, streak, best)
    }
    private fun metric(value: JsonElement?, signed: Boolean = false): Double? {
        val raw=value.scalar() ?: return null
        if(!Regex((if(signed) "[+-]?" else "")+"(?:\\d+(?:[.,]\\d+)?|[.,]\\d+)").matches(raw)) return null
        return raw.replace(',','.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }
    fun exerciseKey(exercise: JsonObject): String {
        val name=firstValue(exercise,listOf("nombreEjercicio","name","ejercicio")).scalar().orEmpty().lowercase().trim()
            .replace(Regex("[^A-Za-z0-9_\\s]"),"").replace(Regex("\\s+"),"_")
        val mode=firstValue(exercise,listOf("modoEjecucion","executionMode","execution_mode","modo")).scalar()?.trim()?.lowercase()
            ?.takeIf { it in listOf("one_hand","two_hand","machine","pulley","other") } ?: "two_hand"
        return listOf(name,mode,loadType(exercise)).joinToString(" · ")
    }
    data class ProgressPoint(val instant: Instant, val sessionId: String, val maxLoad: Double?, val volume: Double?, val reps: Long?)
    fun progress(sessions: List<WireDocument>, key: String): List<ProgressPoint> {
        var bodyweight: Double?=null
        return sessions.distinctBy { it.id }.sortedBy { sessionInstant(it) ?: Instant.EPOCH }.mapNotNull { doc ->
            val instant=sessionInstant(doc) ?: return@mapNotNull null
            metric(firstValue(doc.fields,listOf("pesoUsuario","userWeight")))?.takeIf { it>0 }?.let { bodyweight=it }
            val exercises=doc.fields["ejercicios"].values().map { it.fields() }.filter { exerciseKey(it)==key && it.string("tipoEjercicio")=="strength" }
            if(exercises.isEmpty()) return@mapNotNull null
            var load: Double?=null; var volume: Double?=null;var reps: Long?=null
            exercises.forEach { ex -> ex["sets"].values().forEach { set ->
                val fields=set.fields()
                val extra=metric(firstValue(fields,listOf("peso","weight")),true)
                val weight=if(loadType(ex)=="bodyweight") metric(firstValue(fields,listOf("pesoTotal","totalWeight")),true)
                    ?: if(extra!=null && bodyweight!=null && bodyweight!!>0) extra+bodyweight!! else extra else extra
                val r=firstValue(fields,listOf("reps","repeticiones")).scalar()?.let { raw -> runCatching { integerInput(raw) }.getOrNull() }
                if(weight!=null) load=load?.let { maxOf(it,weight) } ?: weight
                if(r!=null) reps=reps?.let { maxOf(it,r) } ?: r
                if(weight!=null && r!=null) volume=(volume ?: 0.0)+weight*r
            } }
            if(load==null && reps==null) null else ProgressPoint(instant,doc.id,load,volume,reps)
        }
    }

}

object Capture {
    fun start(uid: String, routine: WireDocument): JsonObject {
        val exercises = routine.fields["exercises"].values().map { value ->
            val fields = value.fields(); val count = fields.string("sets", "3").toIntOrNull()?.coerceIn(1,20) ?: 3
            obj("routine" to fields, "name" to str(fields.string("name")), "type" to str(fields.string("type", "strength")),
                "mode" to str(fields.string("executionMode", "two_hand")), "load" to str(fields.string("loadType", "external")),
                "notes" to str(""), "duration" to str(""), "sets" to JsonArray(List(count) { blankSet() }))
        }
        return obj("userId" to str(uid), "captureId" to str(newId()), "routineId" to str(routine.id),
            "routineName" to str(routine.fields.string("name")), "startedAt" to JsonPrimitive(System.currentTimeMillis()),
            "bodyweight" to str(""), "notes" to str(""), "exercises" to JsonArray(exercises), "submitted" to JsonPrimitive(false))
    }
    fun blankSet() = obj("weight" to str(""), "reps" to str(""), "rest" to str("00:00"))
    fun editExercise(draft: JsonObject, index: Int, edit: (JsonObject) -> JsonObject): JsonObject {
        require(draft["submitted"]?.jsonPrimitive?.booleanOrNull != true)
        val exercises = draft.getValue("exercises").jsonArray.toMutableList(); require(index in exercises.indices)
        exercises[index] = edit(exercises[index].jsonObject)
        return draft.with("exercises" to JsonArray(exercises))
    }
    fun editSet(draft: JsonObject, exercise: Int, index: Int, field: String, value: String): JsonObject = editExercise(draft, exercise) { ex ->
        val sets = ex.getValue("sets").jsonArray.toMutableList(); require(index in sets.indices)
        sets[index] = sets[index].jsonObject.with(field to str(value)); ex.with("sets" to JsonArray(sets))
    }
    /** Explicit previous-value action: fills only fields the user left empty,
     * by set position. A typed load or repetition count is never replaced. */
    fun fillEmpty(draft: JsonObject, exercise: Int, prior: JsonObject, decimal: Char = '.'): JsonObject = editExercise(draft, exercise) { ex ->
        // "60", not the stored "60.0", with the separator the user types and
        // at most the two decimals a typed load may have.
        fun load(raw: String) = (raw.replace(',', '.').toBigDecimalOrNull()?.let { value ->
            val typed = if (value.scale() > 2) value.setScale(2, java.math.RoundingMode.HALF_UP) else value
            if (typed.signum() == 0) "0" else typed.stripTrailingZeros().toPlainString()
        } ?: raw).replace('.', decimal)
        // A blank count was stored as zero; copying it would invent a value.
        fun reps(raw: String) = raw.takeIf { it.toLongOrNull() != 0L }.orEmpty()
        val saved = prior["sets"].values().map { it.fields() }
        val rows = ex.getValue("sets").jsonArray.mapIndexed { index, row ->
            val set = row.jsonObject; val source = saved.getOrNull(index)
            if (source == null) set else set.with(
                "weight" to str(set["weight"].contentOrNull().orEmpty().ifEmpty { load(source["peso"].scalar() ?: source["weight"].scalar().orEmpty()) }),
                "reps" to str(set["reps"].contentOrNull().orEmpty().ifEmpty { reps(source["reps"].scalar() ?: source["repeticiones"].scalar().orEmpty()) }))
        }
        ex.with("sets" to JsonArray(rows))
    }
    fun session(draft: JsonObject, instant: Instant = Instant.now(), fallbackBodyweight: Double? = null): JsonObject {
        val uid = requireNotNull(draft["userId"].contentOrNull()); val id = requireNotNull(draft["captureId"].contentOrNull())
        val rawBody = draft["bodyweight"].contentOrNull().orEmpty()
        val body = rawBody.takeIf { it.isNotBlank() }?.let { decimalInput(it,20.0,300.0) }
        val exercises = draft.getValue("exercises").jsonArray.mapNotNull { value ->
            val ex = value.jsonObject; val type = ex.getValue("type").jsonPrimitive.content
            val routine = ex.getValue("routine").jsonObject
            val fields = mutableMapOf<String,JsonElement>("nombreEjercicio" to text(ex.getValue("name").jsonPrimitive.content),
                "tipoEjercicio" to text(type), "notasEjercicio" to text(ex.getValue("notes").jsonPrimitive.content.trim()))
            listOf("sets" to "objetivoSets", "reps" to "objetivoReps", "duration" to "objetivoDuracion").forEach { (source,dest) -> routine[source]?.let { fields[dest] = it } }
            val sets = if (type == "strength") ex.getValue("sets").jsonArray.mapNotNull { s ->
                val set = s.jsonObject; val w = set.getValue("weight").jsonPrimitive.content; val r = set.getValue("reps").jsonPrimitive.content
                if (w.isEmpty() && r.isEmpty()) return@mapNotNull null
                val bodyLoad = ex["load"].contentOrNull() == "bodyweight"
                val load = if (w.isEmpty()) 0.0 else decimalInput(w, if (bodyLoad) -500.0 else 0.0, 500.0)
                var saved = obj("peso" to number(load), "reps" to int(if (r.isEmpty()) 0 else integerInput(r)), "tiempoDescanso" to text(set.getValue("rest").jsonPrimitive.content))
                if (bodyLoad) (body ?: fallbackBodyweight)?.takeIf { it > 0 }?.let { saved = saved.with("pesoTotal" to number(roundedTenth(roundedTenth(it) + load))) }
                mapValue(saved)
            } else emptyList()
            fields["sets"] = arrayValue(sets)
            if (type == "strength") {
                fields["modoEjecucion"] = text(ex["mode"].contentOrNull() ?: "two_hand"); fields["tipoCarga"] = text(ex["load"].contentOrNull() ?: "external")
            }
            val duration = ex["duration"].contentOrNull().orEmpty()
            if (duration.isNotBlank()) fields["duracionRegistradaSegundos"] = int(integerInput(duration,604800))
            if (sets.isEmpty() && fields["notasEjercicio"].scalar().isNullOrBlank() && duration.isBlank()) null else mapValue(JsonObject(fields))
        }
        require(exercises.isNotEmpty()) { "Registra al menos una serie, duración o nota" }
        return obj("sessionId" to text(id), "fecha" to timestamp(instant), "routineId" to text(draft.getValue("routineId").jsonPrimitive.content),
            "nombreEntrenamiento" to text(draft.getValue("routineName").jsonPrimitive.content), "userId" to text(uid), "ejercicios" to arrayValue(exercises),
            "pesoUsuario" to (body?.let(::number) ?: nil()), "notas" to text(draft["notes"].contentOrNull().orEmpty()))
    }
    fun quick(uid: String, label: String, notes: String, instant: Instant, id: String): JsonObject {
        val lines = notes.lines().map { it.trim() }.filter { it.isNotEmpty() }; require(lines.isNotEmpty()) { "Escribe al menos una nota" }
        return obj("sessionId" to text(id), "fecha" to timestamp(instant), "routineId" to nil(),
            "nombreEntrenamiento" to text(label.ifBlank { "Quick Log" }), "userId" to text(uid), "pesoUsuario" to nil(),
            "ejercicios" to arrayValue(lines.mapIndexed { index,line -> mapValue(obj("nombreEjercicio" to text("Nota ${index+1}"), "tipoEjercicio" to text("other"),
                "objetivoSets" to nil(), "objetivoReps" to nil(), "objetivoDuracion" to nil(), "sets" to arrayValue(emptyList()), "notasEjercicio" to text(line))) }),
            "quickLog" to mapValue(obj("source" to text("quick_log"), "noteCount" to int(lines.size.toLong()), "createdAtIso" to text(Instant.now().toString()))))
    }
}
