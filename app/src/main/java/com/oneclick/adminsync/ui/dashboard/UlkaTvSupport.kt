package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry

private val UlkaPurple = Color(0xFF7C3AED)
private val UlkaIndigo = Color(0xFF4F46E5)
private val UlkaGreen = Color(0xFF059669)
private val UlkaAmber = Color(0xFFD97706)
private val UlkaWhatsApp = Color(0xFF16A34A)

object UlkaTvHelper {
    const val ULKA_LITE_PACKAGE = "tv.ulka.ulkalite"
    const val MY_ULKA_TV_PACKAGE = "com.ulkatv.ulka"

    data class AppInstallStatus(
        val packageName: String,
        val displayName: String,
        val isInstalled: Boolean,
        val versionName: String = ""
    )

    fun checkInstalled(
        context: Context,
        packageName: String,
        displayName: String
    ): AppInstallStatus {
        return try {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            AppInstallStatus(
                packageName = packageName,
                displayName = displayName,
                isInstalled = true,
                versionName = info.versionName.orEmpty()
            )
        } catch (_: Exception) {
            AppInstallStatus(
                packageName = packageName,
                displayName = displayName,
                isInstalled = false,
                versionName = ""
            )
        }
    }

    fun launchOrOpenPlayStore(
        context: Context,
        packageName: String,
        displayName: String
    ) {
        val launchIntent = runCatching {
            context.packageManager.getLaunchIntentForPackage(packageName)
        }.getOrNull()

        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val started = runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
            if (started) return
        }

        // Fallback to Play Store app, then web browser URL
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$packageName")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedMarket = runCatching {
            context.startActivity(marketIntent)
            true
        }.getOrDefault(false)

        if (!openedMarket) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(webIntent)
            }.onFailure {
                Toast.makeText(
                    context,
                    "Unable to open $displayName or Play Store.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            Toast.makeText(
                context,
                "$displayName is not installed. Opening Play Store...",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun buildWhatsAppMessage(
        customerName: String,
        userId: String,
        isActive: Boolean,
        subscriberId: String,
        boxMac: String
    ): String {
        val statusLabel = if (isActive) "ACTIVE ✅" else "INACTIVE / PENDING ⏳"
        return buildString {
            appendLine("📺 *OneClick Internet — ULKA TV Details*")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("👤 Customer: ${customerName.ifBlank { "Valued Customer" }}")
            if (userId.isNotBlank()) {
                appendLine("🆔 User ID: $userId")
            }
            appendLine("📡 ULKA TV Status: *$statusLabel*")
            if (subscriberId.isNotBlank()) {
                appendLine("🎟 Subscriber ID: `$subscriberId`")
            }
            if (boxMac.isNotBlank()) {
                appendLine("🔌 Box MAC: `$boxMac`")
            }
            appendLine()
            appendLine("📲 *Download ULKA TV Apps:*")
            appendLine("• Ulka Lite: https://play.google.com/store/apps/details?id=$ULKA_LITE_PACKAGE")
            appendLine("• My ULKA TV: https://play.google.com/store/apps/details?id=$MY_ULKA_TV_PACKAGE")
            appendLine()
            append("Thank you for choosing OneClick Internet Broadband Services! 🚀")
        }
    }

    fun shareDetailsOnWhatsApp(
        context: Context,
        customerName: String,
        mobile: String,
        userId: String,
        isActive: Boolean,
        subscriberId: String,
        boxMac: String
    ) {
        val message = buildWhatsAppMessage(customerName, userId, isActive, subscriberId, boxMac)
        val digits = mobile.filter { it.isDigit() }
        val normalizedPhone = when {
            digits.length == 10 -> "91$digits"
            digits.length > 10 -> digits.takeLast(12)
            else -> ""
        }

        if (normalizedPhone.isNotBlank()) {
            val directIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://wa.me/$normalizedPhone?text=${Uri.encode(message)}")
            ).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val openedDirect = runCatching {
                context.startActivity(directIntent)
                true
            }.getOrDefault(false)
            if (openedDirect) return
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            setPackage("com.whatsapp")
        }
        val openedWa = runCatching {
            context.startActivity(shareIntent)
            true
        }.getOrDefault(false)
        if (!openedWa) {
            val chooser = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                },
                "Share ULKA TV Details"
            )
            runCatching { context.startActivity(chooser) }
                .onFailure {
                    Toast.makeText(context, "Unable to open WhatsApp or share sheet.", Toast.LENGTH_SHORT).show()
                }
        }
    }
}

