package com.wokant.luminostudy.features.teacher.tasks.data

import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTask
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTasksRepository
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
import java.util.UUID

@Serializable data class TaskNameDto(val name: String)
@Serializable data class TaskPeriodDto(val id: String, val name: String, val isClosed: Boolean)
@Serializable data class TaskScaleDto(val id: String, val name: String, val minimum: String, val maximum: String)
@Serializable data class TaskAssignmentDto(val id: String, val subject: TaskNameDto, val classroom: TaskNameDto)
@Serializable data class TaskCountDto(val submissions: Int)
@Serializable data class TeacherTaskDto(
    val id: String, val title: String, val description: String? = null, val dueAt: String? = null,
    val maxScore: String, val status: String, val updatedAt: String,
    val academicPeriod: TaskPeriodDto, val gradingScale: TaskScaleDto,
    val teachingAssignment: TaskAssignmentDto, val _count: TaskCountDto,
)

@Serializable data class TaskOptionsDto(val periods: List<TaskPeriodDto>, val scales: List<TaskScaleDto>)
@Serializable data class TaskCreateDto(val requestId: String, val teachingAssignmentId: String, val academicPeriodId: String,
    val gradingScaleId: String, val title: String, val description: String?, val dueAt: String?, val maxScore: String)
@Serializable data class TaskUpdateDto(val expectedUpdatedAt: String, val title: String, val description: String,
    val dueAt: String?, val maxScore: String, val status: String?)

@Serializable data class SubmissionGradeDto(val score: String, val feedback: String? = null, val updatedAt: String)
@Serializable data class TaskSubmissionDto(val id: String, val enrollmentId: String, val studentName: String,
    val content: String? = null, val submittedAt: String, val status: String, val grade: SubmissionGradeDto? = null)

@Serializable data class TaskGradeWriteDto(val enrollmentId: String, val submissionId: String,
    val expectedGradeUpdatedAt: String?, val score: String, val feedback: String?)
@Serializable data class TaskGradeReceiptDto(val id: String, val score: String, val feedback: String? = null, val updatedAt: String)

interface TeacherTasksApi {
    @POST("teacher-portal/mobile/tasks/{id}/grades")
    suspend fun grade(@Header("X-School-Id") schoolId: String, @Path("id") taskId: String,
                      @Body input: TaskGradeWriteDto): Response<TaskGradeReceiptDto>
    @GET("teacher-portal/mobile/tasks/{id}/submissions")
    suspend fun submissions(@Header("X-School-Id") schoolId: String, @Path("id") taskId: String): Response<List<TaskSubmissionDto>>
    @GET("teacher-portal/mobile/tasks/context")
    suspend fun options(@Header("X-School-Id") schoolId: String, @Query("teachingAssignmentId") assignmentId: String): Response<TaskOptionsDto>
    @POST("teacher-portal/mobile/tasks")
    suspend fun create(@Header("X-School-Id") schoolId: String, @Body input: TaskCreateDto): Response<TeacherTaskDto>
    @PATCH("teacher-portal/mobile/tasks/{id}")
    suspend fun update(@Header("X-School-Id") schoolId: String, @Path("id") taskId: String, @Body input: TaskUpdateDto): Response<TeacherTaskDto>
    @GET("teacher-portal/mobile/tasks")
    suspend fun list(@Header("X-School-Id") schoolId: String, @Query("teachingAssignmentId") assignmentId: String): Response<List<TeacherTaskDto>>
    @GET("teacher-portal/mobile/tasks/{id}")
    suspend fun detail(@Header("X-School-Id") schoolId: String, @Path("id") taskId: String): Response<TeacherTaskDto>
}

class ConfiguredTeacherTasksApi(private val baseUrl: String?, private val json: Json, private val client: Provider<OkHttpClient>) : TeacherTasksApi {
    @Volatile private var delegate: TeacherTasksApi? = null
    private fun api(): TeacherTasksApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl)).client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build()
            .create(TeacherTasksApi::class.java).also { delegate = it }
    }
    override suspend fun grade(schoolId: String, taskId: String, input: TaskGradeWriteDto) = api().grade(schoolId, taskId, input)
    override suspend fun submissions(schoolId: String, taskId: String) = api().submissions(schoolId, taskId)
    override suspend fun options(schoolId: String, assignmentId: String) = api().options(schoolId, assignmentId)
    override suspend fun create(schoolId: String, input: TaskCreateDto) = api().create(schoolId, input)
    override suspend fun update(schoolId: String, taskId: String, input: TaskUpdateDto) = api().update(schoolId, taskId, input)
    override suspend fun list(schoolId: String, assignmentId: String) = api().list(schoolId, assignmentId)
    override suspend fun detail(schoolId: String, taskId: String) = api().detail(schoolId, taskId)
}

