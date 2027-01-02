package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.DailyCollectionCalculator
import com.oneclick.adminsync.data.model.DailyCollectionSummary

private val HisabTeal = Color(0xFF0D9488)
private val HisabCashGreen = Color(0xFF047857)
private val HisabUpiBlue = Color(0xFF1D4ED8)
private val HisabPendingAmber = Color(0xFFB45309)
private val HisabWhatsAppGreen = Color(0xFF16A34A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyHisabKitabCard(
    summary: DailyCollectionSummary,
    selectedDateKey: String,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val context = LocalContext.current
    val todayKey = remember { DailyCollectionCalculator.todayIstDateKey() }
    val yesterdayKey = remember { DailyCollectionCalculator.yesterdayIstDateKey() }
    var showDatePicker by remember { mutableStateOf(false) }

    val isToday = selectedDateKey == todayKey
    val isYesterday = selectedDateKey == yesterdayKey
    val isCustomDate = !isToday && !isYesterday
    val dayLabel = when {
        isToday -> "Today's"
        isYesterday -> "Yesterday's"
        else -> summary.displayDateIst
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("daily_hisab_kitab_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.2.dp, HisabTeal.copy(alpha = 0.4f)),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (compact) 12.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Daily Cash & UPI Register (Hisab-Kitab)",
                        fontSize = if (compact) 13.5.sp else 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "IST: ${summary.displayDateIst} • ${summary.totalMergedDocs} synced docs",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = HisabTeal.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "LIVE IST",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = HisabTeal,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // IST Date Filter Chips: Today / Yesterday / Pick Date
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = isToday,
                    onClick = { onDateSelected(todayKey) },
                    label = { Text("Today", fontWeight = FontWeight.SemiBold, maxLines = 1) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("hisab_date_today_chip")
                )
                FilterChip(
                    selected = isYesterday,
                    onClick = { onDateSelected(yesterdayKey) },
                    label = { Text("Yesterday", fontWeight = FontWeight.SemiBold, maxLines = 1) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("hisab_date_yesterday_chip")
                )
                FilterChip(
                    selected = isCustomDate,
                    onClick = { showDatePicker = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = "Pick calendar date",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (isCustomDate) summary.displayDateIst else "Pick Date",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("hisab_date_picker_chip")
                )
            }

            // Cash vs UPI KPI Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HisabMetricTile(
                    title = "$dayLabel Cash",
                    amount = DailyCollectionCalculator.formatInr(summary.cashTotal),
                    subtitle = "${summary.cashCount} receipt${if (summary.cashCount == 1) "" else "s"}",
                    accent = HisabCashGreen,
                    icon = Icons.Default.AccountBalanceWallet,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hisab_cash_total_card")
                )
                HisabMetricTile(
                    title = "$dayLabel UPI",
                    amount = DailyCollectionCalculator.formatInr(summary.upiTotal),
                    subtitle = "${summary.upiCount} receipt${if (summary.upiCount == 1) "" else "s"}",
                    accent = HisabUpiBlue,
                    icon = Icons.Default.QrCode2,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("hisab_upi_total_card")
                )
            }

            // Separate Pending Balance Due Card (Never mixed into Cash/UPI)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = HisabPendingAmber.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, HisabPendingAmber.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hisab_pending_balance_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Pending balance due",
                            tint = HisabPendingAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Pending Balance Due",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = HisabPendingAmber
                            )
                            Text(
                                text = "${summary.pendingPromises.size} unpaid/partial account(s) • Day due: ${DailyCollectionCalculator.formatInr(summary.dayPendingBalance)}",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = DailyCollectionCalculator.formatInr(summary.pendingBalanceTotal),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = HisabPendingAmber
                    )
                }
            }

            // Grand Total Collected Strip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = HisabTeal.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Grand Total Collected (${summary.entries.size})",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = DailyCollectionCalculator.formatInr(summary.grandTotalCollected),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = HisabTeal,
                        modifier = Modifier.testTag("hisab_grand_total_value")
                    )
                }
            }

            // 1-Tap WhatsApp Daily Closing Summary Button
            Button(
                onClick = { shareWhatsAppDailyClosing(context, summary) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = HisabWhatsAppGreen,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("hisab_whatsapp_share_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Share Daily Closing Summary on WhatsApp",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Share Daily Closing on WhatsApp",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMs = datePickerState.selectedDateMillis
                        if (selectedMs != null) {
                            onDateSelected(DailyCollectionCalculator.epochMillisToIstDateKey(selectedMs))
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Apply", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun HisabMetricTile(
    title: String,
    amount: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = title,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = amount,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

fun shareWhatsAppDailyClosing(context: Context, summary: DailyCollectionSummary) {
    val text = DailyCollectionCalculator.buildWhatsAppDailyClosingSummary(summary)
    try {
        val waIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            `package` = "com.whatsapp"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(waIntent)
    } catch (_: Exception) {
        try {
            val chooser = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                },
                "Share Daily Closing Summary"
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open WhatsApp or Share sheet.", Toast.LENGTH_SHORT).show()
        }
    }
}
