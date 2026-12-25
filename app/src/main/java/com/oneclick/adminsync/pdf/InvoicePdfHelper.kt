package com.oneclick.adminsync.pdf

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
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
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

object InvoicePdfHelper {
    // Strictly Standard A4 Size: 595 x 842 points (210mm x 297mm at 72 DPI)
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f

    private val COLOR_BG_WHITE = Color.parseColor("#FFFFFF")
    private val COLOR_TEXT_DARK = Color.parseColor("#0F172A")
    private val COLOR_TEXT_MUTED = Color.parseColor("#475569")
    private val COLOR_TEXT_SUBTLE = Color.parseColor("#64748B")
    private val COLOR_ACCENT_BLUE = Color.parseColor("#0284C7")
    private val COLOR_ACCENT_TINT = Color.parseColor("#F0F9FF")
    private val COLOR_CARD_BG = Color.parseColor("#F8FAFC")
    private val COLOR_BORDER = Color.parseColor("#CBD5E1")
    private val COLOR_BORDER_DARK = Color.parseColor("#94A3B8")
    private val COLOR_BORDER_LIGHT = Color.parseColor("#E2E8F0")
    private val COLOR_PAID_TEXT = Color.parseColor("#047857")
    private val COLOR_PAID_BG = Color.parseColor("#ECFDF5")
    private val COLOR_PAID_BORDER = Color.parseColor("#10B981")
    private val COLOR_PENDING_TEXT = Color.parseColor("#B45309")
    private val COLOR_PENDING_BG = Color.parseColor("#FFFBEB")
    private val COLOR_PENDING_BORDER = Color.parseColor("#F59E0B")

