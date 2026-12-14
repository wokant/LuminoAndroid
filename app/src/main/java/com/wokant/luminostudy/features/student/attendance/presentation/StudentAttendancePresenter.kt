package com.wokant.luminostudy.features.student.attendance.presentation

import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFailureMapper
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Attendance-specific presentation state, filters, request lifecycle and offline authorization. */
internal class StudentAttendancePresenter(
    private val source: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents,
    private val scope: CoroutineScope,
    private val needsOnlineVerification: () -> Boolean,
) {
    private val mutableState = MutableStateFlow<StudentAttendanceUiState>(StudentAttendanceUiState.Idle)
    val state: StateFlow<StudentAttendanceUiState> = mutableState.asStateFlow()

    private var context: MobileContext? = null
    private var userId: String? = null
    private var activeFilters: StudentAttendanceFilters? = null
    private var requestJob: Job? = null
    private var requestKey: Triple<MobileContext, String?, StudentAttendanceFilters>? = null
    private var authorizationJob: Job? = null

    fun load(context: MobileContext, filters: StudentAttendanceFilters, userId: String?) {
        prepareContext(context, userId)
        activeFilters = filters
        val key = Triple(context, userId, filters)
        if (requestJob?.isActive == true && requestKey == key) return
        requestJob?.cancel()
        authorizationJob?.cancel()
        authorizationJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentAttendanceUiState.Idle
            return
        }
        if (needsOnlineVerification()) {
            mutableState.value = StudentAttendanceUiState.NetworkUnavailable
            return
        }
        requestKey = key
        requestJob = scope.launch {
            val current = mutableState.value
            val previousAttendance = when (current) {
                is StudentAttendanceUiState.Success -> current.attendance
                is StudentAttendanceUiState.Empty -> current.attendance
                is StudentAttendanceUiState.Loading -> current.previousAttendance
                else -> null
            }
            val previousStatus = when (current) {
                is StudentAttendanceUiState.Success -> current.snapshotStatus
                is StudentAttendanceUiState.Empty -> current.snapshotStatus
                is StudentAttendanceUiState.Loading -> current.snapshotStatus
                else -> AcademicSnapshotStatus()
            }
            mutableState.value = StudentAttendanceUiState.Loading(previousAttendance, previousStatus)
            try {
                val coroutineContext = currentCoroutineContext()
                source.loadAttendanceSnapshot(StudentDashboardContext(context.schoolId), filters).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val attendance = snapshot.value
                        mutableState.value = if (attendance.items.isEmpty()) {
                            StudentAttendanceUiState.Empty(attendance, snapshot.status)
                        } else StudentAttendanceUiState.Success(attendance, snapshot.status)
                        monitorAuthorization(snapshot.status)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableState.value = StudentDashboardFailureMapper.attendance(failure)
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableState.value = StudentAttendanceUiState.RequestFailed
            } finally {
                if (requestKey == key) requestKey = null
            }
        }
    }

    fun refresh(context: MobileContext, userId: String?) {
        if (this.context == context && this.userId == userId && !needsOnlineVerification()) {
            activeFilters?.let { load(context, it, userId) }
        }
    }

    fun onNetworkLoss(context: MobileContext, lossRevision: Long) {
        if (this.context != context || mutableState.value == StudentAttendanceUiState.Idle) return
        val current = mutableState.value as? StudentAttendanceUiState.Success
        if (current?.snapshotStatus?.offline == true) return
        requestJob?.cancel()
        mutableState.value = StudentAttendanceUiState.NetworkUnavailable
        activeFilters?.let { loadStored(context, it, lossRevision) }
    }

    fun recheckAuthorization() {
        val status = when (val current = mutableState.value) {
            is StudentAttendanceUiState.Success -> current.snapshotStatus
            is StudentAttendanceUiState.Empty -> current.snapshotStatus
            else -> null
        } ?: return
        if (status.offline && status.displayAuthorization?.isValid() != true) {
            authorizationJob?.cancel()
            authorizationJob = null
            mutableState.value = StudentAttendanceUiState.NetworkUnavailable
        }
    }

    fun clear() {
        requestJob?.cancel(); requestJob = null
        requestKey = null
        authorizationJob?.cancel(); authorizationJob = null
        activeFilters = null
        context = null
        userId = null
        mutableState.value = StudentAttendanceUiState.Idle
    }

    private fun prepareContext(context: MobileContext, userId: String?) {
        if (this.context != context || this.userId != userId) clear()
        this.context = context
        this.userId = userId
    }

    private fun loadStored(context: MobileContext, filters: StudentAttendanceFilters, lossRevision: Long) {
        val key = Triple(context, userId, filters)
        requestKey = key
        requestJob = scope.launch {
            val snapshot = runCatching {
                source.readStoredAttendance(StudentDashboardContext(context.schoolId), filters)
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (this@StudentAttendancePresenter.context != context ||
                connectivity.network.value.lossRevision != lossRevision || !connectivity.isKnownOffline()
            ) return@launch
            val grant = snapshot?.status?.displayAuthorization
            if (snapshot == null || !snapshot.status.offline || grant?.isValid() != true) {
                mutableState.value = StudentAttendanceUiState.NetworkUnavailable
                return@launch
            }
            activeFilters = filters.copy(academicPeriodId = snapshot.value.periods.singleOrNull()?.id)
            mutableState.value = if (snapshot.value.items.isEmpty()) {
                StudentAttendanceUiState.Empty(snapshot.value, snapshot.status)
            } else StudentAttendanceUiState.Success(snapshot.value, snapshot.status)
            monitorAuthorization(snapshot.status)
            if (requestKey == key) requestKey = null
        }
    }

    private fun monitorAuthorization(status: AcademicSnapshotStatus) {
        val grant = status.displayAuthorization ?: return
        authorizationJob?.cancel()
        authorizationJob = scope.launch {
            grant.awaitEnd()
            recheckAuthorization()
        }
    }
}
