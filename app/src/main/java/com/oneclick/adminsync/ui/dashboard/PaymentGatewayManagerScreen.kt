package com.oneclick.adminsync.ui.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.PaymentGatewayKey
import com.oneclick.adminsync.data.model.PaymentGatewaysConfig
import com.oneclick.adminsync.data.model.PaymentModeKey
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentGatewayManagerScreen(
    config: PaymentGatewaysConfig,
    isSynced: Boolean,
    updatingKeys: Set<String>,
    onBack: () -> Unit,
    onHome: () -> Unit = onBack,
    onToggleGateway: (PaymentGatewayKey, Boolean) -> Unit,
    onToggleMode: (PaymentGatewayKey, PaymentModeKey, Boolean) -> Unit,
    onSetAllModes: (PaymentGatewayKey, Boolean) -> Unit
) {
    BackHandler { onBack() }

    // Default to expanding the first card (PayU) for immediate discoverability
    var expandedGateways by remember {
        mutableStateOf(setOf(PaymentGatewayKey.PAYU))
    }

    val updatedLabel = remember(config.updatedAt) {
        config.updatedAt?.toDate()?.let { date ->
            "Last synced " + SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(date)
        } ?: "Connected to (default) DB"
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "gateway_manager_back_button"
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Gateways & Modes",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isSynced) Color(0xFF10B981) else Color(0xFFF59E0B))
                            )
                            Text(
                                text = if (isSynced) "Real-Time Synced" else "Connecting...",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    com.oneclick.adminsync.ui.components.TopRightHomeButton(
                        onClick = onHome,
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "gateway_manager_home_button"
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Summary Header Strip
            item(key = "summary_strip") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GatewaySummaryPill(
                                label = "Gateways ON",
                                value = "${config.enabledCount} / ${PaymentGatewayKey.entries.size}",
                                accent = Color(0xFF10B981),
                                modifier = Modifier.weight(1f)
                            )
                            GatewaySummaryPill(
                                label = "Modes Live",
                                value = "${config.totalLiveModesCount} / ${PaymentGatewayKey.entries.size * PaymentModeKey.entries.size}",
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Updates Website & OneClick Fiber App immediately",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = updatedLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Expand/Collapse All Helper Row
            item(key = "expand_controls") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${PaymentGatewayKey.entries.size} Payment Gateways (Tap to expand modes)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            expandedGateways = if (expandedGateways.size == PaymentGatewayKey.entries.size) {
                                emptySet()
                            } else {
                                PaymentGatewayKey.entries.toSet()
                            }
                        },
                        modifier = Modifier.testTag("toggle_expand_all_gateways")
                    ) {
                        Text(
                            text = if (expandedGateways.size == PaymentGatewayKey.entries.size) "Collapse All" else "Expand All",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Expandable Gateway Cards
            items(PaymentGatewayKey.entries, key = { it.docKey }) { gateway ->
                val isExpanded = expandedGateways.contains(gateway)
                val masterEnabled = config.isEnabled(gateway)
                val modesState = config.modesFor(gateway)
                val isMasterUpdating = updatingKeys.contains(gateway.docKey)

                ExpandableGatewayCard(
                    gateway = gateway,
                    masterEnabled = masterEnabled,
                    modesState = modesState,
                    isExpanded = isExpanded,
                    isMasterUpdating = isMasterUpdating,
                    updatingKeys = updatingKeys,
                    onToggleExpand = {
                        expandedGateways = if (isExpanded) {
                            expandedGateways - gateway
                        } else {
                            expandedGateways + gateway
                        }
                    },
                    onToggleMaster = { enabled -> onToggleGateway(gateway, enabled) },
                    onToggleMode = { mode, enabled -> onToggleMode(gateway, mode, enabled) },
                    onSetAllModes = { enabled -> onSetAllModes(gateway, enabled) }
                )
            }
        }
    }
}

@Composable
private fun GatewaySummaryPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = value,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accent
            )
        }
    }
}

