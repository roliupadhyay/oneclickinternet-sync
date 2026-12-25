package com.oneclick.adminsync.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

class PackageReplacedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != ACTION_QUICKBOOT_POWERON
        ) {
            return
        }

        val appContext = context.applicationContext
        Log.i(TAG, "Auto-resuming AdminSync notifications for action=$action")

        // 1. Immediately recreate / verify IMPORTANCE_HIGH heads-up notification channel
        AdminAlertNotifier.ensureChannel(appContext)

        // 2. Schedule WorkManager immediate recovery + 15-min keep-alive (survives Android 12-15+ FGS limits)
        AdminAlertKeepAliveWorker.enqueueImmediateRecovery(appContext)
        AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(appContext)

        // 3. Best-effort start of persistent foreground listener service
        AdminAlertMonitorService.start(appContext)

        // 4. Keep receiver alive briefly via goAsync() while FCM topic re-subscription completes
        val pendingResult = goAsync()
        val finished = AtomicBoolean(false)
        val finishSafely = {
            if (finished.compareAndSet(false, true)) {
                try {
                    pendingResult.finish()
                } catch (_: Exception) {
                }
            }
        }

        // Safety timeout guard to guarantee pendingResult.finish() before OS ANR window
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.postDelayed(finishSafely, ASYNC_TIMEOUT_MS)

        AdminAlertMessagingService.subscribeToAdminAlerts(appContext) {
            mainHandler.removeCallbacksAndMessages(null)
            finishSafely()
        }
    }

    companion object {
        private const val TAG = "PackageReplacedRecv"
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val ASYNC_TIMEOUT_MS = 8000L
    }
}
