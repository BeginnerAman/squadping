package com.squadping.app.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SquadModelsTest {

    @Test
    fun squadConfig_normalizesChannelAndMatchesBeaconAndBleHashes() {
        val deviceA = SquadConfig(riderId = "a", callsign = "UserA", squadCode = " trip 42! ")
        val deviceB = SquadConfig(riderId = "b", callsign = "UserB", squadCode = "TRIP42")

        assertEquals("TRIP42", deviceA.normalizedCode)
        assertEquals(deviceA.normalizedChannelId, deviceB.normalizedChannelId)
        assertEquals(deviceA.beaconColorIndex, deviceB.beaconColorIndex)
        assertEquals(deviceA.bleChannelHash, deviceB.bleChannelHash)
        assertTrue(deviceA.beaconColorIndex in 0 until 5)
    }

    @Test
    fun signalLabels_adaptPerModeCleanly() {
        assertEquals("Meet Here", TacticalSignalType.QUICK_ONE.labelFor(SquadMode.FRIENDS_HANGOUT))
        assertEquals("At Gate", TacticalSignalType.QUICK_ONE.labelFor(SquadMode.CROWD_EVENT))
        assertEquals("Tea Stop", TacticalSignalType.QUICK_ONE.labelFor(SquadMode.TRAVEL_TRAIN))
        assertEquals("Break", TacticalSignalType.QUICK_ONE.labelFor(SquadMode.RIDE_TREK))

        assertFalse(SquadMode.FRIENDS_HANGOUT.showSpeedMetrics)
        assertTrue(SquadMode.RIDE_TREK.showSpeedMetrics)
    }
}
