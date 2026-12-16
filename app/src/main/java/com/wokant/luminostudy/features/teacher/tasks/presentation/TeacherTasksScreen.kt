package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTask

@Composable
fun TeacherTasksRoute(model: TeacherTasksViewModel, scope: TeacherTasksScope, onBack: () -> Unit) {
    var submissions by remember(scope) { mutableStateOf(false) }
    var authoring by remember(scope) { mutableStateOf(false) }
    var editingTask by remember(scope) { mutableStateOf<TeacherTask?>(null) }
    var taskId by remember(scope) { mutableStateOf<String?>(null) }
    val observed by model.state.collectAsState()
    LaunchedEffect(scope, taskId) { model.load(scope, taskId) }
    if (submissions && taskId != null) {
        TeacherTaskSubmissionsRoute(model.submissions, scope, taskId!!, onBack = { submissions = false },
            task = (model.stateFor(scope, observed) as? TeacherTasksState.Detail)?.task, grading = model.grading)
        return
    }
    if (authoring) {
        TeacherTaskAuthoringScreen(model.authoring, scope, editingTask) {
            authoring = false
            editingTask = null
            model.load(scope, taskId)
        }
        return
    }
    BackHandler { if (taskId != null) taskId = null else onBack() }
    TeacherTasksScreen(model.stateFor(scope, observed), taskId, onSelect = { taskId = it },
        onBack = { if (taskId != null) taskId = null else onBack() },
        onRetry = { model.load(scope, taskId) },
        onAuthor = { task -> editingTask = task; authoring = true },
        onSubmissions = { submissions = true })
}

@Composable
fun TeacherTasksScreen(state: TeacherTasksState, taskId: String?, onSelect: (String) -> Unit, onBack: () -> Unit, onRetry: () -> Unit, onAuthor: (TeacherTask?) -> Unit = {}, onSubmissions: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(if (taskId == null) R.string.teacher_tasks_title else R.string.teacher_task_detail),
            style = MaterialTheme.typography.headlineSmall)
        if (taskId == null) Button(onClick = { onAuthor(null) }) { Text(stringResource(R.string.teacher_task_create)) }
        when (state) {
            TeacherTasksState.Loading -> CircularProgressIndicator()
            TeacherTasksState.ConnectionRequired -> { Text(stringResource(R.string.connection_required_message)); Button(onClick = onRetry) { Text(stringResource(R.string.retry)) } }
            TeacherTasksState.Error -> { Text(stringResource(R.string.teacher_tasks_error)); Button(onClick = onRetry) { Text(stringResource(R.string.retry)) } }
            is TeacherTasksState.ListContent -> if (state.tasks.isEmpty()) Text(stringResource(R.string.teacher_tasks_empty)) else
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.tasks, key = { it.id }) { task ->
                        Card(onClick = { onSelect(task.id) }, modifier = Modifier.fillMaxWidth().testTag("teacher-task-${task.id}")) {
                            Column(Modifier.padding(16.dp)) { TeacherTaskSummary(task) }
                        }
                    }
                }
            is TeacherTasksState.Detail -> if (state.task.id == taskId) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        if (!state.task.periodClosed) Button(onClick = { onAuthor(state.task) }) { Text(stringResource(R.string.teacher_task_edit)) }
                        Button(onClick = onSubmissions) { Text(stringResource(R.string.teacher_submissions_view)) }
                        TeacherTaskSummary(state.task)
                        state.task.description?.let { Text(it) }
                        Text("${state.task.subjectName} · ${state.task.classroomName}")
                        Text(state.task.periodName)
                        Text(stringResource(R.string.teacher_task_max_score, state.task.maxScore))
                        Text(stringResource(R.string.teacher_task_submissions, state.task.submissionCount))
                    }
                }
            } else CircularProgressIndicator()
        }
        Button(onClick = onBack) { Text(stringResource(R.string.teacher_tasks_back)) }
    }
}

@Composable private fun TeacherTaskSummary(task: TeacherTask) {
    Text(task.title, style = MaterialTheme.typography.titleMedium)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    Text(stringResource(teacherTaskStatusLabel(task.status)))
    task.dueAt?.let { formatTeacherTaskDueDate(it, locale) }?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium)
    }
}

internal fun teacherTaskStatusLabel(status: String): Int = when (status) {
    "DRAFT" -> R.string.teacher_task_draft
    "PUBLISHED" -> R.string.teacher_task_published
    "ARCHIVED" -> R.string.teacher_task_archived
    else -> R.string.teacher_task_unknown
}

internal fun formatTeacherTaskDueDate(value: String, locale: Locale): String? =
    runCatching {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale).withZone(ZoneId.systemDefault()).format(Instant.parse(value))
    }.getOrNull()
