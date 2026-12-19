package com.wokant.luminostudy.features.guardian.schedule.presentation

import com.wokant.luminostudy.features.academic.presentation.SubjectVisualBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleEntry
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFormatting
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun GuardianScheduleScreen(state: GuardianScheduleUiState, onBack: () -> Unit, onRetry: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp).testTag("guardianSchedule"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Button(onClick = onBack) { Text(stringResource(R.string.guardian_academic_back)) }
            Text(stringResource(R.string.guardian_schedule_title), style = MaterialTheme.typography.headlineSmall)
        }
        when (state) {
            GuardianScheduleUiState.Hidden, GuardianScheduleUiState.Loading -> item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.guardian_academic_loading), modifier = Modifier.testTag("guardianScheduleLoading"))
                }
            }
            GuardianScheduleUiState.Empty -> item { Text(stringResource(R.string.guardian_schedule_empty), modifier = Modifier.testTag("guardianScheduleEmpty")) }
            GuardianScheduleUiState.ConnectionRequired -> item {
                Text(stringResource(R.string.connection_required_message), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, modifier = Modifier.testTag("guardianScheduleRetry")) { Text(stringResource(R.string.retry_connection)) }
            }
            GuardianScheduleUiState.Error -> item {
                Text(stringResource(R.string.guardian_schedule_error), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, modifier = Modifier.testTag("guardianScheduleRetry")) { Text(stringResource(R.string.retry)) }
            }
            is GuardianScheduleUiState.Content -> items(state.items, key = GuardianScheduleEntry::id) { entry ->
                val locale = StudentDashboardFormatting.localeFor(LocalConfiguration.current.locales[0])
                Card(Modifier.fillMaxWidth().testTag("guardianSchedule-${entry.id}")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubjectVisualBadge(entry.iconKey, entry.colorKey)
                            Text(entry.subjectName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${dayName(entry.dayOfWeek, locale)} · " +
                                "${StudentDashboardFormatting.timeOrDateTime(entry.startsAt, locale)}–" +
                                StudentDashboardFormatting.timeOrDateTime(entry.endsAt, locale)
                        )
                        entry.room?.takeIf(String::isNotBlank)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

@Composable
private fun dayName(day: Int, locale: Locale): String = runCatching {
    DayOfWeek.of(day).getDisplayName(TextStyle.FULL, locale)
}.getOrDefault("")
