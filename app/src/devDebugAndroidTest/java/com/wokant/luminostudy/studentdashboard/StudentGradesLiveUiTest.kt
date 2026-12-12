package com.wokant.luminostudy.studentdashboard

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.EntryPointAccessors
import com.wokant.luminostudy.MainActivity
import com.wokant.luminostudy.GradesLiveSessionEntryPoint
import com.wokant.luminostudy.R
import org.json.JSONObject
import org.junit.Rule
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import androidx.lifecycle.ViewModelProvider
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import kotlinx.coroutines.runBlocking

/** Focused live Grades UI cases. HTTP evidence is correlated by the run-owned proxy. */
@RunWith(AndroidJUnit4::class)
class StudentGradesLiveUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()
    private var loginAttempted = false
    private var diagnosticStage = "test-entry"

    @After
    fun bestEffortLogoutAfterFailure() {
        if (!loginAttempted) return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        runCatching {
            val entryPoint = EntryPointAccessors.fromApplication(context, GradesLiveSessionEntryPoint::class.java)
            val repository = entryPoint.authRepository()
            val tokens = entryPoint.sessionTokenManager()
            if (repository.session.value != null) runBlocking { repository.logout() }
            else tokens.clearForLogout()
            check(repository.session.value == null && tokens.currentAccessToken() == null && tokens.currentRefreshToken() == null) {
                "Run-owned synthetic session cleanup did not clear local credentials"
            }
        }.getOrElse { failure ->
            runCatching { logoutThroughUi() }
            throw failure
        }
    }

    @Test
    fun realStudentGradesShowsLiveFeedbackAndFiltersPeriod() {
        val liveContext = readLiveContext()
        recordStage(liveContext, "context-read")
        try {
            signIn(liveContext)
            openGrades(liveContext)

            markStage(liveContext, "grades-data-assertions")
            compose.onNodeWithText("Synthetic Mobile Quiz 1").assertExists()
            compose.onNodeWithText("Synthetic Mobile Mathematics", substring = true).assertExists()
            compose.onNodeWithText("Synthetic Period 1", substring = true).assertExists()
            val spanishScore = compose.onAllNodesWithText("4.5 de 5", substring = true).fetchSemanticsNodes().isNotEmpty()
            val englishScore = compose.onAllNodesWithText("4.5 of 5", substring = true).fetchSemanticsNodes().isNotEmpty()
            check(spanishScore || englishScore) { "The contractual 4.5 / 5 score was not visible" }
            compose.onNodeWithText("Synthetic pedagogical feedback for the mobile student.").assertExists()
            capture("grades-before-period-filter.png")

            markStage(liveContext, "period-filter-interaction")
            compose.onNodeWithTag("student-grades-period-filter").performClick()
            compose.onNodeWithText("Synthetic Period 1").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("student-grades-content").assertExists()
            compose.onNodeWithTag("student-grades-period-filter").assertTextContains("Synthetic Period 1")
            compose.onNodeWithText("Synthetic Mobile Quiz 1").assertExists()
            compose.onNodeWithText("Synthetic pedagogical feedback for the mobile student.").assertExists()
            capture("grades-period-filtered.png")
            markStage(liveContext, "completed")
        } catch (failure: Throwable) {
            val loginUiState = if (diagnosticStage == "login-submit-wait") diagnosticLoginUiState() else null
            recordStage(
                liveContext,
                diagnosticStage,
                failure.javaClass.simpleName,
                loginUiState,
                failure.stackTrace.toList(),
                failure.cause?.javaClass?.simpleName,
                failure.cause?.stackTrace?.toList() ?: emptyList(),
            )
            throw failure
        }
    }

    @Test
    fun realStudentGradesRetriesAfterLiveServiceUnavailable() {
        val liveContext = readLiveContext()
        try {
            signIn(liveContext)
            openGrades(liveContext)

            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithText("Reintentar").fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithText("Try again").fetchSemanticsNodes().isNotEmpty()
            }
            markStage(liveContext, "grades-retry-error-visible")
            check(compose.onAllNodesWithText("Calificaciones").fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Grades").fetchSemanticsNodes().isNotEmpty()) {
                "Grades error state did not remain visible"
            }
            compose.onNodeWithTag("student-academic-retry").assertHasClickAction()
            capture("grades-http-503-${liveContext.getString("runId")}.png")
            compose.onNodeWithTag("student-academic-retry").performClick()
            markStage(liveContext, "grades-retry-tapped")

            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithText("Synthetic Mobile Quiz 1").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Synthetic Mobile Quiz 1").assertExists()
            compose.onNodeWithText("Synthetic pedagogical feedback for the mobile student.").assertExists()
            markStage(liveContext, "grades-recovered")
            capture("grades-recovered-after-retry-${liveContext.getString("runId")}.png")
        } catch (failure: Throwable) {
            recordStage(liveContext, diagnosticStage, failure.javaClass.simpleName,
                errorFrames = failure.stackTrace.toList(), causeClass = failure.cause?.javaClass?.simpleName,
                causeFrames = failure.cause?.stackTrace?.toList() ?: emptyList())
            throw failure
        }
    }

    private fun readLiveContext(): JSONObject {
        val file = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            LIVE_CONTEXT_FILE_NAME,
        )
        check(file.isFile) { "Protected Grades test context is absent" }
        return JSONObject(file.readText())
    }

    private fun signIn(liveContext: JSONObject) {
        markStage(liveContext, "login-screen-ready-wait")
        val loginViewModel = ViewModelProvider(compose.activity)[LoginViewModel::class.java]
        compose.waitUntil(timeoutMillis = 30_000) {
            loginViewModel.state.value.isInitialized
        }
        if (loginViewModel.session.value != null) {
            check(loginViewModel.session.value?.email == liveContext.getString("email")) {
                "Refusing to replace a session that is not the run-owned synthetic account"
            }
            compose.waitUntil(timeoutMillis = 15_000) {
                compose.onAllNodes(hasTestTag("portal-context-actions")).fetchSemanticsNodes().isNotEmpty()
            }
            check(logoutThroughUi()) { "The prior synthetic session did not return to login" }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val seed = liveContext.optJSONObject("sessionSeed")
            ?: error("Run-owned Backend session seed is absent")
        check(seed.optString("source") == "run-owned-backend-login") { "Session seed source is not run-owned" }
        val accessToken = seed.optString("accessToken")
        val refreshToken = seed.optString("refreshToken")
        check(accessToken.isNotBlank() && refreshToken.isNotBlank()) { "Backend session seed is incomplete" }
        val entryPoint = EntryPointAccessors.fromApplication(context, GradesLiveSessionEntryPoint::class.java)
        loginAttempted = true
        entryPoint.sessionTokenManager().install(accessToken, refreshToken)
        val restored = runBlocking { entryPoint.authRepository().restoreSession() }
        check(restored != null && restored.email == liveContext.getString("email")) {
            "Production session restoration did not resolve the synthetic account"
        }
        check(restored.memberships.any {
            it.schoolId == liveContext.getString("schoolId") && it.schoolName == liveContext.getString("schoolName")
        }) { "Production session restoration did not resolve the expected synthetic institution" }
        markStage(liveContext, "backend-issued-session-restored-through-production-repository")
        compose.waitUntil(timeoutMillis = 35_000) {
            compose.onAllNodes(hasTestTag("portalNavigationBar")).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasContentDescription(liveContext.getString("schoolName"), substring = true))
                    .fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty()
        }
        val institution = compose.onAllNodes(hasContentDescription(liveContext.getString("schoolName"), substring = true))
        if (compose.onAllNodes(hasTestTag("portalNavigationBar")).fetchSemanticsNodes().isEmpty()
            && institution.fetchSemanticsNodes().isNotEmpty()) {
            institution[0].performClick()
            compose.waitUntil(timeoutMillis = 20_000) {
                compose.onAllNodes(hasTestTag("portalNavigationBar")).fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty()
            }
        }
        if (compose.onAllNodes(hasTestTag("role-selector-list")).fetchSemanticsNodes().isNotEmpty()) {
            markStage(liveContext, "student-role-selection")
            tapLocalized("Estudiante", "Student", substring = true)
        }
        markStage(liveContext, "student-dashboard-ready-wait")
        compose.onNodeWithTag("portalNavigationBar").assertExists()
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText("Synthetic Mobile Student").fetchSemanticsNodes().isNotEmpty()
        }
        markStage(liveContext, "student-dashboard-ready")
    }

    private fun openGrades(liveContext: JSONObject) {
        val more = if (compose.onAllNodesWithText("Más").fetchSemanticsNodes().isNotEmpty()) "Más" else "More"
        markStage(liveContext, "grades-navigation-menu")
        compose.onNodeWithText(more).performClick()
        markStage(liveContext, "grades-navigation-selection")
        tapLocalized("Calificaciones", "Grades", scroll = true)
        markStage(liveContext, "grades-screen-wait")
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("student-grades-content"))
                .fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag("student-academic-retry"))
                    .fetchSemanticsNodes().isNotEmpty()
        }
        markStage(liveContext, "grades-screen-ready")
    }

    private fun markStage(liveContext: JSONObject, stage: String) {
        diagnosticStage = stage
        recordStage(liveContext, stage)
    }

    private fun diagnosticLoginUiState(): JSONObject {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val loginViewModel = ViewModelProvider(compose.activity)[LoginViewModel::class.java]
        val viewModelState = loginViewModel.state.value
        fun visible(resourceId: Int) = compose.onAllNodesWithText(context.getString(resourceId), substring = true)
            .fetchSemanticsNodes().isNotEmpty()
        val fields = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
        fun fieldHasText(index: Int) = fields.getOrNull(index)?.config?.let { config ->
            config.contains(SemanticsProperties.EditableText) && config[SemanticsProperties.EditableText].text.isNotEmpty()
        } == true
        fun fieldIsPassword(index: Int) = fields.getOrNull(index)?.config
            ?.contains(SemanticsProperties.Password) == true
        val enabledSubmit = listOf("Iniciar sesión", "Sign in").any { label ->
            compose.onAllNodesWithText(label).fetchSemanticsNodes().any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        val clickableSubmit = listOf("Iniciar sesión", "Sign in").any { label ->
            compose.onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        return JSONObject()
            .put("editableFieldCountAtLeastTwo", fields.size >= 2)
            .put("firstEditableFieldHasText", fieldHasText(0))
            .put("secondEditableFieldHasText", fieldHasText(1))
            .put("firstEditableFieldIsPassword", fieldIsPassword(0))
            .put("secondEditableFieldIsPassword", fieldIsPassword(1))
            .put("submitButtonEnabled", enabledSubmit)
            .put("submitButtonHasClickAction", clickableSubmit)
            .put("viewModelInitialized", viewModelState.isInitialized)
            .put("viewModelLoading", viewModelState.isLoading)
            .put("viewModelSessionPresent", loginViewModel.session.value != null)
            .put("viewModelHasEmailInput", viewModelState.email.isNotBlank())
            .put("viewModelPasswordMeetsMinimumLength", viewModelState.password.length >= 12)
            .put("viewModelMessage", viewModelState.message?.name ?: "NONE")
            .put("invalidEmailVisible", visible(R.string.error_invalid_email))
            .put("passwordTooShortVisible", visible(R.string.error_password_too_short))
            .put("badRequestVisible", visible(R.string.error_login_bad_request))
            .put("unauthorizedVisible", visible(R.string.error_login_unauthorized))
            .put("connectionFailureVisible", visible(R.string.error_connection_failed))
            .put("loginFailureVisible", visible(R.string.error_login_failed))
    }

    private fun recordStage(
        liveContext: JSONObject,
        stage: String,
        errorClass: String? = null,
        loginUiState: JSONObject? = null,
        errorFrames: List<StackTraceElement> = emptyList(),
        causeClass: String? = null,
        causeFrames: List<StackTraceElement> = emptyList(),
    ) {
        val runId = liveContext.getString("runId")
        val resultName = liveContext.getString("uiStageFileName")
        check(resultName == "ls08-grades-stage-$runId.json") { "The run-owned UI stage file is invalid" }
        fun safeFrames(source: List<StackTraceElement>) = source.take(10).map { frame ->
            JSONObject()
                .put("className", frame.className.takeIf { it.matches(Regex("[A-Za-z0-9_.$]{1,180}")) } ?: "<redacted>")
                .put("methodName", frame.methodName.takeIf { it.matches(Regex("[A-Za-z0-9_$<>-]{1,100}")) } ?: "<redacted>")
                .put("lineNumber", frame.lineNumber.takeIf { it >= 0 } ?: JSONObject.NULL)
        }
        File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, resultName)
            .writeText(JSONObject().put("runId", runId).put("stage", stage)
                .put("errorClass", errorClass ?: JSONObject.NULL)
                .put("loginUiState", loginUiState ?: JSONObject.NULL)
                .put("errorFrames", org.json.JSONArray(safeFrames(errorFrames)))
                .put("causeClass", causeClass ?: JSONObject.NULL)
                .put("causeFrames", org.json.JSONArray(safeFrames(causeFrames))).toString())
    }

    private fun tapLocalized(
        spanish: String,
        english: String,
        scroll: Boolean = false,
        substring: Boolean = false,
    ) {
        val label = if (compose.onAllNodesWithText(spanish, substring = substring).fetchSemanticsNodes().isNotEmpty()) spanish else english
        val node = compose.onNodeWithText(label, substring = substring)
        if (scroll) node.performScrollTo()
        node.performClick()
    }

    private fun logoutThroughUi(): Boolean {
        if (compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2) return true
        if (compose.onAllNodes(hasTestTag("portal-context-actions")).fetchSemanticsNodes().isEmpty()) return false
        compose.onNodeWithTag("portal-context-actions").performClick()
        if (compose.onAllNodes(hasTestTag("portal-action-sign-out")).fetchSemanticsNodes().isEmpty()) return false
        compose.onNodeWithTag("portal-action-sign-out").performClick()
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size >= 2
        }
        return true
    }

    private fun capture(fileName: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val destination = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            fileName,
        )
        check(!destination.exists()) { "Refusing to overwrite existing Grades evidence" }
        FileOutputStream(destination).use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "Grades evidence PNG encoding failed" }
        }
    }

    private companion object {
        const val LIVE_CONTEXT_FILE_NAME = "lumino-grades-live-context.json"
    }
}
