package com.oneclick.adminsync.ui.dashboard

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.oneclick.adminsync.data.model.PaymentGatewayKey
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.repository.OneClickRepository
import com.oneclick.adminsync.data.repository.OneClickRepository.GatewayCheckoutLaunch
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class GatewayTestLaunchRequest(
    val gatewayKey: PaymentGatewayKey,
    val txnid: String,
    val trackId: String,
    val invoiceNo: String
)

private sealed interface InAppCheckoutUiState {
    data class Preparing(val stepMessage: String) : InAppCheckoutUiState
    data class ActiveWebView(
        val launch: GatewayCheckoutLaunch,
        val paytmSessionId: String = "",
        val paytmAuthToken: String = ""
    ) : InAppCheckoutUiState
    data class Failed(
        val errorMessage: String,
        val failedRecord: TransactionItem? = null
    ) : InAppCheckoutUiState
}

@Composable
fun InAppPaymentScreen(
    request: GatewayTestLaunchRequest,
    repository: OneClickRepository,
    onCompleted: (TransactionItem) -> Unit,
    onDismissKeepPending: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uiState by remember(request) {
        mutableStateOf<InAppCheckoutUiState>(
            InAppCheckoutUiState.Preparing("Creating live ${request.gatewayKey.displayName} ₹10 session...")
        )
    }
    var webViewProgress by remember { mutableIntStateOf(0) }
    var isFinalizing by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val completionHandled = remember(request) { AtomicBoolean(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun buildFallbackTransaction(status: String, utr: String, note: String): TransactionItem {
        return TransactionItem(
            id = request.txnid,
            collection = "payments",
            customerName = "ROSHAN UPADHYAY",
            mobileNumber = "7208749934",
            userId = "roshandemo",
            customerAddress = "Kalyan East, Maharashtra - 421306",
            planType = "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
            description = note.ifBlank { "${request.gatewayKey.displayName} Gateway Live Test (${request.trackId})" },
            speedOrValidity = "50 Mbps - 180 Days",
            validityDays = 180,
            amount = 10.0,
            paymentMethod = request.gatewayKey.displayName,
            utrId = utr.ifBlank { request.txnid },
            invoiceNo = request.invoiceNo,
            timestamp = Timestamp.now(),
            status = status,
            paymentStatus = status,
            operatorId = "oneclicknet",
            billCategory = "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
            isCustomBill = false,
            isTest = true,
            gateway = request.gatewayKey.displayName,
            trackId = request.trackId,
            source = "Mobile App (OneClickAdmin_Sync)",
            customerEmail = "roshan@oneclickinternetbroadbandservices.com",
            pinCode = "421306"
        )
    }

    fun finishAttempt(status: String, utr: String, note: String = "") {
        if (!completionHandled.compareAndSet(false, true)) return
        isFinalizing = true
        scope.launch {
            val res = repository.finalizeGatewayTestAttempt(
                txnid = request.txnid,
                trackId = request.trackId,
                invoiceNo = request.invoiceNo,
                gatewayDisplay = request.gatewayKey.displayName,
                status = status,
                utr = utr,
                note = note
            )
            isFinalizing = false
            val savedItem = res.getOrElse { buildFallbackTransaction(status, utr, note) }
            onCompleted(savedItem)
        }
    }

    fun handleBackPress() {
        val currentWebView = webViewRef
        if (currentWebView != null && currentWebView.canGoBack() && uiState is InAppCheckoutUiState.ActiveWebView) {
            currentWebView.goBack()
        } else {
            onDismissKeepPending()
        }
    }

    BackHandler(enabled = !isFinalizing) {
        handleBackPress()
    }

    // 1. Initiate Firestore records + request real checkout hash/session from backend
    LaunchedEffect(request, reloadNonce) {
        uiState = InAppCheckoutUiState.Preparing("Logging test ${request.trackId} & contacting ${request.gatewayKey.displayName}...")
        repository.initiateGatewayTestTransaction(
            gatewayKey = request.gatewayKey,
            txnid = request.txnid,
            trackId = request.trackId,
            invoiceNo = request.invoiceNo
        )

        when (val launch = repository.createGatewayCheckoutSession(
            gatewayKey = request.gatewayKey,
            txnid = request.txnid,
            trackId = request.trackId
        )) {
            is GatewayCheckoutLaunch.HtmlFormPost -> {
                uiState = InAppCheckoutUiState.ActiveWebView(launch = launch)
            }
            is GatewayCheckoutLaunch.DirectUrl -> {
                uiState = InAppCheckoutUiState.ActiveWebView(
                    launch = launch,
                    paytmSessionId = launch.sessionId,
                    paytmAuthToken = launch.authToken
                )
            }
            is GatewayCheckoutLaunch.Error -> {
                val res = repository.finalizeGatewayTestAttempt(
                    txnid = request.txnid,
                    trackId = request.trackId,
                    invoiceNo = request.invoiceNo,
                    gatewayDisplay = request.gatewayKey.displayName,
                    status = "Failed",
                    utr = request.txnid,
                    note = launch.message
                )
                uiState = InAppCheckoutUiState.Failed(
                    errorMessage = launch.message,
                    failedRecord = res.getOrNull() ?: buildFallbackTransaction("Failed", request.txnid, launch.message)
                )
            }
        }
    }

    // 2. Listen to Firestore payments/{txnid} real-time updates written by gateway webhook/callback
    LaunchedEffect(request.txnid) {
        repository.observePaymentTransactionDoc(request.txnid).collectLatest { item ->
            if (item == null || completionHandled.get()) return@collectLatest
            val normalized = item.paymentStatus.ifBlank { item.status }.trim().lowercase(Locale.ROOT)
            when {
                item.isPaid || normalized in listOf("paid", "success", "completed", "verified") -> {
                    val resolvedUtr = item.utrId.ifBlank { item.id }
                    finishAttempt("Paid", resolvedUtr, "${request.gatewayKey.displayName} ₹10 Live Test Verified")
                }
                normalized == "failed" || normalized == "cancelled" || normalized.contains("fail") -> {
                    val resolvedUtr = item.utrId.ifBlank { item.id }
                    finishAttempt("Failed", resolvedUtr, "${request.gatewayKey.displayName} ₹10 Live Test Failed")
                }
            }
        }
    }

    // 3. Poll Paytm session endpoint if Paytm DirectUrl session is active
    LaunchedEffect(uiState) {
        val active = uiState as? InAppCheckoutUiState.ActiveWebView ?: return@LaunchedEffect
        if (active.paytmSessionId.isBlank() || active.paytmAuthToken.isBlank()) return@LaunchedEffect
        while (isActive && !completionHandled.get()) {
            delay(3000L)
            val polled = repository.pollPaytmSessionStatus(active.paytmSessionId, active.paytmAuthToken)
            if (polled != null) {
                val (status, utr) = polled
                finishAttempt(status, utr, "${request.gatewayKey.displayName} ₹10 Live Test ($status)")
                break
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("inapp_payment_screen"),
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TopLeftBackButton(
                            onClick = { handleBackPress() },
                            enabled = !isFinalizing,
                            testTag = "inapp_payment_back_button"
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🧪 ₹10 Live Test • ${request.gatewayKey.displayName}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${request.trackId} • ${request.invoiceNo}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            color = Color(0xFF064E3B),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Encrypted Checkout",
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "₹10 LIVE",
                                    color = Color(0xFF34D399),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    if (uiState is InAppCheckoutUiState.ActiveWebView && webViewProgress in 1..99) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { webViewProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (uiState is InAppCheckoutUiState.ActiveWebView) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onDismissKeepPending() },
                            enabled = !isFinalizing,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("inapp_payment_keep_pending_btn")
                        ) {
                            Text("Keep In Process", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Button(
                            onClick = {
                                finishAttempt(
                                    status = "Failed",
                                    utr = request.txnid,
                                    note = "Operator marked ${request.gatewayKey.displayName} ₹10 test Failed"
                                )
                            },
                            enabled = !isFinalizing,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFDC2626),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("inapp_payment_mark_failed_btn")
                        ) {
                            Text("Mark Failed", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (val state = uiState) {
                is InAppCheckoutUiState.Preparing -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = state.stepMessage,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Track: ${request.trackId} • Invoice: ${request.invoiceNo}",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                is InAppCheckoutUiState.ActiveWebView -> {
                    GatewayCheckoutWebView(
                        launch = state.launch,
                        onWebViewCreated = { webViewRef = it },
                        onProgressChanged = { webViewProgress = it },
                        onCallbackDetected = { status, utr ->
                            finishAttempt(status, utr, "${request.gatewayKey.displayName} ₹10 Live Test ($status)")
                        },
                        onLaunchExternalUri = { uri ->
                            try {
                                val intent = if (uri.scheme.equals("intent", ignoreCase = true)) {
                                    Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                                } else {
                                    Intent(Intent.ACTION_VIEW, uri)
                                }.apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                            }
                        }
                    )
                }

                is InAppCheckoutUiState.Failed -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = Color(0xFFEF4444),
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "${request.gatewayKey.displayName} Checkout Could Not Launch",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = state.errorMessage,
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Attempt logged as Failed • ${request.trackId} • ${request.invoiceNo}",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { reloadNonce++ },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("inapp_payment_retry_btn")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    if (state.failedRecord != null) {
                                        Button(
                                            onClick = { onCompleted(state.failedRecord) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                            modifier = Modifier
                                                .weight(1.25f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("inapp_payment_view_record_btn")
                                        ) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("View Record / PDF", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isFinalizing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text(
                                text = "Generating verified A4 test receipt...",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun GatewayCheckoutWebView(
    launch: GatewayCheckoutLaunch,
    onWebViewCreated: (WebView) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onCallbackDetected: (status: String, utr: String) -> Unit,
    onLaunchExternalUri: (Uri) -> Unit
) {
    val htmlPostPayload = remember(launch) {
        when (launch) {
            is GatewayCheckoutLaunch.HtmlFormPost -> buildAutoSubmitHtml(launch.actionUrl, launch.params)
            else -> null
        }
    }

    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .testTag("inapp_payment_webview"),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = true
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        onProgressChanged(newProgress)
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return false
                        val urlStr = uri.toString()
                        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()

                        if (scheme in listOf("upi", "tez", "phonepe", "paytmmp", "gpay", "bhim", "intent")) {
                            onLaunchExternalUri(uri)
                            return true
                        }
                        if (inspectCallbackUrl(uri, onCallbackDetected)) {
                            return true
                        }
                        return false
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        val raw = url ?: return
                        val uri = Uri.parse(raw)
                        inspectCallbackUrl(uri, onCallbackDetected)
                    }
                }

                onWebViewCreated(this)

                when (launch) {
                    is GatewayCheckoutLaunch.HtmlFormPost -> {
                        loadDataWithBaseURL(
                            "https://oneclickinternetbroadbandservices.com",
                            htmlPostPayload.orEmpty(),
                            "text/html",
                            "UTF-8",
                            null
                        )
                    }
                    is GatewayCheckoutLaunch.DirectUrl -> {
                        loadUrl(launch.url)
                    }
                    is GatewayCheckoutLaunch.Error -> Unit
                }
            }
        }
    )
}

private fun inspectCallbackUrl(
    uri: Uri,
    onCallbackDetected: (status: String, utr: String) -> Unit
): Boolean {
    val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
    if (!host.contains("oneclickinternetbroadbandservices.com")) return false

    val paymentParam = (uri.getQueryParameter("payment")
        ?: uri.getQueryParameter("payu_status")
        ?: uri.getQueryParameter("status")).orEmpty().lowercase(Locale.ROOT)
    val verifiedParam = uri.getQueryParameter("verified").orEmpty().lowercase(Locale.ROOT)
    val utr = (uri.getQueryParameter("utr")
        ?: uri.getQueryParameter("bank_ref_num")
        ?: uri.getQueryParameter("mihpayid")
        ?: uri.getQueryParameter("txnid")
        ?: uri.getQueryParameter("orderId")).orEmpty()

    return when {
        paymentParam in listOf("success", "paid", "completed") || verifiedParam == "true" -> {
            onCallbackDetected("Paid", utr)
            true
        }
        paymentParam in listOf("failed", "failure", "cancelled", "cancel") || verifiedParam == "false" -> {
            onCallbackDetected("Failed", utr)
            true
        }
        else -> {
            // Do not intercept /api/.../callback POST-redirect pages until redirected to final query status URL
            false
        }
    }
}

private fun buildAutoSubmitHtml(actionUrl: String, params: Map<String, String>): String {
    fun escapeHtml(v: String): String = v
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    val hiddenInputs = params.entries.joinToString("\n") { (k, v) ->
        """<input type="hidden" name="${escapeHtml(k)}" value="${escapeHtml(v)}" />"""
    }
    return """
        <!DOCTYPE html>
        <html>
        <head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head>
        <body style="font-family:sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;background:#0f172a;color:#e2e8f0;margin:0;">
          <div style="text-align:center;padding:20px;">
            <p style="font-size:15px;font-weight:700;margin:0 0 8px;">Redirecting to Secure Checkout…</p>
            <p style="font-size:12px;color:#94a3b8;margin:0;">OneClick Internet Broadband Services • ₹10.00 Live Test</p>
          </div>
          <form id="ocfGwForm" method="POST" action="${escapeHtml(actionUrl)}">
            $hiddenInputs
          </form>
          <script>document.getElementById('ocfGwForm').submit();</script>
        </body>
        </html>
    """.trimIndent()
}
