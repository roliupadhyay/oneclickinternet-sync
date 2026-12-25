package com.oneclick.adminsync.notifications

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

class AdminAlertKeepAliveWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        AdminAlertNotifier.ensureChannel(context)

        var subscribed = false
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            FirebaseMessaging.getInstance()
                .subscribeToTopic(AdminAlertMessagingService.TOPIC_ADMIN_ALERTS)
                .await()
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_TOPIC_SUBSCRIBED, true)
                .apply()
            subscribed = true
            Log.d(TAG, "Verified FCM topic subscription: ${AdminAlertMessagingService.TOPIC_ADMIN_ALERTS}")
        } catch (e: Exception) {
            Log.w(TAG, "FCM subscribe attempt failed in keep-alive worker: ${e.message}")
        }

        // Best-effort restart of foreground listener (safely ignores Android 12+ background start limits)
        AdminAlertMonitorService.start(context)

        return if (subscribed || runAttemptCount >= 4) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "AdminAlertKeepAlive"
        private const val UNIQUE_RECOVERY_WORK = "admin_alert_recovery_once"
        private const val UNIQUE_PERIODIC_WORK = "admin_alert_keepalive_periodic"
        private const val PREFS_NAME = "oneclick_operator_prefs"
        private const val KEY_TOPIC_SUBSCRIBED = "fcm_admin_alerts_subscribed"

        fun enqueueImmediateRecovery(context: Context) {
            try {
                val request = OneTimeWorkRequestBuilder<AdminAlertKeepAliveWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    UNIQUE_RECOVERY_WORK,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to enqueue recovery worker: ${e.message}")
            }
        }

        fun schedulePeriodicKeepAlive(context: Context) {
            try {
                val request = PeriodicWorkRequestBuilder<AdminAlertKeepAliveWorker>(
                    15, TimeUnit.MINUTES
                )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_WORK,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to schedule periodic keep-alive worker: ${e.message}")
            }
        }
    }
}

class SafeAdminWorkerFactory : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters
    ): ListenableWorker? {
        return when (workerClassName) {
            "com.example.notifications.AdminAlertKeepAliveWorker",
            "com.oneclick.adminsync.notifications.AdminAlertKeepAliveWorker" -> {
                AdminAlertKeepAliveWorker(appContext, workerParameters)
            }
            else -> null
        }
    }
}
