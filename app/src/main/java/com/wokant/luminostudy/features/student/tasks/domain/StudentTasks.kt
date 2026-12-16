package com.wokant.luminostudy.features.student.tasks.domain

data class StudentTaskYear(val id: String, val name: String, val isCurrent: Boolean)
data class StudentTaskSummary(val id: String, val title: String, val dueAt: String?, val subjectName: String, val status: String)

data class StudentTaskDetail(val id: String, val title: String, val description: String?, val dueAt: String?,
    val subjectName: String, val status: String, val periodClosed: Boolean)

data class StudentTaskSubmissionReceipt(val id: String, val status: String)

data class StudentTaskResult(val id: String, val status: String, val submission: Submission?) {
    data class Submission(val content: String?, val submittedAt: String, val grade: Grade?)
    data class Grade(val score: String, val feedback: String?)
}

interface StudentTasksRepository {
    suspend fun result(schoolId: String, yearId: String, taskId: String): StudentTaskResult = throw UnsupportedOperationException()
    suspend fun submit(schoolId: String, yearId: String, taskId: String, content: String): StudentTaskSubmissionReceipt =
        throw UnsupportedOperationException()
    suspend fun detail(schoolId: String, yearId: String, taskId: String): StudentTaskDetail = throw UnsupportedOperationException()
    suspend fun years(schoolId: String): List<StudentTaskYear>
    suspend fun list(schoolId: String, yearId: String): List<StudentTaskSummary>
}
