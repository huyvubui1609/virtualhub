package com.virtualhub.sample.pos.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = AmberCoffee,
    onPrimary = TextDark,
    primaryContainer = AmberCoffeeDark,
    onPrimaryContainer = TextHighContrast,
    secondary = EmeraldGreen,
    onSecondary = TextHighContrast,
    background = ObsidianBackground,
    onBackground = TextHighContrast,
    surface = ObsidianSurface,
    onSurface = TextHighContrast,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextMuted,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = CrimsonRed,
    onError = TextHighContrast
)

@Composable
fun PosTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography,
        content = content
    )
}
