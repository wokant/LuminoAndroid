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
