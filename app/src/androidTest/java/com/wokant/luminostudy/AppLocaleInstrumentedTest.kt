package com.wokant.luminostudy

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.app.AppLocale
import com.wokant.luminostudy.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class AppLocaleInstrumentedTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun supportedDeviceLocaleSelectsMatchingCatalogBeforeSettingsExists() {
        val englishContext = context.withLocale("en-US")
        val spanishContext = context.withLocale("es-CO")

        assertEquals("en", AppLocale.wrap(englishContext).resources.configuration.locales[0].language)
        assertEquals("Welcome back", AppLocale.wrap(englishContext).getString(R.string.welcome_back))
        assertEquals("es", AppLocale.wrap(spanishContext).resources.configuration.locales[0].language)
        assertEquals("Bienvenido de nuevo", AppLocale.wrap(spanishContext).getString(R.string.welcome_back))
    }

    @Test
    fun unsupportedDeviceLocaleFallsBackToSpanish() {
        val frenchContext = context.withLocale("fr-FR")

        assertEquals("es", AppLocale.wrap(frenchContext).resources.configuration.locales[0].language)
        assertEquals("Bienvenido de nuevo", AppLocale.wrap(frenchContext).getString(R.string.welcome_back))
    }

    private fun Context.withLocale(languageTag: String): Context {
        val configuration = Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        }
        return createConfigurationContext(configuration)
    }
}
