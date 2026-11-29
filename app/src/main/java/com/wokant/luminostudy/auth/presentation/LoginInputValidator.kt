package com.wokant.luminostudy.auth.presentation

internal enum class LoginInputError { INVALID_EMAIL, PASSWORD_TOO_SHORT }

internal object LoginInputValidator {
    private const val MINIMUM_PASSWORD_LENGTH = 12
    private val emailPattern = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    fun validate(email: String, password: String): LoginInputError? = when {
        !emailPattern.matches(email.trim()) -> LoginInputError.INVALID_EMAIL
        password.length < MINIMUM_PASSWORD_LENGTH -> LoginInputError.PASSWORD_TOO_SHORT
        else -> null
    }
}
