package com.wokant.luminostudy.features.guardian.schedule.domain

data class GuardianScheduleEntry(
    val id: String,
    val assignmentId: String,
    val dayOfWeek: Int,
    val startsAt: String,
    val endsAt: String,
    val room: String?,
    val subjectName: String,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

interface GuardianScheduleRepository {
    suspend fun load(schoolId: String, studentId: String, academicYearId: String): List<GuardianScheduleEntry>
}
