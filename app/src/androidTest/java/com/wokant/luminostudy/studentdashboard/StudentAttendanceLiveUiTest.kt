package com.wokant.luminostudy.studentdashboard

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextContains
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import com.wokant.luminostudy.GradesLiveSessionEntryPoint
import com.wokant.luminostudy.MainActivity
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONArray
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class StudentAttendanceLiveUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private var loginAttempted = false
    private var latestStage = "attendance-test-entry"
    private var liveContext: JSONObject? = null
    private var events = mutableListOf<String>()

    @After
    fun clearRunOwnedSyntheticSessionAfterFailure() {
        if (!loginAttempted) return
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(target, GradesLiveSessionEntryPoint::class.java)
            val auth = entryPoint.authRepository()
            val tokens = entryPoint.sessionTokenManager()
            if (auth.session.value != null) runBlocking { auth.logout() } else tokens.clearForLogout()
            check(auth.session.value == null && tokens.currentAccessToken() == null && tokens.currentRefreshToken() == null) {
                "Run-owned synthetic session cleanup did not clear local credentials"
            }
        }.getOrElse { failure ->
            runCatching { logoutThroughUi() }
            throw failure
        }
    }

    @Test
    fun realAttendanceFilterRetriesAfterServiceUnavailableAndKeepsSelectedPeriod() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val context = JSONObject(File(appContext.filesDir, LIVE_CONTEXT_FILE_NAME).readText())
        liveContext = context
        val runId = context.getString("runId")
        val schoolName = context.getString("schoolName")
        val periodName = context.getString("academicPeriodLabel")
        val stageFile = File(appContext.filesDir, context.getString("uiStageFileName"))
        check(context.getBoolean("expectAttendanceRetry")) { "This focal scenario requires a controlled live 503." }
        check(!stageFile.exists()) { "Refusing to overwrite prior Attendance UI stage evidence." }
        recordStage("attendance-context-read")

        try {
            restoreRunOwnedSession(context)
            recordStage("attendance-session-restored")
            awaitStudentPortal(schoolName)
            recordStage("attendance-dashboard-ready")

            tapLocalized("Más", "More", roleTab = true)
            tapLocalized("Asistencia", "Attendance", scroll = true)
            compose.waitUntil(timeoutMillis = 35_000) {
                compose.onAllNodesWithTag("student-attendance-content").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(context.getString("subjectLabel")).assertExists()
            events += "attendance-loaded"
            recordStage("attendance-screen-ready")

            compose.onNodeWithTag("student-attendance-period-filter").performClick()
            compose.onNodeWithText(periodName).performClick()
            events += "period-selected"
            recordStage("attendance-period-selected", periodName)

            compose.waitUntil(timeoutMillis = 3_000) {
                compose.onAllNodesWithTag("student-attendance-refreshing").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("student-attendance-content").assertExists()
            compose.onNodeWithTag("student-attendance-period-filter").assertTextContains(periodName)
            events += "refreshing-with-period-visible"
            recordStage("attendance-refreshing", periodName)
            capture(appContext.filesDir, "refreshing")

            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithTag("student-academic-retry").fetchSemanticsNodes().isNotEmpty()
            }
            events += "filtered-503-visible"
            recordStage("attendance-503-visible", periodName)
            capture(appContext.filesDir, "503")
            compose.onNodeWithTag("student-academic-retry").performClick()
            events += "retry-tapped"
            recordStage("attendance-retry-tapped", periodName)

            compose.waitUntil(timeoutMillis = 35_000) {
                compose.onAllNodesWithTag("student-attendance-content").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText(context.getString("subjectLabel")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("student-attendance-period-filter").assertTextContains(periodName)
            val absentStatus = appContext.getString(com.wokant.luminostudy.R.string.student_attendance_status_absent)
            compose.onNode(
                hasText(absentStatus, substring = true)
                    and hasAnyAncestor(hasTestTag("student-attendance-record"))
            ).assertExists()
            val expectedCivilDate = LocalDate.parse("2026-12-02")
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))
            compose.onNode(
                hasText(expectedCivilDate, substring = true)
                    and hasAnyAncestor(hasTestTag("student-attendance-record"))
            ).assertExists()
            compose.onNodeWithText(appContext.getString(
                com.wokant.luminostudy.R.string.student_attendance_note,
                context.getString("note")
            )).assertExists()
            events += "attendance-recovered"
            capture(appContext.filesDir, "recovered")

            check(logoutThroughUi()) { "Run-owned synthetic session did not return to login after logout." }
            events += "logout-completed"
            latestStage = "attendance-recovered"
            recordStage(latestStage, periodName)
            loginAttempted = false
        } catch (failure: Throwable) {
            recordStage("attendance-test-failed", periodName, failure)
            throw failure
        }
    }

    private fun restoreRunOwnedSession(context: JSONObject) {
        val loginViewModel = ViewModelProvider(compose.activity)[LoginViewModel::class.java]
        compose.waitUntil(timeoutMillis = 30_000) { loginViewModel.state.value.isInitialized }
        check(loginViewModel.session.value == null) { "Refusing to replace a pre-existing app session." }

        val seed = context.optJSONObject("sessionSeed")
            ?: error("Run-owned Backend session seed is absent")
        check(seed.optString("source") == "run-owned-backend-login") { "Session seed source is not run-owned" }
        val accessToken = seed.optString("accessToken")
        val refreshToken = seed.optString("refreshToken")
        check(accessToken.isNotBlank() && refreshToken.isNotBlank()) { "Backend session seed is incomplete" }

        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val entryPoint = EntryPointAccessors.fromApplication(app, GradesLiveSessionEntryPoint::class.java)
        loginAttempted = true
        entryPoint.sessionTokenManager().install(accessToken, refreshToken)
        val restored = runBlocking { entryPoint.authRepository().restoreSession() }
        check(restored != null) { "Production repository did not restore the Backend-issued synthetic session" }
        check(restored.memberships.any {
            it.schoolId == context.getString("schoolId") && it.schoolName == context.getString("schoolName")
        }) { "Production repository resolved a different synthetic institution" }
    }

    private fun awaitStudentPortal(schoolName: String) {
        compose.waitUntil(timeoutMillis = 35_000) {
            compose.onAllNodes(hasTestTag("portalNavigationBar")).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasContentDescription(schoolName, substring = true)).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty()
        }
        val institution = compose.onAllNodes(hasContentDescription(schoolName, substring = true))
        if (compose.onAllNodes(hasTestTag("portalNavigationBar")).fetchSemanticsNodes().isEmpty()
            && institution.fetchSemanticsNodes().isNotEmpty()) {
            institution[0].performClick()
            compose.waitUntil(timeoutMillis = 20_000) {
                compose.onAllNodes(hasTestTag("portalNavigationBar")).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty()
            }
        }
        if (compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty()) {
            tapLocalized("Estudiante", "Student", substring = true)
        }
        compose.onNodeWithTag("portalNavigationBar").assertExists()
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithTag("student-dashboard-content").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun recordStage(stage: String, selectedPeriod: String? = null, failure: Throwable? = null) {
        latestStage = stage
        val context = liveContext ?: return
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val eventArray = JSONArray().also { array -> events.forEach(array::put) }
        val payload = JSONObject().put("runId", context.getString("runId")).put("stage", stage).put("events", eventArray)
        selectedPeriod?.let { payload.put("selectedPeriodLabel", it) }
        failure?.let { error ->
            payload.put("errorClass", safeClassName(error))
            safeFrames(error.stackTrace).takeIf { it.length() > 0 }?.let { payload.put("errorFrames", it) }
            val cause = error.cause
            if (cause != null && cause !== error) {
                payload.put("causeClass", safeClassName(cause))
                safeFrames(cause.stackTrace).takeIf { it.length() > 0 }?.let { payload.put("causeFrames", it) }
            }
        }
        val stageFile = File(app.filesDir, context.getString("uiStageFileName"))
        val temporaryFile = File(app.filesDir, "${stageFile.name}.tmp")
        FileOutputStream(temporaryFile).use { stream ->
            stream.write(payload.toString().toByteArray(Charsets.UTF_8))
            stream.flush()
            stream.fd.sync()
        }
        check(temporaryFile.renameTo(stageFile)) { "Unable to persist sanitized Attendance stage." }
    }

    private fun safeClassName(error: Throwable): String = error.javaClass.simpleName
        .takeIf { it.matches(Regex("[A-Za-z][A-Za-z0-9_$]{0,79}")) } ?: "Error"

    private fun safeFrames(frames: Array<StackTraceElement>): JSONArray = JSONArray().also { array ->
        frames.asSequence().take(10).forEach { frame ->
            val className = frame.className.takeIf { it.matches(Regex("[A-Za-z0-9_.$<>-]{1,180}")) } ?: return@forEach
            val methodName = frame.methodName.takeIf { it.matches(Regex("[A-Za-z0-9_.$<>-]{1,100}")) } ?: return@forEach
            array.put(JSONObject()
                .put("className", className)
                .put("methodName", methodName)
                .put("lineNumber", frame.lineNumber.takeIf { it >= 0 } ?: JSONObject.NULL))
        }
    }

    private fun capture(directory: File, label: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(directory, "ls09-attendance-$label.png")).use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Attendance PNG encoding failed." }
        }
    }

    private fun tapLocalized(
        spanish: String,
        english: String,
        substring: Boolean = false,
        scroll: Boolean = false,
        roleTab: Boolean = false
    ) {
        val spanishVisible = compose.onAllNodesWithText(spanish, substring = substring).fetchSemanticsNodes().isNotEmpty()
        val label = if (spanishVisible) spanish else english
        val matches = compose.onAllNodesWithText(label, substring = substring)
        val target = if (roleTab) {
            val tab = matches.fetchSemanticsNodes().indexOfFirst { node ->
                node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Role) &&
                    node.config[androidx.compose.ui.semantics.SemanticsProperties.Role] == androidx.compose.ui.semantics.Role.Tab
            }
            check(tab >= 0) { "No navigation tab found for '$label'." }
            matches[tab]
        } else compose.onNodeWithText(label, substring = substring)
        if (scroll) target.performScrollTo()
        target.performClick()
    }

    private fun logoutThroughUi(): Boolean {
        if (compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2) return true
        if (compose.onAllNodesWithTag("portal-context-actions").fetchSemanticsNodes().isEmpty()) return false
        compose.onNodeWithTag("portal-context-actions").performClick()
        if (compose.onAllNodesWithTag("portal-action-sign-out").fetchSemanticsNodes().isEmpty()) return false
        compose.onNodeWithTag("portal-action-sign-out").performClick()
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2
        }
        return true
    }

    private companion object {
        const val LIVE_CONTEXT_FILE_NAME = "lumino-ls09-attendance-context.json"
    }
}
