package com.oneclick.adminsync.pdf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import kotlin.math.abs

data class ParsedCustomerRow(
    val localId: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val name: String = "",
    val mobile: String = "",
    val plan: String = "",
    val address: String = "",
    val expiryDate: String = "",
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

    fun extractAndParse(context: Context, uri: Uri): PdfExtractResult {
        val resolver = context.contentResolver
        val fileName = resolveFileName(context, uri)
        val mime = resolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to read selected file.")

        if (bytes.isEmpty()) {
            throw IllegalStateException("Selected file is empty.")
        }

        val isPdf = mime.contains("pdf") ||
            fileName.lowercase(Locale.ROOT).endsWith(".pdf") ||
            (bytes.size >= 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF")

        val (rawText, pageCount) = if (isPdf) {
            extractTextFromPdfBytes(bytes)
        } else {
            String(bytes, Charsets.UTF_8) to 1
        }

        val parsedRows = parseCustomersFromText(rawText)
        val warning = when {
            isPdf && rawText.isBlank() ->
                "No embedded text found in this PDF (it may be a scanned image PDF). You can add customer rows manually below or upload a text-based PDF export."
            parsedRows.isEmpty() ->
                "Text was extracted, but no structured customer rows were matched automatically. Review the extracted text or add rows manually."
            else -> null
        }

        return PdfExtractResult(
            fileName = fileName,
            pageCount = pageCount.coerceAtLeast(1),
            rawText = rawText,
            rows = parsedRows,
            warning = warning
        )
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
    // Pure-Kotlin PDF Text Extractor (FlateDecode + ToUnicode CMap + Tj/TJ)
    // =========================================================================

    private fun extractTextFromPdfBytes(pdfBytes: ByteArray): Pair<String, Int> {
        val rawLatin1 = String(pdfBytes, Charsets.ISO_8859_1)
        val pageCount = Regex("""/Type\s*/Page\b(?!s)""").findAll(rawLatin1).count().coerceAtLeast(1)

        // Collect all decompressed streams
        val streams = mutableListOf<String>()
        val cmap = mutableMapOf<Int, String>()
        val streamMarker = "stream"
        val endStreamMarker = "endstream"

        var searchPos = 0
        while (searchPos < pdfBytes.size) {
            val sIdx = indexOfAscii(pdfBytes, streamMarker, searchPos)
            if (sIdx < 0) break

            // Ensure marker is standalone token ("stream" followed by \r\n or \n)
            val prevChar = if (sIdx > 0) pdfBytes[sIdx - 1].toInt().toChar() else '\n'
            var dataStart = sIdx + streamMarker.length
            if (prevChar.isLetterOrDigit() || dataStart >= pdfBytes.size) {
                searchPos = sIdx + 1
                continue
            }
            if (pdfBytes[dataStart] == '\r'.code.toByte()) {
                dataStart++
                if (dataStart < pdfBytes.size && pdfBytes[dataStart] == '\n'.code.toByte()) dataStart++
            } else if (pdfBytes[dataStart] == '\n'.code.toByte()) {
                dataStart++
            } else {
                searchPos = sIdx + 1
                continue
            }

            val eIdx = indexOfAscii(pdfBytes, endStreamMarker, dataStart)
            if (eIdx < 0) break

            var dataEnd = eIdx
            if (dataEnd > dataStart && pdfBytes[dataEnd - 1] == '\n'.code.toByte()) dataEnd--
            if (dataEnd > dataStart && pdfBytes[dataEnd - 1] == '\r'.code.toByte()) dataEnd--

            val headerStart = (sIdx - 512).coerceAtLeast(0)
            val dictHeader = String(pdfBytes, headerStart, sIdx - headerStart, Charsets.ISO_8859_1)
            val isImage = dictHeader.contains("/Subtype /Image") || dictHeader.contains("/Subtype/Image")
            if (!isImage && dataEnd > dataStart) {
                val slice = pdfBytes.copyOfRange(dataStart, dataEnd)
                val decodedBytes = if (dictHeader.contains("FlateDecode")) {
                    inflateBytes(slice) ?: slice
                } else {
                    slice
                }
                val textStream = String(decodedBytes, Charsets.ISO_8859_1)
                if (textStream.contains("begincmap") || textStream.contains("beginbfchar") || textStream.contains("beginbfrange")) {
                    parseToUnicodeCMap(textStream, cmap)
                } else if (textStream.contains("BT") && (textStream.contains("Tj") || textStream.contains("TJ"))) {
                    streams.add(textStream)
                }
            }
            searchPos = eIdx + endStreamMarker.length
        }

        val allLines = mutableListOf<String>()
        for (content in streams) {
            val extractedLines = extractLinesFromContentStream(content, cmap)
            allLines.addAll(extractedLines)
        }

        // Fallback: if no BT..ET lines were extracted, look for readable ASCII lines inside raw streams
        val finalText = allLines
            .map { it.replace(Regex("""\s+"""), " ").trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")

        return finalText to pageCount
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
            // Format: <start> <end> <destStart>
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
    // Smart Customer Row Parser (CSV + Labeled Blocks + Table Rows)
    // =========================================================================

    private val mobileRegex = Regex("""(?<!\d)(?:\+?91[\s-]?)?([6-9]\d{9})(?!\d)""")
    private val dateRegex = Regex(
        """\b(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{4}[/-]\d{1,2}[/-]\d{1,2}|\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*[\s,-]+\d{2,4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val planRegex = Regex(
        """(\d+\s*(?:Mbps|Gbps|MBPS|GBPS|Mb|GB)(?:\s*[-/]?\s*(?:Unlimited|Unl|UL|FUP|Fiber|FTTH|Broadband|\d+\s*(?:M|Mo|Month|Months|D|Day|Days|Yr|Year)))*)""",
        RegexOption.IGNORE_CASE
    )

    fun parseCustomersFromText(rawText: String): List<ParsedCustomerRow> {
        val lines = rawText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        // 1. Check if CSV/TSV with clear header
        val csvRows = tryParseDelimited(lines)
        if (csvRows.isNotEmpty()) return deduplicateRows(csvRows)

        // 2. Try labeled multi-line block format (User ID:, Name:, Mobile:, Plan:, Address:, Expiry:)
        val labeledRows = tryParseLabeledBlocks(lines)
        if (labeledRows.isNotEmpty()) return deduplicateRows(labeledRows)

        // 3. Fallback: intelligent single-line / pipe-separated table row extraction
        val tableRows = parseTableRows(lines)
        return deduplicateRows(tableRows)
    }

    private fun tryParseDelimited(lines: List<String>): List<ParsedCustomerRow> {
        val first = lines.firstOrNull() ?: return emptyList()
        val delimiter = when {
            first.count { it == ',' } >= 2 -> ","
            first.count { it == '\t' } >= 2 -> "\t"
            first.count { it == ';' } >= 2 -> ";"
            else -> return emptyList()
        }
        val headers = first.split(delimiter).map { it.trim().lowercase(Locale.ROOT).replace("\"", "") }
        val userIdIdx = headers.indexOfFirst { it.contains("user") || it.contains("uid") || it == "id" || it.contains("login") }
        val nameIdx = headers.indexOfFirst { it.contains("name") || it.contains("subscriber") || it.contains("customer") }
        val mobileIdx = headers.indexOfFirst { it.contains("mobile") || it.contains("phone") || it.contains("contact") || it.contains("cell") }
        val planIdx = headers.indexOfFirst { it.contains("plan") || it.contains("package") || it.contains("speed") || it.contains("tariff") }
        val addrIdx = headers.indexOfFirst { it.contains("addr") || it.contains("area") || it.contains("location") || it.contains("locality") }
        val expIdx = headers.indexOfFirst { it.contains("exp") || it.contains("valid") || it.contains("renew") || it.contains("due") }

        if (mobileIdx < 0 && userIdIdx < 0 && nameIdx < 0) return emptyList()

        val result = mutableListOf<ParsedCustomerRow>()
        for (line in lines.drop(1)) {
            val cols = line.split(delimiter).map { it.trim().trim('"') }
            val mobile = mobileIdx.takeIf { it in cols.indices }?.let { cols[it] }.orEmpty()
                .let { mobileRegex.find(it)?.groupValues?.get(1) ?: it.filter { c -> c.isDigit() }.takeLast(10) }
            val name = nameIdx.takeIf { it in cols.indices }?.let { cols[it] }.orEmpty()
            val uidRaw = userIdIdx.takeIf { it in cols.indices }?.let { cols[it] }.orEmpty()
            val plan = planIdx.takeIf { it in cols.indices }?.let { cols[it] }.orEmpty()
            val addr = addrIdx.takeIf { it in cols.indices }?.let { cols[it] }.orEmpty()
            val exp = expIdx.takeIf { it in cols.indices }?.let { cols[it] }.orEmpty()

            if (uidRaw.isBlank() && mobile.length != 10 && name.isBlank()) continue
            val finalUid = uidRaw.ifBlank { if (mobile.length == 10) "cust_$mobile" else "" }
            if (finalUid.isNotBlank()) {
                result.add(
                    ParsedCustomerRow(
                        userId = finalUid,
                        name = name.ifBlank { finalUid },
                        mobile = mobile,
                        plan = plan,
                        address = addr,
                        expiryDate = exp
                    )
                )
            }
        }
        return result
    }

    private fun tryParseLabeledBlocks(lines: List<String>): List<ParsedCustomerRow> {
        val labelRegex = Regex(
            """^(user\s*id|userid|uid|login|account\s*id|customer\s*name|subscriber\s*name|full\s*name|name|mobile(?:\s*no\.?|\s*number)?|phone(?:\s*no\.?|\s*number)?|contact|plan(?:\s*/\s*speed|\s*name)?|package|speed|address|installation\s*address|area|expiry(?:\s*date)?|valid\s*(?:till|upto|until)|renewal\s*date)\s*[:=-]\s*(.+)$""",
            RegexOption.IGNORE_CASE
        )
        var labelHits = 0
        val results = mutableListOf<ParsedCustomerRow>()

        var curUid = ""
        var curName = ""
        var curMobile = ""
        var curPlan = ""
        var curAddr = ""
        var curExp = ""

        fun flush() {
            if (curUid.isNotBlank() || curMobile.length == 10 || (curName.isNotBlank() && curPlan.isNotBlank())) {
                val resolvedUid = curUid.ifBlank { if (curMobile.length == 10) "cust_$curMobile" else "" }
                if (resolvedUid.isNotBlank()) {
                    results.add(
                        ParsedCustomerRow(
                            userId = resolvedUid,
                            name = curName.ifBlank { resolvedUid },
                            mobile = curMobile,
                            plan = curPlan,
                            address = curAddr,
                            expiryDate = curExp
                        )
                    )
                }
            }
            curUid = ""
            curName = ""
            curMobile = ""
            curPlan = ""
            curAddr = ""
            curExp = ""
        }

        for (line in lines) {
            val m = labelRegex.find(line)
            if (m == null) continue
            labelHits++
            val key = m.groupValues[1].lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ").trim()
            val value = m.groupValues[2].trim()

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
                key.startsWith("plan") || key == "package" || key == "speed" -> {
                    curPlan = value
                }
                key.contains("address") || key == "area" -> {
                    curAddr = value
                }
                key.startsWith("expiry") || key.startsWith("valid") || key.startsWith("renewal") -> {
                    curExp = dateRegex.find(value)?.value ?: value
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
                rawLine.split("|").map { it.trim() }.filter { it.isNotBlank() }
            } else {
                emptyList()
            }

            if (cells.size >= 3) {
                var uid = ""
                var name = ""
                var plan = ""
                var exp = ""
                val addrParts = mutableListOf<String>()

                for (cell in cells) {
                    val lower = cell.lowercase(Locale.ROOT)
                    when {
                        Regex("""^\d{1,4}$""").matches(cell) -> continue // Sr No
                        mobileRegex.containsMatchIn(cell) && cell.filter { it.isDigit() }.length <= 13 -> continue
                        dateRegex.containsMatchIn(cell) && exp.isBlank() && cell.length <= 24 -> {
                            exp = dateRegex.find(cell)?.value.orEmpty()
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
                        plan = plan,
                        address = addrParts.joinToString(", "),
                        expiryDate = exp
                    )
                )
            } else {
                val exp = dateRegex.find(rawLine)?.value.orEmpty()
                val plan = planRegex.find(rawLine)?.value.orEmpty()

                var remainder = rawLine
                    .replace(mobMatch.value, " ")
                    .let { if (exp.isNotBlank()) it.replace(exp, " ") else it }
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
                        plan = plan,
                        address = address,
                        expiryDate = exp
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
                    plan = existing.plan.ifBlank { row.plan },
                    address = existing.address.ifBlank { row.address },
                    expiryDate = existing.expiryDate.ifBlank { row.expiryDate }
                )
            }
        }
        return map.values.toList()
    }
}
