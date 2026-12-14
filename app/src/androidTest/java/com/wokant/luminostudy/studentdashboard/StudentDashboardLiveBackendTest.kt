package com.wokant.luminostudy.studentdashboard

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.studentdashboard.data.remote.ConfiguredStudentDashboardApi
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.URI
import javax.inject.Provider

/** Opt-in integration against the owner's local synthetic Nest/PostgreSQL runtime. */
@RunWith(AndroidJUnit4::class)
class StudentDashboardLiveBackendTest {
    @Test
    fun realBackendResponseMapsToSuccessAndContextChangesClearPriorData() {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val contextFile = File(targetContext.filesDir, LIVE_CONTEXT_FILE_NAME)
        val liveContextRequired = InstrumentationRegistry.getArguments().getString("dashboardLiveRequired") == "true"
        if (!contextFile.isFile) {
            if (liveContextRequired) throw AssertionError("Required protected live dashboard context is absent")
            assumeTrue("Supply the protected app-private synthetic dashboard context file to opt in", false)
        }
        val liveContext = JSONObject(contextFile.readText()).let { json ->
            DashboardLiveContext(
                baseUrl = json.getString("baseUrl"),
                email = json.getString("email"),
                guardianEmail = json.getString("guardianEmail"),
                password = json.getString("password"),
                schoolId = json.getString("schoolId"),
                otherSchoolId = json.getString("otherSchoolId"),
                studentId = json.getString("studentId"),
            )
        }
        val liveBaseUri = URI(liveContext.baseUrl)
        require(liveBaseUri.scheme == "http" && liveBaseUri.host == "10.0.2.2"
            && liveBaseUri.port in 1024..65535 && liveBaseUri.path == "/api/v1/") {
            "The live dashboard context must use the emulator loopback alias and dynamic forwarded backend port"
        }
        require(listOf(liveContext.email, liveContext.guardianEmail, liveContext.password, liveContext.schoolId, liveContext.otherSchoolId, liveContext.studentId).all { it.isNotBlank() }) {
            "The protected live dashboard context is incomplete"
        }

        val studentLogin = mobileLogin(OkHttpClient(), liveContext.baseUrl, liveContext.email, liveContext.password)
        assertEquals("MOBILE", studentLogin.getString("sessionScope"))
        val accessToken = studentLogin.getString("accessToken")
        var dashboardHttpStatus: Int? = null
        var subjectsHttpStatus: Int? = null
        val authenticatedClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("Authorization", "Bearer $accessToken")
                    .build()
                val response = chain.proceed(request)
                if (request.url.encodedPath.endsWith("/student-portal/dashboard")) {
                    dashboardHttpStatus = response.code
                }
                if (request.url.encodedPath.endsWith("/student-portal/subjects")) {
                    subjectsHttpStatus = response.code
                }
                response
            }
            .build()
        val api = ConfiguredStudentDashboardApi(
            configuredBaseUrl = liveContext.baseUrl,
            json = Json { ignoreUnknownKeys = true },
            client = Provider { authenticatedClient }
        )
        val repository = StudentDashboardRemoteRepository(api)
        val viewModel = StudentDashboardViewModel(
            com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard(repository)
        )
        val studentContext = MobileContext(liveContext.schoolId, MobileRole.STUDENT)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.load(studentContext)
        }
        val success = awaitSettledState(viewModel)
        assertTrue(
            "Expected real dashboard request to succeed; state=${success::class.simpleName}, HTTP=$dashboardHttpStatus",
            success is StudentDashboardUiState.Success,
        )
        val dashboard = (success as StudentDashboardUiState.Success).dashboard
        assertEquals("Synthetic Mobile Student", dashboard.studentName)
        assertEquals("Synthetic School Year 2026", dashboard.enrollments.single().academicYear)
        assertEquals("Synthetic Mobile 9A", dashboard.enrollments.single().classroom)
        assertEquals("Synthetic Mobile Mathematics", dashboard.subjects.single().name)
        assertEquals("Synthetic Mobile Room 9A", dashboard.schedule.single().room)
        assertEquals("Synthetic Mobile Workbook Task", dashboard.tasks.single().title)
        assertEquals("Synthetic Mobile Science Fair", dashboard.events.single().title)
        assertTrue("Expected assessment grades in the mapped dashboard", dashboard.grades.isNotEmpty())
        assertTrue("Expected academic summary from the persisted synthetic grade", dashboard.gradeSummaries.isNotEmpty())
        val liveDashboardJson = liveGet(authenticatedClient, liveContext.baseUrl, "student-portal/dashboard", liveContext.schoolId)
        assertTrue("Dashboard must not expose grade feedback", !liveDashboardJson.contains(PEDAGOGICAL_FEEDBACK))

        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.loadSubjects(studentContext) }
        val subjectsState = awaitSubjectsState(viewModel)
        assertEquals("Expected the real student subjects endpoint to return HTTP 200", 200, subjectsHttpStatus)
        assertTrue(
            "The HTTP 200 student subjects response should decode and map; state=${subjectsState::class.simpleName}",
            subjectsState is StudentSubjectsUiState.Success,
        )
        val subject = (subjectsState as StudentSubjectsUiState.Success).subjects.single()
        assertEquals("Synthetic Mobile Mathematics", subject.name)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.loadSubjectDetail(studentContext, subject.assignmentId)
        }
        val detailState = awaitSubjectDetailState(viewModel)
        assertTrue("Expected real subject detail request to succeed", detailState is StudentSubjectDetailUiState.Success)
        val detail = (detailState as StudentSubjectDetailUiState.Success).subject
        assertEquals("Synthetic Mobile Mathematics", detail.name)
        assertTrue(detail.schedule.any { it.room == "Synthetic Mobile Room 9A" })

        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.loadSchedule(studentContext) }
        val scheduleState = awaitScheduleState(viewModel)
        assertTrue("Expected real schedule request to succeed", scheduleState is StudentScheduleUiState.Success)
        assertTrue(
            (scheduleState as StudentScheduleUiState.Success).entries.any {
                it.room == "Synthetic Mobile Room 9A" && it.subject == "Synthetic Mobile Mathematics"
            }
        )

        InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.loadGrades(studentContext) }
        val gradesState = awaitGradesState(viewModel)
        assertTrue("Expected real grades request to succeed", gradesState is StudentGradesUiState.Success)
        val grades = (gradesState as StudentGradesUiState.Success).grades
        assertTrue(grades.items.any { it.assessmentName == "Synthetic Mobile Quiz 1" && it.score == "4.5" })
        val gradesPayload = JSONObject(liveGet(authenticatedClient, liveContext.baseUrl, "student-portal/grades", liveContext.schoolId))
        val gradeItems = gradesPayload.getJSONArray("items")
        val pedagogicalFeedback = (0 until gradeItems.length())
            .map { gradeItems.getJSONObject(it) }
            .first { it.getJSONObject("assessment").getString("name") == "Synthetic Mobile Quiz 1" }
            .getString("comment")
        assertEquals(PEDAGOGICAL_FEEDBACK, pedagogicalFeedback)

        val guardianLogin = mobileLogin(OkHttpClient(), liveContext.baseUrl, liveContext.guardianEmail, liveContext.password)
        assertEquals("MOBILE", guardianLogin.getString("sessionScope"))
        val guardianGrades = JSONObject(
            liveGet(
                clientWithBearer(guardianLogin.getString("accessToken")),
                liveContext.baseUrl,
                "guardian-portal/children/${liveContext.studentId}/grades",
                liveContext.schoolId
            )
        )
        val guardianItems = guardianGrades.getJSONArray("items")
        val guardianFeedback = (0 until guardianItems.length())
            .map { guardianItems.getJSONObject(it) }
            .first { it.getJSONObject("assessment").getString("name") == "Synthetic Mobile Quiz 1" }
            .getString("comment")
        assertEquals(PEDAGOGICAL_FEEDBACK, guardianFeedback)
        val academicPeriodId = grades.periods.firstOrNull()?.id
        assertTrue("Expected the synthetic grade response to include a period", !academicPeriodId.isNullOrBlank())

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.loadAttendance(studentContext, StudentAttendanceFilters(academicPeriodId = academicPeriodId))
        }
        val attendanceState = awaitAttendanceState(viewModel)
        assertTrue("Expected real attendance request to succeed", attendanceState is StudentAttendanceUiState.Success)
        val attendance = (attendanceState as StudentAttendanceUiState.Success).attendance
        assertTrue(attendance.items.any { it.status == "ABSENT" && it.subjectName == "Synthetic Mobile Mathematics" })

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.load(MobileContext(liveContext.schoolId, MobileRole.GUARDIAN))
        }
        assertEquals(StudentDashboardUiState.Idle, viewModel.state.value)
        assertEquals(StudentSubjectsUiState.Idle, viewModel.subjectsState.value)
        assertEquals(StudentSubjectDetailUiState.Idle, viewModel.subjectDetailState.value)
        assertEquals(StudentScheduleUiState.Idle, viewModel.scheduleState.value)
        assertEquals(StudentGradesUiState.Idle, viewModel.gradesState.value)
        assertEquals(StudentAttendanceUiState.Idle, viewModel.attendanceState.value)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.load(studentContext)
        }
        assertTrue(awaitSettledState(viewModel) is StudentDashboardUiState.Success)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel.load(MobileContext(liveContext.otherSchoolId, MobileRole.STUDENT))
        }
        assertEquals(StudentDashboardUiState.Forbidden, awaitSettledState(viewModel))
        assertEquals(StudentSubjectsUiState.Idle, viewModel.subjectsState.value)
        assertEquals(StudentSubjectDetailUiState.Idle, viewModel.subjectDetailState.value)
        assertEquals(StudentScheduleUiState.Idle, viewModel.scheduleState.value)
        assertEquals(StudentGradesUiState.Idle, viewModel.gradesState.value)
        assertEquals(StudentAttendanceUiState.Idle, viewModel.attendanceState.value)
    }

    private fun awaitSettledState(viewModel: StudentDashboardViewModel): StudentDashboardUiState = runBlocking {
        withTimeout(20_000) {
            viewModel.state.first { it !is StudentDashboardUiState.Idle && it !is StudentDashboardUiState.Loading }
        }
    }

    private fun liveGet(client: OkHttpClient, baseUrl: String, path: String, schoolId: String): String {
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/$path")
            .header("X-School-Id", schoolId)
            .get()
            .build()
        return client.newCall(request).execute().use { response ->
            assertTrue("Live ${path.substringAfterLast('/')} request failed with HTTP ${response.code}", response.isSuccessful)
            response.body?.string().orEmpty()
        }
    }

    private fun mobileLogin(client: OkHttpClient, baseUrl: String, email: String, password: String): JSONObject {
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/auth/mobile/login")
            .post(JSONObject().put("email", email).put("password", password)
                .toString().toRequestBody("application/json".toMediaType()))
            .build()
        return client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            assertTrue("Synthetic MOBILE login failed with HTTP ${response.code}", response.isSuccessful)
            JSONObject(body)
        }
    }

    private fun clientWithBearer(accessToken: String): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $accessToken").build())
        }
        .build()

    private fun awaitSubjectsState(viewModel: StudentDashboardViewModel): StudentSubjectsUiState = runBlocking {
        withTimeout(20_000) {
            viewModel.subjectsState.first { it !is StudentSubjectsUiState.Idle && it !is StudentSubjectsUiState.Loading }
        }
    }

    private fun awaitSubjectDetailState(viewModel: StudentDashboardViewModel): StudentSubjectDetailUiState = runBlocking {
        withTimeout(20_000) {
            viewModel.subjectDetailState.first {
                it !is StudentSubjectDetailUiState.Idle && it !is StudentSubjectDetailUiState.Loading
            }
        }
    }

    private fun awaitScheduleState(viewModel: StudentDashboardViewModel): StudentScheduleUiState = runBlocking {
        withTimeout(20_000) {
            viewModel.scheduleState.first { it !is StudentScheduleUiState.Idle && it !is StudentScheduleUiState.Loading }
        }
    }

    private fun awaitGradesState(viewModel: StudentDashboardViewModel): StudentGradesUiState = runBlocking {
        withTimeout(20_000) {
            viewModel.gradesState.first { it !is StudentGradesUiState.Idle && it !is StudentGradesUiState.Loading }
        }
    }

    private fun awaitAttendanceState(viewModel: StudentDashboardViewModel): StudentAttendanceUiState = runBlocking {
        withTimeout(20_000) {
            viewModel.attendanceState.first { it !is StudentAttendanceUiState.Idle && it !is StudentAttendanceUiState.Loading }
        }
    }

    private data class DashboardLiveContext(
        val baseUrl: String,
        val email: String,
        val guardianEmail: String,
        val password: String,
        val schoolId: String,
        val otherSchoolId: String,
        val studentId: String,
    )

    private companion object {
        const val LIVE_CONTEXT_FILE_NAME = "lumino-student-dashboard-live-context.json"
        const val PEDAGOGICAL_FEEDBACK = "Synthetic pedagogical feedback for the mobile student."
    }
}
