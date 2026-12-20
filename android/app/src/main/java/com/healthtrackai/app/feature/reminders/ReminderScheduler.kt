package com.healthtrackai.app.feature.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.healthtrackai.app.MainActivity
import com.healthtrackai.app.R
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val localStore: ReminderLocalStore,
    private val authRepository: com.healthtrackai.app.feature.auth.AuthRepository,
    private val remindersRepository: RemindersRepository,
    private val notificationPreferences: ReminderNotificationPreferences,
    private val json: Json,
) : ReminderScheduling {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExactAlarms(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    override suspend fun schedule(reminder: ReminderDto) {
        val accountId = authRepository.currentAccountId() ?: return
        localStore.cacheReminder(accountId, reminder)
        schedule(accountId, reminder)
    }

    override suspend fun scheduleAllCached() {
        val activeAccountId = authRepository.cachedAccountId()
        ReminderSchedulingPolicy.accountPlans(localStore.cachedAccountIds(), activeAccountId).forEach { plan ->
            val reminders = localStore.cachedReminders(plan.accountId)
            if (plan.schedule) {
                reminders.forEach { schedule(plan.accountId, it) }
            } else {
                reminders.forEach { cancel(plan.accountId, it.id) }
            }
        }
    }

    suspend fun onAlarm(accountId: String, reminderId: String, scheduledAt: Instant?, reminderVersion: Int?) {
        if (authRepository.cachedAccountId() != accountId) {
            cancel(accountId, reminderId)
            return
        }
        val reminder = localStore.cachedReminder(accountId, reminderId) ?: return
        schedule(accountId, reminder)
        showNotification(reminder, accountId, scheduledAt, reminderVersion)
    }

    override fun cancel(accountId: String, reminderId: String) {
        val pendingIntent = pendingIntent(accountId, reminderId)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
        context.getSystemService(NotificationManager::class.java).cancel(reminderId.hashCode())
    }

    private fun schedule(accountId: String, reminder: ReminderDto) {
        cancel(accountId, reminder.id)
        val alarm = ReminderScheduleEngine.next(reminder, Instant.now(), json) ?: return
        val pendingIntent = pendingIntent(accountId, reminder.id, alarm.dueAt, reminder.version)
        val exactAllowed = ReminderSchedulingPolicy.usesExactAlarm(reminder.type, canScheduleExactAlarms())
        try {
            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.notifyAt.toEpochMilli(), pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.notifyAt.toEpochMilli(), pendingIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.notifyAt.toEpochMilli(), pendingIntent)
        }
    }

    private fun pendingIntent(
        accountId: String,
        reminderId: String,
        scheduledAt: Instant? = null,
        reminderVersion: Int? = null,
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction(ACTION_FIRE)
            .setData("healthtrack://reminder/$accountId/$reminderId".toUri())
            .putExtra(EXTRA_ACCOUNT_ID, accountId)
            .putExtra(EXTRA_REMINDER_ID, reminderId)
        scheduledAt?.let { intent.putExtra(EXTRA_SCHEDULED_AT, it.toString()) }
        reminderVersion?.let { intent.putExtra(EXTRA_REMINDER_VERSION, it) }
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private suspend fun showNotification(
        reminder: ReminderDto,
        accountId: String,
        scheduledAt: Instant?,
        reminderVersion: Int?,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, MainActivity::class.java)
        val contentIntent = PendingIntent.getActivity(
            context,
            reminder.id.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val typeLabel = context.getString(when (reminder.type) {
            "WATER" -> R.string.reminder_type_water
            "MEDICATION" -> R.string.reminder_type_medication
            "APPOINTMENT" -> R.string.reminder_type_appointment
            "SLEEP" -> R.string.reminder_type_sleep
            else -> R.string.reminder_type_generic
        })
        val showDetails = try {
            notificationPreferences.showDetails.first()
        } catch (_: IOException) {
            false
        }
        val vibrate = runCatching { notificationPreferences.vibrationEnabled(accountId, reminder.id) }.getOrDefault(true)
        ensureNotificationChannel(vibrate)
        val notificationBuilder = Notification.Builder(context, channelId(vibrate))
            .setSmallIcon(R.drawable.ic_stat_healthtrack)
            .setContentTitle(context.getString(R.string.notification_title))
            .setContentText(if (showDetails) "$typeLabel · ${reminder.title}" else typeLabel)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
        if (reminder.type in ACTIONABLE_TYPES &&
            scheduledAt != null && reminderVersion != null && !scheduledAt.isAfter(Instant.now())
        ) {
            notificationBuilder.addAction(actionFor(accountId, reminder, scheduledAt, reminderVersion, "COMPLETED"))
            notificationBuilder.addAction(actionFor(accountId, reminder, scheduledAt, reminderVersion, "SKIPPED"))
        }
        context.getSystemService(NotificationManager::class.java)
            .notify(reminder.id.hashCode(), notificationBuilder.build())
    }

    private fun actionFor(
        accountId: String,
        reminder: ReminderDto,
        scheduledAt: Instant,
        reminderVersion: Int,
        status: String,
    ): Notification.Action {
        val intent = Intent(context, ReminderNotificationActionReceiver::class.java)
            .setAction(ACTION_REPORT)
            .setData("healthtrack://reminder-action/$accountId/${reminder.id}/${scheduledAt.toEpochMilli()}/$status".toUri())
            .putExtra(EXTRA_ACCOUNT_ID, accountId)
            .putExtra(EXTRA_REMINDER_ID, reminder.id)
            .putExtra(EXTRA_SCHEDULED_AT, scheduledAt.toString())
            .putExtra(EXTRA_REMINDER_VERSION, reminderVersion)
            .putExtra(EXTRA_OCCURRENCE_STATUS, status)
        val pending = PendingIntent.getBroadcast(
            context,
            (reminder.id.hashCode() * 31 + status.hashCode()),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val label = if (status == "COMPLETED") R.string.reminder_action_completed else R.string.reminder_action_skipped
        return Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_stat_healthtrack),
            context.getString(label),
            pending,
        ).build()
    }

    private fun ensureNotificationChannel(vibrate: Boolean) {
        val nameRes = if (vibrate) R.string.notification_channel_name else R.string.notification_channel_silent_name
        val importance = if (vibrate) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW
        val channel = NotificationChannel(
            channelId(vibrate),
            context.getString(nameRes),
            importance,
        ).apply {
            description = context.getString(R.string.notification_channel_description)
            enableVibration(vibrate)
            if (!vibrate) setSound(null, null)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun channelId(vibrate: Boolean): String = if (vibrate) CHANNEL_ID else SILENT_CHANNEL_ID

    companion object {
        const val ACTION_FIRE = "com.healthtrackai.app.reminders.FIRE"
        const val EXTRA_ACCOUNT_ID = "accountId"
        const val EXTRA_REMINDER_ID = "reminderId"
        const val EXTRA_SCHEDULED_AT = "scheduledAt"
        const val EXTRA_REMINDER_VERSION = "reminderVersion"
        const val EXTRA_OCCURRENCE_STATUS = "occurrenceStatus"
        const val CHANNEL_ID = "healthtrack-reminders"
        const val SILENT_CHANNEL_ID = "healthtrack-reminders-silent"
        const val ACTION_REPORT = "com.healthtrackai.app.reminders.REPORT_OCCURRENCE"
        private val ACTIONABLE_TYPES = setOf("MEDICATION", "APPOINTMENT")
    }
}

interface ReminderScheduling {
    suspend fun schedule(reminder: ReminderDto)
    suspend fun scheduleAllCached()
    fun cancel(accountId: String, reminderId: String)
}

@AndroidEntryPoint
class ReminderAlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: ReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_FIRE) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val accountId = intent.getStringExtra(ReminderScheduler.EXTRA_ACCOUNT_ID)
                val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_ID)
                if (!accountId.isNullOrBlank() && !reminderId.isNullOrBlank()) {
                    scheduler.onAlarm(
                        accountId,
                        reminderId,
                        intent.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_AT)?.let(Instant::parse),
                        intent.takeIf { it.hasExtra(ReminderScheduler.EXTRA_REMINDER_VERSION) }
                            ?.getIntExtra(ReminderScheduler.EXTRA_REMINDER_VERSION, 0),
                    )
                }
            } catch (failure: com.healthtrackai.app.feature.reminders.ReminderScheduleException) {
                android.util.Log.e("HealthTrackReminder", "Stored schedule could not be evaluated.")
            } catch (failure: com.healthtrackai.app.feature.reminders.RemindersFailure) {
                android.util.Log.e("HealthTrackReminder", "Stored reminder data is unavailable: ${failure.code}.")
            } catch (failure: com.healthtrackai.app.feature.auth.AuthFailure) {
                android.util.Log.e("HealthTrackReminder", "Account session is unavailable: ${failure.code}.")
            } finally {
                pendingResult.finish()
            }
        }
    }
}

