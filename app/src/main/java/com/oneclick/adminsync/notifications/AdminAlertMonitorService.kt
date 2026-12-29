package com.oneclick.adminsync.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.oneclick.adminsync.data.repository.OneClickRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AdminAlertMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listenersStarted = false
    private val seenTransactionIds = HashSet<String>()
    private var txInitialized = false

    override fun onCreate() {
        super.onCreate()
        AdminAlertNotifier.ensureChannel(applicationContext)
        AdminAlertMessagingService.subscribeToAdminAlerts(applicationContext)
        AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(applicationContext)
        promoteToForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground()
        if (!listenersStarted) {
            listenersStarted = true
            startRealtimeFirestoreListeners()
        }
        return START_STICKY
    }

    private fun promoteToForeground() {
        try {
            val notification = AdminAlertNotifier.buildMonitorNotification(applicationContext)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    FOREGROUND_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(FOREGROUND_NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enter foreground: ${e.message}")
        }
    }

    private fun startRealtimeFirestoreListeners() {
        val repository = OneClickRepository(applicationContext)

        // 1. Payments, renewals & tickets
        serviceScope.launch {
            try {
                repository.observeAllTransactions().collectLatest { list ->
                    if (!txInitialized) {
                        list.forEach { seenTransactionIds.add("${it.collection}:${it.id}") }
                        txInitialized = true
                        return@collectLatest
                    }
                    list.forEach { item ->
                        val key = "${item.collection}:${item.id}"
                        if (seenTransactionIds.add(key) &&
                            item.collection != "bookings" &&
                            !item.deletedByAdmin &&
                            !item.adminSeen &&
                            !AlertStateStore.isDeleted(applicationContext, item.collection, item.id) &&
                            !AlertStateStore.isDocSeen(applicationContext, item.collection, item.id) &&
                            (item.isTicket || item.isStrictCompletedRealPayment)
                        ) {
                            AdminAlertNotifier.notifyTransactionItem(applicationContext, item)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Transaction listener stopped: ${e.message}")
            }
        }

        // 2. Bookings, customers & partial leads (Website & Fiber App)
        serviceScope.launch {
            try {
                repository.observeUnifiedCustomerEntries().collect { update ->
                    update.newlyAdded.forEach { entry ->
                        AdminAlertNotifier.notifyCustomerEntry(applicationContext, entry)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Customer entry listener stopped: ${e.message}")
            }
        }

        // 3. Service requests (Address Update, Wi-Fi Password, MAC Reset)
        serviceScope.launch {
            try {
                repository.observeServiceRequests().collect { update ->
                    update.newlyAdded.forEach { req ->
                        AdminAlertNotifier.notifyServiceRequest(applicationContext, req)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Service request listener stopped: ${e.message}")
            }
        }

        // 4. Customer activities
        serviceScope.launch {
            try {
                repository.observeCustomerActivities().collect { update ->
                    update.newlyAdded.forEach { act ->
                        AdminAlertNotifier.notifyCustomerActivity(applicationContext, act)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Customer activity listener stopped: ${e.message}")
            }
        }

        // 5. Refer & Earn rewards (+1 Month FREE approvals)
        serviceScope.launch {
            try {
                repository.observeReferralRewards().collect { update ->
                    update.newlyAdded.forEach { ref ->
                        AdminAlertNotifier.notifyReferralReward(applicationContext, ref)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Referral rewards listener stopped: ${e.message}")
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS runtime limit — stop cleanly without crashing.
        // High-priority FCM topic "admin_alerts" continues delivering alerts 24x7.
        Log.i(TAG, "Foreground dataSync timeout reached; scheduling keep-alive and stopping service cleanly.")
        AdminAlertKeepAliveWorker.enqueueImmediateRecovery(applicationContext)
        stopSelf(startId)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        scheduleGentleRestart()
    }

    private fun scheduleGentleRestart() {
        try {
            val restartIntent = Intent(applicationContext, AdminAlertMonitorService::class.java)
            val pendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    applicationContext,
                    RESTART_REQUEST_CODE,
                    restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getService(
                    applicationContext,
                    RESTART_REQUEST_CODE,
                    restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            alarmManager.set(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 2500L,
                pendingIntent
            )
        } catch (e: Exception) {
            Log.w(TAG, "Restart schedule skipped: ${e.message}")
        }
    }

    override fun onDestroy() {
        listenersStarted = false
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "AdminAlertMonitor"
        private const val FOREGROUND_NOTIFICATION_ID = 9001
        private const val RESTART_REQUEST_CODE = 9002

        fun start(context: Context) {
            try {
                val intent = Intent(context.applicationContext, AdminAlertMonitorService::class.java)
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Could not start foreground monitor service: ${e.message}")
            }
        }
    }
}
