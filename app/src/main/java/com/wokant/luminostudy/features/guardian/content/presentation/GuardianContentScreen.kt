package com.wokant.luminostudy.features.guardian.content.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import com.wokant.luminostudy.features.student.shared.presentation.StudentDashboardFormatting
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.content.domain.*
import kotlinx.coroutines.CancellationException

@Composable
fun GuardianContentRoute(
    model: GuardianContentViewModel,
    userId: String,
    schoolId: String,
    studentId: String,
    academicYearId: String,
    onBack: () -> Unit,
) {
    val snapshot by model.state.collectAsState()
    val scopedState = model.stateFor(userId, schoolId, studentId, academicYearId)
    val visibleState = if (scopedState == snapshot) scopedState else GuardianContentUiState.Hidden
    GuardianContentScreen(
        model.feature, visibleState, onBack,
        onRetry = { model.load(userId, schoolId, studentId, academicYearId) },
        scopeKey = "$userId|$schoolId|$studentId|$academicYearId",
        loadTaskResult = { taskId -> model.taskResult(userId, schoolId, studentId, academicYearId, taskId) },
    )
}

@Composable
fun GuardianContentScreen(
    feature: GuardianContentFeature,
    state: GuardianContentUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    scopeKey: String = "",
    loadTaskResult: (suspend (String) -> GuardianTaskResult)? = null,
) {
    var selectedTask by remember(scopeKey) { mutableStateOf<String?>(null) }
    val taskId = selectedTask
    if (taskId != null && loadTaskResult != null) {
        GuardianTaskResultScreen(scopeKey, taskId, loadTaskResult) { selectedTask = null }
        return
    }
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
                    GuardianTaskStatusCard(task, if (loadTaskResult == null) null else { { selectedTask = task.id } })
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
private fun GuardianTaskStatusCard(task: GuardianTask, onOpen: (() -> Unit)?) {
    ContentCard(task.title, if (onOpen == null) Modifier else Modifier.clickable(onClick = onOpen)) {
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
private fun ContentCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

private sealed interface TaskResultState {
    data object Loading : TaskResultState
    data object Error : TaskResultState
    data class Content(val result: GuardianTaskResult) : TaskResultState
}

@Composable
internal fun GuardianTaskResultScreen(
    scopeKey: String,
    taskId: String,
    load: suspend (String) -> GuardianTaskResult,
    onBack: () -> Unit,
) {
    var retry by remember(scopeKey, taskId) { mutableStateOf(0) }
    val state by produceState<TaskResultState>(TaskResultState.Loading, scopeKey, taskId, retry) {
        value = TaskResultState.Loading
        try {
            value = TaskResultState.Content(load(taskId))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            value = TaskResultState.Error
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Button(onClick = onBack) { Text(stringResource(R.string.guardian_academic_back)) }
        Text(stringResource(R.string.guardian_result_title), style = MaterialTheme.typography.headlineSmall)
        when (val current = state) {
            TaskResultState.Loading -> CircularProgressIndicator()
            TaskResultState.Error -> {
                Text(stringResource(R.string.student_result_error))
                Button(onClick = { retry++ }) { Text(stringResource(R.string.retry)) }
            }
            is TaskResultState.Content -> {
                val result = current.result
                Text(result.title, style = MaterialTheme.typography.titleMedium)
                Text(result.subjectName)
                val grade = result.grade
                if (grade == null) {
                    Text(stringResource(R.string.guardian_grade_unavailable))
                } else {
                    Text(stringResource(R.string.student_result_grade))
                    Text("${grade.score} / ${result.maxScore}")
                    Text(stringResource(R.string.student_result_feedback))
                    Text(grade.feedback?.takeIf(String::isNotBlank) ?: stringResource(R.string.student_result_no_feedback))
                }
            }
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
