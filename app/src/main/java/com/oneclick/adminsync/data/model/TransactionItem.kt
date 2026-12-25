package com.oneclick.adminsync.data.model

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
    val status: String = "Pending", // Paid, Pending, Failed, Installed & Active, Resolved
    val paymentStatus: String = "",
    val operatorId: String = "oneclicknet",
    val billCategory: String = "",
    val isCustomBill: Boolean = false,
    val isTest: Boolean = false,
    val gateway: String = "",
    val trackId: String = "",
    val source: String = "AdminSync",
    val technicianStatus: String = "",
    val technicianName: String = "",
    val technicianPhone: String = "",
    val hasCompletionOtp: Boolean = false,
    val otpVerified: Boolean = false,
    val otpLocked: Boolean = false
) {
    val isBooking: Boolean get() = collection == "bookings" || (collection != "tickets" && collection != "iptv_activations" && planType.contains("300", ignoreCase = true))
    val isRenewal: Boolean get() = collection == "renewals"
    val isTicket: Boolean get() = collection == "tickets"
    val isIptvActivation: Boolean get() = collection == "iptv_activations" || planType.contains("iptv", ignoreCase = true) || billCategory.contains("iptv", ignoreCase = true)
    val isBookingOrTicket: Boolean get() = collection == "bookings" || collection == "tickets"

    val isTestPayment: Boolean
        get() = isTest ||
            billCategory.contains("test", ignoreCase = true) ||
            invoiceNo.startsWith("OCF-TEST-", ignoreCase = true) ||
            trackId.startsWith("TEST/", ignoreCase = true) ||
            trackId.startsWith("RENEW/", ignoreCase = true)

    val isMobileAppSource: Boolean
        get() {
            val s = source.trim().lowercase(Locale.ROOT)
            return s.contains("adminsync") || s.contains("mobile") || s.contains("android") || s.contains("fiber")
        }

    val sourceBadgeLabel: String
        get() = if (isMobileAppSource) "📱 Mobile App" else "🌐 Website"

    val isPaid: Boolean
        get() {
            val s = paymentStatus.ifBlank { status }.lowercase(Locale.ROOT)
            return s == "paid" || s == "active" || s == "success" || s == "completed" || s == "verified" || s == "installed & active"
        }

    val isInstalledOrResolved: Boolean
        get() {
            val s = status.trim().lowercase(Locale.ROOT)
            return when (collection) {
                "bookings" -> s == "installed & active" || s == "installed" || s == "completed" || s == "cancelled"
                "tickets" -> s == "resolved" || s == "closed" || s == "completed"
                else -> isPaid
            }
        }

    val isTechnicianAssigned: Boolean
        get() = technicianStatus.equals("Technician Assigned", ignoreCase = true) || technicianName.isNotBlank()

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
