package com.wokant.luminostudy.features.teacher.studentsschedule.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherScheduleEntry
import com.wokant.luminostudy.features.teacher.studentsschedule.domain.TeacherStudent
import com.wokant.luminostudy.previewsupport.PreviewFrame

private val students = TeacherAcademicState.Students(listOf(TeacherStudent("synthetic", "Alex", "Ejemplo")))
private val schedule = TeacherAcademicState.Schedule(listOf(TeacherScheduleEntry("synthetic", 1, "1970-01-01T08:00:00.000Z", "1970-01-01T09:00:00.000Z", "Aula de ejemplo")))

@Preview(name = "Estudiantes ES", locale = "es", showBackground = true)
@Composable
private fun StudentsPreview() = PreviewFrame { TeacherAcademicScreen(students, TeacherAcademicPage.STUDENTS, {}, {}) }

@Preview(name = "Schedule EN dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun SchedulePreview() = PreviewFrame { TeacherAcademicScreen(schedule, TeacherAcademicPage.SCHEDULE, {}, {}) }

@Preview(name = "Horario vacío", locale = "es", showBackground = true)
@Composable
private fun EmptyPreview() = PreviewFrame { TeacherAcademicScreen(TeacherAcademicState.Schedule(emptyList()), TeacherAcademicPage.SCHEDULE, {}, {}) }

@Preview(name = "Carga", locale = "es", showBackground = true)
@Composable
private fun LoadingPreview() = PreviewFrame { TeacherAcademicScreen(TeacherAcademicState.Loading, TeacherAcademicPage.STUDENTS, {}, {}) }

@Preview(name = "Conexión", locale = "es", showBackground = true)
@Composable
private fun ConnectionPreview() = PreviewFrame { TeacherAcademicScreen(TeacherAcademicState.ConnectionRequired, TeacherAcademicPage.STUDENTS, {}, {}) }

@Preview(name = "Error", locale = "en", showBackground = true)
@Composable
private fun ErrorPreview() = PreviewFrame { TeacherAcademicScreen(TeacherAcademicState.Error, TeacherAcademicPage.SCHEDULE, {}, {}) }
