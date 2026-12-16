package com.wokant.luminostudy.features.student.tasks.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.features.student.tasks.domain.*
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface StudentTasksUiState {
    data object Loading : StudentTasksUiState
    data object Empty : StudentTasksUiState
    data object ConnectionRequired : StudentTasksUiState
    data object Error : StudentTasksUiState
    data class Content(val tasks: List<StudentTaskSummary>) : StudentTasksUiState
}

sealed interface StudentTaskDetailState {
    data object Loading : StudentTaskDetailState
    data object ConnectionRequired : StudentTaskDetailState
    data object Error : StudentTaskDetailState
    data class Content(val task: StudentTaskDetail) : StudentTaskDetailState
}

sealed interface StudentTaskResultState {
    data object Loading : StudentTaskResultState
    data object Error : StudentTaskResultState
    data class Content(val result: StudentTaskResult) : StudentTaskResultState
}

enum class StudentSubmissionState { EDITING, SENDING, CHECKING, CONFIRMED, UNCERTAIN, REJECTED }
data class StudentWriteKey(val user: String, val school: String, val year: String, val task: String)

data class StudentTasksScope(val userId: String, val schoolId: String, val networkRevision: Long)

@HiltViewModel
class StudentTasksViewModel @Inject constructor(
    private val repository: StudentTasksRepository,
    private val connectivity: ConnectivityRestorationEvents,
    private val writeStore: StudentTaskWriteStore,
) : ViewModel() {
    private val mutableState = MutableStateFlow<StudentTasksUiState>(StudentTasksUiState.Loading)
    val state: StateFlow<StudentTasksUiState> = mutableState.asStateFlow()
    private val mutableYears = MutableStateFlow<List<StudentTaskYear>>(emptyList())
    val years = mutableYears.asStateFlow()
    private val mutableYear = MutableStateFlow<String?>(null)
    val year = mutableYear.asStateFlow()
    private val mutableDetail = MutableStateFlow<StudentTaskDetailState>(StudentTaskDetailState.Loading)
    val detail = mutableDetail.asStateFlow()
    private val mutableSubmission = MutableStateFlow(StudentSubmissionState.EDITING)
    val submission = mutableSubmission.asStateFlow()
    private val mutableResult = MutableStateFlow<StudentTaskResultState>(StudentTaskResultState.Loading)
    val result = mutableResult.asStateFlow()
    private var resultJob: Job? = null
    private var resultRevision = 0L
    private var writeJob: Job? = null
    private var detailJob: Job? = null
    private var detailRevision = 0L
    private var detailId: String? = null
    private var scope: StudentTasksScope? = null
    private var revision = 0L
    private var job: Job? = null

    init {
        viewModelScope.launch {
            connectivity.network.collect { network -> if (network.offline) disconnect() }
        }
    }

    fun isCurrent(expected: StudentTasksScope): Boolean = scope == expected
    fun visibleState(expected: StudentTasksScope): StudentTasksUiState =
        if (scope == expected) mutableState.value else StudentTasksUiState.Loading
    fun visibleYears(expected: StudentTasksScope): List<StudentTaskYear> = if (scope == expected) mutableYears.value else emptyList()
    fun visibleYear(expected: StudentTasksScope): String? = if (scope == expected) mutableYear.value else null

    fun load(context: MobileContext, userId: String, online: Boolean) {
        clear()
        if (context.role != MobileRole.STUDENT) return
        val current = StudentTasksScope(userId, context.schoolId, connectivity.network.value.lossRevision)
        scope = current
        if (!online || connectivity.isKnownOffline()) { mutableState.value = StudentTasksUiState.ConnectionRequired; return }
        val token = revision
        job = viewModelScope.launch {
            try {
                val years = repository.years(current.schoolId)
                if (token != revision) return@launch
                mutableYears.value = years
                val selected = years.filter { it.isCurrent }.singleOrNull() ?: years.singleOrNull()
                if (selected == null) mutableState.value = StudentTasksUiState.Empty
                else select(selected.id, current)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (token == revision) mutableState.value = StudentTasksUiState.Error }
        }
    }

    fun select(yearId: String, expected: StudentTasksScope) {
        if (scope != expected || mutableYears.value.none { it.id == yearId } || connectivity.isKnownOffline()) return
        clearDetail()
        revision++
        val token = revision
        job?.cancel()
        mutableYear.value = yearId
        mutableState.value = StudentTasksUiState.Loading
        job = viewModelScope.launch {
            try {
                val rows = repository.list(expected.schoolId, yearId)
                if (token == revision) mutableState.value = if (rows.isEmpty()) StudentTasksUiState.Empty else StudentTasksUiState.Content(rows)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (token == revision) mutableState.value = StudentTasksUiState.Error }
        }
    }

    fun visibleDetail(expected: StudentTasksScope, taskId: String): StudentTaskDetailState =
        if (scope == expected && detailId == taskId) mutableDetail.value else StudentTaskDetailState.Loading

    fun loadDetail(taskId: String, expected: StudentTasksScope, online: Boolean) {
        clearDetail()
        val year = mutableYear.value ?: return
        val tasks = (mutableState.value as? StudentTasksUiState.Content)?.tasks ?: return
        if (scope != expected || tasks.none { it.id == taskId }) return
        detailId = taskId
        if (!online || connectivity.isKnownOffline()) {
            mutableDetail.value = StudentTaskDetailState.ConnectionRequired
            return
        }
        val token = detailRevision
        detailJob = viewModelScope.launch {
            try {
                val task = repository.detail(expected.schoolId, year, taskId)
                if (token == detailRevision) {
                    mutableDetail.value = StudentTaskDetailState.Content(task)
                    val key = StudentWriteKey(expected.userId, expected.schoolId, year, taskId)
                    if (runCatching { writeStore.contains(key) }.getOrDefault(true)) {
                        if (task.status in setOf("SUBMITTED", "GRADED")) {
                            runCatching { writeStore.remove(key) }
                            mutableSubmission.value = StudentSubmissionState.CONFIRMED
                        } else mutableSubmission.value = StudentSubmissionState.UNCERTAIN
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (token == detailRevision) mutableDetail.value = StudentTaskDetailState.Error }
        }
    }

    fun submit(text: String, expected: StudentTasksScope, taskId: String, online: Boolean) {
        val content = text.trim()
        val year = mutableYear.value ?: return
        val task = (mutableDetail.value as? StudentTaskDetailState.Content)?.task ?: return
        if (!online || connectivity.isKnownOffline() || scope != expected || detailId != taskId ||
            task.status != "PENDING" || task.periodClosed || !beforeDeadline(task.dueAt) ||
            mutableSubmission.value !in setOf(StudentSubmissionState.EDITING, StudentSubmissionState.REJECTED) ||
            content.isBlank() || content.length > 10000) return
        val key = StudentWriteKey(expected.userId, expected.schoolId, year, taskId)
        if (!runCatching { writeStore.claim(key) }.getOrDefault(false)) { mutableSubmission.value = StudentSubmissionState.UNCERTAIN; return }
        mutableSubmission.value = StudentSubmissionState.SENDING
        val token = detailRevision
        writeJob = viewModelScope.launch {
            try {
                repository.submit(expected.schoolId, year, taskId, content)
                if (token == detailRevision) {
                    // Keep the marker until a subsequent authorized read confirms the write.
                    mutableSubmission.value = StudentSubmissionState.CONFIRMED
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (token != detailRevision) return@launch
                if (e is com.wokant.luminostudy.network.ApiFailure.Http && e.statusCode in setOf(400, 401, 403, 404, 422)) {
                    runCatching { writeStore.remove(key) }
                    mutableSubmission.value = StudentSubmissionState.REJECTED
                } else {
                    mutableSubmission.value = StudentSubmissionState.UNCERTAIN
                    reconcile(expected, taskId, online)
                }
            }
        }
    }

    fun reconcile(expected: StudentTasksScope, taskId: String, online: Boolean) {
        val year = mutableYear.value ?: return
        if (!online || connectivity.isKnownOffline() || scope != expected || detailId != taskId ||
            mutableSubmission.value != StudentSubmissionState.UNCERTAIN) return
        val key = StudentWriteKey(expected.userId, expected.schoolId, year, taskId)
        val token = detailRevision
        mutableSubmission.value = StudentSubmissionState.CHECKING
        writeJob = viewModelScope.launch {
            val task = try { repository.detail(expected.schoolId, year, taskId) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            if (token != detailRevision) return@launch
            if (task != null && task.status in setOf("SUBMITTED", "GRADED")) {
                runCatching { writeStore.remove(key) }
                mutableDetail.value = StudentTaskDetailState.Content(task)
                mutableSubmission.value = StudentSubmissionState.CONFIRMED
            } else mutableSubmission.value = StudentSubmissionState.UNCERTAIN
        }
    }

    private fun beforeDeadline(value: String?): Boolean = value == null ||
        runCatching { !java.time.Instant.parse(value).isBefore(java.time.Instant.now()) }.getOrDefault(false)

    fun visibleResult(expected: StudentTasksScope, taskId: String): StudentTaskResultState =
        if (scope == expected && detailId == taskId) mutableResult.value else StudentTaskResultState.Loading

    fun loadResult(expected: StudentTasksScope, taskId: String) {
        val year = mutableYear.value ?: return
        if (scope != expected || detailId != taskId || connectivity.isKnownOffline()) return
        resultJob?.cancel()
        val token = ++resultRevision
        mutableResult.value = StudentTaskResultState.Loading
        resultJob = viewModelScope.launch {
            try {
                val result = repository.result(expected.schoolId, year, taskId)
                if (token == resultRevision && scope == expected && detailId == taskId)
                    mutableResult.value = StudentTaskResultState.Content(result)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (token == resultRevision) mutableResult.value = StudentTaskResultState.Error }
        }
    }

    fun clearDetail() {
        resultJob?.cancel()
        resultJob = null
        resultRevision++
        mutableResult.value = StudentTaskResultState.Loading
        writeJob?.cancel()
        writeJob = null
        mutableSubmission.value = StudentSubmissionState.EDITING
        detailRevision++
        detailJob?.cancel()
        detailJob = null
        detailId = null
        mutableDetail.value = StudentTaskDetailState.Loading
    }

    private fun disconnect() {
        clearDetail()
        if (scope == null) return
        revision++
        job?.cancel()
        mutableYears.value = emptyList()
        mutableYear.value = null
        mutableState.value = StudentTasksUiState.ConnectionRequired
    }
    fun clear() {
        clearDetail()
        revision++
        job?.cancel()
        job = null
        scope = null
        mutableYears.value = emptyList()
        mutableYear.value = null
        mutableState.value = StudentTasksUiState.Loading
    }
}
