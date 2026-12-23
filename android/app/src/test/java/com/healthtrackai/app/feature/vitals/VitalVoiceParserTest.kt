package com.healthtrackai.app.feature.vitals

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VitalVoiceParserTest {
    @Test
    fun `extracts systolic, diastolic, heart rate, and SpO2 from Vietnamese voice dictation`() {
        val parsed = parseVoiceVitalsInput("Huyết áp 128 trên 84 nhịp tim 76 SpO2 98")
        assertTrue(parsed.hasAnyValue)
        assertEquals("128", parsed.systolic)
        assertEquals("84", parsed.diastolic)
        assertEquals("76", parsed.heartRate)
        assertEquals("98", parsed.spo2)
    }

    @Test
    fun `ignores out-of-range numbers and handles unrelated text safely`() {
        val empty = parseVoiceVitalsInput("Xin chào hôm nay trời đẹp")
        assertFalse(empty.hasAnyValue)
        assertNull(empty.systolic)

        val partial = parseVoiceVitalsInput("Mạch là 68 và oxy máu 97.5")
        assertNull(partial.systolic)
        assertEquals("68", partial.heartRate)
        assertEquals("97.5", partial.spo2)
    }
}
