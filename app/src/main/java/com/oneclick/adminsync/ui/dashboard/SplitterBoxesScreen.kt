package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.SplitterBox
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import java.util.Locale

private val FatGreen = Color(0xFF059669)
private val FatRed = Color(0xFFDC2626)
private val FatAmber = Color(0xFFD97706)
private val FatBlue = Color(0xFF0284C7)
private val FatTeal = Color(0xFF0D9488)

/**
 * Dedicated mobile-first "Splitter / FAT Boxes" screen backed by Firestore
 * (`splitter_boxes`, `customers`, and `olt_onus_v2` — zero OLT/VPS IP exposure).
 */
fun LazyListScope.splitterBoxesItems(
    boxes: List<SplitterBox>,
    allCustomers: List<UnifiedCustomerEntry>,
    allOnus: List<OltOnuItem>,
    searchQuery: String,
    selectedFilter: String,
    isLoading: Boolean,
    expandedBoxIds: Set<String>,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onToggleExpand: (String) -> Unit,
    onAddBox: () -> Unit,
    onEditBox: (SplitterBox) -> Unit,
    onDeleteBox: (SplitterBox, List<UnifiedCustomerEntry>) -> Unit,
    onAssignCustomerToBox: (SplitterBox) -> Unit,
    onEditCustomerPort: (UnifiedCustomerEntry) -> Unit,
    onOpenCustomerProfile: (UnifiedCustomerEntry) -> Unit,
    onOpenFiberMap: () -> Unit = {}
) {
    // Pre-compute linked customers per box once for consistent stats & cards
    val linkedByBoxId: Map<String, List<UnifiedCustomerEntry>> = boxes.associate { box ->
        val linked = allCustomers
            .filter { box.matchesCustomer(it) }
            .sortedWith(
                compareBy<UnifiedCustomerEntry>(
                    { if (it.splitterPort > 0) it.splitterPort else Int.MAX_VALUE },
                    { it.name.lowercase(Locale.ROOT) }
                )
            )
        box.id to linked
    }

    val totalPorts = boxes.sumOf { it.totalPorts }
    val totalUsed = boxes.sumOf { (linkedByBoxId[it.id]?.size ?: 0).coerceAtMost(it.totalPorts) }
    val totalFree = (totalPorts - totalUsed).coerceAtLeast(0)
    val totalOffline = boxes.sumOf { box ->
        linkedByBoxId[box.id].orEmpty().count { cust ->
            SplitterBox.matchLiveOnu(cust, allOnus)?.isOffline == true
        }
    }

    val filteredBoxes = boxes.filter { box ->
        if (!box.matchesSearch(searchQuery)) return@filter false
        val used = linkedByBoxId[box.id]?.size ?: 0
        val free = (box.totalPorts - used).coerceAtLeast(0)
        when (selectedFilter) {
            "Free Ports" -> free > 0
            "Full" -> free == 0
            "OLT-1" -> box.olt.equals("OLT-1", ignoreCase = true)
            "OLT-2" -> box.olt.equals("OLT-2", ignoreCase = true)
            "1:8" -> box.displayRatio == "1:8"
            "1:16" -> box.displayRatio == "1:16"
            else -> true
        }
    }

    // 1. Header Telemetry Strip + Primary "+ Add Splitter Box" Button
    item(key = "splitter_header") {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, FatTeal.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("splitter_header_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(FatTeal.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Hub,
                            contentDescription = "Splitter Boxes",
                            tint = FatTeal,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Splitter / FAT Boxes",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "splitter_boxes • Live olt_onus_v2 port status",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SplitterStatPill("Boxes", "${boxes.size}", FatBlue, Modifier.weight(1f))
                    SplitterStatPill("Used", "$totalUsed", FatTeal, Modifier.weight(1f))
                    SplitterStatPill("Free", "$totalFree", FatGreen, Modifier.weight(1f))
                    SplitterStatPill(
                        "Offline",
                        "$totalOffline",
                        if (totalOffline > 0) FatRed else FatGreen,
                        Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = onAddBox,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FatTeal, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("splitter_add_box_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Splitter / FAT Box", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = onOpenFiberMap,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, FatBlue.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = FatBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("splitter_open_osm_map_button")
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Offline DP Box & ONU Map", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }

    // 2. Search Bar + Filter Chips
    item(key = "splitter_search") {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search box code, landmark, area, OLT/PON...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("splitter_search_input")
        )
    }

    item(key = "splitter_filters") {
        val filters = listOf("All", "Free Ports", "Full", "OLT-1", "OLT-2", "1:8", "1:16")
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filters, key = { it }) { filter ->
                val selected = selectedFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterChange(filter) },
                    label = {
                        Text(
                            text = filter,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("splitter_filter_${filter.lowercase(Locale.ROOT).replace(" ", "_").replace(":", "")}")
                )
            }
        }
    }

    // 3. Empty State or Splitter Box Cards
    if (filteredBoxes.isEmpty()) {
        item(key = "splitter_empty") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("splitter_empty_state")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Hub,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = if (boxes.isEmpty()) "No Splitter / FAT Boxes Yet" else "No Matching Boxes",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (boxes.isEmpty()) {
                            "Add field 1:8 or 1:16 FAT boxes to track used/free ports, pole locations, and live subscriber Rx power."
                        } else {
                            "Try clearing your search or switching filter chips."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (boxes.isEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onAddBox,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = FatTeal, contentColor = Color.White),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create First FAT Box", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    } else {
        items(filteredBoxes, key = { "splitter_box_${it.id}" }) { box ->
            val linked = linkedByBoxId[box.id].orEmpty()
            val isExpanded = box.id in expandedBoxIds
            SplitterBoxCard(
                box = box,
                linkedCustomers = linked,
                allOnus = allOnus,
                isExpanded = isExpanded,
                onToggleExpand = { onToggleExpand(box.id) },
                onEditBox = { onEditBox(box) },
                onDeleteBox = { onDeleteBox(box, linked) },
                onAssignCustomer = { onAssignCustomerToBox(box) },
                onEditCustomerPort = onEditCustomerPort,
                onOpenCustomerProfile = onOpenCustomerProfile
            )
        }
    }
}

@Composable
private fun SplitterStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SplitterBoxCard(
    box: SplitterBox,
    linkedCustomers: List<UnifiedCustomerEntry>,
    allOnus: List<OltOnuItem>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onEditBox: () -> Unit,
    onDeleteBox: () -> Unit,
    onAssignCustomer: () -> Unit,
    onEditCustomerPort: (UnifiedCustomerEntry) -> Unit,
    onOpenCustomerProfile: (UnifiedCustomerEntry) -> Unit
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }

    val usedCount = linkedCustomers.size
    val totalPorts = box.totalPorts
    val freeCount = (totalPorts - usedCount).coerceAtLeast(0)
    val utilization = if (totalPorts > 0) (usedCount.toFloat() / totalPorts.toFloat()).coerceIn(0f, 1f) else 0f
    val statusColor = when {
        freeCount == 0 -> FatRed
        utilization >= 0.75f -> FatAmber
        else -> FatGreen
    }

    val matchedOnus = remember(linkedCustomers, allOnus) {
        linkedCustomers.associate { cust ->
            "${cust.collection}_${cust.id}" to SplitterBox.matchLiveOnu(cust, allOnus)
        }
    }
    val onlineCount = matchedOnus.values.count { it?.isOnline == true }
    val offlineCount = matchedOnus.values.count { it != null && it.isOffline }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(
            1.dp,
            if (isExpanded) FatTeal.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("splitter_card_${box.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row: Box Code + OLT/PON | Ratio badge + Single ⋮ Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Hub,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = box.displayCode,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = box.parentPortLabel,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = FatBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = FatTeal.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = box.displayRatio,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = FatTeal,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("splitter_menu_btn_${box.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Splitter Box Actions"
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Assign Customer") },
                            leadingIcon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAssignCustomer()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Box") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEditBox()
                            }
                        )
                        if (box.hasMapsUrl) {
                            DropdownMenuItem(
                                text = { Text("Open Pole in Maps") },
                                leadingIcon = { Icon(Icons.Default.Map, contentDescription = null, tint = FatBlue) },
                                onClick = {
                                    menuExpanded = false
                                    openPoleMapsUrl(context, box.safeMapsUrl)
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Delete Box", color = FatRed, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = FatRed) },
                            onClick = {
                                menuExpanded = false
                                onDeleteBox()
                            }
                        )
                    }
                }
            }

            // Used vs Free Ports Summary + Progress Bar
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$usedCount/$totalPorts Used • $freeCount Free",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (box.hasInputPower) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "In ${box.displayInputPower}",
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = { utilization },
                    color = statusColor,
                    trackColor = statusColor.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            // Landmark & Area
            if (box.locationSummary.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = box.locationSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 1-Tap "Open Pole Location in Maps" button if mapsUrl is saved
            if (box.hasMapsUrl) {
                OutlinedButton(
                    onClick = { openPoleMapsUrl(context, box.safeMapsUrl) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, FatBlue.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = FatBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("splitter_open_maps_${box.id}")
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Open Pole Location in Maps", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            // Tap-to-view linked customers toggle bar
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggleExpand)
                    .testTag("splitter_toggle_customers_${box.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Linked Customers (${linkedCustomers.size})",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (onlineCount > 0) {
                        StatusTinyPill("$onlineCount On", FatGreen)
                    }
                    if (offlineCount > 0) {
                        StatusTinyPill("$offlineCount Off", FatRed)
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse customers" else "Expand customers",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Expanded Linked Customers List with live Online/Offline & rxPower from olt_onus_v2
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (linkedCustomers.isEmpty()) {
                        Text(
                            text = "No customers assigned to this box yet. Tap Assign Customer below to map a port.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    } else {
                        linkedCustomers.forEach { cust ->
                            val liveOnu = matchedOnus["${cust.collection}_${cust.id}"]
                            LinkedCustomerPortRow(
                                customer = cust,
                                liveOnu = liveOnu,
                                onOpenProfile = { onOpenCustomerProfile(cust) },
                                onEditPort = { onEditCustomerPort(cust) }
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onAssignCustomer,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, FatTeal.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = FatTeal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("splitter_assign_customer_${box.id}")
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (freeCount > 0) "Assign Customer ($freeCount Free)" else "Manage Port Mapping",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkedCustomerPortRow(
    customer: UnifiedCustomerEntry,
    liveOnu: OltOnuItem?,
    onOpenProfile: () -> Unit,
    onEditPort: () -> Unit
) {
    val isOnline = liveOnu?.isOnline == true
    val hasOnu = liveOnu != null
    val statusColor = when {
        !hasOnu -> MaterialTheme.colorScheme.onSurfaceVariant
        isOnline -> FatGreen
        else -> FatRed
    }
    val statusText = when {
        !hasOnu -> "Unlinked"
        isOnline -> "Online"
        else -> "Offline"
    }
    val rxDisplay = when {
        liveOnu != null && liveOnu.isRxAvailable -> "Rx ${liveOnu.displayRxPower}"
        customer.rxPower.isNotBlank() -> "Rx ${customer.formattedRxPower}"
        else -> "Rx N/A"
    }
    val rxColor = when {
        liveOnu?.isLowSignal == true -> FatRed
        liveOnu?.isRxAvailable == true -> FatGreen
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenProfile)
            .testTag("splitter_linked_cust_${customer.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = FatTeal.copy(alpha = 0.14f)
            ) {
                Text(
                    text = if (customer.splitterPort > 0) "P${customer.splitterPort}" else "P-",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = FatTeal,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = customer.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = statusText,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = statusColor,
                        maxLines = 1
                    )
                    Text(
                        text = "•",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = rxDisplay,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = rxColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onEditPort,
                modifier = Modifier.testTag("splitter_edit_port_btn_${customer.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Change Splitter Port",
                    tint = FatBlue,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusTinyPill(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

private fun openPoleMapsUrl(context: Context, url: String) {
    if (url.isBlank()) {
        Toast.makeText(context, "Pole Maps location is not saved.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open Google Maps link.", Toast.LENGTH_SHORT).show()
    }
}
