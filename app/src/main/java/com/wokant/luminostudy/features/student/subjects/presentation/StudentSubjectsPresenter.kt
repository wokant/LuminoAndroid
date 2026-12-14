package com.wokant.luminostudy.features.student.subjects.presentation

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

/** Owns subject list/detail presentation state and request lifecycle. */
internal class StudentSubjectsPresenter(
    private val loadStudentDashboard: LoadStudentDashboard,
    private val connectivity: ConnectivityRestorationEvents,
    private val scope: CoroutineScope,
    private val needsOnlineVerification: () -> Boolean,
    private val isCurrentContext: (MobileContext, String?) -> Boolean,
) {
    private val mutableState = MutableStateFlow<StudentSubjectsUiState>(StudentSubjectsUiState.Idle)
    val state: StateFlow<StudentSubjectsUiState> = mutableState.asStateFlow()
    private val mutableDetailState = MutableStateFlow<StudentSubjectDetailUiState>(StudentSubjectDetailUiState.Idle)
    val detailState: StateFlow<StudentSubjectDetailUiState> = mutableDetailState.asStateFlow()

    private var activeContext: Pair<MobileContext, String?>? = null
    private var requestKey: Pair<MobileContext, String?>? = null
    private var requestJob: Job? = null
    private var displayAuthorizationJob: Job? = null
    private var detailJob: Job? = null

    fun clear() {
        requestJob?.cancel(); requestJob = null
        displayAuthorizationJob?.cancel(); displayAuthorizationJob = null
        detailJob?.cancel(); detailJob = null
        requestKey = null
        activeContext = null
        mutableState.value = StudentSubjectsUiState.Idle
        mutableDetailState.value = StudentSubjectDetailUiState.Idle
    }

    fun clearDetail() {
        detailJob?.cancel(); detailJob = null
        mutableDetailState.value = StudentSubjectDetailUiState.Idle
    }

    fun load(context: MobileContext, sessionUserId: String?, storedOnly: Boolean = needsOnlineVerification()) {
        val key = context to sessionUserId
        activeContext = key
        if (requestJob?.isActive == true && requestKey == key) return
        requestJob?.cancel()
        displayAuthorizationJob?.cancel(); displayAuthorizationJob = null
        clearDetail()
        if (context.role != MobileRole.STUDENT) {
            mutableState.value = StudentSubjectsUiState.Idle
            return
        }
        requestKey = key
        requestJob = scope.launch {
            mutableState.value = StudentSubjectsUiState.Loading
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
                        if (!isCurrentContext(context, sessionUserId)) return@fold
                        val status = snapshot.status
                        val authorization = status.displayAuthorization
                        mutableState.value = when {
                            (status.offline && authorization?.isValid() != true) ||
                                (!status.offline && needsOnlineVerification()) -> StudentSubjectsUiState.NetworkUnavailable
                            snapshot.value.isEmpty() -> StudentSubjectsUiState.Empty
                            else -> StudentSubjectsUiState.Success(snapshot.value, status)
                        }
                        if (authorization != null && mutableState.value is StudentSubjectsUiState.Success) {
                            displayAuthorizationJob = scope.launch {
                                authorization.awaitEnd()
                                recheckAuthorization()
                            }
                        }
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        if (isCurrentContext(context, sessionUserId)) {
                            mutableState.value = StudentDashboardFailureMapper.subjects(failure)
                        }
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                if (isCurrentContext(context, sessionUserId)) mutableState.value = StudentSubjectsUiState.RequestFailed
            } finally {
                if (requestKey == key) requestKey = null
            }
        }
    }

    fun loadDetail(context: MobileContext, assignmentId: String, sessionUserId: String?) {
        clearDetail()
        if (context.role != MobileRole.STUDENT) return
        if (needsOnlineVerification()) {
            mutableDetailState.value = StudentSubjectDetailUiState.NetworkUnavailable
            return
        }
        detailJob = scope.launch {
            mutableDetailState.value = StudentSubjectDetailUiState.Loading
            try {
                val coroutineContext = currentCoroutineContext()
                loadStudentDashboard.loadSubjectDetail(StudentDashboardContext(context.schoolId), assignmentId).fold(
                    onSuccess = { detail ->
                        coroutineContext.ensureActive()
                        if (isCurrentContext(context, sessionUserId)) {
                            mutableDetailState.value = StudentSubjectDetailUiState.Success(detail)
                        }
                    },
                    onFailure = { failure ->
                        coroutineContext.ensureActive()
                        if (isCurrentContext(context, sessionUserId)) {
                            mutableDetailState.value = StudentDashboardFailureMapper.subjectDetail(failure)
                        }
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                if (isCurrentContext(context, sessionUserId)) mutableDetailState.value = StudentSubjectDetailUiState.RequestFailed
            }
        }
    }

    fun onNetworkLoss(context: MobileContext, sessionUserId: String?) {
        if (activeContext?.first != context || state.value == StudentSubjectsUiState.Idle) return
        if ((state.value as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline != true) {
            requestJob?.cancel()
            clearDetail()
            mutableState.value = StudentSubjectsUiState.NetworkUnavailable
            load(context, sessionUserId, storedOnly = true)
        }
    }

    fun recheckAuthorization() {
        val snapshot = (state.value as? StudentSubjectsUiState.Success)?.snapshotStatus ?: return
        if (snapshot.offline && snapshot.displayAuthorization?.isValid() != true) {
            displayAuthorizationJob?.cancel(); displayAuthorizationJob = null
            mutableState.value = StudentSubjectsUiState.NetworkUnavailable
            clearDetail()
        }
    }
}
