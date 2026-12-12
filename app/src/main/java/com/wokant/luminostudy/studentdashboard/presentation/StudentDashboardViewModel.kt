package com.wokant.luminostudy.studentdashboard.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.StudentSubjectDetail
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext

private data class AcademicRequestKey(
    val module: String,
    val context: MobileContext,
    /** Stable, non-secret account identity; prevents sharing work across account changes. */
    val sessionUserId: String?,
    val periodId: String? = null,
    val attendanceFilters: StudentAttendanceFilters? = null,
    val storedOnly: Boolean = false,
)

sealed interface StudentDashboardUiState {
    data object Idle : StudentDashboardUiState
    data object Loading : StudentDashboardUiState
    data class Refreshing(val dashboard: StudentDashboard) : StudentDashboardUiState
    data object Empty : StudentDashboardUiState
    data class Success(val dashboard: StudentDashboard) : StudentDashboardUiState
    data object Unauthorized : StudentDashboardUiState
    data object Forbidden : StudentDashboardUiState
    data object InvalidResponse : StudentDashboardUiState
    data object NetworkUnavailable : StudentDashboardUiState
    data object RequestFailed : StudentDashboardUiState
}

sealed interface StudentSubjectDetailUiState {
    data object Idle : StudentSubjectDetailUiState
    data object Loading : StudentSubjectDetailUiState
    data class Success(val subject: StudentSubjectDetail) : StudentSubjectDetailUiState
    data object Unauthorized : StudentSubjectDetailUiState
    data object Forbidden : StudentSubjectDetailUiState
    data object InvalidResponse : StudentSubjectDetailUiState
    data object NetworkUnavailable : StudentSubjectDetailUiState
    data object RequestFailed : StudentSubjectDetailUiState
}

sealed interface StudentSubjectsUiState {
    data object Idle : StudentSubjectsUiState
    data object Loading : StudentSubjectsUiState
    data object Empty : StudentSubjectsUiState
    data class Success(
        val subjects: List<DashboardSubject>,
        val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus(),
    ) : StudentSubjectsUiState
    data object Unauthorized : StudentSubjectsUiState
    data object Forbidden : StudentSubjectsUiState
    data object InvalidResponse : StudentSubjectsUiState
    data object NetworkUnavailable : StudentSubjectsUiState
    data object RequestFailed : StudentSubjectsUiState
}

sealed interface StudentScheduleUiState {
    data object Idle : StudentScheduleUiState
    data object Loading : StudentScheduleUiState
    data object Empty : StudentScheduleUiState
    data class Success(
        val entries: List<com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem>,
        val snapshotStatus: AcademicSnapshotStatus = AcademicSnapshotStatus(),
    ) : StudentScheduleUiState
    data object Unauthorized : StudentScheduleUiState
    data object Forbidden : StudentScheduleUiState
    data object InvalidResponse : StudentScheduleUiState
    data object NetworkUnavailable : StudentScheduleUiState
    data object RequestFailed : StudentScheduleUiState
}

sealed interface StudentGradesUiState {
    data object Idle : StudentGradesUiState
    data object Loading : StudentGradesUiState
    data class Empty(
        val grades: StudentGrades,
        val snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus =
            com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus(),
    ) : StudentGradesUiState
    data class Success(
        val grades: StudentGrades,
        val snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus =
            com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus(),
    ) : StudentGradesUiState
    data object Unauthorized : StudentGradesUiState
    data object Forbidden : StudentGradesUiState
    data object InvalidResponse : StudentGradesUiState
    data object NetworkUnavailable : StudentGradesUiState
    data object RequestFailed : StudentGradesUiState
}

