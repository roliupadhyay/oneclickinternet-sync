package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp
import java.util.Locale

const val TEST_PAYMENT_TTL_MS: Long = 12L * 60L * 60L * 1000L // 12 hours in milliseconds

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
    val isExtraBill: Boolean = false,
    val excludeFromCollection: Boolean = false,
    val isTest: Boolean = false,
    val gateway: String = "",
    val trackId: String = "",
    val source: String = "AdminSync",
    val technicianStatus: String = "",
    val technicianName: String = "",
    val technicianPhone: String = "",
    val hasCompletionOtp: Boolean = false,
    val otpVerified: Boolean = false,
    val otpLocked: Boolean = false,
    val customerEmail: String = "",
    val pinCode: String = "",
    val discountAmount: Double = 0.0,
    val serviceStartDate: String = "",
    val serviceEndDate: String = "",
    val expiresAtMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val adminSeen: Boolean = false,
    val deletedByAdmin: Boolean = false,
    val routerCategory: String = "",
    val routerModel: String = "",
    val routerSupplier: String = "",
    val paidAmount: Double = -1.0,
    val pendingBalance: Double = 0.0,
    val promiseDate: String = "",
    val baseMonths: Int = 0,
    val extraFreeMonths: Int = 0
) {
    val isBooking: Boolean get() = collection == "bookings" || (collection != "tickets" && collection != "iptv_activations" && planType.contains("300", ignoreCase = true))
    val isRenewal: Boolean get() = collection == "renewals"
    val isTicket: Boolean get() = collection == "tickets"
    val isIptvActivation: Boolean get() = collection == "iptv_activations" || planType.contains("iptv", ignoreCase = true) || billCategory.contains("iptv", ignoreCase = true)
    val isBookingOrTicket: Boolean get() = collection == "bookings" || collection == "tickets"
    val countsTowardCollection: Boolean
        get() = !isTicket &&
            !isExtraBill &&
            !excludeFromCollection &&
            collection != "extra_bills" &&
            collection != "extra_customer_bills"

    val isTestPayment: Boolean
        get() = isTest ||
            userId.equals("roshandemo", ignoreCase = true) ||
            billCategory.contains("test", ignoreCase = true) ||
            invoiceNo.startsWith("OCF-TEST-", ignoreCase = true) ||
            trackId.startsWith("TEST/", ignoreCase = true)

    val isStrictCompletedRealPayment: Boolean
        get() = com.oneclick.adminsync.notifications.AlertStateStore.isEligibleCompletedRealPayment(
            status = status,
            paymentStatus = paymentStatus,
            isTest = isTest,
            isTestPayment = isTestPayment
        )

    val resolvedCreatedAtMs: Long
        get() = when {
            createdAtMs > 0L -> createdAtMs
            else -> timestamp.seconds * 1000L + timestamp.nanoseconds / 1_000_000L
        }

    fun isExpiredTestPayment(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isTestPayment) return false
        if (expiresAtMs > 0L && nowMs >= expiresAtMs) return true
        val created = resolvedCreatedAtMs
        return created > 0L && (nowMs - created) >= TEST_PAYMENT_TTL_MS
    }

    fun remainingTestTtlBadgeLabel(nowMs: Long = System.currentTimeMillis()): String {
        if (!isTestPayment) return ""
        val targetExpiry = if (expiresAtMs > 0L) expiresAtMs else resolvedCreatedAtMs + TEST_PAYMENT_TTL_MS
        val remainingMs = (targetExpiry - nowMs).coerceAtLeast(0L)
        if (remainingMs <= 0L) return "⏱ Expiring now"
        val totalMinutes = (remainingMs / 60_000L).toInt()
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours >= 11 -> "⏱ Auto-deletes in 12h"
            hours > 0 -> "⏱ Auto-deletes in ${hours}h ${mins}m"
            else -> "⏱ Auto-deletes in ${mins.coerceAtLeast(1)}m"
        }
    }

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
            return s == "paid" || s == "active" || s == "success" || s == "completed" || s == "verified" || s == "installed & active" || s == "captured"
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
                    "OCF-INV-${invoiceNo.uppercase(Locale.ROOT)}"
                }
            }
            val seed = id.filter { it.isLetterOrDigit() }.takeLast(6).uppercase(Locale.ROOT)
            return if (seed.isNotBlank()) "OCF-INV-$seed" else "OCF-INV-000001"
        }

    val displayTrackId: String
        get() {
            if (trackId.isNotBlank()) {
                val raw = trackId.trim().uppercase(Locale.ROOT)
                return if (raw.startsWith("EXTRA/")) {
                    "BB/" + raw.removePrefix("EXTRA/")
                } else {
                    raw
                }
            }
            val prefix = when {
                isTestPayment -> "TEST"
                isIptvActivation -> "IPTV"
                isTicket -> "COMP"
                isBooking -> "NEW"
                isExtraBill || collection == "extra_bills" || collection == "extra_customer_bills" -> "BB"
                else -> "RENEW"
            }
            val suffix = displayInvoiceNo
                .removePrefix("OCF-INV-")
                .removePrefix("OCF-TEST-")
                .removePrefix("OCF-")
                .filter { it.isLetterOrDigit() }
                .takeLast(5)
                .ifBlank { id.filter { it.isLetterOrDigit() }.takeLast(5).uppercase(Locale.ROOT) }
                .ifBlank { "10001" }
            return "$prefix/$suffix"
        }

    val displayRefId: String
        get() {
            val raw = utrId.ifBlank { id.ifBlank { displayInvoiceNo } }.trim()
            return if (raw.startsWith("EXTRA-", ignoreCase = true)) {
                "OCF-" + raw.substring(6)
            } else {
                raw
            }
        }

    val displayGatewayMode: String
        get() = gateway.ifBlank { paymentMethod }.ifBlank { "Online / UPI" }

    val displayPinCode: String
        get() {
            if (pinCode.isNotBlank()) return pinCode.filter { it.isDigit() }.take(6).ifBlank { "421306" }
            val match = Regex("\\b[1-9][0-9]{5}\\b").find(customerAddress)
            return match?.value ?: "421306"
        }

    val displayAddress: String
        get() {
            val trimmed = customerAddress.trim()
            if (trimmed.isBlank()) return "Kalyan East, Maharashtra - 421306"
            return if (trimmed.contains("421306") || Regex("\\b[1-9][0-9]{5}\\b").containsMatchIn(trimmed)) {
                trimmed
            } else {
                "$trimmed, Kalyan East - 421306"
            }
        }

    val displayAddressWithoutPin: String
        get() {
            val raw = displayAddress
                .replace(Regex("[-,]?\\s*${Regex.escape(displayPinCode)}\\b"), "")
                .trim()
                .trimEnd(',', '-', ' ')
            return raw.ifBlank { "Kalyan East, Maharashtra" }
        }

    val displayServiceType: String
        get() = when {
            isIptvActivation -> "IPTV Services"
            isBooking -> "New Connection"
            isCustomBill || isExtraBill || collection == "extra_bills" || collection == "extra_customer_bills" -> {
                val cleaned = sanitizeInvoiceLabel(billCategory)
                when {
                    cleaned.isBlank() || cleaned.equals("Broadband Internet Subscription", ignoreCase = true) || cleaned.equals("Custom Bill", ignoreCase = true) ->
                        "Broadband Service"
                    else -> cleaned
                }
            }
            isTicket -> "Support Service"
            else -> "Broadband"
        }

    val displayPlanRate: Double
        get() = if (discountAmount > 0.0) amount + discountAmount else amount

    val displayValidity: String
        get() {
            if (speedOrValidity.isNotBlank()) return speedOrValidity
            if (validityDays > 0) return "$validityDays Days"
            if (isCustomBill) return "One-Time"
            if (isBooking) return "One-Time Fee"
            val inferred = inferValidityDays()
            return if (inferred > 0) "$inferred Days" else "1 Cycle"
        }

    fun inferValidityDays(): Int {
        if (validityDays > 0) return validityDays
        val combined = "$planType $speedOrValidity $description".lowercase(Locale.ROOT)
        Regex("(\\d+)\\s*day").find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        Regex("(\\d+)\\s*month").find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it * 30 }
        Regex("(\\d+)\\s*year").find(combined)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it * 365 }
        return when {
            combined.contains("annual") || combined.contains("yearly") -> 365
            combined.contains("half") || combined.contains("semi") -> 180
            combined.contains("quarter") -> 90
            isRenewal -> 30
            else -> 0
        }
    }

    val displayDescription: String
        get() {
            val base = sanitizeInvoiceLabel(
                planType.ifBlank {
                    when {
                        isBooking -> "New FTTH Connection Booking"
                        isRenewal -> "Broadband Plan Renewal"
                        isCustomBill || isExtraBill -> sanitizeInvoiceLabel(billCategory).ifBlank { "Broadband Internet Subscription" }
                        else -> "Broadband Service"
                    }
                }
            ).ifBlank { "Broadband Internet Subscription" }
            val cleanDesc = sanitizeInvoiceLabel(description)
            return if (cleanDesc.isNotBlank() && !cleanDesc.equals(base, ignoreCase = true)) {
                "$base — $cleanDesc"
            } else {
                base
            }
        }

    val hasSuppliedRouter: Boolean
        get() = routerModel.isNotBlank() &&
            !routerModel.equals("None", ignoreCase = true) &&
            !routerCategory.equals("None", ignoreCase = true)

    val displayRouterCategory: String
        get() = if (!hasSuppliedRouter) {
            ""
        } else {
            val resolved = BroadbandPlanCatalog.resolveRouterOption(routerModel, routerCategory)
            resolved.shortCategoryLabel.takeIf { it != "None" } ?: "Broadband Router"
        }

    val displayRouterModel: String
        get() = if (hasSuppliedRouter) sanitizeInvoiceLabel(routerModel) else ""

    val displayRouterSupplier: String
        get() = if (hasSuppliedRouter) {
            sanitizeInvoiceLabel(routerSupplier).ifBlank { BroadbandPlanCatalog.ROUTER_SUPPLIER_LABEL }
        } else {
            ""
        }

    companion object {
        fun sanitizeInvoiceLabel(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            return trimmed
                .replace(Regex("(?i)\\(\\s*no\\s+extra\\s+gst\\s*\\)"), "(All-Inclusive)")
                .replace(Regex("(?i)no\\s+extra\\s+gst"), "Zero GST")
                .replace(Regex("(?i)\\bextra\\s+bill\\s*\\(\\s*plan\\s*\\)"), "Broadband Internet Subscription")
                .replace(Regex("(?i)\\bextra\\s+bill\\b"), "Broadband Internet Subscription")
                .replace(Regex("(?i)\\bextra\\s+fiber\\s+cable\\b"), "Additional Fiber Cable")
                .replace(Regex("(?i)\\bextra\\b"), "Additional")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
        }
    }
}
