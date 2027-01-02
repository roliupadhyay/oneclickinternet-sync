package com.oneclick.adminsync.ui.dashboard

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface PreviewFileSource {
    val title: String
    val subtitle: String
    val suggestedFileName: String

    data class LocalFile(
        val file: File,
        override val title: String,
        override val subtitle: String = "",
        val mimeType: String = "application/pdf",
        override val suggestedFileName: String = file.name,
        val isPdfHint: Boolean = true,
        val shareSubject: String = title,
        val shareText: String = "",
        val downloadsSubfolder: String = "OneClickAdmin_Sync"
    ) : PreviewFileSource

    data class RemoteOrDataUrl(
        val url: String,
        override val title: String,
        override val subtitle: String = "",
        val mimeTypeHint: String = "",
        override val suggestedFileName: String = "document",
        val isPdfHint: Boolean = false,
        val shareSubject: String = title,
        val shareText: String = "",
        val downloadsSubfolder: String = "OneClickAdmin_Sync"
    ) : PreviewFileSource

    data class ContentUri(
        val uri: Uri,
        override val title: String,
        override val subtitle: String = "",
        val mimeTypeHint: String = "",
        override val suggestedFileName: String = "attachment",
        val shareSubject: String = title,
        val shareText: String = "",
        val downloadsSubfolder: String = "OneClickAdmin_Sync"
    ) : PreviewFileSource
}

enum class PreviewContentKind {
    PDF,
    IMAGE,
    TEXT,
    BINARY_FILE
}

data class LoadedPreviewFile(
    val file: File,
    val contentKind: PreviewContentKind,
    val mimeType: String,
    val displayName: String,
    val sizeBytes: Long,
    val bitmap: Bitmap? = null,
    val pdfPageCount: Int = 0,
    val textSnippet: String? = null,
    val shareSubject: String = displayName,
    val shareText: String = "",
    val downloadsSubfolder: String = "OneClickAdmin_Sync",
    val sourceUrl: String = ""
)

data class CreateDocumentRequest(
    val fileName: String,
    val mimeType: String
)

/**
 * Native Android SAF "Save As" contract (Intent.ACTION_CREATE_DOCUMENT) supporting any exact MIME type
 * and pre-filled suggested file name so users can pick the exact destination folder and filename.
 */
class CreateDocumentWithMimeContract : ActivityResultContract<CreateDocumentRequest, Uri?>() {
    override fun createIntent(context: Context, input: CreateDocumentRequest): Intent {
        return Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_TITLE, input.fileName)
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == Activity.RESULT_OK) intent?.data else null
    }
}

private val previewHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

