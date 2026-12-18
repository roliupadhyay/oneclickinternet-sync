package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.data.model.TransactionItem
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class OneClickRepository(context: Context) {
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
                    val item = doc.toObject(TransactionItem::class.java)?.copy(id = doc.id, collection = col)
                    if (item != null) {
                        colMap[doc.id] = item
                    }
                }
                listMap[col] = colMap

                // Combine all collections
                val combined = mutableListOf<TransactionItem>()
                collections.forEach { c ->
                    combined.addAll(listMap[c]?.values ?: emptyList())
                }
                // Sort newest first
                combined.sortByDescending { it.timestamp.seconds }
                trySend(combined)
            }
        }

        // Seed initial data if all collections are empty
        db.collection("payments").limit(1).get().addOnSuccessListener { snap ->
            if (snap.isEmpty) {
                seedInitialData()
            }
        }

        awaitClose {
            listeners.forEach { it.remove() }
        }
    }

    private fun seedInitialData() {
        val now = Timestamp.now()
        val samplePayments = listOf(
            TransactionItem(
                collection = "payments",
                customerName = "Rajesh Sharma",
                mobileNumber = "9820123456",
                userId = "OC-78901",
                planType = "100 Mbps - 30 Days",
                amount = 799.0,
                paymentMethod = "PhonePe",
                utrId = "UPI9832749281",
                timestamp = now,
                status = "Paid",
                operatorId = "oneclicknet"
            ),
            TransactionItem(
                collection = "payments",
                customerName = "Priya Patil",
                mobileNumber = "9821987654",
                userId = "OC-78902",
                planType = "50 Mbps - 30 Days",
                amount = 499.0,
                paymentMethod = "UPI",
                utrId = "UPI5542319842",
                timestamp = Timestamp(now.seconds - 3600, 0),
                status = "Pending",
                operatorId = "oneclicknet"
            )
        )

        val sampleBookings = listOf(
            TransactionItem(
                collection = "bookings",
                customerName = "Amit Verma",
                mobileNumber = "9768543210",
                userId = "OC-NEW-01",
                planType = "₹300 New Connection",
                amount = 300.0,
                paymentMethod = "PhonePe",
                utrId = "UPI7782391023",
                timestamp = Timestamp(now.seconds - 7200, 0),
                status = "Pending",
                operatorId = "oneclicknet"
            )
        )

        val sampleRenewals = listOf(
            TransactionItem(
                collection = "renewals",
                customerName = "Sunil Gawde",
                mobileNumber = "9920112233",
                userId = "OC-44512",
                planType = "200 Mbps - 90 Days",
                amount = 2199.0,
                paymentMethod = "Cash",
                utrId = "CASH-REC-102",
                timestamp = Timestamp(now.seconds - 14400, 0),
                status = "Paid",
                operatorId = "oneclicknet"
            )
        )

        samplePayments.forEach { db.collection("payments").add(it) }
        sampleBookings.forEach { db.collection("bookings").add(it) }
        sampleRenewals.forEach { db.collection("renewals").add(it) }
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
            db.collection(item.collection).add(item).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
