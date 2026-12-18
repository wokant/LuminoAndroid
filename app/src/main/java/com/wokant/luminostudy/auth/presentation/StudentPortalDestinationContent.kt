package com.wokant.luminostudy.auth.presentation

import com.wokant.luminostudy.features.publishedreports.StudentPublishedReportsEntry

import com.wokant.luminostudy.designsystem.components.ContextGlyph
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceScreen
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceUiState
import com.wokant.luminostudy.features.student.dashboard.presentation.StudentDashboardScreen
import com.wokant.luminostudy.studentdashboard.presentation.StudentDashboardViewModel
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesScreen
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleScreen
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectDetailUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsScreen
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsUiState
import com.wokant.luminostudy.features.student.subjects.presentation.StudentSubjectsViewModel
import com.wokant.luminostudy.features.student.schedule.presentation.StudentScheduleViewModel
import com.wokant.luminostudy.features.student.grades.presentation.StudentGradesViewModel
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTasksViewModel
import com.wokant.luminostudy.features.student.tasks.presentation.StudentTasksRoute
import com.wokant.luminostudy.features.student.attendance.presentation.StudentAttendanceViewModel

/** Renders feature content for a selected portal destination, keeping feature state wiring out of the shell. */
@Composable
internal fun StudentPortalDestinationContent(
    user: SessionUser,
    context: MobileContext,
    institutionName: String,
    destination: PortalDestination,
    viewModel: StudentDashboardViewModel?,
    subjectsViewModel: StudentSubjectsViewModel?,
    scheduleViewModel: StudentScheduleViewModel?,
    gradesViewModel: StudentGradesViewModel?,
    attendanceViewModel: StudentAttendanceViewModel?,
    tasksViewModel: StudentTasksViewModel?,
    networkRevision: Long,
    offlineVerificationRequired: Boolean,
    onRetryConnection: () -> Unit,
    modifier: Modifier,
) {
    val studentViewModel = viewModel?.takeIf { context.role == MobileRole.STUDENT }
    when {
        context.role == MobileRole.STUDENT && destination.title == R.string.nav_messages -> {
            if (offlineVerificationRequired) Text(stringResource(R.string.connection_required_message))
            else com.wokant.luminostudy.features.messaging.MessagingRoute(
                com.wokant.luminostudy.features.messaging.MessagingRole.STUDENT, user.id, context.schoolId)
        }
        context.role == MobileRole.STUDENT && destination.title == MobilePortalNavigation.tasks.title && tasksViewModel != null -> {
            StudentTasksRoute(tasksViewModel, context, user.id, networkRevision, !offlineVerificationRequired, onRetryConnection, modifier)
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.home.title -> {
            val state by studentViewModel.state.collectAsState()
            StudentDashboardScreen(
                state = state,
                institutionName = institutionName,
                onRetry = { studentViewModel.load(context, user.id) },
                onRefresh = { studentViewModel.refresh(context, user.id) },
                modifier = modifier,
            )
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.subjects.title && subjectsViewModel != null -> {
            val state by subjectsViewModel.state.collectAsState()
            val detailState by subjectsViewModel.detailState.collectAsState()
            val hideOffline = offlineVerificationRequired &&
                (state as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == true
            StudentSubjectsScreen(
                subjectsState = if (hideOffline) StudentSubjectsUiState.NetworkUnavailable else state,
                detailState = if (hideOffline) StudentSubjectDetailUiState.Idle else detailState,
                onOpenSubject = { id -> subjectsViewModel.loadDetail(context, id, user.id) },
                onBack = subjectsViewModel::clearDetail,
                onRetrySubjects = {
                    if (offlineVerificationRequired || state == StudentSubjectsUiState.NetworkUnavailable) onRetryConnection()
                    else subjectsViewModel.load(context, user.id)
                },
                onRetry = { id -> subjectsViewModel.loadDetail(context, id, user.id) },
                modifier = modifier,
                onRefresh = {
                    if (offlineVerificationRequired || state == StudentSubjectsUiState.NetworkUnavailable) onRetryConnection()
                    else subjectsViewModel.refresh(context, user.id)
                },
            )
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.schedule.title && scheduleViewModel != null -> {
            val state by scheduleViewModel.state.collectAsState()
            val hideOffline = offlineVerificationRequired &&
                (state as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == true
            StudentScheduleScreen(
                state = if (hideOffline) StudentScheduleUiState.NetworkUnavailable else state,
                onRetry = {
                    if (offlineVerificationRequired || state == StudentScheduleUiState.NetworkUnavailable) onRetryConnection()
                    else scheduleViewModel.load(context, user.id)
                },
                onClear = scheduleViewModel::clear,
                modifier = modifier,
                onRefresh = {
                    if (offlineVerificationRequired || state == StudentScheduleUiState.NetworkUnavailable) onRetryConnection()
                    else scheduleViewModel.load(context, user.id)
                },
            )
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.grades.title && gradesViewModel != null -> {
            val state by gradesViewModel.state.collectAsState()
            StudentPublishedReportsEntry(user.id, context.schoolId) {
                StudentGradesScreen(
                    state = state,
                    selectionScopeKey = "${user.id}:${context.schoolId}:${context.role.name}",
                    onPeriodSelected = { gradesViewModel.load(context, it, user.id) },
                    onRetry = { gradesViewModel.load(context, it, user.id) },
                    modifier = modifier,
                    onRefresh = { gradesViewModel.load(context, it, user.id) },
                )
            }
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.attendance.title && attendanceViewModel != null -> {
            val state by attendanceViewModel.state.collectAsState()
            StudentAttendanceScreen(
                state = state,
                selectionScopeKey = "${user.id}:${context.schoolId}:${context.role.name}",
                onPeriodSelected = { attendanceViewModel.load(context, it, user.id) },
                onRetry = { attendanceViewModel.load(context, it, user.id) },
                modifier = modifier,
                onRefresh = { attendanceViewModel.load(context, it, user.id) },
            )
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.subjects.title -> {
            val state by studentViewModel.subjectsState.collectAsState()
            val detailState by studentViewModel.subjectDetailState.collectAsState()
            val hideOffline = offlineVerificationRequired &&
                (state as? StudentSubjectsUiState.Success)?.snapshotStatus?.offline == true
            StudentSubjectsScreen(
                subjectsState = if (hideOffline) StudentSubjectsUiState.NetworkUnavailable else state,
                detailState = if (hideOffline) StudentSubjectDetailUiState.Idle else detailState,
                onOpenSubject = { id -> studentViewModel.loadSubjectDetail(context, id, user.id) },
                onBack = studentViewModel::clearSubjectDetail,
                onRetrySubjects = {
                    if (offlineVerificationRequired || state == StudentSubjectsUiState.NetworkUnavailable) onRetryConnection()
                    else studentViewModel.loadSubjects(context, user.id)
                },
                onRetry = { id -> studentViewModel.loadSubjectDetail(context, id, user.id) },
                modifier = modifier,
                onRefresh = {
                    if (offlineVerificationRequired || state == StudentSubjectsUiState.NetworkUnavailable) onRetryConnection()
                    else studentViewModel.loadSubjects(context, user.id)
                },
            )
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.schedule.title -> {
            val state by studentViewModel.scheduleState.collectAsState()
            val hideOffline = offlineVerificationRequired &&
                (state as? StudentScheduleUiState.Success)?.snapshotStatus?.offline == true
            StudentScheduleScreen(
                state = if (hideOffline) StudentScheduleUiState.NetworkUnavailable else state,
                onRetry = {
                    if (offlineVerificationRequired || state == StudentScheduleUiState.NetworkUnavailable) onRetryConnection()
                    else studentViewModel.loadSchedule(context, user.id)
                },
                onClear = studentViewModel::clearSchedule,
                modifier = modifier,
                onRefresh = {
                    if (offlineVerificationRequired || state == StudentScheduleUiState.NetworkUnavailable) onRetryConnection()
                    else studentViewModel.loadSchedule(context, user.id)
                },
            )
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.grades.title -> {
            val state by studentViewModel.gradesState.collectAsState()
            StudentPublishedReportsEntry(user.id, context.schoolId) {
                StudentGradesScreen(
                    state = state,
                    selectionScopeKey = "${user.id}:${context.schoolId}:${context.role.name}",
                    onPeriodSelected = { studentViewModel.loadGrades(context, it, user.id) },
                    onRetry = { studentViewModel.loadGrades(context, it, user.id) },
                    modifier = modifier,
                    onRefresh = { studentViewModel.loadGrades(context, it, user.id) },
                )
            }
        }
        studentViewModel != null && destination.title == MobilePortalNavigation.attendance.title -> {
            val state by studentViewModel.attendanceState.collectAsState()
            StudentAttendanceScreen(
                state = state,
                selectionScopeKey = "${user.id}:${context.schoolId}:${context.role.name}",
                onPeriodSelected = { studentViewModel.loadAttendance(context, it, user.id) },
                onRetry = { studentViewModel.loadAttendance(context, it, user.id) },
                modifier = modifier,
                onRefresh = { studentViewModel.loadAttendance(context, it, user.id) },
            )
        }
        else -> PortalPlaceholder(destination, modifier)
    }
}

@Composable
private fun PortalPlaceholder(destination: PortalDestination, modifier: Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ContextGlyph(destination.icon, Modifier.size(36.dp), MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(destination.title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.portal_placeholder_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
