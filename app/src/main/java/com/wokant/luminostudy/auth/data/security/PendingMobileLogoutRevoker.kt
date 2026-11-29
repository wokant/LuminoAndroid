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
    suspend fun revoke(refreshToken: String): Boolean
    suspend fun retryPending()
}

/** Sends only revocation requests; pending tokens never enter the active-session token manager. */
@Singleton
class AndroidPendingMobileLogoutRevoker @Inject constructor(
    @ApplicationContext context: Context,
    private val authApi: AuthApi,
    private val store: PendingRevocationStore
) : PendingMobileLogoutRevoker {
    private val mutex = Mutex()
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

    override suspend fun revoke(refreshToken: String): Boolean {
        val persisted = store.enqueue(refreshToken)
        return mutex.withLock {
            if (!persisted) revokeUnqueued(refreshToken)
            else if (refreshToken !in store.pending()) true
            else revokeQueued(refreshToken)
        }
    }

    override suspend fun retryPending() {
        mutex.withLock {
            store.pending().forEach { token -> revokeQueued(token) }
        }
    }

    private suspend fun revokeQueued(refreshToken: String): Boolean {
        val response = revokeRequest(refreshToken)
        if (response?.code() == HTTP_NO_CONTENT) store.remove(refreshToken)
        return response?.code() == HTTP_NO_CONTENT
    }

    private suspend fun revokeUnqueued(refreshToken: String): Boolean =
        revokeRequest(refreshToken)?.code() == HTTP_NO_CONTENT

    private suspend fun revokeRequest(refreshToken: String) = try {
        authApi.mobileLogout(RefreshRequestDto(refreshToken))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun hasValidatedNetwork(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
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
