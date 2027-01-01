package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp
import java.util.Locale

data class PaymentInstallment(
    val id: String = "",
    val amount: Double = 0.0,
    val paymentMode: String = "Cash",
    val utrId: String = "",
    val date: String = "",
    val timestamp: Timestamp = Timestamp.now()
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "amount" to amount,
        "paymentMode" to paymentMode,
        "utrId" to utrId,
        "date" to date,
        "timestamp" to timestamp
    )

    companion object {
        fun fromMap(raw: Map<*, *>): PaymentInstallment {
            val ts = raw["timestamp"] as? Timestamp ?: Timestamp.now()
            val rawAmt = raw["amount"]
            val amt = when (rawAmt) {
                is Number -> rawAmt.toDouble()
                is String -> rawAmt.toDoubleOrNull() ?: 0.0
                else -> 0.0
            }
            return PaymentInstallment(
                id = raw["id"]?.toString().orEmpty(),
                amount = amt,
                paymentMode = raw["paymentMode"]?.toString()?.ifBlank { "Cash" } ?: "Cash",
                utrId = raw["utrId"]?.toString().orEmpty(),
                date = raw["date"]?.toString().orEmpty(),
                timestamp = ts
            )
        }
    }
}

data class BillingLedgerItem(
    val id: String = "",
    val invoiceNo: String = "",
    val userId: String = "",
    val customerName: String = "",
    val mobile: String = "",
    val address: String = "",
    val planSpeed: String = "100 Mbps",
    val baseMonths: Int = 1,
    val extraFreeMonths: Int = 0,
    val totalValidityDays: Int = 30,
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val pendingBalance: Double = 0.0,
    val paymentMode: String = "Cash",
    val status: String = "Pending", // Paid, Partial, Pending
    val promiseDate: String = "",
    val activationDate: String = "",
    val expiryDate: String = "",
    val paymentHistory: List<PaymentInstallment> = emptyList(),
    val timestamp: Timestamp = Timestamp.now(),
    val adminSeen: Boolean = false,
    val deletedByAdmin: Boolean = false
) {
    val isPaid: Boolean
        get() {
            val s = status.trim().lowercase(Locale.ROOT)
            return s == "paid" || s == "success" || s == "completed" || pendingBalance <= 0.0
        }

    val isPartial: Boolean
        get() {
            val s = status.trim().lowercase(Locale.ROOT)
            return s == "partial" || (paidAmount > 0.0 && pendingBalance > 0.0)
        }

    val displayStatusBadge: String
        get() = when {
            isPaid -> "PAID"
            isPartial -> "PARTIAL"
            else -> "PENDING"
        }

    val displayInvoiceNo: String
        get() = if (invoiceNo.isNotBlank()) invoiceNo.uppercase(Locale.ROOT) else "OCI-2027-0001"

    val displayPlanDescription: String
        get() = "$planSpeed • ${baseMonths}M Base + ${extraFreeMonths}M Free ($totalValidityDays Days)"

    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "invoiceNo" to invoiceNo,
        "userId" to userId,
        "customerName" to customerName,
        "mobile" to mobile,
        "address" to address,
        "planSpeed" to planSpeed,
        "baseMonths" to baseMonths,
        "extraFreeMonths" to extraFreeMonths,
        "totalValidityDays" to totalValidityDays,
        "totalAmount" to totalAmount,
        "paidAmount" to paidAmount,
        "pendingBalance" to pendingBalance,
        "paymentMode" to paymentMode,
        "status" to status,
        "promiseDate" to promiseDate,
        "activationDate" to activationDate,
        "expiryDate" to expiryDate,
        "paymentHistory" to paymentHistory.map { it.toMap() },
        "timestamp" to timestamp,
        "adminSeen" to adminSeen,
        "deletedByAdmin" to deletedByAdmin
    )

    companion object {
        fun fromMap(docId: String, data: Map<String, Any?>): BillingLedgerItem {
            val tAmt = (data["totalAmount"] as? Number)?.toDouble() ?: 0.0
            val pAmt = (data["paidAmount"] as? Number)?.toDouble() ?: 0.0
            val pBal = (data["pendingBalance"] as? Number)?.toDouble() ?: (tAmt - pAmt)
            val rawHist = data["paymentHistory"] as? List<*>
            val history = rawHist?.mapNotNull {
                val m = it as? Map<*, *> ?: return@mapNotNull null
                PaymentInstallment.fromMap(m)
            } ?: emptyList()

            return BillingLedgerItem(
                id = docId,
                invoiceNo = data["invoiceNo"]?.toString().orEmpty(),
                userId = data["userId"]?.toString().orEmpty(),
                customerName = data["customerName"]?.toString().orEmpty(),
                mobile = data["mobile"]?.toString().orEmpty(),
                address = data["address"]?.toString().orEmpty(),
                planSpeed = data["planSpeed"]?.toString()?.ifBlank { "100 Mbps" } ?: "100 Mbps",
                baseMonths = (data["baseMonths"] as? Number)?.toInt() ?: 1,
                extraFreeMonths = (data["extraFreeMonths"] as? Number)?.toInt() ?: 0,
                totalValidityDays = (data["totalValidityDays"] as? Number)?.toInt() ?: 30,
                totalAmount = tAmt,
                paidAmount = pAmt,
                pendingBalance = pBal,
                paymentMode = data["paymentMode"]?.toString()?.ifBlank { "Cash" } ?: "Cash",
                status = data["status"]?.toString()?.ifBlank { "Pending" } ?: "Pending",
                promiseDate = data["promiseDate"]?.toString().orEmpty(),
                activationDate = data["activationDate"]?.toString().orEmpty(),
                expiryDate = data["expiryDate"]?.toString().orEmpty(),
                paymentHistory = history,
                timestamp = data["timestamp"] as? Timestamp ?: Timestamp.now(),
                adminSeen = (data["adminSeen"] as? Boolean) == true,
                deletedByAdmin = (data["deletedByAdmin"] as? Boolean) == true
            )
        }
    }
}
