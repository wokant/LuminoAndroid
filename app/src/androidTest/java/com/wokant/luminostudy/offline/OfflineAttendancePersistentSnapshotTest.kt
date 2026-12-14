package com.wokant.luminostudy.offline

import com.wokant.luminostudy.features.student.shared.presentation.formatAttendanceCivilDate
import android.content.Context
import android.os.Build
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.data.GrantBoundOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.OfflineAcademicSnapshotCodec
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextEnrollmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicYearNameDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceItemDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceSummaryDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAttendanceTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAcademicPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherUserDto
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendanceFilters
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceScreen
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.io.File
import java.security.KeyStore
import javax.crypto.SecretKeyFactory
import java.util.UUID

/** File-backed Room, production Android Keystore encryption and Attendance UI acceptance. */
@RunWith(AndroidJUnit4::class)
class OfflineAttendancePersistentSnapshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlineSnapshotUsesHardwareKeystoreAndRendersAuthorizedAttendanceOffline() = runBlocking<Unit> {
        val runId = InstrumentationRegistry.getArguments().getString("sp08RunId").orEmpty()
        assertTrue("run id must be 32 lowercase hex characters", runId.matches(Regex("^[a-f0-9]{32}$")))
        val app = ApplicationProvider.getApplicationContext<Context>()
        assertTrue("The test runner must use HiltTestApplication", app is HiltTestApplication)
        assertFalse(app.javaClass.name.endsWith("LuminoStudyApp"))

