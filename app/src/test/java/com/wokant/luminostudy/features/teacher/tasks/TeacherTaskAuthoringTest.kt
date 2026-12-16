package com.wokant.luminostudy.features.teacher.tasks

import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.features.teacher.tasks.presentation.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherTaskAuthoringTest {
    @Test fun timeoutReconcilesWithoutResendingCreate() = runTest {
        val repository = Fake()
        val model = TeacherTaskAuthoringModel(repository) { block -> launch { block() } }
        model.open(TeacherTasksScope("teacher", "school", "assignment", "1"), null)
        runCurrent()
        model.save("Task", "Instructions", null, "5", "period", "scale", false)
        advanceUntilIdle()
        assertEquals(1, repository.writes)
        assertEquals(1, repository.reads)
        assertTrue(model.state.value is AuthoringState.Saved)
    }

    @Test fun invalidPeriodDoesNotWrite() = runTest {
        val repository = Fake()
        val model = TeacherTaskAuthoringModel(repository) { block -> launch { block() } }
        model.open(TeacherTasksScope("teacher", "school", "assignment", "1"), null)
        runCurrent()
        model.save("Task", "", null, "5", "closed", "scale", false)
        advanceUntilIdle()
        assertEquals(0, repository.writes)
    }

    private class Fake : TeacherTasksRepository {
        var writes = 0
        var reads = 0
        private var created: TeacherTask? = null
        override suspend fun grade(schoolId: String, taskId: String, input: TeacherTaskGradeWrite): TeacherTaskGradeReceipt = error("Unexpected")
            override suspend fun submissions(schoolId: String, assignmentId: String, taskId: String): List<com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTaskSubmission> = error("Unexpected")
            override suspend fun options(schoolId: String, assignmentId: String) =
            TeacherTaskOptions(listOf(TeacherTaskOptions.Period("period", "Period", false)),
                listOf(TeacherTaskOptions.Scale("scale", "Scale", "0", "5")))
        override suspend fun create(schoolId: String, input: TeacherTaskCreate): TeacherTask {
            writes++
            created = TeacherTask(input.requestId, input.title, input.description, input.dueAt, input.maxScore,
                "DRAFT", "version", "Period", "Subject", "Class", 0, "period", "scale", false, input.teachingAssignmentId)
            throw java.io.IOException("Synthetic timeout")
        }
        override suspend fun update(schoolId: String, taskId: String, input: TeacherTaskUpdate): TeacherTask = error("Unexpected")
        override suspend fun detail(schoolId: String, assignmentId: String, taskId: String): TeacherTask { reads++; return created!! }
        override suspend fun list(schoolId: String, assignmentId: String): List<TeacherTask> = emptyList()
    }
}
