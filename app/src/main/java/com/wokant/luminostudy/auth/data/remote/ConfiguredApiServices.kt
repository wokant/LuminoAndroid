package com.wokant.luminostudy.auth.data.remote

import com.wokant.luminostudy.network.ApiBaseUrl
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Provider

/** Defers Retrofit creation until a request is made so an unconfigured flavor can still launch. */
class ConfiguredAuthApi(
    private val configuredBaseUrl: String?,
    private val json: Json,
    private val client: OkHttpClient
) : AuthApi {
    @Volatile private var delegate: AuthApi? = null

    override suspend fun mobileLogin(request: LoginRequestDto) = api().mobileLogin(request)
    override fun refresh(request: RefreshRequestDto) = api().refresh(request)
    override suspend fun refreshSuspend(request: RefreshRequestDto) = api().refreshSuspend(request)
    override suspend fun logout(authorization: String, request: RefreshRequestDto) = api().logout(authorization, request)
    override suspend fun mobileLogout(request: RefreshRequestDto) = api().mobileLogout(request)
    override suspend fun logoutAll(authorization: String) = api().logoutAll(authorization)

    private fun api(): AuthApi = delegate ?: synchronized(this) {
        delegate ?: retrofit(ApiBaseUrl.requireConfigured(configuredBaseUrl), json, client)
            .create(AuthApi::class.java).also { delegate = it }
    }
}

/** Uses a Provider to avoid creating the authenticated client until configuration has been checked. */
class ConfiguredSessionApi(
    private val configuredBaseUrl: String?,
    private val json: Json,
    private val client: Provider<OkHttpClient>
) : SessionApi {
    @Volatile private var delegate: SessionApi? = null

    override suspend fun me() = api().me()

    private fun api(): SessionApi = delegate ?: synchronized(this) {
        delegate ?: retrofit(ApiBaseUrl.requireConfigured(configuredBaseUrl), json, client.get())
            .create(SessionApi::class.java).also { delegate = it }
    }
}

private fun retrofit(baseUrl: String, json: Json, client: OkHttpClient): Retrofit {
    return Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
}
