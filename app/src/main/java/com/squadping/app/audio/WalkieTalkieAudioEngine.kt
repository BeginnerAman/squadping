package com.squadping.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Low-bandwidth walkie-talkie audio capture, playback, and synthesized tactical alert chimes.
 * Uses 8 kHz 16-bit mono PCM (16 KB/s) so voice packets relay smoothly across BLE/Wi-Fi Direct hops.
 * Automatically pauses AudioTrack when idle so the device audio DSP can enter low-power sleep.
 */
class WalkieTalkieAudioEngine {
    companion object {
        const val SAMPLE_RATE = 8000
        const val CHUNK_BYTES = 3200 // 200ms per mesh voice packet
        private const val TRACK_IDLE_PAUSE_MS = 1500L
    }

    private val trackLock = Any()
    private var audioTrack: AudioTrack? = null
    private var recordJob: Job? = null
    private var idlePauseJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        onVoiceChunk: (ByteArray) -> Unit
    ) {
        if (recordJob?.isActive == true) return

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf
        )

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return
        }

        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching { NoiseSuppressor.create(recorder.audioSessionId) }.getOrNull()
        }

        audioRecord = recorder
        recorder.startRecording()

        recordJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(CHUNK_BYTES)
            while (isActive) {
                var offset = 0
                while (offset < CHUNK_BYTES && isActive) {
                    val read = recorder.read(buffer, offset, CHUNK_BYTES - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset > 0) {
                    onVoiceChunk(buffer.copyOf(offset))
                }
            }
        }
    }

    fun stopRecording() {
        recordJob?.cancel()
        recordJob = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
    }

    fun playVoiceChunk(pcmBytes: ByteArray, scope: CoroutineScope? = null) {
        synchronized(trackLock) {
            val track = ensureAudioTrack() ?: return
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            track.write(pcmBytes, 0, pcmBytes.size)
        }
        scope?.let { scheduleIdlePause(it) }
    }

    fun playRogerBeep(scope: CoroutineScope? = null) {
        playSynthTone(freqHz = 1180.0, durationMs = 70, scope = scope)
    }

    fun playAlertChime(urgent: Boolean, scope: CoroutineScope? = null) {
        if (urgent) {
            playSynthTone(freqHz = 980.0, durationMs = 120, scope = scope)
            playSynthTone(freqHz = 1320.0, durationMs = 160, scope = scope)
        } else {
            playSynthTone(freqHz = 760.0, durationMs = 110, scope = scope)
        }
    }

    private fun scheduleIdlePause(scope: CoroutineScope) {
        idlePauseJob?.cancel()
        idlePauseJob = scope.launch(Dispatchers.IO) {
            delay(TRACK_IDLE_PAUSE_MS)
            synchronized(trackLock) {
                runCatching {
                    audioTrack?.let {
                        if (it.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            it.pause()
                            it.flush()
                        }
                    }
                }
            }
        }
    }

    private fun playSynthTone(freqHz: Double, durationMs: Int, scope: CoroutineScope?) {
        val sampleCount = (SAMPLE_RATE * durationMs) / 1000
        val pcm = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val angle = 2.0 * PI * i * freqHz / SAMPLE_RATE
            val envelope = if (i > sampleCount - 80) (sampleCount - i) / 80.0 else 1.0
            val sample = (sin(angle) * 12000 * envelope).toInt().toShort()
            pcm[i * 2] = (sample.toInt() and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }
        playVoiceChunk(pcm, scope)
    }

    private fun ensureAudioTrack(): AudioTrack? {
        audioTrack?.let {
            if (it.state == AudioTrack.STATE_INITIALIZED) return it
        }
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        return if (track.state == AudioTrack.STATE_INITIALIZED) {
            audioTrack = track
            track
        } else {
            track.release()
            null
        }
    }

    fun release() {
        idlePauseJob?.cancel()
        idlePauseJob = null
        stopRecording()
        synchronized(trackLock) {
            runCatching {
                audioTrack?.stop()
                audioTrack?.release()
            }
            audioTrack = null
        }
    }
}
