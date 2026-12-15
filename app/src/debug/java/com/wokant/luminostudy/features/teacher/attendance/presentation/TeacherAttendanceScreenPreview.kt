package com.wokant.luminostudy.features.teacher.attendance.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.attendance.domain.TeacherAttendanceBook
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val sample = TeacherAttendanceState.Content(TeacherAttendanceBook(
    "assignment", "2026-01-01", true, listOf(TeacherAttendanceBook.Student("enrollment", "Alex", "Ejemplo", null))
))

@Preview(name = "Asistencia ES", locale = "es", showBackground = true)
@Composable private fun LightPreview() = PreviewFrame { TeacherAttendanceScreen(sample, { _, _, _ -> }, {}, {}) }

@Preview(name = "Attendance EN dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun DarkPreview() = PreviewFrame { TeacherAttendanceScreen(sample, { _, _, _ -> }, {}, {}) }

@Preview(name = "Carga", locale = "es", showBackground = true)
@Composable private fun LoadingPreview() = PreviewFrame { TeacherAttendanceScreen(TeacherAttendanceState.Loading, { _, _, _ -> }, {}, {}) }

@Preview(name = "Incierto", locale = "es", showBackground = true)
@Composable private fun UncertainPreview() = PreviewFrame { TeacherAttendanceScreen(TeacherAttendanceState.Uncertain, { _, _, _ -> }, {}, {}) }
