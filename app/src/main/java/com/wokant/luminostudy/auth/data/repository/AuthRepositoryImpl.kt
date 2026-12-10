package com.wokant.luminostudy.auth.data.repository

import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.AuthMeResponseDto
import com.wokant.luminostudy.auth.data.remote.LoginRequestDto
import com.wokant.luminostudy.auth.data.remote.SessionApi
import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.auth.data.security.PendingMobileLogoutRevoker
import com.wokant.luminostudy.auth.data.security.RevocationOutcome
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.offline.OfflineSnapshotStore
import com.wokant.luminostudy.offline.OfflineGrantCoordinator
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.toDomainSessionUser
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.network.ApiErrorResponseDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val contextStore: MobileContextStore? = null,
    private val offlineSnapshotStore: OfflineSnapshotStore? = null,
    private val offlineGrantCoordinator: OfflineGrantCoordinator? = null,
) : AuthRepository {
    private val mutableSession = MutableStateFlow<SessionUser?>(null)
    override val session: StateFlow<SessionUser?> = mutableSession.asStateFlow()
    private val stateLock = Any()
    private val authTransitionMutex = Mutex()
    private var sessionEpoch = 0L

    init {
        tokenManager.addSessionInvalidationListener(::clearSessionAfterTokenInvalidation)
    }

    private fun clearSessionAfterTokenInvalidation(invalidatedGeneration: Long) {
        offlineSnapshotStore?.let { store ->
            // SessionTokenManager invokes this listener on its worker thread. Persist the
            // deny-only marker before returning so a process death cannot reopen the grant.
            runBlocking(Dispatchers.IO) { store.blockAfterUnauthorizedDurably() }
        }
        synchronized(stateLock) {
            val currentTokens = tokenManager.snapshot()
            if (currentTokens.generation != invalidatedGeneration ||
                currentTokens.access != null || currentTokens.refresh != null
            ) return
            sessionEpoch += 1
            mutableSession.value = null
            contextStore?.clear()
        }
    }

    override suspend fun login(email: String, password: String): SessionUser = authTransitionMutex.withLock {
        offlineSnapshotStore?.blockAfterContextChange()
        offlineSnapshotStore?.invalidateAll()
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
        try {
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
        if (initialTokens.refresh == null) return restoreOfflineSession(operationEpoch)
        val access = try {
            withContext(Dispatchers.IO) { tokenManager.restoreBlocking(initialTokens.generation) }
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (!isEpochCurrent(operationEpoch)) throw SessionOperationSupersededException()
            if (failure.isTransientRestoreFailure()) {
                restoreOfflineSession(operationEpoch)?.let { return it }
                throw failure
            }
            blockAndInvalidateOfflineData()
            clearSessionIfCurrentEpoch(operationEpoch)?.refresh?.let { logoutRevoker.revoke(it) }
            return null
        }
        if (access == null) {
            blockAndInvalidateOfflineData()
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
            if (failure.isTransientRestoreFailure()) {
                restoreOfflineSession(operation.epoch)?.let { return it }
                throw failure
            }
            blockAndInvalidateOfflineData()
            revokeAndClear(operation)
            null
        }
    }

    override suspend fun refreshProfile(): SessionUser {
        val operation = captureOperation()
        return try {
            val previous = mutableSession.value
            val access = if (previous?.offlineOnly == true) {
                withContext(Dispatchers.IO) { tokenManager.restoreBlocking(operation.tokenGeneration) }
                    ?: throw ApiFailure.Http(401, null)
            } else {
                tokenManager.currentAccessToken()
            }
            val user = loadAndValidateUser(operation, access)
            if (previous?.offlineOnly == true) {
                val selected = contextStore?.read(previous.id)
                if (selected == null || !user.allows(selected)) {
                    blockAndInvalidateOfflineData()
                    revokeAndClear(operation)
                    throw ApiFailure.Http(403, null)
                }
            }
            publishIfCurrent(operation, user)
            user
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            if (!preserveFailureForCurrentSession(operation)) throw failure
            if ((failure is ApiFailure.Http && failure.statusCode in setOf(401, 403)) ||
                failure == ApiFailure.InvalidResponse) {
                if (failure is ApiFailure.Http && failure.statusCode in setOf(401, 403)) {
                    blockAndInvalidateOfflineData()
                }
                revokeAndClear(operation)
            }
            throw failure
        }
    }

    override suspend fun logout(): LogoutOutcome = authTransitionMutex.withLock {
        offlineSnapshotStore?.blockAfterContextChange()
        offlineSnapshotStore?.invalidateAll()
        val (logoutEpoch, credentials, profile) = synchronized(stateLock) {
            Triple(sessionEpoch, tokenManager.snapshot(), mutableSession.value)
        }
        if (profile?.offlineOnly == true) {
            clearSessionForLogoutIfCurrent(logoutEpoch, credentials.generation)
            return@withLock LogoutOutcome.LOCAL_LOGOUT_REMOTE_REVOCATION_UNAVAILABLE
        }
        val hasActiveSession = credentials.access != null || credentials.refresh != null || profile != null
        if (!hasActiveSession) {
            contextStore?.clear()
            return@withLock LogoutOutcome.NO_ACTIVE_SESSION
        }

        val refresh = credentials.refresh
        if (refresh == null) {
            val cleared = clearSessionForLogoutIfCurrent(logoutEpoch, credentials.generation)
            return@withLock if (cleared) {
                LogoutOutcome.LOCAL_LOGOUT_REMOTE_REVOCATION_UNAVAILABLE
            } else {
                LogoutOutcome.SESSION_PRESERVED_REVOCATION_NOT_QUEUED
            }
        }

        var localSessionCleared = false
        val revocationOutcome = logoutRevoker.revoke(refresh) {
            localSessionCleared = clearSessionForLogoutIfCurrent(logoutEpoch, credentials.generation)
        }
        if (!localSessionCleared) {
            val sessionStillActive = synchronized(stateLock) {
                val current = tokenManager.snapshot()
                current.access != null || current.refresh != null || mutableSession.value != null
            }
            return@withLock if (sessionStillActive) {
                LogoutOutcome.SESSION_PRESERVED_REVOCATION_NOT_QUEUED
            } else {
                LogoutOutcome.NO_ACTIVE_SESSION
            }
        }
        when (revocationOutcome) {
            RevocationOutcome.REMOTE_CONFIRMED -> LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
            RevocationOutcome.QUEUED_PENDING -> LogoutOutcome.LOCAL_LOGOUT_REVOCATION_PENDING
            RevocationOutcome.NOT_QUEUED -> LogoutOutcome.SESSION_PRESERVED_REVOCATION_NOT_QUEUED
        }
    }

    override suspend fun logoutAll(): Boolean = authTransitionMutex.withLock {
        offlineSnapshotStore?.blockAfterContextChange()
        withContext(NonCancellable) {
            offlineSnapshotStore?.invalidateAll()
            val (logoutEpoch, credentials) = synchronized(stateLock) {
                sessionEpoch += 1
                sessionEpoch to tokenManager.snapshot()
            }
            if (mutableSession.value?.offlineOnly == true) {
                clearSessionForLogoutIfCurrent(logoutEpoch, credentials.generation)
                return@withContext false
            }
            try {
                if (credentials.access == null && credentials.refresh == null) {
                    true
                } else {
                    val refreshedAccess = try {
                        withContext(Dispatchers.IO) {
                            when {
                                credentials.access != null && credentials.refresh != null ->
                                    tokenManager.refreshBlocking(
                                        "Bearer ${credentials.access}",
                                        credentials.generation
                                    )
                                credentials.refresh != null -> tokenManager.restoreBlocking(credentials.generation)
                                else -> null
                            }
                        }
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        null
                    }
                    val access = refreshedAccess ?: credentials.access
                    if (access == null) false else try {
                        authApi.logoutAll("Bearer $access").isSuccessful
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        false
                    }
                }
            } finally {
                clearSessionForLogoutIfCurrent(logoutEpoch, credentials.generation)
            }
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

    private suspend fun restoreOfflineSession(operationEpoch: Long): SessionUser? {
        if (!isEpochCurrent(operationEpoch)) return null
        val context = offlineGrantCoordinator?.restoreOfflineSession() ?: return null
        if (context.role != MobileRole.STUDENT.name) return null
        val selected = contextStore?.read(context.userId) ?: return null
        if (selected.schoolId != context.institutionId || selected.role != MobileRole.STUDENT) return null
        val user = SessionUser(
            id = context.userId,
            email = "",
            firstName = "",
            lastName = "",
            memberships = listOf(SchoolMembership(context.institutionId, "", setOf(MobileRole.STUDENT))),
            offlineOnly = true,
        )
        val current = tokenManager.snapshot()
        publishIfCurrent(SessionOperation(operationEpoch, current.generation), user)
        return user
    }

    private suspend fun blockAndInvalidateOfflineData() {
        offlineSnapshotStore?.blockAfterUnauthorizedDurably()
        offlineSnapshotStore?.invalidateAll()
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
        val tokens = tokenManager.snapshot()
        if (tokens.access != null || tokens.refresh != null) throw SessionOperationSupersededException()
        // A 401 may have already invalidated this operation through the token listener,
        // which advances the epoch before this terminal failure is handled.
        if (sessionEpoch == operation.epoch) clearSessionIfEmptyLocked(operation.epoch)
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

    private fun clearSessionForLogoutIfCurrent(epoch: Long, tokenGeneration: Long): Boolean = synchronized(stateLock) {
            if (sessionEpoch != epoch) return@synchronized false
            val tokens = tokenManager.snapshot()
            val sameGeneration = tokens.generation == tokenGeneration
            val invalidatedByThisTransition = tokens.access == null && tokens.refresh == null
            if (!sameGeneration && !invalidatedByThisTransition) return@synchronized false
            sessionEpoch += 1
            mutableSession.value = null
            contextStore?.clear()
            tokenManager.clearForLogout()
            true
    }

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
