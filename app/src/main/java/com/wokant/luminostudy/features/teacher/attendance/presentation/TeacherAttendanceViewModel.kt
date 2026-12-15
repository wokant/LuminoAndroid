package com.wokant.luminostudy.features.teacher.attendance.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.teacher.attendance.domain.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TeacherAttendanceScope(val userId: String, val schoolId: String, val assignmentId: String, val generation: String)
sealed interface TeacherAttendanceState {
    data object Loading : TeacherAttendanceState
    data class Content(val book: TeacherAttendanceBook) : TeacherAttendanceState
    data object Saving : TeacherAttendanceState
    data object Uncertain : TeacherAttendanceState
    data object ConnectionRequired : TeacherAttendanceState
    data object Error : TeacherAttendanceState
}

@HiltViewModel
class TeacherAttendanceViewModel @Inject constructor(private val repository: TeacherAttendanceRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<TeacherAttendanceState>(TeacherAttendanceState.Loading)
    val state = mutableState.asStateFlow()
    private var scope: TeacherAttendanceScope? = null
    private var date = ""
    private var generation = 0L
    private var job: Job? = null
    private var pending: TeacherAttendanceWrite? = null
    private var reviewed: TeacherAttendanceBook? = null

    fun pendingDate(request: TeacherAttendanceScope): String? = if (scope == request) pending?.date else null

    fun stateFor(request: TeacherAttendanceScope, day: String, observed: TeacherAttendanceState = state.value) =
        if (scope == request && date == day) observed else TeacherAttendanceState.Loading

    fun load(request: TeacherAttendanceScope, day: String) {
        if (scope == request && pending != null) {
            if (mutableState.value == TeacherAttendanceState.Uncertain) reconcile()
            return
        }
        clear()
        scope = request
        date = day
        val current = generation
        job = viewModelScope.launch {
            try {
                val book = repository.load(request.schoolId, request.assignmentId, day)
                if (generation == current) mutableState.value = TeacherAttendanceState.Content(book)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: java.io.IOException) { if (generation == current) mutableState.value = TeacherAttendanceState.ConnectionRequired }
            catch (_: Exception) { if (generation == current) mutableState.value = TeacherAttendanceState.Error }
        }
    }

    fun save(enrollmentId: String, status: TeacherAttendanceStatus, note: String?) {
        val request = scope ?: return
        val book = (mutableState.value as? TeacherAttendanceState.Content)?.book ?: return
        val student = book.students.firstOrNull { it.enrollmentId == enrollmentId } ?: return
        if (!book.writable || (note?.length ?: 0) > 500) return
        val day = date
        val effectiveNote = note ?: student.record?.note
        val write = TeacherAttendanceWrite(request.assignmentId, day,
            listOf(TeacherAttendanceWrite.Record(enrollmentId, status, effectiveNote, student.record?.updatedAt)))
        pending = write
        mutableState.value = TeacherAttendanceState.Saving
        val current = generation
        job = viewModelScope.launch {
            try {
                val receipt = repository.save(request.schoolId, write).single()
                require(receipt.enrollmentId == enrollmentId && receipt.status == status && receipt.note == effectiveNote)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* The write may have reached the server. Never resend. */ }
            if (generation != current) return@launch
            val refreshed = try { repository.load(request.schoolId, request.assignmentId, day) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (generation != current) return@launch
            val record = refreshed?.students?.firstOrNull { it.enrollmentId == enrollmentId }?.record
            mutableState.value = if (record?.status == status && record.note == effectiveNote &&
                record.updatedAt != write.records.single().expectedUpdatedAt) {
                pending = null
                TeacherAttendanceState.Content(refreshed)
            } else {
                reviewed = refreshed
                TeacherAttendanceState.Uncertain
            }
        }
    }

    fun reconcile() {
        val request = scope ?: return
        val write = pending ?: return
        if (job?.isActive == true) return
        mutableState.value = TeacherAttendanceState.Saving
        val record = write.records.single()
        val current = generation
        job = viewModelScope.launch {
            val book = try { repository.load(request.schoolId, request.assignmentId, write.date) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (generation != current) return@launch
            val result = book?.students?.firstOrNull { it.enrollmentId == record.enrollmentId }?.record
            if (result != null && result.status == record.status && result.note == record.note &&
                result.updatedAt != record.expectedUpdatedAt) {
                pending = null
                mutableState.value = TeacherAttendanceState.Content(book)
            } else {
                reviewed = book
                mutableState.value = TeacherAttendanceState.Uncertain
            }
        }
    }

    fun canDiscard() = mutableState.value == TeacherAttendanceState.Uncertain && reviewed != null && pending != null
    fun reviewedValue(): String? {
        val book = reviewed ?: return null
        val record = pending?.records?.firstOrNull() ?: return null
        val current = book.students.firstOrNull { it.enrollmentId == record.enrollmentId }?.record ?: return "—"
        return listOfNotNull(current.status.name, current.note).joinToString(" · ")
    }
    fun discardPendingAfterReview() {
        val book = reviewed ?: return
        if (!canDiscard()) return
        pending = null
        reviewed = null
        mutableState.value = TeacherAttendanceState.Content(book)
    }

    fun clear() {
        generation++
        job?.cancel()
        job = null
        scope = null
        pending = null
        reviewed = null
        date = ""
        mutableState.value = TeacherAttendanceState.Loading
    }
}
