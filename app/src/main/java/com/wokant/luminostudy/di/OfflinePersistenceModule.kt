package com.wokant.luminostudy.di

import android.content.Context
import com.wokant.luminostudy.BuildConfig
import androidx.room.Room
import com.wokant.luminostudy.offline.AndroidOfflineKeyStore
import com.wokant.luminostudy.offline.BackendOfflineGrantCoordinator
import com.wokant.luminostudy.offline.BackendOfflineGrantTrust
import com.wokant.luminostudy.offline.ConfiguredOfflineGrantApi
import com.wokant.luminostudy.offline.DisabledOfflineGrantCoordinator
import com.wokant.luminostudy.offline.FileOfflineDenialMarker
import com.wokant.luminostudy.offline.OfflineGrantApi
import com.wokant.luminostudy.offline.OfflineGrantCoordinator
import com.wokant.luminostudy.offline.AndroidOfflineTimeSource
import com.wokant.luminostudy.offline.OfflinePersistenceDatabase
import com.wokant.luminostudy.offline.OfflineGrantVerifier
import com.wokant.luminostudy.offline.DisabledOfflineTrustedJwksSource
import com.wokant.luminostudy.offline.OfflineTrustedJwksSource
import com.wokant.luminostudy.offline.OfflineSnapshotStore
import com.wokant.luminostudy.offline.OfflineTimeSource
import com.wokant.luminostudy.studentdashboard.data.DisabledOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.GrantBoundOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicContextResolver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Named
import javax.inject.Provider
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OfflinePersistenceModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): OfflinePersistenceDatabase =
        Room.databaseBuilder(
            context,
            OfflinePersistenceDatabase::class.java,
            DATABASE_NAME,
        ).build()

    @Provides
    @Singleton
    fun keyStore(): AndroidOfflineKeyStore = AndroidOfflineKeyStore()

    @Provides
    @Singleton
    fun timeSource(@ApplicationContext context: Context): OfflineTimeSource = AndroidOfflineTimeSource(context)

    @Provides
    @Singleton
    fun offlineGrantApi(
        @Named("apiBaseUrl") baseUrl: String?,
        json: Json,
        @Named("sessionHttp") client: Provider<OkHttpClient>,
    ): OfflineGrantApi = ConfiguredOfflineGrantApi(baseUrl, json, client)

    @Provides
    @Singleton
    fun trustedJwksSource(
        @ApplicationContext context: Context,
        backendTrust: BackendOfflineGrantTrust,
    ): OfflineTrustedJwksSource = if (isIsolatedPhysicalDevDebug(context)) backendTrust else DisabledOfflineTrustedJwksSource()

    @Provides
    @Singleton
    fun grantBoundContextResolver(
        @ApplicationContext context: Context,
        authRepository: Provider<AuthRepository>,
        contextStore: MobileContextStore,
    ): GrantBoundOfflineAcademicContextResolver = GrantBoundOfflineAcademicContextResolver(
        sessionUser = { authRepository.get().session.value },
        selectedContext = { userId -> contextStore.read(userId) },
    )

    @Provides
    @Singleton
    fun academicContextResolver(
        @ApplicationContext context: Context,
        resolver: GrantBoundOfflineAcademicContextResolver,
    ): OfflineAcademicContextResolver = if (isIsolatedPhysicalDevDebug(context)) resolver else DisabledOfflineAcademicContextResolver()

    @Provides
    @Singleton
    fun offlineGrantCoordinator(
        @ApplicationContext context: Context,
        backend: Provider<BackendOfflineGrantCoordinator>,
    ): OfflineGrantCoordinator = if (isIsolatedPhysicalDevDebug(context)) backend.get() else DisabledOfflineGrantCoordinator()

    @Provides
    @Singleton
    fun grantVerifier(source: OfflineTrustedJwksSource): OfflineGrantVerifier = OfflineGrantVerifier(source)

    @Provides
    @Singleton
    fun snapshotStore(
        @ApplicationContext context: Context,
        database: OfflinePersistenceDatabase,
        keyStore: AndroidOfflineKeyStore,
        timeSource: OfflineTimeSource,
        grantVerifier: OfflineGrantVerifier,
    ): OfflineSnapshotStore = OfflineSnapshotStore(
        database, keyStore, timeSource, grantVerifier, FileOfflineDenialMarker(context.noBackupFilesDir),
    )

    private fun isIsolatedPhysicalDevDebug(context: Context): Boolean =
        BuildConfig.FLAVOR == "dev" && BuildConfig.BUILD_TYPE == "debug" &&
            context.packageName == "com.wokant.luminostudy.dev.sp02physical.ls0505"

    private const val DATABASE_NAME = "lumino_offline_v1.db"
}
