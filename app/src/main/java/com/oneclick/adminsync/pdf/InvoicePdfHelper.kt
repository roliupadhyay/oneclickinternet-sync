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
import android.net.Uri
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object InvoicePdfHelper {
    private val pdfIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Strictly Standard A4 Size: 595 x 842 points (210mm x 297mm at 72 DPI)
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 24f

    // Exact colors matched to the OneClick Fiber corporate invoice screenshot
    private val COLOR_BG_WHITE = Color.parseColor("#FFFFFF")
    private val COLOR_NAVY_TITLE = Color.parseColor("#0F2B6B")
    private val COLOR_ROYAL_BLUE = Color.parseColor("#1E3A8A")
    private val COLOR_INK_BLUE = Color.parseColor("#0C3B96")
    private val COLOR_BLUE_MID = Color.parseColor("#2563EB")
    private val COLOR_INDIGO = Color.parseColor("#3730A3")
    private val COLOR_INDIGO_LABEL = Color.parseColor("#312E81")
    private val COLOR_PURPLE_DEEP = Color.parseColor("#3B0764")
    private val COLOR_PURPLE_TITLE = Color.parseColor("#2E1065")
    private val COLOR_PURPLE = Color.parseColor("#5B21B6")
    private val COLOR_PURPLE_BRIGHT = Color.parseColor("#7C3AED")
    private val COLOR_TEXT_DARK = Color.parseColor("#0F172A")
    private val COLOR_TEXT_MUTED = Color.parseColor("#475569")
    private val COLOR_TEXT_SUBTLE = Color.parseColor("#64748B")
    private val COLOR_TINT_HEADER = Color.parseColor("#EBF0FA")
    private val COLOR_TINT_UTR = Color.parseColor("#F1F5FB")
    private val COLOR_CARD_BG = Color.parseColor("#F8FAFC")
    private val COLOR_STAMP_FILL = Color.parseColor("#E8F0FE")
    private val COLOR_BORDER = Color.parseColor("#64748B")
    private val COLOR_BORDER_LIGHT = Color.parseColor("#CBD5E1")
    private val COLOR_PAID_SOLID = Color.parseColor("#048A5B")
    private val COLOR_PAID_TEXT = Color.parseColor("#047857")
    private val COLOR_PENDING_SOLID = Color.parseColor("#D97706")
    private val COLOR_FAILED_SOLID = Color.parseColor("#DC2626")

    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
    private val shortDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.US)

    const val COMPANY_NAME = "ONECLICK INTERNET BROADBAND SERVICES"
    const val COMPANY_ADDRESS = "Kalyan East, Maharashtra - 421306"
    const val COMPANY_FULL_ADDRESS = "ONECLICK INTERNET BROADBAND SERVICES, Kalyan East, Maharashtra - 421306"
    const val COMPANY_EMAIL = "oneclickinternetbroadband@gmail.com"
    const val COMPANY_PHONE = "+91 7208749934"
    const val COMPANY_SUBTITLE =
        "Kalyan East, Maharashtra - 421306 • Support: +91 7208749934"
    const val COMPANY_FOOTER_LINE1 =
        "ONECLICK INTERNET BROADBAND SERVICES, Kalyan East, Maharashtra - 421306 • +91-7208749934"
    const val COMPANY_FOOTER_LINE2 =
        "Web: www.oneclickinternetbroadbandservices.com  •  Email: oneclickinternetbroadband@gmail.com"
    const val COMPANY_URL = "https://oneclickinternetbroadbandservices.com"

    private val indianLocale: Locale = Locale.Builder().setLanguage("en").setRegion("IN").build()

    fun formatInr(amount: Double): String {
        val formatter = NumberFormat.getNumberInstance(indianLocale)
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return "₹${formatter.format(amount)}"
    }

    fun formatPlainAmount(amount: Double): String {
        val formatter = NumberFormat.getNumberInstance(indianLocale)
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return formatter.format(amount)
    }

    fun formatDate(item: TransactionItem): String = try {
        dateTimeFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        dateTimeFormat.format(Date())
    }

    fun formatShortDate(item: TransactionItem): String = try {
        shortDateFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        shortDateFormat.format(Date())
    }

    private val invoiceDateStampFormat = SimpleDateFormat("yyyyMMdd", Locale.US)

    /**
     * Format strictly: OCF-INV-{YYYYMMDD}-{6DigitRandom}
     */
    fun generateCandidateInvoiceNo(date: Date = Date()): String {
        val datePart = invoiceDateStampFormat.format(date)
        val rand6 = (100000..999999).random()
        return "OCF-INV-$datePart-$rand6"
    }

    fun planPrimaryTitle(item: TransactionItem): String {
        val raw = item.planType.ifBlank { item.displayDescription }
        return TransactionItem.sanitizeInvoiceLabel(raw).ifBlank { "Broadband Internet Subscription" }
    }

    fun planSubtitle(item: TransactionItem): String {
        val desc = TransactionItem.sanitizeInvoiceLabel(item.description.trim())
        val primary = planPrimaryTitle(item).trim()
        return if (desc.isNotBlank() && !desc.equals(primary, ignoreCase = true)) {
            desc
        } else {
            when {
                item.isIptvActivation -> "OneClick IPTV Entertainment"
                item.isBooking -> "New FTTH Installation"
                item.isCustomBill || item.isExtraBill || item.collection == "extra_bills" || item.collection == "extra_customer_bills" -> {
                    val cat = TransactionItem.sanitizeInvoiceLabel(item.billCategory)
                    when {
                        cat.isBlank() || cat.equals("Custom Bill", ignoreCase = true) ->
                            "Broadband Internet Subscription"
                        else -> cat
                    }
                }
                else -> "High-Speed Fiber Broadband"
            }
        }
    }

    fun resolveServiceStartDate(item: TransactionItem): String {
        if (item.serviceStartDate.isNotBlank()) {
            return com.oneclick.adminsync.data.model.BroadbandPlanCatalog.formatDisplayDate(item.serviceStartDate)
        }
        return formatShortDate(item)
    }

    fun resolveServiceEndDate(item: TransactionItem): String {
        if (item.serviceEndDate.isNotBlank()) {
            return com.oneclick.adminsync.data.model.BroadbandPlanCatalog.formatDisplayDate(item.serviceEndDate)
        }
        val days = item.inferValidityDays()
        if (days <= 0) {
            return if (item.isBooking || item.isCustomBill || item.isTicket) {
                "One-Time Service"
            } else {
                resolveServiceStartDate(item)
            }
        }
        return try {
            val baseCal = com.oneclick.adminsync.data.model.BroadbandPlanCatalog.parseToCalendar(item.serviceStartDate)
                ?: Calendar.getInstance().apply { time = item.timestamp.toDate() }
            baseCal.add(Calendar.DAY_OF_YEAR, days.coerceAtLeast(1))
            shortDateFormat.format(baseCal.time)
        } catch (_: Exception) {
            "$days Days"
        }
    }

    fun resolveStampStatusText(item: TransactionItem): String {
        if (item.pendingBalance > 0.0) return "BALANCE DUE"
        if (item.isPaid) return "PAID & VERIFIED"
        val s = item.paymentStatus.ifBlank { item.status }.trim().uppercase(Locale.ROOT)
        return when {
            s.contains("PARTIAL") -> "BALANCE DUE"
            s.contains("NOT PROCESSED") || s.contains("NOT_PROCESSED") || s.contains("ABANDON") || s.contains("EXITED") -> "NOT PROCESSED"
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

    suspend fun generateInvoicePdfAsync(context: Context, item: TransactionItem): Result<File> =
        withContext(Dispatchers.IO) {
            generateInvoicePdf(context.applicationContext, item)
        }

    fun generateInvoicePdf(context: Context, item: TransactionItem): Result<File> {
        val document = PdfDocument()
        return try {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = document.startPage(pageInfo)
            drawCorporateA4Invoice(context, page.canvas, item)
            document.finishPage(page)

            val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val safeInv = item.displayInvoiceNo.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(dir, "OneClick_Invoice_${safeInv}.pdf")
            FileOutputStream(file).use { out -> document.writeTo(out) }
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                document.close()
            } catch (_: Exception) {}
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
        val clip = Path().apply { addRoundRect(rect, 7f, 7f, Path.Direction.CW) }
        canvas.clipPath(clip)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(COLOR_PURPLE_DEEP, COLOR_PURPLE, COLOR_BLUE_MID),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, bgPaint)

        // Layered sweeping translucent wave bands matching screenshot
        val waveBack = Path().apply {
            moveTo(rect.left, rect.top + rect.height() * 0.62f)
            cubicTo(
                rect.left + rect.width() * 0.30f, rect.top + rect.height() * 0.28f,
                rect.left + rect.width() * 0.68f, rect.top + rect.height() * 0.90f,
                rect.right, rect.top + rect.height() * 0.44f
            )
            lineTo(rect.right, rect.bottom)
            lineTo(rect.left, rect.bottom)
            close()
        }
        canvas.drawPath(waveBack, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 20
            style = Paint.Style.FILL
        })

        val waveFront = Path().apply {
            moveTo(rect.left, rect.top + rect.height() * 0.80f)
            cubicTo(
                rect.left + rect.width() * 0.36f, rect.top + rect.height() * 0.50f,
                rect.left + rect.width() * 0.72f, rect.top + rect.height() * 1.05f,
                rect.right, rect.top + rect.height() * 0.68f
            )
            lineTo(rect.right, rect.bottom)
            lineTo(rect.left, rect.bottom)
            close()
        }
        canvas.drawPath(waveFront, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 28
            style = Paint.Style.FILL
        })

        val glowArc = Path().apply {
            moveTo(rect.left, rect.top + rect.height() * 0.56f)
            cubicTo(
                rect.left + rect.width() * 0.32f, rect.top + rect.height() * 0.22f,
                rect.left + rect.width() * 0.66f, rect.top + rect.height() * 0.82f,
                rect.right, rect.top + rect.height() * 0.36f
            )
        }
        canvas.drawPath(glowArc, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#BFDBFE")
            alpha = 95
            style = Paint.Style.STROKE
            strokeWidth = 1.0f
        })

        // 5 clean glowing white Wi-Fi icons positioned like the screenshot
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0E7FF")
            style = Paint.Style.FILL
        }
        val icons = listOf(
            Triple(rect.left + rect.width() * 0.16f, rect.top + rect.height() * 0.44f, 8.8f),
            Triple(rect.left + rect.width() * 0.41f, rect.top + rect.height() * 0.24f, 7.6f),
            Triple(rect.left + rect.width() * 0.59f, rect.top + rect.height() * 0.64f, 8.6f),
            Triple(rect.left + rect.width() * 0.81f, rect.top + rect.height() * 0.30f, 8.0f),
            Triple(rect.left + rect.width() * 0.88f, rect.top + rect.height() * 0.72f, 6.2f)
        )
        icons.forEach { (cx, cy, r) ->
            glowPaint.alpha = 48
            canvas.drawCircle(cx, cy + r * 0.08f, r * 1.1f, glowPaint)
            drawWifiIcon(canvas, cx, cy, r, Color.WHITE, 240, (r * 0.16f).coerceAtLeast(1.1f))
        }
        canvas.restoreToCount(saved)
    }

    private fun drawMiddleWifiCard(canvas: Canvas, rect: RectF) {
        val saved = canvas.save()
        val clip = Path().apply { addRoundRect(rect, 9f, 9f, Path.Direction.CW) }
        canvas.clipPath(clip)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(COLOR_ROYAL_BLUE, Color.parseColor("#4338CA"), COLOR_PURPLE_BRIGHT),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, bgPaint)

        // Left concentric rings + white glowing circle with crisp Wi-Fi icon
        val iconCx = rect.left + 52f
        val iconCy = rect.centerY()
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        }
        listOf(30f to 45, 46f to 28, 62f to 16).forEach { (r, a) ->
            ringPaint.alpha = a
            canvas.drawCircle(iconCx, iconCy, r, ringPaint)
        }
        canvas.drawCircle(iconCx, iconCy, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 62
        })
        drawWifiIcon(canvas, iconCx, iconCy, 14.5f, Color.WHITE, 255, 2.5f)

        // Subtle dots
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 150 }
        canvas.drawCircle(rect.left + 16f, rect.top + 18f, 1.5f, dotPaint)
        canvas.drawCircle(rect.left + 84f, rect.bottom - 18f, 1.4f, dotPaint)
        canvas.drawCircle(rect.right - 20f, rect.top + 16f, 1.6f, dotPaint)

        // Right text block: ONECLICK FIBER / Ultra-Fast FTTH & IPTV / 100% Secure Online Pay pill
        val textLeft = rect.left + 98f
        canvas.drawText(
            "ONECLICK FIBER",
            textLeft,
            rect.top + 31f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 10.6f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )
        canvas.drawText(
            "Ultra-Fast FTTH & IPTV",
            textLeft,
            rect.top + 45f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E0E7FF")
                textSize = 8.1f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
        )
        val pillRect = RectF(textLeft, rect.top + 54f, rect.right - 16f, rect.top + 71f)
        canvas.drawRoundRect(pillRect, 8.5f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 46
        })
        canvas.drawText(
            "100% Secure Online Pay",
            pillRect.centerX(),
            pillRect.centerY() + 2.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 7.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )

        canvas.restoreToCount(saved)
    }

    private fun drawGlobeIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INDIGO
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
        }
        canvas.drawCircle(cx, cy, radius, stroke)
        canvas.drawOval(RectF(cx - radius * 0.48f, cy - radius, cx + radius * 0.48f, cy + radius), stroke)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, stroke)
        canvas.drawLine(cx, cy - radius, cx, cy + radius, stroke)
    }

    private fun drawCorporateA4Invoice(context: Context, canvas: Canvas, item: TransactionItem) {
        val contentWidth = PAGE_WIDTH - MARGIN * 2f // 547f
        val contentRight = PAGE_WIDTH - MARGIN // 571f

        // Crisp white full A4 page
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), Paint().apply {
            color = COLOR_BG_WHITE
            style = Paint.Style.FILL
        })

        // Paints
        val headerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_NAVY_TITLE
            textSize = 11.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 8.0f
        }
        val headerLinkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 8.0f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PURPLE_TITLE
            textSize = 11.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.025f
        }
        val boxHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INDIGO_LABEL
            textSize = 8.9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.02f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SUBTLE
            textSize = 8.2f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.2f
        }
        val valueBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valueBlueBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 8.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val tintFill = Paint().apply { color = COLOR_TINT_HEADER; style = Paint.Style.FILL }

        // =========================================================================
        // 1. TOP CORPORATE HEADER & WAVE BANNER
        // =========================================================================
        val bannerRect = RectF(contentRight - 180f, 24f, contentRight, 86f)
        drawHeaderWaveBanner(canvas, bannerRect)

        val logoSize = 50f
        val logoTop = 30f
        drawRoundedLogo(context, canvas, MARGIN, logoTop, logoSize, 9f)

        val textX = MARGIN + logoSize + 11f
        val leftMaxTextWidth = (bannerRect.left - 10f) - textX
        canvas.drawText(trimToWidth(COMPANY_NAME, headerTitlePaint, leftMaxTextWidth), textX, 42f, headerTitlePaint)
        canvas.drawText(trimToWidth(COMPANY_SUBTITLE, headerSubPaint, leftMaxTextWidth), textX, 55f, headerSubPaint)
        canvas.drawText(
            trimToWidth("Email: $COMPANY_EMAIL", headerLinkPaint, leftMaxTextWidth),
            textX,
            67f,
            headerLinkPaint
        )
        canvas.drawText(
            trimToWidth("Web: oneclickinternetbroadbandservices.com", headerLinkPaint, leftMaxTextWidth),
            textX,
            79f,
            headerLinkPaint
        )

        // Subtle divider below header
        val headerDivY = 96f
        canvas.drawLine(MARGIN, headerDivY, contentRight, headerDivY, Paint().apply {
            color = COLOR_BORDER_LIGHT
            strokeWidth = 0.9f
        })

        // =========================================================================
        // 2. TITLE ROW + SOLID STATUS PILL
        // =========================================================================
        canvas.drawText("BROADBAND TAX INVOICE / PAYMENT RECEIPT", PAGE_WIDTH / 2f, 118.5f, docTitlePaint)

        val isPartialDue = item.pendingBalance > 0.0 || item.status.equals("Partial", ignoreCase = true)
        val statusText = when {
            isPartialDue -> "PARTIAL / BALANCE DUE"
            item.isPaid -> "PAID"
            else -> item.status.uppercase(Locale.ROOT)
        }
        val isFailed = statusText.contains("FAIL") || statusText.contains("CANCEL")
        val solidBg = when {
            item.isPaid && !isPartialDue -> COLOR_PAID_SOLID
            isFailed -> COLOR_FAILED_SOLID
            else -> COLOR_PENDING_SOLID
        }
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val statusW = (pillTextPaint.measureText(statusText) + 22f).coerceAtLeast(52f)
        val statusRect = RectF(contentRight - statusW, 105f, contentRight, 122f)
        canvas.drawRoundRect(statusRect, 8.5f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = solidBg })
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
            val testRect = RectF(MARGIN, 105f, MARGIN + testW, 122f)
            canvas.drawRoundRect(testRect, 8.5f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TINT_HEADER })
            canvas.drawRoundRect(testRect, 8.5f, 8.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            })
            canvas.drawText(testText, testRect.centerX(), testRect.centerY() + 2.5f, testPaint)
        }

        // =========================================================================
        // 3. STRUCTURED 2-COLUMN BORDERED GRID (EXACT SCREENSHOT LAYOUT)
        // =========================================================================
        val gridTop = 128f
        val leftColW = contentWidth * 0.50f
        val midX = MARGIN + leftColW
        val rightColW = contentRight - midX
        val cellPad = 9f

        val natureOfService = when {
            item.isIptvActivation -> "IPTV Entertainment Services"
            item.isCustomBill || item.isExtraBill || item.collection == "extra_bills" || item.collection == "extra_customer_bills" ->
                "Broadband Internet Subscription"
            else -> "Broadband Internet / IPTV Services"
        }
        val leftPairs = listOf(
            Triple("Nature of Service", natureOfService, valueBoldPaint),
            Triple("Invoice Number", item.displayInvoiceNo, valueBlueBoldPaint),
            Triple("Invoice Date", formatShortDate(item), valuePaint),
            Triple("Customer User ID", item.userId.ifBlank { "-" }, valueBoldPaint),
            Triple("Track ID", item.displayTrackId, valuePaint),
            Triple("Bank UTR No.", item.displayRefId, valueBlueBoldPaint),
            Triple("Gateway Mode", item.displayGatewayMode, valueBoldPaint)
        )

        val labelColW = 86f
        val valMaxWLeft = leftColW - cellPad * 2f - labelColW - 8f
        val leftRowLines = leftPairs.map { (label, value, p) ->
            Triple(label, wrapTextNoSplit(value, p, valMaxWLeft).take(2), p)
        }

        val rightValMaxW = rightColW - cellPad * 2f - 78f
        val addrText = item.displayAddressWithoutPin
        val addrLines = wrapTextNoSplit(addrText, valueBoldPaint, rightValMaxW).take(3)
        val billedNeeded = 20f + 12f + 14.5f + (addrLines.size.coerceAtLeast(1) * 11f + 4f) + 14.5f + 14.5f + 14.5f + 15f + 8f
        val deliveredNeeded = 20f + 12f + 14.5f + (addrLines.size.coerceAtLeast(1) * 11f + 4f) + 14.5f + 14.5f + 14.5f + 8f
        val leftNeeded = 16f + leftRowLines.sumOf { (_, lns, _) -> (lns.size * 11 + 6) }.toFloat() + 56f

        val hasRouter = item.hasSuppliedRouter
        val gridHeight = maxOf(billedNeeded + deliveredNeeded, leftNeeded, 224f)
            .coerceAtMost(if (hasRouter) 246f else 262f)
        val gridBottom = gridTop + gridHeight
        val rightSplitY = gridTop + (gridHeight * (billedNeeded / (billedNeeded + deliveredNeeded))).coerceIn(112f, gridHeight - 100f)

        canvas.drawRect(MARGIN, gridTop, contentRight, gridBottom, Paint().apply { color = COLOR_BG_WHITE })
        canvas.drawRect(midX, gridTop, contentRight, gridTop + 20f, tintFill)
        canvas.drawRect(midX, rightSplitY, contentRight, rightSplitY + 20f, tintFill)

        // Draw left column rows (with subtle tinted highlight band on Bank UTR No.)
        var ly = gridTop + 17f
        leftRowLines.forEachIndexed { idx, (label, lines, vPaint) ->
            val rowH = lines.size.coerceAtLeast(1) * 11f + 6.5f
            if (idx == 5) {
                canvas.drawRect(
                    MARGIN + 1f,
                    ly - 10.5f,
                    midX - 1f,
                    ly - 10.5f + rowH,
                    Paint().apply { color = COLOR_TINT_UTR }
                )
            }
            canvas.drawText(label, MARGIN + cellPad, ly, labelPaint)
            canvas.drawText(":", MARGIN + cellPad + labelColW, ly, labelPaint)
            var lineY = ly
            lines.forEach { ln ->
                canvas.drawText(trimToWidth(ln, vPaint, valMaxWLeft), MARGIN + cellPad + labelColW + 7f, lineY, vPaint)
                lineY += 11f
            }
            ly += rowH
        }

        // Bottom Service Start / End dates pinned cleanly near bottom of left box
        val serviceBlockTop = gridBottom - 40f
        canvas.drawLine(MARGIN + cellPad, serviceBlockTop - 8f, midX - cellPad, serviceBlockTop - 8f, Paint().apply {
            color = COLOR_BORDER_LIGHT
            strokeWidth = 0.8f
        })
        canvas.drawText("Activation Date", MARGIN + cellPad, serviceBlockTop + 6f, labelPaint)
        canvas.drawText(":", MARGIN + cellPad + labelColW, serviceBlockTop + 6f, labelPaint)
        canvas.drawText(resolveServiceStartDate(item), MARGIN + cellPad + labelColW + 7f, serviceBlockTop + 6f, valueBlueBoldPaint)

        canvas.drawText("Expiry Date", MARGIN + cellPad, serviceBlockTop + 23f, labelPaint)
        canvas.drawText(":", MARGIN + cellPad + labelColW, serviceBlockTop + 23f, labelPaint)
        canvas.drawText(resolveServiceEndDate(item), MARGIN + cellPad + labelColW + 7f, serviceBlockTop + 23f, valueBlueBoldPaint)

        // Right Top Box: BILLED TO
        canvas.drawText("BILLED TO", midX + cellPad, gridTop + 13.5f, boxHeaderPaint)
        var ry = gridTop + 34f
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Customer Name", item.customerName.ifBlank { "OneClick Subscriber" }, rightValMaxW, labelPaint, valueBoldPaint)
        ry = drawInlineKvMultiRow(canvas, midX + cellPad, ry, "Address", addrLines, labelPaint, valueBoldPaint)
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Pin Code", item.displayPinCode, rightValMaxW, labelPaint, valueBoldPaint)
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Mobile Number", item.mobileNumber.ifBlank { "-" }, rightValMaxW, labelPaint, valueBoldPaint)
        ry = drawInlineKvRow(canvas, midX + cellPad, ry, "Email", item.customerEmail.ifBlank { "Not Provided" }, rightValMaxW, labelPaint, valueBoldPaint)
        drawInlineKvRow(
            canvas,
            midX + cellPad,
            ry,
            "Provider",
            "OneClick Internet Broadband Services",
            rightValMaxW,
            labelPaint,
            valueBlueBoldPaint
        )

        // Right Bottom Box: INSTALLED / DELIVERED AT
        canvas.drawText("INSTALLED / DELIVERED AT", midX + cellPad, rightSplitY + 13.5f, boxHeaderPaint)
        var dy = rightSplitY + 34f
        dy = drawInlineKvRow(canvas, midX + cellPad, dy, "Customer Name", item.customerName.ifBlank { "OneClick Subscriber" }, rightValMaxW, labelPaint, valueBoldPaint)
        dy = drawInlineKvMultiRow(canvas, midX + cellPad, dy, "Address", addrLines, labelPaint, valueBoldPaint)
        dy = drawInlineKvRow(canvas, midX + cellPad, dy, "Pin Code", item.displayPinCode, rightValMaxW, labelPaint, valueBoldPaint)
        dy = drawInlineKvRow(canvas, midX + cellPad, dy, "Place of Supply", "Maharashtra", rightValMaxW, labelPaint, valueBoldPaint)
        drawInlineKvRow(canvas, midX + cellPad, dy, "Contact Number", item.mobileNumber.ifBlank { "+91 7208749934" }, rightValMaxW, labelPaint, valueBoldPaint)

        // Borders of 2-column grid
        canvas.drawRect(MARGIN, gridTop, contentRight, gridBottom, borderPaint)
        canvas.drawLine(midX, gridTop, midX, gridBottom, borderPaint)
        canvas.drawLine(midX, gridTop + 20f, contentRight, gridTop + 20f, borderPaint)
        canvas.drawLine(midX, rightSplitY, contentRight, rightSplitY, borderPaint)
        canvas.drawLine(midX, rightSplitY + 20f, contentRight, rightSplitY + 20f, borderPaint)

        // =========================================================================
        // 4. MIDDLE PAYMENT STRIP (ONECLICK FIBER CARD + WHITE BORDERED PILLS)
        // =========================================================================
        val sectionSpacing = if (hasRouter) 11f else 16f
        val stripTop = gridBottom + sectionSpacing
        val stripHeight = 84f
        val cardWidth = 214f
        val cardRect = RectF(MARGIN, stripTop, MARGIN + cardWidth, stripTop + stripHeight)
        drawMiddleWifiCard(canvas, cardRect)

        val payLeft = cardRect.right + 14f
        val payWidth = contentRight - payLeft
        canvas.drawText(
            "Accepted Online Payment Options:",
            payLeft,
            stripTop + 14f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 9.0f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )

        val pillGap = 7f
        val w1 = 88f
        val w2 = 136f
        val w3 = payWidth - w1 - w2 - pillGap * 2f
        val pillTop = stripTop + 23f
        val pillBottom = pillTop + 28f
        val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INDIGO
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val pillFillWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BG_WHITE
            style = Paint.Style.FILL
        }
        val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INDIGO_LABEL
            textSize = 8.1f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        listOf(
            Triple(payLeft, w1, "UPI / QR Code"),
            Triple(payLeft + w1 + pillGap, w2, "RuPay / Debit & Credit Card"),
            Triple(payLeft + w1 + pillGap + w2 + pillGap, w3, "Net Banking")
        ).forEach { (px, pw, label) ->
            val r = RectF(px, pillTop, px + pw, pillBottom)
            canvas.drawRoundRect(r, 4f, 4f, pillFillWhite)
            canvas.drawRoundRect(r, 4f, 4f, pillBorder)
            canvas.drawText(label, r.centerX(), r.centerY() + 2.8f, pillText)
        }

        canvas.drawText(
            "Pay, renew or download official receipts anytime online via:",
            payLeft,
            pillBottom + 16f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT_MUTED; textSize = 8.0f }
        )
        drawGlobeIcon(canvas, payLeft + 7f, pillBottom + 31f, 6.2f)
        canvas.drawText(
            COMPANY_URL,
            payLeft + 18f,
            pillBottom + 34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                textSize = 8.9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )

        // =========================================================================
        // 5. BORDERED 7-COLUMN ITEM TABLE (FULL BLUE-PURPLE GRADIENT HEADER!)
        // =========================================================================
        val tableTop = stripTop + stripHeight + sectionSpacing
        val colWidths = floatArrayOf(68f, 144f, 58f, 64f, 56f, 84f, 73f) // Sum = 547f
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
            listOf("Tax / GST"),
            listOf("Total Amount", "(₹)")
        )
        val thHeight = 32f
        canvas.drawRect(
            MARGIN, tableTop, contentRight, tableTop + thHeight,
            Paint().apply {
                shader = LinearGradient(
                    MARGIN, tableTop, contentRight, tableTop,
                    intArrayOf(COLOR_ROYAL_BLUE, COLOR_INDIGO, COLOR_PURPLE),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )

        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.0f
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

        // Subtle translucent white header vertical separators
        val headSepPaint = Paint().apply {
            color = Color.WHITE
            alpha = 65
            strokeWidth = 0.7f
        }
        for (i in 1 until colStarts.size) {
            canvas.drawLine(colStarts[i], tableTop, colStarts[i], tableTop + thHeight, headSepPaint)
        }

        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.2f
            textAlign = Paint.Align.CENTER
        }
        val cellBoldLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val cellSubLeft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 7.7f
            textAlign = Paint.Align.LEFT
        }

        val primaryPlanLines = wrapTextNoSplit(planPrimaryTitle(item), cellBoldLeft, colWidths[1] - 12f).take(3)
        val subPlanLines = wrapTextNoSplit(planSubtitle(item), cellSubLeft, colWidths[1] - 12f).take(2)
        val serviceLines = wrapTextNoSplit(item.displayServiceType, cellPaint, colWidths[0] - 8f).take(2)
        val durLines = wrapTextNoSplit(item.displayValidity, cellPaint, colWidths[2] - 8f).take(2)
        val planTotalLines = primaryPlanLines.size + subPlanLines.size
        val dataRowHeight = maxOf(52f, 20f + maxOf(planTotalLines, serviceLines.size, durLines.size) * 11.5f)
        val tableBodyTop = tableTop + thHeight
        val tableBottom = tableBodyTop + dataRowHeight
        val rowMidY = tableBodyTop + dataRowHeight / 2f

        // Col 0: Type of Service
        drawCenteredLines(canvas, serviceLines, colStarts[0] + colWidths[0] / 2f, rowMidY, 11f, cellPaint)
        // Col 1: Two-line Plan Name + Subtitle
        val totalBlockH = (primaryPlanLines.size * 11.5f) + (subPlanLines.size * 10.5f)
        var py = rowMidY - totalBlockH / 2f + 8.5f
        primaryPlanLines.forEach { ln ->
            canvas.drawText(ln, colStarts[1] + 6f, py, cellBoldLeft)
            py += 11.5f
        }
        subPlanLines.forEach { ln ->
            canvas.drawText(ln, colStarts[1] + 6f, py, cellSubLeft)
            py += 10.5f
        }
        // Col 2: Duration
        drawCenteredLines(canvas, durLines, colStarts[2] + colWidths[2] / 2f, rowMidY, 11f, cellPaint)
        // Col 3: Plan Rate (₹)
        canvas.drawText(formatPlainAmount(item.displayPlanRate), colStarts[3] + colWidths[3] / 2f, rowMidY + 3f, cellPaint)
        // Col 4: Discount (₹)
        canvas.drawText(formatPlainAmount(item.discountAmount.coerceAtLeast(0.0)), colStarts[4] + colWidths[4] / 2f, rowMidY + 3f, cellPaint)
        // Col 5: Tax / GST (Nil 0% / ₹0.00)
        canvas.drawText(
            "Nil (0%)",
            colStarts[5] + colWidths[5] / 2f,
            rowMidY - 2f,
            Paint(cellPaint).apply { color = COLOR_PAID_TEXT; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 8.0f }
        )
        canvas.drawText(
            "₹0.00",
            colStarts[5] + colWidths[5] / 2f,
            rowMidY + 9.5f,
            Paint(cellPaint).apply { color = COLOR_TEXT_MUTED; textSize = 7.9f }
        )
        // Col 6: Total Amount (₹)
        canvas.drawText(
            formatPlainAmount(item.amount),
            colStarts[6] + colWidths[6] / 2f,
            rowMidY + 3f,
            Paint(cellPaint).apply { color = COLOR_TEXT_DARK; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 8.8f }
        )

        // Outer + body borders
        canvas.drawRect(MARGIN, tableTop, contentRight, tableBottom, borderPaint)
        canvas.drawLine(MARGIN, tableBodyTop, contentRight, tableBodyTop, borderPaint)
        for (i in 1 until colStarts.size) {
            canvas.drawLine(colStarts[i], tableBodyTop, colStarts[i], tableBottom, borderPaint)
        }

        // =========================================================================
        // 5B. ROUTER / HARDWARE SUPPLY STRIP (WHEN FIBER OR COPPER ROUTER SELECTED)
        // =========================================================================
        val summaryTop: Float
        if (hasRouter) {
            val routerTop = tableBottom + 9f
            val routerHeight = 32f
            val routerBottom = routerTop + routerHeight
            val routerRect = RectF(MARGIN, routerTop, contentRight, routerBottom)
            canvas.drawRoundRect(
                routerRect,
                5f,
                5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#EEF2FF")
                    style = Paint.Style.FILL
                }
            )
            canvas.drawRoundRect(
                routerRect,
                5f,
                5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COLOR_INDIGO
                    style = Paint.Style.STROKE
                    strokeWidth = 0.85f
                }
            )

            val catLabel = item.displayRouterCategory
            val isFiber = catLabel.contains("Fiber", ignoreCase = true)
            val badgeText = catLabel.uppercase(Locale.ROOT)
            val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 6.9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val badgeW = (badgeTextPaint.measureText(badgeText) + 14f).coerceAtLeast(86f)
            val badgeRect = RectF(MARGIN + 8f, routerTop + 5f, MARGIN + 8f + badgeW, routerTop + 17.5f)
            canvas.drawRoundRect(
                badgeRect,
                3.5f,
                3.5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isFiber) COLOR_ROYAL_BLUE else COLOR_PURPLE
                }
            )
            canvas.drawText(badgeText, badgeRect.centerX(), badgeRect.centerY() + 2.4f, badgeTextPaint)

            val modelStartX = badgeRect.right + 8f
            val modelLabel = "Router / Device: "
            val modelLabelW = labelPaint.measureText(modelLabel)
            canvas.drawText(modelLabel, modelStartX, routerTop + 13.8f, labelPaint)
            canvas.drawText(
                trimToWidth(
                    item.displayRouterModel,
                    valueBoldPaint,
                    (contentRight - 10f) - (modelStartX + modelLabelW)
                ),
                modelStartX + modelLabelW,
                routerTop + 13.8f,
                valueBoldPaint
            )

            val leftCategoryText = "Category: $catLabel"
            val rightSupplierText = item.displayRouterSupplier
            val supPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ROYAL_BLUE
                textSize = 7.8f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(
                leftCategoryText,
                MARGIN + 9f,
                routerTop + 26.8f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COLOR_INDIGO_LABEL
                    textSize = 7.7f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
            )
            canvas.drawText(
                trimToWidth(rightSupplierText, supPaint, contentWidth - 150f),
                contentRight - 9f,
                routerTop + 26.8f,
                supPaint
            )

            summaryTop = routerBottom + 10f
        } else {
            summaryTop = tableBottom + 16f
        }

        // =========================================================================
        // 6. BOTTOM SUMMARY SECTION (2-COLUMN MATCHING SCREENSHOT EXACTLY!)
        // =========================================================================
        val leftHalfW = contentWidth * 0.56f // ~306f
        val sectionGap = 10f
        val rightCardLeft = MARGIN + leftHalfW + sectionGap
        val rightCardW = contentRight - rightCardLeft // ~231f

        val figW = leftHalfW * 0.36f
        val boxGap = 8f
        val wordsW = leftHalfW - figW - boxGap

        val wordsText = amountInWords(item.amount)
        val wordsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val wordsLines = wrapTextNoSplit(wordsText, wordsPaint, wordsW - 14f)
        val topHeaderH = 26f
        val topBodyH = maxOf(44f, 18f + wordsLines.size * 12f)
        val topBoxBottom = summaryTop + topHeaderH + topBodyH

        // Figures Box
        val figRect = RectF(MARGIN, summaryTop, MARGIN + figW, topBoxBottom)
        canvas.drawRect(figRect, Paint().apply { color = COLOR_BG_WHITE })
        canvas.drawRect(figRect.left, figRect.top, figRect.right, figRect.top + topHeaderH, tintFill)
        canvas.drawRect(figRect, borderPaint)
        canvas.drawLine(figRect.left, figRect.top + topHeaderH, figRect.right, figRect.top + topHeaderH, borderPaint)
        val sumHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 7.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        drawCenteredLines(canvas, listOf("Total Invoice Value", "(In Figures)"), figRect.centerX(), figRect.top + topHeaderH / 2f, 9.6f, sumHeadPaint)
        val figText = formatInr(item.amount)
        val figPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_PURPLE_TITLE
            textSize = 13.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        while (figPaint.textSize > 9.5f && figPaint.measureText(figText) > figRect.width() - 10f) {
            figPaint.textSize -= 0.5f
        }
        canvas.drawText(figText, figRect.centerX(), figRect.top + topHeaderH + topBodyH / 2f + figPaint.textSize * 0.35f, figPaint)

        // Words Box (strictly zero word splitting!)
        val wordsRect = RectF(figRect.right + boxGap, summaryTop, MARGIN + leftHalfW, topBoxBottom)
        canvas.drawRect(wordsRect, Paint().apply { color = COLOR_BG_WHITE })
        canvas.drawRect(wordsRect.left, wordsRect.top, wordsRect.right, wordsRect.top + topHeaderH, tintFill)
        canvas.drawRect(wordsRect, borderPaint)
        canvas.drawLine(wordsRect.left, wordsRect.top + topHeaderH, wordsRect.right, wordsRect.top + topHeaderH, borderPaint)
        drawCenteredLines(canvas, listOf("Total Invoice Value", "(In Words)"), wordsRect.centerX(), wordsRect.top + topHeaderH / 2f, 9.6f, sumHeadPaint)
        drawCenteredLines(canvas, wordsLines, wordsRect.centerX(), wordsRect.top + topHeaderH + topBodyH / 2f, 12f, wordsPaint)

        // Payment Status Strip right underneath Figures & Words
        val payStatusGap = if (hasRouter) 8f else 10f
        val payStatusTop = topBoxBottom + payStatusGap
        val payStatusH = 34f
        val payStatusRect = RectF(MARGIN, payStatusTop, MARGIN + leftHalfW, payStatusTop + payStatusH)
        canvas.drawRoundRect(payStatusRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD_BG })
        canvas.drawRoundRect(payStatusRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        })
        val statusHeadline = when {
            item.pendingBalance > 0.0 -> {
                val paidVal = if (item.paidAmount >= 0.0) item.paidAmount else (item.amount - item.pendingBalance).coerceAtLeast(0.0)
                val dueSuffix = if (item.promiseDate.isNotBlank()) " • Due: ${item.promiseDate}" else ""
                "Paid: ${formatInr(paidVal)} • Balance Due: ${formatInr(item.pendingBalance)}$dueSuffix"
            }
            item.isPaid -> "Payment Status: PAID  •  Final All-Inclusive Broadband Tariff"
            else -> "Payment Status: ${item.status.uppercase(Locale.ROOT)}  •  Final All-Inclusive Broadband Tariff"
        }
        canvas.drawText(
            trimToWidth(statusHeadline, valueBlueBoldPaint, leftHalfW - 18f),
            payStatusRect.left + 9f,
            payStatusRect.top + 13.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (item.pendingBalance > 0.0) COLOR_PENDING_SOLID else COLOR_PURPLE_TITLE
                textSize = 7.9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        )
        val extraMonthsLabel = if (item.baseMonths > 0 || item.extraFreeMonths > 0) {
            val totalM = item.baseMonths + item.extraFreeMonths
            "  •  Validity: ${item.baseMonths}M + ${item.extraFreeMonths}M Free (${totalM}M)"
        } else {
            ""
        }
        canvas.drawText(
            trimToWidth("Bank UTR: ${item.displayRefId}  •  Mode: ${item.displayGatewayMode}$extraMonthsLabel", labelPaint, leftHalfW - 18f),
            payStatusRect.left + 9f,
            payStatusRect.top + 25.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 7.2f
            }
        )

        // Unified Right Signatory & Stamp Card (Matches screenshot EXACTLY!)
        val cardBottom = payStatusRect.bottom
        val sigCardRect = RectF(rightCardLeft, summaryTop, contentRight, cardBottom)
        canvas.drawRoundRect(sigCardRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_BG_WHITE })
        canvas.drawRoundRect(sigCardRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        })

        // Stamp on right side inside card
        val stampRadius = 33f
        val stampCx = sigCardRect.right - 14f - stampRadius
        val stampCy = sigCardRect.top + 10f + stampRadius
        drawCorporateStamp(canvas, stampCx, stampCy, stampRadius, item)

        // Bold royal-blue cursive "Roshan" signature on left side inside card
        val sigBounds = RectF(
            sigCardRect.left + 10f,
            sigCardRect.top + 14f,
            stampCx - stampRadius - 6f,
            sigCardRect.bottom - 38f
        )
        drawRoshanSignature(canvas, sigBounds)

        // Horizontal line below signature + stamp
        val lineY = sigCardRect.bottom - 31f
        canvas.drawLine(sigCardRect.left + 12f, lineY, sigCardRect.right - 12f, lineY, Paint().apply {
            color = COLOR_BORDER
            strokeWidth = 0.85f
        })
        canvas.drawText(
            "Authorised Signatory",
            sigCardRect.centerX(),
            lineY + 12.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 8.4f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )
        canvas.drawText(
            "OneClick Internet Broadband Services",
            sigCardRect.centerX(),
            lineY + 23f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 6.9f
                textAlign = Paint.Align.CENTER
            }
        )

        // =========================================================================
        // 7. BOTTOM FULL-WIDTH DEEP BLUE-PURPLE FOOTER BAR
        // =========================================================================
        val footerHeight = 46f
        val footerTop = PAGE_HEIGHT - footerHeight
        canvas.drawText(
            "This is a computer-generated official invoice / payment receipt from OneClick Internet Broadband Services.",
            PAGE_WIDTH / 2f,
            footerTop - 12f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 7.9f
                textAlign = Paint.Align.CENTER
            }
        )
        canvas.drawRect(
            0f,
            footerTop,
            PAGE_WIDTH.toFloat(),
            PAGE_HEIGHT.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, footerTop, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(),
                    intArrayOf(COLOR_ROYAL_BLUE, COLOR_INDIGO, COLOR_PURPLE),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
        )
        canvas.drawText(
            COMPANY_FOOTER_LINE1,
            PAGE_WIDTH / 2f,
            footerTop + 19f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 7.7f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
        )
        canvas.drawText(
            COMPANY_FOOTER_LINE2,
            PAGE_WIDTH / 2f,
            footerTop + 33f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E0E7FF")
                textSize = 7.6f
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
        return y + 14.2f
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

    /**
     * Exact bold royal-blue cursive "Roshan" signature matching the OneClick Fiber invoice screenshot.
     */
    private fun drawRoshanSignature(canvas: Canvas, bounds: RectF) {
        val w = bounds.width()
        val h = bounds.height()
        val ox = bounds.left
        val oy = bounds.top

        val heavyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_BLUE
            style = Paint.Style.STROKE
            strokeWidth = (h * 0.068f).coerceIn(1.5f, 2.7f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val medPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK_BLUE
            style = Paint.Style.STROKE
            strokeWidth = (h * 0.052f).coerceIn(1.1f, 2.1f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        // Bold top crossbar of "R"
        val rTop = Path().apply {
            moveTo(ox + w * 0.06f, oy + h * 0.38f)
            cubicTo(ox + w * 0.16f, oy + h * 0.30f, ox + w * 0.28f, oy + h * 0.22f, ox + w * 0.36f, oy + h * 0.24f)
        }
        canvas.drawPath(rTop, heavyPaint)

        // Downward stem of "R"
        val rStem = Path().apply {
            moveTo(ox + w * 0.18f, oy + h * 0.32f)
            cubicTo(ox + w * 0.14f, oy + h * 0.46f, ox + w * 0.11f, oy + h * 0.60f, ox + w * 0.09f, oy + h * 0.72f)
        }
        canvas.drawPath(rStem, heavyPaint)

        // Loop of "R" flowing into cursive "oshan"
        val body = Path().apply {
            moveTo(ox + w * 0.16f, oy + h * 0.31f)
            cubicTo(ox + w * 0.28f, oy + h * 0.21f, ox + w * 0.39f, oy + h * 0.23f, ox + w * 0.34f, oy + h * 0.37f)
            cubicTo(ox + w * 0.30f, oy + h * 0.47f, ox + w * 0.20f, oy + h * 0.50f, ox + w * 0.18f, oy + h * 0.53f)
            cubicTo(ox + w * 0.26f, oy + h * 0.56f, ox + w * 0.29f, oy + h * 0.65f, ox + w * 0.34f, oy + h * 0.62f)
            // "o"
            cubicTo(ox + w * 0.39f, oy + h * 0.59f, ox + w * 0.41f, oy + h * 0.50f, ox + w * 0.36f, oy + h * 0.51f)
            cubicTo(ox + w * 0.31f, oy + h * 0.52f, ox + w * 0.32f, oy + h * 0.62f, ox + w * 0.38f, oy + h * 0.61f)
            // "s"
            cubicTo(ox + w * 0.43f, oy + h * 0.60f, ox + w * 0.44f, oy + h * 0.49f, ox + w * 0.47f, oy + h * 0.51f)
            cubicTo(ox + w * 0.50f, oy + h * 0.54f, ox + w * 0.45f, oy + h * 0.62f, ox + w * 0.49f, oy + h * 0.59f)
            // "h"
            cubicTo(ox + w * 0.54f, oy + h * 0.55f, ox + w * 0.58f, oy + h * 0.32f, ox + w * 0.59f, oy + h * 0.40f)
            cubicTo(ox + w * 0.59f, oy + h * 0.48f, ox + w * 0.54f, oy + h * 0.60f, ox + w * 0.56f, oy + h * 0.59f)
            cubicTo(ox + w * 0.59f, oy + h * 0.57f, ox + w * 0.62f, oy + h * 0.50f, ox + w * 0.65f, oy + h * 0.56f)
            // "a"/"n" sweeping tail
            cubicTo(ox + w * 0.67f, oy + h * 0.61f, ox + w * 0.71f, oy + h * 0.52f, ox + w * 0.75f, oy + h * 0.56f)
            cubicTo(ox + w * 0.79f, oy + h * 0.60f, ox + w * 0.85f, oy + h * 0.51f, ox + w * 0.94f, oy + h * 0.49f)
        }
        canvas.drawPath(body, medPaint)

        // Signature sweeping upward underline flourish
        val underline = Path().apply {
            moveTo(ox + w * 0.04f, oy + h * 0.79f)
            cubicTo(ox + w * 0.30f, oy + h * 0.69f, ox + w * 0.60f, oy + h * 0.60f, ox + w * 0.91f, oy + h * 0.51f)
        }
        canvas.drawPath(underline, heavyPaint)

        // Confident angled tick on right end of underline
        val endTick = Path().apply {
            moveTo(ox + w * 0.86f, oy + h * 0.50f)
            lineTo(ox + w * 0.96f, oy + h * 0.57f)
        }
        canvas.drawPath(endTick, Paint(heavyPaint).apply { strokeWidth = heavyPaint.strokeWidth * 0.85f })
    }

    private fun drawCorporateStamp(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        radius: Float,
        item: TransactionItem
    ) {
        val statusColor = if (item.isPaid) COLOR_ROYAL_BLUE else COLOR_PURPLE_TITLE
        val ringOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            style = Paint.Style.STROKE
            strokeWidth = 1.9f
        }
        val ringThin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            style = Paint.Style.STROKE
            strokeWidth = 0.85f
        }
        val fillOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_STAMP_FILL
            style = Paint.Style.FILL
        }
        val fillInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5F8FF")
            style = Paint.Style.FILL
        }
        canvas.drawCircle(centerX, centerY, radius, fillOuter)
        canvas.drawCircle(centerX, centerY, radius, ringOuter)
        canvas.drawCircle(centerX, centerY, radius - 2.8f, ringThin)
        canvas.drawCircle(centerX, centerY, radius - 11.8f, fillInner)
        canvas.drawCircle(centerX, centerY, radius - 11.8f, ringThin)

        // Top arc text: ONECLICK INTERNET BROADBAND SERVICES
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ROYAL_BLUE
            textSize = 4.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        drawCurvedText(
            canvas,
            "ONECLICK INTERNET BROADBAND SERVICES",
            centerX,
            centerY,
            radius - 7.1f,
            -162f,
            144f,
            arcPaint,
            top = true
        )

        // Bottom arc text: • KALYAN EAST - 421306 •
        drawCurvedText(
            canvas,
            "• KALYAN EAST - 421306 •",
            centerX,
            centerY,
            radius - 7.0f,
            146f,
            -112f,
            Paint(arcPaint).apply { textSize = 4.6f },
            top = false
        )

        // Horizontal divider bars framing centered status label (exact match to screenshot)
        val innerR = radius - 11.8f
        val barHalfW = innerR * 0.84f
        canvas.drawLine(centerX - barHalfW, centerY - 6.5f, centerX + barHalfW, centerY - 6.5f, ringThin)
        canvas.drawLine(centerX - barHalfW, centerY + 6.5f, centerX + barHalfW, centerY + 6.5f, ringThin)

        val statusLabel = resolveStampStatusText(item)
        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = statusColor
            textSize = 5.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        while (centerPaint.textSize > 4.0f && centerPaint.measureText(statusLabel) > barHalfW * 1.92f) {
            centerPaint.textSize -= 0.25f
        }
        canvas.drawText(statusLabel, centerX, centerY + centerPaint.textSize * 0.35f, centerPaint)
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
            canvas.drawText(text[i].toString(), 0f, 1.6f, paint)
            canvas.restore()
        }
    }

    suspend fun generateSummaryPdfAsync(
        context: Context,
        transactions: List<TransactionItem>,
        filterLabel: String
    ): Result<File> = withContext(Dispatchers.IO) {
        generateSummaryPdf(context.applicationContext, transactions, filterLabel)
    }

    suspend fun downloadPdfToDeviceAsync(
        context: Context,
        pdfFile: File,
        displayName: String = pdfFile.name
    ): Result<String> = withContext(Dispatchers.IO) {
        downloadPdfToDevice(context.applicationContext, pdfFile, displayName)
    }

    fun generateSummaryPdf(
        context: Context,
        transactions: List<TransactionItem>,
        filterLabel: String
    ): Result<File> {
        val document = PdfDocument()
        return try {
            val rowsPerPage = 24
            val chunks = if (transactions.isEmpty()) listOf(emptyList()) else transactions.chunked(rowsPerPage)

            val bgPaint = Paint().apply { color = COLOR_BG_WHITE; style = Paint.Style.FILL }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_NAVY_TITLE
                textSize = 13.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 8.6f
            }
            val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 8.3f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 8.0f
            }
            val divider = Paint().apply { color = COLOR_BORDER; strokeWidth = 0.75f }
            val paidTotal = transactions.filter { it.isPaid }.sumOf { it.amount }

            chunks.forEachIndexed { pageIndex, rows ->
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)
                drawRoundedLogo(context, canvas, MARGIN, 24f, 34f, 7f)
                val sumTextX = MARGIN + 43f
                canvas.drawText(COMPANY_NAME, sumTextX, 38f, titlePaint)
                canvas.drawText("Summary ($filterLabel) • $COMPANY_ADDRESS • $COMPANY_EMAIL", sumTextX, 51f, subPaint)
                canvas.drawText("Generated: ${dateTimeFormat.format(Date())}  •  Records: ${transactions.size}  •  Paid Total: ${formatInr(paidTotal)}", MARGIN, 68f, subPaint)

                val tTop = 82f
                canvas.drawRect(MARGIN, tTop, PAGE_WIDTH - MARGIN, tTop + 24f, Paint().apply {
                    shader = LinearGradient(MARGIN, tTop, PAGE_WIDTH - MARGIN, tTop, COLOR_ROYAL_BLUE, COLOR_PURPLE, Shader.TileMode.CLAMP)
                })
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

                val footerTop = PAGE_HEIGHT - 36f
                canvas.drawRect(0f, footerTop, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), Paint().apply {
                    shader = LinearGradient(0f, footerTop, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), COLOR_ROYAL_BLUE, COLOR_PURPLE, Shader.TileMode.CLAMP)
                })
                canvas.drawText(
                    "$COMPANY_FOOTER_LINE1  •  Page ${pageIndex + 1} of ${chunks.size}",
                    PAGE_WIDTH / 2f,
                    footerTop + 22f,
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
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                document.close()
            } catch (_: Exception) {}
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
                Result.success("✅ Saved to Downloads/OneClickInvoices/$displayName")
            } else {
                val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads")
                targetDir.mkdirs()
                val dest = File(targetDir, displayName)
                pdfFile.copyTo(dest, overwrite = true)
                Result.success("✅ Saved to Downloads: ${dest.name}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun printInvoicePdf(context: Context, item: TransactionItem) {
        pdfIoScope.launch {
            printInvoicePdfAsync(context, item)
        }
    }

    suspend fun printInvoicePdfAsync(context: Context, item: TransactionItem) {
        val pdfResult = generateInvoicePdfAsync(context, item)
        withContext(Dispatchers.Main.immediate) {
            val file = pdfResult.getOrElse {
                Toast.makeText(context, "Print failed: ${it.message}", Toast.LENGTH_SHORT).show()
                return@withContext
            }
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            if (printManager == null) {
                Toast.makeText(context, "Print service unavailable on this device", Toast.LENGTH_SHORT).show()
                return@withContext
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
                    pdfIoScope.launch {
                        try {
                            FileInputStream(file).use { input ->
                                FileOutputStream(destination.fileDescriptor).use { output ->
                                    input.copyTo(output)
                                }
                            }
                            withContext(Dispatchers.Main.immediate) {
                                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main.immediate) {
                                callback.onWriteFailed(e.message)
                            }
                        }
                    }
                }
            }
            val printAttrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()
            printManager.print(jobName, adapter, printAttrs)
        }
    }

    /**
     * Shares the generated A4 PDF via Android Intent.ACTION_SEND + FileProvider chooser
     * so users and operators can send it straight to WhatsApp, Email, or any app.
     */
    fun shareInvoicePdf(context: Context, item: TransactionItem) {
        pdfIoScope.launch {
            shareInvoicePdfAsync(context, item)
        }
    }

    suspend fun shareInvoicePdfAsync(context: Context, item: TransactionItem) {
        val prepared = withContext(Dispatchers.IO) {
            generateInvoicePdf(context.applicationContext, item).mapCatching { file ->
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val caption = buildInvoiceShareCaption(item)
                uri to caption
            }
        }
        withContext(Dispatchers.Main.immediate) {
            prepared.fold(
                onSuccess = { (uri, caption) ->
                    try {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            if (item.customerEmail.isNotBlank()) {
                                putExtra(Intent.EXTRA_EMAIL, arrayOf(item.customerEmail.trim()))
                            }
                            putExtra(
                                Intent.EXTRA_SUBJECT,
                                "OneClick Invoice ${item.displayInvoiceNo} • $COMPANY_FULL_ADDRESS"
                            )
                            putExtra(Intent.EXTRA_TEXT, caption)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Invoice PDF"))
                    } catch (e: Exception) {
                        Toast.makeText(context, "Share error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                },
                onFailure = {
                    Toast.makeText(context, "Could not generate PDF: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    fun shareInvoiceOnWhatsApp(context: Context, item: TransactionItem) {
        pdfIoScope.launch {
            shareInvoiceOnWhatsAppAsync(context, item)
        }
    }

    suspend fun shareInvoiceOnWhatsAppAsync(context: Context, item: TransactionItem) {
        val prepared = withContext(Dispatchers.IO) {
            generateInvoicePdf(context.applicationContext, item).mapCatching { file ->
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val caption = buildInvoiceShareCaption(item)
                uri to caption
            }
        }
        withContext(Dispatchers.Main.immediate) {
            prepared.fold(
                onSuccess = { (uri, caption) ->
                    try {
                        val waIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            if (item.customerEmail.isNotBlank()) {
                                putExtra(Intent.EXTRA_EMAIL, arrayOf(item.customerEmail.trim()))
                            }
                            putExtra(
                                Intent.EXTRA_SUBJECT,
                                "OneClick Invoice ${item.displayInvoiceNo} • $COMPANY_FULL_ADDRESS"
                            )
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
                                if (item.customerEmail.isNotBlank()) {
                                    putExtra(Intent.EXTRA_EMAIL, arrayOf(item.customerEmail.trim()))
                                }
                                putExtra(
                                    Intent.EXTRA_SUBJECT,
                                    "OneClick Invoice ${item.displayInvoiceNo} • $COMPANY_FULL_ADDRESS"
                                )
                                putExtra(Intent.EXTRA_TEXT, caption)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(chooser, "Share Invoice PDF"))
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Share error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                },
                onFailure = {
                    Toast.makeText(context, "Could not generate PDF: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    fun buildInvoiceLink(invoiceNo: String): String {
        val clean = invoiceNo.trim().ifBlank { "OCF-INV-000001" }
        return "https://oneclickinternetbroadbandservices.com/?invoiceId=${Uri.encode(clean)}"
    }

    fun sendWhatsAppReceipt(context: Context, item: TransactionItem) {
        pdfIoScope.launch {
            sendWhatsAppReceiptAsync(context, item)
        }
    }

    suspend fun sendWhatsAppReceiptAsync(context: Context, item: TransactionItem) {
        val waUri = withContext(Dispatchers.IO) {
            val digits = item.mobileNumber.filter { it.isDigit() }
            val waNumber = when {
                digits.length == 10 -> "91$digits"
                digits.length > 10 && digits.startsWith("91") -> digits.takeLast(12)
                digits.length > 10 -> "91${digits.takeLast(10)}"
                else -> ""
            }
            if (waNumber.isBlank()) return@withContext null
            val invoiceUrl = buildInvoiceLink(item.displayInvoiceNo)
            val message = buildString {
                appendLine("🧾 *$COMPANY_FULL_ADDRESS*")
                appendLine("Email: $COMPANY_EMAIL • Helpline: $COMPANY_PHONE")
                appendLine("Official Payment Receipt (${item.status.uppercase(Locale.ROOT)})")
                appendLine("Customer: ${item.customerName.ifBlank { "Subscriber" }} (${item.userId.ifBlank { "-" }})")
                appendLine("Invoice No: ${item.displayInvoiceNo}")
                appendLine("Track ID: ${item.displayTrackId}")
                appendLine("Plan: ${planPrimaryTitle(item)}")
                if (item.hasSuppliedRouter) {
                    appendLine("Router: ${item.displayRouterModel} (${item.displayRouterCategory}) • ${item.displayRouterSupplier}")
                }
                appendLine("Amount: ${formatInr(item.amount)} (All-Inclusive)")
                appendLine("Gateway: ${item.displayGatewayMode}")
                appendLine("Bank UTR: ${item.displayRefId}")
                appendLine("View / Download A4 Invoice:")
                append(invoiceUrl)
            }
            Uri.parse("https://wa.me/$waNumber?text=${Uri.encode(message)}")
        }

        if (waUri != null) {
            val launched = withContext(Dispatchers.Main.immediate) {
                val waPkgIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(waPkgIntent)
                    true
                } catch (_: Exception) {
                    try {
                        val genericWaIntent = Intent(Intent.ACTION_VIEW, waUri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(genericWaIntent)
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
            }
            if (launched) return
        }
        shareInvoiceOnWhatsAppAsync(context, item)
    }

    fun buildInvoiceShareCaption(item: TransactionItem): String = buildString {
        appendLine(COMPANY_FULL_ADDRESS)
        appendLine("Email: $COMPANY_EMAIL • Helpline: $COMPANY_PHONE")
        appendLine("Official Broadband Invoice: ${item.displayInvoiceNo}")
        appendLine("Track ID: ${item.displayTrackId}")
        appendLine("Customer: ${item.customerName} (${item.userId})")
        appendLine("Service: ${planPrimaryTitle(item)}")
        if (item.hasSuppliedRouter) {
            appendLine("Router: ${item.displayRouterModel} (${item.displayRouterCategory}) • ${item.displayRouterSupplier}")
        }
        appendLine("Duration: ${item.displayValidity}")
        appendLine("Total Amount: ${formatInr(item.amount)} (All-Inclusive)")
        appendLine("Amount in Words: ${amountInWords(item.amount)}")
        appendLine("Gateway Mode: ${item.displayGatewayMode} • Status: ${item.status.uppercase(Locale.ROOT)}")
        appendLine("Bank UTR Number: ${item.displayRefId}")
        append("Direct A4 Invoice: ${buildInvoiceLink(item.displayInvoiceNo)}")
    }

    private fun trimToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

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
