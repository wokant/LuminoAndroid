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
class StudentTasksSubmitTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()
    @Test fun uncertainWriteCannotBeResentAndCanBeReconciled() = runTest(dispatcher) {
        val repo = object : StudentTasksRepository {
            var writes = 0
            var confirmed = false
            override suspend fun years(schoolId: String) = listOf(StudentTaskYear("year", "Year", true))
            override suspend fun list(schoolId: String, yearId: String) = listOf(StudentTaskSummary("task", "Example", null, "Math", "PENDING"))
            override suspend fun detail(schoolId: String, yearId: String, taskId: String) =
                StudentTaskDetail(taskId, "Example", null, null, "Math", if (confirmed) "SUBMITTED" else "PENDING", false)
            override suspend fun submit(schoolId: String, yearId: String, taskId: String, content: String): StudentTaskSubmissionReceipt {
                writes++
                throw java.io.IOException("Synthetic timeout")
            }
        }
        val connectivity = ConnectivityRestorationEvents().apply { initialize(currentNetworkKey = 1, isValidated = true) }
        val store = MemoryStudentTaskWriteStore()
        val model = StudentTasksViewModel(repo, connectivity, store)
        val scope = StudentTasksScope("student", "school", connectivity.network.value.lossRevision)
        model.load(MobileContext("school", MobileRole.STUDENT), "student", true)
        runCurrent()
        model.loadDetail("task", scope, true)
        runCurrent()
        model.submit("Synthetic answer", scope, "task", true)
        runCurrent()
        assertEquals(StudentSubmissionState.UNCERTAIN, model.submission.value)
        model.submit("Synthetic answer", scope, "task", true)
        runCurrent()
        assertEquals(1, repo.writes)
        model.clear()
        val recreated = StudentTasksViewModel(repo, connectivity, store)
        recreated.load(MobileContext("school", MobileRole.STUDENT), "student", true)
        runCurrent()
        recreated.loadDetail("task", scope, true)
        runCurrent()
        assertEquals(StudentSubmissionState.UNCERTAIN, recreated.submission.value)
        recreated.submit("Synthetic answer", scope, "task", true)
        repo.confirmed = true
        recreated.reconcile(scope, "task", true)
        runCurrent()
        assertEquals(StudentSubmissionState.CONFIRMED, recreated.submission.value)
        assertEquals(1, repo.writes)
        recreated.clear()
    }
}
