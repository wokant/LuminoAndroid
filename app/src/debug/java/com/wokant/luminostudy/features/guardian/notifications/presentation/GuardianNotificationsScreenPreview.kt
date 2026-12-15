package com.wokant.luminostudy.features.guardian.notifications.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.notifications.domain.*
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val sample = GuardianNotificationsState(items = listOf(GuardianNotification("example", "ACADEMIC",
    "Aviso de ejemplo", "Contenido sintético", "2026-12-15", null)), count = 1)

@Preview(name = "Notificaciones · ES", locale = "es", showBackground = true)
@Preview(name = "Notifications · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun InboxPreview() = PreviewFrame {
    GuardianNotificationsContent(sample, false, {}, {}, {}, {}, {}, {})
}
@Preview(name = "Preferences", showBackground = true)
@Composable private fun PreferencesPreview() = PreviewFrame {
    GuardianNotificationsContent(GuardianNotificationsState(preferences = GuardianPreferences(true, true, false, true)), true, {}, {}, {}, {}, {}, {})
}
@Preview(name = "Empty", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame {
    GuardianNotificationsContent(GuardianNotificationsState(), false, {}, {}, {}, {}, {}, {})
}
@Preview(name = "Loading", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame {
    GuardianNotificationsContent(GuardianNotificationsState(loading = true), false, {}, {}, {}, {}, {}, {})
}
@Preview(name = "Offline", showBackground = true)
@Composable private fun OfflinePreview() = PreviewFrame {
    GuardianNotificationsContent(GuardianNotificationsState(offline = true), false, {}, {}, {}, {}, {}, {})
}
