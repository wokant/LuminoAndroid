package com.wokant.luminostudy.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.offline.OfflineSnapshotStore
import com.wokant.luminostudy.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicLong

sealed interface MobileContextUiState {
    data object Loading : MobileContextUiState
    data object SignedOut : MobileContextUiState
    data class Institutions(val user: SessionUser, val options: List<SchoolMembership>) : MobileContextUiState
    data class Roles(val user: SessionUser, val institution: SchoolMembership) : MobileContextUiState
    data class Portal(val user: SessionUser, val context: MobileContext) : MobileContextUiState
    data object NoAuthorizedContext : MobileContextUiState
    data class ConnectionError(val message: ContextUiMessage) : MobileContextUiState
}

enum class ContextUiMessage(val resourceId: Int) {
    REQUEST_TIMED_OUT(R.string.error_request_timed_out),
    CONNECTION_FAILED(R.string.error_connection_failed),
    SESSION_EXPIRED(R.string.error_session_expired),
    CONTEXT_FORBIDDEN(R.string.error_context_forbidden),
    ACCESS_CHECK_FAILED(R.string.error_access_check_failed),
    INVALID_RESPONSE(R.string.error_context_invalid_response),
    SERVICE_NOT_CONFIGURED(R.string.error_service_not_configured),
    REQUEST_FAILED(R.string.error_request_failed)
}

