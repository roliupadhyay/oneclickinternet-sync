package com.oneclick.adminsync

import android.content.Context
import androidx.compose.runtime.Composable
import com.oneclick.adminsync.data.model.PaymentGatewayKey
import com.oneclick.adminsync.data.model.PaymentGatewaysConfig
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.dashboard.GatewayLiveTestCard
import com.oneclick.adminsync.ui.dashboard.InvoicePreviewDialog

/**
 * AdminFeatures: Clean isolated entry point for OneClickAdmin_Sync operational modules:
 * - ₹10 Live Gateway Test (`TEST/XXXXX`)
 * - Custom Message & File/APK Push (with auto-delete on OFF)
 * - Live Promo Banner Manager
 * - Customer Document Vault
 * - Master Logs
 * - Unified A4 Corporate PDF Invoice (Save PDF, Share PDF, Print, & WhatsApp Receipt)
 */
object AdminFeatures {
    fun buildInvoiceUrl(invoiceNo: String): String = InvoicePdfHelper.buildInvoiceLink(invoiceNo)

    fun sendWhatsAppReceipt(context: Context, item: TransactionItem) {
        InvoicePdfHelper.sendWhatsAppReceipt(context, item)
    }

    fun shareInvoicePdf(context: Context, item: TransactionItem) {
        InvoicePdfHelper.shareInvoicePdf(context, item)
    }

    @Composable
    fun GatewayLiveTestPanel(
        config: PaymentGatewaysConfig,
        isSynced: Boolean,
        selectedGateway: PaymentGatewayKey,
        onSelectGateway: (PaymentGatewayKey) -> Unit,
        onStartLiveTest: (PaymentGatewayKey) -> Unit
    ) {
        GatewayLiveTestCard(
            config = config,
            isSynced = isSynced,
            selectedGateway = selectedGateway,
            onSelectGateway = onSelectGateway,
            onStartLiveTest = onStartLiveTest
        )
    }

    @Composable
    fun CorporateInvoiceDialog(
        item: TransactionItem,
        onDismiss: () -> Unit,
        onHome: () -> Unit = onDismiss
    ) {
        InvoicePreviewDialog(
            item = item,
            onDismiss = onDismiss,
            onHome = onHome
        )
    }
}
