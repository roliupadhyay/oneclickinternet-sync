package com.oneclick.adminsync.ui.dashboard

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.oneclick.adminsync.R
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.pdf.ParsedCustomerRow
import com.oneclick.adminsync.pdf.PdfCustomerListParser
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.ui.components.TopRightHomeButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPdfCustomerLoaderScreen(
    repository: OneClickRepository,
    oltOnus: List<OltOnuItem> = emptyList(),
    onBack: () -> Unit,
    onHome: () -> Unit = onBack,
    onLoadCompleted: (upsertedCount: Int) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isParsing by remember { mutableStateOf(false) }
    var parseProgress by remember { mutableFloatStateOf(0f) }
    var parseStage by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var saveProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    var loadedFileName by remember { mutableStateOf("") }
    var loadedPageCount by remember { mutableIntStateOf(0) }
    var rawExtractedText by remember { mutableStateOf("") }
    var showRawText by remember { mutableStateOf(false) }
    var warningText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var successSummary by remember { mutableStateOf<String?>(null) }

    var previewSearch by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<ParsedCustomerRow>>(emptyList()) }
    var liveOnus by remember(oltOnus) { mutableStateOf(oltOnus) }

    LaunchedEffect(oltOnus) {
        if (liveOnus.isEmpty()) {
            val res = repository.fetchOltOnusFromFirestore()
            val fetched = res.getOrNull()?.data.orEmpty()
            if (fetched.isNotEmpty()) {
                liveOnus = fetched
            }
        }
    }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isParsing = true
        parseProgress = 0.04f
        parseStage = "Initializing streaming parser..."
        errorText = null
        warningText = null
        successSummary = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    PdfCustomerListParser.extractAndParseStreaming(context, uri) { frac, stage ->
                        scope.launch(Dispatchers.Main) {
                            parseProgress = frac
                            parseStage = stage
                        }
                    }
                }
            }
            isParsing = false
            parseProgress = 0f
            parseStage = ""
            result.fold(
                onSuccess = { extracted ->
                    loadedFileName = extracted.fileName
                    loadedPageCount = extracted.pageCount
                    rawExtractedText = extracted.rawText
                    rows = extracted.rows
                    warningText = extracted.warning
                },
                onFailure = { err ->
                    errorText = err.message ?: "Failed to read selected PDF/CSV/Excel file."
                }
            )
        }
    }

    val matchedOnuByRowId = remember(rows, liveOnus) {
        if (liveOnus.isEmpty()) emptyMap()
        else rows.associate { row -> row.localId to PdfCustomerListParser.matchBestOltOnu(row, liveOnus) }
    }

    val linkedOnuPreviewCount = remember(rows, matchedOnuByRowId) {
        rows.count { it.selected && it.isValid && matchedOnuByRowId[it.localId] != null }
    }

    val duplicateStats = remember(rows) {
        val selected = rows.filter { it.selected && it.isValid }
        val seenIds = mutableSetOf<String>()
        val seenMobs = mutableSetOf<String>()
        var dupIds = 0
        var dupMobs = 0
        selected.forEach { row ->
            val idKey = row.cleanUserId.lowercase()
            if (idKey.isNotBlank() && !seenIds.add(idKey)) dupIds++
            val mob = row.normalizedMobile
            if (mob.length == 10 && !seenMobs.add(mob)) dupMobs++
        }
        dupIds to dupMobs
    }

    val filteredRows = remember(rows, previewSearch) {
        val q = previewSearch.trim()
        if (q.isBlank()) rows
        else rows.filter { r ->
            r.userId.contains(q, ignoreCase = true) ||
                r.name.contains(q, ignoreCase = true) ||
                r.mobile.contains(q, ignoreCase = true) ||
                r.email.contains(q, ignoreCase = true) ||
                r.plan.contains(q, ignoreCase = true) ||
                r.address.contains(q, ignoreCase = true) ||
                r.expiryDate.contains(q, ignoreCase = true) ||
                r.activationDate.contains(q, ignoreCase = true)
        }
    }

    val selectedValidRows = remember(rows) {
        rows.filter { it.selected && it.isValid }
    }
    val allSelected = remember(rows) {
        rows.isNotEmpty() && rows.all { it.selected }
    }

    fun updateRow(localId: String, transform: (ParsedCustomerRow) -> ParsedCustomerRow) {
        rows = rows.map { if (it.localId == localId) transform(it) else it }
    }

    BackHandler(enabled = !isSaving && !isParsing) { onBack() }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                navigationIcon = {
                    TopLeftBackButton(
                        onClick = { if (!isSaving) onBack() },
                        enabled = !isSaving,
                        modifier = Modifier.padding(start = 6.dp),
                        testTag = "smart_pdf_back_button"
                    )
                },
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Streaming PDF / CSV / XLSX Importer",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "50 MB+ Safe • 200-Row Batch Sync • Auto-Link ONUs",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    TopRightHomeButton(
                        onClick = { if (!isSaving) onHome() },
                        enabled = !isSaving,
                        modifier = Modifier.padding(end = 6.dp),
                        testTag = "smart_pdf_home_button"
                    )
                }
            )
        },
        bottomBar = {
            if (rows.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val prog = saveProgress
                        if (isSaving && prog != null && prog.second > 0) {
                            val pct = ((prog.first.toFloat() / prog.second.toFloat()) * 100f).toInt().coerceIn(0, 100)
                            Text(
                                text = "Committing 200-row batches: ${prog.first} / ${prog.second} ($pct%)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LinearProgressIndicator(
                                progress = { (prog.first.toFloat() / prog.second.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                        }
                        Button(
                            enabled = !isSaving && selectedValidRows.isNotEmpty(),
                            onClick = {
                                isSaving = true
                                errorText = null
                                successSummary = null
                                val toSave = selectedValidRows
                                saveProgress = 0 to toSave.size
                                scope.launch {
                                    val res = repository.batchUpsertCustomers(
                                        rows = toSave,
                                        oltOnus = liveOnus
                                    ) { done, total ->
                                        saveProgress = done to total
                                    }
                                    isSaving = false
                                    saveProgress = null
                                    res.fold(
                                        onSuccess = { stats ->
                                            val msg = "Saved ${stats.upsertedCount} customer(s) to Firestore (${stats.linkedOnuCount} auto-linked to OLT ONUs)!"
                                            successSummary = msg
                                            Toast.makeText(context, "✅ $msg", Toast.LENGTH_LONG).show()
                                            onLoadCompleted(stats.upsertedCount)
                                        },
                                        onFailure = { err ->
                                            errorText = err.message ?: "Failed to upsert customers into Firestore."
                                        }
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF059669),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 50.dp)
                                .testTag("smart_pdf_confirm_load_button")
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                val p = saveProgress
                                Text(
                                    text = if (p != null) "Syncing ${p.first}/${p.second}..." else "Syncing...",
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "✅ Save ${selectedValidRows.size} Customers ($linkedOnuPreviewCount OLT Linked)",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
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
            // Hero Upload Card
            item(key = "pdf_loader_hero") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.size(width = 72.dp, height = 44.dp)
                            ) {
                                AsyncImage(
                                    model = R.drawable.img_oneclick_letterhead_logo,
                                    contentDescription = "OneClick Internet Broadband Services",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Streaming PDF / CSV / XLSX Importer",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = "Handles 50 MB+ PDFs & 5,000+ rows smoothly on background IO with 200-row batched Firestore sync & ONU auto-link.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        if (isParsing) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                LinearProgressIndicator(
                                    progress = { parseProgress.coerceIn(0.05f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .testTag("smart_pdf_parse_progress")
                                )
                                Text(
                                    text = "${(parseProgress * 100).toInt().coerceIn(1, 100)}% • ${parseStage.ifBlank { "Streaming file..." }}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                enabled = !isParsing && !isSaving,
                                onClick = {
                                    pdfPickerLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "text/csv",
                                            "text/comma-separated-values",
                                            "text/plain",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "application/vnd.ms-excel"
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("smart_pdf_pick_file_button")
                            ) {
                                if (isParsing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Streaming...")
                                } else {
                                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (loadedFileName.isBlank()) "Pick PDF / CSV / XLSX" else "Pick Another File",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            OutlinedButton(
                                enabled = !isParsing && !isSaving,
                                onClick = {
                                    rows = listOf(ParsedCustomerRow()) + rows
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("smart_pdf_add_row_button")
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add", fontWeight = FontWeight.Bold)
                            }
                        }

                        if (loadedFileName.isNotBlank()) {
                            Text(
                                text = "Loaded: $loadedFileName ($loadedPageCount page${if (loadedPageCount == 1) "" else "s"}) • ${rows.size} row(s) • $linkedOnuPreviewCount ONU link(s)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (duplicateStats.first > 0 || duplicateStats.second > 0) {
                item(key = "pdf_loader_duplicate_preview") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth().testTag("pdf_duplicate_conflict_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, tint = Color(0xFFB45309))
                            Text(
                                text = "Pre-Import Conflict Check: ${duplicateStats.first} duplicate User ID(s) and ${duplicateStats.second} duplicate 10-digit Mobile(s) detected. Duplicate entries and archived records will be safely skipped during import.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF78350F),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (successSummary != null) {
                item(key = "pdf_loader_success") {
                    Surface(
                        color = Color(0xFF064E3B),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF34D399))
                            Text(
                                text = successSummary!!,
                                color = Color(0xFFD1FAE5),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (errorText != null) {
                item(key = "pdf_loader_error") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorText!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (warningText != null) {
                item(key = "pdf_loader_warning") {
                    Surface(
                        color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "⚠️ $warningText",
                            color = Color(0xFFFDE68A),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            if (rawExtractedText.isNotBlank()) {
                item(key = "pdf_raw_text_toggle") {
                    OutlinedCard(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Extracted Text Preview (${rawExtractedText.length} chars)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(onClick = { showRawText = !showRawText }) {
                                    Text(if (showRawText) "Hide" else "Show")
                                }
                            }
                            AnimatedVisibility(visible = showRawText) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 200.dp)
                                ) {
                                    Text(
                                        text = rawExtractedText.take(4000),
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (rows.isNotEmpty()) {
                item(key = "preview_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Parsed Customers Preview (${rows.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                            TextButton(
                                onClick = {
                                    val nextState = !allSelected
                                    rows = rows.map { it.copy(selected = nextState) }
                                },
                                modifier = Modifier.testTag("smart_pdf_select_all_button")
                            ) {
                                Text(if (allSelected) "Deselect All" else "Select All")
                            }
                        }
                        OutlinedTextField(
                            value = previewSearch,
                            onValueChange = { previewSearch = it },
                            placeholder = { Text("Filter parsed rows...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                itemsIndexed(filteredRows, key = { _, item -> item.localId }) { idx, row ->
                    EditableParsedCustomerCard(
                        index = idx + 1,
                        row = row,
                        matchedOnu = matchedOnuByRowId[row.localId],
                        enabled = !isSaving,
                        onUpdate = { updated -> updateRow(row.localId) { updated } },
                        onRemove = { rows = rows.filterNot { it.localId == row.localId } }
                    )
                }
            }
        }
    }
}

@Composable
private fun EditableParsedCustomerCard(
    index: Int,
    row: ParsedCustomerRow,
    matchedOnu: OltOnuItem?,
    enabled: Boolean,
    onUpdate: (ParsedCustomerRow) -> Unit,
    onRemove: () -> Unit
) {
    val borderColor = when {
        !row.selected -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        row.isValid -> Color(0xFF10B981).copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = row.selected,
                    enabled = enabled,
                    onCheckedChange = { checked -> onUpdate(row.copy(selected = checked)) }
                )
                Text(
                    text = "#$index • ${row.cleanUserId.ifBlank { "Needs User ID" }}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (row.isValid) Color(0xFF064E3B) else MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (row.isValid) "READY" else "FIX FIELDS",
                        color = if (row.isValid) Color(0xFF34D399) else MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                IconButton(
                    enabled = enabled,
                    onClick = onRemove,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Remove row",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (matchedOnu != null) {
                val onuBg = if (matchedOnu.isOnline) Color(0xFF064E3B).copy(alpha = 0.16f) else Color(0xFFB91C1C).copy(alpha = 0.12f)
                val onuFg = if (matchedOnu.isOnline) Color(0xFF047857) else Color(0xFFB91C1C)
                Surface(
                    color = onuBg,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "🔗 OLT Match (${if (matchedOnu.isOnline) "Online" else "Offline"}): ${matchedOnu.portLabel} ${matchedOnu.onuId} • ${matchedOnu.normalizedMac} • Rx ${matchedOnu.displayRxPower}",
                        color = onuFg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            OutlinedTextField(
                value = row.name,
                enabled = enabled,
                onValueChange = { onUpdate(row.copy(name = it)) },
                label = { Text("Name", fontSize = 11.sp) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = row.userId,
                    enabled = enabled,
                    onValueChange = { onUpdate(row.copy(userId = it)) },
                    label = { Text("User ID", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = row.mobile,
                    enabled = enabled,
                    onValueChange = { onUpdate(row.copy(mobile = it)) },
                    label = { Text("Mobile", fontSize = 11.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = row.email,
                enabled = enabled,
                onValueChange = { onUpdate(row.copy(email = it)) },
                label = { Text("Email", fontSize = 11.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = row.address,
                enabled = enabled,
                onValueChange = { onUpdate(row.copy(address = it)) },
                label = { Text("Address", fontSize = 11.sp) },
                maxLines = 2,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = row.plan,
                enabled = enabled,
                onValueChange = { onUpdate(row.copy(plan = it)) },
                label = { Text("Plan", fontSize = 11.sp) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = row.expiryDate,
                    enabled = enabled,
                    onValueChange = { onUpdate(row.copy(expiryDate = it)) },
                    label = { Text("Expiry", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = row.activationDate,
                    enabled = enabled,
                    onValueChange = { onUpdate(row.copy(activationDate = it)) },
                    label = { Text("Activation", fontSize = 11.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
