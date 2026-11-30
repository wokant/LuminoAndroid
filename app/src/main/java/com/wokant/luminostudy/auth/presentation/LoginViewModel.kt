package com.wokant.luminostudy.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.SocketTimeoutException

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val recoveryMessageVisible: Boolean = false,
    val logoutMessage: LogoutUiMessage? = null,
    val isInitialized: Boolean = false,
    val canRetryRestore: Boolean = false
)

@HiltViewModel
class LoginViewModel @Inject constructor(private val repository: AuthRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = mutableState.asStateFlow()
    val session: StateFlow<SessionUser?> = repository.session

    init {
        restoreSession()
    }

    fun retryRestoreSession() {
        if (mutableState.value.isInitialized && mutableState.value.canRetryRestore) restoreSession()
    }

    private fun restoreSession() {
        mutableState.value = mutableState.value.copy(
            isInitialized = false,
            canRetryRestore = false,
            message = null,
            isError = false
        )
        viewModelScope.launch {
            try {
                repository.restoreSession()
            } catch (failure: Exception) {
                val canRetry = failure.isRetryableSessionRestoreFailure()
                mutableState.value = mutableState.value.copy(
                    message = failure.toLoginUiMessage(),
                    isError = true,
                    canRetryRestore = canRetry
                )
            } finally {
                mutableState.value = mutableState.value.copy(isInitialized = true)
            }
        }
    }

    fun onEmailChanged(value: String) {
        mutableState.value = mutableState.value.copy(email = value, message = null, isError = false)
    }

    fun onPasswordChanged(value: String) {
        mutableState.value = mutableState.value.copy(password = value, message = null, isError = false)
    }

    fun togglePasswordVisibility() {
        mutableState.value = mutableState.value.copy(passwordVisible = !mutableState.value.passwordVisible)
    }

    fun showRecoveryUnavailable() {
        mutableState.value = mutableState.value.copy(
            recoveryMessageVisible = true,
            message = "La recuperación de contraseña todavía no está disponible en la aplicación.",
            isError = false
        )
    }

    fun submit() {
        val current = mutableState.value
        if (current.isLoading) return
        val normalizedEmail = current.email.trim()
        when (LoginInputValidator.validate(normalizedEmail, current.password)) {
            LoginInputError.INVALID_EMAIL -> {
                mutableState.value = current.copy(message = "Ingresa un correo electrónico válido.", isError = true)
                return
            }
            LoginInputError.PASSWORD_TOO_SHORT -> {
                mutableState.value = current.copy(message = "La contraseña debe tener al menos 12 caracteres.", isError = true)
                return
            }
            null -> Unit
        }
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(isLoading = true, message = null, isError = false)
            try {
                repository.login(normalizedEmail, current.password)
                mutableState.value = mutableState.value.copy(password = "", message = null)
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    password = "",
                    message = failure.toLoginUiMessage(),
                    isError = true,
                    canRetryRestore = failure.requiresPendingSessionRetry()
                )
            } finally {
                mutableState.value = mutableState.value.copy(isLoading = false)
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            val outcome = repository.logout()
            mutableState.value = mutableState.value.copy(
                logoutMessage = when (outcome) {
                    LogoutOutcome.REMOTE_REVOCATION_CONFIRMED -> null
                    LogoutOutcome.LOCAL_LOGOUT_REVOCATION_PENDING -> LogoutUiMessage.REVOCATION_PENDING
                    LogoutOutcome.SESSION_PRESERVED_REVOCATION_NOT_QUEUED -> LogoutUiMessage.SESSION_PRESERVED
                    LogoutOutcome.LOCAL_LOGOUT_REMOTE_REVOCATION_UNAVAILABLE -> LogoutUiMessage.REMOTE_REVOCATION_UNAVAILABLE
                    LogoutOutcome.NO_ACTIVE_SESSION -> null
                }
            )
        }
    }

    fun logoutAll() {
        viewModelScope.launch {
            val remoteRevoked = repository.logoutAll()
            mutableState.value = mutableState.value.copy(
                logoutMessage = if (remoteRevoked) null else LogoutUiMessage.LOGOUT_ALL_UNCONFIRMED
            )
        }
    }

    fun dismissLogoutMessage() {
        mutableState.value = mutableState.value.copy(logoutMessage = null)
    }

}

internal fun Exception.toLoginUiMessage(): String = when (this) {
    is ApiFailure.Http -> when (statusCode) {
        400 -> "Revisa el correo y la contraseña ingresados."
        401 -> "Las credenciales no son válidas o la cuenta no tiene acceso móvil autorizado."
        429 -> "No se pudo completar el inicio de sesión. Inténtalo más tarde."
        else -> "No se pudo iniciar sesión. Inténtalo nuevamente."
    }
    is ApiFailure.Transport -> if (cause is SocketTimeoutException) {
        "La solicitud tardó demasiado. Verifica tu conexión e inténtalo de nuevo."
    } else {
        "No se pudo conectar con Lumino Study. Verifica tu conexión."
    }
    ApiFailure.InvalidResponse -> "El servicio devolvió una respuesta que no se pudo validar."
    ApiFailure.NotConfigured -> "Este ambiente no tiene un servicio configurado."
    else -> "No se pudo completar la solicitud. Inténtalo nuevamente."
}

internal fun Exception.isRetryableSessionRestoreFailure(): Boolean = when (this) {
    is ApiFailure.Transport -> true
    is ApiFailure.Http -> statusCode == 408 || statusCode == 429 || statusCode in 500..599
    else -> false
}

internal fun Exception.requiresPendingSessionRetry(): Boolean = when (this) {
    is ApiFailure.Transport -> sessionPending
    is ApiFailure.Http -> sessionPending
    else -> false
}
