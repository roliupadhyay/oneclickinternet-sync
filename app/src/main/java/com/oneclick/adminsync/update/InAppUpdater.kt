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
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val buildIndex: Int,
    val versionLabel: String,
    val fileName: String,
    val apkUrl: String,
    val releaseNotes: String = ""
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

    private const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/roliupadhyay/oneclick-admin-sync/releases/latest"

    private const val FIRESTORE_UPDATE_URL =
        "https://firestore.googleapis.com/v1/projects/oneclick-internet/databases/(default)/documents/app_config/admin_sync_update"

    const val UPDATE_APK_FILENAME = "AdminSync-update.apk"

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val githubInfo = fetchFromGitHubReleases()
        if (githubInfo != null) {
            return@withContext if (githubInfo.buildIndex > installedBuildIndex) {
                UpdateCheckResult.UpdateAvailable(githubInfo)
            } else {
                UpdateCheckResult.UpToDate(installedVersionLabel, installedBuildIndex)
            }
        }

        val firestoreInfo = fetchFromFirestore()
        if (firestoreInfo != null) {
            return@withContext if (firestoreInfo.buildIndex > installedBuildIndex) {
                UpdateCheckResult.UpdateAvailable(firestoreInfo)
            } else {
                UpdateCheckResult.UpToDate(installedVersionLabel, installedBuildIndex)
            }
        }

        UpdateCheckResult.Failed("Could not reach update server")
    }

    private fun fetchFromGitHubReleases(): AppUpdateInfo? {
        return try {
            val conn = (URL(GITHUB_LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "OneClickAdmin_Sync-Android")
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            val tagName = json.optString("tag_name").trim()
            val remoteCode = Regex("\\d+").find(tagName)?.value?.toIntOrNull() ?: return null
            val versionLabel = tagName.ifBlank { "v$remoteCode" }
            val releaseNotes = json.optString("body").trim()

            val assets = json.optJSONArray("assets")
            var chosenUrl = ""
            var chosenName = "AdminSync-$versionLabel.apk"

            if (assets != null) {
                // First pass: look for specific apk (e.g. AdminSync-v2.apk) excluding AdminSync-latest.apk if possible
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name")
                    val downloadUrl = asset.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                        if (!name.equals("AdminSync-latest.apk", ignoreCase = true)) {
                            chosenUrl = downloadUrl
                            chosenName = name
                            break
                        }
                    }
                }
                // Second pass: if none found, accept AdminSync-latest.apk or any .apk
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
                // Fallback direct release URL convention if GitHub API assets are empty
                chosenUrl = "https://github.com/roliupadhyay/oneclick-admin-sync/releases/download/$tagName/AdminSync-$versionLabel.apk"
            }

            AppUpdateInfo(
                buildIndex = remoteCode,
                versionLabel = versionLabel,
                fileName = chosenName,
                apkUrl = chosenUrl,
                releaseNotes = releaseNotes
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromFirestore(): AppUpdateInfo? {
        return try {
            val conn = (URL("$FIRESTORE_UPDATE_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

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
                ?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: "OneClickAdmin_Sync-$versionLabel.apk"

            val apkUrl = fields.optJSONObject("downloadUrl")
                ?.optString("stringValue")?.takeIf { it.isNotBlank() }
                ?: fields.optJSONObject("apkUrl")
                    ?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: return null

            AppUpdateInfo(
                buildIndex = remoteIndex,
                versionLabel = versionLabel,
                fileName = fileName,
                apkUrl = apkUrl
            )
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
            var currentUrl = updateInfo.apkUrl
            var connection: HttpURLConnection? = null
            var redirects = 0

            while (redirects < 10) {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "OneClickAdmin_Sync-Android")
                }
                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_MOVED_TEMP ||
                    code == HttpURLConnection.HTTP_MOVED_PERM ||
                    code == HttpURLConnection.HTTP_SEE_OTHER ||
                    code == 307 || code == 308
                ) {
                    val location = connection.getHeaderField("Location") ?: break
                    currentUrl = URL(URL(currentUrl), location).toString()
                    connection.disconnect()
                    redirects++
                } else {
                    break
                }
            }

            val activeConn = connection ?: return@withContext Result.failure(
                IllegalStateException("Unable to open update download stream")
            )
            if (activeConn.responseCode !in 200..299) {
                val errCode = activeConn.responseCode
                activeConn.disconnect()
                return@withContext Result.failure(
                    IllegalStateException("Update server returned HTTP $errCode")
                )
            }

            val totalLength = activeConn.contentLengthLong

            activeConn.inputStream.use { input ->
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
            activeConn.disconnect()

            if (!apkFile.exists() || apkFile.length() <= 5_000_000L) {
                if (apkFile.exists()) apkFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Downloaded APK is invalid or incomplete (size <= 5MB)")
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
