package com.jarvis.ai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

class JarvisBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        // Restore pending checklist reminders after reboot or app update.
        DailyPlanReminder.rescheduleToday(context)
        val prefs = context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
        val backgroundEnabled = prefs.getBoolean("background_enabled", false)
        val wakeWordEnabled = prefs.getBoolean("wake_word_enabled", false)
        val conversationEnabled = prefs.getBoolean("conversation_mode_enabled", false)
        // Do not launch a microphone foreground service from BOOT_COMPLETED:
        // Android restricts while-in-use microphone access from boot receivers.
        // Show a persistent notification instead; opening JARVIS lets its Activity
        // resume the already-configured microphone service with user-visible consent.
        if (!backgroundEnabled && !wakeWordEnabled && !conversationEnabled) return

        try {
            val serviceIntent = Intent(context, JarvisKeepAliveService::class.java).apply {
                putExtra(JarvisKeepAliveService.EXTRA_BOOT_RESTORE, true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (error: Exception) {
            Log.w("JarvisBootReceiver", "Could not restore background service", error)
        }
    }
}
