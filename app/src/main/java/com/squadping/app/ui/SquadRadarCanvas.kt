package com.squadping.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.SquadMember
import com.squadping.app.ui.theme.SquadColors
import com.squadping.app.util.GeoRadarMath
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Live Fighter-Jet style tactical radar.
 * Draws relative positions of squad members using offline phone GPS + compass heading.
 */
@Composable
fun SquadRadarCanvas(
    selfLat: Double?,
    selfLon: Double?,
    selfHeadingDeg: Float,
    maxGapMeters: Int,
    members: List<SquadMember>,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "radarSweep")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepAngle"
    )
    val pulseRadiusFactor by transition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val maxRadarMeters = (maxGapMeters * 1.4f).coerceAtLeast(350f)
    val nowMs = System.currentTimeMillis()

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = min(size.width, size.height) * 0.44f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Outer tactical dark disc
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0E2119), SquadColors.Background),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            // Sweep sector glow
            drawArc(
                brush = Brush.sweepGradient(
                    0.0f to Color.Transparent,
                    0.75f to Color.Transparent,
                    1.0f to SquadColors.RadarGreen.copy(alpha = 0.24f),
                    center = center
                ),
                startAngle = sweepAngle - 90f,
                sweepAngle = 70f,
                useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
            )

            // Concentric range rings
            listOf(0.33f, 0.66f, 1.0f).forEach { factor ->
                drawCircle(
                    color = SquadColors.RadarGreen.copy(alpha = if (factor == 1f) 0.45f else 0.2f),
                    radius = radius * factor,
                    center = center,
                    style = Stroke(width = if (factor == 1f) 2.5f else 1.5f)
                )
            }

            // Crosshairs
            drawLine(
                color = SquadColors.RadarGreen.copy(alpha = 0.16f),
                start = Offset(center.x - radius, center.y),
                end = Offset(center.x + radius, center.y),
                strokeWidth = 1.2f
            )
            drawLine(
                color = SquadColors.RadarGreen.copy(alpha = 0.16f),
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y + radius),
                strokeWidth = 1.2f
            )

            // Cardinal compass letters rotating with phone heading
            val textPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#8B9BB4")
                textSize = 30f
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
                isFakeBoldText = true
            }
            val cardinals = listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "W" to 270.0)
            cardinals.forEach { (label, deg) ->
                val relDeg = GeoRadarMath.relativeAngleDegrees(deg, selfHeadingDeg.toDouble())
                val rad = Math.toRadians(relDeg - 90.0)
                val cx = center.x + ((radius + 24f) * cos(rad)).toFloat()
                val cy = center.y + ((radius + 24f) * sin(rad)).toFloat() + 10f
                drawContext.canvas.nativeCanvas.drawText(label, cx, cy, textPaint)
            }

            // Self directional arrow at center
            val arrowPath = Path().apply {
                moveTo(center.x, center.y - 16f)
                lineTo(center.x + 11f, center.y + 12f)
                lineTo(center.x, center.y + 6f)
                lineTo(center.x - 11f, center.y + 12f)
                close()
            }
            drawPath(arrowPath, color = SquadColors.RadarCyan)

            // Squad member dots
            val memberPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#F1F5F9")
                textSize = 28f
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
                isFakeBoldText = true
            }
            val subPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#94A3B8")
                textSize = 23f
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
            }

            if (selfLat != null && selfLon != null) {
                members.forEach { member ->
                    val mLat = member.latitude ?: return@forEach
                    val mLon = member.longitude ?: return@forEach

                    val dist = GeoRadarMath.distanceMeters(selfLat, selfLon, mLat, mLon)
                    val bearing = GeoRadarMath.bearingDegrees(selfLat, selfLon, mLat, mLon)
                    val relDeg = GeoRadarMath.relativeAngleDegrees(bearing, selfHeadingDeg.toDouble())
                    val normDist = (dist / maxRadarMeters).coerceIn(0.08, 0.94)

                    val rad = Math.toRadians(relDeg - 90.0)
                    val px = center.x + (radius * normDist * cos(rad)).toFloat()
                    val py = center.y + (radius * normDist * sin(rad)).toFloat()

                    val isAlert = GeoRadarMath.isMemberLeftBehind(
                        distanceMeters = dist,
                        maxGapMeters = maxGapMeters,
                        lastMovingMs = member.lastMovingMs,
                        nowMs = nowMs
                    ) || (member.activeSignal?.isUrgent == true && nowMs - member.activeSignalAtMs < 60_000L)

                    val dotColor = if (isAlert) SquadColors.AlertRed else SquadColors.RadarGreen

                    if (isAlert) {
                        drawCircle(
                            color = SquadColors.AlertRed.copy(alpha = 0.35f),
                            radius = 18f * pulseRadiusFactor,
                            center = Offset(px, py)
                        )
                    }
                    drawCircle(
                        color = dotColor,
                        radius = 11f,
                        center = Offset(px, py)
                    )
                    drawCircle(
                        color = SquadColors.Background,
                        radius = 4f,
                        center = Offset(px, py)
                    )

                    val distLabel = GeoRadarMath.formatDistance(dist)
                    val hopTag = if (member.hops > 1) " (${member.hops}h)" else ""
                    drawContext.canvas.nativeCanvas.drawText(
                        member.callsign,
                        px,
                        py - 20f,
                        memberPaint
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "$distLabel$hopTag",
                        px,
                        py + 32f,
                        subPaint
                    )
                }
            }
        }

        if (selfLat == null || selfLon == null) {
            Text(
                text = "Acquiring Offline GPS Satellites...",
                color = SquadColors.WarningAmber,
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            )
        }
    }
}
