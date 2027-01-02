package com.oneclick.adminsync.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.oneclick.adminsync.data.model.BilingualNotice
import com.oneclick.adminsync.data.model.BroadbandPlanCatalog
import com.oneclick.adminsync.data.model.BroadbandPlanOption
import com.oneclick.adminsync.data.model.CustomerActivityItem
import com.oneclick.adminsync.data.model.CustomerDocumentItem
import com.oneclick.adminsync.data.model.CustomerLogItem
import com.oneclick.adminsync.data.model.GatewayModesState
import com.oneclick.adminsync.data.model.NoticeConstants
import com.oneclick.adminsync.data.model.NoticeType
import com.oneclick.adminsync.data.model.GenieAcsConnectedDevice
import com.oneclick.adminsync.data.model.GenieAcsDevice
import com.oneclick.adminsync.data.model.GenieAcsDevicesSnapshot
import com.oneclick.adminsync.data.model.OltAlarmItem
import com.oneclick.adminsync.data.model.OltDeviceStatus
import com.oneclick.adminsync.data.model.OltLoopAlert
import com.oneclick.adminsync.data.model.OltOnuItem
import com.oneclick.adminsync.data.model.OltOnuResponse
import com.oneclick.adminsync.data.model.OltOutageAlertsSnapshot
import com.oneclick.adminsync.data.model.OltOutageItem
import com.oneclick.adminsync.data.model.OltPortStatusItem
import com.oneclick.adminsync.data.model.OltStatusSnapshot
import com.oneclick.adminsync.data.model.OltUnauthOnuItem
import com.oneclick.adminsync.data.model.OltWeakSignalItem
import com.oneclick.adminsync.data.model.PaymentGatewayKey
import com.oneclick.adminsync.data.model.PaymentGatewaysConfig
import com.oneclick.adminsync.data.model.PaymentModeKey
import com.oneclick.adminsync.data.model.PromoBannerConfig
import com.oneclick.adminsync.data.model.PublishNoticeResult
import com.oneclick.adminsync.data.model.ReferralRewardItem
import com.oneclick.adminsync.data.model.ServiceRequestItem
import com.oneclick.adminsync.data.model.SplitterBox
import com.oneclick.adminsync.data.model.CctvCameraItem
import com.oneclick.adminsync.data.model.TEST_PAYMENT_TTL_MS
import com.oneclick.adminsync.data.model.TransactionItem
import com.oneclick.adminsync.data.model.UnifiedCustomerEntry
import com.oneclick.adminsync.auth.FirebasePhoneOtpHelper
import com.oneclick.adminsync.pdf.ParsedCustomerRow
import com.oneclick.adminsync.pdf.PdfCustomerListParser
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.UUID
import com.oneclick.adminsync.auth.PasswordPolicy
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.oneclick.adminsync.AdminSyncApplication
import com.oneclick.adminsync.notifications.AlertStateStore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

data class RealtimeCollectionUpdate<T>(
    val items: List<T>,
    val newlyAdded: List<T>
)

class OneClickRepository(context: Context) {
    private val appContext = context.applicationContext

    // Strictly connect to the (default) Firestore database of project oneclick-internet with memory-only cache
    private val db: FirebaseFirestore = run {
        AdminSyncApplication.configureRealtimeFirestore()
        FirebaseFirestore.getInstance()
    }

    private val receiptAlertScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val firestoreIoExecutor: Executor = Dispatchers.IO.asExecutor()
    private val expiredDeleteLock = Any()
    private val inFlightExpiredDeleteKeys = mutableSetOf<String>()

    private val collections = listOf("payments", "bookings", "renewals", "tickets", "support_tickets", "iptv_activations")

    companion object {
        const val REALTIME_QUERY_LIMIT = 500L
    }

    private fun deleteExpiredTestDocsInBackground(collection: String, docIds: List<String>) {
        if (docIds.isEmpty()) return
        val pendingIds = synchronized(expiredDeleteLock) {
            docIds.distinct().filter { id ->
                id.isNotBlank() && inFlightExpiredDeleteKeys.add("$collection/$id")
            }
        }
        if (pendingIds.isEmpty()) return
        receiptAlertScope.launch {
            try {
                pendingIds.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { docId ->
                        batch.delete(db.collection(collection).document(docId))
                    }
                    batch.commit().await()
                }
                Log.i("OneClickRepo", "Auto-deleted ${pendingIds.size} expired 12h test doc(s) from $collection")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("OneClickRepo", "Background cleanup failed for $collection: ${e.message}")
            } finally {
                synchronized(expiredDeleteLock) {
                    pendingIds.forEach { id -> inFlightExpiredDeleteKeys.remove("$collection/$id") }
                }
            }
        }
    }

    private fun isRawDocExpiredTest(data: Map<String, Any?>, nowMs: Long): Boolean {
        val trackIdVal = extractString(data, "trackId", "trackingId", "udf5")
        val userIdVal = extractString(data, "userId", "customerId", "uid", "accountId")
        val catVal = extractString(data, "billCategory", "category", "itemType", "intent", "intentLabel")
        val invVal = extractString(data, "invoiceNo", "receiptNo", "billNo")
        val typedVal = extractString(data, "typedText", "details", "message")
        val isTestDoc = (data["isTestPayment"] as? Boolean) == true ||
            (data["isTest"] as? Boolean) == true ||
            userIdVal.equals("roshandemo", ignoreCase = true) ||
            trackIdVal.startsWith("TEST/", ignoreCase = true) ||
            invVal.startsWith("OCF-TEST-", ignoreCase = true) ||
            catVal.contains("test", ignoreCase = true) ||
            typedVal.contains("Gateway Test", ignoreCase = true)
        if (!isTestDoc) return false

        val expiresAtMs = extractMillis(data["expiresAt"] ?: data["expiresAtMs"])
        if (expiresAtMs > 0L && nowMs >= expiresAtMs) return true
        val createdAtMs = extractMillis(data["createdAtMs"] ?: data["createdAt"] ?: data["timestamp"])
        return createdAtMs > 0L && (nowMs - createdAtMs) >= TEST_PAYMENT_TTL_MS
    }

    /**
     * Sweeps (default) Firestore DB `payments` and `customer_logs` and batch-deletes
     * any ₹10 Gateway Test document older than 12 hours (or past `expiresAt`).
     * Never deletes real customer payments (`NEW/...` or `RENEW/...`).
     */
    suspend fun purgeExpiredTestRecords(): Int = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        var deletedCount = 0
        for (collection in listOf("payments", "customer_logs")) {
            try {
                val colRef = db.collection(collection)
                val expiredRefs = LinkedHashMap<String, com.google.firebase.firestore.DocumentReference>()

                suspend fun collectFromQuery(query: Query) {
                    val snap = runCatching { query.get().await() }.getOrNull() ?: return
                    snap.documents.forEach { doc ->
                        val data = doc.data ?: return@forEach
                        if (isRawDocExpiredTest(data, nowMs)) {
                            expiredRefs[doc.id] = doc.reference
                        }
                    }
                }

                collectFromQuery(colRef.whereEqualTo("isTestPayment", true).limit(200))
                collectFromQuery(colRef.whereEqualTo("isTest", true).limit(200))
                collectFromQuery(colRef.whereEqualTo("userId", "roshandemo").limit(200))
                collectFromQuery(colRef.limit(150))

                if (expiredRefs.isNotEmpty()) {
                    val refsList = expiredRefs.values.toList()
                    refsList.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { ref -> batch.delete(ref) }
                        batch.commit().await()
                        deletedCount += chunk.size
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("OneClickRepo", "Periodic 12h test purge failed for $collection: ${e.message}")
            }
        }
        if (deletedCount > 0) {
            Log.i("OneClickRepo", "Purged $deletedCount expired 12h test record(s) from Firestore")
        }
        deletedCount
    }

    private fun attachDescLimitedListener(
        collection: String,
        orderFields: List<String>,
        limitCount: Long = REALTIME_QUERY_LIMIT,
        onSnapshot: (QuerySnapshot) -> Unit
    ): () -> Unit {
        val lock = Any()
        var activeReg: ListenerRegistration? = null
        var disposed = false
        var verifiedNonEmptyCollection = false

        fun attachStage(stageIndex: Int) {
            synchronized(lock) {
                if (disposed) return
                activeReg?.remove()
                val baseRef = db.collection(collection)
                val query: Query = if (stageIndex < orderFields.size) {
                    baseRef.orderBy(orderFields[stageIndex], Query.Direction.DESCENDING).limit(limitCount)
                } else {
                    baseRef.limit(limitCount)
                }
                activeReg = query.addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        Log.w("OneClickRepo", "Listener stage $stageIndex failed for $collection: ${error.message}")
                        if (stageIndex < orderFields.size) {
                            attachStage(stageIndex + 1)
                        }
                        return@addSnapshotListener
                    }
                    if (snapshot == null) return@addSnapshotListener
                    if (snapshot.isEmpty && stageIndex < orderFields.size && !verifiedNonEmptyCollection) {
                        verifiedNonEmptyCollection = true
                        baseRef.limit(1).get().addOnSuccessListener(firestoreIoExecutor) { probe ->
                            if (!probe.isEmpty) {
                                attachStage(stageIndex + 1)
                            } else {
                                onSnapshot(snapshot)
                            }
                        }.addOnFailureListener(firestoreIoExecutor) {
                            onSnapshot(snapshot)
                        }
                        return@addSnapshotListener
                    }
                    onSnapshot(snapshot)
                }
            }
        }

        attachStage(0)
        return {
            synchronized(lock) {
                disposed = true
                activeReg?.remove()
                activeReg = null
            }
        }
    }

    fun observeAllTransactions(): Flow<List<TransactionItem>> = callbackFlow {
        val stateLock = Any()
        val listMap = mutableMapOf<String, MutableMap<String, TransactionItem>>()
        collections.forEach { col -> listMap[col] = mutableMapOf() }

        val cleanups = collections.map { col ->
            val orderFields = when (col) {
                "payments" -> listOf("createdAt", "timestamp", "updatedAt")
                else -> listOf("createdAt", "timestamp")
            }
            attachDescLimitedListener(
                collection = col,
                orderFields = orderFields,
                limitCount = REALTIME_QUERY_LIMIT
            ) { snapshot ->
                val nowMs = System.currentTimeMillis()
                val expiredPaymentIds = mutableListOf<String>()
                val colMap = mutableMapOf<String, TransactionItem>()
                snapshot.documents.forEach { doc ->
                    if (AlertStateStore.isDeleted(appContext, col, doc.id)) return@forEach
                    val item = mapDocumentToTransaction(doc, col)
                    if (item != null && !item.deletedByAdmin) {
                        if (col == "payments" && item.isExpiredTestPayment(nowMs)) {
                            expiredPaymentIds.add(doc.id)
                        } else {
                            colMap[doc.id] = item
                        }
                    }
                }
                if (col == "payments" && expiredPaymentIds.isNotEmpty()) {
                    deleteExpiredTestDocsInBackground("payments", expiredPaymentIds)
                }
                val combined = synchronized(stateLock) {
                    listMap[col] = colMap
                    val merged = mutableListOf<TransactionItem>()
                    collections.forEach { c ->
                        merged.addAll(listMap[c]?.values ?: emptyList())
                    }
                    merged.sortWith(
                        compareByDescending<TransactionItem> { it.timestamp.seconds }
                            .thenByDescending { it.timestamp.nanoseconds }
                    )
                    merged
                }
                trySend(combined)
            }
        }

        awaitClose {
            cleanups.forEach { it() }
        }
    }

    fun observeServiceRequests(): Flow<RealtimeCollectionUpdate<ServiceRequestItem>> = callbackFlow {
        var initialized = false
        val cleanup = attachDescLimitedListener(
            collection = "service_requests",
            orderFields = listOf("createdAt", "timestamp", "requestedAt"),
            limitCount = REALTIME_QUERY_LIMIT
        ) { snapshot ->
            val newlyAdded = mutableListOf<ServiceRequestItem>()
            if (initialized) {
                snapshot.documentChanges.forEach { change ->
                    if (change.type == DocumentChange.Type.ADDED) {
                        mapDocumentToServiceRequest(change.document)?.let { item ->
                            if (!item.deletedByAdmin &&
                                !item.adminSeen &&
                                !AlertStateStore.isDeleted(appContext, "service_requests", item.id) &&
                                !AlertStateStore.isDocSeen(appContext, "service_requests", item.id, "req_${item.id}")
                            ) {
                                newlyAdded.add(item)
                            }
                        }
                    }
                }
            }

            val items = snapshot.documents
                .mapNotNull { mapDocumentToServiceRequest(it) }
                .filter { !it.deletedByAdmin && !AlertStateStore.isDeleted(appContext, "service_requests", it.id) }
                .sortedWith(
                    compareByDescending<ServiceRequestItem> { it.timestamp.seconds }
                        .thenByDescending { it.timestamp.nanoseconds }
                )

            initialized = true
            trySend(RealtimeCollectionUpdate(items = items, newlyAdded = newlyAdded))
        }

        awaitClose { cleanup() }
    }

    fun observeCustomerActivities(): Flow<RealtimeCollectionUpdate<CustomerActivityItem>> = callbackFlow {
        var initialized = false
        val cleanup = attachDescLimitedListener(
            collection = "customer_activities",
            orderFields = listOf("timestamp", "createdAt"),
            limitCount = REALTIME_QUERY_LIMIT
        ) { snapshot ->
            val newlyAdded = mutableListOf<CustomerActivityItem>()
            if (initialized) {
                snapshot.documentChanges.forEach { change ->
                    if (change.type == DocumentChange.Type.ADDED) {
                        mapDocumentToCustomerActivity(change.document)?.let { item ->
                            if (!item.deletedByAdmin &&
                                !item.adminSeen &&
                                !AlertStateStore.isDeleted(appContext, "customer_activities", item.id) &&
                                !AlertStateStore.isDocSeen(appContext, "customer_activities", item.id, "act_${item.id}")
                            ) {
                                newlyAdded.add(item)
                            }
                        }
                    }
                }
            }

            val items = snapshot.documents
                .mapNotNull { mapDocumentToCustomerActivity(it) }
                .filter { !it.deletedByAdmin && !AlertStateStore.isDeleted(appContext, "customer_activities", it.id) }
                .sortedWith(
                    compareByDescending<CustomerActivityItem> { it.timestamp.seconds }
                        .thenByDescending { it.timestamp.nanoseconds }
                )

            initialized = true
            trySend(RealtimeCollectionUpdate(items = items, newlyAdded = newlyAdded))
        }

        awaitClose { cleanup() }
    }

    fun observeUnifiedCustomerEntries(): Flow<RealtimeCollectionUpdate<UnifiedCustomerEntry>> = callbackFlow {
        val stateLock = Any()
        val entryCollections = listOf("bookings", "customers", "partial_leads")
        val listMap = mutableMapOf<String, MutableMap<String, UnifiedCustomerEntry>>()
        val initializedMap = mutableMapOf<String, Boolean>()
        entryCollections.forEach { col ->
            listMap[col] = mutableMapOf()
            initializedMap[col] = false
        }

        val cleanups = entryCollections.map { col ->
            val orderFields = when (col) {
                "customers" -> listOf("createdAt", "timestamp", "kycUpdatedAt", "updatedAt")
                else -> listOf("createdAt", "timestamp")
            }
            attachDescLimitedListener(
                collection = col,
                orderFields = orderFields,
                limitCount = if (col == "customers") 500L else REALTIME_QUERY_LIMIT
            ) { snapshot ->
                val colMap = mutableMapOf<String, UnifiedCustomerEntry>()
                snapshot.documents.forEach { doc ->
                    if (AlertStateStore.isDeleted(appContext, col, doc.id)) return@forEach
                    mapDocumentToUnifiedEntry(doc, col)?.let { entry ->
                        if (!entry.deletedByAdmin) {
                            colMap[doc.id] = entry
                        }
                    }
                }

                val (combined, newlyAdded) = synchronized(stateLock) {
                    val addedList = mutableListOf<UnifiedCustomerEntry>()
                    if (initializedMap[col] == true) {
                        snapshot.documentChanges.forEach { change ->
                            if (change.type == DocumentChange.Type.ADDED) {
                                mapDocumentToUnifiedEntry(change.document, col)?.let { entry ->
                                    if (!entry.deletedByAdmin &&
                                        !entry.adminSeen &&
                                        !AlertStateStore.isDeleted(appContext, col, entry.id) &&
                                        !AlertStateStore.isDocSeen(appContext, col, entry.id, "entry_${col}_${entry.id}")
                                    ) {
                                        addedList.add(entry)
                                    }
                                }
                            }
                        }
                    }
                    listMap[col] = colMap
                    initializedMap[col] = true

                    val merged = mutableListOf<UnifiedCustomerEntry>()
                    entryCollections.forEach { c ->
                        merged.addAll(listMap[c]?.values ?: emptyList())
                    }
                    merged.sortWith(
                        compareByDescending<UnifiedCustomerEntry> { it.timestamp.seconds }
                            .thenByDescending { it.timestamp.nanoseconds }
                    )
                    merged to addedList
                }
                trySend(RealtimeCollectionUpdate(items = combined, newlyAdded = newlyAdded))
            }
        }

        awaitClose {
            cleanups.forEach { it() }
        }
    }

    private fun extractOptionalDouble(raw: Any?): Double? = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull()
        else -> null
    }

    private fun mapDocumentToUnifiedEntry(doc: DocumentSnapshot, col: String): UnifiedCustomerEntry? {
        val data = doc.data ?: return null
        val geo = data["location"] ?: data["geo"] ?: data["coordinates"]
        val lat = extractOptionalDouble(data["lat"] ?: data["latitude"])
            ?: (geo as? com.google.firebase.firestore.GeoPoint)?.latitude
            ?: extractOptionalDouble((geo as? Map<*, *>)?.get("lat") ?: (geo as? Map<*, *>)?.get("latitude"))
        val lng = extractOptionalDouble(data["lng"] ?: data["lon"] ?: data["longitude"])
            ?: (geo as? com.google.firebase.firestore.GeoPoint)?.longitude
            ?: extractOptionalDouble((geo as? Map<*, *>)?.get("lng") ?: (geo as? Map<*, *>)?.get("longitude"))

        val defaultStatus = if (col == "partial_leads") "Partial Lead" else "Pending"
        val defaultSource = if (col == "customers") "OneClick Fiber App" else "Website"

        val rawOtp = data["completionOtp"]
        val otpStr = when (rawOtp) {
            is String -> rawOtp.trim()
            is Number -> rawOtp.toLong().let { if (it >= 0) it.toString().padStart(4, '0') else "" }
            else -> ""
        }
        val otpVerified = (data["otpVerified"] as? Boolean) == true
        val otpLocked = (data["otpLocked"] as? Boolean) == true

        val rawKycVerifiedBool = (data["kycVerified"] as? Boolean) == true
        val rawKycStatus = extractString(data, "kycStatus", "kyc_status", "verificationStatus", "kycState")
        val resolvedKycStatus = when {
            rawKycStatus.contains("verif", ignoreCase = true) || rawKycStatus.contains("approv", ignoreCase = true) -> "KYC Verified"
            rawKycStatus.contains("pend", ignoreCase = true) -> "KYC Pending"
            rawKycVerifiedBool -> "KYC Verified"
            else -> "KYC Pending"
        }
        val resolvedAccountStatus = extractString(data, "accountStatus", "status")
        val resolvedExpiryDate = extractString(data, "expiryDate", "validTill", "validUntil", "renewalDate", "planExpiry")
        val resolvedUserId = extractString(data, "userId", "customerId", "uid", "accountId")
        val resolvedName = extractString(data, "customerName", "name", "fullName", "userName").ifBlank { "Customer" }
        val resolvedMobile = extractString(data, "mobileNumber", "mobile", "phone", "phoneNumber")
        val embeddedDocs = parseEmbeddedCustomerDocuments(
            raw = data["documents"] ?: data["pdfDocs"] ?: data["kycDocuments"],
            fallbackUserId = resolvedUserId.ifBlank { doc.id },
            fallbackName = resolvedName,
            fallbackMobile = resolvedMobile,
            collection = col
        )

        return UnifiedCustomerEntry(
            id = doc.id,
            collection = col,
            name = resolvedName,
            mobile = resolvedMobile,
            email = extractString(data, "email", "emailAddress", "mail"),
            userId = resolvedUserId,
            area = extractString(data, "area", "locality", "landmark", "zone", "city"),
            fullAddress = extractString(data, "fullAddress", "address", "installationAddress", "newAddress", "serviceAddress"),
            mapsPinRaw = extractString(data, "mapsLink", "googleMapsLink", "locationUrl", "mapUrl", "mapsUrl", "mapsPin", "locationLink"),
            latitude = lat,
            longitude = lng,
            kycDocumentType = extractString(data, "kycDocumentType", "documentType", "docType", "idProofType", "kycType", "proofType"),
            kycDocumentUrl = extractString(data, "kycDocumentUrl", "documentUrl", "docUrl", "kycUrl", "idProofUrl", "documentLink", "proofUrl", "kycFileUrl"),
            sourceRaw = extractString(data, "source", "platform", "origin", "channel", "appSource", "submittedFrom").ifBlank { defaultSource },
            paymentStatus = extractString(data, "paymentStatus", "status", "leadStatus", "accountStatus").ifBlank { defaultStatus },
            status = extractString(data, "status", "bookingStatus", "leadStatus", "accountStatus", "paymentStatus").ifBlank { defaultStatus },
            planType = extractString(data, "planType", "planName", "plan", "serviceName", "connectionType"),
            amount = extractDouble(data["amount"] ?: data["price"] ?: data["total"]),
            timestamp = extractTimestamp(data),
            technicianStatus = extractString(data, "technicianStatus", "techStatus"),
            technicianName = extractString(data, "technicianName", "assignedTechnician", "techName"),
            technicianPhone = extractString(data, "technicianPhone", "assignedTechnicianPhone", "techPhone"),
            hasCompletionOtp = otpStr.length == 4 && !otpVerified && !otpLocked,
            otpVerified = otpVerified,
            otpLocked = otpLocked,
            kycStatus = resolvedKycStatus,
            kycLivePhotoUrl = extractString(data, "kycLivePhotoUrl", "kyc_live_photo_url", "livePhotoUrl", "customerPhotoUrl", "selfieUrl"),
            kycIdFrontUrl = extractString(data, "kycIdFrontUrl", "kyc_id_front_url", "idFrontUrl", "documentFrontUrl"),
            kycIdBackUrl = extractString(data, "kycIdBackUrl", "kyc_id_back_url", "idBackUrl", "documentBackUrl"),
            kycIdType = extractString(data, "kycIdType", "kyc_id_type", "kycDocumentType", "idProofType", "documentType"),
            kycIdLast4 = extractString(data, "kycIdLast4", "kyc_id_last4", "idLast4", "aadhaarLast4", "last4Digits"),
            kycVerifiedAt = formatRawTimestampField(data["kycVerifiedAt"] ?: data["kyc_verified_at"]),
            accountStatus = resolvedAccountStatus,
            expiryDate = resolvedExpiryDate,
            rxPower = extractString(data, "rxPower", "rx_power", "opticalRx", "rxDbm").ifBlank {
                extractOptionalDouble(data["rxPower"] ?: data["rx_power"])?.toString().orEmpty()
            },
            txPower = extractString(data, "txPower", "tx_power", "opticalTx", "txDbm").ifBlank {
                extractOptionalDouble(data["txPower"] ?: data["tx_power"])?.toString().orEmpty()
            },
            ponStatus = extractString(data, "ponStatus", "pon_status", "ontStatus", "opticalStatus"),
            powerUpdatedAt = formatRawTimestampField(data["powerUpdatedAt"] ?: data["power_updated_at"]),
            ontSerial = extractString(data, "ontSerial", "ont_serial", "serialNumber", "onuSerial", "sn"),
            pppoeUsername = extractString(data, "pppoeUsername", "pppoe_username", "pppoeUser"),
            pppoePassword = extractString(data, "pppoePassword", "pppoe_password", "pppoePass"),
            pppoeServiceName = extractString(data, "pppoeServiceName", "pppoe_service_name", "serviceName"),
            onuMac = extractString(data, "onuMac", "onu_mac", "macAddress", "mac"),
            splitterBoxId = extractString(data, "splitterBoxId", "splitter_box_id", "fatBoxId", "fat_box_id"),
            splitterBoxCode = extractString(data, "splitterBoxCode", "splitter_box_code", "fatBoxCode", "fat_box_code", "splitterBox"),
            splitterPort = extractDouble(data["splitterPort"] ?: data["splitter_port"] ?: data["fatPort"] ?: data["fat_port"]).toInt().coerceAtLeast(0),
            gamingModeEnabled = extractBoolean(data, false, "gamingModeEnabled", "gamingMode", "gaming_mode", "wfhMode"),
            qosProfile = extractString(data, "qosMode", "qosProfile", "qos_mode", "qos_profile"),
            ulkaTvActive = extractBoolean(data, false, "ulkaTvActive", "ulka_tv_active", "ulkaActive"),
            ulkaSubscriberId = extractString(data, "ulkaSubscriberId", "ulka_subscriber_id", "ulkaId"),
            ulkaBoxMac = extractString(data, "ulkaBoxMac", "ulka_box_mac", "ulkaMac"),
            documents = embeddedDocs,
            adminSeen = (data["adminSeen"] as? Boolean) == true,
            deletedByAdmin = (data["deletedByAdmin"] as? Boolean) == true ||
                (data["isDeleted"] as? Boolean) == true
        )
    }

    private fun formatRawTimestampField(raw: Any?): String {
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return when (raw) {
            null -> ""
            is Timestamp -> runCatching { fmt.format(raw.toDate()) }.getOrDefault("")
            is Date -> runCatching { fmt.format(raw) }.getOrDefault("")
            is Number -> runCatching {
                val ms = raw.toLong().let { if (it in 1L..9_999_999_999L) it * 1000L else it }
                if (ms > 0L) fmt.format(Date(ms)) else ""
            }.getOrDefault("")
            is String -> raw.trim()
            else -> ""
        }
    }

    data class RouterCommandStatus(
        val id: String,
        val action: String,
        val status: String,
        val triggerMode: String,
        val ontSerial: String,
        val pppoeServiceName: String,
        val createdAtLabel: String
    )

    /**
     * Saves ONT Serial and PPPoE WAN credentials (PPPoE Service Name — no VLAN required)
     * into `(default)` Firestore DB `customers/{docId}`.
     */
    suspend fun saveOntProvisioningConfig(
        customerDocId: String,
        userId: String,
        ontSerial: String,
        pppoeUsername: String,
        pppoePassword: String,
        pppoeServiceName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanDocId = customerDocId.trim().ifBlank { userId.trim() }.replace("/", "_")
        val cleanUserId = userId.trim().ifBlank { cleanDocId }
        if (cleanDocId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Customer document ID is required."))
        }
        val payload = hashMapOf<String, Any>(
            "userId" to cleanUserId,
            "user_id" to cleanUserId,
            "ontSerial" to ontSerial.trim(),
            "ont_serial" to ontSerial.trim(),
            "pppoeUsername" to pppoeUsername.trim(),
            "pppoe_username" to pppoeUsername.trim(),
            "pppoePassword" to pppoePassword,
            "pppoe_password" to pppoePassword,
            "pppoeServiceName" to pppoeServiceName.trim(),
            "pppoe_service_name" to pppoeServiceName.trim(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "updatedAtMs" to System.currentTimeMillis()
        )
        try {
            db.collection("customers")
                .document(cleanDocId)
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "saveOntProvisioningConfig failed for $cleanDocId", e)
            Result.failure(e)
        }
    }

    /**
     * Atomically saves ONT Serial + PPPoE Service-Name WAN credentials (no VLAN)
     * to Firestore `customers/{docId}` AND queues a `router_commands` document
     * (`action: "provision_wan"`, `status: "pending"`) for our OLT/TR-069 sync bridge.
     */
    suspend fun pushAutoConfigToRouter(
        customerDocId: String,
        userId: String,
        ontSerial: String,
        pppoeUsername: String,
        pppoePassword: String,
        pppoeServiceName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanDocId = customerDocId.trim().ifBlank { userId.trim() }.replace("/", "_")
        val cleanUserId = userId.trim().ifBlank { cleanDocId }
        val cleanSerial = ontSerial.trim()
        val cleanPppoeUser = pppoeUsername.trim()
        val cleanServiceName = pppoeServiceName.trim()

        if (cleanDocId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Customer User ID is required."))
        }
        if (cleanSerial.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("ONT Serial Number is required."))
        }
        if (cleanPppoeUser.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("PPPoE Username is required."))
        }
        if (pppoePassword.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("PPPoE Password is required."))
        }

        val nowMs = System.currentTimeMillis()
        val customerUpdates = hashMapOf<String, Any>(
            "userId" to cleanUserId,
            "user_id" to cleanUserId,
            "ontSerial" to cleanSerial,
            "ont_serial" to cleanSerial,
            "pppoeUsername" to cleanPppoeUser,
            "pppoe_username" to cleanPppoeUser,
            "pppoePassword" to pppoePassword,
            "pppoe_password" to pppoePassword,
            "pppoeServiceName" to cleanServiceName,
            "pppoe_service_name" to cleanServiceName,
            "lastProvisionedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "updatedAtMs" to nowMs
        )

        val authOp = requireAuthorizedOperator()
            ?: return@withContext Result.failure(SecurityException("Operator session required before issuing router commands."))
        if (containsForbiddenLiveIp(cleanSerial, cleanPppoeUser, cleanServiceName)) {
            return@withContext Result.failure(SecurityException("Blocked restricted IP address in command payload."))
        }

        val commandDocRef = db.collection("router_commands").document()
        val commandPayload = hashMapOf<String, Any>(
            "userId" to cleanUserId,
            "ontSerial" to cleanSerial,
            "action" to "provision_wan",
            "triggerMode" to "manual_admin_confirm",
            "pppoeUsername" to cleanPppoeUser,
            "pppoePassword" to pppoePassword,
            "pppoeServiceName" to cleanServiceName,
            "status" to "pending",
            "operatorId" to authOp.first,
            "operatorSessionId" to authOp.second,
            "requestedBy" to authOp.first,
            "timeoutMs" to COMMAND_TIMEOUT_MS,
            "retryCount" to 0,
            "createdAt" to FieldValue.serverTimestamp(),
            "createdAtMs" to nowMs
        )

        try {
            val batch = db.batch()
            batch.set(db.collection("customers").document(cleanDocId), customerUpdates, SetOptions.merge())
            batch.set(commandDocRef, commandPayload)
            batch.commit().await()
            writeCommandAuditLog("provision_wan", "router_commands", commandDocRef.id, authOp.first, "serial=$cleanSerial userId=$cleanUserId")
            Result.success(commandDocRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "pushAutoConfigToRouter failed for $cleanUserId", e)
            Result.failure(e)
        }
    }

    /**
     * Observes the latest `router_commands` entry for a given customer `userId`.
     */
    fun observeLatestRouterCommand(userId: String): Flow<RouterCommandStatus?> = callbackFlow {
        val cleanUid = userId.trim()
        if (cleanUid.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val registration = db.collection("router_commands")
            .whereEqualTo("userId", cleanUid)
            .limit(10)
            .addSnapshotListener(firestoreIoExecutor) { snapshot, error ->
                if (error != null || snapshot == null) {
                    trySend(null)
                    return@addSnapshotListener
                }
                val latestDoc = snapshot.documents.maxByOrNull { doc ->
                    val ts = extractTimestamp(doc.data ?: emptyMap())
                    ts.seconds * 1000L + ts.nanoseconds / 1_000_000L
                }
                val statusObj = latestDoc?.data?.let { d ->
                    RouterCommandStatus(
                        id = latestDoc.id,
                        action = extractString(d, "action").ifBlank { "provision_wan" },
                        status = extractString(d, "status").ifBlank { "pending" },
                        triggerMode = extractString(d, "triggerMode").ifBlank { "manual_admin_confirm" },
                        ontSerial = extractString(d, "ontSerial"),
                        pppoeServiceName = extractString(d, "pppoeServiceName"),
                        createdAtLabel = formatRawTimestampField(d["createdAt"])
                    )
                }
                trySend(statusObj)
            }
        awaitClose { registration.remove() }
    }

    private fun parseEmbeddedCustomerDocuments(
        raw: Any?,
        fallbackUserId: String,
        fallbackName: String,
        fallbackMobile: String,
        collection: String
    ): List<CustomerDocumentItem> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val strMap = map.entries.associate { (k, v) -> k.toString() to v }
            val url = extractString(strMap, "fileUrl", "documentUrl", "url", "kycDocumentUrl", "docUrl")
            if (url.isBlank()) return@mapNotNull null
            val title = extractString(strMap, "title", "documentType", "docType", "type", "label")
                .ifBlank { "KYC PDF" }
            val fileName = extractString(strMap, "fileName", "name", "originalName")
            val id = extractString(strMap, "id", "docId")
                .ifBlank { "doc_${url.hashCode().toUInt()}" }
            val uploadedBy = extractString(strMap, "uploadedBy", "source", "platform")
                .ifBlank { "OneClickAdmin_Sync" }
            val mime = extractString(strMap, "mimeType", "contentType")
                .ifBlank { if (fileName.lowercase(Locale.ROOT).endsWith(".pdf") || url.lowercase(Locale.ROOT).contains(".pdf")) "application/pdf" else "" }
            val storagePath = extractString(strMap, "storagePath", "path")
            val visible = (strMap["visibleToCustomer"] as? Boolean) ?: true
            val ts = extractTimestamp(strMap)
            CustomerDocumentItem(
                id = id,
                collection = collection,
                userId = fallbackUserId,
                customerName = fallbackName,
                mobileNumber = fallbackMobile,
                documentType = title,
                documentUrl = url,
                mimeType = mime,
                fileName = fileName,
                source = uploadedBy,
                uploadedBy = uploadedBy,
                storagePath = storagePath,
                visibleToCustomer = visible,
                timestamp = ts
            )
        }.sortedByDescending { it.timestamp.seconds }
    }

    suspend fun markServiceRequestCompleted(requestId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            AlertStateStore.markDocSeen(appContext, "service_requests", requestId, "req_$requestId")
            db.collection("service_requests").document(requestId)
                .set(
                    mapOf(
                        "status" to "Completed",
                        "adminSeen" to true,
                        "adminSeenAt" to FieldValue.serverTimestamp(),
                        "completedAt" to FieldValue.serverTimestamp(),
                        "completedBy" to "oneclicknet",
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMs" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to mark service request $requestId completed", e)
            Result.failure(e)
        }
    }

    suspend fun approveAndActivateUlkaTvRequest(request: ServiceRequestItem): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val targetUid = request.userId.trim().replace("/", "_")
                if (targetUid.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Customer UID is missing on this request."))
                }
                val nowMs = System.currentTimeMillis()
                val batch = db.batch()

                val customerRef = db.collection("customers").document(targetUid)
                batch.set(
                    customerRef,
                    mapOf(
                        "ulkaTvActive" to true,
                        "ulkaActivatedAt" to FieldValue.serverTimestamp(),
                        "ulkaActivatedBy" to "admin",
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMs" to nowMs,
                        "updatedBy" to "admin"
                    ),
                    SetOptions.merge()
                )

                val notifTitle = "📺 ULKA TV Activated!"
                val notifBody = "Hi ${request.customerName.ifBlank { "Customer" }}, your ULKA TV add-on is now active on your OneClick Internet account ($targetUid). Open Ulka Lite or My ULKA TV to start streaming!"

                val requestRef = db.collection("service_requests").document(request.id)
                batch.set(
                    requestRef,
                    mapOf(
                        "status" to "Completed",
                        "adminSeen" to true,
                        "adminSeenAt" to FieldValue.serverTimestamp(),
                        "completedAt" to FieldValue.serverTimestamp(),
                        "completedBy" to "oneclicknet",
                        "resolutionNote" to "ULKA TV activated on customers/$targetUid & customer notified",
                        "customerNotificationTitle" to notifTitle,
                        "customerNotificationBody" to notifBody,
                        "customerNotificationAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMs" to nowMs
                    ),
                    SetOptions.merge()
                )

                val notifRef = db.collection("customer_notifications").document()
                batch.set(
                    notifRef,
                    hashMapOf(
                        "collection" to "service_requests",
                        "docId" to request.id,
                        "customerUid" to targetUid,
                        "userId" to targetUid,
                        "targetUserId" to targetUid,
                        "customerName" to request.customerName.ifBlank { "Customer" },
                        "mobileNumber" to request.mobileNumber,
                        "mobile" to request.mobileNumber,
                        "type" to "ulkatv_activated",
                        "title" to notifTitle,
                        "body" to notifBody,
                        "message" to notifBody,
                        "isBroadcast" to false,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                )

                batch.commit().await()
                AlertStateStore.markDocSeen(appContext, "service_requests", request.id, "req_${request.id}")
                Result.success(Unit)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("OneClickRepo", "Failed to approve & activate ULKA TV request ${request.id}", e)
                Result.failure(e)
            }
        }

    suspend fun saveCustomerUlkaTvDetails(
        entry: UnifiedCustomerEntry,
        ulkaTvActive: Boolean,
        ulkaSubscriberId: String,
        ulkaBoxMac: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanSubId = ulkaSubscriberId.trim()
            val cleanMac = ulkaBoxMac.trim().uppercase(Locale.ROOT)
            val targetCustomerUid = when {
                entry.collection == "customers" && entry.id.isNotBlank() -> entry.id.trim()
                entry.userId.isNotBlank() -> entry.userId.trim()
                else -> entry.id.trim()
            }.replace("/", "_")

            if (targetCustomerUid.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Customer UID is missing."))
            }

            val nowMs = System.currentTimeMillis()
            val payload = hashMapOf<String, Any>(
                "ulkaTvActive" to ulkaTvActive,
                "ulkaSubscriberId" to cleanSubId,
                "ulkaBoxMac" to cleanMac,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs,
                "updatedBy" to "admin"
            )
            if (ulkaTvActive) {
                payload["ulkaActivatedAt"] = FieldValue.serverTimestamp()
            }

            val batch = db.batch()
            batch.set(
                db.collection("customers").document(targetCustomerUid),
                payload,
                SetOptions.merge()
            )
            if (entry.collection.isNotBlank() && entry.collection != "customers" && entry.id.isNotBlank()) {
                batch.set(
                    db.collection(entry.collection).document(entry.id.trim()),
                    payload,
                    SetOptions.merge()
                )
            }
            batch.commit().await()
            Result.success(targetCustomerUid)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to save ULKA TV details for ${entry.id}", e)
            Result.failure(e)
        }
    }

    // =========================================================================
    // REFERRAL REWARDS (+1 MONTH FREE) — (default) Firestore DB: referrals
    // =========================================================================

    fun observeReferralRewards(): Flow<RealtimeCollectionUpdate<ReferralRewardItem>> = callbackFlow {
        var initialized = false
        val seenIds = HashSet<String>()
        val cleanup = attachDescLimitedListener(
            collection = "referrals",
            orderFields = listOf("createdAt", "timestamp", "updatedAt"),
            limitCount = 150L
        ) { snapshot ->
            val items = snapshot.documents
                .mapNotNull { mapDocumentToReferralReward(it) }
                .filter { !it.deletedByAdmin && !AlertStateStore.isDeleted(appContext, "referrals", it.id) }
                .sortedWith(
                    compareByDescending<ReferralRewardItem> { it.timestamp.seconds }
                        .thenByDescending { it.timestamp.nanoseconds }
                )

            val newlyAdded = if (!initialized) {
                items.forEach { seenIds.add(it.id) }
                initialized = true
                emptyList()
            } else {
                items.filter { item ->
                    seenIds.add(item.id) &&
                        item.isPending &&
                        !item.adminSeen &&
                        !AlertStateStore.isDocSeen(appContext, "referrals", item.id, "ref_${item.id}")
                }
            }

            trySend(RealtimeCollectionUpdate(items = items, newlyAdded = newlyAdded))
        }

        awaitClose { cleanup() }
    }

    private fun mapDocumentToReferralReward(doc: DocumentSnapshot): ReferralRewardItem? {
        val data = doc.data ?: return null
        val approvedRaw = data["approvedAt"]
        val approvedTs = when (approvedRaw) {
            is Timestamp -> approvedRaw
            is Date -> Timestamp(approvedRaw)
            else -> null
        }
        val months = ((data["rewardMonths"] ?: data["freeMonths"] ?: data["months"]) as? Number)?.toInt()
            ?: 1
        val days = ((data["rewardDays"] ?: data["freeDays"] ?: data["bonusDays"] ?: data["days"]) as? Number)?.toInt()
            ?: (months.coerceAtLeast(1) * 30)

        return ReferralRewardItem(
            id = doc.id,
            referralCode = extractString(data, "referralCode", "code", "refCode", "dynamicCode", "referrerCode"),
            referrerName = extractString(data, "referrerName", "referrerCustomerName", "ownerName", "customerName", "name").ifBlank { "Referrer" },
            referrerUserId = extractString(data, "referrerUserId", "referrerId", "referrerUid", "ownerUserId", "userId"),
            referrerMobile = extractString(data, "referrerMobile", "referrerPhone", "referrerMobileNumber", "ownerMobile", "mobile", "mobileNumber"),
            referredName = extractString(data, "referredName", "friendName", "refereeName", "newCustomerName", "inviteeName"),
            referredUserId = extractString(data, "referredUserId", "friendUserId", "refereeUserId", "newUserId", "newCustomerId"),
            referredMobile = extractString(data, "referredMobile", "friendMobile", "refereeMobile", "referredPhone", "newCustomerMobile", "phone"),
            planName = extractString(data, "planName", "planType", "plan", "rewardPlan"),
            rewardLabel = extractString(data, "rewardLabel", "reward", "bonus", "benefit").ifBlank { "+1 Month FREE" },
            rewardMonths = months.coerceAtLeast(1),
            rewardDays = days.coerceAtLeast(1),
            sourceRaw = extractString(data, "source", "platform", "origin", "channel", "appSource", "submittedFrom").ifBlank { "Website" },
            status = extractString(data, "status", "rewardStatus", "approvalStatus").ifBlank { "Pending" },
            referrerRewardApplied = extractBoolean(data, false, "referrerRewardApplied", "referrerCredited", "bonusApplied"),
            referredRewardApplied = extractBoolean(data, false, "referredRewardApplied", "refereeCredited"),
            approvedBy = extractString(data, "approvedBy", "verifiedBy", "adminId"),
            notes = extractString(data, "notes", "note", "remark", "adminNote", "rejectionReason"),
            previousExpiryDate = extractString(data, "previousExpiryDate"),
            newExpiryDate = extractString(data, "newExpiryDate"),
            timestamp = extractTimestamp(data),
            approvedAt = approvedTs,
            adminSeen = (data["adminSeen"] as? Boolean) == true,
            deletedByAdmin = (data["deletedByAdmin"] as? Boolean) == true
        )
    }

    private fun parseAndExtendExpiryDate(rawExpiry: String, addMonths: Int): String {
        val trimmed = rawExpiry.trim()
        val formats = listOf(
            "dd MMM yyyy",
            "dd-MMM-yyyy",
            "dd-MM-yyyy",
            "dd/MM/yyyy",
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "MMM dd, yyyy"
        )
        val nowMs = System.currentTimeMillis()
        var baseDate: Date? = null
        if (trimmed.isNotBlank()) {
            for (pattern in formats) {
                try {
                    val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                    val parsed = sdf.parse(trimmed)
                    if (parsed != null) {
                        baseDate = parsed
                        break
                    }
                } catch (_: Exception) {
                }
            }
        }
        val cal = Calendar.getInstance(Locale.ENGLISH)
        if (baseDate != null && baseDate.time > nowMs) {
            cal.time = baseDate
        } else {
            cal.timeInMillis = nowMs
        }
        cal.add(Calendar.MONTH, addMonths.coerceAtLeast(1))
        return SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(cal.time)
    }

    suspend fun approveReferralReward(
        referral: ReferralRewardItem,
        applyBonusDaysToCustomer: Boolean = true,
        note: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val months = referral.rewardMonths.coerceAtLeast(1)
            val days = referral.rewardDays.coerceAtLeast(30)
            val rewardText = "+$months Month${if (months > 1) "s" else ""} FREE (+$days Days)"

            var matchedCustomerSnap: DocumentSnapshot? = null
            if (applyBonusDaysToCustomer) {
                val cleanUid = referral.referrerUserId.trim()
                val cleanMob = referral.referrerMobile.filter { it.isDigit() }.takeLast(10)
                val cleanCode = referral.referralCode.trim()

                if (cleanUid.isNotBlank()) {
                    val direct = db.collection("customers").document(cleanUid).get(Source.SERVER).await()
                    if (direct.exists()) {
                        matchedCustomerSnap = direct
                    } else {
                        matchedCustomerSnap = db.collection("customers")
                            .whereEqualTo("userId", cleanUid)
                            .limit(1)
                            .get(Source.SERVER)
                            .await()
                            .documents
                            .firstOrNull()
                    }
                }
                if (matchedCustomerSnap == null && cleanMob.length >= 10) {
                    matchedCustomerSnap = db.collection("customers")
                        .whereEqualTo("mobileNumber", cleanMob)
                        .limit(1)
                        .get(Source.SERVER)
                        .await()
                        .documents
                        .firstOrNull()
                        ?: db.collection("customers")
                            .whereEqualTo("mobile", cleanMob)
                            .limit(1)
                            .get(Source.SERVER)
                            .await()
                            .documents
                            .firstOrNull()
                }
                if (matchedCustomerSnap == null && cleanCode.isNotBlank()) {
                    matchedCustomerSnap = db.collection("customers")
                        .whereEqualTo("referralCode", cleanCode)
                        .limit(1)
                        .get(Source.SERVER)
                        .await()
                        .documents
                        .firstOrNull()
                }
            }

            var prevExpiry = ""
            var nextExpiry = ""
            if (matchedCustomerSnap != null && matchedCustomerSnap.exists()) {
                val custData = matchedCustomerSnap.data.orEmpty()
                prevExpiry = extractString(custData, "expiryDate", "validTill", "validUntil", "renewalDate", "planExpiry")
                nextExpiry = parseAndExtendExpiryDate(prevExpiry, months)
                val custUpdates = hashMapOf<String, Any>(
                    "expiryDate" to nextExpiry,
                    "validTill" to nextExpiry,
                    "freeMonthsEarned" to FieldValue.increment(months.toLong()),
                    "referralRewardStatus" to "Credited ($rewardText)",
                    "lastReferralRewardCode" to referral.displayCode,
                    "lastReferralRewardAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMs" to System.currentTimeMillis()
                )
                matchedCustomerSnap.reference.set(custUpdates, SetOptions.merge()).await()
            }

            val refUpdates = hashMapOf<String, Any>(
                "status" to "Approved",
                "rewardStatus" to "Approved",
                "approvalStatus" to "Approved",
                "adminSeen" to true,
                "adminSeenAt" to FieldValue.serverTimestamp(),
                "rewardLabel" to rewardText,
                "rewardMonths" to months,
                "rewardDays" to days,
                "referrerRewardApplied" to true,
                "approvedAt" to FieldValue.serverTimestamp(),
                "approvedAtMs" to System.currentTimeMillis(),
                "approvedBy" to "oneclicknet",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (prevExpiry.isNotBlank()) refUpdates["previousExpiryDate"] = prevExpiry
            if (nextExpiry.isNotBlank()) refUpdates["newExpiryDate"] = nextExpiry
            if (note.isNotBlank()) refUpdates["notes"] = note.trim()

            AlertStateStore.markDocSeen(appContext, "referrals", referral.id, "ref_${referral.id}")
            db.collection("referrals").document(referral.id)
                .set(refUpdates, SetOptions.merge())
                .await()

            try {
                db.collection("customer_logs").add(
                    mapOf(
                        "source" to "OneClickAdmin_Sync",
                        "category" to "Referral Reward Approved",
                        "intent" to "Referral Reward (+1 Month FREE)",
                        "customerName" to referral.referrerName,
                        "userId" to referral.referrerUserId,
                        "mobileNumber" to referral.referrerMobile,
                        "status" to "Approved",
                        "adminSeen" to true,
                        "details" to "Approved ${referral.displayCode} (+1 Month FREE) for referring ${referral.displayReferred}" +
                            if (nextExpiry.isNotBlank()) " • Expiry extended to $nextExpiry" else "",
                        "timestamp" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (_: Exception) {
            }

            val msg = if (nextExpiry.isNotBlank()) {
                "Approved $rewardText! ${referral.referrerName}'s expiry extended to $nextExpiry."
            } else {
                "Approved $rewardText for ${referral.referrerName}!"
            }
            Result.success(msg)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to approve referral ${referral.id}", e)
            Result.failure(e)
        }
    }

    suspend fun rejectReferralReward(
        referralId: String,
        reason: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanReason = reason.trim().ifBlank { "Rejected by operator" }
            AlertStateStore.markDocSeen(appContext, "referrals", referralId, "ref_$referralId")
            db.collection("referrals").document(referralId)
                .set(
                    mapOf(
                        "status" to "Rejected",
                        "rewardStatus" to "Rejected",
                        "approvalStatus" to "Rejected",
                        "adminSeen" to true,
                        "adminSeenAt" to FieldValue.serverTimestamp(),
                        "referrerRewardApplied" to false,
                        "rejectedAt" to FieldValue.serverTimestamp(),
                        "rejectedBy" to "oneclicknet",
                        "notes" to cleanReason,
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMs" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to reject referral $referralId", e)
            Result.failure(e)
        }
    }

    private fun extractString(data: Map<String, Any?>, vararg keys: String): String {
        for (k in keys) {
            val v = data[k]
            if (v is String && v.isNotBlank()) return v.trim()
        }
        return ""
    }

    private fun extractUtrString(data: Map<String, Any?>, vararg keys: String): String {
        for (k in keys) {
            when (val v = data[k]) {
                is String -> if (v.isNotBlank()) return v.trim()
                is Number -> return v.toLong().toString()
            }
        }
        return ""
    }

    private fun extractDouble(raw: Any?): Double = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
        else -> 0.0
    }

    private fun extractMillis(raw: Any?): Long {
        return when (raw) {
            is Timestamp -> raw.seconds * 1000L + raw.nanoseconds / 1_000_000L
            is Date -> raw.time
            is Number -> {
                val v = raw.toLong()
                when {
                    v <= 0L -> 0L
                    v > 1_000_000_000_000L -> v
                    else -> v * 1000L
                }
            }
            is String -> {
                val trimmed = raw.trim()
                val num = trimmed.toLongOrNull()
                if (num != null && num > 0L) {
                    if (num > 1_000_000_000_000L) num else num * 1000L
                } else {
                    0L
                }
            }
            else -> 0L
        }
    }

    private fun extractTimestamp(data: Map<String, Any?>): Timestamp {
        val tsRaw = data["timestamp"] ?: data["createdAt"] ?: data["updatedAt"] ?: data["date"] ?: data["requestedAt"]
        return when (tsRaw) {
            is Timestamp -> tsRaw
            is Date -> Timestamp(tsRaw)
            is Number -> {
                val raw = tsRaw.toLong()
                if (raw > 1_000_000_000_000L) Timestamp(Date(raw)) else Timestamp(raw, 0)
            }
            else -> Timestamp.now()
        }
    }

    private fun mapDocumentToServiceRequest(doc: DocumentSnapshot): ServiceRequestItem? {
        val data = doc.data ?: return null
        val completedRaw = data["completedAt"]
        val completedTs = when (completedRaw) {
            is Timestamp -> completedRaw
            is Date -> Timestamp(completedRaw)
            else -> null
        }

        return ServiceRequestItem(
            id = doc.id,
            requestTypeRaw = extractString(data, "type", "requestType", "category", "action", "title", "subject"),
            customerName = extractString(data, "customerName", "name", "fullName", "userName").ifBlank { "Customer" },
            userId = extractString(data, "customerUid", "userId", "customerId", "uid", "accountId").ifBlank { doc.id },
            mobileNumber = extractString(data, "mobile", "mobileNumber", "phone", "phoneNumber"),
            newAddress = extractString(data, "newAddress", "address", "requestedAddress", "updatedAddress"),
            newWifiPassword = extractString(data, "newWifiPassword", "wifiPassword", "newPassword", "password", "requestedPassword"),
            details = extractString(data, "details", "description", "message", "note", "reason", "value"),
            status = extractString(data, "status", "requestStatus").ifBlank { "Pending" },
            timestamp = extractTimestamp(data),
            completedAt = completedTs,
            completedBy = extractString(data, "completedBy", "resolvedBy"),
            adminSeen = (data["adminSeen"] as? Boolean) == true,
            deletedByAdmin = (data["deletedByAdmin"] as? Boolean) == true
        )
    }

    private fun mapDocumentToCustomerActivity(doc: DocumentSnapshot): CustomerActivityItem? {
        val data = doc.data ?: return null
        return CustomerActivityItem(
            id = doc.id,
            activityType = extractString(data, "type", "activityType", "action", "event", "category").ifBlank { "Activity" },
            title = extractString(data, "title", "heading", "label", "summary"),
            customerName = extractString(data, "customerName", "name", "fullName", "userName").ifBlank { "Customer" },
            userId = extractString(data, "userId", "customerId", "uid", "accountId"),
            mobileNumber = extractString(data, "mobile", "mobileNumber", "phone", "phoneNumber"),
            description = extractString(data, "description", "message", "details", "note", "info"),
            amount = extractDouble(data["amount"] ?: data["price"] ?: data["total"]),
            status = extractString(data, "status"),
            timestamp = extractTimestamp(data),
            adminSeen = (data["adminSeen"] as? Boolean) == true,
            deletedByAdmin = (data["deletedByAdmin"] as? Boolean) == true
        )
    }

    private fun mapDocumentToTransaction(doc: DocumentSnapshot, col: String): TransactionItem? {
        val data = doc.data ?: return null
        val amount = extractDouble(data["amount"] ?: data["totalAmount"] ?: data["price"] ?: data["total"] ?: data["finalAmount"])
        val timestamp = extractTimestamp(data)

        val defaultPlan = when (col) {
            "bookings" -> "₹300 New Connection"
            "tickets" -> "Support Ticket"
            "iptv_activations" -> "One IPTV Activation"
            else -> "Broadband Plan"
        }
        val defaultAmount = if (amount == 0.0 && col == "bookings") 300.0 else amount
        val rawValidity = data["validityDays"] ?: data["totalValidityDays"] ?: data["validity"]
        val validityDays = when (rawValidity) {
            is Number -> rawValidity.toInt()
            is String -> rawValidity.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0
            else -> 0
        }
        val isCustom = col == "billing_ledger" ||
            (data["isCustomBill"] as? Boolean) == true ||
            extractString(data, "billCategory", "category").contains("custom", ignoreCase = true)
        val rawOtp = data["completionOtp"]
        val otpStr = when (rawOtp) {
            is String -> rawOtp.trim()
            is Number -> rawOtp.toLong().let { if (it >= 0) it.toString().padStart(4, '0') else "" }
            else -> ""
        }
        val otpVerified = (data["otpVerified"] as? Boolean) == true
        val otpLocked = (data["otpLocked"] as? Boolean) == true

        val planTitle = extractString(
            data,
            "planType",
            "planName",
            "planSpeed",
            "iptvPlan",
            "packName",
            "itemName",
            "plan",
            "serviceName",
            "issueType",
            "title"
        ).ifBlank { defaultPlan }
        val descText = extractString(
            data,
            "description",
            "details",
            "message",
            "notes",
            "note",
            "remarks",
            "stbNumber",
            "macAddress",
            "deviceMac"
        )

            val gwName = extractString(data, "gateway", "paymentGateway", "paymentMethod", "paymentMode")
            val payMethodVal = extractString(data, "gateway", "paymentMethod", "paymentMode", "method", "mode").ifBlank {
                when (col) {
                    "tickets" -> "Support"
                    "iptv_activations" -> "One IPTV"
                    else -> "UPI"
                }
            }
            val invNoVal = extractString(data, "invoiceNo", "receiptNo", "billNo")
            val trackIdVal = extractString(data, "trackId", "trackingId", "udf5")
            val userIdVal = extractString(data, "userId", "customerId", "uid", "accountId").ifBlank { doc.id }
            val catVal = extractString(data, "billCategory", "category", "itemType")
            val isTestVal = (data["isTestPayment"] as? Boolean) == true ||
                (data["isTest"] as? Boolean) == true ||
                userIdVal.equals("roshandemo", ignoreCase = true) ||
                catVal.contains("test", ignoreCase = true) ||
                invNoVal.startsWith("OCF-TEST-", ignoreCase = true) ||
                trackIdVal.startsWith("TEST/", ignoreCase = true)
            val createdAtMsVal = extractMillis(data["createdAtMs"] ?: data["createdAt"] ?: data["timestamp"])
                .takeIf { it > 0L }
                ?: (timestamp.seconds * 1000L + timestamp.nanoseconds / 1_000_000L)
            val expiresAtMsVal = extractMillis(data["expiresAt"] ?: data["expiresAtMs"])

            return TransactionItem(
                id = doc.id,
                collection = col,
                customerName = extractString(data, "customerName", "name", "fullName", "userName").ifBlank { "Customer" },
                mobileNumber = extractString(data, "mobileNumber", "mobile", "phone", "phoneNumber"),
                userId = userIdVal,
                customerAddress = extractString(data, "customerAddress", "fullAddress", "address", "installationAddress"),
                planType = planTitle,
                description = descText,
                speedOrValidity = extractString(data, "speedOrValidity", "speed", "validityLabel"),
                validityDays = validityDays,
                amount = defaultAmount,
                paymentMethod = payMethodVal,
                utrId = extractUtrString(
                    data,
                    "bankUtr",
                    "bank_ref_num",
                    "bankRefNum",
                    "bankRefNo",
                    "utr",
                    "utrId",
                    "utrNumber",
                    "bankTxnId",
                    "BANKTXNID",
                    "rrn",
                    "easepayid",
                    "mihpayid",
                    "transactionId",
                    "txnId",
                    "referenceId",
                    "refId"
                ).ifBlank {
                    val hist = data["paymentHistory"] as? List<*>
                    val lastEntry = hist?.lastOrNull() as? Map<*, *>
                    lastEntry?.get("utrId")?.toString()?.trim().orEmpty()
                },
                invoiceNo = invNoVal,
                timestamp = timestamp,
                status = extractString(
                    data,
                    "status",
                    "activationStatus",
                    "iptvStatus",
                    "bookingStatus",
                    "ticketStatus",
                    "paymentStatus"
                ).ifBlank { "Pending" },
                paymentStatus = extractString(data, "paymentStatus", "activationStatus", "status").ifBlank { "Pending" },
                operatorId = extractString(data, "operatorId", "verifiedBy").ifBlank { "oneclicknet" },
                billCategory = catVal,
                isCustomBill = isCustom,
                isExtraBill = (data["isExtraBill"] as? Boolean) == true ||
                    col == "extra_bills" ||
                    col == "extra_customer_bills",
                excludeFromCollection = (data["excludeFromCollection"] as? Boolean) == true ||
                    col == "extra_bills" ||
                    col == "extra_customer_bills",
                isTest = isTestVal,
                gateway = gwName.ifBlank { payMethodVal },
                trackId = trackIdVal,
                source = extractString(data, "source", "platform").ifBlank {
                    if (col == "iptv_activations") "OneClick Fiber App" else "Website"
                },
                technicianStatus = extractString(data, "technicianStatus", "techStatus"),
                technicianName = extractString(data, "technicianName", "assignedTechnician", "techName"),
                technicianPhone = extractString(data, "technicianPhone", "assignedTechnicianPhone", "techPhone"),
                hasCompletionOtp = otpStr.length == 4 && !otpVerified && !otpLocked,
                otpVerified = otpVerified,
                otpLocked = otpLocked,
                customerEmail = extractString(data, "email", "customerEmail", "emailAddress", "mail"),
                pinCode = extractString(data, "pinCode", "pincode", "postalCode", "zip", "zipCode"),
                discountAmount = extractDouble(data["discount"] ?: data["discountAmount"] ?: data["discountNet"]),
                serviceStartDate = extractString(data, "serviceStartDate", "activationDate", "startDate", "planStartDate", "activatedAt"),
                serviceEndDate = extractString(data, "serviceEndDate", "expiryDate", "expiry_date", "endDate", "validTill", "planEndDate"),
                expiresAtMs = expiresAtMsVal,
                createdAtMs = createdAtMsVal,
                adminSeen = (data["adminSeen"] as? Boolean) == true,
                deletedByAdmin = (data["deletedByAdmin"] as? Boolean) == true ||
                    (data["isDeleted"] as? Boolean) == true,
                routerCategory = extractString(data, "routerCategory", "router_category", "routerType"),
                routerModel = extractString(data, "routerModel", "router_model", "ontModel", "routerName", "cpeModel"),
                routerSupplier = extractString(data, "routerSupplier", "router_supplier"),
                paidAmount = extractOptionalDouble(data["paidAmount"])
                    ?: extractOptionalDouble(data["amountPaid"])
                    ?: extractOptionalDouble(data["receivedAmount"])
                    ?: -1.0,
                pendingBalance = extractOptionalDouble(data["pendingBalance"])
                    ?: extractOptionalDouble(data["balanceDue"])
                    ?: 0.0,
                promiseDate = extractString(data, "promiseDate"),
                baseMonths = (data["baseMonths"] as? Number)?.toInt() ?: 0,
                extraFreeMonths = (data["extraFreeMonths"] as? Number)?.toInt() ?: 0
            )
    }

    data class OperatorAccountSummary(
        val operatorId: String,
        val role: String = "operator",
        val active: Boolean = true,
        val lastActiveMs: Long = 0L
    )

    sealed interface OperatorLoginResult {
        data class Success(
            val operatorId: String,
            val sessionToken: String? = null,
            val sessionId: String? = null,
            val message: String = "Authenticated"
        ) : OperatorLoginResult

        data class OtpRequired(
            val operatorId: String,
            val challengeId: String? = null,
            val reqId: String? = null,
            val challengeToken: String? = null,
            val requiresDeviceOtp: Boolean = false,
            val deviceName: String = "",
            val rawPhone: String = FirebasePhoneOtpHelper.OPERATOR_OTP_PHONE,
            val maskedPhone: String = FirebasePhoneOtpHelper.OPERATOR_OTP_DISPLAY_PHONE,
            val email: String = FirebasePhoneOtpHelper.OPERATOR_OTP_EMAIL,
            val message: String = FirebasePhoneOtpHelper.formatDualChannelOtpMessage()
        ) : OperatorLoginResult

        data class Error(
            val message: String,
            val httpCode: Int? = null
        ) : OperatorLoginResult
    }

    sealed interface OperatorOtpResult {
        data class Success(
            val challengeId: String? = null,
            val reqId: String? = null,
            val rawPhone: String = FirebasePhoneOtpHelper.OPERATOR_OTP_PHONE,
            val maskedPhone: String = FirebasePhoneOtpHelper.OPERATOR_OTP_DISPLAY_PHONE,
            val email: String = FirebasePhoneOtpHelper.OPERATOR_OTP_EMAIL,
            val message: String = FirebasePhoneOtpHelper.formatDualChannelOtpMessage()
        ) : OperatorOtpResult

        data class Error(val message: String) : OperatorOtpResult
    }

    sealed interface OperatorResetPasswordResult {
        data class Success(val message: String = "Password updated successfully") : OperatorResetPasswordResult
        data class Error(val message: String) : OperatorResetPasswordResult
    }

    private fun operatorApiUrls(pathSuffix: String = ""): List<String> = listOf(
        "https://oneclickinternetbroadbandservices.com/api/admin/operators$pathSuffix",
        "https://www.oneclickinternetbroadbandservices.com/api/admin/operators$pathSuffix"
    )

    private fun authApiUrls(path: String): List<String> = listOf(
        "https://oneclickinternetbroadbandservices.com/api/auth/$path",
        "https://www.oneclickinternetbroadbandservices.com/api/auth/$path"
    )

    private fun extractServerErrorMessage(raw: String, httpCode: Int, fallback: String): String {
        val trimmed = raw.trim()
        if (trimmed.isNotBlank() && trimmed.startsWith("{")) {
            val json = runCatching { JSONObject(trimmed) }.getOrNull()
            if (json != null) {
                val candidate = listOf(
                    json.optString("error"),
                    json.optString("message"),
                    json.optString("detail"),
                    json.optString("details"),
                    json.optString("reason")
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()
                if (!candidate.isNullOrBlank()) {
                    return candidate.take(220)
                }
            }
        }
        return if (httpCode > 0) "$fallback (HTTP $httpCode)" else fallback
    }

    private fun isServerJsonError(json: JSONObject): Boolean {
        if (json.has("ok") && !json.optBoolean("ok", true)) return true
        if (json.has("success") && !json.optBoolean("success", true)) return true
        if (json.has("valid") && !json.optBoolean("valid", true)) return true
        if (json.has("authenticated") && !json.optBoolean("authenticated", true)) return true
        if (json.optString("type").equals("error", ignoreCase = true)) return true
        return false
    }

    private fun applyOperatorAuthHeaders(requestBuilder: Request.Builder) {
        val sessionId = com.oneclick.adminsync.auth.OperatorSessionManager.getLocalSessionId(appContext).orEmpty()
        val serverToken = com.oneclick.adminsync.auth.OperatorSessionManager.getServerSessionToken(appContext).orEmpty()
        if (serverToken.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer $serverToken")
        }
        if (sessionId.isNotBlank()) {
            requestBuilder.header("X-Operator-Session-Id", sessionId)
        }
    }

    private fun postAuthApi(path: String, jsonBody: JSONObject, defaultError: String): Result<JSONObject> {
        val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        var lastError: Exception? = null
        var lastHttpCode: Int? = null
        for (url in authApiUrls(path)) {
            try {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .post(body)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("Cache-Control", "no-cache")
                notifyHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    lastHttpCode = response.code
                    if (response.isSuccessful) {
                        val json = if (raw.isNotBlank() && raw.trim().startsWith("{")) {
                            runCatching { JSONObject(raw) }.getOrNull() ?: JSONObject()
                        } else {
                            return Result.failure(
                                IllegalStateException(
                                    extractServerErrorMessage(raw, response.code, defaultError)
                                )
                            )
                        }
                        if (isServerJsonError(json)) {
                            val msg = extractServerErrorMessage(raw, response.code, defaultError)
                            return Result.failure(AuthApiException(msg, response.code))
                        }
                        return Result.success(json)
                    }
                    val msg = extractServerErrorMessage(raw, response.code, defaultError)
                    // Avoid retrying definitive 4xx auth/validation/rate-limit errors on the mirror host.
                    if (response.code in 400..499 && response.code != 404) {
                        return Result.failure(AuthApiException(msg, response.code))
                    }
                    lastError = AuthApiException(msg, response.code)
                }
            } catch (e: Exception) {
                lastError = AuthApiException(
                    "Network error while contacting server: ${e.localizedMessage?.take(120) ?: "Please check your internet connection."}",
                    lastHttpCode
                )
            }
        }
        return Result.failure(lastError ?: IllegalStateException(defaultError))
    }

    private class AuthApiException(message: String, val httpCode: Int? = null) : IllegalStateException(message)

    private fun postOperatorApi(pathSuffix: String, jsonBody: JSONObject): Result<JSONObject> {
        val body = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        var lastError: Exception? = null
        for (url in operatorApiUrls(pathSuffix)) {
            try {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .post(body)
                    .header("Accept", "application/json")
                applyOperatorAuthHeaders(requestBuilder)
                notifyHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        return Result.success(if (raw.isNotBlank()) JSONObject(raw) else JSONObject())
                    }
                    val msg = extractServerErrorMessage(raw, response.code, "Operator server error")
                    if (response.code in 400..499 && response.code != 404) {
                        return Result.failure(AuthApiException(msg, response.code))
                    }
                    lastError = AuthApiException(msg, response.code)
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        return Result.failure(lastError ?: IllegalStateException("Operator auth server unreachable."))
    }

    private fun getOperatorApi(pathSuffix: String = ""): Result<JSONObject> {
        var lastError: Exception? = null
        for (url in operatorApiUrls(pathSuffix)) {
            try {
                val requestBuilder = Request.Builder()
                    .url(url)
                    .get()
                    .header("Accept", "application/json")
                applyOperatorAuthHeaders(requestBuilder)
                notifyHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        return Result.success(if (raw.isNotBlank()) JSONObject(raw) else JSONObject())
                    }
                    val msg = extractServerErrorMessage(raw, response.code, "Operator server error")
                    if (response.code in 400..499 && response.code != 404) {
                        return Result.failure(AuthApiException(msg, response.code))
                    }
                    lastError = AuthApiException(msg, response.code)
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        return Result.failure(lastError ?: IllegalStateException("Operator auth server unreachable."))
    }

    suspend fun loginOperator(
        username: String,
        password: String,
        otp: String? = null,
        reqId: String? = null
    ): OperatorLoginResult = withContext(Dispatchers.IO) {
        val normalizedUser = username.trim().lowercase()
        if (normalizedUser.isBlank() || password.isBlank()) {
            return@withContext OperatorLoginResult.Error("Please enter Operator Username and Password.")
        }

        val deviceId = com.oneclick.adminsync.auth.OperatorSessionManager.getOrCreatePersistentDeviceId(appContext)
        val deviceName = com.oneclick.adminsync.auth.OperatorSessionManager.getDeviceDisplayName()

        val payload = JSONObject().apply {
            put("username", normalizedUser)
            put("password", password)
            put("takeover", true)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            val cleanOtp = otp?.filter { it.isDigit() }?.trim().orEmpty()
            if (cleanOtp.isNotBlank()) {
                put("otp", cleanOtp)
            }
            if (!reqId.isNullOrBlank()) {
                put("reqId", reqId.trim())
            }
        }

        val result = postAuthApi(
            path = "operator-login",
            jsonBody = payload,
            defaultError = "Invalid username or password"
        )

        result.fold(
            onSuccess = { json ->
                val dataObj = json.optJSONObject("data")
                val sessionObj = json.optJSONObject("session")
                val operatorObj = json.optJSONObject("operator") ?: json.optJSONObject("user")

                val operatorId = listOf(
                    json.optString("operatorId"),
                    json.optString("username"),
                    operatorObj?.optString("operatorId").orEmpty(),
                    operatorObj?.optString("username").orEmpty(),
                    dataObj?.optString("operatorId").orEmpty(),
                    dataObj?.optString("username").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    ?.trim()?.lowercase()
                    ?: normalizedUser

                val requiresDeviceOtp = json.optBoolean("requiresDeviceOtp", false) ||
                    json.optBoolean("requires_device_otp", false) ||
                    json.optBoolean("newDevice", false) ||
                    json.optBoolean("deviceVerificationRequired", false) ||
                    dataObj?.optBoolean("requiresDeviceOtp", false) == true ||
                    dataObj?.optBoolean("requires_device_otp", false) == true

                val otpRequired = requiresDeviceOtp ||
                    json.optBoolean("otpRequired", false) ||
                    json.optBoolean("requiresOtp", false) ||
                    dataObj?.optBoolean("otpRequired", false) == true ||
                    dataObj?.optBoolean("requiresOtp", false) == true

                if (otpRequired) {
                    val rawPhone = listOf(
                        json.optString("mobile"),
                        json.optString("phone"),
                        json.optString("maskedPhone"),
                        dataObj?.optString("mobile").orEmpty(),
                        dataObj?.optString("phone").orEmpty(),
                        dataObj?.optString("maskedPhone").orEmpty()
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()
                    val maskedPhone = FirebasePhoneOtpHelper.maskPhoneForDisplay(rawPhone)
                    val email = listOf(
                        json.optString("maskedEmail"),
                        json.optString("email"),
                        json.optString("registeredEmail"),
                        dataObj?.optString("maskedEmail").orEmpty(),
                        dataObj?.optString("email").orEmpty(),
                        dataObj?.optString("registeredEmail").orEmpty()
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()
                        ?: FirebasePhoneOtpHelper.OPERATOR_OTP_EMAIL
                    val challengeId = listOf(
                        json.optString("challengeId"),
                        json.optString("challenge_id"),
                        json.optString("deviceChallengeId"),
                        dataObj?.optString("challengeId").orEmpty(),
                        dataObj?.optString("challenge_id").orEmpty()
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()
                    val challengeReqId = listOf(
                        json.optString("reqId"),
                        json.optString("requestId"),
                        json.optString("otpSessionId"),
                        json.optString("deviceChallengeId"),
                        challengeId.orEmpty(),
                        dataObj?.optString("reqId").orEmpty(),
                        dataObj?.optString("requestId").orEmpty(),
                        dataObj?.optString("otpSessionId").orEmpty()
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()
                    val challengeToken = listOf(
                        json.optString("challengeToken"),
                        json.optString("verificationToken"),
                        json.optString("tempToken"),
                        json.optString("deviceToken"),
                        dataObj?.optString("challengeToken").orEmpty(),
                        dataObj?.optString("verificationToken").orEmpty(),
                        dataObj?.optString("tempToken").orEmpty()
                    ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()
                    val msg = if (requiresDeviceOtp) {
                        "A 6-digit security code has been sent via SMS ($maskedPhone) & Email ($email). Enter either code to authorize this device and sign out older sessions."
                    } else {
                        FirebasePhoneOtpHelper.formatDualChannelOtpMessage(maskedPhone, email)
                    }
                    return@fold OperatorLoginResult.OtpRequired(
                        operatorId = operatorId,
                        challengeId = challengeId ?: challengeReqId,
                        reqId = challengeReqId,
                        challengeToken = challengeToken,
                        requiresDeviceOtp = requiresDeviceOtp,
                        deviceName = deviceName,
                        rawPhone = FirebasePhoneOtpHelper.resolveE164Phone(rawPhone),
                        maskedPhone = maskedPhone,
                        email = email,
                        message = msg
                    )
                }

                val token = listOf(
                    json.optString("token"),
                    json.optString("sessionToken"),
                    json.optString("accessToken"),
                    json.optString("authToken"),
                    json.optString("jwt"),
                    dataObj?.optString("token").orEmpty(),
                    dataObj?.optString("sessionToken").orEmpty(),
                    dataObj?.optString("accessToken").orEmpty(),
                    sessionObj?.optString("token").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()

                val sessionId = listOf(
                    json.optString("activeSessionId"),
                    json.optString("active_session_id"),
                    json.optString("sessionId"),
                    json.optString("session_id"),
                    dataObj?.optString("activeSessionId").orEmpty(),
                    dataObj?.optString("sessionId").orEmpty(),
                    sessionObj?.optString("activeSessionId").orEmpty(),
                    sessionObj?.optString("sessionId").orEmpty(),
                    sessionObj?.optString("id").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()

                val message = json.optString("message").takeIf { it.isNotBlank() } ?: "Authenticated"

                OperatorLoginResult.Success(
                    operatorId = operatorId,
                    sessionToken = token,
                    sessionId = sessionId,
                    message = message
                )
            },
            onFailure = { err ->
                Log.w("OneClickRepo", "Operator login failed (status=${(err as? AuthApiException)?.httpCode ?: "network"})")
                OperatorLoginResult.Error(
                    message = err.message?.takeIf { it.isNotBlank() } ?: "Unable to verify credentials. Please try again.",
                    httpCode = (err as? AuthApiException)?.httpCode
                )
            }
        )
    }

    suspend fun verifyDeviceOtp(
        username: String,
        otp: String? = null,
        challengeId: String? = null,
        reqId: String? = null,
        challengeToken: String? = null,
        firebaseIdToken: String? = null
    ): OperatorLoginResult = withContext(Dispatchers.IO) {
        val normalizedUser = username.trim().lowercase()
        val cleanOtp = otp?.filter { it.isDigit() }?.trim().orEmpty()
        val cleanFirebaseToken = firebaseIdToken?.trim().orEmpty()
        if (cleanFirebaseToken.isBlank() && cleanOtp.length != 6) {
            return@withContext OperatorLoginResult.Error("Please enter the 6-digit security verification code.")
        }

        val deviceId = com.oneclick.adminsync.auth.OperatorSessionManager.getOrCreatePersistentDeviceId(appContext)
        val deviceName = com.oneclick.adminsync.auth.OperatorSessionManager.getDeviceDisplayName()

        val payload = JSONObject().apply {
            put("username", normalizedUser)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("takeover", true)
            if (cleanFirebaseToken.isNotBlank()) {
                put("firebaseIdToken", cleanFirebaseToken)
            }
            if (cleanOtp.length == 6) {
                put("otp", cleanOtp)
            }
            val effectiveChallengeId = challengeId?.trim()?.takeIf { it.isNotBlank() }
                ?: reqId?.trim()?.takeIf { it.isNotBlank() }
            if (!effectiveChallengeId.isNullOrBlank()) {
                put("challengeId", effectiveChallengeId)
            }
            if (!reqId.isNullOrBlank()) {
                put("reqId", reqId.trim())
                put("requestId", reqId.trim())
            }
            if (!challengeToken.isNullOrBlank()) {
                put("challengeToken", challengeToken.trim())
                put("verificationToken", challengeToken.trim())
            }
        }

        val result = postAuthApi(
            path = "verify-device-otp",
            jsonBody = payload,
            defaultError = "Invalid or expired security code. Please try again."
        )

        result.fold(
            onSuccess = { json ->
                val dataObj = json.optJSONObject("data")
                val sessionObj = json.optJSONObject("session")
                val operatorObj = json.optJSONObject("operator") ?: json.optJSONObject("user")

                val operatorId = listOf(
                    json.optString("operatorId"),
                    json.optString("username"),
                    operatorObj?.optString("operatorId").orEmpty(),
                    operatorObj?.optString("username").orEmpty(),
                    dataObj?.optString("operatorId").orEmpty(),
                    dataObj?.optString("username").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    ?.trim()?.lowercase()
                    ?: normalizedUser

                val token = listOf(
                    json.optString("token"),
                    json.optString("sessionToken"),
                    json.optString("accessToken"),
                    json.optString("authToken"),
                    json.optString("jwt"),
                    dataObj?.optString("token").orEmpty(),
                    dataObj?.optString("sessionToken").orEmpty(),
                    dataObj?.optString("accessToken").orEmpty(),
                    sessionObj?.optString("token").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()

                val sessionId = listOf(
                    json.optString("activeSessionId"),
                    json.optString("active_session_id"),
                    json.optString("sessionId"),
                    json.optString("session_id"),
                    dataObj?.optString("activeSessionId").orEmpty(),
                    dataObj?.optString("sessionId").orEmpty(),
                    sessionObj?.optString("activeSessionId").orEmpty(),
                    sessionObj?.optString("sessionId").orEmpty(),
                    sessionObj?.optString("id").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()

                val message = json.optString("message").takeIf { it.isNotBlank() }
                    ?: "Device authorized & older sessions signed out."

                OperatorLoginResult.Success(
                    operatorId = operatorId,
                    sessionToken = token,
                    sessionId = sessionId,
                    message = message
                )
            },
            onFailure = { err ->
                Log.w("OneClickRepo", "Device OTP verification failed (status=${(err as? AuthApiException)?.httpCode ?: "network"})")
                OperatorLoginResult.Error(
                    message = err.message?.takeIf { it.isNotBlank() } ?: "Could not verify device code. Please try again.",
                    httpCode = (err as? AuthApiException)?.httpCode
                )
            }
        )
    }

    suspend fun verifyOperatorCredentials(username: String, password: String): Boolean = withContext(Dispatchers.IO) {
        when (val result = loginOperator(username, password)) {
            is OperatorLoginResult.Success -> {
                if (!result.sessionToken.isNullOrBlank()) {
                    com.oneclick.adminsync.auth.OperatorSessionManager.saveServerSessionToken(appContext, result.sessionToken)
                }
                true
            }
            is OperatorLoginResult.OtpRequired, is OperatorLoginResult.Error -> false
        }
    }

    suspend fun verifyOperatorPassword(password: String): Boolean = withContext(Dispatchers.IO) {
        val operatorId = com.oneclick.adminsync.auth.OperatorSessionManager.getLocalOperatorId(appContext)
        verifyOperatorCredentials(operatorId, password)
    }

    suspend fun sendOperatorPasswordResetOtp(username: String = "oneclicknet"): OperatorOtpResult = withContext(Dispatchers.IO) {
        val normalizedUser = username.trim().lowercase().ifBlank { "oneclicknet" }
        val payload = JSONObject().apply {
            put("username", normalizedUser)
        }
        val result = postAuthApi(
            path = "operator-send-otp",
            jsonBody = payload,
            defaultError = "Could not send password reset OTP. Please try again."
        )
        result.fold(
            onSuccess = { json ->
                val dataObj = json.optJSONObject("data")
                val challengeId = listOf(
                    json.optString("challengeId"),
                    json.optString("challenge_id"),
                    dataObj?.optString("challengeId").orEmpty(),
                    dataObj?.optString("challenge_id").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()

                val reqId = listOf(
                    json.optString("reqId"),
                    json.optString("requestId"),
                    json.optString("otpSessionId"),
                    challengeId.orEmpty(),
                    dataObj?.optString("reqId").orEmpty(),
                    dataObj?.optString("requestId").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()

                val rawPhone = listOf(
                    json.optString("mobile"),
                    json.optString("phone"),
                    json.optString("registeredPhone"),
                    json.optString("registeredMobile"),
                    json.optString("maskedPhone"),
                    json.optString("sentTo"),
                    dataObj?.optString("mobile").orEmpty(),
                    dataObj?.optString("phone").orEmpty(),
                    dataObj?.optString("registeredPhone").orEmpty(),
                    dataObj?.optString("registeredMobile").orEmpty(),
                    dataObj?.optString("maskedPhone").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()

                val maskedPhone = FirebasePhoneOtpHelper.maskPhoneForDisplay(rawPhone)

                val email = listOf(
                    json.optString("maskedEmail"),
                    json.optString("email"),
                    json.optString("registeredEmail"),
                    json.optString("otpEmail"),
                    dataObj?.optString("maskedEmail").orEmpty(),
                    dataObj?.optString("email").orEmpty(),
                    dataObj?.optString("registeredEmail").orEmpty()
                ).firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim()
                    ?: FirebasePhoneOtpHelper.OPERATOR_OTP_EMAIL

                val message = FirebasePhoneOtpHelper.formatDualChannelOtpMessage(maskedPhone, email)

                OperatorOtpResult.Success(
                    challengeId = challengeId ?: reqId,
                    reqId = reqId,
                    rawPhone = FirebasePhoneOtpHelper.resolveE164Phone(rawPhone),
                    maskedPhone = maskedPhone,
                    email = email,
                    message = message
                )
            },
            onFailure = { err ->
                OperatorOtpResult.Error(
                    err.message?.takeIf { it.isNotBlank() } ?: "Could not send OTP. Please check your connection."
                )
            }
        )
    }

    suspend fun resetOperatorPasswordWithOtp(
        username: String,
        otp: String? = null,
        newPassword: String,
        challengeId: String? = null,
        reqId: String? = null,
        firebaseIdToken: String? = null
    ): OperatorResetPasswordResult = withContext(Dispatchers.IO) {
        val normalizedUser = username.trim().lowercase().ifBlank { "oneclicknet" }
        val cleanOtp = otp?.filter { it.isDigit() }?.trim().orEmpty()
        val cleanFirebaseToken = firebaseIdToken?.trim().orEmpty()
        if (cleanFirebaseToken.isBlank() && cleanOtp.length != 6) {
            return@withContext OperatorResetPasswordResult.Error("Please enter the valid 6-digit OTP.")
        }
        val policy = PasswordPolicy.validate(newPassword)
        if (!policy.isAllValid) {
            return@withContext OperatorResetPasswordResult.Error(
                policy.firstErrorMessage() ?: "Password does not meet security requirements."
            )
        }
        val payload = JSONObject().apply {
            put("username", normalizedUser)
            put("newPassword", newPassword)
            if (cleanFirebaseToken.isNotBlank()) {
                put("firebaseIdToken", cleanFirebaseToken)
            }
            if (cleanOtp.length == 6) {
                put("otp", cleanOtp)
            }
            val effectiveChallengeId = challengeId?.trim()?.takeIf { it.isNotBlank() }
                ?: reqId?.trim()?.takeIf { it.isNotBlank() }
            if (!effectiveChallengeId.isNullOrBlank()) {
                put("challengeId", effectiveChallengeId)
            }
            if (!reqId.isNullOrBlank()) {
                put("reqId", reqId.trim())
            }
        }
        val result = postAuthApi(
            path = "operator-reset-password",
            jsonBody = payload,
            defaultError = "Failed to reset operator password. Please verify the OTP and try again."
        )
        result.fold(
            onSuccess = { json ->
                val message = json.optString("message").takeIf { it.isNotBlank() }
                    ?: "Password updated successfully."
                OperatorResetPasswordResult.Success(message)
            },
            onFailure = { err ->
                OperatorResetPasswordResult.Error(
                    err.message?.takeIf { it.isNotBlank() } ?: "Failed to reset operator password. Please try again."
                )
            }
        )
    }

    suspend fun updateOperatorPassword(newPassword: String): Result<Unit> = withContext(Dispatchers.IO) {
        val policy = PasswordPolicy.validate(newPassword)
        if (!policy.isAllValid) {
            return@withContext Result.failure(
                IllegalArgumentException(policy.firstErrorMessage() ?: "Password does not meet security requirements.")
            )
        }
        val operatorId = com.oneclick.adminsync.auth.OperatorSessionManager.getLocalOperatorId(appContext)
        val payload = JSONObject().apply {
            put("action", "update_password")
            put("username", operatorId)
            put("newPassword", newPassword)
            put("resetChannel", "SERVER_API")
        }
        postOperatorApi("/password", payload).map { Unit }
    }

    suspend fun listOperatorsFromServer(): Result<List<OperatorAccountSummary>> = withContext(Dispatchers.IO) {
        getOperatorApi("").map { json ->
            val arr = json.optJSONArray("operators") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val opId = obj.optString("operatorId", obj.optString("username")).trim()
                    if (opId.isBlank()) continue
                    add(
                        OperatorAccountSummary(
                            operatorId = opId,
                            role = obj.optString("role", "operator").ifBlank { "operator" },
                            active = obj.optBoolean("active", true),
                            lastActiveMs = obj.optLong("lastActiveMs", 0L)
                        )
                    )
                }
            }
        }
    }

    suspend fun revokeOperatorSessionOnServer(targetOperatorId: String, reason: String = "Revoked by administrator"): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanId = targetOperatorId.trim()
        if (cleanId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Operator ID is required."))
        }
        val payload = JSONObject().apply {
            put("action", "revoke_session")
            put("operatorId", cleanId)
            put("reason", reason.trim())
        }
        postOperatorApi("/revoke", payload).map { Unit }
    }

    private fun extractBoolean(data: Map<String, Any?>, defaultVal: Boolean, vararg keys: String): Boolean {
        for (k in keys) {
            when (val raw = data[k]) {
                is Boolean -> return raw
                is String -> when (raw.trim().lowercase()) {
                    "true", "1", "on", "live", "enabled", "show", "visible" -> return true
                    "false", "0", "off", "hidden", "disabled", "hide" -> return false
                }
                is Number -> return raw.toInt() != 0
            }
        }
        return defaultVal
    }

    private fun parseModesMap(raw: Any?): GatewayModesState {
        val map = (raw as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v } ?: emptyMap()
        return GatewayModesState(
            upi = extractBoolean(map, true, "upi", "upiQr", "qr", "upiEnabled"),
            debitCard = extractBoolean(map, true, "debitCard", "debit_card", "debit", "debitCardEnabled"),
            creditCard = extractBoolean(map, true, "creditCard", "credit_card", "credit", "creditCardEnabled"),
            netBanking = extractBoolean(map, true, "netBanking", "net_banking", "netbanking", "netBankingEnabled"),
            payLater = extractBoolean(map, true, "payLater", "pay_later", "paylater", "bnpl", "payLaterEnabled")
        )
    }

    private fun extractGatewayEnabled(
        data: Map<String, Any?>,
        gatewaysMap: Map<*, *>?,
        key: PaymentGatewayKey,
        defaultVal: Boolean,
        vararg flatKeys: String
    ): Boolean {
        val gwEntry = gatewaysMap?.get(key.docKey) as? Map<*, *>
        if (gwEntry != null && gwEntry.containsKey("enabled")) {
            val gwEntryStrMap = gwEntry.entries.associate { (k, v) -> k.toString() to v }
            return extractBoolean(gwEntryStrMap, defaultVal, "enabled")
        }
        return extractBoolean(data, defaultVal, *flatKeys)
    }

    private fun extractGatewayModes(
        data: Map<String, Any?>,
        gatewaysMap: Map<*, *>?,
        key: PaymentGatewayKey
    ): GatewayModesState {
        val gwEntry = gatewaysMap?.get(key.docKey) as? Map<*, *>
        val nestedModes = gwEntry?.get("modes")
        if (nestedModes is Map<*, *>) {
            return parseModesMap(nestedModes)
        }
        val flatModes = data["${key.docKey}Modes"]
        if (flatModes is Map<*, *>) {
            return parseModesMap(flatModes)
        }
        return GatewayModesState()
    }

    fun observePaymentGatewaysConfig(): Flow<PaymentGatewaysConfig> = callbackFlow {
        val listener = db.collection("app_config").document("payment_gateways")
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e("OneClickRepo", "Error listening to app_config/payment_gateways", error)
                    return@addSnapshotListener
                }
                val data = snapshot?.data ?: emptyMap()
                val gatewaysMap = data["gateways"] as? Map<*, *>
                val updatedRaw = data["updatedAt"]
                val updatedTs = when (updatedRaw) {
                    is Timestamp -> updatedRaw
                    is Date -> Timestamp(updatedRaw)
                    else -> null
                }
                trySend(
                    PaymentGatewaysConfig(
                        payuEnabled = extractGatewayEnabled(
                            data, gatewaysMap, PaymentGatewayKey.PAYU, true,
                            "payu", "payuEnabled", "showPayu"
                        ),
                        paytmEnabled = extractGatewayEnabled(
                            data, gatewaysMap, PaymentGatewayKey.PAYTM, true,
                            "paytm", "paytmEnabled", "showPaytm"
                        ),
                        zaakpayEnabled = extractGatewayEnabled(
                            data, gatewaysMap, PaymentGatewayKey.ZAAKPAY, false,
                            "zaakpay", "zaakpayEnabled", "showZaakpay"
                        ),
                        easebuzzEnabled = extractGatewayEnabled(
                            data, gatewaysMap, PaymentGatewayKey.EASEBUZZ, true,
                            "easebuzz", "easebuzzEnabled", "showEasebuzz", "easebuzzUpi", "directUpi", "directUpiEnabled"
                        ),
                        razorpayEnabled = extractGatewayEnabled(
                            data, gatewaysMap, PaymentGatewayKey.RAZORPAY, true,
                            "razorpay", "razorpayEnabled", "showRazorpay"
                        ),
                        payuModes = extractGatewayModes(data, gatewaysMap, PaymentGatewayKey.PAYU),
                        paytmModes = extractGatewayModes(data, gatewaysMap, PaymentGatewayKey.PAYTM),
                        zaakpayModes = extractGatewayModes(data, gatewaysMap, PaymentGatewayKey.ZAAKPAY),
                        easebuzzModes = extractGatewayModes(data, gatewaysMap, PaymentGatewayKey.EASEBUZZ),
                        razorpayModes = extractGatewayModes(data, gatewaysMap, PaymentGatewayKey.RAZORPAY),
                        updatedAt = updatedTs,
                        updatedBy = extractString(data, "updatedBy").ifBlank { "oneclicknet" }
                    )
                )
            }

        awaitClose { listener.remove() }
    }

    suspend fun updatePaymentGateway(
        key: PaymentGatewayKey,
        enabled: Boolean,
        easebuzzUpiEnabled: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = hashMapOf<String, Any>(
                "gateways" to hashMapOf(
                    key.docKey to hashMapOf(
                        "enabled" to enabled
                    )
                ),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to "oneclicknet"
            )
            when (key) {
                PaymentGatewayKey.PAYU -> {
                    payload["payu"] = enabled
                    payload["payuEnabled"] = enabled
                }
                PaymentGatewayKey.PAYTM -> {
                    payload["paytm"] = enabled
                    payload["paytmEnabled"] = enabled
                }
                PaymentGatewayKey.ZAAKPAY -> {
                    payload["zaakpay"] = enabled
                    payload["zaakpayEnabled"] = enabled
                }
                PaymentGatewayKey.EASEBUZZ -> {
                    payload["easebuzz"] = enabled
                    payload["easebuzzEnabled"] = enabled
                    payload["directUpi"] = enabled && easebuzzUpiEnabled
                    payload["directUpiEnabled"] = enabled && easebuzzUpiEnabled
                }
                PaymentGatewayKey.RAZORPAY -> {
                    payload["razorpay"] = enabled
                    payload["razorpayEnabled"] = enabled
                }
            }
            db.collection("app_config").document("payment_gateways")
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to update payment gateway ${key.name}", e)
            Result.failure(e)
        }
    }

    suspend fun updatePaymentGatewayMode(
        key: PaymentGatewayKey,
        mode: PaymentModeKey,
        enabled: Boolean,
        gatewayMasterEnabled: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = hashMapOf<String, Any>(
                "gateways" to hashMapOf(
                    key.docKey to hashMapOf(
                        "modes" to hashMapOf(
                            mode.docKey to enabled
                        )
                    )
                ),
                "${key.docKey}Modes" to hashMapOf(
                    mode.docKey to enabled
                ),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to "oneclicknet"
            )
            if (key == PaymentGatewayKey.EASEBUZZ && mode == PaymentModeKey.UPI) {
                payload["directUpi"] = gatewayMasterEnabled && enabled
                payload["directUpiEnabled"] = gatewayMasterEnabled && enabled
            }
            db.collection("app_config").document("payment_gateways")
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to update ${key.docKey}.${mode.docKey}", e)
            Result.failure(e)
        }
    }

    suspend fun updateAllModesForGateway(
        key: PaymentGatewayKey,
        modes: GatewayModesState,
        gatewayMasterEnabled: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val modesMap = modes.toMap()
            val payload = hashMapOf<String, Any>(
                "gateways" to hashMapOf(
                    key.docKey to hashMapOf(
                        "modes" to modesMap
                    )
                ),
                "${key.docKey}Modes" to modesMap,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to "oneclicknet"
            )
            if (key == PaymentGatewayKey.EASEBUZZ) {
                payload["directUpi"] = gatewayMasterEnabled && modes.upi
                payload["directUpiEnabled"] = gatewayMasterEnabled && modes.upi
            }
            db.collection("app_config").document("payment_gateways")
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to update all modes for ${key.docKey}", e)
            Result.failure(e)
        }
    }

    suspend fun updateTransactionStatus(item: TransactionItem, newStatus: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            AlertStateStore.markDocSeen(appContext, item.collection, item.id, "txn_${item.collection}_${item.id}", "track_${item.displayTrackId}", "inv_${item.displayInvoiceNo}")
            val updates = if (item.collection == "bookings") {
                val base = mutableMapOf<String, Any>(
                    "paymentStatus" to newStatus,
                    "adminSeen" to true,
                    "adminSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMs" to System.currentTimeMillis()
                )
                if (item.status.equals("Pending", ignoreCase = true)) {
                    base["status"] = newStatus
                }
                base
            } else {
                mapOf(
                    "status" to newStatus,
                    "paymentStatus" to newStatus,
                    "adminSeen" to true,
                    "adminSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedAtMs" to System.currentTimeMillis()
                )
            }
            db.collection(item.collection).document(item.id)
                .set(updates, SetOptions.merge())
                .await()
            if (newStatus.trim().equals("Paid", ignoreCase = true)) {
                triggerReceiptAlertInBackground(
                    eventType = "payment_paid",
                    customerName = item.customerName,
                    userId = item.userId,
                    mobileNumber = item.mobileNumber,
                    invoiceNo = item.displayInvoiceNo,
                    amount = item.amount,
                    planName = item.planType,
                    gateway = item.displayGatewayMode,
                    utr = item.utrId,
                    trackId = item.displayTrackId,
                    status = "Paid"
                )
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateTransactionPaymentStatus(
        item: TransactionItem,
        newStatus: String,
        paymentMethod: String = "",
        utrId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanStatus = newStatus.trim()
            val cleanUtr = utrId.trim()
            AlertStateStore.markDocSeen(appContext, item.collection, item.id, "txn_${item.collection}_${item.id}", "track_${item.displayTrackId}", "inv_${item.displayInvoiceNo}")
            val updates = mutableMapOf<String, Any>(
                "status" to cleanStatus,
                "paymentStatus" to cleanStatus,
                "adminSeen" to true,
                "adminSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to System.currentTimeMillis()
            )
            if (paymentMethod.isNotBlank()) {
                updates["paymentMethod"] = paymentMethod.trim()
            }
            if (cleanUtr.isNotBlank()) {
                updates["utrId"] = cleanUtr
                updates["utr"] = cleanUtr
                updates["bankUtr"] = cleanUtr
            }
            var resolvedInvoiceNo = item.invoiceNo.trim()
            if (cleanStatus.equals("Paid", ignoreCase = true) && resolvedInvoiceNo.isBlank()) {
                val existing = findExistingPaymentByUtrOrTxn(
                    utr = cleanUtr.ifBlank { item.utrId },
                    txnid = item.id,
                    excludeDocId = item.id
                )
                resolvedInvoiceNo = existing?.second?.takeIf { it.isNotBlank() }
                    ?: generateUniqueInvoiceNo(excludeDocId = item.id)
                updates["invoiceNo"] = resolvedInvoiceNo
                updates["receiptNo"] = resolvedInvoiceNo
            }
            db.collection(item.collection).document(item.id)
                .set(updates, SetOptions.merge())
                .await()
            if (cleanStatus.equals("Paid", ignoreCase = true)) {
                val effectiveItem = item.copy(
                    invoiceNo = resolvedInvoiceNo.ifBlank { item.invoiceNo },
                    paymentMethod = paymentMethod.trim().ifBlank { item.paymentMethod },
                    utrId = cleanUtr.ifBlank { item.utrId },
                    status = "Paid",
                    paymentStatus = "Paid"
                )
                triggerReceiptAlertInBackground(
                    eventType = "payment_paid",
                    customerName = effectiveItem.customerName,
                    userId = effectiveItem.userId,
                    mobileNumber = effectiveItem.mobileNumber,
                    invoiceNo = effectiveItem.displayInvoiceNo,
                    amount = effectiveItem.amount,
                    planName = effectiveItem.planType,
                    gateway = effectiveItem.displayGatewayMode,
                    utr = effectiveItem.utrId,
                    trackId = effectiveItem.displayTrackId,
                    status = "Paid"
                )
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateTransactionUtrOnly(
        item: TransactionItem,
        newUtr: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanUtr = newUtr.trim()
        if (cleanUtr.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Bank UTR Number cannot be empty."))
        }
        try {
            val updates = hashMapOf<String, Any>(
                "utrId" to cleanUtr,
                "utr" to cleanUtr,
                "bankUtr" to cleanUtr,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to System.currentTimeMillis()
            )
            db.collection(item.collection).document(item.id)
                .set(updates, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Toggles a customer's KYC status in `(default)` Firestore DB (`customers` collection)
     * between `KYC Verified` (with `status = "Active"`) and `KYC Pending`.
     * When verified, automatically triggers `/api/send-receipt-alert` in the background.
     */
    suspend fun updateCustomerKycStatus(
        userId: String,
        mobileNumber: String,
        customerName: String,
        verified: Boolean,
        knownCustomerDocId: String = "",
        latestInvoiceNo: String = "",
        latestAmount: Double = 0.0,
        latestPlanName: String = "",
        latestGateway: String = "",
        latestUtr: String = "",
        latestTrackId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanUid = userId.trim()
        val cleanMob = mobileNumber.filter { it.isDigit() }.takeLast(10)
        val cleanName = customerName.trim().ifBlank { "Customer" }

        val kycLabel = if (verified) "KYC Verified" else "KYC Pending"
        val accountLabel = if (verified) "Active" else "Pending"

        val payload = hashMapOf<String, Any>(
            "kycStatus" to kycLabel,
            "kyc_status" to kycLabel,
            "kycVerified" to verified,
            "status" to accountLabel,
            "accountStatus" to accountLabel,
            "kycUpdatedAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
            "kycUpdatedBy" to "oneclicknet"
        )
        if (cleanUid.isNotBlank()) payload["userId"] = cleanUid
        if (cleanMob.isNotBlank()) {
            payload["mobileNumber"] = cleanMob
            payload["mobile"] = cleanMob
        }
        if (cleanName.isNotBlank()) payload["customerName"] = cleanName

        try {
            val targetDocId = when {
                knownCustomerDocId.isNotBlank() -> knownCustomerDocId
                else -> {
                    var matchedId = ""
                    if (cleanUid.isNotBlank()) {
                        val direct = db.collection("customers").document(cleanUid).get().await()
                        if (direct.exists()) {
                            matchedId = direct.id
                        } else {
                            val q = db.collection("customers").whereEqualTo("userId", cleanUid).limit(1).get().await()
                            matchedId = q.documents.firstOrNull()?.id.orEmpty()
                        }
                    }
                    if (matchedId.isBlank() && cleanMob.length >= 8) {
                        val qMob = db.collection("customers").whereEqualTo("mobileNumber", cleanMob).limit(1).get().await()
                        matchedId = qMob.documents.firstOrNull()?.id.orEmpty()
                        if (matchedId.isBlank()) {
                            val qMobAlt = db.collection("customers").whereEqualTo("mobile", cleanMob).limit(1).get().await()
                            matchedId = qMobAlt.documents.firstOrNull()?.id.orEmpty()
                        }
                    }
                    matchedId.ifBlank {
                        cleanUid.ifBlank { cleanMob.ifBlank { "cust_${System.currentTimeMillis()}" } }
                    }
                }
            }

            db.collection("customers")
                .document(targetDocId)
                .set(payload, SetOptions.merge())
                .await()

            if (verified) {
                triggerReceiptAlertInBackground(
                    eventType = "kyc_verified",
                    customerName = cleanName,
                    userId = cleanUid,
                    mobileNumber = cleanMob,
                    invoiceNo = latestInvoiceNo.trim(),
                    amount = latestAmount,
                    planName = latestPlanName,
                    gateway = latestGateway,
                    utr = latestUtr,
                    trackId = latestTrackId,
                    status = "KYC Verified",
                    kycStatus = "KYC Verified"
                )
            }

            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    enum class KycPhotoSlot(val storageKey: String, val label: String) {
        LIVE_PHOTO("live_photo", "Customer Live Photo"),
        ID_FRONT("id_front", "ID Proof Front"),
        ID_BACK("id_back", "ID Proof Back")
    }

    sealed interface KycImageInput {
        data class FromBitmap(val bitmap: Bitmap) : KycImageInput
        data class FromUri(val uri: Uri) : KycImageInput
        data class ExistingUrl(val url: String) : KycImageInput
    }

    data class CustomerKycSaveResult(
        val livePhotoUrl: String,
        val idFrontUrl: String,
        val idBackUrl: String,
        val kycStatus: String
    )

    /**
     * Compresses captured camera Bitmaps / gallery Uris into lightweight JPEG images,
     * uploads them to Firebase Storage under `customer_kyc/{userId}/`, and merges
     * KYC metadata + verification status (`kycStatus = "verified"` or `"pending"`)
     * into `(default)` Firestore DB `customers`.
     */
    suspend fun saveCustomerKycVerification(
        context: Context,
        entry: UnifiedCustomerEntry,
        idType: String,
        idLast4: String,
        livePhoto: KycImageInput?,
        idFront: KycImageInput?,
        idBack: KycImageInput?,
        markVerified: Boolean,
        onStatusProgress: (String) -> Unit = {}
    ): Result<CustomerKycSaveResult> = withContext(Dispatchers.IO) {
        try {
            val cleanUid = entry.userId.trim()
            val cleanMob = entry.mobile.filter { it.isDigit() }.takeLast(10)
            val cleanName = entry.name.trim().ifBlank { "Customer" }
            val cleanIdType = idType.trim().ifBlank { "Aadhaar" }
            val cleanLast4 = idLast4.filter { it.isDigit() }.takeLast(4)
            val storageUserKey = (cleanUid.ifBlank { cleanMob }.ifBlank { entry.id })
                .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
                .ifBlank { "cust_${System.currentTimeMillis()}" }

            suspend fun resolveSlotUrl(slot: KycPhotoSlot, input: KycImageInput?): String {
                return when (input) {
                    null -> ""
                    is KycImageInput.ExistingUrl -> UnifiedCustomerEntry.sanitizeHttpUrl(input.url)
                    is KycImageInput.FromBitmap -> {
                        withContext(Dispatchers.Main) {
                            onStatusProgress("Compressing & uploading ${slot.label}...")
                        }
                        val jpegBytes = compressBitmapToJpegBytes(input.bitmap)
                        uploadKycJpegBytes(
                            storageUserKey = storageUserKey,
                            slot = slot,
                            jpegBytes = jpegBytes
                        )
                    }
                    is KycImageInput.FromUri -> {
                        withContext(Dispatchers.Main) {
                            onStatusProgress("Compressing & uploading ${slot.label}...")
                        }
                        val jpegBytes = compressUriToJpegBytes(context, input.uri)
                        uploadKycJpegBytes(
                            storageUserKey = storageUserKey,
                            slot = slot,
                            jpegBytes = jpegBytes
                        )
                    }
                }
            }

            val finalLiveUrl = resolveSlotUrl(KycPhotoSlot.LIVE_PHOTO, livePhoto)
            val finalFrontUrl = resolveSlotUrl(KycPhotoSlot.ID_FRONT, idFront)
            val finalBackUrl = resolveSlotUrl(KycPhotoSlot.ID_BACK, idBack)

            withContext(Dispatchers.Main) {
                onStatusProgress("Saving KYC record to Firestore...")
            }

            val kycStatusValue = if (markVerified) "verified" else "pending"
            val payload = hashMapOf<String, Any>(
                "kycStatus" to kycStatusValue,
                "kyc_status" to kycStatusValue,
                "kycVerified" to markVerified,
                "kycIdType" to cleanIdType,
                "kyc_id_type" to cleanIdType,
                "kycDocumentType" to cleanIdType,
                "kycIdLast4" to cleanLast4,
                "kyc_id_last4" to cleanLast4,
                "kycUpdatedAt" to FieldValue.serverTimestamp(),
                "kycUpdatedBy" to "oneclicknet",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (cleanUid.isNotBlank()) payload["userId"] = cleanUid
            if (cleanMob.isNotBlank()) {
                payload["mobileNumber"] = cleanMob
                payload["mobile"] = cleanMob
            }
            if (cleanName.isNotBlank()) {
                payload["customerName"] = cleanName
                payload["name"] = cleanName
            }
            if (finalLiveUrl.isNotBlank()) {
                payload["kycLivePhotoUrl"] = finalLiveUrl
                payload["kyc_live_photo_url"] = finalLiveUrl
            }
            if (finalFrontUrl.isNotBlank()) {
                payload["kycIdFrontUrl"] = finalFrontUrl
                payload["kyc_id_front_url"] = finalFrontUrl
            }
            if (finalBackUrl.isNotBlank()) {
                payload["kycIdBackUrl"] = finalBackUrl
                payload["kyc_id_back_url"] = finalBackUrl
            }
            val primaryDocUrl = finalFrontUrl.ifBlank { finalLiveUrl }.ifBlank { finalBackUrl }
            if (primaryDocUrl.isNotBlank()) {
                payload["kycDocumentUrl"] = primaryDocUrl
            }
            if (markVerified) {
                payload["kycVerifiedAt"] = FieldValue.serverTimestamp()
                payload["status"] = "Active"
                payload["accountStatus"] = "Active"
            }

            val targetCustomerDocId = when {
                entry.collection == "customers" && entry.id.isNotBlank() -> entry.id
                else -> {
                    var matchedId = ""
                    if (cleanUid.isNotBlank()) {
                        val direct = db.collection("customers").document(cleanUid).get().await()
                        if (direct.exists()) {
                            matchedId = direct.id
                        } else {
                            val q = db.collection("customers").whereEqualTo("userId", cleanUid).limit(1).get().await()
                            matchedId = q.documents.firstOrNull()?.id.orEmpty()
                        }
                    }
                    if (matchedId.isBlank() && cleanMob.length >= 8) {
                        val qMob = db.collection("customers").whereEqualTo("mobileNumber", cleanMob).limit(1).get().await()
                        matchedId = qMob.documents.firstOrNull()?.id.orEmpty()
                        if (matchedId.isBlank()) {
                            val qMobAlt = db.collection("customers").whereEqualTo("mobile", cleanMob).limit(1).get().await()
                            matchedId = qMobAlt.documents.firstOrNull()?.id.orEmpty()
                        }
                    }
                    matchedId.ifBlank { storageUserKey }
                }
            }

            db.collection("customers")
                .document(targetCustomerDocId)
                .set(payload, SetOptions.merge())
                .await()

            if (entry.collection.isNotBlank() && entry.collection != "customers" && entry.id.isNotBlank()) {
                runCatching {
                    db.collection(entry.collection)
                        .document(entry.id)
                        .set(payload, SetOptions.merge())
                        .await()
                }
            }

            if (markVerified) {
                triggerReceiptAlertInBackground(
                    eventType = "kyc_verified",
                    customerName = cleanName,
                    userId = cleanUid.ifBlank { targetCustomerDocId },
                    mobileNumber = cleanMob,
                    invoiceNo = "",
                    amount = entry.amount,
                    planName = entry.planType,
                    gateway = "",
                    utr = "",
                    trackId = "",
                    status = "KYC Verified",
                    kycStatus = "KYC Verified"
                )
            }

            Result.success(
                CustomerKycSaveResult(
                    livePhotoUrl = finalLiveUrl,
                    idFrontUrl = finalFrontUrl,
                    idBackUrl = finalBackUrl,
                    kycStatus = kycStatusValue
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "saveCustomerKycVerification failed", e)
            Result.failure(e)
        }
    }

    private suspend fun uploadKycJpegBytes(
        storageUserKey: String,
        slot: KycPhotoSlot,
        jpegBytes: ByteArray
    ): String {
        val ts = System.currentTimeMillis()
        val storagePath = "customer_kyc/$storageUserKey/${slot.storageKey}_$ts.jpg"
        val fileRef = storage.reference.child(storagePath)
        val metadata = StorageMetadata.Builder()
            .setContentType("image/jpeg")
            .setCustomMetadata("uploadedBy", "oneclicknet")
            .setCustomMetadata("source", "OneClickAdmin_Sync")
            .setCustomMetadata("kycSlot", slot.storageKey)
            .build()
        fileRef.putBytes(jpegBytes, metadata).await()
        return fileRef.downloadUrl.await().toString()
    }

    private fun compressBitmapToJpegBytes(bitmap: Bitmap): ByteArray {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        val scaled = if (maxSide > 1280 && maxSide > 0) {
            val ratio = 1280f / maxSide.toFloat()
            val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
            val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
        if (scaled !== bitmap) scaled.recycle()
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) throw IllegalStateException("Unable to compress KYC photo.")
        return bytes
    }

    private fun compressUriToJpegBytes(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Selected file is not a valid image.")
        }
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 1600 || bounds.outHeight / sampleSize > 1600) {
            sampleSize *= 2
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(
                it,
                null,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        } ?: throw IllegalStateException("Unable to open selected gallery photo.")
        return try {
            compressBitmapToJpegBytes(decoded)
        } finally {
            decoded.recycle()
        }
    }

    suspend fun assignTechnician(
        collection: String,
        docId: String,
        customerName: String,
        userId: String,
        mobileNumber: String,
        technicianName: String,
        technicianPhone: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (collection != "bookings" && collection != "tickets") {
            return@withContext Result.failure(IllegalArgumentException("Technician assignment is supported for bookings and tickets only."))
        }
        val cleanName = technicianName.trim()
        val cleanPhone = technicianPhone.trim()
        if (cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter or select a technician name."))
        }
        try {
            val itemLabel = if (collection == "bookings") "new connection booking" else "support ticket"
            val phonePart = if (cleanPhone.isNotBlank()) " ($cleanPhone)" else ""
            val notifTitle = "👷 Technician Assigned"
            val notifBody = "Technician $cleanName$phonePart has been assigned to your $itemLabel."

            val updates = hashMapOf<String, Any>(
                "technicianStatus" to "Technician Assigned",
                "technicianName" to cleanName,
                "technicianPhone" to cleanPhone,
                "assignedTechnicianPhone" to cleanPhone,
                "technicianAssignedAt" to FieldValue.serverTimestamp(),
                "assignedBy" to "oneclicknet",
                "customerNotificationTitle" to notifTitle,
                "customerNotificationBody" to notifBody,
                "customerNotificationAt" to FieldValue.serverTimestamp()
            )
            db.collection(collection).document(docId).set(updates, SetOptions.merge()).await()

            try {
                db.collection("customer_notifications").add(
                    hashMapOf(
                        "collection" to collection,
                        "docId" to docId,
                        "userId" to userId,
                        "targetUserId" to userId,
                        "customerName" to customerName,
                        "mobileNumber" to mobileNumber,
                        "mobile" to mobileNumber,
                        "type" to "technician_assigned",
                        "technicianName" to cleanName,
                        "technicianPhone" to cleanPhone,
                        "title" to notifTitle,
                        "body" to notifBody,
                        "message" to notifBody,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (ce: CancellationException) {
                throw ce
            } catch (ne: Exception) {
                Log.w("OneClickRepo", "Non-fatal notification log error", ne)
            }

            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to assign technician on $collection/$docId", e)
            Result.failure(e)
        }
    }

    suspend fun verifyOtpAndComplete(
        collection: String,
        docId: String,
        enteredOtp: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (collection != "bookings" && collection != "tickets") {
            return@withContext Result.failure(IllegalArgumentException("OTP verification applies only to bookings and support tickets."))
        }
        val cleanEntered = enteredOtp.trim()
        if (cleanEntered.length != 4 || !cleanEntered.all { it.isDigit() }) {
            return@withContext Result.failure(IllegalArgumentException("Please enter the exact 4-digit customer OTP."))
        }

        try {
            val docRef = db.collection(collection).document(docId)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return@withContext Result.failure(IllegalStateException("Record not found in Firestore."))
            }

            val alreadyLocked = snapshot.getBoolean("otpLocked") == true || snapshot.getBoolean("otpVerified") == true
            if (alreadyLocked) {
                return@withContext Result.failure(IllegalStateException("This OTP has already been verified and locked."))
            }

            val data = snapshot.data ?: emptyMap()
            val rawOtp = data["completionOtp"]
            val serverOtp = when (rawOtp) {
                is String -> rawOtp.trim()
                is Number -> rawOtp.toLong().let { if (it >= 0) it.toString().padStart(4, '0') else "" }
                else -> ""
            }

            if (serverOtp.isBlank()) {
                return@withContext Result.failure(IllegalStateException("No completionOtp found on this record in Firestore."))
            }
            if (cleanEntered != serverOtp) {
                return@withContext Result.failure(IllegalArgumentException("Incorrect 4-digit OTP. Ask the customer for the exact code."))
            }

            val targetStatus = if (collection == "bookings") "Installed & Active" else "Resolved"
            val customerName = extractString(data, "customerName", "name", "fullName", "userName").ifBlank { "Customer" }
            val userId = extractString(data, "userId", "customerId", "uid", "accountId").ifBlank { docId }
            val mobile = extractString(data, "mobileNumber", "mobile", "phone", "phoneNumber")

            val notifTitle = if (collection == "bookings") {
                "✅ Connection Installed & Active!"
            } else {
                "✅ Support Ticket Resolved!"
            }
            val notifBody = if (collection == "bookings") {
                "Hi $customerName, your OneClick Fiber connection is now Installed & Active! Thank you for choosing OneClick Internet."
            } else {
                "Hi $customerName, your support ticket has been verified with OTP and marked Resolved."
            }

            AlertStateStore.markDocSeen(appContext, collection, docId)
            val updates = hashMapOf<String, Any>(
                "status" to targetStatus,
                (if (collection == "bookings") "bookingStatus" else "ticketStatus") to targetStatus,
                "technicianStatus" to "Completed",
                "adminSeen" to true,
                "adminSeenAt" to FieldValue.serverTimestamp(),
                "completionOtp" to "",
                "otpVerified" to true,
                "otpLocked" to true,
                "otpVerifiedAt" to FieldValue.serverTimestamp(),
                (if (collection == "bookings") "completedAt" else "resolvedAt") to FieldValue.serverTimestamp(),
                (if (collection == "bookings") "completedBy" else "resolvedBy") to "oneclicknet",
                "customerNotificationTitle" to notifTitle,
                "customerNotificationBody" to notifBody,
                "customerNotificationAt" to FieldValue.serverTimestamp()
            )
            docRef.set(updates, SetOptions.merge()).await()

            try {
                db.collection("customer_notifications").add(
                    hashMapOf(
                        "collection" to collection,
                        "docId" to docId,
                        "userId" to userId,
                        "targetUserId" to userId,
                        "customerName" to customerName,
                        "mobileNumber" to mobile,
                        "mobile" to mobile,
                        "type" to if (collection == "bookings") "booking_installed" else "ticket_resolved",
                        "status" to targetStatus,
                        "title" to notifTitle,
                        "body" to notifBody,
                        "message" to notifBody,
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (ce: CancellationException) {
                throw ce
            } catch (ne: Exception) {
                Log.w("OneClickRepo", "Non-fatal customer notification write error", ne)
            }

            Result.success(targetStatus)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "OTP verification failed on $collection/$docId", e)
            Result.failure(e)
        }
    }

    private suspend fun findExistingPaymentByUtrOrTxn(
        utr: String,
        txnid: String = "",
        excludeDocId: String = ""
    ): Pair<String, String>? {
        val candidates = listOf(utr.trim(), txnid.trim()).filter { it.isNotBlank() }.distinct()
        val fields = listOf("utr", "utrId", "bankUtr", "txnid")
        for (value in candidates) {
            for (field in fields) {
                val snap = try {
                    db.collection("payments")
                        .whereEqualTo(field, value)
                        .limit(3)
                        .get()
                        .await()
                } catch (_: Exception) {
                    null
                } ?: continue
                for (doc in snap.documents) {
                    if (excludeDocId.isNotBlank() && doc.id == excludeDocId) continue
                    val inv = doc.getString("invoiceNo")?.takeIf { it.isNotBlank() }
                        ?: doc.getString("receiptNo")?.takeIf { it.isNotBlank() }
                        ?: ""
                    return doc.id to inv
                }
            }
        }
        return null
    }

    private suspend fun isInvoiceNoTaken(invoiceNo: String, excludeDocId: String = ""): Boolean {
        if (invoiceNo.isBlank()) return true
        for (col in listOf("payments", "extra_bills")) {
            for (field in listOf("invoiceNo", "receiptNo")) {
                val snap = try {
                    db.collection(col)
                        .whereEqualTo(field, invoiceNo)
                        .limit(3)
                        .get()
                        .await()
                } catch (_: Exception) {
                    null
                } ?: continue
                if (snap.documents.any { excludeDocId.isBlank() || it.id != excludeDocId }) {
                    return true
                }
            }
        }
        return false
    }

    private suspend fun isUtrTaken(utr: String): Boolean {
        if (utr.isBlank()) return true
        for (col in listOf("extra_bills", "payments")) {
            for (field in listOf("utrId", "utr", "bankUtr")) {
                val snap = try {
                    db.collection(col)
                        .whereEqualTo(field, utr)
                        .limit(2)
                        .get()
                        .await()
                } catch (_: Exception) {
                    null
                } ?: continue
                if (!snap.isEmpty) return true
            }
        }
        return false
    }

    suspend fun generateUnique12DigitUtr(): String {
        repeat(8) {
            val candidate = BroadbandPlanCatalog.generateRandom12DigitUtr()
            if (!isUtrTaken(candidate)) return candidate
        }
        return BroadbandPlanCatalog.generateRandom12DigitUtr()
    }

    suspend fun generateUniqueInvoiceNo(
        preferred: String = "",
        excludeDocId: String = ""
    ): String {
        val cleaned = preferred.trim().uppercase(Locale.ROOT)
        if (Regex("^OCF-INV-\\d{8}-\\d{6}$").matches(cleaned) && !isInvoiceNoTaken(cleaned, excludeDocId)) {
            return cleaned
        }
        repeat(10) {
            val candidate = com.oneclick.adminsync.pdf.InvoicePdfHelper.generateCandidateInvoiceNo()
            if (!isInvoiceNoTaken(candidate, excludeDocId)) {
                return candidate
            }
        }
        return com.oneclick.adminsync.pdf.InvoicePdfHelper.generateCandidateInvoiceNo()
    }

    suspend fun addTransaction(item: TransactionItem): Result<TransactionItem> = withContext(Dispatchers.IO) {
        try {
            val refId = item.utrId.trim().ifBlank {
                "${item.paymentMethod.uppercase().replace(" ", "")}-${System.currentTimeMillis().toString().takeLast(6)}"
            }
            // Prevent duplicate invoices if this UTR was already recorded in Firestore payments
            val existingMatch = if (item.collection == "payments" && item.utrId.isNotBlank()) {
                findExistingPaymentByUtrOrTxn(utr = item.utrId)
            } else null
            if (existingMatch != null) {
                val (existingId, existingInv) = existingMatch
                val reusedInv = existingInv.ifBlank { generateUniqueInvoiceNo(excludeDocId = existingId) }
                return@withContext Result.success(
                    item.copy(
                        id = existingId,
                        invoiceNo = reusedInv,
                        utrId = refId,
                        speedOrValidity = item.displayValidity
                    )
                )
            }

            val invoiceNumber = generateUniqueInvoiceNo(preferred = item.invoiceNo)
            val payload = hashMapOf<String, Any>(
                "invoiceNo" to invoiceNumber,
                "receiptNo" to invoiceNumber,
                "customerName" to item.customerName,
                "mobileNumber" to item.mobileNumber,
                "mobile" to item.mobileNumber,
                "userId" to item.userId,
                "customerAddress" to item.customerAddress,
                "address" to item.customerAddress,
                "planType" to item.planType,
                "planName" to item.planType,
                "itemName" to item.planType,
                "description" to item.description,
                "speedOrValidity" to item.displayValidity,
                "validityDays" to item.validityDays,
                "amount" to item.amount,
                "gstApplicable" to false,
                "gstNote" to "GST: Not Applicable (All-Inclusive)",
                "paymentMethod" to item.paymentMethod,
                "paymentMode" to item.paymentMethod,
                "utrId" to refId,
                "utr" to refId,
                "bankUtr" to refId,
                "bankRefNo" to refId,
                "transactionId" to refId,
                "timestamp" to item.timestamp,
                "createdAt" to FieldValue.serverTimestamp(),
                "status" to item.status,
                "paymentStatus" to item.status,
                "operatorId" to item.operatorId,
                "billCategory" to item.billCategory,
                "isCustomBill" to item.isCustomBill,
                "isExtraBill" to item.isExtraBill,
                "excludeFromCollection" to item.excludeFromCollection,
                "adminSeen" to true,
                "source" to item.source
            )
            val docRef = db.collection(item.collection).add(payload).await()
            AlertStateStore.markDocSeen(appContext, item.collection, docRef.id, "inv_$invoiceNumber")
            val saved = item.copy(
                id = docRef.id,
                invoiceNo = invoiceNumber,
                utrId = refId,
                speedOrValidity = item.displayValidity,
                adminSeen = true
            )
            if (saved.isPaid) {
                triggerReceiptAlertInBackground(
                    eventType = "payment_paid",
                    customerName = saved.customerName,
                    userId = saved.userId,
                    mobileNumber = saved.mobileNumber,
                    invoiceNo = saved.displayInvoiceNo,
                    amount = saved.amount,
                    planName = saved.planType,
                    gateway = saved.displayGatewayMode,
                    utr = saved.utrId,
                    trackId = saved.displayTrackId,
                    status = "Paid"
                )
            }
            Result.success(saved)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches active broadband plans from Firestore `(default)` DB (`plans` / `broadband_plans`)
     * when present, falling back to `BroadbandPlanCatalog.DEFAULT_PLANS` so plan dropdowns
     * are always populated with speed, validity days, and amount.
     */
    suspend fun fetchActiveBroadbandPlans(): List<BroadbandPlanOption> = withContext(Dispatchers.IO) {
        for (col in listOf("plans", "broadband_plans")) {
            try {
                val snap = db.collection(col).get().await()
                if (!snap.isEmpty) {
                    val mapped = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val active = (data["active"] as? Boolean)
                            ?: (data["isActive"] as? Boolean)
                            ?: true
                        if (!active) return@mapNotNull null
                        val name = extractString(data, "name", "planName", "plan_name", "title").ifBlank { doc.id }
                        val speed = extractString(data, "speed", "speedLabel").ifBlank {
                            val mbps = extractDouble(data["speedMbps"] ?: data["mbps"]).toInt()
                            if (mbps > 0) "$mbps Mbps" else ""
                        }
                        val validity = extractDouble(data["validityDays"] ?: data["validity_days"] ?: data["validity"] ?: data["days"]).toInt()
                            .takeIf { it > 0 } ?: 30
                        val amount = extractDouble(data["amount"] ?: data["price"] ?: data["monthlyPrice"] ?: data["rate"])
                        if (amount <= 0.0) return@mapNotNull null
                        BroadbandPlanOption(
                            id = doc.id,
                            name = name,
                            speed = speed.ifBlank { "Broadband" },
                            validityDays = validity,
                            amount = amount,
                            active = true
                        )
                    }.sortedWith(compareBy<BroadbandPlanOption> { it.amount }.thenBy { it.validityDays })
                    if (mapped.isNotEmpty()) return@withContext mapped
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Fall through to next source / default catalog
            }
        }
        BroadbandPlanCatalog.DEFAULT_PLANS
    }

    /**
     * Home Dashboard — "Create Customer ID (By Admin)" workflow:
     * 1) Saves customer in Firestore `customers` with BOTH camelCase & snake_case fields
     *    (`userId`/`user_id`, `customerName`/`customer_name`, `mobile`, `address`,
     *    `planName`/`plan_name`, `expiryDate`/`expiry_date`, `createdBy: "admin"`).
     * 2) Saves the paid transaction in Firestore `payments` with `status: "completed"`,
     *    `paymentStatus: "Paid"`, `isExtraBill: false`, `excludeFromCollection: false`
     *    so it IS counted in Today & Month Collection totals and syncs live to Website & Customer App.
     * Returns the saved `TransactionItem` ready for immediate A4 PDF Receipt generation & sharing.
     */
    suspend fun createCustomerByAdmin(
        customerName: String,
        userId: String,
        mobile: String,
        address: String,
        plan: BroadbandPlanOption,
        paymentMode: String,
        activationDateIso: String = BroadbandPlanCatalog.todayIsoDate(),
        expiryDateIso: String = "",
        splitterBox: SplitterBox? = null,
        splitterPort: Int = 0
    ): Result<TransactionItem> = withContext(Dispatchers.IO) {
        try {
            val cleanName = customerName.trim()
            val cleanUserId = userId.trim().replace("/", "_")
            val cleanMobile = normalizeCanonicalMobile(mobile)
            val cleanAddress = address.trim()
            val cleanMode = paymentMode.trim().ifBlank { "UPI" }

            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Customer Name is required."))
            }
            if (cleanUserId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("User ID is required."))
            }
            if (cleanMobile.length != 10) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid 10-digit Mobile Number."))
            }
            if (cleanAddress.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Full Address is required."))
            }

            val startDateStr = BroadbandPlanCatalog.toIsoDate(activationDateIso, fallbackToday = true)
            val expiryDateStr = if (expiryDateIso.isNotBlank()) {
                BroadbandPlanCatalog.toIsoDate(expiryDateIso, fallbackToday = false)
            } else {
                BroadbandPlanCatalog.calculateExpiryDate(startDateStr, plan.validityDays)
            }.ifBlank {
                BroadbandPlanCatalog.calculateExpiryDate(startDateStr, plan.validityDays)
            }

            val nowMs = System.currentTimeMillis()
            val nowTs = Timestamp.now()
            val invoiceNumber = generateUniqueInvoiceNo()
            val suffix = invoiceNumber.filter { it.isLetterOrDigit() }.takeLast(5).ifBlank { (10000..99999).random().toString() }
            val trackId = "NEW/$suffix"
            val refId = "${cleanMode.uppercase(Locale.ROOT).replace(" ", "")}-${nowMs.toString().takeLast(6)}"

            val customerPayload = hashMapOf<String, Any>(
                "userId" to cleanUserId,
                "user_id" to cleanUserId,
                "customerId" to cleanUserId,
                "customerName" to cleanName,
                "customer_name" to cleanName,
                "name" to cleanName,
                "mobile" to cleanMobile,
                "mobileNumber" to cleanMobile,
                "phone" to cleanMobile,
                "address" to cleanAddress,
                "fullAddress" to cleanAddress,
                "planName" to plan.name,
                "plan_name" to plan.name,
                "planType" to plan.name,
                "speed" to plan.speed,
                "speedOrValidity" to plan.speedAndValidityLabel,
                "validityDays" to plan.validityDays,
                "amount" to plan.amount,
                "expiryDate" to expiryDateStr,
                "expiry_date" to expiryDateStr,
                "serviceStartDate" to startDateStr,
                "serviceEndDate" to expiryDateStr,
                "paymentMode" to cleanMode,
                "paymentMethod" to cleanMode,
                "accountStatus" to "Active",
                "status" to "Active",
                "createdBy" to "admin",
                "source" to "AdminSync",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "timestamp" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs
            )
            if (splitterBox != null && (splitterBox.id.isNotBlank() || splitterBox.boxCode.isNotBlank())) {
                customerPayload["splitterBoxId"] = splitterBox.id
                customerPayload["splitterBoxCode"] = splitterBox.displayCode
                customerPayload["splitterPort"] = splitterPort.coerceIn(0, splitterBox.totalPorts)
                if (splitterBox.olt.isNotBlank()) customerPayload["oltPort"] = splitterBox.olt
                if (splitterBox.pon.isNotBlank()) customerPayload["ponPort"] = splitterBox.pon
            }

            val paymentDocRef = db.collection("payments").document()
            val paymentPayload = hashMapOf<String, Any>(
                "invoiceNo" to invoiceNumber,
                "receiptNo" to invoiceNumber,
                "trackId" to trackId,
                "userId" to cleanUserId,
                "user_id" to cleanUserId,
                "customerName" to cleanName,
                "customer_name" to cleanName,
                "mobile" to cleanMobile,
                "mobileNumber" to cleanMobile,
                "customerAddress" to cleanAddress,
                "address" to cleanAddress,
                "planName" to plan.name,
                "plan_name" to plan.name,
                "planType" to plan.name,
                "itemName" to plan.name,
                "speed" to plan.speed,
                "speedOrValidity" to plan.speedAndValidityLabel,
                "validityDays" to plan.validityDays,
                "amount" to plan.amount,
                "serviceStartDate" to startDateStr,
                "serviceEndDate" to expiryDateStr,
                "expiryDate" to expiryDateStr,
                "expiry_date" to expiryDateStr,
                "paymentMethod" to cleanMode,
                "paymentMode" to cleanMode,
                "gateway" to cleanMode,
                "utrId" to refId,
                "utr" to refId,
                "bankUtr" to refId,
                "bankRefNo" to refId,
                "transactionId" to refId,
                "status" to "completed",
                "paymentStatus" to "Paid",
                "isExtraBill" to false,
                "excludeFromCollection" to false,
                "isCustomBill" to false,
                "isTestPayment" to false,
                "isTest" to false,
                "adminSeen" to true,
                "createdBy" to "admin",
                "operatorId" to "oneclicknet",
                "billCategory" to "New Customer ID (Admin)",
                "source" to "AdminSync",
                "gstApplicable" to false,
                "gstNote" to "GST: Not Applicable (All-Inclusive)",
                "timestamp" to nowTs,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to nowMs
            )

            customerPayload["isDeleted"] = false
            val customerRef = db.collection("customers").document(cleanUserId)
            db.runTransaction { tx ->
                val existing = tx.get(customerRef)
                if (existing.exists()) {
                    val wasSoftDeleted = existing.getBoolean("isDeleted") == true || existing.getBoolean("deletedByAdmin") == true
                    if (wasSoftDeleted) {
                        throw IllegalStateException("Customer ID '$cleanUserId' is archived/deleted. Restore it before creating a duplicate.")
                    }
                }
                tx.set(customerRef, customerPayload, SetOptions.merge())
                tx.set(paymentDocRef, paymentPayload)
            }.await()

            AlertStateStore.markDocSeen(
                appContext,
                "payments",
                paymentDocRef.id,
                "track_$trackId",
                "inv_$invoiceNumber"
            )
            AlertStateStore.markDocSeen(appContext, "customers", cleanUserId, "entry_customers_$cleanUserId")

            val savedTxn = TransactionItem(
                id = paymentDocRef.id,
                collection = "payments",
                customerName = cleanName,
                mobileNumber = cleanMobile,
                userId = cleanUserId,
                customerAddress = cleanAddress,
                planType = plan.name,
                description = "Admin Created Customer ID • Valid till $expiryDateStr",
                speedOrValidity = plan.speedAndValidityLabel,
                validityDays = plan.validityDays,
                amount = plan.amount,
                paymentMethod = cleanMode,
                gateway = cleanMode,
                utrId = refId,
                invoiceNo = invoiceNumber,
                trackId = trackId,
                timestamp = nowTs,
                status = "completed",
                paymentStatus = "Paid",
                operatorId = "oneclicknet",
                billCategory = "New Customer ID (Admin)",
                isCustomBill = false,
                isExtraBill = false,
                excludeFromCollection = false,
                isTest = false,
                source = "AdminSync",
                serviceStartDate = startDateStr,
                serviceEndDate = expiryDateStr,
                createdAtMs = nowMs,
                adminSeen = true
            )

            triggerReceiptAlertInBackground(
                eventType = "payment_paid",
                customerName = savedTxn.customerName,
                userId = savedTxn.userId,
                mobileNumber = savedTxn.mobileNumber,
                invoiceNo = savedTxn.displayInvoiceNo,
                amount = savedTxn.amount,
                planName = savedTxn.planType,
                gateway = savedTxn.displayGatewayMode,
                utr = savedTxn.utrId,
                trackId = savedTxn.displayTrackId,
                status = "Paid"
            )

            Result.success(savedTxn)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "createCustomerByAdmin failed", e)
            Result.failure(e)
        }
    }

    /**
     * Creates a new Customer profile in Firestore `customers/{userId}` or edits an existing
     * customer/booking document to update name, 10-digit mobile number, address, broadband plan,
     * expiry date, account status, and optional ONU MAC without generating a payment invoice.
     */
    suspend fun addOrUpdateCustomerProfile(
        existingEntry: UnifiedCustomerEntry?,
        customerName: String,
        userId: String,
        mobile: String,
        area: String,
        address: String,
        plan: BroadbandPlanOption,
        expiryDateIso: String,
        accountStatus: String,
        onuMac: String = "",
        splitterBox: SplitterBox? = null,
        splitterPort: Int = 0,
        updateUlkaTv: Boolean = false,
        ulkaTvActive: Boolean = false,
        ulkaSubscriberId: String = "",
        ulkaBoxMac: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanName = customerName.trim()
            val cleanUserId = userId.trim().replace("/", "_")
            val cleanMobile = mobile.filter { it.isDigit() }.takeLast(10)
            val cleanArea = area.trim()
            val cleanAddress = address.trim()
            val cleanStatus = accountStatus.trim().ifBlank { "Active" }
            val cleanExpiry = if (expiryDateIso.isNotBlank()) {
                BroadbandPlanCatalog.toIsoDate(expiryDateIso, fallbackToday = false).ifBlank { expiryDateIso.trim() }
            } else {
                ""
            }
            val cleanMac = if (onuMac.isNotBlank()) OltOnuItem.normalizeMacAddress(onuMac) else ""

            if (cleanName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Customer Name is required."))
            }
            if (cleanUserId.isBlank() && (existingEntry == null || existingEntry.id.isBlank())) {
                return@withContext Result.failure(IllegalArgumentException("User ID is required."))
            }
            if (cleanMobile.length != 10) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid 10-digit Mobile Number."))
            }

            val isNew = existingEntry == null || existingEntry.id.isBlank()
            val targetCollection = existingEntry?.collection?.ifBlank { "customers" } ?: "customers"
            val targetDocId = if (isNew) cleanUserId else existingEntry!!.id.trim()
            val effectiveUserId = cleanUserId.ifBlank { targetDocId }
            val nowMs = System.currentTimeMillis()

            val payload = hashMapOf<String, Any>(
                "userId" to effectiveUserId,
                "user_id" to effectiveUserId,
                "customerId" to effectiveUserId,
                "customerName" to cleanName,
                "customer_name" to cleanName,
                "name" to cleanName,
                "mobile" to cleanMobile,
                "mobileNumber" to cleanMobile,
                "phone" to cleanMobile,
                "phoneNumber" to cleanMobile,
                "area" to cleanArea,
                "address" to cleanAddress,
                "fullAddress" to cleanAddress,
                "planName" to plan.name,
                "plan_name" to plan.name,
                "planType" to plan.name,
                "speed" to plan.speed,
                "speedOrValidity" to plan.speedAndValidityLabel,
                "validityDays" to plan.validityDays,
                "amount" to plan.amount,
                "expiryDate" to cleanExpiry,
                "expiry_date" to cleanExpiry,
                "serviceEndDate" to cleanExpiry,
                "validTill" to cleanExpiry,
                "accountStatus" to cleanStatus,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs,
                "updatedBy" to "admin"
            )
            if (targetCollection == "customers") {
                payload["status"] = cleanStatus
            }
            if (cleanMac.isNotBlank() && !cleanMac.equals("N/A", ignoreCase = true)) {
                payload["onuMac"] = cleanMac
                payload["onu_mac"] = cleanMac
            }
            if (splitterBox != null && (splitterBox.id.isNotBlank() || splitterBox.boxCode.isNotBlank())) {
                payload["splitterBoxId"] = splitterBox.id
                payload["splitterBoxCode"] = splitterBox.displayCode
                payload["splitterPort"] = splitterPort.coerceIn(0, splitterBox.totalPorts)
                if (splitterBox.olt.isNotBlank()) payload["oltPort"] = splitterBox.olt
                if (splitterBox.pon.isNotBlank()) payload["ponPort"] = splitterBox.pon
            } else if (!isNew && existingEntry?.hasSplitterAssigned == true && splitterBox == null) {
                payload["splitterBoxId"] = ""
                payload["splitterBoxCode"] = ""
                payload["splitterPort"] = 0
            }
            if (updateUlkaTv) {
                payload["ulkaTvActive"] = ulkaTvActive
                payload["ulkaSubscriberId"] = ulkaSubscriberId.trim()
                payload["ulkaBoxMac"] = ulkaBoxMac.trim().uppercase(Locale.ROOT)
                if (ulkaTvActive) {
                    payload["ulkaActivatedAt"] = FieldValue.serverTimestamp()
                }
            }
            if (isNew) {
                payload["createdBy"] = "admin"
                payload["source"] = "AdminSync"
                payload["adminSeen"] = true
                payload["createdAt"] = FieldValue.serverTimestamp()
                payload["timestamp"] = FieldValue.serverTimestamp()
            }

            db.collection(targetCollection)
                .document(targetDocId)
                .set(payload, SetOptions.merge())
                .await()

            AlertStateStore.markDocSeen(
                appContext,
                targetCollection,
                targetDocId,
                "entry_${targetCollection}_$targetDocId"
            )

            Result.success(targetDocId)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "addOrUpdateCustomerProfile failed", e)
            Result.failure(e)
        }
    }

    /**
     * Extra Bill Dialog — Non-Collection A4 PDF Only:
     * Saves strictly into Firestore `extra_bills` collection with
     * `isExtraBill: true` and `excludeFromCollection: true` so Today Collection
     * and Month Collection totals strictly exclude Extra Bills.
     */
    suspend fun createExtraBill(item: TransactionItem): Result<TransactionItem> = withContext(Dispatchers.IO) {
        try {
            val nowMs = System.currentTimeMillis()
            val nowTs = Timestamp.now()
            val cleanUtr = item.utrId.trim()
            val isOnline = !item.paymentMethod.equals("Cash", ignoreCase = true)
            if (isOnline && cleanUtr.isNotBlank() && (cleanUtr.length != 12 || !cleanUtr.all { it.isDigit() })) {
                return@withContext Result.failure(
                    IllegalArgumentException("Online/UPI payments require a strict 12-digit numeric UTR.")
                )
            }
            val invoiceNumber = if (item.invoiceNo.matches(Regex("^OCI-\\d{4}-\\d{4,}$"))) {
                item.invoiceNo
            } else {
                generateNextInvoiceNumber()
            }
            val suffix = invoiceNumber.filter { it.isLetterOrDigit() }.takeLast(5).ifBlank { (10000..99999).random().toString() }
            val trackId = "BB/$suffix"
            val resolvedPaid = if (item.paidAmount >= 0.0) item.paidAmount.coerceIn(0.0, item.amount) else item.amount
            val resolvedBalance = (item.amount - resolvedPaid).coerceAtLeast(0.0)
            val statusLabel = if (resolvedBalance > 0.0) "Partial" else item.status.ifBlank { "Paid" }
            val refId = cleanUtr.ifBlank { if (isOnline) "" else "CASH-$suffix" }

            val resolvedRouter = BroadbandPlanCatalog.resolveRouterOption(item.routerModel, item.routerCategory)
            val routerCat = if (resolvedRouter.isNone) "" else resolvedRouter.category
            val routerMod = if (resolvedRouter.isNone) "" else resolvedRouter.modelName
            val routerSup = if (resolvedRouter.isNone) "" else BroadbandPlanCatalog.ROUTER_SUPPLIER_LABEL

            val docRef = db.collection("billing_ledger").document()
            val utrRef = if (isOnline && cleanUtr.length == 12) db.collection("used_utrs").document(cleanUtr) else null
            val cleanMob = normalizeCanonicalMobile(item.mobileNumber)

            val payload = hashMapOf<String, Any>(
                "id" to docRef.id,
                "invoiceNo" to invoiceNumber,
                "receiptNo" to invoiceNumber,
                "trackId" to trackId,
                "customerName" to item.customerName.trim(),
                "customer_name" to item.customerName.trim(),
                "mobileNumber" to cleanMob,
                "mobile" to cleanMob,
                "userId" to item.userId.trim(),
                "user_id" to item.userId.trim(),
                "customerAddress" to item.customerAddress.trim(),
                "address" to item.customerAddress.trim(),
                "planType" to item.planType.trim(),
                "planName" to item.planType.trim(),
                "planSpeed" to item.planType.trim(),
                "baseMonths" to item.baseMonths.coerceAtLeast(1),
                "extraFreeMonths" to item.extraFreeMonths.coerceAtLeast(0),
                "totalValidityDays" to item.validityDays,
                "description" to item.description.trim(),
                "speedOrValidity" to item.displayValidity,
                "validityDays" to item.validityDays,
                "amount" to item.amount,
                "totalAmount" to item.amount,
                "paidAmount" to resolvedPaid,
                "pendingBalance" to resolvedBalance,
                "promiseDate" to item.promiseDate.trim(),
                "serviceStartDate" to item.serviceStartDate,
                "activationDate" to item.serviceStartDate,
                "serviceEndDate" to item.serviceEndDate,
                "expiryDate" to item.serviceEndDate,
                "routerCategory" to routerCat,
                "routerModel" to routerMod,
                "routerSupplier" to routerSup,
                "gstApplicable" to false,
                "gstNote" to "GST: Not Applicable (All-Inclusive)",
                "paymentMethod" to item.paymentMethod,
                "paymentMode" to item.paymentMethod,
                "gateway" to item.paymentMethod,
                "utrId" to refId,
                "utr" to refId,
                "timestamp" to nowTs,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to nowMs,
                "status" to statusLabel,
                "paymentStatus" to statusLabel,
                "operatorId" to item.operatorId,
                "createdBy" to "admin",
                "billCategory" to TransactionItem.sanitizeInvoiceLabel(item.billCategory).ifBlank { "Broadband Internet Subscription" },
                "isCustomBill" to true,
                "isExtraBill" to true,
                "excludeFromCollection" to true,
                "adminSeen" to true,
                "deletedByAdmin" to false,
                "collection" to "billing_ledger",
                "source" to "AdminSync"
            )

            db.runTransaction { tx ->
                if (utrRef != null) {
                    val utrSnap = tx.get(utrRef)
                    if (utrSnap.exists()) {
                        throw IllegalStateException("Anti-Fraud Alert: UTR '$cleanUtr' has already been used on another invoice.")
                    }
                    tx.set(
                        utrRef,
                        mapOf(
                            "used" to true,
                            "invoiceNo" to invoiceNumber,
                            "ledgerId" to docRef.id,
                            "timestamp" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(docRef, payload)
            }.await()

            AlertStateStore.markDocSeen(appContext, "billing_ledger", docRef.id, "track_$trackId", "inv_$invoiceNumber")
            val saved = item.copy(
                id = docRef.id,
                collection = "billing_ledger",
                invoiceNo = invoiceNumber,
                trackId = trackId,
                utrId = refId,
                paidAmount = resolvedPaid,
                pendingBalance = resolvedBalance,
                gateway = item.paymentMethod,
                speedOrValidity = item.displayValidity,
                timestamp = nowTs,
                status = statusLabel,
                paymentStatus = statusLabel,
                isCustomBill = true,
                isExtraBill = true,
                excludeFromCollection = true,
                source = "AdminSync",
                createdAtMs = nowMs,
                adminSeen = true,
                routerCategory = routerCat,
                routerModel = routerMod,
                routerSupplier = routerSup
            )
            Result.success(saved)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "createExtraBill failed", e)
            Result.failure(e)
        }
    }

    /**
     * Real-time unified listener for generated manual/extra bills across `billing_ledger`,
     * legacy `extra_bills`, and `extra_customer_bills` inside the (default) Firestore DB.
     * Unordered capped queries are used for legacy collections so older documents missing
     * `createdAt`/`timestamp` are never silently excluded.
     */
    fun observeExtraBills(): Flow<List<TransactionItem>> = callbackFlow {
        val stateLock = Any()
        val collections = listOf("billing_ledger", "extra_bills", "extra_customer_bills")
        val byCollection = mutableMapOf<String, List<TransactionItem>>()

        fun emitMerged() {
            val merged = synchronized(stateLock) {
                val dedup = LinkedHashMap<String, TransactionItem>()
                // Prefer billing_ledger when an invoiceNo exists in both legacy and ledger
                collections.forEach { col ->
                    byCollection[col].orEmpty().forEach { item ->
                        val invKey = item.invoiceNo.trim().uppercase(Locale.ROOT)
                        val key = if (invKey.isNotBlank()) "INV:$invKey" else "${item.collection}_${item.id}"
                        dedup.putIfAbsent(key, item)
                    }
                }
                dedup.values.sortedWith(
                    compareByDescending<TransactionItem> { it.timestamp.seconds }
                        .thenByDescending { it.timestamp.nanoseconds }
                )
            }
            trySend(merged)
        }

        val cleanups = collections.map { col ->
            val reg = db.collection(col)
                .limit(REALTIME_QUERY_LIMIT)
                .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        Log.w("OneClickRepo", "Extra bills listener failed for $col: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshot == null) return@addSnapshotListener
                    val items = snapshot.documents
                        .mapNotNull { doc ->
                            if (AlertStateStore.isDeleted(appContext, col, doc.id)) return@mapNotNull null
                            mapDocumentToTransaction(doc, col)
                        }
                        .filter { !it.deletedByAdmin }
                    synchronized(stateLock) { byCollection[col] = items }
                    emitMerged()
                }
            val dispose: () -> Unit = { reg.remove() }
            dispose
        }
        awaitClose { cleanups.forEach { it() } }
    }

    /**
     * Updates an existing generated manual/extra bill (`billing_ledger`, `extra_bills`,
     * `extra_customer_bills`, or custom invoice in `payments`) in place using merge semantics
     * to preserve all legacy fields and generate updated A4 PDFs.
     */
    suspend fun updateExtraOrCustomBill(item: TransactionItem): Result<TransactionItem> = withContext(Dispatchers.IO) {
        val targetCol = item.collection.trim().ifBlank { "extra_bills" }
        val docId = item.id.trim()
        if (docId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Cannot edit bill without a valid Firestore document ID."))
        }
        try {
            val nowMs = System.currentTimeMillis()
            val refId = item.utrId.trim().ifBlank {
                generateUnique12DigitUtr()
            }
            val isExtra = item.isExtraBill || targetCol == "extra_bills" || targetCol == "extra_customer_bills"
            val excludeCol = item.excludeFromCollection || targetCol == "extra_bills" || targetCol == "extra_customer_bills"
            val statusLabel = item.status.ifBlank { "Paid" }

            val resolvedRouter = BroadbandPlanCatalog.resolveRouterOption(item.routerModel, item.routerCategory)
            val routerCat = if (resolvedRouter.isNone) "" else resolvedRouter.category
            val routerMod = if (resolvedRouter.isNone) "" else resolvedRouter.modelName
            val routerSup = if (resolvedRouter.isNone) "" else BroadbandPlanCatalog.ROUTER_SUPPLIER_LABEL

            val updates = hashMapOf<String, Any>(
                "customerName" to item.customerName.trim(),
                "customer_name" to item.customerName.trim(),
                "userId" to item.userId.trim(),
                "user_id" to item.userId.trim(),
                "mobileNumber" to item.mobileNumber.trim(),
                "mobile" to item.mobileNumber.trim(),
                "customerAddress" to item.customerAddress.trim(),
                "address" to item.customerAddress.trim(),
                "planType" to item.planType.trim(),
                "planName" to item.planType.trim(),
                "plan_name" to item.planType.trim(),
                "itemName" to item.planType.trim(),
                "description" to item.description.trim(),
                "speedOrValidity" to item.displayValidity,
                "validityDays" to item.validityDays,
                "amount" to item.amount,
                "paymentMethod" to item.paymentMethod,
                "paymentMode" to item.paymentMethod,
                "gateway" to item.paymentMethod,
                "utrId" to refId,
                "utr" to refId,
                "bankUtr" to refId,
                "bankRefNo" to refId,
                "transactionId" to refId,
                "status" to statusLabel,
                "paymentStatus" to statusLabel,
                "serviceStartDate" to item.serviceStartDate.trim(),
                "activationDate" to item.serviceStartDate.trim(),
                "startDate" to item.serviceStartDate.trim(),
                "serviceEndDate" to item.serviceEndDate.trim(),
                "expiryDate" to item.serviceEndDate.trim(),
                "expiry_date" to item.serviceEndDate.trim(),
                "endDate" to item.serviceEndDate.trim(),
                "routerCategory" to routerCat,
                "router_category" to routerCat,
                "routerModel" to routerMod,
                "router_model" to routerMod,
                "routerSupplier" to routerSup,
                "router_supplier" to routerSup,
                "billCategory" to TransactionItem.sanitizeInvoiceLabel(item.billCategory).ifBlank { "Broadband Internet Subscription" },
                "isCustomBill" to true,
                "isExtraBill" to isExtra,
                "excludeFromCollection" to excludeCol,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to nowMs
            )

            if (targetCol == "billing_ledger" || item.paidAmount >= 0.0) {
                val safePaid = if (item.paidAmount >= 0.0) item.paidAmount else if (statusLabel.equals("Paid", ignoreCase = true)) item.amount else 0.0
                val safePending = (item.amount - safePaid).coerceAtLeast(0.0)
                updates["totalAmount"] = item.amount
                updates["paidAmount"] = safePaid
                updates["pendingBalance"] = safePending
                updates["totalValidityDays"] = item.validityDays
                updates["planSpeed"] = item.planType.trim()
                if (item.baseMonths > 0) updates["baseMonths"] = item.baseMonths
                if (item.extraFreeMonths >= 0) updates["extraFreeMonths"] = item.extraFreeMonths
                if (item.promiseDate.isNotBlank()) updates["promiseDate"] = item.promiseDate.trim()
            }

            db.collection(targetCol)
                .document(docId)
                .set(updates, SetOptions.merge())
                .await()

            Result.success(
                item.copy(
                    collection = targetCol,
                    utrId = refId,
                    gateway = item.paymentMethod,
                    speedOrValidity = item.displayValidity,
                    status = statusLabel,
                    paymentStatus = statusLabel,
                    isCustomBill = true,
                    isExtraBill = isExtra,
                    excludeFromCollection = excludeCol,
                    routerCategory = routerCat,
                    routerModel = routerMod,
                    routerSupplier = routerSup
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "updateExtraOrCustomBill failed for $targetCol/$docId", e)
            Result.failure(e)
        }
    }

    private val notifyHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun triggerReceiptAlertInBackground(
        eventType: String,
        customerName: String,
        userId: String,
        mobileNumber: String,
        invoiceNo: String,
        amount: Double,
        planName: String,
        gateway: String,
        utr: String,
        trackId: String,
        status: String,
        kycStatus: String = ""
    ) {
        receiptAlertScope.launch {
            triggerReceiptAlert(
                eventType = eventType,
                customerName = customerName,
                userId = userId,
                mobileNumber = mobileNumber,
                invoiceNo = invoiceNo,
                amount = amount,
                planName = planName,
                gateway = gateway,
                utr = utr,
                trackId = trackId,
                status = status,
                kycStatus = kycStatus
            )
        }
    }

    suspend fun triggerReceiptAlert(
        eventType: String,
        customerName: String,
        userId: String,
        mobileNumber: String,
        invoiceNo: String,
        amount: Double,
        planName: String,
        gateway: String,
        utr: String,
        trackId: String,
        status: String,
        kycStatus: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanInvoice = invoiceNo.trim()
        val invoiceUrl = if (cleanInvoice.isNotBlank()) {
            "https://oneclickinternetbroadbandservices.com/?invoiceId=${Uri.encode(cleanInvoice)}"
        } else {
            "https://oneclickinternetbroadbandservices.com"
        }
        val cleanDigits = mobileNumber.filter { it.isDigit() }
        val mobile10 = if (cleanDigits.length >= 10) cleanDigits.takeLast(10) else cleanDigits

        val jsonMediaType = "application/json; charset=utf-8".toMediaType()
        val payload = JSONObject().apply {
            put("eventType", eventType)
            put("type", eventType)
            put("status", status)
            if (kycStatus.isNotBlank()) {
                put("kycStatus", kycStatus)
                put("kycVerified", kycStatus.equals("KYC Verified", ignoreCase = true))
            }
            put("customerName", customerName.ifBlank { "OneClick Subscriber" })
            put("name", customerName.ifBlank { "OneClick Subscriber" })
            put("userId", userId)
            put("customerId", userId)
            put("mobileNumber", mobile10)
            put("mobile", mobile10)
            put("phone", mobile10)
            put("invoiceNo", cleanInvoice)
            put("invoiceId", cleanInvoice)
            put("invoiceUrl", invoiceUrl)
            put("invoiceLink", invoiceUrl)
            put("amount", amount)
            put("planName", planName)
            put("planType", planName)
            put("gateway", gateway)
            put("paymentMethod", gateway)
            put("utr", utr)
            put("utrId", utr)
            put("bankUtr", utr)
            put("trackId", trackId)
            put("sendSms", true)
            put("sendWhatsApp", true)
            put("source", "OneClickAdmin_Sync")
        }

        val endpoints = listOf(
            "https://oneclickinternetbroadbandservices.com/api/send-receipt-alert",
            "https://www.oneclickinternetbroadbandservices.com/api/send-receipt-alert"
        )
        for (url in endpoints) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .build()
                notifyHttpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        Log.i("OneClickRepo", "Triggered /api/send-receipt-alert ($eventType) -> HTTP ${resp.code}")
                        return@withContext true
                    }
                    Log.w("OneClickRepo", "$url returned HTTP ${resp.code}")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("OneClickRepo", "Failed calling $url: ${e.message}")
            }
        }
        false
    }

    fun observeNotices(): Flow<List<BilingualNotice>> = callbackFlow {
        val cleanup = attachDescLimitedListener(
            collection = "notices",
            orderFields = listOf("createdAt", "timestamp"),
            limitCount = REALTIME_QUERY_LIMIT
        ) { snapshot ->
            val items = snapshot.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val deletedFlag = (data["deletedByAdmin"] as? Boolean) == true ||
                    AlertStateStore.isDeleted(appContext, "notices", doc.id)
                if (deletedFlag) return@mapNotNull null
                val createdTs = extractTimestamp(data)
                val rawTargetUser = extractString(data, "targetUserId", "userId")
                val rawTopic = extractString(data, "fcmTopic", "topic")
                val activeFlag = if (data.containsKey("active")) {
                    extractBoolean(data, true, "active")
                } else {
                    true
                }
                BilingualNotice(
                    id = doc.id,
                    active = activeFlag,
                    targetUserId = rawTargetUser,
                    fcmTopic = rawTopic.ifBlank {
                        if (rawTargetUser.isNotBlank()) "customer_${rawTargetUser.uppercase(Locale.ROOT)}" else "all_customers"
                    },
                    area = extractString(data, "area").ifBlank { NoticeConstants.KALYAN_EAST_AREAS.first() },
                    type = extractString(data, "type", "noticeType").ifBlank { NoticeType.SERVICE_ALERT.key },
                    titleEn = extractString(data, "titleEn", "title"),
                    titleMr = extractString(data, "titleMr"),
                    messageEn = extractString(data, "messageEn", "message", "body"),
                    messageMr = extractString(data, "messageMr"),
                    attachmentUrl = extractString(data, "attachmentUrl", "fileUrl"),
                    attachmentName = extractString(data, "attachmentName", "fileName"),
                    attachmentType = extractString(data, "attachmentType", "mimeType", "fileType"),
                    attachmentStoragePath = extractString(data, "attachmentStoragePath", "storagePath"),
                    operatorId = extractString(data, "operatorId", "createdBy").ifBlank { "oneclicknet" },
                    createdAt = createdTs,
                    pushDelivered = extractBoolean(data, false, "pushDelivered", "fcmSent"),
                    deletedByAdmin = false
                )
            }.sortedByDescending { it.createdAt.seconds }

            trySend(items)
        }

        awaitClose {
            cleanup()
        }
    }

    private data class UploadedNoticeAttachment(
        val url: String,
        val name: String,
        val type: String,
        val storagePath: String
    )

    private fun resolveAttachmentMimeType(uri: Uri, fileName: String): String {
        val rawMime = appContext.contentResolver.getType(uri)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val lowerName = fileName.lowercase(Locale.ROOT)
        return when {
            lowerName.endsWith(".apk") -> "application/vnd.android.package-archive"
            lowerName.endsWith(".pdf") -> "application/pdf"
            rawMime.isNotBlank() && rawMime != "application/octet-stream" -> rawMime
            lowerName.endsWith(".png") -> "image/png"
            lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") -> "image/jpeg"
            lowerName.endsWith(".webp") -> "image/webp"
            lowerName.endsWith(".gif") -> "image/gif"
            lowerName.endsWith(".txt") -> "text/plain"
            lowerName.endsWith(".csv") -> "text/csv"
            lowerName.endsWith(".zip") -> "application/zip"
            else -> rawMime.ifBlank { "application/octet-stream" }
        }
    }

    private suspend fun uploadNoticeAttachment(
        sourceUri: Uri,
        onProgress: (Int) -> Unit
    ): UploadedNoticeAttachment = withContext(Dispatchers.IO) {
        val ts = System.currentTimeMillis()
        val displayName = resolveDisplayName(appContext, sourceUri, "attachment_$ts").trim()
            .ifBlank { "attachment_$ts" }
        val safeFileName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "attachment_$ts" }
        val mimeType = resolveAttachmentMimeType(sourceUri, displayName)
        val storagePath = "pushed_files/${ts}_${safeFileName}"
        val fileRef = storage.reference.child(storagePath)
        val metadata = StorageMetadata.Builder()
            .setContentType(mimeType)
            .setCustomMetadata("uploadedBy", "oneclicknet")
            .setCustomMetadata("source", "OneClickAdmin_Sync")
            .setCustomMetadata("originalName", displayName)
            .build()

        onProgress(5)
        val inputStream = appContext.contentResolver.openInputStream(sourceUri)
            ?: throw IllegalStateException("Unable to open selected file for upload.")

        inputStream.use { stream ->
            val uploadTask = fileRef.putStream(stream, metadata)
            uploadTask.addOnProgressListener { snap ->
                val total = snap.totalByteCount
                if (total > 0L) {
                    val pct = ((snap.bytesTransferred * 100L) / total).toInt().coerceIn(5, 99)
                    onProgress(pct)
                }
            }
            uploadTask.await()
        }

        val downloadUrl = fileRef.downloadUrl.await().toString()
        onProgress(100)
        UploadedNoticeAttachment(
            url = downloadUrl,
            name = displayName,
            type = mimeType,
            storagePath = storagePath
        )
    }

    suspend fun publishBilingualNotice(
        targetUserId: String,
        area: String,
        type: NoticeType,
        titleEn: String,
        titleMr: String,
        messageEn: String,
        messageMr: String,
        attachmentUri: Uri? = null,
        onUploadProgress: (Int) -> Unit = {}
    ): Result<PublishNoticeResult> = withContext(Dispatchers.IO) {
        val cleanUserId = targetUserId.trim()
        val cleanTitleEn = titleEn.trim()
        val cleanTitleMr = titleMr.trim()
        val cleanMsgEn = messageEn.trim()
        val cleanMsgMr = messageMr.trim()

        if (cleanTitleEn.isBlank() && cleanTitleMr.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter a notification title."))
        }
        if (cleanMsgEn.isBlank() && cleanMsgMr.isBlank() && attachmentUri == null) {
            return@withContext Result.failure(IllegalArgumentException("Please enter a message or attach a file."))
        }

        val fcmTopic = if (cleanUserId.isNotBlank()) "customer_${cleanUserId.uppercase(Locale.ROOT)}" else "all_customers"
        val combinedTitle = listOf(cleanTitleEn, cleanTitleMr).filter { it.isNotBlank() }.joinToString(" | ")
        val combinedBody = listOf(cleanMsgEn, cleanMsgMr).filter { it.isNotBlank() }.joinToString(" — ")
        val effectiveArea = if (cleanUserId.isNotBlank()) area.ifBlank { NoticeConstants.KALYAN_EAST_AREAS.first() } else area

        try {
            val uploadedAttachment = if (attachmentUri != null) {
                uploadNoticeAttachment(attachmentUri, onUploadProgress)
            } else {
                null
            }

            val payload = hashMapOf<String, Any>(
                "active" to true,
                "targetUserId" to cleanUserId,
                "targetAudience" to if (cleanUserId.isNotBlank()) "single_user" else "broadcast",
                "fcmTopic" to fcmTopic,
                "area" to effectiveArea,
                "type" to type.key,
                "typeLabel" to type.label,
                "titleEn" to cleanTitleEn,
                "titleMr" to cleanTitleMr,
                "messageEn" to cleanMsgEn,
                "messageMr" to cleanMsgMr,
                "title" to combinedTitle,
                "body" to combinedBody,
                "attachmentUrl" to (uploadedAttachment?.url ?: ""),
                "attachmentName" to (uploadedAttachment?.name ?: ""),
                "attachmentType" to (uploadedAttachment?.type ?: ""),
                "attachmentStoragePath" to (uploadedAttachment?.storagePath ?: ""),
                "operatorId" to "oneclicknet",
                "createdBy" to "oneclicknet",
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to System.currentTimeMillis()
            )

            val docRef = db.collection("notices").add(payload).await()

            val (pushSent, pushNote) = sendNoticePushViaApi(
                noticeId = docRef.id,
                fcmTopic = fcmTopic,
                targetUserId = cleanUserId,
                area = effectiveArea,
                type = type.key,
                titleEn = cleanTitleEn,
                titleMr = cleanTitleMr,
                messageEn = cleanMsgEn,
                messageMr = cleanMsgMr,
                combinedTitle = combinedTitle,
                combinedBody = combinedBody,
                attachmentUrl = uploadedAttachment?.url ?: "",
                attachmentName = uploadedAttachment?.name ?: "",
                attachmentType = uploadedAttachment?.type ?: ""
            )

            try {
                db.collection("notices").document(docRef.id).set(
                    mapOf(
                        "pushDelivered" to pushSent,
                        "pushStatusNote" to pushNote
                    ),
                    SetOptions.merge()
                ).await()
            } catch (_: Exception) {
            }

            Result.success(
                PublishNoticeResult(
                    noticeId = docRef.id,
                    fcmTopic = fcmTopic,
                    pushSent = pushSent,
                    pushStatusNote = pushNote,
                    attachmentUrl = uploadedAttachment?.url ?: "",
                    attachmentName = uploadedAttachment?.name ?: "",
                    attachmentType = uploadedAttachment?.type ?: ""
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to publish bilingual notice", e)
            Result.failure(e)
        }
    }

    private suspend fun sendNoticePushViaApi(
        noticeId: String,
        fcmTopic: String,
        targetUserId: String,
        area: String,
        type: String,
        titleEn: String,
        titleMr: String,
        messageEn: String,
        messageMr: String,
        combinedTitle: String,
        combinedBody: String,
        attachmentUrl: String = "",
        attachmentName: String = "",
        attachmentType: String = ""
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val jsonMediaType = "application/json; charset=utf-8".toMediaType()
        val bodyJson = JSONObject().apply {
            put("noticeId", noticeId)
            put("topic", fcmTopic)
            put("fcmTopic", fcmTopic)
            put("targetUserId", targetUserId)
            put("area", area)
            put("type", type)
            put("titleEn", titleEn)
            put("titleMr", titleMr)
            put("messageEn", messageEn)
            put("messageMr", messageMr)
            put("title", combinedTitle)
            put("body", combinedBody)
            put("attachmentUrl", attachmentUrl)
            put("attachmentName", attachmentName)
            put("attachmentType", attachmentType)
            put("priority", "high")
            put("source", "AdminSync")
            put(
                "data",
                JSONObject().apply {
                    put("noticeId", noticeId)
                    put("fcmTopic", fcmTopic)
                    put("targetUserId", targetUserId)
                    put("area", area)
                    put("type", type)
                    put("titleEn", titleEn)
                    put("titleMr", titleMr)
                    put("messageEn", messageEn)
                    put("messageMr", messageMr)
                    put("title", combinedTitle)
                    put("body", combinedBody)
                    put("attachmentUrl", attachmentUrl)
                    put("attachmentName", attachmentName)
                    put("attachmentType", attachmentType)
                }
            )
        }

        val endpoints = listOf(
            "https://oneclickinternetbroadbandservices.com/api/notify",
            "https://www.oneclickinternetbroadbandservices.com/api/notify"
        )
        var lastReason = "Saved in Firestore; /api/notify endpoint unreachable"
        for (url in endpoints) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .post(bodyJson.toString().toRequestBody(jsonMediaType))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .build()
                notifyHttpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        return@withContext true to "Lock-screen FCM push sent to $fcmTopic"
                    }
                    lastReason = "/api/notify returned HTTP ${resp.code}"
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastReason = e.localizedMessage?.take(100) ?: "Network error"
            }
        }
        false to lastReason
    }

    private suspend fun cleanupNoticeStorageFile(storagePath: String) {
        if (storagePath.isBlank() || !storagePath.startsWith("pushed_files/")) return
        try {
            storage.reference.child(storagePath).delete().await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Non-fatal cleanup error for notice attachment $storagePath", e)
        }
    }

    suspend fun markAlertSeenInFirestore(
        collection: String,
        docId: String,
        vararg extraKeys: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanCol = collection.trim()
        val cleanId = docId.trim()
        AlertStateStore.markDocSeen(appContext, cleanCol, cleanId, *extraKeys)
        if (cleanCol.isBlank() || cleanId.isBlank()) {
            return@withContext Result.success(Unit)
        }
        try {
            db.collection(cleanCol)
                .document(cleanId)
                .set(
                    mapOf(
                        "adminSeen" to true,
                        "adminSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAtMs" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Failed to mark $cleanCol/$cleanId adminSeen", e)
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes a live feed / notification / payment / ticket / request / activity / referral / log item:
     * 1) Saves `collection/docId` in local persistent `AlertStateStore` (`deleted_feed_ids`) so it never reappears.
     * 2) Marks `deletedByAdmin: true` + `adminSeen: true` best-effort before deleting the Firestore document.
     * 3) Deletes the document from Firestore `(default)` DB.
     */
    suspend fun deleteFeedItemPermanently(
        collection: String,
        docId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanCol = collection.trim()
        val cleanId = docId.trim()
        if (cleanCol.isBlank() || cleanId.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid target ($cleanCol/$cleanId).")
            )
        }
        AlertStateStore.markDeleted(appContext, cleanCol, cleanId)
        try {
            val docRef = db.collection(cleanCol).document(cleanId)
            val noticeStoragePath = if (cleanCol == "notices") {
                try {
                    docRef.get().await().getString("attachmentStoragePath").orEmpty()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    ""
                }
            } else {
                ""
            }
            val isSoftDeleteOnly = cleanCol == "customers" || cleanCol == "billing_ledger"
            try {
                val tombstone = mutableMapOf<String, Any>(
                    "deletedByAdmin" to true,
                    "adminSeen" to true,
                    "deletedAt" to FieldValue.serverTimestamp(),
                    "deletedAtMs" to System.currentTimeMillis()
                )
                if (isSoftDeleteOnly) {
                    tombstone["isDeleted"] = true
                }
                docRef.set(tombstone, SetOptions.merge()).await()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
            if (!isSoftDeleteOnly) {
                docRef.delete().await()
            }
            if (noticeStoragePath.startsWith("pushed_files/")) {
                cleanupNoticeStorageFile(noticeStoragePath)
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to permanently delete $cleanCol/$cleanId", e)
            Result.failure(e)
        }
    }

    suspend fun deleteNotice(noticeId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            AlertStateStore.markDeleted(appContext, "notices", noticeId)
            val docRef = db.collection("notices").document(noticeId)
            val storagePath = try {
                docRef.get().await().getString("attachmentStoragePath").orEmpty()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                ""
            }
            try {
                docRef.set(mapOf("deletedByAdmin" to true, "adminSeen" to true), SetOptions.merge()).await()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
            docRef.delete().await()
            cleanupNoticeStorageFile(storagePath)
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteNoticesByIds(noticeIds: List<String>): Result<Int> = withContext(Dispatchers.IO) {
        val uniqueIds = noticeIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (uniqueIds.isEmpty()) return@withContext Result.success(0)
        try {
            uniqueIds.forEach { AlertStateStore.markDeleted(appContext, "notices", it) }
            val storagePaths = mutableListOf<String>()
            uniqueIds.forEach { id ->
                try {
                    val path = db.collection("notices").document(id).get().await()
                        .getString("attachmentStoragePath").orEmpty()
                    if (path.startsWith("pushed_files/")) storagePaths.add(path)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                }
            }
            var deletedCount = 0
            uniqueIds.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    batch.delete(db.collection("notices").document(id))
                }
                batch.commit().await()
                deletedCount += chunk.size
            }
            storagePaths.distinct().forEach { cleanupNoticeStorageFile(it) }
            Result.success(deletedCount)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to batch delete notices", e)
            Result.failure(e)
        }
    }

    suspend fun deleteAllNotices(): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val snapshot = db.collection("notices").get().await()
            val ids = snapshot.documents.map { it.id }
            ids.forEach { AlertStateStore.markDeleted(appContext, "notices", it) }
            val storagePaths = snapshot.documents.mapNotNull { doc ->
                doc.getString("attachmentStoragePath")?.takeIf { it.startsWith("pushed_files/") }
            }.distinct()
            var deletedCount = 0
            ids.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    batch.delete(db.collection("notices").document(id))
                }
                batch.commit().await()
                deletedCount += chunk.size
            }
            storagePaths.forEach { cleanupNoticeStorageFile(it) }
            Result.success(deletedCount)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to delete all notices", e)
            Result.failure(e)
        }
    }

    data class ResetCollectionsResult(
        val deletedByCollection: Map<String, Int>,
        val totalDeleted: Int
    )

    /**
     * Batch-deletes every document in customers (including embedded PDF doc records),
     * payments (Paid, Unpaid, Failed, Refunded, and all ₹10 / TEST/... / roshandemo test transactions),
     * customer_logs, and complaints inside the (default) Firestore DB of project oneclick-internet.
     * Strictly preserves app_config (gateway keys, promo banners, update config, operator_auth).
     */
    suspend fun resetAllCustomerAndPaymentData(
        onProgress: ((collection: String, deletedSoFar: Int) -> Unit)? = null
    ): Result<ResetCollectionsResult> = withContext(Dispatchers.IO) {
        val targetCollections = listOf(
            "customers",
            "payments",
            "bookings",
            "renewals",
            "new_connections",
            "customer_logs",
            "leads",
            "complaints",
            "referrals",
            "extra_bills",
            "extra_customer_bills",
            "customer_activities"
        )
        try {
            val counts = linkedMapOf<String, Int>()
            var totalDeleted = 0

            for (col in targetCollections) {
                var colDeleted = 0
                while (true) {
                    val snapshot = db.collection(col)
                        .limit(400)
                        .get(Source.SERVER)
                        .await()
                    if (snapshot.isEmpty) break

                    val batch = db.batch()
                    snapshot.documents.forEach { doc ->
                        batch.delete(doc.reference)
                    }
                    batch.commit().await()
                    colDeleted += snapshot.size()
                    totalDeleted += snapshot.size()
                    onProgress?.invoke(col, colDeleted)

                    if (snapshot.size() < 400) break
                }
                counts[col] = colDeleted
            }

            Result.success(
                ResetCollectionsResult(
                    deletedByCollection = counts,
                    totalDeleted = totalDeleted
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to reset customer/payment collections", e)
            Result.failure(e)
        }
    }

    /**
     * Deletes a single customer entry document from customers, bookings, or partial_leads
     * in the (default) Firestore DB of project oneclick-internet.
     */
    suspend fun deleteSingleCustomerEntry(
        collection: String,
        docId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val allowed = setOf("customers", "bookings", "partial_leads")
        val cleanCol = collection.trim()
        val cleanId = docId.trim()
        if (cleanCol !in allowed || cleanId.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid customer record target ($cleanCol/$cleanId).")
            )
        }
        try {
            AlertStateStore.markDeleted(appContext, cleanCol, cleanId)
            val docRef = db.collection(cleanCol).document(cleanId)
            if (cleanCol == "customers") {
                // Soft-delete customers to preserve audit trail and prevent accidental ID collisions
                docRef.set(
                    mapOf(
                        "isDeleted" to true,
                        "deletedByAdmin" to true,
                        "adminSeen" to true,
                        "accountStatus" to "Deleted",
                        "deletedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            } else {
                try {
                    docRef.set(mapOf("deletedByAdmin" to true, "adminSeen" to true), SetOptions.merge()).await()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                }
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to delete single customer entry $cleanCol/$cleanId", e)
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes a lead document from `partial_leads` (or specified lead collection)
     * in the (default) Firestore DB of project oneclick-internet.
     */
    suspend fun deleteLead(
        docId: String,
        collection: String = "partial_leads"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val allowedLeadCollections = setOf("partial_leads", "leads", "bookings")
        val cleanCol = collection.trim().ifBlank { "partial_leads" }
        val cleanId = docId.trim()
        if (cleanCol !in allowedLeadCollections || cleanId.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Invalid lead target ($cleanCol/$cleanId).")
            )
        }
        try {
            AlertStateStore.markDeleted(appContext, cleanCol, cleanId)
            val docRef = db.collection(cleanCol).document(cleanId)
            try {
                docRef.set(mapOf("deletedByAdmin" to true, "adminSeen" to true), SetOptions.merge()).await()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
            }
            docRef.delete().await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to delete lead $cleanCol/$cleanId", e)
            Result.failure(e)
        }
    }

    fun observeCustomerDocuments(): Flow<List<CustomerDocumentItem>> = callbackFlow {
        val cleanup = attachDescLimitedListener(
            collection = "customer_documents",
            orderFields = listOf("timestamp", "createdAt"),
            limitCount = REALTIME_QUERY_LIMIT
        ) { snapshot ->
            val items = snapshot.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val url = extractString(
                    data,
                    "documentUrl",
                    "kycDocumentUrl",
                    "docUrl",
                    "url",
                    "fileUrl",
                    "kycUrl",
                    "idProofUrl",
                    "documentLink",
                    "proofUrl"
                )
                val docType = extractString(
                    data,
                    "documentType",
                    "kycDocumentType",
                    "docType",
                    "idProofType",
                    "type",
                    "label"
                ).ifBlank { "KYC Document" }
                if (url.isBlank() && docType == "KYC Document") return@mapNotNull null

                CustomerDocumentItem(
                    id = doc.id,
                    collection = "customer_documents",
                    userId = extractString(data, "userId", "customerId", "uid", "accountId"),
                    customerName = extractString(data, "customerName", "name", "fullName", "userName").ifBlank { "Customer" },
                    mobileNumber = extractString(data, "mobileNumber", "mobile", "phone", "phoneNumber"),
                    documentType = docType,
                    documentUrl = url,
                    mimeType = extractString(data, "mimeType", "contentType", "fileType"),
                    fileName = extractString(data, "fileName", "nameOfFile", "title"),
                    source = extractString(data, "source", "platform", "uploadedFrom").ifBlank { "Customer App" },
                    uploadedBy = extractString(data, "uploadedBy", "operatorId"),
                    notes = extractString(data, "notes", "remarks"),
                    storagePath = extractString(data, "storagePath", "path"),
                    visibleToCustomer = (data["visibleToCustomer"] as? Boolean) ?: true,
                    timestamp = extractTimestamp(data)
                )
            }.sortedByDescending { it.timestamp.seconds }

            trySend(items)
        }

        awaitClose { cleanup() }
    }

    data class BatchUpsertResult(
        val upsertedCount: Int,
        val skippedCount: Int,
        val linkedOnuCount: Int = 0,
        val softDeletedSkipped: Int = 0
    )

    private fun normalizeCanonicalMobile(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return when {
            digits.length == 10 -> digits
            digits.length == 12 && digits.startsWith("91") -> digits.drop(2)
            digits.length == 11 && digits.startsWith("0") -> digits.drop(1)
            digits.length > 10 -> digits.takeLast(10)
            else -> digits
        }
    }

    /**
     * Batch-upserts parsed PDF customers into (default) Firestore DB `customers/{userId}`
     * with canonical mobile normalization, duplicate conflict filtering, and soft-delete protection.
     */
    suspend fun batchUpsertCustomers(
        rows: List<ParsedCustomerRow>,
        oltOnus: List<OltOnuItem> = emptyList(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<BatchUpsertResult> = withContext(Dispatchers.IO) {
        try {
            val seenMobiles = mutableSetOf<String>()
            val validRows = rows
                .filter { it.cleanUserId.isNotBlank() }
                .distinctBy { it.cleanUserId.lowercase(Locale.ROOT) }
                .filter { row ->
                    val mob = normalizeCanonicalMobile(row.normalizedMobile)
                    if (mob.length != 10) true else seenMobiles.add(mob)
                }
            val skipped = rows.size - validRows.size
            if (validRows.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No valid customer rows with User ID to import."))
            }

            val effectiveOnus = oltOnus.ifEmpty {
                fetchOltOnusFromFirestore().getOrNull()?.data.orEmpty()
            }

            val total = validRows.size
            var done = 0
            var linkedCount = 0
            var softDeletedSkipped = 0
            val batchSize = 200
            val chunks = validRows.chunked(batchSize)

            for (chunk in chunks) {
                // Parallel soft-delete check (20 at a time) so deleted customers are never overwritten
                val softDeletedIds = mutableSetOf<String>()
                chunk.chunked(20).forEach { subChunk ->
                    val flags = kotlinx.coroutines.coroutineScope {
                        subChunk.map { row ->
                            async {
                                val docId = row.cleanUserId
                                val snap = runCatching { db.collection("customers").document(docId).get().await() }.getOrNull()
                                val deleted = snap != null && snap.exists() &&
                                    (snap.getBoolean("isDeleted") == true || snap.getBoolean("deletedByAdmin") == true)
                                docId to deleted
                            }
                        }.awaitAll()
                    }
                    flags.forEach { (id, isDel) -> if (isDel) softDeletedIds.add(id) }
                }

                // Commit up to 200 records atomically in a single Firestore WriteBatch
                val writeBatch = db.batch()
                var batchWrites = 0
                val baseTs = System.currentTimeMillis()
                chunk.forEachIndexed { idx, row ->
                    val docId = row.cleanUserId
                    if (docId in softDeletedIds) {
                        softDeletedSkipped++
                        done++
                        return@forEachIndexed
                    }
                    val mob10 = normalizeCanonicalMobile(row.normalizedMobile)
                    val ref = db.collection("customers").document(docId)
                    val payload = hashMapOf<String, Any>(
                        "userId" to docId,
                        "user_id" to docId,
                        "customerId" to docId,
                        "customerName" to row.name.trim().ifBlank { docId },
                        "name" to row.name.trim().ifBlank { docId },
                        "accountStatus" to "Active",
                        "isDeleted" to false,
                        "source" to "PDF/CSV/Excel Import (AdminSync)",
                        "importedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "updatedAtMs" to (baseTs + done),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "timestamp" to FieldValue.serverTimestamp()
                    )
                    if (mob10.length == 10) {
                        payload["mobile"] = mob10
                        payload["mobileNumber"] = mob10
                        payload["phone"] = mob10
                    }
                    if (row.cleanEmail.isNotBlank()) {
                        payload["email"] = row.cleanEmail
                        payload["emailAddress"] = row.cleanEmail
                    }
                    if (row.plan.isNotBlank()) {
                        payload["planType"] = row.plan.trim()
                        payload["planName"] = row.plan.trim()
                    }
                    if (row.address.isNotBlank()) {
                        payload["fullAddress"] = row.address.trim()
                        payload["address"] = row.address.trim()
                    }
                    if (row.expiryDate.isNotBlank()) {
                        val exp = row.expiryDate.trim()
                        payload["expiryDate"] = exp
                        payload["expiry_date"] = exp
                        payload["serviceEndDate"] = exp
                    }
                    if (row.activationDate.isNotBlank()) {
                        val act = row.activationDate.trim()
                        payload["activationDate"] = act
                        payload["serviceStartDate"] = act
                    }

                    val matchedOnu = PdfCustomerListParser.matchBestOltOnu(row, effectiveOnus)
                    if (matchedOnu != null) {
                        linkedCount++
                        payload["oltPort"] = matchedOnu.olt
                        payload["ponPort"] = matchedOnu.ponPort
                        payload["onuId"] = matchedOnu.onuId
                        payload["ponStatus"] = matchedOnu.status.ifBlank { if (matchedOnu.isOnline) "Online" else "Offline" }
                        if (matchedOnu.hasValidMac) {
                            payload["onuMac"] = matchedOnu.normalizedMac
                            payload["onu_mac"] = matchedOnu.normalizedMac
                        }
                        if (matchedOnu.isRxAvailable) {
                            payload["rxPower"] = matchedOnu.displayRxPower
                        }
                        if (matchedOnu.isTxAvailable) {
                            payload["txPower"] = matchedOnu.displayTxPower
                        }
                        payload["oltAutoLinkedAt"] = FieldValue.serverTimestamp()
                    }

                    writeBatch.set(ref, payload, SetOptions.merge())
                    batchWrites++
                    done++
                }

                if (batchWrites > 0) {
                    writeBatch.commit().await()
                }
                withContext(Dispatchers.Main) {
                    onProgress(done, total)
                }
            }

            Result.success(
                BatchUpsertResult(
                    upsertedCount = (done - softDeletedSkipped).coerceAtLeast(0),
                    skippedCount = skipped + softDeletedSkipped,
                    linkedOnuCount = linkedCount,
                    softDeletedSkipped = softDeletedSkipped
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "batchUpsertCustomers failed", e)
            Result.failure(e)
        }
    }

    /**
     * Uploads any customer PDF/image to shared Firebase Storage path:
     *   customer_docs/{userId}/{timestamp}_{fileName}
     * and writes metadata { id, title, fileName, fileUrl, storagePath, uploadedBy, uploadedAt, visibleToCustomer: true }
     * inside (default) Firestore DB `customers/{userId}.documents` (plus `customer_documents/{id}`).
     */
    suspend fun uploadCustomerDocument(
        context: Context,
        userId: String,
        customerName: String,
        mobileNumber: String,
        documentType: String,
        sourceUri: Uri
    ): Result<CustomerDocumentItem> = withContext(Dispatchers.IO) {
        val rawUserId = userId.trim()
        val cleanMobile = mobileNumber.filter { it.isDigit() }.takeLast(10)
        val cleanUserId = ParsedCustomerRow.sanitizeFirestoreId(rawUserId)
            .ifBlank { if (cleanMobile.length == 10) "cust_$cleanMobile" else "" }
        val cleanName = customerName.trim().ifBlank { cleanUserId.ifBlank { "Customer" } }
        val cleanDocType = documentType.trim().ifBlank { "Other PDF" }

        if (cleanUserId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please enter either a Customer User ID or Mobile Number."))
        }

        try {
            val resolver = context.contentResolver
            val rawMime = resolver.getType(sourceUri)?.lowercase(Locale.ROOT).orEmpty()
            val rawDisplayName = resolveDisplayName(context, sourceUri, "document_${System.currentTimeMillis()}.pdf")
            val isPdf = rawMime.contains("pdf") ||
                rawDisplayName.lowercase(Locale.ROOT).endsWith(".pdf") ||
                sourceUri.toString().lowercase(Locale.ROOT).contains(".pdf")
            val mimeType = when {
                isPdf -> "application/pdf"
                rawMime.startsWith("image/") -> rawMime
                else -> "application/octet-stream"
            }
            val safeFileName = rawDisplayName
                .replace(Regex("""[^a-zA-Z0-9._-]+"""), "_")
                .replace(Regex("""\.{2,}"""), ".")
                .trim('_')
                .ifBlank { if (isPdf) "document.pdf" else "kyc_image.jpg" }

            val bytes = resolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Unable to read selected file.")
            if (bytes.isEmpty()) {
                throw IllegalStateException("Selected file is empty.")
            }
            if (bytes.size > 20 * 1024 * 1024) {
                throw IllegalArgumentException("File exceeds 20 MB limit. Please select a smaller PDF or image.")
            }

            val timestampMs = System.currentTimeMillis()
            val storagePath = "customer_docs/$cleanUserId/${timestampMs}_$safeFileName"
            val docId = "doc_${timestampMs}_${UUID.randomUUID().toString().take(6)}"

            // 1. Upload binary to shared Firebase Storage path
            val fileRef = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(mimeType)
                .setCustomMetadata("userId", cleanUserId)
                .setCustomMetadata("title", cleanDocType)
                .setCustomMetadata("uploadedBy", "OneClickAdmin_Sync")
                .build()
            fileRef.putBytes(bytes, metadata).await()
            val downloadUrl = fileRef.downloadUrl.await().toString()
            val nowTs = Timestamp.now()

            // 2. Shared metadata object stored inside customers/{userId}.documents array
            val sharedDocEntry = hashMapOf<String, Any>(
                "id" to docId,
                "title" to cleanDocType,
                "documentType" to cleanDocType,
                "fileName" to safeFileName,
                "fileUrl" to downloadUrl,
                "documentUrl" to downloadUrl,
                "storagePath" to storagePath,
                "mimeType" to mimeType,
                "uploadedBy" to "OneClickAdmin_Sync",
                "uploadedAt" to nowTs,
                "uploadedAtMs" to timestampMs,
                "visibleToCustomer" to true
            )

            // 3. Upsert into customers/{userId} so Website, AdminSync & Customer App sync in 0s
            val custUpdates = hashMapOf<String, Any>(
                "userId" to cleanUserId,
                "customerId" to cleanUserId,
                "customerName" to cleanName,
                "name" to cleanName,
                "documents" to FieldValue.arrayUnion(sharedDocEntry),
                "kycDocumentType" to cleanDocType,
                "documentType" to cleanDocType,
                "kycDocumentUrl" to downloadUrl,
                "documentUrl" to downloadUrl,
                "kycUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedAtMs" to timestampMs
            )
            if (cleanMobile.isNotBlank()) {
                custUpdates["mobile"] = cleanMobile
                custUpdates["mobileNumber"] = cleanMobile
            }
            db.collection("customers").document(cleanUserId)
                .set(custUpdates, SetOptions.merge())
                .await()

            // 4. Also save in customer_documents/{docId} for backward compatibility with Vault queries
            val legacyVaultPayload = hashMapOf<String, Any>(
                "id" to docId,
                "userId" to cleanUserId,
                "customerId" to cleanUserId,
                "customerName" to cleanName,
                "name" to cleanName,
                "mobileNumber" to cleanMobile,
                "mobile" to cleanMobile,
                "title" to cleanDocType,
                "documentType" to cleanDocType,
                "kycDocumentType" to cleanDocType,
                "fileUrl" to downloadUrl,
                "documentUrl" to downloadUrl,
                "kycDocumentUrl" to downloadUrl,
                "storagePath" to storagePath,
                "mimeType" to mimeType,
                "fileName" to safeFileName,
                "source" to "OneClickAdmin_Sync",
                "uploadedBy" to "OneClickAdmin_Sync",
                "visibleToCustomer" to true,
                "timestamp" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "uploadedAt" to FieldValue.serverTimestamp(),
                "uploadedAtMs" to timestampMs
            )
            db.collection("customer_documents").document(docId)
                .set(legacyVaultPayload, SetOptions.merge())
                .await()

            Result.success(
                CustomerDocumentItem(
                    id = docId,
                    collection = "customers",
                    userId = cleanUserId,
                    customerName = cleanName,
                    mobileNumber = cleanMobile,
                    documentType = cleanDocType,
                    documentUrl = downloadUrl,
                    mimeType = mimeType,
                    fileName = safeFileName,
                    source = "OneClickAdmin_Sync",
                    uploadedBy = "OneClickAdmin_Sync",
                    storagePath = storagePath,
                    visibleToCustomer = true,
                    timestamp = nowTs
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to upload customer PDF to Firebase Storage", e)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomerDocument(
        docId: String,
        userId: String = "",
        fileUrl: String = "",
        storagePath: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // 1. Delete legacy customer_documents record (best-effort)
            if (docId.isNotBlank() && !docId.startsWith("entry_")) {
                runCatching {
                    db.collection("customer_documents").document(docId).delete().await()
                }
            }

            // 2. Remove matching entry from customers/{userId}.documents array
            val cleanUid = ParsedCustomerRow.sanitizeFirestoreId(userId)
            if (cleanUid.isNotBlank()) {
                runCatching {
                    val custRef = db.collection("customers").document(cleanUid)
                    val snap = custRef.get().await()
                    if (snap.exists()) {
                        val existing = snap.get("documents") as? List<*>
                        if (existing != null) {
                            val filtered = existing.filter { item ->
                                val m = item as? Map<*, *> ?: return@filter false
                                val idMatch = docId.isNotBlank() && m["id"]?.toString() == docId
                                val urlMatch = fileUrl.isNotBlank() && (
                                    m["fileUrl"]?.toString() == fileUrl ||
                                        m["documentUrl"]?.toString() == fileUrl
                                    )
                                !(idMatch || urlMatch)
                            }
                            if (filtered.size != existing.size) {
                                custRef.update(
                                    mapOf(
                                        "documents" to filtered,
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                ).await()
                            }
                        }
                    }
                }
            }

            // 3. Delete Firebase Storage object if path is known (best-effort)
            if (storagePath.isNotBlank()) {
                runCatching {
                    storage.reference.child(storagePath).delete().await()
                }
            }

            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteCustomerDocument(doc: CustomerDocumentItem): Result<Unit> =
        deleteCustomerDocument(
            docId = doc.id,
            userId = doc.userId,
            fileUrl = doc.documentUrl,
            storagePath = doc.storagePath
        )

    private data class EncodedDocumentPayload(
        val dataUrl: String,
        val mimeType: String,
        val fileName: String
    )

    private fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else null
            } ?: fallback
        } catch (_: Exception) {
            fallback
        }
    }

    private fun encodeUriToFirestoreDataUrl(context: Context, uri: Uri): EncodedDocumentPayload {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri)?.lowercase().orEmpty()
        val rawName = resolveDisplayName(context, uri, "")
        val looksPdf = rawMime.contains("pdf") ||
            rawName.lowercase().endsWith(".pdf") ||
            uri.toString().lowercase().contains(".pdf")

        if (looksPdf) {
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Unable to read selected PDF file.")
            if (bytes.isEmpty()) {
                throw IllegalStateException("Selected PDF file is empty.")
            }
            if (bytes.size > 650 * 1024) {
                throw IllegalArgumentException(
                    "PDF is ${(bytes.size / 1024)} KB. Please choose a PDF under 650 KB for direct Firestore sync."
                )
            }
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val finalName = rawName.ifBlank { "kyc_document_${System.currentTimeMillis()}.pdf" }
            return EncodedDocumentPayload(
                dataUrl = "data:application/pdf;base64,$b64",
                mimeType = "application/pdf",
                fileName = finalName
            )
        }

        // Decode image with downsampling to guarantee it stays under Firestore's 1 MiB document size limit
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Selected file is not a supported image or PDF.")
        }

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 1600 || bounds.outHeight / sampleSize > 1600) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: throw IllegalStateException("Unable to decode selected image.")

        val maxSide = maxOf(decoded.width, decoded.height)
        val scaled = if (maxSide > 1280) {
            val scale = 1280f / maxSide.toFloat()
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        var compressedBytes = ByteArray(0)
        for (q in listOf(82, 68, 55, 42, 32)) {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
            compressedBytes = out.toByteArray()
            if (compressedBytes.size <= 460 * 1024) break
        }
        scaled.recycle()

        if (compressedBytes.size > 650 * 1024) {
            throw IllegalArgumentException("Image is too large even after compression. Please select a smaller image.")
        }

        val b64 = Base64.encodeToString(compressedBytes, Base64.NO_WRAP)
        val finalName = rawName.ifBlank { "kyc_photo_${System.currentTimeMillis()}.jpg" }
        return EncodedDocumentPayload(
            dataUrl = "data:image/jpeg;base64,$b64",
            mimeType = "image/jpeg",
            fileName = finalName
        )
    }

    private fun extractRawText(data: Map<String, Any?>, vararg keys: String): String {
        for (k in keys) {
            val v = data[k]
            if (v is String && v.isNotEmpty()) return v
        }
        return ""
    }

    fun observeCustomerLogs(): Flow<List<CustomerLogItem>> = callbackFlow {
        val cleanup = attachDescLimitedListener(
            collection = "customer_logs",
            orderFields = listOf("timestamp", "createdAt"),
            limitCount = REALTIME_QUERY_LIMIT
        ) { snapshot ->
            val nowMs = System.currentTimeMillis()
            val expiredLogIds = mutableListOf<String>()
            val items = snapshot.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                val deletedFlag = (data["deletedByAdmin"] as? Boolean) == true ||
                    AlertStateStore.isDeleted(appContext, "customer_logs", doc.id)
                if (deletedFlag) return@mapNotNull null
                val rawSource = extractString(
                    data,
                    "source",
                    "platform",
                    "origin",
                    "channel",
                    "appSource",
                    "submittedFrom"
                ).ifBlank { "Website" }

                val typed = extractRawText(
                    data,
                    "typedText",
                    "liveTypedText",
                    "inputText",
                    "draftText",
                    "partialText",
                    "partialInput",
                    "text",
                    "value",
                    "fieldValue",
                    "query",
                    "message",
                    "details"
                )
                val mobile = extractString(data, "mobileNumber", "mobile", "phone", "phoneNumber")
                val inferredMobile = if (mobile.isBlank() && typed.filter { it.isDigit() }.length >= 10) {
                    val d = typed.filter { it.isDigit() }
                    if (d.length == 10 || d.length == 12) d else ""
                } else {
                    mobile
                }

                val catVal = extractString(data, "category", "intent", "intentLabel")
                val trackIdVal = extractString(data, "trackId", "trackingId")
                val userIdVal = extractString(data, "userId", "customerId", "uid", "accountId", "visitorId")
                val isTestVal = (data["isTestPayment"] as? Boolean) == true ||
                    (data["isTest"] as? Boolean) == true ||
                    userIdVal.equals("roshandemo", ignoreCase = true) ||
                    catVal.contains("test", ignoreCase = true) ||
                    trackIdVal.startsWith("TEST/", ignoreCase = true) ||
                    typed.contains("Gateway Test", ignoreCase = true)
                val ts = extractTimestamp(data)
                val createdAtMsVal = extractMillis(data["createdAtMs"] ?: data["createdAt"] ?: data["timestamp"])
                    .takeIf { it > 0L }
                    ?: (ts.seconds * 1000L + ts.nanoseconds / 1_000_000L)
                val expiresAtMsVal = extractMillis(data["expiresAt"] ?: data["expiresAtMs"])

                val logItem = CustomerLogItem(
                    id = doc.id,
                    sourceRaw = rawSource,
                    isTest = isTestVal,
                    category = catVal,
                    gateway = extractString(data, "gateway", "paymentMethod", "paymentMode"),
                    status = extractString(data, "status", "paymentStatus"),
                    utr = extractUtrString(data, "utr", "utrId", "bank_ref_num", "mihpayid", "bankTxnId"),
                    trackId = trackIdVal,
                    invoiceNo = extractString(data, "invoiceNo", "receiptNo"),
                    customerName = extractString(data, "customerName", "name", "fullName", "visitorName", "userName"),
                    userId = userIdVal,
                    mobileNumber = inferredMobile,
                    locationArea = extractString(data, "area", "location", "locality", "city", "zone", "address"),
                    intentRaw = extractString(data, "intent", "intentLabel", "category", "flow", "planType", "purpose"),
                    actionRaw = extractString(data, "action", "event", "eventType", "type", "step"),
                    fieldName = extractString(data, "fieldName", "inputField", "field", "targetField"),
                    typedText = typed,
                    isTypingEvent = extractBoolean(data, false, "isTyping", "typing", "isLiveTyping", "isPartial"),
                    timestamp = ts,
                    expiresAtMs = expiresAtMsVal,
                    createdAtMs = createdAtMsVal,
                    deletedByAdmin = false
                )

                if (logItem.isExpiredTestLog(nowMs)) {
                    expiredLogIds.add(doc.id)
                    null
                } else {
                    logItem
                }
            }.sortedWith(
                compareByDescending<CustomerLogItem> { it.timestamp.seconds }
                    .thenByDescending { it.timestamp.nanoseconds }
            )

            if (expiredLogIds.isNotEmpty()) {
                deleteExpiredTestDocsInBackground("customer_logs", expiredLogIds)
            }

            trySend(items)
        }

        awaitClose { cleanup() }
    }

    // =========================================================================
    // PROMO POSTER BANNER MANAGER (app_config/promo_banners + Storage promo_banners/)
    // =========================================================================

    private val storage by lazy {
        FirebaseStorage.getInstance("gs://oneclick-internet.firebasestorage.app")
    }

    fun observePromoBannerConfig(): Flow<PromoBannerConfig> = callbackFlow {
        val listener = db.collection("app_config").document("promo_banners")
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.e("OneClickRepo", "Error listening to app_config/promo_banners", error)
                    return@addSnapshotListener
                }
                val data = snapshot?.data ?: emptyMap()
                val imageUrl = extractString(data, "imageUrl", "posterUrl", "bannerUrl")
                val enabled = extractBoolean(data, true, "enabled", "isVisible", "active", "showBanner")
                val isDefault = if (data.containsKey("isDefault")) {
                    extractBoolean(data, imageUrl.isBlank(), "isDefault")
                } else {
                    imageUrl.isBlank()
                }
                val updatedRaw = data["updatedAt"]
                val updatedTs = when (updatedRaw) {
                    is Timestamp -> updatedRaw
                    is Date -> Timestamp(updatedRaw)
                    else -> null
                }
                trySend(
                    PromoBannerConfig(
                        enabled = enabled,
                        imageUrl = imageUrl,
                        storagePath = extractString(data, "storagePath"),
                        isDefault = isDefault,
                        fileName = extractString(data, "fileName"),
                        mimeType = extractString(data, "mimeType").ifBlank { "image/jpeg" },
                        updatedAt = updatedTs,
                        updatedBy = extractString(data, "updatedBy").ifBlank { "oneclicknet" }
                    )
                )
            }
        awaitClose { listener.remove() }
    }

    suspend fun uploadPromoBanner(
        context: Context,
        sourceUri: Uri,
        currentEnabled: Boolean,
        previousStoragePath: String,
        onProgress: (Int) -> Unit = {}
    ): Result<PromoBannerConfig> = withContext(Dispatchers.IO) {
        try {
            val prepared = preparePromoBannerImageBytes(context, sourceUri)
            val timestampMs = System.currentTimeMillis()
            val storagePath = "promo_banners/promo_poster_${timestampMs}.${prepared.extension}"
            val bannerRef = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType(prepared.mimeType)
                .setCustomMetadata("uploadedBy", "oneclicknet")
                .setCustomMetadata("source", "OneClickAdmin_Sync")
                .build()

            val uploadTask = bannerRef.putBytes(prepared.bytes, metadata)
            uploadTask.addOnProgressListener { snap ->
                val total = snap.totalByteCount
                if (total > 0L) {
                    val pct = ((snap.bytesTransferred * 100L) / total).toInt().coerceIn(0, 99)
                    onProgress(pct)
                }
            }
            uploadTask.await()
            val downloadUrl = bannerRef.downloadUrl.await().toString()
            onProgress(100)

            val payload = hashMapOf<String, Any>(
                "enabled" to currentEnabled,
                "active" to currentEnabled,
                "isVisible" to currentEnabled,
                "showBanner" to currentEnabled,
                "imageUrl" to downloadUrl,
                "posterUrl" to downloadUrl,
                "bannerUrl" to downloadUrl,
                "storagePath" to storagePath,
                "isDefault" to false,
                "fileName" to prepared.fileName,
                "mimeType" to prepared.mimeType,
                "source" to "AdminSync",
                "updatedBy" to "oneclicknet",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("app_config").document("promo_banners")
                .set(payload, SetOptions.merge())
                .await()

            // Best-effort cleanup of previous custom poster file
            if (previousStoragePath.isNotBlank() &&
                previousStoragePath != storagePath &&
                previousStoragePath.startsWith("promo_banners/")
            ) {
                try {
                    storage.reference.child(previousStoragePath).delete().await()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (cleanErr: Exception) {
                    Log.w("OneClickRepo", "Non-fatal cleanup error for old promo poster", cleanErr)
                }
            }

            Result.success(
                PromoBannerConfig(
                    enabled = currentEnabled,
                    imageUrl = downloadUrl,
                    storagePath = storagePath,
                    isDefault = false,
                    fileName = prepared.fileName,
                    mimeType = prepared.mimeType,
                    updatedAt = Timestamp.now(),
                    updatedBy = "oneclicknet"
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to upload promo banner", e)
            Result.failure(e)
        }
    }

    suspend fun updatePromoBannerVisibility(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = hashMapOf<String, Any>(
                "enabled" to enabled,
                "active" to enabled,
                "isVisible" to enabled,
                "showBanner" to enabled,
                "source" to "AdminSync",
                "updatedBy" to "oneclicknet",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("app_config").document("promo_banners")
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to toggle promo banner visibility", e)
            Result.failure(e)
        }
    }

    suspend fun resetPromoBannerToDefault(previousStoragePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = hashMapOf<String, Any>(
                "enabled" to true,
                "active" to true,
                "isVisible" to true,
                "showBanner" to true,
                "imageUrl" to "",
                "posterUrl" to "",
                "bannerUrl" to "",
                "storagePath" to "",
                "isDefault" to true,
                "fileName" to "",
                "mimeType" to "",
                "source" to "AdminSync",
                "updatedBy" to "oneclicknet",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("app_config").document("promo_banners")
                .set(payload, SetOptions.merge())
                .await()

            if (previousStoragePath.isNotBlank() && previousStoragePath.startsWith("promo_banners/")) {
                try {
                    storage.reference.child(previousStoragePath).delete().await()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (cleanErr: Exception) {
                    Log.w("OneClickRepo", "Non-fatal cleanup error resetting promo poster", cleanErr)
                }
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to reset promo banner to default", e)
            Result.failure(e)
        }
    }

    private data class PreparedBannerImage(
        val bytes: ByteArray,
        val mimeType: String,
        val extension: String,
        val fileName: String
    )

    private fun preparePromoBannerImageBytes(context: Context, uri: Uri): PreparedBannerImage {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri).orEmpty().lowercase()
        val rawName = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }.orEmpty()

        // Preserve crisp PNG/WebP when reasonably sized (<= 2.5 MB)
        if (rawMime == "image/png" || rawMime == "image/webp") {
            val original = resolver.openInputStream(uri)?.use { it.readBytes() }
            if (original != null && original.isNotEmpty() && original.size <= 2500 * 1024) {
                val ext = if (rawMime == "image/png") "png" else "webp"
                val finalName = rawName.ifBlank { "promo_poster_${System.currentTimeMillis()}.$ext" }
                return PreparedBannerImage(
                    bytes = original,
                    mimeType = rawMime,
                    extension = ext,
                    fileName = finalName
                )
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Selected file is not a valid image.")
        }

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 2048 || bounds.outHeight / sampleSize > 2048) {
            sampleSize *= 2
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(
                it,
                null,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        } ?: throw IllegalStateException("Unable to read the selected poster image.")

        val maxSide = maxOf(decoded.width, decoded.height)
        val scaled = if (maxSide > 1600) {
            val scale = 1600f / maxSide.toFloat()
            val w = (decoded.width * scale).toInt().coerceAtLeast(1)
            val h = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        val bytes = out.toByteArray()
        scaled.recycle()

        if (bytes.isEmpty()) {
            throw IllegalStateException("Could not process selected poster image.")
        }
        val finalName = rawName.ifBlank { "promo_poster_${System.currentTimeMillis()}.jpg" }
        return PreparedBannerImage(
            bytes = bytes,
            mimeType = "image/jpeg",
            extension = "jpg",
            fileName = finalName
        )
    }

    // =========================================================================
    // ₹10 PAYMENT GATEWAY LIVE TEST (PayU, Razorpay, Easebuzz, Paytm, Zaakpay)
    // =========================================================================

    sealed class GatewayCheckoutLaunch {
        data class HtmlFormPost(val actionUrl: String, val params: Map<String, String>) : GatewayCheckoutLaunch()
        data class DirectUrl(
            val url: String,
            val sessionId: String = "",
            val authToken: String = ""
        ) : GatewayCheckoutLaunch()
        data class RazorpayCheckout(
            val keyId: String,
            val orderId: String,
            val amountPaise: Int,
            val currency: String,
            val txnid: String,
            val trackId: String,
            val customerName: String,
            val customerEmail: String,
            val customerMobile: String,
            val description: String
        ) : GatewayCheckoutLaunch()
        data class Error(val message: String) : GatewayCheckoutLaunch()
    }

    suspend fun initiateGatewayTestTransaction(
        gatewayKey: PaymentGatewayKey,
        txnid: String,
        trackId: String,
        invoiceNo: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val gwLabel = gatewayKey.displayName
            val sourceLabel = "Mobile App (OneClickAdmin_Sync)"
            val nowMs = System.currentTimeMillis()
            val expiresAtMs = nowMs + TEST_PAYMENT_TTL_MS
            val paymentPayload = hashMapOf<String, Any>(
                "txnid" to txnid,
                "transactionId" to txnid,
                "trackId" to trackId,
                "trackingId" to trackId,
                "invoiceNo" to invoiceNo,
                "receiptNo" to invoiceNo,
                "customerName" to "ROSHAN UPADHYAY",
                "mobileNumber" to "7208749934",
                "mobile" to "7208749934",
                "userId" to "roshandemo",
                "email" to "roshan@oneclickinternetbroadbandservices.com",
                "customerAddress" to "Kalyan East, Maharashtra - 421306",
                "planType" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "planName" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "speedOrValidity" to "50 Mbps - 180 Days",
                "validityDays" to 180,
                "amount" to 10.0,
                "paymentMethod" to gwLabel,
                "paymentMode" to gwLabel,
                "gateway" to gwLabel,
                "status" to "In Process",
                "paymentStatus" to "In Process",
                "utr" to "",
                "utrId" to "",
                "isTest" to true,
                "isTestPayment" to true,
                "createdAtMs" to nowMs,
                "expiresAt" to expiresAtMs,
                "category" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "billCategory" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "source" to sourceLabel,
                "platform" to sourceLabel,
                "operatorId" to "oneclicknet",
                "timestamp" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("payments").document(txnid)
                .set(paymentPayload, SetOptions.merge())
                .await()

            val logPayload = hashMapOf<String, Any>(
                "isTest" to true,
                "isTestPayment" to true,
                "createdAtMs" to nowMs,
                "expiresAt" to expiresAtMs,
                "category" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "source" to sourceLabel,
                "platform" to sourceLabel,
                "gateway" to gwLabel,
                "paymentMethod" to gwLabel,
                "status" to "In Process",
                "utr" to "",
                "utrId" to "",
                "trackId" to trackId,
                "invoiceNo" to invoiceNo,
                "txnid" to txnid,
                "amount" to 10.0,
                "userId" to "roshandemo",
                "customerName" to "ROSHAN UPADHYAY",
                "mobileNumber" to "7208749934",
                "email" to "roshan@oneclickinternetbroadbandservices.com",
                "action" to "gateway_test_initiated",
                "intent" to "Gateway Test ₹10",
                "fieldName" to "$gwLabel Live Test ₹10",
                "typedText" to "Initiated $gwLabel ₹10 Live Test • $trackId • $invoiceNo (Auto-deletes in 12h)",
                "isTyping" to false,
                "timestamp" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("customer_logs").add(logPayload).await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to initiate gateway test transaction", e)
            Result.failure(e)
        }
    }

    suspend fun createGatewayCheckoutSession(
        gatewayKey: PaymentGatewayKey,
        txnid: String,
        trackId: String
    ): GatewayCheckoutLaunch = withContext(Dispatchers.IO) {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val baseUrl = "https://oneclickinternetbroadbandservices.com"
        try {
            when (gatewayKey) {
                PaymentGatewayKey.PAYU -> {
                    val reqJson = JSONObject().apply {
                        put("txnid", txnid)
                        put("amount", 10)
                        put("productinfo", "50 Mbps Unlimited Fiber - 6 Months (180 Days)")
                        put("firstname", "ROSHAN UPADHYAY")
                        put("email", "roshan@oneclickinternetbroadbandservices.com")
                        put("phone", "7208749934")
                        put("surl", "$baseUrl/api/payu/callback")
                        put("furl", "$baseUrl/api/payu/callback")
                        put("udf1", "roshandemo")
                        put("udf2", "7208749934")
                        put("udf3", "gateway_test")
                        put("udf4", "1")
                        put("udf5", trackId)
                    }
                    val req = Request.Builder()
                        .url("$baseUrl/api/payu/create-hash")
                        .post(reqJson.toString().toRequestBody(jsonMedia))
                        .build()
                    notifyHttpClient.newCall(req).execute().use { resp ->
                        val bodyStr = resp.body?.string().orEmpty()
                        val obj = runCatching { JSONObject(bodyStr) }.getOrNull()
                        if (!resp.isSuccessful || obj == null || !obj.optBoolean("ok", false)) {
                            val err = obj?.optString("error")?.ifBlank { obj.optString("message") }
                                ?: "PayU create-hash failed (HTTP ${resp.code})"
                            return@withContext GatewayCheckoutLaunch.Error(err)
                        }
                        val actionUrl = obj.optString("actionUrl")
                        val paramsObj = obj.optJSONObject("params")
                        if (actionUrl.isBlank() || paramsObj == null) {
                            return@withContext GatewayCheckoutLaunch.Error("Incomplete PayU hash payload from server.")
                        }
                        val paramsMap = linkedMapOf<String, String>()
                        val keys = paramsObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            paramsMap[k] = paramsObj.optString(k)
                        }
                        GatewayCheckoutLaunch.HtmlFormPost(actionUrl = actionUrl, params = paramsMap)
                    }
                }

                PaymentGatewayKey.ZAAKPAY -> {
                    val reqJson = JSONObject().apply {
                        put("orderId", txnid)
                        put("amount", "10.00")
                        put("amountPaise", 1000)
                        put("currency", "INR")
                        put("buyerEmail", "roshan@oneclickinternetbroadbandservices.com")
                        put("buyerPhoneNumber", "7208749934")
                        put("buyerFirstName", "ROSHAN")
                        put("buyerLastName", "UPADHYAY")
                        put("productDescription", "50 Mbps Unlimited Fiber - 6 Months (180 Days)")
                        put("returnUrl", "$baseUrl/api/zaakpay/callback")
                        put("udf1", "roshandemo")
                        put("udf2", "7208749934")
                        put("udf3", "gateway_test")
                        put("udf4", "1")
                        put("udf5", trackId)
                    }
                    val req = Request.Builder()
                        .url("$baseUrl/api/zaakpay/create-checkout")
                        .post(reqJson.toString().toRequestBody(jsonMedia))
                        .build()
                    notifyHttpClient.newCall(req).execute().use { resp ->
                        val bodyStr = resp.body?.string().orEmpty()
                        val obj = runCatching { JSONObject(bodyStr) }.getOrNull()
                        if (!resp.isSuccessful || obj == null || !obj.optBoolean("ok", false)) {
                            val err = obj?.optString("error")?.ifBlank { obj.optString("message") }
                                ?: "Zaakpay checkout failed (HTTP ${resp.code})"
                            return@withContext GatewayCheckoutLaunch.Error(err)
                        }
                        val actionUrl = obj.optString("actionUrl")
                        val paramsObj = obj.optJSONObject("params")
                        if (actionUrl.isBlank() || paramsObj == null) {
                            return@withContext GatewayCheckoutLaunch.Error("Incomplete Zaakpay checkout payload.")
                        }
                        val paramsMap = linkedMapOf<String, String>()
                        val keys = paramsObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            paramsMap[k] = paramsObj.optString(k)
                        }
                        GatewayCheckoutLaunch.HtmlFormPost(actionUrl = actionUrl, params = paramsMap)
                    }
                }

                 PaymentGatewayKey.PAYTM -> {
                    val authJson = JSONObject().apply {
                        put("mobile", "7208749934")
                        put("userId", "roshandemo")
                    }
                    val authReq = Request.Builder()
                        .url("$baseUrl/api/auth/customer-session")
                        .post(authJson.toString().toRequestBody(jsonMedia))
                        .build()
                    val authToken = notifyHttpClient.newCall(authReq).execute().use { authResp ->
                        val bodyStr = authResp.body?.string().orEmpty()
                        val obj = runCatching { JSONObject(bodyStr) }.getOrNull()
                        if (!authResp.isSuccessful || obj == null || !obj.optBoolean("ok", false)) {
                            val err = obj?.optString("error")?.ifBlank { obj.optString("message") }
                                ?: "Paytm auth session failed (HTTP ${authResp.code})"
                            return@withContext GatewayCheckoutLaunch.Error(err)
                        }
                        obj.optString("authToken")
                    }
                    if (authToken.isBlank()) {
                        return@withContext GatewayCheckoutLaunch.Error("Empty authToken from customer-session")
                    }

                    val sessJson = JSONObject().apply {
                        put("paymentType", "gateway_test")
                        put("planId", "fiber-50mbps-180d")
                        put("planName", "50 Mbps Unlimited Fiber - 6 Months (180 Days)")
                        put("speedMbps", 50)
                        put("months", 6)
                        put("planValidity", "50 Mbps - 180 Days")
                        put("amount", 10)
                        put("customerUserId", "roshandemo")
                        put("customerName", "ROSHAN UPADHYAY")
                        put("customerMobile", "7208749934")
                        put("trackId", trackId)
                        put("txnid", txnid)
                        put("source", "Mobile App (OneClickAdmin_Sync)")
                    }
                    val sessReq = Request.Builder()
                        .url("$baseUrl/api/paytm/create-session")
                        .addHeader("Authorization", "Bearer $authToken")
                        .post(sessJson.toString().toRequestBody(jsonMedia))
                        .build()
                    notifyHttpClient.newCall(sessReq).execute().use { sessResp ->
                        val bodyStr = sessResp.body?.string().orEmpty()
                        val obj = runCatching { JSONObject(bodyStr) }.getOrNull()
                        val sessionObj = obj?.optJSONObject("session")
                        val paytmUrl = sessionObj?.optString("paytmLinkUrl")?.ifBlank { obj.optString("paytmLinkUrl") }
                            ?: obj?.optString("paytmLinkUrl").orEmpty()
                        val sessionId = sessionObj?.optString("sessionId")?.ifBlank { obj.optString("sessionId") }
                            ?: obj?.optString("sessionId").orEmpty()
                        if (!sessResp.isSuccessful || obj == null || !obj.optBoolean("ok", false) || paytmUrl.isBlank()) {
                            val err = obj?.optString("error")?.ifBlank { obj.optString("message") }
                                ?: "Paytm session creation failed (HTTP ${sessResp.code})"
                            return@withContext GatewayCheckoutLaunch.Error(err)
                        }
                        GatewayCheckoutLaunch.DirectUrl(
                            url = paytmUrl,
                            sessionId = sessionId,
                            authToken = authToken
                        )
                    }
                }

                PaymentGatewayKey.EASEBUZZ -> {
                    val reqJson = JSONObject().apply {
                        put("txnid", txnid)
                        put("amount", "10.00")
                        put("productinfo", "50 Mbps Unlimited Fiber - 6 Months (180 Days)")
                        put("firstname", "ROSHAN UPADHYAY")
                        put("email", "roshan@oneclickinternetbroadbandservices.com")
                        put("phone", "7208749934")
                        put("udf1", "roshandemo")
                        put("udf5", trackId)
                    }
                    val req = Request.Builder()
                        .url("$baseUrl/api/easebuzz/create-checkout")
                        .post(reqJson.toString().toRequestBody(jsonMedia))
                        .build()
                    notifyHttpClient.newCall(req).execute().use { resp ->
                        val bodyStr = resp.body?.string().orEmpty()
                        val obj = runCatching { JSONObject(bodyStr) }.getOrNull()
                        val payUrl = obj?.optString("paymentUrl")
                            ?.ifBlank { obj.optString("url") }
                            ?.ifBlank { obj.optString("redirectUrl") }
                            .orEmpty()
                        if (!resp.isSuccessful || payUrl.isBlank()) {
                            val err = obj?.optString("error")?.ifBlank { obj.optString("message") }
                                ?: "Easebuzz checkout endpoint is not configured on backend (HTTP ${resp.code})"
                            return@withContext GatewayCheckoutLaunch.Error(err)
                        }
                        GatewayCheckoutLaunch.DirectUrl(url = payUrl)
                    }
                }

                PaymentGatewayKey.RAZORPAY -> {
                    val reqJson = JSONObject().apply {
                        put("amount", 10)
                        put("amountPaise", 1000)
                        put("currency", "INR")
                        put("receipt", txnid)
                        put("txnid", txnid)
                        put("trackId", trackId)
                        put("customerName", "ROSHAN UPADHYAY")
                        put("userId", "roshandemo")
                        put("mobile", "7208749934")
                        put("email", "roshan@oneclickinternetbroadbandservices.com")
                        put("description", "50 Mbps Unlimited Fiber - 6 Months (180 Days)")
                        put("isTest", true)
                        put(
                            "notes",
                            JSONObject().apply {
                                put("txnid", txnid)
                                put("trackId", trackId)
                                put("userId", "roshandemo")
                                put("customerName", "ROSHAN UPADHYAY")
                                put("mobile", "7208749934")
                                put("paymentType", "gateway_test")
                                put("source", "Mobile App (OneClickAdmin_Sync)")
                            }
                        )
                    }
                    val req = Request.Builder()
                        .url("$baseUrl/api/razorpay-order")
                        .post(reqJson.toString().toRequestBody(jsonMedia))
                        .build()
                    notifyHttpClient.newCall(req).execute().use { resp ->
                        val bodyStr = resp.body?.string().orEmpty()
                        val obj = runCatching { JSONObject(bodyStr) }.getOrNull()
                        val orderObj = obj?.optJSONObject("order")
                        val orderId = (obj?.optString("orderId").orEmpty())
                            .ifBlank { obj?.optString("order_id").orEmpty() }
                            .ifBlank { obj?.optString("id").orEmpty() }
                            .ifBlank { orderObj?.optString("id").orEmpty() }
                        val keyId = (obj?.optString("keyId").orEmpty())
                            .ifBlank { obj?.optString("key_id").orEmpty() }
                            .ifBlank { obj?.optString("key").orEmpty() }
                        val amountPaise = obj?.optInt("amountPaise", 0)
                            ?.takeIf { it > 0 }
                            ?: obj?.optInt("amount", 0)?.takeIf { it >= 100 }
                            ?: orderObj?.optInt("amount", 1000)?.takeIf { it > 0 }
                            ?: 1000
                        val currency = (obj?.optString("currency").orEmpty())
                            .ifBlank { orderObj?.optString("currency").orEmpty() }
                            .ifBlank { "INR" }

                        if (!resp.isSuccessful || obj == null || orderId.isBlank() || keyId.isBlank()) {
                            val err = obj?.optString("error")?.ifBlank { obj.optString("message") }
                                ?: "Razorpay order endpoint failed (HTTP ${resp.code}). Ensure /api/razorpay-order is deployed with RAZORPAY_KEY_ID & RAZORPAY_KEY_SECRET."
                            return@withContext GatewayCheckoutLaunch.Error(err)
                        }
                        GatewayCheckoutLaunch.RazorpayCheckout(
                            keyId = keyId,
                            orderId = orderId,
                            amountPaise = amountPaise,
                            currency = currency,
                            txnid = txnid,
                            trackId = trackId,
                            customerName = "ROSHAN UPADHYAY",
                            customerEmail = "roshan@oneclickinternetbroadbandservices.com",
                            customerMobile = "7208749934",
                            description = "50 Mbps Unlimited Fiber - 6 Months (180 Days)"
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "createGatewayCheckoutSession error", e)
            GatewayCheckoutLaunch.Error(e.localizedMessage ?: "Network error contacting gateway backend.")
        }
    }

    fun observePaymentTransactionDoc(txnid: String): Flow<TransactionItem?> = callbackFlow {
        val listener = db.collection("payments").document(txnid)
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snap, err ->
                if (err != null) return@addSnapshotListener
                if (snap != null && snap.exists()) {
                    trySend(mapDocumentToTransaction(snap, "payments"))
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun pollPaytmSessionStatus(sessionId: String, authToken: String): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            if (sessionId.isBlank() || authToken.isBlank()) return@withContext null
            try {
                val req = Request.Builder()
                    .url("https://oneclickinternetbroadbandservices.com/api/paytm/session/${Uri.encode(sessionId)}")
                    .addHeader("Authorization", "Bearer $authToken")
                    .get()
                    .build()
                notifyHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val obj = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
                        ?: return@withContext null
                    val sess = obj.optJSONObject("session")
                    val rawStatus = (sess?.optString("status") ?: obj.optString("status")).lowercase(Locale.ROOT)
                    val utr = (sess?.optString("utr")?.ifBlank { sess.optString("bankTxnId") } ?: sessionId)
                    when {
                        rawStatus in listOf("paid", "success", "completed") -> "Paid" to utr
                        rawStatus.contains("fail") || rawStatus == "expired" -> "Failed" to utr
                        else -> null
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun verifyAndRecordRazorpayPayment(
        txnid: String,
        trackId: String,
        invoiceNo: String,
        razorpayOrderId: String,
        razorpayPaymentId: String,
        razorpaySignature: String
    ): Result<TransactionItem> = withContext(Dispatchers.IO) {
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        val baseUrl = "https://oneclickinternetbroadbandservices.com"
        try {
            if (razorpayOrderId.isBlank() || razorpayPaymentId.isBlank() || razorpaySignature.isBlank()) {
                val cancelMsg = "User exited / cancelled before payment (missing Razorpay payment confirmation)"
                finalizeGatewayTestAttempt(
                    txnid = txnid,
                    trackId = trackId,
                    invoiceNo = invoiceNo,
                    gatewayDisplay = PaymentGatewayKey.RAZORPAY.displayName,
                    status = "Not Processed",
                    utr = "",
                    note = cancelMsg
                )
                return@withContext Result.failure(IllegalStateException(cancelMsg))
            }
            val reqJson = JSONObject().apply {
                put("razorpay_order_id", razorpayOrderId)
                put("razorpay_payment_id", razorpayPaymentId)
                put("razorpay_signature", razorpaySignature)
                put("txnid", txnid)
                put("trackId", trackId)
                put("invoiceNo", invoiceNo)
                put("amount", 10)
                put("customerName", "ROSHAN UPADHYAY")
                put("userId", "roshandemo")
                put("mobile", "7208749934")
                put("email", "roshan@oneclickinternetbroadbandservices.com")
                put("planName", "50 Mbps Unlimited Fiber - 6 Months (180 Days)")
                put("isTest", true)
                put("isTestPayment", true)
                put("expiresAt", System.currentTimeMillis() + TEST_PAYMENT_TTL_MS)
                put("source", "Mobile App (OneClickAdmin_Sync)")
            }
            val req = Request.Builder()
                .url("$baseUrl/api/razorpay-verify")
                .post(reqJson.toString().toRequestBody(jsonMedia))
                .build()
            notifyHttpClient.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                val obj = runCatching { JSONObject(bodyStr) }.getOrNull()
                val okFlag = obj?.optBoolean("ok", resp.isSuccessful) ?: false
                val verifiedFlag = obj?.optBoolean("verified", okFlag) ?: false
                if (!resp.isSuccessful || obj == null || !okFlag || !verifiedFlag) {
                    val errMsg = obj?.optString("error")?.ifBlank { obj.optString("message") }
                        ?: "Razorpay signature verification failed (HTTP ${resp.code})"
                    finalizeGatewayTestAttempt(
                        txnid = txnid,
                        trackId = trackId,
                        invoiceNo = invoiceNo,
                        gatewayDisplay = PaymentGatewayKey.RAZORPAY.displayName,
                        status = "Failed",
                        utr = razorpayPaymentId.ifBlank { txnid },
                        note = errMsg,
                        extraPaymentFields = mapOf(
                            "razorpayOrderId" to razorpayOrderId,
                            "razorpayPaymentId" to razorpayPaymentId,
                            "razorpaySignatureVerified" to false
                        )
                    )
                    return@withContext Result.failure(IllegalStateException(errMsg))
                }

                val acquirerObj = obj.optJSONObject("acquirer_data")
                val resolvedUtr = obj.optString("bankUtr")
                    .ifBlank { obj.optString("utr") }
                    .ifBlank { obj.optString("utrId") }
                    .ifBlank { acquirerObj?.optString("rrn").orEmpty() }
                    .ifBlank { razorpayPaymentId }
                    .ifBlank { txnid }

                finalizeGatewayTestAttempt(
                    txnid = txnid,
                    trackId = trackId,
                    invoiceNo = invoiceNo,
                    gatewayDisplay = PaymentGatewayKey.RAZORPAY.displayName,
                    status = "Paid",
                    utr = resolvedUtr,
                    note = "Razorpay ₹10 Live Test Verified ($razorpayPaymentId)",
                    extraPaymentFields = mapOf(
                        "razorpayOrderId" to razorpayOrderId,
                        "razorpayPaymentId" to razorpayPaymentId,
                        "razorpaySignatureVerified" to true
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "verifyAndRecordRazorpayPayment error", e)
            Result.failure(e)
        }
    }

    suspend fun finalizeGatewayTestAttempt(
        txnid: String,
        trackId: String,
        invoiceNo: String,
        gatewayDisplay: String,
        status: String,
        utr: String,
        note: String = "",
        extraPaymentFields: Map<String, Any> = emptyMap()
    ): Result<TransactionItem> = withContext(Dispatchers.IO) {
        try {
            val sourceLabel = "Mobile App (OneClickAdmin_Sync)"
            val requestedStatus = status.trim().ifBlank { "In Process" }
            val isCancelledOrExited = requestedStatus.equals("Not Processed", ignoreCase = true) ||
                requestedStatus.equals("Cancelled", ignoreCase = true) ||
                requestedStatus.equals("Canceled", ignoreCase = true) ||
                requestedStatus.equals("User Cancelled", ignoreCase = true) ||
                requestedStatus.equals("Abandoned", ignoreCase = true)

            val rawUtr = utr.trim()
            val normalizedStatus = when {
                isCancelledOrExited -> "Not Processed"
                // Never allow marking Paid without a real gateway UTR / payment reference
                requestedStatus.equals("Paid", ignoreCase = true) && rawUtr.isBlank() -> "Not Processed"
                else -> requestedStatus
            }
            val isPaidVerified = normalizedStatus.equals("Paid", ignoreCase = true)
            val isNotProcessed = normalizedStatus.equals("Not Processed", ignoreCase = true)

            val finalUtr = when {
                isNotProcessed -> ""
                isPaidVerified -> rawUtr
                else -> rawUtr.ifBlank { txnid }
            }
            val resolvedDescription = when {
                isNotProcessed -> note.ifBlank { "User exited / cancelled before payment" }
                else -> note.ifBlank { "$gatewayDisplay Gateway Live Test ($trackId)" }
            }

            val existingMatch = if (finalUtr.isNotBlank()) {
                findExistingPaymentByUtrOrTxn(
                    utr = finalUtr,
                    txnid = txnid,
                    excludeDocId = txnid
                )
            } else {
                null
            }
            val targetDocId = existingMatch?.first ?: txnid
            val existingSelfInv = try {
                db.collection("payments").document(targetDocId).get().await()
                    .getString("invoiceNo").orEmpty()
            } catch (_: Exception) {
                ""
            }
            val matchedInv = existingMatch?.second
            val finalInvoiceNo = when {
                !matchedInv.isNullOrBlank() -> matchedInv
                existingSelfInv.matches(Regex("^OCF-INV-\\d{8}-\\d{6}$")) -> existingSelfInv
                else -> generateUniqueInvoiceNo(preferred = invoiceNo, excludeDocId = targetDocId)
            }
            val nowMs = System.currentTimeMillis()
            val expiresAtMs = nowMs + TEST_PAYMENT_TTL_MS
            val updatePayload = hashMapOf<String, Any>(
                "customerName" to "ROSHAN UPADHYAY",
                "mobileNumber" to "7208749934",
                "mobile" to "7208749934",
                "userId" to "roshandemo",
                "email" to "roshan@oneclickinternetbroadbandservices.com",
                "customerAddress" to "Kalyan East, Maharashtra - 421306",
                "planType" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "planName" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "speedOrValidity" to "50 Mbps - 180 Days",
                "validityDays" to 180,
                "amount" to 10.0,
                "operatorId" to "oneclicknet",
                "status" to normalizedStatus,
                "paymentStatus" to normalizedStatus,
                "utr" to finalUtr,
                "utrId" to finalUtr,
                "bankUtr" to finalUtr,
                "gateway" to gatewayDisplay,
                "paymentMethod" to gatewayDisplay,
                "paymentMode" to gatewayDisplay,
                "invoiceNo" to finalInvoiceNo,
                "receiptNo" to finalInvoiceNo,
                "trackId" to trackId,
                "isTest" to true,
                "isTestPayment" to true,
                "createdAtMs" to nowMs,
                "expiresAt" to expiresAtMs,
                "category" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "billCategory" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "source" to sourceLabel,
                "platform" to sourceLabel,
                "description" to resolvedDescription,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNotProcessed) {
                updatePayload["statusReason"] = "User exited / cancelled before payment"
                updatePayload["cancelledAtMs"] = nowMs
            }
            extraPaymentFields.forEach { (k, v) -> updatePayload[k] = v }
            db.collection("payments").document(targetDocId)
                .set(updatePayload, SetOptions.merge())
                .await()

            val actionName = when {
                isPaidVerified -> "gateway_test_paid"
                isNotProcessed -> "gateway_test_not_processed"
                normalizedStatus.equals("Failed", ignoreCase = true) -> "gateway_test_failed"
                else -> "gateway_test_updated"
            }
            val logTypedText = when {
                isNotProcessed -> "$gatewayDisplay ₹10 Test Not Processed (User exited / cancelled before payment) • $trackId (Auto-deletes in 12h)"
                else -> "$gatewayDisplay ₹10 Test $normalizedStatus • UTR: $finalUtr • $finalInvoiceNo (Auto-deletes in 12h)"
            }
            val logPayload = hashMapOf<String, Any>(
                "isTest" to true,
                "isTestPayment" to true,
                "createdAtMs" to nowMs,
                "expiresAt" to expiresAtMs,
                "category" to "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                "source" to sourceLabel,
                "platform" to sourceLabel,
                "gateway" to gatewayDisplay,
                "paymentMethod" to gatewayDisplay,
                "status" to normalizedStatus,
                "paymentStatus" to normalizedStatus,
                "utr" to finalUtr,
                "utrId" to finalUtr,
                "trackId" to trackId,
                "invoiceNo" to finalInvoiceNo,
                "txnid" to targetDocId,
                "amount" to 10.0,
                "userId" to "roshandemo",
                "customerName" to "ROSHAN UPADHYAY",
                "mobileNumber" to "7208749934",
                "email" to "roshan@oneclickinternetbroadbandservices.com",
                "action" to actionName,
                "intent" to "Gateway Test ₹10",
                "fieldName" to "$gatewayDisplay Live Test ₹10",
                "typedText" to logTypedText,
                "isTyping" to false,
                "timestamp" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("customer_logs").add(logPayload).await()

            if (isPaidVerified) {
                triggerReceiptAlertInBackground(
                    eventType = "payment_paid",
                    customerName = "ROSHAN UPADHYAY",
                    userId = "roshandemo",
                    mobileNumber = "7208749934",
                    invoiceNo = finalInvoiceNo,
                    amount = 10.0,
                    planName = "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                    gateway = gatewayDisplay,
                    utr = finalUtr,
                    trackId = trackId,
                    status = "Paid"
                )
            }

            Result.success(
                TransactionItem(
                    id = targetDocId,
                    collection = "payments",
                    customerName = "ROSHAN UPADHYAY",
                    mobileNumber = "7208749934",
                    userId = "roshandemo",
                    customerAddress = "Kalyan East, Maharashtra - 421306",
                    planType = "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                    description = resolvedDescription,
                    speedOrValidity = "50 Mbps - 180 Days",
                    validityDays = 180,
                    amount = 10.0,
                    paymentMethod = gatewayDisplay,
                    utrId = finalUtr,
                    invoiceNo = finalInvoiceNo,
                    timestamp = Timestamp.now(),
                    status = normalizedStatus,
                    paymentStatus = normalizedStatus,
                    operatorId = "oneclicknet",
                    billCategory = "50 Mbps Unlimited Fiber - 6 Months (180 Days)",
                    isCustomBill = false,
                    isTest = true,
                    gateway = gatewayDisplay,
                    trackId = trackId,
                    source = sourceLabel,
                    customerEmail = "roshan@oneclickinternetbroadbandservices.com",
                    pinCode = "421306",
                    expiresAtMs = expiresAtMs,
                    createdAtMs = nowMs
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "Failed to finalize gateway test attempt", e)
            Result.failure(e)
        }
    }

    private fun extractScalarString(data: Map<String, Any?>, vararg keys: String): String {
        for (k in keys) {
            when (val v = data[k]) {
                is String -> {
                    val trimmed = v.trim()
                    if (trimmed.isNotBlank() && !trimmed.equals("null", ignoreCase = true)) return trimmed
                }
                is Number -> {
                    val num = v.toDouble()
                    if (num.isFinite()) {
                        return if (num % 1.0 == 0.0) v.toLong().toString() else num.toString()
                    }
                }
            }
        }
        return ""
    }

    private fun mapDocumentToOltOnu(doc: DocumentSnapshot): OltOnuItem? {
        val data = doc.data ?: return null
        val olt = extractScalarString(data, "olt", "oltName", "oltId", "oltPort", "olt_port")
        val ponPort = extractScalarString(
            data,
            "pon",
            "ponPort",
            "pon_port",
            "port",
            "ponId",
            "pon_id",
            "gponPort",
            "interface"
        )
        val onuId = extractScalarString(data, "onuId", "onu_id", "onu", "ontId", "ont_id")
        val status = extractScalarString(data, "status", "onuStatus", "onu_status", "ponStatus", "state")
        val rawMac = extractScalarString(data, "mac", "onuMac", "onu_mac", "macAddress", "mac_address")
        val mac = OltOnuItem.normalizeMacAddress(rawMac)
        val description = extractScalarString(data, "description", "desc", "customerName", "name", "label")
            .let { if (it.isBlank() || it.equals("null", ignoreCase = true) || it == "--") "N/A" else it }

        val rxRawField = data["rxPower"] ?: data["rx_power"] ?: data["rxDbm"] ?: data["opticalRx"]
        val rxRawStr = when (rxRawField) {
            null -> "N/A"
            is Number -> String.format(Locale.US, "%.2f", rxRawField.toDouble())
                .trimEnd('0')
                .trimEnd('.')
            else -> rxRawField.toString().trim().let {
                if (it.isBlank() || it.equals("null", ignoreCase = true) || it == "--") "N/A" else it
            }
        }
        val rxNumeric = when (rxRawField) {
            is Number -> rxRawField.toDouble().takeIf { it.isFinite() }
            else -> Regex("-?\\d+(?:\\.\\d+)?").find(rxRawStr)?.value?.toDoubleOrNull()
        }
        val txRawField = data["txPower"] ?: data["tx_power"] ?: data["txDbm"] ?: data["opticalTx"]
        val txRawStr = when (txRawField) {
            null -> "N/A"
            is Number -> String.format(Locale.US, "%.2f", txRawField.toDouble())
                .trimEnd('0')
                .trimEnd('.')
            else -> txRawField.toString().trim().let {
                if (it.isBlank() || it.equals("null", ignoreCase = true) || it == "--") "N/A" else it
            }
        }
        val txNumeric = when (txRawField) {
            is Number -> txRawField.toDouble().takeIf { it.isFinite() }
            else -> Regex("-?\\d+(?:\\.\\d+)?").find(txRawStr)?.value?.toDoubleOrNull()
        }
        val lastSeenStr = formatRawTimestampField(
            data["lastSeen"] ?: data["last_seen"] ?: data["lastOnlineAt"] ?: data["lastSeenAt"]
        )
        val updatedAtStr = formatRawTimestampField(
            data["updatedAt"] ?: data["lastUpdated"] ?: data["powerUpdatedAt"] ?: data["timestamp"] ?: data["syncedAt"]
        )
        val loopDetected = extractBooleanFlag(
            data["loopDetected"] ?: data["loop_detected"] ?: data["isLoop"] ?: data["loopAlert"]
        )
        val loopReason = extractScalarString(
            data,
            "loopReason",
            "loop_reason",
            "loopMessage",
            "loop_message",
            "loopStatus",
            "loop_status"
        )
        val explicitMacStatus = extractScalarString(
            data,
            "macListStatus",
            "mac_list_status",
            "macStatus",
            "mac_status",
            "aclStatus",
            "acl_status",
            "filterStatus",
            "filter_status"
        )
        val isBlacklisted = extractBooleanFlag(
            data["blacklisted"] ?: data["isBlacklisted"] ?: data["blocked"]
        )
        val isWhitelisted = extractBooleanFlag(
            data["whitelisted"] ?: data["isWhitelisted"] ?: data["allowed"]
        )
        val resolvedMacListStatus = when {
            explicitMacStatus.isNotBlank() -> explicitMacStatus
            isBlacklisted -> "blacklisted"
            isWhitelisted -> "whitelisted"
            else -> ""
        }

        return OltOnuItem(
            id = doc.id,
            olt = olt,
            ponPort = ponPort,
            onuId = onuId,
            status = status,
            mac = mac,
            description = description,
            rxPowerRaw = rxRawStr,
            rxPowerDbm = rxNumeric,
            txPowerRaw = txRawStr,
            txPowerDbm = txNumeric,
            lastSeen = lastSeenStr,
            updatedAt = updatedAtStr,
            loopDetected = loopDetected,
            loopReason = loopReason,
            macListStatus = resolvedMacListStatus
        )
    }

    private fun buildOltOnuResponse(docs: List<DocumentSnapshot>): OltOnuResponse {
        val items = docs.mapNotNull(::mapDocumentToOltOnu)
            .sortedWith(
                compareBy<OltOnuItem>(
                    { it.olt.uppercase(Locale.ROOT) },
                    { it.ponPort.uppercase(Locale.ROOT) },
                    { it.onuId.toIntOrNull() ?: Int.MAX_VALUE },
                    { it.onuId.uppercase(Locale.ROOT) },
                    { it.mac.uppercase(Locale.ROOT) }
                )
            )
        val latestUpdated = items.firstOrNull { it.updatedAt.isNotBlank() }?.updatedAt.orEmpty()
        return OltOnuResponse(
            total = items.size,
            lastUpdated = latestUpdated,
            data = items
        )
    }

    /**
     * Real-time listener reading strictly from Firestore `(default)` DB collection
     * `olt_onus_v2` with limit `1000L` and zero OLT or VPS IP exposure.
     */
    fun observeOltOnus(): Flow<Result<OltOnuResponse>> = callbackFlow {
        val registration = db.collection("olt_onus_v2")
            .limit(1000L)
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w("OneClickRepo", "observeOltOnus error: ${error.message}")
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(Result.success(buildOltOnuResponse(snapshot.documents)))
                }
            }
        awaitClose { registration.remove() }
    }

    /**
     * Manual refresh fetching strictly from Firestore `(default)` DB collection
     * `olt_onus_v2` with limit `1000L`.
     */
    suspend fun fetchOltOnusFromFirestore(): Result<OltOnuResponse> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("olt_onus_v2")
                .limit(1000L)
                .get()
                .await()
            Result.success(buildOltOnuResponse(snap.documents))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "fetchOltOnusFromFirestore failed", e)
            Result.failure(e)
        }
    }

    /**
     * Links an ONU MAC address into the selected registered customer's `onuMac` field
     * inside Firestore `(default)` DB `customers` collection.
     */
    suspend fun linkOnuMacToCustomer(
        customer: UnifiedCustomerEntry,
        mac: String,
        onu: OltOnuItem? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanMac = OltOnuItem.normalizeMacAddress(mac)
            if (cleanMac.isBlank() || cleanMac.equals("N/A", ignoreCase = true)) {
                return@withContext Result.failure(IllegalArgumentException("ONU MAC address is empty or invalid."))
            }
            val docId = customer.id.trim().ifBlank { customer.userId.trim() }
            if (docId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Customer document ID is missing."))
            }

            val payload = hashMapOf<String, Any>(
                "onuMac" to cleanMac,
                "onu_mac" to cleanMac,
                "macUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to "admin"
            )
            if (onu != null) {
                if (onu.olt.isNotBlank()) payload["oltPort"] = onu.olt
                if (onu.ponPort.isNotBlank()) payload["ponPort"] = onu.ponPort
                if (onu.onuId.isNotBlank()) payload["onuId"] = onu.onuId
            }

            db.collection("customers")
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()

            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "linkOnuMacToCustomer failed for ${customer.id}", e)
            Result.failure(e)
        }
    }

    private fun extractBooleanFlag(raw: Any?): Boolean = when (raw) {
        is Boolean -> raw
        is Number -> raw.toInt() != 0
        is String -> raw.trim().lowercase(Locale.ROOT) in setOf("true", "1", "yes", "loop", "detected", "active")
        else -> false
    }

    private fun formatPowerValue(raw: Any?): String = when (raw) {
        null -> "N/A"
        is Number -> String.format(Locale.US, "%.2f", raw.toDouble())
            .trimEnd('0')
            .trimEnd('.')
        else -> raw.toString().trim().let {
            if (it.isBlank() || it.equals("null", ignoreCase = true) || it == "--" || it == "-") "N/A" else it
        }
    }

    private fun parsePortEntry(
        defaultName: String,
        portType: String,
        raw: Any?
    ): OltPortStatusItem? {
        return when (raw) {
            is String -> OltPortStatusItem(
                name = defaultName.ifBlank { portType },
                portType = portType,
                status = raw.trim().ifBlank { "Unknown" }
            )
            is Map<*, *> -> {
                val map = raw.entries
                    .filter { it.key != null }
                    .associate { it.key.toString() to it.value }
                val name = extractScalarString(
                    map,
                    "name",
                    "port",
                    "portName",
                    "port_name",
                    "interface",
                    "id",
                    "pon",
                    "uplink"
                ).ifBlank { defaultName }
                val typeVal = extractScalarString(map, "portType", "port_type", "type", "category")
                    .ifBlank { portType }
                val statusVal = extractScalarString(map, "status", "state", "linkStatus", "link_status", "adminStatus")
                    .ifBlank { "Unknown" }
                val sfpRaw = formatPowerValue(
                    map["sfpPower"] ?: map["sfp_power"] ?: map["opticalPower"] ?: map["optical_power"] ?: map["power"]
                )
                val txRaw = formatPowerValue(map["txPower"] ?: map["tx_power"] ?: map["txDbm"] ?: map["opticalTx"])
                val rxRaw = formatPowerValue(map["rxPower"] ?: map["rx_power"] ?: map["rxDbm"] ?: map["opticalRx"])
                val desc = extractScalarString(map, "description", "desc", "label")
                val enabledRaw = map["enabled"] ?: map["adminEnabled"] ?: map["admin_enabled"]
                val adminStatusStr = extractScalarString(map, "adminStatus", "admin_status")
                val enabledFlag: Boolean? = when {
                    enabledRaw is Boolean -> enabledRaw
                    enabledRaw is Number -> enabledRaw.toInt() != 0
                    enabledRaw is String -> when (enabledRaw.trim().lowercase(Locale.ROOT)) {
                        "true", "1", "yes", "enabled", "up", "active" -> true
                        "false", "0", "no", "disabled", "down", "shutdown", "shut" -> false
                        else -> null
                    }
                    adminStatusStr.isNotBlank() -> when (adminStatusStr.trim().lowercase(Locale.ROOT)) {
                        "up", "enabled", "active", "on" -> true
                        "down", "disabled", "shutdown", "shut", "off" -> false
                        else -> null
                    }
                    else -> null
                }
                OltPortStatusItem(
                    name = name.ifBlank { typeVal },
                    portType = typeVal,
                    status = statusVal,
                    sfpPowerRaw = sfpRaw,
                    txPowerRaw = txRaw,
                    rxPowerRaw = rxRaw,
                    description = desc,
                    enabled = enabledFlag
                )
            }
            else -> null
        }
    }

    private fun parsePortList(raw: Any?, portType: String): List<OltPortStatusItem> {
        return when (raw) {
            is List<*> -> raw.mapIndexedNotNull { idx, entry ->
                parsePortEntry("$portType-${idx + 1}", portType, entry)
            }
            is Map<*, *> -> raw.entries
                .sortedBy { it.key.toString().uppercase(Locale.ROOT) }
                .mapNotNull { (key, value) ->
                    parsePortEntry(key.toString(), portType, value)
                }
            else -> emptyList()
        }
    }

    private fun parseLoopAlerts(
        data: Map<String, Any>,
        defaultOlt: String
    ): List<OltLoopAlert> {
        val alerts = mutableListOf<OltLoopAlert>()
        val rawLists = listOfNotNull(
            data["loopAlerts"],
            data["loop_alerts"],
            data["loopingMacs"],
            data["looping_macs"],
            data["loopMacs"],
            data["loop_macs"],
            data["loops"]
        )
        rawLists.forEach { rawList ->
            when (rawList) {
                is List<*> -> rawList.forEach { entry ->
                    when (entry) {
                        is String -> {
                            val norm = OltOnuItem.normalizeMacAddress(entry)
                            if (!norm.equals("N/A", ignoreCase = true)) {
                                alerts.add(
                                    OltLoopAlert(
                                        mac = norm,
                                        olt = defaultOlt,
                                        reason = "Loop detected on $defaultOlt"
                                    )
                                )
                            }
                        }
                        is Map<*, *> -> {
                            val map = entry.entries
                                .filter { it.key != null }
                                .associate { it.key.toString() to it.value }
                            val mac = OltOnuItem.normalizeMacAddress(
                                extractScalarString(map, "mac", "onuMac", "macAddress", "mac_address")
                            )
                            val olt = extractScalarString(map, "olt", "oltName", "oltId").ifBlank { defaultOlt }
                            val pon = extractScalarString(map, "pon", "ponPort", "pon_port", "port")
                            val onuId = extractScalarString(map, "onuId", "onu_id", "onu")
                            val reason = extractScalarString(map, "reason", "message", "status", "loopReason")
                                .ifBlank { "Loop detected on port" }
                            if (!mac.equals("N/A", ignoreCase = true) || pon.isNotBlank() || olt.isNotBlank()) {
                                alerts.add(
                                    OltLoopAlert(
                                        mac = if (mac.equals("N/A", ignoreCase = true)) "" else mac,
                                        olt = olt,
                                        ponPort = pon,
                                        onuId = onuId,
                                        reason = reason
                                    )
                                )
                            }
                        }
                    }
                }
                is String -> {
                    val norm = OltOnuItem.normalizeMacAddress(rawList)
                    if (!norm.equals("N/A", ignoreCase = true)) {
                        alerts.add(
                            OltLoopAlert(
                                mac = norm,
                                olt = defaultOlt,
                                reason = "Loop detected on $defaultOlt"
                            )
                        )
                    }
                }
            }
        }
        val singleMac = extractScalarString(data, "loopMac", "loop_mac", "loopingMac", "looping_mac")
        if (singleMac.isNotBlank()) {
            val norm = OltOnuItem.normalizeMacAddress(singleMac)
            if (!norm.equals("N/A", ignoreCase = true) && alerts.none { it.normalizedMac == norm }) {
                alerts.add(
                    OltLoopAlert(
                        mac = norm,
                        olt = defaultOlt,
                        ponPort = extractScalarString(data, "loopPon", "loop_pon", "pon", "ponPort"),
                        onuId = extractScalarString(data, "loopOnuId", "onuId", "onu_id"),
                        reason = extractScalarString(data, "loopReason", "loop_reason", "loopMessage")
                            .ifBlank { "Loop detected on $defaultOlt" }
                    )
                )
            }
        }
        return alerts
    }

    private fun parseUnauthOnuMap(
        map: Map<String, Any?>,
        defaultOlt: String
    ): OltUnauthOnuItem? {
        val rawMac = extractScalarString(map, "mac", "onuMac", "onu_mac", "macAddress", "mac_address")
        val normMac = OltOnuItem.normalizeMacAddress(rawMac)
        val olt = extractScalarString(map, "olt", "oltName", "oltId").ifBlank { defaultOlt }
        val pon = extractScalarString(map, "pon", "ponPort", "pon_port", "port", "interface")
        val onuId = extractScalarString(map, "onuId", "onu_id", "onu", "ontId", "ont_id")
        val serial = extractScalarString(map, "sn", "serial", "serialNumber", "serial_number", "ontSerial")
        val vendor = extractScalarString(map, "vendor", "vendorId", "brand")
        val model = extractScalarString(map, "model", "equipmentId", "deviceModel")
        val discoveredAt = formatRawTimestampField(
            map["discoveredAt"] ?: map["discovered_at"] ?: map["lastSeen"] ?: map["timestamp"] ?: map["seenAt"]
        )
        if (normMac.equals("N/A", ignoreCase = true) && serial.isBlank() && pon.isBlank()) {
            return null
        }
        return OltUnauthOnuItem(
            olt = olt,
            ponPort = pon,
            onuId = onuId,
            mac = if (normMac.equals("N/A", ignoreCase = true)) "" else normMac,
            serialNumber = serial,
            vendor = vendor,
            model = model,
            discoveredAt = discoveredAt
        )
    }

    private fun jsonObjectToMap(obj: JSONObject): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = obj.opt(k)?.takeUnless { it == JSONObject.NULL }
        }
        return map
    }

    private fun parseUnauthOnusFromJsonString(
        rawJson: String,
        defaultOlt: String
    ): List<OltUnauthOnuItem> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true) || trimmed == "[]") {
            return emptyList()
        }
        val items = mutableListOf<OltUnauthOnuItem>()
        try {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val elem = arr.opt(i)
                    when (elem) {
                        is JSONObject -> parseUnauthOnuMap(jsonObjectToMap(elem), defaultOlt)?.let(items::add)
                        is String -> {
                            val norm = OltOnuItem.normalizeMacAddress(elem)
                            if (!norm.equals("N/A", ignoreCase = true)) {
                                items.add(OltUnauthOnuItem(olt = defaultOlt, mac = norm))
                            }
                        }
                    }
                }
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val nestedArr = obj.optJSONArray("data")
                    ?: obj.optJSONArray("onus")
                    ?: obj.optJSONArray("unauthOnus")
                if (nestedArr != null) {
                    for (i in 0 until nestedArr.length()) {
                        val elem = nestedArr.optJSONObject(i) ?: continue
                        parseUnauthOnuMap(jsonObjectToMap(elem), defaultOlt)?.let(items::add)
                    }
                } else {
                    parseUnauthOnuMap(jsonObjectToMap(obj), defaultOlt)?.let(items::add)
                }
            }
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Failed parsing unauthOnusJson for $defaultOlt: ${e.message}")
        }
        return items
    }

    private fun parseUnauthOnus(
        data: Map<String, Any>,
        defaultOlt: String
    ): List<OltUnauthOnuItem> {
        val items = mutableListOf<OltUnauthOnuItem>()
        val jsonCandidates = listOfNotNull(
            data["unauthOnusJson"]?.toString(),
            data["unauth_onus_json"]?.toString()
        )
        jsonCandidates.forEach { jsonStr ->
            items.addAll(parseUnauthOnusFromJsonString(jsonStr, defaultOlt))
        }
        val listCandidates = listOfNotNull(
            data["unauthOnus"],
            data["unauth_onus"],
            data["unauthenticatedOnus"]
        )
        listCandidates.forEach { rawList ->
            when (rawList) {
                is String -> items.addAll(parseUnauthOnusFromJsonString(rawList, defaultOlt))
                is List<*> -> rawList.forEach { entry ->
                    if (entry is Map<*, *>) {
                        val map = entry.entries
                            .filter { it.key != null }
                            .associate { it.key.toString() to it.value }
                        parseUnauthOnuMap(map, defaultOlt)?.let(items::add)
                    } else if (entry is String) {
                        val norm = OltOnuItem.normalizeMacAddress(entry)
                        if (!norm.equals("N/A", ignoreCase = true)) {
                            items.add(OltUnauthOnuItem(olt = defaultOlt, mac = norm))
                        }
                    }
                }
            }
        }
        return items.distinctBy { if (it.hasValidMac) "${it.olt}_${it.normalizedMac}" else it.uniqueKey }
    }

    private fun isIgnoredOltAlarmMessage(msg: String): Boolean {
        val lower = msg.trim().lowercase(Locale.ROOT)
        return lower.contains("user login") ||
            lower.contains("user logout") ||
            lower.contains("user logged in") ||
            lower.contains("user logged out")
    }

    private fun parseAlarmMap(
        map: Map<String, Any?>,
        defaultOlt: String
    ): OltAlarmItem? {
        val message = extractScalarString(
            map,
            "message",
            "alarm",
            "description",
            "desc",
            "text",
            "info",
            "content",
            "event"
        )
        if (message.isBlank() || isIgnoredOltAlarmMessage(message)) return null
        val olt = extractScalarString(map, "olt", "oltName", "oltId").ifBlank { defaultOlt }
        val severity = extractScalarString(map, "severity", "level", "type", "status")
            .ifBlank { "WARN" }
            .uppercase(Locale.ROOT)
        val ts = formatRawTimestampField(
            map["timestamp"] ?: map["time"] ?: map["createdAt"] ?: map["date"]
        )
        return OltAlarmItem(olt = olt, message = message, severity = severity, timestamp = ts)
    }

    private fun parseAlarmsFromJsonString(
        rawJson: String,
        defaultOlt: String
    ): List<OltAlarmItem> {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true) || trimmed == "[]") {
            return emptyList()
        }
        val items = mutableListOf<OltAlarmItem>()
        try {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val elem = arr.opt(i)
                    when (elem) {
                        is JSONObject -> parseAlarmMap(jsonObjectToMap(elem), defaultOlt)?.let(items::add)
                        is String -> {
                            if (elem.isNotBlank() && !isIgnoredOltAlarmMessage(elem)) {
                                items.add(OltAlarmItem(olt = defaultOlt, message = elem.trim(), severity = "WARN"))
                            }
                        }
                    }
                }
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val nested = obj.optJSONArray("alarms") ?: obj.optJSONArray("data")
                if (nested != null) {
                    for (i in 0 until nested.length()) {
                        val elem = nested.optJSONObject(i) ?: continue
                        parseAlarmMap(jsonObjectToMap(elem), defaultOlt)?.let(items::add)
                    }
                } else {
                    parseAlarmMap(jsonObjectToMap(obj), defaultOlt)?.let(items::add)
                }
            }
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Failed parsing alarmsJson for $defaultOlt: ${e.message}")
        }
        return items
    }

    private fun parseOltAlarms(
        data: Map<String, Any>,
        defaultOlt: String
    ): List<OltAlarmItem> {
        val items = mutableListOf<OltAlarmItem>()
        listOfNotNull(data["alarmsJson"]?.toString(), data["alarms_json"]?.toString()).forEach { str ->
            items.addAll(parseAlarmsFromJsonString(str, defaultOlt))
        }
        val rawAlarms = data["alarms"]
        when (rawAlarms) {
            is String -> items.addAll(parseAlarmsFromJsonString(rawAlarms, defaultOlt))
            is List<*> -> rawAlarms.forEach { entry ->
                when (entry) {
                    is Map<*, *> -> {
                        val map = entry.entries
                            .filter { it.key != null }
                            .associate { it.key.toString() to it.value }
                        parseAlarmMap(map, defaultOlt)?.let(items::add)
                    }
                    is String -> {
                        if (entry.isNotBlank() && !isIgnoredOltAlarmMessage(entry)) {
                            items.add(OltAlarmItem(olt = defaultOlt, message = entry.trim(), severity = "WARN"))
                        }
                    }
                }
            }
        }
        return items.distinctBy { it.uniqueKey }
    }

    private fun buildOltStatusSnapshot(docs: List<DocumentSnapshot>): OltStatusSnapshot {
        val deviceMap = LinkedHashMap<String, OltDeviceStatus>()
        val topLevelLoops = mutableListOf<OltLoopAlert>()
        val topLevelUnauth = mutableListOf<OltUnauthOnuItem>()
        val topLevelAlarms = mutableListOf<OltAlarmItem>()
        var latestUpdated = ""

        docs.forEach { doc ->
            val docId = doc.id.trim()
            if (docId.equals("GENIEACS_DEVICES", ignoreCase = true) ||
                docId.equals("OUTAGE_ALERTS", ignoreCase = true)
            ) {
                return@forEach
            }
            val data = doc.data ?: return@forEach
            val oltRaw = extractScalarString(data, "olt", "oltName", "oltId", "name")
            val oltKey = when {
                oltRaw.isNotBlank() -> oltRaw.uppercase(Locale.ROOT)
                docId.contains("olt", ignoreCase = true) -> docId.uppercase(Locale.ROOT)
                else -> docId.uppercase(Locale.ROOT)
            }.replace("_", "-")
            val updated = formatRawTimestampField(
                data["updatedAt"] ?: data["lastUpdated"] ?: data["timestamp"] ?: data["syncedAt"]
            )
            if (latestUpdated.isBlank() && updated.isNotBlank()) {
                latestUpdated = updated
            }

            val uplinks = parsePortList(
                data["uplinkPorts"] ?: data["uplink_ports"] ?: data["uplinks"] ?: data["uplink"],
                "Uplink"
            )
            val pons = parsePortList(
                data["ponPorts"] ?: data["pon_ports"] ?: data["pons"] ?: data["pon"],
                "PON"
            )
            val loopFlag = extractBooleanFlag(
                data["loopDetected"] ?: data["loop_detected"] ?: data["isLoop"] ?: data["loopAlert"]
            )
            val docLoops = parseLoopAlerts(data, oltKey)
            topLevelLoops.addAll(docLoops)
            val docUnauth = parseUnauthOnus(data, oltKey)
            topLevelUnauth.addAll(docUnauth)
            topLevelAlarms.addAll(parseOltAlarms(data, oltKey))

            val isFlatPortDoc = uplinks.isEmpty() && pons.isEmpty() &&
                (data.containsKey("port") || data.containsKey("portName") || data.containsKey("portType") || data.containsKey("sfpPower") || data.containsKey("sfp_power"))
            if (isFlatPortDoc) {
                val pTypeRaw = extractScalarString(data, "portType", "port_type", "type", "category")
                val portName = extractScalarString(data, "port", "portName", "port_name", "name", "interface").ifBlank { docId }
                val isUplink = pTypeRaw.contains("uplink", ignoreCase = true) ||
                    portName.contains("uplink", ignoreCase = true) ||
                    portName.startsWith("GE", ignoreCase = true) ||
                    portName.startsWith("XGE", ignoreCase = true)
                val parsed = parsePortEntry(portName, if (isUplink) "Uplink" else "PON", data)
                val existing = deviceMap[oltKey] ?: OltDeviceStatus(id = oltKey, oltName = oltKey)
                val updatedUplinks = if (parsed != null && isUplink) existing.uplinkPorts + parsed else existing.uplinkPorts
                val updatedPons = if (parsed != null && !isUplink) existing.ponPorts + parsed else existing.ponPorts
                deviceMap[oltKey] = existing.copy(
                    uplinkPorts = updatedUplinks,
                    ponPorts = updatedPons,
                    loopDetected = existing.loopDetected || loopFlag || docLoops.isNotEmpty(),
                    loopAlerts = existing.loopAlerts + docLoops,
                    unauthOnus = (existing.unauthOnus + docUnauth).distinctBy { it.uniqueKey },
                    lastUpdated = existing.lastUpdated.ifBlank { updated }
                )
            } else {
                val overall = extractScalarString(data, "status", "oltStatus", "state")
                val existing = deviceMap[oltKey]
                deviceMap[oltKey] = OltDeviceStatus(
                    id = docId,
                    oltName = oltKey,
                    overallStatus = overall.ifBlank { existing?.overallStatus.orEmpty() },
                    uplinkPorts = (existing?.uplinkPorts.orEmpty() + uplinks)
                        .distinctBy { "${it.portType}_${it.name}" },
                    ponPorts = (existing?.ponPorts.orEmpty() + pons)
                        .distinctBy { "${it.portType}_${it.name}" },
                    loopDetected = (existing?.loopDetected == true) || loopFlag || docLoops.isNotEmpty(),
                    loopAlerts = (existing?.loopAlerts.orEmpty() + docLoops).distinctBy { it.uniqueKey },
                    unauthOnus = (existing?.unauthOnus.orEmpty() + docUnauth).distinctBy { it.uniqueKey },
                    lastUpdated = updated.ifBlank { existing?.lastUpdated.orEmpty() }
                )
            }
        }

        val sortedDevices = deviceMap.values.sortedBy { it.displayName.uppercase(Locale.ROOT) }
        return OltStatusSnapshot(
            devices = sortedDevices,
            loopAlerts = topLevelLoops.distinctBy { it.uniqueKey },
            unauthOnus = topLevelUnauth.distinctBy {
                if (it.hasValidMac) "${it.olt}_${it.normalizedMac}" else it.uniqueKey
            },
            alarms = topLevelAlarms.distinctBy { it.uniqueKey },
            lastUpdated = latestUpdated
        )
    }

    /**
     * Real-time listener reading Uplink/PON port status, SFP power, and loop alerts
     * strictly from Firestore `olt_status_v2` (zero OLT/VPS IP exposure).
     */
    fun observeOltStatus(): Flow<Result<OltStatusSnapshot>> = callbackFlow {
        val registration = db.collection("olt_status_v2")
            .limit(100L)
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w("OneClickRepo", "observeOltStatus error: ${error.message}")
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(Result.success(buildOltStatusSnapshot(snapshot.documents)))
                }
            }
        awaitClose { registration.remove() }
    }

    /**
     * Manual fetch of Uplink/PON port status and SFP power from Firestore `olt_status_v2`.
     */
    suspend fun fetchOltStatusFromFirestore(): Result<OltStatusSnapshot> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("olt_status_v2")
                .limit(100L)
                .get()
                .await()
            Result.success(buildOltStatusSnapshot(snap.documents))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "fetchOltStatusFromFirestore failed", e)
            Result.failure(e)
        }
    }

    /**
     * Writes an operator control command into Firestore `olt_commands` for the private
     * sync service to execute against the OLTs (zero OLT/VPS IP exposure).
     */
    suspend fun enqueueOltCommand(
        action: String,
        olt: String = "",
        ponPort: String = "",
        onuId: String = "",
        mac: String = "",
        serialNumber: String = "",
        enabled: Boolean? = null,
        description: String = "",
        reason: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanAction = action.trim().lowercase(Locale.ROOT)
            if (cleanAction !in ALLOWED_OLT_ACTIONS) {
                return@withContext Result.failure(IllegalArgumentException("Unsupported or disallowed OLT command: '$cleanAction'."))
            }
            val authOp = requireAuthorizedOperator()
                ?: return@withContext Result.failure(SecurityException("Operator session required to execute OLT commands."))
            if (containsForbiddenLiveIp(olt, ponPort, onuId, mac, serialNumber, description, reason)) {
                return@withContext Result.failure(SecurityException("Blocked restricted IP address in OLT command payload."))
            }
            val normalizedMac = if (mac.isNotBlank()) OltOnuItem.normalizeMacAddress(mac) else ""
            val payload = hashMapOf<String, Any>(
                "action" to cleanAction,
                "status" to "pending",
                "operatorId" to authOp.first,
                "operatorSessionId" to authOp.second,
                "requestedBy" to authOp.first,
                "source" to "OneClickAdmin_Sync",
                "timeoutMs" to COMMAND_TIMEOUT_MS,
                "retryCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to System.currentTimeMillis()
            )
            if (olt.isNotBlank()) payload["olt"] = olt.trim()
            if (ponPort.isNotBlank()) {
                payload["pon"] = ponPort.trim()
                payload["ponPort"] = ponPort.trim()
            }
            if (onuId.isNotBlank()) payload["onuId"] = onuId.trim()
            if (normalizedMac.isNotBlank() && !normalizedMac.equals("N/A", ignoreCase = true)) {
                payload["mac"] = normalizedMac
            }
            if (serialNumber.isNotBlank()) payload["serialNumber"] = serialNumber.trim()
            if (enabled != null) payload["enabled"] = enabled
            if (description.isNotBlank()) payload["description"] = description.trim()
            if (reason.isNotBlank()) payload["reason"] = reason.trim()

            val docRef = db.collection("olt_commands")
                .add(payload)
                .await()
            writeCommandAuditLog(cleanAction, "olt_commands", docRef.id, authOp.first, "olt=$olt pon=$ponPort onu=$onuId")
            Result.success(docRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "enqueueOltCommand($action) failed", e)
            Result.failure(e)
        }
    }

    suspend fun requestRefreshOlt(): Result<String> =
        enqueueOltCommand(action = "refresh_olt", reason = "Manual admin refresh from Control Center")

    suspend fun whitelistOnuMac(onu: OltOnuItem): Result<String> =
        enqueueOltCommand(
            action = "whitelist_mac",
            olt = onu.olt,
            ponPort = onu.ponPort,
            onuId = onu.onuId,
            mac = onu.normalizedMac
        )

    suspend fun blacklistOnuMac(
        mac: String,
        olt: String = "",
        ponPort: String = "",
        onuId: String = "",
        reason: String = ""
    ): Result<String> =
        enqueueOltCommand(
            action = "blacklist_mac",
            olt = olt,
            ponPort = ponPort,
            onuId = onuId,
            mac = mac,
            reason = reason
        )

    suspend fun rebootOnu(onu: OltOnuItem): Result<String> =
        enqueueOltCommand(
            action = "reboot_onu",
            olt = onu.olt,
            ponPort = onu.ponPort,
            onuId = onu.onuId,
            mac = onu.normalizedMac
        )

    suspend fun editOnuDescription(onu: OltOnuItem, newDescription: String): Result<String> =
        enqueueOltCommand(
            action = "set_description",
            olt = onu.olt,
            ponPort = onu.ponPort,
            onuId = onu.onuId,
            mac = onu.normalizedMac,
            description = newDescription.trim()
        )

    suspend fun approveUnauthOnu(unauth: OltUnauthOnuItem): Result<String> =
        enqueueOltCommand(
            action = "approve_onu",
            olt = unauth.olt,
            ponPort = unauth.ponPort,
            onuId = unauth.onuId,
            mac = unauth.normalizedMac,
            serialNumber = unauth.serialNumber,
            reason = "Approved & bound from Control Center"
        )

    suspend fun deleteOnu(onu: OltOnuItem): Result<String> =
        enqueueOltCommand(
            action = "delete_onu",
            olt = onu.olt,
            ponPort = onu.ponPort,
            onuId = onu.onuId,
            mac = onu.normalizedMac,
            reason = "Unbound from Control Center"
        )

    suspend fun togglePonPort(
        olt: String,
        ponPort: String,
        enabled: Boolean
    ): Result<String> =
        enqueueOltCommand(
            action = "toggle_pon",
            olt = olt,
            ponPort = ponPort,
            enabled = enabled,
            reason = if (enabled) "Enable PON port from Control Center" else "Disable PON port from Control Center"
        )

    suspend fun autoLinkCustomers(): Result<String> =
        enqueueOltCommand(
            action = "auto_link_customers",
            reason = "1-tap auto-link OLT descriptions to customers"
        )

    suspend fun importCustomersFromOlt(): Result<String> =
        enqueueOltCommand(
            action = "import_customers_from_olt",
            reason = "Import all live OLT ONUs as Customer profiles with linked MAC and Rx Power"
        )

    /**
     * Writes a MikroTik PPPoE control command strictly into Firestore `mikrotik_commands`
     * (zero router or VPS IP exposure).
     */
    suspend fun setMikrotikPppoeState(
        userId: String,
        pppoeUsername: String,
        enabled: Boolean,
        reason: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val authOp = requireAuthorizedOperator()
                ?: return@withContext Result.failure(SecurityException("Operator session required for MikroTik commands."))
            val cleanUserId = userId.trim()
            val cleanUsername = pppoeUsername.trim().ifBlank { cleanUserId }
            if (cleanUserId.isBlank() && cleanUsername.isBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Customer User ID or PPPoE username is required.")
                )
            }
            val payload = hashMapOf<String, Any>(
                "action" to "set_pppoe_state",
                "userId" to cleanUserId,
                "pppoeUsername" to cleanUsername,
                "enabled" to enabled,
                "status" to "pending",
                "operatorId" to authOp.first,
                "operatorSessionId" to authOp.second,
                "requestedBy" to authOp.first,
                "source" to "OneClickAdmin_Sync",
                "timeoutMs" to COMMAND_TIMEOUT_MS,
                "retryCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to System.currentTimeMillis()
            )
            if (reason.isNotBlank()) payload["reason"] = reason.trim()

            val docRef = db.collection("mikrotik_commands")
                .add(payload)
                .await()
            writeCommandAuditLog("set_pppoe_state", "mikrotik_commands", docRef.id, authOp.first, "user=$cleanUsername enabled=$enabled")
            Result.success(docRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "setMikrotikPppoeState failed for $userId/$pppoeUsername", e)
            Result.failure(e)
        }
    }

    private fun parseGenieAcsDeviceMap(map: Map<String, Any?>): GenieAcsDevice? {
        val deviceId = extractScalarString(map, "deviceId", "device_id", "id", "_id")
        val serial = extractScalarString(map, "serialNumber", "serial_number", "serial", "ontSerial", "sn")
        val manufacturer = extractScalarString(map, "manufacturer", "vendor", "brand")
        val model = extractScalarString(map, "model", "productClass", "product_class", "modelName")
        val statusRaw = extractScalarString(map, "status", "state", "connectionStatus")
        val onlineExplicit = map["online"] ?: map["isOnline"] ?: map["is_online"]
        val isOnline = when (onlineExplicit) {
            is Boolean -> onlineExplicit
            is Number -> onlineExplicit.toInt() != 0
            is String -> onlineExplicit.trim().lowercase(Locale.ROOT) in setOf("true", "1", "yes", "online", "up", "connected")
            else -> {
                val s = statusRaw.trim().lowercase(Locale.ROOT)
                s == "online" || s == "up" || s == "connected" || s == "active"
            }
        }
        val pppoeUsername = extractScalarString(
            map,
            "pppoeUsername",
            "pppoe_username",
            "pppoeUser",
            "username",
            "wanUsername"
        )
        val wifiSsid = extractScalarString(
            map,
            "wifiSsid",
            "wifi_ssid",
            "ssid",
            "wlanSsid",
            "ssid24"
        )
        val wanIp = extractScalarString(
            map,
            "wanIp",
            "wan_ip",
            "ip",
            "ipAddress",
            "externalIp"
        )
        val mac = extractScalarString(
            map,
            "mac",
            "wanMac",
            "onuMac",
            "macAddress",
            "mac_address"
        )
        val customerName = extractScalarString(
            map,
            "customerName",
            "customer_name",
            "customer",
            "subscriberName",
            "ownerName"
        )
        val lastInform = formatRawTimestampField(
            map["lastInform"] ?: map["last_inform"] ?: map["lastSeen"] ?: map["updatedAt"]
        )
        val connectedDevices = parseGenieAcsConnectedDevices(
            map["connectedDevices"] ?: map["connected_devices"] ?: map["hosts"] ?: map["clients"] ?: map["lanHosts"]
        )
        val explicitCountRaw = map["connectedCount"] ?: map["connected_count"] ?: map["hostsCount"] ?: map["clientsCount"]
        val connectedCount = when (explicitCountRaw) {
            is Number -> explicitCountRaw.toInt().coerceAtLeast(0)
            is String -> explicitCountRaw.trim().toIntOrNull()?.coerceAtLeast(0) ?: connectedDevices.size
            else -> connectedDevices.size
        }
        val qosProfile = extractScalarString(
            map,
            "qosMode",
            "qosProfile",
            "qos_mode",
            "qos_profile"
        )
        val gamingModeEnabled = extractBoolean(
            map,
            false,
            "gamingModeEnabled",
            "gamingMode",
            "gaming_mode",
            "qosGaming",
            "wfhMode"
        ) || qosProfile.trim().lowercase(Locale.ROOT) in setOf("gaming", "gaming_wfh", "wfh", "priority", "low_latency", "enabled", "on")
        if (deviceId.isBlank() && serial.isBlank() && mac.isBlank()) return null
        return GenieAcsDevice(
            deviceId = deviceId,
            serialNumber = serial,
            manufacturer = manufacturer,
            model = model,
            isOnline = isOnline,
            statusRaw = statusRaw.ifBlank { if (isOnline) "Online" else "Offline" },
            pppoeUsername = pppoeUsername,
            wifiSsid = wifiSsid,
            wanIp = wanIp,
            mac = mac,
            customerName = customerName,
            lastInform = lastInform,
            connectedDevices = connectedDevices,
            connectedCount = connectedCount,
            gamingModeEnabled = gamingModeEnabled,
            qosProfile = qosProfile
        )
    }

    private fun parseGenieAcsConnectedDevices(raw: Any?): List<GenieAcsConnectedDevice> {
        if (raw == null) return emptyList()
        val itemMaps = mutableListOf<Map<String, Any?>>()
        when (raw) {
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    raw.optJSONObject(i)?.let { itemMaps.add(jsonObjectToMap(it)) }
                }
            }
            is List<*> -> {
                raw.forEach { elem ->
                    when (elem) {
                        is JSONObject -> itemMaps.add(jsonObjectToMap(elem))
                        is Map<*, *> -> {
                            itemMaps.add(
                                elem.entries
                                    .filter { it.key != null }
                                    .associate { it.key.toString() to it.value }
                            )
                        }
                    }
                }
            }
            is String -> {
                val trimmed = raw.trim()
                if (trimmed.startsWith("[")) {
                    runCatching {
                        val arr = JSONArray(trimmed)
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { itemMaps.add(jsonObjectToMap(it)) }
                        }
                    }
                }
            }
        }
        return itemMaps.mapNotNull { devMap ->
            val name = extractScalarString(
                devMap,
                "name",
                "hostName",
                "hostname",
                "deviceName",
                "label"
            )
            val ip = extractScalarString(
                devMap,
                "ip",
                "ipAddress",
                "ip_address",
                "ipv4"
            )
            val mac = extractScalarString(
                devMap,
                "mac",
                "macAddress",
                "mac_address",
                "physAddress"
            )
            val iface = extractScalarString(
                devMap,
                "interface",
                "interfaceType",
                "layer2Interface",
                "type",
                "connectionType"
            )
            val active = extractBoolean(devMap, true, "active", "online", "isOnline")
            if (name.isBlank() && ip.isBlank() && mac.isBlank()) null
            else GenieAcsConnectedDevice(
                name = name,
                ip = ip,
                mac = mac,
                interfaceType = iface,
                active = active
            )
        }
    }

    private fun parseGenieAcsSnapshot(doc: DocumentSnapshot?): GenieAcsDevicesSnapshot {
        val data = doc?.data ?: return GenieAcsDevicesSnapshot()
        val lastUpdated = formatRawTimestampField(
            data["updatedAt"] ?: data["lastUpdated"] ?: data["syncedAt"] ?: data["timestamp"]
        )
        val devices = mutableListOf<GenieAcsDevice>()
        val rawJson = (data["devicesJson"] ?: data["devices_json"])?.toString()?.trim().orEmpty()
        if (rawJson.isNotBlank() && !rawJson.equals("null", ignoreCase = true) && rawJson != "[]") {
            try {
                if (rawJson.startsWith("[")) {
                    val arr = JSONArray(rawJson)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        parseGenieAcsDeviceMap(jsonObjectToMap(obj))?.let(devices::add)
                    }
                } else if (rawJson.startsWith("{")) {
                    val root = JSONObject(rawJson)
                    val arr = root.optJSONArray("devices") ?: root.optJSONArray("data")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            parseGenieAcsDeviceMap(jsonObjectToMap(obj))?.let(devices::add)
                        }
                    } else {
                        parseGenieAcsDeviceMap(jsonObjectToMap(root))?.let(devices::add)
                    }
                }
            } catch (e: Exception) {
                Log.w("OneClickRepo", "Failed parsing GENIEACS_DEVICES devicesJson: ${e.message}")
            }
        }
        if (devices.isEmpty()) {
            val rawList = data["devices"]
            if (rawList is List<*>) {
                rawList.forEach { entry ->
                    if (entry is Map<*, *>) {
                        val map = entry.entries
                            .filter { it.key != null }
                            .associate { it.key.toString() to it.value }
                        parseGenieAcsDeviceMap(map)?.let(devices::add)
                    }
                }
            }
        }
        val sorted = devices
            .distinctBy { it.uniqueKey }
            .sortedWith(compareByDescending<GenieAcsDevice> { it.isOnline }.thenBy { it.displaySerial.uppercase(Locale.ROOT) })
        return GenieAcsDevicesSnapshot(devices = sorted, lastUpdated = lastUpdated)
    }

    /**
     * Real-time listener reading connected GenieACS ONT routers strictly from
     * Firestore `olt_status_v2/GENIEACS_DEVICES` (`devicesJson`) — zero IP exposure.
     */
    fun observeGenieAcsDevices(): Flow<Result<GenieAcsDevicesSnapshot>> = callbackFlow {
        val registration = db.collection("olt_status_v2")
            .document("GENIEACS_DEVICES")
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w("OneClickRepo", "observeGenieAcsDevices error: ${error.message}")
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                trySend(Result.success(parseGenieAcsSnapshot(snapshot)))
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchGenieAcsDevices(): Result<GenieAcsDevicesSnapshot> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("olt_status_v2")
                .document("GENIEACS_DEVICES")
                .get()
                .await()
            Result.success(parseGenieAcsSnapshot(snap))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "fetchGenieAcsDevices failed", e)
            Result.failure(e)
        }
    }

    /**
     * Queues a GenieACS `provision_wan` command in `router_commands` (NO VLAN field)
     * with matched `olt`, `onuId`, `mac`, and `customerName` so the private worker
     * configures PPPoE and updates the live DBC OLT Description automatically.
     */
    suspend fun provisionGenieAcsWan(
        deviceId: String,
        ontSerial: String,
        customerName: String,
        userId: String,
        customerDocId: String,
        pppoeUsername: String,
        pppoePassword: String,
        pppoeServiceName: String,
        matchedOnu: OltOnuItem?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanSerial = ontSerial.trim()
            val cleanPppoeUser = pppoeUsername.trim()
            val cleanCustomerName = customerName.trim().ifBlank { cleanPppoeUser }
            val cleanServiceName = pppoeServiceName.trim()
            if (cleanSerial.isBlank() && deviceId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Select a router or enter an ONT Serial."))
            }
            if (cleanPppoeUser.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("PPPoE Username is required."))
            }
            if (pppoePassword.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("PPPoE Password is required."))
            }

            val payload = hashMapOf<String, Any>(
                "action" to "provision_wan",
                "triggerMode" to "manual_admin_confirm",
                "status" to "pending",
                "deviceId" to deviceId.trim().ifBlank { cleanSerial },
                "ontSerial" to cleanSerial,
                "serialNumber" to cleanSerial,
                "customerName" to cleanCustomerName,
                "description" to cleanCustomerName,
                "pppoeUsername" to cleanPppoeUser,
                "pppoePassword" to pppoePassword,
                "pppoeServiceName" to cleanServiceName,
                "requestedBy" to "admin",
                "source" to "OneClickAdmin_Sync",
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to System.currentTimeMillis()
            )
            if (userId.isNotBlank()) payload["userId"] = userId.trim()
            if (matchedOnu != null) {
                if (matchedOnu.olt.isNotBlank()) payload["olt"] = matchedOnu.olt
                if (matchedOnu.ponPort.isNotBlank()) {
                    payload["pon"] = matchedOnu.ponPort
                    payload["ponPort"] = matchedOnu.ponPort
                }
                if (matchedOnu.onuId.isNotBlank()) payload["onuId"] = matchedOnu.onuId
                if (matchedOnu.hasValidMac) payload["mac"] = matchedOnu.normalizedMac
            }

            val authOp = requireAuthorizedOperator()
                ?: return@withContext Result.failure(SecurityException("Operator session required for WAN provisioning."))
            if (containsForbiddenLiveIp(cleanSerial, cleanPppoeUser, cleanServiceName)) {
                return@withContext Result.failure(SecurityException("Blocked restricted IP address in WAN provisioning payload."))
            }
            val commandDocRef = db.collection("router_commands").document()
            payload["operatorId"] = authOp.first
            payload["operatorSessionId"] = authOp.second
            payload["requestedBy"] = authOp.first
            payload["timeoutMs"] = COMMAND_TIMEOUT_MS
            payload["retryCount"] = 0
            val batch = db.batch()
            batch.set(commandDocRef, payload)
            val cleanDocId = customerDocId.trim()
            if (cleanDocId.isNotBlank()) {
                val customerUpdates = hashMapOf<String, Any>(
                    "ontSerial" to cleanSerial,
                    "ont_serial" to cleanSerial,
                    "pppoeUsername" to cleanPppoeUser,
                    "pppoePassword" to pppoePassword,
                    "pppoeServiceName" to cleanServiceName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (matchedOnu != null && matchedOnu.hasValidMac) {
                    customerUpdates["onuMac"] = matchedOnu.normalizedMac
                }
                batch.set(db.collection("customers").document(cleanDocId), customerUpdates, SetOptions.merge())
            }
            batch.commit().await()
            writeCommandAuditLog("provision_wan", "router_commands", commandDocRef.id, authOp.first, "serial=$cleanSerial userId=$userId")
            Result.success(commandDocRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "provisionGenieAcsWan failed", e)
            Result.failure(e)
        }
    }

    suspend fun enqueueRouterCommand(
        action: String,
        device: GenieAcsDevice,
        extras: Map<String, Any> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanAction = action.trim().lowercase(Locale.ROOT)
            if (cleanAction !in ALLOWED_ROUTER_ACTIONS) {
                return@withContext Result.failure(IllegalArgumentException("Unsupported or disallowed router command: '$cleanAction'."))
            }
            val authOp = requireAuthorizedOperator()
                ?: return@withContext Result.failure(SecurityException("Operator session required for router commands."))
            val payload = hashMapOf<String, Any>(
                "action" to cleanAction,
                "status" to "pending",
                "triggerMode" to "manual_admin_confirm",
                "deviceId" to device.displayId,
                "ontSerial" to device.displaySerial,
                "serialNumber" to device.displaySerial,
                "operatorId" to authOp.first,
                "operatorSessionId" to authOp.second,
                "requestedBy" to authOp.first,
                "source" to "OneClickAdmin_Sync",
                "timeoutMs" to COMMAND_TIMEOUT_MS,
                "retryCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to System.currentTimeMillis()
            )
            if (device.hasValidMac) payload["mac"] = device.normalizedMac
            if (device.customerName.isNotBlank()) payload["customerName"] = device.customerName
            if (device.pppoeUsername.isNotBlank()) payload["pppoeUsername"] = device.pppoeUsername
            payload.putAll(extras)

            val docRef = db.collection("router_commands").add(payload).await()
            writeCommandAuditLog(cleanAction, "router_commands", docRef.id, authOp.first, "serial=${device.displaySerial}")
            Result.success(docRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "enqueueRouterCommand($action) failed", e)
            Result.failure(e)
        }
    }

    suspend fun updateGenieAcsWifi(
        device: GenieAcsDevice,
        newSsid: String,
        newPassword: String
    ): Result<String> = enqueueRouterCommand(
        action = "update_wifi",
        device = device,
        extras = buildMap {
            put("ssid", newSsid.trim())
            put("wifiSsid", newSsid.trim())
            if (newPassword.isNotBlank()) {
                put("wifiPassword", newPassword)
                put("password", newPassword)
            }
        }
    )

    suspend fun rebootGenieAcsRouter(device: GenieAcsDevice): Result<String> =
        enqueueRouterCommand(action = "reboot_router", device = device)

    suspend fun refreshGenieAcsRouter(device: GenieAcsDevice): Result<String> =
        enqueueRouterCommand(action = "refresh_router", device = device)

    /**
     * 1-Tap Gaming / WFH QoS Toggle: writes `action: "set_gaming_mode"` to `router_commands`
     * with matched router/customer/OLT identifiers and persists `gamingModeEnabled` on the
     * linked `customers/{docId}` record when available. Zero OLT or VPS IPs are exposed.
     */
    suspend fun setRouterGamingMode(
        enabled: Boolean,
        device: GenieAcsDevice? = null,
        customer: UnifiedCustomerEntry? = null,
        matchedOnu: OltOnuItem? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolvedSerial = device?.displaySerial?.takeUnless { it == "Unknown" }
                ?: customer?.ontSerial?.trim().orEmpty()
            val resolvedDeviceId = device?.displayId?.takeUnless { it == "Unknown" }
                ?: resolvedSerial
            val resolvedMac = device?.normalizedMac?.takeUnless { it == "N/A" }
                ?: matchedOnu?.normalizedMac?.takeUnless { it == "N/A" }
                ?: OltOnuItem.normalizeMacAddress(customer?.onuMac.orEmpty()).takeUnless { it == "N/A" }
                ?: ""
            val resolvedPppoe = customer?.pppoeUsername?.trim()?.ifBlank {
                device?.pppoeUsername?.trim().orEmpty()
            } ?: device?.pppoeUsername?.trim().orEmpty()
            val resolvedUserId = customer?.userId?.trim()?.ifBlank {
                if (customer.collection == "customers") customer.id else ""
            }.orEmpty()
            val resolvedCustomerName = customer?.name?.trim()?.ifBlank {
                device?.customerName?.trim().orEmpty()
            } ?: device?.customerName?.trim().orEmpty()

            if (resolvedDeviceId.isBlank() && resolvedSerial.isBlank() && resolvedMac.isBlank() && resolvedPppoe.isBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException("No router serial, MAC, or PPPoE username found for this customer.")
                )
            }

            val qosMode = if (enabled) "gaming_wfh" else "standard"
            val payload = hashMapOf<String, Any>(
                "action" to "set_gaming_mode",
                "enabled" to enabled,
                "gamingMode" to enabled,
                "gamingModeEnabled" to enabled,
                "qosMode" to qosMode,
                "priorityProfile" to qosMode,
                "triggerMode" to "manual_admin_confirm",
                "status" to "pending",
                "requestedBy" to "admin",
                "source" to "OneClickAdmin_Sync",
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to System.currentTimeMillis()
            )
            if (resolvedDeviceId.isNotBlank()) payload["deviceId"] = resolvedDeviceId
            if (resolvedSerial.isNotBlank()) {
                payload["ontSerial"] = resolvedSerial
                payload["serialNumber"] = resolvedSerial
            }
            if (resolvedMac.isNotBlank()) payload["mac"] = resolvedMac
            if (resolvedPppoe.isNotBlank()) payload["pppoeUsername"] = resolvedPppoe
            if (resolvedUserId.isNotBlank()) payload["userId"] = resolvedUserId
            if (resolvedCustomerName.isNotBlank()) payload["customerName"] = resolvedCustomerName
            if (matchedOnu != null) {
                if (matchedOnu.olt.isNotBlank()) payload["olt"] = matchedOnu.olt
                if (matchedOnu.ponPort.isNotBlank()) {
                    payload["pon"] = matchedOnu.ponPort
                    payload["ponPort"] = matchedOnu.ponPort
                }
                if (matchedOnu.onuId.isNotBlank()) payload["onuId"] = matchedOnu.onuId
            }

            val authOp = requireAuthorizedOperator()
                ?: return@withContext Result.failure(SecurityException("Operator session required for QoS commands."))
            payload["operatorId"] = authOp.first
            payload["operatorSessionId"] = authOp.second
            payload["requestedBy"] = authOp.first
            payload["timeoutMs"] = COMMAND_TIMEOUT_MS
            payload["retryCount"] = 0
            val commandRef = db.collection("router_commands").document()
            val batch = db.batch()
            batch.set(commandRef, payload)
            val customerDocId = customer?.takeIf { it.collection == "customers" && it.id.isNotBlank() }?.id.orEmpty()
            if (customerDocId.isNotBlank()) {
                val updates = hashMapOf<String, Any>(
                    "gamingModeEnabled" to enabled,
                    "gamingMode" to enabled,
                    "qosMode" to qosMode,
                    "gamingModeUpdatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(db.collection("customers").document(customerDocId), updates, SetOptions.merge())
            }
            batch.commit().await()
            writeCommandAuditLog("set_gaming_mode", "router_commands", commandRef.id, authOp.first, "enabled=$enabled serial=$resolvedSerial")
            Result.success(commandRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "setRouterGamingMode(enabled=$enabled) failed", e)
            Result.failure(e)
        }
    }

    private fun parseOutageItemMap(map: Map<String, Any?>): OltOutageItem? {
        val olt = extractScalarString(map, "olt", "oltName", "device", "oltId")
        val pon = extractScalarString(map, "pon", "ponPort", "pon_port", "port", "interface")
        val offlineCount = extractDouble(map["offlineCount"] ?: map["offline_count"] ?: map["offline"] ?: map["count"]).toInt()
        val totalCount = extractDouble(map["totalCount"] ?: map["total_count"] ?: map["total"]).toInt()
        val reason = extractScalarString(map, "reason", "message", "summary", "alert")
        val detectedAt = formatRawTimestampField(
            map["detectedAt"] ?: map["detected_at"] ?: map["timestamp"] ?: map["updatedAt"] ?: map["lastSeen"]
        )
        val rawDesc = map["descriptions"] ?: map["customers"] ?: map["affectedDescriptions"] ?: map["affectedCustomers"] ?: map["customerNames"] ?: map["description"]
        val descriptions = when (rawDesc) {
            is List<*> -> rawDesc.mapNotNull { entry ->
                when (entry) {
                    is Map<*, *> -> {
                        val m = entry.entries.filter { it.key != null }.associate { it.key.toString() to it.value }
                        extractScalarString(m, "description", "customerName", "name", "label", "onuId")
                            .takeIf { it.isNotBlank() }
                    }
                    else -> entry?.toString()?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                }
            }.distinct()
            is String -> rawDesc.split(",", "\n", "|").map { it.trim() }.filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            else -> emptyList()
        }
        if (olt.isBlank() && pon.isBlank() && offlineCount <= 0 && descriptions.isEmpty() && reason.isBlank()) return null
        return OltOutageItem(
            olt = olt.uppercase(Locale.ROOT).replace("_", "-"),
            ponPort = pon.uppercase(Locale.ROOT),
            offlineCount = offlineCount,
            totalCount = totalCount,
            descriptions = descriptions,
            reason = reason,
            detectedAt = detectedAt
        )
    }

    private fun parseRxPowerDbm(raw: String): Double? {
        val cleaned = raw.trim()
        if (cleaned.isBlank() || cleaned.equals("N/A", ignoreCase = true) || cleaned.equals("null", ignoreCase = true) || cleaned == "--") {
            return null
        }
        return Regex("-?\\d+(?:\\.\\d+)?")
            .find(cleaned)
            ?.value
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
    }

    private fun parseWeakSignalItemMap(map: Map<String, Any?>): OltWeakSignalItem? {
        val olt = extractScalarString(map, "olt", "oltName", "oltId")
        val pon = extractScalarString(map, "pon", "ponPort", "pon_port", "port")
        val onuId = extractScalarString(map, "onuId", "onu_id", "onu", "id")
        val mac = extractScalarString(map, "mac", "macAddress", "onuMac")
        val description = extractScalarString(map, "description", "customerName", "label", "name", "desc").ifBlank { "N/A" }
        val rxRaw = extractScalarString(map, "rxPower", "rx_power", "rx", "rxDbm").ifBlank { "N/A" }
        val txRaw = extractScalarString(map, "txPower", "tx_power", "tx", "txDbm").ifBlank { "N/A" }
        val status = extractScalarString(map, "status", "state")
        val rxDbm = parseRxPowerDbm(rxRaw)
        if (mac.isBlank() && onuId.isBlank() && description == "N/A" && rxRaw == "N/A") return null
        return OltWeakSignalItem(
            olt = olt.uppercase(Locale.ROOT).replace("_", "-"),
            ponPort = pon.uppercase(Locale.ROOT),
            onuId = onuId,
            mac = mac,
            description = description,
            rxPowerRaw = rxRaw,
            rxPowerDbm = rxDbm,
            txPowerRaw = txRaw,
            status = status
        )
    }

    private fun parseJsonArrayMaps(raw: String): List<Map<String, Any?>> {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true) || trimmed == "[]") return emptyList()
        return try {
            val out = mutableListOf<Map<String, Any?>>()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    out.add(jsonObjectToMap(obj))
                }
            } else if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                val arr = root.optJSONArray("outages")
                    ?: root.optJSONArray("weakSignals")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONArray("data")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        out.add(jsonObjectToMap(obj))
                    }
                } else {
                    out.add(jsonObjectToMap(root))
                }
            }
            out
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Failed parsing OUTAGE_ALERTS JSON array: ${e.message}")
            emptyList()
        }
    }

    private fun parseOutageAlertsSnapshot(doc: DocumentSnapshot?): OltOutageAlertsSnapshot {
        val data = doc?.data ?: return OltOutageAlertsSnapshot()
        val hasOutageRaw = data["hasOutage"] ?: data["has_outage"]
        val hasOutageFlag = when (hasOutageRaw) {
            is Boolean -> hasOutageRaw
            is String -> hasOutageRaw.equals("true", ignoreCase = true)
            else -> false
        }
        val weakCountRaw = extractDouble(data["weakCount"] ?: data["weak_count"]).toInt()
        val updated = formatRawTimestampField(
            data["updatedAt"] ?: data["lastUpdated"] ?: data["syncedAt"] ?: data["timestamp"]
        )

        val outages = mutableListOf<OltOutageItem>()
        val outagesJson = (data["outagesJson"] ?: data["outages_json"])?.toString().orEmpty()
        parseJsonArrayMaps(outagesJson).forEach { parseOutageItemMap(it)?.let(outages::add) }
        if (outages.isEmpty()) {
            val rawList = data["outages"]
            if (rawList is List<*>) {
                rawList.forEach { entry ->
                    if (entry is Map<*, *>) {
                        val map = entry.entries.filter { it.key != null }.associate { it.key.toString() to it.value }
                        parseOutageItemMap(map)?.let(outages::add)
                    }
                }
            }
        }

        val weakSignals = mutableListOf<OltWeakSignalItem>()
        val weakJson = (data["weakSignalsJson"] ?: data["weak_signals_json"])?.toString().orEmpty()
        parseJsonArrayMaps(weakJson).forEach { parseWeakSignalItemMap(it)?.let(weakSignals::add) }
        if (weakSignals.isEmpty()) {
            val rawList = data["weakSignals"] ?: data["weak_signals"]
            if (rawList is List<*>) {
                rawList.forEach { entry ->
                    if (entry is Map<*, *>) {
                        val map = entry.entries.filter { it.key != null }.associate { it.key.toString() to it.value }
                        parseWeakSignalItemMap(map)?.let(weakSignals::add)
                    }
                }
            }
        }

        val sortedWeak = weakSignals
            .distinctBy { it.uniqueKey }
            .sortedBy { it.rxPowerDbm ?: Double.POSITIVE_INFINITY }

        return OltOutageAlertsSnapshot(
            hasOutage = hasOutageFlag || outages.isNotEmpty(),
            outages = outages,
            weakSignals = sortedWeak,
            weakCount = maxOf(weakCountRaw, sortedWeak.size),
            lastUpdated = updated
        )
    }

    /**
     * Real-time listener for Firestore `olt_status_v2/OUTAGE_ALERTS`
     * (`hasOutage`, `outagesJson`, `weakSignalsJson`, `weakCount`).
     */
    fun observeOutageAlerts(): Flow<Result<OltOutageAlertsSnapshot>> = callbackFlow {
        val registration = db.collection("olt_status_v2")
            .document("OUTAGE_ALERTS")
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w("OneClickRepo", "observeOutageAlerts error: ${error.message}")
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                trySend(Result.success(parseOutageAlertsSnapshot(snapshot)))
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchOutageAlerts(): Result<OltOutageAlertsSnapshot> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("olt_status_v2")
                .document("OUTAGE_ALERTS")
                .get()
                .await()
            Result.success(parseOutageAlertsSnapshot(snap))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "fetchOutageAlerts failed", e)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Splitter / FAT Boxes (`splitter_boxes` collection — zero IP exposure)
    // -------------------------------------------------------------------------

    private fun mapDocumentToSplitterBox(doc: DocumentSnapshot): SplitterBox? {
        val data = doc.data ?: return null
        val boxCode = extractScalarString(data, "boxCode", "box_code", "code", "name").ifBlank { doc.id }
        val landmark = extractScalarString(data, "landmark", "location", "poleLocation", "pole_location")
        val area = extractScalarString(data, "area", "locality", "zone")
        val olt = extractScalarString(data, "olt", "oltName", "olt_name").ifBlank { "OLT-1" }
        val pon = extractScalarString(data, "pon", "ponPort", "pon_port").ifBlank { "PON-1" }
        val ratio = extractScalarString(data, "ratio", "splitRatio", "split_ratio").let {
            if (it.contains("16")) "1:16" else "1:8"
        }
        val inputPower = extractScalarString(data, "inputPower", "input_power", "opticalInput")
        val mapsUrl = extractScalarString(data, "mapsUrl", "maps_url", "mapsLink", "googleMapsLink")
        val createdAt = (data["createdAt"] as? Timestamp) ?: extractTimestamp(data)
        val updatedAt = (data["updatedAt"] as? Timestamp) ?: createdAt

        return SplitterBox(
            id = doc.id,
            boxCode = boxCode.trim().uppercase(Locale.ROOT),
            landmark = landmark.trim(),
            area = area.trim(),
            olt = olt.trim().uppercase(Locale.ROOT).replace("_", "-"),
            pon = pon.trim().uppercase(Locale.ROOT),
            ratio = ratio,
            inputPower = inputPower.trim(),
            mapsUrl = UnifiedCustomerEntry.sanitizeHttpUrl(mapsUrl),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    fun observeSplitterBoxes(): Flow<Result<List<SplitterBox>>> = callbackFlow {
        val registration = db.collection("splitter_boxes")
            .limit(500L)
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w("OneClickRepo", "observeSplitterBoxes error: ${error.message}")
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val boxes = snapshot?.documents
                    ?.mapNotNull(::mapDocumentToSplitterBox)
                    ?.sortedWith(
                        compareBy<SplitterBox>(
                            { it.olt.uppercase(Locale.ROOT) },
                            { it.pon.uppercase(Locale.ROOT) },
                            { it.displayCode.uppercase(Locale.ROOT) }
                        )
                    )
                    .orEmpty()
                trySend(Result.success(boxes))
            }
        awaitClose { registration.remove() }
    }

    suspend fun fetchSplitterBoxes(): Result<List<SplitterBox>> = withContext(Dispatchers.IO) {
        try {
            val snap = db.collection("splitter_boxes")
                .limit(500L)
                .get()
                .await()
            val boxes = snap.documents
                .mapNotNull(::mapDocumentToSplitterBox)
                .sortedWith(
                    compareBy<SplitterBox>(
                        { it.olt.uppercase(Locale.ROOT) },
                        { it.pon.uppercase(Locale.ROOT) },
                        { it.displayCode.uppercase(Locale.ROOT) }
                    )
                )
            Result.success(boxes)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "fetchSplitterBoxes failed", e)
            Result.failure(e)
        }
    }

    suspend fun saveSplitterBox(box: SplitterBox): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanCode = box.boxCode.trim().uppercase(Locale.ROOT)
            if (cleanCode.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Box Code is required (e.g. FAT-01)."))
            }
            val cleanRatio = if (box.ratio.contains("16")) "1:16" else "1:8"
            val cleanOlt = box.olt.trim().uppercase(Locale.ROOT).replace("_", "-").ifBlank { "OLT-1" }
            val cleanPon = box.pon.trim().uppercase(Locale.ROOT).ifBlank { "PON-1" }
            val cleanMaps = box.mapsUrl.trim().let {
                if (it.isBlank()) "" else UnifiedCustomerEntry.sanitizeHttpUrl(it)
            }
            if (box.mapsUrl.trim().isNotBlank() && cleanMaps.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Maps URL must start with https:// or http://"))
            }

            val isNew = box.id.isBlank()
            val docRef = if (isNew) {
                val safeId = cleanCode
                    .replace(Regex("[^A-Z0-9_-]"), "_")
                    .trim('_')
                    .ifBlank { db.collection("splitter_boxes").document().id }
                db.collection("splitter_boxes").document("${safeId}_${System.currentTimeMillis().toString().takeLast(4)}")
            } else {
                db.collection("splitter_boxes").document(box.id.trim())
            }

            val payload = hashMapOf<String, Any>(
                "boxCode" to cleanCode,
                "landmark" to box.landmark.trim(),
                "area" to box.area.trim(),
                "olt" to cleanOlt,
                "pon" to cleanPon,
                "ratio" to cleanRatio,
                "totalPorts" to (if (cleanRatio == "1:16") 16 else 8),
                "inputPower" to box.inputPower.trim(),
                "mapsUrl" to cleanMaps,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to "admin"
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
            }

            docRef.set(payload, SetOptions.merge()).await()
            Result.success(docRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "saveSplitterBox failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteSplitterBox(
        box: SplitterBox,
        linkedCustomers: List<UnifiedCustomerEntry>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (box.id.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Invalid splitter box ID."))
            }
            val batch = db.batch()
            batch.delete(db.collection("splitter_boxes").document(box.id))
            linkedCustomers.take(400).forEach { cust ->
                val targetCol = cust.collection.ifBlank { "customers" }
                val targetDoc = cust.id.trim()
                if (targetDoc.isNotBlank()) {
                    batch.set(
                        db.collection(targetCol).document(targetDoc),
                        mapOf(
                            "splitterBoxId" to "",
                            "splitterBoxCode" to "",
                            "splitterPort" to 0,
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "deleteSplitterBox failed", e)
            Result.failure(e)
        }
    }

    suspend fun assignCustomerToSplitter(
        customer: UnifiedCustomerEntry,
        splitterBox: SplitterBox?,
        port: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val targetCol = customer.collection.ifBlank { "customers" }
            val docId = customer.id.trim().ifBlank { customer.userId.trim() }
            if (docId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Customer document ID is missing."))
            }

            val payload = hashMapOf<String, Any>(
                "splitterBoxId" to (splitterBox?.id?.trim().orEmpty()),
                "splitterBoxCode" to (splitterBox?.displayCode?.trim().orEmpty()),
                "splitterPort" to if (splitterBox != null) port.coerceIn(0, splitterBox.totalPorts) else 0,
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to "admin"
            )
            if (splitterBox != null) {
                if (splitterBox.olt.isNotBlank()) payload["oltPort"] = splitterBox.olt
                if (splitterBox.pon.isNotBlank()) payload["ponPort"] = splitterBox.pon
            }

            db.collection(targetCol)
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()

            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "assignCustomerToSplitter failed for ${customer.id}", e)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Customer CCTV & Cameras (`cctv_cameras` collection & forward_camera action)
    // -------------------------------------------------------------------------

    private fun mapDocumentToCctvCamera(doc: DocumentSnapshot): CctvCameraItem? {
        val data = doc.data ?: return null
        val userId = extractScalarString(data, "userId", "customer_id", "customerId", "uid")
        val customerName = extractScalarString(data, "customerName", "customer_name", "name")
        val cctvName = extractScalarString(data, "cctvName", "cctv_name", "cameraName", "name").ifBlank { "IP Camera" }
        val ipAddress = extractScalarString(data, "ipAddress", "ip_address", "ip", "host")
        val port = extractDouble(data["port"] ?: data["cctvPort"]).toInt().let { if (it > 0) it else 554 }
        val streamUrl = extractScalarString(data, "streamUrl", "stream_url", "rtspUrl", "url")
        val username = extractScalarString(data, "username", "user")
        val password = extractScalarString(data, "password", "pass")
        val channelNo = extractDouble(data["channelNo"] ?: data["channel_no"] ?: data["channel"]).toInt().let { if (it > 0) it else 1 }
        val cameraModel = extractScalarString(data, "cameraModel", "camera_model", "model", "brand").ifBlank { "IP Camera / DVR" }
        val status = extractScalarString(data, "status", "state").ifBlank { "Active" }
        val timestamp = (data["timestamp"] as? Timestamp) ?: extractTimestamp(data)

        return CctvCameraItem(
            id = doc.id,
            userId = userId,
            customerName = customerName,
            cctvName = cctvName,
            ipAddress = ipAddress,
            port = port,
            streamUrl = UnifiedCustomerEntry.sanitizeHttpUrl(streamUrl),
            username = username,
            password = password,
            channelNo = channelNo,
            cameraModel = cameraModel,
            status = status,
            timestamp = timestamp
        )
    }

    fun observeCctvCameras(): Flow<Result<List<CctvCameraItem>>> = callbackFlow {
        val registration = db.collection("cctv_cameras")
            .limit(500L)
            .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    Log.w("OneClickRepo", "observeCctvCameras error: ${error.message}")
                    trySend(Result.failure(error))
                    return@addSnapshotListener
                }
                val items = snapshot?.documents
                    ?.mapNotNull(::mapDocumentToCctvCamera)
                    ?.sortedByDescending { it.timestamp.seconds }
                    .orEmpty()
                trySend(Result.success(items))
            }
        awaitClose { registration.remove() }
    }

    suspend fun saveCctvCamera(camera: CctvCameraItem): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanIp = camera.ipAddress.trim()
            if (cleanIp.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Camera IP Address is required."))
            }
            val isNew = camera.id.isBlank()
            val docRef = if (isNew) {
                db.collection("cctv_cameras").document()
            } else {
                db.collection("cctv_cameras").document(camera.id.trim())
            }

            val payload = hashMapOf<String, Any>(
                "userId" to camera.userId.trim(),
                "customerName" to camera.customerName.trim(),
                "cctvName" to camera.cctvName.trim().ifBlank { "IP Camera" },
                "ipAddress" to cleanIp,
                "port" to camera.port.coerceAtLeast(1),
                "streamUrl" to camera.streamUrl.trim(),
                "username" to camera.username.trim(),
                "password" to camera.password,
                "channelNo" to camera.channelNo.coerceAtLeast(1),
                "cameraModel" to camera.cameraModel.trim().ifBlank { "IP Camera" },
                "status" to camera.status.trim().ifBlank { "Active" },
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to "admin"
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
            }

            docRef.set(payload, SetOptions.merge()).await()
            Result.success(docRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "saveCctvCamera failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteCctvCamera(camera: CctvCameraItem): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (camera.id.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Camera ID is missing."))
            }
            db.collection("cctv_cameras").document(camera.id.trim()).delete().await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "deleteCctvCamera failed", e)
            Result.failure(e)
        }
    }

    suspend fun forwardCctvCamera(
        camera: CctvCameraItem,
        device: GenieAcsDevice? = null,
        customer: UnifiedCustomerEntry? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolvedSerial = device?.displaySerial?.takeUnless { it == "Unknown" }
                ?: customer?.ontSerial?.trim().orEmpty()
            val resolvedDeviceId = device?.displayId?.takeUnless { it == "Unknown" }
                ?: resolvedSerial
            val resolvedUserId = camera.userId.trim().ifBlank { customer?.userId.orEmpty() }
            val resolvedCustomerName = camera.customerName.trim().ifBlank { customer?.name.orEmpty() }

            if (camera.ipAddress.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Camera IP Address is required for port forwarding."))
            }

            val payload = hashMapOf<String, Any>(
                "action" to "forward_camera",
                "triggerMode" to "manual_admin_confirm",
                "status" to "pending",
                "cctvId" to camera.id,
                "cctvName" to camera.displayTitle,
                "ip" to camera.ipAddress,
                "port" to camera.port,
                "streamUrl" to camera.streamUrl,
                "channelNo" to camera.channelNo,
                "username" to camera.username,
                "password" to camera.password,
                "requestedBy" to "admin",
                "source" to "OneClickAdmin_Sync",
                "createdAt" to FieldValue.serverTimestamp(),
                "createdAtMs" to System.currentTimeMillis()
            )
            if (resolvedDeviceId.isNotBlank()) payload["deviceId"] = resolvedDeviceId
            if (resolvedSerial.isNotBlank()) {
                payload["ontSerial"] = resolvedSerial
                payload["serialNumber"] = resolvedSerial
            }
            if (resolvedUserId.isNotBlank()) payload["userId"] = resolvedUserId
            if (resolvedCustomerName.isNotBlank()) payload["customerName"] = resolvedCustomerName

            val authOp = requireAuthorizedOperator()
                ?: return@withContext Result.failure(SecurityException("Operator session required for camera forwarding."))
            if (containsForbiddenLiveIp(camera.ipAddress, camera.streamUrl)) {
                return@withContext Result.failure(SecurityException("Blocked restricted IP address in CCTV forwarding payload."))
            }
            payload["operatorId"] = authOp.first
            payload["operatorSessionId"] = authOp.second
            payload["requestedBy"] = authOp.first
            payload["timeoutMs"] = COMMAND_TIMEOUT_MS
            payload["retryCount"] = 0
            val docRef = db.collection("router_commands").document()
            docRef.set(payload).await()
            writeCommandAuditLog("forward_camera", "router_commands", docRef.id, authOp.first, "camera=${camera.displayTitle} port=${camera.port}")
            Result.success(docRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "forwardCctvCamera failed", e)
            Result.failure(e)
        }
    }

    suspend fun fetchFailedCommands(): Result<List<NocCommandErrorItem>> = withContext(Dispatchers.IO) {
        try {
            val list = mutableListOf<NocCommandErrorItem>()
            val routerSnap = db.collection("router_commands")
                .whereEqualTo("status", "failed")
                .limit(50)
                .get()
                .await()
            for (doc in routerSnap.documents) {
                val act = doc.getString("action") ?: "unknown"
                val note = doc.getString("note") ?: doc.getString("error") ?: doc.getString("message") ?: "Unknown error"
                val target = doc.getString("customerName") ?: doc.getString("serialNumber") ?: doc.getString("deviceId") ?: doc.id
                val created = doc.get("createdAtMs")?.toString() ?: ""
                list.add(NocCommandErrorItem(id = doc.id, collection = "router_commands", action = act, status = "failed", errorNote = note, targetSummary = target, createdAt = created))
            }

            val oltSnap = db.collection("olt_commands")
                .whereEqualTo("status", "failed")
                .limit(50)
                .get()
                .await()
            for (doc in oltSnap.documents) {
                val act = doc.getString("action") ?: "unknown"
                val note = doc.getString("note") ?: doc.getString("error") ?: doc.getString("message") ?: "Unknown error"
                val target = doc.getString("olt") ?: doc.getString("onuId") ?: doc.id
                val created = doc.get("createdAtMs")?.toString() ?: ""
                list.add(NocCommandErrorItem(id = doc.id, collection = "olt_commands", action = act, status = "failed", errorNote = note, targetSummary = target, createdAt = created))
            }

            Result.success(list)
        } catch (e: Exception) {
            Log.e("OneClickRepo", "fetchFailedCommands failed", e)
            Result.success(emptyList())
        }
    }

    suspend fun retryFailedCommand(collection: String, docId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val allowedCols = setOf("olt_commands", "router_commands", "mikrotik_commands")
            val cleanCol = collection.trim()
            if (cleanCol !in allowedCols || docId.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Unsupported command collection '$cleanCol'."))
            }
            val authOp = requireAuthorizedOperator()
                ?: return@withContext Result.failure(SecurityException("Operator session required to retry commands."))
            val docRef = db.collection(cleanCol).document(docId)
            val newRetry = db.runTransaction { tx ->
                val snap = tx.get(docRef)
                if (!snap.exists()) throw IllegalStateException("Command not found.")
                val retries = ((snap.get("retryCount") as? Number)?.toInt() ?: 0) + 1
                if (retries > MAX_COMMAND_RETRIES) {
                    throw IllegalStateException("Retry limit ($MAX_COMMAND_RETRIES) exceeded for this command.")
                }
                tx.update(
                    docRef,
                    mapOf(
                        "status" to "pending",
                        "retryCount" to retries,
                        "timeoutMs" to COMMAND_TIMEOUT_MS,
                        "retriedBy" to authOp.first,
                        "note" to FieldValue.delete(),
                        "error" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                retries
            }.await()
            writeCommandAuditLog("retry_command", cleanCol, docId, authOp.first, "retryCount=$newRetry")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("OneClickRepo", "retryFailedCommand failed for $collection/$docId", e)
            Result.failure(e)
        }
    }

    private fun requireAuthorizedOperator(): Pair<String, String>? {
        if (!com.oneclick.adminsync.auth.OperatorSessionManager.isLoggedIn(appContext)) return null
        val operatorId = com.oneclick.adminsync.auth.OperatorSessionManager.getLocalOperatorId(appContext)
        val sessionId = com.oneclick.adminsync.auth.OperatorSessionManager.getLocalSessionId(appContext).orEmpty()
        return operatorId to sessionId
    }

    private fun containsForbiddenLiveIp(vararg fields: String): Boolean =
        fields.any { it.contains("103.49.240.205") }

    private suspend fun writeCommandAuditLog(
        action: String,
        targetCollection: String,
        targetId: String,
        operatorId: String,
        summary: String
    ) {
        try {
            db.collection("audit_logs").add(
                mapOf(
                    "action" to action,
                    "targetCollection" to targetCollection,
                    "targetId" to targetId,
                    "operatorId" to operatorId,
                    "summary" to summary.take(300),
                    "source" to "OneClickAdmin_Sync",
                    "timestamp" to FieldValue.serverTimestamp(),
                    "createdAtMs" to System.currentTimeMillis()
                )
            ).await()
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Audit log write skipped: ${e.message}")
        }
    }

    private val ALLOWED_OLT_ACTIONS = setOf(
        "refresh_olt", "whitelist_mac", "blacklist_mac", "edit_description",
        "update_description", "reboot_onu", "unbind_onu", "toggle_pon",
        "authorize_onu", "import_customers_from_olt"
    )

    private val ALLOWED_ROUTER_ACTIONS = setOf(
        "provision_wan", "update_wifi", "reboot_router", "refresh_router",
        "set_gaming_mode", "forward_camera"
    )

    private val COMMAND_TIMEOUT_MS = 60_000L
    private val MAX_COMMAND_RETRIES = 3

    suspend fun generateNextInvoiceNumber(): String = withContext(Dispatchers.IO) {
        val counterRef = db.collection("counters").document("invoice_seq")
        try {
            val nextSeq = db.runTransaction { transaction ->
                val snapshot = transaction.get(counterRef)
                val currentSeq = (snapshot.getLong("seq") ?: snapshot.getLong("currentSeq") ?: 0L) + 1L
                transaction.set(counterRef, mapOf("seq" to currentSeq, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                currentSeq
            }.await()
            val year = Calendar.getInstance().get(Calendar.YEAR)
            String.format(Locale.US, "OCI-%d-%04d", year, nextSeq)
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Transaction invoice_seq failed, falling back to random: ${e.message}")
            val year = Calendar.getInstance().get(Calendar.YEAR)
            val rand = (1000..9999).random()
            "OCI-$year-$rand"
        }
    }

    suspend fun saveBillingLedgerItem(item: com.oneclick.adminsync.data.model.BillingLedgerItem): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanUtr = item.paymentHistory.lastOrNull()?.utrId?.trim() ?: item.paymentMode.trim()
            val isOnline = !item.paymentMode.equals("Cash", ignoreCase = true)
            if (isOnline && cleanUtr.isNotBlank() && !cleanUtr.startsWith("UTR-", ignoreCase = true)) {
                if (cleanUtr.length != 12 || !cleanUtr.all { it.isDigit() }) {
                    return@withContext Result.failure(IllegalArgumentException("Invalid UTR: UPI/Online payments require a strict 12-digit numeric UTR."))
                }
            }

            val docRef = if (item.id.isBlank()) db.collection("billing_ledger").document() else db.collection("billing_ledger").document(item.id)
            val invoiceNo = if (item.invoiceNo.isBlank()) generateNextInvoiceNumber() else item.invoiceNo

            if (isOnline && cleanUtr.isNotBlank() && !cleanUtr.startsWith("UTR-", ignoreCase = true)) {
                val utrRef = db.collection("used_utrs").document(cleanUtr)
                val isUnique = db.runTransaction { transaction ->
                    val utrSnap = transaction.get(utrRef)
                    if (utrSnap.exists()) {
                        false
                    } else {
                        transaction.set(utrRef, mapOf("used" to true, "invoiceNo" to invoiceNo, "timestamp" to FieldValue.serverTimestamp()))
                        true
                    }
                }.await()
                if (!isUnique) {
                    return@withContext Result.failure(IllegalStateException("Anti-Fraud Security Alert: UTR '$cleanUtr' has already been used on another invoice. Duplicate or fake UTR rejected."))
                }
            }

            val payload = item.copy(
                id = docRef.id,
                invoiceNo = invoiceNo,
                timestamp = if (item.id.isBlank()) Timestamp.now() else item.timestamp
            ).toMap()
            docRef.set(payload, SetOptions.merge()).await()
            Result.success(invoiceNo)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "saveBillingLedgerItem failed", e)
            Result.failure(e)
        }
    }

    suspend fun addInstallmentToLedger(
        ledgerId: String,
        amountPaid: Double,
        paymentMode: String,
        utrId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanUtr = utrId.trim()
            val isOnline = !paymentMode.equals("Cash", ignoreCase = true)
            if (isOnline && cleanUtr.isNotBlank()) {
                if (cleanUtr.length != 12 || !cleanUtr.all { it.isDigit() }) {
                    return@withContext Result.failure(IllegalArgumentException("Invalid UTR: UPI/Online payments require a strict 12-digit numeric UTR."))
                }
            }

            val ledgerRef = db.collection("billing_ledger").document(ledgerId)
            val legacyExtraRef = db.collection("extra_bills").document(ledgerId)
            val legacyExtraCustRef = db.collection("extra_customer_bills").document(ledgerId)
            val utrRef = if (isOnline && cleanUtr.isNotBlank()) db.collection("used_utrs").document(cleanUtr) else null

            db.runTransaction { transaction ->
                // Read all candidate docs before performing any writes (Firestore transaction requirement)
                val utrSnap = if (utrRef != null) transaction.get(utrRef) else null
                val ledgerSnap = transaction.get(ledgerRef)
                val legacyExtraSnap = if (!ledgerSnap.exists()) transaction.get(legacyExtraRef) else null
                val legacyExtraCustSnap = if (!ledgerSnap.exists() && legacyExtraSnap?.exists() != true) {
                    transaction.get(legacyExtraCustRef)
                } else {
                    null
                }

                if (utrSnap != null && utrSnap.exists()) {
                    throw IllegalStateException("Anti-Fraud Security Alert: UTR '$cleanUtr' has already been used. Duplicate or fake UTR rejected.")
                }

                val (targetRef, sourceCol, snap) = when {
                    ledgerSnap.exists() -> Triple(ledgerRef, "billing_ledger", ledgerSnap)
                    legacyExtraSnap?.exists() == true -> Triple(legacyExtraRef, "extra_bills", legacyExtraSnap)
                    legacyExtraCustSnap?.exists() == true -> Triple(legacyExtraCustRef, "extra_customer_bills", legacyExtraCustSnap)
                    else -> throw IllegalStateException("Ledger record not found")
                }

                if (utrRef != null) {
                    transaction.set(
                        utrRef,
                        mapOf(
                            "used" to true,
                            "ledgerId" to ledgerId,
                            "sourceCollection" to sourceCol,
                            "timestamp" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val data = snap.data ?: throw IllegalStateException("Ledger record not found")
                val item = com.oneclick.adminsync.data.model.BillingLedgerItem.fromLegacyMap(snap.id, sourceCol, data)
                val newPaid = item.paidAmount + amountPaid
                val newBalance = (item.totalAmount - newPaid).coerceAtLeast(0.0)
                val newStatus = if (newBalance <= 0.0) "Paid" else "Partial"
                val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.US)
                val todayStr = dateFormat.format(Date())
                val resolvedUtr = cleanUtr.ifBlank { "CASH-${(100000..999999).random()}" }
                val newInstallment = com.oneclick.adminsync.data.model.PaymentInstallment(
                    id = UUID.randomUUID().toString(),
                    amount = amountPaid,
                    paymentMode = paymentMode,
                    utrId = resolvedUtr,
                    date = todayStr,
                    timestamp = Timestamp.now()
                )
                val updatedHistory = item.paymentHistory + newInstallment
                val patch = mutableMapOf<String, Any>(
                    "paidAmount" to newPaid,
                    "pendingBalance" to newBalance,
                    "status" to newStatus,
                    "paymentHistory" to updatedHistory.map { it.toMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (sourceCol != "billing_ledger") {
                    patch["paymentStatus"] = newStatus
                    patch["totalAmount"] = item.totalAmount
                    patch["paymentMode"] = paymentMode
                    patch["paymentMethod"] = paymentMode
                    if (isOnline && cleanUtr.isNotBlank()) {
                        patch["utrId"] = cleanUtr
                        patch["utr"] = cleanUtr
                        patch["bankUtr"] = cleanUtr
                    }
                }
                transaction.update(targetRef, patch)
            }.await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "addInstallmentToLedger failed", e)
            Result.failure(e)
        }
    }

    /**
     * Real-time unified billing ledger combining new `billing_ledger` records with historical
     * `extra_bills` and `extra_customer_bills` documents (preserving all historical records
     * even when `timestamp` or `isDeleted` fields are absent).
     */
    fun observeBillingLedger(): Flow<List<com.oneclick.adminsync.data.model.BillingLedgerItem>> = callbackFlow {
        val stateLock = Any()
        val collections = listOf("billing_ledger", "extra_bills", "extra_customer_bills")
        val byCollection = mutableMapOf<String, List<com.oneclick.adminsync.data.model.BillingLedgerItem>>()

        fun emitMerged() {
            val merged = synchronized(stateLock) {
                val dedup = LinkedHashMap<String, com.oneclick.adminsync.data.model.BillingLedgerItem>()
                collections.forEach { col ->
                    byCollection[col].orEmpty().forEach { item ->
                        val invKey = item.invoiceNo.trim().uppercase(Locale.ROOT)
                        val key = if (invKey.isNotBlank()) "INV:$invKey" else "${item.sourceCollection}_${item.id}"
                        dedup.putIfAbsent(key, item)
                    }
                }
                dedup.values.sortedWith(
                    compareByDescending<com.oneclick.adminsync.data.model.BillingLedgerItem> { it.timestamp.seconds }
                        .thenByDescending { it.timestamp.nanoseconds }
                )
            }
            trySend(merged)
        }

        val cleanups = collections.map { col ->
            val reg = db.collection(col)
                .limit(REALTIME_QUERY_LIMIT)
                .addSnapshotListener(firestoreIoExecutor, MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        Log.w("OneClickRepo", "Billing ledger listener failed for $col: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (snapshot == null) return@addSnapshotListener
                    val list = snapshot.documents.mapNotNull { doc ->
                        if (AlertStateStore.isDeleted(appContext, col, doc.id)) return@mapNotNull null
                        val item = com.oneclick.adminsync.data.model.BillingLedgerItem.fromLegacyMap(doc.id, col, doc.data ?: emptyMap())
                        if (!item.deletedByAdmin) item else null
                    }
                    synchronized(stateLock) { byCollection[col] = list }
                    emitMerged()
                }
            val dispose: () -> Unit = { reg.remove() }
            dispose
        }
        awaitClose { cleanups.forEach { it() } }
    }

    suspend fun saveAreaOutage(item: com.oneclick.adminsync.data.model.AreaOutageItem): Result<String> = withContext(Dispatchers.IO) {
        try {
            val docRef = if (item.id.isBlank()) db.collection("area_outages").document() else db.collection("area_outages").document(item.id)
            val payload = item.copy(id = docRef.id, timestamp = if (item.id.isBlank()) Timestamp.now() else item.timestamp).toMap()
            docRef.set(payload, SetOptions.merge()).await()
            Result.success(docRef.id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "saveAreaOutage failed", e)
            Result.failure(e)
        }
    }

    suspend fun resolveAreaOutage(outageId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            db.collection("area_outages").document(outageId).update(
                mapOf(
                    "isActive" to false,
                    "resolvedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("OneClickRepo", "resolveAreaOutage failed", e)
            Result.failure(e)
        }
    }

    fun observeAreaOutages(): Flow<List<com.oneclick.adminsync.data.model.AreaOutageItem>> = callbackFlow {
        val cleanup = attachDescLimitedListener(
            collection = "area_outages",
            orderFields = listOf("timestamp"),
            limitCount = 100L
        ) { snapshot ->
            val list = snapshot.documents.mapNotNull { doc ->
                if (AlertStateStore.isDeleted(appContext, "area_outages", doc.id)) return@mapNotNull null
                com.oneclick.adminsync.data.model.AreaOutageItem.fromMap(doc.id, doc.data ?: emptyMap())
            }.sortedByDescending { it.timestamp.seconds }
            trySend(list)
        }
        awaitClose { cleanup() }
    }
}

data class NocCommandErrorItem(
    val id: String = "",
    val collection: String = "",
    val action: String = "",
    val status: String = "",
    val errorNote: String = "",
    val targetSummary: String = "",
    val createdAt: String = ""
)


