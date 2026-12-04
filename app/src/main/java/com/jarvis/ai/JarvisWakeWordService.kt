package com.jarvis.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast

class JarvisWakeWordService : Service() {
    companion object {
        const val ACTION_START = "com.jarvis.ai.action.WAKE_START"
        const val ACTION_STOP = "com.jarvis.ai.action.WAKE_STOP"
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 7103
        private const val PREFS = "jarvis_settings"
        private const val KEY_ENABLED = "wake_word_enabled"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var cpuWakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Hey JARVIS microphone", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Visible status while Hey JARVIS wake-word listening is enabled."
                    setShowBadge(false)
                }
            )
        }
    }

    private fun notification(message: String = "ऐकत आहे • Hey JARVIS") : Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("wake_word_opened", true)
        }
        val openPending = PendingIntent.getActivity(
            this, 7103, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, JarvisWakeWordService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this, 7104, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
                      else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("J.A.R.V.I.S • Hey JARVIS")
            .setContentText(message)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, "Stop mic", stopPending)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setPriority(Notification.PRIORITY_LOW)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, false).apply()
            stopRecognition()
            releaseCpuWakeLock()
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, true).apply()
        try {
            // Keep the CPU running while the screen is off so the foreground
            // microphone recognizer can continue during the lock screen.
            if (cpuWakeLock == null) {
                val power = getSystemService(POWER_SERVICE) as PowerManager
                cpuWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisAI:WakeWord").apply {
                    setReferenceCounted(false)
                    acquire(6L * 60L * 60L * 1000L)
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification())
            }
            beginRecognition()
        } catch (e: Exception) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, false).apply()
            stopSelf()
            Toast.makeText(this, "Hey JARVIS microphone service सुरू झाले नाही.", Toast.LENGTH_LONG).show()
        }
        return START_STICKY
    }

    private fun beginRecognition() {
        if (listening || !SpeechRecognizer.isRecognitionAvailable(this)) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) updateNotification("Voice recognition उपलब्ध नाही")
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { listening = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { listening = false }
                override fun onError(error: Int) {
                    listening = false
                    scheduleRestart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 2500L else 1200L)
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    val normalized = spoken.lowercase()
                        .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    // Accept both the short wake word and the longer phrase in
                    // English, Hindi and Marathi recognition results.
                    val wakeWords = listOf(
                        "jarvis", "जार्विस", "जर्विस", "जार्वीस",
                        "hey jarvis", "हे जार्विस", "ए जार्विस", "हॅलो जार्विस"
                    )
                    val wake = wakeWords.any { phrase ->
                        normalized == phrase || normalized.startsWith("$phrase ") ||
                            normalized.endsWith(" $phrase") || normalized.contains(" $phrase ")
                    }
                    if (wake) {
                        updateNotification("Hey JARVIS ऐकले • तुमची कमांड ऐकत आहे")
                        recognizer?.destroy()
                        recognizer = null
                        listening = false
                        val started = PhoneAccessibilityService.beginVoiceCommand()
                        if (!started) {
                            updateNotification("JARVIS Accessibility सुरू करा")
                            return
                        }
                        handler.postDelayed({
                            updateNotification("ऐकत आहे • Hey JARVIS")
                            scheduleRestart(1200L)
                        }, 15000L)
                    } else {
                        scheduleRestart(500L)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val language = getSharedPreferences(PREFS, MODE_PRIVATE).getString("voice_language", "mr-IN") ?: "mr-IN"
            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer?.startListening(speechIntent)
            listening = true
        } catch (_: Exception) {
            listening = false
            scheduleRestart(2500L)
        }
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    private fun scheduleRestart(delay: Long) {
        if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_ENABLED, false)) {
            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({ beginRecognition() }, delay)
        }
    }

    private fun stopRecognition() {
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        listening = false
    }

    private fun releaseCpuWakeLock() {
        try { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() } catch (_: Exception) {}
        cpuWakeLock = null
    }

    override fun onDestroy() {
        stopRecognition()
        releaseCpuWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
