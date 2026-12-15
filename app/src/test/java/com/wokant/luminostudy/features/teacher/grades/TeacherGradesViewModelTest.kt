package com.wokant.luminostudy.features.teacher.grades

import com.wokant.luminostudy.features.teacher.grades.domain.*
import com.wokant.luminostudy.features.teacher.grades.presentation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherGradesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun uncertainWriteIsReconciledWithoutResending() = runTest(dispatcher) {
        val repository = FakeRepository()
        val model = TeacherGradesViewModel(repository)
        val scope = TeacherGradesScope("teacher", "school", "assignment", "generation")
        model.load(scope)
        advanceUntilIdle()
        model.save("assessment", "enrollment", "4.5", null, null)
        advanceUntilIdle()
        assertEquals(1, repository.writes)
        assertEquals(2, repository.reads)
        assertEquals(TeacherGradesState.Uncertain(repository.book), model.state.value)
        model.load(scope)
        advanceUntilIdle()
        assertEquals(1, repository.writes)
        assertEquals(3, repository.reads)
        assertEquals(TeacherGradesState.Uncertain(repository.book), model.state.value)
    }

    @Test fun closedPeriodAndInvalidScoresNeverWrite() = runTest(dispatcher) {
        val repository = FakeRepository()
        val model = TeacherGradesViewModel(repository)
        val scope = TeacherGradesScope("teacher", "school", "assignment", "generation")
        model.load(scope)
        advanceUntilIdle()
        model.save("assessment", "enrollment", "9", null, null)
        model.save("foreign", "enrollment", "4", null, null)
        assertEquals(0, repository.writes)
    }

    private class FakeRepository : TeacherGradesRepository {
        var writes = 0
        var reads = 0
        val book = TeacherGradebook("assignment", listOf(TeacherGradebook.Period("period", "Synthetic", false)),
            listOf(TeacherGradebook.Assessment("assessment", "Synthetic", "period", "5", "0", "5")),
            listOf(TeacherGradebook.Student("enrollment", "Synthetic", "Student", emptyList())))
        override suspend fun load(schoolId: String, assignmentId: String): TeacherGradebook { reads++; return book }
        override suspend fun save(schoolId: String, write: TeacherGradeWrite): TeacherGradeReceipt {
            writes++
            throw java.io.IOException("Synthetic timeout")
        }
    }
}
