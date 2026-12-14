package com.wokant.luminostudy.offline

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Base64
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.R
import com.wokant.luminostudy.app.LuminoStudyApp
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.LogoutOutcome
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.MobileContextUiState
import com.wokant.luminostudy.auth.presentation.MobileContextViewModel
import com.wokant.luminostudy.auth.presentation.RolePortalScreen
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.network.ApiFailure
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.data.CachedAcademicYear
import com.wokant.luminostudy.studentdashboard.data.CachedClassroom
import com.wokant.luminostudy.studentdashboard.data.CachedSchedule
import com.wokant.luminostudy.studentdashboard.data.CachedScheduleEntry
import com.wokant.luminostudy.studentdashboard.data.CachedScheduleSubject
import com.wokant.luminostudy.studentdashboard.data.CachedSubject
import com.wokant.luminostudy.studentdashboard.data.CachedSubjects
import com.wokant.luminostudy.studentdashboard.data.CachedTeachingAssignment
import com.wokant.luminostudy.studentdashboard.data.GrantBoundOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.studentdashboard.data.remote.ConfiguredStudentDashboardApi
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleScreen
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsScreen
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.math.BigInteger
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Provider

private enum class LiveSubjectsSchedulePhase(val wireValue: String) {
    DIAGNOSTIC_SENTINEL("diagnostic_sentinel"),
    TEST_SETUP("test_setup"),
    TEST_ENTERED("test_entered"),
    JOIN_API_PATH_ASSERTION_ONE("join_api_path_assertion_one"),
    JOIN_API_PATH_ASSERTION_TWO("join_api_path_assertion_two"),
    INSTRUMENTATION_ARGUMENTS_READ("instrumentation_arguments_read"),
    BRIDGE_PORT_VALIDATED("bridge_port_validated"),
    RUN_ID_VALIDATED("run_id_validated"),
    BEFORE_BRIDGE_CONTEXT("before_bridge_context"),
    AFTER_BRIDGE_CONTEXT("after_bridge_context"),
    BEFORE_BRIDGE_HTTP_PROBE("before_bridge_http_probe"),
    AFTER_BRIDGE_HTTP_PROBE("after_bridge_http_probe"),
    BEFORE_BACKEND_HTTP_PROBE("before_backend_http_probe"),
    AFTER_BACKEND_HTTP_PROBE("after_backend_http_probe"),
    BEFORE_LOGIN("before_login"),
    AFTER_LOGIN("after_login"),
    BEFORE_AUTH_ME("before_auth_me"),
    AFTER_AUTH_ME("after_auth_me"),
    BEFORE_GRANT_ACCEPTANCE("before_grant_acceptance"),
    AFTER_GRANT_ACCEPTANCE("after_grant_acceptance"),
    BEFORE_SUBJECTS_200("before_subjects_200"),
    AFTER_SUBJECTS_200("after_subjects_200"),
    BEFORE_SCHEDULE_200("before_schedule_200"),
    AFTER_SCHEDULE_200("after_schedule_200"),
    BEFORE_ROOM_REOPEN("before_room_reopen"),
    AFTER_ROOM_REOPEN("after_room_reopen"),
    BEFORE_SUBJECTS_OFFLINE_READ("before_subjects_offline_read"),
    AFTER_SUBJECTS_OFFLINE_READ("after_subjects_offline_read"),
    BEFORE_SCHEDULE_OFFLINE_READ("before_schedule_offline_read"),
    AFTER_SCHEDULE_OFFLINE_READ("after_schedule_offline_read"),
    BEFORE_SUBJECTS_RECONNECT("before_subjects_reconnect"),
    AFTER_SUBJECTS_RECONNECT("after_subjects_reconnect"),
    BEFORE_SCHEDULE_RECONNECT("before_schedule_reconnect"),
    AFTER_SCHEDULE_RECONNECT("after_schedule_reconnect"),
    BEFORE_SCHEDULE_503("before_schedule_503"),
    AFTER_SCHEDULE_503_UI("after_schedule_503_ui"),
    AFTER_SCHEDULE_RETRY_200("after_schedule_retry_200"),
}

private fun joinApiPath(baseUrl: String, path: String): String =
    "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"

/** Focused real-Backend path. Bridge credentials are returned once into memory, never written to app storage. */
@RunWith(AndroidJUnit4::class)
class SubjectsScheduleBackendOfflineIntegrationTest {
    @get:Rule val compose = createComposeRule()
    private val events = CopyOnWriteArrayList<JSONObject>()
    private val phases = CopyOnWriteArrayList<String>()
    private val probeResults = CopyOnWriteArrayList<JSONObject>()
    private val transportEvents = CopyOnWriteArrayList<JSONObject>()
    private var sanitizedFailure: JSONObject? = null
    private var sanitizedProbeFailure: JSONObject? = null
    private var database: OfflinePersistenceDatabase? = null
    private var databaseFile: File? = null
    @Volatile private var currentPhase: String = "test_setup"

