package com.wokant.luminostudy.features.student.schedule.presentation

import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFailureMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Owns schedule presentation state, offline snapshot loading, and request cancellation. */
internal class StudentSchedulePresenter(
    private val loadStudentDashboard: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents,
    private val scope: CoroutineScope,
    private val needsOnlineVerification: () -> Boolean,
    private val isCurrentContext: (MobileContext, String?) -> Boolean,
) {
    private val mutableState = MutableStateFlow<StudentScheduleUiState>(StudentScheduleUiState.Idle)
    val state: StateFlow<StudentScheduleUiState> = mutableState.asStateFlow()

    private var activeContext: Pair<MobileContext, String?>? = null
    private var requestKey: Pair<MobileContext, String?>? = null
    private var requestJob: Job? = null
    private var displayAuthorizationJob: Job? = null

    fun clear() {
        requestJob?.cancel(); requestJob = null
        displayAuthorizationJob?.cancel(); displayAuthorizationJob = null
        requestKey = null
        activeContext = null
        mutableState.value = StudentScheduleUiState.Idle
    }

    fun load(context: MobileContext, sessionUserId: String?, storedOnly: Boolean = needsOnlineVerification()) {
        val key = context to sessionUserId
        activeContext = key
        if (requestJob?.isActive == true && requestKey == key) return
        requestJob?.cancel()
        displayAuthorizationJob?.cancel(); displayAuthorizationJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentScheduleUiState.Idle
            return
        }
        requestKey = key
        requestJob = scope.launch {
            mutableState.value = StudentScheduleUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                val request = StudentDashboardContext(context.schoolId)
                val result = if (storedOnly) {
                    loadStudentDashboard.readStoredSchedule(request)?.let { Result.success(it) }
                        ?: Result.failure(StudentDashboardException(StudentDashboardFailure.NetworkUnavailable))
                } else loadStudentDashboard.loadScheduleSnapshot(request)
                result.fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        if (!isCurrentContext(context, sessionUserId)) return@fold
                        val status = snapshot.status
                        val authorization = status.displayAuthorization
                        mutableState.value = when {
                            (status.offline && authorization?.isValid() != true) ||
                                (!status.offline && needsOnlineVerification()) -> StudentScheduleUiState.NetworkUnavailable
                            snapshot.value.isEmpty() -> StudentScheduleUiState.Empty
                            else -> StudentScheduleUiState.Success(snapshot.value, status)
                        }
                        if (authorization != null && mutableState.value is StudentScheduleUiState.Success) {
                            displayAuthorizationJob = scope.launch {
                                authorization.awaitEnd()
                                recheckAuthorization()
                            }
                        }
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        if (isCurrentContext(context, sessionUserId)) {
                            mutableState.value = StudentDashboardFailureMapper.schedule(failure)
                        }
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                if (isCurrentContext(context, sessionUserId)) mutableState.value = StudentScheduleUiState.RequestFailed
            } finally {
                if (requestKey == key) requestKey = null
            }
        }
    }

    fun onNetworkLoss(context: MobileContext, sessionUserId: String?) {
        if (activeContext?.first != context || state.value == StudentScheduleUiState.Idle) return
        if ((state.value as? StudentScheduleUiState.Success)?.snapshotStatus?.offline != true) {
            requestJob?.cancel()
            mutableState.value = StudentScheduleUiState.NetworkUnavailable
            load(context, sessionUserId, storedOnly = true)
        }
    }

    fun recheckAuthorization() {
        val snapshot = (state.value as? StudentScheduleUiState.Success)?.snapshotStatus ?: return
        if (snapshot.offline && snapshot.displayAuthorization?.isValid() != true) {
            displayAuthorizationJob?.cancel(); displayAuthorizationJob = null
            mutableState.value = StudentScheduleUiState.NetworkUnavailable
        }
    }
}
