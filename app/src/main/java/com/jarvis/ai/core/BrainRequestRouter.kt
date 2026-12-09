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
            "करून दे", "करायचे आहे", "काम सुरू", "काम चालू", "पुढचे काम",
            "पुढचं काम", "लगेच काम", "योजना", "प्लॅन", "स्टेप्स",
            "karun de", "kam suru", "kam chalu", "pudhche kam",
            "pudhc kam", "plan banav", "ekatra", "kame chalu", "kaam chalu",
            "kame suru", "kaam suru", "kam chalu thev", "kaam chalu thev",
            "kar na mg", "lagech kam chalu", "lagech kaam chalu"
        )
        val memoryHints = listOf(
            "remember", "last time", "previous", "what did i say", "my preference",
            "what did we decide", "what we decided", "we discussed", "last conversation",
            "you told me", "i told you", "do you remember", "earlier we",
            "आधी सांगितले", "मागच्या वेळी", "लक्षात ठेव", "आठवते", "आपण ठरवले",
            "आपण काय ठरवले", "मागच्या संभाषणात", "मी आधी सांगितले",
            "adhich", "magchya veli", "lakshat thev", "aapan tharavle",
            "apan kay tharavla", "apan tharavle hote", "mi tula sangitle hote",
            "kal apan kay tharavla", "adhi kay sangitle",
            "apan adhi kay bollo", "aapan adhi kay bollo", "apan kay bollo hota",
            "aapan kay bollo hota", "magchya veli kay tharavla", "magchya veli kay bollo",
            "kal apan kay bollo", "adhi apan kay tharavla", "adhi apan kay bollo",
            "mag apan kay tharavla", "mag apan kay bollo"
        )
        val devanagari = Regex("[\\u0900-\\u097F]").containsMatchIn(text)
        val hindiScriptHints = listOf("है", "करो", "बताओ", "मुझे", "मेरा", "मेरी", "कहाँ", "कैसे", "नहीं", "चाहिए", "आप")
        val marathiScriptHints = listOf("आहे", "कर", "सांग", "मला", "माझा", "माझी", "कुठे", "कसे", "नाही", "पाहिजे", "तुम्ही")
        // Shared Roman words such as "nahi", "kya/kay" and "kar" are
        // excluded from language voting; distinctive words decide.
        val hindiRoman = Regex("""(?i)\b(mujhe|mera|meri|batao|bataiye|karo|hai|kahan|kaise|chahiye|aap|tumhara|tumhari|kyun)\b""")
        val marathiRoman = Regex("""(?i)\b(mala|majha|majhi|majhe|sang|aahe|ahe|kasa|kashi|kuthe|pahije|tumhi|tumhala|kaay|lagech|pudhche|pudhcha|pudhil)\b""")
        val hindiRomanMatch = hindiRoman.containsMatchIn(text)
        val marathiRomanMatch = marathiRoman.containsMatchIn(text)
        // Common conversational Roman-Marathi phrases may omit pronouns.
        val marathiRomanPhrase = Regex(
            """(?i)\b(thik ahe|thik aahe|barobar ahe|kar na|karun taak|pudhe kam|pudhche kam|pudhcha kam|pudhil kam|lagech kar|lagech chalu|kam chalu|kaam chalu|kam suru|kaam suru|atta kar|ata kar|atta sang|ata sang)\b"""
        ).containsMatchIn(text)
        val language = when {
            devanagari && hindiScriptHints.any(text::contains) -> "Hindi"
            devanagari && marathiScriptHints.any(text::contains) -> "Marathi"
            devanagari -> "Marathi"
            hindiRomanMatch && !marathiRomanMatch -> "Hindi"
            (marathiRomanMatch || marathiRomanPhrase) && !hindiRomanMatch -> "Marathi"
            marathiRomanPhrase && hindiRomanMatch -> "Marathi"
            hindiRomanMatch && marathiRomanMatch -> {
                val hindiCount = hindiRoman.findAll(text).count()
                val marathiCount = marathiRoman.findAll(text).count()
                if (hindiCount > marathiCount) "Hindi" else "Marathi"
            }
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
