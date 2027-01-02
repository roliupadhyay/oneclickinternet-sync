package com.oneclick.adminsync.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Dual-channel Operator OTP helper using Firebase Phone Auth (SMS OTP)
 * alongside the Cloudflare backend's Resend Email OTP.
 *
 * Completely replaces legacy MSG91 widget HTTP calls.
 */
object FirebasePhoneOtpHelper {
    private const val TAG = "FirebasePhoneOtp"

    const val OPERATOR_OTP_PHONE = "+917208749934"
    const val OPERATOR_OTP_DISPLAY_PHONE = "+91 72087****4"
    const val OPERATOR_OTP_EMAIL = "oneclickinternetbroadband@gmail.com"

    fun maskPhoneForDisplay(rawPhone: String?): String {
        val cleaned = rawPhone?.trim().orEmpty()
        if (cleaned.isBlank()) return OPERATOR_OTP_DISPLAY_PHONE
        if (cleaned.contains('*')) return cleaned

        val digits = cleaned.filter { it.isDigit() }
        if (digits.length < 10) return OPERATOR_OTP_DISPLAY_PHONE

        val local = digits.takeLast(10)
        return "+91 ${local.take(5)}****${local.takeLast(1)}"
    }

    /**
     * Resolves a valid E.164 phone number for Firebase Phone Auth.
     * Falls back to [OPERATOR_OTP_PHONE] whenever the server only returns a masked string.
     */
    fun resolveE164Phone(rawPhone: String?): String {
        val cleaned = rawPhone?.trim().orEmpty()
        if (cleaned.isBlank() || cleaned.contains('*')) return OPERATOR_OTP_PHONE
        val digits = cleaned.filter { it.isDigit() }
        return when {
            cleaned.startsWith("+") && digits.length >= 10 -> "+$digits"
            digits.length == 10 -> "+91$digits"
            digits.length == 12 && digits.startsWith("91") -> "+$digits"
            else -> OPERATOR_OTP_PHONE
        }
    }

    fun formatDualChannelOtpMessage(
        maskedPhone: String = OPERATOR_OTP_DISPLAY_PHONE,
        email: String = OPERATOR_OTP_EMAIL
    ): String {
        val displayPhone = maskPhoneForDisplay(maskedPhone)
        val displayEmail = email.trim().ifBlank { OPERATOR_OTP_EMAIL }
        return "6-digit code sent via SMS ($displayPhone) & Email ($displayEmail) — enter either one."
    }

    tailrec fun findActivity(context: Context): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    /**
     * Triggers Firebase Phone Auth SMS OTP simultaneously with the server Email OTP.
     * All failure modes invoke [onFailed] cleanly without blocking Email OTP verification.
     */
    fun startPhoneVerification(
        activity: Activity?,
        rawPhone: String? = OPERATOR_OTP_PHONE,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
        onAutoVerificationCompleted: (credential: PhoneAuthCredential) -> Unit,
        onFailed: (message: String) -> Unit
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            onFailed("Email OTP ready (SMS unavailable in current window).")
            return
        }

        val targetPhone = resolveE164Phone(rawPhone)
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                Log.d(TAG, "Firebase Phone Auth instant/auto verification completed.")
                onAutoVerificationCompleted(credential)
            }

            override fun onVerificationFailed(e: FirebaseException) {
                Log.w(TAG, "Firebase Phone Auth verification failed: ${e.message}")
                val reason = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "SMS OTP unavailable"
                onFailed("Email OTP ready ($reason).")
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                Log.d(TAG, "Firebase Phone Auth SMS OTP sent.")
                onCodeSent(verificationId, token)
            }
        }

        try {
            val auth = FirebaseAuth.getInstance()
            val optionsBuilder = PhoneAuthOptions.newBuilder(auth)
                .setPhoneNumber(targetPhone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(callbacks)
            if (resendToken != null) {
                optionsBuilder.setForceResendingToken(resendToken)
            }
            PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
        } catch (e: Exception) {
            Log.w(TAG, "Unable to initiate Firebase Phone Auth: ${e.message}")
            onFailed("Email OTP ready (SMS initialization skipped).")
        }
    }

    /**
     * Exchanges a 6-digit SMS code + [verificationId] for a fresh Firebase ID token.
     * Signs out immediately after fetching the ID token so no lingering phone session remains.
     */
    suspend fun exchangeSmsCodeForIdToken(
        verificationId: String,
        smsCode: String
    ): Result<String> {
        val cleanCode = smsCode.filter { it.isDigit() }.trim()
        if (verificationId.isBlank() || cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Missing SMS verification ID or 6-digit code."))
        }
        return try {
            val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
            exchangeCredentialForIdToken(credential)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Signs in briefly with a [PhoneAuthCredential], reads the verified Firebase ID token,
     * and signs out cleanly.
     */
    suspend fun exchangeCredentialForIdToken(
        credential: PhoneAuthCredential
    ): Result<String> = suspendCancellableCoroutine { continuation ->
        val auth = try {
            FirebaseAuth.getInstance()
        } catch (e: Exception) {
            if (continuation.isActive) continuation.resume(Result.failure(e))
            return@suspendCancellableCoroutine
        }

        auth.signInWithCredential(credential)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user == null) {
                    runCatching { auth.signOut() }
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(IllegalStateException("Firebase user missing after SMS verify.")))
                    }
                    return@addOnSuccessListener
                }
                user.getIdToken(true)
                    .addOnSuccessListener { tokenResult ->
                        val idToken = tokenResult?.token?.trim().orEmpty()
                        runCatching { auth.signOut() }
                        if (continuation.isActive) {
                            if (idToken.isNotBlank()) {
                                continuation.resume(Result.success(idToken))
                            } else {
                                continuation.resume(Result.failure(IllegalStateException("Empty Firebase ID token.")))
                            }
                        }
                    }
                    .addOnFailureListener { tokenErr ->
                        runCatching { auth.signOut() }
                        if (continuation.isActive) continuation.resume(Result.failure(tokenErr))
                    }
            }
            .addOnFailureListener { signInErr ->
                if (continuation.isActive) continuation.resume(Result.failure(signInErr))
            }
    }
}
