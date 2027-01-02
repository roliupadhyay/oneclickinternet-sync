package com.oneclick.adminsync.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.oneclick.adminsync.data.model.CustomerActivityItem
import com.oneclick.adminsync.data.model.ServiceRequestItem
import com.oneclick.adminsync.data.model.ServiceRequestType
import com.oneclick.adminsync.data.model.TransactionItem
import java.text.SimpleDateFormat
import java.util.Locale

fun LazyListScope.customerRequestsAndActivityItems(
    requests: List<ServiceRequestItem>,
    tickets: List<TransactionItem>,
    activities: List<CustomerActivityItem>,
    searchQuery: String,
    requestFilter: String,
    completingIds: Set<String>,
    onFilterChange: (String) -> Unit,
    onMarkCompleted: (ServiceRequestItem) -> Unit,
    onApproveUlkaTv: ((ServiceRequestItem) -> Unit)? = null,
    onAssignTicketTechnician: (TransactionItem) -> Unit,
    onOpenTicketOtpVerify: (TransactionItem) -> Unit,
    onDeleteTicket: ((TransactionItem) -> Unit)? = null,
    onDeleteRequest: ((ServiceRequestItem) -> Unit)? = null,
    onDeleteActivity: ((CustomerActivityItem) -> Unit)? = null
) {
    val pendingCount = requests.count { !it.isCompleted }
    val completedCount = requests.count { it.isCompleted }
    val openTicketsCount = tickets.count { !it.isInstalledOrResolved }

    // Summary row for requests, open tickets & live activity
    item(key = "req_summary") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Pending Requests",
                    value = "$pendingCount",
                    icon = Icons.Default.PendingActions,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Open Tickets",
                    value = "$openTicketsCount",
                    icon = Icons.Default.ConfirmationNumber,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryCard(
                    title = "Completed",
                    value = "$completedCount",
                    icon = Icons.Default.TaskAlt,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
                SummaryCard(
                    title = "Activities",
                    value = "${activities.size}",
                    icon = Icons.Default.History,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Filter chips
    item(key = "req_filters") {
        val filters = listOf("All", "Pending", "Completed", "ULKA TV", "Tickets", "Address", "Wi-Fi", "MAC Reset", "Activity")
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filters, key = { it }) { tab ->
                val isSelected = requestFilter == tab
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
                    modifier = Modifier.testTag("req_filter_${tab.lowercase().replace(" ", "_")}"),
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

    val filteredRequests = requests.filter { req ->
        val matchesSearch = searchQuery.isBlank() ||
            req.customerName.contains(searchQuery, ignoreCase = true) ||
            req.userId.contains(searchQuery, ignoreCase = true) ||
            req.mobileNumber.contains(searchQuery, ignoreCase = true) ||
            req.newAddress.contains(searchQuery, ignoreCase = true) ||
            req.newWifiPassword.contains(searchQuery, ignoreCase = true) ||
            req.details.contains(searchQuery, ignoreCase = true)

        val matchesFilter = when (requestFilter) {
            "Pending" -> !req.isCompleted
            "Completed" -> req.isCompleted
            "ULKA TV" -> req.type == ServiceRequestType.ULKA_TV_ACTIVATION
            "Address" -> req.type == ServiceRequestType.ADDRESS_UPDATE
            "Wi-Fi" -> req.type == ServiceRequestType.WIFI_PASSWORD_CHANGE
            "MAC Reset" -> req.type == ServiceRequestType.MAC_RESET
            "Tickets", "Activity" -> false
            else -> true
        }
        matchesSearch && matchesFilter
    }.sortedWith(
        compareByDescending<ServiceRequestItem> { it.timestamp.seconds }
            .thenByDescending { it.timestamp.nanoseconds }
    )

    val filteredTickets = tickets.filter { t ->
        val matchesSearch = searchQuery.isBlank() ||
            t.customerName.contains(searchQuery, ignoreCase = true) ||
            t.userId.contains(searchQuery, ignoreCase = true) ||
            t.mobileNumber.contains(searchQuery, ignoreCase = true) ||
            t.planType.contains(searchQuery, ignoreCase = true) ||
            t.description.contains(searchQuery, ignoreCase = true) ||
            t.technicianName.contains(searchQuery, ignoreCase = true)

        val matchesFilter = when (requestFilter) {
            "Pending" -> !t.isInstalledOrResolved
            "Completed" -> t.isInstalledOrResolved
            "Tickets", "All" -> true
            else -> false
        }
        matchesSearch && matchesFilter
    }.sortedWith(
        compareByDescending<TransactionItem> { it.timestamp.seconds }
            .thenByDescending { it.timestamp.nanoseconds }
    )

    val filteredActivities = activities.filter { act ->
        val matchesSearch = searchQuery.isBlank() ||
            act.customerName.contains(searchQuery, ignoreCase = true) ||
            act.userId.contains(searchQuery, ignoreCase = true) ||
            act.mobileNumber.contains(searchQuery, ignoreCase = true) ||
            act.displayTitle.contains(searchQuery, ignoreCase = true) ||
            act.description.contains(searchQuery, ignoreCase = true)

        val matchesFilter = requestFilter == "All" || requestFilter == "Activity"
        matchesSearch && matchesFilter
    }.sortedWith(
        compareByDescending<CustomerActivityItem> { it.timestamp.seconds }
            .thenByDescending { it.timestamp.nanoseconds }
    )

    if (requestFilter == "All" || requestFilter == "Tickets" || requestFilter == "Pending" || requestFilter == "Completed") {
        item(key = "tickets_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Support Tickets (${filteredTickets.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "tickets • OTP Verify",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        if (filteredTickets.isEmpty()) {
            item(key = "tickets_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                ) {
                    Text(
                        text = "No matching support tickets",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(filteredTickets, key = { "req_ticket_${it.id}" }) { ticket ->
                SupportTicketCard(
                    ticket = ticket,
                    onAssignTechnician = { onAssignTicketTechnician(ticket) },
                    onOpenOtpVerify = { onOpenTicketOtpVerify(ticket) },
                    onDelete = if (onDeleteTicket != null) ({ onDeleteTicket(ticket) }) else null
                )
            }
        }
    }

    if (requestFilter != "Activity" && requestFilter != "Tickets") {
        item(key = "req_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Service Requests (${filteredRequests.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Live Sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (filteredRequests.isEmpty()) {
            item(key = "req_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.SupportAgent,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.outline
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No matching service requests",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredRequests, key = { "sreq_${it.id}" }) { req ->
                ServiceRequestCard(
                    request = req,
                    isUpdating = completingIds.contains(req.id),
                    onMarkCompleted = { onMarkCompleted(req) },
                    onApproveUlkaTv = if (onApproveUlkaTv != null) ({ onApproveUlkaTv(req) }) else null,
                    onDelete = if (onDeleteRequest != null) ({ onDeleteRequest(req) }) else null
                )
            }
        }
    }

    if (requestFilter == "All" || requestFilter == "Activity") {
        item(key = "act_header") {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Customer Activity (${filteredActivities.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "customer_activities",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        if (filteredActivities.isEmpty()) {
            item(key = "act_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timeline,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.outline
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No customer activities yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredActivities, key = { "cact_${it.id}" }) { act ->
                CustomerActivityCard(
                    activity = act,
                    onDelete = if (onDeleteActivity != null) ({ onDeleteActivity(act) }) else null
                )
            }
        }
    }
}

@Composable
private fun SupportTicketCard(
    ticket: TransactionItem,
    onAssignTechnician: () -> Unit,
    onOpenOtpVerify: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(ticket.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }
    val resolved = ticket.isInstalledOrResolved
    val statusBg = if (resolved) Color(0xFF064E3B) else Color(0xFF451A03)
    val statusFg = if (resolved) Color(0xFF34D399) else Color(0xFFFBBF24)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("support_ticket_card_${ticket.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "🎫 ${ticket.planType}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${ticket.customerName} • ${ticket.mobileNumber.ifBlank { ticket.userId }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = statusBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = ticket.status.uppercase(),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusFg,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_ticket_${ticket.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete ticket permanently",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (ticket.description.isNotBlank() || ticket.customerAddress.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (ticket.description.isNotBlank()) {
                            Text(
                                text = ticket.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (ticket.customerAddress.isNotBlank()) {
                            Text(
                                text = "Address: ${ticket.customerAddress}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            TechnicianStatusStrip(
                technicianName = ticket.technicianName,
                technicianPhone = ticket.technicianPhone,
                technicianStatus = ticket.technicianStatus,
                otpVerified = ticket.otpVerified,
                isCompleted = resolved,
                isBooking = false
            )

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = dateStr,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )

            BookingTicketActionButtons(
                isBooking = false,
                isCompleted = resolved,
                isTechnicianAssigned = ticket.isTechnicianAssigned,
                docId = "req_ticket_${ticket.id}",
                onAssignTechnician = onAssignTechnician,
                onOpenOtpVerify = onOpenOtpVerify
            )
        }
    }
}

@Composable
private fun ServiceRequestCard(
    request: ServiceRequestItem,
    isUpdating: Boolean,
    onMarkCompleted: () -> Unit,
    onApproveUlkaTv: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(request.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    val icon = when (request.type) {
        ServiceRequestType.ADDRESS_UPDATE -> Icons.Default.Home
        ServiceRequestType.WIFI_PASSWORD_CHANGE -> Icons.Default.VpnKey
        ServiceRequestType.MAC_RESET -> Icons.Default.Refresh
        ServiceRequestType.ULKA_TV_ACTIVATION -> Icons.Default.LiveTv
        ServiceRequestType.OTHER -> Icons.Default.SupportAgent
    }
    val accentColor = when (request.type) {
        ServiceRequestType.ADDRESS_UPDATE -> MaterialTheme.colorScheme.primary
        ServiceRequestType.WIFI_PASSWORD_CHANGE -> MaterialTheme.colorScheme.secondary
        ServiceRequestType.MAC_RESET -> Color(0xFFA78BFA)
        ServiceRequestType.ULKA_TV_ACTIVATION -> Color(0xFF7C3AED)
        ServiceRequestType.OTHER -> MaterialTheme.colorScheme.tertiary
    }
    val statusColor = if (request.isCompleted) Color(0xFF34D399) else Color(0xFFFBBF24)
    val statusBg = if (request.isCompleted) Color(0xFF064E3B) else Color(0xFF451A03)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("service_request_card_${request.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accentColor.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = request.typeLabel,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = request.notificationTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${request.customerName} • ${request.userId.ifBlank { request.id }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = statusBg,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (request.isCompleted) "COMPLETED" else "PENDING",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (onDelete != null) {
                        IconButton(
                            onClick = onDelete,
                            enabled = !isUpdating,
                            modifier = Modifier.testTag("delete_request_${request.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete request permanently",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (request.type) {
                        ServiceRequestType.ADDRESS_UPDATE -> {
                            Text(
                                text = "New Address Requested:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = request.newAddress.ifBlank { request.details.ifBlank { "Not specified" } },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        ServiceRequestType.WIFI_PASSWORD_CHANGE -> {
                            Text(
                                text = "Requested Wi-Fi Password:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = request.newWifiPassword.ifBlank { request.details.ifBlank { "Not specified" } },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        ServiceRequestType.MAC_RESET -> {
                            Text(
                                text = "MAC Address Reset requested for this account",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        ServiceRequestType.ULKA_TV_ACTIVATION -> {
                            Text(
                                text = "ULKA TV Activation Requested",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF7C3AED),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = request.details.ifBlank {
                                    "Tap below to set ulkaTvActive = true on customers/${request.userId.ifBlank { request.id }} and complete this request."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        ServiceRequestType.OTHER -> {
                            Text(
                                text = request.details.ifBlank { request.requestTypeRaw.ifBlank { "Service request submitted" } },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (request.mobileNumber.isNotBlank()) {
                        Text(
                            text = "Mobile: ${request.mobileNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val isUlkaActivationPending = !request.isCompleted &&
                request.type == ServiceRequestType.ULKA_TV_ACTIVATION &&
                onApproveUlkaTv != null

            if (isUlkaActivationPending) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onApproveUlkaTv!!,
                        enabled = !isUpdating,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF7C3AED),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("approve_ulka_tv_button_${request.id}")
                    ) {
                        if (isUpdating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.LiveTv,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isUpdating) "Activating..." else "Activate ULKA TV & Notify Customer",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!request.isCompleted) {
                        Button(
                            onClick = onMarkCompleted,
                            enabled = !isUpdating,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("mark_completed_button_${request.id}")
                        ) {
                            if (isUpdating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isUpdating) "Updating..." else "✅ Mark Completed",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = "Completed",
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Completed",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF34D399),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
}

@Composable
private fun CustomerActivityCard(
    activity: CustomerActivityItem,
    onDelete: (() -> Unit)? = null
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(activity.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    val icon = when {
        activity.activityType.contains("login", ignoreCase = true) -> Icons.AutoMirrored.Filled.Login
        activity.activityType.contains("book", ignoreCase = true) -> Icons.Default.PersonAdd
        activity.activityType.contains("renew", ignoreCase = true) -> Icons.Default.Autorenew
        activity.activityType.contains("pay", ignoreCase = true) -> Icons.Default.Payment
        activity.activityType.contains("address", ignoreCase = true) -> Icons.Default.Home
        activity.activityType.contains("wifi", ignoreCase = true) -> Icons.Default.VpnKey
        activity.activityType.contains("mac", ignoreCase = true) -> Icons.Default.Refresh
        else -> Icons.Default.Bolt
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = activity.displayTitle,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = activity.displayTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (activity.amount > 0.0) {
                        Text(
                            text = "₹${activity.amount.toInt()}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                Text(
                    text = activity.displayBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = dateStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            if (onDelete != null) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_activity_${activity.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete activity permanently",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
