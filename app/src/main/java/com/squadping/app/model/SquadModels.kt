package com.squadping.app.model

import kotlin.math.absoluteValue

enum class SquadMode(
    val title: String,
    val subtitle: String,
    val defaultMaxGapMeters: Int,
    val showSpeedMetrics: Boolean
) {
    FRIENDS_HANGOUT("Friends", "Campus, park & fun", 250, false),
    CROWD_EVENT("Crowd", "Concert, mall & mela", 180, false),
    TRAVEL_TRAIN("Travel", "Train, bus & trip", 300, true),
    RIDE_TREK("Ride & Trek", "Convoy & trail", 400, true)
}

enum class TacticalSignalType(
    val isUrgent: Boolean
) {
    QUICK_ONE(false),
    QUICK_TWO(true),
    QUICK_THREE(true),
    QUICK_FOUR(true),
    SOS_EMERGENCY(true),
    BUZZ_NUDGE(false);

    fun labelFor(mode: SquadMode): String = when (this) {
        QUICK_ONE -> when (mode) {
            SquadMode.FRIENDS_HANGOUT -> "Meet Here"
            SquadMode.CROWD_EVENT -> "At Gate"
            SquadMode.TRAVEL_TRAIN -> "Tea Stop"
            SquadMode.RIDE_TREK -> "Break"
        }
        QUICK_TWO -> when (mode) {
            SquadMode.FRIENDS_HANGOUT -> "On My Way"
            SquadMode.CROWD_EVENT -> "Found Spot"
            SquadMode.TRAVEL_TRAIN -> "Next Stop"
            SquadMode.RIDE_TREK -> "Hazard"
        }
        QUICK_THREE -> when (mode) {
            SquadMode.FRIENDS_HANGOUT -> "Ping Me"
            SquadMode.CROWD_EVENT -> "Need Help"
            SquadMode.TRAVEL_TRAIN -> "Need Help"
            SquadMode.RIDE_TREK -> "Assistance"
        }
        QUICK_FOUR -> when (mode) {
            SquadMode.FRIENDS_HANGOUT -> "Wait Up"
            SquadMode.CROWD_EVENT -> "Wait Here"
            SquadMode.TRAVEL_TRAIN -> "Hold On"
            SquadMode.RIDE_TREK -> "Wait Up"
        }
        SOS_EMERGENCY -> "Emergency SOS"
        BUZZ_NUDGE -> "Looking for you"
    }

    fun alertMessageFor(mode: SquadMode): String = when (this) {
        SOS_EMERGENCY -> "EMERGENCY SOS TRIGGERED"
        BUZZ_NUDGE -> "Friend is buzzing to locate you"
        else -> "${labelFor(mode)} signal"
    }
}

enum class DeleteTargetKind {
    CHAT,
    VOICE_CLIP
}

enum class ProximityTier {
    FAR,
    APPROACHING,
    CLOSE,
    ARRIVED
}

data class SquadConfig(
    val riderId: String,
    val callsign: String,
    val squadCode: String,
    val mode: SquadMode = SquadMode.FRIENDS_HANGOUT,
    val maxGapMeters: Int = 250,
    val radioFxEnabled: Boolean = true
) {
    val normalizedChannelId: String
        get() = "com.squadping.mesh." + normalizedCode

    val normalizedCode: String
        get() = squadCode
            .trim()
            .uppercase()
            .replace(Regex("[^A-Z0-9_-]"), "")
            .ifEmpty { "OPEN" }

    val beaconColorIndex: Int
        get() = normalizedCode.hashCode().absoluteValue % 5

    /**
     * Compact 4-byte channel tag advertised over BLE for indoor proximity RSSI matching.
     */
    val bleChannelHash: Int
        get() = normalizedCode.hashCode()
}

data class SquadMember(
    val riderId: String,
    val callsign: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val speedKmh: Float = 0f,
    val batteryPct: Int = -1,
    val lastSeenMs: Long = System.currentTimeMillis(),
    val lastMovingMs: Long = System.currentTimeMillis(),
    val hops: Int = 1,
    val isDirectPeer: Boolean = false,
    val isConnected: Boolean = true,
    val allowBuzz: Boolean = false,
    val bleRssiDbm: Int? = null,
    val bleLastSeenMs: Long = 0L,
    val activeSignal: TacticalSignalType? = null,
    val activeSignalAtMs: Long = 0L
)

data class SquadAlert(
    val id: String,
    val senderId: String = "",
    val senderName: String,
    val message: String,
    val isUrgent: Boolean,
    val isSos: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SavedSpotPin(
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val pinnedAtMs: Long = System.currentTimeMillis()
)

data class SquadChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long,
    val isMine: Boolean,
    val hops: Int = 0
)

data class VoiceClipItem(
    val id: String,
    val senderId: String,
    val senderName: String,
    val timestampMs: Long,
    val durationMs: Long,
    val isMine: Boolean,
    val pcmBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VoiceClipItem) return false
        return id == other.id && senderId == other.senderId && pcmBytes.contentEquals(other.pcmBytes)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + senderId.hashCode()
        result = 31 * result + pcmBytes.contentHashCode()
        return result
    }
}

data class SquadUiState(
    val isActive: Boolean = false,
    val config: SquadConfig? = null,
    val statusText: String = "Offline",
    val hardwareWarning: String? = null,
    val directPeerCount: Int = 0,
    val members: Map<String, SquadMember> = emptyMap(),
    val trackedMemberId: String? = null,
    val savedPin: SavedSpotPin? = null,
    val isTrackingPin: Boolean = false,
    val selfLat: Double? = null,
    val selfLon: Double? = null,
    val selfAccuracyMeters: Float? = null,
    val selfSpeedKmh: Float = 0f,
    val selfHeadingDeg: Float = 0f,
    val selfBatteryPct: Int = 100,
    val hasGpsLock: Boolean = false,
    val allowIncomingBuzz: Boolean = false,
    val isVoiceMuted: Boolean = false,
    val useBluetoothHeadsetMic: Boolean = false,
    val isTransmittingVoice: Boolean = false,
    val isVoiceLocked: Boolean = false,
    val micLevel: Float = 0f,
    val radioFxEnabled: Boolean = true,
    val activeSpeakerId: String? = null,
    val activeSpeakerName: String? = null,
    val latestAlert: SquadAlert? = null,
    val chatMessages: List<SquadChatMessage> = emptyList(),
    val voiceClips: List<VoiceClipItem> = emptyList(),
    val hasUnreadActivity: Boolean = false,
    val playingClipId: String? = null,
    val breadcrumbs: List<Pair<Double, Double>> = emptyList(),
    val packetsRelayed: Int = 0
)
