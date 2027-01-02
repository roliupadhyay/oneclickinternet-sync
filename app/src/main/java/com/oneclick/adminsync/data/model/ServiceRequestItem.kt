package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

enum class ServiceRequestType {
    ADDRESS_UPDATE,
    WIFI_PASSWORD_CHANGE,
    MAC_RESET,
    ULKA_TV_ACTIVATION,
    OTHER
}

data class ServiceRequestItem(
    val id: String = "",
    val requestTypeRaw: String = "",
    val customerName: String = "Customer",
    val userId: String = "",
    val mobileNumber: String = "",
    val newAddress: String = "",
    val newWifiPassword: String = "",
    val details: String = "",
    val status: String = "Pending",
    val timestamp: Timestamp = Timestamp.now(),
    val completedAt: Timestamp? = null,
    val completedBy: String = "",
    val adminSeen: Boolean = false,
    val deletedByAdmin: Boolean = false
) {
    val type: ServiceRequestType
        get() {
            val normalized = requestTypeRaw.lowercase()
            return when {
                normalized == "ulkatv_activation" || normalized.contains("ulka") ->
                    ServiceRequestType.ULKA_TV_ACTIVATION
                normalized.contains("address") || (newAddress.isNotBlank() && normalized.isBlank()) ->
                    ServiceRequestType.ADDRESS_UPDATE
                normalized.contains("wifi") || normalized.contains("password") || (newWifiPassword.isNotBlank() && normalized.isBlank()) ->
                    ServiceRequestType.WIFI_PASSWORD_CHANGE
                normalized.contains("mac") ->
                    ServiceRequestType.MAC_RESET
                else -> ServiceRequestType.OTHER
            }
        }

    val isCompleted: Boolean
        get() = status.equals("Completed", ignoreCase = true) ||
            status.equals("Done", ignoreCase = true) ||
            status.equals("Resolved", ignoreCase = true)

    val notificationTitle: String
        get() = when (type) {
            ServiceRequestType.ADDRESS_UPDATE -> "🏠 Address Update Request"
            ServiceRequestType.WIFI_PASSWORD_CHANGE -> "🔑 Wi-Fi Password Change Request"
            ServiceRequestType.MAC_RESET -> "🔄 MAC Reset Request"
            ServiceRequestType.ULKA_TV_ACTIVATION -> "📺 ULKA TV Activation Request"
            ServiceRequestType.OTHER -> "📋 Service Request: ${requestTypeRaw.ifBlank { "Customer Request" }}"
        }

    val notificationBody: String
        get() {
            val safeUser = userId.ifBlank { id }
            return when (type) {
                ServiceRequestType.ADDRESS_UPDATE ->
                    "$customerName ($safeUser) requested new address: ${newAddress.ifBlank { details.ifBlank { "Not specified" } }}"
                ServiceRequestType.WIFI_PASSWORD_CHANGE ->
                    "$customerName ($safeUser) requested Wi-Fi Password: ${newWifiPassword.ifBlank { details.ifBlank { "Not specified" } }}"
                ServiceRequestType.MAC_RESET ->
                    "$customerName ($safeUser • ${mobileNumber.ifBlank { "N/A" }}) requested MAC Address Reset"
                ServiceRequestType.ULKA_TV_ACTIVATION ->
                    "$customerName ($safeUser • ${mobileNumber.ifBlank { "N/A" }}) requested ULKA TV Activation"
                ServiceRequestType.OTHER ->
                    "$customerName ($safeUser) submitted a request: ${details.ifBlank { requestTypeRaw.ifBlank { "View details" } }}"
            }
        }

    val typeLabel: String
        get() = when (type) {
            ServiceRequestType.ADDRESS_UPDATE -> "Address Update"
            ServiceRequestType.WIFI_PASSWORD_CHANGE -> "Wi-Fi Password"
            ServiceRequestType.MAC_RESET -> "MAC Reset"
            ServiceRequestType.ULKA_TV_ACTIVATION -> "ULKA TV Activation"
            ServiceRequestType.OTHER -> requestTypeRaw.ifBlank { "Request" }
        }
}
