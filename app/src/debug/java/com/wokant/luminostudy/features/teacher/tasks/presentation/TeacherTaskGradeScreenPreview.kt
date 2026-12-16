package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import com.wokant.luminostudy.previewsupport.PreviewFrame

@Preview(name = "Calificación ES", locale = "es", showBackground = true)
@Composable private fun SpanishPreview() = PreviewFrame { Column { Text("Calificar entrega"); TeacherTaskGradeForm("Estudiante de ejemplo", "4", {}, "Comentario de ejemplo", {}, false, {}) } }

@Preview(name = "Grade EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun EnglishPreview() = PreviewFrame { Column { Text("Grade submission"); TeacherTaskGradeForm("Example student", "", {}, "", {}, true, {}) } }
