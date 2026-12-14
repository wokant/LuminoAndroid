package com.wokant.luminostudy.features.student.dashboard.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.previewsupport.AcademicPreviewFixtures
import com.wokant.luminostudy.previewsupport.PreviewFrame
import androidx.compose.ui.Modifier

@Preview(name = "Dashboard · contenido · claro · ES", locale = "es", showBackground = true)
@Preview(name = "Dashboard · offline · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DashboardContentPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.Success(AcademicPreviewFixtures.dashboard), "Institución de ejemplo", {}, modifier = Modifier)
}

@Preview(name = "Dashboard · carga", locale = "es", showBackground = true)
@Composable
private fun DashboardLoadingPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.Loading, "Institución de ejemplo", {})
}

@Preview(name = "Dashboard · sin matrícula", locale = "en", showBackground = true)
@Composable
private fun DashboardEmptyPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.Empty, "Example institution", {})
}

@Preview(name = "Dashboard · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun DashboardConnectionRequiredPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.NetworkUnavailable, "Institución de ejemplo", {})
}

@Preview(name = "Dashboard · error recuperable", locale = "en", showBackground = true)
@Composable
private fun DashboardErrorPreview() = PreviewFrame {
    StudentDashboardScreen(StudentDashboardUiState.RequestFailed, "Example institution", {})
}
