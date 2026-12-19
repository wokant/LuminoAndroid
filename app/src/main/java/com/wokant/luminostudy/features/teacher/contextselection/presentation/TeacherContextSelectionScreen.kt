package com.wokant.luminostudy.features.teacher.contextselection.presentation

import com.wokant.luminostudy.features.academic.presentation.SubjectVisualBadge
import com.wokant.luminostudy.features.teacher.tasks.presentation.TeacherTasksViewModel
import com.wokant.luminostudy.features.teacher.tasks.presentation.TeacherTasksScope
import com.wokant.luminostudy.features.teacher.tasks.presentation.TeacherTasksRoute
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.features.teacher.studentsschedule.presentation.TeacherAcademicPage
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.dashboard.presentation.TeacherDashboardScreen
import com.wokant.luminostudy.features.teacher.dashboard.presentation.TeacherDashboardViewModel

@Composable
fun TeacherContextRoute(
    viewModel: TeacherContextViewModel,
    dashboardViewModel: TeacherDashboardViewModel,
    tasksViewModel: TeacherTasksViewModel,
    gradesViewModel: com.wokant.luminostudy.features.teacher.grades.presentation.TeacherGradesViewModel,
    attendanceViewModel: com.wokant.luminostudy.features.teacher.attendance.presentation.TeacherAttendanceViewModel,
    academicViewModel: com.wokant.luminostudy.features.teacher.studentsschedule.presentation.TeacherAcademicViewModel,
    userId: String,
    schoolId: String,
    institutionName: String,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    onLogout: () -> Unit,
) {
    val observed by viewModel.state.collectAsState()
    LaunchedEffect(userId, schoolId) { viewModel.load(userId, schoolId) }
    val scopedState = if (observed == TeacherContextUiState.Hidden) observed else viewModel.stateFor(userId, schoolId)
    var page by remember(userId, schoolId) { mutableStateOf<TeacherAcademicPage?>(null) }
    var messages by remember(userId, schoolId) { mutableStateOf(false) }
    var tasks by remember(userId, schoolId) { mutableStateOf(false) }
    var grades by remember(userId, schoolId) { mutableStateOf(false) }
    var attendance by remember(userId, schoolId) { mutableStateOf(false) }
    val selected = (scopedState as? TeacherContextUiState.Content)?.let { content ->
        content.assignments.firstOrNull { it.id == content.selectedId }
    }
    if (messages && selected != null) {
        com.wokant.luminostudy.features.messaging.MessagingRoute(
            com.wokant.luminostudy.features.messaging.MessagingRole.TEACHER, userId, schoolId
        ) { messages = false }
        return
    }
    if (tasks && selected != null) {
        TeacherTasksRoute(tasksViewModel, TeacherTasksScope(userId, schoolId, selected.id, "$userId|$schoolId|${selected.id}"),
            onBack = { tasks = false; tasksViewModel.clear() })
        return
    }
    if (attendance && selected != null) {
        com.wokant.luminostudy.features.teacher.attendance.presentation.TeacherAttendanceRoute(
            attendanceViewModel, com.wokant.luminostudy.features.teacher.attendance.presentation.TeacherAttendanceScope(
                userId, schoolId, selected.id, "$userId|$schoolId|${selected.id}",
            ), onBack = { attendance = false },
        )
        return
    }
    if (grades && selected != null) {
        com.wokant.luminostudy.features.teacher.grades.presentation.TeacherGradesRoute(
            gradesViewModel, com.wokant.luminostudy.features.teacher.grades.presentation.TeacherGradesScope(
                userId, schoolId, selected.id, "$userId|$schoolId|${selected.id}",
            ), onBack = { grades = false },
        )
        return
    }
    if (page != null && selected != null) {
        com.wokant.luminostudy.features.teacher.studentsschedule.presentation.TeacherAcademicRoute(
            academicViewModel,
            com.wokant.luminostudy.features.teacher.studentsschedule.presentation.TeacherAcademicScope(
                userId, schoolId, selected.id, selected.academicYear.id, page!!,
            ),
            onBack = { page = null },
        )
        return
    }
    TeacherContextSelectionScreen(
        state = scopedState,
        dashboardViewModel = dashboardViewModel,
        onOpen = { page = it },
        onTasks = { tasks = true },
        onGrades = { grades = true },
        onAttendance = { attendance = true },
        onMessages = { messages = true },
        institutionName = institutionName,
        onSelect = viewModel::select,
        onChangeAssignment = viewModel::clearSelection,
        onChangeInstitution = onChangeInstitution,
        onChangeRole = onChangeRole,
        onLogout = onLogout,
        onRetry = { viewModel.load(userId, schoolId) },
    )
}

@Composable
fun TeacherContextSelectionScreen(
    state: TeacherContextUiState,
    dashboardViewModel: TeacherDashboardViewModel,
    onOpen: (TeacherAcademicPage) -> Unit = {},
    onTasks: () -> Unit = {},
    onGrades: () -> Unit = {},
    onAttendance: () -> Unit = {},
    onMessages: () -> Unit = {},
    institutionName: String,
    onSelect: (String) -> Unit,
    onChangeAssignment: () -> Unit,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    onLogout: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp).testTag("teacherContextSelection"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.teacher_context_title), style = MaterialTheme.typography.headlineSmall)
        Text(institutionName, style = MaterialTheme.typography.titleMedium)
        when (state) {
            TeacherContextUiState.Hidden, TeacherContextUiState.Loading -> CircularProgressIndicator()
            TeacherContextUiState.Empty -> Text(stringResource(R.string.teacher_context_empty))
            TeacherContextUiState.ConnectionRequired -> {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry_connection)) }
            }
            TeacherContextUiState.Error -> {
                Text(stringResource(R.string.teacher_context_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            is TeacherContextUiState.Content -> {
                val selected = state.assignments.firstOrNull { it.id == state.selectedId }
                if (selected != null) {
                    val content = dashboardViewModel.content(state.assignments, selected.id)
                    if (content != null) {
                        TeacherDashboardScreen(
                            content = content,
                            onSelect = { id -> dashboardViewModel.authorizedSelection(content, id)?.let(onSelect) },
                            onChangeAssignment = onChangeAssignment,
                            onOpen = onOpen,
                            onTasks = onTasks,
                            onGrades = onGrades,
                            onAttendance = onAttendance,
                            onMessages = onMessages,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Text(stringResource(R.string.teacher_select_assignment))
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.assignments, key = { it.id }) { assignment ->
                            Card(onClick = { onSelect(assignment.id) },
                                modifier = Modifier.fillMaxWidth().testTag("teacher-assignment-${assignment.id}")) {
                                Column(Modifier.padding(16.dp)) {
                                    SubjectVisualBadge(assignment.subject.iconKey, assignment.subject.colorKey)
                            Text(assignment.subject.name, style = MaterialTheme.typography.titleMedium)
                                    Text("${assignment.classroom.name} · ${assignment.academicYear.name}")
                                }
                            }
                        }
                    }
                }
            }
        }
        Button(onClick = onChangeInstitution) { Text(stringResource(R.string.change_institution)) }
        Button(onClick = onChangeRole) { Text(stringResource(R.string.change_profile)) }
        Button(onClick = onLogout) { Text(stringResource(R.string.sign_out)) }
    }
}
