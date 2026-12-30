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
    val updatedAt: String = "",
    val loopDetected: Boolean = false,
    val loopReason: String = "",
    val macListStatus: String = ""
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

    val hasValidMac: Boolean
        get() = !normalizedMac.equals("N/A", ignoreCase = true)

    val isBlacklisted: Boolean
        get() = macListStatus.trim().equals("blacklisted", ignoreCase = true) ||
            macListStatus.trim().equals("blacklist", ignoreCase = true) ||
            macListStatus.trim().equals("blocked", ignoreCase = true)

    val isWhitelisted: Boolean
        get() = macListStatus.trim().equals("whitelisted", ignoreCase = true) ||
            macListStatus.trim().equals("whitelist", ignoreCase = true) ||
            macListStatus.trim().equals("allowed", ignoreCase = true)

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

        fun formatOpticalPower(raw: String): String {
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

    val loopingOnus: List<OltOnuItem>
        get() = data.filter { it.loopDetected }
}

data class OltPortStatusItem(
    val name: String = "",
    val portType: String = "PON",
    val status: String = "Unknown",
    val sfpPowerRaw: String = "N/A",
    val txPowerRaw: String = "N/A",
    val rxPowerRaw: String = "N/A",
    val description: String = "",
    val enabled: Boolean? = null
) {
    val isUp: Boolean
        get() {
            val s = status.trim().lowercase(Locale.ROOT)
            return s == "up" || s == "online" || s == "link up" || s == "link-up" || s == "active" || s == "connected" || s == "ok"
        }

    val isDown: Boolean
        get() {
            val s = status.trim().lowercase(Locale.ROOT)
            return s == "down" || s == "offline" || s == "link down" || s == "link-down" || s == "los" || s == "inactive" || s == "disconnected" || s == "error" || s == "disabled" || s == "shutdown"
        }

    val isAdminEnabled: Boolean
        get() = enabled ?: !isDown

    val displayStatus: String
        get() = when {
            enabled == false -> "DISABLED"
            isUp -> "UP"
            isDown -> "DOWN"
            status.isBlank() || status.equals("null", ignoreCase = true) -> "N/A"
            else -> status.trim().uppercase(Locale.ROOT)
        }

    val displaySfpPower: String
        get() {
            val direct = OltOnuItem.formatOpticalPower(sfpPowerRaw)
            if (!direct.equals("N/A", ignoreCase = true)) return direct
            val tx = OltOnuItem.formatOpticalPower(txPowerRaw)
            val rx = OltOnuItem.formatOpticalPower(rxPowerRaw)
            return when {
                !tx.equals("N/A", ignoreCase = true) && !rx.equals("N/A", ignoreCase = true) -> "Tx $tx / Rx $rx"
                !tx.equals("N/A", ignoreCase = true) -> "Tx $tx"
                !rx.equals("N/A", ignoreCase = true) -> "Rx $rx"
                else -> "N/A"
            }
        }
}

data class OltLoopAlert(
    val mac: String = "",
    val olt: String = "",
    val ponPort: String = "",
    val onuId: String = "",
    val reason: String = "Loop detected on port"
) {
    val normalizedMac: String
        get() = OltOnuItem.normalizeMacAddress(mac)

    val hasValidMac: Boolean
        get() = !normalizedMac.equals("N/A", ignoreCase = true)

    val portSummary: String
        get() = listOf(olt.trim(), ponPort.trim(), onuId.trim())
            .filter { it.isNotBlank() }
            .joinToString(" • ")

    val uniqueKey: String
        get() = listOf(olt, ponPort, onuId, normalizedMac)
            .filter { it.isNotBlank() }
            .joinToString("_")
            .ifBlank { hashCode().toString() }
}

