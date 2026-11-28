package com.squadping.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.SquadConfig
import com.squadping.app.model.SquadMode
import com.squadping.app.ui.theme.SquadColors
import com.squadping.app.ui.theme.SquadIcons
import kotlin.math.roundToInt
import kotlin.random.Random

@Composable
fun JoinSquadScreen(
    initialCallsign: String,
    initialSquadCode: String,
    hasAllPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onShareSquadCode: (String) -> Unit,
    onJoinSquad: (SquadConfig) -> Unit,
    riderId: String
) {
    var callsign by rememberSaveable { mutableStateOf(initialCallsign) }
    var squadCode by rememberSaveable { mutableStateOf(initialSquadCode) }
    var selectedMode by rememberSaveable { mutableStateOf(SquadMode.FRIENDS_HANGOUT) }
    var maxGapMeters by rememberSaveable { mutableFloatStateOf(selectedMode.defaultMaxGapMeters.toFloat()) }
    var radioFxEnabled by rememberSaveable { mutableStateOf(true) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SquadColors.RadarGreen,
        unfocusedBorderColor = SquadColors.Border,
        focusedLabelColor = SquadColors.RadarGreen,
        unfocusedLabelColor = SquadColors.TextMuted,
        focusedTextColor = SquadColors.TextPrimary,
        unfocusedTextColor = SquadColors.TextPrimary,
        cursorColor = SquadColors.RadarGreen
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SquadColors.Background)
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Surface(
                color = SquadColors.RadarGreen.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, SquadColors.RadarGreen.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.TrackChanges,
                        contentDescription = "SquadPing Logo",
                        tint = SquadColors.RadarGreen,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "SquadPing",
                    color = SquadColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = "Offline Walkie-Talkie, Chat & Live Radar",
                    color = SquadColors.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Identity & Squad Code Card
        Card(
            colors = CardDefaults.cardColors(containerColor = SquadColors.Surface),
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = callsign,
                    onValueChange = { callsign = it.take(16) },
                    label = { Text("Your Nickname") },
                    placeholder = { Text("e.g. Aman") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = squadCode,
                    onValueChange = { squadCode = it.uppercase().take(16) },
                    label = { Text("Squad Channel Code") },
                    placeholder = { Text("e.g. SQUAD-01") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(12.dp),
                    trailingIcon = {
                        Row {
                            IconButton(
                                onClick = {
                                    val tags = listOf("ALPHA", "SQUAD", "CAMP", "SPARK", "NIGHT")
                                    val code = "${tags.random()}-${Random.nextInt(10, 99)}"
                                    squadCode = code
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Generate random code",
                                    tint = SquadColors.RadarCyan
                                )
                            }
                            IconButton(
                                onClick = {
                                    onShareSquadCode(squadCode.trim().ifEmpty { "SQUAD-01" })
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share code",
                                    tint = SquadColors.RadarGreen
                                )
                            }
                        }
                    },
                    supportingText = {
                        Text(
                            text = "Everyone entering the same code connects automatically offline",
                            color = SquadColors.TextMuted,
                            fontSize = 11.sp
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2x2 Universal Mode Grid (Zero wrapping across screen sizes)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Choose Activity Mode",
                color = SquadColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 2.dp)
            )
            val rows = SquadMode.entries.chunked(2)
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { mode ->
                        ModeCard(
                            mode = mode,
                            selected = selectedMode == mode,
                            onClick = {
                                selectedMode = mode
                                maxGapMeters = mode.defaultMaxGapMeters.toFloat()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Collapsible Advanced Settings
        Surface(
            onClick = { showAdvanced = !showAdvanced },
            color = SquadColors.Surface,
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = SquadColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Advanced Settings",
                            color = SquadColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = SquadColors.TextMuted
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Distance Alert Threshold",
                                color = SquadColors.TextMuted,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "${maxGapMeters.roundToInt()} m",
                                color = SquadColors.RadarCyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = maxGapMeters,
                            onValueChange = { maxGapMeters = it },
                            valueRange = 150f..1000f,
                            steps = 16,
                            colors = SliderDefaults.colors(
                                thumbColor = SquadColors.RadarGreen,
                                activeTrackColor = SquadColors.RadarGreen
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Walkie Radio Click Sound",
                                    color = SquadColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Classic radio static & roger beep",
                                    color = SquadColors.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                            Switch(
                                checked = radioFxEnabled,
                                onCheckedChange = { radioFxEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SquadColors.Background,
                                    checkedTrackColor = SquadColors.RadarGreen
                                )
                            )
                        }
                    }
                }
            }
        }

        // Permissions Banner
        if (!hasAllPermissions) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SquadColors.WarningAmber.copy(alpha = 0.1f)),
                border = BorderStroke(1.dp, SquadColors.WarningAmber.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = SquadColors.WarningAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Permissions Needed",
                            color = SquadColors.WarningAmber,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "Allow Bluetooth, Wi-Fi, GPS & Mic to connect offline.",
                            color = SquadColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onRequestPermissions,
                        border = BorderStroke(1.dp, SquadColors.WarningAmber.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Allow", color = SquadColors.WarningAmber, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }

        // Primary CTA
        Button(
            onClick = {
                if (!hasAllPermissions) {
                    onRequestPermissions()
                } else {
                    onJoinSquad(
                        SquadConfig(
                            riderId = riderId,
                            callsign = callsign.trim().ifEmpty { "Friend" },
                            squadCode = squadCode.trim().ifEmpty { "SQUAD-01" },
                            mode = selectedMode,
                            maxGapMeters = maxGapMeters.roundToInt(),
                            radioFxEnabled = radioFxEnabled
                        )
                    )
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = SquadColors.RadarGreen,
                contentColor = SquadColors.Background
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text(
                text = if (hasAllPermissions) "JOIN SQUAD" else "ALLOW PERMISSIONS & JOIN",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = "Works without SIM or internet • Keep Bluetooth, Wi-Fi & Location ON",
            color = SquadColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun ModeCard(
    mode: SquadMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (selected) SquadColors.RadarGreen else SquadColors.TextMuted
    Surface(
        onClick = onClick,
        color = if (selected) SquadColors.RadarGreen.copy(alpha = 0.12f) else SquadColors.Surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) SquadColors.RadarGreen else SquadColors.Border
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.height(78.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = SquadIcons.forMode(mode),
                contentDescription = mode.title,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = mode.title,
                    color = if (selected) SquadColors.TextPrimary else SquadColors.TextPrimary.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = mode.subtitle,
                    color = SquadColors.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
