package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextEnrollmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicYearNameDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAcademicPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAssessmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAssessmentPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeEnrollmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeItemDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeSummaryDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradesResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTaskTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherUserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class OfflineGradesSnapshotCodecTest {
    @Test
    fun allowlistOmitsAssessmentNameCommentTeacherAndClassroom() {
        val bytes = OfflineAcademicSnapshotCodec.encodeGrades(fixture(), PERIOD_ID, YEAR_ID)
        val payload = bytes.decodeToString()

        assertFalse(payload.contains("PRIVATE_COMMENT_CANARY"))
        assertFalse(payload.contains("Examen bimestral de Matemáticas"))
        assertFalse(payload.contains("PRIVATE_TEACHER_NAME"))
        assertFalse(payload.contains("Class 9A"))

        val restored = OfflineAcademicSnapshotCodec.decodeGrades(bytes, PERIOD_ID)
        assertEquals(listOf(PERIOD_ID), restored.periods.map { it.id })
        assertEquals(1, restored.items.size)
        assertEquals("4.50", restored.items.single().score)
        assertEquals("Math", restored.items.single().subjectName)
        assertEquals("", restored.items.single().assessmentName)
        assertEquals("", restored.items.single().teacherName)
        assertNull(restored.items.single().comment)
        assertEquals("4.25", restored.summaries.single().weightedAverage)
    }

    @Test
    fun assessmentNamesNeverPersistRegardlessOfContent() {
        val longLabel = "A".repeat(121)
        val cases = listOf(
            "Examen bimestral de Matemáticas",
            "student@example.invalid",
            "https://example.invalid/test",
            "+1 (555) 123-4567",
            longLabel,
        )

        cases.forEach { label ->
            val bytes = OfflineAcademicSnapshotCodec.encodeGrades(
                fixture().copy(items = listOf(fixture().items.single().copy(
                    assessment = fixture().items.single().assessment.copy(name = label),
                ))),
                PERIOD_ID,
                YEAR_ID,
            )
            val payload = bytes.decodeToString()
            assertFalse(payload.contains(label))
            assertEquals("", OfflineAcademicSnapshotCodec.decodeGrades(bytes, PERIOD_ID).items.single().assessmentName)
        }
    }

    @Test
    fun rejectsInvalidPeriodScopeAndMalformedDates() {
        assertThrows(IllegalArgumentException::class.java) {
            OfflineAcademicSnapshotCodec.encodeGrades(fixture(), "not-a-uuid", YEAR_ID)
        }
        assertThrows(Exception::class.java) {
            OfflineAcademicSnapshotCodec.encodeGrades(fixture().copy(
                periods = listOf(ApiStudentGradeAcademicPeriodDto(PERIOD_ID, "P1", "2026-02-30", "2026-06-30", false))
            ), PERIOD_ID, YEAR_ID)
        }
    }

    private fun fixture() = ApiStudentGradesResponseDto(
        enrollment = ApiStudentAcademicContextEnrollmentDto(
            id = ENROLLMENT_ID,
            academicYear = ApiStudentAcademicYearNameDto(YEAR_ID, "2026"),
            classroom = ApiStudentAcademicContextClassroomDto(CLASSROOM_ID, "Class 9A", "9"),
        ),
        academicYear = ApiStudentAcademicYearNameDto(YEAR_ID, "2026"),
        periods = listOf(ApiStudentGradeAcademicPeriodDto(PERIOD_ID, "P1", "2026-02-01", "2026-06-30", false)),
        items = listOf(ApiStudentGradeItemDto(
            id = GRADE_ID,
            score = "4.50",
            comment = "PRIVATE_COMMENT_CANARY",
            enrollment = ApiStudentGradeEnrollmentDto(
                ENROLLMENT_ID,
                ApiStudentAcademicYearNameDto(YEAR_ID, "2026"),
                ApiStudentScheduleClassroomDto(CLASSROOM_ID, "Class 9A"),
            ),
            assessment = ApiStudentGradeAssessmentDto(
                id = ASSESSMENT_ID,
                name = "Examen bimestral de Matemáticas",
                createdAt = "2026-03-15T12:00:00Z",
                weight = "20.00",
                maxScore = "5.00",
                academicPeriod = ApiStudentGradeAssessmentPeriodDto(PERIOD_ID, "P1"),
                teachingAssignment = ApiStudentTaskTeachingAssignmentDto(
                    id = ASSIGNMENT_ID,
                    subject = ApiStudentSubjectDto(SUBJECT_ID, "Math", "MATH-9"),
                    classroom = ApiStudentScheduleClassroomDto(CLASSROOM_ID, "Class 9A"),
                    teacher = ApiStudentTeacherDto(ApiStudentTeacherUserDto("PRIVATE_TEACHER_NAME", "")),
                ),
            ),
        )),
        summary = listOf(ApiStudentGradeSummaryDto(PERIOD_ID, "P1", "4.25")),
    )

    private companion object {
        const val YEAR_ID = "123e4567-e89b-42d3-a456-426614174001"
        const val PERIOD_ID = "123e4567-e89b-42d3-a456-426614174002"
        const val ENROLLMENT_ID = "123e4567-e89b-42d3-a456-426614174003"
        const val CLASSROOM_ID = "123e4567-e89b-42d3-a456-426614174004"
        const val GRADE_ID = "123e4567-e89b-42d3-a456-426614174005"
        const val ASSESSMENT_ID = "123e4567-e89b-42d3-a456-426614174006"
        const val ASSIGNMENT_ID = "123e4567-e89b-42d3-a456-426614174007"
        const val SUBJECT_ID = "123e4567-e89b-42d3-a456-426614174008"
    }
}
