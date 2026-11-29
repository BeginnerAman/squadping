package com.squadping.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Low-bandwidth walkie-talkie audio capture, live mic RMS meter, clip replay,
 * and synthesized precision finder & radio FX tones.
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
    private var replayJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        onMicLevel: (Float) -> Unit,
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
                    val chunk = buffer.copyOf(offset)
                    onMicLevel(computeNormalizedRms(chunk))
                    onVoiceChunk(chunk)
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

    fun playRecordedClip(
        pcmBytes: ByteArray,
        scope: CoroutineScope,
        onFinished: () -> Unit
    ) {
        replayJob?.cancel()
        replayJob = scope.launch(Dispatchers.IO) {
            try {
                var offset = 0
                while (offset < pcmBytes.size && isActive) {
                    val end = (offset + CHUNK_BYTES).coerceAtMost(pcmBytes.size)
                    playVoiceChunk(pcmBytes.copyOfRange(offset, end), scope)
                    offset = end
                }
                val durationMs = ((pcmBytes.size / 2.0) / SAMPLE_RATE * 1000.0).toLong().coerceAtLeast(300L)
                delay(durationMs.coerceAtMost(2500L))
            } finally {
                onFinished()
            }
        }
    }

    fun stopReplay() {
        replayJob?.cancel()
        replayJob = null
    }

    fun playRadioKeyDown(scope: CoroutineScope? = null) {
        val sampleCount = (SAMPLE_RATE * 45) / 1000
        val pcm = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val env = 1.0 - (i.toDouble() / sampleCount)
            val noise = Random.nextInt(-3000, 3000)
            val click = sin(2.0 * PI * i * 900.0 / SAMPLE_RATE) * 4500
            val sample = ((noise + click) * env).toInt().coerceIn(-32000, 32000).toShort()
            pcm[i * 2] = (sample.toInt() and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }
        playVoiceChunk(pcm, scope)
    }

    fun playRogerBeep(withRadioSquelch: Boolean = true, scope: CoroutineScope? = null) {
        playSynthTone(freqHz = 1120.0, durationMs = 60, amplitude = 9500, scope = scope)
        if (withRadioSquelch) {
            val sampleCount = (SAMPLE_RATE * 50) / 1000
            val pcm = ByteArray(sampleCount * 2)
            for (i in 0 until sampleCount) {
                val env = 1.0 - (i.toDouble() / sampleCount)
                val sample = (Random.nextInt(-3500, 3500) * env).toInt().toShort()
                pcm[i * 2] = (sample.toInt() and 0xFF).toByte()
                pcm[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
            }
            playVoiceChunk(pcm, scope)
        }
    }

    fun playProximityTick(scope: CoroutineScope? = null) {
        playSynthTone(freqHz = 1480.0, durationMs = 28, amplitude = 5500, scope = scope)
    }

    fun playChannelBusyTone(scope: CoroutineScope? = null) {
        playSynthTone(freqHz = 440.0, durationMs = 70, amplitude = 8000, scope = scope)
        playSynthTone(freqHz = 360.0, durationMs = 85, amplitude = 8000, scope = scope)
    }

    fun playTargetArrivedChime(scope: CoroutineScope? = null) {
        playSynthTone(freqHz = 880.0, durationMs = 90, amplitude = 9000, scope = scope)
        playSynthTone(freqHz = 1320.0, durationMs = 150, amplitude = 10500, scope = scope)
    }

    fun playAlertChime(urgent: Boolean, scope: CoroutineScope? = null) {
        if (urgent) {
            playSynthTone(freqHz = 960.0, durationMs = 105, amplitude = 10500, scope = scope)
            playSynthTone(freqHz = 1280.0, durationMs = 135, amplitude = 10500, scope = scope)
        } else {
            playSynthTone(freqHz = 740.0, durationMs = 95, amplitude = 8500, scope = scope)
        }
    }

    fun playSosSiren(scope: CoroutineScope? = null) {
        // Distinct 4-pulse high-visibility emergency tone (~1.4s)
        repeat(2) {
            playSynthTone(freqHz = 880.0, durationMs = 170, amplitude = 15500, scope = scope)
            playSynthTone(freqHz = 1240.0, durationMs = 190, amplitude = 16500, scope = scope)
        }
    }

    private fun computeNormalizedRms(pcm16: ByteArray): Float {
        if (pcm16.size < 2) return 0f
        var sumSq = 0.0
        val count = pcm16.size / 2
        for (i in 0 until count) {
            val lo = pcm16[i * 2].toInt() and 0xFF
            val hi = pcm16[i * 2 + 1].toInt() shl 8
            val sample = (hi or lo).toShort().toDouble()
            sumSq += sample * sample
        }
        val rms = sqrt(sumSq / count)
        return (rms / 9000.0).toFloat().coerceIn(0f, 1f)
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

    private fun playSynthTone(
        freqHz: Double,
        durationMs: Int,
        amplitude: Int,
        scope: CoroutineScope?
    ) {
        val sampleCount = (SAMPLE_RATE * durationMs) / 1000
        val pcm = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val angle = 2.0 * PI * i * freqHz / SAMPLE_RATE
            val envelope = if (i > sampleCount - 60) (sampleCount - i) / 60.0 else 1.0
            val sample = (sin(angle) * amplitude * envelope).toInt().toShort()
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
        replayJob?.cancel()
        replayJob = null
        stopRecording()
        synchronized(trackLock) {
            runCatching {
                audioTrack?.stop()
                audioTrack?.release()
            }
            audioTrack = null
        }
    }

    @Suppress("DEPRECATION")
    fun configureBluetoothScoMic(context: Context, enable: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enable) {
                    val scoDevice = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    }
                    if (scoDevice != null) {
                        am.mode = AudioManager.MODE_IN_COMMUNICATION
                        am.setCommunicationDevice(scoDevice)
                    }
                } else {
                    am.clearCommunicationDevice()
                    am.mode = AudioManager.MODE_NORMAL
                }
            } else {
                if (enable) {
                    am.mode = AudioManager.MODE_IN_COMMUNICATION
                    am.startBluetoothSco()
                    am.isBluetoothScoOn = true
                } else {
                    am.isBluetoothScoOn = false
                    am.stopBluetoothSco()
                    am.mode = AudioManager.MODE_NORMAL
                }
            }
        }
    }
}