        val databaseName = "ls-sp02-08-attendance-$runId.db"
        val databaseFile = app.getDatabasePath(databaseName)
        val ownedFiles = listOf(databaseFile, File("${databaseFile.path}-wal"), File("${databaseFile.path}-shm"))
        assertTrue("Run-owned Room file must not pre-exist", ownedFiles.none(File::exists))

        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val aliasesBefore = keystore.aliases().asSequence().toSet()
        val keys = AndroidOfflineKeyStore()
        val ids = { name: String -> UUID.nameUUIDFromBytes("$runId:$name".toByteArray()).toString() }
        val context = ColdStartFixture.context(runId)
        val periodId = ids("attendance-period")
        val yearId = ids("academic-year")
        val partition = OfflinePartition(context, OfflineModule.ATTENDANCE, periodId)
        val signer = SyntheticGrantSigner()
        val jwks = TrustedOfflineJwks("sp08-persistent-attendance-$runId", listOf(signer.jwk))
        val time = AndroidOfflineTimeSource(app)
        var database: OfflinePersistenceDatabase? = null
        var store: OfflineSnapshotStore? = null
        var viewModel: StudentDashboardViewModel? = null
        var ownsRunResources = false
        var runRecordKeyAliases: List<String> = emptyList()
        try {
            database = Room.databaseBuilder(app, OfflinePersistenceDatabase::class.java, databaseName).build()
            store = OfflineSnapshotStore(
                database!!,
                keys,
                time,
                OfflineGrantVerifier(OfflineTrustedJwksSource { jwks }),
                TestOfflineDenialMarker(),
            )
            ownsRunResources = true
            val grant = store!!.acceptAndStoreIssuedGrant(
                compactJws = signer.issueAttendance(context, periodId, time.wallClockMillis() / 1000),
                trustedJwks = jwks,
                expectedUserId = context.userId,
                expectedInstitutionId = context.institutionId,
                expectedRole = context.role,
                expectedDeviceThumbprint = context.deviceThumbprint,
                expectedModules = setOf(OfflineModule.ATTENDANCE),
                expectedGeneration = store!!.captureWriteGeneration(),
                expectedAcademicPeriodId = periodId,
                expectedContext = context,
                replacePriorIssuedContexts = false,
            )
            assertEquals(context, grant.context)
            assertTrue(store!!.activateAuthorizedPartition(partition))

            var offlineOnly = false
            val resolver = GrantBoundOfflineAcademicContextResolver(
                sessionUser = {
                    SessionUser(
                        id = context.userId,
                        email = "",
                        firstName = "Synthetic",
                        lastName = "Student",
                        memberships = listOf(SchoolMembership(context.institutionId, "Synthetic School", setOf(MobileRole.STUDENT))),
                        offlineOnly = offlineOnly,
                    )
                },
                selectedContext = { userId ->
                    MobileContext(context.institutionId, MobileRole.STUDENT).takeIf { userId == context.userId }
                },
            )
            resolver.activate(context.userId, context.institutionId, MobileRole.STUDENT, grant.context)
            val fixture = attendanceFixture(context, yearId, periodId)
            assertTrue(
                "The exact synthetic fixture must satisfy the approved Attendance allowlist",
                OfflineAcademicSnapshotCodec.encodeAttendance(fixture, periodId, yearId).isNotEmpty(),
            )
            val expectedOfflineContext = context
            val api = SyntheticAttendanceApi(fixture, context.institutionId)
            var scopeAuthorizationCalls = 0
            var scopeAuthorizationSucceeded = false
            val coordinator = object : OfflineGrantCoordinator {
                override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole) = false
                override suspend fun authorizeOnlineScope(context: OfflineContext, module: OfflineModule, academicPeriodId: String?): Boolean {
                    scopeAuthorizationCalls++
                    scopeAuthorizationSucceeded = context == expectedOfflineContext &&
                        module == OfflineModule.ATTENDANCE && academicPeriodId == periodId && store!!.activateFromStoredGrant(partition)
                    return scopeAuthorizationSucceeded
                }
                override fun clearContext() = Unit
            }
            val repository = StudentDashboardRemoteRepository(api, store, resolver, coordinator)
            val connectivity = ConnectivityRestorationEvents().apply { initialize(8808, true) }
            viewModel = StudentDashboardViewModel(LoadStudentDashboard(repository), connectivity)
            val vm = viewModel!!
            compose.setContent {
                val state by vm.attendanceState.collectAsState()
                LuminoStudyTheme {
                    StudentAttendanceScreen(
                        state = state,
                        selectionScopeKey = "sp08-$runId",
                        onPeriodSelected = { selected ->
                            vm.loadAttendance(MobileContext(context.institutionId, MobileRole.STUDENT), selected)
                        },
                        onRetry = { selected ->
                            vm.loadAttendance(MobileContext(context.institutionId, MobileRole.STUDENT), selected)
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            compose.runOnIdle {
                vm.loadAttendance(
                    MobileContext(context.institutionId, MobileRole.STUDENT),
                    StudentAttendanceFilters(academicPeriodId = periodId),
                )
            }
            compose.waitUntil(5_000) { vm.attendanceState.value is StudentAttendanceUiState.Success }
            assertEquals("Attendance snapshot must be fetched online once", 1, api.attendanceRequests)
            assertEquals("Only the exact Attendance scope can be authorized", 1, scopeAuthorizationCalls)
            assertTrue("The signed exact-period grant must remain active", scopeAuthorizationSucceeded)
            assertEquals("Only the authorized encrypted Attendance envelope is stored", 1, database!!.envelopes().all().size)
            val envelope = database!!.envelopes().all().single()
            runRecordKeyAliases = listOf(envelope.keyAlias)
            assertTrue("Snapshot must use an Android Keystore AES key", envelope.keyAlias.startsWith("lumino.offline.data.v1."))
            val aesKey = keystore.getKey(envelope.keyAlias, null) as javax.crypto.SecretKey
            val keyInfo = SecretKeyFactory.getInstance(aesKey.algorithm, "AndroidKeyStore")
                .getKeySpec(aesKey, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                assertTrue(
                    "Snapshot AES key must be TEE/StrongBox backed",
                    keyInfo.getSecurityLevel() == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                        keyInfo.getSecurityLevel() == KeyProperties.SECURITY_LEVEL_STRONGBOX,
                )
            } else {
                assertTrue("Snapshot AES key must be hardware backed", keyInfo.isInsideSecureHardware)
            }
            val persistedSnapshot = store!!.read(partition)
            assertTrue("Production store must decrypt its file-backed Room snapshot", persistedSnapshot != null)
            val allowlisted = persistedSnapshot!!.allowlistedPayload.decodeToString()
            assertTrue(allowlisted.contains("2026-03-02"))
            assertTrue(allowlisted.contains("Synthetic Mathematics"))
            assertFalse(allowlisted.contains(PRIVATE_NOTE))
            assertFalse(allowlisted.contains(PRIVATE_TEACHER))
            val databaseArtifacts = ownedFiles.filter(File::exists).flatMap { it.readBytes().toList() }
            val persistedBytes = databaseArtifacts.toByteArray().toString(Charsets.ISO_8859_1)
            assertFalse("Raw Room/WAL artifacts must not contain academic text", persistedBytes.contains("Synthetic Mathematics"))
            assertFalse(persistedBytes.contains(PRIVATE_NOTE))
            assertFalse(persistedBytes.contains(PRIVATE_TEACHER))

            compose.onNodeWithTag("student-attendance-content").assertExists()
            compose.onNodeWithText("Synthetic Mathematics").assertExists()

            offlineOnly = true
            api.failOnRequest = true
            connectivity.onLost(8808)
            compose.waitUntil(5_000) {
                (vm.attendanceState.value as? StudentAttendanceUiState.Success)?.snapshotStatus?.offline == true
            }
            compose.onNodeWithTag("student-attendance-content").assertExists()
            compose.onNodeWithTag("student-attendance-period-filter").assertExists()
            compose.onNodeWithText("P1").assertExists()
            compose.onNodeWithText("Synthetic Mathematics").assertExists()
            compose.onNodeWithText(PRIVATE_NOTE).assertDoesNotExist()
            compose.onNodeWithText(PRIVATE_TEACHER).assertDoesNotExist()
            assertEquals("Offline transition must not issue another request", 1, api.attendanceRequests)
            val renderedDate = com.wokant.luminostudy.features.student.shared.presentation.formatAttendanceCivilDate(
                "2026-03-02T00:00:00Z", app.resources.configuration.locales[0],
            )
            compose.onNodeWithText(renderedDate, substring = true).assertExists()
        } finally {
            runCatching { viewModel?.clear() }
            if (runRecordKeyAliases.isEmpty() && database != null) {
                runRecordKeyAliases = runCatching {
                    database!!.envelopes().all().map { it.keyAlias } + database!!.grants().all().map { it.keyAlias }
                }.getOrDefault(emptyList())
            }
            runCatching { store?.closeForOnlineRevalidation() }
            runCatching { database?.close() }
            if (ownsRunResources) {
                runRecordKeyAliases.forEach(keys::deleteRecordKey)
                if ("lumino.offline.index.v1" !in aliasesBefore) {
                    runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("lumino.offline.index.v1") }
                }
                ownedFiles.forEach { file -> if (file.exists()) assertTrue("Only run-owned Room artifacts may be removed", file.delete()) }
                assertTrue(ownedFiles.none(File::exists))
                assertTrue("Pre-existing Keystore aliases must be preserved", aliasesBefore.all { alias ->
                    runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(alias) }.getOrDefault(false)
                })
            }
        }
    }

