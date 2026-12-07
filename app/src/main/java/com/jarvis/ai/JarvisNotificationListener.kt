package com.jarvis.ai

import android.app.Notification
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.app.KeyguardManager
import android.Manifest
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Announces visible SMS and WhatsApp notifications only after the user
 * explicitly enables JARVIS in Android's Notification Access settings.
 * Does not open apps, send replies, or bypass notification privacy settings.
 */
class JarvisNotificationListener : NotificationListenerService() {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var safetyReceiverRegistered = false
    private val announced = LinkedHashSet<String>()

    // Stop an in-progress spoken message immediately if a call starts or the
    // display locks. The pre-speech checks alone cannot cover these later events.
    private val safetyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> tts?.stop()
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    if (state != TelephonyManager.EXTRA_STATE_IDLE) tts?.stop()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val safetyFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            }
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                registerReceiver(safetyReceiver, safetyFilter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(safetyReceiver, safetyFilter)
            }
            safetyReceiverRegistered = true
        } catch (_: Exception) {
            safetyReceiverRegistered = false
        }
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) applyVoiceLanguage()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.isOngoing || sbn.packageName == packageName) return
        // Message content must never be spoken aloud over a locked screen or phone call.
        if (!isSafeToAnnounce()) return
        if (sbn.notification?.visibility == Notification.VISIBILITY_SECRET) return
        if (!isSupportedMessageApp(sbn.packageName)) return

        val extras = sbn.notification?.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (body.isBlank() || body == "1 new message" || body == "New message") return

        val key = "${sbn.key}:${sbn.postTime}"
        synchronized(announced) {
            if (!announced.add(key)) return
            while (announced.size > 80) announced.remove(announced.first())
        }

        val prefs = getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("announce_messages", false)) return
        val language = prefs.getString("voice_language", "mr-IN") ?: "mr-IN"
        val prefix = when (language) {
            "hi-IN" -> "नया संदेश। ${sender.ifBlank { "अज्ञात प्रेषक" }} ने भेजा है।"
            "en-IN" -> "New message from ${sender.ifBlank { "unknown sender" }}."
            else -> "नवीन मेसेज. ${sender.ifBlank { "अनोळखी व्यक्ती" }} यांचा मेसेज."
        }
        val announcement = "$prefix ${body.take(1200)}"
        if (ttsReady && isSafeToAnnounce()) {
            applyVoiceLanguage()
            tts?.speak(announcement, TextToSpeech.QUEUE_FLUSH, null, "jarvis-notification-${sbn.postTime}")
        }
    }

    private fun isSafeToAnnounce(): Boolean {
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguard?.isKeyguardLocked != false) return false
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        return try {
            val state = (getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).callState
            state == TelephonyManager.CALL_STATE_IDLE
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun isSupportedMessageApp(pkg: String): Boolean {
        val p = pkg.lowercase(Locale.ROOT)
        return p == "com.whatsapp" ||
            p == "com.whatsapp.w4b" ||
            p == "com.google.android.apps.messaging" ||
            p == "com.android.messaging" ||
            p == "com.samsung.android.messaging" ||
            p == "com.android.mms"
    }

    private fun applyVoiceLanguage() {
        val language = getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
            .getString("voice_language", "mr-IN") ?: "mr-IN"
        val locale = when (language) {
            "hi-IN" -> Locale("hi", "IN")
            "en-IN" -> Locale("en", "IN")
            else -> Locale("mr", "IN")
        }
        val engine = tts ?: return
        val voices = try { engine.voices.orEmpty().filter { it.locale.language == locale.language } }
            catch (_: Exception) { emptyList() }
        val regional = voices.filter { it.locale.country.equals(locale.country, true) }
        val candidates = if (regional.isNotEmpty()) regional else voices
        val preferredName = getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
            .getString("voice_name", null)
        val preferred = candidates.firstOrNull { it.name == preferredName }
        val selected = preferred ?: candidates.sortedWith(
            compareByDescending<android.speech.tts.Voice> { it.quality }
                .thenByDescending { it.isNetworkConnectionRequired }
                .thenBy { it.name }
        ).firstOrNull()
        if (selected != null) engine.voice = selected else engine.language = locale
        engine.setSpeechRate(1.12f)
        engine.setPitch(1.0f)
    }

    override fun onDestroy() {
        if (safetyReceiverRegistered) {
            try { unregisterReceiver(safetyReceiver) } catch (_: Exception) {}
            safetyReceiverRegistered = false
        }
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}
