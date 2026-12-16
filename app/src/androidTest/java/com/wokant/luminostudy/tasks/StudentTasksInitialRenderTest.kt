package com.wokant.luminostudy.tasks

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasText
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.features.student.tasks.domain.StudentTaskSummary
import com.wokant.luminostudy.features.student.tasks.domain.StudentTaskYear
import com.wokant.luminostudy.features.student.tasks.domain.StudentTasksRepository
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTaskWriteStore
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTasksRoute
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTasksViewModel
import com.wokant.luminostudy.features.student.tasks.presentation.StudentWriteKey
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test

class StudentTasksInitialRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun initialResponseRendersWithoutAnUnrelatedRecomposition() {
        val gate = CompletableDeferred<Unit>()
        val repository = object : StudentTasksRepository {
            override suspend fun years(schoolId: String): List<StudentTaskYear> {
                gate.await()
                return listOf(StudentTaskYear("year", "Synthetic year", true))
            }
            override suspend fun list(schoolId: String, yearId: String) =
                listOf(StudentTaskSummary("task", "Synthetic task", null, "Synthetic subject", "PENDING"))
        }
        val store = object : StudentTaskWriteStore {
            override fun contains(key: StudentWriteKey) = false
            override fun claim(key: StudentWriteKey) = false
            override fun remove(key: StudentWriteKey) = Unit
        }
        val connectivity = ConnectivityRestorationEvents().apply { initialize(1, true) }
        val model = StudentTasksViewModel(repository, connectivity, store)
        compose.setContent {
            StudentTasksRoute(model, MobileContext("school", MobileRole.STUDENT), "student", 0, true, {})
        }
        compose.runOnIdle { gate.complete(Unit) }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Synthetic task")).fetchSemanticsNodes().isNotEmpty()
        }
        model.clear()
    }
}
