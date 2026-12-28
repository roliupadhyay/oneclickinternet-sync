package com.oneclick.adminsync.ui.dashboard

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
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
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Calendar
import java.util.Locale

private fun openAdminCustomerDatePicker(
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
fun CreateCustomerByAdminDialog(
    plans: List<BroadbandPlanOption>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        customerName: String,
        userId: String,
        mobile: String,
        address: String,
        plan: BroadbandPlanOption,
        paymentMode: String,
        activationDateIso: String,
        expiryDateIso: String
    ) -> Unit
) {
    val context = LocalContext.current

    // Merge Firestore plans with all 20 default plans (50/100/200/300/500 Mbps across 30/180/365/730 days)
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

    var customerName by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var selectedPlan by remember(activePlans) { mutableStateOf(activePlans.first()) }
    var planDropdownExpanded by remember { mutableStateOf(false) }
    var selectedPaymentMode by remember { mutableStateOf(BroadbandPlanCatalog.PAYMENT_MODES.first()) }
    var modeDropdownExpanded by remember { mutableStateOf(false) }
    var activationDateIso by remember { mutableStateOf(BroadbandPlanCatalog.todayIsoDate()) }
    var expiryDateIso by remember {
        mutableStateOf(
            BroadbandPlanCatalog.calculateExpiryDate(
                BroadbandPlanCatalog.todayIsoDate(),
                activePlans.first().validityDays
            )
        )
    }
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
                    testTag = "create_customer_back_button"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PersonAdd,
                        contentDescription = null,
                        tint = Color(0xFF059669)
                    )
                    Column {
                        Text(
                            text = "Create Customer ID (By Admin)",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "Saves customers + paid payments + A4 PDF Receipt",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF059669)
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
                    onValueChange = { customerName = it; errorText = null },
                    label = { Text("Customer Name *") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_customer_name_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = userId,
                        onValueChange = { userId = it.trimStart(); errorText = null },
                        label = { Text("User ID *") },
                        placeholder = { Text("e.g. rahul101") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("create_customer_userid_input")
                    )
                    OutlinedTextField(
                        value = mobile,
                        onValueChange = { raw ->
                            mobile = raw.filter { it.isDigit() }.take(10)
                            errorText = null
                        },
                        label = { Text("Mobile (10-digit) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("create_customer_mobile_input")
                    )
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it; errorText = null },
                    label = { Text("Full Address *") },
                    maxLines = 2,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_customer_address_input")
                )

                // Broadband Plan Dropdown (all 20 plans)
                Text(
                    text = "Broadband Plan (${activePlans.size} Plans) *",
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
                            .testTag("create_customer_plan_dropdown")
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
                                text = "${selectedPlan.speed} • ${selectedPlan.validityDays} Days • ₹${selectedPlan.amount.toLong()}",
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
                                            text = "${plan.speed} • ${plan.validityDays} Days • ₹${plan.amount.toLong()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                onClick = {
                                    selectedPlan = plan
                                    expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(
                                        activationDateIso,
                                        plan.validityDays
                                    )
                                    planDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                // Activation Date (default today) + Auto-Calculated Expiry Date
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
                                    openAdminCustomerDatePicker(context, activationDateIso) { picked ->
                                        activationDateIso = picked
                                        expiryDateIso = BroadbandPlanCatalog.calculateExpiryDate(
                                            picked,
                                            selectedPlan.validityDays
                                        )
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("create_customer_activation_date_picker")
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
                                    openAdminCustomerDatePicker(context, expiryDateIso) { picked ->
                                        expiryDateIso = picked
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("create_customer_expiry_date_picker")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Pick Expiry Date",
                                modifier = Modifier.size(16.dp),
                                tint = Color(0xFF059669)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = BroadbandPlanCatalog.formatDisplayDate(expiryDateIso),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF047857),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Payment Mode Dropdown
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
                            .testTag("create_customer_payment_mode_dropdown")
                    ) {
                        Text(
                            text = selectedPaymentMode,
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
                                    selectedPaymentMode = mode
                                    modeDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF059669).copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "✓ Counts in Today & Month Collection • Status: Paid (completed) • isExtraBill: false • excludeFromCollection: false",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF047857),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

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
                    when {
                        customerName.isBlank() -> errorText = "Customer Name is required."
                        userId.isBlank() -> errorText = "User ID is required."
                        mobile.length != 10 -> errorText = "Enter a valid 10-digit Mobile Number."
                        address.isBlank() -> errorText = "Full Address is required."
                        else -> {
                            onSubmit(
                                customerName.trim(),
                                userId.trim(),
                                mobile,
                                address.trim(),
                                selectedPlan,
                                selectedPaymentMode,
                                activationDateIso,
                                expiryDateIso
                            )
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF059669),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("submit_create_customer_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Creating...")
                } else {
                    Text("Create ID & PDF Receipt", fontWeight = FontWeight.Bold)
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
