package com.oneclick.adminsync.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.OltOnuResponse
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import java.util.Locale

private val OltOnlineGreen = Color(0xFF059669)
private val OltOfflineRed = Color(0xFFDC2626)
private val OltLowSignalAmber = Color(0xFFD97706)
private val OltAccentCyan = Color(0xFF0284C7)

private val STANDARD_OLT_PON_FILTERS = listOf(
    "All",
    "OLT-1",
    "OLT-2",
    "PON-1",
    "PON-2",
    "PON-3",
    "PON-4"
)

fun LazyListScope.liveOltMonitorItems(
    response: OltOnuResponse?,
    isLoading: Boolean,
    errorMessage: String?,
    searchQuery: String,
    selectedFilter: String,
    selectedOltPort: String,
    registeredCustomers: List<UnifiedCustomerEntry>,
    onSearchQueryChange: (String) -> Unit,
    onSelectFilter: (String) -> Unit,
    onSelectOltPort: (String) -> Unit,
    onRefresh: () -> Unit,
    onLinkCustomerClick: (OltOnuItem) -> Unit
) {
    val allOnus = response?.data.orEmpty()
    val linkedCustomerByMac = registeredCustomers
        .filter { it.onuMac.isNotBlank() }
        .associateBy { it.onuMac.trim().uppercase(Locale.ROOT) }

    val extraPorts = allOnus
        .flatMap { listOf(it.olt.trim(), it.ponPort.trim()) }
        .filter { port ->
            port.isNotBlank() && STANDARD_OLT_PON_FILTERS.none { it.equals(port, ignoreCase = true) }
        }
        .distinct()
        .sorted()
    val portChips = STANDARD_OLT_PON_FILTERS + extraPorts

    val filteredOnus = allOnus.filter { onu ->
        val matchesChip = when (selectedFilter) {
            "Online" -> onu.isOnline
            "Offline" -> onu.isOffline
            "Low Signal" -> onu.isLowSignal
            else -> true
        }
        val matchesPort = onu.matchesPortQuery(selectedOltPort)
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val linkedCust = linkedCustomerByMac[onu.mac.trim().uppercase(Locale.ROOT)]
        val matchesQuery = if (q.isBlank()) {
            true
        } else {
            onu.description.lowercase(Locale.ROOT).contains(q) ||
                onu.mac.lowercase(Locale.ROOT).contains(q) ||
                onu.matchesPortQuery(q) ||
                onu.status.lowercase(Locale.ROOT).contains(q) ||
                (linkedCust?.name?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                (linkedCust?.userId?.lowercase(Locale.ROOT)?.contains(q) == true)
        }
        matchesChip && matchesPort && matchesQuery
    }

    // 1. Live Firestore Sync Header (Zero OLT/VPS IP exposure)
    item(key = "olt_live_header") {
        val lastUpdatedText = response?.lastUpdated.orEmpty()
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = OltAccentCyan.copy(alpha = 0.09f),
            border = BorderStroke(1.dp, OltAccentCyan.copy(alpha = 0.3f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("olt_live_header_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Router,
                            contentDescription = "Live OLT & Signal Monitor",
                            tint = OltAccentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Live OLT & Signal Monitor",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = if (lastUpdatedText.isNotBlank()) {
                            "Firestore olt_onus • Updated $lastUpdatedText"
                        } else {
                            "Live Firestore olt_onus • Zero IP Exposure"
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_refresh_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh OLT Data",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isLoading) "Syncing" else "Refresh",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // 2. Top Summary Cards (2x2 Grid: Total ONUs, Online Green, Offline Red, Low Signal Alerts)
    item(key = "olt_summary_cards") {
        val totalCount = response?.resolvedTotal ?: 0
        val onlineCount = response?.onlineCount ?: 0
        val offlineCount = response?.offlineCount ?: 0
        val lowSignalCount = response?.lowSignalCount ?: 0

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OltSummaryMetricCard(
                    title = "Total ONUs",
                    count = totalCount,
                    subtitle = "Firestore olt_onus",
                    accentColor = OltAccentCyan,
                    isSelected = selectedFilter == "All",
                    onClick = { onSelectFilter("All") },
                    testTag = "olt_summary_total",
                    modifier = Modifier.weight(1f)
                )
                OltSummaryMetricCard(
                    title = "Online",
                    count = onlineCount,
                    subtitle = "Active Optical Link",
                    accentColor = OltOnlineGreen,
                    isSelected = selectedFilter == "Online",
                    onClick = {
                        onSelectFilter(if (selectedFilter == "Online") "All" else "Online")
                    },
                    testTag = "olt_summary_online",
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OltSummaryMetricCard(
                    title = "Offline",
                    count = offlineCount,
                    subtitle = "LOS / Down / Off",
                    accentColor = OltOfflineRed,
                    isSelected = selectedFilter == "Offline",
                    onClick = {
                        onSelectFilter(if (selectedFilter == "Offline") "All" else "Offline")
                    },
                    testTag = "olt_summary_offline",
                    modifier = Modifier.weight(1f)
                )
                OltSummaryMetricCard(
                    title = "Low Signal",
                    count = lowSignalCount,
                    subtitle = "Rx worse than -25.0 dBm",
                    accentColor = OltLowSignalAmber,
                    isSelected = selectedFilter == "Low Signal",
                    onClick = {
                        onSelectFilter(if (selectedFilter == "Low Signal") "All" else "Low Signal")
                    },
                    testTag = "olt_summary_low_signal",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 3. Search Bar & Filter Chips (Status + OLT-1/OLT-2/PON-1..PON-4)
    item(key = "olt_search_and_filters") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        "Search Description, MAC, OLT-1/2, PON-1..4...",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("olt_search_input"),
                shape = RoundedCornerShape(14.dp),
                singleLine = true
            )

            // Status Filter Chips: All, Online, Offline, Low Signal
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val filterOptions = listOf(
                    Triple("All", "All (${allOnus.size})", "olt_filter_all"),
                    Triple("Online", "Online (${response?.onlineCount ?: 0})", "olt_filter_online"),
                    Triple("Offline", "Offline (${response?.offlineCount ?: 0})", "olt_filter_offline"),
                    Triple("Low Signal", "Low Signal (${response?.lowSignalCount ?: 0})", "olt_filter_low_signal")
                )
                filterOptions.forEach { (key, label, tag) ->
                    val selected = selectedFilter == key
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectFilter(key) },
                        label = {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        leadingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = when (key) {
                                "Online" -> OltOnlineGreen.copy(alpha = 0.16f)
                                "Offline" -> OltOfflineRed.copy(alpha = 0.16f)
                                "Low Signal" -> OltLowSignalAmber.copy(alpha = 0.18f)
                                else -> MaterialTheme.colorScheme.primaryContainer
                            },
                            selectedLabelColor = when (key) {
                                "Online" -> OltOnlineGreen
                                "Offline" -> OltOfflineRed
                                "Low Signal" -> OltLowSignalAmber
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag(tag)
                    )
                }
            }

            // OLT / PON Port Filter Pills (All, OLT-1, OLT-2, PON-1 .. PON-4)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "OLT/PON:",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                portChips.forEach { port ->
                    val active = selectedOltPort.equals(port, ignoreCase = true)
                    FilterChip(
                        selected = active,
                        onClick = { onSelectOltPort(port) },
                        label = {
                            Text(
                                text = if (port == "All") "All Ports" else port,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_port_chip_${port.lowercase(Locale.ROOT)}")
                    )
                }
            }
        }
    }

    // 4. Error / Loading / Empty / ONU List states
    if (errorMessage != null) {
        item(key = "olt_error_card") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("olt_error_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudOff,
                            contentDescription = "Firestore Sync Error",
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Unable to sync olt_onus from Firestore",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Text(
                        text = errorMessage,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Button(
                        onClick = onRefresh,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_retry_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry Firestore Sync", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (isLoading && allOnus.isEmpty()) {
        item(key = "olt_loading_state") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Syncing live ONU telemetry from Firestore olt_onus...",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else if (!isLoading && errorMessage == null && filteredOnus.isEmpty()) {
        item(key = "olt_empty_state") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = if (allOnus.isEmpty()) "No ONUs in Firestore olt_onus yet" else "No matching ONUs",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Try clearing search/filters or wait for live Firestore olt_onus sync updates.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        item(key = "olt_results_count_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Showing ${filteredOnus.size} of ${allOnus.size} ONUs",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selectedFilter != "All" || selectedOltPort != "All" || searchQuery.isNotBlank()) {
                    TextButton(
                        onClick = {
                            onSearchQueryChange("")
                            onSelectFilter("All")
                            onSelectOltPort("All")
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(
                            text = "Show All ONUs",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        items(
            items = filteredOnus,
            key = { it.uniqueKey }
        ) { onu ->
            val linkedCustomer = linkedCustomerByMac[onu.mac.trim().uppercase(Locale.ROOT)]
            OltOnuCard(
                onu = onu,
                linkedCustomer = linkedCustomer,
                onLinkCustomerClick = { onLinkCustomerClick(onu) }
            )
        }
    }
}

@Composable
private fun OltSummaryMetricCard(
    title: String,
    count: Int,
    subtitle: String,
    accentColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) accentColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) accentColor else accentColor.copy(alpha = 0.30f)
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 76.dp)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(accentColor)
                )
            }
            Text(
                text = count.toString(),
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OltOnuCard(
    onu: OltOnuItem,
    linkedCustomer: UnifiedCustomerEntry?,
    onLinkCustomerClick: () -> Unit
) {
    val statusColor = if (onu.isOnline) OltOnlineGreen else OltOfflineRed
    val borderColor = when {
        onu.isOffline -> OltOfflineRed.copy(alpha = 0.45f)
        onu.isLowSignal -> OltLowSignalAmber.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_onu_card_${onu.uniqueKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Row: OLT / PON / ONU ID + Status Pill + Rx Power Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val portSummary = listOf(onu.portLabel, onu.onuId.takeIf { it.isNotBlank() }?.let { "ONU $it" })
                        .filterNotNull()
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                        .ifBlank { "ONU" }
                    Surface(
                        color = OltAccentCyan.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = portSummary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = OltAccentCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = statusColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(statusColor)
                            )
                            Text(
                                text = onu.status.ifBlank { if (onu.isOnline) "Online" else "Offline" },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                        }
                    }
                }

                // Rx Power Pill
                val rxColor = when {
                    onu.isLowSignal -> OltOfflineRed
                    onu.rxPowerDbm != null -> OltOnlineGreen
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    color = rxColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp),
                    border = if (onu.isLowSignal) BorderStroke(1.dp, OltOfflineRed.copy(alpha = 0.45f)) else null
                ) {
                    Text(
                        text = if (onu.isLowSignal) "⚠ ${onu.displayRxPower}" else "Rx: ${onu.displayRxPower}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = rxColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Description & MAC details
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = if (onu.isUnassignedDescription) OltLowSignalAmber else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = onu.description.ifBlank { "N/A" },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (onu.isUnassignedDescription) OltLowSignalAmber else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "MAC: ${onu.mac.ifBlank { "Unknown" }}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Linked Firestore Customer Chip (when MAC is already linked in Firestore `customers`)
            if (linkedCustomer != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = OltOnlineGreen.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, OltOnlineGreen.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = "Linked Customer",
                            tint = OltOnlineGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Linked: ${linkedCustomer.name} (${linkedCustomer.userId.ifBlank { linkedCustomer.mobile }})",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = OltOnlineGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Link to Customer Action Button (always >= 48.dp touch target)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                val emphasize = onu.isUnassignedDescription && linkedCustomer == null
                if (emphasize) {
                    Button(
                        onClick = onLinkCustomerClick,
                        enabled = onu.mac.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_link_customer_${onu.uniqueKey}")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Link to Customer", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = onLinkCustomerClick,
                        enabled = onu.mac.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_link_customer_${onu.uniqueKey}")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Link to Customer",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LinkCustomerMacDialog(
    onu: OltOnuItem,
    registeredCustomers: List<UnifiedCustomerEntry>,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onConfirmLink: (UnifiedCustomerEntry) -> Unit
) {
    var customerQuery by remember { mutableStateOf("") }
    var selectedCustomer by remember {
        mutableStateOf(
            registeredCustomers.firstOrNull {
                it.onuMac.equals(onu.mac, ignoreCase = true)
            }
        )
    }

    val filteredCustomers = remember(registeredCustomers, customerQuery) {
        val q = customerQuery.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) {
            registeredCustomers
        } else {
            registeredCustomers.filter { c ->
                c.name.lowercase(Locale.ROOT).contains(q) ||
                    c.userId.lowercase(Locale.ROOT).contains(q) ||
                    c.mobile.lowercase(Locale.ROOT).contains(q) ||
                    c.area.lowercase(Locale.ROOT).contains(q) ||
                    c.onuMac.lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .heightIn(max = 640.dp)
                .testTag("link_customer_mac_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Link ONU MAC to Customer",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = listOf(onu.portLabel.ifBlank { "OLT" }, "ONU ${onu.onuId}", onu.mac)
                                .filter { it.isNotBlank() }
                                .joinToString(" • "),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { if (!isSaving) onDismiss() },
                        modifier = Modifier.testTag("link_mac_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = errorText,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = customerQuery,
                    onValueChange = { customerQuery = it },
                    placeholder = {
                        Text("Search Firestore customer by Name, User ID, Mobile...")
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (customerQuery.isNotEmpty()) {
                            IconButton(onClick = { customerQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("link_mac_customer_search")
                )

                Text(
                    text = "Firestore Subscribers (${filteredCustomers.size})",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (filteredCustomers.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No Firestore customers found matching \"$customerQuery\".",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 290.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredCustomers, key = { it.id }) { customer ->
                            val isSelected = selectedCustomer?.id == customer.id
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedCustomer = customer }
                                    .testTag("link_mac_customer_option_${customer.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = customer.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                customer.userId.takeIf { it.isNotBlank() }?.let { "ID: $it" },
                                                customer.mobile.takeIf { it.isNotBlank() }
                                            ).joinToString(" • ").ifBlank { customer.id },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (customer.onuMac.isNotBlank()) {
                                            Text(
                                                text = "Current MAC: ${customer.onuMac}",
                                                fontSize = 10.5.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = OltAccentCyan,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { selectedCustomer = customer }
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("link_mac_cancel_button")
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { selectedCustomer?.let(onConfirmLink) },
                        enabled = !isSaving && selectedCustomer != null && onu.mac.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("link_mac_save_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Saving...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save onuMac", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
