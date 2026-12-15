package com.wokant.luminostudy.features.teacher.attendance

import com.wokant.luminostudy.features.teacher.attendance.domain.*
import com.wokant.luminostudy.features.teacher.attendance.presentation.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherAttendanceViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun uncertainWriteNeverResendsAndRequeries() = runTest(dispatcher) {
        val repository = FakeRepository()
        val model = TeacherAttendanceViewModel(repository)
        model.load(TeacherAttendanceScope("teacher", "school", "assignment", "generation"), "2026-01-01")
        advanceUntilIdle()
        model.save("enrollment", TeacherAttendanceStatus.PRESENT, null)
        advanceUntilIdle()
        assertEquals(1, repository.writes)
        assertEquals(2, repository.reads)
        assertEquals(TeacherAttendanceState.Uncertain, model.state.value)
        assertEquals(null, repository.expected)
        model.load(TeacherAttendanceScope("teacher", "school", "assignment", "generation"), "2026-01-02")
        advanceUntilIdle()
        assertEquals(1, repository.writes)
        assertEquals(3, repository.reads)
        assertEquals(TeacherAttendanceState.Uncertain, model.state.value)
    }

    @Test fun closedPeriodCannotWrite() = runTest(dispatcher) {
        val repository = FakeRepository(writable = false)
        val model = TeacherAttendanceViewModel(repository)
        model.load(TeacherAttendanceScope("teacher", "school", "assignment", "generation"), "2026-01-01")
        advanceUntilIdle()
        model.save("enrollment", TeacherAttendanceStatus.PRESENT, null)
        assertEquals(0, repository.writes)
    }

    private class FakeRepository(val writable: Boolean = true) : TeacherAttendanceRepository {
        var writes = 0
        var reads = 0
        var expected: String? = null
        override suspend fun load(schoolId: String, assignmentId: String, date: String): TeacherAttendanceBook {
            reads++
            return TeacherAttendanceBook(assignmentId, date, writable,
                listOf(TeacherAttendanceBook.Student("enrollment", "Synthetic", "Student", null)))
        }
        override suspend fun save(schoolId: String, write: TeacherAttendanceWrite): List<TeacherAttendanceReceipt> {
            writes++
            expected = write.records.single().expectedUpdatedAt
            throw java.io.IOException("Synthetic timeout")
        }
    }
}
