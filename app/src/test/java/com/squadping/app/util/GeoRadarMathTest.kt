package com.squadping.app.util

import com.squadping.app.model.ProximityTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoRadarMathTest {

    @Test
    fun distanceMeters_knownPoints_isAccurate() {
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
    fun autoRadarZoom_scalesCleanlyToNearestStep() {
        assertEquals(50.0, GeoRadarMath.computeAutoRadarMaxMeters(listOf(18.0, 30.0), 250), 0.1)
        assertEquals(200.0, GeoRadarMath.computeAutoRadarMaxMeters(listOf(120.0), 250), 0.1)
        assertEquals(500.0, GeoRadarMath.computeAutoRadarMaxMeters(listOf(350.0), 250), 0.1)
    }

    @Test
    fun proximityTier_resolvesBleAndGpsCorrectly() {
        assertEquals(ProximityTier.ARRIVED, GeoRadarMath.resolveProximityTier(15.0, -54, bleFresh = true))
        assertEquals(ProximityTier.CLOSE, GeoRadarMath.resolveProximityTier(18.0, null, bleFresh = false))
        assertEquals(ProximityTier.APPROACHING, GeoRadarMath.resolveProximityTier(55.0, -76, bleFresh = true))
        assertEquals(ProximityTier.FAR, GeoRadarMath.resolveProximityTier(180.0, -88, bleFresh = false))
    }

    @Test
    fun leftBehind_triggersOnExcessGapOrStoppedTooLong() {
        val now = 300_000L
        assertFalse(GeoRadarMath.isMemberLeftBehind(120.0, 350, now - 10_000L, now))
        assertTrue(GeoRadarMath.isMemberLeftBehind(420.0, 350, now - 10_000L, now))
        assertTrue(GeoRadarMath.isMemberLeftBehind(120.0, 350, now - 150_000L, now))
    }

    @Test
    fun smoothRssi_dropsOutliersAndReturnsTrimmedMean() {
        assertNull(GeoRadarMath.smoothRssi(emptyList()))
        assertEquals(-68, GeoRadarMath.smoothRssi(listOf(-68)))
        assertEquals(-69, GeoRadarMath.smoothRssi(listOf(-70, -68)))
        // 5 samples with one sharp spike (-30) and one deep dip (-99): drops extremes cleanly
        val smoothed = GeoRadarMath.smoothRssi(listOf(-72, -30, -70, -99, -69))
        assertEquals(-70, smoothed)
    }
}
