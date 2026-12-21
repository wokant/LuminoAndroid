package com.wokant.luminostudy.features.academic.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Decorative icon with a fixed, accessible palette and a fallback for older responses. */
@Composable
fun SubjectVisualBadge(iconKey: String?, colorKey: String?, modifier: Modifier = Modifier) {
    val icon = when (iconKey) {
        "calculator" -> Icons.Outlined.Calculate
        "flask" -> Icons.Outlined.Science
        "globe" -> Icons.Outlined.Public
        "music" -> Icons.Outlined.MusicNote
        "palette" -> Icons.Outlined.Palette
        "code" -> Icons.Outlined.Code
        "dumbbell" -> Icons.Outlined.FitnessCenter
        "leaf" -> Icons.Outlined.Eco
        "monitor" -> Icons.Outlined.DesktopWindows
        else -> Icons.Outlined.MenuBook
    }
    val colors = when (colorKey) {
        "blue" -> Color(0xFF1E40AF) to Color(0xFFDBEAFE)
        "teal" -> Color(0xFF115E59) to Color(0xFFCCFBF1)
        "violet" -> Color(0xFF5B21B6) to Color(0xFFEDE9FE)
        "amber" -> Color(0xFF92400E) to Color(0xFFFEF3C7)
        "rose" -> Color(0xFF9F1239) to Color(0xFFFFE4E6)
        "green" -> Color(0xFF166534) to Color(0xFFDCFCE7)
        "yellow" -> Color(0xFF854D0E) to Color(0xFFFEF9C3)
        "indigo" -> Color(0xFF3730A3) to Color(0xFFE0E7FF)
        else -> Color(0xFF334155) to Color(0xFFF1F5F9)
    }
    Icon(icon, contentDescription = null, tint = colors.first,
        modifier = modifier.size(40.dp).background(colors.second, RoundedCornerShape(10.dp)))
}
