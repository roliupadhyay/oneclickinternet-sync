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
    val deletedByAdmin: Boolean = false,
    val sourceCollection: String = "billing_ledger"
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
        private fun parseDouble(raw: Any?): Double? = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.replace(",", "").replace("₹", "").trim().toDoubleOrNull()
            else -> null
        }

        private fun parseInt(raw: Any?): Int? = when (raw) {
            is Number -> raw.toInt()
            is String -> raw.replace(Regex("[^0-9]"), "").toIntOrNull()
            else -> null
        }

        private fun firstNonBlank(data: Map<String, Any?>, vararg keys: String): String {
            for (k in keys) {
                val v = data[k]?.toString()?.trim().orEmpty()
                if (v.isNotBlank()) return v
            }
            return ""
        }

        private fun parseLegacyTimestamp(data: Map<String, Any?>): Timestamp {
            val raw = data["timestamp"] ?: data["createdAt"] ?: data["createdAtMs"] ?: data["updatedAt"] ?: data["date"]
            return when (raw) {
                is Timestamp -> raw
                is java.util.Date -> Timestamp(raw)
                is Number -> {
                    val v = raw.toLong()
                    if (v > 1_000_000_000_000L) Timestamp(java.util.Date(v))
                    else if (v > 0L) Timestamp(v, 0)
                    else Timestamp(0, 0)
                }
                else -> Timestamp(0, 0)
            }
        }

        fun fromMap(docId: String, data: Map<String, Any?>): BillingLedgerItem =
            fromLegacyMap(docId, "billing_ledger", data)

        fun fromLegacyMap(docId: String, sourceCol: String, data: Map<String, Any?>): BillingLedgerItem {
            val tAmt = parseDouble(data["totalAmount"])
                ?: parseDouble(data["amount"])
                ?: parseDouble(data["price"])
                ?: parseDouble(data["finalAmount"])
                ?: 0.0
            val rawStatus = firstNonBlank(data, "status", "paymentStatus")
            val normStatus = rawStatus.lowercase(Locale.ROOT)
            val looksPaid = normStatus == "paid" || normStatus == "success" || normStatus == "completed"
            val pAmt = parseDouble(data["paidAmount"])
                ?: if (looksPaid && tAmt > 0.0) tAmt else 0.0
            val pBal = (parseDouble(data["pendingBalance"]) ?: (tAmt - pAmt)).coerceAtLeast(0.0)
            val effectiveStatus = when {
                rawStatus.isNotBlank() -> rawStatus
                tAmt > 0.0 && pBal <= 0.0 -> "Paid"
                pAmt > 0.0 && pBal > 0.0 -> "Partial"
                else -> "Pending"
            }

            val validityDays = parseInt(data["totalValidityDays"])
                ?: parseInt(data["validityDays"])
                ?: parseInt(data["validity"])
                ?: 30
            val baseMonths = parseInt(data["baseMonths"]) ?: (validityDays / 30).coerceAtLeast(1)
            val extraFreeMonths = parseInt(data["extraFreeMonths"]) ?: 0
            val payMode = firstNonBlank(data, "paymentMode", "paymentMethod", "gateway", "mode").ifBlank { "Cash" }
            val activationDate = firstNonBlank(data, "activationDate", "serviceStartDate", "startDate", "planStartDate")
            val expiryDate = firstNonBlank(data, "expiryDate", "serviceEndDate", "expiry_date", "endDate", "validTill")
            val ts = parseLegacyTimestamp(data)

            val rawHist = data["paymentHistory"] as? List<*>
            val parsedHistory = rawHist?.mapNotNull {
                val m = it as? Map<*, *> ?: return@mapNotNull null
                PaymentInstallment.fromMap(m)
            } ?: emptyList()

            val legacyUtr = firstNonBlank(data, "utrId", "utr", "bankUtr", "bankRefNo", "transactionId", "txnId", "rrn")
            val history = if (parsedHistory.isNotEmpty() || pAmt <= 0.0) {
                parsedHistory
            } else {
                listOf(
                    PaymentInstallment(
                        id = "legacy_${sourceCol}_$docId",
                        amount = pAmt,
                        paymentMode = payMode,
                        utrId = legacyUtr,
                        date = activationDate,
                        timestamp = ts
                    )
                )
            }

            val isDeletedFlag = (data["deletedByAdmin"] as? Boolean) == true ||
                (data["isDeleted"] as? Boolean) == true

            return BillingLedgerItem(
                id = docId,
                invoiceNo = firstNonBlank(data, "invoiceNo", "receiptNo", "billNo"),
                userId = firstNonBlank(data, "userId", "user_id", "customerId", "uid", "accountId"),
                customerName = firstNonBlank(data, "customerName", "customer_name", "name", "fullName", "userName").ifBlank { "Customer" },
                mobile = firstNonBlank(data, "mobile", "mobileNumber", "customerPhone", "phone", "phoneNumber"),
                address = firstNonBlank(data, "address", "customerAddress", "fullAddress", "installationAddress"),
                planSpeed = firstNonBlank(data, "planSpeed", "speed", "planType", "planName", "plan_name").ifBlank { "100 Mbps" },
                baseMonths = baseMonths,
                extraFreeMonths = extraFreeMonths,
                totalValidityDays = validityDays,
                totalAmount = tAmt,
                paidAmount = pAmt,
                pendingBalance = pBal,
                paymentMode = payMode,
                status = effectiveStatus,
                promiseDate = firstNonBlank(data, "promiseDate"),
                activationDate = activationDate,
                expiryDate = expiryDate,
                paymentHistory = history,
                timestamp = ts,
                adminSeen = (data["adminSeen"] as? Boolean) == true,
                deletedByAdmin = isDeletedFlag,
                sourceCollection = sourceCol
            )
        }
    }
}
