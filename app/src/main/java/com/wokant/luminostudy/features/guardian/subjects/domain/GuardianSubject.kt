package com.wokant.luminostudy.features.guardian.subjects.domain

data class GuardianSubject(
    val assignmentId: String,
    val subjectId: String,
    val name: String,
    val code: String?,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

data class GuardianSubjectSchedule(
    val dayOfWeek: Int,
    val startsAt: String,
    val endsAt: String,
    val room: String?,
)

data class GuardianSubjectDetail(
    val assignmentId: String,
    val subjectId: String,
    val name: String,
    val code: String?,
    val schedule: List<GuardianSubjectSchedule>,
)

interface GuardianSubjectsRepository {
    suspend fun load(schoolId: String, studentId: String, academicYearId: String): List<GuardianSubject>
}

interface GuardianSubjectDetailRepository {
    suspend fun loadDetail(schoolId: String, studentId: String, assignmentId: String, academicYearId: String): GuardianSubjectDetail
}
