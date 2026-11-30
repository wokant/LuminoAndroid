package com.wokant.luminostudy.auth.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.wokant.luminostudy.R

enum class LogoutUiMessage(val messageRes: Int, val isError: Boolean) {
    REVOCATION_PENDING(R.string.logout_revocation_pending, false),
    SESSION_PRESERVED(R.string.logout_session_preserved, true),
    REMOTE_REVOCATION_UNAVAILABLE(R.string.logout_remote_revocation_unavailable, true),
    LOGOUT_ALL_UNCONFIRMED(R.string.logout_all_unconfirmed, false)
}

@Composable
fun LogoutNotice(message: LogoutUiMessage, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(message.messageRes),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (message.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium
    )
}
