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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.oneclick.adminsync.R
import com.oneclick.adminsync.ai.AiCopilotTarget
import com.oneclick.adminsync.data.model.AreaOutageItem
import com.oneclick.adminsync.data.model.BilingualNotice
import com.oneclick.adminsync.data.model.BroadbandPlanCatalog
import com.oneclick.adminsync.data.model.BroadbandPlanOption
import com.oneclick.adminsync.data.model.CustomerActivityItem
import com.oneclick.adminsync.data.model.CustomerDocumentItem
import com.oneclick.adminsync.data.model.CustomerLogItem
import com.oneclick.adminsync.data.model.GenieAcsDevice
import com.oneclick.adminsync.data.model.GenieAcsDevicesSnapshot
import com.oneclick.adminsync.data.model.OltLoopAlert
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.OltOnuResponse
import com.oneclick.adminsync.data.model.OltOutageAlertsSnapshot
import com.oneclick.adminsync.data.model.OltStatusSnapshot
import com.oneclick.adminsync.data.model.PaymentGatewayKey
import com.oneclick.adminsync.data.model.SplitterBox
import com.oneclick.adminsync.data.model.PaymentGatewaysConfig
import com.oneclick.adminsync.data.model.PaymentModeKey
import com.oneclick.adminsync.data.model.PromoBannerConfig
import com.oneclick.adminsync.data.model.ReferralRewardItem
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
import com.oneclick.adminsync.notifications.AlertStateStore
import com.oneclick.adminsync.notifications.BatteryOptimizationHelper
import com.oneclick.adminsync.pdf.InvoicePdfHelper
import com.oneclick.adminsync.ui.components.SubSectionBackHeader
import com.oneclick.adminsync.ui.components.TopLeftBackButton
import com.oneclick.adminsync.BuildConfig
import com.oneclick.adminsync.update.AppUpdateInfo
import com.oneclick.adminsync.update.InAppUpdater
import com.oneclick.adminsync.update.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

fun classifyTransactionTab(item: TransactionItem): String {
    val s = item.paymentStatus.ifBlank { item.status }.trim().lowercase(Locale.ROOT)
    return when {
        s.contains("refund") || s.contains("revers") -> "Refunded"
        s.contains("not processed") ||
            s.contains("not_processed") ||
            s == "notprocessed" ||
            s == "abandoned" ||
            s == "exited" ||
            s == "cancelled" ||
            s == "canceled" ||
            s == "user_cancelled" -> "Not Processed"
        item.isPaid || s == "paid" || s == "success" || s == "completed" || s == "verified" || s == "installed & active" || s == "active" -> "Paid"
        s == "failed" || s.contains("fail") -> "Failed"
        s == "unpaid" -> "Unpaid"
        s.contains("process") || s.contains("initiated") || s.contains("pending") || s.contains("gateway") -> "In Process"
        else -> "In Process"
    }
}

