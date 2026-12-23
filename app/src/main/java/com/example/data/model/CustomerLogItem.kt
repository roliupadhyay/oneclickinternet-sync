package com.example.data.model

import com.google.firebase.Timestamp

enum class CustomerLogIntent(val badgeText: String, val filterKey: String) {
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
    val customerName: String = "",
    val userId: String = "",
    val mobileNumber: String = "",
    val locationArea: String = "",
    val intentRaw: String = "",
    val actionRaw: String = "",
    val fieldName: String = "",
    val typedText: String = "",
    val isTypingEvent: Boolean = false,
    val timestamp: Timestamp = Timestamp.now()
) {
    val isFiberApp: Boolean
        get() {
            val s = sourceRaw.lowercase()
            return s.contains("fiber") || s.contains("app") || s.contains("android") ||
                s.contains("mobile") || s.contains("oneclicknetapp")
        }

    val sourceBadge: String
        get() = if (isFiberApp) "Fiber App" else "Website"

    val intent: CustomerLogIntent
        get() {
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
