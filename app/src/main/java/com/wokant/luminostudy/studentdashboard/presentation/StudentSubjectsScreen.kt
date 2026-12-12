package com.wokant.luminostudy.studentdashboard.presentation
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.preview.AcademicPreviewFixtures
import com.wokant.luminostudy.preview.PreviewFrame

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.presentation.ConnectionRequiredScreen
import com.wokant.luminostudy.studentdashboard.domain.DashboardSubject
import com.wokant.luminostudy.studentdashboard.domain.StudentSubjectDetail
import java.util.Locale

@Composable
fun StudentSubjectsScreen(
    subjectsState: StudentSubjectsUiState,
    detailState: StudentSubjectDetailUiState,
    onOpenSubject: (String) -> Unit,
    onBack: () -> Unit,
    onRetrySubjects: () -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = onRetrySubjects,
) {
    var selectedAssignmentId by rememberSaveable { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(subjectsState) { if (subjectsState !is StudentSubjectsUiState.Loading) isRefreshing = false }
    DisposableEffect(Unit) { onDispose { onBack() } }
    PullToRefreshBox(
        isRefreshing = isRefreshing || (detailState == StudentSubjectDetailUiState.Idle && subjectsState is StudentSubjectsUiState.Loading),
        onRefresh = { isRefreshing = true; onRefresh() },
        modifier = modifier.fillMaxSize().testTag("student-subjects-pull-refresh"),
    ) {
        when (detailState) {
            StudentSubjectDetailUiState.Idle -> SubjectList(
                state = subjectsState,
                onOpen = { id -> selectedAssignmentId = id; onOpenSubject(id) },
                onRetry = onRetrySubjects,
                modifier = Modifier.fillMaxSize()
            )
            StudentSubjectDetailUiState.Loading -> Column(Modifier.fillMaxSize()) {
                OutlinedButton(onClick = { selectedAssignmentId = null; onBack() }, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text(stringResource(R.string.subject_back)) }
                SubjectLoading(Modifier.fillMaxSize())
            }
            is StudentSubjectDetailUiState.Success -> SubjectDetail(detailState.subject, { selectedAssignmentId = null; onBack() }, Modifier.fillMaxSize())
            else -> SubjectFailure(detailState, { selectedAssignmentId = null; onBack() }, { selectedAssignmentId?.let(onRetry) }, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun SubjectList(
    state: StudentSubjectsUiState,
    onOpen: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier
) {
    when (state) {
        StudentSubjectsUiState.Idle, StudentSubjectsUiState.Loading -> SubjectLoading(modifier)
        StudentSubjectsUiState.Empty -> SubjectMessage(R.string.dashboard_no_subjects, modifier)
        is StudentSubjectsUiState.Success -> {
            if (state.subjects.isEmpty()) SubjectMessage(R.string.dashboard_no_subjects, modifier)
            else LazyColumn(
                modifier = modifier.fillMaxSize().testTag("student-subjects-list"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.snapshotStatus.offline || state.snapshotStatus.stale) {
                    item { OfflineSnapshotStatusLabel(state.snapshotStatus, Modifier.padding(horizontal = 8.dp)) }
                }
                items(state.subjects, key = DashboardSubject::assignmentId) { subject ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(subject.assignmentId) }.testTag("student-subject-${subject.assignmentId}"),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(subject.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                            if (subject.classroom.isNotEmpty() || subject.teacherName.isNotEmpty()) {
                                val classTeacher = if (subject.teacherName.isEmpty()) subject.classroom
                                else stringResource(R.string.dashboard_class_teacher, subject.classroom, subject.teacherName)
                                Text(classTeacher, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(stringResource(R.string.subject_view_details), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        StudentSubjectsUiState.Unauthorized -> SubjectListFailure(R.string.dashboard_error_unauthorized, onRetry, modifier)
        StudentSubjectsUiState.Forbidden -> SubjectListFailure(R.string.subject_access_denied, onRetry, modifier)
        StudentSubjectsUiState.InvalidResponse -> SubjectListFailure(R.string.dashboard_error_invalid_response, onRetry, modifier)
        StudentSubjectsUiState.NetworkUnavailable -> ConnectionRequiredScreen(onRetry, modifier)
        StudentSubjectsUiState.RequestFailed -> SubjectListFailure(R.string.dashboard_error_request, onRetry, modifier)
    }
}

@Composable
private fun SubjectDetail(subject: StudentSubjectDetail, onBack: () -> Unit, modifier: Modifier) {
    val locale = StudentDashboardFormatting.localeFor(LocalConfiguration.current.locales[0] ?: Locale.getDefault())
    LazyColumn(modifier = modifier.fillMaxSize().testTag("student-subject-detail"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("student-subject-back")) {
                Text(stringResource(R.string.subject_back))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(subject.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                subject.code?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(stringResource(R.string.subject_teacher, subject.teacherName), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.subject_class, subject.gradeLevel?.let { "${subject.classroomName} · $it" } ?: subject.classroomName), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.subject_academic_year, subject.academicYearName), style = MaterialTheme.typography.bodyMedium)
            }
        }
        item {
            SubjectSection(title = stringResource(R.string.nav_schedule)) {
                if (subject.schedule.isEmpty()) Text(stringResource(R.string.subject_no_schedule), style = MaterialTheme.typography.bodyMedium)
                else subject.schedule.forEach { entry ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(StudentDashboardFormatting.dayName(entry.dayOfWeek, locale) ?: stringResource(R.string.dashboard_day_unavailable))
                        Text("${StudentDashboardFormatting.timeOrDateTime(entry.startsAt, locale)} – ${StudentDashboardFormatting.timeOrDateTime(entry.endsAt, locale)}")
                    }
                    entry.room?.takeIf(String::isNotBlank)?.let { Text(stringResource(R.string.dashboard_room, it), style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        item {
            SubjectSection(title = stringResource(R.string.subject_published_tasks)) {
                if (subject.publishedTasks.isEmpty()) Text(stringResource(R.string.subject_no_tasks), style = MaterialTheme.typography.bodyMedium)
                else subject.publishedTasks.forEach { task ->
                    Text(task.title, style = MaterialTheme.typography.bodyLarge)
                    task.dueAt?.let {
                        Text(
                            stringResource(R.string.dashboard_due_date, StudentDashboardFormatting.dateOrDateTime(it, locale)),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectSection(title: String, content: @Composable () -> Unit) {
    Card(shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun SubjectLoading(modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp).testTag("student-subject-loading"), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(stringResource(R.string.dashboard_loading), modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun SubjectMessage(message: Int, modifier: Modifier) {
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SubjectListFailure(message: Int, onRetry: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(20.dp).testTag("student-subjects-error"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().testTag("student-subjects-retry")) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Composable
private fun SubjectFailure(state: StudentSubjectDetailUiState, onBack: () -> Unit, onRetry: () -> Unit, modifier: Modifier) {
    val message = when (state) {
        StudentSubjectDetailUiState.Unauthorized -> R.string.dashboard_error_unauthorized
        StudentSubjectDetailUiState.Forbidden -> R.string.subject_access_denied
        StudentSubjectDetailUiState.InvalidResponse -> R.string.dashboard_error_invalid_response
        StudentSubjectDetailUiState.NetworkUnavailable -> R.string.dashboard_error_network
        else -> R.string.dashboard_error_request
    }
    Column(modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().testTag("student-subject-retry")) { Text(stringResource(R.string.retry)) }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.subject_back)) }
    }
}

@Preview(name = "Materias · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Materias · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SubjectsOfflinePreview() = PreviewFrame {
    StudentSubjectsScreen(
        StudentSubjectsUiState.Success(AcademicPreviewFixtures.dashboard.subjects, AcademicPreviewFixtures.snapshotStatus),
        StudentSubjectDetailUiState.Idle, {}, {}, {}, {},
    )
}

@Preview(name = "Materias · carga", locale = "en", showBackground = true)
@Composable
private fun SubjectsLoadingPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.Loading, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materias · vacío", locale = "es", showBackground = true)
@Composable
private fun SubjectsEmptyPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.Empty, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materias · conexión requerida", locale = "en", showBackground = true)
@Composable
private fun SubjectsConnectionRequiredPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.NetworkUnavailable, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materias · error recuperable", locale = "en", showBackground = true)
@Composable
private fun SubjectsErrorPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.RequestFailed, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materia · detalle", locale = "es", showBackground = true)
@Composable
private fun SubjectDetailPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.Success(emptyList()), StudentSubjectDetailUiState.Success(AcademicPreviewFixtures.subjectDetail), {}, {}, {}, {})
}
