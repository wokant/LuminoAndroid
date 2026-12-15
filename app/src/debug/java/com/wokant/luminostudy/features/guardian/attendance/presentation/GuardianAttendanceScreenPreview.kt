package com.wokant.luminostudy.features.guardian.attendance.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.progress.domain.*
import com.wokant.luminostudy.features.guardian.progress.presentation.*
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val periods = listOf(GuardianPeriod("fixture-period", "Primer período"))
private val grades = listOf(GuardianGradeSummary("fixture-period", "Primer período", "85"))
private val attendance = listOf(GuardianAttendanceSummary("PRESENT", 4))
private val content = GuardianProgressData.Attendance("fixture-child", "fixture-year", periods, listOf(GuardianAttendanceItem("fixture-attendance", "2026-12-14", "PRESENT", "Matemáticas")), attendance)

@Preview(name = "Guardian Attendance · ES", locale = "es", showBackground = true)
@Preview(name = "Guardian Attendance · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ContentPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.ATTENDANCE, GuardianProgressUiState.Content(content), {}, {})
}

@Preview(name = "Loading", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.ATTENDANCE, GuardianProgressUiState.Loading, {}, {})
}
@Preview(name = "Empty", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.ATTENDANCE, GuardianProgressUiState.Empty, {}, {})
}
@Preview(name = "Error", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.ATTENDANCE, GuardianProgressUiState.Error, {}, {})
}
@Preview(name = "Connection required", showBackground = true)
@Composable private fun ConnectionPreview() = PreviewFrame {
    GuardianProgressScreen(GuardianProgressFeature.ATTENDANCE, GuardianProgressUiState.ConnectionRequired, {}, {})
}
