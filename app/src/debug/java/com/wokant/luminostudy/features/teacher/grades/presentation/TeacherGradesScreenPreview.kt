package com.wokant.luminostudy.features.teacher.grades.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.grades.domain.TeacherGradebook
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val sample = TeacherGradebook("assignment",
    listOf(TeacherGradebook.Period("period", "Periodo de ejemplo", false)),
    listOf(TeacherGradebook.Assessment("assessment", "Evaluación de ejemplo", "period", "5", "0", "5")),
    listOf(TeacherGradebook.Student("enrollment", "Alex", "Ejemplo", emptyList())))

@Preview(name = "Calificaciones ES", locale = "es", showBackground = true)
@Composable private fun ContentPreview() = PreviewFrame { TeacherGradesScreen(TeacherGradesState.Content(sample), { _, _, _, _, _ -> }, {}, {}) }

@Preview(name = "Grades EN dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun DarkPreview() = PreviewFrame { TeacherGradesScreen(TeacherGradesState.Content(sample), { _, _, _, _, _ -> }, {}, {}) }

@Preview(name = "Resultado incierto", locale = "es", showBackground = true)
@Composable private fun UncertainPreview() = PreviewFrame { TeacherGradesScreen(TeacherGradesState.Uncertain(null), { _, _, _, _, _ -> }, {}, {}) }

@Preview(name = "Carga", locale = "es", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame { TeacherGradesScreen(TeacherGradesState.Loading, { _, _, _, _, _ -> }, {}, {}) }

@Preview(name = "Error", locale = "en", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame { TeacherGradesScreen(TeacherGradesState.Error, { _, _, _, _, _ -> }, {}, {}) }
