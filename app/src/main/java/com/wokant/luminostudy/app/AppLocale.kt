package com.wokant.luminostudy.app

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Applies the app's supported language without changing the device language. */
object AppLocale {
    const val SPANISH = "es"
    const val ENGLISH = "en"

    private const val PREFERENCES = "lumino_language_preferences"
    private const val LANGUAGE_KEY = "selected_language"

    fun wrap(context: Context): Context {
        val configuration = Configuration(context.resources.configuration)
        val systemLanguage = configuration.locales[0]?.toLanguageTag()
        // Until a Settings screen exists, the device locale is the only active preference.
        val language = resolveSystemLanguage(systemLanguage)
        configuration.setLocale(Locale.forLanguageTag(language))
        return context.createConfigurationContext(configuration)
    }

    fun select(context: Context, language: String) {
        require(language == SPANISH || language == ENGLISH)
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(LANGUAGE_KEY, language)
            .apply()
    }

    fun resolveSystemLanguage(system: String?): String = when {
        system?.baseLanguage() == SPANISH -> SPANISH
        system?.baseLanguage() == ENGLISH -> ENGLISH
        else -> SPANISH
    }

    private fun String.baseLanguage(): String = substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
}
