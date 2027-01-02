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
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Router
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
import com.oneclick.adminsync.data.model.BroadbandPlanCatalog
import com.oneclick.adminsync.data.model.BroadbandPlanOption
import com.oneclick.adminsync.data.model.RouterCatalogOption
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Calendar
import java.util.Locale

private data class CustomerPickOption(
    val displayName: String,
    val mobile: String,
    val userId: String,
    val address: String
)

private data class CustomBillPreset(
    val label: String,
    val defaultAmount: String,
    val defaultValidityDays: String
)

private val BILL_PRESETS = listOf(
    CustomBillPreset("Broadband Plan", "", "30"),
    CustomBillPreset("Router / ONT Device", "1200", "0"),
    CustomBillPreset("Connection Shifting", "500", "0"),
    CustomBillPreset("Additional Fiber Cable", "300", "0"),
    CustomBillPreset("Custom Item", "", "0")
)

private fun openIsoDatePicker(
    context: android.content.Context,
    currentIso: String,
    onPicked: (String) -> Unit
) {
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

@Composable
fun CreateCustomBillDialog(
    customerEntries: List<UnifiedCustomerEntry>,
    existingTransactions: List<TransactionItem>,
    plans: List<BroadbandPlanOption> = BroadbandPlanCatalog.DEFAULT_PLANS,
    editingBill: TransactionItem? = null,
    regenerateSourceBill: TransactionItem? = null,
    billHistory: List<TransactionItem> = emptyList(),
    isSaving: Boolean = false,
    onDismiss: () -> Unit,
    onCreateBill: (TransactionItem) -> Unit
) {
    val context = LocalContext.current
    val isEditMode = editingBill != null
    var activeRegenerateSource by remember(editingBill?.id, regenerateSourceBill?.id) {
        mutableStateOf(if (editingBill == null) regenerateSourceBill else null)
    }
    val isRegenerateMode = !isEditMode && activeRegenerateSource != null
    val seedBill = editingBill ?: activeRegenerateSource

    val activePlans = remember(plans) {
        val merged = LinkedHashMap<String, BroadbandPlanOption>()
        plans.forEach { p ->
            val key = "${p.speed.lowercase(Locale.ROOT).trim()}_${p.validityDays}"
            merged[key] = p
        }
        BroadbandPlanCatalog.DEFAULT_PLANS.forEach { p ->
            val key = "${p.speed.lowercase(Locale.ROOT).trim()}_${p.validityDays}"
            if (!merged.containsKey(key)) merged[key] = p
        }
        merged.values.sortedWith(
            compareBy<BroadbandPlanOption> {
                it.speed.filter { ch -> ch.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
            }.thenBy { it.validityDays }
        )
    }

    // STRICTLY registered subscribers from the `customers` collection ONLY.
    // Excludes `partial_leads`, `bookings`, and any unverified leads completely.
    val customerOptions = remember(customerEntries) {
        val map = LinkedHashMap<String, CustomerPickOption>()
        customerEntries
            .filter { it.collection == "customers" }
            .forEach { e ->
                val cleanName = e.name.trim()
                val key = (e.userId.ifBlank { e.mobile.ifBlank { e.id } }).lowercase(Locale.ROOT)
                if (cleanName.isNotBlank() && !map.containsKey(key)) {
                    map[key] = CustomerPickOption(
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

    val initialPlan = remember(seedBill?.id, activePlans) {
        if (seedBill != null) {
            activePlans.firstOrNull {
                it.name.equals(seedBill.planType, ignoreCase = true) ||
                    (it.validityDays == seedBill.validityDays &&
                        seedBill.speedOrValidity.contains(it.speed, ignoreCase = true))
            }
        } else {
            activePlans.firstOrNull()
        }
    }

    val initialActivationIso = remember(editingBill?.id, activeRegenerateSource?.id) {
        // When regenerating a new bill, ALWAYS default to fresh today's date.
        if (editingBill != null && editingBill.serviceStartDate.isNotBlank()) {
            BroadbandPlanCatalog.toIsoDate(editingBill.serviceStartDate, fallbackToday = true)
        } else {
            BroadbandPlanCatalog.todayIsoDate()
        }
    }

    val initialValidityDaysInt = remember(seedBill?.id, initialPlan) {
        when {
            seedBill != null && seedBill.validityDays > 0 -> seedBill.validityDays
            seedBill != null -> seedBill.inferValidityDays().takeIf { it > 0 } ?: (initialPlan?.validityDays ?: 0)
            else -> initialPlan?.validityDays ?: 30
        }
    }

    val initialExpiryIso = remember(editingBill?.id, activeRegenerateSource?.id, initialActivationIso, initialValidityDaysInt) {
        when {
            editingBill != null && editingBill.serviceEndDate.isNotBlank() ->
                BroadbandPlanCatalog.toIsoDate(editingBill.serviceEndDate, fallbackToday = false)
            initialValidityDaysInt > 0 ->
                BroadbandPlanCatalog.calculateExpiryDate(initialActivationIso, initialValidityDaysInt)
            else -> ""
        }
    }

    var customerDropdownExpanded by remember(editingBill?.id) { mutableStateOf(false) }
    var historyDropdownExpanded by remember(editingBill?.id) { mutableStateOf(false) }
    var planDropdownExpanded by remember(editingBill?.id) { mutableStateOf(false) }
    var routerDropdownExpanded by remember(editingBill?.id) { mutableStateOf(false) }
    var modeDropdownExpanded by remember(editingBill?.id) { mutableStateOf(false) }

    var selectedPlan by remember(seedBill?.id, activePlans) { mutableStateOf(initialPlan) }
    var selectedRouter by remember(seedBill?.id) {
        mutableStateOf(
            if (seedBill != null) {
                BroadbandPlanCatalog.resolveRouterOption(seedBill.routerModel, seedBill.routerCategory)
            } else {
                BroadbandPlanCatalog.NONE_ROUTER_OPTION
            }
        )
    }
    var selectedPreset by remember(seedBill?.id) {
        mutableStateOf(
            when {
                seedBill == null -> "Broadband Plan"
                initialPlan != null -> "Broadband Plan"
                seedBill.billCategory.isNotBlank() && BILL_PRESETS.any { it.label == seedBill.billCategory } -> seedBill.billCategory
                else -> "Custom Item"
            }
        )
    }

    var customerName by remember(seedBill?.id) { mutableStateOf(seedBill?.customerName ?: "") }
    var mobileNumber by remember(seedBill?.id) { mutableStateOf(seedBill?.mobileNumber ?: "") }
    var userId by remember(seedBill?.id) { mutableStateOf(seedBill?.userId ?: "") }
    var address by remember(seedBill?.id) { mutableStateOf(seedBill?.customerAddress ?: "") }
    var itemTitle by remember(seedBill?.id) {
        mutableStateOf(seedBill?.planType ?: initialPlan?.name ?: "")
    }
    var customDescription by remember(seedBill?.id) { mutableStateOf(seedBill?.description ?: "") }
    var amount by remember(seedBill?.id) {
        mutableStateOf(
            seedBill?.let {
                if (it.amount % 1.0 == 0.0) it.amount.toLong().toString() else it.amount.toString()
            } ?: initialPlan?.amount?.toLong()?.toString() ?: ""
        )
    }
    var validityDays by remember(seedBill?.id) {
        mutableStateOf(initialValidityDaysInt.toString())
    }
    var speedLabel by remember(seedBill?.id) {
        mutableStateOf(
            initialPlan?.speed ?: seedBill?.speedOrValidity?.substringBefore("•")?.trim().orEmpty()
        )
    }
    var activationDateIso by remember(editingBill?.id, activeRegenerateSource?.id) {
        mutableStateOf(initialActivationIso)
    }
    var expiryDateIso by remember(editingBill?.id, activeRegenerateSource?.id) {
        mutableStateOf(initialExpiryIso)
    }

    var paymentMethod by remember(seedBill?.id) {
        mutableStateOf(
            seedBill?.paymentMethod?.takeIf { pm ->
                BroadbandPlanCatalog.PAYMENT_MODES.any { it.equals(pm, ignoreCase = true) }
            }?.let { pm ->
                BroadbandPlanCatalog.PAYMENT_MODES.first { it.equals(pm, ignoreCase = true) }
            } ?: BroadbandPlanCatalog.PAYMENT_MODES.first()
        )
    }
    // Never carry over old UTR when regenerating a new bill!
    var refId by remember(editingBill?.id, activeRegenerateSource?.id) {
        mutableStateOf(if (editingBill != null) editingBill.utrId else "")
    }
    var baseMonths by remember(seedBill?.id) {
        val inferred = when {
            (seedBill?.baseMonths ?: 0) > 0 -> seedBill!!.baseMonths
            initialValidityDaysInt >= 720 -> 24
            initialValidityDaysInt in 360..370 -> 12
            else -> (initialValidityDaysInt / 30).coerceIn(1, 24)
        }
        mutableIntStateOf(if (inferred in BroadbandPlanCatalog.BASE_DURATION_MONTHS) inferred else inferred.coerceIn(1, 12))
    }
    var extraFreeMonths by remember(seedBill?.id) {
        mutableIntStateOf((seedBill?.extraFreeMonths ?: 0).coerceIn(0, 12))
    }
    var paidNow by remember(seedBill?.id) {
        mutableStateOf(
            when {
                seedBill != null && seedBill.paidAmount >= 0.0 -> {
                    if (seedBill.paidAmount % 1.0 == 0.0) seedBill.paidAmount.toLong().toString() else seedBill.paidAmount.toString()
                }
                else -> ""
            }
        )
    }
    var promiseDate by remember(seedBill?.id) { mutableStateOf(seedBill?.promiseDate.orEmpty()) }
    var speedChipExpanded by remember { mutableStateOf(false) }
    var baseDurationExpanded by remember { mutableStateOf(false) }
    var extraFreeExpanded by remember { mutableStateOf(false) }

    var status by remember(seedBill?.id) {
        mutableStateOf(
            if (isEditMode && editingBill?.isPaid == false && editingBill.status.equals("Pending", ignoreCase = true)) {
                "Pending"
            } else {
                "Paid"
            }
        )
    }
    var errorText by remember(editingBill?.id, activeRegenerateSource?.id) { mutableStateOf<String?>(null) }

    val dialogTitleText = when {
        isEditMode -> "Edit Broadband Invoice"
        isRegenerateMode -> "Regenerate New Invoice"
        else -> "Manual Broadband Invoice"
    }
    val dialogSubtitleText = when {
        isEditMode -> "Invoice: ${editingBill?.displayInvoiceNo} • Updates Firestore & PDF"
        isRegenerateMode -> "Fresh Bill No • Today's Date • New 12-Digit UTR"
        else -> "Non-Collection A4 PDF • Excluded from Collection Totals"
    }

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
                    testTag = "custom_bill_back_button"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = when {
                            isEditMode -> Icons.Default.Edit
                            isRegenerateMode -> Icons.Default.Autorenew
                            else -> Icons.AutoMirrored.Filled.ReceiptLong
                        },
                        contentDescription = null,
                        tint = Color(0xFF0D9488)
                    )
                    Column {
                        Text(
                            text = dialogTitleText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = dialogSubtitleText,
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
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF0D9488).copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = when {
                            isEditMode -> "Edit details below. Saving updates this invoice record and regenerates the official A4 Broadband Tax Invoice."
                            isRegenerateMode -> "Regenerating for ${activeRegenerateSource?.customerName}: Name, User ID, Mobile, Address & previous Router are pre-filled. Submitting always creates a brand-new bill with a unique Bill Number, today's Date, and a new random 12-digit UTR."
                            else -> "Non-Collection Invoice: Generates a clean official A4 Broadband Tax Invoice PDF and excludes this amount from Today & Month Collection totals."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF0F766E),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                // Quick Regenerate from Bill History picker (registered customers only; hidden in Edit mode)
                if (!isEditMode && billHistory.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { if (!isSaving) historyDropdownExpanded = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("custom_bill_history_picker")
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = "Regenerate from Bill History",
                                tint = Color(0xFF4338CA),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (activeRegenerateSource != null) {
                                    "From History: ${activeRegenerateSource!!.customerName}"
                                } else {
                                    "Regenerate from Bill History (${billHistory.size})"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Previous Bill")
                        }
                        DropdownMenu(
                            expanded = historyDropdownExpanded,
                            onDismissRequest = { historyDropdownExpanded = false }
                        ) {
                            billHistory.take(40).forEach { hist ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = "${hist.customerName} (${hist.userId})",
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val routerNote = if (hist.hasSuppliedRouter) " • ${hist.displayRouterModel}" else ""
                                            Text(
                                                text = "${hist.planType.ifBlank { "Broadband Plan" }}$routerNote",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    onClick = {
                                        activeRegenerateSource = hist
                                        customerName = hist.customerName
                                        userId = hist.userId
                                        mobileNumber = hist.mobileNumber
                                        address = hist.customerAddress
                                        selectedRouter = BroadbandPlanCatalog.resolveRouterOption(
                                            hist.routerModel,
                                            hist.routerCategory
                                        )
                                        val matchedPlan = activePlans.firstOrNull {
                                            it.name.equals(hist.planType, ignoreCase = true) ||
                                                (it.validityDays == hist.validityDays &&
                                                    hist.speedOrValidity.contains(it.speed, ignoreCase = true))
                                        }
                                        val todayIso = BroadbandPlanCatalog.todayIsoDate()
                                        activationDateIso = todayIso
                                        if (matchedPlan != null) {
                                            selectedPlan = matchedPlan
                                            selectedPreset = "Broadband Plan"
                                            itemTitle = matchedPlan.name
                                            amount = matchedPlan.amount.toLong().toString()
                                            validityDays = matchedPlan.validityDays.toString()
                                            speedLabel = matchedPlan.speed
                                            expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(
                                                todayIso,
                                                matchedPlan.validityDays
                                            )
                                        } else {
                                            selectedPlan = null
                                            itemTitle = hist.planType
                                            amount = if (hist.amount % 1.0 == 0.0) hist.amount.toLong().toString() else hist.amount.toString()
                                            val vDays = hist.validityDays.takeIf { it > 0 } ?: hist.inferValidityDays()
                                            validityDays = vDays.toString()
                                            expiryDateIso = if (vDays > 0) {
                                                BroadbandPlanCatalog.calculateExpiryDate(todayIso, vDays)
                                            } else ""
                                        }
                                        BroadbandPlanCatalog.PAYMENT_MODES.firstOrNull {
                                            it.equals(hist.paymentMethod, ignoreCase = true)
                                        }?.let { paymentMethod = it }
                                        refId = ""
                                        errorText = null
                                        historyDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Registered Users Only Customer Picker (`customers` collection strictly; leads excluded)
                if (customerOptions.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { if (!isSaving) customerDropdownExpanded = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("custom_bill_customer_picker")
                        ) {
                            Text(
                                text = if (customerName.isNotBlank()) {
                                    "Registered: $customerName"
                                } else {
                                    "Pick Registered Customer (${customerOptions.size})"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Pick Registered Customer")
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
                } else {
                    Text(
                        text = "No registered customers found in 'customers' (partial & unverified leads excluded).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it; errorText = null },
                    label = { Text("Name *") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bill_name")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = userId,
                        onValueChange = { userId = it },
                        label = { Text("User ID") },
                        placeholder = { Text("Enter User ID") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_bill_user_id")
                    )
                    OutlinedTextField(
                        value = mobileNumber,
                        onValueChange = { mobileNumber = it; errorText = null },
                        label = { Text("Mobile *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_bill_mobile")
                    )
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address") },
                    singleLine = false,
                    maxLines = 2,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bill_address")
                )

                // Broadband Plan Dropdown (official 35 tariff plans: 50/100/150/200/300/500 Mbps & 1 Gbps)
                Text(
                    text = "Broadband Plan (${activePlans.size} Plans)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { if (!isSaving) planDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("custom_bill_plan_dropdown")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedPlan?.name ?: "Select a Broadband Plan",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = selectedPlan?.let {
                                    "${it.speed} • ${it.validityDays} Days • ₹${it.amount.toInt()}"
                                } ?: "Tap to pick from ${activePlans.size} official tariff plans",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Broadband Plan")
                    }
                    DropdownMenu(
                        expanded = planDropdownExpanded,
                        onDismissRequest = { planDropdownExpanded = false }
                    ) {
                        activePlans.forEach { plan ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = plan.name,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${plan.speed} • ${plan.validityDays} Days • ₹${plan.amount.toInt()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                onClick = {
                                    selectedPlan = plan
                                    selectedPreset = "Broadband Plan"
                                    val planBaseM = when {
                                        plan.validityDays >= 720 -> 24
                                        plan.validityDays in 360..370 -> 12
                                        else -> (plan.validityDays / 30).coerceIn(1, 12)
                                    }
                                    baseMonths = planBaseM
                                    val totalDays = BroadbandPlanCatalog.calculateTotalValidityDays(planBaseM, extraFreeMonths)
                                    itemTitle = plan.name
                                    amount = plan.amount.toLong().toString()
                                    validityDays = totalDays.toString()
                                    speedLabel = plan.speed
                                    expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(
                                        activationDateIso,
                                        totalDays
                                    )
                                    errorText = null
                                    planDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                // Categorized Router Dropdown (Fiber ONT Routers vs Copper Wi-Fi Routers vs None)
                Text(
                    text = "Router Supplied (Fiber ONT / Copper Wi-Fi)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { if (!isSaving) routerDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("custom_bill_router_dropdown")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Router,
                            contentDescription = "Select Router",
                            tint = if (selectedRouter.isNone) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF4338CA),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (selectedRouter.isNone) "None (No Router Supplied)" else selectedRouter.modelName,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (selectedRouter.isNone) {
                                    "Tap to pick Fiber ONT or Copper Wi-Fi Router"
                                } else {
                                    "${selectedRouter.shortCategoryLabel} • OneClick Supplied"
                                },
                                fontSize = 10.5.sp,
                                color = if (selectedRouter.isNone) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF4338CA),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Open Router Menu")
                    }
                    DropdownMenu(
                        expanded = routerDropdownExpanded,
                        onDismissRequest = { routerDropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "None (No Router Supplied)",
                                    fontWeight = if (selectedRouter.isNone) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            onClick = {
                                selectedRouter = BroadbandPlanCatalog.NONE_ROUTER_OPTION
                                routerDropdownExpanded = false
                            }
                        )
                        HorizontalDivider()
                        Text(
                            text = "Fiber ONT Routers",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF1E3A8A),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        BroadbandPlanCatalog.FIBER_ONT_ROUTERS.forEach { option ->
                            val isSelected = selectedRouter.modelName.equals(option.modelName, ignoreCase = true)
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = option.modelName,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "Fiber ONT Router",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF0D9488)
                                        )
                                    }
                                },
                                onClick = {
                                    selectedRouter = option
                                    routerDropdownExpanded = false
                                }
                            )
                        }
                        HorizontalDivider()
                        Text(
                            text = "Copper Wi-Fi Routers",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF5B21B6),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        BroadbandPlanCatalog.COPPER_WIFI_ROUTERS.forEach { option ->
                            val isSelected = selectedRouter.modelName.equals(option.modelName, ignoreCase = true)
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = option.modelName,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "Copper Wi-Fi Router",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF5B21B6)
                                        )
                                    }
                                },
                                onClick = {
                                    selectedRouter = option
                                    routerDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                if (!selectedRouter.isNone) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF4F46E5).copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${selectedRouter.shortCategoryLabel}: ${selectedRouter.modelName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF3730A3)
                            )
                            Text(
                                text = BroadbandPlanCatalog.ROUTER_SUPPLIER_LABEL,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF1E3A8A)
                            )
                        }
                    }
                }

                // Activation Date Picker + Auto-Calculated Expiry Date
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Activation Date *",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(
                            onClick = {
                                if (!isSaving) {
                                    openIsoDatePicker(context, activationDateIso) { picked ->
                                        activationDateIso = picked
                                        val days = validityDays.toIntOrNull() ?: 0
                                        if (days > 0) {
                                            expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(picked, days)
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("custom_bill_activation_date_picker")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Pick Activation Date",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = BroadbandPlanCatalog.formatDisplayDate(activationDateIso),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Expiry Date (Auto)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(
                            onClick = {
                                if (!isSaving) {
                                    openIsoDatePicker(
                                        context,
                                        expiryDateIso.ifBlank { activationDateIso }
                                    ) { picked ->
                                        expiryDateIso = picked
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("custom_bill_expiry_date_picker")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Pick Expiry Date",
                                modifier = Modifier.size(16.dp),
                                tint = Color(0xFF0D9488)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (expiryDateIso.isNotBlank()) {
                                    BroadbandPlanCatalog.formatDisplayDate(expiryDateIso)
                                } else {
                                    "One-Time"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0F766E),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Text(
                    text = "Or Quick Item Preset",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(BILL_PRESETS, key = { it.label }) { preset ->
                        FilterChip(
                            selected = selectedPreset == preset.label,
                            onClick = {
                                if (!isSaving) {
                                    selectedPreset = preset.label
                                    when (preset.label) {
                                        "Broadband Plan" -> {
                                            val p = selectedPlan ?: activePlans.firstOrNull()
                                            selectedPlan = p
                                            p?.let {
                                                val planBaseM = when {
                                                    it.validityDays >= 720 -> 24
                                                    it.validityDays in 360..370 -> 12
                                                    else -> (it.validityDays / 30).coerceIn(1, 12)
                                                }
                                                baseMonths = planBaseM
                                                val totalDays = BroadbandPlanCatalog.calculateTotalValidityDays(planBaseM, extraFreeMonths)
                                                itemTitle = it.name
                                                amount = it.amount.toLong().toString()
                                                validityDays = totalDays.toString()
                                                speedLabel = it.speed
                                                expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(
                                                    activationDateIso,
                                                    totalDays
                                                )
                                            }
                                        }
                                        "Custom Item" -> {
                                            selectedPlan = null
                                            itemTitle = ""
                                            validityDays = "0"
                                            speedLabel = ""
                                            expiryDateIso = ""
                                        }
                                        else -> {
                                            selectedPlan = null
                                            itemTitle = preset.label
                                            if (preset.defaultAmount.isNotBlank()) amount = preset.defaultAmount
                                            validityDays = preset.defaultValidityDays
                                            speedLabel = ""
                                            val d = preset.defaultValidityDays.toIntOrNull() ?: 0
                                            expiryDateIso = if (d > 0) {
                                                BroadbandPlanCatalog.calculateExpiryDate(activationDateIso, d)
                                            } else ""
                                        }
                                    }
                                    errorText = null
                                }
                            },
                            label = { Text(preset.label, fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }

                OutlinedTextField(
                    value = itemTitle,
                    onValueChange = { itemTitle = it; errorText = null },
                    label = { Text("Plan / Item Name *") },
                    placeholder = { Text("e.g. 100 Mbps Unlimited Fiber") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bill_item")
                )

                OutlinedTextField(
                    value = customDescription,
                    onValueChange = { customDescription = it },
                    label = { Text("Description / Service Note") },
                    placeholder = { Text("Optional notes shown on A4 PDF invoice") },
                    maxLines = 2,
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it; errorText = null },
                        label = { Text("Amount (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_bill_amount")
                    )
                    OutlinedTextField(
                        value = validityDays,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() }
                            validityDays = clean
                            val days = clean.toIntOrNull() ?: 0
                            expiryDateIso = if (days > 0) {
                                BroadbandPlanCatalog.calculateExpiryDate(activationDateIso, days)
                            } else {
                                ""
                            }
                        },
                        label = { Text("Validity Days") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.weight(0.85f)
                    )
                }

                // Official OneClick Internet Tariff Matrix: Speed + Base Duration (1M-24M) + Extra Free Months (+0 to +12)
                val speedChoices = BroadbandPlanCatalog.TARIFF_SPEED_OPTIONS
                val matchedTariffAmount = BroadbandPlanCatalog.lookupTariffAmount(speedLabel, baseMonths)
                val totalCombinedMonths = baseMonths + extraFreeMonths
                val computedTotalDays = BroadbandPlanCatalog.calculateTotalValidityDays(baseMonths, extraFreeMonths)

                fun applyTariffSelection(newSpeed: String, newBaseMonths: Int, newExtraMonths: Int, updateAmount: Boolean) {
                    speedLabel = newSpeed
                    baseMonths = newBaseMonths
                    extraFreeMonths = newExtraMonths
                    val totalDays = BroadbandPlanCatalog.calculateTotalValidityDays(newBaseMonths, newExtraMonths)
                    if (newSpeed.isNotBlank() && selectedPreset == "Broadband Plan") {
                        itemTitle = "$newSpeed Unlimited Fiber - ${BroadbandPlanCatalog.formatMonthLabel(newBaseMonths)}"
                    }
                    if (updateAmount) {
                        val tariffPrice = BroadbandPlanCatalog.lookupTariffAmount(newSpeed, newBaseMonths)
                        if (tariffPrice != null) {
                            amount = tariffPrice.toString()
                        }
                    }
                    selectedPlan = activePlans.firstOrNull {
                        it.speed.equals(newSpeed, ignoreCase = true) &&
                            it.validityDays == BroadbandPlanCatalog.calculateMonthsToDays(newBaseMonths)
                    }
                    validityDays = totalDays.toString()
                    expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(activationDateIso, totalDays)
                    errorText = null
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { if (!isSaving) speedChipExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("custom_bill_speed_dropdown")
                    ) {
                        Text(
                            text = "Speed: ${speedLabel.ifBlank { "Select Speed" }}",
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Pick Speed")
                    }
                    DropdownMenu(
                        expanded = speedChipExpanded,
                        onDismissRequest = { speedChipExpanded = false }
                    ) {
                        speedChoices.forEach { spd ->
                            val rateHint = BroadbandPlanCatalog.lookupTariffAmount(spd, baseMonths)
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
                                    applyTariffSelection(
                                        newSpeed = spd,
                                        newBaseMonths = baseMonths,
                                        newExtraMonths = extraFreeMonths,
                                        updateAmount = true
                                    )
                                    speedChipExpanded = false
                                }
                            )
                        }
                    }
                }

                // Side-by-side Base Duration (1M-24M) & + Extra Free Month (+0 to +12) Dropdowns
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Base Duration",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { if (!isSaving) baseDurationExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("custom_bill_base_duration_dropdown")
                            ) {
                                Text(
                                    text = BroadbandPlanCatalog.formatMonthLabel(baseMonths),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Pick Base Duration", modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = baseDurationExpanded,
                                onDismissRequest = { baseDurationExpanded = false }
                            ) {
                                BroadbandPlanCatalog.BASE_DURATION_MONTHS.forEach { m ->
                                    val rateHint = BroadbandPlanCatalog.lookupTariffAmount(speedLabel, m)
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
                                            applyTariffSelection(
                                                newSpeed = speedLabel,
                                                newBaseMonths = m,
                                                newExtraMonths = extraFreeMonths,
                                                updateAmount = true
                                            )
                                            baseDurationExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "+ Extra Free Month",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0D9488)
                        )
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { if (!isSaving) extraFreeExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("custom_bill_extra_free_dropdown")
                            ) {
                                Text(
                                    text = BroadbandPlanCatalog.formatExtraMonthLabel(extraFreeMonths),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF0F766E),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = "Pick Extra Free Months",
                                    tint = Color(0xFF0D9488),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = extraFreeExpanded,
                                onDismissRequest = { extraFreeExpanded = false }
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
                                            applyTariffSelection(
                                                newSpeed = speedLabel,
                                                newBaseMonths = baseMonths,
                                                newExtraMonths = fm,
                                                updateAmount = false
                                            )
                                            extraFreeExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Live Total Validity & Tariff Summary
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0D9488).copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Total Validity: ${baseMonths}M Base + ${extraFreeMonths}M Free = $totalCombinedMonths ${if (totalCombinedMonths == 1) "Month" else "Months"} ($computedTotalDays Days)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F766E)
                        )
                        Text(
                            text = buildString {
                                if (expiryDateIso.isNotBlank()) {
                                    append("Expires: ${BroadbandPlanCatalog.formatDisplayDate(expiryDateIso)} • ")
                                }
                                if (matchedTariffAmount != null) {
                                    append("Official Tariff: ₹$matchedTariffAmount (editable)")
                                } else {
                                    append("Custom Rate (enter Amount manually)")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val parsedTotalAmt = amount.toDoubleOrNull() ?: 0.0
                val parsedPaidAmt = paidNow.toDoubleOrNull() ?: parsedTotalAmt
                val computedDue = (parsedTotalAmt - parsedPaidAmt).coerceAtLeast(0.0)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = paidNow,
                        onValueChange = { paidNow = it; errorText = null },
                        label = { Text("Paid Now (₹)") },
                        placeholder = { Text(if (amount.isNotBlank()) amount else "Full") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f).testTag("custom_bill_paid_now")
                    )
                    OutlinedTextField(
                        value = promiseDate,
                        onValueChange = { promiseDate = it },
                        label = { Text("Promise Due Date") },
                        placeholder = { Text("e.g. 15 Jan 2027") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f).testTag("custom_bill_promise_date")
                    )
                }
                if (computedDue > 0.0) {
                    Text(
                        text = "Balance Due: ₹${if (computedDue % 1.0 == 0.0) computedDue.toLong() else String.format(Locale.US, "%.2f", computedDue)} • Invoice will be stamped PARTIAL / BALANCE DUE",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFB45309)
                    )
                }

                // Payment Mode Dropdown (UPI, Cash, NetBanking, Debit Card, Credit Card)
                Text(
                    text = "Payment Mode *",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { if (!isSaving) modeDropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("custom_bill_payment_mode_dropdown")
                    ) {
                        Text(
                            text = paymentMethod,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Payment Mode")
                    }
                    DropdownMenu(
                        expanded = modeDropdownExpanded,
                        onDismissRequest = { modeDropdownExpanded = false }
                    ) {
                        BroadbandPlanCatalog.PAYMENT_MODES.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode, fontWeight = FontWeight.Medium) },
                                onClick = {
                                    paymentMethod = mode
                                    modeDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = refId,
                    onValueChange = { refId = it },
                    label = { Text("Bank UTR / Ref No. (Optional)") },
                    placeholder = {
                        Text(
                            if (isEditMode) {
                                "Auto-generated 12-digit UTR if blank"
                            } else {
                                "Fresh random 12-digit UTR on submit"
                            }
                        )
                    },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bill_utr_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Status:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf("Paid", "Pending").forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { if (!isSaving) status = st },
                            label = { Text(st, fontSize = 12.sp) }
                        )
                    }
                }

                Text(
                    text = "GST: Not Applicable (All-Inclusive Tariff)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    val parsedAmount = amount.toDoubleOrNull()
                    if (customerName.isBlank() || mobileNumber.isBlank()) {
                        errorText = "Name and Mobile are required."
                        return@Button
                    }
                    if (itemTitle.isBlank()) {
                        errorText = "Please select a Broadband Plan or enter an item name."
                        return@Button
                    }
                    if (parsedAmount == null || parsedAmount <= 0.0) {
                        errorText = "Please enter a valid Amount (₹)."
                        return@Button
                    }
                    val vDays = validityDays.toIntOrNull() ?: 0
                    val computedExpiry = when {
                        expiryDateIso.isNotBlank() -> expiryDateIso
                        vDays > 0 -> BroadbandPlanCatalog.calculateExpiryDate(activationDateIso, vDays)
                        else -> ""
                    }
                    val computedSpeedOrValidity = when {
                        speedLabel.isNotBlank() && vDays > 0 -> "$speedLabel • $vDays Days"
                        vDays > 0 -> "$vDays Days Validity"
                        speedLabel.isNotBlank() -> speedLabel
                        else -> "One-Time Charge"
                    }
                    val rCat = if (selectedRouter.isNone) "" else selectedRouter.category
                    val rModel = if (selectedRouter.isNone) "" else selectedRouter.modelName
                    val rSupplier = if (selectedRouter.isNone) "" else BroadbandPlanCatalog.ROUTER_SUPPLIER_LABEL

                    val isOnline = !paymentMethod.equals("Cash", ignoreCase = true)
                    val trimmedInputUtr = refId.trim()
                    if (isOnline && trimmedInputUtr.isNotBlank() && (trimmedInputUtr.length != 12 || !trimmedInputUtr.all { it.isDigit() })) {
                        errorText = "Online/UPI payments require a strict 12-digit numeric UTR."
                        return@Button
                    }
                    val resolvedPaidAmount = paidNow.toDoubleOrNull()?.coerceIn(0.0, parsedAmount)
                        ?: if (status.equals("Pending", ignoreCase = true)) 0.0 else parsedAmount
                    val resolvedPendingBalance = (parsedAmount - resolvedPaidAmount).coerceAtLeast(0.0)
                    val resolvedStatus = when {
                        resolvedPendingBalance <= 0.0 -> "Paid"
                        resolvedPaidAmount > 0.0 -> "Partial"
                        else -> "Pending"
                    }

                    val resultingBill = if (editingBill != null) {
                        editingBill.copy(
                            customerName = customerName.trim(),
                            mobileNumber = mobileNumber.trim(),
                            userId = userId.trim().ifEmpty { editingBill.userId },
                            customerAddress = address.trim(),
                            planType = itemTitle.trim(),
                            description = customDescription.trim(),
                            validityDays = vDays,
                            speedOrValidity = computedSpeedOrValidity,
                            amount = parsedAmount,
                            paidAmount = resolvedPaidAmount,
                            pendingBalance = resolvedPendingBalance,
                            promiseDate = promiseDate.trim(),
                            baseMonths = baseMonths,
                            extraFreeMonths = extraFreeMonths,
                            paymentMethod = paymentMethod,
                            gateway = paymentMethod,
                            utrId = trimmedInputUtr,
                            status = resolvedStatus,
                            paymentStatus = resolvedStatus,
                            billCategory = if (selectedPreset == "Broadband Plan") "Broadband Internet Subscription" else selectedPreset,
                            serviceStartDate = activationDateIso,
                            serviceEndDate = computedExpiry,
                            isCustomBill = true,
                            routerCategory = rCat,
                            routerModel = rModel,
                            routerSupplier = rSupplier
                        )
                    } else {
                        val cleanedInputUtr = trimmedInputUtr
                        val previousUtr = activeRegenerateSource?.utrId?.trim().orEmpty()
                        val freshUtr = if (isOnline && cleanedInputUtr.length == 12 && cleanedInputUtr.all { it.isDigit() } && !cleanedInputUtr.equals(previousUtr, ignoreCase = true)) {
                            cleanedInputUtr
                        } else if (!isOnline) {
                            cleanedInputUtr
                        } else {
                            ""
                        }
                        TransactionItem(
                            collection = "billing_ledger",
                            customerName = customerName.trim(),
                            mobileNumber = mobileNumber.trim(),
                            userId = userId.trim().ifEmpty { "OC-${(10000..99999).random()}" },
                            customerAddress = address.trim(),
                            planType = itemTitle.trim(),
                            description = customDescription.trim(),
                            validityDays = vDays,
                            speedOrValidity = computedSpeedOrValidity,
                            amount = parsedAmount,
                            paidAmount = resolvedPaidAmount,
                            pendingBalance = resolvedPendingBalance,
                            promiseDate = promiseDate.trim(),
                            baseMonths = baseMonths,
                            extraFreeMonths = extraFreeMonths,
                            paymentMethod = paymentMethod,
                            gateway = paymentMethod,
                            utrId = freshUtr,
                            invoiceNo = "", // Allocated atomically via counters/invoice_seq (OCI-2027-XXXX)
                            timestamp = Timestamp.now(),
                            status = resolvedStatus,
                            paymentStatus = resolvedStatus,
                            operatorId = "oneclicknet",
                            billCategory = if (selectedPreset == "Broadband Plan") "Broadband Internet Subscription" else selectedPreset,
                            isCustomBill = true,
                            isExtraBill = true,
                            excludeFromCollection = true,
                            source = "AdminSync",
                            serviceStartDate = activationDateIso,
                            serviceEndDate = computedExpiry,
                            routerCategory = rCat,
                            routerModel = rModel,
                            routerSupplier = rSupplier
                        )
                    }
                    onCreateBill(resultingBill)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0D9488),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("submit_custom_bill_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving...")
                } else {
                    Text(
                        text = when {
                            isEditMode -> "Save & Regenerate PDF"
                            isRegenerateMode -> "Create New Invoice PDF"
                            else -> "Generate Invoice A4 PDF"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSaving,
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
