package com.wokant.luminostudy.features.guardian.academic

import com.wokant.luminostudy.features.guardian.content.data.RemoteGuardianContentRepository
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentData
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentFeature
import com.wokant.luminostudy.features.guardian.academic.data.ConfiguredGuardianAcademicApi
import com.wokant.luminostudy.features.guardian.academic.data.RemoteGuardianScheduleRepository
import com.wokant.luminostudy.features.guardian.academic.data.RemoteGuardianSubjectsRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.inject.Provider

class GuardianAcademicApiTest {
    @Test
    fun taskResultUsesSelectedChildAndMinimalGradeProjection() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                """{"id":"task-a","title":"Synthetic task","subjectName":"Math","status":"GRADED","maxScore":"5","submission":{"status":"GRADED","grade":{"score":"4","feedback":"Synthetic feedback","updatedAt":"2026-12-01T00:00:00Z"}}}""",
            ))
            val result = RemoteGuardianContentRepository(api(server)).loadTaskResult("school-a", "child-a", "year-a", "task-a")
            assertEquals("4", result.grade?.score)
            assertEquals("Synthetic feedback", result.grade?.feedback)
            val request = server.takeRequest()
            assertEquals("/api/v1/guardian-portal/mobile/children/child-a/task-details/task-a?academicYearId=year-a", request.path)
            assertEquals("school-a", request.getHeader("X-School-Id"))
        }
    }

    @Test
    fun taskResultRejectsMismatchedTaskAndForbiddenResponse() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                """{"id":"other-task","title":"Synthetic task","subjectName":"Math","maxScore":"5","submission":null}""",
            ))
            server.enqueue(MockResponse().setResponseCode(403))
            val repository = RemoteGuardianContentRepository(api(server))
            org.junit.Assert.assertThrows(com.wokant.luminostudy.network.ApiFailure.InvalidResponse::class.java) {
                runBlocking { repository.loadTaskResult("school-a", "child-a", "year-a", "task-a") }
            }
            org.junit.Assert.assertThrows(com.wokant.luminostudy.network.ApiFailure.Http::class.java) {
                runBlocking { repository.loadTaskResult("school-a", "child-a", "year-a", "task-a") }
            }
            Unit
        }
    }

    @Test
    fun tasksUseMinimizedChildScopedContract() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(200).setBody(
                """[{"id":"task-a","title":"Synthetic task","dueAt":null,"subjectName":"Math","status":"OVERDUE"}]""",
            ))
            val data = RemoteGuardianContentRepository(api(server)).load(GuardianContentFeature.TASKS, "school-a", "child-a", "year-a") as GuardianContentData.Tasks
            assertEquals("child-a", data.studentId)
            assertEquals("year-a", data.academicYearId)
            assertEquals("OVERDUE", data.items.single().studentStatus)
            val request = server.takeRequest()
            assertEquals("/api/v1/guardian-portal/mobile/children/child-a/task-details?academicYearId=year-a", request.path)
            assertEquals("school-a", request.getHeader("X-School-Id"))
        }
    }

    @Test
    fun subjectsUsesGuardianMobileRouteContextAndMinimalProjection() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"studentId":"child-a","academicYearId":"year-a","items":[{"assignmentId":"assignment-a","subjectId":"subject-a","name":"Matemáticas","code":"MAT"}]}""",
                ),
            )
            val repository = RemoteGuardianSubjectsRepository(api(server))

            val subjects = repository.load("school-a", "child-a", "year-a")

            assertEquals("assignment-a", subjects.single().assignmentId)
            assertEquals("subject-a", subjects.single().subjectId)
            assertEquals("Matemáticas", subjects.single().name)
            val request = server.takeRequest()
            assertEquals(
                "/api/v1/guardian-portal/mobile/children/child-a/subjects?academicYearId=year-a",
                request.path,
            )
            assertEquals("school-a", request.getHeader("X-School-Id"))
        }
    }

    @Test
    fun subjectDetailUsesYearScopedRouteAndMapsOnlyApprovedFields() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"studentId":"child-a","academicYearId":"year-a","assignmentId":"assignment-a","subjectId":"subject-a","name":"Matemáticas","code":null,"schedule":[{"dayOfWeek":1,"startsAt":"1970-01-01T08:00:00.000Z","endsAt":"1970-01-01T08:45:00.000Z","room":"Aula 9A"}]}""",
                ),
            )
            val repository = RemoteGuardianSubjectsRepository(api(server))

            val detail = repository.loadDetail("school-a", "child-a", "assignment-a", "year-a")

            assertEquals("assignment-a", detail.assignmentId)
            assertEquals("subject-a", detail.subjectId)
            assertNull(detail.code)
            assertEquals(1, detail.schedule.single().dayOfWeek)
            assertEquals("Aula 9A", detail.schedule.single().room)
            val request = server.takeRequest()
            assertEquals(
                "/api/v1/guardian-portal/mobile/children/child-a/subjects/assignment-a?academicYearId=year-a",
                request.path,
            )
            assertEquals("school-a", request.getHeader("X-School-Id"))
        }
    }

    @Test
    fun scheduleUsesGuardianMobileRouteAndMapsMinimalItems() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"studentId":"child-a","academicYearId":"year-a","items":[{"id":"entry-a","assignmentId":"assignment-a","dayOfWeek":1,"startsAt":"1970-01-01T08:00:00.000Z","endsAt":"1970-01-01T08:45:00.000Z","room":null,"subject":{"name":"Matemáticas"}}]}""",
                ),
            )
            val repository = RemoteGuardianScheduleRepository(api(server))

            val entries = repository.load("school-a", "child-a", "year-a")

            assertEquals("entry-a", entries.single().id)
            assertEquals("assignment-a", entries.single().assignmentId)
            assertEquals("Matemáticas", entries.single().subjectName)
            assertNull(entries.single().room)
            val request = server.takeRequest()
            assertEquals(
                "/api/v1/guardian-portal/mobile/children/child-a/schedule?academicYearId=year-a",
                request.path,
            )
            assertEquals("school-a", request.getHeader("X-School-Id"))
        }
    }

    private fun api(server: MockWebServer) = ConfiguredGuardianAcademicApi(
        baseUrl = server.url("/api/v1/").toString(),
        json = Json { ignoreUnknownKeys = true },
        client = Provider { OkHttpClient() },
    )
}
