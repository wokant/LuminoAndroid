package com.wokant.luminostudy.features.teacher.contextselection.domain

data class TeacherReference(val id: String, val name: String, val iconKey: String? = null, val colorKey: String? = null)

data class TeacherAssignment(
    val id: String,
    val academicYear: TeacherReference,
    val classroom: TeacherReference,
    val subject: TeacherReference,
)

interface TeacherContextRepository {
    suspend fun load(schoolId: String): List<TeacherAssignment>
}