@Composable
private fun ExpandableGatewayCard(
    gateway: PaymentGatewayKey,
    masterEnabled: Boolean,
    modesState: com.oneclick.adminsync.data.model.GatewayModesState,
    isExpanded: Boolean,
    isMasterUpdating: Boolean,
    updatingKeys: Set<String>,
    onToggleExpand: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onToggleMode: (PaymentModeKey, Boolean) -> Unit,
    onSetAllModes: (Boolean) -> Unit
) {
    val icon: ImageVector
    val accent: Color
    when (gateway) {
        PaymentGatewayKey.PAYU -> {
            icon = Icons.Default.CreditCard
            accent = Color(0xFF10B981)
        }
        PaymentGatewayKey.PAYTM -> {
            icon = Icons.Default.AccountBalanceWallet
            accent = Color(0xFF38BDF8)
        }
        PaymentGatewayKey.ZAAKPAY -> {
            icon = Icons.Default.HourglassTop
            accent = Color(0xFFF59E0B)
        }
        PaymentGatewayKey.EASEBUZZ -> {
            icon = Icons.Default.QrCode2
            accent = Color(0xFF818CF8)
        }
        PaymentGatewayKey.RAZORPAY -> {
            icon = Icons.Default.Payments
            accent = Color(0xFF0EA5E9)
        }
    }

    val borderColor by animateColorAsState(
        targetValue = if (masterEnabled) accent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
        label = "gw_card_border"
    )
    val enabledModesCount = modesState.enabledModeCount

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gateway_card_${gateway.docKey}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isExpanded) 4.dp else 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Card Header (Tap to Expand/Collapse + Master Switch)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = if (masterEnabled) 0.18f else 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (masterEnabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = gateway.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (gateway.reviewBadge != null) {
                            Surface(
                                color = Color(0xFFF59E0B).copy(alpha = 0.20f),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(0.5.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = gateway.reviewBadge,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFBBF24),
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (masterEnabled) "GATEWAY ON" else "ALL HIDE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (masterEnabled) Color(0xFF34D399) else Color(0xFFF87171)
                        )
                        Text(
                            text = "• " + if (masterEnabled) "$enabledModesCount/5 modes live" else "0/5 live ($enabledModesCount saved)",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                if (isMasterUpdating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = accent
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Switch(
                    checked = masterEnabled,
                    onCheckedChange = onToggleMaster,
                    enabled = !isMasterUpdating,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF10B981),
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier
                        .semantics {
                            contentDescription = "${gateway.displayName} master switch. Currently ${if (masterEnabled) "Gateway ON" else "All Hide"}."
                        }
                        .testTag(gateway.testTag)
                )

                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse modes" else "Expand modes",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(22.dp)
                )
            }

            // Expandable Body with 5 Individual Payment Mode Switches
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                        .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    if (!masterEnabled) {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Master Switch is OFF (All Hide). Modes below stay saved and go live once you turn ${gateway.displayName} ON.",
                                    fontSize = 11.sp,
                                    color = Color(0xFFFDE68A),
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }

                    // Mode header + quick All ON / All OFF actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Individual Payment Modes (5)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { onSetAllModes(true) },
                                enabled = !updatingKeys.contains("${gateway.docKey}_all"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("gateway_${gateway.docKey}_all_on")
                            ) {
                                Text("All ON", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF34D399))
                            }
                            TextButton(
                                onClick = { onSetAllModes(false) },
                                enabled = !updatingKeys.contains("${gateway.docKey}_all"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("gateway_${gateway.docKey}_all_off")
                            ) {
                                Text("All OFF", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF87171))
                            }
                        }
                    }

                    PaymentModeKey.entries.forEach { mode ->
                        val isModeOn = modesState.isModeEnabled(mode)
                        val isModeUpdating = updatingKeys.contains("${gateway.docKey}.${mode.docKey}")
                        PaymentModeRow(
                            gateway = gateway,
                            mode = mode,
                            masterEnabled = masterEnabled,
                            modeEnabled = isModeOn,
                            isUpdating = isModeUpdating,
                            onToggle = { newVal -> onToggleMode(mode, newVal) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentModeRow(
    gateway: PaymentGatewayKey,
    mode: PaymentModeKey,
    masterEnabled: Boolean,
    modeEnabled: Boolean,
    isUpdating: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val modeIcon: ImageVector = when (mode) {
        PaymentModeKey.UPI -> Icons.Default.QrCode2
        PaymentModeKey.DEBIT_CARD -> Icons.Default.CreditCard
        PaymentModeKey.CREDIT_CARD -> Icons.Default.Payment
        PaymentModeKey.NET_BANKING -> Icons.Default.AccountBalance
        PaymentModeKey.PAY_LATER -> Icons.Default.Schedule
    }

    val effectivelyLive = masterEnabled && modeEnabled
    val statusText = when {
        effectivelyLive -> "LIVE"
        modeEnabled && !masterEnabled -> "SAVED (MASTER OFF)"
        else -> "HIDDEN"
    }
    val statusColor = when {
        effectivelyLive -> Color(0xFF34D399)
        modeEnabled && !masterEnabled -> Color(0xFFFBBF24)
        else -> Color(0xFFF87171)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = !isUpdating) { onToggle(!modeEnabled) },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (effectivelyLive) Color(0xFF10B981).copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = modeIcon,
                contentDescription = null,
                tint = if (effectivelyLive) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mode.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (modeEnabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = statusText,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                    Text(
                        text = "• ${mode.subtitle}",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isUpdating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Switch(
                checked = modeEnabled,
                onCheckedChange = onToggle,
                enabled = !isUpdating,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = if (masterEnabled) Color(0xFF10B981) else Color(0xFFF59E0B),
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.testTag("mode_switch_${gateway.docKey}_${mode.docKey}")
            )
        }
    }
}
