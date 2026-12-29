package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

enum class CustomerLogIntent(val badgeText: String, val filterKey: String) {
    GATEWAY_TEST("🧪 TEST ₹10", "TEST ₹10"),
    BOOK_300("🆕 Book ₹300", "Book ₹300"),
    RENEW_PLAN("⚡ Renew Plan", "Renew"),
    IPTV("📺 IPTV", "IPTV"),
    LOGIN("🔑 Login", "Login"),
    COMPLAINT("🛠️ Complaint", "Complaint"),
    GENERAL("📝 Activity", "Activity")
}

data class CustomerLogItem(
    val id: String = "",
    val sourceRaw: String = "Website",
    val isTest: Boolean = false,
    val category: String = "",
    val gateway: String = "",
    val status: String = "",
    val utr: String = "",
    val trackId: String = "",
    val invoiceNo: String = "",
    val customerName: String = "",
    val userId: String = "",
    val mobileNumber: String = "",
    val locationArea: String = "",
    val intentRaw: String = "",
    val actionRaw: String = "",
    val fieldName: String = "",
    val typedText: String = "",
    val isTypingEvent: Boolean = false,
    val timestamp: Timestamp = Timestamp.now(),
    val expiresAtMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val deletedByAdmin: Boolean = false
) {
    val isFiberApp: Boolean
        get() {
            val s = sourceRaw.lowercase()
            return s.contains("adminsync") || s.contains("fiber") || s.contains("app") ||
                s.contains("android") || s.contains("mobile") || s.contains("oneclicknetapp")
        }

    val isTestPaymentLog: Boolean
        get() = isTest ||
            userId.equals("roshandemo", ignoreCase = true) ||
            category.contains("test", ignoreCase = true) ||
            intentRaw.contains("test", ignoreCase = true) ||
            trackId.startsWith("TEST/", ignoreCase = true) ||
            typedText.contains("Gateway Test", ignoreCase = true)

    val resolvedCreatedAtMs: Long
        get() = when {
            createdAtMs > 0L -> createdAtMs
            else -> timestamp.seconds * 1000L + timestamp.nanoseconds / 1_000_000L
        }

    fun isExpiredTestLog(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isTestPaymentLog) return false
        if (expiresAtMs > 0L && nowMs >= expiresAtMs) return true
        val created = resolvedCreatedAtMs
        return created > 0L && (nowMs - created) >= TEST_PAYMENT_TTL_MS
    }

    val sourceBadge: String
        get() = if (isFiberApp) "📱 Mobile App" else "🌐 Website"

    val intent: CustomerLogIntent
        get() {
            if (isTestPaymentLog) return CustomerLogIntent.GATEWAY_TEST
            val combined = "$intentRaw $actionRaw $fieldName $typedText".lowercase()
            return when {
                combined.contains("book") || combined.contains("300") ||
                    combined.contains("new connection") || combined.contains("install") -> CustomerLogIntent.BOOK_300
                combined.contains("iptv") || combined.contains("set top") -> CustomerLogIntent.IPTV
                combined.contains("renew") || combined.contains("recharge") ||
                    combined.contains("plan") || combined.contains("pay") -> CustomerLogIntent.RENEW_PLAN
                combined.contains("login") || combined.contains("otp") ||
                    combined.contains("signin") || combined.contains("sign in") -> CustomerLogIntent.LOGIN
                combined.contains("complaint") || combined.contains("ticket") ||
                    combined.contains("support") || combined.contains("mac") ||
                    combined.contains("wifi") || combined.contains("address") -> CustomerLogIntent.COMPLAINT
                else -> CustomerLogIntent.GENERAL
            }
        }

    val isTypingLead: Boolean
        get() {
            val actionLower = actionRaw.lowercase()
            return isTypingEvent ||
                typedText.isNotEmpty() ||
                actionLower.contains("type") ||
                actionLower.contains("typing") ||
                actionLower.contains("input") ||
                actionLower.contains("draft") ||
                actionLower.contains("partial")
        }

    val safePhoneDigits: String
        get() = mobileNumber.filter { it.isDigit() }

    val hasCallableMobile: Boolean
        get() = safePhoneDigits.length >= 10

    val whatsAppUrl: String
        get() {
            val digits = safePhoneDigits
            if (digits.length < 10) return ""
            val normalized = if (digits.length == 10) "91$digits" else digits
            return "https://wa.me/$normalized"
        }

    val identityTitle: String
        get() {
            val parts = listOfNotNull(
                customerName.trim().takeIf { it.isNotBlank() && !it.equals("Guest", ignoreCase = true) },
                userId.trim().takeIf { it.isNotBlank() },
                mobileNumber.trim().takeIf { it.isNotBlank() }
            )
            return if (parts.isEmpty()) "Guest Visitor" else parts.joinToString(" • ")
        }
}
