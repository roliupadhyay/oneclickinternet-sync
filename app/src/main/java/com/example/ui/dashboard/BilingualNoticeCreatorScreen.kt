package com.example.ui.dashboard

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BilingualNotice
import com.example.data.model.NoticeConstants
import com.example.data.model.NoticeTargetAudience
import com.example.data.model.NoticeType
import com.example.data.model.PublishNoticeResult
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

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
        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.50f)),
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFFF59E0B).copy(alpha = 0.16f),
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
                    .background(Color(0xFFF59E0B).copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Campaign,
                    contentDescription = "Send Bilingual Alert or Plan Offer Pop-Up",
                    tint = Color(0xFFD97706),
                    modifier = Modifier.size(23.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "📢 Send Bilingual Alert / Plan Offer Pop-Up",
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
                            .background(if (activeNoticesCount > 0) Color(0xFF10B981) else MaterialTheme.colorScheme.outline)
                    )
                    Text(
                        text = if (activeNoticesCount > 0) {
                            "$activeNoticesCount Active Pop-Up(s) • English + मराठी FCM Push"
                        } else {
                            "Broadcast or Single User ID • English + मराठी FCM Push"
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
                color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Send",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD97706)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = null,
                        tint = Color(0xFFD97706),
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
    onHideNotice: suspend (String) -> Result<Unit>,
    onDeleteNotice: suspend (String) -> Result<Unit>
) {
    BackHandler { onBack() }

    val scope = rememberCoroutineScope()
    var targetAudience by remember { mutableStateOf(NoticeTargetAudience.BROADCAST) }
    var targetUserId by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(NoticeType.SERVICE_ALERT) }
    var selectedArea by remember { mutableStateOf(NoticeConstants.KALYAN_EAST_AREAS.first()) }
    var areaDropdownExpanded by remember { mutableStateOf(false) }

    val defaultTemplate = NoticeConstants.QUICK_TEMPLATES.first()
    var titleEn by remember { mutableStateOf(defaultTemplate.titleEn) }
    var titleMr by remember { mutableStateOf(defaultTemplate.titleMr) }
    var messageEn by remember { mutableStateOf(defaultTemplate.messageEn) }
    var messageMr by remember { mutableStateOf(defaultTemplate.messageMr) }

    var isPublishing by remember { mutableStateOf(false) }
    var busyNoticeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var statusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val activeNotices = remember(notices) { notices.filter { it.active } }
    val hiddenNotices = remember(notices) { notices.filter { !it.active } }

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
                            text = "Bilingual Alert & Offer Creator",
                            fontSize = 16.sp,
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
                                    .background(Color(0xFF10B981))
                            )
                            Text(
                                text = "(default) DB • notices + Lock-Screen FCM",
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
            if (statusBanner != null) {
                val (isOk, msg) = statusBanner!!
                item(key = "status_banner") {
                    Surface(
                        color = if (isOk) Color(0xFFECFDF5) else MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isOk) Color(0xFF10B981).copy(alpha = 0.5f) else MaterialTheme.colorScheme.error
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
                                tint = if (isOk) Color(0xFF047857) else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (isOk) Color(0xFF065F46) else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { statusBanner = null }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss status",
                                    tint = if (isOk) Color(0xFF065F46) else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // 1. TARGET AUDIENCE SELECTOR (Broadcast vs Single User ID)
            item(key = "target_audience_card") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "1. Target Audience Selector",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NoticeTargetAudience.entries.forEach { option ->
                                val selected = targetAudience == option
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 68.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { targetAudience = option }
                                        .testTag("audience_${option.name.lowercase()}"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                    border = BorderStroke(
                                        1.5.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = if (option == NoticeTargetAudience.BROADCAST) "🌐 All / Area" else "👤 Single User ID",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (option == NoticeTargetAudience.BROADCAST) {
                                                "Topic: all_customers"
                                            } else {
                                                "Topic: customer_{userId}"
                                            },
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (targetAudience == NoticeTargetAudience.SINGLE_USER) {
                            OutlinedTextField(
                                value = targetUserId,
                                onValueChange = { targetUserId = it; statusBanner = null },
                                label = { Text("Target User ID") },
                                placeholder = { Text("e.g. OCF102") },
                                leadingIcon = { Icon(Icons.Default.PersonSearch, contentDescription = null) },
                                supportingText = {
                                    val cleanId = targetUserId.trim().ifBlank { "{userId}" }
                                    Text("Sends strictly to FCM topic \"customer_$cleanId\" & shows pop-up ONLY to $cleanId.")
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
                                            selected = targetUserId.trim().equals(uid, ignoreCase = true),
                                            onClick = { targetUserId = uid },
                                            label = { Text(uid, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. TYPE SELECTOR + KALYAN EAST AREA DROPDOWN + 1-TAP QUICK BILINGUAL TEMPLATES
            item(key = "composer_controls_card") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "2. Alert / Offer Type & Area (421306)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        // Type Selector
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NoticeType.entries.forEach { nType ->
                                val selected = selectedType == nType
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedType = nType },
                                    label = {
                                        Text(
                                            text = nType.label,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    modifier = Modifier.testTag("notice_type_${nType.key}")
                                )
                            }
                        }

                        // Kalyan East (421306) Area Dropdown
                        ExposedDropdownMenuBox(
                            expanded = areaDropdownExpanded,
                            onExpandedChange = { areaDropdownExpanded = !areaDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = selectedArea,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Kalyan East (421306) Area") },
                                leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = areaDropdownExpanded) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                                    .fillMaxWidth()
                                    .testTag("kalyan_east_area_dropdown")
                            )
                            ExposedDropdownMenu(
                                expanded = areaDropdownExpanded,
                                onDismissRequest = { areaDropdownExpanded = false }
                            ) {
                                NoticeConstants.KALYAN_EAST_AREAS.forEach { areaOption ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = areaOption,
                                                fontWeight = if (areaOption == selectedArea) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            selectedArea = areaOption
                                            areaDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        // 1-Tap Quick Bilingual Templates (English + Marathi)
                        Text(
                            text = "1-Tap Quick Bilingual Templates (English + मराठी)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NoticeConstants.QUICK_TEMPLATES.forEach { tpl ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            selectedType = tpl.type
                                            titleEn = tpl.titleEn
                                            titleMr = tpl.titleMr
                                            messageEn = tpl.messageEn
                                            messageMr = tpl.messageMr
                                            statusBanner = null
                                        }
                                        .testTag("template_${tpl.id}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = tpl.chipLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Tap to Fill",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Text(
                                            text = tpl.bilingualPreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. EDITABLE ENGLISH + MARATHI TITLE & MESSAGE BOXES + PUBLISH BUTTON
            item(key = "bilingual_inputs_card") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "3. Bilingual Message Composer (English + मराठी)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        OutlinedTextField(
                            value = titleEn,
                            onValueChange = { titleEn = it },
                            label = { Text("English Title") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notice_title_en_input")
                        )

                        OutlinedTextField(
                            value = titleMr,
                            onValueChange = { titleMr = it },
                            label = { Text("मराठी शीर्षक (Marathi Title)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notice_title_mr_input")
                        )

                        OutlinedTextField(
                            value = messageEn,
                            onValueChange = { messageEn = it },
                            label = { Text("English Message") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notice_message_en_input")
                        )

                        OutlinedTextField(
                            value = messageMr,
                            onValueChange = { messageMr = it },
                            label = { Text("मराठी संदेश (Marathi Message)") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notice_message_mr_input")
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = {
                                if (targetAudience == NoticeTargetAudience.SINGLE_USER && targetUserId.isBlank()) {
                                    statusBanner = false to "Please enter a Target User ID (e.g. OCF102) for single-customer delivery."
                                } else {
                                    isPublishing = true
                                    statusBanner = null
                                    val finalUserId = if (targetAudience == NoticeTargetAudience.SINGLE_USER) {
                                        targetUserId.trim()
                                    } else {
                                        ""
                                    }
                                    scope.launch {
                                        val result = onPublishNotice(
                                            finalUserId,
                                            selectedArea,
                                            selectedType,
                                            titleEn,
                                            titleMr,
                                            messageEn,
                                            messageMr
                                        )
                                        isPublishing = false
                                        result.fold(
                                            onSuccess = { pub ->
                                                statusBanner = true to buildString {
                                                    append("Published live to Firestore (notices/${pub.noticeId}) • Topic: ${pub.fcmTopic}. ")
                                                    append(pub.pushStatusNote)
                                                }
                                            },
                                            onFailure = { err ->
                                                statusBanner = false to (err.localizedMessage ?: "Failed to publish pop-up notice.")
                                            }
                                        )
                                    }
                                }
                            },
                            enabled = !isPublishing,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("publish_bilingual_notice_button")
                        ) {
                            if (isPublishing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Publishing & Sending Push...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "🚀 Publish Pop-Up & Send Lock-Screen Push",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 4. ACTIVE POP-UPS / NOTICES LIST
            item(key = "active_notices_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Active Pop-Ups (${activeNotices.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${hiddenNotices.size} Hidden",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (activeNotices.isEmpty()) {
                item(key = "no_active_notices") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No active customer pop-ups right now. Compose above and tap Publish to push an English + मराठी alert.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(activeNotices, key = { it.id }) { notice ->
                    val isBusy = busyNoticeIds.contains(notice.id)
                    ActiveNoticeCard(
                        notice = notice,
                        isBusy = isBusy,
                        onHide = {
                            busyNoticeIds = busyNoticeIds + notice.id
                            scope.launch {
                                val res = onHideNotice(notice.id)
                                busyNoticeIds = busyNoticeIds - notice.id
                                res.fold(
                                    onSuccess = {
                                        statusBanner = true to "Pop-up removed & hidden immediately from customer screens."
                                    },
                                    onFailure = { err ->
                                        statusBanner = false to "Failed to hide pop-up: ${err.localizedMessage}"
                                    }
                                )
                            }
                        }
                    )
                }
            }

            if (hiddenNotices.isNotEmpty()) {
                item(key = "hidden_notices_header") {
                    Text(
                        text = "Recently Hidden / Past Notices (${hiddenNotices.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(hiddenNotices.take(5), key = { "hidden_${it.id}" }) { notice ->
                    val isBusy = busyNoticeIds.contains(notice.id)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = notice.titleEn.ifBlank { notice.titleMr },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (notice.isSingleUser) "User: ${notice.targetUserId}" else notice.area,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                enabled = !isBusy,
                                onClick = {
                                    busyNoticeIds = busyNoticeIds + notice.id
                                    scope.launch {
                                        onDeleteNotice(notice.id)
                                        busyNoticeIds = busyNoticeIds - notice.id
                                    }
                                }
                            ) {
                                Text("Delete", color = MaterialTheme.colorScheme.error, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveNoticeCard(
    notice: BilingualNotice,
    isBusy: Boolean,
    onHide: () -> Unit
) {
    val dateLabel = remember(notice.createdAt) {
        try {
            SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(notice.createdAt.toDate())
        } catch (_: Exception) {
            "Just now"
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.45f))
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
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = notice.noticeType.shortLabel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (notice.isSingleUser) Color(0xFF7C3AED).copy(alpha = 0.14f) else Color(0xFF0284C7).copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (notice.isSingleUser) {
                            "👤 Single User: ${notice.targetUserId}"
                        } else {
                            "🌐 Broadcast: ${notice.area}"
                        },
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (notice.isSingleUser) Color(0xFF7C3AED) else Color(0xFF0284C7),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "Topic: ${notice.resolvedFcmTopic}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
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

            OutlinedButton(
                onClick = onHide,
                enabled = !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("hide_notice_button_${notice.id}")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = "🗑️ Remove / Hide Pop-Up",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
