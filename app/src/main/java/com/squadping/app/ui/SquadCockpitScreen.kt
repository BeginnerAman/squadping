package com.squadping.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.DeleteTargetKind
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

private data class PendingDeleteTarget(
    val id: String,
    val kind: DeleteTargetKind,
    val label: String
)

@Composable
fun SquadCockpitScreen(
    uiState: SquadUiState,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onToggleRadioFx: () -> Unit,
    onToggleAllowBuzz: () -> Unit,
    onRescan: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectTrackedMember: (String?) -> Unit,
    onBuzzMember: (String) -> Unit,
    onPttPress: () -> Unit,
    onPttRelease: () -> Unit,
    onToggleHandsFreeMic: () -> Unit,
    onSendSignal: (TacticalSignalType) -> Unit,
    onSendChat: (String) -> Unit,
    onChatTabChanged: (Boolean) -> Unit,
    onReplayClip: (VoiceClipItem) -> Unit,
    onDeleteItem: (id: String, kind: DeleteTargetKind, forEveryone: Boolean) -> Unit,
    onClearAlert: () -> Unit,
    onLeaveSquad: () -> Unit
) {
    val config = uiState.config
    val mode = config?.mode ?: SquadMode.FRIENDS_HANGOUT
    val memberList = uiState.members.values.sortedWith(
        compareByDescending<SquadMember> { it.isConnected }.thenBy { it.callsign }
    )
    val onlineCount = memberList.count { it.isConnected }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showBeaconOverlay by rememberSaveable { mutableStateOf(false) }
    var showSosDialog by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<PendingDeleteTarget?>(null) }
    var chatDraft by rememberSaveable { mutableStateOf("") }

    val chatListState = rememberLazyListState()

    LaunchedEffect(selectedTab) {
        onChatTabChanged(selectedTab == 1)
    }

    LaunchedEffect(uiState.chatMessages.size, selectedTab) {
        if (selectedTab == 1 && uiState.chatMessages.isNotEmpty()) {
            chatListState.animateScrollToItem(uiState.chatMessages.lastIndex)
        }
    }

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
                // Clean Single-Line Top Header Bar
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
                                        when {
                                            uiState.hardwareWarning != null -> SquadColors.AlertCrimson
                                            onlineCount > 0 -> SquadColors.StatusEmerald
                                            else -> SquadColors.WarningAmber
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = config?.normalizedCode ?: "SQUAD",
                                color = SquadColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = SquadColors.SurfaceElevated,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "$onlineCount online",
                                    color = if (onlineCount > 0) SquadColors.StatusEmerald else SquadColors.TextMuted,
                                    fontSize = 10.5.sp,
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

                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        TopIconPill(
                            icon = Icons.Rounded.Refresh,
                            description = "Rescan nearby",
                            active = false,
                            activeColor = SquadColors.AccentSoft,
                            onClick = onRescan
                        )
                        TopIconPill(
                            icon = Icons.Rounded.Flare,
                            description = "Find-Friend Beacon",
                            active = false,
                            activeColor = SquadColors.AccentSoft,
                            onClick = { showBeaconOverlay = true }
                        )
                        TopIconPill(
                            icon = if (uiState.allowIncomingBuzz) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                            description = "Allow Friends to Buzz Me",
                            active = uiState.allowIncomingBuzz,
                            activeColor = SquadColors.StatusEmerald,
                            onClick = onToggleAllowBuzz
                        )
                        TopIconPill(
                            icon = if (keepScreenOn) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            description = "Keep Screen On",
                            active = keepScreenOn,
                            activeColor = SquadColors.WarningAmber,
                            onClick = onToggleKeepScreenOn
                        )
                        TopIconPill(
                            icon = Icons.Rounded.PowerSettingsNew,
                            description = "Leave Squad",
                            active = true,
                            activeColor = SquadColors.AlertCrimson,
                            onClick = onLeaveSquad
                        )
                    }
                }

                // Hardware Warning (if Bluetooth or Location toggled off)
                if (uiState.hardwareWarning != null) {
                    Surface(
                        onClick = onOpenSettings,
                        color = SquadColors.AlertCrimson.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SquadColors.AlertCrimson.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = SquadColors.AlertCrimson,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${uiState.hardwareWarning} (Tap to open settings)",
                                color = SquadColors.TextPrimary,
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else if (uiState.activeSpeakerName != null) {
                    Surface(
                        color = SquadColors.PrimaryAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, SquadColors.PrimaryAccent.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = SquadColors.AccentSoft,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${uiState.activeSpeakerName} is speaking...",
                                color = SquadColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else if (uiState.latestAlert != null) {
                    val alert = uiState.latestAlert
                    val accent = if (alert.isUrgent) SquadColors.AlertCrimson else SquadColors.WarningAmber
                    Surface(
                        color = accent.copy(alpha = 0.13f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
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
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = alert.message,
                                color = SquadColors.TextPrimary,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onClearAlert, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = accent,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // Clean 2-Tab Capsule (Live Radar | Chat & Clips)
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
                            title = if (uiState.trackedMemberId != null) "Radar (Locked)" else "Live Radar",
                            hasDot = false,
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        val totalItems = uiState.chatMessages.size + uiState.voiceClips.size
                        SegmentTab(
                            title = if (totalItems > 0) "Chat & Clips ($totalItems)" else "Chat & Clips",
                            hasDot = uiState.hasUnreadActivity,
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (selectedTab == 0) {
                    // TAB 0: SPACIOUS RADAR + PEER CARDS + SINGLE-ROW QUICK PINGS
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
                            trackedMemberId = uiState.trackedMemberId,
                            onSelectTrackedMember = onSelectTrackedMember,
                            onBuzzMember = onBuzzMember,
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
                                    showSpeedMetrics = mode.showSpeedMetrics,
                                    isTracked = uiState.trackedMemberId == member.riderId,
                                    onClick = { onSelectTrackedMember(member.riderId) }
                                )
                            }
                        }
                    }

                    // Single-row clean Quick Signals (zero crowding, zero wrapping!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val quickSignals = listOf(
                            TacticalSignalType.QUICK_ONE,
                            TacticalSignalType.QUICK_TWO,
                            TacticalSignalType.QUICK_THREE,
                            TacticalSignalType.QUICK_FOUR
                        )
                        quickSignals.forEach { sig ->
                            QuickSignalPill(
                                signalType = sig,
                                mode = mode,
                                onClick = { onSendSignal(sig) }
                            )
                        }

                        Surface(
                            onClick = { showSosDialog = true },
                            color = SquadColors.AlertCrimson.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, SquadColors.AlertCrimson.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ReportProblem,
                                    contentDescription = "SOS",
                                    tint = SquadColors.AlertCrimson,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "SOS",
                                    color = SquadColors.AlertCrimson,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    // TAB 1: VOICE CLIPS (WITH DELETE) + OFFLINE GROUP CHAT (WITH DELETE)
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
                                        onTogglePlay = { onReplayClip(clip) },
                                        onRequestDelete = {
                                            pendingDelete = PendingDeleteTarget(
                                                id = clip.id,
                                                kind = DeleteTargetKind.VOICE_CLIP,
                                                label = "voice clip"
                                            )
                                        }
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
                                        text = "No messages yet. Text & voice clips sync completely offline.",
                                        color = SquadColors.TextMuted,
                                        fontSize = 13.sp
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = chatListState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(uiState.chatMessages, key = { it.id }) { msg ->
                                        ChatBubble(
                                            msg = msg,
                                            onRequestDelete = {
                                                pendingDelete = PendingDeleteTarget(
                                                    id = msg.id,
                                                    kind = DeleteTargetKind.CHAT,
                                                    label = "message"
                                                )
                                            }
                                        )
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
                                    focusedBorderColor = SquadColors.PrimaryAccent,
                                    unfocusedBorderColor = SquadColors.Border,
                                    focusedTextColor = SquadColors.TextPrimary,
                                    unfocusedTextColor = SquadColors.TextPrimary,
                                    cursorColor = SquadColors.PrimaryAccent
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
                                color = SquadColors.Platinum,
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

                // Bottom Walkie-Talkie PTT Dock with Live Mic Meter
                val dockHeight = if (isCompactHeight) 52.dp else 56.dp
                val animatedMic by animateFloatAsState(
                    targetValue = if (uiState.isTransmittingVoice) uiState.micLevel.coerceIn(0.08f, 1f) else 0f,
                    label = "micLevel"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(dockHeight)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (uiState.isTransmittingVoice) SquadColors.AlertCrimson.copy(alpha = 0.25f)
                                else SquadColors.Platinum
                            )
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
                        if (uiState.isTransmittingVoice) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(animatedMic)
                                    .background(SquadColors.AlertCrimson.copy(alpha = 0.85f))
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val contentTint = if (uiState.isTransmittingVoice) SquadColors.TextPrimary else SquadColors.Background
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Push to Talk",
                                tint = contentTint,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    uiState.isVoiceLocked -> "Mic Locked • Tap to Stop"
                                    uiState.isTransmittingVoice -> "Speaking..."
                                    else -> "Hold to Talk"
                                },
                                color = contentTint,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Radio Static FX Toggle
                    Surface(
                        onClick = onToggleRadioFx,
                        color = if (uiState.radioFxEnabled) SquadColors.PrimaryAccent.copy(alpha = 0.16f) else SquadColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (uiState.radioFxEnabled) SquadColors.PrimaryAccent.copy(alpha = 0.6f) else SquadColors.Border
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.size(dockHeight)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Radio FX",
                                tint = if (uiState.radioFxEnabled) SquadColors.AccentSoft else SquadColors.TextMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Hands-Free Mic Lock
                    Surface(
                        onClick = onToggleHandsFreeMic,
                        color = if (uiState.isVoiceLocked) SquadColors.AlertCrimson.copy(alpha = 0.22f) else SquadColors.SurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (uiState.isVoiceLocked) SquadColors.AlertCrimson else SquadColors.Border
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.size(dockHeight)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (uiState.isVoiceLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = "Hands-free Mic Lock",
                                tint = if (uiState.isVoiceLocked) SquadColors.AlertCrimson else SquadColors.TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Crowd Signal Beacon
        if (showBeaconOverlay && config != null) {
            BeaconOverlay(
                squadCode = config.normalizedCode,
                callsign = config.callsign,
                colorIndex = config.beaconColorIndex,
                onDismiss = { showBeaconOverlay = false }
            )
        }

        // Delete Message / Clip Confirmation Dialog
        pendingDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                containerColor = SquadColors.Surface,
                title = {
                    Text(
                        text = "Delete ${target.label}?",
                        color = SquadColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "Remove it only on this phone, or unsend it for everyone in your squad.",
                        color = SquadColors.TextMuted,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onDeleteItem(target.id, target.kind, true)
                            pendingDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SquadColors.AlertCrimson)
                    ) {
                        Text("Delete for Everyone", color = SquadColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(
                            onClick = {
                                onDeleteItem(target.id, target.kind, false)
                                pendingDelete = null
                            }
                        ) {
                            Text("Delete for Me", color = SquadColors.AccentSoft)
                        }
                        TextButton(onClick = { pendingDelete = null }) {
                            Text("Cancel", color = SquadColors.TextMuted)
                        }
                    }
                }
            )
        }

        // Safe SOS Confirmation Dialog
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
                        text = "This triggers an urgent alert for everyone connected in your squad.",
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
                        colors = ButtonDefaults.buttonColors(containerColor = SquadColors.AlertCrimson)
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
    activeColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (active) activeColor.copy(alpha = 0.16f) else SquadColors.SurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (active) activeColor.copy(alpha = 0.55f) else SquadColors.Border
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (active) activeColor else SquadColors.TextMuted,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun SegmentTab(
    title: String,
    hasDot: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) SquadColors.SurfaceElevated else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        modifier = modifier.height(34.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = if (selected) SquadColors.TextPrimary else SquadColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasDot) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(SquadColors.PrimaryAccent)
                )
            }
        }
    }
}

@Composable
private fun QuickSignalPill(
    signalType: TacticalSignalType,
    mode: SquadMode,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SquadColors.SurfaceElevated,
        border = BorderStroke(1.dp, SquadColors.Border),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = SquadIcons.forSignal(signalType, mode),
                contentDescription = null,
                tint = if (signalType.isUrgent) SquadColors.WarningAmber else SquadColors.AccentSoft,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = signalType.labelFor(mode),
                color = SquadColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PeerCard(
    member: SquadMember,
    selfLat: Double?,
    selfLon: Double?,
    showSpeedMetrics: Boolean,
    isTracked: Boolean,
    onClick: () -> Unit
) {
    val nowMs = System.currentTimeMillis()
    val bleFresh = (nowMs - member.bleLastSeenMs) < 6_000L
    val distText = when {
        !member.isConnected -> "Offline"
        selfLat != null && selfLon != null && member.latitude != null && member.longitude != null ->
            GeoRadarMath.formatDistance(
                GeoRadarMath.distanceMeters(selfLat, selfLon, member.latitude, member.longitude)
            )
        bleFresh && member.bleRssiDbm != null ->
            "~${GeoRadarMath.estimateBleDistanceMeters(member.bleRssiDbm).toInt()} m"
        else -> "Connected"
    }
    Surface(
        onClick = onClick,
        color = if (isTracked) SquadColors.PrimaryAccent.copy(alpha = 0.16f) else SquadColors.Surface,
        border = BorderStroke(
            1.dp,
            if (isTracked) SquadColors.PrimaryAccent else SquadColors.Border
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (member.isConnected) SquadColors.StatusEmerald else SquadColors.TextMuted)
            )
            Text(
                text = member.callsign,
                color = SquadColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = if (member.isConnected && showSpeedMetrics) {
                    "$distText • ${member.speedKmh.toInt()} km/h"
                } else distText,
                color = SquadColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun VoiceClipCard(
    clip: VoiceClipItem,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val secText = "%.1fs".format(clip.durationMs / 1000.0)
    Surface(
        onClick = onTogglePlay,
        color = if (isPlaying) SquadColors.PrimaryAccent.copy(alpha = 0.16f) else SquadColors.Surface,
        border = BorderStroke(
            1.dp,
            if (isPlaying) SquadColors.PrimaryAccent else SquadColors.Border
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = if (clip.isMine) 4.dp else 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = "Play voice clip",
                tint = if (isPlaying) SquadColors.StatusEmerald else SquadColors.AccentSoft,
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
            if (clip.isMine) {
                IconButton(onClick = onRequestDelete, modifier = Modifier.size(26.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete clip",
                        tint = SquadColors.TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(
    msg: SquadChatMessage,
    onRequestDelete: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeText = remember(msg.timestampMs) { timeFormat.format(Date(msg.timestampMs)) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (msg.isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (msg.isMine) SquadColors.PrimaryAccent.copy(alpha = 0.16f) else SquadColors.SurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (msg.isMine) SquadColors.PrimaryAccent.copy(alpha = 0.45f) else SquadColors.Border
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 10.dp, end = if (msg.isMine) 4.dp else 10.dp, top = 7.dp, bottom = 7.dp)
            ) {
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    if (!msg.isMine) {
                        Text(
                            text = msg.senderName,
                            color = SquadColors.AccentSoft,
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
                        fontSize = 9.5.sp
                    )
                }
                if (msg.isMine) {
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(onClick = onRequestDelete, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete message",
                            tint = SquadColors.TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}
