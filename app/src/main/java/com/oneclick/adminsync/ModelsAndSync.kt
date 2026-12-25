package com.oneclick.adminsync

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.oneclick.adminsync.data.repository.OneClickRepository

/**
 * ModelsAndSync: Unified access point for all OneClickAdmin_Sync domain models,
 * 0-second real-time Firestore `addSnapshotListener` streams (`MetadataChanges.INCLUDE`
 * on `(default)` DB of project `oneclick-internet`), and `/api/send-receipt-alert` triggers.
 */
typealias SyncTransactionItem = com.oneclick.adminsync.data.model.TransactionItem
typealias SyncCustomerEntry = com.oneclick.adminsync.data.model.UnifiedCustomerEntry
typealias SyncServiceRequestItem = com.oneclick.adminsync.data.model.ServiceRequestItem
typealias SyncCustomerActivityItem = com.oneclick.adminsync.data.model.CustomerActivityItem
typealias SyncPaymentGatewaysConfig = com.oneclick.adminsync.data.model.PaymentGatewaysConfig
typealias SyncBilingualNotice = com.oneclick.adminsync.data.model.BilingualNotice
typealias SyncCustomerDocumentItem = com.oneclick.adminsync.data.model.CustomerDocumentItem
typealias SyncCustomerLogItem = com.oneclick.adminsync.data.model.CustomerLogItem
typealias SyncPromoBannerConfig = com.oneclick.adminsync.data.model.PromoBannerConfig
typealias SyncAppUpdateInfo = com.oneclick.adminsync.update.AppUpdateInfo

object ModelsAndSync {
    const val FIRESTORE_PROJECT_ID = "oneclick-internet"
    const val FIRESTORE_DATABASE_ID = "(default)"
    const val RECEIPT_ALERT_ENDPOINT =
        "https://oneclickinternetbroadbandservices.com/api/send-receipt-alert"

    fun ensureRealtimeFirestore(): FirebaseFirestore {
        AdminSyncApplication.configureRealtimeFirestore()
        return FirebaseFirestore.getInstance()
    }

    fun createRepository(context: Context): OneClickRepository {
        ensureRealtimeFirestore()
        return OneClickRepository(context.applicationContext)
    }

    fun triggerReceiptAlert(
        repository: OneClickRepository,
        eventType: String,
        customerName: String,
        userId: String,
        mobileNumber: String,
        invoiceNo: String,
        amount: Double = 0.0,
        planName: String = "",
        gateway: String = "",
        utr: String = "",
        trackId: String = "",
        status: String = "",
        kycStatus: String = ""
    ) {
        repository.triggerReceiptAlertInBackground(
            eventType = eventType,
            customerName = customerName,
            userId = userId,
            mobileNumber = mobileNumber,
            invoiceNo = invoiceNo,
            amount = amount,
            planName = planName,
            gateway = gateway,
            utr = utr,
            trackId = trackId,
            status = status,
            kycStatus = kycStatus
        )
    }
}