private data class DashboardTransactionStats(
    val todayTotal: Double,
    val monthTotal: Double,
    val pendingCount: Int,
    val successfulCount: Int,
    val tickets: List<TransactionItem>,
    val paidCount: Int,
    val inProcessCount: Int,
    val notProcessedCount: Int,
    val failedCount: Int,
    val unpaidCount: Int,
    val refundedCount: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    initialTab: String? = null,
    onTabHandled: () -> Unit = {},
    onLogout: () -> Unit,
    autoStartUpdate: Boolean = false,
    intentUpdateInfo: AppUpdateInfo? = null,
    onAutoStartUpdateHandled: () -> Unit = {},
    externalAvailableUpdate: AppUpdateInfo? = null,
    onRequestShowUpdateDialog: ((AppUpdateInfo?) -> Unit)? = null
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
    var showOperatorSettings by remember { mutableStateOf(false) }
    var selectedCustomerProfile by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }
    var showDeleteAllCustomersDialog by remember { mutableStateOf(false) }
    var notices by remember { mutableStateOf<List<BilingualNotice>>(emptyList()) }
    var showNoticeCreator by remember { mutableStateOf(false) }
    var customerDocuments by remember { mutableStateOf<List<CustomerDocumentItem>>(emptyList()) }
    var showDocumentVault by remember { mutableStateOf(false) }
    var showSmartPdfLoader by remember { mutableStateOf(false) }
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
    var referralFilter by remember { mutableStateOf("All") }
    var logFilter by remember { mutableStateOf("All Logs") }

    var referralRewards by remember { mutableStateOf<List<ReferralRewardItem>>(emptyList()) }
    var approveReferralTarget by remember { mutableStateOf<ReferralRewardItem?>(null) }
    var rejectReferralTarget by remember { mutableStateOf<ReferralRewardItem?>(null) }
    var busyReferralIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var showAddDialog by remember { mutableStateOf(false) }
    var showCustomBillDialog by remember { mutableStateOf(false) }
    var editingBillTarget by remember { mutableStateOf<TransactionItem?>(null) }
    var regenerateBillTarget by remember { mutableStateOf<TransactionItem?>(null) }
    var extraBills by remember { mutableStateOf<List<TransactionItem>>(emptyList()) }
    var isSavingExtraBill by remember { mutableStateOf(false) }
    var deleteLeadTarget by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }
    var isDeletingLead by remember { mutableStateOf(false) }
    var deleteFeedTarget by remember { mutableStateOf<DeleteFeedItemTarget?>(null) }
    var isDeletingFeedItem by remember { mutableStateOf(false) }
    var ontProvisioningTarget by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }
    var showCreateCustomerDialog by remember { mutableStateOf(false) }
    var isCreatingCustomer by remember { mutableStateOf(false) }
    var isImportingCustomersFromOlt by remember { mutableStateOf(false) }
    var importOltCustomersFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showAddEditCustomerDialog by remember { mutableStateOf(false) }
    var editingCustomerTarget by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }
    var isSavingCustomerProfile by remember { mutableStateOf(false) }
    var addEditCustomerError by remember { mutableStateOf<String?>(null) }
    var kycCaptureTargetEntry by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }
    var availablePlans by remember { mutableStateOf<List<BroadbandPlanOption>>(BroadbandPlanCatalog.DEFAULT_PLANS) }
    var oltOnuResponse by remember { mutableStateOf<OltOnuResponse?>(null) }
    var oltStatusSnapshot by remember { mutableStateOf<OltStatusSnapshot?>(null) }
    var outageAlertsSnapshot by remember { mutableStateOf<OltOutageAlertsSnapshot?>(null) }
    var splitterBoxes by remember { mutableStateOf<List<SplitterBox>>(emptyList()) }
    var billingLedgerItems by remember { mutableStateOf<List<com.oneclick.adminsync.data.model.BillingLedgerItem>>(emptyList()) }
    var hisabSelectedDateKey by remember {
        mutableStateOf(com.oneclick.adminsync.data.model.DailyCollectionCalculator.todayIstDateKey())
    }
    var areaOutages by remember { mutableStateOf<List<AreaOutageItem>>(emptyList()) }
    var isLoadingSplitterBoxes by remember { mutableStateOf(false) }
    var splitterSearchQuery by remember { mutableStateOf("") }
    var splitterSelectedFilter by remember { mutableStateOf("All") }
    var expandedSplitterBoxIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSplitterFormDialog by remember { mutableStateOf(false) }
    var editingSplitterBox by remember { mutableStateOf<SplitterBox?>(null) }
    var isSavingSplitterBox by remember { mutableStateOf(false) }
    var splitterBoxFormError by remember { mutableStateOf<String?>(null) }
    var deleteSplitterTarget by remember { mutableStateOf<Pair<SplitterBox, List<UnifiedCustomerEntry>>?>(null) }
    var isDeletingSplitterBox by remember { mutableStateOf(false) }
    var assignCustomerToBoxTarget by remember { mutableStateOf<SplitterBox?>(null) }
    var assignSplitterForCustomer by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }
    var isAssigningSplitterPort by remember { mutableStateOf(false) }
    var assignSplitterPortError by remember { mutableStateOf<String?>(null) }
    var isLoadingOltOnus by remember { mutableStateOf(false) }
    var isRefreshingOltCommand by remember { mutableStateOf(false) }
    var isAutoLinkingOlt by remember { mutableStateOf(false) }
    var busyOltCommandKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var oltOnuError by remember { mutableStateOf<String?>(null) }
    var oltSearchQuery by remember { mutableStateOf("") }
    var oltSelectedFilter by remember { mutableStateOf("All") }
    var oltSelectedPort by remember { mutableStateOf("All") }
    var linkMacTargetOnu by remember { mutableStateOf<OltOnuItem?>(null) }
    var isSavingOnuMac by remember { mutableStateOf(false) }
    var linkMacError by remember { mutableStateOf<String?>(null) }
    var editDescTargetOnu by remember { mutableStateOf<OltOnuItem?>(null) }
    var isSavingOnuDesc by remember { mutableStateOf(false) }
    var editDescError by remember { mutableStateOf<String?>(null) }
    var unbindTargetOnu by remember { mutableStateOf<OltOnuItem?>(null) }
    var isUnbindingOnu by remember { mutableStateOf(false) }
    var togglePonTarget by remember { mutableStateOf<PonToggleTarget?>(null) }
    var isTogglingPon by remember { mutableStateOf(false) }
    var genieAcsSnapshot by remember { mutableStateOf<GenieAcsDevicesSnapshot?>(null) }
    var isLoadingGenieAcs by remember { mutableStateOf(false) }
    var showDpBoxFiberMap by remember { mutableStateOf(false) }
    var genieAcsError by remember { mutableStateOf<String?>(null) }
    var genieAcsSearchQuery by remember { mutableStateOf("") }
    var genieAcsSelectedFilter by remember { mutableStateOf("All") }
    var busyGenieDeviceKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showGenieWebPanel by remember { mutableStateOf(false) }
    var showConfigurePppoeGenie by remember { mutableStateOf(false) }
    var configPppoeInitialDevice by remember { mutableStateOf<GenieAcsDevice?>(null) }
    var configPppoeInitialCustomer by remember { mutableStateOf<UnifiedCustomerEntry?>(null) }
    var isSavingGeniePppoe by remember { mutableStateOf(false) }
    var configPppoeGenieError by remember { mutableStateOf<String?>(null) }
    var changeWifiTargetDevice by remember { mutableStateOf<GenieAcsDevice?>(null) }
    var isSavingGenieWifi by remember { mutableStateOf(false) }
    var changeWifiGenieError by remember { mutableStateOf<String?>(null) }
    var rebootRouterTargetDevice by remember { mutableStateOf<GenieAcsDevice?>(null) }
    var isRebootingGenieRouter by remember { mutableStateOf(false) }
    var gamingModeOverrides by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var aiCopilotTarget by remember { mutableStateOf<AiCopilotTarget?>(null) }
    var aiCopilotInitialGaming by remember { mutableStateOf(false) }
    var previewInvoiceItem by remember { mutableStateOf<TransactionItem?>(null) }
    var activePaymentSuccessAlert by remember { mutableStateOf<TransactionItem?>(null) }
    var selectedTestGateway by remember { mutableStateOf(PaymentGatewayKey.PAYU) }
    var activeGatewayTestRequest by remember { mutableStateOf<GatewayTestLaunchRequest?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var isExportingSummaryPdf by remember { mutableStateOf(false) }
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
    var downloadSpeedText by remember { mutableStateOf("") }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }
    var needsInstallPermissionHint by remember { mutableStateOf(false) }
    var updateErrorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(externalAvailableUpdate) {
        if (externalAvailableUpdate != null) {
            availableUpdate = externalAvailableUpdate
        }
    }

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
        if (initialTab == "requests" || initialTab == "referrals" || initialTab == "customers" || initialTab == "payments" || initialTab == "logs" || initialTab == "home" || initialTab == "live_test" || initialTab == "push_poster" || initialTab == "olt_monitor" || initialTab == "genieacs" || initialTab == "olt_health" || initialTab == "splitter_boxes") {
            activeSection = initialTab
            onTabHandled()
        }
    }

    val refreshGenieAcsDevices: () -> Unit = {
        if (!isLoadingGenieAcs) {
            isLoadingGenieAcs = true
            genieAcsError = null
            scope.launch {
                val res = repository.fetchGenieAcsDevices()
                isLoadingGenieAcs = false
                res.fold(
                    onSuccess = { snap ->
                        genieAcsSnapshot = snap
                        genieAcsError = null
                    },
                    onFailure = { err ->
                        genieAcsError = err.localizedMessage ?: "Failed to load GENIEACS_DEVICES."
                    }
                )
            }
        }
    }

    val refreshOltOnus: () -> Unit = {
        if (!isLoadingOltOnus) {
            isLoadingOltOnus = true
            oltOnuError = null
            scope.launch {
                val res = repository.fetchOltOnusFromFirestore()
                val statusRes = repository.fetchOltStatusFromFirestore()
                val outageRes = repository.fetchOutageAlerts()
                isLoadingOltOnus = false
                statusRes.onSuccess { snap -> oltStatusSnapshot = snap }
                outageRes.onSuccess { snap -> outageAlertsSnapshot = snap }
                res.fold(
                    onSuccess = { data ->
                        oltOnuResponse = data
                        oltOnuError = null
                    },
                    onFailure = { err ->
                        oltOnuError = err.localizedMessage ?: "Failed to sync olt_onus_v2 from Firestore."
                    }
                )
            }
        }
    }

    LaunchedEffect(activeSection) {
        if (activeSection == "olt_monitor") {
            oltSearchQuery = ""
            oltSelectedFilter = "All"
            oltSelectedPort = "All"
            if (oltOnuResponse == null) {
                refreshOltOnus()
            }
        } else if (activeSection == "olt_health" && oltOnuResponse == null) {
            refreshOltOnus()
        } else if (activeSection == "splitter_boxes") {
            if (oltOnuResponse == null) {
                refreshOltOnus()
            }
            if (splitterBoxes.isEmpty() && !isLoadingSplitterBoxes) {
                isLoadingSplitterBoxes = true
                scope.launch {
                    val res = repository.fetchSplitterBoxes()
                    isLoadingSplitterBoxes = false
                    res.onSuccess { splitterBoxes = it }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val shouldPromptBatteryOpt = withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            AdminAlertNotifier.ensureChannel(appCtx)
            AdminAlertMessagingService.subscribeToAdminAlerts(appCtx)
            AdminAlertMonitorService.start(appCtx)

            // Politely request unrestricted battery optimization once so 24×7 alerts survive doze/swipe-away
            val prefs = appCtx.getSharedPreferences("oneclick_operator_prefs", Context.MODE_PRIVATE)
            val needsPrompt = !BatteryOptimizationHelper.isIgnoringBatteryOptimizations(appCtx) &&
                !prefs.getBoolean("battery_opt_prompted", false)
            if (needsPrompt) {
                prefs.edit().putBoolean("battery_opt_prompted", true).apply()
            }
            needsPrompt
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (shouldPromptBatteryOpt) {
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
                            ?: InAppUpdater.DEFAULT_PROXY_DOWNLOAD_URL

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
            downloadStatusText = "Starting 4-thread turbo..."
            downloadSpeedText = ""
            onAutoStartUpdateHandled()
            scope.launch {
                val result = InAppUpdater.downloadUpdateApk(
                    context = context,
                    updateInfo = targetUpdate,
                    onProgress = { snap ->
                        downloadProgress = snap.progressPercent
                        downloadStatusText = snap.formattedStatusLine
                        downloadSpeedText = snap.formattedSpeedText
                    }
                )
                isDownloadingUpdate = false
                result.fold(
                    onSuccess = { apkFile ->
                        if (InAppUpdater.isApkReadyToInstall(apkFile)) {
                            downloadProgress = 100
                            downloadedApkFile = apkFile
                            updateErrorText = null
                            val autoInstall = InAppUpdater.installDownloadedApk(context, apkFile)
                            autoInstall.fold(
                                onSuccess = { launched ->
                                    needsInstallPermissionHint = !launched
                                },
                                onFailure = { err ->
                                    if (!InAppUpdater.isApkReadyToInstall(apkFile)) {
                                        downloadedApkFile = null
                                        downloadProgress = 0
                                    }
                                    updateErrorText = err.message ?: "Installer could not start. Please retry."
                                }
                            )
                        } else {
                            runCatching { if (apkFile.exists()) apkFile.delete() }
                            downloadedApkFile = null
                            downloadProgress = 0
                            updateErrorText = "Downloaded update file is incomplete or invalid (expected a valid APK > 1 MB). Please tap Retry Download & Install."
                        }
                    },
                    onFailure = { err ->
                        downloadedApkFile = null
                        downloadProgress = 0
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
                    if (onRequestShowUpdateDialog != null) {
                        onRequestShowUpdateDialog(result.info)
                    } else {
                        showUpdateDialog = true
                    }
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

        // 1. Real-time Payments, Bookings & Renewals (+ Strictly Completed Real Payment Alert & Open Tickets Only)
        launch {
            var paidAlertBaselineLoaded = false
            val seenPaidPaymentIds = HashSet<String>()
            val seenTicketKeys = HashSet<String>()
            repository.observeAllTransactions().collectLatest { list ->
                val safeList = list.filterNot {
                    it.deletedByAdmin || AlertStateStore.isDeleted(context, it.collection, it.id)
                }
                val paidPayments = safeList
                    .filter {
                        it.collection == "payments" &&
                            it.isStrictCompletedRealPayment &&
                            !it.adminSeen &&
                            !it.deletedByAdmin &&
                            !AlertStateStore.isDocSeen(
                                context,
                                it.collection,
                                it.id,
                                "txn_${it.collection}_${it.id}",
                                "track_${it.displayTrackId}",
                                "inv_${it.displayInvoiceNo}"
                            )
                    }
                    .sortedWith(
                        compareByDescending<TransactionItem> { it.timestamp.seconds }
                            .thenByDescending { it.timestamp.nanoseconds }
                    )
                val openTickets = safeList.filter {
                    it.isTicket &&
                        !it.isInstalledOrResolved &&
                        !it.adminSeen &&
                        !it.deletedByAdmin
                }

                if (!paidAlertBaselineLoaded) {
                    paidAlertBaselineLoaded = true
                    paidPayments.forEach { if (it.id.isNotBlank()) seenPaidPaymentIds.add(it.id) }
                    openTickets.forEach { if (it.id.isNotBlank()) seenTicketKeys.add("${it.collection}/${it.id}") }
                    val lastSeenPaidId = PaymentSuccessAlertPrefs.getLastSeenPaidPaymentId(context)
                    val nowMs = System.currentTimeMillis()
                    val latestPaid = paidPayments.firstOrNull {
                        it.id.isNotBlank() &&
                            it.id != lastSeenPaidId &&
                            (nowMs - it.resolvedCreatedAtMs) < 24L * 3_600_000L
                    }
                    if (latestPaid != null) {
                        AdminAlertNotifier.markFirestoreDocSeenBestEffort(
                            context,
                            latestPaid.collection,
                            latestPaid.id,
                            "txn_${latestPaid.collection}_${latestPaid.id}",
                            "track_${latestPaid.displayTrackId}",
                            "inv_${latestPaid.displayInvoiceNo}"
                        )
                        PaymentSuccessAlertPrefs.saveLastSeenPaidPayment(
                            context = context,
                            paymentId = latestPaid.id,
                            timestampMs = latestPaid.resolvedCreatedAtMs,
                            collection = latestPaid.collection
                        )
                        AdminAlertNotifier.triggerSoundVibrationAndWake(context)
                        activePaymentSuccessAlert = latestPaid
                    }
                } else {
                    val lastSeenPaidId = PaymentSuccessAlertPrefs.getLastSeenPaidPaymentId(context)
                    val newlyArrivedPaid = paidPayments.firstOrNull { paid ->
                        val isNewInSession = paid.id.isNotBlank() && seenPaidPaymentIds.add(paid.id)
                        isNewInSession && paid.id != lastSeenPaidId
                    }
                    if (newlyArrivedPaid != null) {
                        AdminAlertNotifier.notifyTransactionItem(context, newlyArrivedPaid)
                        PaymentSuccessAlertPrefs.saveLastSeenPaidPayment(
                            context = context,
                            paymentId = newlyArrivedPaid.id,
                            timestampMs = newlyArrivedPaid.resolvedCreatedAtMs,
                            collection = newlyArrivedPaid.collection
                        )
                        activePaymentSuccessAlert = newlyArrivedPaid
                        val alert = "₹${newlyArrivedPaid.amount.toInt()} from ${newlyArrivedPaid.customerName} (${newlyArrivedPaid.planType})"
                        newAlertMessage = "💰 Payment Received • $alert"
                        Toast.makeText(context, "💰 Payment Received: $alert", Toast.LENGTH_LONG).show()
                    }

                    openTickets.forEach { ticket ->
                        val ticketKey = "${ticket.collection}/${ticket.id}"
                        if (ticket.id.isNotBlank() && seenTicketKeys.add(ticketKey) &&
                            !AlertStateStore.isDocSeen(
                                context,
                                ticket.collection,
                                ticket.id,
                                "txn_${ticket.collection}_${ticket.id}",
                                "track_${ticket.displayTrackId}",
                                "inv_${ticket.displayInvoiceNo}"
                            )
                        ) {
                            AdminAlertNotifier.notifyTransactionItem(context, ticket)
                            val alert = "${ticket.customerName} (${ticket.planType})"
                            newAlertMessage = "🎫 New Support Ticket • $alert"
                            Toast.makeText(context, "🎫 New Support Ticket: $alert", Toast.LENGTH_LONG).show()
                        }
                    }
                }

                transactions = safeList
            }
        }

        // 2. Real-time Unified Customer Entries (bookings, customers, partial_leads from Website & Fiber App)
        launch {
            repository.observeUnifiedCustomerEntries().collect { update ->
                customerEntries = update.items.filterNot {
                    it.deletedByAdmin || AlertStateStore.isDeleted(context, it.collection, it.id)
                }
                update.newlyAdded.forEach { entry ->
                    if (!entry.adminSeen &&
                        !entry.deletedByAdmin &&
                        !AlertStateStore.isDeleted(context, entry.collection, entry.id) &&
                        !AlertStateStore.isDocSeen(context, entry.collection, entry.id, "entry_${entry.collection}_${entry.id}")
                    ) {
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
        }

        // 3. Real-time Customer Service Requests (Address, Wi-Fi Password, MAC Reset)
        launch {
            repository.observeServiceRequests().collect { update ->
                serviceRequests = update.items.filterNot {
                    it.deletedByAdmin || AlertStateStore.isDeleted(context, "service_requests", it.id)
                }
                update.newlyAdded.forEach { req ->
                    if (!req.adminSeen &&
                        !req.deletedByAdmin &&
                        !AlertStateStore.isDeleted(context, "service_requests", req.id) &&
                        !AlertStateStore.isDocSeen(context, "service_requests", req.id, "sreq_${req.id}")
                    ) {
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
        }

        // 4. Real-time Customer Activities (Login, Booking, Renewal, etc.)
        launch {
            repository.observeCustomerActivities().collect { update ->
                customerActivities = update.items.filterNot {
                    it.deletedByAdmin || AlertStateStore.isDeleted(context, "customer_activities", it.id)
                }
                update.newlyAdded.forEach { act ->
                    if (!act.adminSeen &&
                        !act.deletedByAdmin &&
                        !AlertStateStore.isDeleted(context, "customer_activities", act.id) &&
                        !AlertStateStore.isDocSeen(context, "customer_activities", act.id, "cact_${act.id}")
                    ) {
                        AdminAlertNotifier.notifyCustomerActivity(context, act)
                        newAlertMessage = "📌 ${act.displayTitle} • ${act.displayBody}"
                    }
                }
            }
        }

        // 5. Real-time Payment Gateway Hide / Unhide config (app_config/payment_gateways)
        launch {
            repository.observePaymentGatewaysConfig().collect { cfg ->
                paymentGatewaysConfig = cfg
                paymentGatewaysSynced = true
                if (!cfg.isEnabled(selectedTestGateway)) {
                    listOf(
                        PaymentGatewayKey.PAYU,
                        PaymentGatewayKey.RAZORPAY,
                        PaymentGatewayKey.EASEBUZZ,
                        PaymentGatewayKey.PAYTM,
                        PaymentGatewayKey.ZAAKPAY
                    ).firstOrNull { cfg.isEnabled(it) }?.let { enabledGw ->
                        selectedTestGateway = enabledGw
                    }
                }
            }
        }

        // 6. Real-time Bilingual Customer Notices & Pop-Ups (notices)
        launch {
            repository.observeNotices().collect { list ->
                notices = list.filterNot {
                    it.deletedByAdmin || AlertStateStore.isDeleted(context, "notices", it.id)
                }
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
                val nowMs = System.currentTimeMillis()
                customerLogs = logs.filterNot {
                    it.deletedByAdmin ||
                        AlertStateStore.isDeleted(context, "customer_logs", it.id) ||
                        it.isExpiredTestLog(nowMs)
                }
            }
        }

        // 9. Real-time Promo Poster Banner Manager config (app_config/promo_banners)
        launch {
            repository.observePromoBannerConfig().collect { cfg ->
                promoBannerConfig = cfg
                promoBannerSynced = true
            }
        }

        // 10. Real-time Referral Rewards (+1 Month FREE) in (default) Firestore DB: referrals
        launch {
            repository.observeReferralRewards().collect { update ->
                referralRewards = update.items.filterNot {
                    it.deletedByAdmin || AlertStateStore.isDeleted(context, "referrals", it.id)
                }
                update.newlyAdded.forEach { ref ->
                    if (!ref.adminSeen &&
                        !ref.deletedByAdmin &&
                        !AlertStateStore.isDeleted(context, "referrals", ref.id) &&
                        !AlertStateStore.isDocSeen(context, "referrals", ref.id, "ref_${ref.id}")
                    ) {
                        AdminAlertNotifier.notifyReferralReward(context, ref)
                        newAlertMessage = "${ref.notificationTitle} • ${ref.notificationBody}"
                        Toast.makeText(
                            context,
                            "🎁 New Referral: ${ref.displayReferrer} (${ref.displayCode})",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        // 11. Periodic 12-Hour Auto-Cleanup for Expired ₹10 Gateway Test Payments & Logs
        launch {
            var tickCount = 0
            while (isActive) {
                val nowMs = System.currentTimeMillis()
                transactions = transactions.filterNot { it.collection == "payments" && it.isExpiredTestPayment(nowMs) }
                customerLogs = customerLogs.filterNot { it.isExpiredTestLog(nowMs) }
                if (tickCount % 5 == 0) {
                    val deletedCount = repository.purgeExpiredTestRecords()
                    if (deletedCount > 0) {
                        val afterMs = System.currentTimeMillis()
                        transactions = transactions.filterNot { it.collection == "payments" && it.isExpiredTestPayment(afterMs) }
                        customerLogs = customerLogs.filterNot { it.isExpiredTestLog(afterMs) }
                    }
                }
                tickCount++
                delay(60_000L)
            }
        }
    }

    LaunchedEffect(Unit) {
        availablePlans = repository.fetchActiveBroadbandPlans()
    }

    LaunchedEffect(Unit) {
        repository.observeExtraBills().collectLatest { list ->
            extraBills = list.filterNot {
                it.deletedByAdmin || AlertStateStore.isDeleted(context, it.collection, it.id)
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.observeOltOnus().collectLatest { res ->
            isLoadingOltOnus = false
            res.fold(
                onSuccess = { data ->
                    oltOnuResponse = data
                    oltOnuError = null
                },
                onFailure = { err ->
                    oltOnuError = err.localizedMessage ?: "Failed to sync olt_onus_v2 from Firestore."
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        repository.observeOltStatus().collectLatest { res ->
            res.onSuccess { snap ->
                oltStatusSnapshot = snap
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.observeOutageAlerts().collectLatest { res ->
            res.onSuccess { snap ->
                outageAlertsSnapshot = snap
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.observeSplitterBoxes().collectLatest { res ->
            res.onSuccess { boxes ->
                splitterBoxes = boxes
                isLoadingSplitterBoxes = false
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.observeGenieAcsDevices().collectLatest { res ->
            res.fold(
                onSuccess = { snap ->
                    genieAcsSnapshot = snap
                    genieAcsError = null
                },
                onFailure = { err ->
                    if (genieAcsSnapshot == null) {
                        genieAcsError = err.localizedMessage ?: "Unable to listen to GENIEACS_DEVICES."
                    }
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        repository.observeBillingLedger().collectLatest { list ->
            billingLedgerItems = list.filterNot {
                it.deletedByAdmin || AlertStateStore.isDeleted(context, it.sourceCollection, it.id)
            }
        }
    }

    LaunchedEffect(Unit) {
        repository.observeAreaOutages().collectLatest { list ->
            areaOutages = list.filterNot { AlertStateStore.isDeleted(context, "area_outages", it.id) }
        }
    }

    val extraBillsDailySummary = remember(billingLedgerItems, extraBills, hisabSelectedDateKey) {
        val merged = com.oneclick.adminsync.data.model.DailyCollectionCalculator
            .mergeLedgerAndTransactions(billingLedgerItems, extraBills)
        com.oneclick.adminsync.data.model.DailyCollectionCalculator
            .computeDailySummary(merged, hisabSelectedDateKey)
    }

    val registeredBillHistory = remember(extraBills, transactions, customerEntries) {
        val registeredKeys = buildSet {
            customerEntries
                .filter { it.collection == "customers" || it.collection == "bookings" }
                .forEach { c ->
                    c.userId.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let(::add)
                    c.id.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let(::add)
                    c.mobile.filter { it.isDigit() }.takeLast(10).takeIf { it.length >= 10 }?.let(::add)
                }
        }
        val leadOnlyKeys = buildSet {
            customerEntries
                .filter { it.collection == "partial_leads" }
                .forEach { lead ->
                    val uid = lead.userId.trim().lowercase(Locale.ROOT)
                    val docKey = lead.id.trim().lowercase(Locale.ROOT)
                    val mob = lead.mobile.filter { it.isDigit() }.takeLast(10)
                    if (uid.isNotBlank() && uid !in registeredKeys) add(uid)
                    if (docKey.isNotBlank() && docKey !in registeredKeys) add(docKey)
                    if (mob.length >= 10 && mob !in registeredKeys) add(mob)
                }
        }
        val merged = LinkedHashMap<String, TransactionItem>()
        // Prioritize billing_ledger first when deduplicating by invoice number
        extraBills
            .sortedBy { if (it.collection == "billing_ledger") 0 else 1 }
            .forEach { bill ->
                val invKey = bill.invoiceNo.trim().uppercase(Locale.ROOT)
                val key = if (invKey.isNotBlank()) "INV:$invKey" else "${bill.collection}_${bill.id}"
                merged.putIfAbsent(key, bill)
            }
        transactions.filter { it.isCustomBill || it.isExtraBill }.forEach { bill ->
            val invKey = bill.invoiceNo.trim().uppercase(Locale.ROOT)
            val key = if (invKey.isNotBlank()) "INV:$invKey" else "${bill.collection}_${bill.id}"
            merged.putIfAbsent(key, bill)
        }
        merged.values
            .filter { bill ->
                if (bill.collection == "partial_leads") return@filter false
                if (bill.billCategory.contains("lead", ignoreCase = true)) return@filter false
                val bUid = bill.userId.trim().lowercase(Locale.ROOT)
                val bMob = bill.mobileNumber.filter { it.isDigit() }.takeLast(10)
                val matchesRegistered = (bUid.isNotBlank() && bUid in registeredKeys) ||
                    (bMob.length >= 10 && bMob in registeredKeys)
                val matchesLeadOnly = !matchesRegistered && (
                    (bUid.isNotBlank() && bUid in leadOnlyKeys) ||
                        (bMob.length >= 10 && bMob in leadOnlyKeys)
                    )
                !matchesLeadOnly
            }
            .sortedWith(
                compareByDescending<TransactionItem> { it.timestamp.seconds }
                    .thenByDescending { it.timestamp.nanoseconds }
            )
    }

    val manualAndExtraBills = remember(registeredBillHistory, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) {
            registeredBillHistory
        } else {
            registeredBillHistory.filter { bill ->
                bill.customerName.contains(q, ignoreCase = true) ||
                    bill.mobileNumber.contains(q, ignoreCase = true) ||
                    bill.userId.contains(q, ignoreCase = true) ||
                    bill.displayInvoiceNo.contains(q, ignoreCase = true) ||
                    bill.planType.contains(q, ignoreCase = true) ||
                    bill.displayRouterModel.contains(q, ignoreCase = true)
            }
        }
    }

    val transactionStats = remember(transactions) {
        val dayCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDayMs = dayCal.timeInMillis
        dayCal.add(Calendar.DAY_OF_YEAR, 1)
        val endOfDayMs = dayCal.timeInMillis

        val monthCal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfMonthMs = monthCal.timeInMillis
        monthCal.add(Calendar.MONTH, 1)
        val endOfMonthMs = monthCal.timeInMillis

        var todaySum = 0.0
        var monthSum = 0.0
        var pending = 0
        var successful = 0
        var paid = 0
        var inProcess = 0
        var notProcessed = 0
        var failed = 0
        var unpaid = 0
        var refunded = 0
        val ticketList = ArrayList<TransactionItem>()

        transactions.forEach { item ->
            if (item.isTicket) {
                ticketList.add(item)
            } else if (!item.countsTowardCollection) {
                // Extra Bills (extra_bills / isExtraBill: true / excludeFromCollection: true)
                // are strictly excluded from Today Collection & Month Collection totals.
            } else if (item.isPaid) {
                successful++
                val ms = item.timestamp.seconds * 1000L + item.timestamp.nanoseconds / 1_000_000L
                if (ms in startOfDayMs until endOfDayMs) todaySum += item.amount
                if (ms in startOfMonthMs until endOfMonthMs) monthSum += item.amount
            } else if (!item.status.equals("Failed", ignoreCase = true) && classifyTransactionTab(item) != "Not Processed") {
                pending++
            }
            if (item.countsTowardCollection || item.isTicket) {
                when (classifyTransactionTab(item)) {
                    "Paid" -> paid++
                    "In Process" -> inProcess++
                    "Not Processed" -> notProcessed++
                    "Failed" -> failed++
                    "Unpaid" -> unpaid++
                    "Refunded" -> refunded++
                }
            }
        }
        DashboardTransactionStats(
            todayTotal = todaySum,
            monthTotal = monthSum,
            pendingCount = pending,
            successfulCount = successful,
            tickets = ticketList,
            paidCount = paid,
            inProcessCount = inProcess,
            notProcessedCount = notProcessed,
            failedCount = failed,
            unpaidCount = unpaid,
            refundedCount = refunded
        )
    }

    val todayTotal = transactionStats.todayTotal
    val monthTotal = transactionStats.monthTotal
    val pendingCount = transactionStats.pendingCount
    val successfulCount = transactionStats.successfulCount
    val tickets = transactionStats.tickets
    val paidCount = transactionStats.paidCount
    val inProcessCount = transactionStats.inProcessCount
    val notProcessedCount = transactionStats.notProcessedCount
    val failedCount = transactionStats.failedCount
    val unpaidCount = transactionStats.unpaidCount
    val refundedCount = transactionStats.refundedCount

    val pendingServiceRequestsCount = remember(serviceRequests, tickets) {
        serviceRequests.count { !it.isCompleted } + tickets.count { !it.isInstalledOrResolved }
    }
    val pendingReferralsCount = remember(referralRewards) {
        referralRewards.count { it.isPending }
    }
    val approvedReferralsCount = remember(referralRewards) {
        referralRewards.count { it.isApproved }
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
    val customerLookup = remember(customerEntries) { CustomerLookupIndex(customerEntries) }

    fun clearLocalDataAfterReset() {
        val remainingTransactions = transactions.filterNot { it.collection == "payments" }
        transactions = remainingTransactions
        customerEntries = customerEntries.filterNot { it.collection == "customers" }
        customerLogs = emptyList()
        extraBills = emptyList()
        editingBillTarget = null
        regenerateBillTarget = null
        deleteLeadTarget = null
        ontProvisioningTarget = null
        selectedCustomerProfile = null
        previewInvoiceItem = null
        activePaymentSuccessAlert = null
        PaymentSuccessAlertPrefs.clearLastSeenPaidPayment(context)
        activeGatewayTestRequest = null
        searchQuery = ""
    }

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
                "Razorpay" -> item.paymentMethod.contains("Razorpay", ignoreCase = true) || item.gateway.contains("Razorpay", ignoreCase = true)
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

    activePaymentSuccessAlert?.let { paidTxn ->
        fun persistPaidSeen() {
            val keys = arrayOf(
                "txn_${paidTxn.collection}_${paidTxn.id}",
                "track_${paidTxn.displayTrackId}",
                "inv_${paidTxn.displayInvoiceNo}"
            )
            PaymentSuccessAlertPrefs.saveLastSeenPaidPayment(
                context = context,
                paymentId = paidTxn.id,
                timestampMs = paidTxn.resolvedCreatedAtMs,
                collection = paidTxn.collection
            )
            scope.launch {
                repository.markAlertSeenInFirestore(paidTxn.collection, paidTxn.id, *keys)
            }
        }
        PaymentSuccessAlertDialog(
            item = paidTxn,
            onViewA4Invoice = {
                persistPaidSeen()
                activePaymentSuccessAlert = null
                previewInvoiceItem = paidTxn
            },
            onWhatsAppReceipt = {
                persistPaidSeen()
                scope.launch {
                    InvoicePdfHelper.sendWhatsAppReceiptAsync(context, paidTxn)
                }
            },
            onDismiss = {
                persistPaidSeen()
                activePaymentSuccessAlert = null
            }
        )
    }

    if (previewInvoiceItem != null) {
        InvoicePreviewDialog(
            item = previewInvoiceItem!!,
            onDismiss = { previewInvoiceItem = null },
            onHome = {
                previewInvoiceItem = null
                selectedCustomerProfile = null
                showOperatorSettings = false
                showGatewayManager = false
                showNoticeCreator = false
                showDocumentVault = false
                showSmartPdfLoader = false
                activeSection = "home"
            }
        )
    }

    if (selectedCustomerProfile != null) {
        val currentTarget = selectedCustomerProfile!!
        // Keep profile data live-synced with Firestore snapshot updates (KYC status, edits, etc.)
        val liveEntry = remember(customerEntries, currentTarget.collection, currentTarget.id) {
            customerEntries.firstOrNull {
                it.collection == currentTarget.collection && it.id == currentTarget.id
            } ?: currentTarget
        }
        CustomerProfileScreen(
            entry = liveEntry,
            allDocuments = customerDocuments,
            allTransactions = transactions,
            repository = repository,
            splitterBoxes = splitterBoxes,
            allCustomers = customerEntries,
            plans = availablePlans,
            oltOnus = oltOnuResponse?.data.orEmpty(),
            genieAcsDevices = genieAcsSnapshot?.devices.orEmpty(),
            outageSnapshot = outageAlertsSnapshot,
            onBack = { selectedCustomerProfile = null },
            onHome = {
                selectedCustomerProfile = null
                activeSection = "home"
            },
            onDeleted = {
                selectedCustomerProfile = null
            },
            onOpenInvoice = { txn ->
                previewInvoiceItem = txn
            },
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
                selectedCustomerProfile = null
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
                selectedCustomerProfile = null
            }
        )
        return
    }

    if (showOperatorSettings) {
        val currentOperatorId = remember {
            context.getSharedPreferences("oneclick_operator_prefs", Context.MODE_PRIVATE)
                .getString("operator_id", "oneclicknet")
                ?.takeIf { it.isNotBlank() }
                ?: "oneclicknet"
        }
        val currentCustomersCount = remember(customerEntries) {
            customerEntries.count { it.collection == "customers" }
        }
        val currentPaymentsCount = remember(transactions) {
            transactions.count { it.collection == "payments" }
        }
        val currentTestPaymentsCount = remember(transactions) {
            transactions.count { it.collection == "payments" && it.isTestPayment }
        }
        OperatorSettingsScreen(
            repository = repository,
            operatorId = currentOperatorId,
            customersCount = currentCustomersCount,
            paymentsCount = currentPaymentsCount,
            logsCount = customerLogs.size,
            testPaymentsCount = currentTestPaymentsCount,
            onBack = { showOperatorSettings = false },
            onHome = {
                showOperatorSettings = false
                activeSection = "home"
            },
            onOpenGateways = {
                showOperatorSettings = false
                showGatewayManager = true
            },
            onCheckUpdate = {
                triggerUpdateCheck(true)
            },
            onDataCleared = {
                clearLocalDataAfterReset()
            }
        )
        return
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
                if (savedTx.isPaid) {
                    previewInvoiceItem = savedTx
                    Toast.makeText(
                        context,
                        "${savedTx.paymentMethod} ₹10 Test (${savedTx.status}) • Opening invoice ${savedTx.displayInvoiceNo}",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "${savedTx.paymentMethod} ₹10 Test (${savedTx.status}) • ${savedTx.description}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onCancelledNotProcessed = { savedTx ->
                activeGatewayTestRequest = null
                activeSection = "payments"
                selectedFilter = classifyTransactionTab(savedTx)
                Toast.makeText(
                    context,
                    "${savedTx.paymentMethod} ₹10 Test marked ${savedTx.status} (User exited / cancelled before payment)",
                    Toast.LENGTH_LONG
                ).show()
            },
            onHome = {
                activeGatewayTestRequest = null
                activeSection = "home"
            }
        )
        return
    }

    if (showSmartPdfLoader) {
        SmartPdfCustomerLoaderScreen(
            repository = repository,
            oltOnus = oltOnuResponse?.data.orEmpty(),
            onBack = { showSmartPdfLoader = false },
            onHome = {
                showSmartPdfLoader = false
                activeSection = "home"
            },
            onLoadCompleted = {
                showSmartPdfLoader = false
                showDocumentVault = false
                activeSection = "customers"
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
            onOpenSmartPdfLoader = { showSmartPdfLoader = true },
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
            onDeleteDocument = { doc -> repository.deleteCustomerDocument(doc) }
        )
        return
    }

    BackHandler(enabled = activeSection != "home") {
        activeSection = "home"
    }

    if (activeSection == "noc_health") {
        NocHealthScreen(
            repository = repository,
            lastOltSyncTime = oltOnuResponse?.lastUpdated.orEmpty(),
            lastGenieSyncTime = genieAcsSnapshot?.lastUpdated.orEmpty(),
            onBack = { activeSection = "home" }
        )
        return
    }

    if (activeSection == "area_outages") {
        AreaOutagesScreen(
            outages = areaOutages,
            isSaving = isSavingExtraBill,
            onBroadcast = { newItem ->
                isSavingExtraBill = true
                scope.launch {
                    val res = repository.saveAreaOutage(newItem)
                    isSavingExtraBill = false
                    res.fold(
                        onSuccess = {
                            Toast.makeText(context, "Area Outage Broadcast Active! 🚨", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, "Failed to broadcast: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onResolve = { outageId ->
                scope.launch {
                    val res = repository.resolveAreaOutage(outageId)
                    res.fold(
                        onSuccess = {
                            Toast.makeText(context, "Outage marked resolved & banner turned OFF", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, "Failed to resolve: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onBack = { activeSection = "home" }
        )
        return
    }

    if (activeSection == "billing_ledger") {
        BillingLedgerScreen(
            ledgerItems = billingLedgerItems,
            extraBillTransactions = extraBills,
            customerEntries = customerEntries,
            isSaving = isSavingExtraBill,
            onSaveNewLedger = { newItem ->
                isSavingExtraBill = true
                scope.launch {
                    val res = repository.saveBillingLedgerItem(newItem)
                    isSavingExtraBill = false
                    res.fold(
                        onSuccess = { invNo ->
                            Toast.makeText(context, "Created Invoice $invNo successfully!", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, "Failed to save ledger: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onAddInstallment = { ledgerId, amt, mode, utr ->
                isSavingExtraBill = true
                scope.launch {
                    val res = repository.addInstallmentToLedger(ledgerId, amt, mode, utr)
                    isSavingExtraBill = false
                    res.fold(
                        onSuccess = {
                            Toast.makeText(context, "Installment recorded successfully in place!", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(context, "Failed to update ledger: ${err.message}", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            },
            onBack = { activeSection = "home" }
        )
        return
    }

    Scaffold(
        topBar = {
            if (activeSection == "home") {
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
                                                    .clickable {
                                                        if (onRequestShowUpdateDialog != null) {
                                                            onRequestShowUpdateDialog(availableUpdate)
                                                        } else {
                                                            showUpdateDialog = true
                                                        }
                                                    }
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
                            onClick = { showOperatorSettings = true },
                            modifier = Modifier.testTag("operator_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Operator Settings"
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
            } else {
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
                        "Customers & Recharges",
                        "Profiles, Leads & Bookings",
                        "customers_back_button"
                    )
                    "requests" -> Triple(
                        "Requests & Tickets",
                        "Support & Service Requests",
                        "requests_back_button"
                    )
                    "referrals" -> Triple(
                        "Referral Rewards",
                        "+1 Month FREE Approval Counter",
                        "referrals_back_button"
                    )
                    "olt_monitor" -> Triple(
                        "OLT & ONUs (${oltOnuResponse?.resolvedTotal ?: 0})",
                        "olt_onus_v2 • Signal & MAC",
                        "olt_monitor_back_button"
                    )
                    "genieacs" -> Triple(
                        "Router Auto-Config",
                        "GenieACS • PPPoE, Wi-Fi & Reboot",
                        "genieacs_back_button"
                    )
                    "olt_health" -> Triple(
                        "Uplink, PON & Loop Health",
                        "olt_status_v2 • Ports & Unauth ONUs",
                        "olt_health_back_button"
                    )
                    "splitter_boxes" -> Triple(
                        "Splitter / FAT Boxes",
                        "1:8 / 1:16 Ports • Live Rx & Pole Maps",
                        "splitter_boxes_back_button"
                    )
                    "noc_health" -> Triple(
                        "🛡️ NOC Health & Error Logs",
                        "Background Workers • Failed Commands & Retry",
                        "noc_health_back_button"
                    )
                    else -> Triple("Home", null, "section_back_button")
                }
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = { activeSection = "home" },
                            modifier = Modifier.testTag(backTag)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    },
                    title = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = subTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subSubtitle.isNullOrBlank()) {
                                Text(
                                    text = subSubtitle,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        if (activeSection == "payments") {
                            IconButton(
                                enabled = !isExportingSummaryPdf,
                                onClick = {
                                    isExportingSummaryPdf = true
                                    val txSnapshot = filteredTransactions
                                    val filterSnapshot = selectedFilter
                                    scope.launch {
                                        try {
                                            val pdfRes = InvoicePdfHelper.generateSummaryPdfAsync(
                                                context = context,
                                                transactions = txSnapshot,
                                                filterLabel = filterSnapshot
                                            )
                                            pdfRes.fold(
                                                onSuccess = { file ->
                                                    InvoicePdfHelper.downloadPdfToDeviceAsync(context, file).fold(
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
                                        } finally {
                                            isExportingSummaryPdf = false
                                        }
                                    }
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
                        } else if (activeSection == "olt_monitor" || activeSection == "olt_health") {
                            IconButton(
                                onClick = { refreshOltOnus() },
                                enabled = !isLoadingOltOnus,
                                modifier = Modifier.testTag("${activeSection}_topbar_refresh")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh OLT Data"
                                )
                            }
                        } else if (activeSection == "genieacs") {
                            IconButton(
                                onClick = { refreshGenieAcsDevices() },
                                enabled = !isLoadingGenieAcs,
                                modifier = Modifier.testTag("genieacs_topbar_refresh")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh Routers"
                                )
                            }
                        } else if (activeSection == "splitter_boxes") {
                            IconButton(
                                onClick = {
                                    if (!isLoadingSplitterBoxes) {
                                        isLoadingSplitterBoxes = true
                                        scope.launch {
                                            val res = repository.fetchSplitterBoxes()
                                            isLoadingSplitterBoxes = false
                                            res.onSuccess { splitterBoxes = it }
                                        }
                                    }
                                    refreshOltOnus()
                                },
                                enabled = !isLoadingSplitterBoxes,
                                modifier = Modifier.testTag("splitter_boxes_topbar_refresh")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh Splitter Boxes"
                                )
                            }
                        }
                        IconButton(
                            onClick = { activeSection = "home" },
                            modifier = Modifier.testTag("${activeSection}_home_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = "Home"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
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
            } else if (activeSection == "splitter_boxes") {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingSplitterBox = null
                        splitterBoxFormError = null
                        showSplitterFormDialog = true
                    },
                    containerColor = Color(0xFF0D9488),
                    contentColor = Color.White,
                    modifier = Modifier.testTag("add_splitter_box_fab"),
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Add FAT Box", fontWeight = FontWeight.SemiBold) }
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
            // Single clean Material 3 TopAppBar above handles ← Back & Title for every inner screen.

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            if (newAlertMessage != null) {
                item(key = "live_alert_banner") {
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

            // Dedicated screens stay uncluttered without overlapping switcher bars
            if (activeSection == "requests" || activeSection == "referrals" || activeSection == "logs") {
            item(key = "section_tabs") {
                val pendingLeadsCount = customerEntries.count { !it.isPaid }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                                fontSize = 10.5.sp,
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
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeSection = "referrals" }
                            .testTag("tab_referrals"),
                        color = if (activeSection == "referrals")
                            Color(0xFFDB2777)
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
                                    imageVector = Icons.Default.CardGiftcard,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = if (activeSection == "referrals")
                                        Color.White
                                    else
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (pendingReferralsCount > 0) {
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Surface(
                                        color = Color(0xFFBE185D),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "$pendingReferralsCount",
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
                                text = "Referrals",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (activeSection == "referrals")
                                    Color.White
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(0.9f)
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
                val activeOutage = areaOutages.firstOrNull { it.isActive }
                if (activeOutage != null) {
                    item(key = "active_area_outage_banner") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFDC2626),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("active_area_outage_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "⚠️ Service Alert (${activeOutage.areaName}): ${activeOutage.issueType}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = Color.White
                                    )
                                    Text(
                                        text = activeOutage.displayMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                }
                                TextButton(
                                    onClick = { activeSection = "area_outages" },
                                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                                ) {
                                    Text("Manage →", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                item(key = "payment_kyc_approval_center_top") {
                    PaymentKycApprovalCenterHomeCard(
                        transactions = transactions,
                        customerEntries = customerEntries,
                        selectedTab = selectedFilter,
                        paidCount = paidCount,
                        inProcessCount = inProcessCount,
                        notProcessedCount = notProcessedCount,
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
                        onWhatsAppReceipt = { item -> InvoicePdfHelper.sendWhatsAppReceipt(context, item) },
                        onDeleteItem = { item ->
                            deleteFeedTarget = DeleteFeedItemTarget(
                                collection = item.collection,
                                docId = item.id,
                                title = "Delete Live Feed Item?",
                                subtitle = "${item.customerName.ifBlank { "Customer" }} • ₹${item.amount.toInt()} (${item.displayInvoiceNo})"
                            )
                        }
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
                        pendingPaymentsCount = inProcessCount + notProcessedCount + failedCount + unpaidCount,
                        pendingRequestsCount = pendingServiceRequestsCount,
                        pendingReferralsCount = pendingReferralsCount,
                        approvedReferralsCount = approvedReferralsCount,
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
                        onOpenCreateCustomer = { showCreateCustomerDialog = true },
                        onOpenOltMonitor = { activeSection = "olt_monitor" },
                        onOpenGenieAcs = { activeSection = "genieacs" },
                        onOpenOltHealth = { activeSection = "olt_health" },
                        onOpenSplitterBoxes = { activeSection = "splitter_boxes" },
                        onOpenNocHealth = { activeSection = "noc_health" },
                        onOpenBillingLedger = { activeSection = "billing_ledger" },
                        onOpenAreaOutages = { activeSection = "area_outages" },
                        oltTotalCount = oltOnuResponse?.resolvedTotal ?: 0,
                        oltHealthAlertCount = (oltStatusSnapshot?.mergedLoopAlerts(oltOnuResponse?.data.orEmpty())?.size ?: 0) +
                            (oltStatusSnapshot?.allUnauthOnus?.size ?: 0) +
                            (if (outageAlertsSnapshot?.hasOutage == true) maxOf(1, outageAlertsSnapshot?.outages?.size ?: 1) else 0),
                        splitterBoxesCount = splitterBoxes.size,
                        activeOutagesCount = areaOutages.count { it.isActive },
                        onOpenRequests = { activeSection = "requests" },
                        onOpenReferrals = { activeSection = "referrals" },
                        onOpenOperatorSettings = { showOperatorSettings = true },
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
                                    "paymentMethod" to "PhonePe UPI",
                                    "isManualTestAlert" to "true"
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
                                    "paymentMethod" to "PhonePe UPI",
                                    "isManualTestAlert" to "true"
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
                    onFilterChange = { logFilter = it },
                    onDeleteLog = { log ->
                        deleteFeedTarget = DeleteFeedItemTarget(
                            collection = "customer_logs",
                            docId = log.id,
                            title = "Delete Customer Log?",
                            subtitle = "${log.identityTitle} • ${log.typedText.ifBlank { log.actionRaw }.take(60)}"
                        )
                    }
                )
            } else if (activeSection == "customers") {
                item(key = "cust_delete_all_banner") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Fresh Start Utility",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = "Password-protected wipe (keeps app_config)",
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { showDeleteAllCustomersDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("customers_delete_all_button")
                            ) {
                                Text(
                                    text = "⚠️ Delete All Customers",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                item(key = "cust_olt_import_and_add_card") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("customers_olt_import_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "OLT Customer Sync & Quick Profile",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Sync all 324 ONUs from olt_commands or add/update mobile, plan & expiry",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = {
                                    if (!isImportingCustomersFromOlt) {
                                        isImportingCustomersFromOlt = true
                                        importOltCustomersFeedback = null
                                        scope.launch {
                                            val res = repository.importCustomersFromOlt()
                                            isImportingCustomersFromOlt = false
                                            res.fold(
                                                onSuccess = { cmdId ->
                                                    importOltCustomersFeedback = true to "Queued import_customers_from_olt ($cmdId) in olt_commands. Live ONU MAC & Rx Power will sync to Customer profiles shortly."
                                                    Toast.makeText(
                                                        context,
                                                        "⚡ Queued import_customers_from_olt in olt_commands!",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                },
                                                onFailure = { err ->
                                                    val msg = err.localizedMessage ?: "Failed to queue OLT import command."
                                                    importOltCustomersFeedback = false to msg
                                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                }
                                            )
                                        }
                                    }
                                },
                                enabled = !isImportingCustomersFromOlt,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF0284C7),
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("customers_import_from_olt_button")
                            ) {
                                if (isImportingCustomersFromOlt) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Queuing OLT Import...", fontWeight = FontWeight.Bold, maxLines = 1)
                                } else {
                                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "⚡ Import Customers from OLT",
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    editingCustomerTarget = null
                                    addEditCustomerError = null
                                    showAddEditCustomerDialog = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFF059669).copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF059669)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("customers_add_customer_button")
                            ) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "+ Add / Edit Customer",
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            importOltCustomersFeedback?.let { (ok, msg) ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (ok) Color(0xFF059669).copy(alpha = 0.12f) else MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (ok) Color(0xFF047857) else MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "cust_smart_pdf_loader_bar") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "📄 Import from PDF",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "8-Col Subscriber PDF • Auto-link OLT ONUs",
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { showSmartPdfLoader = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("customers_smart_pdf_loader_button")
                            ) {
                                Text(
                                    text = "📄 Import from PDF",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                item(key = "cust_search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "Search Name, Mobile, or User ID...",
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
                    onOpenProfile = { entry -> selectedCustomerProfile = entry },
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
                    },
                    onDeleteLead = { entry -> deleteLeadTarget = entry },
                    onOpenOntProvisioning = { entry -> ontProvisioningTarget = entry },
                    onAssignSplitter = { entry ->
                        assignSplitterPortError = null
                        assignSplitterForCustomer = entry
                    },
                    onEditCustomer = { entry ->
                        editingCustomerTarget = entry
                        addEditCustomerError = null
                        showAddEditCustomerDialog = true
                    },
                    onOpenKycCapture = { entry ->
                        kycCaptureTargetEntry = entry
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
                    onApproveUlkaTv = { req ->
                        scope.launch {
                            completingRequestIds = completingRequestIds + req.id
                            val res = repository.approveAndActivateUlkaTvRequest(req)
                            completingRequestIds = completingRequestIds - req.id
                            if (res.isSuccess) {
                                val matchedCustomer = customerEntries.firstOrNull {
                                    it.id == req.userId ||
                                        it.userId.equals(req.userId, ignoreCase = true) ||
                                        (req.mobileNumber.isNotBlank() && it.safePhoneDigits.takeLast(10) == req.mobileNumber.filter { ch -> ch.isDigit() }.takeLast(10))
                                }
                                Toast.makeText(
                                    context,
                                    "ULKA TV activated & push alert sent! Opening WhatsApp...",
                                    Toast.LENGTH_LONG
                                ).show()
                                UlkaTvHelper.shareDetailsOnWhatsApp(
                                    context = context,
                                    customerName = matchedCustomer?.name?.ifBlank { req.customerName } ?: req.customerName,
                                    mobile = req.mobileNumber.ifBlank { matchedCustomer?.mobile.orEmpty() },
                                    userId = req.userId.ifBlank { matchedCustomer?.userId.orEmpty() },
                                    isActive = true,
                                    subscriberId = matchedCustomer?.ulkaSubscriberId.orEmpty(),
                                    boxMac = matchedCustomer?.ulkaBoxMac.orEmpty()
                                )
                            } else {
                                Toast.makeText(
                                    context,
                                    "Activation failed: ${res.exceptionOrNull()?.message}",
                                    Toast.LENGTH_LONG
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
                    },
                    onDeleteTicket = { ticket ->
                        deleteFeedTarget = DeleteFeedItemTarget(
                            collection = ticket.collection,
                            docId = ticket.id,
                            title = "Delete Support Ticket?",
                            subtitle = "${ticket.customerName} • ${ticket.planType}"
                        )
                    },
                    onDeleteRequest = { req ->
                        deleteFeedTarget = DeleteFeedItemTarget(
                            collection = "service_requests",
                            docId = req.id,
                            title = "Delete Service Request?",
                            subtitle = "${req.customerName} • ${req.notificationTitle}"
                        )
                    },
                    onDeleteActivity = { act ->
                        deleteFeedTarget = DeleteFeedItemTarget(
                            collection = "customer_activities",
                            docId = act.id,
                            title = "Delete Activity Item?",
                            subtitle = "${act.displayTitle} • ${act.displayBody.take(60)}"
                        )
                    }
                )
            } else if (activeSection == "referrals") {
                item(key = "ref_search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                "Search referral code, referrer, friend, mobile...",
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
                            .testTag("referrals_search_input"),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true
                    )
                }

                referralRewardsItems(
                    referrals = referralRewards,
                    searchQuery = searchQuery,
                    referralFilter = referralFilter,
                    busyReferralIds = busyReferralIds,
                    onFilterChange = { referralFilter = it },
                    onRequestApprove = { ref -> approveReferralTarget = ref },
                    onRequestReject = { ref -> rejectReferralTarget = ref },
                    onDeleteReferral = { ref ->
                        deleteFeedTarget = DeleteFeedItemTarget(
                            collection = "referrals",
                            docId = ref.id,
                            title = "Delete Referral Entry?",
                            subtitle = "${ref.displayCode} • ${ref.displayReferrer} → ${ref.displayReferred}"
                        )
                    }
                )
            } else if (activeSection == "olt_monitor") {
                val registeredCustomers = customerEntries.filter { it.collection == "customers" }
                liveOltMonitorItems(
                    response = oltOnuResponse,
                    statusSnapshot = oltStatusSnapshot,
                    isLoading = isLoadingOltOnus,
                    isRefreshingOltCommand = isRefreshingOltCommand,
                    isAutoLinking = isAutoLinkingOlt,
                    busyCommandKeys = busyOltCommandKeys,
                    errorMessage = oltOnuError,
                    searchQuery = oltSearchQuery,
                    selectedFilter = oltSelectedFilter,
                    selectedOltPort = oltSelectedPort,
                    registeredCustomers = registeredCustomers,
                    onSearchQueryChange = { oltSearchQuery = it },
                    onSelectFilter = { oltSelectedFilter = it },
                    onSelectOltPort = { oltSelectedPort = it },
                    onRefresh = { refreshOltOnus() },
                    onRefreshOltNow = {
                        if (!isRefreshingOltCommand) {
                            isRefreshingOltCommand = true
                            scope.launch {
                                val res = repository.requestRefreshOlt()
                                isRefreshingOltCommand = false
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "⚡ Sent refresh_olt command to olt_commands",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Refresh command failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onAutoLinkCustomers = {
                        if (!isAutoLinkingOlt) {
                            isAutoLinkingOlt = true
                            scope.launch {
                                val res = repository.autoLinkCustomers()
                                isAutoLinkingOlt = false
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "🔗 Queued auto_link_customers in olt_commands",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Auto-link failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onApproveUnauthOnu = { unauth ->
                        val busyKey = "approve_${unauth.uniqueKey}"
                        if (busyKey !in busyOltCommandKeys) {
                            busyOltCommandKeys = busyOltCommandKeys + busyKey
                            scope.launch {
                                val res = repository.approveUnauthOnu(unauth)
                                busyOltCommandKeys = busyOltCommandKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "✅ Approve & Bind queued for ${if (unauth.hasValidMac) unauth.normalizedMac else unauth.serialNumber}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Approve failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onTogglePonClick = { target ->
                        if (target.enable) {
                            val busyKey = "pon_${target.olt}_${target.ponPort}"
                            if (busyKey !in busyOltCommandKeys) {
                                busyOltCommandKeys = busyOltCommandKeys + busyKey
                                scope.launch {
                                    val res = repository.togglePonPort(
                                        olt = target.olt,
                                        ponPort = target.ponPort,
                                        enabled = true
                                    )
                                    busyOltCommandKeys = busyOltCommandKeys - busyKey
                                    res.fold(
                                        onSuccess = {
                                            Toast.makeText(
                                                context,
                                                "✅ Enable PON queued for ${target.olt} • ${target.ponPort}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        onFailure = { err ->
                                            Toast.makeText(
                                                context,
                                                "Enable PON failed: ${err.localizedMessage ?: "Check connection"}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    )
                                }
                            }
                        } else {
                            togglePonTarget = target
                        }
                    },
                    onBlacklistLoopAlert = { alert ->
                        val busyKey = "blacklist_${alert.normalizedMac}"
                        if (alert.hasValidMac && busyKey !in busyOltCommandKeys) {
                            busyOltCommandKeys = busyOltCommandKeys + busyKey
                            scope.launch {
                                val res = repository.blacklistOnuMac(
                                    mac = alert.normalizedMac,
                                    olt = alert.olt,
                                    ponPort = alert.ponPort,
                                    onuId = alert.onuId,
                                    reason = alert.reason.ifBlank { "Loop detected" }
                                )
                                busyOltCommandKeys = busyOltCommandKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "⛔ Blacklist command queued for ${alert.normalizedMac}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Blacklist failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onWhitelistMacClick = { onu ->
                        val busyKey = "whitelist_${onu.uniqueKey}"
                        if (busyKey !in busyOltCommandKeys) {
                            busyOltCommandKeys = busyOltCommandKeys + busyKey
                            scope.launch {
                                val res = repository.whitelistOnuMac(onu)
                                busyOltCommandKeys = busyOltCommandKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "✅ Whitelist command queued for ${onu.normalizedMac}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Whitelist failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onBlacklistMacClick = { onu ->
                        val busyKey = "blacklist_${onu.uniqueKey}"
                        if (busyKey !in busyOltCommandKeys) {
                            busyOltCommandKeys = busyOltCommandKeys + busyKey
                            scope.launch {
                                val res = repository.blacklistOnuMac(
                                    mac = onu.normalizedMac,
                                    olt = onu.olt,
                                    ponPort = onu.ponPort,
                                    onuId = onu.onuId,
                                    reason = if (onu.loopDetected) onu.loopReason.ifBlank { "Loop detected" } else "Manual admin blacklist"
                                )
                                busyOltCommandKeys = busyOltCommandKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "⛔ Blacklist command queued for ${onu.normalizedMac}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Blacklist failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onRebootOnuClick = { onu ->
                        val busyKey = "reboot_${onu.uniqueKey}"
                        if (busyKey !in busyOltCommandKeys) {
                            busyOltCommandKeys = busyOltCommandKeys + busyKey
                            scope.launch {
                                val res = repository.rebootOnu(onu)
                                busyOltCommandKeys = busyOltCommandKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "🔄 Reboot ONU command queued for ${onu.onuId.ifBlank { onu.normalizedMac }}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Reboot failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onEditDescriptionClick = { onu ->
                        editDescError = null
                        editDescTargetOnu = onu
                    },
                    onUnbindOnuClick = { onu ->
                        unbindTargetOnu = onu
                    },
                    onLinkCustomerClick = { onu ->
                        linkMacError = null
                        linkMacTargetOnu = onu
                    }
                )
            } else if (activeSection == "genieacs") {
                val registeredCustomers = customerEntries.filter { it.collection == "customers" }
                genieAcsAutoConfigItems(
                    snapshot = genieAcsSnapshot,
                    isLoading = isLoadingGenieAcs,
                    errorMessage = genieAcsError,
                    searchQuery = genieAcsSearchQuery,
                    selectedFilter = genieAcsSelectedFilter,
                    busyDeviceKeys = busyGenieDeviceKeys,
                    gamingModeStates = gamingModeOverrides,
                    registeredCustomers = registeredCustomers,
                    oltOnus = oltOnuResponse?.data.orEmpty(),
                    onSearchQueryChange = { genieAcsSearchQuery = it },
                    onSelectFilter = { genieAcsSelectedFilter = it },
                    onRefreshList = { refreshGenieAcsDevices() },
                    onOpenConfigurePppoe = { device, customer ->
                        configPppoeInitialDevice = device
                        configPppoeInitialCustomer = customer
                        configPppoeGenieError = null
                        showConfigurePppoeGenie = true
                    },
                    onOpenChangeWifi = { device ->
                        changeWifiGenieError = null
                        changeWifiTargetDevice = device
                    },
                    onRebootRouterClick = { device ->
                        rebootRouterTargetDevice = device
                    },
                    onRefreshRouterClick = { device ->
                        val busyKey = "refresh_${device.uniqueKey}"
                        if (busyKey !in busyGenieDeviceKeys) {
                            busyGenieDeviceKeys = busyGenieDeviceKeys + busyKey
                            scope.launch {
                                val res = repository.refreshGenieAcsRouter(device)
                                busyGenieDeviceKeys = busyGenieDeviceKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "⚡ Queued refresh_router for ${device.displaySerial}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Refresh router failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onToggleGamingMode = { device, matchedCustomer, matchedOnu, enable ->
                        val busyKey = "gaming_${device.uniqueKey}"
                        if (busyKey !in busyGenieDeviceKeys) {
                            busyGenieDeviceKeys = busyGenieDeviceKeys + busyKey
                            scope.launch {
                                val res = repository.setRouterGamingMode(
                                    enabled = enable,
                                    device = device,
                                    customer = matchedCustomer,
                                    matchedOnu = matchedOnu
                                )
                                busyGenieDeviceKeys = busyGenieDeviceKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        gamingModeOverrides = gamingModeOverrides + (device.uniqueKey to enable)
                                        Toast.makeText(
                                            context,
                                            if (enable) "🎮 Gaming/WFH QoS Enabled for ${device.displaySerial}"
                                            else "Standard QoS restored for ${device.displaySerial}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "QoS toggle failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onOpenAiCopilot = { device, matchedCustomer, matchedOnu ->
                        aiCopilotInitialGaming = gamingModeOverrides[device.uniqueKey]
                            ?: (device.isGamingQoSActive || (matchedCustomer?.isGamingQoSActive == true))
                        aiCopilotTarget = AiCopilotTarget(
                            title = matchedCustomer?.name?.ifBlank { device.displaySerial }
                                ?: device.customerName.ifBlank { device.displaySerial },
                            subtitle = listOf(device.displaySerial, device.displayManufacturerModel)
                                .filter { it.isNotBlank() && it != "Unknown" }
                                .joinToString(" • "),
                            customer = matchedCustomer,
                            onu = matchedOnu,
                            router = device,
                            outageSnapshot = outageAlertsSnapshot
                        )
                    },
                    onOpenGenieWebPanel = { showGenieWebPanel = true }
                )
            } else if (activeSection == "olt_health") {
                oltHealthStatusItems(
                    statusSnapshot = oltStatusSnapshot,
                    outageSnapshot = outageAlertsSnapshot,
                    allOnus = oltOnuResponse?.data.orEmpty(),
                    isLoading = isLoadingOltOnus,
                    isRefreshingOltCommand = isRefreshingOltCommand,
                    isAutoLinking = isAutoLinkingOlt,
                    busyCommandKeys = busyOltCommandKeys,
                    onRefreshFirestore = { refreshOltOnus() },
                    onRefreshOltNow = {
                        if (!isRefreshingOltCommand) {
                            isRefreshingOltCommand = true
                            scope.launch {
                                val res = repository.requestRefreshOlt()
                                isRefreshingOltCommand = false
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "Sent refresh_olt command to olt_commands",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Refresh command failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onAutoLinkCustomers = {
                        if (!isAutoLinkingOlt) {
                            isAutoLinkingOlt = true
                            scope.launch {
                                val res = repository.autoLinkCustomers()
                                isAutoLinkingOlt = false
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "Queued auto_link_customers in olt_commands",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Auto-link failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onBlacklistLoopAlert = { alert ->
                        val busyKey = "blacklist_${alert.normalizedMac}"
                        if (busyKey !in busyOltCommandKeys) {
                            busyOltCommandKeys = busyOltCommandKeys + busyKey
                            scope.launch {
                                val res = repository.blacklistOnuMac(
                                    mac = alert.normalizedMac,
                                    olt = alert.olt,
                                    ponPort = alert.ponPort,
                                    onuId = alert.onuId,
                                    reason = alert.reason.ifBlank { "Loop detected" }
                                )
                                busyOltCommandKeys = busyOltCommandKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "Blacklisted looping MAC ${alert.normalizedMac}",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Blacklist failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onApproveUnauthOnu = { unauth ->
                        val busyKey = "approve_${unauth.uniqueKey}"
                        if (busyKey !in busyOltCommandKeys) {
                            busyOltCommandKeys = busyOltCommandKeys + busyKey
                            scope.launch {
                                val res = repository.approveUnauthOnu(unauth)
                                busyOltCommandKeys = busyOltCommandKeys - busyKey
                                res.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                            context,
                                            "Approve & Bind queued for ${if (unauth.hasValidMac) unauth.normalizedMac else unauth.serialNumber}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    onFailure = { err ->
                                        Toast.makeText(
                                            context,
                                            "Approve failed: ${err.localizedMessage ?: "Check connection"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                )
                            }
                        }
                    },
                    onTogglePonClick = { target ->
                        if (target.enable) {
                            val busyKey = "pon_${target.olt}_${target.ponPort}"
                            if (busyKey !in busyOltCommandKeys) {
                                busyOltCommandKeys = busyOltCommandKeys + busyKey
                                scope.launch {
                                    val res = repository.togglePonPort(
                                        olt = target.olt,
                                        ponPort = target.ponPort,
                                        enabled = true
                                    )
                                    busyOltCommandKeys = busyOltCommandKeys - busyKey
                                    res.fold(
                                        onSuccess = {
                                            Toast.makeText(
                                                context,
                                                "Enable PON queued for ${target.olt} • ${target.ponPort}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        },
                                        onFailure = { err ->
                                            Toast.makeText(
                                                context,
                                                "PON toggle failed: ${err.localizedMessage ?: "Check connection"}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    )
                                }
                            }
                        } else {
                            togglePonTarget = target
                        }
                    }
                )
            } else if (activeSection == "splitter_boxes") {
                splitterBoxesItems(
                    boxes = splitterBoxes,
                    allCustomers = customerEntries,
                    allOnus = oltOnuResponse?.data.orEmpty(),
                    searchQuery = splitterSearchQuery,
                    selectedFilter = splitterSelectedFilter,
                    isLoading = isLoadingSplitterBoxes,
                    expandedBoxIds = expandedSplitterBoxIds,
                    onSearchChange = { splitterSearchQuery = it },
                    onFilterChange = { splitterSelectedFilter = it },
                    onToggleExpand = { boxId ->
                        expandedSplitterBoxIds = if (boxId in expandedSplitterBoxIds) {
                            expandedSplitterBoxIds - boxId
                        } else {
                            expandedSplitterBoxIds + boxId
                        }
                    },
                    onAddBox = {
                        editingSplitterBox = null
                        splitterBoxFormError = null
                        showSplitterFormDialog = true
                    },
                    onEditBox = { box ->
                        editingSplitterBox = box
                        splitterBoxFormError = null
                        showSplitterFormDialog = true
                    },
                    onDeleteBox = { box, linked ->
                        deleteSplitterTarget = box to linked
                    },
                    onAssignCustomerToBox = { box ->
                        assignSplitterPortError = null
                        assignCustomerToBoxTarget = box
                    },
                    onEditCustomerPort = { cust ->
                        assignSplitterPortError = null
                        assignSplitterForCustomer = cust
                    },
                    onOpenCustomerProfile = { cust ->
                        selectedCustomerProfile = cust
                    },
                    onOpenFiberMap = {
                        showDpBoxFiberMap = true
                    }
                )
            } else {
            // Compact Payments Action Row (Create Extra Bill + Add UTR)
            item(key = "payments_action_row") {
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
                        Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(16.dp))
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
            item(key = "payments_search_bar") {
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

            // Prominent 6-Tab Live Highlighted Status Strip
            item(key = "five_tab_approval_strip") {
                PaymentApprovalStatusStrip(
                    selectedTab = selectedFilter,
                    paidCount = paidCount,
                    inProcessCount = inProcessCount,
                    notProcessedCount = notProcessedCount,
                    failedCount = failedCount,
                    unpaidCount = unpaidCount,
                    refundedCount = refundedCount,
                    onSelectTab = { selectedFilter = it }
                )
            }

            // Payment Mode Selection Chips
            item(key = "payments_mode_chips") {
                val modes = listOf("All Modes", "🧪 TEST ₹10", "PayU", "Razorpay", "Easebuzz", "Paytm", "Zaakpay", "UPI", "Cash", "PhonePe")
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(modes, key = { it }) { mode ->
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

            // Generated Bills History section (registered customers only; Edit, Regenerate New Bill & A4 PDF)
            generatedExtraBillsItems(
                bills = manualAndExtraBills,
                onEditBill = { bill ->
                    regenerateBillTarget = null
                    editingBillTarget = bill
                    showCustomBillDialog = true
                },
                onRegenerateBill = { bill ->
                    editingBillTarget = null
                    regenerateBillTarget = bill
                    showCustomBillDialog = true
                },
                onOpenPdf = { bill -> previewInvoiceItem = bill },
                onDeleteBill = { bill ->
                    deleteFeedTarget = DeleteFeedItemTarget(
                        collection = bill.collection,
                        docId = bill.id,
                        title = "Delete Generated Bill?",
                        subtitle = "${bill.customerName} • ₹${bill.amount.toInt()} (${bill.displayInvoiceNo})"
                    )
                },
                dailySummary = extraBillsDailySummary,
                selectedDateKey = hisabSelectedDateKey,
                onDateSelected = { hisabSelectedDateKey = it }
            )

            // Section Header
            item(key = "payments_live_feed_header") {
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
                item(key = "payments_empty_state") {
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
                                Icons.AutoMirrored.Filled.ReceiptLong,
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
                    val matchedCustomer = remember(item, customerLookup) {
                        customerLookup.findFor(item)
                    }
                    PaymentKycApprovalItemCard(
                        item = item,
                        matchedCustomer = matchedCustomer,
                        isBusy = item.id in busyApprovalIds,
                        onOpenInvoice = { previewInvoiceItem = item },
                        onQuickStatusUpdate = { status -> handleQuickStatusUpdate(item, status) },
                        onEditUtr = { editUtrTarget = item },
                        onToggleKyc = { verify -> handleToggleCustomerKyc(item, matchedCustomer, verify) },
                        onWhatsAppReceipt = { InvoicePdfHelper.sendWhatsAppReceipt(context, item) },
                        onDelete = {
                            deleteFeedTarget = DeleteFeedItemTarget(
                                collection = item.collection,
                                docId = item.id,
                                title = "Delete Live Feed Item?",
                                subtitle = "${item.customerName.ifBlank { "Customer" }} • ₹${item.amount.toInt()} (${item.displayInvoiceNo})"
                            )
                        }
                    )
                }
            }
            }
        }
        }
    }

    if (showCreateCustomerDialog) {
        CreateCustomerByAdminDialog(
            plans = availablePlans,
            splitterBoxes = splitterBoxes,
            allCustomers = customerEntries,
            isSaving = isCreatingCustomer,
            onDismiss = { if (!isCreatingCustomer) showCreateCustomerDialog = false },
            onSubmit = { name, uid, mobile, address, plan, mode, actDate, expDate, splitterBox, splitterPort ->
                isCreatingCustomer = true
                scope.launch {
                    val res = repository.createCustomerByAdmin(
                        customerName = name,
                        userId = uid,
                        mobile = mobile,
                        address = address,
                        plan = plan,
                        paymentMode = mode,
                        activationDateIso = actDate,
                        expiryDateIso = expDate,
                        splitterBox = splitterBox,
                        splitterPort = splitterPort
                    )
                    isCreatingCustomer = false
                    res.fold(
                        onSuccess = { savedTxn ->
                            showCreateCustomerDialog = false
                            previewInvoiceItem = savedTxn
                            Toast.makeText(
                                context,
                                "Customer ID created & counted in Collection! Opening A4 PDF receipt...",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                "Failed to create Customer ID: ${err.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
    }

    if (kycCaptureTargetEntry != null) {
        CustomerKycCaptureBottomSheet(
            entry = kycCaptureTargetEntry!!,
            repository = repository,
            onDismiss = { kycCaptureTargetEntry = null },
            onSaved = { kycCaptureTargetEntry = null }
        )
    }

    if (showAddEditCustomerDialog) {
        val currentEditEntry = editingCustomerTarget
        AddEditCustomerDialog(
            initialEntry = currentEditEntry,
            plans = availablePlans,
            splitterBoxes = splitterBoxes,
            allCustomers = customerEntries,
            isSaving = isSavingCustomerProfile,
            errorText = addEditCustomerError,
            onDismiss = {
                if (!isSavingCustomerProfile) {
                    showAddEditCustomerDialog = false
                    editingCustomerTarget = null
                    addEditCustomerError = null
                }
            },
            onSave = { name, uid, mobile, area, address, plan, expiryIso, status, mac, box, port, ulkaActive, ulkaSubId, ulkaMac, shareWa ->
                isSavingCustomerProfile = true
                addEditCustomerError = null
                scope.launch {
                    val res = repository.addOrUpdateCustomerProfile(
                        existingEntry = currentEditEntry,
                        customerName = name,
                        userId = uid,
                        mobile = mobile,
                        area = area,
                        address = address,
                        plan = plan,
                        expiryDateIso = expiryIso,
                        accountStatus = status,
                        onuMac = mac,
                        splitterBox = box,
                        splitterPort = port,
                        updateUlkaTv = true,
                        ulkaTvActive = ulkaActive,
                        ulkaSubscriberId = ulkaSubId,
                        ulkaBoxMac = ulkaMac
                    )
                    isSavingCustomerProfile = false
                    res.fold(
                        onSuccess = { docId ->
                            showAddEditCustomerDialog = false
                            editingCustomerTarget = null
                            Toast.makeText(
                                context,
                                if (currentEditEntry != null) {
                                    "Updated customer $name ($docId)"
                                } else {
                                    "Added customer $name ($docId)"
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                            if (shareWa) {
                                UlkaTvHelper.shareDetailsOnWhatsApp(
                                    context = context,
                                    customerName = name,
                                    mobile = mobile,
                                    userId = uid.ifBlank { docId },
                                    isActive = ulkaActive,
                                    subscriberId = ulkaSubId,
                                    boxMac = ulkaMac
                                )
                            }
                        },
                        onFailure = { err ->
                            addEditCustomerError = err.localizedMessage ?: "Failed to save customer profile."
                        }
                    )
                }
            }
        )
    }

    if (showSplitterFormDialog) {
        CreateEditSplitterBoxDialog(
            initialBox = editingSplitterBox,
            isSaving = isSavingSplitterBox,
            errorText = splitterBoxFormError,
            onDismiss = {
                if (!isSavingSplitterBox) {
                    showSplitterFormDialog = false
                    editingSplitterBox = null
                    splitterBoxFormError = null
                }
            },
            onSave = { box ->
                isSavingSplitterBox = true
                splitterBoxFormError = null
                scope.launch {
                    val res = repository.saveSplitterBox(box)
                    isSavingSplitterBox = false
                    res.fold(
                        onSuccess = { savedId ->
                            showSplitterFormDialog = false
                            editingSplitterBox = null
                            expandedSplitterBoxIds = expandedSplitterBoxIds + savedId
                            Toast.makeText(
                                context,
                                "Saved ${box.displayCode} (${box.displayRatio})",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            splitterBoxFormError = err.localizedMessage ?: "Failed to save splitter box."
                        }
                    )
                }
            }
        )
    }

    if (assignSplitterForCustomer != null) {
        val targetCust = assignSplitterForCustomer!!
        AssignSplitterPortDialog(
            customer = targetCust,
            splitterBoxes = splitterBoxes,
            allCustomers = customerEntries,
            isSaving = isAssigningSplitterPort,
            errorText = assignSplitterPortError,
            onDismiss = {
                if (!isAssigningSplitterPort) {
                    assignSplitterForCustomer = null
                    assignSplitterPortError = null
                }
            },
            onSave = { box, port ->
                isAssigningSplitterPort = true
                assignSplitterPortError = null
                scope.launch {
                    val res = repository.assignCustomerToSplitter(targetCust, box, port)
                    isAssigningSplitterPort = false
                    res.fold(
                        onSuccess = {
                            assignSplitterForCustomer = null
                            Toast.makeText(
                                context,
                                if (box != null) {
                                    "Assigned ${targetCust.name} to ${box.displayCode}${if (port > 0) " • P$port" else ""}"
                                } else {
                                    "Removed splitter mapping for ${targetCust.name}"
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            assignSplitterPortError = err.localizedMessage ?: "Failed to update port mapping."
                        }
                    )
                }
            }
        )
    }

    DashboardScreenRootContent(
        showGenieWebPanel = showGenieWebPanel,
        onDismissGenieWebPanel = { showGenieWebPanel = false }
    )

    if (assignCustomerToBoxTarget != null) {
        val box = assignCustomerToBoxTarget!!
        AssignCustomerToBoxDialog(
            box = box,
            allCustomers = customerEntries,
            isSaving = isAssigningSplitterPort,
            errorText = assignSplitterPortError,
            onDismiss = {
                if (!isAssigningSplitterPort) {
                    assignCustomerToBoxTarget = null
                    assignSplitterPortError = null
                }
            },
            onAssign = { customer, port ->
                isAssigningSplitterPort = true
                assignSplitterPortError = null
                scope.launch {
                    val res = repository.assignCustomerToSplitter(customer, box, port)
                    isAssigningSplitterPort = false
                    res.fold(
                        onSuccess = {
                            assignCustomerToBoxTarget = null
                            expandedSplitterBoxIds = expandedSplitterBoxIds + box.id
                            Toast.makeText(
                                context,
                                "Mapped ${customer.name} to ${box.displayCode} • P$port",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            assignSplitterPortError = err.localizedMessage ?: "Failed to assign customer."
                        }
                    )
                }
            }
        )
    }

    if (deleteSplitterTarget != null) {
        val (box, linked) = deleteSplitterTarget!!
        AlertDialog(
            onDismissRequest = { if (!isDeletingSplitterBox) deleteSplitterTarget = null },
            title = {
                Text(
                    text = "Delete ${box.displayCode}?",
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.error
                )
            },
            text = {
                Text(
                    text = if (linked.isNotEmpty()) {
                        "This deletes ${box.displayCode} from splitter_boxes and clears the splitter port mapping on ${linked.size} linked customer(s)."
                    } else {
                        "This permanently deletes ${box.displayCode} (${box.parentPortLabel}) from Firestore."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    enabled = !isDeletingSplitterBox,
                    onClick = {
                        isDeletingSplitterBox = true
                        scope.launch {
                            val res = repository.deleteSplitterBox(box, linked)
                            isDeletingSplitterBox = false
                            res.fold(
                                onSuccess = {
                                    deleteSplitterTarget = null
                                    Toast.makeText(context, "Deleted ${box.displayCode}", Toast.LENGTH_SHORT).show()
                                },
                                onFailure = { err ->
                                    Toast.makeText(
                                        context,
                                        "Delete failed: ${err.localizedMessage ?: "Check connection"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(if (isDeletingSplitterBox) "Deleting..." else "Delete Box", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeletingSplitterBox,
                    onClick = { deleteSplitterTarget = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showCustomBillDialog) {
        val currentEditTarget = editingBillTarget
        CreateCustomBillDialog(
            customerEntries = customerEntries,
            existingTransactions = transactions,
            plans = availablePlans,
            editingBill = currentEditTarget,
            regenerateSourceBill = regenerateBillTarget,
            billHistory = registeredBillHistory,
            isSaving = isSavingExtraBill,
            onDismiss = {
                if (!isSavingExtraBill) {
                    showCustomBillDialog = false
                    editingBillTarget = null
                    regenerateBillTarget = null
                }
            },
            onCreateBill = { billData ->
                isSavingExtraBill = true
                scope.launch {
                    val res = if (currentEditTarget != null) {
                        repository.updateExtraOrCustomBill(billData)
                    } else {
                        repository.createExtraBill(billData)
                    }
                    isSavingExtraBill = false
                    res.fold(
                        onSuccess = { savedBill ->
                            showCustomBillDialog = false
                            editingBillTarget = null
                            regenerateBillTarget = null
                            previewInvoiceItem = savedBill
                            Toast.makeText(
                                context,
                                if (currentEditTarget != null) {
                                    "Invoice updated in Firestore! Regenerating A4 PDF receipt..."
                                } else {
                                    "New invoice ${savedBill.displayInvoiceNo} saved (excluded from Collections). Opening A4 PDF..."
                                },
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                if (currentEditTarget != null) {
                                    "Failed to update invoice: ${err.message}"
                                } else {
                                    "Failed to create invoice: ${err.message}"
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
    }

    if (ontProvisioningTarget != null) {
        val currentTarget = ontProvisioningTarget!!
        val liveEntry = remember(customerEntries, currentTarget.collection, currentTarget.id) {
            customerEntries.firstOrNull {
                it.collection == currentTarget.collection && it.id == currentTarget.id
            } ?: currentTarget
        }
        OntProvisioningDialog(
            entry = liveEntry,
            repository = repository,
            onDismiss = { ontProvisioningTarget = null }
        )
    }

    if (showDpBoxFiberMap) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showDpBoxFiberMap = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            DpBoxFiberMapScreen(
                boxes = splitterBoxes,
                allCustomers = customerEntries,
                allOnus = oltOnuResponse?.data.orEmpty(),
                onBack = { showDpBoxFiberMap = false },
                onHome = {
                    showDpBoxFiberMap = false
                    activeSection = "home"
                },
                onOpenBoxList = { boxId ->
                    showDpBoxFiberMap = false
                    expandedSplitterBoxIds = expandedSplitterBoxIds + boxId
                    activeSection = "splitter_boxes"
                }
            )
        }
    }

    if (deleteLeadTarget != null) {
        val target = deleteLeadTarget!!
        AlertDialog(
            onDismissRequest = { if (!isDeletingLead) deleteLeadTarget = null },
            title = {
                Text(
                    text = "Delete Lead?",
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.error
                )
            },
            text = {
                Text(
                    text = "Permanently delete lead \"${target.name}\" (${target.mobile.ifBlank { target.id }}) from Firestore (${target.collection})? This cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    enabled = !isDeletingLead,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_delete_lead_button"),
                    onClick = {
                        isDeletingLead = true
                        scope.launch {
                            val res = repository.deleteLead(
                                docId = target.id,
                                collection = target.collection
                            )
                            isDeletingLead = false
                            res.fold(
                                onSuccess = {
                                    deleteLeadTarget = null
                                    customerEntries = customerEntries.filterNot {
                                        it.collection == target.collection && it.id == target.id
                                    }
                                    Toast.makeText(
                                        context,
                                        "Lead permanently deleted from Firestore.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onFailure = { err ->
                                    Toast.makeText(
                                        context,
                                        "Failed to delete lead: ${err.message}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    }
                ) {
                    if (isDeletingLead) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Deleting...")
                    } else {
                        Text("Delete Permanently", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeletingLead,
                    onClick = { deleteLeadTarget = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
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
            downloadSpeedText = downloadSpeedText,
            downloadedApkFile = downloadedApkFile,
            needsInstallPermissionHint = needsInstallPermissionHint,
            errorText = updateErrorText,
            onDownloadClick = {
                isDownloadingUpdate = true
                updateErrorText = null
                downloadedApkFile = null
                needsInstallPermissionHint = false
                downloadProgress = 0
                downloadStatusText = "Starting 4-thread turbo..."
                downloadSpeedText = ""
                scope.launch {
                    val result = InAppUpdater.downloadUpdateApk(
                        context = context,
                        updateInfo = info,
                        onProgress = { snap ->
                            downloadProgress = snap.progressPercent
                            downloadStatusText = snap.formattedStatusLine
                            downloadSpeedText = snap.formattedSpeedText
                        }
                    )
                    isDownloadingUpdate = false
                    result.fold(
                        onSuccess = { apkFile ->
                            if (InAppUpdater.isApkReadyToInstall(apkFile)) {
                                downloadProgress = 100
                                downloadedApkFile = apkFile
                                updateErrorText = null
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
                                        if (!InAppUpdater.isApkReadyToInstall(apkFile)) {
                                            downloadedApkFile = null
                                            downloadProgress = 0
                                        }
                                        updateErrorText = err.message ?: "Installer could not start. Please retry."
                                    }
                                )
                            } else {
                                runCatching { if (apkFile.exists()) apkFile.delete() }
                                downloadedApkFile = null
                                downloadProgress = 0
                                updateErrorText = "Downloaded update file is incomplete or invalid (expected a valid APK > 1 MB). Please tap Retry Download & Install."
                            }
                        },
                        onFailure = { err ->
                            downloadedApkFile = null
                            downloadProgress = 0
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
                        if (!InAppUpdater.isApkReadyToInstall(apkFile)) {
                            downloadedApkFile = null
                            downloadProgress = 0
                        }
                        updateErrorText = err.message ?: "Unable to launch package installer. Please retry."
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

    if (showDeleteAllCustomersDialog) {
        ResetAllDataConfirmDialog(
            repository = repository,
            title = "🗑️ Clear All Data (Reset to 0)?",
            confirmButtonText = "Confirm & Reset to 0",
            onDismiss = { showDeleteAllCustomersDialog = false },
            onResetSuccess = { summary ->
                clearLocalDataAfterReset()
                showDeleteAllCustomersDialog = false
                Toast.makeText(
                    context,
                    "Cleared ${summary.totalDeleted} documents. Customers, payments, logs, complaints & test history reset to 0.",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    approveReferralTarget?.let { targetRef ->
        val isBusy = targetRef.id in busyReferralIds
        ApproveReferralRewardDialog(
            referral = targetRef,
            isProcessing = isBusy,
            onDismiss = { if (!isBusy) approveReferralTarget = null },
            onConfirm = { applyBonus, note ->
                if (targetRef.id in busyReferralIds) return@ApproveReferralRewardDialog
                busyReferralIds = busyReferralIds + targetRef.id
                scope.launch {
                    val res = repository.approveReferralReward(
                        referral = targetRef,
                        applyBonusDaysToCustomer = applyBonus,
                        note = note
                    )
                    busyReferralIds = busyReferralIds - targetRef.id
                    approveReferralTarget = null
                    res.fold(
                        onSuccess = { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                "Approval failed: ${err.message ?: "Check connection"}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
    }

    rejectReferralTarget?.let { targetRef ->
        val isBusy = targetRef.id in busyReferralIds
        RejectReferralRewardDialog(
            referral = targetRef,
            isProcessing = isBusy,
            onDismiss = { if (!isBusy) rejectReferralTarget = null },
            onConfirm = { reason ->
                if (targetRef.id in busyReferralIds) return@RejectReferralRewardDialog
                busyReferralIds = busyReferralIds + targetRef.id
                scope.launch {
                    val res = repository.rejectReferralReward(
                        referralId = targetRef.id,
                        reason = reason
                    )
                    busyReferralIds = busyReferralIds - targetRef.id
                    rejectReferralTarget = null
                    res.fold(
                        onSuccess = {
                            Toast.makeText(context, "Referral rejected.", Toast.LENGTH_SHORT).show()
                        },
                        onFailure = { err ->
                            Toast.makeText(
                                context,
                                "Reject failed: ${err.message ?: "Check connection"}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    )
                }
            }
        )
    }

    linkMacTargetOnu?.let { targetOnu ->
        val registeredCustomers = remember(customerEntries) {
            customerEntries.filter { it.collection == "customers" }
        }
        LinkCustomerMacDialog(
            onu = targetOnu,
            registeredCustomers = registeredCustomers,
            isSaving = isSavingOnuMac,
            errorText = linkMacError,
            onDismiss = {
                if (!isSavingOnuMac) {
                    linkMacTargetOnu = null
                    linkMacError = null
                }
            },
            onConfirmLink = { customer ->
                if (!isSavingOnuMac) {
                    isSavingOnuMac = true
                    linkMacError = null
                    scope.launch {
                        val res = repository.linkOnuMacToCustomer(
                            customer = customer,
                            mac = targetOnu.mac,
                            onu = targetOnu
                        )
                        isSavingOnuMac = false
                        res.fold(
                            onSuccess = {
                                linkMacTargetOnu = null
                                Toast.makeText(
                                    context,
                                    "✅ Linked ${targetOnu.mac} to ${customer.name} (onuMac saved)!",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onFailure = { err ->
                                linkMacError = err.localizedMessage ?: "Failed to save onuMac in Firestore."
                            }
                        )
                    }
                }
            }
        )
    }

    editDescTargetOnu?.let { targetOnu ->
        EditOnuDescriptionDialog(
            onu = targetOnu,
            isSaving = isSavingOnuDesc,
            errorText = editDescError,
            onDismiss = {
                if (!isSavingOnuDesc) {
                    editDescTargetOnu = null
                    editDescError = null
                }
            },
            onConfirmSave = { newDesc ->
                if (!isSavingOnuDesc) {
                    isSavingOnuDesc = true
                    editDescError = null
                    scope.launch {
                        val res = repository.editOnuDescription(targetOnu, newDesc)
                        isSavingOnuDesc = false
                        res.fold(
                            onSuccess = {
                                editDescTargetOnu = null
                                Toast.makeText(
                                    context,
                                    "✏️ Queued description update: \"$newDesc\"",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onFailure = { err ->
                                editDescError = err.localizedMessage ?: "Failed to queue edit_description command."
                            }
                        )
                    }
                }
            }
        )
    }

    unbindTargetOnu?.let { targetOnu ->
        ConfirmUnbindOnuDialog(
            onu = targetOnu,
            isSubmitting = isUnbindingOnu,
            onDismiss = { if (!isUnbindingOnu) unbindTargetOnu = null },
            onConfirm = {
                if (!isUnbindingOnu) {
                    val busyKey = "unbind_${targetOnu.uniqueKey}"
                    isUnbindingOnu = true
                    busyOltCommandKeys = busyOltCommandKeys + busyKey
                    scope.launch {
                        val res = repository.deleteOnu(targetOnu)
                        isUnbindingOnu = false
                        busyOltCommandKeys = busyOltCommandKeys - busyKey
                        res.fold(
                            onSuccess = {
                                unbindTargetOnu = null
                                Toast.makeText(
                                    context,
                                    "🗑️ Unbind ONU (delete_onu) queued for ${targetOnu.normalizedMac}",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(
                                    context,
                                    "Unbind failed: ${err.localizedMessage ?: "Check connection"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        )
                    }
                }
            }
        )
    }

    togglePonTarget?.let { target ->
        ConfirmTogglePonDialog(
            target = target,
            isSubmitting = isTogglingPon,
            onDismiss = { if (!isTogglingPon) togglePonTarget = null },
            onConfirm = {
                if (!isTogglingPon) {
                    val busyKey = "pon_${target.olt}_${target.ponPort}"
                    isTogglingPon = true
                    busyOltCommandKeys = busyOltCommandKeys + busyKey
                    scope.launch {
                        val res = repository.togglePonPort(
                            olt = target.olt,
                            ponPort = target.ponPort,
                            enabled = target.enable
                        )
                        isTogglingPon = false
                        busyOltCommandKeys = busyOltCommandKeys - busyKey
                        res.fold(
                            onSuccess = {
                                togglePonTarget = null
                                Toast.makeText(
                                    context,
                                    "⚡ ${if (target.enable) "Enable" else "Disable"} PON queued for ${target.olt} • ${target.ponPort}",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(
                                    context,
                                    "PON toggle failed: ${err.localizedMessage ?: "Check connection"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        )
                    }
                }
            }
        )
    }

    if (showConfigurePppoeGenie) {
        val registeredCustomers = remember(customerEntries) {
            customerEntries.filter { it.collection == "customers" }
        }
        ConfigurePppoeGenieDialog(
            initialDevice = configPppoeInitialDevice,
            initialCustomer = configPppoeInitialCustomer,
            connectedRouters = genieAcsSnapshot?.devices.orEmpty(),
            registeredCustomers = registeredCustomers,
            oltOnus = oltOnuResponse?.data.orEmpty(),
            isSaving = isSavingGeniePppoe,
            errorText = configPppoeGenieError,
            onDismiss = {
                if (!isSavingGeniePppoe) {
                    showConfigurePppoeGenie = false
                    configPppoeInitialDevice = null
                    configPppoeInitialCustomer = null
                    configPppoeGenieError = null
                }
            },
            onSubmit = { deviceId, ontSerial, customerName, userId, customerDocId, pppoeUsername, pppoePassword, pppoeServiceName, matchedOnu ->
                if (!isSavingGeniePppoe) {
                    isSavingGeniePppoe = true
                    configPppoeGenieError = null
                    scope.launch {
                        val res = repository.provisionGenieAcsWan(
                            deviceId = deviceId,
                            ontSerial = ontSerial,
                            customerName = customerName,
                            userId = userId,
                            customerDocId = customerDocId,
                            pppoeUsername = pppoeUsername,
                            pppoePassword = pppoePassword,
                            pppoeServiceName = pppoeServiceName,
                            matchedOnu = matchedOnu
                        )
                        isSavingGeniePppoe = false
                        res.fold(
                            onSuccess = {
                                showConfigurePppoeGenie = false
                                configPppoeInitialDevice = null
                                configPppoeInitialCustomer = null
                                val matchNote = matchedOnu?.let { " + ${it.olt} ${it.onuId}" }.orEmpty()
                                Toast.makeText(
                                    context,
                                    "⚙️ Queued provision_wan for $ontSerial$matchNote",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onFailure = { err ->
                                configPppoeGenieError = err.localizedMessage ?: "Failed to queue provision_wan."
                            }
                        )
                    }
                }
            }
        )
    }

    changeWifiTargetDevice?.let { targetDevice ->
        ChangeWifiGenieDialog(
            device = targetDevice,
            isSaving = isSavingGenieWifi,
            errorText = changeWifiGenieError,
            onDismiss = {
                if (!isSavingGenieWifi) {
                    changeWifiTargetDevice = null
                    changeWifiGenieError = null
                }
            },
            onConfirm = { newSsid, newPassword ->
                if (!isSavingGenieWifi) {
                    isSavingGenieWifi = true
                    changeWifiGenieError = null
                    scope.launch {
                        val res = repository.updateGenieAcsWifi(targetDevice, newSsid, newPassword)
                        isSavingGenieWifi = false
                        res.fold(
                            onSuccess = {
                                changeWifiTargetDevice = null
                                Toast.makeText(
                                    context,
                                    "📶 Queued update_wifi ($newSsid) for ${targetDevice.displaySerial}",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onFailure = { err ->
                                changeWifiGenieError = err.localizedMessage ?: "Failed to queue Wi-Fi update."
                            }
                        )
                    }
                }
            }
        )
    }

    rebootRouterTargetDevice?.let { targetDevice ->
        ConfirmRebootRouterDialog(
            device = targetDevice,
            isSubmitting = isRebootingGenieRouter,
            onDismiss = { if (!isRebootingGenieRouter) rebootRouterTargetDevice = null },
            onConfirm = {
                if (!isRebootingGenieRouter) {
                    val busyKey = "reboot_${targetDevice.uniqueKey}"
                    isRebootingGenieRouter = true
                    busyGenieDeviceKeys = busyGenieDeviceKeys + busyKey
                    scope.launch {
                        val res = repository.rebootGenieAcsRouter(targetDevice)
                        isRebootingGenieRouter = false
                        busyGenieDeviceKeys = busyGenieDeviceKeys - busyKey
                        res.fold(
                            onSuccess = {
                                rebootRouterTargetDevice = null
                                Toast.makeText(
                                    context,
                                    "🔄 Queued reboot_router for ${targetDevice.displaySerial}",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            onFailure = { err ->
                                Toast.makeText(
                                    context,
                                    "Reboot router failed: ${err.localizedMessage ?: "Check connection"}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        )
                    }
                }
            }
        )
    }

    aiCopilotTarget?.let { target ->
        AiNetworkCopilotDialog(
            target = target,
            repository = repository,
            initialGamingEnabled = aiCopilotInitialGaming,
            onGamingModeToggled = { enabled ->
                target.router?.uniqueKey?.let { key ->
                    gamingModeOverrides = gamingModeOverrides + (key to enabled)
                }
            },
            onDismiss = { aiCopilotTarget = null }
        )
    }

    deleteFeedTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isDeletingFeedItem) deleteFeedTarget = null },
            title = {
                Text(
                    text = target.title,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.error
                )
            },
            text = {
                Text(
                    text = "Permanently delete \"${target.subtitle}\" from Firestore (${target.collection})? Deleted items will never reappear on refresh or restart.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    enabled = !isDeletingFeedItem,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("confirm_delete_feed_item_button"),
                    onClick = {
                        isDeletingFeedItem = true
                        scope.launch {
                            val res = repository.deleteFeedItemPermanently(
                                collection = target.collection,
                                docId = target.docId
                            )
                            isDeletingFeedItem = false
                            res.fold(
                                onSuccess = {
                                    transactions = transactions.filterNot {
                                        it.collection == target.collection && it.id == target.docId
                                    }
                                    extraBills = extraBills.filterNot {
                                        it.collection == target.collection && it.id == target.docId
                                    }
                                    serviceRequests = serviceRequests.filterNot {
                                        target.collection == "service_requests" && it.id == target.docId
                                    }
                                    customerActivities = customerActivities.filterNot {
                                        target.collection == "customer_activities" && it.id == target.docId
                                    }
                                    customerLogs = customerLogs.filterNot {
                                        target.collection == "customer_logs" && it.id == target.docId
                                    }
                                    referralRewards = referralRewards.filterNot {
                                        target.collection == "referrals" && it.id == target.docId
                                    }
                                    notices = notices.filterNot {
                                        target.collection == "notices" && it.id == target.docId
                                    }
                                    if (activePaymentSuccessAlert?.let {
                                            it.collection == target.collection && it.id == target.docId
                                        } == true
                                    ) {
                                        activePaymentSuccessAlert = null
                                    }
                                    deleteFeedTarget = null
                                    Toast.makeText(
                                        context,
                                        "Deleted permanently. It will not reappear.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onFailure = { err ->
                                    Toast.makeText(
                                        context,
                                        "Delete failed: ${err.localizedMessage ?: "Check connection"}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            )
                        }
                    }
                ) {
                    if (isDeletingFeedItem) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Deleting...")
                    } else {
                        Text("Delete Permanently", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeletingFeedItem,
                    onClick = { deleteFeedTarget = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

private data class DeleteFeedItemTarget(
    val collection: String,
    val docId: String,
    val title: String,
    val subtitle: String
)

@Composable
fun DashboardScreenRootContent(
    showGenieWebPanel: Boolean,
    onDismissGenieWebPanel: () -> Unit
) {
    if (showGenieWebPanel) {
        GenieAcsWebPanelDialog(onDismiss = onDismissGenieWebPanel)
    }
}

