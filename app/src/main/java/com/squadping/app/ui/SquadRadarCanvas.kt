package com.squadping.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.SquadMember
import com.squadping.app.ui.theme.SquadColors
import com.squadping.app.util.GeoRadarMath
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Density-independent tactical radar HUD.
 * All text sizes, dots, offsets, and strokes convert strictly from dp/sp so every phone
 * (HD, FullHD, QHD) renders identically without clipping or tiny labels.
 */
@Composable
fun SquadRadarCanvas(
    selfLat: Double?,
    selfLon: Double?,
    selfHeadingDeg: Float,
    maxGapMeters: Int,
    hasGpsLock: Boolean,
    showSpeedMetrics: Boolean,
    members: List<SquadMember>,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val transition = rememberInfiniteTransition(label = "radarSweep")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepAngle"
    )
    val pulseRadiusFactor by transition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val cardinalTextPx = with(density) { 11.sp.toPx() }
    val memberTextPx = with(density) { 11.5.sp.toPx() }
    val subTextPx = with(density) { 9.5.sp.toPx() }
    val rangeTextPx = with(density) { 9.5.sp.toPx() }

    val cardinalOffsetPx = with(density) { 14.dp.toPx() }
    val outerMarginPx = with(density) { 26.dp.toPx() }
    val ringStrokeOuterPx = with(density) { 1.5.dp.toPx() }
    val ringStrokeInnerPx = with(density) { 1.dp.toPx() }
    val dotRadiusPx = with(density) { 5.5.dp.toPx() }
    val dotInnerPx = with(density) { 2.dp.toPx() }
    val arrowSizePx = with(density) { 8.dp.toPx() }
    val labelTopOffsetPx = with(density) { 11.dp.toPx() }
    val labelBottomOffsetPx = with(density) { 16.dp.toPx() }

    val textPaint = remember(cardinalTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = cardinalTextPx
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            isFakeBoldText = true
        }
    }
    val memberPaint = remember(memberTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#F8FAFC")
            textSize = memberTextPx
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            isFakeBoldText = true
        }
    }
    val subPaint = remember(subTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = subTextPx
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }
    val rangePaint = remember(rangeTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#475569")
            textSize = rangeTextPx
            textAlign = android.graphics.Paint.Align.LEFT
            isAntiAlias = true
        }
    }

    val arrowPath = remember { Path() }
    val cardinals = remember { listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "W" to 270.0) }

    val maxRadarMeters = (maxGapMeters * 1.4f).coerceAtLeast(300f)
    val nowMs = System.currentTimeMillis()

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxPossibleRadius = (min(size.width, size.height) / 2f) - outerMarginPx
            val radius = maxPossibleRadius.coerceAtLeast(40f)
            val center = Offset(size.width / 2f, size.height / 2f)

            // Radar disc gradient
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0D231B), SquadColors.Background),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            // Subtle sweep sector
            drawArc(
                brush = Brush.sweepGradient(
                    0.0f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1.0f to SquadColors.RadarGreen.copy(alpha = 0.22f),
                    center = center
                ),
                startAngle = sweepAngle - 90f,
                sweepAngle = 65f,
                useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f)
            )

            // Concentric range rings
            listOf(0.34f, 0.67f, 1.0f).forEach { factor ->
                drawCircle(
                    color = SquadColors.RadarGreen.copy(alpha = if (factor == 1f) 0.42f else 0.18f),
                    radius = radius * factor,
                    center = center,
                    style = Stroke(width = if (factor == 1f) ringStrokeOuterPx else ringStrokeInnerPx)
                )
            }

            // Crosshairs
            drawLine(
                color = SquadColors.RadarGreen.copy(alpha = 0.14f),
                start = Offset(center.x - radius, center.y),
                end = Offset(center.x + radius, center.y),
                strokeWidth = ringStrokeInnerPx
            )
            drawLine(
                color = SquadColors.RadarGreen.copy(alpha = 0.14f),
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y + radius),
                strokeWidth = ringStrokeInnerPx
            )

            // Outer ring scale label
            drawContext.canvas.nativeCanvas.drawText(
                GeoRadarMath.formatDistance(maxRadarMeters.toDouble()),
                center.x + (radius * 0.69f),
                center.y - (rangeTextPx * 0.4f),
                rangePaint
            )

            // Rotating cardinal compass labels safely inside outerMarginPx
            cardinals.forEach { (label, deg) ->
                val relDeg = GeoRadarMath.relativeAngleDegrees(deg, selfHeadingDeg.toDouble())
                val rad = Math.toRadians(relDeg - 90.0)
                val cx = center.x + ((radius + cardinalOffsetPx) * cos(rad)).toFloat()
                val cy = center.y + ((radius + cardinalOffsetPx) * sin(rad)).toFloat() + (cardinalTextPx * 0.35f)
                drawContext.canvas.nativeCanvas.drawText(label, cx, cy, textPaint)
            }

            // Self directional chevron at center
            arrowPath.reset()
            arrowPath.moveTo(center.x, center.y - arrowSizePx)
            arrowPath.lineTo(center.x + arrowSizePx * 0.7f, center.y + arrowSizePx * 0.75f)
            arrowPath.lineTo(center.x, center.y + arrowSizePx * 0.35f)
            arrowPath.lineTo(center.x - arrowSizePx * 0.7f, center.y + arrowSizePx * 0.75f)
            arrowPath.close()
            drawPath(arrowPath, color = SquadColors.RadarCyan)

            // Member dots
            if (selfLat != null && selfLon != null) {
                members.forEach { member ->
                    val mLat = member.latitude ?: return@forEach
                    val mLon = member.longitude ?: return@forEach

                    val dist = GeoRadarMath.distanceMeters(selfLat, selfLon, mLat, mLon)
                    val bearing = GeoRadarMath.bearingDegrees(selfLat, selfLon, mLat, mLon)
                    val relDeg = GeoRadarMath.relativeAngleDegrees(bearing, selfHeadingDeg.toDouble())
                    val normDist = (dist / maxRadarMeters).coerceIn(0.10, 0.90)

                    val rad = Math.toRadians(relDeg - 90.0)
                    val px = center.x + (radius * normDist * cos(rad)).toFloat()
                    val py = center.y + (radius * normDist * sin(rad)).toFloat()

                    val stoppedTimeout = if (showSpeedMetrics) 120_000L else Long.MAX_VALUE / 2
                    val isAlert = GeoRadarMath.isMemberLeftBehind(
                        distanceMeters = dist,
                        maxGapMeters = maxGapMeters,
                        lastMovingMs = member.lastMovingMs,
                        nowMs = nowMs,
                        stoppedTimeoutMs = stoppedTimeout
                    ) || (member.activeSignal?.isUrgent == true && nowMs - member.activeSignalAtMs < 60_000L)

                    val dotColor = if (isAlert) SquadColors.AlertRed else SquadColors.RadarGreenBright

                    if (isAlert) {
                        drawCircle(
                            color = SquadColors.AlertRed.copy(alpha = 0.32f),
                            radius = dotRadiusPx * 1.8f * pulseRadiusFactor,
                            center = Offset(px, py)
                        )
                    }
                    drawCircle(
                        color = dotColor,
                        radius = dotRadiusPx,
                        center = Offset(px, py)
                    )
                    drawCircle(
                        color = SquadColors.Background,
                        radius = dotInnerPx,
                        center = Offset(px, py)
                    )

                    val distLabel = GeoRadarMath.formatDistance(dist)
                    val hopTag = if (member.hops > 1) " (${member.hops}h)" else ""
                    val safeName = member.callsign.take(10)

                    drawContext.canvas.nativeCanvas.drawText(
                        safeName,
                        px,
                        py - labelTopOffsetPx,
                        memberPaint
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "$distLabel$hopTag",
                        px,
                        py + labelBottomOffsetPx,
                        subPaint
                    )
                }
            }
        }

        // Crisp GPS status badge in top-left of radar card
        Surface(
            color = SquadColors.Surface.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = if (hasGpsLock) Icons.Rounded.GpsFixed else Icons.Rounded.GpsNotFixed,
                    contentDescription = "GPS status",
                    tint = if (hasGpsLock) SquadColors.RadarGreen else SquadColors.WarningAmber,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (hasGpsLock) "GPS Locked" else "Finding GPS...",
                    color = if (hasGpsLock) SquadColors.RadarGreen else SquadColors.WarningAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}
