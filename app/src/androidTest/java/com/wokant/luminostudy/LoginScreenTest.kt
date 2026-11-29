package com.wokant.luminostudy

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.wokant.luminostudy.app.AppDependencies
import com.wokant.luminostudy.auth.presentation.LoginScreen
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import org.junit.Rule
import org.junit.Test

class LoginScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun showsLoginAndAcceptsSyntheticStudentCredentials() {
        val viewModel = AppDependencies().createLoginViewModel()
        compose.setContent { LuminoStudyTheme { LoginScreen(viewModel) } }

        compose.onNodeWithText("Acceso seguro").assertIsDisplayed()
        compose.onNodeWithText("Bienvenido de nuevo").assertIsDisplayed()
        compose.onNodeWithText("Correo electrónico").performTextInput("estudiante@lumino.test")
        compose.onNodeWithText("Contraseña").performTextInput("LuminoDemo26!")
        compose.onNodeWithText("Iniciar sesión").performClick()
        compose.onNodeWithText("Acceso de demostración correcto. No se creó una sesión.").assertIsDisplayed()
    }
}
