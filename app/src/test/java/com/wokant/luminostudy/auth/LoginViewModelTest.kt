package com.wokant.luminostudy.auth

import com.wokant.luminostudy.auth.data.remote.AuthMeResponseDto
import com.wokant.luminostudy.auth.data.remote.SessionMembershipDto
import com.wokant.luminostudy.auth.data.remote.SessionRoleDto
import com.wokant.luminostudy.auth.data.remote.SessionSchoolDto
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.LoginUiMessage
import com.wokant.luminostudy.auth.presentation.LogoutUiMessage
import com.wokant.luminostudy.auth.domain.model.toDomainSessionUser
import com.wokant.luminostudy.auth.presentation.LoginInputError
import com.wokant.luminostudy.auth.presentation.LoginInputValidator
import com.wokant.luminostudy.auth.presentation.isRetryableSessionRestoreFailure
import com.wokant.luminostudy.auth.presentation.requiresPendingSessionRetry
import com.wokant.luminostudy.auth.presentation.toLoginUiMessage
import com.wokant.luminostudy.network.ApiFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.net.SocketTimeoutException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    @Test
    fun logoutNoticeDistinguishesUnavailableRevocationFromNoActiveSession() = runTest(mainDispatcher.dispatcher) {
        val repository = FakeLogoutRepository()
        val viewModel = LoginViewModel(repository)
        advanceUntilIdle()

        repository.logoutOutcome = LogoutOutcome.LOCAL_LOGOUT_REMOTE_REVOCATION_UNAVAILABLE
        viewModel.logout()
        advanceUntilIdle()
        assertEquals(LogoutUiMessage.REMOTE_REVOCATION_UNAVAILABLE, viewModel.state.value.logoutMessage)

        repository.logoutOutcome = LogoutOutcome.NO_ACTIVE_SESSION
        viewModel.logout()
        advanceUntilIdle()
        assertNull(viewModel.state.value.logoutMessage)
    }

    @Test
    fun validatesEmailAndPasswordLengthLocally() {
        assertEquals(LoginInputError.INVALID_EMAIL, LoginInputValidator.validate("bad-email", "correct-horse-123"))
        assertEquals(LoginInputError.PASSWORD_TOO_SHORT, LoginInputValidator.validate("test@example.edu", "short"))
        assertEquals(null, LoginInputValidator.validate("test@example.edu", "synthetic-test-password"))
    }

    @Test
    fun mapsOnlySupportedMobileRolesAndActiveMemberships() {
        val user = authMe(listOf("STUDENT", "GUARDIAN", "TEACHER")).toDomainSessionUser()
        assertEquals(setOf(MobileRole.STUDENT, MobileRole.GUARDIAN, MobileRole.TEACHER), user.roles)
        assertEquals("school-id", user.memberships.single().schoolId)
    }

    @Test
    fun roleChoicesRemainBoundToTheirInstitutionAndAdministrativeRolesAreExcluded() {
        val response = authMe(listOf("STUDENT", "SCHOOL_ADMIN", "TEACHER"), secondSchool = true)
        val user = response.toDomainSessionUser()

        assertEquals(setOf(MobileRole.STUDENT), user.membership("school-id")?.roles)
        assertEquals(setOf(MobileRole.TEACHER), user.membership("second-school")?.roles)
        assertEquals(false, user.allows(com.wokant.luminostudy.auth.domain.model.MobileContext("school-id", MobileRole.TEACHER)))
        assertEquals(true, user.allows(com.wokant.luminostudy.auth.domain.model.MobileContext("second-school", MobileRole.TEACHER)))
    }

    @Test
    fun activeMobileMembershipsRemainAvailableWhenAnOtherMembershipIsSuspended() {
        val response = authMe(listOf("STUDENT", "TEACHER"), secondSchool = true, secondSchoolActive = false)
        val user = response.toDomainSessionUser()

        assertEquals(listOf("school-id"), user.memberships.map { it.schoolId })
        assertEquals(setOf(MobileRole.STUDENT), user.memberships.single().roles)
    }

    @Test
    fun administrativeRolesAndInactiveSchoolsDoNotBecomeMobileContexts() {
        assertEquals(emptyList<com.wokant.luminostudy.auth.domain.model.SchoolMembership>(),
            authMe(listOf("SCHOOL_ADMIN")).toDomainSessionUser().memberships)
        assertEquals(emptyList<com.wokant.luminostudy.auth.domain.model.SchoolMembership>(),
            authMe(listOf("STUDENT"), schoolActive = false).toDomainSessionUser().memberships)
    }

    @Test
    fun restoreTransportFailureHasVisibleRetryMessageAndCanBeRetried() {
        val failure = ApiFailure.Transport(SocketTimeoutException("synthetic timeout"))

        assertEquals(true, failure.isRetryableSessionRestoreFailure())
        assertEquals(
            LoginUiMessage.REQUEST_TIMED_OUT,
            failure.toLoginUiMessage()
        )
    }

    @Test
    fun pendingSessionTransportFailureOffersRestoreRetryAfterLogin() {
        val pending = ApiFailure.Transport(java.io.IOException("temporary refresh failure"), sessionPending = true)
        val initialLoginTransport = ApiFailure.Transport(java.io.IOException("login request failed"))

        assertEquals(true, pending.requiresPendingSessionRetry())
        assertEquals(false, initialLoginTransport.requiresPendingSessionRetry())
    }

    private fun authMe(
        roles: List<String>,
        schoolActive: Boolean = true,
        secondSchool: Boolean = false,
        secondSchoolActive: Boolean = true
    ) = AuthMeResponseDto(
        id = "user-id",
        email = "student@example.edu",
        firstName = "Synthetic",
        lastName = "Student",
        phone = null,
        status = "ACTIVE",
        memberships = buildList {
            add(SessionMembershipDto("school-id", "ACTIVE", SessionSchoolDto("school-id", "School", schoolActive)))
            if (secondSchool) add(
                SessionMembershipDto("second-school", "ACTIVE", SessionSchoolDto("second-school", "Second School", secondSchoolActive))
            )
        },
        userRoles = roles.mapIndexed { index, role ->
            SessionRoleDto(role, if (secondSchool && index == roles.lastIndex) "second-school" else "school-id")
        }
    )

    private class FakeLogoutRepository : AuthRepository {
        override val session: StateFlow<SessionUser?> = MutableStateFlow(null)
        var logoutOutcome: LogoutOutcome = LogoutOutcome.NO_ACTIVE_SESSION
        override suspend fun login(email: String, password: String): SessionUser = error("unused")
        override suspend fun restoreSession(): SessionUser? = null
        override suspend fun refreshProfile(): SessionUser = error("unused")
        override suspend fun logout(): LogoutOutcome = logoutOutcome
        override suspend fun logoutAll(): Boolean = true
    }
}
