package com.wokant.luminostudy

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.presentation.LoginScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class LoginScreenTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun showsRealLoginFieldsAndDoesNotExposeDemoCredentials() {
        val viewModel = LoginViewModel(FakeAuthRepository())
        setSpanishContent { LuminoStudyTheme { LoginScreen(viewModel) } }
        compose.onNodeWithText("ACCESO SEGURO").assertIsDisplayed()
        compose.onNodeWithText("Bienvenido de nuevo").assertIsDisplayed()
        compose.onNodeWithText("Correo electrónico").assertIsDisplayed()
        compose.onNodeWithText("Contraseña").assertIsDisplayed()
        compose.onAllNodesWithText("Idioma").assertCountEquals(0)
        compose.onAllNodesWithText("Language").assertCountEquals(0)
        compose.onNodeWithText("estudiante@lumino.test").assertDoesNotExist()
        compose.onNodeWithText("LuminoDemo26!").assertDoesNotExist()
    }

    @Test
    fun capturesFinalLightLogin() {
        setSpanishContent { LuminoStudyTheme(darkTheme = false) { LoginScreen(LoginViewModel(FakeAuthRepository())) } }
        compose.onNodeWithText("Correo electrónico").assertIsDisplayed()
        compose.waitForIdle()
        saveScreenshot("mob23-parity-login-light.png")
    }

    @Test
    fun capturesFinalDarkLogin() {
        setSpanishContent { LuminoStudyTheme(darkTheme = true) { LoginScreen(LoginViewModel(FakeAuthRepository())) } }
        compose.onNodeWithText("Correo electrónico").assertIsDisplayed()
        compose.waitForIdle()
        saveScreenshot("mob23-parity-login-dark.png")
    }

    @Test
    fun capturesLoginInSpanishAndEnglishWithoutLanguageSelector() {
        val spanish = withLocale("es")
        val english = withLocale("en-US")
        var language by mutableStateOf("es")
        compose.setContent {
            val localizedContext = if (language == "es") spanish else english
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) {
                LuminoStudyTheme(darkTheme = false) { LoginScreen(LoginViewModel(FakeAuthRepository())) }
            }
        }
        for ((languageCode, emailLabel, heading) in listOf(
            Triple("es", "Correo electrónico", "Bienvenido de nuevo"),
            Triple("en", "Email", "Welcome back")
        )) {
            language = languageCode
            compose.waitForIdle()
            compose.onNodeWithText(emailLabel).assertIsDisplayed()
            compose.onNodeWithText(heading).assertIsDisplayed()
            compose.onAllNodesWithText("Idioma").assertCountEquals(0)
            compose.onAllNodesWithText("Language").assertCountEquals(0)
            compose.waitForIdle()
            saveI18nScreenshot("android-login-$languageCode.png")
        }
    }

    private fun withLocale(languageTag: String): Context {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        }
        return context.createConfigurationContext(configuration)
    }

    private fun setSpanishContent(content: @Composable () -> Unit) {
        val localizedContext = withLocale("es")
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) { content() }
        }
    }

    private fun saveScreenshot(fileName: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LuminoStudy-MOB.2.3-PARITY")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        context.contentResolver.openOutputStream(uri).use { output ->
            checkNotNull(output)
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        screenshot.recycle()
    }

    private fun saveI18nScreenshot(fileName: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LuminoStudy-I18N-Mobile-20261130-final")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        context.contentResolver.openOutputStream(uri).use { output ->
            checkNotNull(output)
            check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
        }
        screenshot.recycle()
    }

    private class FakeAuthRepository : AuthRepository {
        private val mutableSession = MutableStateFlow<SessionUser?>(null)
        override val session: StateFlow<SessionUser?> = mutableSession
        override suspend fun login(email: String, password: String) = SessionUser(
            "user", email, "Synthetic", "Student",
            listOf(SchoolMembership("school", "Synthetic school", setOf(MobileRole.STUDENT)))
        ).also { mutableSession.value = it }
        override suspend fun restoreSession(): SessionUser? = null
        override suspend fun refreshProfile(): SessionUser = checkNotNull(mutableSession.value)
        override suspend fun logout(): LogoutOutcome { mutableSession.value = null; return LogoutOutcome.REMOTE_REVOCATION_CONFIRMED }
        override suspend fun logoutAll(): Boolean { mutableSession.value = null; return true }
    }
}
