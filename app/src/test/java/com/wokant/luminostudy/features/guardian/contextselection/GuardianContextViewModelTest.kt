package com.wokant.luminostudy.features.guardian.contextselection

import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianContextRepository
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianMobileContext
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextUiState
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextViewModel
import com.wokant.luminostudy.network.ApiFailure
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
class GuardianContextViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun selectedChildIsHeldInMemoryAndOnlyFromAuthorizedResponse() = runTest(dispatcher) {
            val repository = DeferredGuardianRepository()
            val viewModel = GuardianContextViewModel(repository)
            val expected = context("school-a", "child-a")
            repository.responses["school-a"] = CompletableDeferred(expected)
            viewModel.load("guardian", "school-a")
            advanceUntilIdle()
            viewModel.selectChild(expected.children.single())
            assertEquals("child-a", (viewModel.state.value as GuardianContextUiState.Content).selectedChildId)
            viewModel.clear()
            assertEquals(GuardianContextUiState.Hidden, viewModel.state.value)
    }

    @Test
    fun lateResponseFromPreviousInstitutionCannotReplaceCurrentChildren() = runTest(dispatcher) {
            val repository = DeferredGuardianRepository()
            val first = CompletableDeferred<GuardianMobileContext>()
            val second = CompletableDeferred(context("school-b", "child-b"))
            repository.responses["school-a"] = first
            repository.responses["school-b"] = second
            val viewModel = GuardianContextViewModel(repository)
            viewModel.load("guardian", "school-a")
            runCurrent()
            viewModel.load("guardian", "school-b")
            advanceUntilIdle()
            withContext(NonCancellable) { first.complete(context("school-a", "child-a")) }
            advanceUntilIdle()
            assertEquals("school-b", (viewModel.state.value as GuardianContextUiState.Content).context.schoolId)
            assertEquals("child-b", (viewModel.state.value as GuardianContextUiState.Content).context.children.single().studentId)
    }

    @Test
    fun deniedInstitutionChangeDoesNotRetainPreviousInstitutionOrChild() = runTest(dispatcher) {
        val repository = object : GuardianContextRepository {
            override suspend fun load(schoolId: String): GuardianMobileContext = when (schoolId) {
                "school-a" -> context("school-a", "child-a")
                "school-b" -> throw ApiFailure.Http(403, null)
                else -> error("Unexpected synthetic school: $schoolId")
            }
        }
        val viewModel = GuardianContextViewModel(repository)

        viewModel.load("guardian", "school-a")
        advanceUntilIdle()
        viewModel.selectChild(GuardianChild("child-a", "Synthetic", "Child"))
        assertEquals("child-a", (viewModel.state.value as GuardianContextUiState.Content).selectedChildId)

        viewModel.load("guardian", "school-b")
        assertEquals(GuardianContextUiState.Loading, viewModel.state.value)
        advanceUntilIdle()

        assertEquals(GuardianContextUiState.Error, viewModel.stateFor("guardian", "school-b"))
        assertEquals(GuardianContextUiState.Hidden, viewModel.stateFor("guardian", "school-a"))
    }

    @Test
    fun identityChangeWithinSameInstitutionHidesPreviousChildrenBeforeReload() = runTest(dispatcher) {
        val responses = ArrayDeque(
            listOf(context("school-a", "child-a"), context("school-a", "child-b"))
        )
        val repository = object : GuardianContextRepository {
            override suspend fun load(schoolId: String) = responses.removeFirst()
        }
        val viewModel = GuardianContextViewModel(repository)

        viewModel.load("guardian-a", "school-a")
        advanceUntilIdle()
        assertEquals("child-a", (viewModel.stateFor("guardian-a", "school-a") as GuardianContextUiState.Content)
            .context.children.single().studentId)

        assertEquals(GuardianContextUiState.Hidden, viewModel.stateFor("guardian-b", "school-a"))
        viewModel.load("guardian-b", "school-a")
        assertEquals(GuardianContextUiState.Loading, viewModel.stateFor("guardian-b", "school-a"))
        advanceUntilIdle()
        assertEquals("child-b", (viewModel.stateFor("guardian-b", "school-a") as GuardianContextUiState.Content)
            .context.children.single().studentId)
    }

    @Test
    fun logoutClearsIdentityScopeAndChildren() = runTest(dispatcher) {
        val repository = DeferredGuardianRepository()
        repository.responses["school-a"] = CompletableDeferred(context("school-a", "child-a"))
        val viewModel = GuardianContextViewModel(repository)
        viewModel.load("guardian", "school-a")
        advanceUntilIdle()

        viewModel.clear()

        assertEquals(GuardianContextUiState.Hidden, viewModel.stateFor("guardian", "school-a"))
        assertEquals(GuardianContextUiState.Hidden, viewModel.state.value)
    }

    private fun context(school: String, child: String) = GuardianMobileContext(
        schoolId = school,
        schoolName = "Synthetic school",
        children = listOf(GuardianChild(child, "Synthetic", "Child")),
    )

    private class DeferredGuardianRepository : GuardianContextRepository {
        val responses = mutableMapOf<String, CompletableDeferred<GuardianMobileContext>>()
        override suspend fun load(schoolId: String) = withContext(NonCancellable) { responses.getValue(schoolId).await() }
    }
}
