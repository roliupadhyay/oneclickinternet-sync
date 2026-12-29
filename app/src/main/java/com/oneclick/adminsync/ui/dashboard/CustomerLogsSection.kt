package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.CustomerLogIntent
import com.oneclick.adminsync.data.model.CustomerLogItem
import java.text.SimpleDateFormat
import java.util.Locale

fun LazyListScope.customerLogsItems(
    logs: List<CustomerLogItem>,
    searchQuery: String,
    logFilter: String,
    onFilterChange: (String) -> Unit,
    onDeleteLog: ((CustomerLogItem) -> Unit)? = null
) {
    val typingCount = logs.count { it.isTypingLead }
    val websiteCount = logs.count { !it.isFiberApp }
    val appCount = logs.count { it.isFiberApp }

    // 2x2 Live Telemetry Summary Grid
    item(key = "logs_summary_grid") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Total Logs",
                    value = "${logs.size}",
                    icon = Icons.AutoMirrored.Filled.ReceiptLong,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Typing Leads",
                    value = "$typingCount",
                    icon = Icons.Default.EditNote,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Website",
                    value = "$websiteCount",
                    icon = Icons.Default.Language,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Fiber App",
                    value = "$appCount",
                    icon = Icons.Default.PhoneAndroid,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Quick Filter Chips
    item(key = "logs_filter_chips") {
        val filters = listOf(
            "All Logs",
            "🧪 TEST ₹10",
            "Website",
            "Mobile App",
            "Typing Leads",
            "Book ₹300",
            "Renew",
            "IPTV",
            "Login",
            "Complaint"
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filters, key = { it }) { chip ->
                val isSelected = logFilter == chip
                FilterChip(
                    selected = isSelected,
                    onClick = { onFilterChange(chip) },
                    label = {
                        Text(
                            text = chip,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("log_filter_${chip.lowercase().replace(" ", "_")}"),
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null
                )
            }
        }
    }

    val filteredLogs = logs.filter { log ->
        val matchesSearch = searchQuery.isBlank() ||
            log.customerName.contains(searchQuery, ignoreCase = true) ||
            log.userId.contains(searchQuery, ignoreCase = true) ||
            log.mobileNumber.contains(searchQuery, ignoreCase = true) ||
            log.locationArea.contains(searchQuery, ignoreCase = true) ||
            log.typedText.contains(searchQuery, ignoreCase = true) ||
            log.gateway.contains(searchQuery, ignoreCase = true) ||
            log.trackId.contains(searchQuery, ignoreCase = true) ||
            log.invoiceNo.contains(searchQuery, ignoreCase = true) ||
            log.utr.contains(searchQuery, ignoreCase = true) ||
            log.intent.badgeText.contains(searchQuery, ignoreCase = true) ||
            log.sourceBadge.contains(searchQuery, ignoreCase = true)

        val matchesChip = when (logFilter) {
            "🧪 TEST ₹10" -> log.isTestPaymentLog
            "Website" -> !log.isFiberApp
            "Mobile App" -> log.isFiberApp
            "Typing Leads" -> log.isTypingLead
            "Book ₹300" -> log.intent == CustomerLogIntent.BOOK_300
            "Renew" -> log.intent == CustomerLogIntent.RENEW_PLAN
            "IPTV" -> log.intent == CustomerLogIntent.IPTV
            "Login" -> log.intent == CustomerLogIntent.LOGIN
            "Complaint" -> log.intent == CustomerLogIntent.COMPLAINT
            else -> true
        }
        matchesSearch && matchesChip
    }.sortedWith(
        compareByDescending<CustomerLogItem> { it.timestamp.seconds }
            .thenByDescending { it.timestamp.nanoseconds }
    )

    // Feed Header with Live Indicator
    item(key = "logs_feed_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Live Visitor & Customer Logs (${filteredLogs.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF10B981))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "customer_logs",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF34D399),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (filteredLogs.isEmpty()) {
        item(key = "logs_empty_state") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No matching customer logs yet",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Live actions & keystrokes from Website and OneClick Fiber App appear here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        items(filteredLogs, key = { "clog_${it.id}" }) { log ->
            CustomerLogCard(
                log = log,
                onDelete = if (onDeleteLog != null) ({ onDeleteLog(log) }) else null
            )
        }
    }
}

