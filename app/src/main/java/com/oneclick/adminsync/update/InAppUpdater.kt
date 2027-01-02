package com.oneclick.adminsync.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.oneclick.adminsync.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class AppUpdateInfo(
    val buildIndex: Int,
    val versionLabel: String,
    val fileName: String,
    val apkUrl: String,
    val releaseNotes: String = "",
    val whatsNew: List<String> = emptyList()
)

data class DownloadProgressSnapshot(
    val progressPercent: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Double,
    val activeThreads: Int,
    val modeLabel: String
) {
    val formattedBytesText: String
        get() {
            val mbRead = String.format(Locale.US, "%.1f", downloadedBytes / (1024.0 * 1024.0))
            return if (totalBytes > 0L) {
                val mbTotal = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
                "$mbRead MB / $mbTotal MB"
            } else {
                "$mbRead MB"
            }
        }

    val formattedSpeedText: String
        get() = when {
            speedBytesPerSec >= 1_048_576.0 ->
                String.format(Locale.US, "%.1f MB/s", speedBytesPerSec / 1_048_576.0)
            speedBytesPerSec >= 1_024.0 ->
                String.format(Locale.US, "%.0f KB/s", speedBytesPerSec / 1_024.0)
            else -> "Starting..."
        }

    val formattedStatusLine: String
        get() = "$formattedBytesText • $modeLabel"
}

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String, val currentCode: Int) : UpdateCheckResult
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

private data class RemoteApkProbe(
    val resolvedUrl: String,
    val contentLength: Long,
    val supportsRanges: Boolean
)

private class RangeIgnoredException(message: String) : IllegalStateException(message)

object InAppUpdater {
    val installedBuildIndex: Int
        get() = BuildConfig.VERSION_CODE

    val installedVersionLabel: String
        get() = BuildConfig.VERSION_NAME.ifBlank { "v${BuildConfig.VERSION_CODE}" }

    val DEFAULT_WHATS_NEW: List<String> = listOf(
        "Instant Lock-Screen & In-App Payment Alerts",
        "4-Thread Parallel Turbo In-App Updater",
        "Unique Official A4 Bill & ₹10 Gateway Live Test"
    )

    private const val PRIMARY_APP_UPDATE_API_URL =
        "https://oneclickinternetbroadbandservices.com/api/app-update?app=adminsync"

    private const val SECONDARY_APP_UPDATE_API_URL =
        "https://www.oneclickinternetbroadbandservices.com/api/app-update?app=adminsync"

    const val DEFAULT_PROXY_DOWNLOAD_URL =
        "https://oneclickinternetbroadbandservices.com/api/app-update?app=adminsync&download=1"

    private const val SECONDARY_PROXY_DOWNLOAD_URL =
        "https://www.oneclickinternetbroadbandservices.com/api/app-update?app=adminsync&download=1"

    private const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/roliupadhyay/oneclickinternet-sync/releases/latest"

    private const val FIRESTORE_UPDATE_URL =
        "https://firestore.googleapis.com/v1/projects/oneclick-internet/databases/(default)/documents/app_config/admin_sync_update"

    const val UPDATE_APK_FILENAME = "app-update.apk"
    private const val LEGACY_UPDATE_APK_FILENAME = "OneClickAdmin_Sync-update.apk"
    private const val TURBO_THREAD_COUNT = 4
    private const val BUFFER_SIZE_BYTES = 65_536 // 64 KB buffer
    private const val PROGRESS_TICK_MS = 150L
    private const val MIN_PARALLEL_SIZE_BYTES = 1_048_576L // 1 MB threshold for multi-range split
    private const val MIN_VALID_APK_SIZE_BYTES = 1_048_576L // Strictly > 1 MB (1 MiB)
    private const val INVALID_APK_ERROR_MESSAGE =
        "Downloaded update file is incomplete or invalid (expected a valid APK > 1 MB). Please tap Retry Download & Install."

    private val httpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 16
            maxRequestsPerHost = 8
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        // 1. Primary OTA metadata endpoint (works even when GitHub repositories are Private)
        val apiInfo = fetchFromBackendApi()
        if (apiInfo != null && apiInfo.buildIndex > installedBuildIndex) {
            return@withContext UpdateCheckResult.UpdateAvailable(apiInfo)
        }

        // 2. Fallback to Firestore app_config/admin_sync_update (SDK + REST)
        val firestoreInfo = fetchFromFirestore()
        if (firestoreInfo != null && firestoreInfo.buildIndex > installedBuildIndex) {
            return@withContext UpdateCheckResult.UpdateAvailable(firestoreInfo)
        }

        if (apiInfo != null || firestoreInfo != null) {
            return@withContext UpdateCheckResult.UpToDate(installedVersionLabel, installedBuildIndex)
        }

