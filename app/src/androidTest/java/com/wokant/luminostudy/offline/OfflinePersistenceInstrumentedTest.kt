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
import com.wokant.luminostudy.network.SessionAuthenticator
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
    fun storedStudentGrantCanBeRecoveredAfterStoreRecreationAndFailsClosedWhenMissingOrExpired() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        val signed = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000)
        store.acceptAndStoreIssuedGrant(
            compactJws = signed,
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = modules,
        )

        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }))
        val restored = reopened.restoreSingleStoredGrant()
        assertEquals(context, restored?.context)
        assertTrue(reopened.activateFromStoredGrant(OfflinePartition(context, OfflineModule.SUBJECTS)))

        reopened.invalidateAll()
        assertNull(reopened.restoreSingleStoredGrant())
        val denyMarker = database.grants().all().single()
        assertEquals("lumino-offline-authorization-blocked-v1", denyMarker.opaqueContextKey)
        assertTrue(denyMarker.keyAlias.isEmpty())
        assertTrue(denyMarker.nonce.isEmpty())
        assertTrue(denyMarker.ciphertext.isEmpty())

        store.acceptAndStoreIssuedGrant(
            compactJws = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000),
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = modules,
        )
        time.advance(8 * 60 * 60 * 1000L)
        assertNull(store.restoreSingleStoredGrant())
    }

    @Test
    fun authenticatorPersistsDenyMarkerBeforeTransientRefreshCanReturn() = runBlocking {
        val modules = setOf(OfflineModule.SUBJECTS, OfflineModule.SCHEDULE)
        val jwks = TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        store.acceptAndStoreIssuedGrant(
            compactJws = grantSigner.issueForModules(context, modules, time.wallClockMillis() / 1000),
            trustedJwks = jwks,
            expectedUserId = context.userId,
            expectedInstitutionId = context.institutionId,
            expectedRole = context.role,
            expectedDeviceThumbprint = context.deviceThumbprint,
            expectedModules = modules,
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

        val marker = database.grants().find("lumino-offline-authorization-blocked-v1")
        assertNotNull(marker)
        val reopened = OfflineSnapshotStore(database, provider, time, OfflineGrantVerifier(OfflineTrustedJwksSource {
            TrustedOfflineJwks("synthetic-backend-test-keyset-v1", listOf(grantSigner.jwk))
        }))
        assertNull(reopened.restoreSingleStoredGrant())
        assertFalse(reopened.activateFromStoredGrant(partition))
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
        }))
        assertNull(reopened.restoreSingleStoredGrant())
        assertFalse(reopened.activateFromStoredGrant(partition))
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
        val attendancePartition = OfflinePartition(context, OfflineModule.ATTENDANCE)
        acceptGrant(context, OfflineModule.ATTENDANCE)
        store.activateAfterVerifiedContext(attendancePartition)
        val api = AcademicApiFixture().apply { attendanceBody = attendanceDto() }
        val repository = StudentDashboardRemoteRepository(api, store, OfflineAcademicContextResolver { context })

        val online = repository.loadAttendanceSnapshot(
            requestContext,
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(),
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
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(),
        ).getOrThrow()
        assertTrue(cached.status.offline)
        assertEquals("2026-03-02", cached.value.items.single().attendanceDate)
        assertNull(cached.value.items.single().note)
        assertEquals("", cached.value.items.single().teacherName)

        api.offline = false
        api.attendanceCode = 503
        val staleOnServiceFailure = repository.loadAttendanceSnapshot(
            requestContext,
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(),
        ).getOrThrow()
        assertTrue(staleOnServiceFailure.status.offline)
        assertEquals("ABSENT", staleOnServiceFailure.value.items.single().status)

        api.attendanceCode = 401
        val unauthorized = repository.loadAttendanceSnapshot(
            requestContext,
            com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters(),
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
    fun dashboardGlobalSnapshotCanBeRestoredFromStoredExactScopeAfterStoreRecreation() = runBlocking {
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
        )
        val restoredBase = reopened.restoreSingleStoredGrant()
        assertEquals(context, restoredBase?.context)
        assertTrue(reopened.activateFromStoredGrant(partition))

        val offlineResolver = object : OfflineAcademicContextResolver {
            override suspend fun currentFor(request: StudentDashboardContext) = context
            override suspend fun isOfflineOnly(request: StudentDashboardContext) = true
        }
        val api = AcademicApiFixture().apply { dashboardBody = dashboardDto(); offline = true }
        val repository = StudentDashboardRemoteRepository(api, reopened, offlineResolver)
        val restored = repository.loadSnapshot(requestContext).getOrThrow()
        assertTrue(restored.status.offline)
        assertTrue(restored.value.isPartialOfflineSnapshot)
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
        assertNull(store.restoreSingleStoredGrant())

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
        )
        assertFalse(expiredStore.activateFromStoredGrant(partition))
        assertNull(expiredStore.read(partition))
        assertNull(expiredStore.restoreSingleStoredGrant())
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
        assertNull(store.restoreSingleStoredGrant())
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

        override suspend fun restoreOfflineSession(): OfflineContext? = null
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
            attendanceDate = "2026-03-02T08:00:00Z",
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
        override fun deleteRecordKey(alias: String) {
            if (failRecordKeyDeletion) throw OfflinePersistenceUnavailableException()
            aesKeys.remove(alias)
        }
        override fun deleteAllOfflineKeys() { aesKeys.clear() }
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
        ): String {
            val header = b64("{\"alg\":\"ES256\",\"kid\":\"$kid\",\"typ\":\"lumino-offline-grant+jwt\"}".toByteArray())
            val moduleJson = modules.joinToString(",") { module -> "{\"module\":\"${module.wireValue}\",\"methods\":[\"GET\"],\"filters\":{}}" }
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
