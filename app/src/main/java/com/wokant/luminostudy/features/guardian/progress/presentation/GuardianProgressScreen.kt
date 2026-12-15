package com.wokant.luminostudy.features.guardian.progress.presentation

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.progress.domain.*

@Composable
fun GuardianProgressScreen(feature: GuardianProgressFeature, state: GuardianProgressUiState,
    onBack: () -> Unit, onRetry: () -> Unit, onPeriod: (String?) -> Unit = {}) {
    val title = when (feature) {
        GuardianProgressFeature.GRADES -> R.string.guardian_grades_title
        GuardianProgressFeature.ATTENDANCE -> R.string.guardian_attendance_title
        GuardianProgressFeature.PROGRESS -> R.string.guardian_progress_title
    }
    LazyColumn(Modifier.fillMaxSize().padding(24.dp).testTag("guardianProgress"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Button(onClick = onBack) { Text(stringResource(R.string.guardian_academic_back)) }
            Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
        }
        when (state) {
            GuardianProgressUiState.Hidden, GuardianProgressUiState.Loading -> item { CircularProgressIndicator() }
            GuardianProgressUiState.Empty -> item { Text(stringResource(R.string.guardian_academic_empty)) }
            GuardianProgressUiState.ConnectionRequired -> item {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry_connection)) }
            }
            GuardianProgressUiState.Error -> item {
                Text(stringResource(R.string.guardian_progress_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            is GuardianProgressUiState.Content -> when (val data = state.data) {
                is GuardianProgressData.Grades -> {
                    item { PeriodChoices(data.periods, onPeriod) }
                    if (data.items.isEmpty()) item { Text(stringResource(R.string.guardian_academic_empty)) }
                    items(data.summary, key = { it.periodId }) { SummaryRow(it.period, it.weightedAverage) }
                    items(data.items, key = { it.id }) { grade ->
                        SummaryRow(grade.subjectName, grade.score?.let { score -> grade.maxScore?.let { "$score / $it" } ?: score }
                            ?: stringResource(R.string.guardian_grade_unavailable))
                    }
                }
                is GuardianProgressData.Attendance -> {
                    item { PeriodChoices(data.periods, onPeriod) }
                    if (data.items.isEmpty()) item { Text(stringResource(R.string.guardian_academic_empty)) }
                    items(data.summary, key = { it.status }) { SummaryRow(attendanceStatus(it.status), it.count.toString()) }
                    items(data.items, key = { it.id }) {
                        val status = attendanceStatus(it.status)
                        SummaryRow(it.subjectName ?: status, if (it.subjectName == null) it.date else "${it.date} · $status")
                    }
                }
                is GuardianProgressData.Progress -> {
                    items(data.grades, key = { it.periodId }) { SummaryRow(it.period, it.weightedAverage) }
                    items(data.attendance, key = { it.status }) { SummaryRow(attendanceStatus(it.status), it.count.toString()) }
                    item { SummaryRow(stringResource(R.string.guardian_tasks_total), data.tasks.total.toString()) }
                    item { SummaryRow(stringResource(R.string.guardian_tasks_pending), data.tasks.pending.toString()) }
                    item { SummaryRow(stringResource(R.string.guardian_tasks_overdue), data.tasks.overdue.toString()) }
                }
            }
        }
        if (state is GuardianProgressUiState.Content || state == GuardianProgressUiState.Empty) {
            item { Button(onClick = onRetry) { Text(stringResource(R.string.retry)) } }
        }
    }
}

@Composable
private fun PeriodChoices(periods: List<GuardianPeriod>, onPeriod: (String?) -> Unit) {
    if (periods.isEmpty()) return
    Column {
        Button(onClick = { onPeriod(null) }) { Text(stringResource(R.string.guardian_all_periods)) }
        periods.forEach { Button(onClick = { onPeriod(it.id) }) { Text(it.name) } }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Text(value)
        }
    }
}

@Composable
private fun attendanceStatus(status: String): String = stringResource(when (status) {
    "PRESENT" -> R.string.guardian_attendance_present
    "ABSENT" -> R.string.guardian_attendance_absent
    "LATE" -> R.string.guardian_attendance_late
    "JUSTIFIED" -> R.string.guardian_attendance_justified
    else -> R.string.guardian_attendance_unknown
})
