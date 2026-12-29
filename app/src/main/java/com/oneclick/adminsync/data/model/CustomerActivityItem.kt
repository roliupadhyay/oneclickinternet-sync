package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

data class CustomerActivityItem(
    val id: String = "",
    val activityType: String = "Activity",
    val title: String = "",
    val customerName: String = "Customer",
    val userId: String = "",
    val mobileNumber: String = "",
    val description: String = "",
    val amount: Double = 0.0,
    val status: String = "",
    val timestamp: Timestamp = Timestamp.now(),
    val adminSeen: Boolean = false,
    val deletedByAdmin: Boolean = false
) {
    val displayTitle: String
        get() = title.ifBlank {
            val lower = activityType.lowercase()
            when {
                lower.contains("login") -> "Customer Login"
                lower.contains("book") -> "New Booking"
                lower.contains("renew") -> "Plan Renewal"
                lower.contains("pay") -> "Payment Activity"
                lower.contains("address") -> "Address Update"
                lower.contains("wifi") || lower.contains("password") -> "Wi-Fi Password Request"
                lower.contains("mac") -> "MAC Reset Request"
                else -> activityType.ifBlank { "Customer Activity" }
            }
        }

    val displayBody: String
        get() {
            val idPart = if (userId.isNotBlank()) " ($userId)" else ""
            val detail = when {
                description.isNotBlank() -> description
                amount > 0.0 -> "Amount: ₹${amount.toInt()}"
                mobileNumber.isNotBlank() -> "Mobile: $mobileNumber"
                else -> displayTitle
            }
            return "$customerName$idPart • $detail"
        }
}
