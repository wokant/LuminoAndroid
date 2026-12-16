package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTaskSubmission
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTask
import java.util.Locale

@Composable
fun TeacherTaskSubmissionsRoute(model: TeacherTaskSubmissionsModel, scope: TeacherTasksScope, taskId: String, onBack: () -> Unit, task: TeacherTask? = null, grading: TeacherTaskGradeModel? = null) {
    var selected by remember(scope, taskId) { mutableStateOf<String?>(null) }
    var gradingRow by remember(scope, taskId) { mutableStateOf<TeacherTaskSubmission?>(null) }
    val observed by model.state.collectAsState()
    val state = model.stateFor(scope, taskId, observed)
    LaunchedEffect(scope, taskId) { model.load(scope, taskId) }
    DisposableEffect(model) { onDispose { model.clear() } }
    val row = gradingRow
    if (row != null && task != null && grading != null) {
        TeacherTaskGradeScreen(grading, scope, task, row) { saved ->
            gradingRow = null
            if (saved) model.load(scope, taskId)
        }
        return
    }
    BackHandler { if (selected != null) selected = null else onBack() }
    TeacherTaskSubmissionsScreen(state, selected, { selected = it }, {
        if (selected != null) selected = null else onBack()
    }, { model.load(scope, taskId) }, onGrade = { id ->
        gradingRow = (state as? SubmissionState.Content)?.rows?.firstOrNull { it.id == id }
    }, canGrade = task?.status == "PUBLISHED" && !task.periodClosed && grading != null)
}

@Composable
fun TeacherTaskSubmissionsScreen(state: SubmissionState, selected: String?, onSelect: (String) -> Unit,
                                 onBack: () -> Unit, onRetry: () -> Unit, onGrade: (String) -> Unit = {}, canGrade: Boolean = false) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.teacher_submissions_view), style = MaterialTheme.typography.headlineSmall)
        when (state) {
            SubmissionState.Loading -> CircularProgressIndicator()
            SubmissionState.ConnectionRequired -> {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            SubmissionState.Error -> {
                Text(stringResource(R.string.teacher_submissions_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            is SubmissionState.Content -> if (state.rows.isEmpty()) Text(stringResource(R.string.teacher_submissions_empty))
                else {
                    val detail = state.rows.firstOrNull { it.id == selected }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (detail != null) item {
                            TeacherTaskSubmissionDetail(detail)
                            if (canGrade) Button(onClick = { onGrade(detail.id) }) { Text(stringResource(R.string.teacher_grade_submission)) }
                        }
                        else items(state.rows, key = { it.id }) { row ->
                            Card(onClick = { onSelect(row.id) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(row.studentName, style = MaterialTheme.typography.titleMedium)
                                    Text(stringResource(submissionStatus(row.status)))
                                }
                            }
                        }
                    }
                }
        }
        Button(onClick = onBack) { Text(stringResource(R.string.teacher_tasks_back)) }
    }
}

@Composable
fun TeacherTaskSubmissionDetail(row: TeacherTaskSubmission) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(row.studentName, style = MaterialTheme.typography.titleLarge)
        Text(stringResource(submissionStatus(row.status)))
        formatTeacherTaskDueDate(row.submittedAt, locale)?.let { Text(it) }
        Text(stringResource(R.string.teacher_submission_content), style = MaterialTheme.typography.titleMedium)
        Text(row.content ?: "—")
        row.grade?.let { grade ->
            Text(stringResource(R.string.teacher_submission_result), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.teacher_submission_score, grade.score))
            grade.feedback?.let { Text(it) }
        }
    }
}

internal fun submissionStatus(status: String): Int = when (status) {
    "SUBMITTED" -> R.string.teacher_submission_submitted
    "REVIEWED" -> R.string.teacher_submission_reviewed
    "LATE" -> R.string.teacher_submission_late
    else -> R.string.teacher_submission_unknown
}
