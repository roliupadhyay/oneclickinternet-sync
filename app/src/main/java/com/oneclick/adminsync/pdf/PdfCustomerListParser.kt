package com.oneclick.adminsync.pdf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.oneclick.adminsync.data.model.OltOnuItem
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream
import kotlin.math.abs

data class ParsedCustomerRow(
    val localId: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val name: String = "",
    val mobile: String = "",
    val email: String = "",
    val plan: String = "",
    val address: String = "",
    val expiryDate: String = "",
    val activationDate: String = "",
    val selected: Boolean = true
) {
    val cleanUserId: String
        get() = sanitizeFirestoreId(userId)

    val normalizedMobile: String
        get() {
            val digits = mobile.filter { it.isDigit() }
            return when {
                digits.length > 10 && digits.startsWith("91") -> digits.takeLast(10)
                digits.length > 10 && digits.startsWith("0") -> digits.takeLast(10)
                else -> digits.takeLast(10)
            }
        }

    val cleanEmail: String
        get() = email.trim().takeUnless {
            it.equals("N/A", ignoreCase = true) ||
                it.equals("NA", ignoreCase = true) ||
                it == "-" ||
                it == "--"
        }.orEmpty()

    val isValid: Boolean
        get() = cleanUserId.isNotBlank() && (name.isNotBlank() || normalizedMobile.length == 10)

    companion object {
        fun sanitizeFirestoreId(raw: String): String {
            return raw.trim()
                .replace(Regex("""[/\\#?%\[\]\s]+"""), "_")
                .replace(Regex("""_+"""), "_")
                .trim('_')
                .take(80)
        }
    }
}

data class PdfExtractResult(
    val fileName: String,
    val pageCount: Int,
    val rawText: String,
    val rows: List<ParsedCustomerRow>,
    val warning: String? = null
)

object PdfCustomerListParser {

    private const val STREAM_COPY_BUFFER_BYTES = 64 * 1024
    private const val PDF_SCAN_CHUNK_BYTES = 512 * 1024
    private const val MAX_PREVIEW_TEXT_CHARS = 16_000
    private const val MAX_SINGLE_STREAM_BYTES = 8 * 1024 * 1024

    fun extractAndParse(context: Context, uri: Uri): PdfExtractResult {
        return extractAndParseStreaming(context, uri) { _, _ -> }
    }

    /**
     * Memory-safe streaming parser for massive 50 MB+ PDFs, CSV/TSV/TXT files, and XLSX Excel sheets.
     * Never loads full file bytes into RAM: processes PDF streams one block at a time via RandomAccessFile,
     * CSV lines via BufferedReader, and XLSX sheets via ZipInputStream + XmlPullParser.
     */
    fun extractAndParseStreaming(
        context: Context,
        uri: Uri,
        onProgress: (fraction: Float, stage: String) -> Unit = { _, _ -> }
    ): PdfExtractResult {
        val resolver = context.contentResolver
        val fileName = resolveFileName(context, uri)
        val lowerName = fileName.lowercase(Locale.ROOT)
        val mime = resolver.getType(uri).orEmpty().lowercase(Locale.ROOT)

        onProgress(0.05f, "Opening $fileName...")

        val tmpDir = File(context.cacheDir, "import_stream_tmp").apply { mkdirs() }
        val tmpFile = File.createTempFile("import_", ".bin", tmpDir)
        try {
            val totalBytes = copyUriToTempFile(context, uri, tmpFile) { copied ->
                val approxMb = String.format(Locale.US, "%.1f", copied / (1024.0 * 1024.0))
                onProgress(0.12f, "Staging file (${approxMb} MB)...")
            }
            if (totalBytes <= 0L) {
                throw IllegalStateException("Selected file is empty.")
            }

            val head = ByteArray(8)
            val headLen = FileInputStream(tmpFile).use { it.read(head) }.coerceAtLeast(0)
            val headAscii = if (headLen >= 4) String(head, 0, 4, Charsets.ISO_8859_1) else ""
            val isPdf = mime.contains("pdf") || lowerName.endsWith(".pdf") || headAscii == "%PDF"
            val isZip = headLen >= 4 &&
                head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
                head[2] == 0x03.toByte() && head[3] == 0x04.toByte()
            val isOleXls = headLen >= 4 &&
                head[0] == 0xD0.toByte() && head[1] == 0xCF.toByte() &&
                head[2] == 0x11.toByte() && head[3] == 0xE0.toByte()
            val isXlsx = !isPdf && (isZip ||
                lowerName.endsWith(".xlsx") ||
                mime.contains("spreadsheetml") ||
                mime.contains("openxmlformats"))

            if (isOleXls && lowerName.endsWith(".xls")) {
                throw IllegalStateException(
                    "Legacy binary .XLS format is not supported for streaming import. Please re-save as .XLSX, .CSV, or .PDF."
                )
            }

            val previewBuilder = StringBuilder()
            val parsedRows = mutableListOf<ParsedCustomerRow>()
            var pageCount = 1

            when {
                isPdf -> {
                    pageCount = extractAndParsePdfFileStreaming(tmpFile, totalBytes, previewBuilder, parsedRows, onProgress)
                }
                isXlsx -> {
                    pageCount = extractAndParseXlsxFileStreaming(tmpFile, previewBuilder, parsedRows, onProgress)
                }
                else -> {
                    pageCount = extractAndParseDelimitedFileStreaming(tmpFile, totalBytes, previewBuilder, parsedRows, onProgress)
                }
            }

            val rawPreview = previewBuilder.toString()
            val warning = when {
                isPdf && rawPreview.isBlank() && parsedRows.isEmpty() ->
                    "No embedded text found in this PDF (it may be a scanned image PDF). You can add customer rows manually below or upload a text-based PDF/CSV/XLSX export."
                parsedRows.isEmpty() ->
                    "Text was extracted, but no structured customer rows were matched automatically. Review the extracted text or add rows manually."
                else -> null
            }

            onProgress(1f, "Ready (${parsedRows.size} rows parsed)")
            return PdfExtractResult(
                fileName = fileName,
                pageCount = pageCount.coerceAtLeast(1),
                rawText = rawPreview,
                rows = parsedRows,
                warning = warning
            )
        } finally {
            runCatching { tmpFile.delete() }
        }
    }

