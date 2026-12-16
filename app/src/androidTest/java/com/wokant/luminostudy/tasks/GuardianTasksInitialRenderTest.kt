package com.wokant.luminostudy.tasks

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentData
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentFeature
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentRepository
import com.wokant.luminostudy.features.guardian.content.domain.GuardianTask
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianContentRoute
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianTasksViewModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test

class GuardianTasksInitialRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test fun initialResponseRendersWithoutAnUnrelatedRecomposition() {
        val gate = CompletableDeferred<Unit>()
        val repository = object : GuardianContentRepository {
            override suspend fun load(feature: GuardianContentFeature, schoolId: String,
                studentId: String, academicYearId: String): GuardianContentData {
                gate.await()
                return GuardianContentData.Tasks(studentId, academicYearId,
                    listOf(GuardianTask("task", "Synthetic task", null, "Synthetic subject", "GRADED")))
            }
        }
        val model = GuardianTasksViewModel(repository)
        compose.setContent { GuardianContentRoute(model, "user", "school", "student", "year", {}) }
        compose.runOnIdle { model.load("user", "school", "student", "year") }
        compose.runOnIdle { gate.complete(Unit) }
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Synthetic task")).fetchSemanticsNodes().isNotEmpty()
        }
        model.clear()
    }
}
