package com.wokant.luminostudy.offline

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
class OfflinePersistenceInstrumentedTest {
    private lateinit var database: OfflinePersistenceDatabase
    private lateinit var provider: TestCryptoKeyProvider
    private lateinit var time: MutableOfflineTime
    private lateinit var store: OfflineSnapshotStore
    private lateinit var context: OfflineContext
    private lateinit var partition: OfflinePartition
    private lateinit var grantSigner: TestGrantSigner

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(app, OfflinePersistenceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        provider = TestCryptoKeyProvider()
        time = MutableOfflineTime()
        grantSigner = TestGrantSigner()
        val jwksSource = OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }
        store = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(jwksSource))
        context = testContext()
        partition = OfflinePartition(context, OfflineModule.GRADES)
    }

    @After
    fun tearDown() = runBlocking {
        runCatching { store.invalidateAll() }
        database.close()
    }

    @Test
    fun signedGrantAndSnapshotAreEncryptedAndContextBound() = runBlocking {
        val grant = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        val canary = "SYNTHETIC_ACADEMIC_CANARY".toByteArray()
        store.save(partition, canary, time.wallClockMillis())

        val row = database.envelopes().all().single()
        val encodedAtRest = (row.nonce + row.ciphertext).toString(Charsets.ISO_8859_1)
        assertFalse(encodedAtRest.contains("SYNTHETIC_ACADEMIC_CANARY"))
        assertFalse(row.opaqueStorageKey.contains(context.institutionId))
        assertFalse(row.opaqueStorageKey.contains(context.studentId))
        assertTrue(provider.containsKey(row.keyAlias))
        assertArrayEquals(canary, store.read(partition)?.allowlistedPayload)

        val otherPeriod = OfflinePartition(context, OfflineModule.GRADES, "123e4567-e89b-42d3-a456-426614174001")
        assertNull(store.read(otherPeriod))
    }

    @Test
    fun verifiedGrantCannotBePubliclyConstructedOrCopied() {
        assertFalse(VerifiedOfflineGrant::class.java.methods.any { it.name == "copy" })
        assertFalse(OfflineSnapshotStore::class.java.methods.any { method ->
            method.name == "openAuthorization" ||
                method.parameterTypes.contains(VerifiedOfflineGrant::class.java)
        })
    }

    @Test
    fun grantAndSnapshotExpirationsAreIndependentAndCannotBeExtended() = runBlocking {
        val grant = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "GRADE_CANARY".toByteArray(), time.wallClockMillis())

        time.advance(16 * 60 * 1000L)
        val stale = store.read(partition)
        assertNotNull(stale)
        assertTrue(stale!!.stale)

        time.advance(8 * 60 * 60 * 1000L)
        assertNull(store.read(partition))

        time.advance(7 * 24 * 60 * 60 * 1000L)
        val renewedOnline = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        assertNull(store.read(partition))
        assertTrue(database.envelopes().all().isEmpty())
    }

    @Test
    fun unauthorizedAndForbiddenResponsesCloseCacheAndInvalidateCorrectScope() = runBlocking {
        val grant = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "AUTHORIZED_CANARY".toByteArray(), time.wallClockMillis())

        store.blockAfterUnauthorized()
        assertNull(store.read(partition))
        assertNull(store.read(partition))
        assertNotNull(store.restoreStoredGrant(context))
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.activateAfterVerifiedContext(partition) }
        }
        val refreshed = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        assertNotNull(store.read(partition))

        store.invalidateForbidden(partition)
        assertNull(store.read(partition))
        assertTrue(database.envelopes().all().isEmpty())
        assertTrue(database.grants().all().isEmpty())
    }

    @Test
    fun logoutInvalidatesKeysBeforeRemovingRowsAndLateWritesAreFenced() = runBlocking {
        val grant = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        val generation = store.captureWriteGeneration()
        store.save(partition, "PRE_LOGOUT_CANARY".toByteArray(), time.wallClockMillis(), generation)
        val previousAlias = database.envelopes().all().single().keyAlias

        store.blockAfterContextChange()
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.save(partition, "LATE_CANARY".toByteArray(), time.wallClockMillis(), generation) }
        }
        store.invalidateAll()
        assertFalse(provider.containsKey(previousAlias))
        assertTrue(database.envelopes().all().isEmpty())
        assertTrue(database.grants().all().isEmpty())
        assertNull(store.restoreStoredGrant(context))
    }

    @Test
    fun tamperedCiphertextFailsClosedAndRemovesThePartition() = runBlocking {
        val grant = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "TAMPER_CANARY".toByteArray(), time.wallClockMillis())
        val row = database.envelopes().all().single()
        val damaged = row.ciphertext.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 0x01).toByte() }
        database.envelopes().upsert(row.copy(ciphertext = damaged))

        assertNull(store.read(partition))
        assertTrue(database.envelopes().all().isEmpty())
        assertFalse(provider.containsKey(row.keyAlias))
    }

    @Test
    fun isolatedRecordKeyLossFailsClosedAndPurgesOnlyThatSnapshot() = runBlocking {
        acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "KEY_LOSS_CANARY".toByteArray(), time.wallClockMillis())
        val row = database.envelopes().all().single()

        provider.loseKeyForTest(row.keyAlias)

        assertNull(store.read(partition))
        assertTrue(database.envelopes().all().isEmpty())
        assertFalse(provider.containsKey(row.keyAlias))
    }

    @Test
    fun concurrentReadsWritesAndAuthorizationInvalidationRemainPartitioned() = runBlocking {
        acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "INITIAL_CANARY".toByteArray(), time.wallClockMillis())

        val results = coroutineScope {
            val start = CompletableDeferred<Unit>()
            val operations = (0 until 16).map { index ->
                async(Dispatchers.IO) {
                    start.await()
                    if (index % 2 == 0) {
                        store.read(partition)
                    } else {
                        store.save(partition, "CONCURRENT_$index".toByteArray(), time.wallClockMillis())
                    }
                }
            }
            start.complete(Unit)
            operations.awaitAll()
        }
        assertEquals(16, results.size)
        assertEquals(1, database.envelopes().all().size)
        val allowedPayloads = (listOf("INITIAL_CANARY") + (1 until 16 step 2).map { "CONCURRENT_$it" })
            .map { it.toByteArray() }
        assertTrue(allowedPayloads.any { it.contentEquals(store.read(partition)?.allowlistedPayload) })

        val staleGeneration = store.captureWriteGeneration()
        val writes = coroutineScope {
            val start = CompletableDeferred<Unit>()
            val operations = (0 until 8).map { index ->
                async(Dispatchers.IO) {
                    start.await()
                    runCatching {
                        store.save(
                            partition,
                            "LATE_$index".toByteArray(),
                            time.wallClockMillis(),
                            staleGeneration,
                        )
                    }
                }
            }
            start.complete(Unit)
            store.blockAfterContextChange()
            operations.awaitAll()
        }
        assertTrue(writes.all { it.isFailure })
        assertNull(store.read(partition))
    }

    @Test
    fun backupRulesExcludeOfflineDatabaseAndCopiedDatabaseWithoutKeystoreCannotRestore() = runBlocking {
        assertDatabaseExcluded(R.xml.backup_rules, "full-backup-content")
        assertDatabaseExcluded(R.xml.data_extraction_rules, "cloud-backup")
        assertDatabaseExcluded(R.xml.data_extraction_rules, "device-transfer")

        val app = ApplicationProvider.getApplicationContext<Context>()
        val sourceName = "offline-source-${UUID.randomUUID()}"
        val restoredName = "offline-restored-${UUID.randomUUID()}"
        val sourceSigner = TestGrantSigner()
        val trustedSource = OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(sourceSigner.jwk))
        }
        val sourceKeys = TestCryptoKeyProvider()
        val sourceDatabase = Room.databaseBuilder(app, OfflinePersistenceDatabase::class.java, sourceName).build()
        val sourceStore = OfflineSnapshotStore(
            sourceDatabase,
            sourceKeys,
            time,
            OfflineGrantVerifier(trustedSource),
        )
        var restoredDatabase: OfflinePersistenceDatabase? = null
        try {
            val grant = sourceSigner.issue(context, partition.module, time.wallClockMillis() / 1000)
            sourceStore.acceptAndStoreGrant(grant, context)
            sourceStore.activateAfterVerifiedContext(partition)
            sourceStore.save(partition, "RESTORE_CANARY".toByteArray(), time.wallClockMillis())
            sourceDatabase.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").close()
            sourceDatabase.close()

            val restoredFile = app.getDatabasePath(restoredName)
            app.getDatabasePath(sourceName).copyTo(restoredFile, overwrite = true)
            restoredDatabase = Room.databaseBuilder(app, OfflinePersistenceDatabase::class.java, restoredName).build()
            val storeWithoutDeviceKeys = OfflineSnapshotStore(
                restoredDatabase,
                TestCryptoKeyProvider(),
                time,
                OfflineGrantVerifier(trustedSource),
            )

            assertNull(storeWithoutDeviceKeys.restoreStoredGrant(context))
            assertFalse(storeWithoutDeviceKeys.activateFromStoredGrant(partition))
            assertNull(storeWithoutDeviceKeys.read(partition))
            val restoredRowBytes = restoredFile.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(restoredRowBytes.contains("RESTORE_CANARY"))
        } finally {
            runCatching { sourceStore.invalidateAll() }
            sourceDatabase.close()
            restoredDatabase?.close()
            app.deleteDatabase(sourceName)
            app.deleteDatabase(restoredName)
        }
    }

    @Test
    fun corruptedDatabaseFailsClosedAsStorageUnavailable() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val databaseName = "offline-corrupt-${UUID.randomUUID()}"
        val signer = TestGrantSigner()
        val trustedSource = OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(signer.jwk))
        }
        val keys = TestCryptoKeyProvider()
        val initialDatabase = Room.databaseBuilder(app, OfflinePersistenceDatabase::class.java, databaseName).build()
        val initialStore = OfflineSnapshotStore(initialDatabase, keys, time, OfflineGrantVerifier(trustedSource))
        var corruptedDatabase: OfflinePersistenceDatabase? = null
        try {
            val grant = signer.issue(context, partition.module, time.wallClockMillis() / 1000)
            initialStore.acceptAndStoreGrant(grant, context)
            initialStore.activateAfterVerifiedContext(partition)
            initialStore.save(partition, "DB_CORRUPTION_CANARY".toByteArray(), time.wallClockMillis())
            initialDatabase.close()

            val databaseFile = app.getDatabasePath(databaseName)
            RandomAccessFile(databaseFile, "rw").use { file ->
                file.seek(16L)
                file.writeByte(0)
                file.writeByte(0)
            }
            File("${databaseFile.path}-wal").delete()
            File("${databaseFile.path}-shm").delete()
            corruptedDatabase = Room.databaseBuilder(app, OfflinePersistenceDatabase::class.java, databaseName).build()
            val corruptedStore = OfflineSnapshotStore(corruptedDatabase, keys, time, OfflineGrantVerifier(trustedSource))

            val purge = runCatching { corruptedStore.purgeExpired() }
            assertTrue(purge.isSuccess || purge.exceptionOrNull() is OfflinePersistenceUnavailableException)
            val activation = runCatching { corruptedStore.activateAfterVerifiedContext(partition) }
            assertTrue(
                activation.exceptionOrNull() is OfflineGrantRejectedException ||
                    activation.exceptionOrNull() is OfflinePersistenceUnavailableException,
            )
            assertNull(runCatching { corruptedStore.read(partition) }.getOrNull())
            assertFalse(databaseFile.readBytes().toString(Charsets.ISO_8859_1).contains("DB_CORRUPTION_CANARY"))
        } finally {
            runCatching { initialStore.invalidateAll() }
            initialDatabase.close()
            corruptedDatabase?.close()
            app.deleteDatabase(databaseName)
        }
        Unit
    }

    private fun assertDatabaseExcluded(resourceId: Int, expectedParent: String) {
        val parser = ApplicationProvider.getApplicationContext<Context>().resources.getXml(resourceId)
        var parent = ""
        var excluded = false
        try {
            while (parser.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    if (parser.name == "exclude" && parent == expectedParent &&
                        parser.getAttributeValue(null, "domain") == "database" &&
                        parser.getAttributeValue(null, "path") == "."
                    ) excluded = true else parent = parser.name
                }
                parser.next()
            }
        } finally {
            parser.close()
        }
        assertTrue("Offline database must be excluded from $expectedParent", excluded)
    }

    @Test
    fun clockRollbackAndRebootContinuityFailClosed() = runBlocking {
        val grant = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "CLOCK_CANARY".toByteArray(), time.wallClockMillis())
        // A post-reboot uptime can be greater than the captured uptime but still precede
        // the old deadline. It must not extend the grant or snapshot lease.
        time.boot += 1
        time.elapsed = 7 * 60 * 60 * 1000L + 20_000L
        assertNull(store.read(partition))
        assertNull(store.restoreStoredGrant(context))
        assertTrue(database.envelopes().all().isEmpty())
        assertTrue(database.grants().all().isEmpty())
    }

    @Test
    fun malformedSignatureUnknownKeyAndOverlongLeaseAreRejected() = runBlocking {
        val signer = grantSigner
        val issuedAt = time.wallClockMillis() / 1000
        val valid = signer.issue(context, partition.module, issuedAt)
        val altered = valid.dropLast(1) + if (valid.last() == 'A') 'B' else 'A'
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(altered, context) }
        }
        val untrustedSigner = TestGrantSigner()
        val selfSigned = untrustedSigner.issue(context, partition.module, issuedAt)
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(selfSigned, context) }
        }
        val extended = signer.issue(context, partition.module, issuedAt, durationSeconds = 8 * 60 * 60 + 1L)
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(extended, context) }
        }
        val otherContext = context.copy(institutionId = "123e4567-e89b-42d3-a456-426614174099")
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(valid, otherContext) }
        }
        val disabledVerifier = OfflineGrantVerifier(OfflineTrustedJwksSource { null })
        assertThrows(OfflineGrantRejectedException::class.java) {
            disabledVerifier.acceptOnline(valid, context, time.wallClockMillis(), time.elapsedRealtimeMillis(), time.boot)
        }
        Unit
    }

    private suspend fun acceptGrant(expected: OfflineContext, module: OfflineModule): AcceptedOfflineGrant {
        val compact = grantSigner.issue(expected, module, time.wallClockMillis() / 1000)
        return store.acceptAndStoreGrant(compact, expected)
    }

    private fun testContext() = OfflineContext(
        userId = "123e4567-e89b-42d3-a456-426614174000",
        sessionId = "123e4567-e89b-42d3-a456-426614174002",
        deviceThumbprint = b64(ByteArray(32) { 0x3a }),
        institutionId = "123e4567-e89b-42d3-a456-426614174003",
        role = "STUDENT",
        studentId = "123e4567-e89b-42d3-a456-426614174004",
        authVersion = 4,
        contextRevision = b64(ByteArray(32) { 0x5c }),
    )

    private class MutableOfflineTime : OfflineTimeSource {
        var wall = 1_800_000_000_000L
        var elapsed = 20_000L
        var boot = 7L
        override fun wallClockMillis() = wall
        override fun elapsedRealtimeMillis() = elapsed
        override fun bootCount() = boot
        fun advance(millis: Long) { wall += millis; elapsed += millis }
    }

    private class TestCryptoKeyProvider : OfflineCryptoKeyProvider {
        private val aesKeys = mutableMapOf<String, ByteArray>()
        private val indexKey = ByteArray(32) { 0x61 }
        fun loseKeyForTest(alias: String) { aesKeys.remove(alias) }
        override fun encryptNewRecord(plainText: ByteArray, aad: ByteArray): Pair<String, OfflineCiphertext> {
            val alias = "test-${UUID.randomUUID()}"
            val key = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
            aesKeys[alias] = key
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.updateAAD(aad)
            return alias to OfflineCiphertext(cipher.iv, cipher.doFinal(plainText))
        }
        override fun decryptRecord(alias: String, nonce: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray {
            val key = aesKeys[alias] ?: throw OfflinePersistenceUnavailableException()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(cipherText)
        }
        override fun opaquePartitionTag(canonicalPartition: ByteArray): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(indexKey, "HmacSHA256"))
            return b64(mac.doFinal(canonicalPartition))
        }
        override fun deleteRecordKey(alias: String) { aesKeys.remove(alias) }
        override fun deleteAllOfflineKeys() { aesKeys.clear() }
        fun containsKey(alias: String) = aesKeys.containsKey(alias)
    }

    private class TestGrantSigner {
        private val pair: KeyPair = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        private val public = pair.public as ECPublicKey
        private val x = b64(fixed(public.w.affineX))
        private val y = b64(fixed(public.w.affineY))
        private val kid = b64(MessageDigest.getInstance("SHA-256").digest(public.encoded))
        val jwk = OfflinePublicJwk(kid, "EC", "P-256", x, y)

        fun issue(
            context: OfflineContext,
            module: OfflineModule,
            iat: Long,
            durationSeconds: Long = 8 * 60 * 60,
        ): String {
            val header = b64("{\"alg\":\"ES256\",\"kid\":\"$kid\",\"typ\":\"lumino-offline-grant+jwt\"}".toByteArray())
            val moduleJson = "{\"module\":\"${module.wireValue}\",\"methods\":[\"GET\"],\"filters\":{}}"
            val payload = """{"iss":"lumino-backend","aud":"lumino-mobile-offline","v":1,"jti":"${UUID.randomUUID()}","iat":$iat,"nbf":$iat,"exp":${iat + durationSeconds},"sub":"${context.userId}","sid":"${context.sessionId}","cnf":{"jkt":"${context.deviceThumbprint}"},"schoolId":"${context.institutionId}","role":"STUDENT","studentId":"${context.studentId}","authVersion":${context.authVersion},"contextRevision":"${context.contextRevision}","modules":[$moduleJson],"scope":"READ_ONLY_LOCAL"}"""
            val encodedPayload = b64(payload.toByteArray())
            val input = "$header.$encodedPayload"
            val signer = Signature.getInstance("SHA256withECDSA")
            signer.initSign(pair.private)
            signer.update(input.toByteArray(Charsets.US_ASCII))
            return "$input.${b64(derToRaw(signer.sign()))}"
        }

        private fun derToRaw(der: ByteArray): ByteArray {
            var index = 2
            require(der[index++] == 0x02.toByte())
            val rSize = der[index++].toInt() and 0xff
            val r = der.copyOfRange(index, index + rSize); index += rSize
            require(der[index++] == 0x02.toByte())
            val sSize = der[index++].toInt() and 0xff
            val s = der.copyOfRange(index, index + sSize)
            fun part(value: ByteArray): ByteArray {
                val magnitude = value.dropWhile { it == 0.toByte() }.toByteArray()
                return ByteArray(32 - magnitude.size) + magnitude
            }
            return part(r) + part(s)
        }
    }

    private companion object {
        fun fixed(value: BigInteger): ByteArray {
            val bytes = value.toByteArray().let { if (it.size == 33 && it[0] == 0.toByte()) it.copyOfRange(1, 33) else it }
            return ByteArray(32 - bytes.size) + bytes
        }
        fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }
}
