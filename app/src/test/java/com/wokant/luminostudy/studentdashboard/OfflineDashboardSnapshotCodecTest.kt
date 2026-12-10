package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.studentdashboard.data.OfflineDashboardSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentDashboardResponseDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineDashboardSnapshotCodecTest {
    @Test
    fun snapshotIsPartialAndOmitsProfileTitlesDescriptionsLocationsAndSchedule() {
        val response = Json.decodeFromString<ApiStudentDashboardResponseDto>(dashboardFixture)
        val bytes = OfflineDashboardSnapshotCodec.encode(response, YEAR_ID)
        val payload = bytes.decodeToString()

        listOf(
            "PRIVATE_STUDENT_CANARY", "PRIVATE_SCHOOL_CANARY", "PRIVATE_SUBJECT_CANARY",
            "PRIVATE_SCHEDULE_CANARY", "PRIVATE_TASK_TITLE_CANARY", "PRIVATE_TASK_DESCRIPTION_CANARY",
            "PRIVATE_EVENT_TITLE_CANARY", "PRIVATE_EVENT_DESCRIPTION_CANARY", "PRIVATE_LOCATION_CANARY",
        ).forEach { assertFalse("Snapshot must omit $it", payload.contains(it)) }
        assertTrue(payload.contains("PUBLISHED"))
        assertTrue(payload.contains("2026-03-03T09:00:00Z"))

        val restored = OfflineDashboardSnapshotCodec.decode(bytes)
        assertTrue(restored.isPartialOfflineSnapshot)
        assertEquals("", restored.studentName)
        assertEquals(1, restored.enrollments.size)
        assertEquals("2026", restored.enrollments.single().academicYear)
        assertTrue(restored.subjects.isEmpty())
        assertTrue(restored.schedule.isEmpty())
        assertEquals("", restored.tasks.single().title)
        assertEquals("", restored.events.single().title)
        assertTrue(restored.grades.isEmpty())
        assertEquals("4.25", restored.gradeSummaries.single().weightedAverage)
    }

    @Test
    fun selectedAcademicYearFiltersEnrollmentAndRejectsInvalidSelection() {
        val response = Json.decodeFromString<ApiStudentDashboardResponseDto>(dashboardFixture)
        val bytes = OfflineDashboardSnapshotCodec.encode(response, OTHER_YEAR_ID)
        assertTrue(OfflineDashboardSnapshotCodec.decode(bytes).enrollments.isEmpty())

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            OfflineDashboardSnapshotCodec.encode(response, "not-a-uuid")
        }
    }

    @Test
    fun acceptsOffsetTimestampsAndRejectsReversedEvents() {
        val offsetFixture = dashboardFixture
            .replace("2026-03-03T09:00:00Z", "2026-03-03T10:00:00+01:00")
            .replace("2026-03-03T10:00:00Z", "2026-03-03T11:00:00+01:00")
        val response = Json.decodeFromString<ApiStudentDashboardResponseDto>(offsetFixture)
        assertTrue(OfflineDashboardSnapshotCodec.decode(OfflineDashboardSnapshotCodec.encode(response, YEAR_ID)).events.isNotEmpty())

        val reversed = dashboardFixture.replace(
            "2026-03-03T10:00:00Z",
            "2026-03-03T08:00:00Z",
        )
        val reversedResponse = Json.decodeFromString<ApiStudentDashboardResponseDto>(reversed)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            OfflineDashboardSnapshotCodec.encode(reversedResponse, YEAR_ID)
        }
    }

    private companion object {
        const val YEAR_ID = "123e4567-e89b-42d3-a456-426614174001"
        const val OTHER_YEAR_ID = "123e4567-e89b-42d3-a456-426614174009"
        val dashboardFixture = """{
          "student":{"firstName":"PRIVATE_STUDENT_CANARY","lastName":"","isActive":true,"school":{"name":"PRIVATE_SCHOOL_CANARY"}},
          "enrollments":[{"id":"123e4567-e89b-42d3-a456-426614174002","academicYear":{"id":"$YEAR_ID","name":"2026","startsOn":"2026-01-01","endsOn":"2026-12-31","isCurrent":true},"classroom":{"id":"123e4567-e89b-42d3-a456-426614174003","name":"Synthetic 9A","gradeLevel":"9","teachingAssignments":[]}}],
          "subjects":[{"id":"123e4567-e89b-42d3-a456-426614174004","name":"PRIVATE_SUBJECT_CANARY","code":"MAT","assignmentId":"123e4567-e89b-42d3-a456-426614174005","classroom":{"id":"123e4567-e89b-42d3-a456-426614174003","name":"Synthetic 9A","gradeLevel":"9","teachingAssignments":[]},"classroomId":"123e4567-e89b-42d3-a456-426614174003","teacher":{"firstName":"Private","lastName":"Teacher"},"academicYear":{"id":"$YEAR_ID","name":"2026","startsOn":"2026-01-01","endsOn":"2026-12-31","isCurrent":true}}],
          "schedule":[{"id":"123e4567-e89b-42d3-a456-426614174006","dayOfWeek":1,"startsAt":"1970-01-01T08:00:00.000Z","endsAt":"1970-01-01T09:00:00.000Z","room":"PRIVATE_SCHEDULE_CANARY","classroom":{"id":"123e4567-e89b-42d3-a456-426614174003","name":"Synthetic 9A"},"teachingAssignment":{"id":"123e4567-e89b-42d3-a456-426614174005","subject":{"id":"123e4567-e89b-42d3-a456-426614174004","name":"Private"},"teacher":{"user":{"firstName":"Private","lastName":"Teacher"}}}}],
          "tasks":[{"id":"123e4567-e89b-42d3-a456-426614174007","title":"PRIVATE_TASK_TITLE_CANARY","description":"PRIVATE_TASK_DESCRIPTION_CANARY","createdAt":"2026-03-01T08:00:00Z","dueAt":"2026-03-03T09:00:00Z","maxScore":"5","status":"PUBLISHED","studentStatus":"PENDING","academicPeriod":{"id":"123e4567-e89b-42d3-a456-426614174008","name":"Synthetic P1","isClosed":false},"teachingAssignment":{"id":"123e4567-e89b-42d3-a456-426614174005","subject":{"id":"123e4567-e89b-42d3-a456-426614174004","name":"Private","code":"MAT"},"classroom":{"id":"123e4567-e89b-42d3-a456-426614174003","name":"Synthetic 9A"},"teacher":{"user":{"firstName":"Private","lastName":"Teacher"}}},"submission":null}],
          "events":[{"id":"123e4567-e89b-42d3-a456-426614174010","title":"PRIVATE_EVENT_TITLE_CANARY","description":"PRIVATE_EVENT_DESCRIPTION_CANARY","startsAt":"2026-03-03T09:00:00Z","endsAt":"2026-03-03T10:00:00Z","location":"PRIVATE_LOCATION_CANARY","audiences":[]}],
          "grades":[],"summary":[{"periodId":"123e4567-e89b-42d3-a456-426614174008","period":"Synthetic P1","weightedAverage":"4.25"}]
        }"""
    }
}
