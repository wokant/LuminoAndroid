package com.wokant.luminostudy.features.guardian.dashboard

import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardAcademicYear
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardClassroom
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardEnrollment
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardPeriodSummary
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardRepository
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardStudent
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianMobileDashboard
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardUiState
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardViewModel
import com.wokant.luminostudy.network.ApiFailure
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GuardianDashboardViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun changeOfChildDiscardsLateResponseAndLogoutClearsDashboard() = runTest(dispatcher) {
        val repository = SuspendedGuardianDashboardRepository()
        val viewModel = GuardianDashboardViewModel(repository)
        repository.responses["child-a"] = CompletableDeferred()
        repository.responses["child-b"] = CompletableDeferred(dashboard("child-b"))

        viewModel.load("guardian", "school-a", "child-a")
        runCurrent()
        viewModel.load("guardian", "school-a", "child-b")
        advanceUntilIdle()
        withContext(NonCancellable) { repository.responses.getValue("child-a").complete(dashboard("child-a")) }
        advanceUntilIdle()

        assertEquals("child-b", (viewModel.state.value as GuardianDashboardUiState.Content).dashboard.student.studentId)
        viewModel.clear()
        assertEquals(GuardianDashboardUiState.Hidden, viewModel.state.value)
        assertEquals(GuardianDashboardUiState.Hidden, viewModel.stateFor("guardian", "school-a", "child-b"))
    }

    @Test
    fun deniedChildDoesNotKeepPreviousDashboardVisible() = runTest(dispatcher) {
        val repository = object : GuardianDashboardRepository {
            override suspend fun load(schoolId: String, studentId: String): GuardianMobileDashboard {
                if (studentId == "revoked") throw ApiFailure.Http(403, null)
                return dashboard(studentId)
            }
        }
        val viewModel = GuardianDashboardViewModel(repository)
        viewModel.load("guardian", "school-a", "child-a")
        advanceUntilIdle()
        viewModel.load("guardian", "school-a", "revoked")
        advanceUntilIdle()

        assertEquals(GuardianDashboardUiState.Error, viewModel.stateFor("guardian", "school-a", "revoked"))
        assertEquals(GuardianDashboardUiState.Hidden, viewModel.stateFor("guardian", "school-a", "child-a"))
    }

    private fun dashboard(studentId: String) = GuardianMobileDashboard(
        GuardianDashboardStudent(studentId, "Synthetic", "Child"),
        GuardianDashboardEnrollment(
            GuardianDashboardAcademicYear("year", "2026", true), GuardianDashboardClassroom("9A", "9"),
        ),
        listOf(GuardianDashboardPeriodSummary("period", "Term 1", "4.5")),
    )

    private class SuspendedGuardianDashboardRepository : GuardianDashboardRepository {
        val responses = mutableMapOf<String, CompletableDeferred<GuardianMobileDashboard>>()
        override suspend fun load(schoolId: String, studentId: String): GuardianMobileDashboard =
            withContext(NonCancellable) { responses.getValue(studentId).await() }
    }
}
