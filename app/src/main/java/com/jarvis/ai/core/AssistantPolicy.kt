package com.jarvis.ai.core

object AssistantPolicy {
    private val financialTerms = listOf(
        "upi", "payment", "pay ", "transfer money", "bank transfer", "pin",
        "otp", "credit card", "debit card", "transaction", "money transfer",
        "send money", "transfer money", "pay now", "cvv", "cvc",
        "भरणा", "भुगतान", "पैसे पाठव", "पैसे भर", "पैसे भेज",
        "रक्कम पाठव", "पैसे ट्रान्सफर", "व्यवहार", "पासवर्ड", "ओटीपी",
        "पिन", "सीव्हीव्ही"
    )

    /**
     * Match English safety keywords as complete words/phrases. Substring matching
     * made harmless words such as "spinning" look like the credential term "pin".
     * Devanagari phrases are matched literally because word-boundary rules differ.
     */
    private fun containsSensitiveTerm(value: String, term: String): Boolean {
        if (term.any { it in '\u0900'..'\u097F' }) return value.contains(term)
        val phrase = term.trim()
        if (phrase.isBlank()) return false
        return Regex("(?<![a-z0-9])" + Regex.escape(phrase) + "(?![a-z0-9])")
            .containsMatchIn(value)
    }

    fun isFinancialOrCredentialAction(target: String, text: String): Boolean {
        val value = "$target $text".lowercase()
        return financialTerms.any { containsSensitiveTerm(value, it) }
    }

    fun isAllowed(command: AssistantCommand): Boolean {
        if (isFinancialOrCredentialAction(command.target, command.text)) return false
        return command.intent != AssistantIntent.UNKNOWN
    }

    /** Require a clear positive send command before tapping a messaging Send control. */
    fun explicitlyRequestsSend(userGoal: String): Boolean {
        // Treat a send instruction as explicit only when the user positively
        // asks to send. Draft/compose/type requests must never count as consent.
        val value = userGoal.lowercase().replace(Regex("\\s+"), " ").trim()
        val negative = listOf(
            "don't send", "do not send", "never send", "don't send it",
            "पाठवू नको", "पाठवू नका", "पाठवू नकोस", "पाठवू नये",
            "पाठवायचा नाही", "पाठवायचे नाही", "आत्ता पाठवू नको",
            "करू नको", "करू नका", "नको पाठव", "नको पाठवा",
            "मत भेजो", "मत भेजना", "मत भेजिए", "नहीं भेजना", "मत भेजना अभी"
        )
        if (negative.any { value.contains(it) }) return false

        val positiveEnglishOrRoman = listOf(
            Regex("(?<![a-z])send(?![a-z])"),
            Regex("(?<![a-z])bhej(?:o|o na| do| de)?(?![a-z])"),
            Regex("(?<![a-z])pathav(?: na|un taak|un tak|un de)?(?![a-z])"),
            Regex("(?<![a-z])send kar(?: na)?(?![a-z])")
        )
        if (positiveEnglishOrRoman.any { it.containsMatchIn(value) }) return true

        val positiveIndic = listOf(
            "पाठव", "पाठवा", "पाठवून टाक", "पाठवून दे", "पाठवून द्या",
            "भेजो", "भेजें", "भेज दो", "भेज देना", "भेज दीजिए", "संदेश भेज"
        )
        return positiveIndic.any { value.contains(it) }
    }

    fun requiresConfirmation(intent: AssistantIntent, target: String, text: String): Boolean {
        if (isFinancialOrCredentialAction(target, text)) return true
        return intent in setOf(
            AssistantIntent.CALL_CONTACT, AssistantIntent.CALL_NUMBER,
            AssistantIntent.SEND_SMS, AssistantIntent.SEND_WHATSAPP,
            AssistantIntent.TYPE_TEXT, AssistantIntent.TAP,
            AssistantIntent.INSTALL_APP, AssistantIntent.UNINSTALL_APP,
            AssistantIntent.TOGGLE_SETTING, AssistantIntent.DOWNLOAD
        )
    }
}
