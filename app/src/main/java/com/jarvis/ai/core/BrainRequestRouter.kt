package com.jarvis.ai.core

/**
 * Deterministic request router shared by chat and voice turns.
 * It coordinates existing capabilities; it never executes device actions.
 */
data class BrainRequestRoute(
    val language: String,
    val needsLiveSearch: Boolean,
    val needsMemoryRecall: Boolean,
    val needsMultiStepPlan: Boolean,
    val hasImageContext: Boolean,
    val financialOrCredentialRisk: Boolean,
    val relevantDomains: List<String>
)

object BrainRequestRouter {
    fun route(prompt: String, hasImage: Boolean = false): BrainRequestRoute {
        val text = prompt.trim()
        val normalized = text.lowercase()
        val financialRisk = AssistantPolicy.isFinancialOrCredentialAction("", text)
        val planningHints = listOf(
            "plan", "steps", "schedule", "organize", "complete this", "do this",
            "करून दे", "करायचे आहे", "काम सुरू", "योजना", "प्लॅन", "स्टेप्स",
            "karun de", "kam suru", "plan banav", "ekatra"
        )
        val memoryHints = listOf(
            "remember", "last time", "previous", "what did i say", "my preference",
            "आधी सांगितले", "मागच्या वेळी", "लक्षात ठेव", "आठवते", "आपण ठरवले",
            "adhich", "magchya veli", "lakshat thev", "aapan tharavle"
        )
        val language = when {
            Regex("[\\u0900-\\u097F]").containsMatchIn(text) &&
                listOf("है", "करो", "बताओ", "मुझे").any(text::contains) -> "Hindi"
            Regex("[\\u0900-\\u097F]").containsMatchIn(text) -> "Marathi"
            Regex("(?i)\\b(mala|majha|majhi|sang|kar|aahe|nahi|kay|kasa|kashi|thik)\\b").containsMatchIn(text) -> "Marathi"
            else -> "English-or-mixed"
        }
        return BrainRequestRoute(
            language = language,
            needsLiveSearch = AssistantPlanner.requiresGroundedSearch(text),
            needsMemoryRecall = memoryHints.any(normalized::contains),
            needsMultiStepPlan = planningHints.any(normalized::contains) || text.length > 500,
            hasImageContext = hasImage,
            financialOrCredentialRisk = financialRisk,
            relevantDomains = AssistantPlanner.knowledgeDomainHints(text)
        )
    }
}
