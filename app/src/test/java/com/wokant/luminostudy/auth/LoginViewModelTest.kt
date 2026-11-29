package com.wokant.luminostudy.auth

import com.wokant.luminostudy.auth.data.remote.AuthMeResponseDto
import com.wokant.luminostudy.auth.data.remote.SessionMembershipDto
import com.wokant.luminostudy.auth.data.remote.SessionRoleDto
import com.wokant.luminostudy.auth.data.remote.SessionSchoolDto
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.toDomainSessionUser
import com.wokant.luminostudy.auth.presentation.LoginInputError
import com.wokant.luminostudy.auth.presentation.LoginInputValidator
import com.wokant.luminostudy.auth.presentation.isRetryableSessionRestoreFailure
import com.wokant.luminostudy.auth.presentation.requiresPendingSessionRetry
import com.wokant.luminostudy.auth.presentation.toLoginUiMessage
import com.wokant.luminostudy.network.ApiFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.SocketTimeoutException

class LoginViewModelTest {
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
    fun rejectsAdministrativeRolesAndInactiveSchoolsFailClosed() {
        assertThrows(ApiFailure.InvalidResponse::class.java) {
            authMe(listOf("SCHOOL_ADMIN")).toDomainSessionUser()
        }
        assertThrows(ApiFailure.InvalidResponse::class.java) {
            authMe(listOf("STUDENT"), schoolActive = false).toDomainSessionUser()
        }
    }

    @Test
    fun restoreTransportFailureHasVisibleRetryMessageAndCanBeRetried() {
        val failure = ApiFailure.Transport(SocketTimeoutException("synthetic timeout"))

        assertEquals(true, failure.isRetryableSessionRestoreFailure())
        assertEquals(
            "La solicitud tardó demasiado. Verifica tu conexión e inténtalo de nuevo.",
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

    private fun authMe(roles: List<String>, schoolActive: Boolean = true) = AuthMeResponseDto(
        id = "user-id",
        email = "student@example.edu",
        firstName = "Synthetic",
        lastName = "Student",
        phone = null,
        status = "ACTIVE",
        memberships = listOf(
            SessionMembershipDto("school-id", "ACTIVE", SessionSchoolDto("school-id", "School", schoolActive))
        ),
        userRoles = roles.map { SessionRoleDto(it, "school-id") }
    )
}
