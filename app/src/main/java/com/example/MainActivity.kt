package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.login.LoginScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    setContent {
      MyApplicationTheme {
        val prefs = remember {
          getSharedPreferences("oneclick_operator_prefs", Context.MODE_PRIVATE)
        }
        var isLoggedIn by remember {
          mutableStateOf(prefs.getBoolean("is_logged_in", false))
        }

        if (!isLoggedIn) {
          LoginScreen(
            onLoginSuccess = {
              isLoggedIn = true
            }
          )
        } else {
          DashboardScreen(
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
