package com.wokant.luminostudy.di

import android.content.Context
import androidx.room.Room
import com.wokant.luminostudy.offline.AndroidOfflineKeyStore
import com.wokant.luminostudy.offline.AndroidOfflineTimeSource
import com.wokant.luminostudy.offline.OfflinePersistenceDatabase
import com.wokant.luminostudy.offline.OfflineGrantVerifier
import com.wokant.luminostudy.offline.DisabledOfflineTrustedJwksSource
import com.wokant.luminostudy.offline.OfflineTrustedJwksSource
import com.wokant.luminostudy.offline.OfflineSnapshotStore
import com.wokant.luminostudy.offline.OfflineTimeSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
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
    fun trustedJwksSource(): OfflineTrustedJwksSource = DisabledOfflineTrustedJwksSource()

    @Provides
    @Singleton
    fun grantVerifier(source: OfflineTrustedJwksSource): OfflineGrantVerifier = OfflineGrantVerifier(source)

    @Provides
    @Singleton
    fun snapshotStore(
        database: OfflinePersistenceDatabase,
        keyStore: AndroidOfflineKeyStore,
        timeSource: OfflineTimeSource,
        grantVerifier: OfflineGrantVerifier,
    ): OfflineSnapshotStore = OfflineSnapshotStore(database, keyStore, timeSource, grantVerifier)

    private const val DATABASE_NAME = "lumino_offline_v1.db"
}
