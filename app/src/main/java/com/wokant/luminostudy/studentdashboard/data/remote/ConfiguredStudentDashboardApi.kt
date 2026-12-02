package com.wokant.luminostudy.studentdashboard.data.remote

import com.wokant.luminostudy.network.ApiBaseUrl
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Provider

class ConfiguredStudentDashboardApi(
    private val configuredBaseUrl: String?,
    private val json: Json,
    private val client: Provider<OkHttpClient>
) : StudentDashboardApi {
    @Volatile private var delegate: StudentDashboardApi? = null

    override suspend fun dashboard(schoolId: String, academicYearId: String?) = api().dashboard(schoolId, academicYearId)
    override suspend fun subjectDetail(schoolId: String, assignmentId: String) = api().subjectDetail(schoolId, assignmentId)
    override suspend fun subjects(schoolId: String, academicYearId: String?) = api().subjects(schoolId, academicYearId)
    override suspend fun schedule(schoolId: String, academicYearId: String?) = api().schedule(schoolId, academicYearId)
    override suspend fun grades(schoolId: String, academicYearId: String?, academicPeriodId: String?) =
        api().grades(schoolId, academicYearId, academicPeriodId)
    override suspend fun attendance(
        schoolId: String,
        academicYearId: String?,
        from: String?,
        to: String?,
        academicPeriodId: String?,
        subjectId: String?,
        status: String?
    ) = api().attendance(schoolId, academicYearId, from, to, academicPeriodId, subjectId, status)

    private fun api(): StudentDashboardApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder()
            .baseUrl(ApiBaseUrl.requireConfigured(configuredBaseUrl))
            .client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(StudentDashboardApi::class.java)
            .also { delegate = it }
    }
}