@AndroidEntryPoint
class ReminderNotificationActionReceiver : BroadcastReceiver() {
    @Inject lateinit var authRepository: com.healthtrackai.app.feature.auth.AuthRepository
    @Inject lateinit var remindersRepository: RemindersRepository

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_REPORT) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val accountId = intent.getStringExtra(ReminderScheduler.EXTRA_ACCOUNT_ID)
                val reminderId = intent.getStringExtra(ReminderScheduler.EXTRA_REMINDER_ID)
                val scheduledAt = intent.getStringExtra(ReminderScheduler.EXTRA_SCHEDULED_AT)?.let(Instant::parse)
                val version = intent.takeIf { it.hasExtra(ReminderScheduler.EXTRA_REMINDER_VERSION) }
                    ?.getIntExtra(ReminderScheduler.EXTRA_REMINDER_VERSION, 0)
                val status = intent.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_STATUS)
                val actedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS)
                if (!accountId.isNullOrBlank() && !reminderId.isNullOrBlank() && scheduledAt != null &&
                    version != null && version > 0 && (status == "COMPLETED" || status == "SKIPPED") &&
                    !scheduledAt.isAfter(actedAt) && authRepository.currentAccountId() == accountId
                ) {
                    context.getSystemService(NotificationManager::class.java).cancel(reminderId.hashCode())
                    remindersRepository.reportOccurrence(
                        reminderId,
                        OccurrenceReportRequest(version, scheduledAt.toString(), status, actedAt.toString()),
                    )
                }
            } catch (failure: RemindersFailure) {
                android.util.Log.i("HealthTrackReminder", "Notification action retained or rejected: ${failure.code}.")
            } catch (failure: com.healthtrackai.app.feature.auth.AuthFailure) {
                android.util.Log.i("HealthTrackReminder", "Notification action deferred: ${failure.code}.")
            } finally {
                pendingResult.finish()
            }
        }
    }
}

@AndroidEntryPoint
class ReminderSystemEventReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: ReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (!ReminderSchedulingPolicy.shouldReschedule(intent.action)) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                scheduler.scheduleAllCached()
            } catch (failure: com.healthtrackai.app.feature.reminders.ReminderScheduleException) {
                android.util.Log.e("HealthTrackReminder", "Stored schedule could not be evaluated.")
            } catch (failure: com.healthtrackai.app.feature.reminders.RemindersFailure) {
                android.util.Log.e("HealthTrackReminder", "Stored reminder data is unavailable: ${failure.code}.")
            } catch (failure: com.healthtrackai.app.feature.auth.AuthFailure) {
                android.util.Log.e("HealthTrackReminder", "Account session is unavailable: ${failure.code}.")
            } finally {
                pendingResult.finish()
            }
        }
    }

}
