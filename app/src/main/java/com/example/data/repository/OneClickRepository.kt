package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.model.TransactionItem
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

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

    private fun mapDocumentToTransaction(doc: DocumentSnapshot, col: String): TransactionItem? {
        val data = doc.data ?: return null

        fun str(vararg keys: String): String {
            for (k in keys) {
                val v = data[k]
                if (v is String && v.isNotBlank()) return v
            }
            return ""
        }

        val amountRaw = data["amount"] ?: data["price"] ?: data["total"]
        val amount = when (amountRaw) {
            is Number -> amountRaw.toDouble()
            is String -> amountRaw.replace(Regex("[^0-9.]"), "").toDoubleOrNull() ?: 0.0
            else -> 0.0
        }

        val tsRaw = data["timestamp"] ?: data["createdAt"] ?: data["updatedAt"] ?: data["date"]
        val timestamp = when (tsRaw) {
            is Timestamp -> tsRaw
            is Date -> Timestamp(tsRaw)
            is Number -> {
                val raw = tsRaw.toLong()
                if (raw > 1_000_000_000_000L) Timestamp(Date(raw)) else Timestamp(raw, 0)
            }
            else -> Timestamp.now()
        }

        val defaultPlan = if (col == "bookings") "₹300 New Connection" else "Broadband Plan"
        val defaultAmount = if (amount == 0.0 && col == "bookings") 300.0 else amount

        return TransactionItem(
            id = doc.id,
            collection = col,
            customerName = str("customerName", "name", "fullName").ifBlank { "Customer" },
            mobileNumber = str("mobileNumber", "mobile", "phone", "phoneNumber"),
            userId = str("userId", "customerId", "uid", "accountId").ifBlank { doc.id },
            planType = str("planType", "planName", "plan", "serviceName", "connectionType").ifBlank { defaultPlan },
            amount = defaultAmount,
            paymentMethod = str("paymentMethod", "paymentMode", "method", "mode").ifBlank { "UPI" },
            utrId = str("utrId", "utr", "transactionId", "txnId", "referenceId"),
            timestamp = timestamp,
            status = str("status", "paymentStatus").ifBlank { "Pending" },
            operatorId = str("operatorId", "verifiedBy").ifBlank { "oneclicknet" }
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
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
