package com.oneclick.adminsync.ui.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.oneclick.adminsync.ai.AiCopilotTarget
import com.oneclick.adminsync.ai.AiDiagnosticReport
import com.oneclick.adminsync.ai.AiDiagnosticUiState
import com.oneclick.adminsync.ai.AiFollowUpUiState
import com.oneclick.adminsync.ai.AiNetworkCopilotViewModel
import com.oneclick.adminsync.data.repository.OneClickRepository
import kotlinx.coroutines.launch

private val CopilotIndigo = Color(0xFF4F46E5)
private val CopilotEmerald = Color(0xFF059669)
private val CopilotAmber = Color(0xFFD97706)
private val CopilotRed = Color(0xFFDC2626)
private val CopilotCyan = Color(0xFF0284C7)

@Composable
fun AiNetworkCopilotDialog(
    target: AiCopilotTarget,
    repository: OneClickRepository,
    initialGamingEnabled: Boolean,
    onGamingModeToggled: (Boolean) -> Unit = {},
    onDismiss: () -> Unit,
    copilotViewModel: AiNetworkCopilotViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diagnosticState by copilotViewModel.diagnosticState.collectAsStateWithLifecycle()
    val followUpState by copilotViewModel.followUpState.collectAsStateWithLifecycle()
    val chatMessages by copilotViewModel.chatMessages.collectAsStateWithLifecycle()

    var followUpInput by remember { mutableStateOf("") }
    var gamingEnabled by remember(target.telemetryKey, initialGamingEnabled) {
        mutableStateOf(initialGamingEnabled)
    }
    var isTogglingGaming by remember { mutableStateOf(false) }
    var isRunningRouterAction by remember { mutableStateOf(false) }
    var quickActionFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LaunchedEffect(target.telemetryKey) {
        copilotViewModel.analyzeTelemetry(target = target, forceRefresh = false)
    }

    val canToggleGaming = target.router != null ||
        target.customer?.ontSerial?.isNotBlank() == true ||
        target.customer?.pppoeUsername?.isNotBlank() == true ||
        target.customer?.onuMac?.isNotBlank() == true ||
        target.onu?.hasValidMac == true

    fun triggerGamingToggle(nextEnabled: Boolean) {
        if (isTogglingGaming) return
        isTogglingGaming = true
        quickActionFeedback = null
        scope.launch {
            val res = repository.setRouterGamingMode(
                enabled = nextEnabled,
                device = target.router,
                customer = target.customer,
                matchedOnu = target.onu
            )
            isTogglingGaming = false
            res.fold(
                onSuccess = { cmdId ->
                    gamingEnabled = nextEnabled
                    onGamingModeToggled(nextEnabled)
                    val msg = if (nextEnabled) {
                        "🎮 Gaming/WFH QoS Enabled ($cmdId)"
                    } else {
                        "Standard QoS restored ($cmdId)"
                    }
                    quickActionFeedback = true to msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
                onFailure = { err ->
                    val errMsg = err.localizedMessage ?: "Failed to queue set_gaming_mode."
                    quickActionFeedback = false to errMsg
                    Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f)
                .widthIn(max = 600.dp)
                .testTag("ai_network_copilot_dialog"),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = CopilotIndigo.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, CopilotIndigo.copy(alpha = 0.22f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CopilotIndigo.copy(alpha = 0.16f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "AI Network Copilot",
                                    tint = CopilotIndigo,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🤖 AI Network Copilot",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${target.title} • ${target.subtitle}".trim(' ', '•'),
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { copilotViewModel.analyzeTelemetry(target = target, forceRefresh = true) },
                            enabled = diagnosticState !is AiDiagnosticUiState.Loading,
                            modifier = Modifier.testTag("ai_copilot_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Re-Analyze",
                                tint = CopilotIndigo
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("ai_copilot_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close AI Copilot"
                            )
                        }
                    }
                }

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Live Telemetry Strip (OLT + GenieACS)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "LIVE TELEMETRY FED TO AI",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = CopilotIndigo
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val onu = target.onu
                                TelemetryMiniBadge(
                                    label = "OLT (olt_onus_v2)",
                                    value = if (onu != null) {
                                        "${if (onu.isOnline) "Online" else "Offline"} • Rx ${onu.displayRxPower}"
                                    } else {
                                        "No ONU matched"
                                    },
                                    accent = when {
                                        onu == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                        onu.isLowSignal || onu.isOffline -> CopilotRed
                                        else -> CopilotEmerald
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                val router = target.router
                                TelemetryMiniBadge(
                                    label = "GENIEACS_DEVICES",
                                    value = if (router != null) {
                                        "${if (router.isOnline) "Online" else "Offline"} • ${router.resolvedConnectedCount} Clients"
                                    } else {
                                        "No Router matched"
                                    },
                                    accent = when {
                                        router == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                        router.isOnline -> CopilotCyan
                                        else -> CopilotAmber
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // 1-Tap Gaming / WFH QoS Strip
                    GamingWfhQosStrip(
                        isEnabled = gamingEnabled,
                        canToggle = canToggleGaming,
                        isBusy = isTogglingGaming,
                        subtitle = if (canToggleGaming) {
                            if (gamingEnabled) "Active • Priority queue in router_commands"
                            else "Standard traffic • Tap to prioritize Gaming & WFH"
                        } else {
                            "Link router serial, MAC, or PPPoE user to enable QoS"
                        },
                        onToggle = { triggerGamingToggle(it) },
                        testTag = "ai_copilot_gaming_qos_toggle"
                    )

                    quickActionFeedback?.let { (ok, msg) ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (ok) CopilotEmerald.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = msg,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (ok) CopilotEmerald else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // Main AI Diagnostic Report Card
                    when (val state = diagnosticState) {
                        AiDiagnosticUiState.Idle,
                        AiDiagnosticUiState.Loading -> {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = CopilotIndigo.copy(alpha = 0.06f),
                                border = BorderStroke(1.dp, CopilotIndigo.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_copilot_loading")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(color = CopilotIndigo)
                                    Text(
                                        text = "Running AI Network Diagnostics...",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Correlating OLT Rx/Tx optical power, PON health, and GenieACS connected devices.",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        is AiDiagnosticUiState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_copilot_error")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Text(
                                            text = "AI Diagnostic Error",
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    Text(
                                        text = state.message,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Button(
                                        onClick = { copilotViewModel.analyzeTelemetry(target = target, forceRefresh = true) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Retry AI Diagnostic", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        is AiDiagnosticUiState.Success -> {
                            AiDiagnosticReportCard(
                                report = state.report,
                                target = target,
                                gamingEnabled = gamingEnabled,
                                isBusyAction = isTogglingGaming || isRunningRouterAction,
                                onEnableGamingQos = { triggerGamingToggle(true) },
                                onRebootRouter = {
                                    val router = target.router ?: return@AiDiagnosticReportCard
                                    if (!isRunningRouterAction) {
                                        isRunningRouterAction = true
                                        scope.launch {
                                            val res = repository.rebootGenieAcsRouter(router)
                                            isRunningRouterAction = false
                                            res.fold(
                                                onSuccess = {
                                                    quickActionFeedback = true to "🔄 Queued reboot_router for ${router.displaySerial}"
                                                },
                                                onFailure = { err ->
                                                    quickActionFeedback = false to (err.localizedMessage ?: "Reboot failed")
                                                }
                                            )
                                        }
                                    }
                                },
                                onCopyWhatsApp = { draft ->
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Customer Diagnostic Update", draft))
                                    Toast.makeText(context, "Copied message to clipboard", Toast.LENGTH_SHORT).show()
                                },
                                onSendWhatsApp = { draft ->
                                    val waUrl = target.customer?.whatsAppUrl.orEmpty()
                                    if (waUrl.isNotBlank()) {
                                        runCatching {
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("$waUrl?text=${Uri.encode(draft)}")
                                            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                            context.startActivity(intent)
                                        }
                                    } else {
                                        Toast.makeText(context, "Customer mobile unavailable for WhatsApp", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                    }

                    // Follow-Up Q&A Section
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
                            Text(
                                text = "Ask AI Network Copilot",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "Why is ping high?",
                                    "Fiber vs Wi-Fi issue?",
                                    "Tech dispatch note"
                                ).forEach { promptChip ->
                                    SuggestionChip(
                                        onClick = { copilotViewModel.askFollowUp(promptChip) },
                                        enabled = followUpState !is AiFollowUpUiState.Loading && followUpState !is AiFollowUpUiState.Streaming,
                                        label = {
                                            Text(
                                                text = promptChip,
                                                fontSize = 10.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            chatMessages.forEach { msg ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (msg.isUser) CopilotIndigo.copy(alpha = 0.12f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (msg.isUser) "Admin: ${msg.text}" else msg.text,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            when (val fState = followUpState) {
                                AiFollowUpUiState.Loading -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Text("Copilot is thinking...", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                is AiFollowUpUiState.Streaming -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = fState.text,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }
                                is AiFollowUpUiState.Error -> {
                                    Text(
                                        text = "Copilot reply failed: ${fState.message}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                else -> {}
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = followUpInput,
                                    onValueChange = { followUpInput = it },
                                    placeholder = { Text("Ask about optical loss, Wi-Fi load, QoS...", fontSize = 12.sp) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ai_copilot_followup_input")
                                )
                                FilledIconButton(
                                    onClick = {
                                        val q = followUpInput.trim()
                                        if (q.isNotBlank()) {
                                            followUpInput = ""
                                            copilotViewModel.askFollowUp(q)
                                        }
                                    },
                                    enabled = followUpInput.isNotBlank() &&
                                        followUpState !is AiFollowUpUiState.Loading &&
                                        followUpState !is AiFollowUpUiState.Streaming,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = CopilotIndigo,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("ai_copilot_followup_send")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Ask Copilot")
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
fun GamingWfhQosStrip(
    isEnabled: Boolean,
    canToggle: Boolean,
    isBusy: Boolean,
    subtitle: String,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "gaming_wfh_qos_strip"
) {
    val activeViolet = Color(0xFF7C3AED)
    val accent = if (isEnabled) activeViolet else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        onClick = { if (canToggle && !isBusy) onToggle(!isEnabled) },
        enabled = canToggle && !isBusy,
        shape = RoundedCornerShape(12.dp),
        color = if (isEnabled) activeViolet.copy(alpha = 0.11f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isEnabled) activeViolet.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isEnabled) activeViolet.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.surface,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.SportsEsports,
                        contentDescription = "Gaming / WFH QoS",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "🎮 Gaming / WFH QoS",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isEnabled) activeViolet.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = if (isEnabled) "ON" else "OFF",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = activeViolet
                )
            } else {
                Switch(
                    checked = isEnabled,
                    onCheckedChange = { if (canToggle && !isBusy) onToggle(it) },
                    enabled = canToggle && !isBusy
                )
            }
        }
    }
}

@Composable
private fun TelemetryMiniBadge(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AiDiagnosticReportCard(
    report: AiDiagnosticReport,
    target: AiCopilotTarget,
    gamingEnabled: Boolean,
    isBusyAction: Boolean,
    onEnableGamingQos: () -> Unit,
    onRebootRouter: () -> Unit,
    onCopyWhatsApp: (String) -> Unit,
    onSendWhatsApp: (String) -> Unit
) {
    val severityColor = when (report.severity.lowercase()) {
        "healthy" -> CopilotEmerald
        "warning" -> CopilotAmber
        else -> CopilotRed
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.2.dp, severityColor.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_copilot_report_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = severityColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${report.healthScore}/100",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = severityColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = report.severity.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = severityColor
                    )
                    Text(
                        text = report.headline,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Root Cause Analysis", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = CopilotIndigo)
                    Text(report.rootCause, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("OLT & Optical Power", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CopilotCyan)
                Text(report.opticalAndOltFinding, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Text("Router & Wi-Fi Clients", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CopilotIndigo)
                Text(report.routerAndWifiFinding, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (report.recommendedActions.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Text("Recommended Actions", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                report.recommendedActions.forEachIndexed { idx, action ->
                    Text(
                        text = "${idx + 1}. $action",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if ((report.suggestGamingQos && !gamingEnabled) || (report.suggestRebootRouter && target.router != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (report.suggestGamingQos && !gamingEnabled) {
                        Button(
                            onClick = onEnableGamingQos,
                            enabled = !isBusyAction,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Enable Gaming QoS", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    if (report.suggestRebootRouter && target.router != null) {
                        OutlinedButton(
                            onClick = onRebootRouter,
                            enabled = !isBusyAction,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Reboot Router", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }

            if (report.customerWhatsAppDraft.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CopilotEmerald.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, CopilotEmerald.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Subscriber Update Draft",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = CopilotEmerald
                        )
                        Text(
                            text = report.customerWhatsAppDraft,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onCopyWhatsApp(report.customerWhatsAppDraft) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Copy", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            if (target.customer?.whatsAppUrl?.isNotBlank() == true) {
                                Button(
                                    onClick = { onSendWhatsApp(report.customerWhatsAppDraft) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text("WhatsApp", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
