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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    onOpenOntProvisioning: (UnifiedCustomerEntry) -> Unit = {},
    onAssignSplitter: (UnifiedCustomerEntry) -> Unit = {},
    onEditCustomer: (UnifiedCustomerEntry) -> Unit = {},
    onOpenKycCapture: (UnifiedCustomerEntry) -> Unit = {}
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
            "KYC Pending",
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
            item.kycIdType.contains(searchQuery, ignoreCase = true) ||
            item.kycIdLast4.contains(searchQuery, ignoreCase = true) ||
            item.sourceBadge.contains(searchQuery, ignoreCase = true) ||
            item.userId.contains(searchQuery, ignoreCase = true)

        val matchesFilter = when (entryFilter) {
            "KYC Pending" -> !item.isKycVerified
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
                onOpenOntProvisioning = { onOpenOntProvisioning(entry) },
                onAssignSplitter = { onAssignSplitter(entry) },
                onEditCustomer = { onEditCustomer(entry) },
                onOpenKycCapture = { onOpenKycCapture(entry) }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnifiedCustomerEntryCard(
    entry: UnifiedCustomerEntry,
    onOpenProfile: () -> Unit,
    onAssignTechnician: () -> Unit,
    onOpenOtpVerify: () -> Unit,
    onDeleteLead: () -> Unit = {},
    onOpenOntProvisioning: () -> Unit = {},
    onAssignSplitter: () -> Unit = {},
    onEditCustomer: () -> Unit = {},
    onOpenKycCapture: () -> Unit = {}
) {
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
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
    val isLeadEntry = entry.collection == "partial_leads" ||
        (entry.collection == "bookings" && !entry.isPaid && !entry.isKycVerified)

    Card(
        onClick = onOpenProfile,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("customer_entry_card_${entry.collection}_${entry.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header Row: Name + Wrapping Badge FlowRow (weight 1f) | Payment Pill + Single ⋮ Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(color = sourceBg, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = entry.sourceShortBadge,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = sourceFg,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = entry.collectionLabel.uppercase(),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        KycStatusBadgePill(
                            isVerified = entry.isKycVerified,
                            modifier = Modifier.testTag("customer_kyc_badge_${entry.collection}_${entry.id}")
                        )
                    }
                }
                Surface(color = statusBg, shape = RoundedCornerShape(999.dp)) {
                    Text(
                        text = entry.paymentStatus.uppercase(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusFg,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("customer_menu_btn_${entry.collection}_${entry.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Customer actions"
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("View Profile") },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenProfile()
                            },
                            modifier = Modifier.testTag("open_profile_btn_${entry.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("KYC Capture & Verify") },
                            leadingIcon = { Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Color(0xFF059669)) },
                            onClick = {
                                menuExpanded = false
                                onOpenKycCapture()
                            },
                            modifier = Modifier.testTag("kyc_capture_menu_btn_${entry.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Customer") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = Color(0xFF0284C7)) },
                            onClick = {
                                menuExpanded = false
                                onEditCustomer()
                            },
                            modifier = Modifier.testTag("edit_customer_btn_${entry.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Call") },
                            enabled = entry.safePhoneDigits.isNotBlank(),
                            leadingIcon = { Icon(Icons.Default.Call, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                dialPhone(context, entry.safePhoneDigits)
                            },
                            modifier = Modifier.testTag("call_btn_${entry.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("WhatsApp") },
                            enabled = entry.whatsAppUrl.isNotBlank(),
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = Color(0xFF16A34A)) },
                            onClick = {
                                menuExpanded = false
                                openExternalUri(context, entry.whatsAppUrl, "WhatsApp number not available")
                            },
                            modifier = Modifier.testTag("whatsapp_btn_${entry.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("Open Maps") },
                            enabled = entry.mapsUrl.isNotBlank(),
                            leadingIcon = { Icon(Icons.Default.Map, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                openExternalUri(context, entry.mapsUrl, "Google Maps location not available")
                            },
                            modifier = Modifier.testTag("maps_btn_${entry.id}")
                        )
                        if (entry.safeDocumentUrl.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("View Document") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    openExternalUri(context, entry.safeDocumentUrl, "Unable to open KYC document link")
                                },
                                modifier = Modifier.testTag("view_doc_btn_${entry.id}")
                            )
                        }
                        if (entry.collection == "customers") {
                            DropdownMenuItem(
                                text = { Text("Router Config") },
                                leadingIcon = { Icon(Icons.Default.Router, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenOntProvisioning()
                                },
                                modifier = Modifier.testTag("ont_provision_btn_${entry.id}")
                            )
                        }
                        if (entry.collection == "customers" || entry.collection == "bookings") {
                            DropdownMenuItem(
                                text = { Text(if (entry.hasSplitterAssigned) "Edit Splitter / Port" else "Assign Splitter / Port") },
                                leadingIcon = { Icon(Icons.Default.Hub, contentDescription = null, tint = Color(0xFF0D9488)) },
                                onClick = {
                                    menuExpanded = false
                                    onAssignSplitter()
                                },
                                modifier = Modifier.testTag("assign_splitter_menu_btn_${entry.id}")
                            )
                        }
                        if (entry.collection == "bookings" && !entry.isInstalledOrActive) {
                            DropdownMenuItem(
                                text = { Text(if (entry.isTechnicianAssigned) "Change Technician" else "Assign Technician") },
                                leadingIcon = { Icon(Icons.Default.Engineering, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onAssignTechnician()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Verify Install OTP") },
                                leadingIcon = { Icon(Icons.Default.VerifiedUser, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenOtpVerify()
                                }
                            )
                        }
                        if (isLeadEntry) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Delete Lead", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteLead()
                                },
                                modifier = Modifier.testTag("delete_lead_btn_${entry.collection}_${entry.id}")
                            )
                        }
                    }
                }
            }

            // Compact, Non-overlapping Details Surface
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp)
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
                    if (entry.userId.isNotBlank()) {
                        EntryInfoRow(
                            icon = Icons.Default.Badge,
                            label = "User ID",
                            value = entry.userId
                        )
                    }
                    if (entry.planType.isNotBlank() || entry.amount > 0.0) {
                        EntryInfoRow(
                            icon = Icons.Default.Wifi,
                            label = "Plan",
                            value = listOfNotNull(
                                entry.planType.takeIf { it.isNotBlank() },
                                if (entry.amount > 0.0) "₹${entry.amount.toInt()}" else null
                            ).joinToString(" • ")
                        )
                    }
                    val addressText = buildString {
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
                    EntryInfoRow(
                        icon = Icons.Default.Home,
                        label = "Address",
                        value = addressText
                    )
                    if (entry.expiryDate.isNotBlank()) {
                        EntryInfoRow(
                            icon = Icons.Default.Event,
                            label = "Expiry",
                            value = entry.expiryDate
                        )
                    }
                    if (entry.onuMac.isNotBlank()) {
                        EntryInfoRow(
                            icon = Icons.Default.Router,
                            label = "MAC",
                            value = entry.onuMac
                        )
                    }
                    if (entry.hasSplitterAssigned) {
                        EntryInfoRow(
                            icon = Icons.Default.Hub,
                            label = "FAT Box",
                            value = entry.splitterBadgeLabel
                        )
                    }
                    if (entry.displayKycIdType.isNotBlank() || entry.kycIdLast4.isNotBlank()) {
                        EntryInfoRow(
                            icon = Icons.Default.VerifiedUser,
                            label = "KYC ID",
                            value = listOfNotNull(
                                entry.displayKycIdType.takeIf { it.isNotBlank() },
                                entry.kycIdLast4.takeIf { it.isNotBlank() }?.let { "•••• $it" }
                            ).joinToString(" • ")
                        )
                    }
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
            }
            if (entry.collection == "customers") {
                OntOpticalPowerSummaryStrip(entry = entry)
            }

            Text(
                text = "Updated: $dateStr",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
