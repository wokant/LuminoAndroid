package com.wokant.luminostudy.app

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.wokant.luminostudy.auth.presentation.LoginScreen
import com.wokant.luminostudy.ui.splash.SplashScreen
import kotlinx.coroutines.delay

private enum class AppDestination { Splash, Login }

@Composable
fun LuminoStudyApp() {
    val dependencies = remember { AppDependencies() }
    val loginViewModel = remember { dependencies.createLoginViewModel() }
    var destination by remember { mutableStateOf(AppDestination.Splash) }

    LaunchedEffect(Unit) {
        delay(1_100)
        destination = AppDestination.Login
    }

    Crossfade(targetState = destination, label = "app destination") { current ->
        when (current) {
            AppDestination.Splash -> SplashScreen()
            AppDestination.Login -> LoginScreen(loginViewModel)
        }
    }
}
