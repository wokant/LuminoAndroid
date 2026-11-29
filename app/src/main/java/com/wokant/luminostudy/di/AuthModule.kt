package com.wokant.luminostudy.di

import com.wokant.luminostudy.auth.data.repository.AuthRepositoryImpl
import com.wokant.luminostudy.auth.data.security.EncryptedRefreshTokenStore
import com.wokant.luminostudy.auth.data.security.RefreshTokenStore
import com.wokant.luminostudy.auth.domain.AuthRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthModule {
    @Binds
    @Singleton
    abstract fun authRepository(implementation: AuthRepositoryImpl): AuthRepository

    @Binds
    @Singleton
    abstract fun refreshTokenStore(implementation: EncryptedRefreshTokenStore): RefreshTokenStore
}
