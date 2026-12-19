package com.wokant.luminostudy.features.guardian.academic

import com.wokant.luminostudy.features.guardian.content.domain.*
import com.wokant.luminostudy.features.guardian.content.presentation.*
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
class GuardianContentViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun lateResponseCannotReplaceCurrentChild() = runTest(dispatcher) {
        val pending = mapOf("a" to CompletableDeferred<GuardianContentData>(), "b" to CompletableDeferred<GuardianContentData>())
        val repository = object : GuardianContentRepository {
            override suspend fun load(feature: GuardianContentFeature, schoolId: String, studentId: String,
                academicYearId: String): GuardianContentData =
                withContext(NonCancellable) { pending.getValue(studentId).await() }
        }
        val model = GuardianTasksViewModel(repository)
        model.load("guardian", "school", "a", "year")
        runCurrent()
        model.load("guardian", "school", "b", "year")
        val current = GuardianContentData.Tasks("b", "year", listOf(GuardianTask("task", "Synthetic", null, "Math", "PENDING")))
        pending.getValue("b").complete(current)
        advanceUntilIdle()
        pending.getValue("a").complete(GuardianContentData.Tasks("a", "year", emptyList()))
        advanceUntilIdle()
        assertEquals(GuardianContentUiState.Content(current), model.state.value)
        assertEquals(GuardianContentUiState.Hidden, model.stateFor("guardian", "school", "a", "year"))
        assertEquals(GuardianContentUiState.Hidden, model.stateFor("other", "school", "b", "year"))
        assertEquals(GuardianContentUiState.Hidden, model.stateFor("guardian", "other", "b", "year"))
        model.clear()
        assertEquals(GuardianContentUiState.Hidden, model.state.value)
    }

    @Test fun eventSummaryRejectsPreviousChildAndYear() = runTest(dispatcher) {
        val pending = mapOf("a" to CompletableDeferred<GuardianContentData>(), "b" to CompletableDeferred<GuardianContentData>())
        val model = GuardianEventsViewModel(object : GuardianContentRepository {
            override suspend fun load(feature: GuardianContentFeature, schoolId: String, studentId: String,
                academicYearId: String): GuardianContentData =
                withContext(NonCancellable) { pending.getValue(studentId).await() }
        })
        model.load("guardian", "school", "a", "old")
        runCurrent()
        model.load("guardian", "school", "b", "current")
        val current = GuardianContentData.Events("b", "current", listOf(GuardianEvent("event-b", "Synthetic B", null, "2026-01-01", "2026-01-02", null)))
        pending.getValue("b").complete(current)
        advanceUntilIdle()
        pending.getValue("a").complete(GuardianContentData.Events("a", "old", emptyList()))
        advanceUntilIdle()
        assertEquals(GuardianContentUiState.Content(current), model.stateFor("guardian", "school", "b", "current"))
        assertEquals(GuardianContentUiState.Hidden, model.stateFor("guardian", "school", "a", "old"))
        assertEquals(GuardianContentUiState.Hidden, model.stateFor("guardian", "school", "b", "old"))
        model.clear()
        assertEquals(GuardianContentUiState.Hidden, model.state.value)
    }

    @Test fun mismatchedResponseFailsClosed() = runTest(dispatcher) {
        val model = GuardianNewsViewModel(object : GuardianContentRepository {
            override suspend fun load(feature: GuardianContentFeature, schoolId: String, studentId: String,
                academicYearId: String): GuardianContentData = GuardianContentData.News("other", academicYearId, emptyList())
        })
        model.load("guardian", "school", "child", "year")
        advanceUntilIdle()
        assertEquals(GuardianContentUiState.Error, model.state.value)
    }
}
