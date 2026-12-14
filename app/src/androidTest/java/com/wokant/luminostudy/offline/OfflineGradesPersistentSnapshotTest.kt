package com.wokant.luminostudy.offline

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.studentdashboard.data.GrantBoundOfflineAcademicContextResolver
import com.wokant.luminostudy.studentdashboard.data.StudentDashboardRemoteRepository
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicContextEnrollmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentAcademicYearNameDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAcademicPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAssessmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeAssessmentPeriodDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeEnrollmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeItemDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradeSummaryDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentGradesResponseDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentScheduleClassroomDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentSubjectDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTaskTeachingAssignmentDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherDto
import com.wokant.luminostudy.studentdashboard.data.remote.ApiStudentTeacherUserDto
import com.wokant.luminostudy.studentdashboard.data.remote.StudentDashboardApi
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesScreen
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesUiState
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Response
import java.io.File
import java.security.KeyStore
import java.util.UUID
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * Exercises the existing Grades repository against file-backed Room and run-scoped Android Keystore
 * aliases. It does not launch the production Application or touch the installed app database.
 */
@RunWith(AndroidJUnit4::class)
class OfflineGradesPersistentSnapshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun onlineSnapshotSurvivesRoomReopenAndRequiresFreshExactPeriodGrant() = runBlocking {
        val runId = InstrumentationRegistry.getArguments().getString("sp07RunId").orEmpty()
        assertTrue("run id must be 32 lowercase hex characters", runId.matches(Regex("^[a-f0-9]{32}$")))

        val app = ApplicationProvider.getApplicationContext<Context>()
        assertTrue("The test runner must substitute HiltTestApplication", app is HiltTestApplication)
        assertFalse("The production application must not be started", app.javaClass.name.endsWith("LuminoStudyApp"))

        val databaseName = "ls-sp02-07-grades-$runId.db"
        val databaseFile = app.getDatabasePath(databaseName)
        val ownedFiles = listOf(
            databaseFile,
            File("${databaseFile.path}-wal"),
            File("${databaseFile.path}-shm"),
        )
        assertTrue("Run-owned database must not pre-exist", ownedFiles.none(File::exists))

        val aliasPrefix = "lumino.androidTest.process.$runId."
        val androidKeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val initialAliases = androidKeyStore.aliases().asSequence().filter { it.startsWith(aliasPrefix) }.toSet()
        assertTrue("Run-owned aliases must not pre-exist", initialAliases.isEmpty())
        val keys = EmulatorProcessKeys(runId)
        var ownsRunResources = false
        var firstDatabase: OfflinePersistenceDatabase? = null
        var secondDatabase: OfflinePersistenceDatabase? = null
        var firstStore: OfflineSnapshotStore? = null
        var secondStore: OfflineSnapshotStore? = null
        var gradesViewModel: StudentDashboardViewModel? = null

