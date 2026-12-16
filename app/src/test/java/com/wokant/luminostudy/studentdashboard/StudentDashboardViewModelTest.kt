package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceItem
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotResult
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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
    fun identicalAcademicLoadsShareOneInFlightRequestPerModule() = runTest(dispatcher) {
        val repository = SingleFlightAcademicRepository()
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)
        val filters = StudentAttendanceFilters(academicPeriodId = "period-synthetic")

        viewModel.loadSubjects(student)
        runCurrent()
        viewModel.loadSubjects(student)
        viewModel.loadSchedule(student)
        viewModel.loadSchedule(student)
        viewModel.loadGrades(student, "period-synthetic")
        viewModel.loadGrades(student, "period-synthetic")
        viewModel.loadAttendance(student, filters)
        viewModel.loadAttendance(student, filters)
        runCurrent()

        assertEquals(1, repository.subjectCalls)
        assertEquals(1, repository.scheduleCalls)
        assertEquals(1, repository.gradesCalls)
        assertEquals(1, repository.attendanceCalls)

        repository.subjectsGate.complete(Result.success(emptyList()))
        repository.scheduleGate.complete(Result.success(emptyList()))
        repository.gradesGate.complete(Result.success(StudentGrades(false, null, emptyList(), emptyList(), emptyList())))
        repository.attendanceGate.complete(Result.success(syntheticAttendance))
        advanceUntilIdle()

        assertEquals(StudentSubjectsUiState.Empty, viewModel.subjectsState.value)
        assertEquals(com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState.Empty, viewModel.scheduleState.value)
        assertTrue(viewModel.gradesState.value is StudentGradesUiState.Empty)
        assertTrue(viewModel.attendanceState.value is StudentAttendanceUiState.Empty)
    }

    @Test
    fun accountChangeWithSameInstitutionAndRoleStartsIsolatedSubjectsRequest() = runTest(dispatcher) {
        val repository = AccountSwitchSubjectsRepository()
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val sameContext = MobileContext("school-synthetic", MobileRole.STUDENT)
        val accountASubject = DashboardSubject(
            "subject-a", "assignment-a", "Account A synthetic subject", "Synthetic class", "Synthetic teacher"
        )
        val accountBSubject = DashboardSubject(
            "subject-b", "assignment-b", "Account B synthetic subject", "Synthetic class", "Synthetic teacher"
        )

        viewModel.loadSubjects(sameContext, sessionUserId = "synthetic-user-a")
        runCurrent()
        assertTrue(repository.firstRequestStarted.isCompleted)

        // Same school and role, but a distinct authenticated account while A is still pending.
        viewModel.loadSubjects(sameContext, sessionUserId = "synthetic-user-b")
        runCurrent()

        assertEquals("A different account must start its own repository load", 2, repository.requestCount)
        assertTrue(repository.secondRequestStarted.isCompleted)
        repository.secondResponse.complete(Result.success(listOf(accountBSubject)))
        advanceUntilIdle()
        assertEquals(listOf(accountBSubject), (viewModel.subjectsState.value as StudentSubjectsUiState.Success).subjects)

        // Even if A's synthetic response becomes available after the switch, it cannot replace B's state.
        repository.firstResponse.complete(Result.success(listOf(accountASubject)))
        advanceUntilIdle()
        assertEquals(listOf(accountBSubject), (viewModel.subjectsState.value as StudentSubjectsUiState.Success).subjects)
    }

    @Test
    fun dashboardIdentityChangeDiscardsLateResponseFromPreviousAccount() = runTest(dispatcher) {
        val previousResponse = CompletableDeferred<Result<StudentDashboard>>()
        val activeResponse = CompletableDeferred<Result<StudentDashboard>>()
        val previousDashboard = dashboardWithEnrollment.copy(studentName = "Previous Synthetic Student")
        val activeDashboard = dashboardWithEnrollment.copy(studentName = "Active Synthetic Student")
        val repository = QueuedDashboardRepository(
            { awaitIgnoringCancellation(previousResponse) },
            { awaitIgnoringCancellation(activeResponse) },
        )
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)

        viewModel.load(student, sessionUserId = "synthetic-user-a")
        runCurrent()
        assertEquals(1, repository.requestCount)

        viewModel.load(student, sessionUserId = "synthetic-user-b")
        runCurrent()
        assertEquals(2, repository.requestCount)

        activeResponse.complete(Result.success(activeDashboard))
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.Success(activeDashboard), viewModel.state.value)

        previousResponse.complete(Result.success(previousDashboard))
        advanceUntilIdle()
        assertEquals("A late response from the previous identity must not replace the active dashboard",
            StudentDashboardUiState.Success(activeDashboard), viewModel.state.value)
    }

    @Test
    fun dashboardInstitutionChangeDiscardsLateResponseFromPreviousSchool() = runTest(dispatcher) {
        val previousResponse = CompletableDeferred<Result<StudentDashboard>>()
        val activeResponse = CompletableDeferred<Result<StudentDashboard>>()
        val previousDashboard = dashboardWithEnrollment.copy(studentName = "Previous School Synthetic Student")
        val activeDashboard = dashboardWithEnrollment.copy(studentName = "Active School Synthetic Student")
        val repository = QueuedDashboardRepository(
            { awaitIgnoringCancellation(previousResponse) },
            { awaitIgnoringCancellation(activeResponse) },
        )
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))

        viewModel.load(MobileContext("school-a-synthetic", MobileRole.STUDENT), sessionUserId = "synthetic-user")
        runCurrent()
        assertEquals(1, repository.requestCount)

        viewModel.load(MobileContext("school-b-synthetic", MobileRole.STUDENT), sessionUserId = "synthetic-user")
        runCurrent()
        assertEquals(2, repository.requestCount)

        activeResponse.complete(Result.success(activeDashboard))
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.Success(activeDashboard), viewModel.state.value)

        previousResponse.complete(Result.success(previousDashboard))
        advanceUntilIdle()
        assertEquals("A late response from the previous institution must not replace the active dashboard",
            StudentDashboardUiState.Success(activeDashboard), viewModel.state.value)
    }

    @Test
    fun networkLossCancelsDashboardLoadAndDiscardsLateOnlineResponse() = runTest(dispatcher) {
        val response = CompletableDeferred<Result<StudentDashboard>>()
        val repository = QueuedDashboardRepository({ awaitIgnoringCancellation(response) })
        val connectivity = ConnectivityRestorationEvents().apply {
            initialize(currentNetworkKey = 1, isValidated = true)
        }
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository), connectivity)
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)

        viewModel.load(student, sessionUserId = "synthetic-user")
        runCurrent()
        assertEquals(1, repository.requestCount)
        assertEquals(StudentDashboardUiState.Loading, viewModel.state.value)

        connectivity.onLost(networkKey = 1)
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.NetworkUnavailable, viewModel.state.value)

        response.complete(Result.success(dashboardWithEnrollment))
        advanceUntilIdle()
        assertEquals("An online response arriving after network loss must not be published",
            StudentDashboardUiState.NetworkUnavailable, viewModel.state.value)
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
    fun dashboardReconnectRefreshRequiresSameVerifiedContextAndCoalescesDuplicates() = runTest(dispatcher) {
        val refreshResponse = CompletableDeferred<Result<StudentDashboard>>()
        val repository = QueuedDashboardRepository(
            { Result.success(dashboardWithEnrollment) },
            { refreshResponse.await() },
        )
        val connectivity = ConnectivityRestorationEvents().apply { initialize(currentNetworkKey = 1, isValidated = true) }
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository), connectivity)
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)
        val updatedDashboard = dashboardWithEnrollment.copy(studentName = "Updated Synthetic Student")

        assertTrue(viewModel.confirmOnlineContext(networkLossRevision = 0))
        viewModel.load(student, sessionUserId = "synthetic-user")
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.Success(dashboardWithEnrollment), viewModel.state.value)

        viewModel.refreshActiveDashboard(MobileContext("other-school", MobileRole.STUDENT), "synthetic-user")
        viewModel.refreshActiveDashboard(student, "other-synthetic-user")
        advanceUntilIdle()
        assertEquals("A different institution or account cannot refresh the active dashboard", 1, repository.requestCount)

        connectivity.onLost(networkKey = 1)
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.NetworkUnavailable, viewModel.state.value)
        connectivity.onAvailable(networkKey = 2, isValidated = true)
        runCurrent()
        val restoredRevision = connectivity.network.value.lossRevision
        assertTrue(viewModel.confirmOnlineContext(restoredRevision))

        viewModel.refreshActiveDashboard(student, "synthetic-user")
        runCurrent()
        viewModel.refreshActiveDashboard(student, "synthetic-user")
        runCurrent()
        assertEquals("Reconnect and a concurrent refresh share the same active request", 2, repository.requestCount)

        refreshResponse.complete(Result.success(updatedDashboard))
        advanceUntilIdle()
        assertEquals(StudentDashboardUiState.Success(updatedDashboard), viewModel.state.value)
        assertEquals(2, repository.requestCount)
    }

    @Test
    fun gradesReconnectRefreshPreservesActivePeriodAndCoalescesDuplicates() = runTest(dispatcher) {
        val periodId = "period-synthetic-2"
        val initialGrades = StudentGrades(
            true,
            "Synthetic 2026",
            listOf(com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod(periodId, "Synthetic period", false)),
            listOf(StudentGradeItem("grade-initial", "4.0", "5.0", "Synthetic assessment", "Synthetic period", "Mathematics", "Class", "", "2026-12-11")),
            emptyList(),
        )
        val updatedGrades = initialGrades.copy(
            items = listOf(StudentGradeItem("grade-updated", "4.5", "5.0", "Updated synthetic assessment", "Synthetic period", "Mathematics", "Class", "", "2026-12-11")),
        )
        val refreshResponse = CompletableDeferred<Result<StudentGrades>>()
        val repository = ActiveGradesRefreshRepository(initialGrades, refreshResponse)
        val connectivity = ConnectivityRestorationEvents().apply { initialize(currentNetworkKey = 1, isValidated = true) }
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository), connectivity)
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)

        assertTrue(viewModel.confirmOnlineContext(networkLossRevision = 0))
        viewModel.loadGrades(student, periodId, sessionUserId = "synthetic-user")
        advanceUntilIdle()
        assertTrue(viewModel.gradesState.value is StudentGradesUiState.Success)

        viewModel.refreshActiveGrades(MobileContext("other-school", MobileRole.STUDENT), "synthetic-user")
        viewModel.refreshActiveGrades(student, "other-synthetic-user")
        advanceUntilIdle()
        assertEquals(listOf(periodId), repository.requestedPeriods)

        connectivity.onLost(networkKey = 1)
        advanceUntilIdle()
        assertEquals(StudentGradesUiState.NetworkUnavailable, viewModel.gradesState.value)
        connectivity.onAvailable(networkKey = 2, isValidated = true)
        runCurrent()
        val restoredRevision = connectivity.network.value.lossRevision
        assertTrue(viewModel.confirmOnlineContext(restoredRevision))

        viewModel.refreshActiveGrades(student, "synthetic-user")
        runCurrent()
        viewModel.refreshActiveGrades(student, "synthetic-user")
        runCurrent()
        assertEquals(listOf(periodId, periodId), repository.requestedPeriods)

        refreshResponse.complete(Result.success(updatedGrades))
        advanceUntilIdle()
        val refreshed = viewModel.gradesState.value as StudentGradesUiState.Success
        assertEquals(updatedGrades, refreshed.grades)
        assertEquals(listOf(periodId, periodId), repository.requestedPeriods)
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

    private suspend fun <T> awaitIgnoringCancellation(response: CompletableDeferred<T>): T =
        withContext(NonCancellable) { response.await() }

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

    private class ActiveGradesRefreshRepository(
        private val initialGrades: StudentGrades,
        private val refreshResponse: CompletableDeferred<Result<StudentGrades>>,
    ) : StudentDashboardRepository {
        val requestedPeriods = mutableListOf<String?>()

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> =
            Result.success(dashboardWithEnrollment)

        override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?): Result<StudentGrades> {
            requestedPeriods += academicPeriodId
            return if (requestedPeriods.size == 1) Result.success(initialGrades) else refreshResponse.await()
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

    private class SingleFlightAcademicRepository : StudentDashboardRepository {
        var subjectCalls = 0
        var scheduleCalls = 0
        var gradesCalls = 0
        var attendanceCalls = 0
        val subjectsGate = CompletableDeferred<Result<List<DashboardSubject>>>()
        val scheduleGate = CompletableDeferred<Result<List<DashboardScheduleItem>>>()
        val gradesGate = CompletableDeferred<Result<StudentGrades>>()
        val attendanceGate = CompletableDeferred<Result<StudentAttendance>>()

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(dashboardWithEnrollment)
        override suspend fun loadSubjects(context: StudentDashboardContext): Result<List<DashboardSubject>> {
            subjectCalls += 1
            return subjectsGate.await()
        }
        override suspend fun loadSchedule(context: StudentDashboardContext): Result<List<DashboardScheduleItem>> {
            scheduleCalls += 1
            return scheduleGate.await()
        }
        override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?): Result<StudentGrades> {
            gradesCalls += 1
            return gradesGate.await()
        }
        override suspend fun loadAttendance(context: StudentDashboardContext, filters: StudentAttendanceFilters): Result<StudentAttendance> {
            attendanceCalls += 1
            return attendanceGate.await()
        }
    }

    private class AccountSwitchSubjectsRepository : StudentDashboardRepository {
        var requestCount = 0
            private set
        val firstRequestStarted = CompletableDeferred<Unit>()
        val secondRequestStarted = CompletableDeferred<Unit>()
        val firstResponse = CompletableDeferred<Result<List<DashboardSubject>>>()
        val secondResponse = CompletableDeferred<Result<List<DashboardSubject>>>()

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> =
            Result.success(dashboardWithEnrollment)

        override suspend fun loadSubjects(context: StudentDashboardContext): Result<List<DashboardSubject>> {
            requestCount += 1
            return if (requestCount == 1) {
                firstRequestStarted.complete(Unit)
                firstResponse.await()
            } else {
                secondRequestStarted.complete(Unit)
                secondResponse.await()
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
        val syntheticAttendance = StudentAttendance(
            hasActiveEnrollment = true,
            academicYearName = "Synthetic 2026",
            periods = emptyList(),
            items = emptyList(),
            summary = StudentAttendanceSummary(0.0, 0.0, 0.0, 0.0, 0.0, null),
        )
    }
}
