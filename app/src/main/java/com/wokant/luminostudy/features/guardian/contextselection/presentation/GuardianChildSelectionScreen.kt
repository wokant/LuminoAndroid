package com.wokant.luminostudy.features.guardian.contextselection.presentation

import com.wokant.luminostudy.features.publishedreports.PublishedReportsRoute
import com.wokant.luminostudy.features.guardianfinance.GuardianFinanceRoute

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardUiState
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardViewModel
import com.wokant.luminostudy.features.guardian.dashboard.presentation.GuardianDashboardScreen
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectsScreen
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectsUiState
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectsViewModel
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectDetailViewModel
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectDetailUiState
import com.wokant.luminostudy.features.guardian.subjects.presentation.GuardianSubjectDetailScreen
import com.wokant.luminostudy.features.guardian.schedule.presentation.GuardianScheduleScreen
import com.wokant.luminostudy.features.guardian.schedule.presentation.GuardianScheduleUiState
import com.wokant.luminostudy.features.guardian.notifications.presentation.GuardianNotificationsViewModel
import com.wokant.luminostudy.features.guardian.notifications.presentation.GuardianNotificationsScreen
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianContentUiState
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianTasksViewModel
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianNewsViewModel
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianEventsViewModel
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianContentViewModel
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianContentRoute
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentFeature
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianGradesViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianAttendanceViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianProgressOverviewViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianProgressViewModel
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianProgressUiState
import com.wokant.luminostudy.features.guardian.progress.presentation.GuardianProgressScreen
import com.wokant.luminostudy.features.guardian.progress.domain.GuardianProgressFeature
import com.wokant.luminostudy.features.guardian.schedule.presentation.GuardianScheduleViewModel

