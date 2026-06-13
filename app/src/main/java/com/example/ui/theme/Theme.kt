package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val SleekDarkColorScheme = darkColorScheme(
    primary = CrimsonRed,
    onPrimary = White,
    secondary = Zinc900,
    onSecondary = Zinc300,
    tertiary = BrightCrimson,
    background = DeepBlack,
    onBackground = White,
    surface = Zinc950,
    onSurface = White,
    surfaceVariant = Zinc900,
    onSurfaceVariant = Zinc300,
    outline = Zinc800
)

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SleekDarkColorScheme,
        typography = Typography,
        content = content
    )
}
