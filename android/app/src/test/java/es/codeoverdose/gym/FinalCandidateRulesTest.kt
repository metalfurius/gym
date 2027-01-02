package es.codeoverdose.gym

import es.codeoverdose.gym.data.*
import es.codeoverdose.gym.domain.integerInput
import es.codeoverdose.gym.timer.RestAlertIssue
import es.codeoverdose.gym.timer.restAlertIssue
import es.codeoverdose.gym.ui.changedFieldTitle
import es.codeoverdose.gym.ui.homeTrainingLabels
import es.codeoverdose.gym.ui.pendingChangeTitle
import org.junit.Assert.*
import org.junit.Test

class FinalCandidateRulesTest {
    private val es:(String,String)->String={spanish,_->spanish}

    @Test fun `a rest that cannot alert is always reported and notifications come first`() {
        assertNull(restAlertIssue(notifications=true,exact=true))
        assertEquals(RestAlertIssue.EXACT_ALARMS,restAlertIssue(notifications=true,exact=false))
        assertEquals(RestAlertIssue.NOTIFICATIONS,restAlertIssue(notifications=false,exact=true))
        assertEquals(RestAlertIssue.NOTIFICATIONS,restAlertIssue(notifications=false,exact=false))
    }
    @Test fun `a saved workout is never announced as in progress`() {
        assertEquals("TU ENTRENAMIENTO" to "Empezar entrenamiento",homeTrainingLabels(false,false,"es"))
        assertEquals("ENTRENAMIENTO EN CURSO" to "Continuar entrenamiento",homeTrainingLabels(true,false,"es"))
        assertEquals("ENTRENAMIENTO GUARDADO" to "Ver entrenamiento guardado",homeTrainingLabels(true,true,"es"))
        assertEquals("WORKOUT SAVED" to "View saved workout",homeTrainingLabels(true,true,"en"))
    }
    @Test fun `leaving a routine asks only after a real change`() {
        val editors=EditorState();assertFalse(editors.routineChanged())
        val document=WireDocument("projects/p/databases/(default)/documents/users/u/routines/r",obj("name" to text("Pierna"),
            "exercises" to arrayValue(listOf(mapValue(obj("name" to text("Sentadilla"),"sets" to int(3)))))))
        editors.routine(document);assertFalse(editors.routineChanged())
        editors.routineName.value="Pierna 2";assertTrue(editors.routineChanged())
        editors.routineName.value="Pierna";assertFalse(editors.routineChanged())
        editors.routineRows.value=editors.routineRows.value+RoutineExerciseForm();assertTrue(editors.routineChanged())
        editors.clear();assertFalse(editors.routineChanged())
        editors.routine(null);assertFalse(editors.routineChanged())
    }
    @Test fun `every pending change has a readable title`() {
        val kinds=listOf("session.create","session.edit","session.delete","routine.save","routine.delete","target.change")
        val titles=kinds.map{pendingChangeTitle(it,es)}
        assertEquals(kinds.size,titles.distinct().size)
        (titles+pendingChangeTitle("future.kind",es)).forEach{assertFalse(it,it.contains('.'))}
        val fields=listOf("label","notes","exerciseNotes","recordedDurationSeconds","weight","reps")
        assertEquals(fields.size+1,(fields+"other").map{changedFieldTitle(it,es)}.distinct().size)
        fields.forEach{assertNotEquals(it,changedFieldTitle(it,es))}
    }
    @Test fun `whole number limits explain the accepted range`() {
        assertEquals(1000L,integerInput("1000"))
        val failure=runCatching{integerInput("1001")}.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException && failure.message!!.contains("1000"))
    }
}
