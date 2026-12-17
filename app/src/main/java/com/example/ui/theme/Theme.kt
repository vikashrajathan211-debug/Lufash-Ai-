package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val CineDarkColorScheme = darkColorScheme(
    primary = CineAmberGold,
    onPrimary = CineObsidian,
    primaryContainer = CineAmberDark,
    onPrimaryContainer = CineAmberLight,
    secondary = CineCyan,
    onSecondary = CineObsidian,
    secondaryContainer = CineCyanDark,
    onSecondaryContainer = CineCyan,
    tertiary = CineViolet,
    onTertiary = CineObsidian,
    background = CineObsidian,
    onBackground = CineTextPrimary,
    surface = CineCharcoal,
    onSurface = CineTextPrimary,
    surfaceVariant = CineSlate,
    onSurfaceVariant = CineTextSecondary,
    surfaceContainerLowest = CineObsidian,
    surfaceContainerLow = CineCharcoal,
    surfaceContainer = CineSlate,
    surfaceContainerHigh = CineElevated,
    outline = CineBorder,
    outlineVariant = CineBorder,
    error = CineCoral,
    onError = CineObsidian
)

val CineShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CineForgeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CineDarkColorScheme,
        typography = Typography,
        shapes = CineShapes,
        content = content
    )
}
