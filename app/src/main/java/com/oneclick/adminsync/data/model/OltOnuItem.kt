package com.oneclick.adminsync.data.model

import java.util.Locale

data class OltOnuItem(
    val olt: String = "",
    val onuId: String = "",
    val status: String = "",
    val mac: String = "",
    val description: String = "N/A",
    val rxPowerRaw: String = "",
    val rxPowerDbm: Double? = null
) {
    val isOnline: Boolean
        get() {
            val s = status.trim().lowercase(Locale.ROOT)
            return s == "online" || s == "up" || s == "active" || s == "working"
        }

    val isOffline: Boolean
        get() = !isOnline

    /**
     * Low Signal alert when Rx Power is numerically worse than -25.0 dBm (e.g. -25.1, -28.4).
     */
    val isLowSignal: Boolean
        get() = rxPowerDbm != null && rxPowerDbm < -25.0

    val isUnassignedDescription: Boolean
        get() = description.isBlank() ||
            description.equals("N/A", ignoreCase = true) ||
            description.equals("NA", ignoreCase = true) ||
            description.equals("null", ignoreCase = true) ||
            description == "--"

    val displayRxPower: String
        get() {
            val trimmed = rxPowerRaw.trim()
            if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true)) return "N/A"
            if (trimmed.equals("N/A", ignoreCase = true) || trimmed == "--") return trimmed
            return if (trimmed.contains("dbm", ignoreCase = true)) trimmed else "$trimmed dBm"
        }

    val uniqueKey: String
        get() = listOf(olt, onuId, mac).filter { it.isNotBlank() }.joinToString("_").ifBlank { hashCode().toString() }
}

data class OltOnuResponse(
    val total: Int = 0,
    val lastUpdated: String = "",
    val data: List<OltOnuItem> = emptyList()
) {
    val resolvedTotal: Int
        get() = if (total > 0 || data.isEmpty()) total else data.size

    val onlineCount: Int
        get() = data.count { it.isOnline }

    val offlineCount: Int
        get() = data.count { it.isOffline }

    val lowSignalCount: Int
        get() = data.count { it.isLowSignal }
}
