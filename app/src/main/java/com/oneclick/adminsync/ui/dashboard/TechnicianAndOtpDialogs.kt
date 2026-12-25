package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.ui.components.TopLeftBackButton

data class TechnicianDispatchTarget(
    val collection: String,
    val docId: String,
    val customerName: String,
    val userId: String,
    val mobileNumber: String,
    val planOrIssue: String,
    val currentTechName: String = "",
    val currentTechPhone: String = ""
)

data class TechnicianPreset(
    val name: String,
    val phone: String = ""
)

object TechnicianHistoryStore {
    private const val PREFS_NAME = "oneclick_tech_prefs"
    private const val KEY_SAVED = "saved_technicians"

    fun loadSaved(context: Context): List<TechnicianPreset> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED, "") ?: ""
        return raw.split("\n")
            .mapNotNull { line ->
                val parts = line.split("|")
                val n = parts.getOrNull(0)?.trim().orEmpty()
                val p = parts.getOrNull(1)?.trim().orEmpty()
                if (n.isNotBlank()) TechnicianPreset(n, p) else null
            }
    }

    fun saveTechnician(context: Context, name: String, phone: String) {
        val cleanName = name.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isBlank()) return
        val existing = loadSaved(context).filterNot { it.name.equals(cleanName, ignoreCase = true) }
        val updated = (listOf(TechnicianPreset(cleanName, cleanPhone)) + existing).take(12)
        val encoded = updated.joinToString("\n") { "${it.name}|${it.phone}" }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED, encoded)
            .apply()
    }
}

