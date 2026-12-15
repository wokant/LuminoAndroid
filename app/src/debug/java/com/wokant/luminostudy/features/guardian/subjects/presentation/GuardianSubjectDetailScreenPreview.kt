package com.wokant.luminostudy.features.guardian.subjects.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectDetail
import com.wokant.luminostudy.features.guardian.subjects.domain.GuardianSubjectSchedule
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Guardian materia · detalle · ES", locale = "es", showBackground = true)
@Preview(name = "Guardian subject · detail · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianSubjectDetailContentPreview() = PreviewFrame {
    GuardianSubjectDetailScreen(GuardianSubjectDetailUiState.Content(GuardianSubjectDetailPreviewFixtures.withSchedule), {}, {})
}

@Preview(name = "Guardian subject detail · loading", locale = "en", showBackground = true)
@Composable
private fun GuardianSubjectDetailLoadingPreview() = PreviewFrame {
    GuardianSubjectDetailScreen(GuardianSubjectDetailUiState.Loading, {}, {})
}

@Preview(name = "Guardian subject detail · no schedule", locale = "es", showBackground = true)
@Composable
private fun GuardianSubjectDetailEmptySchedulePreview() = PreviewFrame {
    GuardianSubjectDetailScreen(GuardianSubjectDetailUiState.EmptySchedule(GuardianSubjectDetailPreviewFixtures.withoutSchedule), {}, {})
}

@Preview(name = "Guardian subject detail · error", locale = "en", showBackground = true)
@Composable
private fun GuardianSubjectDetailErrorPreview() = PreviewFrame {
    GuardianSubjectDetailScreen(GuardianSubjectDetailUiState.Error, {}, {})
}

@Preview(name = "Guardian subject detail · connection required · dark", locale = "es", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianSubjectDetailConnectionPreview() = PreviewFrame {
    GuardianSubjectDetailScreen(GuardianSubjectDetailUiState.ConnectionRequired, {}, {})
}

private object GuardianSubjectDetailPreviewFixtures {
    val withSchedule = GuardianSubjectDetail(
        "fixture-assignment-math", "fixture-subject-math", "Matemáticas", "MAT-9",
        listOf(GuardianSubjectSchedule(1, "1970-01-01T08:00:00.000Z", "1970-01-01T08:45:00.000Z", "Aula 9A")),
    )
    val withoutSchedule = withSchedule.copy(schedule = emptyList())
}
