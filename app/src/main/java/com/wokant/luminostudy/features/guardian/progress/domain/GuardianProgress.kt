package com.wokant.luminostudy.features.guardian.progress.domain

data class GuardianPeriod(val id: String, val name: String)
data class GuardianGrade(val id: String, val subjectName: String, val score: String?, val maxScore: String?, val weight: String?, val periodId: String)
data class GuardianGradeSummary(val periodId: String, val period: String, val weightedAverage: String)
data class GuardianAttendanceItem(val id: String, val date: String, val status: String, val subjectName: String?)
data class GuardianAttendanceSummary(val status: String, val count: Int)
data class GuardianTaskProgress(val total: Int, val pending: Int, val overdue: Int)

enum class GuardianProgressFeature { GRADES, ATTENDANCE, PROGRESS }

sealed interface GuardianProgressData {
    val studentId: String
    val academicYearId: String

    data class Grades(override val studentId: String, override val academicYearId: String,
        val periods: List<GuardianPeriod>, val items: List<GuardianGrade>, val summary: List<GuardianGradeSummary>) : GuardianProgressData
    data class Attendance(override val studentId: String, override val academicYearId: String,
        val periods: List<GuardianPeriod>, val items: List<GuardianAttendanceItem>, val summary: List<GuardianAttendanceSummary>) : GuardianProgressData
    data class Progress(override val studentId: String, override val academicYearId: String,
        val grades: List<GuardianGradeSummary>, val attendance: List<GuardianAttendanceSummary>, val tasks: GuardianTaskProgress) : GuardianProgressData
}

interface GuardianProgressRepository {
    suspend fun load(feature: GuardianProgressFeature, schoolId: String, studentId: String,
        academicYearId: String, periodId: String?): GuardianProgressData
}
