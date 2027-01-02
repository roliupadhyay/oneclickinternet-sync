package com.oneclick.adminsync.ui.dashboard

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.ui.components.TopRightHomeButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val ViewerBackdrop = Color(0xFF060B19)
private val ViewerChrome = Color(0xFF0F172A)
private val ViewerSurface = Color(0xFF1E293B)
private val ViewerBorder = Color(0xFF334155)
private val ViewerSaveAsBlue = Color(0xFF2563EB)
private val ViewerDownloadsEmerald = Color(0xFF059669)
private val ViewerShareViolet = Color(0xFF4F46E5)

@Composable
fun UnifiedFilePreviewDialog(
    source: PreviewFileSource,
    onDismiss: () -> Unit,
    onHome: (() -> Unit)? = null,
    statusBadgeText: String? = null,
    statusBadgeColor: Color = Color(0xFF048A5B),
    isTestPaymentBadge: Boolean = false,
    showExternalOpenButton: Boolean = true,
    saveAsTestTag: String = "preview_save_as_button",
    saveToDownloadsTestTag: String = "preview_download_button",
    shareTestTag: String = "preview_share_button",
    deleteTestTag: String = "preview_delete_button",
    onDelete: (() -> Unit)? = null,
    isDeleting: Boolean = false,
    extraBottomActions: (@Composable ColumnScope.(LoadedPreviewFile, Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLoading by remember(source) { mutableStateOf(true) }
    var loadError by remember(source) { mutableStateOf<String?>(null) }
    var loadedFile by remember(source) { mutableStateOf<LoadedPreviewFile?>(null) }
    var currentPageIndex by remember(source) { mutableIntStateOf(0) }
    var pdfPageBitmap by remember(source) { mutableStateOf<Bitmap?>(null) }
    var isPageRendering by remember(source) { mutableStateOf(false) }
    var showJumpPageDialog by remember(source) { mutableStateOf(false) }
    var jumpPageInput by remember(source) { mutableStateOf("") }
    var isActionBusy by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember(source) { mutableStateOf(false) }

    val pdfSession = remember(loadedFile?.file?.absolutePath, loadedFile?.contentKind) {
        val current = loadedFile
        if (current != null && current.contentKind == PreviewContentKind.PDF) {
            LazyPdfRendererSession(current.file)
        } else {
            null
        }
    }

    DisposableEffect(pdfSession) {
        onDispose {
            pdfSession?.close()
            pdfPageBitmap = null
        }
    }

    var zoomScale by remember(source) { mutableFloatStateOf(1f) }
    var panOffset by remember(source) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val nextScale = (zoomScale * zoomChange).coerceIn(1f, 5f)
        zoomScale = nextScale
        if (nextScale > 1f) {
            panOffset += offsetChange
        } else {
            panOffset = Offset.Zero
        }
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = CreateDocumentWithMimeContract()
    ) { destUri ->
        val current = loadedFile ?: return@rememberLauncherForActivityResult
        if (destUri == null) return@rememberLauncherForActivityResult
        isActionBusy = true
        scope.launch {
            val res = writePreviewFileToUriAsync(context, current.file, destUri)
            isActionBusy = false
            res.fold(
                onSuccess = { msg ->
                    Toast.makeText(context, "✅ $msg", Toast.LENGTH_LONG).show()
                },
                onFailure = { err ->
                    Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    LaunchedEffect(source) {
        isLoading = true
        loadError = null
        loadedFile = null
        pdfPageBitmap = null
        currentPageIndex = 0
        zoomScale = 1f
        panOffset = Offset.Zero

        loadPreviewFile(context, source).fold(
            onSuccess = { loaded ->
                loadedFile = loaded
                isLoading = false
            },
            onFailure = { err ->
                loadError = err.message ?: "Unable to preview this file."
                isLoading = false
            }
        )
    }

    LaunchedEffect(pdfSession, loadedFile, currentPageIndex) {
        val current = loadedFile ?: return@LaunchedEffect
        val session = pdfSession ?: return@LaunchedEffect
        if (current.contentKind == PreviewContentKind.PDF && current.pdfPageCount > 0) {
            val safeIndex = currentPageIndex.coerceIn(0, current.pdfPageCount - 1)
            isPageRendering = true
            val bmp = withContext(Dispatchers.IO) {
                session.renderPage(safeIndex)
            }
            pdfPageBitmap = bmp
            isPageRendering = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler { onDismiss() }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(ViewerBackdrop),
            color = ViewerBackdrop
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Sleek Top Header Bar
                Surface(
                    color = ViewerChrome,
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TopLeftBackButton(
                            onClick = onDismiss,
                            testTag = "preview_back_button",
                            containerColor = ViewerSurface,
                            borderColor = ViewerBorder,
                            contentColor = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = source.title.ifBlank { "File Preview" },
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isTestPaymentBadge) {
                                    Surface(
                                        color = Color(0xFF1E3A8A),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.testTag("invoice_test_payment_badge")
                                    ) {
                                        Text(
                                            text = "TEST",
                                            color = Color(0xFFDBEAFE),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (!statusBadgeText.isNullOrBlank()) {
                                    Surface(
                                        color = statusBadgeColor,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = statusBadgeText,
                                            color = Color.White,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            val subText = buildString {
                                if (source.subtitle.isNotBlank()) append(source.subtitle)
                                loadedFile?.let { loaded ->
                                    if (isNotEmpty()) append(" • ")
                                    append(formatPreviewBytesLabel(loaded.sizeBytes))
                                }
                            }
                            if (subText.isNotBlank()) {
                                Text(
                                    text = subText,
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (loadedFile != null && showExternalOpenButton) {
                            IconButton(
                                onClick = {
                                    loadedFile?.let { openLoadedPreviewFileExternally(context, it) }
                                },
                                modifier = Modifier.testTag("preview_open_external_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open Externally",
                                    tint = Color(0xFF60A5FA)
                                )
                            }
                        }
                        if (onHome != null) {
                            TopRightHomeButton(
                                onClick = onHome,
                                testTag = "preview_home_button"
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("preview_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close preview",
                                tint = Color.White
                            )
                        }
                    }
                }

                // Full-Screen Preview Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = Color(0xFF60A5FA))
                                Text(
                                    text = "Rendering in-app preview...",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        loadError != null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BrokenImage,
                                    contentDescription = null,
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = loadError ?: "Unable to preview this file.",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                if (source is PreviewFileSource.RemoteOrDataUrl &&
                                    source.url.trim().startsWith("http", ignoreCase = true)
                                ) {
                                    Button(
                                        onClick = {
                                            try {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(source.url.trim()))
                                                )
                                            } catch (_: Exception) {
                                            }
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open Link Externally")
                                    }
                                }
                            }
                        }

                        loadedFile != null -> {
                            val current = loadedFile!!
                            when (current.contentKind) {
                                PreviewContentKind.PDF, PreviewContentKind.IMAGE -> {
                                    val displayBitmap = if (current.contentKind == PreviewContentKind.PDF) {
                                        pdfPageBitmap
                                    } else {
                                        current.bitmap
                                    }
                                    if (displayBitmap != null && !displayBitmap.isRecycled) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (current.contentKind == PreviewContentKind.PDF) {
                                                        ViewerSurface
                                                    } else {
                                                        Color.Black
                                                    }
                                                )
                                                .pointerInput(currentPageIndex) {
                                                    detectTapGestures(
                                                        onDoubleTap = {
                                                            if (zoomScale > 1.2f) {
                                                                zoomScale = 1f
                                                                panOffset = Offset.Zero
                                                            } else {
                                                                zoomScale = 2.5f
                                                            }
                                                        }
                                                    )
                                                }
                                                .transformable(state = transformState),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                bitmap = displayBitmap.asImageBitmap(),
                                                contentDescription = current.displayName,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer(
                                                        scaleX = zoomScale,
                                                        scaleY = zoomScale,
                                                        translationX = panOffset.x,
                                                        translationY = panOffset.y
                                                    )
                                            )
                                            if (isPageRendering && current.contentKind == PreviewContentKind.PDF) {
                                                CircularProgressIndicator(
                                                    color = Color(0xFF60A5FA),
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(12.dp)
                                                        .size(22.dp),
                                                    strokeWidth = 2.5.dp
                                                )
                                            }
                                        }
                                    } else {
                                        CircularProgressIndicator(color = Color(0xFF60A5FA))
                                    }
                                }

                                PreviewContentKind.TEXT -> {
                                    Surface(
                                        color = ViewerSurface,
                                        border = BorderStroke(1.dp, ViewerBorder),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(14.dp)
                                        ) {
                                            Text(
                                                text = current.textSnippet.orEmpty(),
                                                color = Color(0xFFE2E8F0),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.5.sp,
                                                lineHeight = 16.sp
                                            )
                                        }
                                    }
                                }

                                PreviewContentKind.BINARY_FILE -> {
                                    BinaryAttachmentPreviewCard(
                                        loaded = current,
                                        onOpenExternal = { openLoadedPreviewFileExternally(context, current) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Sleek Bottom Action & Zoom/Pagination Bar
                if (loadedFile != null) {
                    val current = loadedFile!!
                    Surface(
                        color = ViewerChrome,
                        tonalElevation = 6.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Page navigation + zoom bar for PDF / Images
                            if (current.contentKind == PreviewContentKind.PDF ||
                                current.contentKind == PreviewContentKind.IMAGE
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    if (current.contentKind == PreviewContentKind.PDF && current.pdfPageCount > 1) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                enabled = currentPageIndex > 0,
                                                onClick = {
                                                    currentPageIndex = (currentPageIndex - 1).coerceAtLeast(0)
                                                    zoomScale = 1f
                                                    panOffset = Offset.Zero
                                                },
                                                modifier = Modifier.testTag("preview_prev_page_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                    contentDescription = "Previous page",
                                                    tint = if (currentPageIndex > 0) Color.White else Color.Gray
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = ViewerSurface,
                                                border = BorderStroke(1.dp, ViewerBorder),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clickable {
                                                        jumpPageInput = "${currentPageIndex + 1}"
                                                        showJumpPageDialog = true
                                                    }
                                                    .testTag("preview_page_counter_chip")
                                            ) {
                                                Text(
                                                    text = "Page ${currentPageIndex + 1} / ${current.pdfPageCount}",
                                                    color = Color.White,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 12.sp,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                            IconButton(
                                                enabled = currentPageIndex < current.pdfPageCount - 1,
                                                onClick = {
                                                    currentPageIndex = (currentPageIndex + 1).coerceAtMost(current.pdfPageCount - 1)
                                                    zoomScale = 1f
                                                    panOffset = Offset.Zero
                                                },
                                                modifier = Modifier.testTag("preview_next_page_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                    contentDescription = "Next page",
                                                    tint = if (currentPageIndex < current.pdfPageCount - 1) Color.White else Color.Gray
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = if (current.contentKind == PreviewContentKind.PDF) {
                                                "A4 PDF Page • Pinch or tap + to zoom"
                                            } else {
                                                "Image Preview • Pinch or tap + to zoom"
                                            },
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.5.sp
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                zoomScale = (zoomScale - 0.5f).coerceIn(1f, 4f)
                                                if (zoomScale == 1f) panOffset = Offset.Zero
                                            },
                                            modifier = Modifier.testTag("preview_zoom_out_button")
                                        ) {
                                            Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = Color.White)
                                        }
                                        Text(
                                            text = "${(zoomScale * 100).toInt()}%",
                                            color = Color(0xFFE2E8F0),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        IconButton(
                                            onClick = {
                                                zoomScale = (zoomScale + 0.5f).coerceIn(1f, 4f)
                                            },
                                            modifier = Modifier.testTag("preview_zoom_in_button")
                                        ) {
                                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
                                        }
                                    }
                                }
                            }

                            // Primary Unified Action Bar: "💾 Save As", "⬇️ Save to Downloads", "📤 Share"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    enabled = !isActionBusy,
                                    onClick = {
                                        saveAsLauncher.launch(
                                            CreateDocumentRequest(
                                                fileName = current.displayName,
                                                mimeType = current.mimeType
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ViewerSaveAsBlue,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag(saveAsTestTag)
                                ) {
                                    Text(
                                        text = "⬇️ Save As",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    enabled = !isActionBusy,
                                    onClick = {
                                        isActionBusy = true
                                        scope.launch {
                                            val res = savePreviewFileToDownloadsAsync(context, current)
                                            isActionBusy = false
                                            res.fold(
                                                onSuccess = { msg ->
                                                    Toast.makeText(context, "✅ $msg", Toast.LENGTH_LONG).show()
                                                },
                                                onFailure = { err ->
                                                    Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                                }
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ViewerDownloadsEmerald,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag(saveToDownloadsTestTag)
                                ) {
                                    Text(
                                        text = "⬇️ Save to Downloads",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    enabled = !isActionBusy,
                                    onClick = { shareLoadedPreviewFile(context, current) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ViewerShareViolet,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .weight(0.95f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag(shareTestTag)
                                ) {
                                    Text(
                                        text = "📤 Share",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (onDelete != null) {
                                OutlinedButton(
                                    enabled = !isActionBusy && !isDeleting,
                                    onClick = { showDeleteConfirm = true },
                                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.7f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFCA5A5)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag(deleteTestTag)
                                ) {
                                    if (isDeleting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = Color(0xFFFCA5A5)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Deleting...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    } else {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("🗑️ Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            extraBottomActions?.invoke(this, current, isActionBusy)
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { if (!isDeleting) showDeleteConfirm = false },
            title = { Text("Delete Document?", fontWeight = FontWeight.Bold) },
            text = {
                Text("This permanently removes \"${source.title}\" from the shared Cloud PDF Vault across Website, AdminSync, and Customer App.")
            },
            confirmButton = {
                Button(
                    enabled = !isDeleting,
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(enabled = !isDeleting, onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showJumpPageDialog && loadedFile != null) {
        val total = loadedFile!!.pdfPageCount.coerceAtLeast(1)
        AlertDialog(
            onDismissRequest = { showJumpPageDialog = false },
            title = { Text("Jump to Page (1 - $total)", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = jumpPageInput,
                    onValueChange = { raw -> jumpPageInput = raw.filter { it.isDigit() }.take(5) },
                    label = { Text("Page Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preview_jump_page_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = jumpPageInput.toIntOrNull()?.coerceIn(1, total) ?: (currentPageIndex + 1)
                        currentPageIndex = target - 1
                        zoomScale = 1f
                        panOffset = Offset.Zero
                        showJumpPageDialog = false
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Go")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showJumpPageDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun BinaryAttachmentPreviewCard(
    loaded: LoadedPreviewFile,
    onOpenExternal: () -> Unit
) {
    val isApk = loaded.displayName.lowercase(Locale.ROOT).endsWith(".apk") ||
        loaded.mimeType.contains("android.package-archive")

    Surface(
        color = ViewerSurface,
        border = BorderStroke(1.dp, ViewerBorder),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = if (isApk) Color(0xFF065F46) else Color(0xFF1E3A8A),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(68.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isApk) Icons.Default.Android else Icons.Default.Description,
                        contentDescription = null,
                        tint = if (isApk) Color(0xFF34D399) else Color(0xFF93C5FD),
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            Surface(
                color = Color(0xFF0F172A),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, ViewerBorder)
            ) {
                Text(
                    text = if (isApk) "ANDROID APK PACKAGE" else loaded.displayName.substringAfterLast('.', "FILE").uppercase(Locale.ROOT),
                    color = Color(0xFF93C5FD),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Text(
                text = loaded.displayName,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${formatPreviewBytesLabel(loaded.sizeBytes)} • Ready to Save As, Save to Downloads, or Share",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )

            OutlinedButton(
                onClick = onOpenExternal,
                border = BorderStroke(1.dp, Color(0xFF60A5FA)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF93C5FD)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isApk) "Install / Open APK" else "Open with Device App",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
