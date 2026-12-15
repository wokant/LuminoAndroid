package com.wokant.luminostudy.features.guardian.academic

import com.wokant.luminostudy.features.guardian.progress.domain.*
import com.wokant.luminostudy.features.guardian.progress.presentation.*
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
class GuardianProgressViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun lateResponsesCannotCrossChildOrPeriod() = runTest(dispatcher) {
        val pending = mutableMapOf("child-a" to CompletableDeferred<GuardianProgressData>(),
            "child-b" to CompletableDeferred<GuardianProgressData>())
        val repository = object : GuardianProgressRepository {
            override suspend fun load(feature: GuardianProgressFeature, schoolId: String, studentId: String,
                academicYearId: String, periodId: String?): GuardianProgressData =
                withContext(NonCancellable) { pending.getValue(studentId).await() }
        }
        val model = GuardianGradesViewModel(repository)
        model.load("guardian", "school", "child-a", "year", "period")
        runCurrent()
        model.load("guardian", "school", "child-b", "year", "period")
        pending.getValue("child-b").complete(grades("child-b"))
        advanceUntilIdle()
        pending.getValue("child-a").complete(grades("child-a"))
        advanceUntilIdle()
        assertEquals(GuardianProgressUiState.Content(grades("child-b")), model.state.value)
        assertEquals(GuardianProgressUiState.Hidden, model.stateFor("guardian", "school", "child-a", "year", "period"))
        assertEquals(GuardianProgressUiState.Hidden, model.stateFor("other", "school", "child-b", "year", "period"))
        assertEquals(GuardianProgressUiState.Hidden, model.stateFor("guardian", "other", "child-b", "year", "period"))
        assertEquals(GuardianProgressUiState.Hidden, model.stateFor("guardian", "school", "child-b", "year", null))
        model.clear()
        assertEquals(GuardianProgressUiState.Hidden, model.state.value)
    }

    @Test fun rejectsMismatchedScopeAndNeverServesCachedDataWhenOffline() = runTest(dispatcher) {
        val repository = object : GuardianProgressRepository {
            var offline = false
            override suspend fun load(feature: GuardianProgressFeature, schoolId: String, studentId: String,
                academicYearId: String, periodId: String?): GuardianProgressData {
                if (offline) throw ApiFailure.Transport(java.io.IOException("offline"))
                return grades("wrong-child")
            }
        }
        val model = GuardianGradesViewModel(repository)
        model.load("guardian", "school", "child", "year")
        advanceUntilIdle()
        assertEquals(GuardianProgressUiState.Error, model.state.value)
        repository.offline = true
        model.load("guardian", "school", "child", "year")
        advanceUntilIdle()
        assertEquals(GuardianProgressUiState.ConnectionRequired, model.state.value)
    }

    private fun grades(child: String) = GuardianProgressData.Grades(child, "year",
        listOf(GuardianPeriod("period", "Synthetic period")),
        listOf(GuardianGrade("grade", "Synthetic subject", "4", "5", null, "period")), emptyList())
}
