package com.wokant.luminostudy.features.guardian.content.domain

data class GuardianTask(val id: String, val title: String, val dueAt: String?, val subjectName: String, val studentStatus: String)
data class GuardianTaskResult(val id: String, val title: String, val subjectName: String, val maxScore: String, val grade: GuardianTaskGrade?)
data class GuardianTaskGrade(val score: String, val feedback: String?)
data class GuardianNews(val id: String, val title: String, val content: String, val publishedAt: String?)
data class GuardianEvent(val id: String, val title: String, val description: String?, val startsAt: String, val endsAt: String, val location: String?)
enum class GuardianContentFeature { TASKS, NEWS, EVENTS }

sealed interface GuardianContentData {
    val studentId: String
    val academicYearId: String
    data class Tasks(override val studentId: String, override val academicYearId: String, val items: List<GuardianTask>) : GuardianContentData
    data class News(override val studentId: String, override val academicYearId: String, val items: List<GuardianNews>) : GuardianContentData
    data class Events(override val studentId: String, override val academicYearId: String, val items: List<GuardianEvent>) : GuardianContentData
}

interface GuardianContentRepository {
    suspend fun load(feature: GuardianContentFeature, schoolId: String, studentId: String, academicYearId: String): GuardianContentData
    suspend fun loadTaskResult(schoolId: String, studentId: String, academicYearId: String, taskId: String): GuardianTaskResult =
        throw UnsupportedOperationException()
}
