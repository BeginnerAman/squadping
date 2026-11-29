package com.squadping.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ImaAdpcmCodecTest {

    @Test
    fun adpcm_compressesFourToOneAndPreservesSineWaveform() {
        val sampleCount = 1600 // 200ms @ 8kHz
        val pcm = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val s = (sin(2.0 * PI * 440.0 * i / 8000.0) * 14000.0).toInt()
            pcm[i * 2] = (s and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }

        val encoded = ImaAdpcmCodec.encode(pcm)
        assertTrue(encoded.size < pcm.size / 3)

        val decoded = ImaAdpcmCodec.decode(encoded)
        assertEquals(pcm.size, decoded.size)

        // Compute mean absolute error over full sine wave (< 5% of amplitude)
        var totalError = 0L
        for (i in 0 until sampleCount) {
            val orig = ((pcm[i * 2 + 1].toInt() shl 8) or (pcm[i * 2].toInt() and 0xFF)).toShort().toInt()
            val dec = ((decoded[i * 2 + 1].toInt() shl 8) or (decoded[i * 2].toInt() and 0xFF)).toShort().toInt()
            totalError += abs(orig - dec)
        }
        val avgError = totalError.toDouble() / sampleCount
        assertTrue("Expected low ADPCM error, got $avgError", avgError < 700.0)
    }

    @Test
    fun adpcm_handlesEmptyAndCorruptInputsSafely() {
        assertEquals(0, ImaAdpcmCodec.encode(ByteArray(0)).size)
        assertEquals(0, ImaAdpcmCodec.decode(ByteArray(2)).size)
    }
}
