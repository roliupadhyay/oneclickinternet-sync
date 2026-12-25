package com.oneclick.adminsync.ui.dashboard

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.oneclick.adminsync.data.model.CustomerDocumentItem
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

private data class LoadedVaultDocument(
    val file: File,
    val isPdf: Boolean,
    val mimeType: String,
    val displayName: String,
    val bitmap: Bitmap? = null,
    val pdfPageCount: Int = 0
)

private val vaultHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

@Composable
fun DocumentViewerDialog(
    doc: CustomerDocumentItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isLoading by remember(doc.id, doc.documentUrl) { mutableStateOf(true) }
    var loadError by remember(doc.id, doc.documentUrl) { mutableStateOf<String?>(null) }
    var loadedDoc by remember(doc.id, doc.documentUrl) { mutableStateOf<LoadedVaultDocument?>(null) }
    var currentPageIndex by remember(doc.id, doc.documentUrl) { mutableIntStateOf(0) }
    var pdfPageBitmap by remember(doc.id, doc.documentUrl) { mutableStateOf<Bitmap?>(null) }
    var isSavingDownload by remember { mutableStateOf(false) }

    var zoomScale by remember(doc.id, doc.documentUrl) { mutableFloatStateOf(1f) }
    var panOffset by remember(doc.id, doc.documentUrl) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
        zoomScale = nextScale
        if (nextScale > 1f) {
            panOffset += offsetChange
        } else {
            panOffset = Offset.Zero
        }
    }

    LaunchedEffect(doc.id, doc.documentUrl) {
        isLoading = true
        loadError = null
        loadedDoc = null
        pdfPageBitmap = null
        currentPageIndex = 0
        zoomScale = 1f
        panOffset = Offset.Zero

        val result = loadVaultDocumentFile(context, doc)
        result.fold(
            onSuccess = { loaded ->
                loadedDoc = loaded
                isLoading = false
            },
            onFailure = { err ->
                loadError = err.message ?: "Unable to load document."
                isLoading = false
            }
        )
    }

    LaunchedEffect(loadedDoc, currentPageIndex) {
        val loaded = loadedDoc ?: return@LaunchedEffect
        if (loaded.isPdf && loaded.pdfPageCount > 0) {
            val safeIndex = currentPageIndex.coerceIn(0, loaded.pdfPageCount - 1)
            val bmp = withContext(Dispatchers.IO) {
                renderPdfPage(loaded.file, safeIndex)
            }
            pdfPageBitmap = bmp
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { onDismiss() }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060B19)),
            color = Color(0xFF060B19)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Viewer Header
                Surface(
                    color = Color(0xFF0F172A),
                    tonalElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TopLeftBackButton(
                            onClick = onDismiss,
                            testTag = "viewer_close_button",
                            containerColor = Color(0xFF1E293B),
                            borderColor = Color(0xFF334155),
                            contentColor = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = doc.documentType.ifBlank { "KYC Document" },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = listOfNotNull(
                                doc.customerName.takeIf { it.isNotBlank() },
                                doc.userId.takeIf { it.isNotBlank() },
                                doc.mobileNumber.takeIf { it.isNotBlank() }
                            ).joinToString(" • ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (loadedDoc != null) {
                            IconButton(
                                enabled = !isSavingDownload,
                                onClick = {
                                    val current = loadedDoc ?: return@IconButton
                                    isSavingDownload = true
                                    scope.launch {
                                        val saveRes = saveVaultFileToDownloads(context, current)
                                        isSavingDownload = false
                                        saveRes.fold(
                                            onSuccess = { msg ->
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            },
                                            onFailure = { err ->
                                                Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("viewer_download_button")
                            ) {
                                if (isSavingDownload) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = Color(0xFF34D399),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Download Document",
                                        tint = Color(0xFF34D399)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    val current = loadedDoc ?: return@IconButton
                                    try {
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            current.file
                                        )
                                        val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(uri, current.mimeType)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(openIntent, "Open Document"))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "No external app found to open this file", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.testTag("viewer_open_external_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open Externally",
                                    tint = Color(0xFF60A5FA)
                                )
                            }
                        }
                    }
                }

                // Viewer Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLoading -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = Color(0xFF60A5FA))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Loading KYC document...",
                                    color = Color(0xFFCBD5E1),
                                    fontSize = 13.sp
                                )
                            }
                        }
                        loadError != null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BrokenImage,
                                    contentDescription = null,
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = loadError ?: "Unable to preview document",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 13.sp
                                )
                                if (doc.safeHttpOrDataUrl.startsWith("http", ignoreCase = true)) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = {
                                            try {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(doc.safeHttpOrDataUrl))
                                                )
                                            } catch (_: Exception) {
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Open URL in Browser")
                                    }
                                }
                            }
                        }
                        loadedDoc != null -> {
                            val current = loadedDoc!!
                            val displayBitmap = if (current.isPdf) pdfPageBitmap else current.bitmap
                            if (displayBitmap != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (current.isPdf) Color(0xFF1E293B) else Color.Black)
                                        .transformable(state = transformState),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = displayBitmap.asImageBitmap(),
                                        contentDescription = doc.documentType,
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
                                }
                            } else {
                                CircularProgressIndicator(color = Color(0xFF60A5FA))
                            }
                        }
                    }
                }

                // Bottom Controls (Zoom + PDF Page Navigation)
                if (loadedDoc != null) {
                    val current = loadedDoc!!
                    Surface(
                        color = Color(0xFF0F172A),
                        tonalElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (current.isPdf && current.pdfPageCount > 1) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        enabled = currentPageIndex > 0,
                                        onClick = {
                                            currentPageIndex = (currentPageIndex - 1).coerceAtLeast(0)
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            contentDescription = "Previous page",
                                            tint = if (currentPageIndex > 0) Color.White else Color.Gray
                                        )
                                    }
                                    Text(
                                        text = "Page ${currentPageIndex + 1} / ${current.pdfPageCount}",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                    IconButton(
                                        enabled = currentPageIndex < current.pdfPageCount - 1,
                                        onClick = {
                                            currentPageIndex = (currentPageIndex + 1).coerceAtMost(current.pdfPageCount - 1)
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        }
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
                                    text = if (current.isPdf) "PDF Document (1 Page)" else "Pinch or tap + to zoom",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        zoomScale = (zoomScale - 0.5f).coerceIn(1f, 4f)
                                        if (zoomScale == 1f) panOffset = Offset.Zero
                                    }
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
                                    }
                                ) {
                                    Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachKycDocumentDialog(
    initialUserId: String,
    initialCustomerName: String,
    initialMobileNumber: String,
    isUploading: Boolean,
    errorText: String?,
    onDismiss: () -> Unit,
    onUpload: (userId: String, customerName: String, mobile: String, docType: String, uri: Uri) -> Unit
) {
    val context = LocalContext.current

    var userId by remember(initialUserId) { mutableStateOf(initialUserId) }
    var customerName by remember(initialCustomerName) { mutableStateOf(initialCustomerName) }
    var mobileNumber by remember(initialMobileNumber) { mutableStateOf(initialMobileNumber) }
    var selectedDocType by remember { mutableStateOf(CustomerDocumentItem.KYC_DOCUMENT_TYPES.first()) }
    var docTypeExpanded by remember { mutableStateOf(false) }

    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedLabel by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }

    fun createCameraUri(): Uri {
        val dir = File(context.cacheDir, "kyc_captures").apply { mkdirs() }
        val photoFile = File(dir, "kyc_cam_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
    }

    fun inspectPickedName(uri: Uri, fallback: String): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else null
            } ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            pickedUri = uri
            pickedLabel = "Camera Photo (${uri.lastPathSegment ?: "capture.jpg"})"
            localError = null
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createCameraUri()
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            localError = "Camera permission is required to capture KYC photos."
        }
    }

    // Zero-permission Photo Picker per Google Play policy
    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            pickedLabel = inspectPickedName(uri, "Gallery Image")
            localError = null
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            pickedLabel = inspectPickedName(uri, "Selected PDF / Document")
            localError = null
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isUploading) onDismiss() },
        title = {
            BackHandler(enabled = !isUploading) { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = { if (!isUploading) onDismiss() },
                    enabled = !isUploading,
                    testTag = "attach_kyc_back_button"
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Upload / Attach KYC Document", fontWeight = FontWeight.Bold, fontSize = 17.sp)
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
                Text(
                    text = "Synced directly to (default) Firestore DB customer_documents & customers.",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text("Customer User ID") },
                    placeholder = { Text("Enter User ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kyc_upload_userid_input")
                )

                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Customer Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = mobileNumber,
                    onValueChange = { mobileNumber = it },
                    label = { Text("Mobile Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kyc_upload_mobile_input")
                )

                ExposedDropdownMenuBox(
                    expanded = docTypeExpanded,
                    onExpandedChange = { docTypeExpanded = !docTypeExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedDocType,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Document Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = docTypeExpanded) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = docTypeExpanded,
                        onDismissRequest = { docTypeExpanded = false }
                    ) {
                        CustomerDocumentItem.KYC_DOCUMENT_TYPES.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    selectedDocType = option
                                    docTypeExpanded = false
                                }
                            )
                        }
                    }
                }

                Text(
                    text = "Select Source (Camera / Gallery / PDF):",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !isUploading,
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                val uri = createCameraUri()
                                pendingCameraUri = uri
                                takePictureLauncher.launch(uri)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("kyc_pick_camera_button")
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Camera", fontSize = 11.5.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        enabled = !isUploading,
                        onClick = {
                            galleryPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("kyc_pick_gallery_button")
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Gallery", fontSize = 11.5.sp, maxLines = 1)
                    }

                    OutlinedButton(
                        enabled = !isUploading,
                        onClick = {
                            filePickerLauncher.launch(arrayOf("application/pdf", "image/*"))
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("kyc_pick_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF", fontSize = 11.5.sp, maxLines = 1)
                    }
                }

                if (pickedUri != null) {
                    Surface(
                        color = Color(0xFF064E3B),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Selected: $pickedLabel",
                                color = Color(0xFFD1FAE5),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                val errToShow = errorText ?: localError
                if (!errToShow.isNullOrBlank()) {
                    Text(
                        text = errToShow,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isUploading && pickedUri != null,
                onClick = {
                    val uri = pickedUri
                    if (uri == null) {
                        localError = "Please select or capture a KYC image/PDF first."
                        return@Button
                    }
                    if (userId.isBlank() && mobileNumber.isBlank()) {
                        localError = "Enter User ID or Mobile Number so this document is linked."
                        return@Button
                    }
                    localError = null
                    onUpload(userId, customerName, mobileNumber, selectedDocType, uri)
                },
                modifier = Modifier.testTag("kyc_upload_submit_button")
            ) {
                if (isUploading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Uploading...")
                } else {
                    Text("Upload & Sync KYC")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isUploading, onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private suspend fun loadVaultDocumentFile(
    context: Context,
    doc: CustomerDocumentItem
): Result<LoadedVaultDocument> = withContext(Dispatchers.IO) {
    val rawUrl = doc.safeHttpOrDataUrl
    if (rawUrl.isBlank()) {
        return@withContext Result.failure(IllegalArgumentException("No valid document URL or embedded file found."))
    }

    try {
        val dir = File(context.cacheDir, "vault_docs").apply { mkdirs() }
        val safeBase = "${doc.documentType}_${doc.userId}_${doc.id}".replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(48).ifBlank { "kyc_doc" }

        val bytes: ByteArray
        var detectedMime: String

        if (rawUrl.startsWith("data:", ignoreCase = true)) {
            val commaIdx = rawUrl.indexOf(',')
            if (commaIdx <= 0) {
                return@withContext Result.failure(IllegalArgumentException("Malformed embedded document data."))
            }
            val header = rawUrl.substring(5, commaIdx)
            detectedMime = header.substringBefore(';').lowercase().ifBlank {
                if (doc.isPdf) "application/pdf" else "image/jpeg"
            }
            val b64Payload = rawUrl.substring(commaIdx + 1)
            bytes = Base64.decode(b64Payload, Base64.DEFAULT)
        } else {
            val request = Request.Builder().url(rawUrl).build()
            vaultHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Server returned HTTP ${resp.code}"))
                }
                detectedMime = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase().orEmpty()
                bytes = resp.body?.bytes() ?: ByteArray(0)
            }
        }

        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Downloaded document is empty."))
        }

        val hasPdfMagic = bytes.size >= 4 &&
            bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        val isPdf = hasPdfMagic || detectedMime.contains("pdf") || doc.isPdf
        val finalMime = if (isPdf) "application/pdf" else detectedMime.ifBlank { "image/jpeg" }
        val ext = when {
            isPdf -> "pdf"
            finalMime.contains("png") -> "png"
            finalMime.contains("webp") -> "webp"
            else -> "jpg"
        }

        val outFile = File(dir, "$safeBase.$ext")
        FileOutputStream(outFile).use { it.write(bytes) }

        val displayName = doc.fileName.takeIf { it.isNotBlank() } ?: "$safeBase.$ext"

        if (isPdf) {
            val pageCount = ParcelFileDescriptor.open(outFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
            if (pageCount <= 0) {
                return@withContext Result.failure(IllegalStateException("PDF has 0 renderable pages."))
            }
            Result.success(
                LoadedVaultDocument(
                    file = outFile,
                    isPdf = true,
                    mimeType = "application/pdf",
                    displayName = displayName,
                    pdfPageCount = pageCount
                )
            )
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 2048 || bounds.outHeight / sampleSize > 2048) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: return@withContext Result.failure(IllegalStateException("Unable to decode image preview."))
            Result.success(
                LoadedVaultDocument(
                    file = outFile,
                    isPdf = false,
                    mimeType = finalMime,
                    displayName = displayName,
                    bitmap = bmp
                )
            )
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}

private fun renderPdfPage(pdfFile: File, pageIndex: Int): Bitmap? {
    return try {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) return null
                renderer.openPage(pageIndex).use { page ->
                    val targetWidth = 1440
                    val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                    val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}

private suspend fun saveVaultFileToDownloads(
    context: Context,
    loaded: LoadedVaultDocument
): Result<String> = withContext(Dispatchers.IO) {
    try {
        val safeName = loaded.displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, loaded.mimeType)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/OneClickAdmin_Sync"
                )
            }
            val resolver = context.contentResolver
            val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext Result.failure(IllegalStateException("Could not create file in Downloads"))
            resolver.openOutputStream(destUri)?.use { out ->
                loaded.file.inputStream().use { input -> input.copyTo(out) }
            }
            Result.success("Saved to Downloads/OneClickAdmin_Sync/$safeName")
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "OneClickAdmin_Sync"
            ).apply { mkdirs() }
            val destFile = File(downloadsDir, safeName)
            loaded.file.copyTo(destFile, overwrite = true)
            Result.success("Saved to Downloads/OneClickAdmin_Sync/$safeName")
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}
