package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class WebContractTest {
    private val fixtures=json.parseToJsonElement(requireNotNull(javaClass.classLoader?.getResourceAsStream("web-contracts.json")).bufferedReader().use{it.readText()}).jsonObject
    @Test fun `typed fields and digests match the accepted web implementation`() {
        fixtures.getValue("values").jsonArray.forEach { item -> val f=item.jsonObject
            val encoded=encodeFields(json.parseToJsonElement(f.getValue("inputJson").jsonPrimitive.content).jsonObject)
            assertEquals(f.getValue("encoded"),encoded)
            assertEquals(f.getValue("hash").jsonPrimitive.content,hash(encoded))
            assertEquals(encoded,encodeFields(decodeFields(encoded)))
        }
    }
    @Test fun `editor envelope proof alias patch and hashes match web oracle`() {
        fixtures.getValue("edits").jsonArray.forEach { item -> val f=item.jsonObject
            val document=WireDocument.decode(f.getValue("document").jsonObject)
            val payload=WorkoutEdit.prepare(document,"owner","session-1","edit-operation-00000000000001",f.getValue("changes").jsonArray)
            assertEquals(f.getValue("payload"),payload)
            assertEquals(f.getValue("intentHash").jsonPrimitive.content,hash(payload))
            val projected=encodeFields(WorkoutEdit.project(payload).fields)
            assertEquals(f.getValue("projectedFields"),projected)
            assertEquals(f.getValue("afterHash").jsonPrimitive.content,hash(projected))
        }
    }
    @Test fun `malformed types are rejected by both codecs`() {
        fixtures.getValue("invalid").jsonArray.forEach { value ->
            assertTrue("Must reject $value",runCatching{encodeFields(obj("field" to value))}.isFailure)
        }
        assertTrue(runCatching{decodeFields(obj("field" to number(2.0)))}.isFailure)
        assertTrue(runCatching{decodeFields(obj("field" to obj("booleanValue" to str("true"))))}.isFailure)
    }
    @Test fun `weekly session counts current streak and frozen outcomes match web`() {
        fixtures.getValue("weekly").jsonArray.forEach { item -> val f=item.jsonObject;val input=f.getValue("input").jsonObject;val expected=f.getValue("expected").jsonObject
            val prefs=JsonObject(input.filterKeys{it !in listOf("dates","now")}.mapValues{wireValue(it.value)})
            val sessions=input.getValue("dates").jsonArray.mapIndexed{index,date->WireDocument("projects/test/databases/(default)/documents/users/owner/sesiones_entrenamiento/session-$index",obj("fecha" to timestamp(Instant.parse(date.jsonPrimitive.content))))}
            val stats=WorkoutMetrics.weekly(sessions,prefs,Instant.parse(input.getValue("now").jsonPrimitive.content).atZone(ZoneOffset.UTC).toLocalDate(),ZoneOffset.UTC)
            assertEquals(expected.getValue("weeklyProgressSessions").jsonPrimitive.int,stats.current.count)
            assertEquals(expected.getValue("weeklyTargetSessions").jsonPrimitive.int,stats.current.target)
            assertEquals(expected.getValue("currentWeeklyStreak").jsonPrimitive.int,stats.currentStreak)
            assertEquals(expected.getValue("bestWeeklyStreak").jsonPrimitive.int,stats.bestStreak)
        }
    }
    @Test fun `string coordinates and malformed alias precedence cannot enable bodyweight edits`() {
        assertEquals("external",loadType(obj("tipoCarga" to bool(true),"loadType" to text("bodyweight"))))
        assertEquals("bodyweight",loadType(obj("tipoCarga" to nil(),"loadType" to text("bodyweight"))))
        val first=fixtures.getValue("edits").jsonArray.first().jsonObject
        val document=WireDocument.decode(first.getValue("document").jsonObject)
        assertTrue(runCatching{WorkoutEdit.prepare(document,"owner","session-1","edit-operation-00000000000001",JsonArray(listOf(obj("field" to str("weight"),"exerciseIndex" to str("0"),"setIndex" to JsonPrimitive(0),"value" to str("10")))))}.isFailure)
    }
    @Test fun `progress uses maximum reps sums volume and carries prior bodyweight`() {
        fun doc(id:String,date:String,body:JsonElement?,sets:List<JsonElement>):WireDocument {
            var fields=obj("fecha" to timestamp(Instant.parse(date)),"ejercicios" to arrayValue(if(sets.isEmpty())emptyList()else listOf(mapValue(obj("nombreEjercicio" to text("Sentadilla"),"tipoEjercicio" to text("strength"),"tipoCarga" to text("bodyweight"),"sets" to arrayValue(sets))))))
            body?.let{fields=fields.with("pesoUsuario" to it)};return WireDocument("projects/test/databases/(default)/documents/users/owner/sesiones_entrenamiento/$id",fields)
        }
        val history=listOf(doc("a","2026-12-01T10:00:00Z",number(70.25),emptyList()),doc("b","2026-12-02T10:00:00Z",null,listOf(mapValue(obj("peso" to number(10.0),"reps" to int(5))),mapValue(obj("peso" to number(20.0),"reps" to int(10))))))
        val key=WorkoutMetrics.exerciseKey(history.last().fields["ejercicios"].values().single().fields())
        val point=WorkoutMetrics.progress(history,key).single()
        assertEquals(10L,point.reps);assertEquals(90.25,point.maxLoad!!,0.0);assertEquals(80.25*5+90.25*10,point.volume!!,0.0)
    }
}
