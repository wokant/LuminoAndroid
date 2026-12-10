package com.wokant.luminostudy.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.view.accessibility.AccessibilityNodeInfo
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.MainActivity
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.data.security.RefreshTokenStore
import com.wokant.luminostudy.di.AuthModule
import com.wokant.luminostudy.di.OfflinePersistenceModule
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.studentdashboard.data.DisabledOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicYearNameDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherUserDto
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.KeyStore
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Uses only test-APK bindings; the production component stays fail-closed. */
@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(OfflinePersistenceModule::class, AuthModule::class)
internal class OfflineColdStartHiltTest {
    private val args = InstrumentationRegistry.getArguments()
    private val runId = args.getString("runId").orEmpty()
    private val phase = args.getString("coldStartPhase").orEmpty()
    private var diagnosticPhase = "test_setup"
    private val fixtureContext = ColdStartFixture.context(runId)
    private val signer = if (phase == "seed") SyntheticGrantSigner() else null

    @BindValue
    @JvmField
    val trustedJwksSource: OfflineTrustedJwksSource = OfflineTrustedJwksSource {
        val jwk = if (phase == "seed") {
            requireNotNull(signer).jwk
        } else {
            loadPublicJwkFixture()
        }
        TrustedOfflineJwks("androidTest-cold-start-v1", listOf(jwk))
    }

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @get:Rule
    val diagnosticWatcher = object : TestWatcher() {
        override fun starting(description: Description) {
            diagnosticPhase = "test_setup"
        }

        override fun failed(error: Throwable, description: Description) {
            val exceptionClass = when (error) {
                is AssertionError -> "AssertionError"
                is IOException -> "IOException"
                is IllegalArgumentException -> "IllegalArgumentException"
                is IllegalStateException -> "IllegalStateException"
                else -> "Exception"
            }
            val frame = error.stackTrace.firstOrNull {
                it.className.startsWith("com.wokant.luminostudy.")
            }?.let {
                JSONObject()
                    .put("class", it.className.take(160))
                    .put("method", it.methodName.take(100))
                    .put("line", it.lineNumber.takeIf { line -> line > 0 } ?: JSONObject.NULL)
            } ?: JSONObject.NULL
            val marker = JSONObject()
                .put("phase", diagnosticPhase)
                .put("exceptionClass", exceptionClass)
                .put("frame", frame)
            // Preserve only an allowlisted exception class and app frame, never the message or full stack.
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                putString("ls_sp02_05_failure", marker.toString())
            })
        }
    }

    @Inject lateinit var database: OfflinePersistenceDatabase

    @Inject lateinit var keyStore: AndroidOfflineKeyStore
    @Inject lateinit var fixtureKeys: ProcessFixtureKeys
    @Inject lateinit var marker: TestOfflineDenialMarker
    @Inject lateinit var fixtureAuth: ColdStartAuthRepository
    @Inject lateinit var snapshotStore: OfflineSnapshotStore
    @Inject lateinit var offlineContextResolver: OfflineAcademicContextResolver

    @Before
    fun injectBindings() {
        diagnosticPhase = "test_setup"
        if (phase == "seed") saveKeystoreAliasBaseline()
        hiltRule.inject()
        diagnosticPhase = "test_entered"
    }

    @Test
    fun seedEncryptedSnapshotsForProcessRestart() = runBlocking {
        assertEquals("seed", phase)
        if (!usesEmulatorFixture()) {
            assertTrue("Hardware-backed Keystore is required", keyStore.isDeviceKeyHardwareBacked())
        }
        val selectedSigner = requireNotNull(signer)
        val now = System.currentTimeMillis()
        val generation = snapshotStore.captureWriteGeneration()
        val jws = selectedSigner.issue(fixtureContext, now / 1000L)
        snapshotStore.acceptAndStoreGrant(jws, fixtureContext, generation)

        val subjects = OfflinePartition(fixtureContext, OfflineModule.SUBJECTS)
        val schedule = OfflinePartition(fixtureContext, OfflineModule.SCHEDULE)
        assertTrue(snapshotStore.activateAuthorizedPartition(subjects))
        snapshotStore.save(subjects, OfflineAcademicSnapshotCodec.encodeSubjects(ColdStartFixture.subjects()), now)
        assertTrue(snapshotStore.activateAuthorizedPartition(schedule))
        snapshotStore.save(schedule, OfflineAcademicSnapshotCodec.encodeSchedule(ColdStartFixture.schedule()), now)

        val rows = database.envelopes().all()
        assertEquals(2, rows.size)
        val dbBytes = databaseFile().readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(dbBytes.contains(ColdStartFixture.SUBJECT_NAME))
        assertFalse(dbBytes.contains(ColdStartFixture.SUBJECT_CODE))
        assertNotNull(snapshotStore.restoreStoredGrant(fixtureContext))

        val publicJwk = JSONObject()
            .put("kid", selectedSigner.jwk.kid)
            .put("x", selectedSigner.jwk.x)
            .put("y", selectedSigner.jwk.y)
        jwkFixtureFile().writeText(publicJwk.toString(), Charsets.UTF_8)
        if (usesEmulatorFixture()) {
            val original = encryptedRowsDigest()
            marker.failWrites = true
            fixtureKeys.failDeletion = true
            database.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER reject_fixture_denial BEFORE INSERT ON offline_grants
                WHEN NEW.opaqueContextKey = 'lumino-offline-authorization-blocked-v1'
                BEGIN SELECT RAISE(ABORT, 'synthetic write unavailable'); END
            """.trimIndent())
            try {
                assertTrue(runCatching { snapshotStore.blockAfterContextChange() }.exceptionOrNull() is OfflinePersistenceUnavailableException)
                assertFalse(snapshotStore.activateAuthorizedPartition(subjects))
                assertNull(snapshotStore.read(subjects))
                assertFalse(marker.isPresent())
                assertEquals(original, encryptedRowsDigest())
            } finally {
                database.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_fixture_denial")
                marker.failWrites = false
                fixtureKeys.failDeletion = false
            }
            check(digestFixtureFile().createNewFile())
            digestFixtureFile().writeText(original)
        }
        reportProcess()
    }

    @Test
    fun coldStartMainActivityBlocksSnapshotsUntilOnlineVerification() {
        assertEquals("relaunch", phase)
        if (!usesEmulatorFixture()) {
            assertTrue("Hardware-backed Keystore must remain available after process restart", keyStore.isDeviceKeyHardwareBacked())
        }
        runBlocking {
            if (usesEmulatorFixture()) assertEquals(digestFixtureFile().readText(), encryptedRowsDigest())
            assertNotNull("The signed grant must survive process death and verify with the test JWKS", snapshotStore.restoreStoredGrant(fixtureContext))
            val subjects = OfflinePartition(fixtureContext, OfflineModule.SUBJECTS)
            val schedule = OfflinePartition(fixtureContext, OfflineModule.SCHEDULE)
            assertFalse(snapshotStore.activateAuthorizedPartition(subjects))
            assertFalse(snapshotStore.activateAuthorizedPartition(schedule))
            assertNull(snapshotStore.read(subjects))
            assertNull(snapshotStore.read(schedule))
            assertEquals(2, database.envelopes().all().size)
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var relaunchedAppPid = 0
            scenario.onActivity {
                assertEquals(InstrumentationRegistry.getInstrumentation().targetContext.packageName, it.packageName)
                relaunchedAppPid = android.os.Process.myPid()
            }
            check(relaunchedAppPid > 0)
            reportProcess()
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            waitForText(automation, appString(R.string.connection_required_title, "You need an internet connection", "Necesitas conexión a internet"))
            waitForText(automation, InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.connection_required_message))
            waitForText(automation, appString(R.string.retry_connection, "Retry connection", "Reintentar conexión"))
            assertNull(findText(automation.rootInActiveWindow, ColdStartFixture.SUBJECT_NAME))
            val screenshot = checkNotNull(automation.takeScreenshot()) { "The app UI screenshot could not be captured" }
            FileOutputStream(screenshotFile()).use { output ->
                check(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
            }
            if (usesEmulatorFixture()) {
                restoreEmulatorConnection(automation)
                fixtureAuth.enableVerifiedResponse = true
                val retry = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.retry_connection)
                assertTrue(clickText(automation, retry))
                runBlocking {
                    kotlinx.coroutines.withTimeout(15_000) { fixtureAuth.grantRequested.await() }
                    val subjects = OfflinePartition(fixtureContext, OfflineModule.SUBJECTS)
                    assertFalse(snapshotStore.activateAuthorizedPartition(subjects))
                    assertNull(snapshotStore.read(subjects))
                    assertEquals(digestFixtureFile().readText(), encryptedRowsDigest())
                }
                fixtureAuth.completeGrantResponse.complete(Unit)
                val subjectsLabel = appString(R.string.nav_subjects, "Subjects", "Asignaturas")
                waitForText(automation, subjectsLabel)
                assertTrue(clickText(automation, subjectsLabel))
                waitForText(automation, ColdStartFixture.SUBJECT_NAME)
            }
        }
    }

    @Test
    fun absentGrantAndKeyFailClosed() = runBlocking {
        assertEquals("empty", phase)
        assertNull(snapshotStore.restoreStoredGrant(fixtureContext))
        assertFalse(snapshotStore.activateAuthorizedPartition(OfflinePartition(fixtureContext, OfflineModule.SUBJECTS)))
        assertNull(offlineContextResolver.currentFor(StudentDashboardContext(fixtureContext.institutionId)))
        assertTrue(database.envelopes().all().isEmpty())
        assertTrue(database.grants().all().isEmpty())
    }

    @Test
    fun missingAndroidKeystoreKeyFailsClosed() = runBlocking {
        val localSigner = SyntheticGrantSigner()
        val time = AndroidOfflineTimeSource(InstrumentationRegistry.getInstrumentation().targetContext)
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("androidTest-key-loss-v1", listOf(localSigner.jwk)) }
        val localStore = OfflineSnapshotStore(database, keyStore, time, OfflineGrantVerifier(source), TestOfflineDenialMarker())
        val context = ColdStartFixture.context(runId)
        val partition = OfflinePartition(context, OfflineModule.SUBJECTS)
        val generation = localStore.captureWriteGeneration()
        localStore.acceptAndStoreGrant(localSigner.issue(context, System.currentTimeMillis() / 1000L), context, generation)
        assertTrue(localStore.activateAuthorizedPartition(partition))
        localStore.save(partition, OfflineAcademicSnapshotCodec.encodeSubjects(ColdStartFixture.subjects()), System.currentTimeMillis())

        database.grants().all().forEach { keyStore.deleteRecordKey(it.keyAlias) }
        database.envelopes().all().forEach { keyStore.deleteRecordKey(it.keyAlias) }

        assertNull(localStore.restoreStoredGrant(context))
        assertFalse(localStore.activateAuthorizedPartition(partition))
        assertNull(localStore.read(partition))
    }

    @Test
    fun cleanupColdStartFixtureAndEncryptedRecords() = runBlocking {
        assertEquals("cleanup", phase)
        database.envelopes().all().forEach { keyStore.deleteRecordKey(it.keyAlias) }
        database.grants().all().forEach { keyStore.deleteRecordKey(it.keyAlias) }
        database.envelopes().deleteAll()
        database.grants().deleteAll()
        check(jwkFixtureFile().delete() || !jwkFixtureFile().exists())
        check(screenshotFile().delete() || !screenshotFile().exists())
        check(digestFixtureFile().delete() || !digestFixtureFile().exists())
        if (usesEmulatorFixture()) fixtureKeys.deleteAllOfflineKeys()
        val baseline = JSONObject(keystoreBaselineFile().readText(Charsets.UTF_8))
            .getJSONArray("aliases").let { array -> (0 until array.length()).map { array.getString(it) }.toSet() }
        check(baseline.all { it.startsWith("lumino.offline.") })
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val aliases = keyStore.aliases()
        val current = mutableListOf<String>()
        while (aliases.hasMoreElements()) {
            val alias = aliases.nextElement()
            if (alias.startsWith("lumino.offline.") && alias !in baseline) current += alias
        }
        current.forEach(keyStore::deleteEntry)
        check(current.none(keyStore::containsAlias))
        check(keystoreBaselineFile().delete() || !keystoreBaselineFile().exists())
        assertTrue(database.envelopes().all().isEmpty())
        assertTrue(database.grants().all().isEmpty())
    }

    @After
    fun closeTestDatabase() {
        runCatching { database.close() }
    }

    @Module
    @InstallIn(SingletonComponent::class)
    internal object TestBindings {
        @Provides
        @Singleton
        fun offlineGrantCoordinator(auth: ColdStartAuthRepository, store: OfflineSnapshotStore): OfflineGrantCoordinator {
            if (!usesEmulatorFixture()) return DisabledOfflineGrantCoordinator()
            return object : OfflineGrantCoordinator {
                override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean {
                    val context = auth.context
                    check(auth.session.value?.id == userId && userId == context.userId &&
                        schoolId == context.institutionId && role == MobileRole.STUDENT)
                    auth.grantRequested.complete(Unit)
                    auth.completeGrantResponse.await()
                    val signer = SyntheticGrantSigner()
                    val jwks = TrustedOfflineJwks("androidTest-cold-start-revalidated", listOf(signer.jwk))
                    store.acceptAndStoreIssuedGrant(
                        signer.issue(context, System.currentTimeMillis() / 1000), jwks,
                        userId, schoolId, role.name, context.deviceThumbprint,
                        setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE), store.captureWriteGeneration(),
                    )
                    return true
                }

                override fun clearContext() = Unit
            }
        }

        @Provides
        @Singleton
        fun refreshTokenStore(): RefreshTokenStore = object : RefreshTokenStore {
            override fun read(): String? = null
            override fun write(refreshToken: String) = Unit
            override fun clear() = Unit
        }

        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): OfflinePersistenceDatabase =
            Room.databaseBuilder(context, OfflinePersistenceDatabase::class.java, databaseName()).build()

        @Provides
        @Singleton
        fun keyStore() = AndroidOfflineKeyStore()

        @Provides
        @Singleton
        fun fixtureKeys(keys: AndroidOfflineKeyStore) = ProcessFixtureKeys(
            if (usesEmulatorFixture()) EmulatorProcessKeys(InstrumentationRegistry.getArguments().getString("runId").orEmpty())
            else keys,
        )

        @Provides
        @Singleton
        fun denialMarker() = TestOfflineDenialMarker()

        @Provides
        @Singleton
        fun timeSource(@ApplicationContext context: Context): OfflineTimeSource = AndroidOfflineTimeSource(context)

        @Provides
        @Singleton
        fun grantVerifier(source: OfflineTrustedJwksSource) = OfflineGrantVerifier(source)

        @Provides
        @Singleton
        fun snapshotStore(
            db: OfflinePersistenceDatabase,
            keys: ProcessFixtureKeys,
            time: OfflineTimeSource,
            verifier: OfflineGrantVerifier,
            marker: TestOfflineDenialMarker,
        ) = OfflineSnapshotStore(db, keys, time, verifier, marker)

        @Provides
        @Singleton
        fun offlineContextResolver(auth: ColdStartAuthRepository): OfflineAcademicContextResolver =
            if (!usesEmulatorFixture()) DisabledOfflineAcademicContextResolver()
            else OfflineAcademicContextResolver { request ->
                auth.context.takeIf { it.userId == auth.session.value?.id && it.institutionId == request.schoolId }
            }

        @Provides
        @Singleton
        fun fixtureAuth(
            @ApplicationContext context: Context,
            store: OfflineSnapshotStore,
        ) = ColdStartAuthRepository(context, store)

        @Provides
        @Singleton
        fun authRepository(auth: ColdStartAuthRepository): AuthRepository = auth

        @Provides
        @Singleton
        fun mobileContextStore(): MobileContextStore = object : MobileContextStore {
            override fun read(userId: String): MobileContext? {
                val context = ColdStartFixture.context(InstrumentationRegistry.getArguments().getString("runId").orEmpty())
                return context.takeIf { it.userId == userId }?.let { MobileContext(it.institutionId, MobileRole.STUDENT) }
            }
            override fun write(userId: String, context: MobileContext) = Unit
            override fun clear() = Unit
        }
    }

    private fun databaseFile(): File =
        InstrumentationRegistry.getInstrumentation().targetContext.getDatabasePath(databaseName())

    private fun jwkFixtureFile(): File = File(
        InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
        "ls-sp02-05-cold-start-${runId}-public-jwk.json",
    )

    private fun screenshotFile(): File = File(
        InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
        "ls-sp02-05-cold-start-${runId}-ui.png",
    )

    private fun digestFixtureFile(): File = File(
        InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
        "ls-sp02-05-cold-start-${runId}-ciphertext.sha256",
    )

    private suspend fun encryptedRowsDigest(): String {
        val grants = database.grants().all()
        val snapshots = database.envelopes().all().sortedBy { it.opaqueStorageKey }
        assertEquals(1, grants.size)
        assertEquals(2, snapshots.size)
        val digest = MessageDigest.getInstance("SHA-256")
        grants.forEach { digest.update(it.nonce); digest.update(it.ciphertext) }
        snapshots.forEach { digest.update(it.nonce); digest.update(it.ciphertext) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun reportProcess() {
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putInt("ls_sp02_05_app_process_pid", android.os.Process.myPid())
        })
    }

    private fun keystoreBaselineFile(): File = File(
        InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
        "ls-sp02-05-cold-start-${runId}-keystore-baseline.json",
    )

    private fun saveKeystoreAliasBaseline() {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val aliases = store.aliases().asSequence().filter { it.startsWith("lumino.offline.") }.sorted().toList()
        val json = JSONObject().put("aliases", org.json.JSONArray(aliases))
        check(!keystoreBaselineFile().exists())
        keystoreBaselineFile().writeText(json.toString(), Charsets.UTF_8)
    }

    private fun loadPublicJwkFixture(): OfflinePublicJwk {
        val fixture = JSONObject(jwkFixtureFile().readText(Charsets.UTF_8))
        val kid = fixture.getString("kid")
        val x = fixture.getString("x")
        val y = fixture.getString("y")
        require(kid.matches(Regex("^[A-Za-z0-9_-]{43}$")))
        require(x.matches(Regex("^[A-Za-z0-9_-]{43}$")) && y.matches(Regex("^[A-Za-z0-9_-]{43}$")))
        return OfflinePublicJwk(kid, "EC", "P-256", x, y)
    }

    private fun appString(resource: Int, english: String, spanish: String): String {
        val value = InstrumentationRegistry.getInstrumentation().targetContext.getString(resource)
        return if (value == english || value == spanish) value else english
    }

    private fun waitForText(automation: android.app.UiAutomation, vararg values: String) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (values.any { findText(automation.rootInActiveWindow, it) != null }) return
            SystemClock.sleep(100)
        }
        error("Expected allowlisted UI label was not visible")
    }

    private fun clickText(automation: android.app.UiAutomation, value: String): Boolean {
        var target = findText(automation.rootInActiveWindow, value)
        while (target != null) {
            if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            target = target.parent
        }
        return false
    }

    private fun restoreEmulatorConnection(automation: android.app.UiAutomation) {
        check(usesEmulatorFixture())
        for (command in listOf("cmd connectivity airplane-mode disable", "svc wifi enable")) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use {
                it.readBytes()
            }
        }
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (fixtureAuth.hasValidatedConnection()) return
            SystemClock.sleep(100)
        }
        error("The emulator did not restore its validated default network")
    }

    private fun findText(node: AccessibilityNodeInfo?, value: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == value && node.isVisibleToUser) return node
        for (index in 0 until node.childCount) {
            findText(node.getChild(index), value)?.let { return it }
        }
        return null
    }

    companion object {
        private fun databaseName(): String = "ls-sp02-05-cold-start-${InstrumentationRegistry.getArguments().getString("runId").orEmpty()}.db"
    }
}

private fun usesEmulatorFixture(): Boolean {
    if (InstrumentationRegistry.getArguments().getString("pixelProcessFixture") != "true") return false
    check(Build.HARDWARE == "ranchu")
    check(InstrumentationRegistry.getInstrumentation().targetContext.packageName ==
        "com.wokant.luminostudy.dev.sp02physical.ls0505")
    return true
}

internal class ProcessFixtureKeys(private val delegate: OfflineCryptoKeyProvider) : OfflineCryptoKeyProvider by delegate {
    var failDeletion = false

    override fun deleteAllRecordKeys() {
        if (failDeletion) throw OfflinePersistenceUnavailableException()
        delegate.deleteAllRecordKeys()
    }
}

/** Android Keystore aliases for the isolated instrumentation fixture on an emulator. */
internal class EmulatorProcessKeys(runId: String) : OfflineCryptoKeyProvider {
    init { require(runId.matches(Regex("^[a-f0-9]{32}$"))) }
    private val prefix = "lumino.androidTest.process.$runId."
    private val index = prefix + "index"
    private val recordPrefix = prefix + "record."
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    override fun encryptNewRecord(plainText: ByteArray, aad: ByteArray): Pair<String, OfflineCiphertext> {
        val alias = recordPrefix + UUID.randomUUID()
        val builder = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        val key = generate("AES", builder)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad)
        return alias to OfflineCiphertext(cipher.iv, cipher.doFinal(plainText))
    }

    override fun decryptRecord(alias: String, nonce: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray {
        require(alias.startsWith(recordPrefix))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, requireNotNull(key(alias)), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(cipherText)
    }

    override fun opaquePartitionTag(canonicalPartition: ByteArray): String {
        val key = key(index) ?: generate(
            "HmacSHA256", KeyGenParameterSpec.Builder(index, KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256),
        )
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return Base64.encodeToString(mac.doFinal(canonicalPartition), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    override fun deleteRecordKey(alias: String) {
        require(alias.startsWith(recordPrefix))
        store.deleteEntry(alias)
    }

    override fun deleteAllRecordKeys() =
        store.aliases().asSequence().filter { it.startsWith(recordPrefix) }.toList().forEach(store::deleteEntry)

    override fun deleteAllOfflineKeys() {
        deleteAllRecordKeys()
        store.deleteEntry(index)
    }

    private fun key(alias: String) = store.getKey(alias, null) as? SecretKey

    private fun generate(algorithm: String, parameters: KeyGenParameterSpec.Builder): SecretKey =
        KeyGenerator.getInstance(algorithm, "AndroidKeyStore").run {
            init(parameters.build())
            generateKey()
        }
}

internal class ColdStartAuthRepository(
    app: Context,
    private val store: OfflineSnapshotStore,
) : AuthRepository {
    val context = ColdStartFixture.context(InstrumentationRegistry.getArguments().getString("runId").orEmpty())
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val mutableSession = MutableStateFlow<SessionUser?>(null)
    override val session: StateFlow<SessionUser?> = mutableSession
    val grantRequested = CompletableDeferred<Unit>()
    val completeGrantResponse = CompletableDeferred<Unit>()
    @Volatile var enableVerifiedResponse = false

    fun hasValidatedConnection(): Boolean =
        connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    override suspend fun restoreSession(): SessionUser {
        if (!enableVerifiedResponse || !hasValidatedConnection()) {
            throw ApiFailure.Transport(IOException("Synthetic reconnect required"))
        }
        val user = SessionUser(
            id = context.userId,
            email = "",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership(context.institutionId, "Synthetic Institution", setOf(MobileRole.STUDENT))),
        )
        return user.also { mutableSession.value = it }
    }

    override suspend fun login(email: String, password: String): SessionUser = error("Offline test auth cannot log in")
    override suspend fun refreshProfile(): SessionUser = error("Offline test auth cannot refresh without network")
    override suspend fun logout(): LogoutOutcome {
        mutableSession.value = null
        store.invalidateAll()
        return LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
    }
    override suspend fun logoutAll(): Boolean = logout() == LogoutOutcome.REMOTE_REVOCATION_CONFIRMED

}

internal object ColdStartFixture {
    const val SUBJECT_NAME = "Synthetic Cold-start Mathematics"
    const val SUBJECT_CODE = "MAT-COLD"

    fun context(runId: String): OfflineContext {
        require(runId.matches(Regex("^[0-9a-f]{32}$")))
        fun id(suffix: String) = UUID.nameUUIDFromBytes("$runId:$suffix".toByteArray()).toString()
        fun digest(suffix: String) = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest("$runId:$suffix".toByteArray()),
            Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
        )
        return OfflineContext(
            userId = id("user"),
            sessionId = id("session"),
            deviceThumbprint = digest("device"),
            institutionId = id("institution"),
            role = "STUDENT",
            studentId = id("student"),
            authVersion = 1,
            contextRevision = digest("context"),
        )
    }

    fun subjects(): List<ApiStudentSubjectResponseDto> {
        val ids = ids()
        return listOf(
            ApiStudentSubjectResponseDto(
                id = ids.subject,
                name = SUBJECT_NAME,
                code = SUBJECT_CODE,
                assignmentId = ids.assignment,
                classroom = ApiStudentSubjectClassroomDto(ids.classroom, "9A", "Grade 9"),
                classroomId = ids.classroom,
                teacher = ApiStudentTeacherUserDto("Synthetic", "Teacher"),
                academicYear = ApiStudentAcademicYearNameDto(ids.year, "2026"),
            ),
        )
    }

    fun schedule(): List<ApiStudentScheduleDto> {
        val ids = ids()
        return listOf(
            ApiStudentScheduleDto(
                id = ids.schedule,
                dayOfWeek = 1.0,
                startsAt = "1970-01-01T08:00:00.000Z",
                endsAt = "1970-01-01T09:00:00.000Z",
                room = "9A",
                classroom = ApiStudentScheduleClassroomDto(ids.classroom, "9A"),
                teachingAssignment = ApiStudentScheduleTeachingAssignmentDto(
                    ids.assignment,
                    ApiStudentScheduleSubjectDto(ids.subject, SUBJECT_NAME),
                    ApiStudentTeacherDto(ApiStudentTeacherUserDto("Synthetic", "Teacher")),
                ),
            ),
        )
    }

    private data class FixtureIds(
        val subject: String,
        val assignment: String,
        val classroom: String,
        val year: String,
        val schedule: String,
    )

    private fun ids(): FixtureIds {
        val runId = InstrumentationRegistry.getArguments().getString("runId").orEmpty()
        fun id(suffix: String) = UUID.nameUUIDFromBytes("$runId:$suffix".toByteArray()).toString()
        return FixtureIds(id("subject"), id("assignment"), id("classroom"), id("year"), id("schedule"))
    }
}

internal class SyntheticGrantSigner {
    private val pair: KeyPair = KeyPairGenerator.getInstance("EC")
        .apply { initialize(ECGenParameterSpec("secp256r1")) }
        .generateKeyPair()
    private val publicKey = pair.public as ECPublicKey
    private val kid = base64Url(MessageDigest.getInstance("SHA-256").digest(pair.public.encoded))
    val jwk = OfflinePublicJwk(kid, "EC", "P-256", base64Url(fixed(publicKey.w.affineX)), base64Url(fixed(publicKey.w.affineY)))

    fun issue(context: OfflineContext, issuedAtSeconds: Long): String = issueWithModules(
        context,
        issuedAtSeconds,
        """{"module":"subjects","methods":["GET"],"filters":{}},{"module":"schedule","methods":["GET"],"filters":{}}""",
    )

    fun issueGrades(context: OfflineContext, periodId: String, issuedAtSeconds: Long): String = issueWithModules(
        context,
        issuedAtSeconds,
        """{"module":"grades","methods":["GET"],"filters":{"academicPeriodId":"$periodId"}}""",
    )

    fun issueAttendance(context: OfflineContext, periodId: String, issuedAtSeconds: Long): String = issueWithModules(
        context,
        issuedAtSeconds,
        """{"module":"attendance","methods":["GET"],"filters":{"academicPeriodId":"$periodId"}}""",
    )

    private fun issueWithModules(context: OfflineContext, issuedAtSeconds: Long, modules: String): String {
        val header = base64Url("""{"alg":"ES256","kid":"$kid","typ":"lumino-offline-grant+jwt"}""".toByteArray())
        val claims = """{"iss":"lumino-backend","aud":"lumino-mobile-offline","v":1,"jti":"${UUID.randomUUID()}","iat":$issuedAtSeconds,"nbf":$issuedAtSeconds,"exp":${issuedAtSeconds + 28_800},"sub":"${context.userId}","sid":"${context.sessionId}","cnf":{"jkt":"${context.deviceThumbprint}"},"schoolId":"${context.institutionId}","role":"STUDENT","studentId":"${context.studentId}","authVersion":${context.authVersion},"contextRevision":"${context.contextRevision}","modules":[$modules],"scope":"READ_ONLY_LOCAL"}"""
        val signingInput = "$header.${base64Url(claims.toByteArray())}"
        val derSignature = Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(signingInput.toByteArray(Charsets.US_ASCII))
            sign()
        }
        return "$signingInput.${base64Url(derToRaw(derSignature))}"
    }

    private fun derToRaw(der: ByteArray): ByteArray {
        var index = 3
        val rLength = der[index++].toInt() and 0xff
        val r = der.copyOfRange(index, index + rLength)
        index += rLength + 1
        val sLength = der[index++].toInt() and 0xff
        val s = der.copyOfRange(index, index + sLength)
        fun fixedPart(value: ByteArray): ByteArray {
            val positive = if (value.size > 32 && value[0] == 0.toByte()) value.copyOfRange(1, value.size) else value
            return ByteArray(32 - positive.size) + positive
        }
        return fixedPart(r) + fixedPart(s)
    }

    companion object {
        private fun base64Url(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        private fun fixed(value: BigInteger): ByteArray {
            val bytes = value.toByteArray().let { if (it.size == 33 && it[0] == 0.toByte()) it.copyOfRange(1, 33) else it }
            return ByteArray(32 - bytes.size) + bytes
        }
    }
}
