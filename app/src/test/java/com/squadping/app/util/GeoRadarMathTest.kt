package com.squadping.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoRadarMathTest {

    @Test
    fun distanceMeters_knownPoints_isAccurate() {
        // ~111.19 meters per 0.001 degree latitude
        val d = GeoRadarMath.distanceMeters(28.6139, 77.2090, 28.6149, 77.2090)
        assertEquals(111.2, d, 1.5)
    }

    @Test
    fun bearingDegrees_dueEast_is90() {
        val bearing = GeoRadarMath.bearingDegrees(0.0, 0.0, 0.0, 0.01)
        assertEquals(90.0, bearing, 0.2)
    }

    @Test
    fun relativeAngleDegrees_wrapsProperly() {
        assertEquals(350.0, GeoRadarMath.relativeAngleDegrees(10.0, 20.0), 0.01)
        assertEquals(45.0, GeoRadarMath.relativeAngleDegrees(90.0, 45.0), 0.01)
    }

    @Test
    fun formatDistance_switchesFromMetersToKm() {
        assertEquals("240 m", GeoRadarMath.formatDistance(240.0))
        assertEquals("1.5 km", GeoRadarMath.formatDistance(1500.0))
    }

    @Test
    fun leftBehind_triggersOnExcessGapOrStoppedTooLong() {
        val now = 300_000L
        assertFalse(GeoRadarMath.isMemberLeftBehind(120.0, 350, now - 10_000L, now))
        assertTrue(GeoRadarMath.isMemberLeftBehind(420.0, 350, now - 10_000L, now))
        assertTrue(GeoRadarMath.isMemberLeftBehind(120.0, 350, now - 150_000L, now))
    }
}
