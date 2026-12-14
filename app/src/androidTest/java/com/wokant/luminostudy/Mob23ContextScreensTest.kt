package com.wokant.luminostudy

import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.features.contextselection.presentation.InstitutionSelectionScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.RolePortalScreen
import com.wokant.luminostudy.features.contextselection.presentation.RoleSelectionScreen
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class Mob23ContextScreensTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val spanishContext: Context by lazy {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("es"))
        }
        context.createConfigurationContext(configuration)
    }
    private val englishContext: Context by lazy {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("en-US"))
        }
        context.createConfigurationContext(configuration)
    }

    @Test
    fun institutionAndRoleSelectorsAreInteractiveAndCaptureBothThemes() {
        var selectedSchool: String? = null
        var selectedRole: MobileRole? = null
        var darkTheme by mutableStateOf(false)
        var activeScreen by mutableStateOf(SelectorScreen.INSTITUTIONS)
        val user = syntheticUser()
        val school = user.memberships.first()

        setSpanishContent {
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
                "mob23-parity-institutions-${if (dark) "dark" else "light"}.png",
                if (dark) Color.rgb(16, 23, 34) else Color.rgb(247, 249, 252)
            )
        }
        compose.onNodeWithText("Escuela Norte").performClick()
        compose.waitForIdle()
        assertEquals(school.schoolId, selectedSchool)

        for (dark in listOf(false, true)) {
            darkTheme = dark
            activeScreen = SelectorScreen.ROLES
            compose.waitForIdle()
            compose.onNodeWithText("Selecciona tu espacio").assertIsDisplayed()
            compose.onNodeWithText("Solo puedes entrar con un perfil móvil autorizado.").assertIsDisplayed()
            compose.onNodeWithText("Estudiante").assertIsDisplayed()
            compose.onNodeWithTag("role-selector-list").performScrollToIndex(0)
            compose.waitForIdle()
            saveScreenshot(
                "mob23-parity-roles-${if (dark) "dark" else "light"}.png",
                if (dark) Color.rgb(16, 23, 34) else Color.rgb(247, 249, 252)
            )
        }
        compose.onNodeWithText("Estudiante").performClick()
        compose.waitForIdle()
        assertEquals(MobileRole.STUDENT, selectedRole)
    }

    @Test
    fun allThreePortalShellsRenderInLightAndDarkThemes() {
        val user = syntheticUser()
        val loginViewModel = LoginViewModel(FakeAuthRepository())
        val school = user.memberships.first()
        var darkTheme by mutableStateOf(false)
        var activeRole by mutableStateOf(MobileRole.STUDENT)

        setSpanishContent {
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
                compose.onNodeWithText("El contenido autorizado de este espacio se integrará en fases posteriores.").assertIsDisplayed()
                compose.waitForIdle()
                saveScreenshot(
                    "mob23-parity-portal-${role.name.lowercase()}-${if (dark) "dark" else "light"}.png",
                    if (dark) Color.rgb(16, 23, 34) else Color.rgb(247, 249, 252),
                    if (dark) Color.rgb(24, 34, 48) else Color.WHITE
                )
            }
        }
    }

    @Test
    fun capturesInstitutionRoleAndPortalScreensInSpanishAndEnglishWithoutLanguageSelector() {
        val user = syntheticUser()
        val institution = user.memberships.first()
        val loginViewModel = LoginViewModel(FakeAuthRepository())
        var language by mutableStateOf("es")
        var screen by mutableStateOf(LocalizedScreen.INSTITUTIONS)

        compose.setContent {
            val localizedContext = if (language == "es") spanishContext else englishContext
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) {
                LuminoStudyTheme(darkTheme = false) {
                    when (screen) {
                        LocalizedScreen.INSTITUTIONS -> InstitutionSelectionScreen(user, user.memberships, {}, {})
                        LocalizedScreen.PROFILES -> RoleSelectionScreen(user, institution, {}, {}, {})
                        LocalizedScreen.PORTAL -> RolePortalScreen(
                            user = user,
                            context = MobileContext(institution.schoolId, MobileRole.STUDENT),
                            institution = institution,
                            loginViewModel = loginViewModel,
                            onChangeInstitution = {},
                            onChangeRole = {}
                        )
                    }
                }
            }
        }

        for (selectedLanguage in listOf("es", "en")) {
            language = selectedLanguage
            compose.waitForIdle()
            screen = LocalizedScreen.INSTITUTIONS
            compose.waitForIdle()
            compose.onNodeWithText(if (language == "es") "Selecciona tu institución" else "Select your institution")
                .assertIsDisplayed()
            compose.onNodeWithText("Escuela Norte").assertIsDisplayed()
            assertLanguageSelectorAbsent()
            saveI18nScreenshot("android-institutions-$language.png")

            screen = LocalizedScreen.PROFILES
            compose.waitForIdle()
            compose.onNodeWithText(if (language == "es") "Selecciona tu espacio" else "Choose your space")
                .assertIsDisplayed()
            compose.onNodeWithText("Escuela Norte").assertIsDisplayed()
            assertLanguageSelectorAbsent()
            saveI18nScreenshot("android-profiles-$language.png")

            screen = LocalizedScreen.PORTAL
            compose.waitForIdle()
            compose.onNodeWithText(if (language == "es") "Portal Estudiante" else "Student portal")
                .assertIsDisplayed()
            compose.onNodeWithText(
                if (language == "es") "El contenido autorizado de este espacio se integrará en fases posteriores."
                else "Authorized content for this space will be added in a later phase."
            ).assertIsDisplayed()
            assertLanguageSelectorAbsent()
            saveI18nScreenshot("android-portal-$language.png")
        }
    }

    @Test
    fun capturesContextSelectionParityMatrixForSpanishEnglishAndBothThemes() {
        val user = syntheticUser().copy(
            firstName = "Cuenta",
            lastName = "Sintética",
            memberships = listOf(
                SchoolMembership(
                    "synthetic-north",
                    "Institución sintética norte",
                    setOf(MobileRole.STUDENT, MobileRole.TEACHER)
                ),
                SchoolMembership(
                    "synthetic-south",
                    "Institución sintética sur",
                    setOf(MobileRole.GUARDIAN)
                )
            )
        )
        val institution = user.memberships.first()
        var language by mutableStateOf("es")
        var darkTheme by mutableStateOf(false)
        var screen by mutableStateOf(SelectorScreen.INSTITUTIONS)

        compose.setContent {
            val localizedContext = if (language == "es") spanishContext else englishContext
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) {
                LuminoStudyTheme(darkTheme = darkTheme) {
                    when (screen) {
                        SelectorScreen.INSTITUTIONS -> InstitutionSelectionScreen(user, user.memberships, {}, {})
                        SelectorScreen.ROLES -> RoleSelectionScreen(user, institution, {}, {}, {})
                    }
                }
            }
        }

        for (selectedLanguage in listOf("es", "en")) {
            language = selectedLanguage
            for (dark in listOf(false, true)) {
                darkTheme = dark
                val appearance = if (dark) "dark" else "light"
                for (selectedScreen in listOf(SelectorScreen.INSTITUTIONS, SelectorScreen.ROLES)) {
                    screen = selectedScreen
                    compose.waitForIdle()
                    val expectedTitle = when (selectedScreen) {
                        SelectorScreen.INSTITUTIONS -> if (selectedLanguage == "es") "Selecciona tu institución" else "Select your institution"
                        SelectorScreen.ROLES -> if (selectedLanguage == "es") "Selecciona tu espacio" else "Choose your space"
                    }
                    compose.onNodeWithText(expectedTitle).assertIsDisplayed()
                    compose.onNodeWithText("Cuenta Sintética").assertIsDisplayed()
                    compose.onNodeWithText("Institución sintética norte").assertIsDisplayed()
                    assertLanguageSelectorAbsent()
                    val screenName = if (selectedScreen == SelectorScreen.INSTITUTIONS) "institutions" else "profiles"
                    saveParityScreenshot("android-$screenName-$selectedLanguage-$appearance.png")
                }
            }
        }
    }

    @Test
    fun guardianNavigationBarKeepsFullLabelAndDesignSystemSurfaceInBothThemes() {
        val user = syntheticUser()
        val school = user.memberships.last()
        val loginViewModel = LoginViewModel(FakeAuthRepository())
        var darkTheme by mutableStateOf(false)

        setSpanishContent {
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
            val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
            assertNavigationSurface(
                expected = if (dark) Color.rgb(24, 34, 48) else Color.WHITE,
                bitmap = screenshot
            )
            screenshot.recycle()
        }
    }

    @Test
    fun teacherUsesShortTabLabelAndFullGradesScreenTitle() {
        val user = syntheticUser()
        val school = user.memberships.first()
        setSpanishContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = MobileContext(school.schoolId, MobileRole.TEACHER),
                    institution = school,
                    loginViewModel = LoginViewModel(FakeAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {}
                )
            }
        }

        compose.onNodeWithText("Notas").assertIsDisplayed().performClick()
        compose.onAllNodesWithText("Calificaciones").assertCountEquals(2)
    }

    @Test
    fun portalContextActionsAreGroupedInAccessibleMenuAndConfirmLogoutAll() {
        val user = syntheticUser()
        val school = user.memberships.first()
        setSpanishContent {
            LuminoStudyTheme {
                RolePortalScreen(
                    user = user,
                    context = MobileContext(school.schoolId, MobileRole.TEACHER),
                    institution = school,
                    loginViewModel = LoginViewModel(FakeAuthRepository()),
                    onChangeInstitution = {},
                    onChangeRole = {}
                )
            }
        }

        compose.onNodeWithTag("portal-context-actions").assertIsDisplayed().performClick()
        compose.onNodeWithTag("portal-action-change-institution").assertIsDisplayed()
        compose.onNodeWithTag("portal-action-change-profile").assertIsDisplayed()
        compose.onNodeWithTag("portal-action-sign-out").assertIsDisplayed()
        compose.onNodeWithTag("portal-action-sign-out-all").assertIsDisplayed().performClick()
        compose.onNodeWithTag("logout-all-confirmation").assertIsDisplayed()
    }

    private fun saveScreenshot(
        fileName: String,
        expectedBackground: Int,
        expectedNavigationSurface: Int? = null
    ) {
        val uniqueFileName = "${fileName.removeSuffix(".png")}-${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, uniqueFileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LuminoStudy-MOB.2.3-PARITY")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        assertEquals("Unexpected root background for $fileName", expectedBackground, bitmap.getPixel(0, 0))
        expectedNavigationSurface?.let { assertNavigationSurface(it, bitmap, fileName) }
        context.contentResolver.openOutputStream(uri).use { output ->
            checkNotNull(output)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        bitmap.recycle()
    }

    private fun saveI18nScreenshot(fileName: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LuminoStudy-I18N-Mobile-20261130-final")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        context.contentResolver.openOutputStream(uri).use { output ->
            checkNotNull(output)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        bitmap.recycle()
    }

    private fun saveParityScreenshot(fileName: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LuminoStudy-Context-Parity-20261130-aligned")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        context.contentResolver.openOutputStream(uri).use { output ->
            checkNotNull(output)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        bitmap.recycle()
    }

    private fun assertLanguageSelectorAbsent() {
        compose.onAllNodesWithText("Idioma").assertCountEquals(0)
        compose.onAllNodesWithText("Language").assertCountEquals(0)
    }

    private fun assertNavigationSurface(expected: Int, bitmap: Bitmap, label: String = "portal") {
        val navigationBar = compose.onNodeWithTag("portalNavigationBar")
        navigationBar.assertIsDisplayed()
        val bounds = navigationBar.fetchSemanticsNode().boundsInRoot
        val sampleX = bounds.center.x.toInt().coerceIn(0, bitmap.width - 1)
        val sampleY = bounds.center.y.toInt().coerceIn(0, bitmap.height - 1)
        assertEquals("Unexpected navigation bar surface for $label", expected, bitmap.getPixel(sampleX, sampleY))
    }

    private fun setSpanishContent(content: @Composable () -> Unit) {
        setLocalizedContent(spanishContext, content)
    }

    private fun setLocalizedContent(localizedContext: Context, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) { content() }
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

    private fun MobileRole.localized() = when (this) {
        MobileRole.STUDENT -> "Estudiante"
        MobileRole.GUARDIAN -> "Acudiente"
        MobileRole.TEACHER -> "Profesor"
    }

    private enum class SelectorScreen { INSTITUTIONS, ROLES }
    private enum class LocalizedScreen { INSTITUTIONS, PROFILES, PORTAL }

    private class FakeAuthRepository : AuthRepository {
        override val session: StateFlow<SessionUser?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String): SessionUser = error("unused in screenshots")
        override suspend fun restoreSession(): SessionUser? = null
        override suspend fun refreshProfile(): SessionUser = error("unused in screenshots")
        override suspend fun logout(): LogoutOutcome = LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
        override suspend fun logoutAll(): Boolean = true
    }
}
