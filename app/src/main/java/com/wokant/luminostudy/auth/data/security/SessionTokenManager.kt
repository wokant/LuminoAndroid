package com.wokant.luminostudy.auth.data.security

import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.RefreshRequestDto
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.network.SessionRefreshUnavailableException
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton

/** Access tokens stay in process memory; only the rotating refresh token is persisted encrypted. */
@Singleton
class SessionTokenManager @Inject constructor(
    private val refreshTokenStore: RefreshTokenStore,
    private val authApi: AuthApi
) {
    private val lock = Any()
    private val sessionInvalidationListeners = CopyOnWriteArrayList<(Long) -> Unit>()
    private var accessToken: String? = null
    private var sessionGeneration: Long = 0

    fun currentAccessToken(): String? = synchronized(lock) { accessToken }
    fun currentRefreshToken(): String? = synchronized(lock) { refreshTokenStore.read() }
    fun snapshot(): SessionSnapshot = synchronized(lock) {
        SessionSnapshot(accessToken, refreshTokenStore.read(), sessionGeneration)
    }

    fun isGenerationCurrent(expectedGeneration: Long): Boolean = synchronized(lock) {
        sessionGeneration == expectedGeneration
    }

    /** Serializes a session-bound side effect with identity installation and logout. */
    fun runIfGenerationCurrent(expectedGeneration: Long, action: () -> Unit): Boolean = synchronized(lock) {
        if (sessionGeneration != expectedGeneration) return@synchronized false
        action()
        true
    }

    fun install(access: String, refresh: String) = synchronized(lock) {
        require(access.isNotBlank() && refresh.isNotBlank())
        refreshTokenStore.write(refresh)
        accessToken = access
        sessionGeneration += 1
    }

    /** Called only by OkHttp's Authenticator on its worker thread, never on the UI thread. */
    fun refreshBlocking(failedAuthorization: String?, expectedGeneration: Long? = null): String? {
        var invalidatedGeneration: Long? = null
        val refreshedAccess = synchronized(lock) {
            if (expectedGeneration != null && sessionGeneration != expectedGeneration) return@synchronized null
            val currentAccess = accessToken ?: return@synchronized null
            val failedToken = failedAuthorization?.removePrefix("Bearer ")
            if (failedToken != currentAccess) return@synchronized currentAccess

            val generationBeforeRefresh = sessionGeneration
            val oldRefresh = refreshTokenStore.read()
            if (oldRefresh == null) {
                clearLocked()
                invalidatedGeneration = sessionGeneration
                return@synchronized null
            }
            rotateLocked(oldRefresh, TransientFailureMode.AUTHENTICATOR).also {
                if (it == null && sessionGeneration != generationBeforeRefresh &&
                    accessToken == null && refreshTokenStore.read() == null
                ) {
                    invalidatedGeneration = sessionGeneration
                }
            }
        }
        invalidatedGeneration?.let(::notifySessionInvalidated)
        return refreshedAccess
    }

    fun restoreBlocking(expectedGeneration: Long? = null): String? {
        var invalidatedGeneration: Long? = null
        val restoredAccess = synchronized(lock) {
            if (expectedGeneration != null && sessionGeneration != expectedGeneration) return@synchronized null
            val generationBeforeRefresh = sessionGeneration
            val oldRefresh = refreshTokenStore.read()
            if (oldRefresh == null) {
                if (accessToken != null) {
                    clearLocked()
                    invalidatedGeneration = sessionGeneration
                }
                return@synchronized null
            }
            rotateLocked(oldRefresh, TransientFailureMode.RESTORE).also {
                if (it == null && sessionGeneration != generationBeforeRefresh &&
                    accessToken == null && refreshTokenStore.read() == null
                ) {
                    invalidatedGeneration = sessionGeneration
                }
            }
        }
        invalidatedGeneration?.let(::notifySessionInvalidated)
        return restoredAccess
    }

    fun addSessionInvalidationListener(listener: (Long) -> Unit) {
        sessionInvalidationListeners += listener
    }

    private fun notifySessionInvalidated(generation: Long) {
        sessionInvalidationListeners.forEach { listener ->
            runCatching { listener(generation) }
        }
    }

    private fun rotateLocked(oldRefresh: String, failureMode: TransientFailureMode): String? {
        val response = try {
            authApi.refresh(RefreshRequestDto(oldRefresh)).execute()
        } catch (failure: IOException) {
            when (failureMode) {
                TransientFailureMode.RESTORE -> throw ApiFailure.Transport(failure)
                TransientFailureMode.AUTHENTICATOR -> throw SessionRefreshUnavailableException(failure)
            }
        } catch (_: SerializationException) {
            clearLocked()
            return null
        } catch (failure: RuntimeException) {
            if (failureMode == TransientFailureMode.RESTORE) throw ApiFailure.InvalidResponse
            clearLocked()
            return null
        }
        if (!response.isSuccessful) {
            val statusCode = response.code()
            if (statusCode == UNAUTHORIZED || statusCode == FORBIDDEN) {
                clearLocked()
                return null
            }
            if (statusCode in FIRST_SERVER_ERROR..LAST_SERVER_ERROR || statusCode == TOO_MANY_REQUESTS ||
                statusCode == REQUEST_TIMEOUT
            ) {
                when (failureMode) {
                    TransientFailureMode.RESTORE -> throw ApiFailure.Http(statusCode, null)
                    TransientFailureMode.AUTHENTICATOR -> throw SessionRefreshUnavailableException(
                        IOException("Refresh endpoint returned HTTP $statusCode")
                    )
                }
            }
            clearLocked()
            return null
        }
        val body = response.body()
        if (!response.isSuccessful || body == null || body.sessionScope != MOBILE_SCOPE ||
            body.accessToken.isBlank() || body.refreshToken.isBlank()
        ) {
            clearLocked()
            return null
        }
        refreshTokenStore.write(body.refreshToken)
        accessToken = body.accessToken
        return body.accessToken
    }

    fun clearForLogout(): Credentials? = synchronized(lock) {
        val access = accessToken
        val refresh = refreshTokenStore.read()
        clearLocked()
        if (access == null && refresh == null) null else Credentials(access, refresh)
    }

    fun clear() = synchronized(lock) { clearLocked() }

    private fun clearLocked() {
        accessToken = null
        refreshTokenStore.clear()
        sessionGeneration += 1
    }

    data class SessionSnapshot(val access: String?, val refresh: String?, val generation: Long)
    data class Credentials(val access: String?, val refresh: String?)

    private companion object {
        const val MOBILE_SCOPE = "MOBILE"
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val REQUEST_TIMEOUT = 408
        const val TOO_MANY_REQUESTS = 429
        const val FIRST_SERVER_ERROR = 500
        const val LAST_SERVER_ERROR = 599
    }

    private enum class TransientFailureMode { AUTHENTICATOR, RESTORE }
}
