package com.wokant.luminostudy.auth.domain

interface AuthRepository {
    fun authenticate(email: String, password: String): AuthResult
}