        // 3. Final fallback to public GitHub Releases API (if repo happens to be public)
        val githubInfo = fetchFromGitHubReleases()
        if (githubInfo != null) {
            return@withContext if (githubInfo.buildIndex > installedBuildIndex) {
                UpdateCheckResult.UpdateAvailable(githubInfo)
            } else {
                UpdateCheckResult.UpToDate(installedVersionLabel, installedBuildIndex)
            }
        }

        UpdateCheckResult.Failed("Could not reach update server")
    }

    fun resolveEffectiveVersionCode(
        remoteVersionCode: Int = 0,
        remoteBuildNumber: Int = 0,
        versionLabel: String = ""
    ): Int {
        val fromBuildNum = if (remoteBuildNumber > 0) {
            if (remoteBuildNumber < 100) 100 + remoteBuildNumber else remoteBuildNumber
        } else 0
        val labelDigits = Regex("\\d+").findAll(versionLabel).lastOrNull()?.value?.toIntOrNull() ?: 0
        val fromLabel = if (labelDigits > 0) {
            if (labelDigits < 100) 100 + labelDigits else labelDigits
        } else 0
        return maxOf(remoteVersionCode.coerceAtLeast(0), fromBuildNum, fromLabel)
    }

    private fun fetchFromBackendApi(): AppUpdateInfo? {
        val cacheBuster = System.currentTimeMillis()
        val endpoints = listOf(
            "$PRIMARY_APP_UPDATE_API_URL&t=$cacheBuster",
            "$SECONDARY_APP_UPDATE_API_URL&t=$cacheBuster"
        )
        for (endpoint in endpoints) {
            val parsed = try {
                val req = Request.Builder()
                    .url(endpoint)
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache, no-store, must-revalidate")
                    .header("Pragma", "no-cache")
                    .header("User-Agent", "OneClickAdmin_Sync-Android/${BuildConfig.VERSION_CODE}")
                    .get()
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty().trim()
                    if (body.isBlank() || !body.startsWith("{")) return@use null

                    val root = JSONObject(body)
                    val payload = root.optJSONObject("data")
                        ?: root.optJSONObject("update")
                        ?: root.optJSONObject("latest")
                        ?: root

                    val versionLabelRaw = listOf(
                        payload.optString("versionName"),
                        payload.optString("version_name"),
                        payload.optString("versionLabel"),
                        payload.optString("tagName"),
                        payload.optString("tag_name"),
                        payload.optString("version")
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }.orEmpty().trim()

                    val remoteVersionCode = listOf(
                        payload.optInt("versionCode", 0),
                        payload.optInt("version_code", 0),
                        payload.optInt("buildIndex", 0),
                        payload.optInt("build_index", 0),
                        payload.optInt("latestVersionCode", 0),
                        payload.optString("versionCode").toIntOrNull() ?: 0,
                        payload.optString("buildIndex").toIntOrNull() ?: 0
                    ).maxOrNull() ?: 0

                    val remoteBuildNumber = listOf(
                        payload.optInt("buildNumber", 0),
                        payload.optInt("build_number", 0),
                        payload.optInt("runNumber", 0),
                        payload.optInt("run_number", 0),
                        payload.optInt("build", 0),
                        payload.optString("buildNumber").toIntOrNull() ?: 0,
                        payload.optString("runNumber").toIntOrNull() ?: 0
                    ).maxOrNull() ?: 0

                    val parsedCode = resolveEffectiveVersionCode(
                        remoteVersionCode = remoteVersionCode,
                        remoteBuildNumber = remoteBuildNumber,
                        versionLabel = versionLabelRaw
                    )
                    if (parsedCode <= 0) return@use null

                    val versionLabel = versionLabelRaw.ifBlank { "v$parsedCode" }

                    val rawDownloadUrl = listOf(
                        payload.optString("proxyDownloadUrl"),
                        payload.optString("downloadUrl"),
                        payload.optString("download_url"),
                        payload.optString("apkUrl"),
                        payload.optString("apk_url"),
                        payload.optString("browser_download_url"),
                        payload.optString("url")
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }.orEmpty().trim()

                    val resolvedUrl = when {
                        rawDownloadUrl.startsWith("http://", ignoreCase = true) ||
                            rawDownloadUrl.startsWith("https://", ignoreCase = true) -> rawDownloadUrl
                        rawDownloadUrl.startsWith("/") -> "https://oneclickinternetbroadbandservices.com$rawDownloadUrl"
                        else -> DEFAULT_PROXY_DOWNLOAD_URL
                    }

                    val fileName = listOf(
                        payload.optString("fileName"),
                        payload.optString("file_name"),
                        payload.optString("assetName")
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                        ?.trim()
                        ?: "OneClickAdmin_Sync-$versionLabel.apk"

                    val releaseNotes = listOf(
                        payload.optString("releaseNotes"),
                        payload.optString("release_notes"),
                        payload.optString("body"),
                        payload.optString("notes")
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }.orEmpty().trim()

                    val whatsNewList = mutableListOf<String>()
                    val whatsNewArr = payload.optJSONArray("whatsNew") ?: payload.optJSONArray("whats_new")
                    if (whatsNewArr != null) {
                        for (i in 0 until whatsNewArr.length()) {
                            val line = whatsNewArr.optString(i).trim()
                            if (line.isNotBlank() && !line.equals("null", ignoreCase = true)) {
                                whatsNewList.add(line)
                            }
                        }
                    } else if (releaseNotes.isNotBlank()) {
                        releaseNotes.lines()
                            .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
                            .filter { it.isNotBlank() }
                            .take(4)
                            .forEach { whatsNewList.add(it) }
                    }

                    AppUpdateInfo(
                        buildIndex = parsedCode,
                        versionLabel = versionLabel,
                        fileName = fileName,
                        apkUrl = resolvedUrl,
                        releaseNotes = releaseNotes,
                        whatsNew = whatsNewList.ifEmpty { DEFAULT_WHATS_NEW }
                    )
                }
            } catch (_: Exception) {
                null
            }
            if (parsed != null) return parsed
        }
        return null
    }

    private suspend fun fetchFromFirestore(): AppUpdateInfo? {
        // First try authenticated Firebase Firestore SDK (with short timeout so offline cache or slow DNS never stalls)
        val sdkInfo = try {
            kotlinx.coroutines.withTimeoutOrNull(4_500L) {
                val snap = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                    .collection("app_config")
                    .document("admin_sync_update")
                    .get()
                    .await()
                val data = snap?.data ?: return@withTimeoutOrNull null
                val rawVersionCode = maxOf(
                    (data["versionCode"] as? Number)?.toInt() ?: data["versionCode"]?.toString()?.toIntOrNull() ?: 0,
                    (data["buildIndex"] as? Number)?.toInt() ?: data["buildIndex"]?.toString()?.toIntOrNull() ?: 0
                )
                val rawBuildNumber = maxOf(
                    (data["buildNumber"] as? Number)?.toInt() ?: data["buildNumber"]?.toString()?.toIntOrNull() ?: 0,
                    (data["runNumber"] as? Number)?.toInt() ?: data["runNumber"]?.toString()?.toIntOrNull() ?: 0
                )
                val versionLabelRaw = (data["versionName"] as? String)?.takeIf { it.isNotBlank() }
                    ?: (data["versionLabel"] as? String)?.takeIf { it.isNotBlank() }
                    ?: ""
                val remoteIndex = resolveEffectiveVersionCode(
                    remoteVersionCode = rawVersionCode,
                    remoteBuildNumber = rawBuildNumber,
                    versionLabel = versionLabelRaw
                )
                if (remoteIndex <= 0) return@withTimeoutOrNull null

                val versionLabel = versionLabelRaw.ifBlank { "v$remoteIndex" }

                val fileName = (data["fileName"] as? String)?.takeIf { it.isNotBlank() }
                    ?: "OneClickAdmin_Sync-$versionLabel.apk"

                val apkUrl = (data["downloadUrl"] as? String)?.takeIf { it.isNotBlank() }
                    ?: (data["apkUrl"] as? String)?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_PROXY_DOWNLOAD_URL

                val whatsNewList = (data["whatsNew"] as? List<*>)
                    ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                    ?.takeIf { it.isNotEmpty() }
                    ?: DEFAULT_WHATS_NEW

                AppUpdateInfo(
                    buildIndex = remoteIndex,
                    versionLabel = versionLabel,
                    fileName = fileName,
                    apkUrl = apkUrl,
                    whatsNew = whatsNewList
                )
            }
        } catch (_: Exception) {
            null
        }
        if (sdkInfo != null) return sdkInfo

        // Fallback to Firestore REST API
        return try {
            val req = Request.Builder()
                .url("$FIRESTORE_UPDATE_URL?t=${System.currentTimeMillis()}")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null

                val json = JSONObject(body)
                val fields = json.optJSONObject("fields") ?: return null

                val rawVersionCode = maxOf(
                    fields.optJSONObject("versionCode")?.optString("integerValue")?.toIntOrNull() ?: 0,
                    fields.optJSONObject("buildIndex")?.optString("integerValue")?.toIntOrNull() ?: 0
                )
                val rawBuildNumber = maxOf(
                    fields.optJSONObject("buildNumber")?.optString("integerValue")?.toIntOrNull() ?: 0,
                    fields.optJSONObject("runNumber")?.optString("integerValue")?.toIntOrNull() ?: 0
                )
                val versionLabelRaw = fields.optJSONObject("versionName")
                    ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: fields.optJSONObject("versionLabel")
                        ?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: ""
                val remoteIndex = resolveEffectiveVersionCode(
                    remoteVersionCode = rawVersionCode,
                    remoteBuildNumber = rawBuildNumber,
                    versionLabel = versionLabelRaw
                )
                if (remoteIndex <= 0) return null

                val versionLabel = versionLabelRaw.ifBlank { "v$remoteIndex" }

                val fileName = fields.optJSONObject("fileName")
                    ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: "OneClickAdmin_Sync-$versionLabel.apk"

                val apkUrl = fields.optJSONObject("downloadUrl")
                    ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: fields.optJSONObject("apkUrl")
                        ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_PROXY_DOWNLOAD_URL

                val whatsNewList = mutableListOf<String>()
                val valuesArr = fields.optJSONObject("whatsNew")
                    ?.optJSONObject("arrayValue")
                    ?.optJSONArray("values")
                if (valuesArr != null) {
                    for (i in 0 until valuesArr.length()) {
                        val item = valuesArr.optJSONObject(i)?.optString("stringValue")?.trim().orEmpty()
                        if (item.isNotBlank()) whatsNewList.add(item)
                    }
                }

                AppUpdateInfo(
                    buildIndex = remoteIndex,
                    versionLabel = versionLabel,
                    fileName = fileName,
                    apkUrl = apkUrl,
                    whatsNew = whatsNewList.ifEmpty { DEFAULT_WHATS_NEW }
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromGitHubReleases(): AppUpdateInfo? {
        return try {
            val req = Request.Builder()
                .url(GITHUB_LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "OneClickAdmin_Sync-Android")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null

                val json = JSONObject(body)
                val tagName = json.optString("tag_name").trim()
                val versionLabel = tagName.ifBlank { "latest" }
                val releaseNotes = json.optString("body").trim()
                val bodyVersionCode = Regex("""versionCode\s*`?(\d+)`?""", RegexOption.IGNORE_CASE)
                    .find(releaseNotes)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val tagNumber = Regex("\\d+").find(tagName)?.value?.toIntOrNull() ?: 0
                val remoteCode = resolveEffectiveVersionCode(
                    remoteVersionCode = bodyVersionCode,
                    remoteBuildNumber = tagNumber,
                    versionLabel = versionLabel
                )
                if (remoteCode <= 0) return null

                val assets = json.optJSONArray("assets")
                var chosenUrl = ""
                var chosenName = "OneClickAdmin_Sync-$versionLabel.apk"

                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        val downloadUrl = asset.optString("browser_download_url")
                        if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                            if (name.startsWith("OneClickAdmin_Sync-", ignoreCase = true) &&
                                !name.endsWith("-latest.apk", ignoreCase = true)
                            ) {
                                chosenUrl = downloadUrl
                                chosenName = name
                                break
                            }
                        }
                    }
                    if (chosenUrl.isBlank()) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val name = asset.optString("name")
                            val downloadUrl = asset.optString("browser_download_url")
                            if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                                chosenUrl = downloadUrl
                                chosenName = name
                                break
                            }
                        }
                    }
                }

                if (chosenUrl.isBlank()) {
                    chosenUrl = DEFAULT_PROXY_DOWNLOAD_URL
                }

                AppUpdateInfo(
                    buildIndex = remoteCode,
                    versionLabel = versionLabel,
                    fileName = chosenName,
                    apkUrl = chosenUrl,
                    releaseNotes = releaseNotes,
                    whatsNew = DEFAULT_WHATS_NEW
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isApkReadyToInstall(file: File): Boolean = isValidApkFile(file, -1L)

    suspend fun downloadUpdateApk(
        context: Context,
        updateInfo: AppUpdateInfo,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        File(updatesDir, LEGACY_UPDATE_APK_FILENAME).let { legacy ->
            if (legacy.exists()) legacy.delete()
        }
        val apkFile = File(updatesDir, UPDATE_APK_FILENAME)
        if (apkFile.exists()) {
            apkFile.delete()
        }

        val candidateUrls = listOf(
            updateInfo.apkUrl.trim(),
            DEFAULT_PROXY_DOWNLOAD_URL,
            SECONDARY_PROXY_DOWNLOAD_URL
        ).filter { it.isNotBlank() }.distinct()

        var lastError: Throwable? = null

        try {
            for (candidateUrl in candidateUrls) {
                val probe = probeRemoteApk(candidateUrl)

                // 1. Primary Engine: 4-Thread Parallel HTTP Range Turbo Downloader (IDM-style)
                if (probe.supportsRanges && probe.contentLength >= MIN_PARALLEL_SIZE_BYTES) {
                    val turboResult = runCatching {
                        downloadParallelFourThreads(
                            url = probe.resolvedUrl,
                            totalBytes = probe.contentLength,
                            targetFile = apkFile,
                            onProgress = onProgress
                        )
                    }
                    if (turboResult.isSuccess) {
                        if (isValidApkFile(apkFile, probe.contentLength)) {
                            emitProgressMain(
                                onProgress,
                                DownloadProgressSnapshot(
                                    progressPercent = 100,
                                    downloadedBytes = apkFile.length(),
                                    totalBytes = apkFile.length(),
                                    speedBytesPerSec = 0.0,
                                    activeThreads = TURBO_THREAD_COUNT,
                                    modeLabel = "4-Thread Turbo"
                                )
                            )
                            return@withContext Result.success(apkFile)
                        } else {
                            lastError = IllegalStateException(INVALID_APK_ERROR_MESSAGE)
                        }
                    } else {
                        val err = turboResult.exceptionOrNull()
                        if (err is CancellationException) throw err
                        if (err != null) lastError = err
                    }
                }

                // 2. Fallback Engine A: High-Speed 64 KB Single-Stream HTTP Download
                if (apkFile.exists()) apkFile.delete()
                val streamTargetUrl = probe.resolvedUrl.ifBlank { candidateUrl }
                val singleResult = runCatching {
                    downloadSingleStream(
                        url = streamTargetUrl,
                        knownTotalBytes = probe.contentLength,
                        targetFile = apkFile,
                        onProgress = onProgress
                    )
                }
                if (singleResult.isSuccess) {
                    if (isValidApkFile(apkFile, -1L)) {
                        val finalSize = apkFile.length()
                        emitProgressMain(
                            onProgress,
                            DownloadProgressSnapshot(
                                progressPercent = 100,
                                downloadedBytes = finalSize,
                                totalBytes = finalSize,
                                speedBytesPerSec = 0.0,
                                activeThreads = 1,
                                modeLabel = "Fast Stream"
                            )
                        )
                        return@withContext Result.success(apkFile)
                    } else {
                        lastError = IllegalStateException(INVALID_APK_ERROR_MESSAGE)
                    }
                } else {
                    val singleErr = singleResult.exceptionOrNull()
                    if (singleErr is CancellationException) throw singleErr
                    if (singleErr != null) lastError = singleErr
                }

                // If probe.resolvedUrl differed (e.g. short-lived redirect), retry candidateUrl directly before DM
                if (streamTargetUrl != candidateUrl) {
                    if (apkFile.exists()) apkFile.delete()
                    val directResult = runCatching {
                        downloadSingleStream(
                            url = candidateUrl,
                            knownTotalBytes = -1L,
                            targetFile = apkFile,
                            onProgress = onProgress
                        )
                    }
                    if (directResult.isSuccess) {
                        if (isValidApkFile(apkFile, -1L)) {
                            val finalSize = apkFile.length()
                            emitProgressMain(
                                onProgress,
                                DownloadProgressSnapshot(
                                    progressPercent = 100,
                                    downloadedBytes = finalSize,
                                    totalBytes = finalSize,
                                    speedBytesPerSec = 0.0,
                                    activeThreads = 1,
                                    modeLabel = "Fast Stream"
                                )
                            )
                            return@withContext Result.success(apkFile)
                        } else {
                            lastError = IllegalStateException(INVALID_APK_ERROR_MESSAGE)
                        }
                    } else {
                        val directErr = directResult.exceptionOrNull()
                        if (directErr is CancellationException) throw directErr
                        if (directErr != null) lastError = directErr
                    }
                }

                // 3. Fallback Engine B: Android System DownloadManager
                if (apkFile.exists()) apkFile.delete()
                val dmResult = downloadViaDownloadManager(
                    context = context,
                    url = candidateUrl,
                    updateInfo = updateInfo,
                    targetCacheFile = apkFile,
                    onProgress = onProgress
                )
                if (dmResult.isSuccess) {
                    if (isValidApkFile(apkFile, -1L)) {
                        val finalSize = apkFile.length()
                        emitProgressMain(
                            onProgress,
                            DownloadProgressSnapshot(
                                progressPercent = 100,
                                downloadedBytes = finalSize,
                                totalBytes = finalSize,
                                speedBytesPerSec = 0.0,
                                activeThreads = 1,
                                modeLabel = "System DownloadManager"
                            )
                        )
                        return@withContext Result.success(apkFile)
                    } else {
                        lastError = IllegalStateException(INVALID_APK_ERROR_MESSAGE)
                    }
                } else {
                    val dmErr = dmResult.exceptionOrNull()
                    if (dmErr is CancellationException) throw dmErr
                    if (dmErr != null) lastError = dmErr
                }
            }

            if (apkFile.exists()) apkFile.delete()
            Result.failure(
                lastError ?: IllegalStateException(INVALID_APK_ERROR_MESSAGE)
            )
        } catch (e: CancellationException) {
            if (apkFile.exists()) apkFile.delete()
            throw e
        } catch (e: Exception) {
            if (apkFile.exists()) apkFile.delete()
            Result.failure(e)
        }
    }

    private fun probeRemoteApk(initialUrl: String): RemoteApkProbe {
        var resolvedUrl = initialUrl
        var contentLength = -1L
        var supportsRanges = false

        // 1. Fast HEAD probe following CDN redirects
        try {
            val headReq = Request.Builder()
                .url(initialUrl)
                .header("User-Agent", "OneClickAdmin_Sync-Android")
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .header("Accept-Encoding", "identity")
                .head()
                .build()
            httpClient.newCall(headReq).execute().use { resp ->
                resolvedUrl = resp.request.url.toString()
                if (resp.isSuccessful) {
                    contentLength = resp.header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
                    supportsRanges = resp.header("Accept-Ranges")
                        ?.contains("bytes", ignoreCase = true) == true
                }
            }
        } catch (_: Exception) {
        }

        if (supportsRanges && contentLength > 0L) {
            return RemoteApkProbe(
                resolvedUrl = resolvedUrl,
                contentLength = contentLength,
                supportsRanges = true
            )
        }

        // 2. Confirm Range capability & exact total size via 1-byte Range GET probe
        try {
            val rangeProbeReq = Request.Builder()
                .url(resolvedUrl)
                .header("User-Agent", "OneClickAdmin_Sync-Android")
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=0-0")
                .get()
                .build()
            httpClient.newCall(rangeProbeReq).execute().use { resp ->
                resolvedUrl = resp.request.url.toString()
                if (resp.code == 206) {
                    supportsRanges = true
                    val contentRange = resp.header("Content-Range").orEmpty()
                    val parsedTotal = contentRange.substringAfter('/', "").trim().toLongOrNull()
                    if (parsedTotal != null && parsedTotal > 0L) {
                        contentLength = parsedTotal
                    }
                } else if (resp.isSuccessful) {
                    val hdrLen = resp.header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
                    if (hdrLen > 0L) contentLength = hdrLen
                    supportsRanges = resp.header("Accept-Ranges")
                        ?.contains("bytes", ignoreCase = true) == true
                }
            }
        } catch (_: Exception) {
        }

        return RemoteApkProbe(
            resolvedUrl = resolvedUrl,
            contentLength = contentLength,
            supportsRanges = supportsRanges
        )
    }

    private suspend fun downloadParallelFourThreads(
        url: String,
        totalBytes: Long,
        targetFile: File,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ) = coroutineScope {
        RandomAccessFile(targetFile, "rw").use { raf ->
            raf.setLength(totalBytes)
        }

        val downloadedAtomic = AtomicLong(0L)
        val chunkSize = totalBytes / TURBO_THREAD_COUNT

        // Poll combined atomic byte count across all 4 threads every 150ms
        val reporterJob = launch(Dispatchers.IO) {
            var lastSampleBytes = 0L
            var lastSampleTime = System.currentTimeMillis()
            var smoothedSpeedBps = 0.0

            emitProgressMain(
                onProgress,
                DownloadProgressSnapshot(
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    totalBytes = totalBytes,
                    speedBytesPerSec = 0.0,
                    activeThreads = TURBO_THREAD_COUNT,
                    modeLabel = "4-Thread Turbo"
                )
            )

            while (isActive) {
                delay(PROGRESS_TICK_MS)
                val now = System.currentTimeMillis()
                val currentBytes = downloadedAtomic.get().coerceIn(0L, totalBytes)
                val elapsedMs = (now - lastSampleTime).coerceAtLeast(1L)
                val deltaBytes = (currentBytes - lastSampleBytes).coerceAtLeast(0L)
                val instantSpeed = (deltaBytes * 1000.0) / elapsedMs
                smoothedSpeedBps = if (smoothedSpeedBps <= 0.0) {
                    instantSpeed
                } else {
                    (smoothedSpeedBps * 0.45) + (instantSpeed * 0.55)
                }
                lastSampleBytes = currentBytes
                lastSampleTime = now

                val pct = ((currentBytes * 100L) / totalBytes).toInt().coerceIn(0, 99)
                emitProgressMain(
                    onProgress,
                    DownloadProgressSnapshot(
                        progressPercent = pct,
                        downloadedBytes = currentBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = smoothedSpeedBps,
                        activeThreads = TURBO_THREAD_COUNT,
                        modeLabel = "4-Thread Turbo"
                    )
                )
            }
        }

        try {
            val partJobs = (0 until TURBO_THREAD_COUNT).map { partIndex ->
                val partStart = partIndex * chunkSize
                val partEnd = if (partIndex == TURBO_THREAD_COUNT - 1) {
                    totalBytes - 1L
                } else {
                    ((partIndex + 1L) * chunkSize) - 1L
                }

                async(Dispatchers.IO) {
                    downloadRangePart(
                        url = url,
                        partStart = partStart,
                        partEnd = partEnd,
                        targetFile = targetFile,
                        totalDownloadedAtomic = downloadedAtomic
                    )
                }
            }
            partJobs.awaitAll()
        } finally {
            reporterJob.cancel()
        }
    }

    private fun downloadRangePart(
        url: String,
        partStart: Long,
        partEnd: Long,
        targetFile: File,
        totalDownloadedAtomic: AtomicLong
    ) {
        val expectedPartBytes = (partEnd - partStart) + 1L
        var partWritten = 0L
        var attempts = 0
        val maxAttempts = 3

        while (partWritten < expectedPartBytes) {
            attempts++
            val currentOffset = partStart + partWritten
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "OneClickAdmin_Sync-Android")
                    .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=$currentOffset-$partEnd")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (response.code == 200) {
                        throw RangeIgnoredException("Server ignored HTTP Range header (returned HTTP 200)")
                    }
                    if (response.code != 206) {
                        throw IllegalStateException("Range download returned HTTP ${response.code}")
                    }
                    val contentRange = response.header("Content-Range").orEmpty()
                    if (contentRange.isNotBlank() && currentOffset > 0L) {
                        val actualStart = contentRange
                            .substringAfter("bytes", "")
                            .trim()
                            .substringBefore('-', "")
                            .trim()
                            .toLongOrNull()
                        if (actualStart != null && actualStart != currentOffset) {
                            throw RangeIgnoredException("Server Content-Range offset mismatch ($actualStart != $currentOffset)")
                        }
                    }

                    val body = response.body ?: throw IllegalStateException("Empty range chunk body")
                    body.byteStream().use { input ->
                        RandomAccessFile(targetFile, "rw").use { raf ->
                            raf.seek(currentOffset)
                            val buffer = ByteArray(BUFFER_SIZE_BYTES)
                            while (partWritten < expectedPartBytes) {
                                val remaining = expectedPartBytes - partWritten
                                val maxRead = minOf(buffer.size.toLong(), remaining).toInt()
                                val bytesRead = input.read(buffer, 0, maxRead)
                                if (bytesRead == -1) break
                                raf.write(buffer, 0, bytesRead)
                                partWritten += bytesRead
                                totalDownloadedAtomic.addAndGet(bytesRead.toLong())
                            }
                        }
                    }
                }
                if (partWritten < expectedPartBytes && attempts >= maxAttempts) {
                    throw IllegalStateException("Range chunk ended early ($partWritten / $expectedPartBytes bytes)")
                }
            } catch (e: RangeIgnoredException) {
                throw e
            } catch (e: Exception) {
                if (attempts >= maxAttempts) throw e
                Thread.sleep(250L * attempts)
            }
        }
    }

    private suspend fun downloadSingleStream(
        url: String,
        knownTotalBytes: Long,
        targetFile: File,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ) = coroutineScope {
        val totalReadAtomic = AtomicLong(0L)
        val totalLengthAtomic = AtomicLong(knownTotalBytes)

        val reporterJob = launch(Dispatchers.IO) {
            var lastSampleBytes = 0L
            var lastSampleTime = System.currentTimeMillis()
            var smoothedSpeedBps = 0.0

            while (isActive) {
                delay(PROGRESS_TICK_MS)
                val now = System.currentTimeMillis()
                val currentBytes = totalReadAtomic.get()
                val totalLen = totalLengthAtomic.get()
                val elapsedMs = (now - lastSampleTime).coerceAtLeast(1L)
                val deltaBytes = (currentBytes - lastSampleBytes).coerceAtLeast(0L)
                val instantSpeed = (deltaBytes * 1000.0) / elapsedMs
                smoothedSpeedBps = if (smoothedSpeedBps <= 0.0) {
                    instantSpeed
                } else {
                    (smoothedSpeedBps * 0.45) + (instantSpeed * 0.55)
                }
                lastSampleBytes = currentBytes
                lastSampleTime = now

                val pct = if (totalLen > 0L) {
                    ((currentBytes * 100L) / totalLen).toInt().coerceIn(0, 99)
                } else {
                    -1
                }
                emitProgressMain(
                    onProgress,
                    DownloadProgressSnapshot(
                        progressPercent = pct,
                        downloadedBytes = currentBytes,
                        totalBytes = totalLen,
                        speedBytesPerSec = smoothedSpeedBps,
                        activeThreads = 1,
                        modeLabel = "Fast Stream"
                    )
                )
            }
        }

        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "OneClickAdmin_Sync-Android")
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .header("Accept-Encoding", "identity")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Update server returned HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty update response")
                val bodyLength = body.contentLength()
                if (bodyLength > 0L) {
                    totalLengthAtomic.set(bodyLength)
                }

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE_BYTES)
                        var bytesRead: Int
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            totalReadAtomic.addAndGet(bytesRead.toLong())
                        }
                        output.flush()
                    }
                }
            }
        } finally {
            reporterJob.cancel()
        }
    }

    private suspend fun downloadViaDownloadManager(
        context: Context,
        url: String,
        updateInfo: AppUpdateInfo,
        targetCacheFile: File,
        onProgress: (DownloadProgressSnapshot) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return@withContext Result.failure(IllegalStateException("DownloadManager unavailable"))

        val extUpdatesDir = context.getExternalFilesDir("updates")
        val extFile = extUpdatesDir?.let { dir ->
            dir.mkdirs()
            File(dir, UPDATE_APK_FILENAME).apply {
                if (exists()) delete()
            }
        } ?: return@withContext Result.failure(IllegalStateException("External cache unavailable"))

        var downloadId = -1L
        try {
            val dmRequest = DownloadManager.Request(Uri.parse(url))
                .setTitle("OneClickAdmin_Sync ${updateInfo.versionLabel}")
                .setDescription("Downloading app update APK...")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .addRequestHeader("User-Agent", "OneClickAdmin_Sync-Android")
                .setDestinationInExternalFilesDir(context, "updates", UPDATE_APK_FILENAME)

            downloadId = dm.enqueue(dmRequest)

            var lastBytes = 0L
            var lastTime = System.currentTimeMillis()
            var smoothedSpeed = 0.0
            val startedAt = lastTime
            val query = DownloadManager.Query().setFilterById(downloadId)

            while (isActive) {
                dm.query(query)?.use { cursor ->
                    if (!cursor.moveToFirst()) {
                        return@withContext Result.failure(IllegalStateException("System download cancelled"))
                    }
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)

                    val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_RUNNING
                    val downloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx).coerceAtLeast(0L) else 0L
                    val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L

                    val now = System.currentTimeMillis()
                    val elapsedMs = (now - lastTime).coerceAtLeast(1L)
                    val delta = (downloaded - lastBytes).coerceAtLeast(0L)
                    val instant = (delta * 1000.0) / elapsedMs
                    smoothedSpeed = if (smoothedSpeed <= 0.0) instant else (smoothedSpeed * 0.45) + (instant * 0.55)
                    lastBytes = downloaded
                    lastTime = now

                    when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            if (extFile.exists() && extFile.length() > MIN_VALID_APK_SIZE_BYTES) {
                                extFile.copyTo(targetCacheFile, overwrite = true)
                                extFile.delete()
                            } else {
                                val dmUri = dm.getUriForDownloadedFile(downloadId)
                                    ?: return@withContext Result.failure(IllegalStateException("DownloadManager file missing"))
                                context.contentResolver.openInputStream(dmUri)?.use { input ->
                                    FileOutputStream(targetCacheFile).use { output ->
                                        input.copyTo(output, BUFFER_SIZE_BYTES)
                                    }
                                }
                                if (extFile.exists()) extFile.delete()
                            }
                            return@withContext Result.success(targetCacheFile)
                        }
                        DownloadManager.STATUS_FAILED -> {
                            val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else -1
                            return@withContext Result.failure(
                                IllegalStateException("System download failed (code $reason)")
                            )
                        }
                        else -> {
                            val pct = if (total > 0L) {
                                ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
                            } else {
                                -1
                            }
                            emitProgressMain(
                                onProgress,
                                DownloadProgressSnapshot(
                                    progressPercent = pct,
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    speedBytesPerSec = smoothedSpeed,
                                    activeThreads = 1,
                                    modeLabel = "System DownloadManager"
                                )
                            )
                        }
                    }
                }
                if (System.currentTimeMillis() - startedAt > 10 * 60 * 1000L) {
                    try { dm.remove(downloadId) } catch (_: Exception) {}
                    return@withContext Result.failure(IllegalStateException("Download timed out"))
                }
                delay(PROGRESS_TICK_MS)
            }
            Result.failure(IllegalStateException("System download cancelled"))
        } catch (e: CancellationException) {
            if (downloadId > 0L) try { dm.remove(downloadId) } catch (_: Exception) {}
            throw e
        } catch (e: Exception) {
            if (downloadId > 0L) try { dm.remove(downloadId) } catch (_: Exception) {}
            Result.failure(e)
        }
    }

    private fun isValidApkFile(file: File, expectedLength: Long): Boolean {
        if (!file.exists()) return false
        val len = file.length()
        if (len <= MIN_VALID_APK_SIZE_BYTES) return false
        if (expectedLength > 0L && len != expectedLength) return false
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val b0 = raf.read()
                val b1 = raf.read()
                b0 == 0x50 && b1 == 0x4B // APK/ZIP 'PK' signature
            }
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun emitProgressMain(
        onProgress: (DownloadProgressSnapshot) -> Unit,
        snapshot: DownloadProgressSnapshot
    ) {
        withContext(Dispatchers.Main) {
            onProgress(snapshot)
        }
    }

    /**
     * Checks unknown-app-sources permission and launches Android's package installer via FileProvider.
     * Returns true if the installer intent was launched, false if user was directed to Settings first.
     */
    fun installDownloadedApk(context: Context, apkFile: File): Result<Boolean> {
        return try {
            if (!isApkReadyToInstall(apkFile)) {
                if (apkFile.exists()) {
                    runCatching { apkFile.delete() }
                }
                return Result.failure(IllegalStateException(INVALID_APK_ERROR_MESSAGE))
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return Result.success(false)
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            Result.success(true)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
