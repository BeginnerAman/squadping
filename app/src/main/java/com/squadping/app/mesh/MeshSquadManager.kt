package com.squadping.app.mesh

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.squadping.app.audio.HeadsetPttController
import com.squadping.app.audio.WalkieTalkieAudioEngine
import com.squadping.app.model.DeleteTargetKind
import com.squadping.app.model.ProximityTier
import com.squadping.app.model.SavedSpotPin
import com.squadping.app.model.SquadAlert
import com.squadping.app.model.SquadChatMessage
import com.squadping.app.model.SquadConfig
import com.squadping.app.model.SquadMember
import com.squadping.app.model.SquadMode
import com.squadping.app.model.SquadUiState
import com.squadping.app.model.TacticalSignalType
import com.squadping.app.model.VoiceClipItem
import com.squadping.app.service.SquadRuntime
import com.squadping.app.util.GeoRadarMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Core zero-network Squad Mesh engine (v2).
 * Handles Nearby Connections P2P_CLUSTER with auto-retry & discovery watchdog,
 * BLE RSSI proximity tracking, haptic target lock-on, opt-in safe buzz,
 * offline group chat, voice streaming with live mic level, and delete-for-everyone.
 */
class MeshSquadManager(private val appContext: Context) {

    companion object {
        private const val DEFAULT_TTL = 3
        private const val MAX_SEEN_IDS = 700
        private const val MAX_BREADCRUMBS = 200
        private const val MAX_CHAT_MESSAGES = 60
        private const val MAX_VOICE_CLIPS = 8
        private const val MAX_CLIP_BYTES = 192_000
        private const val MIN_CLIP_BYTES = 6_400
        private const val PEER_STALE_MS = 24_000L
        private const val RESCAN_WATCHDOG_MS = 20_000L
        private const val BUZZ_COOLDOWN_MS = 8_000L
        private const val MAX_CONNECT_RETRIES = 3
    }

    private data class IncomingVoiceAccumulator(
        val sessionId: Long,
        val senderId: String,
        val senderName: String,
        val stream: ByteArrayOutputStream
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectionsClient: ConnectionsClient = Nearby.getConnectionsClient(appContext)
    private val audioEngine = WalkieTalkieAudioEngine()
    private val headsetPttController = HeadsetPttController(appContext) {
        scope.launch { toggleTalkFromHeadset() }
    }

    private val _uiState = MutableStateFlow(SquadUiState())
    val uiState: StateFlow<SquadUiState> = _uiState.asStateFlow()

    private val connectedEndpoints = ConcurrentHashMap<String, String>() // endpointId -> riderId
    private val pendingEndpoints = ConcurrentHashMap.newKeySet<String>()
    private val endpointNames = ConcurrentHashMap<String, String>()
    private val retryCounts = ConcurrentHashMap<String, Int>()

    private val seenMsgIds: MutableSet<Long> = Collections.synchronizedSet(
        object : LinkedHashSet<Long>() {
            override fun add(element: Long): Boolean {
                if (size >= MAX_SEEN_IDS) {
                    val iterator = iterator()
                    if (iterator.hasNext()) {
                        iterator.next()
                        iterator.remove()
                    }
                }
                return super.add(element)
            }
        }
    )

    private val msgCounter = AtomicLong(System.currentTimeMillis() and 0xFFFFFL)
    private var beaconJob: Job? = null
    private var watchdogJob: Job? = null
    private var speakerClearJob: Job? = null
    private var lastGapAlertAtMs: Long = 0L
    private var lastBuzzSentAtMs: Long = 0L
    private var lastProximityTickMs: Long = 0L
    private var arrivedNotifiedForTargetId: String? = null
    private var isChatTabVisible: Boolean = false

    private val voiceBufferLock = Any()
    private var currentVoiceSessionId: Long = 0L
    private var outgoingVoiceBuffer = ByteArrayOutputStream()
    private val incomingVoiceBuffers = ConcurrentHashMap<String, IncomingVoiceAccumulator>()

    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    private val bluetoothManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val bleTracker = BleProximityTracker(appContext) { riderHash, rssi ->
        val now = System.currentTimeMillis()
        _uiState.update { state ->
            val match = state.members.values.firstOrNull { it.riderId.hashCode() == riderHash } ?: return@update state
            val updated = match.copy(bleRssiDbm = rssi, bleLastSeenMs = now)
            state.copy(members = state.members + (match.riderId to updated))
        }
        evaluateTrackedProximityFeedback()
    }

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var lastReportedHeadingDeg = -999f
    private var lastGoodLocation: Location? = null
    private var lastGoodLocationAtMs: Long = 0L

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val now = System.currentTimeMillis()
            if (!shouldAcceptLocation(location, now)) return

            lastGoodLocation = location
            lastGoodLocationAtMs = now
            val speedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
            val accuracy = if (location.hasAccuracy()) location.accuracy else null
            _uiState.update { state ->
                val updatedBreadcrumbs = if (state.breadcrumbs.isEmpty() ||
                    GeoRadarMath.distanceMeters(
                        state.breadcrumbs.last().first,
                        state.breadcrumbs.last().second,
                        location.latitude,
                        location.longitude
                    ) > 15.0
                ) {
                    (state.breadcrumbs + (location.latitude to location.longitude)).takeLast(MAX_BREADCRUMBS)
                } else {
                    state.breadcrumbs
                }
                state.copy(
                    selfLat = location.latitude,
                    selfLon = location.longitude,
                    selfAccuracyMeters = accuracy,
                    selfSpeedKmh = speedKmh,
                    hasGpsLock = location.provider == LocationManager.GPS_PROVIDER && (accuracy == null || accuracy <= 30f),
                    breadcrumbs = updatedBreadcrumbs
                )
            }
            evaluateTrackedProximityFeedback()
        }

