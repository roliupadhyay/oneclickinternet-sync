package com.example.data.model

import com.google.firebase.Timestamp
import java.util.Locale

data class TransactionItem(
    val id: String = "",
    val collection: String = "payments", // "payments", "bookings", "renewals"
    val customerName: String = "",
    val mobileNumber: String = "",
    val userId: String = "",
    val customerAddress: String = "",
    val planType: String = "",
    val description: String = "",
    val speedOrValidity: String = "",
    val validityDays: Int = 0,
    val amount: Double = 0.0,
    val paymentMethod: String = "UPI", // PayU, Cash, UPI, PhonePe
    val utrId: String = "",
    val invoiceNo: String = "",
    val timestamp: Timestamp = Timestamp.now(),
    val status: String = "Pending", // Paid, Pending, Failed
    val operatorId: String = "oneclicknet",
    val billCategory: String = "",
    val isCustomBill: Boolean = false,
    val source: String = "AdminSync"
) {
    val isBooking: Boolean get() = collection == "bookings" || planType.contains("300", ignoreCase = true)
    val isRenewal: Boolean get() = collection == "renewals"
    val isPaid: Boolean
        get() {
            val s = status.lowercase(Locale.ROOT)
            return s == "paid" || s == "active" || s == "success" || s == "completed" || s == "verified"
        }

    val displayInvoiceNo: String
        get() {
            if (invoiceNo.isNotBlank()) {
                return if (invoiceNo.startsWith("OCF-", ignoreCase = true)) {
                    invoiceNo.uppercase(Locale.ROOT)
                } else {
                    "OCF-${invoiceNo.uppercase(Locale.ROOT)}"
                }
            }
            val seed = id.filter { it.isLetterOrDigit() }.takeLast(6).uppercase(Locale.ROOT)
            return if (seed.isNotBlank()) "OCF-$seed" else "OCF-000001"
        }

    val displayRefId: String
        get() = utrId.ifBlank { id.ifBlank { displayInvoiceNo } }

    val displayAddress: String
        get() {
            val trimmed = customerAddress.trim()
            if (trimmed.isBlank()) return "Kalyan East, Maharashtra - 421306"
            return if (trimmed.contains("421306")) trimmed else "$trimmed, Kalyan East - 421306"
        }

    val displayValidity: String
        get() {
            if (speedOrValidity.isNotBlank()) return speedOrValidity
            if (validityDays > 0) return "$validityDays Days Validity"
            if (isCustomBill) return "One-Time Charge"
            if (isBooking) return "One-Time Booking Fee"
            return "Standard Billing Cycle"
        }

    val displayDescription: String
        get() {
            val base = planType.ifBlank {
                when {
                    isBooking -> "New FTTH Connection Booking"
                    isRenewal -> "Broadband Plan Renewal"
                    isCustomBill -> billCategory.ifBlank { "Custom Service Charge" }
                    else -> "Broadband Service"
                }
            }
            return if (description.isNotBlank() && !description.equals(base, ignoreCase = true)) {
                "$base — $description"
            } else {
                base
            }
        }
}
