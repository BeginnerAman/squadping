package com.squadping.app.audio

import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.view.KeyEvent

/**
 * Listens for hardware Play/Pause/Headset hook button presses on wired or Bluetooth earbuds
 * and helmet intercoms so riders can toggle Push-to-Talk without pulling out their phone.
 */
class HeadsetPttController(
    private val context: Context,
    private val onToggleTalk: () -> Unit
) {
    private var mediaSession: MediaSession? = null

    fun start() {
        if (mediaSession != null) return
        runCatching {
            val session = MediaSession(context.applicationContext, "SquadPingPTT")
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    onToggleTalk()
                }

                override fun onPause() {
                    onToggleTalk()
                }

                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                    }
                    if (event?.action == KeyEvent.ACTION_DOWN) {
                        when (event.keyCode) {
                            KeyEvent.KEYCODE_HEADSETHOOK,
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_MEDIA_PLAY,
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                onToggleTalk()
                                return true
                            }
                        }
                    }
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }
            })

            val state = PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE
                )
                .setState(PlaybackState.STATE_PAUSED, 0L, 1.0f)
                .build()
            session.setPlaybackState(state)
            session.isActive = true
            mediaSession = session
        }
    }

    fun updateTransmitting(transmitting: Boolean) {
        val session = mediaSession ?: return
        runCatching {
            val state = PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE
                )
                .setState(
                    if (transmitting) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    0L,
                    1.0f
                )
                .build()
            session.setPlaybackState(state)
        }
    }

    fun stop() {
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
    }
}
