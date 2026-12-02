package com.wokant.luminostudy

import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.ui.splash.SplashScreen
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class SplashCaptureTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun captureLightSplashFromComposeUi() {
        compose.mainClock.autoAdvance = false
        setSpanishContent { LuminoStudyTheme(darkTheme = false) { SplashScreen() } }
        compose.onNodeWithContentDescription("Logo de Lumino Study").assertIsDisplayed()
        saveScreenshot("mob22_splash_light.png")
    }

    @Test
    fun captureDarkSplashFromComposeUi() {
        compose.mainClock.autoAdvance = false
        setSpanishContent { LuminoStudyTheme(darkTheme = true) { SplashScreen() } }
        compose.onNodeWithContentDescription("Logo de Lumino Study").assertIsDisplayed()
        saveScreenshot("mob22_splash_dark.png")
    }

    @Test
    fun capturesSplashInSpanishAndEnglishWithoutLanguageSelector() {
        val spanish = withLocale("es")
        val english = withLocale("en-US")
        var language by mutableStateOf("es")
        compose.setContent {
            val localizedContext = if (language == "es") spanish else english
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration
            ) {
                LuminoStudyTheme(darkTheme = false) { SplashScreen() }
            }
        }
        for (languageCode in listOf("es", "en")) {
            language = languageCode
            compose.waitForIdle()
            compose.onNodeWithContentDescription(
                if (languageCode == "es") "Cargando Lumino Study" else "Loading Lumino Study"
            ).assertIsDisplayed()
            compose.onAllNodesWithText("Idioma").assertCountEquals(0)
            compose.onAllNodesWithText("Language").assertCountEquals(0)
            saveI18nScreenshot("android-splash-$languageCode.png")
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
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LuminoStudy")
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
}
