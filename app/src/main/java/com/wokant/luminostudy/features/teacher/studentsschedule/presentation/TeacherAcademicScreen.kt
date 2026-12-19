package com.wokant.luminostudy.features.teacher.studentsschedule.presentation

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R

@Composable
fun TeacherAcademicRoute(model: TeacherAcademicViewModel, scope: TeacherAcademicScope, onBack: () -> Unit) {
    val observed by model.state.collectAsState()
    LaunchedEffect(scope) { model.load(scope) }
    DisposableEffect(Unit) { onDispose { model.clear() } }
    TeacherAcademicScreen(model.stateFor(scope, observed), scope.page, { model.load(scope) }, onBack)
}

@Composable
fun TeacherAcademicScreen(state: TeacherAcademicState, page: TeacherAcademicPage, onRetry: () -> Unit, onBack: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(if (page == TeacherAcademicPage.STUDENTS) R.string.teacher_students else R.string.teacher_schedule),
            style = MaterialTheme.typography.headlineSmall)
        when (state) {
            TeacherAcademicState.Loading -> CircularProgressIndicator()
            TeacherAcademicState.ConnectionRequired -> {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry_connection)) }
            }
            TeacherAcademicState.Error -> {
                Text(stringResource(R.string.teacher_context_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            is TeacherAcademicState.Students -> if (state.students.isEmpty()) Text(stringResource(R.string.teacher_no_students))
                else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.students, key = { it.id }) { student ->
                        Card(Modifier.fillMaxWidth()) { Text("${student.firstName} ${student.lastName}", Modifier.padding(16.dp)) }
                    }
                }
            is TeacherAcademicState.Schedule -> if (state.entries.isEmpty()) Text(stringResource(R.string.teacher_no_classes))
                else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.entries, key = { it.id }) { entry ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(runCatching { java.time.DayOfWeek.of(entry.day).getDisplayName(java.time.format.TextStyle.FULL, locale) }.getOrDefault(stringResource(R.string.teacher_day_number, entry.day)))
                                SubjectVisualBadge(entry.iconKey, entry.colorKey)
                            Text("${displayTime(entry.startsAt, locale)} – ${displayTime(entry.endsAt, locale)}")
                                entry.room?.let { Text(it) }
                            }
                        }
                    }
                }
        }
        Button(onClick = onBack) { Text(stringResource(R.string.teacher_back_home)) }
    }
}

private fun displayTime(value: String, locale: java.util.Locale): String = runCatching {
    val time = java.time.Instant.parse(value).atZone(java.time.ZoneOffset.UTC).toLocalTime()
    java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT)
        .withLocale(locale).format(time)
}.getOrDefault(value)
