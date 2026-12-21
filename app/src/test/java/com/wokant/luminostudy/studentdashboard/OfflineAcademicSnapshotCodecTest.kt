package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicYearNameDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherUserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineAcademicSnapshotCodecTest {
    @Test
    fun subjectsSnapshotContainsOnlyApprovedProjectionAndOmitsTeacher() {
        val encoded = OfflineAcademicSnapshotCodec.encodeSubjects(listOf(subject())).decodeToString()
        assertTrue(encoded.contains("Synthetic Mathematics"))
        assertTrue(encoded.contains("Synthetic Classroom"))
        assertFalse(encoded.contains("Synthetic Private Teacher"))
        val restored = OfflineAcademicSnapshotCodec.decodeSubjects(encoded.toByteArray())
        assertEquals("Synthetic Mathematics", restored.single().name)
        assertEquals("Synthetic Classroom", restored.single().classroom)
        assertEquals("", restored.single().teacherName)
    }

    @Test
    fun scheduleSnapshotKeepsCivilTimeAndApprovedRoomButOmitsClassroomAndTeacher() {
        val encoded = OfflineAcademicSnapshotCodec.encodeSchedule(listOf(schedule())).decodeToString()
        assertTrue(encoded.contains("08:00:00"))
        assertTrue(encoded.contains("Synthetic Private Room"))
        assertFalse(encoded.contains("Synthetic Private Teacher"))
        assertFalse(encoded.contains("Synthetic Classroom"))
        val restored = OfflineAcademicSnapshotCodec.decodeSchedule(encoded.toByteArray()).single()
        assertEquals("08:00:00", restored.startsAt)
        assertEquals("09:00:00", restored.endsAt)
        assertEquals("", restored.classroom)
        assertEquals("", restored.teacherName)
        assertEquals("Synthetic Private Room", restored.room)
    }

    @Test
    fun subjectAndScheduleSnapshotsRoundTripSupportedVisualKeysAndDiscardUnknownKeys() {
        val visualKeys = listOf(
            "monitor" to "yellow",
            "monitor" to "indigo",
            "leaf" to "green",
            "unknown-icon" to "unknown-color",
            null to null,
        )
        visualKeys.forEach { (iconKey, colorKey) ->
            val subject = subject().copy(iconKey = iconKey, colorKey = colorKey)
            val subjectPayload = OfflineAcademicSnapshotCodec.encodeSubjects(listOf(subject))
            val restoredSubject = OfflineAcademicSnapshotCodec.decodeSubjects(subjectPayload).single()
            val schedule = schedule()
            val scheduleWithVisual = schedule.copy(teachingAssignment = schedule.teachingAssignment.copy(
                subject = schedule.teachingAssignment.subject.copy(iconKey = iconKey, colorKey = colorKey),
            ))
            val schedulePayload = OfflineAcademicSnapshotCodec.encodeSchedule(listOf(scheduleWithVisual))
            val restoredSchedule = OfflineAcademicSnapshotCodec.decodeSchedule(schedulePayload).single()
            val expectedIcon = iconKey?.takeUnless { it == "unknown-icon" }
            val expectedColor = colorKey?.takeUnless { it == "unknown-color" }
            assertEquals(expectedIcon, restoredSubject.iconKey)
            assertEquals(expectedColor, restoredSubject.colorKey)
            assertEquals(expectedIcon, restoredSchedule.iconKey)
            assertEquals(expectedColor, restoredSchedule.colorKey)
            assertFalse(subjectPayload.decodeToString().contains("unknown-"))
            assertFalse(schedulePayload.decodeToString().contains("unknown-"))
        }
    }

    @Test
    fun scheduleWireTimeRejectsTimezoneAndNonCanonicalForms() {
        listOf(
            "1970-01-01T08:00:00Z",
            "1970-01-01T08:00:00.000+00:00",
            "1970-01-01T08:00:00.00Z",
            "1970-01-01T08:00:00.001Z",
            "08:00:00",
            "1970-01-01T24:00:00.000Z",
        ).forEach { wire ->
            assertThrows(IllegalArgumentException::class.java) {
                OfflineAcademicSnapshotCodec.encodeSchedule(listOf(schedule(startsAt = wire)))
            }
        }
    }

    @Test
    fun scheduleRejectsNonIntegralOrOutOfRangeWeekday() {
        listOf(0.0, 8.0, 1.5).forEach { day ->
            assertThrows(IllegalArgumentException::class.java) {
                OfflineAcademicSnapshotCodec.encodeSchedule(listOf(schedule(day = day)))
            }
        }
    }

    @Test
    fun boundedTextRejectsOverLimitNonNfcAndBidiControls() {
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeSubjects(listOf(subject(name = "x".repeat(121))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeSubjects(listOf(subject(name = "e\u0301")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeSubjects(listOf(subject(name = "Safe\u202eName")))
        }
    }

    private fun subject(name: String = "Synthetic Mathematics") = ApiStudentSubjectResponseDto(
        id = "123e4567-e89b-42d3-a456-426614174001",
        name = name,
        code = "MAT-9",
        assignmentId = "123e4567-e89b-42d3-a456-426614174002",
        classroom = ApiStudentSubjectClassroomDto(
            id = "123e4567-e89b-42d3-a456-426614174003",
            name = "Synthetic Classroom",
            gradeLevel = "9",
        ),
        classroomId = "123e4567-e89b-42d3-a456-426614174003",
        teacher = ApiStudentTeacherUserDto("Synthetic", "Private Teacher"),
        academicYear = ApiStudentAcademicYearNameDto(
            "123e4567-e89b-42d3-a456-426614174004",
            "2026",
        ),
    )

    private fun schedule(
        startsAt: String = "1970-01-01T08:00:00.000Z",
        endsAt: String = "1970-01-01T09:00:00.000Z",
        day: Double = 1.0,
    ) = ApiStudentScheduleDto(
        id = "123e4567-e89b-42d3-a456-426614174005",
        dayOfWeek = day,
        startsAt = startsAt,
        endsAt = endsAt,
        room = "Synthetic Private Room",
        classroom = ApiStudentScheduleClassroomDto("123e4567-e89b-42d3-a456-426614174003", "Synthetic Classroom"),
        teachingAssignment = ApiStudentScheduleTeachingAssignmentDto(
            id = "123e4567-e89b-42d3-a456-426614174006",
            subject = ApiStudentScheduleSubjectDto(
                id = "123e4567-e89b-42d3-a456-426614174007",
                name = "Synthetic Mathematics",
            ),
            teacher = com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherDto(
                ApiStudentTeacherUserDto("Synthetic", "Private Teacher"),
            ),
        ),
    )
}
