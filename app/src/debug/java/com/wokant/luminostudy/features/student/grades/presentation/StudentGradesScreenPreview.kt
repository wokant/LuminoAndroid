package com.wokant.luminostudy.features.student.grades.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.previewsupport.AcademicPreviewFixtures
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Calificaciones · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Calificaciones · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GradesOfflinePreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.Success(AcademicPreviewFixtures.grades, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · carga", locale = "en", showBackground = true)
@Composable
private fun GradesLoadingPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.Loading, onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · vacío", locale = "es", showBackground = true)
@Composable
private fun GradesEmptyPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.Empty(AcademicPreviewFixtures.grades, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · error de red", locale = "en", showBackground = true)
@Composable
private fun GradesErrorPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.RequestFailed, onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Calificaciones · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun GradesConnectionRequiredPreview() = PreviewFrame {
    StudentGradesScreen(StudentGradesUiState.NetworkUnavailable, onPeriodSelected = {}, onRetry = {})
}
