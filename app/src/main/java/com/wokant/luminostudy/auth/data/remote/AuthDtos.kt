package com.wokant.luminostudy.auth.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class LoginRequestDto(val email: String, val password: String)

@Serializable
data class RefreshRequestDto(val refreshToken: String)

@Serializable
data class MobileLoginResponseDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: String,
    val sessionScope: String
)

@Serializable
data class RefreshResponseDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: String,
    val sessionId: String,
    val sessionScope: String
)

@Serializable
data class AuthMeResponseDto(
    val id: String,
    val email: String,
    val firstName: String,
    val lastName: String,
    val phone: String?,
    val status: String,
    val memberships: List<SessionMembershipDto>,
    val userRoles: List<SessionRoleDto>
)

@Serializable
data class SessionMembershipDto(
    val schoolId: String,
    val status: String,
    val school: SessionSchoolDto
)

@Serializable
data class SessionSchoolDto(
    val id: String,
    val name: String,
    val isActive: Boolean
)

@Serializable
data class SessionRoleDto(val role: String, val schoolId: String?)
