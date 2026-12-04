package com.healthtrackai.app.feature.reminders

internal data class ReminderAccountPlan(
    val accountId: String,
    val schedule: Boolean,
)

internal object ReminderSchedulingPolicy {
    private val exactAlarmTypes = setOf("MEDICATION", "APPOINTMENT")
    private val rescheduleActions = setOf(
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.MY_PACKAGE_REPLACED",
        "android.intent.action.TIMEZONE_CHANGED",
        "android.intent.action.TIME_SET",
        "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
    )

    fun usesExactAlarm(type: String, exactAlarmAccess: Boolean): Boolean =
        type in exactAlarmTypes && exactAlarmAccess

    fun accountPlans(cachedAccountIds: Iterable<String>, activeAccountId: String?): List<ReminderAccountPlan> =
        cachedAccountIds.map { ReminderAccountPlan(it, it == activeAccountId) }

    fun shouldReschedule(action: String?): Boolean = action in rescheduleActions
}
