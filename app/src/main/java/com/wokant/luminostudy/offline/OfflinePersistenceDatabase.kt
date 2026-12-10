package com.wokant.luminostudy.offline

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "offline_envelopes")
data class OfflineEnvelopeEntity(
    @PrimaryKey val opaqueStorageKey: String,
    val keyAlias: String,
    val nonce: ByteArray,
    val ciphertext: ByteArray,
)

@Entity(tableName = "offline_grants")
data class OfflineGrantEntity(
    @PrimaryKey val opaqueContextKey: String,
    val keyAlias: String,
    val nonce: ByteArray,
    val ciphertext: ByteArray,
)

@Dao
interface OfflineEnvelopeDao {
    @Query("SELECT * FROM offline_envelopes WHERE opaqueStorageKey = :key LIMIT 1")
    suspend fun find(key: String): OfflineEnvelopeEntity?

    @Query("SELECT * FROM offline_envelopes")
    suspend fun all(): List<OfflineEnvelopeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OfflineEnvelopeEntity)

    @Query("DELETE FROM offline_envelopes WHERE opaqueStorageKey = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM offline_envelopes")
    suspend fun deleteAll()
}

@Dao
interface OfflineGrantDao {
    @Query("SELECT * FROM offline_grants WHERE opaqueContextKey = :key LIMIT 1")
    suspend fun find(key: String): OfflineGrantEntity?

    @Query("SELECT * FROM offline_grants")
    suspend fun all(): List<OfflineGrantEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OfflineGrantEntity)

    @Query("DELETE FROM offline_grants WHERE opaqueContextKey = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM offline_grants")
    suspend fun deleteAll()

    @Query("DELETE FROM offline_grants WHERE opaqueContextKey != :preservedKey")
    suspend fun deleteAllExcept(preservedKey: String)
}

@Database(entities = [OfflineEnvelopeEntity::class, OfflineGrantEntity::class], version = 1, exportSchema = true)
abstract class OfflinePersistenceDatabase : RoomDatabase() {
    abstract fun envelopes(): OfflineEnvelopeDao
    abstract fun grants(): OfflineGrantDao
}
