package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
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
    val apkUrl: String
)

object InAppUpdater {
    const val INSTALLED_BUILD_INDEX = BuildConfig.VERSION_CODE
    const val INSTALLED_VERSION_LABEL = "v${BuildConfig.VERSION_CODE}"

    private const val UPDATE_URL =
        "https://firestore.googleapis.com/v1/projects/oneclick-internet/databases/(default)/documents/app_config/admin_sync_update"

    suspend fun checkForUpdate(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val url = URL("$UPDATE_URL?t=${System.currentTimeMillis()}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode !in 200..299) return@withContext null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val fields = json.optJSONObject("fields") ?: return@withContext null

            val remoteIndex = fields.optJSONObject("buildIndex")
                ?.optString("integerValue")?.toIntOrNull() ?: 0
            val versionLabel = fields.optJSONObject("versionLabel")
                ?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: "v$remoteIndex"
            val fileName = fields.optJSONObject("fileName")
                ?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: "AdminSync.apk"
            val apkUrl = fields.optJSONObject("apkUrl")
                ?.optString("stringValue")?.takeIf { it.isNotBlank() } ?: return@withContext null

            if (remoteIndex > INSTALLED_BUILD_INDEX) {
                AppUpdateInfo(
                    buildIndex = remoteIndex,
                    versionLabel = versionLabel,
                    fileName = fileName,
                    apkUrl = apkUrl
                )
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        updateInfo: AppUpdateInfo,
        onProgress: (progressPercent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            var currentUrl = updateInfo.apkUrl
            var connection: HttpURLConnection? = null
            var redirects = 0

            while (redirects < 8) {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "OneClickInternet-Sync-Android")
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
                IllegalStateException("Unable to open update stream")
            )
            if (activeConn.responseCode !in 200..299) {
                return@withContext Result.failure(
                    IllegalStateException("Update server returned HTTP ${activeConn.responseCode}")
                )
            }

            val totalLength = activeConn.contentLengthLong
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeName = updateInfo.fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val apkFile = File(updatesDir, safeName)

            activeConn.inputStream.use { input ->
                FileOutputStream(apkFile).use { output ->
                    val buffer = ByteArray(8192)
                    var totalRead = 0L
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        totalRead += bytesRead
                        val pct = if (totalLength > 0) {
                            ((totalRead * 100) / totalLength).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }
                        withContext(Dispatchers.Main) {
                            onProgress(pct, totalRead, totalLength)
                        }
                    }
                    output.flush()
                }
            }
            activeConn.disconnect()

            withContext(Dispatchers.Main) {
                launchApkInstaller(context, apkFile)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun launchApkInstaller(context: Context, apkFile: File) {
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
            return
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
    }
}
