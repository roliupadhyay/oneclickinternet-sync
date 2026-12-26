package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

data class CustomerDocumentItem(
    val id: String = "",
    val collection: String = "customer_documents",
    val userId: String = "",
    val customerName: String = "",
    val mobileNumber: String = "",
    val documentType: String = "KYC Document",
    val documentUrl: String = "",
    val mimeType: String = "",
    val fileName: String = "",
    val source: String = "Customer App",
    val uploadedBy: String = "",
    val notes: String = "",
    val storagePath: String = "",
    val visibleToCustomer: Boolean = true,
    val timestamp: Timestamp = Timestamp.now()
) {
    val isPdf: Boolean
        get() {
            val u = documentUrl.trim().lowercase()
            val m = mimeType.trim().lowercase()
            val f = fileName.trim().lowercase()
            val t = documentType.trim().lowercase()
            return m.contains("pdf") ||
                u.startsWith("data:application/pdf") ||
                u.contains(".pdf") ||
                f.endsWith(".pdf") ||
                t.contains("pdf")
        }

    val isDataUri: Boolean
        get() = documentUrl.trim().startsWith("data:", ignoreCase = true)

    val safeHttpOrDataUrl: String
        get() {
            val trimmed = documentUrl.trim()
            return if (
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("data:image/", ignoreCase = true) ||
                trimmed.startsWith("data:application/pdf", ignoreCase = true)
            ) {
                trimmed
            } else {
                ""
            }
        }

    val displayUrlSummary: String
        get() = when {
            isDataUri && fileName.isNotBlank() -> fileName
            isDataUri -> if (isPdf) "Attached PDF Document" else "Attached KYC Image"
            fileName.isNotBlank() && storagePath.isNotBlank() -> fileName
            safeHttpOrDataUrl.isNotBlank() -> fileName.ifBlank { safeHttpOrDataUrl }
            else -> "Pending URL"
        }

    companion object {
        val KYC_DOCUMENT_TYPES = listOf(
            "Aadhaar",
            "PAN",
            "CAF",
            "Other PDF",
            "Aadhaar Card (Front)",
            "Aadhaar Card (Back)",
            "Electricity Bill",
            "Voter ID / Passport",
            "Customer Photo / Selfie",
            "Rental Agreement"
        )
    }
}

enum class VaultPaymentGateway(val label: String) {
    ALL("All Gateways"),
    PAYU("PayU"),
    RAZORPAY("Razorpay"),
    EASEBUZZ("Easebuzz"),
    PAYTM("Paytm"),
    ZAAKPAY("Zaakpay"),
    CASH("Cash");

    companion object {
        fun classify(paymentMethod: String): VaultPaymentGateway {
            val m = paymentMethod.trim().lowercase()
            return when {
                m.contains("payu") -> PAYU
                m.contains("razorpay") || m.contains("rzp") -> RAZORPAY
                m.contains("easebuzz") -> EASEBUZZ
                m.contains("paytm") -> PAYTM
                m.contains("zaakpay") || m.contains("mobikwik") -> ZAAKPAY
                m.contains("cash") || m.contains("cod") -> CASH
                else -> ALL
            }
        }
    }
}

fun classifyGatewayBadge(paymentMethod: String): String {
    val m = paymentMethod.trim().lowercase()
    return when {
        m.contains("payu") -> "PayU"
        m.contains("razorpay") || m.contains("rzp") -> "Razorpay"
        m.contains("easebuzz") -> "Easebuzz"
        m.contains("paytm") -> "Paytm"
        m.contains("zaakpay") || m.contains("mobikwik") -> "Zaakpay"
        m.contains("cash") || m.contains("cod") -> "Cash"
        m.contains("upi") || m.contains("phonepe") || m.contains("gpay") -> paymentMethod.ifBlank { "UPI" }
        else -> paymentMethod.ifBlank { "Online" }
    }
}
