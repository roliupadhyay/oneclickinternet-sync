package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.ui.components.OnuBarcodeScannerDialog
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

private fun resolveRxPowerColor(entry: UnifiedCustomerEntry): Color {
    if (entry.isPonLos) return Color(0xFFDC2626)
    val rx = entry.rxPowerNumeric ?: return Color(0xFF64748B)
    return when {
        rx >= -25.0 -> Color(0xFF059669) // Good optical power
        rx >= -28.0 -> Color(0xFFD97706) // Marginal / warning
        else -> Color(0xFFDC2626)        // Weak / critical
    }
}

private fun resolvePonStatusLabel(entry: UnifiedCustomerEntry): String {
    return when {
        entry.ponStatus.isNotBlank() -> entry.ponStatus.trim()
        entry.isPonLos -> "LOS"
        entry.rxPowerNumeric != null -> "Online"
        else -> "Unknown"
    }
}

@Composable
fun OntOpticalPowerSummaryStrip(
    entry: UnifiedCustomerEntry,
    modifier: Modifier = Modifier
) {
    val rxColor = resolveRxPowerColor(entry)
    val ponLabel = resolvePonStatusLabel(entry)
    val ponColor = when {
        entry.isPonLos -> Color(0xFFDC2626)
        entry.isPonOnline || (entry.rxPowerNumeric != null && !entry.isPonLos) -> Color(0xFF059669)
        else -> Color(0xFF64748B)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, ponColor.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Sensors,
                        contentDescription = null,
                        tint = ponColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "ONT Optical Power",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    color = ponColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(ponColor)
                        )
                        Text(
                            text = ponLabel.uppercase(Locale.ROOT),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = ponColor
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OpticalMetricTile(
                    label = "RX Power",
                    value = entry.formattedRxPower,
                    accentColor = rxColor,
                    modifier = Modifier.weight(1f)
                )
                OpticalMetricTile(
                    label = "TX Power",
                    value = entry.formattedTxPower,
                    accentColor = Color(0xFF0284C7),
                    modifier = Modifier.weight(1f)
                )
                OpticalMetricTile(
                    label = "PON",
                    value = ponLabel,
                    accentColor = ponColor,
                    modifier = Modifier.weight(0.9f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Updated: ${entry.powerUpdatedAt.ifBlank { "Waiting for OLT telemetry" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (entry.ontSerial.isNotBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "SN: ${entry.ontSerial}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun OpticalMetricTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = value,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun OntProvisioningDialog(
    entry: UnifiedCustomerEntry,
    repository: OneClickRepository,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val resolvedUserId = entry.userId.ifBlank { entry.id }
    val resolvedDocId = entry.id.ifBlank { resolvedUserId }

    var ontSerial by remember(entry.id, entry.ontSerial) { mutableStateOf(entry.ontSerial) }
    var pppoeUsername by remember(entry.id, entry.pppoeUsername) { mutableStateOf(entry.pppoeUsername) }
    var pppoePassword by remember(entry.id, entry.pppoePassword) { mutableStateOf(entry.pppoePassword) }
    var pppoeServiceName by remember(entry.id, entry.pppoeServiceName) { mutableStateOf(entry.pppoeServiceName) }
    var passwordVisible by remember { mutableStateOf(false) }

    var isSaving by remember { mutableStateOf(false) }
    var isPushing by remember { mutableStateOf(false) }
    var showConfigureConfirm by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var latestCommand by remember(resolvedUserId) {
        mutableStateOf<OneClickRepository.RouterCommandStatus?>(null)
    }

    LaunchedEffect(resolvedUserId) {
        repository.observeLatestRouterCommand(resolvedUserId).collectLatest { cmd ->
            latestCommand = cmd
        }
    }

    val isBusy = isSaving || isPushing

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            BackHandler(enabled = !isBusy) { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopLeftBackButton(
                    onClick = { if (!isBusy) onDismiss() },
                    testTag = "ont_dialog_back_button"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Router,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "ONT Power & Router Config",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Text(
                            text = "${entry.name} • $resolvedUserId",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live Optical Power Telemetry Card
                OntOpticalPowerSummaryStrip(
                    entry = entry,
                    modifier = Modifier.testTag("ont_optical_power_panel")
                )

                // Latest Router Command Status Chip (if any)
                latestCommand?.let { cmd ->
                    val cmdColor = when (cmd.status.lowercase(Locale.ROOT)) {
                        "completed", "success", "applied", "done" -> Color(0xFF059669)
                        "failed", "error" -> Color(0xFFDC2626)
                        else -> Color(0xFFD97706)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cmdColor.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, cmdColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Last Command: ${cmd.action} • ${cmd.status.uppercase(Locale.ROOT)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cmdColor
                            )
                            Text(
                                text = buildString {
                                    if (cmd.ontSerial.isNotBlank()) append("SN: ${cmd.ontSerial}")
                                    if (cmd.pppoeServiceName.isNotBlank()) {
                                        if (isNotEmpty()) append(" • ")
                                        append("Service: ${cmd.pppoeServiceName}")
                                    }
                                    if (cmd.createdAtLabel.isNotBlank()) {
                                        if (isNotEmpty()) append(" • ")
                                        append(cmd.createdAtLabel)
                                    }
                                },
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Text(
                    text = "PPPoE WAN Auto-Provisioning (No VLAN Required)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = ontSerial,
                    onValueChange = { ontSerial = it; statusMessage = null },
                    label = { Text("ONT Serial Number (ontSerial)") },
                    placeholder = { Text("e.g. ZTEG1234ABCD") },
                    leadingIcon = { Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        IconButton(
                            enabled = !isBusy,
                            onClick = { showBarcodeScanner = true },
                            modifier = Modifier.testTag("ont_scan_serial_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Scan ONU Serial or MAC barcode",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ont_serial_input")
                )

                OutlinedTextField(
                    value = pppoeUsername,
                    onValueChange = { pppoeUsername = it; statusMessage = null },
                    label = { Text("PPPoE Username") },
                    placeholder = { Text("e.g. rahul101@oneclick") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pppoe_username_input")
                )

                OutlinedTextField(
                    value = pppoePassword,
                    onValueChange = { pppoePassword = it; statusMessage = null },
                    label = { Text("PPPoE Password") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.testTag("pppoe_password_toggle")
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "Hide Password" else "Show Password"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pppoe_password_input")
                )

                OutlinedTextField(
                    value = pppoeServiceName,
                    onValueChange = { pppoeServiceName = it; statusMessage = null },
                    label = { Text("PPPoE Service Name (No VLAN)") },
                    placeholder = { Text("e.g. oneclick_ftth") },
                    leadingIcon = { Icon(Icons.Default.Lan, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pppoe_service_name_input")
                )

                statusMessage?.let { (ok, msg) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (ok) Color(0xFF059669).copy(alpha = 0.12f) else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (ok) Color(0xFF047857) else MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                // Full-width primary "Configure Router Now" button (Manual Admin Trigger Only + Confirmation)
                Button(
                    enabled = !isBusy,
                    onClick = {
                        when {
                            ontSerial.trim().isBlank() -> {
                                statusMessage = false to "ONT Serial Number is required before configuring router."
                            }
                            pppoeUsername.trim().isBlank() -> {
                                statusMessage = false to "PPPoE Username is required before configuring router."
                            }
                            pppoePassword.isBlank() -> {
                                statusMessage = false to "PPPoE Password is required before configuring router."
                            }
                            else -> {
                                statusMessage = null
                                showConfigureConfirm = true
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0284C7),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("push_auto_config_router_button")
                ) {
                    if (isPushing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Configuring Router...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            imageVector = Icons.Default.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Configure Router Now",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(
                enabled = !isBusy,
                onClick = {
                    isSaving = true
                    statusMessage = null
                    scope.launch {
                        val res = repository.saveOntProvisioningConfig(
                            customerDocId = resolvedDocId,
                            userId = resolvedUserId,
                            ontSerial = ontSerial,
                            pppoeUsername = pppoeUsername,
                            pppoePassword = pppoePassword,
                            pppoeServiceName = pppoeServiceName
                        )
                        isSaving = false
                        res.fold(
                            onSuccess = {
                                statusMessage = true to "ONT & PPPoE config saved to Firestore customers."
                                Toast.makeText(context, "Config saved!", Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                statusMessage = false to (err.message ?: "Failed to save config.")
                            }
                        )
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("save_ont_config_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Saving...")
                } else {
                    Text("Save Fields", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isBusy,
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Close")
            }
        }
    )

    if (showConfigureConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isPushing) showConfigureConfirm = false },
            title = {
                Text(
                    text = "Confirm Router Configuration",
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Text(
                    text = "Push manual PPPoE WAN config to router for:\n" +
                        "• Customer: ${entry.name} ($resolvedUserId)\n" +
                        "• ONT Serial: ${ontSerial.trim()}\n" +
                        "• PPPoE User: ${pppoeUsername.trim()}\n" +
                        "• Service Name: ${pppoeServiceName.trim().ifBlank { "Default (No VLAN)" }}\n\n" +
                        "This creates a pending router_commands task (triggerMode: manual_admin_confirm, action: provision_wan).",
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 18.sp
                )
            },
            confirmButton = {
                Button(
                    enabled = !isPushing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0284C7),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_configure_router_button"),
                    onClick = {
                        isPushing = true
                        scope.launch {
                            val res = repository.pushAutoConfigToRouter(
                                customerDocId = resolvedDocId,
                                userId = resolvedUserId,
                                ontSerial = ontSerial,
                                pppoeUsername = pppoeUsername,
                                pppoePassword = pppoePassword,
                                pppoeServiceName = pppoeServiceName
                            )
                            isPushing = false
                            showConfigureConfirm = false
                            res.fold(
                                onSuccess = { cmdId ->
                                    statusMessage = true to "Saved to customers & queued router_commands/$cmdId (triggerMode: manual_admin_confirm, action: provision_wan, status: pending)."
                                    Toast.makeText(
                                        context,
                                        "Router configuration command queued for ${entry.name}!",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onFailure = { err ->
                                    statusMessage = false to (err.message ?: "Failed to queue router command.")
                                }
                            )
                        }
                    }
                ) {
                    if (isPushing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Queuing...")
                    } else {
                        Text("Confirm & Configure", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isPushing,
                    onClick = { showConfigureConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBarcodeScanner) {
        OnuBarcodeScannerDialog(
            title = "Scan ONU Serial / MAC",
            onResult = { scanned ->
                ontSerial = scanned
                showBarcodeScanner = false
                statusMessage = true to "Scanned ONU Serial/MAC: $scanned"
            },
            onDismiss = { showBarcodeScanner = false }
        )
    }
}
