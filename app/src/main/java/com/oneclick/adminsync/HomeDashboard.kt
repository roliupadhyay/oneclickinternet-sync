package com.oneclick.adminsync

import androidx.compose.runtime.Composable
import com.oneclick.adminsync.ui.dashboard.DashboardScreen
import com.oneclick.adminsync.update.AppUpdateInfo

/**
 * HomeDashboard: Clean isolated entry point for the Compact 2-column Home Grid
 * and Top Highlighted Payment & KYC Approval Center (`Paid | In Process | Failed | Unpaid | Refunded`).
 */
@Composable
fun HomeDashboard(
    initialTab: String? = null,
    onTabHandled: () -> Unit = {},
    onLogout: () -> Unit,
    autoStartUpdate: Boolean = false,
    intentUpdateInfo: AppUpdateInfo? = null,
    onAutoStartUpdateHandled: () -> Unit = {},
    availableUpdate: AppUpdateInfo? = null,
    onRequestShowUpdateDialog: ((AppUpdateInfo?) -> Unit)? = null
) {
    DashboardScreen(
        initialTab = initialTab,
        onTabHandled = onTabHandled,
        onLogout = onLogout,
        autoStartUpdate = autoStartUpdate,
        intentUpdateInfo = intentUpdateInfo,
        onAutoStartUpdateHandled = onAutoStartUpdateHandled,
        externalAvailableUpdate = availableUpdate,
        onRequestShowUpdateDialog = onRequestShowUpdateDialog
    )
}
