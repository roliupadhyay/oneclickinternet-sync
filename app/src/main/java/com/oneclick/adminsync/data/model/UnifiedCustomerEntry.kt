package com.oneclick.adminsync.data.model

import android.net.Uri
import com.google.firebase.Timestamp

data class UnifiedCustomerEntry(
    val id: String = "",
    val collection: String = "bookings", // "bookings", "customers", "partial_leads"
    val name: String = "Customer",
    val mobile: String = "",
    val email: String = "",
    val userId: String = "",
    val area: String = "",
    val fullAddress: String = "",
    val mapsPinRaw: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val kycDocumentType: String = "",
    val kycDocumentUrl: String = "",
    val sourceRaw: String = "",
    val paymentStatus: String = "Pending",
    val status: String = "Pending",
    val planType: String = "",
    val amount: Double = 0.0,
    val timestamp: Timestamp = Timestamp.now(),
    val technicianStatus: String = "",
    val technicianName: String = "",
    val technicianPhone: String = "",
    val hasCompletionOtp: Boolean = false,
    val otpVerified: Boolean = false,
    val otpLocked: Boolean = false,
    val kycStatus: String = "KYC Pending",
    val kycLivePhotoUrl: String = "",
    val kycIdFrontUrl: String = "",
    val kycIdBackUrl: String = "",
    val kycIdType: String = "",
    val kycIdLast4: String = "",
    val kycVerifiedAt: String = "",
    val accountStatus: String = "",
    val expiryDate: String = "",
    val rxPower: String = "",
    val txPower: String = "",
    val ponStatus: String = "",
    val powerUpdatedAt: String = "",
    val ontSerial: String = "",
    val pppoeUsername: String = "",
    val pppoePassword: String = "",
    val pppoeServiceName: String = "",
    val onuMac: String = "",
    val splitterBoxId: String = "",
    val splitterBoxCode: String = "",
    val splitterPort: Int = 0,
    val gamingModeEnabled: Boolean = false,
    val qosProfile: String = "",
    val ulkaTvActive: Boolean = false,
    val ulkaSubscriberId: String = "",
    val ulkaBoxMac: String = "",
    val documents: List<CustomerDocumentItem> = emptyList(),
    val adminSeen: Boolean = false,
    val deletedByAdmin: Boolean = false
) {
    val isFiberApp: Boolean
        get() {
            val s = sourceRaw.lowercase()
            return s.contains("fiber") || s.contains("app") || s.contains("android") || s.contains("mobile") || s.contains("oneclicknetapp")
        }

    val sourceBadge: String
        get() = if (isFiberApp) "OneClick Fiber App" else "Website"

    val sourceShortBadge: String
        get() = if (isFiberApp) "Fiber App" else "Website"

    val collectionLabel: String
        get() = when (collection) {
            "bookings" -> "Booking"
            "partial_leads" -> "Partial Lead"
            "customers" -> "Customer"
            else -> collection
        }

    val isPaid: Boolean
        get() = paymentStatus.equals("Paid", ignoreCase = true) ||
            paymentStatus.equals("Success", ignoreCase = true) ||
            paymentStatus.equals("Completed", ignoreCase = true) ||
            paymentStatus.equals("Active", ignoreCase = true) ||
            paymentStatus.equals("Installed & Active", ignoreCase = true)

    val isInstalledOrActive: Boolean
        get() {
            val s = status.trim().lowercase()
            return s == "installed & active" || s == "installed" || s == "completed" || s == "cancelled"
        }

    val isTechnicianAssigned: Boolean
        get() = technicianStatus.equals("Technician Assigned", ignoreCase = true) || technicianName.isNotBlank()

    val isKycVerified: Boolean
        get() {
            val k = kycStatus.trim().lowercase()
            return k == "kyc verified" || k == "verified" || k == "approved" || k == "active"
        }

    val rxPowerNumeric: Double?
        get() = Regex("-?\\d+(?:\\.\\d+)?").find(rxPower)?.value?.toDoubleOrNull()

    val isPonLos: Boolean
        get() = ponStatus.trim().equals("LOS", ignoreCase = true) ||
            ponStatus.contains("los", ignoreCase = true) ||
            ponStatus.contains("offline", ignoreCase = true)

    val isPonOnline: Boolean
        get() = ponStatus.trim().equals("Online", ignoreCase = true) ||
            ponStatus.trim().equals("Up", ignoreCase = true) ||
            ponStatus.trim().equals("Active", ignoreCase = true)

    val hasOpticalTelemetry: Boolean
        get() = rxPower.isNotBlank() || txPower.isNotBlank() || ponStatus.isNotBlank() || powerUpdatedAt.isNotBlank()

    val hasSplitterAssigned: Boolean
        get() = splitterBoxId.isNotBlank() || splitterBoxCode.isNotBlank()

    val splitterBadgeLabel: String
        get() {
            val code = splitterBoxCode.trim().ifBlank { splitterBoxId.trim() }
            if (code.isBlank()) return ""
            return if (splitterPort > 0) "$code • P$splitterPort" else code
        }

    val isGamingQoSActive: Boolean
        get() = gamingModeEnabled ||
            qosProfile.trim().lowercase() in setOf("gaming", "gaming_wfh", "wfh", "priority", "low_latency", "enabled", "on")

    fun findMatchedOltOnu(onus: List<OltOnuItem>): OltOnuItem? {
        if (onus.isEmpty()) return null
        val targetMac = OltOnuItem.normalizeMacAddress(onuMac)
        if (!targetMac.equals("N/A", ignoreCase = true)) {
            onus.firstOrNull { it.hasValidMac && it.normalizedMac.equals(targetMac, ignoreCase = true) }?.let { return it }
        }
        val cleanSerial = ontSerial.trim().replace(Regex("[^0-9A-Za-z]"), "").uppercase()
        if (cleanSerial.length >= 6) {
            onus.firstOrNull { onu ->
                val onuHex = onu.normalizedMac.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
                (onuHex.length == 12 && cleanSerial.endsWith(onuHex.takeLast(8))) ||
                    onu.displayDescription.replace(Regex("[^0-9A-Za-z]"), "").uppercase().contains(cleanSerial)
            }?.let { return it }
        }
        val candidates = listOf(pppoeUsername, userId, name)
            .map { it.trim() }
            .filter { it.length >= 3 }
        for (candidate in candidates) {
            onus.firstOrNull { onu ->
                !onu.isUnassignedDescription &&
                    onu.displayDescription.equals(candidate, ignoreCase = true)
            }?.let { return it }
        }
        return null
    }

    val formattedRxPower: String
        get() {
            val trimmed = rxPower.trim()
            if (trimmed.isBlank()) return "—"
            return if (trimmed.contains("dbm", ignoreCase = true)) trimmed else "$trimmed dBm"
        }

    val formattedTxPower: String
        get() {
            val trimmed = txPower.trim()
            if (trimmed.isBlank()) return "—"
            return if (trimmed.contains("dbm", ignoreCase = true)) trimmed else "$trimmed dBm"
        }

    val displayKycIdType: String
        get() = kycIdType.trim().ifBlank { kycDocumentType.trim() }

    val safeDocumentUrl: String
        get() = sanitizeHttpUrl(kycDocumentUrl)

    val safeKycLivePhotoUrl: String
        get() = sanitizeHttpUrl(kycLivePhotoUrl)

    val safeKycIdFrontUrl: String
        get() = sanitizeHttpUrl(kycIdFrontUrl)

    val safeKycIdBackUrl: String
        get() = sanitizeHttpUrl(kycIdBackUrl)

    val hasAnyKycPhotos: Boolean
        get() = safeKycLivePhotoUrl.isNotBlank() || safeKycIdFrontUrl.isNotBlank() || safeKycIdBackUrl.isNotBlank()

    val mapsUrl: String
        get() {
            val direct = sanitizeHttpUrl(mapsPinRaw)
            if (direct.isNotBlank()) return direct
            if (latitude != null && longitude != null) {
                return "https://www.google.com/maps?q=$latitude,$longitude"
            }
            val query = listOf(fullAddress, area).firstOrNull { it.isNotBlank() } ?: ""
            return if (query.isNotBlank()) {
                "https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}"
            } else {
                ""
            }
        }

    val mapsPinDisplay: String
        get() = when {
            latitude != null && longitude != null -> "%.5f, %.5f".format(latitude, longitude)
            sanitizeHttpUrl(mapsPinRaw).isNotBlank() -> "Pinned Location"
            area.isNotBlank() -> area
            fullAddress.isNotBlank() -> "Address Pin"
            else -> "Not pinned"
        }

    val safePhoneDigits: String
        get() = mobile.filter { it.isDigit() }

    val whatsAppUrl: String
        get() {
            val digits = safePhoneDigits
            if (digits.isBlank()) return ""
            val normalized = if (digits.length == 10) "91$digits" else digits
            return "https://wa.me/$normalized"
        }

    val notificationTitle: String
        get() = when (collection) {
            "bookings" -> "🆕 New Booking [$sourceShortBadge]"
            "partial_leads" -> "⚡ New Partial Lead [$sourceShortBadge]"
            else -> "👤 New Customer [$sourceShortBadge]"
        }

    val notificationBody: String
        get() {
            val areaOrMap = when {
                area.isNotBlank() && mapsUrl.isNotBlank() -> "$area ($mapsUrl)"
                area.isNotBlank() -> area
                mapsUrl.isNotBlank() -> mapsUrl
                fullAddress.isNotBlank() -> fullAddress
                else -> "N/A"
            }
            val docType = kycDocumentType.ifBlank { "Not Provided" }
            val mob = mobile.ifBlank { "N/A" }
            return "$name • $mob • Source: $sourceBadge • Area/Maps: $areaOrMap • KYC: $docType • Payment: $paymentStatus"
        }

    companion object {
        fun sanitizeHttpUrl(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true)
            ) {
                trimmed
            } else {
                ""
            }
        }
    }
}
