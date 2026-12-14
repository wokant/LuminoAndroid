package com.wokant.luminostudy

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ApplicationProvider
import com.wokant.luminostudy.app.LuminoStudyApp
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianContextRepository
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianMobileContext
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextUiState
import com.wokant.luminostudy.features.guardian.contextselection.presentation.GuardianContextViewModel
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardAcademicYear
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardClassroom
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardEnrollment
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardPeriodSummary
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardRepository
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardStudent
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianMobileDashboard
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardUiState
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardViewModel
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class Mob23NavigationTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val spanishContext: Context by lazy {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("es"))
        }
        context.createConfigurationContext(configuration)
    }

    @Test
    fun restoredSessionNavigatesThroughInstitutionAndRoleIntoPortal() {
        val profile = SessionUser(
            id = "synthetic-user",
            email = "synthetic@example.test",
            firstName = "Synthetic",
            lastName = "User",
            memberships = listOf(
                SchoolMembership("school-north", "Escuela Norte", setOf(MobileRole.STUDENT, MobileRole.TEACHER)),
                SchoolMembership("school-south", "Escuela Sur", setOf(MobileRole.GUARDIAN))
            )
        )
        val repository = NavigationFakeAuthRepository(profile)
        val loginViewModel = LoginViewModel(repository)
        val contextViewModel = MobileContextViewModel(repository, repository.contextStore)
        val studentDashboardViewModel = StudentDashboardViewModel(
            LoadStudentDashboard(NavigationFakeStudentDashboardRepository)
        )

        setSpanishContent {
            LuminoStudyTheme { LuminoStudyApp(loginViewModel, contextViewModel, studentDashboardViewModel) }
        }

        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Selecciona tu institución").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Selecciona tu institución").assertIsDisplayed()
        compose.onNodeWithText("Escuela Norte").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Selecciona tu espacio").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Estudiante").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("No hay una matrícula activa")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("No hay una matrícula activa").assertIsDisplayed()
        compose.onNodeWithText("Portal Estudiante").assertIsDisplayed()

        compose.onNodeWithTag("portal-context-actions").performClick()
        compose.onNodeWithTag("portal-action-change-profile").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Selecciona tu espacio").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Profesor").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Portal Profesor").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Portal Profesor").assertIsDisplayed()

        compose.onNodeWithTag("portal-context-actions").performClick()
        compose.onNodeWithTag("portal-action-change-institution").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Selecciona tu institución").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Escuela Sur").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Portal Acudiente").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Portal Acudiente").assertIsDisplayed()
        assertEquals(profile, repository.session.value)
        assertEquals(6, repository.profileRefreshes)
        assertEquals(MobileContext("school-south", MobileRole.GUARDIAN), repository.contextStore.read(profile.id))
    }

    @Test
    fun changingAccountWithinGuardianPortalClearsDashboardBeforeLoadingNewContext() {
        val guardian = sessionUser("guardian-a", "Guardian A")
        val nextGuardian = sessionUser("guardian-b", "Guardian B")
        val repository = GuardianSwitchAuthRepository(guardian)
        val guardianContextViewModel = GuardianContextViewModel(object : GuardianContextRepository {
            override suspend fun load(schoolId: String) = GuardianMobileContext(
                schoolId = schoolId,
                schoolName = "Synthetic School",
                children = listOf(GuardianChild("child-a", "Synthetic", "Child")),
            )
        })
        val dashboardViewModel = GuardianDashboardViewModel(object : GuardianDashboardRepository {
            override suspend fun load(schoolId: String, studentId: String) = GuardianMobileDashboard(
                student = GuardianDashboardStudent(studentId, "Synthetic", "Child"),
                enrollment = GuardianDashboardEnrollment(
                    GuardianDashboardAcademicYear("year", "2026", true),
                    GuardianDashboardClassroom("9A", "9"),
                ),
                summary = listOf(GuardianDashboardPeriodSummary("term-1", "Term 1", "4.5")),
            )
        })
        val loginViewModel = LoginViewModel(repository)
        val contextViewModel = MobileContextViewModel(repository, repository.contextStore)
        repository.contextStore.write(guardian.id, MobileContext("school-a", MobileRole.GUARDIAN))
        repository.contextStore.write(nextGuardian.id, MobileContext("school-a", MobileRole.GUARDIAN))
        val studentDashboardViewModel = StudentDashboardViewModel(
            LoadStudentDashboard(NavigationFakeStudentDashboardRepository)
        )

        compose.setContent {
            LuminoStudyTheme {
                LuminoStudyApp(
                    loginViewModel = loginViewModel,
                    contextViewModel = contextViewModel,
                    studentDashboardViewModel = studentDashboardViewModel,
                    guardianContextViewModel = guardianContextViewModel,
                    guardianDashboardViewModel = dashboardViewModel,
                )
            }
        }

        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Synthetic Child").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("guardian-child-child-a").performClick()
        compose.waitUntil(5_000) { dashboardViewModel.state.value is GuardianDashboardUiState.Content }

        repository.switchAccount(nextGuardian)

        compose.waitUntil(5_000) {
            dashboardViewModel.state.value == GuardianDashboardUiState.Hidden &&
                guardianContextViewModel.stateFor(nextGuardian.id, "school-a") is GuardianContextUiState.Content
        }
        assertEquals(GuardianDashboardUiState.Hidden, dashboardViewModel.state.value)
    }

    private fun sessionUser(id: String, firstName: String) = SessionUser(
        id = id,
        email = "$id@example.test",
        firstName = firstName,
        lastName = "Synthetic",
        memberships = listOf(SchoolMembership("school-a", "Synthetic School", setOf(MobileRole.GUARDIAN))),
    )

    private class NavigationFakeAuthRepository(
        private val restoredProfile: SessionUser
    ) : AuthRepository {
        override val session = MutableStateFlow<SessionUser?>(null)
        val contextStore = NavigationFakeContextStore()
        var profileRefreshes = 0

        override suspend fun login(email: String, password: String): SessionUser = restoredProfile
        override suspend fun restoreSession(): SessionUser = restoredProfile.also { session.value = it }
        override suspend fun refreshProfile(): SessionUser {
            profileRefreshes += 1
            return restoredProfile
        }
        override suspend fun logout(): LogoutOutcome {
            session.value = null
            contextStore.clear()
            return LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
        }
        override suspend fun logoutAll(): Boolean = true
    }

    private fun setSpanishContent(content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides spanishContext,
                LocalConfiguration provides spanishContext.resources.configuration
            ) {
                content()
            }
        }
    }

    private class NavigationFakeContextStore : MobileContextStore {
        private val values = mutableMapOf<String, MobileContext>()
        override fun read(userId: String): MobileContext? = values[userId]
        override fun write(userId: String, context: MobileContext) { values[userId] = context }
        override fun clear() { values.clear() }
    }

    private class GuardianSwitchAuthRepository(
        private var profile: SessionUser,
    ) : AuthRepository {
        override val session = MutableStateFlow<SessionUser?>(null)
        val contextStore = NavigationFakeContextStore()

        override suspend fun login(email: String, password: String): SessionUser = profile
        override suspend fun restoreSession(): SessionUser = profile.also { session.value = it }
        override suspend fun refreshProfile(): SessionUser = profile
        override suspend fun logout(): LogoutOutcome {
            session.value = null
            contextStore.clear()
            return LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
        }
        override suspend fun logoutAll(): Boolean = true

        fun switchAccount(nextProfile: SessionUser) {
            profile = nextProfile
            session.value = nextProfile
        }
    }

    private object NavigationFakeStudentDashboardRepository : StudentDashboardRepository {
        override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> =
            Result.success(
                StudentDashboard(
                    studentName = "Synthetic Student",
                    enrollments = emptyList(),
                    subjects = emptyList(),
                    schedule = emptyList(),
                    tasks = emptyList(),
                    events = emptyList(),
                    gradeSummaries = emptyList()
                )
            )
    }
}
