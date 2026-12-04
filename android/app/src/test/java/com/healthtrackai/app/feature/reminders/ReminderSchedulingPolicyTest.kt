package com.healthtrackai.app.feature.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderSchedulingPolicyTest {
    @Test
    fun exactAlarmsAreReservedForMedicationAndAppointmentsWhenGranted() {
        assertTrue(ReminderSchedulingPolicy.usesExactAlarm("MEDICATION", true))
        assertTrue(ReminderSchedulingPolicy.usesExactAlarm("APPOINTMENT", true))
        assertFalse(ReminderSchedulingPolicy.usesExactAlarm("MEDICATION", false))
        assertFalse(ReminderSchedulingPolicy.usesExactAlarm("APPOINTMENT", false))
        assertFalse(ReminderSchedulingPolicy.usesExactAlarm("WATER", true))
        assertFalse(ReminderSchedulingPolicy.usesExactAlarm("SLEEP", true))
    }

    @Test
    fun onlyTheActiveAccountKeepsItsCachedAlarms() {
        assertEquals(
            listOf(ReminderAccountPlan("account-a", false), ReminderAccountPlan("account-b", true)),
            ReminderSchedulingPolicy.accountPlans(listOf("account-a", "account-b"), "account-b"),
        )
        assertEquals(
            listOf(ReminderAccountPlan("account-a", false)),
            ReminderSchedulingPolicy.accountPlans(listOf("account-a"), null),
        )
    }

    @Test
    fun rebootTimezoneAndExactAlarmGrantTriggerReconciliation() {
        listOf(
            "android.intent.action.BOOT_COMPLETED",
            "android.intent.action.MY_PACKAGE_REPLACED",
            "android.intent.action.TIMEZONE_CHANGED",
            "android.intent.action.TIME_SET",
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        ).forEach { assertTrue(ReminderSchedulingPolicy.shouldReschedule(it)) }
        assertFalse(ReminderSchedulingPolicy.shouldReschedule("com.example.UNRELATED"))
    }
}
