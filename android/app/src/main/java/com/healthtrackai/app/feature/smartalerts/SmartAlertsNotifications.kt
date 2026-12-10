package com.healthtrackai.app.feature.smartalerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.healthtrackai.app.MainActivity
import com.healthtrackai.app.R
import java.time.Duration
import java.time.Instant

internal fun postEligibleSmartAlertNotification(
    context: Context,
    accountId: String,
    alert: SmartAlertDto,
    now: Instant = Instant.now(),
) {
    if (alert.status != "ACTIVE" || alert.validity != "VALID" || !alert.referenceOnly ||
        alert.notificationEligibleAt == null || alert.evidence == null
    ) return cancel(context, alert.id)
    val eligibleAt = runCatching { Instant.parse(alert.notificationEligibleAt) }.getOrNull()
        ?: return cancel(context, alert.id)
    if (eligibleAt.isAfter(now.plusSeconds(60))) return cancel(context, alert.id)
    val measuredAt = runCatching { Instant.parse(alert.evidence.measuredAt) }.getOrNull()
        ?: return cancel(context, alert.id)
    val age = runCatching { Duration.between(measuredAt, now) }.getOrNull() ?: return cancel(context, alert.id)
    if (age.isNegative || age > Duration.ofSeconds(MAX_FRESH_AGE_SECONDS)) return cancel(context, alert.id)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return

    val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    val notificationKey = "$accountId:${alert.id}"
    if (preferences.getBoolean(notificationKey, false)) return

    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, context.getString(R.string.smart_alerts_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = context.getString(R.string.smart_alerts_channel_description) },
    )
    val openApp = PendingIntent.getActivity(
        context,
        alert.id.hashCode(),
        Intent(context, MainActivity::class.java)
            .setData("healthtrack://smart-alerts/${alert.id}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_healthtrack)
        .setContentTitle(context.getString(R.string.smart_alerts_notification_title))
        .setContentText(context.getString(R.string.smart_alerts_notification_private))
        .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.smart_alerts_notification_private)))
        .setContentIntent(openApp)
        .setAutoCancel(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .build()
    try {
        NotificationManagerCompat.from(context).notify(alert.id.hashCode(), notification)
        preferences.edit { putBoolean(notificationKey, true) }
    } catch (_: SecurityException) {
        // Permission can be revoked after the initial permission check.
    }
}

private fun cancel(context: Context, alertId: String) {
    NotificationManagerCompat.from(context).cancel(alertId.hashCode())
}

private const val PREFERENCES = "smart_alert_notification_dedup"
private const val CHANNEL_ID = "smart_alerts_private"
private const val MAX_FRESH_AGE_SECONDS = 24 * 60 * 60L
