package com.wokant.luminostudy.features.student.shared.presentation

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Uses the device region and preserves offset-bearing timestamps as instants in the device time zone. */
internal object StudentDashboardFormatting {
    fun localeFor(languageLocale: Locale): Locale = when (languageLocale.language) {
        "en" -> Locale.forLanguageTag("en-US")
        "es" -> Locale.forLanguageTag("es-CO")
        else -> Locale.forLanguageTag("es-CO")
    }

    fun dayName(isoDayOfWeek: Int, locale: Locale): String? = runCatching {
        DayOfWeek.of(isoDayOfWeek).getDisplayName(TextStyle.FULL, locale)
    }.getOrNull()

    fun timeOrDateTime(value: String, locale: Locale): String = parseOrOriginal(value) { raw ->
        OffsetTime.parse(raw).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    } ?: parseOrOriginal(value) { raw ->
        LocalTime.parse(raw).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    } ?: parseOrOriginal(value) { raw ->
        OffsetDateTime.parse(raw).toLocalTime()
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    } ?: parseOrOriginal(value) { raw ->
        LocalDateTime.parse(raw).toLocalTime()
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    } ?: dateOrDateTime(value, locale)

    fun dateOrDateTime(
        value: String,
        locale: Locale,
        deviceZone: ZoneId = ZoneId.systemDefault()
    ): String =
        parseOrOriginal(value) { raw ->
            ZonedDateTime.parse(raw).withZoneSameInstant(deviceZone).format(localizedDateTime(locale))
        } ?: parseOrOriginal(value) { raw ->
            OffsetDateTime.parse(raw).atZoneSameInstant(deviceZone).format(localizedDateTime(locale))
        } ?: parseOrOriginal(value) { raw ->
            LocalDateTime.parse(raw).format(localizedDateTime(locale))
        } ?: parseOrOriginal(value) { raw ->
            LocalDate.parse(raw).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        } ?: parseOrOriginal(value) { raw ->
            LocalTime.parse(raw).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
        } ?: value

    fun attendanceCivilDate(value: String, locale: Locale): String {
        val civilDate = runCatching { LocalDate.parse(value.take(10)) }.getOrNull() ?: return value
        return civilDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }

    private fun localizedDateTime(locale: Locale) =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)

    private inline fun <T> parseOrOriginal(value: String, formatter: (String) -> T): T? =
        runCatching { formatter(value) }.getOrNull()
}

internal fun formatAttendanceCivilDate(value: String, locale: Locale): String =
    StudentDashboardFormatting.attendanceCivilDate(value, locale)
