package com.squadping.app.mesh

import com.squadping.app.audio.ImaAdpcmCodec
import com.squadping.app.model.DeleteTargetKind
import com.squadping.app.model.TacticalSignalType
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

sealed class MeshPacket {
    abstract val msgId: Long
    abstract val originId: String
    abstract val callsign: String
    abstract val ttl: Int
    abstract val hopCount: Int

    abstract fun withNextHop(): MeshPacket

    data class Beacon(
        override val msgId: Long,
        override val originId: String,
        override val callsign: String,
        override val ttl: Int,
        override val hopCount: Int,
        val latitude: Double,
        val longitude: Double,
        val speedKmh: Float,
        val batteryPct: Int,
        val allowBuzz: Boolean,
        val timestampMs: Long
    ) : MeshPacket() {
        override fun withNextHop() = copy(ttl = ttl - 1, hopCount = hopCount + 1)
    }

    data class Signal(
        override val msgId: Long,
        override val originId: String,
        override val callsign: String,
        override val ttl: Int,
        override val hopCount: Int,
        val signalType: TacticalSignalType,
        val targetRiderId: String = "",
        val timestampMs: Long
    ) : MeshPacket() {
        override fun withNextHop() = copy(ttl = ttl - 1, hopCount = hopCount + 1)
    }

    data class Voice(
        override val msgId: Long,
        override val originId: String,
        override val callsign: String,
        override val ttl: Int,
        override val hopCount: Int,
        val sessionId: Long,
        val pcmAudio: ByteArray
    ) : MeshPacket() {
        override fun withNextHop() = copy(ttl = ttl - 1, hopCount = hopCount + 1)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Voice) return false
            return msgId == other.msgId &&
                sessionId == other.sessionId &&
                originId == other.originId &&
                callsign == other.callsign &&
                ttl == other.ttl &&
                hopCount == other.hopCount &&
                pcmAudio.contentEquals(other.pcmAudio)
        }

        override fun hashCode(): Int {
            var result = msgId.hashCode()
            result = 31 * result + sessionId.hashCode()
            result = 31 * result + originId.hashCode()
            result = 31 * result + pcmAudio.contentHashCode()
            return result
        }
    }

    data class Chat(
        override val msgId: Long,
        override val originId: String,
        override val callsign: String,
        override val ttl: Int,
        override val hopCount: Int,
        val text: String,
        val timestampMs: Long
    ) : MeshPacket() {
        override fun withNextHop() = copy(ttl = ttl - 1, hopCount = hopCount + 1)
    }

    data class Delete(
        override val msgId: Long,
        override val originId: String,
        override val callsign: String,
        override val ttl: Int,
        override val hopCount: Int,
        val targetId: String,
        val kind: DeleteTargetKind
    ) : MeshPacket() {
        override fun withNextHop() = copy(ttl = ttl - 1, hopCount = hopCount + 1)
    }
}

/**
 * Compact binary codec for multi-hop BLE / Wi-Fi Direct mesh packets (v2).
 */
object PacketCodec {
    private const val MAGIC: Byte = 0x54 // 'T' (v2 protocol)
    private const val TYPE_BEACON: Byte = 1
    private const val TYPE_SIGNAL: Byte = 2
    private const val TYPE_VOICE: Byte = 3
    private const val TYPE_CHAT: Byte = 4
    private const val TYPE_DELETE: Byte = 5
    private const val TYPE_VOICE_ADPCM: Byte = 6
    private const val MAX_STRING_BYTES = 64
    private const val MAX_CHAT_BYTES = 512
    private const val MAX_VOICE_BYTES = 16_384

