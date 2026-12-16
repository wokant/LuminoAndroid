package com.wokant.luminostudy.features.student.tasks.domain

data class StudentTaskYear(val id: String, val name: String, val isCurrent: Boolean)
data class StudentTaskSummary(val id: String, val title: String, val dueAt: String?, val subjectName: String, val status: String)

interface StudentTasksRepository {
    suspend fun years(schoolId: String): List<StudentTaskYear>
    suspend fun list(schoolId: String, yearId: String): List<StudentTaskSummary>
}
