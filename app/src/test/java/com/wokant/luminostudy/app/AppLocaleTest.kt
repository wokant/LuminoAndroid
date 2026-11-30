package com.wokant.luminostudy.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLocaleTest {
    @Test
    fun explicitPreferenceTakesPriorityOverSystemLanguage() {
        assertEquals(AppLocale.SPANISH, AppLocale.resolveLanguage("es", "en-US"))
        assertEquals(AppLocale.ENGLISH, AppLocale.resolveLanguage("en", "es-CO"))
    }

    @Test
    fun supportedSystemLanguageIsUsedWhenNoPreferenceExists() {
        assertEquals(AppLocale.ENGLISH, AppLocale.resolveLanguage(null, "en-US"))
        assertEquals(AppLocale.SPANISH, AppLocale.resolveLanguage(null, "es-CO"))
    }

    @Test
    fun unsupportedSystemLanguageFallsBackToSpanish() {
        assertEquals(AppLocale.SPANISH, AppLocale.resolveLanguage(null, "fr-FR"))
        assertEquals(AppLocale.SPANISH, AppLocale.resolveLanguage("fr", "fr-FR"))
    }
}
