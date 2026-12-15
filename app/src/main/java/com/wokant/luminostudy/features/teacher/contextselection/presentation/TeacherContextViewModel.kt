package com.wokant.luminostudy.features.teacher.contextselection.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherAssignment
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherContextRepository
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface TeacherContextUiState {
    data object Hidden : TeacherContextUiState
    data object Loading : TeacherContextUiState
    data class Content(val assignments: List<TeacherAssignment>, val selectedId: String? = null) : TeacherContextUiState
    data object Empty : TeacherContextUiState
    data object ConnectionRequired : TeacherContextUiState
    data object Error : TeacherContextUiState
}

@HiltViewModel
class TeacherContextViewModel @Inject constructor(private val repository: TeacherContextRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<TeacherContextUiState>(TeacherContextUiState.Hidden)
    val state = mutableState.asStateFlow()
    private var generation = 0L
    private var loadJob: Job? = null
    private var scope: Pair<String, String>? = null

    fun load(userId: String, schoolId: String) {
        clear()
        if (userId.isBlank() || schoolId.isBlank()) {
            mutableState.value = TeacherContextUiState.Error
            return
        }
        scope = userId to schoolId
        val request = generation
        mutableState.value = TeacherContextUiState.Loading
        loadJob = viewModelScope.launch {
            try {
                val assignments = repository.load(schoolId)
                if (generation != request) return@launch
                mutableState.value = if (assignments.isEmpty()) TeacherContextUiState.Empty
                else TeacherContextUiState.Content(assignments)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ApiFailure.Transport) {
                if (generation == request) mutableState.value = TeacherContextUiState.ConnectionRequired
            } catch (_: Exception) {
                if (generation == request) mutableState.value = TeacherContextUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String): TeacherContextUiState =
        if (scope == userId to schoolId) mutableState.value else TeacherContextUiState.Hidden

    fun select(id: String) {
        val content = mutableState.value as? TeacherContextUiState.Content ?: return
        if (content.assignments.any { it.id == id }) mutableState.value = content.copy(selectedId = id)
    }

    fun clearSelection() {
        val content = mutableState.value as? TeacherContextUiState.Content ?: return
        mutableState.value = content.copy(selectedId = null)
    }

    fun clear() {
        generation++
        loadJob?.cancel()
        loadJob = null
        scope = null
        mutableState.value = TeacherContextUiState.Hidden
    }
}
