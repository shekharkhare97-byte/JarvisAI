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

    fun isFinancialOrCredentialAction(target: String, text: String): Boolean {
        val value = "$target $text".lowercase()
        return financialTerms.any(value::contains)
    }

    fun isAllowed(command: AssistantCommand): Boolean {
        if (isFinancialOrCredentialAction(command.target, command.text)) return false
        return command.intent != AssistantIntent.UNKNOWN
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
