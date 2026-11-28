package com.squadping.app.model

enum class SquadMode(val label: String, val defaultMaxGapMeters: Int) {
    BIKE_CONVOY("Bike Convoy", 350),
    TREK_FESTIVAL("Trek / Event", 200)
}

enum class TacticalSignalType(
    val shortLabel: String,
    val emoji: String,
    val alertText: String,
    val isUrgent: Boolean
) {
    CHAI_BREAK("Break", "☕", "Chai / Rest Break!", false),
    HAZARD_AHEAD("Hazard", "⚠️", "Hazard / Police Ahead!", true),
    NEED_HELP("Help", "🔧", "Puncture / Gear Help!", true),
    WAIT_UP("Wait Up", "🛑", "Hold On — Wait Up!", true),
    SOS_EMERGENCY("SOS", "🆘", "EMERGENCY SOS BEACON!", true)
}

data class SquadConfig(
    val riderId: String,
    val callsign: String,
    val squadCode: String,
    val mode: SquadMode = SquadMode.BIKE_CONVOY,
    val maxGapMeters: Int = 350
) {
    val normalizedChannelId: String
        get() = "com.squadping.mesh." + squadCode
            .trim()
            .uppercase()
            .replace(Regex("[^A-Z0-9_-]"), "")
            .ifEmpty { "OPEN" }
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
    val activeSignal: TacticalSignalType? = null,
    val activeSignalAtMs: Long = 0L
)

data class SquadAlert(
    val id: String,
    val senderName: String,
    val message: String,
    val isUrgent: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SquadUiState(
    val isActive: Boolean = false,
    val config: SquadConfig? = null,
    val statusText: String = "Offline",
    val directPeerCount: Int = 0,
    val members: Map<String, SquadMember> = emptyMap(),
    val selfLat: Double? = null,
    val selfLon: Double? = null,
    val selfSpeedKmh: Float = 0f,
    val selfHeadingDeg: Float = 0f,
    val selfBatteryPct: Int = 100,
    val hasGpsLock: Boolean = false,
    val isTransmittingVoice: Boolean = false,
    val isVoiceLocked: Boolean = false,
    val activeSpeakerName: String? = null,
    val latestAlert: SquadAlert? = null,
    val breadcrumbs: List<Pair<Double, Double>> = emptyList(),
    val packetsRelayed: Int = 0
)
