package com.wokant.luminostudy.features.teacher.grades.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.grades.domain.TeacherGradebook

@Composable
fun TeacherGradesRoute(model: TeacherGradesViewModel, scope: TeacherGradesScope, onBack: () -> Unit) {
    val observed by model.state.collectAsState()
    LaunchedEffect(scope) { model.load(scope) }
    val state = model.stateFor(scope, observed)
    TeacherGradesScreen(state, model::save, { model.load(scope) }, onBack, model::discardPendingAfterReview, model.reviewedValue())
}

@Composable
fun TeacherGradesScreen(state: TeacherGradesState, onSave: (String, String, String, String?, String?) -> Unit,
                        onReload: () -> Unit, onBack: () -> Unit, onDiscard: () -> Unit = {}, reviewedValue: String? = null) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.teacher_grades), style = MaterialTheme.typography.headlineSmall)
        when (state) {
            TeacherGradesState.Loading, is TeacherGradesState.Saving -> CircularProgressIndicator()
            TeacherGradesState.ConnectionRequired -> {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onReload) { Text(stringResource(R.string.retry_connection)) }
            }
            TeacherGradesState.Error -> {
                Text(stringResource(R.string.teacher_context_error))
                Button(onClick = onReload) { Text(stringResource(R.string.retry)) }
            }
            is TeacherGradesState.Uncertain -> {
                Text(stringResource(R.string.teacher_grade_uncertain))
                Button(onClick = onReload) { Text(stringResource(R.string.teacher_check_status)) }
                if (state.book != null) {
                    reviewedValue?.let { Text(it) }
                    Button(onClick = onDiscard) { Text(stringResource(R.string.teacher_discard_reviewed)) }
                }
            }
            is TeacherGradesState.Content -> {
                if (state.book.assessments.isEmpty() || state.book.students.isEmpty()) {
                    Text(stringResource(R.string.teacher_no_grades))
                } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.book.assessments.forEach { assessment ->
                        item { Text(assessment.name, style = MaterialTheme.typography.titleLarge) }
                        items(state.book.students, key = { assessment.id + it.enrollmentId }) { student ->
                            val grade = student.grades.firstOrNull { it.assessmentId == assessment.id }
                            val closed = state.book.periods.firstOrNull { it.id == assessment.academicPeriodId }?.isClosed != false
                            GradeEditor(student, grade, closed) { score, comment, reason ->
                                onSave(assessment.id, student.enrollmentId, score, comment, reason)
                            }
                        }
                    }
                }
            }
        }
        Button(onClick = onBack) { Text(stringResource(R.string.teacher_back_home)) }
    }
}

@Composable
private fun GradeEditor(student: TeacherGradebook.Student, grade: TeacherGradebook.Grade?, closed: Boolean,
                        onSave: (String, String?, String?) -> Unit) {
    var score by remember(student.enrollmentId, grade?.assessmentId, grade?.updatedAt) { mutableStateOf(grade?.score ?: "") }
    var comment by remember(student.enrollmentId, grade?.assessmentId, grade?.updatedAt) { mutableStateOf(grade?.comment ?: "") }
    var reason by remember(student.enrollmentId, grade?.assessmentId, grade?.updatedAt) { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${student.firstName} ${student.lastName}", style = MaterialTheme.typography.titleMedium)
            grade?.let { Text(it.score) }
            if (!closed) {
                OutlinedTextField(score, { score = it }, label = { Text(stringResource(R.string.teacher_grade_score)) })
                OutlinedTextField(comment, { comment = it }, label = { Text(stringResource(R.string.teacher_grade_comment)) })
                if (grade != null) OutlinedTextField(reason, { reason = it }, label = { Text(stringResource(R.string.teacher_grade_reason)) })
                Button(onClick = { onSave(score, comment.takeIf { it.isNotBlank() }, reason.takeIf { it.isNotBlank() }) },
                    enabled = score.isNotBlank() && (grade == null || reason.isNotBlank())) { Text(stringResource(R.string.teacher_save_grade)) }
            }
        }
    }
}
