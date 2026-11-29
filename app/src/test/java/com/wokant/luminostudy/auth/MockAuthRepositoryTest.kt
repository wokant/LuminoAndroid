package com.wokant.luminostudy.auth

import com.wokant.luminostudy.auth.data.MockAuthRepository
import com.wokant.luminostudy.auth.domain.AuthResult
import com.wokant.luminostudy.auth.domain.AuthRole
import org.junit.Assert.assertEquals
import org.junit.Test

class MockAuthRepositoryTest {
    private val repository = MockAuthRepository()

    @Test
    fun acceptsOnlyTheThreeSyntheticRoleCredentials() {
        assertEquals(AuthResult.Accepted(AuthRole.STUDENT), repository.authenticate("estudiante@lumino.test", "LuminoDemo26!"))
        assertEquals(AuthResult.Accepted(AuthRole.GUARDIAN), repository.authenticate("acudiente@lumino.test", "LuminoDemo26!"))
        assertEquals(AuthResult.Accepted(AuthRole.TEACHER), repository.authenticate("profesor@lumino.test", "LuminoDemo26!"))
    }

    @Test
    fun rejectsUnknownUsersAndIncorrectPasswords() {
        assertEquals(AuthResult.Rejected, repository.authenticate("admin@lumino.test", "LuminoDemo26!"))
        assertEquals(AuthResult.Rejected, repository.authenticate("estudiante@lumino.test", "incorrecta"))
    }
}
