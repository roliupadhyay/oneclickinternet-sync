package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.ReferralRewardItem
import java.text.SimpleDateFormat
import java.util.Locale

fun LazyListScope.referralRewardsItems(
    referrals: List<ReferralRewardItem>,
    searchQuery: String,
    referralFilter: String,
    busyReferralIds: Set<String>,
    onFilterChange: (String) -> Unit,
    onRequestApprove: (ReferralRewardItem) -> Unit,
    onRequestReject: (ReferralRewardItem) -> Unit,
    onDeleteReferral: ((ReferralRewardItem) -> Unit)? = null
) {
    val pendingCount = referrals.count { it.isPending }
    val approvedCount = referrals.count { it.isApproved }
    val freeMonthsGranted = referrals.filter { it.isApproved }.sumOf { it.rewardMonths.coerceAtLeast(1) }

    // 2x2 Approval Counter KPI Grid
    item(key = "ref_summary_cards") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Pending Approval",
                    value = "$pendingCount",
                    icon = Icons.Default.CardGiftcard,
                    containerColor = if (pendingCount > 0) {
                        Color(0xFFDB2777).copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (pendingCount > 0) Color(0xFFBE185D) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("referral_pending_counter_card")
                )
                SummaryCard(
                    title = "Approved (+1 Mo)",
                    value = "$approvedCount",
                    icon = Icons.Default.Verified,
                    containerColor = Color(0xFF10B981).copy(alpha = 0.16f),
                    contentColor = Color(0xFF047857),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("referral_approved_counter_card")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Free Months Given",
                    value = "${freeMonthsGranted} Mo",
                    icon = Icons.Default.Celebration,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Total Referrals",
                    value = "${referrals.size}",
                    icon = Icons.Default.Groups,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Filter chips
    item(key = "ref_filters") {
        val filters = listOf("All", "Pending", "Approved", "Rejected")
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filters, key = { it }) { tab ->
                val isSelected = referralFilter == tab
                val count = when (tab) {
                    "Pending" -> pendingCount
                    "Approved" -> approvedCount
                    "Rejected" -> referrals.count { it.isRejected }
                    else -> referrals.size
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { onFilterChange(tab) },
                    label = {
                        Text(
                            text = "$tab ($count)",
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.testTag("ref_filter_${tab.lowercase(Locale.ROOT)}"),
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null
                )
            }
        }
    }

    val filtered = referrals.filter { ref ->
        val matchesSearch = searchQuery.isBlank() ||
            ref.referralCode.contains(searchQuery, ignoreCase = true) ||
            ref.referrerName.contains(searchQuery, ignoreCase = true) ||
            ref.referrerUserId.contains(searchQuery, ignoreCase = true) ||
            ref.referrerMobile.contains(searchQuery, ignoreCase = true) ||
            ref.referredName.contains(searchQuery, ignoreCase = true) ||
            ref.referredUserId.contains(searchQuery, ignoreCase = true) ||
            ref.referredMobile.contains(searchQuery, ignoreCase = true) ||
            ref.planName.contains(searchQuery, ignoreCase = true)

        val matchesFilter = when (referralFilter) {
            "Pending" -> ref.isPending
            "Approved" -> ref.isApproved
            "Rejected" -> ref.isRejected
            else -> true
        }
        matchesSearch && matchesFilter
    }.sortedWith(
        compareByDescending<ReferralRewardItem> { it.isPending }
            .thenByDescending { it.timestamp.seconds }
            .thenByDescending { it.timestamp.nanoseconds }
    )

    item(key = "ref_list_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "🎁 Referral Rewards (${filtered.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFFDB2777))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "referrals • 0-sec sync",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFDB2777),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (filtered.isEmpty()) {
        item(key = "ref_empty") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CardGiftcard,
                        contentDescription = null,
                        modifier = Modifier.size(42.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Text(
                        text = if (referrals.isEmpty()) {
                            "No Refer & Earn entries yet"
                        } else {
                            "No matching referral rewards"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Customer referrals from OnClickNetWebsite & OneClick Fiber App appear here in 0 seconds for +1 Month FREE approval.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        items(filtered, key = { "referral_${it.id}" }) { item ->
            ReferralRewardCard(
                referral = item,
                isBusy = item.id in busyReferralIds,
                onApprove = { onRequestApprove(item) },
                onReject = { onRequestReject(item) },
                onDelete = if (onDeleteReferral != null) ({ onDeleteReferral(item) }) else null
            )
        }
    }
}

@Composable
private fun ReferralRewardCard(
    referral: ReferralRewardItem,
    isBusy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(referral.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    val (statusLabel, statusBg, statusFg) = when {
        referral.isApproved -> Triple("APPROVED • +1 MO FREE", Color(0xFF064E3B), Color(0xFF34D399))
        referral.isRejected -> Triple("REJECTED", Color(0xFF7F1D1D), Color(0xFFFCA5A5))
        else -> Triple("PENDING APPROVAL", Color(0xFF451A03), Color(0xFFFBBF24))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("referral_card_${referral.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = if (referral.isPending) {
            BorderStroke(1.dp, Color(0xFFDB2777).copy(alpha = 0.4f))
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top badges row: Dynamic Referral Code + Source + Status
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
                    Surface(
                        color = Color(0xFFDB2777).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString(referral.displayCode))
                                Toast.makeText(
                                    context,
                                    "Copied referral code: ${referral.displayCode}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = referral.displayCode,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFFBE185D),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy referral code",
                                tint = Color(0xFFBE185D),
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    Surface(
                        color = if (referral.isFiberApp) Color(0xFF431407) else Color(0xFF1E3A8A),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = referral.sourceBadge,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (referral.isFiberApp) Color(0xFFFB923C) else Color(0xFF93C5FD),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = statusBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = statusLabel,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("delete_referral_${referral.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete referral permanently",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Referrer & Referred Party Details
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Referrer (Gets ${referral.displayRewardBadge})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = referral.displayReferrer,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (referral.referrerMobile.isNotBlank()) {
                                Text(
                                    text = "Mobile: ${referral.referrerMobile}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            color = Color(0xFF10B981).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "🎁 ${referral.displayRewardBadge}",
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF059669)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Referred Customer (Used Code)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = referral.displayReferred,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (referral.planName.isNotBlank()) {
                            Text(
                                text = "Plan: ${referral.planName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (referral.newExpiryDate.isNotBlank()) {
                        Surface(
                            color = Color(0xFF10B981).copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val expText = if (referral.previousExpiryDate.isNotBlank()) {
                                "Expiry Extended: ${referral.previousExpiryDate} → ${referral.newExpiryDate}"
                            } else {
                                "Expiry Extended To: ${referral.newExpiryDate}"
                            }
                            Text(
                                text = expText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF059669)
                            )
                        }
                    }

                    if (referral.notes.isNotBlank()) {
                        Text(
                            text = "Note: ${referral.notes}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Footer: Timestamp + Approve/Reject Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                if (!referral.isPending && referral.approvedBy.isNotBlank()) {
                    Text(
                        text = "By ${referral.approvedBy}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (referral.isPending) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onReject,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(0.8f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("reject_referral_button_${referral.id}")
                    ) {
                        Text("Reject", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                    Button(
                        onClick = onApprove,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF059669),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("approve_referral_button_${referral.id}")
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
                            Text(
                                text = "🎁 Approve (+1 Month FREE)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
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
fun ApproveReferralRewardDialog(
    referral: ReferralRewardItem,
    isProcessing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (applyBonusToCustomer: Boolean, note: String) -> Unit
) {
    var applyBonus by remember(referral.id) { mutableStateOf(true) }
    var noteText by remember(referral.id) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        modifier = Modifier.testTag("approve_referral_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.CardGiftcard,
                contentDescription = null,
                tint = Color(0xFF059669),
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "🎁 Approve +1 Month FREE?",
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Code: ${referral.displayCode}\n" +
                        "Referrer: ${referral.displayReferrer}\n" +
                        "Referred: ${referral.displayReferred}",
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 18.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isProcessing) { applyBonus = !applyBonus }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = applyBonus,
                        onCheckedChange = { if (!isProcessing) applyBonus = it }
                    )
                    Text(
                        text = "Auto-extend referrer's expiry date (+1 Month FREE) in customers DB",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Approval Note (Optional)") },
                    placeholder = { Text("e.g., Installation verified & credited") },
                    singleLine = true,
                    enabled = !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("approve_referral_note_input")
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isProcessing,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(applyBonus, noteText) },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF059669),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_approve_referral_button")
            ) {
                Text(
                    text = if (isProcessing) "Approving..." else "Approve +1 Month",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
fun RejectReferralRewardDialog(
    referral: ReferralRewardItem,
    isProcessing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (reason: String) -> Unit
) {
    var reasonText by remember(referral.id) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        modifier = Modifier.testTag("reject_referral_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.Cancel,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Reject Referral Reward?",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Code ${referral.displayCode} (${referral.displayReferrer} → ${referral.displayReferred})",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it },
                    label = { Text("Reason (Optional)") },
                    placeholder = { Text("e.g., Duplicate mobile or unpaid booking") },
                    singleLine = true,
                    enabled = !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reject_referral_reason_input")
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isProcessing,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reasonText) },
                enabled = !isProcessing,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_reject_referral_button")
            ) {
                Text(
                    text = if (isProcessing) "Rejecting..." else "Confirm Reject",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
