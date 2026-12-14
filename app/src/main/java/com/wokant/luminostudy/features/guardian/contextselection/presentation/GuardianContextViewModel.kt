package com.wokant.luminostudy.features.guardian.contextselection.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianContextRepository
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianMobileContext
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.SocketTimeoutException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

sealed interface GuardianContextUiState {
    data object Hidden : GuardianContextUiState
    data object Loading : GuardianContextUiState
    data class Content(val context: GuardianMobileContext, val selectedChildId: String? = null) : GuardianContextUiState
    data object Empty : GuardianContextUiState
    data object ConnectionRequired : GuardianContextUiState
    data object Error : GuardianContextUiState
}

@HiltViewModel
class GuardianContextViewModel @Inject constructor(
    private val repository: GuardianContextRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow<GuardianContextUiState>(GuardianContextUiState.Hidden)
    val state = mutableState.asStateFlow()
    private val generation = AtomicLong()
    private var loadJob: Job? = null
    private var activeUserId: String? = null
    private var activeSchoolId: String? = null

    fun load(userId: String, schoolId: String) {
        activeUserId = userId
        activeSchoolId = schoolId
        val requestGeneration = generation.incrementAndGet()
        loadJob?.cancel()
        mutableState.value = GuardianContextUiState.Loading
        loadJob = viewModelScope.launch {
            try {
                val context = repository.load(schoolId)
                if (!isCurrentScope(userId, schoolId, requestGeneration)) return@launch
                mutableState.value = if (context.children.isEmpty()) GuardianContextUiState.Empty
                else GuardianContextUiState.Content(context)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ApiFailure.Transport) {
                if (isCurrentScope(userId, schoolId, requestGeneration)) {
                    mutableState.value = if (failure.cause is SocketTimeoutException) GuardianContextUiState.Error
                    else GuardianContextUiState.ConnectionRequired
                }
            } catch (_: Exception) {
                if (isCurrentScope(userId, schoolId, requestGeneration)) mutableState.value = GuardianContextUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String): GuardianContextUiState =
        if (activeUserId == userId && activeSchoolId == schoolId) mutableState.value
        else GuardianContextUiState.Hidden

    private fun isCurrentScope(userId: String, schoolId: String, requestGeneration: Long): Boolean =
        generation.get() == requestGeneration && activeUserId == userId && activeSchoolId == schoolId

    fun selectChild(child: GuardianChild) {
        val content = mutableState.value as? GuardianContextUiState.Content ?: return
        if (content.context.children.none { it.studentId == child.studentId }) return
        mutableState.value = content.copy(selectedChildId = child.studentId)
    }

    fun clearSelectedChild() {
        val content = mutableState.value as? GuardianContextUiState.Content ?: return
        mutableState.value = content.copy(selectedChildId = null)
    }

    fun clear() {
        generation.incrementAndGet()
        loadJob?.cancel()
        loadJob = null
        activeUserId = null
        activeSchoolId = null
        mutableState.value = GuardianContextUiState.Hidden
    }
}