    private fun copyUriToTempFile(
        context: Context,
        uri: Uri,
        dest: File,
        onBytesCopied: (Long) -> Unit
    ): Long {
        val resolver = context.contentResolver
        var copied = 0L
        var lastNotifyAt = 0L
        resolver.openInputStream(uri)?.use { input ->
            BufferedInputStream(input, STREAM_COPY_BUFFER_BYTES).use { bis ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(STREAM_COPY_BUFFER_BYTES)
                    var read: Int
                    while (bis.read(buf).also { read = it } != -1) {
                        out.write(buf, 0, read)
                        copied += read
                        if (copied - lastNotifyAt >= 2L * 1024L * 1024L) {
                            lastNotifyAt = copied
                            onBytesCopied(copied)
                        }
                    }
                    out.flush()
                }
            }
        } ?: throw IllegalStateException("Unable to read selected file.")
        return copied
    }

    private fun appendPreview(preview: StringBuilder, line: String) {
        if (preview.length >= MAX_PREVIEW_TEXT_CHARS) return
        val remaining = MAX_PREVIEW_TEXT_CHARS - preview.length
        if (preview.isNotEmpty()) preview.append('\n')
        if (line.length <= remaining) {
            preview.append(line)
        } else {
            preview.append(line, 0, remaining)
        }
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else null
            } ?: "customer_list.pdf"
        } catch (_: Exception) {
            "customer_list.pdf"
        }
    }

    // =========================================================================
    // Streaming CSV / TSV / TXT Parser (BufferedReader Line-by-Line)
    // =========================================================================

    private fun extractAndParseDelimitedFileStreaming(
        file: File,
        totalBytes: Long,
        previewBuilder: StringBuilder,
        outRows: MutableList<ParsedCustomerRow>,
        onProgress: (Float, String) -> Unit
    ): Int {
        val batch = mutableListOf<String>()
        var headerLine: String? = null
        var processedBytes = 0L
        var lineCount = 0

        BufferedReader(InputStreamReader(BufferedInputStream(FileInputStream(file), STREAM_COPY_BUFFER_BYTES), Charsets.UTF_8)).use { reader ->
            while (true) {
                val rawLine = reader.readLine() ?: break
                processedBytes += rawLine.length + 1
                val clean = rawLine.trim()
                if (clean.isEmpty()) continue
                lineCount++
                appendPreview(previewBuilder, clean)
                if (headerLine == null && lineCount == 1 && looksLikeHeaderLine(clean)) {
                    headerLine = clean
                }
                batch.add(clean)
                if (batch.size >= 250) {
                    val chunkText = if (headerLine != null && batch.first() != headerLine) {
                        headerLine + "\n" + batch.joinToString("\n")
                    } else {
                        batch.joinToString("\n")
                    }
                    outRows.addAll(parseCustomersFromText(chunkText))
                    batch.clear()
                    val pct = (0.15f + 0.80f * (processedBytes.toFloat() / totalBytes.coerceAtLeast(1L).toFloat())).coerceIn(0.15f, 0.95f)
                    onProgress(pct, "Parsed $lineCount lines (${outRows.size} customers)...")
                }
            }
        }
        if (batch.isNotEmpty()) {
            val chunkText = if (headerLine != null && batch.first() != headerLine) {
                headerLine + "\n" + batch.joinToString("\n")
            } else {
                batch.joinToString("\n")
            }
            outRows.addAll(parseCustomersFromText(chunkText))
        }
        return 1
    }

    private fun looksLikeHeaderLine(line: String): Boolean {
        val l = line.lowercase(Locale.ROOT)
        val hasId = l.contains("user id") || l.contains("userid") || l.contains("username") || l.contains("customer id")
        val hasContact = l.contains("mobile") || l.contains("phone") || l.contains("name") || l.contains("plan")
        return hasId && hasContact
    }

    // =========================================================================
    // Streaming XLSX (Excel) Parser (ZipInputStream + XmlPullParser)
    // =========================================================================

    private fun extractAndParseXlsxFileStreaming(
        file: File,
        previewBuilder: StringBuilder,
        outRows: MutableList<ParsedCustomerRow>,
        onProgress: (Float, String) -> Unit
    ): Int {
        onProgress(0.20f, "Reading Excel shared strings...")
        val sharedStrings = ArrayList<String>()
        ZipInputStream(BufferedInputStream(FileInputStream(file), STREAM_COPY_BUFFER_BYTES)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name.equals("xl/sharedStrings.xml", ignoreCase = true)) {
                    readXlsxSharedStrings(zis, sharedStrings)
                    break
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        onProgress(0.45f, "Streaming Excel worksheet rows...")
        var sheetCount = 0
        val batch = mutableListOf<String>()
        var headerLine: String? = null
        var rowCounter = 0

        ZipInputStream(BufferedInputStream(FileInputStream(file), STREAM_COPY_BUFFER_BYTES)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val n = entry.name.lowercase(Locale.ROOT)
                if (n.startsWith("xl/worksheets/sheet") && n.endsWith(".xml")) {
                    sheetCount++
                    streamXlsxSheetRows(zis, sharedStrings) { rowValues ->
                        val joined = rowValues.joinToString(" | ") { it.trim() }.trim()
                        if (joined.isBlank() || joined.replace("|", "").isBlank()) return@streamXlsxSheetRows
                        rowCounter++
                        appendPreview(previewBuilder, joined)
                        if (headerLine == null && rowCounter == 1 && looksLikeHeaderLine(joined)) {
                            headerLine = joined
                        }
                        batch.add(joined)
                        if (batch.size >= 250) {
                            val chunkText = if (headerLine != null && batch.first() != headerLine) {
                                headerLine + "\n" + batch.joinToString("\n")
                            } else {
                                batch.joinToString("\n")
                            }
                            outRows.addAll(parseCustomersFromText(chunkText))
                            batch.clear()
                            onProgress(0.75f, "Parsed $rowCounter Excel rows (${outRows.size} customers)...")
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (batch.isNotEmpty()) {
            val chunkText = if (headerLine != null && batch.first() != headerLine) {
                headerLine + "\n" + batch.joinToString("\n")
            } else {
                batch.joinToString("\n")
            }
            outRows.addAll(parseCustomersFromText(chunkText))
        }
        return sheetCount.coerceAtLeast(1)
    }

    private fun readXlsxSharedStrings(zipStream: ZipInputStream, out: MutableList<String>) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(zipStream, "UTF-8")
        var inSi = false
        var inText = false
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> { inSi = true; sb.setLength(0) }
                    "t" -> if (inSi) inText = true
                }
                XmlPullParser.TEXT -> if (inSi && inText) sb.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "si" -> {
                        if (out.size < 250_000) {
                            out.add(sb.toString())
                        }
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
    }

    private fun streamXlsxSheetRows(
        zipStream: ZipInputStream,
        sharedStrings: List<String>,
        onRow: (List<String>) -> Unit
    ) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(zipStream, "UTF-8")
        var currentRow = mutableListOf<String>()
        var cellType = ""
        var cellRef = ""
        var inValue = false
        var inInlineText = false
        val valueBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> currentRow = mutableListOf()
                    "c" -> {
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        cellRef = parser.getAttributeValue(null, "r").orEmpty()
                        valueBuf.setLength(0)
                    }
                    "v" -> inValue = true
                    "t" -> if (cellType == "inlineStr") inInlineText = true
                }
                XmlPullParser.TEXT -> if (inValue || inInlineText) valueBuf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> {
                        val rawVal = valueBuf.toString().trim()
                        val resolved = if (cellType == "s") {
                            rawVal.toIntOrNull()?.let { idx -> sharedStrings.getOrNull(idx) }.orEmpty()
                        } else {
                            rawVal
                        }
                        val colIdx = excelColumnIndex(cellRef)
                        if (colIdx in 0..32) {
                            while (currentRow.size <= colIdx) currentRow.add("")
                            currentRow[colIdx] = resolved
                        } else {
                            currentRow.add(resolved)
                        }
                    }
                    "row" -> {
                        if (currentRow.isNotEmpty()) onRow(currentRow)
                    }
                }
            }
            event = parser.next()
        }
    }

    private fun excelColumnIndex(cellRef: String): Int {
        var idx = 0
        var hasLetters = false
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                hasLetters = true
                idx = idx * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                hasLetters = true
                idx = idx * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return if (hasLetters) idx - 1 else -1
    }

    // =========================================================================
    // Streaming Pure-Kotlin PDF Text Extractor (RandomAccessFile Block-by-Block)
    // =========================================================================

    private data class PdfStreamSpan(val dataStart: Long, val dataEnd: Long, val isFlate: Boolean)

    private fun extractAndParsePdfFileStreaming(
        pdfFile: File,
        totalBytes: Long,
        previewBuilder: StringBuilder,
        outRows: MutableList<ParsedCustomerRow>,
        onProgress: (Float, String) -> Unit
    ): Int {
        var pageCount = 0
        val streamSpans = ArrayList<PdfStreamSpan>()
        val cmap = mutableMapOf<Int, String>()

        val streamBytes = "stream".toByteArray(Charsets.ISO_8859_1)
        val endStreamBytes = "endstream".toByteArray(Charsets.ISO_8859_1)
        val pageRegex = Regex("""/Type\s*/Page\b(?!s)""")

        // Pass 1: Chunk-scan file in 512 KB slices to locate pages & non-image stream spans
        onProgress(0.18f, "Indexing PDF pages & streams...")
        RandomAccessFile(pdfFile, "r").use { raf ->
            var filePos = 0L
            val chunk = ByteArray(PDF_SCAN_CHUNK_BYTES)
            var overlap = ByteArray(0)

            while (filePos < totalBytes) {
                raf.seek(filePos)
                val read = raf.read(chunk)
                if (read <= 0) break

                val combined = if (overlap.isEmpty()) {
                    chunk.copyOf(read)
                } else {
                    ByteArray(overlap.size + read).also {
                        System.arraycopy(overlap, 0, it, 0, overlap.size)
                        System.arraycopy(chunk, 0, it, overlap.size, read)
                    }
                }
                val baseOffset = filePos - overlap.size
                val latinSlice = String(chunk, 0, read, Charsets.ISO_8859_1)
                pageCount += pageRegex.findAll(latinSlice).count()

                var localIdx = 0
                while (localIdx < combined.size - 16) {
                    val sLocal = indexOfBytes(combined, streamBytes, localIdx)
                    if (sLocal < 0) break
                    val absS = baseOffset + sLocal
                    val prevByte = if (sLocal > 0) combined[sLocal - 1].toInt().toChar() else '\n'
                    var dataStartRel = sLocal + streamBytes.size
                    if (prevByte.isLetterOrDigit() || dataStartRel >= combined.size) {
                        localIdx = sLocal + 1
                        continue
                    }
                    when (combined[dataStartRel].toInt().toChar()) {
                        '\r' -> {
                            dataStartRel++
                            if (dataStartRel < combined.size && combined[dataStartRel] == '\n'.code.toByte()) {
                                dataStartRel++
                            }
                        }
                        '\n' -> dataStartRel++
                        else -> {
                            localIdx = sLocal + 1
                            continue
                        }
                    }

                    val absDataStart = baseOffset + dataStartRel
                    if (absDataStart >= totalBytes) break

                    // Peek dictionary header before "stream" to skip image streams immediately
                    val headerStart = (absS - 512L).coerceAtLeast(0L)
                    val headerLen = (absS - headerStart).toInt().coerceAtLeast(0)
                    val headerBuf = ByteArray(headerLen)
                    raf.seek(headerStart)
                    raf.readFully(headerBuf)
                    val dictHeader = String(headerBuf, Charsets.ISO_8859_1)
                    val isImage = dictHeader.contains("/Subtype /Image") || dictHeader.contains("/Subtype/Image")
                    val isFlate = dictHeader.contains("FlateDecode")

                    if (!isImage) {
                        val absEnd = findMarkerOffset(raf, absDataStart, totalBytes, endStreamBytes)
                        if (absEnd > absDataStart) {
                            var cleanEnd = absEnd
                            raf.seek((cleanEnd - 1L).coerceAtLeast(0L))
                            if (raf.read() == '\n'.code) cleanEnd--
                            if (cleanEnd > absDataStart) {
                                raf.seek((cleanEnd - 1L).coerceAtLeast(0L))
                                if (raf.read() == '\r'.code) cleanEnd--
                            }
                            if (cleanEnd > absDataStart && (cleanEnd - absDataStart) <= MAX_SINGLE_STREAM_BYTES) {
                                streamSpans.add(PdfStreamSpan(absDataStart, cleanEnd, isFlate))
                            }
                        }
                    }

                    // Advance past end of current stream match so we don't re-index it in overlap
                    localIdx = sLocal + streamBytes.size + 1
                }

                val nextOverlapLen = minOf(64, combined.size)
                overlap = combined.copyOfRange(combined.size - nextOverlapLen, combined.size)
                filePos += read
                val scanPct = (0.18f + 0.22f * (filePos.toFloat() / totalBytes.coerceAtLeast(1L).toFloat())).coerceIn(0.18f, 0.40f)
                onProgress(scanPct, "Indexed ${streamSpans.size} text stream(s)...")
            }

            // Pass 2: Extract ToUnicode CMaps first (strictly one stream at a time)
            val uniqueSpans = streamSpans.distinctBy { it.dataStart }
            val lineBatch = mutableListOf<String>()
            var headerLine: String? = null
            var processed = 0
            val totalSpans = uniqueSpans.size.coerceAtLeast(1)

            for (span in uniqueSpans) {
                val len = (span.dataEnd - span.dataStart).toInt()
                if (len <= 0 || len > MAX_SINGLE_STREAM_BYTES) continue
                val rawBuf = ByteArray(len)
                raf.seek(span.dataStart)
                raf.readFully(rawBuf)
                val decoded = if (span.isFlate) inflateBytes(rawBuf) ?: rawBuf else rawBuf
                val text = String(decoded, Charsets.ISO_8859_1)
                if (text.contains("begincmap") || text.contains("beginbfchar") || text.contains("beginbfrange")) {
                    parseToUnicodeCMap(text, cmap)
                }
            }

            // Pass 3: Extract BT..ET lines one stream at a time & parse rows incrementally
            for (span in uniqueSpans) {
                processed++
                val len = (span.dataEnd - span.dataStart).toInt()
                if (len <= 0 || len > MAX_SINGLE_STREAM_BYTES) continue
                val rawBuf = ByteArray(len)
                raf.seek(span.dataStart)
                raf.readFully(rawBuf)
                val decoded = if (span.isFlate) inflateBytes(rawBuf) ?: rawBuf else rawBuf
                val text = String(decoded, Charsets.ISO_8859_1)
                if (text.contains("BT") && (text.contains("Tj") || text.contains("TJ"))) {
                    val extracted = extractLinesFromContentStream(text, cmap)
                    for (line in extracted) {
                        val cleaned = line.replace(Regex("""\s+"""), " ").trim()
                        if (cleaned.isBlank()) continue
                        appendPreview(previewBuilder, cleaned)
                        if (headerLine == null && looksLikeHeaderLine(cleaned)) {
                            headerLine = cleaned
                        }
                        lineBatch.add(cleaned)
                    }
                    if (lineBatch.size >= 250) {
                        val chunkText = if (headerLine != null && lineBatch.first() != headerLine) {
                            headerLine + "\n" + lineBatch.joinToString("\n")
                        } else {
                            lineBatch.joinToString("\n")
                        }
                        outRows.addAll(parseCustomersFromText(chunkText))
                        lineBatch.clear()
                    }
                }
                if (processed % 5 == 0 || processed == totalSpans) {
                    val pct = (0.40f + 0.55f * (processed.toFloat() / totalSpans.toFloat())).coerceIn(0.40f, 0.95f)
                    onProgress(pct, "Parsing PDF stream $processed / $totalSpans (${outRows.size} rows)...")
                }
            }

            if (lineBatch.isNotEmpty()) {
                val chunkText = if (headerLine != null && lineBatch.first() != headerLine) {
                    headerLine + "\n" + lineBatch.joinToString("\n")
                } else {
                    lineBatch.joinToString("\n")
                }
                outRows.addAll(parseCustomersFromText(chunkText))
            }
        }

        return pageCount.coerceAtLeast(1)
    }

    private fun findMarkerOffset(
        raf: RandomAccessFile,
        startOffset: Long,
        totalBytes: Long,
        marker: ByteArray
    ): Long {
        val bufSize = 128 * 1024
        val buf = ByteArray(bufSize)
        var pos = startOffset
        var overlap = ByteArray(0)
        val maxSearchEnd = (startOffset + MAX_SINGLE_STREAM_BYTES + 4096L).coerceAtMost(totalBytes)
        while (pos < maxSearchEnd) {
            val toRead = minOf(bufSize.toLong(), maxSearchEnd - pos).toInt()
            raf.seek(pos)
            val read = raf.read(buf, 0, toRead)
            if (read <= 0) break
            val combined = if (overlap.isEmpty()) {
                buf.copyOf(read)
            } else {
                ByteArray(overlap.size + read).also {
                    System.arraycopy(overlap, 0, it, 0, overlap.size)
                    System.arraycopy(buf, 0, it, overlap.size, read)
                }
            }
            val found = indexOfBytes(combined, marker, 0)
            if (found >= 0) {
                return pos - overlap.size + found
            }
            val keep = minOf(marker.size, combined.size)
            overlap = combined.copyOfRange(combined.size - keep, combined.size)
            pos += read
        }
        return -1L
    }

    private fun indexOfBytes(haystack: ByteArray, target: ByteArray, startIndex: Int): Int {
        val max = haystack.size - target.size
        var i = startIndex
        while (i <= max) {
            var matched = true
            for (j in target.indices) {
                if (haystack[i + j] != target[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
            i++
        }
        return -1
    }

    private fun indexOfAscii(haystack: ByteArray, needle: String, startIndex: Int): Int {
        val target = needle.toByteArray(Charsets.ISO_8859_1)
        val max = haystack.size - target.size
        var i = startIndex
        while (i <= max) {
            var matched = true
            for (j in target.indices) {
                if (haystack[i + j] != target[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
            i++
        }
        return -1
    }

    private fun inflateBytes(data: ByteArray): ByteArray? {
        // Try standard zlib first, then raw deflate
        for (nowrap in listOf(false, true)) {
            try {
                val inflater = Inflater(nowrap)
                InflaterInputStream(ByteArrayInputStream(data), inflater).use { iis ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(4096)
                    var len: Int
                    while (iis.read(buf).also { len = it } != -1) {
                        out.write(buf, 0, len)
                        if (out.size() > 20 * 1024 * 1024) break // safety cap 20 MB
                    }
                    inflater.end()
                    if (out.size() > 0) return out.toByteArray()
                }
            } catch (_: Exception) {
                // try next mode
            }
        }
        return null
    }

    private fun parseToUnicodeCMap(cmapText: String, out: MutableMap<Int, String>) {
        // Parse beginbfchar ... endbfchar
        Regex("""beginbfchar(.*?)endbfchar""", setOf(RegexOption.DOT_MATCHES_ALL)).findAll(cmapText).forEach { block ->
            Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""").findAll(block.groupValues[1]).forEach { m ->
                val code = m.groupValues[1].toIntOrNull(16) ?: return@forEach
                val unicode = decodeHexUtf16Be(m.groupValues[2])
                if (unicode.isNotEmpty()) out[code] = unicode
            }
        }
        // Parse beginbfrange ... endbfrange
        Regex("""beginbfrange(.*?)endbfrange""", setOf(RegexOption.DOT_MATCHES_ALL)).findAll(cmapText).forEach { block ->
            val rangeBody = block.groupValues[1]
            // Format 1: <start> <end> <destStart>
            Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>""").findAll(rangeBody).forEach { m ->
                val start = m.groupValues[1].toIntOrNull(16) ?: return@forEach
                val end = m.groupValues[2].toIntOrNull(16) ?: return@forEach
                val dest = m.groupValues[3].toIntOrNull(16) ?: return@forEach
                if (end >= start && (end - start) <= 4096) {
                    for (offset in 0..(end - start)) {
                        val cp = dest + offset
                        if (cp in 0..0x10FFFF) {
                            out[start + offset] = String(Character.toChars(cp))
                        }
                    }
                }
            }
            // Format 2: <start> <end> [<dest1> <dest2> ...]
            Regex("""<([0-9A-Fa-f]+)>\s*<([0-9A-Fa-f]+)>\s*\[(.*?)]""", setOf(RegexOption.DOT_MATCHES_ALL)).findAll(rangeBody).forEach { m ->
                val start = m.groupValues[1].toIntOrNull(16) ?: return@forEach
                val end = m.groupValues[2].toIntOrNull(16) ?: return@forEach
                if (end >= start && (end - start) <= 4096) {
                    val dests = Regex("""<([0-9A-Fa-f]+)>""").findAll(m.groupValues[3]).toList()
                    dests.forEachIndexed { offset, hexMatch ->
                        if (start + offset <= end) {
                            val unicode = decodeHexUtf16Be(hexMatch.groupValues[1])
                            if (unicode.isNotEmpty()) out[start + offset] = unicode
                        }
                    }
                }
            }
        }
    }

    private fun decodeHexUtf16Be(hex: String): String {
        val clean = if (hex.length % 2 == 1) "0$hex" else hex
        val bytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
        return if (bytes.size >= 2 && bytes.size % 2 == 0) {
            String(bytes, Charsets.UTF_16BE)
        } else {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    private data class PositionedText(val x: Double, val y: Double, val text: String)

    private fun extractLinesFromContentStream(
        content: String,
        cmap: Map<Int, String>
    ): List<String> {
        val spans = mutableListOf<PositionedText>()
        val btPattern = Regex("""\bBT\b(.*?)\bET\b""", setOf(RegexOption.DOT_MATCHES_ALL))
        val opPattern = Regex(
            """([+-]?\d*\.?\d+)\s+([+-]?\d*\.?\d+)\s+([+-]?\d*\.?\d+)\s+([+-]?\d*\.?\d+)\s+([+-]?\d*\.?\d+)\s+([+-]?\d*\.?\d+)\s+Tm""" +
                """|([+-]?\d*\.?\d+)\s+([+-]?\d*\.?\d+)\s+(Td|TD)""" +
                """|(\bT\*)""" +
                """|\(((?:\\.|[^\\()])*)\)\s*(Tj|'|")""" +
                """|<([0-9A-Fa-f\s]+)>\s*(Tj|'|")""" +
                """|\[((?:\\.|[^\[\]])*)\]\s*TJ"""
        )

        for (block in btPattern.findAll(content)) {
            val body = block.groupValues[1]
            var curX = 0.0
            var curY = 0.0
            var lineStartX = 0.0
            var leading = 12.0

            for (m in opPattern.findAll(body)) {
                when {
                    // Tm matrix
                    m.groupValues[1].isNotEmpty() -> {
                        curX = m.groupValues[5].toDoubleOrNull() ?: curX
                        curY = m.groupValues[6].toDoubleOrNull() ?: curY
                        lineStartX = curX
                    }
                    // Td / TD
                    m.groupValues[9].isNotEmpty() -> {
                        val tx = m.groupValues[7].toDoubleOrNull() ?: 0.0
                        val ty = m.groupValues[8].toDoubleOrNull() ?: 0.0
                        if (m.groupValues[9] == "TD") leading = -ty
                        curX = lineStartX + tx
                        curY += ty
                        lineStartX = curX
                    }
                    // T*
                    m.groupValues[10].isNotEmpty() -> {
                        curX = lineStartX
                        curY -= leading
                    }
                    // Literal string (...) Tj
                    m.groupValues[12].isNotEmpty() -> {
                        val op = m.groupValues[12]
                        if (op == "'" || op == "\"") {
                            curX = lineStartX
                            curY -= leading
                        }
                        val decoded = decodePdfLiteralString(m.groupValues[11])
                        if (decoded.isNotEmpty()) {
                            spans.add(PositionedText(curX, curY, decoded))
                            curX += decoded.length * 4.5
                        }
                    }
                    // Hex string <...> Tj
                    m.groupValues[14].isNotEmpty() -> {
                        val op = m.groupValues[14]
                        if (op == "'" || op == "\"") {
                            curX = lineStartX
                            curY -= leading
                        }
                        val decoded = decodePdfHexString(m.groupValues[13], cmap)
                        if (decoded.isNotEmpty()) {
                            spans.add(PositionedText(curX, curY, decoded))
                            curX += decoded.length * 4.5
                        }
                    }
                    // TJ array
                    m.groupValues[15].isNotEmpty() -> {
                        val sb = StringBuilder()
                        val inner = m.groupValues[15]
                        val tokenRegex = Regex("""\(((?:\\.|[^\\()])*)\)|<([0-9A-Fa-f\s]+)>|([+-]?\d*\.?\d+)""")
                        for (tok in tokenRegex.findAll(inner)) {
                            when {
                                tok.groupValues[1].isNotEmpty() -> sb.append(decodePdfLiteralString(tok.groupValues[1]))
                                tok.groupValues[2].isNotEmpty() -> sb.append(decodePdfHexString(tok.groupValues[2], cmap))
                                tok.groupValues[3].isNotEmpty() -> {
                                    val adj = tok.groupValues[3].toDoubleOrNull() ?: 0.0
                                    if (adj < -180.0) sb.append(" ")
                                }
                            }
                        }
                        val str = sb.toString()
                        if (str.isNotEmpty()) {
                            spans.add(PositionedText(curX, curY, str))
                            curX += str.length * 4.5
                        }
                    }
                }
            }
        }

        if (spans.isEmpty()) return emptyList()

        // Group spans by rounded Y coordinate (descending top-to-bottom)
        val lines = mutableListOf<MutableList<PositionedText>>()
        val sortedByY = spans.sortedByDescending { it.y }
        for (span in sortedByY) {
            val matching = lines.firstOrNull { abs(it.first().y - span.y) <= 3.5 }
            if (matching != null) {
                matching.add(span)
            } else {
                lines.add(mutableListOf(span))
            }
        }

        return lines.map { row ->
            val ordered = row.sortedBy { it.x }
            val sb = StringBuilder()
            var lastEndX = Double.NaN
            for (item in ordered) {
                if (!lastEndX.isNaN()) {
                    val gap = item.x - lastEndX
                    if (gap > 14.0) sb.append(" | ")
                    else if (gap > 3.0 && !sb.endsWith(" ")) sb.append(" ")
                }
                sb.append(item.text)
                lastEndX = item.x + (item.text.length * 4.2)
            }
            sb.toString().trim()
        }.filter { it.isNotBlank() }
    }

    private fun decodePdfLiteralString(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                val next = raw[i + 1]
                when (next) {
                    'n' -> { sb.append(' '); i += 2 }
                    'r' -> { sb.append(' '); i += 2 }
                    't' -> { sb.append(' '); i += 2 }
                    'b' -> { i += 2 }
                    'f' -> { sb.append(' '); i += 2 }
                    '(' -> { sb.append('('); i += 2 }
                    ')' -> { sb.append(')'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '\r', '\n' -> {
                        i += 2
                        if (next == '\r' && i < raw.length && raw[i] == '\n') i++
                    }
                    in '0'..'7' -> {
                        var octEnd = i + 2
                        while (octEnd < raw.length && octEnd < i + 4 && raw[octEnd] in '0'..'7') octEnd++
                        val code = raw.substring(i + 1, octEnd).toIntOrNull(8)
                        if (code != null && code in 32..126) sb.append(code.toChar())
                        i = octEnd
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                if (ch.code in 32..126 || ch.code >= 160) sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun decodePdfHexString(rawHex: String, cmap: Map<Int, String>): String {
        val hex = rawHex.filter { !it.isWhitespace() }
        if (hex.isEmpty()) return ""
        val clean = if (hex.length % 2 == 1) "${hex}0" else hex
        val sb = StringBuilder()

        if (cmap.isNotEmpty() && clean.length % 4 == 0) {
            var mappedAny = false
            for (i in clean.indices step 4) {
                val code = clean.substring(i, i + 4).toIntOrNull(16) ?: continue
                val mapped = cmap[code]
                if (mapped != null) {
                    sb.append(mapped)
                    mappedAny = true
                } else if (code in 32..126) {
                    sb.append(code.toChar())
                }
            }
            if (mappedAny) return sb.toString()
            sb.setLength(0)
        }

        // Try 1-byte cmap or ASCII bytes
        for (i in clean.indices step 2) {
            val code = clean.substring(i, i + 2).toIntOrNull(16) ?: continue
            val mapped = cmap[code]
            when {
                mapped != null -> sb.append(mapped)
                code in 32..126 -> sb.append(code.toChar())
            }
        }
        return sb.toString()
    }

    // =========================================================================
    // Smart Customer Row Parser (8-Column Table + CSV + Labeled Blocks + Rows)
    // =========================================================================

    private val mobileRegex = Regex("""(?<!\d)(?:\+?91[\s-]?)?([6-9]\d{9})(?!\d)""")
    private val emailRegex = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val dateRegex = Regex(
        """\b(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{4}[/-]\d{1,2}[/-]\d{1,2}|\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[\s,-]+\d{2,4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val planRegex = Regex(
        """(\d+\s*(?:Mbps|Gbps|MBPS|GBPS|Mb|GB)(?:\s*[-/]?\s*(?:Unlimited|Unl|UL|FUP|Fiber|FTTH|Broadband|\d+\s*(?:M|Mo|Month|Months|D|Day|Days|Yr|Year)))*)""",
        RegexOption.IGNORE_CASE
    )

    private data class ColumnHeaderMap(
        val headerLineIndex: Int,
        val delimiterKind: String,
        val headerCount: Int,
        val nameIdx: Int,
        val userIdIdx: Int,
        val mobileIdx: Int,
        val emailIdx: Int,
        val addressIdx: Int,
        val planIdx: Int,
        val expiryIdx: Int,
        val activationIdx: Int,
        val srNoIdx: Int
    ) {
        val matchedCount: Int
            get() = listOf(nameIdx, userIdIdx, mobileIdx, emailIdx, addressIdx, planIdx, expiryIdx, activationIdx)
                .count { it >= 0 }
    }

    fun parseCustomersFromText(rawText: String): List<ParsedCustomerRow> {
        val lines = rawText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        // 1. Check for exact/general multi-column header table (8-column Name, User ID, Mobile, Email, Address, Plan, Expiry, Activation or CSV/TSV/Pipe)
        val tabularRows = tryParseDelimitedOrTabular(lines)
        if (tabularRows.isNotEmpty()) return deduplicateRows(tabularRows)

        // 2. Try labeled multi-line block format (User ID:, Name:, Mobile:, Email:, Plan:, Address:, Expiry:, Activation:)
        val labeledRows = tryParseLabeledBlocks(lines)
        if (labeledRows.isNotEmpty()) return deduplicateRows(labeledRows)

        // 3. Fallback: intelligent single-line / pipe-separated 8-column or heuristic row extraction
        val tableRows = parseTableRows(lines)
        return deduplicateRows(tableRows)
    }

    private fun splitLineCells(line: String, delimiterKind: String): List<String> {
        val raw = when (delimiterKind) {
            "pipe" -> line.split("|")
            "tab" -> line.split("\t")
            "comma" -> line.split(",")
            "semicolon" -> line.split(";")
            "spaces" -> line.split(Regex("""\s{2,}"""))
            else -> listOf(line)
        }
        return raw.map { it.trim().trim('"') }
    }

    private fun normalizeHeaderCell(cell: String): String {
        return cell.trim().lowercase(Locale.ROOT)
            .replace(Regex("""[_\-]+"""), " ")
            .replace(Regex("""\s+"""), " ")
    }

    private fun cleanOptionalCell(value: String): String {
        val trimmed = value.trim()
        return if (
            trimmed.equals("N/A", ignoreCase = true) ||
            trimmed.equals("NA", ignoreCase = true) ||
            trimmed.equals("null", ignoreCase = true) ||
            trimmed == "--" ||
            trimmed == "-"
        ) {
            ""
        } else {
            trimmed
        }
    }

    private fun detectHeaderRow(lines: List<String>): ColumnHeaderMap? {
        val scanLimit = lines.size.coerceAtMost(25)
        var best: ColumnHeaderMap? = null

        for (idx in 0 until scanLimit) {
            val line = lines[idx]
            val candidateKinds = buildList {
                if (line.count { it == '|' } >= 2) add("pipe")
                if (line.count { it == '\t' } >= 2) add("tab")
                if (line.count { it == ',' } >= 2) add("comma")
                if (line.count { it == ';' } >= 2) add("semicolon")
                if (Regex("""\s{2,}""").findAll(line).count() >= 2) add("spaces")
            }

            for (kind in candidateKinds) {
                val headers = splitLineCells(line, kind).map(::normalizeHeaderCell)
                if (headers.size < 3) continue

                val srNoIdx = headers.indexOfFirst {
                    it == "sr" || it == "sr no" || it == "sr.no" || it == "s.no" || it == "sno" || it == "#"
                }
                val nameIdx = headers.indexOfFirst {
                    it == "name" || it.contains("customer name") || it.contains("subscriber") || it == "full name"
                }
                val userIdIdx = headers.indexOfFirst {
                    it == "user id" || it == "userid" || it == "uid" || it == "username" ||
                        it.contains("user id") || it.contains("login") || it.contains("account id") || it == "id"
                }
                val mobileIdx = headers.indexOfFirst {
                    it.contains("mobile") || it.contains("phone") || it.contains("contact") || it == "mob" || it.contains("cell")
                }
                val emailIdx = headers.indexOfFirst {
                    it.contains("email") || it == "e mail" || it == "mail"
                }
                val addressIdx = headers.indexOfFirst {
                    it.contains("addr") || it.contains("location") || it == "area" || it.contains("locality")
                }
                val planIdx = headers.indexOfFirst {
                    it.contains("plan") || it.contains("package") || it.contains("speed") || it.contains("tariff")
                }
                val expiryIdx = headers.indexOfFirst {
                    it.contains("exp") || it.contains("valid") || it.contains("renew") || it.contains("due")
                }
                val activationIdx = headers.indexOfFirst {
                    it.contains("activ") || it.contains("start date") || it.contains("joined") || it.contains("install date")
                }

                val map = ColumnHeaderMap(
                    headerLineIndex = idx,
                    delimiterKind = kind,
                    headerCount = headers.size,
                    nameIdx = nameIdx,
                    userIdIdx = userIdIdx,
                    mobileIdx = mobileIdx,
                    emailIdx = emailIdx,
                    addressIdx = addressIdx,
                    planIdx = planIdx,
                    expiryIdx = expiryIdx,
                    activationIdx = activationIdx,
                    srNoIdx = srNoIdx
                )

                val hasCoreColumns = map.matchedCount >= 3 && (userIdIdx >= 0 || mobileIdx >= 0 || nameIdx >= 0)
                if (hasCoreColumns && (best == null || map.matchedCount > best.matchedCount)) {
                    best = map
                }
            }
        }
        return best
    }

    private fun isLikelyRepeatedHeaderOrFooter(line: String, cols: List<String>, header: ColumnHeaderMap): Boolean {
        val lower = line.lowercase(Locale.ROOT)
        if (Regex("""\b(page\s+\d+\s+of|total\s+(?:customers|subscribers|records)|generated\s+on|powered\s+by)\b""").containsMatchIn(lower)) {
            return true
        }
        val normalized = cols.map(::normalizeHeaderCell)
        var headerMatches = 0
        if (header.nameIdx in normalized.indices && normalized[header.nameIdx].contains("name")) headerMatches++
        if (header.userIdIdx in normalized.indices && (normalized[header.userIdIdx].contains("user") || normalized[header.userIdIdx] == "uid")) headerMatches++
        if (header.mobileIdx in normalized.indices && (normalized[header.mobileIdx].contains("mobile") || normalized[header.mobileIdx].contains("phone"))) headerMatches++
        if (header.emailIdx in normalized.indices && normalized[header.emailIdx].contains("email")) headerMatches++
        if (header.planIdx in normalized.indices && normalized[header.planIdx].contains("plan")) headerMatches++
        if (header.expiryIdx in normalized.indices && normalized[header.expiryIdx].contains("exp")) headerMatches++
        if (header.activationIdx in normalized.indices && normalized[header.activationIdx].contains("activ")) headerMatches++
        return headerMatches >= 3
    }

    private fun tryParseDelimitedOrTabular(lines: List<String>): List<ParsedCustomerRow> {
        val header = detectHeaderRow(lines) ?: return emptyList()
        val result = mutableListOf<ParsedCustomerRow>()

        for (rawLine in lines.drop(header.headerLineIndex + 1)) {
            val cols = splitLineCells(rawLine, header.delimiterKind)
                .let { list ->
                    // Drop empty trailing artifact if trailing delimiter
                    if (list.isNotEmpty() && list.last().isBlank() && list.size > header.headerCount) list.dropLast(1) else list
                }
            if (cols.size < 2) continue
            if (isLikelyRepeatedHeaderOrFooter(rawLine, cols, header)) continue

            // Exact column alignment (e.g. 8 columns -> 8 cells)
            if (cols.size == header.headerCount) {
                val mobileRaw = header.mobileIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                val mobile = mobileRegex.find(mobileRaw)?.groupValues?.get(1)
                    ?: mobileRaw.filter { it.isDigit() }.takeLast(10)
                val name = header.nameIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                val uidRaw = header.userIdIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                val emailRaw = header.emailIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                val email = emailRegex.find(emailRaw)?.value ?: emailRaw
                val address = header.addressIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                val plan = header.planIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                val expiry = header.expiryIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                    .let { dateRegex.find(it)?.value ?: it }
                val activation = header.activationIdx.takeIf { it in cols.indices }?.let { cleanOptionalCell(cols[it]) }.orEmpty()
                    .let { dateRegex.find(it)?.value ?: it }

                if (uidRaw.isBlank() && mobile.length != 10 && name.isBlank()) continue
                val finalUid = uidRaw.ifBlank { if (mobile.length == 10) "cust_$mobile" else "" }
                if (finalUid.isNotBlank()) {
                    result.add(
                        ParsedCustomerRow(
                            userId = finalUid,
                            name = name.ifBlank { finalUid },
                            mobile = mobile,
                            email = email,
                            plan = plan,
                            address = address,
                            expiryDate = expiry,
                            activationDate = activation
                        )
                    )
                }
            } else {
                // Shifted cell count (e.g., blank Email/Address column skipped by PDF spacing): classify cells smartly
                parseShiftedRowWithHeaderHints(cols, header)?.let { result.add(it) }
            }
        }
        return result
    }

    private fun parseShiftedRowWithHeaderHints(
        rawCols: List<String>,
        header: ColumnHeaderMap
    ): ParsedCustomerRow? {
        val cols = rawCols.map(::cleanOptionalCell).filter { it.isNotBlank() }
        if (cols.size < 2) return null

        var mobile = ""
        var email = ""
        var uid = ""
        var name = ""
        var plan = ""
        val dates = mutableListOf<String>()
        val otherText = mutableListOf<String>()

        cols.forEachIndexed { idx, cell ->
            when {
                idx == header.srNoIdx && Regex("""^\d{1,4}$""").matches(cell) -> Unit
                mobile.isBlank() && mobileRegex.containsMatchIn(cell) && cell.filter { it.isDigit() }.length <= 13 -> {
                    mobile = mobileRegex.find(cell)?.groupValues?.get(1) ?: cell.filter { it.isDigit() }.takeLast(10)
                }
                email.isBlank() && emailRegex.containsMatchIn(cell) -> {
                    email = emailRegex.find(cell)?.value.orEmpty()
                }
                dateRegex.matches(cell) || (dateRegex.containsMatchIn(cell) && cell.length <= 24) -> {
                    dates.add(dateRegex.find(cell)?.value ?: cell)
                }
                plan.isBlank() && planRegex.containsMatchIn(cell) -> {
                    plan = cell
                }
                else -> otherText.add(cell)
            }
        }

        val nameBeforeUid = header.nameIdx >= 0 && header.userIdIdx >= 0 && header.nameIdx < header.userIdIdx
        val remainingForAddr = mutableListOf<String>()

        for (cell in otherText) {
            val looksLikeUidToken = Regex("""^[A-Za-z0-9._@-]{3,36}$""").matches(cell) && !cell.contains(" ")
            when {
                nameBeforeUid -> {
                    when {
                        name.isBlank() && !looksLikeUidToken -> name = cell
                        uid.isBlank() && looksLikeUidToken -> uid = cell
                        name.isBlank() -> name = cell
                        else -> remainingForAddr.add(cell)
                    }
                }
                else -> {
                    when {
                        uid.isBlank() && looksLikeUidToken -> uid = cell
                        name.isBlank() -> name = cell
                        else -> remainingForAddr.add(cell)
                    }
                }
            }
        }

        if (uid.isBlank() && mobile.length != 10 && name.isBlank()) return null
        val finalUid = uid.ifBlank { if (mobile.length == 10) "cust_$mobile" else "" }
        if (finalUid.isBlank()) return null

        val activationBeforeExpiry = header.activationIdx >= 0 && header.expiryIdx >= 0 && header.activationIdx < header.expiryIdx
        val expiry = when {
            dates.size >= 2 && activationBeforeExpiry -> dates[1]
            dates.isNotEmpty() -> dates[0]
            else -> ""
        }
        val activation = when {
            dates.size >= 2 && activationBeforeExpiry -> dates[0]
            dates.size >= 2 -> dates[1]
            else -> ""
        }

        return ParsedCustomerRow(
            userId = finalUid,
            name = name.ifBlank { finalUid },
            mobile = mobile,
            email = email,
            plan = plan,
            address = remainingForAddr.joinToString(", "),
            expiryDate = expiry,
            activationDate = activation
        )
    }

    private fun tryParseLabeledBlocks(lines: List<String>): List<ParsedCustomerRow> {
        val labelRegex = Regex(
            """^(user\s*id|userid|uid|login|account\s*id|customer\s*name|subscriber\s*name|full\s*name|name|mobile(?:\s*no\.?|\s*number)?|phone(?:\s*no\.?|\s*number)?|contact|e?-?mail(?:\s*id)?|plan(?:\s*/\s*speed|\s*name)?|package|speed|address|installation\s*address|area|expiry(?:\s*date)?|valid\s*(?:till|upto|until)|renewal\s*date|activation(?:\s*date)?|activated\s*(?:on|date)?|start\s*date)\s*[:=-]\s*(.+)$""",
            RegexOption.IGNORE_CASE
        )
        var labelHits = 0
        val results = mutableListOf<ParsedCustomerRow>()

        var curUid = ""
        var curName = ""
        var curMobile = ""
        var curEmail = ""
        var curPlan = ""
        var curAddr = ""
        var curExp = ""
        var curAct = ""

        fun flush() {
            if (curUid.isNotBlank() || curMobile.length == 10 || (curName.isNotBlank() && curPlan.isNotBlank())) {
                val resolvedUid = curUid.ifBlank { if (curMobile.length == 10) "cust_$curMobile" else "" }
                if (resolvedUid.isNotBlank()) {
                    results.add(
                        ParsedCustomerRow(
                            userId = resolvedUid,
                            name = curName.ifBlank { resolvedUid },
                            mobile = curMobile,
                            email = curEmail,
                            plan = curPlan,
                            address = curAddr,
                            expiryDate = curExp,
                            activationDate = curAct
                        )
                    )
                }
            }
            curUid = ""
            curName = ""
            curMobile = ""
            curEmail = ""
            curPlan = ""
            curAddr = ""
            curExp = ""
            curAct = ""
        }

        for (line in lines) {
            val m = labelRegex.find(line)
            if (m == null) continue
            labelHits++
            val key = m.groupValues[1].lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ").trim()
            val value = cleanOptionalCell(m.groupValues[2])

            when {
                key in listOf("user id", "userid", "uid", "login", "account id") -> {
                    if (curUid.isNotBlank() || curMobile.isNotBlank() || curName.isNotBlank()) flush()
                    curUid = value.substringBefore(" ").trim()
                }
                key in listOf("customer name", "subscriber name", "full name", "name") -> {
                    if (curName.isNotBlank() && curUid.isNotBlank()) flush()
                    curName = value
                }
                key.startsWith("mobile") || key.startsWith("phone") || key == "contact" -> {
                    curMobile = mobileRegex.find(value)?.groupValues?.get(1)
                        ?: value.filter { it.isDigit() }.takeLast(10)
                }
                key.contains("mail") -> {
                    curEmail = emailRegex.find(value)?.value ?: value
                }
                key.startsWith("plan") || key == "package" || key == "speed" -> {
                    curPlan = value
                }
                key.contains("address") || key == "area" -> {
                    curAddr = value
                }
                key.startsWith("expiry") || key.startsWith("valid") || key.startsWith("renewal") -> {
                    curExp = dateRegex.find(value)?.value ?: value
                }
                key.startsWith("activ") || key.startsWith("start") -> {
                    curAct = dateRegex.find(value)?.value ?: value
                }
            }
        }
        flush()

        return if (labelHits >= 2) results else emptyList()
    }

    private fun parseTableRows(lines: List<String>): List<ParsedCustomerRow> {
        val headerNoise = Regex(
            """\b(sr\.?\s*no|user\s*id.*name|customer\s*list|page\s+\d+\s+of|total\s+customers|generated\s+on|powered\s+by)\b""",
            RegexOption.IGNORE_CASE
        )
        val results = mutableListOf<ParsedCustomerRow>()

        for (rawLine in lines) {
            if (headerNoise.containsMatchIn(rawLine)) continue
            val mobMatch = mobileRegex.find(rawLine) ?: continue
            val mobile = mobMatch.groupValues[1]

            // Split by pipe if table columns were preserved, otherwise work with tokens
            val cells = if (rawLine.contains("|")) {
                rawLine.split("|").map { it.trim() }
            } else {
                emptyList()
            }

            // Positional 8-column fallback: Name | User ID | Mobile | Email | Address | Plan | Expiry | Activation
            if (cells.size == 8 && mobileRegex.containsMatchIn(cells[2])) {
                val name = cleanOptionalCell(cells[0])
                val uid = cleanOptionalCell(cells[1]).ifBlank { "cust_$mobile" }
                val email = cleanOptionalCell(cells[3]).let { emailRegex.find(it)?.value ?: it }
                val address = cleanOptionalCell(cells[4])
                val plan = cleanOptionalCell(cells[5])
                val expiry = cleanOptionalCell(cells[6]).let { dateRegex.find(it)?.value ?: it }
                val activation = cleanOptionalCell(cells[7]).let { dateRegex.find(it)?.value ?: it }
                results.add(
                    ParsedCustomerRow(
                        userId = uid,
                        name = name.ifBlank { uid },
                        mobile = mobile,
                        email = email,
                        plan = plan,
                        address = address,
                        expiryDate = expiry,
                        activationDate = activation
                    )
                )
                continue
            }

            val nonEmptyCells = cells.map(::cleanOptionalCell).filter { it.isNotBlank() }
            if (nonEmptyCells.size >= 3) {
                var uid = ""
                var name = ""
                var email = ""
                var plan = ""
                var exp = ""
                var act = ""
                val addrParts = mutableListOf<String>()

                for (cell in nonEmptyCells) {
                    val lower = cell.lowercase(Locale.ROOT)
                    when {
                        Regex("""^\d{1,4}$""").matches(cell) -> continue // Sr No
                        mobileRegex.containsMatchIn(cell) && cell.filter { it.isDigit() }.length <= 13 -> continue
                        email.isBlank() && emailRegex.containsMatchIn(cell) -> {
                            email = emailRegex.find(cell)?.value.orEmpty()
                        }
                        dateRegex.containsMatchIn(cell) && cell.length <= 24 -> {
                            val d = dateRegex.find(cell)?.value.orEmpty()
                            if (exp.isBlank()) exp = d else if (act.isBlank()) act = d
                        }
                        planRegex.containsMatchIn(cell) && plan.isBlank() -> {
                            plan = cell
                        }
                        uid.isBlank() && Regex("""^[a-zA-Z0-9._@-]{3,32}$""").matches(cell) -> {
                            uid = cell
                        }
                        name.isBlank() && !lower.contains("road") && !lower.contains("nagar") && !lower.contains("east") && !lower.contains("west") -> {
                            name = cell
                        }
                        else -> addrParts.add(cell)
                    }
                }
                val resolvedUid = uid.ifBlank { "cust_$mobile" }
                results.add(
                    ParsedCustomerRow(
                        userId = resolvedUid,
                        name = name.ifBlank { resolvedUid },
                        mobile = mobile,
                        email = email,
                        plan = plan,
                        address = addrParts.joinToString(", "),
                        expiryDate = exp,
                        activationDate = act
                    )
                )
            } else {
                val emailMatch = emailRegex.find(rawLine)
                val email = emailMatch?.value.orEmpty()
                val allDates = dateRegex.findAll(rawLine).map { it.value }.toList()
                val exp = allDates.getOrNull(0).orEmpty()
                val act = allDates.getOrNull(1).orEmpty()
                val plan = planRegex.find(rawLine)?.value.orEmpty()

                var remainder = rawLine
                    .replace(mobMatch.value, " ")
                    .let { if (email.isNotBlank()) it.replace(email, " ") else it }
                    .let { s ->
                        var out = s
                        allDates.forEach { d -> out = out.replace(d, " ") }
                        out
                    }
                    .let { if (plan.isNotBlank()) it.replace(plan, " ") else it }
                    .replace(Regex("""^\s*\d{1,4}[.)]?\s+"""), "")
                    .replace(Regex("""\s+"""), " ")
                    .trim()

                val tokens = remainder.split(" ").filter { it.isNotBlank() }
                val firstTok = tokens.firstOrNull().orEmpty()
                val looksLikeUserId = Regex("""^[a-zA-Z0-9._@-]{3,28}$""").matches(firstTok) &&
                    (firstTok.any { it.isDigit() } || firstTok.contains("_") || firstTok.contains(".") || firstTok == firstTok.lowercase(Locale.ROOT))

                val uid = if (looksLikeUserId) firstTok else "cust_$mobile"
                val afterUid = if (looksLikeUserId) tokens.drop(1) else tokens

                // Take first 2-3 alphabetic words as Name, rest as Address
                val nameWords = mutableListOf<String>()
                val addrWords = mutableListOf<String>()
                var inAddress = false
                for (w in afterUid) {
                    val isAddrTrigger = w.contains(",") || w.any { it.isDigit() } ||
                        w.lowercase(Locale.ROOT) in setOf("near", "opp", "road", "rd", "nagar", "colony", "apt", "flat", "floor", "east", "west", "kalyan", "thane", "mumbai")
                    if (!inAddress && !isAddrTrigger && nameWords.size < 3) {
                        nameWords.add(w)
                    } else {
                        inAddress = true
                        addrWords.add(w)
                    }
                }

                val name = nameWords.joinToString(" ").trim().ifBlank { uid }
                val address = addrWords.joinToString(" ").trim().trim(',', '-')

                results.add(
                    ParsedCustomerRow(
                        userId = uid,
                        name = name,
                        mobile = mobile,
                        email = email,
                        plan = plan,
                        address = address,
                        expiryDate = exp,
                        activationDate = act
                    )
                )
            }
        }
        return results
    }

    private fun deduplicateRows(rows: List<ParsedCustomerRow>): List<ParsedCustomerRow> {
        val map = linkedMapOf<String, ParsedCustomerRow>()
        for (row in rows) {
            val key = row.cleanUserId.lowercase(Locale.ROOT)
            if (key.isBlank()) continue
            val existing = map[key]
            if (existing == null) {
                map[key] = row
            } else {
                map[key] = existing.copy(
                    name = existing.name.ifBlank { row.name },
                    mobile = existing.normalizedMobile.takeIf { it.length == 10 } ?: row.mobile,
                    email = existing.email.ifBlank { row.email },
                    plan = existing.plan.ifBlank { row.plan },
                    address = existing.address.ifBlank { row.address },
                    expiryDate = existing.expiryDate.ifBlank { row.expiryDate },
                    activationDate = existing.activationDate.ifBlank { row.activationDate }
                )
            }
        }
        return map.values.toList()
    }

    /**
     * Matches a parsed PDF subscriber row against live ONUs from `olt_onus_v2`
     * by `userId` / `name` / `mobile` compared against `onu.displayDescription`, preferring Online ONUs on ties.
     */
    fun matchBestOltOnu(
        row: ParsedCustomerRow,
        allOnus: List<OltOnuItem>
    ): OltOnuItem? {
        if (allOnus.isEmpty()) return null
        val assigned = allOnus.filter { !it.isUnassignedDescription }
        if (assigned.isEmpty()) return null

        val sortedByOnline = assigned.sortedByDescending { it.isOnline }
        val uidLower = row.cleanUserId.trim().lowercase(Locale.ROOT)
        val rawUidLower = row.userId.trim().lowercase(Locale.ROOT)
        val uidCompact = uidLower.replace(Regex("""[^a-z0-9]"""), "")
        val nameLower = row.name.trim().lowercase(Locale.ROOT)
        val nameCompact = nameLower.replace(Regex("""[^a-z0-9]"""), "")
        val mob10 = row.normalizedMobile

        val uidCandidates = listOf(uidLower, rawUidLower).filter { it.length >= 3 }.distinct()

        // 1. Exact description == userId
        if (uidCandidates.isNotEmpty()) {
            sortedByOnline.firstOrNull { onu ->
                val desc = onu.displayDescription.lowercase(Locale.ROOT)
                uidCandidates.any { desc == it } ||
                    (uidCompact.length >= 4 && desc.replace(Regex("""[^a-z0-9]"""), "") == uidCompact)
            }?.let { return it }
        }

        // 2. Exact description == customer name
        if (nameLower.length >= 4 && !nameLower.equals("customer", ignoreCase = true)) {
            sortedByOnline.firstOrNull { onu ->
                val desc = onu.displayDescription.lowercase(Locale.ROOT)
                desc == nameLower || (nameCompact.length >= 5 && desc.replace(Regex("""[^a-z0-9]"""), "") == nameCompact)
            }?.let { return it }
        }

        // 3. Description contains userId or mobile
        if (uidCandidates.isNotEmpty()) {
            sortedByOnline.firstOrNull { onu ->
                val desc = onu.displayDescription.lowercase(Locale.ROOT)
                uidCandidates.any { desc.contains(it) || (desc.length >= 4 && it.contains(desc)) }
            }?.let { return it }
        }

        if (mob10.length == 10) {
            sortedByOnline.firstOrNull { onu ->
                onu.displayDescription.filter { it.isDigit() }.contains(mob10)
            }?.let { return it }
        }

        // 4. Description contains full customer name or all significant name words
        if (nameLower.length >= 4 && !nameLower.equals("customer", ignoreCase = true)) {
            sortedByOnline.firstOrNull { onu ->
                val desc = onu.displayDescription.lowercase(Locale.ROOT)
                desc.contains(nameLower)
            }?.let { return it }

            val words = nameLower.split(Regex("""\s+""")).filter { it.length >= 3 }
            if (words.size >= 2) {
                sortedByOnline.firstOrNull { onu ->
                    val desc = onu.displayDescription.lowercase(Locale.ROOT)
                    words.all { desc.contains(it) }
                }?.let { return it }
            }
        }

        return null
    }
}
