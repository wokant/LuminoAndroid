package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.tasks.domain.*

@Composable
fun TeacherTaskGradeScreen(model: TeacherTaskGradeModel, scope: TeacherTasksScope, task: TeacherTask,
                           submission: TeacherTaskSubmission, onDone: (Boolean) -> Unit) {
    val state by model.state.collectAsState()
    var score by remember(scope, submission.id) { mutableStateOf(submission.grade?.score.orEmpty()) }
    var feedback by remember(scope, submission.id) { mutableStateOf(submission.grade?.feedback.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    LaunchedEffect(scope, submission.id) { model.open(scope, task, submission) }
    BackHandler { if (state != GradeState.SAVING && state != GradeState.UNCERTAIN) onDone(state == GradeState.SAVED) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.teacher_grade_submission), style = MaterialTheme.typography.headlineSmall)
        when (state) {
            GradeState.EDITING -> {
                TeacherTaskGradeForm(submission.studentName, score, { score = it }, feedback, { feedback = it }, invalid) {
                    invalid = !model.save(score, feedback)
                }
            }
            GradeState.SAVING -> CircularProgressIndicator()
            GradeState.SAVED -> Button(onClick = { onDone(true) }) { Text(stringResource(R.string.teacher_grade_confirmed)) }
            GradeState.CONFLICT -> {
                Text(stringResource(R.string.teacher_grade_conflict))
                Button(onClick = model::reconcile) { Text(stringResource(R.string.teacher_task_check)) }
                if (model.latest != null) Button(onClick = {
                    score = model.latest?.grade?.score.orEmpty()
                    feedback = model.latest?.grade?.feedback.orEmpty()
                    model.acceptLatestAfterConflict()
                }) { Text(stringResource(R.string.teacher_grade_reload)) }
                Button(onClick = { onDone(false) }) { Text(stringResource(R.string.teacher_tasks_back)) }
            }
            GradeState.UNCERTAIN -> {
                Text(stringResource(R.string.teacher_task_uncertain))
                Button(onClick = model::reconcile) { Text(stringResource(R.string.teacher_task_check)) }
            }
            GradeState.UNAVAILABLE -> Text(stringResource(R.string.teacher_submissions_error))
        }
    }
}

@Composable
fun TeacherTaskGradeForm(name: String, score: String, onScore: (String) -> Unit, feedback: String,
                         onFeedback: (String) -> Unit, invalid: Boolean, onSave: () -> Unit) {
    Text(name)
    OutlinedTextField(score, onScore, label = { Text(stringResource(R.string.teacher_task_grade_score)) })
    OutlinedTextField(feedback, onFeedback, label = { Text(stringResource(R.string.teacher_grade_feedback)) })
    if (invalid) Text(stringResource(R.string.teacher_task_invalid), color = MaterialTheme.colorScheme.error)
    Button(onClick = onSave) { Text(stringResource(R.string.teacher_task_save)) }
}
