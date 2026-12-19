package com.wokant.luminostudy.features.teacher.contextselection.data

import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherAssignment
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherContextRepository
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherReference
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
import javax.inject.Provider

interface TeacherContextApi {
    @GET("teacher-portal/assignments")
    suspend fun assignments(@Header("X-School-Id") schoolId: String): Response<List<TeacherAssignmentDto>>
}

@Serializable
data class TeacherReferenceDto(val id: String, val name: String, val iconKey: String? = null, val colorKey: String? = null)

@Serializable
data class TeacherAssignmentDto(
    val id: String,
    val academicYear: TeacherReferenceDto,
    val classroom: TeacherReferenceDto,
    val subject: TeacherReferenceDto,
)

class ConfiguredTeacherContextApi(
    private val baseUrl: String?,
    private val json: Json,
    private val client: Provider<OkHttpClient>,
) : TeacherContextApi {
    @Volatile private var delegate: TeacherContextApi? = null

    override suspend fun assignments(schoolId: String) = api().assignments(schoolId)

    private fun api(): TeacherContextApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder()
            .baseUrl(ApiBaseUrl.requireConfigured(baseUrl))
            .client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(TeacherContextApi::class.java)
            .also { delegate = it }
    }
}

class RemoteTeacherContextRepository(private val api: TeacherContextApi) : TeacherContextRepository {
    override suspend fun load(schoolId: String): List<TeacherAssignment> {
        if (schoolId.isBlank()) throw ApiFailure.InvalidResponse
        val response = api.assignments(schoolId)
        if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
        val assignments = response.body() ?: throw ApiFailure.InvalidResponse
        if (assignments.map { it.id }.distinct().size != assignments.size ||
            assignments.any { assignment ->
                assignment.id.isBlank() || listOf(assignment.academicYear, assignment.classroom, assignment.subject)
                    .any { it.id.isBlank() || it.name.isBlank() }
            }
        ) throw ApiFailure.InvalidResponse
        return assignments.map {
            TeacherAssignment(it.id, it.academicYear.toDomain(), it.classroom.toDomain(), it.subject.toDomain())
        }
    }

    private fun TeacherReferenceDto.toDomain() = TeacherReference(id, name, iconKey, colorKey)
}
