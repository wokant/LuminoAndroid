package com.wokant.luminostudy.features.teacher.tasks

import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTasksRepository
import com.wokant.luminostudy.features.teacher.tasks.presentation.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherTasksViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun taskStatusAndDueDateAreFormatted() {
        assertEquals(com.wokant.luminostudy.R.string.teacher_task_archived, teacherTaskStatusLabel("ARCHIVED"))
        assertEquals(com.wokant.luminostudy.R.string.teacher_task_unknown, teacherTaskStatusLabel("OTHER"))
        val timestamp = "2026-12-20T15:30:00.000Z"
        val spanish = formatTeacherTaskDueDate(timestamp, java.util.Locale("es", "CO"))
        val english = formatTeacherTaskDueDate(timestamp, java.util.Locale.US)
        org.junit.Assert.assertNotNull(spanish)
        org.junit.Assert.assertNotEquals(spanish, english)
        assertEquals(null, formatTeacherTaskDueDate("invalid", java.util.Locale.US))
    }

    @Test fun lateResponseCannotReplaceNewContext() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repository = object : TeacherTasksRepository {
            override suspend fun grade(schoolId: String, taskId: String, input: TeacherTaskGradeWrite): TeacherTaskGradeReceipt = error("Unexpected")
            override suspend fun submissions(schoolId: String, assignmentId: String, taskId: String): List<com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTaskSubmission> = error("Unexpected")
            override suspend fun options(schoolId: String, assignmentId: String): TeacherTaskOptions = error("Unexpected options")
            override suspend fun create(schoolId: String, input: TeacherTaskCreate): TeacherTask = error("Unexpected create")
            override suspend fun update(schoolId: String, taskId: String, input: TeacherTaskUpdate): TeacherTask = error("Unexpected update")
            override suspend fun list(schoolId: String, assignmentId: String): List<TeacherTask> {
                if (assignmentId == "old") withContext(NonCancellable) { gate.await() }
                return emptyList()
            }
            override suspend fun detail(schoolId: String, assignmentId: String, taskId: String): TeacherTask = error("Unexpected detail")
        }
        val model = TeacherTasksViewModel(repository)
        val old = TeacherTasksScope("old", "school", "old", "1")
        val current = TeacherTasksScope("new", "school", "new", "2")
        model.load(old)
        runCurrent()
        model.load(current)
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(TeacherTasksState.Loading, model.stateFor(old))
        assertEquals(TeacherTasksState.ListContent(emptyList()), model.stateFor(current))
        model.clear()
        assertEquals(TeacherTasksState.Loading, model.stateFor(current))
    }
}
