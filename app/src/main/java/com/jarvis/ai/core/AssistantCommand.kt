package com.jarvis.ai.core

import org.json.JSONObject

enum class AssistantIntent {
    CHAT, OPEN_APP, CALL_CONTACT, CALL_NUMBER, SEND_SMS, SEND_WHATSAPP,
    TYPE_TEXT, TAP, SCROLL, BACK, HOME, OPEN_SETTINGS, TAKE_PHOTO,
    READ_NOTIFICATIONS, DEVICE_STATUS, SET_ALARM, SET_TIMER,
    DOWNLOAD, INSTALL_APP, UNINSTALL_APP, TOGGLE_SETTING, UNKNOWN
}

data class AssistantCommand(
    val intent: AssistantIntent,
    val target: String = "",
    val text: String = "",
    val language: String = "",
    val needsConfirmation: Boolean = false,
    val explanation: String = ""
) {
    companion object {
        private val allowed = AssistantIntent.entries.associateBy { it.name.lowercase() }

        fun fromModelJson(raw: String): AssistantCommand {
            val cleaned = raw.trim()
                .removePrefix("```json").removePrefix("```")
                .removeSuffix("```").trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return AssistantCommand(AssistantIntent.CHAT, text = raw)
            return try {
                val obj = JSONObject(cleaned.substring(start, end + 1))
                val name = obj.optString("intent", "chat").lowercase()
                val intent = allowed[name] ?: AssistantIntent.UNKNOWN
                val target = obj.optString("target", "").take(180)
                val text = obj.optString("text", "").take(2000)
                val language = obj.optString("language", "").take(12)
                val explanation = obj.optString("explanation", "").take(300)
                AssistantCommand(
                    intent = intent,
                    target = target,
                    text = text,
                    language = language,
                    needsConfirmation = AssistantPolicy.requiresConfirmation(intent, target, text),
                    explanation = explanation
                )
            } catch (_: Exception) {
                AssistantCommand(AssistantIntent.CHAT, text = raw)
            }
        }
    }
}
