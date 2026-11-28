package com.squadping.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.squadping.app.model.DeleteTargetKind
import com.squadping.app.service.SquadRuntime
import com.squadping.app.ui.JoinSquadScreen
import com.squadping.app.ui.SquadCockpitScreen
import com.squadping.app.ui.theme.SquadPingTheme
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var hasAllPermissions by mutableStateOf(false)
    private var preflightHardwareWarning by mutableStateOf<String?>(null)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAllPermissions = checkRequiredPermissions()
        preflightHardwareWarning = SquadRuntime.getManager(this).checkHardwareWarning()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val prefs = getSharedPreferences("squadping_prefs", Context.MODE_PRIVATE)
        val riderId = prefs.getString("rider_id", null) ?: UUID.randomUUID().toString().take(8).also {
            prefs.edit().putString("rider_id", it).apply()
        }
        val savedName = prefs.getString("callsign", "") ?: ""
        val savedCode = prefs.getString("squad_code", "") ?: ""

        hasAllPermissions = checkRequiredPermissions()
        preflightHardwareWarning = SquadRuntime.getManager(this).checkHardwareWarning()

        setContent {
            SquadPingTheme {
                val uiState by SquadRuntime.uiState(this).collectAsState()
                val manager = SquadRuntime.getManager(this)
                var keepScreenOn by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(uiState.isActive, keepScreenOn) {
                    if (uiState.isActive && keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                if (!uiState.isActive) {
                    JoinSquadScreen(
                        initialCallsign = savedName,
                        initialSquadCode = savedCode,
                        hasAllPermissions = hasAllPermissions,
                        hardwareWarning = preflightHardwareWarning,
                        onRequestPermissions = { requestMissingPermissions() },
                        onOpenSettings = { openConnectivitySettings() },
                        onShareSquadCode = { code -> shareSquadInvite(code) },
                        onJoinSquad = { config ->
                            prefs.edit()
                                .putString("callsign", config.callsign)
                                .putString("squad_code", config.squadCode)
                                .apply()
                            SquadRuntime.startSquad(this, config)
                        },
                        riderId = riderId
                    )
                } else {
                    SquadCockpitScreen(
                        uiState = uiState,
                        keepScreenOn = keepScreenOn,
                        onToggleKeepScreenOn = { keepScreenOn = !keepScreenOn },
                        onToggleRadioFx = { manager.toggleRadioFx() },
                        onToggleAllowBuzz = { manager.toggleAllowIncomingBuzz() },
                        onRescan = { SquadRuntime.rescan(this) },
                        onOpenSettings = { openConnectivitySettings() },
                        onSelectTrackedMember = { id -> manager.selectTrackedMember(id) },
                        onBuzzMember = { id -> manager.sendBuzzToMember(id) },
                        onPttPress = { manager.startVoiceTransmission(lockMode = false) },
                        onPttRelease = { manager.stopVoiceTransmission(playBeep = true) },
                        onToggleHandsFreeMic = {
                            if (uiState.isTransmittingVoice) {
                                manager.stopVoiceTransmission(playBeep = true)
                            } else {
                                manager.startVoiceTransmission(lockMode = true)
                            }
                        },
                        onShareSquadCode = { code -> shareSquadInvite(code) },
                        onSendSignal = { sig -> SquadRuntime.sendSignal(this, sig) },
                        onSendChat = { text -> SquadRuntime.sendChat(this, text) },
                        onChatTabChanged = { visible -> manager.setChatTabVisible(visible) },
                        onReplayClip = { clip -> manager.replayVoiceClip(clip) },
                        onDeleteItem = { id, kind, forEveryone ->
                            when (kind) {
                                DeleteTargetKind.CHAT -> manager.deleteChatMessage(id, forEveryone)
                                DeleteTargetKind.VOICE_CLIP -> manager.deleteVoiceClip(id, forEveryone)
                            }
                        },
                        onClearAlert = { manager.clearAlert() },
                        onLeaveSquad = { SquadRuntime.stopSquad(this) }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAllPermissions = checkRequiredPermissions()
        preflightHardwareWarning = SquadRuntime.getManager(this).checkHardwareWarning()
    }

    private fun openConnectivitySettings() {
        val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun shareSquadInvite(code: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Join my SquadPing offline channel. Turn on Bluetooth, Wi-Fi and Location, then enter code: $code"
            )
        }
        startActivity(Intent.createChooser(shareIntent, "Invite to Squad"))
    }

    private fun requiredPermissions(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list += Manifest.permission.BLUETOOTH_SCAN
            list += Manifest.permission.BLUETOOTH_ADVERTISE
            list += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list += Manifest.permission.NEARBY_WIFI_DEVICES
            list += Manifest.permission.POST_NOTIFICATIONS
        }
        return list.toTypedArray()
    }

    private fun checkRequiredPermissions(): Boolean {
        return requiredPermissions().all { perm ->
            ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestMissingPermissions() {
        val missing = requiredPermissions().filter { perm ->
            ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing)
        } else {
            hasAllPermissions = true
        }
    }
}
