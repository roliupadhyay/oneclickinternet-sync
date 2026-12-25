package com.oneclick.adminsync.ui.dashboard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.oneclick.adminsync.R
import com.oneclick.adminsync.data.model.BilingualNotice
import com.oneclick.adminsync.data.model.CustomerActivityItem
import com.oneclick.adminsync.data.model.CustomerDocumentItem
import com.oneclick.adminsync.data.model.CustomerLogItem
import com.oneclick.adminsync.data.model.PaymentGatewayKey
import com.oneclick.adminsync.data.model.PaymentGatewaysConfig
import com.oneclick.adminsync.data.model.PaymentModeKey
import com.oneclick.adminsync.data.model.PromoBannerConfig
import com.oneclick.adminsync.data.model.ServiceRequestItem
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.data.repository.OneClickRepository
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.oneclick.adminsync.notifications.AdminAlertMessagingService
import com.oneclick.adminsync.notifications.AdminAlertMonitorService
import com.oneclick.adminsync.notifications.AdminAlertNotifier
import com.oneclick.adminsync.notifications.BatteryOptimizationHelper
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.components.SubSectionBackHeader
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.BuildConfig
import com.oneclick.adminsync.update.AppUpdateInfo
import com.oneclick.adminsync.update.InAppUpdater
import com.oneclick.adminsync.update.UpdateCheckResult
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

