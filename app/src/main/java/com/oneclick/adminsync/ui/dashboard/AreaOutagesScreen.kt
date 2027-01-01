package com.oneclick.adminsync.ui.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.AreaOutageItem
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AreaOutagesScreen(
    outages: List<AreaOutageItem>,
    isSaving: Boolean,
    onBroadcast: (AreaOutageItem) -> Unit,
    onResolve: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var selectedArea by remember { mutableStateOf("All Areas") }
    var customAreaInput by remember { mutableStateOf("") }
    var selectedIssueType by remember { mutableStateOf("Main Fiber Cut") }
    var etaTime by remember { mutableStateOf("4:30 PM") }
    var messageText by remember {
        mutableStateOf("Our engineers are working on restoration. कृपया धैर्य रखें, हमारे इंजीनियर काम कर रहे हैं।")
    }

    var issueDropdownExpanded by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val resolvedAreaName = if (selectedArea == "Custom") customAreaInput.trim().ifBlank { "Local Zone" } else selectedArea

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("📡 Area Fiber Outage & Maintenance Broadcast", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("Live Banner Broadcast • area_outages", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    TopLeftBackButton(onClick = onBack, testTag = "area_outages_back_button")
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFDC2626).copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color(0xFFDC2626).copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFDC2626))
                    Text(
                        text = "Active broadcasts instantly display an amber/red warning banner across all Customer App home screens and website headers.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF991B1B),
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Broadcast Form Card
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Broadcast New Service Alert", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFFDC2626))

                    // Area Chips Selection
                    Text("Select Target Area / Zone", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AreaOutageItem.ZONES + "Custom") { zone ->
                            FilterChip(
                                selected = selectedArea == zone,
                                onClick = { selectedArea = zone },
                                label = { Text(zone, fontSize = 12.sp) }
                            )
                        }
                    }

                    if (selectedArea == "Custom") {
                        OutlinedTextField(
                            value = customAreaInput,
                            onValueChange = { customAreaInput = it },
                            label = { Text("Enter Custom Area Name *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Issue Type Dropdown
                    Text("Issue Type", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { issueDropdownExpanded = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(text = selectedIssueType, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = issueDropdownExpanded,
                            onDismissRequest = { issueDropdownExpanded = false }
                        ) {
                            AreaOutageItem.ISSUE_TYPES.forEach { issue ->
                                DropdownMenuItem(
                                    text = { Text(issue, fontWeight = FontWeight.Medium) },
                                    onClick = {
                                        selectedIssueType = issue
                                        issueDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = etaTime,
                        onValueChange = { etaTime = it },
                        label = { Text("Expected Restoration Time (ETA) *") },
                        placeholder = { Text("e.g. 4:30 PM") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = messageText,
                        onValueChange = { messageText = it },
                        label = { Text("Bilingual Announcement Message *") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorText != null) {
                        Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }

                    Button(
                        enabled = !isSaving,
                        onClick = {
                            if (resolvedAreaName.isBlank()) {
                                errorText = "Area name is required."
                                return@Button
                            }
                            if (etaTime.isBlank()) {
                                errorText = "ETA time is required."
                                return@Button
                            }
                            val outageItem = AreaOutageItem(
                                id = "",
                                areaName = resolvedAreaName,
                                isActive = true,
                                issueType = selectedIssueType,
                                etaTime = etaTime.trim(),
                                message = messageText.trim().ifBlank { "Our engineers are working on restoration." }
                            )
                            onBroadcast(outageItem)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("broadcast_alert_on_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Broadcasting...")
                        } else {
                            Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("🚨 Broadcast Alert ON", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Existing Broadcasts List
            Text("Active & Past Outage Broadcasts (${outages.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)

            if (outages.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("No active area outages reported. All fiber links operational.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                outages.forEach { outage ->
                    OutageCardItem(
                        outage = outage,
                        onResolve = { onResolve(outage.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun OutageCardItem(
    outage: AreaOutageItem,
    onResolve: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (outage.isActive) Color(0xFFFEF2F2) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        border = BorderStroke(
            1.dp,
            if (outage.isActive) Color(0xFFEF4444).copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Zone: ${outage.areaName}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = if (outage.isActive) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (outage.isActive) Color(0xFFDC2626).copy(alpha = 0.15f) else Color(0xFF059669).copy(alpha = 0.15f)
                ) {
                    Text(
                        text = if (outage.isActive) "ACTIVE BROADCAST" else "RESOLVED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (outage.isActive) Color(0xFFB91C1C) else Color(0xFF047857),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "${outage.issueType} • ETA: ${outage.etaTime}",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = outage.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (outage.isActive) {
                Button(
                    onClick = onResolve,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669), contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("✅ Mark Resolved (Turn OFF)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }
    }
}
