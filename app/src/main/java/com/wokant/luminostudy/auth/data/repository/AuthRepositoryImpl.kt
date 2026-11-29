package com.wokant.luminostudy.auth.data.repository

import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.AuthMeResponseDto
import com.wokant.luminostudy.auth.data.remote.LoginRequestDto
import com.wokant.luminostudy.auth.data.remote.RefreshRequestDto
import com.wokant.luminostudy.auth.data.remote.SessionApi
import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.domain.model.toDomainSessionUser
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.network.ApiErrorResponseDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import retrofit2.Response
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val authApi: AuthApi,
    private val sessionApi: SessionApi,
    private val tokenManager: SessionTokenManager,
    private val json: Json
) : AuthRepository {
    private val mutableSession = MutableStateFlow<SessionUser?>(null)
    override val session: StateFlow<SessionUser?> = mutableSession.asStateFlow()

    override suspend fun login(email: String, password: String): SessionUser {
        val response = try {
            authApi.mobileLogin(LoginRequestDto(email.trim(), password))
        } catch (failure: IOException) {
            throw ApiFailure.Transport(failure)
        } catch (failure: Exception) {
            if (failure is kotlinx.serialization.SerializationException) throw ApiFailure.InvalidResponse
            throw failure
        }
        val body = response.requireBody()
        if (body.sessionScope != MOBILE_SCOPE || body.accessToken.isBlank() || body.refreshToken.isBlank()) {
            throw ApiFailure.InvalidResponse
        }

        tokenManager.install(body.accessToken, body.refreshToken)
        return try {
            loadAndValidateUser().also { mutableSession.value = it }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (failure.isTransientRestoreFailure()) throw failure.asPendingSessionFailure()
            revokeAndClear()
            throw failure
        }
    }

    override suspend fun restoreSession(): SessionUser? {
        if (tokenManager.currentRefreshToken() == null) return null
        val access = withContext(Dispatchers.IO) { tokenManager.restoreBlocking() } ?: return null
        return try {
            loadAndValidateUser(access).also { mutableSession.value = it }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (failure.isTransientRestoreFailure()) throw failure
            revokeAndClear()
            null
        }
    }

    override suspend fun logout(): Boolean {
        mutableSession.value = null
        val credentials = tokenManager.clearForLogout() ?: return true
        val access = credentials.access ?: return false
        val refresh = credentials.refresh ?: return false
        return try {
            authApi.logout("Bearer $access", RefreshRequestDto(refresh)).isSuccessful
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun logoutAll(): Boolean {
        mutableSession.value = null
        val credentials = tokenManager.clearForLogout() ?: return true
        val access = credentials.access ?: return false
        return try {
            authApi.logoutAll("Bearer $access").isSuccessful
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun loadAndValidateUser(access: String? = tokenManager.currentAccessToken()): SessionUser {
        if (access.isNullOrBlank()) throw ApiFailure.InvalidResponse
        val me = try {
            sessionApi.me().requireBody()
        } catch (failure: IOException) {
            throw ApiFailure.Transport(failure)
        } catch (failure: Exception) {
            if (failure is kotlinx.serialization.SerializationException) throw ApiFailure.InvalidResponse
            throw failure
        }
        return me.toDomainSessionUser()
    }

    private suspend fun revokeAndClear() {
        val credentials = tokenManager.clearForLogout()
        mutableSession.value = null
        if (credentials?.access != null && credentials.refresh != null) {
            try {
                authApi.logout(
                    "Bearer ${credentials.access}",
                    RefreshRequestDto(credentials.refresh)
                )
            } catch (_: Exception) {
                // Local credentials are already removed; remote refresh may remain until it expires.
            }
        }
    }

    private fun <T : Any> Response<T>.requireBody(): T {
        if (!isSuccessful) throw ApiFailure.Http(code(), decodeError(errorBody()?.string()))
        return body() ?: throw ApiFailure.InvalidResponse
    }

    private fun decodeError(body: String?): ApiErrorResponseDto? = body?.let {
        runCatching { json.decodeFromString<ApiErrorResponseDto>(it) }.getOrNull()
    }

    private fun Exception.isTransientRestoreFailure(): Boolean = when (this) {
        is ApiFailure.Transport -> true
        is ApiFailure.Http -> statusCode == REQUEST_TIMEOUT || statusCode == TOO_MANY_REQUESTS ||
            statusCode in FIRST_SERVER_ERROR..LAST_SERVER_ERROR
        else -> false
    }

    private fun Exception.asPendingSessionFailure(): Exception = when (this) {
        is ApiFailure.Transport -> copy(sessionPending = true)
        is ApiFailure.Http -> copy(sessionPending = true)
        else -> this
    }

    private companion object {
        const val MOBILE_SCOPE = "MOBILE"
        const val REQUEST_TIMEOUT = 408
        const val TOO_MANY_REQUESTS = 429
        const val FIRST_SERVER_ERROR = 500
        const val LAST_SERVER_ERROR = 599
    }
}
