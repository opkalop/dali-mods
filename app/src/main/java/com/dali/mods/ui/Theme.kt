package com.dali.mods.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DaliColors = darkColorScheme(
    primary = Color(0xFF7C5CFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2A2350),
    onPrimaryContainer = Color(0xFFE7E0FF),
    secondary = Color(0xFF35E0A1),
    onSecondary = Color(0xFF04271A),
    background = Color(0xFF0B0D14),
    onBackground = Color(0xFFEDEFF7),
    surface = Color(0xFF151925),
    onSurface = Color(0xFFEDEFF7),
    surfaceVariant = Color(0xFF1E2434),
    onSurfaceVariant = Color(0xFFB4BACB),
    error = Color(0xFFFF6B6B),
)

@Composable
fun DaliTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DaliColors, content = content)
}
