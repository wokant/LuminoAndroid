package com.wokant.luminostudy.studentdashboard

import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.EntryPointAccessors
import com.wokant.luminostudy.GradesLiveSessionEntryPoint
import com.wokant.luminostudy.MainActivity
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.data.remote.RefreshRequestDto
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** Fallback live integration through the app's Hilt ViewModels and production repositories. */
@RunWith(AndroidJUnit4::class)
class StudentGradesLiveIntegrationTest {
    @Test
    fun rawAuthApiRefreshFromEmulatorReceivesBackendResponse() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val contextFile = File(target.filesDir, LIVE_CONTEXT_FILE_NAME)
        check(contextFile.isFile) { "Protected Grades test context is absent" }
        val live = JSONObject(contextFile.readText())
        val runId = live.getString("runId")
        val stageFileName = live.getString("uiStageFileName")
        check(stageFileName == "ls08-grades-stage-$runId.json") { "Run-owned test stage file is invalid" }
        val seed = live.optJSONObject("sessionSeed") ?: error("Run-owned Backend session seed is absent")
        check(seed.optString("source") == "run-owned-backend-login") { "Session seed source is not run-owned" }
        val refreshToken = seed.optString("refreshToken")
        check(refreshToken.isNotBlank()) { "Backend-issued refresh token is absent" }
        val entryPoint = EntryPointAccessors.fromApplication(target, GradesLiveSessionEntryPoint::class.java)
        var status = 0
        var accessTokenPresent = false
        var nextRefreshTokenPresent = false
        var sessionScope = "NONE"
        var errorClass: String? = null
        var causeClass: String? = null
        var errorFrames = emptyList<StackTraceElement>()
        var causeFrames = emptyList<StackTraceElement>()
        try {
            val response = entryPoint.authApi().refresh(RefreshRequestDto(refreshToken)).execute()
            status = response.code()
            val body = response.body()
            accessTokenPresent = !body?.accessToken.isNullOrBlank()
            nextRefreshTokenPresent = !body?.refreshToken.isNullOrBlank()
            sessionScope = if (body?.sessionScope == "MOBILE") "MOBILE" else "OTHER"
            check(response.isSuccessful && accessTokenPresent && nextRefreshTokenPresent && sessionScope == "MOBILE") {
                "Production AuthApi refresh did not return a valid mobile session"
            }
        } catch (failure: Throwable) {
            errorClass = failure.javaClass.simpleName.takeIf { it.matches(Regex("[A-Za-z][A-Za-z0-9_$]{0,79}")) }
            causeClass = failure.cause?.javaClass?.simpleName?.takeIf { it.matches(Regex("[A-Za-z][A-Za-z0-9_$]{0,79}")) }
            errorFrames = failure.stackTrace.toList()
            causeFrames = failure.cause?.stackTrace?.toList() ?: emptyList()
            throw failure
        } finally {
            writeRawRefreshStage(target, stageFileName, runId, status, accessTokenPresent,
                nextRefreshTokenPresent, sessionScope, errorClass, causeClass, errorFrames, causeFrames)
        }
    }

    @Test
    fun realStudentGradesUsesProductionHiltNetworkingAndRepository() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val contextFile = File(target.filesDir, LIVE_CONTEXT_FILE_NAME)
        check(contextFile.isFile) { "Protected Grades test context is absent" }
        val live = JSONObject(contextFile.readText())
        val runId = live.getString("runId")
        val stageFileName = live.getString("uiStageFileName")
        check(stageFileName == "ls08-grades-stage-$runId.json") { "Run-owned test stage file is invalid" }
        val email = live.getString("email")
        val password = live.getString("password")
        val schoolId = live.getString("schoolId")
        check(email.isNotBlank() && password.isNotBlank() && schoolId.isNotBlank()) {
            "Protected synthetic login context is incomplete"
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var loginViewModel: LoginViewModel
            scenario.onActivity { activity ->
                loginViewModel = ViewModelProvider(activity)[LoginViewModel::class.java]
            }
            awaitState(scenario, 20_000) { loginViewModel.state.value.isInitialized }
            val previousSession = loginViewModel.session.value
            if (previousSession != null) {
                check(previousSession.email == email && previousSession.memberships.any {
                    it.schoolId == schoolId && it.schoolName == live.getString("schoolName")
                }) { "Refusing to replace a non-fixture session" }
                scenario.onActivity { loginViewModel.logoutAll() }
                awaitState(scenario, 20_000) { loginViewModel.session.value == null }
            }
            scenario.onActivity {
                loginViewModel.onEmailChanged(email)
                loginViewModel.onPasswordChanged(password)
                loginViewModel.submit()
            }

            val loginReady = awaitState(scenario, 35_000) {
                loginViewModel.session.value != null ||
                    (!loginViewModel.state.value.isLoading && loginViewModel.state.value.message != null)
            }
            val session = loginViewModel.session.value
            if (session == null) {
                writeStage(target, stageFileName, runId, "login-failed", false, false, false,
                    loginViewModel.state.value.message?.name ?: "NONE")
                throw AssertionError("Production login did not establish a session; state=${loginViewModel.state.value.message}")
            }
            assertNotNull(loginReady)
            val authorized = session.allows(MobileContext(schoolId, MobileRole.STUDENT))
            assertTrue("Authenticated session lacks the synthetic student context", authorized)
            writeStage(target, stageFileName, runId, "session-established", true, authorized, false, "NONE")

            lateinit var dashboardViewModel: StudentDashboardViewModel
            scenario.onActivity { activity ->
                dashboardViewModel = ViewModelProvider(activity)[StudentDashboardViewModel::class.java]
                dashboardViewModel.load(MobileContext(schoolId, MobileRole.STUDENT))
            }
            awaitState(scenario, 30_000) {
                dashboardViewModel.state.value !is StudentDashboardUiState.Idle &&
                    dashboardViewModel.state.value !is StudentDashboardUiState.Loading
            }
            val dashboardState = dashboardViewModel.state.value
            assertTrue("Expected the production Dashboard request to succeed, received ${dashboardState::class.simpleName}",
                dashboardState is StudentDashboardUiState.Success)
            writeStage(target, stageFileName, runId, "dashboard-loaded", true, authorized, false, "NONE")

            scenario.onActivity {
                dashboardViewModel.loadGrades(MobileContext(schoolId, MobileRole.STUDENT))
            }

            awaitState(scenario, 30_000) {
                dashboardViewModel.gradesState.value !is StudentGradesUiState.Idle &&
                    dashboardViewModel.gradesState.value !is StudentGradesUiState.Loading
            }
            val result = dashboardViewModel.gradesState.value
            assertTrue("Expected real Grades HTTP data, received ${result::class.simpleName}",
                result is StudentGradesUiState.Success)
            val grades = (result as StudentGradesUiState.Success).grades
            val grade = grades.items.single { it.assessmentName == EXPECTED_ASSESSMENT }
            assertEquals("4.5", grade.score)
            assertEquals(EXPECTED_SUBJECT, grade.subjectName)
            assertEquals(EXPECTED_PERIOD, grade.periodName)
            assertEquals(EXPECTED_FEEDBACK, grade.comment)
            writeStage(target, stageFileName, runId, "grades-loaded", true, authorized, true, "NONE")

            scenario.onActivity { loginViewModel.logoutAll() }
            awaitState(scenario, 20_000) { loginViewModel.session.value == null }
        }
    }

    private fun <T> awaitState(scenario: ActivityScenario<MainActivity>, timeoutMs: Long, read: () -> T): T {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        var value: T? = null
        while (System.nanoTime() < deadline) {
            scenario.onActivity { value = read() }
            val current = value
            if (current != null && ready(current)) return current
            Thread.sleep(50)
        }
        throw AssertionError("Timed out waiting for the production session or Grades state")
    }

    private fun ready(value: Any): Boolean = when (value) {
        is Boolean -> value
        else -> true
    }

    private fun writeStage(
        context: android.content.Context,
        fileName: String,
        runId: String,
        stage: String,
        sessionPresent: Boolean,
        authorizedStudentContext: Boolean,
        gradesLoaded: Boolean,
        loginMessage: String,
    ) {
        check(fileName == "ls08-grades-stage-$runId.json")
        val validMessages = setOf("NONE", "INVALID_EMAIL", "PASSWORD_TOO_SHORT", "REQUEST_TIMED_OUT",
            "CONNECTION_FAILED", "LOGIN_FAILED", "LOGIN_UNAUTHORIZED", "LOGIN_BAD_REQUEST",
            "LOGIN_RATE_LIMITED", "SERVICE_NOT_CONFIGURED", "REQUEST_FAILED", "INVALID_RESPONSE",
            "RECOVERY_UNAVAILABLE")
        check(loginMessage in validMessages)
        File(context.filesDir, fileName).writeText(JSONObject()
            .put("runId", runId)
            .put("stage", stage)
            .put("sessionPresent", sessionPresent)
            .put("authorizedStudentContext", authorizedStudentContext)
            .put("gradesLoaded", gradesLoaded)
            .put("loginMessage", loginMessage)
            .toString())
    }

    private fun writeRawRefreshStage(
        context: android.content.Context,
        fileName: String,
        runId: String,
        status: Int,
        accessTokenPresent: Boolean,
        refreshTokenPresent: Boolean,
        sessionScope: String,
        errorClass: String?,
        causeClass: String?,
        errorFrames: List<StackTraceElement>,
        causeFrames: List<StackTraceElement>,
    ) {
        check(fileName == "ls08-grades-stage-$runId.json")
        fun safeFrames(source: List<StackTraceElement>) = source.take(10).map { frame ->
            JSONObject().put("className", frame.className.takeIf { it.matches(Regex("[A-Za-z0-9_.$]{1,180}")) } ?: "<redacted>")
                .put("methodName", frame.methodName.takeIf { it.matches(Regex("[A-Za-z0-9_$<>-]{1,100}")) } ?: "<redacted>")
                .put("lineNumber", frame.lineNumber.takeIf { it >= 0 } ?: JSONObject.NULL)
        }
        File(context.filesDir, fileName).writeText(JSONObject()
            .put("runId", runId).put("stage", "raw-auth-refresh-response")
            .put("rawRefreshStatus", status).put("accessTokenPresent", accessTokenPresent)
            .put("refreshTokenPresent", refreshTokenPresent).put("sessionScope", sessionScope)
            .put("errorClass", errorClass ?: JSONObject.NULL).put("causeClass", causeClass ?: JSONObject.NULL)
            .put("errorFrames", org.json.JSONArray(safeFrames(errorFrames)))
            .put("causeFrames", org.json.JSONArray(safeFrames(causeFrames))).toString())
    }

    private companion object {
        const val LIVE_CONTEXT_FILE_NAME = "lumino-grades-live-context.json"
        const val EXPECTED_ASSESSMENT = "Synthetic Mobile Quiz 1"
        const val EXPECTED_SUBJECT = "Synthetic Mobile Mathematics"
        const val EXPECTED_PERIOD = "Synthetic Period 1"
        const val EXPECTED_FEEDBACK = "Synthetic pedagogical feedback for the mobile student."
    }
}
