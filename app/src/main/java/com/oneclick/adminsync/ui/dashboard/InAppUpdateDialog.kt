package com.oneclick.adminsync.ui.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.update.AppUpdateInfo
import com.oneclick.adminsync.update.InAppUpdater
import java.io.File

private val RoyalBlue = Color(0xFF2563EB)
private val ElectricCyan = Color(0xFF06B6D4)
private val BrightCyan = Color(0xFF22D3EE)
private val EmeraldGlow = Color(0xFF10B981)
private val EmeraldLight = Color(0xFF34D399)
private val EmeraldDark = Color(0xFF064E3B)

@Composable
fun InAppUpdateDialog(
    updateInfo: AppUpdateInfo,
    isDownloading: Boolean,
    downloadProgress: Int,
    downloadStatusText: String,
    downloadSpeedText: String = "",
    downloadedApkFile: File?,
    needsInstallPermissionHint: Boolean,
    errorText: String?,
    onDownloadClick: () -> Unit,
    onInstallClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val isReadyToInstall = downloadedApkFile != null && !isDownloading
    val safeProgress = downloadProgress.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = if (isReadyToInstall) 1f else if (downloadProgress in 0..100) safeProgress / 100f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "apk_download_progress"
    )

    var cardVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cardVisible = true }

    val infiniteTransition = rememberInfiniteTransition(label = "update_dialog_motion")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )
    val rocketFloatDp by infiniteTransition.animateFloat(
        initialValue = -4f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rocket_float_dp"
    )
    val spinnerAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spinner_angle"
    )

    Dialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(enabled = !isDownloading) { onDismiss() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = cardVisible,
                enter = fadeIn(animationSpec = tween(260)) + scaleIn(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    ),
                    initialScale = 0.78f
                ),
                exit = fadeOut(animationSpec = tween(180)) + scaleOut(targetScale = 0.85f)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 440.dp)
                        .testTag("spring_update_dialog_card"),
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 12.dp,
                    shadowElevation = 20.dp,
                    border = BorderStroke(
                        width = 1.2.dp,
                        brush = Brush.linearGradient(
                            if (isReadyToInstall) {
                                listOf(EmeraldGlow.copy(alpha = 0.65f), EmeraldLight.copy(alpha = 0.45f))
                            } else {
                                listOf(RoyalBlue.copy(alpha = 0.55f), ElectricCyan.copy(alpha = 0.45f))
                            }
                        )
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Top Glowing Status Pill with Pulsing Dot
                        Surface(
                            color = if (isReadyToInstall) {
                                EmeraldDark.copy(alpha = 0.9f)
                            } else {
                                RoyalBlue.copy(alpha = 0.14f)
                            },
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isReadyToInstall) {
                                    EmeraldLight.copy(alpha = 0.6f)
                                } else {
                                    BrightCyan.copy(alpha = 0.55f)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isReadyToInstall) EmeraldLight
                                            else BrightCyan.copy(alpha = pulseAlpha)
                                        )
                                )
                                Text(
                                    text = if (isReadyToInstall) {
                                        "Ready to Install • ${updateInfo.versionLabel}"
                                    } else {
                                        "Update Available • ${updateInfo.versionLabel}"
                                    },
                                    color = if (isReadyToInstall) EmeraldLight else RoyalBlue,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        // Floating Rocket / Check Icon Badge
                        Surface(
                            color = if (isReadyToInstall) {
                                EmeraldGlow.copy(alpha = 0.15f)
                            } else {
                                RoyalBlue.copy(alpha = 0.12f)
                            },
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (isReadyToInstall) EmeraldGlow.copy(alpha = 0.35f)
                                else ElectricCyan.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .size(68.dp)
                                .offset(y = if (isDownloading) 0.dp else rocketFloatDp.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isReadyToInstall) Icons.Default.CheckCircle else Icons.Default.RocketLaunch,
                                    contentDescription = null,
                                    tint = if (isReadyToInstall) EmeraldGlow else RoyalBlue,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }

                        // Headline + Clean Installed/Latest Pill
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isReadyToInstall) {
                                    "✅ Ready to Install"
                                } else {
                                    "🚀 New Update Available"
                                },
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            ) {
                                Text(
                                    text = "Installed: ${InAppUpdater.installedVersionLabel} • Latest: ${updateInfo.versionLabel}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }

                        // Operator-Friendly "What's New" Bullet Card
                        if (!isDownloading && !isReadyToInstall) {
                            val highlights = remember(updateInfo.whatsNew) {
                                updateInfo.whatsNew
                                    .map { it.trim().removePrefix("•").removePrefix("-").trim() }
                                    .filter { it.isNotBlank() }
                                    .ifEmpty { InAppUpdater.DEFAULT_WHATS_NEW }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "✨ What's New in This Update:",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = RoyalBlue
                                    )
                                    Spacer(modifier = Modifier.height(1.dp))
                                    highlights.forEach { bullet ->
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "•",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = ElectricCyan
                                            )
                                            Text(
                                                text = bullet,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                lineHeight = 17.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Animated Bottom Section: Idle Buttons <-> Stylish Gradient Progress Card <-> Ready to Install
                        AnimatedContent(
                            targetState = when {
                                isDownloading -> 1
                                isReadyToInstall -> 2
                                else -> 0
                            },
                            transitionSpec = {
                                (fadeIn(tween(240)) + scaleIn(initialScale = 0.94f, animationSpec = tween(240))) togetherWith
                                    fadeOut(tween(160))
                            },
                            label = "update_bottom_state",
                            modifier = Modifier.fillMaxWidth()
                        ) { mode ->
                            when (mode) {
                                // Downloading: Stylish Gradient Progress Card with Rotating Ring + Glowing % Pill + Live MB Counter
                                1 -> {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("update_progress_card"),
                                        shape = RoundedCornerShape(18.dp),
                                        color = RoyalBlue.copy(alpha = 0.08f),
                                        border = BorderStroke(
                                            1.dp,
                                            Brush.horizontalGradient(
                                                listOf(
                                                    RoyalBlue.copy(alpha = 0.45f),
                                                    ElectricCyan.copy(alpha = 0.55f)
                                                )
                                            )
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                // Rotating Download Ring
                                                Box(
                                                    modifier = Modifier.size(38.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Canvas(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .graphicsLayer { rotationZ = spinnerAngle }
                                                    ) {
                                                        val strokeWidth = 3.5.dp.toPx()
                                                        drawCircle(
                                                            color = RoyalBlue.copy(alpha = 0.18f),
                                                            style = Stroke(width = strokeWidth)
                                                        )
                                                        drawArc(
                                                            brush = Brush.sweepGradient(
                                                                listOf(
                                                                    RoyalBlue,
                                                                    ElectricCyan,
                                                                    BrightCyan,
                                                                    RoyalBlue.copy(alpha = 0.1f)
                                                                )
                                                            ),
                                                            startAngle = 0f,
                                                            sweepAngle = 250f,
                                                            useCenter = false,
                                                            style = Stroke(
                                                                width = strokeWidth,
                                                                cap = StrokeCap.Round
                                                            )
                                                        )
                                                    }
                                                    Icon(
                                                        imageVector = Icons.Default.Download,
                                                        contentDescription = null,
                                                        tint = RoyalBlue,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }

                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        // Glowing Percentage Pill
                                                        Surface(
                                                            shape = RoundedCornerShape(999.dp),
                                                            color = RoyalBlue.copy(alpha = 0.14f),
                                                            border = BorderStroke(
                                                                1.dp,
                                                                BrightCyan.copy(alpha = 0.55f * pulseAlpha + 0.25f)
                                                            )
                                                        ) {
                                                            Text(
                                                                text = if (downloadProgress in 0..100) {
                                                                    "Downloading... $safeProgress%"
                                                                } else {
                                                                    "Downloading..."
                                                                },
                                                                fontSize = 11.5.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                color = RoyalBlue,
                                                                modifier = Modifier
                                                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                                                                    .testTag("update_progress_text")
                                                            )
                                                        }

                                                        // Live MB/s Speed Badge
                                                        if (downloadSpeedText.isNotBlank()) {
                                                            Surface(
                                                                shape = RoundedCornerShape(999.dp),
                                                                color = EmeraldGlow.copy(alpha = 0.15f),
                                                                border = BorderStroke(
                                                                    1.dp,
                                                                    EmeraldGlow.copy(alpha = 0.55f)
                                                                ),
                                                                modifier = Modifier.testTag("update_speed_badge")
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.Bolt,
                                                                        contentDescription = null,
                                                                        tint = EmeraldGlow,
                                                                        modifier = Modifier.size(12.dp)
                                                                    )
                                                                    Text(
                                                                        text = downloadSpeedText,
                                                                        fontSize = 11.sp,
                                                                        fontWeight = FontWeight.ExtraBold,
                                                                        color = EmeraldGlow
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = downloadStatusText.ifBlank { "Starting 4-thread turbo..." },
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.testTag("update_mb_counter")
                                                    )
                                                }
                                            }

                                            // Smooth Animated Royal Blue -> Electric Cyan Gradient Progress Bar
                                            if (downloadProgress in 0..100) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(12.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                                        .testTag("update_progress_bar")
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxHeight()
                                                            .fillMaxWidth(animatedProgress.coerceIn(0.03f, 1f))
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(
                                                                Brush.horizontalGradient(
                                                                    listOf(RoyalBlue, ElectricCyan, BrightCyan)
                                                                )
                                                            )
                                                    )
                                                }
                                            } else {
                                                LinearProgressIndicator(
                                                    color = RoyalBlue,
                                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(12.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .testTag("update_progress_bar")
                                                )
                                            }
                                        }
                                    }
                                }

                                // 100% Complete: Glowing Emerald Ready Card + Install Now Button
                                2 -> {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            color = EmeraldGlow.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, EmeraldGlow.copy(alpha = 0.5f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = EmeraldGlow,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Text(
                                                    text = "Download complete (100%). Ready to install ${updateInfo.versionLabel}.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }

                                        if (needsInstallPermissionHint) {
                                            Surface(
                                                color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(12.dp),
                                                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Security,
                                                        contentDescription = null,
                                                        tint = Color(0xFFF59E0B),
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Text(
                                                        text = "Allow 'Install unknown apps' in Settings, then return and tap Install Now.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontSize = 11.5.sp
                                                    )
                                                }
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedButton(
                                                onClick = onDismiss,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .weight(0.9f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("update_later_button")
                                            ) {
                                                Text("Close", fontWeight = FontWeight.SemiBold)
                                            }
                                            Button(
                                                onClick = onInstallClick,
                                                shape = RoundedCornerShape(14.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Color.Transparent,
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier
                                                    .weight(1.5f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("install_update_now_button")
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(
                                                            Brush.horizontalGradient(
                                                                listOf(EmeraldGlow, EmeraldLight)
                                                            )
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Bolt,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = "⚡ Install Now",
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = Color.White
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Idle: Error (if any) + "Later" & "⬇️ Download Now" Buttons
                                else -> {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (errorText != null) {
                                            Text(
                                                text = errorText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedButton(
                                                onClick = onDismiss,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .weight(0.95f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("update_later_button")
                                            ) {
                                                Text("Later", fontWeight = FontWeight.SemiBold)
                                            }
                                            Button(
                                                onClick = onDownloadClick,
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = Color.Transparent,
                                                    contentColor = Color.White
                                                ),
                                                contentPadding = PaddingValues(0.dp),
                                                modifier = Modifier
                                                    .weight(1.45f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("download_update_button")
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(
                                                            Brush.horizontalGradient(
                                                                listOf(RoyalBlue, ElectricCyan)
                                                            )
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Download,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = if (errorText != null) "Retry Download & Install" else "Download & Install",
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = Color.White
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
