package com.wokant.luminostudy.features.guardian.notifications.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.notifications.domain.GuardianPreferences

@Composable
fun GuardianNotificationsScreen(model: GuardianNotificationsViewModel, userId: String, schoolId: String, onBack: () -> Unit) {
    var preferences by remember(userId, schoolId) { mutableStateOf(false) }
    val current by model.state.collectAsState()
    val state = model.stateFor(userId, schoolId)
    LaunchedEffect(userId, schoolId, preferences) { model.load(userId, schoolId, preferences) }
    GuardianNotificationsContent(state, preferences, onBack, { preferences = !preferences },
        onRead = model::markRead, onNext = model::nextPage,
        onSave = model::save, onRetry = { model.load(userId, schoolId, preferences) })
}

@Composable
fun GuardianNotificationsContent(state: GuardianNotificationsState, preferences: Boolean, onBack: () -> Unit,
    onToggle: () -> Unit, onRead: (String) -> Unit, onNext: () -> Unit, onSave: (GuardianPreferences) -> Unit, onRetry: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Button(onClick = onBack) { Text(stringResource(R.string.guardian_academic_back)) }
            Text(stringResource(if (preferences) R.string.guardian_preferences_title else R.string.guardian_notifications_title),
                style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onToggle) { Text(stringResource(if (preferences) R.string.guardian_notifications_title else R.string.guardian_preferences_title)) }
        }
        when {
            state.loading -> item { CircularProgressIndicator() }
            state.error || state.offline -> item {
                Text(stringResource(if (state.offline) R.string.connection_required_message else R.string.guardian_progress_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
            preferences -> state.preferences?.let { value ->
                item { Text(stringResource(R.string.guardian_preferences_global_note), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item { PreferenceToggle(R.string.guardian_pref_messages, value.messagesEnabled) { onSave(value.copy(messagesEnabled = it)) } }
                item { PreferenceToggle(R.string.guardian_pref_events, value.eventsEnabled) { onSave(value.copy(eventsEnabled = it)) } }
                item { PreferenceToggle(R.string.guardian_pref_tasks, value.tasksEnabled) { onSave(value.copy(tasksEnabled = it)) } }
                item { PreferenceToggle(R.string.guardian_pref_academic, value.academicEnabled) { onSave(value.copy(academicEnabled = it)) } }
            }
            else -> {
                item { Text(stringResource(R.string.guardian_unread_count, state.count)) }
                if (state.items.isEmpty()) item { Text(stringResource(R.string.guardian_content_empty)) }
                items(state.items, key = { it.id }) { item ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(item.body)
                            if (item.readAt == null) Button(onClick = { onRead(item.id) }) { Text(stringResource(R.string.guardian_mark_read)) }
                        }
                    }
                }
                if (state.next != null) item { Button(onClick = onNext) { Text(stringResource(R.string.guardian_next_page)) } }
            }
        }
    }
}

@Composable private fun PreferenceToggle(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