    private val dateFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)

    fun formatInr(amount: Double): String {
        val formatter = NumberFormat.getNumberInstance(Locale("en", "IN"))
        formatter.maximumFractionDigits = if (amount % 1.0 == 0.0) 0 else 2
        return "₹${formatter.format(amount)}"
    }

    fun formatDate(item: TransactionItem): String = try {
        dateFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        dateFormat.format(Date())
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
            // Strictly A4: 595 x 842 pt (210mm x 297mm)
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            drawCorporateA4Invoice(context, canvas, item)

            document.finishPage(page)

            val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val safeInv = item.displayInvoiceNo.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val file = File(dir, "OneClick_Invoice_${safeInv}.pdf")
            FileOutputStream(file).use { out ->
                document.writeTo(out)
            }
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

    private fun drawCorporateA4Invoice(context: Context, canvas: Canvas, item: TransactionItem) {
        val contentWidth = PAGE_WIDTH - MARGIN * 2

        // Crisp #FFFFFF White Background
        val bgPaint = Paint().apply { color = COLOR_BG_WHITE; style = Paint.Style.FILL }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)

        // Outer Corporate A4 Frame
        val outerBorderPaint = Paint().apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
        }
        canvas.drawRect(18f, 18f, PAGE_WIDTH - 18f, PAGE_HEIGHT - 18f, outerBorderPaint)

        // Top #0284C7 Letterhead Accent Strip
        val accentPaint = Paint().apply { color = COLOR_ACCENT_BLUE; style = Paint.Style.FILL }
        canvas.drawRect(18f, 18f, PAGE_WIDTH - 18f, 24f, accentPaint)

        // Typography Paints
        val letterheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 15.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val letterheadSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val linkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT_BLUE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val docTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 12.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT_BLUE
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SUBTLE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val labelBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valueBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valueNormalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 9.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        // 1. TOP LETTERHEAD: Logo + ONECLICK INTERNET BROADBAND SERVICES • Kalyan East - 421306
        val logoSize = 44f
        val logoTop = 34f
        drawRoundedLogo(context, canvas, MARGIN, logoTop, logoSize, 8f)
        val textX = MARGIN + logoSize + 10f

        var y = 49f
        val headerTitlePaint = Paint(letterheadPaint).apply { textSize = 13.8f }
        canvas.drawText("ONECLICK INTERNET BROADBAND SERVICES", textX, y, headerTitlePaint)

        // Right-aligned Tax/Payment Receipt Label
        val tagRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT_BLUE
            textSize = 8.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("OFFICIAL PAYMENT RECEIPT", PAGE_WIDTH - MARGIN, y - 1f, tagRightPaint)

        y += 14f
        canvas.drawText("Kalyan East - 421306  •  High-Speed FTTH Fiber & IPTV", textX, y, letterheadSubPaint)
        y += 12.5f
        val linePrefix = "Helpline: +91 7208749934  •  "
        canvas.drawText(linePrefix, textX, y, letterheadSubPaint)
        canvas.drawText("oneclickinternetbroadbandservices.com", textX + letterheadSubPaint.measureText(linePrefix), y, linkPaint)

        y = maxOf(y, logoTop + logoSize) + 12f
        val dividerPaint = Paint().apply { color = COLOR_ACCENT_BLUE; strokeWidth = 1.5f }
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, dividerPaint)

        // Invoice Header Strip + Status Badge
        y += 22f
        canvas.drawText("TAX / SERVICE INVOICE", MARGIN, y, docTitlePaint)
        val badgeText = if (item.isPaid) "PAID" else item.status.uppercase(Locale.ROOT)
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (item.isPaid) COLOR_PAID_TEXT else COLOR_PENDING_TEXT
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val badgeW = badgeTextPaint.measureText(badgeText) + 28f
        val badgeRect = RectF(PAGE_WIDTH - MARGIN - badgeW, y - 16f, PAGE_WIDTH - MARGIN, y + 6f)
        val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (item.isPaid) COLOR_PAID_BG else COLOR_PENDING_BG
            style = Paint.Style.FILL
        }
        val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (item.isPaid) COLOR_PAID_BORDER else COLOR_PENDING_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1.1f
        }
        canvas.drawRoundRect(badgeRect, 11f, 11f, badgeFill)
        canvas.drawRoundRect(badgeRect, 11f, 11f, badgeStroke)
        canvas.drawText(
            badgeText,
            badgeRect.left + (badgeRect.width() - badgeTextPaint.measureText(badgeText)) / 2f,
            badgeRect.centerY() + 3.5f,
            badgeTextPaint
        )

        if (item.isTestPayment) {
            val testLabel = "TEST PAYMENT"
            val testTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ACCENT_BLUE
                textSize = 9.2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val testW = testTextPaint.measureText(testLabel) + 22f
            val testRect = RectF(badgeRect.left - 8f - testW, y - 16f, badgeRect.left - 8f, y + 6f)
            val testFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E0F2FE")
                style = Paint.Style.FILL
            }
            val testStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_ACCENT_BLUE
                style = Paint.Style.STROKE
                strokeWidth = 1.0f
            }
            canvas.drawRoundRect(testRect, 11f, 11f, testFill)
            canvas.drawRoundRect(testRect, 11f, 11f, testStroke)
            canvas.drawText(
                testLabel,
                testRect.left + (testRect.width() - testTextPaint.measureText(testLabel)) / 2f,
                testRect.centerY() + 3.2f,
                testTextPaint
            )
        }

        // 2. TWO-COLUMN SECTION: BILLED TO (Left) & INVOICE DETAILS (Right)
        y += 16f
        val colGap = 14f
        val colWidth = (contentWidth - colGap) / 2f
        val boxTop = y
        val boxHeight = 136f

        val cardBgPaint = Paint().apply { color = COLOR_CARD_BG; style = Paint.Style.FILL }
        val cardWhitePaint = Paint().apply { color = COLOR_BG_WHITE; style = Paint.Style.FILL }
        val boxBorderPaint = Paint().apply {
            color = COLOR_BORDER_DARK
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val boxHeaderFill = Paint().apply { color = COLOR_ACCENT_TINT; style = Paint.Style.FILL }

        // Left Column: Billed To
        val leftRect = RectF(MARGIN, boxTop, MARGIN + colWidth, boxTop + boxHeight)
        canvas.drawRect(leftRect, cardWhitePaint)
        canvas.drawRect(MARGIN, boxTop, MARGIN + colWidth, boxTop + 24f, boxHeaderFill)
        canvas.drawRect(leftRect, boxBorderPaint)
        canvas.drawLine(MARGIN, boxTop + 24f, MARGIN + colWidth, boxTop + 24f, boxBorderPaint)
        canvas.drawText("BILLED TO", MARGIN + 10f, boxTop + 15.5f, sectionTitlePaint)

        var ly = boxTop + 40f
        drawMetaRow(canvas, MARGIN + 10f, ly, "Customer Name", trimToWidth(item.customerName, valueBoldPaint, colWidth - 20f), labelPaint, valueBoldPaint)
        ly += 25f
        drawMetaRow(canvas, MARGIN + 10f, ly, "User ID / Account", trimToWidth(item.userId.ifBlank { "-" }, valueNormalPaint, colWidth - 20f), labelPaint, valueNormalPaint)
        ly += 25f
        drawMetaRow(canvas, MARGIN + 10f, ly, "Mobile Number", item.mobileNumber.ifBlank { "-" }, labelPaint, valueNormalPaint)
        ly += 25f
        canvas.drawText("Installation / Billing Address", MARGIN + 10f, ly, labelPaint)
        val addrLines = wrapText(item.displayAddress, valueNormalPaint, colWidth - 20f).take(2)
        var ay = ly + 11f
        addrLines.forEach { line ->
            canvas.drawText(line, MARGIN + 10f, ay, valueNormalPaint)
            ay += 11f
        }

        // Right Column: Invoice Details
        val rightLeft = MARGIN + colWidth + colGap
        val rightRect = RectF(rightLeft, boxTop, PAGE_WIDTH - MARGIN, boxTop + boxHeight)
        canvas.drawRect(rightRect, cardBgPaint)
        canvas.drawRect(rightLeft, boxTop, PAGE_WIDTH - MARGIN, boxTop + 24f, boxHeaderFill)
        canvas.drawRect(rightRect, boxBorderPaint)
        canvas.drawLine(rightLeft, boxTop + 24f, PAGE_WIDTH - MARGIN, boxTop + 24f, boxBorderPaint)
        canvas.drawText("INVOICE DETAILS", rightLeft + 10f, boxTop + 15.5f, sectionTitlePaint)

        var ry = boxTop + 40f
        drawMetaRow(canvas, rightLeft + 10f, ry, "Invoice / Receipt No.", item.displayInvoiceNo, labelPaint, valueBoldPaint)
        ry += 25f
        drawMetaRow(canvas, rightLeft + 10f, ry, "Billing Date & Time", formatDate(item), labelPaint, valueNormalPaint)
        ry += 25f
        drawMetaRow(canvas, rightLeft + 10f, ry, "Payment Mode", item.paymentMethod, labelPaint, valueBoldPaint)
        ry += 25f
        drawMetaRow(
            canvas,
            rightLeft + 10f,
            ry,
            "Bank UTR / Ref No.:",
            trimToWidth(item.displayRefId, valueBoldPaint, colWidth - 20f),
            labelBoldPaint,
            valueBoldPaint
        )

        // 3. BORDERED ITEMIZED TABLE WITH NO EXTRA GST & GRAND TOTAL
        y = boxTop + boxHeight + 22f
        val tableTop = y
        val col1X = MARGIN // Description
        val col2X = MARGIN + 300f // Speed / Validity
        val col3X = MARGIN + 432f // Amount
        val tableRight = PAGE_WIDTH - MARGIN

        val thHeight = 28f
        canvas.drawRect(col1X, tableTop, tableRight, tableTop + thHeight, boxHeaderFill)
        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 9.2f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("Plan / Service Description", col1X + 10f, tableTop + 18f, thPaint)
        canvas.drawText("Speed / Validity", col2X + 8f, tableTop + 18f, thPaint)
        val amtHead = "Amount (INR)"
        canvas.drawText(amtHead, tableRight - 10f - thPaint.measureText(amtHead), tableTop + 18f, thPaint)

        y = tableTop + thHeight
        val descLines = wrapText(item.displayDescription, valueBoldPaint, 280f).take(4)
        val valLines = wrapText(item.displayValidity, valueNormalPaint, 118f).take(3)
        val lineCount = maxOf(descLines.size, valLines.size, 1)
        val itemRowHeight = 20f + lineCount * 14f

        var dy = y + 18f
        descLines.forEach { line ->
            canvas.drawText(line, col1X + 10f, dy, valueBoldPaint)
            dy += 14f
        }
        var vy = y + 18f
        valLines.forEach { line ->
            canvas.drawText(line, col2X + 8f, vy, valueNormalPaint)
            vy += 14f
        }
        val itemAmt = formatInr(item.amount)
        canvas.drawText(itemAmt, tableRight - 10f - valueBoldPaint.measureText(itemAmt), y + 18f, valueBoldPaint)

        val itemBottomY = y + itemRowHeight

        // GST Row: No Extra GST
        val gstRowHeight = 28f
        val gstBottomY = itemBottomY + gstRowHeight
        val gstPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("GST (Taxation): Not Applicable (No Extra GST)", col1X + 10f, itemBottomY + 18f, gstPaint)
        canvas.drawText("Exempt", col2X + 8f, itemBottomY + 18f, gstPaint)
        val zeroStr = "₹0"
        canvas.drawText(zeroStr, tableRight - 10f - gstPaint.measureText(zeroStr), itemBottomY + 18f, gstPaint)

        // Grand Total Row
        val grandTotalHeight = 36f
        val grandBottomY = gstBottomY + grandTotalHeight
        canvas.drawRect(col1X, gstBottomY, tableRight, grandBottomY, boxHeaderFill)
        val grandLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val grandAmountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT_BLUE
            textSize = 13.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("GRAND TOTAL (No Extra GST)", col1X + 10f, gstBottomY + 23f, grandLabelPaint)
        val grandStr = formatInr(item.amount)
        canvas.drawText(grandStr, tableRight - 10f - grandAmountPaint.measureText(grandStr), gstBottomY + 23f, grandAmountPaint)

        // Draw Complete Table Grid Borders
        canvas.drawRect(col1X, tableTop, tableRight, grandBottomY, boxBorderPaint)
        canvas.drawLine(col1X, tableTop + thHeight, tableRight, tableTop + thHeight, boxBorderPaint)
        canvas.drawLine(col1X, itemBottomY, tableRight, itemBottomY, boxBorderPaint)
        canvas.drawLine(col1X, gstBottomY, tableRight, gstBottomY, boxBorderPaint)
        // Column vertical borders
        canvas.drawLine(col2X, tableTop, col2X, gstBottomY, boxBorderPaint)
        canvas.drawLine(col3X, tableTop, col3X, grandBottomY, boxBorderPaint)

        // 4. AMOUNT IN WORDS BOX
        y = grandBottomY + 12f
        val wordsLabel = "Amount in Words:"
        val wordsText = amountInWords(item.amount)
        val wordsLines = wrapText(wordsText, valueBoldPaint, contentWidth - 115f).take(2)
        val wordsBoxHeight = 20f + maxOf(wordsLines.size, 1) * 14f
        val wordsRect = RectF(MARGIN, y, tableRight, y + wordsBoxHeight)
        canvas.drawRect(wordsRect, cardBgPaint)
        canvas.drawRect(wordsRect, boxBorderPaint)
        canvas.drawText(wordsLabel, MARGIN + 10f, y + 20f, labelPaint)
        var wy = y + 20f
        wordsLines.forEach { line ->
            canvas.drawText(line, MARGIN + 96f, wy, valueBoldPaint)
            wy += 14f
        }

        // Payment confirmation note below Amount in Words
        y = wordsRect.bottom + 18f
        val noteText = if (item.isPaid) {
            "Received ${formatInr(item.amount)} (${wordsText}) via ${item.paymentMethod} • Bank UTR / Ref No.: ${item.displayRefId}."
        } else {
            "Payment Status: ${item.status} • Total Payable: ${formatInr(item.amount)} (${wordsText})."
        }
        wrapText(noteText, letterheadSubPaint, contentWidth).take(2).forEach { line ->
            canvas.drawText(line, MARGIN, y, letterheadSubPaint)
            y += 13f
        }

        // 5. AUTHORISED SIGNATORY & CORPORATE ROUND STAMP
        val sigSectionTop = PAGE_HEIGHT - 138f
        val sigBoxWidth = 190f
        val sigBoxLeft = PAGE_WIDTH - MARGIN - sigBoxWidth

        // Left side: Terms / Receipt Declaration
        canvas.drawText("DECLARATION & SUPPORT", MARGIN, sigSectionTop + 14f, sectionTitlePaint)
        val declPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 8.3f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("• All broadband plans carry No Extra GST.", MARGIN, sigSectionTop + 29f, declPaint)
        canvas.drawText("• Support: +91 7208749934 (Kalyan East)", MARGIN, sigSectionTop + 42f, declPaint)
        canvas.drawText("• Portal: oneclickinternetbroadbandservices.com", MARGIN, sigSectionTop + 55f, declPaint)

        // Authentic Double-Ring Corporate Round Stamp to the left of Signatory Box
        val stampCenterX = sigBoxLeft - 44f
        val stampCenterY = sigSectionTop + 33f
        drawCorporateStamp(canvas, stampCenterX, stampCenterY, 34f)

        // Right side: Authorised Signatory Block
        val sigRect = RectF(sigBoxLeft, sigSectionTop, PAGE_WIDTH - MARGIN, sigSectionTop + 66f)
        canvas.drawRect(sigRect, cardWhitePaint)
        canvas.drawRect(sigRect, boxBorderPaint)
        val sigHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val sigCenterX = sigRect.centerX()
        canvas.drawText("For OneClick Internet Broadband Services", sigCenterX, sigSectionTop + 14f, sigHeaderPaint)
        val sigLinePaint = Paint().apply { color = COLOR_BORDER_DARK; strokeWidth = 0.8f }
        canvas.drawLine(sigBoxLeft + 24f, sigSectionTop + 44f, PAGE_WIDTH - MARGIN - 24f, sigSectionTop + 44f, sigLinePaint)
        canvas.drawText("Authorised Signatory", sigCenterX, sigSectionTop + 57f, sigHeaderPaint)

        // Bottom Footer Line
        val footerLineY = PAGE_HEIGHT - 56f
        val lightDivider = Paint().apply { color = COLOR_BORDER_LIGHT; strokeWidth = 0.9f }
        canvas.drawLine(MARGIN, footerLineY, PAGE_WIDTH - MARGIN, footerLineY, lightDivider)

        val footerPrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val footerSecondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SUBTLE
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "This is a computer-generated official receipt from OneClick Internet Broadband Services.",
            PAGE_WIDTH / 2f,
            footerLineY + 15f,
            footerPrimaryPaint
        )
        canvas.drawText(
            "Kalyan East, Maharashtra - 421306  •  Helpline: +91 7208749934  •  oneclickinternetbroadbandservices.com",
            PAGE_WIDTH / 2f,
            footerLineY + 28f,
            footerSecondaryPaint
        )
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
            val accentBarPaint = Paint().apply { color = COLOR_ACCENT_BLUE; style = Paint.Style.FILL }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 14f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_MUTED
                textSize = 9f
            }
            val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_TEXT_DARK
                textSize = 8.2f
            }
            val divider = Paint().apply { color = COLOR_BORDER_DARK; strokeWidth = 0.8f }
            val accentLine = Paint().apply { color = COLOR_ACCENT_BLUE; strokeWidth = 1.2f }
            val tint = Paint().apply { color = COLOR_ACCENT_TINT; style = Paint.Style.FILL }

            val paidTotal = transactions.filter { it.isPaid }.sumOf { it.amount }

            chunks.forEachIndexed { pageIndex, rows ->
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)
                canvas.drawRect(18f, 18f, PAGE_WIDTH - 18f, PAGE_HEIGHT - 18f, divider)
                canvas.drawRect(18f, 18f, PAGE_WIDTH - 18f, 24f, accentBarPaint)

                val sumLogoSize = 30f
                val sumLogoTop = 32f
                drawRoundedLogo(context, canvas, MARGIN, sumLogoTop, sumLogoSize, 6f)
                val sumTextX = MARGIN + sumLogoSize + 9f
                var y = 45f
                canvas.drawText("ONECLICK INTERNET BROADBAND SERVICES", sumTextX, y, titlePaint)
                y += 13f
                canvas.drawText(
                    "Collection & Billing Summary ($filterLabel) • Kalyan East - 421306 • +91 7208749934",
                    sumTextX,
                    y,
                    subPaint
                )
                y += 13f
                canvas.drawText(
                    "Generated: ${dateFormat.format(Date())}  •  Records: ${transactions.size}  •  Paid Total: ${formatInr(paidTotal)}",
                    MARGIN,
                    y,
                    subPaint
                )
                y += 16f

                // Bordered Header Row
                val tTop = y
                canvas.drawRect(MARGIN, tTop, PAGE_WIDTH - MARGIN, tTop + 24f, tint)
                canvas.drawLine(MARGIN, tTop, PAGE_WIDTH - MARGIN, tTop, accentLine)
                canvas.drawLine(MARGIN, tTop + 24f, PAGE_WIDTH - MARGIN, tTop + 24f, accentLine)
                canvas.drawText("Invoice", MARGIN + 6f, tTop + 15f, thPaint)
                canvas.drawText("Customer", MARGIN + 78f, tTop + 15f, thPaint)
                canvas.drawText("Description", MARGIN + 195f, tTop + 15f, thPaint)
                canvas.drawText("Mode", MARGIN + 365f, tTop + 15f, thPaint)
                canvas.drawText("Amount", MARGIN + 418f, tTop + 15f, thPaint)
                canvas.drawText("Status", MARGIN + 478f, tTop + 15f, thPaint)
                y = tTop + 24f

                rows.forEach { t ->
                    canvas.drawText(trimToWidth(t.displayInvoiceNo, cellPaint, 68f), MARGIN + 6f, y + 16f, cellPaint)
                    canvas.drawText(trimToWidth(t.customerName, cellPaint, 110f), MARGIN + 78f, y + 16f, cellPaint)
                    canvas.drawText(trimToWidth(t.planType, cellPaint, 162f), MARGIN + 195f, y + 16f, cellPaint)
                    canvas.drawText(trimToWidth(t.paymentMethod, cellPaint, 48f), MARGIN + 365f, y + 16f, cellPaint)
                    canvas.drawText(formatInr(t.amount), MARGIN + 418f, y + 16f, cellPaint)
                    canvas.drawText(t.status.uppercase(Locale.ROOT), MARGIN + 478f, y + 16f, cellPaint)
                    y += 24f
                    canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, divider)
                }

                // Side borders of summary table
                canvas.drawLine(MARGIN, tTop, MARGIN, y, divider)
                canvas.drawLine(PAGE_WIDTH - MARGIN, tTop, PAGE_WIDTH - MARGIN, y, divider)

                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COLOR_TEXT_SUBTLE
                    textSize = 8f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(
                    "Authorised Signatory — OneClick Internet Broadband Services • Standard A4 Page ${pageIndex + 1} of ${chunks.size}",
                    PAGE_WIDTH / 2f,
                    PAGE_HEIGHT - 34f,
                    footerPaint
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
                appendLine("ONECLICK INTERNET BROADBAND SERVICES")
                appendLine("Official Receipt: ${item.displayInvoiceNo}")
                appendLine("Customer: ${item.customerName} (${item.userId})")
                appendLine("Service: ${item.displayDescription}")
                appendLine("Validity: ${item.displayValidity}")
                appendLine("Grand Total: ${formatInr(item.amount)} (No Extra GST)")
                appendLine("Amount in Words: ${amountInWords(item.amount)}")
                appendLine("Mode: ${item.paymentMethod} • Status: ${item.status.uppercase(Locale.ROOT)}")
                appendLine("Bank UTR / Ref No.: ${item.displayRefId}")
                append("Kalyan East - 421306 • Helpline: +91 7208749934")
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

    private fun drawMetaRow(
        canvas: Canvas,
        x: Float,
        y: Float,
        label: String,
        value: String,
        labelPaint: Paint,
        valuePaint: Paint
    ) {
        canvas.drawText(label, x, y, labelPaint)
        canvas.drawText(value, x, y + 11.5f, valuePaint)
    }

    private fun trimToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.split(Regex("\\s+"))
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

    private fun drawCorporateStamp(canvas: Canvas, centerX: Float, centerY: Float, radius: Float) {
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0284C7")
            style = Paint.Style.STROKE
        }
        ringPaint.strokeWidth = 1.6f
        canvas.drawCircle(centerX, centerY, radius, ringPaint)
        ringPaint.strokeWidth = 0.9f
        canvas.drawCircle(centerX, centerY, radius - 4.5f, ringPaint)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F0F9FF")
            style = Paint.Style.FILL
        }
        canvas.drawCircle(centerX, centerY, radius - 4.5f, fillPaint)

        val paidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("PAID", centerX, centerY - 3f, paidPaint)

        val verifiedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#047857")
            textSize = 7.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("• VERIFIED •", centerX, centerY + 9f, verifiedPaint)

        val text = "ONECLICK INTERNET BROADBAND SERVICES • KALYAN EAST 421306 •"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0284C7")
            textSize = 6.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val angleStep = 360f / text.length
        var angle = -90f
        for (i in text.indices) {
            val charStr = text[i].toString()
            canvas.save()
            canvas.rotate(angle, centerX, centerY)
            canvas.translate(centerX, centerY - (radius - 8.5f))
            canvas.rotate(90f)
            canvas.drawText(charStr, 0f, 0f, textPaint)
            canvas.restore()
            angle += angleStep
        }
    }
}
