package com.wokant.luminostudy

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.RolePortalScreen
import com.wokant.luminostudy.auth.presentation.RoleSelectionScreen
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Mob23ContextScreensTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun institutionAndRoleSelectorsAreInteractiveAndCaptureBothThemes() {
        var selectedSchool: String? = null
        var selectedRole: MobileRole? = null
        var darkTheme by mutableStateOf(false)
        var activeScreen by mutableStateOf(SelectorScreen.INSTITUTIONS)
        val user = syntheticUser()
        val school = user.memberships.first()

        compose.setContent {
            LuminoStudyTheme(darkTheme = darkTheme) {
                when (activeScreen) {
                    SelectorScreen.INSTITUTIONS -> InstitutionSelectionScreen(user, user.memberships, { selectedSchool = it }, {})
                    SelectorScreen.ROLES -> RoleSelectionScreen(user, school, { selectedRole = it }, {}, {})
                }
            }
        }
        for (dark in listOf(false, true)) {
            darkTheme = dark
            activeScreen = SelectorScreen.INSTITUTIONS
            compose.waitForIdle()
            compose.onNodeWithText("Selecciona tu institución").assertIsDisplayed()
            compose.onNodeWithText("Escuela Norte").assertIsDisplayed()
            compose.waitForIdle()
            saveScreenshot(
                "mob23-institutions-${if (dark) "dark" else "light"}.png",
                if (dark) Color.rgb(16, 23, 34) else Color.rgb(247, 249, 252)
            )
            compose.onNodeWithText("Escuela Norte").performClick()
            compose.waitForIdle()
        }
        assertEquals(school.schoolId, selectedSchool)

        for (dark in listOf(false, true)) {
            darkTheme = dark
            activeScreen = SelectorScreen.ROLES
            compose.waitForIdle()
            compose.onNodeWithText("Selecciona tu espacio").assertIsDisplayed()
            compose.onNodeWithText("Portal Estudiante").assertIsDisplayed()
            compose.waitForIdle()
            saveScreenshot(
                "mob23-roles-${if (dark) "dark" else "light"}.png",
                if (dark) Color.rgb(16, 23, 34) else Color.rgb(247, 249, 252)
            )
            compose.onNodeWithText("Portal Estudiante").performClick()
            compose.waitForIdle()
        }
        assertEquals(MobileRole.STUDENT, selectedRole)
    }

    @Test
    fun allThreePortalShellsRenderInLightAndDarkThemes() {
        val user = syntheticUser()
        val loginViewModel = LoginViewModel(FakeAuthRepository())
        val school = user.memberships.first()
        var darkTheme by mutableStateOf(false)
        var activeRole by mutableStateOf(MobileRole.STUDENT)

        compose.setContent {
            LuminoStudyTheme(darkTheme = darkTheme) {
                RolePortalScreen(
                    user = user,
                    context = MobileContext(school.schoolId, activeRole),
                    institution = school,
                    loginViewModel = loginViewModel,
                    onChangeInstitution = {},
                    onChangeRole = {}
                )
            }
        }
        for (dark in listOf(false, true)) {
            darkTheme = dark
            for (role in listOf(MobileRole.STUDENT, MobileRole.GUARDIAN, MobileRole.TEACHER)) {
                activeRole = role
                compose.waitForIdle()
                compose.onNodeWithText("Portal ${role.localized()}").assertIsDisplayed()
                compose.onNodeWithText("La información académica autorizada se mostrará aquí.").assertIsDisplayed()
                compose.waitForIdle()
                saveScreenshot(
                    "mob23-portal-${role.name.lowercase()}-${if (dark) "dark" else "light"}.png",
                    if (dark) Color.rgb(16, 23, 34) else Color.rgb(247, 249, 252)
                )
            }
        }
    }

    @Test
    fun guardianNavigationBarKeepsFullLabelAndDesignSystemSurfaceInBothThemes() {
        val user = syntheticUser()
        val school = user.memberships.last()
        val loginViewModel = LoginViewModel(FakeAuthRepository())
        var darkTheme by mutableStateOf(false)

        compose.setContent {
            LuminoStudyTheme(darkTheme = darkTheme) {
                RolePortalScreen(
                    user = user,
                    context = MobileContext(school.schoolId, MobileRole.GUARDIAN),
                    institution = school,
                    loginViewModel = loginViewModel,
                    onChangeInstitution = {},
                    onChangeRole = {}
                )
            }
        }

        for (dark in listOf(false, true)) {
            darkTheme = dark
            compose.waitForIdle()
            compose.onNodeWithText("Calificaciones").assertIsDisplayed()
            saveScreenshot(
                "mob23-portal-guardian-${if (dark) "dark" else "light"}.png",
                expectedBackground = if (dark) Color.rgb(16, 23, 34) else Color.rgb(247, 249, 252),
                expectedNavigationSurface = if (dark) Color.rgb(24, 34, 48) else Color.WHITE
            )
        }
    }

    private fun saveScreenshot(
        fileName: String,
        expectedBackground: Int,
        expectedNavigationSurface: Int? = null
    ) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LuminoStudy-MOB.2.3")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        assertEquals("Unexpected root background for $fileName", expectedBackground, bitmap.getPixel(0, 0))
        expectedNavigationSurface?.let { expected ->
            assertEquals("Unexpected navigation bar surface for $fileName", expected, bitmap.getPixel(4, bitmap.height - 20))
        }
        context.contentResolver.openOutputStream(uri).use { output ->
            checkNotNull(output)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        bitmap.recycle()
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

    private fun MobileRole.localized() = when (this) {
        MobileRole.STUDENT -> "Estudiante"
        MobileRole.GUARDIAN -> "Acudiente"
        MobileRole.TEACHER -> "Profesor"
    }

    private enum class SelectorScreen { INSTITUTIONS, ROLES }

    private class FakeAuthRepository : AuthRepository {
        override val session: StateFlow<SessionUser?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String): SessionUser = error("unused in screenshots")
        override suspend fun restoreSession(): SessionUser? = null
        override suspend fun refreshProfile(): SessionUser = error("unused in screenshots")
        override suspend fun logout(): Boolean = true
        override suspend fun logoutAll(): Boolean = true
    }
}
