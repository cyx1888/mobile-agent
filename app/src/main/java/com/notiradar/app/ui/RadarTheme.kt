package com.notiradar.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val light = lightColorScheme(
    primary = Color(0xFF006B59),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF9AF2D6),
    onPrimaryContainer = Color(0xFF002019),
    secondary = Color(0xFF4C635C),
    secondaryContainer = Color(0xFFD2E9DF),
    onSecondaryContainer = Color(0xFF0A2019),
    background = Color(0xFFF5FAF8),
    onBackground = Color(0xFF17201C),
    surface = Color(0xFFF5FAF8),
    onSurface = Color(0xFF17201C),
    surfaceVariant = Color(0xFFDCE5E0),
    onSurfaceVariant = Color(0xFF3E4943),
    surfaceContainerLow = Color(0xFFEEF5F1),
    surfaceContainer = Color(0xFFE9F0EC),
    surfaceContainerHigh = Color(0xFFE3EDE8),
    surfaceContainerHighest = Color(0xFFDCE8E1),
)

private val dark = darkColorScheme(
    primary = Color(0xFF76DBBE),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF005142),
    onPrimaryContainer = Color(0xFF9AF2D6),
    secondary = Color(0xFFB5CDC2),
    secondaryContainer = Color(0xFF344C43),
    onSecondaryContainer = Color(0xFFD2E9DF),
    background = Color(0xFF101716),
    onBackground = Color(0xFFDCE5DF),
    surface = Color(0xFF101716),
    onSurface = Color(0xFFDCE5DF),
    surfaceVariant = Color(0xFF3E4943),
    onSurfaceVariant = Color(0xFFBFC9C3),
    surfaceContainerLow = Color(0xFF17211D),
    surfaceContainer = Color(0xFF1B2521),
    surfaceContainerHigh = Color(0xFF25302B),
    surfaceContainerHighest = Color(0xFF303D36),
)

@Composable
internal fun RadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
}
