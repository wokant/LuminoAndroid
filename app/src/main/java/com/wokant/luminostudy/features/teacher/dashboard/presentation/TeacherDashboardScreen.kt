package com.wokant.luminostudy.features.teacher.dashboard.presentation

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.studentsschedule.presentation.TeacherAcademicPage

@Composable
fun TeacherDashboardScreen(
    content: TeacherDashboardContent,
    onSelect: (String) -> Unit,
    onChangeAssignment: () -> Unit,
    onOpen: (TeacherAcademicPage) -> Unit = {},
    onTasks: () -> Unit = {},
    onGrades: () -> Unit = {},
    onAttendance: () -> Unit = {},
    onMessages: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(stringResource(R.string.teacher_dashboard_title), style = MaterialTheme.typography.headlineSmall)
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.teacher_active_assignment), style = MaterialTheme.typography.titleMedium)
                    Text(content.selected.subject.name)
                    Text(content.selected.classroom.name)
                    Text(content.selected.academicYear.name)
                    Button(onClick = onChangeAssignment) { Text(stringResource(R.string.teacher_change_assignment)) }
                }
            }
        }
        item {
            Button(onClick = { onOpen(TeacherAcademicPage.SCHEDULE) }) { Text(stringResource(R.string.teacher_schedule)) }
            Button(onClick = { onOpen(TeacherAcademicPage.STUDENTS) }) { Text(stringResource(R.string.teacher_students)) }
            Button(onClick = onMessages) { Text(stringResource(R.string.nav_messages)) }
            Button(onClick = onAttendance) { Text(stringResource(R.string.teacher_attendance)) }
            Button(onClick = onTasks) { Text(stringResource(R.string.teacher_tasks_title)) }
            Button(onClick = onGrades) { Text(stringResource(R.string.teacher_grades)) }
        }
        item { Text(stringResource(R.string.teacher_courses), style = MaterialTheme.typography.titleLarge) }
        val groups = content.assignments.groupBy { it.subject.id }
        groups.forEach { (subjectId, assignments) ->
            item(key = subjectId) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val subject = assignments.first().subject
                        SubjectVisualBadge(subject.iconKey, subject.colorKey)
                        Text(subject.name, style = MaterialTheme.typography.titleMedium)
                        assignments.forEach { assignment ->
                            Button(onClick = { onSelect(assignment.id) }) {
                                Text(assignment.classroom.name + " · " + assignment.academicYear.name)
                            }
                        }
                    }
                }
            }
        }
    }
}
