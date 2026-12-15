package com.wokant.luminostudy.features.teacher.attendance.data

import com.wokant.luminostudy.features.teacher.attendance.domain.*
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

@Serializable data class AttendanceAssignmentDto(val id: String)
@Serializable data class AttendanceNameDto(val firstName: String, val lastName: String)
@Serializable data class AttendanceRecordDto(val status: TeacherAttendanceStatus, val note: String? = null, val updatedAt: String)
@Serializable data class AttendanceStudentDto(val enrollmentId: String, val student: AttendanceNameDto, val record: AttendanceRecordDto?)
@Serializable data class AttendanceBookDto(val assignment: AttendanceAssignmentDto, val date: String, val writable: Boolean, val students: List<AttendanceStudentDto>)
@Serializable data class AttendanceWriteDto(val teachingAssignmentId: String, val date: String, val records: List<AttendanceWriteRecordDto>)
@Serializable data class AttendanceWriteRecordDto(val enrollmentId: String, val status: TeacherAttendanceStatus, val note: String? = null, val expectedUpdatedAt: String?)
@Serializable data class AttendanceReceiptDto(val enrollmentId: String, val status: TeacherAttendanceStatus, val note: String? = null, val updatedAt: String)

interface TeacherAttendanceApi {
    @GET("teacher-portal/attendance/mobile")
    suspend fun load(@Header("X-School-Id") schoolId: String, @Query("teachingAssignmentId") assignmentId: String,
                     @Query("date") date: String): Response<AttendanceBookDto>
    @POST("teacher-portal/attendance/mobile")
    suspend fun save(@Header("X-School-Id") schoolId: String, @Body write: AttendanceWriteDto): Response<List<AttendanceReceiptDto>>
}

class ConfiguredTeacherAttendanceApi(private val baseUrl: String?, json: Json, private val client: Provider<OkHttpClient>) : TeacherAttendanceApi {
    private val format = Json(json) { explicitNulls = true }
    @Volatile private var delegate: TeacherAttendanceApi? = null
    private fun api(): TeacherAttendanceApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl)).client(client.get())
            .addConverterFactory(format.asConverterFactory("application/json".toMediaType())).build()
            .create(TeacherAttendanceApi::class.java).also { delegate = it }
    }
    override suspend fun load(schoolId: String, assignmentId: String, date: String) = api().load(schoolId, assignmentId, date)
    override suspend fun save(schoolId: String, write: AttendanceWriteDto) = api().save(schoolId, write)
}

class RemoteTeacherAttendanceRepository(private val api: TeacherAttendanceApi) : TeacherAttendanceRepository {
    private fun <T> Response<T>.bodyOrThrow(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }
    override suspend fun load(schoolId: String, assignmentId: String, date: String): TeacherAttendanceBook {
        if (schoolId.isBlank() || !validId(assignmentId)) throw ApiFailure.InvalidResponse
        val dto = api.load(schoolId, assignmentId, date).bodyOrThrow()
        if (dto.assignment.id != assignmentId || dto.date != date ||
            dto.students.map { it.enrollmentId }.distinct().size != dto.students.size) throw ApiFailure.InvalidResponse
        return TeacherAttendanceBook(dto.assignment.id, dto.date, dto.writable, dto.students.map {
            TeacherAttendanceBook.Student(it.enrollmentId, it.student.firstName, it.student.lastName,
                it.record?.let { record -> TeacherAttendanceBook.Record(record.status, record.note, record.updatedAt) })
        })
    }
    override suspend fun save(schoolId: String, write: TeacherAttendanceWrite): List<TeacherAttendanceReceipt> {
        if (schoolId.isBlank() || !validId(write.teachingAssignmentId) || write.records.any { !validId(it.enrollmentId) })
            throw ApiFailure.InvalidResponse
        val dto = AttendanceWriteDto(write.teachingAssignmentId, write.date, write.records.map {
            AttendanceWriteRecordDto(it.enrollmentId, it.status, it.note, it.expectedUpdatedAt)
        })
        return api.save(schoolId, dto).bodyOrThrow().map { TeacherAttendanceReceipt(it.enrollmentId, it.status, it.note, it.updatedAt) }
    }
    private fun validId(id: String) = runCatching { java.util.UUID.fromString(id).toString().equals(id, true) }.getOrDefault(false)
}
