package com.oneclick.adminsync.data.model

import java.util.Locale

data class OltOnuItem(
    val id: String = "",
    val olt: String = "",
    val ponPort: String = "",
    val onuId: String = "",
    val status: String = "",
    val mac: String = "",
    val description: String = "N/A",
    val rxPowerRaw: String = "",
    val rxPowerDbm: Double? = null,
    val updatedAt: String = ""
) {
    /**
     * Online strictly when status.trim().equals("Online", ignoreCase = true).
     */
    val isOnline: Boolean
        get() = status.trim().equals("Online", ignoreCase = true)

    /**
     * Offline whenever status is not "Online".
     */
    val isOffline: Boolean
        get() = !isOnline

    /**
     * Low Signal alert when Rx Power numeric value is worse (less) than -25.0 dBm (e.g. -26.5).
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

    val portLabel: String
        get() = listOf(olt.trim(), ponPort.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" • ")

    fun matchesPortQuery(queryOrChip: String): Boolean {
        val target = queryOrChip.trim().lowercase(Locale.ROOT)
        if (target.isBlank() || target == "all") return true
        val compactTarget = target.replace("-", "").replace(" ", "")
        val fields = listOf(olt, ponPort, portLabel, onuId).map { it.lowercase(Locale.ROOT) }
        return fields.any { f ->
            f.contains(target) || f.replace("-", "").replace(" ", "").contains(compactTarget)
        }
    }

    val uniqueKey: String
        get() = id.ifBlank {
            listOf(olt, ponPort, onuId, mac)
                .filter { it.isNotBlank() }
                .joinToString("_")
                .ifBlank { hashCode().toString() }
        }
}

data class OltOnuResponse(
    val total: Int = 0,
    val lastUpdated: String = "",
    val data: List<OltOnuItem> = emptyList()
) {
    val resolvedTotal: Int
        get() = data.size

    val onlineCount: Int
        get() = data.count { it.isOnline }

    val offlineCount: Int
        get() = data.count { it.isOffline }

    val lowSignalCount: Int
        get() = data.count { it.isLowSignal }
}
