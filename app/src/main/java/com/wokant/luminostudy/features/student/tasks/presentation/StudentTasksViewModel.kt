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

data class StudentTasksScope(val userId: String, val schoolId: String, val networkRevision: Long)

@HiltViewModel
class StudentTasksViewModel @Inject constructor(
    private val repository: StudentTasksRepository,
    private val connectivity: ConnectivityRestorationEvents,
) : ViewModel() {
    private val mutableState = MutableStateFlow<StudentTasksUiState>(StudentTasksUiState.Loading)
    val state: StateFlow<StudentTasksUiState> = mutableState.asStateFlow()
    private val mutableYears = MutableStateFlow<List<StudentTaskYear>>(emptyList())
    val years = mutableYears.asStateFlow()
    private val mutableYear = MutableStateFlow<String?>(null)
    val year = mutableYear.asStateFlow()
    private val mutableDetail = MutableStateFlow<StudentTaskDetailState>(StudentTaskDetailState.Loading)
    val detail = mutableDetail.asStateFlow()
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
                if (token == detailRevision) mutableDetail.value = StudentTaskDetailState.Content(task)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (token == detailRevision) mutableDetail.value = StudentTaskDetailState.Error }
        }
    }

    fun clearDetail() {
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
