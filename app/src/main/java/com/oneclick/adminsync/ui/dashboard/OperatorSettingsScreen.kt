package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.BuildConfig
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.ui.components.TopRightHomeButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OperatorSettingsScreen(
    repository: OneClickRepository,
    operatorId: String,
    customersCount: Int,
    paymentsCount: Int,
    logsCount: Int,
    testPaymentsCount: Int = 0,
    onBack: () -> Unit,
    onHome: () -> Unit = onBack,
    onOpenGateways: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDataCleared: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isResetting by remember { mutableStateOf(false) }
    var resetError by remember { mutableStateOf<String?>(null) }
    var resetProgressText by remember { mutableStateOf<String?>(null) }
    var lastResetSummary by remember { mutableStateOf<OneClickRepository.ResetCollectionsResult?>(null) }
    var serverOperators by remember { mutableStateOf<List<OneClickRepository.OperatorAccountSummary>>(emptyList()) }
    var isLoadingOperators by remember { mutableStateOf(false) }
    var operatorApiMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        isLoadingOperators = true
        repository.listOperatorsFromServer().fold(
            onSuccess = { list ->
                serverOperators = list
                operatorApiMessage = if (list.isEmpty()) "No active remote operator sessions reported." else null
            },
            onFailure = { err ->
                operatorApiMessage = "Operator API unavailable: ${err.message ?: "check server connection"}"
            }
        )
        isLoadingOperators = false
    }

    BackHandler(enabled = !isResetting) { onBack() }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = { if (!isResetting) onBack() },
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "operator_settings_back_button"
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Operator Settings",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "oneclick-internet • (default) DB",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    TopRightHomeButton(
                        onClick = { if (!isResetting) onHome() },
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "operator_settings_home_button"
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Account & Environment Overview
            item(key = "operator_account_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AdminPanelSettings,
                                    contentDescription = "Operator Account",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Operator ID: $operatorId",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "App Version: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenGateways,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_open_gateways_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Payment,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gateways", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                            }
                            OutlinedButton(
                                onClick = onCheckUpdate,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_check_update_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Updates", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }

            // Preserved Settings Info Card
            item(key = "preserved_settings_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = Color(0xFF059669),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Always Protected During Data Reset",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF059669)
                            )
                        }
                        Text(
                            text = "• app_config settings (promo banners, update config)\n" +
                                "• Payment gateway keys & PayU / Razorpay / Easebuzz modes\n" +
                                "• Server-managed operator accounts (/api/admin/operators)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            // Server-Managed Operator Accounts & Session Revocation
            item(key = "operator_sessions_card") {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Operator Sessions & Revocation",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                enabled = !isLoadingOperators,
                                onClick = {
                                    scope.launch {
                                        isLoadingOperators = true
                                        repository.listOperatorsFromServer().fold(
                                            onSuccess = { list ->
                                                serverOperators = list
                                                operatorApiMessage = if (list.isEmpty()) "No active remote operator sessions reported." else null
                                            },
                                            onFailure = { err ->
                                                operatorApiMessage = "Operator API unavailable: ${err.message ?: "check server connection"}"
                                            }
                                        )
                                        isLoadingOperators = false
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("refresh_operators_button")
                            ) {
                                Text("Refresh")
                            }
                        }

                        Text(
                            text = "Accounts and sessions are managed strictly on the server via /api/admin/operators. Revoking a session immediately signs out that device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (isLoadingOperators) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else if (operatorApiMessage != null) {
                            Text(
                                text = operatorApiMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        serverOperators.forEach { op ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(op.operatorId, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(
                                        "${op.role} • ${if (op.active) "Active" else "Revoked"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (op.active) Color(0xFF059669) else MaterialTheme.colorScheme.error
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            repository.revokeOperatorSessionOnServer(op.operatorId).fold(
                                                onSuccess = {
                                                    Toast.makeText(context, "Session revoked for ${op.operatorId}", Toast.LENGTH_SHORT).show()
                                                    serverOperators = serverOperators.map {
                                                        if (it.operatorId == op.operatorId) it.copy(active = false) else it
                                                    }
                                                },
                                                onFailure = { err ->
                                                    Toast.makeText(context, "Revoke failed: ${err.message}", Toast.LENGTH_LONG).show()
                                                }
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("revoke_operator_${op.operatorId}")
                                ) {
                                    Text("Revoke", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Last Reset Summary Banner
            if (lastResetSummary != null) {
                val summary = lastResetSummary!!
                item(key = "last_reset_summary") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_summary_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Reset Complete (${summary.totalDeleted} docs deleted)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                text = summary.deletedByCollection.entries.joinToString("  •  ") { (col, count) ->
                                    "$col: $count"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Today Collection = ₹0, This Month = ₹0, Total Customers = 0, Logs = 0, and Test History = 0. app_config and credentials were preserved.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            // Danger Zone: Password-Protected Reset All Data Card
            item(key = "danger_zone_reset_card") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("danger_zone_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteForever,
                                    contentDescription = "Danger Zone Reset",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Fresh Start Database Utility",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = "Requires Operator Password confirmation",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = "Permanently batch-deletes EVERY document from these (default) Firestore collections in project oneclick-internet:\n" +
                                "• customers & uploaded PDF doc records\n" +
                                "• payments — Paid, Unpaid, Failed, Refunded & all ₹10 / TEST / roshandemo test transactions\n" +
                                "• bookings, renewals & new_connections\n" +
                                "• customer_logs & leads\n" +
                                "• complaints (support tickets) & referrals (+1 Month FREE rewards)\n\n" +
                                "Strictly preserves app_config (gateway keys, operator password, app update version, promo banners) and resets Today Collection, This Month, Customers, Logs, and Test History to 0 immediately.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 18.sp
                        )

                        Button(
                            onClick = {
                                passwordInput = ""
                                passwordVisible = false
                                resetError = null
                                resetProgressText = null
                                showResetConfirmDialog = true
                            },
                            enabled = !isResetting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("reset_all_data_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "🗑️ Clear All Data (Reset to 0)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }
    }

    if (showResetConfirmDialog) {
        ResetAllDataConfirmDialog(
            repository = repository,
            title = "🗑️ Clear All Data (Reset to 0)?",
            confirmButtonText = "Confirm & Reset to 0",
            onDismiss = { showResetConfirmDialog = false },
            onResetSuccess = { summary ->
                lastResetSummary = summary
                onDataCleared()
                showResetConfirmDialog = false
                Toast.makeText(
                    context,
                    "Cleared ${summary.totalDeleted} documents. All records & test history reset to 0.",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }
}

@Composable
fun ResetAllDataConfirmDialog(
    repository: OneClickRepository,
    title: String = "🗑️ Clear All Data (Reset to 0)?",
    confirmButtonText: String = "Confirm & Reset to 0",
    onDismiss: () -> Unit,
    onResetSuccess: (OneClickRepository.ResetCollectionsResult) -> Unit
) {
    val scope = rememberCoroutineScope()
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isResetting by remember { mutableStateOf(false) }
    var resetError by remember { mutableStateOf<String?>(null) }
    var resetProgressText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {
            if (!isResetting) onDismiss()
        },
        modifier = Modifier.testTag("reset_data_confirm_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = "Warning",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "This action permanently deletes EVERY document in:\n" +
                        "• customers (all customers & uploaded PDF doc records)\n" +
                        "• payments (Paid, Unpaid, Failed, Refunded & all ₹10 / TEST / roshandemo transactions)\n" +
                        "• bookings, renewals, new_connections, extra_bills & extra_customer_bills\n" +
                        "• customer_logs, leads & customer_activities\n" +
                        "• complaints (support tickets) & referrals (+1 Month FREE rewards)\n\n" +
                        "ONLY app_config & operators are preserved.",
                    style = MaterialTheme.typography.bodySmall,
                    lineHeight = 17.sp
                )

                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        resetError = null
                    },
                    label = { Text("Enter Operator Password") },
                    placeholder = { Text("Operator password required") },
                    singleLine = true,
                    enabled = !isResetting,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    },
                    isError = resetError != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reset_password_input")
                )

                if (resetError != null) {
                    Text(
                        text = resetError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("reset_error_text")
                    )
                }

                if (isResetting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = resetProgressText ?: "Verifying password...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isResetting,
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("cancel_reset_data_button")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                enabled = !isResetting && passwordInput.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                onClick = {
                    isResetting = true
                    resetError = null
                    resetProgressText = "Verifying Operator Password..."
                    scope.launch {
                        val isValid = try {
                            repository.verifyOperatorPassword(passwordInput)
                        } catch (e: Exception) {
                            isResetting = false
                            resetProgressText = null
                            resetError = "Unable to verify password: ${e.message ?: "Check network"}"
                            return@launch
                        }

                        if (!isValid) {
                            isResetting = false
                            resetProgressText = null
                            resetError = "Incorrect Operator Password. Reset cancelled."
                            return@launch
                        }

                        resetProgressText = "Deleting collections in batches..."
                        val result = repository.resetAllCustomerAndPaymentData { col, deletedSoFar ->
                            scope.launch(Dispatchers.Main) {
                                resetProgressText = "Clearing $col ($deletedSoFar deleted)..."
                            }
                        }

                        isResetting = false
                        resetProgressText = null
                        result.fold(
                            onSuccess = { summary ->
                                passwordInput = ""
                                onResetSuccess(summary)
                            },
                            onFailure = { err ->
                                resetError = "Reset failed: ${err.message ?: "Firestore permission or network error"}"
                            }
                        )
                    }
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_reset_all_data_button")
            ) {
                Text(
                    text = if (isResetting) "Resetting..." else confirmButtonText,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
