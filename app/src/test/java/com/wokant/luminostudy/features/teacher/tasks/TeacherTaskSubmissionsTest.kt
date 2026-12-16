package com.wokant.luminostudy.features.teacher.tasks

import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.features.teacher.tasks.presentation.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherTaskSubmissionsTest {
    @Test fun lateResponseCannotExposePreviousContext() = runTest {
        val gate = CompletableDeferred<Unit>()
        val repository = object : TeacherTasksRepository {
            override suspend fun grade(schoolId: String, taskId: String, input: TeacherTaskGradeWrite): TeacherTaskGradeReceipt = error("Unexpected")
            override suspend fun submissions(schoolId: String, assignmentId: String, taskId: String): List<TeacherTaskSubmission> {
                if (assignmentId == "old") withContext(NonCancellable) { gate.await() }
                return emptyList()
            }
            override suspend fun options(schoolId: String, assignmentId: String): TeacherTaskOptions = error("Unexpected")
            override suspend fun create(schoolId: String, input: TeacherTaskCreate): TeacherTask = error("Unexpected")
            override suspend fun update(schoolId: String, taskId: String, input: TeacherTaskUpdate): TeacherTask = error("Unexpected")
            override suspend fun list(schoolId: String, assignmentId: String): List<TeacherTask> = emptyList()
            override suspend fun detail(schoolId: String, assignmentId: String, taskId: String): TeacherTask = error("Unexpected")
        }
        val model = TeacherTaskSubmissionsModel(repository) { block -> launch { block() } }
        val old = TeacherTasksScope("old", "school", "old", "1")
        val current = TeacherTasksScope("new", "school", "new", "2")
        model.load(old, "task"); runCurrent()
        model.load(current, "task"); runCurrent()
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(SubmissionState.Loading, model.stateFor(old, "task"))
        assertEquals(SubmissionState.Content(emptyList()), model.stateFor(current, "task"))
        model.clear()
        assertEquals(SubmissionState.Loading, model.stateFor(current, "task"))
    }
}
