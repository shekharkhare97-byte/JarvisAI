package com.jarvis.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder

class JarvisKeepAliveService : Service() {
    companion object {
        const val ACTION_STOP = "com.jarvis.ai.action.STOP_BACKGROUND"
        private const val CHANNEL_ID = "jarvis_background_assistant"
        private const val NOTIFICATION_ID = 7101
        private const val PREFS = "jarvis_settings"
        private const val KEY_ENABLED = "background_enabled"
        const val EXTRA_BOOT_RESTORE = "boot_restore"
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID, "J.A.R.V.I.S background status", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when J.A.R.V.I.S background service is active."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openApp = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 7101, openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, JarvisKeepAliveService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 7102, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("J.A.R.V.I.S is running")
            .setContentText(if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("wake_word_enabled", false) || getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("conversation_mode_enabled", false)) "फोन सुरू झाला • ऐकणे सुरू करण्यासाठी JARVIS उघडा" else "Background service active • Tap to open")
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPending)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setPriority(Notification.PRIORITY_LOW)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // A user tapping Stop means disable every background voice mode too.
            // Otherwise BOOT_COMPLETED could recreate this notification because
            // the wake-word/conversation preferences would still remain enabled.
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean(KEY_ENABLED, false)
                .putBoolean("background_disabled_by_user", true)
                .putBoolean("wake_word_enabled", false)
                .putBoolean("conversation_mode_enabled", false)
                .apply()
            try {
                startService(Intent(this, JarvisWakeWordService::class.java).apply {
                    action = JarvisWakeWordService.ACTION_STOP
                })
            } catch (_: Exception) {}
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.getBooleanExtra(EXTRA_BOOT_RESTORE, false) != true) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, true).apply()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
