package com.wokant.luminostudy.features.teacher.attendance.presentation

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.teacher.attendance.domain.TeacherAttendanceBook
import com.wokant.luminostudy.features.teacher.attendance.domain.TeacherAttendanceStatus
import java.time.LocalDate

@Composable
fun TeacherAttendanceRoute(model: TeacherAttendanceViewModel, scope: TeacherAttendanceScope, onBack: () -> Unit) {
    val observed by model.state.collectAsState()
    var date by remember(scope) { mutableStateOf(model.pendingDate(scope) ?: LocalDate.now().toString()) }
    val context = LocalContext.current
    LaunchedEffect(scope, date) { model.load(scope, date) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(enabled = observed != TeacherAttendanceState.Uncertain && observed != TeacherAttendanceState.Saving, onClick = {
            val current = LocalDate.parse(date)
            DatePickerDialog(context, { _, year, month, day -> date = LocalDate.of(year, month + 1, day).toString() },
                current.year, current.monthValue - 1, current.dayOfMonth).show()
        }) { Text(date) }
        TeacherAttendanceScreen(model.stateFor(scope, date, observed), model::save, { model.load(scope, date) }, onBack,
            if (model.canDiscard()) model::discardPendingAfterReview else null, model.reviewedValue())
    }
}

@Composable
fun TeacherAttendanceScreen(state: TeacherAttendanceState, onSave: (String, TeacherAttendanceStatus, String?) -> Unit,
                            onReload: () -> Unit, onBack: () -> Unit, onDiscard: (() -> Unit)? = null, reviewedValue: String? = null) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.teacher_attendance), style = MaterialTheme.typography.headlineSmall)
        when (state) {
            TeacherAttendanceState.Loading, TeacherAttendanceState.Saving -> CircularProgressIndicator()
            TeacherAttendanceState.ConnectionRequired -> {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onReload) { Text(stringResource(R.string.retry_connection)) }
            }
            TeacherAttendanceState.Error -> {
                Text(stringResource(R.string.teacher_context_error))
                Button(onClick = onReload) { Text(stringResource(R.string.retry)) }
            }
            TeacherAttendanceState.Uncertain -> {
                Text(stringResource(R.string.teacher_attendance_uncertain))
                Button(onClick = onReload) { Text(stringResource(R.string.teacher_check_status)) }
                if (onDiscard != null) {
                    reviewedValue?.let { Text(it) }
                    Button(onClick = onDiscard) { Text(stringResource(R.string.teacher_discard_reviewed)) }
                }
            }
            is TeacherAttendanceState.Content -> if (state.book.students.isEmpty()) Text(stringResource(R.string.teacher_no_students))
            else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.book.students, key = { it.enrollmentId }) { student ->
                    AttendanceEditor(student, state.book.writable) { status, note -> onSave(student.enrollmentId, status, note) }
                }
            }
        }
        Button(onClick = onBack) { Text(stringResource(R.string.teacher_back_home)) }
    }
}

@Composable
private fun AttendanceEditor(student: TeacherAttendanceBook.Student, writable: Boolean,
                             onSave: (TeacherAttendanceStatus, String?) -> Unit) {
    var status by remember(student.enrollmentId, student.record?.updatedAt) { mutableStateOf<TeacherAttendanceStatus?>(student.record?.status) }
    var note by remember(student.enrollmentId, student.record?.updatedAt) { mutableStateOf(student.record?.note ?: "") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${student.firstName} ${student.lastName}", style = MaterialTheme.typography.titleMedium)
            student.record?.let { Text(statusLabel(it.status)) }
            if (writable) {
                TeacherAttendanceStatus.entries.forEach { option ->
                    Row {
                        RadioButton(selected = status == option, onClick = { status = option })
                        Text(statusLabel(option))
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.teacher_grade_comment)) })
                Button(onClick = { status?.let { onSave(it, note.takeIf(String::isNotBlank)) } },
                    enabled = status != null && note.length <= 500) { Text(stringResource(R.string.teacher_save_grade)) }
            }
        }
    }
}

@Composable
private fun statusLabel(status: TeacherAttendanceStatus) = stringResource(when (status) {
    TeacherAttendanceStatus.PRESENT -> R.string.teacher_present
    TeacherAttendanceStatus.ABSENT -> R.string.teacher_absent
    TeacherAttendanceStatus.LATE -> R.string.teacher_late
    TeacherAttendanceStatus.JUSTIFIED -> R.string.teacher_justified
})