    fun encode(packet: MeshPacket): ByteArray {
        val originBytes = utf8Bounded(packet.originId, MAX_STRING_BYTES)
        val nameBytes = utf8Bounded(packet.callsign, MAX_STRING_BYTES)
        val compressedVoice = if (packet is MeshPacket.Voice) ImaAdpcmCodec.encode(packet.pcmAudio) else ByteArray(0)
        val extraBytes = when (packet) {
            is MeshPacket.Chat -> utf8Bounded(packet.text, MAX_CHAT_BYTES)
            is MeshPacket.Signal -> utf8Bounded(packet.targetRiderId, MAX_STRING_BYTES)
            is MeshPacket.Delete -> utf8Bounded(packet.targetId, MAX_STRING_BYTES)
            else -> ByteArray(0)
        }

        val headerSize = 1 + 1 + 1 + 1 + 8 + 2 + originBytes.size + 2 + nameBytes.size
        val bodySize = when (packet) {
            is MeshPacket.Beacon -> 8 + 8 + 4 + 4 + 1 + 8
            is MeshPacket.Signal -> 1 + 8 + 2 + extraBytes.size
            is MeshPacket.Voice -> 8 + 4 + compressedVoice.size
            is MeshPacket.Chat -> 8 + 2 + extraBytes.size
            is MeshPacket.Delete -> 1 + 2 + extraBytes.size
        }

        val buffer = ByteBuffer.allocate(headerSize + bodySize)
        buffer.put(MAGIC)
        buffer.put(
            when (packet) {
                is MeshPacket.Beacon -> TYPE_BEACON
                is MeshPacket.Signal -> TYPE_SIGNAL
                is MeshPacket.Voice -> TYPE_VOICE_ADPCM
                is MeshPacket.Chat -> TYPE_CHAT
                is MeshPacket.Delete -> TYPE_DELETE
            }
        )
        buffer.put(packet.ttl.coerceIn(0, 127).toByte())
        buffer.put(packet.hopCount.coerceIn(0, 127).toByte())
        buffer.putLong(packet.msgId)
        buffer.putShort(originBytes.size.toShort())
        buffer.put(originBytes)
        buffer.putShort(nameBytes.size.toShort())
        buffer.put(nameBytes)

        when (packet) {
            is MeshPacket.Beacon -> {
                buffer.putDouble(packet.latitude)
                buffer.putDouble(packet.longitude)
                buffer.putFloat(packet.speedKmh)
                buffer.putInt(packet.batteryPct)
                buffer.put(if (packet.allowBuzz) 1.toByte() else 0.toByte())
                buffer.putLong(packet.timestampMs)
            }
            is MeshPacket.Signal -> {
                buffer.put(packet.signalType.ordinal.toByte())
                buffer.putLong(packet.timestampMs)
                buffer.putShort(extraBytes.size.toShort())
                buffer.put(extraBytes)
            }
            is MeshPacket.Voice -> {
                buffer.putLong(packet.sessionId)
                buffer.putInt(compressedVoice.size)
                buffer.put(compressedVoice)
            }
            is MeshPacket.Chat -> {
                buffer.putLong(packet.timestampMs)
                buffer.putShort(extraBytes.size.toShort())
                buffer.put(extraBytes)
            }
            is MeshPacket.Delete -> {
                buffer.put(packet.kind.ordinal.toByte())
                buffer.putShort(extraBytes.size.toShort())
                buffer.put(extraBytes)
            }
        }
        return buffer.array()
    }

