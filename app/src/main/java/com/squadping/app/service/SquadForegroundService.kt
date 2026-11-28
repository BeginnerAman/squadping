package com.squadping.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.squadping.app.MainActivity
import com.squadping.app.mesh.MeshSquadManager
import com.squadping.app.model.SquadConfig
import com.squadping.app.model.SquadUiState
import com.squadping.app.model.TacticalSignalType
import kotlinx.coroutines.flow.StateFlow

object SquadRuntime {
    @Volatile
    private var manager: MeshSquadManager? = null

    fun getManager(context: Context): MeshSquadManager {
        return manager ?: synchronized(this) {
            manager ?: MeshSquadManager(context.applicationContext).also { manager = it }
        }
    }

    fun uiState(context: Context): StateFlow<SquadUiState> = getManager(context).uiState

    fun startSquad(context: Context, config: SquadConfig) {
        getManager(context).startSquad(config)
        val intent = Intent(context, SquadForegroundService::class.java).apply {
            action = SquadForegroundService.ACTION_START
            putExtra(SquadForegroundService.EXTRA_SQUAD_CODE, config.squadCode)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun stopSquad(context: Context) {
        getManager(context).stopSquad()
        context.stopService(Intent(context, SquadForegroundService::class.java))
    }

    fun sendSignal(context: Context, signalType: TacticalSignalType) {
        getManager(context).sendTacticalSignal(signalType)
    }

    fun sendChat(context: Context, text: String) {
        getManager(context).sendChatMessage(text)
    }

    fun rescan(context: Context) {
        getManager(context).rescanNow()
    }
}

class SquadForegroundService : Service() {
    companion object {
        const val CHANNEL_ID = "squadping_mesh_channel"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.squadping.app.ACTION_START_MESH"
        const val EXTRA_SQUAD_CODE = "squad_code"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val squadCode = intent?.getStringExtra(EXTRA_SQUAD_CODE) ?: "SQUAD"
        val notification = buildNotification(squadCode)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fullTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            try {
                startForeground(NOTIFICATION_ID, notification, fullTypes)
            } catch (_: SecurityException) {
                val safeTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                runCatching { startForeground(NOTIFICATION_ID, notification, safeTypes) }
                    .onFailure { startForeground(NOTIFICATION_ID, notification) }
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Leave foreground mesh active only if squad is currently running; otherwise clean up
        if (!SquadRuntime.uiState(this).value.isActive) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SquadPing Offline Mesh",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps offline Walkie-Talkie and Squad Radar active on rides and treks"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(squadCode: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SquadPing Active • $squadCode")
            .setContentText("Offline Walkie-Talkie & Squad Radar running")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .setContentIntent(pending)
            .build()
    }
}
