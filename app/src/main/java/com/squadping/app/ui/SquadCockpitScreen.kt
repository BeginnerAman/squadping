package com.squadping.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.SquadChatMessage
import com.squadping.app.model.SquadMember
import com.squadping.app.model.SquadMode
import com.squadping.app.model.SquadUiState
import com.squadping.app.model.TacticalSignalType
import com.squadping.app.model.VoiceClipItem
import com.squadping.app.ui.theme.SquadColors
import com.squadping.app.ui.theme.SquadIcons
import com.squadping.app.util.GeoRadarMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SquadCockpitScreen(
    uiState: SquadUiState,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onToggleRadioFx: () -> Unit,
    onPttPress: () -> Unit,
    onPttRelease: () -> Unit,
    onToggleHandsFreeMic: () -> Unit,
    onSendSignal: (TacticalSignalType) -> Unit,
    onSendChat: (String) -> Unit,
    onReplayClip: (VoiceClipItem) -> Unit,
    onClearAlert: () -> Unit,
    onLeaveSquad: () -> Unit
) {
    val config = uiState.config
    val mode = config?.mode ?: SquadMode.FRIENDS_HANGOUT
    val memberList = uiState.members.values.sortedBy { it.callsign }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Radar, 1 = Chat & Clips
    var showBeaconOverlay by rememberSaveable { mutableStateOf(false) }
    var showSosDialog by rememberSaveable { mutableStateOf(false) }
    var chatDraft by rememberSaveable { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SquadColors.Background)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            val isCompactHeight = maxHeight < 680.dp

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 10.dp)
            ) {
                // Single-line responsive Top Bar (Zero text wrapping)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.directPeerCount > 0) SquadColors.RadarGreen else SquadColors.WarningAmber
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = config?.normalizedCode ?: "SQUAD",
                                color = SquadColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = SquadColors.SurfaceElevated,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${memberList.size} online",
                                    color = SquadColors.RadarCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            Text(
                                text = if (mode.showSpeedMetrics) {
                                    "${uiState.statusText} • ${uiState.selfSpeedKmh.toInt()} km/h"
                                } else {
                                    uiState.statusText
                                },
                                color = SquadColors.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.BatteryStd,
                                contentDescription = null,
                                tint = SquadColors.TextMuted,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "${uiState.selfBatteryPct}%",
                                color = SquadColors.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }

                    // Compact Icon Action Cluster (Never wraps)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TopIconPill(
                            icon = Icons.Rounded.Flare,
                            description = "Find-Friend Beacon",
                            active = false,
                            activeColor = SquadColors.RadarCyan,
                            onClick = { showBeaconOverlay = true }
                        )
                        TopIconPill(
                            icon = Icons.Rounded.GraphicEq,
                            description = "Radio FX",
                            active = uiState.radioFxEnabled,
                            activeColor = SquadColors.RadarGreen,
                            onClick = onToggleRadioFx
                        )
                        TopIconPill(
                            icon = if (keepScreenOn) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            description = "Screen Keep On",
                            active = keepScreenOn,
                            activeColor = SquadColors.WarningAmber,
                            onClick = onToggleKeepScreenOn
                        )
                        TopIconPill(
                            icon = Icons.Rounded.PowerSettingsNew,
                            description = "Leave Squad",
                            active = true,
                            activeColor = SquadColors.AlertRed,
                            onClick = onLeaveSquad
                        )
                    }
                }

                // Active Speaker / Alert Banner
                if (uiState.activeSpeakerName != null) {
                    Surface(
                        color = SquadColors.RadarGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SquadColors.RadarGreen.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = SquadColors.RadarGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${uiState.activeSpeakerName} is speaking...",
                                color = SquadColors.RadarGreenBright,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else if (uiState.latestAlert != null) {
                    val alert = uiState.latestAlert
                    val accent = if (alert.isUrgent) SquadColors.AlertRed else SquadColors.WarningAmber
                    Surface(
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = alert.message,
                                color = SquadColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onClearAlert, modifier = Modifier.size(30.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Clean 2-Tab Capsule (Radar | Chat & Clips)
                Surface(
                    color = SquadColors.Surface,
                    border = BorderStroke(1.dp, SquadColors.Border),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SegmentTab(
                            title = "Live Radar",
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        val chatCount = uiState.chatMessages.size + uiState.voiceClips.size
                        SegmentTab(
                            title = if (chatCount > 0) "Chat & Clips ($chatCount)" else "Chat & Clips",
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Main Content Area
                if (selectedTab == 0) {
                    // TAB 0: RADAR + PEERS + 2x2 QUICK PINGS
                    Surface(
                        color = SquadColors.Surface,
                        border = BorderStroke(1.dp, SquadColors.Border),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        SquadRadarCanvas(
                            selfLat = uiState.selfLat,
                            selfLon = uiState.selfLon,
                            selfHeadingDeg = uiState.selfHeadingDeg,
                            maxGapMeters = config?.maxGapMeters ?: 250,
                            hasGpsLock = uiState.hasGpsLock,
                            showSpeedMetrics = mode.showSpeedMetrics,
                            members = memberList,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (memberList.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            memberList.forEach { member ->
                                PeerCard(
                                    member = member,
                                    selfLat = uiState.selfLat,
                                    selfLon = uiState.selfLon,
                                    showSpeedMetrics = mode.showSpeedMetrics
                                )
                            }
                        }
                    }

                    // Clean 2x2 Quick Ping Grid + Dedicated SOS Row (Zero crowding/wrapping)
                    val btnHeight = if (isCompactHeight) 40.dp else 44.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickSignalButton(
                            signalType = TacticalSignalType.QUICK_ONE,
                            mode = mode,
                            onClick = { onSendSignal(TacticalSignalType.QUICK_ONE) },
                            modifier = Modifier
                                .weight(1f)
                                .height(btnHeight)
                        )
                        QuickSignalButton(
                            signalType = TacticalSignalType.QUICK_TWO,
                            mode = mode,
                            onClick = { onSendSignal(TacticalSignalType.QUICK_TWO) },
                            modifier = Modifier
                                .weight(1f)
                                .height(btnHeight)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickSignalButton(
                            signalType = TacticalSignalType.QUICK_THREE,
                            mode = mode,
                            onClick = { onSendSignal(TacticalSignalType.QUICK_THREE) },
                            modifier = Modifier
                                .weight(1f)
                                .height(btnHeight)
                        )
                        QuickSignalButton(
                            signalType = TacticalSignalType.QUICK_FOUR,
                            mode = mode,
                            onClick = { onSendSignal(TacticalSignalType.QUICK_FOUR) },
                            modifier = Modifier
                                .weight(1f)
                                .height(btnHeight)
                        )
                        Surface(
                            onClick = { showSosDialog = true },
                            color = SquadColors.AlertRed.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, SquadColors.AlertRed.copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(0.72f)
                                .height(btnHeight)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ReportProblem,
                                    contentDescription = "SOS",
                                    tint = SquadColors.AlertRed,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "SOS",
                                    color = SquadColors.AlertRed,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    // TAB 1: OFFLINE VOICE CLIPS REPLAY + GROUP TEXT CHAT
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (uiState.voiceClips.isNotEmpty()) {
                            Text(
                                text = "Recent Voice Clips",
                                color = SquadColors.TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                uiState.voiceClips.forEach { clip ->
                                    VoiceClipCard(
                                        clip = clip,
                                        isPlaying = uiState.playingClipId == clip.id,
                                        onTogglePlay = { onReplayClip(clip) }
                                    )
                                }
                            }
                        }

                        Surface(
                            color = SquadColors.Surface,
                            border = BorderStroke(1.dp, SquadColors.Border),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            if (uiState.chatMessages.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No messages yet. Text & voice clips work completely offline.",
                                        color = SquadColors.TextMuted,
                                        fontSize = 13.sp
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(uiState.chatMessages, key = { it.id }) { msg ->
                                        ChatBubble(msg = msg)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = chatDraft,
                                onValueChange = { chatDraft = it.take(240) },
                                placeholder = { Text("Message squad offline...", fontSize = 13.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = SquadColors.RadarGreen,
                                    unfocusedBorderColor = SquadColors.Border,
                                    focusedTextColor = SquadColors.TextPrimary,
                                    unfocusedTextColor = SquadColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = {
                                    if (chatDraft.isNotBlank()) {
                                        onSendChat(chatDraft)
                                        chatDraft = ""
                                    }
                                },
                                color = SquadColors.RadarGreen,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Send,
                                        contentDescription = "Send",
                                        tint = SquadColors.Background
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Walkie-Talkie PTT Dock (Always accessible)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val pttColor = if (uiState.isTransmittingVoice) SquadColors.AlertRed else SquadColors.RadarGreen
                    val dockHeight = if (isCompactHeight) 54.dp else 58.dp

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(dockHeight)
                            .clip(RoundedCornerShape(16.dp))
                            .background(pttColor)
                            .pointerInput(uiState.isVoiceLocked) {
                                detectTapGestures(
                                    onPress = {
                                        if (!uiState.isVoiceLocked) {
                                            onPttPress()
                                            tryAwaitRelease()
                                            onPttRelease()
                                        } else {
                                            onToggleHandsFreeMic()
                                        }
                                    }
                                )
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Push to Talk",
                                tint = SquadColors.Background,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    uiState.isVoiceLocked -> "MIC LOCKED • TAP TO STOP"
                                    uiState.isTransmittingVoice -> "TRANSMITTING..."
                                    else -> "HOLD TO TALK"
                                },
                                color = SquadColors.Background,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = onToggleHandsFreeMic,
                        color = if (uiState.isVoiceLocked) SquadColors.AlertRed.copy(alpha = 0.22f) else SquadColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (uiState.isVoiceLocked) SquadColors.AlertRed else SquadColors.Border
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.size(dockHeight)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (uiState.isVoiceLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = "Hands-free Mic Lock",
                                tint = if (uiState.isVoiceLocked) SquadColors.AlertRed else SquadColors.RadarCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Crowd Find-Friend Beacon Overlay
        if (showBeaconOverlay && config != null) {
            BeaconOverlay(
                squadCode = config.normalizedCode,
                callsign = config.callsign,
                colorIndex = config.beaconColorIndex,
                onDismiss = { showBeaconOverlay = false }
            )
        }

        // Safe SOS Confirmation Dialog (prevents accidental taps)
        if (showSosDialog) {
            AlertDialog(
                onDismissRequest = { showSosDialog = false },
                containerColor = SquadColors.Surface,
                title = {
                    Text(
                        text = "Send Emergency SOS?",
                        color = SquadColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "This triggers an urgent audio & screen alert for everyone connected in your squad.",
                        color = SquadColors.TextMuted,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showSosDialog = false
                            onSendSignal(TacticalSignalType.SOS_EMERGENCY)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SquadColors.AlertRed)
                    ) {
                        Text("Send SOS", color = SquadColors.TextPrimary, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSosDialog = false }) {
                        Text("Cancel", color = SquadColors.TextMuted)
                    }
                }
            )
        }
    }
}

@Composable
private fun TopIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean,
    activeColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (active) activeColor.copy(alpha = 0.16f) else SquadColors.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (active) activeColor.copy(alpha = 0.6f) else SquadColors.Border
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (active) activeColor else SquadColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SegmentTab(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) SquadColors.SurfaceElevated else androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        modifier = modifier.height(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = title,
                color = if (selected) SquadColors.TextPrimary else SquadColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickSignalButton(
    signalType: TacticalSignalType,
    mode: SquadMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = SquadColors.SurfaceElevated,
        border = BorderStroke(1.dp, SquadColors.Border),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = SquadIcons.forSignal(signalType, mode),
                contentDescription = null,
                tint = if (signalType.isUrgent) SquadColors.WarningAmber else SquadColors.RadarCyan,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = signalType.labelFor(mode),
                color = SquadColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PeerCard(
    member: SquadMember,
    selfLat: Double?,
    selfLon: Double?,
    showSpeedMetrics: Boolean
) {
    val distText = if (selfLat != null && selfLon != null && member.latitude != null && member.longitude != null) {
        GeoRadarMath.formatDistance(
            GeoRadarMath.distanceMeters(selfLat, selfLon, member.latitude, member.longitude)
        )
    } else {
        "Connected"
    }
    Surface(
        color = SquadColors.Surface,
        border = BorderStroke(1.dp, SquadColors.Border),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(SquadColors.RadarGreen)
            )
            Text(
                text = member.callsign,
                color = SquadColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = if (showSpeedMetrics) "$distText • ${member.speedKmh.toInt()} km/h" else distText,
                color = SquadColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
            if (member.batteryPct >= 0) {
                Text(
                    text = "${member.batteryPct}%",
                    color = if (member.batteryPct < 20) SquadColors.AlertRed else SquadColors.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun VoiceClipCard(
    clip: VoiceClipItem,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit
) {
    val secText = "%.1fs".format(clip.durationMs / 1000.0)
    Surface(
        onClick = onTogglePlay,
        color = if (isPlaying) SquadColors.RadarGreen.copy(alpha = 0.16f) else SquadColors.Surface,
        border = BorderStroke(
            1.dp,
            if (isPlaying) SquadColors.RadarGreen else SquadColors.Border
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = "Play voice clip",
                tint = if (isPlaying) SquadColors.RadarGreen else SquadColors.RadarCyan,
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = if (clip.isMine) "You" else clip.senderName,
                    color = SquadColors.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = secText,
                    color = SquadColors.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ChatBubble(msg: SquadChatMessage) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeText = remember(msg.timestampMs) { timeFormat.format(Date(msg.timestampMs)) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (msg.isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (msg.isMine) SquadColors.RadarGreen.copy(alpha = 0.16f) else SquadColors.SurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (msg.isMine) SquadColors.RadarGreen.copy(alpha = 0.4f) else SquadColors.Border
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                if (!msg.isMine) {
                    Text(
                        text = msg.senderName,
                        color = SquadColors.RadarCyan,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = msg.text,
                    color = SquadColors.TextPrimary,
                    fontSize = 13.sp
                )
                Text(
                    text = if (msg.hops > 1) "$timeText • ${msg.hops} hops" else timeText,
                    color = SquadColors.TextMuted,
                    fontSize = 9.5.sp,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}
