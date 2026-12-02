package com.wokant.luminostudy.auth.domain.model

import com.wokant.luminostudy.auth.data.remote.AuthMeResponseDto
import com.wokant.luminostudy.network.ApiFailure

internal fun AuthMeResponseDto.toDomainSessionUser(): SessionUser {
    if (status != ACTIVE_STATUS || id.isBlank()) throw ApiFailure.InvalidResponse

    val mobileRolesBySchool = userRoles.mapNotNull { entry ->
        val role = when (entry.role) {
            "STUDENT" -> MobileRole.STUDENT
            "GUARDIAN" -> MobileRole.GUARDIAN
            "TEACHER" -> MobileRole.TEACHER
            // Administrative and unknown roles are deliberately excluded from mobile context.
            else -> null
        }
        val schoolId = entry.schoolId?.takeIf(String::isNotBlank)
        if (role == null || schoolId == null) null else schoolId to role
    }.groupBy({ it.first }, { it.second })

    val schools = memberships.mapNotNull { membership ->
        if (membership.status != ACTIVE_STATUS || !membership.school.isActive ||
            membership.schoolId != membership.school.id
        ) return@mapNotNull null
        val roles = mobileRolesBySchool[membership.schoolId].orEmpty().toSet()
        if (roles.isEmpty()) return@mapNotNull null
        SchoolMembership(membership.schoolId, membership.school.name, roles)
    }.distinctBy(SchoolMembership::schoolId)

    return SessionUser(id, email, firstName, lastName, schools)
}

private const val ACTIVE_STATUS = "ACTIVE"
