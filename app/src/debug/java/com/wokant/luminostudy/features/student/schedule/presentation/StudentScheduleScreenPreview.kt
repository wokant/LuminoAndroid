package com.wokant.luminostudy.features.student.schedule.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.previewsupport.AcademicPreviewFixtures
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Horarios · contenido offline", locale = "es", showBackground = true)
@Preview(name = "Horarios · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ScheduleOfflinePreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.Success(AcademicPreviewFixtures.dashboard.schedule, AcademicPreviewFixtures.snapshotStatus), {}, {})
}

@Preview(name = "Horarios · carga", locale = "es", showBackground = true)
@Composable
private fun ScheduleLoadingPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.Loading, {}, {})
}

@Preview(name = "Horarios · vacío", locale = "en", showBackground = true)
@Composable
private fun ScheduleEmptyPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.Empty, {}, {})
}

@Preview(name = "Horarios · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun ScheduleConnectionRequiredPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.NetworkUnavailable, {}, {})
}

@Preview(name = "Horarios · error recuperable", locale = "en", showBackground = true)
@Composable
private fun ScheduleErrorPreview() = PreviewFrame {
    StudentScheduleScreen(StudentScheduleUiState.RequestFailed, {}, {})
}
