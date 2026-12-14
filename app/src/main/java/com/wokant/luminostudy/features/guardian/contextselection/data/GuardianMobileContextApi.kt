package com.wokant.luminostudy.features.guardian.contextselection.data

import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianContextRepository
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianMobileContext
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

interface GuardianMobileContextApi {
    @GET("guardian-portal/mobile/context")
    suspend fun context(@Header("X-School-Id") schoolId: String): Response<GuardianMobileContextDto>
}

@Serializable
data class GuardianMobileContextDto(val institution: GuardianInstitutionDto, val children: List<GuardianChildDto>)

@Serializable
data class GuardianInstitutionDto(val id: String, val name: String)

@Serializable
data class GuardianChildDto(val studentId: String, val firstName: String, val lastName: String)

class ConfiguredGuardianMobileContextApi(
    private val baseUrl: String?,
    private val json: Json,
    private val client: Provider<OkHttpClient>,
) : GuardianMobileContextApi {
    @Volatile private var delegate: GuardianMobileContextApi? = null

    override suspend fun context(schoolId: String): Response<GuardianMobileContextDto> = api().context(schoolId)

    private fun api(): GuardianMobileContextApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder()
            .baseUrl(ApiBaseUrl.requireConfigured(baseUrl))
            .client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(GuardianMobileContextApi::class.java)
            .also { delegate = it }
    }
}

class RemoteGuardianContextRepository(private val api: GuardianMobileContextApi) : GuardianContextRepository {
    override suspend fun load(schoolId: String): GuardianMobileContext {
        val response = api.context(schoolId)
        if (!response.isSuccessful) throw ApiFailure.Http(response.code(), null)
        val dto = response.body() ?: throw ApiFailure.InvalidResponse
        if (dto.institution.id != schoolId || dto.children.any {
                it.studentId.isBlank() || it.firstName.isBlank() || it.lastName.isBlank()
            } || dto.children.map { it.studentId }.distinct().size != dto.children.size
        ) throw ApiFailure.InvalidResponse
        return GuardianMobileContext(
            schoolId = dto.institution.id,
            schoolName = dto.institution.name,
            children = dto.children.map { GuardianChild(it.studentId, it.firstName, it.lastName) },
        )
    }
}
