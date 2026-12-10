package com.wokant.luminostudy.offline

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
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
import android.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Uses only test-APK bindings; the production component stays fail-closed. */
@RunWith(AndroidJUnit4::class)
@HiltAndroidTest
@UninstallModules(OfflinePersistenceModule::class, AuthModule::class)
class OfflineColdStartHiltTest {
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
        assertTrue("Hardware-backed Keystore is required", keyStore.isDeviceKeyHardwareBacked())
        val selectedSigner = requireNotNull(signer)
        val now = System.currentTimeMillis()
        val generation = snapshotStore.captureWriteGeneration()
        val jws = selectedSigner.issue(fixtureContext, now / 1000L)
        snapshotStore.acceptAndStoreGrant(jws, fixtureContext, generation)

        val subjects = OfflinePartition(fixtureContext, OfflineModule.SUBJECTS)
        val schedule = OfflinePartition(fixtureContext, OfflineModule.SCHEDULE)
        assertTrue(snapshotStore.activateFromStoredGrant(subjects))
        snapshotStore.save(subjects, OfflineAcademicSnapshotCodec.encodeSubjects(ColdStartFixture.subjects()), now)
        assertTrue(snapshotStore.activateFromStoredGrant(schedule))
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
    }

    @Test
    fun coldStartMainActivityReadsAuthorizedEncryptedSnapshots() {
        assertEquals("relaunch", phase)
        assertTrue("Hardware-backed Keystore must remain available after process restart", keyStore.isDeviceKeyHardwareBacked())
        runBlocking {
            assertNotNull("The signed grant must survive process death and verify with the test JWKS", snapshotStore.restoreStoredGrant(fixtureContext))
            val subjects = OfflinePartition(fixtureContext, OfflineModule.SUBJECTS)
            val schedule = OfflinePartition(fixtureContext, OfflineModule.SCHEDULE)
            assertTrue(snapshotStore.activateFromStoredGrant(subjects))
            assertTrue(snapshotStore.activateFromStoredGrant(schedule))
            assertEquals(2, database.envelopes().all().size)
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var relaunchedAppPid = 0
            scenario.onActivity {
                assertEquals("com.wokant.luminostudy.dev.sp02physical", it.packageName)
                relaunchedAppPid = android.os.Process.myPid()
            }
            check(relaunchedAppPid > 0)
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                putInt("ls_sp02_05_app_process_pid", relaunchedAppPid)
            })
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val subjectLabel = appString(R.string.nav_subjects, "Subjects", "Asignaturas")
            val scheduleLabel = appString(R.string.nav_schedule, "Schedule", "Horario")
            waitForText(automation, subjectLabel)
            check(clickText(automation, subjectLabel)) { "Subjects navigation was not accessible" }
            waitForText(automation, ColdStartFixture.SUBJECT_NAME)
            waitForAnyText(automation, "Saved information", "Información guardada")

            check(clickText(automation, scheduleLabel)) { "Schedule navigation was not accessible" }
            val previousDayLabel = appString(R.string.schedule_previous_day, "Previous day", "Día anterior")
            val previousDaysToMonday = (java.time.LocalDate.now().dayOfWeek.value - 1 + 7) % 7
            repeat(previousDaysToMonday) {
                check(clickDescription(automation, previousDayLabel)) { "Previous-day control was not accessible" }
                SystemClock.sleep(150)
            }
            waitForAnyText(automation, "Monday", "Lunes")
            waitForText(automation, ColdStartFixture.SUBJECT_NAME)
            waitForAnyText(automation, "Saved information", "Información guardada")
            val screenshot = checkNotNull(automation.takeScreenshot()) { "The app UI screenshot could not be captured" }
            FileOutputStream(screenshotFile()).use { output ->
                check(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
            }
        }
    }

    @Test
    fun absentGrantAndKeyFailClosed() = runBlocking {
        assertEquals("empty", phase)
        assertNull(snapshotStore.restoreStoredGrant(fixtureContext))
        assertFalse(snapshotStore.activateFromStoredGrant(OfflinePartition(fixtureContext, OfflineModule.SUBJECTS)))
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
        assertTrue(localStore.activateFromStoredGrant(partition))
        localStore.save(partition, OfflineAcademicSnapshotCodec.encodeSubjects(ColdStartFixture.subjects()), System.currentTimeMillis())

        database.grants().all().forEach { keyStore.deleteRecordKey(it.keyAlias) }
        database.envelopes().all().forEach { keyStore.deleteRecordKey(it.keyAlias) }

        assertNull(localStore.restoreStoredGrant(context))
        assertFalse(localStore.activateFromStoredGrant(partition))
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
    object TestBindings {
        @Provides
        @Singleton
        fun offlineGrantCoordinator(): OfflineGrantCoordinator = DisabledOfflineGrantCoordinator()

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
        fun timeSource(@ApplicationContext context: Context): OfflineTimeSource = AndroidOfflineTimeSource(context)

        @Provides
        @Singleton
        fun grantVerifier(source: OfflineTrustedJwksSource) = OfflineGrantVerifier(source)

        @Provides
        @Singleton
        fun snapshotStore(
            db: OfflinePersistenceDatabase,
            keys: AndroidOfflineKeyStore,
            time: OfflineTimeSource,
            verifier: OfflineGrantVerifier,
        ) = OfflineSnapshotStore(db, keys, time, verifier, TestOfflineDenialMarker())

        @Provides
        @Singleton
        fun offlineContextResolver(store: OfflineSnapshotStore): OfflineAcademicContextResolver =
            OfflineAcademicContextResolver { request ->
                val context = ColdStartFixture.context(InstrumentationRegistry.getArguments().getString("runId").orEmpty())
                context.takeIf {
                    request.schoolId == it.institutionId && store.restoreStoredGrant(it) != null
                }
            }

        @Provides
        @Singleton
        fun authRepository(store: OfflineSnapshotStore): AuthRepository =
            ColdStartAuthRepository(store, ColdStartFixture.context(InstrumentationRegistry.getArguments().getString("runId").orEmpty()))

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

    private fun waitForAnyText(automation: android.app.UiAutomation, vararg values: String) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            val root = automation.rootInActiveWindow
            if (values.any { findSubstring(root, it) != null }) return
            SystemClock.sleep(100)
        }
        error("Expected offline status label was not visible")
    }

    private fun clickText(automation: android.app.UiAutomation, value: String): Boolean {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            val node = findText(automation.rootInActiveWindow, value)
            var target = node
            while (target != null) {
                if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                target = target.parent
            }
            SystemClock.sleep(100)
        }
        return false
    }

    private fun clickDescription(automation: android.app.UiAutomation, value: String): Boolean {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            var target = findDescription(automation.rootInActiveWindow, value)
            while (target != null) {
                if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                target = target.parent
            }
            SystemClock.sleep(100)
        }
        return false
    }

    private fun findText(node: AccessibilityNodeInfo?, value: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString() == value && node.isVisibleToUser) return node
        for (index in 0 until node.childCount) {
            findText(node.getChild(index), value)?.let { return it }
        }
        return null
    }

    private fun findDescription(node: AccessibilityNodeInfo?, value: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.contentDescription?.toString() == value && node.isVisibleToUser) return node
        for (index in 0 until node.childCount) {
            findDescription(node.getChild(index), value)?.let { return it }
        }
        return null
    }

    private fun findSubstring(node: AccessibilityNodeInfo?, value: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.text?.toString()?.contains(value, ignoreCase = true) == true && node.isVisibleToUser) return node
        for (index in 0 until node.childCount) {
            findSubstring(node.getChild(index), value)?.let { return it }
        }
        return null
    }

    companion object {
        private fun databaseName(): String = "ls-sp02-05-cold-start-${InstrumentationRegistry.getArguments().getString("runId").orEmpty()}.db"
    }
}

