package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.BilingualNotice
import com.oneclick.adminsync.data.model.NoticeConstants
import com.oneclick.adminsync.data.model.NoticeType
import com.oneclick.adminsync.data.model.PublishNoticeResult
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private val NoticeEmerald = Color(0xFF10B981)
private val NoticeAmber = Color(0xFFF59E0B)
private val NoticeAmberText = Color(0xFFD97706)
private val NoticeBroadcastBlue = Color(0xFF0284C7)
private val NoticeSingleViolet = Color(0xFF7C3AED)

private data class PickedNoticeAttachment(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val badgeLabel: String
)

private fun inspectPickedAttachment(context: Context, uri: Uri): PickedNoticeAttachment {
    var name = "Selected File"
    var size = -1L
    try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
    } catch (_: Exception) {
    }
    val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
    val lower = name.lowercase(Locale.ROOT)
    val badge = when {
        mime.contains("android.package-archive") || lower.endsWith(".apk") -> "APK"
        mime.contains("pdf") || lower.endsWith(".pdf") -> "PDF"
        mime.startsWith("image/") ||
            lower.endsWith(".png") ||
            lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") -> "IMAGE"
        else -> "FILE"
    }
    return PickedNoticeAttachment(
        uri = uri,
        displayName = name,
        sizeBytes = size,
        badgeLabel = badge
    )
}

private fun formatFileSizeLabel(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${(bytes / 1024L)} KB"
        else -> String.format(Locale.US, "%.2f MB", bytes.toDouble() / (1024.0 * 1024.0))
    }
}

