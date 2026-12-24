package com.example.ui.dashboard

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BilingualNotice
import com.example.data.model.NoticeConstants
import com.example.data.model.NoticeType
import com.example.data.model.PublishNoticeResult
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private val NoticeEmerald = Color(0xFF10B981)
private val NoticeAmber = Color(0xFFF59E0B)
private val NoticeAmberText = Color(0xFFD97706)
private val NoticeBroadcastBlue = Color(0xFF0284C7)
private val NoticeSingleViolet = Color(0xFF7C3AED)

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
                            "$activeNoticesCount Live Alert(s) • All / Single + Auto-Delete on OFF"
                        } else {
                            "All Customers & Single User • Auto-Delete on OFF"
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
    onPublishNotice: suspend (
        targetUserId: String,
        area: String,
        type: NoticeType,
        titleEn: String,
        titleMr: String,
        messageEn: String,
        messageMr: String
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

    val scope = rememberCoroutineScope()

    val broadcastNotices = remember(notices) { notices.filter { !it.isSingleUser } }
    val singleUserNotices = remember(notices) { notices.filter { it.isSingleUser } }

    // Section A: All Customers Notification (Broadcast / Area) state
    var broadcastSectionEnabled by remember { mutableStateOf(true) }
    var broadcastType by remember { mutableStateOf(NoticeType.SERVICE_ALERT) }
    var broadcastArea by remember { mutableStateOf(NoticeConstants.KALYAN_EAST_AREAS.first()) }
    var broadcastAreaExpanded by remember { mutableStateOf(false) }
    val defaultBroadcastTpl = NoticeConstants.QUICK_TEMPLATES.first()
    var broadcastTitleEn by remember { mutableStateOf(defaultBroadcastTpl.titleEn) }
    var broadcastTitleMr by remember { mutableStateOf(defaultBroadcastTpl.titleMr) }
    var broadcastMessageEn by remember { mutableStateOf(defaultBroadcastTpl.messageEn) }
    var broadcastMessageMr by remember { mutableStateOf(defaultBroadcastTpl.messageMr) }
    var isSendingBroadcast by remember { mutableStateOf(false) }
    var isClearingBroadcast by remember { mutableStateOf(false) }

    // Section B: Single Customer Notification (1 User ID) state
    var singleSectionEnabled by remember { mutableStateOf(true) }
    var singleTargetUserId by remember { mutableStateOf("") }
    var singleType by remember { mutableStateOf(NoticeType.PERSONAL_REMINDER) }
    val defaultSingleTpl = NoticeConstants.QUICK_TEMPLATES.last()
    var singleTitleEn by remember { mutableStateOf(defaultSingleTpl.titleEn) }
    var singleTitleMr by remember { mutableStateOf(defaultSingleTpl.titleMr) }
    var singleMessageEn by remember { mutableStateOf(defaultSingleTpl.messageEn) }
    var singleMessageMr by remember { mutableStateOf(defaultSingleTpl.messageMr) }
    var isSendingSingle by remember { mutableStateOf(false) }
    var isClearingSingle by remember { mutableStateOf(false) }

    var busyNoticeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isDeletingAll by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    // Sync section toggles ON automatically whenever a new notice arrives from Firestore
    LaunchedEffect(broadcastNotices.size) {
        if (broadcastNotices.isNotEmpty()) broadcastSectionEnabled = true
    }
    LaunchedEffect(singleUserNotices.size) {
        if (singleUserNotices.isNotEmpty()) singleSectionEnabled = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("notice_creator_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Dashboard"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Push Notification & Alert Manager",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(NoticeEmerald)
                            )
                            Text(
                                text = "(default) DB • notices • Auto-Delete on OFF",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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

                                // Kalyan East (421306) Area Dropdown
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
                                            .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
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

                                // Type Chips + Quick Bilingual Templates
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
                                                statusBanner = null
                                            },
                                            label = { Text(tpl.chipLabel, fontSize = 11.sp) }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = broadcastTitleEn,
                                    onValueChange = { broadcastTitleEn = it },
                                    label = { Text("English Title") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("broadcast_title_en_input")
                                )
                                OutlinedTextField(
                                    value = broadcastTitleMr,
                                    onValueChange = { broadcastTitleMr = it },
                                    label = { Text("मराठी शीर्षक (Marathi Title)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("broadcast_title_mr_input")
                                )
                                OutlinedTextField(
                                    value = broadcastMessageEn,
                                    onValueChange = { broadcastMessageEn = it },
                                    label = { Text("English Message") },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("broadcast_message_en_input")
                                )
                                OutlinedTextField(
                                    value = broadcastMessageMr,
                                    onValueChange = { broadcastMessageMr = it },
                                    label = { Text("मराठी संदेश (Marathi Message)") },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("broadcast_message_mr_input")
                                )

                                Button(
                                    onClick = {
                                        isSendingBroadcast = true
                                        statusBanner = null
                                        scope.launch {
                                            val result = onPublishNotice(
                                                "",
                                                broadcastArea,
                                                broadcastType,
                                                broadcastTitleEn,
                                                broadcastTitleMr,
                                                broadcastMessageEn,
                                                broadcastMessageMr
                                            )
                                            isSendingBroadcast = false
                                            result.fold(
                                                onSuccess = { pub ->
                                                    statusBanner = true to "Broadcast sent live (notices/${pub.noticeId}) • Topic: ${pub.fcmTopic}. ${pub.pushStatusNote}"
                                                },
                                                onFailure = { err ->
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
                                        Text("Sending Broadcast...", fontWeight = FontWeight.Bold)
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
                                                "Delivers strictly to FCM topic \"customer_${cleanId.uppercase(java.util.Locale.ROOT)}\" & that customer only."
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

                                // Type Chips + Quick Bilingual Templates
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
                                                statusBanner = null
                                            },
                                            label = { Text(tpl.chipLabel, fontSize = 11.sp) }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = singleTitleEn,
                                    onValueChange = { singleTitleEn = it },
                                    label = { Text("English Title") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("single_title_en_input")
                                )
                                OutlinedTextField(
                                    value = singleTitleMr,
                                    onValueChange = { singleTitleMr = it },
                                    label = { Text("मराठी शीर्षक (Marathi Title)") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("single_title_mr_input")
                                )
                                OutlinedTextField(
                                    value = singleMessageEn,
                                    onValueChange = { singleMessageEn = it },
                                    label = { Text("English Message") },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("single_message_en_input")
                                )
                                OutlinedTextField(
                                    value = singleMessageMr,
                                    onValueChange = { singleMessageMr = it },
                                    label = { Text("मराठी संदेश (Marathi Message)") },
                                    minLines = 2,
                                    maxLines = 4,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("single_message_mr_input")
                                )

                                Button(
                                    onClick = {
                                        val cleanId = singleTargetUserId.trim()
                                        if (cleanId.isBlank()) {
                                            statusBanner = false to "Please enter a Customer User ID for single-customer delivery."
                                            return@Button
                                        }
                                        isSendingSingle = true
                                        statusBanner = null
                                        scope.launch {
                                            val result = onPublishNotice(
                                                cleanId,
                                                "Single Customer",
                                                singleType,
                                                singleTitleEn,
                                                singleTitleMr,
                                                singleMessageEn,
                                                singleMessageMr
                                            )
                                            isSendingSingle = false
                                            result.fold(
                                                onSuccess = { pub ->
                                                    statusBanner = true to "Sent to User $cleanId (notices/${pub.noticeId}) • Topic: ${pub.fcmTopic}. ${pub.pushStatusNote}"
                                                },
                                                onFailure = { err ->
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
                                        Text("Sending to Customer...", fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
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
                        text = "Toggling any switch to OFF permanently deletes that document from Firestore instantly.",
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
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete All Old Notifications?") },
            text = {
                Text(
                    "This permanently deletes all ${notices.size} notification(s) from the (default) Firestore DB (notices collection). They will vanish immediately from both the Website and OneClick Fiber Customer App."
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
private fun LiveNoticeSwitchCard(
    notice: BilingualNotice,
    isBusy: Boolean,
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

                // Individual ON / OFF Toggle Switch → OFF permanently deletes from Firestore immediately!
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Switch(
                        checked = notice.active,
                        onCheckedChange = { newState ->
                            if (!newState) {
                                onTurnOffAndDelete()
                            } else {
                                // Already active in list; even toggling off deletes permanently
                                onTurnOffAndDelete()
                            }
                        },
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
        }
    }
}
