package com.wokant.luminostudy.features.teacher.contextselection.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherAssignment
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherReference
import com.wokant.luminostudy.previewsupport.PreviewFrame
import com.wokant.luminostudy.features.teacher.dashboard.presentation.TeacherDashboardViewModel

private val assignment = TeacherAssignment(
    "synthetic-assignment",
    TeacherReference("year", "Año de ejemplo"),
    TeacherReference("class", "Curso de ejemplo"),
    TeacherReference("subject", "Matemáticas de ejemplo"),
)

@Composable
private fun TeacherContextPreview(state: TeacherContextUiState) = PreviewFrame {
    TeacherContextSelectionScreen(
        state = state, dashboardViewModel = TeacherDashboardViewModel(), institutionName = "Institución de ejemplo",
        onSelect = {}, onChangeAssignment = {}, onChangeInstitution = {}, onChangeRole = {}, onLogout = {}, onRetry = {},
    )
}

@Preview(name = "Teacher · contenido · ES", locale = "es", showBackground = true)
@Composable
private fun TeacherContentPreview() = TeacherContextPreview(TeacherContextUiState.Content(listOf(assignment)))

@Preview(name = "Teacher · selected · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun TeacherSelectedPreview() = TeacherContextPreview(TeacherContextUiState.Content(listOf(assignment), assignment.id))

@Preview(name = "Teacher · carga", locale = "es", showBackground = true)
@Composable
private fun TeacherLoadingPreview() = TeacherContextPreview(TeacherContextUiState.Loading)

@Preview(name = "Teacher · vacío", locale = "es", showBackground = true)
@Composable
private fun TeacherEmptyPreview() = TeacherContextPreview(TeacherContextUiState.Empty)

@Preview(name = "Teacher · connection", locale = "en", showBackground = true)
@Composable
private fun TeacherConnectionPreview() = TeacherContextPreview(TeacherContextUiState.ConnectionRequired)

@Preview(name = "Teacher · error", locale = "es", showBackground = true)
@Composable
private fun TeacherErrorPreview() = TeacherContextPreview(TeacherContextUiState.Error)
