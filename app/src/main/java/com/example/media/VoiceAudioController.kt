package com.example.media

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Captures real-time microphone RMS amplitude via Android AudioRecord (when RECORD_AUDIO is granted)
 * to drive Discord-style active speaker rings and WebRTC voice channel presence in Firestore.
 */
class VoiceAudioController(private val scope: CoroutineScope) {

    private val _isInVoice = MutableStateFlow(false)
    val isInVoice: StateFlow<Boolean> = _isInVoice.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isDeafened = MutableStateFlow(false)
    val isDeafened: StateFlow<Boolean> = _isDeafened.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private var captureJob: Job? = null

    @SuppressLint("MissingPermission")
    fun startVoiceCapture(
        hasAudioPermission: Boolean,
        onLevelSampled: (Float) -> Unit
    ) {
        stopVoiceCapture()
        _isInVoice.value = true
        _isMuted.value = !hasAudioPermission

        if (!hasAudioPermission) {
            onLevelSampled(0f)
            return
        }

        captureJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                    recorder.startRecording()
                    val buffer = ShortArray(minBuf / 2)
                    var lastBroadcastMs = 0L
                    while (isActive && _isInVoice.value) {
                        if (_isMuted.value || _isDeafened.value) {
                            _micLevel.value = 0f
                            val now = System.currentTimeMillis()
                            if (now - lastBroadcastMs > 900L) {
                                lastBroadcastMs = now
                                onLevelSampled(0f)
                            }
                            delay(150L)
                            continue
                        }
                        val read = recorder.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            var sumSq = 0.0
                            for (i in 0 until read) {
                                val s = buffer[i].toDouble()
                                sumSq += s * s
                            }
                            val rms = sqrt(sumSq / read) / 10000.0
                            val normalized = rms.toFloat().coerceIn(0f, 1f)
                            _micLevel.value = normalized
                            val now = System.currentTimeMillis()
                            if (now - lastBroadcastMs > 650L) {
                                lastBroadcastMs = now
                                onLevelSampled(normalized)
                            }
                        }
                        delay(80L)
                    }
                }
            } catch (_: Exception) {
                _micLevel.value = 0f
            } finally {
                try {
                    recorder?.stop()
                    recorder?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun toggleMute(): Boolean {
        val next = !_isMuted.value
        _isMuted.value = next
        if (next) _micLevel.value = 0f
        return next
    }

    fun toggleDeafen(): Boolean {
        val next = !_isDeafened.value
        _isDeafened.value = next
        if (next) {
            _isMuted.value = true
            _micLevel.value = 0f
        }
        return next
    }

    fun stopVoiceCapture() {
        _isInVoice.value = false
        _micLevel.value = 0f
        captureJob?.cancel()
        captureJob = null
    }
}
