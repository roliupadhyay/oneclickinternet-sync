package com.example.notifications

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AdminAlertMessagingService : FirebaseMessagingService() {

    override fun onCreate() {
        super.onCreate()
        AdminAlertNotifier.ensureChannel(applicationContext)
        subscribeToAdminAlerts(applicationContext)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        subscribeToAdminAlerts(applicationContext)
        applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TOPIC_SUBSCRIBED, true)
            .apply()
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val dataPayload = remoteMessage.data

        if (dataPayload.isNotEmpty()) {
            AdminAlertNotifier.notifyFcmAlert(applicationContext, dataPayload)
            return
        }

        // Graceful fallback if a notification-only message is ever sent while app is open
        remoteMessage.notification?.let { notif ->
            AdminAlertNotifier.notifyFcmAlert(
                context = applicationContext,
                data = mapOf(
                    "title" to (notif.title ?: "OneClickInternet Sync Alert"),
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

        fun subscribeToAdminAlerts(context: Context) {
            try {
                FirebaseMessaging.getInstance()
                    .subscribeToTopic(TOPIC_ADMIN_ALERTS)
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                                .edit()
                                .putBoolean(KEY_TOPIC_SUBSCRIBED, true)
                                .apply()
                            Log.d(TAG, "Subscribed to FCM topic: $TOPIC_ADMIN_ALERTS")
                        } else {
                            Log.w(TAG, "Failed to subscribe to $TOPIC_ADMIN_ALERTS", task.exception)
                        }
                    }
            } catch (e: Exception) {
                Log.w(TAG, "FCM topic subscription unavailable: ${e.message}")
            }
        }
    }
}
