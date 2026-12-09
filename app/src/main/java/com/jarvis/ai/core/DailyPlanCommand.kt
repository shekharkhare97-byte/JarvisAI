package com.jarvis.ai.core

/** Parses explicit daily-checklist commands; times are labels, not scheduled alarms. */
object DailyPlanCommand {
    data class DailyTask(val title: String, val dueTime: String?, val priority: String)

    sealed class Request {
        data class Add(val tasks: List<DailyTask>) : Request()
        object ListToday : Request()
        data class Complete(val task: String) : Request()
        data class Remove(val task: String) : Request()
        data class Update(val task: String, val dueTime: String?, val priority: String?) : Request()
    }

    private val timePattern = Regex("""(?i)(?:\bat\s*)?(\d{1,2}):(\d{2})(?:\s*(am|pm))?(?:\s*वाजता)?""")

    fun parse(message: String): Request? {
        val raw = message.trim()
        if (raw.isBlank()) return null
        val lower = raw.lowercase()

        val listPhrases = listOf(
            "आजची कामे दाखव", "आजची कामं दाखव", "आजचा प्लॅन दाखव",
            "आजचे प्लॅन दाखव", "आजची यादी दाखव", "show today's plan",
            "show today plan", "show today's tasks", "list today's tasks",
            "aajchi kame dakhav", "aajchi kaame dakhav", "aajchi yadi dakhav", "aajcha plan dakhav"
        )
        if (listPhrases.any { lower.contains(it) }) return Request.ListToday

        val completePrefixes = listOf(
            "काम पूर्ण झाले:", "काम पूर्ण झालं:", "पूर्ण झाले:", "पूर्ण झालं:",
            "complete task:", "mark complete:", "task done:", "kaam purna zala:"
        )
        val completePrefix = completePrefixes.firstOrNull { lower.startsWith(it) }
        if (completePrefix != null) {
            val task = raw.substring(completePrefix.length).trim()
            return task.takeIf { it.isNotBlank() }?.let { Request.Complete(it) }
        }

        val removePrefixes = listOf(
            "आजच्या यादीतून काढा:", "आजची कामे रद्द करा:", "आजचं काम काढा:",
            "remove today's task:", "remove task:", "delete task:",
            "aajchya yadeetun kadha:"
        )
        val removePrefix = removePrefixes.firstOrNull { lower.startsWith(it) }
        if (removePrefix != null) {
            val task = raw.substring(removePrefix.length).trim()
            return task.takeIf { it.isNotBlank() }?.let { Request.Remove(it) }
        }

        val updatePrefixes = listOf(
            "कामाची वेळ बदला:", "कामाचे प्राधान्य बदला:", "कामात बदल करा:",
            "update task:", "reschedule task:", "change task:",
            "kaamachi vel badla:"
        )
        val updatePrefix = updatePrefixes.firstOrNull { lower.startsWith(it) }
        if (updatePrefix != null) {
            val body = raw.substring(updatePrefix.length).trim()
            val separator = body.indexOf('=')
            if (separator <= 0) return null
            val task = body.substring(0, separator).trim()
            val updated = parseTask("task " + body.substring(separator + 1).trim())
            if (task.isBlank() || updated == null) return null
            return Request.Update(task, updated.dueTime, updated.priority.takeIf { it != "normal" })
        }

        val addPrefixes = listOf(
            "आजची कामे:", "आजची कामं:", "आजचा प्लॅन:", "आजची यादी:",
            "माझी आजची कामे:", "माझी आजची कामं:",
            "plan my day:", "today's plan:", "today plan:",
            "add today's tasks:", "aajchi kame:", "aajchi kaame:", "majhi aajchi kame:", "majhi aajchi kaame:", "aajcha plan:"
        )
        val prefix = addPrefixes.firstOrNull { lower.startsWith(it) } ?: return null
        val body = raw.substring(prefix.length).trim()
        if (body.isBlank()) return null
        val tasks = body.split(Regex("""[,;\n]+|\s+आणि\s+|\s+ani\s+|\s+and\s+""", RegexOption.IGNORE_CASE))
            .mapNotNull(::parseTask)
            .distinctBy { it.title.lowercase() }
            .take(10)
        return tasks.takeIf { it.isNotEmpty() }?.let { Request.Add(it) }
    }

    private fun parseTask(raw: String): DailyTask? {
        var title = raw.trim().trim('-', '•', ' ')
        if (title.length < 2) return null
        val timeMatch = timePattern.find(title)
        var dueTime: String? = null
        if (timeMatch != null) {
            var hour = timeMatch.groupValues[1].toIntOrNull() ?: return null
            val minute = timeMatch.groupValues[2].toIntOrNull() ?: return null
            val meridiem = timeMatch.groupValues[3].lowercase()
            if (minute !in 0..59 || hour !in 0..23) return null
            if (meridiem.isNotBlank()) {
                if (hour !in 1..12) return null
                if (meridiem == "am") hour = if (hour == 12) 0 else hour
                if (meridiem == "pm") hour = if (hour == 12) 12 else hour + 12
            }
            dueTime = "%02d:%02d".format(hour, minute)
            title = title.removeRange(timeMatch.range).trim()
        }

        val lower = title.lowercase()
        val priority = when {
            listOf("[high]", "urgent", "तातडीचे", "तातडीचं", "महत्त्वाचे", "महत्त्वाचं").any { lower.contains(it) } -> "high"
            listOf("[low]", "low priority", "कमी प्राधान्य").any { lower.contains(it) } -> "low"
            else -> "normal"
        }
        title = title
            .replace(Regex("""(?i)\[(high|low|normal)\]"""), "")
            .replace(Regex("""(?i)\b(urgent|low priority)\b"""), "")
            .replace(Regex("""तातडीचे|तातडीचं|महत्त्वाचे|महत्त्वाचं|कमी प्राधान्य"""), "")
            .trim().trim('-', '•', ' ')
        return title.takeIf { it.length >= 2 }?.let { DailyTask(it.take(300), dueTime, priority) }
    }

    fun sortSaved(items: List<AssistantMemoryStore.ActivityRecord>): List<AssistantMemoryStore.ActivityRecord> =
        items.sortedWith(compareBy<AssistantMemoryStore.ActivityRecord> {
            Regex("""due_time=(\d{2}:\d{2})""").find(it.details)?.groupValues?.get(1) ?: "99:99"
        }.thenBy {
            when (Regex("""priority=(high|normal|low)""").find(it.details)?.groupValues?.get(1)) {
                "high" -> 0
                "low" -> 2
                else -> 1
            }
        }.thenBy { it.occurredAt })

    fun displaySaved(item: AssistantMemoryStore.ActivityRecord): String {
        val time = Regex("""due_time=(\d{2}:\d{2})""").find(item.details)?.groupValues?.get(1)
        val priority = Regex("""priority=(high|normal|low)""").find(item.details)?.groupValues?.get(1)
        val tags = listOfNotNull(time, when (priority) {
            "high" -> "तातडीचे"
            "low" -> "कमी प्राधान्य"
            else -> null
        })
        val status = when (item.status) {
            "completed" -> "पूर्ण: "
            "cancelled" -> "रद्द: "
            else -> "बाकी: "
        }
        return status + item.title + if (tags.isEmpty()) "" else " (" + tags.joinToString(" • ") + ")"
    }
}