@Composable
private fun CustomerLogCard(
    log: CustomerLogItem,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()) }
    val dateStr = remember(log.timestamp) {
        try {
            dateFormat.format(log.timestamp.toDate())
        } catch (_: Exception) {
            "Just now"
        }
    }

    val sourceBg = if (log.isFiberApp) Color(0xFF431407) else Color(0xFF1E3A8A)
    val sourceFg = if (log.isFiberApp) Color(0xFFFB923C) else Color(0xFF93C5FD)

    val (intentBg, intentFg) = when (log.intent) {
        CustomerLogIntent.GATEWAY_TEST -> Color(0xFF0C4A6E) to Color(0xFF38BDF8)
        CustomerLogIntent.BOOK_300 -> Color(0xFF064E3B) to Color(0xFF34D399)
        CustomerLogIntent.RENEW_PLAN -> Color(0xFF451A03) to Color(0xFFFBBF24)
        CustomerLogIntent.IPTV -> Color(0xFF3B0764) to Color(0xFFD8B4FE)
        CustomerLogIntent.LOGIN -> Color(0xFF0C4A6E) to Color(0xFF38BDF8)
        CustomerLogIntent.COMPLAINT -> Color(0xFF450A0A) to Color(0xFFF87171)
        CustomerLogIntent.GENERAL -> Color(0xFF1E293B) to Color(0xFFCBD5E1)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_log_card_${log.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Row: Timestamp + Source Badge + Intent Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = sourceBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = log.sourceBadge,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = sourceFg,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Surface(color = intentBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = log.intent.badgeText,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = intentFg,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (log.isTestPaymentLog) {
                        Surface(
                            color = Color(0xFF451A03).copy(alpha = 0.85f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "⏱ 12h Auto-Delete",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                fontSize = 9.5.sp,
                                color = Color(0xFFFCD34D),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_log_${log.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete log permanently",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Visitor / Customer Identity & Location
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = log.identityTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (log.locationArea.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.LocationOn,
                                contentDescription = "Location",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = log.locationArea,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Live Typed Text / Action Box
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val labelText = buildString {
                        if (log.fieldName.isNotBlank()) {
                            append(log.fieldName)
                        } else if (log.actionRaw.isNotBlank()) {
                            append(log.actionRaw)
                        } else {
                            append("Live Typed Input")
                        }
                    }
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            log.typedText.isNotEmpty() -> "\"${log.typedText}\""
                            log.actionRaw.isNotBlank() -> log.actionRaw
                            log.intentRaw.isNotBlank() -> log.intentRaw
                            else -> "Visitor opened page"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = if (log.typedText.isNotEmpty()) FontFamily.Monospace else FontFamily.Default,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (log.gateway.isNotBlank() || log.trackId.isNotBlank() || log.invoiceNo.isNotBlank() || log.utr.isNotBlank() || log.status.isNotBlank()) {
                        val metaParts = buildList {
                            if (log.gateway.isNotBlank()) add("Gateway: ${log.gateway}")
                            if (log.status.isNotBlank()) add("Status: ${log.status}")
                            if (log.trackId.isNotBlank()) add("Track: ${log.trackId}")
                            if (log.invoiceNo.isNotBlank()) add(log.invoiceNo)
                            if (log.utr.isNotBlank()) add("UTR: ${log.utr}")
                        }
                        if (metaParts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = metaParts.joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 1-Tap Call / WhatsApp buttons when mobile number is present
            if (log.hasCallableMobile) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { launchLogDialer(context, log.safePhoneDigits) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("log_call_btn_${log.id}")
                    ) {
                        Icon(Icons.Default.Call, contentDescription = "Call", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Call ${log.mobileNumber}", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = { launchLogWhatsApp(context, log.whatsAppUrl) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF16A34A),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("log_whatsapp_btn_${log.id}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "WhatsApp", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun launchLogDialer(context: Context, digits: String) {
    try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open dialer", Toast.LENGTH_SHORT).show()
    }
}

private fun launchLogWhatsApp(context: Context, whatsAppUrl: String) {
    if (whatsAppUrl.isBlank()) return
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(whatsAppUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open WhatsApp", Toast.LENGTH_SHORT).show()
    }
}
