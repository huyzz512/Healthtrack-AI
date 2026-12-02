package com.healthtrackai.app.feature.auth

import com.healthtrackai.app.core.network.contract.ApiDataEnvelope
import java.io.File
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RegistrationContractTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val fixtures: JsonObject
        get() = json.parseToJsonElement(File("../../backend/test/fixtures/auth-contract.json").readText()) as JsonObject

    @Test
    fun `both registration modes decode the shared Backend fixtures`() {
        val required = json.decodeFromJsonElement<ApiDataEnvelope<RegistrationResultDto>>(fixtures.getValue("registrationResponse")).data
        val optional = json.decodeFromJsonElement<ApiDataEnvelope<RegistrationResultDto>>(fixtures.getValue("optionalRegistrationResponse")).data
        assertEquals(true, required.verificationRequired)
        assertEquals("00000000-0000-4000-8000-000000000001", required.challenge?.challengeId)
        assertEquals(RegistrationResultDto(false, null), optional)
    }

    @Test
    fun `missing fields unknown flag and contradictory responses fail closed`() {
        val challenge = (fixtures.getValue("contactVerificationResponse") as JsonObject).getValue("data")
        for (body in listOf(
            "{}", """{"challenge":null}""", """{"verificationRequired":false}""",
            """{"verificationRequired":true,"challenge":null}""",
            """{"verificationRequired":false,"challenge":$challenge}""",
            """{"verificationRequired":"optional","challenge":null}""",
            challenge.toString(),
        )) {
            assertThrows(SerializationException::class.java) { json.decodeFromString<RegistrationResultDto>(body) }
        }
    }

    @Test
    fun `optional result round trip retains the explicit null challenge`() {
        val result = RegistrationResultDto(false, null)
        val encoded = json.encodeToString(RegistrationResultDto.serializer(), result)
        assertEquals(true, encoded.contains("\"challenge\":null"))
        assertEquals(result, json.decodeFromString<RegistrationResultDto>(encoded))
    }
}
