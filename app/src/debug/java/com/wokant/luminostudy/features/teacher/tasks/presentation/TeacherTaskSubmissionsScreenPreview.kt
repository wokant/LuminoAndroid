package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTaskSubmission
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val sample = TeacherTaskSubmission("sample", "sample", "Estudiante de ejemplo", "Respuesta de ejemplo",
    "2026-12-16T10:00:00Z", "SUBMITTED", TeacherTaskSubmission.Grade("4", "Comentario de ejemplo", "2026-12-16T10:00:00Z"))

@Preview(name = "Entregas ES", locale = "es", showBackground = true)
@Composable private fun ListPreview() = PreviewFrame { TeacherTaskSubmissionsScreen(SubmissionState.Content(listOf(sample)), null, {}, {}, {}) }

@Preview(name = "Submission EN dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun DetailPreview() = PreviewFrame { TeacherTaskSubmissionsScreen(SubmissionState.Content(listOf(sample)), sample.id, {}, {}, {}) }

@Preview(name = "Vacío", locale = "es", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame { TeacherTaskSubmissionsScreen(SubmissionState.Content(emptyList()), null, {}, {}, {}) }

@Preview(name = "Error", locale = "en", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame { TeacherTaskSubmissionsScreen(SubmissionState.Error, null, {}, {}, {}) }
