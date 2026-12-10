package com.wokant.luminostudy.offline

import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.concurrent.atomic.AtomicLong

data class OfflineSnapshot(
    val allowlistedPayload: ByteArray,
    val lastUpdatedEpochMillis: Long,
    val stale: Boolean,
)

interface OfflineTimeSource {
    fun wallClockMillis(): Long
    fun elapsedRealtimeMillis(): Long
    /** Null means boot continuity cannot be proven, so offline access must fail closed. */
    fun bootCount(): Long?
}

class AndroidOfflineTimeSource(private val context: android.content.Context) : OfflineTimeSource {
    override fun wallClockMillis(): Long = System.currentTimeMillis()
    override fun elapsedRealtimeMillis(): Long = android.os.SystemClock.elapsedRealtime()
    override fun bootCount(): Long? = runCatching {
        android.provider.Settings.Global.getInt(
            context.contentResolver,
            android.provider.Settings.Global.BOOT_COUNT,
        ).toLong().takeIf { it >= 0L }
    }.getOrNull()
}

/** Generic encrypted substrate. Callers must pass only a reviewed allowlisted projection. */
class OfflineSnapshotStore(
    private val database: OfflinePersistenceDatabase,
    private val keys: OfflineCryptoKeyProvider,
    private val time: OfflineTimeSource,
    private val grantVerifier: OfflineGrantVerifier,
) {
    private val mutex = Mutex()
    private val generation = AtomicLong(0)
    @Volatile private var authorizationOpen = false
    @Volatile private var activeGrant: VerifiedOfflineGrant? = null
    @Volatile private var securityBlocked = false
    @Volatile private var requiresFreshOnlineGrant = false

    fun captureWriteGeneration(): Long = generation.get()

    /** HTTP 401 gates every cached read until session/context/grant validation succeeds again. */
    fun blockAfterUnauthorized() {
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = true
        generation.incrementAndGet()
    }

    /** Durably closes offline authorization without extending retention or deleting snapshots. */
    suspend fun blockAfterUnauthorizedDurably() = mutex.withLock {
        blockAfterUnauthorized()
        securityBlocked = true
        persistDurableBlockMarker()
        securityBlocked = false
    }

    fun blockAfterContextChange() {
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = true
        generation.incrementAndGet()
    }

    suspend fun acceptAndStoreGrant(
        compactJws: String,
        expectedContext: OfflineContext,
    ): AcceptedOfflineGrant = mutex.withLock {
        if (securityBlocked) throw OfflinePersistenceUnavailableException()
        val bootCount = time.bootCount() ?: throw OfflineGrantRejectedException()
        val accepted = grantVerifier.acceptOnline(
            compactJws = compactJws,
            expectedContext = expectedContext,
            wallClockMillis = time.wallClockMillis(),
            elapsedRealtimeMillis = time.elapsedRealtimeMillis(),
            bootCount = bootCount,
        )
        persistAcceptedGrant(expectedContext, accepted)
        accepted
    }

    suspend fun acceptAndStoreIssuedGrant(
        compactJws: String,
        trustedJwks: TrustedOfflineJwks,
        expectedUserId: String,
        expectedInstitutionId: String,
        expectedRole: String,
        expectedDeviceThumbprint: String,
        expectedModules: Set<OfflineModule>,
        expectedAcademicPeriodId: String? = null,
        expectedContext: OfflineContext? = null,
    ): AcceptedIssuedOfflineGrant = mutex.withLock {
        if (securityBlocked) throw OfflinePersistenceUnavailableException()
        val bootCount = time.bootCount() ?: throw OfflineGrantRejectedException()
        val (context, accepted) = grantVerifier.acceptIssuedOnline(
            compactJws = compactJws,
            trustedJwks = trustedJwks,
            expectedUserId = expectedUserId,
            expectedInstitutionId = expectedInstitutionId,
            expectedRole = expectedRole,
            expectedDeviceThumbprint = expectedDeviceThumbprint,
            expectedModules = expectedModules,
            expectedAcademicPeriodId = expectedAcademicPeriodId,
            expectedContext = expectedContext,
            wallClockMillis = time.wallClockMillis(),
            elapsedRealtimeMillis = time.elapsedRealtimeMillis(),
            bootCount = bootCount,
        )
        persistAcceptedGrant(context, accepted)
        AcceptedIssuedOfflineGrant(context, accepted)
    }

    private suspend fun persistAcceptedGrant(context: OfflineContext, accepted: AcceptedOfflineGrant) {
        val storageTag = grantStorageKey(context, accepted.verified.claims)
        val (alias, encrypted) = keys.encryptNewRecord(encodeGrant(context, accepted), grantAad(storageTag))
        val old = database.grants().find(storageTag)
        try {
            database.withTransaction {
                if (securityBlocked) throw OfflinePersistenceUnavailableException()
                database.grants().upsert(OfflineGrantEntity(storageTag, alias, encrypted.nonce, encrypted.bytes))
                database.grants().delete(DURABLE_BLOCK_KEY)
            }
            old?.let { keys.deleteRecordKey(it.keyAlias) }
        } catch (error: Exception) {
            keys.deleteRecordKey(alias)
            throw error
        }
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = false
    }

    suspend fun restoreStoredGrant(expectedContext: OfflineContext): AcceptedOfflineGrant? = mutex.withLock {
        if (durableBlockPresent()) return@withLock null
        restoreStoredGrantLocked(expectedContext)
    }

    /** Restores the sole persisted context from its base Subjects/Schedule grant. Scoped grants remain separate. */
    suspend fun restoreSingleStoredGrant(): AcceptedIssuedOfflineGrant? = mutex.withLock {
        if (securityBlocked || requiresFreshOnlineGrant) return@withLock null
        if (durableBlockPresent()) return@withLock null
        purgeExpiredLocked()
        val rows = try {
            database.grants().all()
        } catch (_: Exception) {
            blockForStorageFailure()
            return@withLock null
        }
        val grantRows = rows.filterNot { it.opaqueContextKey == DURABLE_BLOCK_KEY }
        if (grantRows.isEmpty()) return@withLock null
        val contexts = mutableListOf<OfflineContext>()
        try {
            grantRows.forEach { row ->
                val decoded = decodeGrant(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, grantAad(row.opaqueContextKey)))
                val context = decodeOfflineContext(decoded.contextCanonical)
                if (contexts.none { it.canonical().contentEquals(context.canonical()) }) contexts += context
            }
            val context = contexts.singleOrNull() ?: return@withLock null
            val accepted = restoreStoredGrantLocked(context) ?: return@withLock null
            if (!isBaseContextGrant(accepted.verified.claims)) return@withLock null
            AcceptedIssuedOfflineGrant(context, accepted)
        } catch (_: Exception) {
            grantRows.forEach { row -> runCatching { invalidateGrantEntity(row) } }
            null
        }
    }

    /** Finds one exact, currently valid grant scope; multiple period grants are intentionally ambiguous. */
    suspend fun uniqueAuthorizedPeriod(context: OfflineContext, module: OfflineModule): String? = mutex.withLock {
        if (securityBlocked || requiresFreshOnlineGrant || durableBlockPresent()) return@withLock null
        purgeExpiredLocked()
        val grants = restoredGrantsLocked(context) ?: return@withLock null
        val scopes = grants.filter { accepted ->
            accepted.verified.claims.modules.keys == setOf(module) &&
                accepted.verified.claims.modules[module] != null
        }
        scopes.singleOrNull()?.verified?.claims?.modules?.get(module)
    }

    /** JTI of one exact, verified grant; used for online revocation checks before reuse. */
    suspend fun authorizedGrantId(partition: OfflinePartition): String? = mutex.withLock {
        if (securityBlocked || requiresFreshOnlineGrant || durableBlockPresent()) return@withLock null
        purgeExpiredLocked()
        restoredGrantsLocked(partition.context)
            ?.filter { it.verified.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()) }
            ?.singleOrNull()?.verified?.claims?.jti
    }

    /** Invalidates only this grant and snapshot after a known online revocation. */
    suspend fun invalidateScope(partition: OfflinePartition) {
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = true
        securityBlocked = true
        generation.incrementAndGet()
        // Persist the denial before any best-effort deletion can fail or the process can stop.
        persistDurableBlockMarker()
        invalidateOne(partition)
        invalidateGrant(partition)
        // The durable marker remains until a new, verified online grant is stored.
        securityBlocked = false
    }

    suspend fun activateFromStoredGrant(partition: OfflinePartition): Boolean =
        runCatching { activateAfterVerifiedContext(partition); true }.getOrDefault(false)

    suspend fun onApplicationStart() = purgeExpired()
    suspend fun onForeground() = purgeExpired()
    suspend fun onConnectionRestored() = purgeExpired()

    /** HTTP 403 invalidates only the denied partition after closing the authorization gate. */
    suspend fun invalidateForbidden(partition: OfflinePartition) {
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = true
        securityBlocked = true
        generation.incrementAndGet()
        persistDurableBlockMarker()
        invalidateOne(partition)
        invalidateGrant(partition)
        securityBlocked = false
    }

    suspend fun save(
        partition: OfflinePartition,
        allowlistedPayload: ByteArray,
        lastUpdatedEpochMillis: Long,
        expectedGeneration: Long = generation.get(),
    ) = mutex.withLock {
        purgeExpiredLocked()
        require(allowlistedPayload.size in 1..MAX_PAYLOAD_BYTES)
        val grant = activeGrant ?: throw OfflineGrantRejectedException()
        val nowElapsed = time.elapsedRealtimeMillis()
        val currentBootCount = time.bootCount() ?: throw OfflineGrantRejectedException()
        if (!authorizationOpen || securityBlocked || requiresFreshOnlineGrant ||
            expectedGeneration != generation.get() || !grant.authorizes(partition, nowElapsed, currentBootCount)
        ) {
            throw OfflineGrantRejectedException()
        }
        val tag = keys.opaquePartitionTag(partition.canonical())
        val envelope = encodeSnapshot(
            partition, allowlistedPayload, lastUpdatedEpochMillis, nowElapsed, currentBootCount,
            partition.module.freshnessMillis,
        )
        val aad = aad(tag)
        val (alias, encrypted) = keys.encryptNewRecord(envelope, aad)
        val old = database.envelopes().find(tag)
        try {
            if (expectedGeneration != generation.get() || !authorizationOpen || requiresFreshOnlineGrant ||
                !grant.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount())
            ) {
                throw OfflineGrantRejectedException()
            }
            database.withTransaction {
                if (expectedGeneration != generation.get() || !authorizationOpen || securityBlocked) {
                    throw OfflineGrantRejectedException()
                }
                database.envelopes().upsert(
                    OfflineEnvelopeEntity(tag, alias, encrypted.nonce, encrypted.bytes),
                )
            }
            old?.let { keys.deleteRecordKey(it.keyAlias) }
        } catch (error: Exception) {
            keys.deleteRecordKey(alias)
            throw error
        }
    }

    suspend fun read(partition: OfflinePartition): OfflineSnapshot? = mutex.withLock {
        purgeExpiredLocked()
        val grant = activeGrant ?: return@withLock null
        val nowElapsed = time.elapsedRealtimeMillis()
        if (!authorizationOpen || securityBlocked || requiresFreshOnlineGrant ||
            !grant.authorizes(partition, nowElapsed, time.bootCount())
        ) {
            return@withLock null
        }
        val tag = keys.opaquePartitionTag(partition.canonical())
        val row = database.envelopes().find(tag) ?: return@withLock null
        try {
            val decoded = decodeSnapshot(
                keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, aad(tag)),
            )
            val age = nowElapsed - decoded.downloadedElapsedRealtimeMillis
            if (age < 0 || age >= MAX_RETENTION_MILLIS ||
                !decoded.partitionCanonical.contentEquals(partition.canonical()) ||
                !grant.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()) || !authorizationOpen ||
                securityBlocked || requiresFreshOnlineGrant
            ) {
                invalidateEntity(row)
                return@withLock null
            }
            OfflineSnapshot(
                allowlistedPayload = decoded.payload,
                lastUpdatedEpochMillis = decoded.lastUpdatedEpochMillis,
                stale = age >= decoded.freshnessMillis,
            )
        } catch (_: Exception) {
            invalidateEntity(row)
            null
        }
    }

    /** Purge is best-effort; access is denied as soon as a snapshot is logically expired. */
    suspend fun purgeExpired() = mutex.withLock { purgeExpiredLocked() }

    private suspend fun purgeExpiredLocked() {
        try {
            val now = time.elapsedRealtimeMillis()
            val currentBootCount = time.bootCount()
            for (row in database.envelopes().all()) {
                try {
                    val decoded = decodeSnapshot(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, aad(row.opaqueStorageKey)))
                    val age = now - decoded.downloadedElapsedRealtimeMillis
                    if (currentBootCount == null || decoded.downloadedBootCount != currentBootCount ||
                        age < 0 || age >= MAX_RETENTION_MILLIS
                    ) invalidateEntity(row)
                } catch (_: Exception) {
                    invalidateEntity(row)
                }
            }
            for (row in database.grants().all()) {
                if (row.opaqueContextKey == DURABLE_BLOCK_KEY) continue
                try {
                    val decoded = decodeGrant(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, grantAad(row.opaqueContextKey)))
                    val age = now - decoded.anchor.capturedElapsedRealtimeMillis
                    if (currentBootCount == null || decoded.anchor.bootCount != currentBootCount ||
                        age < 0 || now >= decoded.anchor.expiresElapsedRealtimeMillis ||
                        decoded.anchor.expiresElapsedRealtimeMillis - decoded.anchor.capturedElapsedRealtimeMillis > MAX_OFFLINE_MILLIS
                    ) invalidateGrantEntity(row)
                } catch (_: Exception) {
                    invalidateGrantEntity(row)
                }
            }
        } catch (_: Exception) {
            blockForStorageFailure()
            throw OfflinePersistenceUnavailableException()
        }
    }

    /** Call for logout, account/context change, app startup and reconnect before exposing local data. */
    suspend fun invalidateAll() = mutex.withLock {
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = true
        securityBlocked = true
        generation.incrementAndGet()
        persistDurableBlockMarker()
        var keyDeletionSucceeded = true
        database.envelopes().all().forEach { row ->
            try { keys.deleteRecordKey(row.keyAlias) } catch (_: Exception) { keyDeletionSucceeded = false }
        }
        database.grants().all().forEach { row ->
            if (row.opaqueContextKey != DURABLE_BLOCK_KEY) {
                try { keys.deleteRecordKey(row.keyAlias) } catch (_: Exception) { keyDeletionSucceeded = false }
            }
        }
        try { keys.deleteAllOfflineKeys() } catch (_: Exception) { keyDeletionSucceeded = false }
        try { database.envelopes().deleteAll() } catch (_: Exception) { keyDeletionSucceeded = false }
        try { database.grants().deleteAllExcept(DURABLE_BLOCK_KEY) } catch (_: Exception) { keyDeletionSucceeded = false }
        securityBlocked = !keyDeletionSucceeded
        if (!keyDeletionSucceeded) throw OfflinePersistenceUnavailableException()
    }

    /** Remains closed after any failed logout/key invalidation. A new process starts closed. */
    suspend fun activateAfterVerifiedContext(partition: OfflinePartition) = mutex.withLock {
        if (securityBlocked) throw OfflinePersistenceUnavailableException()
        if (durableBlockPresent()) throw OfflineGrantRejectedException()
        if (requiresFreshOnlineGrant) throw OfflineGrantRejectedException()
        purgeExpiredLocked()
        val matches = restoredGrantsLocked(partition.context)
            ?.filter { it.verified.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()) }
            ?: throw OfflineGrantRejectedException()
        val grant = matches.singleOrNull()?.verified ?: throw OfflineGrantRejectedException()
        activeGrant = grant
        authorizationOpen = true
    }

    private suspend fun restoreStoredGrantLocked(expectedContext: OfflineContext): AcceptedOfflineGrant? {
        if (securityBlocked || durableBlockPresent()) return null
        val contextTag = grantStorageKey(expectedContext)
        val row = try {
            database.grants().find(contextTag) ?: return null
        } catch (_: Exception) {
            blockForStorageFailure()
            return null
        }
        return try {
            val stored = decodeGrant(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, grantAad(contextTag)))
            if (!stored.contextCanonical.contentEquals(expectedContext.canonical())) {
                invalidateGrantEntity(row)
                return null
            }
            val verified = grantVerifier.restoreStored(
                compactJws = stored.compactJws,
                trustedJwks = stored.trustedJwks,
                anchor = stored.anchor,
                currentContext = expectedContext,
                currentElapsedRealtimeMillis = time.elapsedRealtimeMillis(),
                currentBootCount = time.bootCount(),
            )
            if (!isBaseContextGrant(verified.claims)) {
                invalidateGrantEntity(row)
                return null
            }
            AcceptedOfflineGrant(stored.compactJws, stored.trustedJwks, verified)
        } catch (_: Exception) {
            try {
                invalidateGrantEntity(row)
            } catch (_: Exception) {
                blockForStorageFailure()
            }
            null
        }
    }

    /** Decrypts and re-verifies every grant bound to this exact context before exposing scope metadata. */
    private suspend fun restoredGrantsLocked(expectedContext: OfflineContext): List<AcceptedOfflineGrant>? {
        val rows = try { database.grants().all() } catch (_: Exception) {
            blockForStorageFailure()
            return null
        }
        val result = mutableListOf<AcceptedOfflineGrant>()
        for (row in rows) {
            if (row.opaqueContextKey == DURABLE_BLOCK_KEY) continue
            try {
                val stored = decodeGrant(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, grantAad(row.opaqueContextKey)))
                val rowContext = decodeOfflineContext(stored.contextCanonical)
                if (!rowContext.canonical().contentEquals(expectedContext.canonical())) continue
                val verified = grantVerifier.restoreStored(
                    compactJws = stored.compactJws,
                    trustedJwks = stored.trustedJwks,
                    anchor = stored.anchor,
                    currentContext = expectedContext,
                    currentElapsedRealtimeMillis = time.elapsedRealtimeMillis(),
                    currentBootCount = time.bootCount(),
                )
                val expectedKey = grantStorageKey(expectedContext, verified.claims)
                if (row.opaqueContextKey != expectedKey) {
                    invalidateGrantEntity(row)
                    return null
                }
                result += AcceptedOfflineGrant(
                    stored.compactJws,
                    TrustedOfflineJwks(stored.trustedJwks.version, stored.trustedJwks.keys.toList()),
                    verified,
                )
            } catch (_: Exception) {
                runCatching { invalidateGrantEntity(row) }.onFailure { blockForStorageFailure() }
                return null
            }
        }
        return result
    }

    private fun blockForStorageFailure() {
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = true
        securityBlocked = true
        generation.incrementAndGet()
    }

    private suspend fun persistDurableBlockMarker() {
        try {
            database.withTransaction {
                database.grants().upsert(
                    OfflineGrantEntity(DURABLE_BLOCK_KEY, "", ByteArray(0), ByteArray(0)),
                )
            }
        } catch (_: Exception) {
            blockForStorageFailure()
            throw OfflinePersistenceUnavailableException()
        }
    }

    private suspend fun durableBlockPresent(): Boolean = try {
        database.grants().find(DURABLE_BLOCK_KEY) != null
    } catch (_: Exception) {
        blockForStorageFailure()
        true
    }

    private suspend fun invalidateOne(partition: OfflinePartition) = mutex.withLock {
        val tag = keys.opaquePartitionTag(partition.canonical())
        val row = database.envelopes().find(tag) ?: return@withLock
        invalidateEntity(row)
    }

    private suspend fun invalidateGrant(partition: OfflinePartition) = mutex.withLock {
        val grants = restoredGrantsLocked(partition.context) ?: return@withLock
        if (grants.any { it.verified.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()) }) {
            val key = grants.singleOrNull { it.verified.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()) }
                ?.let { grantStorageKey(partition.context, it.verified.claims) } ?: return@withLock
            val row = database.grants().find(key) ?: return@withLock
            invalidateGrantEntity(row)
        }
    }

    private suspend fun invalidateGrantEntity(row: OfflineGrantEntity) {
        keys.deleteRecordKey(row.keyAlias)
        database.grants().delete(row.opaqueContextKey)
    }

    private suspend fun invalidateEntity(row: OfflineEnvelopeEntity) {
        // Destroy the device-bound key before best-effort row/WAL purging.
        keys.deleteRecordKey(row.keyAlias)
        database.envelopes().delete(row.opaqueStorageKey)
    }

    private fun aad(tag: String): ByteArray = lengthPrefixed(listOf("lumino-offline-envelope-v1", tag))
    private fun grantAad(tag: String): ByteArray = lengthPrefixed(listOf("lumino-offline-grant-envelope-v1", tag))
    private fun grantStorageKey(context: OfflineContext): String = keys.opaquePartitionTag(
        lengthPrefixedBytes(listOf("lumino-offline-grant-key-v1".toByteArray(Charsets.UTF_8), context.canonical())),
    )

    private fun grantStorageKey(context: OfflineContext, claims: OfflineGrantClaims): String {
        if (isBaseContextGrant(claims)) return grantStorageKey(context)
        val scopes = claims.modules.entries.sortedBy { it.key.wireValue }.map { (module, period) ->
            lengthPrefixed(listOf(module.wireValue, period.orEmpty()))
        }
        return keys.opaquePartitionTag(
            lengthPrefixedBytes(listOf(
                "lumino-offline-grant-scope-key-v1".toByteArray(Charsets.UTF_8),
                context.canonical(),
                lengthPrefixedBytes(scopes),
            )),
        )
    }

    private fun isBaseContextGrant(claims: OfflineGrantClaims): Boolean =
        claims.modules.keys == BASE_CONTEXT_MODULES && claims.modules.values.all { it == null }

    private fun encodeGrant(context: OfflineContext, accepted: AcceptedOfflineGrant): ByteArray = ByteArrayOutputStream().use { bytes ->
        DataOutputStream(bytes).use { out ->
            out.write(GRANT_MAGIC)
            out.writeInt(ENVELOPE_VERSION)
            out.writeSized(context.canonical(), MAX_SCOPE_BYTES)
            out.writeLong(accepted.verified.anchor.capturedWallClockMillis)
            out.writeLong(accepted.verified.anchor.capturedElapsedRealtimeMillis)
            out.writeLong(accepted.verified.anchor.expiresElapsedRealtimeMillis)
            out.writeLong(accepted.verified.anchor.bootCount)
            out.writeSized(accepted.compactJws.toByteArray(Charsets.UTF_8), MAX_GRANT_BYTES)
            out.writeSized(accepted.trustedJwks.version.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
            require(accepted.trustedJwks.keys.size in 1..MAX_TRUSTED_KEYS)
            out.writeInt(accepted.trustedJwks.keys.size)
            accepted.trustedJwks.keys.forEach { key ->
                out.writeSized(key.kid.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
                out.writeSized(key.kty.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
                out.writeSized(key.crv.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
                out.writeSized(key.x.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
                out.writeSized(key.y.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
                out.writeSized(key.alg.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
                out.writeSized(key.use.toByteArray(Charsets.UTF_8), MAX_TEXT_BYTES)
            }
        }
        bytes.toByteArray()
    }

    private fun decodeGrant(bytes: ByteArray): DecodedGrant = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        val magic = ByteArray(GRANT_MAGIC.size).also(input::readFully)
        if (!magic.contentEquals(GRANT_MAGIC) || input.readInt() != ENVELOPE_VERSION) throw OfflinePersistenceUnavailableException()
        val context = input.readSized(MAX_SCOPE_BYTES)
        val anchor = OfflineGrantAnchor(input.readLong(), input.readLong(), input.readLong(), input.readLong())
        val compact = input.readSized(MAX_GRANT_BYTES).toString(Charsets.UTF_8)
        val jwksVersion = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8)
        val count = input.readInt().also { if (it !in 1..MAX_TRUSTED_KEYS) throw OfflinePersistenceUnavailableException() }
        val keys = List(count) {
            OfflinePublicJwk(
                kid = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8),
                kty = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8),
                crv = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8),
                x = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8),
                y = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8),
                alg = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8),
                use = input.readSized(MAX_TEXT_BYTES).toString(Charsets.UTF_8),
            )
        }
        if (input.available() != 0) throw OfflinePersistenceUnavailableException()
        DecodedGrant(context, compact, TrustedOfflineJwks(jwksVersion, keys), anchor)
    }

    private fun decodeOfflineContext(canonical: ByteArray): OfflineContext = DataInputStream(ByteArrayInputStream(canonical)).use { input ->
        fun field(maximum: Int): String {
            val size = input.readInt().also { if (it !in 1..maximum) throw OfflineGrantRejectedException() }
            return ByteArray(size).also(input::readFully).toString(Charsets.UTF_8)
        }
        val context = OfflineContext(
            userId = field(64),
            sessionId = field(64),
            deviceThumbprint = field(64),
            institutionId = field(64),
            role = field(16),
            studentId = field(64),
            authVersion = field(20).toLongOrNull() ?: throw OfflineGrantRejectedException(),
            contextRevision = field(64),
        )
        if (input.available() != 0 || !context.canonical().contentEquals(canonical)) {
            throw OfflineGrantRejectedException()
        }
        context
    }

    private fun DataOutputStream.writeSized(value: ByteArray, maximum: Int) {
        require(value.size in 1..maximum)
        writeInt(value.size)
        write(value)
    }

    private fun DataInputStream.readSized(maximum: Int): ByteArray {
        val size = readInt().also { if (it !in 1..maximum) throw OfflinePersistenceUnavailableException() }
        return ByteArray(size).also(::readFully)
    }

    private fun encodeSnapshot(
        partition: OfflinePartition,
        payload: ByteArray,
        lastUpdated: Long,
        downloadedElapsed: Long,
        downloadedBootCount: Long,
        freshness: Long,
    ): ByteArray = ByteArrayOutputStream().use { bytes ->
        DataOutputStream(bytes).use { out ->
            out.write(MAGIC)
            out.writeInt(ENVELOPE_VERSION)
            val scope = partition.canonical()
            out.writeInt(scope.size)
            out.write(scope)
            out.writeLong(lastUpdated)
            out.writeLong(downloadedElapsed)
            out.writeLong(downloadedBootCount)
            out.writeLong(freshness)
            out.writeInt(payload.size)
            out.write(payload)
        }
        bytes.toByteArray()
    }

    private fun decodeSnapshot(bytes: ByteArray): DecodedSnapshot = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        val magic = ByteArray(MAGIC.size).also(input::readFully)
        if (!magic.contentEquals(MAGIC) || input.readInt() != ENVELOPE_VERSION) throw OfflinePersistenceUnavailableException()
        val scopeSize = input.readInt().also { if (it !in 1..MAX_SCOPE_BYTES) throw OfflinePersistenceUnavailableException() }
        val scope = ByteArray(scopeSize).also(input::readFully)
        val lastUpdated = input.readLong()
        val downloadedElapsed = input.readLong()
        val downloadedBootCount = input.readLong()
        val freshness = input.readLong().also { if (it <= 0 || it > MAX_FRESHNESS_MILLIS) throw OfflinePersistenceUnavailableException() }
        val payloadSize = input.readInt().also { if (it !in 1..MAX_PAYLOAD_BYTES) throw OfflinePersistenceUnavailableException() }
        val payload = ByteArray(payloadSize).also(input::readFully)
        if (input.available() != 0) throw OfflinePersistenceUnavailableException()
        DecodedSnapshot(scope, payload, lastUpdated, downloadedElapsed, downloadedBootCount, freshness)
    }

    private data class DecodedSnapshot(
        val partitionCanonical: ByteArray,
        val payload: ByteArray,
        val lastUpdatedEpochMillis: Long,
        val downloadedElapsedRealtimeMillis: Long,
        val downloadedBootCount: Long,
        val freshnessMillis: Long,
    )

    private data class DecodedGrant(
        val contextCanonical: ByteArray,
        val compactJws: String,
        val trustedJwks: TrustedOfflineJwks,
        val anchor: OfflineGrantAnchor,
    )

    private companion object {
        const val DURABLE_BLOCK_KEY = "lumino-offline-authorization-blocked-v1"
        const val ENVELOPE_VERSION = 2
        const val MAX_PAYLOAD_BYTES = 1024 * 1024
        const val MAX_SCOPE_BYTES = 2048
        const val MAX_RETENTION_MILLIS = 7 * 24 * 60 * 60 * 1000L
        const val MAX_FRESHNESS_MILLIS = 24 * 60 * 60 * 1000L
        val MAGIC = byteArrayOf(0x4c, 0x53, 0x50, 0x45)
        val GRANT_MAGIC = byteArrayOf(0x4c, 0x53, 0x47, 0x52)
        const val MAX_OFFLINE_MILLIS = 8 * 60 * 60 * 1000L
        const val MAX_GRANT_BYTES = 8192
        const val MAX_TEXT_BYTES = 128
        const val MAX_TRUSTED_KEYS = 8
        val BASE_CONTEXT_MODULES = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
    }
}
