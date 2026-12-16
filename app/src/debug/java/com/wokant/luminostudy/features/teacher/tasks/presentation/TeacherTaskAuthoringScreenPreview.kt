package com.wokant.luminostudy.features.teacher.tasks.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.tasks.domain.*
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val options = TeacherTaskOptions(listOf(TeacherTaskOptions.Period("period", "Periodo de ejemplo", false)),
    listOf(TeacherTaskOptions.Scale("scale", "Escala de ejemplo", "0", "5")))

@Preview(name = "Autoría · ES", locale = "es", showBackground = true)
@Composable private fun AuthoringPreview() = PreviewFrame { TeacherTaskFormPreview(AuthoringState.Editing(options, null)) }

@Preview(name = "Authoring · EN dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun DarkPreview() = PreviewFrame { TeacherTaskFormPreview(AuthoringState.Editing(options, null)) }
