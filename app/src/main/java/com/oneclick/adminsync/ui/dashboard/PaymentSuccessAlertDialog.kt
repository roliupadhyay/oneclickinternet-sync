package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.notifications.AlertStateStore
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import java.text.SimpleDateFormat
import java.util.Locale

object PaymentSuccessAlertPrefs {
    private const val PREFS_NAME = "oneclick_operator_prefs"
    private const val KEY_LAST_SEEN_PAID_PAYMENT_ID = "lastSeenPaidPaymentId"
    private const val KEY_LAST_SEEN_PAID_PAYMENT_TS_MS = "lastSeenPaidPaymentTsMs"

    fun getLastSeenPaidPaymentId(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_SEEN_PAID_PAYMENT_ID, "")
            .orEmpty()
            .trim()
    }

    fun getLastSeenPaidPaymentTsMs(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SEEN_PAID_PAYMENT_TS_MS, 0L)
    }

    fun isPaymentSeen(context: Context, paymentId: String, collection: String = "payments"): Boolean {
        if (paymentId.isBlank()) return false
        return getLastSeenPaidPaymentId(context) == paymentId.trim() ||
            AlertStateStore.isDocSeen(context, collection, paymentId)
    }

    fun saveLastSeenPaidPayment(
        context: Context,
        paymentId: String,
        timestampMs: Long,
        collection: String = "payments"
    ) {
        if (paymentId.isBlank()) return
        AlertStateStore.markDocSeen(context, collection, paymentId)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_SEEN_PAID_PAYMENT_ID, paymentId.trim())
            .putLong(KEY_LAST_SEEN_PAID_PAYMENT_TS_MS, timestampMs)
            .apply()
    }

    fun clearLastSeenPaidPayment(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_SEEN_PAID_PAYMENT_ID)
            .remove(KEY_LAST_SEEN_PAID_PAYMENT_TS_MS)
            .apply()
    }
}

@Composable
fun PaymentSuccessAlertDialog(
    item: TransactionItem,
    onViewA4Invoice: () -> Unit,
    onWhatsAppReceipt: () -> Unit,
    onDismiss: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        BackHandler { onDismiss() }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .testTag("payment_success_alert_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 24.dp,
            border = BorderStroke(1.5.dp, Color(0xFF10B981).copy(alpha = 0.65f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Celebratory Emerald / Navy Header Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF065F46),
                                    Color(0xFF047857),
                                    Color(0xFF1E3A8A)
                                )
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Payment Success",
                                        tint = Color(0xFFA7F3D0),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "🎉 Payment Success Alert!",
                                        color = Color.White,
                                        fontSize = 16.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.displayGatewayMode} • ${item.sourceBadgeLabel}",
                                        color = Color(0xFFD1FAE5),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("payment_success_close_icon")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss payment alert",
                                    tint = Color.White
                                )
                            }
                        }

                        // Amount + Status Strip
                        Surface(
                            color = Color.Black.copy(alpha = 0.24f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "AMOUNT RECEIVED",
                                        color = Color(0xFFA7F3D0),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.6.sp
                                    )
                                    Text(
                                        text = InvoicePdfHelper.formatInr(item.amount),
                                        color = Color.White,
                                        fontSize = 23.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Surface(
                                    color = Color(0xFF10B981),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = if (item.isTestPayment) "PAID • TEST" else "PAID ✓",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Customer & UTR Details Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PaymentAlertDetailRow(
                                label = "Customer Name",
                                value = item.customerName.ifBlank { "Subscriber" },
                                bold = true
                            )
                            PaymentAlertDetailRow(
                                label = "User ID",
                                value = item.userId.ifBlank { "-" },
                                monospace = true
                            )
                            PaymentAlertDetailRow(
                                label = "Mobile",
                                value = item.mobileNumber.ifBlank { "-" },
                                bold = true
                            )
                            PaymentAlertDetailRow(
                                label = "Plan",
                                value = InvoicePdfHelper.planPrimaryTitle(item),
                                bold = true
                            )
                            PaymentAlertDetailRow(
                                label = "Amount (₹)",
                                value = InvoicePdfHelper.formatInr(item.amount),
                                valueColor = Color(0xFF059669),
                                bold = true
                            )
                            PaymentAlertDetailRow(
                                label = "Bank UTR",
                                value = item.displayRefId,
                                valueColor = MaterialTheme.colorScheme.primary,
                                monospace = true,
                                bold = true
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.displayInvoiceNo,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = dateStr,
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Issuing Office & Email Branding Note
                    Text(
                        text = "${InvoicePdfHelper.COMPANY_FULL_ADDRESS}\nEmail: ${InvoicePdfHelper.COMPANY_EMAIL}",
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Primary 1-Tap Action Buttons
                    Button(
                        onClick = onViewA4Invoice,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("payment_success_view_invoice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "📄 View A4 Invoice",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onWhatsAppReceipt,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF16A34A),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.35f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("payment_success_whatsapp_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Chat,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "📲 WhatsApp Receipt",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(0.75f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("payment_success_dismiss_button")
                        ) {
                            Text(
                                text = "Dismiss",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentAlertDetailRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    monospace: Boolean = false,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 98.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 12.5.sp,
            color = valueColor,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
