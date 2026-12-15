package com.wokant.luminostudy.features.guardian.progress.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.progress.domain.*
import com.wokant.luminostudy.network.ApiFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface GuardianProgressUiState {
    data object Hidden : GuardianProgressUiState
    data object Loading : GuardianProgressUiState
    data object Empty : GuardianProgressUiState
    data object ConnectionRequired : GuardianProgressUiState
    data object Error : GuardianProgressUiState
    data class Content(val data: GuardianProgressData) : GuardianProgressUiState
}

abstract class GuardianProgressViewModel(private val repository: GuardianProgressRepository,
    val feature: GuardianProgressFeature) : ViewModel() {
    private val mutableState = MutableStateFlow<GuardianProgressUiState>(GuardianProgressUiState.Hidden)
    val state = mutableState.asStateFlow()
    private val generation = AtomicLong()
    private var request: Job? = null
    private var scope: Scope? = null

    fun load(userId: String, schoolId: String, studentId: String, academicYearId: String, periodId: String? = null) {
        clear()
        if (listOf(userId, schoolId, studentId, academicYearId).any(String::isBlank)) {
            mutableState.value = GuardianProgressUiState.Error
            return
        }
        val current = Scope(userId, schoolId, studentId, academicYearId, periodId)
        scope = current
        val version = generation.get()
        mutableState.value = GuardianProgressUiState.Loading
        request = viewModelScope.launch {
            try {
                val data = repository.load(feature, schoolId, studentId, academicYearId, periodId)
                if (scope != current || generation.get() != version) return@launch
                if (data.studentId != studentId || data.academicYearId != academicYearId || !data.matches(feature)) {
                    mutableState.value = GuardianProgressUiState.Error
                    return@launch
                }
                mutableState.value = if (data.isEmpty()) GuardianProgressUiState.Empty else GuardianProgressUiState.Content(data)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: ApiFailure.Transport) {
                if (scope == current && generation.get() == version) mutableState.value = GuardianProgressUiState.ConnectionRequired
            } catch (_: Exception) {
                if (scope == current && generation.get() == version) mutableState.value = GuardianProgressUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String, studentId: String, academicYearId: String, periodId: String? = null): GuardianProgressUiState =
        if (scope == Scope(userId, schoolId, studentId, academicYearId, periodId)) mutableState.value else GuardianProgressUiState.Hidden

    fun clear() {
        generation.incrementAndGet()
        request?.cancel()
        request = null
        scope = null
        mutableState.value = GuardianProgressUiState.Hidden
    }

    private data class Scope(val userId: String, val schoolId: String, val studentId: String, val yearId: String, val periodId: String?)
}

@HiltViewModel class GuardianGradesViewModel @Inject constructor(repository: GuardianProgressRepository) :
    GuardianProgressViewModel(repository, GuardianProgressFeature.GRADES)
@HiltViewModel class GuardianAttendanceViewModel @Inject constructor(repository: GuardianProgressRepository) :
    GuardianProgressViewModel(repository, GuardianProgressFeature.ATTENDANCE)
@HiltViewModel class GuardianProgressOverviewViewModel @Inject constructor(repository: GuardianProgressRepository) :
    GuardianProgressViewModel(repository, GuardianProgressFeature.PROGRESS)

private fun GuardianProgressData.matches(feature: GuardianProgressFeature): Boolean = when (feature) {
    GuardianProgressFeature.GRADES -> this is GuardianProgressData.Grades
    GuardianProgressFeature.ATTENDANCE -> this is GuardianProgressData.Attendance
    GuardianProgressFeature.PROGRESS -> this is GuardianProgressData.Progress
}

private fun GuardianProgressData.isEmpty(): Boolean = when (this) {
    is GuardianProgressData.Grades -> periods.isEmpty() && items.isEmpty() && summary.isEmpty()
    is GuardianProgressData.Attendance -> periods.isEmpty() && items.isEmpty() && summary.all { it.count == 0 }
    is GuardianProgressData.Progress -> grades.isEmpty() && attendance.all { it.count == 0 } && tasks.total == 0
}
