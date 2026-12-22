package com.example.pdf

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import com.example.data.model.TransactionItem
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object InvoicePdfHelper {
    private const val PAGE_WIDTH = 595 // A4 pt
    private const val PAGE_HEIGHT = 842 // A4 pt
    private const val MARGIN = 36f

    private val COLOR_BG_WHITE = Color.parseColor("#FFFFFF")
    private val COLOR_TEXT_DARK = Color.parseColor("#0F172A")
    private val COLOR_TEXT_MUTED = Color.parseColor("#475569")
    private val COLOR_TEXT_SUBTLE = Color.parseColor("#64748B")
    private val COLOR_ACCENT_BLUE = Color.parseColor("#0284C7")
    private val COLOR_ACCENT_TINT = Color.parseColor("#F0F9FF")
    private val COLOR_CARD_BG = Color.parseColor("#F8FAFC")
    private val COLOR_BORDER = Color.parseColor("#CBD5E1")
    private val COLOR_BORDER_LIGHT = Color.parseColor("#E2E8F0")
    private val COLOR_PAID_TEXT = Color.parseColor("#047857")
    private val COLOR_PAID_BG = Color.parseColor("#ECFDF5")
    private val COLOR_PAID_BORDER = Color.parseColor("#6EE7B7")
    private val COLOR_PENDING_TEXT = Color.parseColor("#B45309")
    private val COLOR_PENDING_BG = Color.parseColor("#FFFBEB")
    private val COLOR_PENDING_BORDER = Color.parseColor("#FCD34D")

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

    fun generateInvoicePdf(context: Context, item: TransactionItem): Result<File> {
        return try {
            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            drawInvoicePage(canvas, item)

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

    private fun drawInvoicePage(canvas: Canvas, item: TransactionItem) {
        val contentWidth = PAGE_WIDTH - MARGIN * 2

        // Crisp pure white background (#FFFFFF)
        val bgPaint = Paint().apply { color = COLOR_BG_WHITE; style = Paint.Style.FILL }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)

        // Subtle outer invoice frame
        val framePaint = Paint().apply {
            color = COLOR_BORDER_LIGHT
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRoundRect(RectF(20f, 20f, PAGE_WIDTH - 20f, PAGE_HEIGHT - 20f), 8f, 8f, framePaint)

        // Top #0284C7 accent strip (never dark-mode ink-heavy header)
        val accentBarPaint = Paint().apply { color = COLOR_ACCENT_BLUE; style = Paint.Style.FILL }
        canvas.drawRect(20f, 20f, PAGE_WIDTH - 20f, 26f, accentBarPaint)

        var y = 60f

        // Brand Header
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 15.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val linkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT_BLUE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        canvas.drawText("ONECLICK INTERNET BROADBAND SERVICES", MARGIN, y, titlePaint)

        // Status Badge (PAID / PENDING / FAILED) on right
        val badgeText = if (item.isPaid) "PAID" else item.status.uppercase(Locale.ROOT)
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (item.isPaid) COLOR_PAID_TEXT else COLOR_PENDING_TEXT
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val badgeWidth = badgePaint.measureText(badgeText) + 28f
        val badgeRect = RectF(PAGE_WIDTH - MARGIN - badgeWidth, y - 16f, PAGE_WIDTH - MARGIN, y + 8f)
        val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (item.isPaid) COLOR_PAID_BG else COLOR_PENDING_BG
            style = Paint.Style.FILL
        }
        val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (item.isPaid) COLOR_PAID_BORDER else COLOR_PENDING_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRoundRect(badgeRect, 12f, 12f, badgeFill)
        canvas.drawRoundRect(badgeRect, 12f, 12f, badgeStroke)
        canvas.drawText(
            badgeText,
            badgeRect.left + (badgeRect.width() - badgePaint.measureText(badgeText)) / 2f,
            badgeRect.centerY() + 3.5f,
            badgePaint
        )

        y += 16f
        canvas.drawText("High-Speed FTTH Fiber & IPTV • Kalyan East, Maharashtra - 421306", MARGIN, y, subtitlePaint)
        y += 14f
        canvas.drawText("Helpline: +91 7208749934", MARGIN, y, subtitlePaint)
        val helplineWidth = subtitlePaint.measureText("Helpline: +91 7208749934  •  ")
        canvas.drawText(" • ", MARGIN + subtitlePaint.measureText("Helpline: +91 7208749934"), y, subtitlePaint)
        canvas.drawText("oneclickinternetbroadbandservices.com", MARGIN + helplineWidth, y, linkPaint)

        y += 16f
        val dividerPaint = Paint().apply { color = COLOR_BORDER; strokeWidth = 1f }
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, dividerPaint)

        y += 22f
        val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT_BLUE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SUBTLE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valueNormalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        // Heading
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("OFFICIAL PAYMENT RECEIPT / INVOICE", MARGIN, y, headingPaint)
        y += 14f

        // Two-column top cards: Invoice Meta + Billed To
        val cardGap = 14f
        val colWidth = (contentWidth - cardGap) / 2f
        val cardTop = y
        val cardHeight = 132f

        // Left Card: Invoice Meta
        val metaRect = RectF(MARGIN, cardTop, MARGIN + colWidth, cardTop + cardHeight)
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD_BG; style = Paint.Style.FILL }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        canvas.drawRoundRect(metaRect, 6f, 6f, cardFill)
        canvas.drawRoundRect(metaRect, 6f, 6f, cardStroke)

        var my = cardTop + 18f
        canvas.drawText("INVOICE DETAILS", metaRect.left + 12f, my, sectionTitlePaint)
        my += 18f
        drawMetaRow(canvas, metaRect.left + 12f, my, "Invoice / Receipt No.", item.displayInvoiceNo, labelPaint, valuePaint)
        my += 26f
        drawMetaRow(canvas, metaRect.left + 12f, my, "Billing Date & Time", formatDate(item), labelPaint, valueNormalPaint)
        my += 26f
        drawMetaRow(canvas, metaRect.left + 12f, my, "Payment Mode", item.paymentMethod, labelPaint, valuePaint)
        my += 26f
        drawMetaRow(
            canvas,
            metaRect.left + 12f,
            my,
            "Transaction / Ref ID",
            trimToWidth(item.displayRefId, valueNormalPaint, colWidth - 24f),
            labelPaint,
            valueNormalPaint
        )

        // Right Card: Billed To
        val billRect = RectF(MARGIN + colWidth + cardGap, cardTop, PAGE_WIDTH - MARGIN, cardTop + cardHeight)
        val whiteCardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_BG_WHITE; style = Paint.Style.FILL }
        canvas.drawRoundRect(billRect, 6f, 6f, whiteCardFill)
        canvas.drawRoundRect(billRect, 6f, 6f, cardStroke)

        var by = cardTop + 18f
        canvas.drawText("BILLED TO", billRect.left + 12f, by, sectionTitlePaint)
        by += 18f
        drawMetaRow(canvas, billRect.left + 12f, by, "Customer Name", trimToWidth(item.customerName, valuePaint, colWidth - 24f), labelPaint, valuePaint)
        by += 26f
        drawMetaRow(canvas, billRect.left + 12f, by, "User ID", trimToWidth(item.userId.ifBlank { "-" }, valueNormalPaint, colWidth - 24f), labelPaint, valueNormalPaint)
        by += 26f
        drawMetaRow(canvas, billRect.left + 12f, by, "Mobile Number", item.mobileNumber.ifBlank { "-" }, labelPaint, valueNormalPaint)
        by += 26f
        canvas.drawText("Address", billRect.left + 12f, by, labelPaint)
        val addressLines = wrapText(item.displayAddress, valueNormalPaint, colWidth - 24f).take(2)
        var ay = by + 11f
        addressLines.forEach { line ->
            canvas.drawText(line, billRect.left + 12f, ay, valueNormalPaint)
            ay += 11f
        }

        y = cardTop + cardHeight + 28f

        // Itemized Table
        val tableHeaderHeight = 30f
        val tableHeaderRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + tableHeaderHeight)
        val tintFill = Paint().apply { color = COLOR_ACCENT_TINT; style = Paint.Style.FILL }
        canvas.drawRect(tableHeaderRect, tintFill)
        val accentLinePaint = Paint().apply { color = COLOR_ACCENT_BLUE; strokeWidth = 1.5f }
        canvas.drawLine(MARGIN, tableHeaderRect.top, PAGE_WIDTH - MARGIN, tableHeaderRect.top, accentLinePaint)
        canvas.drawLine(MARGIN, tableHeaderRect.bottom, PAGE_WIDTH - MARGIN, tableHeaderRect.bottom, accentLinePaint)

        val colDescX = MARGIN + 10f
        val colValidityX = MARGIN + 295f
        val colAmountRightX = PAGE_WIDTH - MARGIN - 10f

        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("Plan / Service Description", colDescX, y + 19f, thPaint)
        canvas.drawText("Speed / Validity Period", colValidityX, y + 19f, thPaint)
        val amtHeader = "Amount (INR)"
        canvas.drawText(amtHeader, colAmountRightX - thPaint.measureText(amtHeader), y + 19f, thPaint)

        y += tableHeaderHeight

        // Item Row
        val descLines = wrapText(item.displayDescription, valuePaint, 270f).take(4)
        val validityLines = wrapText(item.displayValidity, valueNormalPaint, 130f).take(2)
        val rowLinesCount = maxOf(descLines.size, validityLines.size, 1)
        val rowHeight = 22f + rowLinesCount * 14f

        val lightDivider = Paint().apply { color = COLOR_BORDER_LIGHT; strokeWidth = 0.8f }
        var dy = y + 20f
        descLines.forEach { line ->
            canvas.drawText(line, colDescX, dy, valuePaint)
            dy += 14f
        }
        var vy = y + 20f
        validityLines.forEach { line ->
            canvas.drawText(line, colValidityX, vy, valueNormalPaint)
            vy += 14f
        }
        val itemAmtText = formatInr(item.amount)
        canvas.drawText(itemAmtText, colAmountRightX - valuePaint.measureText(itemAmtText), y + 20f, valuePaint)

        y += rowHeight
        canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, lightDivider)

        // GST Row
        val gstRowHeight = 30f
        canvas.drawText("GST: Not Applicable (No Extra GST)", colDescX, y + 19f, subtitlePaint)
        val zeroText = "₹0"
        canvas.drawText(zeroText, colAmountRightX - subtitlePaint.measureText(zeroText), y + 19f, subtitlePaint)
        y += gstRowHeight

        // Total Row
        val totalHeight = 38f
        val totalRect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + totalHeight)
        canvas.drawRect(totalRect, tintFill)
        canvas.drawLine(MARGIN, totalRect.top, PAGE_WIDTH - MARGIN, totalRect.top, accentLinePaint)
        canvas.drawLine(MARGIN, totalRect.bottom, PAGE_WIDTH - MARGIN, totalRect.bottom, accentLinePaint)

        val totalLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val totalValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT_BLUE
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("TOTAL AMOUNT PAID", colDescX, y + 24f, totalLabelPaint)
        val totalText = formatInr(item.amount)
        canvas.drawText(totalText, colAmountRightX - totalValuePaint.measureText(totalText), y + 24f, totalValuePaint)

        y += totalHeight + 22f

        // Payment Confirmation Note
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_MUTED
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val noteText = if (item.isPaid) {
            "Thank you! Payment of ${formatInr(item.amount)} received via ${item.paymentMethod} (Ref: ${item.displayRefId})."
        } else {
            "Status: ${item.status}. Total payable amount: ${formatInr(item.amount)} (No Extra GST)."
        }
        wrapText(noteText, notePaint, contentWidth).forEach { line ->
            canvas.drawText(line, MARGIN, y, notePaint)
            y += 13f
        }

        // Bottom Footer anchored near bottom of A4 page
        val footerY = PAGE_HEIGHT - 68f
        canvas.drawLine(MARGIN, footerY - 16f, PAGE_WIDTH - MARGIN, footerY - 16f, lightDivider)
        val footerPrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_DARK
            textSize = 9f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val footerSecondaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT_SUBTLE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "This is a computer-generated official receipt from OneClick Internet Broadband Services.",
            PAGE_WIDTH / 2f,
            footerY,
            footerPrimaryPaint
        )
        canvas.drawText(
            "Kalyan East, Maharashtra - 421306  •  Helpline: +91 7208749934  •  oneclickinternetbroadbandservices.com",
            PAGE_WIDTH / 2f,
            footerY + 14f,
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
            val divider = Paint().apply { color = COLOR_BORDER_LIGHT; strokeWidth = 0.8f }
            val accentLine = Paint().apply { color = COLOR_ACCENT_BLUE; strokeWidth = 1.2f }
            val tint = Paint().apply { color = COLOR_ACCENT_TINT; style = Paint.Style.FILL }

            val paidTotal = transactions.filter { it.isPaid }.sumOf { it.amount }

            chunks.forEachIndexed { pageIndex, rows ->
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)
                canvas.drawRect(20f, 20f, PAGE_WIDTH - 20f, 25f, accentBarPaint)

                var y = 52f
                canvas.drawText("ONECLICK INTERNET BROADBAND SERVICES", MARGIN, y, titlePaint)
                y += 14f
                canvas.drawText(
                    "Collection & Billing Summary ($filterLabel) • Kalyan East, Maharashtra - 421306 • +91 7208749934",
                    MARGIN,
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

                // Header Row
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + 24f, tint)
                canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, accentLine)
                canvas.drawLine(MARGIN, y + 24f, PAGE_WIDTH - MARGIN, y + 24f, accentLine)
                canvas.drawText("Invoice", MARGIN + 6f, y + 15f, thPaint)
                canvas.drawText("Customer", MARGIN + 78f, y + 15f, thPaint)
                canvas.drawText("Description", MARGIN + 195f, y + 15f, thPaint)
                canvas.drawText("Mode", MARGIN + 365f, y + 15f, thPaint)
                canvas.drawText("Amount", MARGIN + 418f, y + 15f, thPaint)
                canvas.drawText("Status", MARGIN + 478f, y + 15f, thPaint)
                y += 24f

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

                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = COLOR_TEXT_SUBTLE
                    textSize = 8f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(
                    "This is a computer-generated official receipt summary from OneClick Internet Broadband Services • Page ${pageIndex + 1} of ${chunks.size}",
                    PAGE_WIDTH / 2f,
                    PAGE_HEIGHT - 36f,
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
                Result.success("Saved to Downloads/OneClickInvoices/$displayName")
            } else {
                val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "downloads")
                targetDir.mkdirs()
                val dest = File(targetDir, displayName)
                pdfFile.copyTo(dest, overwrite = true)
                Result.success("Saved: ${dest.name}")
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
        printManager.print(jobName, adapter, null)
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
                appendLine("Total Amount: ${formatInr(item.amount)} (No Extra GST)")
                appendLine("Mode: ${item.paymentMethod} • Status: ${item.status.uppercase(Locale.ROOT)}")
                appendLine("Ref ID: ${item.displayRefId}")
                append("Helpline: +91 7208749934 • oneclickinternetbroadbandservices.com")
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
        canvas.drawText(value, x, y + 12f, valuePaint)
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
}
