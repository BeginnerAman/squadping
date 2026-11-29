package com.squadping.app.audio

import java.nio.ByteBuffer

/**
 * Pure-Kotlin 4:1 IMA-ADPCM audio codec for 16-bit mono PCM.
 * Shrinks 8 kHz voice bandwidth from 16 KB/s down to ~4 KB/s with zero native libraries.
 */
object ImaAdpcmCodec {

    private val INDEX_TABLE = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val STEP_TABLE = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    fun encode(pcm16Le: ByteArray): ByteArray {
        val sampleCount = pcm16Le.size / 2
        if (sampleCount <= 0) return ByteArray(0)

        var predictor = readSampleLe(pcm16Le, 0)
        var stepIndex = 0
        val nibbleCount = (sampleCount - 1).coerceAtLeast(0)
        val packedBytes = (nibbleCount + 1) / 2
        val out = ByteBuffer.allocate(5 + packedBytes)
        out.putShort(sampleCount.toShort())
        out.putShort(predictor.toShort())
        out.put(stepIndex.toByte())

        var currentByte = 0
        var highNibble = false
        for (i in 1 until sampleCount) {
            val sample = readSampleLe(pcm16Le, i)
            var step = STEP_TABLE[stepIndex]
            var diff = sample - predictor
            var nibble = 0
            if (diff < 0) {
                nibble = 8
                diff = -diff
            }
            if (diff >= step) {
                nibble = nibble or 4
                diff -= step
            }
            if (diff >= step shr 1) {
                nibble = nibble or 2
                diff -= step shr 1
            }
            if (diff >= step shr 2) {
                nibble = nibble or 1
            }

            // Reconstruct predictor identically to decoder
            var delta = step shr 3
            if ((nibble and 4) != 0) delta += step
            if ((nibble and 2) != 0) delta += step shr 1
            if ((nibble and 1) != 0) delta += step shr 2
            predictor = if ((nibble and 8) != 0) {
                (predictor - delta).coerceIn(-32768, 32767)
            } else {
                (predictor + delta).coerceIn(-32768, 32767)
            }

            stepIndex = (stepIndex + INDEX_TABLE[nibble]).coerceIn(0, 88)

            if (!highNibble) {
                currentByte = nibble and 0x0F
                highNibble = true
            } else {
                currentByte = currentByte or ((nibble and 0x0F) shl 4)
                out.put(currentByte.toByte())
                currentByte = 0
                highNibble = false
            }
        }
        if (highNibble) {
            out.put(currentByte.toByte())
        }
        return out.array()
    }

    fun decode(adpcm: ByteArray): ByteArray {
        if (adpcm.size < 5) return ByteArray(0)
        val buf = ByteBuffer.wrap(adpcm)
        val sampleCount = buf.getShort().toInt() and 0xFFFF
        if (sampleCount <= 0 || sampleCount > 32_768) return ByteArray(0)

        var predictor = buf.getShort().toInt()
        var stepIndex = (buf.get().toInt() and 0xFF).coerceIn(0, 88)

        val pcmOut = ByteArray(sampleCount * 2)
        writeSampleLe(pcmOut, 0, predictor)

        var outIndex = 1
        while (outIndex < sampleCount && buf.hasRemaining()) {
            val packed = buf.get().toInt() and 0xFF
            for (shift in intArrayOf(0, 4)) {
                if (outIndex >= sampleCount) break
                val nibble = (packed shr shift) and 0x0F
                val step = STEP_TABLE[stepIndex]
                var delta = step shr 3
                if ((nibble and 4) != 0) delta += step
                if ((nibble and 2) != 0) delta += step shr 1
                if ((nibble and 1) != 0) delta += step shr 2

                predictor = if ((nibble and 8) != 0) {
                    (predictor - delta).coerceIn(-32768, 32767)
                } else {
                    (predictor + delta).coerceIn(-32768, 32767)
                }
                stepIndex = (stepIndex + INDEX_TABLE[nibble]).coerceIn(0, 88)
                writeSampleLe(pcmOut, outIndex, predictor)
                outIndex++
            }
        }
        return pcmOut
    }

    private fun readSampleLe(pcm: ByteArray, index: Int): Int {
        val lo = pcm[index * 2].toInt() and 0xFF
        val hi = pcm[index * 2 + 1].toInt() shl 8
        return (hi or lo).toShort().toInt()
    }

    private fun writeSampleLe(pcm: ByteArray, index: Int, sample: Int) {
        pcm[index * 2] = (sample and 0xFF).toByte()
        pcm[index * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
    }
}
