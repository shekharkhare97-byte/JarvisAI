package com.jarvis.ai

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Calendar

/** Uses inexact, battery-friendly alarms; no exact-alarm special access is required. */
object DailyPlanReminder {
    private const val CHANNEL_ID = "jarvis_daily_plan_reminders"
    private const val EXTRA_TASK_ID = "daily_task_id"
    private const val EXTRA_TITLE = "daily_task_title"

    fun schedule(context: Context, taskId: Long, title: String, dueTime: String?): Boolean {
        if (taskId <= 0L || dueTime == null || !hasNotificationPermission(context)) return false
        val parts = dueTime.split(":")
        if (parts.size != 2) return false
        val hour = parts[0].toIntOrNull() ?: return false
        val minute = parts[1].toIntOrNull() ?: return false
        if (hour !in 0..23 || minute !in 0..59) return false
        val trigger = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        if (trigger <= System.currentTimeMillis()) return false
        val intent = Intent(context, DailyPlanReminderReceiver::class.java).apply {
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TITLE, title.take(300))
        }
        val pending = PendingIntent.getBroadcast(
            context, taskId.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
        return true
    }

    fun cancel(context: Context, taskId: Long) {
        if (taskId <= 0L) return
        val intent = Intent(context, DailyPlanReminderReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context, taskId.toInt(), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
        pending.cancel()
    }

    fun rescheduleToday(context: Context) {
        val store = com.jarvis.ai.core.AssistantMemoryStore(context)
        try {
            store.dailyPlanToday()
                .filter { it.status !in setOf("completed", "cancelled") }
                .forEach { item ->
                    val time = Regex("""due_time=(\d{2}:\d{2})""")
                        .find(item.details)?.groupValues?.get(1)
                    if (time != null) schedule(context, item.id, item.title, time)
                }
        } finally {
            store.close()
        }
    }

    fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    internal fun show(context: Context, taskId: Long, title: String) {
        if (!hasNotificationPermission(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, "J.A.R.V.I.S task reminders", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Reminders for tasks scheduled in today's JARVIS checklist." })
        }
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val content = PendingIntent.getActivity(
            context, (taskId xor 0x4A415256L).toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            Notification.Builder(context)
        }
        manager.notify(taskId.toInt(), builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("J.A.R.V.I.S • कामाची आठवण")
            .setContentText(title)
            .setStyle(Notification.BigTextStyle().bigText("$title — हे काम करण्याची ठरवलेली वेळ झाली आहे."))
            .setContentIntent(content)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .build())
    }
}

class DailyPlanReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val taskId = intent?.getLongExtra("daily_task_id", -1L) ?: return
        val title = intent.getStringExtra("daily_task_title").orEmpty()
        if (taskId > 0L && title.isNotBlank()) DailyPlanReminder.show(context, taskId, title)
    }
}
