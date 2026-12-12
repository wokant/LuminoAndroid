package com.wokant.luminostudy.studentdashboard.presentation
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.preview.AcademicPreviewFixtures
import com.wokant.luminostudy.preview.PreviewFrame

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.presentation.ConnectionRequiredScreen
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import com.wokant.luminostudy.studentdashboard.domain.DashboardScheduleItem
import java.time.LocalDate
import java.util.Locale

@Composable
fun StudentScheduleScreen(
    state: StudentScheduleUiState,
    onRetry: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = onRetry,
) {
    DisposableEffect(Unit) { onDispose(onClear) }
    var selectedDay by rememberSaveable { mutableIntStateOf(LocalDate.now().dayOfWeek.value) }
    var isRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(state) { if (state != StudentScheduleUiState.Loading) isRefreshing = false }
    PullToRefreshBox(
        isRefreshing = isRefreshing || state == StudentScheduleUiState.Loading,
        onRefresh = { isRefreshing = true; onRefresh() },
        modifier = modifier.fillMaxSize().testTag("student-schedule-pull-refresh"),
    ) {
        when (state) {
            StudentScheduleUiState.Idle, StudentScheduleUiState.Loading -> ScheduleLoading(Modifier.fillMaxSize())
            StudentScheduleUiState.Empty -> ScheduleMessage(R.string.dashboard_no_schedule, Modifier.fillMaxSize())
            StudentScheduleUiState.NetworkUnavailable -> ConnectionRequiredScreen(onRetry, Modifier.fillMaxSize())
            is StudentScheduleUiState.Success -> ScheduleContent(
                entries = state.entries,
                snapshotStatus = state.snapshotStatus,
                selectedDay = selectedDay,
                onDaySelected = { selectedDay = it },
                modifier = Modifier.fillMaxSize(),
            )
            else -> ScheduleFailure(state, onRetry, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ScheduleContent(
    entries: List<DashboardScheduleItem>,
    snapshotStatus: AcademicSnapshotStatus,
    selectedDay: Int,
    onDaySelected: (Int) -> Unit,
    modifier: Modifier,
) {
    val locale = StudentDashboardFormatting.localeFor(LocalConfiguration.current.locales[0] ?: Locale.getDefault())
    val dailyEntries = entries.filter { it.dayOfWeek == selectedDay }
    val previousDayLabel = stringResource(R.string.schedule_previous_day)
    val nextDayLabel = stringResource(R.string.schedule_next_day)

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("student-schedule-content"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (snapshotStatus.offline || snapshotStatus.stale) {
            item { OfflineSnapshotStatusLabel(snapshotStatus, Modifier.padding(horizontal = 8.dp)) }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = { onDaySelected(if (selectedDay == 1) 7 else selectedDay - 1) },
                    modifier = Modifier.semantics { contentDescription = previousDayLabel }.testTag("student-schedule-previous-day")
                ) { Text("‹") }
                Text(
                    StudentDashboardFormatting.dayName(selectedDay, locale) ?: stringResource(R.string.dashboard_day_unavailable),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                OutlinedButton(
                    onClick = { onDaySelected(if (selectedDay == 7) 1 else selectedDay + 1) },
                    modifier = Modifier.semantics { contentDescription = nextDayLabel }.testTag("student-schedule-next-day")
                ) { Text("›") }
            }
        }
        if (dailyEntries.isEmpty()) {
            item {
                ScheduleMessage(R.string.schedule_empty_day, Modifier.fillMaxWidth())
            }
        } else {
            itemsIndexed(dailyEntries) { index, entry ->
                ScheduleEntryCard(entry, locale, index)
            }
        }
    }
}

@Composable
private fun ScheduleEntryCard(entry: DashboardScheduleItem, locale: Locale, index: Int) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("student-schedule-entry-$index"),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                stringResource(
                    R.string.dashboard_schedule_time,
                    StudentDashboardFormatting.timeOrDateTime(entry.startsAt, locale),
                    StudentDashboardFormatting.timeOrDateTime(entry.endsAt, locale)
                ),
                style = MaterialTheme.typography.labelLarge
            )
            Text(entry.subject, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            if (entry.classroom.isNotEmpty()) Text(entry.classroom, style = MaterialTheme.typography.bodyMedium)
            if (entry.teacherName.isNotEmpty()) Text(stringResource(R.string.schedule_teacher, entry.teacherName), style = MaterialTheme.typography.bodyMedium)
            entry.room?.takeIf(String::isNotBlank)?.let {
                Text(stringResource(R.string.dashboard_room, it), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ScheduleLoading(modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Text(stringResource(R.string.dashboard_loading))
    }
}

@Composable
private fun ScheduleMessage(message: Int, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ScheduleFailure(state: StudentScheduleUiState, onRetry: () -> Unit, modifier: Modifier) {
    val message = when (state) {
        StudentScheduleUiState.Unauthorized -> R.string.dashboard_error_unauthorized
        StudentScheduleUiState.Forbidden -> R.string.dashboard_error_forbidden
        StudentScheduleUiState.InvalidResponse -> R.string.dashboard_error_invalid_response
        else -> R.string.dashboard_error_request
    }
    Column(
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(R.string.schedule_error_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().testTag("student-schedule-retry")) {
            Text(stringResource(R.string.retry))
        }
    }
}

@Preview(name = "Horarios · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Horarios · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ScheduleOfflinePreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.Success(AcademicPreviewFixtures.dashboard.schedule, AcademicPreviewFixtures.snapshotStatus), {}, {})
}

@Preview(name = "Horarios · carga", locale = "es", showBackground = true)
@Composable
private fun ScheduleLoadingPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.Loading, {}, {})
}

@Preview(name = "Horarios · vacío", locale = "en", showBackground = true)
@Composable
private fun ScheduleEmptyPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.Empty, {}, {})
}

@Preview(name = "Horarios · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun ScheduleConnectionRequiredPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.NetworkUnavailable, {}, {})
}

@Preview(name = "Horarios · error recuperable", locale = "en", showBackground = true)
@Composable
private fun ScheduleErrorPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.RequestFailed, {}, {})
}
