package com.squadping.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.ProximityTier
import com.squadping.app.model.SavedSpotPin
import com.squadping.app.model.SquadMember
import com.squadping.app.ui.theme.SquadColors
import com.squadping.app.util.GeoRadarMath
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Dual-mode density-independent tactical radar & Apple-style Precision Finder.
 * - Overview Mode: Auto-zooming squad compass with optional Saved Spot Pin; tap any friend or pin to track.
 * - Lock-On Mode: Rotating precision arrow toward tracked friend or saved parked/gate spot.
 */
@Composable
fun SquadRadarCanvas(
    squadCode: String,
    selfLat: Double?,
    selfLon: Double?,
    selfHeadingDeg: Float,
    maxGapMeters: Int,
    hasGpsLock: Boolean,
    showSpeedMetrics: Boolean,
    members: List<SquadMember>,
    breadcrumbs: List<Pair<Double, Double>>,
    trackedMemberId: String?,
    savedPin: SavedSpotPin?,
    isTrackingPin: Boolean,
    onSelectTrackedMember: (String?) -> Unit,
    onToggleTrackPin: () -> Unit,
    onBuzzMember: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (isTrackingPin && savedPin != null) {
        PrecisionLockOnCompass(
            targetName = savedPin.label,
            targetLat = savedPin.latitude,
            targetLon = savedPin.longitude,
            bleRssiDbm = null,
            bleFresh = false,
            isConnected = true,
            allowBuzz = false,
            isPinTarget = true,
            selfLat = selfLat,
            selfLon = selfLon,
            selfHeadingDeg = selfHeadingDeg,
            onUnlock = onToggleTrackPin,
            onBuzzMember = {},
            modifier = modifier
        )
        return
    }

    val trackedMember = members.firstOrNull { it.riderId == trackedMemberId }
    if (trackedMember != null) {
        val bleFresh = (System.currentTimeMillis() - trackedMember.bleLastSeenMs) < 6_000L
        PrecisionLockOnCompass(
            targetName = trackedMember.callsign,
            targetLat = trackedMember.latitude,
            targetLon = trackedMember.longitude,
            bleRssiDbm = trackedMember.bleRssiDbm,
            bleFresh = bleFresh,
            isConnected = trackedMember.isConnected,
            allowBuzz = trackedMember.allowBuzz,
            isPinTarget = false,
            selfLat = selfLat,
            selfLon = selfLon,
            selfHeadingDeg = selfHeadingDeg,
            onUnlock = { onSelectTrackedMember(null) },
            onBuzzMember = { onBuzzMember(trackedMember.riderId) },
            modifier = modifier
        )
        return
    }

    val density = LocalDensity.current
    val transition = rememberInfiniteTransition(label = "radarSweep")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepAngle"
    )
    val pulseRadiusFactor by transition.animateFloat(
        initialValue = 0.75f,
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

    val cardinalOffsetPx = with(density) { 14.dp.toPx() }
    val outerMarginPx = with(density) { 26.dp.toPx() }
    val ringStrokeOuterPx = with(density) { 1.4.dp.toPx() }
    val ringStrokeInnerPx = with(density) { 0.9.dp.toPx() }
    val dotRadiusPx = with(density) { 6.dp.toPx() }
    val dotInnerPx = with(density) { 2.2.dp.toPx() }
    val pinRadiusPx = with(density) { 7.dp.toPx() }
    val arrowSizePx = with(density) { 8.dp.toPx() }
    val labelTopOffsetPx = with(density) { 11.dp.toPx() }
    val labelBottomOffsetPx = with(density) { 16.dp.toPx() }
    val hitRadiusPx = with(density) { 30.dp.toPx() }

    val textPaint = remember(cardinalTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#8D99AE")
            textSize = cardinalTextPx
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            isFakeBoldText = true
        }
    }
    val memberPaint = remember(memberTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#F3F6FA")
            textSize = memberTextPx
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            isFakeBoldText = true
        }
    }
    val pinPaint = remember(memberTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#E5A93B")
            textSize = memberTextPx
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            isFakeBoldText = true
        }
    }
    val subPaint = remember(subTextPx) {
        android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#8D99AE")
            textSize = subTextPx
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
    }

    val arrowPath = remember { Path() }
    val diamondPath = remember { Path() }
    val trailPath = remember { Path() }
    val trailStrokePx = with(density) { 1.6.dp.toPx() }
    val trailDashEffect = remember(trailStrokePx) {
        PathEffect.dashPathEffect(floatArrayOf(trailStrokePx * 3f, trailStrokePx * 3f), 0f)
    }
    val cardinals = remember { listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "W" to 270.0) }
    var dotPositions by remember { mutableStateOf<List<Pair<String, Offset>>>(emptyList()) }
    var pinOffset by remember { mutableStateOf<Offset?>(null) }

    val allDistances = remember(selfLat, selfLon, members, savedPin) {
        if (selfLat == null || selfLon == null) emptyList()
        else {
            val d = members.mapNotNull { m ->
                val mLat = m.latitude ?: return@mapNotNull null
                val mLon = m.longitude ?: return@mapNotNull null
                GeoRadarMath.distanceMeters(selfLat, selfLon, mLat, mLon)
            }.toMutableList()
            if (savedPin != null) {
                d += GeoRadarMath.distanceMeters(selfLat, selfLon, savedPin.latitude, savedPin.longitude)
            }
            d
        }
    }
    val maxRadarMeters = GeoRadarMath.computeAutoRadarMaxMeters(allDistances, maxGapMeters)
    val nowMs = System.currentTimeMillis()
    val hasConnectedPeers = members.any { it.isConnected }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(dotPositions, pinOffset) {
                    detectTapGestures { tap ->
                        pinOffset?.let { pPos ->
                            if (hypot(tap.x - pPos.x, tap.y - pPos.y) <= hitRadiusPx) {
                                onToggleTrackPin()
                                return@detectTapGestures
                            }
                        }
                        val hit = dotPositions.minByOrNull { (_, pos) ->
                            hypot(tap.x - pos.x, tap.y - pos.y)
                        }
                        if (hit != null && hypot(tap.x - hit.second.x, tap.y - hit.second.y) <= hitRadiusPx) {
                            onSelectTrackedMember(hit.first)
                        }
                    }
                }
        ) {
            val maxPossibleRadius = (min(size.width, size.height) / 2f) - outerMarginPx
            val radius = maxPossibleRadius.coerceAtLeast(40f)
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF131D2E), SquadColors.Background),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            drawArc(
                brush = Brush.sweepGradient(
                    0.0f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1.0f to SquadColors.PrimaryAccent.copy(alpha = 0.16f),
                    center = center
                ),
                startAngle = sweepAngle - 90f,
                sweepAngle = 60f,
                useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f)
            )

            listOf(0.34f, 0.67f, 1.0f).forEach { factor ->
                drawCircle(
                    color = Color.White.copy(alpha = if (factor == 1f) 0.16f else 0.08f),
                    radius = radius * factor,
                    center = center,
                    style = Stroke(width = if (factor == 1f) ringStrokeOuterPx else ringStrokeInnerPx)
                )
            }

            drawLine(
                color = Color.White.copy(alpha = 0.06f),
                start = Offset(center.x - radius, center.y),
                end = Offset(center.x + radius, center.y),
                strokeWidth = ringStrokeInnerPx
            )
            drawLine(
                color = Color.White.copy(alpha = 0.06f),
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y + radius),
                strokeWidth = ringStrokeInnerPx
            )

            cardinals.forEach { (label, deg) ->
                val relDeg = GeoRadarMath.relativeAngleDegrees(deg, selfHeadingDeg.toDouble())
                val rad = Math.toRadians(relDeg - 90.0)
                val cx = center.x + ((radius + cardinalOffsetPx) * cos(rad)).toFloat()
                val cy = center.y + ((radius + cardinalOffsetPx) * sin(rad)).toFloat() + (cardinalTextPx * 0.35f)
                drawContext.canvas.nativeCanvas.drawText(label, cx, cy, textPaint)
            }

            arrowPath.reset()
            arrowPath.moveTo(center.x, center.y - arrowSizePx)
            arrowPath.lineTo(center.x + arrowSizePx * 0.7f, center.y + arrowSizePx * 0.75f)
            arrowPath.lineTo(center.x, center.y + arrowSizePx * 0.35f)
            arrowPath.lineTo(center.x - arrowSizePx * 0.7f, center.y + arrowSizePx * 0.75f)
            arrowPath.close()
            drawPath(arrowPath, color = SquadColors.Platinum)

            // Draw traveled offline breadcrumb trail
            if (selfLat != null && selfLon != null && breadcrumbs.size >= 2) {
                trailPath.reset()
                var started = false
                breadcrumbs.forEach { (bLat, bLon) ->
                    val dist = GeoRadarMath.distanceMeters(selfLat, selfLon, bLat, bLon)
                    if (dist <= maxRadarMeters * 1.15) {
                        val bearing = GeoRadarMath.bearingDegrees(selfLat, selfLon, bLat, bLon)
                        val relDeg = GeoRadarMath.relativeAngleDegrees(bearing, selfHeadingDeg.toDouble())
                        val normDist = (dist / maxRadarMeters).coerceIn(0.0, 0.94)
                        val rad = Math.toRadians(relDeg - 90.0)
                        val bx = center.x + (radius * normDist * cos(rad)).toFloat()
                        val by = center.y + (radius * normDist * sin(rad)).toFloat()
                        if (!started) {
                            trailPath.moveTo(bx, by)
                            started = true
                        } else {
                            trailPath.lineTo(bx, by)
                        }
                    }
                }
                if (started) {
                    drawPath(
                        path = trailPath,
                        color = SquadColors.AccentSoft.copy(alpha = 0.35f),
                        style = Stroke(width = trailStrokePx, pathEffect = trailDashEffect, cap = StrokeCap.Round)
                    )
                }
            }

            // Draw Offline Saved Spot Pin if present
            if (selfLat != null && selfLon != null && savedPin != null) {
                val dist = GeoRadarMath.distanceMeters(selfLat, selfLon, savedPin.latitude, savedPin.longitude)
                val bearing = GeoRadarMath.bearingDegrees(selfLat, selfLon, savedPin.latitude, savedPin.longitude)
                val relDeg = GeoRadarMath.relativeAngleDegrees(bearing, selfHeadingDeg.toDouble())
                val normDist = (dist / maxRadarMeters).coerceIn(0.0, 0.90)
                val rad = Math.toRadians(relDeg - 90.0)
                val px = center.x + (radius * normDist * cos(rad)).toFloat()
                val py = center.y + (radius * normDist * sin(rad)).toFloat()
                pinOffset = Offset(px, py)

                diamondPath.reset()
                diamondPath.moveTo(px, py - pinRadiusPx)
                diamondPath.lineTo(px + pinRadiusPx, py)
                diamondPath.lineTo(px, py + pinRadiusPx)
                diamondPath.lineTo(px - pinRadiusPx, py)
                diamondPath.close()
                drawPath(diamondPath, color = SquadColors.WarningAmber)

                drawContext.canvas.nativeCanvas.drawText(
                    savedPin.label.take(10),
                    px,
                    py - labelTopOffsetPx,
                    pinPaint
                )
                drawContext.canvas.nativeCanvas.drawText(
                    GeoRadarMath.formatDistance(dist),
                    px,
                    py + labelBottomOffsetPx,
                    subPaint
                )
            } else {
                pinOffset = null
            }

            // Draw Squad Member Dots
            val computedDots = mutableListOf<Pair<String, Offset>>()
            if (selfLat != null && selfLon != null) {
                members.forEach { member ->
                    val mLat = member.latitude ?: return@forEach
                    val mLon = member.longitude ?: return@forEach

                    val dist = GeoRadarMath.distanceMeters(selfLat, selfLon, mLat, mLon)
                    val bearing = GeoRadarMath.bearingDegrees(selfLat, selfLon, mLat, mLon)
                    val relDeg = GeoRadarMath.relativeAngleDegrees(bearing, selfHeadingDeg.toDouble())
                    val normDist = (dist / maxRadarMeters).coerceIn(0.11, 0.90)

                    val rad = Math.toRadians(relDeg - 90.0)
                    val px = center.x + (radius * normDist * cos(rad)).toFloat()
                    val py = center.y + (radius * normDist * sin(rad)).toFloat()
                    computedDots += member.riderId to Offset(px, py)

                    val stoppedTimeout = if (showSpeedMetrics) 120_000L else Long.MAX_VALUE / 2
                    val isAlert = member.isConnected && (
                        GeoRadarMath.isMemberLeftBehind(
                            distanceMeters = dist,
                            maxGapMeters = maxGapMeters,
                            lastMovingMs = member.lastMovingMs,
                            nowMs = nowMs,
                            stoppedTimeoutMs = stoppedTimeout
                        ) || (member.activeSignal?.isUrgent == true && nowMs - member.activeSignalAtMs < 60_000L)
                        )

                    val dotColor = when {
                        !member.isConnected -> SquadColors.TextMuted.copy(alpha = 0.55f)
                        isAlert -> SquadColors.AlertCrimson
                        dist <= 15.0 -> SquadColors.StatusEmerald
                        else -> SquadColors.PrimaryAccent
                    }

                    if (isAlert) {
                        drawCircle(
                            color = SquadColors.AlertCrimson.copy(alpha = 0.28f),
                            radius = dotRadiusPx * 1.85f * pulseRadiusFactor,
                            center = Offset(px, py)
                        )
                    }
                    drawCircle(color = dotColor, radius = dotRadiusPx, center = Offset(px, py))
                    drawCircle(color = SquadColors.Background, radius = dotInnerPx, center = Offset(px, py))

                    val distLabel = if (member.isConnected) GeoRadarMath.formatDistance(dist) else "offline"
                    val hopTag = if (member.isConnected && member.hops > 1) " (${member.hops}h)" else ""

                    drawContext.canvas.nativeCanvas.drawText(
                        member.callsign.take(10),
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
            dotPositions = computedDots
        }

        // Top-left GPS chip
        Surface(
            color = SquadColors.SurfaceElevated.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = if (hasGpsLock) Icons.Rounded.GpsFixed else Icons.Rounded.GpsNotFixed,
                    contentDescription = "GPS status",
                    tint = if (hasGpsLock) SquadColors.StatusEmerald else SquadColors.WarningAmber,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (hasGpsLock) "GPS Ready" else "Locating GPS...",
                    color = SquadColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        // Top-right Clear Scale Chip
        Surface(
            color = SquadColors.SurfaceElevated.copy(alpha = 0.86f),
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
        ) {
            Text(
                text = "Radius ${GeoRadarMath.formatDistance(maxRadarMeters)}",
                color = SquadColors.TextMuted,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }

        // Bottom caption
        Surface(
            color = SquadColors.SurfaceElevated.copy(alpha = 0.86f),
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
        ) {
            Text(
                text = when {
                    hasConnectedPeers || savedPin != null -> "Tap any dot or pin to lock on & track"
                    else -> "Waiting for friends with code $squadCode"
                },
                color = SquadColors.TextMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun PrecisionLockOnCompass(
    targetName: String,
    targetLat: Double?,
    targetLon: Double?,
    bleRssiDbm: Int?,
    bleFresh: Boolean,
    isConnected: Boolean,
    allowBuzz: Boolean,
    isPinTarget: Boolean,
    selfLat: Double?,
    selfLon: Double?,
    selfHeadingDeg: Float,
    onUnlock: () -> Unit,
    onBuzzMember: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasGpsPair = selfLat != null && selfLon != null && targetLat != null && targetLon != null
    val gpsDist = if (hasGpsPair) {
        GeoRadarMath.distanceMeters(selfLat!!, selfLon!!, targetLat!!, targetLon!!)
    } else null

    val bearing = if (hasGpsPair) {
        GeoRadarMath.bearingDegrees(selfLat!!, selfLon!!, targetLat!!, targetLon!!)
    } else null
    val relAngle = if (bearing != null) {
        GeoRadarMath.relativeAngleDegrees(bearing, selfHeadingDeg.toDouble()).toFloat()
    } else 0f

    val rawTier = GeoRadarMath.resolveProximityTier(gpsDist, bleRssiDbm, bleFresh)
    val tier = if (isPinTarget && gpsDist != null && gpsDist <= 14.0) ProximityTier.ARRIVED else rawTier
    val bleDist = if (bleFresh && bleRssiDbm != null) {
        GeoRadarMath.estimateBleDistanceMeters(bleRssiDbm)
    } else null

    val targetColor by animateColorAsState(
        targetValue = when {
            isPinTarget && tier != ProximityTier.ARRIVED -> SquadColors.WarningAmber
            tier == ProximityTier.ARRIVED -> SquadColors.StatusEmerald
            tier == ProximityTier.CLOSE -> SquadColors.StatusEmerald
            tier == ProximityTier.APPROACHING -> SquadColors.WarningAmber
            else -> SquadColors.PrimaryAccent
        },
        animationSpec = tween(durationMillis = 400),
        label = "precisionColor"
    )

    val density = LocalDensity.current
    val ringStrokePx = with(density) { 4.dp.toPx() }
    val arrowPath = remember { Path() }

    val distanceDisplay = when {
        tier == ProximityTier.ARRIVED && bleDist != null -> "~${bleDist.toInt().coerceAtLeast(1)} m"
        gpsDist != null -> GeoRadarMath.formatDistance(gpsDist)
        bleDist != null -> "~${bleDist.toInt().coerceAtLeast(1)} m"
        else -> "Nearby"
    }

    val statusSubtitle = when (tier) {
        ProximityTier.ARRIVED -> if (isPinTarget) "Reached your pinned spot" else "Right nearby, look around"
        ProximityTier.CLOSE -> "Very close, almost there"
        ProximityTier.APPROACHING -> "Getting closer"
        ProximityTier.FAR -> if (bearing != null) "Follow direction arrow" else "Connected on mesh"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPinTarget) "RETURNING TO ${targetName.uppercase()}" else "TRACKING ${targetName.uppercase()}",
                    color = targetColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        isPinTarget -> "Offline saved waypoint"
                        bleFresh && gpsDist != null -> "GPS + Bluetooth signal active"
                        bleFresh -> "Bluetooth proximity active"
                        else -> "GPS compass active"
                    },
                    color = SquadColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }

            Surface(
                onClick = onUnlock,
                color = SquadColors.SurfaceElevated,
                border = BorderStroke(1.dp, SquadColors.Border),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Exit track mode",
                        tint = SquadColors.TextPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Radar", color = SquadColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dialRadius = (min(size.width, size.height) * 0.38f).coerceAtLeast(48f)
                val center = Offset(size.width / 2f, size.height / 2f)

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(targetColor.copy(alpha = 0.16f), Color.Transparent),
                        center = center,
                        radius = dialRadius * 1.2f
                    ),
                    radius = dialRadius * 1.2f,
                    center = center
                )

                drawCircle(
                    color = targetColor.copy(alpha = 0.25f),
                    radius = dialRadius,
                    center = center,
                    style = Stroke(width = ringStrokePx)
                )

                val sweepFraction = when (tier) {
                    ProximityTier.ARRIVED -> 360f
                    ProximityTier.CLOSE -> 270f
                    ProximityTier.APPROACHING -> 165f
                    ProximityTier.FAR -> 75f
                }
                drawArc(
                    color = targetColor,
                    startAngle = -90f,
                    sweepAngle = sweepFraction,
                    useCenter = false,
                    topLeft = Offset(center.x - dialRadius, center.y - dialRadius),
                    size = Size(dialRadius * 2f, dialRadius * 2f),
                    style = Stroke(width = ringStrokePx, cap = StrokeCap.Round)
                )

                if (tier == ProximityTier.ARRIVED) {
                    drawCircle(
                        color = targetColor.copy(alpha = 0.22f),
                        radius = dialRadius * 0.56f,
                        center = center
                    )
                    drawCircle(
                        color = targetColor,
                        radius = dialRadius * 0.20f,
                        center = center
                    )
                } else {
                    val arrowLen = dialRadius * 0.52f
                    rotate(degrees = relAngle, pivot = center) {
                        arrowPath.reset()
                        arrowPath.moveTo(center.x, center.y - arrowLen)
                        arrowPath.lineTo(center.x + arrowLen * 0.58f, center.y + arrowLen * 0.55f)
                        arrowPath.lineTo(center.x, center.y + arrowLen * 0.22f)
                        arrowPath.lineTo(center.x - arrowLen * 0.58f, center.y + arrowLen * 0.55f)
                        arrowPath.close()
                        drawPath(arrowPath, color = targetColor)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = distanceDisplay,
                    color = SquadColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = statusSubtitle,
                    color = targetColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isPinTarget) {
                Surface(
                    onClick = { if (allowBuzz && isConnected) onBuzzMember() },
                    color = if (allowBuzz && isConnected) {
                        SquadColors.PrimaryAccent.copy(alpha = 0.16f)
                    } else {
                        SquadColors.SurfaceElevated
                    },
                    border = BorderStroke(
                        1.dp,
                        if (allowBuzz && isConnected) {
                            SquadColors.PrimaryAccent.copy(alpha = 0.6f)
                        } else {
                            SquadColors.Border
                        }
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Icon(
                            imageVector = if (allowBuzz) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = if (allowBuzz && isConnected) SquadColors.AccentSoft else SquadColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (allowBuzz) "Buzz Friend" else "Buzz Off",
                            color = if (allowBuzz && isConnected) SquadColors.TextPrimary else SquadColors.TextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
