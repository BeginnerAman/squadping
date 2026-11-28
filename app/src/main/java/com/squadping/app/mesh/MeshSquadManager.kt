package com.squadping.app.mesh

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Bundle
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
import com.squadping.app.audio.WalkieTalkieAudioEngine
import com.squadping.app.model.SquadAlert
import com.squadping.app.model.SquadChatMessage
import com.squadping.app.model.SquadConfig
import com.squadping.app.model.SquadMember
import com.squadping.app.model.SquadUiState
import com.squadping.app.model.TacticalSignalType
import com.squadping.app.model.VoiceClipItem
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
 * Core zero-network Squad Mesh engine.
 * Combines Google Nearby Connections (BLE + Wi-Fi Direct P2P_CLUSTER),
 * multi-hop packet relay (TTL), offline GPS, compass heading, group text chat,
 * and low-bandwidth walkie-talkie streaming with voice clip replay.
 */
class MeshSquadManager(private val appContext: Context) {

    companion object {
        private const val DEFAULT_TTL = 3
        private const val MAX_SEEN_IDS = 600
        private const val MAX_BREADCRUMBS = 200
        private const val MAX_CHAT_MESSAGES = 60
        private const val MAX_VOICE_CLIPS = 6
        private const val MAX_CLIP_BYTES = 192_000 // ~12 seconds @ 8kHz mono PCM
        private const val MIN_CLIP_BYTES = 6_400   // ~0.4 seconds
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectionsClient: ConnectionsClient = Nearby.getConnectionsClient(appContext)
    private val audioEngine = WalkieTalkieAudioEngine()

    private val _uiState = MutableStateFlow(SquadUiState())
    val uiState: StateFlow<SquadUiState> = _uiState.asStateFlow()

    private val connectedEndpoints = ConcurrentHashMap<String, String>()
    private val pendingEndpoints = ConcurrentHashMap.newKeySet<String>()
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
    private var speakerClearJob: Job? = null
    private var lastGapAlertAtMs: Long = 0L

    private val voiceBufferLock = Any()
    private var outgoingVoiceBuffer = ByteArrayOutputStream()
    private val incomingVoiceBuffers = ConcurrentHashMap<String, Pair<String, ByteArrayOutputStream>>()

    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var lastReportedHeadingDeg = -999f

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val speedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f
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
                    selfSpeedKmh = speedKmh,
                    hasGpsLock = true,
                    breadcrumbs = updatedBreadcrumbs
                )
            }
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

            handleIncomingPacket(packet, fromEndpointId = endpointId)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            pendingEndpoints.add(endpointId)
            connectionsClient.acceptConnection(endpointId, payloadCallback)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pendingEndpoints.remove(endpointId)
            if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                connectedEndpoints[endpointId] = endpointId
                _uiState.update {
                    it.copy(
                        directPeerCount = connectedEndpoints.size,
                        statusText = "Mesh Connected (${connectedEndpoints.size} direct)"
                    )
                }
                sendBeaconNow()
            }
        }

        override fun onDisconnected(endpointId: String) {
            pendingEndpoints.remove(endpointId)
            connectedEndpoints.remove(endpointId)
            _uiState.update {
                it.copy(
                    directPeerCount = connectedEndpoints.size,
                    statusText = if (connectedEndpoints.isEmpty()) {
                        "Scanning nearby (${it.config?.normalizedCode ?: "SQUAD"})..."
                    } else {
                        "Mesh Connected (${connectedEndpoints.size} direct)"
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
            val shouldInitiate = config.riderId < remoteId
            val delayMs = if (shouldInitiate) 0L else 1800L

            scope.launch {
                if (delayMs > 0L) delay(delayMs)
                if (!connectedEndpoints.containsKey(endpointId) && !pendingEndpoints.contains(endpointId) && _uiState.value.isActive) {
                    pendingEndpoints.add(endpointId)
                    connectionsClient.requestConnection(
                        "${config.riderId}|${config.callsign}",
                        endpointId,
                        connectionLifecycleCallback
                    ).addOnFailureListener {
                        pendingEndpoints.remove(endpointId)
                    }
                }
            }
        }

        override fun onEndpointLost(endpointId: String) {}
    }

    fun startSquad(config: SquadConfig) {
        if (_uiState.value.isActive) {
            stopSquad()
        }

        seenMsgIds.clear()
        connectedEndpoints.clear()
        pendingEndpoints.clear()
        synchronized(voiceBufferLock) {
            outgoingVoiceBuffer.reset()
            incomingVoiceBuffers.clear()
        }

        _uiState.value = SquadUiState(
            isActive = true,
            config = config,
            radioFxEnabled = config.radioFxEnabled,
            statusText = "Starting offline mesh...",
            selfBatteryPct = readBatteryPct()
        )

        startSensorsAndLocation()
        startNearbyMesh(config)
        startBeaconLoop()
    }

    fun stopSquad() {
        stopVoiceTransmission(playBeep = false)
        audioEngine.stopReplay()
        beaconJob?.cancel()
        beaconJob = null
        speakerClearJob?.cancel()

        runCatching {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            connectionsClient.stopAllEndpoints()
        }
        stopSensorsAndLocation()
        connectedEndpoints.clear()
        pendingEndpoints.clear()
        synchronized(voiceBufferLock) {
            outgoingVoiceBuffer.reset()
            incomingVoiceBuffers.clear()
        }
        _uiState.value = SquadUiState(isActive = false, statusText = "Offline")
    }

    fun startVoiceTransmission(lockMode: Boolean = false) {
        val state = _uiState.value
        val config = state.config ?: return
        if (!state.isActive) return

        synchronized(voiceBufferLock) {
            outgoingVoiceBuffer = ByteArrayOutputStream()
        }
        if (state.radioFxEnabled) {
            scope.launch(Dispatchers.IO) { audioEngine.playRadioKeyDown(scope) }
        }
        _uiState.update { it.copy(isTransmittingVoice = true, isVoiceLocked = lockMode) }

        audioEngine.startRecording(scope) { pcmChunk ->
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
                pcmAudio = pcmChunk
            )
            seenMsgIds.add(packet.msgId)
            broadcastToPeers(packet, excludeEndpointId = null)
        }
    }

    fun stopVoiceTransmission(playBeep: Boolean = true) {
        val state = _uiState.value
        if (!state.isTransmittingVoice) return
        audioEngine.stopRecording()

        val recordedBytes = synchronized(voiceBufferLock) {
            val bytes = outgoingVoiceBuffer.toByteArray()
            outgoingVoiceBuffer.reset()
            bytes
        }
        if (recordedBytes.size >= MIN_CLIP_BYTES) {
            saveVoiceClip(
                senderName = state.config?.callsign ?: "You",
                isMine = true,
                pcmBytes = recordedBytes
            )
        }
        if (playBeep) {
            scope.launch(Dispatchers.IO) {
                audioEngine.playRogerBeep(withRadioSquelch = state.radioFxEnabled, scope = scope)
            }
        }
        _uiState.update { it.copy(isTransmittingVoice = false, isVoiceLocked = false) }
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
                    if (it.directPeerCount == 0) it.copy(statusText = "Scanning nearby (${config.normalizedCode})...") else it
                }
            }
            .addOnFailureListener { err ->
                _uiState.update { it.copy(statusText = "Mesh advertise error: ${err.localizedMessage ?: "Check BT/Wi-Fi"}") }
            }

        connectionsClient.startDiscovery(serviceId, discoveryCallback, discOptions)
            .addOnFailureListener { err ->
                _uiState.update { it.copy(statusText = "Mesh scan error: ${err.localizedMessage ?: "Check BT/Wi-Fi"}") }
            }
    }

    @SuppressLint("MissingPermission")
    private fun startSensorsAndLocation() {
        runCatching {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2500L, 2f, locationListener)
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 5f, locationListener)
            }
            val lastGps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            if (lastGps != null) {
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
                if (connectedEndpoints.isNotEmpty()) {
                    sendBeaconNow()
                    checkLeftBehindMembers()
                }
                val isMoving = _uiState.value.selfSpeedKmh > 3.5f
                delay(if (isMoving) 3000L else 6000L)
            }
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
            timestampMs = System.currentTimeMillis()
        )
        seenMsgIds.add(packet.msgId)
        broadcastToPeers(packet, excludeEndpointId = null)
    }

    private fun handleIncomingPacket(packet: MeshPacket, fromEndpointId: String) {
        val now = System.currentTimeMillis()
        val mode = _uiState.value.config?.mode ?: com.squadping.app.model.SquadMode.FRIENDS_HANGOUT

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
                        isDirectPeer = packet.hopCount == 0
                    )
                    state.copy(members = state.members + (packet.originId to updatedMember))
                }
            }
            is MeshPacket.Signal -> {
                val label = packet.signalType.labelFor(mode)
                _uiState.update { state ->
                    val existing = state.members[packet.originId]
                    val updatedMember = (existing ?: SquadMember(packet.originId, packet.callsign)).copy(
                        callsign = packet.callsign,
                        lastSeenMs = now,
                        activeSignal = packet.signalType,
                        activeSignalAtMs = now
                    )
                    state.copy(
                        members = state.members + (packet.originId to updatedMember),
                        latestAlert = SquadAlert(
                            id = packet.msgId.toString(),
                            senderName = packet.callsign,
                            message = "${packet.callsign}: $label",
                            isUrgent = packet.signalType.isUrgent,
                            timestampMs = now
                        )
                    )
                }
                scope.launch(Dispatchers.IO) { audioEngine.playAlertChime(packet.signalType.isUrgent, scope) }
            }
            is MeshPacket.Voice -> {
                scope.launch(Dispatchers.IO) { audioEngine.playVoiceChunk(packet.pcmAudio, scope) }
                synchronized(voiceBufferLock) {
                    val entry = incomingVoiceBuffers.getOrPut(packet.originId) {
                        packet.callsign to ByteArrayOutputStream()
                    }
                    if (entry.second.size() + packet.pcmAudio.size <= MAX_CLIP_BYTES) {
                        entry.second.write(packet.pcmAudio)
                    }
                }
                _uiState.update { it.copy(activeSpeakerName = packet.callsign) }
                speakerClearJob?.cancel()
                speakerClearJob = scope.launch {
                    delay(850L)
                    flushIncomingVoiceClips()
                    if (_uiState.value.radioFxEnabled) {
                        launch(Dispatchers.IO) {
                            audioEngine.playRogerBeep(withRadioSquelch = true, scope = scope)
                        }
                    }
                    _uiState.update { it.copy(activeSpeakerName = null) }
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
        }

        if (packet.ttl > 1) {
            val relayed = packet.withNextHop()
            broadcastToPeers(relayed, excludeEndpointId = fromEndpointId)
            _uiState.update { it.copy(packetsRelayed = it.packetsRelayed + 1) }
        }
    }

    private fun flushIncomingVoiceClips() {
        val finalized = synchronized(voiceBufferLock) {
            val items = incomingVoiceBuffers.entries.mapNotNull { (_, pair) ->
                val pcm = pair.second.toByteArray()
                if (pcm.size >= MIN_CLIP_BYTES) pair.first to pcm else null
            }
            incomingVoiceBuffers.clear()
            items
        }
        finalized.forEach { (senderName, pcm) ->
            saveVoiceClip(senderName = senderName, isMine = false, pcmBytes = pcm)
        }
    }

    private fun saveVoiceClip(senderName: String, isMine: Boolean, pcmBytes: ByteArray) {
        val durationMs = ((pcmBytes.size / 2.0) / WalkieTalkieAudioEngine.SAMPLE_RATE * 1000.0).toLong()
        val clip = VoiceClipItem(
            id = nextMsgId().toString(),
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

    private fun nextMsgId(): Long {
        val randomBits = (System.nanoTime() and 0xFFFFL) shl 40
        return randomBits or msgCounter.incrementAndGet()
    }

    fun release() {
        stopSquad()
        audioEngine.release()
    }
}