        private fun shouldAcceptLocation(candidate: Location, nowMs: Long): Boolean {
            val current = lastGoodLocation
            val candAcc = if (candidate.hasAccuracy()) candidate.accuracy else 999f
            if (current == null) {
                return candidate.provider == LocationManager.GPS_PROVIDER || candAcc <= 65f
            }
            val currentAcc = if (current.hasAccuracy()) current.accuracy else 999f
            val ageMs = nowMs - lastGoodLocationAtMs
            // Never let coarse cell/Wi-Fi network updates jump over an active GPS fix
            if (candidate.provider == LocationManager.NETWORK_PROVIDER &&
                current.provider == LocationManager.GPS_PROVIDER &&
                ageMs < 30_000L
            ) {
                return false
            }
            // Reject noisy spikes when we already have a clear recent fix
            if (candAcc > 35f && currentAcc <= 25f && ageMs < 30_000L) {
                return false
            }
            return true
        }

        @Deprecated("Deprecated in Android API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val compassListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                val azimuthDeg = ((Math.toDegrees(orientationAngles[0].toDouble()).toFloat()) + 360f) % 360f
                val delta = abs(azimuthDeg - lastReportedHeadingDeg)
                val wrappedDelta = if (delta > 180f) 360f - delta else delta
                if (lastReportedHeadingDeg < 0f || wrappedDelta >= 2.5f) {
                    lastReportedHeadingDeg = azimuthDeg
                    _uiState.update { it.copy(selfHeadingDeg = azimuthDeg) }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            val packet = PacketCodec.decode(bytes) ?: return
            val selfId = _uiState.value.config?.riderId ?: return
            if (packet.originId == selfId) return
            if (!seenMsgIds.add(packet.msgId)) return

            if (connectedEndpoints[endpointId].isNullOrEmpty() && packet.hopCount == 0) {
                connectedEndpoints[endpointId] = packet.originId
            }
            handleIncomingPacket(packet, fromEndpointId = endpointId)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            pendingEndpoints.add(endpointId)
            val remoteRiderId = info.endpointName.substringBefore("|")
            endpointNames[endpointId] = remoteRiderId
            connectionsClient.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pendingEndpoints.remove(endpointId)
            if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                retryCounts.remove(endpointId)
                val riderId = endpointNames[endpointId].orEmpty()
                connectedEndpoints[endpointId] = riderId
                _uiState.update { state ->
                    val updatedMembers = if (riderId.isNotEmpty() && state.members.containsKey(riderId)) {
                        val m = state.members[riderId]!!.copy(isConnected = true, isDirectPeer = true, lastSeenMs = System.currentTimeMillis())
                        state.members + (riderId to m)
                    } else {
                        state.members
                    }
                    state.copy(
                        directPeerCount = connectedEndpoints.size,
                        members = updatedMembers,
                        statusText = "Mesh Active (${connectedEndpoints.size} direct)"
                    )
                }
                sendBeaconNow()
            } else {
                scheduleConnectionRetry(endpointId)
            }
        }

        override fun onDisconnected(endpointId: String) {
            pendingEndpoints.remove(endpointId)
            val riderId = connectedEndpoints.remove(endpointId) ?: endpointNames.remove(endpointId)
            _uiState.update { state ->
                val updatedMembers = if (!riderId.isNullOrEmpty() && state.members.containsKey(riderId)) {
                    val m = state.members[riderId]!!.copy(isConnected = false, isDirectPeer = false)
                    state.members + (riderId to m)
                } else {
                    state.members
                }
                state.copy(
                    directPeerCount = connectedEndpoints.size,
                    members = updatedMembers,
                    statusText = if (connectedEndpoints.isEmpty()) {
                        "Scanning (${state.config?.normalizedCode ?: "SQUAD"})..."
                    } else {
                        "Mesh Active (${connectedEndpoints.size} direct)"
                    }
                )
            }
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val config = _uiState.value.config ?: return
            if (connectedEndpoints.containsKey(endpointId) || pendingEndpoints.contains(endpointId)) return

            val remoteId = info.endpointName.substringBefore("|")
            endpointNames[endpointId] = remoteId
            val shouldInitiate = config.riderId < remoteId
            val delayMs = if (shouldInitiate) 0L else 1500L

            scope.launch {
                if (delayMs > 0L) delay(delayMs)
                attemptConnection(endpointId)
            }
        }

