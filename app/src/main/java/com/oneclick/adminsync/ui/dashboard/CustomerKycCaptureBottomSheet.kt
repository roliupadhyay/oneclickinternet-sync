package com.oneclick.adminsync.ui.dashboard

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.data.repository.OneClickRepository.KycImageInput
import com.oneclick.adminsync.data.repository.OneClickRepository.KycPhotoSlot
import kotlinx.coroutines.launch

private data class KycSlotSelection(
    val bitmap: Bitmap? = null,
    val uri: Uri? = null,
    val existingUrl: String = ""
) {
    val hasPhoto: Boolean
        get() = bitmap != null || uri != null || existingUrl.isNotBlank()

    fun toImageInput(): KycImageInput? = when {
        bitmap != null -> KycImageInput.FromBitmap(bitmap)
        uri != null -> KycImageInput.FromUri(uri)
        existingUrl.isNotBlank() -> KycImageInput.ExistingUrl(existingUrl)
        else -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerKycCaptureBottomSheet(
    entry: UnifiedCustomerEntry,
    repository: OneClickRepository,
    onDismiss: () -> Unit,
    onSaved: (verified: Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val idTypes = remember {
        listOf("Aadhaar", "PAN", "Voter ID", "Driving License", "Passport")
    }
    var selectedIdType by remember(entry.id, entry.displayKycIdType) {
        mutableStateOf(
            entry.displayKycIdType.takeIf { it.isNotBlank() } ?: "Aadhaar"
        )
    }
    var idLast4 by remember(entry.id, entry.kycIdLast4) {
        mutableStateOf(entry.kycIdLast4.filter { it.isDigit() }.takeLast(4))
    }

    var livePhoto by remember(entry.id, entry.safeKycLivePhotoUrl) {
        mutableStateOf(KycSlotSelection(existingUrl = entry.safeKycLivePhotoUrl))
    }
    var idFront by remember(entry.id, entry.safeKycIdFrontUrl, entry.safeDocumentUrl) {
        mutableStateOf(
            KycSlotSelection(
                existingUrl = entry.safeKycIdFrontUrl.ifBlank { entry.safeDocumentUrl }
            )
        )
    }
    var idBack by remember(entry.id, entry.safeKycIdBackUrl) {
        mutableStateOf(KycSlotSelection(existingUrl = entry.safeKycIdBackUrl))
    }

    var pendingCameraSlot by remember { mutableStateOf<KycPhotoSlot?>(null) }
    var pendingGallerySlot by remember { mutableStateOf<KycPhotoSlot?>(null) }

    var isSaving by remember { mutableStateOf(false) }
    var progressMessage by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun assignCapturedBitmap(slot: KycPhotoSlot, bitmap: Bitmap) {
        val next = KycSlotSelection(bitmap = bitmap)
        when (slot) {
            KycPhotoSlot.LIVE_PHOTO -> livePhoto = next
            KycPhotoSlot.ID_FRONT -> idFront = next
            KycPhotoSlot.ID_BACK -> idBack = next
        }
        errorMessage = null
    }

    fun assignPickedUri(slot: KycPhotoSlot, uri: Uri) {
        val next = KycSlotSelection(uri = uri)
        when (slot) {
            KycPhotoSlot.LIVE_PHOTO -> livePhoto = next
            KycPhotoSlot.ID_FRONT -> idFront = next
            KycPhotoSlot.ID_BACK -> idBack = next
        }
        errorMessage = null
    }

    val takePicturePreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        val targetSlot = pendingCameraSlot
        pendingCameraSlot = null
        if (bitmap != null && targetSlot != null) {
            assignCapturedBitmap(targetSlot, bitmap)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted && pendingCameraSlot != null) {
            takePicturePreviewLauncher.launch(null)
        } else {
            pendingCameraSlot = null
            errorMessage = "Camera permission is required to capture KYC photos. You can still pick photos from Gallery."
            Toast.makeText(context, "Camera permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val targetSlot = pendingGallerySlot
        pendingGallerySlot = null
        if (uri != null && targetSlot != null) {
            assignPickedUri(targetSlot, uri)
        }
    }

    fun launchCameraFor(slot: KycPhotoSlot) {
        errorMessage = null
        pendingCameraSlot = slot
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            takePicturePreviewLauncher.launch(null)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun launchGalleryFor(slot: KycPhotoSlot) {
        errorMessage = null
        pendingGallerySlot = slot
        galleryPickerLauncher.launch("image/*")
    }

    fun submitKyc(markVerified: Boolean) {
        val cleanLast4 = idLast4.filter { it.isDigit() }
        if (markVerified) {
            if (cleanLast4.length != 4) {
                errorMessage = "Enter the 4-digit ID Last 4 number before marking KYC Verified."
                return
            }
            if (!livePhoto.hasPhoto) {
                errorMessage = "Capture or pick the Customer Live Photo first."
                return
            }
            if (!idFront.hasPhoto) {
                errorMessage = "Capture or pick the ID Proof Front photo first."
                return
            }
        }
        isSaving = true
        errorMessage = null
        progressMessage = "Preparing KYC images..."
        scope.launch {
            val res = repository.saveCustomerKycVerification(
                context = context,
                entry = entry,
                idType = selectedIdType,
                idLast4 = cleanLast4,
                livePhoto = livePhoto.toImageInput(),
                idFront = idFront.toImageInput(),
                idBack = idBack.toImageInput(),
                markVerified = markVerified,
                onStatusProgress = { msg -> progressMessage = msg }
            )
            isSaving = false
            progressMessage = ""
            res.fold(
                onSuccess = {
                    val label = if (markVerified) "KYC Verified" else "KYC draft saved"
                    Toast.makeText(context, "✅ ${entry.name}: $label!", Toast.LENGTH_LONG).show()
                    onSaved(markVerified)
                },
                onFailure = { err ->
                    errorMessage = err.localizedMessage ?: "Failed to save KYC verification."
                }
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        modifier = Modifier.testTag("customer_kyc_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Customer KYC Capture",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            entry.name.takeIf { it.isNotBlank() },
                            entry.userId.ifBlank { entry.mobile }.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                KycStatusBadgePill(isVerified = entry.isKycVerified)
                IconButton(
                    enabled = !isSaving,
                    onClick = onDismiss,
                    modifier = Modifier.testTag("kyc_sheet_close_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close KYC sheet")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // ID Type Chips + Last 4 Digits
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ID Proof Type",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(idTypes, key = { it }) { docType ->
                        val selected = selectedIdType.equals(docType, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            enabled = !isSaving,
                            onClick = { selectedIdType = docType },
                            label = {
                                Text(
                                    text = docType,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            modifier = Modifier.testTag("kyc_id_type_${docType.lowercase().replace(" ", "_")}")
                        )
                    }
                }

                OutlinedTextField(
                    value = idLast4,
                    enabled = !isSaving,
                    onValueChange = { raw ->
                        idLast4 = raw.filter { it.isDigit() }.take(4)
                        errorMessage = null
                    },
                    label = { Text("Last 4 Digits of $selectedIdType") },
                    placeholder = { Text("e.g. 4829") },
                    leadingIcon = { Icon(Icons.Default.Pin, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("kyc_last4_input")
                )
            }

            // Photo Slot 1: Customer Live Photo
            KycPhotoSlotCard(
                title = "1. Customer Live Photo",
                subtitle = "Selfie / subscriber photo at installation",
                slotTag = "live_photo",
                selection = livePhoto,
                required = true,
                enabled = !isSaving,
                onCameraClick = { launchCameraFor(KycPhotoSlot.LIVE_PHOTO) },
                onGalleryClick = { launchGalleryFor(KycPhotoSlot.LIVE_PHOTO) },
                onClearClick = { livePhoto = KycSlotSelection() }
            )

            // Photo Slot 2: ID Proof Front
            KycPhotoSlotCard(
                title = "2. ID Proof Front ($selectedIdType)",
                subtitle = "Clear front side showing photo & name",
                slotTag = "id_front",
                selection = idFront,
                required = true,
                enabled = !isSaving,
                onCameraClick = { launchCameraFor(KycPhotoSlot.ID_FRONT) },
                onGalleryClick = { launchGalleryFor(KycPhotoSlot.ID_FRONT) },
                onClearClick = { idFront = KycSlotSelection() }
            )

            // Photo Slot 3: ID Proof Back
            KycPhotoSlotCard(
                title = "3. ID Proof Back ($selectedIdType)",
                subtitle = "Address side (recommended for Aadhaar / Voter ID / DL)",
                slotTag = "id_back",
                selection = idBack,
                required = false,
                enabled = !isSaving,
                onCameraClick = { launchCameraFor(KycPhotoSlot.ID_BACK) },
                onGalleryClick = { launchGalleryFor(KycPhotoSlot.ID_BACK) },
                onClearClick = { idBack = KycSlotSelection() }
            )

            if (isSaving && progressMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = progressMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Bottom Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    enabled = !isSaving,
                    onClick = { submitKyc(markVerified = false) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("kyc_save_draft_button")
                ) {
                    Text(
                        text = "Save Draft",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    enabled = !isSaving,
                    onClick = { submitKyc(markVerified = true) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF059669),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("kyc_mark_verified_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Uploading...",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = "Mark KYC Verified",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Mark KYC Verified",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun KycPhotoSlotCard(
    title: String,
    subtitle: String,
    slotTag: String,
    selection: KycSlotSelection,
    required: Boolean,
    enabled: Boolean,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onClearClick: () -> Unit
) {
    val isReady = selection.hasPhoto
    val borderColor = if (isReady) Color(0xFF10B981).copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("kyc_slot_card_$slotTag")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = when {
                        selection.bitmap != null || selection.uri != null -> Color(0xFF065F46)
                        selection.existingUrl.isNotBlank() -> Color(0xFF047857)
                        required -> Color(0xFF451A03)
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = when {
                            selection.bitmap != null || selection.uri != null -> "CAPTURED"
                            selection.existingUrl.isNotBlank() -> "UPLOADED"
                            required -> "REQUIRED"
                            else -> "OPTIONAL"
                        },
                        color = when {
                            selection.hasPhoto -> Color(0xFFD1FAE5)
                            required -> Color(0xFFFBBF24)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (selection.bitmap != null || selection.uri != null || selection.existingUrl.isNotBlank()) {
                    IconButton(
                        enabled = enabled,
                        onClick = onClearClick,
                        modifier = Modifier.testTag("kyc_clear_$slotTag")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Clear photo",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Preview box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                when {
                    selection.bitmap != null -> {
                        Image(
                            bitmap = selection.bitmap.asImageBitmap(),
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    selection.uri != null -> {
                        AsyncImage(
                            model = selection.uri,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    selection.existingUrl.isNotBlank() -> {
                        AsyncImage(
                            model = selection.existingUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddAPhoto,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Use Camera or Gallery below (auto-compressed JPEG)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Camera + Gallery Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    enabled = enabled,
                    onClick = onCameraClick,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("kyc_camera_btn_$slotTag")
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "Camera",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Camera", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                OutlinedButton(
                    enabled = enabled,
                    onClick = onGalleryClick,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("kyc_gallery_btn_$slotTag")
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Gallery",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Gallery", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun KycStatusBadgePill(
    isVerified: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (isVerified) Color(0xFF064E3B) else Color(0xFF451A03)
    val fg = if (isVerified) Color(0xFF34D399) else Color(0xFFFBBF24)
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isVerified) Icons.Default.VerifiedUser else Icons.Default.HourglassTop,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = if (isVerified) "KYC Verified" else "KYC Pending",
                color = fg,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
