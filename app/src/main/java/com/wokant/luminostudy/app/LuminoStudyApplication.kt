package com.wokant.luminostudy.app

import android.app.Application
import android.app.Activity
import android.os.Bundle
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.HiltAndroidApp
import com.wokant.luminostudy.offline.OfflineSnapshotStore
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class LuminoStudyApplication : Application(), Application.ActivityLifecycleCallbacks {
    @Inject lateinit var offlineSnapshotStore: OfflineSnapshotStore
    @Inject lateinit var connectivityRestorationEvents: ConnectivityRestorationEvents

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startedActivities = 0
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
        appScope.launch { runCatching { offlineSnapshotStore.onApplicationStart() } }
        registerConnectivityObserver()
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
        if (startedActivities == 1) appScope.launch { runCatching { offlineSnapshotStore.onForeground() } }
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0) appScope.launch { runCatching { offlineSnapshotStore.purgeExpired() } }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private fun registerConnectivityObserver() {
        val manager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val activeNetwork = manager.activeNetwork
        val activeCapabilities = activeNetwork?.let(manager::getNetworkCapabilities)
        connectivityRestorationEvents.initialize(
            currentNetworkKey = activeNetwork?.hashCode(),
            isValidated = activeCapabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
        )
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                connectivityRestorationEvents.onLost(network.hashCode())
            }

            override fun onAvailable(network: Network) {
                connectivityRestorationEvents.onAvailable(network.hashCode(), isValidated = false)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    appScope.launch { runCatching { offlineSnapshotStore.onConnectionRestored() } }
                }
                connectivityRestorationEvents.onCapabilitiesChanged(
                    network.hashCode(),
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                )
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
            .onSuccess { networkCallback = callback }
    }
}