    private fun attendanceFixture(context: OfflineContext, yearId: String, periodId: String) = ApiStudentAttendanceResponseDto(
        enrollment = ApiStudentAcademicContextEnrollmentDto(
            id = UUID.nameUUIDFromBytes("${context.userId}:enrollment".toByteArray()).toString(),
            academicYear = ApiStudentAcademicYearNameDto(yearId, "2026"),
            classroom = ApiStudentAcademicContextClassroomDto("synthetic-classroom", "Synthetic classroom", "9"),
        ),
        academicYear = ApiStudentAcademicYearNameDto(yearId, "2026"),
        periods = listOf(ApiStudentGradeAcademicPeriodDto(periodId, "P1", "2026-01-01", "2026-06-30", false)),
        items = listOf(ApiStudentAttendanceItemDto(
            id = UUID.nameUUIDFromBytes("${context.userId}:attendance".toByteArray()).toString(),
            attendanceDate = "2026-03-02T00:00:00Z",
            status = "ABSENT",
            note = PRIVATE_NOTE,
            teachingAssignment = ApiStudentAttendanceTeachingAssignmentDto(
                id = UUID.nameUUIDFromBytes("${context.userId}:assignment".toByteArray()).toString(),
                subject = ApiStudentSubjectDto(
                    UUID.nameUUIDFromBytes("${context.userId}:subject".toByteArray()).toString(),
                    "Synthetic Mathematics",
                    "MAT-SYN",
                ),
                teacher = ApiStudentTeacherDto(ApiStudentTeacherUserDto(PRIVATE_TEACHER, "Synthetic")),
            ),
        )),
        summary = ApiStudentAttendanceSummaryDto(1.0, 0.0, 1.0, 0.0, 0.0, 0.0),
    )

    private class SyntheticAttendanceApi(
        private val fixture: ApiStudentAttendanceResponseDto,
        private val expectedSchoolId: String,
    ) : StudentDashboardApi {
        var attendanceRequests = 0
        var failOnRequest = false

        override suspend fun attendance(
            schoolId: String,
            academicYearId: String?,
            from: String?,
            to: String?,
            academicPeriodId: String?,
            subjectId: String?,
            status: String?,
        ): Response<ApiStudentAttendanceResponseDto> {
            check(!failOnRequest) { "Offline path attempted network access" }
            check(schoolId == expectedSchoolId)
            check(academicPeriodId == fixture.periods.single().id)
            attendanceRequests++
            return Response.success(fixture)
        }

        override suspend fun dashboard(schoolId: String, academicYearId: String?) = error("Unexpected dashboard request")
        override suspend fun subjectDetail(schoolId: String, assignmentId: String) = error("Unexpected subject request")
        override suspend fun subjects(schoolId: String, academicYearId: String?) = error("Unexpected subjects request")
        override suspend fun schedule(schoolId: String, academicYearId: String?) = error("Unexpected schedule request")
        override suspend fun grades(schoolId: String, academicYearId: String?, academicPeriodId: String?) = error("Unexpected grades request")
    }

    private companion object {
        const val PRIVATE_NOTE = "ATTENDANCE_PRIVATE_NOTE_CANARY"
        const val PRIVATE_TEACHER = "ATTENDANCE_PRIVATE_TEACHER_CANARY"
    }
}
