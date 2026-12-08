package com.jarvis.ai.core

/** Parses only explicit daily-checklist commands; it does not create calendar alarms. */
object DailyPlanCommand {
    sealed class Request {
        data class Add(val tasks: List<String>) : Request()
        object ListToday : Request()
        data class Complete(val task: String) : Request()
    }

    fun parse(message: String): Request? {
        val raw = message.trim()
        if (raw.isBlank()) return null
        val lower = raw.lowercase()

        val listPhrases = listOf(
            "आजची कामे दाखव", "आजची कामं दाखव", "आजचा प्लॅन दाखव",
            "आजचे प्लॅन दाखव", "आजची यादी दाखव", "show today's plan",
            "show today plan", "show today's tasks", "list today's tasks",
            "aajchi kame dakhav", "aajcha plan dakhav"
        )
        if (listPhrases.any { lower.contains(it) }) return Request.ListToday

        val completePrefixes = listOf(
            "काम पूर्ण झाले:", "काम पूर्ण झालं:", "पूर्ण झाले:", "पूर्ण झालं:",
            "complete task:", "mark complete:", "task done:", "kaam purna zala:"
        )
        val completePrefix = completePrefixes.firstOrNull { lower.startsWith(it) }
        if (completePrefix != null) {
            val task = raw.substring(completePrefix.length).trim()
            if (task.isNotBlank()) return Request.Complete(task)
            return null
        }

        val addPrefixes = listOf(
            "आजची कामे:", "आजची कामं:", "आजचा प्लॅन:", "आजची यादी:",
            "माझी आजची कामे:", "माझी आजची कामं:",
            "plan my day:", "today's plan:", "today plan:",
            "add today's tasks:", "aajchi kame:", "aajcha plan:"
        )
        val prefix = addPrefixes.firstOrNull { lower.startsWith(it) } ?: return null
        val body = raw.substring(prefix.length).trim()
        if (body.isBlank()) return null
        val tasks = body.split(Regex("[,;\\n]+|\\s+आणि\\s+|\\s+and\\s+", RegexOption.IGNORE_CASE))
            .map { it.trim().trim('-', '•', ' ') }
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase() }
            .take(10)
        return tasks.takeIf { it.isNotEmpty() }?.let { Request.Add(it) }
    }
}
