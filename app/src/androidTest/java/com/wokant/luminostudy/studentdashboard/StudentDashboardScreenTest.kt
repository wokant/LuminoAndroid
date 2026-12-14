package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import android.graphics.Bitmap
import android.content.res.Configuration
import java.io.File
import java.io.FileOutputStream
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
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
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.domain.StudentAcademicPeriod
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceSummary
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotResult
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardScreen
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.RolePortalScreen
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import com.wokant.luminostudy.R
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@RunWith(AndroidJUnit4::class)
class StudentDashboardScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun partialOfflineDashboardShowsAvailabilityAndOnlyAllowlistedSections() {
        val dashboard = syntheticDashboard().copy(
            isPartialOfflineSnapshot = true,
            offlineSnapshotStatus = AcademicSnapshotStatus(offline = true, lastUpdatedEpochMillis = 1_800_000_000_000L),
        )
        compose.setContent {
            LuminoStudyTheme {
                StudentDashboardScreen(
                    state = StudentDashboardUiState.Success(dashboard),
                    institutionName = "PRIVATE_INSTITUTION_CANARY",
                    onRetry = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        compose.onNodeWithTag("offline-snapshot-status").assertExists()
        compose.onNodeWithTag("student-dashboard-partial-offline-notice").assertExists()
        compose.onNodeWithTag("student-dashboard-section-enrollment").assertExists()
        compose.onNodeWithTag("student-dashboard-section-summary").assertExists()
        compose.onNodeWithTag("student-dashboard-section-student").assertDoesNotExist()
        compose.onNodeWithTag("student-dashboard-section-subjects").assertDoesNotExist()
        compose.onNodeWithTag("student-dashboard-section-schedule").assertDoesNotExist()
        compose.onNodeWithTag("student-dashboard-section-grades").assertDoesNotExist()
        compose.onNodeWithText("Synthetic Student").assertDoesNotExist()
        compose.onNodeWithText("PRIVATE_INSTITUTION_CANARY").assertDoesNotExist()
        compose.onNodeWithText("Synthetic assignment").assertDoesNotExist()
        compose.onNodeWithText("Synthetic event").assertDoesNotExist()
    }

    @Test
    fun rendersAllEightContractSectionsWithSyntheticDashboardContent() {
        val dashboard = syntheticDashboard()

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
    fun capturesPopulatedDashboardInSpanishAndEnglishLightAndDark() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var language by mutableStateOf("es")
        var darkTheme by mutableStateOf(false)
        val dashboard = syntheticDashboard()

        compose.setContent {
            val locale = if (language == "en") Locale.forLanguageTag("en-US") else Locale.forLanguageTag("es-CO")
            val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
            val localizedContext = context.createConfigurationContext(configuration)
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) {
                LuminoStudyTheme(darkTheme = darkTheme) {
                    StudentDashboardScreen(
                        state = StudentDashboardUiState.Success(dashboard),
                        institutionName = "Synthetic Institution",
                        onRetry = {},
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        val cacheDirectory = requireNotNull(context.externalCacheDir) { "App external cache directory is unavailable" }
        for (selectedLanguage in listOf("es", "en")) {
            language = selectedLanguage
            for (dark in listOf(false, true)) {
                darkTheme = dark
                compose.waitForIdle()
                val expectedSection = if (selectedLanguage == "en") "Enrollment and academic year" else "Matrícula y año académico"
                compose.onNodeWithText(expectedSection).assertExists()
                compose.onAllNodesWithText("Synthetic Mathematics").assertCountEquals(2)

                val appearance = if (dark) "dark" else "light"
                val screenshotFile = File(cacheDirectory, "lumino-sprint01-dashboard-$selectedLanguage-$appearance.png")
                check(!screenshotFile.exists()) { "Refusing to overwrite prior visual evidence: ${screenshotFile.name}" }
                val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
                FileOutputStream(screenshotFile).use { output ->
                    assertTrue("PNG screenshot could not be written", screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
                }
                screenshot.recycle()
                println("SPRINT01_VISUAL_SCREENSHOT=${screenshotFile.absolutePath}")
            }
        }
    }

    @Test
    fun populatedDashboardSummaryScrollsAboveRealPortalNavigationBar() {
        val dashboard = syntheticDashboard()
        val repository = object : StudentDashboardRepository {
            override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(dashboard)
        }
        val dashboardViewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val user = SessionUser(
            id = "synthetic-user",
            email = "demo@example.test",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership("synthetic-school", "Synthetic Institution", setOf(MobileRole.STUDENT)))
        )
        val institution = user.memberships.single()
        val mobileContext = com.wokant.luminostudy.auth.domain.model.MobileContext(institution.schoolId, MobileRole.STUDENT)
        val loginViewModel = LoginViewModel(SyntheticAuthRepository())

        compose.setContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = mobileContext,
                    institution = institution,
                    loginViewModel = loginViewModel,
                    onChangeInstitution = {},
                    onChangeRole = {},
                    studentDashboardViewModel = dashboardViewModel
                )
            }
        }
        compose.runOnIdle { dashboardViewModel.load(mobileContext) }

        compose.waitUntil(timeoutMillis = 5_000) {
            dashboardViewModel.state.value is StudentDashboardUiState.Success
        }
        val dashboardList = compose.onNodeWithTag("student-dashboard-content")
        dashboardList.assertExists()
        dashboardList.performScrollToIndex(7)
        val finalSummary = compose.onNodeWithTag("student-dashboard-section-summary")
        finalSummary.assertExists()
        val navigationBar = compose.onNodeWithTag("portalNavigationBar")
        navigationBar.assertExists()

        compose.waitForIdle()
        val summaryBounds = finalSummary.fetchSemanticsNode().boundsInRoot
        val navigationBounds = navigationBar.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Final academic summary must be fully above the persistent portal navigation bar: summary=$summaryBounds, navigation=$navigationBounds",
            summaryBounds.bottom <= navigationBounds.top
        )

        val cacheDirectory = requireNotNull(InstrumentationRegistry.getInstrumentation().targetContext.externalCacheDir)
        val screenshotFile = File(cacheDirectory, "lumino-sprint01-dashboard-bottom-scroll-20261202.png")
        check(!screenshotFile.exists()) { "Refusing to overwrite prior visual evidence: ${screenshotFile.name}" }
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(screenshotFile).use { output ->
            assertTrue("Bottom-scroll screenshot must be written", screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        screenshot.recycle()
        println("SPRINT01_BOTTOM_SCROLL_SCREENSHOT=${screenshotFile.absolutePath}")
    }

    @Test
    fun reconnectRevisionRefreshesOnlyTheVisibleSubjectsModule() {
        var subjectRequests = 0
        var attendanceRequests = 0
        val repository = object : StudentDashboardRepository {
            override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(syntheticDashboard())
            override suspend fun loadSubjectsSnapshot(context: StudentDashboardContext): Result<com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotResult<List<DashboardSubject>>> {
                subjectRequests += 1
                return Result.success(com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotResult(
                    syntheticDashboard().subjects,
                    com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus(),
                ))
            }
            override suspend fun loadAttendanceSnapshot(
                context: StudentDashboardContext,
                filters: StudentAttendanceFilters,
            ): Result<AcademicSnapshotResult<StudentAttendance>> {
                attendanceRequests++
                return Result.success(AcademicSnapshotResult(syntheticAttendance(), com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus()))
            }
        }
        val studentDashboardViewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val user = SessionUser(
            id = "synthetic-user",
            email = "synthetic@example.test",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership("synthetic-school", "Synthetic School", setOf(MobileRole.STUDENT))),
        )
        val context = MobileContext("synthetic-school", MobileRole.STUDENT)
        var reconnectRevision by mutableLongStateOf(0L)
        compose.setContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = context,
                    institution = user.memberships.single(),
                    loginViewModel = LoginViewModel(SyntheticAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {},
                    studentDashboardViewModel = studentDashboardViewModel,
                    connectivityRefreshRevision = reconnectRevision,
                )
            }
        }
        // Physical devices may finish registering the Compose root after setContent returns.
        compose.waitForIdle()
        compose.onNodeWithTag("portal-nav-${R.string.nav_subjects}").performClick()
        compose.waitUntil(timeoutMillis = 5_000) { subjectRequests == 1 }

        compose.runOnIdle { reconnectRevision = 1 }
        compose.waitUntil(timeoutMillis = 5_000) { subjectRequests == 2 }
        assertEquals("A single reconnect refresh should reload the visible module once", 2, subjectRequests)
        assertEquals("Reconnect on another module must not refresh Attendance", 0, attendanceRequests)
    }

