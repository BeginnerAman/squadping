package com.squadping.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object SquadColors {
    val Background = Color(0xFF0A0F14)
    val Surface = Color(0xFF121A22)
    val SurfaceElevated = Color(0xFF1A2530)
    val RadarGreen = Color(0xFF00E676)
    val RadarCyan = Color(0xFF38BDF8)
    val WarningAmber = Color(0xFFFFB300)
    val AlertRed = Color(0xFFFF5252)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF8B9BB4)
    val Border = Color(0xFF243447)
}

private val TacticalColorScheme = darkColorScheme(
    primary = SquadColors.RadarGreen,
    onPrimary = Color(0xFF04140B),
    secondary = SquadColors.RadarCyan,
    onSecondary = Color(0xFF05131E),
    tertiary = SquadColors.WarningAmber,
    error = SquadColors.AlertRed,
    background = SquadColors.Background,
    onBackground = SquadColors.TextPrimary,
    surface = SquadColors.Surface,
    onSurface = SquadColors.TextPrimary,
    surfaceVariant = SquadColors.SurfaceElevated,
    onSurfaceVariant = SquadColors.TextMuted,
    outline = SquadColors.Border
)

@Composable
fun SquadPingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TacticalColorScheme,
        content = content
    )
}
