package com.wokant.luminostudy.auth.data.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.RefreshRequestDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

interface PendingMobileLogoutRevoker {
    suspend fun revoke(refreshToken: String, onPersisted: () -> Unit = {}): RevocationOutcome
    suspend fun retryPending()
}

enum class RevocationOutcome { REMOTE_CONFIRMED, QUEUED_PENDING, NOT_QUEUED }

/** Sends only revocation requests; pending tokens never enter the active-session token manager. */
@Singleton
class AndroidPendingMobileLogoutRevoker @Inject constructor(
    @ApplicationContext context: Context,
    private val authApi: AuthApi,
    private val store: PendingRevocationStore
) : PendingMobileLogoutRevoker {
    private val queue = PendingLogoutQueue(store) { refreshToken ->
        authApi.mobileLogout(RefreshRequestDto(refreshToken)).code()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val validationGate = ValidatedNetworkRetryGate {
        scope.launch { retryPending() }
    }

    init {
        runCatching {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    validationGate.onAvailable(network.hashCode())
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    validationGate.onCapabilitiesChanged(
                        network.hashCode(),
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    )
                }

                override fun onLost(network: Network) {
                    validationGate.onLost(network.hashCode())
                }
            })
        }
        if (hasValidatedNetwork()) scope.launch { retryPending() }
    }

    override suspend fun revoke(refreshToken: String, onPersisted: () -> Unit): RevocationOutcome {
        val outcome = queue.enqueueAndAttempt(refreshToken, onPersisted)
        if (outcome == RevocationOutcome.QUEUED_PENDING) scope.launch { queue.retryPending() }
        return outcome
    }

    override suspend fun retryPending() {
        queue.retryPending()
    }

    private fun hasValidatedNetwork(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

}

/** Durable queue coordinator; its tokens are used only by the revocation callback. */
internal class PendingLogoutQueue(
    private val store: PendingRevocationStore,
    private val revokeRequest: suspend (String) -> Int
) {
    private val mutex = Mutex()

    suspend fun enqueueAndAttempt(refreshToken: String, onPersisted: () -> Unit): RevocationOutcome = mutex.withLock {
        val persisted = try {
            store.enqueue(refreshToken)
        } catch (_: Exception) {
            false
        }
        if (!persisted) return@withLock RevocationOutcome.NOT_QUEUED

        onPersisted()
        if (attemptRevocation(refreshToken)) RevocationOutcome.REMOTE_CONFIRMED
        else RevocationOutcome.QUEUED_PENDING
    }

    suspend fun retryPending() {
        mutex.withLock {
            val pending = try {
                store.pending()
            } catch (_: Exception) {
                return@withLock
            }
            for (token in pending) attemptRevocation(token)
        }
    }

    private suspend fun attemptRevocation(refreshToken: String): Boolean {
        val statusCode = try {
            revokeRequest(refreshToken)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return false
        }
        if (statusCode == HTTP_NO_CONTENT) {
            runCatching { store.remove(refreshToken) }
            return true
        }
        return false
    }

    private companion object { const val HTTP_NO_CONTENT = 204 }
}

internal class ValidatedNetworkRetryGate(private val onValidated: () -> Unit) {
    private var currentNetworkKey: Int? = null
    private var validated = false

    @Synchronized
    fun onAvailable(networkKey: Int) {
        currentNetworkKey = networkKey
        validated = false
    }

    @Synchronized
    fun onCapabilitiesChanged(networkKey: Int, hasInternet: Boolean, isValidated: Boolean) {
        if (networkKey != currentNetworkKey) return
        val nowValidated = hasInternet && isValidated
        if (nowValidated && !validated) onValidated()
        validated = nowValidated
    }

    @Synchronized
    fun onLost(networkKey: Int) {
        if (networkKey == currentNetworkKey) {
            currentNetworkKey = null
            validated = false
        }
    }
}
