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
class StudentTasksViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun staleResponseCannotReplaceCurrentIdentity() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repository = object : StudentTasksRepository {
            override suspend fun years(schoolId: String): List<StudentTaskYear> {
                if (schoolId == "old") withContext(NonCancellable) { gate.await() }
                return listOf(StudentTaskYear("year", "Current", true))
            }
            override suspend fun list(schoolId: String, yearId: String) =
                listOf(StudentTaskSummary(schoolId, "Example", null, "Math", "PENDING"))
        }
        val connectivity = ConnectivityRestorationEvents().apply { initialize(currentNetworkKey = 1, isValidated = true) }
        val model = StudentTasksViewModel(repository, connectivity, MemoryStudentTaskWriteStore())
        model.load(MobileContext("old", MobileRole.STUDENT), "old", true)
        runCurrent()
        model.load(MobileContext("new", MobileRole.STUDENT), "new", true)
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        val revision = connectivity.network.value.lossRevision
        assertEquals(StudentTasksUiState.Loading, model.visibleState(StudentTasksScope("old", "old", revision)))
        assertEquals("new", (model.visibleState(StudentTasksScope("new", "new", revision)) as StudentTasksUiState.Content).tasks.single().id)
        model.select("unauthorized", StudentTasksScope("new", "new", revision))
        assertEquals("year", model.year.value)
        model.load(MobileContext("new", MobileRole.STUDENT), "new", false)
        assertEquals(StudentTasksUiState.ConnectionRequired, model.state.value)
        assertTrue(model.years.value.isEmpty())
        model.clear()
    }
}
