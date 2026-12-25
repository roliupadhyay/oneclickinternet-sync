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
      enableEdgeToEdge()
    } catch (e: Exception) {
      e.printStackTrace()
    }

    try {
      requestedTabState.value = intent?.getStringExtra("open_tab")
    } catch (_: Exception) {}

    // Render Compose UI IMMEDIATELY before any Firebase or background initialization
    setContent {
      MyApplicationTheme {
        LaunchedEffect(Unit) {
          try {
            if (FirebaseApp.getApps(this@MainActivity).isEmpty()) {
              val options = FirebaseOptions.Builder()
                .setProjectId("oneclick-internet")
                .setApplicationId("1:103948271625:android:oneclickadminsync")
                .setApiKey("AIzaSyDummyKeyReplaceWithRealFromConsole")
                .build()
              FirebaseApp.initializeApp(this@MainActivity, options)
            }
            AdminAlertNotifier.ensureChannel(this@MainActivity)
            AdminAlertMessagingService.subscribeToAdminAlerts(this@MainActivity)
            AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(this@MainActivity)
            AdminAlertMonitorService.start(this@MainActivity)
          } catch (t: Throwable) {
            Log.e("StartupSafe", "Init warning", t)
            // Non-fatal init notice so app never exits silently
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
    } catch (_: Exception) {}
  }
}
