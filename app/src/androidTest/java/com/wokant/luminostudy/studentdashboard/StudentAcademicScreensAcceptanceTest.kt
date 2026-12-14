package com.wokant.luminostudy.studentdashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.R
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardEnrollment
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceItem
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceScreen
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardScreen
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.shared.presentation.formatAttendanceCivilDate
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesScreen
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleScreen
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsScreen
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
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

    private fun withLocale(languageTag: String): android.content.Context {
        val configuration = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        }
        return context.createConfigurationContext(configuration)
    }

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
    fun pullToRefreshLoadsAndDisplaysUpdatedSyntheticDataForEveryModule() {
        var activeModule by mutableStateOf("dashboard")
        val repository = PullRefreshRepository()
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val student = MobileContext("school-synthetic", MobileRole.STUDENT)

        viewModel.load(student, sessionUserId = "synthetic-user")
        viewModel.loadSubjects(student, sessionUserId = "synthetic-user")
        viewModel.loadSchedule(student, sessionUserId = "synthetic-user")
        viewModel.loadGrades(student, "period-synthetic", sessionUserId = "synthetic-user")
        viewModel.loadAttendance(student, "period-synthetic", sessionUserId = "synthetic-user")

        compose.setContent {
            val dashboard by viewModel.state.collectAsState()
            val subjects by viewModel.subjectsState.collectAsState()
            val schedule by viewModel.scheduleState.collectAsState()
            val grades by viewModel.gradesState.collectAsState()
            val attendance by viewModel.attendanceState.collectAsState()
            LuminoStudyTheme {
                when (activeModule) {
                    "dashboard" -> StudentDashboardScreen(
                        state = dashboard, institutionName = "Synthetic school",
                        onRetry = { viewModel.load(student, sessionUserId = "synthetic-user") },
                        onRefresh = { viewModel.refresh(student, sessionUserId = "synthetic-user") },
                        modifier = Modifier.fillMaxSize(),
                    )
                    "subjects" -> StudentSubjectsScreen(
                        subjectsState = subjects,
                        detailState = StudentSubjectDetailUiState.Idle,
                        onOpenSubject = {}, onBack = {},
                        onRetrySubjects = { viewModel.loadSubjects(student, sessionUserId = "synthetic-user") },
                        onRetry = {},
                        onRefresh = { viewModel.loadSubjects(student, sessionUserId = "synthetic-user") },
                        modifier = Modifier.fillMaxSize(),
                    )
                    "schedule" -> StudentScheduleScreen(
                        state = schedule,
                        onRetry = { viewModel.loadSchedule(student, sessionUserId = "synthetic-user") },
                        onClear = {}, onRefresh = { viewModel.loadSchedule(student, sessionUserId = "synthetic-user") },
                        modifier = Modifier.fillMaxSize(),
                    )
                    "grades" -> StudentGradesScreen(
                        state = grades, onPeriodSelected = {}, onRetry = {},
                        onRefresh = { viewModel.loadGrades(student, it ?: "period-synthetic", sessionUserId = "synthetic-user") },
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> StudentAttendanceScreen(
                        state = attendance, onPeriodSelected = {}, onRetry = {},
                        onRefresh = { viewModel.loadAttendance(student, it ?: "period-synthetic", sessionUserId = "synthetic-user") },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val contentTags = listOf(
            "student-dashboard-content",
            "student-subjects-list",
            "student-schedule-content",
            "student-grades-content",
            "student-attendance-content",
        )
        val modules = listOf("dashboard", "subjects", "schedule", "grades", "attendance")
        val pullTags = listOf(
            "student-dashboard-content",
            "student-subjects-pull-refresh",
            "student-schedule-pull-refresh",
            "student-grades-pull-refresh",
            "student-attendance-pull-refresh",
        )
        val initialVisible = listOf(
            "Synthetic Student v1", "Synthetic Mathematics v1", "Synthetic Schedule v1",
            "Synthetic grade v1", "Synthetic attendance v1",
        )
        val updatedVisible = listOf(
            "Synthetic Student v2", "Synthetic Mathematics v2", "Synthetic Schedule v2",
            "Synthetic grade v2", "Synthetic attendance v2",
        )
        fun hasModuleValue(module: String, value: String): Boolean = when (module) {
            "dashboard" -> (viewModel.state.value as? StudentDashboardUiState.Success)
                ?.dashboard?.studentName == value
            "subjects" -> (viewModel.subjectsState.value as? StudentSubjectsUiState.Success)
                ?.subjects?.any { it.name == value } == true
            "schedule" -> (viewModel.scheduleState.value as? StudentScheduleUiState.Success)
                ?.entries?.any { it.subject == value } == true
            "grades" -> (viewModel.gradesState.value as? StudentGradesUiState.Success)
                ?.grades?.items?.any { it.assessmentName == value } == true
            else -> (viewModel.attendanceState.value as? StudentAttendanceUiState.Success)
                ?.attendance?.items?.any { it.subjectName == value } == true
        }

        compose.waitUntil(10_000) {
            repository.counts() == mapOf("dashboard" to 1, "subjects" to 1, "schedule" to 1, "grades" to 1, "attendance" to 1) &&
                modules.indices.all { index -> hasModuleValue(modules[index], initialVisible[index]) }
        }

        contentTags.forEachIndexed { index, contentTag ->
            if (index > 0) compose.runOnIdle { activeModule = modules[index] }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(initialVisible[index]).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            compose.onNodeWithText(initialVisible[index]).assertExists()
            compose.onNodeWithTag(contentTag).assertExists().performTouchInput { swipeDown() }
            compose.waitUntil(10_000) { hasModuleValue(modules[index], updatedVisible[index]) }
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText(updatedVisible[index]).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            assertEquals("Pull refresh must issue exactly one repository load", 2, repository.counts()[modules[index]])
            compose.onNodeWithTag(pullTags[index]).assertExists()
            compose.onNodeWithText(updatedVisible[index]).assertExists()
        }
    }

    @Test
    fun freshAndStaleSnapshotStatusAndLastUpdatedRenderAcrossLocalesAndThemes() {
        val timestamp = 1_800_000_000_000L
        val spanish = withLocale("es")
        val english = withLocale("en-US")
        var language by mutableStateOf("es")
        var darkTheme by mutableStateOf(false)
        var stale by mutableStateOf(false)
        compose.setContent {
            val localizedContext = if (language == "es") spanish else english
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalContext provides localizedContext,
                androidx.compose.ui.platform.LocalConfiguration provides localizedContext.resources.configuration,
            ) {
                LuminoStudyTheme(darkTheme = darkTheme) {
                    val status = AcademicSnapshotStatus(offline = true, stale = stale, lastUpdatedEpochMillis = timestamp)
                    Column(Modifier.fillMaxSize()) {
                        StudentDashboardScreen(
                            StudentDashboardUiState.Success(
                                StudentDashboard(
                                    "Synthetic Student", listOf(DashboardEnrollment("Synthetic 2026", "Synthetic class")),
                                    emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), offlineSnapshotStatus = status,
                                ),
                            ),
                            institutionName = "Synthetic institution", onRetry = {}, modifier = Modifier.height(130.dp),
                        )
                        StudentSubjectsScreen(
                            StudentSubjectsUiState.Success(listOf(DashboardSubject("subject", "assignment", "Synthetic subject", "Class", "")), status),
                            StudentSubjectDetailUiState.Idle, {}, {}, {}, {}, modifier = Modifier.height(130.dp),
                        )
                        StudentScheduleScreen(
                            StudentScheduleUiState.Success(listOf(DashboardScheduleItem(LocalDate.now().dayOfWeek.value, "08:00", "09:00", "Synthetic schedule", "", "", null)), status),
                            {}, {}, modifier = Modifier.height(130.dp),
                        )
                        StudentGradesScreen(
                            StudentGradesUiState.Success(
                                StudentGrades(true, "Synthetic year", listOf(StudentAcademicPeriod("period", "Synthetic period", false)),
                                    listOf(StudentGradeItem("grade", "4.0", "5.0", "Synthetic assessment", "Synthetic period", "Synthetic subject", "Class", "", "2026-12-11")), emptyList()),
                                status,
                            ),
                            onPeriodSelected = {}, onRetry = {}, modifier = Modifier.height(130.dp),
                        )
                        StudentAttendanceScreen(
                            StudentAttendanceUiState.Success(
                                StudentAttendance(true, "Synthetic year", listOf(StudentAcademicPeriod("period", "Synthetic period", false)),
                                    listOf(StudentAttendanceItem("attendance", "2026-12-11", "PRESENT", null, "Synthetic subject", "")),
                                    StudentAttendanceSummary(1.0, 1.0, 0.0, 0.0, 0.0, 100.0)),
                                status,
                            ),
                            onPeriodSelected = {}, onRetry = {}, modifier = Modifier.height(130.dp),
                        )
                    }
                }
            }
        }

        for (languageCode in listOf("es", "en")) {
            for (isDark in listOf(false, true)) {
                for (isStale in listOf(false, true)) {
                    compose.runOnIdle {
                        language = languageCode
                        darkTheme = isDark
                        stale = isStale
                    }
                    compose.waitForIdle()
                    compose.onAllNodesWithTag("offline-snapshot-status").assertCountEquals(5)
                    val localizedContext = if (languageCode == "es") spanish else english
                    val updated = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                        .withLocale(localizedContext.resources.configuration.locales[0])
                        .withZone(ZoneId.systemDefault())
                        .format(Instant.ofEpochMilli(timestamp))
                    val expectedText = localizedContext.getString(
                        if (isStale) R.string.offline_data_stale_updated else R.string.offline_data_updated,
                        updated,
                    )
                    compose.onAllNodesWithText(expectedText).assertCountEquals(5)
                }
            }
        }
    }

    private class PullRefreshRepository : StudentDashboardRepository {
        private val requests = mutableMapOf("dashboard" to 0, "subjects" to 0, "schedule" to 0, "grades" to 0, "attendance" to 0)

        @Synchronized fun counts(): Map<String, Int> = requests.toMap()

        @Synchronized private fun next(module: String): Int {
            val count = (requests[module] ?: 0) + 1
            requests[module] = count
            return count
        }

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> {
            val version = next("dashboard")
            return Result.success(
                StudentDashboard(
                    studentName = "Synthetic Student v$version",
                    enrollments = listOf(DashboardEnrollment("Synthetic 2026", "Synthetic Class")),
                    subjects = listOf(subject(version)),
                    schedule = listOf(schedule(version)),
                    tasks = emptyList(), events = emptyList(), gradeSummaries = emptyList(),
                )
            )
        }

        override suspend fun loadSubjects(context: StudentDashboardContext): Result<List<DashboardSubject>> =
            Result.success(listOf(subject(next("subjects"))))

        override suspend fun loadSchedule(context: StudentDashboardContext): Result<List<DashboardScheduleItem>> =
            Result.success(listOf(schedule(next("schedule"))))

        override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?): Result<StudentGrades> {
            val version = next("grades")
            return Result.success(
                StudentGrades(
                    hasActiveEnrollment = true,
                    academicYearName = "Synthetic 2026",
                    periods = listOf(StudentAcademicPeriod("period-synthetic", "Synthetic period", false)),
                    items = listOf(StudentGradeItem("grade-synthetic", "4.0", "5.0", "Synthetic grade v$version", "Synthetic period", "Synthetic Mathematics", "Synthetic class", "", "2026-12-11")),
                    summaries = emptyList(),
                )
            )
        }

        override suspend fun loadAttendance(
            context: StudentDashboardContext,
            filters: com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters,
        ): Result<StudentAttendance> {
            val version = next("attendance")
            return Result.success(
                StudentAttendance(
                    hasActiveEnrollment = true,
                    academicYearName = "Synthetic 2026",
                    periods = listOf(StudentAcademicPeriod("period-synthetic", "Synthetic period", false)),
                    items = listOf(StudentAttendanceItem("attendance-synthetic", "2026-12-11", "PRESENT", null, "Synthetic attendance v$version", "")),
                    summary = StudentAttendanceSummary(1.0, 1.0, 0.0, 0.0, 0.0, 100.0),
                )
            )
        }

        private fun subject(version: Int) = DashboardSubject(
            "subject-synthetic", "assignment-synthetic", "Synthetic Mathematics v$version", "Synthetic Classroom", "",
        )

        private fun schedule(version: Int) = DashboardScheduleItem(
            LocalDate.now().dayOfWeek.value, "08:00", "09:00", "Synthetic Schedule v$version", "Synthetic Classroom", "", null,
        )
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
        compose.onNodeWithText(context.getString(R.string.connection_required_title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.connection_required_message)).assertExists()
        compose.onNodeWithText(context.getString(R.string.retry_connection)).assertHasClickAction().performClick()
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
