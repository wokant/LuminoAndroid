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
class StudentTasksDetailTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()
    @Test fun lateDetailCannotLeakAcrossContexts() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repo = object : StudentTasksRepository {
            override suspend fun years(schoolId: String) = listOf(StudentTaskYear("year", "Year", true))
            override suspend fun list(schoolId: String, yearId: String) =
                listOf(StudentTaskSummary("task", "Example", null, "Math", "PENDING"))
            override suspend fun detail(schoolId: String, yearId: String, taskId: String): StudentTaskDetail {
                withContext(NonCancellable) { gate.await() }
                return StudentTaskDetail(taskId, "Example", "Synthetic instructions", null, "Math", "PENDING", false)
            }
        }
        val connectivity = ConnectivityRestorationEvents().apply { initialize(currentNetworkKey = 1, isValidated = true) }
        val model = StudentTasksViewModel(repo, connectivity, MemoryStudentTaskWriteStore())
        val revision = connectivity.network.value.lossRevision
        val old = StudentTasksScope("old", "school", revision)
        model.load(MobileContext("school", MobileRole.STUDENT), "old", true)
        runCurrent()
        model.loadDetail("task", old, true)
        runCurrent()
        model.load(MobileContext("school", MobileRole.STUDENT), "new", false)
        gate.complete(Unit)
        runCurrent()
        assertEquals(StudentTaskDetailState.Loading, model.visibleDetail(old, "task"))
        model.clear()
    }
}
