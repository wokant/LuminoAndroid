package com.wokant.luminostudy.features.guardian.news.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.content.domain.*
import com.wokant.luminostudy.features.guardian.content.presentation.*
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "News · ES", locale = "es", showBackground = true)
@Preview(name = "News · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun ContentPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.NEWS, GuardianContentUiState.Content(GuardianContentData.News("child", "year", listOf(GuardianNews("news", "Comunicado de ejemplo", "Contenido sintético", null)))), {}, {})
}
@Preview(name = "Loading", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.NEWS, GuardianContentUiState.Loading, {}, {})
}
@Preview(name = "Empty", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.NEWS, GuardianContentUiState.Empty, {}, {})
}
@Preview(name = "Error", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.NEWS, GuardianContentUiState.Error, {}, {})
}
@Preview(name = "Connection required", showBackground = true)
@Composable private fun OfflinePreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.NEWS, GuardianContentUiState.ConnectionRequired, {}, {})
}
