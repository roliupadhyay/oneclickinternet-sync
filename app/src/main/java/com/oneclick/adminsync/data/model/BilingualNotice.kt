package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp
import java.util.Locale

enum class NoticeTargetAudience(val label: String, val subtitle: String) {
    BROADCAST(
        label = "All Customers / Area",
        subtitle = "FCM topic \"all_customers\" with Kalyan East area tag"
    ),
    SINGLE_USER(
        label = "Single Customer User ID",
        subtitle = "Direct FCM topic \"customer_{userId}\" & targeted pop-up"
    )
}

enum class NoticeType(
    val key: String,
    val label: String,
    val shortLabel: String
) {
    SERVICE_ALERT(
        key = "service_alert",
        label = "⚠️ Service / Fiber Cut Alert",
        shortLabel = "⚠️ Fiber Alert"
    ),
    PLAN_OFFER(
        key = "plan_offer",
        label = "🎉 New Plan / Special Offer",
        shortLabel = "🎉 Plan Offer"
    ),
    PERSONAL_REMINDER(
        key = "personal_reminder",
        label = "🔔 Personal Account / Payment Reminder",
        shortLabel = "🔔 Reminder"
    );

    companion object {
        fun fromKey(raw: String): NoticeType {
            val s = raw.trim().lowercase()
            return when {
                s.contains("offer") || s.contains("plan") -> PLAN_OFFER
                s.contains("remind") || s.contains("personal") || s.contains("payment") -> PERSONAL_REMINDER
                else -> SERVICE_ALERT
            }
        }
    }
}

data class NoticeTemplate(
    val id: String,
    val chipLabel: String,
    val type: NoticeType,
    val titleEn: String,
    val titleMr: String,
    val messageEn: String,
    val messageMr: String,
    val bilingualPreview: String
)

object NoticeConstants {
    val KALYAN_EAST_AREAS = listOf(
        "All Kalyan East (421306)",
        "Katemanivali",
        "Tisgaon Naka",
        "Kolsewadi",
        "Chakkinaka",
        "Netivali",
        "Poona Link Road",
        "Hajimalang Road",
        "Vitthalwadi East",
        "Lokgram / Suchak Naka",
        "Hanuman Nagar"
    )

    val QUICK_TEMPLATES = listOf(
        NoticeTemplate(
            id = "fiber_maintenance",
            chipLabel = "⚠️ Fiber Maintenance Alert",
            type = NoticeType.SERVICE_ALERT,
            titleEn = "⚠️ Fiber Maintenance Alert",
            titleMr = "⚠️ महत्त्वाची सूचना: फायबर दुरुस्ती",
            messageEn = "Internet services are temporarily interrupted due to technical fiber maintenance. Services will be restored shortly.",
            messageMr = "तांत्रिक दुरुस्तीमुळे इंटरनेट सेवा तात्पुरती बंद आहे. लवकरच पूर्ववत होईल.",
            bilingualPreview = "⚠️ Fiber Maintenance Alert | महत्त्वाची सूचना: तांत्रिक दुरुस्तीमुळे इंटरनेट सेवा तात्पुरती बंद आहे. लवकरच पूर्ववत होईल."
        ),
        NoticeTemplate(
            id = "offer_200mbps_400",
            chipLabel = "🎉 200 Mbps @ ₹400/mo Offer",
            type = NoticeType.PLAN_OFFER,
            titleEn = "🎉 Special Offer! Get 200 Mbps Unlimited Fiber @ ₹400/mo*",
            titleMr = "🎉 खास ऑफर! २०० Mbps अनलिमिटेड फायबर फक्त ₹४००/महिना*",
            messageEn = "Special Offer! Upgrade or book 200 Mbps Unlimited FTTH Fiber @ ₹400/mo* in Kalyan East (421306).",
            messageMr = "खास ऑफर! २०० Mbps अनलिमिटेड फायबर फक्त ₹४००/महिना* — कल्याण पूर्व (421306).",
            bilingualPreview = "🎉 Special Offer! Get 200 Mbps Unlimited Fiber @ ₹400/mo* | खास ऑफर! २०० Mbps अनलिमिटेड फायबर फक्त ₹४००/महिना*."
        ),
        NoticeTemplate(
            id = "personal_renewal",
            chipLabel = "🔔 Personal Renewal Reminder",
            type = NoticeType.PERSONAL_REMINDER,
            titleEn = "🔔 Plan Expiry Reminder",
            titleMr = "🔔 फायबर प्लॅन नूतनीकरण आठवण",
            messageEn = "Your fiber broadband plan is expiring soon. Please recharge immediately for uninterrupted high-speed service.",
            messageMr = "तुमचा फायबर प्लॅन लवकरच संपत आहे, कृपया अखंड सेवेसाठी त्वरित रिचार्ज करा.",
            bilingualPreview = "🔔 Plan Expiry Reminder | तुमचा फायबर प्लॅन लवकरच संपत आहे, कृपया अखंड सेवेसाठी त्वरित रिचार्ज करा."
        )
    )
}

data class BilingualNotice(
    val id: String = "",
    val active: Boolean = true,
    val targetUserId: String = "",
    val fcmTopic: String = "all_customers",
    val area: String = NoticeConstants.KALYAN_EAST_AREAS.first(),
    val type: String = NoticeType.SERVICE_ALERT.key,
    val titleEn: String = "",
    val titleMr: String = "",
    val messageEn: String = "",
    val messageMr: String = "",
    val attachmentUrl: String = "",
    val attachmentName: String = "",
    val attachmentType: String = "",
    val attachmentStoragePath: String = "",
    val operatorId: String = "oneclicknet",
    val createdAt: Timestamp = Timestamp.now(),
    val pushDelivered: Boolean = false,
    val deletedByAdmin: Boolean = false
) {
    val noticeType: NoticeType get() = NoticeType.fromKey(type)
    val isSingleUser: Boolean get() = targetUserId.isNotBlank()
    val hasAttachment: Boolean get() = attachmentUrl.isNotBlank()
    val attachmentBadgeLabel: String
        get() {
            val lowerType = attachmentType.lowercase(Locale.ROOT)
            val lowerName = attachmentName.lowercase(Locale.ROOT)
            return when {
                lowerType.contains("android.package-archive") || lowerName.endsWith(".apk") -> "APK"
                lowerType.contains("pdf") || lowerName.endsWith(".pdf") -> "PDF"
                lowerType.startsWith("image/") ||
                    lowerName.endsWith(".png") ||
                    lowerName.endsWith(".jpg") ||
                    lowerName.endsWith(".jpeg") ||
                    lowerName.endsWith(".webp") -> "IMAGE"
                else -> "FILE"
            }
        }
    val resolvedFcmTopic: String
        get() = fcmTopic.ifBlank {
            if (isSingleUser) "customer_${targetUserId.trim().uppercase(Locale.ROOT)}" else "all_customers"
        }
}

data class PublishNoticeResult(
    val noticeId: String,
    val fcmTopic: String,
    val pushSent: Boolean,
    val pushStatusNote: String,
    val attachmentUrl: String = "",
    val attachmentName: String = "",
    val attachmentType: String = ""
)
