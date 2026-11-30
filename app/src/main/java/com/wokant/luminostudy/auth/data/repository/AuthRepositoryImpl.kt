package com.wokant.luminostudy.auth.data.repository

import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.AuthMeResponseDto
import com.wokant.luminostudy.auth.data.remote.LoginRequestDto
import com.wokant.luminostudy.auth.data.remote.SessionApi
import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.auth.data.security.PendingMobileLogoutRevoker
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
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
    private val logoutRevoker: PendingMobileLogoutRevoker,
    private val json: Json,
    private val contextStore: MobileContextStore? = null
) : AuthRepository {
    private val mutableSession = MutableStateFlow<SessionUser?>(null)
    override val session: StateFlow<SessionUser?> = mutableSession.asStateFlow()
    private val stateLock = Any()
    private var sessionEpoch = 0L

    override suspend fun login(email: String, password: String): SessionUser {
        val (operationEpoch, previousCredentials) = synchronized(stateLock) {
            sessionEpoch += 1
            mutableSession.value = null
            contextStore?.clear()
            sessionEpoch to tokenManager.clearForLogout()
        }
        previousCredentials?.refresh?.let { runCatching { logoutRevoker.revoke(it) } }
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

        val tokenGeneration = synchronized(stateLock) {
            if (sessionEpoch != operationEpoch) null else {
                tokenManager.install(body.accessToken, body.refreshToken)
                tokenManager.snapshot().generation
            }
        } ?: throw SessionOperationSupersededException()
        val operation = SessionOperation(operationEpoch, tokenGeneration)
        return try {
            val user = loadAndValidateUser(operation)
            publishIfCurrent(operation, user)
            user
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (!preserveFailureForCurrentSession(operation)) throw failure
            if (failure.isTransientRestoreFailure()) throw failure.asPendingSessionFailure()
            revokeAndClear(operation)
            throw failure
        }
    }

    override suspend fun restoreSession(): SessionUser? {
        val (operationEpoch, initialTokens) = synchronized(stateLock) {
            sessionEpoch to tokenManager.snapshot()
        }
        if (initialTokens.refresh == null) return null
        val access = try {
            withContext(Dispatchers.IO) { tokenManager.restoreBlocking(initialTokens.generation) }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (!isEpochCurrent(operationEpoch)) throw SessionOperationSupersededException()
            if (failure.isTransientRestoreFailure()) throw failure
            clearSessionIfCurrentEpoch(operationEpoch)?.refresh?.let { logoutRevoker.revoke(it) }
            return null
        }
        if (access == null) {
            clearSessionIfEmptyForEpoch(operationEpoch)
            return null
        }
        val tokenSnapshot = tokenManager.snapshot()
        val operation = SessionOperation(operationEpoch, tokenSnapshot.generation)
        if (tokenSnapshot.access != access) throw SessionOperationSupersededException()
        return try {
            val user = loadAndValidateUser(operation, access)
            publishIfCurrent(operation, user)
            user
        } catch (_: SessionOperationSupersededException) {
            clearSessionIfEmptyForEpoch(operation.epoch)
            null
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (!preserveFailureForCurrentSession(operation)) return null
            if (failure.isTransientRestoreFailure()) throw failure
            revokeAndClear(operation)
            null
        }
    }

    override suspend fun refreshProfile(): SessionUser {
        val operation = captureOperation()
        return try {
            val user = loadAndValidateUser(operation)
            publishIfCurrent(operation, user)
            user
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (!preserveFailureForCurrentSession(operation)) throw failure
            if ((failure is ApiFailure.Http && failure.statusCode in setOf(401, 403)) ||
                failure == ApiFailure.InvalidResponse) {
                revokeAndClear(operation)
            }
            throw failure
        }
    }

    override suspend fun logout(): Boolean {
        val credentials = synchronized(stateLock) {
            sessionEpoch += 1
            mutableSession.value = null
            contextStore?.clear()
            tokenManager.clearForLogout()
        } ?: return true
        val refresh = credentials.refresh ?: return false
        return logoutRevoker.revoke(refresh)
    }

    override suspend fun logoutAll(): Boolean {
        val credentials = synchronized(stateLock) {
            sessionEpoch += 1
            mutableSession.value = null
            contextStore?.clear()
            tokenManager.clearForLogout()
        } ?: return true
        val access = credentials.access ?: return false
        return try {
            authApi.logoutAll("Bearer $access").isSuccessful
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun loadAndValidateUser(
        operation: SessionOperation,
        access: String? = tokenManager.currentAccessToken()
    ): SessionUser {
        if (access.isNullOrBlank()) throw ApiFailure.InvalidResponse
        ensureCurrent(operation)
        val me = try {
            sessionApi.me().requireBody()
        } catch (failure: IOException) {
            throw ApiFailure.Transport(failure)
        } catch (failure: Exception) {
            if (failure is kotlinx.serialization.SerializationException) throw ApiFailure.InvalidResponse
            throw failure
        }
        ensureCurrent(operation)
        return me.toDomainSessionUser()
    }

    private suspend fun revokeAndClear(operation: SessionOperation) {
        val credentials = synchronized(stateLock) {
            if (!isCurrentLocked(operation)) return@synchronized null
            sessionEpoch += 1
            mutableSession.value = null
            contextStore?.clear()
            tokenManager.clearForLogout()
        }
        credentials?.refresh?.let { logoutRevoker.revoke(it) }
    }

    private fun captureOperation(): SessionOperation = synchronized(stateLock) {
        SessionOperation(sessionEpoch, tokenManager.snapshot().generation)
    }

    private fun isCurrentLocked(operation: SessionOperation): Boolean =
        sessionEpoch == operation.epoch && tokenManager.isGenerationCurrent(operation.tokenGeneration)

    private fun ensureCurrent(operation: SessionOperation) {
        synchronized(stateLock) {
            if (isCurrentLocked(operation)) return
            clearSessionIfEmptyLocked(operation.epoch)
            throw SessionOperationSupersededException()
        }
    }

    /** Keeps terminal errors for the same session, but never applies their cleanup to a newer one. */
    private fun preserveFailureForCurrentSession(operation: SessionOperation): Boolean = synchronized(stateLock) {
        if (isCurrentLocked(operation)) return@synchronized true
        val sameSessionWasInvalidated = sessionEpoch == operation.epoch && run {
            val tokens = tokenManager.snapshot()
            tokens.access == null && tokens.refresh == null
        }
        if (!sameSessionWasInvalidated) throw SessionOperationSupersededException()
        clearSessionIfEmptyLocked(operation.epoch)
        false
    }

    private fun publishIfCurrent(operation: SessionOperation, user: SessionUser) {
        synchronized(stateLock) {
            if (!isCurrentLocked(operation)) {
                clearSessionIfEmptyLocked(operation.epoch)
                throw SessionOperationSupersededException()
            }
            mutableSession.value = user
        }
    }

    private fun isEpochCurrent(epoch: Long): Boolean = synchronized(stateLock) { sessionEpoch == epoch }

    private fun clearSessionIfCurrentEpoch(epoch: Long): SessionTokenManager.Credentials? = synchronized(stateLock) {
            if (sessionEpoch != epoch) return@synchronized null
            sessionEpoch += 1
            mutableSession.value = null
            contextStore?.clear()
            tokenManager.clearForLogout()
        }

    private fun clearSessionIfEmptyForEpoch(epoch: Long) {
        synchronized(stateLock) {
            clearSessionIfEmptyLocked(epoch)
        }
    }

    private fun clearSessionIfEmptyLocked(epoch: Long) {
        if (sessionEpoch != epoch) return
        val current = tokenManager.snapshot()
        if (current.access != null || current.refresh != null) return
        sessionEpoch += 1
        mutableSession.value = null
        contextStore?.clear()
    }

    private data class SessionOperation(val epoch: Long, val tokenGeneration: Long)

    private class SessionOperationSupersededException :
        CancellationException("Authentication session changed while the request was in flight")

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
