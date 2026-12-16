package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.lifecycle.viewModelScope
import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface AuthoringState {
    data object Loading : AuthoringState
    data class Editing(val options: TeacherTaskOptions, val task: TeacherTask?) : AuthoringState
    data object Saving : AuthoringState
    data class Saved(val task: TeacherTask) : AuthoringState
    data object Conflict : AuthoringState
    data object Uncertain : AuthoringState
    data object Unavailable : AuthoringState
}

class TeacherTaskAuthoringModel(
    private val repository: TeacherTasksRepository,
    private val launch: (suspend () -> Unit) -> Job,
) {
    private val mutableState = MutableStateFlow<AuthoringState>(AuthoringState.Loading)
    val state = mutableState.asStateFlow()
    private var scope: TeacherTasksScope? = null
    private var original: TeacherTask? = null
    private var requestId = UUID.randomUUID().toString()
    private var create: TeacherTaskCreate? = null
    private var update: TeacherTaskUpdate? = null
    private var target: String? = null
    private var job: Job? = null
    private var generation = 0L

    fun open(request: TeacherTasksScope, task: TeacherTask?) {
        clear()
        scope = request
        original = task
        val current = generation
        job = launch {
            try {
                val options = repository.options(request.schoolId, request.assignmentId)
                if (generation == current) mutableState.value = AuthoringState.Editing(options, task)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (generation == current) mutableState.value = AuthoringState.Unavailable }
        }
    }

    fun save(title: String, description: String, dueAt: String?, score: String, periodId: String, scaleId: String, publish: Boolean) {
        val request = scope ?: return
        val editing = mutableState.value as? AuthoringState.Editing ?: return
        val options = editing.options
        val scale = options.scales.firstOrNull { it.id == scaleId } ?: return
        val value = score.toBigDecimalOrNull() ?: return
        val max = scale.maximum.toBigDecimalOrNull() ?: return
        val min = scale.minimum.toBigDecimalOrNull() ?: return
        if (title.isBlank() || title.length > 150 || description.length > 10000 ||
            !score.matches(Regex("""\d{1,6}(\.\d{1,2})?""")) || value.signum() <= 0 || value < min || value > max ||
            options.periods.none { it.id == periodId && !it.closed }) return
        val old = original
        val input = TeacherTaskCreate(requestId, request.assignmentId, periodId, scaleId, title.trim(),
            description.trim().ifEmpty { null }, dueAt, score)
        val patch = old?.let { TeacherTaskUpdate(it.updatedAt, title.trim(), description.trim(), dueAt, score, if (publish) "PUBLISHED" else null) }
        create = if (old == null) input else null
        update = patch
        target = old?.id ?: requestId
        mutableState.value = AuthoringState.Saving
        val current = generation
        job = launch {
            try {
                val result = if (patch == null) repository.create(request.schoolId, input)
                    else repository.update(request.schoolId, old!!.id, patch)
                require(result.teachingAssignmentId == request.assignmentId)
                if (generation == current) { create = null; update = null; target = null; mutableState.value = AuthoringState.Saved(result) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (generation != current) return@launch
                if (error is ApiFailure.Http && error.statusCode == 409) mutableState.value = AuthoringState.Conflict
                else { mutableState.value = AuthoringState.Uncertain; reconcile() }
            }
        }
    }

    fun reconcile() {
        val request = scope ?: return
        val id = target ?: return
        val conflict = mutableState.value == AuthoringState.Conflict
        val current = generation
        mutableState.value = AuthoringState.Saving
        job = launch {
            val result = try { repository.detail(request.schoolId, request.assignmentId, id) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            if (generation != current) return@launch
            val input = create
            val patch = update
            val matches = result != null && if (input != null) {
                result.id == input.requestId && result.title == input.title && result.description == input.description &&
                    sameDate(result.dueAt, input.dueAt) && result.maxScore.toBigDecimalOrNull() == input.maxScore.toBigDecimalOrNull() && result.status == "DRAFT"
            } else if (patch != null) {
                result.updatedAt != patch.expectedUpdatedAt && result.title == patch.title && result.description == patch.description &&
                    (patch.dueAt == null || sameDate(result.dueAt, patch.dueAt)) &&
                    result.maxScore.toBigDecimalOrNull() == patch.maxScore.toBigDecimalOrNull() &&
                    (patch.status == null || result.status == patch.status)
            } else false
            if (!conflict && matches && result != null) {
                create = null; update = null; target = null; mutableState.value = AuthoringState.Saved(result)
            } else {
                if (conflict && result != null) {
                    original = result
                    val options = try { repository.options(request.schoolId, request.assignmentId) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { null }
                    if (generation != current) return@launch
                    mutableState.value = if (options == null) AuthoringState.Conflict else AuthoringState.Editing(options, result)
                } else mutableState.value = if (conflict) AuthoringState.Conflict else AuthoringState.Uncertain
            }
        }
    }

    private fun sameDate(first: String?, second: String?): Boolean {
        if (first == null || second == null) return first == second
        return runCatching { java.time.Instant.parse(first) == java.time.Instant.parse(second) }.getOrDefault(false)
    }

    fun clear() {
        generation++
        job?.cancel(); job = null
        scope = null; original = null; create = null; update = null; target = null
        requestId = UUID.randomUUID().toString()
        mutableState.value = AuthoringState.Loading
    }
}
