package com.oneclick.adminsync.ui.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.oneclick.adminsync.ai.AiCopilotTarget
import com.oneclick.adminsync.data.model.BroadbandPlanCatalog
import com.oneclick.adminsync.data.model.BroadbandPlanOption
import com.oneclick.adminsync.data.model.CustomerDocumentItem
import com.oneclick.adminsync.data.model.GenieAcsDevice
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.OltOutageAlertsSnapshot
import com.oneclick.adminsync.data.model.SplitterBox
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.ui.components.TopRightHomeButton
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerProfileScreen(
    entry: UnifiedCustomerEntry,
    allDocuments: List<CustomerDocumentItem>,
    allTransactions: List<TransactionItem>,
    repository: OneClickRepository,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onDeleted: (UnifiedCustomerEntry) -> Unit,
    onOpenInvoice: (TransactionItem) -> Unit,
    onAssignTechnician: (UnifiedCustomerEntry) -> Unit,
    onOpenOtpVerify: (UnifiedCustomerEntry) -> Unit,
    splitterBoxes: List<SplitterBox> = emptyList(),
    allCustomers: List<UnifiedCustomerEntry> = emptyList(),
    plans: List<BroadbandPlanOption> = BroadbandPlanCatalog.DEFAULT_PLANS,
    oltOnus: List<OltOnuItem> = emptyList(),
    genieAcsDevices: List<GenieAcsDevice> = emptyList(),
    outageSnapshot: OltOutageAlertsSnapshot? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    var previewSource by remember { mutableStateOf<PreviewFileSource?>(null) }
    var previewingDoc by remember { mutableStateOf<CustomerDocumentItem?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isDeletingCustomer by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    var isTogglingKyc by remember { mutableStateOf(false) }
    var showUploadTypeSheet by remember { mutableStateOf(false) }
    var selectedDocType by remember { mutableStateOf("Aadhaar") }
    var isUploadingDoc by remember { mutableStateOf(false) }
    var docUploadStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var deletingDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showOntProvisionDialog by remember { mutableStateOf(false) }
    var isSendingPppoeCommand by remember { mutableStateOf(false) }
    var pppoeCommandStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showConfirmBlockPppoe by remember { mutableStateOf(false) }
    var showAssignSplitterDialog by remember { mutableStateOf(false) }
    var isSavingSplitter by remember { mutableStateOf(false) }
    var assignSplitterError by remember { mutableStateOf<String?>(null) }
    var showEditCustomerDialog by remember { mutableStateOf(false) }
    var isSavingCustomerEdit by remember { mutableStateOf(false) }
    var editCustomerError by remember { mutableStateOf<String?>(null) }
    var showKycCaptureSheet by remember { mutableStateOf(false) }
    var showAiCopilotDialog by remember { mutableStateOf(false) }
    var isTogglingGamingQos by remember { mutableStateOf(false) }
    var gamingQosFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var isSavingUlkaTv by remember { mutableStateOf(false) }
    var ulkaTvFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val matchedLiveOnu = remember(entry, oltOnus) {
        entry.findMatchedOltOnu(oltOnus)
    }
    val matchedGenieRouter = remember(entry, matchedLiveOnu, genieAcsDevices) {
        genieAcsDevices.firstOrNull { dev ->
            dev.matchesCustomer(entry) || (matchedLiveOnu != null && dev.matchesOnu(matchedLiveOnu))
        }
    }
    var gamingQosEnabled by remember(entry.id, entry.gamingModeEnabled, matchedGenieRouter?.isGamingQoSActive) {
        mutableStateOf(entry.isGamingQoSActive || (matchedGenieRouter?.isGamingQoSActive == true))
    }

    val entryUidLower = remember(entry.userId) { entry.userId.trim().lowercase(Locale.ROOT) }
    val entryMobile10 = remember(entry.mobile) { entry.safePhoneDigits.takeLast(10) }

    // Merge embedded customers/{userId}.documents (0-sec shared vault) + customer_documents collection (deduplicated)
    val matchedDocs = remember(entry.documents, allDocuments, entryUidLower, entryMobile10) {
        val seenKeys = mutableSetOf<String>()
        val combined = mutableListOf<CustomerDocumentItem>()
        entry.documents.forEach { doc ->
            val key = doc.documentUrl.ifBlank { doc.id }.trim().lowercase(Locale.ROOT)
            if (seenKeys.add(key)) combined.add(doc)
        }
        allDocuments.filter { doc ->
            val docUid = doc.userId.trim().lowercase(Locale.ROOT)
            val docMob10 = doc.mobileNumber.filter { it.isDigit() }.takeLast(10)
            (entryUidLower.isNotBlank() && docUid.isNotBlank() && docUid == entryUidLower) ||
                (entryMobile10.length >= 10 && docMob10.length >= 10 && docMob10 == entryMobile10)
        }.forEach { doc ->
            val key = doc.documentUrl.ifBlank { doc.id }.trim().lowercase(Locale.ROOT)
            if (seenKeys.add(key)) combined.add(doc)
        }
        combined.sortedByDescending { it.timestamp.seconds }
    }

    // Match all payments / bookings / renewals / UTR history belonging to this customer
    val matchedTransactions = remember(allTransactions, entryUidLower, entryMobile10, entry.id) {
        allTransactions.filter { txn ->
            val txnUid = txn.userId.trim().lowercase(Locale.ROOT)
            val txnMob10 = txn.mobileNumber.filter { it.isDigit() }.takeLast(10)
            txn.id == entry.id ||
                (entryUidLower.isNotBlank() && txnUid.isNotBlank() && txnUid == entryUidLower) ||
                (entryMobile10.length >= 10 && txnMob10.length >= 10 && txnMob10 == entryMobile10)
        }.sortedWith(
            compareByDescending<TransactionItem> { it.timestamp.seconds }
                .thenByDescending { it.timestamp.nanoseconds }
        )
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isUploadingDoc = true
        docUploadStatus = null
        scope.launch {
            val res = repository.uploadCustomerDocument(
                context = context,
                userId = entry.userId.ifBlank { entry.id },
                customerName = entry.name,
                mobileNumber = entry.mobile,
                documentType = selectedDocType,
                sourceUri = uri
            )
            isUploadingDoc = false
            res.fold(
                onSuccess = { uploaded ->
                    docUploadStatus = true to "Uploaded ${uploaded.fileName.ifBlank { selectedDocType }} live!"
                    Toast.makeText(context, "Document uploaded & synced to customer profile!", Toast.LENGTH_LONG).show()
                },
                onFailure = { err ->
                    docUploadStatus = false to (err.message ?: "Upload failed")
                    Toast.makeText(context, "Upload failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    BackHandler(enabled = !isDeletingCustomer && previewSource == null) { onBack() }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = { if (!isDeletingCustomer) onBack() },
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "customer_profile_back_button"
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Customer Profile",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.userId.ifBlank { entry.collectionLabel },
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    TopRightHomeButton(
                        onClick = { if (!isDeletingCustomer) onHome() },
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "customer_profile_home_button"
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
            // 1. Hero Header Card with Name, Badges, KYC Status, and Contact Actions
            item(key = "profile_hero") {
                val isKycVerified = entry.isKycVerified
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 1.dp,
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
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = entry.name.trim().take(1).uppercase(Locale.ROOT).ifBlank { "C" },
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = if (entry.isFiberApp) Color(0xFF431407) else Color(0xFF1E3A8A),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = entry.sourceShortBadge,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (entry.isFiberApp) Color(0xFFFB923C) else Color(0xFF93C5FD),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = entry.collectionLabel.uppercase(Locale.ROOT),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        // KYC Status, Photo Capture & 1-Tap Verify/Pending Switch
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isKycVerified) Color(0xFF10B981).copy(alpha = 0.12f)
                            else Color(0xFFF59E0B).copy(alpha = 0.14f),
                            border = BorderStroke(
                                1.dp,
                                if (isKycVerified) Color(0xFF10B981).copy(alpha = 0.45f)
                                else Color(0xFFF59E0B).copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                            imageVector = if (isKycVerified) Icons.Default.VerifiedUser else Icons.Default.HourglassTop,
                                            contentDescription = null,
                                            tint = if (isKycVerified) Color(0xFF059669) else Color(0xFFD97706),
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column {
                                            Text(
                                                text = if (isKycVerified) "KYC Verified ✓" else "KYC Pending",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isKycVerified) Color(0xFF059669) else Color(0xFFB45309)
                                            )
                                            val kycMetaLine = listOfNotNull(
                                                entry.displayKycIdType.takeIf { it.isNotBlank() },
                                                entry.kycIdLast4.takeIf { it.isNotBlank() }?.let { "•••• $it" }
                                            ).joinToString(" • ").ifBlank { "No KYC ID captured yet" }
                                            Text(
                                                text = kycMetaLine,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    FilledTonalButton(
                                        enabled = !isTogglingKyc,
                                        onClick = {
                                            isTogglingKyc = true
                                            scope.launch {
                                                val res = repository.updateCustomerKycStatus(
                                                    userId = entry.userId,
                                                    mobileNumber = entry.mobile,
                                                    customerName = entry.name,
                                                    verified = !isKycVerified,
                                                    knownCustomerDocId = if (entry.collection == "customers") entry.id else ""
                                                )
                                                isTogglingKyc = false
                                                res.fold(
                                                    onSuccess = {
                                                        val next = if (!isKycVerified) "KYC Verified" else "KYC Pending"
                                                        Toast.makeText(context, "${entry.name}: $next synced live!", Toast.LENGTH_SHORT).show()
                                                    },
                                                    onFailure = { err ->
                                                        Toast.makeText(context, "KYC update failed: ${err.message}", Toast.LENGTH_LONG).show()
                                                    }
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("profile_toggle_kyc_button")
                                    ) {
                                        Text(
                                            text = if (isTogglingKyc) "..." else if (isKycVerified) "Mark Pending" else "Quick Verify",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                if (entry.hasAnyKycPhotos) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            "Live Photo" to entry.safeKycLivePhotoUrl,
                                            "ID Front" to entry.safeKycIdFrontUrl,
                                            "ID Back" to entry.safeKycIdBackUrl
                                        ).forEach { (slotLabel, url) ->
                                            if (url.isNotBlank()) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(66.dp)
                                                        .clickable {
                                                            previewSource = PreviewFileSource.RemoteOrDataUrl(
                                                                url = url,
                                                                title = "$slotLabel (${entry.displayKycIdType.ifBlank { "KYC" }})",
                                                                subtitle = "${entry.name} • ${entry.userId.ifBlank { entry.mobile }}",
                                                                suggestedFileName = "${entry.name.replace(" ", "_")}_${slotLabel.replace(" ", "_")}.jpg",
                                                                isPdfHint = false
                                                            )
                                                        }
                                                ) {
                                                    Box(modifier = Modifier.fillMaxSize()) {
                                                        AsyncImage(
                                                            model = url,
                                                            contentDescription = slotLabel,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomCenter)
                                                                .fillMaxWidth()
                                                                .background(Color.Black.copy(alpha = 0.58f))
                                                                .padding(vertical = 2.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = slotLabel,
                                                                color = Color.White,
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Button(
                                    onClick = { showKycCaptureSheet = true },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isKycVerified) MaterialTheme.colorScheme.primary else Color(0xFF059669),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_open_kyc_capture_button")
                                ) {
                                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isKycVerified) "View / Update KYC Photos & ID" else "Capture KYC Photos & Verify",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Quick Contact Buttons: Call, WhatsApp, Maps
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { profileDialPhone(context, entry.safePhoneDigits) },
                                enabled = entry.safePhoneDigits.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_call_button")
                            ) {
                                Icon(Icons.Default.Call, contentDescription = "Call", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Call", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            Button(
                                onClick = { profileOpenUri(context, entry.whatsAppUrl, "WhatsApp number unavailable") },
                                enabled = entry.whatsAppUrl.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF16A34A),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .weight(1.15f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_whatsapp_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "WhatsApp", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("WhatsApp", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = { profileOpenUri(context, entry.mapsUrl, "Maps location unavailable") },
                                enabled = entry.mapsUrl.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_maps_button")
                            ) {
                                Icon(Icons.Default.Map, contentDescription = "Maps", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Maps", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                editCustomerError = null
                                showEditCustomerDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("profile_edit_customer_button")
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Customer", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Edit Mobile, Plan & Expiry Date",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 1B. ONT Optical Power & Router Auto-Provisioning Card (No VLAN)
            item(key = "profile_ont_provisioning") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OntOpticalPowerSummaryStrip(
                            entry = entry,
                            modifier = Modifier.testTag("profile_ont_power_strip")
                        )
                        if (entry.pppoeUsername.isNotBlank() || entry.pppoeServiceName.isNotBlank() || entry.ontSerial.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    if (entry.ontSerial.isNotBlank()) {
                                        Text(
                                            text = "ONT Serial: ${entry.ontSerial}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (entry.pppoeUsername.isNotBlank()) {
                                        Text(
                                            text = "PPPoE User: ${entry.pppoeUsername}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (entry.pppoeServiceName.isNotBlank()) {
                                        Text(
                                            text = "Service Name: ${entry.pppoeServiceName} (No VLAN)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = { showOntProvisionDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF0284C7),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("profile_push_ont_config_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Router,
                                contentDescription = "ONT & Router Config",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Router Config (ONT & PPPoE)",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Splitter / FAT Box & Port Mapping Strip
                        val assignedBox = remember(entry, splitterBoxes) {
                            splitterBoxes.firstOrNull { it.matchesCustomer(entry) }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF0D9488).copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, Color(0xFF0D9488).copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Hub,
                                        contentDescription = "Splitter Box",
                                        tint = Color(0xFF0D9488),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (entry.hasSplitterAssigned) entry.splitterBadgeLabel else "No Splitter / FAT Box Assigned",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (assignedBox != null) {
                                            Text(
                                                text = listOf(assignedBox.parentPortLabel, assignedBox.locationSummary)
                                                    .filter { it.isNotBlank() }
                                                    .joinToString(" • "),
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            assignSplitterError = null
                                            showAssignSplitterDialog = true
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, Color(0xFF0D9488).copy(alpha = 0.6f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF0D9488)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("profile_assign_splitter_button")
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (entry.hasSplitterAssigned) "Edit Port" else "Assign FAT",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                    if (assignedBox?.hasMapsUrl == true) {
                                        FilledTonalButton(
                                            onClick = { profileOpenUri(context, assignedBox.safeMapsUrl, "Pole Maps URL unavailable") },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("profile_open_pole_maps_button")
                                        ) {
                                            Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text("Pole Map", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }

                        // MikroTik PPPoE Block / Activate Controls (mikrotik_commands — zero IP exposure)
                        val effectiveUserId = entry.userId.trim().ifBlank { entry.id.trim() }
                        val effectivePppoeUser = entry.pppoeUsername.trim().ifBlank { effectiveUserId }
                        val canControlPppoe = effectiveUserId.isNotBlank() || effectivePppoeUser.isNotBlank()
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "MikroTik PPPoE Control",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "mikrotik_commands",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "Target: $effectivePppoeUser" +
                                    if (entry.userId.isNotBlank() && entry.userId != effectivePppoeUser) " (ID: ${entry.userId})" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showConfirmBlockPppoe = true },
                                    enabled = canControlPppoe && !isSendingPppoeCommand,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Color(0xFFDC2626).copy(alpha = 0.7f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626)),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_block_pppoe_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Block,
                                        contentDescription = "Block PPPoE",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Block PPPoE",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (!isSendingPppoeCommand) {
                                            isSendingPppoeCommand = true
                                            pppoeCommandStatus = null
                                            scope.launch {
                                                val res = repository.setMikrotikPppoeState(
                                                    userId = effectiveUserId,
                                                    pppoeUsername = effectivePppoeUser,
                                                    enabled = true,
                                                    reason = "Activated from Customer Profile"
                                                )
                                                isSendingPppoeCommand = false
                                                res.fold(
                                                    onSuccess = {
                                                        pppoeCommandStatus = true to "Activate PPPoE queued for $effectivePppoeUser"
                                                        Toast.makeText(
                                                            context,
                                                            "✅ Activate PPPoE command queued for $effectivePppoeUser",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    },
                                                    onFailure = { err ->
                                                        pppoeCommandStatus = false to (err.localizedMessage ?: "Failed to queue command")
                                                        Toast.makeText(
                                                            context,
                                                            "Activate PPPoE failed: ${err.localizedMessage ?: "Check connection"}",
                                                            Toast.LENGTH_LONG
                                                        ).show()
                                                    }
                                                )
                                            }
                                        }
                                    },
                                    enabled = canControlPppoe && !isSendingPppoeCommand,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF059669),
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_activate_pppoe_button")
                                ) {
                                    if (isSendingPppoeCommand) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Activate PPPoE",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Activate PPPoE",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            pppoeCommandStatus?.let { (ok, msg) ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (ok) Color(0xFF059669).copy(alpha = 0.12f) else MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = msg,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (ok) Color(0xFF059669) else MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 1C. AI Network Copilot & 1-Tap Gaming / WFH QoS Toggle Card
            item(key = "profile_ai_copilot_and_qos") {
                val canToggleGamingQos = matchedGenieRouter != null ||
                    entry.ontSerial.isNotBlank() ||
                    entry.pppoeUsername.isNotBlank() ||
                    entry.onuMac.isNotBlank() ||
                    matchedLiveOnu?.hasValidMac == true

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, Color(0xFF4F46E5).copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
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
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "AI Network Copilot",
                                tint = Color(0xFF4F46E5),
                                modifier = Modifier.size(19.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "AI Network Copilot & QoS",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(
                                            if (matchedLiveOnu != null) {
                                                "OLT: ${if (matchedLiveOnu.isOnline) "Online" else "Offline"} (${matchedLiveOnu.displayRxPower})"
                                            } else {
                                                "OLT: Not linked"
                                            }
                                        )
                                        append(" • ")
                                        append(
                                            if (matchedGenieRouter != null) {
                                                "Router: ${if (matchedGenieRouter.isOnline) "Online" else "Offline"} (${matchedGenieRouter.resolvedConnectedCount} devs)"
                                            } else {
                                                "Router: Not paired"
                                            }
                                        )
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        GamingWfhQosStrip(
                            isEnabled = gamingQosEnabled,
                            canToggle = canToggleGamingQos,
                            isBusy = isTogglingGamingQos,
                            subtitle = if (canToggleGamingQos) {
                                if (gamingQosEnabled) "Active • Priority queue in router_commands"
                                else "Standard traffic • Tap for 1-tap Gaming/WFH boost"
                            } else {
                                "Link ONT Serial, MAC, or PPPoE user to control QoS"
                            },
                            onToggle = { nextEnabled ->
                                if (!isTogglingGamingQos) {
                                    isTogglingGamingQos = true
                                    gamingQosFeedback = null
                                    scope.launch {
                                        val res = repository.setRouterGamingMode(
                                            enabled = nextEnabled,
                                            device = matchedGenieRouter,
                                            customer = entry,
                                            matchedOnu = matchedLiveOnu
                                        )
                                        isTogglingGamingQos = false
                                        res.fold(
                                            onSuccess = { cmdId ->
                                                gamingQosEnabled = nextEnabled
                                                val msg = if (nextEnabled) {
                                                    "🎮 Gaming/WFH QoS Enabled ($cmdId)"
                                                } else {
                                                    "Standard QoS restored ($cmdId)"
                                                }
                                                gamingQosFeedback = true to msg
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            },
                                            onFailure = { err ->
                                                val errMsg = err.localizedMessage ?: "Failed to queue set_gaming_mode."
                                                gamingQosFeedback = false to errMsg
                                                Toast.makeText(context, errMsg, Toast.LENGTH_LONG).show()
                                            }
                                        )
                                    }
                                }
                            },
                            testTag = "profile_gaming_qos_toggle"
                        )

                        gamingQosFeedback?.let { (ok, msg) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (ok) Color(0xFF059669).copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = msg,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (ok) Color(0xFF059669) else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Button(
                            onClick = { showAiCopilotDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF4F46E5),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("profile_ai_copilot_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "🤖 AI Network Copilot",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 2. Full Customer Details Card
            item(key = "profile_details") {
                val createdStr = try {
                    dateFormat.format(entry.timestamp.toDate())
                } catch (_: Exception) {
                    "Recently"
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Customer Details",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ProfileInfoRow(Icons.Default.Badge, "User ID", entry.userId.ifBlank { entry.id })
                        ProfileInfoRow(Icons.Default.Phone, "Mobile", entry.mobile.ifBlank { "Not provided" })
                        ProfileInfoRow(Icons.Default.Email, "Email", entry.email.ifBlank { "Not provided" })
                        ProfileInfoRow(
                            Icons.Default.Home,
                            "Full Address",
                            buildString {
                                if (entry.fullAddress.isNotBlank()) append(entry.fullAddress)
                                if (entry.area.isNotBlank()) {
                                    if (isNotEmpty() && !entry.fullAddress.contains(entry.area, ignoreCase = true)) {
                                        append(" (").append(entry.area).append(")")
                                    } else if (isEmpty()) {
                                        append(entry.area)
                                    }
                                }
                                if (isEmpty()) append("Not provided")
                            }
                        )
                        ProfileInfoRow(Icons.Default.LocationOn, "Maps Pin", entry.mapsPinDisplay)
                        ProfileInfoRow(
                            Icons.Default.Wifi,
                            "Plan / Amt",
                            listOfNotNull(
                                entry.planType.takeIf { it.isNotBlank() },
                                if (entry.amount > 0.0) "₹${String.format(Locale.US, "%,.0f", entry.amount)}" else null
                            ).joinToString(" • ").ifBlank { "Not assigned" }
                        )
                        ProfileInfoRow(Icons.Default.Paid, "Payment Status", entry.paymentStatus.ifBlank { "Pending" })
                        if (entry.expiryDate.isNotBlank()) {
                            ProfileInfoRow(Icons.Default.Event, "Expiry Date", entry.expiryDate)
                        }
                        if (entry.accountStatus.isNotBlank()) {
                            ProfileInfoRow(Icons.Default.ToggleOn, "Account Status", entry.accountStatus)
                        }
                        ProfileInfoRow(Icons.Default.CalendarToday, "Added / Updated", createdStr)
                        ProfileInfoRow(Icons.Default.Storage, "Firestore Doc", "${entry.collection}/${entry.id}")
                    }
                }
            }

            // 2B. ULKA TV Add-On Controls (customers/{uid})
            item(key = "profile_ulka_tv_addon") {
                UlkaTvCustomerProfileCard(
                    entry = entry,
                    isSaving = isSavingUlkaTv,
                    statusMessage = ulkaTvFeedback,
                    onQuickToggleActive = { active, subscriberId, boxMac ->
                        isSavingUlkaTv = true
                        ulkaTvFeedback = null
                        scope.launch {
                            val res = repository.saveCustomerUlkaTvDetails(
                                entry = entry,
                                ulkaTvActive = active,
                                ulkaSubscriberId = subscriberId,
                                ulkaBoxMac = boxMac
                            )
                            isSavingUlkaTv = false
                            res.fold(
                                onSuccess = {
                                    ulkaTvFeedback = true to if (active) {
                                        "ULKA TV activated on customers/$it"
                                    } else {
                                        "ULKA TV deactivated on customers/$it"
                                    }
                                },
                                onFailure = { err ->
                                    ulkaTvFeedback = false to (err.localizedMessage ?: "Failed to update ULKA TV status.")
                                }
                            )
                        }
                    },
                    onSaveAndShareWhatsApp = { active, subscriberId, boxMac ->
                        isSavingUlkaTv = true
                        ulkaTvFeedback = null
                        scope.launch {
                            val res = repository.saveCustomerUlkaTvDetails(
                                entry = entry,
                                ulkaTvActive = active,
                                ulkaSubscriberId = subscriberId,
                                ulkaBoxMac = boxMac
                            )
                            isSavingUlkaTv = false
                            res.fold(
                                onSuccess = {
                                    ulkaTvFeedback = true to "ULKA TV details saved to customers/$it"
                                    UlkaTvHelper.shareDetailsOnWhatsApp(
                                        context = context,
                                        customerName = entry.name,
                                        mobile = entry.mobile,
                                        userId = entry.userId.ifBlank { entry.id },
                                        isActive = active,
                                        subscriberId = subscriberId,
                                        boxMac = boxMac
                                    )
                                },
                                onFailure = { err ->
                                    ulkaTvFeedback = false to (err.localizedMessage ?: "Failed to save ULKA details.")
                                }
                            )
                        }
                    }
                )
            }

            // Booking Technician Controls (when applicable)
            if (entry.collection == "bookings") {
                item(key = "profile_technician") {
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
                                text = "Installation & Technician",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                            TechnicianStatusStrip(
                                technicianName = entry.technicianName,
                                technicianPhone = entry.technicianPhone,
                                technicianStatus = entry.technicianStatus,
                                otpVerified = entry.otpVerified,
                                isCompleted = entry.isInstalledOrActive,
                                isBooking = true
                            )
                            BookingTicketActionButtons(
                                isBooking = true,
                                isCompleted = entry.isInstalledOrActive,
                                isTechnicianAssigned = entry.isTechnicianAssigned,
                                docId = "profile_${entry.id}",
                                onAssignTechnician = { onAssignTechnician(entry) },
                                onOpenOtpVerify = { onOpenOtpVerify(entry) }
                            )
                        }
                    }
                }
            }

            // 3. Uploaded PDF / Image Documents Section (Preview + Save As + Upload New PDF)
            item(key = "profile_documents_section") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Uploaded PDFs & KYC Docs",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                val totalCount = matchedDocs.size + if (entry.safeDocumentUrl.isNotBlank()) 1 else 0
                                Text(
                                    text = "$totalCount document(s) • Tap to Preview & Save As",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                enabled = !isUploadingDoc,
                                onClick = { showUploadTypeSheet = !showUploadTypeSheet },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("profile_upload_new_pdf_button")
                            ) {
                                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isUploadingDoc) "Uploading..." else "Upload New PDF",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (showUploadTypeSheet) {
                            val docTypes = listOf("Aadhaar", "PAN", "CAF", "Other PDF", "Address Proof", "Invoice PDF")
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Select document type, then pick PDF or image:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(docTypes, key = { it }) { dt ->
                                        FilterChip(
                                            selected = selectedDocType == dt,
                                            onClick = { selectedDocType = dt },
                                            label = { Text(dt, fontSize = 11.sp, maxLines = 1) }
                                        )
                                    }
                                }
                                FilledTonalButton(
                                    enabled = !isUploadingDoc,
                                    onClick = {
                                        showUploadTypeSheet = false
                                        documentPickerLauncher.launch(arrayOf("application/pdf", "image/*"))
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("profile_pick_pdf_file_button")
                                ) {
                                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Choose PDF / Image for $selectedDocType", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (docUploadStatus != null) {
                            val (ok, msg) = docUploadStatus!!
                            Surface(
                                color = if (ok) Color(0xFF10B981).copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = msg,
                                    modifier = Modifier.padding(10.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) Color(0xFF059669) else MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        // Primary KYC attachment stored directly on customer/booking doc
                        if (entry.safeDocumentUrl.isNotBlank()) {
                            ProfileDocRowCard(
                                title = entry.kycDocumentType.ifBlank { "Primary KYC Document" },
                                subtitle = "Attached on ${entry.collectionLabel} record",
                                isPdf = entry.safeDocumentUrl.contains(".pdf", ignoreCase = true) ||
                                    entry.kycDocumentType.contains("pdf", ignoreCase = true),
                                isDeleting = false,
                                canDelete = false,
                                onPreview = {
                                    previewSource = PreviewFileSource.RemoteOrDataUrl(
                                        url = entry.safeDocumentUrl,
                                        title = entry.kycDocumentType.ifBlank { "KYC Document" },
                                        subtitle = "${entry.name} • ${entry.userId.ifBlank { entry.mobile }}",
                                        suggestedFileName = "${entry.name.replace(" ", "_")}_KYC",
                                        isPdfHint = entry.safeDocumentUrl.contains(".pdf", ignoreCase = true)
                                    )
                                },
                                onDelete = {}
                            )
                        }

                        // Documents from shared customers/{userId}.documents & customer_documents collection
                        matchedDocs.forEach { doc ->
                            val isDeleting = doc.id in deletingDocIds
                            ProfileDocRowCard(
                                title = doc.documentType.ifBlank { doc.fileName.ifBlank { "Customer Document" } },
                                subtitle = listOfNotNull(
                                    doc.fileName.takeIf { it.isNotBlank() },
                                    try { dateFormat.format(doc.timestamp.toDate()) } catch (_: Exception) { null }
                                ).joinToString(" • "),
                                isPdf = doc.isPdf,
                                isDeleting = isDeleting,
                                canDelete = true,
                                onPreview = {
                                    previewingDoc = doc
                                    previewSource = PreviewFileSource.RemoteOrDataUrl(
                                        url = doc.documentUrl,
                                        title = doc.documentType.ifBlank { doc.fileName.ifBlank { "Document" } },
                                        subtitle = "${entry.name} • ${entry.userId.ifBlank { entry.mobile }}",
                                        mimeTypeHint = doc.mimeType,
                                        suggestedFileName = doc.fileName.ifBlank {
                                            "${entry.name.replace(" ", "_")}_${doc.documentType.replace(" ", "_")}"
                                        },
                                        isPdfHint = doc.isPdf
                                    )
                                },
                                onDelete = {
                                    deletingDocIds = deletingDocIds + doc.id
                                    scope.launch {
                                        val res = repository.deleteCustomerDocument(doc)
                                        deletingDocIds = deletingDocIds - doc.id
                                        res.fold(
                                            onSuccess = {
                                                if (previewingDoc?.id == doc.id) {
                                                    previewingDoc = null
                                                    previewSource = null
                                                }
                                                Toast.makeText(context, "Document deleted.", Toast.LENGTH_SHORT).show()
                                            },
                                            onFailure = { err ->
                                                Toast.makeText(context, "Delete failed: ${err.message}", Toast.LENGTH_LONG).show()
                                            }
                                        )
                                    }
                                }
                            )
                        }

                        if (entry.safeDocumentUrl.isBlank() && matchedDocs.isEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "No PDF or KYC documents uploaded yet. Tap 'Upload New PDF' above to attach files.",
                                    modifier = Modifier.padding(14.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 4. Payment & UTR History Section
            item(key = "profile_payments_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Payment & UTR History (${matchedTransactions.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    val totalPaid = remember(matchedTransactions) {
                        matchedTransactions.filter { it.isPaid }.sumOf { it.amount }
                    }
                    Text(
                        text = "Paid: ₹${String.format(Locale.US, "%,.0f", totalPaid)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF059669)
                    )
                }
            }

            if (matchedTransactions.isEmpty()) {
                item(key = "profile_payments_empty") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No payment or UTR records linked to this customer yet.",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(matchedTransactions, key = { "profile_txn_${it.collection}_${it.id}" }) { txn ->
                    ProfilePaymentHistoryCard(
                        txn = txn,
                        dateFormat = dateFormat,
                        onOpenInvoice = { onOpenInvoice(txn) },
                        onWhatsAppReceipt = { InvoicePdfHelper.sendWhatsAppReceipt(context, txn) }
                    )
                }
            }

            // 5. Danger Zone: Single Customer Delete Button
            item(key = "profile_delete_customer") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Remove Individual Customer Record",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Permanently deletes ${entry.collection}/${entry.id} (${entry.name}) from (default) Firestore DB.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                deleteError = null
                                showDeleteConfirm = true
                            },
                            enabled = !isDeletingCustomer,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("delete_single_customer_button")
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("🗑️ Delete Customer", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    // Full-screen in-app PDF/Image Preview Dialog with Save As + Downloads + Share + Delete
    if (previewSource != null) {
        val activeDoc = previewingDoc
        UnifiedFilePreviewDialog(
            source = previewSource!!,
            onDismiss = {
                previewSource = null
                previewingDoc = null
            },
            onHome = {
                previewSource = null
                previewingDoc = null
                onHome()
            },
            isDeleting = activeDoc != null && activeDoc.id in deletingDocIds,
            onDelete = if (activeDoc != null) {
                {
                    deletingDocIds = deletingDocIds + activeDoc.id
                    scope.launch {
                        val res = repository.deleteCustomerDocument(activeDoc)
                        deletingDocIds = deletingDocIds - activeDoc.id
                        res.fold(
                            onSuccess = {
                                previewSource = null
                                previewingDoc = null
                                Toast.makeText(context, "Document deleted from Cloud Vault.", Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(context, "Delete failed: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                }
            } else null
        )
    }

    // Single Customer Delete Confirmation Dialog
    if (showOntProvisionDialog) {
        OntProvisioningDialog(
            entry = entry,
            repository = repository,
            onDismiss = { showOntProvisionDialog = false }
        )
    }

    if (showEditCustomerDialog) {
        AddEditCustomerDialog(
            initialEntry = entry,
            plans = plans,
            splitterBoxes = splitterBoxes,
            allCustomers = allCustomers,
            isSaving = isSavingCustomerEdit,
            errorText = editCustomerError,
            onDismiss = { if (!isSavingCustomerEdit) showEditCustomerDialog = false },
            onSave = { name, uid, mobile, area, address, plan, expiryDate, status, mac, box, port, ulkaActive, ulkaSubId, ulkaMac, shareWa ->
                isSavingCustomerEdit = true
                editCustomerError = null
                scope.launch {
                    val res = repository.addOrUpdateCustomerProfile(
                        existingEntry = entry,
                        customerName = name,
                        userId = uid,
                        mobile = mobile,
                        area = area,
                        address = address,
                        plan = plan,
                        expiryDateIso = expiryDate,
                        accountStatus = status,
                        onuMac = mac,
                        splitterBox = box,
                        splitterPort = port,
                        updateUlkaTv = true,
                        ulkaTvActive = ulkaActive,
                        ulkaSubscriberId = ulkaSubId,
                        ulkaBoxMac = ulkaMac
                    )
                    isSavingCustomerEdit = false
                    res.fold(
                        onSuccess = {
                            showEditCustomerDialog = false
                            Toast.makeText(context, "Customer profile updated live!", Toast.LENGTH_SHORT).show()
                            if (shareWa) {
                                UlkaTvHelper.shareDetailsOnWhatsApp(
                                    context = context,
                                    customerName = name,
                                    mobile = mobile,
                                    userId = uid.ifBlank { entry.id },
                                    isActive = ulkaActive,
                                    subscriberId = ulkaSubId,
                                    boxMac = ulkaMac
                                )
                            }
                        },
                        onFailure = { err ->
                            editCustomerError = err.localizedMessage ?: "Failed to update customer."
                        }
                    )
                }
            }
        )
    }

    if (showKycCaptureSheet) {
        CustomerKycCaptureBottomSheet(
            entry = entry,
            repository = repository,
            onDismiss = { showKycCaptureSheet = false },
            onSaved = { showKycCaptureSheet = false }
        )
    }

    if (showAiCopilotDialog) {
        val target = remember(entry, matchedLiveOnu, matchedGenieRouter, outageSnapshot) {
            AiCopilotTarget(
                title = entry.name,
                subtitle = entry.userId.ifBlank { entry.pppoeUsername }.ifBlank { entry.mobile },
                customer = entry,
                onu = matchedLiveOnu,
                router = matchedGenieRouter,
                outageSnapshot = outageSnapshot
            )
        }
        AiNetworkCopilotDialog(
            target = target,
            repository = repository,
            initialGamingEnabled = gamingQosEnabled,
            onGamingModeToggled = { enabled ->
                gamingQosEnabled = enabled
                gamingQosFeedback = true to if (enabled) {
                    "🎮 Gaming/WFH QoS Enabled via Copilot"
                } else {
                    "Standard QoS restored via Copilot"
                }
            },
            onDismiss = { showAiCopilotDialog = false }
        )
    }

    if (showAssignSplitterDialog) {
        AssignSplitterPortDialog(
            customer = entry,
            splitterBoxes = splitterBoxes,
            allCustomers = allCustomers,
            isSaving = isSavingSplitter,
            errorText = assignSplitterError,
            onDismiss = { if (!isSavingSplitter) showAssignSplitterDialog = false },
            onSave = { box, port ->
                isSavingSplitter = true
                assignSplitterError = null
                scope.launch {
                    val res = repository.assignCustomerToSplitter(entry, box, port)
                    isSavingSplitter = false
                    res.fold(
                        onSuccess = {
                            showAssignSplitterDialog = false
                            Toast.makeText(
                                context,
                                if (box != null) "Assigned to ${box.displayCode}${if (port > 0) " • P$port" else ""}" else "Removed splitter assignment",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            assignSplitterError = err.localizedMessage ?: "Failed to save splitter mapping."
                        }
                    )
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isDeletingCustomer) showDeleteConfirm = false },
            modifier = Modifier.testTag("delete_single_customer_dialog"),
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = "Delete Customer",
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = "Delete ${entry.name}?",
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.error
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This permanently deletes ${entry.collection}/${entry.id} (User ID: ${entry.userId.ifBlank { "-" }}, Mobile: ${entry.mobile.ifBlank { "-" }}) from Firestore.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (deleteError != null) {
                        Text(
                            text = deleteError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeletingCustomer,
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDeletingCustomer,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        isDeletingCustomer = true
                        deleteError = null
                        scope.launch {
                            val res = repository.deleteSingleCustomerEntry(entry.collection, entry.id)
                            isDeletingCustomer = false
                            res.fold(
                                onSuccess = {
                                    showDeleteConfirm = false
                                    Toast.makeText(context, "Deleted ${entry.name} from ${entry.collection}.", Toast.LENGTH_LONG).show()
                                    onDeleted(entry)
                                },
                                onFailure = { err ->
                                    deleteError = "Delete failed: ${err.message ?: "Check connection"}"
                                }
                            )
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_delete_single_customer_button")
                ) {
                    Text(if (isDeletingCustomer) "Deleting..." else "Delete Permanently", fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showConfirmBlockPppoe) {
        val effectiveUserId = entry.userId.trim().ifBlank { entry.id.trim() }
        val effectivePppoeUser = entry.pppoeUsername.trim().ifBlank { effectiveUserId }
        AlertDialog(
            onDismissRequest = { if (!isSendingPppoeCommand) showConfirmBlockPppoe = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Block,
                    contentDescription = "Block PPPoE",
                    tint = Color(0xFFDC2626)
                )
            },
            title = {
                Text(
                    text = "Block PPPoE?",
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFDC2626)
                )
            },
            text = {
                Text(
                    text = "Queue set_pppoe_state (enabled: false) in mikrotik_commands for ${entry.name} (PPPoE: $effectivePppoeUser, User ID: $effectiveUserId)?"
                )
            },
            dismissButton = {
                TextButton(
                    enabled = !isSendingPppoeCommand,
                    onClick = { showConfirmBlockPppoe = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSendingPppoeCommand,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White
                    ),
                    onClick = {
                        isSendingPppoeCommand = true
                        pppoeCommandStatus = null
                        scope.launch {
                            val res = repository.setMikrotikPppoeState(
                                userId = effectiveUserId,
                                pppoeUsername = effectivePppoeUser,
                                enabled = false,
                                reason = "Blocked from Customer Profile"
                            )
                            isSendingPppoeCommand = false
                            showConfirmBlockPppoe = false
                            res.fold(
                                onSuccess = {
                                    pppoeCommandStatus = true to "Block PPPoE queued for $effectivePppoeUser"
                                    Toast.makeText(
                                        context,
                                        "⛔ Block PPPoE command queued for $effectivePppoeUser",
                                        Toast.LENGTH_LONG
                                    ).show()
                                },
                                onFailure = { err ->
                                    pppoeCommandStatus = false to (err.localizedMessage ?: "Failed to queue command")
                                    Toast.makeText(
                                        context,
                                        "Block PPPoE failed: ${err.localizedMessage ?: "Check connection"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_block_pppoe_button")
                ) {
                    Text(if (isSendingPppoeCommand) "Queuing..." else "Block PPPoE", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun ProfileInfoRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ProfileDocRowCard(
    title: String,
    subtitle: String,
    isPdf: Boolean,
    isDeleting: Boolean,
    canDelete: Boolean,
    onPreview: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPreview)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isPdf) Color(0xFFDC2626).copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPdf) Icons.Default.PictureAsPdf else Icons.Default.Image,
                    contentDescription = null,
                    tint = if (isPdf) Color(0xFFDC2626) else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            FilledTonalIconButton(
                onClick = onPreview,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Preview & Save As")
            }
            if (canDelete) {
                IconButton(
                    enabled = !isDeleting,
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete Document",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePaymentHistoryCard(
    txn: TransactionItem,
    dateFormat: SimpleDateFormat,
    onOpenInvoice: () -> Unit,
    onWhatsAppReceipt: () -> Unit
) {
    val tabLabel = classifyTransactionTab(txn)
    val badgeBg = when (tabLabel) {
        "Paid" -> Color(0xFF064E3B)
        "Not Processed" -> Color(0xFF422006)
        "Failed" -> Color(0xFF7F1D1D)
        "Refunded" -> Color(0xFF312E81)
        else -> Color(0xFF451A03)
    }
    val badgeFg = when (tabLabel) {
        "Paid" -> Color(0xFF34D399)
        "Not Processed" -> Color(0xFFFACC15)
        "Failed" -> Color(0xFFFCA5A5)
        "Refunded" -> Color(0xFFA5B4FC)
        else -> Color(0xFFFBBF24)
    }
    val dateStr = try {
        dateFormat.format(txn.timestamp.toDate())
    } catch (_: Exception) {
        ""
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "₹${String.format(Locale.US, "%,.0f", txn.amount)} • ${txn.displayInvoiceNo}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = listOfNotNull(
                            txn.planType.takeIf { it.isNotBlank() },
                            txn.displayGatewayMode.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(color = badgeBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = tabLabel.uppercase(Locale.ROOT),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "UTR: ${txn.utrId.ifBlank { txn.displayRefId }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (dateStr.isNotBlank()) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenInvoice,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("profile_invoice_btn_${txn.id}")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("A4 Invoice", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onWhatsAppReceipt,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF16A34A),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("profile_whatsapp_receipt_btn_${txn.id}")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Receipt", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun profileOpenUri(context: Context, uriString: String, errorMsg: String) {
    if (uriString.isBlank()) {
        Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
    }
}

private fun profileDialPhone(context: Context, digits: String) {
    if (digits.isBlank()) {
        Toast.makeText(context, "Mobile number not available", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to open dialer", Toast.LENGTH_SHORT).show()
    }
}
