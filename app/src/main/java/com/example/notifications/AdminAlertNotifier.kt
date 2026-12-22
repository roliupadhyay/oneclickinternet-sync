package com.example.notifications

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
import com.example.MainActivity
import com.example.R
import com.example.data.model.CustomerActivityItem
import com.example.data.model.ServiceRequestItem

object AdminAlertNotifier {
    const val CHANNEL_ID = "admin_sync_requests_channel"
    private const val CHANNEL_NAME = "Customer Requests & Live Alerts"
    private const val CHANNEL_DESC = "High-priority lock-screen alerts for Address Update, Wi-Fi Password, MAC Reset, Payments, and Bookings"
    private val VIBRATION_PATTERN = longArrayOf(0, 350, 150, 350, 150, 450)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing != null) return

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttrs = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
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
    }

    fun notifyServiceRequest(context: Context, request: ServiceRequestItem) {
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = ("req_${request.id}").hashCode(),
            title = request.notificationTitle,
            body = request.notificationBody
        )
    }

    fun notifyCustomerActivity(context: Context, activity: CustomerActivityItem) {
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = ("act_${activity.id}").hashCode(),
            title = "📌 ${activity.displayTitle}",
            body = activity.displayBody
        )
    }

    fun notifyCustomerEntry(context: Context, entry: com.example.data.model.UnifiedCustomerEntry) {
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = ("entry_${entry.collection}_${entry.id}").hashCode(),
            title = entry.notificationTitle,
            body = entry.notificationBody,
            openTab = "customers"
        )
    }

    fun notifyTransaction(context: Context, title: String, body: String, notificationKey: String) {
        triggerSoundVibrationAndWake(context)
        postLockScreenNotification(
            context = context,
            notificationId = ("txn_$notificationKey").hashCode(),
            title = title,
            body = body,
            openTab = "payments"
        )
    }

    fun triggerSoundVibrationAndWake(context: Context) {
        // 1. Crisp alert tone
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
        } catch (_: Exception) {
        }

        // 2. API-safe vibration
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

        // 3. Brief WakeLock to wake screen on lock-screen alert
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
                wakeLock.acquire(4000L)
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
        openTab: String = "requests"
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
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("open_tab", openTab)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setDefaults(NotificationCompat.DEFAULT_LIGHTS)
                .setSound(soundUri)
                .setVibrate(VIBRATION_PATTERN)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (e: SecurityException) {
            Log.w("AdminAlertNotifier", "Notification permission denied: ${e.message}")
        } catch (e: Exception) {
            Log.e("AdminAlertNotifier", "Failed to show notification", e)
        }
    }
}
