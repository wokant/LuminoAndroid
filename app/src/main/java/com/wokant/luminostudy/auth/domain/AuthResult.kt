package com.wokant.luminostudy.auth.domain

sealed interface AuthResult {
    data class Accepted(val role: AuthRole) : AuthResult
    data object Rejected : AuthResult
}
