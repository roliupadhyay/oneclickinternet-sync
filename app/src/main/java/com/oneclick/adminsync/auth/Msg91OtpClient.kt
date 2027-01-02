package com.oneclick.adminsync.auth

import com.oneclick.adminsync.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface OtpApiResult {
    data class Success(
        val reqId: String? = null,
        val accessToken: String? = null,
        val message: String = "Success"
    ) : OtpApiResult

    data class Error(val message: String) : OtpApiResult
}

object Msg91OtpClient {
    const val WIDGET_ID = "366c69424836343433313337"
    const val OPERATOR_OTP_IDENTIFIER = "917208749934"
    const val OPERATOR_OTP_DISPLAY_PHONE = "+91 72087****4"
    const val OPERATOR_OTP_EMAIL = "oneclickinternetbroadband@gmail.com"

    fun maskPhoneForDisplay(rawPhone: String?): String {
        val trimmed = rawPhone?.trim().orEmpty()
        if (trimmed.isBlank()) return OPERATOR_OTP_DISPLAY_PHONE
        if (trimmed.contains("*")) return trimmed
        val digits = trimmed.filter { it.isDigit() }
        val tenDigits = when {
            digits.length >= 12 && digits.startsWith("91") -> digits.takeLast(10)
            digits.length == 10 -> digits
            else -> return trimmed
        }
        return "+91 ${tenDigits.take(5)}****${tenDigits.takeLast(1)}"
    }

    fun formatMultiChannelOtpMessage(rawPhone: String? = null): String {
        val masked = maskPhoneForDisplay(rawPhone)
        return "6-digit OTP sent to SMS ($masked), Email & WhatsApp — enter from any one"
    }

    private const val SEND_OTP_URL = "https://control.msg91.com/api/v5/widget/sendOtp"
    private const val RETRY_OTP_URL = "https://control.msg91.com/api/v5/widget/retryOtp"
    private const val VERIFY_OTP_URL = "https://control.msg91.com/api/v5/widget/verifyOtp"

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val sixDigitRegex = Regex("^\\d{6}$")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun resolveTokenAuth(remoteTokenAuth: String?): String? {
        val envToken = BuildConfig.MSG91_TOKEN_AUTH.trim()
        if (envToken.isNotBlank() && !envToken.startsWith("MY_", ignoreCase = true)) {
            return envToken
        }
        val remote = remoteTokenAuth?.trim().orEmpty()
        if (remote.isNotBlank() && !remote.startsWith("MY_", ignoreCase = true)) {
            return remote
        }
        return null
    }

    suspend fun sendOtp(remoteTokenAuth: String? = null): OtpApiResult =
        withContext(Dispatchers.IO) {
            val tokenAuth = resolveTokenAuth(remoteTokenAuth)
                ?: return@withContext OtpApiResult.Error(
                    "MSG91 widget token is not configured yet. Add MSG91_TOKEN_AUTH in Settings → Secrets (or msg91TokenAuth in Firestore app_config/operator_auth) and try again."
                )

            val payload = JSONObject().apply {
                put("widgetId", WIDGET_ID)
                put("identifier", OPERATOR_OTP_IDENTIFIER)
                put("tokenAuth", tokenAuth)
            }

            executeWidgetPost(SEND_OTP_URL, payload) { json ->
                val reqId = json.optString("reqId").takeIf { it.isNotBlank() }
                    ?: json.optJSONObject("data")?.optString("reqId")?.takeIf { it.isNotBlank() }
                    ?: json.optString("message").takeIf { it.isNotBlank() && !it.contains(" ") }
                OtpApiResult.Success(
                    reqId = reqId,
                    message = "6-digit OTP sent to $OPERATOR_OTP_DISPLAY_PHONE"
                )
            }
        }

    suspend fun retryOtp(reqId: String, remoteTokenAuth: String? = null): OtpApiResult =
        withContext(Dispatchers.IO) {
            val cleanReqId = reqId.trim()
            if (cleanReqId.isBlank()) {
                return@withContext OtpApiResult.Error("Missing OTP request reference. Please request a new OTP.")
            }
            val tokenAuth = resolveTokenAuth(remoteTokenAuth)
                ?: return@withContext OtpApiResult.Error(
                    "MSG91 widget token is not configured yet."
                )

            val payload = JSONObject().apply {
                put("widgetId", WIDGET_ID)
                put("reqId", cleanReqId)
                put("tokenAuth", tokenAuth)
            }

            executeWidgetPost(RETRY_OTP_URL, payload) {
                OtpApiResult.Success(
                    reqId = cleanReqId,
                    message = "OTP resent to $OPERATOR_OTP_DISPLAY_PHONE"
                )
            }
        }

    suspend fun verifyOtp(
        reqId: String,
        otp: String,
        remoteTokenAuth: String? = null
    ): OtpApiResult = withContext(Dispatchers.IO) {
        val cleanOtp = otp.trim()
        if (!sixDigitRegex.matches(cleanOtp)) {
            return@withContext OtpApiResult.Error("Please enter a valid 6-digit OTP.")
        }
        val cleanReqId = reqId.trim()
        if (cleanReqId.isBlank()) {
            return@withContext OtpApiResult.Error("OTP session expired. Please request a new OTP.")
        }
        val tokenAuth = resolveTokenAuth(remoteTokenAuth)
            ?: return@withContext OtpApiResult.Error(
                "MSG91 widget token is not configured yet."
            )

        val payload = JSONObject().apply {
            put("widgetId", WIDGET_ID)
            put("reqId", cleanReqId)
            put("otp", cleanOtp)
            put("tokenAuth", tokenAuth)
        }

        executeWidgetPost(VERIFY_OTP_URL, payload) { json ->
            val accessToken = json.optString("message").takeIf { it.isNotBlank() && it.length > 20 }
                ?: json.optString("accessToken").takeIf { it.isNotBlank() }
                ?: json.optJSONObject("data")?.optString("token")?.takeIf { it.isNotBlank() }
            OtpApiResult.Success(
                reqId = cleanReqId,
                accessToken = accessToken,
                message = "OTP verified for $OPERATOR_OTP_DISPLAY_PHONE"
            )
        }
    }

    private fun executeWidgetPost(
        url: String,
        payload: JSONObject,
        onSuccess: (JSONObject) -> OtpApiResult.Success
    ): OtpApiResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = try {
                    if (rawBody.isNotBlank()) JSONObject(rawBody) else JSONObject()
                } catch (_: Exception) {
                    JSONObject()
                }

                val type = json.optString("type").lowercase()
                val apiMessage = json.optString("message").takeIf { it.isNotBlank() }
                    ?: json.optString("error").takeIf { it.isNotBlank() }

                if (response.isSuccessful && type == "success") {
                    onSuccess(json)
                } else {
                    val safeMessage = when {
                        apiMessage != null && apiMessage.length < 180 -> apiMessage
                        !response.isSuccessful -> "OTP service returned error (${response.code}). Please try again."
                        else -> "OTP verification failed. Please check the code and try again."
                    }
                    OtpApiResult.Error(safeMessage)
                }
            }
        } catch (e: Exception) {
            OtpApiResult.Error(
                e.localizedMessage?.takeIf { it.isNotBlank() && it.length < 140 }
                    ?: "Network error while contacting MSG91 OTP service."
            )
        }
    }
}
