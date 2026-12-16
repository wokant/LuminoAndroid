package com.wokant.luminostudy.features.teacher.tasks.data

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

interface TeacherTasksApi {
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
        academicPeriod.name, teachingAssignment.subject.name, teachingAssignment.classroom.name, _count.submissions)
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
