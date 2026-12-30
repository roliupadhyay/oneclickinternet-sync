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
import com.oneclick.adminsync.data.model.OltDeviceStatus
import com.oneclick.adminsync.data.model.OltLoopAlert
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.OltOnuResponse
import com.oneclick.adminsync.data.model.OltPortStatusItem
import com.oneclick.adminsync.data.model.OltStatusSnapshot
import com.oneclick.adminsync.data.model.OltUnauthOnuItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import java.util.Locale

data class PonToggleTarget(
    val olt: String,
    val ponPort: String,
    val enable: Boolean
)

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
    statusSnapshot: OltStatusSnapshot?,
    isLoading: Boolean,
    isRefreshingOltCommand: Boolean,
    isAutoLinking: Boolean,
    busyCommandKeys: Set<String>,
    errorMessage: String?,
    searchQuery: String,
    selectedFilter: String,
    selectedOltPort: String,
    registeredCustomers: List<UnifiedCustomerEntry>,
    onSearchQueryChange: (String) -> Unit,
    onSelectFilter: (String) -> Unit,
    onSelectOltPort: (String) -> Unit,
    onRefresh: () -> Unit,
    onRefreshOltNow: () -> Unit,
    onAutoLinkCustomers: () -> Unit,
    onApproveUnauthOnu: (OltUnauthOnuItem) -> Unit,
    onTogglePonClick: (PonToggleTarget) -> Unit,
    onBlacklistLoopAlert: (OltLoopAlert) -> Unit,
    onWhitelistMacClick: (OltOnuItem) -> Unit,
    onBlacklistMacClick: (OltOnuItem) -> Unit,
    onRebootOnuClick: (OltOnuItem) -> Unit,
    onEditDescriptionClick: (OltOnuItem) -> Unit,
    onUnbindOnuClick: (OltOnuItem) -> Unit,
    onLinkCustomerClick: (OltOnuItem) -> Unit
) {
    val allOnus = response?.data.orEmpty()
    val unauthOnus = statusSnapshot?.allUnauthOnus.orEmpty()
    val loopAlerts = statusSnapshot?.mergedLoopAlerts(allOnus)
        ?: allOnus.filter { it.loopDetected }.map { onu ->
            OltLoopAlert(
                mac = onu.normalizedMac,
                olt = onu.olt,
                ponPort = onu.ponPort,
                onuId = onu.onuId,
                reason = onu.loopReason.ifBlank { "Loop detected on ONU" }
            )
        }
    val linkedCustomerByMac = registeredCustomers
        .filter { it.onuMac.isNotBlank() }
        .associateBy { OltOnuItem.normalizeMacAddress(it.onuMac) }

    val extraPorts = allOnus
        .flatMap { listOf(it.olt.trim(), it.ponPort.trim()) }
        .filter { port ->
            port.isNotBlank() && STANDARD_OLT_PON_FILTERS.none { it.equals(port, ignoreCase = true) }
        }
        .distinct()
        .sorted()
    val ponAndOtherChips = listOf("PON-1", "PON-2", "PON-3", "PON-4") +
        extraPorts.filter { ep ->
            listOf("PON-1", "PON-2", "PON-3", "PON-4").none { it.equals(ep, ignoreCase = true) }
        }

    val filteredOnus = allOnus.filter { onu ->
        val matchesChip = when (selectedFilter) {
            "Online" -> onu.isOnline
            "Offline" -> onu.isOffline
            "Low Signal" -> onu.isLowSignal
            else -> true
        }
        val matchesPort = onu.matchesPortQuery(selectedOltPort)
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val linkedCust = linkedCustomerByMac[onu.normalizedMac]
        val matchesQuery = if (q.isBlank()) {
            true
        } else {
            onu.displayDescription.lowercase(Locale.ROOT).contains(q) ||
                onu.matchesMacQuery(q) ||
                onu.matchesPortQuery(q) ||
                onu.onuId.lowercase(Locale.ROOT).contains(q) ||
                onu.ponPort.lowercase(Locale.ROOT).contains(q) ||
                onu.olt.lowercase(Locale.ROOT).contains(q) ||
                onu.status.lowercase(Locale.ROOT).contains(q) ||
                (linkedCust?.name?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                (linkedCust?.userId?.lowercase(Locale.ROOT)?.contains(q) == true)
        }
        matchesChip && matchesPort && matchesQuery
    }

    // 1. Control Center Header (Zero OLT/VPS IP exposure) + "⚡ Refresh OLT Now"
    item(key = "olt_live_header") {
        val lastUpdatedText = statusSnapshot?.lastUpdated?.takeIf { it.isNotBlank() }
            ?: response?.lastUpdated.orEmpty()
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = OltAccentCyan.copy(alpha = 0.09f),
            border = BorderStroke(1.dp, OltAccentCyan.copy(alpha = 0.3f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("olt_live_header_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Router,
                                contentDescription = "OLT Port, Loop & MAC Control Center",
                                tint = OltAccentCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "OLT Port, Loop & MAC Control Center",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (lastUpdatedText.isNotBlank()) {
                                "olt_onus_v2 • olt_status_v2 • Updated $lastUpdatedText"
                            } else {
                                "Live Firestore Control • Zero IP Exposure"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isLoading,
                        modifier = Modifier.testTag("olt_refresh_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Reload Firestore Data",
                                tint = OltAccentCyan
                            )
                        }
                    }
                }
                Button(
                    onClick = onRefreshOltNow,
                    enabled = !isRefreshingOltCommand,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OltAccentCyan,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_refresh_now_button")
                ) {
                    if (isRefreshingOltCommand) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Sending refresh_olt command...",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "⚡ Refresh OLT Now",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                OutlinedButton(
                    onClick = onAutoLinkCustomers,
                    enabled = !isAutoLinking,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, OltOnlineGreen.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = OltOnlineGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_auto_link_button")
                ) {
                    if (isAutoLinking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = OltOnlineGreen
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Queuing auto_link_customers...",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "🔗 Auto-Link Descriptions",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }

    // 1b. Red Loop Detection Banner (shown whenever any looping MAC is detected)
    if (loopAlerts.isNotEmpty()) {
        item(key = "olt_loop_detection_banner") {
            OltLoopDetectionBanner(
                alerts = loopAlerts,
                busyCommandKeys = busyCommandKeys,
                onBlacklistAlert = onBlacklistLoopAlert
            )
        }
    }

    // 1c. Unauthenticated ONUs Card (unauthOnusJson in olt_status_v2) with 1-Tap Approve & Bind
    if (unauthOnus.isNotEmpty()) {
        item(key = "olt_unauth_onus_card") {
            OltUnauthOnusCard(
                unauthOnus = unauthOnus,
                busyCommandKeys = busyCommandKeys,
                onApproveUnauthOnu = onApproveUnauthOnu
            )
        }
    }

    // 1d. Uplink & PON Port Status Card (olt_status_v2) for OLT-1 & OLT-2
    item(key = "olt_port_status_card") {
        OltPortStatusCard(
            statusSnapshot = statusSnapshot,
            busyCommandKeys = busyCommandKeys,
            onRefreshOltNow = onRefreshOltNow,
            isRefreshingOltCommand = isRefreshingOltCommand,
            onTogglePonClick = onTogglePonClick
        )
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
                    subtitle = "Firestore olt_onus_v2",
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
                        "Search MAC, description, onuId, or pon...",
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

            // Primary Status Filter Tabs: All (N), Online (N), Offline (N) — always visible
            val statusTabs = listOf(
                Triple("All", "All (${allOnus.size})", "olt_filter_all"),
                Triple("Online", "Online (${response?.onlineCount ?: 0})", "olt_filter_online"),
                Triple("Offline", "Offline (${response?.offlineCount ?: 0})", "olt_filter_offline")
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("olt_status_tabs")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    statusTabs.forEach { (key, label, tag) ->
                        val selected = selectedFilter == key
                        val accent = when (key) {
                            "Online" -> OltOnlineGreen
                            "Offline" -> OltOfflineRed
                            else -> OltAccentCyan
                        }
                        Surface(
                            onClick = { onSelectFilter(key) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) accent else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag(tag)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Secondary Filter Chips: OLT-1, OLT-2, Low Signal, PON-1..PON-4
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val olt1Active = selectedOltPort.equals("OLT-1", ignoreCase = true)
                FilterChip(
                    selected = olt1Active,
                    onClick = { onSelectOltPort(if (olt1Active) "All" else "OLT-1") },
                    label = {
                        Text(
                            text = "OLT-1 (${response?.olt1Count ?: 0})",
                            fontSize = 11.5.sp,
                            fontWeight = if (olt1Active) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_port_chip_olt-1")
                )
                val olt2Active = selectedOltPort.equals("OLT-2", ignoreCase = true)
                FilterChip(
                    selected = olt2Active,
                    onClick = { onSelectOltPort(if (olt2Active) "All" else "OLT-2") },
                    label = {
                        Text(
                            text = "OLT-2 (${response?.olt2Count ?: 0})",
                            fontSize = 11.5.sp,
                            fontWeight = if (olt2Active) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_port_chip_olt-2")
                )
                val lowSigSelected = selectedFilter == "Low Signal"
                FilterChip(
                    selected = lowSigSelected,
                    onClick = {
                        onSelectFilter(if (lowSigSelected) "All" else "Low Signal")
                    },
                    label = {
                        Text(
                            text = "Low Signal (${response?.lowSignalCount ?: 0})",
                            fontSize = 11.5.sp,
                            fontWeight = if (lowSigSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = OltLowSignalAmber.copy(alpha = 0.18f),
                        selectedLabelColor = OltLowSignalAmber
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_filter_low_signal")
                )
                val allPortsActive = selectedOltPort.equals("All", ignoreCase = true)
                FilterChip(
                    selected = allPortsActive,
                    onClick = { onSelectOltPort("All") },
                    label = {
                        Text(
                            text = "All Ports",
                            fontSize = 11.5.sp,
                            fontWeight = if (allPortsActive) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_port_chip_all")
                )
                ponAndOtherChips.forEach { port ->
                    val active = selectedOltPort.equals(port, ignoreCase = true)
                    FilterChip(
                        selected = active,
                        onClick = { onSelectOltPort(if (active) "All" else port) },
                        label = {
                            Text(
                                text = port,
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
                            text = "Unable to sync olt_onus_v2 from Firestore",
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
                        text = "Syncing live ONU telemetry from Firestore olt_onus_v2...",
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
                        text = if (allOnus.isEmpty()) "No ONUs in Firestore olt_onus_v2 yet" else "No matching ONUs",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Try clearing search/filters or wait for live Firestore olt_onus_v2 sync updates.",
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
            val linkedCustomer = linkedCustomerByMac[onu.normalizedMac]
            OltOnuCard(
                onu = onu,
                linkedCustomer = linkedCustomer,
                busyCommandKeys = busyCommandKeys,
                onWhitelistMacClick = { onWhitelistMacClick(onu) },
                onBlacklistMacClick = { onBlacklistMacClick(onu) },
                onRebootOnuClick = { onRebootOnuClick(onu) },
                onEditDescriptionClick = { onEditDescriptionClick(onu) },
                onUnbindOnuClick = { onUnbindOnuClick(onu) },
                onLinkCustomerClick = { onLinkCustomerClick(onu) }
            )
        }
    }
}

@Composable
private fun OltLoopDetectionBanner(
    alerts: List<OltLoopAlert>,
    busyCommandKeys: Set<String>,
    onBlacklistAlert: (OltLoopAlert) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OltOfflineRed.copy(alpha = 0.12f),
        border = BorderStroke(1.5.dp, OltOfflineRed),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_loop_detection_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = OltOfflineRed,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Loop Alert",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LOOP DETECTED (${alerts.size})",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = OltOfflineRed
                    )
                    Text(
                        text = "Immediate action recommended to protect PON traffic",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            alerts.forEach { alert ->
                val busyKey = "blacklist_${alert.normalizedMac}"
                val isBusy = busyKey in busyCommandKeys
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, OltOfflineRed.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (alert.hasValidMac) alert.normalizedMac else "Loop Alert",
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = OltOfflineRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val detailLine = listOf(alert.portSummary, alert.reason)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            if (detailLine.isNotBlank()) {
                                Text(
                                    text = detailLine,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onBlacklistAlert(alert) },
                            enabled = alert.hasValidMac && !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OltOfflineRed,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("olt_loop_blacklist_${alert.uniqueKey}")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Block,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Blacklist MAC",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OltUnauthOnusCard(
    unauthOnus: List<OltUnauthOnuItem>,
    busyCommandKeys: Set<String>,
    onApproveUnauthOnu: (OltUnauthOnuItem) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OltLowSignalAmber.copy(alpha = 0.10f),
        border = BorderStroke(1.5.dp, OltLowSignalAmber.copy(alpha = 0.8f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_unauth_onus_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = OltLowSignalAmber,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AddLink,
                        contentDescription = "Unauthenticated ONUs",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unauthenticated ONUs (${unauthOnus.size})",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = OltLowSignalAmber
                    )
                    Text(
                        text = "Discovered via unauthOnusJson • Tap Approve & Bind",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            unauthOnus.forEach { unauth ->
                val busyKey = "approve_${unauth.uniqueKey}"
                val isBusy = busyKey in busyCommandKeys
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, OltLowSignalAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (unauth.hasValidMac) unauth.normalizedMac else unauth.serialNumber.ifBlank { "New ONU" },
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (unauth.portSummary.isNotBlank()) {
                                Surface(
                                    color = OltAccentCyan.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = unauth.portSummary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OltAccentCyan,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (unauth.hardwareSummary.isNotBlank() || unauth.discoveredAt.isNotBlank()) {
                            Text(
                                text = listOf(unauth.hardwareSummary, unauth.discoveredAt)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • "),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { onApproveUnauthOnu(unauth) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = OltOnlineGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("olt_approve_unauth_${unauth.uniqueKey}")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Approving...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Approve & Bind",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OltPortStatusCard(
    statusSnapshot: OltStatusSnapshot?,
    busyCommandKeys: Set<String>,
    onRefreshOltNow: () -> Unit,
    isRefreshingOltCommand: Boolean,
    onTogglePonClick: (PonToggleTarget) -> Unit
) {
    val devices = statusSnapshot?.devices.orEmpty()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_port_status_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SettingsEthernet,
                        contentDescription = "Uplink and PON Ports",
                        tint = OltAccentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Uplink & PON Port Status",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "olt_status_v2",
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = OltAccentCyan
                )
            }

            if (devices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Waiting for live OLT-1 & OLT-2 uplink / PON telemetry in olt_status_v2.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = onRefreshOltNow,
                            enabled = !isRefreshingOltCommand,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Send refresh_olt command",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                devices.forEachIndexed { idx, device ->
                    OltDeviceStatusBlock(
                        device = device,
                        busyCommandKeys = busyCommandKeys,
                        onTogglePonClick = onTogglePonClick
                    )
                    if (idx < devices.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun OltDeviceStatusBlock(
    device: OltDeviceStatus,
    busyCommandKeys: Set<String>,
    onTogglePonClick: (PonToggleTarget) -> Unit
) {
    val deviceColor = if (device.isOnline) OltOnlineGreen else OltOfflineRed
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(deviceColor)
                )
                Text(
                    text = device.displayName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (device.loopDetected) {
                    Surface(
                        color = OltOfflineRed.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "LOOP",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = OltOfflineRed,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = device.overallStatus.ifBlank { if (device.isOnline) "ONLINE" else "CHECK" }
                    .uppercase(Locale.ROOT),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = deviceColor
            )
        }

        if (device.uplinkPorts.isNotEmpty()) {
            Text(
                text = "Uplink Ports",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PortStatusChipRow(
                oltName = device.displayName,
                ports = device.uplinkPorts,
                isPonRow = false,
                busyCommandKeys = busyCommandKeys,
                onTogglePonClick = onTogglePonClick
            )
        }

        if (device.ponPorts.isNotEmpty()) {
            Text(
                text = "PON Ports",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PortStatusChipRow(
                oltName = device.displayName,
                ports = device.ponPorts,
                isPonRow = true,
                busyCommandKeys = busyCommandKeys,
                onTogglePonClick = onTogglePonClick
            )
        }

        if (device.uplinkPorts.isEmpty() && device.ponPorts.isEmpty()) {
            Text(
                text = "No port breakdown reported yet.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PortStatusChipRow(
    oltName: String,
    ports: List<OltPortStatusItem>,
    isPonRow: Boolean,
    busyCommandKeys: Set<String>,
    onTogglePonClick: (PonToggleTarget) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ports.forEach { port ->
            val portColor = when {
                port.enabled == false -> OltOfflineRed
                port.isUp -> OltOnlineGreen
                port.isDown -> OltOfflineRed
                else -> OltLowSignalAmber
            }
            val portName = port.name.ifBlank { port.portType }
            val nextEnable = !port.isAdminEnabled
            val toggleKey = "pon_${oltName}_${portName}"
            val isToggleBusy = toggleKey in busyCommandKeys

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = portColor.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, portColor.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = if (isPonRow) 134.dp else 96.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(portColor)
                        )
                        Text(
                            text = portName,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = port.displayStatus,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = portColor
                    )
                    Text(
                        text = "SFP: ${port.displaySfpPower}",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    if (isPonRow) {
                        val actionColor = if (nextEnable) OltOnlineGreen else OltOfflineRed
                        OutlinedButton(
                            onClick = {
                                onTogglePonClick(
                                    PonToggleTarget(
                                        olt = oltName,
                                        ponPort = portName,
                                        enable = nextEnable
                                    )
                                )
                            },
                            enabled = !isToggleBusy,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, actionColor.copy(alpha = 0.7f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = actionColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("olt_toggle_pon_${oltName}_${portName}".lowercase(Locale.ROOT))
                        ) {
                            if (isToggleBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = actionColor
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.PowerSettingsNew,
                                    contentDescription = if (nextEnable) "Enable PON" else "Disable PON",
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (nextEnable) "Enable PON" else "Disable PON",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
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
    busyCommandKeys: Set<String>,
    onWhitelistMacClick: () -> Unit,
    onBlacklistMacClick: () -> Unit,
    onRebootOnuClick: () -> Unit,
    onEditDescriptionClick: () -> Unit,
    onUnbindOnuClick: () -> Unit,
    onLinkCustomerClick: () -> Unit
) {
    val statusColor = if (onu.isOnline) OltOnlineGreen else OltOfflineRed
    val borderColor = when {
        onu.loopDetected -> OltOfflineRed
        onu.isOffline -> OltOfflineRed.copy(alpha = 0.45f)
        onu.isLowSignal -> OltLowSignalAmber.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(if (onu.loopDetected) 1.5.dp else 1.dp, borderColor),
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
            // Top Row: OLT • PON • ONU ID + Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val oltLabel = onu.olt.ifBlank { "N/A" }
                val ponLabel = onu.ponPort.ifBlank { "N/A" }
                val onuLabel = onu.onuId.ifBlank { "N/A" }
                Surface(
                    color = OltAccentCyan.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = "$oltLabel • $ponLabel • $onuLabel",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = OltAccentCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(statusColor)
                        )
                        Text(
                            text = if (onu.isOnline) "Online" else onu.status.ifBlank { "Offline" },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                    }
                }
            }

            // Optional Loop / MAC ACL Status Badges
            if (onu.loopDetected || onu.isBlacklisted || onu.isWhitelisted) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onu.loopDetected) {
                        Surface(
                            color = OltOfflineRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "⚠ LOOP DETECTED",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = OltOfflineRed,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (onu.isBlacklisted) {
                        Surface(
                            color = OltOfflineRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "BLACKLISTED",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = OltOfflineRed,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    } else if (onu.isWhitelisted) {
                        Surface(
                            color = OltOnlineGreen.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "WHITELISTED",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = OltOnlineGreen,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Description & Normalized Uppercase MAC Address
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
                        text = onu.displayDescription,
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
                        text = "MAC: ${onu.normalizedMac}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Optical Power (Rx / Tx dBm) & Last Seen / UpdatedAt Row
            val rxColor = when {
                !onu.isRxAvailable -> MaterialTheme.colorScheme.onSurfaceVariant
                onu.isLowSignal -> OltOfflineRed
                else -> OltOnlineGreen
            }
            val txColor = when {
                !onu.isTxAvailable -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> OltAccentCyan
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Rx:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (onu.isLowSignal) "⚠ ${onu.displayRxPower}" else onu.displayRxPower,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = rxColor
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Tx:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = onu.displayTxPower,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = txColor
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Last seen",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Last Seen / Updated: ${onu.displayLastSeen}",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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

            // Per-ONU Control Actions (olt_commands) — all >= 48.dp touch targets
            val hasValidMac = onu.hasValidMac
            val isWhitelistBusy = "whitelist_${onu.uniqueKey}" in busyCommandKeys
            val isBlacklistBusy = "blacklist_${onu.normalizedMac}" in busyCommandKeys ||
                "blacklist_${onu.uniqueKey}" in busyCommandKeys
            val isRebootBusy = "reboot_${onu.uniqueKey}" in busyCommandKeys

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onWhitelistMacClick,
                        enabled = hasValidMac && !isWhitelistBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, OltOnlineGreen.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = OltOnlineGreen),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_whitelist_${onu.uniqueKey}")
                    ) {
                        if (isWhitelistBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = OltOnlineGreen
                            )
                        } else {
                            Icon(Icons.Default.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Whitelist MAC",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onBlacklistMacClick,
                        enabled = hasValidMac && !isBlacklistBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, OltOfflineRed.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = OltOfflineRed),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_blacklist_${onu.uniqueKey}")
                    ) {
                        if (isBlacklistBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = OltOfflineRed
                            )
                        } else {
                            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Blacklist MAC",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRebootOnuClick,
                        enabled = !isRebootBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, OltLowSignalAmber.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = OltLowSignalAmber),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_reboot_${onu.uniqueKey}")
                    ) {
                        if (isRebootBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = OltLowSignalAmber
                            )
                        } else {
                            Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Reboot ONU",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onEditDescriptionClick,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, OltAccentCyan.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = OltAccentCyan),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_edit_desc_${onu.uniqueKey}")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Edit Description",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Unbind ONU (delete_onu) + Link to Customer Row (all >= 48.dp touch targets)
            val isUnbindBusy = "unbind_${onu.uniqueKey}" in busyCommandKeys
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onUnbindOnuClick,
                    enabled = !isUnbindBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, OltOfflineRed.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = OltOfflineRed),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_unbind_${onu.uniqueKey}")
                ) {
                    if (isUnbindBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = OltOfflineRed
                        )
                    } else {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Unbind ONU",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val emphasize = onu.isUnassignedDescription && linkedCustomer == null
                if (emphasize) {
                    Button(
                        onClick = onLinkCustomerClick,
                        enabled = hasValidMac,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_link_customer_${onu.uniqueKey}")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Link to Customer",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onLinkCustomerClick,
                        enabled = hasValidMac,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("olt_link_customer_${onu.uniqueKey}")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Link to Customer",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EditOnuDescriptionDialog(
    onu: OltOnuItem,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onConfirmSave: (String) -> Unit
) {
    var descriptionText by remember(onu.uniqueKey) {
        mutableStateOf(if (onu.isUnassignedDescription) "" else onu.displayDescription)
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
                .testTag("edit_onu_description_dialog"),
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
                            text = "Edit ONU Description",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = listOf(onu.portLabel.ifBlank { "OLT" }, onu.onuId, onu.normalizedMac)
                                .filter { it.isNotBlank() }
                                .joinToString(" • "),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = OltAccentCyan
                        )
                    }
                    IconButton(
                        onClick = { if (!isSaving) onDismiss() },
                        modifier = Modifier.testTag("edit_onu_desc_close_button")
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
                    value = descriptionText,
                    onValueChange = { descriptionText = it },
                    label = { Text("Subscriber / ONU Label") },
                    placeholder = { Text("e.g. Rajesh_Flat302") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_onu_desc_input")
                )

                Text(
                    text = "Queues an edit_description command in Firestore olt_commands.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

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
                            .testTag("edit_onu_desc_cancel_button")
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = { onConfirmSave(descriptionText.trim()) },
                        enabled = !isSaving && descriptionText.trim().isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OltAccentCyan),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("edit_onu_desc_save_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sending...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Description", fontWeight = FontWeight.Bold)
                        }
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
                OltOnuItem.normalizeMacAddress(it.onuMac).equals(onu.normalizedMac, ignoreCase = true)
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
                            text = listOf(onu.portLabel.ifBlank { "OLT" }, "ONU ${onu.onuId}", onu.normalizedMac)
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
                        enabled = !isSaving && selectedCustomer != null && !onu.normalizedMac.equals("N/A", ignoreCase = true),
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

@Composable
fun ConfirmUnbindOnuDialog(
    onu: OltOnuItem,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = null,
                tint = OltOfflineRed
            )
        },
        title = {
            Text(
                text = "Unbind ONU?",
                fontWeight = FontWeight.ExtraBold,
                color = OltOfflineRed
            )
        },
        text = {
            Text(
                text = "This will queue a delete_onu command in olt_commands for ${onu.portLabel.ifBlank { "OLT" }} • ${onu.onuId.ifBlank { "ONU" }} (${onu.normalizedMac}). Description: ${onu.displayDescription}."
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = OltOfflineRed,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_unbind_onu_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Queuing...", fontWeight = FontWeight.Bold)
                } else {
                    Text("Unbind ONU", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ConfirmTogglePonDialog(
    target: PonToggleTarget,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val accent = if (target.enable) OltOnlineGreen else OltOfflineRed
    val verb = if (target.enable) "Enable" else "Disable"
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Default.PowerSettingsNew,
                contentDescription = null,
                tint = accent
            )
        },
        title = {
            Text(
                text = "$verb ${target.ponPort}?",
                fontWeight = FontWeight.ExtraBold,
                color = accent
            )
        },
        text = {
            Text(
                text = if (target.enable) {
                    "Queue toggle_pon (enabled: true) for ${target.olt} • ${target.ponPort} in olt_commands."
                } else {
                    "Disabling ${target.olt} • ${target.ponPort} will temporarily disconnect subscribers on this PON port. Queue toggle_pon (enabled: false) in olt_commands?"
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_toggle_pon_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Queuing...", fontWeight = FontWeight.Bold)
                } else {
                    Text("$verb PON", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