    @Test
    fun reconnectRevisionRefreshesVisibleAttendanceWithSelectedFilters() {
        val requestedFilters = mutableListOf<StudentAttendanceFilters>()
        val repository = object : StudentDashboardRepository {
            override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> = Result.success(syntheticDashboard())
            override suspend fun loadAttendanceSnapshot(
                context: StudentDashboardContext,
                filters: StudentAttendanceFilters,
            ): Result<AcademicSnapshotResult<StudentAttendance>> {
                requestedFilters += filters
                return Result.success(AcademicSnapshotResult(syntheticAttendance(), com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus()))
            }
        }
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val user = SessionUser(
            id = "synthetic-user",
            email = "synthetic@example.test",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership("synthetic-school", "Synthetic School", setOf(MobileRole.STUDENT))),
        )
        val context = MobileContext("synthetic-school", MobileRole.STUDENT)
        var reconnectRevision by mutableLongStateOf(0L)
        var validatedRevision by mutableLongStateOf(0L)
        compose.setContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = context,
                    institution = user.memberships.single(),
                    loginViewModel = LoginViewModel(SyntheticAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {},
                    studentDashboardViewModel = viewModel,
                    connectivityRefreshRevision = reconnectRevision,
                    validatedNetworkRevision = validatedRevision,
                )
            }
        }

        compose.waitForIdle()
        compose.onNodeWithTag("portal-nav-${R.string.nav_more}").performClick()
        val attendanceLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.nav_attendance)
        compose.onNodeWithText(attendanceLabel).performClick()
        compose.waitUntil(timeoutMillis = 5_000) { requestedFilters.size == 1 }

        val selectedFilters = StudentAttendanceFilters(
            from = "2026-01-01",
            to = "2026-01-31",
            academicPeriodId = "synthetic-period-2",
            subjectId = "synthetic-subject-4",
            status = "PRESENT",
        )
        viewModel.loadAttendance(context, selectedFilters)
        compose.waitUntil(timeoutMillis = 5_000) { requestedFilters.size == 2 }

        compose.runOnIdle { reconnectRevision = 1L }
        compose.waitUntil(timeoutMillis = 5_000) { requestedFilters.size == 3 }
        assertEquals("Reconnect must retain the active Attendance query", selectedFilters, requestedFilters.last())

        // A revision that was not validated for the current network cannot refresh cached context.
        compose.runOnIdle {
            validatedRevision = 99L
            reconnectRevision = 2L
        }
        compose.waitForIdle()
        assertEquals("An unvalidated network revision must not trigger Attendance", 3, requestedFilters.size)
    }

    @Test
    fun reconnectRevisionRefreshesVisibleDashboardAndShowsTheUpdatedResponse() {
        val repository = ConnectivityRefreshRepository(syntheticDashboard())
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val user = SessionUser(
            id = "synthetic-user",
            email = "synthetic@example.test",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership("synthetic-school", "Synthetic School", setOf(MobileRole.STUDENT))),
        )
        val context = MobileContext("synthetic-school", MobileRole.STUDENT)
        var reconnectRevision by mutableLongStateOf(0L)
        var validatedRevision by mutableLongStateOf(0L)
        compose.setContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = context,
                    institution = user.memberships.single(),
                    loginViewModel = LoginViewModel(SyntheticAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {},
                    studentDashboardViewModel = viewModel,
                    connectivityRefreshRevision = reconnectRevision,
                    validatedNetworkRevision = validatedRevision,
                )
            }
        }
        compose.runOnIdle { viewModel.load(context, user.id) }
        compose.waitUntil(timeoutMillis = 5_000) {
            repository.dashboardRequests == 1 &&
                (viewModel.state.value as? StudentDashboardUiState.Success)?.dashboard?.studentName == "Synthetic dashboard v1"
        }

        compose.runOnIdle { reconnectRevision = 1L }
        compose.waitUntil(timeoutMillis = 5_000) {
            repository.dashboardRequests == 2 &&
                (viewModel.state.value as? StudentDashboardUiState.Success)?.dashboard?.studentName == "Synthetic dashboard v2"
        }
        compose.waitForIdle()
        compose.onNodeWithText("Synthetic dashboard v2").assertExists()
        assertEquals(2, repository.dashboardRequests)

        compose.runOnIdle {
            validatedRevision = 99L
            reconnectRevision = 2L
        }
        compose.waitForIdle()
        assertEquals("An unvalidated revision must not refetch Dashboard", 2, repository.dashboardRequests)
    }

    @Test
    fun reconnectRevisionRefreshesVisibleGradesAndKeepsTheSelectedPeriod() {
        val repository = ConnectivityRefreshRepository(syntheticDashboard())
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val user = SessionUser(
            id = "synthetic-user",
            email = "synthetic@example.test",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership("synthetic-school", "Synthetic School", setOf(MobileRole.STUDENT))),
        )
        val context = MobileContext("synthetic-school", MobileRole.STUDENT)
        var reconnectRevision by mutableLongStateOf(0L)
        var validatedRevision by mutableLongStateOf(0L)
        compose.setContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = context,
                    institution = user.memberships.single(),
                    loginViewModel = LoginViewModel(SyntheticAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {},
                    studentDashboardViewModel = viewModel,
                    connectivityRefreshRevision = reconnectRevision,
                    validatedNetworkRevision = validatedRevision,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("portal-nav-${R.string.nav_more}").performClick()
        val gradesLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.nav_grades)
        compose.onNodeWithText(gradesLabel).performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            repository.gradePeriods == listOf(null) &&
                (viewModel.gradesState.value as? com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState.Success)
                    ?.grades?.items?.singleOrNull()?.assessmentName == "Synthetic assessment v1"
        }

        compose.onNodeWithTag("student-grades-period-filter").performClick()
        compose.onNodeWithText("Synthetic period").performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            repository.gradePeriods == listOf(null, "period-synthetic") &&
                (viewModel.gradesState.value as? com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState.Success)
                    ?.grades?.items?.singleOrNull()?.assessmentName == "Synthetic assessment v2"
        }

        compose.runOnIdle { reconnectRevision = 1L }
        compose.waitUntil(timeoutMillis = 5_000) {
            repository.gradePeriods == listOf(null, "period-synthetic", "period-synthetic") &&
                (viewModel.gradesState.value as? com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState.Success)
                    ?.grades?.items?.singleOrNull()?.assessmentName == "Synthetic assessment v3"
        }
        compose.waitForIdle()
        compose.onNodeWithText("Synthetic assessment v3").assertExists()
        assertEquals(listOf(null, "period-synthetic", "period-synthetic"), repository.gradePeriods)

        compose.runOnIdle {
            validatedRevision = 99L
            reconnectRevision = 2L
        }
        compose.waitForIdle()
        assertEquals("An unvalidated revision must not refetch Grades", 3, repository.gradePeriods.size)
    }

    private class ConnectivityRefreshRepository(
        private val dashboard: StudentDashboard,
    ) : StudentDashboardRepository {
        var dashboardRequests = 0
            private set
        var gradePeriods = mutableListOf<String?>()
            private set

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> {
            dashboardRequests += 1
            return Result.success(dashboard.copy(studentName = "Synthetic dashboard v$dashboardRequests"))
        }

        override suspend fun loadGrades(context: StudentDashboardContext, academicPeriodId: String?): Result<StudentGrades> {
            gradePeriods += academicPeriodId
            val version = gradePeriods.size
            return Result.success(
                StudentGrades(
                    hasActiveEnrollment = true,
                    academicYearName = "Synthetic 2026",
                    periods = listOf(StudentAcademicPeriod("period-synthetic", "Synthetic period", false)),
                    items = listOf(
                        StudentGradeItem(
                            "grade-synthetic", "4.0", "5.0", "Synthetic assessment v$version", "Synthetic period",
                            "Synthetic Mathematics", "Synthetic class", "", "2026-12-11",
                        ),
                    ),
                    summaries = emptyList(),
                ),
            )
        }
    }

    private fun syntheticDashboard() = StudentDashboard(
        studentName = "Synthetic Student",
        enrollments = listOf(DashboardEnrollment("2026", "Synthetic 9A")),
        subjects = listOf(DashboardSubject("subject-1", "assignment-1", "Synthetic Mathematics", "Synthetic 9A", "Synthetic Teacher")),
        schedule = listOf(DashboardScheduleItem(1, "08:00", "09:00", "Synthetic Mathematics", "Synthetic 9A", "Synthetic Teacher", "Room 9A")),
        tasks = listOf(DashboardTask("task-1", "Synthetic assignment", "Synthetic description", null, "OPEN", "Synthetic Mathematics", "Synthetic 9A")),
        events = listOf(DashboardEvent("event-1", "Synthetic event", null, "2026-12-01T09:00:00Z", "2026-12-01T10:00:00Z", null)),
        gradeSummaries = listOf(DashboardGradeSummary("Term 1", "4.5")),
        grades = listOf(DashboardGrade("grade-1", "4.5", "Synthetic quiz", "5.0", "Term 1", "Synthetic Mathematics"))
    )

    private fun syntheticAttendance() = StudentAttendance(
        hasActiveEnrollment = true,
        academicYearName = "Synthetic 2026",
        periods = emptyList(),
        items = emptyList(),
        summary = StudentAttendanceSummary(0.0, 0.0, 0.0, 0.0, 0.0, null),
    )

    private class SyntheticAuthRepository : AuthRepository {
        override val session: StateFlow<SessionUser?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String): SessionUser = error("Not used by the screen test")
        override suspend fun restoreSession(): SessionUser? = null
        override suspend fun refreshProfile(): SessionUser = error("Not used by the screen test")
        override suspend fun logout(): LogoutOutcome = LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
        override suspend fun logoutAll(): Boolean = true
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

    @Test
    fun refreshingStateKeepsDashboardContentMounted() {
        val dashboard = syntheticDashboard()
        compose.setContent {
            LuminoStudyTheme {
                StudentDashboardScreen(
                    state = StudentDashboardUiState.Refreshing(dashboard),
                    institutionName = "Synthetic Institution",
                    onRetry = {},
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag("student-dashboard-refreshing").assertExists()
        compose.onNodeWithTag("student-dashboard-content").assertExists()
        compose.onNodeWithText("Synthetic Student").assertExists()
        compose.onNodeWithText("Synthetic Institution").assertExists()
    }

    @Test
    fun physicalPullGestureInvokesRefreshHandler() {
        val dashboard = syntheticDashboard()
        var refreshCalls = 0
        compose.setContent {
            LuminoStudyTheme {
                StudentDashboardScreen(
                    state = StudentDashboardUiState.Success(dashboard),
                    institutionName = "Synthetic Institution",
                    onRetry = {},
                    onRefresh = { refreshCalls++ },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        compose.onNodeWithTag("student-dashboard-content").performTouchInput {
            swipeDown(startY = 2f, endY = height - 2f, durationMillis = 800)
        }

        compose.waitUntil(timeoutMillis = 5_000) { refreshCalls == 1 }
        assertEquals(1, refreshCalls)
    }

    @Test
    fun rolePortalPhysicalPullRefreshReloadsThroughDashboardViewModel() {
        val dashboard = syntheticDashboard()
        val repository = CountingDashboardRepository(dashboard)
        val refreshedDashboard = dashboard.copy(studentName = "Updated Synthetic Student")
        val refreshResult = CompletableDeferred<Result<StudentDashboard>>()
        repository.nextResult = refreshResult
        val dashboardViewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val user = SessionUser(
            id = "synthetic-user",
            email = "demo@example.test",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership("synthetic-school", "Synthetic Institution", setOf(MobileRole.STUDENT)))
        )
        val institution = user.memberships.single()
        val context = com.wokant.luminostudy.auth.domain.model.MobileContext(institution.schoolId, MobileRole.STUDENT)

        compose.setContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = context,
                    institution = institution,
                    loginViewModel = LoginViewModel(SyntheticAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {},
                    studentDashboardViewModel = dashboardViewModel
                )
            }
        }
        compose.runOnIdle { dashboardViewModel.load(context, user.id) }
        compose.waitUntil(timeoutMillis = 5_000) {
            repository.loadCount == 1 && dashboardViewModel.state.value is StudentDashboardUiState.Success
        }

        compose.onNodeWithTag("student-dashboard-content").performTouchInput {
            swipeDown(startY = 2f, endY = height - 2f, durationMillis = 800)
        }

        compose.waitUntil(timeoutMillis = 5_000) {
            repository.loadCount == 2 && dashboardViewModel.state.value is StudentDashboardUiState.Refreshing
        }
        compose.onNodeWithTag("student-dashboard-refreshing").assertExists()
        compose.onNodeWithTag("student-dashboard-content").assertExists()
        compose.onAllNodesWithText("Synthetic Student", substring = false).assertCountEquals(2)
        refreshResult.complete(Result.success(refreshedDashboard))
        compose.waitUntil(timeoutMillis = 5_000) {
            (dashboardViewModel.state.value as? StudentDashboardUiState.Success)?.dashboard?.studentName == "Updated Synthetic Student"
        }
        compose.onNodeWithTag("student-dashboard-refreshing").assertDoesNotExist()
        compose.onNodeWithText("Updated Synthetic Student").assertExists()
        assertEquals(2, repository.loadCount)
    }

    private class CountingDashboardRepository(
        private val dashboard: StudentDashboard
    ) : StudentDashboardRepository {
        var nextResult: CompletableDeferred<Result<StudentDashboard>>? = null
        var loadCount = 0
            private set

        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> {
            loadCount += 1
            if (loadCount == 2) return requireNotNull(nextResult).await()
            return Result.success(dashboard)
        }
    }
}
