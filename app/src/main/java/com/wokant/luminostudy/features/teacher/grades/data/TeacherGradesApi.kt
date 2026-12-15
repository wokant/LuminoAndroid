package com.wokant.luminostudy.features.teacher.grades.data

import com.wokant.luminostudy.features.teacher.grades.domain.TeacherGradebook
import com.wokant.luminostudy.features.teacher.grades.domain.TeacherGradeReceipt
import com.wokant.luminostudy.features.teacher.grades.domain.TeacherGradesRepository
import com.wokant.luminostudy.features.teacher.grades.domain.TeacherGradeWrite
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*
import javax.inject.Provider

@Serializable data class GradeAssignmentDto(val id: String)
@Serializable data class GradePeriodDto(val id: String, val name: String, val isClosed: Boolean)
@Serializable data class GradeScaleDto(val minimum: String, val maximum: String)
@Serializable data class GradeAssessmentDto(val id: String, val name: String, val academicPeriodId: String, val maxScore: String, val gradingScale: GradeScaleDto)
@Serializable data class GradeNameDto(val firstName: String, val lastName: String)
@Serializable data class GradeDto(val assessmentId: String, val score: String, val comment: String? = null, val updatedAt: String)
@Serializable data class GradeStudentDto(val enrollmentId: String, val student: GradeNameDto, val grades: List<GradeDto>)
@Serializable data class GradebookDto(val assignment: GradeAssignmentDto, val periods: List<GradePeriodDto>, val assessments: List<GradeAssessmentDto>, val students: List<GradeStudentDto>)
@Serializable data class GradeWriteDto(val assessmentId: String, val enrollmentId: String, val score: String, val comment: String? = null, val reason: String? = null, val expectedUpdatedAt: String?)
@Serializable data class GradeReceiptDto(val assessmentId: String, val enrollmentId: String, val score: String, val updatedAt: String)

interface TeacherGradesApi {
    @GET("teacher-portal/mobile/gradebook")
    suspend fun load(@Header("X-School-Id") schoolId: String, @Query("teachingAssignmentId") assignmentId: String): Response<GradebookDto>
    @POST("teacher-portal/mobile/grades")
    suspend fun save(@Header("X-School-Id") schoolId: String, @Body write: GradeWriteDto): Response<GradeReceiptDto>
}

class ConfiguredTeacherGradesApi(private val baseUrl: String?, json: Json, private val client: Provider<OkHttpClient>) : TeacherGradesApi {
    private val format = Json(json) { explicitNulls = true }
    @Volatile private var delegate: TeacherGradesApi? = null
    private fun api(): TeacherGradesApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl)).client(client.get())
            .addConverterFactory(format.asConverterFactory("application/json".toMediaType())).build()
            .create(TeacherGradesApi::class.java).also { delegate = it }
    }
    override suspend fun load(schoolId: String, assignmentId: String) = api().load(schoolId, assignmentId)
    override suspend fun save(schoolId: String, write: GradeWriteDto) = api().save(schoolId, write)
}

class RemoteTeacherGradesRepository(private val api: TeacherGradesApi) : TeacherGradesRepository {
    private fun <T> Response<T>.bodyOrThrow(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }
    override suspend fun load(schoolId: String, assignmentId: String): TeacherGradebook {
        if (schoolId.isBlank() || !validId(assignmentId)) throw ApiFailure.InvalidResponse
        val dto = api.load(schoolId, assignmentId).bodyOrThrow()
        if (dto.assignment.id != assignmentId) throw ApiFailure.InvalidResponse
        return TeacherGradebook(dto.assignment.id,
            dto.periods.map { TeacherGradebook.Period(it.id, it.name, it.isClosed) },
            dto.assessments.map { TeacherGradebook.Assessment(it.id, it.name, it.academicPeriodId, it.maxScore, it.gradingScale.minimum, it.gradingScale.maximum) },
            dto.students.map { student -> TeacherGradebook.Student(student.enrollmentId, student.student.firstName, student.student.lastName,
                student.grades.map { TeacherGradebook.Grade(it.assessmentId, it.score, it.comment, it.updatedAt) }) })
    }
    override suspend fun save(schoolId: String, write: TeacherGradeWrite): TeacherGradeReceipt {
        if (schoolId.isBlank() || !validId(write.assessmentId) || !validId(write.enrollmentId)) throw ApiFailure.InvalidResponse
        val receipt = api.save(schoolId, GradeWriteDto(write.assessmentId, write.enrollmentId, write.score,
            write.comment, write.reason, write.expectedUpdatedAt)).bodyOrThrow()
        return TeacherGradeReceipt(receipt.assessmentId, receipt.enrollmentId, receipt.score, receipt.updatedAt)
    }
    private fun validId(id: String) = runCatching { java.util.UUID.fromString(id).toString().equals(id, true) }.getOrDefault(false)
}
