package com.oneclick.adminsync.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.oneclick.adminsync.MainActivity
import com.oneclick.adminsync.R
import com.oneclick.adminsync.data.model.CustomerActivityItem
import com.oneclick.adminsync.data.model.ReferralRewardItem
import com.oneclick.adminsync.data.model.ServiceRequestItem
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object AdminAlertNotifier {
    const val CHANNEL_ID = "oneclick_urgent_alerts"
    const val MONITOR_CHANNEL_ID = "admin_sync_monitor_channel"

    private const val CHANNEL_NAME = "Admin Instant Alerts"
    private const val CHANNEL_DESC =
        "High-priority lock-screen alerts with sound & vibration for Renewals, Bookings, IPTV, and Payments"
    private const val MONITOR_CHANNEL_NAME = "24×7 Background Alert Sync"
    private const val MONITOR_CHANNEL_DESC =
        "Keeps real-time OneClickAdmin_Sync listener active in the background"

    private const val WAKE_LOCK_TIMEOUT_MS = 5000L
    private const val DEDUP_WINDOW_MS = 120_000L
    private const val MAX_DEDUP_ENTRIES = 250

    private val VIBRATION_PATTERN = longArrayOf(0, 500, 200, 500, 200, 700)
    private val recentAlertTimestamps = ConcurrentHashMap<String, Long>()

    data class AdminAlertEvent(
        val title: String,
        val body: String,
        val openTab: String? = null,
        val timestamp: Long = System.currentTimeMillis(),
        val docCollection: String = "",
        val docId: String = "",
        val extraSeenKeys: List<String> = emptyList()
    )

    val currentAlertEventState = kotlinx.coroutines.flow.MutableStateFlow<AdminAlertEvent?>(null)

    fun markFirestoreDocSeenBestEffort(
        context: Context,
        collection: String,
        docId: String,
        vararg extraKeys: String?
    ) {
        val cleanCol = collection.trim()
        val cleanId = docId.trim()
        AlertStateStore.markDocSeen(context, cleanCol, cleanId, *extraKeys)
        if (cleanCol.isBlank() || cleanId.isBlank()) return
        try {
            FirebaseFirestore.getInstance()
                .collection(cleanCol)
                .document(cleanId)
                .set(
                    mapOf(
                        "adminSeen" to true,
                        "adminSeenAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
        } catch (e: Exception) {
            Log.w("AdminAlertNotifier", "Best-effort adminSeen sync failed for $cleanCol/$cleanId: ${e.message}")
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            // 1. High-priority WhatsApp-style urgent lock-screen alert channel
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val audioAttrs = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .build()

                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESC
                    enableLights(true)
                    enableVibration(true)
                    vibrationPattern = VIBRATION_PATTERN
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setSound(soundUri, audioAttrs)
                    setShowBadge(true)
                }
                manager.createNotificationChannel(channel)
            }

            // 2. Quiet persistent channel for the foreground monitor service
            if (manager.getNotificationChannel(MONITOR_CHANNEL_ID) == null) {
                val monitorChannel = NotificationChannel(
                    MONITOR_CHANNEL_ID,
                    MONITOR_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = MONITOR_CHANNEL_DESC
                    setShowBadge(false)
                    enableVibration(false)
                    enableLights(false)
                    lockscreenVisibility = Notification.VISIBILITY_SECRET
                }
                manager.createNotificationChannel(monitorChannel)
            }
        }
    }

    fun buildMonitorNotification(context: Context): Notification {
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            9001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, MONITOR_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("OneClickAdmin_Sync • 24×7 Live")
            .setContentText("Listening for instant customer payments, bookings & tickets")
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun shouldEmitAlert(dedupKey: String): Boolean {
        if (dedupKey.isBlank()) return true
        val now = System.currentTimeMillis()
        if (recentAlertTimestamps.size > MAX_DEDUP_ENTRIES) {
            val cutoff = now - DEDUP_WINDOW_MS
            recentAlertTimestamps.entries.removeIf { it.value < cutoff }
        }
        val previous = recentAlertTimestamps.putIfAbsent(dedupKey, now)
        if (previous == null) return true
        return if (now - previous >= DEDUP_WINDOW_MS) {
            recentAlertTimestamps[dedupKey] = now
            true
        } else {
            false
        }
    }

    fun notifyServiceRequest(context: Context, request: ServiceRequestItem) {
        if (request.deletedByAdmin || request.adminSeen) return
        if (AlertStateStore.isDeleted(context, "service_requests", request.id)) return
        if (AlertStateStore.isDocSeen(context, "service_requests", request.id, "req_${request.id}")) return
        if (!shouldEmitAlert("req_${request.id}")) return

        markFirestoreDocSeenBestEffort(context, "service_requests", request.id, "req_${request.id}")
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = ("req_${request.id}").hashCode(),
            title = request.notificationTitle,
            body = request.notificationBody,
            openTab = "requests",
            docCollection = "service_requests",
            docId = request.id,
            extraSeenKeys = listOf("req_${request.id}")
        )
    }

    fun notifyReferralReward(context: Context, referral: ReferralRewardItem) {
        if (referral.deletedByAdmin || referral.adminSeen) return
        if (AlertStateStore.isDeleted(context, "referrals", referral.id)) return
        if (AlertStateStore.isDocSeen(context, "referrals", referral.id, "ref_${referral.id}")) return
        if (!shouldEmitAlert("ref_${referral.id}")) return

        markFirestoreDocSeenBestEffort(context, "referrals", referral.id, "ref_${referral.id}")
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = ("ref_${referral.id}").hashCode(),
            title = referral.notificationTitle,
            body = referral.notificationBody,
            openTab = "referrals",
            docCollection = "referrals",
            docId = referral.id,
            extraSeenKeys = listOf("ref_${referral.id}")
        )
    }

    fun notifyCustomerActivity(context: Context, activity: CustomerActivityItem) {
        if (activity.deletedByAdmin || activity.adminSeen) return
        if (AlertStateStore.isDeleted(context, "customer_activities", activity.id)) return
        if (AlertStateStore.isDocSeen(context, "customer_activities", activity.id, "act_${activity.id}")) return
        if (!shouldEmitAlert("act_${activity.id}")) return

        markFirestoreDocSeenBestEffort(context, "customer_activities", activity.id, "act_${activity.id}")
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = ("act_${activity.id}").hashCode(),
            title = "📌 ${activity.displayTitle}",
            body = activity.displayBody,
            openTab = "requests",
            docCollection = "customer_activities",
            docId = activity.id,
            extraSeenKeys = listOf("act_${activity.id}")
        )
    }

    fun notifyCustomerEntry(context: Context, entry: UnifiedCustomerEntry) {
        if (entry.deletedByAdmin || entry.adminSeen) return
        if (AlertStateStore.isDeleted(context, entry.collection, entry.id)) return
        if (AlertStateStore.isBlockedNonCompletedStatus(entry.status)) return
        val extraKey = "entry_${entry.collection}_${entry.id}"
        if (AlertStateStore.isDocSeen(context, entry.collection, entry.id, extraKey)) return
        if (!shouldEmitAlert(extraKey)) return

        markFirestoreDocSeenBestEffort(context, entry.collection, entry.id, extraKey)
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = extraKey.hashCode(),
            title = entry.notificationTitle,
            body = entry.notificationBody,
            openTab = "customers",
            docCollection = entry.collection,
            docId = entry.id,
            extraSeenKeys = listOf(extraKey)
        )
    }

    fun notifyTransactionItem(context: Context, item: TransactionItem) {
        if (item.deletedByAdmin || item.adminSeen) return
        if (AlertStateStore.isDeleted(context, item.collection, item.id)) return

        // Strictly real & completed payments only (block pending, initiated, in_process, not_processed, failed, test)
        if (!item.isTicket && item.collection != "bookings") {
            if (!item.isStrictCompletedRealPayment) return
        } else if (item.collection == "bookings") {
            if (item.isTestPayment || AlertStateStore.isBlockedNonCompletedStatus(item.paymentStatus) ||
                item.status.equals("failed", ignoreCase = true) ||
                item.status.equals("cancelled", ignoreCase = true)
            ) {
                return
            }
        }

        val trackId = deriveTrackId(item)
        val invoiceNo = item.displayInvoiceNo
        val dedupKey = "txn_${item.collection}_${item.id.ifBlank { trackId }}"
        val trackKey = trackId.takeIf { it.isNotBlank() }?.let { "track_$it" }
        val invKey = invoiceNo.takeIf { it.isNotBlank() }?.let { "inv_$it" }

        if (AlertStateStore.isDocSeen(context, item.collection, item.id, dedupKey, trackKey, invKey)) return
        if (!shouldEmitAlert(dedupKey)) return
        if (trackKey != null && !shouldEmitAlert(trackKey)) return

        val amountStr = item.amount.toInt().toString()
        val mode = item.paymentMethod.ifBlank { "UPI" }
        val userId = item.userId.ifBlank { "-" }
        val name = item.customerName.ifBlank { "Customer" }
        val plan = item.planType.ifBlank { item.displayDescription }
        val utr = item.utrId.ifBlank { item.id.ifBlank { "-" } }

        val (title, body, openTab) = when {
            item.isIptvActivation -> {
                Triple(
                    "📺 $trackId • One IPTV Activation",
                    "User ID: $userId | Name: $name | Mobile: ${item.mobileNumber.ifBlank { "-" }} | Plan: $plan | Source: ${item.source} | Status: ${item.status}",
                    "payments"
                )
            }
            item.isTicket -> {
                val issue = item.description.ifBlank { item.planType.ifBlank { "Support Complaint" } }
                Triple(
                    "🎫 $trackId • Support Ticket",
                    "User ID: $userId | Name: $name | Mobile: ${item.mobileNumber.ifBlank { "-" }} | Issue: $issue",
                    "payments"
                )
            }
            item.isBooking -> {
                Triple(
                    "🆕 $trackId • New Booking ₹$amountStr",
                    "Name: $name | Mobile: ${item.mobileNumber.ifBlank { "-" }} | Plan: $plan | Area: ${item.displayAddress} | Mode: $mode | UTR: $utr | Invoice: $invoiceNo",
                    "customers"
                )
            }
            else -> {
                Triple(
                    "💰 $trackId • ₹$amountStr Paid ($mode)",
                    "User ID: $userId | Name: $name | Plan: $plan | Amount: ₹$amountStr | Mode: $mode | UTR: $utr | Invoice: $invoiceNo",
                    "payments"
                )
            }
        }

        val extraKeys = listOfNotNull(dedupKey, trackKey, invKey)
        markFirestoreDocSeenBestEffort(context, item.collection, item.id, *extraKeys.toTypedArray())
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = dedupKey.hashCode(),
            title = title,
            body = body,
            openTab = openTab,
            docCollection = item.collection,
            docId = item.id,
            extraSeenKeys = extraKeys
        )
    }

    fun notifyTransaction(context: Context, title: String, body: String, notificationKey: String) {
        val key = "txn_$notificationKey"
        if (AlertStateStore.isSeen(context, key, notificationKey)) return
        if (!shouldEmitAlert(key)) return
        AlertStateStore.markSeen(context, key, notificationKey)
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = key.hashCode(),
            title = title,
            body = body,
            openTab = "payments",
            extraSeenKeys = listOf(key, notificationKey)
        )
    }

    fun notifyFcmAlert(context: Context, data: Map<String, String>) {
        val isManualTestAlert = data["isManualTestAlert"].equals("true", ignoreCase = true)
        val trackId = data["trackId"].orEmpty().trim()
        val invoiceNo = data["invoiceNo"].orEmpty().trim()
        val userId = data["userId"].orEmpty().trim()
        val customerName = data["customerName"].orEmpty().trim()
        val mobile = data["mobile"].orEmpty().trim()
        val area = data["area"].orEmpty().trim()
        val planPackage = data["planPackage"].orEmpty().trim()
        val amount = data["amount"].orEmpty().trim()
        val paymentMethod = data["paymentMethod"].orEmpty().trim()
        val utr = data["utr"].orEmpty().trim()
        val requestDetail = data["requestDetail"].orEmpty().trim()
        val customTitle = data["title"].orEmpty().trim()
        val customBody = data["body"].orEmpty().trim()
        val docCol = data["collection"].orEmpty().trim()
        val docId = data["docId"].orEmpty().trim()
        val downloadUrl = data["downloadUrl"].orEmpty().trim()
        val versionName = data["versionName"].orEmpty().trim()
        val versionCode = data["versionCode"].orEmpty().trim()
        val typeUpper = data["type"].orEmpty().uppercase(Locale.ROOT)
        val trackUpper = trackId.uppercase(Locale.ROOT)
        val isAppUpdate = typeUpper == "APP_UPDATE" || downloadUrl.isNotBlank()

        val rawStatus = data["paymentStatus"].orEmpty().trim().ifBlank { data["status"].orEmpty().trim() }
        val isPaymentPush = !isAppUpdate && (
            trackUpper.startsWith("RENEW/") ||
                typeUpper.contains("PAY") ||
                typeUpper.contains("RENEW") ||
                typeUpper.contains("TXN") ||
                (!trackUpper.startsWith("NEW/") &&
                    !typeUpper.contains("BOOK") &&
                    !trackUpper.startsWith("COMP/") &&
                    !trackUpper.startsWith("REQ/") &&
                    !typeUpper.contains("TICKET") &&
                    !typeUpper.contains("COMPLAINT") &&
                    !typeUpper.contains("REQUEST") &&
                    !trackUpper.startsWith("IPTV/") &&
                    !typeUpper.contains("IPTV") &&
                    (amount.isNotBlank() || paymentMethod.isNotBlank() || utr.isNotBlank()))
            )

        if (!isManualTestAlert) {
            if (data["deletedByAdmin"].equals("true", ignoreCase = true) ||
                AlertStateStore.isDeleted(context, docCol, docId)
            ) {
                return
            }

            val isTestFlag = data["isTest"].equals("true", ignoreCase = true) ||
                data["isTestPayment"].equals("true", ignoreCase = true) ||
                userId.equals("roshandemo", ignoreCase = true) ||
                trackUpper.startsWith("TEST/") ||
                invoiceNo.startsWith("OCF-TEST-", ignoreCase = true)

            if (isPaymentPush) {
                if (isTestFlag) return
                if (!AlertStateStore.isStrictCompletedPaymentStatus(rawStatus)) return
                val combinedText = "$customTitle $customBody".lowercase(Locale.ROOT)
                if (combinedText.contains("pending") ||
                    combinedText.contains("failed") ||
                    combinedText.contains("initiated") ||
                    combinedText.contains("in process") ||
                    combinedText.contains("in_process") ||
                    combinedText.contains("not processed") ||
                    combinedText.contains("not_processed") ||
                    combinedText.contains("unpaid")
                ) {
                    return
                }
            } else if (!isAppUpdate &&
                (AlertStateStore.isBlockedNonCompletedStatus(data["paymentStatus"]) ||
                    AlertStateStore.isBlockedNonCompletedStatus(data["status"]))
            ) {
                return
            }

            if (data["adminSeen"].equals("true", ignoreCase = true)) return
        }

        val trackKey = trackId.takeIf { it.isNotBlank() }?.let { "track_$it" }
        val invKey = invoiceNo.takeIf { it.isNotBlank() }?.let { "inv_$it" }
        val fcmDocKey = docId.takeIf { it.isNotBlank() }?.let { "fcm_$it" }

        val dedupSeed = when {
            isManualTestAlert -> "manual_test_${System.currentTimeMillis()}"
            isAppUpdate -> "app_update_${versionCode}_${versionName}"
            trackKey != null -> trackKey
            invKey != null -> invKey
            fcmDocKey != null -> fcmDocKey
            else -> "fcm_${customTitle}_${customerName}_${amount}_${utr}"
        }

        if (!isManualTestAlert) {
            if (AlertStateStore.isDocSeen(context, docCol, docId, dedupSeed, trackKey, invKey, fcmDocKey)) {
                return
            }
            if (!shouldEmitAlert(dedupSeed)) return
        }

        val (title, body, openTab) = when {
            isAppUpdate -> {
                val t = customTitle.ifBlank { "🚀 New Update Available${if (versionName.isNotBlank()) " ($versionName)" else ""}" }
                val b = customBody.ifBlank { "Tap 'Download Now' to install OneClickAdmin_Sync update instantly." }
                Triple(t, b, "payments")
            }

            trackUpper.startsWith("RENEW/") || typeUpper.contains("RENEW") -> {
                val t = customTitle.ifBlank {
                    "💰 ${trackId.ifBlank { "RENEW" }} • ₹${amount.ifBlank { "0" }} Paid (${paymentMethod.ifBlank { "Online" }})"
                }
                val b = customBody.ifBlank {
                    buildString {
                        append("User ID: ${userId.ifBlank { "-" }}")
                        append(" | Name: ${customerName.ifBlank { "Customer" }}")
                        if (planPackage.isNotBlank()) append(" | Plan: $planPackage")
                        if (amount.isNotBlank()) append(" | Amount: ₹$amount")
                        if (paymentMethod.isNotBlank()) append(" | Mode: $paymentMethod")
                        if (utr.isNotBlank()) append(" | UTR: $utr")
                        if (invoiceNo.isNotBlank()) append(" | Invoice: $invoiceNo")
                    }
                }
                Triple(t, b, "payments")
            }

            trackUpper.startsWith("NEW/") || typeUpper.contains("BOOK") || typeUpper.contains("NEW") -> {
                val t = customTitle.ifBlank {
                    "🆕 ${trackId.ifBlank { "NEW" }} • New Booking ₹${amount.ifBlank { "300" }}"
                }
                val b = customBody.ifBlank {
                    buildString {
                        append("Name: ${customerName.ifBlank { "Customer" }}")
                        if (mobile.isNotBlank()) append(" | Mobile: $mobile")
                        if (planPackage.isNotBlank()) append(" | Plan: $planPackage")
                        if (area.isNotBlank()) append(" | Area: $area")
                        if (paymentMethod.isNotBlank()) append(" | Mode: $paymentMethod")
                        if (utr.isNotBlank()) append(" | UTR: $utr")
                        if (invoiceNo.isNotBlank()) append(" | Invoice: $invoiceNo")
                    }
                }
                Triple(t, b, "customers")
            }

            trackUpper.startsWith("IPTV/") || typeUpper.contains("IPTV") -> {
                val t = customTitle.ifBlank {
                    "📺 ${trackId.ifBlank { "IPTV" }} • One IPTV Activation"
                }
                val b = customBody.ifBlank {
                    buildString {
                        append("User ID: ${userId.ifBlank { "-" }}")
                        append(" | Name: ${customerName.ifBlank { "Customer" }}")
                        if (mobile.isNotBlank()) append(" | Mobile: $mobile")
                        if (planPackage.isNotBlank()) append(" | Pack: $planPackage")
                        if (amount.isNotBlank()) append(" | Amount: ₹$amount")
                        if (requestDetail.isNotBlank()) append(" | Detail: $requestDetail")
                    }
                }
                Triple(t, b, "payments")
            }

            trackUpper.startsWith("COMP/") || trackUpper.startsWith("REQ/") ||
                typeUpper.contains("COMPLAINT") || typeUpper.contains("TICKET") || typeUpper.contains("REQUEST") -> {
                val icon = if (trackUpper.startsWith("COMP/") || typeUpper.contains("COMPLAINT") || typeUpper.contains("TICKET")) "🎫" else "📌"
                val t = customTitle.ifBlank {
                    "$icon ${trackId.ifBlank { "ALERT" }} • ${requestDetail.take(40).ifBlank { "Customer Alert" }}"
                }
                val b = customBody.ifBlank {
                    buildString {
                        append("User ID: ${userId.ifBlank { "-" }}")
                        append(" | Name: ${customerName.ifBlank { "Customer" }}")
                        if (mobile.isNotBlank()) append(" | Mobile: $mobile")
                        if (requestDetail.isNotBlank()) append(" | Detail: $requestDetail")
                    }
                }
                Triple(t, b, if (trackUpper.startsWith("REQ/")) "requests" else "payments")
            }

            else -> {
                val t = customTitle.ifBlank {
                    val label = trackId.ifBlank { "OneClick Alert" }
                    if (amount.isNotBlank()) "💰 $label • ₹$amount (${paymentMethod.ifBlank { "Online" }})"
                    else "🔔 $label • ${customerName.ifBlank { "New Activity" }}"
                }
                val b = customBody.ifBlank {
                    listOfNotNull(
                        userId.takeIf { it.isNotBlank() }?.let { "User ID: $it" },
                        customerName.takeIf { it.isNotBlank() }?.let { "Name: $it" },
                        planPackage.takeIf { it.isNotBlank() }?.let { "Plan: $it" },
                        amount.takeIf { it.isNotBlank() }?.let { "Amount: ₹$it" },
                        paymentMethod.takeIf { it.isNotBlank() }?.let { "Mode: $it" },
                        utr.takeIf { it.isNotBlank() }?.let { "UTR: $it" },
                        invoiceNo.takeIf { it.isNotBlank() }?.let { "Invoice: $it" },
                        requestDetail.takeIf { it.isNotBlank() }?.let { "Detail: $it" }
                    ).joinToString(" | ").ifBlank { "New update received in OneClickAdmin_Sync." }
                }
                Triple(t, b, data["openTab"]?.takeIf { it.isNotBlank() } ?: "payments")
            }
        }

        val extraKeys = if (!isManualTestAlert) {
            listOfNotNull(dedupSeed, trackKey, invKey, fcmDocKey)
        } else {
            emptyList()
        }
        if (!isManualTestAlert) {
            markFirestoreDocSeenBestEffort(context, docCol, docId, *extraKeys.toTypedArray())
        }

        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = dedupSeed.hashCode(),
            title = title,
            body = body,
            openTab = openTab,
            isAppUpdate = isAppUpdate,
            downloadUrl = downloadUrl,
            versionName = versionName,
            versionCode = versionCode,
            docCollection = if (isManualTestAlert) "" else docCol,
            docId = if (isManualTestAlert) "" else docId,
            extraSeenKeys = extraKeys
        )
    }

    private fun deriveTrackId(item: TransactionItem): String {
        val prefix = when {
            item.isIptvActivation -> "IPTV"
            item.isTicket -> "COMP"
            item.isBooking -> "NEW"
            else -> "RENEW"
        }
        val suffix = item.displayInvoiceNo.removePrefix("OCF-")
            .ifBlank { item.id.filter { it.isLetterOrDigit() }.takeLast(5).uppercase(Locale.ROOT) }
            .takeLast(5)
        return "$prefix/$suffix"
    }

    fun triggerSoundVibrationAndWake(context: Context) {
        // 1. Crisp alert tone
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
        } catch (_: Exception) {
        }

        // 2. API-safe heavy vibration pattern
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(VIBRATION_PATTERN, -1)
                }
            }
        } catch (_: Exception) {
        }

        // 3. 5-second WakeLock to light up the screen immediately on lock-screen alerts
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (!pm.isInteractive) {
                @Suppress("DEPRECATION")
                val wakeLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "OneClickAdminSync:RequestAlertWakeLock"
                )
                wakeLock.setReferenceCounted(false)
                wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        } catch (e: Exception) {
            Log.w("AdminAlertNotifier", "WakeLock unavailable: ${e.message}")
        }
    }

    private fun postLockScreenNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        openTab: String = "requests",
        isAppUpdate: Boolean = false,
        downloadUrl: String = "",
        versionName: String = "",
        versionCode: String = "",
        docCollection: String = "",
        docId: String = "",
        extraSeenKeys: List<String> = emptyList()
    ) {
        ensureChannel(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                Log.w("AdminAlertNotifier", "POST_NOTIFICATIONS not granted yet")
                return
            }
        }

        try {
            currentAlertEventState.value = AdminAlertEvent(
                title = title,
                body = body,
                openTab = openTab,
                timestamp = System.currentTimeMillis(),
                docCollection = docCollection,
                docId = docId,
                extraSeenKeys = extraSeenKeys
            )

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_tab", openTab)
                putExtra("alert_title", title)
                putExtra("alert_body", body)
                if (isAppUpdate) {
                    putExtra("autoStartUpdate", true)
                    if (downloadUrl.isNotBlank()) putExtra("downloadUrl", downloadUrl)
                    if (versionName.isNotBlank()) putExtra("versionName", versionName)
                    if (versionCode.isNotBlank()) putExtra("versionCode", versionCode)
                }
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val actionIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("autoStartUpdate", true)
                if (downloadUrl.isNotBlank()) putExtra("downloadUrl", downloadUrl)
                if (versionName.isNotBlank()) putExtra("versionName", versionName)
                if (versionCode.isNotBlank()) putExtra("versionCode", versionCode)
            }
            val actionPendingIntent = PendingIntent.getActivity(
                context,
                notificationId + 1000,
                actionIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setDefaults(NotificationCompat.DEFAULT_LIGHTS or NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
                .setSound(soundUri)
                .setVibrate(VIBRATION_PATTERN)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setFullScreenIntent(pendingIntent, true)

            if (isAppUpdate) {
                builder.addAction(
                    android.R.drawable.stat_sys_download_done,
                    "⬇️ Download Now",
                    actionPendingIntent
                )
            }

            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            Log.w("AdminAlertNotifier", "Notification permission denied: ${e.message}")
        } catch (e: Exception) {
            Log.e("AdminAlertNotifier", "Failed to show notification", e)
        }
    }

    fun cleanupInvalidFcmToken(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        AdminAlertMessagingService.cleanupFcmTokenOnLogout(context, onComplete)
    }
}
