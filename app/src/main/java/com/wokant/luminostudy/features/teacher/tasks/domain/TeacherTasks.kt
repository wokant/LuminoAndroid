package com.wokant.luminostudy.features.teacher.tasks.domain

data class TeacherTask(
    val id: String, val title: String, val description: String?, val dueAt: String?,
    val maxScore: String, val status: String, val updatedAt: String,
    val periodName: String, val subjectName: String, val classroomName: String,
    val submissionCount: Int,
    val periodId: String = "", val scaleId: String = "", val periodClosed: Boolean = false, val teachingAssignmentId: String = "",
    val scaleMinimum: String = "", val scaleMaximum: String = "",
)

data class TeacherTaskOptions(val periods: List<Period>, val scales: List<Scale>) {
    data class Period(val id: String, val name: String, val closed: Boolean)
    data class Scale(val id: String, val name: String, val minimum: String, val maximum: String)
}
data class TeacherTaskCreate(val requestId: String, val teachingAssignmentId: String, val academicPeriodId: String,
    val gradingScaleId: String, val title: String, val description: String?, val dueAt: String?, val maxScore: String)
data class TeacherTaskUpdate(val expectedUpdatedAt: String, val title: String, val description: String,
    val dueAt: String?, val maxScore: String, val status: String?)

data class TeacherTaskSubmission(
    val id: String, val enrollmentId: String, val studentName: String, val content: String?,
    val submittedAt: String, val status: String, val grade: Grade?,
) {
    data class Grade(val score: String, val feedback: String?, val updatedAt: String)
}

data class TeacherTaskGradeWrite(val enrollmentId: String, val submissionId: String, val expectedGradeUpdatedAt: String?,
    val score: String, val feedback: String?)
data class TeacherTaskGradeReceipt(val id: String, val score: String, val feedback: String?, val updatedAt: String)

interface TeacherTasksRepository {
    suspend fun grade(schoolId: String, taskId: String, input: TeacherTaskGradeWrite): TeacherTaskGradeReceipt
    suspend fun submissions(schoolId: String, assignmentId: String, taskId: String): List<TeacherTaskSubmission>
    suspend fun options(schoolId: String, assignmentId: String): TeacherTaskOptions
    suspend fun create(schoolId: String, input: TeacherTaskCreate): TeacherTask
    suspend fun update(schoolId: String, taskId: String, input: TeacherTaskUpdate): TeacherTask
    suspend fun list(schoolId: String, assignmentId: String): List<TeacherTask>
    suspend fun detail(schoolId: String, assignmentId: String, taskId: String): TeacherTask
}
