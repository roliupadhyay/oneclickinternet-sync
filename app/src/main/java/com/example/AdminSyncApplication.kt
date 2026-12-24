package com.example

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.example.notifications.AdminAlertNotifier

class AdminSyncApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
            FirebaseMessaging.getInstance().subscribeToTopic("admin_alerts")
        } catch (_: Exception) {}
        AdminAlertNotifier.ensureChannel(this)
    }
}
