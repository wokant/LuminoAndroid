package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.studentdashboard.data.remote.ConfiguredStudentDashboardApi
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTaskSubmissionDto
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import okhttp3.MediaType.Companion.toMediaType
import javax.inject.Provider

class StudentDashboardApiTest {
    @Test
    fun requestIsScopedToSchoolAndEmptyArraysRemainEmpty() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(emptyDashboardJson))
            val repository = StudentDashboardRemoteRepository(api(server))

            val result = repository.load(StudentDashboardContext("school-synthetic", "year-synthetic"))

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/student-portal/dashboard?academicYearId=year-synthetic", request.path)
            assertEquals("school-synthetic", request.getHeader("X-School-Id"))
            assertTrue(result.isSuccess)
            assertEquals(emptyList<Any>(), result.getOrThrow().gradeSummaries)
        }
    }

    @Test
    fun forbiddenResponseIsSanitized() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403).setBody("""{"statusCode":403,"message":"sensitive detail","path":"/api/v1/student-portal/dashboard","timestamp":"now"}"""))
            val result = StudentDashboardRemoteRepository(api(server)).load(StudentDashboardContext("school-synthetic"))

            val failure = result.exceptionOrNull() as StudentDashboardException
            assertEquals(StudentDashboardFailure.Forbidden, failure.failure)
            assertEquals("Student dashboard request failed", failure.message)
        }
    }

    @Test
    fun subjectDetailUsesSchoolContextAndMapsOnlyPublishedAcademicDetails() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(subjectDetailJson))
            val repository = StudentDashboardRemoteRepository(api(server))

            val result = repository.loadSubjectDetail(StudentDashboardContext("school-synthetic"), "assignment-synthetic")

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/student-portal/subjects/assignment-synthetic", request.path)
            assertEquals("school-synthetic", request.getHeader("X-School-Id"))
            assertTrue(result.isSuccess)
            assertEquals("Synthetic Mathematics", result.getOrThrow().name)
            assertEquals("Synthetic Teacher", result.getOrThrow().teacherName)
            assertEquals(listOf("Synthetic workbook"), result.getOrThrow().publishedTasks.map { it.title })
        }
    }

    @Test
    fun subjectListUsesDedicatedAuthenticatedEndpoint() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(subjectsJson))
            val repository = StudentDashboardRemoteRepository(api(server))

            val result = repository.loadSubjects(StudentDashboardContext("school-synthetic"))

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/student-portal/subjects", request.path)
            assertEquals("school-synthetic", request.getHeader("X-School-Id"))
            assertTrue(result.isSuccess)
            assertEquals("assignment-synthetic", result.getOrThrow().single().assignmentId)
            assertEquals("Synthetic Mathematics", result.getOrThrow().single().name)
        }
    }

    @Test
    fun scheduleUsesStudentEndpointAndMapsAuthorizedAcademicRows() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(scheduleJson))
            val repository = StudentDashboardRemoteRepository(api(server))

            val result = repository.loadSchedule(StudentDashboardContext("school-synthetic", "year-synthetic"))

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/student-portal/schedule?academicYearId=year-synthetic", request.path)
            assertEquals("school-synthetic", request.getHeader("X-School-Id"))
            assertTrue(result.isSuccess)
            assertEquals("Synthetic Mathematics", result.getOrThrow().single().subject)
            assertEquals("Synthetic Teacher", result.getOrThrow().single().teacherName)
            assertEquals("Synthetic Room 9A", result.getOrThrow().single().room)
        }
    }

    @Test
    fun liveScheduleMappingPreservesBackendIsoTimesBeforeOfflineCivilNormalization() = runBlocking {
        val isoScheduleJson = scheduleJson
            .replace("\"startsAt\":\"08:00\"", "\"startsAt\":\"1970-01-01T08:00:00.000Z\"")
            .replace("\"endsAt\":\"09:00\"", "\"endsAt\":\"1970-01-01T09:00:00.000Z\"")
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(isoScheduleJson))
            val result = StudentDashboardRemoteRepository(api(server))
                .loadSchedule(StudentDashboardContext("school-synthetic"))

            assertTrue(result.isSuccess)
            assertEquals("1970-01-01T08:00:00.000Z", result.getOrThrow().single().startsAt)
            assertEquals("1970-01-01T09:00:00.000Z", result.getOrThrow().single().endsAt)
        }
    }

    @Test
    fun gradesUseStudentEndpointSchoolContextAndDocumentedPeriodFilters() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(gradesJson))
            val repository = StudentDashboardRemoteRepository(api(server))

            val result = repository.loadGrades(StudentDashboardContext("school-synthetic", "year-synthetic"), "period-synthetic")

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/student-portal/grades?academicYearId=year-synthetic&academicPeriodId=period-synthetic", request.path)
            assertEquals("school-synthetic", request.getHeader("X-School-Id"))
            assertTrue(result.isSuccess)
            assertEquals("Synthetic Mathematics", result.getOrThrow().items.single().subjectName)
            assertEquals("Synthetic 9A", result.getOrThrow().items.single().classroomName)
            assertEquals(null, result.getOrThrow().items.single().score)
            assertEquals("Synthetic pedagogical feedback for the mobile student.", result.getOrThrow().items.single().comment)
        }
    }

    @Test
    fun attendanceUsesEveryDocumentedFilterAndMapsAuthorizedNote() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(attendanceJson))
            val repository = StudentDashboardRemoteRepository(api(server))

            val result = repository.loadAttendance(
                StudentDashboardContext("school-synthetic", "year-synthetic"),
                StudentAttendanceFilters(
                    from = "2026-03-01T00:00:00Z",
                    to = "2026-03-31T23:59:59Z",
                    academicPeriodId = "period-synthetic",
                    subjectId = "subject-synthetic",
                    status = "ABSENT"
                )
            )

            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/v1/student-portal/attendance", request.requestUrl?.encodedPath)
            assertEquals("year-synthetic", request.requestUrl?.queryParameter("academicYearId"))
            assertEquals("2026-03-01T00:00:00Z", request.requestUrl?.queryParameter("from"))
            assertEquals("2026-03-31T23:59:59Z", request.requestUrl?.queryParameter("to"))
            assertEquals("period-synthetic", request.requestUrl?.queryParameter("academicPeriodId"))
            assertEquals("subject-synthetic", request.requestUrl?.queryParameter("subjectId"))
            assertEquals("ABSENT", request.requestUrl?.queryParameter("status"))
            assertEquals("school-synthetic", request.getHeader("X-School-Id"))
            assertTrue(result.isSuccess)
            assertEquals("ABSENT", result.getOrThrow().items.single().status)
            assertEquals("Synthetic Mathematics", result.getOrThrow().items.single().subjectName)
            assertEquals("Synthetic note", result.getOrThrow().items.single().note)
            assertEquals(1.0, result.getOrThrow().summary.absent, 0.0)
        }
    }

    @Test
    fun configuredApiDelegatesScheduleGradesAndAttendanceWithDocumentedFilters() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(scheduleJson))
            server.enqueue(MockResponse().setResponseCode(200).setBody(gradesJson))
            server.enqueue(MockResponse().setResponseCode(200).setBody(attendanceJson))
            val configured = ConfiguredStudentDashboardApi(
                server.url("api/v1/").toString(),
                Json { ignoreUnknownKeys = true },
                Provider { OkHttpClient() }
            )

            assertTrue(configured.schedule("school-synthetic", "year-synthetic").isSuccessful)
            assertEquals("/api/v1/student-portal/schedule?academicYearId=year-synthetic", server.takeRequest().path)

            assertTrue(configured.grades("school-synthetic", "year-synthetic", "period-synthetic").isSuccessful)
            assertEquals("/api/v1/student-portal/grades?academicYearId=year-synthetic&academicPeriodId=period-synthetic", server.takeRequest().path)

            assertTrue(configured.attendance(
                "school-synthetic", "year-synthetic", "2026-03-01T00:00:00Z", "2026-03-31T23:59:59Z",
                "period-synthetic", "subject-synthetic", "ABSENT"
            ).isSuccessful)
            val attendance = server.takeRequest()
            assertEquals("/api/v1/student-portal/attendance", attendance.requestUrl?.encodedPath)
            assertEquals("2026-03-01T00:00:00Z", attendance.requestUrl?.queryParameter("from"))
            assertEquals("2026-03-31T23:59:59Z", attendance.requestUrl?.queryParameter("to"))
            assertEquals("period-synthetic", attendance.requestUrl?.queryParameter("academicPeriodId"))
            assertEquals("subject-synthetic", attendance.requestUrl?.queryParameter("subjectId"))
            assertEquals("ABSENT", attendance.requestUrl?.queryParameter("status"))
        }
    }

    @Test
    fun taskSubmissionDecodesOnlyDashboardStateAndTimestamp() {
        val json = Json { ignoreUnknownKeys = true }
        val decoded = json.decodeFromString<ApiStudentTaskSubmissionDto>(
            """{"status":"SUBMITTED","submittedAt":"2026-12-01T00:00:00Z"}"""
        )

        assertEquals("SUBMITTED", decoded.status)
        assertEquals("2026-12-01T00:00:00Z", decoded.submittedAt)
        assertEquals(
            """{"submittedAt":"2026-12-01T00:00:00Z","status":"SUBMITTED"}""",
            json.encodeToString(decoded)
        )
    }

    private fun api(server: MockWebServer): StudentDashboardApi {
        val json = Json { ignoreUnknownKeys = true }
        return Retrofit.Builder()
            .baseUrl(server.url("api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(StudentDashboardApi::class.java)
    }

    private companion object {
        const val emptyDashboardJson = """{
            "student":{"firstName":"Ana","lastName":"Demo","isActive":true,"school":{"name":"Institución Demo"}},
            "enrollments":[],"subjects":[],"schedule":[],"tasks":[],"events":[],"grades":[],"summary":[]
        }"""
        const val subjectDetailJson = """{
            "id":"assignment-synthetic",
            "subject":{"id":"subject-synthetic","name":"Synthetic Mathematics","code":"MAT"},
            "classroom":{"id":"class-synthetic","name":"Synthetic 9A","gradeLevel":"9"},
            "academicYear":{"id":"year-synthetic","name":"Synthetic 2026","startsOn":"2026-01-01","endsOn":"2026-12-31","isCurrent":true},
            "teacher":{"firstName":"Synthetic","lastName":"Teacher"},
            "scheduleEntries":[{"id":"schedule-synthetic","dayOfWeek":1,"startsAt":"08:00","endsAt":"09:00","room":"Room 9A"}],
            "tasks":[{"id":"task-synthetic","title":"Synthetic workbook","dueAt":null,"maxScore":"5.0","status":"PUBLISHED"}]
        }"""
        const val subjectsJson = """[{
            "id":"subject-synthetic","name":"Synthetic Mathematics","code":"MAT","assignmentId":"assignment-synthetic",
            "classroom":{"id":"class-synthetic","name":"Synthetic 9A","gradeLevel":"9","teachingAssignments":[]},
            "classroomId":"class-synthetic",
            "teacher":{"firstName":"Synthetic","lastName":"Teacher"},
            "academicYear":{"id":"year-synthetic","name":"Synthetic 2026","startsOn":"2026-01-01","endsOn":"2026-12-31","isCurrent":true}
        }]"""
        const val scheduleJson = """[{
            "id":"schedule-synthetic","dayOfWeek":1,"startsAt":"08:00","endsAt":"09:00","room":"Synthetic Room 9A",
            "classroom":{"id":"class-synthetic","name":"Synthetic 9A"},
            "teachingAssignment":{"id":"assignment-synthetic","subject":{"id":"subject-synthetic","name":"Synthetic Mathematics"},
                "teacher":{"user":{"firstName":"Synthetic","lastName":"Teacher"}}}
        }]"""
        const val gradesJson = """{
            "enrollment":{"id":"enrollment-synthetic","academicYear":{"id":"year-synthetic","name":"Synthetic 2026"},"classroom":{"id":"class-synthetic","name":"Synthetic 9A","gradeLevel":"9"}},
            "academicYear":{"id":"year-synthetic","name":"Synthetic 2026"},
            "periods":[{"id":"period-synthetic","name":"Synthetic P1","startsOn":"2026-01-01T00:00:00Z","endsOn":"2026-04-30T23:59:59Z","isClosed":false}],
            "items":[{"id":"grade-synthetic","score":null,"comment":"Synthetic pedagogical feedback for the mobile student.","enrollment":{"id":"enrollment-synthetic","academicYear":{"id":"year-synthetic","name":"Synthetic 2026"},"classroom":{"id":"class-synthetic","name":"Synthetic 9A"}},"assessment":{"id":"assessment-synthetic","name":"Synthetic exam","createdAt":"2026-03-01T12:00:00Z","weight":"20","maxScore":"5.0","academicPeriod":{"id":"period-synthetic","name":"Synthetic P1"},"teachingAssignment":{"id":"assignment-synthetic","subject":{"id":"subject-synthetic","name":"Synthetic Mathematics","code":"MAT"},"classroom":{"id":"class-synthetic","name":"Synthetic 9A"},"teacher":{"user":{"firstName":"Synthetic","lastName":"Teacher"}}}}}],
            "summary":[]
        }"""
        const val attendanceJson = """{
            "enrollment":{"id":"enrollment-synthetic","academicYear":{"id":"year-synthetic","name":"Synthetic 2026"},"classroom":{"id":"class-synthetic","name":"Synthetic 9A","gradeLevel":"9"}},
            "academicYear":{"id":"year-synthetic","name":"Synthetic 2026"},
            "periods":[{"id":"period-synthetic","name":"Synthetic P1","startsOn":"2026-01-01T00:00:00Z","endsOn":"2026-04-30T23:59:59Z","isClosed":false}],
            "items":[{"id":"attendance-synthetic","attendanceDate":"2026-03-02T08:00:00Z","status":"ABSENT","note":"Synthetic note","teachingAssignment":{"id":"assignment-synthetic","subject":{"id":"subject-synthetic","name":"Synthetic Mathematics","code":"MAT"},"teacher":{"user":{"firstName":"Synthetic","lastName":"Teacher"}}}}],
            "summary":{"total":1,"present":0,"absent":1,"late":0,"justified":0,"attendancePercentage":0}
        }"""
    }
}
