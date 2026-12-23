package com.healthtrackai.app.feature.reminders

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate

/**
 * Local-only adaptive reminder state (zero additional database tables):
 * - Busy/Rest Day mode: mutes non-medication reminder nudges for today without altering server schedules.
 * - Snooze habit tracker: detects reminders snoozed >= 3 times and suggests shifting their schedule.
 */
object AdaptiveReminderPreferences {
    private const val PREFS_NAME = "healthtrack_adaptive_reminders"
    private const val KEY_BUSY_DATE = "busy_rest_day_date"
    private const val KEY_SNOOZE_PREFIX = "snooze_count_"
    const val SNOOZE_SUGGESTION_THRESHOLD = 3

    fun isBusyDayActive(context: Context, today: LocalDate = LocalDate.now()): Boolean {
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BUSY_DATE, null)
        return stored == today.toString()
    }

    fun setBusyDayActive(context: Context, enabled: Boolean, today: LocalDate = LocalDate.now()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            if (enabled) putString(KEY_BUSY_DATE, today.toString())
            else remove(KEY_BUSY_DATE)
        }
    }

    fun recordSnooze(context: Context, reminderId: String): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = KEY_SNOOZE_PREFIX + reminderId
        val next = prefs.getInt(key, 0) + 1
        prefs.edit { putInt(key, next) }
        return next
    }

    fun snoozeCount(context: Context, reminderId: String): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_SNOOZE_PREFIX + reminderId, 0)

    fun resetSnoozeCount(context: Context, reminderId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            remove(KEY_SNOOZE_PREFIX + reminderId)
        }
    }

    fun shouldSuggestReschedule(snoozeCount: Int): Boolean = snoozeCount >= SNOOZE_SUGGESTION_THRESHOLD
}
