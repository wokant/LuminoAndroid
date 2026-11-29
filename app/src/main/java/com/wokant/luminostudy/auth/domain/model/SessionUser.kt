package com.wokant.luminostudy.auth.domain.model

enum class MobileRole { STUDENT, GUARDIAN, TEACHER }

data class SchoolMembership(val schoolId: String, val schoolName: String)

data class SessionUser(
    val id: String,
    val email: String,
    val firstName: String,
    val lastName: String,
    val roles: Set<MobileRole>,
    val memberships: List<SchoolMembership>
)
