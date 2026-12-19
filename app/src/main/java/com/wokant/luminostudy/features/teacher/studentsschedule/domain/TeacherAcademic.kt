package com.wokant.luminostudy.features.teacher.studentsschedule.domain

data class TeacherStudent(val id: String, val firstName: String, val lastName: String)
data class TeacherScheduleEntry(val id: String, val day: Int, val startsAt: String, val endsAt: String, val room: String?, val iconKey: String? = null, val colorKey: String? = null)

interface TeacherAcademicRepository {
    suspend fun students(schoolId: String, assignmentId: String): List<TeacherStudent>
    suspend fun schedule(schoolId: String, assignmentId: String, yearId: String): List<TeacherScheduleEntry>
}
