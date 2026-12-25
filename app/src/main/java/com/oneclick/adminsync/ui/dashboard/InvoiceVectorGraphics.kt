package com.oneclick.adminsync.ui.dashboard

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

internal val CorporateRoyalBlue = Color(0xFF1E3A8A)
internal val CorporateBlueMid = Color(0xFF2563EB)
internal val CorporateIndigo = Color(0xFF3730A3)
internal val CorporatePurple = Color(0xFF5B21B6)
internal val CorporatePurpleBright = Color(0xFF6D28D9)
internal val CorporateTintIndigo = Color(0xFFEEF2FF)
internal val CorporateTintPurple = Color(0xFFF5F3FF)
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
        val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
        val clip = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f,
                    top = 0f,
                    right = w,
                    bottom = h,
                    cornerRadius = corner
                )
            )
        }
        clipPath(clip) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(CorporateRoyalBlue, CorporateIndigo, CorporatePurpleBright),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            // Sweeping wave overlay
            val wave1 = Path().apply {
                moveTo(0f, h * 0.72f)
                cubicTo(w * 0.28f, h * 0.36f, w * 0.65f, h * 1.02f, w, h * 0.48f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = wave1, color = Color.White.copy(alpha = 0.11f))

            val wave2 = Path().apply {
                moveTo(0f, h * 0.56f)
                cubicTo(w * 0.35f, h * 0.90f, w * 0.72f, h * 0.16f, w, h * 0.62f)
            }
            drawPath(
                path = wave2,
                color = Color(0xFF93C5FD).copy(alpha = 0.45f),
                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Glowing white Wi-Fi signal icons
            val scale = (h / 64.dp.toPx()).coerceIn(0.6f, 1.4f)
            val icons = listOf(
                Triple(w * 0.18f, h * 0.42f, 9.dp.toPx() * scale),
                Triple(w * 0.42f, h * 0.28f, 7.5.dp.toPx() * scale),
                Triple(w * 0.56f, h * 0.58f, 11.5.dp.toPx() * scale),
                Triple(w * 0.78f, h * 0.34f, 10.dp.toPx() * scale),
                Triple(w * 0.89f, h * 0.68f, 7.dp.toPx() * scale)
            )
            val glowColor = Color(0xFF67E8F9).copy(alpha = 0.18f)
            icons.forEach { (cx, cy, r) ->
                drawCircle(
                    color = glowColor,
                    radius = r * 1.15f,
                    center = Offset(cx, cy + r * 0.1f)
                )
                drawWifiSymbol(
                    cx = cx,
                    cy = cy,
                    radius = r,
                    color = Color.White.copy(alpha = 0.92f),
                    strokeWidth = (r * 0.14f).coerceAtLeast(1.1.dp.toPx())
                )
            }

            // Tiny luminous signal nodes
            val nodeColor = Color.White.copy(alpha = 0.62f)
            listOf(0.10f to 0.22f, 0.30f to 0.68f, 0.66f to 0.24f, 0.92f to 0.20f).forEach { (fx, fy) ->
                drawCircle(
                    color = nodeColor,
                    radius = 1.4.dp.toPx(),
                    center = Offset(w * fx, h * fy)
                )
            }
        }
    }
}

