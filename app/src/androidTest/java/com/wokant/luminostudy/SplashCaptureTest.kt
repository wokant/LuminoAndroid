package com.wokant.luminostudy

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.ui.splash.SplashScreen
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import org.junit.Rule
import org.junit.Test

class SplashCaptureTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun captureLightSplashFromComposeUi() {
        compose.mainClock.autoAdvance = false
        compose.setContent { LuminoStudyTheme(darkTheme = false) { SplashScreen() } }
        compose.onNodeWithContentDescription("Logo de Lumino Study").assertIsDisplayed()
        saveScreenshot("mob22_splash_light.png")
    }

    @Test
    fun captureDarkSplashFromComposeUi() {
        compose.mainClock.autoAdvance = false
        compose.setContent { LuminoStudyTheme(darkTheme = true) { SplashScreen() } }
        compose.onNodeWithContentDescription("Logo de Lumino Study").assertIsDisplayed()
        saveScreenshot("mob22_splash_dark.png")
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
}
