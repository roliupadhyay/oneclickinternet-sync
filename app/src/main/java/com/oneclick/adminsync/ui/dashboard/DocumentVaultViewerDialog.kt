package com.oneclick.adminsync.ui.dashboard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.oneclick.adminsync.data.model.CustomerDocumentItem
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import java.io.File

@Composable
fun DocumentViewerDialog(
    doc: CustomerDocumentItem,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    isDeleting: Boolean = false
) {
    val source = PreviewFileSource.RemoteOrDataUrl(
        url = doc.safeHttpOrDataUrl,
        title = doc.documentType.ifBlank { "KYC Document" },
        subtitle = listOfNotNull(
            doc.customerName.takeIf { it.isNotBlank() },
            doc.userId.takeIf { it.isNotBlank() },
            doc.mobileNumber.takeIf { it.isNotBlank() }
        ).joinToString(" • "),
        suggestedFileName = doc.fileName.ifBlank {
            "${doc.documentType}_${doc.userId}".replace(Regex("[^a-zA-Z0-9_-]"), "_") + if (doc.isPdf) ".pdf" else ".jpg"
        },
        isPdfHint = doc.isPdf,
        shareSubject = "OneClick KYC: ${doc.documentType} (${doc.customerName})",
        shareText = "Customer KYC Document: ${doc.documentType} for ${doc.customerName} (${doc.userId})"
    )

    UnifiedFilePreviewDialog(
        source = source,
        onDismiss = onDismiss,
        statusBadgeText = doc.source.ifBlank { "KYC" },
        statusBadgeColor = Color(0xFF0284C7),
        saveAsTestTag = "viewer_save_as_button",
        saveToDownloadsTestTag = "viewer_download_button",
        shareTestTag = "viewer_share_button",
        deleteTestTag = "viewer_delete_button",
        onDelete = onDelete,
        isDeleting = isDeleting
    )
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
                    text = "Uploaded to shared Firebase Storage (customer_docs/{userId}/...) & synced in 0s to customers/{userId}.documents across Website, AdminSync & Customer App.",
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
