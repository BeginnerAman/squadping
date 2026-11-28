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
import com.squadping.app.model.SquadConfig
import com.squadping.app.model.SquadMember
import com.squadping.app.model.SquadUiState
import com.squadping.app.model.TacticalSignalType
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
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Core zero-network Squad Mesh engine.
 * Combines Google Nearby Connections (BLE + Wi-Fi Direct P2P_CLUSTER),
 * multi-hop packet relay (TTL), offline phone GPS, compass heading, and walkie-talkie PCM streaming.
 */
class MeshSquadManager(private val appContext: Context) {

    companion object {
        private const val DEFAULT_TTL = 3
        private const val MAX_SEEN_IDS = 600
        private const val MAX_BREADCRUMBS = 200
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connectionsClient: ConnectionsClient = Nearby.getConnectionsClient(appContext)
    private val audioEngine = WalkieTalkieAudioEngine()

    private val _uiState = MutableStateFlow(SquadUiState())
    val uiState: StateFlow<SquadUiState> = _uiState.asStateFlow()

    private val connectedEndpoints = ConcurrentHashMap<String, String>() // endpointId -> remoteRiderId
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
                val delta = kotlin.math.abs(azimuthDeg - lastReportedHeadingDeg)
                val wrappedDelta = if (delta > 180f) 360f - delta else delta
                // Deadband avoids 15-20Hz UI recompositions from sensor jitter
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
                        statusText = "Mesh Active (${connectedEndpoints.size} direct)"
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
                        "Scanning for squad..."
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

        _uiState.value = SquadUiState(
            isActive = true,
            config = config,
            statusText = "Starting offline mesh...",
            selfBatteryPct = readBatteryPct()
        )

        startSensorsAndLocation()
        startNearbyMesh(config)
        startBeaconLoop()
    }

    fun stopSquad() {
        stopVoiceTransmission(playBeep = false)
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
        _uiState.value = SquadUiState(isActive = false, statusText = "Offline")
    }

    fun startVoiceTransmission(lockMode: Boolean = false) {
        val config = _uiState.value.config ?: return
        if (!_uiState.value.isActive) return

        _uiState.update { it.copy(isTransmittingVoice = true, isVoiceLocked = lockMode) }
        audioEngine.startRecording(scope) { pcmChunk ->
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
        if (!_uiState.value.isTransmittingVoice) return
        audioEngine.stopRecording()
        if (playBeep) {
            scope.launch(Dispatchers.IO) { audioEngine.playRogerBeep(scope) }
        }
        _uiState.update { it.copy(isTransmittingVoice = false, isVoiceLocked = false) }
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
                    message = "${signalType.emoji} ${signalType.alertText}",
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
                    if (it.directPeerCount == 0) it.copy(statusText = "Scanning for squad (${config.squadCode})...") else it
                }
            }
            .addOnFailureListener { err ->
                _uiState.update { it.copy(statusText = "Mesh advertise err: ${err.localizedMessage ?: "Check BT/WiFi"}") }
            }

        connectionsClient.startDiscovery(serviceId, discoveryCallback, discOptions)
            .addOnFailureListener { err ->
                _uiState.update { it.copy(statusText = "Mesh scan err: ${err.localizedMessage ?: "Check BT/WiFi"}") }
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
                            message = "${packet.signalType.emoji} ${packet.callsign}: ${packet.signalType.alertText}",
                            isUrgent = packet.signalType.isUrgent,
                            timestampMs = now
                        )
                    )
                }
                scope.launch(Dispatchers.IO) { audioEngine.playAlertChime(packet.signalType.isUrgent, scope) }
            }
            is MeshPacket.Voice -> {
                scope.launch(Dispatchers.IO) { audioEngine.playVoiceChunk(packet.pcmAudio, scope) }
                _uiState.update { it.copy(activeSpeakerName = packet.callsign) }
                speakerClearJob?.cancel()
                speakerClearJob = scope.launch {
                    delay(700L)
                    _uiState.update { it.copy(activeSpeakerName = null) }
                }
            }
        }

        // Multi-hop mesh relay if TTL allows
        if (packet.ttl > 1) {
            val relayed = packet.withNextHop()
            broadcastToPeers(relayed, excludeEndpointId = fromEndpointId)
            _uiState.update { it.copy(packetsRelayed = it.packetsRelayed + 1) }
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
            if (GeoRadarMath.isMemberLeftBehind(dist, config.maxGapMeters, member.lastMovingMs, now)) {
                lastGapAlertAtMs = now
                val distLabel = GeoRadarMath.formatDistance(dist)
                _uiState.update {
                    it.copy(
                        latestAlert = SquadAlert(
                            id = "gap_${member.riderId}_$now",
                            senderName = member.callsign,
                            message = "⚠️ ${member.callsign} is $distLabel away / stopped!",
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
