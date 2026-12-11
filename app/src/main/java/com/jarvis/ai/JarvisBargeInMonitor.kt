package com.jarvis.ai

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Short-lived barge-in detector used only while JARVIS is speaking.
 *
 * It requires hardware/platform AEC so the assistant's own loudspeaker output is
 * less likely to trigger the detector. If AEC is unavailable or cannot be
 * enabled, it fails closed rather than treating every loudspeaker echo as speech.
 */
internal class JarvisBargeInMonitor(
    context: Context,
    private val onVoiceDetected: () -> Unit
) {
    private val appContext = context.applicationContext
    private val running = AtomicBoolean(false)
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var aec: AcousticEchoCanceler? = null
    private val main = Handler(Looper.getMainLooper())

    fun start(): Boolean {
        if (!AcousticEchoCanceler.isAvailable() || !running.compareAndSet(false, true)) return false
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            running.set(false)
            return false
        }
        val audio = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, FRAME_SAMPLES * 4)
            )
        } catch (_: Exception) {
            running.set(false)
            return false
        }
        if (audio.state != AudioRecord.STATE_INITIALIZED) {
            audio.release()
            running.set(false)
            return false
        }
        val echo = try { AcousticEchoCanceler.create(audio.audioSessionId) } catch (_: Exception) { null }
        if (echo == null) {
            audio.release()
            running.set(false)
            return false
        }
        try {
            echo.enabled = true
            if (!echo.enabled) {
                echo.release()
                audio.release()
                running.set(false)
                return false
            }
            recorder = audio
            aec = echo
            audio.startRecording()
            if (audio.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                stop()
                return false
            }
            Thread({ monitorLoop(audio) }, "jarvis-barge-in").apply { isDaemon = true; start() }
            return true
        } catch (_: Exception) {
            stop()
            return false
        }
    }

    private fun monitorLoop(audio: AudioRecord) {
        val frame = ShortArray(FRAME_SAMPLES)
        var noiseFloor = 0.003
        var calibrationFrames = 0
        var speechFrames = 0
        try {
            while (running.get()) {
                val count = audio.read(frame, 0, frame.size)
                if (count <= 0) break
                var energy = 0.0
                var crossings = 0
                var previous = frame[0].toInt()
                for (index in 0 until count) {
                    val sample = frame[index].toInt()
                    val normalized = sample / 32768.0
                    energy += normalized * normalized
                    if ((sample >= 0 && previous < 0) || (sample < 0 && previous >= 0)) crossings++
                    previous = sample
                }
                val rms = sqrt(energy / count.coerceAtLeast(1))
                val crossingRate = crossings.toDouble() / count.coerceAtLeast(1)
                if (calibrationFrames < CALIBRATION_FRAMES) {
                    noiseFloor = maxOf(noiseFloor * 0.8, rms)
                    calibrationFrames++
                    continue
                }
                // Require both sustained energy and speech-like zero crossings.
                // AEC reduces playback echo; conservative thresholds reduce false stops.
                val threshold = maxOf(MIN_SPEECH_RMS, noiseFloor * NOISE_MULTIPLIER)
                val speechLike = rms >= threshold && crossingRate in MIN_CROSSING_RATE..MAX_CROSSING_RATE
                speechFrames = if (speechLike) speechFrames + 1 else 0
                if (speechFrames >= REQUIRED_SPEECH_FRAMES && running.compareAndSet(true, false)) {
                    releaseAudio()
                    main.post { onVoiceDetected() }
                    return
                }
            }
        } catch (_: Exception) {
            // Monitoring is best-effort; normal playback completion will resume listening.
        } finally {
            if (running.get()) stop()
        }
    }

    fun stop() {
        running.set(false)
        releaseAudio()
    }

    private fun releaseAudio() {
        val audio = recorder
        recorder = null
        val echo = aec
        aec = null
        try { if (audio?.recordingState == AudioRecord.RECORDSTATE_RECORDING) audio.stop() } catch (_: Exception) {}
        try { echo?.enabled = false } catch (_: Exception) {}
        try { echo?.release() } catch (_: Exception) {}
        try { audio?.release() } catch (_: Exception) {}
    }

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = 320 // 20 ms
        private const val CALIBRATION_FRAMES = 20
        private const val REQUIRED_SPEECH_FRAMES = 5 // 100 ms sustained speech
        private const val MIN_SPEECH_RMS = 0.012
        private const val NOISE_MULTIPLIER = 3.5
        private const val MIN_CROSSING_RATE = 0.015
        private const val MAX_CROSSING_RATE = 0.45
    }
}
