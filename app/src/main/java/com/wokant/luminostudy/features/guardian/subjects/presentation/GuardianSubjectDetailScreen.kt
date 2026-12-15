package com.wokant.luminostudy.features.guardian.subjects.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetail
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFormatting
import java.time.DayOfWeek
import java.time.format.TextStyle

@Composable
fun GuardianSubjectDetailScreen(
    state: GuardianSubjectDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp).testTag("guardianSubjectDetail"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Button(onClick = onBack, modifier = Modifier.testTag("guardianSubjectDetailBack")) {
                Text(stringResource(R.string.guardian_academic_back))
            }
            Text(stringResource(R.string.guardian_subject_detail_title), style = MaterialTheme.typography.headlineSmall)
        }
        when (state) {
            GuardianSubjectDetailUiState.Hidden, GuardianSubjectDetailUiState.Loading -> item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.guardian_academic_loading), modifier = Modifier.testTag("guardianSubjectDetailLoading"))
                }
            }
            is GuardianSubjectDetailUiState.Content -> subjectContent(state.detail)
            is GuardianSubjectDetailUiState.EmptySchedule -> {
                subjectContent(state.detail)
                item { Text(stringResource(R.string.guardian_subject_detail_empty_schedule), modifier = Modifier.testTag("guardianSubjectDetailEmptySchedule")) }
            }
            GuardianSubjectDetailUiState.ConnectionRequired -> item {
                Text(stringResource(R.string.connection_required_message), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, modifier = Modifier.testTag("guardianSubjectDetailRetryConnection")) {
                    Text(stringResource(R.string.retry_connection))
                }
            }
            GuardianSubjectDetailUiState.Error -> item {
                Text(stringResource(R.string.guardian_subject_detail_error), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, modifier = Modifier.testTag("guardianSubjectDetailRetry")) {
                    Text(stringResource(R.string.retry))
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.subjectContent(detail: GuardianSubjectDetail) {
    item {
        Card(Modifier.fillMaxWidth().testTag("guardianSubjectDetailContent")) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(detail.name, style = MaterialTheme.typography.titleLarge)
                detail.code?.takeIf(String::isNotBlank)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
    itemsIndexed(detail.schedule) { index, entry ->
        val locale = StudentDashboardFormatting.localeFor(LocalConfiguration.current.locales[0])
        val day = runCatching { DayOfWeek.of(entry.dayOfWeek).getDisplayName(TextStyle.FULL, locale) }.getOrDefault("")
        Card(Modifier.fillMaxWidth().testTag("guardianSubjectDetailSchedule-$index")) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("$day · ${StudentDashboardFormatting.timeOrDateTime(entry.startsAt, locale)}–${StudentDashboardFormatting.timeOrDateTime(entry.endsAt, locale)}")
                entry.room?.takeIf(String::isNotBlank)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
