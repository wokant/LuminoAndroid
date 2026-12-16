package com.wokant.luminostudy.features.teacher.tasks.domain

data class TeacherTask(
    val id: String, val title: String, val description: String?, val dueAt: String?,
    val maxScore: String, val status: String, val updatedAt: String,
    val periodName: String, val subjectName: String, val classroomName: String,
    val submissionCount: Int,
)

interface TeacherTasksRepository {
    suspend fun list(schoolId: String, assignmentId: String): List<TeacherTask>
    suspend fun detail(schoolId: String, assignmentId: String, taskId: String): TeacherTask
}
