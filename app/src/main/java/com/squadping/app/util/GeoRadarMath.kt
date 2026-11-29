package com.squadping.app.util

import com.squadping.app.model.ProximityTier
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure offline spherical geometry, smart radar auto-zoom, and BLE proximity helpers.
 * Requires zero map APIs or internet connectivity.
 */
object GeoRadarMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private val RADAR_ZOOM_STEPS = listOf(50.0, 100.0, 200.0, 350.0, 500.0, 800.0, 1200.0, 2000.0)

    fun distanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2).pow(2) +
            cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Returns true-north bearing in degrees [0, 360) from (lat1, lon1) toward (lat2, lon2).
     */
    fun bearingDegrees(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)

        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        val bearing = Math.toDegrees(atan2(y, x))
        return (bearing + 360.0) % 360.0
    }

    /**
     * Converts absolute true-north bearing into screen-relative angle where 0 = top of phone.
     */
    fun relativeAngleDegrees(
        targetBearingDeg: Double,
        deviceHeadingDeg: Double
    ): Double {
        return ((targetBearingDeg - deviceHeadingDeg) + 360.0) % 360.0
    }

    fun formatDistance(meters: Double): String {
        return if (meters < 1000.0) {
            "${meters.toInt()} m"
        } else {
            val km = meters / 1000.0
            "%.1f km".format(km)
        }
    }

    /**
     * Automatically picks a clean outer ring scale so nearby friends don't bunch up at the center.
     */
    fun computeAutoRadarMaxMeters(
        memberDistances: List<Double>,
        defaultGapMeters: Int
    ): Double {
        if (memberDistances.isEmpty()) {
            return (defaultGapMeters * 1.2).coerceIn(100.0, 500.0)
        }
        val furthest = memberDistances.maxOrNull() ?: defaultGapMeters.toDouble()
        val padded = furthest * 1.25
        return RADAR_ZOOM_STEPS.firstOrNull { it >= padded } ?: (padded.coerceAtLeast(2000.0))
    }

    /**
     * Estimates close-range distance in meters from Bluetooth LE RSSI signal strength.
     * Useful indoors or in crowds where GPS precision degrades.
     */
    fun estimateBleDistanceMeters(rssiDbm: Int): Double {
        val txPowerAt1m = -59.0
        val pathLossExponent = 2.2
        val ratio = (txPowerAt1m - rssiDbm) / (10.0 * pathLossExponent)
        return 10.0.pow(ratio).coerceIn(0.5, 45.0)
    }

    /**
     * Combines GPS distance and recent BLE RSSI (if fresh) to determine proximity state.
     */
    fun resolveProximityTier(
        gpsDistanceMeters: Double?,
        bleRssiDbm: Int?,
        bleFresh: Boolean
    ): ProximityTier {
        if (bleFresh && bleRssiDbm != null) {
            if (bleRssiDbm >= -58) return ProximityTier.ARRIVED
            if (bleRssiDbm >= -69) return ProximityTier.CLOSE
            if (bleRssiDbm >= -80) return ProximityTier.APPROACHING
        }
        val dist = gpsDistanceMeters ?: return ProximityTier.FAR
        return when {
            dist <= 8.0 -> ProximityTier.ARRIVED
            dist <= 25.0 -> ProximityTier.CLOSE
            dist <= 80.0 -> ProximityTier.APPROACHING
            else -> ProximityTier.FAR
        }
    }

    /**
     * Trimmed-median smoothing over recent BLE RSSI samples to prevent +/-10 dBm indoor spikes.
     */
    fun smoothRssi(samples: List<Int>): Int? {
        if (samples.isEmpty()) return null
        if (samples.size <= 2) return samples.sum() / samples.size
        val sorted = samples.sorted()
        val trimmed = if (sorted.size >= 5) sorted.subList(1, sorted.size - 1) else sorted
        return trimmed.sum() / trimmed.size
    }

    fun isMemberLeftBehind(
        distanceMeters: Double,
        maxGapMeters: Int,
        lastMovingMs: Long,
        nowMs: Long,
        stoppedTimeoutMs: Long = 120_000L
    ): Boolean {
        val tooFar = distanceMeters > maxGapMeters
        val stoppedTooLong = (nowMs - lastMovingMs) > stoppedTimeoutMs && distanceMeters > 60.0
        return tooFar || stoppedTooLong
    }
}
