package com.wokant.luminostudy.features.student.tasks.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.MobileContext
import com.wokant.luminostudy.features.student.tasks.domain.StudentTaskSummary
import com.wokant.luminostudy.features.student.tasks.domain.StudentTaskYear
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.ZoneId
import java.util.Locale

@Composable
fun StudentTasksRoute(model: StudentTasksViewModel, context: MobileContext, userId: String,
    networkRevision: Long, online: Boolean, onRetryConnection: () -> Unit, modifier: Modifier = Modifier) {
    val scope = StudentTasksScope(userId, context.schoolId, networkRevision)
    var selectedTask by remember(scope, online) { mutableStateOf<String?>(null) }
    val detail by model.detail.collectAsState()
    val submission by model.submission.collectAsState()
    val observedResult by model.result.collectAsState()
    LaunchedEffect(context, userId, networkRevision, online) { model.load(context, userId, online) }
    val taskId = selectedTask
    if (taskId != null) {
        BackHandler { selectedTask = null }
        LaunchedEffect(scope, taskId, online) { model.loadDetail(taskId, scope, online) }
        DisposableEffect(scope, taskId) { onDispose { model.clearDetail() } }
        StudentTaskDetailScreen(
            state = if (!online) StudentTaskDetailState.ConnectionRequired else if (model.visibleDetail(scope, taskId) == detail) detail else StudentTaskDetailState.Loading,
            result = if (model.visibleResult(scope, taskId) == observedResult) observedResult else StudentTaskResultState.Loading,
            onLoadResult = { model.loadResult(scope, taskId) },
            submission = submission,
            onSubmit = { model.submit(it, scope, taskId, online) },
            onCheck = { model.reconcile(scope, taskId, online) },
            onBack = { selectedTask = null },
            onRetry = { if (online) model.loadDetail(taskId, scope, true) else onRetryConnection() },
            modifier = modifier,
        )
        return
    }
    // Read each flow before checking scope so the first response triggers recomposition.
    val state = model.state.collectAsState().value
    val years = model.years.collectAsState().value
    val year = model.year.collectAsState().value
    val current = model.isCurrent(scope)
    val visible = if (current) state else StudentTasksUiState.Loading
    val selected = if (current) year else null
    StudentTasksScreen(if (online) visible else StudentTasksUiState.ConnectionRequired,
        if (online && current) years else emptyList(),
        if (online) selected else null,
        onYear = { model.select(it, scope) },
        onRetry = { if (online) model.load(context, userId, true) else onRetryConnection() }, modifier = modifier,
        onTask = { selectedTask = it })
}

@Composable
fun StudentTasksScreen(state: StudentTasksUiState, years: List<StudentTaskYear>, selectedYear: String?,
    onYear: (String) -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier, onTask: (String) -> Unit = {}) {
    Column(modifier.fillMaxSize()) {
        if (years.isNotEmpty()) {
            var expanded by remember(years) { mutableStateOf(false) }
            Box {
                TextButton(onClick = { expanded = true }) {
                    Text(years.find { it.id == selectedYear }?.name ?: stringResource(R.string.student_tasks_select_year))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    years.forEach { year ->
                        DropdownMenuItem(text = { Text(year.name) }, onClick = { expanded = false; onYear(year.id) })
                    }
                }
            }
        }
        when (state) {
            StudentTasksUiState.Loading -> CircularProgressIndicator(Modifier.padding(16.dp))
            StudentTasksUiState.Empty -> Text(stringResource(R.string.student_tasks_empty), Modifier.padding(16.dp))
            StudentTasksUiState.ConnectionRequired, StudentTasksUiState.Error -> Column(Modifier.padding(16.dp)) {
                Text(stringResource(if (state == StudentTasksUiState.ConnectionRequired) R.string.student_tasks_connection else R.string.student_tasks_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.student_tasks_retry)) }
            }
            is StudentTasksUiState.Content -> LazyColumn {
                items(state.tasks, key = { it.id }) { task ->
                    androidx.compose.material3.Card(onClick = { onTask(task.id) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        StudentTaskRow(task)
                    }
                }
            }
        }
    }
}

