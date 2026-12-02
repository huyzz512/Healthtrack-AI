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
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.healthtrackai.app.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val localStore: ReminderLocalStore,
    private val authRepository: com.healthtrackai.app.feature.auth.AuthRepository,
    private val json: Json,
) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    suspend fun schedule(reminder: ReminderDto) {
        val accountId = authRepository.currentAccountId() ?: return
        localStore.cacheReminder(accountId, reminder)
        schedule(accountId, reminder)
    }

    suspend fun scheduleAllCached() {
        val activeAccountId = authRepository.currentAccountId()
        localStore.cachedAccountIds().forEach { cachedAccountId ->
            val reminders = localStore.cachedReminders(cachedAccountId)
            if (cachedAccountId == activeAccountId) {
                reminders.forEach { schedule(cachedAccountId, it) }
            } else {
                reminders.forEach { cancel(cachedAccountId, it.id) }
            }
        }
    }

    suspend fun onAlarm(accountId: String, reminderId: String) {
        if (authRepository.currentAccountId() != accountId) {
            cancel(accountId, reminderId)
            return
        }
        val reminder = localStore.cachedReminder(accountId, reminderId) ?: return
        schedule(accountId, reminder)
        showNotification(reminder)
    }

    fun cancel(accountId: String, reminderId: String) {
        val pendingIntent = pendingIntent(accountId, reminderId)
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun schedule(accountId: String, reminder: ReminderDto) {
        cancel(accountId, reminder.id)
        val alarm = ReminderScheduleEngine.next(reminder, Instant.now(), json) ?: return
        val pendingIntent = pendingIntent(accountId, reminder.id)
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            alarm.notifyAt.toEpochMilli(),
            pendingIntent,
        )
    }

    private fun pendingIntent(accountId: String, reminderId: String): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction(ACTION_FIRE)
            .setData(Uri.parse("healthtrack://reminder/$accountId/$reminderId"))
            .putExtra(EXTRA_ACCOUNT_ID, accountId)
            .putExtra(EXTRA_REMINDER_ID, reminderId)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun showNotification(reminder: ReminderDto) {
        ensureNotificationChannel()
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
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("HealthTrack AI")
            .setContentText("Bạn có một lời nhắc đã thiết lập.")
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(reminder.id.hashCode(), notification)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Nhắc lịch sức khỏe",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Thông báo nhắc lịch do bạn thiết lập trong ứng dụng."
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_FIRE = "com.healthtrackai.app.reminders.FIRE"
        const val EXTRA_ACCOUNT_ID = "accountId"
        const val EXTRA_REMINDER_ID = "reminderId"
        const val CHANNEL_ID = "healthtrack-reminders"
    }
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
                    scheduler.onAlarm(accountId, reminderId)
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
class ReminderSystemEventReceiver : BroadcastReceiver() {
    @Inject lateinit var scheduler: ReminderScheduler

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in SYSTEM_ACTIONS) return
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

    private companion object {
        val SYSTEM_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
        )
    }
}
