package com.wokant.luminostudy.features.guardian.dashboard

import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianDashboardAcademicYearDto
import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianDashboardClassroomDto
import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianDashboardEnrollmentDto
import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianDashboardPeriodSummaryDto
import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianDashboardStudentDto
import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianMobileDashboardApi
import com.wokant.luminostudy.features.guardian.dashboard.data.GuardianMobileDashboardDto
import com.wokant.luminostudy.features.guardian.dashboard.data.RemoteGuardianDashboardRepository
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import retrofit2.Response

class RemoteGuardianDashboardRepositoryTest {
    @Test
    fun requestsOnlySelectedStudentAndMapsMinimalProjection() = runBlocking {
        val api = FakeGuardianMobileDashboardApi(Response.success(dashboard("child-a")))
        val result = RemoteGuardianDashboardRepository(api).load("school-a", "child-a")

        assertEquals("school-a", api.requestedSchoolId)
        assertEquals("child-a", api.requestedStudentId)
        assertEquals("child-a", result.student.studentId)
        assertEquals("Synthetic Child", result.student.displayName)
        assertEquals("9A", result.enrollment?.classroom?.name)
        assertEquals("4.5", result.summary.single().weightedAverage)
    }

    @Test
    fun rejectsMismatchedSelectedStudent() {
        val api = FakeGuardianMobileDashboardApi(Response.success(dashboard("other-child")))
        assertThrows(ApiFailure.InvalidResponse::class.java) {
            runBlocking { RemoteGuardianDashboardRepository(api).load("school-a", "child-a") }
        }
    }

    @Test
    fun revokedChildRemainsDenied() {
        val api = FakeGuardianMobileDashboardApi(Response.error(403, okhttp3.ResponseBody.create(null, "{}")))
        assertThrows(ApiFailure.Http::class.java) {
            runBlocking { RemoteGuardianDashboardRepository(api).load("school-a", "revoked-child") }
        }
    }

    private fun dashboard(studentId: String) = GuardianMobileDashboardDto(
        student = GuardianDashboardStudentDto(studentId, "Synthetic", "Child"),
        enrollment = GuardianDashboardEnrollmentDto(
            GuardianDashboardAcademicYearDto("year", "2026", true),
            GuardianDashboardClassroomDto("9A", "Noveno"),
        ),
        summary = listOf(GuardianDashboardPeriodSummaryDto("period", "Term 1", "4.5")),
    )

    private class FakeGuardianMobileDashboardApi(private val response: Response<GuardianMobileDashboardDto>) : GuardianMobileDashboardApi {
        var requestedSchoolId: String? = null
        var requestedStudentId: String? = null
        override suspend fun dashboard(schoolId: String, studentId: String): Response<GuardianMobileDashboardDto> {
            requestedSchoolId = schoolId
            requestedStudentId = studentId
            return response
        }
    }
}