data class OltUnauthOnuItem(
    val olt: String = "",
    val ponPort: String = "",
    val onuId: String = "",
    val mac: String = "",
    val serialNumber: String = "",
    val vendor: String = "",
    val model: String = "",
    val discoveredAt: String = ""
) {
    val normalizedMac: String
        get() = OltOnuItem.normalizeMacAddress(mac)

    val hasValidMac: Boolean
        get() = !normalizedMac.equals("N/A", ignoreCase = true)

    val portSummary: String
        get() = listOf(olt.trim(), ponPort.trim(), onuId.trim())
            .filter { it.isNotBlank() }
            .joinToString(" • ")

    val hardwareSummary: String
        get() = listOf(vendor.trim(), model.trim(), serialNumber.trim())
            .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            .joinToString(" • ")

    val uniqueKey: String
        get() = listOf(olt, ponPort, onuId, normalizedMac, serialNumber)
            .filter { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
            .joinToString("_")
            .ifBlank { hashCode().toString() }
}

data class OltDeviceStatus(
    val id: String = "",
    val oltName: String = "",
    val overallStatus: String = "",
    val uplinkPorts: List<OltPortStatusItem> = emptyList(),
    val ponPorts: List<OltPortStatusItem> = emptyList(),
    val loopDetected: Boolean = false,
    val loopAlerts: List<OltLoopAlert> = emptyList(),
    val unauthOnus: List<OltUnauthOnuItem> = emptyList(),
    val lastUpdated: String = ""
) {
    val displayName: String
        get() = oltName.ifBlank { id.uppercase(Locale.ROOT) }.ifBlank { "OLT" }

    val isOnline: Boolean
        get() {
            val s = overallStatus.trim().lowercase(Locale.ROOT)
            return s == "online" || s == "up" || s == "ok" || s == "active" ||
                (s.isBlank() && (uplinkPorts.any { it.isUp } || ponPorts.any { it.isUp }))
        }
}

data class OltAlarmItem(
    val olt: String = "",
    val message: String = "",
    val severity: String = "INFO",
    val timestamp: String = ""
) {
    val uniqueKey: String
        get() = "${olt}_${severity}_${timestamp}_${message}".hashCode().toString()
}

data class OltStatusSnapshot(
    val devices: List<OltDeviceStatus> = emptyList(),
    val loopAlerts: List<OltLoopAlert> = emptyList(),
    val unauthOnus: List<OltUnauthOnuItem> = emptyList(),
    val alarms: List<OltAlarmItem> = emptyList(),
    val lastUpdated: String = ""
) {
    val allUnauthOnus: List<OltUnauthOnuItem>
        get() {
            val combined = LinkedHashMap<String, OltUnauthOnuItem>()
            (unauthOnus + devices.flatMap { it.unauthOnus }).forEach { item ->
                val key = if (item.hasValidMac) {
                    "${item.olt.uppercase(Locale.ROOT)}_${item.normalizedMac}"
                } else {
                    item.uniqueKey
                }
                if (!combined.containsKey(key)) {
                    combined[key] = item
                }
            }
            return combined.values.toList()
        }

    fun mergedLoopAlerts(onus: List<OltOnuItem>): List<OltLoopAlert> {
        val fromOnus = onus
            .filter { it.loopDetected }
            .map { onu ->
                OltLoopAlert(
                    mac = onu.normalizedMac,
                    olt = onu.olt,
                    ponPort = onu.ponPort,
                    onuId = onu.onuId,
                    reason = onu.loopReason.ifBlank { "Loop detected on ONU" }
                )
            }
        val fromDevices = devices.flatMap { dev ->
            if (dev.loopAlerts.isNotEmpty()) {
                dev.loopAlerts
            } else if (dev.loopDetected) {
                listOf(
                    OltLoopAlert(
                        mac = "",
                        olt = dev.displayName,
                        reason = "Loop detected on ${dev.displayName}"
                    )
                )
            } else {
                emptyList()
            }
        }
        val combined = LinkedHashMap<String, OltLoopAlert>()
        (loopAlerts + fromDevices + fromOnus).forEach { alert ->
            val key = if (alert.hasValidMac) {
                "${alert.normalizedMac}_${alert.olt.uppercase(Locale.ROOT)}"
            } else {
                alert.uniqueKey
            }
            if (!combined.containsKey(key)) {
                combined[key] = alert
            }
        }
        return combined.values.toList()
    }
}

/**
 * Single affected PON / OLT mass outage entry parsed from `olt_status_v2/OUTAGE_ALERTS` (`outagesJson`).
 */
data class OltOutageItem(
    val olt: String = "",
    val ponPort: String = "",
    val offlineCount: Int = 0,
    val totalCount: Int = 0,
    val descriptions: List<String> = emptyList(),
    val reason: String = "",
    val detectedAt: String = ""
) {
    val portLabel: String
        get() = listOf(olt.trim(), ponPort.trim())
            .filter { it.isNotBlank() }
            .joinToString(" • ")
            .ifBlank { "Affected PON" }

    val uniqueKey: String
        get() = "${olt}_${ponPort}_${offlineCount}".lowercase(Locale.ROOT)
}

/**
 * Single weak Rx signal ONU entry parsed from `olt_status_v2/OUTAGE_ALERTS` (`weakSignalsJson`).
 */
data class OltWeakSignalItem(
    val olt: String = "",
    val ponPort: String = "",
    val onuId: String = "",
    val mac: String = "",
    val description: String = "N/A",
    val rxPowerRaw: String = "N/A",
    val rxPowerDbm: Double? = null,
    val txPowerRaw: String = "N/A",
    val status: String = ""
) {
    val normalizedMac: String
        get() = OltOnuItem.normalizeMacAddress(mac)

    val hasValidMac: Boolean
        get() = !normalizedMac.equals("N/A", ignoreCase = true)

    val displayDescription: String
        get() = description.trim().let {
            if (it.isBlank() || it.equals("null", ignoreCase = true) || it == "--") "N/A" else it
        }

    val displayRxPower: String
        get() = OltOnuItem.formatOpticalPower(rxPowerRaw)

    val displayTxPower: String
        get() = OltOnuItem.formatOpticalPower(txPowerRaw)

    val portSummary: String
        get() = listOf(olt.trim(), ponPort.trim(), onuId.trim())
            .filter { it.isNotBlank() }
            .joinToString(" • ")

    val isCritical: Boolean
        get() = rxPowerDbm != null && rxPowerDbm < -27.0

    val uniqueKey: String
        get() = listOf(olt, ponPort, onuId, normalizedMac)
            .filter { it.isNotBlank() }
            .joinToString("_")
            .ifBlank { hashCode().toString() }
}

/**
 * Real-time snapshot of Firestore document `olt_status_v2/OUTAGE_ALERTS`.
 */
data class OltOutageAlertsSnapshot(
    val hasOutage: Boolean = false,
    val outages: List<OltOutageItem> = emptyList(),
    val weakSignals: List<OltWeakSignalItem> = emptyList(),
    val weakCount: Int = 0,
    val lastUpdated: String = ""
) {
    val resolvedWeakCount: Int
        get() = maxOf(weakCount, weakSignals.size)
}

