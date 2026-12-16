package com.wokant.luminostudy.features.guardian.contextselection

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianContextRepository
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianMobileContext
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianChildSelectionScreen
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextUiState
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextViewModel
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardAcademicYear
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardClassroom
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardEnrollment
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardRepository
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardStudent
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianMobileDashboard
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardUiState
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardViewModel
import com.wokant.luminostudy.features.guardian.progress.domain.GuardianGrade
import com.wokant.luminostudy.features.guardian.progress.domain.GuardianPeriod
import com.wokant.luminostudy.features.guardian.progress.domain.GuardianProgressData
import com.wokant.luminostudy.features.guardian.progress.domain.GuardianProgressFeature
import com.wokant.luminostudy.features.guardian.progress.domain.GuardianProgressRepository
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianGradesViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianProgressUiState
import com.wokant.luminostudy.network.ApiFailure
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuardianChildSelectionScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun gradesObserveSuspendedResponseForSelectedChild() {
        val response = CompletableDeferred<GuardianProgressData>()
        val started = CompletableDeferred<Unit>()
        val child = GuardianChild("child-a", "Synthetic", "Child")
        val selection = GuardianContextViewModel(object : GuardianContextRepository {
            override suspend fun load(schoolId: String) = GuardianMobileContext("school-a", "Synthetic School", listOf(child))
        })
        val dashboard = GuardianDashboardViewModel(object : GuardianDashboardRepository {
            override suspend fun load(schoolId: String, studentId: String) = GuardianMobileDashboard(
                GuardianDashboardStudent("child-a", "Synthetic", "Child"),
                GuardianDashboardEnrollment(
                    GuardianDashboardAcademicYear("year-a", "Synthetic Year", true),
                    GuardianDashboardClassroom("Synthetic Class", "8"),
                ),
                emptyList(),
            )
        })
        val grades = GuardianGradesViewModel(object : GuardianProgressRepository {
            override suspend fun load(
                feature: GuardianProgressFeature, schoolId: String, studentId: String,
                academicYearId: String, periodId: String?,
            ): GuardianProgressData {
                started.complete(Unit)
                return response.await()
            }
        })
        selection.load("guardian-a", "school-a")
        compose.setContent {
            GuardianChildSelectionScreen(
                viewModel = selection, dashboardViewModel = dashboard, gradesViewModel = grades,
                activeUserId = "guardian-a", activeSchoolId = "school-a",
                onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
            )
        }
        compose.onNodeWithTag("guardian-child-child-a").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("guardianDashboard")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("guardianDashboard").performScrollToNode(hasTestTag("guardianOpenGrades"))
        compose.onNodeWithTag("guardianOpenGrades").performClick()
        compose.waitUntil(10_000) { started.isCompleted }
        compose.runOnIdle {
            response.complete(GuardianProgressData.Grades(
                "child-a", "year-a", listOf(GuardianPeriod("period-a", "Synthetic Period")),
                listOf(GuardianGrade("grade-a", "Synthetic Mathematics", "4.2", "5", "1", "period-a")),
                emptyList(),
            ))
        }
        compose.waitUntil(10_000) { grades.state.value is GuardianProgressUiState.Content }
        compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("4.2 / 5")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("4.2 / 5").assertExists()
        compose.runOnIdle {
            assertEquals(GuardianProgressUiState.Hidden, grades.stateFor("guardian-b", "school-a", "child-a", "year-a"))
            assertEquals(GuardianProgressUiState.Hidden, grades.stateFor("guardian-a", "school-b", "child-a", "year-a"))
            assertEquals(GuardianProgressUiState.Hidden, grades.stateFor("guardian-a", "school-a", "child-b", "year-a"))
            grades.clear()
            dashboard.clear()
            selection.clear()
        }
    }

    @Test
    fun dashboardObservesSuspendedResponseForSelectedChild() {
        val response = CompletableDeferred<GuardianMobileDashboard>()
        val child = GuardianChild("child-a", "Synthetic", "Child")
        val context = GuardianMobileContext("school-a", "Synthetic School", listOf(child))
        val selection = GuardianContextViewModel(object : GuardianContextRepository {
            override suspend fun load(schoolId: String) = context
        })
        val dashboard = GuardianDashboardViewModel(object : GuardianDashboardRepository {
            override suspend fun load(schoolId: String, studentId: String) = response.await()
        })
        selection.load("guardian-a", "school-a")
        compose.setContent {
            GuardianChildSelectionScreen(
                viewModel = selection,
                dashboardViewModel = dashboard,
                activeUserId = "guardian-a",
                activeSchoolId = "school-a",
                onChangeInstitution = {},
                onChangeRole = {},
                onLogout = {},
                onRetry = {},
            )
        }
        compose.waitUntil(10_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("guardian-child-child-a")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("guardian-child-child-a").performClick()
        compose.onNodeWithTag("guardianDashboardLoading").assertExists()
        compose.runOnIdle {
            response.complete(GuardianMobileDashboard(
                GuardianDashboardStudent("child-a", "Synthetic", "Child"),
                GuardianDashboardEnrollment(
                    GuardianDashboardAcademicYear("year-a", "Synthetic Year", true),
                    GuardianDashboardClassroom("Synthetic Class", "8"),
                ),
                emptyList(),
            ))
        }
        val appContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val academicContext = appContext.getString(R.string.guardian_dashboard_academic_context)
        compose.waitUntil(10_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText(academicContext)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(academicContext).assertExists()
        compose.runOnIdle {
            assertEquals(GuardianDashboardUiState.Hidden, dashboard.stateFor("guardian-b", "school-a", "child-a"))
            assertEquals(GuardianDashboardUiState.Hidden, dashboard.stateFor("guardian-a", "school-b", "child-a"))
            assertEquals(GuardianDashboardUiState.Hidden, dashboard.stateFor("guardian-a", "school-a", "child-b"))
            selection.clear()
            dashboard.clear()
        }
    }

    @Test
    fun displaysOnlyReturnedChildrenAndKeepsSelectedChildInCompositionState() {
        val appContext = ApplicationProvider.getApplicationContext<android.content.Context>()
        val firstInstitution = GuardianMobileContext(
            schoolId = "synthetic-school-a",
            schoolName = "Synthetic School A",
            children = listOf(
                GuardianChild("child-a", "Synthetic", "Previous Child"),
            ),
        )
        val secondInstitution = GuardianMobileContext(
            schoolId = "synthetic-school-b",
            schoolName = "Synthetic School B",
            children = listOf(GuardianChild("child-b", "Synthetic", "Current Child")),
        )
        val viewModel = GuardianContextViewModel(object : GuardianContextRepository {
            override suspend fun load(schoolId: String): GuardianMobileContext = when (schoolId) {
                firstInstitution.schoolId -> firstInstitution
                secondInstitution.schoolId -> secondInstitution
                "synthetic-school-revoked" -> throw ApiFailure.Http(403, null)
                else -> error("Unexpected synthetic school: $schoolId")
            }
        })
        viewModel.load("synthetic-guardian", firstInstitution.schoolId)
        compose.setContent {
            var activeSchoolId by remember { mutableStateOf(firstInstitution.schoolId) }
            GuardianChildSelectionScreen(
                viewModel = viewModel,
                activeUserId = "synthetic-guardian",
                activeSchoolId = activeSchoolId,
                onChangeInstitution = {
                    activeSchoolId = when (activeSchoolId) {
                        firstInstitution.schoolId -> secondInstitution.schoolId
                        else -> "synthetic-school-revoked"
                    }
                    viewModel.load("synthetic-guardian", activeSchoolId)
                },
                onChangeRole = {},
                onLogout = viewModel::clear,
                onRetry = { viewModel.load("synthetic-guardian", activeSchoolId) },
            )
        }

        compose.onNodeWithText(appContext.getString(R.string.guardian_select_child_title)).assertExists()
        compose.onNodeWithText("Synthetic School A").assertExists()
        compose.onNodeWithTag("guardian-child-child-a").performClick()
        compose.onNodeWithText(appContext.getString(R.string.guardian_child_selected)).assertExists()
        compose.runOnIdle {
            assertEquals("child-a", (viewModel.state.value as GuardianContextUiState.Content).selectedChildId)
        }

        compose.onNodeWithText(appContext.getString(R.string.change_institution)).performClick()
        compose.onNodeWithText("Synthetic School B").assertExists()
        compose.onNodeWithText("Synthetic Current Child").assertExists()
        compose.onNodeWithText("Synthetic Previous Child").assertDoesNotExist()
        compose.onNodeWithTag("guardian-child-child-b").assertExists()
        compose.onNodeWithText(appContext.getString(R.string.guardian_child_selected)).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(null, (viewModel.state.value as GuardianContextUiState.Content).selectedChildId)
        }

        compose.onNodeWithText(appContext.getString(R.string.change_institution)).performClick()
        compose.onNodeWithText(appContext.getString(R.string.guardian_context_error)).assertExists()
        compose.onNodeWithText("Synthetic Previous Child").assertDoesNotExist()
        compose.onNodeWithText("Synthetic Current Child").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(
                GuardianContextUiState.Error,
                viewModel.state.value,
            )
        }
        viewModel.clear()
    }
}