class RemoteTeacherTasksRepository(private val api: TeacherTasksApi) : TeacherTasksRepository {
    private fun validId(id: String) = runCatching { UUID.fromString(id).toString().equals(id, true) }.getOrDefault(false)
    private fun <T> Response<T>.bodyOrThrow(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }
    private fun TeacherTaskDto.domain() = TeacherTask(id, title, description, dueAt, maxScore, status, updatedAt,
        academicPeriod.name, teachingAssignment.subject.name, teachingAssignment.classroom.name, _count.submissions,
        academicPeriod.id, gradingScale.id, academicPeriod.isClosed, teachingAssignment.id, gradingScale.minimum, gradingScale.maximum)
    override suspend fun grade(schoolId: String, taskId: String, input: TeacherTaskGradeWrite): TeacherTaskGradeReceipt {
        if (schoolId.isBlank() || !validId(taskId) || !validId(input.enrollmentId) || !validId(input.submissionId))
            throw ApiFailure.InvalidResponse
        // The API requires an explicit null when no grade was observed.
        val receipt = api.grade(schoolId, taskId, TaskGradeWriteDto(input.enrollmentId, input.submissionId,
            input.expectedGradeUpdatedAt, input.score, input.feedback)).bodyOrThrow()
        return TeacherTaskGradeReceipt(receipt.id, receipt.score, receipt.feedback, receipt.updatedAt)
    }
    override suspend fun submissions(schoolId: String, assignmentId: String, taskId: String): List<TeacherTaskSubmission> {
        // Verify the selected assignment before requesting student content.
        detail(schoolId, assignmentId, taskId)
        return api.submissions(schoolId, taskId).bodyOrThrow().map { row ->
            TeacherTaskSubmission(row.id, row.enrollmentId, row.studentName, row.content, row.submittedAt, row.status,
                row.grade?.let { TeacherTaskSubmission.Grade(it.score, it.feedback, it.updatedAt) })
        }
    }
    override suspend fun options(schoolId: String, assignmentId: String): TeacherTaskOptions {
        if (schoolId.isBlank() || !validId(assignmentId)) throw ApiFailure.InvalidResponse
        val dto = api.options(schoolId, assignmentId).bodyOrThrow()
        return TeacherTaskOptions(dto.periods.map { TeacherTaskOptions.Period(it.id, it.name, it.isClosed) },
            dto.scales.map { TeacherTaskOptions.Scale(it.id, it.name, it.minimum, it.maximum) })
    }
    override suspend fun create(schoolId: String, input: TeacherTaskCreate): TeacherTask {
        if (schoolId.isBlank() || !validId(input.requestId) || !validId(input.teachingAssignmentId)) throw ApiFailure.InvalidResponse
        val row = api.create(schoolId, TaskCreateDto(input.requestId, input.teachingAssignmentId, input.academicPeriodId,
            input.gradingScaleId, input.title, input.description, input.dueAt, input.maxScore)).bodyOrThrow()
        if (row.id != input.requestId || row.teachingAssignment.id != input.teachingAssignmentId) throw ApiFailure.InvalidResponse
        return row.domain()
    }
    override suspend fun update(schoolId: String, taskId: String, input: TeacherTaskUpdate): TeacherTask {
        if (schoolId.isBlank() || !validId(taskId)) throw ApiFailure.InvalidResponse
        val row = api.update(schoolId, taskId, TaskUpdateDto(input.expectedUpdatedAt, input.title, input.description,
            input.dueAt, input.maxScore, input.status)).bodyOrThrow()
        if (row.id != taskId) throw ApiFailure.InvalidResponse
        return row.domain()
    }
    override suspend fun list(schoolId: String, assignmentId: String): List<TeacherTask> {
        if (schoolId.isBlank() || !validId(assignmentId)) throw ApiFailure.InvalidResponse
        val rows = api.list(schoolId, assignmentId).bodyOrThrow()
        if (rows.any { it.teachingAssignment.id != assignmentId }) throw ApiFailure.InvalidResponse
        return rows.map { it.domain() }
    }
    override suspend fun detail(schoolId: String, assignmentId: String, taskId: String): TeacherTask {
        if (schoolId.isBlank() || !validId(assignmentId) || !validId(taskId)) throw ApiFailure.InvalidResponse
        val row = api.detail(schoolId, taskId).bodyOrThrow()
        if (row.id != taskId || row.teachingAssignment.id != assignmentId) throw ApiFailure.InvalidResponse
        return row.domain()
    }
}
