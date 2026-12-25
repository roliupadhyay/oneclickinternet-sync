package com.oneclick.adminsync.ui.dashboard

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

internal val CorporateNavyTitle = Color(0xFF0F2B6B)
internal val CorporateRoyalBlue = Color(0xFF1E3A8A)
internal val CorporateInkBlue = Color(0xFF0C3B96)
internal val CorporateBlueMid = Color(0xFF2563EB)
internal val CorporateIndigo = Color(0xFF3730A3)
internal val CorporateIndigoLabel = Color(0xFF312E81)
internal val CorporatePurpleDeep = Color(0xFF3B0764)
internal val CorporatePurpleTitle = Color(0xFF2E1065)
internal val CorporatePurple = Color(0xFF5B21B6)
internal val CorporatePurpleBright = Color(0xFF7C3AED)
internal val CorporateTintHeader = Color(0xFFEBF0FA)
internal val CorporateTintUtr = Color(0xFFF1F5FB)
internal val CorporateStampFill = Color(0xFFE8F0FE)
internal val CorporatePaidSolid = Color(0xFF048A5B)
internal val CorporatePaidText = Color(0xFF047857)
internal val CorporateTextSubtle = Color(0xFF64748B)

private fun DrawScope.drawWifiSymbol(
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    strokeWidth: Float
) {
    val dotY = cy + radius * 0.48f
    for (factor in listOf(0.42f, 0.72f, 1.0f)) {
        val r = radius * factor
        drawArc(
            color = color,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - r, dotY - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
    drawCircle(
        color = color,
        radius = strokeWidth * 1.15f,
        center = Offset(cx, dotY)
    )
}

@Composable
fun InvoiceHeaderWaveBanner(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val clip = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = w,
                    bottom = h,
                    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                )
            )
        }
        clipPath(clip) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(CorporatePurpleDeep, CorporatePurple, CorporateBlueMid),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            val waveBack = Path().apply {
                moveTo(0f, h * 0.62f)
                cubicTo(w * 0.30f, h * 0.28f, w * 0.68f, h * 0.90f, w, h * 0.44f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = waveBack, color = Color.White.copy(alpha = 0.08f))

            val waveFront = Path().apply {
                moveTo(0f, h * 0.80f)
                cubicTo(w * 0.36f, h * 0.50f, w * 0.72f, h * 1.05f, w, h * 0.68f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = waveFront, color = Color.White.copy(alpha = 0.11f))

            val glowArc = Path().apply {
                moveTo(0f, h * 0.56f)
                cubicTo(w * 0.32f, h * 0.22f, w * 0.66f, h * 0.82f, w, h * 0.36f)
            }
            drawPath(
                path = glowArc,
                color = Color(0xFFBFDBFE).copy(alpha = 0.38f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
            )

            val scale = (h / 62.dp.toPx()).coerceIn(0.65f, 1.35f)
            val icons = listOf(
                Triple(w * 0.16f, h * 0.44f, 8.8.dp.toPx() * scale),
                Triple(w * 0.41f, h * 0.24f, 7.6.dp.toPx() * scale),
                Triple(w * 0.59f, h * 0.64f, 8.6.dp.toPx() * scale),
                Triple(w * 0.81f, h * 0.30f, 8.0.dp.toPx() * scale),
                Triple(w * 0.88f, h * 0.72f, 6.2.dp.toPx() * scale)
            )
            val glowColor = Color(0xFFE0E7FF).copy(alpha = 0.19f)
            icons.forEach { (cx, cy, r) ->
                drawCircle(color = glowColor, radius = r * 1.1f, center = Offset(cx, cy + r * 0.08f))
                drawWifiSymbol(
                    cx = cx,
                    cy = cy,
                    radius = r,
                    color = Color.White.copy(alpha = 0.94f),
                    strokeWidth = (r * 0.16f).coerceAtLeast(1.1.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun InvoiceMiddleWifiCard(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(CorporateRoyalBlue, Color(0xFF4338CA), CorporatePurpleBright)
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val iconCx = w * 0.24f
            val iconCy = h * 0.50f
            listOf(30.dp.toPx() to 0.18f, 46.dp.toPx() to 0.11f, 62.dp.toPx() to 0.06f).forEach { (r, a) ->
                drawCircle(
                    color = Color.White.copy(alpha = a),
                    radius = r,
                    center = Offset(iconCx, iconCy),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
            drawCircle(color = Color.White.copy(alpha = 0.24f), radius = 20.dp.toPx(), center = Offset(iconCx, iconCy))
            drawWifiSymbol(
                cx = iconCx,
                cy = iconCy,
                radius = 14.5.dp.toPx(),
                color = Color.White,
                strokeWidth = 2.5.dp.toPx()
            )
            drawCircle(color = Color.White.copy(alpha = 0.6f), radius = 1.5.dp.toPx(), center = Offset(w * 0.07f, h * 0.20f))
            drawCircle(color = Color.White.copy(alpha = 0.6f), radius = 1.5.dp.toPx(), center = Offset(w * 0.39f, h * 0.80f))
            drawCircle(color = Color.White.copy(alpha = 0.6f), radius = 1.6.dp.toPx(), center = Offset(w * 0.91f, h * 0.18f))
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.fillMaxWidth(0.45f))
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "ONECLICK FIBER",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Text(
                    text = "Ultra-Fast FTTH & IPTV",
                    color = Color(0xFFE0E7FF),
                    fontSize = 8.5.sp,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.19f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "100% Secure Online Pay",
                        color = Color.White,
                        fontSize = 7.6.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun InvoiceCorporateRoundStamp(
    statusLabel: String,
    isPaid: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val radius = minOf(size.width, size.height) / 2f - 1.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val statusColor = if (isPaid) CorporateRoyalBlue else CorporatePurpleTitle

        drawCircle(color = CorporateStampFill, radius = radius, center = Offset(cx, cy))
        drawCircle(
            color = CorporateRoyalBlue,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
            color = CorporateRoyalBlue,
            radius = radius - 3.dp.toPx(),
            center = Offset(cx, cy),
            style = Stroke(width = 0.9.dp.toPx())
        )

        val innerR = radius - 12.5.dp.toPx()
        drawCircle(color = Color(0xFFF5F8FF), radius = innerR, center = Offset(cx, cy))
        drawCircle(
            color = CorporateRoyalBlue,
            radius = innerR,
            center = Offset(cx, cy),
            style = Stroke(width = 0.9.dp.toPx())
        )

        val native = drawContext.canvas.nativeCanvas
        val arcPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = CorporateRoyalBlue.toArgb()
            textSize = (radius * 0.125f).coerceAtLeast(4.3.dp.toPx())
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
        drawCurvedCanvasText(
            canvas = native,
            text = "ONECLICK INTERNET BROADBAND SERVICES",
            cx = cx,
            cy = cy,
            radius = radius - 7.6.dp.toPx(),
            startAngleDeg = -162f,
            sweepAngleDeg = 144f,
            paint = arcPaint,
            top = true
        )
        drawCurvedCanvasText(
            canvas = native,
            text = "• KALYAN EAST - 421306 •",
            cx = cx,
            cy = cy,
            radius = radius - 7.4.dp.toPx(),
            startAngleDeg = 146f,
            sweepAngleDeg = -112f,
            paint = arcPaint,
            top = false
        )

        // Exact horizontal divider bars inside inner circle around PAID & VERIFIED
        val barHalfW = innerR * 0.84f
        val barOffset = radius * 0.185f
        drawLine(
            color = CorporateRoyalBlue,
            start = Offset(cx - barHalfW, cy - barOffset),
            end = Offset(cx + barHalfW, cy - barOffset),
            strokeWidth = 0.9.dp.toPx()
        )
        drawLine(
            color = CorporateRoyalBlue,
            start = Offset(cx - barHalfW, cy + barOffset),
            end = Offset(cx + barHalfW, cy + barOffset),
            strokeWidth = 0.9.dp.toPx()
        )

        val centerPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = statusColor.toArgb()
            textSize = (radius * 0.155f).coerceAtLeast(5.dp.toPx())
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
        while (centerPaint.textSize > 4.dp.toPx() && centerPaint.measureText(statusLabel) > barHalfW * 1.92f) {
            centerPaint.textSize -= 0.25f
        }
        native.drawText(statusLabel, cx, cy + centerPaint.textSize * 0.35f, centerPaint)
    }
}

private fun drawCurvedCanvasText(
    canvas: android.graphics.Canvas,
    text: String,
    cx: Float,
    cy: Float,
    radius: Float,
    startAngleDeg: Float,
    sweepAngleDeg: Float,
    paint: AndroidPaint,
    top: Boolean
) {
    if (text.isEmpty()) return
    val step = if (text.length == 1) 0f else sweepAngleDeg / (text.length - 1).toFloat()
    for (i in text.indices) {
        val angleDeg = startAngleDeg + step * i
        val rad = Math.toRadians(angleDeg.toDouble())
        val x = cx + (radius * cos(rad)).toFloat()
        val y = cy + (radius * sin(rad)).toFloat()
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(if (top) angleDeg + 90f else angleDeg - 90f)
        canvas.drawText(text[i].toString(), 0f, paint.textSize * 0.32f, paint)
        canvas.restore()
    }
}

@Composable
fun InvoiceGlobeIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(size.width, size.height) / 2f - 1.dp.toPx()
        val stroke = Stroke(width = 1.2.dp.toPx())
        drawCircle(color = CorporateIndigo, radius = r, center = Offset(cx, cy), style = stroke)
        drawOval(
            color = CorporateIndigo,
            topLeft = Offset(cx - r * 0.48f, cy - r),
            size = Size(r * 0.96f, r * 2f),
            style = stroke
        )
        drawLine(color = CorporateIndigo, start = Offset(cx - r, cy), end = Offset(cx + r, cy), strokeWidth = 1.1.dp.toPx())
        drawLine(color = CorporateIndigo, start = Offset(cx, cy - r), end = Offset(cx, cy + r), strokeWidth = 1.1.dp.toPx())
    }
}

/**
 * Exact bold royal-blue cursive "Roshan" signature matching the OneClick Fiber invoice screenshot.
 */
@Composable
fun InvoiceRoshanSignature(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val heavy = Stroke(
            width = (h * 0.068f).coerceIn(1.6.dp.toPx(), 2.8.dp.toPx()),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val medium = Stroke(
            width = (h * 0.052f).coerceIn(1.2.dp.toPx(), 2.2.dp.toPx()),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        val rTop = Path().apply {
            moveTo(w * 0.06f, h * 0.38f)
            cubicTo(w * 0.16f, h * 0.30f, w * 0.28f, h * 0.22f, w * 0.36f, h * 0.24f)
        }
        drawPath(path = rTop, color = CorporateInkBlue, style = heavy)

        val rStem = Path().apply {
            moveTo(w * 0.18f, h * 0.32f)
            cubicTo(w * 0.14f, h * 0.46f, w * 0.11f, h * 0.60f, w * 0.09f, h * 0.72f)
        }
        drawPath(path = rStem, color = CorporateInkBlue, style = heavy)

        val body = Path().apply {
            moveTo(w * 0.16f, h * 0.31f)
            cubicTo(w * 0.28f, h * 0.21f, w * 0.39f, h * 0.23f, w * 0.34f, h * 0.37f)
            cubicTo(w * 0.30f, h * 0.47f, w * 0.20f, h * 0.50f, w * 0.18f, h * 0.53f)
            cubicTo(w * 0.26f, h * 0.56f, w * 0.29f, h * 0.65f, w * 0.34f, h * 0.62f)
            // "o"
            cubicTo(w * 0.39f, h * 0.59f, w * 0.41f, h * 0.50f, w * 0.36f, h * 0.51f)
            cubicTo(w * 0.31f, h * 0.52f, w * 0.32f, h * 0.62f, w * 0.38f, h * 0.61f)
            // "s"
            cubicTo(w * 0.43f, h * 0.60f, w * 0.44f, h * 0.49f, w * 0.47f, h * 0.51f)
            cubicTo(w * 0.50f, h * 0.54f, w * 0.45f, h * 0.62f, w * 0.49f, h * 0.59f)
            // "h"
            cubicTo(w * 0.54f, h * 0.55f, w * 0.58f, h * 0.32f, w * 0.59f, h * 0.40f)
            cubicTo(w * 0.59f, h * 0.48f, w * 0.54f, h * 0.60f, w * 0.56f, h * 0.59f)
            cubicTo(w * 0.59f, h * 0.57f, w * 0.62f, h * 0.50f, w * 0.65f, h * 0.56f)
            // "a"/"n" tail
            cubicTo(w * 0.67f, h * 0.61f, w * 0.71f, h * 0.52f, w * 0.75f, h * 0.56f)
            cubicTo(w * 0.79f, h * 0.60f, w * 0.85f, h * 0.51f, w * 0.94f, h * 0.49f)
        }
        drawPath(path = body, color = CorporateInkBlue, style = medium)

        val underline = Path().apply {
            moveTo(w * 0.04f, h * 0.79f)
            cubicTo(w * 0.30f, h * 0.69f, w * 0.60f, h * 0.60f, w * 0.91f, h * 0.51f)
        }
        drawPath(path = underline, color = CorporateInkBlue, style = heavy)

        val endTick = Path().apply {
            moveTo(w * 0.86f, h * 0.50f)
            lineTo(w * 0.96f, h * 0.57f)
        }
        drawPath(
            path = endTick,
            color = CorporateInkBlue,
            style = Stroke(width = heavy.width * 0.85f, cap = StrokeCap.Round)
        )
    }
}
