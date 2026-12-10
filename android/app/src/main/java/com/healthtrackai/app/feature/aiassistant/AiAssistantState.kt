package com.healthtrackai.app.feature.aiassistant

import com.healthtrackai.app.feature.healthdata.array
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

data class AiUiState(
    val loading: Boolean = true,
    val sending: Boolean = false,
    val options: JsonObject? = null,
    val consents: List<JsonObject> = emptyList(),
    val mode: String = "GENERAL",
    val prompt: String = "",
    val preview: JsonObject? = null,
    val answer: String? = null,
    val error: String? = null,
    val savedConversationId: String? = null,
    val savedConversationVersion: Int? = null,
    val useSavedHistory: Boolean = false,
    val includePriorMessages: Boolean = false,
    val sections: Set<String> = setOf("NUTRITION", "MOOD"),
    val goals: List<JsonObject> = emptyList(),
    val goalIds: Set<String> = emptySet(),
    val insight: JsonObject? = null,
    val insightDays: Int = 7,
    val briefingText: String? = null,
    val briefingAsOf: String? = null,
    val messages: List<AiChatMessage> = emptyList(),
)

data class AiChatMessage(val id: String, val text: String, val fromUser: Boolean)

internal fun List<AiChatMessage>.withMessage(message: AiChatMessage): List<AiChatMessage> =
    (filterNot { it.id == message.id } + message).takeLast(20)

internal val AiUiState.contextConsent: JsonObject?
    get() = consents.firstOrNull {
        it["type"]?.jsonPrimitive?.contentOrNull == "AI_HEALTH_CONTEXT"
    }

internal fun AiUiState.hasContextConsent(): Boolean {
    val consent = contextConsent ?: return false
    if (consent["effective"]?.jsonPrimitive?.booleanOrNull != true || sections.isEmpty()) return false
    return sections.all { section ->
        consent.array("allowedSections").any { it.jsonPrimitive.content == section }
    }
}

internal fun AiUiState.canSend(): Boolean {
    if (loading || sending || options == null || prompt.isBlank()) return false
    return mode == "GENERAL" || (preview != null && hasContextConsent())
}
