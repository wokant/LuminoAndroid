package com.wokant.luminostudy.features.teacher.studentsschedule

import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherAcademicRepository
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherStudent
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherScheduleEntry
import com.wokant.luminostudy.features.teacher.studentsschedule.presentation.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeacherAcademicViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() = Dispatchers.setMain(dispatcher)
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun lateStudentsCannotReplaceNewAssignment() = runTest(dispatcher) {
        val pending = CompletableDeferred<List<TeacherStudent>>()
        val model = TeacherAcademicViewModel(object : TeacherAcademicRepository {
            override suspend fun students(schoolId: String, assignmentId: String) =
                if (assignmentId == "first") withContext(NonCancellable) { pending.await() }
                else listOf(TeacherStudent("second", "Synthetic", "Second"))
            override suspend fun schedule(schoolId: String, assignmentId: String, yearId: String): List<TeacherScheduleEntry> = emptyList()
        })
        val first = TeacherAcademicScope("user", "school", "first", "year", TeacherAcademicPage.STUDENTS)
        val second = first.copy(assignmentId = "second")
        model.load(first)
        runCurrent()
        model.load(second)
        runCurrent()
        pending.complete(listOf(TeacherStudent("first", "Synthetic", "First")))
        advanceUntilIdle()
        assertEquals(TeacherAcademicState.Loading, model.stateFor(first))
        assertEquals(TeacherAcademicState.Students(listOf(TeacherStudent("second", "Synthetic", "Second"))), model.stateFor(second))
        model.clear()
        assertEquals(TeacherAcademicState.Loading, model.stateFor(second))
    }
}
