package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.model.CustomerActivityItem
import com.example.data.model.ServiceRequestItem
import com.example.data.model.TransactionItem
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

data class RealtimeCollectionUpdate<T>(
    val items: List<T>,
    val newlyAdded: List<T>
)

class OneClickRepository(@Suppress("UNUSED_PARAMETER") context: Context) {
    // Strictly connect to the (default) Firestore database of project oneclick-internet
    private val db = FirebaseFirestore.getInstance()

    private val collections = listOf("payments", "bookings", "renewals")

    fun observeAllTransactions(): Flow<List<TransactionItem>> = callbackFlow {
        val listMap = mutableMapOf<String, MutableMap<String, TransactionItem>>()
        collections.forEach { col -> listMap[col] = mutableMapOf() }

        val listeners = collections.map { col ->
            db.collection(col).addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("OneClickRepo", "Error listening to $col", error)
                    return@addSnapshotListener
                }
                val colMap = mutableMapOf<String, TransactionItem>()
                snapshot?.documents?.forEach { doc ->
                    val item = mapDocumentToTransaction(doc, col)
                    if (item != null) {
                        colMap[doc.id] = item
                    }
                }
                listMap[col] = colMap

                val combined = mutableListOf<TransactionItem>()
                collections.forEach { c ->
                    combined.addAll(listMap[c]?.values ?: emptyList())
                }
                combined.sortByDescending { it.timestamp.seconds }
                trySend(combined)
            }
        }

        awaitClose {
            listeners.forEach { it.remove() }
        }
    }

    fun observeServiceRequests(): Flow<RealtimeCollectionUpdate<ServiceRequestItem>> = callbackFlow {
        var initialized = false
        val listener = db.collection("service_requests").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e("OneClickRepo", "Error listening to service_requests", error)
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener

            val newlyAdded = mutableListOf<ServiceRequestItem>()
            if (initialized) {
                snapshot.documentChanges.forEach { change ->
                    if (change.type == DocumentChange.Type.ADDED) {
                        mapDocumentToServiceRequest(change.document)?.let { newlyAdded.add(it) }
                    }
                }
            }

            val items = snapshot.documents
                .mapNotNull { mapDocumentToServiceRequest(it) }
                .sortedByDescending { it.timestamp.seconds }

            initialized = true
            trySend(RealtimeCollectionUpdate(items = items, newlyAdded = newlyAdded))
        }

        awaitClose {
            listener.remove()
        }
    }

    fun observeCustomerActivities(): Flow<RealtimeCollectionUpdate<CustomerActivityItem>> = callbackFlow {
        var initialized = false
        val listener = db.collection("customer_activities").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e("OneClickRepo", "Error listening to customer_activities", error)
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener

            val newlyAdded = mutableListOf<CustomerActivityItem>()
            if (initialized) {
                snapshot.documentChanges.forEach { change ->
                    if (change.type == DocumentChange.Type.ADDED) {
                        mapDocumentToCustomerActivity(change.document)?.let { newlyAdded.add(it) }
                    }
                }
            }

            val items = snapshot.documents
                .mapNotNull { mapDocumentToCustomerActivity(it) }
                .sortedByDescending { it.timestamp.seconds }

            initialized = true
            trySend(RealtimeCollectionUpdate(items = items, newlyAdded = newlyAdded))
        }

        awaitClose {
            listener.remove()
        }
    }

    suspend fun markServiceRequestCompleted(requestId: String): Result<Unit> {
        return try {
            db.collection("service_requests").document(requestId)
                .update(
                    mapOf(
                        "status" to "Completed",
                        "completedAt" to FieldValue.serverTimestamp(),
                        "completedBy" to "oneclicknet"
                    )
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

    private fun extractString(data: Map<String, Any?>, vararg keys: String): String {
        for (k in keys) {
            val v = data[k]
            if (v is String && v.isNotBlank()) return v.trim()
        }
        return ""
    }

    private fun extractDouble(raw: Any?): Double = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
        else -> 0.0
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
            userId = extractString(data, "userId", "customerId", "uid", "accountId").ifBlank { doc.id },
            mobileNumber = extractString(data, "mobile", "mobileNumber", "phone", "phoneNumber"),
            newAddress = extractString(data, "newAddress", "address", "requestedAddress", "updatedAddress"),
            newWifiPassword = extractString(data, "newWifiPassword", "wifiPassword", "newPassword", "password", "requestedPassword"),
            details = extractString(data, "details", "description", "message", "note", "reason", "value"),
            status = extractString(data, "status", "requestStatus").ifBlank { "Pending" },
            timestamp = extractTimestamp(data),
            completedAt = completedTs,
            completedBy = extractString(data, "completedBy", "resolvedBy")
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
            timestamp = extractTimestamp(data)
        )
    }

    private fun mapDocumentToTransaction(doc: DocumentSnapshot, col: String): TransactionItem? {
        val data = doc.data ?: return null
        val amount = extractDouble(data["amount"] ?: data["price"] ?: data["total"])
        val timestamp = extractTimestamp(data)

        val defaultPlan = if (col == "bookings") "₹300 New Connection" else "Broadband Plan"
        val defaultAmount = if (amount == 0.0 && col == "bookings") 300.0 else amount

        return TransactionItem(
            id = doc.id,
            collection = col,
            customerName = extractString(data, "customerName", "name", "fullName").ifBlank { "Customer" },
            mobileNumber = extractString(data, "mobileNumber", "mobile", "phone", "phoneNumber"),
            userId = extractString(data, "userId", "customerId", "uid", "accountId").ifBlank { doc.id },
            planType = extractString(data, "planType", "planName", "plan", "serviceName", "connectionType").ifBlank { defaultPlan },
            amount = defaultAmount,
            paymentMethod = extractString(data, "paymentMethod", "paymentMode", "method", "mode").ifBlank { "UPI" },
            utrId = extractString(data, "utrId", "utr", "transactionId", "txnId", "referenceId"),
            timestamp = timestamp,
            status = extractString(data, "status", "paymentStatus").ifBlank { "Pending" },
            operatorId = extractString(data, "operatorId", "verifiedBy").ifBlank { "oneclicknet" }
        )
    }

    suspend fun verifyOperatorCredentials(username: String, password: String): Boolean {
        var validUser = "oneclicknet"
        var validPass = "9619"
        try {
            val doc = db.collection("app_config").document("operator_auth").get().await()
            if (doc.exists()) {
                val remoteUser = doc.getString("username")
                val remotePass = doc.getString("password")
                if (!remoteUser.isNullOrBlank()) validUser = remoteUser
                if (!remotePass.isNullOrBlank()) validPass = remotePass
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w("OneClickRepo", "Using default operator credentials", e)
        }
        return username.trim() == validUser && password.trim() == validPass
    }

    suspend fun updateTransactionStatus(item: TransactionItem, newStatus: String): Result<Unit> {
        return try {
            db.collection(item.collection).document(item.id)
                .update("status", newStatus)
                .await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addTransaction(item: TransactionItem): Result<Unit> {
        return try {
            val payload = hashMapOf(
                "customerName" to item.customerName,
                "mobileNumber" to item.mobileNumber,
                "userId" to item.userId,
                "planType" to item.planType,
                "amount" to item.amount,
                "paymentMethod" to item.paymentMethod,
                "utrId" to item.utrId,
                "timestamp" to item.timestamp,
                "status" to item.status,
                "operatorId" to item.operatorId
            )
            db.collection(item.collection).add(payload).await()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
