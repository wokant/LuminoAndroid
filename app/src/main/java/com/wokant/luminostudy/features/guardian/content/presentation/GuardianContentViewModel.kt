package com.wokant.luminostudy.features.guardian.content.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.content.domain.*
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface GuardianContentUiState {
    data object Hidden : GuardianContentUiState
    data object Loading : GuardianContentUiState
    data object Empty : GuardianContentUiState
    data object ConnectionRequired : GuardianContentUiState
    data object Error : GuardianContentUiState
    data class Content(val data: GuardianContentData) : GuardianContentUiState
}

abstract class GuardianContentViewModel(private val repository: GuardianContentRepository, val feature: GuardianContentFeature) : ViewModel() {
    private val mutableState = MutableStateFlow<GuardianContentUiState>(GuardianContentUiState.Hidden)
    val state = mutableState.asStateFlow()
    private val generation = AtomicLong()
    private var request: Job? = null
    private var scope: Scope? = null

    fun load(userId: String, schoolId: String, studentId: String, academicYearId: String) {
        clear()
        if (listOf(userId, schoolId, studentId, academicYearId).any(String::isBlank)) {
            mutableState.value = GuardianContentUiState.Error
            return
        }
        val current = Scope(userId, schoolId, studentId, academicYearId)
        scope = current
        val version = generation.get()
        mutableState.value = GuardianContentUiState.Loading
        request = viewModelScope.launch {
            try {
                val data = repository.load(feature, schoolId, studentId, academicYearId)
                if (scope != current || generation.get() != version) return@launch
                if (data.studentId != studentId || data.academicYearId != academicYearId || !data.matches(feature)) {
                    mutableState.value = GuardianContentUiState.Error
                    return@launch
                }
                mutableState.value = if (data.isEmpty()) GuardianContentUiState.Empty else GuardianContentUiState.Content(data)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: ApiFailure.Transport) {
                if (scope == current && generation.get() == version) mutableState.value = GuardianContentUiState.ConnectionRequired
            } catch (_: Exception) {
                if (scope == current && generation.get() == version) mutableState.value = GuardianContentUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String, studentId: String, academicYearId: String): GuardianContentUiState =
        if (scope == Scope(userId, schoolId, studentId, academicYearId)) mutableState.value else GuardianContentUiState.Hidden

    suspend fun taskResult(userId: String, schoolId: String, studentId: String, academicYearId: String, taskId: String): GuardianTaskResult {
        val current = Scope(userId, schoolId, studentId, academicYearId)
        val version = generation.get()
        if (feature != GuardianContentFeature.TASKS || scope != current) throw CancellationException()
        val result = repository.loadTaskResult(schoolId, studentId, academicYearId, taskId)
        if (scope != current || generation.get() != version || result.id != taskId) throw CancellationException()
        return result
    }

    fun clear() {
        generation.incrementAndGet()
        request?.cancel()
        request = null
        scope = null
        mutableState.value = GuardianContentUiState.Hidden
    }

    private data class Scope(val userId: String, val schoolId: String, val studentId: String, val academicYearId: String)
}

@HiltViewModel class GuardianTasksViewModel @Inject constructor(repository: GuardianContentRepository) :
    GuardianContentViewModel(repository, GuardianContentFeature.TASKS)
@HiltViewModel class GuardianNewsViewModel @Inject constructor(repository: GuardianContentRepository) :
    GuardianContentViewModel(repository, GuardianContentFeature.NEWS)
@HiltViewModel class GuardianEventsViewModel @Inject constructor(repository: GuardianContentRepository) :
    GuardianContentViewModel(repository, GuardianContentFeature.EVENTS)

private fun GuardianContentData.matches(feature: GuardianContentFeature) = when (feature) {
    GuardianContentFeature.TASKS -> this is GuardianContentData.Tasks
    GuardianContentFeature.NEWS -> this is GuardianContentData.News
    GuardianContentFeature.EVENTS -> this is GuardianContentData.Events
}
private fun GuardianContentData.isEmpty() = when (this) {
    is GuardianContentData.Tasks -> items.isEmpty()
    is GuardianContentData.News -> items.isEmpty()
    is GuardianContentData.Events -> items.isEmpty()
}
