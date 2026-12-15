package com.wokant.luminostudy.features.guardian.subjects.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubject
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Guardian materias · contenido · ES", locale = "es", showBackground = true)
@Preview(name = "Guardian subjects · content · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianSubjectsContentPreview() = PreviewFrame {
    GuardianSubjectsScreen(
        GuardianSubjectsUiState.Content(GuardianSubjectsPreviewFixtures.items),
        onBack = {}, onRetry = {},
    )
}

@Preview(name = "Guardian materias · vacío", locale = "es", showBackground = true)
@Composable
private fun GuardianSubjectsEmptyPreview() = PreviewFrame {
    GuardianSubjectsScreen(GuardianSubjectsUiState.Empty, onBack = {}, onRetry = {})
}

@Preview(name = "Guardian subjects · loading", locale = "en", showBackground = true)
@Composable
private fun GuardianSubjectsLoadingPreview() = PreviewFrame {
    GuardianSubjectsScreen(GuardianSubjectsUiState.Loading, onBack = {}, onRetry = {})
}

@Preview(name = "Guardian subjects · network error", locale = "en", showBackground = true)
@Composable
private fun GuardianSubjectsErrorPreview() = PreviewFrame {
    GuardianSubjectsScreen(GuardianSubjectsUiState.Error, onBack = {}, onRetry = {})
}

@Preview(name = "Guardian materias · requiere conexión", locale = "es", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianSubjectsConnectionPreview() = PreviewFrame {
    GuardianSubjectsScreen(GuardianSubjectsUiState.ConnectionRequired, onBack = {}, onRetry = {})
}

private object GuardianSubjectsPreviewFixtures {
    val items = listOf(
        GuardianSubject("fixture-assignment-math", "fixture-subject-math", "Matemáticas", "MAT-9"),
        GuardianSubject("fixture-assignment-science", "fixture-subject-science", "Ciencias", "SCI-9"),
    )
}
