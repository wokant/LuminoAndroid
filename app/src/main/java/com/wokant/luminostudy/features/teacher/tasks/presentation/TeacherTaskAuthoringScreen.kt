package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTask
import java.time.Instant

@Composable
fun TeacherTaskAuthoringScreen(model: TeacherTaskAuthoringModel, scope: TeacherTasksScope, task: TeacherTask?, onDone: () -> Unit) {
    val state by model.state.collectAsState()
    LaunchedEffect(scope, task?.id) { model.open(scope, task) }
    BackHandler { if (state !is AuthoringState.Saving && state !is AuthoringState.Uncertain) onDone() }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(if (task == null) R.string.teacher_task_create else R.string.teacher_task_edit), style = MaterialTheme.typography.headlineSmall)
        when (val current = state) {
            AuthoringState.Loading, AuthoringState.Saving -> CircularProgressIndicator()
            is AuthoringState.Editing -> TeacherTaskForm(current, model::save)
            is AuthoringState.Saved -> Button(onClick = onDone) { Text(stringResource(R.string.teacher_tasks_back)) }
            AuthoringState.Conflict -> {
                Text(stringResource(R.string.teacher_task_conflict))
                Button(onClick = model::reconcile) { Text(stringResource(R.string.teacher_task_check)) }
                Button(onClick = onDone) { Text(stringResource(R.string.teacher_tasks_back)) }
            }
            AuthoringState.Uncertain -> {
                Text(stringResource(R.string.teacher_task_uncertain))
                Button(onClick = model::reconcile) { Text(stringResource(R.string.teacher_task_check)) }
            }
            AuthoringState.Unavailable -> {
                Text(stringResource(R.string.teacher_tasks_error))
                Button(onClick = { model.open(scope, task) }) { Text(stringResource(R.string.retry)) }
                Button(onClick = onDone) { Text(stringResource(R.string.teacher_tasks_back)) }
            }
        }
    }
}

@Composable
internal fun TeacherTaskForm(state: AuthoringState.Editing, save: (String, String, String?, String, String, String, Boolean) -> Unit) {
    val task = state.task
    var title by remember(task?.id, task?.updatedAt) { mutableStateOf(task?.title.orEmpty()) }
    var description by remember(task?.id, task?.updatedAt) { mutableStateOf(task?.description.orEmpty()) }
    var score by remember(task?.id, task?.updatedAt) { mutableStateOf(task?.maxScore.orEmpty()) }
    var due by remember(task?.id, task?.updatedAt) { mutableStateOf(task?.dueAt.orEmpty()) }
    var period by remember(task?.id, task?.updatedAt) { mutableStateOf(task?.periodId.orEmpty()) }
    var scale by remember(task?.id, task?.updatedAt) { mutableStateOf(task?.scaleId.orEmpty()) }
    var publish by remember(task?.id, task?.updatedAt) { mutableStateOf(task?.status == "PUBLISHED") }
    var attempted by remember { mutableStateOf(false) }
    val validDate = due.isBlank() || runCatching { Instant.parse(due.trim()) }.isSuccess
    val valid = title.isNotBlank() && title.length <= 150 && description.length <= 10000 &&
        score.matches(Regex("""\d{1,6}(\.\d{1,2})?""")) && validDate &&
        (task?.dueAt == null || due.isNotBlank()) &&
        state.options.periods.any { it.id == period && !it.closed } && state.options.scales.any { it.id == scale }
    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.teacher_task_title)) }) }
        item { OutlinedTextField(description, { description = it }, label = { Text(stringResource(R.string.teacher_task_instructions)) }) }
        item { OutlinedTextField(score, { score = it }, label = { Text(stringResource(R.string.teacher_task_score)) }) }
        item {
            OutlinedTextField(due, { due = it }, label = { Text(stringResource(R.string.teacher_task_due)) })
        }
        if (task == null) {
            items(state.options.periods.filterNot { it.closed }, key = { it.id }) { option ->
                FilterChip(selected = period == option.id, onClick = { period = option.id }, label = { Text(option.name) })
            }
            items(state.options.scales, key = { it.id }) { option ->
                FilterChip(selected = scale == option.id, onClick = { scale = option.id }, label = { Text(option.name) })
            }
        } else item {
            if (task.status == "DRAFT") Row { Checkbox(publish, { publish = it }); Text(stringResource(R.string.teacher_task_publish)) }
        }
        if (attempted && !valid) item { Text(stringResource(R.string.teacher_task_invalid)) }
        item {
            Button(onClick = {
                attempted = true
                if (valid) save(title, description, due.trim().ifEmpty { null }, score, period, scale, publish)
            }) { Text(stringResource(R.string.teacher_task_save)) }
        }
    }
}

@Composable
fun TeacherTaskFormPreview(state: AuthoringState.Editing) {
    TeacherTaskForm(state) { _, _, _, _, _, _, _ -> }
}
