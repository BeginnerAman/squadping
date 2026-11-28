package com.squadping.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Refined Midnight Slate & Cobalt Blue palette.
 * Designed for calm readability, outdoor clarity, and an understated flagship feel.
 */
object SquadColors {
    val Background = Color(0xFF0B0F17)
    val Surface = Color(0xFF131924)
    val SurfaceElevated = Color(0xFF1B2332)
    val Border = Color(0xFF232D3F)

    val PrimaryAccent = Color(0xFF4C8DFF)
    val AccentSoft = Color(0xFF7AA8FF)
    val Platinum = Color(0xFFF3F6FA)

    val StatusEmerald = Color(0xFF2EC47A)
    val WarningAmber = Color(0xFFE5A93B)
    val AlertCrimson = Color(0xFFE5484D)

    val TextPrimary = Color(0xFFF3F6FA)
    val TextMuted = Color(0xFF8D99AE)

    val BeaconPalette = listOf(
        Color(0xFF4C8DFF), // Cobalt
        Color(0xFFD99B26), // Warm Gold
        Color(0xFFD94E78), // Deep Coral Rose
        Color(0xFF8B6CE8), // Royal Violet
        Color(0xFF2EC47A)  // Sage Emerald
    )
}

private val TacticalColorScheme = darkColorScheme(
    primary = SquadColors.PrimaryAccent,
    onPrimary = Color(0xFFFFFFFF),
    secondary = SquadColors.AccentSoft,
    onSecondary = Color(0xFF071326),
    tertiary = SquadColors.WarningAmber,
    error = SquadColors.AlertCrimson,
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
        letterSpacing = (-0.3).sp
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
