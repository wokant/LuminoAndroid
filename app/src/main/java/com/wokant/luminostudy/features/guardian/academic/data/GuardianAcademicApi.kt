package com.wokant.luminostudy.features.guardian.academic.data

import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleEntry
import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleRepository
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubject
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetail
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetailRepository
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectSchedule
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectsRepository
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.ApiFailure
import javax.inject.Provider
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface GuardianAcademicApi {
    @GET("guardian-portal/mobile/children/{studentId}/task-details")
    suspend fun tasks(@Header("X-School-Id") schoolId: String, @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String): Response<List<GuardianTaskDto>>
    @GET("guardian-portal/mobile/children/{studentId}/task-details/{taskId}")
    suspend fun taskResult(@Header("X-School-Id") schoolId: String, @Path("studentId") studentId: String,
        @Path("taskId") taskId: String, @Query("academicYearId") academicYearId: String): Response<GuardianTaskResultDto>
    @GET("guardian-portal/mobile/children/{studentId}/news")
    suspend fun news(@Header("X-School-Id") schoolId: String, @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String): Response<GuardianContentDto<GuardianNewsDto>>
    @GET("guardian-portal/mobile/children/{studentId}/events")
    suspend fun events(@Header("X-School-Id") schoolId: String, @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String): Response<GuardianContentDto<GuardianEventDto>>

    @GET("guardian-portal/mobile/children/{studentId}/grades")
    suspend fun grades(@Header("X-School-Id") schoolId: String, @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String, @Query("academicPeriodId") periodId: String?): Response<GuardianGradesDto>

    @GET("guardian-portal/mobile/children/{studentId}/attendance")
    suspend fun attendance(@Header("X-School-Id") schoolId: String, @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String, @Query("academicPeriodId") periodId: String?): Response<GuardianAttendanceDto>

    @GET("guardian-portal/mobile/children/{studentId}/academic-progress")
    suspend fun progress(@Header("X-School-Id") schoolId: String, @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String): Response<GuardianProgressDto>

    @GET("guardian-portal/mobile/children/{studentId}/subjects")
    suspend fun subjects(
        @Header("X-School-Id") schoolId: String,
        @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String,
    ): Response<GuardianSubjectsResponseDto>

    @GET("guardian-portal/mobile/children/{studentId}/subjects/{assignmentId}")
    suspend fun subjectDetail(
        @Header("X-School-Id") schoolId: String,
        @Path("studentId") studentId: String,
        @Path("assignmentId") assignmentId: String,
        @Query("academicYearId") academicYearId: String,
    ): Response<GuardianSubjectDetailResponseDto>

    @GET("guardian-portal/mobile/children/{studentId}/schedule")
    suspend fun schedule(
        @Header("X-School-Id") schoolId: String,
        @Path("studentId") studentId: String,
        @Query("academicYearId") academicYearId: String,
    ): Response<GuardianScheduleResponseDto>
}

