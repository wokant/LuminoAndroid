package com.wokant.luminostudy.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.R
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.net.SocketTimeoutException

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val message: LoginUiMessage? = null,
    val isError: Boolean = false,
    val recoveryMessageVisible: Boolean = false,
    val logoutMessage: LogoutUiMessage? = null,
    val isInitialized: Boolean = false,
    val canRetryRestore: Boolean = false,
    val requiresOnlineVerification: Boolean = false,
)

enum class LoginUiMessage(val resourceId: Int) {
    INVALID_EMAIL(R.string.error_invalid_email),
    PASSWORD_TOO_SHORT(R.string.error_password_too_short),
    LOGIN_BAD_REQUEST(R.string.error_login_bad_request),
    LOGIN_UNAUTHORIZED(R.string.error_login_unauthorized),
    LOGIN_RATE_LIMITED(R.string.error_login_rate_limited),
    LOGIN_FAILED(R.string.error_login_failed),
    REQUEST_TIMED_OUT(R.string.error_request_timed_out),
    CONNECTION_FAILED(R.string.error_connection_failed),
    INVALID_RESPONSE(R.string.error_invalid_response),
    SERVICE_NOT_CONFIGURED(R.string.error_service_not_configured),
    REQUEST_FAILED(R.string.error_request_failed),
    RECOVERY_UNAVAILABLE(R.string.recovery_unavailable)
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val repository: AuthRepository,
    private val connectivity: ConnectivityRestorationEvents = ConnectivityRestorationEvents(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = mutableState.asStateFlow()
    val session: StateFlow<SessionUser?> = repository.session

    init {
        restoreSession()
        viewModelScope.launch {
            connectivity.events.collect {
                if (mutableState.value.requiresOnlineVerification) retryRestoreSession()
            }
        }
    }

    fun retryRestoreSession() {
        if (mutableState.value.isInitialized && mutableState.value.canRetryRestore) restoreSession()
    }

    private fun restoreSession() {
        mutableState.value = mutableState.value.copy(
            isInitialized = false,
            canRetryRestore = false,
            requiresOnlineVerification = false,
            message = null,
            isError = false
        )
        viewModelScope.launch {
            try {
                if (repository.restoreSession() == null && connectivity.isKnownOffline()) {
                    mutableState.value = mutableState.value.copy(
                        canRetryRestore = true,
                        requiresOnlineVerification = true,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val canRetry = failure.isRetryableSessionRestoreFailure()
                mutableState.value = mutableState.value.copy(
                    message = failure.toLoginUiMessage(),
                    isError = true,
                    canRetryRestore = canRetry,
                    requiresOnlineVerification = canRetry,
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
            message = null,
            isError = false
        )
    }

    fun submit() {
        val current = mutableState.value
        if (current.isLoading) return
        val normalizedEmail = current.email.trim()
        when (LoginInputValidator.validate(normalizedEmail, current.password)) {
            LoginInputError.INVALID_EMAIL -> {
                mutableState.value = current.copy(message = LoginUiMessage.INVALID_EMAIL, isError = true)
                return
            }
            LoginInputError.PASSWORD_TOO_SHORT -> {
                mutableState.value = current.copy(message = LoginUiMessage.PASSWORD_TOO_SHORT, isError = true)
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

internal fun Exception.toLoginUiMessage(): LoginUiMessage = when (this) {
    is ApiFailure.Http -> when (statusCode) {
        400 -> LoginUiMessage.LOGIN_BAD_REQUEST
        401 -> LoginUiMessage.LOGIN_UNAUTHORIZED
        429 -> LoginUiMessage.LOGIN_RATE_LIMITED
        else -> LoginUiMessage.LOGIN_FAILED
    }
    is ApiFailure.Transport -> if (cause is SocketTimeoutException) {
        LoginUiMessage.REQUEST_TIMED_OUT
    } else {
        LoginUiMessage.CONNECTION_FAILED
    }
    ApiFailure.InvalidResponse -> LoginUiMessage.INVALID_RESPONSE
    ApiFailure.NotConfigured -> LoginUiMessage.SERVICE_NOT_CONFIGURED
    else -> LoginUiMessage.REQUEST_FAILED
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
