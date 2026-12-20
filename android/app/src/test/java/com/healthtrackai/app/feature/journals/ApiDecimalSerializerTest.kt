package com.healthtrackai.app.feature.journals

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

@Serializable
private data class DecimalBox(
    @Serializable(with = ApiDecimalSerializer::class)
    val amount: BigDecimal,
)

class ApiDecimalSerializerTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `serializes and deserializes exact JSON decimal numbers`() {
        val encoded = json.encodeToString(DecimalBox(BigDecimal("125.75")))
        assertEquals("""{"amount":125.75}""", encoded)

        val decoded = json.decodeFromString<DecimalBox>("""{"amount":340.50}""")
        assertEquals(0, BigDecimal("340.50").compareTo(decoded.amount))
    }

    @Test
    fun `rejects quoted JSON strings to enforce contract number typing`() {
        try {
            json.decodeFromString<DecimalBox>("""{"amount":"125.75"}""")
            fail("Expected SerializationException for string decimal")
        } catch (_: SerializationException) {
            // Expected
        }
    }
}
