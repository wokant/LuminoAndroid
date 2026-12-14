package com.wokant.luminostudy.features.student.shared.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wokant.luminostudy.R
import com.wokant.luminostudy.studentdashboard.domain.AcademicSnapshotStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun OfflineSnapshotStatusLabel(status: AcademicSnapshotStatus, modifier: Modifier = Modifier) {
    if (!status.offline && !status.stale) return
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val updated = status.lastUpdatedEpochMillis?.let { timestamp ->
        runCatching {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                .withLocale(locale)
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(timestamp))
        }.getOrNull()
    }
    val text = when {
        updated != null && status.stale -> stringResource(R.string.offline_data_stale_updated, updated)
        updated != null -> stringResource(R.string.offline_data_updated, updated)
        status.stale -> stringResource(R.string.offline_data_stale)
        else -> stringResource(R.string.offline_data_available)
    }
    Text(text, modifier = modifier.testTag("offline-snapshot-status"), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
