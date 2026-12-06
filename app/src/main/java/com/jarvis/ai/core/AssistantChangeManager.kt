package com.jarvis.ai.core

import android.content.Context
import java.util.UUID

/**
 * Safe preference changes proposed by the assistant and applied only after explicit approval.
 * This is not an unrestricted self-modifying-code mechanism.
 */
class AssistantChangeManager(context: Context) {
    enum class Setting(val key: String) {
        VOICE_LANGUAGE("voice_language"),
        RESPONSE_STYLE("response_style"),
        WAKE_PHRASE("wake_phrase"),
        MEMORY_ENABLED("memory_enabled"),
        HANDS_FREE_ENABLED("hands_free_enabled"),
        UI_ANIMATION("ui_animation")
    }

    data class Proposal(
        val id: String,
        val setting: Setting,
        val value: String,
        val explanation: String
    )

    private val prefs = context.applicationContext.getSharedPreferences(
        "jarvis_user_preferences", Context.MODE_PRIVATE
    )
    private val pending = LinkedHashMap<String, Proposal>()

    @Synchronized
    fun propose(setting: Setting, value: String, explanation: String): Proposal? {
        val normalized = validate(setting, value) ?: return null
        val proposal = Proposal(UUID.randomUUID().toString(), setting, normalized, explanation.take(300))
        pending[proposal.id] = proposal
        return proposal
    }

    @Synchronized
    fun approve(proposalId: String): Boolean {
        val proposal = pending.remove(proposalId) ?: return false
        return prefs.edit().putString(proposal.setting.key, proposal.value).commit()
    }

    @Synchronized
    fun reject(proposalId: String): Boolean = pending.remove(proposalId) != null

    fun current(setting: Setting, defaultValue: String = ""): String =
        prefs.getString(setting.key, defaultValue) ?: defaultValue

    private fun validate(setting: Setting, value: String): String? {
        val v = value.trim().take(120)
        if (v.isBlank()) return null
        return when (setting) {
            Setting.VOICE_LANGUAGE -> v.takeIf { it in setOf("mr-IN", "hi-IN", "en-IN") }
            Setting.RESPONSE_STYLE -> v.takeIf { it in setOf("natural", "concise", "detailed") }
            Setting.WAKE_PHRASE -> v.takeIf { it.length in 3..40 && it.none { ch -> ch.isISOControl() } }
            Setting.MEMORY_ENABLED, Setting.HANDS_FREE_ENABLED, Setting.UI_ANIMATION ->
                v.lowercase().takeIf { it == "true" || it == "false" }
        }
    }
}
