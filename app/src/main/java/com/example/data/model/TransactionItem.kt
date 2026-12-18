package com.example.data.model

import com.google.firebase.Timestamp

data class TransactionItem(
    val id: String = "",
    val collection: String = "payments", // "payments", "bookings", "renewals"
    val customerName: String = "",
    val mobileNumber: String = "",
    val userId: String = "",
    val planType: String = "",
    val amount: Double = 0.0,
    val paymentMethod: String = "PhonePe", // PhonePe, UPI, Cash
    val utrId: String = "",
    val timestamp: Timestamp = Timestamp.now(),
    val status: String = "Pending", // Paid, Pending, Failed
    val operatorId: String = "oneclicknet"
) {
    val isBooking: Boolean get() = collection == "bookings" || planType.contains("300", ignoreCase = true)
    val isRenewal: Boolean get() = collection == "renewals"
    val isPaid: Boolean get() = status.equals("Paid", ignoreCase = true)
}
