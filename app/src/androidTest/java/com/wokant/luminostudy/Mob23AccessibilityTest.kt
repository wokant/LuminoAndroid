package com.wokant.luminostudy

import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.RolePortalScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class Mob23AccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    private val baseContext: Context = ApplicationProvider.getApplicationContext()
    private val spanishContext: Context by lazy {
        val configuration = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("es"))
        }
        baseContext.createConfigurationContext(configuration)
    }

    @Test
    fun selectorsRemainReadableAndActionsAccessibleAtLargeFontScale() {
        val user = syntheticUser()
        val institution = user.memberships.first()
        var selectedInstitution: String? = null
        var selectedRole: MobileRole? = null
        var visibleScreen by androidx.compose.runtime.mutableStateOf(Selector.INSTITUTIONS)
        val appliedFontScale = mutableFloatStateOf(0f)

        setSpanishLargeTextContent {
            val fontScale = LocalDensity.current.fontScale
            SideEffect { appliedFontScale.floatValue = fontScale }
            LuminoStudyTheme {
                when (visibleScreen) {
                    Selector.INSTITUTIONS -> InstitutionSelectionScreen(
                        user = user,
                        institutions = user.memberships,
                        onSelect = { selectedInstitution = it },
                        onLogout = {}
                    )
                    Selector.ROLES -> RoleSelectionScreen(
                        user = user,
                        institution = institution,
                        onSelect = { selectedRole = it },
                        onChangeInstitution = {},
                        onLogout = {}
                    )
                }
            }
        }

        compose.runOnIdle { assertEquals(1.3f, appliedFontScale.floatValue, 0f) }
        compose.onNodeWithText("Selecciona tu institución").assertIsDisplayed()
        assertFullyWithinRoot("Selecciona tu institución")
        compose.onNodeWithContentDescription(
            "Seleccionar institución: Escuela Norte. Perfiles disponibles: Estudiante · Profesor."
        ).assertIsDisplayed().assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        compose.onNodeWithText("Escuela Norte", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Estudiante · Profesor", useUnmergedTree = true).assertIsDisplayed()
        assertFullyWithinRoot(
            "Seleccionar institución: Escuela Norte. Perfiles disponibles: Estudiante · Profesor.",
            contentDescription = true
        )
        compose.onNodeWithText("Cerrar sesión").performScrollTo().assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Escuela Norte").performScrollTo()
        compose.onNodeWithText("Escuela Norte").assertIsDisplayed().performClick()
        assertEquals(institution.schoolId, selectedInstitution)

        visibleScreen = Selector.ROLES
        compose.waitForIdle()
        compose.onNodeWithText("Selecciona tu espacio").assertIsDisplayed()
        compose.onNodeWithText("Solo puedes entrar con un perfil móvil autorizado.").assertIsDisplayed()
        compose.onNodeWithTag("role-selector-list").performScrollToIndex(0)
        compose.onNodeWithContentDescription(
            "Abrir portal de estudiante. Se comprobará que este perfil siga autorizado."
        ).assertIsDisplayed().assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        compose.onNodeWithText("Estudiante", useUnmergedTree = true).assertIsDisplayed()
        assertFullyWithinRoot(
            "Abrir portal de estudiante. Se comprobará que este perfil siga autorizado.",
            contentDescription = true
        )
        compose.onNodeWithText("Cambiar institución").performScrollTo().assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Cerrar sesión").performScrollTo().assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Estudiante").performScrollTo().performClick()
        assertEquals(MobileRole.STUDENT, selectedRole)
    }

    @Test
    fun everyPortalKeepsHeadingAndNavigationAccessibleAtLargeFontScale() {
        val user = syntheticUser()
        val institution = user.memberships.first()
        var activeRole by androidx.compose.runtime.mutableStateOf(MobileRole.STUDENT)
        val appliedFontScale = mutableFloatStateOf(0f)

        setSpanishLargeTextContent {
            val fontScale = LocalDensity.current.fontScale
            SideEffect { appliedFontScale.floatValue = fontScale }
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = MobileContext(institution.schoolId, activeRole),
                    institution = institution,
                    loginViewModel = LoginViewModel(FakeAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {}
                )
            }
        }

        val navigationLabels = mapOf(
            MobileRole.STUDENT to listOf("Inicio", "Horario", "Asignaturas", "Tareas", "Más"),
            MobileRole.GUARDIAN to listOf("Inicio", "Horarios", "Calificaciones", "Asistencia", "Más"),
            MobileRole.TEACHER to listOf("Inicio", "Asignaturas", "Notas", "Asistencia", "Más")
        )

        navigationLabels.forEach { (role, labels) ->
            activeRole = role
            compose.waitForIdle()
            compose.runOnIdle { assertEquals(1.3f, appliedFontScale.floatValue, 0f) }
            compose.onNodeWithText("Portal ${role.spanishName()}").assertIsDisplayed()
            assertFullyWithinRoot("Portal ${role.spanishName()}")
            labels.forEach { label ->
                assertAccessibleNavigationLabel(label)
            }
            if (role == MobileRole.TEACHER) {
                compose.onNodeWithText("Notas").performClick()
                assertAtLeastOneVisibleWithinRoot("Calificaciones")
            }
        }
    }

    private fun assertFullyWithinRoot(value: String, contentDescription: Boolean = false) {
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val node = if (contentDescription) compose.onNodeWithContentDescription(value) else compose.onNodeWithText(value)
        val bounds = node.fetchSemanticsNode().boundsInRoot
        assertTrue("$value has no visible bounds", bounds.width > 0f && bounds.height > 0f)
        assertTrue("$value is clipped at the left edge", bounds.left >= rootBounds.left)
        assertTrue("$value is clipped at the top edge", bounds.top >= rootBounds.top)
        assertTrue("$value is clipped at the right edge", bounds.right <= rootBounds.right)
        assertTrue("$value is clipped at the bottom edge", bounds.bottom <= rootBounds.bottom)
    }

    private fun assertAccessibleNavigationLabel(value: String) {
        val visibleNodes = visibleTextNodesWithinRoot(value)
        assertTrue(
            "Navigation label '$value' has no visible accessible click target",
            visibleNodes.any { it.config.contains(SemanticsActions.OnClick) }
        )
    }

    private fun assertAtLeastOneVisibleWithinRoot(value: String) {
        assertTrue("Text '$value' has no visible, unclipped semantics node", visibleTextNodesWithinRoot(value).isNotEmpty())
    }

    private fun visibleTextNodesWithinRoot(value: String) = compose.onAllNodesWithText(value).fetchSemanticsNodes().filter { node ->
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val bounds = node.boundsInRoot
        bounds.width > 0f && bounds.height > 0f &&
            bounds.left >= rootBounds.left && bounds.top >= rootBounds.top &&
            bounds.right <= rootBounds.right && bounds.bottom <= rootBounds.bottom
    }

    private fun setSpanishLargeTextContent(content: @Composable () -> Unit) {
        compose.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalContext provides spanishContext,
                LocalConfiguration provides spanishContext.resources.configuration,
                LocalDensity provides Density(currentDensity.density, fontScale = 1.3f)
            ) {
                content()
            }
        }
    }

    private fun syntheticUser() = SessionUser(
        id = "synthetic-user",
        email = "demo@example.test",
        firstName = "Demo",
        lastName = "User",
        memberships = listOf(
            SchoolMembership("school-north", "Escuela Norte", setOf(MobileRole.STUDENT, MobileRole.TEACHER)),
            SchoolMembership("school-south", "Escuela Sur", setOf(MobileRole.GUARDIAN))
        )
    )

    private fun MobileRole.spanishName() = when (this) {
        MobileRole.STUDENT -> "Estudiante"
        MobileRole.GUARDIAN -> "Acudiente"
        MobileRole.TEACHER -> "Profesor"
    }

    private enum class Selector { INSTITUTIONS, ROLES }

    private class FakeAuthRepository : AuthRepository {
        override val session: StateFlow<SessionUser?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String): SessionUser = error("unused in accessibility test")
        override suspend fun restoreSession(): SessionUser? = null
        override suspend fun refreshProfile(): SessionUser = error("unused in accessibility test")
        override suspend fun logout(): LogoutOutcome = LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
        override suspend fun logoutAll(): Boolean = true
    }
}
