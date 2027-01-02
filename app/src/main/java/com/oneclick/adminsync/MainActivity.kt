package com.oneclick.adminsync

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.oneclick.adminsync.auth.OperatorSessionManager
import com.oneclick.adminsync.notifications.AdminAlertKeepAliveWorker
import com.oneclick.adminsync.notifications.AdminAlertMessagingService
import com.oneclick.adminsync.notifications.AdminAlertMonitorService
import com.oneclick.adminsync.notifications.AdminAlertNotifier
import com.oneclick.adminsync.notifications.BatteryOptimizationHelper
import com.oneclick.adminsync.ui.dashboard.AdminAlertNotificationDialog
import com.oneclick.adminsync.ui.dashboard.InAppUpdateDialog
import com.oneclick.adminsync.ui.theme.MyApplicationTheme
import com.oneclick.adminsync.update.AppUpdateInfo
import com.oneclick.adminsync.update.InAppUpdater
import com.oneclick.adminsync.update.UpdateCheckResult
import com.oneclick.adminsync.ai.configureAppCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {
  private var requestedTabState = mutableStateOf<String?>(null)
  private var autoStartUpdateState = mutableStateOf(false)
  private var intentUpdateInfoState = mutableStateOf<AppUpdateInfo?>(null)
  private var startupErrorState = mutableStateOf<String?>(null)

  private fun parseUpdateInfoFromIntent(intent: Intent?): AppUpdateInfo? {
    if (intent == null) return null
    val dlUrl = intent.getStringExtra("downloadUrl")?.trim().orEmpty()
    val vName = intent.getStringExtra("versionName")?.trim().orEmpty()
    val vCode = intent.getStringExtra("versionCode")?.trim()?.toIntOrNull()
      ?: intent.getIntExtra("versionCode", 0)
    if (dlUrl.isBlank() && vCode <= 0) return null
    val resolvedCode = if (vCode > 0) vCode else BuildConfig.VERSION_CODE + 1
    val resolvedName = vName.ifBlank { "v$resolvedCode" }
    val resolvedUrl = dlUrl.ifBlank {
      InAppUpdater.DEFAULT_PROXY_DOWNLOAD_URL
    }
    return AppUpdateInfo(
      buildIndex = resolvedCode,
      versionLabel = resolvedName,
      fileName = "OneClickAdmin_Sync-$resolvedName.apk",
      apkUrl = resolvedUrl,
      whatsNew = InAppUpdater.DEFAULT_WHATS_NEW
    )
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)

    Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
      throwable.printStackTrace()
      try {
        runOnUiThread {
          startupErrorState.value = throwable.localizedMessage ?: throwable.toString()
        }
      } catch (_: Exception) {}
    }

    try {
      if (FirebaseApp.getApps(this).isEmpty()) {
        val options = FirebaseOptions.Builder()
          .setProjectId("oneclick-internet")
          .setApplicationId("1:946474977733:android:0f6cf3d4aecf026309e3ac")
          .setApiKey("AIzaSyBLP5SuFyQnwM1q1WTQUP5mXtouZsjRgvU")
          .build()
        FirebaseApp.initializeApp(this, options)
      }
    } catch (e: Exception) {
      try {
        if (FirebaseApp.getApps(this).isEmpty()) {
          FirebaseApp.initializeApp(this)
        }
      } catch (_: Exception) {}
    }
    AdminSyncApplication.configureRealtimeFirestore()

    try {
      enableEdgeToEdge()
    } catch (e: Exception) {
      e.printStackTrace()
    }

    try {
      requestedTabState.value = intent?.getStringExtra("open_tab")
      autoStartUpdateState.value = intent?.getBooleanExtra("autoStartUpdate", false) == true
      intentUpdateInfoState.value = parseUpdateInfoFromIntent(intent)

      val alertTitle = intent?.getStringExtra("alert_title")
      val alertBody = intent?.getStringExtra("alert_body")
      val alertTab = intent?.getStringExtra("open_tab")
      if (!alertTitle.isNullOrBlank()) {
        AdminAlertNotifier.currentAlertEventState.value = AdminAlertNotifier.AdminAlertEvent(
          title = alertTitle,
          body = alertBody.orEmpty(),
          openTab = alertTab
        )
      }
    } catch (_: Exception) {}

    setContent {
      MyApplicationTheme {
        val scope = rememberCoroutineScope()
        val context = this@MainActivity

        // Notification Permission Launcher to guarantee push alerts pop up before login
        val notificationPermissionLauncher = rememberLauncherForActivityResult(
          contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
          if (granted) {
            val appCtx = applicationContext
            AdminAlertNotifier.ensureChannel(appCtx)
            AdminAlertMessagingService.subscribeToAdminAlerts(appCtx)
            AdminAlertMonitorService.start(appCtx)
          }
        }

        LaunchedEffect(Unit) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
              context,
              Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
              notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
          }

          withContext(Dispatchers.IO) {
            try {
              val appCtx = applicationContext
              AdminAlertNotifier.ensureChannel(appCtx)
              AdminAlertMessagingService.subscribeToAdminAlerts(appCtx)
              AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(appCtx)
              AdminAlertMonitorService.start(appCtx)

              // Request unrestricted battery optimization once so 24×7 alerts survive doze
              val prefs = appCtx.getSharedPreferences("oneclick_operator_prefs", Context.MODE_PRIVATE)
              val needsPrompt = !BatteryOptimizationHelper.isIgnoringBatteryOptimizations(appCtx) &&
                  !prefs.getBoolean("battery_opt_prompted", false)
              if (needsPrompt) {
                prefs.edit().putBoolean("battery_opt_prompted", true).apply()
                withContext(Dispatchers.Main) {
                  BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context)
                }
              }
            } catch (t: Throwable) {
              Log.e("StartupSafe", "Init warning", t)
            }
          }
        }

        val err = startupErrorState.value
        if (err != null) {
          BackHandler { startupErrorState.value = null }
          Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.errorContainer
          ) {
            Column(
              modifier = Modifier.padding(24.dp).fillMaxSize(),
              verticalArrangement = Arrangement.Center,
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Text(
                text = "⚠️ App Startup Error",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onErrorContainer
              )
              Spacer(modifier = Modifier.height(12.dp))
              Text(
                text = err,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
              )
            }
          }
        } else {
          var isLoggedIn by remember {
            mutableStateOf(OperatorSessionManager.isLoggedIn(context))
          }
          var sessionRevokedNotice by remember { mutableStateOf<String?>(null) }

          // Real-time Single-Device Session Takeover & Server Revocation listeners
          DisposableEffect(isLoggedIn) {
            val sessionReg = if (isLoggedIn) {
              OperatorSessionManager.observeSingleDeviceSession(context) {
                runOnUiThread {
                  sessionRevokedNotice = OperatorSessionManager.SIGNED_IN_ELSEWHERE_MESSAGE
                  isLoggedIn = false
                }
              }
            } else {
              null
            }
            val revocationReg = if (isLoggedIn) {
              OperatorSessionManager.observeOperatorSessionRevocations(context) { reason ->
                runOnUiThread {
                  sessionRevokedNotice = reason.ifBlank { OperatorSessionManager.SIGNED_IN_ELSEWHERE_MESSAGE }
                  isLoggedIn = false
                }
              }
            } else {
              null
            }
            onDispose {
              sessionReg?.remove()
              revocationReg?.remove()
            }
          }

          // Top-level App Update state
          var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
          var isDownloadingUpdate by remember { mutableStateOf(false) }
          var downloadProgress by remember { mutableIntStateOf(0) }
          var downloadStatusText by remember { mutableStateOf("Starting...") }
          var downloadSpeedText by remember { mutableStateOf("") }
          var downloadedApkFile by remember { mutableStateOf<File?>(null) }
          var needsInstallPermissionHint by remember { mutableStateOf(false) }
          var updateErrorText by remember { mutableStateOf<String?>(null) }
          var showUpdateDialog by remember { mutableStateOf(false) }

          // Launch OTA check immediately: queries /api/app-update?app=adminsync with Firestore app_config fallback
          LaunchedEffect(Unit) {
            val result = InAppUpdater.checkForUpdate()
            if (result is UpdateCheckResult.UpdateAvailable &&
              result.info.buildIndex > BuildConfig.VERSION_CODE
            ) {
              val isDifferentVersion = availableUpdate?.buildIndex != result.info.buildIndex
              availableUpdate = result.info
              updateErrorText = null
              if (isDifferentVersion) {
                downloadedApkFile = null
                downloadProgress = 0
                needsInstallPermissionHint = false
              }
              showUpdateDialog = true
            }
          }

          // Re-check install-unknown-apps permission on resume so installer opens seamlessly after Settings
          val rootLifecycleOwner = LocalLifecycleOwner.current
          DisposableEffect(rootLifecycleOwner, downloadedApkFile, needsInstallPermissionHint) {
            val observer = LifecycleEventObserver { _, event ->
              if (event == Lifecycle.Event.ON_RESUME &&
                needsInstallPermissionHint &&
                downloadedApkFile != null &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls())
              ) {
                needsInstallPermissionHint = false
                InAppUpdater.installDownloadedApk(context, downloadedApkFile!!).onFailure { err ->
                  if (!InAppUpdater.isApkReadyToInstall(downloadedApkFile!!)) {
                    downloadedApkFile = null
                    downloadProgress = 0
                  }
                  updateErrorText = err.message ?: "Downloaded APK is incomplete. Please tap Retry Download & Install."
                }
              }
            }
            rootLifecycleOwner.lifecycle.addObserver(observer)
            onDispose { rootLifecycleOwner.lifecycle.removeObserver(observer) }
          }

          // Real-time Firestore snapshot listener for app_config/admin_sync_update at root level
          DisposableEffect(Unit) {
            val registration = try {
              AdminSyncApplication.configureRealtimeFirestore()
              val db = FirebaseFirestore.getInstance()
              db.collection("app_config").document("admin_sync_update")
                .addSnapshotListener(MetadataChanges.INCLUDE) { snap, _ ->
                  val data = snap?.data ?: return@addSnapshotListener
                  val rawVersionCode = maxOf(
                    (data["versionCode"] as? Number)?.toInt() ?: data["versionCode"]?.toString()?.toIntOrNull() ?: 0,
                    (data["buildIndex"] as? Number)?.toInt() ?: data["buildIndex"]?.toString()?.toIntOrNull() ?: 0
                  )
                  val rawBuildNumber = maxOf(
                    (data["buildNumber"] as? Number)?.toInt() ?: data["buildNumber"]?.toString()?.toIntOrNull() ?: 0,
                    (data["runNumber"] as? Number)?.toInt() ?: data["runNumber"]?.toString()?.toIntOrNull() ?: 0
                  )
                  val versionNameRaw = (data["versionName"] as? String)?.takeIf { it.isNotBlank() }
                    ?: (data["versionLabel"] as? String)?.takeIf { it.isNotBlank() }
                    ?: ""
                  val remoteCode = InAppUpdater.resolveEffectiveVersionCode(
                    remoteVersionCode = rawVersionCode,
                    remoteBuildNumber = rawBuildNumber,
                    versionLabel = versionNameRaw
                  )

                  if (remoteCode > BuildConfig.VERSION_CODE) {
                    val versionName = versionNameRaw.ifBlank { "v$remoteCode" }
                    val apkUrl = (data["downloadUrl"] as? String)?.takeIf { it.isNotBlank() }
                      ?: (data["apkUrl"] as? String)?.takeIf { it.isNotBlank() }
                      ?: InAppUpdater.DEFAULT_PROXY_DOWNLOAD_URL

                    val whatsNewList = (data["whatsNew"] as? List<*>)
                      ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                      ?.takeIf { it.isNotEmpty() }
                      ?: InAppUpdater.DEFAULT_WHATS_NEW

                    val info = AppUpdateInfo(
                      buildIndex = remoteCode,
                      versionLabel = versionName,
                      fileName = "OneClickAdmin_Sync-$versionName.apk",
                      apkUrl = apkUrl,
                      whatsNew = whatsNewList
                    )
                    val isDifferentVersion = availableUpdate?.buildIndex != info.buildIndex
                    availableUpdate = info
                    updateErrorText = null
                    if (isDifferentVersion) {
                      downloadedApkFile = null
                      downloadProgress = 0
                      needsInstallPermissionHint = false
                    }
                    showUpdateDialog = true
                  }
                }
            } catch (_: Exception) {
              null
            }
            onDispose { registration?.remove() }
          }

          // Handle incoming update intent
          LaunchedEffect(intentUpdateInfoState.value) {
            val intentUpdate = intentUpdateInfoState.value
            if (intentUpdate != null && intentUpdate.buildIndex > BuildConfig.VERSION_CODE) {
              val isDifferentVersion = availableUpdate?.buildIndex != intentUpdate.buildIndex
              availableUpdate = intentUpdate
              updateErrorText = null
              if (isDifferentVersion) {
                downloadedApkFile = null
                downloadProgress = 0
                needsInstallPermissionHint = false
              }
              showUpdateDialog = true
            }
          }

          // Auto-start download if triggered via push notification action
          LaunchedEffect(autoStartUpdateState.value, availableUpdate) {
            val targetUpdate = availableUpdate ?: intentUpdateInfoState.value
            if (autoStartUpdateState.value && targetUpdate != null && !isDownloadingUpdate && downloadedApkFile == null) {
              availableUpdate = targetUpdate
              showUpdateDialog = true
              isDownloadingUpdate = true
              updateErrorText = null
              downloadedApkFile = null
              needsInstallPermissionHint = false
              downloadProgress = 0
              downloadStatusText = "Starting 4-thread turbo..."
              downloadSpeedText = ""
              autoStartUpdateState.value = false
              intentUpdateInfoState.value = null
              scope.launch {
                val result = InAppUpdater.downloadUpdateApk(
                  context = context,
                  updateInfo = targetUpdate,
                  onProgress = { snap ->
                    downloadProgress = snap.progressPercent
                    downloadStatusText = snap.formattedStatusLine
                    downloadSpeedText = snap.formattedSpeedText
                  }
                )
                isDownloadingUpdate = false
                result.fold(
                  onSuccess = { apkFile ->
                    if (InAppUpdater.isApkReadyToInstall(apkFile)) {
                      downloadProgress = 100
                      downloadedApkFile = apkFile
                      updateErrorText = null
                      val autoInstall = InAppUpdater.installDownloadedApk(context, apkFile)
                      autoInstall.fold(
                        onSuccess = { launched ->
                          needsInstallPermissionHint = !launched
                        },
                        onFailure = { err ->
                          if (!InAppUpdater.isApkReadyToInstall(apkFile)) {
                            downloadedApkFile = null
                            downloadProgress = 0
                          }
                          updateErrorText = err.message ?: "Installer could not start. Please retry."
                        }
                      )
                    } else {
                      runCatching { if (apkFile.exists()) apkFile.delete() }
                      downloadedApkFile = null
                      downloadProgress = 0
                      updateErrorText = "Downloaded update file is incomplete or invalid (expected a valid APK > 1 MB). Please tap Retry Download & Install."
                    }
                  },
                  onFailure = { err ->
                    downloadedApkFile = null
                    downloadProgress = 0
                    updateErrorText = "Download failed: ${err.message ?: "Check network connection"}"
                  }
                )
              }
            }
          }

          // Top-level Real-time In-App Alert Notification Pop-Up
          val alertEvent by AdminAlertNotifier.currentAlertEventState.collectAsState()
          if (alertEvent != null) {
            val currentAlert = alertEvent!!
            val markCurrentAlertSeen = {
              AdminAlertNotifier.markFirestoreDocSeenBestEffort(
                context,
                currentAlert.docCollection,
                currentAlert.docId,
                *currentAlert.extraSeenKeys.toTypedArray()
              )
              AdminAlertNotifier.currentAlertEventState.value = null
            }
            AdminAlertNotificationDialog(
              alert = currentAlert,
              isLoggedIn = isLoggedIn,
              onDismiss = { markCurrentAlertSeen() },
              onOpenSection = { tab ->
                requestedTabState.value = tab
                markCurrentAlertSeen()
                if (!isLoggedIn) {
                  Toast.makeText(
                    context,
                    "Opening '$tab' section after operator sign-in.",
                    Toast.LENGTH_SHORT
                  ).show()
                }
              }
            )
          }

          // Top-level Spring-In Animated App Update Pop-Up (above LoginScreen & HomeDashboard)
          if (showUpdateDialog && availableUpdate != null) {
            val info = availableUpdate!!
            InAppUpdateDialog(
              updateInfo = info,
              isDownloading = isDownloadingUpdate,
              downloadProgress = downloadProgress,
              downloadStatusText = downloadStatusText,
              downloadSpeedText = downloadSpeedText,
              downloadedApkFile = downloadedApkFile,
              needsInstallPermissionHint = needsInstallPermissionHint,
              errorText = updateErrorText,
              onDownloadClick = {
                isDownloadingUpdate = true
                updateErrorText = null
                downloadedApkFile = null
                needsInstallPermissionHint = false
                downloadProgress = 0
                downloadStatusText = "Starting 4-thread turbo..."
                downloadSpeedText = ""
                scope.launch {
                  val result = InAppUpdater.downloadUpdateApk(
                    context = context,
                    updateInfo = info,
                    onProgress = { snap ->
                      downloadProgress = snap.progressPercent
                      downloadStatusText = snap.formattedStatusLine
                      downloadSpeedText = snap.formattedSpeedText
                    }
                  )
                  isDownloadingUpdate = false
                  result.fold(
                    onSuccess = { apkFile ->
                      if (InAppUpdater.isApkReadyToInstall(apkFile)) {
                        downloadProgress = 100
                        downloadedApkFile = apkFile
                        updateErrorText = null
                        val autoInstall = InAppUpdater.installDownloadedApk(context, apkFile)
                        autoInstall.fold(
                          onSuccess = { launched ->
                            needsInstallPermissionHint = !launched
                            if (!launched) {
                              Toast.makeText(
                                context,
                                "Allow 'Install unknown apps', then return and tap Install Now.",
                                Toast.LENGTH_LONG
                              ).show()
                            }
                          },
                          onFailure = { err ->
                            if (!InAppUpdater.isApkReadyToInstall(apkFile)) {
                              downloadedApkFile = null
                              downloadProgress = 0
                            }
                            updateErrorText = err.message ?: "Installer could not start. Please retry."
                          }
                        )
                      } else {
                        runCatching { if (apkFile.exists()) apkFile.delete() }
                        downloadedApkFile = null
                        downloadProgress = 0
                        updateErrorText = "Downloaded update file is incomplete or invalid (expected a valid APK > 1 MB). Please tap Retry Download & Install."
                      }
                    },
                    onFailure = { err ->
                      downloadedApkFile = null
                      downloadProgress = 0
                      updateErrorText = "Download failed: ${err.message ?: "Check network connection"}"
                    }
                  )
                }
              },
              onInstallClick = {
                val apkFile = downloadedApkFile ?: return@InAppUpdateDialog
                val installResult = InAppUpdater.installDownloadedApk(context, apkFile)
                installResult.fold(
                  onSuccess = { launched ->
                    needsInstallPermissionHint = !launched
                    if (!launched) {
                      Toast.makeText(
                        context,
                        "Allow 'Install unknown apps' for OneClickAdmin_Sync, then tap Install Update Now.",
                        Toast.LENGTH_LONG
                      ).show()
                    }
                  },
                  onFailure = { err ->
                    if (!InAppUpdater.isApkReadyToInstall(apkFile)) {
                      downloadedApkFile = null
                      downloadProgress = 0
                    }
                    updateErrorText = err.message ?: "Unable to launch package installer. Please retry."
                  }
                )
              },
              onDismiss = {
                if (!isDownloadingUpdate) {
                  showUpdateDialog = false
                }
              }
            )
          }

          val openTab by requestedTabState
          val autoUpdate by autoStartUpdateState
          val intentUpdate by intentUpdateInfoState

          if (!isLoggedIn) {
            LoginScreen(
              sessionNotice = sessionRevokedNotice,
              onLoginSuccess = {
                sessionRevokedNotice = null
                isLoggedIn = true
              }
            )
          } else {
            HomeDashboard(
              initialTab = openTab,
              onTabHandled = { requestedTabState.value = null },
              onLogout = {
                sessionRevokedNotice = null
                isLoggedIn = false
                lifecycleScope.launch {
                  OperatorSessionManager.signOutSafely(context)
                }
              },
              autoStartUpdate = autoUpdate,
              intentUpdateInfo = intentUpdate,
              onAutoStartUpdateHandled = {
                autoStartUpdateState.value = false
                intentUpdateInfoState.value = null
              },
              availableUpdate = availableUpdate,
              onRequestShowUpdateDialog = { updatedInfo ->
                if (updatedInfo != null && updatedInfo.buildIndex > BuildConfig.VERSION_CODE) {
                  val isDifferentVersion = availableUpdate?.buildIndex != updatedInfo.buildIndex
                  availableUpdate = updatedInfo
                  updateErrorText = null
                  if (isDifferentVersion) {
                    downloadedApkFile = null
                    downloadProgress = 0
                    needsInstallPermissionHint = false
                  }
                }
                showUpdateDialog = true
              }
            )
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    try {
      val tab = intent.getStringExtra("open_tab")
      if (!tab.isNullOrBlank()) {
        requestedTabState.value = tab
      }
      if (intent.getBooleanExtra("autoStartUpdate", false)) {
        autoStartUpdateState.value = true
      }
      parseUpdateInfoFromIntent(intent)?.let {
        intentUpdateInfoState.value = it
      }

      val alertTitle = intent.getStringExtra("alert_title")
      val alertBody = intent.getStringExtra("alert_body")
      val alertTab = intent.getStringExtra("open_tab")
      if (!alertTitle.isNullOrBlank()) {
        AdminAlertNotifier.currentAlertEventState.value = AdminAlertNotifier.AdminAlertEvent(
          title = alertTitle,
          body = alertBody.orEmpty(),
          openTab = alertTab
        )
      }
    } catch (_: Exception) {}
  }
}
