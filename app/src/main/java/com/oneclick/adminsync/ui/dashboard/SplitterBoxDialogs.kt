package com.oneclick.adminsync.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.SplitterBox
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry

private val SplitGreen = Color(0xFF059669)
private val SplitRed = Color(0xFFDC2626)
private val SplitAmber = Color(0xFFD97706)
private val SplitBlue = Color(0xFF0284C7)

@Composable
fun CreateEditSplitterBoxDialog(
    initialBox: SplitterBox?,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onSave: (SplitterBox) -> Unit
) {
    val isEdit = initialBox != null && initialBox.id.isNotBlank()
    var boxCode by remember(initialBox) { mutableStateOf(initialBox?.boxCode.orEmpty()) }
    var landmark by remember(initialBox) { mutableStateOf(initialBox?.landmark.orEmpty()) }
    var area by remember(initialBox) { mutableStateOf(initialBox?.area.orEmpty()) }
    var olt by remember(initialBox) { mutableStateOf(initialBox?.olt?.ifBlank { "OLT-1" } ?: "OLT-1") }
    var pon by remember(initialBox) { mutableStateOf(initialBox?.pon?.ifBlank { "PON-1" } ?: "PON-1") }
    var ratio by remember(initialBox) { mutableStateOf(initialBox?.displayRatio ?: "1:8") }
    var inputPower by remember(initialBox) { mutableStateOf(initialBox?.inputPower.orEmpty()) }
    var mapsUrl by remember(initialBox) { mutableStateOf(initialBox?.mapsUrl.orEmpty()) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("splitter_box_form_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Hub,
                    contentDescription = null,
                    tint = SplitBlue
                )
                Text(
                    text = if (isEdit) "Edit Splitter / FAT Box" else "Add Splitter / FAT Box",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                    value = boxCode,
                    onValueChange = { boxCode = it.uppercase(); localError = null },
                    label = { Text("Box Code *") },
                    placeholder = { Text("e.g. FAT-01") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("splitter_code_input")
                )

                Text(
                    text = "Splitter Ratio *",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SplitterBox.SUPPORTED_RATIOS.forEach { option ->
                        val selected = ratio == option
                        FilterChip(
                            selected = selected,
                            onClick = { if (!isSaving) ratio = option },
                            label = {
                                Text(
                                    text = "$option (${if (option == "1:16") "16 Ports" else "8 Ports"})",
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            },
                            leadingIcon = if (selected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("splitter_ratio_$option")
                        )
                    }
                }

                // OLT selector
                Text(
                    text = "Parent OLT",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SplitterBox.DEFAULT_OLTS.forEach { oltOpt ->
                        val selected = olt.equals(oltOpt, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { if (!isSaving) olt = oltOpt },
                            label = { Text(oltOpt, fontWeight = FontWeight.Bold, maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("splitter_olt_$oltOpt")
                        )
                    }
                }

                // PON quick chips + custom input
                Text(
                    text = "Parent PON Port",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(SplitterBox.DEFAULT_PONS, key = { it }) { ponOpt ->
                        val selected = pon.equals(ponOpt, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { if (!isSaving) pon = ponOpt },
                            label = { Text(ponOpt, maxLines = 1) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = pon,
                    onValueChange = { pon = it.uppercase() },
                    label = { Text("PON Label") },
                    placeholder = { Text("e.g. PON-1") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("splitter_pon_input")
                )

                OutlinedTextField(
                    value = landmark,
                    onValueChange = { landmark = it },
                    label = { Text("Landmark / Pole Info") },
                    placeholder = { Text("e.g. Near SBI ATM Pole #12") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("splitter_landmark_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = area,
                        onValueChange = { area = it },
                        label = { Text("Area") },
                        placeholder = { Text("e.g. Main Road") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("splitter_area_input")
                    )
                    OutlinedTextField(
                        value = inputPower,
                        onValueChange = { inputPower = it },
                        label = { Text("Input Power") },
                        placeholder = { Text("-14.5 dBm") },
                        singleLine = true,
                        enabled = !isSaving,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("splitter_input_power_input")
                    )
                }

                OutlinedTextField(
                    value = mapsUrl,
                    onValueChange = { mapsUrl = it; localError = null },
                    label = { Text("Pole Google Maps URL (optional)") },
                    placeholder = { Text("https://maps.google.com/...") },
                    singleLine = true,
                    enabled = !isSaving,
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("splitter_maps_url_input")
                )

                val displayError = localError ?: errorText
                if (!displayError.isNullOrBlank()) {
                    Text(
                        text = displayError,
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
                    val cleanCode = boxCode.trim().uppercase()
                    val cleanMaps = mapsUrl.trim()
                    when {
                        cleanCode.isBlank() -> localError = "Box Code is required (e.g. FAT-01)."
                        cleanMaps.isNotBlank() &&
                            !cleanMaps.startsWith("https://", ignoreCase = true) &&
                            !cleanMaps.startsWith("http://", ignoreCase = true) ->
                            localError = "Maps URL must start with https:// or http://"
                        else -> onSave(
                            SplitterBox(
                                id = initialBox?.id.orEmpty(),
                                boxCode = cleanCode,
                                landmark = landmark.trim(),
                                area = area.trim(),
                                olt = olt.trim().ifBlank { "OLT-1" },
                                pon = pon.trim().ifBlank { "PON-1" },
                                ratio = ratio,
                                inputPower = inputPower.trim(),
                                mapsUrl = cleanMaps
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = SplitBlue, contentColor = Color.White),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("splitter_save_button")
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
                    Text(if (isEdit) "Save Changes" else "Create Box", fontWeight = FontWeight.Bold)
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

@Composable
fun AssignSplitterPortDialog(
    customer: UnifiedCustomerEntry,
    splitterBoxes: List<SplitterBox>,
    allCustomers: List<UnifiedCustomerEntry>,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onSave: (selectedBox: SplitterBox?, selectedPort: Int) -> Unit
) {
    val initialBox = remember(customer, splitterBoxes) {
        splitterBoxes.firstOrNull { it.matchesCustomer(customer) }
    }
    var selectedBox by remember(initialBox) { mutableStateOf(initialBox) }
    var selectedPort by remember(initialBox, customer) { mutableIntStateOf(customer.splitterPort) }
    var dropdownExpanded by remember { mutableStateOf(false) }

    val occupiedByPort = remember(selectedBox, allCustomers, customer) {
        val box = selectedBox ?: return@remember emptyMap<Int, UnifiedCustomerEntry>()
        allCustomers
            .filter { box.matchesCustomer(it) && it.splitterPort > 0 && !(it.collection == customer.collection && it.id == customer.id) }
            .associateBy { it.splitterPort }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("assign_splitter_port_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Assign Splitter / Port",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${customer.name}${if (customer.userId.isNotBlank()) " • ${customer.userId}" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                    text = "Splitter / FAT Box",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { if (!isSaving) dropdownExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("assign_splitter_box_dropdown")
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedBox?.displayCode ?: "None (Unassigned)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val box = selectedBox
                            if (box != null) {
                                val used = allCustomers.count { box.matchesCustomer(it) }
                                Text(
                                    text = "${box.parentPortLabel} • $used/${box.totalPorts} Used",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Splitter Box")
                    }
                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("None (Unassign)", fontWeight = FontWeight.Medium) },
                            onClick = {
                                selectedBox = null
                                selectedPort = 0
                                dropdownExpanded = false
                            }
                        )
                        splitterBoxes.forEach { box ->
                            val used = allCustomers.count { box.matchesCustomer(it) }
                            val free = (box.totalPorts - used).coerceAtLeast(0)
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = "${box.displayCode} (${box.displayRatio})",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "${box.parentPortLabel} • $used/${box.totalPorts} Used • $free Free",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (free > 0) SplitGreen else SplitRed
                                        )
                                    }
                                },
                                onClick = {
                                    selectedBox = box
                                    if (selectedPort > box.totalPorts) selectedPort = 0
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                val box = selectedBox
                if (box != null) {
                    Text(
                        text = "Select Port (1–${box.totalPorts})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PortSelectorGrid(
                        totalPorts = box.totalPorts,
                        selectedPort = selectedPort,
                        occupiedByPort = occupiedByPort,
                        onSelectPort = { selectedPort = if (selectedPort == it) 0 else it }
                    )
                    val holder = occupiedByPort[selectedPort]
                    if (holder != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SplitAmber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, SplitAmber.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Port $selectedPort is currently mapped to ${holder.name}. Saving will also label this customer on P$selectedPort.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SplitAmber,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                } else if (splitterBoxes.isEmpty()) {
                    Text(
                        text = "No Splitter / FAT boxes created yet. Add one from the Splitter / FAT Boxes screen first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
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
                onClick = { onSave(selectedBox, selectedPort) },
                colors = ButtonDefaults.buttonColors(containerColor = SplitGreen, contentColor = Color.White),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("assign_splitter_save_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Saving...")
                } else {
                    Text(if (selectedBox == null) "Save Unassigned" else "Save Mapping", fontWeight = FontWeight.Bold)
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

@Composable
fun AssignCustomerToBoxDialog(
    box: SplitterBox,
    allCustomers: List<UnifiedCustomerEntry>,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onAssign: (customer: UnifiedCustomerEntry, port: Int) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var selectedCustomer by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }

    val occupiedByPort = remember(box, allCustomers, selectedCustomer) {
        allCustomers
            .filter {
                box.matchesCustomer(it) &&
                    it.splitterPort > 0 &&
                    !(it.collection == selectedCustomer?.collection && it.id == selectedCustomer?.id)
            }
            .associateBy { it.splitterPort }
    }
    val nextFreePort = remember(box, occupiedByPort) {
        (1..box.totalPorts).firstOrNull { it !in occupiedByPort } ?: 1
    }
    var selectedPort by remember(nextFreePort) { mutableIntStateOf(nextFreePort) }

    val filteredCustomers = remember(allCustomers, search) {
        val q = search.trim().lowercase()
        allCustomers
            .filter { it.collection == "customers" || it.collection == "bookings" }
            .filter { c ->
                q.isBlank() ||
                    c.name.lowercase().contains(q) ||
                    c.userId.lowercase().contains(q) ||
                    c.mobile.contains(q) ||
                    c.area.lowercase().contains(q)
            }
            .sortedBy { it.name.lowercase() }
            .take(40)
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        modifier = Modifier.testTag("assign_customer_to_box_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Assign Customer to ${box.displayCode}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${box.parentPortLabel} • ${box.displayRatio}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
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
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search name, User ID, mobile...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assign_customer_search_input")
                )

                Text(
                    text = "Select Port (1–${box.totalPorts})",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PortSelectorGrid(
                    totalPorts = box.totalPorts,
                    selectedPort = selectedPort,
                    occupiedByPort = occupiedByPort,
                    onSelectPort = { selectedPort = it }
                )

                Text(
                    text = "Pick Customer",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (filteredCustomers.isEmpty()) {
                    Text(
                        text = "No matching customers found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        filteredCustomers.forEach { cust ->
                            val isSelected = selectedCustomer?.id == cust.id && selectedCustomer?.collection == cust.collection
                            Surface(
                                onClick = { if (!isSaving) selectedCustomer = cust },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) SplitBlue.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) SplitBlue else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.PersonOutline,
                                        contentDescription = null,
                                        tint = if (isSelected) SplitBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cust.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                cust.userId.takeIf { it.isNotBlank() },
                                                cust.mobile.takeIf { it.isNotBlank() },
                                                cust.splitterBadgeLabel.takeIf { it.isNotBlank() }?.let { "Now: $it" }
                                            ).joinToString(" • "),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && selectedCustomer != null,
                onClick = {
                    val cust = selectedCustomer ?: return@Button
                    onAssign(cust, selectedPort)
                },
                colors = ButtonDefaults.buttonColors(containerColor = SplitGreen, contentColor = Color.White),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("assign_customer_to_box_confirm")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Assigning...")
                } else {
                    Text("Assign to P$selectedPort", fontWeight = FontWeight.Bold)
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

@Composable
private fun PortSelectorGrid(
    totalPorts: Int,
    selectedPort: Int,
    occupiedByPort: Map<Int, UnifiedCustomerEntry>,
    onSelectPort: (Int) -> Unit
) {
    val rows = (1..totalPorts).chunked(4)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { rowPorts ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowPorts.forEach { port ->
                    val isSelected = selectedPort == port
                    val isOccupied = port in occupiedByPort
                    val bg = when {
                        isSelected -> SplitBlue
                        isOccupied -> SplitAmber.copy(alpha = 0.14f)
                        else -> SplitGreen.copy(alpha = 0.10f)
                    }
                    val fg = when {
                        isSelected -> Color.White
                        isOccupied -> SplitAmber
                        else -> SplitGreen
                    }
                    val borderColor = when {
                        isSelected -> SplitBlue
                        isOccupied -> SplitAmber.copy(alpha = 0.5f)
                        else -> SplitGreen.copy(alpha = 0.45f)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bg,
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectPort(port) }
                            .testTag("splitter_port_btn_$port")
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "P$port",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = fg,
                                maxLines = 1
                            )
                            Text(
                                text = when {
                                    isSelected -> "Picked"
                                    isOccupied -> "Used"
                                    else -> "Free"
                                },
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fg.copy(alpha = if (isSelected) 0.9f else 0.85f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
