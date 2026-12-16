package com.wokant.luminostudy.features.guardian.tasks.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.features.guardian.content.domain.GuardianTaskGrade
import com.wokant.luminostudy.features.guardian.content.domain.GuardianTaskResult
import com.wokant.luminostudy.features.guardian.content.presentation.GuardianTaskResultScreen
import com.wokant.luminostudy.previewsupport.PreviewFrame
import kotlinx.coroutines.delay

@Preview(name = "Guardian result · ES", locale = "es", showBackground = true)
@Composable
private fun GuardianTaskResultSpanishPreview() = PreviewFrame {
    GuardianTaskResultScreen(
        scopeKey = "preview-child",
        taskId = "preview-task",
        load = {
            GuardianTaskResult("preview-task", "Proyecto de ejemplo", "Matemáticas", "5",
                GuardianTaskGrade("4", "Buen desarrollo del ejercicio."))
        },
        onBack = {},
    )
}

@Preview(name = "Guardian result · EN · dark", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun GuardianTaskResultEnglishPreview() = PreviewFrame {
    GuardianTaskResultScreen(
        scopeKey = "preview-child",
        taskId = "preview-task",
        load = {
            GuardianTaskResult("preview-task", "Sample project", "Mathematics", "5",
                GuardianTaskGrade("4", "Well developed exercise."))
        },
        onBack = {},
    )
}

@Preview(name = "Guardian result · loading", showBackground = true)
@Composable
private fun GuardianTaskResultLoadingPreview() = PreviewFrame {
    GuardianTaskResultScreen(
        scopeKey = "preview-child",
        taskId = "preview-task",
        load = {
            delay(60_000)
            error("Preview loading")
        },
        onBack = {},
    )
}

@Preview(name = "Guardian result · error", showBackground = true)
@Composable
private fun GuardianTaskResultErrorPreview() = PreviewFrame {
    GuardianTaskResultScreen(
        scopeKey = "preview-child",
        taskId = "preview-task",
        load = { error("Synthetic preview error") },
        onBack = {},
    )
}

@Preview(name = "Guardian result · grade unavailable", locale = "es", showBackground = true)
@Composable
private fun GuardianTaskResultUnavailablePreview() = PreviewFrame {
    GuardianTaskResultScreen(
        scopeKey = "preview-child",
        taskId = "preview-task",
        load = { GuardianTaskResult("preview-task", "Proyecto de ejemplo", "Matemáticas", "5", null) },
        onBack = {},
    )
}
