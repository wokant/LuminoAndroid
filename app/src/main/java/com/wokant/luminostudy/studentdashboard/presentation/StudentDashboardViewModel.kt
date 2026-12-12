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
    private val academicQueries = StudentAcademicQueryCoordinator(
        loadStudentDashboard = loadStudentDashboard,
        connectivity = connectivity,
        scope = viewModelScope,
        needsOnlineVerification = ::needsOnlineVerification,
    )
    val gradesState: StateFlow<StudentGradesUiState> = academicQueries.gradesState
    val attendanceState: StateFlow<StudentAttendanceUiState> = academicQueries.attendanceState
    private var loadJob: Job? = null
    private var subjectDetailJob: Job? = null
    private var subjectsJob: Job? = null
    private var scheduleJob: Job? = null
    private var subjectsDisplayJob: Job? = null
    private var scheduleDisplayJob: Job? = null
    private var subjectsRequestKey: AcademicRequestKey? = null
    private var scheduleRequestKey: AcademicRequestKey? = null
    private var activeContext: MobileContext? = null
    private var activeSessionUserId: String? = null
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
        if (activeContext != context || activeSessionUserId != sessionUserId) return
        academicQueries.refreshActiveAttendance(context, sessionUserId)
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
        if (activeContext != context || activeSessionUserId != sessionUserId) return
        academicQueries.refreshActiveGrades(context, sessionUserId)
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
        academicQueries.onNetworkLoss(context, revision)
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
        academicQueries.clear()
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
        academicQueries.prepareContext(context, sessionUserId)
    }

    fun clearSchedule() {
        scheduleJob?.cancel()
        scheduleJob = null
        scheduleRequestKey = null
        scheduleDisplayJob?.cancel()
        scheduleDisplayJob = null
        mutableScheduleState.value = StudentScheduleUiState.Idle
    }

    fun clearGrades() = academicQueries.clearGrades()

    fun clearAttendance() = academicQueries.clearAttendance()

    fun loadGrades(
        context: MobileContext,
        academicPeriodId: String? = null,
        sessionUserId: String? = null,
    ) {
        prepareContext(context, sessionUserId)
        academicQueries.loadGrades(context, academicPeriodId, sessionUserId)
    }

    fun loadAttendance(
        context: MobileContext,
        academicPeriodId: String? = null,
        sessionUserId: String? = null,
    ) {
        prepareContext(context, sessionUserId)
        academicQueries.loadAttendance(context, academicPeriodId, sessionUserId)
    }

    fun loadAttendance(context: MobileContext, filters: StudentAttendanceFilters, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        academicQueries.loadAttendance(context, filters, sessionUserId)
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
                        mutableSubjectsState.value = StudentDashboardFailureMapper.subjects(failure)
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
                        mutableScheduleState.value = StudentDashboardFailureMapper.schedule(failure)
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
        academicQueries.recheckOfflineSnapshotAccess()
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
    }

    fun clearSubjectDetail() {
        subjectDetailJob?.cancel()
        subjectDetailJob = null
        mutableSubjectDetailState.value = StudentSubjectDetailUiState.Idle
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
                        mutableSubjectDetailState.value = StudentDashboardFailureMapper.subjectDetail(failure)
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
                        mutableState.value = StudentDashboardFailureMapper.dashboard(failure)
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
                                mutableState.value = StudentDashboardFailureMapper.dashboard(failure)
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

}
