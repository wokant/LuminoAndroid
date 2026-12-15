package com.wokant.luminostudy.features.guardian.subjects.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetail
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetailRepository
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

sealed interface GuardianSubjectDetailUiState {
    data object Hidden : GuardianSubjectDetailUiState
    data object Loading : GuardianSubjectDetailUiState
    data class Content(val detail: GuardianSubjectDetail) : GuardianSubjectDetailUiState
    data class EmptySchedule(val detail: GuardianSubjectDetail) : GuardianSubjectDetailUiState
    data object ConnectionRequired : GuardianSubjectDetailUiState
    data object Error : GuardianSubjectDetailUiState
}

@HiltViewModel
class GuardianSubjectDetailViewModel @Inject constructor(
    private val repository: GuardianSubjectDetailRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow<GuardianSubjectDetailUiState>(GuardianSubjectDetailUiState.Hidden)
    val state = mutableState.asStateFlow()
    private val generation = AtomicLong()
    private var request: Job? = null
    private var scope: Scope? = null

    fun load(userId: String, schoolId: String, studentId: String, assignmentId: String, academicYearId: String) {
        clear()
        val current = Scope(userId, schoolId, studentId, assignmentId, academicYearId)
        scope = current
        val requestGeneration = generation.incrementAndGet()
        mutableState.value = GuardianSubjectDetailUiState.Loading
        request = viewModelScope.launch {
            try {
                val detail = repository.loadDetail(schoolId, studentId, assignmentId, academicYearId)
                if (!isCurrent(current, requestGeneration)) return@launch
                mutableState.value = if (detail.schedule.isEmpty()) GuardianSubjectDetailUiState.EmptySchedule(detail)
                else GuardianSubjectDetailUiState.Content(detail)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ApiFailure.Transport) {
                if (isCurrent(current, requestGeneration)) mutableState.value =
                    if (failure.original is SocketTimeoutException) GuardianSubjectDetailUiState.Error
                    else GuardianSubjectDetailUiState.ConnectionRequired
            } catch (_: Exception) {
                if (isCurrent(current, requestGeneration)) mutableState.value = GuardianSubjectDetailUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String, studentId: String, assignmentId: String, academicYearId: String) =
        if (scope == Scope(userId, schoolId, studentId, assignmentId, academicYearId)) mutableState.value
        else GuardianSubjectDetailUiState.Hidden

    fun clear() {
        generation.incrementAndGet()
        request?.cancel()
        request = null
        scope = null
        mutableState.value = GuardianSubjectDetailUiState.Hidden
    }

    private fun isCurrent(expected: Scope, requestGeneration: Long) = generation.get() == requestGeneration && scope == expected
    private data class Scope(val userId: String, val schoolId: String, val studentId: String, val assignmentId: String, val academicYearId: String)
}
