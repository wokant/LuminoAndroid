package com.wokant.luminostudy.features.student.subjects.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.previewsupport.AcademicPreviewFixtures
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Materias · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Materias · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SubjectsOfflinePreview() = PreviewFrame {
    StudentSubjectsScreen(
        StudentSubjectsUiState.Success(AcademicPreviewFixtures.dashboard.subjects, AcademicPreviewFixtures.snapshotStatus),
        StudentSubjectDetailUiState.Idle, {}, {}, {}, {},
    )
}

@Preview(name = "Materias · carga", locale = "en", showBackground = true)
@Composable
private fun SubjectsLoadingPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.Loading, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materias · vacío", locale = "es", showBackground = true)
@Composable
private fun SubjectsEmptyPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.Empty, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materias · conexión requerida", locale = "en", showBackground = true)
@Composable
private fun SubjectsConnectionRequiredPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.NetworkUnavailable, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materias · error recuperable", locale = "en", showBackground = true)
@Composable
private fun SubjectsErrorPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.RequestFailed, StudentSubjectDetailUiState.Idle, {}, {}, {}, {})
}

@Preview(name = "Materia · detalle", locale = "es", showBackground = true)
@Composable
private fun SubjectDetailPreview() = PreviewFrame {
    StudentSubjectsScreen(StudentSubjectsUiState.Success(emptyList()), StudentSubjectDetailUiState.Success(AcademicPreviewFixtures.subjectDetail), {}, {}, {}, {})
}
