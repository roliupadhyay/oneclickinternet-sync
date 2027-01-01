package com.oneclick.adminsync.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.oneclick.adminsync.auth.Msg91OtpClient
import com.oneclick.adminsync.auth.OtpApiResult
import com.oneclick.adminsync.auth.PasswordPolicy
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ForgotPasswordStep {
    SEND_OTP,
    VERIFY_OTP,
    SET_PASSWORD,
    SUCCESS
}

@Composable
fun ForgotPasswordDialog(
    repository: OneClickRepository,
    onDismiss: () -> Unit,
    onPasswordResetSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(ForgotPasswordStep.SEND_OTP) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    var remoteTokenAuth by remember { mutableStateOf<String?>(null) }
    var activeReqId by remember { mutableStateOf<String?>(null) }
    var otpVerified by remember { mutableStateOf(false) }
    var otpInput by remember { mutableStateOf("") }
    var resendSecondsLeft by remember { mutableIntStateOf(0) }

    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showNewPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }

    val passwordRules = remember(newPassword) { PasswordPolicy.validate(newPassword) }
    val passwordsMatch = confirmPassword.isNotEmpty() && newPassword == confirmPassword

    LaunchedEffect(step, resendSecondsLeft) {
        if (step == ForgotPasswordStep.VERIFY_OTP && resendSecondsLeft > 0) {
            delay(1000L)
            resendSecondsLeft -= 1
        }
    }

    fun sendOtpNow(isResend: Boolean = false) {
        isBusy = true
        errorMessage = null
        infoMessage = null
        scope.launch {
            val token = remoteTokenAuth ?: repository.fetchMsg91TokenAuthIfPresent().also {
                remoteTokenAuth = it
            }

            val result = if (isResend && !activeReqId.isNullOrBlank()) {
                Msg91OtpClient.retryOtp(activeReqId!!, token)
            } else {
                Msg91OtpClient.sendOtp(token)
            }

            isBusy = false
            when (result) {
                is OtpApiResult.Success -> {
                    activeReqId = result.reqId ?: activeReqId
                    otpInput = ""
                    otpVerified = false
                    resendSecondsLeft = 30
                    infoMessage = result.message
                    step = ForgotPasswordStep.VERIFY_OTP
                }
                is OtpApiResult.Error -> {
                    errorMessage = result.message
                }
            }
        }
    }

    fun verifyOtpNow() {
        val cleanOtp = otpInput.trim()
        if (cleanOtp.length != 6 || cleanOtp.any { !it.isDigit() }) {
            errorMessage = "Please enter the exact 6-digit OTP sent to ${Msg91OtpClient.OPERATOR_OTP_DISPLAY_PHONE}."
            return
        }
        val reqId = activeReqId.orEmpty()
        isBusy = true
        errorMessage = null
        infoMessage = null
        scope.launch {
            when (val result = Msg91OtpClient.verifyOtp(reqId, cleanOtp, remoteTokenAuth)) {
                is OtpApiResult.Success -> {
                    isBusy = false
                    otpVerified = true
                    infoMessage = "OTP verified successfully. Create your strong new password."
                    step = ForgotPasswordStep.SET_PASSWORD
                }
                is OtpApiResult.Error -> {
                    isBusy = false
                    errorMessage = result.message
                }
            }
        }
    }

    fun saveNewPasswordNow() {
        if (!otpVerified) {
            errorMessage = "Please verify the 6-digit OTP first."
            step = ForgotPasswordStep.SEND_OTP
            return
        }
        val ruleError = passwordRules.firstErrorMessage()
        if (ruleError != null) {
            errorMessage = ruleError
            return
        }
        if (newPassword != confirmPassword) {
            errorMessage = "New Password and Confirm Password do not match."
            return
        }
        isBusy = true
        errorMessage = null
        scope.launch {
            val result = repository.updateOperatorPassword(newPassword)
            isBusy = false
            if (result.isSuccess) {
                step = ForgotPasswordStep.SUCCESS
            } else {
                errorMessage = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to update password in Firestore. Please try again."
            }
        }
    }

    val handleBack: () -> Unit = {
        if (!isBusy) {
            errorMessage = null
            infoMessage = null
            when (step) {
                ForgotPasswordStep.VERIFY_OTP -> step = ForgotPasswordStep.SEND_OTP
                ForgotPasswordStep.SET_PASSWORD -> step = ForgotPasswordStep.VERIFY_OTP
                ForgotPasswordStep.SEND_OTP, ForgotPasswordStep.SUCCESS -> onDismiss()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isBusy,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler { handleBack() }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopLeftBackButton(
                        onClick = handleBack,
                        enabled = !isBusy,
                        testTag = "forgot_password_back_button"
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (step == ForgotPasswordStep.SUCCESS) {
                        Color(0xFFDCFCE7)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    },
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when (step) {
                                ForgotPasswordStep.SEND_OTP -> Icons.Default.Key
                                ForgotPasswordStep.VERIFY_OTP -> Icons.Default.Sms
                                ForgotPasswordStep.SET_PASSWORD -> Icons.Default.VerifiedUser
                                ForgotPasswordStep.SUCCESS -> Icons.Default.CheckCircle
                            },
                            contentDescription = null,
                            tint = if (step == ForgotPasswordStep.SUCCESS) {
                                Color(0xFF15803D)
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = when (step) {
                        ForgotPasswordStep.SEND_OTP -> "Reset Operator Password"
                        ForgotPasswordStep.VERIFY_OTP -> "Verify 6-Digit OTP"
                        ForgotPasswordStep.SET_PASSWORD -> "Set Strong Password"
                        ForgotPasswordStep.SUCCESS -> "Password Updated!"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = when (step) {
                        ForgotPasswordStep.SEND_OTP -> "Account: oneclicknet • Synced with Firestore"
                        ForgotPasswordStep.VERIFY_OTP -> "Enter the code sent to ${Msg91OtpClient.OPERATOR_OTP_DISPLAY_PHONE}"
                        ForgotPasswordStep.SET_PASSWORD -> "Verified for ${Msg91OtpClient.OPERATOR_OTP_DISPLAY_PHONE}"
                        ForgotPasswordStep.SUCCESS -> "Synced securely with server (/api/admin/operators)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(18.dp))

                if (infoMessage != null && step != ForgotPasswordStep.SUCCESS) {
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
                                text = infoMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF166534)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                AnimatedContent(targetState = step, label = "forgot_password_step") { current ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when (current) {
                            ForgotPasswordStep.SEND_OTP -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PhoneAndroid,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Registered Operator Mobile (Locked)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = Msg91OtpClient.OPERATOR_OTP_DISPLAY_PHONE,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Locked number",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Text(
                                    text = "A 6-digit verification OTP will be sent strictly to ${Msg91OtpClient.OPERATOR_OTP_DISPLAY_PHONE} via MSG91 OTP Widget.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                Spacer(modifier = Modifier.height(20.dp))

                                Button(
                                    onClick = { sendOtpNow(isResend = false) },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("send_otp_button")
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text(
                                            text = "Send 6-Digit OTP",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            ForgotPasswordStep.VERIFY_OTP -> {
                                OutlinedTextField(
                                    value = otpInput,
                                    onValueChange = { raw ->
                                        val digits = raw.filter { it.isDigit() }.take(6)
                                        otpInput = digits
                                        errorMessage = null
                                    },
                                    label = { Text("6-Digit OTP Code") },
                                    placeholder = { Text("Enter 6-digit OTP") },
                                    leadingIcon = { Icon(Icons.Default.Sms, contentDescription = null) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.NumberPassword,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(onDone = { verifyOtpNow() }),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("forgot_otp_input")
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Sent to ${Msg91OtpClient.OPERATOR_OTP_DISPLAY_PHONE}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(
                                        onClick = { sendOtpNow(isResend = true) },
                                        enabled = !isBusy && resendSecondsLeft == 0,
                                        modifier = Modifier.testTag("resend_otp_button")
                                    ) {
                                        Text(
                                            text = if (resendSecondsLeft > 0) {
                                                "Resend (${resendSecondsLeft}s)"
                                            } else {
                                                "Resend OTP"
                                            },
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Button(
                                    onClick = { verifyOtpNow() },
                                    enabled = !isBusy && otpInput.length == 6,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("verify_otp_button")
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text(
                                            text = "Verify OTP",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            ForgotPasswordStep.SET_PASSWORD -> {
                                OutlinedTextField(
                                    value = newPassword,
                                    onValueChange = {
                                        newPassword = it
                                        errorMessage = null
                                    },
                                    label = { Text("New Strong Password") },
                                    placeholder = { Text("e.g. OneClick@2026") },
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                    trailingIcon = {
                                        IconButton(onClick = { showNewPassword = !showNewPassword }) {
                                            Icon(
                                                imageVector = if (showNewPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (showNewPassword) "Hide password" else "Show password"
                                            )
                                        }
                                    },
                                    visualTransformation = if (showNewPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Next
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("new_password_input")
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                OutlinedTextField(
                                    value = confirmPassword,
                                    onValueChange = {
                                        confirmPassword = it
                                        errorMessage = null
                                    },
                                    label = { Text("Confirm New Password") },
                                    placeholder = { Text("Re-enter new password") },
                                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                                    trailingIcon = {
                                        IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                                            Icon(
                                                imageVector = if (showConfirmPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (showConfirmPassword) "Hide password" else "Show password"
                                            )
                                        }
                                    },
                                    visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(onDone = { saveNewPasswordNow() }),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("confirm_password_input")
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Password Security Rules",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        PasswordRuleRow("Minimum 8 characters", passwordRules.hasMinLength)
                                        PasswordRuleRow("At least 1 Capital letter (A-Z)", passwordRules.hasUppercase)
                                        PasswordRuleRow("Small letters (a-z)", passwordRules.hasLowercase)
                                        PasswordRuleRow("At least 1 number (0-9)", passwordRules.hasDigit)
                                        PasswordRuleRow("At least 1 special character (@#\$%...)", passwordRules.hasSpecialChar)
                                        PasswordRuleRow("Passwords match", passwordsMatch)
                                    }
                                }

                                Spacer(modifier = Modifier.height(18.dp))

                                Button(
                                    onClick = { saveNewPasswordNow() },
                                    enabled = !isBusy && passwordRules.isAllValid && passwordsMatch,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("save_new_password_button")
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text(
                                            text = "Save New Password",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            ForgotPasswordStep.SUCCESS -> {
                                Surface(
                                    color = Color(0xFFECFDF5),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Your new strong password is now active across OneClickAdmin_Sync and the Website Operator Portal. Use it to sign in as oneclicknet.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF166534),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.height(18.dp))

                                Button(
                                    onClick = onPasswordResetSuccess,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("back_to_login_button")
                                ) {
                                    Text(
                                        text = "Back to Login",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                if (step != ForgotPasswordStep.SUCCESS) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("cancel_forgot_password_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordRuleRow(label: String, satisfied: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (satisfied) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = if (satisfied) "Met" else "Not met",
            tint = if (satisfied) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (satisfied) Color(0xFF15803D) else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (satisfied) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
