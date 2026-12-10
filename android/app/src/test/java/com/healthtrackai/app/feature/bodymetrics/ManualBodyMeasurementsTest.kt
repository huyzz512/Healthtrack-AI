package com.healthtrackai.app.feature.bodymetrics

import org.junit.Assert.*
import org.junit.Test

class ManualBodyMeasurementsTest {
    @Test fun currentBodyUsesOneManualRecordWithoutSynthesizingNullableFieldsOrBmi() {
        val manual = bodyMetric().copy(heightCm = null, weightKg = 65.25, bmi = null)
        assertSame(manual, manual.manualBodyRecord())
        assertNull(manual.manualBodyRecord()?.heightCm)
        assertNull(manual.manualBodyRecord()?.bmi)
        assertNull(manual.copy(sourceType = "HEALTH_CONNECT").manualBodyRecord())
        assertNull((null as BodyMetricDto?).manualBodyRecord())
    }
    @Test fun allCurrentViewsAndEditorPreserveTwoDecimalManualPrecision() {
        assertEquals("65,25", bodyMeasurementNumber(65.25))
        assertEquals("171,5", bodyMeasurementNumber(171.5))
        assertEquals("65.25", bodyMeasurementInput(65.25))
        assertEquals("171.5", bodyMeasurementInput(171.5))
        assertEquals("", bodyMeasurementInput(null))
        assertEquals("—", bodyMeasurementNumber(Double.NaN))
    }
}
