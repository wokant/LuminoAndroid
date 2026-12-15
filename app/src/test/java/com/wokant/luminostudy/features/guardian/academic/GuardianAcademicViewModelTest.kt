package com.wokant.luminostudy.features.guardian.academic

import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleEntry
import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleRepository
import com.wokant.luminostudy.features.guardian.schedule.presentation.GuardianScheduleUiState
import com.wokant.luminostudy.features.guardian.schedule.presentation.GuardianScheduleViewModel
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubject
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetail
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetailRepository
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectSchedule
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectDetailUiState
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectDetailViewModel
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectsRepository
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectsUiState
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GuardianAcademicViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun subjectsAreBoundToSelectedIdentitySchoolChildAndYear() = runTest(dispatcher) {
        val repository = RecordingSubjectsRepository()
        val viewModel = GuardianSubjectsViewModel(repository)

        viewModel.load("guardian-a", "school-a", "child-a", "year-a")
        advanceUntilIdle()
        assertEquals("school-a/child-a/year-a", repository.requests.single())
        assertEquals(GuardianSubjectsUiState.Content(listOf(subject("child-a"))), viewModel.state.value)
        assertEquals(GuardianSubjectsUiState.Hidden, viewModel.stateFor("guardian-a", "school-a", "child-b", "year-a"))
        assertEquals(GuardianSubjectsUiState.Hidden, viewModel.stateFor("guardian-a", "school-b", "child-a", "year-a"))
        assertEquals(GuardianSubjectsUiState.Hidden, viewModel.stateFor("guardian-b", "school-a", "child-a", "year-a"))
        assertEquals(GuardianSubjectsUiState.Hidden, viewModel.stateFor("guardian-a", "school-a", "child-a", "year-b"))
    }

    @Test
    fun scheduleDiscardsLateResponseFromPreviousChildAndClearHidesData() = runTest(dispatcher) {
        val repository = SuspendedScheduleRepository()
        val viewModel = GuardianScheduleViewModel(repository)
        repository.responses["child-a"] = CompletableDeferred()
        repository.responses["child-b"] = CompletableDeferred(listOf(schedule("child-b")))

        viewModel.load("guardian-a", "school-a", "child-a", "year-a")
        runCurrent()
        viewModel.load("guardian-a", "school-a", "child-b", "year-a")
        advanceUntilIdle()
        withContext(NonCancellable) { repository.responses.getValue("child-a").complete(listOf(schedule("child-a"))) }
        advanceUntilIdle()

        assertEquals(GuardianScheduleUiState.Content(listOf(schedule("child-b"))), viewModel.state.value)
        assertEquals(GuardianScheduleUiState.Hidden, viewModel.stateFor("guardian-a", "school-a", "child-a", "year-a"))
        viewModel.clear()
        assertEquals(GuardianScheduleUiState.Hidden, viewModel.state.value)
    }

    @Test
    fun onlineTransportFailureRequestsConnectionAndDoesNotServeCachedData() = runTest(dispatcher) {
        val viewModel = GuardianSubjectsViewModel(object : GuardianSubjectsRepository {
            override suspend fun load(schoolId: String, studentId: String, academicYearId: String): List<GuardianSubject> {
                throw com.wokant.luminostudy.network.ApiFailure.Transport(java.io.IOException("offline"))
            }
        })
        viewModel.load("guardian", "school", "child", "year")
        advanceUntilIdle()
        assertTrue(viewModel.state.value is GuardianSubjectsUiState.ConnectionRequired)
    }

    @Test
    fun subjectDetailIsScopedToIdentityInstitutionChildAssignmentAndYear() = runTest(dispatcher) {
        val viewModel = GuardianSubjectDetailViewModel(object : GuardianSubjectDetailRepository {
            override suspend fun loadDetail(schoolId: String, studentId: String, assignmentId: String, academicYearId: String) =
                detail(assignmentId)
        })
        viewModel.load("guardian-a", "school-a", "child-a", "assignment-a", "year-a")
        advanceUntilIdle()
        assertEquals(GuardianSubjectDetailUiState.Content(detail("assignment-a")), viewModel.state.value)
        assertEquals(GuardianSubjectDetailUiState.Hidden, viewModel.stateFor("guardian-a", "school-a", "child-b", "assignment-a", "year-a"))
        assertEquals(GuardianSubjectDetailUiState.Hidden, viewModel.stateFor("guardian-b", "school-a", "child-a", "assignment-a", "year-a"))
        assertEquals(GuardianSubjectDetailUiState.Hidden, viewModel.stateFor("guardian-a", "school-b", "child-a", "assignment-a", "year-a"))
        assertEquals(GuardianSubjectDetailUiState.Hidden, viewModel.stateFor("guardian-a", "school-a", "child-a", "assignment-b", "year-a"))
        assertEquals(GuardianSubjectDetailUiState.Hidden, viewModel.stateFor("guardian-a", "school-a", "child-a", "assignment-a", "year-b"))
        viewModel.clear()
        assertEquals(GuardianSubjectDetailUiState.Hidden, viewModel.state.value)
    }

    @Test
    fun subjectDetailDiscardsLateResponseAndShowsEmptyScheduleExplicitly() = runTest(dispatcher) {
        val pending = mutableMapOf<String, CompletableDeferred<GuardianSubjectDetail>>()
        val viewModel = GuardianSubjectDetailViewModel(object : GuardianSubjectDetailRepository {
            override suspend fun loadDetail(schoolId: String, studentId: String, assignmentId: String, academicYearId: String): GuardianSubjectDetail =
                withContext(NonCancellable) { pending.getValue(studentId).await() }
        })
        pending["child-a"] = CompletableDeferred()
        pending["child-b"] = CompletableDeferred(detail("assignment-b", emptyList()))
        viewModel.load("guardian-a", "school-a", "child-a", "assignment-a", "year-a")
        runCurrent()
        viewModel.load("guardian-a", "school-a", "child-b", "assignment-b", "year-a")
        advanceUntilIdle()
        withContext(NonCancellable) { pending.getValue("child-a").complete(detail("assignment-a")) }
        advanceUntilIdle()
        assertEquals(GuardianSubjectDetailUiState.EmptySchedule(detail("assignment-b", emptyList())), viewModel.state.value)
    }

    private fun subject(child: String) = GuardianSubject("assignment-$child", "subject-$child", "Synthetic subject", null)
    private fun schedule(child: String) = GuardianScheduleEntry("entry-$child", "assignment-$child", 1, "08:00", "08:45", null, "Synthetic subject")
    private fun detail(assignmentId: String, schedule: List<GuardianSubjectSchedule> = listOf(GuardianSubjectSchedule(1, "1970-01-01T08:00:00.000Z", "1970-01-01T08:45:00.000Z", "A-1"))) =
        GuardianSubjectDetail(assignmentId, "subject-$assignmentId", "Synthetic subject", "MAT", schedule)

    private class RecordingSubjectsRepository : GuardianSubjectsRepository {
        val requests = mutableListOf<String>()
        override suspend fun load(schoolId: String, studentId: String, academicYearId: String): List<GuardianSubject> {
            requests += "$schoolId/$studentId/$academicYearId"
            return listOf(GuardianSubject("assignment-$studentId", "subject-$studentId", "Synthetic subject", null))
        }
    }

    private class SuspendedScheduleRepository : GuardianScheduleRepository {
        val responses = mutableMapOf<String, CompletableDeferred<List<GuardianScheduleEntry>>>()
        override suspend fun load(schoolId: String, studentId: String, academicYearId: String): List<GuardianScheduleEntry> =
            withContext(NonCancellable) { responses.getValue(studentId).await() }
    }
}
