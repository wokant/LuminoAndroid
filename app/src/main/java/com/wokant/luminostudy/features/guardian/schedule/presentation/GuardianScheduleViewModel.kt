package com.wokant.luminostudy.features.guardian.schedule.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleEntry
import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleRepository
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface GuardianScheduleUiState {
    data object Hidden : GuardianScheduleUiState
    data object Loading : GuardianScheduleUiState
    data class Content(val items: List<GuardianScheduleEntry>) : GuardianScheduleUiState
    data object Empty : GuardianScheduleUiState
    data object ConnectionRequired : GuardianScheduleUiState
    data object Error : GuardianScheduleUiState
}

@HiltViewModel
class GuardianScheduleViewModel @Inject constructor(private val repository: GuardianScheduleRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<GuardianScheduleUiState>(GuardianScheduleUiState.Hidden)
    val state = mutableState.asStateFlow()
    private val generation = AtomicLong()
    private var request: Job? = null
    private var scope: Scope? = null

    fun load(userId: String, schoolId: String, studentId: String, academicYearId: String) {
        clear()
        val current = Scope(userId, schoolId, studentId, academicYearId)
        scope = current
        val requestGeneration = generation.incrementAndGet()
        mutableState.value = GuardianScheduleUiState.Loading
        request = viewModelScope.launch {
            try {
                val items = repository.load(schoolId, studentId, academicYearId)
                if (!isCurrent(current, requestGeneration)) return@launch
                mutableState.value = if (items.isEmpty()) GuardianScheduleUiState.Empty else GuardianScheduleUiState.Content(items)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ApiFailure.Transport) {
                if (isCurrent(current, requestGeneration)) mutableState.value =
                    if (failure.original is SocketTimeoutException) GuardianScheduleUiState.Error else GuardianScheduleUiState.ConnectionRequired
            } catch (_: Exception) {
                if (isCurrent(current, requestGeneration)) mutableState.value = GuardianScheduleUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String, studentId: String, academicYearId: String): GuardianScheduleUiState =
        if (scope == Scope(userId, schoolId, studentId, academicYearId)) mutableState.value else GuardianScheduleUiState.Hidden

    fun clear() {
        generation.incrementAndGet()
        request?.cancel()
        request = null
        scope = null
        mutableState.value = GuardianScheduleUiState.Hidden
    }

    private fun isCurrent(expected: Scope, requestGeneration: Long) = generation.get() == requestGeneration && scope == expected
    private data class Scope(val userId: String, val schoolId: String, val studentId: String, val academicYearId: String)
}