@Composable
fun InvoiceMiddleWifiGraphic(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        val clip = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f,
                    top = 0f,
                    right = w,
                    bottom = h,
                    cornerRadius = corner
                )
            )
        }
        clipPath(clip) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(CorporateRoyalBlue, CorporateBlueMid, CorporatePurple),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            val cx = w / 2f
            val cy = h / 2f - 6.dp.toPx()
            listOf(28.dp.toPx() to 0.16f, 44.dp.toPx() to 0.11f, 60.dp.toPx() to 0.07f).forEach { (r, a) ->
                drawCircle(
                    color = Color.White.copy(alpha = a),
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            val wave = Path().apply {
                moveTo(0f, h - 18.dp.toPx())
                cubicTo(w * 0.3f, h - 34.dp.toPx(), w * 0.7f, h - 4.dp.toPx(), w, h - 22.dp.toPx())
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = wave, color = Color.White.copy(alpha = 0.12f))

            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = 24.dp.toPx(),
                center = Offset(cx, cy)
            )
            drawWifiSymbol(
                cx = cx,
                cy = cy,
                radius = 18.dp.toPx(),
                color = Color.White,
                strokeWidth = 2.6.dp.toPx()
            )

            val sparkColor = Color(0xFFE0F2FE).copy(alpha = 0.78f)
            listOf(0.14f to 0.24f, 0.85f to 0.22f, 0.20f to 0.68f, 0.82f to 0.62f).forEach { (fx, fy) ->
                drawCircle(
                    color = sparkColor,
                    radius = 2.dp.toPx(),
                    center = Offset(w * fx, h * fy)
                )
            }

            val labelPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = Color.White.toArgb()
                textSize = 8.dp.toPx()
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = AndroidPaint.Align.CENTER
                letterSpacing = 0.05f
            }
            drawContext.canvas.nativeCanvas.drawText(
                "ONECLICK FIBER • HIGH-SPEED FTTH",
                cx,
                h - 10.dp.toPx(),
                labelPaint
            )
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
        val statusColor = if (isPaid) CorporatePaidText else CorporateRoyalBlue

        drawCircle(color = CorporateTintIndigo, radius = radius, center = Offset(cx, cy))
        drawCircle(
            color = CorporateRoyalBlue,
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 2.dp.toPx())
        )
        drawCircle(
            color = CorporatePurple,
            radius = radius - 3.6.dp.toPx(),
            center = Offset(cx, cy),
            style = Stroke(width = 1.dp.toPx())
        )
        drawCircle(
            color = CorporateRoyalBlue,
            radius = radius - 14.dp.toPx(),
            center = Offset(cx, cy),
            style = Stroke(width = 0.8.dp.toPx())
        )

        val native = drawContext.canvas.nativeCanvas
        val arcRadiusTop = radius - 8.5.dp.toPx()
        val arcRadiusBottom = radius - 7.8.dp.toPx()

        val topPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = CorporateRoyalBlue.toArgb()
            textSize = (radius * 0.132f).coerceAtLeast(4.5.dp.toPx())
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
        drawCurvedCanvasText(
            canvas = native,
            text = "ONECLICK INTERNET BROADBAND SERVICES",
            cx = cx,
            cy = cy,
            radius = arcRadiusTop,
            startAngleDeg = -155f,
            sweepAngleDeg = 130f,
            paint = topPaint,
            top = true
        )

        val bottomPaint = AndroidPaint(topPaint).apply {
            color = CorporatePurple.toArgb()
            textSize = (radius * 0.128f).coerceAtLeast(4.4.dp.toPx())
        }
        drawCurvedCanvasText(
            canvas = native,
            text = "• KALYAN EAST - 421306 •",
            cx = cx,
            cy = cy,
            radius = arcRadiusBottom,
            startAngleDeg = 145f,
            sweepAngleDeg = -110f,
            paint = bottomPaint,
            top = false
        )

        val centerLines = if (statusLabel == "PAID & VERIFIED") {
            listOf("PAID &", "VERIFIED")
        } else {
            statusLabel.split(" ").chunked(2).map { it.joinToString(" ") }.take(2)
        }
        val centerPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = statusColor.toArgb()
            textSize = (radius * 0.175f).coerceAtLeast(6.dp.toPx())
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
        val lineHeight = centerPaint.textSize * 1.15f
        val totalH = (centerLines.size - 1) * lineHeight
        val startY = (cy - radius * 0.05f) - totalH / 2f + centerPaint.textSize * 0.34f
        centerLines.forEachIndexed { i, ln ->
            native.drawText(ln, cx, startY + i * lineHeight, centerPaint)
        }

        val officialPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = CorporateTextSubtle.toArgb()
            textSize = (radius * 0.115f).coerceAtLeast(4.dp.toPx())
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
        native.drawText("OFFICIAL", cx, cy + radius * 0.36f, officialPaint)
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
        drawCircle(color = CorporateRoyalBlue, radius = r, center = Offset(cx, cy), style = stroke)
        drawOval(
            color = CorporateRoyalBlue,
            topLeft = Offset(cx - r * 0.48f, cy - r),
            size = Size(r * 0.96f, r * 2f),
            style = stroke
        )
        drawLine(
            color = CorporateRoyalBlue,
            start = Offset(cx - r, cy),
            end = Offset(cx + r, cy),
            strokeWidth = 1.2.dp.toPx()
        )
    }
}
