package com.oneclick.adminsync.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.oneclick.adminsync.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val buildIndex: Int,
    val versionLabel: String,
    val fileName: String,
    val apkUrl: String,
    val releaseNotes: String = "",
    val whatsNew: List<String> = emptyList()
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String, val currentCode: Int) : UpdateCheckResult
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

object InAppUpdater {
    val installedBuildIndex: Int
        get() = BuildConfig.VERSION_CODE

    val installedVersionLabel: String
        get() = BuildConfig.VERSION_NAME.ifBlank { "v${BuildConfig.VERSION_CODE}" }

    val DEFAULT_WHATS_NEW: List<String> = listOf(
        "Instant Lock-Screen & In-App Payment Alerts",
        "Compact Home Grid with Direct Back & Home Buttons",
        "Unique Official A4 Bill & ₹10 Gateway Live Test"
    )

    private const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/roliupadhyay/oneclickinternet-sync/releases/latest"

    private const val FIRESTORE_UPDATE_URL =
        "https://firestore.googleapis.com/v1/projects/oneclick-internet/databases/(default)/documents/app_config/admin_sync_update"

    const val UPDATE_APK_FILENAME = "OneClickAdmin_Sync-update.apk"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        // Check Firestore first so live whatsNew highlights and versionCode are always authoritative
        val firestoreInfo = fetchFromFirestore()
        if (firestoreInfo != null) {
            return@withContext if (firestoreInfo.buildIndex > installedBuildIndex) {
                UpdateCheckResult.UpdateAvailable(firestoreInfo)
            } else {
                UpdateCheckResult.UpToDate(installedVersionLabel, installedBuildIndex)
            }
        }

        // Fallback to GitHub Releases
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

    private fun fetchFromFirestore(): AppUpdateInfo? {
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

                val remoteIndex = fields.optJSONObject("versionCode")
                    ?.optString("integerValue")?.toIntOrNull()
                    ?: fields.optJSONObject("buildIndex")
                        ?.optString("integerValue")?.toIntOrNull() ?: return null

                val versionLabel = fields.optJSONObject("versionName")
                    ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: fields.optJSONObject("versionLabel")
                        ?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: "v$remoteIndex"

                val fileName = fields.optJSONObject("fileName")
                    ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: "OneClickAdmin_Sync-$versionLabel.apk"

                val apkUrl = fields.optJSONObject("downloadUrl")
                    ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: fields.optJSONObject("apkUrl")
                        ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                    ?: "https://github.com/roliupadhyay/oneclickinternet-sync/releases/download/$versionLabel/OneClickAdmin_Sync-$versionLabel.apk"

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
                val remoteCode = Regex("\\d+").find(tagName)?.value?.toIntOrNull() ?: return null
                val versionLabel = tagName.ifBlank { "v$remoteCode" }
                val releaseNotes = json.optString("body").trim()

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
                    chosenUrl = "https://github.com/roliupadhyay/oneclickinternet-sync/releases/download/$tagName/OneClickAdmin_Sync-$versionLabel.apk"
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

    suspend fun downloadUpdateApk(
        context: Context,
        updateInfo: AppUpdateInfo,
        onProgress: (progressPercent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apkFile = File(updatesDir, UPDATE_APK_FILENAME)
        if (apkFile.exists()) {
            apkFile.delete()
        }

        try {
            val request = Request.Builder()
                .url(updateInfo.apkUrl)
                .header("User-Agent", "OneClickAdmin_Sync-Android")
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Update server returned HTTP ${response.code}")
                    )
                }

                val body = response.body ?: return@withContext Result.failure(
                    IllegalStateException("Empty update response")
                )

                val totalLength = body.contentLength()
                body.byteStream().use { input ->
                    FileOutputStream(apkFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var totalRead = 0L
                        var bytesRead: Int
                        var lastReportedPct = -2
                        var lastReportTime = 0L

                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            totalRead += bytesRead
                            val pct = if (totalLength > 0) {
                                ((totalRead * 100L) / totalLength).toInt().coerceIn(0, 99)
                            } else {
                                -1
                            }
                            val now = System.currentTimeMillis()
                            if (pct != lastReportedPct && (now - lastReportTime >= 80L || pct >= 99)) {
                                lastReportedPct = pct
                                lastReportTime = now
                                withContext(Dispatchers.Main) {
                                    onProgress(pct, totalRead, totalLength)
                                }
                            }
                        }
                        output.flush()
                        withContext(Dispatchers.Main) {
                            onProgress(100, totalRead, if (totalLength > 0) totalLength else totalRead)
                        }
                    }
                }
            }

            if (!apkFile.exists() || apkFile.length() <= 5_000_000L) {
                if (apkFile.exists()) apkFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Downloaded update file is incomplete. Please retry.")
                )
            }

            Result.success(apkFile)
        } catch (e: Exception) {
            if (apkFile.exists()) apkFile.delete()
            Result.failure(e)
        }
    }

    /**
     * Checks unknown-app-sources permission and launches Android's package installer via FileProvider.
     * Returns true if the installer intent was launched, false if user was directed to Settings first.
     */
    fun installDownloadedApk(context: Context, apkFile: File): Result<Boolean> {
        return try {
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
