package com.healthtrackai.app.feature.aiassistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class AiProviderStateTest {
    @Test fun capabilityIdentifierControlsReadinessInsteadOfPolicyDisplayName() {
        val options = Json.parseToJsonElement("""
            {"capabilities":{"provider":"openai","realProviderConfigured":true,"model":"configured-model"},
             "policies":{"provider":{"provider":"OpenAI","model":"policy-model"}}}
        """).jsonObject
        val state = aiProviderState(options)
        assertEquals("openai", state.provider)
        assertEquals("configured-model", state.model)
        assertTrue(state.ready)
    }

    @Test fun disabledRealProviderAndUnknownProvidersStayUnavailable() {
        val disabled = Json.parseToJsonElement("""
            {"capabilities":{"provider":"openai","realProviderConfigured":false}}
        """).jsonObject
        assertFalse(aiProviderState(disabled).ready)
        assertEquals("unknown", aiProviderState(null).provider)
        assertFalse(aiProviderState(null).ready)
        val unknown = Json.parseToJsonElement("""
            {"capabilities":{"provider":"future","realProviderConfigured":true}}
        """).jsonObject
        assertFalse(aiProviderState(unknown).ready)
    }
}
