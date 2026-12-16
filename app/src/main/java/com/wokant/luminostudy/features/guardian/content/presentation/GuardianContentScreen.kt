package com.wokant.luminostudy.features.guardian.content.presentation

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFormatting
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.content.domain.*

@Composable
fun GuardianContentScreen(feature: GuardianContentFeature, state: GuardianContentUiState, onBack: () -> Unit, onRetry: () -> Unit) {
    val title = when (feature) {
        GuardianContentFeature.TASKS -> R.string.guardian_content_tasks
        GuardianContentFeature.NEWS -> R.string.guardian_content_news
        GuardianContentFeature.EVENTS -> R.string.guardian_content_events
    }
    LazyColumn(Modifier.fillMaxSize().padding(24.dp).testTag("guardianContent-${feature.name}"),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Button(onClick = onBack) { Text(stringResource(R.string.guardian_academic_back)) }
            Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
        }
        when (state) {
            GuardianContentUiState.Hidden, GuardianContentUiState.Loading -> item { CircularProgressIndicator() }
            GuardianContentUiState.Empty -> item { Text(stringResource(R.string.guardian_content_empty)) }
            GuardianContentUiState.ConnectionRequired -> item {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry_connection)) }
            }
            GuardianContentUiState.Error -> item {
                Text(stringResource(R.string.guardian_progress_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            is GuardianContentUiState.Content -> when (val data = state.data) {
                is GuardianContentData.Tasks -> items(data.items, key = { it.id }) { task ->
                    GuardianTaskStatusCard(task)
                }
                is GuardianContentData.News -> items(data.items, key = { it.id }) { news ->
                    ContentCard(news.title) {
                        Text(news.content)
                        news.publishedAt?.let { Text(contentDate(it), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                is GuardianContentData.Events -> items(data.items, key = { it.id }) { event ->
                    ContentCard(event.title) {
                        event.description?.let { Text(it) }
                        Text("${contentDate(event.startsAt)} – ${contentDate(event.endsAt)}")
                        event.location?.let { Text(it) }
                    }
                }
            }
        }
        if (state is GuardianContentUiState.Content || state == GuardianContentUiState.Empty) {
            item { Button(onClick = onRetry) { Text(stringResource(R.string.retry)) } }
        }
    }
}

@Composable
private fun GuardianTaskStatusCard(task: GuardianTask) {
    ContentCard(task.title) {
        Text(task.subjectName)
        Text(stringResource(taskStatus(task.studentStatus)), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (task.dueAt != null) {
            Text(stringResource(R.string.guardian_task_due))
            Text(contentDate(task.dueAt), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.guardian_task_no_due), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ContentCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

private fun taskStatus(status: String) = when (status) {
    "PENDING" -> R.string.guardian_task_pending
    "OVERDUE" -> R.string.guardian_task_overdue
    "SUBMITTED" -> R.string.guardian_task_submitted
    "GRADED" -> R.string.guardian_task_graded
    else -> R.string.guardian_attendance_unknown
}

@Composable
private fun contentDate(value: String): String =
    StudentDashboardFormatting.dateOrDateTime(value, StudentDashboardFormatting.localeFor(LocalConfiguration.current.locales[0]))
