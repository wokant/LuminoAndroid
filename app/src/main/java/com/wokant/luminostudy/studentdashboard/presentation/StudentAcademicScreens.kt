package com.wokant.luminostudy.studentdashboard.presentation
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.preview.AcademicPreviewFixtures
import com.wokant.luminostudy.preview.PreviewFrame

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
import com.wokant.luminostudy.studentdashboard.domain.StudentAttendance
import com.wokant.luminostudy.studentdashboard.domain.StudentGradeItem
import com.wokant.luminostudy.studentdashboard.domain.StudentGrades
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal fun formatAttendanceCivilDate(value: String, locale: Locale): String {
    val civilDate = runCatching { LocalDate.parse(value.take(10)) }.getOrNull() ?: return value
    return civilDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
}

@Composable
fun StudentAttendanceScreen(
    state: StudentAttendanceUiState,
    selectionScopeKey: String = "",
    onPeriodSelected: (String?) -> Unit,
    onRetry: (String?) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: (String?) -> Unit = onRetry,
) {
    var selectedPeriod by rememberSaveable(selectionScopeKey) { mutableStateOf<String?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(state) { if (state !is StudentAttendanceUiState.Loading) isRefreshing = false }
    PullToRefreshBox(
        isRefreshing = isRefreshing || state is StudentAttendanceUiState.Loading,
        onRefresh = { isRefreshing = true; onRefresh(selectedPeriod) },
        modifier = modifier.fillMaxSize().testTag("student-attendance-pull-refresh"),
    ) {
        when (state) {
            StudentAttendanceUiState.Idle -> LoadingScreen(R.string.student_attendance_loading, Modifier.fillMaxSize())
            is StudentAttendanceUiState.Loading -> state.previousAttendance?.let { attendance ->
                val effectivePeriod = selectedPeriod ?: if (state.snapshotStatus.offline) attendance.periods.singleOrNull()?.id else null
                AttendanceContent(attendance, state.snapshotStatus, effectivePeriod, { periodId ->
                    selectedPeriod = periodId
                    onPeriodSelected(periodId)
                }, Modifier.fillMaxSize(), isRefreshing = true)
            } ?: LoadingScreen(R.string.student_attendance_loading, Modifier.fillMaxSize())
            is StudentAttendanceUiState.Success -> {
                val effectivePeriod = selectedPeriod ?: if (state.snapshotStatus.offline) state.attendance.periods.singleOrNull()?.id else null
                AttendanceContent(state.attendance, state.snapshotStatus, effectivePeriod, { periodId ->
                    selectedPeriod = periodId
                    onPeriodSelected(periodId)
                }, Modifier.fillMaxSize())
            }
            is StudentAttendanceUiState.Empty -> AttendanceEmptyContent(
                attendance = state.attendance,
                snapshotStatus = state.snapshotStatus,
                selectedPeriod = selectedPeriod ?: if (state.snapshotStatus.offline) state.attendance.periods.singleOrNull()?.id else null,
                onPeriodSelected = { periodId ->
                    selectedPeriod = periodId
                    onPeriodSelected(periodId)
                },
                modifier = Modifier.fillMaxSize()
            )
            else -> FailureScreen(state.attendanceFailureMessage(), R.string.nav_attendance, { onRetry(selectedPeriod) }, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun AttendanceContent(
    attendance: StudentAttendance,
    snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus,
    selectedPeriod: String?,
    onPeriodSelected: (String?) -> Unit,
    modifier: Modifier,
    isRefreshing: Boolean = false
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("student-attendance-content"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (snapshotStatus.offline || snapshotStatus.stale) {
            item(key = "snapshot-status") { OfflineSnapshotStatusLabel(snapshotStatus) }
        }
        if (attendance.periods.isNotEmpty()) {
            item(key = "period-filter") {
                AttendancePeriodFilter(attendance, selectedPeriod, onPeriodSelected, includeAll = !snapshotStatus.offline)
            }
        }
        if (isRefreshing) {
            item(key = "attendance-refreshing") {
                Row(Modifier.testTag("student-attendance-refreshing"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.student_attendance_loading), style = MaterialTheme.typography.bodyMedium)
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
                Column(Modifier.fillMaxWidth().padding(16.dp).testTag("student-attendance-record"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.student_attendance_date_status, formatAttendanceCivilDate(item.attendanceDate, Locale.getDefault()), item.status.attendanceLabel()),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(item.subjectName, style = MaterialTheme.typography.bodyLarge)
                    if (!snapshotStatus.offline && !snapshotStatus.stale) {
                        Text(stringResource(R.string.student_attendance_teacher, item.teacherName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        item.note?.takeIf(String::isNotBlank)?.let { Text(stringResource(R.string.student_attendance_note, it), style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttendanceEmptyContent(
    attendance: StudentAttendance,
    snapshotStatus: com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus,
    selectedPeriod: String?,
    onPeriodSelected: (String?) -> Unit,
    modifier: Modifier
) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OfflineSnapshotStatusLabel(snapshotStatus)
        if (attendance.periods.isNotEmpty()) AttendancePeriodFilter(
            attendance, selectedPeriod, onPeriodSelected, includeAll = !snapshotStatus.offline,
        )
        EmptyScreen(
            title = R.string.nav_attendance,
            message = if (attendance.hasActiveEnrollment) R.string.student_attendance_empty else R.string.student_attendance_no_enrollment,
            modifier = Modifier.weight(1f),
            showReset = !snapshotStatus.offline && attendance.periods.isNotEmpty() && selectedPeriod != null,
            onReset = { onPeriodSelected(null) }
        )
    }
}

@Composable
private fun AttendancePeriodFilter(
    attendance: StudentAttendance,
    selectedPeriod: String?,
    onPeriodSelected: (String?) -> Unit,
    includeAll: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        TextButton(
            onClick = { if (includeAll || attendance.periods.size > 1) expanded = true },
            enabled = includeAll || attendance.periods.size > 1,
            modifier = Modifier.testTag("student-attendance-period-filter"),
        ) {
            Text(attendance.periods.firstOrNull { it.id == selectedPeriod }?.name ?: stringResource(R.string.student_academic_all_periods))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (includeAll) DropdownMenuItem(
                text = { Text(stringResource(R.string.student_academic_all_periods)) },
                onClick = { expanded = false; onPeriodSelected(null) },
            )
            attendance.periods.forEach { period ->
                DropdownMenuItem(
                    text = { Text(period.name) },
                    onClick = { expanded = false; onPeriodSelected(period.id) }
                )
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
internal fun LoadingScreen(message: Int, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun EmptyScreen(title: Int, message: Int, modifier: Modifier, showReset: Boolean, onReset: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (showReset) TextButton(onClick = onReset) { Text(stringResource(R.string.student_academic_all_periods)) }
    }
}

@Composable
internal fun FailureScreen(message: Int, title: Int, onRetry: () -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("student-academic-retry")) {
            Text(stringResource(R.string.retry))
        }
    }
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

@Preview(name = "Asistencia · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Asistencia · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun AttendanceOfflinePreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.Success(AcademicPreviewFixtures.attendance, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · carga", locale = "en", showBackground = true)
@Composable
private fun AttendanceLoadingPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.Loading(), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · vacío", locale = "es", showBackground = true)
@Composable
private fun AttendanceEmptyPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.Empty(AcademicPreviewFixtures.attendance, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · error de red", locale = "en", showBackground = true)
@Composable
private fun AttendanceErrorPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.RequestFailed, onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun AttendanceConnectionRequiredPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.NetworkUnavailable, onPeriodSelected = {}, onRetry = {})
}
