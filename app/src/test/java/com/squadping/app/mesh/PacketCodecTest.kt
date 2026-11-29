package com.squadping.app.mesh

import com.squadping.app.model.DeleteTargetKind
import com.squadping.app.model.TacticalSignalType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class PacketCodecTest {

    @Test
    fun beaconPacket_roundTripPreservesFieldsAndAllowBuzz() {
        val original = MeshPacket.Beacon(
            msgId = 987654321L,
            originId = "user-1",
            callsign = "Rohan",
            ttl = 3,
            hopCount = 0,
            latitude = 32.2432,
            longitude = 77.1892,
            speedKmh = 58.5f,
            batteryPct = 82,
            allowBuzz = true,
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
        assertEquals(true, decoded.allowBuzz)
    }

    @Test
    fun signalBuzzAndVoiceSessionPackets_roundTripProperly() {
        val sig = MeshPacket.Signal(
            msgId = 42L,
            originId = "user-2",
            callsign = "Vikram",
            ttl = 3,
            hopCount = 0,
            signalType = TacticalSignalType.BUZZ_NUDGE,
            targetRiderId = "user-99",
            timestampMs = 1700000123456L
        )
        val hoppedSig = sig.withNextHop()
        val decodedSig = PacketCodec.decode(PacketCodec.encode(hoppedSig)) as? MeshPacket.Signal
        assertNotNull(decodedSig)
        assertEquals(2, decodedSig!!.ttl)
        assertEquals(1, decodedSig.hopCount)
        assertEquals(TacticalSignalType.BUZZ_NUDGE, decodedSig.signalType)
        assertEquals("user-99", decodedSig.targetRiderId)

        val sampleCount = 800
        val pcm = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val s = (sin(2.0 * PI * 440.0 * i / 8000.0) * 14_000.0).roundToInt()
            pcm[i * 2] = (s and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        val voice = MeshPacket.Voice(
            msgId = 77L,
            originId = "user-3",
            callsign = "Kabir",
            ttl = 3,
            hopCount = 1,
            sessionId = 999111L,
            pcmAudio = pcm
        )
        val encoded = PacketCodec.encode(voice)
        assertTrue(encoded.size < pcm.size / 2)

        val decodedVoice = PacketCodec.decode(encoded) as? MeshPacket.Voice
        assertNotNull(decodedVoice)
        assertEquals(999111L, decodedVoice!!.sessionId)
        assertEquals(pcm.size, decodedVoice.pcmAudio.size)

        var totalAbsError = 0L
        for (i in 0 until sampleCount) {
            val orig = (pcm[i * 2].toInt() and 0xFF) or (pcm[i * 2 + 1].toInt() shl 8)
            val dec = (decodedVoice.pcmAudio[i * 2].toInt() and 0xFF) or
                (decodedVoice.pcmAudio[i * 2 + 1].toInt() shl 8)
            totalAbsError += abs(orig.toShort().toInt() - dec.toShort().toInt())
        }
        val meanAbsError = totalAbsError.toDouble() / sampleCount
        assertTrue("ADPCM mean error too high: $meanAbsError", meanAbsError < 1500.0)
    }

    @Test
    fun chatAndDeletePackets_roundTripSafely() {
        val chat = MeshPacket.Chat(
            msgId = 555L,
            originId = "friend-9",
            callsign = "Neha",
            ttl = 3,
            hopCount = 0,
            text = "Gate 2 par milte hain!",
            timestampMs = 1700000555000L
        )
        val decodedChat = PacketCodec.decode(PacketCodec.encode(chat)) as? MeshPacket.Chat
        assertNotNull(decodedChat)
        assertEquals(chat.text, decodedChat!!.text)

        val delClip = MeshPacket.Delete(
            msgId = 556L,
            originId = "friend-9",
            callsign = "Neha",
            ttl = 3,
            hopCount = 0,
            targetId = "999111",
            kind = DeleteTargetKind.VOICE_CLIP
        )
        val decodedDel = PacketCodec.decode(PacketCodec.encode(delClip)) as? MeshPacket.Delete
        assertNotNull(decodedDel)
        assertEquals("999111", decodedDel!!.targetId)
        assertEquals(DeleteTargetKind.VOICE_CLIP, decodedDel.kind)

        val hugeText = "आ".repeat(300)
        val decodedHuge = PacketCodec.decode(PacketCodec.encode(chat.copy(text = hugeText))) as? MeshPacket.Chat
        assertNotNull(decodedHuge)
        assertTrue(decodedHuge!!.text.isNotEmpty())
        assertTrue(decodedHuge.text.toByteArray(Charsets.UTF_8).size <= 512)
    }

    @Test
    fun corruptedBytes_returnNullSafely() {
        assertNull(PacketCodec.decode(byteArrayOf(0x00, 0x01, 0x02)))
        assertNull(PacketCodec.decode(byteArrayOf()))
        assertNull(PacketCodec.decode(byteArrayOf(0x54, 0x05, 0x03, 0x00)))
    }
}
