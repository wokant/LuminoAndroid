package com.wokant.luminostudy

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.app.LuminoStudyApp
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Mob23NavigationTest {
    @get:Rule val compose = createComposeRule()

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

        compose.setContent {
            LuminoStudyTheme { LuminoStudyApp(loginViewModel, contextViewModel) }
        }

        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Selecciona tu institución").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Selecciona tu institución").assertIsDisplayed()
        compose.onNodeWithText("Escuela Norte").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Selecciona tu espacio").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Portal Estudiante").performClick()

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("La información académica autorizada se mostrará aquí.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("La información académica autorizada se mostrará aquí.").assertIsDisplayed()
        compose.onNodeWithText("Portal Estudiante").assertIsDisplayed()

        compose.onNodeWithText("Cambiar portal").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Selecciona tu espacio").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Portal Profesor").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Portal Profesor").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Portal Profesor").assertIsDisplayed()

        compose.onNodeWithText("Institución").performClick()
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
        override suspend fun logout(): Boolean {
            session.value = null
            contextStore.clear()
            return true
        }
        override suspend fun logoutAll(): Boolean = logout()
    }

    private class NavigationFakeContextStore : MobileContextStore {
        private val values = mutableMapOf<String, MobileContext>()
        override fun read(userId: String): MobileContext? = values[userId]
        override fun write(userId: String, context: MobileContext) { values[userId] = context }
        override fun clear() { values.clear() }
    }
}
