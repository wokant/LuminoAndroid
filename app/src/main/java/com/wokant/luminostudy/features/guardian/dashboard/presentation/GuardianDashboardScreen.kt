package com.wokant.luminostudy.features.guardian.dashboard.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.content.domain.GuardianContentData
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianContentUiState

@Composable
fun GuardianDashboardScreen(
    institutionName: String,
    state: GuardianDashboardUiState,
    onChangeChild: () -> Unit,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    onLogout: () -> Unit,
    onRetry: () -> Unit,
    onOpenSubjects: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onOpenGrades: () -> Unit = {},
    onOpenAttendance: () -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenNews: () -> Unit = {},
    onOpenEvents: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenReports: () -> Unit = {},
    onOpenFinance: () -> Unit = {},
    onOpenMessages: () -> Unit = {},
    tasksState: GuardianContentUiState = GuardianContentUiState.Hidden,
    eventsState: GuardianContentUiState = GuardianContentUiState.Hidden,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp).testTag("guardianDashboard"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.guardian_dashboard_title), style = MaterialTheme.typography.headlineSmall)
                Text(institutionName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                GuardianDashboardContent(state, tasksState, eventsState)
            }
        }
        if (state is GuardianDashboardUiState.Content) {
            item { Button(onClick = onOpenMessages, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.nav_messages)) } }
            item { Button(onClick = onOpenFinance, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.guardian_finance_title)) } }
            item { Button(onClick = onOpenReports, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.published_reports_title)) } }
            item { Button(onClick = onOpenSubjects, modifier = Modifier.fillMaxWidth().testTag("guardianOpenSubjects")) { Text(stringResource(R.string.guardian_open_subjects)) } }
            item { Button(onClick = onOpenNotifications, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.guardian_notifications_title)) } }
            item { Button(onClick = onOpenTasks, modifier = Modifier.fillMaxWidth().testTag("guardianOpenTasks")) { Text(stringResource(R.string.guardian_content_tasks)) } }
            item { Button(onClick = onOpenNews, modifier = Modifier.fillMaxWidth().testTag("guardianOpenNews")) { Text(stringResource(R.string.guardian_content_news)) } }
            item { Button(onClick = onOpenEvents, modifier = Modifier.fillMaxWidth().testTag("guardianOpenEvents")) { Text(stringResource(R.string.guardian_content_events)) } }
            item { Button(onClick = onOpenGrades, modifier = Modifier.fillMaxWidth().testTag("guardianOpenGrades")) { Text(stringResource(R.string.guardian_grades_title)) } }
            item { Button(onClick = onOpenAttendance, modifier = Modifier.fillMaxWidth().testTag("guardianOpenAttendance")) { Text(stringResource(R.string.guardian_attendance_title)) } }
            item { Button(onClick = onOpenProgress, modifier = Modifier.fillMaxWidth().testTag("guardianOpenProgress")) { Text(stringResource(R.string.guardian_progress_title)) } }
            item { Button(onClick = onOpenSchedule, modifier = Modifier.fillMaxWidth().testTag("guardianOpenSchedule")) { Text(stringResource(R.string.guardian_open_schedule)) } }
        }
        item { Button(onClick = onChangeChild, modifier = Modifier.fillMaxWidth().testTag("guardianChangeChild")) { Text(stringResource(R.string.guardian_change_child)) } }
        item { Button(onClick = onChangeInstitution, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.change_institution)) } }
        item { Button(onClick = onChangeRole, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.change_profile)) } }
        item { Button(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sign_out)) } }
        when (state) {
            GuardianDashboardUiState.Error -> item {
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().testTag("guardianDashboardRetry")) {
                    Text(stringResource(R.string.retry))
                }
            }
            GuardianDashboardUiState.ConnectionRequired -> item {
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().testTag("guardianDashboardRetry")) {
                    Text(stringResource(R.string.retry_connection))
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun GuardianDashboardContent(state: GuardianDashboardUiState, tasksState: GuardianContentUiState, eventsState: GuardianContentUiState) {
    when (state) {
        GuardianDashboardUiState.Hidden, GuardianDashboardUiState.Loading -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator()
            Text(stringResource(R.string.guardian_dashboard_loading), modifier = Modifier.testTag("guardianDashboardLoading"))
        }
        is GuardianDashboardUiState.Content -> GuardianDashboardSummary(state, tasksState, eventsState)
        is GuardianDashboardUiState.Empty -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GuardianStudentCard(state.dashboard.student.displayName)
            Text(stringResource(R.string.guardian_dashboard_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("guardianDashboardEmpty"))
        }
        GuardianDashboardUiState.ConnectionRequired -> Text(
            stringResource(R.string.connection_required_message),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("guardianDashboardConnectionRequired"),
        )
        GuardianDashboardUiState.Error -> Text(
            stringResource(R.string.guardian_dashboard_error_message),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("guardianDashboardError"),
        )
    }
}

