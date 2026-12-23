package com.example.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.model.PaymentGatewayKey
import com.example.data.model.PaymentGatewaysConfig
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun PaymentGatewaysCard(
    config: PaymentGatewaysConfig,
    isSynced: Boolean,
    updatingKeys: Set<PaymentGatewayKey>,
    onToggleGateway: (PaymentGatewayKey, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeCount = config.enabledCount
    val updatedLabel = config.updatedAt?.toDate()?.let { date ->
        "Updated " + SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(date)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("payment_gateways_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "💳 Payment Gateway Hide / Unhide",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSynced) MaterialTheme.colorScheme.tertiary
                                    else MaterialTheme.colorScheme.secondary
                                )
                        )
                        Text(
                            text = "Syncs Website & Fiber App instantly",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = if (activeCount > 0)
                        MaterialTheme.colorScheme.tertiaryContainer
                    else
                        MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "$activeCount/4 Live",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (activeCount > 0)
                            MaterialTheme.colorScheme.onTertiaryContainer
                        else
                            MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // 4 Instant Gateway Switches
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaymentGatewayKey.entries.forEach { gateway ->
                    GatewaySwitchRow(
                        gateway = gateway,
                        enabled = config.isEnabled(gateway),
                        isUpdating = updatingKeys.contains(gateway),
                        onToggle = { newValue -> onToggleGateway(gateway, newValue) }
                    )
                }
            }

            // Footer metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "app_config/payment_gateways",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (updatedLabel != null) {
                    Text(
                        text = updatedLabel,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun GatewaySwitchRow(
    gateway: PaymentGatewayKey,
    enabled: Boolean,
    isUpdating: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val icon: ImageVector
    val accentColor: Color
    when (gateway) {
        PaymentGatewayKey.PAYU -> {
            icon = Icons.Default.CreditCard
            accentColor = Color(0xFF10B981)
        }
        PaymentGatewayKey.PAYTM -> {
            icon = Icons.Default.AccountBalanceWallet
            accentColor = Color(0xFF38BDF8)
        }
        PaymentGatewayKey.ZAAKPAY -> {
            icon = Icons.Default.HourglassTop
            accentColor = Color(0xFFF59E0B)
        }
        PaymentGatewayKey.EASEBUZZ -> {
            icon = Icons.Default.QrCode2
            accentColor = Color(0xFF818CF8)
        }
    }

    val containerBg by animateColorAsState(
        targetValue = if (enabled)
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        else
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
        label = "gateway_row_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (enabled)
            accentColor.copy(alpha = 0.40f)
        else
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        label = "gateway_row_border"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(enabled = !isUpdating) { onToggle(!enabled) }
            .semantics {
                contentDescription = "${gateway.displayName} is ${if (enabled) "visible" else "hidden"}. Tap to toggle."
            },
        color = containerBg,
        shape = RoundedCornerShape(13.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentColor.copy(alpha = if (enabled) 0.18f else 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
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
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (enabled)
                            MaterialTheme.colorScheme.onSurface
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (gateway.reviewBadge != null) {
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.20f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.5.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = gateway.reviewBadge,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFBBF24),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(1.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (enabled) "LIVE" else "HIDDEN",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) Color(0xFF34D399) else Color(0xFFF87171)
                    )
                    Text(
                        text = "• ${gateway.subtitle}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isUpdating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = accentColor
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            Switch(
                checked = enabled,
                onCheckedChange = { newVal -> onToggle(newVal) },
                enabled = !isUpdating,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Color(0xFF10B981),
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.testTag(gateway.testTag)
            )
        }
    }
}