@Composable
fun GuardianChildSelectionScreen(
    viewModel: GuardianContextViewModel,
    dashboardViewModel: GuardianDashboardViewModel? = null,
    subjectsViewModel: GuardianSubjectsViewModel? = null,
    subjectDetailViewModel: GuardianSubjectDetailViewModel? = null,
    scheduleViewModel: GuardianScheduleViewModel? = null,
    gradesViewModel: GuardianGradesViewModel? = null,
    attendanceViewModel: GuardianAttendanceViewModel? = null,
    progressViewModel: GuardianProgressOverviewViewModel? = null,
    tasksViewModel: GuardianTasksViewModel? = null,
    newsViewModel: GuardianNewsViewModel? = null,
    eventsViewModel: GuardianEventsViewModel? = null,
    notificationsViewModel: GuardianNotificationsViewModel? = null,
    activeUserId: String,
    activeSchoolId: String,
    institutionName: String = "",
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    onLogout: () -> Unit,
    onRetry: () -> Unit,
) {
    val currentState by viewModel.state.collectAsState()
    val state = if (viewModel.stateFor(activeUserId, activeSchoolId) == GuardianContextUiState.Hidden) {
        GuardianContextUiState.Hidden
    } else currentState
    if (state is GuardianContextUiState.Content && state.selectedChildId != null && dashboardViewModel != null) {
        val child = state.context.children.firstOrNull { it.studentId == state.selectedChildId }
        if (child == null) {
            LaunchedEffect(state.selectedChildId) { viewModel.clearSelectedChild() }
            GuardianContextLoadingContent()
        } else {
            var academicDestination by remember(activeUserId, activeSchoolId, child.studentId) {
                mutableStateOf(GuardianAcademicDestination.DASHBOARD)
            }
            var selectedAssignmentId by remember(activeUserId, activeSchoolId, child.studentId) { mutableStateOf<String?>(null) }
            var periodId by remember(activeUserId, activeSchoolId, child.studentId, academicDestination) { mutableStateOf<String?>(null) }
            val contentModel: GuardianContentViewModel? = when (academicDestination) {
                GuardianAcademicDestination.TASKS -> tasksViewModel
                GuardianAcademicDestination.NEWS -> newsViewModel
                GuardianAcademicDestination.EVENTS -> eventsViewModel
                else -> null
            }
            val progressModel: GuardianProgressViewModel? = when (academicDestination) {
                GuardianAcademicDestination.GRADES -> gradesViewModel
                GuardianAcademicDestination.ATTENDANCE -> attendanceViewModel
                GuardianAcademicDestination.PROGRESS -> progressViewModel
                else -> null
            }
            val dashboardSnapshot by dashboardViewModel.state.collectAsState()
            val visibleDashboardState = dashboardViewModel.stateFor(activeUserId, activeSchoolId, child.studentId)
                .takeIf { it == dashboardSnapshot } ?: GuardianDashboardUiState.Hidden
            LaunchedEffect(activeUserId, activeSchoolId, child.studentId) {
                dashboardViewModel.load(activeUserId, activeSchoolId, child.studentId)
            }
            val currentDashboardState = if (visibleDashboardState == GuardianDashboardUiState.Hidden) GuardianDashboardUiState.Loading
                else visibleDashboardState
            val academicYearId = (currentDashboardState as? GuardianDashboardUiState.Content)
                ?.dashboard?.enrollment?.academicYear?.id
            LaunchedEffect(academicDestination, activeUserId, activeSchoolId, child.studentId, academicYearId, periodId) {
                if (academicDestination == GuardianAcademicDestination.DASHBOARD && academicYearId != null) {
                    tasksViewModel?.load(activeUserId, activeSchoolId, child.studentId, academicYearId)
                    eventsViewModel?.load(activeUserId, activeSchoolId, child.studentId, academicYearId)
                }
                if (contentModel != null && academicYearId != null) {
                    contentModel.load(activeUserId, activeSchoolId, child.studentId, academicYearId)
                }
                if (progressModel != null && academicYearId != null) {
                    progressModel.load(activeUserId, activeSchoolId, child.studentId, academicYearId, periodId)
                }
                when {
                    academicDestination == GuardianAcademicDestination.SUBJECTS && subjectsViewModel != null && academicYearId != null ->
                        subjectsViewModel.load(activeUserId, activeSchoolId, child.studentId, academicYearId)
                    academicDestination == GuardianAcademicDestination.SCHEDULE && scheduleViewModel != null && academicYearId != null ->
                        scheduleViewModel.load(activeUserId, activeSchoolId, child.studentId, academicYearId)
                    academicDestination == GuardianAcademicDestination.SUBJECT_DETAIL && subjectDetailViewModel != null &&
                        academicYearId != null && selectedAssignmentId != null ->
                        subjectDetailViewModel.load(activeUserId, activeSchoolId, child.studentId, selectedAssignmentId!!, academicYearId)
                    else -> {
                        subjectsViewModel?.clear()
                        scheduleViewModel?.clear()
                        subjectDetailViewModel?.clear()
                    }
                }
            }
            when {
                academicDestination == GuardianAcademicDestination.MESSAGES ->
                    com.wokant.luminostudy.features.messaging.MessagingRoute(
                        com.wokant.luminostudy.features.messaging.MessagingRole.GUARDIAN, activeUserId, activeSchoolId, child.studentId
                    ) { academicDestination = GuardianAcademicDestination.DASHBOARD }
                academicDestination == GuardianAcademicDestination.FINANCE ->
                    GuardianFinanceRoute(activeUserId, activeSchoolId, child.studentId) { academicDestination = GuardianAcademicDestination.DASHBOARD }
                academicDestination == GuardianAcademicDestination.REPORTS ->
                    PublishedReportsRoute(activeUserId, activeSchoolId, child.studentId,
                        onBack = { academicDestination = GuardianAcademicDestination.DASHBOARD })
                academicDestination == GuardianAcademicDestination.NOTIFICATIONS && notificationsViewModel != null ->
                    GuardianNotificationsScreen(notificationsViewModel, activeUserId, activeSchoolId,
                        onBack = { notificationsViewModel.clear(); academicDestination = GuardianAcademicDestination.DASHBOARD })
                contentModel != null && academicYearId != null -> {
                    GuardianContentRoute(contentModel, activeUserId, activeSchoolId, child.studentId, academicYearId,
                        onBack = { contentModel.clear(); academicDestination = GuardianAcademicDestination.DASHBOARD })
                }
                progressModel != null && academicYearId != null -> {
                    val feature = progressModel.feature
                    val snapshot by progressModel.state.collectAsState()
                    val scopedState = progressModel.stateFor(activeUserId, activeSchoolId, child.studentId, academicYearId, periodId)
                    val visibleState = if (scopedState == snapshot) scopedState else GuardianProgressUiState.Hidden
                    GuardianProgressScreen(
                        feature = feature,
                        state = visibleState,
                        onBack = { progressModel.clear(); academicDestination = GuardianAcademicDestination.DASHBOARD },
                        onRetry = { progressModel.load(activeUserId, activeSchoolId, child.studentId, academicYearId, periodId) },
                        onPeriod = { periodId = it },
                    )
                }
                academicDestination == GuardianAcademicDestination.SUBJECTS && subjectsViewModel != null -> {
                    val academicState = if (academicYearId == null) GuardianSubjectsUiState.Hidden
                    else subjectsViewModel.stateFor(activeUserId, activeSchoolId, child.studentId, academicYearId)
                    GuardianSubjectsScreen(
                        state = academicState,
                        onBack = { academicDestination = GuardianAcademicDestination.DASHBOARD },
                        onRetry = { if (academicYearId != null) subjectsViewModel.load(activeUserId, activeSchoolId, child.studentId, academicYearId) },
                        onOpenSubject = { subject ->
                            selectedAssignmentId = subject.assignmentId
                            academicDestination = GuardianAcademicDestination.SUBJECT_DETAIL
                        },
                    )
                }
                academicDestination == GuardianAcademicDestination.SUBJECT_DETAIL && subjectDetailViewModel != null && selectedAssignmentId != null -> {
                    val assignmentId = selectedAssignmentId!!
                    val detailState = if (academicYearId == null) GuardianSubjectDetailUiState.Hidden
                    else subjectDetailViewModel.stateFor(activeUserId, activeSchoolId, child.studentId, assignmentId, academicYearId)
                    GuardianSubjectDetailScreen(
                        state = detailState,
                        onBack = { academicDestination = GuardianAcademicDestination.SUBJECTS },
                        onRetry = {
                            if (academicYearId != null) subjectDetailViewModel.load(activeUserId, activeSchoolId, child.studentId, assignmentId, academicYearId)
                        },
                    )
                }
                academicDestination == GuardianAcademicDestination.SCHEDULE && scheduleViewModel != null -> {
                    val academicState = if (academicYearId == null) GuardianScheduleUiState.Hidden
                    else scheduleViewModel.stateFor(activeUserId, activeSchoolId, child.studentId, academicYearId)
                    GuardianScheduleScreen(
                        state = academicState,
                        onBack = { academicDestination = GuardianAcademicDestination.DASHBOARD },
                        onRetry = { if (academicYearId != null) scheduleViewModel.load(activeUserId, activeSchoolId, child.studentId, academicYearId) },
                    )
                }
                else -> {
                    val taskSnapshot = tasksViewModel?.state?.collectAsState()?.value
                    val eventSnapshot = eventsViewModel?.state?.collectAsState()?.value
                    val tasks = if (academicYearId != null && tasksViewModel != null)
                        tasksViewModel.stateFor(activeUserId, activeSchoolId, child.studentId, academicYearId)
                            .takeIf { it == taskSnapshot } ?: GuardianContentUiState.Hidden
                        else GuardianContentUiState.Hidden
                    val events = if (academicYearId != null && eventsViewModel != null)
                        eventsViewModel.stateFor(activeUserId, activeSchoolId, child.studentId, academicYearId)
                            .takeIf { it == eventSnapshot } ?: GuardianContentUiState.Hidden
                        else GuardianContentUiState.Hidden
                    GuardianDashboardScreen(
                    tasksState = tasks,
                    eventsState = events,
                    institutionName = institutionName,
                    state = currentDashboardState,
                    onChangeChild = {
                        subjectsViewModel?.clear()
                        scheduleViewModel?.clear()
                        subjectDetailViewModel?.clear()
                        tasksViewModel?.clear()
                        newsViewModel?.clear()
                        eventsViewModel?.clear()
                        notificationsViewModel?.clear()
                        gradesViewModel?.clear()
                        attendanceViewModel?.clear()
                        progressViewModel?.clear()
                        dashboardViewModel.clear()
                        viewModel.clearSelectedChild()
                    },
                    onChangeInstitution = onChangeInstitution,
                    onChangeRole = onChangeRole,
                    onLogout = onLogout,
                    onRetry = { dashboardViewModel.load(activeUserId, activeSchoolId, child.studentId) },
                    onOpenSubjects = { academicDestination = GuardianAcademicDestination.SUBJECTS },
                    onOpenSchedule = { academicDestination = GuardianAcademicDestination.SCHEDULE },
                    onOpenGrades = { academicDestination = GuardianAcademicDestination.GRADES },
                    onOpenAttendance = { academicDestination = GuardianAcademicDestination.ATTENDANCE },
                    onOpenProgress = { academicDestination = GuardianAcademicDestination.PROGRESS },
                    onOpenTasks = { academicDestination = GuardianAcademicDestination.TASKS },
                    onOpenNews = { academicDestination = GuardianAcademicDestination.NEWS },
                    onOpenEvents = { academicDestination = GuardianAcademicDestination.EVENTS },
                    onOpenNotifications = { academicDestination = GuardianAcademicDestination.NOTIFICATIONS },
                    onOpenReports = { academicDestination = GuardianAcademicDestination.REPORTS },
                    onOpenFinance = { academicDestination = GuardianAcademicDestination.FINANCE },
                    onOpenMessages = { academicDestination = GuardianAcademicDestination.MESSAGES },
                )
                }
            }
        }
        return
    }
    GuardianChildSelectionScreen(
        state = state,
        onSelectChild = viewModel::selectChild,
        onChangeInstitution = onChangeInstitution,
        onChangeRole = onChangeRole,
        onLogout = onLogout,
        onRetry = onRetry,
    )
}