        try {
            val context = ColdStartFixture.context(runId)
            val periodId = UUID.nameUUIDFromBytes("$runId:grades-period".toByteArray()).toString()
            val yearId = UUID.nameUUIDFromBytes("$runId:academic-year".toByteArray()).toString()
            val partition = OfflinePartition(context, OfflineModule.GRADES, periodId)
            val signer = SyntheticGrantSigner()
            val jwks = TrustedOfflineJwks("sp07-persistent-grades-$runId", listOf(signer.jwk))
            val trustedKeys = OfflineTrustedJwksSource { jwks }
            val time = AndroidOfflineTimeSource(app)

            ownsRunResources = true
            firstDatabase = Room.databaseBuilder(app, OfflinePersistenceDatabase::class.java, databaseName).build()
            firstStore = OfflineSnapshotStore(
                firstDatabase!!,
                keys,
                time,
                OfflineGrantVerifier(trustedKeys),
                TestOfflineDenialMarker(),
            )
            val firstGrant = firstStore!!.acceptAndStoreIssuedGrant(
                compactJws = signer.issueGrades(context, periodId, time.wallClockMillis() / 1000),
                trustedJwks = jwks,
                expectedUserId = context.userId,
                expectedInstitutionId = context.institutionId,
                expectedRole = context.role,
                expectedDeviceThumbprint = context.deviceThumbprint,
                expectedModules = setOf(OfflineModule.GRADES),
                expectedGeneration = firstStore!!.captureWriteGeneration(),
                expectedAcademicPeriodId = periodId,
                expectedContext = context,
                replacePriorIssuedContexts = false,
            )
            assertEquals(context, firstGrant.context)
            assertTrue(firstStore!!.activateAuthorizedPartition(partition))

            val onlineResolver = contextResolver(context, offlineOnly = false)
            onlineResolver.activate(context.userId, context.institutionId, MobileRole.STUDENT, context)
            val api = SyntheticGradesApi(gradesFixture(context, yearId, periodId), context.institutionId)
            val coordinator = object : OfflineGrantCoordinator {
                override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole) = false
                override suspend fun authorizeOnlineScope(context: OfflineContext, module: OfflineModule, academicPeriodId: String?) =
                    module == OfflineModule.GRADES && academicPeriodId == periodId && firstStore!!.activateFromStoredGrant(partition)
                override fun clearContext() = Unit
            }
            val onlineRepository = StudentDashboardRemoteRepository(api, firstStore, onlineResolver, coordinator)
            val online = onlineRepository.loadGradesSnapshot(
                StudentDashboardContext(context.institutionId, yearId), periodId,
            ).getOrThrow()

            assertFalse(online.status.offline)
            assertEquals(1, api.gradeRequests)
            assertEquals(1, firstDatabase!!.envelopes().all().size)
            assertEquals(1, firstDatabase!!.grants().all().size)
            val stored = firstStore!!.read(partition)
            assertNotNull(stored)
            val allowlistedPayload = stored!!.allowlistedPayload.decodeToString()
            assertFalse(allowlistedPayload.contains(ASSESSMENT_NAME))
            assertFalse(allowlistedPayload.contains(PRIVATE_COMMENT_CANARY))
            assertFalse(allowlistedPayload.contains(PRIVATE_TEACHER_CANARY))
            assertFalse(allowlistedPayload.contains(PRIVATE_CLASSROOM_CANARY))
            val encryptedFileBytes = databaseFile.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(encryptedFileBytes.contains(ASSESSMENT_NAME))
            assertFalse(encryptedFileBytes.contains(PRIVATE_COMMENT_CANARY))
            assertFalse(encryptedFileBytes.contains(PRIVATE_TEACHER_CANARY))

            firstStore!!.closeForOnlineRevalidation()
            firstDatabase!!.close()
            firstStore = null
            firstDatabase = null

