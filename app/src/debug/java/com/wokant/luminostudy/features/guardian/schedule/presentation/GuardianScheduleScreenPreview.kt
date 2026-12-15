package com.wokant.luminostudy.features.guardian.schedule.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.schedule.domain.GuardianScheduleEntry
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Guardian horario · contenido · ES", locale = "es", showBackground = true)
@Preview(name = "Guardian schedule · content · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianScheduleContentPreview() = PreviewFrame {
    GuardianScheduleScreen(GuardianScheduleUiState.Content(GuardianSchedulePreviewFixtures.entries), onBack = {}, onRetry = {})
}

@Preview(name = "Guardian horario · vacío", locale = "es", showBackground = true)
@Composable
private fun GuardianScheduleEmptyPreview() = PreviewFrame {
    GuardianScheduleScreen(GuardianScheduleUiState.Empty, onBack = {}, onRetry = {})
}

@Preview(name = "Guardian schedule · loading", locale = "en", showBackground = true)
@Composable
private fun GuardianScheduleLoadingPreview() = PreviewFrame {
    GuardianScheduleScreen(GuardianScheduleUiState.Loading, onBack = {}, onRetry = {})
}

@Preview(name = "Guardian schedule · network error", locale = "en", showBackground = true)
@Composable
private fun GuardianScheduleErrorPreview() = PreviewFrame {
    GuardianScheduleScreen(GuardianScheduleUiState.Error, onBack = {}, onRetry = {})
}

@Preview(name = "Guardian horario · requiere conexión", locale = "es", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianScheduleConnectionPreview() = PreviewFrame {
    GuardianScheduleScreen(GuardianScheduleUiState.ConnectionRequired, onBack = {}, onRetry = {})
}

private object GuardianSchedulePreviewFixtures {
    val entries = listOf(
        GuardianScheduleEntry("fixture-schedule-1", "fixture-assignment-math", 1, "1970-01-01T08:00:00.000Z", "1970-01-01T08:45:00.000Z", "Aula 9A", "Matemáticas"),
        GuardianScheduleEntry("fixture-schedule-2", "fixture-assignment-science", 3, "1970-01-01T09:00:00.000Z", "1970-01-01T09:45:00.000Z", null, "Ciencias"),
    )
}
