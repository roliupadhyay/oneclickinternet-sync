package com.oneclick.adminsync.ui.login

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.PhoneAuthProvider
import com.oneclick.adminsync.R
import com.oneclick.adminsync.auth.FirebasePhoneOtpHelper
import com.oneclick.adminsync.auth.OperatorSessionManager
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.update.InAppUpdater
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    sessionNotice: String? = null
) {
    val context = LocalContext.current
    val repository = remember { OneClickRepository(context) }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val actionAreaBringIntoView = remember { BringIntoViewRequester() }
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var authState by remember { mutableStateOf(LockAuthState.IDLE) }
    var secondsLeft by remember { mutableIntStateOf(10) }
    var failedAttemptKey by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var otpChallengeRequired by remember { mutableStateOf(false) }
    var newDeviceChallengeActive by remember { mutableStateOf(false) }
    var newDeviceChallengeId by remember { mutableStateOf<String?>(null) }
    var newDeviceChallengeToken by remember { mutableStateOf<String?>(null) }
    var newDeviceOperatorId by remember { mutableStateOf("") }
    var newDeviceRawPhone by remember { mutableStateOf(FirebasePhoneOtpHelper.OPERATOR_OTP_PHONE) }
    var isResendingDeviceOtp by remember { mutableStateOf(false) }
    var loginOtpInput by remember { mutableStateOf("") }
    var loginOtpReqId by remember { mutableStateOf<String?>(null) }
    var loginOtpBanner by remember { mutableStateOf<String?>(null) }
    var activeSessionBanner by remember { mutableStateOf<String?>(null) }

    var firebaseVerificationId by remember { mutableStateOf<String?>(null) }
    var firebaseResendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var firebaseAutoIdToken by remember { mutableStateOf<String?>(null) }
    var firebaseSmsStatus by remember { mutableStateOf<String?>(null) }

    val deviceId = remember(context) { OperatorSessionManager.getOrCreatePersistentDeviceId(context) }
    val deviceName = remember { OperatorSessionManager.getDeviceDisplayName() }

    fun triggerFirebaseDeviceSmsOtp(rawPhone: String?, isResend: Boolean = false) {
        val activity = FirebasePhoneOtpHelper.findActivity(context)
        firebaseSmsStatus = "Sending SMS OTP via Firebase..."
        FirebasePhoneOtpHelper.startPhoneVerification(
            activity = activity,
            rawPhone = rawPhone,
            resendToken = if (isResend) firebaseResendToken else null,
            onCodeSent = { verificationId, token ->
                firebaseVerificationId = verificationId
                firebaseResendToken = token
                firebaseSmsStatus = "SMS OTP sent via Firebase • Email OTP sent"
            },
            onAutoVerificationCompleted = { credential ->
                scope.launch {
                    val tokenResult = FirebasePhoneOtpHelper.exchangeCredentialForIdToken(credential)
                    tokenResult.onSuccess { idToken ->
                        firebaseAutoIdToken = idToken
                        firebaseSmsStatus = "SMS verified automatically — tap Verify to continue"
                    }.onFailure {
                        firebaseSmsStatus = "Enter the 6-digit code from SMS or Email"
                    }
                }
            },
            onFailed = { status ->
                firebaseSmsStatus = status
            }
        )
    }

    LaunchedEffect(sessionNotice) {
        if (!sessionNotice.isNullOrBlank()) {
            activeSessionBanner = sessionNotice
            errorMessage = null
        }
    }

    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > 0) {
            delay(80L)
            actionAreaBringIntoView.bringIntoView()
        }
    }

    fun submitLogin() {
        if (isLoading || authState == LockAuthState.SUCCESS) return
        if (username.isBlank() || password.isBlank()) {
            errorMessage = "Please enter Operator Username and Password"
            successMessage = null
            authState = LockAuthState.FAILED
            failedAttemptKey++
            return
        }
        if (otpChallengeRequired && loginOtpInput.filter { it.isDigit() }.length != 6) {
            errorMessage = "Please enter the 6-digit OTP from SMS or Email."
            authState = LockAuthState.FAILED
            failedAttemptKey++
            return
        }

        isLoading = true
        authState = LockAuthState.VERIFYING
        secondsLeft = if (otpChallengeRequired) 3 else 10
        activeSessionBanner = null
        errorMessage = null
        successMessage = null

        scope.launch {
            val normalizedUsername = username.trim().lowercase()
            val submittedOtp = if (otpChallengeRequired) loginOtpInput.filter { it.isDigit() } else null
            val submittedReqId = if (otpChallengeRequired) loginOtpReqId else null
            val credentialCheck = async {
                try {
                    repository.loginOperator(
                        username = normalizedUsername,
                        password = password,
                        otp = submittedOtp,
                        reqId = submittedReqId
                    )
                } catch (e: Exception) {
                    OneClickRepository.OperatorLoginResult.Error(
                        e.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "Unable to reach the login server. Please try again."
                    )
                }
            }

            // Smooth security verification countdown
            val totalSeconds = if (otpChallengeRequired) 3 else 10
            for (sec in totalSeconds downTo 1) {
                secondsLeft = sec
                delay(1000L)
            }

            val loginResult = credentialCheck.await()
            isLoading = false

            when (loginResult) {
                is OneClickRepository.OperatorLoginResult.Success -> {
                    otpChallengeRequired = false
                    loginOtpInput = ""
                    loginOtpReqId = null
                    loginOtpBanner = null
                    OperatorSessionManager.registerNewLoginSession(
                        context = context,
                        operatorId = loginResult.operatorId,
                        serverToken = loginResult.sessionToken,
                        serverSessionId = loginResult.sessionId
                    )
                    authState = LockAuthState.SUCCESS
                    successMessage = "Security verified! Opening dashboard..."
                    delay(900L)
                    onLoginSuccess()
                }
                is OneClickRepository.OperatorLoginResult.OtpRequired -> {
                    otpChallengeRequired = true
                    loginOtpReqId = loginResult.reqId
                    newDeviceChallengeId = loginResult.challengeId ?: loginResult.reqId
                    newDeviceRawPhone = loginResult.rawPhone
                    loginOtpBanner = loginResult.message
                    if (loginResult.requiresDeviceOtp) {
                        newDeviceChallengeActive = true
                        newDeviceChallengeToken = loginResult.challengeToken
                        newDeviceOperatorId = loginResult.operatorId
                        loginOtpInput = ""
                        firebaseAutoIdToken = null
                        firebaseVerificationId = null
                        triggerFirebaseDeviceSmsOtp(loginResult.rawPhone, isResend = false)
                    } else {
                        newDeviceChallengeActive = false
                        newDeviceChallengeToken = null
                    }
                    authState = LockAuthState.IDLE
                    successMessage = null
                    errorMessage = null
                }
                is OneClickRepository.OperatorLoginResult.Error -> {
                    authState = LockAuthState.FAILED
                    failedAttemptKey++
                    errorMessage = loginResult.message
                }
            }
        }
    }

    fun submitDeviceOtp() {
        if (isLoading || authState == LockAuthState.SUCCESS) return
        val cleanOtp = loginOtpInput.filter { it.isDigit() }.trim()
        val hasAutoToken = !firebaseAutoIdToken.isNullOrBlank()
        if (!hasAutoToken && cleanOtp.length != 6) {
            errorMessage = "Please enter the 6-digit security code sent via SMS or Email."
            return
        }
        isLoading = true
        authState = LockAuthState.VERIFYING
        errorMessage = null
        successMessage = null

        scope.launch {
            val targetUser = newDeviceOperatorId.ifBlank { username.trim().lowercase() }
            val result = try {
                val resolvedFirebaseToken: String? = when {
                    hasAutoToken -> firebaseAutoIdToken
                    !firebaseVerificationId.isNullOrBlank() && cleanOtp.length == 6 -> {
                        // Try Firebase SMS verification first; if the user typed the Email OTP,
                        // fall through cleanly to Email OTP challengeId verification on the server.
                        FirebasePhoneOtpHelper.exchangeSmsCodeForIdToken(
                            verificationId = firebaseVerificationId!!,
                            smsCode = cleanOtp
                        ).getOrNull()
                    }
                    else -> null
                }

                repository.verifyDeviceOtp(
                    username = targetUser,
                    otp = cleanOtp.takeIf { it.length == 6 },
                    challengeId = newDeviceChallengeId,
                    reqId = loginOtpReqId,
                    challengeToken = newDeviceChallengeToken,
                    firebaseIdToken = resolvedFirebaseToken
                )
            } catch (e: Exception) {
                OneClickRepository.OperatorLoginResult.Error(
                    e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Could not verify security code. Please try again."
                )
            }
            isLoading = false
            when (result) {
                is OneClickRepository.OperatorLoginResult.Success -> {
                    OperatorSessionManager.registerNewLoginSession(
                        context = context,
                        operatorId = result.operatorId,
                        serverToken = result.sessionToken,
                        serverSessionId = result.sessionId
                    )
                    authState = LockAuthState.SUCCESS
                    successMessage = "Device authorized! Older sessions signed out."
                    delay(850L)
                    newDeviceChallengeActive = false
                    otpChallengeRequired = false
                    loginOtpInput = ""
                    loginOtpReqId = null
                    newDeviceChallengeId = null
                    newDeviceChallengeToken = null
                    firebaseAutoIdToken = null
                    firebaseVerificationId = null
                    firebaseSmsStatus = null
                    onLoginSuccess()
                }
                is OneClickRepository.OperatorLoginResult.OtpRequired -> {
                    loginOtpReqId = result.reqId ?: loginOtpReqId
                    newDeviceChallengeId = result.challengeId ?: newDeviceChallengeId
                    newDeviceChallengeToken = result.challengeToken ?: newDeviceChallengeToken
                    loginOtpBanner = result.message
                    authState = LockAuthState.IDLE
                    errorMessage = "Please enter the latest 6-digit security code."
                }
                is OneClickRepository.OperatorLoginResult.Error -> {
                    authState = LockAuthState.FAILED
                    errorMessage = result.message
                }
            }
        }
    }

    fun resendDeviceOtp() {
        if (isLoading || isResendingDeviceOtp || authState == LockAuthState.SUCCESS) return
        isResendingDeviceOtp = true
        errorMessage = null
        successMessage = null
        firebaseAutoIdToken = null
        scope.launch {
            val res = try {
                repository.loginOperator(
                    username = newDeviceOperatorId.ifBlank { username.trim().lowercase() },
                    password = password
                )
            } catch (e: Exception) {
                OneClickRepository.OperatorLoginResult.Error(
                    e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not resend security code."
                )
            }
            isResendingDeviceOtp = false
            when (res) {
                is OneClickRepository.OperatorLoginResult.OtpRequired -> {
                    loginOtpReqId = res.reqId
                    newDeviceChallengeId = res.challengeId ?: res.reqId
                    newDeviceChallengeToken = res.challengeToken
                    newDeviceRawPhone = res.rawPhone
                    loginOtpBanner = res.message
                    triggerFirebaseDeviceSmsOtp(res.rawPhone, isResend = true)
                    successMessage = "A fresh 6-digit code has been sent via SMS & Email."
                }
                is OneClickRepository.OperatorLoginResult.Success -> {
                    OperatorSessionManager.registerNewLoginSession(
                        context = context,
                        operatorId = res.operatorId,
                        serverToken = res.sessionToken,
                        serverSessionId = res.sessionId
                    )
                    authState = LockAuthState.SUCCESS
                    successMessage = "Device authorized! Opening dashboard..."
                    delay(800L)
                    onLoginSuccess()
                }
                is OneClickRepository.OperatorLoginResult.Error -> {
                    errorMessage = res.message
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedContent(
                targetState = newDeviceChallengeActive,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "login_device_otp_transition"
            ) { showDeviceOtpCard ->
                if (showDeviceOtpCard) {
                    NewDeviceOtpCard(
                        deviceName = deviceName,
                        deviceId = deviceId,
                        message = loginOtpBanner?.takeIf { it.isNotBlank() }
                            ?: "A 6-digit security code has been sent via SMS (+91 72087****4) & Email. Enter either code to authorize this device and sign out older sessions.",
                        otpInput = loginOtpInput,
                        onOtpChange = {
                            loginOtpInput = it
                            errorMessage = null
                            if (authState == LockAuthState.FAILED) authState = LockAuthState.IDLE
                        },
                        isLoading = isLoading,
                        isResending = isResendingDeviceOtp,
                        isSuccess = authState == LockAuthState.SUCCESS,
                        errorMessage = errorMessage,
                        successMessage = successMessage,
                        smsStatusText = firebaseSmsStatus,
                        autoVerifiedReady = !firebaseAutoIdToken.isNullOrBlank(),
                        onVerify = { submitDeviceOtp() },
                        onResend = { resendDeviceOtp() },
                        onBackToLogin = {
                            newDeviceChallengeActive = false
                            otpChallengeRequired = false
                            newDeviceChallengeId = null
                            newDeviceChallengeToken = null
                            loginOtpReqId = null
                            loginOtpInput = ""
                            firebaseAutoIdToken = null
                            firebaseVerificationId = null
                            firebaseSmsStatus = null
                            errorMessage = null
                            successMessage = null
                            authState = LockAuthState.IDLE
                        }
                    )
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                    ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_oneclick_logo),
                        contentDescription = "OneClickAdmin_Sync Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "OneClickAdmin_Sync",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    Text(
                        text = "OneClick Internet Broadband Services\nReal-Time Payment & UTR Sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "Version ${InAppUpdater.installedVersionLabel}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            errorMessage = null
                            if (authState == LockAuthState.FAILED) authState = LockAuthState.IDLE
                        },
                        enabled = !isLoading && authState != LockAuthState.SUCCESS,
                        label = { Text("Operator Username") },
                        placeholder = { Text("Operator Username") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    scope.launch {
                                        delay(120L)
                                        actionAreaBringIntoView.bringIntoView()
                                    }
                                }
                            }
                            .testTag("username_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Compact 44.dp Inline Lock / Scan / Sad / Smile Badge + Status Pill between Username & Password
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.CenterHorizontally),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SecurityScanLockBadge(
                            authState = authState,
                            secondsLeft = secondsLeft,
                            failedAttemptKey = failedAttemptKey
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        SecurityLockStatusPill(
                            authState = authState,
                            secondsLeft = secondsLeft
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(actionAreaBringIntoView)
                    ) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                errorMessage = null
                                if (authState == LockAuthState.FAILED) authState = LockAuthState.IDLE
                            },
                            enabled = !isLoading && authState != LockAuthState.SUCCESS,
                            label = { Text("Operator Password") },
                            placeholder = { Text("Operator Password") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    enabled = !isLoading && authState != LockAuthState.SUCCESS
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (passwordVisible) "Hide password" else "Show password"
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submitLogin() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        scope.launch {
                                            delay(120L)
                                            actionAreaBringIntoView.bringIntoView()
                                        }
                                    }
                                }
                                .testTag("password_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    errorMessage = null
                                    if (authState == LockAuthState.FAILED) authState = LockAuthState.IDLE
                                    showForgotPasswordDialog = true
                                },
                                enabled = !isLoading && authState != LockAuthState.SUCCESS,
                                modifier = Modifier.testTag("forgot_password_button")
                            ) {
                                Text(
                                    text = "🔑 Forgot Password?",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                    if (activeSessionBanner != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = Color(0xFFFEF3C7),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("signed_in_elsewhere_banner")
                        ) {
                            Text(
                                text = activeSessionBanner!!,
                                color = Color(0xFF92400E),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    if (otpChallengeRequired) {
                        Spacer(modifier = Modifier.height(8.dp))
                        if (!loginOtpBanner.isNullOrBlank()) {
                            Surface(
                                color = Color(0xFFE0F2FE),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("login_otp_channel_banner")
                            ) {
                                Text(
                                    text = loginOtpBanner!!,
                                    color = Color(0xFF075985),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        OutlinedTextField(
                            value = loginOtpInput,
                            onValueChange = { raw ->
                                loginOtpInput = raw.filter { it.isDigit() }.take(6)
                                errorMessage = null
                            },
                            enabled = !isLoading && authState != LockAuthState.SUCCESS,
                            label = { Text("6-Digit OTP") },
                            placeholder = { Text("Enter OTP from SMS or Email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submitLogin() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("login_otp_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    if (successMessage != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = Color(0xFFECFDF5),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF15803D),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = successMessage!!,
                                    color = Color(0xFF166534),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    if (errorMessage != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = { submitLogin() },
                            enabled = !isLoading && authState != LockAuthState.SUCCESS,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when (authState) {
                                    LockAuthState.SUCCESS -> Color(0xFF16A34A)
                                    LockAuthState.FAILED -> Color(0xFFDC2626)
                                    else -> MaterialTheme.colorScheme.primary
                                },
                                disabledContainerColor = when (authState) {
                                    LockAuthState.SUCCESS -> Color(0xFF16A34A)
                                    LockAuthState.VERIFYING -> Color(0xFF0E7490)
                                    else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                },
                                disabledContentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("login_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            when (authState) {
                                LockAuthState.VERIFYING -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "Verifying Security... ${secondsLeft}s",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                LockAuthState.SUCCESS -> {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Verified & Unlocked!",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                                else -> {
                                    Text(
                                        text = "Secure Operator Login",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
    }
    }

    if (showForgotPasswordDialog) {
        ForgotPasswordDialog(
            repository = repository,
            initialUsername = username.trim().lowercase().ifBlank { "oneclicknet" },
            onDismiss = { showForgotPasswordDialog = false },
            onPasswordResetSuccess = { resetUsername ->
                showForgotPasswordDialog = false
                username = resetUsername.trim().lowercase().ifBlank { "oneclicknet" }
                password = ""
                errorMessage = null
                authState = LockAuthState.IDLE
                successMessage = "Password reset successfully on server. Sign in with your new password."
            }
        )
    }
}