            secondDatabase = Room.databaseBuilder(app, OfflinePersistenceDatabase::class.java, databaseName).build()
            secondStore = OfflineSnapshotStore(
                secondDatabase!!,
                keys,
                time,
                OfflineGrantVerifier(trustedKeys),
                TestOfflineDenialMarker(),
            )
            val offlineResolver = contextResolver(context, offlineOnly = true)
            val offlineApi = SyntheticGradesApi(gradesFixture(context, yearId, periodId), context.institutionId).apply { failOnRequest = true }
            val offlineCoordinator = object : OfflineGrantCoordinator {
                override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole) = false
                override suspend fun authorizeOnlineScope(context: OfflineContext, module: OfflineModule, academicPeriodId: String?) = false
                override fun clearContext() = Unit
            }
            val offlineRepository = StudentDashboardRemoteRepository(offlineApi, secondStore, offlineResolver, offlineCoordinator)

            assertFalse("New store must not reopen the persisted grant by itself", secondStore!!.activateFromStoredGrant(partition))
            val beforeFreshValidation = offlineRepository.loadGradesSnapshot(
                StudentDashboardContext(context.institutionId, yearId), periodId,
            )
            assertTrue("Offline access remains closed until a fresh grant is accepted", beforeFreshValidation.isFailure)
            assertEquals(0, offlineApi.gradeRequests)

            var sessionOfflineOnly = true
            val uiResolver = contextResolver(context) { sessionOfflineOnly }
            val uiApi = SyntheticGradesApi(gradesFixture(context, yearId, periodId), context.institutionId)
            val connectivity = ConnectivityRestorationEvents().apply { initialize(702, true) }
            val uiCoordinator = object : OfflineGrantCoordinator {
                override suspend fun authorizeOnlineContext(userId: String, schoolId: String, role: MobileRole) = false
                override suspend fun authorizeOnlineScope(scopeContext: OfflineContext, module: OfflineModule, academicPeriodId: String?) =
                    module == OfflineModule.GRADES && academicPeriodId == periodId && secondStore!!.activateFromStoredGrant(partition)
                override fun clearContext() = Unit
            }
            val uiRepository = StudentDashboardRemoteRepository(uiApi, secondStore, uiResolver, uiCoordinator)
            gradesViewModel = StudentDashboardViewModel(LoadStudentDashboard(uiRepository), connectivity)
            val viewModel = gradesViewModel!!
            compose.setContent {
                val state by viewModel.gradesState.collectAsState()
                LuminoStudyTheme {
                    StudentGradesScreen(
                        state = state,
                        selectionScopeKey = "sp07-$runId",
                        onPeriodSelected = { selected -> viewModel.loadGrades(MobileContext(context.institutionId, MobileRole.STUDENT), selected) },
                        onRetry = { selected -> viewModel.loadGrades(MobileContext(context.institutionId, MobileRole.STUDENT), selected) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            compose.runOnIdle { viewModel.loadGrades(MobileContext(context.institutionId, MobileRole.STUDENT), periodId) }
            compose.waitUntil(5_000) { viewModel.gradesState.value == StudentGradesUiState.NetworkUnavailable }
            compose.onNodeWithText(ASSESSMENT_NAME).assertDoesNotExist()
            assertEquals("A closed process gate must not call the API while session requires online verification", 0, uiApi.gradeRequests)

            val freshGrant = secondStore!!.acceptAndStoreIssuedGrant(
                compactJws = signer.issueGrades(context, periodId, time.wallClockMillis() / 1000),
                trustedJwks = jwks,
                expectedUserId = context.userId,
                expectedInstitutionId = context.institutionId,
                expectedRole = context.role,
                expectedDeviceThumbprint = context.deviceThumbprint,
                expectedModules = setOf(OfflineModule.GRADES),
                expectedGeneration = secondStore!!.captureWriteGeneration(),
                expectedAcademicPeriodId = periodId,
                expectedContext = context,
                replacePriorIssuedContexts = false,
            )
            assertEquals(context, freshGrant.context)
            sessionOfflineOnly = false
            uiResolver.activate(context.userId, context.institutionId, MobileRole.STUDENT, freshGrant.context)
            compose.runOnIdle { viewModel.loadGrades(MobileContext(context.institutionId, MobileRole.STUDENT), periodId) }
            compose.waitUntil(5_000) { viewModel.gradesState.value is StudentGradesUiState.Success }
            compose.onNodeWithText(ASSESSMENT_NAME).assertExists()
            compose.onNodeWithText("4.50", substring = true).assertExists()
            assertEquals("Online response must be fetched once", 1, uiApi.gradeRequests)

            sessionOfflineOnly = true
            uiApi.failOnRequest = true
            connectivity.onLost(702)
            compose.waitUntil(5_000) {
                (viewModel.gradesState.value as? StudentGradesUiState.Success)?.snapshotStatus?.offline == true
            }
            compose.onNodeWithTag("student-grades-content").assertExists()
            compose.onNodeWithText(ASSESSMENT_NAME).assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.student_grade_offline_assessment)).assertExists()
            compose.onNodeWithText("Matemáticas").assertExists()
            compose.onAllNodesWithText("Periodo sintético 1").assertCountEquals(2)
            compose.onNodeWithText("4.50", substring = true).assertExists()
            compose.onNodeWithTag("student-academic-retry").assertDoesNotExist()
            assertEquals("Offline render must not call the API or expose Retry", 1, uiApi.gradeRequests)

            offlineResolver.activate(context.userId, context.institutionId, MobileRole.STUDENT, freshGrant.context)
            assertEquals(periodId, secondStore!!.uniqueAuthorizedPeriod(context, OfflineModule.GRADES))

            val offline = offlineRepository.loadGradesSnapshot(
                StudentDashboardContext(context.institutionId, yearId), periodId,
            ).getOrThrow()
            assertTrue(offline.status.offline)
            assertEquals(0, offlineApi.gradeRequests)
            assertEquals("", offline.value.items.single().assessmentName)
            assertEquals(periodId, offline.value.periods.single().id)
            assertEquals("Matemáticas", offline.value.items.single().subjectName)
            assertNull(offline.value.items.single().comment)
            assertEquals("", offline.value.items.single().teacherName)
            assertEquals(1, secondDatabase!!.envelopes().all().size)
            assertEquals(1, secondDatabase!!.grants().all().size)
        } finally {
            runCatching { gradesViewModel?.clear() }
            runCatching { firstStore?.closeForOnlineRevalidation() }
            runCatching { secondStore?.closeForOnlineRevalidation() }
            runCatching { firstDatabase?.close() }
            runCatching { secondDatabase?.close() }
            if (ownsRunResources) {
                val keyCleanupFailure = runCatching { keys.deleteAllOfflineKeys() }.exceptionOrNull()
                ownedFiles.forEach { file ->
                    if (file.exists()) assertTrue("Only run-owned database artifacts may be removed", file.delete())
                }
                assertTrue("Run database and sidecars must be removed", ownedFiles.none(File::exists))
                assertTrue("Run aliases must be removed", androidKeyStore.aliases().asSequence().none { it.startsWith(aliasPrefix) })
                keyCleanupFailure?.let { throw AssertionError("Run-owned Keystore cleanup failed", it) }
            }
        }
    }

    private fun contextResolver(context: OfflineContext, offlineOnly: Boolean): GrantBoundOfflineAcademicContextResolver {
        return contextResolver(context) { offlineOnly }
    }

    private fun contextResolver(context: OfflineContext, offlineOnly: () -> Boolean): GrantBoundOfflineAcademicContextResolver {
        val user = SessionUser(
            id = context.userId,
            email = "",
            firstName = "Synthetic",
            lastName = "Student",
            memberships = listOf(SchoolMembership(context.institutionId, "Synthetic Institution", setOf(MobileRole.STUDENT))),
            offlineOnly = offlineOnly(),
        )
        return GrantBoundOfflineAcademicContextResolver(
            sessionUser = { user.copy(offlineOnly = offlineOnly()) },
            selectedContext = { userId ->
                MobileContext(context.institutionId, MobileRole.STUDENT).takeIf { userId == context.userId }
            },
        )
    }

    private fun gradesFixture(context: OfflineContext, yearId: String, periodId: String): ApiStudentGradesResponseDto {
        val classroomId = UUID.nameUUIDFromBytes("${context.userId}:classroom".toByteArray()).toString()
        val enrollmentId = UUID.nameUUIDFromBytes("${context.userId}:enrollment".toByteArray()).toString()
        val subjectId = UUID.nameUUIDFromBytes("${context.userId}:subject".toByteArray()).toString()
        val assignmentId = UUID.nameUUIDFromBytes("${context.userId}:assignment".toByteArray()).toString()
        val gradeId = UUID.nameUUIDFromBytes("${context.userId}:grade".toByteArray()).toString()
        val assessmentId = UUID.nameUUIDFromBytes("${context.userId}:assessment".toByteArray()).toString()
        val year = ApiStudentAcademicYearNameDto(yearId, "2026")
        val scheduleClassroom = ApiStudentScheduleClassroomDto(classroomId, PRIVATE_CLASSROOM_CANARY)
        val subject = ApiStudentSubjectDto(subjectId, "Matemáticas", "MAT-9")
        val teacher = ApiStudentTeacherDto(ApiStudentTeacherUserDto(PRIVATE_TEACHER_CANARY, "Synthetic"))
        val enrollment = ApiStudentGradeEnrollmentDto(enrollmentId, year, scheduleClassroom)
        return ApiStudentGradesResponseDto(
            enrollment = ApiStudentAcademicContextEnrollmentDto(
                enrollmentId,
                year,
                ApiStudentAcademicContextClassroomDto(classroomId, PRIVATE_CLASSROOM_CANARY, "9"),
            ),
            academicYear = year,
            periods = listOf(ApiStudentGradeAcademicPeriodDto(periodId, "Periodo sintético 1", "2026-01-01", "2026-06-30", false)),
            items = listOf(ApiStudentGradeItemDto(
                id = gradeId,
                score = "4.50",
                comment = PRIVATE_COMMENT_CANARY,
                enrollment = enrollment,
                assessment = ApiStudentGradeAssessmentDto(
                    id = assessmentId,
                    name = ASSESSMENT_NAME,
                    createdAt = "2026-03-15T12:00:00Z",
                    weight = "20.00",
                    maxScore = "5.00",
                    academicPeriod = ApiStudentGradeAssessmentPeriodDto(periodId, "Periodo sintético 1"),
                    teachingAssignment = ApiStudentTaskTeachingAssignmentDto(
                        assignmentId,
                        subject,
                        scheduleClassroom,
                        teacher,
                    ),
                ),
            )),
            summary = listOf(ApiStudentGradeSummaryDto(periodId, "Periodo sintético 1", "4.25")),
        )
    }

    private class SyntheticGradesApi(
        private val fixture: ApiStudentGradesResponseDto,
        private val expectedSchoolId: String,
    ) : StudentDashboardApi {
        var gradeRequests = 0
        var failOnRequest = false

        override suspend fun grades(
            schoolId: String,
            academicYearId: String?,
            academicPeriodId: String?,
        ): Response<ApiStudentGradesResponseDto> {
            check(!failOnRequest) { "Offline repository attempted a network request" }
            gradeRequests++
            check(schoolId == expectedSchoolId)
            check(academicPeriodId == fixture.periods.single().id)
            return Response.success(fixture)
        }

        override suspend fun dashboard(schoolId: String, academicYearId: String?) = error("Unexpected dashboard request")
        override suspend fun subjectDetail(schoolId: String, assignmentId: String) = error("Unexpected subject request")
        override suspend fun subjects(schoolId: String, academicYearId: String?) = error("Unexpected subjects request")
        override suspend fun schedule(schoolId: String, academicYearId: String?) = error("Unexpected schedule request")
        override suspend fun attendance(
            schoolId: String,
            academicYearId: String?,
            from: String?,
            to: String?,
            academicPeriodId: String?,
            subjectId: String?,
            status: String?,
        ) = error("Unexpected attendance request")
    }

    private companion object {
        const val ASSESSMENT_NAME = "Examen bimestral de Matemáticas"
        const val PRIVATE_COMMENT_CANARY = "PRIVATE_COMMENT_CANARY_SP07"
        const val PRIVATE_TEACHER_CANARY = "PRIVATE_TEACHER_CANARY_SP07"
        const val PRIVATE_CLASSROOM_CANARY = "PRIVATE_CLASSROOM_CANARY_SP07"
    }
}
