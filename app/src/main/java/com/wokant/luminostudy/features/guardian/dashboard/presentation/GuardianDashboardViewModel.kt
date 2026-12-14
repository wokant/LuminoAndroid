package com.wokant.luminostudy.features.guardian.dashboard.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardRepository
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianMobileDashboard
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

sealed interface GuardianDashboardUiState {
    data object Hidden : GuardianDashboardUiState
    data object Loading : GuardianDashboardUiState
    data class Content(val dashboard: GuardianMobileDashboard) : GuardianDashboardUiState
    data class Empty(val dashboard: GuardianMobileDashboard) : GuardianDashboardUiState
    data object ConnectionRequired : GuardianDashboardUiState
    data object Error : GuardianDashboardUiState
}

@HiltViewModel
class GuardianDashboardViewModel @Inject constructor(
    private val repository: GuardianDashboardRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow<GuardianDashboardUiState>(GuardianDashboardUiState.Hidden)
    val state = mutableState.asStateFlow()

    private val generation = AtomicLong()
    private var requestJob: Job? = null
    private var activeUserId: String? = null
    private var activeSchoolId: String? = null
    private var activeStudentId: String? = null

    fun load(userId: String, schoolId: String, studentId: String) {
        clear()
        activeUserId = userId
        activeSchoolId = schoolId
        activeStudentId = studentId
        val requestGeneration = generation.incrementAndGet()
        mutableState.value = GuardianDashboardUiState.Loading
        requestJob = viewModelScope.launch {
            try {
                val dashboard = repository.load(schoolId, studentId)
                if (!isCurrent(userId, schoolId, studentId, requestGeneration)) return@launch
                if (dashboard.student.studentId != studentId) {
                    mutableState.value = GuardianDashboardUiState.Error
                } else if (dashboard.enrollment == null) {
                    mutableState.value = GuardianDashboardUiState.Empty(dashboard)
                } else {
                    mutableState.value = GuardianDashboardUiState.Content(dashboard)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ApiFailure.Transport) {
                if (isCurrent(userId, schoolId, studentId, requestGeneration)) {
                    mutableState.value = if (failure.original is SocketTimeoutException) GuardianDashboardUiState.Error
                    else GuardianDashboardUiState.ConnectionRequired
                }
            } catch (_: Exception) {
                if (isCurrent(userId, schoolId, studentId, requestGeneration)) mutableState.value = GuardianDashboardUiState.Error
            }
        }
    }

    fun stateFor(userId: String, schoolId: String, studentId: String): GuardianDashboardUiState =
        if (activeUserId == userId && activeSchoolId == schoolId && activeStudentId == studentId) mutableState.value
        else GuardianDashboardUiState.Hidden

    fun clear() {
        generation.incrementAndGet()
        requestJob?.cancel()
        requestJob = null
        activeUserId = null
        activeSchoolId = null
        activeStudentId = null
        mutableState.value = GuardianDashboardUiState.Hidden
    }

    private fun isCurrent(userId: String, schoolId: String, studentId: String, requestGeneration: Long): Boolean =
        generation.get() == requestGeneration && activeUserId == userId && activeSchoolId == schoolId && activeStudentId == studentId
}