    @get:Rule
    val diagnosticWatcher: TestWatcher = object : TestWatcher() {
        override fun starting(description: Description) {
            currentPhase = "test_entered"
            mark(LiveSubjectsSchedulePhase.TEST_ENTERED)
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
                .put("phase", currentPhase.take(64))
                .put("exceptionClass", exceptionClass)
                .put("frame", frame)
            // Instrumentation status is captured by `am instrument`; never serialize the Throwable message/full stack.
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                putString("ls_sp02_05_failure", marker.toString())
            })
        }
    }

    @Test
    fun diagnosticCaptureSentinelFailure() {
        currentPhase = LiveSubjectsSchedulePhase.DIAGNOSTIC_SENTINEL.wireValue
        mark(LiveSubjectsSchedulePhase.DIAGNOSTIC_SENTINEL)
        throw AssertionError("synthetic diagnostic sentinel")
    }

    @Test
    fun coldStartBlocksAcademicUiAndRetryWaitsForFreshAuthorization() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.inMemoryDatabaseBuilder(app, OfflinePersistenceDatabase::class.java).build()
        database = room
        val keys = MemoryTestKeyProvider()
        val signer = TestGrantSigner()
        val jwks = TrustedOfflineJwks("synthetic-test-only", listOf(signer.jwk))
        val clock = object : OfflineTimeSource {
            override fun wallClockMillis() = 1_800_000_000_000L
            override fun elapsedRealtimeMillis() = 1_000_000L
            override fun bootCount() = 1L
        }
        fun id() = UUID.randomUUID().toString()
        val context = OfflineContext(id(), id(), b64(ByteArray(32) { 1 }), id(), "STUDENT", id(), 1, b64(ByteArray(32) { 2 }))
        val selected = MobileContext(context.institutionId, MobileRole.STUDENT)
        val subjects = OfflinePartition(context, OfflineModule.SUBJECTS)
        fun newStore() = OfflineSnapshotStore(
            room, keys, clock, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }), TestOfflineDenialMarker(),
        )
        val previous = newStore()
        previous.acceptAndStoreGrant(signer.issue(context, clock.wallClockMillis() / 1000), context, previous.captureWriteGeneration())
        previous.activateAfterVerifiedContext(subjects)
        val title = "Synthetic Persisted Subject"
        val classroom = CachedClassroom(id(), "Synthetic Classroom", null)
        val payload = CachedSubjects(listOf(CachedSubject(
            id(), title, null, id(), classroom, classroom.id, CachedAcademicYear(id(), "2026"),
        )))
        previous.save(subjects, Json.encodeToString(payload).encodeToByteArray(), clock.wallClockMillis())
        val restarted = newStore()
        val authAvailable = AtomicBoolean(false)
        val revalidationAvailable = AtomicBoolean(true)
        val grantRequested = CompletableDeferred<Unit>()
        val grantReply = CompletableDeferred<Unit>()
        val user = SessionUser(context.userId, "", "Synthetic", "Student", listOf(
            SchoolMembership(context.institutionId, "Synthetic School", setOf(MobileRole.STUDENT)),
        ))
        val auth = object : AuthRepository {
            override val session = MutableStateFlow<SessionUser?>(null)
            override suspend fun restoreSession(): SessionUser {
                if (!authAvailable.get()) throw ApiFailure.Transport(IOException("Synthetic offline startup"))
                session.value = user
                return user
            }
            override suspend fun login(email: String, password: String) = error("Use restore Retry")
            override suspend fun refreshProfile(): SessionUser {
                if (!revalidationAvailable.get()) throw ApiFailure.Transport(IOException("Synthetic revalidation unavailable"))
                return requireNotNull(session.value)
            }
            override suspend fun logout() = LogoutOutcome.NO_ACTIVE_SESSION
            override suspend fun logoutAll() = false
        }
        val contextStore = object : MobileContextStore {
            override fun read(userId: String) = selected.takeIf { userId == user.id }
            override fun write(userId: String, context: MobileContext) = Unit
            override fun clear() = Unit
        }
        val coordinator = object : OfflineGrantCoordinator {
            override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean {
                assertEquals(user.id, auth.session.value?.id)
                assertEquals(user.id, userId)
                assertEquals(selected.schoolId, schoolId)
                assertEquals(selected.role, role)
                grantRequested.complete(Unit)
                grantReply.await()
                restarted.acceptAndStoreGrant(
                    signer.issue(context, clock.wallClockMillis() / 1000), context, restarted.captureWriteGeneration(),
                )
                return true
            }
            override fun clearContext() = Unit
        }
        val transport = OkHttpClient.Builder().addInterceptor { throw IOException("Synthetic academic transport") }.build()
        val api = ConfiguredStudentDashboardApi("https://unit.invalid/api/v1/", Json, Provider { transport })
        val repo = StudentDashboardRemoteRepository(api, restarted, OfflineAcademicContextResolver { context })
        val login = LoginViewModel(auth)
        val connectivity = ConnectivityRestorationEvents().apply { initialize(1, isValidated = true) }
        val portal = MobileContextViewModel(auth, contextStore, restarted, connectivity, coordinator)
        val dashboard = StudentDashboardViewModel(LoadStudentDashboard(repo))
        compose.setContent { LuminoStudyTheme { LuminoStudyApp(login, portal, dashboard) } }

        val block = app.getString(R.string.connection_required_title)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(block).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(block).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.connection_required_message)).assertIsDisplayed()
        compose.onNodeWithText(title).assertIsNotDisplayed()
        assertFalse(restarted.activateAuthorizedPartition(subjects))
        assertNull(restarted.read(subjects))

        authAvailable.set(true)
        compose.onNodeWithText(app.getString(R.string.retry_connection)).assertIsDisplayed().performClick()
        compose.waitUntil(5_000) { grantRequested.isCompleted }
        assertFalse(restarted.activateAuthorizedPartition(subjects))
        assertNull(restarted.read(subjects))
        grantReply.complete(Unit)

        val subjectsNav = "portal-nav-${R.string.nav_subjects}"
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(subjectsNav).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(subjectsNav).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(block).assertIsNotDisplayed()

        revalidationAvailable.set(false)
        connectivity.onLost(1)
        connectivity.onAvailable(2, isValidated = true)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(block).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(title).assertIsNotDisplayed()
        assertNull(restarted.read(subjects))
        revalidationAvailable.set(true)
        compose.onNodeWithText(app.getString(R.string.retry_connection)).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(title).assertIsDisplayed()
    }

    @Test
    fun scheduleKeepsTheSelectedDayWhenReconnectRefreshesItsEntries() {
        val today = LocalDate.now()
        val selectedDay = today.plusDays(1).dayOfWeek.value
        val entry = DashboardScheduleItem(
            selectedDay, "08:00:00", "09:00:00", "Synthetic Schedule", "", "", "Synthetic Room 9A",
        )
        val schedule = mutableStateOf<StudentScheduleUiState>(
            StudentScheduleUiState.Success(listOf(entry), AcademicSnapshotStatus(offline = true)),
        )
        var retryCount = 0
        compose.setContent {
            LuminoStudyTheme {
                StudentScheduleScreen(schedule.value, { retryCount++ }, {})
            }
        }

        compose.onNodeWithTag("student-schedule-next-day").performClick()
        compose.onNodeWithText("Synthetic Room 9A", substring = true).assertIsDisplayed()

        compose.runOnIdle { schedule.value = StudentScheduleUiState.Loading }
        compose.onNodeWithText(ApplicationProvider.getApplicationContext<Context>().getString(R.string.dashboard_loading))
            .assertIsDisplayed()
        compose.runOnIdle {
            schedule.value = StudentScheduleUiState.Success(listOf(entry.copy(room = "Synthetic Room 9B")))
        }

        compose.onNodeWithText("Synthetic Room 9B", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Synthetic Room 9A", substring = true).assertIsNotDisplayed()
        assertEquals(0, retryCount)
    }

    @Test
    fun subjectsAndScheduleKeepTwoOfflineContextsSeparateAndRenderStoredDates() = runBlocking {
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.inMemoryDatabaseBuilder(appContext, OfflinePersistenceDatabase::class.java).build()
        database = room
        val signer = TestGrantSigner()
        val jwks = TrustedOfflineJwks("synthetic-test-only", listOf(signer.jwk))
        val clock = object : OfflineTimeSource {
            var offset = 0L
            override fun wallClockMillis() = 1_800_000_000_000L + offset
            override fun elapsedRealtimeMillis() = 1_000_000L + offset
            override fun bootCount() = 1L
        }
        val store = OfflineSnapshotStore(
            room, MemoryTestKeyProvider(), clock, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }),
            TestOfflineDenialMarker(),
        )
        fun id() = UUID.randomUUID().toString()
        fun fixture() = OfflineContext(id(), id(), b64(ByteArray(32) { 1 }), id(), "STUDENT", id(), 1, b64(ByteArray(32) { 2 }))
        val first = fixture()
        val second = fixture()
        val selectedContexts = listOf(first, second).associate {
            it.userId to MobileContext(it.institutionId, MobileRole.STUDENT)
        }
        val session = MutableStateFlow<SessionUser?>(null)
        val resolver = GrantBoundOfflineAcademicContextResolver({ session.value }, selectedContexts::get)
        val unavailableTransport = OkHttpClient.Builder().addInterceptor {
            throw IOException("Synthetic offline transport")
        }.build()
        val api = ConfiguredStudentDashboardApi(
            "https://unit.invalid/api/v1/", Json { ignoreUnknownKeys = true }, Provider { unavailableTransport },
        )
        val repository = StudentDashboardRemoteRepository(api, store, resolver)
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        val modules = listOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)

        suspend fun activate(context: OfflineContext) {
            val signed = signer.issue(context, clock.wallClockMillis() / 1000)
            store.acceptAndStoreIssuedGrant(
                signed, jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
                modules.toSet(), store.captureWriteGeneration(),
            )
            resolver.activate(context.userId, context.institutionId, MobileRole.STUDENT, context)
        }

        fun select(context: OfflineContext) {
            session.value = SessionUser(
                id = context.userId, email = "synthetic@offline.test", firstName = "Synthetic", lastName = "Student",
                memberships = listOf(SchoolMembership(context.institutionId, "Synthetic School", setOf(MobileRole.STUDENT))),
                offlineOnly = true,
            )
        }

        suspend fun save(context: OfflineContext, canary: String, updated: Long) {
            val classroom = CachedClassroom(id(), "Synthetic Classroom", null)
            val subjects = CachedSubjects(listOf(CachedSubject(
                id(), "$canary Subjects", null, id(), classroom, classroom.id, CachedAcademicYear(id(), "2026"),
            )))
            val schedule = CachedSchedule(listOf(CachedScheduleEntry(
                id(), LocalDate.now().dayOfWeek.value, "08:00:00", "09:00:00", null,
                CachedTeachingAssignment(id(), CachedScheduleSubject(id(), "$canary Schedule")),
            )))
            for ((module, payload) in modules.zip(listOf(Json.encodeToString(subjects), Json.encodeToString(schedule)))) {
                val partition = OfflinePartition(context, module)
                store.activateAfterVerifiedContext(partition)
                store.save(partition, payload.encodeToByteArray(), updated)
            }
        }

        fun load(context: OfflineContext) = compose.runOnIdle {
            val selected = selectedContexts.getValue(context.userId)
            viewModel.loadSubjects(selected)
            viewModel.loadSchedule(selected)
        }

        fun assertNoCanaries(canary: String) {
            compose.onNodeWithText("$canary Subjects").assertIsNotDisplayed()
            compose.onNodeWithText("$canary Schedule").assertIsNotDisplayed()
        }

        fun assertVisibleCache(canary: String, updated: Long, stale: Boolean) {
            compose.onNodeWithText("$canary Subjects").assertIsDisplayed()
            compose.onNodeWithText("$canary Schedule").assertIsDisplayed()
            val timestamp = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.getDefault())
                .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(updated))
            val label = appContext.getString(
                if (stale) R.string.offline_data_stale_updated else R.string.offline_data_updated,
                timestamp,
            )
            val indicators = compose.onAllNodesWithText(label).assertCountEquals(2)
            indicators[0].assertIsDisplayed()
            indicators[1].assertIsDisplayed()
        }

        fun captureState(state: String) {
            val viewport = compose.onNodeWithTag("p04-p05-viewport").assertIsDisplayed()
            val image = viewport.captureToImage().asAndroidBitmap()
            val evidence = File(appContext.cacheDir, "ls0505-p04-p05-$state.png")
            check(evidence.createNewFile()) { "Evidence file already exists" }
            evidence.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }

        select(first)
        activate(first)
        val firstUpdated = clock.wallClockMillis()
        save(first, "Synthetic A", firstUpdated)
        clock.offset = 24 * 60 * 60 * 1000L
        // The original grant expires before the 24 h snapshot freshness threshold.
        activate(first)
        compose.setContent {
            val subjects by viewModel.subjectsState.collectAsState()
            val schedule by viewModel.scheduleState.collectAsState()
            LuminoStudyTheme {
                Column(Modifier.testTag("p04-p05-viewport")) {
                    StudentSubjectsScreen(subjects, StudentSubjectDetailUiState.Idle, {}, {}, {}, {}, Modifier.height(350.dp))
                    StudentScheduleScreen(schedule, {}, {}, Modifier.height(350.dp))
                }
            }
        }
        load(first)
        compose.waitUntil(10_000) {
            viewModel.subjectsState.value is StudentSubjectsUiState.Success &&
                viewModel.scheduleState.value is StudentScheduleUiState.Success
        }
        assertVisibleCache("Synthetic A", firstUpdated, stale = true)
        assertNoCanaries("Synthetic B")
        captureState("A-stale")

        select(second)
        load(second)
        compose.waitUntil(10_000) {
            viewModel.subjectsState.value is StudentSubjectsUiState.NetworkUnavailable &&
                viewModel.scheduleState.value is StudentScheduleUiState.NetworkUnavailable
        }
        assertNoCanaries("Synthetic A")
        assertNoCanaries("Synthetic B")
        compose.onNodeWithTag("offline-snapshot-status").assertIsNotDisplayed()
        compose.onAllNodesWithTag("offline-snapshot-status").assertCountEquals(0)
        captureState("B-denied")

        activate(second)
        val secondUpdated = clock.wallClockMillis()
        save(second, "Synthetic B", secondUpdated)
        load(second)
        compose.waitUntil(10_000) {
            viewModel.subjectsState.value is StudentSubjectsUiState.Success &&
                viewModel.scheduleState.value is StudentScheduleUiState.Success
        }
        assertVisibleCache("Synthetic B", secondUpdated, stale = false)
        assertNoCanaries("Synthetic A")
        captureState("B-fresh")
        assertTrue(repository.loadSubjectsSnapshot(StudentDashboardContext(first.institutionId)).isFailure)
        assertTrue(repository.loadScheduleSnapshot(StudentDashboardContext(first.institutionId)).isFailure)
        assertEquals(4, room.envelopes().all().size)
    }

    @Test
    fun losingNetworkReplacesOnlineResultsWithOnlyAuthorizedSnapshotsUntilExpiry() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.inMemoryDatabaseBuilder(app, OfflinePersistenceDatabase::class.java).build()
        database = room
        val fixture = NetworkLossFixture()
        val signer = TestGrantSigner()
        val jwks = TrustedOfflineJwks("synthetic-network-loss", listOf(signer.jwk))
        val clock = object : OfflineTimeSource {
            @Volatile var elapsed = 1_000_000L
            override fun wallClockMillis() = 1_800_000_000_000L
            override fun elapsedRealtimeMillis() = elapsed
            override fun bootCount() = 1L
        }
        val store = OfflineSnapshotStore(
            room, MemoryTestKeyProvider(), clock, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }),
            TestOfflineDenialMarker(),
        )
        val grant = store.acceptAndStoreGrant(
            signer.issue(fixture.context, clock.wallClockMillis() / 1000), fixture.context, store.captureWriteGeneration(),
        )
        val connectivity = ConnectivityRestorationEvents().apply { initialize(1, isValidated = true) }
        val repo = StudentDashboardRemoteRepository(fixture.api, store, OfflineAcademicContextResolver { fixture.context })
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repo), connectivity)
        compose.setContent {
            val subjects by viewModel.subjectsState.collectAsState()
            val schedule by viewModel.scheduleState.collectAsState()
            LuminoStudyTheme {
                Column {
                    StudentSubjectsScreen(subjects, StudentSubjectDetailUiState.Idle, {}, {}, {}, {}, Modifier.height(350.dp))
                    StudentScheduleScreen(schedule, {}, {}, Modifier.height(350.dp))
                }
            }
        }
        compose.runOnIdle {
            viewModel.loadSubjects(fixture.selected)
            viewModel.loadSchedule(fixture.selected)
        }
        compose.waitUntil(5_000) {
            (viewModel.subjectsState.value as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == false &&
                (viewModel.scheduleState.value as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == false
        }
        compose.onNodeWithText(fixture.subjectName).assertIsDisplayed()
        compose.onNodeWithText(fixture.scheduleName).assertIsDisplayed()
        compose.onAllNodesWithText(fixture.teacherName, substring = true).assertCountEquals(2)
        assertEquals(2, fixture.requests.size)
        assertEquals(2, room.envelopes().all().size)

        compose.runOnIdle {
            clock.elapsed = grant.verified.anchor.expiresElapsedRealtimeMillis - 2_500
            connectivity.onLost(1)
        }
        compose.waitUntil(5_000) {
            (viewModel.subjectsState.value as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == true &&
                (viewModel.scheduleState.value as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == true
        }
        compose.onNodeWithText(fixture.subjectName).assertIsDisplayed()
        compose.onNodeWithText(fixture.scheduleName).assertIsDisplayed()
        compose.onAllNodesWithText(fixture.teacherName, substring = true).assertCountEquals(0)
        assertEquals("The network-loss path must not call the HTTP client", 2, fixture.requests.size)

        clock.elapsed = grant.verified.anchor.expiresElapsedRealtimeMillis
        compose.waitUntil(5_000) {
            viewModel.subjectsState.value == StudentSubjectsUiState.NetworkUnavailable &&
                viewModel.scheduleState.value == StudentScheduleUiState.NetworkUnavailable
        }
        compose.onNodeWithText(fixture.subjectName).assertIsNotDisplayed()
        compose.onNodeWithText(fixture.scheduleName).assertIsNotDisplayed()
        compose.onAllNodesWithText(app.getString(R.string.connection_required_title)).assertCountEquals(2)
        assertEquals(2, fixture.requests.size)
    }

    @Test
    fun losingNetworkWithoutGrantClearsOnlineContentUntilPortalRevalidates() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val fixture = NetworkLossFixture()
        val connectivity = ConnectivityRestorationEvents().apply { initialize(1, isValidated = true) }
        val startedRefresh = CompletableDeferred<Unit>()
        val finishRefresh = CompletableDeferred<Unit>()
        val user = SessionUser(fixture.context.userId, "", "Synthetic", "Student", listOf(
            SchoolMembership(fixture.context.institutionId, "Synthetic School", setOf(MobileRole.STUDENT)),
        ))
        val auth = object : AuthRepository {
            override val session = MutableStateFlow<SessionUser?>(null)
            override suspend fun restoreSession() = user.also { session.value = it }
            override suspend fun login(email: String, password: String) = error("Not required")
            override suspend fun refreshProfile(): SessionUser {
                startedRefresh.complete(Unit)
                finishRefresh.await()
                return user
            }
            override suspend fun logout() = LogoutOutcome.NO_ACTIVE_SESSION
            override suspend fun logoutAll() = false
        }
        val contextStore = object : MobileContextStore {
            override fun read(userId: String) = fixture.selected.takeIf { userId == user.id }
            override fun write(userId: String, context: MobileContext) = Unit
            override fun clear() = Unit
        }
        // Stand-in for a device without any offline grant. The previous KeyStore focal covers hardware rejection itself.
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(StudentDashboardRemoteRepository(fixture.api)), connectivity)
        val login = LoginViewModel(auth, connectivity)
        val portal = MobileContextViewModel(auth, contextStore, connectivityRestorationEvents = connectivity)
        compose.setContent { LuminoStudyTheme { LuminoStudyApp(login, portal, viewModel) } }
        val subjectsNav = "portal-nav-${R.string.nav_subjects}"
        val scheduleNav = "portal-nav-${R.string.nav_schedule}"
        val connectionRequired = app.getString(R.string.connection_required_title)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(subjectsNav).fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { viewModel.state.value is StudentDashboardUiState.Success }
        compose.onNodeWithTag(scheduleNav).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(fixture.scheduleName).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(fixture.scheduleName).assertIsDisplayed()
        compose.onNodeWithTag(subjectsNav).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(fixture.subjectName).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(fixture.subjectName).assertIsDisplayed()
        val beforeLoss = fixture.requests.toList()

        compose.runOnIdle { connectivity.onLost(1) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText(connectionRequired).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(connectionRequired).assertIsDisplayed()
        compose.onNodeWithText(fixture.subjectName).assertIsNotDisplayed()
        assertEquals(StudentDashboardUiState.NetworkUnavailable, viewModel.state.value)
        assertEquals(beforeLoss, fixture.requests.toList())
        compose.onNodeWithTag(scheduleNav).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(connectionRequired).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(connectionRequired).assertIsDisplayed()
        compose.onNodeWithText(fixture.scheduleName).assertIsNotDisplayed()
        assertEquals(beforeLoss, fixture.requests.toList())

        compose.runOnIdle { connectivity.onAvailable(2, isValidated = true) }
        compose.waitUntil(5_000) { startedRefresh.isCompleted }
        compose.onNodeWithText(connectionRequired).assertIsDisplayed()
        compose.onNodeWithText(fixture.scheduleName).assertIsNotDisplayed()
        assertEquals(beforeLoss, fixture.requests.toList())
        finishRefresh.complete(Unit)
        compose.waitUntil(5_000) { compose.onAllNodesWithText(fixture.scheduleName).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(fixture.scheduleName).assertIsDisplayed()
        assertEquals(beforeLoss + "schedule", fixture.requests.toList())
    }

    private class NetworkLossFixture {
        private fun id() = UUID.randomUUID().toString()
        val context = OfflineContext(id(), id(), b64(ByteArray(32) { 1 }), id(), "STUDENT", id(), 1, b64(ByteArray(32) { 2 }))
        val selected = MobileContext(context.institutionId, MobileRole.STUDENT)
        val subjectName = "Synthetic network subject"
        val scheduleName = "Synthetic network schedule"
        val teacherName = "Online Teacher"
        val requests = CopyOnWriteArrayList<String>()
        private val classroom = """{"id":"${id()}","name":"Synthetic classroom","gradeLevel":null,"teachingAssignments":[]}"""
        private val year = """{"id":"${id()}","name":"2026","startsOn":"2026-01-01","endsOn":"2026-12-31","isCurrent":true}"""
        private val teacher = """{"firstName":"Online","lastName":"Teacher"}"""
        private val responses = mapOf(
            "subjects" to """[{"id":"${id()}","name":"$subjectName","code":null,"assignmentId":"${id()}","classroom":$classroom,"classroomId":"${id()}","teacher":$teacher,"academicYear":$year}]""",
            "schedule" to """[{"id":"${id()}","dayOfWeek":${LocalDate.now().dayOfWeek.value},"startsAt":"1970-01-01T08:00:00.000Z","endsAt":"1970-01-01T09:00:00.000Z","room":"Synthetic room","classroom":$classroom,"teachingAssignment":{"id":"${id()}","subject":{"id":"${id()}","name":"$scheduleName"},"teacher":{"user":$teacher}}}]""",
            "dashboard" to """{"student":{"firstName":"Synthetic","lastName":"Student","isActive":true,"school":{"name":"Synthetic School"}},"enrollments":[{"id":"${id()}","academicYear":$year,"classroom":$classroom}],"subjects":[],"schedule":[],"tasks":[],"events":[],"grades":[],"summary":[]}""",
        )
        private val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.pathSegments.last()
            requests += path
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(responses.getValue(path).toResponseBody("application/json".toMediaType())).build()
        }.build()
        val api = ConfiguredStudentDashboardApi("https://unit.invalid/api/v1/", Json { ignoreUnknownKeys = true }, Provider { transport })
    }

    @Test
    fun displayedSnapshotsDisappearAtGrantExpiryAndWhenReturningAfterRetention() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.inMemoryDatabaseBuilder(app, OfflinePersistenceDatabase::class.java).build()
        database = room
        val signer = TestGrantSigner()
        val jwks = TrustedOfflineJwks("synthetic-expiry", listOf(signer.jwk))
        val clock = object : OfflineTimeSource {
            @Volatile var offset = 0L
            override fun wallClockMillis() = 1_800_000_000_000L + offset
            override fun elapsedRealtimeMillis() = 1_000_000L + offset
            override fun bootCount() = 1L
        }
        val store = OfflineSnapshotStore(
            room, MemoryTestKeyProvider(), clock, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }),
            TestOfflineDenialMarker(),
        )
        fun id() = UUID.randomUUID().toString()
        val context = OfflineContext(id(), id(), b64(ByteArray(32) { 1 }), id(), "STUDENT", id(), 1, b64(ByteArray(32) { 2 }))
        val selected = MobileContext(context.institutionId, MobileRole.STUDENT)
        val subjectsPartition = OfflinePartition(context, OfflineModule.SUBJECTS)
        val schedulePartition = OfflinePartition(context, OfflineModule.SCHEDULE)
        val subjectName = "Synthetic expiring subject"
        val scheduleName = "Synthetic expiring schedule"
        val classroom = CachedClassroom(id(), "Synthetic Classroom", null)
        val subjects = CachedSubjects(listOf(CachedSubject(
            id(), subjectName, null, id(), classroom, classroom.id, CachedAcademicYear(id(), "2026"),
        )))
        val schedule = CachedSchedule(listOf(CachedScheduleEntry(
            id(), LocalDate.now().dayOfWeek.value, "08:00:00", "09:00:00", null,
            CachedTeachingAssignment(id(), CachedScheduleSubject(id(), scheduleName)),
        )))
        suspend fun authorize() {
            val grant = signer.issue(context, clock.wallClockMillis() / 1000)
            store.acceptAndStoreGrant(grant, context, store.captureWriteGeneration())
            store.activateAfterVerifiedContext(subjectsPartition)
        }
        authorize()
        store.save(subjectsPartition, Json.encodeToString(subjects).encodeToByteArray(), clock.wallClockMillis())
        store.save(schedulePartition, Json.encodeToString(schedule).encodeToByteArray(), clock.wallClockMillis())
        val transport = OkHttpClient.Builder().addInterceptor { throw IOException("Synthetic offline transport") }.build()
        val api = ConfiguredStudentDashboardApi("https://unit.invalid/api/v1/", Json, Provider { transport })
        val repo = StudentDashboardRemoteRepository(api, store, OfflineAcademicContextResolver { context })
        val viewModel = StudentDashboardViewModel(LoadStudentDashboard(repo))
        compose.setContent {
            val subjectState by viewModel.subjectsState.collectAsState()
            val scheduleState by viewModel.scheduleState.collectAsState()
            LuminoStudyTheme {
                Column {
                    StudentSubjectsScreen(subjectState, StudentSubjectDetailUiState.Idle, {}, {}, {}, {}, Modifier.height(350.dp))
                    StudentScheduleScreen(scheduleState, {}, {}, Modifier.height(350.dp))
                }
            }
        }

        fun showSnapshots() {
            compose.runOnIdle {
                viewModel.loadSubjects(selected)
                viewModel.loadSchedule(selected)
            }
            compose.waitUntil(5_000) {
                viewModel.subjectsState.value is StudentSubjectsUiState.Success &&
                    viewModel.scheduleState.value is StudentScheduleUiState.Success
            }
            compose.onNodeWithText(subjectName).assertIsDisplayed()
            compose.onNodeWithText(scheduleName).assertIsDisplayed()
        }

        suspend fun assertSnapshotsHidden() {
            compose.waitUntil(5_000) {
                viewModel.subjectsState.value == StudentSubjectsUiState.NetworkUnavailable &&
                    viewModel.scheduleState.value == StudentScheduleUiState.NetworkUnavailable
            }
            compose.onNodeWithText(subjectName).assertIsNotDisplayed()
            compose.onNodeWithText(scheduleName).assertIsNotDisplayed()
            compose.onAllNodesWithText(app.getString(R.string.connection_required_title)).assertCountEquals(2)
            assertNull(store.read(subjectsPartition))
            assertNull(store.read(schedulePartition))
        }

        // Only the app timer can hide the already visible canaries at the signed grant boundary.
        val grantLimit = 8 * 60 * 60 * 1_000L
        clock.offset = grantLimit - 2_000
        showSnapshots()
        clock.offset = grantLimit
        assertSnapshotsHidden()
        assertEquals(2, room.envelopes().all().size)

        // A fresh grant can still read the retained snapshots before the seven-day limit.
        val retentionLimit = 7 * 24 * 60 * 60 * 1_000L
        clock.offset = retentionLimit - 60_000
        authorize()
        showSnapshots()
        // The Activity resume check uses elapsed time even when the timer has not fired yet.
        compose.runOnIdle {
            clock.offset = retentionLimit
            viewModel.recheckOfflineSnapshotAccess()
        }
        assertSnapshotsHidden()
        assertEquals(0, room.envelopes().all().size)
    }

    @Test
    fun liveSubjectsAndSchedulePersistEncryptedAndReadAfterRoomReopenWhenTransportFails() = runBlocking<Unit> {
        currentPhase = "join_api_path_assertion_one"
        assertEquals(
            "https://unit.invalid/api/v1/auth/mobile/login",
            joinApiPath("https://unit.invalid/api/v1/", "/auth/mobile/login"),
        )
        mark(LiveSubjectsSchedulePhase.JOIN_API_PATH_ASSERTION_ONE)
        currentPhase = "join_api_path_assertion_two"
        assertEquals(
            "https://unit.invalid/api/v1/auth/mobile/login",
            joinApiPath("https://unit.invalid/api/v1", "auth/mobile/login"),
        )
        mark(LiveSubjectsSchedulePhase.JOIN_API_PATH_ASSERTION_TWO)

        currentPhase = "instrumentation_arguments_read"
        val arguments = InstrumentationRegistry.getArguments()
        mark(LiveSubjectsSchedulePhase.INSTRUMENTATION_ARGUMENTS_READ)
        currentPhase = "bridge_port_validated"
        val bridgePort = arguments.getString("bridgePort")?.toIntOrNull()
            ?.takeIf { it in 1024..65535 } ?: throw AssertionError("Missing test bridge port")
        mark(LiveSubjectsSchedulePhase.BRIDGE_PORT_VALIDATED)
        val bridgeUrl = "http://10.0.2.2:$bridgePort"
        currentPhase = LiveSubjectsSchedulePhase.BEFORE_BRIDGE_CONTEXT.wireValue
        mark(LiveSubjectsSchedulePhase.BEFORE_BRIDGE_CONTEXT)
        val bridge = fetchBridgeContext(bridgeUrl)
        mark(LiveSubjectsSchedulePhase.AFTER_BRIDGE_CONTEXT)
        val baseUrl = bridge.getString("baseUrl")
        val email = bridge.getString("email")
        val password = bridge.getString("password")
        val schoolId = bridge.getString("schoolId")
        val userId = bridge.getString("userId")
        val studentId = bridge.getString("studentId")
        val authVersion = bridge.getLong("authVersion")
        currentPhase = "run_id_validated"
        val runId = arguments.getString("runId")?.takeIf { it.matches(Regex("^[a-f0-9]{32}$")) }
            ?: throw AssertionError("Missing run identifier")
        mark(LiveSubjectsSchedulePhase.RUN_ID_VALIDATED)
        requireUuid(schoolId); requireUuid(userId); requireUuid(studentId)

        val probeClient = OkHttpClient()
        val bridgeHealthCorrelation = UUID.randomUUID().toString()
        mark(LiveSubjectsSchedulePhase.BEFORE_BRIDGE_HTTP_PROBE)
        val bridgeHealth = Request.Builder()
            .url("$bridgeUrl/health")
            .header("X-Correlation-ID", bridgeHealthCorrelation)
            .get().build()
        probeClient.newCall(bridgeHealth).execute().use { response ->
            events += event(bridgeHealthCorrelation, "GET", "/bridge/health", response.code)
            assertEquals("Emulator HTTP bridge probe must respond", 204, response.code)
        }
        mark(LiveSubjectsSchedulePhase.AFTER_BRIDGE_HTTP_PROBE)

        val backendHealthCorrelation = UUID.randomUUID().toString()
        mark(LiveSubjectsSchedulePhase.BEFORE_BACKEND_HTTP_PROBE)
        val backendProbeClient = diagnosticAuthClient(backendHealthCorrelation, TransportFailurePhase.BACKEND_AUTH_PROBE)
        val backendProbeStartedAt = System.nanoTime()
        try {
            val backendHealth = Request.Builder()
                .url("$bridgeUrl/backend-auth-probe")
                .header("X-Correlation-ID", backendHealthCorrelation)
                .get().build()
            backendProbeClient.newCall(backendHealth).execute().use { response ->
                events += event(backendHealthCorrelation, "GET", "/bridge/backend-auth-probe", response.code)
                probeResults += JSONObject()
                    .put("runId", runId)
                    .put("probeId", "backend_auth_through_bridge")
                    .put("correlationId", backendHealthCorrelation)
                    .put("phase", "backend_auth_probe")
                    .put("expectedStatus", 401)
                    .put("actualStatus", response.code)
                    .put("latencyMs", ((System.nanoTime() - backendProbeStartedAt) / 1_000_000L).coerceAtLeast(0))
                    .put("category", if (response.code == 401) "expected_status" else "unexpected_status")
                assertEquals("Unauthenticated Backend probe through the context bridge must return 401", 401, response.code)
            }
        } catch (error: IOException) {
            val failure = SanitizedTransportFailureFactory.from(
                error,
                backendHealthCorrelation,
                TransportFailurePhase.BACKEND_AUTH_PROBE,
            )
            sanitizedProbeFailure = failure.toJson()
            probeResults += JSONObject()
                .put("runId", runId)
                .put("probeId", "backend_auth_through_bridge")
                .put("correlationId", backendHealthCorrelation)
                .put("phase", "backend_auth_probe")
                .put("expectedStatus", 401)
                .put("actualStatus", JSONObject.NULL)
                .put("latencyMs", ((System.nanoTime() - backendProbeStartedAt) / 1_000_000L).coerceAtLeast(0))
                .put("category", failure.category)
            throw error
        }
        mark(LiveSubjectsSchedulePhase.AFTER_BACKEND_HTTP_PROBE)

        val loginCorrelation = UUID.randomUUID().toString()
        val authClient = diagnosticAuthClient(loginCorrelation)
        mark(LiveSubjectsSchedulePhase.BEFORE_LOGIN)
        val login = postJson(
            authClient, joinApiPath(baseUrl, "/auth/mobile/login"),
            JSONObject().put("email", email).put("password", password),
            eventPath = "/auth/mobile/login",
            requestCorrelationId = loginCorrelation,
        )
        mark(LiveSubjectsSchedulePhase.AFTER_LOGIN)
        assertEquals("MOBILE", login.getString("sessionScope"))
        val accessToken = login.getString("accessToken")
        val profileCorrelation = UUID.randomUUID().toString()
        val profileRequest = Request.Builder()
            .url(joinApiPath(baseUrl, "/auth/me"))
            .header("Authorization", "Bearer $accessToken")
            .header("X-Correlation-ID", profileCorrelation)
            .get().build()
        mark(LiveSubjectsSchedulePhase.BEFORE_AUTH_ME)
        val profile = authClient.newCall(profileRequest).execute().use { response ->
            events += event(profileCorrelation, "GET", "/auth/me", response.code)
            assertEquals("Profile validation must succeed", 200, response.code)
            JSONObject(response.body?.string().orEmpty())
        }
        mark(LiveSubjectsSchedulePhase.AFTER_AUTH_ME)
        assertEquals(userId, profile.getString("id"))
        val memberships = profile.getJSONArray("memberships")
        assertTrue((0 until memberships.length()).any { memberships.getJSONObject(it).getString("schoolId") == schoolId })
        val roles = profile.getJSONArray("userRoles")
        assertTrue((0 until roles.length()).any {
            val item = roles.getJSONObject(it)
            item.getString("schoolId") == schoolId && item.getString("role") == "STUDENT"
        })

        val activeSessionCorrelation = UUID.randomUUID().toString()
        val sessionId = postJson(
            authClient, "$bridgeUrl/active-session",
            JSONObject().put("userId", userId).put("correlationId", activeSessionCorrelation),
            requestCorrelationId = activeSessionCorrelation,
        ).getString("sessionId")
        requireUuid(sessionId)
        events += event(activeSessionCorrelation, "POST", "/bridge/active-session", 200)

        val signer = TestGrantSigner()
        val context = OfflineContext(
            userId = userId,
            sessionId = sessionId,
            deviceThumbprint = b64(ByteArray(32).also(java.security.SecureRandom()::nextBytes)),
            institutionId = schoolId,
            role = "STUDENT",
            studentId = studentId,
            authVersion = authVersion,
            contextRevision = b64(ByteArray(32).also(java.security.SecureRandom()::nextBytes)),
        )
        val storeKeys = MemoryTestKeyProvider()
        val timeSource = AndroidOfflineTimeSource(ApplicationProvider.getApplicationContext())
        val grantSource = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-test-only", listOf(signer.jwk)) }
        val firstStore = openStore(context, storeKeys, timeSource, grantSource, signer)
        database = firstStore.first
        databaseFile = appDatabaseFile(runId)
        var store = firstStore.second
        val subjectsPartition = OfflinePartition(context, OfflineModule.SUBJECTS)
        val schedulePartition = OfflinePartition(context, OfflineModule.SCHEDULE)
        val now = System.currentTimeMillis() / 1000L
        mark(LiveSubjectsSchedulePhase.BEFORE_GRANT_ACCEPTANCE)
        val generation = store.captureWriteGeneration()
        store.acceptAndStoreGrant(
            signer.issue(context, now),
            context,
            generation,
        )
        assertTrue(store.activateAuthorizedPartition(subjectsPartition))
        assertTrue(store.activateAuthorizedPartition(schedulePartition))
        mark(LiveSubjectsSchedulePhase.AFTER_GRANT_ACCEPTANCE)

        val online = java.util.concurrent.atomic.AtomicBoolean(true)
        val failNextScheduleAtSyntheticBackend = AtomicBoolean(false)
        val protectedClient = OkHttpClient.Builder().addInterceptor { chain ->
            if (!online.get() && (
                chain.request().url.encodedPath.endsWith("/student-portal/subjects") ||
                    chain.request().url.encodedPath.endsWith("/student-portal/schedule")
                )
            ) {
                throw IOException("synthetic offline transport")
            }
            val correlation = UUID.randomUUID().toString()
            val request = chain.request().newBuilder()
                .header("Authorization", "Bearer $accessToken")
                .header("X-Correlation-ID", correlation)
                .apply {
                    if (chain.request().url.encodedPath.endsWith("/student-portal/schedule")
                        && failNextScheduleAtSyntheticBackend.compareAndSet(true, false)) {
                        header("X-Lumino-Test-Fault", "schedule-503-once")
                    }
                }
                .build()
            val response = chain.proceed(request)
            val path = request.url.encodedPath.removePrefix("/api/v1")
            events += event(correlation, request.method, path, response.code)
            response
        }.build()
        val resolver = OfflineAcademicContextResolver { request ->
            context.takeIf { request.schoolId == it.institutionId }
        }
        val api = ConfiguredStudentDashboardApi(
            configuredBaseUrl = baseUrl,
            json = Json { ignoreUnknownKeys = true },
            client = Provider { protectedClient },
        )
        val requestContext = StudentDashboardContext(schoolId)
        var repository = StudentDashboardRemoteRepository(api, store, resolver)

        mark(LiveSubjectsSchedulePhase.BEFORE_SUBJECTS_200)
        val liveSubjects = repository.loadSubjectsSnapshot(requestContext).getOrThrow()
        mark(LiveSubjectsSchedulePhase.AFTER_SUBJECTS_200)
        assertFalse(liveSubjects.status.offline)
        assertEquals("Synthetic Mobile Mathematics", liveSubjects.value.single().name)
        mark(LiveSubjectsSchedulePhase.BEFORE_SCHEDULE_200)
        val liveSchedule = repository.loadScheduleSnapshot(requestContext).getOrThrow()
        mark(LiveSubjectsSchedulePhase.AFTER_SCHEDULE_200)
        assertFalse(liveSchedule.status.offline)
        assertEquals(1, liveSchedule.value.single().dayOfWeek)
        assertEquals("1970-01-01T08:00:00.000Z", liveSchedule.value.single().startsAt)
        assertEquals("1970-01-01T09:00:00.000Z", liveSchedule.value.single().endsAt)
        assertEquals("Synthetic Mobile Mathematics", liveSchedule.value.single().subject)

        val currentDb = database!!
        val rows = currentDb.envelopes().all()
        assertEquals(2, rows.size)
        assertTrue(rows.all { row ->
            !row.ciphertext.toString(Charsets.ISO_8859_1).contains("Synthetic Mobile Mathematics")
        })
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val file = appDatabaseFile(runId)
        mark(LiveSubjectsSchedulePhase.BEFORE_ROOM_REOPEN)
        currentDb.close()
        assertTrue(file.isFile)
        val storedBytes = file.readBytes()
        assertFalse(storedBytes.toString(Charsets.ISO_8859_1).contains("Synthetic Mobile Mathematics"))

        val reopened = openStore(context, storeKeys, timeSource, grantSource, signer, runId)
        database = reopened.first
        store = reopened.second
        mark(LiveSubjectsSchedulePhase.AFTER_ROOM_REOPEN)
        for (module in listOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)) {
            assertFalse(store.activateAuthorizedPartition(OfflinePartition(context, module)))
        }
        suspend fun acceptSyntheticGrant(): Boolean {
            store.acceptAndStoreGrant(
                signer.issue(context, timeSource.wallClockMillis() / 1000),
                context,
                store.captureWriteGeneration(),
            )
            return true
        }
        acceptSyntheticGrant()
        online.set(false)
        repository = StudentDashboardRemoteRepository(api, store, resolver)
        mark(LiveSubjectsSchedulePhase.BEFORE_SUBJECTS_OFFLINE_READ)
        val cachedSubjects = repository.loadSubjectsSnapshot(requestContext).getOrThrow()
        mark(LiveSubjectsSchedulePhase.AFTER_SUBJECTS_OFFLINE_READ)
        mark(LiveSubjectsSchedulePhase.BEFORE_SCHEDULE_OFFLINE_READ)
        val cachedSchedule = repository.loadScheduleSnapshot(requestContext).getOrThrow()
        mark(LiveSubjectsSchedulePhase.AFTER_SCHEDULE_OFFLINE_READ)
        assertTrue(cachedSubjects.status.offline)
        assertTrue(cachedSchedule.status.offline)
        assertEquals("Synthetic Mobile Mathematics", cachedSubjects.value.single().name)
        assertEquals("08:00:00", cachedSchedule.value.single().startsAt)
        assertEquals("09:00:00", cachedSchedule.value.single().endsAt)
        assertTrue(cachedSubjects.value.single().teacherName.isEmpty())
        assertTrue(cachedSchedule.value.single().teacherName.isEmpty())
        assertEquals(liveSchedule.value.single().room, cachedSchedule.value.single().room)
        val beforeReconnectRows = database!!.envelopes().all().associate { it.opaqueStorageKey to it.ciphertext }

        val reconnectEvents = ConnectivityRestorationEvents().apply {
            initialize(currentNetworkKey = null, isValidated = false)
        }
        val sessionUser = SessionUser(
            id = userId,
            email = "synthetic.student@offline.test",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership(schoolId, "Synthetic Institution", setOf(MobileRole.STUDENT))),
        )
        val sessionRepository = object : AuthRepository {
            override val session: StateFlow<SessionUser?> = MutableStateFlow(sessionUser)
            override suspend fun login(email: String, password: String) = error("Not used by reconnect test")
            override suspend fun restoreSession(): SessionUser = sessionUser
            override suspend fun refreshProfile(): SessionUser = withContext(Dispatchers.IO) {
                val correlation = UUID.randomUUID().toString()
                val request = Request.Builder()
                    .url(joinApiPath(baseUrl, "/auth/me"))
                    .header("Authorization", "Bearer $accessToken")
                    .header("X-Correlation-ID", correlation)
                    .get().build()
                val verifiedProfile = diagnosticAuthClient(correlation).newCall(request).execute().use { response ->
                    events += event(correlation, "GET", "/auth/me", response.code)
                    check(response.code == 200)
                    JSONObject(response.body?.string().orEmpty())
                }
                check(verifiedProfile.getString("id") == userId)
                check((0 until verifiedProfile.getJSONArray("memberships").length()).any {
                    verifiedProfile.getJSONArray("memberships").getJSONObject(it).getString("schoolId") == schoolId
                })
                check((0 until verifiedProfile.getJSONArray("userRoles").length()).any {
                    val role = verifiedProfile.getJSONArray("userRoles").getJSONObject(it)
                    role.getString("schoolId") == schoolId && role.getString("role") == "STUDENT"
                })
                sessionUser
            }
            override suspend fun logout() = LogoutOutcome.NO_ACTIVE_SESSION
            override suspend fun logoutAll() = false
        }
        val contextStore = object : MobileContextStore {
            private var saved: MobileContext? = MobileContext(schoolId, MobileRole.STUDENT)
            override fun read(userId: String) = saved
            override fun write(userId: String, context: MobileContext) { saved = context }
            override fun clear() { saved = null }
        }
        val grantCoordinator = object : OfflineGrantCoordinator {
            override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole): Boolean {
                assertEquals(context.userId, userId)
                assertEquals(context.institutionId, schoolId)
                assertEquals(MobileRole.STUDENT, role)
                return online.get() && acceptSyntheticGrant()
            }

            override fun clearContext() = Unit
        }
        val contextViewModel = MobileContextViewModel(sessionRepository, contextStore, store, reconnectEvents, grantCoordinator)
        val dashboardViewModel = StudentDashboardViewModel(LoadStudentDashboard(repository))
        compose.setContent {
            val contextState by contextViewModel.state.collectAsState()
            val portal = contextState as? MobileContextUiState.Portal
            if (portal != null) {
                LuminoStudyTheme {
                    RolePortalScreen(
                        user = portal.user,
                        context = portal.context,
                        institution = requireNotNull(portal.user.membership(schoolId)),
                        loginViewModel = LoginViewModel(sessionRepository),
                        onChangeInstitution = {},
                        onChangeRole = {},
                        studentDashboardViewModel = dashboardViewModel,
                        connectivityRefreshRevision = portal.connectivityRefreshRevision,
                    )
                }
            }
        }
        compose.waitUntil(10_000) { contextViewModel.state.value is MobileContextUiState.Portal }

        currentPhase = "before_subjects_reconnect"
        mark(LiveSubjectsSchedulePhase.BEFORE_SUBJECTS_RECONNECT)
        compose.onNodeWithTag("portal-nav-${R.string.nav_subjects}").performClick()
        compose.waitUntil(10_000) {
            (dashboardViewModel.subjectsState.value as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == true
        }
        compose.onNodeWithTag("offline-snapshot-status").assertExists()
        check(
            compose.onAllNodesWithText("Última actualización", substring = true).fetchSemanticsNodes().isNotEmpty()
                || compose.onAllNodesWithText("Last updated", substring = true).fetchSemanticsNodes().isNotEmpty(),
        ) { "Offline snapshot status must expose its last update time in the current locale" }
        compose.onNodeWithText("Synthetic Mobile Mathematics").assertExists()
        publishUiScreenshot(compose.onRoot().captureToImage().asAndroidBitmap(), bridgePort, "subjects-offline")
        val subjectResponsesBeforeReconnect = events.count { it.optString("path") == "/student-portal/subjects" && it.optInt("status") == 200 }
        online.set(true)
        reconnectEvents.onAvailable(networkKey = 701, isValidated = false)
        reconnectEvents.onCapabilitiesChanged(networkKey = 701, isValidated = true)
        compose.waitUntil(15_000) {
            events.count { it.optString("path") == "/student-portal/subjects" && it.optInt("status") == 200 } == subjectResponsesBeforeReconnect + 1 &&
                (dashboardViewModel.subjectsState.value as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == false
        }
        mark(LiveSubjectsSchedulePhase.AFTER_SUBJECTS_RECONNECT)
        assertEquals(subjectResponsesBeforeReconnect + 1,
            events.count { it.optString("path") == "/student-portal/subjects" && it.optInt("status") == 200 })
        val afterSubjectRefresh = database!!.envelopes().all().associate { it.opaqueStorageKey to it.ciphertext }
        assertEquals(1, changedEncryptedRows(beforeReconnectRows, afterSubjectRefresh))

        currentPhase = "before_schedule_reconnect"
        mark(LiveSubjectsSchedulePhase.BEFORE_SCHEDULE_RECONNECT)
        online.set(false)
        compose.onNodeWithTag("portal-nav-${R.string.nav_schedule}").performClick()
        compose.waitUntil(10_000) {
            (dashboardViewModel.scheduleState.value as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == true
        }
        compose.onNodeWithTag("offline-snapshot-status").assertExists()
        compose.onNodeWithText("Synthetic Mobile Mathematics").assertExists()
        publishUiScreenshot(compose.onRoot().captureToImage().asAndroidBitmap(), bridgePort, "schedule-offline")
        val scheduleResponsesBeforeReconnect = events.count { it.optString("path") == "/student-portal/schedule" && it.optInt("status") == 200 }
        val beforeScheduleRefresh = database!!.envelopes().all().associate { it.opaqueStorageKey to it.ciphertext }
        reconnectEvents.onLost(networkKey = 701)
        reconnectEvents.onAvailable(networkKey = 702, isValidated = false)
        online.set(true)
        reconnectEvents.onCapabilitiesChanged(networkKey = 702, isValidated = true)
        compose.waitUntil(15_000) {
            events.count { it.optString("path") == "/student-portal/schedule" && it.optInt("status") == 200 } == scheduleResponsesBeforeReconnect + 1 &&
                (dashboardViewModel.scheduleState.value as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == false
        }
        mark(LiveSubjectsSchedulePhase.AFTER_SCHEDULE_RECONNECT)
        assertEquals(scheduleResponsesBeforeReconnect + 1,
            events.count { it.optString("path") == "/student-portal/schedule" && it.optInt("status") == 200 })
        val afterScheduleRefresh = database!!.envelopes().all().associate { it.opaqueStorageKey to it.ciphertext }
        assertEquals(1, changedEncryptedRows(beforeScheduleRefresh, afterScheduleRefresh))

        // The synthetic Backend returns one real HTTP 503; the authorized cached
        // snapshot remains readable without presenting a transport error state.
        compose.onNodeWithTag("portal-nav-${R.string.nav_subjects}").performClick()
        compose.waitUntil(10_000) {
            (dashboardViewModel.subjectsState.value as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == false
        }
        failNextScheduleAtSyntheticBackend.set(true)
        mark(LiveSubjectsSchedulePhase.BEFORE_SCHEDULE_503)
        compose.onNodeWithTag("portal-nav-${R.string.nav_schedule}").performClick()
        compose.waitUntil(15_000) {
            (dashboardViewModel.scheduleState.value as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == true
        }
        assertTrue(events.any { it.optString("path") == "/student-portal/schedule" && it.optInt("status") == 503 })
        mark(LiveSubjectsSchedulePhase.AFTER_SCHEDULE_503_UI)
        publishUiScreenshot(compose.onRoot().captureToImage().asAndroidBitmap(), bridgePort, "schedule-503")
        compose.onNodeWithTag("student-schedule-content").assertExists()
        compose.onNodeWithText("Synthetic Mobile Mathematics").assertExists()
    }

    private fun changedEncryptedRows(before: Map<String, ByteArray>, after: Map<String, ByteArray>): Int =
        before.keys.intersect(after.keys).count { key -> !before.getValue(key).contentEquals(after.getValue(key)) }

    @After
    fun cleanup() = runBlocking {
        runCatching { database?.close() }
        runCatching { databaseFile?.let(::deleteDatabaseFiles) }
        publishSanitizedReceipt()
    }

    private fun openStore(
        context: OfflineContext,
        keys: MemoryTestKeyProvider,
        time: OfflineTimeSource,
        source: OfflineTrustedJwksSource,
        signer: TestGrantSigner,
        runId: String? = null,
    ): Pair<OfflinePersistenceDatabase, OfflineSnapshotStore> {
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val name = runId?.let { "ls-sp02-05-$it.db" }
            ?: "ls-sp02-05-${InstrumentationRegistry.getArguments().getString("runId")}.db"
        val db = Room.databaseBuilder(appContext, OfflinePersistenceDatabase::class.java, name)
            .allowMainThreadQueries().build()
        return db to OfflineSnapshotStore(db, keys, time, OfflineGrantVerifier(source), TestOfflineDenialMarker())
    }

    private fun fetchBridgeContext(base: String): JSONObject {
        val request = Request.Builder().url("$base/context").get().build()
        return OkHttpClient().newCall(request).execute().use { response ->
            assertEquals("One-shot synthetic context bridge must respond", 200, response.code)
            JSONObject(response.body?.string().orEmpty())
        }
    }

    private fun publishUiScreenshot(bitmap: Bitmap, bridgePort: Int, label: String) {
        require(label in setOf("subjects-offline", "schedule-offline", "schedule-503", "schedule-recovered"))
        val bytes = ByteArrayOutputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "UI screenshot encoding failed" }
            output.toByteArray()
        }
        check(bytes.size in 8..1_000_000) { "UI screenshot size is outside the evidence limit" }
        val response = OkHttpClient().newCall(
            Request.Builder()
                .url("http://10.0.2.2:$bridgePort/visual/$label")
                .post(bytes.toRequestBody("image/png".toMediaType()))
                .build(),
        ).execute().use { it.code }
        assertEquals("Run-owned synthetic UI screenshot must be persisted", 204, response)
    }

    private fun postJson(
        client: OkHttpClient,
        url: String,
        body: JSONObject,
        eventPath: String? = null,
        requestCorrelationId: String? = null,
    ): JSONObject {
        val correlationId = requestCorrelationId ?: eventPath?.let { UUID.randomUUID().toString() }
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .apply { correlationId?.let { header("X-Correlation-ID", it) } }
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (error: IOException) {
            if (eventPath == "/auth/mobile/login" && correlationId != null) {
                sanitizedFailure = SanitizedTransportFailureFactory.from(
                    error,
                    correlationId,
                    TransportFailurePhase.BEFORE_LOGIN,
                ).toJson()
            }
            throw error
        }
        return response.use { response ->
                if (eventPath != null && correlationId != null) events += event(correlationId, "POST", eventPath, response.code)
                assertTrue("Synthetic service operation failed", response.isSuccessful)
                JSONObject(response.body?.string().orEmpty())
            }
    }

    private fun diagnosticAuthClient(
        correlationId: String,
        failurePhase: TransportFailurePhase = TransportFailurePhase.BEFORE_LOGIN,
    ): OkHttpClient {
        val eventSequence = SanitizedTransportEventSequence(correlationId)
        return OkHttpClient.Builder()
        .eventListenerFactory {
            object : EventListener() {
                private fun record(call: Call, stage: String, failureClass: String? = null, category: String? = null) {
                    val cursor = eventSequence.next(call.request())
                    transportEvents += SanitizedTransportEventFactory.create(
                        correlationId = cursor.correlationId,
                        sequence = cursor.sequence,
                        elapsedMs = cursor.elapsedMs,
                        stage = stage,
                        exceptionClass = failureClass,
                        category = category,
                    ).toJson()
                }

                private fun recordFailure(call: Call, stage: String, error: IOException) {
                    val cursor = eventSequence.next(call.request())
                    val failure = SanitizedTransportFailureFactory.from(
                        error,
                        cursor.correlationId,
                        failurePhase,
                    )
                    transportEvents += SanitizedTransportEventFactory.create(
                        cursor.correlationId,
                        cursor.sequence,
                        cursor.elapsedMs,
                        stage,
                        failure.exceptionClass,
                        failure.category,
                    ).toJson()
                }

                override fun dnsStart(call: Call, domainName: String) = record(call, "dns_start")
                override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) = record(call, "dns_end")
                override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) = record(call, "connect_start")
                override fun connectFailed(
                    call: Call,
                    inetSocketAddress: InetSocketAddress,
                    proxy: Proxy,
                    protocol: Protocol?,
                    ioe: IOException,
                ) {
                    recordFailure(call, "connect_failed", ioe)
                }
                override fun secureConnectStart(call: Call) = record(call, "tls_start")
                override fun secureConnectEnd(call: Call, handshake: Handshake?) = record(call, "tls_end")
                override fun connectEnd(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?) = record(call, "connect_end")
                override fun connectionAcquired(call: Call, connection: Connection) = record(call, "connection_acquired")
                override fun requestHeadersStart(call: Call) = record(call, "request_headers_start")
                override fun requestHeadersEnd(call: Call, request: Request) = record(call, "request_headers_end")
                override fun responseHeadersStart(call: Call) = record(call, "response_headers_start")
                override fun responseHeadersEnd(call: Call, response: Response) = record(call, "response_headers_end")
                override fun callFailed(call: Call, ioe: IOException) {
                    recordFailure(call, "call_failed", ioe)
                }
            }
        }
        .build()
    }

    private fun mark(phase: LiveSubjectsSchedulePhase) {
        currentPhase = phase.wireValue
        phases += phase.wireValue
    }

    private fun publishSanitizedReceipt() {
        val arguments = InstrumentationRegistry.getArguments()
        val bridgePort = arguments.getString("bridgePort")?.toIntOrNull()?.takeIf { it in 1024..65535 }
        val runId = arguments.getString("runId")?.takeIf { it.matches(Regex("^[a-f0-9]{32}$")) }
        if (bridgePort == null || runId == null) {
            reportReceiptPublication("invalid_arguments")
            return
        }
        val eventsJson = JSONArray().also { array -> events.forEach(array::put) }
        val phasesJson = JSONArray().also { array -> phases.forEach(array::put) }
        val transportJson = JSONArray().also { array -> transportEvents.forEach(array::put) }
        val probesJson = JSONArray().also { array -> probeResults.forEach(array::put) }
        val body = compactReceiptPayload(runId, eventsJson, phasesJson, probesJson, transportJson)
        val bodyJson = body.toString()
        val withinReceiptBounds = eventsJson.length() <= 20 && phasesJson.length() <= LiveSubjectsSchedulePhase.entries.size
            && probesJson.length() <= 1 && transportJson.length() <= 50 && bodyJson.length <= 8192
        reportReceiptShape(
            events = eventsJson.length(), phases = phasesJson.length(), probes = probesJson.length(),
            transportEvents = transportJson.length(), bodyLength = bodyJson.length, withinBounds = withinReceiptBounds,
        )
        try {
            OkHttpClient().newCall(
                Request.Builder()
                    .url("http://10.0.2.2:$bridgePort/results")
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .build(),
            ).execute().use { response ->
                val rejectionCode = if (response.code >= 400) {
                    response.body?.string()?.let { body ->
                        runCatching { JSONObject(body).optString("rejectionCode").takeIf(::isAllowedReceiptRejection) }
                            .getOrNull()
                    }
                } else null
                reportReceiptPublication(
                    outcome = when {
                        response.code == 200 -> "accepted"
                        response.code >= 400 -> "rejected"
                        else -> "unexpected_failure"
                    },
                    status = response.code,
                    rejectionCode = rejectionCode,
                )
            }
        } catch (error: IOException) {
            reportReceiptPublication("transport_failure", exceptionClass = allowlistedReceiptException(error))
        } catch (_: Exception) {
            reportReceiptPublication("unexpected_failure")
        }
    }

    private fun allowlistedReceiptException(error: IOException): String = when (error) {
        is SocketTimeoutException -> "SocketTimeoutException"
        is UnknownHostException -> "UnknownHostException"
        is ConnectException -> "ConnectException"
        else -> "IOException"
    }

    private fun reportReceiptPublication(
        outcome: String,
        status: Int? = null,
        exceptionClass: String? = null,
        rejectionCode: String? = null,
    ) {
        val marker = JSONObject()
            .put("outcome", outcome)
            .put("status", status ?: JSONObject.NULL)
            .put("exceptionClass", exceptionClass ?: JSONObject.NULL)
            .put("rejectionCode", rejectionCode ?: JSONObject.NULL)
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putString("ls_sp02_05_receipt", marker.toString())
        })
    }

    private fun compactReceiptPayload(
        runId: String,
        eventsJson: JSONArray,
        phasesJson: JSONArray,
        probesJson: JSONArray,
        transportJson: JSONArray,
    ): JSONObject {
        val pathCodes = listOf(
            "/auth/mobile/login", "/auth/me", "/student-portal/subjects", "/student-portal/schedule",
            "/bridge/active-session", "/bridge/health", "/bridge/backend-auth-probe",
        )
        val stageCodes = listOf(
            "dns_start", "dns_end", "connect_start", "connect_end", "connect_failed", "tls_start", "tls_end",
            "connection_acquired", "request_headers_start", "request_headers_end",
            "response_headers_start", "response_headers_end", "call_failed",
        )
        val exceptionNames = listOf(
            "SocketTimeoutException", "UnknownHostException", "ConnectException", "SSLException",
            "EOFException", "SocketException", "IOException",
        )
        val exceptionCategories = listOf(
            "timeout", "dns_resolution", "connect_failure", "tls_failure", "connection_closed", "socket_failure", "io_other",
        )
        val phaseCodes = LiveSubjectsSchedulePhase.entries.map { it.wireValue }
        val correlations = LinkedHashMap<String, Int>()
        fun correlationIndex(value: String): Int {
            requireUuid(value)
            return correlations.getOrPut(value.lowercase()) { correlations.size }
        }
        val compactEvents = JSONArray()
        for (index in 0 until eventsJson.length()) {
            val event = eventsJson.getJSONObject(index)
            val correlation = correlationIndex(event.getString("correlationId"))
            val method = when (event.getString("method")) {
                "GET" -> 0
                "POST" -> 1
                else -> error("Unsupported sanitized event method")
            }
            val path = event.getString("path")
            compactEvents.put(JSONArray().put(correlation).put(method)
                .put(pathCodes.indexOf(path).also { require(it >= 0) }).put(event.getInt("status")))
        }
        val compactPhases = JSONArray()
        for (index in 0 until phasesJson.length()) {
            val phaseIndex = phaseCodes.indexOf(phasesJson.getString(index))
            require(phaseIndex >= 0)
            compactPhases.put(phaseIndex)
        }
        fun compactFailure(value: JSONObject?): Any {
            if (value == null) return JSONObject.NULL
            val correlation = correlationIndex(value.getString("correlationId"))
            val phase = when (value.getString("phase")) {
                "before_login" -> 0
                "backend_auth_probe" -> 1
                else -> error("Unsupported sanitized failure phase")
            }
            val exception = exceptionNames.indexOf(value.getString("exceptionClass"))
            val category = exceptionCategories.indexOf(value.getString("category"))
            require(exception >= 0 && category == exception)
            return JSONArray().put(correlation).put(phase).put(exception).put(category)
        }
        val compactProbes = JSONArray()
        for (index in 0 until probesJson.length()) {
            val probe = probesJson.getJSONObject(index)
            val correlation = correlationIndex(probe.getString("correlationId"))
            val category = when (probe.getString("category")) {
                "expected_status" -> 0
                "unexpected_status" -> 1
                else -> 2 + exceptionCategories.indexOf(probe.getString("category")).also { require(it >= 0) }
            }
            compactProbes.put(JSONArray().put(correlation).put(probe.getInt("expectedStatus"))
                .put(if (probe.isNull("actualStatus")) -1 else probe.getInt("actualStatus"))
                .put(probe.getLong("latencyMs")).put(category))
        }
        val groupedTransport = LinkedHashMap<Int, JSONArray>()
        for (index in 0 until transportJson.length()) {
            val event = transportJson.getJSONObject(index)
            val correlation = correlationIndex(event.getString("correlationId"))
            val stage = stageCodes.indexOf(event.getString("stage"))
            require(stage >= 0)
            val exception = if (event.isNull("exceptionClass")) -1 else exceptionNames.indexOf(event.getString("exceptionClass"))
            val category = if (event.isNull("category")) -1 else exceptionCategories.indexOf(event.getString("category"))
            require(exception >= -1 && category >= -1)
            groupedTransport.getOrPut(correlation) { JSONArray() }.put(
                JSONArray().put(event.getInt("sequence")).put(event.getLong("elapsedMs"))
                    .put(stage).put(exception).put(category),
            )
        }
        val transportGroups = JSONArray()
        groupedTransport.forEach { (correlation, groupEvents) ->
            transportGroups.put(JSONArray().put(correlation).put(groupEvents))
        }
        return JSONObject()
            .put("schemaVersion", 2)
            .put("runId", runId)
            .put("correlations", JSONArray().also { array -> correlations.keys.forEach(array::put) })
            .put("events", compactEvents)
            .put("phases", compactPhases)
            .put("failure", compactFailure(sanitizedFailure))
            .put("probeFailure", compactFailure(sanitizedProbeFailure))
            .put("probes", compactProbes)
            .put("transportGroups", transportGroups)
    }

    private fun reportReceiptShape(
        events: Int,
        phases: Int,
        probes: Int,
        transportEvents: Int,
        bodyLength: Int,
        withinBounds: Boolean,
    ) {
        val bucket = when {
            bodyLength <= 2048 -> "0_2k"
            bodyLength <= 4096 -> "2_4k"
            bodyLength <= 8192 -> "4_8k"
            else -> "over_8k"
        }
        val marker = JSONObject()
            .put("eventCount", events).put("phaseCount", phases).put("probeCount", probes)
            .put("transportEventCount", transportEvents).put("bodySizeBucket", bucket)
            .put("withinBounds", withinBounds)
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putString("ls_sp02_05_receipt_shape", marker.toString())
        })
    }

    private fun isAllowedReceiptRejection(value: String): Boolean = value in setOf(
        "body_limit", "run_id_mismatch", "events_shape/count", "phases_shape/count",
        "probe_shape", "transport_shape/count", "correlation_or_sequence", "other",
    )

    private fun event(correlationId: String, method: String, path: String, status: Int) =
        JSONObject().put("correlationId", correlationId).put("method", method).put("path", path).put("status", status)

    private fun deleteDatabaseFiles(file: File) {
        listOf(file, File(file.path + "-wal"), File(file.path + "-shm"), File(file.path + "-journal")).forEach { it.delete() }
    }

    private fun appDatabaseFile(runId: String): File =
        ApplicationProvider.getApplicationContext<Context>().getDatabasePath("ls-sp02-05-$runId.db")

    private fun requireUuid(value: String) {
        require(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$").matches(value))
    }

    private class MemoryTestKeyProvider : OfflineCryptoKeyProvider {
        private val keys = mutableMapOf<String, ByteArray>()
        private val indexKey = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
        override fun encryptNewRecord(plainText: ByteArray, aad: ByteArray): Pair<String, OfflineCiphertext> {
            val alias = "android-test-${UUID.randomUUID()}"
            val key = ByteArray(32).also(java.security.SecureRandom()::nextBytes)
            keys[alias] = key
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.updateAAD(aad)
            return alias to OfflineCiphertext(cipher.iv, cipher.doFinal(plainText))
        }
        override fun decryptRecord(alias: String, nonce: ByteArray, cipherText: ByteArray, aad: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keys[alias] ?: throw OfflinePersistenceUnavailableException(), "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(cipherText)
        }
        override fun opaquePartitionTag(canonicalPartition: ByteArray): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(indexKey, "HmacSHA256"))
            return b64(mac.doFinal(canonicalPartition))
        }
        override fun deleteRecordKey(alias: String) { keys.remove(alias) }
        override fun deleteAllRecordKeys() { keys.clear() }
        override fun deleteAllOfflineKeys() { keys.clear() }
    }

    private class TestGrantSigner {
        private val pair: KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        private val publicKey = pair.public as ECPublicKey
        private val kid = b64(MessageDigest.getInstance("SHA-256").digest(publicKey.encoded))
        val jwk = OfflinePublicJwk(kid, "EC", "P-256", b64(fixed(publicKey.w.affineX)), b64(fixed(publicKey.w.affineY)))

        fun issue(context: OfflineContext, iat: Long): String {
            val header = b64("""{"alg":"ES256","kid":"$kid","typ":"lumino-offline-grant+jwt"}""".toByteArray())
            val modules = """{"module":"subjects","methods":["GET"],"filters":{}},{"module":"schedule","methods":["GET"],"filters":{}}"""
            val payload = """{"iss":"lumino-backend","aud":"lumino-mobile-offline","v":1,"jti":"${UUID.randomUUID()}","iat":$iat,"nbf":$iat,"exp":${iat + 28800},"sub":"${context.userId}","sid":"${context.sessionId}","cnf":{"jkt":"${context.deviceThumbprint}"},"schoolId":"${context.institutionId}","role":"STUDENT","studentId":"${context.studentId}","authVersion":${context.authVersion},"contextRevision":"${context.contextRevision}","modules":[$modules],"scope":"READ_ONLY_LOCAL"}"""
            val input = "$header.${b64(payload.toByteArray())}"
            val signature = Signature.getInstance("SHA256withECDSA").apply { initSign(pair.private); update(input.toByteArray(Charsets.US_ASCII)) }.sign()
            return "$input.${b64(derToRaw(signature))}"
        }
    }

    private companion object {
        fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        fun fixed(value: BigInteger): ByteArray {
            val bytes = value.toByteArray().let { if (it.size == 33 && it[0] == 0.toByte()) it.copyOfRange(1, 33) else it }
            return ByteArray(32 - bytes.size) + bytes
        }
        fun derToRaw(der: ByteArray): ByteArray {
            var i = 2
            require(der[i++] == 0x02.toByte())
            val rLength = der[i++].toInt() and 0xff
            val r = der.copyOfRange(i, i + rLength); i += rLength
            require(der[i++] == 0x02.toByte())
            val sLength = der[i++].toInt() and 0xff
            val s = der.copyOfRange(i, i + sLength)
            fun part(raw: ByteArray): ByteArray {
                val value = raw.dropWhile { it == 0.toByte() }.toByteArray()
                require(value.size <= 32)
                return ByteArray(32 - value.size) + value
            }
            return part(r) + part(s)
        }
    }
}