@Composable
fun StudentTaskRow(task: StudentTaskSummary) {
    val status = when (task.status) {
        "PENDING" -> R.string.student_tasks_pending
        "OVERDUE" -> R.string.student_tasks_overdue
        "SUBMITTED" -> R.string.student_tasks_submitted
        "GRADED" -> R.string.student_tasks_graded
        else -> R.string.student_tasks_unknown
    }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val date = task.dueAt?.let { value -> runCatching {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale).withZone(ZoneId.systemDefault()).format(Instant.parse(value))
    }.getOrNull() }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleMedium)
            Text(task.subjectName)
            Text(stringResource(status), style = MaterialTheme.typography.bodySmall)
            if (date != null) Text(date, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun StudentTaskDetailScreen(state: StudentTaskDetailState, onBack: () -> Unit, onRetry: () -> Unit,
    modifier: Modifier = Modifier, submission: StudentSubmissionState = StudentSubmissionState.EDITING,
    onSubmit: (String) -> Unit = {}, onCheck: () -> Unit = {},
    result: StudentTaskResultState = StudentTaskResultState.Loading, onLoadResult: () -> Unit = {}) {
    var answer by remember(state) { mutableStateOf("") }
    LaunchedEffect(submission) { if (submission == StudentSubmissionState.CONFIRMED) answer = "" }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.student_task_detail_back)) }
        when (state) {
            StudentTaskDetailState.Loading -> CircularProgressIndicator()
            StudentTaskDetailState.ConnectionRequired, StudentTaskDetailState.Error -> {
                Text(stringResource(if (state == StudentTaskDetailState.ConnectionRequired) R.string.student_tasks_connection else R.string.student_tasks_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.student_tasks_retry)) }
            }
            is StudentTaskDetailState.Content -> {
                val task = state.task
                Text(task.title, style = MaterialTheme.typography.headlineSmall)
                Text(task.subjectName)
                Text(stringResource(studentTaskStatusResource(task.status)))
                Text(stringResource(R.string.student_task_detail_due), style = MaterialTheme.typography.titleMedium)
                val date = task.dueAt?.let { runCatching {
                    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
                        .withZone(ZoneId.systemDefault()).format(Instant.parse(it))
                }.getOrNull() }
                Text(date ?: stringResource(R.string.student_task_detail_no_due))
                Text(stringResource(R.string.student_task_detail_instructions), style = MaterialTheme.typography.titleMedium)
                Text(task.description?.takeIf { it.isNotBlank() } ?: stringResource(R.string.student_task_detail_no_instructions))
                if (task.status in setOf("SUBMITTED", "GRADED") || submission == StudentSubmissionState.CONFIRMED) {
                    LaunchedEffect(task.id) { onLoadResult() }
                    Text(stringResource(R.string.student_result_title), style = MaterialTheme.typography.titleMedium)
                    when (result) {
                        StudentTaskResultState.Loading -> CircularProgressIndicator()
                        StudentTaskResultState.Error -> {
                            Text(stringResource(R.string.student_result_error))
                            Button(onClick = onLoadResult) { Text(stringResource(R.string.student_tasks_retry)) }
                        }
                        is StudentTaskResultState.Content -> {
                            val submissionResult = result.result.submission
                            if (submissionResult == null) Text(stringResource(R.string.student_result_empty))
                            else {
                                Text(stringResource(R.string.student_result_answer), style = MaterialTheme.typography.titleSmall)
                                Text(submissionResult.content?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.student_result_no_text))
                                Text(submissionResult.submittedAt)
                                submissionResult.grade?.let { grade ->
                                    Text(stringResource(R.string.student_result_grade), style = MaterialTheme.typography.titleSmall)
                                    Text(grade.score)
                                    Text(stringResource(R.string.student_result_feedback), style = MaterialTheme.typography.titleSmall)
                                    Text(grade.feedback ?: stringResource(R.string.student_result_no_feedback))
                                }
                            }
                        }
                    }
                }
                if (task.periodClosed) Text(stringResource(R.string.student_task_detail_period_closed))
                if ((task.status == "PENDING" && !task.periodClosed) ||
                    submission in setOf(StudentSubmissionState.CONFIRMED, StudentSubmissionState.UNCERTAIN, StudentSubmissionState.CHECKING)) {
                    when (submission) {
                        StudentSubmissionState.EDITING, StudentSubmissionState.REJECTED -> {
                            if (submission == StudentSubmissionState.REJECTED) Text(stringResource(R.string.student_submit_rejected))
                            OutlinedTextField(answer, { if (it.length <= 10000) answer = it },
                                label = { Text(stringResource(R.string.student_submit_answer)) }, modifier = Modifier.fillMaxWidth())
                            Button(onClick = { onSubmit(answer) }, enabled = answer.isNotBlank()) {
                                Text(stringResource(R.string.student_submit_send))
                            }
                        }
                        StudentSubmissionState.SENDING, StudentSubmissionState.CHECKING -> CircularProgressIndicator()
                        StudentSubmissionState.CONFIRMED -> Text(stringResource(R.string.student_submit_confirmed))
                        StudentSubmissionState.UNCERTAIN -> {
                            Text(stringResource(R.string.student_submit_uncertain))
                            Button(onClick = onCheck) { Text(stringResource(R.string.student_submit_check)) }
                        }
                    }
                }
            }
        }
    }
}

private fun studentTaskStatusResource(status: String) = when (status) {
    "PENDING" -> R.string.student_tasks_pending
    "OVERDUE" -> R.string.student_tasks_overdue
    "SUBMITTED" -> R.string.student_tasks_submitted
    "GRADED" -> R.string.student_tasks_graded
    else -> R.string.student_tasks_unknown
}