suspend fun loadPreviewFile(
    context: Context,
    source: PreviewFileSource
): Result<LoadedPreviewFile> = withContext(Dispatchers.IO) {
    try {
        when (source) {
            is PreviewFileSource.LocalFile -> {
                if (!source.file.exists() || source.file.length() <= 0L) {
                    return@withContext Result.failure(IllegalStateException("File not found or empty."))
                }
                val bytesHead = source.file.inputStream().use { input ->
                    val buf = ByteArray(16)
                    val read = input.read(buf)
                    if (read > 0) buf.copyOf(read) else ByteArray(0)
                }
                val isPdf = hasPdfMagicHeader(bytesHead) ||
                    source.mimeType.contains("pdf", ignoreCase = true) ||
                    source.file.name.endsWith(".pdf", ignoreCase = true) ||
                    source.isPdfHint
                inspectLocalFileForPreview(
                    file = source.file,
                    mimeHint = if (isPdf) "application/pdf" else source.mimeType,
                    displayName = source.suggestedFileName.ifBlank { source.file.name },
                    shareSubject = source.shareSubject,
                    shareText = source.shareText,
                    downloadsSubfolder = source.downloadsSubfolder
                )
            }

            is PreviewFileSource.ContentUri -> {
                val dir = File(context.cacheDir, "preview_cache").apply { mkdirs() }
                var resolvedName = source.suggestedFileName.ifBlank { "attachment" }
                try {
                    context.contentResolver.query(
                        source.uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) {
                                cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { resolvedName = it }
                            }
                        }
                    }
                } catch (_: Exception) {
                }
                val detectedMime = context.contentResolver.getType(source.uri).orEmpty().ifBlank { source.mimeTypeHint }
                val safeName = sanitizePreviewFileName(resolvedName)
                val outFile = File(dir, "${System.currentTimeMillis()}_$safeName")
                context.contentResolver.openInputStream(source.uri)?.use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file."))
                inspectLocalFileForPreview(
                    file = outFile,
                    mimeHint = detectedMime,
                    displayName = resolvedName,
                    shareSubject = source.shareSubject,
                    shareText = source.shareText,
                    downloadsSubfolder = source.downloadsSubfolder
                )
            }

            is PreviewFileSource.RemoteOrDataUrl -> {
                val rawUrl = source.url.trim()
                if (rawUrl.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("No valid file URL or embedded data found."))
                }
                val dir = File(context.cacheDir, "preview_cache").apply { mkdirs() }
                val bytes: ByteArray
                var detectedMime: String

                if (rawUrl.startsWith("data:", ignoreCase = true)) {
                    val commaIdx = rawUrl.indexOf(',')
                    if (commaIdx <= 0) {
                        return@withContext Result.failure(IllegalArgumentException("Malformed embedded document data."))
                    }
                    val header = rawUrl.substring(5, commaIdx)
                    detectedMime = header.substringBefore(';').lowercase(Locale.ROOT).ifBlank {
                        source.mimeTypeHint.ifBlank { if (source.isPdfHint) "application/pdf" else "image/jpeg" }
                    }
                    bytes = Base64.decode(rawUrl.substring(commaIdx + 1), Base64.DEFAULT)
                } else {
                    val request = Request.Builder().url(rawUrl).build()
                    previewHttpClient.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            return@withContext Result.failure(IllegalStateException("Server returned HTTP ${resp.code}"))
                        }
                        detectedMime = resp.header("Content-Type")
                            ?.substringBefore(';')
                            ?.trim()
                            ?.lowercase(Locale.ROOT)
                            .orEmpty()
                            .ifBlank { source.mimeTypeHint }
                        bytes = resp.body?.bytes() ?: ByteArray(0)
                    }
                }

                if (bytes.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Downloaded file is empty."))
                }

                val isPdf = hasPdfMagicHeader(bytes) ||
                    detectedMime.contains("pdf", ignoreCase = true) ||
                    source.isPdfHint ||
                    source.suggestedFileName.endsWith(".pdf", ignoreCase = true)

                val finalMime = resolveFinalMimeType(
                    bytes = bytes,
                    mimeHint = detectedMime,
                    fileName = source.suggestedFileName,
                    isPdf = isPdf
                )
                val ext = resolveExtensionForMimeOrName(finalMime, source.suggestedFileName, isPdf)
                val baseName = sanitizePreviewFileName(source.suggestedFileName).substringBeforeLast('.')
                    .ifBlank { "oneclick_file" }
                    .take(48)
                val outFile = File(dir, "${baseName}_${rawUrl.hashCode().toUInt()}.$ext")
                FileOutputStream(outFile).use { it.write(bytes) }

                val displayName = ensureFileNameExtension(
                    name = source.suggestedFileName.ifBlank { "$baseName.$ext" },
                    ext = ext
                )

                inspectLocalFileForPreview(
                    file = outFile,
                    mimeHint = finalMime,
                    displayName = displayName,
                    shareSubject = source.shareSubject,
                    shareText = source.shareText,
                    downloadsSubfolder = source.downloadsSubfolder,
                    sourceUrl = if (rawUrl.startsWith("http", ignoreCase = true)) rawUrl else ""
                )
            }
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}

