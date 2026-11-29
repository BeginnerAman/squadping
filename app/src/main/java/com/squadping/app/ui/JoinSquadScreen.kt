package com.squadping.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.res.painterResource
import com.squadping.app.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
    lastSessionConfig: SquadConfig?,
    hasAllPermissions: Boolean,
    hardwareWarning: String?,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onShareSquadCode: (String) -> Unit,
    onScanQrClick: () -> Unit,
    scannedQr: ParsedSquadQr?,
    onConsumeScannedQr: () -> Unit,
    onDismissLastSession: () -> Unit,
    onJoinSquad: (SquadConfig) -> Unit,
    riderId: String
) {
    var callsign by rememberSaveable { mutableStateOf(initialCallsign) }
    var squadCode by rememberSaveable { mutableStateOf(initialSquadCode) }
    var selectedMode by rememberSaveable { mutableStateOf(lastSessionConfig?.mode ?: SquadMode.FRIENDS_HANGOUT) }
    var maxGapMeters by rememberSaveable {
        mutableFloatStateOf((lastSessionConfig?.maxGapMeters ?: selectedMode.defaultMaxGapMeters).toFloat())
    }
    var radioFxEnabled by rememberSaveable { mutableStateOf(lastSessionConfig?.radioFxEnabled ?: true) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var showQrDialog by rememberSaveable { mutableStateOf(false) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(scannedQr) {
        scannedQr?.let { qr ->
            squadCode = qr.squadCode
            qr.mode?.let { mode ->
                selectedMode = mode
                maxGapMeters = mode.defaultMaxGapMeters.toFloat()
            }
            validationError = null
            onConsumeScannedQr()
        }
    }

    val squadCodeFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SquadColors.PrimaryAccent,
        unfocusedBorderColor = SquadColors.Border,
        focusedLabelColor = SquadColors.AccentSoft,
        unfocusedLabelColor = SquadColors.TextMuted,
        focusedTextColor = SquadColors.TextPrimary,
        unfocusedTextColor = SquadColors.TextPrimary,
        cursorColor = SquadColors.PrimaryAccent
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SquadColors.Background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Sticky Pinned Brand Header (never scrolls off screen)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SquadColors.Background)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Surface(
                    color = SquadColors.Surface,
                    border = BorderStroke(1.dp, SquadColors.Border),
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier.size(42.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_squadping_logo),
                        contentDescription = "SquadPing Logo",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SquadPing",
                        color = SquadColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = "Offline Walkie-Talkie, Chat & Precision Radar",
                        color = SquadColors.TextMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = SquadColors.Border)
        }

        // Scrollable Body Below Sticky Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Quick 1-Tap Reconnect Card if user recently exited a squad
            if (lastSessionConfig != null) {
                Surface(
                    color = SquadColors.PrimaryAccent.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, SquadColors.PrimaryAccent.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "LAST SESSION",
                                color = SquadColors.AccentSoft,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = lastSessionConfig.normalizedCode,
                                color = SquadColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${lastSessionConfig.callsign} • ${lastSessionConfig.mode.title}",
                                color = SquadColors.TextMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = {
                                if (!hasAllPermissions) {
                                    onRequestPermissions()
                                } else {
                                    onJoinSquad(lastSessionConfig)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SquadColors.Platinum,
                                contentColor = SquadColors.Background
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Reconnect",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }

                        IconButton(
                            onClick = onDismissLastSession,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss recent session",
                                tint = SquadColors.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Identity & Channel Card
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
                        onValueChange = {
                            callsign = it.take(16)
                            validationError = null
                        },
                        label = { Text("Your Name") },
                        placeholder = { Text("Enter your nickname") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { squadCodeFocus.requestFocus() }),
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = squadCode,
                        onValueChange = {
                            squadCode = it.uppercase().take(16)
                            validationError = null
                        },
                        label = { Text("Squad Channel Code") },
                        placeholder = { Text("e.g. TRIP-42 or tap shuffle") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        colors = fieldColors,
                        shape = RoundedCornerShape(12.dp),
                        trailingIcon = {
                            Row {
                                IconButton(
                                    onClick = {
                                        val tags = listOf("CAMP", "SQUAD", "METRO", "PULSE", "CREW")
                                        squadCode = "${tags.random()}-${Random.nextInt(10, 99)}"
                                        validationError = null
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Generate random code",
                                        tint = SquadColors.AccentSoft
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val codeToShare = squadCode.trim().ifEmpty {
                                            val generated = "CREW-${Random.nextInt(10, 99)}"
                                            squadCode = generated
                                            generated
                                        }
                                        onShareSquadCode(codeToShare)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share code",
                                        tint = SquadColors.TextPrimary
                                    )
                                }
                            }
                        },
                        supportingText = {
                            Text(
                                text = "Friends enter the same code to connect automatically offline",
                                color = SquadColors.TextMuted,
                                fontSize = 11.sp
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(squadCodeFocus)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = onScanQrClick,
                            color = SquadColors.SurfaceElevated,
                            border = BorderStroke(1.dp, SquadColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCodeScanner,
                                    contentDescription = null,
                                    tint = SquadColors.AccentSoft,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Scan QR",
                                    color = SquadColors.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (squadCode.trim().isEmpty()) {
                                    squadCode = "CREW-${Random.nextInt(10, 99)}"
                                }
                                validationError = null
                                showQrDialog = true
                            },
                            color = SquadColors.SurfaceElevated,
                            border = BorderStroke(1.dp, SquadColors.Border),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCode2,
                                    contentDescription = null,
                                    tint = SquadColors.TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Show QR",
                                    color = SquadColors.TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (validationError != null) {
                        Text(
                            text = validationError!!,
                            color = SquadColors.AlertCrimson,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 2x2 Universal Mode Grid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Activity Mode",
                    color = SquadColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 2.dp)
                )
                SquadMode.entries.chunked(2).forEach { pair ->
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

            // Collapsible Preferences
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
                                text = "Preferences",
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
                                    color = SquadColors.AccentSoft,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Slider(
                                value = maxGapMeters,
                                onValueChange = { maxGapMeters = it },
                                valueRange = 150f..1000f,
                                steps = 16,
                                colors = SliderDefaults.colors(
                                    thumbColor = SquadColors.Platinum,
                                    activeTrackColor = SquadColors.PrimaryAccent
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
                                        text = "Subtle radio squelch & roger beep",
                                        color = SquadColors.TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                Switch(
                                    checked = radioFxEnabled,
                                    onCheckedChange = { radioFxEnabled = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = SquadColors.Background,
                                        checkedTrackColor = SquadColors.PrimaryAccent
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Permissions or Hardware Warning Banner
            if (!hasAllPermissions) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SquadColors.WarningAmber.copy(alpha = 0.10f)),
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
                                text = "Bluetooth • Wi-Fi • GPS • Mic",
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
            } else if (hardwareWarning != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SquadColors.SurfaceElevated),
                    border = BorderStroke(1.dp, SquadColors.WarningAmber.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = SquadColors.WarningAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = hardwareWarning,
                            color = SquadColors.TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onOpenSettings,
                            border = BorderStroke(1.dp, SquadColors.Border),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Settings", color = SquadColors.AccentSoft, fontSize = 11.5.sp, maxLines = 1)
                        }
                    }
                }
            }

            // Primary Flagship Platinum CTA
            Button(
                onClick = {
                    focusManager.clearFocus()
                    if (!hasAllPermissions) {
                        onRequestPermissions()
                        return@Button
                    }
                    val cleanName = callsign.trim()
                    val cleanCode = squadCode.trim()
                    when {
                        cleanName.isEmpty() -> validationError = "Please enter your nickname first."
                        cleanCode.isEmpty() -> validationError = "Enter a squad code or tap shuffle to generate one."
                        else -> {
                            validationError = null
                            onJoinSquad(
                                SquadConfig(
                                    riderId = riderId,
                                    callsign = cleanName,
                                    squadCode = cleanCode,
                                    mode = selectedMode,
                                    maxGapMeters = maxGapMeters.roundToInt(),
                                    radioFxEnabled = radioFxEnabled
                                )
                            )
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SquadColors.Platinum,
                    contentColor = SquadColors.Background
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = if (hasAllPermissions) "Join Offline Squad" else "Allow Permissions",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = "Zero cellular data • Keep Bluetooth, Wi-Fi & Location ON",
                color = SquadColors.TextMuted,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }

    if (showQrDialog) {
        ShowSquadQrDialog(
            squadCode = squadCode.trim().ifEmpty { "SQUAD-01" },
            mode = selectedMode,
            onDismiss = { showQrDialog = false }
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
    val accent = if (selected) SquadColors.PrimaryAccent else SquadColors.TextMuted
    Surface(
        onClick = onClick,
        color = if (selected) SquadColors.PrimaryAccent.copy(alpha = 0.13f) else SquadColors.Surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) SquadColors.PrimaryAccent else SquadColors.Border
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 92.dp)
            .wrapContentHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = SquadIcons.forMode(mode),
                contentDescription = mode.title,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = mode.title,
                    color = SquadColors.TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = mode.subtitle,
                    color = SquadColors.TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
