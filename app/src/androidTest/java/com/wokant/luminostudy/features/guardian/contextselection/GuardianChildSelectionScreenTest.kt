package com.wokant.luminostudy.features.guardian.contextselection

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
import com.wokant.luminostudy.network.ApiFailure
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuardianChildSelectionScreenTest {
    @get:Rule val compose = createComposeRule()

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
