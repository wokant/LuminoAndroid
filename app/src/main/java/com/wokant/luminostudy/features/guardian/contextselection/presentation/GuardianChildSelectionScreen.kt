package com.wokant.luminostudy.features.guardian.contextselection.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild

@Composable
fun GuardianChildSelectionScreen(
    viewModel: GuardianContextViewModel,
    activeUserId: String,
    activeSchoolId: String,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    onLogout: () -> Unit,
    onRetry: () -> Unit,
) {
    val currentState by viewModel.state.collectAsState()
    val state = if (viewModel.stateFor(activeUserId, activeSchoolId) == GuardianContextUiState.Hidden) {
        GuardianContextUiState.Hidden
    } else currentState
    GuardianChildSelectionScreen(
        state = state,
        onSelectChild = viewModel::selectChild,
        onChangeInstitution = onChangeInstitution,
        onChangeRole = onChangeRole,
        onLogout = onLogout,
        onRetry = onRetry,
    )
}

@Composable
fun GuardianChildSelectionScreen(
    state: GuardianContextUiState,
    onSelectChild: (GuardianChild) -> Unit,
    onChangeInstitution: () -> Unit,
    onChangeRole: () -> Unit,
    onLogout: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp).testTag("guardianChildSelection"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(stringResource(R.string.guardian_select_child_title), style = MaterialTheme.typography.headlineSmall)
        when (val current = state) {
            GuardianContextUiState.Hidden, GuardianContextUiState.Loading -> {
                CircularProgressIndicator()
                Text(stringResource(R.string.guardian_context_loading))
            }
            is GuardianContextUiState.Content -> {
                Text(current.context.schoolName, style = MaterialTheme.typography.titleMedium)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(current.context.children, key = GuardianChild::studentId) { child ->
                        val selected = current.selectedChildId == child.studentId
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag("guardian-child-${child.studentId}"),
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                            onClick = { onSelectChild(child) },
                        ) {
                            Text(child.displayName, Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                if (current.selectedChildId != null) {
                    Text(stringResource(R.string.guardian_child_selected), color = MaterialTheme.colorScheme.primary)
                }
            }
            GuardianContextUiState.Empty -> Text(stringResource(R.string.guardian_no_children))
            GuardianContextUiState.ConnectionRequired -> {
                Text(stringResource(R.string.connection_required_message))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry_connection)) }
            }
            GuardianContextUiState.Error -> {
                Text(stringResource(R.string.guardian_context_error))
                Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
            }
        }
        Button(onClick = onChangeInstitution) { Text(stringResource(R.string.change_institution)) }
        Button(onClick = onChangeRole) { Text(stringResource(R.string.change_profile)) }
        Button(onClick = onLogout) { Text(stringResource(R.string.sign_out)) }
    }
}
