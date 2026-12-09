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
        // SpeechRecognizer may capture the assistant's audio from the middle of a
        // sentence, not only from its first words. Suppress a sufficiently long,
        // exact in-reply fragment to avoid stopping JARVIS on its own TTS echo.
        val heardWords = normalizedHeard.split(Regex("\\s+")).filter { it.isNotBlank() }
        val isExactReplyFragment = normalizedHeard.length >= 8 &&
            heardWords.size >= 2 && normalizedReply.contains(normalizedHeard)
        return isExactReplyFragment ||
            normalizedReply.startsWith(normalizedHeard) ||
            normalizedHeard.startsWith(normalizedReply.take(minOf(normalizedReply.length, 22)))
    }

    fun shouldInterruptPartial(heard: String): Boolean {
        val normalized = normalize(heard)
        if (normalized.isBlank()) return false
        val words = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
        return words.size >= 2 || words.any { it in immediateInterruptWords }
    }
}
