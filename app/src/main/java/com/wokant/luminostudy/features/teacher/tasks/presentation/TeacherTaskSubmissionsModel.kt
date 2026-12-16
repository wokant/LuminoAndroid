package com.wokant.luminostudy.features.teacher.tasks.presentation

import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTaskSubmission
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTasksRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SubmissionState {
    data object Loading : SubmissionState
    data class Content(val rows: List<TeacherTaskSubmission>) : SubmissionState
    data object ConnectionRequired : SubmissionState
    data object Error : SubmissionState
}

class TeacherTaskSubmissionsModel(
    private val repository: TeacherTasksRepository,
    private val launch: (suspend () -> Unit) -> Job,
) {
    private val mutableState = MutableStateFlow<SubmissionState>(SubmissionState.Loading)
    val state = mutableState.asStateFlow()
    private var scope: TeacherTasksScope? = null
    private var taskId: String? = null
    private var generation = 0L
    private var job: Job? = null

    fun stateFor(scope: TeacherTasksScope, taskId: String, observed: SubmissionState = state.value) =
        if (this.scope == scope && this.taskId == taskId) observed else SubmissionState.Loading

    fun load(request: TeacherTasksScope, id: String) {
        clear()
        scope = request
        taskId = id
        val current = generation
        job = launch {
            try {
                val rows = repository.submissions(request.schoolId, request.assignmentId, id)
                if (generation == current) mutableState.value = SubmissionState.Content(rows)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: java.io.IOException) { if (generation == current) mutableState.value = SubmissionState.ConnectionRequired }
            catch (_: Exception) { if (generation == current) mutableState.value = SubmissionState.Error }
        }
    }

    fun clear() {
        generation++
        job?.cancel()
        job = null
        scope = null
        taskId = null
        mutableState.value = SubmissionState.Loading
    }
}
