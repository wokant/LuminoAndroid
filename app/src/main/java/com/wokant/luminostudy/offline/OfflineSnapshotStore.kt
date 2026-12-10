package com.wokant.luminostudy.offline

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    private val denialMarker: OfflineDenialMarker,
) {
    // Always acquire the store mutex before a Room transaction. No store operation under
    // this lock calls the session, network or UI.
    private val mutex = Mutex()
    private val generation = AtomicLong(0)
    @Volatile private var authorizationOpen = false
    @Volatile private var activeGrant: VerifiedOfflineGrant? = null
    @Volatile private var securityBlocked = false
    @Volatile private var requiresFreshOnlineGrant = false

    fun captureWriteGeneration(): Long = generation.get()

    private fun closeAuthorizationLocked() {
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = true
        generation.incrementAndGet()
    }

    /** Durably closes offline authorization without extending retention or deleting snapshots. */
    suspend fun blockAfterUnauthorizedDurably() = blockDurably()

    suspend fun blockAfterContextChange() = blockDurably()

    private suspend fun blockDurably() = withContext(NonCancellable) {
        mutex.withLock {
            closeAuthorizationLocked()
            persistDurableBlockMarker()
        }
    }

    /** The generation must be captured before requesting the signed grant. */
    internal suspend fun acceptAndStoreGrant(
        compactJws: String,
        expectedContext: OfflineContext,
        expectedGeneration: Long,
    ): AcceptedOfflineGrant = mutex.withLock {
        if (securityBlocked) throw OfflinePersistenceUnavailableException()
        if (expectedGeneration != generation.get()) throw OfflineGrantRejectedException()
        val bootCount = time.bootCount() ?: throw OfflineGrantRejectedException()
        val accepted = grantVerifier.acceptOnline(
            compactJws = compactJws,
            expectedContext = expectedContext,
            wallClockMillis = time.wallClockMillis(),
            elapsedRealtimeMillis = time.elapsedRealtimeMillis(),
            bootCount = bootCount,
        )
        persistAcceptedGrant(expectedContext, accepted, expectedGeneration)
        accepted
    }

    /** The generation must be captured before requesting the signed grant. */
    suspend fun acceptAndStoreIssuedGrant(
        compactJws: String,
        trustedJwks: TrustedOfflineJwks,
        expectedUserId: String,
        expectedInstitutionId: String,
        expectedRole: String,
        expectedDeviceThumbprint: String,
        expectedModules: Set<OfflineModule>,
        expectedGeneration: Long,
    ): AcceptedIssuedOfflineGrant {
        val bootCount = time.bootCount() ?: throw OfflineGrantRejectedException()
        suspend fun accept(waiting: OfflineGrantStartsLater? = null): AcceptedIssuedOfflineGrant = mutex.withLock {
            if (securityBlocked) throw OfflinePersistenceUnavailableException()
            if (expectedGeneration != generation.get() || time.bootCount() != bootCount) {
                throw OfflineGrantRejectedException()
            }
            val elapsedNow = time.elapsedRealtimeMillis()
            if (waiting != null && (elapsedNow < waiting.receivedElapsedMillis ||
                    elapsedNow - waiting.receivedElapsedMillis < waiting.waitMillis)
            ) throw OfflineGrantRejectedException()
            val (context, accepted) = grantVerifier.acceptIssuedOnline(
                compactJws = compactJws,
                trustedJwks = trustedJwks,
                expectedUserId = expectedUserId,
                expectedInstitutionId = expectedInstitutionId,
                expectedRole = expectedRole,
                expectedDeviceThumbprint = expectedDeviceThumbprint,
                expectedModules = expectedModules,
                wallClockMillis = time.wallClockMillis(),
                elapsedRealtimeMillis = elapsedNow,
                bootCount = bootCount,
                mayWaitForStart = waiting == null,
            )
            persistAcceptedGrant(context, accepted, expectedGeneration)
            AcceptedIssuedOfflineGrant(context, accepted)
        }
        return try {
            accept()
        } catch (waiting: OfflineGrantStartsLater) {
            // Release the store lock so a logout or authorization failure can invalidate this issue.
            delay(waiting.waitMillis)
            accept(waiting)
        }
    }

    private suspend fun persistAcceptedGrant(
        context: OfflineContext,
        accepted: AcceptedOfflineGrant,
        expectedGeneration: Long,
    ) {
        val contextTag = requireAvailableStorage { grantStorageKey(context) }
        val old = requireAvailableStorage { database.grants().find(contextTag) }
        val (alias, encrypted) = keys.encryptNewRecord(encodeGrant(context, accepted), grantAad(contextTag))
        try {
            database.withTransaction {
                if (securityBlocked) throw OfflinePersistenceUnavailableException()
                if (expectedGeneration != generation.get()) throw OfflineGrantRejectedException()
                database.grants().upsert(OfflineGrantEntity(contextTag, alias, encrypted.nonce, encrypted.bytes))
                database.grants().delete(DURABLE_BLOCK_KEY)
            }
        } catch (error: Exception) {
            requireAvailableStorage { keys.deleteRecordKey(alias) }
            throw error
        }
        old?.let { requireAvailableStorage { keys.deleteRecordKey(it.keyAlias) } }
        // A process that exits before this step still sees the denial on its next launch.
        requireAvailableStorage { denialMarker.clear() }
        authorizationOpen = false
        activeGrant = null
        requiresFreshOnlineGrant = false
    }

    suspend fun restoreStoredGrant(expectedContext: OfflineContext): AcceptedOfflineGrant? = mutex.withLock {
        if (durableBlockPresent()) return@withLock null
        restoreStoredGrantLocked(expectedContext)
    }

    /** Restores the sole persisted context only after decrypting and re-verifying its signed grant. */
    suspend fun restoreSingleStoredGrant(): AcceptedIssuedOfflineGrant? = mutex.withLock {
        if (securityBlocked || requiresFreshOnlineGrant) return@withLock null
        if (durableBlockPresent()) return@withLock null
        purgeExpiredLocked()
        val rows = readAvailableStorage { database.grants().all() } ?: return@withLock null
        val row = rows.singleOrNull() ?: return@withLock null
        val context = try {
            val decoded = decodeGrant(
                keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, grantAad(row.opaqueContextKey)),
            )
            decodeOfflineContext(decoded.contextCanonical)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            readAvailableStorage { invalidateGrantEntity(row) }
            return@withLock null
        }
        val tag = readAvailableStorage { grantStorageKey(context) } ?: return@withLock null
        if (tag != row.opaqueContextKey) {
            readAvailableStorage { invalidateGrantEntity(row) }
            return@withLock null
        }
        val accepted = restoreStoredGrantLocked(context) ?: return@withLock null
        val modules = accepted.verified.claims.modules
        if (modules.keys != setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE) || modules.values.any { it != null }) {
            readAvailableStorage { invalidateGrantEntity(row) }
            return@withLock null
        }
        AcceptedIssuedOfflineGrant(context, accepted)
    }

    suspend fun activateFromStoredGrant(partition: OfflinePartition): Boolean =
        runCatching { activateAfterVerifiedContext(partition); true }.getOrDefault(false)

    suspend fun onApplicationStart() = purgeExpired()
    suspend fun onForeground() = purgeExpired()
    suspend fun onConnectionRestored() = purgeExpired()

    /** HTTP 403 invalidates only the denied partition after closing the authorization gate. */
    suspend fun invalidateForbidden(partition: OfflinePartition) = mutex.withLock {
        closeAuthorizationLocked()
        securityBlocked = true
        persistDurableBlockMarker()
        requireAvailableStorage {
            invalidateOneLocked(partition)
            invalidateGrantLocked(partition.context)
        }
        securityBlocked = false
    }

    suspend fun save(
        partition: OfflinePartition,
        allowlistedPayload: ByteArray,
        lastUpdatedEpochMillis: Long,
        expectedGeneration: Long = generation.get(),
    ) = mutex.withLock {
        if (durableBlockPresent()) throw OfflineGrantRejectedException()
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
        val tag = requireAvailableStorage { keys.opaquePartitionTag(partition.canonical()) }
        val envelope = encodeSnapshot(
            partition, allowlistedPayload, lastUpdatedEpochMillis, nowElapsed, currentBootCount,
            partition.module.freshnessMillis,
        )
        val aad = aad(tag)
        val old = requireAvailableStorage { database.envelopes().find(tag) }
        val (alias, encrypted) = keys.encryptNewRecord(envelope, aad)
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
        } catch (error: Exception) {
            requireAvailableStorage { keys.deleteRecordKey(alias) }
            throw error
        }
        old?.let { requireAvailableStorage { keys.deleteRecordKey(it.keyAlias) } }
    }

    suspend fun read(partition: OfflinePartition): OfflineSnapshot? = mutex.withLock {
        if (durableBlockPresent()) return@withLock null
        purgeExpiredLocked()
        val grant = activeGrant ?: return@withLock null
        val nowElapsed = time.elapsedRealtimeMillis()
        if (!authorizationOpen || securityBlocked || requiresFreshOnlineGrant ||
            !grant.authorizes(partition, nowElapsed, time.bootCount())
        ) {
            return@withLock null
        }
        val tag = readAvailableStorage { keys.opaquePartitionTag(partition.canonical()) } ?: return@withLock null
        val row = readAvailableStorage { database.envelopes().find(tag) } ?: return@withLock null
        val decoded = try {
            decodeSnapshot(
                keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, aad(tag)),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            readAvailableStorage { invalidateEntity(row) }
            return@withLock null
        }
        val age = nowElapsed - decoded.downloadedElapsedRealtimeMillis
        if (age < 0 || age >= MAX_RETENTION_MILLIS ||
            !decoded.partitionCanonical.contentEquals(partition.canonical()) ||
            !grant.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()) || !authorizationOpen ||
            securityBlocked || requiresFreshOnlineGrant
        ) {
            readAvailableStorage { invalidateEntity(row) }
            return@withLock null
        }
        OfflineSnapshot(
            allowlistedPayload = decoded.payload,
            lastUpdatedEpochMillis = decoded.lastUpdatedEpochMillis,
            stale = age >= decoded.freshnessMillis,
        )
    }

    /** Purge is best-effort; access is denied as soon as a snapshot is logically expired. */
    suspend fun purgeExpired() = mutex.withLock { purgeExpiredLocked() }

    private suspend fun purgeExpiredLocked() = requireAvailableStorage {
        val now = time.elapsedRealtimeMillis()
        val currentBootCount = time.bootCount()
        for (row in database.envelopes().all()) {
            val expiredOrCorrupt = try {
                val decoded = decodeSnapshot(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, aad(row.opaqueStorageKey)))
                val age = now - decoded.downloadedElapsedRealtimeMillis
                currentBootCount == null || decoded.downloadedBootCount != currentBootCount ||
                    age < 0 || age >= MAX_RETENTION_MILLIS
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                true
            }
            if (expiredOrCorrupt) invalidateEntity(row)
        }
        for (row in database.grants().all()) {
            if (row.opaqueContextKey == DURABLE_BLOCK_KEY) continue
            val expiredOrCorrupt = try {
                val decoded = decodeGrant(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, grantAad(row.opaqueContextKey)))
                val age = now - decoded.anchor.capturedElapsedRealtimeMillis
                currentBootCount == null || decoded.anchor.bootCount != currentBootCount ||
                    age < 0 || now >= decoded.anchor.expiresElapsedRealtimeMillis ||
                    decoded.anchor.expiresElapsedRealtimeMillis - decoded.anchor.capturedElapsedRealtimeMillis > MAX_OFFLINE_MILLIS
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                true
            }
            if (expiredOrCorrupt) invalidateGrantEntity(row)
        }
    }

    /** Call for logout, account/context change, app startup and reconnect before exposing local data. */
    suspend fun invalidateAll() = mutex.withLock {
        closeAuthorizationLocked()
        securityBlocked = true
        persistDurableBlockMarker()
        var keyDeletionSucceeded = true
        // The provider enumerates this installation's offline aliases even when Room cannot read rows.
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
        val accepted = restoreStoredGrantLocked(partition.context) ?: throw OfflineGrantRejectedException()
        val grant = accepted.verified
        if (!grant.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount())) throw OfflineGrantRejectedException()
        activeGrant = grant
        authorizationOpen = true
    }

    private suspend fun restoreStoredGrantLocked(expectedContext: OfflineContext): AcceptedOfflineGrant? {
        if (securityBlocked || durableBlockPresent()) return null
        val contextTag = readAvailableStorage { grantStorageKey(expectedContext) } ?: return null
        val row = readAvailableStorage { database.grants().find(contextTag) } ?: return null
        return try {
            val stored = decodeGrant(keys.decryptRecord(row.keyAlias, row.nonce, row.ciphertext, grantAad(contextTag)))
            if (!stored.contextCanonical.contentEquals(expectedContext.canonical())) {
                readAvailableStorage { invalidateGrantEntity(row) }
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
            AcceptedOfflineGrant(stored.compactJws, stored.trustedJwks, verified)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            readAvailableStorage { invalidateGrantEntity(row) }
            null
        }
    }

    private fun blockForStorageFailure() {
        closeAuthorizationLocked()
        securityBlocked = true
    }

    private suspend fun persistDurableBlockMarker() = withContext(NonCancellable) {
        val independentMarkerWritten = try {
            denialMarker.block()
            true
        } catch (_: Exception) {
            false
        }
        try {
            database.withTransaction {
                database.grants().upsert(
                    OfflineGrantEntity(DURABLE_BLOCK_KEY, "", ByteArray(0), ByteArray(0)),
                )
            }
        } catch (_: Exception) {
            blockForStorageFailure()
            // Room is unavailable. Revoke access to every retained grant and snapshot through
            // their Keystore keys, without relying on a Room read or changing device identity.
            try {
                keys.deleteAllRecordKeys()
            } catch (_: Exception) {
                throw OfflinePersistenceUnavailableException()
            }
            throw OfflinePersistenceUnavailableException()
        }
        if (!independentMarkerWritten) {
            blockForStorageFailure()
            throw OfflinePersistenceUnavailableException()
        }
    }

    private suspend fun denyAfterStorageFailureLocked() {
        blockForStorageFailure()
        try {
            persistDurableBlockMarker()
        } catch (_: OfflinePersistenceUnavailableException) {
            // The storage operation still fails closed after persistence and key fallback were attempted.
        }
    }

    private suspend fun <T> requireAvailableStorage(operation: suspend () -> T): T = try {
        operation()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        denyAfterStorageFailureLocked()
        throw OfflinePersistenceUnavailableException()
    }

    private suspend fun <T> readAvailableStorage(operation: suspend () -> T): T? = try {
        requireAvailableStorage(operation)
    } catch (_: OfflinePersistenceUnavailableException) {
        null
    }

    private suspend fun durableBlockPresent(): Boolean = readAvailableStorage {
        denialMarker.isPresent() || database.grants().find(DURABLE_BLOCK_KEY) != null
    } ?: true

    private suspend fun invalidateOneLocked(partition: OfflinePartition) {
        val tag = keys.opaquePartitionTag(partition.canonical())
        val row = database.envelopes().find(tag) ?: return
        invalidateEntity(row)
    }

    private suspend fun invalidateGrantLocked(context: OfflineContext) {
        val row = database.grants().find(grantStorageKey(context)) ?: return
        invalidateGrantEntity(row)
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
    }
}