@Serializable
data class GuardianSubjectDto(
    val assignmentId: String,
    val subjectId: String,
    val name: String,
    val code: String? = null,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

@Serializable
data class GuardianSubjectsResponseDto(
    val studentId: String,
    val academicYearId: String,
    val items: List<GuardianSubjectDto> = emptyList(),
)

@Serializable
data class GuardianSubjectDetailScheduleDto(
    val dayOfWeek: Int,
    val startsAt: String,
    val endsAt: String,
    val room: String? = null,
)

@Serializable
data class GuardianSubjectDetailResponseDto(
    val studentId: String,
    val academicYearId: String,
    val assignmentId: String,
    val subjectId: String,
    val name: String,
    val code: String? = null,
    val schedule: List<GuardianSubjectDetailScheduleDto> = emptyList(),
    val iconKey: String? = null,
    val colorKey: String? = null,
)

@Serializable
data class GuardianScheduleItemDto(
    val id: String,
    val assignmentId: String,
    val dayOfWeek: Int,
    val startsAt: String,
    val endsAt: String,
    val room: String? = null,
    val subject: GuardianScheduleSubjectDto,
)

@Serializable
data class GuardianScheduleSubjectDto(val name: String, val iconKey: String? = null, val colorKey: String? = null)

@Serializable
data class GuardianScheduleResponseDto(
    val studentId: String,
    val academicYearId: String,
    val items: List<GuardianScheduleItemDto> = emptyList(),
)

class ConfiguredGuardianAcademicApi(
    private val baseUrl: String?,
    private val json: Json,
    private val client: Provider<OkHttpClient>,
) : GuardianAcademicApi {
    @Volatile private var delegate: GuardianAcademicApi? = null

    override suspend fun tasks(schoolId: String, studentId: String, academicYearId: String) = api().tasks(schoolId, studentId, academicYearId)
    override suspend fun taskResult(schoolId: String, studentId: String, taskId: String, academicYearId: String) =
        api().taskResult(schoolId, studentId, taskId, academicYearId)
    override suspend fun news(schoolId: String, studentId: String, academicYearId: String) = api().news(schoolId, studentId, academicYearId)
    override suspend fun events(schoolId: String, studentId: String, academicYearId: String) = api().events(schoolId, studentId, academicYearId)
    override suspend fun grades(schoolId: String, studentId: String, academicYearId: String, periodId: String?) =
        api().grades(schoolId, studentId, academicYearId, periodId)

    override suspend fun attendance(schoolId: String, studentId: String, academicYearId: String, periodId: String?) =
        api().attendance(schoolId, studentId, academicYearId, periodId)

    override suspend fun progress(schoolId: String, studentId: String, academicYearId: String) =
        api().progress(schoolId, studentId, academicYearId)

    override suspend fun subjects(schoolId: String, studentId: String, academicYearId: String) =
        api().subjects(schoolId, studentId, academicYearId)

    override suspend fun subjectDetail(schoolId: String, studentId: String, assignmentId: String, academicYearId: String) =
        api().subjectDetail(schoolId, studentId, assignmentId, academicYearId)

    override suspend fun schedule(schoolId: String, studentId: String, academicYearId: String) =
        api().schedule(schoolId, studentId, academicYearId)

    private fun api(): GuardianAcademicApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder()
            .baseUrl(ApiBaseUrl.requireConfigured(baseUrl))
            .client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(GuardianAcademicApi::class.java)
            .also { delegate = it }
    }
}

class RemoteGuardianSubjectsRepository(private val api: GuardianAcademicApi) : GuardianSubjectsRepository, GuardianSubjectDetailRepository {
    override suspend fun load(schoolId: String, studentId: String, academicYearId: String): List<GuardianSubject> {
        if (schoolId.isBlank() || studentId.isBlank() || academicYearId.isBlank()) throw ApiFailure.InvalidResponse
        val response = api.subjects(schoolId, studentId, academicYearId)
        if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
        val body = response.body() ?: throw ApiFailure.InvalidResponse
        if (body.studentId != studentId || body.academicYearId != academicYearId || body.items.any {
                it.assignmentId.isBlank() || it.subjectId.isBlank() || it.name.isBlank()
            }
        ) throw ApiFailure.InvalidResponse
        return body.items.map { GuardianSubject(it.assignmentId, it.subjectId, it.name, it.code, it.iconKey, it.colorKey) }
    }

