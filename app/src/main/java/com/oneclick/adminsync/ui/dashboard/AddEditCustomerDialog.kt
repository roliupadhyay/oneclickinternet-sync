package com.oneclick.adminsync.ui.dashboard

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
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
import com.oneclick.adminsync.data.model.BroadbandPlanCatalog
import com.oneclick.adminsync.data.model.BroadbandPlanOption
import com.oneclick.adminsync.data.model.SplitterBox
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Calendar
import java.util.Locale

private val ACCOUNT_STATUS_OPTIONS = listOf("Active", "Suspended", "Expired")

private fun openExpiryDatePicker(
    context: android.content.Context,
    currentIso: String,
    onPicked: (String) -> Unit
) {
    val cal = BroadbandPlanCatalog.parseToCalendar(currentIso) ?: Calendar.getInstance()
    DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            onPicked(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth))
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}

@Composable
fun AddEditCustomerDialog(
    initialEntry: UnifiedCustomerEntry?,
    plans: List<BroadbandPlanOption>,
    splitterBoxes: List<SplitterBox> = emptyList(),
    allCustomers: List<UnifiedCustomerEntry> = emptyList(),
    isSaving: Boolean,
    errorText: String? = null,
    onDismiss: () -> Unit,
    onSave: (
        customerName: String,
        userId: String,
        mobile: String,
        area: String,
        address: String,
        plan: BroadbandPlanOption,
        expiryDateIso: String,
        accountStatus: String,
        onuMac: String,
        splitterBox: SplitterBox?,
        splitterPort: Int,
        ulkaTvActive: Boolean,
        ulkaSubscriberId: String,
        ulkaBoxMac: String,
        shareUlkaOnWhatsApp: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val isEdit = initialEntry != null && initialEntry.id.isNotBlank()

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

    val matchedInitialPlan = remember(initialEntry, activePlans) {
        if (initialEntry == null) {
            activePlans.first()
        } else {
            val rawPlan = initialEntry.planType.trim().lowercase(Locale.ROOT)
            activePlans.firstOrNull { it.name.equals(rawPlan, ignoreCase = true) }
                ?: activePlans.firstOrNull {
                    rawPlan.isNotBlank() && (it.name.lowercase(Locale.ROOT).contains(rawPlan) || rawPlan.contains(it.speed.lowercase(Locale.ROOT)))
                }
                ?: if (initialEntry.planType.isNotBlank()) {
                    BroadbandPlanOption(
                        id = "custom_existing",
                        name = initialEntry.planType.trim(),
                        speed = Regex("\\d+\\s*Mbps", RegexOption.IGNORE_CASE).find(initialEntry.planType)?.value ?: "Broadband",
                        validityDays = 30,
                        amount = initialEntry.amount
                    )
                } else {
                    activePlans.first()
                }
        }
    }

    val allPlanChoices = remember(activePlans, matchedInitialPlan) {
        if (activePlans.any { it.id == matchedInitialPlan.id && it.name == matchedInitialPlan.name }) {
            activePlans
        } else {
            listOf(matchedInitialPlan) + activePlans
        }
    }

    var customerName by remember(initialEntry) {
        mutableStateOf(
            initialEntry?.name?.takeUnless { it.equals("Customer", ignoreCase = true) && initialEntry.userId.isNotBlank() }
                ?: initialEntry?.name.orEmpty()
        )
    }
    var userId by remember(initialEntry) {
        mutableStateOf(initialEntry?.userId?.ifBlank { initialEntry.id }.orEmpty())
    }
    var mobile by remember(initialEntry) {
        mutableStateOf(initialEntry?.safePhoneDigits?.takeLast(10).orEmpty())
    }
    var area by remember(initialEntry) {
        mutableStateOf(initialEntry?.area.orEmpty())
    }
    var address by remember(initialEntry) {
        mutableStateOf(initialEntry?.fullAddress.orEmpty())
    }
    var selectedPlan by remember(matchedInitialPlan) { mutableStateOf(matchedInitialPlan) }
    var planDropdownExpanded by remember { mutableStateOf(false) }

    val initialExpiryIso = remember(initialEntry, matchedInitialPlan) {
        val existing = initialEntry?.expiryDate?.trim().orEmpty()
        if (existing.isNotBlank()) {
            BroadbandPlanCatalog.toIsoDate(existing, fallbackToday = false).ifBlank { existing }
        } else {
            BroadbandPlanCatalog.calculateExpiryDate(
                BroadbandPlanCatalog.todayIsoDate(),
                matchedInitialPlan.validityDays
            )
        }
    }
    var expiryDateIso by remember(initialExpiryIso) { mutableStateOf(initialExpiryIso) }

    val initialStatus = remember(initialEntry) {
        val raw = initialEntry?.accountStatus?.trim().orEmpty()
        ACCOUNT_STATUS_OPTIONS.firstOrNull { it.equals(raw, ignoreCase = true) } ?: "Active"
    }
    var accountStatus by remember(initialStatus) { mutableStateOf(initialStatus) }
    var onuMac by remember(initialEntry) { mutableStateOf(initialEntry?.onuMac.orEmpty()) }

    val initialSplitterBox = remember(initialEntry, splitterBoxes) {
        if (initialEntry == null) null else splitterBoxes.firstOrNull { it.matchesCustomer(initialEntry) }
    }
    var selectedSplitterBox by remember(initialSplitterBox) { mutableStateOf(initialSplitterBox) }
    var selectedSplitterPort by remember(initialEntry) { mutableIntStateOf(initialEntry?.splitterPort ?: 0) }
    var splitterDropdownExpanded by remember { mutableStateOf(false) }
    var portDropdownExpanded by remember { mutableStateOf(false) }
    var ulkaTvActive by remember(initialEntry) { mutableStateOf(initialEntry?.ulkaTvActive ?: false) }
    var ulkaSubscriberId by remember(initialEntry) { mutableStateOf(initialEntry?.ulkaSubscriberId.orEmpty()) }
    var ulkaBoxMac by remember(initialEntry) { mutableStateOf(initialEntry?.ulkaBoxMac.orEmpty()) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("add_edit_customer_dialog"),
        title = {
            BackHandler(enabled = !isSaving) { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopLeftBackButton(
                    onClick = { if (!isSaving) onDismiss() },
                    testTag = "add_edit_customer_back_button"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isEdit) Icons.Default.Edit else Icons.Default.PersonAdd,
                        contentDescription = null,
                        tint = Color(0xFF0284C7)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isEdit) "Edit Customer Profile" else "Add Customer Profile",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Update mobile number, broadband plan & expiry date",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it; localError = null },
                    label = { Text("Customer Name *") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_edit_customer_name_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = userId,
                        onValueChange = { if (!isEdit) userId = it.trimStart(); localError = null },
                        label = { Text("User ID *") },
                        placeholder = { Text("e.g. rahul101") },
                        singleLine = true,
                        readOnly = isEdit,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_edit_customer_userid_input")
                    )
                    OutlinedTextField(
                        value = mobile,
                        onValueChange = { raw ->
                            mobile = raw.filter { it.isDigit() }.take(10)
                            localError = null
                        },
                        label = { Text("Mobile (10-digit) *") },
                        placeholder = { Text("9876543210") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_edit_customer_mobile_input")
                    )
                }

                // Broadband Plan Dropdown
                Text(
                    text = "Broadband Plan (${allPlanChoices.size} Plans) *",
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
                            .testTag("add_edit_customer_plan_dropdown")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedPlan.name,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${selectedPlan.speedAndValidityLabel}${if (selectedPlan.amount > 0) " • ₹${selectedPlan.amount.toLong()}" else ""}",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Plan")
                    }
                    DropdownMenu(
                        expanded = planDropdownExpanded,
                        onDismissRequest = { planDropdownExpanded = false }
                    ) {
                        allPlanChoices.forEach { plan ->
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
                                            text = "${plan.speedAndValidityLabel}${if (plan.amount > 0) " • ₹${plan.amount.toLong()}" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                onClick = {
                                    selectedPlan = plan
                                    if (!isEdit || initialEntry?.expiryDate.isNullOrBlank()) {
                                        expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(
                                            BroadbandPlanCatalog.todayIsoDate(),
                                            plan.validityDays
                                        )
                                    }
                                    planDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                // Expiry Date Picker + Quick Renewal Preset Buttons
                Text(
                    text = "Plan Expiry Date *",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        if (!isSaving) {
                            openExpiryDatePicker(context, expiryDateIso) { picked ->
                                expiryDateIso = picked
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("add_edit_customer_expiry_picker")
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = "Pick Expiry Date",
                        tint = Color(0xFF059669),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (expiryDateIso.isNotBlank()) {
                            "${BroadbandPlanCatalog.formatDisplayDate(expiryDateIso)} ($expiryDateIso)"
                        } else {
                            "Select Expiry Date"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF047857),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("1M (30d)" to 30, "6M (180d)" to 180, "1Y (365d)" to 365).forEach { (label, days) ->
                        OutlinedButton(
                            onClick = {
                                val base = if (expiryDateIso.isNotBlank()) {
                                    BroadbandPlanCatalog.toIsoDate(expiryDateIso, fallbackToday = true)
                                } else {
                                    BroadbandPlanCatalog.todayIsoDate()
                                }
                                expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(base, days)
                            },
                            enabled = !isSaving,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("+$label", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                // Account Status Chips
                Text(
                    text = "Account Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ACCOUNT_STATUS_OPTIONS.forEach { st ->
                        val selected = accountStatus.equals(st, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { if (!isSaving) accountStatus = st },
                            label = { Text(st, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = area,
                        onValueChange = { area = it },
                        label = { Text("Area / Landmark") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_edit_customer_area_input")
                    )
                    OutlinedTextField(
                        value = onuMac,
                        onValueChange = { onuMac = it.uppercase() },
                        label = { Text("ONU MAC") },
                        placeholder = { Text("AA:BB:CC:..") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_edit_customer_mac_input")
                    )
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Full Address") },
                    maxLines = 2,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_edit_customer_address_input")
                )

                if (splitterBoxes.isNotEmpty()) {
                    Text(
                        text = "Splitter / FAT Box & Port",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.weight(1.35f)) {
                            OutlinedButton(
                                onClick = { if (!isSaving) splitterDropdownExpanded = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(
                                    text = selectedSplitterBox?.displayCode ?: "No FAT Box",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Splitter Box")
                            }
                            DropdownMenu(
                                expanded = splitterDropdownExpanded,
                                onDismissRequest = { splitterDropdownExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("None", fontWeight = FontWeight.Medium) },
                                    onClick = {
                                        selectedSplitterBox = null
                                        selectedSplitterPort = 0
                                        splitterDropdownExpanded = false
                                    }
                                )
                                splitterBoxes.forEach { box ->
                                    val used = allCustomers.count { box.matchesCustomer(it) }
                                    val free = (box.totalPorts - used).coerceAtLeast(0)
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text("${box.displayCode} (${box.displayRatio})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Text("${box.parentPortLabel} • $free Free", style = MaterialTheme.typography.labelSmall)
                                            }
                                        },
                                        onClick = {
                                            selectedSplitterBox = box
                                            if (selectedSplitterPort <= 0 || selectedSplitterPort > box.totalPorts) {
                                                val occupied = allCustomers
                                                    .filter { box.matchesCustomer(it) && it.splitterPort > 0 }
                                                    .map { it.splitterPort }
                                                    .toSet()
                                                selectedSplitterPort = (1..box.totalPorts).firstOrNull { it !in occupied } ?: 0
                                            }
                                            splitterDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        val box = selectedSplitterBox
                        if (box != null) {
                            Box(modifier = Modifier.weight(0.9f)) {
                                OutlinedButton(
                                    onClick = { if (!isSaving) portDropdownExpanded = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text(
                                        text = if (selectedSplitterPort > 0) "Port $selectedSplitterPort" else "Port -",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Port")
                                }
                                DropdownMenu(
                                    expanded = portDropdownExpanded,
                                    onDismissRequest = { portDropdownExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("No Port") },
                                        onClick = {
                                            selectedSplitterPort = 0
                                            portDropdownExpanded = false
                                        }
                                    )
                                    (1..box.totalPorts).forEach { p ->
                                        DropdownMenuItem(
                                            text = { Text("Port $p") },
                                            onClick = {
                                                selectedSplitterPort = p
                                                portDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                UlkaTvAddOnFormFields(
                    ulkaTvActive = ulkaTvActive,
                    onUlkaTvActiveChange = { ulkaTvActive = it },
                    ulkaSubscriberId = ulkaSubscriberId,
                    onUlkaSubscriberIdChange = { ulkaSubscriberId = it },
                    ulkaBoxMac = ulkaBoxMac,
                    onUlkaBoxMacChange = { ulkaBoxMac = it },
                    enabled = !isSaving
                )

                Button(
                    enabled = !isSaving,
                    onClick = {
                        when {
                            customerName.isBlank() -> localError = "Customer Name is required."
                            userId.isBlank() -> localError = "User ID is required."
                            mobile.length != 10 -> localError = "Enter a valid 10-digit Mobile Number."
                            else -> onSave(
                                customerName.trim(),
                                userId.trim(),
                                mobile,
                                area.trim(),
                                address.trim(),
                                selectedPlan,
                                expiryDateIso.trim(),
                                accountStatus,
                                onuMac.trim(),
                                selectedSplitterBox,
                                selectedSplitterPort,
                                ulkaTvActive,
                                ulkaSubscriberId.trim(),
                                ulkaBoxMac.trim().uppercase(),
                                true
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF16A34A),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("add_edit_save_share_ulka_whatsapp_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Save & Share ULKA Details on WhatsApp",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val combinedError = localError ?: errorText
                if (!combinedError.isNullOrBlank()) {
                    Text(
                        text = combinedError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    when {
                        customerName.isBlank() -> localError = "Customer Name is required."
                        userId.isBlank() -> localError = "User ID is required."
                        mobile.length != 10 -> localError = "Enter a valid 10-digit Mobile Number."
                        else -> onSave(
                            customerName.trim(),
                            userId.trim(),
                            mobile,
                            area.trim(),
                            address.trim(),
                            selectedPlan,
                            expiryDateIso.trim(),
                            accountStatus,
                            onuMac.trim(),
                            selectedSplitterBox,
                            selectedSplitterPort,
                            ulkaTvActive,
                            ulkaSubscriberId.trim(),
                            ulkaBoxMac.trim().uppercase(),
                            false
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0284C7),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("add_edit_customer_save_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Saving...")
                } else {
                    Text(if (isEdit) "Save Customer" else "Add Customer", fontWeight = FontWeight.Bold)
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
