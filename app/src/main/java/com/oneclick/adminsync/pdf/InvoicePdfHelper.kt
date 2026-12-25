package com.oneclick.adminsync.pdf

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import com.oneclick.adminsync.R
import com.oneclick.adminsync.data.model.TransactionItem
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

object InvoicePdfHelper {
    // Strictly Standard A4 Size: 595 x 842 points (210mm x 297mm at 72 DPI)
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val FRAME_PAD = 14f
    private const val MARGIN = 22f

    // 100% OneClick Internet Broadband Services Corporate Royal Blue & Purple Palette
    private val COLOR_BG_WHITE = Color.parseColor("#FFFFFF")
    private val COLOR_ROYAL_BLUE = Color.parseColor("#1E3A8A")
    private val COLOR_BLUE_MID = Color.parseColor("#2563EB")
    private val COLOR_INDIGO = Color.parseColor("#3730A3")
    private val COLOR_PURPLE = Color.parseColor("#5B21B6")
    private val COLOR_PURPLE_BRIGHT = Color.parseColor("#6D28D9")
    private val COLOR_TEXT_DARK = Color.parseColor("#0F172A")
    private val COLOR_TEXT_MUTED = Color.parseColor("#475569")
    private val COLOR_TEXT_SUBTLE = Color.parseColor("#64748B")
    private val COLOR_TINT_INDIGO = Color.parseColor("#EEF2FF")
    private val COLOR_TINT_PURPLE = Color.parseColor("#F5F3FF")
    private val COLOR_CARD_BG = Color.parseColor("#F8FAFC")
    private val COLOR_BORDER = Color.parseColor("#475569")
    private val COLOR_BORDER_LIGHT = Color.parseColor("#CBD5E1")
    private val COLOR_PAID_TEXT = Color.parseColor("#047857")
    private val COLOR_PAID_BG = Color.parseColor("#ECFDF5")
    private val COLOR_PAID_BORDER = Color.parseColor("#10B981")
    private val COLOR_PENDING_TEXT = Color.parseColor("#B45309")
    private val COLOR_PENDING_BG = Color.parseColor("#FFFBEB")
    private val COLOR_PENDING_BORDER = Color.parseColor("#F59E0B")
    private val COLOR_FAILED_TEXT = Color.parseColor("#B91C1C")
    private val COLOR_FAILED_BG = Color.parseColor("#FEF2F2")
    private val COLOR_FAILED_BORDER = Color.parseColor("#EF4444")

    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
    private val shortDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.US)

    const val COMPANY_NAME = "ONECLICK INTERNET BROADBAND SERVICES"
    const val COMPANY_SUBTITLE =
        "Kalyan East, Maharashtra - 421306 • Support: +91 7208749934 • Web: oneclickinternetbroadbandservices.com"
    const val COMPANY_FOOTER_LINE1 =
        "Office: Kalyan East, Maharashtra - 421306  •  Customer Care: +91-7208749934"
    const val COMPANY_FOOTER_LINE2 = "Web: www.oneclickinternetbroadbandservices.com"
    const val COMPANY_URL = "https://oneclickinternetbroadbandservices.com"

    fun formatInr(amount: Double): String {
        val formatter = NumberFormat.getNumberInstance(Locale("en", "IN"))
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return "₹${formatter.format(amount)}"
    }

    fun formatPlainAmount(amount: Double): String {
        val formatter = NumberFormat.getNumberInstance(Locale("en", "IN"))
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return formatter.format(amount)
    }

    fun formatDate(item: TransactionItem): String = try {
        dateTimeFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        dateTimeFormat.format(Date())
    }

    fun resolveServiceStartDate(item: TransactionItem): String {
        if (item.serviceStartDate.isNotBlank()) return item.serviceStartDate
        return try {
            shortDateFormat.format(item.timestamp.toDate())
        } catch (_: Exception) {
            shortDateFormat.format(Date())
        }
    }

    fun resolveServiceEndDate(item: TransactionItem): String {
        if (item.serviceEndDate.isNotBlank()) return item.serviceEndDate
        val days = item.inferValidityDays()
        if (days <= 0) {
            return if (item.isBooking || item.isCustomBill || item.isTicket) {
                "One-Time Service"
            } else {
                resolveServiceStartDate(item)
            }
        }
        return try {
            val cal = Calendar.getInstance().apply {
                time = item.timestamp.toDate()
                add(Calendar.DAY_OF_YEAR, (days - 1).coerceAtLeast(1))
            }
            shortDateFormat.format(cal.time)
        } catch (_: Exception) {
            "$days Days"
        }
    }

    fun resolveStampStatusText(item: TransactionItem): String {
        if (item.isPaid) return "PAID & VERIFIED"
        val s = item.paymentStatus.ifBlank { item.status }.trim().uppercase(Locale.ROOT)
        return when {
            s.contains("FAIL") || s.contains("CANCEL") -> "PAYMENT FAILED"
            s.contains("UNPAID") -> "UNPAID"
            s.contains("PROCESS") -> "IN PROCESS"
            else -> s.take(14).ifBlank { "PENDING" }
        }
    }

    fun amountInWords(amount: Double): String {
        if (amount <= 0.0) return "Rupees Zero Only"
        val totalPaise = (amount * 100.0).roundToLong()
        val rupees = totalPaise / 100L
        val paise = (totalPaise % 100L).toInt()
        val rupeeWords = convertNumberToIndianWords(rupees)
        return if (paise > 0) {
            "Rupees $rupeeWords and ${convertNumberToIndianWords(paise.toLong())} Paise Only"
        } else {
            "Rupees $rupeeWords Only"
        }
    }

    private fun convertNumberToIndianWords(number: Long): String {
        if (number == 0L) return "Zero"
        val ones = arrayOf(
            "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
            "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
            "Seventeen", "Eighteen", "Nineteen"
        )
        val tens = arrayOf(
            "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
        )

        fun twoDigits(n: Int): String = when {
            n == 0 -> ""
            n < 20 -> ones[n]
            else -> {
                val t = tens[n / 10]
                val o = ones[n % 10]
                if (o.isEmpty()) t else "$t $o"
            }
        }

        fun threeDigits(n: Int): String {
            val h = n / 100
            val rem = n % 100
            return buildString {
                if (h > 0) append("${ones[h]} Hundred")
                if (rem > 0) {
                    if (isNotEmpty()) append(" ")
                    append(twoDigits(rem))
                }
            }
        }

        val parts = mutableListOf<String>()
        var n = number
        val crores = (n / 10_000_000L).toInt()
        n %= 10_000_000L
        val lakhs = (n / 100_000L).toInt()
        n %= 100_000L
        val thousands = (n / 1_000L).toInt()
        val hundreds = (n % 1_000L).toInt()

        if (crores > 0) parts.add("${convertNumberToIndianWords(crores.toLong())} Crore")
        if (lakhs > 0) parts.add("${twoDigits(lakhs)} Lakh")
        if (thousands > 0) parts.add("${twoDigits(thousands)} Thousand")
        if (hundreds > 0) parts.add(threeDigits(hundreds))

        return parts.joinToString(" ").trim()
    }

    fun generateInvoicePdf(context: Context, item: TransactionItem): Result<File> {
        return try {
            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = document.startPage(pageInfo)
            drawCorporateA4Invoice(context, page.canvas, item)
            document.finishPage(page)

            val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val safeInv = item.displayInvoiceNo.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(dir, "OneClick_Invoice_${safeInv}.pdf")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            document.close()
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun drawRoundedLogo(
        context: Context,
        canvas: Canvas,
        left: Float,
        top: Float,
        size: Float,
        cornerRadius: Float
    ) {
        try {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.ic_oneclick_logo, opts) ?: return
            try {
                val srcSize = minOf(bitmap.width, bitmap.height)
                val srcLeft = (bitmap.width - srcSize) / 2
                val srcTop = (bitmap.height - srcSize) / 2
                val srcRect = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
                val destRect = RectF(left, top, left + size, top + size)

                val clipPath = Path().apply {
                    addRoundRect(destRect, cornerRadius, cornerRadius, Path.Direction.CW)
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val saved = canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawBitmap(bitmap, srcRect, destRect, paint)
                canvas.restoreToCount(saved)
            } finally {
                bitmap.recycle()
            }
        } catch (_: Exception) {
        }
    }

    private fun drawWifiIcon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        alpha: Int,
        strokeWidth: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = alpha
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND
        }
        val dotY = cy + radius * 0.48f
        for (factor in listOf(0.42f, 0.72f, 1.0f)) {
            val r = radius * factor
            val oval = RectF(cx - r, dotY - r, cx + r, dotY + r)
            canvas.drawArc(oval, -135f, 90f, false, paint)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = alpha
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, dotY, strokeWidth * 1.15f, dotPaint)
    }

    private fun drawHeaderWaveBanner(canvas: Canvas, rect: RectF) {
        val saved = canvas.save()
        val clip = Path().apply { addRoundRect(rect, 5f, 5f, Path.Direction.CW) }
        canvas.clipPath(clip)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(COLOR_ROYAL_BLUE, COLOR_INDIGO, COLOR_PURPLE_BRIGHT),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, bgPaint)

        // Subtle sweeping wave overlays
        val wave1 = Path().apply {
            moveTo(rect.left, rect.top + rect.height() * 0.72f)
            cubicTo(
                rect.left + rect.width() * 0.28f, rect.top + rect.height() * 0.36f,
                rect.left + rect.width() * 0.65f, rect.top + rect.height() * 1.02f,
                rect.right, rect.top + rect.height() * 0.48f
            )
            lineTo(rect.right, rect.bottom)
            lineTo(rect.left, rect.bottom)
            close()
        }
        canvas.drawPath(wave1, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 26
            style = Paint.Style.FILL
        })

        val wave2 = Path().apply {
            moveTo(rect.left, rect.top + rect.height() * 0.56f)
            cubicTo(
                rect.left + rect.width() * 0.35f, rect.top + rect.height() * 0.90f,
                rect.left + rect.width() * 0.72f, rect.top + rect.height() * 0.16f,
                rect.right, rect.top + rect.height() * 0.62f
            )
        }
        canvas.drawPath(wave2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#93C5FD")
            alpha = 110
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        })

        // Glowing white Wi-Fi signal icons
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#67E8F9")
            style = Paint.Style.FILL
        }
        val icons = listOf(
            Triple(rect.left + rect.width() * 0.18f, rect.top + rect.height() * 0.42f, 10f),
            Triple(rect.left + rect.width() * 0.42f, rect.top + rect.height() * 0.28f, 8.5f),
            Triple(rect.left + rect.width() * 0.55f, rect.top + rect.height() * 0.58f, 13f),
            Triple(rect.left + rect.width() * 0.78f, rect.top + rect.height() * 0.34f, 11f),
            Triple(rect.left + rect.width() * 0.88f, rect.top + rect.height() * 0.68f, 8f)
        )
        icons.forEach { (cx, cy, r) ->
            glowPaint.alpha = 38
            canvas.drawCircle(cx, cy + r * 0.1f, r * 1.15f, glowPaint)
            drawWifiIcon(canvas, cx, cy, r, Color.WHITE, 235, (r * 0.14f).coerceAtLeast(1.1f))
        }

        // Tiny glowing stars/nodes
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 160
        }
        listOf(0.10f to 0.22f, 0.30f to 0.68f, 0.66f to 0.24f, 0.92f to 0.20f).forEach { (fx, fy) ->
            canvas.drawCircle(rect.left + rect.width() * fx, rect.top + rect.height() * fy, 1.3f, nodePaint)
        }
        canvas.restoreToCount(saved)
    }

    private fun drawMiddleWifiGraphic(canvas: Canvas, rect: RectF) {
        val saved = canvas.save()
        val clip = Path().apply { addRoundRect(rect, 8f, 8f, Path.Direction.CW) }
        canvas.clipPath(clip)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(COLOR_ROYAL_BLUE, COLOR_BLUE_MID, COLOR_PURPLE),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, bgPaint)

        // Concentric soft decorative glow rings
        val cx = rect.centerX()
        val cy = rect.centerY() - 5f
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        listOf(28f to 42, 44f to 28, 60f to 18).forEach { (r, a) ->
            ringPaint.alpha = a
            canvas.drawCircle(cx, cy, r, ringPaint)
        }

        // Bottom smooth wave silhouette
        val wave = Path().apply {
            moveTo(rect.left, rect.bottom - 18f)
            cubicTo(
                rect.left + rect.width() * 0.3f, rect.bottom - 34f,
                rect.left + rect.width() * 0.7f, rect.bottom - 4f,
                rect.right, rect.bottom - 22f
            )
            lineTo(rect.right, rect.bottom)
            lineTo(rect.left, rect.bottom)
            close()
        }
        canvas.drawPath(wave, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 28
            style = Paint.Style.FILL
        })

        // Glowing backdrop circle for hero Wi-Fi icon
        canvas.drawCircle(cx, cy, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 45
        })
        drawWifiIcon(canvas, cx, cy, 18f, Color.WHITE, 255, 2.7f)

        // Small sparkles
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E0F2FE"); alpha = 200 }
        listOf(0.14f to 0.24f, 0.85f to 0.22f, 0.20f to 0.68f, 0.82f to 0.62f).forEach { (fx, fy) ->
            canvas.drawCircle(rect.left + rect.width() * fx, rect.top + rect.height() * fy, 2f, dotPaint)
        }

        // Clean OneClick brand caption
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 7.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
        }
        canvas.drawText("ONECLICK FIBER • HIGH-SPEED FTTH", cx, rect.bottom - 9f, labelPaint)

        canvas.restoreToCount(saved)
    }

    private fun drawGlobeIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        }
        canvas.drawCircle(cx, cy, radius, stroke)
        canvas.drawOval(RectF(cx - radius * 0.48f, cy - radius, cx + radius * 0.48f, cy + radius), stroke)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, stroke)
    }

    private fun drawCorporateA4Invoice(context: Context, canvas: Canvas, item: TransactionItem) {
        val contentWidth = PAGE_WIDTH - MARGIN * 2f // 551f
        val contentRight = PAGE_WIDTH - MARGIN // 573f

        // Crisp white page background
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), Paint().apply {
            color = COLOR_BG_WHITE
            style = Paint.Style.FILL
        })

        // Outer corporate frame border
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        }
        canvas.drawRect(FRAME_PAD, FRAME_PAD, PAGE_WIDTH - FRAME_PAD, PAGE_HEIGHT - FRAME_PAD, framePaint)

        // Thin top Royal Blue -> Purple accent stripe
        canvas.drawRect(FRAME_PAD, FRAME_PAD, PAGE_WIDTH - FRAME_PAD, FRAME_PAD + 5f, Paint().apply {
            shader = LinearGradient(
                FRAME_PAD, FRAME_PAD, PAGE_WIDTH - FRAME_PAD, FRAME_PAD,
                COLOR_ROYAL_BLUE, COLOR_PURPLE_BRIGHT, Shader.TileMode.CLAMP
            )
        })

        // Typography paints
        val headerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 11.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 7.9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val headerLinkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INDIGO
            textSize = 8.0f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PURPLE
            textSize = 12.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.04f
        }
        val boxHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 9.0f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.03f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SUBTLE
            textSize = 8.0f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val valueBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.3f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        }
        val tintFill = Paint().apply { color = COLOR_TINT_INDIGO; style = Paint.Style.FILL }
        val tintPurpleFill = Paint().apply { color = COLOR_TINT_PURPLE; style = Paint.Style.FILL }

        // =========================================================================
        // 1. TOP CORPORATE HEADER & WAVE BANNER
        // =========================================================================
        val bannerRect = RectF(contentRight - 172f, 27f, contentRight, 91f)
        drawHeaderWaveBanner(canvas, bannerRect)

        val logoSize = 48f
        val logoTop = 34f
        drawRoundedLogo(context, canvas, MARGIN, logoTop, logoSize, 8f)

        val textX = MARGIN + logoSize + 10f
        val leftMaxTextWidth = (bannerRect.left - 10f) - textX
        canvas.drawText(trimToWidth(COMPANY_NAME, headerTitlePaint, leftMaxTextWidth), textX, 49f, headerTitlePaint)
        canvas.drawText(
            trimToWidth("Kalyan East, Maharashtra - 421306  •  Support: +91 7208749934", headerSubPaint, leftMaxTextWidth),
            textX, 62.5f, headerSubPaint
        )
        val webPrefix = "Web: "
        canvas.drawText(webPrefix, textX, 75f, headerSubPaint)
        canvas.drawText(
            trimToWidth("oneclickinternetbroadbandservices.com", headerLinkPaint, leftMaxTextWidth - headerSubPaint.measureText(webPrefix)),
            textX + headerSubPaint.measureText(webPrefix),
            75f,
            headerLinkPaint
        )

        // Centered Title Band
        val titleLineY = 99f
        canvas.drawLine(MARGIN, titleLineY, contentRight, titleLineY, Paint().apply {
            color = COLOR_BORDER_LIGHT
            strokeWidth = 0.9f
        })
        val titleBaselineY = 117.5f
        canvas.drawText("OFFICIAL INVOICE / PAYMENT RECEIPT", PAGE_WIDTH / 2f, titleBaselineY, docTitlePaint)

        // Compact Status Pill (right) & TEST PAYMENT pill (left, only when isTestPayment)
        val statusText = if (item.isPaid) "PAID" else item.status.uppercase(Locale.ROOT)
        val isFailed = statusText.contains("FAIL") || statusText.contains("CANCEL")
        val statusColor = when {
            item.isPaid -> COLOR_PAID_TEXT
            isFailed -> COLOR_FAILED_TEXT
            else -> COLOR_PENDING_TEXT
        }
        val statusBg = when {
            item.isPaid -> COLOR_PAID_BG
            isFailed -> COLOR_FAILED_BG
            else -> COLOR_PENDING_BG
        }
        val statusBorder = when {
            item.isPaid -> COLOR_PAID_BORDER
            isFailed -> COLOR_FAILED_BORDER
            else -> COLOR_PENDING_BORDER
        }
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 7.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val statusW = (pillTextPaint.measureText(statusText) + 18f).coerceAtLeast(48f)
        val statusRect = RectF(contentRight - statusW, 105f, contentRight, 121f)
        canvas.drawRoundRect(statusRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusBg })
        canvas.drawRoundRect(statusRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusBorder
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        })
        canvas.drawText(statusText, statusRect.centerX(), statusRect.centerY() + 2.7f, pillTextPaint)

        if (item.isTestPayment) {
            val testText = "TEST PAYMENT"
            val testPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                textSize = 7.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val testW = testPaint.measureText(testText) + 16f
            val testRect = RectF(MARGIN, 105f, MARGIN + testW, 121f)
            canvas.drawRoundRect(testRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TINT_INDIGO })
            canvas.drawRoundRect(testRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                style = Paint.Style.STROKE
                strokeWidth = 0.85f
            })
            canvas.drawText(testText, testRect.centerX(), testRect.centerY() + 2.5f, testPaint)
        }

        // =========================================================================
        // 2. STRUCTURED 2-COLUMN BORDERED GRID (ZERO TEXT OVERFLOW)
        // =========================================================================
        val gridTop = 128f
        val leftColW = 278f
        val midX = MARGIN + leftColW // 300f
        val rightColW = contentRight - midX // 273f
        val cellPad = 9f

        val leftPairs = listOf(
            Triple("Nature of Service", "Broadband Internet / IPTV Services", false),
            Triple("Invoice Number", item.displayInvoiceNo, true),
            Triple("Invoice Date", formatDate(item), false),
            Triple("Customer User ID", item.userId.ifBlank { "-" }, true),
            Triple("Track ID", item.displayTrackId, true),
            Triple("Bank UTR No.", item.displayRefId, true),
            Triple("Gateway Mode", item.displayGatewayMode, true),
            Triple("Service Start Date", resolveServiceStartDate(item), true),
            Triple("Service End Date", resolveServiceEndDate(item), true)
        )

        val labelColW = 86f
        val valMaxWLeft = leftColW - cellPad * 2f - labelColW - 8f
        val leftRowLines = leftPairs.map { (label, value, isBold) ->
            val p = if (isBold) valueBoldPaint else valuePaint
            Triple(label, wrapTextNoSplit(value, p, valMaxWLeft).take(2), isBold)
        }
        val leftNeededHeight = 14f + leftRowLines.sumOf { (_, lines, _) ->
            (lines.size.coerceAtLeast(1) * 11 + 8)
        }.toFloat() + 6f

        val rightValMaxW = rightColW - cellPad * 2f - 78f
        val addrText = item.displayAddressWithoutPin
        val addrLines = wrapTextNoSplit(addrText, valuePaint, rightValMaxW).take(3)
        val billedToLinesNeeded = 20f + 12f + // header + top pad
            14f + // Customer Name
            (addrLines.size.coerceAtLeast(1) * 11f + 5f) + // Address
            14f + // Pin Code
            14f + // Mobile
            14f + // Email
            16f + // Provider
            8f

        val deliveredLinesNeeded = 20f + 10f +
            14f + // Customer Name
            (addrLines.size.coerceAtLeast(1) * 11f + 5f) + // Address
            14f + // Pin Code
            14f + // Place of Supply
            14f + // Contact Number
            8f

        val rightTotalNeeded = billedToLinesNeeded + deliveredLinesNeeded
        val gridHeight = maxOf(leftNeededHeight, rightTotalNeeded, 206f)
        val gridBottom = gridTop + gridHeight
        val rightSplitY = gridTop + (gridHeight * (billedToLinesNeeded / rightTotalNeeded)).coerceIn(104f, gridHeight - 92f)

        // Subtle fills
        canvas.drawRect(MARGIN, gridTop, contentRight, gridBottom, Paint().apply { color = COLOR_BG_WHITE })
        canvas.drawRect(midX, gridTop, contentRight, gridTop + 20f, tintFill)
        canvas.drawRect(midX, rightSplitY, contentRight, rightSplitY + 20f, tintFill)

        // Draw left column rows
        var ly = gridTop + 17f
        leftRowLines.forEachIndexed { idx, (label, lines, isBold) ->
            canvas.drawText(label, MARGIN + cellPad, ly, labelPaint)
            canvas.drawText(":", MARGIN + cellPad + labelColW, ly, labelPaint)
            val vPaint = if (isBold) valueBoldPaint else valuePaint
            var lineY = ly
            lines.forEach { ln ->
                canvas.drawText(trimToWidth(ln, vPaint, valMaxWLeft), MARGIN + cellPad + labelColW + 7f, lineY, vPaint)
                lineY += 11f
            }
            if (idx == 6) {
                // Subtle hairline separating payment details from service validity dates
                val sepY = ly + (lines.size - 1) * 11f + 6.5f
                canvas.drawLine(MARGIN + cellPad, sepY, midX - cellPad, sepY, Paint().apply {
                    color = COLOR_BORDER_LIGHT
                    strokeWidth = 0.7f
                })
            }
            ly += lines.size.coerceAtLeast(1) * 11f + 8f
        }

        // Right Top Box: BILLED TO
        canvas.drawText("BILLED TO", midX + cellPad, gridTop + 13.5f, boxHeaderPaint)
        var ry = gridTop + 34f
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Customer Name", item.customerName.ifBlank { "Customer" }, rightValMaxW, labelPaint, valueBoldPaint)
        ry = drawInlineKvMultiRow(canvas, midX + cellPad, ry, "Address", addrLines, labelPaint, valuePaint)
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Pin Code", item.displayPinCode, rightValMaxW, labelPaint, valueBoldPaint)
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Mobile Number", item.mobileNumber.ifBlank { "-" }, rightValMaxW, labelPaint, valuePaint)
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Email", item.customerEmail.ifBlank { "Not Provided" }, rightValMaxW, labelPaint, valuePaint)
        drawInlineKvRow(
            canvas,
            midX + cellPad,
            ry,
            "Provider",
            "OneClick Internet Broadband Services",
            rightValMaxW,
            labelPaint,
            Paint(valueBoldPaint).apply { color = COLOR_ROYAL_BLUE; textSize = 7.9f }
        )

        // Right Bottom Box: INSTALLED / DELIVERED AT
        canvas.drawText("INSTALLED / DELIVERED AT", midX + cellPad, rightSplitY + 13.5f, boxHeaderPaint)
        var dy = rightSplitY + 33f
        dy = drawInlineKvRow(canvas, midX + cellPad, dy, "Customer Name", item.customerName.ifBlank { "Customer" }, rightValMaxW, labelPaint, valueBoldPaint)
        dy = drawInlineKvMultiRow(canvas, midX + cellPad, dy, "Address", addrLines, labelPaint, valuePaint)
        dy = drawInlineKvRow(canvas, midX + cellPad, dy, "Pin Code", item.displayPinCode, rightValMaxW, labelPaint, valueBoldPaint)
        dy = drawInlineKvRow(canvas, midX + cellPad, dy, "Place of Supply", "Maharashtra", rightValMaxW, labelPaint, valueBoldPaint)
        drawInlineKvRow(canvas, midX + cellPad, dy, "Contact Number", item.mobileNumber.ifBlank { "+91 7208749934" }, rightValMaxW, labelPaint, valueBoldPaint)

        // Complete crisp borders of the 2-column grid
        canvas.drawRect(MARGIN, gridTop, contentRight, gridBottom, borderPaint)
        canvas.drawLine(midX, gridTop, midX, gridBottom, borderPaint)
        canvas.drawLine(midX, gridTop + 20f, contentRight, gridTop + 20f, borderPaint)
        canvas.drawLine(midX, rightSplitY, contentRight, rightSplitY, borderPaint)
        canvas.drawLine(midX, rightSplitY + 20f, contentRight, rightSplitY + 20f, borderPaint)

        // =========================================================================
        // 3. MIDDLE PAYMENT STRIP (STYLIZED WI-FI GRAPHIC + ACCEPTED OPTIONS)
        // =========================================================================
        val stripTop = gridBottom + 14f
        val stripHeight = 96f
        val graphicWidth = 198f
        val graphicRect = RectF(MARGIN, stripTop, MARGIN + graphicWidth, stripTop + stripHeight)
        drawMiddleWifiGraphic(canvas, graphicRect)

        val payLeft = graphicRect.right + 14f
        val payWidth = contentRight - payLeft
        val payHeadingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 9.0f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("Accepted Online Payment Options:", payLeft, stripTop + 16f, payHeadingPaint)

        val pillGap = 7f
        val w1 = 92f
        val w2 = 148f
        val w3 = payWidth - w1 - w2 - pillGap * 2f
        val pillTop = stripTop + 26f
        val pillBottom = pillTop + 26f
        val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        }
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TINT_PURPLE
            style = Paint.Style.FILL
        }
        val pillLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INDIGO
            textSize = 7.9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        listOf(
            Triple(payLeft, w1, "UPI / QR Code"),
            Triple(payLeft + w1 + pillGap, w2, "RuPay / Debit & Credit Card"),
            Triple(payLeft + w1 + pillGap + w2 + pillGap, w3, "Net Banking")
        ).forEach { (px, pw, text) ->
            val r = RectF(px, pillTop, px + pw, pillBottom)
            canvas.drawRoundRect(r, 4f, 4f, pillBg)
            canvas.drawRoundRect(r, 4f, 4f, pillBorder)
            canvas.drawText(text, r.centerX(), r.centerY() + 2.8f, pillLabelPaint)
        }

        val altNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 8.0f
        }
        canvas.drawText("Pay online, renew plans, or verify receipts anytime via our official portal:", payLeft, pillBottom + 18f, altNotePaint)
        drawGlobeIcon(canvas, payLeft + 7f, pillBottom + 33f, 6.2f)
        canvas.drawText(
            COMPANY_URL,
            payLeft + 18f,
            pillBottom + 36f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_BLUE_MID
                textSize = 8.7f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )

        // =========================================================================
        // 4. BORDERED 7-COLUMN ITEM TABLE (ZERO EXTRA GST • ZERO OVERFLOW)
        // =========================================================================
        val tableTop = stripTop + stripHeight + 16f
        val colWidths = floatArrayOf(72f, 136f, 62f, 68f, 60f, 80f, 73f) // Sum = 551f
        val colStarts = FloatArray(colWidths.size)
        var accX = MARGIN
        for (i in colWidths.indices) {
            colStarts[i] = accX
            accX += colWidths[i]
        }

        val headers = listOf(
            listOf("Type of", "Service"),
            listOf("Plan Name"),
            listOf("Duration"),
            listOf("Plan Rate", "(₹)"),
            listOf("Discount", "(₹)"),
            listOf("Extra GST"),
            listOf("Total Amount", "(₹)")
        )
        val thHeight = 32f
        canvas.drawRect(MARGIN, tableTop, contentRight, tableTop + thHeight, tintFill)

        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 7.9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        headers.forEachIndexed { idx, lines ->
            val cx = colStarts[idx] + colWidths[idx] / 2f
            if (lines.size == 1) {
                canvas.drawText(lines[0], cx, tableTop + 19f, thPaint)
            } else {
                canvas.drawText(lines[0], cx, tableTop + 13.5f, thPaint)
                canvas.drawText(lines[1], cx, tableTop + 24f, thPaint)
            }
        }

        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.0f
            textAlign = Paint.Align.CENTER
        }
        val cellLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.0f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val cellBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.3f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        val serviceLines = wrapTextNoSplit(item.displayServiceType, cellPaint, colWidths[0] - 8f).take(3)
        val planLines = wrapTextNoSplit(item.displayDescription, cellLeftPaint, colWidths[1] - 10f).take(5)
        val durLines = wrapTextNoSplit(item.displayValidity, cellPaint, colWidths[2] - 8f).take(3)
        val maxLines = maxOf(serviceLines.size, planLines.size, durLines.size, 2)
        val dataRowHeight = maxOf(46f, 18f + maxLines * 11.5f)
        val tableBodyTop = tableTop + thHeight
        val tableBottom = tableBodyTop + dataRowHeight

        val rowMidY = tableBodyTop + dataRowHeight / 2f

        // Col 0: Type of Service
        drawCenteredLines(canvas, serviceLines, colStarts[0] + colWidths[0] / 2f, rowMidY, 11f, cellPaint)
        // Col 1: Plan Name (left-aligned with padding)
        val planStartY = rowMidY - ((planLines.size - 1) * 11.5f) / 2f + 2.5f
        planLines.forEachIndexed { i, ln ->
            canvas.drawText(ln, colStarts[1] + 5f, planStartY + i * 11.5f, cellLeftPaint)
        }
        // Col 2: Duration
        drawCenteredLines(canvas, durLines, colStarts[2] + colWidths[2] / 2f, rowMidY, 11f, cellPaint)
        // Col 3: Plan Rate (₹)
        canvas.drawText(formatPlainAmount(item.displayPlanRate), colStarts[3] + colWidths[3] / 2f, rowMidY + 3f, cellPaint)
        // Col 4: Discount (₹)
        canvas.drawText(formatPlainAmount(item.discountAmount.coerceAtLeast(0.0)), colStarts[4] + colWidths[4] / 2f, rowMidY + 3f, cellPaint)
        // Col 5: Extra GST (No Extra GST • ₹0.00)
        drawCenteredLines(
            canvas,
            listOf("No Extra GST", "₹0.00"),
            colStarts[5] + colWidths[5] / 2f,
            rowMidY,
            11f,
            Paint(cellPaint).apply { color = COLOR_PAID_TEXT; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        )
        // Col 6: Total Amount (₹)
        canvas.drawText(
            formatPlainAmount(item.amount),
            colStarts[6] + colWidths[6] / 2f,
            rowMidY + 3f,
            Paint(cellBoldPaint).apply { color = COLOR_ROYAL_BLUE; textSize = 9.0f }
        )

        // Draw crisp table borders
        canvas.drawRect(MARGIN, tableTop, contentRight, tableBottom, borderPaint)
        canvas.drawLine(MARGIN, tableBodyTop, contentRight, tableBodyTop, borderPaint)
        for (i in 1 until colStarts.size) {
            canvas.drawLine(colStarts[i], tableTop, colStarts[i], tableBottom, borderPaint)
        }

        // =========================================================================
        // 5. BOTTOM SUMMARY ROW (NO WORD SPLITTING) + ROUND STAMP + SIGNATORY
        // =========================================================================
        val summaryTop = tableBottom + 18f
        val figBoxW = 104f
        val wordsBoxGap = 6f
        val wordsBoxW = 198f
        val wordsText = amountInWords(item.amount)
        val wordsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val wordsLines = wrapTextNoSplit(wordsText, wordsPaint, wordsBoxW - 14f)
        val summaryHeaderH = 26f
        val summaryBodyH = maxOf(48f, 16f + wordsLines.size * 12.5f)
        val summaryH = summaryHeaderH + summaryBodyH
        val summaryBottom = summaryTop + summaryH

        // Figures Box
        val figRect = RectF(MARGIN, summaryTop, MARGIN + figBoxW, summaryBottom)
        canvas.drawRect(figRect, Paint().apply { color = COLOR_BG_WHITE })
        canvas.drawRect(figRect.left, figRect.top, figRect.right, figRect.top + summaryHeaderH, tintPurpleFill)
        canvas.drawRect(figRect, borderPaint)
        canvas.drawLine(figRect.left, figRect.top + summaryHeaderH, figRect.right, figRect.top + summaryHeaderH, borderPaint)
        val sumHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 7.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        drawCenteredLines(canvas, listOf("Total Invoice Value", "(In Figures)"), figRect.centerX(), figRect.top + summaryHeaderH / 2f, 9.5f, sumHeadPaint)
        canvas.drawText(
            formatInr(item.amount),
            figRect.centerX(),
            figRect.top + summaryHeaderH + summaryBodyH / 2f + 5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                textSize = 13.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )

        // Words Box (zero word splitting!)
        val wordsLeft = figRect.right + wordsBoxGap
        val wordsRect = RectF(wordsLeft, summaryTop, wordsLeft + wordsBoxW, summaryBottom)
        canvas.drawRect(wordsRect, Paint().apply { color = COLOR_BG_WHITE })
        canvas.drawRect(wordsRect.left, wordsRect.top, wordsRect.right, wordsRect.top + summaryHeaderH, tintPurpleFill)
        canvas.drawRect(wordsRect, borderPaint)
        canvas.drawLine(wordsRect.left, wordsRect.top + summaryHeaderH, wordsRect.right, wordsRect.top + summaryHeaderH, borderPaint)
        drawCenteredLines(canvas, listOf("Total Invoice Value", "(In Words)"), wordsRect.centerX(), wordsRect.top + summaryHeaderH / 2f, 9.5f, sumHeadPaint)
        drawCenteredLines(
            canvas,
            wordsLines,
            wordsRect.centerX(),
            wordsRect.top + summaryHeaderH + summaryBodyH / 2f,
            12.2f,
            wordsPaint
        )

        // Right Side: Double-Ring Corporate Round Stamp + Authorised Signatory Line
        val stampRadius = 38f
        val stampCx = wordsRect.right + 16f + stampRadius
        val stampCy = summaryTop + summaryH / 2f
        drawCorporateStamp(canvas, stampCx, stampCy, stampRadius, item)

        val sigLeft = stampCx + stampRadius + 10f
        val sigRight = contentRight
        val sigRect = RectF(sigLeft, summaryTop, sigRight, summaryBottom)
        canvas.drawRect(sigRect, Paint().apply { color = COLOR_CARD_BG })
        canvas.drawRect(sigRect, borderPaint)
        val sigTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 7.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        drawCenteredLines(canvas, listOf("For OneClick Internet", "Broadband Services"), sigRect.centerX(), sigRect.top + 14f, 9.0f, sigTitlePaint)
        canvas.drawLine(sigRect.left + 14f, sigRect.bottom - 20f, sigRect.right - 14f, sigRect.bottom - 20f, Paint().apply {
            color = COLOR_BORDER
            strokeWidth = 0.8f
        })
        canvas.drawText(
            "Authorised Signatory",
            sigRect.centerX(),
            sigRect.bottom - 9f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 7.8f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )

        // Payment confirmation & declaration strip beneath summary
        val noteTop = summaryBottom + 18f
        val noteRect = RectF(MARGIN, noteTop, contentRight, noteTop + 56f)
        canvas.drawRoundRect(noteRect, 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD_BG })
        canvas.drawRoundRect(noteRect, 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        })
        canvas.drawText("PAYMENT CONFIRMATION & TERMS", MARGIN + 10f, noteTop + 14f, Paint(boxHeaderPaint).apply { textSize = 8.0f })
        val declPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 7.9f
        }
        val confirmLine = if (item.isPaid) {
            "• Received ${formatInr(item.amount)} via ${item.displayGatewayMode} (Bank UTR / Ref: ${item.displayRefId}). Track ID: ${item.displayTrackId}."
        } else {
            "• Status: ${item.status} • Payable: ${formatInr(item.amount)} via ${item.displayGatewayMode}. Track ID: ${item.displayTrackId}."
        }
        canvas.drawText(trimToWidth(confirmLine, declPaint, contentWidth - 20f), MARGIN + 10f, noteTop + 28f, declPaint)
        canvas.drawText("• All OneClick Internet broadband plans carry No Extra GST (₹0.00). Keep this receipt for service & support reference.", MARGIN + 10f, noteTop + 40f, declPaint)
        canvas.drawText("• 100% issued by OneClick Internet Broadband Services • Kalyan East, Maharashtra - 421306 • Helpline: +91 7208749934.", MARGIN + 10f, noteTop + 51f, declPaint)

        // =========================================================================
        // 6. BOTTOM FULL-WIDTH DEEP BLUE-PURPLE FOOTER BAR
        // =========================================================================
        val footerHeight = 44f
        val footerTop = PAGE_HEIGHT - FRAME_PAD - footerHeight
        canvas.drawText(
            "This is a computer-generated official invoice from OneClick Internet Broadband Services.",
            PAGE_WIDTH / 2f,
            footerTop - 9f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_SUBTLE
                textSize = 8.0f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )

        canvas.drawRect(
            FRAME_PAD,
            footerTop,
            PAGE_WIDTH - FRAME_PAD,
            PAGE_HEIGHT - FRAME_PAD,
            Paint().apply {
                shader = LinearGradient(
                    FRAME_PAD, footerTop, PAGE_WIDTH - FRAME_PAD, PAGE_HEIGHT - FRAME_PAD,
                    intArrayOf(COLOR_ROYAL_BLUE, COLOR_INDIGO, COLOR_PURPLE),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawText(
            COMPANY_FOOTER_LINE1,
            PAGE_WIDTH / 2f,
            footerTop + 18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 8.7f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )
        canvas.drawText(
            COMPANY_FOOTER_LINE2,
            PAGE_WIDTH / 2f,
            footerTop + 32f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#BFDBFE")
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )
    }

    private fun drawInlineKvRow(
        canvas: Canvas,
        x: Float,
        y: Float,
        label: String,
        value: String,
        valMaxW: Float,
        labelPaint: Paint,
        valuePaint: Paint
    ): Float {
        canvas.drawText(label, x, y, labelPaint)
        canvas.drawText(":", x + 68f, y, labelPaint)
        canvas.drawText(trimToWidth(value, valuePaint, valMaxW), x + 75f, y, valuePaint)
        return y + 14f
    }

    private fun drawInlineKvMultiRow(
        canvas: Canvas,
        x: Float,
        y: Float,
        label: String,
        lines: List<String>,
        labelPaint: Paint,
        valuePaint: Paint
    ): Float {
        canvas.drawText(label, x, y, labelPaint)
        canvas.drawText(":", x + 68f, y, labelPaint)
        var cy = y
        val safeLines = if (lines.isEmpty()) listOf("-") else lines
        safeLines.forEach { ln ->
            canvas.drawText(ln, x + 75f, cy, valuePaint)
            cy += 11f
        }
        return cy + 3.5f
    }

    private fun drawCenteredLines(
        canvas: Canvas,
        lines: List<String>,
        centerX: Float,
        centerY: Float,
        lineHeight: Float,
        paint: Paint
    ) {
        if (lines.isEmpty()) return
        val totalH = (lines.size - 1) * lineHeight
        val startY = centerY - totalH / 2f + paint.textSize * 0.34f
        lines.forEachIndexed { idx, ln ->
            canvas.drawText(ln, centerX, startY + idx * lineHeight, paint)
        }
    }

    private fun drawCorporateStamp(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        radius: Float,
        item: TransactionItem
    ) {
        val statusColor = if (item.isPaid) COLOR_PAID_TEXT else COLOR_ROYAL_BLUE
        val ringOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
        }
        val ringInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PURPLE
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TINT_INDIGO
            style = Paint.Style.FILL
        }
        canvas.drawCircle(centerX, centerY, radius, fillPaint)
        canvas.drawCircle(centerX, centerY, radius, ringOuter)
        canvas.drawCircle(centerX, centerY, radius - 3.6f, ringInner)
        canvas.drawCircle(centerX, centerY, radius - 13.5f, Paint(ringOuter).apply { strokeWidth = 0.7f })

        // Top arc text: ONECLICK INTERNET BROADBAND SERVICES
        val topText = "ONECLICK INTERNET BROADBAND SERVICES"
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 4.9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        drawCurvedText(canvas, topText, centerX, centerY, radius - 8.2f, -155f, 130f, arcPaint, top = true)

        // Bottom arc text: KALYAN EAST - 421306
        val bottomText = "• KALYAN EAST - 421306 •"
        drawCurvedText(canvas, bottomText, centerX, centerY, radius - 7.5f, 145f, -110f, Paint(arcPaint).apply { color = COLOR_PURPLE; textSize = 4.8f }, top = false)

        // Center Status Badge inside inner circle
        val statusLabel = resolveStampStatusText(item)
        val statusLines = if (statusLabel == "PAID & VERIFIED") listOf("PAID &", "VERIFIED") else wrapTextNoSplit(statusLabel, Paint().apply { textSize = 6.2f }, (radius - 16f) * 2f)
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 6.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        drawCenteredLines(canvas, statusLines, centerX, centerY - 2f, 7.5f, centerPaint)

        canvas.drawText(
            "OFFICIAL",
            centerX,
            centerY + 13.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_SUBTLE
                textSize = 4.3f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )
    }

    private fun drawCurvedText(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        radius: Float,
        startAngleDeg: Float,
        sweepAngleDeg: Float,
        paint: Paint,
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
            canvas.drawText(text[i].toString(), 0f, 1.8f, paint)
            canvas.restore()
        }
    }

    fun generateSummaryPdf(
        context: Context,
        transactions: List<TransactionItem>,
        filterLabel: String
    ): Result<File> {
        return try {
            val document = PdfDocument()
            val rowsPerPage = 24
            val chunks = if (transactions.isEmpty()) listOf(emptyList()) else transactions.chunked(rowsPerPage)

            val bgPaint = Paint().apply { color = COLOR_BG_WHITE; style = Paint.Style.FILL }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                textSize = 13.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 8.6f
            }
            val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                textSize = 8.3f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 8.0f
            }
            val divider = Paint().apply { color = COLOR_BORDER; strokeWidth = 0.75f }
            val tint = Paint().apply { color = COLOR_TINT_INDIGO; style = Paint.Style.FILL }

            val paidTotal = transactions.filter { it.isPaid }.sumOf { it.amount }

            chunks.forEachIndexed { pageIndex, rows ->
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)
                canvas.drawRect(FRAME_PAD, FRAME_PAD, PAGE_WIDTH - FRAME_PAD, PAGE_HEIGHT - FRAME_PAD, divider)
                canvas.drawRect(FRAME_PAD, FRAME_PAD, PAGE_WIDTH - FRAME_PAD, FRAME_PAD + 5f, Paint().apply {
                    shader = LinearGradient(FRAME_PAD, FRAME_PAD, PAGE_WIDTH - FRAME_PAD, FRAME_PAD, COLOR_ROYAL_BLUE, COLOR_PURPLE_BRIGHT, Shader.TileMode.CLAMP)
                })

                drawRoundedLogo(context, canvas, MARGIN, 30f, 32f, 6f)
                val sumTextX = MARGIN + 41f
                canvas.drawText(COMPANY_NAME, sumTextX, 43f, titlePaint)
                canvas.drawText("Collection & Billing Summary ($filterLabel) • Kalyan East - 421306 • +91 7208749934", sumTextX, 56f, subPaint)
                canvas.drawText("Generated: ${dateTimeFormat.format(Date())}  •  Records: ${transactions.size}  •  Paid Total: ${formatInr(paidTotal)}", MARGIN, 72f, subPaint)

                val tTop = 86f
                canvas.drawRect(MARGIN, tTop, PAGE_WIDTH - MARGIN, tTop + 24f, tint)
                canvas.drawLine(MARGIN, tTop, PAGE_WIDTH - MARGIN, tTop, divider)
                canvas.drawLine(MARGIN, tTop + 24f, PAGE_WIDTH - MARGIN, tTop + 24f, divider)
                canvas.drawText("Invoice", MARGIN + 6f, tTop + 15f, thPaint)
                canvas.drawText("Customer", MARGIN + 88f, tTop + 15f, thPaint)
                canvas.drawText("Plan / Service", MARGIN + 195f, tTop + 15f, thPaint)
                canvas.drawText("Mode", MARGIN + 365f, tTop + 15f, thPaint)
                canvas.drawText("Amount", MARGIN + 418f, tTop + 15f, thPaint)
                canvas.drawText("Status", MARGIN + 482f, tTop + 15f, thPaint)
                var y = tTop + 24f

                rows.forEach { t ->
                    canvas.drawText(trimToWidth(t.displayInvoiceNo, cellPaint, 78f), MARGIN + 6f, y + 16f, cellPaint)
                    canvas.drawText(trimToWidth(t.customerName, cellPaint, 102f), MARGIN + 88f, y + 16f, cellPaint)
                    canvas.drawText(trimToWidth(t.planType, cellPaint, 162f), MARGIN + 195f, y + 16f, cellPaint)
                    canvas.drawText(trimToWidth(t.displayGatewayMode, cellPaint, 48f), MARGIN + 365f, y + 16f, cellPaint)
                    canvas.drawText(formatInr(t.amount), MARGIN + 418f, y + 16f, cellPaint)
                    canvas.drawText(t.status.uppercase(Locale.ROOT), MARGIN + 482f, y + 16f, cellPaint)
                    y += 24f
                    canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, divider)
                }

                canvas.drawLine(MARGIN, tTop, MARGIN, y, divider)
                canvas.drawLine(PAGE_WIDTH - MARGIN, tTop, PAGE_WIDTH - MARGIN, y, divider)

                // Footer bar
                val footerTop = PAGE_HEIGHT - FRAME_PAD - 34f
                canvas.drawRect(FRAME_PAD, footerTop, PAGE_WIDTH - FRAME_PAD, PAGE_HEIGHT - FRAME_PAD, Paint().apply {
                    shader = LinearGradient(FRAME_PAD, footerTop, PAGE_WIDTH - FRAME_PAD, PAGE_HEIGHT - FRAME_PAD, COLOR_ROYAL_BLUE, COLOR_PURPLE, Shader.TileMode.CLAMP)
                })
                canvas.drawText(
                    "$COMPANY_FOOTER_LINE1  •  Page ${pageIndex + 1} of ${chunks.size}",
                    PAGE_WIDTH / 2f,
                    footerTop + 20f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = 8.0f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }
                )
                document.finishPage(page)
            }

            val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val file = File(dir, "OneClick_Summary_${filterLabel.replace(" ", "_")}.pdf")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            document.close()
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun downloadPdfToDevice(context: Context, pdfFile: File, displayName: String = pdfFile.name): Result<String> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/OneClickInvoices")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Could not create file in Downloads"))
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(pdfFile).use { input -> input.copyTo(out) }
                }
                Result.success("Saved A4 PDF to Downloads/OneClickInvoices/$displayName")
            } else {
                val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads")
                targetDir.mkdirs()
                val dest = File(targetDir, displayName)
                pdfFile.copyTo(dest, overwrite = true)
                Result.success("Saved A4 PDF: ${dest.name}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun printInvoicePdf(context: Context, item: TransactionItem) {
        val pdfResult = generateInvoicePdf(context, item)
        pdfResult.onFailure {
            Toast.makeText(context, "Print failed: ${it.message}", Toast.LENGTH_SHORT).show()
            return
        }
        val file = pdfResult.getOrNull() ?: return
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            Toast.makeText(context, "Print service unavailable on this device", Toast.LENGTH_SHORT).show()
            return
        }
        val jobName = "OneClick_Invoice_${item.displayInvoiceNo}"
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("${jobName}.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        val printAttrs = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()
        printManager.print(jobName, adapter, printAttrs)
    }

    fun shareInvoiceOnWhatsApp(context: Context, item: TransactionItem) {
        val pdfResult = generateInvoicePdf(context, item)
        pdfResult.onFailure {
            Toast.makeText(context, "Could not generate PDF: ${it.message}", Toast.LENGTH_SHORT).show()
            return
        }
        val file = pdfResult.getOrNull() ?: return
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val caption = buildString {
                appendLine(COMPANY_NAME)
                appendLine("Official Invoice: ${item.displayInvoiceNo}")
                appendLine("Track ID: ${item.displayTrackId}")
                appendLine("Customer: ${item.customerName} (${item.userId})")
                appendLine("Service: ${item.displayDescription}")
                appendLine("Duration: ${item.displayValidity}")
                appendLine("Total Amount: ${formatInr(item.amount)} (No Extra GST)")
                appendLine("Amount in Words: ${amountInWords(item.amount)}")
                appendLine("Gateway Mode: ${item.displayGatewayMode} • Status: ${item.status.uppercase(Locale.ROOT)}")
                appendLine("Bank UTR No.: ${item.displayRefId}")
                append("Kalyan East, Maharashtra - 421306 • Helpline: +91 7208749934")
            }

            val waIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, caption)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setPackage("com.whatsapp")
            }

            try {
                context.startActivity(waIntent)
            } catch (_: Exception) {
                val chooser = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, caption)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(chooser, "Share Invoice PDF"))
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Share error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun trimToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    /**
     * Strictly wraps on whitespace boundaries so English words (e.g. "Ninety Five") are never split mid-word.
     */
    private fun wrapTextNoSplit(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.trim().split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }
}
