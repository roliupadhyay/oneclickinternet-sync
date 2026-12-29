package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

data class ReferralRewardItem(
    val id: String = "",
    val referralCode: String = "",
    val referrerName: String = "Customer",
    val referrerUserId: String = "",
    val referrerMobile: String = "",
    val referredName: String = "",
    val referredUserId: String = "",
    val referredMobile: String = "",
    val planName: String = "",
    val rewardLabel: String = "+1 Month FREE",
    val rewardMonths: Int = 1,
    val rewardDays: Int = 30,
    val sourceRaw: String = "Website",
    val status: String = "Pending",
    val referrerRewardApplied: Boolean = false,
    val referredRewardApplied: Boolean = false,
    val approvedBy: String = "",
    val notes: String = "",
    val previousExpiryDate: String = "",
    val newExpiryDate: String = "",
    val timestamp: Timestamp = Timestamp.now(),
    val approvedAt: Timestamp? = null,
    val adminSeen: Boolean = false,
    val deletedByAdmin: Boolean = false
) {
    val isApproved: Boolean
        get() {
            val s = status.trim().lowercase()
            return s == "approved" ||
                s == "rewarded" ||
                s == "credited" ||
                s == "active" ||
                s == "granted" ||
                s == "completed" ||
                referrerRewardApplied
        }

    val isRejected: Boolean
        get() {
            val s = status.trim().lowercase()
            return s == "rejected" || s == "declined" || s == "cancelled" || s == "invalid"
        }

    val isPending: Boolean
        get() = !isApproved && !isRejected

    val isFiberApp: Boolean
        get() {
            val s = sourceRaw.lowercase()
            return s.contains("fiber") || s.contains("app") || s.contains("android") || s.contains("mobile") || s.contains("oneclicknetapp")
        }

    val sourceBadge: String
        get() = if (isFiberApp) "Fiber App" else "Website"

    val displayCode: String
        get() = referralCode.ifBlank { referrerUserId.ifBlank { id.take(8) } }

    val displayReferrer: String
        get() {
            val base = referrerName.ifBlank { "Referrer" }
            val idPart = referrerUserId.ifBlank { referrerMobile }
            return if (idPart.isNotBlank()) "$base ($idPart)" else base
        }

    val displayReferred: String
        get() {
            val base = referredName.ifBlank { "New Customer" }
            val idPart = referredMobile.ifBlank { referredUserId }
            return if (idPart.isNotBlank()) "$base ($idPart)" else base
        }

    val displayRewardBadge: String
        get() = rewardLabel.ifBlank {
            if (rewardMonths > 1) "+$rewardMonths Months FREE" else "+1 Month FREE"
        }

    val notificationTitle: String
        get() = "🎁 Referral Reward Request • $displayRewardBadge"

    val notificationBody: String
        get() = "Code ${displayCode}: $displayReferrer referred $displayReferred ($sourceBadge)"
}
