package com.wokant.luminostudy.auth.domain.model

import com.wokant.luminostudy.auth.data.remote.AuthMeResponseDto
import com.wokant.luminostudy.network.ApiFailure

internal fun AuthMeResponseDto.toDomainSessionUser(): SessionUser {
    if (status != ACTIVE_STATUS || userRoles.isEmpty()) throw ApiFailure.InvalidResponse
    val roles = userRoles.map { entry ->
        when (entry.role) {
            "STUDENT" -> MobileRole.STUDENT
            "GUARDIAN" -> MobileRole.GUARDIAN
            "TEACHER" -> MobileRole.TEACHER
            else -> throw ApiFailure.InvalidResponse
        }.also { if (entry.schoolId.isNullOrBlank()) throw ApiFailure.InvalidResponse }
    }.toSet()
    val schools = memberships.map { membership ->
        if (membership.status != ACTIVE_STATUS || !membership.school.isActive ||
            membership.schoolId != membership.school.id
        ) throw ApiFailure.InvalidResponse
        SchoolMembership(membership.schoolId, membership.school.name)
    }
    val schoolIds = schools.map { it.schoolId }.toSet()
    if (schools.isEmpty() || userRoles.any { it.schoolId !in schoolIds }) {
        throw ApiFailure.InvalidResponse
    }
    return SessionUser(id, email, firstName, lastName, roles, schools)
}

private const val ACTIVE_STATUS = "ACTIVE"
