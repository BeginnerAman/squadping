package com.squadping.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SquadColors {
    val Background = Color(0xFF090D12)
    val Surface = Color(0xFF111821)
    val SurfaceElevated = Color(0xFF18222E)
    val RadarGreen = Color(0xFF10B981)
    val RadarGreenBright = Color(0xFF34D399)
    val RadarCyan = Color(0xFF38BDF8)
    val WarningAmber = Color(0xFFF59E0B)
    val AlertRed = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFF94A3B8)
    val Border = Color(0xFF223040)

    val BeaconPalette = listOf(
        Color(0xFF10B981), // Emerald
        Color(0xFF38BDF8), // Sky Cyan
        Color(0xFFF59E0B), // Amber Gold
        Color(0xFFEC4899), // Neon Pink
        Color(0xFFA855F7)  // Electric Violet
    )
}

private val TacticalColorScheme = darkColorScheme(
    primary = SquadColors.RadarGreen,
    onPrimary = Color(0xFF03150E),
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

private val SquadTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun SquadPingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TacticalColorScheme,
        typography = SquadTypography,
        content = content
    )
}
