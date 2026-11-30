package com.wokant.luminostudy.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLocaleTest {
    @Test
    fun supportedSystemLanguageIsUsedWhenNoPreferenceExists() {
        assertEquals(AppLocale.ENGLISH, AppLocale.resolveSystemLanguage("en-US"))
        assertEquals(AppLocale.SPANISH, AppLocale.resolveSystemLanguage("es-CO"))
    }

    @Test
    fun unsupportedSystemLanguageFallsBackToSpanish() {
        assertEquals(AppLocale.SPANISH, AppLocale.resolveSystemLanguage("fr-FR"))
        assertEquals(AppLocale.SPANISH, AppLocale.resolveSystemLanguage(null))
    }
}
