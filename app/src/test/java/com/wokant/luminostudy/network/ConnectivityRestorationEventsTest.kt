package com.wokant.luminostudy.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectivityRestorationEventsTest {
    @Test
    fun initialOfflineNetworkPublishesOnlyAfterFirstValidatedAvailability() = runTest {
        val events = ConnectivityRestorationEvents()
        events.initialize(currentNetworkKey = null, isValidated = false)
        var published = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            events.events.collect { published++ }
        }

        events.onAvailable(networkKey = 7, isValidated = false)
        runCurrent()
        assertEquals(0, published)

        events.onCapabilitiesChanged(networkKey = 7, isValidated = true)
        runCurrent()
        assertEquals(1, published)

        events.onCapabilitiesChanged(networkKey = 7, isValidated = true)
        runCurrent()
        assertEquals("A single validated restoration emits one refresh event", 1, published)
    }
}
