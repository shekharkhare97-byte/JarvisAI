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

    /** Explicit send intent is required before a WhatsApp Send control may be tapped. */
    fun explicitlyRequestsSend(userGoal: String): Boolean {
        val value = userGoal.lowercase().trim()
        val refusal = listOf(
            "don't send", "do not send", "not send", "never send",
            "पाठवू नको", "पाठवू नका", "पाठवायचा नाही", "मत भेजो", "मत भेजना",
            "भेजना मत", "भेजना नहीं"
        )
        if (refusal.any { value.contains(it) }) return false
        return listOf(
            Regex("(?<![a-z])send(?![a-z])"),
            Regex("(?<![a-z])bhej(?![a-z])"),
            Regex("(?<![a-z])pathav(?![a-z])"),
            "पाठव", "पाठवा", "भेजो", "भेजें", "भेज देना", "संदेश भेज"
        ).any { token ->
            when (token) {
                is Regex -> token.containsMatchIn(value)
                is String -> value.contains(token)
                else -> false
            }
        }
    }

    /** Require a clear positive send command before tapping a messaging Send control. */
    fun explicitlyRequestsSend(userGoal: String): Boolean {
        val value = userGoal.lowercase().trim()
        val negative = listOf("don't send", "do not send", "never send", "पाठवू नको", "पाठवू नका", "मत भेजो", "मत भेजना")
        if (negative.any { value.contains(it) }) return false
        return Regex("(?<![a-z])send(?![a-z])").containsMatchIn(value) ||
            Regex("(?<![a-z])bhej(?![a-z])").containsMatchIn(value) ||
            Regex("(?<![a-z])pathav(?![a-z])").containsMatchIn(value) ||
            listOf("पाठव", "पाठवा", "भेजो", "भेजें", "संदेश भेज").any { value.contains(it) }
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
