package com.example

import android.app.Application

class AdminSyncApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Keep Application.onCreate extremely lightweight to guarantee instant launch with zero startup blocking or crashes.
    }
}
