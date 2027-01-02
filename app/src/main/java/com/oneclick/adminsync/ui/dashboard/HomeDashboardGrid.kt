package com.oneclick.adminsync.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private data class HomeModuleItem(
    val key: String,
    val emoji: String,
    val title: String,
    val subtitle: String,
    val badgeText: String? = null,
    val accentColor: Color,
    val containerColor: Color,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
fun CompactHomeDashboardContent(
    todayTotal: Double,
    monthTotal: Double,
    customersCount: Int,
    logsCount: Int,
    pendingPaymentsCount: Int,
    pendingRequestsCount: Int,
    pendingReferralsCount: Int = 0,
    approvedReferralsCount: Int = 0,
    docsCount: Int,
    activeNoticesCount: Int,
    onOpenPayments: () -> Unit,
    onOpenLiveTest: () -> Unit,
    onOpenDocVault: () -> Unit,
    onOpenMasterLogs: () -> Unit,
    onOpenPushAndPoster: () -> Unit,
    onOpenGateways: () -> Unit,
    onOpenExtraBill: () -> Unit,
    onOpenCustomers: () -> Unit,
    onOpenCreateCustomer: () -> Unit = {},
    onOpenOltMonitor: () -> Unit = {},
    onOpenGenieAcs: () -> Unit = {},
    onOpenOltHealth: () -> Unit = {},
    onOpenSplitterBoxes: () -> Unit = {},
    onOpenNocHealth: () -> Unit = {},
    onOpenBillingLedger: () -> Unit = {},
    onOpenAreaOutages: () -> Unit = {},
    oltTotalCount: Int = 0,
    oltHealthAlertCount: Int = 0,
    splitterBoxesCount: Int = 0,
    activeOutagesCount: Int = 0,
    onOpenRequests: () -> Unit,
    onOpenReferrals: () -> Unit = {},
    onOpenOperatorSettings: () -> Unit = {},
    onCheckUpdate: () -> Unit,
    onTestAlert: () -> Unit,
    isCheckingUpdate: Boolean,
    hasUpdateAvailable: Boolean,
    availableUpdateLabel: String?
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Compact 4-item Top Summary Strip (fits cleanly on a single row)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("home_compact_summary_strip"),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SummaryStripCell(
                    label = "Today",
                    value = "₹${String.format(Locale.US, "%,.0f", todayTotal)}",
                    valueColor = MaterialTheme.colorScheme.primary,
                    onClick = onOpenPayments,
                    modifier = Modifier.weight(1f)
                )
                VerticalStripDivider()
                SummaryStripCell(
                    label = "Month",
                    value = "₹${String.format(Locale.US, "%,.0f", monthTotal)}",
                    valueColor = Color(0xFF059669),
                    onClick = onOpenPayments,
                    modifier = Modifier.weight(1f)
                )
                VerticalStripDivider()
                SummaryStripCell(
                    label = "Customers",
                    value = "$customersCount",
                    valueColor = MaterialTheme.colorScheme.secondary,
                    onClick = onOpenCustomers,
                    modifier = Modifier.weight(0.85f)
                )
                VerticalStripDivider()
                SummaryStripCell(
                    label = "Logs",
                    value = if (logsCount > 999) "999+" else "$logsCount",
                    valueColor = MaterialTheme.colorScheme.tertiary,
                    onClick = onOpenMasterLogs,
                    modifier = Modifier.weight(0.75f)
                )
            }
        }

        // Optional slim Requests alert chip if any support ticket or request is pending
        if (pendingRequestsCount > 0) {
            Surface(
                onClick = onOpenRequests,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("home_pending_requests_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SupportAgent,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "$pendingRequestsCount Pending Requests & Tickets",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "Open →",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Dedicated "🎁 Referral Rewards (+1 Month FREE)" Live Approval Counter Banner
        val refAccent = Color(0xFFDB2777)
        val hasPendingRef = pendingReferralsCount > 0
        Surface(
            onClick = onOpenReferrals,
            shape = RoundedCornerShape(14.dp),
            color = if (hasPendingRef) refAccent.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (hasPendingRef) refAccent.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .testTag("home_referral_rewards_counter")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(refAccent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "🎁", fontSize = 18.sp)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "🎁 Referral Rewards (+1 Month FREE)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Pending: $pendingReferralsCount  •  Approved: $approvedReferralsCount",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasPendingRef) refAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = if (hasPendingRef) refAccent else Color(0xFF059669),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = if (hasPendingRef) "$pendingReferralsCount Pending →" else "Open →",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Prominent "Create Customer ID (By Admin)" Card
        val createAccent = Color(0xFF059669)
        Surface(
            onClick = onOpenCreateCustomer,
            shape = RoundedCornerShape(14.dp),
            color = createAccent.copy(alpha = 0.12f),
            border = BorderStroke(1.2.dp, createAccent.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 60.dp)
                .testTag("home_card_create_customer_id")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(createAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PersonAdd,
                            contentDescription = "Create Customer ID",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Create Customer ID",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "By Admin • Paid Collection + Instant A4 PDF Receipt",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF047857),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = createAccent,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "+ Create →",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Prominent "💰 Cash Collection, Pending Ledger & Auto-Updating Invoice" Card
        val ledgerAccent = Color(0xFF0D9488)
        Surface(
            onClick = onOpenBillingLedger,
            shape = RoundedCornerShape(14.dp),
            color = ledgerAccent.copy(alpha = 0.12f),
            border = BorderStroke(1.2.dp, ledgerAccent.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 60.dp)
                .testTag("home_card_billing_ledger")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ledgerAccent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                            contentDescription = "Cash Collection & Ledger",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "💰 Cash Collection & Pending Ledger",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Unique Invoice Seq • Base + Extra Months • In-Place Pay",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0F766E),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = ledgerAccent,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "Open →",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Primary 2x2 Dedicated Screens Grid (Clean Mobile Layout — Zero Overlap)
        val primaryModules = listOf(
            HomeModuleItem(
                key = "primary_customers",
                emoji = "👥",
                title = "Customers",
                subtitle = "Recharges, Leads & Profiles",
                badgeText = if (customersCount > 0) "$customersCount" else null,
                accentColor = Color(0xFFDB2777),
                containerColor = Color(0xFFDB2777).copy(alpha = 0.14f),
                testTag = "home_card_customers_primary",
                onClick = onOpenCustomers
            ),
            HomeModuleItem(
                key = "primary_olt_onus_v2",
                emoji = "📡",
                title = if (oltTotalCount > 0) "OLT & ONUs ($oltTotalCount)" else "OLT & ONUs",
                subtitle = "olt_onus_v2 • Signal & MAC",
                accentColor = Color(0xFF0284C7),
                containerColor = Color(0xFF0284C7).copy(alpha = 0.14f),
                testTag = "home_card_live_olt_monitor",
                onClick = onOpenOltMonitor
            ),
            HomeModuleItem(
                key = "primary_genieacs",
                emoji = "⚙️",
                title = "Router Auto-Config",
                subtitle = "GenieACS • PPPoE & Wi-Fi",
                accentColor = Color(0xFF4F46E5),
                containerColor = Color(0xFF4F46E5).copy(alpha = 0.14f),
                testTag = "home_card_genieacs",
                onClick = onOpenGenieAcs
            ),
            HomeModuleItem(
                key = "primary_olt_health",
                emoji = "🩺",
                title = "Uplink & Loop",
                subtitle = "PON Toggle & Unauth ONUs",
                badgeText = if (oltHealthAlertCount > 0) "$oltHealthAlertCount" else null,
                accentColor = if (oltHealthAlertCount > 0) Color(0xFFDC2626) else Color(0xFF059669),
                containerColor = (if (oltHealthAlertCount > 0) Color(0xFFDC2626) else Color(0xFF059669)).copy(alpha = 0.14f),
                testTag = "home_card_olt_health",
                onClick = onOpenOltHealth
            )
        )

        Text(
            text = "Operations",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            primaryModules.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { item ->
                        PrimaryModuleTile(
                            item = item,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Dedicated "Splitter / FAT Boxes" Operations Card
        val fatAccent = Color(0xFF0D9488)
        Surface(
            onClick = onOpenSplitterBoxes,
            shape = RoundedCornerShape(14.dp),
            color = fatAccent.copy(alpha = 0.11f),
            border = BorderStroke(1.dp, fatAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 60.dp)
                .testTag("home_card_splitter_boxes")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(fatAccent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Hub,
                            contentDescription = "Splitter / FAT Boxes",
                            tint = fatAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (splitterBoxesCount > 0) "Splitter / FAT Boxes ($splitterBoxesCount)" else "Splitter / FAT Boxes",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "1:8 / 1:16 Ports • Pole Maps & Live Rx Status",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = fatAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = fatAccent,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "Open →",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Dedicated "🛡️ NOC Health & Error Logs" Operations Card
        val nocAccent = Color(0xFF4F46E5)
        Surface(
            onClick = onOpenNocHealth,
            shape = RoundedCornerShape(14.dp),
            color = nocAccent.copy(alpha = 0.11f),
            border = BorderStroke(1.dp, nocAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 60.dp)
                .testTag("home_card_noc_health")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(nocAccent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "NOC Health & Error Logs",
                            tint = nocAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "🛡️ NOC Health & Error Logs",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Background Workers • Failed Commands & 1-Tap Retry",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = nocAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = nocAccent,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "Open →",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Dedicated "📡 Area Fiber Outage & Maintenance Broadcast" Operations Card
        val outageAccent = Color(0xFFDC2626)
        Surface(
            onClick = onOpenAreaOutages,
            shape = RoundedCornerShape(14.dp),
            color = outageAccent.copy(alpha = 0.11f),
            border = BorderStroke(1.dp, outageAccent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 60.dp)
                .testTag("home_card_area_outages")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(outageAccent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Area Outages",
                            tint = outageAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (activeOutagesCount > 0) "📡 Area Outages Active ($activeOutagesCount)" else "📡 Area Outage & Maintenance",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Live Warning Banner • Vitthalwadi, Camp 1-5, Kalyan East",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = outageAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = outageAccent,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = if (activeOutagesCount > 0) "$activeOutagesCount Active →" else "Open →",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Text(
            text = "Billing & Admin",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp)
        )

        // Secondary 2-column grid of operator tools
        val modules = listOf(
            HomeModuleItem(
                key = "payments",
                emoji = "💳",
                title = "Payments",
                subtitle = "Paid, In Process, Not Processed & Failed",
                badgeText = if (pendingPaymentsCount > 0) "$pendingPaymentsCount" else null,
                accentColor = Color(0xFF2563EB),
                containerColor = Color(0xFF2563EB).copy(alpha = 0.13f),
                testTag = "home_card_payments",
                onClick = onOpenPayments
            ),
            HomeModuleItem(
                key = "live_test",
                emoji = "🧪",
                title = "₹10 Live Test",
                subtitle = "Test Gateway & Real Bill",
                accentColor = Color(0xFF7C3AED),
                containerColor = Color(0xFF7C3AED).copy(alpha = 0.13f),
                testTag = "home_card_live_test",
                onClick = onOpenLiveTest
            ),
            HomeModuleItem(
                key = "doc_vault",
                emoji = "📁",
                title = "Doc Vault",
                subtitle = "Aadhaar, PAN & Customer Docs",
                badgeText = if (docsCount > 0) "$docsCount" else null,
                accentColor = Color(0xFF0284C7),
                containerColor = Color(0xFF0284C7).copy(alpha = 0.13f),
                testTag = "home_card_doc_vault",
                onClick = onOpenDocVault
            ),
            HomeModuleItem(
                key = "master_logs",
                emoji = "📜",
                title = "Master Logs",
                subtitle = "All Bookings, Renewals & Typing",
                badgeText = if (logsCount > 0) (if (logsCount > 99) "99+" else "$logsCount") else null,
                accentColor = Color(0xFF059669),
                containerColor = Color(0xFF059669).copy(alpha = 0.13f),
                testTag = "home_card_master_logs",
                onClick = onOpenMasterLogs
            ),
            HomeModuleItem(
                key = "push_poster",
                emoji = "📢",
                title = "Push & Poster",
                subtitle = "Send Alert, File/APK & Banner",
                badgeText = if (activeNoticesCount > 0) "$activeNoticesCount" else null,
                accentColor = Color(0xFFEA580C),
                containerColor = Color(0xFFEA580C).copy(alpha = 0.13f),
                testTag = "home_card_push_poster",
                onClick = onOpenPushAndPoster
            ),
            HomeModuleItem(
                key = "gateways",
                emoji = "⚙️",
                title = "Gateways",
                subtitle = "PayU, Razorpay, Easebuzz & Modes",
                accentColor = Color(0xFF475569),
                containerColor = Color(0xFF475569).copy(alpha = 0.14f),
                testTag = "home_card_gateways",
                onClick = onOpenGateways
            ),
            HomeModuleItem(
                key = "extra_bill",
                emoji = "🧾",
                title = "Extra Bill",
                subtitle = "Create Custom A4 Invoice",
                accentColor = Color(0xFF0D9488),
                containerColor = Color(0xFF0D9488).copy(alpha = 0.13f),
                testTag = "home_card_extra_bill",
                onClick = onOpenExtraBill
            ),
            HomeModuleItem(
                key = "requests",
                emoji = "🎫",
                title = "Requests",
                subtitle = "Support & Service Tickets",
                badgeText = if (pendingRequestsCount > 0) "$pendingRequestsCount" else null,
                accentColor = Color(0xFFDB2777),
                containerColor = Color(0xFFDB2777).copy(alpha = 0.13f),
                testTag = "home_card_requests",
                onClick = onOpenRequests
            )
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            modules.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { item ->
                        HomeModuleCard(
                            item = item,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Text(
            text = "Tools & Network",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp)
        )

        UlkaTvDiagnosticsCard()

        // Compact Utility Action Row (Check Update + Test Alert)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onCheckUpdate,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("home_check_update_button")
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (hasUpdateAvailable) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when {
                        hasUpdateAvailable -> "Update ${availableUpdateLabel.orEmpty()}"
                        isCheckingUpdate -> "Checking..."
                        else -> "Check Update"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onTestAlert,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("home_test_alert_button")
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Test Alert",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Operator Settings button (Password-protected Reset Data utility & account overview)
        OutlinedButton(
            onClick = onOpenOperatorSettings,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("home_operator_settings_button")
        ) {
            Icon(
                imageVector = Icons.Default.AdminPanelSettings,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Operator Settings & Reset Utility",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryStripCell(
    label: String,
    value: String,
    valueColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VerticalStripDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    )
}

@Composable
private fun PrimaryModuleTile(
    item: HomeModuleItem,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = item.onClick,
        modifier = modifier
            .defaultMinSize(minHeight = 112.dp)
            .testTag(item.testTag),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, item.accentColor.copy(alpha = 0.34f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(item.containerColor),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = item.emoji, fontSize = 20.sp)
                }
                if (!item.badgeText.isNullOrBlank()) {
                    Surface(
                        color = item.accentColor,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = item.badgeText,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeModuleCard(
    item: HomeModuleItem,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = item.onClick,
        modifier = modifier
            .defaultMinSize(minHeight = 76.dp)
            .testTag(item.testTag),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, item.accentColor.copy(alpha = 0.24f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(item.containerColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.emoji,
                    fontSize = 18.sp
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.title,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!item.badgeText.isNullOrBlank()) {
                        Surface(
                            color = item.accentColor,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = item.badgeText,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = item.subtitle,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    lineHeight = 12.5.sp,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
