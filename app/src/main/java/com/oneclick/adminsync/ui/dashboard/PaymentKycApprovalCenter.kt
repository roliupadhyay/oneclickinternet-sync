package com.oneclick.adminsync.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import java.text.SimpleDateFormat
import java.util.Locale

private val TabPaidColor = Color(0xFF10B981)
private val TabProcessColor = Color(0xFFF59E0B)
private val TabNotProcessedColor = Color(0xFFCA8A04)
private val TabFailedColor = Color(0xFFEF4444)
private val TabUnpaidColor = Color(0xFFF97316)
private val TabRefundedColor = Color(0xFF6366F1)

data class ApprovalTabSpec(
    val key: String,
    val label: String,
    val count: Int,
    val accent: Color
)

class CustomerLookupIndex(customerEntries: List<UnifiedCustomerEntry>) {
    private val customerByUid = HashMap<String, UnifiedCustomerEntry>(customerEntries.size)
    private val customerById = HashMap<String, UnifiedCustomerEntry>(customerEntries.size)
    private val customerByMob = HashMap<String, UnifiedCustomerEntry>(customerEntries.size)
    private val anyByUid = HashMap<String, UnifiedCustomerEntry>(customerEntries.size)
    private val anyByMob = HashMap<String, UnifiedCustomerEntry>(customerEntries.size)

    init {
        customerEntries.forEach { c ->
            val uid = c.userId.trim().lowercase(Locale.ROOT)
            val cid = c.id.trim().lowercase(Locale.ROOT)
            val mob10 = c.mobile.filter { it.isDigit() }.takeLast(10)
            if (c.collection == "customers") {
                if (uid.isNotBlank()) customerByUid.putIfAbsent(uid, c)
                if (cid.isNotBlank()) customerById.putIfAbsent(cid, c)
                if (mob10.length >= 8) customerByMob.putIfAbsent(mob10, c)
            }
            if (uid.isNotBlank()) anyByUid.putIfAbsent(uid, c)
            if (mob10.length >= 8) anyByMob.putIfAbsent(mob10, c)
        }
    }

    fun findFor(txn: TransactionItem): UnifiedCustomerEntry? {
        val txnUid = txn.userId.trim().lowercase(Locale.ROOT)
        val txnMob10 = txn.mobileNumber.filter { it.isDigit() }.takeLast(10)
        if (txnUid.isNotBlank()) {
            customerByUid[txnUid]?.let { return it }
            customerById[txnUid]?.let { return it }
        }
        if (txnMob10.length >= 8) {
            customerByMob[txnMob10]?.let { return it }
        }
        if (txnUid.isNotBlank()) {
            anyByUid[txnUid]?.let { return it }
        }
        if (txnMob10.length >= 8) {
            anyByMob[txnMob10]?.let { return it }
        }
        return null
    }
}

fun findMatchingCustomerForTransaction(
    txn: TransactionItem,
    customerEntries: List<UnifiedCustomerEntry>
): UnifiedCustomerEntry? {
    val txnUid = txn.userId.trim().lowercase(Locale.ROOT)
    val txnMob10 = txn.mobileNumber.filter { it.isDigit() }.takeLast(10)

    // Prioritize "customers" collection records first
    val customersOnly = customerEntries.filter { it.collection == "customers" }
    val exactCustomer = customersOnly.firstOrNull { c ->
        (txnUid.isNotBlank() && c.userId.trim().equals(txnUid, ignoreCase = true)) ||
            (txnUid.isNotBlank() && c.id.trim().equals(txnUid, ignoreCase = true)) ||
            (txnMob10.length >= 8 && c.mobile.filter { it.isDigit() }.takeLast(10) == txnMob10)
    }
    if (exactCustomer != null) return exactCustomer

    return customerEntries.firstOrNull { c ->
        (txnUid.isNotBlank() && c.userId.trim().equals(txnUid, ignoreCase = true)) ||
            (txnMob10.length >= 8 && c.mobile.filter { it.isDigit() }.takeLast(10) == txnMob10)
    }
}