    fun decode(bytes: ByteArray): MeshPacket? {
        return try {
            if (bytes.size < 16) return null
            val buffer = ByteBuffer.wrap(bytes)
            if (buffer.get() != MAGIC) return null

            val type = buffer.get()
            val ttl = buffer.get().toInt()
            val hopCount = buffer.get().toInt()
            val msgId = buffer.getLong()

            val originLen = buffer.getShort().toInt()
            if (originLen < 0 || originLen > MAX_STRING_BYTES || buffer.remaining() < originLen + 2) return null
            val originBytes = ByteArray(originLen)
            buffer.get(originBytes)
            val originId = String(originBytes, StandardCharsets.UTF_8)

            val nameLen = buffer.getShort().toInt()
            if (nameLen < 0 || nameLen > MAX_STRING_BYTES || buffer.remaining() < nameLen) return null
            val nameBytes = ByteArray(nameLen)
            buffer.get(nameBytes)
            val callsign = String(nameBytes, StandardCharsets.UTF_8)

            when (type) {
                TYPE_BEACON -> {
                    if (buffer.remaining() < 33) return null
                    MeshPacket.Beacon(
                        msgId = msgId,
                        originId = originId,
                        callsign = callsign,
                        ttl = ttl,
                        hopCount = hopCount,
                        latitude = buffer.getDouble(),
                        longitude = buffer.getDouble(),
                        speedKmh = buffer.getFloat(),
                        batteryPct = buffer.getInt(),
                        allowBuzz = buffer.get() == 1.toByte(),
                        timestampMs = buffer.getLong()
                    )
                }
                TYPE_SIGNAL -> {
                    if (buffer.remaining() < 11) return null
                    val ordinal = buffer.get().toInt()
                    val signalType = TacticalSignalType.entries.getOrNull(ordinal) ?: return null
                    val timestampMs = buffer.getLong()
                    val targetLen = buffer.getShort().toInt()
                    if (targetLen < 0 || targetLen > MAX_STRING_BYTES || buffer.remaining() < targetLen) return null
                    val targetBytes = ByteArray(targetLen)
                    buffer.get(targetBytes)
                    MeshPacket.Signal(
                        msgId = msgId,
                        originId = originId,
                        callsign = callsign,
                        ttl = ttl,
                        hopCount = hopCount,
                        signalType = signalType,
                        targetRiderId = String(targetBytes, StandardCharsets.UTF_8),
                        timestampMs = timestampMs
                    )
                }
                TYPE_VOICE -> {
                    if (buffer.remaining() < 12) return null
                    val sessionId = buffer.getLong()
                    val pcmLen = buffer.getInt()
                    if (pcmLen <= 0 || pcmLen > MAX_VOICE_BYTES || buffer.remaining() < pcmLen) return null
                    val pcm = ByteArray(pcmLen)
                    buffer.get(pcm)
                    MeshPacket.Voice(
                        msgId = msgId,
                        originId = originId,
                        callsign = callsign,
                        ttl = ttl,
                        hopCount = hopCount,
                        sessionId = sessionId,
                        pcmAudio = pcm
                    )
                }
                TYPE_VOICE_ADPCM -> {
                    if (buffer.remaining() < 12) return null
                    val sessionId = buffer.getLong()
                    val adpcmLen = buffer.getInt()
                    if (adpcmLen <= 0 || adpcmLen > MAX_VOICE_BYTES || buffer.remaining() < adpcmLen) return null
                    val adpcm = ByteArray(adpcmLen)
                    buffer.get(adpcm)
                    val decodedPcm = ImaAdpcmCodec.decode(adpcm)
                    if (decodedPcm.isEmpty()) return null
                    MeshPacket.Voice(
                        msgId = msgId,
                        originId = originId,
                        callsign = callsign,
                        ttl = ttl,
                        hopCount = hopCount,
                        sessionId = sessionId,
                        pcmAudio = decodedPcm
                    )
                }
                TYPE_CHAT -> {
                    if (buffer.remaining() < 10) return null
                    val timestampMs = buffer.getLong()
                    val textLen = buffer.getShort().toInt()
                    if (textLen < 0 || textLen > MAX_CHAT_BYTES || buffer.remaining() < textLen) return null
                    val textBytes = ByteArray(textLen)
                    buffer.get(textBytes)
                    MeshPacket.Chat(
                        msgId = msgId,
                        originId = originId,
                        callsign = callsign,
                        ttl = ttl,
                        hopCount = hopCount,
                        text = String(textBytes, StandardCharsets.UTF_8),
                        timestampMs = timestampMs
                    )
                }
                TYPE_DELETE -> {
                    if (buffer.remaining() < 3) return null
                    val kindOrdinal = buffer.get().toInt()
                    val kind = DeleteTargetKind.entries.getOrNull(kindOrdinal) ?: return null
                    val targetLen = buffer.getShort().toInt()
                    if (targetLen < 0 || targetLen > MAX_STRING_BYTES || buffer.remaining() < targetLen) return null
                    val targetBytes = ByteArray(targetLen)
                    buffer.get(targetBytes)
                    MeshPacket.Delete(
                        msgId = msgId,
                        originId = originId,
                        callsign = callsign,
                        ttl = ttl,
                        hopCount = hopCount,
                        targetId = String(targetBytes, StandardCharsets.UTF_8),
                        kind = kind
                    )
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun utf8Bounded(value: String, maxBytes: Int): ByteArray {
        val raw = value.toByteArray(StandardCharsets.UTF_8)
        if (raw.size <= maxBytes) return raw
        var count = maxBytes
        while (count > 0 && (raw[count].toInt() and 0xC0) == 0x80) {
            count--
        }
        return raw.copyOf(count)
    }
}
