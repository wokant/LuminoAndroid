package com.wokant.luminostudy.studentdashboard

import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.network.ConnectivityRestorationEvents
import com.wokant.luminostudy.offline.OfflineGrantAnchor
import com.wokant.luminostudy.offline.OfflineGrantClaims
import com.wokant.luminostudy.offline.OfflineModule
import com.wokant.luminostudy.offline.OfflineSnapshotDisplayAuthorization
import com.wokant.luminostudy.offline.OfflineTimeSource
import com.wokant.luminostudy.offline.VerifiedOfflineGrant
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotResult
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.LoadStudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardContext
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboardRepository
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import com.wokant.luminostudy.studentdashboard.presentation.StudentAcademicQueryCoordinator
import com.wokant.luminostudy.studentdashboard.presentation.StudentGradesUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StudentAcademicQueryCoordinatorTest {
    @Test
    fun expiredOfflineEmptyGradesSnapshotIsRemovedFromPresentationState() = runTest {
        val clock = SyntheticOfflineClock()
        val grant = VerifiedOfflineGrant.fromVerification(
            OfflineGrantClaims(
                jti = "synthetic-jti",
                userId = "synthetic-user",
                sessionId = "synthetic-session",
                institutionId = "synthetic-school",
                role = "STUDENT",
                studentId = "synthetic-student",
                deviceThumbprint = "synthetic-device",
                authVersion = 1,
                contextRevision = "synthetic-context",
                issuedAtEpochSeconds = 10,
                notBeforeEpochSeconds = 10,
                expiresAtEpochSeconds = 20,
                modules = mapOf(OfflineModule.GRADES to null),
            ),
            OfflineGrantAnchor(
                capturedWallClockMillis = 10_000,
                capturedElapsedRealtimeMillis = 1_000,
                expiresElapsedRealtimeMillis = 2_000,
                bootCount = clock.bootCount()!!,
            ),
        )
        val activeGrant = MutableStateFlow<VerifiedOfflineGrant?>(grant)
        val authorization = OfflineSnapshotDisplayAuthorization(
            time = clock,
            activeDisplayGrant = activeGrant,
            grant = grant,
            expiresElapsedRealtimeMillis = 2_000,
        )
        val emptyGrades = StudentGrades(
            hasActiveEnrollment = true,
            academicYearName = "Synthetic academic year",
            periods = emptyList(),
            items = emptyList(),
            summaries = emptyList(),
        )
        val repository = object : StudentDashboardRepository {
            override suspend fun load(context: StudentDashboardContext): Result<StudentDashboard> =
                Result.failure(UnsupportedOperationException("Not used by this focused test"))

            override suspend fun loadGradesSnapshot(
                context: StudentDashboardContext,
                academicPeriodId: String?,
            ): Result<AcademicSnapshotResult<StudentGrades>> = Result.success(
                AcademicSnapshotResult(
                    value = emptyGrades,
                    status = AcademicSnapshotStatus(offline = true, displayAuthorization = authorization),
                ),
            )
        }
        val coordinator = StudentAcademicQueryCoordinator(
            loadStudentDashboard = LoadStudentDashboard(repository),
            connectivity = ConnectivityRestorationEvents(),
            scope = backgroundScope,
            needsOnlineVerification = { false },
        )

        coordinator.loadGrades(MobileContext("synthetic-school", MobileRole.STUDENT))
        runCurrent()
        val emptyState = coordinator.gradesState.value as StudentGradesUiState.Empty
        assertTrue(emptyState.grades.hasActiveEnrollment)
        assertTrue(emptyState.snapshotStatus.offline)

        clock.elapsedRealtimeMillis = 2_000
        coordinator.recheckOfflineSnapshotAccess()

        assertEquals(StudentGradesUiState.NetworkUnavailable, coordinator.gradesState.value)
        assertFalse(coordinator.gradesState.value is StudentGradesUiState.Empty)
    }

    private class SyntheticOfflineClock : OfflineTimeSource {
        var elapsedRealtimeMillis: Long = 1_000
        override fun wallClockMillis(): Long = 10_000
        override fun elapsedRealtimeMillis(): Long = elapsedRealtimeMillis
        override fun bootCount(): Long = 7
    }
}