@Composable
fun PaymentApprovalStatusStrip(
    selectedTab: String,
    paidCount: Int,
    inProcessCount: Int,
    notProcessedCount: Int,
    failedCount: Int,
    unpaidCount: Int,
    refundedCount: Int,
    onSelectTab: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        ApprovalTabSpec("Paid", "✅ Paid", paidCount, TabPaidColor),
        ApprovalTabSpec("In Process", "⏳ In Process", inProcessCount, TabProcessColor),
        ApprovalTabSpec("Not Processed", "⚠️ Not Processed", notProcessedCount, TabNotProcessedColor),
        ApprovalTabSpec("Failed", "❌ Failed", failedCount, TabFailedColor),
        ApprovalTabSpec("Unpaid", "⚠️ Unpaid", unpaidCount, TabUnpaidColor),
        ApprovalTabSpec("Refunded", "↩️ Refunded", refundedCount, TabRefundedColor)
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        tabs.forEach { tab ->
            val isSelected = selectedTab == tab.key
            Surface(
                onClick = { onSelectTab(tab.key) },
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) tab.accent else tab.accent.copy(alpha = 0.12f),
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) tab.accent else tab.accent.copy(alpha = 0.42f)
                ),
                modifier = Modifier
                    .defaultMinSize(minWidth = 86.dp, minHeight = 52.dp)
                    .testTag("tab_status_${tab.key}")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isSelected) Color.White else tab.accent,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Surface(
                        color = if (isSelected) Color.White.copy(alpha = 0.24f) else tab.accent.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "${tab.count}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isSelected) Color.White else tab.accent,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PaymentKycApprovalCenterHomeCard(
    transactions: List<TransactionItem>,
    customerEntries: List<UnifiedCustomerEntry>,
    selectedTab: String,
    paidCount: Int,
    inProcessCount: Int,
    notProcessedCount: Int,
    failedCount: Int,
    unpaidCount: Int,
    refundedCount: Int,
    busyIds: Set<String>,
    onSelectTab: (String) -> Unit,
    onViewAll: () -> Unit,
    onQuickStatusUpdate: (TransactionItem, String) -> Unit,
    onEditUtr: (TransactionItem) -> Unit,
    onToggleKyc: (TransactionItem, UnifiedCustomerEntry?, Boolean) -> Unit,
    onOpenInvoice: (TransactionItem) -> Unit,
    onWhatsAppReceipt: ((TransactionItem) -> Unit)? = null,
    onDeleteItem: ((TransactionItem) -> Unit)? = null
) {
    val context = LocalContext.current
    val customerLookup = remember(customerEntries) { CustomerLookupIndex(customerEntries) }
    val previewEntries = remember(transactions, selectedTab) {
        transactions
            .filter { classifyTransactionTab(it) == selectedTab }
            .sortedWith(
                compareByDescending<TransactionItem> { it.timestamp.seconds }
                    .thenByDescending { it.timestamp.nanoseconds }
            )
            .take(2)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("payment_kyc_approval_center_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(
            1.4.dp,
            Brush.horizontalGradient(
                listOf(Color(0xFF2563EB).copy(alpha = 0.55f), Color(0xFF10B981).copy(alpha = 0.55f))
            )
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Highlighted Header Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(TabPaidColor)
                        )
                        Text(
                            text = "💳 Payment & KYC Approval Center",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Live 1-tap Paid, UTR & KYC verification • Newest first",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                TextButton(
                    onClick = onViewAll,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("approval_center_view_all_button")
                ) {
                    Text(
                        text = "View All →",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Highlighted 6-Tab Live Status Strip
            PaymentApprovalStatusStrip(
                selectedTab = selectedTab,
                paidCount = paidCount,
                inProcessCount = inProcessCount,
                notProcessedCount = notProcessedCount,
                failedCount = failedCount,
                unpaidCount = unpaidCount,
                refundedCount = refundedCount,
                onSelectTab = onSelectTab
            )

            // Newest Matching Entries with 1-Tap Controls
            if (previewEntries.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No $selectedTab entries right now.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            } else {
                previewEntries.forEach { item ->
                    val matchedCustomer = remember(item, customerLookup) {
                        customerLookup.findFor(item)
                    }
                    PaymentKycApprovalItemCard(
                        item = item,
                        matchedCustomer = matchedCustomer,
                        isBusy = item.id in busyIds,
                        onOpenInvoice = { onOpenInvoice(item) },
                        onQuickStatusUpdate = { status -> onQuickStatusUpdate(item, status) },
                        onEditUtr = { onEditUtr(item) },
                        onToggleKyc = { verify -> onToggleKyc(item, matchedCustomer, verify) },
                        onWhatsAppReceipt = {
                            if (onWhatsAppReceipt != null) {
                                onWhatsAppReceipt(item)
                            } else {
                                InvoicePdfHelper.sendWhatsAppReceipt(context, item)
                            }
                        },
                        onDelete = if (onDeleteItem != null) ({ onDeleteItem(item) }) else null
                    )
                }
            }
        }
    }
}

@Composable
fun PaymentKycApprovalItemCard(
    item: TransactionItem,
    matchedCustomer: UnifiedCustomerEntry?,
    isBusy: Boolean,
    onOpenInvoice: () -> Unit,
    onQuickStatusUpdate: (String) -> Unit,
    onEditUtr: () -> Unit,
    onToggleKyc: (Boolean) -> Unit,
    onWhatsAppReceipt: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    val tabCategory = classifyTransactionTab(item)
    val statusColor = when (tabCategory) {
        "Paid" -> TabPaidColor
        "In Process" -> TabProcessColor
        "Not Processed" -> TabNotProcessedColor
        "Failed" -> TabFailedColor
        "Unpaid" -> TabUnpaidColor
        "Refunded" -> TabRefundedColor
        else -> TabProcessColor
    }

    val isKycVerified = matchedCustomer?.isKycVerified == true
    val kycLabel = if (isKycVerified) "KYC Verified" else "KYC Pending"
    val kycColor = if (isKycVerified) TabPaidColor else TabProcessColor

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("approval_item_card_${item.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Customer Name + Status & KYC Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.customerName.ifBlank { "Customer" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "ID: ${item.userId.ifBlank { "-" }}  •  Mob: ${item.mobileNumber.ifBlank { "-" }}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "₹${String.format(Locale.US, "%,.0f", item.amount)}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = item.displayGatewayMode,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("delete_payment_${item.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete permanently",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Row 2: Plan + Status Pill + KYC Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = tabCategory.uppercase(Locale.ROOT),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Surface(
                    color = kycColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, kycColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (isKycVerified) "🪪 KYC Verified" else "⏳ $kycLabel",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = kycColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (item.isTestPayment) {
                    Surface(
                        color = Color(0xFF0C4A6E),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "🧪 TEST ₹10",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF38BDF8),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        color = Color(0xFF451A03).copy(alpha = 0.85f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("approval_test_ttl_badge_${item.id}")
                    ) {
                        Text(
                            text = "⏱ Auto-deletes in 12h",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFCD34D),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = item.planType.ifBlank { item.displayServiceType },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            // Row 3: Bank UTR (Tap to confirm/edit) + Date/Time
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isBusy, onClick = onEditUtr)
                    .testTag("edit_utr_row_${item.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bank UTR: ${item.utrId.ifBlank { "Tap to add / confirm UTR" }}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (item.utrId.isNotBlank()) MaterialTheme.colorScheme.onSurface else TabProcessColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$dateStr  •  ${item.displayInvoiceNo}",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit or confirm Bank UTR",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // Row 4: Instant 1-Tap Operator Approval Buttons (horizontally scrollable, all >= 48.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tabCategory == "Paid") {
                    Button(
                        onClick = {
                            if (onWhatsAppReceipt != null) {
                                onWhatsAppReceipt()
                            } else {
                                InvoicePdfHelper.sendWhatsAppReceipt(context, item)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF16A34A),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("whatsapp_receipt_${item.id}")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("📲 WhatsApp Receipt", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }

                // 1. Approve (Paid)
                Button(
                    onClick = { onQuickStatusUpdate("Paid") },
                    enabled = !isBusy && tabCategory != "Paid",
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TabPaidColor,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("approve_paid_${item.id}")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("✅ Approve (Paid)", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }

                // 2. Processing
                OutlinedButton(
                    onClick = { onQuickStatusUpdate("In Process") },
                    enabled = !isBusy && tabCategory != "In Process",
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TabProcessColor.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TabProcessColor),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("mark_processing_${item.id}")
                ) {
                    Text("⏳ Processing", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                // 3. Unpaid
                OutlinedButton(
                    onClick = { onQuickStatusUpdate("Unpaid") },
                    enabled = !isBusy && tabCategory != "Unpaid",
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TabUnpaidColor.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TabUnpaidColor),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("mark_unpaid_${item.id}")
                ) {
                    Text("⚠️ Unpaid", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                // 4. Refunded
                OutlinedButton(
                    onClick = { onQuickStatusUpdate("Refunded") },
                    enabled = !isBusy && tabCategory != "Refunded",
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, TabRefundedColor.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TabRefundedColor),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("mark_refunded_${item.id}")
                ) {
                    Text("↩️ Refunded", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                // 5. Verify KYC (Active) / KYC Pending Toggle
                Button(
                    onClick = { onToggleKyc(!isKycVerified) },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isKycVerified) TabProcessColor else Color(0xFF0284C7),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("toggle_kyc_${item.id}")
                ) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isKycVerified) "⏳ KYC Pending" else "🪪 Verify KYC (Active)",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }

                // 6. Official A4 PDF Bill
                OutlinedButton(
                    onClick = onOpenInvoice,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pdf_bill_button_${item.id}")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("PDF Bill", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun EditUtrConfirmDialog(
    item: TransactionItem,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSaveUtr: (String) -> Unit
) {
    var utrText by remember(item.id) { mutableStateOf(item.utrId) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = "Confirm / Edit Bank UTR",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${item.customerName} • ₹${item.amount.toInt()} (${item.displayGatewayMode})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = utrText,
                    onValueChange = {
                        utrText = it
                        localError = null
                    },
                    label = { Text("Bank UTR Number") },
                    placeholder = { Text("Enter real UTR / reference ID") },
                    singleLine = true,
                    isError = localError != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_utr_input"),
                    shape = RoundedCornerShape(12.dp)
                )
                if (localError != null) {
                    Text(
                        text = localError!!,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = utrText.trim()
                    if (clean.isBlank()) {
                        localError = "Please enter a valid Bank UTR number."
                    } else {
                        onSaveUtr(clean)
                    }
                },
                enabled = !isSaving,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("save_utr_confirm_button")
            ) {
                Text(if (isSaving) "Saving..." else "Save UTR", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
