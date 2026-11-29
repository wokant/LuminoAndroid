package com.wokant.luminostudy.auth.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wokant.luminostudy.auth.domain.AuthResult
import com.wokant.luminostudy.auth.domain.DemoSignIn

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val message: String? = null,
    val isSuccess: Boolean = false
)

class LoginViewModel(private val signIn: DemoSignIn) {
    var state by mutableStateOf(LoginUiState())
        private set

    fun onEmailChanged(value: String) {
        state = state.copy(email = value, message = null, isSuccess = false)
    }

    fun onPasswordChanged(value: String) {
        state = state.copy(password = value, message = null, isSuccess = false)
    }

    fun togglePasswordVisibility() {
        state = state.copy(passwordVisible = !state.passwordVisible)
    }

    fun showRecoveryUnavailable() {
        state = state.copy(
            message = "La recuperación de contraseña no está disponible en esta demostración.",
            isSuccess = false
        )
    }

    fun submit() {
        if (state.isLoading) return
        if (state.email.isBlank() || state.password.isBlank()) {
            state = state.copy(message = "Ingresa tu correo y contraseña.", isSuccess = false)
            return
        }
        if (!EMAIL_PATTERN.matches(state.email.trim())) {
            state = state.copy(message = "Ingresa un correo electrónico válido.", isSuccess = false)
            return
        }
        if (state.password.length < MINIMUM_PASSWORD_LENGTH) {
            state = state.copy(message = "La contraseña debe tener al menos 12 caracteres.", isSuccess = false)
            return
        }

        state = when (signIn(state.email, state.password)) {
            is AuthResult.Accepted -> state.copy(
                password = "",
                message = "Acceso de demostración correcto. No se creó una sesión.",
                isSuccess = true
            )
            AuthResult.Rejected -> state.copy(
                message = "No pudimos validar esos datos de demostración.",
                isSuccess = false
            )
        }
    }

    private companion object {
        const val MINIMUM_PASSWORD_LENGTH = 12
        val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
