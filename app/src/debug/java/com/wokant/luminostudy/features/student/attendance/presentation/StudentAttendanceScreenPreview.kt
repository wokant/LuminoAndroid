package com.wokant.luminostudy.features.student.attendance.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.previewsupport.AcademicPreviewFixtures
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Asistencia · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Asistencia · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun AttendanceOfflinePreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.Success(AcademicPreviewFixtures.attendance, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · carga", locale = "en", showBackground = true)
@Composable
private fun AttendanceLoadingPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.Loading(), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · vacío", locale = "es", showBackground = true)
@Composable
private fun AttendanceEmptyPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.Empty(AcademicPreviewFixtures.attendance, AcademicPreviewFixtures.snapshotStatus), onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · error de red", locale = "en", showBackground = true)
@Composable
private fun AttendanceErrorPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.RequestFailed, onPeriodSelected = {}, onRetry = {})
}

@Preview(name = "Asistencia · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun AttendanceConnectionRequiredPreview() = PreviewFrame {
    StudentAttendanceScreen(StudentAttendanceUiState.NetworkUnavailable, onPeriodSelected = {}, onRetry = {})
}
