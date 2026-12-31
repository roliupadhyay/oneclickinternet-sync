package com.oneclick.adminsync.ui.dashboard

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.oneclick.adminsync.data.model.CctvCameraItem
import com.oneclick.adminsync.data.model.GenieAcsDevice
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.ui.components.TopRightHomeButton
import kotlinx.coroutines.launch
import java.util.Locale

private val CctvAccentTeal = Color(0xFF0D9488)
private val CctvOnlineGreen = Color(0xFF059669)
private val CctvAmber = Color(0xFFD97706)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CctvCamerasScreen(
    cameras: List<CctvCameraItem>,
    customers: List<UnifiedCustomerEntry>,
    genieDevices: List<GenieAcsDevice>,
    repository: OneClickRepository,
    onBack: () -> Unit,
    onHome: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingCamera by remember { mutableStateOf<CctvCameraItem?>(null) }
    var forwardingCameraId by remember { mutableStateOf<String?>(null) }
    var deletingCameraId by remember { mutableStateOf<String?>(null) }

    val filtered = remember(cameras, searchQuery, selectedFilter) {
        cameras.filter { cam ->
            val matchesFilter = when (selectedFilter) {
                "Active" -> cam.isActive
                "DVR" -> cam.channelNo > 1 || cam.cameraModel.contains("DVR", ignoreCase = true) || cam.cameraModel.contains("NVR", ignoreCase = true)
                "IP Cam" -> cam.channelNo == 1 && !cam.cameraModel.contains("DVR", ignoreCase = true)
                else -> true
            }
            val q = searchQuery.trim().lowercase(Locale.ROOT)
            val matchesQuery = q.isBlank() ||
                cam.cctvName.lowercase(Locale.ROOT).contains(q) ||
                cam.customerName.lowercase(Locale.ROOT).contains(q) ||
                cam.ipAddress.lowercase(Locale.ROOT).contains(q) ||
                cam.userId.lowercase(Locale.ROOT).contains(q) ||
                cam.cameraModel.lowercase(Locale.ROOT).contains(q) ||
                cam.streamUrl.lowercase(Locale.ROOT).contains(q)
            matchesFilter && matchesQuery
        }.sortedByDescending { it.timestamp.seconds }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "cctv_screen_back_button"
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Customer CCTV & Cameras",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${cameras.size} camera(s) • router_commands forward_camera",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    TopRightHomeButton(
                        onClick = onHome,
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "cctv_screen_home_button"
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingCamera = null
                    showAddDialog = true
                },
                containerColor = CctvAccentTeal,
                contentColor = Color.White,
                modifier = Modifier.testTag("cctv_fab_add")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add CCTV Camera")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Info Card
            item(key = "cctv_header_card") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CctvAccentTeal.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, CctvAccentTeal.copy(alpha = 0.32f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = null, tint = CctvAccentTeal)
                            Text(
                                text = "Installation & Port Forwarding",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Link wireless IP cameras or 4/8/16-Ch DVR/NVR channels to customer accounts and trigger 1-tap port forwarding (forward_camera) on their GenieACS ONT router.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Mobile Data & Port Forwarding Guide Card
            item(key = "cctv_mobile_guide_card") {
                CctvMobileDataGuideCard()
            }

            // Filter Chips
            item(key = "cctv_filters") {
                val filters = listOf("All", "Active", "IP Cam", "DVR")
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(filters, key = { it }) { tab ->
                        val isSelected = selectedFilter == tab
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedFilter = tab },
                            label = { Text(tab, fontSize = 11.5.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium) },
                            modifier = Modifier.testTag("cctv_filter_${tab.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }

            // Search Bar
            item(key = "cctv_search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search camera name, IP, model, customer...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cctv_search_input")
                )
            }

            if (filtered.isEmpty()) {
                item(key = "cctv_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.VideocamOff, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
                            Text(text = "No CCTV cameras found", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(text = "Tap + below to add a camera or DVR channel.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(filtered, key = { "cctv_${it.uniqueKey}" }) { cam ->
                    val matchedCustomer = customers.firstOrNull { c ->
                        c.id == cam.userId || c.userId.equals(cam.userId, ignoreCase = true) || c.name.equals(cam.customerName, ignoreCase = true)
                    }
                    val matchedRouter = genieDevices.firstOrNull { dev ->
                        (matchedCustomer != null && dev.matchesCustomer(matchedCustomer)) || dev.displaySerial.equals(cam.userId, ignoreCase = true)
                    }
                    val isForwarding = forwardingCameraId == cam.id
                    val isDeleting = deletingCameraId == cam.id

                    CctvCameraCard(
                        camera = cam,
                        matchedCustomer = matchedCustomer,
                        matchedRouter = matchedRouter,
                        isForwarding = isForwarding,
                        isDeleting = isDeleting,
                        onForward = {
                            if (!isForwarding) {
                                forwardingCameraId = cam.id
                                scope.launch {
                                    val res = repository.forwardCctvCamera(
                                        camera = cam,
                                        device = matchedRouter,
                                        customer = matchedCustomer
                                    )
                                    forwardingCameraId = null
                                    res.fold(
                                        onSuccess = { cmdId ->
                                            Toast.makeText(context, "📹 Forward Camera queued ($cmdId)", Toast.LENGTH_LONG).show()
                                        },
                                        onFailure = { err ->
                                            Toast.makeText(context, "Forward failed: ${err.message}", Toast.LENGTH_LONG).show()
                                        }
                                    )
                                }
                            }
                        },
                        onEdit = {
                            editingCamera = cam
                            showAddDialog = true
                        },
                        onDelete = {
                            if (!isDeleting) {
                                deletingCameraId = cam.id
                                scope.launch {
                                    val res = repository.deleteCctvCamera(cam)
                                    deletingCameraId = null
                                    res.fold(
                                        onSuccess = { Toast.makeText(context, "Camera deleted", Toast.LENGTH_SHORT).show() },
                                        onFailure = { err -> Toast.makeText(context, "Delete failed: ${err.message}", Toast.LENGTH_LONG).show() }
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddEditCctvCameraDialog(
            initialCamera = editingCamera,
            customers = customers,
            genieDevices = genieDevices,
            repository = repository,
            onDismiss = {
                showAddDialog = false
                editingCamera = null
            },
            onSaved = {
                showAddDialog = false
                editingCamera = null
                Toast.makeText(context, "CCTV Camera saved successfully!", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun CctvCameraCard(
    camera: CctvCameraItem,
    matchedCustomer: UnifiedCustomerEntry?,
    matchedRouter: GenieAcsDevice?,
    isForwarding: Boolean,
    isDeleting: Boolean,
    onForward: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, CctvAccentTeal.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cctv_card_${camera.uniqueKey}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CctvAccentTeal.copy(alpha = 0.14f),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Videocam, contentDescription = null, tint = CctvAccentTeal, modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = camera.displayTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val custLabel = camera.customerName.ifBlank { matchedCustomer?.name.orEmpty() }
                    if (custLabel.isNotBlank()) {
                        Text(
                            text = "Customer: $custLabel",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CctvAccentTeal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    color = CctvOnlineGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "Ch ${camera.channelNo}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = CctvOnlineGreen,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Camera actions")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit Camera") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = CctvAccentTeal) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Camera", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CctvInfoLine("IP & Port", camera.displayIpPort, mono = true)
                    CctvInfoLine("Model / Type", camera.displayModel)
                    if (camera.streamUrl.isNotBlank()) {
                        CctvInfoLine("Stream / RTSP", camera.streamUrl, mono = true)
                    }
                    if (matchedRouter != null) {
                        CctvInfoLine("ONT Router", "${matchedRouter.displaySerial} (${matchedRouter.displayManufacturerModel})")
                    }
                }
            }

            Button(
                onClick = onForward,
                enabled = !isForwarding && !isDeleting,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CctvAccentTeal,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("cctv_forward_button_${camera.uniqueKey}")
            ) {
                if (isForwarding) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Forwarding Port...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.Router, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("1-Tap Forward Camera (router_commands)", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CctvInfoLine(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(
            text = value,
            fontSize = 11.5.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditCctvCameraDialog(
    initialCamera: CctvCameraItem?,
    customers: List<UnifiedCustomerEntry>,
    genieDevices: List<GenieAcsDevice>,
    repository: OneClickRepository,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var cctvName by remember(initialCamera) { mutableStateOf(initialCamera?.cctvName ?: "IP Camera 1") }
    var ipAddress by remember(initialCamera) { mutableStateOf(initialCamera?.ipAddress ?: "192.168.1.108") }
    var portStr by remember(initialCamera) { mutableStateOf(initialCamera?.port?.toString() ?: "554") }
    var channelStr by remember(initialCamera) { mutableStateOf(initialCamera?.channelNo?.toString() ?: "1") }
    var streamUrl by remember(initialCamera) { mutableStateOf(initialCamera?.streamUrl ?: "") }
    var username by remember(initialCamera) { mutableStateOf(initialCamera?.username ?: "admin") }
    var password by remember(initialCamera) { mutableStateOf(initialCamera?.password ?: "") }
    var cameraModel by remember(initialCamera) { mutableStateOf(initialCamera?.cameraModel ?: "Hikvision IP Cam") }

    var selectedCustomer by remember(initialCamera) {
        mutableStateOf(customers.firstOrNull { it.id == initialCamera?.userId || it.userId == initialCamera?.userId })
    }
    var customerDropdownExpanded by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 540.dp)
                .testTag("add_edit_cctv_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initialCamera == null) "📹 Add CCTV Camera / DVR" else "Edit CCTV Camera",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    IconButton(onClick = { if (!isSaving) onDismiss() }) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer) {
                        Text(text = errorText!!, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
                    }
                }

                // Select Customer Dropdown
                if (customers.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = customerDropdownExpanded,
                        onExpandedChange = { customerDropdownExpanded = !customerDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedCustomer?.let { "${it.name} (${it.userId.ifBlank { it.mobile }})" } ?: "Select Customer Account",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Linked Customer") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = customerDropdownExpanded) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = customerDropdownExpanded,
                            onDismissRequest = { customerDropdownExpanded = false }
                        ) {
                            customers.take(50).forEach { cust ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(cust.name, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                            Text("${cust.userId.ifBlank { cust.mobile }} • ${cust.fullAddress.take(30)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    },
                                    onClick = {
                                        selectedCustomer = cust
                                        customerDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = cctvName,
                    onValueChange = { cctvName = it },
                    label = { Text("Camera Name / Channel Label") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = ipAddress,
                        onValueChange = { ipAddress = it },
                        label = { Text("Camera IP Address") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f)
                    )
                    OutlinedTextField(
                        value = portStr,
                        onValueChange = { portStr = it },
                        label = { Text("Port (554/80)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.9f)
                    )
                    OutlinedTextField(
                        value = channelStr,
                        onValueChange = { channelStr = it },
                        label = { Text("Ch #") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(0.8f)
                    )
                }

                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it },
                    label = { Text("RTSP Stream URL (Optional)") },
                    placeholder = { Text("e.g. rtsp://192.168.1.108:554/stream1") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Username") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = cameraModel,
                    onValueChange = { cameraModel = it },
                    label = { Text("Camera Model / Brand") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val ip = ipAddress.trim()
                            val name = cctvName.trim().ifBlank { "IP Camera" }
                            if (ip.isBlank()) {
                                errorText = "Camera IP Address is required."
                                return@Button
                            }
                            isSaving = true
                            errorText = null
                            scope.launch {
                                val item = CctvCameraItem(
                                    id = initialCamera?.id.orEmpty(),
                                    userId = selectedCustomer?.id ?: selectedCustomer?.userId ?: "cust_general",
                                    customerName = selectedCustomer?.name ?: "General Installation",
                                    cctvName = name,
                                    ipAddress = ip,
                                    port = portStr.trim().toIntOrNull() ?: 554,
                                    streamUrl = streamUrl.trim(),
                                    username = username.trim(),
                                    password = password,
                                    channelNo = channelStr.trim().toIntOrNull() ?: 1,
                                    cameraModel = cameraModel.trim().ifBlank { "IP Camera" },
                                    status = "Active"
                                )
                                val res = repository.saveCctvCamera(item)
                                isSaving = false
                                res.fold(
                                    onSuccess = { onSaved() },
                                    onFailure = { err -> errorText = err.message ?: "Failed to save camera." }
                                )
                            }
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CctvAccentTeal),
                        modifier = Modifier
                            .weight(1.4f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("cctv_save_dialog_button")
                    ) {
                        Text(if (isSaving) "Saving..." else "Save Camera", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CctvMobileDataGuideCard() {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CctvAccentTeal.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, CctvAccentTeal.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CellTower, contentDescription = null, tint = CctvAccentTeal)
                    Text(
                        text = "How Customer Cameras Work on 4G/5G Mobile Data",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand"
                    )
                }
            }
            Text(
                text = "When customers view CCTV cameras from their phones on 4G/5G mobile data away from home, the GenieACS router automatically sets up port forwarding (forward_camera) mapping WAN port to camera RTSP/ONVIF port.",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (expanded) {
                HorizontalDivider(color = CctvAccentTeal.copy(alpha = 0.2f))
                Text(
                    text = "Setup Steps:\n1) Connect camera / DVR to customer router LAN port.\n2) Assign static local IP (e.g. `192.168.1.100`) and RTSP port (`554`).\n3) Tap + below to link camera in OneClickAdmin_Sync.\n4) Tap 1-Tap Port Forwarding to push `forward_camera` command via GenieACS TR-069 instantly.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

