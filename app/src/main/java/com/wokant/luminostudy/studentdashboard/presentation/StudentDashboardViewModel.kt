package com.wokant.luminostudy.studentdashboard.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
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
    private val loadStudentDashboard: LoadStudentDashboard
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
    private var gradesJob: Job? = null
    private var attendanceJob: Job? = null
    private var activeSchoolId: String? = null
    private var activeRole: MobileRole? = null

    fun clear() {
        loadJob?.cancel()
        loadJob = null
        subjectDetailJob?.cancel()
        subjectDetailJob = null
        subjectsJob?.cancel()
        subjectsJob = null
        scheduleJob?.cancel()
        scheduleJob = null
        clearGrades()
        clearAttendance()
        mutableState.value = StudentDashboardUiState.Idle
        mutableSubjectDetailState.value = StudentSubjectDetailUiState.Idle
        mutableSubjectsState.value = StudentSubjectsUiState.Idle
        mutableScheduleState.value = StudentScheduleUiState.Idle
        activeSchoolId = null
        activeRole = null
    }

    private fun prepareContext(context: MobileContext) {
        if (activeSchoolId != context.schoolId || activeRole != context.role) clear()
        activeSchoolId = context.schoolId
        activeRole = context.role
    }

    fun clearSchedule() {
        scheduleJob?.cancel()
        scheduleJob = null
        mutableScheduleState.value = StudentScheduleUiState.Idle
    }

    fun clearGrades() {
        gradesJob?.cancel()
        gradesJob = null
        mutableGradesState.value = StudentGradesUiState.Idle
    }

    fun clearAttendance() {
        attendanceJob?.cancel()
        attendanceJob = null
        mutableAttendanceState.value = StudentAttendanceUiState.Idle
    }

    fun loadGrades(context: MobileContext, academicPeriodId: String? = null) {
        prepareContext(context)
        gradesJob?.cancel()
        if (context.role != MobileRole.STUDENT) {
            mutableGradesState.value = StudentGradesUiState.Idle
            return
        }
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
            }
        }
    }

    fun loadAttendance(context: MobileContext, academicPeriodId: String? = null) =
        loadAttendance(context, StudentAttendanceFilters(academicPeriodId = academicPeriodId))

    fun loadAttendance(context: MobileContext, filters: StudentAttendanceFilters) {
        prepareContext(context)
        attendanceJob?.cancel()
        if (context.role != MobileRole.STUDENT) {
            mutableAttendanceState.value = StudentAttendanceUiState.Idle
            return
        }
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
            }
        }
    }

    fun clearSubjectDetail() {
        subjectDetailJob?.cancel()
        subjectDetailJob = null
        mutableSubjectDetailState.value = StudentSubjectDetailUiState.Idle
    }

    fun loadSubjects(context: MobileContext) {
        prepareContext(context)
        subjectsJob?.cancel()
        if (context.role != MobileRole.STUDENT) {
            mutableSubjectsState.value = StudentSubjectsUiState.Idle
            return
        }
        subjectsJob = viewModelScope.launch {
            mutableSubjectsState.value = StudentSubjectsUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadSubjectsSnapshot(StudentDashboardContext(context.schoolId)).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val subjects = snapshot.value
                        mutableSubjectsState.value = if (subjects.isEmpty()) StudentSubjectsUiState.Empty
                        else StudentSubjectsUiState.Success(subjects, snapshot.status)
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
            }
        }
    }

    fun loadSchedule(context: MobileContext) {
        prepareContext(context)
        scheduleJob?.cancel()
        if (context.role != MobileRole.STUDENT) {
            mutableScheduleState.value = StudentScheduleUiState.Idle
            return
        }
        scheduleJob = viewModelScope.launch {
            mutableScheduleState.value = StudentScheduleUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadScheduleSnapshot(StudentDashboardContext(context.schoolId)).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val entries = snapshot.value
                        mutableScheduleState.value = if (entries.isEmpty()) StudentScheduleUiState.Empty
                        else StudentScheduleUiState.Success(entries, snapshot.status)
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
            }
        }
    }

    fun loadSubjectDetail(context: MobileContext, assignmentId: String) {
        prepareContext(context)
        clearSubjectDetail()
        if (context.role != MobileRole.STUDENT) return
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

    fun load(context: MobileContext) {
        prepareContext(context)
        loadJob?.cancel()
        loadJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentDashboardUiState.Idle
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
    fun refresh(context: MobileContext) {
        prepareContext(context)
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentDashboardUiState.Idle
            return
        }
        if (loadJob?.isActive == true) return

        val currentDashboard = when (val current = mutableState.value) {
            is StudentDashboardUiState.Success -> current.dashboard
            is StudentDashboardUiState.Refreshing -> current.dashboard
            else -> null
        }
        if (currentDashboard == null) {
            load(context)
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