    override suspend fun loadDetail(schoolId: String, studentId: String, assignmentId: String, academicYearId: String): GuardianSubjectDetail {
        if (schoolId.isBlank() || studentId.isBlank() || assignmentId.isBlank() || academicYearId.isBlank()) throw ApiFailure.InvalidResponse
        val response = api.subjectDetail(schoolId, studentId, assignmentId, academicYearId)
        if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
        val body = response.body() ?: throw ApiFailure.InvalidResponse
        if (body.studentId != studentId || body.academicYearId != academicYearId || body.assignmentId != assignmentId ||
            body.subjectId.isBlank() || body.name.isBlank() || body.schedule.any { it.startsAt.isBlank() || it.endsAt.isBlank() }
        ) throw ApiFailure.InvalidResponse
        return GuardianSubjectDetail(
            body.assignmentId, body.subjectId, body.name, body.code,
            body.schedule.map { GuardianSubjectSchedule(it.dayOfWeek, it.startsAt, it.endsAt, it.room) },
        )
    }
}

class RemoteGuardianScheduleRepository(private val api: GuardianAcademicApi) : GuardianScheduleRepository {
    override suspend fun load(schoolId: String, studentId: String, academicYearId: String): List<GuardianScheduleEntry> {
        if (schoolId.isBlank() || studentId.isBlank() || academicYearId.isBlank()) throw ApiFailure.InvalidResponse
        val response = api.schedule(schoolId, studentId, academicYearId)
        if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
        val body = response.body() ?: throw ApiFailure.InvalidResponse
        if (body.studentId != studentId || body.academicYearId != academicYearId || body.items.any {
                it.id.isBlank() || it.assignmentId.isBlank() || it.subject.name.isBlank() ||
                    it.startsAt.isBlank() || it.endsAt.isBlank()
            }
        ) throw ApiFailure.InvalidResponse
        return body.items.map {
            GuardianScheduleEntry(it.id, it.assignmentId, it.dayOfWeek, it.startsAt, it.endsAt, it.room, it.subject.name, it.subject.iconKey, it.subject.colorKey)
        }
    }
}

@Serializable data class GuardianPeriodDto(val id: String, val name: String)
@Serializable data class GuardianGradeDto(val id: String, val subjectName: String, val score: String? = null,
    val maxScore: String? = null, val weight: String? = null, val periodId: String)
@Serializable data class GuardianGradeSummaryDto(val periodId: String, val period: String, val weightedAverage: String)
@Serializable data class GuardianAttendanceItemDto(val id: String, val date: String, val status: String, val subjectName: String? = null)
@Serializable data class GuardianAttendanceSummaryDto(val status: String, val count: Int)
@Serializable data class GuardianTaskProgressDto(val total: Int, val pending: Int, val overdue: Int)
@Serializable data class GuardianGradesDto(val studentId: String, val academicYearId: String,
    val periods: List<GuardianPeriodDto>, val items: List<GuardianGradeDto>, val summary: List<GuardianGradeSummaryDto>)
@Serializable data class GuardianAttendanceDto(val studentId: String, val academicYearId: String,
    val periods: List<GuardianPeriodDto>, val items: List<GuardianAttendanceItemDto>, val summary: List<GuardianAttendanceSummaryDto>)
@Serializable data class GuardianProgressDto(val studentId: String, val academicYearId: String,
    val grades: List<GuardianGradeSummaryDto>, val attendance: List<GuardianAttendanceSummaryDto>, val tasks: GuardianTaskProgressDto)

@Serializable data class GuardianContentDto<T>(val studentId: String, val academicYearId: String, val items: List<T>)
@Serializable data class GuardianTaskDto(val id: String, val title: String, val dueAt: String? = null, val subjectName: String, val status: String)
@Serializable data class GuardianTaskResultDto(val id: String, val title: String, val subjectName: String, val maxScore: String,
    val submission: GuardianTaskSubmissionDto? = null)
@Serializable data class GuardianTaskSubmissionDto(val grade: GuardianTaskGradeDto? = null)
@Serializable data class GuardianTaskGradeDto(val score: String, val feedback: String? = null)
@Serializable data class GuardianNewsDto(val id: String, val title: String, val content: String, val publishedAt: String? = null)
@Serializable data class GuardianEventDto(val id: String, val title: String, val description: String? = null, val startsAt: String, val endsAt: String, val location: String? = null)
