package com.example.mussicbrave.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

@Composable
fun SpotifyTheme(content: @Composable () -> Unit) {
    val accent = Accent.current
    val scheme = remember(accent) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.Black,
            secondary = SpotifyGreenDark,
            background = SpotifyBackground,
            onBackground = Color.White,
            surface = SpotifyBackground,
            onSurface = Color.White,
            surfaceVariant = SpotifyElevated,
            onSurfaceVariant = SpotifyTextSecondary,
            surfaceContainer = SpotifySheet,
            surfaceContainerHigh = SpotifySheet,
            surfaceContainerLow = SpotifySurface
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = SpotifyTypography,
        content = content
    )
}
