package com.wokant.luminostudy.di

import com.wokant.luminostudy.auth.data.repository.AuthRepositoryImpl
import com.wokant.luminostudy.auth.data.security.EncryptedRefreshTokenStore
import com.wokant.luminostudy.auth.data.security.RefreshTokenStore
import com.wokant.luminostudy.auth.data.security.EncryptedPendingRevocationStore
import com.wokant.luminostudy.auth.data.security.PendingRevocationStore
import com.wokant.luminostudy.auth.data.security.AndroidPendingMobileLogoutRevoker
import com.wokant.luminostudy.auth.data.security.PendingMobileLogoutRevoker
import com.wokant.luminostudy.auth.data.security.PreferencesMobileContextStore
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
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

    @Binds
    @Singleton
    abstract fun pendingRevocationStore(implementation: EncryptedPendingRevocationStore): PendingRevocationStore

    @Binds
    @Singleton
    abstract fun pendingMobileLogoutRevoker(implementation: AndroidPendingMobileLogoutRevoker): PendingMobileLogoutRevoker

    @Binds
    @Singleton
    abstract fun mobileContextStore(implementation: PreferencesMobileContextStore): MobileContextStore
}
