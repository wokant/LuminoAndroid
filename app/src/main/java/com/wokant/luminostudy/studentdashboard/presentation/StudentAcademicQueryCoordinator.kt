package com.wokant.luminostudy.studentdashboard.presentation

import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Owns grades and attendance query state, request cancellation and offline display authorization. */
internal class StudentAcademicQueryCoordinator(
    private val loadStudentDashboard: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents,
    private val scope: CoroutineScope,
    private val needsOnlineVerification: () -> Boolean,
) {
    private data class RequestKey(
        val module: String,
        val context: MobileContext,
        val sessionUserId: String?,
        val periodId: String? = null,
        val attendanceFilters: StudentAttendanceFilters? = null,
    )

    private val mutableGradesState = MutableStateFlow<StudentGradesUiState>(StudentGradesUiState.Idle)
    val gradesState: StateFlow<StudentGradesUiState> = mutableGradesState.asStateFlow()
    private val mutableAttendanceState = MutableStateFlow<StudentAttendanceUiState>(StudentAttendanceUiState.Idle)
    val attendanceState: StateFlow<StudentAttendanceUiState> = mutableAttendanceState.asStateFlow()

    private var activeContext: MobileContext? = null
    private var activeSessionUserId: String? = null
    private var activeGradesPeriodId: String? = null
    private var activeAttendanceFilters: StudentAttendanceFilters? = null
    private var gradesJob: Job? = null
    private var gradesDisplayJob: Job? = null
    private var gradesRequestKey: RequestKey? = null
    private var attendanceJob: Job? = null
    private var attendanceDisplayJob: Job? = null
    private var attendanceRequestKey: RequestKey? = null

    fun prepareContext(context: MobileContext, sessionUserId: String?) {
        if (activeContext != context || activeSessionUserId != sessionUserId) clear()
        activeContext = context
        activeSessionUserId = sessionUserId
    }

    fun onNetworkLoss(context: MobileContext, lossRevision: Long) {
        if (activeContext != context) return
        val currentGrades = mutableGradesState.value as? StudentGradesUiState.Success
        if (mutableGradesState.value != StudentGradesUiState.Idle && currentGrades?.snapshotStatus?.offline != true) {
            gradesJob?.cancel()
            mutableGradesState.value = StudentGradesUiState.NetworkUnavailable
            activeGradesPeriodId?.let { loadStoredGrades(context, it, lossRevision) }
        }
        if (mutableAttendanceState.value != StudentAttendanceUiState.Idle) {
            attendanceJob?.cancel()
            mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
            activeAttendanceFilters?.let { loadStoredAttendance(context, it, lossRevision) }
        }
    }

    fun recheckOfflineSnapshotAccess() {
        val gradesStatus = when (val state = mutableGradesState.value) {
            is StudentGradesUiState.Success -> state.snapshotStatus
            is StudentGradesUiState.Empty -> state.snapshotStatus
            else -> null
        }
        if (gradesStatus?.offline == true && gradesStatus.displayAuthorization?.isValid() != true) {
            gradesDisplayJob?.cancel()
            gradesDisplayJob = null
            mutableGradesState.value = StudentGradesUiState.NetworkUnavailable
        }
        val currentAttendance = mutableAttendanceState.value
        val attendanceStatus = when (currentAttendance) {
            is StudentAttendanceUiState.Success -> currentAttendance.snapshotStatus
            is StudentAttendanceUiState.Empty -> currentAttendance.snapshotStatus
            else -> null
        }
        if (attendanceStatus?.offline == true && attendanceStatus.displayAuthorization?.isValid() != true) {
            attendanceDisplayJob?.cancel()
            attendanceDisplayJob = null
            mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
        }
    }

    fun clear() {
        clearGrades()
        clearAttendance()
        activeContext = null
        activeSessionUserId = null
    }

    fun clearGrades() {
        gradesJob?.cancel()
        gradesJob = null
        gradesRequestKey = null
        gradesDisplayJob?.cancel()
        gradesDisplayJob = null
        activeGradesPeriodId = null
        mutableGradesState.value = StudentGradesUiState.Idle
    }

    fun clearAttendance() {
        attendanceJob?.cancel()
        attendanceJob = null
        attendanceRequestKey = null
        attendanceDisplayJob?.cancel()
        attendanceDisplayJob = null
        activeAttendanceFilters = null
        mutableAttendanceState.value = StudentAttendanceUiState.Idle
    }

    fun loadGrades(context: MobileContext, academicPeriodId: String? = null, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        val requestKey = RequestKey("grades", context, sessionUserId, periodId = academicPeriodId)
        if (gradesJob?.isActive == true && gradesRequestKey == requestKey) return
        activeGradesPeriodId = academicPeriodId
        gradesJob?.cancel()
        gradesDisplayJob?.cancel()
        gradesDisplayJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableGradesState.value = StudentGradesUiState.Idle
            return
        }
        if (needsOnlineVerification()) {
            mutableGradesState.value = StudentGradesUiState.NetworkUnavailable
            return
        }
        gradesRequestKey = requestKey
        gradesJob = scope.launch {
            mutableGradesState.value = StudentGradesUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadGradesSnapshot(StudentDashboardContext(context.schoolId), academicPeriodId).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val grades = snapshot.value
                        mutableGradesState.value = if (grades.items.isEmpty()) {
                            StudentGradesUiState.Empty(grades, snapshot.status)
                        } else StudentGradesUiState.Success(grades, snapshot.status)
                        if (snapshot.status.offline) monitorGradesAuthorization(snapshot.status)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableGradesState.value = StudentDashboardFailureMapper.grades(failure)
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableGradesState.value = StudentGradesUiState.RequestFailed
            } finally {
                if (gradesRequestKey == requestKey) gradesRequestKey = null
            }
        }
    }

    fun loadAttendance(context: MobileContext, periodId: String? = null, sessionUserId: String? = null) =
        loadAttendance(context, StudentAttendanceFilters(academicPeriodId = periodId), sessionUserId)

    fun loadAttendance(context: MobileContext, filters: StudentAttendanceFilters, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        val requestKey = RequestKey("attendance", context, sessionUserId, attendanceFilters = filters)
        if (attendanceJob?.isActive == true && attendanceRequestKey == requestKey) return
        activeAttendanceFilters = filters
        attendanceJob?.cancel()
        attendanceDisplayJob?.cancel()
        attendanceDisplayJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableAttendanceState.value = StudentAttendanceUiState.Idle
            return
        }
        if (needsOnlineVerification()) {
            mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
            return
        }
        attendanceRequestKey = requestKey
        attendanceJob = scope.launch {
            val currentState = mutableAttendanceState.value
            val previousAttendance = when (currentState) {
                is StudentAttendanceUiState.Success -> currentState.attendance
                is StudentAttendanceUiState.Empty -> currentState.attendance
                is StudentAttendanceUiState.Loading -> currentState.previousAttendance
                else -> null
            }
            val previousStatus = when (currentState) {
                is StudentAttendanceUiState.Success -> currentState.snapshotStatus
                is StudentAttendanceUiState.Empty -> currentState.snapshotStatus
                is StudentAttendanceUiState.Loading -> currentState.snapshotStatus
                else -> AcademicSnapshotStatus()
            }
            mutableAttendanceState.value = StudentAttendanceUiState.Loading(previousAttendance, previousStatus)
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadAttendanceSnapshot(StudentDashboardContext(context.schoolId), filters).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val attendance = snapshot.value
                        mutableAttendanceState.value = if (attendance.items.isEmpty()) {
                            StudentAttendanceUiState.Empty(attendance, snapshot.status)
                        } else StudentAttendanceUiState.Success(attendance, snapshot.status)
                        if (snapshot.status.offline) monitorAttendanceAuthorization(snapshot.status)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableAttendanceState.value = StudentDashboardFailureMapper.attendance(failure)
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableAttendanceState.value = StudentAttendanceUiState.RequestFailed
            } finally {
                if (attendanceRequestKey == requestKey) attendanceRequestKey = null
            }
        }
    }

    fun refreshActiveGrades(context: MobileContext, sessionUserId: String?) {
        if (context.role == MobileRole.STUDENT && activeContext == context && activeSessionUserId == sessionUserId && !needsOnlineVerification()) {
            loadGrades(context, activeGradesPeriodId, sessionUserId)
        }
    }

    fun refreshActiveAttendance(context: MobileContext, sessionUserId: String?) {
        if (context.role == MobileRole.STUDENT && activeContext == context && activeSessionUserId == sessionUserId && !needsOnlineVerification()) {
            activeAttendanceFilters?.let { loadAttendance(context, it, sessionUserId) }
        }
    }

    private fun loadStoredGrades(context: MobileContext, periodId: String, lossRevision: Long) {
        gradesJob = scope.launch {
            val snapshot = runCatching {
                loadStudentDashboard.readStoredGrades(StudentDashboardContext(context.schoolId), periodId)
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (activeContext != context || connectivity.network.value.lossRevision != lossRevision || !connectivity.isKnownOffline()) return@launch
            val authorization = snapshot?.status?.displayAuthorization
            if (snapshot == null || !snapshot.status.offline || authorization?.isValid() != true) {
                mutableGradesState.value = StudentGradesUiState.NetworkUnavailable
                return@launch
            }
            mutableGradesState.value = if (snapshot.value.items.isEmpty()) {
                StudentGradesUiState.Empty(snapshot.value, snapshot.status)
            } else StudentGradesUiState.Success(snapshot.value, snapshot.status)
            monitorGradesAuthorization(snapshot.status)
        }
    }

    private fun loadStoredAttendance(context: MobileContext, filters: StudentAttendanceFilters, lossRevision: Long) {
        attendanceJob = scope.launch {
            val snapshot = runCatching {
                loadStudentDashboard.readStoredAttendance(StudentDashboardContext(context.schoolId), filters)
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (activeContext != context || connectivity.network.value.lossRevision != lossRevision || !connectivity.isKnownOffline()) return@launch
            val authorization = snapshot?.status?.displayAuthorization
            if (snapshot == null || !snapshot.status.offline || authorization?.isValid() != true) {
                mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
                return@launch
            }
            activeAttendanceFilters = filters.copy(academicPeriodId = snapshot.value.periods.singleOrNull()?.id)
            mutableAttendanceState.value = if (snapshot.value.items.isEmpty()) {
                StudentAttendanceUiState.Empty(snapshot.value, snapshot.status)
            } else StudentAttendanceUiState.Success(snapshot.value, snapshot.status)
            monitorAttendanceAuthorization(snapshot.status)
        }
    }

    private fun monitorGradesAuthorization(status: AcademicSnapshotStatus) {
        val authorization = status.displayAuthorization ?: return
        gradesDisplayJob?.cancel()
        gradesDisplayJob = scope.launch {
            authorization.awaitEnd()
            recheckOfflineSnapshotAccess()
        }
    }

    private fun monitorAttendanceAuthorization(status: AcademicSnapshotStatus) {
        val authorization = status.displayAuthorization ?: return
        attendanceDisplayJob?.cancel()
        attendanceDisplayJob = scope.launch {
            authorization.awaitEnd()
            recheckOfflineSnapshotAccess()
        }
    }
}
