package com.wokant.luminostudy.features.teacher.studentsschedule.data

import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherAcademicRepository
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherScheduleEntry
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherStudent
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
import retrofit2.http.Path
import retrofit2.http.Query
import javax.inject.Provider

@Serializable data class TeacherStudentDto(val id: String, val student: TeacherStudentNameDto)
@Serializable data class TeacherStudentNameDto(val firstName: String, val lastName: String)
@Serializable data class TeacherScheduleDto(
    val id: String, val dayOfWeek: Int, val startsAt: String, val endsAt: String, val room: String? = null,
    val teachingAssignment: TeacherAssignmentIdDto,
)
@Serializable data class TeacherAssignmentIdDto(val id: String, val subject: TeacherScheduleSubjectDto? = null)
@Serializable data class TeacherScheduleSubjectDto(val name: String, val iconKey: String? = null, val colorKey: String? = null)

interface TeacherAcademicApi {
    @GET("teacher-portal/mobile/assignments/{id}/students")
    suspend fun students(@Header("X-School-Id") schoolId: String, @Path("id") assignmentId: String): Response<List<TeacherStudentDto>>

    @GET("teacher-portal/schedule")
    suspend fun schedule(@Header("X-School-Id") schoolId: String, @Query("academicYearId") yearId: String): Response<List<TeacherScheduleDto>>
}

class ConfiguredTeacherAcademicApi(private val baseUrl: String?, private val json: Json, private val client: Provider<OkHttpClient>) : TeacherAcademicApi {
    @Volatile private var delegate: TeacherAcademicApi? = null
    private fun api(): TeacherAcademicApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl)).client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build()
            .create(TeacherAcademicApi::class.java).also { delegate = it }
    }
    override suspend fun students(schoolId: String, assignmentId: String) = api().students(schoolId, assignmentId)
    override suspend fun schedule(schoolId: String, yearId: String) = api().schedule(schoolId, yearId)
}

class RemoteTeacherAcademicRepository(private val api: TeacherAcademicApi) : TeacherAcademicRepository {
    private fun <T> Response<T>.requireBody(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }

    override suspend fun students(schoolId: String, assignmentId: String): List<TeacherStudent> {
        if (schoolId.isBlank() || !isUuid(assignmentId)) throw ApiFailure.InvalidResponse
        val rows = api.students(schoolId, assignmentId).requireBody()
        if (rows.map { it.id }.distinct().size != rows.size ||
            rows.any { it.id.isBlank() || it.student.firstName.isBlank() || it.student.lastName.isBlank() }) throw ApiFailure.InvalidResponse
        return rows.map { TeacherStudent(it.id, it.student.firstName, it.student.lastName) }
    }

    override suspend fun schedule(schoolId: String, assignmentId: String, yearId: String): List<TeacherScheduleEntry> {
        if (schoolId.isBlank() || !isUuid(assignmentId) || !isUuid(yearId)) throw ApiFailure.InvalidResponse
        val rows = api.schedule(schoolId, yearId).requireBody().filter { it.teachingAssignment.id == assignmentId }
        if (rows.map { it.id }.distinct().size != rows.size ||
            rows.any { it.id.isBlank() || it.dayOfWeek !in 1..7 || it.startsAt.isBlank() || it.endsAt.isBlank() }) throw ApiFailure.InvalidResponse
        return rows.map { TeacherScheduleEntry(it.id, it.dayOfWeek, it.startsAt, it.endsAt, it.room, it.teachingAssignment.subject?.iconKey, it.teachingAssignment.subject?.colorKey) }
    }

    private fun isUuid(value: String) = runCatching { java.util.UUID.fromString(value).toString().equals(value, ignoreCase = true) }.getOrDefault(false)
}
