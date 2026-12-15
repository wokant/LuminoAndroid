package com.wokant.luminostudy.features.teacher.studentsschedule.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherAcademicRepository
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherScheduleEntry
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherStudent
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class TeacherAcademicPage { STUDENTS, SCHEDULE }
data class TeacherAcademicScope(val userId: String, val schoolId: String, val assignmentId: String, val yearId: String, val page: TeacherAcademicPage)
sealed interface TeacherAcademicState {
    data object Loading : TeacherAcademicState
    data class Students(val students: List<TeacherStudent>) : TeacherAcademicState
    data class Schedule(val entries: List<TeacherScheduleEntry>) : TeacherAcademicState
    data object ConnectionRequired : TeacherAcademicState
    data object Error : TeacherAcademicState
}

@HiltViewModel
class TeacherAcademicViewModel @Inject constructor(private val repository: TeacherAcademicRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<TeacherAcademicState>(TeacherAcademicState.Loading)
    val state = mutableState.asStateFlow()
    private var scope: TeacherAcademicScope? = null
    private var generation = 0L
    private var job: Job? = null

    fun load(request: TeacherAcademicScope) {
        clear()
        if (request.userId.isBlank() || request.schoolId.isBlank() || request.assignmentId.isBlank()) {
            mutableState.value = TeacherAcademicState.Error
            return
        }
        scope = request
        val current = generation
        job = viewModelScope.launch {
            try {
                val result = when (request.page) {
                    TeacherAcademicPage.STUDENTS -> TeacherAcademicState.Students(repository.students(request.schoolId, request.assignmentId))
                    TeacherAcademicPage.SCHEDULE -> TeacherAcademicState.Schedule(repository.schedule(request.schoolId, request.assignmentId, request.yearId))
                }
                if (generation == current) mutableState.value = result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ApiFailure.Transport) {
                if (generation == current) mutableState.value = TeacherAcademicState.ConnectionRequired
            } catch (_: Exception) {
                if (generation == current) mutableState.value = TeacherAcademicState.Error
            }
        }
    }

    fun stateFor(request: TeacherAcademicScope, observed: TeacherAcademicState = state.value): TeacherAcademicState =
        if (scope == request) observed else TeacherAcademicState.Loading

    fun clear() {
        generation++
        job?.cancel()
        job = null
        scope = null
        mutableState.value = TeacherAcademicState.Loading
    }
}
