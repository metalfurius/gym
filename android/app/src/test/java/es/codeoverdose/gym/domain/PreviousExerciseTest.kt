package es.codeoverdose.gym.domain

import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PreviousExerciseTest {
    private val today=LocalDate.parse("2026-12-31")
    private fun set(peso:JsonElement?,reps:JsonElement?)=mapValue(JsonObject(listOfNotNull(peso?.let{"peso" to it},reps?.let{"reps" to it}).toMap()))
    private fun session(id:String,date:String,name:String,vararg sets:JsonElement,load:String="external",mode:String="two_hand")=
        WireDocument("projects/p/databases/(default)/documents/users/u/sesiones_entrenamiento/$id",obj("fecha" to timestamp(java.time.Instant.parse(date)),
            "ejercicios" to arrayValue(listOf(mapValue(obj("nombreEjercicio" to text(name),"tipoCarga" to text(load),"modoEjecucion" to text(mode),"sets" to arrayValue(sets.toList())))))))
    private fun draft(name:String,load:String="external",mode:String="two_hand")=obj("name" to str(name),"mode" to str(mode),"load" to str(load))
    private fun number(value:Double)=obj("doubleValue" to JsonPrimitive(value))
    private fun last(history:List<WireDocument>,vararg exercises:JsonObject,index:Int=0)=previousExercise(history,exercises.toList(),index)
    private fun summary(previous:PreviousExercise?,language:String="es")=previous!!.summary(language,today,ZoneOffset.UTC)

    @Test fun `the newest session with the same variant is summarised by load`() {
        val history=listOf(session("c","2026-12-29T10:00:00Z","Remo",set(number(80.0),int(5))),
            session("b","2026-12-28T10:00:00Z","Sentadilla",set(number(60.0),int(10)),set(int(60),int(8)),set(number(102.75),int(3))),
            session("a","2026-12-20T10:00:00Z","Sentadilla",set(number(50.0),int(10))))
        val previous=last(history,draft("Sentadilla"))
        assertEquals("b",previous?.sessionId)
        assertTrue(summary(previous)!!.matches(Regex("28 dic\\.?: 60 kg × 10, 8 · 102,75 kg × 3")))
        assertEquals("28 Dec: 60 kg × 10, 8 · 102.75 kg × 3",summary(previous,"en"))
    }
    @Test fun `another variant or name is never offered`() {
        val history=listOf(session("a","2026-12-28T10:00:00Z","Dominadas",set(number(10.0),int(6)),load="bodyweight"))
        assertNull(last(history,draft("Dominadas")));assertNull(last(history,draft("Dominadas","bodyweight","one_hand")))
        assertNull(last(history,draft("dominadas","bodyweight")));assertNull(last(emptyList(),draft("Dominadas")))
        val previous=last(history,draft("Dominadas","bodyweight"))!!
        assertTrue(previous.matches(draft("Dominadas","bodyweight")));assertFalse(previous.matches(draft("Dominadas")))
        assertTrue(summary(previous)!!.endsWith(": +10 kg × 6"))
    }
    @Test fun `missing values and years stay honest`() {
        fun text(vararg sets:JsonElement,date:String="2025-01-02T10:00:00Z")=summary(last(listOf(session("a",date,"X",*sets)),draft("X")),"en")
        assertEquals("2 Jan 2025: 12, 10 reps",text(set(number(0.0),int(12)),set(null,int(10))))
        assertEquals("2 Jan 2025: 40 kg × —, —",text(set(number(40.0),int(0)),set(number(40.0),null)))
        assertNull(last(listOf(session("a","2025-01-02T10:00:00Z","X",set(null,null))),draft("X")))
        assertNull(last(listOf(session("a","2025-01-02T10:00:00Z","X")),draft("X")))
    }
    @Test fun `a session with only a note never hides the last real sets`() {
        val history=listOf(session("note","2026-12-30T10:00:00Z","Press"),session("blank","2026-12-29T10:00:00Z","Press",set(number(0.0),int(0))),
            session("real","2026-12-22T10:00:00Z","Press",set(number(60.0),int(10))))
        assertEquals("real",last(history,draft("Press"))?.sessionId)
        // Nor does the open workout quote itself once it has been saved.
        assertNull(previousExercise(history,listOf(draft("Press")),0,"real"))
    }
    @Test fun `a repeated exercise looks at its own repetition`() {
        fun exercise(weight:Double)=mapValue(obj("nombreEjercicio" to text("Press"),"sets" to arrayValue(listOf(set(number(weight),int(5))))))
        val history=listOf(WireDocument("projects/p/databases/(default)/documents/users/u/sesiones_entrenamiento/a",
            obj("fecha" to text("2026-12-22T10:00:00Z"),"ejercicios" to arrayValue(listOf(exercise(100.0),exercise(60.0))))))
        val twice=arrayOf(draft("Press"),draft("Press"),draft("Press"))
        assertTrue(summary(last(history,*twice))!!.endsWith("100 kg × 5"));assertTrue(summary(last(history,*twice,index=1))!!.endsWith("60 kg × 5"))
        assertNull(last(history,*twice,index=2))
    }
}
