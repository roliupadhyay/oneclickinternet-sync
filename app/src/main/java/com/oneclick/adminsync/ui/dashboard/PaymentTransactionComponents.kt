package com.oneclick.adminsync.ui.dashboard

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.firebase.Timestamp
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun SummaryCard(
    title: String,
    value: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor.copy(alpha = 0.85f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TransactionCard(
    item: TransactionItem,
    onOpenInvoice: () -> Unit,
    onMarkAsPaid: () -> Unit,
    onMarkAsUnpaid: () -> Unit,
    onAssignTechnician: () -> Unit = {},
    onOpenOtpVerify: () -> Unit = {}
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    val isPaid = item.isPaid
    val isFailed = item.status.equals("Failed", ignoreCase = true)
    val isNotProcessed = classifyTransactionTab(item) == "Not Processed"
    val isCompletedWorkflow = item.isBookingOrTicket && item.isInstalledOrResolved
    val statusColor = when {
        isCompletedWorkflow || (!item.isBookingOrTicket && isPaid) -> Color(0xFF34D399)
        item.isBooking && isPaid -> Color(0xFF38BDF8)
        isNotProcessed -> Color(0xFFFACC15)
        isFailed -> Color(0xFFF87171)
        else -> Color(0xFFFBBF24)
    }
    val statusBg = when {
        isCompletedWorkflow || (!item.isBookingOrTicket && isPaid) -> Color(0xFF064E3B)
        item.isBooking && isPaid -> Color(0xFF0C4A6E)
        isNotProcessed -> Color(0xFF422006)
        isFailed -> Color(0xFF450A0A)
        else -> Color(0xFF451A03)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            item.isIptvActivation -> Icons.Default.LiveTv
                            item.isBooking -> Icons.Default.PersonAdd
                            else -> Icons.Default.Wifi
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.customerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = item.status.uppercase(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mob: ${item.mobileNumber.ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "ID: ${item.userId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.planType,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val srcBg = if (item.isMobileAppSource) Color(0xFF431407) else Color(0xFF1E3A8A)
                        val srcFg = if (item.isMobileAppSource) Color(0xFFFB923C) else Color(0xFF93C5FD)
                        Surface(
                            color = srcBg,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.testTag("txn_source_badge_${item.id}")
                        ) {
                            Text(
                                text = item.sourceBadgeLabel,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = srcFg,
                                maxLines = 1
                            )
                        }
                        if (item.isTestPayment) {
                            Surface(
                                color = Color(0xFF0C4A6E),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("txn_test_badge_${item.id}")
                            ) {
                                Text(
                                    text = "🧪 TEST ₹10",
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF38BDF8),
                                    maxLines = 1
                                )
                            }
                            Surface(
                                color = Color(0xFF451A03).copy(alpha = 0.85f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("txn_test_ttl_badge_${item.id}")
                            ) {
                                Text(
                                    text = "⏱ Auto-deletes in 12h",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFCD34D),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    if (item.trackId.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Track: ${item.trackId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹${item.amount.toInt()}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.paymentMethod,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.utrId.isNotBlank()) {
                        Text(
                            text = item.utrId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${item.displayInvoiceNo} • ${if (item.isCustomBill) "CUSTOM BILL" else item.collection.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tabCat = classifyTransactionTab(item)
                    if (tabCat == "Paid") {
                        Button(
                            onClick = { InvoicePdfHelper.sendWhatsAppReceipt(context, item) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF16A34A),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("txn_whatsapp_receipt_${item.id}")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("📲 WhatsApp Receipt", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenInvoice,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pdf_bill_button_${item.id}")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF Bill", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    if (tabCat == "Paid") {
                        OutlinedButton(
                            onClick = onMarkAsUnpaid,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("mark_unpaid_${item.id}")
                        ) {
                            Text("↩️ Mark Unpaid", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    } else if (!item.isTicket) {
                        Button(
                            onClick = onMarkAsPaid,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("mark_paid_${item.id}")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("✅ Mark Paid", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }

            if (item.isBookingOrTicket) {
                TechnicianStatusStrip(
                    technicianName = item.technicianName,
                    technicianPhone = item.technicianPhone,
                    technicianStatus = item.technicianStatus,
                    otpVerified = item.otpVerified,
                    isCompleted = item.isInstalledOrResolved,
                    isBooking = item.collection == "bookings"
                )
                BookingTicketActionButtons(
                    isBooking = item.collection == "bookings",
                    isCompleted = item.isInstalledOrResolved,
                    isTechnicianAssigned = item.isTechnicianAssigned,
                    docId = item.id,
                    onAssignTechnician = onAssignTechnician,
                    onOpenOtpVerify = onOpenOtpVerify
                )
            }
        }
    }
}

@Composable
fun AddPaymentDialog(onDismiss: () -> Unit, onSave: (TransactionItem) -> Unit) {
    var customerName by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var planType by remember { mutableStateOf("50 Mbps - 30 Days") }
    var amount by remember { mutableStateOf("499") }
    var paymentMethod by remember { mutableStateOf("PhonePe") }
    var utrId by remember { mutableStateOf("") }
    var collection by remember { mutableStateOf("payments") }
    var status by remember { mutableStateOf("Paid") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "add_payment_back_button"
                )
                Text("Record Payment / UTR", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Collection",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = collection == "payments",
                        onClick = { collection = "payments" },
                        label = { Text("Payment", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = collection == "bookings",
                        onClick = {
                            collection = "bookings"
                            planType = "₹300 New Connection"
                            amount = "300"
                        },
                        label = { Text("Booking", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = collection == "renewals",
                        onClick = { collection = "renewals" },
                        label = { Text("Renewal", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it; validationError = null },
                    label = { Text("Customer Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = mobileNumber,
                    onValueChange = { mobileNumber = it; validationError = null },
                    label = { Text("Mobile Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text("User ID") },
                    placeholder = { Text("Enter User ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = planType,
                    onValueChange = { planType = it },
                    label = { Text("Plan / Service Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Text(
                    text = "Payment Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("PhonePe", "UPI", "Cash").forEach { mode ->
                        FilterChip(
                            selected = paymentMethod == mode,
                            onClick = { paymentMethod = mode },
                            label = { Text(mode, fontSize = 12.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = utrId,
                    onValueChange = { utrId = it },
                    label = { Text("UTR / Reference ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Text(
                    text = "Payment Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Paid", "Pending").forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (customerName.isBlank() || mobileNumber.isBlank()) {
                        validationError = "Customer Name and Mobile Number are required"
                        return@Button
                    }
                    val item = TransactionItem(
                        collection = collection,
                        customerName = customerName.trim(),
                        mobileNumber = mobileNumber.trim(),
                        userId = userId.trim().ifEmpty { "OC-${(10000..99999).random()}" },
                        planType = planType.trim(),
                        amount = amount.toDoubleOrNull() ?: 499.0,
                        paymentMethod = paymentMethod,
                        utrId = utrId.trim().ifEmpty { "UTR-${System.currentTimeMillis()}" },
                        timestamp = Timestamp.now(),
                        status = status,
                        operatorId = "oneclicknet"
                    )
                    onSave(item)
                }
            ) {
                Text("Record & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ExportCsvDialog(transactions: List<TransactionItem>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scopeFilter by remember { mutableStateOf("All") }
    var isExporting by remember { mutableStateOf(false) }

    val filteredForExport = remember(transactions, scopeFilter) {
        val calNow = Calendar.getInstance()
        val todayDay = calNow.get(Calendar.DAY_OF_YEAR)
        val todayYear = calNow.get(Calendar.YEAR)
        val curMonth = calNow.get(Calendar.MONTH)

        transactions.filter { t ->
            val tCal = Calendar.getInstance().apply { time = t.timestamp.toDate() }
            when (scopeFilter) {
                "Today" -> tCal.get(Calendar.DAY_OF_YEAR) == todayDay && tCal.get(Calendar.YEAR) == todayYear
                "Month" -> tCal.get(Calendar.MONTH) == curMonth && tCal.get(Calendar.YEAR) == todayYear
                "Pending" -> !t.isPaid
                else -> true
            }
        }
    }

    val csvContent = remember(filteredForExport) {
        buildString {
            appendLine("ID,Collection,Customer Name,Mobile,User ID,Plan Type,Amount,Payment Method,UTR ID,Status,Date")
            val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            filteredForExport.forEach { t ->
                val dateStr = try { dateFormat.format(t.timestamp.toDate()) } catch (_: Exception) { "" }
                appendLine("${t.id},${t.collection},\"${t.customerName}\",${t.mobileNumber},${t.userId},\"${t.planType}\",${t.amount},${t.paymentMethod},${t.utrId},${t.status},$dateStr")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "export_csv_back_button"
                )
                Text("Export CSV Report", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("All", "Today", "Month", "Pending").forEach { scopeOption ->
                        FilterChip(
                            selected = scopeFilter == scopeOption,
                            onClick = { scopeFilter = scopeOption },
                            label = { Text(scopeOption, fontSize = 11.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = "Records ready: ${filteredForExport.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = csvContent,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    textStyle = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isExporting,
                onClick = {
                    isExporting = true
                    scope.launch {
                        try {
                            val shareIntent = withContext(Dispatchers.IO) {
                                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                val csvFile = File(exportDir, "OneClickAdmin_Sync_${scopeFilter}_Report.csv")
                                csvFile.writeText(csvContent)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    csvFile
                                )
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(
                                        Intent.EXTRA_SUBJECT,
                                        "OneClickAdmin_Sync Report ($scopeFilter) • ${com.oneclick.adminsync.pdf.InvoicePdfHelper.COMPANY_FULL_ADDRESS}"
                                    )
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "${com.oneclick.adminsync.pdf.InvoicePdfHelper.COMPANY_FULL_ADDRESS}\nEmail: ${com.oneclick.adminsync.pdf.InvoicePdfHelper.COMPANY_EMAIL}\nReport Scope: $scopeFilter"
                                    )
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Save or Share CSV"))
                        } catch (e: Exception) {
                            Toast.makeText(context, "Export error: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally {
                            isExporting = false
                        }
                    }
                }
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share / Save CSV")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun MarkAsPaidDialog(
    item: TransactionItem,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(item.paymentMethod.ifBlank { "UPI" }) }
    var utrInput by remember { mutableStateOf(item.utrId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "mark_paid_back_button"
                )
                Text("✅ Mark Transaction as Paid", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Customer: ${item.customerName} (${item.userId.ifBlank { "New" }})\nPlan: ${item.planType}\nAmount: ₹${item.amount.toInt()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Select Payment Mode:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                val modes = listOf("UPI", "Cash", "PhonePe", "PayU", "Razorpay", "Bank Transfer", "GooglePay")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(modes, key = { it }) { mode ->
                        FilterChip(
                            selected = selectedMethod == mode,
                            onClick = { selectedMethod = mode },
                            label = { Text(mode) }
                        )
                    }
                }

                OutlinedTextField(
                    value = utrInput,
                    onValueChange = { utrInput = it },
                    label = { Text("UTR / Ref No. (Optional)") },
                    placeholder = { Text("e.g. UTR123456789") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMethod, utrInput) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Confirm & Unlock Invoice")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun MarkAsUnpaidDialog(
    item: TransactionItem,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "mark_unpaid_back_button"
                )
                Text("↩️ Mark Transaction as Unpaid", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Text(
                text = "Are you sure you want to revert ${item.customerName}'s transaction (${item.displayInvoiceNo}) to Unpaid status?",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Yes, Mark Unpaid")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
