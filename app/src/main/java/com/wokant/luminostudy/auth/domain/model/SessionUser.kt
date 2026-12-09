package com.wokant.luminostudy.auth.domain.model

enum class MobileRole { STUDENT, GUARDIAN, TEACHER }

data class SchoolMembership(
    val schoolId: String,
    val schoolName: String,
    val roles: Set<MobileRole>
)

data class MobileContext(val schoolId: String, val role: MobileRole)

data class SessionUser(
    val id: String,
    val email: String,
    val firstName: String,
    val lastName: String,
    val memberships: List<SchoolMembership>,
    /** True only for a locally restored, grant-authorized read-only session. */
    val offlineOnly: Boolean = false,
) {
    val roles: Set<MobileRole> get() = memberships.flatMapTo(linkedSetOf()) { it.roles }

    fun membership(schoolId: String): SchoolMembership? = memberships.firstOrNull { it.schoolId == schoolId }

    fun allows(context: MobileContext): Boolean = membership(context.schoolId)?.roles?.contains(context.role) == true
}
