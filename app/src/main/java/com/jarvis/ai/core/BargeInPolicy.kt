package com.jarvis.ai.core

/** Pure policy for recognizing user interruptions during JARVIS playback. */
object BargeInPolicy {
    private val immediateInterruptWords = setOf(
        "थांब", "थांबा", "ऐक", "ऐका", "बस", "जार्विस",
        "रुक", "रुको", "सुनो", "stop", "wait", "jarvis"
    )

    fun normalize(value: String): String = value.lowercase()
        .replace(Regex("[^\\p{L}\\p{M}\\p{N}\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun isReplyEcho(reply: String, heard: String): Boolean {
        val normalizedReply = normalize(reply)
        val normalizedHeard = normalize(heard)
        if (normalizedReply.isBlank() || normalizedHeard.isBlank()) return false
        return normalizedReply.startsWith(normalizedHeard) ||
            normalizedHeard.startsWith(normalizedReply.take(minOf(normalizedReply.length, 22)))
    }

    fun shouldInterruptPartial(heard: String): Boolean {
        val normalized = normalize(heard)
        if (normalized.isBlank()) return false
        val words = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
        return words.size >= 2 || words.any { it in immediateInterruptWords }
    }
}
