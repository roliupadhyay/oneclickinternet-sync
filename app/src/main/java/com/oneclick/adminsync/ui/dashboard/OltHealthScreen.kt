package com.oneclick.adminsync.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
import com.oneclick.adminsync.data.model.OltAlarmItem
import com.oneclick.adminsync.data.model.OltDeviceStatus
import com.oneclick.adminsync.data.model.OltLoopAlert
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.OltOutageAlertsSnapshot
import com.oneclick.adminsync.data.model.OltOutageItem
import com.oneclick.adminsync.data.model.OltPortStatusItem
import com.oneclick.adminsync.data.model.OltStatusSnapshot
import com.oneclick.adminsync.data.model.OltUnauthOnuItem
import com.oneclick.adminsync.data.model.OltWeakSignalItem
import java.util.Locale

private val HealthGreen = Color(0xFF059669)
private val HealthRed = Color(0xFFDC2626)
private val HealthAmber = Color(0xFFD97706)
private val HealthCyan = Color(0xFF0284C7)

/**
 * Dedicated "Uplink, PON & Loop Health" screen reading strictly from Firestore `olt_status_v2`
 * (zero OLT/VPS IP exposure). Separated from the OLT & ONUs list so every mobile screen stays
 * uncluttered with generous 16.dp padding and zero text overlap.
 */
