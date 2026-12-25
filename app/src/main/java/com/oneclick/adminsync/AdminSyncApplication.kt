package com.oneclick.adminsync

import android.app.Application
import androidx.work.Configuration
import com.oneclick.adminsync.notifications.SafeAdminWorkerFactory

class AdminSyncApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(SafeAdminWorkerFactory())
            .build()

    override fun onCreate() {
        super.onCreate()
    }
}
