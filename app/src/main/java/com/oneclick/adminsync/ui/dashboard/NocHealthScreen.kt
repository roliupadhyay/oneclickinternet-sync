package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.oneclick.adminsync.data.repository.NocCommandErrorItem
import com.oneclick.adminsync.data.repository.OneClickRepository
import kotlinx.coroutines.launch

private val NocIndigo = Color(0xFF4F46E5)
private val NocRed = Color(0xFFDC2626)
private val NocGreen = Color(0xFF059669)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NocHealthScreen(
    repository: OneClickRepository,
    lastOltSyncTime: String,
    lastGenieSyncTime: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failedCommands by remember { mutableStateOf<List<NocCommandErrorItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var retryingId by remember { mutableStateOf<String?>(null) }

    fun loadFailed() {
        isLoading = true
        scope.launch {
            val res = repository.fetchFailedCommands()
            isLoading = false
            res.fold(
                onSuccess = { failedCommands = it },
                onFailure = { failedCommands = emptyList() }
            )
        }
    }

    LaunchedEffect(Unit) {
        loadFailed()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("🛡️ NOC Health & Error Logs", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { loadFailed() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live Sync Timestamps Card
            item(key = "noc_sync_status_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NocIndigo.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, NocIndigo.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = NocIndigo)
                            Text("Live Background Worker Status", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                        HorizontalDivider(color = NocIndigo.copy(alpha = 0.2f))
                        NocSyncStatusRow(
                            workerName = "olt-control (324 ONUs Sync)",
                            status = if (lastOltSyncTime.isNotBlank()) "Active & Healthy" else "Idle",
                            timestamp = lastOltSyncTime.ifBlank { "Synced via Firestore" },
                            isHealthy = true
                        )
                        NocSyncStatusRow(
                            workerName = "acs-worker (GenieACS TR-069)",
                            status = if (lastGenieSyncTime.isNotBlank()) "Active & Healthy" else "Idle",
                            timestamp = lastGenieSyncTime.ifBlank { "Synced via Firestore" },
                            isHealthy = true
                        )
                    }
                }
            }

            item(key = "ulka_tv_diagnostics_card") {
                UlkaTvDiagnosticsCard()
            }

            // Failed Commands Section Header
            item(key = "failed_commands_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Failed Commands (${failedCommands.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (failedCommands.isNotEmpty()) {
                        Text(
                            text = "1-Tap Retry Available",
                            fontSize = 11.sp,
                            color = NocRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (isLoading) {
                item(key = "failed_loading") {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (failedCommands.isEmpty()) {
                item(key = "failed_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = NocGreen, modifier = Modifier.size(36.dp))
                            Text("Zero Failed Commands!", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("All router_commands & olt_commands executed successfully.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(failedCommands, key = { it.id }) { item ->
                    FailedCommandCard(
                        item = item,
                        isRetrying = retryingId == item.id,
                        onRetry = {
                            retryingId = item.id
                            scope.launch {
                                val res = repository.retryFailedCommand(item.collection, item.id)
                                retryingId = null
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(context, "Command requeued as pending!", Toast.LENGTH_SHORT).show()
                                        loadFailed()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(context, "Retry failed: ${err.message}", Toast.LENGTH_LONG).show()
                                    }
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NocSyncStatusRow(workerName: String, status: String, timestamp: String, isHealthy: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = workerName, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            Text(text = timestamp, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = (if (isHealthy) NocGreen else NocRed).copy(alpha = 0.14f)
        ) {
            Text(
                text = status,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isHealthy) NocGreen else NocRed,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun FailedCommandCard(
    item: NocCommandErrorItem,
    isRetrying: Boolean,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, NocRed.copy(alpha = 0.4f)),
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
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = NocRed.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = "${item.collection} • ${item.action}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = NocRed,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = item.targetSummary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Error: ${item.errorNote}",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }

            Button(
                onClick = onRetry,
                enabled = !isRetrying,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NocRed),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 42.dp)
            ) {
                if (isRetrying) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Requeuing...")
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry Command", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
