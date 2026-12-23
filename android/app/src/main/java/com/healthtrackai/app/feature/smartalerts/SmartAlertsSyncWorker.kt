package com.healthtrackai.app.feature.smartalerts

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.healthtrackai.app.core.di.healthTrackEntryPoint
import com.healthtrackai.app.core.network.contract.ApiFailure
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/**
 * Periodically checks for active server-confirmed Smart Alerts in the background so users
 * receive timely private notifications without having to open the Smart Alerts screen manually.
 */
class SmartAlertsSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entryPoint = healthTrackEntryPoint(applicationContext)
        val authRepository = entryPoint.authRepository()
        val accountId = try {
            authRepository.currentAccountId()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            authRepository.cachedAccountId()
        } ?: run {
            SmartAlertsBackgroundScheduler.cancel(applicationContext)
            return Result.success()
        }

        return try {
            val page = entryPoint.smartAlertsRepository().alerts()
            if (authRepository.currentAccountId() != accountId) return Result.success()
            page.data.forEach { alert ->
                postEligibleSmartAlertNotification(applicationContext, accountId, alert)
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ApiFailure) {
            if (failure.code in AUTH_TERMINAL_CODES) {
                SmartAlertsBackgroundScheduler.cancel(applicationContext)
                Result.success()
            } else {
                Result.retry()
            }
        } catch (_: IOException) {
            Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private companion object {
        val AUTH_TERMINAL_CODES = setOf(
            "AUTH_REQUIRED",
            "AUTH_REFRESH_INVALID",
            "AUTH_TOKEN_EXPIRED",
            "AUTH_TOKEN_INVALID",
            "SESSION_STORAGE_ERROR",
        )
    }
}

object SmartAlertsBackgroundScheduler {
    private const val PERIODIC_WORK_NAME = "healthtrack-smart-alerts-periodic"
    private const val IMMEDIATE_WORK_NAME = "healthtrack-smart-alerts-now"

    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<SmartAlertsSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun triggerNow(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<SmartAlertsSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancel(context: Context) {
        val manager = WorkManager.getInstance(context.applicationContext)
        manager.cancelUniqueWork(PERIODIC_WORK_NAME)
        manager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
        NotificationManagerCompat.from(context.applicationContext).cancelAll()
    }
}
