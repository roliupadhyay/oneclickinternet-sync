package com.oneclick.adminsync.ui.dashboard

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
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
import com.google.firebase.Timestamp
import com.oneclick.adminsync.data.model.BillingLedgerItem
import com.oneclick.adminsync.data.model.BroadbandPlanCatalog
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Calendar
import java.util.Locale

private data class LedgerCustomerPick(
    val displayName: String,
    val mobile: String,
    val userId: String,
    val address: String
)

private val SPEED_OPTIONS = BroadbandPlanCatalog.TARIFF_SPEED_OPTIONS

@Composable
fun CreateBillingLedgerDialog(
    customerEntries: List<UnifiedCustomerEntry>,
    isSaving: Boolean = false,
    onDismiss: () -> Unit,
    onCreateLedger: (BillingLedgerItem) -> Unit
) {
    val context = LocalContext.current

    val customerOptions = remember(customerEntries) {
        val map = LinkedHashMap<String, LedgerCustomerPick>()
        customerEntries
            .filter { it.collection == "customers" }
            .forEach { e ->
                val cleanName = e.name.trim()
                val key = (e.userId.ifBlank { e.mobile.ifBlank { e.id } }).lowercase(Locale.ROOT)
                if (cleanName.isNotBlank() && !map.containsKey(key)) {
                    map[key] = LedgerCustomerPick(
                        displayName = cleanName,
                        mobile = e.mobile,
                        userId = e.userId.ifBlank { e.id },
                        address = listOf(e.fullAddress, e.area)
                            .filter { it.isNotBlank() }
                            .distinct()
                            .joinToString(", ")
                    )
                }
            }
        map.values.sortedBy { it.displayName.lowercase(Locale.ROOT) }
    }

    var customerDropdownExpanded by remember { mutableStateOf(false) }
    var speedDropdownExpanded by remember { mutableStateOf(false) }
    var baseDurationDropdownExpanded by remember { mutableStateOf(false) }
    var extraFreeDropdownExpanded by remember { mutableStateOf(false) }
    var modeDropdownExpanded by remember { mutableStateOf(false) }

    var customerName by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }

    var selectedSpeed by remember { mutableStateOf("100 Mbps") }
    var baseMonths by remember { mutableIntStateOf(1) }
    var extraFreeMonths by remember { mutableIntStateOf(0) }

    var totalAmount by remember {
        mutableStateOf(BroadbandPlanCatalog.lookupTariffAmount("100 Mbps", 1)?.toString() ?: "600")
    }
    var paidAmount by remember {
        mutableStateOf(BroadbandPlanCatalog.lookupTariffAmount("100 Mbps", 1)?.toString() ?: "600")
    }
    var paymentMode by remember { mutableStateOf("Cash") }
    var promiseDateIso by remember { mutableStateOf("") }

    val activationIso = remember { BroadbandPlanCatalog.todayIsoDate() }

    val bMonths = baseMonths
    val eMonths = extraFreeMonths.coerceIn(0, 12)
    val totalValDays = BroadbandPlanCatalog.calculateTotalValidityDays(bMonths, eMonths)

    val computedExpiryIso = remember(activationIso, totalValDays) {
        BroadbandPlanCatalog.calculateExpiryDate(activationIso, totalValDays)
    }

    val tAmt = totalAmount.toDoubleOrNull() ?: 0.0
    val pAmt = paidAmount.toDoubleOrNull() ?: 0.0
    val pendingBal = (tAmt - pAmt).coerceAtLeast(0.0)

    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            BackHandler(enabled = !isSaving) { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopLeftBackButton(
                    onClick = { if (!isSaving) onDismiss() },
                    testTag = "billing_ledger_dialog_back"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = Color(0xFF0D9488)
                    )
                    Column {
                        Text(
                            text = "+ New Cash Collection & Bill",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Backed by billing_ledger & counters/invoice_seq",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF0D9488)
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Registered Customer Picker
                if (customerOptions.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { if (!isSaving) customerDropdownExpanded = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ledger_customer_picker")
                        ) {
                            Text(
                                text = if (customerName.isNotBlank()) "Customer: $customerName" else "Pick Registered Customer (${customerOptions.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Select")
                        }
                        DropdownMenu(
                            expanded = customerDropdownExpanded,
                            onDismissRequest = { customerDropdownExpanded = false }
                        ) {
                            customerOptions.take(50).forEach { opt ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(opt.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(
                                                "${opt.mobile.ifBlank { "No Mobile" }} • ${opt.userId}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    },
                                    onClick = {
                                        customerName = opt.displayName
                                        mobileNumber = opt.mobile
                                        userId = opt.userId
                                        address = opt.address
                                        errorText = null
                                        customerDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it; errorText = null },
                    label = { Text("Customer Name *") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth().testTag("ledger_customer_name")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = userId,
                        onValueChange = { userId = it },
                        label = { Text("User ID") },
                        placeholder = { Text("e.g. OCI-1001") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f).testTag("ledger_user_id")
                    )
                    OutlinedTextField(
                        value = mobileNumber,
                        onValueChange = { mobileNumber = it; errorText = null },
                        label = { Text("Mobile *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f).testTag("ledger_mobile")
                    )
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Installation Address") },
                    singleLine = false,
                    maxLines = 2,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth().testTag("ledger_address")
                )

                val matchedTariffAmount = BroadbandPlanCatalog.lookupTariffAmount(selectedSpeed, bMonths)
                val totalCombinedMonths = bMonths + eMonths

                // Plan Speed Dropdown
                Text("Plan Speed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { if (!isSaving) speedDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ledger_speed_dropdown")
                    ) {
                        Text(
                            text = "Speed: $selectedSpeed",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Speed")
                    }
                    DropdownMenu(
                        expanded = speedDropdownExpanded,
                        onDismissRequest = { speedDropdownExpanded = false }
                    ) {
                        SPEED_OPTIONS.forEach { spd ->
                            val rateHint = BroadbandPlanCatalog.lookupTariffAmount(spd, bMonths)
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(spd, fontWeight = FontWeight.Medium)
                                        if (rateHint != null) {
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = "₹$rateHint",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF0D9488),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    val prevTariff = BroadbandPlanCatalog.lookupTariffAmount(selectedSpeed, bMonths)?.toString()
                                    selectedSpeed = spd
                                    val nextTariff = BroadbandPlanCatalog.lookupTariffAmount(spd, bMonths)
                                    if (nextTariff != null) {
                                        val shouldSyncPaid = paidAmount == totalAmount || paidAmount == prevTariff
                                        totalAmount = nextTariff.toString()
                                        if (shouldSyncPaid) paidAmount = nextTariff.toString()
                                    }
                                    speedDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                // Base Duration (1M-24M) + Extra Free Month (+0 to +12) Side-by-Side Dropdowns
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Base Duration", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { if (!isSaving) baseDurationDropdownExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ledger_base_duration_dropdown")
                            ) {
                                Text(
                                    text = BroadbandPlanCatalog.formatMonthLabel(bMonths),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Base Duration", modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = baseDurationDropdownExpanded,
                                onDismissRequest = { baseDurationDropdownExpanded = false }
                            ) {
                                BroadbandPlanCatalog.BASE_DURATION_MONTHS.forEach { m ->
                                    val rateHint = BroadbandPlanCatalog.lookupTariffAmount(selectedSpeed, m)
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(BroadbandPlanCatalog.formatMonthLabel(m), fontWeight = FontWeight.Medium)
                                                if (rateHint != null) {
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Text(
                                                        text = "₹$rateHint",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color(0xFF0D9488),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            val prevTariff = BroadbandPlanCatalog.lookupTariffAmount(selectedSpeed, bMonths)?.toString()
                                            baseMonths = m
                                            val nextTariff = BroadbandPlanCatalog.lookupTariffAmount(selectedSpeed, m)
                                            if (nextTariff != null) {
                                                val shouldSyncPaid = paidAmount == totalAmount || paidAmount == prevTariff
                                                totalAmount = nextTariff.toString()
                                                if (shouldSyncPaid) paidAmount = nextTariff.toString()
                                            }
                                            baseDurationDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("+ Extra Free Month", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = Color(0xFF0D9488))
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { if (!isSaving) extraFreeDropdownExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("ledger_extra_free_dropdown")
                            ) {
                                Text(
                                    text = BroadbandPlanCatalog.formatExtraMonthLabel(eMonths),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF0F766E),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = "Select Extra Free Months",
                                    tint = Color(0xFF0D9488),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = extraFreeDropdownExpanded,
                                onDismissRequest = { extraFreeDropdownExpanded = false }
                            ) {
                                BroadbandPlanCatalog.EXTRA_FREE_MONTHS.forEach { fm ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (fm == 0) "+ 0 Month (No Bonus)" else BroadbandPlanCatalog.formatExtraMonthLabel(fm),
                                                fontWeight = FontWeight.Medium,
                                                color = if (fm > 0) Color(0xFF0F766E) else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        onClick = {
                                            extraFreeMonths = fm
                                            extraFreeDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0D9488).copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Total Validity: ${bMonths}M Base + ${eMonths}M Free = $totalCombinedMonths ${if (totalCombinedMonths == 1) "Month" else "Months"} ($totalValDays Days)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF0F766E),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = buildString {
                                append("Expires: ${BroadbandPlanCatalog.formatDisplayDate(computedExpiryIso)} • ")
                                if (matchedTariffAmount != null) {
                                    append("Official Tariff: ₹$matchedTariffAmount (editable)")
                                } else {
                                    append("Custom Rate (enter Total Bill manually)")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Amounts & Pending Balance
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = totalAmount,
                        onValueChange = { totalAmount = it },
                        label = { Text("Total Bill (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = paidAmount,
                        onValueChange = { paidAmount = it; errorText = null },
                        label = { Text("Paid Now (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (pendingBal > 0.0) Color(0xFFFEF3C7) else Color(0xFFD1FAE5),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (pendingBal > 0.0) "⚠️ Balance Due:" else "✅ Fully Paid:",
                            fontWeight = FontWeight.Bold,
                            color = if (pendingBal > 0.0) Color(0xFFB45309) else Color(0xFF047857)
                        )
                        Text(
                            text = "₹${formatPlainAmt(pendingBal)}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = if (pendingBal > 0.0) Color(0xFFB45309) else Color(0xFF047857)
                        )
                    }
                }

                if (pendingBal > 0.0) {
                    OutlinedButton(
                        onClick = {
                            openIsoDatePicker(context, promiseDateIso.ifBlank { BroadbandPlanCatalog.todayIsoDate() }) { picked ->
                                promiseDateIso = picked
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (promiseDateIso.isNotBlank()) "Promise Due Date: $promiseDateIso" else "Set Promise / Next Due Date *",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD97706)
                        )
                    }
                }

                // Payment Mode Dropdown
                Text("Payment Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

                if (errorText != null) {
                    Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val tAmtVal = totalAmount.toDoubleOrNull()
                    val pAmtVal = paidAmount.toDoubleOrNull()
                    if (customerName.isBlank() || mobileNumber.isBlank()) {
                        errorText = "Customer Name and Mobile are required."
                        return@Button
                    }
                    if (tAmtVal == null || tAmtVal <= 0.0 || pAmtVal == null || pAmtVal < 0.0) {
                        errorText = "Please enter valid amounts."
                        return@Button
                    }
                    if (pAmtVal > tAmtVal) {
                        errorText = "Paid Now cannot exceed Total Bill Amount."
                        return@Button
                    }
                    if (pendingBal > 0.0 && promiseDateIso.isBlank()) {
                        errorText = "Promise / Next Due Date is required when Pending Balance > 0."
                        return@Button
                    }

                    val statusStr = if (pendingBal <= 0.0) "Paid" else "Partial"
                    val initialHistory = if (pAmtVal > 0.0) {
                        listOf(
                            com.oneclick.adminsync.data.model.PaymentInstallment(
                                id = java.util.UUID.randomUUID().toString(),
                                amount = pAmtVal,
                                paymentMode = paymentMode,
                                utrId = "UTR-${(100000..999999).random()}",
                                date = BroadbandPlanCatalog.formatDisplayDate(activationIso),
                                timestamp = Timestamp.now()
                            )
                        )
                    } else emptyList()

                    val ledgerItem = BillingLedgerItem(
                        id = "",
                        invoiceNo = "", // Generated atomically via transaction on counters/invoice_seq
                        userId = userId.trim().ifBlank { "OCI-${(10000..99999).random()}" },
                        customerName = customerName.trim(),
                        mobile = mobileNumber.trim(),
                        address = address.trim(),
                        planSpeed = selectedSpeed,
                        baseMonths = bMonths,
                        extraFreeMonths = eMonths,
                        totalValidityDays = totalValDays,
                        totalAmount = tAmtVal,
                        paidAmount = pAmtVal,
                        pendingBalance = pendingBal,
                        paymentMode = paymentMode,
                        status = statusStr,
                        promiseDate = promiseDateIso,
                        activationDate = activationIso,
                        expiryDate = computedExpiryIso,
                        paymentHistory = initialHistory,
                        timestamp = Timestamp.now()
                    )
                    onCreateLedger(ledgerItem)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488), contentColor = Color.White),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text("Save & Generate Invoice No.", fontWeight = FontWeight.Bold)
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

private fun formatPlainAmt(amount: Double): String {
    val formatter = java.text.NumberFormat.getNumberInstance(Locale.Builder().setLanguage("en").setRegion("IN").build())
    formatter.minimumFractionDigits = 2
    formatter.maximumFractionDigits = 2
    return formatter.format(amount)
}

private fun openIsoDatePicker(context: android.content.Context, currentIso: String, onPicked: (String) -> Unit) {
    val cal = BroadbandPlanCatalog.parseToCalendar(currentIso) ?: Calendar.getInstance()
    DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            val pickedIso = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)
            onPicked(pickedIso)
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}
