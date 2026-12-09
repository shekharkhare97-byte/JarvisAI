package com.jarvis.ai

import android.app.Notification
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.Manifest
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Locale

/**
 * Announces visible SMS and WhatsApp notifications only after the user
 * explicitly enables JARVIS in Android's Notification Access settings.
 * Does not open apps, send replies, or bypass notification privacy settings.
 */
class JarvisNotificationListener : NotificationListenerService() {
    private var safetyReceiverRegistered = false
    private val announced = LinkedHashSet<String>()

    // Stop speech once a call is answered/connected. Locking the display must
    // not suppress announcements: the user explicitly enabled this feature.
    private val safetyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    if (state == TelephonyManager.EXTRA_STATE_OFFHOOK) GeminiCloudVoice.stop()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val safetyFilter = IntentFilter().apply {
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
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val notification = sbn.notification ?: return
        if (sbn.packageName == packageName) return
        if (notification.visibility == Notification.VISIBILITY_SECRET) return

        val prefs = getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("announce_messages", false)) return

        val isTruecaller = sbn.packageName.equals("com.truecaller", ignoreCase = true)
        val isIncomingCall = notification.category == Notification.CATEGORY_CALL
        val callState = currentCallState() ?: return
        if (isIncomingCall) {
            if (callState != TelephonyManager.CALL_STATE_RINGING) return
            // Incoming-call notifications may be ongoing; retain them while ringing.
        } else {
            if (sbn.isOngoing || !isSupportedMessageApp(sbn.packageName)) return
            if (callState != TelephonyManager.CALL_STATE_IDLE) return
        }

        val extras = notification.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (sender.isBlank()) return

        val key = "${sbn.key}:${sbn.postTime}"
        synchronized(announced) {
            if (!announced.add(key)) return
            while (announced.size > 80) announced.remove(announced.first())
        }

        val language = prefs.getString("voice_language", "mr-IN") ?: "mr-IN"
        val announcement = when {
            isIncomingCall && isTruecaller -> when (language) {
                "hi-IN" -> "Sir, आपको फोन आया है। फोन करने वाले का नाम ${sender} है।"
                "en-IN" -> "Sir, Truecaller identifies this caller as ${sender}. The phone is ringing."
                else -> "Sir, तुम्हाला फोन आला आहे. फोन करणाऱ्या व्यक्तीचं नाव ${sender} आहे."
            }
            isIncomingCall -> when (language) {
                "hi-IN" -> "Sir, आपको ${sender} का फोन आया है।"
                "en-IN" -> "Sir, you have an incoming call from ${sender}."
                else -> "Sir, तुम्हाला ${sender} यांचा फोन आला आहे."
            }
            else -> when (language) {
                "hi-IN" -> "Sir, आपको एक मैसेज आया है। भेजने वाले का नाम ${sender} है।"
                "en-IN" -> "Sir, you have a new message. The sender's name is ${sender}."
                else -> "Sir, तुम्हाला एक मेसेज आला आहे. पाठवणाऱ्याचं नाव ${sender} आहे."
            }
        }
        val stillSafe = currentCallState()?.let { state ->
            if (isIncomingCall) state == TelephonyManager.CALL_STATE_RINGING
            else state == TelephonyManager.CALL_STATE_IDLE
        } == true
        if (stillSafe) {
            if (isIncomingCall) {
                prefs.edit().putLong("last_named_call_announcement_at", System.currentTimeMillis()).apply()
            }
            val spoken = JarvisNaturalSpeech.prepare(announcement, language)
            GeminiCloudVoice.speak(
                this, spoken, language,
                onComplete = {},
                onUnavailable = {
                    getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE).edit()
                        .putString("last_voice_error", "Natural Gemini voice unavailable for notification").apply()
                }
            )
        }
    }

    private fun currentCallState(): Int? {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            (getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).callState
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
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

    override fun onDestroy() {
        if (safetyReceiverRegistered) {
            try { unregisterReceiver(safetyReceiver) } catch (_: Exception) {}
            safetyReceiverRegistered = false
        }
        GeminiCloudVoice.stop()
        super.onDestroy()
    }
}
