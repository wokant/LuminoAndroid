package com.wokant.luminostudy.app

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.wokant.luminostudy.auth.presentation.LoginScreen
import com.wokant.luminostudy.auth.presentation.LoginViewModel
import com.wokant.luminostudy.auth.presentation.SessionScreen
import com.wokant.luminostudy.ui.splash.SplashScreen
import kotlinx.coroutines.delay

private enum class AppDestination { Splash, Login, Session }

@Composable
fun LuminoStudyApp(viewModel: LoginViewModel) {
    val state by viewModel.state.collectAsState()
    val user by viewModel.session.collectAsState()
    var splashDurationElapsed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1_000)
        splashDurationElapsed = true
    }
    val destination = when {
        !state.isInitialized || !splashDurationElapsed -> AppDestination.Splash
        user != null -> AppDestination.Session
        else -> AppDestination.Login
    }
    Crossfade(targetState = destination, label = "app destination") { current ->
        when (current) {
            AppDestination.Splash -> SplashScreen()
            AppDestination.Login -> LoginScreen(viewModel)
            AppDestination.Session -> user?.let { SessionScreen(it, viewModel) } ?: LoginScreen(viewModel)
        }
    }
}
