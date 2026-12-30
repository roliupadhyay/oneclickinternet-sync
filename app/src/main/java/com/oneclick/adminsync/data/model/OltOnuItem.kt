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
    val rxPowerRaw: String = "N/A",
    val rxPowerDbm: Double? = null,
    val txPowerRaw: String = "N/A",
    val txPowerDbm: Double? = null,
    val lastSeen: String = "",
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

    val normalizedMac: String
        get() = normalizeMacAddress(mac)

    val displayDescription: String
        get() = description.trim().let {
            if (it.isBlank() || it.equals("null", ignoreCase = true) || it == "--") "N/A" else it
        }

    val isUnassignedDescription: Boolean
        get() {
            val d = displayDescription
            return d.equals("N/A", ignoreCase = true) || d.equals("NA", ignoreCase = true)
        }

    val displayRxPower: String
        get() = formatOpticalPower(rxPowerRaw)

    val displayTxPower: String
        get() = formatOpticalPower(txPowerRaw)

    val isRxAvailable: Boolean
        get() = !displayRxPower.equals("N/A", ignoreCase = true)

    val isTxAvailable: Boolean
        get() = !displayTxPower.equals("N/A", ignoreCase = true)

    val displayLastSeen: String
        get() = lastSeen.trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: updatedAt.trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: "N/A"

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

    fun matchesMacQuery(query: String): Boolean {
        val rawQ = query.trim().lowercase(Locale.ROOT)
        if (rawQ.isBlank()) return false
        val hexQ = rawQ.replace(":", "").replace("-", "").replace(".", "").replace(" ", "")
        val normLower = normalizedMac.lowercase(Locale.ROOT)
        val rawLower = mac.lowercase(Locale.ROOT)
        val hexMac = normLower.replace(":", "")
        return normLower.contains(rawQ) ||
            rawLower.contains(rawQ) ||
            (hexQ.length >= 2 && hexMac.contains(hexQ))
    }

    val uniqueKey: String
        get() = id.ifBlank {
            listOf(olt, ponPort, onuId, normalizedMac)
                .filter { it.isNotBlank() }
                .joinToString("_")
                .ifBlank { hashCode().toString() }
        }

    companion object {
        fun normalizeMacAddress(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true)) return "N/A"
            val hexOnly = trimmed.replace(Regex("[^0-9A-Fa-f]"), "").uppercase(Locale.ROOT)
            return if (hexOnly.length == 12) {
                hexOnly.chunked(2).joinToString(":")
            } else {
                trimmed.uppercase(Locale.ROOT)
            }
        }

        private fun formatOpticalPower(raw: String): String {
            val trimmed = raw.trim()
            if (
                trimmed.isBlank() ||
                trimmed.equals("null", ignoreCase = true) ||
                trimmed.equals("N/A", ignoreCase = true) ||
                trimmed.equals("NA", ignoreCase = true) ||
                trimmed == "--" ||
                trimmed == "-"
            ) {
                return "N/A"
            }
            return if (trimmed.contains("dbm", ignoreCase = true)) trimmed else "$trimmed dBm"
        }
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

    val olt1Count: Int
        get() = data.count { it.matchesPortQuery("OLT-1") }

    val olt2Count: Int
        get() = data.count { it.matchesPortQuery("OLT-2") }
}
