package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import java.text.SimpleDateFormat
import java.util.Locale

fun LazyListScope.allCustomersAndEntriesItems(
    entries: List<UnifiedCustomerEntry>,
    searchQuery: String,
    entryFilter: String,
    onFilterChange: (String) -> Unit,
    onOpenProfile: (UnifiedCustomerEntry) -> Unit = {},
    onAssignTechnician: (UnifiedCustomerEntry) -> Unit = {},
    onOpenOtpVerify: (UnifiedCustomerEntry) -> Unit = {},
    onDeleteLead: (UnifiedCustomerEntry) -> Unit = {},
    onOpenOntProvisioning: (UnifiedCustomerEntry) -> Unit = {}
) {
    val websiteCount = entries.count { !it.isFiberApp }
    val appCount = entries.count { it.isFiberApp }
    val partialCount = entries.count { it.collection == "partial_leads" }

    // 2x2 summary grid
    item(key = "cust_summary") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Total Entries",
                    value = "${entries.size}",
                    icon = Icons.Default.People,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Partial Leads",
                    value = "$partialCount",
                    icon = Icons.Default.Bolt,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Website",
                    value = "$websiteCount",
                    icon = Icons.Default.Language,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Fiber App",
                    value = "$appCount",
                    icon = Icons.Default.PhoneAndroid,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Filter chips
    item(key = "cust_filters") {
        val filters = listOf(
            "All",
            "Website",
            "Fiber App",
            "Bookings",
            "Customers",
            "Partial Leads",
            "Paid",
            "Pending"
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filters, key = { it }) { tab ->
                val isSelected = entryFilter == tab
                FilterChip(
                    selected = isSelected,
                    onClick = { onFilterChange(tab) },
                    label = {
                        Text(
                            text = tab,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.testTag("entry_filter_${tab.lowercase().replace(" ", "_")}"),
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

    val filtered = entries.filter { item ->
        val matchesSearch = searchQuery.isBlank() ||
            item.name.contains(searchQuery, ignoreCase = true) ||
            item.mobile.contains(searchQuery, ignoreCase = true) ||
            item.email.contains(searchQuery, ignoreCase = true) ||
            item.area.contains(searchQuery, ignoreCase = true) ||
            item.fullAddress.contains(searchQuery, ignoreCase = true) ||
            item.kycDocumentType.contains(searchQuery, ignoreCase = true) ||
            item.sourceBadge.contains(searchQuery, ignoreCase = true) ||
            item.userId.contains(searchQuery, ignoreCase = true)

        val matchesFilter = when (entryFilter) {
            "Website" -> !item.isFiberApp
            "Fiber App" -> item.isFiberApp
            "Bookings" -> item.collection == "bookings"
            "Customers" -> item.collection == "customers"
            "Partial Leads" -> item.collection == "partial_leads"
            "Paid" -> item.isPaid
            "Pending" -> !item.isPaid
            else -> true
        }
        matchesSearch && matchesFilter
    }.sortedWith(
        compareByDescending<UnifiedCustomerEntry> { it.timestamp.seconds }
            .thenByDescending { it.timestamp.nanoseconds }
    )

    item(key = "cust_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "All Customers & New Entries (${filtered.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.tertiary)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Live",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (filtered.isEmpty()) {
        item(key = "cust_empty") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.PeopleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No matching customer entries",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    } else {
        items(filtered, key = { "entry_${it.collection}_${it.id}" }) { entry ->
            UnifiedCustomerEntryCard(
                entry = entry,
                onOpenProfile = { onOpenProfile(entry) },
                onAssignTechnician = { onAssignTechnician(entry) },
                onOpenOtpVerify = { onOpenOtpVerify(entry) },
                onDeleteLead = { onDeleteLead(entry) },
                onOpenOntProvisioning = { onOpenOntProvisioning(entry) }
            )
        }
    }
}

private fun openExternalUri(context: Context, uriString: String, errorMsg: String) {
    if (uriString.isBlank()) {
        Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
    }
}

private fun dialPhone(context: Context, digits: String) {
    if (digits.isBlank()) {
        Toast.makeText(context, "Mobile number not available", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open dialer", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun UnifiedCustomerEntryCard(
    entry: UnifiedCustomerEntry,
    onOpenProfile: () -> Unit,
    onAssignTechnician: () -> Unit,
    onOpenOtpVerify: () -> Unit,
    onDeleteLead: () -> Unit = {},
    onOpenOntProvisioning: () -> Unit = {}
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(entry.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    val sourceBg = if (entry.isFiberApp) Color(0xFF431407) else Color(0xFF1E3A8A)
    val sourceFg = if (entry.isFiberApp) Color(0xFFFB923C) else Color(0xFF93C5FD)

    val statusBg = if (entry.isPaid) Color(0xFF064E3B) else Color(0xFF451A03)
    val statusFg = if (entry.isPaid) Color(0xFF34D399) else Color(0xFFFBBF24)

    Card(
        onClick = onOpenProfile,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_entry_card_${entry.collection}_${entry.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header: Name + Source Badge + Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(color = sourceBg, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = entry.sourceBadge,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = sourceFg,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = entry.collectionLabel.uppercase(),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(color = statusBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = entry.paymentStatus.uppercase(),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (entry.collection == "partial_leads") {
                        IconButton(
                            onClick = onDeleteLead,
                            modifier = Modifier.testTag("delete_lead_icon_btn_${entry.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete Lead",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Full Details Block
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    EntryInfoRow(
                        icon = Icons.Default.Phone,
                        label = "Mobile",
                        value = entry.mobile.ifBlank { "Not provided" }
                    )
                    EntryInfoRow(
                        icon = Icons.Default.Email,
                        label = "Email",
                        value = entry.email.ifBlank { "Not provided" }
                    )
                    EntryInfoRow(
                        icon = Icons.Default.Home,
                        label = "Full Address",
                        value = buildString {
                            if (entry.fullAddress.isNotBlank()) append(entry.fullAddress)
                            if (entry.area.isNotBlank()) {
                                if (isNotEmpty() && !entry.fullAddress.contains(entry.area, ignoreCase = true)) {
                                    append(" (").append(entry.area).append(")")
                                } else if (isEmpty()) {
                                    append(entry.area)
                                }
                            }
                            if (isEmpty()) append("Not provided")
                        }
                    )
                    EntryInfoRow(
                        icon = Icons.Default.LocationOn,
                        label = "Maps Pin",
                        value = entry.mapsPinDisplay
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Badge,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "KYC: ${entry.kycDocumentType.ifBlank { "Not provided" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (entry.safeDocumentUrl.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    openExternalUri(
                                        context,
                                        entry.safeDocumentUrl,
                                        "Unable to open KYC document link"
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("view_doc_btn_${entry.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "View Document",
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("View Document", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (entry.planType.isNotBlank() || entry.amount > 0.0) {
                        EntryInfoRow(
                            icon = Icons.Default.Wifi,
                            label = "Plan / Amt",
                            value = listOfNotNull(
                                entry.planType.takeIf { it.isNotBlank() },
                                if (entry.amount > 0.0) "₹${entry.amount.toInt()}" else null
                            ).joinToString(" • ")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Received: $dateStr",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                TextButton(
                    onClick = onOpenProfile,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("open_profile_btn_${entry.id}")
                ) {
                    Text(
                        text = "View Profile →",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 1-Tap Action Buttons: Call, WhatsApp, Open Google Maps
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { dialPhone(context, entry.safePhoneDigits) },
                    enabled = entry.safePhoneDigits.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("call_btn_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = "Call",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Call", fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = {
                        openExternalUri(
                            context,
                            entry.whatsAppUrl,
                            "WhatsApp number not available"
                        )
                    },
                    enabled = entry.whatsAppUrl.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF16A34A),
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1.15f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("whatsapp_btn_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = "WhatsApp",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("WhatsApp", fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.SemiBold)
                }

                FilledTonalButton(
                    onClick = {
                        openExternalUri(
                            context,
                            entry.mapsUrl,
                            "Google Maps location not available"
                        )
                    },
                    enabled = entry.mapsUrl.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("maps_btn_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Map,
                        contentDescription = "Open Google Maps",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Maps", fontSize = 12.sp, maxLines = 1, fontWeight = FontWeight.SemiBold)
                }
            }

            if (entry.collection == "bookings") {
                TechnicianStatusStrip(
                    technicianName = entry.technicianName,
                    technicianPhone = entry.technicianPhone,
                    technicianStatus = entry.technicianStatus,
                    otpVerified = entry.otpVerified,
                    isCompleted = entry.isInstalledOrActive,
                    isBooking = true
                )
                BookingTicketActionButtons(
                    isBooking = true,
                    isCompleted = entry.isInstalledOrActive,
                    isTechnicianAssigned = entry.isTechnicianAssigned,
                    docId = "cust_${entry.id}",
                    onAssignTechnician = onAssignTechnician,
                    onOpenOtpVerify = onOpenOtpVerify
                )
            }
            if (entry.collection == "customers") {
                OntOpticalPowerSummaryStrip(entry = entry)
                FilledTonalButton(
                    onClick = onOpenOntProvisioning,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("ont_provision_btn_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Router,
                        contentDescription = "ONT & Router Auto-Provisioning",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Router Config",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            val isLeadEntry = entry.collection == "partial_leads" ||
                (entry.collection == "bookings" && !entry.isPaid && !entry.isKycVerified)
            if (isLeadEntry) {
                OutlinedButton(
                    onClick = onDeleteLead,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("delete_lead_btn_${entry.collection}_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete Lead",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Delete Lead",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun EntryInfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(15.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
