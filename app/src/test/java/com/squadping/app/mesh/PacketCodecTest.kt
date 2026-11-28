package com.squadping.app.mesh

import com.squadping.app.model.TacticalSignalType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketCodecTest {

    @Test
    fun beaconPacket_roundTripPreservesFields() {
        val original = MeshPacket.Beacon(
            msgId = 987654321L,
            originId = "rider-1",
            callsign = "Aman",
            ttl = 3,
            hopCount = 0,
            latitude = 32.2432,
            longitude = 77.1892,
            speedKmh = 58.5f,
            batteryPct = 82,
            timestampMs = 1700000000000L
        )
        val decoded = PacketCodec.decode(PacketCodec.encode(original)) as? MeshPacket.Beacon
        assertNotNull(decoded)
        assertEquals(original.msgId, decoded!!.msgId)
        assertEquals(original.originId, decoded.originId)
        assertEquals(original.callsign, decoded.callsign)
        assertEquals(original.latitude, decoded.latitude, 0.00001)
        assertEquals(original.longitude, decoded.longitude, 0.00001)
        assertEquals(original.speedKmh, decoded.speedKmh, 0.01f)
        assertEquals(original.batteryPct, decoded.batteryPct)
    }

    @Test
    fun signalAndVoicePackets_roundTripAndHopIncrementWork() {
        val sig = MeshPacket.Signal(
            msgId = 42L,
            originId = "user-2",
            callsign = "Vikram",
            ttl = 3,
            hopCount = 0,
            signalType = TacticalSignalType.QUICK_TWO,
            timestampMs = 1700000123456L
        )
        val hoppedSig = sig.withNextHop()
        val decodedSig = PacketCodec.decode(PacketCodec.encode(hoppedSig)) as? MeshPacket.Signal
        assertNotNull(decodedSig)
        assertEquals(2, decodedSig!!.ttl)
        assertEquals(1, decodedSig.hopCount)
        assertEquals(TacticalSignalType.QUICK_TWO, decodedSig.signalType)

        val pcm = byteArrayOf(10, -20, 30, -40, 50, 60)
        val voice = MeshPacket.Voice(
            msgId = 77L,
            originId = "user-3",
            callsign = "Rohan",
            ttl = 3,
            hopCount = 1,
            pcmAudio = pcm
        )
        val decodedVoice = PacketCodec.decode(PacketCodec.encode(voice)) as? MeshPacket.Voice
        assertNotNull(decodedVoice)
        assertArrayEquals(pcm, decodedVoice!!.pcmAudio)
    }

    @Test
    fun chatPacket_roundTripsUnicodeAndBoundsLongTextSafely() {
        val unicodeChat = MeshPacket.Chat(
            msgId = 555L,
            originId = "friend-9",
            callsign = "Neha",
            ttl = 3,
            hopCount = 0,
            text = "Chai stall gate 2 par aao sab!",
            timestampMs = 1700000555000L
        )
        val decoded = PacketCodec.decode(PacketCodec.encode(unicodeChat)) as? MeshPacket.Chat
        assertNotNull(decoded)
        assertEquals(unicodeChat.text, decoded!!.text)
        assertEquals("Neha", decoded.callsign)

        // Multi-byte UTF-8 boundary truncation should decode without crashing
        val hugeText = "आ".repeat(300)
        val hugeChat = unicodeChat.copy(msgId = 556L, text = hugeText)
        val decodedHuge = PacketCodec.decode(PacketCodec.encode(hugeChat)) as? MeshPacket.Chat
        assertNotNull(decodedHuge)
        assertTrue(decodedHuge!!.text.isNotEmpty())
        assertTrue(decodedHuge.text.toByteArray(Charsets.UTF_8).size <= 512)
    }

    @Test
    fun corruptedBytes_returnNullSafely() {
        assertNull(PacketCodec.decode(byteArrayOf(0x00, 0x01, 0x02)))
        assertNull(PacketCodec.decode(byteArrayOf()))
        // Valid magic, truncated header
        assertNull(PacketCodec.decode(byteArrayOf(0x53, 0x04, 0x03, 0x00)))
    }
}
