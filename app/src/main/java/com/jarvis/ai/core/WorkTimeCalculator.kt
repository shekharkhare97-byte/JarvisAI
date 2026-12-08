package com.jarvis.ai.core

/**
 * Offline, deterministic calculator for explicit work-shift time ranges.
 * It intentionally requires two HH:mm-style clock times to avoid guessing.
 */
data class WorkTimeResult(
    val startMinutes: Int,
    val endMinutes: Int,
    val grossMinutes: Int,
    val breakMinutes: Int,
    val netMinutes: Int,
    val overtimeMinutes: Int
) {
    fun summary(): String = "एकूण वेळ: ${WorkTimeCalculator.format(grossMinutes)}; ब्रेक: ${WorkTimeCalculator.format(breakMinutes)}; कामाचे निव्वळ तास: ${WorkTimeCalculator.format(netMinutes)}; ८ तासांवरील ओव्हरटाइम: ${WorkTimeCalculator.format(overtimeMinutes)}."
}

object WorkTimeCalculator {
    private val timePattern = Regex("""(?<!\\d)(\\d{1,2}):(\\d{2})(?:\\s*(am|pm))?""", RegexOption.IGNORE_CASE)
    private val breakPattern = Regex("""(?:break|ब्रेक)\\s*[:=]?\\s*(\\d{1,3})\\s*(?:min|mins|minutes|मिनिटे|मिनिट)?""", RegexOption.IGNORE_CASE)

    fun calculate(start: String, end: String, breakMinutes: Int = 0, standardWorkMinutes: Int = 480): WorkTimeResult? {
        val startMinutes = parseClock(start) ?: return null
        var endMinutes = parseClock(end) ?: return null
        if (breakMinutes < 0 || standardWorkMinutes < 0) return null
        if (endMinutes <= startMinutes) endMinutes += 24 * 60
        val gross = endMinutes - startMinutes
        if (gross > 24 * 60 || breakMinutes > gross) return null
        val net = gross - breakMinutes
        return WorkTimeResult(startMinutes, endMinutes, gross, breakMinutes, net, (net - standardWorkMinutes).coerceAtLeast(0))
    }

    fun calculateFromMessage(message: String): WorkTimeResult? {
        val text = message.lowercase()
        val workContext = listOf("work", "working", "shift", "hours", "overtime", "काम", "ड्युटी", "ड्यूटी", "तास").any { text.contains(it) }
        if (!workContext) return null
        val times = timePattern.findAll(text).take(3).toList()
        if (times.size != 2) return null
        val start = times[0].value
        val end = times[1].value
        val breakMinutes = breakPattern.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return calculate(start, end, breakMinutes)
    }

    private fun parseClock(raw: String): Int? {
        val match = timePattern.matchEntire(raw.trim()) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        val meridiem = match.groupValues[3].lowercase()
        if (hour !in 0..23 || minute !in 0..59) return null
        if (meridiem.isNotEmpty()) {
            if (hour !in 1..12) return null
            hour = when {
                meridiem == "am" && hour == 12 -> 0
                meridiem == "pm" && hour != 12 -> hour + 12
                else -> hour
            }
        }
        return hour * 60 + minute
    }

    fun format(minutes: Int): String = "${minutes / 60} तास ${minutes % 60} मिनिटे"
}
