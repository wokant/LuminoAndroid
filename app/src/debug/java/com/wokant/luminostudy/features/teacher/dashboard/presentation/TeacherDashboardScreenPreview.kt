package com.wokant.luminostudy.features.teacher.dashboard.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherAssignment
import com.wokant.luminostudy.features.teacher.contextselection.domain.TeacherReference
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val sample = TeacherAssignment(
    "synthetic-assignment", TeacherReference("year", "Año de ejemplo"),
    TeacherReference("class", "Curso de ejemplo"), TeacherReference("subject", "Matemáticas de ejemplo"),
)

@Preview(name = "Teacher dashboard · ES", locale = "es", showBackground = true)
@Composable
private fun TeacherDashboardLightPreview() = PreviewFrame {
    TeacherDashboardScreen(TeacherDashboardContent(sample, listOf(sample)), {}, {})
}

@Preview(name = "Teacher dashboard · EN dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun TeacherDashboardDarkPreview() = PreviewFrame {
    TeacherDashboardScreen(TeacherDashboardContent(sample, listOf(sample)), {}, {})
}