private fun inspectLocalFileForPreview(
    file: File,
    mimeHint: String,
    displayName: String,
    shareSubject: String,
    shareText: String,
    downloadsSubfolder: String,
    sourceUrl: String = ""
): Result<LoadedPreviewFile> {
    val sizeBytes = file.length()
    val head = file.inputStream().use { input ->
        val buf = ByteArray(16)
        val n = input.read(buf)
        if (n > 0) buf.copyOf(n) else ByteArray(0)
    }
    val lowerName = displayName.lowercase(Locale.ROOT)
    val lowerMime = mimeHint.lowercase(Locale.ROOT)
    val isPdf = hasPdfMagicHeader(head) || lowerMime.contains("pdf") || lowerName.endsWith(".pdf")

    if (isPdf) {
        val pageCount = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer -> renderer.pageCount }
        }
        if (pageCount <= 0) {
            return Result.failure(IllegalStateException("PDF has 0 renderable pages."))
        }
        return Result.success(
            LoadedPreviewFile(
                file = file,
                contentKind = PreviewContentKind.PDF,
                mimeType = "application/pdf",
                displayName = ensureFileNameExtension(displayName, "pdf"),
                sizeBytes = sizeBytes,
                pdfPageCount = pageCount,
                shareSubject = shareSubject,
                shareText = shareText,
                downloadsSubfolder = downloadsSubfolder,
                sourceUrl = sourceUrl
            )
        )
    }

    val looksLikeImage = lowerMime.startsWith("image/") ||
        hasImageMagicHeader(head) ||
        lowerName.endsWith(".png") ||
        lowerName.endsWith(".jpg") ||
        lowerName.endsWith(".jpeg") ||
        lowerName.endsWith(".webp")

    if (looksLikeImage) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 2048 || bounds.outHeight / sampleSize > 2048) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (bmp != null) {
                val resolvedMime = when {
                    lowerMime.startsWith("image/") -> lowerMime
                    lowerName.endsWith(".png") -> "image/png"
                    lowerName.endsWith(".webp") -> "image/webp"
                    else -> "image/jpeg"
                }
                return Result.success(
                    LoadedPreviewFile(
                        file = file,
                        contentKind = PreviewContentKind.IMAGE,
                        mimeType = resolvedMime,
                        displayName = displayName,
                        sizeBytes = sizeBytes,
                        bitmap = bmp,
                        shareSubject = shareSubject,
                        shareText = shareText,
                        downloadsSubfolder = downloadsSubfolder,
                        sourceUrl = sourceUrl
                    )
                )
            }
        }
    }

    val isText = lowerMime.startsWith("text/") ||
        lowerMime.contains("csv") ||
        lowerMime.contains("json") ||
        lowerName.endsWith(".txt") ||
        lowerName.endsWith(".csv") ||
        lowerName.endsWith(".json") ||
        lowerName.endsWith(".log")

    if (isText && sizeBytes <= 2L * 1024L * 1024L) {
        val snippet = file.readText().take(12_000)
        val resolvedMime = when {
            lowerMime.isNotBlank() -> lowerMime
            lowerName.endsWith(".csv") -> "text/csv"
            lowerName.endsWith(".json") -> "application/json"
            else -> "text/plain"
        }
        return Result.success(
            LoadedPreviewFile(
                file = file,
                contentKind = PreviewContentKind.TEXT,
                mimeType = resolvedMime,
                displayName = displayName,
                sizeBytes = sizeBytes,
                textSnippet = snippet,
                shareSubject = shareSubject,
                shareText = shareText,
                downloadsSubfolder = downloadsSubfolder,
                sourceUrl = sourceUrl
            )
        )
    }

    val resolvedBinaryMime = when {
        lowerName.endsWith(".apk") || lowerMime.contains("android.package-archive") ->
            "application/vnd.android.package-archive"
        lowerMime.isNotBlank() && lowerMime != "application/octet-stream" -> lowerMime
        else -> "application/octet-stream"
    }

    return Result.success(
        LoadedPreviewFile(
            file = file,
            contentKind = PreviewContentKind.BINARY_FILE,
            mimeType = resolvedBinaryMime,
            displayName = displayName,
            sizeBytes = sizeBytes,
            shareSubject = shareSubject,
            shareText = shareText,
            downloadsSubfolder = downloadsSubfolder,
            sourceUrl = sourceUrl
        )
    )
}

/**
 * Reusable single-session PdfRenderer wrapper that keeps the file descriptor open
 * across page turns and renders strictly one page bitmap at a time for zero-lag viewing
 * of 100+ page documents without memory spikes.
 */
class LazyPdfRendererSession(private val pdfFile: File) : java.io.Closeable {
    private val lock = Any()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    val pageCount: Int
        get() = synchronized(lock) {
            ensureOpen()?.pageCount ?: 0
        }

    private fun ensureOpen(): PdfRenderer? {
        if (renderer != null) return renderer
        return try {
            val descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val created = PdfRenderer(descriptor)
            pfd = descriptor
            renderer = created
            created
        } catch (_: Exception) {
            close()
            null
        }
    }

