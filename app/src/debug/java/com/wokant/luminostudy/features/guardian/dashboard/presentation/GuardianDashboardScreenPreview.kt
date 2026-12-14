package com.wokant.luminostudy.features.guardian.dashboard.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardAcademicYear
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardClassroom
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardEnrollment
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardPeriodSummary
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianDashboardStudent
import com.wokant.luminostudy.features.guardian.dashboard.domain.GuardianMobileDashboard
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Guardian · dashboard · ES · claro", locale = "es", showBackground = true)
@Preview(name = "Guardian · dashboard · EN · oscuro", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianDashboardContentPreview() = PreviewFrame {
    val isEnglish = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "en"
    GuardianDashboardScreen(
        institutionName = if (isEnglish) "Example institution" else "Institución de ejemplo",
        state = GuardianDashboardUiState.Content(
            if (isEnglish) GuardianDashboardPreviewFixtures.dashboardEnglish else GuardianDashboardPreviewFixtures.dashboard
        ),
        onChangeChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · dashboard vacío", locale = "es", showBackground = true)
@Composable
private fun GuardianDashboardEmptyPreview() = PreviewFrame {
    GuardianDashboardScreen(
        institutionName = "Institución de ejemplo",
        state = GuardianDashboardUiState.Empty(GuardianDashboardPreviewFixtures.empty),
        onChangeChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · dashboard carga", locale = "en", showBackground = true)
@Composable
private fun GuardianDashboardLoadingPreview() = PreviewFrame {
    GuardianDashboardScreen(
        institutionName = "Example institution", state = GuardianDashboardUiState.Loading,
        onChangeChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · dashboard error", locale = "en", showBackground = true)
@Composable
private fun GuardianDashboardErrorPreview() = PreviewFrame {
    GuardianDashboardScreen(
        institutionName = "Example institution", state = GuardianDashboardUiState.Error,
        onChangeChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Guardian · dashboard conexión requerida", locale = "es", showBackground = true)
@Composable
private fun GuardianDashboardConnectionPreview() = PreviewFrame {
    GuardianDashboardScreen(
        institutionName = "Institución de ejemplo", state = GuardianDashboardUiState.ConnectionRequired,
        onChangeChild = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

private object GuardianDashboardPreviewFixtures {
    val dashboard = GuardianMobileDashboard(
        student = GuardianDashboardStudent("synthetic-child", "Alex", "Estudiante"),
        enrollment = GuardianDashboardEnrollment(
            academicYear = GuardianDashboardAcademicYear("synthetic-year", "2026", true),
            classroom = GuardianDashboardClassroom("9A", "Noveno"),
        ),
        summary = listOf(
            GuardianDashboardPeriodSummary("synthetic-period-1", "Primer periodo", "90.00"),
            GuardianDashboardPeriodSummary("synthetic-period-2", "Segundo periodo", "84.00"),
        ),
    )
    val empty = dashboard.copy(enrollment = null, summary = emptyList())

    val dashboardEnglish = dashboard.copy(
        student = GuardianDashboardStudent("synthetic-child-en", "Alex", "Student"),
        enrollment = GuardianDashboardEnrollment(
            academicYear = GuardianDashboardAcademicYear("synthetic-year-en", "2026", true),
            classroom = GuardianDashboardClassroom("9A", "Ninth grade"),
        ),
        summary = listOf(
            GuardianDashboardPeriodSummary("synthetic-period-en-1", "Term 1", "90.00"),
            GuardianDashboardPeriodSummary("synthetic-period-en-2", "Term 2", "84.00"),
        ),
    )
}
