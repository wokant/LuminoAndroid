package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextEnrollmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicYearNameDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceItemDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceSummaryDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAcademicPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherUserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineAttendanceSnapshotCodecTest {
    @Test
    fun allowlistKeepsApprovedAttendanceFieldsAndDropsNotesAndTeacherIdentity() {
        val bytes = OfflineAcademicSnapshotCodec.encodeAttendance(fixture(), PERIOD_ID, YEAR_ID)
        val payload = bytes.decodeToString()

        assertFalse(payload.contains("PRIVATE_NOTE_CANARY"))
        assertFalse(payload.contains("PRIVATE_TEACHER_CANARY"))

        val restored = OfflineAcademicSnapshotCodec.decodeAttendance(bytes, PERIOD_ID)
        assertEquals(listOf(PERIOD_ID), restored.periods.map { it.id })
        assertEquals("2026-03-02", restored.items.single().attendanceDate)
        assertEquals("ABSENT", restored.items.single().status)
        assertEquals("Mathematics", restored.items.single().subjectName)
        assertNull(restored.items.single().note)
        assertEquals("", restored.items.single().teacherName)
        assertEquals(100.0, restored.summary.total, 0.0)
        assertEquals(98.0, restored.summary.attendancePercentage!!, 0.0)
    }

    @Test
    fun rejectsMismatchedPeriodYearInvalidStatusAndInvalidCivilDate() {
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeAttendance(fixture(), OTHER_PERIOD_ID, YEAR_ID)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeAttendance(fixture(), PERIOD_ID, OTHER_YEAR_ID)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeAttendance(fixture().copy(
                items = listOf(fixture().items.single().copy(status = "UNAPPROVED_STATUS")),
            ), PERIOD_ID, YEAR_ID)
        }
        assertThrows(Exception::class.java) {
            OfflineAcademicSnapshotCodec.encodeAttendance(fixture().copy(
                items = listOf(fixture().items.single().copy(attendanceDate = "2026-02-30T08:00:00Z")),
            ), PERIOD_ID, YEAR_ID)
        }
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeAttendance(fixture().copy(
                items = listOf(fixture().items.single().copy(attendanceDate = "2026-07-01T08:00:00Z")),
            ), PERIOD_ID, YEAR_ID)
        }
    }

    @Test
    fun rejectsAmbiguousPeriodWhenGrantDoesNotNarrowTheSnapshot() {
        val multiplePeriods = fixture().copy(
            periods = listOf(
                ApiStudentGradeAcademicPeriodDto(PERIOD_ID, "P1", "2026-01-01", "2026-03-31", false),
                ApiStudentGradeAcademicPeriodDto(OTHER_PERIOD_ID, "P2", "2026-04-01", "2026-06-30", false),
            ),
        )
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeAttendance(multiplePeriods, null, YEAR_ID)
        }
    }

    @Test
    fun acceptsOnlyCivilDateOrUtcMidnightTimestamp() {
        listOf("2026-03-02", "2026-03-02T00:00:00Z", "2026-03-02T00:00:00+00:00").forEach { value ->
            val encoded = OfflineAcademicSnapshotCodec.encodeAttendance(
                fixture().copy(items = listOf(fixture().items.single().copy(attendanceDate = value))),
                PERIOD_ID,
                YEAR_ID,
            )
            assertEquals("2026-03-02", OfflineAcademicSnapshotCodec.decodeAttendance(encoded, PERIOD_ID).items.single().attendanceDate)
        }
        listOf(
            "2026-03-02T08:00:00Z",
            "2026-03-02T00:00:00-05:00",
            "2026-03-02T00:00:00.001Z",
        ).forEach { value ->
            assertThrows(Exception::class.java) {
                OfflineAcademicSnapshotCodec.encodeAttendance(
                    fixture().copy(items = listOf(fixture().items.single().copy(attendanceDate = value))),
                    PERIOD_ID,
                    YEAR_ID,
                )
            }
        }
    }

    private fun fixture() = ApiStudentAttendanceResponseDto(
        enrollment = ApiStudentAcademicContextEnrollmentDto(
            id = ENROLLMENT_ID,
            academicYear = ApiStudentAcademicYearNameDto(YEAR_ID, "2026"),
            classroom = ApiStudentAcademicContextClassroomDto(CLASSROOM_ID, "Synthetic Classroom", "9"),
        ),
        academicYear = ApiStudentAcademicYearNameDto(YEAR_ID, "2026"),
        periods = listOf(ApiStudentGradeAcademicPeriodDto(PERIOD_ID, "P1", "2026-01-01", "2026-06-30", false)),
        items = listOf(ApiStudentAttendanceItemDto(
            id = ATTENDANCE_ID,
            attendanceDate = "2026-03-02T00:00:00Z",
            status = "ABSENT",
            note = "PRIVATE_NOTE_CANARY",
            teachingAssignment = ApiStudentAttendanceTeachingAssignmentDto(
                id = ASSIGNMENT_ID,
                subject = ApiStudentSubjectDto(SUBJECT_ID, "Mathematics", "MATH-9"),
                teacher = ApiStudentTeacherDto(ApiStudentTeacherUserDto("PRIVATE_TEACHER_CANARY", "")),
            ),
        )),
        summary = ApiStudentAttendanceSummaryDto(100.0, 94.0, 3.0, 2.0, 1.0, 98.0),
    )

    private companion object {
        const val YEAR_ID = "123e4567-e89b-42d3-a456-426614174001"
        const val OTHER_YEAR_ID = "123e4567-e89b-42d3-a456-426614174009"
        const val PERIOD_ID = "123e4567-e89b-42d3-a456-426614174002"
        const val OTHER_PERIOD_ID = "123e4567-e89b-42d3-a456-426614174010"
        const val ENROLLMENT_ID = "123e4567-e89b-42d3-a456-426614174003"
        const val CLASSROOM_ID = "123e4567-e89b-42d3-a456-426614174004"
        const val ATTENDANCE_ID = "123e4567-e89b-42d3-a456-426614174005"
        const val ASSIGNMENT_ID = "123e4567-e89b-42d3-a456-426614174006"
        const val SUBJECT_ID = "123e4567-e89b-42d3-a456-426614174007"
    }
}
