package com.wokant.luminostudy.features.guardian.dashboard.domain

data class GuardianMobileDashboard(
    val student: GuardianDashboardStudent,
    val enrollment: GuardianDashboardEnrollment?,
    val summary: List<GuardianDashboardPeriodSummary>,
    val subjects: List<GuardianDashboardSubject> = emptyList(),
    val news: List<GuardianDashboardNews> = emptyList(),
)

data class GuardianDashboardStudent(
    val studentId: String,
    val firstName: String,
    val lastName: String,
) {
    val displayName: String get() = "$firstName $lastName"
}

data class GuardianDashboardEnrollment(
    val academicYear: GuardianDashboardAcademicYear,
    val classroom: GuardianDashboardClassroom,
)

data class GuardianDashboardAcademicYear(
    val id: String,
    val name: String,
    val isCurrent: Boolean,
)

data class GuardianDashboardClassroom(
    val name: String,
    val gradeLevel: String?,
)

data class GuardianDashboardPeriodSummary(
    val periodId: String,
    val period: String,
    val weightedAverage: String,
)

interface GuardianDashboardRepository {
    suspend fun load(schoolId: String, studentId: String): GuardianMobileDashboard
}

data class GuardianDashboardSubject(val assignmentId: String, val name: String)
data class GuardianDashboardNews(val id: String, val title: String, val content: String)
