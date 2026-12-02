package com.wokant.luminostudy.studentdashboard

import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.studentdashboard.domain.DashboardEnrollment
import com.wokant.luminostudy.studentdashboard.domain.DashboardEvent
import com.wokant.luminostudy.studentdashboard.domain.DashboardGrade
import com.wokant.luminostudy.studentdashboard.domain.DashboardGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.DashboardTask
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudentDashboardScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun rendersAllEightContractSectionsWithSyntheticDashboardContent() {
        val dashboard = StudentDashboard(
            studentName = "Synthetic Student",
            enrollments = listOf(DashboardEnrollment("2026", "Synthetic 9A")),
            subjects = listOf(DashboardSubject("subject-1", "assignment-1", "Synthetic Mathematics", "Synthetic 9A", "Synthetic Teacher")),
            schedule = listOf(DashboardScheduleItem(1, "08:00", "09:00", "Synthetic Mathematics", "Synthetic 9A", "Synthetic Teacher", "Room 9A")),
            tasks = listOf(DashboardTask("task-1", "Synthetic assignment", "Synthetic description", null, "OPEN", "Synthetic Mathematics", "Synthetic 9A")),
            events = listOf(DashboardEvent("event-1", "Synthetic event", null, "2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", null)),
            gradeSummaries = listOf(DashboardGradeSummary("Term 1", "4.5")),
            grades = listOf(DashboardGrade("grade-1", "4.5", "Synthetic quiz", "5.0", "Term 1", "Synthetic Mathematics"))
        )

        compose.setContent {
            LuminoStudyTheme {
                StudentDashboardScreen(
                    state = StudentDashboardUiState.Success(dashboard),
                    institutionName = "Synthetic Institution",
                    onRetry = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        val list = compose.onNodeWithTag("student-dashboard-content")
        list.assertExists()
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        val cacheDirectory = requireNotNull(
            InstrumentationRegistry.getInstrumentation().targetContext.externalCacheDir
        ) { "App external cache directory is unavailable" }
        val screenshotFile = File(cacheDirectory, "lumino-sprint01-student-dashboard.png")
        FileOutputStream(screenshotFile).use { output ->
            assertTrue("Dashboard screenshot must be written", screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        println("SPRINT01_SCREENSHOT=${screenshotFile.absolutePath}")

        val sections = listOf(
            "student-dashboard-section-student",
            "student-dashboard-section-enrollment",
            "student-dashboard-section-subjects",
            "student-dashboard-section-schedule",
            "student-dashboard-section-tasks",
            "student-dashboard-section-events",
            "student-dashboard-section-grades",
            "student-dashboard-section-summary"
        )
        sections.forEachIndexed { index, tag ->
            list.performScrollToIndex(index)
            compose.onNodeWithTag(tag).assertExists()
        }
    }

    @Test
    fun loadingEmptyAndErrorStatesAreVisibleAndErrorCanRetry() {
        var state by mutableStateOf<StudentDashboardUiState>(StudentDashboardUiState.Loading)
        var retries by mutableIntStateOf(0)
        compose.setContent {
            LuminoStudyTheme {
                StudentDashboardScreen(
                    state = state,
                    institutionName = "Synthetic Institution",
                    onRetry = { retries++ },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag("student-dashboard-loading").assertExists()
        state = StudentDashboardUiState.Empty
        compose.onNodeWithTag("student-dashboard-empty").assertExists()
        state = StudentDashboardUiState.NetworkUnavailable
        compose.onNodeWithTag("student-dashboard-error").assertExists()
        compose.onNodeWithTag("student-dashboard-retry").performClick()
        assertEquals(1, retries)
    }
}
