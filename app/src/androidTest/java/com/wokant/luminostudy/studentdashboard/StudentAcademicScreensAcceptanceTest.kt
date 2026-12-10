package com.wokant.luminostudy.studentdashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.R
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceItem
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.studentdashboard.presentation.StudentAttendanceScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.studentdashboard.presentation.formatAttendanceCivilDate
import com.wokant.luminostudy.studentdashboard.presentation.StudentGradesScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentGradesUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentScheduleScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentScheduleUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentSubjectsScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UI state and semantics coverage with synthetic presentation-layer data; this is not live API evidence. */
@RunWith(AndroidJUnit4::class)
class StudentAcademicScreensAcceptanceTest {
    @get:Rule val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun subjectListShowsLoadingEmptySuccessAndRetryableError() {
        var state by mutableStateOf<StudentSubjectsUiState>(StudentSubjectsUiState.Loading)
        var retried = 0
        var openedAssignment: String? = null

        compose.setContent {
            LuminoStudyTheme {
                StudentSubjectsScreen(
                    subjectsState = state,
                    detailState = StudentSubjectDetailUiState.Idle,
                    onOpenSubject = { openedAssignment = it },
                    onBack = {},
                    onRetrySubjects = { retried++ },
                    onRetry = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag("student-subject-loading").assertExists()

        compose.runOnIdle { state = StudentSubjectsUiState.Empty }
        compose.onNodeWithText(context.getString(R.string.dashboard_no_subjects)).assertExists()

        compose.runOnIdle { state = StudentSubjectsUiState.NetworkUnavailable }
        compose.onNodeWithTag("student-subjects-error").assertExists()
        compose.onNodeWithText(context.getString(R.string.dashboard_error_network)).assertExists()
        compose.onNodeWithTag("student-subjects-retry").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(1, retried) }

        compose.runOnIdle {
            state = StudentSubjectsUiState.Success(
                listOf(DashboardSubject("synthetic-subject", "synthetic-assignment", "Synthetic Mathematics", "Grade 9", "Synthetic Teacher"))
            )
        }
        compose.onNodeWithText("Synthetic Mathematics").assertExists()
        compose.onNodeWithTag("student-subject-synthetic-assignment").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals("synthetic-assignment", openedAssignment) }
    }

    @Test
    fun offlineSubjectAndScheduleViewsShowCacheStatusWithoutExcludedFields() {
        val lastUpdated = 1_800_000_000_000L
        val subjectState = StudentSubjectsUiState.Success(
            listOf(DashboardSubject("synthetic-subject", "synthetic-assignment", "Synthetic Mathematics", "Synthetic Classroom", "")),
            AcademicSnapshotStatus(offline = true, stale = true, lastUpdatedEpochMillis = lastUpdated),
        )
        val scheduleState = StudentScheduleUiState.Success(
            listOf(
                DashboardScheduleItem(
                    LocalDate.now().dayOfWeek.value,
                    "08:00:00",
                    "09:00:00",
                    "Synthetic Mathematics",
                    "",
                    "",
                    null,
                ),
            ),
            AcademicSnapshotStatus(offline = true, stale = false, lastUpdatedEpochMillis = lastUpdated),
        )
        compose.setContent {
            LuminoStudyTheme {
                Column(Modifier.fillMaxSize()) {
                    StudentSubjectsScreen(
                        subjectsState = subjectState,
                        detailState = StudentSubjectDetailUiState.Idle,
                        onOpenSubject = {},
                        onBack = {},
                        onRetrySubjects = {},
                        onRetry = {},
                        modifier = Modifier.height(350.dp),
                    )
                    StudentScheduleScreen(scheduleState, onRetry = {}, onClear = {}, modifier = Modifier.height(350.dp))
                }
            }
        }
        compose.onAllNodesWithTag("offline-snapshot-status").assertCountEquals(2)
        compose.onAllNodesWithText("Synthetic Mathematics").assertCountEquals(2)
        compose.onNodeWithText("Synthetic Private Teacher").assertDoesNotExist()
        compose.onNodeWithText("Synthetic Private Room").assertDoesNotExist()
    }

    @Test
    fun scheduleStatesAndDayControlsAreAccessibleAndOperable() {
        var state by mutableStateOf<StudentScheduleUiState>(StudentScheduleUiState.Loading)
        var retries = 0
        compose.setContent {
            LuminoStudyTheme {
                StudentScheduleScreen(
                    state = state,
                    onRetry = { retries++ },
                    onClear = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.dashboard_loading)).assertExists()
        compose.runOnIdle { state = StudentScheduleUiState.Empty }
        compose.onNodeWithText(context.getString(R.string.dashboard_no_schedule)).assertExists()
        compose.runOnIdle { state = StudentScheduleUiState.NetworkUnavailable }
        compose.onNodeWithTag("student-schedule-retry").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(1, retries) }

        val today = LocalDate.now().dayOfWeek.value
        val nextDay = if (today == 7) 1 else today + 1
        compose.runOnIdle {
            state = StudentScheduleUiState.Success(
                listOf(
                    DashboardScheduleItem(today, "08:00", "09:00", "Synthetic Today", "Grade 9", "Synthetic Teacher", null),
                    DashboardScheduleItem(nextDay, "09:00", "10:00", "Synthetic Next Day", "Grade 9", "Synthetic Teacher", "Room 9")
                )
            )
        }
        val nextDayControl = compose.onNodeWithContentDescription(context.getString(R.string.schedule_next_day))
        nextDayControl.assertExists().assertHasClickAction().performClick()
        compose.onNodeWithText("Synthetic Next Day").assertExists()
    }

    @Test
    fun gradesStatesAndPeriodFilterAreAccessibleAndRetryable() {
        var state by mutableStateOf<StudentGradesUiState>(StudentGradesUiState.Loading)
        var selectedPeriod: String? = null
        var retryPeriod: String? = null
        var retries = 0
        compose.setContent {
            LuminoStudyTheme {
                StudentGradesScreen(
                    state = state,
                    onPeriodSelected = {
                        selectedPeriod = it
                        state = StudentGradesUiState.Loading
                    },
                    onRetry = { periodId -> retries++; retryPeriod = periodId },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.student_grades_loading)).assertExists()
        compose.runOnIdle { state = StudentGradesUiState.Empty(syntheticGrades(hasActiveEnrollment = true, items = emptyList())) }
        compose.onNodeWithText(context.getString(R.string.student_grades_empty)).assertExists()
        compose.runOnIdle { state = StudentGradesUiState.NetworkUnavailable }
        compose.onNodeWithTag("student-academic-retry").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(1, retries) }

        compose.runOnIdle { state = StudentGradesUiState.Success(syntheticGrades()) }
        compose.onNodeWithTag("student-grades-content").assertExists()
        compose.onNodeWithText("Synthetic assessment").assertExists()
        compose.onNodeWithText("Synthetic pedagogical feedback").assertExists()
        compose.onNodeWithTag("student-grades-period-filter").assertHasClickAction().performClick()
        compose.onNodeWithText("First term").performClick()
        compose.runOnIdle {
            assertEquals("synthetic-period", selectedPeriod)
            state = StudentGradesUiState.Loading
        }
        compose.onNodeWithText(context.getString(R.string.student_grades_loading)).assertExists()
        compose.runOnIdle { state = StudentGradesUiState.Success(syntheticGrades()) }
        compose.onNodeWithTag("student-grades-period-filter").assertTextContains("First term")

        compose.runOnIdle { state = StudentGradesUiState.NetworkUnavailable }
        compose.onNodeWithTag("student-academic-retry").assertHasClickAction().performClick()
        compose.runOnIdle {
            assertEquals(2, retries)
            assertEquals("synthetic-period", retryPeriod)
        }
    }

    @Test
    fun attendanceStatesAndPeriodFilterAreAccessibleAndRetryable() {
        var state by mutableStateOf<StudentAttendanceUiState>(StudentAttendanceUiState.Loading())
        var selectedPeriod: String? = null
        var retryPeriod: String? = null
        var selectionScopeKey by mutableStateOf("school-a:STUDENT")
        compose.setContent {
            LuminoStudyTheme {
                StudentAttendanceScreen(
                    state = state,
                    selectionScopeKey = selectionScopeKey,
                    onPeriodSelected = { selectedPeriod = it },
                    onRetry = { retryPeriod = it },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithText(context.getString(R.string.student_attendance_loading)).assertExists()
        compose.runOnIdle { state = StudentAttendanceUiState.Empty(syntheticAttendance(hasActiveEnrollment = true, items = emptyList())) }
        compose.onNodeWithText(context.getString(R.string.student_attendance_empty)).assertExists()
        compose.runOnIdle { state = StudentAttendanceUiState.NetworkUnavailable }
        compose.onNodeWithTag("student-academic-retry").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals(null, retryPeriod) }

        compose.runOnIdle { state = StudentAttendanceUiState.Success(syntheticAttendance()) }
        compose.onNodeWithTag("student-attendance-content").assertExists()
        compose.onNode(
            hasText(formatAttendanceCivilDate("2026-12-02T00:00:00.000Z", Locale.getDefault()), substring = true)
                and hasAnyAncestor(hasTestTag("student-attendance-record"))
        ).assertExists()
        compose.onNodeWithText("Synthetic Mathematics").assertExists()
        compose.onNodeWithTag("student-attendance-period-filter").assertHasClickAction().performClick()
        compose.onNodeWithText("First term").performClick()
        compose.runOnIdle { assertEquals("synthetic-period", selectedPeriod) }

        compose.runOnIdle { state = StudentAttendanceUiState.Loading(syntheticAttendance()) }
        compose.onNodeWithTag("student-attendance-refreshing").assertExists()
        compose.onNodeWithTag("student-attendance-period-filter").assertTextContains("First term")
        compose.onNodeWithText("Synthetic Mathematics").assertExists()

        compose.runOnIdle { state = StudentAttendanceUiState.Success(syntheticAttendance()) }
        compose.onNodeWithTag("student-attendance-period-filter").assertTextContains("First term")

        compose.runOnIdle { state = StudentAttendanceUiState.NetworkUnavailable }
        compose.onNodeWithTag("student-academic-retry").assertHasClickAction().performClick()
        compose.runOnIdle { assertEquals("synthetic-period", retryPeriod) }

        compose.runOnIdle {
            selectionScopeKey = "school-b:STUDENT"
            state = StudentAttendanceUiState.Success(syntheticAttendance())
        }
        compose.onNodeWithTag("student-attendance-period-filter").assertTextContains(context.getString(R.string.student_academic_all_periods))
    }

    private fun syntheticGrades(
        hasActiveEnrollment: Boolean = true,
        items: List<StudentGradeItem> = listOf(
            StudentGradeItem("synthetic-grade", "4.5", "5.0", "Synthetic assessment", "First term", "Synthetic Mathematics", "Grade 9", "Synthetic Teacher", "2026-12-02T09:00:00Z", "Synthetic pedagogical feedback")
        )
    ) = StudentGrades(
        hasActiveEnrollment = hasActiveEnrollment,
        academicYearName = "Synthetic year 2026",
        periods = listOf(StudentAcademicPeriod("synthetic-period", "First term", false)),
        items = items,
        summaries = listOf(StudentGradeSummary("synthetic-period", "First term", "4.5"))
    )

    private fun syntheticAttendance(
        hasActiveEnrollment: Boolean = true,
        items: List<StudentAttendanceItem> = listOf(
            StudentAttendanceItem("synthetic-attendance", "2026-12-02T00:00:00.000Z", "PRESENT", null, "Synthetic Mathematics", "Synthetic Teacher")
        )
    ) = StudentAttendance(
        hasActiveEnrollment = hasActiveEnrollment,
        academicYearName = "Synthetic year 2026",
        periods = listOf(StudentAcademicPeriod("synthetic-period", "First term", false)),
        items = items,
        summary = StudentAttendanceSummary(1.0, 1.0, 0.0, 0.0, 0.0, 100.0)
    )
}
