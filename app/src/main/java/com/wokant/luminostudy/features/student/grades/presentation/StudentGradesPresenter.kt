package com.wokant.luminostudy.features.student.grades.presentation

import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFailureMapper
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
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

/** Grades-specific presentation state, query lifecycle and offline authorization. */
internal class StudentGradesPresenter(
    private val source: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents,
    private val scope: CoroutineScope,
    private val needsOnlineVerification: () -> Boolean,
) {
    private val mutableState = MutableStateFlow<StudentGradesUiState>(StudentGradesUiState.Idle)
    val state: StateFlow<StudentGradesUiState> = mutableState.asStateFlow()

    private var context: MobileContext? = null
    private var userId: String? = null
    private var activePeriodId: String? = null
    private var requestJob: Job? = null
    private var requestKey: Triple<MobileContext, String?, String?>? = null
    private var authorizationJob: Job? = null

    fun load(context: MobileContext, periodId: String?, userId: String?) {
        prepareContext(context, userId)
        activePeriodId = periodId
        val key = Triple(context, userId, periodId)
        if (requestJob?.isActive == true && requestKey == key) return
        requestJob?.cancel()
        authorizationJob?.cancel()
        authorizationJob = null
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentGradesUiState.Idle
            return
        }
        if (needsOnlineVerification()) {
            mutableState.value = StudentGradesUiState.NetworkUnavailable
            return
        }
        requestKey = key
        requestJob = scope.launch {
            mutableState.value = StudentGradesUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                source.loadGradesSnapshot(StudentDashboardContext(context.schoolId), periodId).fold(
                    onSuccess = { snapshot ->
                        coroutineContext.ensureActive()
                        val grades = snapshot.value
                        mutableState.value = if (grades.items.isEmpty()) {
                            StudentGradesUiState.Empty(grades, snapshot.status)
                        } else StudentGradesUiState.Success(grades, snapshot.status)
                        monitorAuthorization(snapshot.status)
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        mutableState.value = StudentDashboardFailureMapper.grades(failure)
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                mutableState.value = StudentGradesUiState.RequestFailed
            } finally {
                if (requestKey == key) requestKey = null
            }
        }
    }

    fun refresh(context: MobileContext, userId: String?) {
        if (this.context == context && this.userId == userId && !needsOnlineVerification()) {
            load(context, activePeriodId, userId)
        }
    }

    fun onNetworkLoss(context: MobileContext, lossRevision: Long) {
        if (this.context != context || mutableState.value == StudentGradesUiState.Idle) return
        val current = mutableState.value as? StudentGradesUiState.Success
        if (current?.snapshotStatus?.offline == true) return
        requestJob?.cancel()
        mutableState.value = StudentGradesUiState.NetworkUnavailable
        activePeriodId?.let { loadStored(context, it, lossRevision) }
    }

    fun recheckAuthorization() {
        val status = when (val current = mutableState.value) {
            is StudentGradesUiState.Success -> current.snapshotStatus
            is StudentGradesUiState.Empty -> current.snapshotStatus
            else -> null
        } ?: return
        if (status.offline && status.displayAuthorization?.isValid() != true) {
            authorizationJob?.cancel()
            authorizationJob = null
            mutableState.value = StudentGradesUiState.NetworkUnavailable
        }
    }

    fun clear() {
        requestJob?.cancel(); requestJob = null
        requestKey = null
        authorizationJob?.cancel(); authorizationJob = null
        activePeriodId = null
        context = null
        userId = null
        mutableState.value = StudentGradesUiState.Idle
    }

    private fun prepareContext(context: MobileContext, userId: String?) {
        if (this.context != context || this.userId != userId) clear()
        this.context = context
        this.userId = userId
    }

    private fun loadStored(context: MobileContext, periodId: String, lossRevision: Long) {
        val key = Triple(context, userId, periodId)
        requestKey = key
        requestJob = scope.launch {
            val snapshot = runCatching {
                source.readStoredGrades(StudentDashboardContext(context.schoolId), periodId)
            }.getOrNull()
            currentCoroutineContext().ensureActive()
            if (this@StudentGradesPresenter.context != context ||
                connectivity.network.value.lossRevision != lossRevision || !connectivity.isKnownOffline()
            ) return@launch
            val grant = snapshot?.status?.displayAuthorization
            if (snapshot == null || !snapshot.status.offline || grant?.isValid() != true) {
                mutableState.value = StudentGradesUiState.NetworkUnavailable
                return@launch
            }
            mutableState.value = if (snapshot.value.items.isEmpty()) {
                StudentGradesUiState.Empty(snapshot.value, snapshot.status)
            } else StudentGradesUiState.Success(snapshot.value, snapshot.status)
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
