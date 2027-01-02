package com.oneclick.adminsync.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.oneclick.adminsync.data.model.GenieAcsConnectedDevice
import com.oneclick.adminsync.data.model.GenieAcsDevice
import com.oneclick.adminsync.data.model.GenieAcsDevicesSnapshot
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import java.util.Locale

private val GenieAccentIndigo = Color(0xFF4F46E5)
private val GenieOnlineGreen = Color(0xFF059669)
private val GenieOfflineRed = Color(0xFFDC2626)
private val GenieAmber = Color(0xFFD97706)
private val GenieCyan = Color(0xFF0284C7)

fun LazyListScope.genieAcsAutoConfigItems(
    snapshot: GenieAcsDevicesSnapshot?,
    isLoading: Boolean,
    errorMessage: String?,
    searchQuery: String,
    selectedFilter: String,
    busyDeviceKeys: Set<String>,
    gamingModeStates: Map<String, Boolean> = emptyMap(),
    registeredCustomers: List<UnifiedCustomerEntry>,
    oltOnus: List<OltOnuItem>,
    onSearchQueryChange: (String) -> Unit,
    onSelectFilter: (String) -> Unit,
    onRefreshList: () -> Unit,
    onOpenConfigurePppoe: (GenieAcsDevice?, UnifiedCustomerEntry?) -> Unit,
    onOpenChangeWifi: (GenieAcsDevice) -> Unit,
    onRebootRouterClick: (GenieAcsDevice) -> Unit,
    onRefreshRouterClick: (GenieAcsDevice) -> Unit,
    onToggleGamingMode: (device: GenieAcsDevice, matchedCustomer: UnifiedCustomerEntry?, matchedOnu: OltOnuItem?, enable: Boolean) -> Unit = { _, _, _, _ -> },
    onOpenAiCopilot: (device: GenieAcsDevice, matchedCustomer: UnifiedCustomerEntry?, matchedOnu: OltOnuItem?) -> Unit = { _, _, _ -> },
    onOpenGenieWebPanel: () -> Unit = {}
) {
    val allDevices = snapshot?.devices.orEmpty()
    val filteredDevices = allDevices.filter { dev ->
        val matchesFilter = when (selectedFilter) {
            "Online" -> dev.isOnline
            "Offline" -> !dev.isOnline
            else -> true
        }
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val matchedCust = registeredCustomers.firstOrNull { dev.matchesCustomer(it) }
        val matchesQuery = if (q.isBlank()) {
            true
        } else {
            dev.displaySerial.lowercase(Locale.ROOT).contains(q) ||
                dev.displayId.lowercase(Locale.ROOT).contains(q) ||
                dev.displayManufacturerModel.lowercase(Locale.ROOT).contains(q) ||
                dev.displayPppoe.lowercase(Locale.ROOT).contains(q) ||
                dev.displayWifiSsid.lowercase(Locale.ROOT).contains(q) ||
                dev.displayWanIp.lowercase(Locale.ROOT).contains(q) ||
                dev.normalizedMac.lowercase(Locale.ROOT).contains(q) ||
                dev.customerName.lowercase(Locale.ROOT).contains(q) ||
                (matchedCust?.name?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                (matchedCust?.userId?.lowercase(Locale.ROOT)?.contains(q) == true) ||
                dev.connectedDevices.any { c ->
                    c.displayName.lowercase(Locale.ROOT).contains(q) ||
                        c.displayIp.lowercase(Locale.ROOT).contains(q) ||
                        c.normalizedMac.lowercase(Locale.ROOT).contains(q)
                }
        }
        matchesFilter && matchesQuery
    }

    // 0. Ready-to-Use Router TR-069 Setup Guide Card
    item(key = "genieacs_tr069_guide") {
        GenieAcsTr069GuideCard()
    }

    // 1. Header Card + Quick Configure PPPoE Button (Zero IP Exposure)
    item(key = "genieacs_header") {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = GenieAccentIndigo.copy(alpha = 0.09f),
            border = BorderStroke(1.dp, GenieAccentIndigo.copy(alpha = 0.32f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("genieacs_header_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Router Auto-Config (GenieACS)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val updated = snapshot?.lastUpdated.orEmpty()
                        Text(
                            text = if (updated.isNotBlank()) {
                                "GENIEACS_DEVICES • Updated $updated"
                            } else {
                                "Live Firestore sync • Zero IP exposure"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onRefreshList,
                        enabled = !isLoading,
                        modifier = Modifier.testTag("genieacs_refresh_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh GenieACS routers",
                                tint = GenieAccentIndigo
                            )
                        }
                    }
                }

                // In-App Full GenieACS Web Panel Button
                OutlinedButton(
                    onClick = onOpenGenieWebPanel,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = GenieAccentIndigo,
                        containerColor = GenieAccentIndigo.copy(alpha = 0.08f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("genieacs_open_web_panel_button")
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "🖥️ Open Full GenieACS Panel Inside App",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = { onOpenConfigurePppoe(null, null) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GenieAccentIndigo,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("genieacs_open_configure_pppoe_button")
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Configure Router",
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }

    // 2. Summary Count Row (Total / Online / Offline)
    item(key = "genieacs_summary_row") {
        val total = snapshot?.totalCount ?: 0
        val online = snapshot?.onlineCount ?: 0
        val offline = snapshot?.offlineCount ?: 0
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GenieSummaryPill(
                label = "Total",
                count = total,
                color = GenieAccentIndigo,
                selected = selectedFilter == "All",
                onClick = { onSelectFilter("All") },
                testTag = "genieacs_filter_all",
                modifier = Modifier.weight(1f)
            )
            GenieSummaryPill(
                label = "Online",
                count = online,
                color = GenieOnlineGreen,
                selected = selectedFilter == "Online",
                onClick = { onSelectFilter(if (selectedFilter == "Online") "All" else "Online") },
                testTag = "genieacs_filter_online",
                modifier = Modifier.weight(1f)
            )
            GenieSummaryPill(
                label = "Offline",
                count = offline,
                color = GenieOfflineRed,
                selected = selectedFilter == "Offline",
                onClick = { onSelectFilter(if (selectedFilter == "Offline") "All" else "Offline") },
                testTag = "genieacs_filter_offline",
                modifier = Modifier.weight(1f)
            )
        }
    }

    // 3. Search Bar
    item(key = "genieacs_search_bar") {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = {
                Text(
                    "Search serial, model, PPPoE, Wi-Fi SSID, WAN IP, customer...",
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
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("genieacs_search_input")
        )
    }

    if (errorMessage != null) {
        item(key = "genieacs_error_card") {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Failed loading GENIEACS_DEVICES: $errorMessage",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    }

    if (isLoading && allDevices.isEmpty()) {
        item(key = "genieacs_loading") {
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
                        text = "Reading olt_status_v2/GENIEACS_DEVICES...",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else if (filteredDevices.isEmpty()) {
        item(key = "genieacs_empty") {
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
                        imageVector = Icons.Default.Router,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = if (allDevices.isEmpty()) "No connected GenieACS routers yet" else "No matching routers",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Routers appear automatically as olt_status_v2/GENIEACS_DEVICES updates.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        items(items = filteredDevices, key = { it.uniqueKey }) { device ->
            val matchedCustomer = registeredCustomers.firstOrNull { device.matchesCustomer(it) }
            val matchedOnu = oltOnus.firstOrNull { device.matchesOnu(it) }
            val gamingActive = gamingModeStates[device.uniqueKey]
                ?: (device.isGamingQoSActive || (matchedCustomer?.isGamingQoSActive == true))
            GenieAcsDeviceCard(
                device = device,
                matchedCustomer = matchedCustomer,
                matchedOnu = matchedOnu,
                gamingActive = gamingActive,
                busyDeviceKeys = busyDeviceKeys,
                onConfigurePppoe = { onOpenConfigurePppoe(device, matchedCustomer) },
                onChangeWifi = { onOpenChangeWifi(device) },
                onRebootRouter = { onRebootRouterClick(device) },
                onRefreshRouter = { onRefreshRouterClick(device) },
                onToggleGamingMode = { enable ->
                    onToggleGamingMode(device, matchedCustomer, matchedOnu, enable)
                },
                onOpenAiCopilot = {
                    onOpenAiCopilot(device, matchedCustomer, matchedOnu)
                }
            )
        }
    }
}

@Composable
private fun GenieSummaryPill(
    label: String,
    count: Int,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) color.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) color else color.copy(alpha = 0.3f)),
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = count.toString(),
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = color
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GenieAcsDeviceCard(
    device: GenieAcsDevice,
    matchedCustomer: UnifiedCustomerEntry?,
    matchedOnu: OltOnuItem?,
    gamingActive: Boolean,
    busyDeviceKeys: Set<String>,
    onConfigurePppoe: () -> Unit,
    onChangeWifi: () -> Unit,
    onRebootRouter: () -> Unit,
    onRefreshRouter: () -> Unit,
    onToggleGamingMode: (Boolean) -> Unit,
    onOpenAiCopilot: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val statusColor = if (device.isOnline) GenieOnlineGreen else GenieOfflineRed
    val linkedName = device.customerName.trim().ifBlank { matchedCustomer?.name.orEmpty() }
    val isGamingBusy = "gaming_${device.uniqueKey}" in busyDeviceKeys
    val isAnyBusy = ("reboot_${device.uniqueKey}" in busyDeviceKeys) ||
        ("refresh_${device.uniqueKey}" in busyDeviceKeys) ||
        isGamingBusy

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("genieacs_device_card_${device.uniqueKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Header Row: Serial + Model (weight 1f) | Online Badge + Single ⋮ Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = device.displaySerial,
                        fontSize = 13.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = device.displayManufacturerModel,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GenieAccentIndigo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                                .size(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(statusColor)
                        )
                        Text(
                            text = if (device.isOnline) "Online" else "Offline",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            maxLines = 1
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("genieacs_menu_${device.uniqueKey}")
                    ) {
                        if (isAnyBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Router actions"
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Configure Router") },
                            leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, tint = GenieAccentIndigo) },
                            onClick = {
                                menuExpanded = false
                                onConfigurePppoe()
                            },
                            modifier = Modifier.testTag("genieacs_config_pppoe_${device.uniqueKey}")
                        )
                        DropdownMenuItem(
                            text = { Text("Change Wi-Fi") },
                            leadingIcon = { Icon(Icons.Default.Wifi, contentDescription = null, tint = GenieCyan) },
                            onClick = {
                                menuExpanded = false
                                onChangeWifi()
                            },
                            modifier = Modifier.testTag("genieacs_change_wifi_${device.uniqueKey}")
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh Info") },
                            leadingIcon = { Icon(Icons.Default.Bolt, contentDescription = null, tint = GenieOnlineGreen) },
                            onClick = {
                                menuExpanded = false
                                onRefreshRouter()
                            },
                            modifier = Modifier.testTag("genieacs_refresh_info_${device.uniqueKey}")
                        )
                        DropdownMenuItem(
                            text = { Text("🤖 AI Network Copilot", fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = GenieAccentIndigo) },
                            onClick = {
                                menuExpanded = false
                                onOpenAiCopilot()
                            },
                            modifier = Modifier.testTag("genieacs_menu_copilot_${device.uniqueKey}")
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Reboot Router", color = GenieAmber, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(Icons.Default.RestartAlt, contentDescription = null, tint = GenieAmber) },
                            onClick = {
                                menuExpanded = false
                                onRebootRouter()
                            },
                            modifier = Modifier.testTag("genieacs_reboot_${device.uniqueKey}")
                        )
                    }
                }
            }

            // Linked Customer & OLT Match Chips
            if (linkedName.isNotBlank() || matchedOnu != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (linkedName.isNotBlank()) {
                        Surface(
                            color = GenieOnlineGreen.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Text(
                                text = linkedName,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = GenieOnlineGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (matchedOnu != null) {
                        Surface(
                            color = GenieCyan.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "${matchedOnu.olt} • ${matchedOnu.onuId}".trim(' ', '•'),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = GenieCyan,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Clean Vertical Details Block
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    GenieInfoLine("PPPoE User", device.displayPppoe)
                    GenieInfoLine("Wi-Fi SSID", device.displayWifiSsid)
                    GenieInfoLine("WAN IP", device.displayWanIp, mono = true)
                    if (device.hasValidMac) {
                        GenieInfoLine("MAC", device.normalizedMac, mono = true)
                    }
                    if (device.displayId != device.displaySerial) {
                        GenieInfoLine("Device ID", device.displayId, mono = true)
                    }
                    if (device.lastInform.isNotBlank()) {
                        GenieInfoLine("Last Inform", device.lastInform)
                    }
                }
            }

            // Connected LAN / Wi-Fi Clients Count & Expandable List
            GenieConnectedDevicesPanel(
                device = device,
                modifier = Modifier.fillMaxWidth()
            )

            // 1-Tap Gaming / WFH QoS Toggle (set_gaming_mode)
            GamingWfhQosStrip(
                isEnabled = gamingActive,
                canToggle = true,
                isBusy = isGamingBusy,
                subtitle = if (gamingActive) {
                    "Gaming/WFH QoS active • router_commands"
                } else {
                    "Tap to enable low-latency QoS (set_gaming_mode)"
                },
                onToggle = onToggleGamingMode,
                testTag = "genieacs_gaming_qos_${device.uniqueKey}"
            )

            // Instant AI Network Copilot Diagnostic CTA
            OutlinedButton(
                onClick = onOpenAiCopilot,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, GenieAccentIndigo.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = GenieAccentIndigo,
                    containerColor = GenieAccentIndigo.copy(alpha = 0.06f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("genieacs_ai_copilot_${device.uniqueKey}")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "🤖 AI Network Copilot",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GenieConnectedDevicesPanel(
    device: GenieAcsDevice,
    modifier: Modifier = Modifier
) {
    var expanded by remember(device.uniqueKey) { mutableStateOf(false) }
    val count = device.resolvedConnectedCount
    val canExpand = device.connectedDevices.isNotEmpty()
    val accentColor = if (count > 0) GenieAccentIndigo else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (count > 0) GenieAccentIndigo.copy(alpha = 0.07f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        border = BorderStroke(
            1.dp,
            if (count > 0) GenieAccentIndigo.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Surface(
                onClick = { if (canExpand) expanded = !expanded },
                enabled = canExpand,
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("genieacs_connected_devices_toggle_${device.uniqueKey}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Devices,
                        contentDescription = "Connected Devices",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Connected Devices ($count)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                canExpand -> if (expanded) "Tap to hide phones & TVs" else "Tap to inspect names, IPs & MACs"
                                count > 0 -> "Tap ⚡ Refresh Info in ⋮ menu to load client list"
                                else -> "No active phones, TVs, or PCs reported"
                            },
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "$count",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (canExpand) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) "Collapse devices" else "Expand devices",
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded && canExpand) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    device.connectedDevices.forEachIndexed { idx, client ->
                        GenieConnectedDeviceRow(
                            index = idx + 1,
                            client = client
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenieConnectedDeviceRow(
    index: Int,
    client: GenieAcsConnectedDevice
) {
    val nameLower = client.displayName.lowercase(Locale.ROOT)
    val icon = when {
        listOf("tv", "bravia", "samsung", "lg", "fire", "roku", "androidtv", "mi box", "smarttv").any { nameLower.contains(it) } ->
            Icons.Default.Tv
        listOf("iphone", "galaxy", "pixel", "redmi", "poco", "oneplus", "vivo", "oppo", "realme", "phone", "android").any { nameLower.contains(it) } ->
            Icons.Default.PhoneAndroid
        listOf("macbook", "laptop", "desktop", "pc", "windows", "thinkpad", "dell", "hp", "asus", "lenovo").any { nameLower.contains(it) } ->
            Icons.Default.Laptop
        else -> Icons.Default.DevicesOther
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = GenieAccentIndigo.copy(alpha = 0.1f),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = client.displayName,
                        tint = GenieAccentIndigo,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "$index. ${client.displayName}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "IP: ${client.displayIp} • MAC: ${client.normalizedMac}",
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (client.interfaceType.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = GenieCyan.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = client.interfaceType.take(12),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = GenieCyan,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GenieInfoLine(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            fontSize = 11.5.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigurePppoeGenieDialog(
    initialDevice: GenieAcsDevice?,
    initialCustomer: UnifiedCustomerEntry?,
    connectedRouters: List<GenieAcsDevice>,
    registeredCustomers: List<UnifiedCustomerEntry>,
    oltOnus: List<OltOnuItem>,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onSubmit: (
        deviceId: String,
        ontSerial: String,
        customerName: String,
        userId: String,
        customerDocId: String,
        pppoeUsername: String,
        pppoePassword: String,
        pppoeServiceName: String,
        matchedOnu: OltOnuItem?
    ) -> Unit
) {
    var selectedRouter by remember(initialDevice?.uniqueKey) { mutableStateOf(initialDevice) }
    var routerDropdownExpanded by remember { mutableStateOf(false) }

    var ontSerial by remember(initialDevice?.uniqueKey, initialCustomer?.id) {
        mutableStateOf(
            initialDevice?.displaySerial?.takeUnless { it == "Unknown" }
                ?: initialCustomer?.ontSerial.orEmpty()
        )
    }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var pppoeUsername by remember(initialDevice?.uniqueKey, initialCustomer?.id) {
        mutableStateOf(
            initialCustomer?.pppoeUsername?.ifBlank { initialDevice?.pppoeUsername.orEmpty() }
                ?: initialDevice?.pppoeUsername.orEmpty()
        )
    }
    var pppoePassword by remember(initialCustomer?.id) {
        mutableStateOf(initialCustomer?.pppoePassword.orEmpty())
    }
    var showPassword by remember { mutableStateOf(false) }
    var pppoeServiceName by remember(initialCustomer?.id) {
        mutableStateOf(initialCustomer?.pppoeServiceName.orEmpty())
    }
    var customerNameLabel by remember(initialDevice?.uniqueKey, initialCustomer?.id) {
        mutableStateOf(
            initialCustomer?.name?.ifBlank { initialCustomer.pppoeUsername }
                ?: initialDevice?.customerName?.ifBlank { initialDevice.pppoeUsername }.orEmpty()
        )
    }

    val matchedCustomer = remember(selectedRouter, initialCustomer, registeredCustomers, pppoeUsername) {
        initialCustomer
            ?: selectedRouter?.let { r -> registeredCustomers.firstOrNull { r.matchesCustomer(it) } }
            ?: registeredCustomers.firstOrNull { c ->
                pppoeUsername.isNotBlank() && c.pppoeUsername.equals(pppoeUsername.trim(), ignoreCase = true)
            }
    }

    val matchedOnu = remember(selectedRouter, ontSerial, oltOnus) {
        val probe = selectedRouter ?: GenieAcsDevice(serialNumber = ontSerial)
        oltOnus.firstOrNull { probe.matchesOnu(it) }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .testTag("configure_pppoe_genie_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Configure Router",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Queues provision_wan (No VLAN) + auto OLT label",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { if (!isSaving) onDismiss() }) {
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

                // Select Connected Router Dropdown
                if (connectedRouters.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = routerDropdownExpanded,
                        onExpandedChange = { routerDropdownExpanded = !routerDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedRouter?.let { "${it.displaySerial} • ${it.displayManufacturerModel}" }
                                ?: "Select Connected Router (${connectedRouters.size})",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Select Connected Router") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = routerDropdownExpanded) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                                .testTag("genieacs_router_dropdown")
                        )
                        ExposedDropdownMenu(
                            expanded = routerDropdownExpanded,
                            onDismissRequest = { routerDropdownExpanded = false }
                        ) {
                            connectedRouters.forEach { router ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = "${router.displaySerial} (${if (router.isOnline) "Online" else "Offline"})",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp
                                            )
                                            Text(
                                                text = listOf(router.displayManufacturerModel, router.pppoeUsername)
                                                    .filter { it.isNotBlank() }
                                                    .joinToString(" • "),
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedRouter = router
                                        ontSerial = router.displaySerial
                                        if (router.pppoeUsername.isNotBlank()) {
                                            pppoeUsername = router.pppoeUsername
                                        }
                                        val autoCust = registeredCustomers.firstOrNull { router.matchesCustomer(it) }
                                        if (customerNameLabel.isBlank()) {
                                            customerNameLabel = autoCust?.name
                                                ?: router.customerName.ifBlank { router.pppoeUsername }
                                        }
                                        routerDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Customer Serial (pre-filled or manual)
                OutlinedTextField(
                    value = ontSerial,
                    onValueChange = { ontSerial = it },
                    label = { Text("ONT Serial Number") },
                    placeholder = { Text("e.g. SYRO12345678") },
                    trailingIcon = {
                        IconButton(
                            enabled = !isSaving,
                            onClick = { showBarcodeScanner = true },
                            modifier = Modifier.testTag("genieacs_scan_serial_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Scan ONU Serial or MAC",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genieacs_serial_input")
                )

                if (showBarcodeScanner) {
                    com.oneclick.adminsync.ui.components.OnuBarcodeScannerDialog(
                        title = "Scan ONU Serial / MAC",
                        onResult = { scanned ->
                            ontSerial = scanned
                            showBarcodeScanner = false
                        },
                        onDismiss = { showBarcodeScanner = false }
                    )
                }

                // Matched OLT ONU pill (olt, onuId, mac passed automatically into router_commands)
                if (matchedOnu != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = GenieOnlineGreen.copy(alpha = 0.11f),
                        border = BorderStroke(1.dp, GenieOnlineGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Matched olt_onus_v2: ${matchedOnu.olt} • ${matchedOnu.ponPort} • ${matchedOnu.onuId} • ${matchedOnu.normalizedMac}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = GenieOnlineGreen,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Customer Name / OLT Description Label
                OutlinedTextField(
                    value = customerNameLabel,
                    onValueChange = { customerNameLabel = it },
                    label = { Text("Customer Name / OLT Description Label") },
                    placeholder = { Text("Auto-filled on live DBC OLT") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genieacs_customer_desc_input")
                )

                // PPPoE Username
                OutlinedTextField(
                    value = pppoeUsername,
                    onValueChange = { pppoeUsername = it },
                    label = { Text("PPPoE Username") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genieacs_pppoe_user_input")
                )

                // PPPoE Password
                OutlinedTextField(
                    value = pppoePassword,
                    onValueChange = { pppoePassword = it },
                    label = { Text("PPPoE Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genieacs_pppoe_pass_input")
                )

                // PPPoE Service Name (NO VLAN field)
                OutlinedTextField(
                    value = pppoeServiceName,
                    onValueChange = { pppoeServiceName = it },
                    label = { Text("PPPoE Service Name (No VLAN)") },
                    placeholder = { Text("Leave blank for default service") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genieacs_pppoe_service_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            onSubmit(
                                selectedRouter?.displayId ?: ontSerial.trim(),
                                ontSerial.trim(),
                                customerNameLabel.trim().ifBlank { pppoeUsername.trim() },
                                matchedCustomer?.userId.orEmpty(),
                                matchedCustomer?.id.orEmpty(),
                                pppoeUsername.trim(),
                                pppoePassword,
                                pppoeServiceName.trim(),
                                matchedOnu
                            )
                        },
                        enabled = !isSaving && ontSerial.trim().isNotBlank() && pppoeUsername.trim().isNotBlank() && pppoePassword.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GenieAccentIndigo),
                        modifier = Modifier
                            .weight(1.45f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("genieacs_submit_pppoe_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Queuing...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Push Provision", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChangeWifiGenieDialog(
    device: GenieAcsDevice,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onConfirm: (ssid: String, password: String) -> Unit
) {
    var ssid by remember(device.uniqueKey) {
        mutableStateOf(if (device.displayWifiSsid == "N/A") "" else device.displayWifiSsid)
    }
    var wifiPassword by remember(device.uniqueKey) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
                .testTag("change_wifi_genie_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "📶 Change Wi-Fi",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${device.displaySerial} • Queues update_wifi in router_commands",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!errorText.isNullOrBlank()) {
                    Text(text = errorText, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text("New Wi-Fi SSID") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genieacs_wifi_ssid_input")
                )
                OutlinedTextField(
                    value = wifiPassword,
                    onValueChange = { wifiPassword = it },
                    label = { Text("New Wi-Fi Password (min 8 chars, optional)") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genieacs_wifi_pass_input")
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
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onConfirm(ssid.trim(), wifiPassword) },
                        enabled = !isSaving && ssid.trim().isNotBlank() && (wifiPassword.isEmpty() || wifiPassword.length >= 8),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GenieCyan),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("genieacs_wifi_save_button")
                    ) {
                        Text(if (isSaving) "Sending..." else "Update Wi-Fi", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmRebootRouterDialog(
    device: GenieAcsDevice,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        icon = {
            Icon(Icons.Default.RestartAlt, contentDescription = null, tint = GenieAmber)
        },
        title = {
            Text(text = "Reboot Router?", fontWeight = FontWeight.ExtraBold)
        },
        text = {
            Text(
                text = "Queue reboot_router in router_commands for ${device.displaySerial} (${device.displayManufacturerModel})?"
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = GenieAmber, contentColor = Color.White),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_reboot_router_button")
            ) {
                Text(if (isSubmitting) "Queuing..." else "Reboot Router", fontWeight = FontWeight.Bold)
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
fun GenieAcsTr069GuideCard() {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = GenieAccentIndigo.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, GenieAccentIndigo.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Router, contentDescription = null, tint = GenieAccentIndigo)
                    Column {
                        Text(
                            text = "Ready-to-Use Router TR-069 Setup Guide",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tap 1-tap copy buttons below for router portal (192.168.1.1)",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand"
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Tr069GuideRow(label = "ACS Server URL", value = "http://45.195.129.231:7547", context = context)
                Tr069GuideRow(label = "ACS Username", value = "Blank (Keep Empty)", context = context)
                Tr069GuideRow(label = "ACS Password", value = "Blank (Keep Empty)", context = context)
                Tr069GuideRow(label = "Periodic Inform", value = "Enable | Interval: 60s", context = context)
                Tr069GuideRow(label = "WAN Service Mode", value = "INTERNET_TR069", context = context)
            }

            if (expanded) {
                HorizontalDivider(color = GenieAccentIndigo.copy(alpha = 0.2f))
                Text(
                    text = "Step-by-Step Instructions:\n1) Open router gateway `192.168.1.1` in browser.\n2) Navigate to Network / Advanced -> TR-069 (CWMP).\n3) Paste ACS URL `http://45.195.129.231:7547`.\n4) Set Periodic Inform to Enable and Interval to `60` seconds.\n5) Click Save. Router automatically registers and appears below within 60 seconds.",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun Tr069GuideRow(label: String, value: String, context: Context) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, value))
                    Toast.makeText(context, "$label copied!", Toast.LENGTH_SHORT).show()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Copy", fontSize = 11.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenieAcsWebPanelDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val url = "http://45.195.129.231:3000"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = {
                        Column {
                            Text("GenieACS Full Control Panel", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("http://45.195.129.231:3000", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            context.startActivity(intent)
                        }) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = "Open in Browser", tint = GenieAccentIndigo)
                        }
                    }
                )
                HorizontalDivider()
                Box(modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                webViewClient = WebViewClient()
                                loadUrl(url)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

