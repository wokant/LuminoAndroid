package com.wokant.luminostudy.offline

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.data.remote.AuthApi
import com.wokant.luminostudy.auth.data.remote.LoginRequestDto
import com.wokant.luminostudy.auth.data.remote.MobileLoginResponseDto
import com.wokant.luminostudy.auth.data.remote.RefreshRequestDto
import com.wokant.luminostudy.auth.data.remote.RefreshResponseDto
import com.wokant.luminostudy.auth.data.security.RefreshTokenStore
import com.wokant.luminostudy.auth.data.security.SessionTokenManager
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.MobileContextStore
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.network.SessionAuthenticator
import com.wokant.luminostudy.studentdashboard.data.GrantBoundOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardException
import com.wokant.luminostudy.studentdashboard.data.OfflineDashboardSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.DisabledOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicYearNameDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextEnrollmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceItemDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceSummaryDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentDashboardResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAcademicPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherUserDto
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.io.IOException
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response as OkHttpResponse
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import kotlinx.serialization.json.Json
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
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
    private lateinit var marker: TestOfflineDenialMarker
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
        marker = TestOfflineDenialMarker()
        grantSigner = TestGrantSigner()
        val jwksSource = OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }
        store = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(jwksSource), marker)
        context = testContext()
        partition = OfflinePartition(context, OfflineModule.GRADES)
    }

    @After
    fun tearDown() = runBlocking {
        runCatching { store.invalidateAll() }
        database.close()
    }

    @Test
    fun grantStatusUnauthorizedBlocksAccessWithoutIssuingOrRemovingSnapshots() = runBlocking<Unit> {
        val fixture = grantStatusFixture { Response.error(401, "synthetic unauthorized".toResponseBody()) }

        fixture.assertRejectedWithoutRenewal()

        assertTrue(marker.isPresent())
        assertNull(fixture.resolver.currentFor(StudentDashboardContext(context.institutionId)))
        assertEquals(2, database.grants().all().size)
        assertEquals(2, database.envelopes().all().size)
        val reopened = fixture.newStore()
        for (scope in fixture.partitions) {
            assertFalse(store.activateAuthorizedPartition(scope))
            assertNull(store.read(scope))
            assertFalse(reopened.activateAuthorizedPartition(scope))
            assertNull(reopened.read(scope))
        }
    }

    @Test
    fun grantStatusForbiddenBlocksRenewalAndInvalidatesTheSignedScope() = runBlocking<Unit> {
        val fixture = grantStatusFixture { Response.error(403, "synthetic forbidden".toResponseBody()) }
        val aliases = database.envelopes().all().map { it.keyAlias } + database.grants().all().map { it.keyAlias }

        fixture.assertRejectedWithoutRenewal()

        assertTrue(marker.isPresent())
        assertNull(fixture.resolver.currentFor(StudentDashboardContext(context.institutionId)))
        assertTrue(database.envelopes().all().isEmpty())
        assertEquals(1, database.grants().all().size)
        assertTrue(aliases.none(provider::containsKey))
        val reopened = fixture.newStore()
        for (scope in fixture.partitions) {
            assertFalse(reopened.activateAuthorizedPartition(scope))
            assertNull(reopened.read(scope))
        }
    }

    @Test
    fun transientGrantStatusCannotReopenSuspendedOrRestartedAuthorization() = runBlocking<Unit> {
        var transportFailure = false
        val fixture = grantStatusFixture {
            if (transportFailure) throw IOException("Synthetic status unavailable")
            Response.error(503, "synthetic unavailable".toResponseBody())
        }

        fixture.assertRejectedWithoutRenewal()

        assertFalse(marker.isPresent())
        assertNotNull(fixture.resolver.currentFor(StudentDashboardContext(context.institutionId)))
        for (scope in fixture.partitions) assertNotNull(store.read(scope))
        val reopened = fixture.newStore()
        for (scope in fixture.partitions) {
            assertFalse(reopened.activateAuthorizedPartition(scope))
            assertNull(reopened.read(scope))
        }

        store.closeForOnlineRevalidation()
        transportFailure = true
        fixture.assertRejectedWithoutRenewal()
        assertFalse(marker.isPresent())
        assertEquals(1, database.grants().all().size)
        assertEquals(2, database.envelopes().all().size)
        for (scope in fixture.partitions) {
            assertFalse(store.activateAuthorizedPartition(scope))
            assertNull(store.read(scope))
        }
    }

    private suspend fun grantStatusFixture(
        statusResponse: () -> Response<OfflineGrantStatusResponseDto>,
    ): GrantStatusFixture {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val accepted = store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000), jwks,
            context.userId, context.institutionId, context.role, context.deviceThumbprint, modules, store.captureWriteGeneration(),
        )
        val partitions = modules.map { OfflinePartition(context, it) }
        for (scope in partitions) {
            assertTrue(store.activateAuthorizedPartition(scope))
            store.save(scope, "SYNTHETIC_STATUS_CANARY".toByteArray(), time.wallClockMillis())
        }
        val selected = MobileContext(context.institutionId, MobileRole.STUDENT)
        val user = SessionUser(
            context.userId, "", "Synthetic", "Student",
            listOf(SchoolMembership(context.institutionId, "Synthetic School", setOf(MobileRole.STUDENT))),
        )
        val resolver = GrantBoundOfflineAcademicContextResolver({ user }, { selected })
        resolver.activate(user.id, selected.schoolId, selected.role, accepted.context)
        val jti = accepted.grant.verified.claims.jti
        val calls = mutableListOf<String>()
        val api = object : OfflineGrantApi {
            override suspend fun status(schoolId: String, request: OfflineGrantStatusRequestDto): Response<OfflineGrantStatusResponseDto> {
                calls += "status"
                assertEquals(selected.schoolId, schoolId)
                assertEquals(jti, request.jti)
                return statusResponse()
            }

            override suspend fun jwks(): Response<OfflineGrantJwksResponseDto> = unexpected("jwks")
            override suspend fun challenge(schoolId: String, request: OfflineGrantChallengeRequestDto): Response<OfflineGrantChallengeResponseDto> =
                unexpected("challenge")
            override suspend fun issue(schoolId: String, request: OfflineGrantIssueRequestDto): Response<OfflineGrantIssueResponseDto> =
                unexpected("issue")

            private fun unexpected(endpoint: String): Nothing {
                calls += endpoint
                error("Unexpected grant request after failed validation")
            }
        }
        val contextStore = object : MobileContextStore {
            override fun read(userId: String) = selected.takeIf { userId == user.id }
            override fun write(userId: String, context: MobileContext) = Unit
            override fun clear() = Unit
        }
        val coordinator = BackendOfflineGrantCoordinator(api, BackendOfflineGrantTrust(api), AndroidOfflineKeyStore(), store, resolver, contextStore)
        // Install the matching in-memory receipt after real signature acceptance by the store.
        // This setup isolates the status branch from the hardware PoP required to issue on-device.
        val receipt = BackendOfflineGrantCoordinator::class.java.getDeclaredField("currentGrant").apply { isAccessible = true }
        val constructor = receipt.type.getDeclaredConstructor(String::class.java, String::class.java, String::class.java)
            .apply { isAccessible = true }
        receipt.set(coordinator, constructor.newInstance(user.id, selected.schoolId, jti))
        return GrantStatusFixture(resolver, partitions, coordinator, selected, user.id, calls) {
            OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }), marker)
        }
    }

    private class GrantStatusFixture(
        val resolver: GrantBoundOfflineAcademicContextResolver,
        val partitions: List<OfflinePartition>,
        val coordinator: BackendOfflineGrantCoordinator,
        val context: MobileContext,
        val userId: String,
        val calls: MutableList<String>,
        val newStore: () -> OfflineSnapshotStore,
    ) {
        suspend fun assertRejectedWithoutRenewal() {
            calls.clear()
            assertFalse(coordinator.authorizeOnlineContext(userId, context.schoolId, context.role))
            assertEquals(listOf("status"), calls)
        }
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
    fun newStoreRequiresOnlineRevalidationBeforeReadingPersistedAttendanceGrants() = runBlocking {
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val baseModules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, baseModules, time.wallClockMillis() / 1000),
            jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            baseModules, expectedContext = context,
        )
        val periods = listOf("123e4567-e89b-42d3-a456-426614174111", "123e4567-e89b-42d3-a456-426614174112")
        periods.forEach { period ->
            store.acceptAndStoreIssuedGrant(
                grantSigner.issueForModules(context, setOf(OfflineModule.ATTENDANCE), time.wallClockMillis() / 1000, academicPeriodId = period),
                jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
                setOf(OfflineModule.ATTENDANCE), expectedAcademicPeriodId = period, expectedContext = context,
            )
        }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), TestOfflineDenialMarker())
        assertNull("Multiple signed Attendance periods must not choose a default", reopened.uniqueAuthorizedPeriod(context, OfflineModule.ATTENDANCE))
        assertTrue(periods.all { reopened.authorizedGrantId(OfflinePartition(context, OfflineModule.ATTENDANCE, it)) != null })

        val exact = OfflinePartition(context, OfflineModule.ATTENDANCE, periods.first())
        assertFalse("A process restart must not reactivate a stored grant", reopened.activateFromStoredGrant(exact))
        assertNull(reopened.read(exact))

        reopened.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, setOf(OfflineModule.ATTENDANCE), time.wallClockMillis() / 1000, academicPeriodId = periods.first()),
            jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            setOf(OfflineModule.ATTENDANCE), expectedGeneration = reopened.captureWriteGeneration(),
            expectedAcademicPeriodId = periods.first(), expectedContext = context,
        )
        assertTrue(reopened.activateFromStoredGrant(exact))
        reopened.save(exact, "SYNTHETIC_ATTENDANCE_PERIOD_1".toByteArray(), time.wallClockMillis())
        assertArrayEquals("SYNTHETIC_ATTENDANCE_PERIOD_1".toByteArray(), reopened.read(exact)?.allowlistedPayload)
        val unauthorized = OfflinePartition(context, OfflineModule.ATTENDANCE, "123e4567-e89b-42d3-a456-426614174113")
        assertFalse(reopened.activateFromStoredGrant(unauthorized))
        assertNull(reopened.read(unauthorized))
    }

    @Test
    fun attendanceScopeRejectsWrongPeriodOrContextAndExpiresWithoutRenewal() = runBlocking {
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val period = "123e4567-e89b-42d3-a456-426614174111"
        val signed = grantSigner.issueForModules(context, setOf(OfflineModule.ATTENDANCE), time.wallClockMillis() / 1000, academicPeriodId = period)
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking {
                store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId, context.role,
                    context.deviceThumbprint, setOf(OfflineModule.ATTENDANCE),
                    expectedAcademicPeriodId = "123e4567-e89b-42d3-a456-426614174112", expectedContext = context)
            }
        }
        val wrongContext = context.copy(sessionId = "123e4567-e89b-42d3-a456-426614174099")
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking {
                store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId, context.role,
                    context.deviceThumbprint, setOf(OfflineModule.ATTENDANCE),
                    expectedAcademicPeriodId = period, expectedContext = wrongContext)
            }
        }
        store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId, context.role,
            context.deviceThumbprint, setOf(OfflineModule.ATTENDANCE), expectedAcademicPeriodId = period, expectedContext = context)
        val partition = OfflinePartition(context, OfflineModule.ATTENDANCE, period)
        assertEquals(period, store.uniqueAuthorizedPeriod(context, OfflineModule.ATTENDANCE))
        assertNotNull(store.authorizedGrantId(partition))
        time.advance(8 * 60 * 60 * 1000L)
        assertNull(store.uniqueAuthorizedPeriod(context, OfflineModule.ATTENDANCE))
        assertNull(store.authorizedGrantId(partition))
        assertFalse(store.activateFromStoredGrant(partition))
    }

    @Test
    fun activeOfflineContextUsesOnlyUniqueAuthorizedSignedPeriod() = runBlocking {
        val period = attendanceDto().periods.single().id
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, setOf(OfflineModule.ATTENDANCE), time.wallClockMillis() / 1000, academicPeriodId = period),
            jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            setOf(OfflineModule.ATTENDANCE), expectedAcademicPeriodId = period, expectedContext = context,
        )
        val partition = OfflinePartition(context, OfflineModule.ATTENDANCE, period)
        assertTrue(store.activateFromStoredGrant(partition))
        val payload = com.wokant.luminostudy.studentdashboard.data.OfflineAcademicSnapshotCodec
            .encodeAttendance(attendanceDto(), period, "123e4567-e89b-42d3-a456-426614174104")
        store.save(partition, payload, time.wallClockMillis())
        val resolver = object : OfflineAcademicContextResolver {
            override suspend fun currentFor(request: StudentDashboardContext) = context.takeIf { request.schoolId == it.institutionId }
            override suspend fun isOfflineOnly(request: StudentDashboardContext) = true
        }
        val api = AcademicApiFixture()
        val repository = StudentDashboardRemoteRepository(api, store, resolver)
        val restored = repository.loadAttendanceSnapshot(
            StudentDashboardContext(context.institutionId),
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(),
        ).getOrThrow()
        assertTrue(restored.status.offline)
        assertEquals(period, restored.value.periods.single().id)
        assertEquals("2026-03-02", restored.value.items.single().attendanceDate)
        assertEquals(0, api.otherRequests)

        val secondPeriod = "123e4567-e89b-42d3-a456-426614174112"
        store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, setOf(OfflineModule.ATTENDANCE), time.wallClockMillis() / 1000, academicPeriodId = secondPeriod),
            jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            setOf(OfflineModule.ATTENDANCE), expectedAcademicPeriodId = secondPeriod, expectedContext = context,
        )
        assertTrue(repository.loadAttendanceSnapshot(
            StudentDashboardContext(context.institutionId),
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(),
        ).isFailure)
        assertEquals(0, api.otherRequests)
    }

    @Test
    fun attendanceRevocationBlocksBeforePurgeAndSurvivesStoreRecreation() = runBlocking {
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val period = "123e4567-e89b-42d3-a456-426614174111"
        store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, setOf(OfflineModule.ATTENDANCE), time.wallClockMillis() / 1000, academicPeriodId = period),
            jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            setOf(OfflineModule.ATTENDANCE), expectedAcademicPeriodId = period, expectedContext = context,
        )
        val partition = OfflinePartition(context, OfflineModule.ATTENDANCE, period)
        assertTrue(store.activateFromStoredGrant(partition))
        store.save(partition, "SYNTHETIC_REVOKED_ATTENDANCE".toByteArray(), time.wallClockMillis())
        provider.failRecordKeyDeletion = true
        assertThrows(OfflinePersistenceUnavailableException::class.java) {
            runBlocking { store.invalidateScope(partition) }
        }
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))

        provider.failRecordKeyDeletion = false
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), TestOfflineDenialMarker())
        assertNull(reopened.restoreStoredGrant(context))
        assertFalse(reopened.activateFromStoredGrant(partition))
        assertNull(reopened.read(partition))
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
    }

    @Test
    fun storedStudentGrantDoesNotAuthorizeNewStoreAndFreshGrantExpiresNormally() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val generation = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000)
        store.acceptAndStoreIssuedGrant(
            compactJws = signed,
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = modules,
            expectedGeneration = generation,
        )

        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), marker)
        assertNotNull(reopened.restoreStoredGrant(context))
        val subjects = OfflinePartition(context, OfflineModule.SUBJECTS)
        assertFalse(reopened.activateAuthorizedPartition(subjects))
        assertNull(reopened.read(subjects))

        reopened.invalidateAll()
        assertNull(reopened.restoreStoredGrant(context))
        val denyMarker = database.grants().all().single()
        assertEquals("lumino-offline-authorization-blocked-v1", denyMarker.opaqueContextKey)
        assertTrue(denyMarker.keyAlias.isEmpty())
        assertTrue(denyMarker.nonce.isEmpty())
        assertTrue(denyMarker.ciphertext.isEmpty())

        val renewedGeneration = reopened.captureWriteGeneration()
        reopened.acceptAndStoreIssuedGrant(
            compactJws = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000),
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = modules,
            expectedGeneration = renewedGeneration,
        )
        time.advance(8 * 60 * 60 * 1000L)
        assertNull(reopened.restoreStoredGrant(context))
    }

    @Test
    fun newStoreStaysClosedAfterConcurrentInvalidationStorageFailuresUntilFreshGrant() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val subjects = OfflinePartition(context, OfflineModule.SUBJECTS)
        val payload = "SYNTHETIC_AUTHORIZED_SUBJECTS".toByteArray()
        suspend fun accept(target: OfflineSnapshotStore) =
            target.acceptAndStoreIssuedGrant(
                grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000),
                jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
                modules, target.captureWriteGeneration(),
            )
        val first = accept(store)
        assertTrue(store.activateAuthorizedPartition(subjects))
        store.save(subjects, payload, time.wallClockMillis())
        val persistedGrant = database.grants().all().single()
        val persistedSnapshot = database.envelopes().all().single()

        marker.failWrites = true
        rejectMarkerWrites()
        provider.failRecordKeyDeletion = true
        try {
            val failure = runCatching { store.blockAfterContextChange() }.exceptionOrNull()
            assertTrue(failure is OfflinePersistenceUnavailableException)
            assertFalse(store.activateAuthorizedPartition(subjects))
            assertNull(store.read(subjects))
            assertFalse(marker.isPresent())
            assertArrayEquals(persistedGrant.ciphertext, database.grants().all().single().ciphertext)
            assertArrayEquals(persistedSnapshot.ciphertext, database.envelopes().all().single().ciphertext)
            assertTrue(provider.containsKey(persistedGrant.keyAlias))
            assertTrue(provider.containsKey(persistedSnapshot.keyAlias))
        } finally {
            marker.failWrites = false
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS reject_block_marker")
            provider.failRecordKeyDeletion = false
        }
        val restarted = OfflineSnapshotStore(
            database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }), marker,
        )
        assertFalse(restarted.activateAuthorizedPartition(subjects))
        assertNull(restarted.read(subjects))

        val fresh = accept(restarted)
        assertTrue(fresh.grant.verified.claims.jti != first.grant.verified.claims.jti)
        assertTrue(restarted.activateAuthorizedPartition(subjects))
        assertArrayEquals(payload, restarted.read(subjects)?.allowlistedPayload)
    }

    @Test
    fun sessionRotationKeepsOnlyNewestVerifiedGrantAndRejectsLatePriorIssue() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val now = time.wallClockMillis() / 1000
        val previousPartition = OfflinePartition(context, OfflineModule.SUBJECTS)
        val rotated = context.copy(sessionId = "123e4567-e89b-42d3-a456-426614174098")
        val rotatedPartition = OfflinePartition(rotated, OfflineModule.SUBJECTS)
        suspend fun accept(issuedContext: OfflineContext, generation: Long) =
            store.acceptAndStoreIssuedGrant(
                grantSigner.issueForModules(issuedContext, modules, now), jwks,
                issuedContext.userId, issuedContext.institutionId, issuedContext.role,
                issuedContext.deviceThumbprint, modules, generation,
            )

        accept(context, store.captureWriteGeneration())
        store.activateAfterVerifiedContext(previousPartition)
        store.save(previousPartition, "SYNTHETIC_OLD_SESSION".toByteArray(), time.wallClockMillis())
        val priorGrantAlias = database.grants().all().single().keyAlias
        val generationBeforeRotation = store.captureWriteGeneration()
        accept(rotated, generationBeforeRotation)

        assertFalse(provider.containsKey(priorGrantAlias))
        assertEquals(1, database.grants().all().size)
        assertTrue(runCatching { accept(context, generationBeforeRotation) }.exceptionOrNull() is OfflineGrantRejectedException)
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }), marker)
        assertNotNull(reopened.restoreStoredGrant(rotated))
        assertFalse(reopened.activateAuthorizedPartition(previousPartition))
        assertFalse(reopened.activateAuthorizedPartition(rotatedPartition))
        assertNull(reopened.read(previousPartition))
        assertNull(reopened.read(rotatedPartition))
        assertTrue(store.activateAuthorizedPartition(rotatedPartition))
        val downloaded = "SYNTHETIC_NEW_SESSION".toByteArray()
        store.save(rotatedPartition, downloaded, time.wallClockMillis())
        assertArrayEquals(downloaded, store.read(rotatedPartition)?.allowlistedPayload)
    }

    @Test
    fun freshlyIssuedGrantIsNeverPersistedBeforeExactStart() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val issuedAt = time.wallClockMillis() / 1000 + 1
        val generation = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, issuedAt)
        val acceptance = async(start = CoroutineStart.UNDISPATCHED) {
            store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
                context.role, context.deviceThumbprint, modules, generation)
        }
        assertFalse(acceptance.isCompleted)
        assertTrue(database.grants().all().isEmpty())
        time.advance(1000)
        val accepted = acceptance.await()
        assertEquals(context, accepted.context)
        assertEquals(issuedAt + 28_800, accepted.grant.verified.claims.expiresAtEpochSeconds)
        assertEquals(1, database.grants().all().size)
    }

    @Test
    fun durableAuthorizationDenialDuringGrantStartWaitPreventsPersistence() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val generation = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000 + 1)
        val acceptance = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
                    context.role, context.deviceThumbprint, modules, generation)
            }
        }
        assertFalse(acceptance.isCompleted)
        store.blockAfterUnauthorizedDurably()
        time.advance(1000)
        assertTrue(acceptance.await().exceptionOrNull() is OfflineGrantRejectedException)
        assertEquals("lumino-offline-authorization-blocked-v1", database.grants().all().single().opaqueContextKey)
        assertNull(store.restoreStoredGrant(context))
    }

    @Test
    fun wallClockAdvanceWithoutMonotonicProgressCannotAcceptGrant() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val generation = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000 + 1)
        val acceptance = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
                    context.role, context.deviceThumbprint, modules, generation)
            }
        }
        time.wall += 1000
        time.elapsed += 999
        assertTrue(acceptance.await().exceptionOrNull() is OfflineGrantRejectedException)
        assertTrue(database.grants().all().isEmpty())
    }

    @Test
    fun bootChangeDuringGrantStartWaitCannotAcceptGrant() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val generation = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000 + 1)
        val acceptance = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
                    context.role, context.deviceThumbprint, modules, generation)
            }
        }
        time.advance(1000)
        time.boot++
        assertTrue(acceptance.await().exceptionOrNull() is OfflineGrantRejectedException)
        assertTrue(database.grants().all().isEmpty())
    }

    @Test
    fun contextInvalidationSerializesWithGrantWriteAndStaysDurable() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val previousGeneration = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000)
        val writing = CompletableDeferred<Unit>()
        val finishWrite = CountDownLatch(1)
        provider.beforeEncryption = {
            writing.complete(Unit)
            check(finishWrite.await(4, TimeUnit.SECONDS))
        }
        val acceptance = async(Dispatchers.IO) {
            store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
                context.role, context.deviceThumbprint, modules, previousGeneration)
        }
        try {
            withTimeout(4_000) { writing.await() }
            val invalidation = async(start = CoroutineStart.UNDISPATCHED) { store.blockAfterContextChange() }
            assertFalse(invalidation.isCompleted)
            finishWrite.countDown()
            acceptance.await()
            invalidation.await()
        } finally {
            finishWrite.countDown()
            provider.beforeEncryption = null
        }
        val staleAcceptance = runCatching {
            store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
                context.role, context.deviceThumbprint, modules, previousGeneration)
        }
        assertTrue(staleAcceptance.exceptionOrNull() is OfflineGrantRejectedException)
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
        assertFalse(store.activateAuthorizedPartition(OfflinePartition(context, OfflineModule.SUBJECTS)))
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }), marker)
        assertNull(reopened.restoreStoredGrant(context))
    }

    @Test
    fun grantResponseArrivingAfterDurableInvalidationCannotClearMarker() = runBlocking {
        val response = CompletableDeferred<String>()
        val requestStarted = CompletableDeferred<Unit>()
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            val generationAtRequest = store.captureWriteGeneration()
            requestStarted.complete(Unit)
            val signed = response.await()
            runCatching { store.acceptAndStoreGrant(signed, context, generationAtRequest) }
        }
        requestStarted.await()
        val signed = grantSigner.issue(context, partition.module, time.wallClockMillis() / 1000)
        store.blockAfterUnauthorizedDurably()
        val markerBeforeResponse = database.grants().all().single()
        response.complete(signed)

        assertTrue(result.await().exceptionOrNull() is OfflineGrantRejectedException)
        val markerAfterResponse = database.grants().all().single()
        assertEquals("lumino-offline-authorization-blocked-v1", markerBeforeResponse.opaqueContextKey)
        assertEquals(markerBeforeResponse.opaqueContextKey, markerAfterResponse.opaqueContextKey)
        assertTrue(markerAfterResponse.ciphertext.isEmpty())
        assertFalse(store.activateAuthorizedPartition(partition))
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), marker)
        assertNull(reopened.restoreStoredGrant(context))
    }

    @Test
    fun failedMarkerWriteDestroysRecordKeysAndPreventsRestore() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val generation = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000)
        store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
            context.role, context.deviceThumbprint, modules, generation)
        val subjects = OfflinePartition(context, OfflineModule.SUBJECTS)
        store.activateAfterVerifiedContext(subjects)
        store.save(subjects, "SYNTHETIC_AUTHORIZED_SUBJECTS".toByteArray(), time.wallClockMillis())
        assertNotNull(store.restoreStoredGrant(context))
        val grantRow = database.grants().all().single()
        val snapshotRow = database.envelopes().all().single()
        assertTrue(provider.containsKey(grantRow.keyAlias))
        assertTrue(provider.containsKey(snapshotRow.keyAlias))

        marker.failWrites = true
        rejectMarkerWrites()
        val failure = runCatching { store.blockAfterUnauthorizedDurably() }.exceptionOrNull()
        assertTrue(failure is OfflinePersistenceUnavailableException)
        assertFalse(provider.containsKey(grantRow.keyAlias))
        assertFalse(provider.containsKey(snapshotRow.keyAlias))
        assertFalse(provider.deletedAllOfflineKeys)
        assertFalse(marker.isPresent())
        assertArrayEquals(grantRow.ciphertext, database.grants().all().single().ciphertext)
        assertArrayEquals(snapshotRow.ciphertext, database.envelopes().all().single().ciphertext)

        // Model a fresh store after the database becomes writable again.
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_block_marker")
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }), marker)
        assertNull(reopened.restoreStoredGrant(context))
        assertFalse(reopened.activateAuthorizedPartition(subjects))
        assertNull(reopened.read(subjects))
    }

    @Test
    fun independentDenialSurvivesRoomAndKeyFailureAcrossStoreRecreation() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val directory = Files.createTempDirectory(app.cacheDir.toPath(), "offline-denial-test-").toFile()
        val independentMarker = FileOfflineDenialMarker(directory)
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        store = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), independentMarker)

        try {
            acceptGrant(context, partition.module)
            store.activateAfterVerifiedContext(partition)
            store.save(partition, "SYNTHETIC_AUTHORIZED_GRADES".toByteArray(), time.wallClockMillis())
            val grantAlias = database.grants().all().single().keyAlias
            rejectMarkerWrites()
            provider.failRecordKeyDeletion = true

            val failure = runCatching { store.blockAfterContextChange() }.exceptionOrNull()
            assertTrue(failure is OfflinePersistenceUnavailableException)
            val restore = runCatching { store.activateAfterVerifiedContext(partition) }.exceptionOrNull()
            assertTrue(restore is OfflinePersistenceUnavailableException)
            val acceptance = runCatching { acceptGrant(context, partition.module) }.exceptionOrNull()
            assertTrue(acceptance is OfflinePersistenceUnavailableException)
            assertNull(store.read(partition))
            assertFalse(provider.deletedAllOfflineKeys)
            assertTrue(provider.containsKey(grantAlias))
            assertNull(database.grants().find("lumino-offline-authorization-blocked-v1"))

            val reopened = OfflineSnapshotStore(
                database, provider, time, OfflineGrantVerifier(source), FileOfflineDenialMarker(directory),
            )
            assertNull(reopened.restoreStoredGrant(context))
            assertFalse(reopened.activateAuthorizedPartition(partition))
            assertNull(reopened.read(partition))
        } finally {
            provider.failRecordKeyDeletion = false
            database.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS reject_block_marker")
            directory.deleteRecursively()
        }
    }

    @Test
    fun roomDenialRemainsWhenIndependentMarkerCannotBeWritten() = runBlocking {
        acceptGrant(context, partition.module)
        val grantAlias = database.grants().all().single().keyAlias
        marker.failWrites = true
        val failure = runCatching { store.blockAfterContextChange() }.exceptionOrNull()
        assertTrue(failure is OfflinePersistenceUnavailableException)
        assertTrue(provider.containsKey(grantAlias))
        assertFalse(marker.isPresent())
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), TestOfflineDenialMarker())
        assertNull(reopened.restoreStoredGrant(context))
    }

    @Test
    fun denialMarkerCannotBeClearedByFailedGrantCommit() = runBlocking {
        acceptGrant(context, partition.module)
        store.blockAfterUnauthorizedDurably()
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_new_grant BEFORE INSERT ON offline_grants
            WHEN NEW.opaqueContextKey <> 'lumino-offline-authorization-blocked-v1'
            BEGIN SELECT RAISE(ABORT, 'synthetic grant write failure'); END
            """.trimIndent(),
        )
        assertTrue(runCatching { acceptGrant(context, partition.module) }.isFailure)
        assertTrue(marker.isPresent())
        assertNull(store.restoreStoredGrant(context))
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_new_grant")

        acceptGrant(context, partition.module)
        assertFalse(marker.isPresent())
        assertNotNull(store.restoreStoredGrant(context))
    }

    @Test
    fun failedIndependentClearAfterGrantCommitRestoresDurableDenial() = runBlocking {
        acceptGrant(context, partition.module)
        store.blockAfterUnauthorizedDurably()
        marker.failClearAfterRemoval = true
        val failure = runCatching { acceptGrant(context, partition.module) }.exceptionOrNull()
        assertTrue(failure is OfflinePersistenceUnavailableException)
        assertTrue(marker.isPresent())
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), marker)
        assertNull(reopened.restoreStoredGrant(context))
    }

    @Test
    fun unreadableIndependentMarkerDeniesRestoreAndAnAlreadyActiveRead() = runBlocking {
        acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "SYNTHETIC_AUTHORIZED_GRADES".toByteArray(), time.wallClockMillis())
        marker.failReads = true
        assertNull(store.read(partition))
        marker.failReads = false
        assertTrue(marker.isPresent())
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), marker)
        assertNull(reopened.restoreStoredGrant(context))
        assertFalse(reopened.activateAuthorizedPartition(partition))
    }

    @Test
    fun failedRoomReadTriggersKeyFallbackBeforeRestoreCanReopen() = runBlocking {
        acceptGrant(context, partition.module)
        val grantAlias = database.grants().all().single().keyAlias
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL("ALTER TABLE offline_grants RENAME TO suspended_offline_grants")
        try {
            assertNull(store.restoreStoredGrant(context))
            assertTrue(marker.isPresent())
            assertFalse(provider.containsKey(grantAlias))
            assertFalse(provider.deletedAllOfflineKeys)
        } finally {
            sqlite.execSQL("ALTER TABLE suspended_offline_grants RENAME TO offline_grants")
        }
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), marker)
        assertEquals(grantAlias, database.grants().all().single().keyAlias)
        assertNull(reopened.restoreStoredGrant(context))
    }

    @Test
    fun failedPurgePersistsDenialEvenAfterRoomReadRecovers() = runBlocking {
        acceptGrant(context, partition.module)
        val grantAlias = database.grants().all().single().keyAlias
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL("ALTER TABLE offline_envelopes RENAME TO suspended_offline_envelopes")
        try {
            val failure = runCatching { store.purgeExpired() }.exceptionOrNull()
            assertTrue(failure is OfflinePersistenceUnavailableException)
        } finally {
            sqlite.execSQL("ALTER TABLE suspended_offline_envelopes RENAME TO offline_envelopes")
        }
        assertTrue(marker.isPresent())
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
        assertTrue(provider.containsKey(grantAlias))
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), TestOfflineDenialMarker())
        assertNull(reopened.restoreStoredGrant(context))
    }

    @Test
    fun failedKeyInvalidationDuringRestoreDurablyBlocksAnOtherwiseValidGrant() = runBlocking {
        acceptGrant(context, partition.module)
        val corrupt = database.grants().all().single()
        val otherContext = context.copy(studentId = UUID.randomUUID().toString())
        acceptGrant(otherContext, partition.module)
        assertNotNull(store.restoreStoredGrant(otherContext))
        database.grants().upsert(corrupt.copy(ciphertext = ByteArray(corrupt.ciphertext.size)))
        provider.failRecordKeyDeletion = true
        try {
            assertNull(store.restoreStoredGrant(context))
            assertTrue(marker.isPresent())
            assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
        } finally {
            provider.failRecordKeyDeletion = false
        }
        val source = OfflineTrustedJwksSource { TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)) }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(source), marker)
        assertNull(reopened.restoreStoredGrant(otherContext))
    }

    @Test
    fun issuedGrantRejectsFutureBeyondOneSecondOrWrongContext() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val issuedAt = time.wallClockMillis() / 1000 + 1
        val generation = store.captureWriteGeneration()
        val signed = grantSigner.issueForModules(context, modules, issuedAt)
        val mismatch = runCatching {
            store.acceptAndStoreIssuedGrant(signed, jwks, UUID.randomUUID().toString(), context.institutionId,
                context.role, context.deviceThumbprint, modules, generation)
        }
        assertTrue(mismatch.exceptionOrNull() is OfflineGrantRejectedException)
        time.advance(-1)
        val beyondLimit = runCatching {
            store.acceptAndStoreIssuedGrant(signed, jwks, context.userId, context.institutionId,
                context.role, context.deviceThumbprint, modules, generation)
        }
        assertTrue(beyondLimit.exceptionOrNull() is OfflineGrantRejectedException)
        assertTrue(database.grants().all().isEmpty())
    }

    @Test
    fun exactGradePeriodScopesRemainStoredButColdStartNeedsOnlineRevalidation() = runBlocking {
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val baseModules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        store.acceptAndStoreIssuedGrant(
            compactJws = grantSigner.issueForModules(context, baseModules, time.wallClockMillis() / 1000),
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = baseModules,
            expectedContext = context,
        )
        val firstPeriod = "123e4567-e89b-42d3-a456-426614174101"
        val secondPeriod = "123e4567-e89b-42d3-a456-426614174102"
        listOf(firstPeriod, secondPeriod).forEach { period ->
            store.acceptAndStoreIssuedGrant(
                compactJws = grantSigner.issueForModules(
                    context, setOf(OfflineModule.GRADES), time.wallClockMillis() / 1000,
                    academicPeriodId = period,
                ),
                trustedJwks = jwks,
                expectedUserId = context.userId,
                expectedInstitutionId = context.institutionId,
                expectedRole = context.role,
                expectedDeviceThumbprint = context.deviceThumbprint,
                expectedModules = setOf(OfflineModule.GRADES),
                expectedAcademicPeriodId = period,
                expectedContext = context,
                replacePriorIssuedContexts = false,
            )
        }
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), marker)
        val first = OfflinePartition(context, OfflineModule.GRADES, firstPeriod)
        assertFalse("Persisted grants do not authorize a new process", reopened.activateFromStoredGrant(first))
        assertNull(reopened.read(first))

        val refreshedBase = reopened.acceptAndStoreIssuedGrant(
            compactJws = grantSigner.issueForModules(context, baseModules, time.wallClockMillis() / 1000),
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = baseModules,
            expectedGeneration = reopened.captureWriteGeneration(),
            expectedContext = context,
            replacePriorIssuedContexts = true,
        )
        assertEquals(context, refreshedBase.context)
        assertNull("Multiple signed period scopes must not choose a default", reopened.uniqueAuthorizedPeriod(context, OfflineModule.GRADES))

        assertTrue(reopened.activateFromStoredGrant(first))
        reopened.save(first, "SYNTHETIC_GRADE_PERIOD_1".toByteArray(), time.wallClockMillis())
        assertArrayEquals("SYNTHETIC_GRADE_PERIOD_1".toByteArray(), reopened.read(first)?.allowlistedPayload)
        val unauthorizedPeriod = OfflinePartition(context, OfflineModule.GRADES, "123e4567-e89b-42d3-a456-426614174103")
        assertFalse(reopened.activateFromStoredGrant(unauthorizedPeriod))
        assertNull(reopened.read(unauthorizedPeriod))
    }

    @Test
    fun periodScopeRejectsMismatchedContextAndPeriodAndExpiresIndependently() = runBlocking {
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val period = "123e4567-e89b-42d3-a456-426614174101"
        val signed = grantSigner.issueForModules(
            context, setOf(OfflineModule.GRADES), time.wallClockMillis() / 1000, academicPeriodId = period,
        )
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking {
                store.acceptAndStoreIssuedGrant(
                    signed, jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
                    setOf(OfflineModule.GRADES), expectedAcademicPeriodId = "123e4567-e89b-42d3-a456-426614174102",
                    expectedContext = context,
                )
            }
        }
        val differentSession = context.copy(sessionId = "123e4567-e89b-42d3-a456-426614174099")
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking {
                store.acceptAndStoreIssuedGrant(
                    signed, jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
                    setOf(OfflineModule.GRADES), expectedAcademicPeriodId = period, expectedContext = differentSession,
                )
            }
        }
        store.acceptAndStoreIssuedGrant(
            signed, jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            setOf(OfflineModule.GRADES), expectedAcademicPeriodId = period, expectedContext = context,
        )
        assertEquals(period, store.uniqueAuthorizedPeriod(context, OfflineModule.GRADES))
        time.advance(8 * 60 * 60 * 1000L)
        assertNull(store.uniqueAuthorizedPeriod(context, OfflineModule.GRADES))
        assertTrue(database.grants().all().isEmpty())
    }

    @Test
    fun coldStartRejectsMultipleSignedContexts() = runBlocking {
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        listOf(context, context.copy(
            userId = "123e4567-e89b-42d3-a456-426614174099",
            sessionId = "123e4567-e89b-42d3-a456-426614174098",
            studentId = "123e4567-e89b-42d3-a456-426614174097",
        )).forEach { candidate ->
            store.acceptAndStoreIssuedGrant(
                grantSigner.issueForModules(candidate, modules, time.wallClockMillis() / 1000),
                jwks, candidate.userId, candidate.institutionId, candidate.role, candidate.deviceThumbprint,
                modules, expectedContext = candidate,
            )
        }
        val restarted = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), marker)
        listOf(context, context.copy(
            userId = "123e4567-e89b-42d3-a456-426614174099",
            sessionId = "123e4567-e89b-42d3-a456-426614174098",
            studentId = "123e4567-e89b-42d3-a456-426614174097",
        )).forEach { candidate ->
            assertFalse("Cold-start must wait for online context validation", restarted.activateFromStoredGrant(
                OfflinePartition(candidate, OfflineModule.SUBJECTS),
            ))
        }
    }

    @Test
    fun forbiddenGradePeriodRemainsInvalidAfterFreshBaseGrant() = runBlocking {
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val period1 = "123e4567-e89b-42d3-a456-426614174101"
        val period2 = "123e4567-e89b-42d3-a456-426614174102"
        for (period in listOf(period1, period2)) {
            store.acceptAndStoreIssuedGrant(
                grantSigner.issueForModules(context, setOf(OfflineModule.GRADES), time.wallClockMillis() / 1000, academicPeriodId = period),
                jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
                setOf(OfflineModule.GRADES), expectedAcademicPeriodId = period, expectedContext = context,
            )
        }
        val denied = OfflinePartition(context, OfflineModule.GRADES, period1)
        assertTrue(store.activateFromStoredGrant(denied))
        store.save(denied, "DENIED_GRADE_PERIOD".toByteArray(), time.wallClockMillis())
        store.invalidateForbidden(denied)
        assertTrue(database.grants().all().any { it.opaqueContextKey == "lumino-offline-authorization-blocked-v1" })

        val baseModules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, baseModules, time.wallClockMillis() / 1000),
            jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            baseModules, expectedContext = context,
        )
        assertFalse(store.activateFromStoredGrant(denied))
        val allowed = OfflinePartition(context, OfflineModule.GRADES, period2)
        assertTrue(store.activateFromStoredGrant(allowed))
    }

    @Test
    fun scopeInvalidationPersistsDenyMarkerBeforeKeyDeletionAndColdStartRemainsBlocked() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val base = OfflinePartition(context, OfflineModule.SUBJECTS)
        store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000),
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)),
            context.userId, context.institutionId, context.role, context.deviceThumbprint,
            modules, expectedContext = context,
        )
        store.activateAfterVerifiedContext(base)
        store.save(base, "SYNTHETIC_INVALIDATION_CANARY".toByteArray(), time.wallClockMillis())
        provider.failRecordKeyDeletion = true

        assertThrows(OfflinePersistenceUnavailableException::class.java) {
            runBlocking { store.invalidateScope(base) }
        }
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))

        provider.failRecordKeyDeletion = false
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), marker)
        assertNull(reopened.restoreStoredGrant(context))
        assertFalse(reopened.activateFromStoredGrant(base))
        assertNull(reopened.read(base))
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
    }

    @Test
    fun authenticatorPersistsDenyMarkerBeforeTransientRefreshCanReturn() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val generation = store.captureWriteGeneration()
        store.acceptAndStoreIssuedGrant(
            compactJws = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000),
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = modules,
            expectedGeneration = generation,
        )
        val partition = OfflinePartition(context, OfflineModule.SUBJECTS)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "SYNTHETIC_AUTHORIZED_SUBJECTS".toByteArray(), time.wallClockMillis())

        val tokenManager = SessionTokenManager(
            RefreshTokenStoreFixture("synthetic-refresh"),
            RefreshUnavailableAuthApi(),
        )
        tokenManager.install("synthetic-access", "synthetic-refresh")
        val request = Request.Builder()
            .url("https://lumino.invalid/api/v1/student-portal/subjects")
            .header("Authorization", "Bearer synthetic-access")
            .build()
        val response = OkHttpResponse.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .body("synthetic unauthorized".toResponseBody())
            .build()

        assertThrows(com.wokant.luminostudy.network.SessionRefreshUnavailableException::class.java) {
            SessionAuthenticator(tokenManager, store).authenticate(null, response)
        }

        val denyRow = database.grants().find("lumino-offline-authorization-blocked-v1")
        assertNotNull(denyRow)
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), marker)
        assertNull(reopened.restoreStoredGrant(context))
        assertFalse(reopened.activateAuthorizedPartition(partition))
    }

    @Test
    fun forbiddenInvalidationFailurePropagatesAndLeavesDurableDenyMarker() = runBlocking {
        acceptGrant(context, OfflineModule.SUBJECTS)
        val partition = OfflinePartition(context, OfflineModule.SUBJECTS)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "SYNTHETIC_FORBIDDEN_SUBJECTS".toByteArray(), time.wallClockMillis())
        provider.failRecordKeyDeletion = true

        assertThrows(OfflinePersistenceUnavailableException::class.java) {
            runBlocking { store.invalidateForbidden(partition) }
        }
        provider.failRecordKeyDeletion = false

        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }), marker)
        assertNull(reopened.restoreStoredGrant(context))
        assertFalse(reopened.activateAuthorizedPartition(partition))
    }

    @Test
    fun subjectsRepositoryReadsEncryptedAllowlistOnlyAfterTypedTransportFailure() = runBlocking {
        val requestContext = StudentDashboardContext(context.institutionId)
        val partition = OfflinePartition(context, OfflineModule.SUBJECTS)
        val grant = acceptGrant(context, OfflineModule.SUBJECTS)
        store.activateAfterVerifiedContext(partition)
        val api = AcademicApiFixture().apply { subjectsBody = listOf(subjectDto()) }
        val repository = StudentDashboardRemoteRepository(api, store, OfflineAcademicContextResolver { context })

        val online = repository.loadSubjectsSnapshot(requestContext).getOrThrow()
        assertFalse(online.status.offline)
        assertEquals("Synthetic Mathematics", online.value.single().name)
        assertEquals(1, database.envelopes().all().size)
        val atRest = database.envelopes().all().single().ciphertext.toString(Charsets.ISO_8859_1)
        assertFalse(atRest.contains("Synthetic Mathematics"))
        assertFalse(atRest.contains("Synthetic Private Teacher"))

        api.offline = true
        val cached = repository.loadSubjectsSnapshot(requestContext).getOrThrow()
        assertTrue(cached.status.offline)
        assertFalse(cached.status.stale)
        assertEquals("Synthetic Mathematics", cached.value.single().name)
        assertEquals("Synthetic Classroom", cached.value.single().classroom)
        assertEquals("", cached.value.single().teacherName)
        assertTrue(grant.verified.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()))

        api.offline = false
        api.subjectsCode = 503
        val staleOnServiceFailure = repository.loadSubjectsSnapshot(requestContext).getOrThrow()
        assertTrue(staleOnServiceFailure.status.offline)
        assertEquals("Synthetic Mathematics", staleOnServiceFailure.value.single().name)

        api.subjectsCode = 429
        val staleOnRateLimit = repository.loadSubjectsSnapshot(requestContext).getOrThrow()
        assertTrue(staleOnRateLimit.status.offline)
        assertEquals("Synthetic Mathematics", staleOnRateLimit.value.single().name)
    }

    @Test
    fun offlineOnlyRepositoryDoesNotCallBackendAndReadsOnlyTheAuthorizedSnapshot() = runBlocking {
        val requestContext = StudentDashboardContext(context.institutionId)
        val partition = OfflinePartition(context, OfflineModule.SUBJECTS)
        acceptGrant(context, OfflineModule.SUBJECTS)
        store.activateAfterVerifiedContext(partition)
        val api = AcademicApiFixture().apply { subjectsBody = listOf(subjectDto()) }
        val resolver = object : OfflineAcademicContextResolver {
            override suspend fun currentFor(request: StudentDashboardContext) = context
            override suspend fun isOfflineOnly(request: StudentDashboardContext) = true
        }
        val repository = StudentDashboardRemoteRepository(api, store, resolver)
        val result = repository.loadSubjectsSnapshot(requestContext).getOrThrow()

        assertTrue(result.status.offline)
        assertEquals("Synthetic Mathematics", result.value.single().name)
        assertEquals(0, api.subjectRequests)
        assertTrue(repository.loadGrades(requestContext, null).isFailure)
        assertTrue(repository.loadAttendance(requestContext, com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters()).isFailure)
        assertTrue(repository.load(requestContext).isFailure)
        assertEquals(0, api.otherRequests)
    }

    @Test
    fun scheduleRepositoryPersistsOnlyStrictCivilAllowlistAndRejects401Fallback() = runBlocking {
        val requestContext = StudentDashboardContext(context.institutionId)
        val partition = OfflinePartition(context, OfflineModule.SCHEDULE)
        acceptGrant(context, OfflineModule.SCHEDULE)
        store.activateAfterVerifiedContext(partition)
        val api = AcademicApiFixture().apply { scheduleBody = listOf(scheduleDto()) }
        val repository = StudentDashboardRemoteRepository(api, store, OfflineAcademicContextResolver { context })

        val online = repository.loadScheduleSnapshot(requestContext).getOrThrow()
        assertEquals("1970-01-01T08:00:00.000Z", online.value.single().startsAt)
        api.offline = true
        val cached = repository.loadScheduleSnapshot(requestContext).getOrThrow()
        assertTrue(cached.status.offline)
        assertEquals("08:00:00", cached.value.single().startsAt)
        assertEquals("09:00:00", cached.value.single().endsAt)
        assertEquals("", cached.value.single().teacherName)
        assertEquals("Synthetic Private Room", cached.value.single().room)

        api.offline = false
        api.scheduleCode = 503
        val staleOnServiceFailure = repository.loadScheduleSnapshot(requestContext).getOrThrow()
        assertTrue(staleOnServiceFailure.status.offline)
        assertEquals("Synthetic Private Room", staleOnServiceFailure.value.single().room)

        api.scheduleCode = 429
        val staleOnRateLimit = repository.loadScheduleSnapshot(requestContext).getOrThrow()
        assertTrue(staleOnRateLimit.status.offline)
        assertEquals("Synthetic Private Room", staleOnRateLimit.value.single().room)

        store.invalidateAll()
        acceptGrant(context, OfflineModule.SCHEDULE)
        store.activateAfterVerifiedContext(partition)
        api.offline = false
        api.scheduleCode = 401
        assertEquals(
            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized,
            (repository.loadScheduleSnapshot(requestContext).exceptionOrNull() as com.wokant.luminostudy.studentdashboard.data.StudentDashboardException).failure,
        )
        assertNull(store.read(partition))
    }

    @Test
    fun attendanceRepositoryPersistsAllowlistAndUsesCacheOnlyForTransientFailures() = runBlocking {
        val requestContext = StudentDashboardContext(context.institutionId)
        val periodId = attendanceDto().periods.single().id
        val attendancePartition = OfflinePartition(context, OfflineModule.ATTENDANCE, periodId)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        store.acceptAndStoreIssuedGrant(
            grantSigner.issueForModules(context, setOf(OfflineModule.ATTENDANCE), time.wallClockMillis() / 1000, academicPeriodId = periodId),
            jwks, context.userId, context.institutionId, context.role, context.deviceThumbprint,
            setOf(OfflineModule.ATTENDANCE), expectedAcademicPeriodId = periodId, expectedContext = context,
        )
        store.activateFromStoredGrant(attendancePartition)
        val api = AcademicApiFixture().apply { attendanceBody = attendanceDto() }
        val grantCoordinator = object : OfflineGrantCoordinator {
            override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: com.wokant.luminostudy.auth.domain.model.MobileRole) = false
            override suspend fun authorizeOnlineScope(context: OfflineContext, module: OfflineModule, academicPeriodId: String?) =
                context == this@OfflinePersistenceInstrumentedTest.context && module == OfflineModule.ATTENDANCE && academicPeriodId == periodId && store.activateFromStoredGrant(attendancePartition)
            override fun clearContext() = Unit
        }
        val repository = StudentDashboardRemoteRepository(api, store, OfflineAcademicContextResolver { context }, grantCoordinator)

        val online = repository.loadAttendanceSnapshot(
            requestContext,
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(academicPeriodId = periodId),
        ).getOrThrow()
        assertFalse(online.status.offline)
        assertEquals("ABSENT", online.value.items.single().status)
        assertEquals(1, database.envelopes().all().size)
        val atRest = database.envelopes().all().single().ciphertext.toString(Charsets.ISO_8859_1)
        assertFalse(atRest.contains("ATTENDANCE_PRIVATE_NOTE_CANARY"))
        assertFalse(atRest.contains("ATTENDANCE_PRIVATE_TEACHER_CANARY"))
        assertFalse(atRest.contains("Synthetic Mathematics"))

        api.offline = true
        val cached = repository.loadAttendanceSnapshot(
            requestContext,
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(academicPeriodId = periodId),
        ).getOrThrow()
        assertTrue(cached.status.offline)
        assertEquals("2026-03-02", cached.value.items.single().attendanceDate)
        assertNull(cached.value.items.single().note)
        assertEquals("", cached.value.items.single().teacherName)

        api.offline = false
        api.attendanceCode = 503
        val staleOnServiceFailure = repository.loadAttendanceSnapshot(
            requestContext,
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(academicPeriodId = periodId),
        ).getOrThrow()
        assertTrue(staleOnServiceFailure.status.offline)
        assertEquals("ABSENT", staleOnServiceFailure.value.items.single().status)

        api.attendanceCode = 401
        val unauthorized = repository.loadAttendanceSnapshot(
            requestContext,
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(academicPeriodId = periodId),
        )
        assertEquals(
            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized,
            (unauthorized.exceptionOrNull() as com.wokant.luminostudy.studentdashboard.data.StudentDashboardException).failure,
        )
        assertNull(store.read(attendancePartition))
    }

    @Test
    fun dashboardRepositoryPersistsOnlyPartialAllowlistAndFallsBackOnTransientFailures() = runBlocking {
        val requestContext = StudentDashboardContext(context.institutionId)
        val dashboardPartition = OfflinePartition(context, OfflineModule.DASHBOARD)
        acceptIssuedGrant(context, setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE))
        acceptIssuedGrant(context, setOf(OfflineModule.DASHBOARD))
        val api = AcademicApiFixture().apply { dashboardBody = dashboardDto() }
        val coordinator = dashboardGrantCoordinator(dashboardPartition)
        val repository = StudentDashboardRemoteRepository(api, store, OfflineAcademicContextResolver { context }, coordinator)

        val online = repository.loadSnapshot(requestContext).getOrThrow()
        assertFalse(online.status.offline)
        assertFalse(online.value.isPartialOfflineSnapshot)
        assertEquals(OfflineModule.DASHBOARD, coordinator.lastModule)
        assertNull(coordinator.lastAcademicPeriodId)
        assertEquals(1, database.envelopes().all().size)
        val atRest = database.envelopes().all().single().ciphertext.toString(Charsets.ISO_8859_1)
        assertFalse(atRest.contains("DASHBOARD_PRIVATE_STUDENT_CANARY"))
        assertFalse(atRest.contains("DASHBOARD_PRIVATE_EVENT_CANARY"))
        assertFalse(atRest.contains("DASHBOARD_PRIVATE_LOCATION_CANARY"))

        api.offline = true
        val cached = repository.loadSnapshot(requestContext).getOrThrow()
        assertTrue(cached.status.offline)
        assertTrue(cached.value.isPartialOfflineSnapshot)
        assertEquals("", cached.value.studentName)
        assertTrue(cached.value.subjects.isEmpty())
        assertTrue(cached.value.schedule.isEmpty())
        assertTrue(cached.value.grades.isEmpty())
        assertEquals("2026", cached.value.enrollments.single().academicYear)

        api.offline = false
        api.dashboardCode = 503
        val staleOnServiceFailure = repository.loadSnapshot(requestContext).getOrThrow()
        assertTrue(staleOnServiceFailure.status.offline)
        assertTrue(staleOnServiceFailure.value.isPartialOfflineSnapshot)

        api.dashboardCode = 401
        val unauthorized = repository.loadSnapshot(requestContext)
        assertEquals(
            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Unauthorized,
            (unauthorized.exceptionOrNull() as com.wokant.luminostudy.studentdashboard.data.StudentDashboardException).failure,
        )
        assertNull(store.read(dashboardPartition))

        acceptIssuedGrant(context, setOf(OfflineModule.DASHBOARD))
        assertTrue(store.activateFromStoredGrant(dashboardPartition))
        api.dashboardCode = 403
        val forbidden = repository.loadSnapshot(requestContext)
        assertEquals(
            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.Forbidden,
            (forbidden.exceptionOrNull() as com.wokant.luminostudy.studentdashboard.data.StudentDashboardException).failure,
        )
        assertNull(store.read(dashboardPartition))
        assertNotNull(database.grants().find("lumino-offline-authorization-blocked-v1"))
    }

    @Test
    fun dashboardYearSpecificOnlineResponseIsNotPersistedOrReadOffline() = runBlocking {
        val yearSpecific = StudentDashboardContext(
            context.institutionId,
            "123e4567-e89b-42d3-a456-426614174104",
        )
        val globalPartition = OfflinePartition(context, OfflineModule.DASHBOARD)
        acceptIssuedGrant(context, setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE))
        acceptIssuedGrant(context, setOf(OfflineModule.DASHBOARD))
        store.activateFromStoredGrant(globalPartition)
        store.save(
            globalPartition,
            OfflineDashboardSnapshotCodec.encode(dashboardDto(), null),
            time.wallClockMillis(),
        )

        val api = AcademicApiFixture().apply { dashboardBody = dashboardDto() }
        val coordinator = dashboardGrantCoordinator(globalPartition)
        val onlineRepository = StudentDashboardRemoteRepository(
            api,
            store,
            OfflineAcademicContextResolver { context },
            coordinator,
        )

        assertTrue(onlineRepository.loadSnapshot(yearSpecific).isSuccess)
        assertEquals(1, api.otherRequests)
        assertEquals(1, database.envelopes().all().size)
        assertEquals(0, coordinator.authorizationCalls)

        val offlineResolver = object : OfflineAcademicContextResolver {
            override suspend fun currentFor(request: StudentDashboardContext) = context
            override suspend fun isOfflineOnly(request: StudentDashboardContext) = true
        }
        val offlineRepository = StudentDashboardRemoteRepository(api, store, offlineResolver)
        assertEquals(
            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable,
            (offlineRepository.loadSnapshot(yearSpecific).exceptionOrNull() as StudentDashboardException).failure,
        )
        assertEquals(1, api.otherRequests)
        assertTrue(offlineRepository.loadSnapshot(StudentDashboardContext(context.institutionId)).isSuccess)
    }

    @Test
    fun dashboardGlobalSnapshotRequiresOnlineRevalidationAfterStoreRecreation() = runBlocking {
        val requestContext = StudentDashboardContext(context.institutionId)
        val partition = OfflinePartition(context, OfflineModule.DASHBOARD)
        val baseModules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        acceptIssuedGrant(context, baseModules)
        acceptIssuedGrant(context, setOf(OfflineModule.DASHBOARD))
        assertTrue(store.activateFromStoredGrant(partition))
        val payload = OfflineDashboardSnapshotCodec.encode(dashboardDto(), null)
        store.save(partition, payload, time.wallClockMillis())

        val reopened = OfflineSnapshotStore(
            database,
            provider,
            time,
            OfflineGrantVerifier(OfflineTrustedJwksSource {
                TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
            }),
            TestOfflineDenialMarker(),
        )
        assertFalse("A new process must not restore offline authorization without online revalidation",
            reopened.activateFromStoredGrant(partition))

        val offlineResolver = object : OfflineAcademicContextResolver {
            override suspend fun currentFor(request: StudentDashboardContext) = context
            override suspend fun isOfflineOnly(request: StudentDashboardContext) = true
        }
        val api = AcademicApiFixture().apply { dashboardBody = dashboardDto(); offline = true }
        val repository = StudentDashboardRemoteRepository(api, reopened, offlineResolver)
        assertTrue("Dashboard data remains unavailable offline until a fresh online grant is accepted",
            repository.loadSnapshot(requestContext).isFailure)
        assertEquals(0, api.otherRequests)
    }

    @Test
    fun dashboardOfflineGrantExpiryAndMultipleContextAmbiguityFailClosed() = runBlocking {
        val partition = OfflinePartition(context, OfflineModule.DASHBOARD)
        acceptIssuedGrant(context, setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE))
        acceptIssuedGrant(context, setOf(OfflineModule.DASHBOARD))
        val secondContext = context.copy(
            userId = "123e4567-e89b-42d3-a456-426614174090",
            sessionId = "123e4567-e89b-42d3-a456-426614174091",
            studentId = "123e4567-e89b-42d3-a456-426614174092",
        )
        acceptIssuedGrant(secondContext, setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE))
        acceptIssuedGrant(secondContext, setOf(OfflineModule.DASHBOARD))
        assertTrue(store.activateFromStoredGrant(partition))
        store.save(
            partition,
            OfflineDashboardSnapshotCodec.encode(dashboardDto(), null),
            time.wallClockMillis(),
        )

        time.advance(8 * 60 * 60 * 1000L)
        val expiredStore = OfflineSnapshotStore(
            database,
            provider,
            time,
            OfflineGrantVerifier(OfflineTrustedJwksSource {
                TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
            }),
            TestOfflineDenialMarker(),
        )
        assertFalse(expiredStore.activateFromStoredGrant(partition))
        assertNull(expiredStore.read(partition))
    }

    @Test
    fun productionDisabledContextResolverLeavesOnlineBehaviorAndPersistenceOff() = runBlocking {
        val requestContext = StudentDashboardContext(context.institutionId)
        val api = AcademicApiFixture().apply { subjectsBody = listOf(subjectDto()) }
        val repository = StudentDashboardRemoteRepository(api, store, DisabledOfflineAcademicContextResolver())
        assertTrue(repository.loadSubjectsSnapshot(requestContext).isSuccess)
        assertTrue(database.envelopes().all().isEmpty())
        api.offline = true
        assertEquals(
            com.wokant.luminostudy.studentdashboard.domain.StudentDashboardFailure.NetworkUnavailable,
            (repository.loadSubjectsSnapshot(requestContext).exceptionOrNull() as com.wokant.luminostudy.studentdashboard.data.StudentDashboardException).failure,
        )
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
    fun gradesFreshnessGrantAndSnapshotRetentionUseIndependentLimits() = runBlocking {
        val originalGrant = acceptGrant(context, OfflineModule.GRADES)
        store.activateAfterVerifiedContext(partition)
        val snapshotDownloadedAt = time.elapsedRealtimeMillis()
        store.save(partition, "GRADE_POLICY_CANARY".toByteArray(), time.wallClockMillis())

        // Grades becomes stale after 15 minutes, while a valid grant still permits read-only access.
        time.advance(15 * 60 * 1000L + 1L)
        val stale = store.read(partition)
        assertNotNull(stale)
        assertTrue(stale!!.stale)
        assertArrayEquals("GRADE_POLICY_CANARY".toByteArray(), stale.allowlistedPayload)

        // Do not touch the snapshot at the old grant's expiry: a fresh online grant
        // must independently restore access while its seven-day retention is valid.
        time.advance(8 * 60 * 60 * 1000L - (15 * 60 * 1000L + 1L))
        assertFalse(
            "The original eight-hour grant no longer authorizes the Grades partition",
            originalGrant.verified.authorizes(partition, time.elapsedRealtimeMillis(), time.bootCount()),
        )
        val snapshotAgeAtGrantExpiry = time.elapsedRealtimeMillis() - snapshotDownloadedAt
        assertTrue(
            "The seven-day snapshot retention window is still open at original grant expiry",
            snapshotAgeAtGrantExpiry < 7 * 24 * 60 * 60 * 1000L,
        )
        assertNull("Store.read must deny the retained snapshot without a valid grant", store.read(partition))
        assertEquals("Grant expiry alone must not purge an unexpired snapshot", 1, database.envelopes().all().size)
        acceptGrant(context, OfflineModule.GRADES)
        store.activateAfterVerifiedContext(partition)
        val afterGrantRefresh = store.read(partition)
        assertNotNull(afterGrantRefresh)
        assertTrue(afterGrantRefresh!!.stale)
        assertArrayEquals("GRADE_POLICY_CANARY".toByteArray(), afterGrantRefresh.allowlistedPayload)

        // A second fresh grant cannot extend the physical snapshot's logical retention.
        time.advance(7 * 24 * 60 * 60 * 1000L - 8 * 60 * 60 * 1000L - 1L)
        acceptGrant(context, OfflineModule.GRADES)
        store.activateAfterVerifiedContext(partition)
        assertNotNull("Snapshot remains logically usable just before day seven", store.read(partition))
        time.advance(1L)
        assertNull("Snapshot is blocked at day seven even with a fresh grant", store.read(partition))
        assertTrue(database.envelopes().all().isEmpty())
    }

    @Test
    fun unauthorizedAndForbiddenResponsesCloseCacheAndInvalidateCorrectScope() = runBlocking {
        val grant = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        store.save(partition, "AUTHORIZED_CANARY".toByteArray(), time.wallClockMillis())

        store.blockAfterUnauthorizedDurably()
        assertNull(store.read(partition))
        assertNull(store.read(partition))
        assertNull(store.restoreStoredGrant(context))
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.activateAfterVerifiedContext(partition) }
        }
        val refreshed = acceptGrant(context, partition.module)
        store.activateAfterVerifiedContext(partition)
        assertNotNull(store.read(partition))

        store.invalidateForbidden(partition)
        assertNull(store.read(partition))
        assertTrue(database.envelopes().all().isEmpty())
        assertEquals(
            "lumino-offline-authorization-blocked-v1",
            database.grants().all().single().opaqueContextKey,
        )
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
        val denyMarker = database.grants().all().single()
        assertEquals("lumino-offline-authorization-blocked-v1", denyMarker.opaqueContextKey)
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
            store.blockAfterContextChange()
            start.complete(Unit)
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
            TestOfflineDenialMarker(),
        )
        var restoredDatabase: OfflinePersistenceDatabase? = null
        try {
            val generation = sourceStore.captureWriteGeneration()
            val grant = sourceSigner.issue(context, partition.module, time.wallClockMillis() / 1000)
            sourceStore.acceptAndStoreGrant(grant, context, generation)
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
                TestOfflineDenialMarker(),
            )

            assertNull(storeWithoutDeviceKeys.restoreStoredGrant(context))
            assertFalse(storeWithoutDeviceKeys.activateAuthorizedPartition(partition))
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
        val initialStore = OfflineSnapshotStore(initialDatabase, keys, time, OfflineGrantVerifier(trustedSource), marker)
        var corruptedDatabase: OfflinePersistenceDatabase? = null
        try {
            val generation = initialStore.captureWriteGeneration()
            val grant = signer.issue(context, partition.module, time.wallClockMillis() / 1000)
            initialStore.acceptAndStoreGrant(grant, context, generation)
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
            val corruptedStore = OfflineSnapshotStore(corruptedDatabase, keys, time, OfflineGrantVerifier(trustedSource), marker)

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
        val generation = store.captureWriteGeneration()
        val valid = signer.issue(context, partition.module, issuedAt)
        val altered = valid.dropLast(1) + if (valid.last() == 'A') 'B' else 'A'
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(altered, context, generation) }
        }
        val untrustedSigner = TestGrantSigner()
        val selfSigned = untrustedSigner.issue(context, partition.module, issuedAt)
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(selfSigned, context, generation) }
        }
        val extended = signer.issue(context, partition.module, issuedAt, durationSeconds = 8 * 60 * 60 + 1L)
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(extended, context, generation) }
        }
        val otherContext = context.copy(institutionId = "123e4567-e89b-42d3-a456-426614174099")
        assertThrows(OfflineGrantRejectedException::class.java) {
            runBlocking { store.acceptAndStoreGrant(valid, otherContext, generation) }
        }
        val disabledVerifier = OfflineGrantVerifier(OfflineTrustedJwksSource { null })
        assertThrows(OfflineGrantRejectedException::class.java) {
            disabledVerifier.acceptOnline(valid, context, time.wallClockMillis(), time.elapsedRealtimeMillis(), time.boot)
        }
        Unit
    }

    private suspend fun acceptGrant(expected: OfflineContext, module: OfflineModule): AcceptedOfflineGrant {
        val generation = store.captureWriteGeneration()
        val compact = grantSigner.issue(expected, module, time.wallClockMillis() / 1000)
        return store.acceptAndStoreGrant(compact, expected, generation)
    }

    private fun rejectMarkerWrites() {
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_block_marker BEFORE INSERT ON offline_grants
            WHEN NEW.opaqueContextKey = 'lumino-offline-authorization-blocked-v1'
            BEGIN SELECT RAISE(ABORT, 'synthetic marker write failure'); END
            """.trimIndent(),
        )
    }

    private suspend fun acceptIssuedGrant(expected: OfflineContext, modules: Set<OfflineModule>) =
        store.acceptAndStoreIssuedGrant(
            compactJws = grantSigner.issueForModules(expected, modules, time.wallClockMillis() / 1000),
            trustedJwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk)),
            expectedUserId = expected.userId,
            expectedInstitutionId = expected.institutionId,
            expectedRole = expected.role,
            expectedDeviceThumbprint = expected.deviceThumbprint,
            expectedModules = modules,
            expectedAcademicPeriodId = null,
            expectedContext = expected,
        )

    private fun dashboardGrantCoordinator(partition: OfflinePartition) = object : OfflineGrantCoordinator {
        var lastModule: OfflineModule? = null
        var lastAcademicPeriodId: String? = null
        var authorizationCalls = 0

        override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: com.wokant.luminostudy.auth.domain.model.MobileRole) = false

        override suspend fun authorizeOnlineScope(
            context: OfflineContext,
            module: OfflineModule,
            academicPeriodId: String?,
        ): Boolean {
            authorizationCalls += 1
            lastModule = module
            lastAcademicPeriodId = academicPeriodId
            return context == partition.context && module == OfflineModule.DASHBOARD && academicPeriodId == null &&
                store.activateFromStoredGrant(partition)
        }

        override fun clearContext() = Unit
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

    private fun subjectDto() = ApiStudentSubjectResponseDto(
        id = "123e4567-e89b-42d3-a456-426614174101",
        name = "Synthetic Mathematics",
        code = "MAT-9",
        assignmentId = "123e4567-e89b-42d3-a456-426614174102",
        classroom = ApiStudentSubjectClassroomDto("123e4567-e89b-42d3-a456-426614174103", "Synthetic Classroom", "9"),
        classroomId = "123e4567-e89b-42d3-a456-426614174103",
        teacher = ApiStudentTeacherUserDto("Synthetic", "Private Teacher"),
        academicYear = ApiStudentAcademicYearNameDto("123e4567-e89b-42d3-a456-426614174104", "2026"),
    )

    private fun scheduleDto() = ApiStudentScheduleDto(
        id = "123e4567-e89b-42d3-a456-426614174105",
        dayOfWeek = 1.0,
        startsAt = "1970-01-01T08:00:00.000Z",
        endsAt = "1970-01-01T09:00:00.000Z",
        room = "Synthetic Private Room",
        classroom = ApiStudentScheduleClassroomDto("123e4567-e89b-42d3-a456-426614174103", "Synthetic Classroom"),
        teachingAssignment = ApiStudentScheduleTeachingAssignmentDto(
            id = "123e4567-e89b-42d3-a456-426614174106",
            subject = ApiStudentScheduleSubjectDto("123e4567-e89b-42d3-a456-426614174107", "Synthetic Mathematics"),
            teacher = ApiStudentTeacherDto(ApiStudentTeacherUserDto("Synthetic", "Private Teacher")),
        ),
    )

    private fun attendanceDto() = ApiStudentAttendanceResponseDto(
        enrollment = ApiStudentAcademicContextEnrollmentDto(
            id = "123e4567-e89b-42d3-a456-426614174110",
            academicYear = ApiStudentAcademicYearNameDto("123e4567-e89b-42d3-a456-426614174104", "2026"),
            classroom = ApiStudentAcademicContextClassroomDto("123e4567-e89b-42d3-a456-426614174103", "Synthetic Classroom", "9"),
        ),
        academicYear = ApiStudentAcademicYearNameDto("123e4567-e89b-42d3-a456-426614174104", "2026"),
        periods = listOf(ApiStudentGradeAcademicPeriodDto(
            "123e4567-e89b-42d3-a456-426614174111", "P1", "2026-01-01", "2026-06-30", false,
        )),
        items = listOf(ApiStudentAttendanceItemDto(
            id = "123e4567-e89b-42d3-a456-426614174112",
            attendanceDate = "2026-03-02T00:00:00Z",
            status = "ABSENT",
            note = "ATTENDANCE_PRIVATE_NOTE_CANARY",
            teachingAssignment = ApiStudentAttendanceTeachingAssignmentDto(
                id = "123e4567-e89b-42d3-a456-426614174106",
                subject = ApiStudentSubjectDto("123e4567-e89b-42d3-a456-426614174107", "Synthetic Mathematics", "MAT-9"),
                teacher = ApiStudentTeacherDto(ApiStudentTeacherUserDto("ATTENDANCE_PRIVATE_TEACHER_CANARY", "")),
            ),
        )),
        summary = ApiStudentAttendanceSummaryDto(100.0, 94.0, 3.0, 2.0, 1.0, 98.0),
    )

    private fun dashboardDto(): ApiStudentDashboardResponseDto = Json.decodeFromString("""{
        "student":{"firstName":"DASHBOARD_PRIVATE_STUDENT_CANARY","lastName":"","isActive":true,"school":{"name":"Synthetic School"}},
        "enrollments":[{"id":"123e4567-e89b-42d3-a456-426614174120","academicYear":{"id":"123e4567-e89b-42d3-a456-426614174104","name":"2026","startsOn":"2026-01-01","endsOn":"2026-12-31","isCurrent":true},"classroom":{"id":"123e4567-e89b-42d3-a456-426614174103","name":"Synthetic Classroom","gradeLevel":"9","teachingAssignments":[]}}],
        "subjects":[],"schedule":[],"tasks":[],
        "events":[{"id":"123e4567-e89b-42d3-a456-426614174121","title":"DASHBOARD_PRIVATE_EVENT_CANARY","description":"Do not persist","startsAt":"2026-03-02T08:00:00Z","endsAt":"2026-03-02T09:00:00Z","location":"DASHBOARD_PRIVATE_LOCATION_CANARY","audiences":[]}],
        "grades":[],"summary":[{"periodId":"123e4567-e89b-42d3-a456-426614174111","period":"P1","weightedAverage":"4.25"}]
    }""")

    private class AcademicApiFixture : StudentDashboardApi {
        var offline = false
        var subjectRequests = 0
        var otherRequests = 0
        var subjectsCode = 200
        var scheduleCode = 200
        var attendanceCode = 200
        var dashboardCode = 200
        var subjectsBody: List<ApiStudentSubjectResponseDto> = emptyList()
        var scheduleBody: List<ApiStudentScheduleDto> = emptyList()
        var attendanceBody: ApiStudentAttendanceResponseDto? = null
        var dashboardBody: ApiStudentDashboardResponseDto? = null

        override suspend fun subjects(schoolId: String, academicYearId: String?): Response<List<ApiStudentSubjectResponseDto>> {
            subjectRequests += 1
            return respond(subjectsBody, subjectsCode)
        }
        override suspend fun schedule(schoolId: String, academicYearId: String?) = respond(scheduleBody, scheduleCode)
        override suspend fun dashboard(schoolId: String, academicYearId: String?): Response<ApiStudentDashboardResponseDto> {
            otherRequests += 1
            return respond(requireNotNull(dashboardBody), dashboardCode)
        }
        override suspend fun subjectDetail(schoolId: String, assignmentId: String): Nothing { otherRequests += 1; error("Unexpected subject detail request") }
        override suspend fun grades(schoolId: String, academicYearId: String?, academicPeriodId: String?): Nothing { otherRequests += 1; error("Unexpected grades request") }
        override suspend fun attendance(schoolId: String, academicYearId: String?, from: String?, to: String?, academicPeriodId: String?, subjectId: String?, status: String?): Response<ApiStudentAttendanceResponseDto> {
            otherRequests += 1
            return respond(requireNotNull(attendanceBody), attendanceCode)
        }

        private fun <T> respond(body: T, code: Int = 200): Response<T> {
            if (offline) throw IOException("Synthetic transport offline")
            return if (code in 200..299) Response.success(body) else Response.error(code, okhttp3.ResponseBody.create(null, ByteArray(0)))
        }
    }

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
        var failRecordKeyDeletion = false
        var beforeEncryption: (() -> Unit)? = null
        var deletedAllOfflineKeys = false
            private set
        fun loseKeyForTest(alias: String) { aesKeys.remove(alias) }
        override fun encryptNewRecord(plainText: ByteArray, aad: ByteArray): Pair<String, OfflineCiphertext> {
            beforeEncryption?.invoke()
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
        override fun deleteRecordKey(alias: String) {
            if (failRecordKeyDeletion) throw OfflinePersistenceUnavailableException()
            aesKeys.remove(alias)
        }
        override fun deleteAllRecordKeys() {
            if (failRecordKeyDeletion) throw OfflinePersistenceUnavailableException()
            aesKeys.clear()
        }
        override fun deleteAllOfflineKeys() {
            deletedAllOfflineKeys = true
            aesKeys.clear()
        }
        fun containsKey(alias: String) = aesKeys.containsKey(alias)
    }

    private class RefreshTokenStoreFixture(private var value: String?) : RefreshTokenStore {
        override fun read(): String? = value
        override fun write(refreshToken: String) { value = refreshToken }
        override fun clear() { value = null }
    }

    private class RefreshUnavailableAuthApi : AuthApi {
        override suspend fun mobileLogin(request: LoginRequestDto): Response<MobileLoginResponseDto> =
            error("Unexpected synthetic login")

        override fun refresh(request: RefreshRequestDto): Call<RefreshResponseDto> = RefreshUnavailableCall()

        override suspend fun refreshSuspend(request: RefreshRequestDto): Response<RefreshResponseDto> =
            error("Unexpected synthetic suspend refresh")

        override suspend fun logout(authorization: String, request: RefreshRequestDto): Response<Unit> =
            error("Unexpected synthetic logout")

        override suspend fun mobileLogout(request: RefreshRequestDto): Response<Unit> =
            error("Unexpected synthetic mobile logout")

        override suspend fun logoutAll(authorization: String): Response<Unit> =
            error("Unexpected synthetic logout-all")
    }

    private class RefreshUnavailableCall : Call<RefreshResponseDto> {
        override fun execute(): Response<RefreshResponseDto> = throw IOException("Synthetic refresh unavailable")
        override fun enqueue(callback: Callback<RefreshResponseDto>) = error("Unexpected async refresh")
        override fun isExecuted() = false
        override fun cancel() = Unit
        override fun isCanceled() = false
        override fun clone(): Call<RefreshResponseDto> = RefreshUnavailableCall()
        override fun request(): Request = Request.Builder().url("https://lumino.invalid/api/v1/auth/refresh").build()
        override fun timeout(): Timeout = Timeout.NONE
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
            return issueForModules(context, setOf(module), iat, durationSeconds)
        }

        fun issueForModules(
            context: OfflineContext,
            modules: Set<OfflineModule>,
            iat: Long,
            durationSeconds: Long = 8 * 60 * 60,
            academicPeriodId: String? = null,
        ): String {
            val header = b64("{\"alg\":\"ES256\",\"kid\":\"$kid\",\"typ\":\"lumino-offline-grant+jwt\"}".toByteArray())
            val filter = academicPeriodId?.let { "\"academicPeriodId\":\"$it\"" }.orEmpty()
            val moduleJson = modules.joinToString(",") { module -> "{\"module\":\"${module.wireValue}\",\"methods\":[\"GET\"],\"filters\":{$filter}}" }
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

internal class TestOfflineDenialMarker : OfflineDenialMarker {
    private var blocked = false
    var failWrites = false
    var failReads = false
    var failClearAfterRemoval = false

    override fun isPresent(): Boolean {
        if (failReads) throw IOException("Synthetic denial read failure")
        return blocked
    }

    override fun block() {
        if (failWrites) throw IOException("Synthetic denial write failure")
        blocked = true
    }

    override fun clear() {
        blocked = false
        if (failClearAfterRemoval) throw IOException("Synthetic denial clear failure")
    }
}