    fun renderPage(pageIndex: Int, maxWidthPx: Int = 1440): Bitmap? = synchronized(lock) {
        val active = ensureOpen() ?: return null
        if (pageIndex !in 0 until active.pageCount) return null
        return try {
            active.openPage(pageIndex).use { page ->
                val targetWidth = maxWidthPx.coerceIn(720, 2048)
                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                val targetHeight = (page.height * scale).toInt().coerceIn(1, 3200)
                val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun close() = synchronized(lock) {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
        renderer = null
        pfd = null
    }
}

fun renderPreviewPdfPage(pdfFile: File, pageIndex: Int): Bitmap? {
    return LazyPdfRendererSession(pdfFile).use { session ->
        session.renderPage(pageIndex)
    }
}

suspend fun writePreviewFileToUriAsync(
    context: Context,
    sourceFile: File,
    destinationUri: Uri
): Result<String> = withContext(Dispatchers.IO) {
    try {
        val resolver = context.contentResolver
        resolver.openOutputStream(destinationUri, "w")?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
        } ?: return@withContext Result.failure(IllegalStateException("Unable to open chosen save location."))

        val savedName = try {
            resolver.query(destinationUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else null
            } ?: sourceFile.name
        } catch (_: Exception) {
            sourceFile.name
        }
        Result.success("Saved \"$savedName\"")
    } catch (e: Exception) {
        Result.failure(e)
    }
}

suspend fun savePreviewFileToDownloadsAsync(
    context: Context,
    loaded: LoadedPreviewFile
): Result<String> = withContext(Dispatchers.IO) {
    try {
        val safeName = sanitizePreviewFileName(loaded.displayName)
        val folder = loaded.downloadsSubfolder.ifBlank { "OneClickAdmin_Sync" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, loaded.mimeType)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/$folder"
                )
            }
            val resolver = context.contentResolver
            val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext Result.failure(IllegalStateException("Could not create file in Downloads"))
            resolver.openOutputStream(destUri)?.use { out ->
                loaded.file.inputStream().use { input -> input.copyTo(out) }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to write to Downloads"))
            Result.success("Saved to Downloads/$folder/$safeName")
        } else {
            val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "downloads")
            targetDir.mkdirs()
            val destFile = File(targetDir, safeName)
            loaded.file.copyTo(destFile, overwrite = true)
            Result.success("Saved to Downloads: ${destFile.name}")
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}

fun shareLoadedPreviewFile(context: Context, loaded: LoadedPreviewFile) {
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            loaded.file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = loaded.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            if (loaded.shareSubject.isNotBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, loaded.shareSubject)
            }
            if (loaded.shareText.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, loaded.shareText)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share ${loaded.displayName}"))
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to share file: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

fun openLoadedPreviewFileExternally(context: Context, loaded: LoadedPreviewFile) {
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            loaded.file
        )
        val openIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, loaded.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(openIntent, "Open ${loaded.displayName}"))
    } catch (_: Exception) {
        Toast.makeText(context, "No external app found to open this file", Toast.LENGTH_SHORT).show()
    }
}

fun formatPreviewBytesLabel(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(Locale.US, "%.2f MB", bytes.toDouble() / (1024.0 * 1024.0))
    }
}

private fun hasPdfMagicHeader(bytes: ByteArray): Boolean {
    return bytes.size >= 4 &&
        bytes[0] == '%'.code.toByte() &&
        bytes[1] == 'P'.code.toByte() &&
        bytes[2] == 'D'.code.toByte() &&
        bytes[3] == 'F'.code.toByte()
}

private fun hasImageMagicHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 4) return false
    val isPng = bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
    val isJpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
    val isWebp = bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte()
    return isPng || isJpeg || isWebp
}

private fun resolveFinalMimeType(
    bytes: ByteArray,
    mimeHint: String,
    fileName: String,
    isPdf: Boolean
): String {
    if (isPdf) return "application/pdf"
    val lowerMime = mimeHint.lowercase(Locale.ROOT)
    val lowerName = fileName.lowercase(Locale.ROOT)
    return when {
        lowerName.endsWith(".apk") || lowerMime.contains("android.package-archive") ->
            "application/vnd.android.package-archive"
        lowerMime.isNotBlank() && lowerMime != "application/octet-stream" -> lowerMime
        hasImageMagicHeader(bytes) && bytes[0] == 0x89.toByte() -> "image/png"
        hasImageMagicHeader(bytes) && bytes[0] == 'R'.code.toByte() -> "image/webp"
        hasImageMagicHeader(bytes) -> "image/jpeg"
        lowerName.endsWith(".png") -> "image/png"
        lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") -> "image/jpeg"
        lowerName.endsWith(".webp") -> "image/webp"
        lowerName.endsWith(".csv") -> "text/csv"
        lowerName.endsWith(".txt") -> "text/plain"
        else -> "application/octet-stream"
    }
}

private fun resolveExtensionForMimeOrName(mime: String, fileName: String, isPdf: Boolean): String {
    if (isPdf) return "pdf"
    val lowerName = fileName.lowercase(Locale.ROOT)
    val extFromName = lowerName.substringAfterLast('.', "")
        .takeIf { it.isNotBlank() && it.length <= 5 && it.all { ch -> ch.isLetterOrDigit() } }
    if (extFromName != null) return extFromName
    val lowerMime = mime.lowercase(Locale.ROOT)
    return when {
        lowerMime.contains("android.package-archive") -> "apk"
        lowerMime.contains("png") -> "png"
        lowerMime.contains("webp") -> "webp"
        lowerMime.contains("image") -> "jpg"
        lowerMime.contains("csv") -> "csv"
        lowerMime.contains("text") -> "txt"
        else -> "bin"
    }
}

private fun sanitizePreviewFileName(name: String): String {
    return name.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "oneclick_file" }
}

private fun ensureFileNameExtension(name: String, ext: String): String {
    val clean = name.trim().ifBlank { "oneclick_file" }
    return if (clean.contains('.')) clean else "$clean.$ext"
}
