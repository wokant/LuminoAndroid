package com.wokant.luminostudy.features.student.tasks.data

import com.wokant.luminostudy.features.student.tasks.domain.*
import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Path
import java.util.UUID
import javax.inject.Provider

@Serializable data class StudentTaskYearDto(val id: String, val name: String, val isCurrent: Boolean)
@Serializable data class StudentTaskSummaryDto(val id: String, val title: String, val dueAt: String? = null,
    val subjectName: String, val status: String)

@Serializable data class StudentTaskDetailDto(val id: String, val title: String, val description: String? = null,
    val dueAt: String? = null, val subjectName: String, val status: String, val periodClosed: Boolean)

@Serializable data class StudentTaskSubmissionInput(val content: String)
@Serializable data class StudentTaskSubmissionReceiptDto(val id: String, val status: String)

@Serializable data class StudentTaskResultDto(val id: String, val status: String, val submission: Submission?) {
    @Serializable data class Submission(val content: String?, val submittedAt: String, val grade: Grade?)
    @Serializable data class Grade(val score: String, val feedback: String?)
}

interface StudentTasksApi {
    @GET("student-portal/mobile/task-details/{id}/result")
    suspend fun result(@Header("X-School-Id") schoolId: String, @Path("id") taskId: String,
        @Query("academicYearId") yearId: String): Response<StudentTaskResultDto>
    @POST("student-portal/mobile/task-details/{id}/submissions")
    suspend fun submit(@Header("X-School-Id") schoolId: String, @Path("id") taskId: String,
        @Query("academicYearId") yearId: String, @Body input: StudentTaskSubmissionInput): Response<StudentTaskSubmissionReceiptDto>
    @GET("student-portal/mobile/task-details/{id}")
    suspend fun detail(@Header("X-School-Id") schoolId: String, @Path("id") taskId: String,
        @Query("academicYearId") yearId: String): Response<StudentTaskDetailDto>
    @GET("student-portal/mobile/task-years")
    suspend fun years(@Header("X-School-Id") schoolId: String): Response<List<StudentTaskYearDto>>
    @GET("student-portal/mobile/tasks")
    suspend fun list(@Header("X-School-Id") schoolId: String, @Query("academicYearId") yearId: String): Response<List<StudentTaskSummaryDto>>
}

class ConfiguredStudentTasksApi(private val baseUrl: String?, private val json: Json,
    private val client: Provider<OkHttpClient>) : StudentTasksApi {
    @Volatile private var delegate: StudentTasksApi? = null
    private fun api(): StudentTasksApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl)).client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build()
            .create(StudentTasksApi::class.java).also { delegate = it }
    }
    override suspend fun result(schoolId: String, taskId: String, yearId: String) = api().result(schoolId, taskId, yearId)
    override suspend fun submit(schoolId: String, taskId: String, yearId: String, input: StudentTaskSubmissionInput) =
        api().submit(schoolId, taskId, yearId, input)
    override suspend fun detail(schoolId: String, taskId: String, yearId: String) = api().detail(schoolId, taskId, yearId)
    override suspend fun years(schoolId: String) = api().years(schoolId)
    override suspend fun list(schoolId: String, yearId: String) = api().list(schoolId, yearId)
}

class RemoteStudentTasksRepository(private val api: StudentTasksApi) : StudentTasksRepository {
    private fun validId(id: String) = runCatching { UUID.fromString(id).toString().equals(id, true) }.getOrDefault(false)
    private fun <T> Response<T>.bodyOrThrow(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }
    override suspend fun result(schoolId: String, yearId: String, taskId: String): StudentTaskResult {
        if (schoolId.isBlank() || !validId(yearId) || !validId(taskId)) throw ApiFailure.InvalidResponse
        val row = api.result(schoolId, taskId, yearId).bodyOrThrow()
        if (!row.id.equals(taskId, ignoreCase = true)) throw ApiFailure.InvalidResponse
        return StudentTaskResult(row.id, row.status, row.submission?.let { submission ->
            StudentTaskResult.Submission(submission.content, submission.submittedAt,
                submission.grade?.let { StudentTaskResult.Grade(it.score, it.feedback) })
        })
    }
    override suspend fun submit(schoolId: String, yearId: String, taskId: String, content: String): StudentTaskSubmissionReceipt {
        if (schoolId.isBlank() || !validId(yearId) || !validId(taskId) || content.isBlank() || content.length > 10000)
            throw ApiFailure.InvalidResponse
        val receipt = api.submit(schoolId, taskId, yearId, StudentTaskSubmissionInput(content)).bodyOrThrow()
        if (!receipt.id.equals(taskId, ignoreCase = true) || receipt.status != "SUBMITTED") throw ApiFailure.InvalidResponse
        return StudentTaskSubmissionReceipt(receipt.id, receipt.status)
    }
    override suspend fun detail(schoolId: String, yearId: String, taskId: String): StudentTaskDetail {
        if (schoolId.isBlank() || !validId(yearId) || !validId(taskId)) throw ApiFailure.InvalidResponse
        val row = api.detail(schoolId, taskId, yearId).bodyOrThrow()
        if (!row.id.equals(taskId, ignoreCase = true)) throw ApiFailure.InvalidResponse
        return StudentTaskDetail(row.id, row.title, row.description, row.dueAt, row.subjectName, row.status, row.periodClosed)
    }
    override suspend fun years(schoolId: String): List<StudentTaskYear> {
        if (schoolId.isBlank()) throw ApiFailure.InvalidResponse
        return api.years(schoolId).bodyOrThrow()
            .filter { validId(it.id) }.distinctBy { it.id }.map { StudentTaskYear(it.id, it.name, it.isCurrent) }
    }
    override suspend fun list(schoolId: String, yearId: String): List<StudentTaskSummary> {
        if (schoolId.isBlank() || !validId(yearId)) throw ApiFailure.InvalidResponse
        return api.list(schoolId, yearId).bodyOrThrow().map {
            StudentTaskSummary(it.id, it.title, it.dueAt, it.subjectName, it.status)
        }
    }
}
