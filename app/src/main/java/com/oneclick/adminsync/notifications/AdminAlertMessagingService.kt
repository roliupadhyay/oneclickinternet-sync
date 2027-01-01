package com.oneclick.adminsync.notifications

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AdminAlertMessagingService : FirebaseMessagingService() {

    override fun onCreate() {
        super.onCreate()
        AdminAlertNotifier.ensureChannel(applicationContext)
        AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(applicationContext)
        subscribeToAdminAlerts(applicationContext)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        AdminAlertNotifier.ensureChannel(applicationContext)
        subscribeToAdminAlerts(applicationContext)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        // Always ensure IMPORTANCE_HIGH heads-up channel exists even on cold start after an APK update
        AdminAlertNotifier.ensureChannel(applicationContext)
        AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(applicationContext)

        val dataPayload = remoteMessage.data
        if (dataPayload.isNotEmpty()) {
            AdminAlertNotifier.notifyFcmAlert(applicationContext, dataPayload)
            return
        }

        // Graceful fallback if a notification-only message arrives while the app is open
        remoteMessage.notification?.let { notif ->
            AdminAlertNotifier.notifyFcmAlert(
                context = applicationContext,
                data = mapOf(
                    "title" to (notif.title ?: "OneClickAdmin_Sync Alert"),
                    "body" to (notif.body ?: "New customer update received."),
                    "docId" to (remoteMessage.messageId ?: System.currentTimeMillis().toString())
                )
            )
        }
    }

    companion object {
        const val TOPIC_ADMIN_ALERTS = "admin_alerts"
        private const val TAG = "AdminAlertFCM"
        private const val PREFS_NAME = "oneclick_operator_prefs"
        private const val KEY_TOPIC_SUBSCRIBED = "fcm_admin_alerts_subscribed"

        fun subscribeToAdminAlerts(
            context: Context,
            onComplete: ((Boolean) -> Unit)? = null
        ) {
            try {
                if (FirebaseApp.getApps(context).isEmpty()) {
                    FirebaseApp.initializeApp(context)
                }
                FirebaseMessaging.getInstance()
                    .subscribeToTopic(TOPIC_ADMIN_ALERTS)
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                .edit()
                                .putBoolean(KEY_TOPIC_SUBSCRIBED, true)
                                .apply()
                            Log.d(TAG, "Subscribed to FCM topic: $TOPIC_ADMIN_ALERTS")
                            onComplete?.invoke(true)
                        } else {
                            Log.w(TAG, "Failed to subscribe to $TOPIC_ADMIN_ALERTS", task.exception)
                            onComplete?.invoke(false)
                        }
                    }
            } catch (e: Exception) {
                Log.w(TAG, "FCM topic subscription unavailable: ${e.message}")
                onComplete?.invoke(false)
            }
        }

        fun cleanupFcmTokenOnLogout(
            context: Context,
            onComplete: ((Boolean) -> Unit)? = null
        ) {
            val appCtx = context.applicationContext
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_TOPIC_SUBSCRIBED, false)
                .apply()
            try {
                if (FirebaseApp.getApps(appCtx).isEmpty()) {
                    FirebaseApp.initializeApp(appCtx)
                }
                val messaging = FirebaseMessaging.getInstance()
                messaging.unsubscribeFromTopic(TOPIC_ADMIN_ALERTS)
                    .addOnCompleteListener {
                        messaging.deleteToken()
                            .addOnCompleteListener { delTask ->
                                if (delTask.isSuccessful) {
                                    Log.d(TAG, "FCM token cleaned up on logout")
                                    onComplete?.invoke(true)
                                } else {
                                    Log.w(TAG, "FCM token deletion skipped/failed", delTask.exception)
                                    onComplete?.invoke(false)
                                }
                            }
                    }
            } catch (e: Exception) {
                Log.w(TAG, "FCM cleanup unavailable on logout: ${e.message}")
                onComplete?.invoke(false)
            }
        }
    }
}