private class ColdStartAuthRepository(
    private val store: OfflineSnapshotStore,
    private val context: OfflineContext,
) : AuthRepository {
    private val mutableSession = MutableStateFlow<SessionUser?>(null)
    override val session: StateFlow<SessionUser?> = mutableSession

    override suspend fun restoreSession(): SessionUser? {
        if (store.restoreStoredGrant(context) == null) return null
        return user().also { mutableSession.value = it }
    }

    override suspend fun login(email: String, password: String): SessionUser = error("Offline test auth cannot log in")
    override suspend fun refreshProfile(): SessionUser = error("Offline test auth cannot refresh without network")
    override suspend fun logout(): LogoutOutcome {
        mutableSession.value = null
        store.invalidateAll()
        return LogoutOutcome.REMOTE_REVOCATION_CONFIRMED
    }
    override suspend fun logoutAll(): Boolean = logout() == LogoutOutcome.REMOTE_REVOCATION_CONFIRMED

    private fun user() = SessionUser(
        id = context.userId,
        email = "synthetic.coldstart@offline.test",
        firstName = "Synthetic",
        lastName = "Student",
        memberships = listOf(SchoolMembership(context.institutionId, "Synthetic Institution", setOf(MobileRole.STUDENT))),
    )
}

private object ColdStartFixture {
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

private class SyntheticGrantSigner {
    private val pair: KeyPair = KeyPairGenerator.getInstance("EC")
        .apply { initialize(ECGenParameterSpec("secp256r1")) }
        .generateKeyPair()
    private val publicKey = pair.public as ECPublicKey
    private val kid = base64Url(MessageDigest.getInstance("SHA-256").digest(pair.public.encoded))
    val jwk = OfflinePublicJwk(kid, "EC", "P-256", base64Url(fixed(publicKey.w.affineX)), base64Url(fixed(publicKey.w.affineY)))

    fun issue(context: OfflineContext, issuedAtSeconds: Long): String {
        val header = base64Url("""{"alg":"ES256","kid":"$kid","typ":"lumino-offline-grant+jwt"}""".toByteArray())
        val modules = """{"module":"subjects","methods":["GET"],"filters":{}},{"module":"schedule","methods":["GET"],"filters":{}}"""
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
