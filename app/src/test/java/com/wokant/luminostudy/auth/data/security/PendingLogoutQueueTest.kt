package com.wokant.luminostudy.auth.data.security

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingLogoutQueueTest {
    @Test
    fun persistenceFailureDoesNotSendAnUnqueuedRevocation() = runBlocking {
        val store = InMemoryPendingRevocationStore().apply { allowEnqueue = false }
        val requests = mutableListOf<String>()
        val queue = PendingLogoutQueue(store) { token -> requests += token; 204 }

        assertEquals(
            RevocationOutcome.NOT_QUEUED,
            queue.enqueueAndAttempt("refresh-a") {}
        )
        assertTrue(store.tokens.isEmpty())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun offlineLogoutStaysDurableAndRetryUsesOnlyRevocationCallback() = runBlocking {
        val store = InMemoryPendingRevocationStore()
        val requests = mutableListOf<String>()
        var online = false
        var clearedAfterPersistence = false
        val queue = PendingLogoutQueue(store) { token ->
            assertTrue("local session must clear after durable enqueue and before network", clearedAfterPersistence)
            requests += token
            if (online) 204 else throw java.io.IOException("offline")
        }

        assertEquals(
            RevocationOutcome.QUEUED_PENDING,
            queue.enqueueAndAttempt("refresh-pending") { clearedAfterPersistence = true }
        )
        assertTrue(clearedAfterPersistence)
        assertTrue(store.tokens.contains("refresh-pending"))
        assertEquals(listOf("refresh-pending"), requests)
        queue.retryPending()
        assertTrue(store.tokens.contains("refresh-pending"))
        assertEquals(listOf("refresh-pending", "refresh-pending"), requests)

        online = true
        queue.retryPending()
        assertTrue(store.tokens.isEmpty())
        assertEquals(listOf("refresh-pending", "refresh-pending", "refresh-pending"), requests)
    }

    private class InMemoryPendingRevocationStore : PendingRevocationStore {
        val tokens = linkedSetOf<String>()
        var allowEnqueue = true

        override fun enqueue(refreshToken: String, nowMillis: Long): Boolean {
            if (!allowEnqueue) return false
            tokens += refreshToken
            return true
        }

        override fun pending(nowMillis: Long): List<String> = tokens.toList()

        override fun remove(refreshToken: String) {
            tokens -= refreshToken
        }
    }
}
