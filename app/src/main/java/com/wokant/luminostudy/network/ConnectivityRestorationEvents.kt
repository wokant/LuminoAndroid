package com.wokant.luminostudy.network

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class DefaultNetworkState(val offline: Boolean = false, val lossRevision: Long = 0)

/** Tracks validated default-network transitions and emits after initial offline or a loss. */
@Singleton
class ConnectivityRestorationEvents @Inject constructor() {
    private val mutableEvents = MutableSharedFlow<Unit>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val events = mutableEvents.asSharedFlow()

    private var currentNetworkKey: Int? = null
    private var restorationPending = true
    private val mutableNetwork = MutableStateFlow(DefaultNetworkState())
    internal val network = mutableNetwork.asStateFlow()

    fun isKnownOffline(): Boolean = network.value.offline

    @Synchronized
    fun initialize(currentNetworkKey: Int?, isValidated: Boolean) {
        this.currentNetworkKey = currentNetworkKey
        restorationPending = currentNetworkKey == null || !isValidated
        if (restorationPending) markOffline() else mutableNetwork.value = network.value.copy(offline = false)
    }

    @Synchronized
    fun onAvailable(networkKey: Int, isValidated: Boolean) {
        if (currentNetworkKey != null && currentNetworkKey != networkKey) {
            markOffline()
        }
        currentNetworkKey = networkKey
        if (!isValidated) markOffline()
        publishIfValidated(isValidated)
    }

    @Synchronized
    fun onCapabilitiesChanged(networkKey: Int, isValidated: Boolean) {
        if (currentNetworkKey != networkKey) return
        if (!isValidated) {
            markOffline()
            return
        }
        publishIfValidated(isValidated)
    }

    @Synchronized
    fun onLost(networkKey: Int) {
        if (currentNetworkKey != null && currentNetworkKey != networkKey) return
        currentNetworkKey = null
        markOffline()
    }

    private fun markOffline() {
        restorationPending = true
        val current = network.value
        if (!current.offline) mutableNetwork.value = DefaultNetworkState(offline = true, lossRevision = current.lossRevision + 1)
    }

    private fun publishIfValidated(isValidated: Boolean) {
        if (!isValidated || !restorationPending) return
        restorationPending = false
        mutableNetwork.value = network.value.copy(offline = false)
        mutableEvents.tryEmit(Unit)
    }
}
