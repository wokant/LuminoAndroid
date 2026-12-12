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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import java.util.Locale

@Composable
fun StudentGradesScreen(
    state: StudentGradesUiState,
    selectionScopeKey: String = "",
    onPeriodSelected: (String?) -> Unit,
    onRetry: (String?) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: (String?) -> Unit = onRetry,
) {
    var selectedPeriod by rememberSaveable(selectionScopeKey) { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(state) { if (state !is StudentGradesUiState.Loading) isRefreshing = false }
    PullToRefreshBox(
        isRefreshing = isRefreshing || state is StudentGradesUiState.Loading,
        onRefresh = { isRefreshing = true; onRefresh(selectedPeriod) },
        modifier = modifier.fillMaxSize().testTag("student-grades-pull-refresh"),
    ) {
        when (state) {
            StudentGradesUiState.Idle, StudentGradesUiState.Loading -> LoadingScreen(R.string.student_grades_loading, Modifier.fillMaxSize())
            is StudentGradesUiState.Success -> GradesContent(state.grades, state.snapshotStatus, selectedPeriod ?: restoredOfflinePeriod(state.grades, state.snapshotStatus), { periodId ->
                selectedPeriod = periodId
                onPeriodSelected(periodId)
            }, Modifier.fillMaxSize())
            is StudentGradesUiState.Empty -> Column(Modifier.fillMaxSize()) {
                OfflineSnapshotStatusLabel(state.snapshotStatus, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                EmptyScreen(
                    title = R.string.nav_grades,
                    message = if (state.grades.hasActiveEnrollment) R.string.student_grades_empty else R.string.student_grades_no_enrollment,
                    modifier = Modifier,
                    showReset = state.grades.periods.isNotEmpty() && !state.snapshotStatus.offline,
                    onReset = { selectedPeriod = null; onPeriodSelected(null) }
                )
            }
            else -> FailureScreen(state.gradesFailureMessage(), R.string.nav_grades, { onRetry(selectedPeriod) }, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun GradesContent(
    grades: StudentGrades,
    snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus,
    selectedPeriod: String?,
    onPeriodSelected: (String?) -> Unit,
    modifier: Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("student-grades-content"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (snapshotStatus.offline || snapshotStatus.stale) {
            item(key = "snapshot-status") { OfflineSnapshotStatusLabel(snapshotStatus) }
        }
        if (grades.periods.isNotEmpty()) {
            item(key = "period-filter") {
                Column {
                    TextButton(onClick = { expanded = true }, modifier = Modifier.testTag("student-grades-period-filter")) {
                        Text(grades.periods.firstOrNull { it.id == selectedPeriod }?.name ?: stringResource(R.string.student_academic_all_periods))
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        if (!snapshotStatus.offline) DropdownMenuItem(
                            text = { Text(stringResource(R.string.student_academic_all_periods)) },
                            onClick = { expanded = false; onPeriodSelected(null) }
                        )
                        grades.periods.forEach { period ->
                            DropdownMenuItem(
                                text = { Text(period.name) },
                                onClick = { expanded = false; onPeriodSelected(period.id) }
                            )
                        }
                    }
                }
            }
        }
        grades.academicYearName?.let { year -> item(key = "academic-year") { Text(year, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        items(grades.items, key = StudentGradeItem::id) { grade -> GradeCard(grade, offline = snapshotStatus.offline || snapshotStatus.stale) }
    }
}

private fun restoredOfflinePeriod(
    grades: StudentGrades,
    status: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus,
): String? = if (status.offline && grades.periods.size == 1) grades.periods.single().id else null

@Composable
private fun StudentGradesUiState.gradesFailureMessage(): Int = when (this) {
    StudentGradesUiState.Unauthorized -> R.string.dashboard_error_unauthorized
    StudentGradesUiState.Forbidden -> R.string.dashboard_error_forbidden
    StudentGradesUiState.InvalidResponse -> R.string.dashboard_error_invalid_response
    StudentGradesUiState.NetworkUnavailable -> R.string.dashboard_error_network
    else -> R.string.student_grades_error
}

@Composable
private fun GradeCard(grade: StudentGradeItem, offline: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (offline && grade.assessmentName.isBlank()) stringResource(R.string.student_grade_offline_assessment)
                else grade.assessmentName,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                grade.score?.let { score -> grade.maxScore?.let { max -> stringResource(R.string.dashboard_grade_score_of, score, max) } ?: score }
                    ?: stringResource(R.string.student_grade_not_published),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (offline) {
                Text(grade.subjectName, style = MaterialTheme.typography.bodyMedium)
                Text(grade.periodName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(R.string.student_grade_course_subject, grade.classroomName, grade.subjectName), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.student_grade_period_teacher, grade.periodName, grade.teacherName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(R.string.student_grade_created_at, StudentDashboardFormatting.dateOrDateTime(grade.createdAt, Locale.getDefault())),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            grade.comment?.takeIf { !offline && it.isNotBlank() }?.let { comment ->
                Text(stringResource(R.string.student_grade_comment_label), style = MaterialTheme.typography.labelLarge)
                Text(comment, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Preview(name = "Calificaciones · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Calificaciones · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GradesOfflinePreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.Success(AcademicPreviewFixtures.grades, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · carga", locale = "en", showBackground = true)
@Composable
private fun GradesLoadingPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.Loading, onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · vacío", locale = "es", showBackground = true)
@Composable
private fun GradesEmptyPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.Empty(AcademicPreviewFixtures.grades, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · error de red", locale = "en", showBackground = true)
@Composable
private fun GradesErrorPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.RequestFailed, onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun GradesConnectionRequiredPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.NetworkUnavailable, onPeriodSelected = {}, onRetry = {})
}
