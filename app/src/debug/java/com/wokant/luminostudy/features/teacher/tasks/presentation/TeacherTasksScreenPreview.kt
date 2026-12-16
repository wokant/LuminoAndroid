package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.tasks.domain.TeacherTask
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val sample = TeacherTask("sample", "Tarea de ejemplo", "Instrucciones de ejemplo", "2026-12-20T15:30:00.000Z",
    "5", "PUBLISHED", "2026-12-16", "Periodo de ejemplo", "Matemáticas", "Curso de ejemplo", 2)

@Preview(name = "Tareas ES", locale = "es", showBackground = true)
@Composable private fun ListPreview() = PreviewFrame { TeacherTasksScreen(TeacherTasksState.ListContent(listOf(sample)), null, {}, {}, {}) }

@Preview(name = "Task EN dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun DetailPreview() = PreviewFrame { TeacherTasksScreen(TeacherTasksState.Detail(sample), sample.id, {}, {}, {}) }

@Preview(name = "Carga", locale = "es", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame { TeacherTasksScreen(TeacherTasksState.Loading, null, {}, {}, {}) }

@Preview(name = "Vacío", locale = "es", showBackground = true)
@Composable private fun EmptyPreview() = PreviewFrame { TeacherTasksScreen(TeacherTasksState.ListContent(emptyList()), null, {}, {}, {}) }

@Preview(name = "Error", locale = "en", showBackground = true)
@Composable private fun ErrorPreview() = PreviewFrame { TeacherTasksScreen(TeacherTasksState.Error, null, {}, {}, {}) }
