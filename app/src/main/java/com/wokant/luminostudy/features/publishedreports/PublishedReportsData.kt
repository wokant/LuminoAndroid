package com.wokant.luminostudy.features.publishedreports

import com.wokant.luminostudy.network.ApiBaseUrl
import com.wokant.luminostudy.network.ApiFailure
import javax.inject.Inject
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

@Serializable data class ReportName(val id: String, val name: String)
@Serializable data class ReportStudent(val id: String, val firstName: String, val lastName: String)
@Serializable data class ReportSummary(val id: String, val enrollmentId: String, val academicPeriodId: String,
    val version: Int, val publishedAt: String, val student: ReportStudent, val academicYear: ReportName,
    val period: ReportName, val classroom: ReportName)
@Serializable data class ReportPage(val items: List<ReportSummary>, val page: Int, val pages: Int)
@Serializable data class ReportSubject(val subject: ReportName, val average: String, val state: String)
@Serializable data class ReportContent(val student: ReportStudent, val academicYear: ReportName,
    val period: ReportName, val classroom: ReportName, val subjects: List<ReportSubject>)
@Serializable data class ReportDetail(val id: String, val version: Int, val content: ReportContent)
@Serializable data class EnrollmentReference(val id: String, val status: String, val academicYear: ReportName)
@Serializable data class DocumentAssignment(val frozenName: String)
@Serializable data class DocumentRequirement(val name: String)
@Serializable data class DocumentVersion(val id: String, val version: Int, val securityState: String,
    val reviewState: String, val availability: String, val declaredMime: String)
@Serializable data class GuardianDocument(val id: String, val requirementAssignment: DocumentAssignment? = null,
    val requirement: DocumentRequirement? = null, val versions: List<DocumentVersion>)
@Serializable data class DocumentPage(val items: List<GuardianDocument>, val nextPage: Int? = null)
@Serializable data class DocumentHistory(val versions: List<DocumentVersion>, val nextPage: Int? = null)

interface PublishedReportsApi {
    @GET("academic-reports/me/publications")
    suspend fun student(@Header("X-School-Id") school: String, @Query("page") page: Int): Response<ReportPage>
    @GET("academic-reports/wards/{student}/publications")
    suspend fun guardian(@Header("X-School-Id") school: String, @Path("student") student: String, @Query("page") page: Int): Response<ReportPage>
    @GET("academic-reports/me/publications/{id}")
    suspend fun studentDetail(@Header("X-School-Id") school: String, @Path("id") id: String): Response<ReportDetail>
    @GET("academic-reports/wards/{student}/publications/{id}")
    suspend fun guardianDetail(@Header("X-School-Id") school: String, @Path("student") student: String, @Path("id") id: String): Response<ReportDetail>
    @GET("guardian-portal/children/{student}/enrollments")
    suspend fun enrollments(@Header("X-School-Id") school: String, @Path("student") student: String): Response<List<EnrollmentReference>>
    @GET("secure-documents/enrollments/{enrollment}/documents")
    suspend fun documents(@Header("X-School-Id") school: String, @Path("enrollment") enrollment: String, @Query("page") page: Int): Response<DocumentPage>
    @GET("secure-documents/documents/{id}")
    suspend fun history(@Header("X-School-Id") school: String, @Path("id") id: String, @Query("page") page: Int): Response<DocumentHistory>
}

fun createPublishedReportsApi(baseUrl: String?, json: Json, client: Provider<OkHttpClient>): PublishedReportsApi =
    Retrofit.Builder().baseUrl(ApiBaseUrl.requireConfigured(baseUrl)).client(client.get())
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create(PublishedReportsApi::class.java)

interface PublishedReportsRepository {
    suspend fun reports(school: String, student: String?, page: Int): ReportPage
    suspend fun detail(school: String, student: String?, id: String): ReportDetail
    suspend fun enrollments(school: String, student: String): List<EnrollmentReference>
    suspend fun documents(school: String, enrollment: String, page: Int): DocumentPage
    suspend fun history(school: String, id: String, page: Int): DocumentHistory
}

class RemotePublishedReportsRepository @Inject constructor(private val api: PublishedReportsApi) : PublishedReportsRepository {
    private fun <T> Response<T>.value(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), null)
        return body() ?: throw ApiFailure.InvalidResponse
    }
    override suspend fun reports(school: String, student: String?, page: Int): ReportPage {
        require(school.isNotBlank() && page > 0 && (student == null || student.isNotBlank()))
        val result = (if (student == null) api.student(school, page) else api.guardian(school, student, page)).value()
        if (result.page != page || result.items.any { it.id.isBlank() || (student != null && it.student.id != student) })
            throw ApiFailure.InvalidResponse
        return result
    }
    override suspend fun detail(school: String, student: String?, id: String): ReportDetail {
        require(school.isNotBlank() && id.isNotBlank() && (student == null || student.isNotBlank()))
        val result = (if (student == null) api.studentDetail(school, id) else api.guardianDetail(school, student, id)).value()
        if (result.id != id || (student != null && result.content.student.id != student)) throw ApiFailure.InvalidResponse
        return result
    }
    override suspend fun enrollments(school: String, student: String): List<EnrollmentReference> {
        require(school.isNotBlank() && student.isNotBlank())
        return api.enrollments(school, student).value()
    }
    override suspend fun documents(school: String, enrollment: String, page: Int): DocumentPage {
        require(school.isNotBlank() && enrollment.isNotBlank() && page > 0)
        return api.documents(school, enrollment, page).value()
    }
    override suspend fun history(school: String, id: String, page: Int): DocumentHistory {
        require(school.isNotBlank() && id.isNotBlank() && page > 0)
        return api.history(school, id, page).value()
    }
}
