package com.oneclick.adminsync.ui.dashboard

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.data.model.CustomerDocumentItem
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.data.model.VaultPaymentGateway
import com.oneclick.adminsync.data.model.classifyGatewayBadge
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun CustomerDocumentVaultButton(
    documentCount: Int,
    syncedPaymentCount: Int,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0F1D3A),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .testTag("open_document_vault_button")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xFF0284C7).copy(alpha = 0.22f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.FolderShared,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "📁 Customer Document Vault & All-Payment Sync",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Search ID/Mobile • $documentCount KYC Docs • $syncedPaymentCount Txns (PayU, Razorpay, Easebuzz, Paytm, Zaakpay, Cash)",
                    color = Color(0xFFBAE6FD),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open Document Vault",
                tint = Color(0xFF7DD3FC)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDocumentVaultScreen(
    customerDocuments: List<CustomerDocumentItem>,
    customerEntries: List<UnifiedCustomerEntry>,
    transactions: List<TransactionItem>,
    onBack: () -> Unit,
    onHome: () -> Unit = onBack,
    onOpenInvoice: (TransactionItem) -> Unit,
    onOpenSmartPdfLoader: () -> Unit = {},
    onUploadDocument: suspend (
        userId: String,
        customerName: String,
        mobileNumber: String,
        documentType: String,
        uri: Uri
    ) -> Result<CustomerDocumentItem>,
    onDeleteDocument: suspend (doc: CustomerDocumentItem) -> Result<Unit>
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedGateway by remember { mutableStateOf(VaultPaymentGateway.ALL) }
    var viewerDoc by remember { mutableStateOf<CustomerDocumentItem?>(null) }
    var showAttachDialog by remember { mutableStateOf(false) }
    var attachPrefillUserId by remember { mutableStateOf("") }
    var attachPrefillName by remember { mutableStateOf("") }
    var attachPrefillMobile by remember { mutableStateOf("") }
    var isUploading by remember { mutableStateOf(false) }
    var uploadError by remember { mutableStateOf<String?>(null) }
    var deletingDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Merge shared customers/{userId}.documents arrays + customer_documents + legacy flat KYC fields (deduplicated)
    val mergedDocuments = remember(customerDocuments, customerEntries) {
        val seenKeys = mutableSetOf<String>()
        val combined = mutableListOf<CustomerDocumentItem>()
        customerEntries.forEach { entry ->
            entry.documents.forEach { d ->
                val urlKey = d.documentUrl.ifBlank { d.id }.trim().lowercase()
                if (seenKeys.add(urlKey)) combined.add(d)
            }
        }
        customerDocuments.forEach { d ->
            val urlKey = d.documentUrl.ifBlank { d.id }.trim().lowercase()
            if (seenKeys.add(urlKey)) combined.add(d)
        }
        customerEntries.filter { it.kycDocumentUrl.isNotBlank() }.forEach { entry ->
            val docType = entry.kycDocumentType.ifBlank { "KYC Proof" }
            val urlKey = entry.kycDocumentUrl.trim().lowercase()
            if (seenKeys.add(urlKey)) {
                combined.add(
                    CustomerDocumentItem(
                        id = "entry_${entry.collection}_${entry.id}",
                        collection = entry.collection,
                        userId = entry.userId.ifBlank { entry.id },
                        customerName = entry.name,
                        mobileNumber = entry.mobile,
                        documentType = docType,
                        documentUrl = entry.kycDocumentUrl,
                        source = entry.sourceBadge,
                        timestamp = entry.timestamp
                    )
                )
            }
        }
        combined.sortedByDescending { it.timestamp.seconds }
    }

    val normalizedQuery = searchQuery.trim()
    val queryDigits = normalizedQuery.filter { it.isDigit() }

    fun matchesCustomerField(
        userId: String,
        mobile: String,
        name: String,
        extra: String = ""
    ): Boolean {
        if (normalizedQuery.isBlank()) return true
        val mobDigits = mobile.filter { it.isDigit() }
        val digitsMatch = queryDigits.length >= 4 && (
            mobDigits.contains(queryDigits) ||
                (queryDigits.length >= 10 && mobDigits.endsWith(queryDigits.takeLast(10)))
            )
        return userId.contains(normalizedQuery, ignoreCase = true) ||
            mobile.contains(normalizedQuery, ignoreCase = true) ||
            name.contains(normalizedQuery, ignoreCase = true) ||
            extra.contains(normalizedQuery, ignoreCase = true) ||
            digitsMatch
    }

    val matchedCustomers = remember(customerEntries, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            customerEntries.filter { it.collection == "customers" }.take(6)
        } else {
            customerEntries.filter { entry ->
                matchesCustomerField(
                    userId = entry.userId.ifBlank { entry.id },
                    mobile = entry.mobile,
                    name = entry.name,
                    extra = "${entry.area} ${entry.email}"
                )
            }
        }
    }

    // Collect known identifiers for matched customer(s) so searching by Mobile also finds docs keyed by User ID (and vice-versa)
    val matchedCustomerUserIds = remember(matchedCustomers, normalizedQuery) {
        if (normalizedQuery.isBlank()) emptySet()
        else matchedCustomers.mapNotNull { it.userId.trim().lowercase().takeIf { id -> id.isNotBlank() } }.toSet()
    }
    val matchedCustomerMobiles = remember(matchedCustomers, normalizedQuery) {
        if (normalizedQuery.isBlank()) emptySet()
        else matchedCustomers.mapNotNull { it.mobile.filter { c -> c.isDigit() }.takeLast(10).takeIf { m -> m.length >= 8 } }.toSet()
    }

    val filteredDocuments = remember(mergedDocuments, normalizedQuery, matchedCustomerUserIds, matchedCustomerMobiles) {
        if (normalizedQuery.isBlank()) {
            mergedDocuments
        } else {
            mergedDocuments.filter { doc ->
                val docUid = doc.userId.trim().lowercase()
                val docMob10 = doc.mobileNumber.filter { it.isDigit() }.takeLast(10)
                matchesCustomerField(doc.userId, doc.mobileNumber, doc.customerName, doc.documentType) ||
                    (docUid.isNotBlank() && docUid in matchedCustomerUserIds) ||
                    (docMob10.isNotBlank() && docMob10 in matchedCustomerMobiles)
            }
        }
    }

    val matchedPayments = remember(
        transactions,
        normalizedQuery,
        selectedGateway,
        matchedCustomerUserIds,
        matchedCustomerMobiles
    ) {
        transactions.filter { txn ->
            val txnUid = txn.userId.trim().lowercase()
            val txnMob10 = txn.mobileNumber.filter { it.isDigit() }.takeLast(10)
            val queryMatch = if (normalizedQuery.isBlank()) {
                true
            } else {
                matchesCustomerField(
                    txn.userId,
                    txn.mobileNumber,
                    txn.customerName,
                    "${txn.utrId} ${txn.invoiceNo} ${txn.paymentMethod}"
                ) || (txnUid.isNotBlank() && txnUid in matchedCustomerUserIds) ||
                    (txnMob10.isNotBlank() && txnMob10 in matchedCustomerMobiles)
            }
            val gwMatch = when (selectedGateway) {
                VaultPaymentGateway.ALL -> true
                else -> VaultPaymentGateway.classify(txn.paymentMethod) == selectedGateway
            }
            queryMatch && gwMatch && !txn.isTicket
        }
    }

    val quickSuggestions = remember(customerEntries, transactions) {
        val seen = linkedSetOf<String>()
        val list = mutableListOf<Triple<String, String, String>>()
        customerEntries.forEach { e ->
            val uid = e.userId.ifBlank { e.id }
            val key = "${uid.lowercase()}|${e.mobile.takeLast(10)}"
            if ((uid.isNotBlank() || e.mobile.isNotBlank()) && seen.add(key)) {
                list.add(Triple(e.name, uid, e.mobile))
            }
        }
        transactions.forEach { t ->
            val uid = t.userId
            val key = "${uid.lowercase()}|${t.mobileNumber.takeLast(10)}"
            if ((uid.isNotBlank() || t.mobileNumber.isNotBlank()) && seen.add(key)) {
                list.add(Triple(t.customerName, uid, t.mobileNumber))
            }
        }
        list.take(12)
    }

    fun openAttachFor(userId: String = "", name: String = "", mobile: String = "") {
        val primaryMatch = matchedCustomers.firstOrNull()
        attachPrefillUserId = userId.ifBlank {
            primaryMatch?.userId?.ifBlank { primaryMatch.id }
                ?: if (queryDigits.length < 8 && normalizedQuery.isNotBlank()) normalizedQuery else ""
        }
        attachPrefillName = name.ifBlank { primaryMatch?.name ?: "" }
        attachPrefillMobile = mobile.ifBlank {
            primaryMatch?.mobile ?: if (queryDigits.length >= 8) queryDigits else ""
        }
        uploadError = null
        showAttachDialog = true
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Doc Vault",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Aadhaar, PAN & Customer Docs",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "vault_back_button"
                    )
                },
                actions = {
                    com.oneclick.adminsync.ui.components.TopRightHomeButton(
                        onClick = onHome,
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "vault_home_button"
                    )
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { openAttachFor() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("vault_top_attach_button"),
                icon = { Icon(Icons.Default.AddAPhoto, contentDescription = null) },
                text = { Text("Attach KYC", fontWeight = FontWeight.Bold, fontSize = 12.5.sp) }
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
            // Smart PDF Customer List Import Action Banner
            item(key = "vault_smart_pdf_loader_banner") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "📥 Smart PDF Customer Loader",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Import ISP customer list .pdf -> customers/{userId}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenSmartPdfLoader,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("vault_open_smart_pdf_loader_button")
                        ) {
                            Text("Import PDF", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Instant Search Bar (Find by User ID or Mobile Number)
            item(key = "vault_search_bar") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            "Enter User ID or Mobile Number",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_search_input")
                )
            }

            // Quick Customer Chips
            if (quickSuggestions.isNotEmpty()) {
                item(key = "vault_quick_chips") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            quickSuggestions,
                            key = { (cName, cUid, cMobile) -> "qs_${cUid}_${cMobile}_$cName" }
                        ) { (cName, cUid, cMobile) ->
                            val chipLabel = listOfNotNull(
                                cUid.takeIf { it.isNotBlank() && !it.equals("New Booking", true) },
                                cMobile.takeIf { it.isNotBlank() }
                            ).joinToString(" • ").ifBlank { cName }
                            FilterChip(
                                selected = normalizedQuery.isNotBlank() && (
                                    normalizedQuery.equals(cUid, true) ||
                                        (cMobile.isNotBlank() && normalizedQuery.equals(cMobile, true))
                                    ),
                                onClick = {
                                    searchQuery = cUid.takeIf { it.isNotBlank() && !it.equals("New Booking", true) }
                                        ?: cMobile.ifBlank { cName }
                                },
                                label = {
                                    Text(
                                        text = chipLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 11.5.sp
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }
            }

            // Attach KYC Primary Action Card
            item(key = "vault_upload_banner") {
                Button(
                    onClick = { openAttachFor() },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("vault_attach_kyc_button")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "➕ Upload / Attach KYC Document (Camera / Gallery / PDF)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Matched Customer Profile Cards (from customers, bookings, partial_leads)
            if (matchedCustomers.isNotEmpty()) {
                item(key = "vault_profiles_header") {
                    Text(
                        text = if (normalizedQuery.isBlank()) {
                            "Recent Synced Customer Profiles (${matchedCustomers.size})"
                        } else {
                            "Matched Customer Profile (${matchedCustomers.size})"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(matchedCustomers.take(5), key = { "profile_${it.collection}_${it.id}" }) { entry ->
                    VaultCustomerProfileCard(
                        entry = entry,
                        onAttachKyc = {
                            openAttachFor(
                                userId = entry.userId.ifBlank { entry.id },
                                name = entry.name,
                                mobile = entry.mobile
                            )
                        }
                    )
                }
            }

            // KYC Documents Section Header
            item(key = "vault_docs_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "KYC Documents (${filteredDocuments.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        color = Color(0xFF064E3B),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "Real-time Vault",
                            color = Color(0xFF34D399),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (filteredDocuments.isEmpty()) {
                item(key = "vault_docs_empty") {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (normalizedQuery.isBlank()) {
                                    "No KYC documents synced yet."
                                } else {
                                    "No KYC documents found for \"$normalizedQuery\"."
                                },
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "Tap \"Upload / Attach KYC Document\" above to capture or attach Aadhaar/PAN/Bill.",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredDocuments, key = { "kyc_${it.collection}_${it.id}" }) { doc ->
                    val canDelete = !doc.id.startsWith("entry_")
                    VaultKycDocumentCard(
                        doc = doc,
                        isDeleting = deletingDocIds.contains(doc.id),
                        onView = { viewerDoc = doc },
                        onDelete = if (canDelete) {
                            {
                                deletingDocIds = deletingDocIds + doc.id
                                scope.launch {
                                    val res = onDeleteDocument(doc)
                                    deletingDocIds = deletingDocIds - doc.id
                                    res.fold(
                                        onSuccess = {
                                            Toast.makeText(context, "Document removed from Cloud Vault", Toast.LENGTH_SHORT).show()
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
            }

            // All-Payment Sync Section Header + Gateway Filter Chips
            item(key = "vault_payments_header") {
                val paidTotal = remember(matchedPayments) {
                    matchedPayments.filter { it.isPaid }.sumOf { it.amount }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "All-Payment Sync (${matchedPayments.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            color = Color(0xFF0C4A6E),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "Paid: ₹${String.format(Locale.US, "%,.0f", paidTotal)}",
                                color = Color(0xFF7DD3FC),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(VaultPaymentGateway.entries, key = { it.name }) { gw ->
                            FilterChip(
                                selected = selectedGateway == gw,
                                onClick = { selectedGateway = gw },
                                label = {
                                    Text(gw.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }
            }

            if (matchedPayments.isEmpty()) {
                item(key = "vault_payments_empty") {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No synced payments match this customer / gateway filter.",
                            modifier = Modifier.padding(18.dp),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(matchedPayments, key = { "vault_pay_${it.collection}_${it.id}" }) { txn ->
                    VaultSyncedPaymentCard(
                        item = txn,
                        onOpenInvoice = { onOpenInvoice(txn) }
                    )
                }
            }
        }
    }

    if (viewerDoc != null) {
        val activeDoc = viewerDoc!!
        DocumentViewerDialog(
            doc = activeDoc,
            onDismiss = { viewerDoc = null },
            isDeleting = deletingDocIds.contains(activeDoc.id),
            onDelete = if (!activeDoc.id.startsWith("entry_")) {
                {
                    deletingDocIds = deletingDocIds + activeDoc.id
                    scope.launch {
                        val res = onDeleteDocument(activeDoc)
                        deletingDocIds = deletingDocIds - activeDoc.id
                        res.fold(
                            onSuccess = {
                                viewerDoc = null
                                Toast.makeText(context, "Document deleted from Cloud Vault", Toast.LENGTH_SHORT).show()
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

    if (showAttachDialog) {
        AttachKycDocumentDialog(
            initialUserId = attachPrefillUserId,
            initialCustomerName = attachPrefillName,
            initialMobileNumber = attachPrefillMobile,
            isUploading = isUploading,
            errorText = uploadError,
            onDismiss = { if (!isUploading) showAttachDialog = false },
            onUpload = { uid, name, mobile, docType, uri ->
                isUploading = true
                uploadError = null
                scope.launch {
                    val res = onUploadDocument(uid, name, mobile, docType, uri)
                    isUploading = false
                    res.fold(
                        onSuccess = {
                            showAttachDialog = false
                            Toast.makeText(
                                context,
                                "✅ $docType uploaded & synced to customer_documents!",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        onFailure = { err ->
                            uploadError = err.message ?: "Failed to upload document."
                        }
                    )
                }
            }
        )
    }
}

@Composable
private fun VaultCustomerProfileCard(
    entry: UnifiedCustomerEntry,
    onAttachKyc: () -> Unit
) {
    val context = LocalContext.current
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "ID: ${entry.userId.ifBlank { entry.id }} • ${entry.mobile.ifBlank { "No mobile" }}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = entry.collection.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            if (entry.area.isNotBlank() || entry.fullAddress.isNotBlank() || entry.planType.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = listOfNotNull(
                        entry.planType.takeIf { it.isNotBlank() },
                        entry.area.takeIf { it.isNotBlank() },
                        entry.fullAddress.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entry.mobile.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${entry.mobile}")))
                            } catch (_: Exception) {
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Call", fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = onAttachKyc,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Attach KYC", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun VaultKycDocumentCard(
    doc: CustomerDocumentItem,
    isDeleting: Boolean,
    onView: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = remember(doc.timestamp) {
        try {
            dateFormat.format(doc.timestamp.toDate())
        } catch (_: Exception) {
            "Synced"
        }
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onView() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (doc.isPdf) Color(0xFF7F1D1D) else Color(0xFF0C4A6E),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (doc.isPdf) Icons.Default.PictureAsPdf else Icons.Default.Image,
                            contentDescription = null,
                            tint = if (doc.isPdf) Color(0xFFFCA5A5) else Color(0xFF7DD3FC),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.documentType,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            doc.customerName.takeIf { it.isNotBlank() },
                            doc.userId.takeIf { it.isNotBlank() },
                            doc.mobileNumber.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = doc.source.ifBlank { "Synced" },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${doc.displayUrlSummary} • $dateStr",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onView,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("view_kyc_doc_button")
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View & Download", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                if (onDelete != null) {
                    IconButton(
                        enabled = !isDeleting,
                        onClick = onDelete,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        if (isDeleting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Delete document",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultSyncedPaymentCard(
    item: TransactionItem,
    onOpenInvoice: () -> Unit
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }
    val dateStr = remember(item.timestamp) {
        try {
            dateFormat.format(item.timestamp.toDate())
        } catch (_: Exception) {
            "Just now"
        }
    }
    val gwBadge = remember(item.paymentMethod) { classifyGatewayBadge(item.paymentMethod) }
    val isPaid = item.isPaid

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.customerName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "ID: ${item.userId} • ${item.mobileNumber.ifBlank { "No mobile" }}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "₹${String.format(Locale.US, "%,.0f", item.amount)}",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    color = if (isPaid) Color(0xFF34D399) else Color(0xFFFBBF24)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(0xFF1E3A8A),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = gwBadge,
                        color = Color(0xFFDBEAFE),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Surface(
                    color = if (isPaid) Color(0xFF064E3B) else Color(0xFF451A03),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = item.status.uppercase(),
                        color = if (isPaid) Color(0xFF34D399) else Color(0xFFFBBF24),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = item.planType,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "UTR / Ref: ${item.displayRefId} • Inv: ${item.displayInvoiceNo} • $dateStr",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (isPaid) {
                Button(
                    onClick = { InvoicePdfHelper.sendWhatsAppReceipt(context, item) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF16A34A),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("vault_whatsapp_receipt_${item.id}")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("📲 WhatsApp Receipt", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
            OutlinedButton(
                onClick = onOpenInvoice,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("View A4 Corporate PDF Invoice", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
