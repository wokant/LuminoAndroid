package com.wokant.luminostudy.studentdashboard.presentation
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.preview.AcademicPreviewFixtures
import com.wokant.luminostudy.preview.PreviewFrame

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.studentdashboard.domain.DashboardEvent
import com.wokant.luminostudy.studentdashboard.domain.DashboardGrade
import com.wokant.luminostudy.studentdashboard.domain.DashboardGradeSummary
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.DashboardTask
import com.wokant.luminostudy.studentdashboard.domain.StudentDashboard
import java.util.Locale

@Composable
fun StudentDashboardScreen(
    state: StudentDashboardUiState,
    institutionName: String,
    onRetry: () -> Unit,
    onRefresh: () -> Unit = onRetry,
    modifier: Modifier = Modifier
) {
    when (state) {
        StudentDashboardUiState.Idle, StudentDashboardUiState.Loading -> DashboardLoading(modifier)
        StudentDashboardUiState.Empty -> DashboardMessage(
            title = stringResource(R.string.dashboard_empty_title),
            message = stringResource(R.string.dashboard_empty_enrollment),
            modifier = modifier,
            tag = "student-dashboard-empty"
        )
        is StudentDashboardUiState.Success -> DashboardContent(
            dashboard = state.dashboard,
            institutionName = institutionName,
            isRefreshing = false,
            onRefresh = onRefresh,
            modifier = modifier
        )
        is StudentDashboardUiState.Refreshing -> DashboardContent(
            dashboard = state.dashboard,
            institutionName = institutionName,
            isRefreshing = true,
            onRefresh = onRefresh,
            modifier = modifier
        )
        else -> DashboardFailure(state, onRetry, modifier)
    }
}

