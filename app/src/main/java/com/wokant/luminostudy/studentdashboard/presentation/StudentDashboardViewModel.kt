package com.wokant.luminostudy.studentdashboard.presentation

import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFailureMapper
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsPresenter
import com.wokant.luminostudy.features.student.schedule.presentation.StudentSchedulePresenter
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesPresenter
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendancePresenter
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

@HiltViewModel
class StudentDashboardViewModel @Inject constructor(
    private val loadStudentDashboard: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents = ConnectivityRestorationEvents(),
) : ViewModel() {
    private val mutableState = MutableStateFlow<StudentDashboardUiState>(StudentDashboardUiState.Idle)
    val state: StateFlow<StudentDashboardUiState> = mutableState.asStateFlow()
    private val subjectsFeatureDelegate = lazy { StudentSubjectsPresenter(
        loadStudentDashboard = loadStudentDashboard,
        connectivity = connectivity,
        scope = viewModelScope,
        needsOnlineVerification = ::needsOnlineVerification,
        isCurrentContext = ::isCurrentContext,
    ) }
    private val subjectsFeature by subjectsFeatureDelegate
    val subjectDetailState: StateFlow<StudentSubjectDetailUiState> get() = subjectsFeature.detailState
    val subjectsState: StateFlow<StudentSubjectsUiState> get() = subjectsFeature.state
    private val scheduleFeatureDelegate = lazy { StudentSchedulePresenter(
        loadStudentDashboard = loadStudentDashboard,
        connectivity = connectivity,
        scope = viewModelScope,
        needsOnlineVerification = ::needsOnlineVerification,
        isCurrentContext = ::isCurrentContext,
    ) }
    private val scheduleFeature by scheduleFeatureDelegate
    val scheduleState: StateFlow<StudentScheduleUiState> get() = scheduleFeature.state
    private val gradesFeatureDelegate = lazy { StudentGradesPresenter(
        source = loadStudentDashboard,
        connectivity = connectivity,
        scope = viewModelScope,
        needsOnlineVerification = ::needsOnlineVerification,
    ) }
    private val gradesFeature by gradesFeatureDelegate
    val gradesState: StateFlow<StudentGradesUiState> get() = gradesFeature.state
    private val attendanceFeatureDelegate = lazy { StudentAttendancePresenter(
        source = loadStudentDashboard,
        connectivity = connectivity,
        scope = viewModelScope,
        needsOnlineVerification = ::needsOnlineVerification,
    ) }
    private val attendanceFeature by attendanceFeatureDelegate
    val attendanceState: StateFlow<StudentAttendanceUiState> get() = attendanceFeature.state
    private var loadJob: Job? = null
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
        attendanceFeature.refresh(context, sessionUserId)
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
        gradesFeature.refresh(context, sessionUserId)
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
        if (gradesFeatureDelegate.isInitialized()) gradesFeature.onNetworkLoss(context, revision)
        if (attendanceFeatureDelegate.isInitialized()) attendanceFeature.onNetworkLoss(context, revision)
        // Discard the online response. Only the encrypted allowlisted snapshot can be used offline.
        subjectsFeature.onNetworkLoss(context, activeSessionUserId)
        scheduleFeature.onNetworkLoss(context, activeSessionUserId)
    }

    fun clear() {
        loadJob?.cancel()
        loadJob = null
        if (subjectsFeatureDelegate.isInitialized()) subjectsFeature.clear()
        if (scheduleFeatureDelegate.isInitialized()) scheduleFeature.clear()
        if (gradesFeatureDelegate.isInitialized()) gradesFeature.clear()
        if (attendanceFeatureDelegate.isInitialized()) attendanceFeature.clear()
        mutableState.value = StudentDashboardUiState.Idle
        activeContext = null
        activeSessionUserId = null
    }

    private fun prepareContext(context: MobileContext, sessionUserId: String?) {
        if (activeContext != context || activeSessionUserId != sessionUserId) clear()
        activeContext = context
        activeSessionUserId = sessionUserId
    }

    fun clearSchedule() {
        if (scheduleFeatureDelegate.isInitialized()) scheduleFeature.clear()
    }

    fun clearGrades() { if (gradesFeatureDelegate.isInitialized()) gradesFeature.clear() }

    fun clearAttendance() { if (attendanceFeatureDelegate.isInitialized()) attendanceFeature.clear() }

    fun loadGrades(
        context: MobileContext,
        academicPeriodId: String? = null,
        sessionUserId: String? = null,
    ) {
        prepareContext(context, sessionUserId)
        gradesFeature.load(context, academicPeriodId, sessionUserId)
    }

    fun loadAttendance(
        context: MobileContext,
        academicPeriodId: String? = null,
        sessionUserId: String? = null,
    ) {
        prepareContext(context, sessionUserId)
        attendanceFeature.load(context, com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(academicPeriodId = academicPeriodId), sessionUserId)
    }

    fun loadAttendance(context: MobileContext, filters: StudentAttendanceFilters, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        attendanceFeature.load(context, filters, sessionUserId)
    }

    fun loadSubjects(context: MobileContext, sessionUserId: String? = null) =
        loadSubjects(context, storedOnly = needsOnlineVerification(), sessionUserId)

    private fun loadSubjects(context: MobileContext, storedOnly: Boolean, sessionUserId: String? = activeSessionUserId) {
        prepareContext(context, sessionUserId)
        subjectsFeature.load(context, sessionUserId, storedOnly)
    }

    fun loadSchedule(context: MobileContext, sessionUserId: String? = null) =
        loadSchedule(context, storedOnly = needsOnlineVerification(), sessionUserId)

    private fun loadSchedule(context: MobileContext, storedOnly: Boolean, sessionUserId: String? = activeSessionUserId) {
        prepareContext(context, sessionUserId)
        scheduleFeature.load(context, sessionUserId, storedOnly)
    }

    // A new frame after resuming must not rely on a timer suspended during device sleep.
    fun recheckOfflineSnapshotAccess() {
        discardOnlineStatesAfterNetworkLoss()
        if (gradesFeatureDelegate.isInitialized()) gradesFeature.recheckAuthorization()
        if (attendanceFeatureDelegate.isInitialized()) attendanceFeature.recheckAuthorization()
        if (subjectsFeatureDelegate.isInitialized()) subjectsFeature.recheckAuthorization()
        if (scheduleFeatureDelegate.isInitialized()) scheduleFeature.recheckAuthorization()
    }

    fun clearSubjectDetail() {
        subjectsFeature.clearDetail()
    }

    fun loadSubjectDetail(context: MobileContext, assignmentId: String, sessionUserId: String? = null) {
        prepareContext(context, sessionUserId)
        subjectsFeature.loadDetail(context, assignmentId, sessionUserId)
    }

    private fun isCurrentContext(context: MobileContext, sessionUserId: String?): Boolean =
        activeContext == context && activeSessionUserId == sessionUserId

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
