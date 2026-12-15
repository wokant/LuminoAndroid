package com.wokant.luminostudy.features.teacher.grades.domain

data class TeacherGradebook(val assignmentId: String, val periods: List<Period>, val assessments: List<Assessment>, val students: List<Student>) {
    data class Period(val id: String, val name: String, val isClosed: Boolean)
    data class Assessment(val id: String, val name: String, val academicPeriodId: String, val maxScore: String, val minimum: String, val maximum: String)
    data class Student(val enrollmentId: String, val firstName: String, val lastName: String, val grades: List<Grade>)
    data class Grade(val assessmentId: String, val score: String, val comment: String?, val updatedAt: String)
}

data class TeacherGradeWrite(
    val assessmentId: String, val enrollmentId: String, val score: String,
    val comment: String?, val reason: String?, val expectedUpdatedAt: String?,
)
data class TeacherGradeReceipt(val assessmentId: String, val enrollmentId: String, val score: String, val updatedAt: String)

interface TeacherGradesRepository {
    suspend fun load(schoolId: String, assignmentId: String): TeacherGradebook
    suspend fun save(schoolId: String, write: TeacherGradeWrite): TeacherGradeReceipt
}