        override fun onEndpointLost(endpointId: String) {}
    }

    fun checkHardwareWarning(): String? {
        val btOn = bluetoothManager?.adapter?.isEnabled ?: false
        val locOn = LocationManagerCompat.isLocationEnabled(locationManager)
        return when {
            !btOn && !locOn -> "Turn ON Bluetooth & Location to scan nearby friends"
            !btOn -> "Turn ON Bluetooth in quick settings"
            !locOn -> "Turn ON Location in quick settings for radar & Nearby scan"
            else -> null
        }
    }

    fun refreshHardwareAndRescanIfNeeded() {
        val state = _uiState.value
        if (!state.isActive) return
        val previousWarning = state.hardwareWarning
        val currentWarning = checkHardwareWarning()
        if (currentWarning != previousWarning) {
            _uiState.update { it.copy(hardwareWarning = currentWarning) }
            if (previousWarning != null && currentWarning == null) {
                startSensorsAndLocation()
                rescanNow()
            }
        }
    }

    fun startSquad(config: SquadConfig) {
        if (_uiState.value.isActive) {
            stopSquad()
        }

        seenMsgIds.clear()
        connectedEndpoints.clear()
        pendingEndpoints.clear()
        endpointNames.clear()
        retryCounts.clear()
        arrivedNotifiedForTargetId = null
        lastGoodLocation = null
        lastGoodLocationAtMs = 0L

        synchronized(voiceBufferLock) {
            outgoingVoiceBuffer.reset()
            incomingVoiceBuffers.clear()
        }

        val hwWarning = checkHardwareWarning()
        _uiState.value = SquadUiState(
            isActive = true,
            config = config,
            radioFxEnabled = config.radioFxEnabled,
            savedPin = loadSavedPin(),
            hardwareWarning = hwWarning,
            statusText = if (hwWarning != null) "Waiting for Bluetooth/Location" else "Scanning (${config.normalizedCode})...",
            selfBatteryPct = readBatteryPct()
        )

        startSensorsAndLocation()
        startNearbyMesh(config)
        bleTracker.start(config.bleChannelHash, config.riderId.hashCode(), highPrecision = false)
        headsetPttController.start()
        startBeaconLoop()
        startWatchdogLoop()
    }

    fun stopSquad() {
        stopVoiceTransmission(playBeep = false)
        audioEngine.stopReplay()
        audioEngine.configureBluetoothScoMic(appContext, false)
        headsetPttController.stop()
        beaconJob?.cancel()
        beaconJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        speakerClearJob?.cancel()

        runCatching {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            connectionsClient.stopAllEndpoints()
        }
        bleTracker.stop()
        stopSensorsAndLocation()
        connectedEndpoints.clear()
        pendingEndpoints.clear()
        endpointNames.clear()
        retryCounts.clear()
        synchronized(voiceBufferLock) {
            outgoingVoiceBuffer.reset()
            incomingVoiceBuffers.clear()
        }
        _uiState.value = SquadUiState(isActive = false, statusText = "Offline")
    }

    fun rescanNow() {
        val config = _uiState.value.config ?: return
        val hwWarning = checkHardwareWarning()
        _uiState.update {
            it.copy(
                hardwareWarning = hwWarning,
                statusText = if (hwWarning != null) "Check Bluetooth / Location" else "Rescanning nearby..."
            )
        }
        if (hwWarning != null) return

        scope.launch {
            runCatching {
                connectionsClient.stopDiscovery()
                connectionsClient.stopAdvertising()
            }
            delay(350L)
            if (_uiState.value.isActive) {
                startNearbyMesh(config)
                bleTracker.start(
                    config.bleChannelHash,
                    config.riderId.hashCode(),
                    highPrecision = _uiState.value.trackedMemberId != null
                )
            }
        }
    }

    fun selectTrackedMember(riderId: String?) {
        val nextId = if (_uiState.value.trackedMemberId == riderId) null else riderId
        arrivedNotifiedForTargetId = null
        _uiState.update { it.copy(trackedMemberId = nextId, isTrackingPin = false) }
        bleTracker.updatePrecision(highPrecision = nextId != null)
        if (nextId != null) {
            evaluateTrackedProximityFeedback()
        }
    }

    fun toggleAllowIncomingBuzz() {
        _uiState.update { it.copy(allowIncomingBuzz = !it.allowIncomingBuzz) }
        sendBeaconNow()
    }

    fun toggleVoiceMute() {
        _uiState.update { it.copy(isVoiceMuted = !it.isVoiceMuted) }
    }

    fun toggleBluetoothHeadsetMic() {
        val next = !_uiState.value.useBluetoothHeadsetMic
        audioEngine.configureBluetoothScoMic(appContext, next)
        _uiState.update { it.copy(useBluetoothHeadsetMic = next) }
    }

    fun toggleTalkFromHeadset() {
        val state = _uiState.value
        if (!state.isActive) return
        if (state.isTransmittingVoice) {
            stopVoiceTransmission(playBeep = true)
        } else {
            startVoiceTransmission(lockMode = true)
        }
    }

    fun pinCurrentSpot(label: String = "Pinned Spot") {
        val state = _uiState.value
        val lat = state.selfLat
        val lon = state.selfLon
        val bestLoc = lastGoodLocation
        val acc = state.selfAccuracyMeters ?: 999f
        val now = System.currentTimeMillis()
        if (lat == null || lon == null || bestLoc?.provider != LocationManager.GPS_PROVIDER || acc > 25f) {
            val hint = if (lat != null && acc < 900f) {
                "Step outdoors for clearer GPS to pin spot (now +/-${acc.toInt()}m, need <= 25m)"
            } else {
                "Waiting for outdoor GPS lock before pinning spot"
            }
            _uiState.update {
                it.copy(
                    latestAlert = SquadAlert(
                        id = "pin_wait_$now",
                        senderName = "GPS",
                        message = hint,
                        isUrgent = false,
                        timestampMs = now
                    )
                )
            }
            return
        }
        val pin = SavedSpotPin(label = label, latitude = lat, longitude = lon, pinnedAtMs = now)
        persistSavedPin(pin)
        _uiState.update {
            it.copy(
                savedPin = pin,
                latestAlert = SquadAlert(
                    id = "pin_ok_$now",
                    senderName = "Pin",
                    message = "Pinned outdoor spot (+/-${acc.toInt()}m)",
                    isUrgent = false,
                    timestampMs = now
                )
            )
        }
    }

    fun clearPinnedSpot() {
        persistSavedPin(null)
        _uiState.update { it.copy(savedPin = null, isTrackingPin = false) }
    }

    fun toggleTrackPinnedSpot() {
        val state = _uiState.value
        if (state.savedPin == null) return
        val nextTrackPin = !state.isTrackingPin
        _uiState.update {
            it.copy(
                isTrackingPin = nextTrackPin,
                trackedMemberId = if (nextTrackPin) null else it.trackedMemberId
            )
        }
        bleTracker.updatePrecision(highPrecision = false)
    }

    fun sendBuzzToMember(targetRiderId: String) {
        val state = _uiState.value
        val config = state.config ?: return
        val target = state.members[targetRiderId] ?: return
        if (!target.allowBuzz) return

        val now = System.currentTimeMillis()
        if (now - lastBuzzSentAtMs < BUZZ_COOLDOWN_MS) {
            _uiState.update {
                it.copy(
                    latestAlert = SquadAlert(
                        id = "buzz_wait_$now",
                        senderName = "System",
                        message = "Wait a few seconds before buzzing ${target.callsign} again",
                        isUrgent = false,
                        timestampMs = now
                    )
                )
            }
            return
        }
        lastBuzzSentAtMs = now

        val packet = MeshPacket.Signal(
            msgId = nextMsgId(),
            originId = config.riderId,
            callsign = config.callsign,
            ttl = DEFAULT_TTL,
            hopCount = 0,
            signalType = TacticalSignalType.BUZZ_NUDGE,
            targetRiderId = targetRiderId,
            timestampMs = now
        )
        seenMsgIds.add(packet.msgId)
        broadcastToPeers(packet, excludeEndpointId = null)
        _uiState.update {
            it.copy(
                latestAlert = SquadAlert(
                    id = packet.msgId.toString(),
                    senderName = "You",
                    message = "Buzzed ${target.callsign}",
                    isUrgent = false,
                    timestampMs = now
                )
            )
        }
    }

    fun startVoiceTransmission(lockMode: Boolean = false) {
        val state = _uiState.value
        val config = state.config ?: return
        if (!state.isActive) return

        // Half-duplex guard: prevent two voices garbling the mesh channel simultaneously
        if (state.activeSpeakerId != null && state.activeSpeakerId != config.riderId) {
            val now = System.currentTimeMillis()
            scope.launch(Dispatchers.IO) { audioEngine.playChannelBusyTone(scope) }
            _uiState.update {
                it.copy(
                    latestAlert = SquadAlert(
                        id = "busy_$now",
                        senderName = "Radio",
                        message = "Channel busy: ${state.activeSpeakerName ?: "Friend"} is speaking",
                        isUrgent = false,
                        timestampMs = now
                    )
                )
            }
            return
        }

        val sessionId = nextMsgId()
        synchronized(voiceBufferLock) {
            currentVoiceSessionId = sessionId
            outgoingVoiceBuffer = ByteArrayOutputStream()
        }
        if (state.radioFxEnabled) {
            scope.launch(Dispatchers.IO) { audioEngine.playRadioKeyDown(scope) }
        }
        headsetPttController.updateTransmitting(true)
        _uiState.update { it.copy(isTransmittingVoice = true, isVoiceLocked = lockMode, micLevel = 0.08f) }

        audioEngine.startRecording(
            scope = scope,
            onMicLevel = { level ->
                _uiState.update { if (it.isTransmittingVoice) it.copy(micLevel = level) else it }
            },
            onVoiceChunk = { pcmChunk ->
                synchronized(voiceBufferLock) {
                    if (outgoingVoiceBuffer.size() + pcmChunk.size <= MAX_CLIP_BYTES) {
                        outgoingVoiceBuffer.write(pcmChunk)
                    }
                }
                val packet = MeshPacket.Voice(
                    msgId = nextMsgId(),
                    originId = config.riderId,
                    callsign = config.callsign,
                    ttl = DEFAULT_TTL,
                    hopCount = 0,
                    sessionId = sessionId,
                    pcmAudio = pcmChunk
                )
                seenMsgIds.add(packet.msgId)
                broadcastToPeers(packet, excludeEndpointId = null)
            }
        )
    }

    fun stopVoiceTransmission(playBeep: Boolean = true) {
        val state = _uiState.value
        if (!state.isTransmittingVoice) return
        audioEngine.stopRecording()

        var finishedSessionId = 0L
        val recordedBytes = synchronized(voiceBufferLock) {
            finishedSessionId = currentVoiceSessionId
            val bytes = outgoingVoiceBuffer.toByteArray()
            outgoingVoiceBuffer.reset()
            bytes
        }
        val config = state.config
        if (recordedBytes.size >= MIN_CLIP_BYTES && config != null) {
            saveVoiceClip(
                clipId = finishedSessionId.toString(),
                senderId = config.riderId,
                senderName = config.callsign,
                isMine = true,
                pcmBytes = recordedBytes
            )
        }
        if (playBeep) {
            scope.launch(Dispatchers.IO) {
                audioEngine.playRogerBeep(withRadioSquelch = state.radioFxEnabled, scope = scope)
            }
        }
        headsetPttController.updateTransmitting(false)
        _uiState.update { it.copy(isTransmittingVoice = false, isVoiceLocked = false, micLevel = 0f) }
    }

    fun toggleRadioFx() {
        _uiState.update { it.copy(radioFxEnabled = !it.radioFxEnabled) }
    }

    fun replayVoiceClip(clip: VoiceClipItem) {
        if (_uiState.value.playingClipId == clip.id) {
            audioEngine.stopReplay()
            _uiState.update { it.copy(playingClipId = null) }
            return
        }
        _uiState.update { it.copy(playingClipId = clip.id) }
        audioEngine.playRecordedClip(clip.pcmBytes, scope) {
            _uiState.update { state ->
                if (state.playingClipId == clip.id) state.copy(playingClipId = null) else state
            }
        }
    }

    fun deleteChatMessage(messageId: String, forEveryone: Boolean) {
        val config = _uiState.value.config
        val target = _uiState.value.chatMessages.firstOrNull { it.id == messageId } ?: return
        _uiState.update { state ->
            state.copy(chatMessages = state.chatMessages.filterNot { it.id == messageId })
        }
        if (forEveryone && target.isMine && config != null) {
            broadcastDelete(config, targetId = messageId, kind = DeleteTargetKind.CHAT)
        }
    }

    fun deleteVoiceClip(clipId: String, forEveryone: Boolean) {
        val config = _uiState.value.config
        val target = _uiState.value.voiceClips.firstOrNull { it.id == clipId } ?: return
        if (_uiState.value.playingClipId == clipId) {
            audioEngine.stopReplay()
        }
        _uiState.update { state ->
            state.copy(
                voiceClips = state.voiceClips.filterNot { it.id == clipId },
                playingClipId = if (state.playingClipId == clipId) null else state.playingClipId
            )
        }
        if (forEveryone && target.isMine && config != null) {
            broadcastDelete(config, targetId = clipId, kind = DeleteTargetKind.VOICE_CLIP)
        }
    }

    private fun broadcastDelete(config: SquadConfig, targetId: String, kind: DeleteTargetKind) {
        val packet = MeshPacket.Delete(
            msgId = nextMsgId(),
            originId = config.riderId,
            callsign = config.callsign,
            ttl = DEFAULT_TTL,
            hopCount = 0,
            targetId = targetId,
            kind = kind
        )
        seenMsgIds.add(packet.msgId)
        broadcastToPeers(packet, excludeEndpointId = null)
    }

    fun setChatTabVisible(visible: Boolean) {
        isChatTabVisible = visible
        if (visible) {
            _uiState.update { it.copy(hasUnreadActivity = false) }
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        val config = _uiState.value.config ?: return
        if (text.isEmpty() || !_uiState.value.isActive) return

        val now = System.currentTimeMillis()
        val msgId = nextMsgId()
        val packet = MeshPacket.Chat(
            msgId = msgId,
            originId = config.riderId,
            callsign = config.callsign,
            ttl = DEFAULT_TTL,
            hopCount = 0,
            text = text,
            timestampMs = now
        )
        seenMsgIds.add(msgId)
        broadcastToPeers(packet, excludeEndpointId = null)

        val localMsg = SquadChatMessage(
            id = msgId.toString(),
            senderId = config.riderId,
            senderName = config.callsign,
            text = text,
            timestampMs = now,
            isMine = true,
            hops = 0
        )
        _uiState.update { state ->
            state.copy(chatMessages = (state.chatMessages + localMsg).takeLast(MAX_CHAT_MESSAGES))
        }
    }

    fun sendTacticalSignal(signalType: TacticalSignalType) {
        val config = _uiState.value.config ?: return
        if (!_uiState.value.isActive) return

        val now = System.currentTimeMillis()
        val packet = MeshPacket.Signal(
            msgId = nextMsgId(),
            originId = config.riderId,
            callsign = config.callsign,
            ttl = DEFAULT_TTL,
            hopCount = 0,
            signalType = signalType,
            timestampMs = now
        )
        seenMsgIds.add(packet.msgId)
        broadcastToPeers(packet, excludeEndpointId = null)

        _uiState.update {
            it.copy(
                latestAlert = SquadAlert(
                    id = packet.msgId.toString(),
                    senderName = "You",
                    message = signalType.alertMessageFor(config.mode),
                    isUrgent = signalType.isUrgent,
                    timestampMs = now
                )
            )
        }
        scope.launch(Dispatchers.IO) { audioEngine.playAlertChime(signalType.isUrgent, scope) }
    }

    fun clearAlert() {
        _uiState.update { it.copy(latestAlert = null) }
    }

    private fun attemptConnection(endpointId: String) {
        val state = _uiState.value
        val config = state.config ?: return
        if (!state.isActive || connectedEndpoints.containsKey(endpointId) || pendingEndpoints.contains(endpointId)) return

        pendingEndpoints.add(endpointId)
        connectionsClient.requestConnection(
            "${config.riderId}|${config.callsign}",
            endpointId,
            connectionLifecycleCallback
        ).addOnFailureListener {
            pendingEndpoints.remove(endpointId)
            scheduleConnectionRetry(endpointId)
        }
    }

    private fun scheduleConnectionRetry(endpointId: String) {
        val attempt = (retryCounts[endpointId] ?: 0) + 1
        if (attempt > MAX_CONNECT_RETRIES) return
        retryCounts[endpointId] = attempt
        scope.launch {
            delay(attempt * 1800L)
            if (_uiState.value.isActive && !connectedEndpoints.containsKey(endpointId)) {
                attemptConnection(endpointId)
            }
        }
    }

    private fun startNearbyMesh(config: SquadConfig) {
        val endpointName = "${config.riderId}|${config.callsign}"
        val serviceId = config.normalizedChannelId

        val advOptions = AdvertisingOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()
        val discOptions = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        connectionsClient.startAdvertising(endpointName, serviceId, connectionLifecycleCallback, advOptions)
            .addOnSuccessListener {
                _uiState.update {
                    if (it.directPeerCount == 0 && it.hardwareWarning == null) {
                        it.copy(statusText = "Scanning (${config.normalizedCode})...")
                    } else it
                }
            }
            .addOnFailureListener { err ->
                _uiState.update {
                    it.copy(statusText = "Scan paused: ${err.localizedMessage ?: "Check Bluetooth/Location"}")
                }
            }

        connectionsClient.startDiscovery(serviceId, discoveryCallback, discOptions)
            .addOnFailureListener { err ->
                _uiState.update {
                    it.copy(statusText = "Scan error: ${err.localizedMessage ?: "Check Bluetooth/Location"}")
                }
            }
    }

    @SuppressLint("MissingPermission")
    private fun startSensorsAndLocation() {
        runCatching {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2200L, 2f, locationListener)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 5f, locationListener)
            }
            val lastGps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            if (lastGps != null &&
                (System.currentTimeMillis() - lastGps.time) < 120_000L &&
                (!lastGps.hasAccuracy() || lastGps.accuracy <= 35f)
            ) {
                locationListener.onLocationChanged(lastGps)
            }
        }
        runCatching {
            val rotSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            if (rotSensor != null) {
                sensorManager.registerListener(compassListener, rotSensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
    }

    private fun stopSensorsAndLocation() {
        runCatching { locationManager.removeUpdates(locationListener) }
        runCatching { sensorManager.unregisterListener(compassListener) }
    }

    private fun startBeaconLoop() {
        beaconJob?.cancel()
        beaconJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                pruneStalePeers(now)
                if (connectedEndpoints.isNotEmpty()) {
                    sendBeaconNow()
                    checkLeftBehindMembers()
                }
                val isTracking = _uiState.value.trackedMemberId != null
                val isMoving = _uiState.value.selfSpeedKmh > 3.5f
                delay(if (isTracking || isMoving) 2500L else 5500L)
            }
        }
    }

    private fun startWatchdogLoop() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(RESCAN_WATCHDOG_MS)
                val hwWarning = checkHardwareWarning()
                _uiState.update { it.copy(hardwareWarning = hwWarning) }
                if (hwWarning == null && connectedEndpoints.isEmpty() && _uiState.value.isActive) {
                    val config = _uiState.value.config ?: continue
                    runCatching { connectionsClient.stopDiscovery() }
                    delay(350L)
                    if (_uiState.value.isActive) {
                        val discOptions = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
                        connectionsClient.startDiscovery(config.normalizedChannelId, discoveryCallback, discOptions)
                    }
                }
            }
        }
    }

    private fun pruneStalePeers(now: Long) {
        _uiState.update { state ->
            var changed = false
            val updated = state.members.mapValues { (_, member) ->
                if (member.isConnected && (now - member.lastSeenMs) > PEER_STALE_MS) {
                    changed = true
                    member.copy(isConnected = false, isDirectPeer = false)
                } else {
                    member
                }
            }
            if (changed) state.copy(members = updated) else state
        }
    }

    private fun sendBeaconNow() {
        val state = _uiState.value
        val config = state.config ?: return
        val lat = state.selfLat ?: return
        val lon = state.selfLon ?: return
        val battery = readBatteryPct()

        _uiState.update { it.copy(selfBatteryPct = battery) }
        val packet = MeshPacket.Beacon(
            msgId = nextMsgId(),
            originId = config.riderId,
            callsign = config.callsign,
            ttl = DEFAULT_TTL,
            hopCount = 0,
            latitude = lat,
            longitude = lon,
            speedKmh = state.selfSpeedKmh,
            batteryPct = battery,
            allowBuzz = state.allowIncomingBuzz,
            timestampMs = System.currentTimeMillis()
        )
        seenMsgIds.add(packet.msgId)
        broadcastToPeers(packet, excludeEndpointId = null)
    }

    private fun handleIncomingPacket(packet: MeshPacket, fromEndpointId: String) {
        val now = System.currentTimeMillis()
        val stateNow = _uiState.value
        val mode = stateNow.config?.mode ?: SquadMode.FRIENDS_HANGOUT

        when (packet) {
            is MeshPacket.Beacon -> {
                _uiState.update { state ->
                    val existing = state.members[packet.originId]
                    val isMoving = packet.speedKmh > 3.5f || existing == null
                    val updatedMember = (existing ?: SquadMember(packet.originId, packet.callsign)).copy(
                        callsign = packet.callsign,
                        latitude = packet.latitude,
                        longitude = packet.longitude,
                        speedKmh = packet.speedKmh,
                        batteryPct = packet.batteryPct,
                        lastSeenMs = now,
                        lastMovingMs = if (isMoving) now else existing.lastMovingMs,
                        hops = packet.hopCount + 1,
                        isDirectPeer = packet.hopCount == 0,
                        isConnected = true,
                        allowBuzz = packet.allowBuzz
                    )
                    state.copy(members = state.members + (packet.originId to updatedMember))
                }
                evaluateTrackedProximityFeedback()
            }
            is MeshPacket.Signal -> {
                if (packet.signalType == TacticalSignalType.BUZZ_NUDGE) {
                    val selfId = stateNow.config?.riderId
                    if (packet.targetRiderId == selfId && stateNow.allowIncomingBuzz) {
                        vibrateBuzzPattern()
                        _uiState.update {
                            it.copy(
                                latestAlert = SquadAlert(
                                    id = packet.msgId.toString(),
                                    senderName = packet.callsign,
                                    message = "${packet.callsign} is nearby and buzzing you",
                                    isUrgent = false,
                                    timestampMs = now
                                )
                            )
                        }
                        scope.launch(Dispatchers.IO) { audioEngine.playTargetArrivedChime(scope) }
                    }
                } else {
                    val isSos = packet.signalType == TacticalSignalType.SOS_EMERGENCY
                    val label = packet.signalType.labelFor(mode)
                    _uiState.update { state ->
                        val existing = state.members[packet.originId]
                        val updatedMember = (existing ?: SquadMember(packet.originId, packet.callsign)).copy(
                            callsign = packet.callsign,
                            lastSeenMs = now,
                            isConnected = true,
                            activeSignal = packet.signalType,
                            activeSignalAtMs = now
                        )
                        state.copy(
                            members = state.members + (packet.originId to updatedMember),
                            latestAlert = SquadAlert(
                                id = packet.msgId.toString(),
                                senderId = packet.originId,
                                senderName = packet.callsign,
                                message = if (isSos) "SOS from ${packet.callsign}!" else "${packet.callsign}: $label",
                                isUrgent = packet.signalType.isUrgent,
                                isSos = isSos,
                                timestampMs = now
                            )
                        )
                    }
                    if (isSos) {
                        vibrateSosPattern()
                        SquadRuntime.postSosNotification(
                            appContext,
                            packet.callsign,
                            stateNow.config?.normalizedCode ?: "SQUAD"
                        )
                        scope.launch(Dispatchers.IO) { audioEngine.playSosSiren(scope) }
                    } else {
                        scope.launch(Dispatchers.IO) { audioEngine.playAlertChime(packet.signalType.isUrgent, scope) }
                    }
                }
            }
            is MeshPacket.Voice -> {
                if (!stateNow.isVoiceMuted) {
                    scope.launch(Dispatchers.IO) { audioEngine.playVoiceChunk(packet.pcmAudio, scope) }
                }
                synchronized(voiceBufferLock) {
                    val existing = incomingVoiceBuffers[packet.originId]
                    val acc = if (existing == null || existing.sessionId != packet.sessionId) {
                        IncomingVoiceAccumulator(
                            sessionId = packet.sessionId,
                            senderId = packet.originId,
                            senderName = packet.callsign,
                            stream = ByteArrayOutputStream()
                        ).also { incomingVoiceBuffers[packet.originId] = it }
                    } else {
                        existing
                    }
                    if (acc.stream.size() + packet.pcmAudio.size <= MAX_CLIP_BYTES) {
                        acc.stream.write(packet.pcmAudio)
                    }
                }
                _uiState.update { it.copy(activeSpeakerId = packet.originId, activeSpeakerName = packet.callsign) }
                speakerClearJob?.cancel()
                speakerClearJob = scope.launch {
                    delay(850L)
                    flushIncomingVoiceClips()
                    if (_uiState.value.radioFxEnabled) {
                        launch(Dispatchers.IO) {
                            audioEngine.playRogerBeep(withRadioSquelch = true, scope = scope)
                        }
                    }
                    _uiState.update { it.copy(activeSpeakerId = null, activeSpeakerName = null) }
                }
            }
            is MeshPacket.Chat -> {
                val chatMsg = SquadChatMessage(
                    id = packet.msgId.toString(),
                    senderId = packet.originId,
                    senderName = packet.callsign,
                    text = packet.text,
                    timestampMs = now,
                    isMine = false,
                    hops = packet.hopCount + 1
                )
                _uiState.update { state ->
                    state.copy(
                        chatMessages = (state.chatMessages + chatMsg).takeLast(MAX_CHAT_MESSAGES),
                        hasUnreadActivity = if (!isChatTabVisible) true else state.hasUnreadActivity,
                        latestAlert = SquadAlert(
                            id = "chat_${packet.msgId}",
                            senderName = packet.callsign,
                            message = "${packet.callsign}: ${packet.text}",
                            isUrgent = false,
                            timestampMs = now
                        )
                    )
                }
                scope.launch(Dispatchers.IO) { audioEngine.playAlertChime(urgent = false, scope = scope) }
            }
            is MeshPacket.Delete -> {
                when (packet.kind) {
                    DeleteTargetKind.CHAT -> {
                        _uiState.update { state ->
                            state.copy(
                                chatMessages = state.chatMessages.filterNot {
                                    it.id == packet.targetId && it.senderId == packet.originId
                                }
                            )
                        }
                    }
                    DeleteTargetKind.VOICE_CLIP -> {
                        _uiState.update { state ->
                            if (state.playingClipId == packet.targetId) {
                                audioEngine.stopReplay()
                            }
                            state.copy(
                                voiceClips = state.voiceClips.filterNot {
                                    it.id == packet.targetId && it.senderId == packet.originId
                                },
                                playingClipId = if (state.playingClipId == packet.targetId) null else state.playingClipId
                            )
                        }
                    }
                }
            }
        }

        if (packet.ttl > 1) {
            val relayed = packet.withNextHop()
            broadcastToPeers(relayed, excludeEndpointId = fromEndpointId)
            _uiState.update { it.copy(packetsRelayed = it.packetsRelayed + 1) }
        }
    }

    private fun evaluateTrackedProximityFeedback() {
        val state = _uiState.value
        val targetId = state.trackedMemberId ?: return
        val member = state.members[targetId] ?: return
        val now = System.currentTimeMillis()

        val gpsDist = if (state.selfLat != null && state.selfLon != null &&
            member.latitude != null && member.longitude != null
        ) {
            GeoRadarMath.distanceMeters(state.selfLat, state.selfLon, member.latitude, member.longitude)
        } else null

        val bleFresh = (now - member.bleLastSeenMs) < 6_000L
        val tier = GeoRadarMath.resolveProximityTier(gpsDist, member.bleRssiDbm, bleFresh)

        when (tier) {
            ProximityTier.ARRIVED -> {
                if (arrivedNotifiedForTargetId != targetId) {
                    arrivedNotifiedForTargetId = targetId
                    vibrateDoubleArrive()
                    scope.launch(Dispatchers.IO) { audioEngine.playTargetArrivedChime(scope) }
                }
            }
            ProximityTier.CLOSE -> {
                arrivedNotifiedForTargetId = null
                if (now - lastProximityTickMs > 1200L) {
                    lastProximityTickMs = now
                    vibrateLightTick()
                    scope.launch(Dispatchers.IO) { audioEngine.playProximityTick(scope) }
                }
            }
            ProximityTier.APPROACHING -> {
                arrivedNotifiedForTargetId = null
                if (now - lastProximityTickMs > 2600L) {
                    lastProximityTickMs = now
                    vibrateLightTick()
                }
            }
            ProximityTier.FAR -> {
                arrivedNotifiedForTargetId = null
            }
        }
    }

    private fun flushIncomingVoiceClips() {
        val finalized = synchronized(voiceBufferLock) {
            val items = incomingVoiceBuffers.values.mapNotNull { acc ->
                val pcm = acc.stream.toByteArray()
                if (pcm.size >= MIN_CLIP_BYTES) acc to pcm else null
            }
            incomingVoiceBuffers.clear()
            items
        }
        finalized.forEach { (acc, pcm) ->
            saveVoiceClip(
                clipId = acc.sessionId.toString(),
                senderId = acc.senderId,
                senderName = acc.senderName,
                isMine = false,
                pcmBytes = pcm
            )
        }
        if (finalized.isNotEmpty() && !isChatTabVisible) {
            _uiState.update { it.copy(hasUnreadActivity = true) }
        }
    }

    private fun saveVoiceClip(
        clipId: String,
        senderId: String,
        senderName: String,
        isMine: Boolean,
        pcmBytes: ByteArray
    ) {
        val durationMs = ((pcmBytes.size / 2.0) / WalkieTalkieAudioEngine.SAMPLE_RATE * 1000.0).toLong()
        val clip = VoiceClipItem(
            id = clipId,
            senderId = senderId,
            senderName = senderName,
            timestampMs = System.currentTimeMillis(),
            durationMs = durationMs,
            isMine = isMine,
            pcmBytes = pcmBytes
        )
        _uiState.update { state ->
            state.copy(voiceClips = (listOf(clip) + state.voiceClips).take(MAX_VOICE_CLIPS))
        }
    }

    private fun checkLeftBehindMembers() {
        val state = _uiState.value
        val config = state.config ?: return
        val selfLat = state.selfLat ?: return
        val selfLon = state.selfLon ?: return
        val now = System.currentTimeMillis()
        if (now - lastGapAlertAtMs < 25_000L) return

        for (member in state.members.values) {
            if (!member.isConnected) continue
            val mLat = member.latitude ?: continue
            val mLon = member.longitude ?: continue
            val dist = GeoRadarMath.distanceMeters(selfLat, selfLon, mLat, mLon)
            val stoppedTimeout = if (config.mode.showSpeedMetrics) 120_000L else Long.MAX_VALUE / 2
            if (GeoRadarMath.isMemberLeftBehind(dist, config.maxGapMeters, member.lastMovingMs, now, stoppedTimeout)) {
                lastGapAlertAtMs = now
                val distLabel = GeoRadarMath.formatDistance(dist)
                _uiState.update {
                    it.copy(
                        latestAlert = SquadAlert(
                            id = "gap_${member.riderId}_$now",
                            senderName = member.callsign,
                            message = "${member.callsign} is $distLabel away",
                            isUrgent = true,
                            timestampMs = now
                        )
                    )
                }
                scope.launch(Dispatchers.IO) { audioEngine.playAlertChime(urgent = true, scope = scope) }
                break
            }
        }
    }

    private fun broadcastToPeers(packet: MeshPacket, excludeEndpointId: String?) {
        val targets = connectedEndpoints.keys.filter { it != excludeEndpointId }
        if (targets.isEmpty()) return
        val bytes = PacketCodec.encode(packet)
        connectionsClient.sendPayload(targets, Payload.fromBytes(bytes))
    }

    private fun readBatteryPct(): Int {
        return runCatching {
            batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        }.getOrDefault(100)
    }

    private fun vibratorInstance(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateLightTick() {
        runCatching {
            vibratorInstance()?.vibrate(VibrationEffect.createOneShot(25L, 90))
        }
    }

    private fun vibrateDoubleArrive() {
        runCatching {
            vibratorInstance()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 80, 70, 130), -1))
        }
    }

    private fun vibrateBuzzPattern() {
        runCatching {
            vibratorInstance()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 140, 90, 140, 90, 200), -1))
        }
    }

    private fun vibrateSosPattern() {
        runCatching {
            vibratorInstance()?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 250, 100, 250, 100, 350, 150, 350), -1)
            )
        }
    }

    private fun loadSavedPin(): SavedSpotPin? {
        val prefs = appContext.getSharedPreferences("squadping_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("has_saved_pin", false)) return null
        val label = prefs.getString("pin_label", "Pinned Spot") ?: "Pinned Spot"
        val lat = Double.fromBits(prefs.getLong("pin_lat_bits", 0L))
        val lon = Double.fromBits(prefs.getLong("pin_lon_bits", 0L))
        val time = prefs.getLong("pin_time", System.currentTimeMillis())
        return SavedSpotPin(label = label, latitude = lat, longitude = lon, pinnedAtMs = time)
    }

    private fun persistSavedPin(pin: SavedSpotPin?) {
        val editor = appContext.getSharedPreferences("squadping_prefs", Context.MODE_PRIVATE).edit()
        if (pin == null) {
            editor.putBoolean("has_saved_pin", false)
        } else {
            editor.putBoolean("has_saved_pin", true)
                .putString("pin_label", pin.label)
                .putLong("pin_lat_bits", pin.latitude.toRawBits())
                .putLong("pin_lon_bits", pin.longitude.toRawBits())
                .putLong("pin_time", pin.pinnedAtMs)
        }
        editor.apply()
    }

    private fun nextMsgId(): Long {
        val randomBits = (System.nanoTime() and 0xFFFFL) shl 40
        return randomBits or msgCounter.incrementAndGet()
    }

    fun release() {
        stopSquad()
        audioEngine.release()
    }
}
