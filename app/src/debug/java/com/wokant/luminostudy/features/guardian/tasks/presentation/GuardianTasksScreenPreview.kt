package com.wokant.luminostudy.features.guardian.tasks.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.content.domain.*
import com.wokant.luminostudy.features.guardian.content.presentation.*
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Tasks · ES", locale = "es", showBackground = true)
@Preview(name = "Tasks · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun ContentPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.TASKS, GuardianContentUiState.Content(GuardianContentData.Tasks("child", "year", listOf(
        GuardianTask("task", "Actividad de ejemplo", "2026-12-14T12:00:00Z", "Matemáticas", "PENDING"),
        GuardianTask("overdue", "Ejercicio de ejemplo", "2026-12-10T12:00:00Z", "Matemáticas", "OVERDUE"),
        GuardianTask("submitted", "Lectura de ejemplo", null, "Lengua", "SUBMITTED"),
        GuardianTask("graded", "Proyecto de ejemplo", null, "Ciencias", "GRADED")
    ))), {}, {})
}
@Preview(name = "Loading", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.TASKS, GuardianContentUiState.Loading, {}, {})
}
@Preview(name = "Empty", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.TASKS, GuardianContentUiState.Empty, {}, {})
}
@Preview(name = "Error", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.TASKS, GuardianContentUiState.Error, {}, {})
}
@Preview(name = "Connection required", showBackground = true)
@Composable private fun OfflinePreview() = PreviewFrame {
    GuardianContentScreen(GuardianContentFeature.TASKS, GuardianContentUiState.ConnectionRequired, {}, {})
}
