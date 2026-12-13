package com.virtualhub.studio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object StudioColors {
    // Dark Obsidian Theme Tokens
    val BackgroundDeep = Color(0xFF0D1117)
    val BackgroundSurface = Color(0xFF161B22)
    val PanelSurface = Color(0xFF21262D)
    val PanelBorder = Color(0xFF30363D)
    val PanelBorderHighlight = Color(0xFF484F58)

    // Hardware Telemetry Accents
    val StatusEmerald = Color(0xFF2EA043) // Online / Ready
    val StatusElectricBlue = Color(0xFF388BFD) // Data flowing / Active
    val StatusAmber = Color(0xFFD29922) // Warning / Paper Near-End
    val StatusCrimson = Color(0xFFDA3633) // Fault / Cover Open / Paper Out

    // Text & Monospace Colors
    val TextPrimary = Color(0xFFF0F6FC)
    val TextSecondary = Color(0xFF8B949E)
    val TextMuted = Color(0xFF6E7681)
    val HexByte = Color(0xFF79C0FF)
    val HexOffset = Color(0xFF7EE787)
    val HexAscii = Color(0xFFFFA657)

    // Thermal Paper Colors
    val PaperRoll = Color(0xFFFDFDFD)
    val ThermalBurn = Color(0xFF111111)

    // Solenoid & Drawer
    val DrawerMetal = Color(0xFF30363D)
    val DrawerTray = Color(0xFF1F242C)
    val DrawerSlot = Color(0xFF0F1216)
}

val DarkObsidianColorScheme = darkColorScheme(
    primary = StudioColors.StatusElectricBlue,
    onPrimary = Color.White,
    background = StudioColors.BackgroundDeep,
    onBackground = StudioColors.TextPrimary,
    surface = StudioColors.PanelSurface,
    onSurface = StudioColors.TextPrimary,
    outline = StudioColors.PanelBorder
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkObsidianColorScheme,
        content = content
    )
}
