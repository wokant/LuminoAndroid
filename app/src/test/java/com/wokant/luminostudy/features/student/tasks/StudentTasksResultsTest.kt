package com.wokant.luminostudy.features.student.tasks

import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.features.student.tasks.domain.*
import com.wokant.luminostudy.features.student.tasks.presentation.*
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class StudentTasksResultsTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()
    @Test fun historicalSubmissionWithoutTextDecodes() {
        val json = """{"id":"task","status":"GRADED","submission":{"content":null,"submittedAt":"2026-01-01T12:00:00Z","grade":{"score":"4","feedback":null}}}"""
        val result = kotlinx.serialization.json.Json.decodeFromString(
            com.wokant.luminostudy.features.student.tasks.data.StudentTaskResultDto.serializer(), json)
        assertNull(result.submission?.content)
        assertEquals("4", result.submission?.grade?.score)
    }
    @Test fun lateResultCannotCrossIdentity() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repository = object : StudentTasksRepository {
            override suspend fun years(schoolId: String) = listOf(StudentTaskYear("year", "Year", true))
            override suspend fun list(schoolId: String, yearId: String) = listOf(StudentTaskSummary("task", "Example", null, "Math", "GRADED"))
            override suspend fun detail(schoolId: String, yearId: String, taskId: String) =
                StudentTaskDetail(taskId, "Example", null, null, "Math", "GRADED", false)
            override suspend fun result(schoolId: String, yearId: String, taskId: String): StudentTaskResult {
                withContext(NonCancellable) { gate.await() }
                return StudentTaskResult(taskId, "GRADED", StudentTaskResult.Submission("Synthetic answer", "2026-01-01T12:00:00Z", StudentTaskResult.Grade("4", "Synthetic feedback")))
            }
        }
        val connectivity = ConnectivityRestorationEvents().apply { initialize(currentNetworkKey = 1, isValidated = true) }
        val model = StudentTasksViewModel(repository, connectivity, MemoryStudentTaskWriteStore())
        val scope = StudentTasksScope("student", "school", connectivity.network.value.lossRevision)
        model.load(MobileContext("school", MobileRole.STUDENT), "student", true)
        runCurrent()
        model.loadDetail("task", scope, true)
        runCurrent()
        model.loadResult(scope, "task")
        runCurrent()
        model.load(MobileContext("school", MobileRole.STUDENT), "other", false)
        gate.complete(Unit)
        runCurrent()
        assertEquals(StudentTaskResultState.Loading, model.visibleResult(scope, "task"))
        model.clear()
    }
}
