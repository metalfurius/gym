package es.codeoverdose.gym

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import es.codeoverdose.gym.data.*
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=EditorRecreationTest.EditorApplication::class)
class EditorRecreationTest {
    class EditorApplication:GymApplication() {
        override fun createAuth()=AuthStore(object:CredentialVault {
            override fun read()=Account("owner","test@example.invalid","emulator-only","test",Long.MAX_VALUE)
            override fun write(value:Account){};override fun clear(){}
        })
        // These UI journeys never contact the production project.
        override fun createCloud(auth:AuthStore)=CloudClient(auth,"demo-gym-sync","http://127.0.0.1:1/v1")
        override fun createDatabase():GymDatabase {
            deleteDatabase("gym-native-v1.db")
            return GymDatabase(this).also { db ->
                db.local("language","es")
                db.replace("owner","routines",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/routines/routine",
                    obj("name" to text("Rutina original"),"exercises" to arrayValue(listOf(mapValue(obj("name" to text("Sentadilla"),"type" to text("strength"),"sets" to int(1)))))),"2026-12-01T10:00:00Z")),true)
                db.replace("owner","sessions",listOf(WireDocument("projects/demo-gym-sync/databases/(default)/documents/users/owner/sesiones_entrenamiento/session",
                    obj("userId" to text("owner"),"sessionId" to text("session"),"nombreEntrenamiento" to text("Sesión original"),"fecha" to timestamp(Instant.now()),"ejercicios" to arrayValue(emptyList())),"2026-12-01T10:00:00Z")),true)
            }
        }
    }
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Test fun `existing routine baseline and unsaved form survive Activity recreation`() {
        compose.onNodeWithText("Rutinas").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithContentDescription("Editar rutina").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithContentDescription("Editar rutina").performClick()
        compose.onNode(hasSetTextAction() and hasText("Rutina original")).performTextReplacement("Rutina tras rotar")
        compose.activityRule.scenario.recreate()
        compose.onNode(hasSetTextAction() and hasText("Rutina tras rotar")).assertExists()
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            assertEquals("routine",vm.editors.selection.value!!.id)
        }
    }
    @Test fun `saved session correction text survives Activity recreation`() {
        compose.onNodeWithText("Historial").performClick()
        compose.waitUntil(5000){compose.onAllNodesWithText("Sesión original").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Sesión original").performScrollTo().performClick()
        compose.onNodeWithText("Corregir").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Sesión original")).performTextReplacement("Corrección tras rotar")
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Corregir entrenamiento").assertExists()
        compose.onNode(hasSetTextAction() and hasText("Corrección tras rotar")).assertExists()
    }
    @Test fun `repeated alarm clicks route once per event and rotation preserves later navigation`() {
        var capture=""
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            vm.start(vm.app.repository.routines("owner").single())
            capture=vm.app.database.draft("owner")!!.getValue("captureId").jsonPrimitive.content
        }
        repeat(2) {
            compose.activityRule.scenario.onActivity {
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it,android.content.Intent().putExtra("capture",capture))
            }
            compose.waitUntil(5000){compose.onAllNodesWithText("Entrenamiento").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Entrenamiento").assertExists()
            compose.onNodeWithContentDescription("Volver").performClick()
        }
        compose.onNodeWithText("Rutinas").performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Tus rutinas").assertExists()
    }
    @Test fun `save completion after recreation leaves one new routine intent`() {
        val queued=CountDownLatch(1);val release=CountDownLatch(1)
        compose.runOnIdle {
            val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
            vm.app.repository.onQueued={queued.countDown();check(release.await(30,TimeUnit.SECONDS))}
        }
        try {
            compose.onNodeWithText("Rutinas").performClick()
            compose.onNodeWithContentDescription("Crear rutina").performClick()
            compose.onNode(hasSetTextAction() and hasText("Nombre de la rutina")).performTextInput("Nueva persistente")
            compose.onNode(hasSetTextAction() and hasText("Nombre del ejercicio")).performTextInput("Sentadilla")
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Guardar rutina"))
            compose.onNodeWithText("Guardar rutina").performClick()
            assertTrue(queued.await(10,TimeUnit.SECONDS))
            compose.activityRule.scenario.recreate()
            release.countDown()
            compose.waitUntil(5000){compose.onAllNodesWithText("Tus rutinas").fetchSemanticsNodes().isNotEmpty()}
            compose.runOnIdle {
                val vm=androidx.lifecycle.ViewModelProvider(compose.activity)[GymViewModel::class.java]
                assertEquals(1,vm.app.database.pending("owner").count{it.kind=="routine.save"})
            }
        } finally {release.countDown()}
    }
}
