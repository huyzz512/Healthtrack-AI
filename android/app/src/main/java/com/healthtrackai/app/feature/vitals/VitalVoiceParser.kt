package com.healthtrackai.app.feature.vitals

data class ParsedVoiceVitals(
    val systolic: String? = null,
    val diastolic: String? = null,
    val heartRate: String? = null,
    val spo2: String? = null,
) {
    val hasAnyValue: Boolean
        get() = systolic != null || diastolic != null || heartRate != null || spo2 != null
}

/**
 * Extracts blood pressure, heart rate, and SpO2 numbers from Vietnamese/English voice dictation
 * so users can review and confirm them inside the Vitals form instead of typing manually.
 */
fun parseVoiceVitalsInput(spokenText: String): ParsedVoiceVitals {
    val normalized = spokenText.lowercase().replace(',', '.')
    var systolic: String? = null
    var diastolic: String? = null
    var heartRate: String? = null
    var spo2: String? = null

    val bpRegex = Regex("(?:huyết áp|huyet ap|bp)?\\s*(\\d{2,3})\\s*(?:/|trên|tren)\\s*(\\d{2,3})")
    bpRegex.find(normalized)?.let { match ->
        val sys = match.groupValues[1].toIntOrNull()
        val dia = match.groupValues[2].toIntOrNull()
        if (sys != null && sys in 60..260 && dia != null && dia in 30..180) {
            systolic = sys.toString()
            diastolic = dia.toString()
        }
    }

    val hrRegex = Regex("(?:nhịp tim|nhip tim|mạch|mach|heart rate|hr)\\s*(?:là|la|:)?\\s*(\\d{2,3})")
    hrRegex.find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 30..240 }?.let {
        heartRate = it.toString()
    }

    val spo2Regex = Regex("(?:spo2|sp o2|oxy|ô xy|oxy máu|oxy mau)\\s*(?:là|la|:)?\\s*(\\d{2,3}(?:\\.\\d)?)")
    spo2Regex.find(normalized)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 50.0..100.0 }?.let {
        spo2 = if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
    }

    return ParsedVoiceVitals(
        systolic = systolic,
        diastolic = diastolic,
        heartRate = heartRate,
        spo2 = spo2,
    )
}
