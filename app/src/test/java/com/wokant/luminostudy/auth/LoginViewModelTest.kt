package com.wokant.luminostudy.auth

import com.wokant.luminostudy.auth.data.MockAuthRepository
import com.wokant.luminostudy.auth.domain.DemoSignIn
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginViewModelTest {
    private fun viewModel() = LoginViewModel(DemoSignIn(MockAuthRepository()))

    @Test
    fun emptySubmissionShowsValidationMessage() {
        val viewModel = viewModel()
        viewModel.submit()
        assertEquals("Ingresa tu correo y contraseña.", viewModel.state.message)
        assertFalse(viewModel.state.isSuccess)
    }

    @Test
    fun successfulDemoLoginDoesNotRetainPasswordOrCreateSession() {
        val viewModel = viewModel()
        viewModel.onEmailChanged("estudiante@lumino.test")
        viewModel.onPasswordChanged("LuminoDemo26!")
        viewModel.submit()
        assertTrue(viewModel.state.isSuccess)
        assertTrue(viewModel.state.message.orEmpty().contains("No se creó una sesión"))
        assertEquals("", viewModel.state.password)
    }

    @Test
    fun canTogglePasswordVisibilityAndReportsRejectedCredentials() {
        val viewModel = viewModel()
        viewModel.onEmailChanged("estudiante@lumino.test")
        viewModel.onPasswordChanged("incorrecta-123")
        viewModel.togglePasswordVisibility()
        viewModel.submit()
        assertTrue(viewModel.state.passwordVisible)
        assertFalse(viewModel.state.isSuccess)
        assertEquals("No pudimos validar esos datos de demostración.", viewModel.state.message)
    }

    @Test
    fun validatesEmailAndMinimumPasswordLengthBeforeMockAuthentication() {
        val viewModel = viewModel()
        viewModel.onEmailChanged("no-es-correo")
        viewModel.onPasswordChanged("short-password")
        viewModel.submit()
        assertEquals("Ingresa un correo electrónico válido.", viewModel.state.message)

        viewModel.onEmailChanged("estudiante@lumino.test")
        viewModel.onPasswordChanged("12345678901")
        viewModel.submit()
        assertEquals("La contraseña debe tener al menos 12 caracteres.", viewModel.state.message)
    }

    @Test
    fun recoveryActionExplainsThatNoRecoveryFlowExists() {
        val viewModel = viewModel()
        viewModel.showRecoveryUnavailable()
        assertEquals("La recuperación de contraseña no está disponible en esta demostración.", viewModel.state.message)
    }
}
