package com.oneclick.adminsync.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Normalizes a scanned ONU barcode/QR string to extract the cleanest Serial Number or MAC address.
 */
fun parseScannedOnuCode(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""

    // Common label formats: "SN:ZTEG1234ABCD", "S/N=HWTC98765432", "MAC:AA:BB:CC:DD:EE:FF"
    val snMatch = Regex("""(?i)\b(?:SN|S/N|SERIAL|GPON\s*SN)\s*[:=]\s*([A-Z0-9_-]{6,24})""").find(trimmed)
    if (snMatch != null) return snMatch.groupValues[1].uppercase(Locale.ROOT)

    val macMatch = Regex("""(?i)\b([0-9A-F]{2}(?:[:-][0-9A-F]{2}){5})\b""").find(trimmed)
    if (macMatch != null) return macMatch.groupValues[1].replace('-', ':').uppercase(Locale.ROOT)

    // Plain 12-hex MAC
    val compactMac = Regex("""^[0-9A-Fa-f]{12}$""").find(trimmed)
    if (compactMac != null) {
        return trimmed.uppercase(Locale.ROOT).chunked(2).joinToString(":")
    }

    // Take first clean alphanumeric token when QR contains multiple lines
    val firstToken = trimmed.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.length >= 6 }
        ?: trimmed
    return firstToken.take(32).uppercase(Locale.ROOT)
}

/**
 * Full-screen CameraX + Google ML Kit Barcode Scanner dialog for 1-tap scanning of
 * ONU Serial Numbers (GPON/EPON SN) and Router MAC addresses.
 */
@Composable
fun OnuBarcodeScannerDialog(
    title: String = "Scan ONU Serial / MAC",
    onResult: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var lastRawPreview by remember { mutableStateOf<String?>(null) }

    val handled = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_CODE_93,
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_DATA_MATRIX,
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_ITF
            )
            .build()
        BarcodeScanning.getClient(options)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionDenied = !granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { barcodeScanner.close() }
            runCatching { analysisExecutor.shutdown() }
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
                .testTag("onu_barcode_scanner_dialog"),
            color = Color(0xFF020617)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (hasCameraPermission) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            val previewView = PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                            cameraProviderFuture.addListener({
                                runCatching {
                                    val cameraProvider = cameraProviderFuture.get()
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val analysis = ImageAnalysis.Builder()
                                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                        .build()
                                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                        processBarcodeFrame(
                                            imageProxy = imageProxy,
                                            scanner = barcodeScanner,
                                            onDetected = { raw ->
                                                val parsed = parseScannedOnuCode(raw)
                                                if (parsed.isNotBlank() && handled.compareAndSet(false, true)) {
                                                    lastRawPreview = parsed
                                                    ContextCompat.getMainExecutor(ctx).execute {
                                                        onResult(parsed)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    cameraProvider.unbindAll()
                                    val bound = cameraProvider.bindToLifecycle(
                                        lifecycleOwner,
                                        CameraSelector.DEFAULT_BACK_CAMERA,
                                        preview,
                                        analysis
                                    )
                                    cameraRef = bound
                                }.onFailure { err ->
                                    Log.e("OnuBarcodeScanner", "CameraX bind failed", err)
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        }
                    )

                    // Center reticle frame
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .widthIn(max = 320.dp)
                            .fillMaxWidth(0.78f)
                            .height(170.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(
                                BorderStroke(2.5.dp, Color(0xFF38BDF8)),
                                RoundedCornerShape(18.dp)
                            )
                            .background(Color.White.copy(alpha = 0.04f))
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth(0.88f)
                                .height(2.dp)
                                .background(Color(0xFF38BDF8).copy(alpha = 0.85f))
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = if (permissionDenied) {
                                "Camera Permission Required"
                            } else {
                                "Requesting Camera Access..."
                            },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Grant camera access to scan ONU Serial Numbers, GPON labels, and router MAC barcodes instantly.",
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("scanner_grant_camera_button")
                        ) {
                            Text("Allow Camera")
                        }
                    }
                }

                // Top Bar overlay
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xAA0F172A))
                            .testTag("scanner_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close scanner", tint = Color.White)
                    }
                    Surface(
                        color = Color(0xCC0F172A),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    IconButton(
                        enabled = hasCameraPermission && cameraRef?.cameraInfo?.hasFlashUnit() == true,
                        onClick = {
                            val next = !torchEnabled
                            torchEnabled = next
                            cameraRef?.cameraControl?.enableTorch(next)
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xAA0F172A))
                            .testTag("scanner_torch_button")
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Default.FlashOff else Icons.Default.FlashOn,
                            contentDescription = if (torchEnabled) "Turn off flash" else "Turn on flash",
                            tint = if (torchEnabled) Color(0xFFFDE047) else Color.White
                        )
                    }
                }

                // Bottom hint pill
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Point camera at the ONU / Router label barcode or QR code",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (lastRawPreview != null) "Detected: $lastRawPreview" else "Supports Code128, Code39, QR, DataMatrix • On-device ML Kit",
                            color = if (lastRawPreview != null) Color(0xFF34D399) else Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontFamily = if (lastRawPreview != null) FontFamily.Monospace else FontFamily.Default,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
private fun processBarcodeFrame(
    imageProxy: androidx.camera.core.ImageProxy,
    scanner: com.google.mlkit.vision.barcode.BarcodeScanner,
    onDetected: (String) -> Unit
) {
    val mediaImage = imageProxy.image
    if (mediaImage == null) {
        imageProxy.close()
        return
    }
    val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
    scanner.process(inputImage)
        .addOnSuccessListener { barcodes ->
            val match = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
            if (!match.isNullOrBlank()) {
                onDetected(match)
            }
        }
        .addOnCompleteListener {
            imageProxy.close()
        }
}
