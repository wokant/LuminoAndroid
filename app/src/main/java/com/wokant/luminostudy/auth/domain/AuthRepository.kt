package com.wokant.luminostudy.auth.domain

import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val session: StateFlow<SessionUser?>
    suspend fun login(email: String, password: String): SessionUser
    suspend fun restoreSession(): SessionUser?
    suspend fun refreshProfile(): SessionUser
    suspend fun logout(): LogoutOutcome
    suspend fun logoutAll(): Boolean
}
