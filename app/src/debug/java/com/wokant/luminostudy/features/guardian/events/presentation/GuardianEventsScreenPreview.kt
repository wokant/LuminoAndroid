package com.wokant.luminostudy.features.guardian.events.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.content.domain.*
import com.wokant.luminostudy.features.guardian.content.presentation.*
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Events · ES", locale = "es", showBackground = true)
@Preview(name = "Events · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun ContentPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.EVENTS, GuardianContentUiState.Content(GuardianContentData.Events("child", "year", listOf(GuardianEvent("event", "Evento de ejemplo", null, "2026-12-15T12:00:00Z", "2026-12-15T13:00:00Z", null)))), {}, {})
}
@Preview(name = "Loading", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.EVENTS, GuardianContentUiState.Loading, {}, {})
}
@Preview(name = "Empty", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.EVENTS, GuardianContentUiState.Empty, {}, {})
}
@Preview(name = "Error", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.EVENTS, GuardianContentUiState.Error, {}, {})
}
@Preview(name = "Connection required", showBackground = true)
@Composable private fun OfflinePreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.EVENTS, GuardianContentUiState.ConnectionRequired, {}, {})
}
