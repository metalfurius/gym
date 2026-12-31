package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class CaptureFillEmptyTest {
    private fun set(weight: String, reps: String, rest: String = "00:00") = obj("weight" to str(weight), "reps" to str(reps), "rest" to str(rest))
    private fun draft(vararg sets: JsonObject, submitted: Boolean = false) = obj("submitted" to JsonPrimitive(submitted), "notes" to str("keep"),
        "exercises" to JsonArray(listOf(
            obj("name" to str("Press"), "notes" to str("note"), "sets" to JsonArray(sets.toList())),
            obj("name" to str("Other"), "notes" to str(""), "sets" to JsonArray(listOf(set("", "")))))))
    private fun prior(vararg sets: JsonObject) = obj("sets" to arrayValue(sets.map(::mapValue)))
    private fun saved(weight: Double, reps: Long) = obj("peso" to number(weight), "reps" to int(reps), "tiempoDescanso" to text("01:30"))
    private fun rows(draft: JsonObject, exercise: Int = 0) = draft.getValue("exercises").jsonArray[exercise].jsonObject.getValue("sets").jsonArray

    @Test fun `typed values survive and only empty fields are filled`() {
        val before = draft(set("42,5", "", "00:55"), set("", "7"), set("30", "9"), set("", ""))
        val after = Capture.fillEmpty(before, 0, prior(saved(20.5, 10), saved(21.0, 11), saved(22.0, 12)))
        assertEquals(JsonArray(listOf(set("42,5", "10", "00:55"), set("21", "7"), set("30", "9"), set("", ""))), rows(after))
        assertEquals(rows(before, 1), rows(after, 1))
        assertEquals(before.without("exercises"), after.without("exercises"))
    }
    @Test fun `zero is a typed value and nothing left to fill changes nothing`() {
        val before = draft(set("0", "0"))
        assertEquals(before, Capture.fillEmpty(before, 0, prior(saved(20.0, 10))))
        val empty = draft(set("", ""))
        assertEquals(empty, Capture.fillEmpty(empty, 0, prior()))
    }
    @Test fun `filled loads look like typed ones`() {
        val after = Capture.fillEmpty(draft(set("", ""), set("", ""), set("", "")), 0, prior(saved(20.5, 10), saved(100.0, 5), saved(0.0, 12)), ',')
        assertEquals(JsonArray(listOf(set("20,5", "10"), set("100", "5"), set("0", "12"))), rows(after))
    }
    @Test fun `a count stored for a blank field is not copied and a copied load can always be saved`() {
        val after = Capture.fillEmpty(draft(set("", ""), set("", "")), 0, prior(saved(40.0, 0), saved(62.125, 8)))
        assertEquals(JsonArray(listOf(set("40", ""), set("62.13", "8"))), rows(after))
        val old = obj("sets" to arrayValue(listOf(mapValue(obj("peso" to text("62,125"), "reps" to int(5))))))
        assertEquals("62.13", rows(Capture.fillEmpty(draft(set("", "")), 0, old))[0].jsonObject["weight"].contentOrNull())
        rows(after).forEach { decimalInput(it.jsonObject.getValue("weight").jsonPrimitive.content) }
    }
    @Test fun `legacy field names are read and a submitted capture is refused`() {
        val legacy = obj("weight" to number(15.0), "repeticiones" to int(6))
        assertEquals(JsonArray(listOf(set("15", "6"))), rows(Capture.fillEmpty(draft(set("", "")), 0, prior(legacy))))
        assertTrue(runCatching { Capture.fillEmpty(draft(set("", ""), submitted = true), 0, prior(legacy)) }.isFailure)
    }
}
