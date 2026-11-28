package com.squadping.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.SquadMember
import com.squadping.app.model.SquadUiState
import com.squadping.app.model.TacticalSignalType
import com.squadping.app.ui.theme.SquadColors
import com.squadping.app.util.GeoRadarMath

@Composable
fun SquadCockpitScreen(
    uiState: SquadUiState,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: () -> Unit,
    onPttPress: () -> Unit,
    onPttRelease: () -> Unit,
    onToggleHandsFreeMic: () -> Unit,
    onSendSignal: (TacticalSignalType) -> Unit,
    onClearAlert: () -> Unit,
    onLeaveSquad: () -> Unit
) {
    val config = uiState.config
    val memberList = uiState.members.values.sortedBy { it.callsign }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SquadColors.Background)
            .systemBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Top HUD Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = config?.squadCode ?: "SQUAD",
                        color = SquadColors.RadarGreen,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = SquadColors.SurfaceElevated,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "${uiState.directPeerCount} direct • ${memberList.size} visible",
                            color = SquadColors.RadarCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = "${uiState.statusText} • ${uiState.selfSpeedKmh.toInt()} km/h • 🔋${uiState.selfBatteryPct}%",
                    color = SquadColors.TextMuted,
                    fontSize = 11.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onToggleKeepScreenOn,
                    color = if (keepScreenOn) SquadColors.WarningAmber.copy(alpha = 0.2f) else SquadColors.SurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (keepScreenOn) SquadColors.WarningAmber else SquadColors.Border
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (keepScreenOn) "☀️ ON" else "🌙 AUTO",
                        color = if (keepScreenOn) SquadColors.WarningAmber else SquadColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                    )
                }

                OutlinedButton(
                    onClick = onLeaveSquad,
                    border = BorderStroke(1.dp, SquadColors.AlertRed.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("EXIT", color = SquadColors.AlertRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Active Incoming Speaker or Alert Banner
        if (uiState.activeSpeakerName != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SquadColors.RadarGreen.copy(alpha = 0.18f)),
                border = BorderStroke(1.dp, SquadColors.RadarGreen),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "🎙️ ${uiState.activeSpeakerName} is speaking...",
                    color = SquadColors.RadarGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        } else if (uiState.latestAlert != null) {
            val alert = uiState.latestAlert
            val accent = if (alert.isUrgent) SquadColors.AlertRed else SquadColors.WarningAmber
            Card(
                colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.16f)),
                border = BorderStroke(1.dp, accent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = alert.message,
                        color = SquadColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClearAlert, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = accent)
                    }
                }
            }
        }

        // Centerpiece Live Tactical Radar
        SquadRadarCanvas(
            selfLat = uiState.selfLat,
            selfLon = uiState.selfLon,
            selfHeadingDeg = uiState.selfHeadingDeg,
            maxGapMeters = config?.maxGapMeters ?: 350,
            members = memberList,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        // Connected Peers Strip (useful even indoors before GPS lock)
        if (memberList.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                memberList.forEach { member ->
                    PeerChip(member = member, selfLat = uiState.selfLat, selfLon = uiState.selfLon)
                }
            }
        }

        // 4 Quick Glove-Friendly Signals + SOS
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val quickSignals = listOf(
                TacticalSignalType.CHAI_BREAK,
                TacticalSignalType.HAZARD_AHEAD,
                TacticalSignalType.NEED_HELP,
                TacticalSignalType.WAIT_UP
            )
            quickSignals.forEach { sig ->
                Button(
                    onClick = { onSendSignal(sig) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SquadColors.SurfaceElevated,
                        contentColor = SquadColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp, horizontal = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(sig.emoji, fontSize = 18.sp)
                        Text(sig.shortLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Button(
                onClick = { onSendSignal(TacticalSignalType.SOS_EMERGENCY) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SquadColors.AlertRed,
                    contentColor = SquadColors.TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp, horizontal = 6.dp),
                modifier = Modifier.weight(0.95f)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🆘", fontSize = 18.sp)
                    Text("SOS", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // Bottom Walkie-Talkie PTT Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val pttColor = if (uiState.isTransmittingVoice) SquadColors.AlertRed else SquadColors.RadarGreen

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(68.dp)
                    .clip(RoundedCornerShape(18.dp))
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Push to Talk",
                        tint = SquadColors.Background,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            uiState.isVoiceLocked -> "MIC LOCKED • TAP TO STOP"
                            uiState.isTransmittingVoice -> "TRANSMITTING VOICE..."
                            else -> "HOLD TO TALK (PTT)"
                        },
                        color = SquadColors.Background,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }
            }

            // Handlebar Hands-Free Mic Lock Button
            Surface(
                onClick = onToggleHandsFreeMic,
                color = if (uiState.isVoiceLocked) SquadColors.AlertRed.copy(alpha = 0.25f) else SquadColors.SurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    if (uiState.isVoiceLocked) SquadColors.AlertRed else SquadColors.Border
                ),
                shape = CircleShape,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (uiState.isVoiceLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = "Hands-free Mic Lock",
                        tint = if (uiState.isVoiceLocked) SquadColors.AlertRed else SquadColors.RadarCyan
                    )
                }
            }
        }
    }
}

@Composable
private fun PeerChip(
    member: SquadMember,
    selfLat: Double?,
    selfLon: Double?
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
        Text(
            text = "${member.callsign} • $distText • ${member.speedKmh.toInt()} km/h",
            color = SquadColors.TextPrimary,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
