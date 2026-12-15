package com.wokant.luminostudy.features.guardian.progress.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.progress.domain.*
import com.wokant.luminostudy.features.guardian.progress.presentation.*
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val periods = listOf(GuardianPeriod("fixture-period", "Primer período"))
private val grades = listOf(GuardianGradeSummary("fixture-period", "Primer período", "85"))
private val attendance = listOf(GuardianAttendanceSummary("PRESENT", 4))
private val content = GuardianProgressData.Progress("fixture-child", "fixture-year", grades, attendance, GuardianTaskProgress(3, 1, 0))

@Preview(name = "Guardian Progress · ES", locale = "es", showBackground = true)
@Preview(name = "Guardian Progress · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ContentPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.PROGRESS, GuardianProgressUiState.Content(content), {}, {})
}

@Preview(name = "Loading", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.PROGRESS, GuardianProgressUiState.Loading, {}, {})
}
@Preview(name = "Empty", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.PROGRESS, GuardianProgressUiState.Empty, {}, {})
}
@Preview(name = "Error", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.PROGRESS, GuardianProgressUiState.Error, {}, {})
}
@Preview(name = "Connection required", showBackground = true)
@Composable private fun ConnectionPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.PROGRESS, GuardianProgressUiState.ConnectionRequired, {}, {})
}
