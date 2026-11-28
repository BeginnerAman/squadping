package com.squadping.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.squadping.app.model.SquadConfig
import com.squadping.app.model.SquadMode
import com.squadping.app.ui.theme.SquadColors
import kotlin.math.roundToInt

@Composable
fun JoinSquadScreen(
    initialCallsign: String,
    initialSquadCode: String,
    hasAllPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onJoinSquad: (SquadConfig) -> Unit,
    riderId: String
) {
    var callsign by remember { mutableStateOf(initialCallsign) }
    var squadCode by remember { mutableStateOf(initialSquadCode) }
    var selectedMode by remember { mutableStateOf(SquadMode.BIKE_CONVOY) }
    var maxGapMeters by remember { mutableFloatStateOf(selectedMode.defaultMaxGapMeters.toFloat()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SquadColors.Background)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "SQUADPING",
            color = SquadColors.RadarGreen,
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp
        )
        Text(
            text = "Zero-Network Walkie-Talkie & Tactical Squad Radar",
            color = SquadColors.TextMuted,
            fontSize = 14.sp
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = SquadColors.Surface),
            border = BorderStroke(1.dp, SquadColors.Border),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = callsign,
                    onValueChange = { callsign = it.take(16) },
                    label = { Text("Your Rider / Trek Name") },
                    placeholder = { Text("e.g. Aman") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = squadCode,
                    onValueChange = { squadCode = it.uppercase().take(16) },
                    label = { Text("Squad Channel Code") },
                    placeholder = { Text("e.g. LADAKH-01") },
                    singleLine = true,
                    supportingText = {
                        Text(
                            "Friends enter the same code to auto-connect offline",
                            color = SquadColors.TextMuted,
                            fontSize = 12.sp
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Activity Mode",
                    color = SquadColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SquadMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = {
                                selectedMode = mode
                                maxGapMeters = mode.defaultMaxGapMeters.toFloat()
                            },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SquadColors.RadarGreen.copy(alpha = 0.2f),
                                selectedLabelColor = SquadColors.RadarGreen
                            )
                        )
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Left-Behind Alert Distance",
                            color = SquadColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${maxGapMeters.roundToInt()} m",
                            color = SquadColors.RadarCyan,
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
                }
            }
        }

        if (!hasAllPermissions) {
            Card(
                colors = CardDefaults.cardColors(containerColor = SquadColors.WarningAmber.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, SquadColors.WarningAmber.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Offline Hardware Permissions Needed",
                        color = SquadColors.WarningAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Bluetooth, Wi-Fi Direct, GPS & Mic are required for zero-SIM walkie-talkie & radar.",
                        color = SquadColors.TextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onRequestPermissions,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Grant Permissions", color = SquadColors.WarningAmber)
                    }
                }
            }
        }

        Button(
            onClick = {
                if (!hasAllPermissions) {
                    onRequestPermissions()
                } else {
                    onJoinSquad(
                        SquadConfig(
                            riderId = riderId,
                            callsign = callsign.trim().ifEmpty { "Rider" },
                            squadCode = squadCode.trim().ifEmpty { "SQUAD-1" },
                            mode = selectedMode,
                            maxGapMeters = maxGapMeters.roundToInt()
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
                .height(60.dp)
        ) {
            Text(
                text = if (hasAllPermissions) "START OFFLINE MESH" else "ALLOW & CONTINUE",
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = SquadColors.Surface),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "How Multi-Hop Mesh Works",
                    color = SquadColors.RadarCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    text = "• Works in Airplane Mode (turn on Bluetooth + Wi-Fi + GPS).\n• Voice & GPS hop across riders (up to 3 hops) to extend convoy range.\n• Zero cellular data, zero external servers.",
                    color = SquadColors.TextMuted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}
