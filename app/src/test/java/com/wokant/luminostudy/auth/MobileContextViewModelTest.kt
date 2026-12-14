package com.wokant.luminostudy.auth

import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.presentation.MobileContextUiState
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.offline.OfflineGrantCoordinator
import com.wokant.luminostudy.offline.OfflinePersistenceUnavailableException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MobileContextViewModelTest {
    private val dispatcherRule = MainDispatcherRule()

    @get:Rule val mainDispatcher = dispatcherRule

    @Test
    fun automaticallyOpensSingleInstitutionAndRole() = runTest(dispatcherRule.dispatcher) {
        val profile = user(membership("school-a", MobileRole.STUDENT))
        val repository = FakeAuthRepository(profile)
        val store = FakeMobileContextStore()
        val viewModel = MobileContextViewModel(repository, store)

        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(profile, MobileContext("school-a", MobileRole.STUDENT)), viewModel.state.value)
        assertEquals(MobileContext("school-a", MobileRole.STUDENT), store.read(profile.id))
        assertEquals(0, repository.refreshCalls)
    }

    @Test
    fun unavailableOfflineProtectionKeepsValidatedPortalAvailableOnline() = runTest(dispatcherRule.dispatcher) {
        val profile = user(membership("school-a", MobileRole.STUDENT))
        val selected = MobileContext("school-a", MobileRole.STUDENT)
        val repository = FakeAuthRepository(profile)
        val store = FakeMobileContextStore()
        val restoration = ConnectivityRestorationEvents()
        var clears = 0
        val coordinator = object : OfflineGrantCoordinator {
            override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean {
                throw OfflinePersistenceUnavailableException()
            }

            override fun clearContext() { clears++ }
        }
        val viewModel = MobileContextViewModel(
            repository,
            store,
            connectivityRestorationEvents = restoration,
            offlineGrantCoordinator = coordinator,
        )
        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(profile, selected), viewModel.state.value)
        assertEquals(selected, store.read(profile.id))
        assertEquals(1, clears)

        restoration.onAvailable(networkKey = 15, isValidated = true)
        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(profile, selected, connectivityRefreshRevision = 1), viewModel.state.value)
        assertEquals(1, repository.refreshCalls)
        assertEquals(2, clears)
    }

    @Test
    fun multipleInstitutionsRemainBoundToTheirExactSchoolRolePairs() = runTest(dispatcherRule.dispatcher) {
        val profile = user(
            membership("school-a", MobileRole.STUDENT),
            membership("school-b", MobileRole.GUARDIAN)
        )
        val repository = FakeAuthRepository(profile)
        val viewModel = MobileContextViewModel(repository, FakeMobileContextStore())
        advanceUntilIdle()

        val institutions = viewModel.state.value as MobileContextUiState.Institutions
        assertEquals(listOf("school-a", "school-b"), institutions.options.map { it.schoolId })
        assertEquals(setOf(MobileRole.STUDENT), institutions.options[0].roles)
        assertEquals(setOf(MobileRole.GUARDIAN), institutions.options[1].roles)

        viewModel.chooseInstitution("school-b")
        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(profile, MobileContext("school-b", MobileRole.GUARDIAN)), viewModel.state.value)
        assertEquals(1, repository.refreshCalls)
        assertFalse(profile.allows(MobileContext("school-a", MobileRole.GUARDIAN)))
    }

    @Test
    fun multipleRolesRequireFreshProfileAndRevokedRoleIsNeverOpened() = runTest(dispatcherRule.dispatcher) {
        val initial = user(
            membership("school-a", MobileRole.STUDENT, MobileRole.TEACHER),
            membership("school-b", MobileRole.GUARDIAN)
        )
        val reconciled = user(membership("school-a", MobileRole.STUDENT))
        val repository = FakeAuthRepository(initial).apply {
            refreshHandler = { call -> if (call == 1) initial else reconciled }
        }
        val store = FakeMobileContextStore()
        val viewModel = MobileContextViewModel(repository, store)
        advanceUntilIdle()

        viewModel.chooseInstitution("school-a")
        advanceUntilIdle()
        assertEquals(setOf(MobileRole.STUDENT, MobileRole.TEACHER),
            (viewModel.state.value as MobileContextUiState.Roles).institution.roles)

        viewModel.chooseRole(MobileRole.TEACHER)
        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(reconciled, MobileContext("school-a", MobileRole.STUDENT)), viewModel.state.value)
        assertEquals(2, repository.refreshCalls)
        assertEquals(MobileContext("school-a", MobileRole.STUDENT), store.read(initial.id))
    }

    @Test
    fun savedContextRestoresOnlyWhenPresentInReconciledProfile() = runTest(dispatcherRule.dispatcher) {
        val currentProfile = user(
            membership("school-a", MobileRole.STUDENT),
            membership("school-b", MobileRole.GUARDIAN)
        )
        val store = FakeMobileContextStore().apply {
            write(currentProfile.id, MobileContext("school-b", MobileRole.GUARDIAN))
        }
        val repository = FakeAuthRepository(null).apply { refreshedProfile = currentProfile }
        val viewModel = MobileContextViewModel(repository, store)
        repository.restoreSession()
        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(currentProfile, MobileContext("school-b", MobileRole.GUARDIAN)), viewModel.state.value)
        assertTrue(store.contains(currentProfile.id))

        val revokedProfile = user(
            membership("school-a", MobileRole.STUDENT),
            membership("school-c", MobileRole.GUARDIAN)
        )
        val revokedStore = FakeMobileContextStore().apply {
            write(revokedProfile.id, MobileContext("school-b", MobileRole.GUARDIAN))
        }
        val revokedRepository = FakeAuthRepository(null).apply { refreshedProfile = revokedProfile }
        val revokedViewModel = MobileContextViewModel(revokedRepository, revokedStore)
        revokedRepository.restoreSession()
        advanceUntilIdle()

        assertTrue(revokedViewModel.state.value is MobileContextUiState.Institutions)
        assertFalse(revokedStore.contains(revokedProfile.id))
    }

    @Test
    fun noMobileRoleDoesNotCreatePortalAndLogoutClearsContext() = runTest(dispatcherRule.dispatcher) {
        val profile = user()
        val repository = FakeAuthRepository(profile)
        val store = FakeMobileContextStore().apply {
            write(profile.id, MobileContext("school-a", MobileRole.STUDENT))
        }
        val viewModel = MobileContextViewModel(repository, store)
        advanceUntilIdle()

        assertEquals(MobileContextUiState.NoAuthorizedContext, viewModel.state.value)
        assertFalse(store.contains(profile.id))

        val authorizedProfile = user(membership("school-a", MobileRole.STUDENT))
        repository.session.value = authorizedProfile
        advanceUntilIdle()
        store.write(authorizedProfile.id, MobileContext("school-a", MobileRole.STUDENT))
        repository.session.value = null
        advanceUntilIdle()

        assertEquals(MobileContextUiState.SignedOut, viewModel.state.value)
        assertFalse(store.contains(authorizedProfile.id))
    }

    @Test
    fun unauthorizedOrForbiddenRefreshDoesNotKeepPreviousPortalVisible() = runTest(dispatcherRule.dispatcher) {
        for (statusCode in listOf(401, 403)) {
            val profile = user(membership("school-a", MobileRole.STUDENT))
            val repository = FakeAuthRepository(profile)
            val store = FakeMobileContextStore()
            val viewModel = MobileContextViewModel(repository, store)
            advanceUntilIdle()

            repository.refreshFailure = ApiFailure.Http(statusCode, null)
            viewModel.changeInstitution()
            advanceUntilIdle()

            assertEquals("HTTP $statusCode must invalidate the old screen", MobileContextUiState.SignedOut, viewModel.state.value)
            assertFalse(store.contains(profile.id))
        }
    }

    @Test
    fun networkFailureIsRetryableAndFreshProfileRestoresPortal() = runTest(dispatcherRule.dispatcher) {
        val profile = user(membership("school-a", MobileRole.STUDENT))
        val repository = FakeAuthRepository(profile)
        val store = FakeMobileContextStore()
        val viewModel = MobileContextViewModel(repository, store)
        advanceUntilIdle()

        repository.refreshFailure = ApiFailure.Transport(java.io.IOException("offline"))
        viewModel.changeInstitution()
        advanceUntilIdle()
        assertTrue(viewModel.state.value is MobileContextUiState.ConnectionError)

        repository.refreshFailure = null
        viewModel.retry()
        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(profile, MobileContext("school-a", MobileRole.STUDENT)), viewModel.state.value)
        assertEquals(2, repository.refreshCalls)
    }

    @Test
    fun connectivityRestorationRevalidatesAndKeepsOnlyStillAuthorizedContext() = runTest(dispatcherRule.dispatcher) {
        val profile = user(membership("school-a", MobileRole.STUDENT))
        val events = ConnectivityRestorationEvents()
        events.initialize(currentNetworkKey = null, isValidated = false)
        val repository = FakeAuthRepository(profile)
        val store = FakeMobileContextStore().apply {
            write(profile.id, MobileContext("school-a", MobileRole.STUDENT))
        }
        val viewModel = MobileContextViewModel(repository, store, connectivityRestorationEvents = events)
        advanceUntilIdle()
        assertEquals(0L, (viewModel.state.value as MobileContextUiState.Portal).connectivityRefreshRevision)

        events.onAvailable(networkKey = 31, isValidated = false)
        advanceUntilIdle()
        assertEquals("The network must be validated before rechecking the session", 0, repository.refreshCalls)
        events.onCapabilitiesChanged(networkKey = 31, isValidated = true)
        advanceUntilIdle()

        val portal = viewModel.state.value as MobileContextUiState.Portal
        assertEquals("school-a" to MobileRole.STUDENT, portal.context.schoolId to portal.context.role)
        assertEquals(1L, portal.connectivityRefreshRevision)
        assertEquals(1, repository.refreshCalls)
        assertEquals(MobileContext("school-a", MobileRole.STUDENT), store.read(profile.id))

        val changedProfile = user(membership("school-b", MobileRole.STUDENT))
        repository.refreshHandler = { changedProfile }
        events.onLost(networkKey = 31)
        events.onAvailable(networkKey = 31, isValidated = false)
        events.onCapabilitiesChanged(networkKey = 31, isValidated = true)
        advanceUntilIdle()

        val changedPortal = viewModel.state.value as MobileContextUiState.Portal
        assertEquals("A context absent from the refreshed profile must not remain selected", "school-b", changedPortal.context.schoolId)
        assertEquals(MobileContext("school-b", MobileRole.STUDENT), store.read(profile.id))
    }

    @Test
    fun recoveredSessionPublicationDoesNotRequestAnotherGrant() = runTest(dispatcherRule.dispatcher) {
        val profile = user(membership("school-a", MobileRole.STUDENT))
        val selected = MobileContext("school-a", MobileRole.STUDENT)
        val repository = FakeAuthRepository(profile.copy(offlineOnly = true))
        repository.refreshHandler = { profile.also { repository.session.value = it } }
        val store = FakeMobileContextStore().apply { write(profile.id, selected) }
        val events = ConnectivityRestorationEvents()
        var issueCalls = 0
        val coordinator = object : OfflineGrantCoordinator {
            override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean {
                issueCalls++
                return true
            }

            override fun clearContext() = Unit
        }
        val viewModel = MobileContextViewModel(
            repository,
            store,
            connectivityRestorationEvents = events,
            offlineGrantCoordinator = coordinator,
        )
        advanceUntilIdle()
        assertEquals(0, issueCalls)

        events.onAvailable(networkKey = 31, isValidated = true)
        advanceUntilIdle()

        assertEquals(1, issueCalls)
        assertEquals(1, repository.refreshCalls)
        assertEquals(MobileContextUiState.Portal(profile, selected, connectivityRefreshRevision = 1), viewModel.state.value)
    }

    @Test
    fun newerContextRefreshWinsOverCancelledStaleRefresh() = runTest(dispatcherRule.dispatcher) {
        val initial = user(membership("school-a", MobileRole.STUDENT))
        val fresh = user(membership("school-b", MobileRole.TEACHER))
        val stale = user(membership("school-a", MobileRole.STUDENT))
        val repository = FakeAuthRepository(initial)
        val oldResponse = CompletableDeferred<SessionUser>()
        repository.refreshHandler = { call ->
            if (call == 1) withContext(NonCancellable) { oldResponse.await() } else fresh
        }
        val store = FakeMobileContextStore()
        val viewModel = MobileContextViewModel(repository, store)
        advanceUntilIdle()

        viewModel.changeInstitution()
        advanceUntilIdle()
        assertEquals(MobileContextUiState.Loading, viewModel.state.value)

        viewModel.retry()
        advanceUntilIdle()
        assertEquals(MobileContextUiState.Portal(fresh, MobileContext("school-b", MobileRole.TEACHER)), viewModel.state.value)

        oldResponse.complete(stale)
        advanceUntilIdle()

        assertEquals(MobileContextUiState.Portal(fresh, MobileContext("school-b", MobileRole.TEACHER)), viewModel.state.value)
        assertEquals(MobileContext("school-b", MobileRole.TEACHER), store.read(initial.id))
    }

    @Test
    fun contextChangeCancelsConnectivityRevalidationAlreadyInFlight() = runTest(dispatcherRule.dispatcher) {
        val profile = user(membership("school-a", MobileRole.STUDENT, MobileRole.TEACHER))
        val selected = MobileContext("school-a", MobileRole.STUDENT)
        val events = ConnectivityRestorationEvents().apply {
            initialize(currentNetworkKey = null, isValidated = false)
        }
        val repository = FakeAuthRepository(profile)
        val staleResponse = CompletableDeferred<SessionUser>()
        val cancelledRefreshes = mutableListOf<Int>()
        repository.refreshHandler = { call ->
            if (call == 1) {
                try {
                    staleResponse.await()
                } finally {
                    if (!currentCoroutineContext().isActive) cancelledRefreshes += call
                }
            } else profile
        }
        val store = FakeMobileContextStore().apply { write(profile.id, selected) }
        val viewModel = MobileContextViewModel(repository, store, connectivityRestorationEvents = events)
        advanceUntilIdle()

        events.onAvailable(networkKey = 101, isValidated = true)
        runCurrent()
        assertEquals(1, repository.refreshCalls)

        viewModel.changeRole()
        advanceUntilIdle()

        assertEquals("The in-flight reconnection revalidation must be cancelled at a context boundary", listOf(1), cancelledRefreshes)
        assertTrue(viewModel.state.value is MobileContextUiState.Roles)
        viewModel.chooseRole(MobileRole.TEACHER)
        advanceUntilIdle()

        val portal = viewModel.state.value as MobileContextUiState.Portal
        assertEquals(MobileContext("school-a", MobileRole.TEACHER), portal.context)
        assertEquals(MobileContext("school-a", MobileRole.TEACHER), store.read(profile.id))
    }

    @Test
    fun identityChangeDuringSuspendedConnectivityRevalidationDiscardsStaleProfile() = runTest(dispatcherRule.dispatcher) {
        val userA = user(membership("school-a", MobileRole.STUDENT))
        val userB = user(membership("school-b", MobileRole.GUARDIAN)).copy(
            id = "synthetic-user-b",
            email = "synthetic-b@example.test",
        )
        val events = ConnectivityRestorationEvents().apply {
            initialize(currentNetworkKey = null, isValidated = false)
        }
        val repository = FakeAuthRepository(userA)
        val staleProfile = CompletableDeferred<SessionUser>()
        repository.refreshHandler = { call ->
            if (call == 1) withContext(NonCancellable) { staleProfile.await() } else userB
        }
        val store = FakeMobileContextStore()
        val viewModel = MobileContextViewModel(repository, store, connectivityRestorationEvents = events)
        advanceUntilIdle()
        val initialPortal = viewModel.state.value as MobileContextUiState.Portal
        assertEquals(userA.id, initialPortal.user.id)
        assertEquals(MobileContext("school-a", MobileRole.STUDENT), initialPortal.context)

        events.onAvailable(networkKey = 202, isValidated = true)
        runCurrent()
        assertEquals("Connectivity restoration must start a fresh profile validation", 1, repository.refreshCalls)

        repository.session.value = userB
        advanceUntilIdle()
        val replacementPortal = viewModel.state.value as MobileContextUiState.Portal
        assertEquals(userB.id, replacementPortal.user.id)
        assertEquals(MobileContext("school-b", MobileRole.GUARDIAN), replacementPortal.context)
        assertEquals(MobileContext("school-b", MobileRole.GUARDIAN), store.read(userB.id))

        staleProfile.complete(userA)
        advanceUntilIdle()

        assertEquals("A late profile from the previous identity must not replace the active portal", userB.id,
            (viewModel.state.value as MobileContextUiState.Portal).user.id)
        assertEquals(MobileContext("school-b", MobileRole.GUARDIAN),
            (viewModel.state.value as MobileContextUiState.Portal).context)
        assertEquals(MobileContext("school-b", MobileRole.GUARDIAN), store.read(userB.id))
    }

    private class FakeAuthRepository(initial: SessionUser?) : AuthRepository {
        override val session = MutableStateFlow(initial)
        var refreshedProfile: SessionUser = initial ?: SessionUser(
            id = "synthetic-user",
            email = "synthetic@example.test",
            firstName = "Synthetic",
            lastName = "User",
            memberships = emptyList()
        )
        var refreshFailure: Exception? = null
        var refreshCalls = 0
        var refreshHandler: suspend (Int) -> SessionUser = { refreshedProfile }

        override suspend fun login(email: String, password: String): SessionUser = error("Not used in context tests")
        override suspend fun restoreSession(): SessionUser = refreshedProfile.also { session.value = it }
        override suspend fun refreshProfile(): SessionUser {
            refreshCalls += 1
            refreshFailure?.let {
                if (it is ApiFailure.Http && it.statusCode in setOf(401, 403)) session.value = null
                throw it
            }
            return refreshHandler(refreshCalls).also { refreshedProfile = it }
        }
        override suspend fun logout(): LogoutOutcome {
            session.value = null
            return LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
        }
        override suspend fun logoutAll(): Boolean = true
    }

    private class FakeMobileContextStore : MobileContextStore {
        private val values = mutableMapOf<String, MobileContext>()
        override fun read(userId: String): MobileContext? = values[userId]
        override fun write(userId: String, context: MobileContext) { values[userId] = context }
        override fun clear() { values.clear() }
        fun contains(userId: String) = values.containsKey(userId)
    }

    private fun membership(schoolId: String, vararg roles: MobileRole) =
        SchoolMembership(schoolId, schoolId.uppercase(), roles.toSet())

    private fun user(vararg memberships: SchoolMembership) = SessionUser(
        id = "synthetic-user",
        email = "synthetic@example.test",
        firstName = "Synthetic",
        lastName = "User",
        memberships = memberships.toList()
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}
