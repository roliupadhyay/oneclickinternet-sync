package com.oneclick.adminsync.ui.dashboard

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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.google.firebase.Timestamp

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
    CustomBillPreset("Router / ONT Device", "1200", "0"),
    CustomBillPreset("Connection Shifting", "500", "0"),
    CustomBillPreset("Extra Fiber Cable", "300", "0"),
    CustomBillPreset("Custom Broadband Plan", "699", "30"),
    CustomBillPreset("Custom Item", "", "0")
)

@Composable
fun CreateCustomBillDialog(
    customerEntries: List<UnifiedCustomerEntry>,
    existingTransactions: List<TransactionItem>,
    onDismiss: () -> Unit,
    onCreateBill: (TransactionItem) -> Unit
) {
    val customerOptions = remember(customerEntries, existingTransactions) {
        val map = LinkedHashMap<String, CustomerPickOption>()
        customerEntries.forEach { e ->
            val key = (e.mobile.ifBlank { e.userId.ifBlank { e.name } }).lowercase()
            if (e.name.isNotBlank() && !map.containsKey(key)) {
                map[key] = CustomerPickOption(
                    displayName = e.name,
                    mobile = e.mobile,
                    userId = e.userId.ifBlank { "OC-${e.id.takeLast(5).uppercase()}" },
                    address = listOf(e.fullAddress, e.area).filter { it.isNotBlank() }.distinct().joinToString(", ")
                )
            }
        }
        existingTransactions.forEach { t ->
            val key = (t.mobileNumber.ifBlank { t.userId.ifBlank { t.customerName } }).lowercase()
            if (t.customerName.isNotBlank() && !map.containsKey(key)) {
                map[key] = CustomerPickOption(
                    displayName = t.customerName,
                    mobile = t.mobileNumber,
                    userId = t.userId,
                    address = t.customerAddress
                )
            }
        }
        map.values.toList()
    }

    var customerDropdownExpanded by remember { mutableStateOf(false) }
    var selectedPreset by remember { mutableStateOf(BILL_PRESETS.first().label) }
    var customerName by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var itemTitle by remember { mutableStateOf(BILL_PRESETS.first().label) }
    var customDescription by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf(BILL_PRESETS.first().defaultAmount) }
    var validityDays by remember { mutableStateOf(BILL_PRESETS.first().defaultValidityDays) }
    var paymentMethod by remember { mutableStateOf("Cash") }
    var refId by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Paid") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "custom_bill_back_button"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Create Extra / Custom Bill",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "OneClickAdmin_Sync Exclusive • Syncs to Customer View Bill",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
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
                if (customerOptions.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { customerDropdownExpanded = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("custom_bill_customer_picker")
                        ) {
                            Text(
                                text = if (customerName.isNotBlank()) "Selected: $customerName" else "Pick Existing Customer (${customerOptions.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = customerDropdownExpanded,
                            onDismissRequest = { customerDropdownExpanded = false }
                        ) {
                            customerOptions.take(30).forEach { opt ->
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bill_name")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = mobileNumber,
                        onValueChange = { mobileNumber = it; errorText = null },
                        label = { Text("Mobile *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_bill_mobile")
                    )
                    OutlinedTextField(
                        value = userId,
                        onValueChange = { userId = it },
                        label = { Text("User ID") },
                        placeholder = { Text("Enter User ID") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_bill_user_id")
                    )
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Full Address (421306)") },
                    singleLine = false,
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bill_address")
                )

                Text(
                    text = "Bill Item Preset",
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
                                selectedPreset = preset.label
                                itemTitle = if (preset.label == "Custom Item") "" else preset.label
                                if (preset.defaultAmount.isNotBlank()) amount = preset.defaultAmount
                                validityDays = preset.defaultValidityDays
                                errorText = null
                            },
                            label = { Text(preset.label, fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }

                OutlinedTextField(
                    value = itemTitle,
                    onValueChange = { itemTitle = it; errorText = null },
                    label = { Text("Item / Service Name *") },
                    placeholder = { Text("e.g. Dual Band ONT Router") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_bill_item")
                )

                OutlinedTextField(
                    value = customDescription,
                    onValueChange = { customDescription = it },
                    label = { Text("Extra Description / Speed Detail") },
                    placeholder = { Text("Optional notes shown on PDF bill") },
                    maxLines = 2,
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
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_bill_amount")
                    )
                    OutlinedTextField(
                        value = validityDays,
                        onValueChange = { validityDays = it },
                        label = { Text("Validity Days") },
                        placeholder = { Text("0 = One-Time") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_bill_validity")
                    )
                }

                Text(
                    text = "Payment Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Cash", "UPI", "PayU").forEach { mode ->
                        FilterChip(
                            selected = paymentMethod == mode,
                            onClick = { paymentMethod = mode },
                            label = { Text(mode, fontSize = 12.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = refId,
                    onValueChange = { refId = it },
                    label = { Text("Bank UTR / Ref No. (Optional)") },
                    placeholder = { Text("Enter UTR / Cash Ref (auto if blank)") },
                    singleLine = true,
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
                            onClick = { status = st },
                            label = { Text(st, fontSize = 12.sp) }
                        )
                    }
                }

                Text(
                    text = "GST: Not Applicable (No Extra GST)",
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
                onClick = {
                    val parsedAmount = amount.toDoubleOrNull()
                    if (customerName.isBlank() || mobileNumber.isBlank()) {
                        errorText = "Customer Name and Mobile are required."
                        return@Button
                    }
                    if (itemTitle.isBlank()) {
                        errorText = "Please enter an item or service description."
                        return@Button
                    }
                    if (parsedAmount == null || parsedAmount <= 0.0) {
                        errorText = "Please enter a valid Amount (₹)."
                        return@Button
                    }
                    val vDays = validityDays.toIntOrNull() ?: 0
                    val invoiceNo = com.oneclick.adminsync.pdf.InvoicePdfHelper.generateCandidateInvoiceNo()
                    val newBill = TransactionItem(
                        collection = "payments",
                        customerName = customerName.trim(),
                        mobileNumber = mobileNumber.trim(),
                        userId = userId.trim().ifEmpty { "OC-${(10000..99999).random()}" },
                        customerAddress = address.trim(),
                        planType = itemTitle.trim(),
                        description = customDescription.trim(),
                        validityDays = vDays,
                        speedOrValidity = if (vDays > 0) "$vDays Days Validity" else "One-Time Charge",
                        amount = parsedAmount,
                        paymentMethod = paymentMethod,
                        utrId = refId.trim(),
                        invoiceNo = invoiceNo,
                        timestamp = Timestamp.now(),
                        status = status,
                        operatorId = "oneclicknet",
                        billCategory = selectedPreset,
                        isCustomBill = true,
                        source = "AdminSync"
                    )
                    onCreateBill(newBill)
                },
                modifier = Modifier.testTag("submit_custom_bill_button")
            ) {
                Text("Generate Bill & PDF", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
