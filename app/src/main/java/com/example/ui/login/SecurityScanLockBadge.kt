package com.example.ui.login

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class LockAuthState {
    IDLE,
    VERIFYING,
    FAILED,
    SUCCESS
}

private val RoyalBlueDeep = Color(0xFF0A2885)
private val RoyalBlueCore = Color(0xFF1D4ED8)
private val ScannerCyan = Color(0xFF22D3EE)
private val ErrorCrimson = Color(0xFFDC2626)
private val ErrorCrimsonDeep = Color(0xFF7F1D1D)
private val SuccessEmerald = Color(0xFF16A34A)
private val SuccessEmeraldDeep = Color(0xFF14532D)
private val FaceWarmGold = Color(0xFFFDE047)

@Composable
fun SecurityScanLockBadge(
    authState: LockAuthState,
    secondsLeft: Int,
    failedAttemptKey: Int,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val shakeOffsetDp = remember { Animatable(0f) }
    val stateScale = remember { Animatable(1f) }

    // Shake horizontally whenever login verification fails
    LaunchedEffect(authState, failedAttemptKey) {
        if (authState == LockAuthState.FAILED) {
            val sequence = listOf(-10f, 10f, -8f, 8f, -5f, 5f, -2f, 2f, 0f)
            for (target in sequence) {
                shakeOffsetDp.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 48, easing = FastOutSlowInEasing)
                )
            }
        } else {
            shakeOffsetDp.animateTo(0f, animationSpec = tween(150))
        }
    }

    // Spring pop on success unlock
    LaunchedEffect(authState) {
        if (authState == LockAuthState.SUCCESS) {
            stateScale.snapTo(0.86f)
            stateScale.animateTo(
                targetValue = 1.06f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
            stateScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        } else {
            stateScale.animateTo(1f, animationSpec = tween(180))
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "lock_scanner_motion")
    val slowRadarAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "idle_radar_angle"
    )
    val fastScanAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "verifying_scan_angle"
    )
    val scanLineProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_line_progress"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow_pulse"
    )

    val ringColor by animateColorAsState(
        targetValue = when (authState) {
            LockAuthState.IDLE -> ScannerCyan
            LockAuthState.VERIFYING -> ScannerCyan
            LockAuthState.FAILED -> ErrorCrimson
            LockAuthState.SUCCESS -> SuccessEmerald
        },
        animationSpec = tween(260),
        label = "ring_color"
    )
    val coreTopColor by animateColorAsState(
        targetValue = when (authState) {
            LockAuthState.IDLE -> RoyalBlueCore
            LockAuthState.VERIFYING -> Color(0xFF0E7490)
            LockAuthState.FAILED -> ErrorCrimson
            LockAuthState.SUCCESS -> SuccessEmerald
        },
        animationSpec = tween(260),
        label = "core_top_color"
    )
    val coreBottomColor by animateColorAsState(
        targetValue = when (authState) {
            LockAuthState.IDLE -> RoyalBlueDeep
            LockAuthState.VERIFYING -> RoyalBlueDeep
            LockAuthState.FAILED -> ErrorCrimsonDeep
            LockAuthState.SUCCESS -> SuccessEmeraldDeep
        },
        animationSpec = tween(260),
        label = "core_bottom_color"
    )
    val pillBg by animateColorAsState(
        targetValue = when (authState) {
            LockAuthState.IDLE -> RoyalBlueCore.copy(alpha = 0.18f)
            LockAuthState.VERIFYING -> ScannerCyan.copy(alpha = 0.18f)
            LockAuthState.FAILED -> ErrorCrimson.copy(alpha = 0.22f)
            LockAuthState.SUCCESS -> SuccessEmerald.copy(alpha = 0.22f)
        },
        animationSpec = tween(240),
        label = "pill_bg"
    )
    val pillBorder by animateColorAsState(
        targetValue = when (authState) {
            LockAuthState.IDLE -> ScannerCyan.copy(alpha = 0.45f)
            LockAuthState.VERIFYING -> ScannerCyan.copy(alpha = 0.85f)
            LockAuthState.FAILED -> ErrorCrimson.copy(alpha = 0.78f)
            LockAuthState.SUCCESS -> SuccessEmerald.copy(alpha = 0.78f)
        },
        animationSpec = tween(240),
        label = "pill_border"
    )
    val pillTextColor by animateColorAsState(
        targetValue = when (authState) {
            LockAuthState.IDLE -> Color(0xFFBAE6FD)
            LockAuthState.VERIFYING -> Color(0xFF67E8F9)
            LockAuthState.FAILED -> Color(0xFFFCA5A5)
            LockAuthState.SUCCESS -> Color(0xFF86EFAC)
        },
        animationSpec = tween(240),
        label = "pill_text_color"
    )

    val countdownTarget = when (authState) {
        LockAuthState.VERIFYING -> (secondsLeft.coerceIn(0, 10) / 10f)
        LockAuthState.SUCCESS -> 1f
        else -> 0f
    }
    val animatedCountdown by animateFloatAsState(
        targetValue = countdownTarget,
        animationSpec = tween(durationMillis = 850, easing = LinearEasing),
        label = "countdown_arc"
    )

    val statusText = when (authState) {
        LockAuthState.IDLE -> "🔐 Security Lock Ready"
        LockAuthState.VERIFYING -> "🔍 Verifying Security... ${secondsLeft}s"
        LockAuthState.FAILED -> "☹️ Access Denied • Try Again"
        LockAuthState.SUCCESS -> "😊 Security Verified • Unlocked"
    }

    val shakePx = with(density) { shakeOffsetDp.value.dp.toPx() }

    Column(
        modifier = modifier
            .widthIn(max = 360.dp)
            .semantics { contentDescription = statusText }
            .testTag("security_scan_lock_badge"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Centered 96.dp × 96.dp animated Lock & Face emblem
        Box(
            modifier = Modifier
                .size(96.dp)
                .graphicsLayer { translationX = shakePx }
                .scale(stateScale.value),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val outerRadius = size.minDimension / 2f
                val ringRadius = outerRadius - 4.dp.toPx()
                val innerRadius = outerRadius - 12.dp.toPx()

                // Soft glowing outer halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ringColor.copy(alpha = 0.34f * glowPulse),
                            Color.Transparent
                        ),
                        center = center,
                        radius = outerRadius
                    ),
                    radius = outerRadius,
                    center = center
                )

                // Inner Royal Blue / Crimson / Emerald badge disc
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(coreTopColor, coreBottomColor),
                        startY = center.y - innerRadius,
                        endY = center.y + innerRadius
                    ),
                    radius = innerRadius,
                    center = center
                )

                // Subtle static guide track ring
                drawCircle(
                    color = ringColor.copy(alpha = 0.25f),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 3.dp.toPx())
                )

                when (authState) {
                    LockAuthState.IDLE -> {
                        // Smooth Royal Blue & Cyan radar sweep around lock badge
                        rotate(degrees = slowRadarAngle, pivot = center) {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Transparent,
                                        0.55f to RoyalBlueCore.copy(alpha = 0.35f),
                                        0.85f to ScannerCyan.copy(alpha = 0.9f),
                                        1.0f to Color.White
                                    ),
                                    center = center
                                ),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                                size = Size(ringRadius * 2f, ringRadius * 2f),
                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        // Corner face-scan reticle brackets + subtle moving scan beam
                        drawScanReticleAndBeam(
                            center = center,
                            halfBox = innerRadius * 0.62f,
                            beamProgress = scanLineProgress,
                            accentColor = ScannerCyan.copy(alpha = 0.72f)
                        )
                    }

                    LockAuthState.VERIFYING -> {
                        // Countdown arc draining smoothly from 10s to 1s
                        drawArc(
                            color = ScannerCyan.copy(alpha = 0.5f),
                            startAngle = -90f,
                            sweepAngle = 360f * animatedCountdown,
                            useCenter = false,
                            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                            size = Size(ringRadius * 2f, ringRadius * 2f),
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                        // Fast rotating cyan scanner arc
                        rotate(degrees = fastScanAngle, pivot = center) {
                            drawArc(
                                color = Color.White,
                                startAngle = 0f,
                                sweepAngle = 72f,
                                useCenter = false,
                                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                                size = Size(ringRadius * 2f, ringRadius * 2f),
                                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        // Brighter face-recognition scan frame & laser beam
                        drawScanReticleAndBeam(
                            center = center,
                            halfBox = innerRadius * 0.66f,
                            beamProgress = scanLineProgress,
                            accentColor = ScannerCyan
                        )
                    }

                    LockAuthState.FAILED -> {
                        // Crisp Crimson Red outer ring + Sad Face expression
                        drawCircle(
                            color = ErrorCrimson,
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = 3.5.dp.toPx())
                        )
                        drawSadFaceExpression(center = center, radius = innerRadius * 0.72f)
                    }

                    LockAuthState.SUCCESS -> {
                        // Crisp Emerald Green outer ring + Happy Smile Face expression
                        drawCircle(
                            color = SuccessEmerald,
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = 3.5.dp.toPx())
                        )
                        drawHappySmileFaceExpression(center = center, radius = innerRadius * 0.72f)
                    }
                }
            }

            // Central lock / countdown overlay in IDLE and VERIFYING states
            AnimatedContent(
                targetState = authState,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.8f, animationSpec = tween(220)))
                        .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.8f, animationSpec = tween(160)))
                },
                label = "center_emblem_state"
            ) { state ->
                when (state) {
                    LockAuthState.IDLE -> {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Locked",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    LockAuthState.VERIFYING -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Verifying lock",
                                tint = ScannerCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "${secondsLeft}s",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    LockAuthState.FAILED, LockAuthState.SUCCESS -> {
                        // Face expression fills the disc cleanly
                        Spacer(modifier = Modifier.size(1.dp))
                    }
                }
            }

            // Small corner Lock / Unlock badge when displaying Sad or Smile face
            androidx.compose.animation.AnimatedVisibility(
                visible = authState == LockAuthState.FAILED || authState == LockAuthState.SUCCESS,
                enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                exit = scaleOut() + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (authState == LockAuthState.SUCCESS) SuccessEmerald else ErrorCrimson,
                    border = BorderStroke(1.5.dp, Color.White),
                    shadowElevation = 4.dp,
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (authState == LockAuthState.SUCCESS) {
                                Icons.Default.LockOpen
                            } else {
                                Icons.Default.Lock
                            },
                            contentDescription = if (authState == LockAuthState.SUCCESS) {
                                "Unlocked"
                            } else {
                                "Still locked"
                            },
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Responsive Status Pill ("Verifying Security... 10s", Ready, Sad, Smile)
        Surface(
            color = pillBg,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, pillBorder),
            modifier = Modifier
                .widthIn(max = 320.dp)
                .testTag("security_status_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = pillTextColor,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun DrawScope.drawScanReticleAndBeam(
    center: Offset,
    halfBox: Float,
    beamProgress: Float,
    accentColor: Color
) {
    val strokeW = 2.2.dp.toPx()
    val arm = halfBox * 0.44f
    val left = center.x - halfBox
    val right = center.x + halfBox
    val top = center.y - halfBox
    val bottom = center.y + halfBox

    // 4 crisp corner brackets
    // Top-left
    drawLine(accentColor, Offset(left, top + arm), Offset(left, top), strokeW, StrokeCap.Round)
    drawLine(accentColor, Offset(left, top), Offset(left + arm, top), strokeW, StrokeCap.Round)
    // Top-right
    drawLine(accentColor, Offset(right - arm, top), Offset(right, top), strokeW, StrokeCap.Round)
    drawLine(accentColor, Offset(right, top), Offset(right, top + arm), strokeW, StrokeCap.Round)
    // Bottom-left
    drawLine(accentColor, Offset(left, bottom - arm), Offset(left, bottom), strokeW, StrokeCap.Round)
    drawLine(accentColor, Offset(left, bottom), Offset(left + arm, bottom), strokeW, StrokeCap.Round)
    // Bottom-right
    drawLine(accentColor, Offset(right - arm, bottom), Offset(right, bottom), strokeW, StrokeCap.Round)
    drawLine(accentColor, Offset(right, bottom), Offset(right, bottom - arm), strokeW, StrokeCap.Round)

    // Sweeping horizontal laser scan bar
    val beamY = top + (bottom - top) * beamProgress
    drawRoundRect(
        color = accentColor.copy(alpha = 0.85f),
        topLeft = Offset(left + 2.dp.toPx(), beamY - 1.2.dp.toPx()),
        size = Size((right - left) - 4.dp.toPx(), 2.4.dp.toPx()),
        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
    )
}

private fun DrawScope.drawSadFaceExpression(center: Offset, radius: Float) {
    val faceColor = Color.White
    val eyeOffsetX = radius * 0.36f
    val eyeY = center.y - radius * 0.12f
    val strokeW = 3.2.dp.toPx()

    // Subtle worried eyebrows tilted outward downward (inspired by attached Sad Face animation)
    drawLine(
        color = FaceWarmGold,
        start = Offset(center.x - eyeOffsetX - radius * 0.14f, eyeY - radius * 0.18f),
        end = Offset(center.x - eyeOffsetX + radius * 0.16f, eyeY - radius * 0.32f),
        strokeWidth = 2.6.dp.toPx(),
        cap = StrokeCap.Round
    )
    drawLine(
        color = FaceWarmGold,
        start = Offset(center.x + eyeOffsetX - radius * 0.16f, eyeY - radius * 0.32f),
        end = Offset(center.x + eyeOffsetX + radius * 0.14f, eyeY - radius * 0.18f),
        strokeWidth = 2.6.dp.toPx(),
        cap = StrokeCap.Round
    )

    // Sad eyes
    drawCircle(faceColor, radius = radius * 0.12f, center = Offset(center.x - eyeOffsetX, eyeY))
    drawCircle(faceColor, radius = radius * 0.12f, center = Offset(center.x + eyeOffsetX, eyeY))

    // Downturned frown mouth
    val frownPath = Path().apply {
        moveTo(center.x - radius * 0.38f, center.y + radius * 0.42f)
        quadraticTo(
            center.x,
            center.y + radius * 0.08f,
            center.x + radius * 0.38f,
            center.y + radius * 0.42f
        )
    }
    drawPath(
        path = frownPath,
        color = faceColor,
        style = Stroke(width = strokeW, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawHappySmileFaceExpression(center: Offset, radius: Float) {
    val faceColor = Color.White
    val eyeOffsetX = radius * 0.36f
    val eyeY = center.y - radius * 0.10f
    val strokeW = 3.4.dp.toPx()

    // Raised happy eyebrows (inspired by attached smiley animation)
    val leftBrow = Path().apply {
        moveTo(center.x - eyeOffsetX - radius * 0.14f, eyeY - radius * 0.24f)
        quadraticTo(
            center.x - eyeOffsetX,
            eyeY - radius * 0.38f,
            center.x - eyeOffsetX + radius * 0.14f,
            eyeY - radius * 0.24f
        )
    }
    val rightBrow = Path().apply {
        moveTo(center.x + eyeOffsetX - radius * 0.14f, eyeY - radius * 0.24f)
        quadraticTo(
            center.x + eyeOffsetX,
            eyeY - radius * 0.38f,
            center.x + eyeOffsetX + radius * 0.14f,
            eyeY - radius * 0.24f
        )
    }
    drawPath(leftBrow, FaceWarmGold, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
    drawPath(rightBrow, FaceWarmGold, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))

    // Bright happy eyes with tiny shine highlight
    drawCircle(faceColor, radius = radius * 0.13f, center = Offset(center.x - eyeOffsetX, eyeY))
    drawCircle(faceColor, radius = radius * 0.13f, center = Offset(center.x + eyeOffsetX, eyeY))
    drawCircle(
        color = SuccessEmeraldDeep,
        radius = radius * 0.045f,
        center = Offset(center.x - eyeOffsetX - radius * 0.03f, eyeY - radius * 0.04f)
    )
    drawCircle(
        color = SuccessEmeraldDeep,
        radius = radius * 0.045f,
        center = Offset(center.x + eyeOffsetX - radius * 0.03f, eyeY - radius * 0.04f)
    )

    // Wide cheerful smile curve
    val smilePath = Path().apply {
        moveTo(center.x - radius * 0.42f, center.y + radius * 0.18f)
        quadraticTo(
            center.x,
            center.y + radius * 0.62f,
            center.x + radius * 0.42f,
            center.y + radius * 0.18f
        )
    }
    drawPath(
        path = smilePath,
        color = faceColor,
        style = Stroke(width = strokeW, cap = StrokeCap.Round)
    )
}