@Composable
private fun DashboardLoading(modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp).testTag("student-dashboard-loading"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator()
        Text(stringResource(R.string.dashboard_loading), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DashboardFailure(state: StudentDashboardUiState, onRetry: () -> Unit, modifier: Modifier) {
    val message = when (state) {
        StudentDashboardUiState.Unauthorized -> R.string.dashboard_error_unauthorized
        StudentDashboardUiState.Forbidden -> R.string.dashboard_error_forbidden
        StudentDashboardUiState.InvalidResponse -> R.string.dashboard_error_invalid_response
        StudentDashboardUiState.NetworkUnavailable -> R.string.dashboard_error_network
        else -> R.string.dashboard_error_request
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp).testTag("student-dashboard-error"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("student-dashboard-retry")) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Composable
private fun DashboardMessage(title: String, message: String, modifier: Modifier, tag: String) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun DashboardContent(
    dashboard: StudentDashboard,
    institutionName: String,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier
) {
    val deviceLocale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val formattingLocale = StudentDashboardFormatting.localeFor(deviceLocale)
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize().then(
            if (isRefreshing) Modifier.testTag("student-dashboard-refreshing") else Modifier
        )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("student-dashboard-content"),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (dashboard.offlineSnapshotStatus.offline || dashboard.offlineSnapshotStatus.stale) {
                item(key = "offline-snapshot-status") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OfflineSnapshotStatusLabel(dashboard.offlineSnapshotStatus)
                        if (dashboard.isPartialOfflineSnapshot) {
                            Text(
                                stringResource(R.string.dashboard_offline_partial_notice),
                                modifier = Modifier.testTag("student-dashboard-partial-offline-notice"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (dashboard.isPartialOfflineSnapshot) {
                if (dashboard.enrollments.isNotEmpty()) item(key = "enrollments") {
                    DashboardSection(stringResource(R.string.dashboard_section_enrollment), "student-dashboard-section-enrollment") {
                        DashboardList(dashboard.enrollments.map { "${it.classroom} · ${it.academicYear}" }, R.string.dashboard_no_enrollments)
                    }
                }
                if (dashboard.tasks.isNotEmpty()) item(key = "tasks") {
                    DashboardSection(stringResource(R.string.dashboard_section_tasks), "student-dashboard-section-tasks") {
                        DashboardItems(dashboard.tasks, R.string.dashboard_no_tasks) { task -> TaskRow(task, formattingLocale) }
                    }
                }
                if (dashboard.events.isNotEmpty()) item(key = "events") {
                    DashboardSection(stringResource(R.string.dashboard_section_events), "student-dashboard-section-events") {
                        DashboardItems(dashboard.events, R.string.dashboard_no_events) { event -> EventRow(event, formattingLocale) }
                    }
                }
                if (dashboard.gradeSummaries.isNotEmpty()) item(key = "summary") {
                    DashboardSection(stringResource(R.string.dashboard_section_summary), "student-dashboard-section-summary") {
                        DashboardItems(dashboard.gradeSummaries, R.string.dashboard_no_summary) { summary -> SummaryRow(summary) }
                    }
                }
                if (dashboard.enrollments.isEmpty() && dashboard.tasks.isEmpty() && dashboard.events.isEmpty() && dashboard.gradeSummaries.isEmpty()) {
                    item(key = "offline-dashboard-empty") {
                        Text(
                            stringResource(R.string.dashboard_offline_partial_unavailable),
                            modifier = Modifier.fillMaxWidth().padding(24.dp).testTag("student-dashboard-offline-unavailable"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item(key = "student") {
                    DashboardSection(stringResource(R.string.dashboard_section_student), "student-dashboard-section-student") {
                        Text(dashboard.studentName, style = MaterialTheme.typography.titleMedium)
                        Text(institutionName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item(key = "enrollments") {
                    DashboardSection(stringResource(R.string.dashboard_section_enrollment), "student-dashboard-section-enrollment") {
                        DashboardList(dashboard.enrollments.map { "${it.classroom} · ${it.academicYear}" }, R.string.dashboard_no_enrollments)
                    }
                }
                item(key = "subjects") {
                    DashboardSection(stringResource(R.string.dashboard_section_subjects), "student-dashboard-section-subjects") {
                        DashboardItems(dashboard.subjects, R.string.dashboard_no_subjects) { subject ->
                            Text(subject.name, style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.dashboard_class_teacher, subject.classroom, subject.teacherName), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item(key = "schedule") {
                    DashboardSection(stringResource(R.string.dashboard_section_schedule), "student-dashboard-section-schedule") {
                        DashboardItems(dashboard.schedule, R.string.dashboard_no_schedule) { item -> ScheduleRow(item, formattingLocale) }
                    }
                }
                item(key = "tasks") {
                    DashboardSection(stringResource(R.string.dashboard_section_tasks), "student-dashboard-section-tasks") {
                        DashboardItems(dashboard.tasks, R.string.dashboard_no_tasks) { task -> TaskRow(task, formattingLocale) }
                    }
                }
                item(key = "events") {
                    DashboardSection(stringResource(R.string.dashboard_section_events), "student-dashboard-section-events") {
                        DashboardItems(dashboard.events, R.string.dashboard_no_events) { event -> EventRow(event, formattingLocale) }
                    }
                }
                item(key = "grades") {
                    DashboardSection(stringResource(R.string.dashboard_section_grades), "student-dashboard-section-grades") {
                        DashboardItems(dashboard.grades, R.string.dashboard_no_grades) { grade -> GradeRow(grade) }
                    }
                }
                item(key = "summary") {
                    DashboardSection(stringResource(R.string.dashboard_section_summary), "student-dashboard-section-summary") {
                        DashboardItems(dashboard.gradeSummaries, R.string.dashboard_no_summary) { summary -> SummaryRow(summary) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardSection(title: String, tag: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag(tag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun DashboardList(values: List<String>, emptyMessage: Int) {
    if (values.isEmpty()) EmptySection(emptyMessage) else values.forEach { value -> Text(value, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun <T> DashboardItems(values: List<T>, emptyMessage: Int, item: @Composable (T) -> Unit) {
    if (values.isEmpty()) EmptySection(emptyMessage) else values.forEachIndexed { index, value ->
        if (index > 0) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { item(value) }
    }
}

@Composable
private fun EmptySection(message: Int) {
    Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ScheduleRow(item: DashboardScheduleItem, locale: Locale) {
    val day = StudentDashboardFormatting.dayName(item.dayOfWeek, locale)
        ?: stringResource(R.string.dashboard_day_unavailable)
    Text(day, style = MaterialTheme.typography.labelMedium)
    Text(
        stringResource(
            R.string.dashboard_schedule_time,
            StudentDashboardFormatting.timeOrDateTime(item.startsAt, locale),
            StudentDashboardFormatting.timeOrDateTime(item.endsAt, locale)
        ),
        style = MaterialTheme.typography.labelLarge
    )
    Text(item.subject, style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.dashboard_class_teacher, item.classroom, item.teacherName), style = MaterialTheme.typography.bodySmall)
    item.room?.takeIf(String::isNotBlank)?.let { Text(stringResource(R.string.dashboard_room, it), style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun TaskRow(task: DashboardTask, locale: Locale) {
    task.title.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
    task.subject.takeIf(String::isNotBlank)?.let { Text(stringResource(R.string.dashboard_subject_label, it), style = MaterialTheme.typography.bodySmall) }
    task.dueAt?.takeIf(String::isNotBlank)?.let {
        Text(stringResource(R.string.dashboard_due_date, StudentDashboardFormatting.dateOrDateTime(it, locale)), style = MaterialTheme.typography.bodySmall)
    }
    task.description?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun EventRow(event: DashboardEvent, locale: Locale) {
    event.title.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
    Text(
        stringResource(
            R.string.dashboard_event_time,
            StudentDashboardFormatting.dateOrDateTime(event.startsAt, locale),
            StudentDashboardFormatting.dateOrDateTime(event.endsAt, locale)
        ),
        style = MaterialTheme.typography.bodySmall
    )
    event.location?.takeIf(String::isNotBlank)?.let { Text(stringResource(R.string.dashboard_location, it), style = MaterialTheme.typography.bodySmall) }
    event.description?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun GradeRow(grade: DashboardGrade) {
    Text(grade.assessmentName, style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.dashboard_grade_details, grade.subject, grade.period), style = MaterialTheme.typography.bodySmall)
    Text(
        grade.score?.let { score -> grade.maxScore?.let { stringResource(R.string.dashboard_grade_score_of, score, it) } ?: score }
            ?: stringResource(R.string.dashboard_grade_unavailable),
        style = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun SummaryRow(summary: DashboardGradeSummary) {
    Text(stringResource(R.string.dashboard_summary_period, summary.period), style = MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.dashboard_summary_average, summary.weightedAverage), style = MaterialTheme.typography.bodyLarge)
}

@Preview(name = "Dashboard · contenido · claro · ES", locale = "es", showBackground = true)
@Preview(name = "Dashboard · offline · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DashboardContentPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.Success(AcademicPreviewFixtures.dashboard), "Institución de ejemplo", {}, modifier = Modifier)
}

@Preview(name = "Dashboard · carga", locale = "es", showBackground = true)
@Composable
private fun DashboardLoadingPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.Loading, "Institución de ejemplo", {})
}

@Preview(name = "Dashboard · sin matrícula", locale = "en", showBackground = true)
@Composable
private fun DashboardEmptyPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.Empty, "Example institution", {})
}

@Preview(name = "Dashboard · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun DashboardConnectionRequiredPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.NetworkUnavailable, "Institución de ejemplo", {})
}

@Preview(name = "Dashboard · error recuperable", locale = "en", showBackground = true)
@Composable
private fun DashboardErrorPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.RequestFailed, "Example institution", {})
}
