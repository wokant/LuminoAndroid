package com.wokant.luminostudy.studentdashboard.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import java.util.Locale

@Composable
fun StudentGradesScreen(
    state: StudentGradesUiState,
    selectionScopeKey: String = "",
    onPeriodSelected: (String?) -> Unit,
    onRetry: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedPeriod by rememberSaveable(selectionScopeKey) { mutableStateOf<String?>(null) }
    when (state) {
        StudentGradesUiState.Idle, StudentGradesUiState.Loading -> LoadingScreen(R.string.student_grades_loading, modifier)
        is StudentGradesUiState.Success -> GradesContent(state.grades, selectedPeriod, { periodId ->
            selectedPeriod = periodId
            onPeriodSelected(periodId)
        }, modifier)
        is StudentGradesUiState.Empty -> EmptyScreen(
            title = R.string.nav_grades,
            message = if (state.grades.hasActiveEnrollment) R.string.student_grades_empty else R.string.student_grades_no_enrollment,
            modifier = modifier,
            showReset = state.grades.periods.isNotEmpty(),
            onReset = { selectedPeriod = null; onPeriodSelected(null) }
        )
        else -> FailureScreen(state.gradesFailureMessage(), R.string.nav_grades, { onRetry(selectedPeriod) }, modifier)
    }
}

@Composable
private fun GradesContent(grades: StudentGrades, selectedPeriod: String?, onPeriodSelected: (String?) -> Unit, modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("student-grades-content"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (grades.periods.isNotEmpty()) {
            item(key = "period-filter") {
                Column {
                    TextButton(onClick = { expanded = true }, modifier = Modifier.testTag("student-grades-period-filter")) {
                        Text(grades.periods.firstOrNull { it.id == selectedPeriod }?.name ?: stringResource(R.string.student_academic_all_periods))
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(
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
        items(grades.items, key = StudentGradeItem::id) { grade -> GradeCard(grade) }
    }
}

@Composable
private fun GradeCard(grade: StudentGradeItem) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(grade.assessmentName, style = MaterialTheme.typography.titleMedium)
            Text(
                grade.score?.let { score -> grade.maxScore?.let { max -> stringResource(R.string.dashboard_grade_score_of, score, max) } ?: score }
                    ?: stringResource(R.string.student_grade_not_published),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(stringResource(R.string.student_grade_course_subject, grade.classroomName, grade.subjectName), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.student_grade_period_teacher, grade.periodName, grade.teacherName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(R.string.student_grade_created_at, StudentDashboardFormatting.dateOrDateTime(grade.createdAt, Locale.getDefault())),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            grade.comment?.takeIf(String::isNotBlank)?.let { comment ->
                Text(stringResource(R.string.student_grade_comment_label), style = MaterialTheme.typography.labelLarge)
                Text(comment, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun StudentAttendanceScreen(
    state: StudentAttendanceUiState,
    onPeriodSelected: (String?) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        StudentAttendanceUiState.Idle, StudentAttendanceUiState.Loading -> LoadingScreen(R.string.student_attendance_loading, modifier)
        is StudentAttendanceUiState.Success -> AttendanceContent(state.attendance, onPeriodSelected, modifier)
        is StudentAttendanceUiState.Empty -> EmptyScreen(
            title = R.string.nav_attendance,
            message = if (state.attendance.hasActiveEnrollment) R.string.student_attendance_empty else R.string.student_attendance_no_enrollment,
            modifier = modifier,
            showReset = state.attendance.periods.isNotEmpty(),
            onReset = { onPeriodSelected(null) }
        )
        else -> FailureScreen(state.attendanceFailureMessage(), R.string.nav_attendance, onRetry, modifier)
    }
}

@Composable
private fun AttendanceContent(attendance: StudentAttendance, onPeriodSelected: (String?) -> Unit, modifier: Modifier) {
    var expanded by remember { mutableStateOf(false) }
    var selectedPeriod by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("student-attendance-content"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (attendance.periods.isNotEmpty()) {
            item(key = "period-filter") {
                Column {
                    TextButton(onClick = { expanded = true }, modifier = Modifier.testTag("student-attendance-period-filter")) {
                        Text(attendance.periods.firstOrNull { it.id == selectedPeriod }?.name ?: stringResource(R.string.student_academic_all_periods))
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.student_academic_all_periods)) },
                            onClick = { selectedPeriod = null; expanded = false; onPeriodSelected(null) }
                        )
                        attendance.periods.forEach { period ->
                            DropdownMenuItem(
                                text = { Text(period.name) },
                                onClick = { selectedPeriod = period.id; expanded = false; onPeriodSelected(period.id) }
                            )
                        }
                    }
                }
            }
        }
        attendance.academicYearName?.let { year -> item(key = "academic-year") { Text(year, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        item(key = "attendance-summary") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryCard(stringResource(R.string.student_attendance_total, attendance.summary.total.toInt()), Modifier.weight(1f))
                SummaryCard(stringResource(R.string.student_attendance_present, attendance.summary.present.toInt()), Modifier.weight(1f))
                SummaryCard(stringResource(R.string.student_attendance_absent, attendance.summary.absent.toInt()), Modifier.weight(1f))
            }
        }
        items(attendance.items, key = { it.id }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.student_attendance_date_status, StudentDashboardFormatting.dateOrDateTime(item.attendanceDate, Locale.getDefault()), item.status.attendanceLabel()),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(item.subjectName, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.student_attendance_teacher, item.teacherName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    item.note?.takeIf(String::isNotBlank)?.let { Text(stringResource(R.string.student_attendance_note, it), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(text: String, modifier: Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Text(text, Modifier.padding(10.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun LoadingScreen(message: Int, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EmptyScreen(title: Int, message: Int, modifier: Modifier, showReset: Boolean, onReset: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (showReset) TextButton(onClick = onReset) { Text(stringResource(R.string.student_academic_all_periods)) }
    }
}

@Composable
private fun FailureScreen(message: Int, title: Int, onRetry: () -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("student-academic-retry")) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Composable
private fun StudentGradesUiState.gradesFailureMessage(): Int = when (this) {
    StudentGradesUiState.Unauthorized -> R.string.dashboard_error_unauthorized
    StudentGradesUiState.Forbidden -> R.string.dashboard_error_forbidden
    StudentGradesUiState.InvalidResponse -> R.string.dashboard_error_invalid_response
    StudentGradesUiState.NetworkUnavailable -> R.string.dashboard_error_network
    else -> R.string.student_grades_error
}

@Composable
private fun StudentAttendanceUiState.attendanceFailureMessage(): Int = when (this) {
    StudentAttendanceUiState.Unauthorized -> R.string.dashboard_error_unauthorized
    StudentAttendanceUiState.Forbidden -> R.string.dashboard_error_forbidden
    StudentAttendanceUiState.InvalidResponse -> R.string.dashboard_error_invalid_response
    StudentAttendanceUiState.NetworkUnavailable -> R.string.dashboard_error_network
    else -> R.string.student_attendance_error
}

@Composable
private fun String.attendanceLabel(): String = when (this) {
    "PRESENT" -> stringResource(R.string.student_attendance_status_present)
    "ABSENT" -> stringResource(R.string.student_attendance_status_absent)
    "LATE" -> stringResource(R.string.student_attendance_status_late)
    "JUSTIFIED" -> stringResource(R.string.student_attendance_status_justified)
    else -> stringResource(R.string.student_attendance_status_unavailable)
}