/** Coordinates locally selected navigation context; the backend remains the authorization authority. */
@HiltViewModel
class MobileContextViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val contextStore: MobileContextStore,
    private val offlineSnapshotStore: OfflineSnapshotStore? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow<MobileContextUiState>(MobileContextUiState.Loading)
    val state: StateFlow<MobileContextUiState> = mutableState.asStateFlow()
    private val generation = AtomicLong(0)
    private var currentUserId: String? = null
    private var selectionJob: Job? = null
    private var lastChosenContext: Pair<String, MobileContext>? = null

    init {
        viewModelScope.launch {
            authRepository.session.collectLatest { user ->
                val requestGeneration = generation.incrementAndGet()
                selectionJob?.cancel()
                if (user == null) {
                    val previousUserId = currentUserId
                    currentUserId = null
                    if (previousUserId != null) {
                        offlineSnapshotStore?.blockAfterContextChange()
                        contextStore.clear()
                        selectionJob = viewModelScope.launch {
                            runCatching { offlineSnapshotStore?.invalidateAll() }
                        }
                        lastChosenContext = null
                    }
                    mutableState.value = MobileContextUiState.SignedOut
                } else {
                    currentUserId = user.id
                    restoreOrChoose(user, requestGeneration)
                }
            }
        }
    }

    fun chooseInstitution(schoolId: String) {
        val current = mutableState.value as? MobileContextUiState.Institutions ?: return
        if (current.options.none { it.schoolId == schoolId }) return
        refreshAndApply { freshUser, requestGeneration ->
            val institution = freshUser.membership(schoolId)
            when {
                institution == null -> chooseFromFreshProfile(freshUser, requestGeneration)
                institution.roles.isEmpty() -> mutableState.value = MobileContextUiState.NoAuthorizedContext
                institution.roles.size == 1 -> persistAndOpen(
                    freshUser,
                    MobileContext(schoolId, institution.roles.single()),
                    requestGeneration
                )
                else -> mutableState.value = MobileContextUiState.Roles(freshUser, institution)
            }
        }
    }

    fun chooseRole(role: MobileRole) {
        val current = mutableState.value as? MobileContextUiState.Roles ?: return
        if (role !in current.institution.roles) return
        refreshAndApply { freshUser, requestGeneration ->
            val context = MobileContext(current.institution.schoolId, role)
            if (freshUser.allows(context)) {
                persistAndOpen(freshUser, context, requestGeneration)
            } else {
                chooseFromFreshProfile(freshUser, requestGeneration)
            }
        }
    }

    fun changeInstitution() = refreshThenSelect()

    fun changeRole() {
        val current = mutableState.value as? MobileContextUiState.Portal ?: return
        refreshAndApply { freshUser, requestGeneration ->
            val membership = freshUser.membership(current.context.schoolId)
            when {
                membership == null -> chooseFromFreshProfile(freshUser, requestGeneration)
                membership.roles.isEmpty() -> mutableState.value = MobileContextUiState.NoAuthorizedContext
                membership.roles.size == 1 -> persistAndOpen(
                    freshUser,
                    MobileContext(current.context.schoolId, membership.roles.single()),
                    requestGeneration
                )
                else -> mutableState.value = MobileContextUiState.Roles(freshUser, membership)
            }
        }
    }

    fun retry() = refreshThenSelect()

    private fun refreshThenSelect() {
        refreshAndApply { freshUser, requestGeneration -> chooseFromFreshProfile(freshUser, requestGeneration) }
    }

    private fun refreshAndApply(onFreshProfile: (SessionUser, Long) -> Unit) {
        val requestGeneration = generation.incrementAndGet()
        selectionJob?.cancel()
        offlineSnapshotStore?.blockAfterContextChange()
        contextStore.clear()
        mutableState.value = MobileContextUiState.Loading
        selectionJob = viewModelScope.launch {
            try {
                val freshUser = authRepository.refreshProfile()
                if (generation.get() != requestGeneration || currentUserId != freshUser.id) return@launch
                currentUserId = freshUser.id
                onFreshProfile(freshUser, requestGeneration)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation.get() == requestGeneration) {
                    mutableState.value = MobileContextUiState.ConnectionError(failure.toContextUiMessage())
                }
            }
        }
    }

    private suspend fun restoreOrChoose(user: SessionUser, requestGeneration: Long) {
        if (generation.get() != requestGeneration || currentUserId != user.id) return
        val saved = contextStore.read(user.id)
        if (saved != null && user.allows(saved)) {
            lastChosenContext = user.id to saved
            mutableState.value = MobileContextUiState.Portal(user, saved)
        } else {
            if (saved != null) {
                lastChosenContext = user.id to saved
                contextStore.clear()
            }
            chooseFromFreshProfile(user, requestGeneration)
        }
    }

    private fun chooseFromFreshProfile(
        user: SessionUser,
        requestGeneration: Long
    ) {
        if (generation.get() != requestGeneration || currentUserId != user.id) return
        val institutions = user.memberships.filter { it.roles.isNotEmpty() }
        when {
            institutions.isEmpty() -> mutableState.value = MobileContextUiState.NoAuthorizedContext
            institutions.size > 1 -> mutableState.value = MobileContextUiState.Institutions(user, institutions)
            else -> chooseSingleInstitution(user, institutions.single(), requestGeneration)
        }
    }

    private fun chooseSingleInstitution(
        user: SessionUser,
        institution: SchoolMembership,
        requestGeneration: Long
    ) {
        when (institution.roles.size) {
            0 -> mutableState.value = MobileContextUiState.NoAuthorizedContext
            1 -> persistAndOpen(
                user,
                MobileContext(institution.schoolId, institution.roles.single()),
                requestGeneration
            )
            else -> mutableState.value = MobileContextUiState.Roles(user, institution)
        }
    }

    private fun persistAndOpen(user: SessionUser, context: MobileContext, requestGeneration: Long) {
        if (generation.get() != requestGeneration || currentUserId != user.id || !user.allows(context)) return
        val selected = user.id to context
        if (lastChosenContext != null && lastChosenContext != selected) {
            offlineSnapshotStore?.blockAfterContextChange()
            selectionJob = viewModelScope.launch {
                runCatching { offlineSnapshotStore?.invalidateAll() }
                if (generation.get() != requestGeneration || currentUserId != user.id || !user.allows(context)) return@launch
                contextStore.write(user.id, context)
                lastChosenContext = selected
                mutableState.value = MobileContextUiState.Portal(user, context)
            }
            return
        }
        contextStore.write(user.id, context)
        lastChosenContext = selected
        mutableState.value = MobileContextUiState.Portal(user, context)
    }
}

private fun Exception.toContextUiMessage(): ContextUiMessage = when (this) {
    is ApiFailure.Transport -> if (cause is SocketTimeoutException) {
        ContextUiMessage.REQUEST_TIMED_OUT
    } else {
        ContextUiMessage.CONNECTION_FAILED
    }
    is ApiFailure.Http -> when (statusCode) {
        401 -> ContextUiMessage.SESSION_EXPIRED
        403 -> ContextUiMessage.CONTEXT_FORBIDDEN
        else -> ContextUiMessage.ACCESS_CHECK_FAILED
    }
    ApiFailure.InvalidResponse -> ContextUiMessage.INVALID_RESPONSE
    ApiFailure.NotConfigured -> ContextUiMessage.SERVICE_NOT_CONFIGURED
    else -> ContextUiMessage.REQUEST_FAILED
}
