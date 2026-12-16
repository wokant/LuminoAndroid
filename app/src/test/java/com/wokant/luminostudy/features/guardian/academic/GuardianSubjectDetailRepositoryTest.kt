package com.wokant.luminostudy.features.guardian.academic

import com.wokant.luminostudy.features.guardian.academic.data.GuardianAcademicApi
import com.wokant.luminostudy.features.guardian.academic.data.GuardianScheduleResponseDto
import com.wokant.luminostudy.features.guardian.academic.data.GuardianSubjectDetailResponseDto
import com.wokant.luminostudy.features.guardian.academic.data.GuardianSubjectsResponseDto
import com.wokant.luminostudy.features.guardian.academic.data.RemoteGuardianSubjectsRepository
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

class GuardianSubjectDetailRepositoryTest {
    @Test
    fun endpointAndRepositoryUseSelectedContextAndReturnOnlyTheDetailProjection() = runBlocking {
        val payload = GuardianSubjectDetailResponseDto(
            studentId = "child-a",
            academicYearId = "year-a",
            assignmentId = "assignment-a",
            subjectId = "subject-a",
            name = "Synthetic Mathematics",
            code = "MAT",
            schedule = emptyList(),
        )
        val api = RecordingApi(Response.success(payload))
        val repository = RemoteGuardianSubjectsRepository(api)
        val result = repository.loadDetail("school-a", "child-a", "assignment-a", "year-a")

        assertEquals("school-a/child-a/assignment-a/year-a", api.request)
        assertEquals("Synthetic Mathematics", result.name)
        assertEquals(emptyList<com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectSchedule>(), result.schedule)
        val method = GuardianAcademicApi::class.java.methods.single {
            it.name == "subjectDetail" && it.parameterTypes.lastOrNull()?.name == "kotlin.coroutines.Continuation"
        }
        assertEquals("guardian-portal/mobile/children/{studentId}/subjects/{assignmentId}", method.getAnnotation(GET::class.java)?.value)
        val query = method.parameterAnnotations[3].filterIsInstance<Query>().single()
        assertEquals("academicYearId", query.value)
        val studentIdPath = method.parameterAnnotations[1].filterIsInstance<Path>().single().value
        val assignmentIdPath = method.parameterAnnotations[2].filterIsInstance<Path>().single().value
        assertEquals(listOf("studentId", "assignmentId"), listOf(studentIdPath, assignmentIdPath))
    }

    @Test
    fun mismatchedResponseContextFailsClosed() = runBlocking {
        val api = RecordingApi(Response.success(GuardianSubjectDetailResponseDto(
            studentId = "other-child", academicYearId = "year-a", assignmentId = "assignment-a",
            subjectId = "subject-a", name = "Synthetic Mathematics",
        )))
        assertThrows(ApiFailure.InvalidResponse::class.java) {
            runBlocking { RemoteGuardianSubjectsRepository(api).loadDetail("school-a", "child-a", "assignment-a", "year-a") }
        }
        Unit
    }

    private class RecordingApi(
        private val detailResponse: Response<GuardianSubjectDetailResponseDto>,
    ) : GuardianAcademicApi {
        override suspend fun tasks(schoolId: String, studentId: String, academicYearId: String) = error("Not used")
        override suspend fun taskResult(schoolId: String, studentId: String, taskId: String, academicYearId: String) = error("Not used")
        override suspend fun news(schoolId: String, studentId: String, academicYearId: String) = error("Not used")
        override suspend fun events(schoolId: String, studentId: String, academicYearId: String) = error("Not used")
        override suspend fun grades(schoolId: String, studentId: String, academicYearId: String, periodId: String?) =
            error("Not used by subject detail test")
        override suspend fun attendance(schoolId: String, studentId: String, academicYearId: String, periodId: String?) =
            error("Not used by subject detail test")
        override suspend fun progress(schoolId: String, studentId: String, academicYearId: String) =
            error("Not used by subject detail test")

        var request: String? = null

        override suspend fun subjects(schoolId: String, studentId: String, academicYearId: String) =
            Response.success(GuardianSubjectsResponseDto(studentId, academicYearId))

        override suspend fun subjectDetail(schoolId: String, studentId: String, assignmentId: String, academicYearId: String): Response<GuardianSubjectDetailResponseDto> {
            request = "$schoolId/$studentId/$assignmentId/$academicYearId"
            return detailResponse
        }

        override suspend fun schedule(schoolId: String, studentId: String, academicYearId: String) =
            Response.success(GuardianScheduleResponseDto(studentId, academicYearId))
    }
}
