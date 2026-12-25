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
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.oneclick.adminsync.notifications.AdminAlertKeepAliveWorker
import com.oneclick.adminsync.notifications.AdminAlertMessagingService
import com.oneclick.adminsync.notifications.AdminAlertMonitorService
import com.oneclick.adminsync.notifications.AdminAlertNotifier
import com.oneclick.adminsync.ui.dashboard.DashboardScreen
import com.oneclick.adminsync.ui.login.LoginScreen
import com.oneclick.adminsync.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  private var requestedTabState = mutableStateOf<String?>(null)
  private var autoStartUpdateState = mutableStateOf(false)
  private var startupErrorState = mutableStateOf<String?>(null)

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

    try {
      enableEdgeToEdge()
    } catch (e: Exception) {
      e.printStackTrace()
    }

    try {
      requestedTabState.value = intent?.getStringExtra("open_tab")
      autoStartUpdateState.value = intent?.getBooleanExtra("autoStartUpdate", false) == true
    } catch (_: Exception) {}

    setContent {
      MyApplicationTheme {
        LaunchedEffect(Unit) {
          try {
            AdminAlertNotifier.ensureChannel(this@MainActivity)
            AdminAlertMessagingService.subscribeToAdminAlerts(this@MainActivity)
            AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(this@MainActivity)
            AdminAlertMonitorService.start(this@MainActivity)
          } catch (t: Throwable) {
            Log.e("StartupSafe", "Init warning", t)
          }
        }

        val err = startupErrorState.value
        if (err != null) {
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
          val prefs = remember {
            getSharedPreferences("oneclick_operator_prefs", Context.MODE_PRIVATE)
          }
          var isLoggedIn by remember {
            mutableStateOf(prefs.getBoolean("is_logged_in", false))
          }
          val openTab by requestedTabState
          val autoUpdate by autoStartUpdateState

          if (!isLoggedIn) {
            LoginScreen(
              onLoginSuccess = {
                isLoggedIn = true
              }
            )
          } else {
            DashboardScreen(
              initialTab = openTab,
              onTabHandled = { requestedTabState.value = null },
              onLogout = {
                prefs.edit().putBoolean("is_logged_in", false).remove("operator_id").apply()
                isLoggedIn = false
              },
              autoStartUpdate = autoUpdate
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
    } catch (_: Exception) {}
  }
}
