package com.wokant.luminostudy.features.guardian.subjects.presentation

import com.wokant.luminostudy.features.academic.presentation.SubjectVisualBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubject

@Composable
fun GuardianSubjectsScreen(
    state: GuardianSubjectsUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenSubject: (GuardianSubject) -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(24.dp).testTag("guardianSubjects"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Button(onClick = onBack) { Text(stringResource(R.string.guardian_academic_back)) }
            Text(stringResource(R.string.guardian_subjects_title), style = MaterialTheme.typography.headlineSmall)
        }
        when (state) {
            GuardianSubjectsUiState.Hidden, GuardianSubjectsUiState.Loading -> item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.guardian_academic_loading), modifier = Modifier.testTag("guardianSubjectsLoading"))
                }
            }
            GuardianSubjectsUiState.Empty -> item { Text(stringResource(R.string.guardian_subjects_empty), modifier = Modifier.testTag("guardianSubjectsEmpty")) }
            GuardianSubjectsUiState.ConnectionRequired -> item {
                Text(stringResource(R.string.connection_required_message), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, modifier = Modifier.testTag("guardianSubjectsRetry")) { Text(stringResource(R.string.retry_connection)) }
            }
            GuardianSubjectsUiState.Error -> item {
                Text(stringResource(R.string.guardian_subjects_error), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, modifier = Modifier.testTag("guardianSubjectsRetry")) { Text(stringResource(R.string.retry)) }
            }
            is GuardianSubjectsUiState.Content -> items(state.items, key = GuardianSubject::assignmentId) { subject ->
                Card(Modifier.fillMaxWidth().clickable { onOpenSubject(subject) }.testTag("guardianSubject-${subject.assignmentId}")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubjectVisualBadge(subject.iconKey, subject.colorKey)
                            Text(subject.name, style = MaterialTheme.typography.titleMedium)
                        subject.code?.takeIf(String::isNotBlank)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}
