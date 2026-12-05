package com.wokant.luminostudy

import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.data.remote.AuthApi
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** DevDebug-only access for live instrumentation to seed a Backend-issued synthetic session. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface GradesLiveSessionEntryPoint {
    fun sessionTokenManager(): SessionTokenManager
    fun authRepository(): AuthRepository
    fun authApi(): AuthApi
}