fun classifyTransactionTab(item: TransactionItem): String {
    val s = item.paymentStatus.ifBlank { item.status }.trim().lowercase(Locale.ROOT)
    return when {
        s.contains("refund") || s.contains("revers") -> "Refunded"
        item.isPaid || s == "paid" || s == "success" || s == "completed" || s == "verified" || s == "installed & active" || s == "active" -> "Paid"
        s == "failed" || s == "cancelled" || s.contains("fail") -> "Failed"
        s == "unpaid" -> "Unpaid"
        s.contains("process") || s.contains("initiated") || s.contains("pending") || s.contains("gateway") -> "In Process"
        else -> "In Process"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    initialTab: String? = null,
    onTabHandled: () -> Unit = {},
    onLogout: () -> Unit,
    autoStartUpdate: Boolean = false,
    intentUpdateInfo: AppUpdateInfo? = null,
    onAutoStartUpdateHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val repository = remember { OneClickRepository(context) }
    val scope = rememberCoroutineScope()

    var activeSection by remember { mutableStateOf("home") } // "home", "payments", "live_test", "customers", "requests", "logs", "push_poster"
    var transactions by remember { mutableStateOf<List<TransactionItem>>(emptyList()) }
    var customerEntries by remember { mutableStateOf<List<UnifiedCustomerEntry>>(emptyList()) }
    var serviceRequests by remember { mutableStateOf<List<ServiceRequestItem>>(emptyList()) }
    var customerActivities by remember { mutableStateOf<List<CustomerActivityItem>>(emptyList()) }
    var completingRequestIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var paymentGatewaysConfig by remember { mutableStateOf(PaymentGatewaysConfig()) }
    var paymentGatewaysSynced by remember { mutableStateOf(false) }
    var updatingGatewayKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showGatewayManager by remember { mutableStateOf(false) }
    var notices by remember { mutableStateOf<List<BilingualNotice>>(emptyList()) }
    var showNoticeCreator by remember { mutableStateOf(false) }
    var customerDocuments by remember { mutableStateOf<List<CustomerDocumentItem>>(emptyList()) }
    var showDocumentVault by remember { mutableStateOf(false) }
    var customerLogs by remember { mutableStateOf<List<CustomerLogItem>>(emptyList()) }
    var promoBannerConfig by remember { mutableStateOf(PromoBannerConfig()) }
    var promoBannerSynced by remember { mutableStateOf(false) }
    var isUploadingPromoBanner by remember { mutableStateOf(false) }
    var promoBannerUploadProgress by remember { mutableIntStateOf(0) }
    var isUpdatingPromoBannerVisibility by remember { mutableStateOf(false) }
    var isResettingPromoBanner by remember { mutableStateOf(false) }
    var promoBannerError by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("Paid") }
    var selectedMode by remember { mutableStateOf("All Modes") }
    var entryFilter by remember { mutableStateOf("All") }
    var requestFilter by remember { mutableStateOf("All") }
    var logFilter by remember { mutableStateOf("All Logs") }

    var showAddDialog by remember { mutableStateOf(false) }
    var showCustomBillDialog by remember { mutableStateOf(false) }
    var previewInvoiceItem by remember { mutableStateOf<TransactionItem?>(null) }
    var selectedTestGateway by remember { mutableStateOf(PaymentGatewayKey.PAYU) }
    var activeGatewayTestRequest by remember { mutableStateOf<GatewayTestLaunchRequest?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var newAlertMessage by remember { mutableStateOf<String?>(null) }
    var markAsPaidTarget by remember { mutableStateOf<TransactionItem?>(null) }
    var markAsUnpaidTarget by remember { mutableStateOf<TransactionItem?>(null) }
    var editUtrTarget by remember { mutableStateOf<TransactionItem?>(null) }
    var isSavingUtr by remember { mutableStateOf(false) }
    var busyApprovalIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var assignTechTarget by remember { mutableStateOf<TechnicianDispatchTarget?>(null) }
    var isAssigningTech by remember { mutableStateOf(false) }
    var assignTechError by remember { mutableStateOf<String?>(null) }

    var otpVerifyTarget by remember { mutableStateOf<TechnicianDispatchTarget?>(null) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var otpVerifyError by remember { mutableStateOf<String?>(null) }

    // In-App Direct APK Update State (downloads into cacheDir/updates/AdminSync-update.apk)
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var isUpToDate by remember { mutableStateOf(false) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var downloadStatusText by remember { mutableStateOf("") }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }
    var needsInstallPermissionHint by remember { mutableStateOf(false) }
    var updateErrorText by remember { mutableStateOf<String?>(null) }

    var previousCount by remember { mutableIntStateOf(-1) }
    var isBatteryUnrestricted by remember {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBatteryUnrestricted = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            AdminAlertMonitorService.start(context)
        }
    }

    LaunchedEffect(initialTab) {
        if (initialTab == "requests" || initialTab == "customers" || initialTab == "payments" || initialTab == "logs" || initialTab == "home" || initialTab == "live_test" || initialTab == "push_poster") {
            activeSection = initialTab
            onTabHandled()
        }
    }

    LaunchedEffect(Unit) {
        AdminAlertNotifier.ensureChannel(context)
        AdminAlertMessagingService.subscribeToAdminAlerts(context)
        AdminAlertMonitorService.start(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // Politely request unrestricted battery optimization once so 24×7 alerts survive doze/swipe-away
        val prefs = context.getSharedPreferences("oneclick_operator_prefs", Context.MODE_PRIVATE)
        if (!BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context) &&
            !prefs.getBoolean("battery_opt_prompted", false)
        ) {
            prefs.edit().putBoolean("battery_opt_prompted", true).apply()
            BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context)
        }
    }

    // Real-time Firestore snapshot listener for app_config/admin_sync_update
    DisposableEffect(Unit) {
        val registration = try {
            com.oneclick.adminsync.AdminSyncApplication.configureRealtimeFirestore()
            val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
            db.collection("app_config").document("admin_sync_update")
                .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snap, _ ->
                    val data = snap?.data ?: return@addSnapshotListener
                    val remoteCode = (data["versionCode"] as? Number)?.toInt()
                        ?: (data["buildIndex"] as? Number)?.toInt()
                        ?: data["versionCode"]?.toString()?.toIntOrNull()
                        ?: data["buildIndex"]?.toString()?.toIntOrNull() ?: 0

                    if (remoteCode > BuildConfig.VERSION_CODE) {
                        val versionName = (data["versionName"] as? String)?.takeIf { it.isNotBlank() }
                            ?: (data["versionLabel"] as? String)?.takeIf { it.isNotBlank() }
                            ?: "v$remoteCode"
                        val apkUrl = (data["downloadUrl"] as? String)?.takeIf { it.isNotBlank() }
                            ?: (data["apkUrl"] as? String)?.takeIf { it.isNotBlank() }
                            ?: "https://github.com/roliupadhyay/oneclickinternet-sync/releases/download/$versionName/OneClickAdmin_Sync-$versionName.apk"

                        val whatsNewList = (data["whatsNew"] as? List<*>)
                            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() } }
                            ?.takeIf { it.isNotEmpty() }
                            ?: InAppUpdater.DEFAULT_WHATS_NEW

                        val info = AppUpdateInfo(
                            buildIndex = remoteCode,
                            versionLabel = versionName,
                            fileName = "OneClickAdmin_Sync-$versionName.apk",
                            apkUrl = apkUrl,
                            whatsNew = whatsNewList
                        )
                        val isDifferentVersion = availableUpdate?.buildIndex != info.buildIndex
                        availableUpdate = info
                        isUpToDate = false
                        updateErrorText = null
                        if (isDifferentVersion) {
                            downloadedApkFile = null
                            downloadProgress = 0
                            needsInstallPermissionHint = false
                        }
                        showUpdateDialog = true
                    }
                }
        } catch (_: Exception) {
            null
        }
        onDispose { registration?.remove() }
    }

    LaunchedEffect(intentUpdateInfo) {
        if (intentUpdateInfo != null && intentUpdateInfo.buildIndex > BuildConfig.VERSION_CODE) {
            val isDifferentVersion = availableUpdate?.buildIndex != intentUpdateInfo.buildIndex
            availableUpdate = intentUpdateInfo
            isUpToDate = false
            updateErrorText = null
            if (isDifferentVersion) {
                downloadedApkFile = null
                downloadProgress = 0
                needsInstallPermissionHint = false
            }
            showUpdateDialog = true
        }
    }

    LaunchedEffect(autoStartUpdate, availableUpdate) {
        val targetUpdate = availableUpdate ?: intentUpdateInfo
        if (autoStartUpdate && targetUpdate != null && !isDownloadingUpdate && downloadedApkFile == null) {
            availableUpdate = targetUpdate
            showUpdateDialog = true
            isDownloadingUpdate = true
            updateErrorText = null
            downloadedApkFile = null
            needsInstallPermissionHint = false
            downloadProgress = 0
            downloadStatusText = "Starting..."
            onAutoStartUpdateHandled()
            scope.launch {
                val result = InAppUpdater.downloadUpdateApk(
                    context = context,
                    updateInfo = targetUpdate,
                    onProgress = { pct, bytesRead, totalBytes ->
                        downloadProgress = pct
                        val mbRead = String.format(Locale.US, "%.1f", bytesRead / (1024.0 * 1024.0))
                        downloadStatusText = if (totalBytes > 0) {
                            val mbTotal = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
                            "$mbRead MB / $mbTotal MB"
                        } else {
                            "$mbRead MB"
                        }
                    }
                )
                isDownloadingUpdate = false
                result.fold(
                    onSuccess = { apkFile ->
                        downloadProgress = 100
                        downloadedApkFile = apkFile
                        updateErrorText = null
                        if (apkFile.length() > 5_000_000L) {
                            val autoInstall = InAppUpdater.installDownloadedApk(context, apkFile)
                            autoInstall.fold(
                                onSuccess = { launched ->
                                    needsInstallPermissionHint = !launched
                                },
                                onFailure = { err ->
                                    updateErrorText = "Tap Install Now: ${err.message ?: "Installer could not start"}"
                                }
                            )
                        }
                    },
                    onFailure = { err ->
                        updateErrorText = "Download failed: ${err.message ?: "Check network connection"}"
                    }
                )
            }
        }
    }

    fun triggerUpdateCheck(isManual: Boolean) {
        if (isCheckingUpdate) return
        isCheckingUpdate = true
        scope.launch {
            val result = InAppUpdater.checkForUpdate()
            isCheckingUpdate = false
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val isDifferentVersion = availableUpdate?.buildIndex != result.info.buildIndex
                    availableUpdate = result.info
                    isUpToDate = false
                    updateErrorText = null
                    if (isDifferentVersion) {
                        downloadedApkFile = null
                        downloadProgress = 0
                        needsInstallPermissionHint = false
                    }
                    showUpdateDialog = true
                }
                is UpdateCheckResult.UpToDate -> {
                    availableUpdate = null
                    isUpToDate = true
                    if (isManual) {
                        Toast.makeText(
                            context,
                            "${BuildConfig.VERSION_NAME} • Latest ✓ (No update needed)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                is UpdateCheckResult.Failed -> {
                    if (isManual) {
                        Toast.makeText(
                            context,
                            result.message,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        triggerUpdateCheck(false)

        // 1. Real-time Payments, Bookings & Renewals
        launch {
            repository.observeAllTransactions().collectLatest { list ->
                if (previousCount != -1 && list.size > previousCount) {
                    val latest = list.firstOrNull()
                    // Avoid double-notifying bookings; observeUnifiedCustomerEntries sends full rich alert
                    if (latest?.collection != "bookings") {
                        val title = when {
                            latest?.isIptvActivation == true -> "📺 One IPTV Activation"
                            latest?.isTicket == true -> "🎫 New Support Ticket"
                            latest?.isRenewal == true -> "♻️ New Plan Renewal"
                            else -> "💰 New Payment Received"
                        }
                        val alert = if (latest != null) {
                            when {
                                latest.isIptvActivation -> "${latest.customerName} (${latest.planType})"
                                latest.isTicket -> "${latest.customerName} (${latest.planType})"
                                else -> "₹${latest.amount.toInt()} from ${latest.customerName} (${latest.planType})"
                            }
                        } else {
                            "New transaction received in real time!"
                        }
                        if (latest != null) {
                            AdminAlertNotifier.notifyTransactionItem(context, latest)
                        } else {
                            AdminAlertNotifier.notifyTransaction(
                                context = context,
                                title = title,
                                body = alert,
                                notificationKey = System.currentTimeMillis().toString()
                            )
                        }
                        newAlertMessage = "$title • $alert"
                        Toast.makeText(context, "$title: $alert", Toast.LENGTH_LONG).show()
                    }
                }
                previousCount = list.size
                transactions = list
            }
        }

        // 2. Real-time Unified Customer Entries (bookings, customers, partial_leads from Website & Fiber App)
        launch {
            repository.observeUnifiedCustomerEntries().collect { update ->
                customerEntries = update.items
                update.newlyAdded.forEach { entry ->
                    AdminAlertNotifier.notifyCustomerEntry(context, entry)
                    newAlertMessage = "${entry.notificationTitle} • ${entry.notificationBody}"
                    Toast.makeText(
                        context,
                        "${entry.notificationTitle}: ${entry.name} (${entry.mobile})",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        // 3. Real-time Customer Service Requests (Address, Wi-Fi Password, MAC Reset)
        launch {
            repository.observeServiceRequests().collect { update ->
                serviceRequests = update.items
                update.newlyAdded.forEach { req ->
                    AdminAlertNotifier.notifyServiceRequest(context, req)
                    newAlertMessage = "${req.notificationTitle} • ${req.notificationBody}"
                    Toast.makeText(
                        context,
                        "${req.notificationTitle}: ${req.notificationBody}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        // 4. Real-time Customer Activities (Login, Booking, Renewal, etc.)
        launch {
            repository.observeCustomerActivities().collect { update ->
                customerActivities = update.items
                update.newlyAdded.forEach { act ->
                    AdminAlertNotifier.notifyCustomerActivity(context, act)
                    newAlertMessage = "📌 ${act.displayTitle} • ${act.displayBody}"
                }
            }
        }

        // 5. Real-time Payment Gateway Hide / Unhide config (app_config/payment_gateways)
        launch {
            repository.observePaymentGatewaysConfig().collect { cfg ->
                paymentGatewaysConfig = cfg
                paymentGatewaysSynced = true
            }
        }

        // 6. Real-time Bilingual Customer Notices & Pop-Ups (notices)
        launch {
            repository.observeNotices().collect { list ->
                notices = list
            }
        }

        // 7. Real-time Customer Document Vault (customer_documents)
        launch {
            repository.observeCustomerDocuments().collect { docs ->
                customerDocuments = docs
            }
        }

        // 8. Real-time Live Visitor & Customer Logs (customer_logs)
        launch {
            repository.observeCustomerLogs().collect { logs ->
                customerLogs = logs
            }
        }

        // 9. Real-time Promo Poster Banner Manager config (app_config/promo_banners)
        launch {
            repository.observePromoBannerConfig().collect { cfg ->
                promoBannerConfig = cfg
                promoBannerSynced = true
            }
        }
    }

    val calendar = Calendar.getInstance()
    val todayDay = calendar.get(Calendar.DAY_OF_YEAR)
    val todayYear = calendar.get(Calendar.YEAR)
    val currentMonth = calendar.get(Calendar.MONTH)
    val currentYear = calendar.get(Calendar.YEAR)

    val todayTotal = remember(transactions) {
        transactions.filter {
            val cal = Calendar.getInstance().apply { time = it.timestamp.toDate() }
            !it.isTicket && it.isPaid && cal.get(Calendar.DAY_OF_YEAR) == todayDay && cal.get(Calendar.YEAR) == todayYear
        }.sumOf { it.amount }
    }

    val monthTotal = remember(transactions) {
        transactions.filter {
            val cal = Calendar.getInstance().apply { time = it.timestamp.toDate() }
            !it.isTicket && it.isPaid && cal.get(Calendar.MONTH) == currentMonth && cal.get(Calendar.YEAR) == currentYear
        }.sumOf { it.amount }
    }

    val pendingCount = remember(transactions) {
        transactions.count { !it.isTicket && !it.isPaid && !it.status.equals("Failed", ignoreCase = true) }
    }
    val successfulCount = remember(transactions) {
        transactions.count { !it.isTicket && it.isPaid }
    }
    val tickets = remember(transactions) {
        transactions.filter { it.isTicket }
    }
    val pendingServiceRequestsCount = remember(serviceRequests, tickets) {
        serviceRequests.count { !it.isCompleted } + tickets.count { !it.isInstalledOrResolved }
    }
    val recentTechnicians = remember(transactions, customerEntries) {
        val map = LinkedHashMap<String, TechnicianPreset>()
        transactions.forEach { t ->
            if (t.technicianName.isNotBlank()) {
                val key = t.technicianName.trim().lowercase(Locale.ROOT)
                if (!map.containsKey(key)) {
                    map[key] = TechnicianPreset(t.technicianName.trim(), t.technicianPhone.trim())
                }
            }
        }
        customerEntries.forEach { e ->
            if (e.technicianName.isNotBlank()) {
                val key = e.technicianName.trim().lowercase(Locale.ROOT)
                if (!map.containsKey(key)) {
                    map[key] = TechnicianPreset(e.technicianName.trim(), e.technicianPhone.trim())
                }
            }
        }
        map.values.toList()
    }

    val paidCount = remember(transactions) { transactions.count { classifyTransactionTab(it) == "Paid" } }
    val inProcessCount = remember(transactions) { transactions.count { classifyTransactionTab(it) == "In Process" } }
    val failedCount = remember(transactions) { transactions.count { classifyTransactionTab(it) == "Failed" } }
    val unpaidCount = remember(transactions) { transactions.count { classifyTransactionTab(it) == "Unpaid" } }
    val refundedCount = remember(transactions) { transactions.count { classifyTransactionTab(it) == "Refunded" } }

    fun handleQuickStatusUpdate(item: TransactionItem, newStatus: String) {
        if (item.id in busyApprovalIds) return
        busyApprovalIds = busyApprovalIds + item.id
        scope.launch {
            val res = repository.updateTransactionPaymentStatus(
                item = item,
                newStatus = newStatus,
                paymentMethod = item.paymentMethod,
                utrId = item.utrId
            )
            busyApprovalIds = busyApprovalIds - item.id
            res.fold(
                onSuccess = {
                    Toast.makeText(
                        context,
                        "${item.customerName}: Marked $newStatus (synced live)",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onFailure = { err ->
                    Toast.makeText(
                        context,
                        "Status update failed: ${err.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            )
        }
    }

    fun handleToggleCustomerKyc(
        item: TransactionItem,
        matchedCustomer: UnifiedCustomerEntry?,
        verify: Boolean
    ) {
        if (item.id in busyApprovalIds) return
        busyApprovalIds = busyApprovalIds + item.id
        scope.launch {
            val res = repository.updateCustomerKycStatus(
                userId = item.userId.ifBlank { matchedCustomer?.userId.orEmpty() },
                mobileNumber = item.mobileNumber.ifBlank { matchedCustomer?.mobile.orEmpty() },
                customerName = item.customerName.ifBlank { matchedCustomer?.name.orEmpty() },
                verified = verify,
                knownCustomerDocId = if (matchedCustomer?.collection == "customers") matchedCustomer.id else "",
                latestInvoiceNo = item.invoiceNo.ifBlank { if (item.isPaid) item.displayInvoiceNo else "" },
                latestAmount = item.amount,
                latestPlanName = item.planType,
                latestGateway = item.displayGatewayMode,
                latestUtr = item.utrId,
                latestTrackId = item.displayTrackId
            )
            busyApprovalIds = busyApprovalIds - item.id
            res.fold(
                onSuccess = {
                    val label = if (verify) "KYC Verified & Active" else "KYC Pending"
                    Toast.makeText(
                        context,
                        "${item.customerName}: $label (synced live)",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onFailure = { err ->
                    Toast.makeText(
                        context,
                        "KYC update failed: ${err.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            )
        }
    }

    val filteredTransactions = remember(transactions, searchQuery, selectedFilter, selectedMode) {
        transactions.filter { item ->
            val matchesSearch = searchQuery.isBlank() ||
                item.customerName.contains(searchQuery, ignoreCase = true) ||
                item.mobileNumber.contains(searchQuery, ignoreCase = true) ||
                item.utrId.contains(searchQuery, ignoreCase = true) ||
                item.userId.contains(searchQuery, ignoreCase = true) ||
                item.technicianName.contains(searchQuery, ignoreCase = true) ||
                item.trackId.contains(searchQuery, ignoreCase = true) ||
                item.invoiceNo.contains(searchQuery, ignoreCase = true) ||
                item.displayInvoiceNo.contains(searchQuery, ignoreCase = true) ||
                item.gateway.contains(searchQuery, ignoreCase = true) ||
                item.sourceBadgeLabel.contains(searchQuery, ignoreCase = true)

            val matchesTab = classifyTransactionTab(item) == selectedFilter

            val matchesMode = when (selectedMode) {
                "🧪 TEST ₹10" -> item.isTestPayment
                "PayU" -> item.paymentMethod.contains("PayU", ignoreCase = true) || item.gateway.contains("PayU", ignoreCase = true)
                "Easebuzz" -> item.paymentMethod.contains("Easebuzz", ignoreCase = true) || item.gateway.contains("Easebuzz", ignoreCase = true)
                "Paytm" -> item.paymentMethod.contains("Paytm", ignoreCase = true) || item.gateway.contains("Paytm", ignoreCase = true)
                "Zaakpay" -> item.paymentMethod.contains("Zaakpay", ignoreCase = true) || item.gateway.contains("Zaakpay", ignoreCase = true)
                "PhonePe" -> item.paymentMethod.contains("PhonePe", ignoreCase = true)
                "UPI" -> item.paymentMethod.contains("UPI", ignoreCase = true)
                "Cash" -> item.paymentMethod.contains("Cash", ignoreCase = true)
                else -> true
            }

            matchesSearch && matchesTab && matchesMode
        }.sortedWith(
            compareByDescending<TransactionItem> { it.timestamp.seconds }
                .thenByDescending { it.timestamp.nanoseconds }
        )
    }

    if (showGatewayManager) {
        PaymentGatewayManagerScreen(
            config = paymentGatewaysConfig,
            isSynced = paymentGatewaysSynced,
            updatingKeys = updatingGatewayKeys,
            onBack = { showGatewayManager = false },
            onHome = {
                showGatewayManager = false
                activeSection = "home"
            },
            onToggleGateway = { key, enabled ->
                val prev = paymentGatewaysConfig
                paymentGatewaysConfig = paymentGatewaysConfig.withGateway(key, enabled)
                updatingGatewayKeys = updatingGatewayKeys + key.docKey
                scope.launch {
                    val res = repository.updatePaymentGateway(
                        key = key,
                        enabled = enabled,
                        easebuzzUpiEnabled = paymentGatewaysConfig.modesFor(PaymentGatewayKey.EASEBUZZ).upi
                    )
                    updatingGatewayKeys = updatingGatewayKeys - key.docKey
                    res.fold(
                        onSuccess = {
                            val label = if (enabled) "GATEWAY ON" else "ALL HIDE"
                            Toast.makeText(
                                context,
                                "${key.displayName}: $label synced to Website & Fiber App",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            paymentGatewaysConfig = prev
                            Toast.makeText(
                                context,
                                "Failed to update ${key.displayName}: ${err.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            },
            onToggleMode = { key, mode, enabled ->
                val opKey = "${key.docKey}.${mode.docKey}"
                val prev = paymentGatewaysConfig
                paymentGatewaysConfig = paymentGatewaysConfig.withGatewayMode(key, mode, enabled)
                updatingGatewayKeys = updatingGatewayKeys + opKey
                scope.launch {
                    val res = repository.updatePaymentGatewayMode(
                        key = key,
                        mode = mode,
                        enabled = enabled,
                        gatewayMasterEnabled = paymentGatewaysConfig.isEnabled(key)
                    )
                    updatingGatewayKeys = updatingGatewayKeys - opKey
                    res.fold(
                        onSuccess = {
                            val stateWord = if (enabled) "ON" else "HIDDEN"
                            Toast.makeText(
                                context,
                                "${key.displayName} • ${mode.displayName}: $stateWord synced",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            paymentGatewaysConfig = prev
                            Toast.makeText(
                                context,
                                "Failed to update ${mode.displayName}: ${err.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            },
            onSetAllModes = { key, enabled ->
                val opKey = "${key.docKey}_all"
                val prev = paymentGatewaysConfig
                val updated = paymentGatewaysConfig.withAllModesFor(key, enabled)
                paymentGatewaysConfig = updated
                updatingGatewayKeys = updatingGatewayKeys + opKey
                scope.launch {
                    val res = repository.updateAllModesForGateway(
                        key = key,
                        modes = updated.modesFor(key),
                        gatewayMasterEnabled = updated.isEnabled(key)
                    )
                    updatingGatewayKeys = updatingGatewayKeys - opKey
                    res.fold(
                        onSuccess = {
                            Toast.makeText(
                                context,
                                "${key.displayName}: All 5 modes set ${if (enabled) "ON" else "OFF"}",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            paymentGatewaysConfig = prev
                            Toast.makeText(
                                context,
                                "Failed to update modes: ${err.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
        return
    }

    if (showNoticeCreator) {
        val knownUserIds = remember(transactions, customerEntries) {
            (transactions.map { it.userId.trim() } + customerEntries.map { it.userId.trim() })
                .filter { it.isNotBlank() && !it.equals("New Booking", ignoreCase = true) }
                .distinct()
        }
        BilingualNoticeCreatorScreen(
            notices = notices,
            knownUserIds = knownUserIds,
            onBack = { showNoticeCreator = false },
            onHome = {
                showNoticeCreator = false
                activeSection = "home"
            },
            onPublishNotice = { targetUserId, area, type, titleEn, titleMr, messageEn, messageMr, attachmentUri, onUploadProgress ->
                repository.publishBilingualNotice(
                    targetUserId = targetUserId,
                    area = area,
                    type = type,
                    titleEn = titleEn,
                    titleMr = titleMr,
                    messageEn = messageEn,
                    messageMr = messageMr,
                    attachmentUri = attachmentUri,
                    onUploadProgress = onUploadProgress
                )
            },
            onDeleteNotice = { noticeId -> repository.deleteNotice(noticeId) },
            onDeleteNoticesByIds = { ids -> repository.deleteNoticesByIds(ids) },
            onDeleteAllNotices = { repository.deleteAllNotices() }
        )
        return
    }

    if (activeGatewayTestRequest != null) {
        InAppPaymentScreen(
            request = activeGatewayTestRequest!!,
            repository = repository,
            onCompleted = { savedTx ->
                activeGatewayTestRequest = null
                activeSection = "payments"
                selectedFilter = classifyTransactionTab(savedTx)
                previewInvoiceItem = savedTx
                Toast.makeText(
                    context,
                    "${savedTx.paymentMethod} ₹10 Test (${savedTx.status}) • Opening invoice ${savedTx.displayInvoiceNo}",
                    Toast.LENGTH_LONG
                ).show()
            },
            onDismissKeepPending = {
                val req = activeGatewayTestRequest
                activeGatewayTestRequest = null
                activeSection = "payments"
                selectedFilter = "In Process"
                if (req != null) {
                    Toast.makeText(
                        context,
                        "${req.gatewayKey.displayName} test (${req.trackId}) kept in In Process",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onHome = {
                activeGatewayTestRequest = null
                activeSection = "home"
            }
        )
        return
    }

    if (showDocumentVault) {
        CustomerDocumentVaultScreen(
            customerDocuments = customerDocuments,
            customerEntries = customerEntries,
            transactions = transactions,
            onBack = { showDocumentVault = false },
            onHome = {
                showDocumentVault = false
                activeSection = "home"
            },
            onOpenInvoice = { txn -> previewInvoiceItem = txn },
            onUploadDocument = { uid, name, mobile, docType, uri ->
                repository.uploadCustomerDocument(
                    context = context,
                    userId = uid,
                    customerName = name,
                    mobileNumber = mobile,
                    documentType = docType,
                    sourceUri = uri
                )
            },
            onDeleteDocument = { docId -> repository.deleteCustomerDocument(docId) }
        )
        if (previewInvoiceItem != null) {
            InvoicePreviewDialog(
                item = previewInvoiceItem!!,
                onDismiss = { previewInvoiceItem = null },
                onHome = {
                    previewInvoiceItem = null
                    showDocumentVault = false
                    activeSection = "home"
                }
            )
        }
        return
    }

    BackHandler(enabled = activeSection != "home") {
        activeSection = "home"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_oneclick_logo),
                            contentDescription = "OneClickAdmin_Sync Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "OneClickAdmin_Sync",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                when {
                                    availableUpdate != null -> {
                                        Surface(
                                            color = Color(0xFFF59E0B).copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier
                                                .clickable { showUpdateDialog = true }
                                                .testTag("header_update_available_badge")
                                        ) {
                                            Text(
                                                text = "Update ${availableUpdate!!.versionLabel}",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFFBBF24),
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    isUpToDate -> {
                                        Surface(
                                            color = Color(0xFF10B981).copy(alpha = 0.20f),
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier.testTag("header_latest_badge")
                                        ) {
                                            Text(
                                                text = "${BuildConfig.VERSION_NAME} • Latest ✓",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF34D399),
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = BuildConfig.VERSION_NAME,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    text = if (isCheckingUpdate) "Checking..." else "Check for Updates",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .clickable { triggerUpdateCheck(true) }
                                        .testTag("check_for_updates_button")
                                )
                                Surface(
                                    color = if (isBatteryUnrestricted) {
                                        Color(0xFF10B981).copy(alpha = 0.16f)
                                    } else {
                                        Color(0xFFF59E0B).copy(alpha = 0.20f)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier
                                        .clickable {
                                            if (!isBatteryUnrestricted) {
                                                BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(context)
                                            } else {
                                                AdminAlertMessagingService.subscribeToAdminAlerts(context)
                                                AdminAlertMonitorService.start(context)
                                                Toast.makeText(
                                                    context,
                                                    "24×7 alerts active • Unrestricted battery & admin_alerts FCM enabled",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        }
                                        .testTag("battery_unrestricted_badge")
                                ) {
                                    Text(
                                        text = if (isBatteryUnrestricted) "24×7 ✓" else "Allow 24×7",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isBatteryUnrestricted) Color(0xFF34D399) else Color(0xFFFBBF24),
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                actions = {
                    IconButton(
                        onClick = {
                            val pdfRes = InvoicePdfHelper.generateSummaryPdf(
                                context = context,
                                transactions = filteredTransactions,
                                filterLabel = selectedFilter
                            )
                            pdfRes.fold(
                                onSuccess = { file ->
                                    val saved = InvoicePdfHelper.downloadPdfToDevice(context, file)
                                    saved.fold(
                                        onSuccess = { msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        },
                                        onFailure = { err ->
                                            Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                },
                                onFailure = { err ->
                                    Toast.makeText(context, "PDF error: ${err.message}", Toast.LENGTH_SHORT).show()
                                }
                            )
                        },
                        modifier = Modifier.testTag("download_summary_pdf_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureAsPdf,
                            contentDescription = "Download Summary PDF"
                        )
                    }
                    IconButton(
                        onClick = { showExportDialog = true },
                        modifier = Modifier.testTag("export_csv_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Export CSV"
                        )
                    }
                    IconButton(
                        onClick = onLogout,
                        modifier = Modifier.testTag("logout_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Logout"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (activeSection == "payments") {
                ExtendedFloatingActionButton(
                    onClick = { showCustomBillDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("create_extra_bill_fab"),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Create Extra Bill", fontWeight = FontWeight.SemiBold) }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            AnimatedVisibility(visible = activeSection != "home") {
                val (subTitle, subSubtitle, backTag) = when (activeSection) {
                    "payments" -> Triple(
                        "Payments",
                        "Paid, In Process, Failed & Unpaid",
                        "payments_back_button"
                    )
                    "live_test" -> Triple(
                        "₹10 Live Test",
                        "Test Gateway & Real Bill",
                        "live_test_back_button"
                    )
                    "push_poster" -> Triple(
                        "Push & Poster",
                        "Alerts, File/APK & Banner",
                        "push_poster_back_button"
                    )
                    "logs" -> Triple(
                        "Master Logs",
                        "Bookings, Renewals & Typing",
                        "logs_back_button"
                    )
                    "customers" -> Triple(
                        "Customers & Leads",
                        "New Leads & Renewal Requests",
                        "customers_back_button"
                    )
                    "requests" -> Triple(
                        "Requests & Tickets",
                        "Support & Service Requests",
                        "requests_back_button"
                    )
                    else -> Triple("Home", null, "section_back_button")
                }
                SubSectionBackHeader(
                    title = subTitle,
                    subtitle = subSubtitle,
                    onBack = { activeSection = "home" },
                    onHome = { activeSection = "home" },
                    testTag = backTag,
                    homeTestTag = "${activeSection}_home_button"
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            if (newAlertMessage != null) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = newAlertMessage!!,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { newAlertMessage = null }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }
            }

            // Primary Section Switcher Tabs (only shown when navigating between data tabs, hidden on compact Home)
            if (activeSection == "customers" || activeSection == "requests" || activeSection == "logs") {
            item(key = "section_tabs") {
                val pendingLeadsCount = customerEntries.count { !it.isPaid }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeSection = "payments" }
                            .testTag("tab_payments"),
                        color = if (activeSection == "payments")
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Payments,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (activeSection == "payments")
                                    MaterialTheme.colorScheme.onPrimary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Payments",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (activeSection == "payments")
                                    MaterialTheme.colorScheme.onPrimary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1.05f)
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeSection = "customers" }
                            .testTag("tab_customers_entries"),
                        color = if (activeSection == "customers")
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.People,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = if (activeSection == "customers")
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (pendingLeadsCount > 0) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondary,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "$pendingLeadsCount",
                                            fontSize = 9.sp,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Customers",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (activeSection == "customers")
                                    MaterialTheme.colorScheme.onPrimary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeSection = "requests" }
                            .testTag("tab_requests_activity"),
                        color = if (activeSection == "requests")
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.SupportAgent,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = if (activeSection == "requests")
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (pendingServiceRequestsCount > 0) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.error,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "$pendingServiceRequestsCount",
                                            fontSize = 9.sp,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Requests",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (activeSection == "requests")
                                    MaterialTheme.colorScheme.onPrimary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(0.95f)
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeSection = "logs" }
                            .testTag("tab_customer_logs"),
                        color = if (activeSection == "logs")
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = if (activeSection == "logs")
                                        MaterialTheme.colorScheme.onPrimary
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (customerLogs.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Surface(
                                        color = Color(0xFF059669),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = if (customerLogs.size > 99) "99+" else "${customerLogs.size}",
                                            fontSize = 9.sp,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "📜 Logs",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (activeSection == "logs")
                                    MaterialTheme.colorScheme.onPrimary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            }

            if (activeSection == "home") {
                item(key = "payment_kyc_approval_center_top") {
                    PaymentKycApprovalCenterHomeCard(
                        transactions = transactions,
                        customerEntries = customerEntries,
                        selectedTab = selectedFilter,
                        paidCount = paidCount,
                        inProcessCount = inProcessCount,
                        failedCount = failedCount,
                        unpaidCount = unpaidCount,
                        refundedCount = refundedCount,
                        busyIds = busyApprovalIds,
                        onSelectTab = { selectedFilter = it },
                        onViewAll = { activeSection = "payments" },
                        onQuickStatusUpdate = { item, status -> handleQuickStatusUpdate(item, status) },
                        onEditUtr = { item -> editUtrTarget = item },
                        onToggleKyc = { item, cust, verify -> handleToggleCustomerKyc(item, cust, verify) },
                        onOpenInvoice = { item -> previewInvoiceItem = item },
                        onWhatsAppReceipt = { item -> InvoicePdfHelper.sendWhatsAppReceipt(context, item) }
                    )
                }
                item(key = "compact_home_dashboard") {
                    val activeNoticesCount = remember(notices) { notices.count { it.active } }
                    val totalKycDocs = remember(customerDocuments, customerEntries) {
                        customerDocuments.size + customerEntries.count { it.kycDocumentUrl.isNotBlank() }
                    }
                    CompactHomeDashboardContent(
                        todayTotal = todayTotal,
                        monthTotal = monthTotal,
                        customersCount = customerEntries.size,
                        logsCount = customerLogs.size,
                        pendingPaymentsCount = inProcessCount + failedCount + unpaidCount,
                        pendingRequestsCount = pendingServiceRequestsCount,
                        docsCount = totalKycDocs,
                        activeNoticesCount = activeNoticesCount,
                        onOpenPayments = { activeSection = "payments" },
                        onOpenLiveTest = { activeSection = "live_test" },
                        onOpenDocVault = { showDocumentVault = true },
                        onOpenMasterLogs = { activeSection = "logs" },
                        onOpenPushAndPoster = { activeSection = "push_poster" },
                        onOpenGateways = { showGatewayManager = true },
                        onOpenExtraBill = { showCustomBillDialog = true },
                        onOpenCustomers = { activeSection = "customers" },
                        onOpenRequests = { activeSection = "requests" },
                        onCheckUpdate = { triggerUpdateCheck(true) },
                        onTestAlert = {
                            AdminAlertNotifier.triggerSoundVibrationAndWake(context)
                            AdminAlertNotifier.notifyFcmAlert(
                                context = context,
                                data = mapOf(
                                    "title" to "🔔 Test Alert • Sound & Vibration",
                                    "body" to "Urgent lock-screen alert test matching live payment & booking push.",
                                    "trackId" to "TEST/99999",
                                    "amount" to "999",
                                    "customerName" to "Test Customer",
                                    "paymentMethod" to "PhonePe UPI"
                                )
                            )
                            Toast.makeText(context, "Test Alert triggered! Check sound, vibration & lock screen.", Toast.LENGTH_LONG).show()
                        },
                        isCheckingUpdate = isCheckingUpdate,
                        hasUpdateAvailable = availableUpdate != null,
                        availableUpdateLabel = availableUpdate?.versionLabel
                    )
                }
            } else if (activeSection == "live_test") {
                item(key = "live_test_screen_card") {
                    GatewayLiveTestCard(
                        config = paymentGatewaysConfig,
                        isSynced = paymentGatewaysSynced,
                        selectedGateway = selectedTestGateway,
                        onSelectGateway = { selectedTestGateway = it },
                        onStartLiveTest = { gw ->
                            val randTrack = (10000..99999).random()
                            val randTxn = "OCTST${System.currentTimeMillis()}${(100..999).random()}"
                            activeGatewayTestRequest = GatewayTestLaunchRequest(
                                gatewayKey = gw,
                                txnid = randTxn,
                                trackId = "TEST/$randTrack",
                                invoiceNo = InvoicePdfHelper.generateCandidateInvoiceNo()
                            )
                        }
                    )
                }
            } else if (activeSection == "push_poster") {
                item(key = "push_notice_creator_entry") {
                    val activeCount = remember(notices) { notices.count { it.active } }
                    BilingualNoticeCreatorButton(
                        activeNoticesCount = activeCount,
                        onClick = { showNoticeCreator = true }
                    )
                }
                item(key = "push_promo_poster_manager_entry") {
                    PromoPosterBannerManagerCard(
                        config = promoBannerConfig,
                        isSynced = promoBannerSynced,
                        isUploading = isUploadingPromoBanner,
                        uploadProgress = promoBannerUploadProgress,
                        isUpdatingVisibility = isUpdatingPromoBannerVisibility,
                        isResetting = isResettingPromoBanner,
                        errorMessage = promoBannerError,
                        onDismissError = { promoBannerError = null },
                        onPickImage = { uri ->
                            promoBannerError = null
                            isUploadingPromoBanner = true
                            promoBannerUploadProgress = 0
                            val previousPath = promoBannerConfig.storagePath
                            val keepEnabled = promoBannerConfig.enabled
                            scope.launch {
                                val result = repository.uploadPromoBanner(
                                    context = context,
                                    sourceUri = uri,
                                    currentEnabled = keepEnabled,
                                    previousStoragePath = previousPath,
                                    onProgress = { pct -> promoBannerUploadProgress = pct }
                                )
                                isUploadingPromoBanner = false
                                result.fold(
                                    onSuccess = { updated ->
                                        promoBannerConfig = updated
                                        Toast.makeText(
                                            context,
                                            "Promo poster uploaded & synced live to Web & App!",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        val msg = err.localizedMessage ?: "Failed to upload promo poster."
                                        promoBannerError = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                )
                            }
                        },
                        onToggleVisibility = { newEnabled ->
                            promoBannerError = null
                            val prev = promoBannerConfig
                            promoBannerConfig = prev.copy(enabled = newEnabled)
                            isUpdatingPromoBannerVisibility = true
                            scope.launch {
                                val result = repository.updatePromoBannerVisibility(newEnabled)
                                isUpdatingPromoBannerVisibility = false
                                result.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            if (newEnabled) {
                                                "Promo banner turned ON across Web & App"
                                            } else {
                                                "Promo banner hidden across Web & App"
                                            },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        promoBannerConfig = prev
                                        val msg = err.localizedMessage ?: "Failed to update visibility."
                                        promoBannerError = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                )
                            }
                        },
                        onResetToDefault = {
                            promoBannerError = null
                            isResettingPromoBanner = true
                            val previousPath = promoBannerConfig.storagePath
                            scope.launch {
                                val result = repository.resetPromoBannerToDefault(previousPath)
                                isResettingPromoBanner = false
                                result.fold(
                                    onSuccess = {
                                        promoBannerConfig = promoBannerConfig.copy(
                                            enabled = true,
                                            imageUrl = "",
                                            storagePath = "",
                                            isDefault = true,
                                            fileName = ""
                                        )
                                        Toast.makeText(
                                            context,
                                            "Promo banner reset to default poster!",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        val msg = err.localizedMessage ?: "Failed to reset promo poster."
                                        promoBannerError = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                )
                            }
                        }
                    )
                }
                item(key = "push_test_alert_button_entry") {
                    Surface(
                        onClick = {
                            AdminAlertNotifier.triggerSoundVibrationAndWake(context)
                            AdminAlertNotifier.notifyFcmAlert(
                                context = context,
                                data = mapOf(
                                    "title" to "🔔 Test Alert • Sound & Vibration",
                                    "body" to "This is a test urgent lock-screen alert matching renewal & booking push notifications.",
                                    "trackId" to "TEST/99999",
                                    "amount" to "999",
                                    "customerName" to "Test Customer",
                                    "paymentMethod" to "PhonePe UPI"
                                )
                            )
                            Toast.makeText(context, "Test Alert triggered! Check sound, vibration & lock screen.", Toast.LENGTH_LONG).show()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .testTag("test_alert_sound_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiary,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "🔔 Test Alert Sound & Vibration",
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Test ringtone, vibration & lock-screen pop-up",
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Test Alert",
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            } else if (activeSection == "logs") {
                item(key = "logs_search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "Search User ID, Mobile, Location, Typed text...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("logs_search_input"),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true
                    )
                }

                customerLogsItems(
                    logs = customerLogs,
                    searchQuery = searchQuery,
                    logFilter = logFilter,
                    onFilterChange = { logFilter = it }
                )
            } else if (activeSection == "customers") {
                item(key = "cust_search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "Search name, mobile, email, area, KYC...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customers_search_input"),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true
                    )
                }

                allCustomersAndEntriesItems(
                    entries = customerEntries,
                    searchQuery = searchQuery,
                    entryFilter = entryFilter,
                    onFilterChange = { entryFilter = it },
                    onAssignTechnician = { entry ->
                        assignTechError = null
                        assignTechTarget = TechnicianDispatchTarget(
                            collection = entry.collection,
                            docId = entry.id,
                            customerName = entry.name,
                            userId = entry.userId.ifBlank { entry.id },
                            mobileNumber = entry.mobile,
                            planOrIssue = entry.planType.ifBlank { "₹300 New Connection" },
                            currentTechName = entry.technicianName,
                            currentTechPhone = entry.technicianPhone
                        )
                    },
                    onOpenOtpVerify = { entry ->
                        otpVerifyError = null
                        otpVerifyTarget = TechnicianDispatchTarget(
                            collection = entry.collection,
                            docId = entry.id,
                            customerName = entry.name,
                            userId = entry.userId.ifBlank { entry.id },
                            mobileNumber = entry.mobile,
                            planOrIssue = entry.planType.ifBlank { "₹300 New Connection" }
                        )
                    }
                )
            } else if (activeSection == "requests") {
                item(key = "req_search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "Search customer, ID, address, Wi-Fi...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("requests_search_input"),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true
                    )
                }

                customerRequestsAndActivityItems(
                    requests = serviceRequests,
                    tickets = tickets,
                    activities = customerActivities,
                    searchQuery = searchQuery,
                    requestFilter = requestFilter,
                    completingIds = completingRequestIds,
                    onFilterChange = { requestFilter = it },
                    onMarkCompleted = { req ->
                        scope.launch {
                            completingRequestIds = completingRequestIds + req.id
                            val res = repository.markServiceRequestCompleted(req.id)
                            completingRequestIds = completingRequestIds - req.id
                            if (res.isSuccess) {
                                Toast.makeText(
                                    context,
                                    "Request marked Completed! Customer notified live.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                Toast.makeText(
                                    context,
                                    "Update failed: ${res.exceptionOrNull()?.message}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onAssignTicketTechnician = { ticket ->
                        assignTechError = null
                        assignTechTarget = TechnicianDispatchTarget(
                            collection = ticket.collection,
                            docId = ticket.id,
                            customerName = ticket.customerName,
                            userId = ticket.userId,
                            mobileNumber = ticket.mobileNumber,
                            planOrIssue = ticket.planType,
                            currentTechName = ticket.technicianName,
                            currentTechPhone = ticket.technicianPhone
                        )
                    },
                    onOpenTicketOtpVerify = { ticket ->
                        otpVerifyError = null
                        otpVerifyTarget = TechnicianDispatchTarget(
                            collection = ticket.collection,
                            docId = ticket.id,
                            customerName = ticket.customerName,
                            userId = ticket.userId,
                            mobileNumber = ticket.mobileNumber,
                            planOrIssue = ticket.planType
                        )
                    }
                )
            } else {
            // Compact Payments Action Row (Create Extra Bill + Add UTR)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showCustomBillDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.35f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("create_extra_bill_button")
                    ) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create Extra Bill", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("add_payment_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add UTR", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            "Search Name, Mobile, Invoice, UTR, User ID...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input"),
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true
                )
            }

            // Prominent 5-Tab Live Highlighted Status Strip
            item(key = "five_tab_approval_strip") {
                PaymentApprovalStatusStrip(
                    selectedTab = selectedFilter,
                    paidCount = paidCount,
                    inProcessCount = inProcessCount,
                    failedCount = failedCount,
                    unpaidCount = unpaidCount,
                    refundedCount = refundedCount,
                    onSelectTab = { selectedFilter = it }
                )
            }

            // Payment Mode Selection Chips
            item {
                val modes = listOf("All Modes", "🧪 TEST ₹10", "PayU", "Easebuzz", "Paytm", "Zaakpay", "UPI", "Cash", "PhonePe")
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(modes) { mode ->
                        val isSelected = selectedMode == mode
                        AssistChip(
                            onClick = { selectedMode = mode },
                            label = {
                                Text(
                                    text = mode,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = if (isSelected)
                                    MaterialTheme.colorScheme.primaryContainer
                                else
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                labelColor = if (isSelected)
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = null
                        )
                    }
                }
            }

            // Section Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Live Feed (${filteredTransactions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.tertiary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "(default) DB Live",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (filteredTransactions.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    ) {
                        Column(
                            modifier = Modifier.padding(36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.ReceiptLong,
                                contentDescription = null,
                                modifier = Modifier.size(44.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No matching payments found",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredTransactions, key = { "${it.collection}_${it.id}" }) { item ->
                    val matchedCustomer = remember(item, customerEntries) {
                        findMatchingCustomerForTransaction(item, customerEntries)
                    }
                    PaymentKycApprovalItemCard(
                        item = item,
                        matchedCustomer = matchedCustomer,
                        isBusy = item.id in busyApprovalIds,
                        onOpenInvoice = { previewInvoiceItem = item },
                        onQuickStatusUpdate = { status -> handleQuickStatusUpdate(item, status) },
                        onEditUtr = { editUtrTarget = item },
                        onToggleKyc = { verify -> handleToggleCustomerKyc(item, matchedCustomer, verify) },
                        onWhatsAppReceipt = { InvoicePdfHelper.sendWhatsAppReceipt(context, item) }
                    )
                }
            }
            }
        }
        }
    }

    if (showCustomBillDialog) {
        CreateCustomBillDialog(
            customerEntries = customerEntries,
            existingTransactions = transactions,
            onDismiss = { showCustomBillDialog = false },
            onCreateBill = { newBill ->
                scope.launch {
                    val res = repository.addTransaction(newBill)
                    res.fold(
                        onSuccess = { savedBill ->
                            showCustomBillDialog = false
                            previewInvoiceItem = savedBill
                            Toast.makeText(
                                context,
                                "Custom bill saved & synced! Opening PDF receipt...",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                "Failed to create bill: ${err.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
    }

    if (previewInvoiceItem != null) {
        InvoicePreviewDialog(
            item = previewInvoiceItem!!,
            onDismiss = { previewInvoiceItem = null },
            onHome = {
                previewInvoiceItem = null
                activeSection = "home"
            }
        )
    }

    if (editUtrTarget != null) {
        val target = editUtrTarget!!
        EditUtrConfirmDialog(
            item = target,
            isSaving = isSavingUtr,
            onDismiss = { if (!isSavingUtr) editUtrTarget = null },
            onSaveUtr = { newUtr ->
                isSavingUtr = true
                scope.launch {
                    val res = repository.updateTransactionUtrOnly(target, newUtr)
                    isSavingUtr = false
                    res.fold(
                        onSuccess = {
                            editUtrTarget = null
                            Toast.makeText(
                                context,
                                "Bank UTR updated & synced: $newUtr",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                "Failed to save UTR: ${err.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
    }

    if (markAsPaidTarget != null) {
        MarkAsPaidDialog(
            item = markAsPaidTarget!!,
            onDismiss = { markAsPaidTarget = null },
            onConfirm = { method, utr ->
                val target = markAsPaidTarget!!
                markAsPaidTarget = null
                scope.launch {
                    val res = repository.updateTransactionPaymentStatus(target, "Paid", method, utr)
                    if (res.isSuccess) {
                        Toast.makeText(context, "Marked as Paid! Invoice unlocked & generated.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Failed: ${res.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (markAsUnpaidTarget != null) {
        MarkAsUnpaidDialog(
            item = markAsUnpaidTarget!!,
            onDismiss = { markAsUnpaidTarget = null },
            onConfirm = {
                val target = markAsUnpaidTarget!!
                markAsUnpaidTarget = null
                scope.launch {
                    val res = repository.updateTransactionPaymentStatus(target, "Unpaid")
                    if (res.isSuccess) {
                        Toast.makeText(context, "Marked as Unpaid successfully.", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Failed: ${res.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showAddDialog) {
        AddPaymentDialog(
            onDismiss = { showAddDialog = false },
            onSave = { newItem ->
                scope.launch {
                    val res = repository.addTransaction(newItem)
                    res.fold(
                        onSuccess = { savedItem ->
                            showAddDialog = false
                            previewInvoiceItem = savedItem
                            Toast.makeText(
                                context,
                                "Payment/UTR recorded & synced!",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                "Failed to save: ${err.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
    }

    if (showExportDialog) {
        ExportCsvDialog(
            transactions = transactions,
            onDismiss = { showExportDialog = false }
        )
    }

    if (assignTechTarget != null) {
        val target = assignTechTarget!!
        AssignTechnicianDialog(
            target = target,
            recentTechnicians = recentTechnicians,
            isSaving = isAssigningTech,
            errorText = assignTechError,
            onDismiss = { assignTechTarget = null },
            onConfirm = { techName, techPhone ->
                isAssigningTech = true
                assignTechError = null
                scope.launch {
                    val res = repository.assignTechnician(
                        collection = target.collection,
                        docId = target.docId,
                        customerName = target.customerName,
                        userId = target.userId,
                        mobileNumber = target.mobileNumber,
                        technicianName = techName,
                        technicianPhone = techPhone
                    )
                    isAssigningTech = false
                    res.fold(
                        onSuccess = {
                            assignTechTarget = null
                            Toast.makeText(
                                context,
                                "👷 Technician $techName assigned & synced live!",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        onFailure = { err ->
                            assignTechError = err.message ?: "Failed to assign technician."
                        }
                    )
                }
            }
        )
    }

    if (otpVerifyTarget != null) {
        val target = otpVerifyTarget!!
        OtpVerificationDialog(
            target = target,
            isVerifying = isVerifyingOtp,
            errorText = otpVerifyError,
            onDismiss = { otpVerifyTarget = null },
            onVerifyOtp = { enteredOtp ->
                isVerifyingOtp = true
                otpVerifyError = null
                scope.launch {
                    val res = repository.verifyOtpAndComplete(
                        collection = target.collection,
                        docId = target.docId,
                        enteredOtp = enteredOtp
                    )
                    isVerifyingOtp = false
                    res.fold(
                        onSuccess = { newStatus ->
                            otpVerifyTarget = null
                            val msg = if (target.collection == "bookings") {
                                "✅ OTP Verified! Booking marked $newStatus & customer notified."
                            } else {
                                "✅ OTP Verified! Support Ticket marked $newStatus & customer notified."
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        },
                        onFailure = { err ->
                            otpVerifyError = err.message ?: "Invalid 4-digit OTP."
                        }
                    )
                }
            }
        )
    }

    if (showUpdateDialog && availableUpdate != null) {
        val info = availableUpdate!!
        InAppUpdateDialog(
            updateInfo = info,
            isDownloading = isDownloadingUpdate,
            downloadProgress = downloadProgress,
            downloadStatusText = downloadStatusText,
            downloadedApkFile = downloadedApkFile,
            needsInstallPermissionHint = needsInstallPermissionHint,
            errorText = updateErrorText,
            onDownloadClick = {
                isDownloadingUpdate = true
                updateErrorText = null
                downloadedApkFile = null
                needsInstallPermissionHint = false
                downloadProgress = 0
                downloadStatusText = "Starting..."
                scope.launch {
                    val result = InAppUpdater.downloadUpdateApk(
                        context = context,
                        updateInfo = info,
                        onProgress = { pct, bytesRead, totalBytes ->
                            downloadProgress = pct
                            val mbRead = String.format(Locale.US, "%.1f", bytesRead / (1024.0 * 1024.0))
                            downloadStatusText = if (totalBytes > 0) {
                                val mbTotal = String.format(Locale.US, "%.1f", totalBytes / (1024.0 * 1024.0))
                                "$mbRead MB / $mbTotal MB"
                            } else {
                                "$mbRead MB"
                            }
                        }
                    )
                    isDownloadingUpdate = false
                    result.fold(
                        onSuccess = { apkFile ->
                            downloadProgress = 100
                            downloadedApkFile = apkFile
                            updateErrorText = null
                            if (apkFile.length() > 5_000_000L) {
                                val autoInstall = InAppUpdater.installDownloadedApk(context, apkFile)
                                autoInstall.fold(
                                    onSuccess = { launched ->
                                        needsInstallPermissionHint = !launched
                                        if (!launched) {
                                            Toast.makeText(
                                                context,
                                                "Allow 'Install unknown apps', then return and tap Install Now.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    },
                                    onFailure = { err ->
                                        updateErrorText = "Tap Install Now: ${err.message ?: "Installer could not start"}"
                                    }
                                )
                            }
                        },
                        onFailure = { err ->
                            updateErrorText = "Download failed: ${err.message ?: "Check network connection"}"
                        }
                    )
                }
            },
            onInstallClick = {
                val apkFile = downloadedApkFile ?: return@InAppUpdateDialog
                val installResult = InAppUpdater.installDownloadedApk(context, apkFile)
                installResult.fold(
                    onSuccess = { launched ->
                        needsInstallPermissionHint = !launched
                        if (!launched) {
                            Toast.makeText(
                                context,
                                "Allow 'Install unknown apps' for OneClickAdmin_Sync, then tap Install Update Now.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    onFailure = { err ->
                        updateErrorText = "Installer error: ${err.message ?: "Unable to launch package installer"}"
                    }
                )
            },
            onDismiss = {
                if (!isDownloadingUpdate) {
                    showUpdateDialog = false
                }
            }
        )
    }
}

@Composable
fun SummaryCard(
    title: String,
    value: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor.copy(alpha = 0.85f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = contentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TransactionCard(
    item: TransactionItem,
    onOpenInvoice: () -> Unit,
    onMarkAsPaid: () -> Unit,
    onMarkAsUnpaid: () -> Unit,
    onAssignTechnician: () -> Unit = {},
    onOpenOtpVerify: () -> Unit = {}
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val dateStr = try {
        dateFormat.format(item.timestamp.toDate())
    } catch (_: Exception) {
        "Just now"
    }

    val isPaid = item.isPaid
    val isFailed = item.status.equals("Failed", ignoreCase = true)
    val isCompletedWorkflow = item.isBookingOrTicket && item.isInstalledOrResolved
    val statusColor = when {
        isCompletedWorkflow || (!item.isBookingOrTicket && isPaid) -> Color(0xFF34D399)
        item.isBooking && isPaid -> Color(0xFF38BDF8)
        isFailed -> Color(0xFFF87171)
        else -> Color(0xFFFBBF24)
    }
    val statusBg = when {
        isCompletedWorkflow || (!item.isBookingOrTicket && isPaid) -> Color(0xFF064E3B)
        item.isBooking && isPaid -> Color(0xFF0C4A6E)
        isFailed -> Color(0xFF450A0A)
        else -> Color(0xFF451A03)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when {
                            item.isIptvActivation -> Icons.Default.LiveTv
                            item.isBooking -> Icons.Default.PersonAdd
                            else -> Icons.Default.Wifi
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.customerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = item.status.uppercase(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mob: ${item.mobileNumber.ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "ID: ${item.userId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.planType,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val srcBg = if (item.isMobileAppSource) Color(0xFF431407) else Color(0xFF1E3A8A)
                        val srcFg = if (item.isMobileAppSource) Color(0xFFFB923C) else Color(0xFF93C5FD)
                        Surface(
                            color = srcBg,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.testTag("txn_source_badge_${item.id}")
                        ) {
                            Text(
                                text = item.sourceBadgeLabel,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = srcFg,
                                maxLines = 1
                            )
                        }
                        if (item.isTestPayment) {
                            Surface(
                                color = Color(0xFF0C4A6E),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("txn_test_badge_${item.id}")
                            ) {
                                Text(
                                    text = "🧪 TEST ₹10",
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF38BDF8),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    if (item.trackId.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Track: ${item.trackId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹${item.amount.toInt()}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.paymentMethod,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.utrId.isNotBlank()) {
                        Text(
                            text = item.utrId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${item.displayInvoiceNo} • ${if (item.isCustomBill) "CUSTOM BILL" else item.collection.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tabCat = classifyTransactionTab(item)
                    if (tabCat == "Paid") {
                        Button(
                            onClick = { InvoicePdfHelper.sendWhatsAppReceipt(context, item) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF16A34A),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("txn_whatsapp_receipt_${item.id}")
                        ) {
                            Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("📲 WhatsApp Receipt", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenInvoice,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pdf_bill_button_${item.id}")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF Bill", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }

                    if (tabCat == "Paid") {
                        OutlinedButton(
                            onClick = onMarkAsUnpaid,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("mark_unpaid_${item.id}")
                        ) {
                            Text("↩️ Mark Unpaid", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    } else if (!item.isTicket) {
                        Button(
                            onClick = onMarkAsPaid,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("mark_paid_${item.id}")
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("✅ Mark Paid", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }

            if (item.isBookingOrTicket) {
                TechnicianStatusStrip(
                    technicianName = item.technicianName,
                    technicianPhone = item.technicianPhone,
                    technicianStatus = item.technicianStatus,
                    otpVerified = item.otpVerified,
                    isCompleted = item.isInstalledOrResolved,
                    isBooking = item.collection == "bookings"
                )
                BookingTicketActionButtons(
                    isBooking = item.collection == "bookings",
                    isCompleted = item.isInstalledOrResolved,
                    isTechnicianAssigned = item.isTechnicianAssigned,
                    docId = item.id,
                    onAssignTechnician = onAssignTechnician,
                    onOpenOtpVerify = onOpenOtpVerify
                )
            }
        }
    }
}

@Composable
fun AddPaymentDialog(onDismiss: () -> Unit, onSave: (TransactionItem) -> Unit) {
    var customerName by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var planType by remember { mutableStateOf("50 Mbps - 30 Days") }
    var amount by remember { mutableStateOf("499") }
    var paymentMethod by remember { mutableStateOf("PhonePe") }
    var utrId by remember { mutableStateOf("") }
    var collection by remember { mutableStateOf("payments") }
    var status by remember { mutableStateOf("Paid") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "add_payment_back_button"
                )
                Text("Record Payment / UTR", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Collection",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = collection == "payments",
                        onClick = { collection = "payments" },
                        label = { Text("Payment", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = collection == "bookings",
                        onClick = {
                            collection = "bookings"
                            planType = "₹300 New Connection"
                            amount = "300"
                        },
                        label = { Text("Booking", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = collection == "renewals",
                        onClick = { collection = "renewals" },
                        label = { Text("Renewal", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it; validationError = null },
                    label = { Text("Customer Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = mobileNumber,
                    onValueChange = { mobileNumber = it; validationError = null },
                    label = { Text("Mobile Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text("User ID") },
                    placeholder = { Text("Enter User ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = planType,
                    onValueChange = { planType = it },
                    label = { Text("Plan / Service Name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Text(
                    text = "Payment Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("PhonePe", "UPI", "Cash").forEach { mode ->
                        FilterChip(
                            selected = paymentMethod == mode,
                            onClick = { paymentMethod = mode },
                            label = { Text(mode, fontSize = 12.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedTextField(
                    value = utrId,
                    onValueChange = { utrId = it },
                    label = { Text("UTR / Reference ID") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Text(
                    text = "Payment Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Paid", "Pending").forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (customerName.isBlank() || mobileNumber.isBlank()) {
                        validationError = "Customer Name and Mobile Number are required"
                        return@Button
                    }
                    val item = TransactionItem(
                        collection = collection,
                        customerName = customerName.trim(),
                        mobileNumber = mobileNumber.trim(),
                        userId = userId.trim().ifEmpty { "OC-${(10000..99999).random()}" },
                        planType = planType.trim(),
                        amount = amount.toDoubleOrNull() ?: 499.0,
                        paymentMethod = paymentMethod,
                        utrId = utrId.trim().ifEmpty { "UTR-${System.currentTimeMillis()}" },
                        timestamp = Timestamp.now(),
                        status = status,
                        operatorId = "oneclicknet"
                    )
                    onSave(item)
                }
            ) {
                Text("Record & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ExportCsvDialog(transactions: List<TransactionItem>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var scopeFilter by remember { mutableStateOf("All") }

    val filteredForExport = remember(transactions, scopeFilter) {
        val calNow = Calendar.getInstance()
        val todayDay = calNow.get(Calendar.DAY_OF_YEAR)
        val todayYear = calNow.get(Calendar.YEAR)
        val curMonth = calNow.get(Calendar.MONTH)

        transactions.filter { t ->
            val tCal = Calendar.getInstance().apply { time = t.timestamp.toDate() }
            when (scopeFilter) {
                "Today" -> tCal.get(Calendar.DAY_OF_YEAR) == todayDay && tCal.get(Calendar.YEAR) == todayYear
                "Month" -> tCal.get(Calendar.MONTH) == curMonth && tCal.get(Calendar.YEAR) == todayYear
                "Pending" -> !t.isPaid
                else -> true
            }
        }
    }

    val csvContent = remember(filteredForExport) {
        buildString {
            appendLine("ID,Collection,Customer Name,Mobile,User ID,Plan Type,Amount,Payment Method,UTR ID,Status,Date")
            val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            filteredForExport.forEach { t ->
                val dateStr = try { dateFormat.format(t.timestamp.toDate()) } catch (_: Exception) { "" }
                appendLine("${t.id},${t.collection},\"${t.customerName}\",${t.mobileNumber},${t.userId},\"${t.planType}\",${t.amount},${t.paymentMethod},${t.utrId},${t.status},$dateStr")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "export_csv_back_button"
                )
                Text("Export CSV Report", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("All", "Today", "Month", "Pending").forEach { scopeOption ->
                        FilterChip(
                            selected = scopeFilter == scopeOption,
                            onClick = { scopeFilter = scopeOption },
                            label = { Text(scopeOption, fontSize = 11.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    text = "Records ready: ${filteredForExport.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = csvContent,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    textStyle = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    try {
                        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                        val csvFile = File(exportDir, "OneClickAdmin_Sync_${scopeFilter}_Report.csv")
                        csvFile.writeText(csvContent)
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            csvFile
                        )
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, "OneClickAdmin_Sync Report ($scopeFilter)")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Save or Share CSV"))
                    } catch (e: Exception) {
                        Toast.makeText(context, "Export error: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share / Save CSV")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun MarkAsPaidDialog(
    item: TransactionItem,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(item.paymentMethod.ifBlank { "UPI" }) }
    var utrInput by remember { mutableStateOf(item.utrId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "mark_paid_back_button"
                )
                Text("✅ Mark Transaction as Paid", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Customer: ${item.customerName} (${item.userId.ifBlank { "New" }})\nPlan: ${item.planType}\nAmount: ₹${item.amount.toInt()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("Select Payment Mode:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                val modes = listOf("UPI", "Cash", "PhonePe", "PayU", "Bank Transfer", "GooglePay")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(modes) { mode ->
                        FilterChip(
                            selected = selectedMethod == mode,
                            onClick = { selectedMethod = mode },
                            label = { Text(mode) }
                        )
                    }
                }

                OutlinedTextField(
                    value = utrInput,
                    onValueChange = { utrInput = it },
                    label = { Text("UTR / Ref No. (Optional)") },
                    placeholder = { Text("e.g. UTR123456789") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMethod, utrInput) },
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Confirm & Unlock Invoice")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun MarkAsUnpaidDialog(
    item: TransactionItem,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            BackHandler { onDismiss() }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TopLeftBackButton(
                    onClick = onDismiss,
                    testTag = "mark_unpaid_back_button"
                )
                Text("↩️ Mark Transaction as Unpaid", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Text(
                text = "Are you sure you want to revert ${item.customerName}'s transaction (${item.displayInvoiceNo}) to Unpaid status?",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Yes, Mark Unpaid")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