private enum class GuardianAcademicDestination { DASHBOARD, SUBJECTS, SUBJECT_DETAIL, SCHEDULE, GRADES, ATTENDANCE, PROGRESS, TASKS, NEWS, EVENTS, NOTIFICATIONS, REPORTS, FINANCE, MESSAGES }

@Composable
private fun GuardianContextLoadingContent() {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator()
        Text(stringResource(R.string.guardian_context_loading))
    }
}

@Composable
fun GuardianChildSelectionScreen(
    state: GuardianContextUiState,
    onSelectChild: (GuardianChild) -> Unit,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    onLogout: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp).testTag("guardianChildSelection"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(stringResource(R.string.guardian_select_child_title), style = MaterialTheme.typography.headlineSmall)
        when (val current = state) {
            GuardianContextUiState.Hidden, GuardianContextUiState.Loading -> {
                CircularProgressIndicator()
                Text(stringResource(R.string.guardian_context_loading))
            }
            is GuardianContextUiState.Content -> {
                Text(current.context.schoolName, style = MaterialTheme.typography.titleMedium)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(current.context.children, key = GuardianChild::studentId) { child ->
                        val selected = current.selectedChildId == child.studentId
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag("guardian-child-${child.studentId}"),
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                            onClick = { onSelectChild(child) },
                        ) {
                            Text(child.displayName, Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (current.selectedChildId != null) {
                    Text(stringResource(R.string.guardian_child_selected), color = MaterialTheme.colorScheme.primary)
                }
            }
            GuardianContextUiState.Empty -> Text(stringResource(R.string.guardian_no_children))
            GuardianContextUiState.ConnectionRequired -> {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry_connection)) }
            }
            GuardianContextUiState.Error -> {
                Text(stringResource(R.string.guardian_context_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
        Button(onClick = onChangeInstitution) { Text(stringResource(R.string.change_institution)) }
        Button(onClick = onChangeRole) { Text(stringResource(R.string.change_profile)) }
        Button(onClick = onLogout) { Text(stringResource(R.string.sign_out)) }
    }
}
