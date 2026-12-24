package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.example.notifications.AdminAlertKeepAliveWorker
import com.example.notifications.AdminAlertMessagingService
import com.example.notifications.AdminAlertMonitorService
import com.example.notifications.AdminAlertNotifier
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.login.LoginScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  private var requestedTabState = mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    try {
      enableEdgeToEdge()
      AdminAlertNotifier.ensureChannel(this)
      AdminAlertMessagingService.subscribeToAdminAlerts(this)
      AdminAlertKeepAliveWorker.schedulePeriodicKeepAlive(this)
      AdminAlertMonitorService.start(this)
    } catch (e: Exception) {
      e.printStackTrace()
    }
    try {
      requestedTabState.value = intent?.getStringExtra("open_tab")
    } catch (_: Exception) {}

    setContent {
      MyApplicationTheme {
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
