package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceItem
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotResult
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentGradesUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StudentDashboardViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun changingToNonStudentClearsPreviouslyLoadedDashboard() = runTest(dispatcher) {
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(FakeRepository(dashboardWithEnrollment)))

        viewModel.load(MobileContext("school-synthetic", MobileRole.STUDENT))
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value is StudentDashboardUiState.Success)

        viewModel.load(MobileContext("school-synthetic", MobileRole.GUARDIAN))

        assertEquals(StudentDashboardUiState.Idle, viewModel.state.value)
    }

    @Test
    fun noEnrollmentsUsesEmptyStateEvenWhenOtherCollectionsContainData() = runTest(dispatcher) {
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(FakeRepository(dashboardWithoutEnrollment)))

        viewModel.load(MobileContext("school-synthetic", MobileRole.STUDENT))
        advanceUntilIdle()

        assertEquals(StudentDashboardUiState.Empty, viewModel.state.value)
    }

    @Test
    fun refreshKeepsCurrentDashboardVisibleAndDoesNotStartDuplicateRequests() = runTest(dispatcher) {
        val updatedDashboard = dashboardWithEnrollment.copy(studentName = "Updated Synthetic Student")
        val responseGate = CompletableDeferred<Result<StudentDashboard>>()
        val repository = QueuedDashboardRepository(
            { Result.success(dashboardWithEnrollment) },
            { responseGate.await() }
        )
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)

        viewModel.load(student)
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.Success(dashboardWithEnrollment), viewModel.state.value)

        viewModel.refresh(student)
        runCurrent()
        assertEquals(StudentDashboardUiState.Refreshing(dashboardWithEnrollment), viewModel.state.value)
        viewModel.refresh(student)
        runCurrent()
        assertEquals("Refresh must not start a second request while the first is active", 2, repository.requestCount)
        assertEquals("Refreshing must retain the existing academic content", dashboardWithEnrollment,
            (viewModel.state.value as StudentDashboardUiState.Refreshing).dashboard)

        responseGate.complete(Result.success(updatedDashboard))
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.Success(updatedDashboard), viewModel.state.value)
    }

    @Test
    fun transientRefreshFailureRestoresPreviouslyVisibleDashboard() = runTest(dispatcher) {
        val repository = QueuedDashboardRepository(
            Result.success(dashboardWithEnrollment),
            Result.failure(StudentDashboardException(StudentDashboardFailure.NetworkUnavailable))
        )
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)

        viewModel.load(student)
        advanceUntilIdle()
        viewModel.refresh(student)
        advanceUntilIdle()

        assertEquals(StudentDashboardUiState.Success(dashboardWithEnrollment), viewModel.state.value)
        assertEquals(2, repository.requestCount)
    }

    @Test
    fun gradesAndAttendanceExposeEmptyAndFailureStatesAndClearOnRoleChange() = runTest(dispatcher) {
        val repository = FakeAcademicRepository(
            grades = Result.success(StudentGrades(false, null, emptyList(), emptyList(), emptyList())),
            attendance = Result.failure(StudentDashboardException(StudentDashboardFailure.NetworkUnavailable))
        )
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)

        viewModel.loadGrades(student)
        viewModel.loadAttendance(student)
        advanceUntilIdle()

        assertTrue(viewModel.gradesState.value is StudentGradesUiState.Empty)
        assertEquals(StudentAttendanceUiState.NetworkUnavailable, viewModel.attendanceState.value)

        viewModel.loadGrades(MobileContext("school-synthetic", MobileRole.GUARDIAN))
        viewModel.loadAttendance(MobileContext("school-synthetic", MobileRole.GUARDIAN))
        assertEquals(StudentGradesUiState.Idle, viewModel.gradesState.value)
        assertEquals(StudentAttendanceUiState.Idle, viewModel.attendanceState.value)
    }

    @Test
    fun attendanceReconnectRefreshRequiresTheSameVerifiedContextAndKeepsFilters() = runTest(dispatcher) {
        val requestedFilters = mutableListOf<StudentAttendanceFilters>()
        val repository = object : StudentDashboardRepository {
            override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(dashboardWithEnrollment)
            override suspend fun loadAttendanceSnapshot(
                context: StudentDashboardContext,
                filters: StudentAttendanceFilters,
            ): Result<AcademicSnapshotResult<StudentAttendance>> {
                requestedFilters += filters
                return Result.success(AcademicSnapshotResult(
                    StudentAttendance(
                        hasActiveEnrollment = true,
                        academicYearName = "Synthetic 2026",
                        periods = emptyList(),
                        items = emptyList(),
                        summary = StudentAttendanceSummary(0.0, 0.0, 0.0, 0.0, 0.0, null),
                    ),
                    com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus(),
                ))
            }
        }
        val connectivity = ConnectivityRestorationEvents().apply { initialize(currentNetworkKey = 1, isValidated = true) }
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository), connectivity)
        val studentContext = MobileContext("school-synthetic", MobileRole.STUDENT)
        val selectedFilters = StudentAttendanceFilters(
            from = "2026-01-01",
            to = "2026-01-31",
            academicPeriodId = "period-synthetic-2",
            subjectId = "subject-synthetic-4",
            status = "PRESENT",
        )

        viewModel.loadAttendance(studentContext, selectedFilters)
        advanceUntilIdle()
        assertEquals(listOf(selectedFilters), requestedFilters)

        viewModel.refreshActiveAttendance(MobileContext("other-school", MobileRole.STUDENT))
        advanceUntilIdle()
        assertEquals("A changed institution must not refresh the previous context", 1, requestedFilters.size)

        viewModel.refreshActiveAttendance(studentContext)
        advanceUntilIdle()
        assertEquals("The verified active context can refresh its selected query", 2, requestedFilters.size)
        assertEquals(selectedFilters, requestedFilters.last())
    }

    @Test
    fun portalContextChangeCancelsInflightRequestsAndIgnoresTheirLateResults() = runTest(dispatcher) {
        val grades = StudentGrades(
            true, "Synthetic 2026", emptyList(),
            listOf(StudentGradeItem("grade-a", "4.0", "5.0", "Exam", "P1", "Math", "Class A", "Teacher", "2026-03-01T00:00:00Z")),
            emptyList()
        )
        val attendance = StudentAttendance(
            true, "Synthetic 2026", emptyList(),
            listOf(StudentAttendanceItem("attendance-a", "2026-03-01T08:00:00Z", "PRESENT", null, "Math", "Teacher")),
            StudentAttendanceSummary(1.0, 1.0, 0.0, 0.0, 0.0, 100.0)
        )
        val repository = CancellableAcademicRepository()
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val portalA = MobileContext("school-a", MobileRole.STUDENT)

        viewModel.loadGrades(portalA)
        viewModel.loadAttendance(portalA)
        runCurrent()
        assertTrue(repository.gradesStarted.isCompleted)
        assertTrue(repository.attendanceStarted.isCompleted)
        assertEquals(StudentGradesUiState.Loading, viewModel.gradesState.value)
        assertEquals(StudentAttendanceUiState.Loading(), viewModel.attendanceState.value)

        viewModel.load(MobileContext("school-b", MobileRole.STUDENT))
        runCurrent()
        assertTrue(repository.gradesCancelled.isCompleted)
        assertTrue(repository.attendanceCancelled.isCompleted)
        assertEquals(StudentGradesUiState.Idle, viewModel.gradesState.value)
        assertEquals(StudentAttendanceUiState.Idle, viewModel.attendanceState.value)

        repository.gradesGate.complete(grades)
        repository.attendanceGate.complete(attendance)
        advanceUntilIdle()
        assertEquals(StudentGradesUiState.Idle, viewModel.gradesState.value)
        assertEquals(StudentAttendanceUiState.Idle, viewModel.attendanceState.value)

        viewModel.load(MobileContext("school-b", MobileRole.GUARDIAN))
        advanceUntilIdle()
        assertEquals(StudentGradesUiState.Idle, viewModel.gradesState.value)
        assertEquals(StudentAttendanceUiState.Idle, viewModel.attendanceState.value)
    }

    private class FakeRepository(private val dashboard: StudentDashboard) : StudentDashboardRepository {
        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(dashboard)
    }

    private class QueuedDashboardRepository(
        vararg responses: suspend () -> Result<StudentDashboard>
    ) : StudentDashboardRepository {
        private val queuedResponses = ArrayDeque(responses.toList())
        var requestCount = 0
            private set

        constructor(first: Result<StudentDashboard>, second: Result<StudentDashboard>) : this(
            { first }, { second }
        )

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> {
            requestCount += 1
            return queuedResponses.removeFirst().invoke()
        }
    }

    private class FakeAcademicRepository(
        private val grades: Result<StudentGrades>,
        private val attendance: Result<StudentAttendance>
    ) : StudentDashboardRepository {
        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(dashboardWithEnrollment)
        override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?): Result<StudentGrades> = grades
        override suspend fun loadAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters): Result<StudentAttendance> = attendance
    }

    private class CancellableAcademicRepository : StudentDashboardRepository {
        val gradesStarted = CompletableDeferred<Unit>()
        val attendanceStarted = CompletableDeferred<Unit>()
        val gradesCancelled = CompletableDeferred<Boolean>()
        val attendanceCancelled = CompletableDeferred<Boolean>()
        val gradesGate = CompletableDeferred<StudentGrades>()
        val attendanceGate = CompletableDeferred<StudentAttendance>()

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(dashboardWithEnrollment)

        override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?): Result<StudentGrades> {
            gradesStarted.complete(Unit)
            return try {
                Result.success(gradesGate.await())
            } catch (cancelled: CancellationException) {
                gradesCancelled.complete(true)
                throw cancelled
            }
        }

        override suspend fun loadAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters): Result<StudentAttendance> {
            attendanceStarted.complete(Unit)
            return try {
                Result.success(attendanceGate.await())
            } catch (cancelled: CancellationException) {
                attendanceCancelled.complete(true)
                throw cancelled
            }
        }
    }

    private companion object {
        val dashboardWithEnrollment = StudentDashboard("Synthetic Student", listOf(
            com.wokant.luminostudy.studentdashboard.domain.DashboardEnrollment("2026", "Class A")
        ), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())

        val dashboardWithoutEnrollment = StudentDashboard(
            "Synthetic Student", emptyList(),
            listOf(com.wokant.luminostudy.studentdashboard.domain.DashboardSubject("subject-1", "assignment-1", "Math", "Class A", "Teacher")),
            emptyList(), emptyList(), emptyList(), emptyList()
        )
    }
}
