package com.wokant.luminostudy.features.contextselection.presentation

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.wokant.luminostudy.previewsupport.AcademicPreviewFixtures
import com.wokant.luminostudy.previewsupport.PreviewFrame
import com.wokant.luminostudy.R

@Preview(name = "Contexto · verificando acceso", locale = "es", showBackground = true)
@Composable
private fun ContextLoadingPreview() = PreviewFrame { MobileContextLoadingScreen() }

@Preview(name = "Contexto · instituciones · claro · ES", locale = "es", showBackground = true)
@Preview(name = "Contexto · instituciones · oscuro · EN", locale = "en", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun InstitutionSelectionPreview() = PreviewFrame {
    InstitutionSelectionScreen(AcademicPreviewFixtures.user, AcademicPreviewFixtures.user.memberships, {}, {})
}

@Preview(name = "Contexto · roles", locale = "en", showBackground = true)
@Composable
private fun RoleSelectionPreview() = PreviewFrame {
    RoleSelectionScreen(AcademicPreviewFixtures.user, AcademicPreviewFixtures.institution, {}, {}, {})
}

@Preview(name = "Contexto · conexión requerida", locale = "es", showBackground = true)
@Composable
private fun ContextConnectionRequiredPreview() = PreviewFrame { ConnectionRequiredScreen({}) }

@Preview(name = "Contexto · sin acceso autorizado", locale = "en", showBackground = true)
@Composable
private fun NoAuthorizedContextPreview() = PreviewFrame { NoAuthorizedContextScreen({}) }

@Preview(name = "Contexto · acceso restringido", locale = "es", showBackground = true)
@Composable
private fun ContextErrorPreview() = PreviewFrame { ContextUnavailableScreen(R.string.error_context_forbidden, retryable = true, onRetry = {}, onLogout = {}) }