@Composable
fun BilingualNoticeCreatorButton(
    activeNoticesCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("open_bilingual_notice_creator_button"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, NoticeAmber.copy(alpha = 0.50f)),
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            NoticeAmber.copy(alpha = 0.16f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NoticeAmber.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Campaign,
                    contentDescription = "Push Notification and Alert Manager",
                    tint = NoticeAmberText,
                    modifier = Modifier.size(23.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "📢 Push Notification & Alert Manager",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (activeNoticesCount > 0) NoticeEmerald else MaterialTheme.colorScheme.outline)
                    )
                    Text(
                        text = if (activeNoticesCount > 0) {
                            "$activeNoticesCount Live Alert(s) • Custom Message + File/APK Push"
                        } else {
                            "Custom Message + File/PDF/Image/APK • Auto-Delete on OFF"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                color = NoticeAmber.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Manage",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = NoticeAmberText
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = null,
                        tint = NoticeAmberText,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BilingualNoticeCreatorScreen(
    notices: List<BilingualNotice>,
    knownUserIds: List<String>,
    onBack: () -> Unit,
    onHome: () -> Unit = onBack,
    onPublishNotice: suspend (
        targetUserId: String,
        area: String,
        type: NoticeType,
        titleEn: String,
        titleMr: String,
        messageEn: String,
        messageMr: String,
        attachmentUri: Uri?,
        onUploadProgress: (Int) -> Unit
    ) -> Result<PublishNoticeResult>,
    onDeleteNotice: suspend (String) -> Result<Unit>,
    onDeleteNoticesByIds: suspend (List<String>) -> Result<Int> = { ids ->
        var count = 0
        var lastError: Throwable? = null
        for (id in ids) {
            val r = onDeleteNotice(id)
            if (r.isSuccess) count++ else lastError = r.exceptionOrNull()
        }
        if (lastError != null && count == 0) Result.failure(lastError) else Result.success(count)
    },
    onDeleteAllNotices: suspend () -> Result<Int> = {
        onDeleteNoticesByIds(notices.map { it.id })
    }
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val broadcastNotices = remember(notices) { notices.filter { !it.isSingleUser } }
    val singleUserNotices = remember(notices) { notices.filter { it.isSingleUser } }

    // Section A: All Customers Notification (Broadcast / Area) state — clean unrestricted inputs
    var broadcastSectionEnabled by remember { mutableStateOf(true) }
    var broadcastType by remember { mutableStateOf(NoticeType.SERVICE_ALERT) }
    var broadcastArea by remember { mutableStateOf(NoticeConstants.KALYAN_EAST_AREAS.first()) }
    var broadcastAreaExpanded by remember { mutableStateOf(false) }
    var broadcastTitleEn by remember { mutableStateOf("") }
    var broadcastTitleMr by remember { mutableStateOf("") }
    var broadcastMessageEn by remember { mutableStateOf("") }
    var broadcastMessageMr by remember { mutableStateOf("") }
    var showBroadcastMarathiFields by remember { mutableStateOf(false) }
    var broadcastAttachment by remember { mutableStateOf<PickedNoticeAttachment?>(null) }
    var broadcastUploadProgress by remember { mutableIntStateOf(0) }
    var isSendingBroadcast by remember { mutableStateOf(false) }
    var isClearingBroadcast by remember { mutableStateOf(false) }

    // Section B: Single Customer Notification (1 User ID) state — clean unrestricted inputs
    var singleSectionEnabled by remember { mutableStateOf(true) }
    var singleTargetUserId by remember { mutableStateOf("") }
    var singleType by remember { mutableStateOf(NoticeType.PERSONAL_REMINDER) }
    var singleTitleEn by remember { mutableStateOf("") }
    var singleTitleMr by remember { mutableStateOf("") }
    var singleMessageEn by remember { mutableStateOf("") }
    var singleMessageMr by remember { mutableStateOf("") }
    var showSingleMarathiFields by remember { mutableStateOf(false) }
    var singleAttachment by remember { mutableStateOf<PickedNoticeAttachment?>(null) }
    var singleUploadProgress by remember { mutableIntStateOf(0) }
    var isSendingSingle by remember { mutableStateOf(false) }
    var isClearingSingle by remember { mutableStateOf(false) }

    var busyNoticeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isDeletingAll by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val broadcastFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            broadcastAttachment = inspectPickedAttachment(context, uri)
            statusBanner = null
        }
    }

    val singleFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            singleAttachment = inspectPickedAttachment(context, uri)
            statusBanner = null
        }
    }

    LaunchedEffect(broadcastNotices.size) {
        if (broadcastNotices.isNotEmpty()) broadcastSectionEnabled = true
    }
    LaunchedEffect(singleUserNotices.size) {
        if (singleUserNotices.isNotEmpty()) singleSectionEnabled = true
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "notice_creator_back_button"
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Push & Alert Manager",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(NoticeEmerald)
                            )
                            Text(
                                text = "Alerts, Files & Offers",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    com.oneclick.adminsync.ui.components.TopRightHomeButton(
                        onClick = onHome,
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "notice_creator_home_button"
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Summary + Prominent "🗑️ Delete All Old Notifications" Action Bar
            item(key = "top_delete_all_bar") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.42f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = NoticeBroadcastBlue.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "📢 All: ${broadcastNotices.size}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NoticeBroadcastBlue,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    maxLines = 1
                                )
                            }
                            Surface(
                                color = NoticeSingleViolet.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "👤 Single: ${singleUserNotices.size}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NoticeSingleViolet,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    maxLines = 1
                                )
                            }
                            Surface(
                                color = NoticeEmerald.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Total: ${notices.size}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NoticeEmerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    maxLines = 1
                                )
                            }
                        }

                        Button(
                            onClick = { showDeleteAllConfirm = true },
                            enabled = !isDeletingAll && notices.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("delete_all_notices_button")
                        ) {
                            if (isDeletingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onError
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Deleting All Notifications...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(19.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (notices.isNotEmpty()) {
                                        "🗑️ Delete All Old Notifications (${notices.size})"
                                    } else {
                                        "🗑️ Delete All Old Notifications"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (statusBanner != null) {
                val (isOk, msg) = statusBanner!!
                item(key = "status_banner") {
                    Surface(
                        color = if (isOk) NoticeEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isOk) NoticeEmerald.copy(alpha = 0.5f) else MaterialTheme.colorScheme.error
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isOk) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (isOk) NoticeEmerald else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (isOk) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { statusBanner = null }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss status",
                                    tint = if (isOk) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // SECTION A — 📢 All Customers Notification (Broadcast / Area)
            // =========================================================================
            item(key = "section_a_broadcast") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.2.dp,
                        if (broadcastSectionEnabled) NoticeBroadcastBlue.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.testTag("section_all_customers_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NoticeBroadcastBlue.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Campaign,
                                    contentDescription = null,
                                    tint = NoticeBroadcastBlue,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "📢 All Customers Notification",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Broadcast / Area • ${broadcastNotices.size} active • OFF deletes all broadcast",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (isClearingBroadcast) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                Switch(
                                    checked = broadcastSectionEnabled,
                                    onCheckedChange = { turnedOn ->
                                        if (turnedOn) {
                                            broadcastSectionEnabled = true
                                        } else {
                                            broadcastSectionEnabled = false
                                            val idsToDelete = broadcastNotices.map { it.id }
                                            if (idsToDelete.isNotEmpty()) {
                                                isClearingBroadcast = true
                                                scope.launch {
                                                    val res = onDeleteNoticesByIds(idsToDelete)
                                                    isClearingBroadcast = false
                                                    res.fold(
                                                        onSuccess = { count ->
                                                            statusBanner = true to "All Customers master switch turned OFF — permanently deleted $count broadcast notification(s) from Firestore."
                                                        },
                                                        onFailure = { err ->
                                                            statusBanner = false to "Failed to delete broadcast notifications: ${err.localizedMessage}"
                                                        }
                                                    )
                                                }
                                            } else {
                                                statusBanner = true to "All Customers notification section turned OFF (no active broadcast notices to delete)."
                                            }
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = NoticeEmerald
                                    ),
                                    modifier = Modifier
                                        .semantics { contentDescription = "All Customers notification master switch" }
                                        .testTag("master_switch_all_customers")
                                )
                            }
                        }

                        AnimatedVisibility(visible = broadcastSectionEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                ExposedDropdownMenuBox(
                                    expanded = broadcastAreaExpanded,
                                    onExpandedChange = { broadcastAreaExpanded = !broadcastAreaExpanded }
                                ) {
                                    OutlinedTextField(
                                        value = broadcastArea,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Area (All Kalyan East or Specific)") },
                                        leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = broadcastAreaExpanded) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                                            .fillMaxWidth()
                                            .testTag("broadcast_area_dropdown")
                                    )
                                    ExposedDropdownMenu(
                                        expanded = broadcastAreaExpanded,
                                        onDismissRequest = { broadcastAreaExpanded = false }
                                    ) {
                                        NoticeConstants.KALYAN_EAST_AREAS.forEach { areaOption ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = areaOption,
                                                        fontWeight = if (areaOption == broadcastArea) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                onClick = {
                                                    broadcastArea = areaOption
                                                    broadcastAreaExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    NoticeType.entries.forEach { nType ->
                                        FilterChip(
                                            selected = broadcastType == nType,
                                            onClick = { broadcastType = nType },
                                            label = { Text(nType.shortLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    NoticeConstants.QUICK_TEMPLATES.forEach { tpl ->
                                        AssistChip(
                                            onClick = {
                                                broadcastType = tpl.type
                                                broadcastTitleEn = tpl.titleEn
                                                broadcastTitleMr = tpl.titleMr
                                                broadcastMessageEn = tpl.messageEn
                                                broadcastMessageMr = tpl.messageMr
                                                showBroadcastMarathiFields = true
                                                statusBanner = null
                                            },
                                            label = { Text(tpl.chipLabel, fontSize = 11.sp) }
                                        )
                                    }
                                    if (broadcastTitleEn.isNotBlank() || broadcastMessageEn.isNotBlank() || broadcastTitleMr.isNotBlank() || broadcastMessageMr.isNotBlank()) {
                                        AssistChip(
                                            onClick = {
                                                broadcastTitleEn = ""
                                                broadcastTitleMr = ""
                                                broadcastMessageEn = ""
                                                broadcastMessageMr = ""
                                            },
                                            label = { Text("🧹 Clear Text", fontSize = 11.sp) }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = broadcastTitleEn,
                                    onValueChange = { broadcastTitleEn = it },
                                    label = { Text("Title (English / हिंदी / मराठी)") },
                                    placeholder = { Text("Type any custom title...") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("broadcast_title_en_input")
                                )
                                OutlinedTextField(
                                    value = broadcastMessageEn,
                                    onValueChange = { broadcastMessageEn = it },
                                    label = { Text("Message (English / हिंदी / मराठी)") },
                                    placeholder = { Text("Type any custom message freely...") },
                                    minLines = 3,
                                    maxLines = 6,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("broadcast_message_en_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { showBroadcastMarathiFields = !showBroadcastMarathiFields },
                                        modifier = Modifier.testTag("toggle_broadcast_marathi_fields")
                                    ) {
                                        Icon(
                                            imageVector = if (showBroadcastMarathiFields) Icons.Default.ExpandLess else Icons.Default.Translate,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (showBroadcastMarathiFields) "Hide Extra Marathi Fields" else "➕ Separate Marathi Title / Message (Optional)",
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = showBroadcastMarathiFields) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = broadcastTitleMr,
                                            onValueChange = { broadcastTitleMr = it },
                                            label = { Text("मराठी शीर्षक (Optional Marathi Title)") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("broadcast_title_mr_input")
                                        )
                                        OutlinedTextField(
                                            value = broadcastMessageMr,
                                            onValueChange = { broadcastMessageMr = it },
                                            label = { Text("मराठी संदेश (Optional Marathi Message)") },
                                            minLines = 2,
                                            maxLines = 4,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("broadcast_message_mr_input")
                                        )
                                    }
                                }

                                NoticeAttachmentPickerBlock(
                                    picked = broadcastAttachment,
                                    isUploading = isSendingBroadcast && broadcastAttachment != null,
                                    uploadProgress = broadcastUploadProgress,
                                    accentColor = NoticeBroadcastBlue,
                                    pickerTestTag = "broadcast_attach_file_button",
                                    clearTestTag = "broadcast_clear_file_button",
                                    onPickClick = { broadcastFilePickerLauncher.launch(arrayOf("*/*")) },
                                    onClearClick = { broadcastAttachment = null }
                                )

                                Button(
                                    onClick = {
                                        isSendingBroadcast = true
                                        broadcastUploadProgress = 0
                                        statusBanner = null
                                        scope.launch {
                                            val pickedUri = broadcastAttachment?.uri
                                            val result = onPublishNotice(
                                                "",
                                                broadcastArea,
                                                broadcastType,
                                                broadcastTitleEn,
                                                broadcastTitleMr,
                                                broadcastMessageEn,
                                                broadcastMessageMr,
                                                pickedUri,
                                                { pct -> broadcastUploadProgress = pct }
                                            )
                                            isSendingBroadcast = false
                                            result.fold(
                                                onSuccess = { pub ->
                                                    broadcastAttachment = null
                                                    broadcastUploadProgress = 0
                                                    val attachInfo = if (pub.attachmentName.isNotBlank()) {
                                                        " • Attached: ${pub.attachmentName}"
                                                    } else ""
                                                    statusBanner = true to "Broadcast sent live (notices/${pub.noticeId}) • Topic: ${pub.fcmTopic}$attachInfo. ${pub.pushStatusNote}"
                                                },
                                                onFailure = { err ->
                                                    broadcastUploadProgress = 0
                                                    statusBanner = false to (err.localizedMessage ?: "Failed to send broadcast notification.")
                                                }
                                            )
                                        }
                                    },
                                    enabled = !isSendingBroadcast && !isClearingBroadcast,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NoticeBroadcastBlue,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 50.dp)
                                        .testTag("send_all_customers_notice_button")
                                ) {
                                    if (isSendingBroadcast) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (broadcastAttachment != null && broadcastUploadProgress in 1..99) {
                                                "Uploading File ($broadcastUploadProgress%)..."
                                            } else {
                                                "Sending Broadcast..."
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        Icon(Icons.Default.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "🚀 Send to All Customers ($broadcastArea)",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // SECTION B — 👤 Single Customer Notification (1 User ID)
            // =========================================================================
            item(key = "section_b_single_user") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.2.dp,
                        if (singleSectionEnabled) NoticeSingleViolet.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.testTag("section_single_customer_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(NoticeSingleViolet.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = NoticeSingleViolet,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "👤 Single Customer Notification",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "1 User ID • ${singleUserNotices.size} active • OFF deletes all single alerts",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (isClearingSingle) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                Switch(
                                    checked = singleSectionEnabled,
                                    onCheckedChange = { turnedOn ->
                                        if (turnedOn) {
                                            singleSectionEnabled = true
                                        } else {
                                            singleSectionEnabled = false
                                            val idsToDelete = singleUserNotices.map { it.id }
                                            if (idsToDelete.isNotEmpty()) {
                                                isClearingSingle = true
                                                scope.launch {
                                                    val res = onDeleteNoticesByIds(idsToDelete)
                                                    isClearingSingle = false
                                                    res.fold(
                                                        onSuccess = { count ->
                                                            statusBanner = true to "Single Customer master switch turned OFF — permanently deleted $count targeted notification(s) from Firestore."
                                                        },
                                                        onFailure = { err ->
                                                            statusBanner = false to "Failed to delete single-customer notifications: ${err.localizedMessage}"
                                                        }
                                                    )
                                                }
                                            } else {
                                                statusBanner = true to "Single Customer notification section turned OFF (no active targeted notices to delete)."
                                            }
                                        }
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = NoticeEmerald
                                    ),
                                    modifier = Modifier
                                        .semantics { contentDescription = "Single Customer notification master switch" }
                                        .testTag("master_switch_single_customer")
                                )
                            }
                        }

                        AnimatedVisibility(visible = singleSectionEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                OutlinedTextField(
                                    value = singleTargetUserId,
                                    onValueChange = { singleTargetUserId = it; statusBanner = null },
                                    label = { Text("Customer User ID") },
                                    placeholder = { Text("Enter User ID") },
                                    leadingIcon = { Icon(Icons.Default.PersonSearch, contentDescription = null) },
                                    supportingText = {
                                        val cleanId = singleTargetUserId.trim()
                                        Text(
                                            if (cleanId.isNotBlank()) {
                                                "Delivers strictly to FCM topic \"customer_${cleanId.uppercase(Locale.ROOT)}\" & that customer only."
                                            } else {
                                                "Accepts any Customer User ID format."
                                            }
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("target_user_id_input")
                                )

                                if (knownUserIds.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        knownUserIds.take(12).forEach { uid ->
                                            FilterChip(
                                                selected = singleTargetUserId.trim().equals(uid, ignoreCase = true),
                                                onClick = { singleTargetUserId = uid },
                                                label = { Text(uid, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    NoticeType.entries.forEach { nType ->
                                        FilterChip(
                                            selected = singleType == nType,
                                            onClick = { singleType = nType },
                                            label = { Text(nType.shortLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    NoticeConstants.QUICK_TEMPLATES.forEach { tpl ->
                                        AssistChip(
                                            onClick = {
                                                singleType = tpl.type
                                                singleTitleEn = tpl.titleEn
                                                singleTitleMr = tpl.titleMr
                                                singleMessageEn = tpl.messageEn
                                                singleMessageMr = tpl.messageMr
                                                showSingleMarathiFields = true
                                                statusBanner = null
                                            },
                                            label = { Text(tpl.chipLabel, fontSize = 11.sp) }
                                        )
                                    }
                                    if (singleTitleEn.isNotBlank() || singleMessageEn.isNotBlank() || singleTitleMr.isNotBlank() || singleMessageMr.isNotBlank()) {
                                        AssistChip(
                                            onClick = {
                                                singleTitleEn = ""
                                                singleTitleMr = ""
                                                singleMessageEn = ""
                                                singleMessageMr = ""
                                            },
                                            label = { Text("🧹 Clear Text", fontSize = 11.sp) }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = singleTitleEn,
                                    onValueChange = { singleTitleEn = it },
                                    label = { Text("Title (English / हिंदी / मराठी)") },
                                    placeholder = { Text("Type any custom title...") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("single_title_en_input")
                                )
                                OutlinedTextField(
                                    value = singleMessageEn,
                                    onValueChange = { singleMessageEn = it },
                                    label = { Text("Message (English / हिंदी / मराठी)") },
                                    placeholder = { Text("Type any custom message freely...") },
                                    minLines = 3,
                                    maxLines = 6,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("single_message_en_input")
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { showSingleMarathiFields = !showSingleMarathiFields },
                                        modifier = Modifier.testTag("toggle_single_marathi_fields")
                                    ) {
                                        Icon(
                                            imageVector = if (showSingleMarathiFields) Icons.Default.ExpandLess else Icons.Default.Translate,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (showSingleMarathiFields) "Hide Extra Marathi Fields" else "➕ Separate Marathi Title / Message (Optional)",
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = showSingleMarathiFields) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = singleTitleMr,
                                            onValueChange = { singleTitleMr = it },
                                            label = { Text("मराठी शीर्षक (Optional Marathi Title)") },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("single_title_mr_input")
                                        )
                                        OutlinedTextField(
                                            value = singleMessageMr,
                                            onValueChange = { singleMessageMr = it },
                                            label = { Text("मराठी संदेश (Optional Marathi Message)") },
                                            minLines = 2,
                                            maxLines = 4,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("single_message_mr_input")
                                        )
                                    }
                                }

                                NoticeAttachmentPickerBlock(
                                    picked = singleAttachment,
                                    isUploading = isSendingSingle && singleAttachment != null,
                                    uploadProgress = singleUploadProgress,
                                    accentColor = NoticeSingleViolet,
                                    pickerTestTag = "single_attach_file_button",
                                    clearTestTag = "single_clear_file_button",
                                    onPickClick = { singleFilePickerLauncher.launch(arrayOf("*/*")) },
                                    onClearClick = { singleAttachment = null }
                                )

                                Button(
                                    onClick = {
                                        val cleanId = singleTargetUserId.trim()
                                        if (cleanId.isBlank()) {
                                            statusBanner = false to "Please enter a Customer User ID for single-customer delivery."
                                            return@Button
                                        }
                                        isSendingSingle = true
                                        singleUploadProgress = 0
                                        statusBanner = null
                                        scope.launch {
                                            val pickedUri = singleAttachment?.uri
                                            val result = onPublishNotice(
                                                cleanId,
                                                "Single Customer",
                                                singleType,
                                                singleTitleEn,
                                                singleTitleMr,
                                                singleMessageEn,
                                                singleMessageMr,
                                                pickedUri,
                                                { pct -> singleUploadProgress = pct }
                                            )
                                            isSendingSingle = false
                                            result.fold(
                                                onSuccess = { pub ->
                                                    singleAttachment = null
                                                    singleUploadProgress = 0
                                                    val attachInfo = if (pub.attachmentName.isNotBlank()) {
                                                        " • Attached: ${pub.attachmentName}"
                                                    } else ""
                                                    statusBanner = true to "Sent to User $cleanId (notices/${pub.noticeId}) • Topic: ${pub.fcmTopic}$attachInfo. ${pub.pushStatusNote}"
                                                },
                                                onFailure = { err ->
                                                    singleUploadProgress = 0
                                                    statusBanner = false to (err.localizedMessage ?: "Failed to send single-customer notification.")
                                                }
                                            )
                                        }
                                    },
                                    enabled = !isSendingSingle && !isClearingSingle,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NoticeSingleViolet,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 50.dp)
                                        .testTag("send_single_customer_notice_button")
                                ) {
                                    if (isSendingSingle) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (singleAttachment != null && singleUploadProgress in 1..99) {
                                                "Uploading File ($singleUploadProgress%)..."
                                            } else {
                                                "Sending to Customer..."
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "🚀 Send to Single Customer",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // =========================================================================
            // LIVE SENT NOTIFICATIONS LIST (INDIVIDUAL ON / OFF → AUTO-DELETE ON OFF)
            // =========================================================================
            item(key = "live_notices_header") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live Sent Notifications (${notices.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "OFF = Auto-Delete",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = "Toggling any switch to OFF permanently deletes that message and attached file immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (notices.isEmpty()) {
                item(key = "no_active_notices") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No notifications in Firestore right now. Send a Broadcast or Single Customer alert above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(notices, key = { it.id }) { notice ->
                    val isBusy = busyNoticeIds.contains(notice.id)
                    LiveNoticeSwitchCard(
                        notice = notice,
                        isBusy = isBusy,
                        onOpenAttachment = { url ->
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context,
                                    "Cannot open file link: ${e.localizedMessage}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onTurnOffAndDelete = {
                            busyNoticeIds = busyNoticeIds + notice.id
                            scope.launch {
                                val res = onDeleteNotice(notice.id)
                                busyNoticeIds = busyNoticeIds - notice.id
                                res.fold(
                                    onSuccess = {
                                        val who = if (notice.isSingleUser) {
                                            "Single User: ${notice.targetUserId}"
                                        } else {
                                            "All Customers"
                                        }
                                        statusBanner = true to "Turned OFF & permanently deleted ($who) from Firestore (notices/${notice.id})."
                                    },
                                    onFailure = { err ->
                                        statusBanner = false to "Failed to delete notification: ${err.localizedMessage}"
                                    }
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            title = {
                BackHandler { showDeleteAllConfirm = false }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TopLeftBackButton(
                        onClick = { showDeleteAllConfirm = false },
                        testTag = "delete_all_notices_back_button"
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text("Delete All Old Notifications?", fontWeight = FontWeight.Bold)
                    }
                }
            },
            text = {
                Text(
                    "This permanently deletes all ${notices.size} notification(s) and their attached files from the (default) Firestore DB (notices collection). They will vanish immediately from both the Website and OneClick Fiber Customer App."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        isDeletingAll = true
                        statusBanner = null
                        scope.launch {
                            val res = onDeleteAllNotices()
                            isDeletingAll = false
                            res.fold(
                                onSuccess = { count ->
                                    statusBanner = true to "Permanently deleted $count notification(s) from Firestore (notices)."
                                },
                                onFailure = { err ->
                                    statusBanner = false to "Failed to delete all notifications: ${err.localizedMessage}"
                                }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_all_notices_button")
                ) {
                    Text("Delete All (${notices.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun NoticeAttachmentPickerBlock(
    picked: PickedNoticeAttachment?,
    isUploading: Boolean,
    uploadProgress: Int,
    accentColor: Color,
    pickerTestTag: String,
    clearTestTag: String,
    onPickClick: () -> Unit,
    onClearClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onPickClick,
            enabled = !isUploading,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag(pickerTestTag)
        ) {
            Icon(
                imageVector = Icons.Default.AttachFile,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (picked == null) {
                    "📎 Attach File / PDF / Image / APK (Optional)"
                } else {
                    "📎 Change Attached File"
                },
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (picked != null) {
            Surface(
                color = accentColor.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = accentColor.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = picked.badgeLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = picked.displayName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sizeLabel = formatFileSizeLabel(picked.sizeBytes)
                            if (sizeLabel.isNotBlank()) {
                                Text(
                                    text = "$sizeLabel • Uploads to Firebase Storage (pushed_files/)",
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onClearClick,
                            enabled = !isUploading,
                            modifier = Modifier.testTag(clearTestTag)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove attached file",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isUploading) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { (uploadProgress.coerceIn(0, 100)) / 100f },
                                color = accentColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                            Text(
                                text = "Uploading to pushed_files/ ... ${uploadProgress.coerceIn(0, 100)}%",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveNoticeSwitchCard(
    notice: BilingualNotice,
    isBusy: Boolean,
    onOpenAttachment: (String) -> Unit,
    onTurnOffAndDelete: () -> Unit
) {
    val dateLabel = remember(notice.createdAt) {
        try {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(notice.createdAt.toDate())
        } catch (_: Exception) {
            "Just now"
        }
    }
    val accentColor = if (notice.isSingleUser) NoticeSingleViolet else NoticeBroadcastBlue

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        modifier = Modifier.testTag("notice_card_${notice.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = accentColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (notice.isSingleUser) {
                                "👤 Single User: ${notice.targetUserId}"
                            } else {
                                "📢 All Customers"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = notice.noticeType.shortLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = notice.active,
                            onCheckedChange = { _ -> onTurnOffAndDelete() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = NoticeEmerald
                            ),
                            modifier = Modifier
                                .semantics {
                                    contentDescription = "Turn OFF to permanently delete notification"
                                }
                                .testTag("notice_toggle_switch_${notice.id}")
                        )
                        IconButton(
                            onClick = onTurnOffAndDelete,
                            modifier = Modifier.testTag("delete_notice_button_${notice.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete notification permanently",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!notice.isSingleUser && notice.area.isNotBlank()) {
                    Text(
                        text = "• ${notice.area}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (notice.titleEn.isNotBlank() || notice.messageEn.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (notice.titleEn.isNotBlank()) {
                        Text(
                            text = notice.titleEn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (notice.messageEn.isNotBlank()) {
                        Text(
                            text = notice.messageEn,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (notice.titleMr.isNotBlank() || notice.messageMr.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (notice.titleMr.isNotBlank()) {
                            Text(
                                text = notice.titleMr,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (notice.messageMr.isNotBlank()) {
                            Text(
                                text = notice.messageMr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (notice.hasAttachment) {
                Surface(
                    color = accentColor.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenAttachment(notice.attachmentUrl) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = accentColor.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = notice.attachmentBadgeLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accentColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            text = "📎 ${notice.attachmentName.ifBlank { "Attached File" }}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Download attached file",
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
