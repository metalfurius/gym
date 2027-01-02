package es.codeoverdose.gym

import es.codeoverdose.gym.data.PendingOperation
import es.codeoverdose.gym.data.obj
import es.codeoverdose.gym.ui.homeSyncPresentation
import es.codeoverdose.gym.ui.homeWeeklyProgress
import es.codeoverdose.gym.ui.homeWeekSummary
import org.junit.Assert.*
import org.junit.Test

/** Read-only presentation contracts; no database, network, clock or timer writes. */
class CronoHomePresentationTest {
    private fun operation(status:String)=PendingOperation(1,"owner","operation","routine.save","routine",obj(),status,null)
    @Test fun `empty progress is exactly empty and only real completion fills the bounded track`() {
        assertEquals(0f,homeWeeklyProgress(0,3),0f)
        assertEquals(0f,homeWeeklyProgress(-1,3),0f)
        assertEquals(0f,homeWeeklyProgress(1,0),0f)
        assertEquals(0f,homeWeeklyProgress(1,-1),0f)
        assertEquals(1f/3f,homeWeeklyProgress(1,3),.0001f)
        assertEquals(1f,homeWeeklyProgress(3,3),0f)
        assertEquals(1f,homeWeeklyProgress(Int.MAX_VALUE,3),0f)
    }
    @Test fun `confirmed complete state has no invented connection or pending notice`() {
        assertNull(homeSyncPresentation(emptyList(),true,"es"))
        assertNull(homeSyncPresentation(emptyList(),true,"en"))
        assertEquals("Mostrando los datos disponibles en este dispositivo",homeSyncPresentation(emptyList(),false,"es")!!.text)
        assertEquals("Showing data available on this device",homeSyncPresentation(emptyList(),false,"en")!!.text)
        assertEquals("Historial incompleto",homeSyncPresentation(emptyList(),false,"es")!!.incompleteHistory)
        assertEquals("Incomplete history",homeSyncPresentation(emptyList(),false,"en")!!.incompleteHistory)
    }
    @Test fun `empty week never claims cloud freshness even with a complete cached observation`() {
        listOf("es","en").forEach { language ->
            val expected=if(language=="es")"Ningún entrenamiento confirmado en los datos disponibles esta semana."
                else "No confirmed workouts in the available data this week."
            val queued=listOf(operation("pending"))
            val complete=homeSyncPresentation(queued,true,language)!!
            assertNull(complete.incompleteHistory)
            assertEquals(expected,homeWeekSummary(0,false,language))
            val incomplete=homeSyncPresentation(queued,false,language)!!
            assertNotNull(incomplete.incompleteHistory)
            assertEquals(expected,homeWeekSummary(0,false,language))
            assertEquals(0f,homeWeeklyProgress(0,3),0f)
        }
    }
    @Test fun `normal pending copy preserves exact localized count without guessing connectivity`() {
        val one=listOf(operation("pending"))
        val two=one+operation("pending").copy(sequence=2,id="second")
        assertEquals("1 cambio local · sincronización pendiente",homeSyncPresentation(one,true,"es")!!.text)
        assertEquals("2 cambios locales · sincronización pendiente",homeSyncPresentation(two,false,"es")!!.text)
        assertEquals("1 local change · awaiting sync",homeSyncPresentation(one,true,"en")!!.text)
        assertEquals("2 local changes · awaiting sync",homeSyncPresentation(two,false,"en")!!.text)
        assertFalse(homeSyncPresentation(one,false,"es")!!.requiresAttention)
        assertNull(homeSyncPresentation(one,true,"es")!!.incompleteHistory)
        assertNull(homeSyncPresentation(one,true,"en")!!.incompleteHistory)
        assertEquals("Historial incompleto",homeSyncPresentation(two,false,"es")!!.incompleteHistory)
        assertEquals("Incomplete history",homeSyncPresentation(two,false,"en")!!.incompleteHistory)
    }
    @Test fun `conflicts dependencies and blocked changes always retain visible review context`() {
        listOf("conflict","dependency","blocked").forEach { status ->
            listOf("es","en").forEach { language ->
                val result=homeSyncPresentation(listOf(operation(status)),true,language)!!
                assertTrue(result.requiresAttention)
                assertEquals(if(language=="es")"1 cambio local · revisa la sincronización en Ajustes" else "1 local change · review sync in Settings",result.text)
                val mixed=homeSyncPresentation(listOf(operation("pending"),operation(status).copy(sequence=2,id="second")),false,language)!!
                assertTrue(mixed.requiresAttention)
                assertTrue(mixed.text.startsWith("2 "))
                assertNull(result.incompleteHistory)
                assertEquals(if(language=="es")"Historial incompleto" else "Incomplete history",mixed.incompleteHistory)
            }
        }
    }
}
