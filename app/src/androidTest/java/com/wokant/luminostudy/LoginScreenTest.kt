package com.wokant.luminostudy

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.wokant.luminostudy.auth.domain.AuthRepository
import com.wokant.luminostudy.auth.domain.model.SessionUser
import com.wokant.luminostudy.auth.presentation.LoginScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.domain.model.MobileRole
import com.wokant.luminostudy.auth.domain.model.SchoolMembership
import com.wokant.luminostudy.ui.theme.LuminoStudyTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.Test

class LoginScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsRealLoginFieldsAndDoesNotExposeDemoCredentials() {
        val viewModel = LoginViewModel(FakeAuthRepository())
        compose.setContent { LuminoStudyTheme { LoginScreen(viewModel) } }
        compose.onNodeWithText("ACCESO SEGURO").assertIsDisplayed()
        compose.onNodeWithText("Bienvenido de nuevo").assertIsDisplayed()
        compose.onNodeWithText("Correo electrónico").assertIsDisplayed()
        compose.onNodeWithText("Contraseña").assertIsDisplayed()
        compose.onNodeWithText("estudiante@lumino.test").assertDoesNotExist()
        compose.onNodeWithText("LuminoDemo26!").assertDoesNotExist()
    }

    private class FakeAuthRepository : AuthRepository {
        private val mutableSession = MutableStateFlow<SessionUser?>(null)
        override val session: StateFlow<SessionUser?> = mutableSession
        override suspend fun login(email: String, password: String) = SessionUser(
            "user", email, "Synthetic", "Student", setOf(MobileRole.STUDENT),
            listOf(SchoolMembership("school", "Synthetic school"))
        ).also { mutableSession.value = it }
        override suspend fun restoreSession(): SessionUser? = null
        override suspend fun logout(): Boolean { mutableSession.value = null; return true }
        override suspend fun logoutAll(): Boolean { mutableSession.value = null; return true }
    }
}