@Composable
private fun GuardianDashboardSummary(state: GuardianDashboardUiState.Content, tasksState: GuardianContentUiState, eventsState: GuardianContentUiState) {
    val dashboard = state.dashboard
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GuardianStudentCard(dashboard.student.displayName)
        if (dashboard.subjects.isNotEmpty()) {
            Text(stringResource(R.string.guardian_subjects_title), style = MaterialTheme.typography.titleMedium)
            dashboard.subjects.forEach { Text(it.name, style = MaterialTheme.typography.bodyMedium) }
        }
        if (dashboard.news.isNotEmpty()) {
            Text(stringResource(R.string.guardian_content_news), style = MaterialTheme.typography.titleMedium)
            dashboard.news.forEach {
                Text(it.title, style = MaterialTheme.typography.titleSmall)
                Text(it.content, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (dashboard.enrollment != null) {
            Text(stringResource(R.string.guardian_content_tasks), style = MaterialTheme.typography.titleMedium)
            when (tasksState) {
                is GuardianContentUiState.Content -> (tasksState.data as? GuardianContentData.Tasks)?.items?.take(3)?.forEach {
                    Text(it.title, style = MaterialTheme.typography.titleSmall)
                    Text(it.subjectName, style = MaterialTheme.typography.bodySmall)
                }
                GuardianContentUiState.Empty -> Text(stringResource(R.string.guardian_content_empty))
                GuardianContentUiState.Hidden, GuardianContentUiState.Loading -> CircularProgressIndicator()
                else -> Text(stringResource(R.string.guardian_dashboard_error_message))
            }
            Text(stringResource(R.string.guardian_content_events), style = MaterialTheme.typography.titleMedium)
            when (eventsState) {
                is GuardianContentUiState.Content -> (eventsState.data as? GuardianContentData.Events)?.items?.take(3)?.forEach {
                    Text(it.title, style = MaterialTheme.typography.titleSmall)
                    Text(it.startsAt, style = MaterialTheme.typography.bodySmall)
                }
                GuardianContentUiState.Empty -> Text(stringResource(R.string.guardian_content_empty))
                GuardianContentUiState.Hidden, GuardianContentUiState.Loading -> CircularProgressIndicator()
                else -> Text(stringResource(R.string.guardian_dashboard_error_message))
            }
        }
        dashboard.enrollment?.let { enrollment ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.guardian_dashboard_academic_context), style = MaterialTheme.typography.titleSmall)
                    Text(
                        listOfNotNull(enrollment.classroom.gradeLevel?.takeIf(String::isNotBlank), enrollment.classroom.name, enrollment.academicYear.name)
                            .filter(String::isNotBlank).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (dashboard.summary.isNotEmpty()) {
            Text(stringResource(R.string.guardian_dashboard_progress), style = MaterialTheme.typography.titleMedium)
            dashboard.summary.forEach { summary ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(summary.period)
                        Text("${summary.weightedAverage}%", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        } else {
            Text(stringResource(R.string.guardian_dashboard_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GuardianStudentCard(name: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.guardian_dashboard_selected_child), style = MaterialTheme.typography.labelLarge)
            Text(name, style = MaterialTheme.typography.titleLarge)
        }
    }
}
