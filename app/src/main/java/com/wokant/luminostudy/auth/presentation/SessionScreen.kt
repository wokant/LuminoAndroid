package com.wokant.luminostudy.auth.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wokant.luminostudy.R
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.designsystem.brand.LuminoLogo

@Composable
fun SessionScreen(user: SessionUser, viewModel: LoginViewModel) {
    val state by viewModel.state.collectAsState()
    var showLogoutAllConfirmation by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        LuminoLogo(Modifier.fillMaxWidth().height(112.dp))
        Spacer(Modifier.height(32.dp))
        Text(stringResource(R.string.session_active), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("${user.firstName} ${user.lastName}", style = MaterialTheme.typography.titleLarge)
        Text(user.email, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = viewModel::logout,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(R.string.sign_out)) }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showLogoutAllConfirmation = true },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) { Text(stringResource(R.string.sign_out_all)) }
        state.logoutMessage?.let { message ->
            Spacer(Modifier.height(12.dp))
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = viewModel::dismissLogoutMessage) { Text(stringResource(R.string.dismiss)) }
        }
    }
    if (showLogoutAllConfirmation) {
        AlertDialog(
            onDismissRequest = { showLogoutAllConfirmation = false },
            title = { Text(stringResource(R.string.sign_out_all)) },
            text = { Text(stringResource(R.string.sign_out_all_confirmation)) },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutAllConfirmation = false
                    viewModel.logoutAll()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutAllConfirmation = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}
