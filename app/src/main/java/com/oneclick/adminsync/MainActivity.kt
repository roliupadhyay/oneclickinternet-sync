package com.oneclick.adminsync

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.lifecycle.lifecycleScope
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.oneclick.adminsync.auth.OperatorSessionManager
import com.oneclick.adminsync.notifications.AdminAlertKeepAliveWorker
import com.oneclick.adminsync.notifications.AdminAlertMessagingService
import com.oneclick.adminsync.notifications.AdminAlertMonitorService
import com.oneclick.adminsync.notifications.AdminAlertNotifier
import com.oneclick.adminsync.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
  private var requestedTabState = mutableStateOf<String?>(null)
  private var autoStartUpdateState = mutableStateOf(false)
  private var intentUpdateInfoState = mutableStateOf<com.oneclick.adminsync.update.AppUpdateInfo?>(null)
  private var startupErrorState = mutableStateOf<String?>(null)

  private fun parseUpdateInfoFromIntent(intent: Intent?): com.oneclick.adminsync.update.AppUpdateInfo? {
    if (intent == null) return null
    val dlUrl = intent.getStringExtra("downloadUrl")?.trim().orEmpty()
    val vName = intent.getStringExtra("versionName")?.trim().orEmpty()
    val vCode = intent.getStringExtra("versionCode")?.trim()?.toIntOrNull()
      ?: intent.getIntExtra("versionCode", 0)
    if (dlUrl.isBlank() && vCode <= 0) return null
    val resolvedCode = if (vCode > 0) vCode else BuildConfig.VERSION_CODE + 1
    val resolvedName = vName.ifBlank { "v$resolvedCode" }
    val resolvedUrl = dlUrl.ifBlank {
      "https://github.com/roliupadhyay/oneclickinternet-sync/releases/download/$resolvedName/OneClickAdmin_Sync-$resolvedName.apk"
    }
    return com.oneclick.adminsync.update.AppUpdateInfo(
      buildIndex = resolvedCode,
      versionLabel = resolvedName,
      fileName = "OneClickAdmin_Sync-$resolvedName.apk",
      apkUrl = resolvedUrl,
      whatsNew = com.oneclick.adminsync.update.InAppUpdater.DEFAULT_WHATS_NEW
    )
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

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
    } catch (_: Exception) {}

    setContent {
      MyApplicationTheme {
        LaunchedEffect(Unit) {
          withContext(Dispatchers.IO) {
            try {
              val appCtx = applicationContext
              AdminAlertNotifier.ensureChannel(appCtx)
              AdminAlertMessagingService.subscribeToAdminAlerts(appCtx)
              AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(appCtx)
              AdminAlertMonitorService.start(appCtx)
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
            mutableStateOf(OperatorSessionManager.isLoggedIn(this@MainActivity))
          }
          var sessionRevokedNotice by remember { mutableStateOf<String?>(null) }

          // Real-time Single-Device Session Protection listener
          DisposableEffect(isLoggedIn) {
            val registration = if (isLoggedIn) {
              OperatorSessionManager.observeSingleDeviceSession(this@MainActivity) {
                runOnUiThread {
                  sessionRevokedNotice = "Signed out because your account was logged in on another device."
                  isLoggedIn = false
                  Toast.makeText(
                    this@MainActivity,
                    "Signed out: Account opened on another device.",
                    Toast.LENGTH_LONG
                  ).show()
                }
              }
            } else {
              null
            }
            onDispose { registration?.remove() }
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
                  OperatorSessionManager.signOutSafely(this@MainActivity)
                }
              },
              autoStartUpdate = autoUpdate,
              intentUpdateInfo = intentUpdate,
              onAutoStartUpdateHandled = {
                autoStartUpdateState.value = false
                intentUpdateInfoState.value = null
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
    } catch (_: Exception) {}
  }
}