sealed interface StudentAttendanceUiState {
    data object Idle : StudentAttendanceUiState
    data class Loading(
        val previousAttendance: StudentAttendance? = null,
        val snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus =
            com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus(),
    ) : StudentAttendanceUiState
    data class Empty(
        val attendance: StudentAttendance,
        val snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus =
            com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus(),
    ) : StudentAttendanceUiState
    data class Success(
        val attendance: StudentAttendance,
        val snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus =
            com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus(),
    ) : StudentAttendanceUiState
    data object Unauthorized : StudentAttendanceUiState
    data object Forbidden : StudentAttendanceUiState
    data object InvalidResponse : StudentAttendanceUiState
    data object NetworkUnavailable : StudentAttendanceUiState
    data object RequestFailed : StudentAttendanceUiState
}

@HiltViewModel
class StudentDashboardViewModel @Inject constructor(
    private val loadStudentDashboard: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents = ConnectivityRestorationEvents(),
) : ViewModel() {
    private val mutableState = MutableStateFlow<StudentDashboardUiState>(StudentDashboardUiState.Idle)
    val state: StateFlow<StudentDashboardUiState> = mutableState.asStateFlow()
    private val mutableSubjectDetailState = MutableStateFlow<StudentSubjectDetailUiState>(StudentSubjectDetailUiState.Idle)
    val subjectDetailState: StateFlow<StudentSubjectDetailUiState> = mutableSubjectDetailState.asStateFlow()
    private val mutableSubjectsState = MutableStateFlow<StudentSubjectsUiState>(StudentSubjectsUiState.Idle)
    val subjectsState: StateFlow<StudentSubjectsUiState> = mutableSubjectsState.asStateFlow()
    private val mutableScheduleState = MutableStateFlow<StudentScheduleUiState>(StudentScheduleUiState.Idle)
    val scheduleState: StateFlow<StudentScheduleUiState> = mutableScheduleState.asStateFlow()
    private val mutableGradesState = MutableStateFlow<StudentGradesUiState>(StudentGradesUiState.Idle)
    val gradesState: StateFlow<StudentGradesUiState> = mutableGradesState.asStateFlow()
    private val mutableAttendanceState = MutableStateFlow<StudentAttendanceUiState>(StudentAttendanceUiState.Idle)
    val attendanceState: StateFlow<StudentAttendanceUiState> = mutableAttendanceState.asStateFlow()
    private var loadJob: Job? = null
    private var subjectDetailJob: Job? = null
    private var subjectsJob: Job? = null
    private var scheduleJob: Job? = null
    private var subjectsDisplayJob: Job? = null
    private var scheduleDisplayJob: Job? = null
    private var gradesJob: Job? = null
    private var gradesDisplayJob: Job? = null
    private var attendanceJob: Job? = null
    private var attendanceDisplayJob: Job? = null
    private var subjectsRequestKey: AcademicRequestKey? = null
    private var scheduleRequestKey: AcademicRequestKey? = null
    private var gradesRequestKey: AcademicRequestKey? = null
    private var attendanceRequestKey: AcademicRequestKey? = null
    private var activeContext: MobileContext? = null
    private var activeSessionUserId: String? = null
    private var activeGradesPeriodId: String? = null
    private var activeAttendanceFilters: StudentAttendanceFilters? = null
    private var handledNetworkLoss = connectivity.network.value.lossRevision
    private var verifiedNetworkRevision = handledNetworkLoss

    init {
        viewModelScope.launch {
            connectivity.network.collect { recheckOfflineSnapshotAccess() }
        }
    }

    internal fun confirmOnlineContext(networkLossRevision: Long): Boolean {
        discardOnlineStatesAfterNetworkLoss()
        if (connectivity.isKnownOffline() || networkLossRevision != connectivity.network.value.lossRevision) return false
        verifiedNetworkRevision = networkLossRevision
        return true
    }

    /** Refreshes the selected attendance query only while the same student context remains active. */
    fun refreshActiveAttendance(context: MobileContext, sessionUserId: String? = activeSessionUserId) {
        if (context.role != MobileRole.STUDENT || activeContext != context ||
            activeSessionUserId != sessionUserId || needsOnlineVerification()
        ) return
        val filters = activeAttendanceFilters ?: return
        loadAttendance(context, filters, sessionUserId)
    }

    /** Refreshes the dashboard only for the same verified student account and context. */
    fun refreshActiveDashboard(context: MobileContext, sessionUserId: String? = activeSessionUserId) {
        if (context.role != MobileRole.STUDENT || activeContext != context ||
            activeSessionUserId != sessionUserId || needsOnlineVerification()
        ) return
        refresh(context, sessionUserId)
    }

    /** Reloads the active grades query only for the same verified student account and context. */
    fun refreshActiveGrades(context: MobileContext, sessionUserId: String? = activeSessionUserId) {
        if (context.role != MobileRole.STUDENT || activeContext != context ||
            activeSessionUserId != sessionUserId || needsOnlineVerification()
        ) return
        loadGrades(context, activeGradesPeriodId, sessionUserId)
    }

    private fun needsOnlineVerification(): Boolean = connectivity.network.value.let {
        it.offline || it.lossRevision != verifiedNetworkRevision
    }

    private fun discardOnlineStatesAfterNetworkLoss() {
        val revision = connectivity.network.value.lossRevision
        if (handledNetworkLoss == revision) return
        handledNetworkLoss = revision
        val context = activeContext ?: return
        clearSubjectDetail()
        if (mutableState.value != StudentDashboardUiState.Idle) {
            loadJob?.cancel()
            mutableState.value = StudentDashboardUiState.NetworkUnavailable
        }
        val currentGrades = mutableGradesState.value as? StudentGradesUiState.Success
        if (mutableGradesState.value != StudentGradesUiState.Idle && currentGrades?.snapshotStatus?.offline != true) {
            gradesJob?.cancel()
            mutableGradesState.value = StudentGradesUiState.NetworkUnavailable
            activeGradesPeriodId?.let { periodId -> loadStoredGrades(context, periodId, revision) }
        }
        if (mutableAttendanceState.value != StudentAttendanceUiState.Idle) {
            attendanceJob?.cancel()
            mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
            activeAttendanceFilters?.let { filters -> loadStoredAttendance(context, filters, revision) }
        }
        // Discard the online response. Only the encrypted allowlisted snapshot can be used offline.
        if (mutableSubjectsState.value != StudentSubjectsUiState.Idle &&
            (mutableSubjectsState.value as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline != true
        ) loadSubjects(context, storedOnly = true)
        if (mutableScheduleState.value != StudentScheduleUiState.Idle &&
            (mutableScheduleState.value as? StudentScheduleUiState.Success)?.snapshotStatus?.offline != true
        ) loadSchedule(context, storedOnly = true)
    }

    fun clear() {
        loadJob?.cancel()
        loadJob = null
        subjectDetailJob?.cancel()
        subjectDetailJob = null
        subjectsJob?.cancel()
        subjectsJob = null
        subjectsRequestKey = null
        subjectsDisplayJob?.cancel()
        subjectsDisplayJob = null
        clearSchedule()
        clearGrades()
        clearAttendance()
        mutableState.value = StudentDashboardUiState.Idle
        mutableSubjectDetailState.value = StudentSubjectDetailUiState.Idle
        mutableSubjectsState.value = StudentSubjectsUiState.Idle
        activeContext = null
        activeSessionUserId = null
    }

    private fun prepareContext(context: MobileContext, sessionUserId: String?) {
        if (activeContext != context || activeSessionUserId != sessionUserId) clear()
        activeContext = context
        activeSessionUserId = sessionUserId
    }

    fun clearSchedule() {
        scheduleJob?.cancel()
        scheduleJob = null
        scheduleRequestKey = null
        scheduleDisplayJob?.cancel()
        scheduleDisplayJob = null
        mutableScheduleState.value = StudentScheduleUiState.Idle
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

    fun loadGrades(
        context: MobileContext,
        academicPeriodId: String? = null,
        sessionUserId: String? = null,
    ) {
        prepareContext(context, sessionUserId)
        val requestKey = AcademicRequestKey("grades", context, sessionUserId, periodId = academicPeriodId)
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
        gradesJob = viewModelScope.launch {
            mutableGradesState.value = StudentGradesUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadGradesSnapshot(StudentDashboardContext(context.schoolId), academicPeriodId).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val grades = snapshot.value
                        mutableGradesState.value = if (grades.items.isEmpty()) {
                            StudentGradesUiState.Empty(grades, snapshot.status)
                        } else {
                            StudentGradesUiState.Success(grades, snapshot.status)
                        }
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableGradesState.value = failure.toGradesUiState()
                    }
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

    fun loadAttendance(
        context: MobileContext,
        academicPeriodId: String? = null,
        sessionUserId: String? = null,
    ) = loadAttendance(context, StudentAttendanceFilters(academicPeriodId = academicPeriodId), sessionUserId)

    fun loadAttendance(context: MobileContext, filters: StudentAttendanceFilters, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        val requestKey = AcademicRequestKey("attendance", context, sessionUserId, attendanceFilters = filters)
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
        attendanceJob = viewModelScope.launch {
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
                else -> com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus()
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
                        } else {
                            StudentAttendanceUiState.Success(attendance, snapshot.status)
                        }
                        if (snapshot.status.offline) monitorAttendanceDisplayAuthorization(snapshot.status)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableAttendanceState.value = failure.toAttendanceUiState()
                    }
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

    fun clearSubjectDetail() {
        subjectDetailJob?.cancel()
        subjectDetailJob = null
        mutableSubjectDetailState.value = StudentSubjectDetailUiState.Idle
    }

    fun loadSubjects(context: MobileContext, sessionUserId: String? = null) =
        loadSubjects(context, storedOnly = needsOnlineVerification(), sessionUserId)

    private fun loadSubjects(context: MobileContext, storedOnly: Boolean, sessionUserId: String? = activeSessionUserId) {
        prepareContext(context, sessionUserId)
        val requestKey = AcademicRequestKey("subjects", context, sessionUserId, storedOnly = storedOnly)
        if (subjectsJob?.isActive == true && subjectsRequestKey == requestKey) return
        subjectsJob?.cancel()
        subjectsDisplayJob?.cancel()
        subjectsDisplayJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableSubjectsState.value = StudentSubjectsUiState.Idle
            return
        }
        subjectsRequestKey = requestKey
        subjectsJob = viewModelScope.launch {
            mutableSubjectsState.value = StudentSubjectsUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                val request = StudentDashboardContext(context.schoolId)
                val result = if (storedOnly) {
                    loadStudentDashboard.readStoredSubjects(request)?.let { Result.success(it) }
                        ?: Result.failure(StudentDashboardException(StudentDashboardFailure.NetworkUnavailable))
                } else loadStudentDashboard.loadSubjectsSnapshot(request)
                result.fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val status = snapshot.status
                        val authorization = status.displayAuthorization
                        mutableSubjectsState.value = when {
                            (status.offline && authorization?.isValid() != true) ||
                                (!status.offline && needsOnlineVerification()) -> {
                                clearSubjectDetail()
                                StudentSubjectsUiState.NetworkUnavailable
                            }
                            snapshot.value.isEmpty() -> StudentSubjectsUiState.Empty
                            else -> StudentSubjectsUiState.Success(snapshot.value, status)
                        }
                        if (authorization != null && mutableSubjectsState.value is StudentSubjectsUiState.Success) {
                            subjectsDisplayJob = viewModelScope.launch {
                                authorization.awaitEnd()
                                recheckOfflineSnapshotAccess()
                            }
                        }
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableSubjectsState.value = failure.toSubjectsUiState()
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableSubjectsState.value = StudentSubjectsUiState.RequestFailed
            } finally {
                if (subjectsRequestKey == requestKey) subjectsRequestKey = null
            }
        }
    }

    fun loadSchedule(context: MobileContext, sessionUserId: String? = null) =
        loadSchedule(context, storedOnly = needsOnlineVerification(), sessionUserId)

    private fun loadSchedule(context: MobileContext, storedOnly: Boolean, sessionUserId: String? = activeSessionUserId) {
        prepareContext(context, sessionUserId)
        val requestKey = AcademicRequestKey("schedule", context, sessionUserId, storedOnly = storedOnly)
        if (scheduleJob?.isActive == true && scheduleRequestKey == requestKey) return
        scheduleJob?.cancel()
        scheduleDisplayJob?.cancel()
        scheduleDisplayJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableScheduleState.value = StudentScheduleUiState.Idle
            return
        }
        scheduleRequestKey = requestKey
        scheduleJob = viewModelScope.launch {
            mutableScheduleState.value = StudentScheduleUiState.Loading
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
                        val status = snapshot.status
                        val authorization = status.displayAuthorization
                        mutableScheduleState.value = when {
                            (status.offline && authorization?.isValid() != true) ||
                                (!status.offline && needsOnlineVerification()) -> StudentScheduleUiState.NetworkUnavailable
                            snapshot.value.isEmpty() -> StudentScheduleUiState.Empty
                            else -> StudentScheduleUiState.Success(snapshot.value, status)
                        }
                        if (authorization != null && mutableScheduleState.value is StudentScheduleUiState.Success) {
                            scheduleDisplayJob = viewModelScope.launch {
                                authorization.awaitEnd()
                                recheckOfflineSnapshotAccess()
                            }
                        }
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableScheduleState.value = failure.toScheduleUiState()
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableScheduleState.value = StudentScheduleUiState.RequestFailed
            } finally {
                if (scheduleRequestKey == requestKey) scheduleRequestKey = null
            }
        }
    }

    // A new frame after resuming must not rely on a timer suspended during device sleep.
    fun recheckOfflineSnapshotAccess() {
        discardOnlineStatesAfterNetworkLoss()
        val grades = mutableGradesState.value as? StudentGradesUiState.Success
        if (grades?.snapshotStatus?.offline == true && grades.snapshotStatus.displayAuthorization?.isValid() != true) {
            gradesDisplayJob?.cancel()
            gradesDisplayJob = null
            mutableGradesState.value = StudentGradesUiState.NetworkUnavailable
        }
        val subjects = mutableSubjectsState.value as? StudentSubjectsUiState.Success
        if (subjects?.snapshotStatus?.offline == true && subjects.snapshotStatus.displayAuthorization?.isValid() != true) {
            subjectsDisplayJob?.cancel()
            subjectsDisplayJob = null
            mutableSubjectsState.value = StudentSubjectsUiState.NetworkUnavailable
            clearSubjectDetail()
        }
        val schedule = mutableScheduleState.value as? StudentScheduleUiState.Success
        if (schedule?.snapshotStatus?.offline == true && schedule.snapshotStatus.displayAuthorization?.isValid() != true) {
            scheduleDisplayJob?.cancel()
            scheduleDisplayJob = null
            mutableScheduleState.value = StudentScheduleUiState.NetworkUnavailable
        }
        val attendance = mutableAttendanceState.value as? StudentAttendanceUiState.Success
        if (attendance?.snapshotStatus?.offline == true && attendance.snapshotStatus.displayAuthorization?.isValid() != true) {
            attendanceDisplayJob?.cancel()
            attendanceDisplayJob = null
            mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
        }
        val emptyAttendance = mutableAttendanceState.value as? StudentAttendanceUiState.Empty
        if (emptyAttendance?.snapshotStatus?.offline == true && emptyAttendance.snapshotStatus.displayAuthorization?.isValid() != true) {
            attendanceDisplayJob?.cancel()
            attendanceDisplayJob = null
            mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
        }
    }

    private fun loadStoredAttendance(context: MobileContext, filters: StudentAttendanceFilters, networkLossRevision: Long) {
        attendanceJob = viewModelScope.launch {
            val snapshot = runCatching {
                loadStudentDashboard.readStoredAttendance(StudentDashboardContext(context.schoolId), filters)
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (activeContext != context || connectivity.network.value.lossRevision != networkLossRevision ||
                !connectivity.isKnownOffline()
            ) return@launch
            val authorization = snapshot?.status?.displayAuthorization
            if (snapshot == null || !snapshot.status.offline || authorization?.isValid() != true) {
                mutableAttendanceState.value = StudentAttendanceUiState.NetworkUnavailable
                return@launch
            }
            activeAttendanceFilters = filters.copy(academicPeriodId = snapshot.value.periods.singleOrNull()?.id)
            mutableAttendanceState.value = if (snapshot.value.items.isEmpty()) {
                StudentAttendanceUiState.Empty(snapshot.value, snapshot.status)
            } else {
                StudentAttendanceUiState.Success(snapshot.value, snapshot.status)
            }
            monitorAttendanceDisplayAuthorization(snapshot.status)
        }
    }

    private fun monitorAttendanceDisplayAuthorization(status: AcademicSnapshotStatus) {
        val authorization = status.displayAuthorization ?: return
        attendanceDisplayJob?.cancel()
        attendanceDisplayJob = viewModelScope.launch {
            authorization.awaitEnd()
            recheckOfflineSnapshotAccess()
        }
    }

    private fun loadStoredGrades(context: MobileContext, periodId: String, networkLossRevision: Long) {
        gradesJob = viewModelScope.launch {
            val snapshot = runCatching {
                loadStudentDashboard.readStoredGrades(StudentDashboardContext(context.schoolId), periodId)
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (activeContext != context || connectivity.network.value.lossRevision != networkLossRevision ||
                !connectivity.isKnownOffline()
            ) return@launch
            val authorization = snapshot?.status?.displayAuthorization
            if (snapshot == null || !snapshot.status.offline || authorization?.isValid() != true) {
                mutableGradesState.value = StudentGradesUiState.NetworkUnavailable
                return@launch
            }
            mutableGradesState.value = if (snapshot.value.items.isEmpty()) {
                StudentGradesUiState.Empty(snapshot.value, snapshot.status)
            } else {
                StudentGradesUiState.Success(snapshot.value, snapshot.status)
            }
            gradesDisplayJob?.cancel()
            gradesDisplayJob = viewModelScope.launch {
                authorization.awaitEnd()
                recheckOfflineSnapshotAccess()
            }
        }
    }

    fun loadSubjectDetail(context: MobileContext, assignmentId: String, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        clearSubjectDetail()
        if (context.role != MobileRole.STUDENT) return
        if (needsOnlineVerification()) {
            mutableSubjectDetailState.value = StudentSubjectDetailUiState.NetworkUnavailable
            return
        }
        subjectDetailJob = viewModelScope.launch {
            mutableSubjectDetailState.value = StudentSubjectDetailUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadSubjectDetail(StudentDashboardContext(context.schoolId), assignmentId).fold(
                    onSuccess = { subject ->
                        coroutineContext.ensureActive()
                        mutableSubjectDetailState.value = StudentSubjectDetailUiState.Success(subject)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableSubjectDetailState.value = failure.toSubjectDetailUiState()
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableSubjectDetailState.value = StudentSubjectDetailUiState.RequestFailed
            }
        }
    }

    fun load(context: MobileContext, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        loadJob?.cancel()
        loadJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentDashboardUiState.Idle
            return
        }
        if (needsOnlineVerification()) {
            mutableState.value = StudentDashboardUiState.NetworkUnavailable
            return
        }
        loadJob = viewModelScope.launch {
            mutableState.value = StudentDashboardUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadSnapshot(StudentDashboardContext(context.schoolId)).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val dashboard = snapshot.value.copy(offlineSnapshotStatus = snapshot.status)
                        mutableState.value = if (dashboard.enrollments.isEmpty() && !dashboard.isPartialOfflineSnapshot) {
                            StudentDashboardUiState.Empty
                        } else StudentDashboardUiState.Success(dashboard)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableState.value = failure.toUiState()
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                coroutineContext.ensureActive()
                mutableState.value = StudentDashboardUiState.RequestFailed
            }
        }
    }

    /** Refreshes the current student dashboard without discarding the last visible content. */
    fun refresh(context: MobileContext, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentDashboardUiState.Idle
            return
        }
        if (needsOnlineVerification()) {
            loadJob?.cancel()
            mutableState.value = StudentDashboardUiState.NetworkUnavailable
            return
        }
        if (loadJob?.isActive == true) return

        val currentDashboard = when (val current = mutableState.value) {
            is StudentDashboardUiState.Success -> current.dashboard
            is StudentDashboardUiState.Refreshing -> current.dashboard
            else -> null
        }
        if (currentDashboard == null) {
        load(context, sessionUserId)
            return
        }

        loadJob = viewModelScope.launch {
            mutableState.value = StudentDashboardUiState.Refreshing(currentDashboard)
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadSnapshot(StudentDashboardContext(context.schoolId)).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val dashboard = snapshot.value.copy(offlineSnapshotStatus = snapshot.status)
                        mutableState.value = if (dashboard.enrollments.isEmpty() && !dashboard.isPartialOfflineSnapshot) {
                            StudentDashboardUiState.Empty
                        } else StudentDashboardUiState.Success(dashboard)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        when ((failure as? StudentDashboardException)?.failure) {
                            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized,
                            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden -> {
                                mutableState.value = failure.toUiState()
                            }
                            else -> mutableState.value = StudentDashboardUiState.Success(currentDashboard)
                        }
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableState.value = StudentDashboardUiState.Success(currentDashboard)
            }
        }
    }

    private fun Throwable.toUiState(): StudentDashboardUiState = when ((this as? StudentDashboardException)?.failure) {
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized -> StudentDashboardUiState.Unauthorized
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden -> StudentDashboardUiState.Forbidden
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.InvalidResponse -> StudentDashboardUiState.InvalidResponse
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable -> StudentDashboardUiState.NetworkUnavailable
        else -> StudentDashboardUiState.RequestFailed
    }

    private fun Throwable.toSubjectDetailUiState(): StudentSubjectDetailUiState = when ((this as? StudentDashboardException)?.failure) {
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized -> StudentSubjectDetailUiState.Unauthorized
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden -> StudentSubjectDetailUiState.Forbidden
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.InvalidResponse -> StudentSubjectDetailUiState.InvalidResponse
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable -> StudentSubjectDetailUiState.NetworkUnavailable
        else -> StudentSubjectDetailUiState.RequestFailed
    }

    private fun Throwable.toSubjectsUiState(): StudentSubjectsUiState = when ((this as? StudentDashboardException)?.failure) {
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized -> StudentSubjectsUiState.Unauthorized
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden -> StudentSubjectsUiState.Forbidden
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.InvalidResponse -> StudentSubjectsUiState.InvalidResponse
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable -> StudentSubjectsUiState.NetworkUnavailable
        else -> StudentSubjectsUiState.RequestFailed
    }

    private fun Throwable.toScheduleUiState(): StudentScheduleUiState = when ((this as? StudentDashboardException)?.failure) {
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized -> StudentScheduleUiState.Unauthorized
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden -> StudentScheduleUiState.Forbidden
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.InvalidResponse -> StudentScheduleUiState.InvalidResponse
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable -> StudentScheduleUiState.NetworkUnavailable
        else -> StudentScheduleUiState.RequestFailed
    }

    private fun Throwable.toGradesUiState(): StudentGradesUiState = when ((this as? StudentDashboardException)?.failure) {
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized -> StudentGradesUiState.Unauthorized
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden -> StudentGradesUiState.Forbidden
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.InvalidResponse -> StudentGradesUiState.InvalidResponse
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable -> StudentGradesUiState.NetworkUnavailable
        else -> StudentGradesUiState.RequestFailed
    }

    private fun Throwable.toAttendanceUiState(): StudentAttendanceUiState = when ((this as? StudentDashboardException)?.failure) {
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized -> StudentAttendanceUiState.Unauthorized
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden -> StudentAttendanceUiState.Forbidden
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.InvalidResponse -> StudentAttendanceUiState.InvalidResponse
        com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable -> StudentAttendanceUiState.NetworkUnavailable
        else -> StudentAttendanceUiState.RequestFailed
    }
}
