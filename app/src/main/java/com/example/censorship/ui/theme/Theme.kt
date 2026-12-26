package com.example.censorship.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PebbleLightColorScheme = lightColorScheme(
    primary = PebbleForest,
    onPrimary = Color.White,
    primaryContainer = PebbleMint,
    onPrimaryContainer = PebbleForest,
    secondary = PebbleViolet,
    onSecondary = Color.White,
    secondaryContainer = PebbleLilac,
    onSecondaryContainer = PebbleViolet,
    tertiary = PebbleAmber,
    onTertiary = Color.White,
    tertiaryContainer = PebblePeach,
    onTertiaryContainer = PebbleAmber,
    background = PebbleBg,
    onBackground = PebbleText,
    surface = PebbleCard,
    onSurface = PebbleText,
    surfaceVariant = PebbleMint,
    onSurfaceVariant = PebbleMuted,
    outline = PebbleBorder,
    error = PebbleDanger,
    onError = Color.White
)

@Composable
fun CensorshipTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PebbleLightColorScheme,
        typography = Typography,
        content = content
    )
}
