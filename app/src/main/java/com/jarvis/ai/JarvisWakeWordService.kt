package com.jarvis.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.telephony.TelephonyManager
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
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class JarvisWakeWordService : Service() {
    companion object {
        const val ACTION_START = "com.jarvis.ai.action.WAKE_START"
        const val ACTION_STOP = "com.jarvis.ai.action.WAKE_STOP"
        const val ACTION_CONVERSATION_START = "com.jarvis.ai.action.CONVERSATION_START"
        const val ACTION_MANUAL_CONVERSATION_START = "com.jarvis.ai.action.MANUAL_CONVERSATION_START"
        const val ACTION_RESTART = "com.jarvis.ai.action.RESTART"
        const val ACTION_PAUSE_FOR_IDENTITY = "com.jarvis.ai.action.PAUSE_FOR_IDENTITY"
        const val ACTION_RESUME_AFTER_IDENTITY = "com.jarvis.ai.action.RESUME_AFTER_IDENTITY"
        const val ACTION_VOICE_STATE = "com.jarvis.ai.action.VOICE_STATE"
        const val EXTRA_VOICE_STATE = "voice_state"
        const val EXTRA_PARTIAL_TEXT = "partial_text"
        const val EXTRA_VOICE_ERROR = "voice_error"
        const val STATE_LISTENING = "listening"
        const val STATE_PROCESSING = "processing"
        const val STATE_ANSWERED = "answered"
        const val STATE_STOPPED = "stopped"
        const val STATE_RETRYING = "retrying"
        private const val CHANNEL_ID = "jarvis_wake_word"
        private const val NOTIFICATION_ID = 7103
        private const val PREFS = "jarvis_settings"
        private const val KEY_ENABLED = "wake_word_enabled"
        private const val KEY_CONVERSATION = "conversation_mode_enabled"
        private const val KEY_MANUAL_CONVERSATION = "manual_conversation_authorized"
        @Volatile private var runningInstance: JarvisWakeWordService? = null

        fun isRunning(): Boolean = runningInstance != null

        /** Called by either speech backend when audible playback begins/ends. */
        fun notifySpeechPlaybackStarted() {
            runningInstance?.let { service -> service.handler.post { service.startBargeInMonitor() } }
        }

        fun notifySpeechPlaybackStopped() {
            runningInstance?.let { service -> service.handler.post { service.stopBargeInMonitor() } }
        }

        // Called after a command finishes in hands-free conversation mode.
        fun resumeConversationAfterCommand() {
            runningInstance?.let { service ->
                service.handler.post {
                    if (service.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CONVERSATION, false) &&
                        !service.callInProgress) {
                        service.commandInProgress = false
                        service.updateNotification("संभाषण सुरू • बोला")
                        // Resume hands-free capture sooner after JARVIS finishes speaking.
                        // Keep a short guard interval so Android can release audio focus.
                        service.scheduleRestart(1000L)
                    }
                }
            }
        }

        // Called after the spoken command and any agent actions have completed.
        fun resumeAfterCommand() {
            runningInstance?.let { service ->
                service.handler.post {
                    if (!service.callInProgress &&
                        service.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)
                    ) {
                        service.commandInProgress = false
                        service.updateNotification("ऐकत आहे • Hey JARVIS")
                        // Reduce the dead-air gap before the next Hey JARVIS command.
                        service.scheduleRestart(900L)
                    }
                }
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    // Keep wake-lock renewal independent from speech restart callbacks.
    private val wakeLockHandler = Handler(Looper.getMainLooper())
    private val wakeLockRenewal = object : Runnable {
        override fun run() {
            if (runningInstance !== this@JarvisWakeWordService) return
            renewCpuWakeLock()
            wakeLockHandler.postDelayed(this, 5L * 60L * 60L * 1000L)
        }
    }
    private var recognizer: SpeechRecognizer? = null
    @Volatile private var bargeInMonitor: JarvisBargeInMonitor? = null
    @Volatile private var fallbackTts: TextToSpeech? = null
    @Volatile private var fallbackTtsReady = false
    private var listening = false
    private var consecutiveStartFailures = 0
    private var segmentedResultSeen = false
    private var commandInProgress = false
    // A manually initiated, owner-verified conversation stays authenticated briefly.
    // This avoids recording a second, silent 3-second sample after every question.
    @Volatile private var ownerSessionVerifiedUntilMs = 0L
    @Volatile private var manualConversationAuthorized = false
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var phoneReceiverRegistered = false
    private var callInProgress = false
    private var announcedRinging = false
    private var ringingStartedAtMs = 0L
    private var pendingGenericCallNotice: Runnable? = null

    private val phoneStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    if (!announcedRinging) {
                        // Pause recognition as soon as the phone starts ringing so
                        // the incoming-call announcement is never fed back to the mic.
                        callInProgress = true
                        announcedRinging = true
                        ringingStartedAtMs = System.currentTimeMillis()
                        pendingGenericCallNotice?.let { handler.removeCallbacks(it) }
                        stopRecognition()
                        PhoneAccessibilityService.pauseVoiceForPhoneCall()
                        updateNotification("फोन येत आहे • JARVIS ऐकणे थांबवले")
                        // Give the notification listener a brief chance to obtain the
                        // caller name. If it does, its named announcement replaces this
                        // generic fallback, avoiding two back-to-back call alerts.
                        val ringStartedAt = ringingStartedAtMs
                        pendingGenericCallNotice = Runnable {
                            if (!callInProgress || !announcedRinging || ringingStartedAtMs != ringStartedAt) return@Runnable
                            val namedAt = getSharedPreferences(PREFS, MODE_PRIVATE)
                                .getLong("last_named_call_announcement_at", 0L)
                            if (namedAt < ringStartedAt) {
                                speakCloudNotice(callAnnouncement(), "jarvis-incoming-call")
                            }
                            pendingGenericCallNotice = null
                        }
                        handler.postDelayed(pendingGenericCallNotice!!, 1100L)
                    }
                }
                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    callInProgress = true
                    announcedRinging = false
                    pendingGenericCallNotice?.let { handler.removeCallbacks(it) }
                    pendingGenericCallNotice = null
                    stopRecognition()
                    PhoneAccessibilityService.pauseVoiceForPhoneCall()
                    updateNotification("फोन कॉल सुरू • JARVIS ऐकणे थांबवले")
                }
                TelephonyManager.EXTRA_STATE_IDLE -> {
                    announcedRinging = false
                    pendingGenericCallNotice?.let { handler.removeCallbacks(it) }
                    pendingGenericCallNotice = null
                    if (callInProgress) {
                        callInProgress = false
                        PhoneAccessibilityService.resumeVoiceAfterPhoneCall()
                        updateNotification("कॉल संपला • Hey JARVIS पुन्हा सुरू")
                        scheduleRestart(1200L)
                    }
                }
            }
        }
    }

    private fun callAnnouncement(): String {
        val lang = getSharedPreferences(PREFS, MODE_PRIVATE).getString("voice_language", "mr-IN")
        return when (lang) {
            "hi-IN" -> "Sir, आपको फोन आया है।"
            "en-IN" -> "Sir, you have an incoming call."
            else -> "Sir, तुम्हाला फोन आला आहे."
        }
    }

    private fun startBargeInMonitor() {
        if (!isConversationMode() || !commandInProgress || callInProgress || bargeInMonitor != null) return
        val monitor = JarvisBargeInMonitor(this) { onBargeInDetected() }
        if (monitor.start()) bargeInMonitor = monitor
    }

    private fun stopBargeInMonitor() {
        bargeInMonitor?.stop()
        bargeInMonitor = null
    }

    private fun onBargeInDetected() {
        if (!isConversationMode() || callInProgress || isPhoneCallActiveNow()) return
        stopBargeInMonitor()
        JarvisVoiceBrain.stopSpeaking()
        try { fallbackTts?.stop() } catch (_: Exception) {}
        commandInProgress = false
        updateNotification("तुमचे बोलणे ऐकत आहे")
        handler.postDelayed({
            if (isConversationMode() && !callInProgress && !isPhoneCallActiveNow() && !listening) {
                beginRecognition()
            }
        }, 180L)
    }

    private fun speakCloudNotice(message: String, utteranceId: String, onFinished: (() -> Unit)? = null) {
        val lang = getSharedPreferences(PREFS, MODE_PRIVATE).getString("voice_language", "mr-IN") ?: "mr-IN"
        val spoken = JarvisNaturalSpeech.prepare(message, lang)
        if (spoken.isBlank()) {
            onFinished?.invoke()
            return
        }
        GeminiCloudVoice.speak(
            this, spoken, lang,
            onComplete = {
                notifySpeechPlaybackStopped()
                onFinished?.invoke()
            },
            onSynthesisStarted = { notifySpeechPlaybackStarted() },
            onPlaybackStarted = { notifySpeechPlaybackStarted() },
            onUnavailable = {
                notifySpeechPlaybackStopped()
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString("last_voice_error", "Natural Gemini voice unavailable; using Android voice fallback").apply()
                speakLocalNotice(spoken, lang, onFinished)
            }
        )
    }

    /** Keep essential wake/owner prompts audible when cloud TTS is offline. */
    private fun speakLocalNotice(message: String, language: String, onFinished: (() -> Unit)?) {
        val completed = AtomicBoolean(false)
        fun finish() { if (completed.compareAndSet(false, true)) handler.post { onFinished?.invoke() } }
        fun speakNow() {
            val engine = fallbackTts
            if (engine == null || !fallbackTtsReady) { finish(); return }
            val locale = when (language) { "hi-IN" -> Locale("hi", "IN"); "en-IN" -> Locale("en", "IN"); else -> Locale("mr", "IN") }
            val languageStatus = try { engine.setLanguage(locale) } catch (_: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
            if (languageStatus == TextToSpeech.LANG_MISSING_DATA || languageStatus == TextToSpeech.LANG_NOT_SUPPORTED) { finish(); return }
            val utteranceId = "jarvis_notice_${System.nanoTime()}"
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { if (id == utteranceId) finish() }
                override fun onError(id: String?) { if (id == utteranceId) finish() }
            })
            val result = try { engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, utteranceId) } catch (_: Exception) { TextToSpeech.ERROR }
            if (result == TextToSpeech.ERROR) finish()
        }
        if (fallbackTtsReady) speakNow()
        else if (fallbackTts == null) {
            fallbackTts = TextToSpeech(applicationContext) { status ->
                fallbackTtsReady = status == TextToSpeech.SUCCESS
                if (fallbackTtsReady) speakNow() else finish()
            }
        } else { handler.postDelayed({ if (!fallbackTtsReady) finish() else speakNow() }, 2500L) }
    }

    private fun registerPhoneStateReceiver() {
        if (phoneReceiverRegistered) return
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        try {
            val filter = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(phoneStateReceiver, filter, Context.RECEIVER_EXPORTED)
            else {
                @Suppress("DEPRECATION")
                registerReceiver(phoneStateReceiver, filter)
            }
            phoneReceiverRegistered = true
        } catch (_: Exception) {
            phoneReceiverRegistered = false
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Keep the cloud speech backend warm even when hands-free wake mode starts without opening the dashboard.
        GeminiCloudVoice.warmUp(applicationContext)
        // Prepare the local Marathi voice before the first wake phrase; the wake acknowledgement must not wait for Gemini or Render.
        if (fallbackTts == null) {
            fallbackTts = TextToSpeech(applicationContext) { status ->
                fallbackTtsReady = status == TextToSpeech.SUCCESS
            }
        }
        runningInstance = this
        registerPhoneStateReceiver()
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
        if (intent?.action == ACTION_PAUSE_FOR_IDENTITY) {
            commandInProgress = true
            stopRecognition()
            updateNotification("Voice profile • microphone temporarily paused")
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RESUME_AFTER_IDENTITY) {
            commandInProgress = false
            if (!callInProgress && !isPhoneCallActiveNow()) {
                updateNotification("ऐकत आहे • Hey JARVIS")
                beginRecognition()
            }
            return START_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean(KEY_ENABLED, false)
                .putBoolean(KEY_CONVERSATION, false)
                .putBoolean(KEY_MANUAL_CONVERSATION, false)
                .apply()
            stopRecognition()
            releaseCpuWakeLock()
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stopVoiceModeWithMessage("Phone State permission आवश्यक आहे • कॉलदरम्यान JARVIS microphone सुरक्षितपणे थांबवण्यासाठी App Settings मध्ये परवानगी द्या")
            return START_NOT_STICKY
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stopVoiceModeWithMessage("Microphone परवानगी नाही • App Settings मध्ये Microphone Allow करा आणि पुन्हा सुरू करा")
            return START_NOT_STICKY
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            stopVoiceModeWithMessage("या फोनवर Speech Recognition सेवा उपलब्ध नाही • Google Speech Services तपासा किंवा दुसरा Speech Provider निवडा")
            return START_NOT_STICKY
        }
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val conversationMode = when (intent?.action) {
            ACTION_MANUAL_CONVERSATION_START, ACTION_CONVERSATION_START -> true
            ACTION_START -> false
            // START_STICKY may restart this service with a null intent.
            // Restore the user's saved mode instead of silently switching modes.
            null -> prefs.getBoolean(KEY_CONVERSATION, false)
            else -> prefs.getBoolean(KEY_CONVERSATION, false)
        }
        if (intent?.action == null &&
            !prefs.getBoolean(KEY_ENABLED, false) &&
            !prefs.getBoolean(KEY_CONVERSATION, false)) {
            stopSelf()
            return START_NOT_STICKY
        }
        manualConversationAuthorized = when (intent?.action) {
            ACTION_MANUAL_CONVERSATION_START -> true
            ACTION_CONVERSATION_START, ACTION_START -> false
            null, ACTION_RESTART -> prefs.getBoolean(KEY_MANUAL_CONVERSATION, false)
            else -> prefs.getBoolean(KEY_MANUAL_CONVERSATION, false)
        }
        prefs.edit()
            .putBoolean(KEY_CONVERSATION, conversationMode)
            .putBoolean(KEY_ENABLED, !conversationMode)
            .putBoolean(KEY_MANUAL_CONVERSATION, manualConversationAuthorized)
            .apply()
        registerPhoneStateReceiver()
        // A sticky service can be recreated while a call is already active;
        // in that case Android will not replay the earlier OFFHOOK broadcast.
        callInProgress = if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try {
                (getSystemService(TELEPHONY_SERVICE) as TelephonyManager).callState.let { state ->
                    state == TelephonyManager.CALL_STATE_OFFHOOK ||
                        state == TelephonyManager.CALL_STATE_RINGING
                }
            } catch (_: Exception) {
                // If Android cannot report call state, fail safe and wait for
                // the next phone-state broadcast rather than opening the mic.
                true
            }
        } else false
        if (callInProgress) {
            // The service may be recreated mid-call, without a new phone-state
            // broadcast. Keep Accessibility command capture paused as well.
            PhoneAccessibilityService.pauseVoiceForPhoneCall()
        }
        if (intent?.action == ACTION_RESTART) {
            // Speech language changed: discard the previous recognizer session.
            stopRecognition()
        }
        try {
            // Keep the CPU running while the screen is off while voice mode is enabled.
            // microphone recognizer can continue during the lock screen.
            // A timed wake lock can expire while this service remains alive.
            // Re-acquire it whenever a start/restart arrives after that timeout.
            acquireCpuWakeLock()
            wakeLockHandler.removeCallbacks(wakeLockRenewal)
            wakeLockHandler.postDelayed(wakeLockRenewal, 5L * 60L * 60L * 1000L)
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(NOTIFICATION_ID, notification())
            }
            if (callInProgress) {
                updateNotification("फोन कॉल सुरू • JARVIS ऐकणे थांबवले")
            } else if (conversationMode && manualConversationAuthorized) {
                beginManualConversationOwnerVerification()
            } else {
                beginRecognition()
                updateNotification(if (conversationMode) "संभाषण सुरू • बोला" else "ऐकत आहे • Hey JARVIS")
            }
        } catch (e: Exception) {
            // Surface foreground-service/provider startup failures in the dashboard
            // and release any wake lock or recognizer state consistently.
            stopVoiceModeWithMessage(
                "Hey JARVIS microphone service सुरू झाले नाही • App पुन्हा उघडा, Microphone परवानगी आणि फोनच्या Battery settings तपासा"
            )
            Toast.makeText(this, "Hey JARVIS microphone service सुरू झाले नाही.", Toast.LENGTH_LONG).show()
        }
        return START_STICKY
    }

    private fun isPhoneCallActiveNow(): Boolean {
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        return try {
            val state = (getSystemService(TELEPHONY_SERVICE) as TelephonyManager).callState
            state != TelephonyManager.CALL_STATE_IDLE
        } catch (_: Exception) {
            // Fail safe: if phone state cannot be read, don't reopen the microphone.
            true
        }
    }

    private fun beginRecognition() {
        // Permission can be revoked while the foreground service is already alive.
        // Do not interpret missing phone-state access as an idle phone: fail closed
        // before opening the always-on microphone.
        if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stopVoiceModeWithMessage(
                "Phone State permission काढून घेतली आहे • कॉलदरम्यान Microphone सुरक्षित ठेवण्यासाठी App Settings मध्ये परवानगी द्या"
            )
            return
        }
        if (isPhoneCallActiveNow()) {
            callInProgress = true
            return
        }
        if (listening || callInProgress) return
        val microphoneGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val recognitionAvailable = SpeechRecognizer.isRecognitionAvailable(this)
        if (!microphoneGranted || !recognitionAvailable) {
            val reason = if (!microphoneGranted) {
                "Microphone परवानगी बंद आहे • App Settings मध्ये Microphone Allow करा"
            } else {
                "Speech Recognition सेवा उपलब्ध नाही • Google Speech Services तपासा किंवा दुसरा Provider निवडा"
            }
            stopVoiceModeWithMessage(reason)
            return
        }
        try {
            // Reuse the recognizer across idle wake-word turns. Recreating it on
            // every short pause needlessly tears down the Android audio session.
            if (recognizer == null) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            }
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    // Provider readiness alone is not a successful recognition.
                    // Keep the retry budget until a real speech result arrives.
                    listening = true
                    broadcastVoiceState(STATE_LISTENING)
                }
                override fun onBeginningOfSpeech() {
                    // Barge-in: if capture is active and the owner starts speaking,
                    // stop any local/cloud speech immediately instead of talking over them.
                    // Stop every speech path, including JarvisVoiceBrain's shared
                    // Android TTS fallback, when the recognizer detects a new utterance.
                    JarvisVoiceBrain.stopSpeaking()
                    GeminiCloudVoice.stop()
                    try { fallbackTts?.stop() } catch (_: Exception) {}
                    broadcastVoiceState(STATE_LISTENING)
                }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    // On API 33+ a segmented session remains active between speech segments.
                    // Do not mark it stopped until onEndOfSegmentedSession/onError arrives.
                    if (Build.VERSION.SDK_INT < 33) listening = false
                }
                override fun onError(error: Int) {
                    listening = false
                    if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        // Permission may be revoked while the microphone service is active.
                        // Stop cleanly and tell the dashboard exactly what the user must fix.
                        stopVoiceModeWithMessage(
                            "Microphone परवानगी काढून घेतली आहे • App Settings मध्ये Microphone Allow करा आणि पुन्हा Hands-free सुरू करा"
                        )
                        return
                    }
                    val voiceModeActive = getSharedPreferences(PREFS, MODE_PRIVATE).let { prefs ->
                        prefs.getBoolean(KEY_ENABLED, false) || prefs.getBoolean(KEY_CONVERSATION, false)
                    }
                    if (!voiceModeActive) {
                        broadcastVoiceState(STATE_STOPPED)
                        return
                    }

                    // Setup errors cannot be fixed by repeatedly reopening the microphone.
                    val setupMessage = when (error) {
                        9 -> "Microphone परवानगी बंद आहे • Settings मध्ये परवानगी द्या"
                        12 -> "ही भाषा Speech सेवा समर्थित करत नाही • भाषा बदला"
                        13 -> "या भाषेचे Voice Pack उपलब्ध नाही • डाउनलोड करा किंवा भाषा बदला"
                        else -> null
                    }
                    if (setupMessage != null) {
                        stopVoiceModeWithMessage(setupMessage)
                        return
                    }

                    // Successful onReadyForSpeech resets this counter. Repeated provider
                    // failures back off and stop after five attempts instead of looping.
                    consecutiveStartFailures++
                    if (consecutiveStartFailures > 5) {
                        stopVoiceModeWithMessage(
                            "Voice सेवा वारंवार अयशस्वी • Internet आणि Speech Services तपासा; पुन्हा प्रयत्न करा"
                        )
                        return
                    }
                    val baseDelay = when (error) {
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 2500L
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER -> 8000L
                        else -> if (Build.VERSION.SDK_INT >= 31 &&
                            (error == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS ||
                             error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED)) 15000L else 1200L
                    }
                    val retryDelay = (baseDelay * (1L shl (consecutiveStartFailures - 1).coerceAtMost(3))).coerceAtMost(30000L)
                    updateNotification("Voice सेवा पुन्हा जोडत आहे • ${consecutiveStartFailures}/5")
                    broadcastVoiceState(STATE_RETRYING)
                    scheduleRestart(retryDelay)
                }
                override fun onResults(results: Bundle?) {
                    // A completed recognition proves the provider is working; reset
                    // the consecutive-failure budget only after this useful callback.
                    consecutiveStartFailures = 0
                    // Older providers return one final phrase; API 33+ may also return
                    // segmented phrases during a long-lived session.
                    if (Build.VERSION.SDK_INT < 33 || !segmentedResultSeen) {
                        listening = false
                        val finalText = bestSpeechHypothesis(results)
                        broadcastVoiceState(STATE_PROCESSING, finalText)
                        if (isConversationMode()) handleConversationResult(results)
                        else handleWakeWordResult(results)
                        // If Android returns an empty result or no wake phrase, restart listening in either mode.
                        // A valid conversation command sets commandInProgress and resumes after execution.
                        if (!commandInProgress) scheduleRestart(700L)
                    } else {
                        listening = true
                    }
                }
                override fun onSegmentResults(segmentResults: Bundle) {
                    consecutiveStartFailures = 0
                    segmentedResultSeen = true
                    val finalText = bestSpeechHypothesis(segmentResults)
                    broadcastVoiceState(STATE_PROCESSING, finalText)
                    if (isConversationMode()) handleConversationResult(segmentResults)
                    else handleWakeWordResult(segmentResults)
                }
                override fun onEndOfSegmentedSession() {
                    listening = false
                    val voiceModeActive = getSharedPreferences(PREFS, MODE_PRIVATE).let { prefs ->
                        prefs.getBoolean(KEY_ENABLED, false) || prefs.getBoolean(KEY_CONVERSATION, false)
                    }
                    if (voiceModeActive && !commandInProgress) {
                        updateNotification("Voice session पुन्हा सुरू करत आहे...")
                        broadcastVoiceState(STATE_RETRYING)
                        scheduleRestart(700L)
                    } else if (!voiceModeActive) {
                        broadcastVoiceState(STATE_STOPPED)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = bestSpeechHypothesis(partialResults)
                    if (partial.isNotBlank()) broadcastVoiceState(STATE_LISTENING, partial)
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val language = getSharedPreferences(PREFS, MODE_PRIVATE).getString("voice_language", "mr-IN") ?: "mr-IN"
            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                if (Build.VERSION.SDK_INT >= 33) {
                    // Bias supported providers toward the user's common Marathi phone,
                    // planning and daily-assistant vocabulary. This is a hint, not a
                    // replacement for the speech provider or a guarantee of accuracy.
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, arrayListOf(
                        "हे जार्विस", "ए जार्विस", "हॅलो जार्विस", "जार्विस",
                        "कॉल लाव", "फोन लाव", "कॉल कर", "कॉल कट कर", "कॉल उचल",
                        "मेसेज वाच", "एसएमएस वाच", "मेसेज पाठव", "व्हॉट्सॲप उघड",
                        "व्हॉट्सॲपवर मेसेज पाठव", "नंबर सेव्ह कर", "कॉन्टॅक्ट शोध",
                        "फोन लॉक कर", "यूट्यूब उघड", "अॅप उघड", "सेटिंग्ज उघड",
                        "बॅटरी किती आहे", "बॅटरी किती टक्के आहे", "नेटवर्क तपास",
                        "आजची कामे दाखव", "आजची कामे", "काम पूर्ण झाले", "काम रद्द कर",
                        "कामाची वेळ बदल", "कामाचे प्राधान्य बदल", "मला आठवण करून दे",
                        "उद्या आठवण करून दे", "कामाचे तास मोज", "ओव्हरटाईम मोज",
                        "माझा फोटो बघ", "मी कसा दिसतो", "मी कशी दिसते", "कॅमेरा उघड",
                        "आयुर्वेद", "पंचकर्म", "फिटनेस", "व्यायाम", "पाणी पिणे",
                        "मराठीत उत्तर दे", "पुन्हा सांग", "थांब", "सुरू ठेव",
                        "Hey Jarvis", "call someone", "make a call", "end the call",
                        "read my messages", "send a message", "open WhatsApp",
                        "save this number", "show today's tasks", "complete the task",
                        "remind me", "change task time", "check my battery",
                        "open camera", "check my appearance", "open YouTube",
                        "open settings", "speak in Marathi"
                    ))
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    // Ask Android's speech provider for a long-lived segmented session.
                    // Providers that do not implement this extra may ignore it; the
                    // end/error callbacks below retain the normal restart fallback.
                    putExtra(
                        RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                        RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS
                    )
                    // Keep a single recognizer session alive across normal pauses.
                    // The previous 1200 ms complete-silence limit ended the session
                    // after each pause, forcing Android to reopen the microphone.
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 60000)
                }
            }
            segmentedResultSeen = false
            recognizer?.startListening(speechIntent)
            listening = true
        } catch (_: Exception) {
            listening = false
            try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
            recognizer = null
            consecutiveStartFailures++
            if (consecutiveStartFailures <= 3) {
                scheduleRestart(2500L)
            } else {
                // Repeated startup failures should stop with a visible, actionable
                // reason instead of leaving a silent stopped voice session.
                stopVoiceModeWithMessage(
                    "Voice Recognition सुरू होत नाही • Google Speech Services तपासा, Microphone परवानगी द्या आणि पुन्हा प्रयत्न करा"
                )
            }
        }
    }

    private fun stopVoiceModeWithMessage(message: String) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_CONVERSATION, false)
            .apply()
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        listening = false
        commandInProgress = false
        releaseCpuWakeLock()
        updateNotification(message)
        broadcastVoiceState(STATE_STOPPED, errorMessage = message)
        stopForeground(false)
        stopSelf()
    }

    private fun hasLowSpeechConfidence(results: Bundle?): Boolean {
        val phrases = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES) ?: return false
        if (phrases.isEmpty() || scores.size != phrases.size) return false
        val validScores = scores.filter { it.isFinite() && it >= 0f }
        // Providers often return -1 when confidence is unavailable; do not reject those results.
        return validScores.maxOrNull()?.let { it < 0.25f } ?: false
    }

    private fun bestSpeechHypothesis(results: Bundle?): String {
        val phrases = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        if (phrases.isEmpty()) return ""
        val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
        val bestIndex = if (scores != null && scores.size == phrases.size) {
            scores.indices.filter { scores[it].isFinite() && scores[it] >= 0f }.maxByOrNull { scores[it] }
        } else null
        return phrases.getOrNull(bestIndex ?: 0).orEmpty().trim()
    }

    private fun isConversationMode(): Boolean =
        getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_CONVERSATION, false)

    private fun handleConversationResult(results: Bundle?) {
        val spoken = bestSpeechHypothesis(results)
        if (spoken.isBlank() || commandInProgress) return
        if (hasLowSpeechConfidence(results)) {
            commandInProgress = true
            try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
            recognizer = null
            listening = false
            broadcastVoiceState(STATE_PROCESSING)
            speakCloudNotice("माफ करा, नीट ऐकू आलं नाही. कृपया पुन्हा सांगा.", "jarvis-low-confidence") {
                commandInProgress = false
                scheduleRestart(500L)
            }
            return
        }
        commandInProgress = true
        // Release the always-on recognizer before the accessibility agent starts
        // its own speech capture or speaks a reply; Android providers may otherwise
        // keep the microphone session alive and contend with the command recognizer.
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        listening = false
        broadcastVoiceState(STATE_PROCESSING, spoken)
        // Verify the speaker on every spoken turn. The enrolled owner is greeted
        // as Boss before the request is handled; unknown speakers retain ordinary chat.
        updateNotification("आवाजाची ओळख तपासत आहे")
        verifyConversationOwnerAndStart(spoken)
    }

    /**
     * Conversation mode receives arbitrary speech segments, so it must not
     * bypass the same owner-speaker gate used by the explicit wake-word flow.
     * Verification records a fresh short sample after the recognizer is released.
     */
    private fun verifyConversationOwnerAndStart(spoken: String) {
        if (!JarvisSpeakerIdentity.hasProfile(this)) {
            // A missing owner profile must always revoke any stale verification window.
            ownerSessionVerifiedUntilMs = 0L
            if (!PhoneAccessibilityService.isAgentCommand(spoken)) {
                // No owner profile: allow ordinary conversation, but never grant
                // an owner session or route this speech to phone automation.
                JarvisVoiceBrain.answer(this@JarvisWakeWordService, spoken) {
                    handler.post {
                        commandInProgress = false
                        if (isConversationMode() && !callInProgress && !isPhoneCallActiveNow()) {
                            updateNotification("सामान्य संभाषण • फोन नियंत्रण बंद")
                            scheduleRestart(900L)
                        }
                    }
                }
            } else {
                val notice = "मालकाचा आवाज नोंदवलेला नाही. सुरक्षिततेसाठी फोनवरील कमांड बंद आहे."
                broadcastVoiceState(STATE_ANSWERED, notice)
                speakCloudNotice(notice, "jarvis-conversation-no-owner-profile") {
                    commandInProgress = false
                    scheduleRestart(900L)
                }
            }
            return
        }

        // Reuse the verified owner session for ordinary conversation turns.
        // Phone/app automation remains step-up protected: privileged commands always
        // require a fresh speaker sample even while the conversational session is valid.
        val ownerSessionActive = ownerSessionVerifiedUntilMs > System.currentTimeMillis()
        val isPrivilegedCommand = PhoneAccessibilityService.isAgentCommand(spoken)
        if (ownerSessionActive && !isPrivilegedCommand) {
            updateNotification("Welcome Boss • संभाषण सुरू")
            JarvisVoiceBrain.answer(this@JarvisWakeWordService, spoken) {
                handler.post {
                    commandInProgress = false
                    if (runningInstance === this@JarvisWakeWordService &&
                        isConversationMode() && !callInProgress && !isPhoneCallActiveNow()) {
                        updateNotification("Boss verified • बोला")
                        scheduleRestart(350L)
                    }
                }
            }
            return
        }

        speakCloudNotice(
            "Sir, तुमची आवाजाची ओळख पुन्हा तपासत आहे. कृपया पुढील काही सेकंद स्पष्ट बोला.",
            "jarvis-conversation-owner-recheck"
        ) {
            handler.postDelayed({
                JarvisSpeakerIdentity.verify(this) { accepted, message ->
                    handler.post {
                        val conversationStillEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                            .getBoolean(KEY_CONVERSATION, false)
                if (runningInstance !== this@JarvisWakeWordService ||
                    !conversationStillEnabled || callInProgress || isPhoneCallActiveNow()) {
                    commandInProgress = false
                    if (runningInstance === this@JarvisWakeWordService &&
                        conversationStillEnabled && !isPhoneCallActiveNow()) {
                        scheduleRestart(1000L)
                    }
                    return@post
                }

                if (!accepted) {
                    if (!PhoneAccessibilityService.isAgentCommand(spoken)) {
                        // Unknown speakers can talk normally. This path never
                        // starts Accessibility or grants the 2-minute owner session.
                        updateNotification("आवाज मालकाशी जुळला नाही • सामान्य संभाषण")
                        JarvisVoiceBrain.answer(this@JarvisWakeWordService, spoken) {
                            handler.post {
                                commandInProgress = false
                                if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_CONVERSATION, false) &&
                                    !callInProgress && !isPhoneCallActiveNow()) scheduleRestart(900L)
                            }
                        }
                    } else {
                        val notice = "आवाज मालकाशी जुळला नाही. सुरक्षिततेसाठी फोनवरील कमांड केली जाणार नाही."
                        broadcastVoiceState(STATE_ANSWERED, notice)
                        updateNotification("आवाज जुळला नाही • फोन नियंत्रण बंद")
                        speakCloudNotice(notice, "jarvis-conversation-owner-rejected") {
                            commandInProgress = false
                            scheduleRestart(900L)
                        }
                    }
                    return@post
                }

                ownerSessionVerifiedUntilMs = System.currentTimeMillis() + 120_000L
                updateNotification("Welcome Boss • कमांड सुरू")
                speakCloudNotice("Welcome Boss!", "jarvis-owner-turn-greeting") {
                    handler.post {
                        if (runningInstance !== this@JarvisWakeWordService || callInProgress || isPhoneCallActiveNow()) {
                            commandInProgress = false
                            return@post
                        }
                        if (PhoneAccessibilityService.isAgentCommand(spoken)) {
                            val started = PhoneAccessibilityService.startAgent(spoken)
                            if (!started) {
                                speakCloudNotice("फोनमधील ॲप्स आणि सुविधा नियंत्रित करण्यासाठी Settings मधून JARVIS Accessibility सुरू करा.", "jarvis-accessibility-required") {
                                    commandInProgress = false
                                    scheduleRestart(700L)
                                }
                            }
                        } else {
                            JarvisVoiceBrain.answer(this@JarvisWakeWordService, spoken) {
                                handler.post {
                                    commandInProgress = false
                                    if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_CONVERSATION, false) &&
                                        !callInProgress && !isPhoneCallActiveNow()) {
                                        updateNotification("संभाषण सुरू • बोला")
                                        scheduleRestart(900L)
                                    }
                                }
                            }
                        }
                    }
                }
                    }
                }
            }, 350L)
        }
    }

    /**
     * Verify once before opening a manually started conversation. The previous
     * flow listened to a full question, then silently recorded a second 3-second
     * sample; when the user had stopped speaking that sample contained silence.
     */
    private fun beginManualConversationOwnerVerification() {
        if (!JarvisSpeakerIdentity.hasProfile(this)) {
            // No enrolled owner yet: keep ordinary conversation available,
            // but leave the owner session unset so all phone actions stay locked.
            ownerSessionVerifiedUntilMs = 0L
            commandInProgress = false
            val notice = "मालकाचा आवाज अजून नोंदवलेला नाही. सामान्य संभाषण सुरू आहे; फोनवरील नियंत्रण बंद आहे."
            broadcastVoiceState(STATE_LISTENING, notice)
            updateNotification("सामान्य संभाषण • फोन नियंत्रण बंद")
            speakCloudNotice(notice, "jarvis-manual-owner-profile-missing") {
                beginRecognition()
            }
            return
        }
        commandInProgress = true
        broadcastVoiceState(STATE_PROCESSING, "तुमची आवाजाची ओळख तपासत आहे. कृपया काही सेकंद स्पष्ट बोला.")
        updateNotification("मालकाची ओळख तपासत आहे • काही सेकंद स्पष्ट बोला")
        speakCloudNotice(
            "नमस्कार Sir. संभाषण सुरू करण्यासाठी तुमची आवाजाची ओळख तपासत आहे. कृपया आता काही सेकंद स्पष्ट बोला.",
            "jarvis-manual-owner-verification"
        ) {
            handler.postDelayed({
                JarvisSpeakerIdentity.verify(this) { accepted, message ->
                    handler.post {
                        if (runningInstance !== this@JarvisWakeWordService ||
                            !isConversationMode() || callInProgress || isPhoneCallActiveNow()) {
                            commandInProgress = false
                            return@post
                        }
                        if (accepted) {
                            ownerSessionVerifiedUntilMs = System.currentTimeMillis() + 120_000L
                            commandInProgress = false
                            updateNotification("Welcome Boss • संभाषण सुरू")
                            broadcastVoiceState(STATE_ANSWERED, "Welcome Boss! आज काय काम करायचे आहे?")
                            speakCloudNotice("Welcome Boss! आज काय काम करायचे आहे?", "jarvis-manual-owner-welcome") {
                                beginRecognition()
                            }
                        } else {
                            // A non-owner may still use JARVIS for ordinary chat.
                            // No owner session is created, so phone actions remain gated.
                            ownerSessionVerifiedUntilMs = 0L
                            commandInProgress = false
                            val notice = if (message.contains("जुळला नाही")) {
                                "आवाज मालकाशी जुळला नाही. सामान्य संभाषण सुरू आहे; फोनवरील नियंत्रण बंद आहे."
                            } else {
                                "आवाज पडताळता आला नाही. सामान्य संभाषण सुरू आहे; फोनवरील नियंत्रण बंद आहे."
                            }
                            broadcastVoiceState(STATE_LISTENING, notice)
                            updateNotification("सामान्य संभाषण • फोन नियंत्रण बंद")
                            speakCloudNotice(notice, "jarvis-manual-owner-verification-failed") {
                                beginRecognition()
                            }
                        }
                    }
                }
            }, 350L)
        }
    }

    private fun handleWakeWordResult(results: Bundle?) {
        // Segmented speech providers can deliver more than one result for the
        // same utterance. Once a wake phrase has started command handling,
        // ignore later segments so JARVIS does not open duplicate command mics.
        if (commandInProgress) return
        if (hasLowSpeechConfidence(results)) return
        val spoken = bestSpeechHypothesis(results)
        val normalized = spoken.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        // Require the wake phrase at the beginning of the utterance.
        // Do not wake merely because a TV/video sentence mentions "Jarvis"
        // later in the sentence. This reduces ambient false activations;
        // it is not speaker authentication and cannot prove who is speaking.
        // Require an explicit attention phrase. A bare name at the start of
        // television dialogue (for example, "Jarvis, ...") is too easy to
        // mistake for a command. A separate owner-speaker check follows this wake phrase.
        val wakeWords = listOf(
            "hey jarvis", "हे जार्विस", "ए जार्विस", "हॅलो जार्विस",
            "हाय जार्विस", "हॅय जार्विस"
        )
        val wake = wakeWords.any { phrase ->
            normalized == phrase || normalized.startsWith("$phrase ")
        }
        if (!wake) return

        commandInProgress = true
        updateNotification("Hey JARVIS ऐकले • तुमची कमांड ऐकत आहे")
        broadcastVoiceState(STATE_PROCESSING)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        listening = false
        beginOwnerSpeakerVerification()
    }


    private fun beginOwnerSpeakerVerification() {
        if (!JarvisSpeakerIdentity.hasProfile(this)) {
            ownerSessionVerifiedUntilMs = 0L
            activateConversationAfterWake(
                ownerAccepted = false,
                notice = "Sir, तुमचा आवाज अजून नोंदवलेला नाही. सामान्य प्रश्न, अभ्यास, PDF आणि इतर रोजची कामे मी करू शकते. फोन नियंत्रण, App मधील बदल आणि coding साठी Boss ची ओळख व PIN आवश्यक आहे."
            )
            return
        }
        updateNotification("Boss ची आवाजाची ओळख तपासत आहे • कृपया बोला")
        val language = getSharedPreferences(PREFS, MODE_PRIVATE).getString("voice_language", "mr-IN") ?: "mr-IN"
        // Do not greet someone as Boss until the enrolled speaker profile has actually matched.
        speakLocalNotice(
            "Boss ची आवाजाची ओळख तपासत आहे. कृपया काही सेकंद स्पष्ट बोला.",
            language
        ) {
            verifyOwnerVoice()
        }
    }

    private fun verifyOwnerVoice() {
        JarvisSpeakerIdentity.verify(this) { accepted, message ->
            handler.post {
                if (runningInstance !== this@JarvisWakeWordService || callInProgress || isPhoneCallActiveNow()) {
                    commandInProgress = false
                    if (runningInstance === this@JarvisWakeWordService && !isPhoneCallActiveNow()) scheduleRestart(1000L)
                    return@post
                }
                if (accepted) {
                    ownerSessionVerifiedUntilMs = System.currentTimeMillis() + 120_000L
                    activateConversationAfterWake(
                        ownerAccepted = true,
                        notice = "Welcome Boss! तुमची आवाजाची ओळख पटली. Sir, आज काय करायचे आहे? App मधील बदल, coding की सामान्य काम?"
                    )
                } else {
                    ownerSessionVerifiedUntilMs = 0L
                    val notice = if (message.contains("जुळला नाही")) {
                        "Sir, तुमचा आवाज नोंदवलेल्या आवाजाशी जुळला नाही. सामान्य कामे मी करू शकते; Boss-only कामे, App मधील बदल आणि coding साठी Boss ची परवानगी आवश्यक आहे."
                    } else {
                        "Sir, आवाजाची पडताळणी करता आली नाही. सामान्य कामे सुरू ठेवू शकता; Boss-only कामांसाठी आवाज पुन्हा तपासावा लागेल."
                    }
                    activateConversationAfterWake(ownerAccepted = false, notice = notice)
                }
            }
        }
    }

    /**
     * After the wake phrase, keep the conversation open for ordinary questions
     * from any speaker. Owner-only phone/app automation is still checked again
     * at the command boundary by verifyConversationOwnerAndStart().
     */
    private fun activateConversationAfterWake(ownerAccepted: Boolean, notice: String) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_CONVERSATION, true)
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_MANUAL_CONVERSATION, false)
            .apply()
        manualConversationAuthorized = false
        commandInProgress = true
        updateNotification(if (ownerAccepted) "Welcome Boss • संभाषण सुरू" else "सामान्य मोड • Boss नियंत्रण बंद")
        broadcastVoiceState(STATE_ANSWERED, notice)
        val language = getSharedPreferences(PREFS, MODE_PRIVATE).getString("voice_language", "mr-IN") ?: "mr-IN"
        speakLocalNotice(notice, language) {
            handler.post {
                commandInProgress = false
                if (isConversationMode() && !callInProgress && !isPhoneCallActiveNow()) {
                    updateNotification(if (ownerAccepted) "Boss verified • बोला" else "सामान्य संभाषण • बोला")
                    scheduleRestart(300L)
                }
            }
        }
    }

    private fun broadcastVoiceState(state: String, partialText: String? = null, errorMessage: String? = null) {
        val update = Intent(ACTION_VOICE_STATE).setPackage(packageName)
            .putExtra(EXTRA_VOICE_STATE, state)
        if (!partialText.isNullOrBlank()) update.putExtra(EXTRA_PARTIAL_TEXT, partialText)
        if (!errorMessage.isNullOrBlank()) update.putExtra(EXTRA_VOICE_ERROR, errorMessage)
        sendBroadcast(update)
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    private fun scheduleRestart(delay: Long) {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ENABLED, false) || prefs.getBoolean(KEY_CONVERSATION, false)) {
            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({
                // A delayed retry may race with an incoming/outgoing phone call
                // or a service teardown. Never reopen the microphone during a call.
                if (runningInstance !== this || callInProgress) return@postDelayed
                if (isPhoneCallActiveNow()) {
                    callInProgress = true
                    return@postDelayed
                }
                val latestPrefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                if (!latestPrefs.getBoolean(KEY_ENABLED, false) &&
                    !latestPrefs.getBoolean(KEY_CONVERSATION, false)) return@postDelayed
                commandInProgress = false
                beginRecognition()
            }, delay)
        }
    }

    private fun stopRecognition() {
        stopBargeInMonitor()
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        listening = false
        broadcastVoiceState(STATE_STOPPED)
    }

    private fun acquireCpuWakeLock() {
        try {
            if (cpuWakeLock?.isHeld != true) {
                val power = getSystemService(POWER_SERVICE) as PowerManager
                cpuWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisAI:WakeWord").apply {
                    setReferenceCounted(false)
                    acquire(6L * 60L * 60L * 1000L)
                }
            }
        } catch (_: Exception) {
            // Android may deny/restrict wake locks; the foreground service still runs.
        }
    }

    private fun renewCpuWakeLock() {
        // Releasing and reacquiring resets the timed lease. Merely checking isHeld
        // would leave the original six-hour timeout unchanged.
        try { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() } catch (_: Exception) {}
        cpuWakeLock = null
        acquireCpuWakeLock()
    }

    private fun releaseCpuWakeLock() {
        wakeLockHandler.removeCallbacks(wakeLockRenewal)
        try { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() } catch (_: Exception) {}
        cpuWakeLock = null
    }

    override fun onDestroy() {
        if (runningInstance === this) runningInstance = null
        stopRecognition()
        pendingGenericCallNotice?.let { handler.removeCallbacks(it) }
        pendingGenericCallNotice = null
        releaseCpuWakeLock()
        try { fallbackTts?.stop(); fallbackTts?.shutdown() } catch (_: Exception) {}
        fallbackTts = null
        fallbackTtsReady = false
        if (phoneReceiverRegistered) {
            try { unregisterReceiver(phoneStateReceiver) } catch (_: Exception) {}
            phoneReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
