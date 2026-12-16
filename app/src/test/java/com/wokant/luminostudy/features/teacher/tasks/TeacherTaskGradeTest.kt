package com.wokant.luminostudy.features.teacher.tasks

import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.features.teacher.tasks.presentation.*
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherTaskGradeTest {
    @Test fun conflictReloadRequiresExplicitSaveWithLatestVersion() = runTest {
        val repo = ConflictRepository()
        val model = TeacherTaskGradeModel(repo) { block -> launch { block() } }
        val (task, row) = sample()
        model.open(TeacherTasksScope("teacher", "school", "assignment", "1"), task, row)
        assertTrue(model.save("4", "Feedback"))
        advanceUntilIdle()
        assertEquals(GradeState.CONFLICT, model.state.value)
        assertEquals(listOf<String?>(null), repo.versions)
        assertEquals(0, repo.reads)
        model.reconcile()
        advanceUntilIdle()
        assertEquals(GradeState.CONFLICT, model.state.value)
        assertEquals("latest", model.latest?.grade?.updatedAt)
        model.acceptLatestAfterConflict()
        assertEquals(GradeState.EDITING, model.state.value)
        assertEquals(listOf<String?>(null), repo.versions)
        assertTrue(model.save("4", "Feedback"))
        advanceUntilIdle()
        assertEquals(GradeState.SAVED, model.state.value)
        assertEquals(listOf(null, "latest"), repo.versions)
    }
    @Test fun uncertainWriteReconcilesWithoutResending() = runTest {
        val repo = Fake()
        val model = TeacherTaskGradeModel(repo) { block -> launch { block() } }
        val (task, row) = sample()
        model.open(TeacherTasksScope("teacher", "school", "assignment", "1"), task, row)
        assertTrue(model.save("4", "Feedback"))
        advanceUntilIdle()
        assertEquals(GradeState.SAVED, model.state.value)
        assertEquals(1, repo.writes)
        assertEquals(1, repo.reads)
    }

    @Test fun invalidScoreCannotWrite() = runTest {
        val repo = Fake()
        val model = TeacherTaskGradeModel(repo) { block -> launch { block() } }
        val (task, row) = sample()
        model.open(TeacherTasksScope("teacher", "school", "assignment", "1"), task, row)
        assertFalse(model.save("6", ""))
        assertEquals(0, repo.writes)
    }

    private fun sample() = TeacherTask("task", "Synthetic", null, null, "5", "PUBLISHED", "v",
        "Period", "Subject", "Class", 1, "period", "scale", false, "assignment", "0", "5") to
        TeacherTaskSubmission("submission", "enrollment", "Synthetic", null, "v", "SUBMITTED", null)

    private class ConflictRepository : TeacherTasksRepository by Fake() {
        val versions = mutableListOf<String?>()
        var reads = 0

        override suspend fun grade(schoolId: String, taskId: String, input: TeacherTaskGradeWrite): TeacherTaskGradeReceipt {
            versions.add(input.expectedGradeUpdatedAt)
            if (versions.size == 1) throw ApiFailure.Http(409, null)
            return TeacherTaskGradeReceipt("grade", input.score, input.feedback, "saved")
        }

        override suspend fun submissions(schoolId: String, assignmentId: String, taskId: String): List<TeacherTaskSubmission> {
            reads++
            return listOf(TeacherTaskSubmission("submission", "enrollment", "Synthetic", null, "v", "REVIEWED",
                TeacherTaskSubmission.Grade("3", null, "latest")))
        }
    }

    private class Fake : TeacherTasksRepository {
        var writes = 0
        var reads = 0
        var input: TeacherTaskGradeWrite? = null
        override suspend fun grade(schoolId: String, taskId: String, input: TeacherTaskGradeWrite): TeacherTaskGradeReceipt {
            writes++; this.input = input
            throw java.io.IOException("Synthetic timeout")
        }
        override suspend fun submissions(schoolId: String, assignmentId: String, taskId: String): List<TeacherTaskSubmission> {
            reads++
            val write = input!!
            return listOf(TeacherTaskSubmission("submission", "enrollment", "Synthetic", null, "v", "REVIEWED",
                TeacherTaskSubmission.Grade(write.score, write.feedback, "new")))
        }
        override suspend fun options(schoolId: String, assignmentId: String): TeacherTaskOptions = error("Unexpected")
        override suspend fun create(schoolId: String, input: TeacherTaskCreate): TeacherTask = error("Unexpected")
        override suspend fun update(schoolId: String, taskId: String, input: TeacherTaskUpdate): TeacherTask = error("Unexpected")
        override suspend fun list(schoolId: String, assignmentId: String): List<TeacherTask> = emptyList()
        override suspend fun detail(schoolId: String, assignmentId: String, taskId: String): TeacherTask = error("Unexpected")
    }
}
