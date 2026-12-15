package com.wokant.luminostudy.features.teacher.attendance.domain

enum class TeacherAttendanceStatus { PRESENT, ABSENT, LATE, JUSTIFIED }

data class TeacherAttendanceBook(val assignmentId: String, val date: String, val writable: Boolean, val students: List<Student>) {
    data class Student(val enrollmentId: String, val firstName: String, val lastName: String, val record: Record?)
    data class Record(val status: TeacherAttendanceStatus, val note: String?, val updatedAt: String)
}
data class TeacherAttendanceWrite(val teachingAssignmentId: String, val date: String, val records: List<Record>) {
    data class Record(val enrollmentId: String, val status: TeacherAttendanceStatus, val note: String?, val expectedUpdatedAt: String?)
}
data class TeacherAttendanceReceipt(val enrollmentId: String, val status: TeacherAttendanceStatus, val note: String?, val updatedAt: String)

interface TeacherAttendanceRepository {
    suspend fun load(schoolId: String, assignmentId: String, date: String): TeacherAttendanceBook
    suspend fun save(schoolId: String, write: TeacherAttendanceWrite): List<TeacherAttendanceReceipt>
}
