package com.wokant.luminostudy.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

private val DarkColorScheme = darkColorScheme(
    primary = LuminoColors.BrandCorporateOnDark,
    onPrimary = LuminoColors.CanvasDark,
    secondary = LuminoColors.AcademicInteractionOnDark,
    onSecondary = LuminoColors.CanvasDark,
    background = LuminoColors.CanvasDark,
    onBackground = LuminoColors.TextPrimaryDark,
    surface = LuminoColors.SurfaceDark,
    onSurface = LuminoColors.TextPrimaryDark,
    surfaceVariant = LuminoColors.SurfaceRaisedDark,
    onSurfaceVariant = LuminoColors.TextSecondaryDark,
    outline = LuminoColors.BorderControlDark,
    outlineVariant = LuminoColors.BorderDecorativeDark
)

private val LightColorScheme = lightColorScheme(
    primary = LuminoColors.BrandCorporate,
    onPrimary = LuminoColors.SurfaceLight,
    secondary = LuminoColors.BrandAcademicInteraction,
    onSecondary = LuminoColors.SurfaceLight,
    background = LuminoColors.CanvasLight,
    onBackground = LuminoColors.TextPrimaryLight,
    surface = LuminoColors.SurfaceLight,
    onSurface = LuminoColors.TextPrimaryLight,
    surfaceVariant = LuminoColors.CanvasLight,
    onSurfaceVariant = LuminoColors.TextSecondaryLight,
    outline = LuminoColors.BorderControlLight,
    outlineVariant = LuminoColors.BorderDecorativeLight
)

val LocalLuminoDarkTheme = staticCompositionLocalOf { false }

@Composable
fun LuminoStudyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLuminoDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
            typography = Typography,
            content = content
        )
    }
}
