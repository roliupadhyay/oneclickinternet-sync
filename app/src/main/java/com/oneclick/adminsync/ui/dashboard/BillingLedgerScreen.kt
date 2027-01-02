package com.oneclick.adminsync.ui.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.BillingLedgerItem
import com.oneclick.adminsync.data.model.DailyCollectionCalculator
import com.oneclick.adminsync.data.model.DailyCollectionEntry
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillingLedgerScreen(
    ledgerItems: List<BillingLedgerItem>,
    extraBillTransactions: List<TransactionItem> = emptyList(),
    customerEntries: List<UnifiedCustomerEntry>,
    isSaving: Boolean,
    onSaveNewLedger: (BillingLedgerItem) -> Unit,
    onAddInstallment: (ledgerId: String, amount: Double, mode: String, utr: String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Day Receipts, 1: All, 2: Paid, 3: Pending
    var selectedDateKey by remember { mutableStateOf(DailyCollectionCalculator.todayIstDateKey()) }
    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }

    var viewingInvoiceLedger by remember { mutableStateOf<BillingLedgerItem?>(null) }
    var payingLedgerItem by remember { mutableStateOf<BillingLedgerItem?>(null) }

    val mergedItems = remember(ledgerItems, extraBillTransactions) {
        DailyCollectionCalculator.mergeLedgerAndTransactions(ledgerItems, extraBillTransactions)
    }

    val dailySummary = remember(mergedItems, selectedDateKey) {
        DailyCollectionCalculator.computeDailySummary(mergedItems, selectedDateKey)
    }

    val filteredDayEntries = remember(dailySummary, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) dailySummary.entries
        else dailySummary.entries.filter { entry ->
            entry.customerName.lowercase(Locale.ROOT).contains(q) ||
                entry.mobile.contains(q) ||
                entry.invoiceNo.lowercase(Locale.ROOT).contains(q) ||
                entry.userId.lowercase(Locale.ROOT).contains(q) ||
                entry.paymentMode.lowercase(Locale.ROOT).contains(q)
        }
    }

    val filteredItems = remember(mergedItems, selectedTab, searchQuery) {
        mergedItems.filter { item ->
            val matchesTab = when (selectedTab) {
                2 -> item.isPaid && item.pendingBalance <= 0.0
                3 -> item.pendingBalance > 0.0 || !item.isPaid
                else -> true
            }
            val query = searchQuery.trim().lowercase(Locale.ROOT)
            val matchesSearch = query.isBlank() ||
                item.customerName.lowercase(Locale.ROOT).contains(query) ||
                item.mobile.contains(query) ||
                item.invoiceNo.lowercase(Locale.ROOT).contains(query) ||
                item.userId.lowercase(Locale.ROOT).contains(query)
            matchesTab && matchesSearch
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Daily Cash & UPI Register", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            text = "Hisab-Kitab • billing_ledger + extra_bills (IST)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    TopLeftBackButton(onClick = onBack, testTag = "billing_ledger_back_button")
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = Color(0xFF0D9488),
                contentColor = Color.White,
                modifier = Modifier.testTag("fab_new_recharge_collection")
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Recharge / Collection")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "hisab_kitab_summary") {
                DailyHisabKitabCard(
                    summary = dailySummary,
                    selectedDateKey = selectedDateKey,
                    onDateSelected = { selectedDateKey = it }
                )
            }

            item(key = "ledger_search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search Name, Mobile, Invoice No, User ID") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("ledger_search_bar")
                )
            }

            item(key = "ledger_tabs") {
                PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Day (${dailySummary.entries.size})", fontSize = 12.sp, maxLines = 1) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("All (${mergedItems.size})", fontSize = 12.sp, maxLines = 1) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Paid (${mergedItems.count { it.isPaid && it.pendingBalance <= 0.0 }})", fontSize = 12.sp, maxLines = 1) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    Tab(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        text = { Text("Pending (${mergedItems.count { it.pendingBalance > 0.0 || !it.isPaid }})", fontSize = 12.sp, maxLines = 1) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }

            if (selectedTab == 0) {
                if (filteredDayEntries.isEmpty()) {
                    item(key = "day_empty") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = "No Cash or UPI receipts on ${dailySummary.displayDateIst}.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredDayEntries, key = { it.key }) { entry ->
                        DayCollectionReceiptCard(entry = entry)
                    }
                }
            } else {
                if (filteredItems.isEmpty()) {
                    item(key = "all_empty") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("No billing records found.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    items(filteredItems, key = { "${it.sourceCollection}_${it.id}" }) { item ->
                        LedgerCardItem(
                            item = item,
                            onViewPdf = { viewingInvoiceLedger = item },
                            onAddInstallment = { payingLedgerItem = item }
                        )
                    }
                }
            }

            item(key = "ledger_bottom_spacer") {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }

    if (showCreateDialog) {
        CreateBillingLedgerDialog(
            customerEntries = customerEntries,
            isSaving = isSaving,
            onDismiss = { showCreateDialog = false },
            onCreateLedger = { newItem ->
                onSaveNewLedger(newItem)
                showCreateDialog = false
            }
        )
    }

    if (viewingInvoiceLedger != null) {
        val ledger = viewingInvoiceLedger!!
        val txItem = TransactionItem(
            id = ledger.id,
            invoiceNo = ledger.invoiceNo,
            customerName = ledger.customerName,
            mobileNumber = ledger.mobile,
            userId = ledger.userId,
            customerAddress = ledger.address,
            planType = ledger.planSpeed,
            description = ledger.displayPlanDescription,
            amount = ledger.totalAmount,
            paidAmount = ledger.paidAmount,
            pendingBalance = ledger.pendingBalance,
            promiseDate = ledger.promiseDate,
            baseMonths = ledger.baseMonths,
            extraFreeMonths = ledger.extraFreeMonths,
            paymentMethod = ledger.paymentMode,
            utrId = ledger.paymentHistory.lastOrNull()?.utrId.orEmpty(),
            status = if (ledger.isPaid) "Paid" else "Partial",
            paymentStatus = if (ledger.isPaid) "Paid" else "Partial",
            serviceStartDate = ledger.activationDate,
            serviceEndDate = ledger.expiryDate,
            collection = "billing_ledger",
            isCustomBill = true,
            isExtraBill = true
        )
        InvoicePreviewDialog(
            item = txItem,
            onDismiss = { viewingInvoiceLedger = null }
        )
    }

    if (payingLedgerItem != null) {
        AddInstallmentDialog(
            ledger = payingLedgerItem!!,
            isSaving = isSaving,
            onDismiss = { payingLedgerItem = null },
            onSubmit = { amt, mode, utr ->
                onAddInstallment(payingLedgerItem!!.id, amt, mode, utr)
                payingLedgerItem = null
            }
        )
    }
}

