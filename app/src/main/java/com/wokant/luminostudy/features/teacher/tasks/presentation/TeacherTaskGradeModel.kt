package com.wokant.luminostudy.features.teacher.tasks.presentation

import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class GradeState { EDITING, SAVING, SAVED, CONFLICT, UNCERTAIN, UNAVAILABLE }

class TeacherTaskGradeModel(private val repository: TeacherTasksRepository, private val launch: (suspend () -> Unit) -> Job) {
    private val mutableState = MutableStateFlow(GradeState.EDITING)
    val state = mutableState.asStateFlow()
    var latest: TeacherTaskSubmission? = null
        private set
    private var scope: TeacherTasksScope? = null
    private var task: TeacherTask? = null
    private var submission: TeacherTaskSubmission? = null
    private var pending: TeacherTaskGradeWrite? = null
    private var job: Job? = null
    private var generation = 0L

    fun open(request: TeacherTasksScope, task: TeacherTask, submission: TeacherTaskSubmission) {
        clear()
        if (task.teachingAssignmentId != request.assignmentId) {
            mutableState.value = GradeState.UNAVAILABLE
            return
        }
        scope = request
        this.task = task
        this.submission = submission
    }

    fun save(score: String, feedback: String): Boolean {
        val request = scope ?: return false
        val task = task ?: return false
        val row = submission ?: return false
        val value = score.toBigDecimalOrNull() ?: return false
        // The limits are supplied by the authorized task projection.
        val min = task.scaleMinimum.toBigDecimalOrNull() ?: return false
        val max = task.scaleMaximum.toBigDecimalOrNull() ?: return false
        val taskMax = task.maxScore.toBigDecimalOrNull() ?: return false
        if (state.value != GradeState.EDITING || task.status != "PUBLISHED" || task.periodClosed ||
            !score.matches(Regex("""\d{1,6}(\.\d{1,2})?""")) || value < min || value > max || value > taskMax ||
            feedback.length > 1000) return false
        val input = TeacherTaskGradeWrite(row.enrollmentId, row.id, row.grade?.updatedAt, score, feedback.trim().ifEmpty { null })
        pending = input
        mutableState.value = GradeState.SAVING
        val current = generation
        job = launch {
            try {
                val receipt = repository.grade(request.schoolId, task.id, input)
                require(receipt.score.toBigDecimalOrNull()?.compareTo(value) == 0 && receipt.feedback == input.feedback)
                if (generation == current) { pending = null; mutableState.value = GradeState.SAVED }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (generation != current) return@launch
                if (error is ApiFailure.Http && error.statusCode == 409) mutableState.value = GradeState.CONFLICT
                else { mutableState.value = GradeState.UNCERTAIN; reconcile() }
            }
        }
        return true
    }

    fun reconcile() {
        val request = scope ?: return
        val task = task ?: return
        val row = submission ?: return
        val input = pending ?: return
        val conflict = state.value == GradeState.CONFLICT
        if (!conflict && state.value != GradeState.UNCERTAIN) return
        mutableState.value = GradeState.SAVING
        val current = generation
        job = launch {
            val rows = try { repository.submissions(request.schoolId, request.assignmentId, task.id) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (generation != current) return@launch
            val result = rows?.firstOrNull { it.id == row.id && it.enrollmentId == row.enrollmentId }
            val grade = result?.grade
            if (!conflict && grade != null && grade.score.toBigDecimalOrNull()?.compareTo(input.score.toBigDecimal()) == 0 &&
                grade.feedback == input.feedback && grade.updatedAt != input.expectedGradeUpdatedAt) {
                pending = null
                mutableState.value = GradeState.SAVED
            } else {
                latest = result
                mutableState.value = if (conflict) GradeState.CONFLICT else GradeState.UNCERTAIN
            }
        }
    }

    fun acceptLatestAfterConflict() {
        val current = latest ?: return
        if (state.value != GradeState.CONFLICT) return
        submission = current
        pending = null
        mutableState.value = GradeState.EDITING
    }

    fun clear() {
        generation++
        job?.cancel(); job = null
        scope = null; task = null; submission = null; pending = null; latest = null
        mutableState.value = GradeState.EDITING
    }
}
