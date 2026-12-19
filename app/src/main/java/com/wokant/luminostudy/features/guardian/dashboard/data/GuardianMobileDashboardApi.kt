package com.wokant.luminostudy.features.guardian.dashboard.data

import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardAcademicYear
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardClassroom
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardEnrollment
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardPeriodSummary
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardStudent
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardRepository
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianMobileDashboard
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import javax.inject.Provider

interface GuardianMobileDashboardApi {
    @GET("guardian-portal/mobile/dashboard")
    suspend fun dashboard(
        @Header("X-School-Id") schoolId: String,
        @Query("studentId") studentId: String,
    ): Response<GuardianMobileDashboardDto>
}

@Serializable
data class GuardianMobileDashboardDto(
    val student: GuardianDashboardStudentDto,
    val enrollment: GuardianDashboardEnrollmentDto? = null,
    val summary: List<GuardianDashboardPeriodSummaryDto> = emptyList(),
    val subjects: List<GuardianDashboardSubjectDto> = emptyList(),
    val news: List<GuardianDashboardNewsDto> = emptyList(),
)

@Serializable
data class GuardianDashboardSubjectDto(val assignmentId: String, val name: String, val subjectId: String, val code: String? = null)

@Serializable
data class GuardianDashboardNewsDto(val id: String, val title: String, val content: String, val publishedAt: String? = null)

@Serializable
data class GuardianDashboardStudentDto(val studentId: String, val firstName: String, val lastName: String)

@Serializable
data class GuardianDashboardEnrollmentDto(
    val academicYear: GuardianDashboardAcademicYearDto,
    val classroom: GuardianDashboardClassroomDto,
)

@Serializable
data class GuardianDashboardAcademicYearDto(val id: String, val name: String, val isCurrent: Boolean)

@Serializable
data class GuardianDashboardClassroomDto(val name: String, val gradeLevel: String? = null)

@Serializable
data class GuardianDashboardPeriodSummaryDto(val periodId: String, val period: String, val weightedAverage: String)

class ConfiguredGuardianMobileDashboardApi(
    private val baseUrl: String?,
    private val json: Json,
    private val client: Provider<OkHttpClient>,
) : GuardianMobileDashboardApi {
    @Volatile private var delegate: GuardianMobileDashboardApi? = null

    override suspend fun dashboard(schoolId: String, studentId: String): Response<GuardianMobileDashboardDto> =
        api().dashboard(schoolId, studentId)

    private fun api(): GuardianMobileDashboardApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder()
            .baseUrl(ApiBaseUrl.requireConfigured(baseUrl))
            .client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(GuardianMobileDashboardApi::class.java)
            .also { delegate = it }
    }
}

class RemoteGuardianDashboardRepository(private val api: GuardianMobileDashboardApi) : GuardianDashboardRepository {
    override suspend fun load(schoolId: String, studentId: String): GuardianMobileDashboard {
        if (schoolId.isBlank() || studentId.isBlank()) throw ApiFailure.InvalidResponse
        val response = api.dashboard(schoolId, studentId)
        if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
        val dto = response.body() ?: throw ApiFailure.InvalidResponse
        if (dto.student.studentId != studentId || dto.student.firstName.isBlank() || dto.student.lastName.isBlank() ||
            dto.summary.any { it.periodId.isBlank() || it.period.isBlank() }
        ) throw ApiFailure.InvalidResponse
        return GuardianMobileDashboard(
            subjects = dto.subjects.map { com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardSubject(it.assignmentId, it.name) },
            news = dto.news.map { com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardNews(it.id, it.title, it.content) },
            student = GuardianDashboardStudent(dto.student.studentId, dto.student.firstName, dto.student.lastName),
            enrollment = dto.enrollment?.let {
                GuardianDashboardEnrollment(
                    GuardianDashboardAcademicYear(it.academicYear.id, it.academicYear.name, it.academicYear.isCurrent),
                    GuardianDashboardClassroom(it.classroom.name, it.classroom.gradeLevel),
                )
            },
            summary = dto.summary.map { GuardianDashboardPeriodSummary(it.periodId, it.period, it.weightedAverage) },
        )
    }
}
