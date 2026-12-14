package com.wokant.luminostudy.features.guardian.contextselection.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianChild
import com.wokant.luminostudy.features.guardian.contextselection.domain.GuardianMobileContext
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Guardian · selección · ES · claro", locale = "es", showBackground = true)
@Composable
private fun GuardianChildSelectionSpanishLightPreview() = PreviewFrame {
    GuardianChildSelectionScreen(
        state = GuardianContextUiState.Content(
            GuardianMobileContext("synthetic-school", "Institución de ejemplo", GuardianPreviewRepository.loadPreviewChildren()),
            selectedChildId = "synthetic-child-1",
        ),
        onSelectChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · selección · EN · oscuro", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianChildSelectionEnglishDarkPreview() = PreviewFrame {
    GuardianChildSelectionScreen(
        state = GuardianContextUiState.Content(
            GuardianMobileContext("synthetic-school", "Example institution", GuardianPreviewRepository.loadPreviewChildren()),
        ),
        onSelectChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · hijos vacíos · EN · oscuro", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianChildSelectionEmptyDarkPreview() = PreviewFrame {
    GuardianChildSelectionScreen(
        state = GuardianContextUiState.Empty,
        onSelectChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun GuardianChildSelectionConnectionPreview() = PreviewFrame {
    GuardianChildSelectionScreen(
        state = GuardianContextUiState.ConnectionRequired,
        onSelectChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · carga", locale = "es", showBackground = true)
@Composable
private fun GuardianChildSelectionLoadingPreview() = PreviewFrame {
    GuardianChildSelectionScreen(
        state = GuardianContextUiState.Loading,
        onSelectChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · error", locale = "en", showBackground = true)
@Composable
private fun GuardianChildSelectionErrorPreview() = PreviewFrame {
    GuardianChildSelectionScreen(
        state = GuardianContextUiState.Error,
        onSelectChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

private object GuardianPreviewRepository {
    fun loadPreviewChildren() = listOf(
        GuardianChild("synthetic-child-1", "Alex", "Estudiante"),
        GuardianChild("synthetic-child-2", "Sam", "Estudiante"),
    )
}
