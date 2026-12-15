package com.wokant.luminostudy.features.guardian.academic

import com.wokant.luminostudy.features.guardian.notifications.domain.*
import com.wokant.luminostudy.features.guardian.notifications.presentation.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GuardianNotificationsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun teardown() = Dispatchers.resetMain()

    @Test fun lateAccountResponseCannotReplaceCurrentInbox() = runTest(dispatcher) {
        val pending = mapOf("a" to CompletableDeferred<GuardianNotificationPage>(), "b" to CompletableDeferred<GuardianNotificationPage>())
        val repository = object : GuardianNotificationsRepository {
            override suspend fun notifications(schoolId: String, cursor: String?) =
                withContext(NonCancellable) { pending.getValue(schoolId).await() }
            override suspend fun unreadCount(schoolId: String) = 1
            override suspend fun markRead(schoolId: String, id: String): GuardianNotification = error("unused")
            override suspend fun preferences(schoolId: String): GuardianPreferences = error("unused")
            override suspend fun updatePreferences(schoolId: String, value: GuardianPreferences): GuardianPreferences = error("unused")
        }
        val model = GuardianNotificationsViewModel(repository)
        model.load("guardian-a", "a")
        runCurrent()
        model.load("guardian-b", "b")
        pending.getValue("b").complete(GuardianNotificationPage(listOf(item("b")), null, false))
        advanceUntilIdle()
        pending.getValue("a").complete(GuardianNotificationPage(listOf(item("a")), null, false))
        advanceUntilIdle()
        assertEquals(listOf(item("b")), model.state.value.items)
        assertEquals(true, model.stateFor("guardian-a", "a").loading)
        model.clear()
        assertEquals(emptyList<GuardianNotification>(), model.state.value.items)
    }

    private fun item(id: String) = GuardianNotification(id, "ACADEMIC", "Synthetic", "Example", "2026-12-15", null)
}