@Composable
fun UlkaTvDiagnosticsCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var ulkaLiteStatus by remember {
        mutableStateOf(
            UlkaTvHelper.checkInstalled(
                context,
                UlkaTvHelper.ULKA_LITE_PACKAGE,
                "Ulka Lite"
            )
        )
    }
    var myUlkaStatus by remember {
        mutableStateOf(
            UlkaTvHelper.checkInstalled(
                context,
                UlkaTvHelper.MY_ULKA_TV_PACKAGE,
                "My ULKA TV"
            )
        )
    }

    fun refreshStatuses() {
        ulkaLiteStatus = UlkaTvHelper.checkInstalled(
            context,
            UlkaTvHelper.ULKA_LITE_PACKAGE,
            "Ulka Lite"
        )
        myUlkaStatus = UlkaTvHelper.checkInstalled(
            context,
            UlkaTvHelper.MY_ULKA_TV_PACKAGE,
            "My ULKA TV"
        )
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStatuses()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ulka_tv_diagnostics_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.2.dp, UlkaPurple.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            UlkaPurple.copy(alpha = 0.10f),
                            Color.Transparent
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(UlkaPurple),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LiveTv,
                            contentDescription = "ULKA TV Test & Diagnostics",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "📺 ULKA TV Test & Diagnostics",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Verify streaming directly on OneClick Internet",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = {
                        refreshStatuses()
                        Toast.makeText(context, "ULKA TV app status refreshed", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("ulka_diagnostics_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh ULKA TV install status",
                        tint = UlkaPurple,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Status Badges Row
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UlkaAppStatusRow(status = ulkaLiteStatus)
                UlkaAppStatusRow(status = myUlkaStatus)
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        UlkaTvHelper.launchOrOpenPlayStore(
                            context = context,
                            packageName = UlkaTvHelper.ULKA_LITE_PACKAGE,
                            displayName = "Ulka Lite"
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UlkaPurple,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("launch_ulka_lite_button")
                ) {
                    Text(
                        text = if (ulkaLiteStatus.isInstalled) "▶ Launch Ulka Lite Test" else "▶ Install Ulka Lite",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        lineHeight = 13.sp
                    )
                }

                OutlinedButton(
                    onClick = {
                        UlkaTvHelper.launchOrOpenPlayStore(
                            context = context,
                            packageName = UlkaTvHelper.MY_ULKA_TV_PACKAGE,
                            displayName = "My ULKA TV"
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, UlkaIndigo.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("open_my_ulka_tv_button")
                ) {
                    Text(
                        text = if (myUlkaStatus.isInstalled) "⚙️ Open My ULKA TV" else "⚙️ Get My ULKA TV",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = UlkaIndigo,
                        maxLines = 2,
                        lineHeight = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun UlkaAppStatusRow(status: UlkaTvHelper.AppInstallStatus) {
    val badgeBg = if (status.isInstalled) UlkaGreen.copy(alpha = 0.14f) else UlkaAmber.copy(alpha = 0.16f)
    val badgeFg = if (status.isInstalled) UlkaGreen else UlkaAmber
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = status.displayName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = status.packageName,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = badgeBg
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (status.isInstalled) Icons.Default.CheckCircle else Icons.Default.Download,
                        contentDescription = if (status.isInstalled) "Installed" else "Not installed",
                        tint = badgeFg,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (status.isInstalled) {
                            if (status.versionName.isNotBlank()) "Installed • v${status.versionName}" else "Installed"
                        } else {
                            "Not Installed"
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun UlkaTvAddOnFormFields(
    ulkaTvActive: Boolean,
    onUlkaTvActiveChange: (Boolean) -> Unit,
    ulkaSubscriberId: String,
    onUlkaSubscriberIdChange: (String) -> Unit,
    ulkaBoxMac: String,
    onUlkaBoxMacChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = UlkaPurple.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, UlkaPurple.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = "ULKA TV Add-On",
                        tint = UlkaPurple,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "ULKA TV Add-On",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (ulkaTvActive) "Active on customer account" else "Inactive",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (ulkaTvActive) UlkaGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = ulkaTvActive,
                    onCheckedChange = { if (enabled) onUlkaTvActiveChange(it) },
                    enabled = enabled,
                    modifier = Modifier.testTag("ulka_tv_active_switch")
                )
            }

            OutlinedTextField(
                value = ulkaSubscriberId,
                onValueChange = onUlkaSubscriberIdChange,
                label = { Text("ULKA Subscriber ID") },
                placeholder = { Text("e.g. ULKA-102938") },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ulka_subscriber_id_input")
            )

            OutlinedTextField(
                value = ulkaBoxMac,
                onValueChange = { onUlkaBoxMacChange(it.uppercase()) },
                label = { Text("ULKA Box / TV MAC") },
                placeholder = { Text("AA:BB:CC:DD:EE:FF") },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ulka_box_mac_input")
            )
        }
    }
}

@Composable
fun UlkaTvCustomerProfileCard(
    entry: UnifiedCustomerEntry,
    isSaving: Boolean,
    statusMessage: Pair<Boolean, String>?,
    onQuickToggleActive: ((active: Boolean, subscriberId: String, boxMac: String) -> Unit)? = null,
    onSaveAndShareWhatsApp: (active: Boolean, subscriberId: String, boxMac: String) -> Unit
) {
    var ulkaTvActive by remember(entry.id, entry.ulkaTvActive) { mutableStateOf(entry.ulkaTvActive) }
    var ulkaSubscriberId by remember(entry.id, entry.ulkaSubscriberId) { mutableStateOf(entry.ulkaSubscriberId) }
    var ulkaBoxMac by remember(entry.id, entry.ulkaBoxMac) { mutableStateOf(entry.ulkaBoxMac) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.2.dp, UlkaPurple.copy(alpha = 0.42f)),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("profile_ulka_tv_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = UlkaPurple,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "📺 ULKA TV Add-On",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (ulkaTvActive) UlkaGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (ulkaTvActive) "ACTIVE" else "INACTIVE",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (ulkaTvActive) UlkaGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            UlkaTvAddOnFormFields(
                ulkaTvActive = ulkaTvActive,
                onUlkaTvActiveChange = { newActive ->
                    ulkaTvActive = newActive
                    onQuickToggleActive?.invoke(
                        newActive,
                        ulkaSubscriberId.trim(),
                        ulkaBoxMac.trim().uppercase()
                    )
                },
                ulkaSubscriberId = ulkaSubscriberId,
                onUlkaSubscriberIdChange = { ulkaSubscriberId = it },
                ulkaBoxMac = ulkaBoxMac,
                onUlkaBoxMacChange = { ulkaBoxMac = it },
                enabled = !isSaving
            )

            if (statusMessage != null) {
                val (ok, text) = statusMessage
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (ok) UlkaGreen else MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = {
                    onSaveAndShareWhatsApp(
                        ulkaTvActive,
                        ulkaSubscriberId.trim(),
                        ulkaBoxMac.trim().uppercase()
                    )
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = UlkaWhatsApp,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("profile_save_share_ulka_whatsapp_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving ULKA Details...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Save & Share ULKA Details on WhatsApp",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
