package com.wokant.luminostudy.auth.domain

class DemoSignIn(private val repository: AuthRepository) {
    operator fun invoke(email: String, password: String): AuthResult =
        repository.authenticate(email.trim(), password)
}
