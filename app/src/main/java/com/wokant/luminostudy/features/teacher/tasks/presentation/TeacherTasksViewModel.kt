package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTask
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTasksRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TeacherTasksScope(val userId: String, val schoolId: String, val assignmentId: String, val generation: String)
sealed interface TeacherTasksState {
    data object Loading : TeacherTasksState
    data class ListContent(val tasks: List<TeacherTask>) : TeacherTasksState
    data class Detail(val task: TeacherTask) : TeacherTasksState
    data object ConnectionRequired : TeacherTasksState
    data object Error : TeacherTasksState
}

@HiltViewModel
class TeacherTasksViewModel @Inject constructor(private val repository: TeacherTasksRepository) : ViewModel() {
    val grading = TeacherTaskGradeModel(repository) { block -> viewModelScope.launch { block() } }
    val submissions = TeacherTaskSubmissionsModel(repository) { block -> viewModelScope.launch { block() } }
    val authoring = TeacherTaskAuthoringModel(repository) { block -> viewModelScope.launch { block() } }
    private val mutableState = MutableStateFlow<TeacherTasksState>(TeacherTasksState.Loading)
    val state = mutableState.asStateFlow()
    private var scope: TeacherTasksScope? = null
    private var generation = 0L
    private var job: Job? = null

    fun stateFor(request: TeacherTasksScope, observed: TeacherTasksState = state.value) =
        if (scope == request) observed else TeacherTasksState.Loading

    fun load(request: TeacherTasksScope, taskId: String? = null) {
        clear()
        scope = request
        val current = generation
        job = viewModelScope.launch {
            try {
                val result = if (taskId == null) TeacherTasksState.ListContent(repository.list(request.schoolId, request.assignmentId))
                    else TeacherTasksState.Detail(repository.detail(request.schoolId, request.assignmentId, taskId))
                if (generation == current) mutableState.value = result
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: java.io.IOException) { if (generation == current) mutableState.value = TeacherTasksState.ConnectionRequired }
            catch (_: Exception) { if (generation == current) mutableState.value = TeacherTasksState.Error }
        }
    }

    fun clear() {
        grading.clear()
        submissions.clear()
        authoring.clear()
        generation++
        job?.cancel()
        job = null
        scope = null
        mutableState.value = TeacherTasksState.Loading
    }
}
