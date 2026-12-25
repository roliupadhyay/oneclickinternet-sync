package com.oneclick.adminsync

import androidx.compose.runtime.Composable

/**
 * LoginScreen: Clean isolated entry point for Operator Login featuring the inline
 * `Scan / 10s Verifying / Sad / Smile` lock badge between Username & Password,
 * single-device UUID session locking, and Forgot Password reset flow.
 */
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    sessionNotice: String? = null
) {
    com.oneclick.adminsync.ui.login.LoginScreen(
        onLoginSuccess = onLoginSuccess,
        sessionNotice = sessionNotice
    )
}