fun LazyListScope.oltHealthStatusItems(
    statusSnapshot: OltStatusSnapshot?,
    outageSnapshot: OltOutageAlertsSnapshot? = null,
    allOnus: List<OltOnuItem>,
    isLoading: Boolean,
    isRefreshingOltCommand: Boolean,
    isAutoLinking: Boolean,
    busyCommandKeys: Set<String>,
    onRefreshFirestore: () -> Unit,
    onRefreshOltNow: () -> Unit,
    onAutoLinkCustomers: () -> Unit,
    onBlacklistLoopAlert: (OltLoopAlert) -> Unit,
    onApproveUnauthOnu: (OltUnauthOnuItem) -> Unit,
    onTogglePonClick: (PonToggleTarget) -> Unit
) {
    val devices = statusSnapshot?.devices.orEmpty()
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
    val alarms = statusSnapshot?.alarms.orEmpty()
    val totalUplinks = devices.sumOf { it.uplinkPorts.size }
    val totalPons = devices.sumOf { it.ponPorts.size }
    val hasOutage = outageSnapshot?.hasOutage == true
    val outages = outageSnapshot?.outages.orEmpty()
    val weakSignals = outageSnapshot?.weakSignals.orEmpty()
    val weakCount = outageSnapshot?.resolvedWeakCount ?: 0

    // 1. Clean Header + Summary Strip + Primary Vertical Actions
    item(key = "olt_health_header") {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, HealthCyan.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("olt_health_header_card")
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
                            .background(HealthCyan.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MonitorHeart,
                            contentDescription = "OLT Health",
                            tint = HealthCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Uplink, PON & Loop Health",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusSnapshot?.lastUpdated?.takeIf { it.isNotBlank() }
                                ?.let { "olt_status_v2 • Updated $it" }
                                ?: "Live Firestore telemetry • Zero IP exposure",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onRefreshFirestore,
                        enabled = !isLoading,
                        modifier = Modifier.testTag("olt_health_sync_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Sync status",
                                tint = HealthCyan
                            )
                        }
                    }
                }

                // Compact 4-item telemetry strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HealthStatPill(
                        label = "Cuts",
                        value = if (hasOutage) "${maxOf(1, outages.size)}" else "0",
                        accent = if (hasOutage) HealthRed else HealthGreen,
                        modifier = Modifier.weight(1f)
                    )
                    HealthStatPill(
                        label = "Weak Rx",
                        value = "$weakCount",
                        accent = if (weakCount > 0) HealthAmber else HealthGreen,
                        modifier = Modifier.weight(1f)
                    )
                    HealthStatPill(
                        label = "Loops",
                        value = "${loopAlerts.size}",
                        accent = if (loopAlerts.isNotEmpty()) HealthRed else HealthGreen,
                        modifier = Modifier.weight(1f)
                    )
                    HealthStatPill(
                        label = "Unauth",
                        value = "${unauthOnus.size}",
                        accent = if (unauthOnus.isNotEmpty()) HealthAmber else HealthGreen,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = onRefreshOltNow,
                    enabled = !isRefreshingOltCommand,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HealthCyan,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_health_refresh_now_button")
                ) {
                    if (isRefreshingOltCommand) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sending refresh_olt...", fontWeight = FontWeight.Bold, maxLines = 1)
                    } else {
                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Refresh OLT Now", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }

                OutlinedButton(
                    onClick = onAutoLinkCustomers,
                    enabled = !isAutoLinking,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HealthGreen.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HealthGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_health_auto_link_button")
                ) {
                    if (isAutoLinking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = HealthGreen
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Queuing auto-link...", fontWeight = FontWeight.Bold, maxLines = 1)
                    } else {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Auto-Link Descriptions", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
        }
    }

    // 1b. Red Mass Fiber Cut Alert Card (shown whenever olt_status_v2/OUTAGE_ALERTS hasOutage == true)
    if (hasOutage) {
        item(key = "olt_health_mass_outage") {
            MassFiberCutAlertCard(
                outages = outages,
                lastUpdated = outageSnapshot?.lastUpdated.orEmpty()
            )
        }
    }

    // 1c. Weak Signal Watchlist Card List (olt_status_v2/OUTAGE_ALERTS weakSignalsJson / weakCount)
    if (weakCount > 0 || weakSignals.isNotEmpty()) {
        item(key = "olt_health_weak_signals") {
            WeakSignalWatchlistCard(
                weakCount = weakCount,
                weakSignals = weakSignals,
                lastUpdated = outageSnapshot?.lastUpdated.orEmpty()
            )
        }
    }

    // 2. Loop Detection Banner (clean vertical layout per alert — zero crushing)
    item(key = "olt_health_loops") {
        if (loopAlerts.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = HealthGreen.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, HealthGreen.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("olt_health_no_loops_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = "No loops",
                        tint = HealthGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "No Active Loops",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = HealthGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "All PON rings look clean across OLT-1 & OLT-2.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else {
            HealthLoopAlertsCard(
                alerts = loopAlerts,
                busyCommandKeys = busyCommandKeys,
                onBlacklistAlert = onBlacklistLoopAlert
            )
        }
    }

    // 3. Unauthenticated ONUs Card (Approve & Bind)
    if (unauthOnus.isNotEmpty()) {
        item(key = "olt_health_unauth") {
            HealthUnauthOnusCard(
                unauthOnus = unauthOnus,
                busyCommandKeys = busyCommandKeys,
                onApproveUnauthOnu = onApproveUnauthOnu
            )
        }
    }

    // 4. Uplink GE & PON Port Cards (one spacious card per OLT device)
    if (devices.isEmpty()) {
        item(key = "olt_health_empty_ports") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SettingsEthernet,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "Waiting for OLT Port Telemetry",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap Refresh OLT Now to pull live Uplink GE and PON port readings from olt_status_v2.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        devices.forEachIndexed { idx, device ->
            item(key = "olt_health_device_${device.displayName}_$idx") {
                HealthOltDeviceCard(
                    device = device,
                    busyCommandKeys = busyCommandKeys,
                    onTogglePonClick = onTogglePonClick
                )
            }
        }
    }

    // 5. Filtered OLT Alarms Card (User Login / Logout already stripped in repository)
    if (alarms.isNotEmpty()) {
        item(key = "olt_health_alarms") {
            HealthAlarmsCard(alarms = alarms)
        }
    }
}

@Composable
private fun HealthStatPill(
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
private fun HealthLoopAlertsCard(
    alerts: List<OltLoopAlert>,
    busyCommandKeys: Set<String>,
    onBlacklistAlert: (OltLoopAlert) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HealthRed.copy(alpha = 0.10f),
        border = BorderStroke(1.5.dp, HealthRed),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_health_loop_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "Loop Alert",
                    tint = HealthRed,
                    modifier = Modifier.size(22.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Loop Alerts (${alerts.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = HealthRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Blacklist looping MACs to restore PON stability.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            alerts.forEach { alert ->
                val isBusy = "blacklist_${alert.normalizedMac}" in busyCommandKeys
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, HealthRed.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (alert.hasValidMac) alert.normalizedMac else "Loop Alert",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = HealthRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (alert.portSummary.isNotBlank()) {
                                Surface(
                                    color = HealthRed.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = alert.portSummary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = HealthRed,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        if (alert.reason.isNotBlank()) {
                            Text(
                                text = alert.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { onBlacklistAlert(alert) },
                            enabled = alert.hasValidMac && !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HealthRed,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("olt_health_blacklist_${alert.uniqueKey}")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Blacklist MAC", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthUnauthOnusCard(
    unauthOnus: List<OltUnauthOnuItem>,
    busyCommandKeys: Set<String>,
    onApproveUnauthOnu: (OltUnauthOnuItem) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HealthAmber.copy(alpha = 0.08f),
        border = BorderStroke(1.2.dp, HealthAmber.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_health_unauth_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AddLink,
                    contentDescription = "Unauthenticated ONUs",
                    tint = HealthAmber,
                    modifier = Modifier.size(22.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Unauth ONUs (${unauthOnus.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = HealthAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Approve & bind newly discovered ONUs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            unauthOnus.forEach { unauth ->
                val isBusy = "approve_${unauth.uniqueKey}" in busyCommandKeys
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, HealthAmber.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (unauth.hasValidMac) unauth.normalizedMac else unauth.serialNumber.ifBlank { "New ONU" },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (unauth.portSummary.isNotBlank()) {
                                Surface(
                                    color = HealthCyan.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = unauth.portSummary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = HealthCyan,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        val meta = listOf(unauth.hardwareSummary, unauth.discoveredAt)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { onApproveUnauthOnu(unauth) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HealthGreen,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("olt_health_approve_${unauth.uniqueKey}")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Approve & Bind", fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthOltDeviceCard(
    device: OltDeviceStatus,
    busyCommandKeys: Set<String>,
    onTogglePonClick: (PonToggleTarget) -> Unit
) {
    val deviceColor = if (device.isOnline) HealthGreen else HealthRed
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_health_device_${device.displayName.lowercase(Locale.ROOT)}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(deviceColor)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${device.uplinkPorts.size} Uplink • ${device.ponPorts.size} PON Ports",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = deviceColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = device.overallStatus.ifBlank { if (device.isOnline) "ONLINE" else "CHECK" }
                            .uppercase(Locale.ROOT),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = deviceColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (device.uplinkPorts.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Uplink GE Ports",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    device.uplinkPorts.forEach { port ->
                        HealthPortRow(
                            oltName = device.displayName,
                            port = port,
                            isPon = false,
                            busyCommandKeys = busyCommandKeys,
                            onTogglePonClick = onTogglePonClick
                        )
                    }
                }
            }

            if (device.ponPorts.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "PON Ports",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    device.ponPorts.forEach { port ->
                        HealthPortRow(
                            oltName = device.displayName,
                            port = port,
                            isPon = true,
                            busyCommandKeys = busyCommandKeys,
                            onTogglePonClick = onTogglePonClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthPortRow(
    oltName: String,
    port: OltPortStatusItem,
    isPon: Boolean,
    busyCommandKeys: Set<String>,
    onTogglePonClick: (PonToggleTarget) -> Unit
) {
    val portColor = when {
        port.enabled == false -> HealthRed
        port.isUp -> HealthGreen
        port.isDown -> HealthRed
        else -> HealthAmber
    }
    val portName = port.name.ifBlank { port.portType }
    val nextEnable = !port.isAdminEnabled
    val isToggleBusy = "pon_${oltName}_${portName}" in busyCommandKeys

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = portColor.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, portColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(portColor)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = portName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "SFP Power: ${port.displaySfpPower}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = portColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = port.displayStatus,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = portColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            if (isPon) {
                val actionColor = if (nextEnable) HealthGreen else HealthRed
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
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, actionColor.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = actionColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("olt_health_toggle_${oltName}_${portName}".lowercase(Locale.ROOT))
                ) {
                    if (isToggleBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = actionColor
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = if (nextEnable) "Enable PON" else "Disable PON",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (nextEnable) "Enable $portName" else "Disable $portName",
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
private fun HealthAlarmsCard(alarms: List<OltAlarmItem>) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HealthAmber.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, HealthAmber.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_health_alarms_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = "OLT Alarms",
                    tint = HealthAmber,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "System Alarms (${alarms.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            alarms.take(25).forEach { alarm ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = alarm.message,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOf(alarm.olt, alarm.severity, alarm.timestamp)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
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
}

@Composable
private fun MassFiberCutAlertCard(
    outages: List<OltOutageItem>,
    lastUpdated: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HealthRed.copy(alpha = 0.11f),
        border = BorderStroke(1.5.dp, HealthRed),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_health_mass_outage_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(HealthRed.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Mass Fiber Cut Alert",
                        tint = HealthRed,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "🚨 Mass Fiber Cut Alert",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = HealthRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            val affectedPons = maxOf(1, outages.size)
                            append("$affectedPons PON area${if (affectedPons == 1) "" else "s"} affected")
                            if (lastUpdated.isNotBlank()) {
                                append(" • $lastUpdated")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (outages.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, HealthRed.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Mass outage alert is active in OUTAGE_ALERTS. Dispatch field team to check affected PON feeders.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                outages.forEach { outage ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, HealthRed.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("olt_health_outage_${outage.uniqueKey}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = outage.portLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    color = HealthRed.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = if (outage.totalCount > 0) {
                                            "${outage.offlineCount}/${outage.totalCount} Offline"
                                        } else {
                                            "${outage.offlineCount} Offline"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = HealthRed,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            val meta = listOf(outage.reason, outage.detectedAt)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (outage.descriptions.isNotEmpty()) {
                                HorizontalDivider(
                                    color = HealthRed.copy(alpha = 0.2f),
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                                Text(
                                    text = "Affected Customers (${outage.descriptions.size})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = HealthRed
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    val visible = outage.descriptions.take(12)
                                    visible.forEach { desc ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(HealthRed)
                                            )
                                            Text(
                                                text = desc,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    val extraCount = outage.descriptions.size - visible.size
                                    if (extraCount > 0) {
                                        Text(
                                            text = "+$extraCount more affected subscribers",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeakSignalWatchlistCard(
    weakCount: Int,
    weakSignals: List<OltWeakSignalItem>,
    lastUpdated: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HealthAmber.copy(alpha = 0.08f),
        border = BorderStroke(1.2.dp, HealthAmber.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("olt_health_weak_signal_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(HealthAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.TrendingDown,
                        contentDescription = "Weak Signal Watchlist",
                        tint = HealthAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "📉 Weak Signal Watchlist ($weakCount)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = HealthAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (lastUpdated.isNotBlank()) {
                            "Check weak Rx ONUs before drop • $lastUpdated"
                        } else {
                            "Inspect weak Rx power ONUs before disconnection."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (weakSignals.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, HealthAmber.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "$weakCount ONU${if (weakCount == 1) "" else "s"} reported with weak Rx signal power.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    weakSignals.forEach { item ->
                        val accent = if (item.isCritical) HealthRed else HealthAmber
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("olt_health_weak_item_${item.uniqueKey}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = item.displayDescription,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        color = accent.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "Rx ${item.displayRxPower}",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = accent,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                val portMeta = listOf(item.portSummary, item.status)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • ")
                                if (portMeta.isNotBlank()) {
                                    Text(
                                        text = portMeta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (item.hasValidMac) item.normalizedMac else "MAC: N/A",
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!item.displayTxPower.equals("N/A", ignoreCase = true)) {
                                        Text(
                                            text = "Tx ${item.displayTxPower}",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    }
}

