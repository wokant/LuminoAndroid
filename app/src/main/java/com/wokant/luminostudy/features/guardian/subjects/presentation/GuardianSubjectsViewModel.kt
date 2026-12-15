package com.wokant.luminostudy.features.guardian.subjects.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubject
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectsRepository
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

sealed interface GuardianSubjectsUiState {
    data object Hidden : GuardianSubjectsUiState
    data object Loading : GuardianSubjectsUiState
    data class Content(val items: List<GuardianSubject>) : GuardianSubjectsUiState
    data object Empty : GuardianSubjectsUiState
    data object ConnectionRequired : GuardianSubjectsUiState
    data object Error : GuardianSubjectsUiState
}

@HiltViewModel
class GuardianSubjectsViewModel @Inject constructor(private val repository: GuardianSubjectsRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<GuardianSubjectsUiState>(GuardianSubjectsUiState.Hidden)
    val state = mutableState.asStateFlow()
    private val generation = AtomicLong()
    private var request: Job? = null
    private var scope: Scope? = null

    fun load(userId: String, schoolId: String, studentId: String, academicYearId: String) {
        clear()
        val current = Scope(userId, schoolId, studentId, academicYearId)
        scope = current
        val requestGeneration = generation.incrementAndGet()
        mutableState.value = GuardianSubjectsUiState.Loading
        request = viewModelScope.launch {
            try {
                val items = repository.load(schoolId, studentId, academicYearId)
                if (!isCurrent(current, requestGeneration)) return@launch
                mutableState.value = if (items.isEmpty()) GuardianSubjectsUiState.Empty else GuardianSubjectsUiState.Content(items)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ApiFailure.Transport) {
                if (isCurrent(current, requestGeneration)) mutableState.value =
                    if (failure.original is SocketTimeoutException) GuardianSubjectsUiState.Error else GuardianSubjectsUiState.ConnectionRequired
            } catch (_: Exception) {
                if (isCurrent(current, requestGeneration)) mutableState.value = GuardianSubjectsUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String, studentId: String, academicYearId: String): GuardianSubjectsUiState =
        if (scope == Scope(userId, schoolId, studentId, academicYearId)) mutableState.value else GuardianSubjectsUiState.Hidden

    fun clear() {
        generation.incrementAndGet()
        request?.cancel()
        request = null
        scope = null
        mutableState.value = GuardianSubjectsUiState.Hidden
    }

    private fun isCurrent(expected: Scope, requestGeneration: Long) = generation.get() == requestGeneration && scope == expected
    private data class Scope(val userId: String, val schoolId: String, val studentId: String, val academicYearId: String)
}
