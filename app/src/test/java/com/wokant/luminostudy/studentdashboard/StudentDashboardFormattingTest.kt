package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFormatting
import com.wokant.luminostudy.features.student.shared.presentation.formatAttendanceCivilDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudentDashboardFormattingTest {
    private val spanish = StudentDashboardFormatting.localeFor(Locale.forLanguageTag("es-CO"))
    private val english = StudentDashboardFormatting.localeFor(Locale.forLanguageTag("en-US"))

    @Test
    fun rendersIsoWeekdayNamesInSpanishAndEnglish() {
        assertEquals("lunes", StudentDashboardFormatting.dayName(1, spanish))
        assertEquals("Monday", StudentDashboardFormatting.dayName(1, english))
        assertEquals(null, StudentDashboardFormatting.dayName(0, spanish))
    }

    @Test
    fun formatsScheduleTimesAndDatesForSupportedRegionalLocales() {
        val spanishTime = StudentDashboardFormatting.timeOrDateTime("08:05", spanish)
        val englishTime = StudentDashboardFormatting.timeOrDateTime("08:05", english)
        assertTrue(spanishTime.contains("8:05"))
        assertTrue(englishTime.contains("8:05"))
        assertNotEquals("08:05", englishTime)
        assertNotEquals(spanishTime, englishTime)

        val date = StudentDashboardFormatting.dateOrDateTime("2026-12-01", english)
        val spanishDate = StudentDashboardFormatting.dateOrDateTime("2026-12-01T09:00:00-05:00", spanish)
        val englishDate = StudentDashboardFormatting.dateOrDateTime("2026-12-01T09:00:00-05:00", english)
        assertTrue(date.contains("2026"))
        assertNotEquals("2026-12-01", date)
        assertTrue(spanishDate.contains("2026"))
        assertTrue(englishDate.contains("2026"))
        assertNotEquals(spanishDate, englishDate)
    }

    @Test
    fun formatsTimeColumnIsoValuesWithoutShowingTheEpochDate() {
        val wireValue = "1970-01-01T08:05:00.000Z"

        val englishTime = StudentDashboardFormatting.timeOrDateTime(wireValue, english)
        val spanishTime = StudentDashboardFormatting.timeOrDateTime(wireValue, spanish)

        assertTrue(englishTime.contains("8:05"))
        assertTrue(spanishTime.contains("8:05"))
        assertTrue(!englishTime.contains("1970"))
        assertTrue(!spanishTime.contains("1970"))
    }

    @Test
    fun offsetDateTimesPreserveTheInstantAndFormatInTheSelectedDeviceZone() {
        val source = "2026-12-01T09:00:00-05:00"
        val bogota = StudentDashboardFormatting.dateOrDateTime(source, english, ZoneId.of("America/Bogota"))
        val tokyo = StudentDashboardFormatting.dateOrDateTime(source, english, ZoneId.of("Asia/Tokyo"))
        val bogotaExpected = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(english).format(Instant.parse("2026-12-01T14:00:00Z").atZone(ZoneId.of("America/Bogota")))
        val tokyoExpected = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(english).format(Instant.parse("2026-12-01T14:00:00Z").atZone(ZoneId.of("Asia/Tokyo")))

        assertEquals(bogotaExpected, bogota)
        assertEquals(tokyoExpected, tokyo)
        assertNotEquals(bogota, tokyo)
    }

    @Test
    fun malformedDateValuesRemainVisibleWithoutInventingAReplacement() {
        val raw = "date-pending"
        assertEquals(raw, StudentDashboardFormatting.dateOrDateTime(raw, spanish))
    }

    @Test
    fun attendanceUtcMidnightKeepsCivilDateAndOmitsTimeInSpanishAndEnglish() {
        val wireValue = "2026-12-02T00:00:00.000Z"
        val expectedSpanish = LocalDate.of(2026, 12, 2)
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(spanish))
        val expectedEnglish = LocalDate.of(2026, 12, 2)
            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(english))

        val spanishDate = formatAttendanceCivilDate(wireValue, spanish)
        val englishDate = formatAttendanceCivilDate(wireValue, english)

        assertEquals(expectedSpanish, spanishDate)
        assertEquals(expectedEnglish, englishDate)
        assertTrue(!spanishDate.contains(":") && !englishDate.contains(":"))
        assertTrue(!spanishDate.contains("2026-12-01") && !englishDate.contains("2026-12-01"))
    }
}
