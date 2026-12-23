package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AdminBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            AdminAlertNotifier.ensureChannel(context)
            AdminAlertMessagingService.subscribeToAdminAlerts(context)
            AdminAlertMonitorService.start(context)
        }
    }
}
