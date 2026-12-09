package com.wokant.luminostudy.network

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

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

    @Synchronized
    fun initialize(currentNetworkKey: Int?, isValidated: Boolean) {
        this.currentNetworkKey = currentNetworkKey
        restorationPending = currentNetworkKey == null || !isValidated
    }

    @Synchronized
    fun onAvailable(networkKey: Int, isValidated: Boolean) {
        if (currentNetworkKey != null && currentNetworkKey != networkKey) {
            restorationPending = true
        }
        currentNetworkKey = networkKey
        if (!isValidated) restorationPending = true
        publishIfValidated(isValidated)
    }

    @Synchronized
    fun onCapabilitiesChanged(networkKey: Int, isValidated: Boolean) {
        if (currentNetworkKey != networkKey) return
        if (!isValidated) {
            restorationPending = true
            return
        }
        publishIfValidated(isValidated)
    }

    @Synchronized
    fun onLost(networkKey: Int) {
        if (currentNetworkKey != null && currentNetworkKey != networkKey) return
        currentNetworkKey = null
        restorationPending = true
    }

    private fun publishIfValidated(isValidated: Boolean) {
        if (!isValidated || !restorationPending) return
        restorationPending = false
        mutableEvents.tryEmit(Unit)
    }
}
