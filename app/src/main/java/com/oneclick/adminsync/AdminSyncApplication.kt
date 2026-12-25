package com.oneclick.adminsync

import android.app.Application
import androidx.work.Configuration
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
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
        configureRealtimeFirestore()
    }

    companion object {
        @Volatile
        private var firestoreConfigured = false

        fun configureRealtimeFirestore() {
            if (firestoreConfigured) return
            synchronized(this) {
                if (firestoreConfigured) return
                try {
                    val settings = FirebaseFirestoreSettings.Builder()
                        .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                        .build()
                    FirebaseFirestore.getInstance().firestoreSettings = settings
                    firestoreConfigured = true
                } catch (_: IllegalStateException) {
                    // Firestore already initialized in this process
                    firestoreConfigured = true
                } catch (_: Exception) {
                }
            }
        }
    }
}
