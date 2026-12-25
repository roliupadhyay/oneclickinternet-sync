package com.oneclick.adminsync

import android.app.Application
import androidx.work.Configuration
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.oneclick.adminsync.notifications.SafeAdminWorkerFactory

class AdminSyncApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(SafeAdminWorkerFactory())
            .build()

    override fun onCreate() {
        super.onCreate()
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                val options = FirebaseOptions.Builder()
                    .setProjectId("oneclick-internet")
                    .setApplicationId("1:946474977733:android:0f6cf3d4aecf026309e3ac")
                    .setApiKey("AIzaSyBLP5SuFyQnwM1q1WTQUP5mXtouZsjRgvU")
                    .build()
                FirebaseApp.initializeApp(this, options)
            }
        } catch (e: Exception) {
            try {
                if (FirebaseApp.getApps(this).isEmpty()) {
                    FirebaseApp.initializeApp(this)
                }
            } catch (_: Exception) {}
        }
    }
}