@Composable
private fun DayCollectionReceiptCard(entry: DailyCollectionEntry) {
    val modeColor = if (entry.isCash) Color(0xFF047857) else Color(0xFF1D4ED8)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, modeColor.copy(alpha = 0.28f)),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = entry.customerName,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(entry.invoiceNo)
                        if (entry.timeLabelIst.isNotBlank()) append(" • ${entry.timeLabelIst}")
                        if (entry.utrId.isNotBlank()) append(" • Ref ${entry.utrId}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.pendingBalance > 0.0) {
                    Text(
                        text = "Balance Due: ${DailyCollectionCalculator.formatInr(entry.pendingBalance)}${if (entry.promiseDate.isNotBlank()) " • Promise: ${entry.promiseDate}" else ""}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFB45309)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = DailyCollectionCalculator.formatInr(entry.amountCollected),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = modeColor
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = modeColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = entry.paymentMode.uppercase(Locale.ROOT),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = modeColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LedgerCardItem(
    item: BillingLedgerItem,
    onViewPdf: () -> Unit,
    onAddInstallment: () -> Unit
) {
    val badgeColor = when {
        item.isPaid -> Color(0xFF047857)
        item.isPartial -> Color(0xFFD97706)
        else -> Color(0xFFDC2626)
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.displayInvoiceNo,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color(0xFF0D9488)
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = item.displayStatusBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.customerName, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${item.mobile} • ${item.userId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(item.displayPlanDescription, style = MaterialTheme.typography.labelSmall, color = Color(0xFF4338CA), fontWeight = FontWeight.Medium)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Total: ₹${formatAmt(item.totalAmount)}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Paid: ₹${formatAmt(item.paidAmount)}", fontSize = 12.sp, color = Color(0xFF047857))
                    if (item.pendingBalance > 0.0) {
                        Text("Due: ₹${formatAmt(item.pendingBalance)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                    }
                }
            }

            if (item.pendingBalance > 0.0 && item.promiseDate.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFFFEF3C7),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFB45309))
                        Text(
                            text = "Promise Due Date: ${item.promiseDate}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFB45309)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onViewPdf,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("View PDF", fontSize = 12.sp)
                }
                if (item.pendingBalance > 0.0) {
                    Button(
                        onClick = onAddInstallment,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488), contentColor = Color.White),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp)
                    ) {
                        Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("+ Add Payment", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddInstallmentDialog(
    ledger: BillingLedgerItem,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (amount: Double, mode: String, utr: String) -> Unit
) {
    var amountStr by remember { mutableStateOf(ledger.pendingBalance.toString()) }
    var paymentMode by remember { mutableStateOf("Cash") }
    var utrId by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var modeDropdownExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("+ Add Received Amount", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Invoice: ${ledger.displayInvoiceNo} • Balance Due: ₹${formatAmt(ledger.pendingBalance)}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF0D9488))
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it; errorText = null },
                    label = { Text("Installment Amount (₹) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Payment Mode", style = MaterialTheme.typography.labelMedium)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { if (!isSaving) modeDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(text = "Mode: $paymentMode", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = modeDropdownExpanded,
                        onDismissRequest = { modeDropdownExpanded = false }
                    ) {
                        listOf("Cash", "UPI", "PhonePe", "GooglePay", "Bank Transfer").forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    paymentMode = mode
                                    modeDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = utrId,
                    onValueChange = { utrId = it },
                    label = { Text("Bank UTR / Receipt Ref (Optional)") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorText != null) {
                    Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val amt = amountStr.toDoubleOrNull()
                    if (amt == null || amt <= 0.0) {
                        errorText = "Please enter a valid amount."
                        return@Button
                    }
                    if (amt > ledger.pendingBalance + 1.0) {
                        errorText = "Amount cannot exceed remaining balance (₹${ledger.pendingBalance})."
                        return@Button
                    }
                    onSubmit(amt, paymentMode, utrId)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488), contentColor = Color.White),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Updating...")
                } else {
                    Text("Update Invoice in Place", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Cancel")
            }
        }
    )
}

private fun formatAmt(amount: Double): String {
    val formatter = java.text.NumberFormat.getNumberInstance(Locale.Builder().setLanguage("en").setRegion("IN").build())
    formatter.minimumFractionDigits = 2
    formatter.maximumFractionDigits = 2
    return formatter.format(amount)
}
