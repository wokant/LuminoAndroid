package com.wokant.luminostudy.studentdashboard

import android.graphics.Bitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.MainActivity
import org.json.JSONObject
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class StudentDashboardLiveUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()
    private var loginAttempted = false

    @After
    fun bestEffortLogoutAfterFailure() {
        if (loginAttempted) runCatching { logoutThroughUi() }
    }

    @Test
    fun realMobileLoginRendersStudentAcademicScreensAndWritesFreshPngEvidence() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val liveContext = JSONObject(
            File(appContext.filesDir, LIVE_CONTEXT_FILE_NAME).readText()
        )
        val email = liveContext.getString("email")
        val password = liveContext.getString("password")
        val schoolName = liveContext.getString("schoolName")
        val assignmentId = liveContext.getString("assignmentId")

        evidenceNames.forEach { name ->
            check(!File(appContext.filesDir, name).exists()) { "Refusing to overwrite prior UI evidence" }
        }

        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2
        }
        loginAttempted = true
        compose.onAllNodes(hasSetTextAction())[0].performTextInput(email)
        compose.onAllNodes(hasSetTextAction())[1].performTextInput(password)
        tapLocalized("Iniciar sesión", "Sign in", scroll = true)

        compose.waitUntil(timeoutMillis = 35_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("portalNavigationBar"))
                .fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasContentDescription(schoolName, substring = true))
                    .fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag("role-selector-list"))
                    .fetchSemanticsNodes().isNotEmpty()
        }
        val institution = compose.onAllNodes(hasContentDescription(schoolName, substring = true))
        if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("portalNavigationBar"))
                .fetchSemanticsNodes().isEmpty() && institution.fetchSemanticsNodes().isNotEmpty()) {
            institution[0].performClick()
            compose.waitUntil(timeoutMillis = 20_000) {
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag("portalNavigationBar"))
                    .fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodes(androidx.compose.ui.test.hasTestTag("role-selector-list"))
                        .fetchSemanticsNodes().isNotEmpty()
            }
            if (compose.onAllNodes(androidx.compose.ui.test.hasTestTag("role-selector-list"))
                    .fetchSemanticsNodes().isNotEmpty()) {
                tapLocalized("Estudiante", "Student", substring = true)
            }
        }

        compose.onNodeWithTag("portalNavigationBar").assertExists()
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("student-dashboard-content"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        capture("dashboard")
        compose.onNodeWithTag("student-dashboard-content").performScrollToIndex(7)
        compose.onNodeWithTag("student-dashboard-section-summary").assertExists()
        val dashboardViewport = compose.onAllNodesWithTag("student-dashboard-content")
            .fetchSemanticsNodes().single().boundsInRoot
        val summaryCard = compose.onAllNodesWithTag("student-dashboard-section-summary")
            .fetchSemanticsNodes().single().boundsInRoot
        val bottomNavigation = compose.onAllNodesWithTag("portalNavigationBar")
            .fetchSemanticsNodes().single().boundsInRoot
        check(summaryCard.top >= dashboardViewport.top) {
            "The complete final dashboard card must remain inside the dashboard viewport"
        }
        check(summaryCard.bottom <= bottomNavigation.top) {
            "The complete final dashboard card must scroll above the persistent bottom navigation"
        }
        capture("dashboard-bottom")

        tapLocalized("Asignaturas", "Subjects", role = Role.Tab)
        waitForTag("student-subjects-list")
        compose.onNodeWithTag("student-subjects-list").assertExists()
        compose.onNodeWithText("Synthetic Mobile Mathematics").assertExists()
        capture("subjects")
        compose.onNodeWithTag("student-subject-$assignmentId").performClick()
        waitForTag("student-subject-detail")
        compose.onNodeWithTag("student-subject-detail").assertExists()
        compose.onNodeWithText("Synthetic Mobile Mathematics").assertExists()
        capture("subject-detail")

        tapLocalized("Horario", "Schedule", role = Role.Tab)
        waitForTag("student-schedule-content")
        compose.onNodeWithTag("student-schedule-content").assertExists()
        val scheduleViewport = compose.onAllNodesWithTag("student-schedule-content")
            .fetchSemanticsNodes().single().boundsInRoot
        val minimumControlInset = 8f * compose.activity.resources.displayMetrics.density
        val previousDayBounds = compose.onAllNodesWithTag("student-schedule-previous-day")
            .fetchSemanticsNodes().single().boundsInRoot
        val nextDayBounds = compose.onAllNodesWithTag("student-schedule-next-day")
            .fetchSemanticsNodes().single().boundsInRoot
        check(previousDayBounds.left >= scheduleViewport.left + minimumControlInset) {
            "Previous-day control must remain inside the schedule viewport with a safe left inset"
        }
        check(nextDayBounds.right <= scheduleViewport.right - minimumControlInset) {
            "Next-day control must remain inside the schedule viewport with a safe right inset"
        }
        var syntheticScheduleVisible = false
        for (dayOffset in 0..6) {
            if (compose.onAllNodesWithText("Synthetic Mobile Room 9A", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()) {
                syntheticScheduleVisible = true
                break
            }
            if (dayOffset < 6) compose.onNodeWithTag("student-schedule-next-day").performClick()
        }
        check(syntheticScheduleVisible) { "No synthetic schedule entry appeared across the seven weekday selections" }
        capture("schedule")

        tapLocalized("Más", "More", role = Role.Tab)
        tapLocalized("Calificaciones", "Grades", scroll = true)
        waitForTag("student-grades-content")
        compose.onNodeWithTag("student-grades-content").assertExists()
        compose.onNodeWithText("Synthetic Mobile Quiz 1").assertExists()
        compose.onNodeWithText("Synthetic pedagogical feedback for the mobile student.").assertExists()
        capture("grades")

        tapLocalized("Más", "More", role = Role.Tab)
        tapLocalized("Asistencia", "Attendance", scroll = true)
        waitForTag("student-attendance-content")
        compose.onNodeWithTag("student-attendance-content").assertExists()
        compose.onNodeWithText("Synthetic Mobile Mathematics").assertExists()
        capture("attendance")
        check(logoutThroughUi()) { "The real synthetic MOBILE session must return to login after logout" }
        loginAttempted = false
    }

    private fun logoutThroughUi(): Boolean {
        if (compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2) return true
        val contextActions = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("portal-context-actions"))
        if (contextActions.fetchSemanticsNodes().isEmpty()) return false
        compose.onNodeWithTag("portal-context-actions").performClick()
        val signOut = compose.onAllNodes(androidx.compose.ui.test.hasTestTag("portal-action-sign-out"))
        if (signOut.fetchSemanticsNodes().isEmpty()) return false
        compose.onNodeWithTag("portal-action-sign-out").performClick()
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2
        }
        return true
    }

    private fun capture(screen: String) {
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "lumino-sec53a-ui-android-$screen.png"
        )).use { stream ->
            check(image.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "PNG screenshot encoding failed" }
        }
    }

    private fun waitForTag(tag: String) {
        try {
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag))
                    .fetchSemanticsNodes().isNotEmpty()
            }
        } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("Timed out waiting for the rendered success state '$tag'", timeout)
        }
    }

    private fun tapLocalized(
        spanish: String,
        english: String,
        substring: Boolean = false,
        scroll: Boolean = false,
        role: Role? = null,
    ) {
        val spanishVisible = compose.onAllNodesWithText(spanish, substring = substring).fetchSemanticsNodes().isNotEmpty()
        val label = if (spanishVisible) spanish else english
        val matchingNodes = compose.onAllNodesWithText(label, substring = substring)
        val target = if (role == null) {
            compose.onNodeWithText(label, substring = substring)
        } else {
            val tabIndex = matchingNodes.fetchSemanticsNodes().indexOfFirst { node ->
                node.config.contains(SemanticsProperties.Role) && node.config[SemanticsProperties.Role] == role
            }
            check(tabIndex >= 0) { "No matching $role node found for '$label'" }
            matchingNodes[tabIndex]
        }
        if (scroll) target.performScrollTo()
        target.performClick()
    }

    private val evidenceNames: List<String>
        get() = EVIDENCE_SCREENS.map { screen -> "lumino-sec53a-ui-android-$screen.png" }

    private companion object {
        const val LIVE_CONTEXT_FILE_NAME = "lumino-student-dashboard-live-context.json"
        val EVIDENCE_SCREENS = listOf(
            "dashboard", "dashboard-bottom", "subjects", "subject-detail",
            "schedule", "grades", "attendance"
        )
    }
}
