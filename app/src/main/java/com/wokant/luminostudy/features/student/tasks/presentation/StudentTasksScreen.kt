package com.wokant.luminostudy.features.student.tasks.presentation

import androidx.compose.foundation.layout.*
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
    val state by model.state.collectAsState()
    val years by model.years.collectAsState()
    val year by model.year.collectAsState()
    LaunchedEffect(context, userId, networkRevision, online) { model.load(context, userId, online) }
    val current = model.isCurrent(scope)
    val visible = if (current) state else StudentTasksUiState.Loading
    val selected = if (current) year else null
    StudentTasksScreen(if (online) visible else StudentTasksUiState.ConnectionRequired,
        if (online && current) years else emptyList(),
        if (online) selected else null,
        onYear = { model.select(it, scope) },
        onRetry = { if (online) model.load(context, userId, true) else onRetryConnection() }, modifier = modifier)
}

@Composable
fun StudentTasksScreen(state: StudentTasksUiState, years: List<StudentTaskYear>, selectedYear: String?,
    onYear: (String) -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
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
                items(state.tasks, key = { it.id }) { StudentTaskRow(it) }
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
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleMedium)
            Text(task.subjectName)
            Text(stringResource(status), style = MaterialTheme.typography.bodySmall)
            if (date != null) Text(date, style = MaterialTheme.typography.bodySmall)
        }
    }
}
