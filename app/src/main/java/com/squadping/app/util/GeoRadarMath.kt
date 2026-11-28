package com.squadping.app.util

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure offline spherical geometry and safety calculations for the Squad Radar.
 * Requires zero map APIs or internet connectivity.
 */
object GeoRadarMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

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
