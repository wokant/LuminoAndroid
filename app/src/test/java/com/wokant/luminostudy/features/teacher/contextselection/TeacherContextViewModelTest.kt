package com.wokant.luminostudy.features.teacher.contextselection

import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherAssignment
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherContextRepository
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherReference
import com.wokant.luminostudy.features.teacher.contextselection.presentation.TeacherContextUiState
import com.wokant.luminostudy.features.teacher.contextselection.presentation.TeacherContextViewModel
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
class TeacherContextViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun selectsOnlyAuthorizedAssignmentsAndClearsOnLogout() = runTest(dispatcher) {
        val model = TeacherContextViewModel(object : TeacherContextRepository {
            override suspend fun load(schoolId: String) = listOf(assignment("a"))
        })
        model.load("teacher", "school")
        advanceUntilIdle()
        model.select("foreign")
        assertEquals(TeacherContextUiState.Content(listOf(assignment("a"))), model.state.value)
        model.select("a")
        assertEquals(TeacherContextUiState.Content(listOf(assignment("a")), "a"), model.state.value)
        assertEquals(TeacherContextUiState.Hidden, model.stateFor("other", "school"))
        model.clear()
        assertEquals(TeacherContextUiState.Hidden, model.state.value)
    }

    @Test fun lateResponseCannotCrossIdentityOrSchool() = runTest(dispatcher) {
        val first = CompletableDeferred<List<TeacherAssignment>>()
        val model = TeacherContextViewModel(object : TeacherContextRepository {
            override suspend fun load(schoolId: String) = if (schoolId == "first")
                withContext(NonCancellable) { first.await() } else listOf(assignment("second"))
        })
        model.load("first-user", "first")
        runCurrent()
        model.load("second-user", "second")
        runCurrent()
        first.complete(listOf(assignment("first")))
        advanceUntilIdle()
        assertEquals(TeacherContextUiState.Content(listOf(assignment("second"))), model.state.value)
        assertEquals(TeacherContextUiState.Hidden, model.stateFor("first-user", "first"))
    }

    @Test fun deniedContextClearsPreviousSelection() = runTest(dispatcher) {
        val model = TeacherContextViewModel(object : TeacherContextRepository {
            override suspend fun load(schoolId: String): List<TeacherAssignment> =
                if (schoolId == "allowed") listOf(assignment("a")) else throw ApiFailure.Http(403, null)
        })
        model.load("teacher", "allowed")
        advanceUntilIdle()
        model.select("a")
        model.load("teacher", "denied")
        assertEquals(TeacherContextUiState.Loading, model.state.value)
        advanceUntilIdle()
        assertEquals(TeacherContextUiState.Error, model.state.value)
        assertEquals(TeacherContextUiState.Hidden, model.stateFor("teacher", "allowed"))
    }

    private fun assignment(id: String): TeacherAssignment {
        val ref = TeacherReference("synthetic-$id", "Synthetic $id")
        return TeacherAssignment(id, ref, ref, ref)
    }
}
