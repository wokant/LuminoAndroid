package com.wokant.luminostudy.tasks

import android.view.KeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.MainActivity
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TaskJourneyLiveUiTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun authenticatedTaskJourney() {
        val context = JSONObject(File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "lumino-task-e2e-context.json",
        ).readText())
        val credentials = context.getJSONObject("credentials")
        val title = context.getString("title")
        val answer = context.getString("answer")
        val feedback = context.getString("feedback")

        compose.waitUntil(30_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2 ||
                listOf("portal-context-actions", "teacherContextSelection", "guardianChildSelection").any {
                    compose.onAllNodes(hasTestTag(it)).fetchSemanticsNodes().isNotEmpty()
                }
        }
        if (compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size < 2) signOut()
        signIn(credentials.getJSONObject("teacher"))
        clickTag("teacher-assignment-${context.getString("assignmentId")}")
        clickText("Tareas docentes")
        clickText("Crear tarea")
        fill("Título", title)
        fill("Instrucciones", "Synthetic instructions")
        fill("Puntaje máximo", "5")
        clickText("Periodo 1")
        clickText("Escala 0 a 5")
        clickText("Guardar")
        clickText("Volver")
        clickText(title)
        clickText("Editar tarea")
        reveal("Publicar tarea")
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        compose.onAllNodes(checkbox)[0].performClick()
        clickText("Guardar")
        clickText("Volver")
        signOut()

        signIn(credentials.getJSONObject("student"))
        clickText("Tareas")
        clickText(title)
        fill("Respuesta en texto", answer)
        clickText("Enviar entrega")
        waitText(answer)
        signOut()

        signIn(credentials.getJSONObject("teacher"))
        clickTag("teacher-assignment-${context.getString("assignmentId")}")
        clickText("Tareas docentes")
        clickText(title)
        clickText("Consultar entregas")
        clickText("Synthetic Student")
        waitText(answer)
        clickText("Calificar entrega")
        fill("Puntaje", context.getString("score"))
        fill("Retroalimentación", feedback)
        clickText("Guardar")
        clickText("Calificación confirmada")
        signOut()

        signIn(credentials.getJSONObject("student"))
        clickText("Tareas")
        clickText(title)
        waitText(feedback)
        signOut()

        signIn(credentials.getJSONObject("guardian"))
        clickTag("guardian-child-${context.getString("studentId")}")
        clickTag("guardianOpenTasks")
        clickText(title)
        waitText(feedback)
        signOut()

        signIn(credentials.getJSONObject("other"))
        clickText("Tareas")
        waitText("Sin tareas")
        check(compose.onAllNodes(hasText(title)).fetchSemanticsNodes().isEmpty()) {
            "The other institution must not see the task"
        }
        signOut()
    }

    private fun signIn(credential: JSONObject) {
        compose.waitUntil(30_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2 }
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement(credential.getString("email"))
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement(credential.getString("password"))
        clickText("Iniciar sesión")
        val school = if (credential.getString("email").startsWith("other.")) "Instituto Horizonte Ficticio" else "Colegio Aurora Ficticio"
        compose.waitUntil(30_000) {
            compose.onAllNodes(hasTestTag("portal-context-actions")).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasTestTag("teacherContextSelection")).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasTestTag("guardianChildSelection")).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasText(school)).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodes(hasTestTag("portal-context-actions")).fetchSemanticsNodes().isEmpty()) {
            if (compose.onAllNodes(hasText(school)).fetchSemanticsNodes().isNotEmpty()) {
                clickText(school)
            }
            if (compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty()) {
                val role = when {
                    credential.getString("email").startsWith("teacher.") -> "Profesor"
                    credential.getString("email").startsWith("guardian.") -> "Acudiente"
                    else -> "Estudiante"
                }
                clickText(role)
            }
        }
        compose.waitUntil(30_000) {
            listOf("portal-context-actions", "teacherContextSelection", "guardianChildSelection").any {
                compose.onAllNodes(hasTestTag(it)).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private fun signOut() {
        repeat(8) {
            if (compose.onAllNodes(hasTestTag("guardianDashboard")).fetchSemanticsNodes().isNotEmpty()) {
                compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(localized("Cerrar sesión")))
                clickText("Cerrar sesión")
                compose.waitUntil(20_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2 }
                return
            }
            val selection = listOf("teacherContextSelection", "guardianChildSelection").any {
                compose.onAllNodes(hasTestTag(it)).fetchSemanticsNodes().isNotEmpty()
            }
            if (selection && compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodes(hasText(localized("Cerrar sesión"))).fetchSemanticsNodes().isNotEmpty()) {
                clickText("Cerrar sesión")
                compose.waitUntil(20_000) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2 }
                return
            }
            if (compose.onAllNodes(hasTestTag("portal-context-actions")).fetchSemanticsNodes().isNotEmpty()) {
                clickTag("portal-context-actions")
                clickTag("portal-action-sign-out")
                compose.waitUntil(20_000) {
                    compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2
                }
                return
            }
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
        }
        error("Could not return to the authenticated context menu")
    }

    private fun waitTag(tag: String) {
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun clickTag(tag: String) {
        waitTag(tag)
        compose.onAllNodes(hasTestTag(tag))[0].performClick()
    }

    private fun localized(text: String): String {
        val language = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.locales[0].language
        return if (language == "en") english[text] ?: text else text
    }

    private fun waitText(text: String) {
        compose.waitUntil(20_000) { compose.onAllNodes(hasText(localized(text))).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun reveal(text: String) {
        try {
            compose.waitUntil(20_000) { compose.onAllNodes(hasText(localized(text))).fetchSemanticsNodes().isNotEmpty() }
        } catch (_: androidx.compose.ui.test.ComposeTimeoutException) {
            try {
                compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(localized(text)))
            } catch (_: AssertionError) {
                throw AssertionError("Expected synthetic UI text was unavailable")
            }
        }
        waitText(text)
    }

    private fun clickText(text: String) {
        reveal(text)
        compose.onAllNodes(hasText(localized(text)))[0].performClick()
    }

    private val english = mapOf(
        "Iniciar sesión" to "Sign in", "Cerrar sesión" to "Sign Out",
        "Profesor" to "Teacher", "Acudiente" to "Parent/Guardian", "Estudiante" to "Student",
        "Tareas docentes" to "Teacher tasks", "Tareas" to "Assignments", "Crear tarea" to "Create task",
        "Título" to "Title", "Instrucciones" to "Instructions", "Puntaje máximo" to "Maximum score",
        "Guardar" to "Save", "Volver" to "Back", "Editar tarea" to "Edit task", "Publicar tarea" to "Publish task",
        "Consultar entregas" to "View submissions", "Calificar entrega" to "Grade submission",
        "Puntaje" to "Score", "Retroalimentación" to "Feedback", "Calificación confirmada" to "Grade confirmed",
        "Respuesta en texto" to "Text response", "Enviar entrega" to "Submit response", "Sin tareas" to "No tasks",
    )

    private fun fill(label: String, value: String) {
        reveal(label)
        val field = hasSetTextAction().and(hasText(localized(label)))
        compose.onAllNodes(field)[0].performTextReplacement(value)
    }
}
