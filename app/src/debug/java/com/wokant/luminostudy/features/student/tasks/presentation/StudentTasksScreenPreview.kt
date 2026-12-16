package com.wokant.luminostudy.features.student.tasks.presentation

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.student.tasks.domain.StudentTaskSummary
import com.wokant.luminostudy.previewsupport.PreviewFrame
import java.util.Locale

@Composable
private fun LocalizedStudentTasksPreview(language: String) {
    val context = LocalContext.current
    val configuration = remember(context, language) {
        Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
    }
    val localized = remember(context, configuration) { context.createConfigurationContext(configuration) }
    CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides configuration) {
        PreviewFrame {
            val english = language == "en"
            StudentTasksScreen(StudentTasksUiState.Content(listOf(StudentTaskSummary("sample",
                if (english) "Sample activity" else "Actividad de ejemplo", null,
                if (english) "Mathematics" else "Matemáticas", "PENDING"))), emptyList(), null, {}, {})
        }
    }
}

@Preview(name = "Student tasks ES", locale = "es", showBackground = true)
@Composable private fun SpanishPreview() = LocalizedStudentTasksPreview("es")

@Preview(name = "Student tasks EN dark", locale = "en", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun EnglishDarkPreview() = LocalizedStudentTasksPreview("en")

@Preview(name = "Student detail ES", locale = "es", showBackground = true)
@Composable private fun SpanishDetailPreview() = PreviewFrame {
    StudentTaskDetailScreen(StudentTaskDetailState.Content(com.wokant.luminostudy.features.student.tasks.domain.StudentTaskDetail(
        "sample", "Actividad de ejemplo", "Instrucciones de ejemplo", null, "Matemáticas", "PENDING", false)), {}, {})
}

@Preview(name = "Student detail EN dark", locale = "en", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun EnglishDetailPreview() {
    val context = LocalContext.current
    val configuration = remember(context) { Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) } }
    val localized = remember(context, configuration) { context.createConfigurationContext(configuration) }
    CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides configuration) {
        PreviewFrame {
            StudentTaskDetailScreen(StudentTaskDetailState.Content(com.wokant.luminostudy.features.student.tasks.domain.StudentTaskDetail(
                "sample", "Sample activity", "Sample instructions", null, "Mathematics", "PENDING", false)), {}, {})
        }
    }
}

@Preview(name = "Student results ES", locale = "es", showBackground = true)
@Composable private fun SpanishResultsPreview() = PreviewFrame {
    StudentTaskDetailScreen(StudentTaskDetailState.Content(com.wokant.luminostudy.features.student.tasks.domain.StudentTaskDetail(
        "sample", "Actividad de ejemplo", "Instrucciones de ejemplo", null, "Matemáticas", "GRADED", false)), {}, {},
        result = StudentTaskResultState.Content(com.wokant.luminostudy.features.student.tasks.domain.StudentTaskResult(
            "sample", "GRADED", com.wokant.luminostudy.features.student.tasks.domain.StudentTaskResult.Submission(
                "Respuesta de ejemplo", "2026-01-01T12:00:00Z",
                com.wokant.luminostudy.features.student.tasks.domain.StudentTaskResult.Grade("4.0", "Retroalimentación de ejemplo")))))
}

@Preview(name = "Student results EN dark", locale = "en", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable private fun EnglishResultsPreview() {
    val context = LocalContext.current
    val configuration = remember(context) { Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) } }
    val localized = remember(context, configuration) { context.createConfigurationContext(configuration) }
    CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides configuration) {
        PreviewFrame {
            StudentTaskDetailScreen(StudentTaskDetailState.Content(com.wokant.luminostudy.features.student.tasks.domain.StudentTaskDetail(
                "sample", "Sample activity", "Sample instructions", null, "Mathematics", "GRADED", false)), {}, {},
                result = StudentTaskResultState.Content(com.wokant.luminostudy.features.student.tasks.domain.StudentTaskResult(
                    "sample", "GRADED", com.wokant.luminostudy.features.student.tasks.domain.StudentTaskResult.Submission(
                        "Sample answer", "2026-01-01T12:00:00Z",
                        com.wokant.luminostudy.features.student.tasks.domain.StudentTaskResult.Grade("4.0", "Sample feedback")))))
        }
    }
}
