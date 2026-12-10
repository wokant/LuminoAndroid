package com.wokant.luminostudy.offline

import com.wokant.luminostudy.network.ApiBaseUrl
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import javax.inject.Provider

@Serializable
data class OfflineGrantJwkDto(
    val kty: String,
    val crv: String,
    val x: String,
    val y: String,
    val kid: String,
    val use: String,
    val alg: String,
)

@Serializable
data class OfflineGrantJwksResponseDto(val version: String, val keys: List<OfflineGrantJwkDto>)

@Serializable
data class OfflineGrantDevicePublicJwkDto(val kty: String, val crv: String, val x: String, val y: String)

@Serializable
data class OfflineGrantChallengeFiltersDto(val academicPeriodId: String)

@Serializable
data class OfflineGrantChallengeRequestDto(
    val devicePublicKey: OfflineGrantDevicePublicJwkDto,
    val modules: List<String>,
    val filters: OfflineGrantChallengeFiltersDto? = null,
)

@Serializable
data class OfflineGrantChallengeResponseDto(
    val challengeId: String,
    val nonce: String,
    val payloadToSign: String,
    val expiresAt: String,
    val deviceThumbprint: String,
)

@Serializable
data class OfflineGrantIssueRequestDto(val challengeId: String, val proof: String)

@Serializable
data class OfflineGrantIssueResponseDto(
    val grant: String,
    val issuedAt: String,
    val expiresAt: String,
    val maxOfflineSeconds: Long,
)

@Serializable
data class OfflineGrantStatusRequestDto(val jti: String)

@Serializable
data class OfflineGrantStatusResponseDto(val active: Boolean, val reason: String? = null, val checkedAt: String)

/** Contract client. Grant endpoints use the existing authenticated API client and TLS policy. */
interface OfflineGrantApi {
    @GET("auth/mobile/offline-keys")
    suspend fun jwks(): Response<OfflineGrantJwksResponseDto>

    @POST("auth/mobile/offline-grants/challenge")
    suspend fun challenge(
        @Header("X-School-Id") schoolId: String,
        @Body request: OfflineGrantChallengeRequestDto,
    ): Response<OfflineGrantChallengeResponseDto>

    @POST("auth/mobile/offline-grants")
    suspend fun issue(
        @Header("X-School-Id") schoolId: String,
        @Body request: OfflineGrantIssueRequestDto,
    ): Response<OfflineGrantIssueResponseDto>

    @POST("auth/mobile/offline-grants/status")
    suspend fun status(
        @Header("X-School-Id") schoolId: String,
        @Body request: OfflineGrantStatusRequestDto,
    ): Response<OfflineGrantStatusResponseDto>
}

class ConfiguredOfflineGrantApi(
    private val configuredBaseUrl: String?,
    private val json: Json,
    private val client: Provider<OkHttpClient>,
) : OfflineGrantApi {
    @Volatile private var delegate: OfflineGrantApi? = null

    override suspend fun jwks() = api().jwks()
    override suspend fun challenge(schoolId: String, request: OfflineGrantChallengeRequestDto) = api().challenge(schoolId, request)
    override suspend fun issue(schoolId: String, request: OfflineGrantIssueRequestDto) = api().issue(schoolId, request)
    override suspend fun status(schoolId: String, request: OfflineGrantStatusRequestDto) = api().status(schoolId, request)

    private fun api(): OfflineGrantApi = delegate ?: synchronized(this) {
        delegate ?: Retrofit.Builder()
            .baseUrl(ApiBaseUrl.requireConfigured(configuredBaseUrl))
            .client(client.get())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(OfflineGrantApi::class.java)
            .also { delegate = it }
    }
}
