package com.wokant.luminostudy.features.teacher.grades.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.teacher.grades.domain.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TeacherGradesScope(val userId: String, val schoolId: String, val assignmentId: String, val generation: String)
sealed interface TeacherGradesState {
    data object Loading : TeacherGradesState
    data class Content(val book: TeacherGradebook) : TeacherGradesState
    data class Saving(val book: TeacherGradebook) : TeacherGradesState
    data class Uncertain(val book: TeacherGradebook?) : TeacherGradesState
    data object Error : TeacherGradesState
}

@HiltViewModel
class TeacherGradesViewModel @Inject constructor(private val repository: TeacherGradesRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<TeacherGradesState>(TeacherGradesState.Loading)
    val state = mutableState.asStateFlow()
    private var scope: TeacherGradesScope? = null
    private var generation = 0L
    private var job: Job? = null

    fun stateFor(request: TeacherGradesScope, observed: TeacherGradesState = state.value) =
        if (scope == request) observed else TeacherGradesState.Loading

    fun load(request: TeacherGradesScope) {
        clear()
        scope = request
        val current = generation
        job = viewModelScope.launch {
            try {
                val book = repository.load(request.schoolId, request.assignmentId)
                if (generation == current) mutableState.value = TeacherGradesState.Content(book)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (generation == current) mutableState.value = TeacherGradesState.Error }
        }
    }

    fun save(assessmentId: String, enrollmentId: String, score: String, comment: String?, reason: String?) {
        val request = scope ?: return
        val book = (mutableState.value as? TeacherGradesState.Content)?.book ?: return
        val assessment = book.assessments.firstOrNull { it.id == assessmentId } ?: return
        if (book.periods.firstOrNull { it.id == assessment.academicPeriodId }?.isClosed != false) return
        val student = book.students.firstOrNull { it.enrollmentId == enrollmentId } ?: return
        val existing = student.grades.firstOrNull { it.assessmentId == assessmentId }
        val value = score.toBigDecimalOrNull() ?: return
        val minimum = assessment.minimum.toBigDecimalOrNull() ?: return
        val maximum = assessment.maximum.toBigDecimalOrNull() ?: return
        val maxScore = assessment.maxScore.toBigDecimalOrNull() ?: return
        if (!score.matches(Regex("[0-9]+(\\.[0-9]+)?")) || value < minimum || value > maximum || value > maxScore ||
            (comment?.length ?: 0) > 500 || (reason?.length ?: 0) > 300 || (existing != null && reason.isNullOrBlank())) return
        val write = TeacherGradeWrite(assessmentId, enrollmentId, score, comment, reason, existing?.updatedAt)
        mutableState.value = TeacherGradesState.Saving(book)
        val current = generation
        job = viewModelScope.launch {
            try {
                val receipt = repository.save(request.schoolId, write)
                require(receipt.assessmentId == assessmentId && receipt.enrollmentId == enrollmentId &&
                    receipt.score.toBigDecimalOrNull()?.compareTo(value) == 0)
                val refreshed = repository.load(request.schoolId, request.assignmentId)
                if (generation == current) mutableState.value = TeacherGradesState.Content(refreshed)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                // Never retry a write. Reconcile with one authorized read.
                val refreshed = try { repository.load(request.schoolId, request.assignmentId) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { null }
                if (generation != current) return@launch
                val grade = refreshed?.students?.firstOrNull { it.enrollmentId == enrollmentId }?.grades?.firstOrNull { it.assessmentId == assessmentId }
                mutableState.value = if (grade != null && grade.score.toBigDecimalOrNull()?.compareTo(value) == 0 && grade.comment == comment)
                    TeacherGradesState.Content(refreshed) else TeacherGradesState.Uncertain(refreshed)
            }
        }
    }

    fun clear() {
        generation++
        job?.cancel()
        job = null
        scope = null
        mutableState.value = TeacherGradesState.Loading
    }
}