@Composable
fun TechnicianStatusStrip(
    technicianName: String,
    technicianPhone: String,
    technicianStatus: String,
    otpVerified: Boolean,
    isCompleted: Boolean,
    isBooking: Boolean
) {
    val hasTech = technicianName.isNotBlank() || technicianStatus.equals("Technician Assigned", ignoreCase = true)
    if (!hasTech && !otpVerified && !isCompleted) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasTech) {
            Surface(
                color = Color(0xFF1E3A8A).copy(alpha = 0.35f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Engineering,
                        contentDescription = null,
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = buildString {
                            append(technicianName.ifBlank { technicianStatus.ifBlank { "Technician Assigned" } })
                            if (technicianPhone.isNotBlank()) append(" • ").append(technicianPhone)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF93C5FD),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (isCompleted || otpVerified) {
            Surface(
                color = Color(0xFF064E3B),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Verified,
                        contentDescription = null,
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isBooking) "Installed & Active" else "Resolved (OTP)",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF34D399),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun BookingTicketActionButtons(
    isBooking: Boolean,
    isCompleted: Boolean,
    isTechnicianAssigned: Boolean,
    docId: String,
    onAssignTechnician: () -> Unit,
    onOpenOtpVerify: () -> Unit
) {
    if (isCompleted) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            color = Color(0xFF064E3B).copy(alpha = 0.75f),
            shape = RoundedCornerShape(10.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Verified,
                    contentDescription = "OTP Verified",
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBooking) "✅ Installed & Active (OTP Verified)" else "✅ Resolved (OTP Verified)",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF34D399),
                    fontWeight = FontWeight.Bold
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalButton(
            onClick = onAssignTechnician,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("assign_tech_btn_$docId")
        ) {
            Icon(
                imageVector = Icons.Default.Engineering,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isTechnicianAssigned) "👷 Reassign Technician" else "👷 Assign Technician",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Button(
            onClick = onOpenOtpVerify,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF0284C7),
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("otp_complete_btn_$docId")
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "🔐 Enter Customer 4-Digit OTP to Complete",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AssignTechnicianDialog(
    target: TechnicianDispatchTarget,
    recentTechnicians: List<TechnicianPreset>,
    isSaving: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onConfirm: (technicianName: String, technicianPhone: String) -> Unit
) {
    val context = LocalContext.current
    var techName by remember(target.docId) { mutableStateOf(target.currentTechName) }
    var techPhone by remember(target.docId) { mutableStateOf(target.currentTechPhone) }
    var localError by remember(target.docId) { mutableStateOf<String?>(null) }

    val quickList = remember(recentTechnicians, context) {
        val merged = LinkedHashMap<String, TechnicianPreset>()
        TechnicianHistoryStore.loadSaved(context).forEach { p ->
            merged[p.name.lowercase()] = p
        }
        recentTechnicians.forEach { p ->
            val k = p.name.lowercase()
            if (p.name.isNotBlank() && !merged.containsKey(k)) {
                merged[k] = p
            }
        }
        if (merged.isEmpty()) {
            listOf(
                TechnicianPreset("Kalyan East Field Tech", ""),
                TechnicianPreset("Senior Fiber Engineer", "")
            )
        } else {
            merged.values.toList()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            BackHandler(enabled = !isSaving) { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopLeftBackButton(
                    onClick = { if (!isSaving) onDismiss() },
                    enabled = !isSaving,
                    testTag = "assign_tech_back_button"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Engineering,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "👷 Assign Technician",
                        fontWeight = FontWeight.Bold
                    )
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = if (target.collection == "bookings") "₹300 New Connection Booking" else "Support Ticket",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${target.customerName} (${target.mobileNumber.ifBlank { target.userId }})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (target.planOrIssue.isNotBlank()) {
                            Text(
                                text = target.planOrIssue,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = "Quick Select Technician",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(quickList, key = { "${it.name}_${it.phone}" }) { preset ->
                        val isSelected = techName.equals(preset.name, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                techName = preset.name
                                if (preset.phone.isNotBlank()) {
                                    techPhone = preset.phone
                                }
                                localError = null
                            },
                            label = {
                                Text(
                                    text = if (preset.phone.isNotBlank()) "${preset.name} (${preset.phone})" else preset.name,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = techName,
                    onValueChange = {
                        techName = it
                        localError = null
                    },
                    label = { Text("Technician Name *") },
                    placeholder = { Text("Enter technician full name") },
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assign_tech_name_input")
                )

                OutlinedTextField(
                    value = techPhone,
                    onValueChange = { techPhone = it },
                    label = { Text("Technician Phone (Optional)") },
                    placeholder = { Text("e.g. 9876543210") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assign_tech_phone_input")
                )

                val displayError = localError ?: errorText
                if (displayError != null) {
                    Text(
                        text = displayError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                onClick = {
                    if (techName.isBlank()) {
                        localError = "Please enter or select a technician name."
                        return@Button
                    }
                    TechnicianHistoryStore.saveTechnician(context, techName, techPhone)
                    onConfirm(techName.trim(), techPhone.trim())
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("confirm_assign_tech_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Assigning...")
                } else {
                    Text("Assign & Sync Live", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isSaving,
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun OtpVerificationDialog(
    target: TechnicianDispatchTarget,
    isVerifying: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onVerifyOtp: (otp: String) -> Unit
) {
    var otpCode by remember(target.docId) { mutableStateOf("") }
    var localError by remember(target.docId) { mutableStateOf<String?>(null) }
    val isBooking = target.collection == "bookings"

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        title = {
            BackHandler(enabled = !isVerifying) { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TopLeftBackButton(
                    onClick = { if (!isVerifying) onDismiss() },
                    enabled = !isVerifying,
                    testTag = "otp_verify_back_button"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = Color(0xFF0284C7),
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "🔐 Enter Customer 4-Digit OTP to Complete",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp
                    )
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = if (isBooking) "Activate Connection → Installed & Active" else "Close Ticket → Resolved",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${target.customerName} (${target.mobileNumber.ifBlank { target.userId }})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (target.planOrIssue.isNotBlank()) {
                            Text(
                                text = target.planOrIssue,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = "Ask the customer for the 4-digit Completion OTP displayed in their OneClick Fiber app. Strictly verified against Firestore before closing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = otpCode,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(4)
                        otpCode = digits
                        localError = null
                    },
                    label = { Text("4-Digit Customer OTP") },
                    placeholder = { Text("• • • •") },
                    singleLine = true,
                    enabled = !isVerifying,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    textStyle = TextStyle(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        letterSpacing = 8.sp
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("otp_code_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { idx ->
                        val filled = idx < otpCode.length
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(width = 36.dp, height = 6.dp)
                                .background(
                                    color = if (filled) Color(0xFF0284C7) else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(3.dp)
                                )
                        )
                    }
                }

                val displayError = localError ?: errorText
                if (displayError != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = displayError,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .padding(10.dp)
                                .testTag("otp_error_text")
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = otpCode.length == 4 && !isVerifying,
                onClick = {
                    if (otpCode.length != 4) {
                        localError = "Enter all 4 digits of the customer OTP."
                        return@Button
                    }
                    onVerifyOtp(otpCode)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF16A34A),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("verify_otp_complete_button")
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Verifying...")
                } else {
                    Text(
                        text = if (isBooking) "Verify OTP & Activate" else "Verify OTP & Resolve",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isVerifying,
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
