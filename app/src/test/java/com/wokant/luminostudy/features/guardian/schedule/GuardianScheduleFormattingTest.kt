package com.wokant.luminostudy.features.guardian.schedule

import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFormatting
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class GuardianScheduleFormattingTest {
    @Test
    fun backendIsoTimeRendersLocalizedClockTimeAndLegacyClockValuesKeepTheirFormat() {
        val wireValue = "1970-01-01T08:00:00.000Z"
        val english = StudentDashboardFormatting.localeFor(Locale.forLanguageTag("en-US"))
        val spanish = StudentDashboardFormatting.localeFor(Locale.forLanguageTag("es-CO"))

        val expectedEnglish = LocalTime.of(8, 0)
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(english))
        val expectedSpanish = LocalTime.of(8, 0)
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(spanish))

        val renderedEnglish = StudentDashboardFormatting.timeOrDateTime(wireValue, english)
        val renderedSpanish = StudentDashboardFormatting.timeOrDateTime(wireValue, spanish)

        assertEquals(expectedEnglish, renderedEnglish)
        assertEquals(expectedSpanish, renderedSpanish)
        assertFalse(renderedEnglish.contains("1970"))
        assertFalse(renderedSpanish.contains("1970"))
        assertEquals(expectedEnglish, StudentDashboardFormatting.timeOrDateTime("08:00", english))
        assertEquals(expectedSpanish, StudentDashboardFormatting.timeOrDateTime("08:00", spanish))
    }
}
