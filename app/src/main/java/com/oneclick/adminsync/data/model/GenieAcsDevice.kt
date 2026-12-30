package com.oneclick.adminsync.data.model

import java.util.Locale

data class GenieAcsConnectedDevice(
    val name: String = "",
    val ip: String = "",
    val mac: String = "",
    val interfaceType: String = "",
    val active: Boolean = true
) {
    val displayName: String
        get() = name.trim().takeIf {
            it.isNotBlank() && !it.equals("null", ignoreCase = true) && it != "--"
        } ?: "Connected Device"

    val displayIp: String
        get() = ip.trim().takeIf {
            it.isNotBlank() && !it.equals("null", ignoreCase = true) && it != "--"
        } ?: "N/A"

    val normalizedMac: String
        get() = OltOnuItem.normalizeMacAddress(mac)

    val hasValidMac: Boolean
        get() = !normalizedMac.equals("N/A", ignoreCase = true)
}

data class GenieAcsDevice(
    val deviceId: String = "",
    val serialNumber: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val isOnline: Boolean = false,
    val statusRaw: String = "",
    val pppoeUsername: String = "",
    val wifiSsid: String = "",
    val wanIp: String = "",
    val mac: String = "",
    val customerName: String = "",
    val lastInform: String = "",
    val connectedDevices: List<GenieAcsConnectedDevice> = emptyList(),
    val connectedCount: Int = 0,
    val gamingModeEnabled: Boolean = false,
    val qosProfile: String = ""
) {
    val resolvedConnectedCount: Int
        get() = maxOf(connectedDevices.size, connectedCount)

    val isGamingQoSActive: Boolean
        get() = gamingModeEnabled ||
            qosProfile.trim().lowercase(Locale.ROOT) in setOf("gaming", "gaming_wfh", "wfh", "priority", "low_latency", "enabled", "on")

    val displaySerial: String
        get() = serialNumber.trim().ifBlank { deviceId.trim() }.ifBlank { "Unknown" }

    val displayId: String
        get() = deviceId.trim().ifBlank { displaySerial }

    val displayManufacturerModel: String
        get() = listOf(manufacturer.trim(), model.trim())
            .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            .joinToString(" ")
            .ifBlank { "ONT Router" }

    val normalizedMac: String
        get() = OltOnuItem.normalizeMacAddress(mac)

    val hasValidMac: Boolean
        get() = !normalizedMac.equals("N/A", ignoreCase = true)

    val displayPppoe: String
        get() = pppoeUsername.trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } ?: "N/A"

    val displayWifiSsid: String
        get() = wifiSsid.trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } ?: "N/A"

    val displayWanIp: String
        get() = wanIp.trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) } ?: "N/A"

    val uniqueKey: String
        get() = deviceId.trim().ifBlank { serialNumber.trim() }.ifBlank { normalizedMac }.ifBlank { hashCode().toString() }

    /**
     * Matches this GenieACS router against an `olt_onus_v2` item by MAC address or Serial Number.
     */
    fun matchesOnu(onu: OltOnuItem): Boolean {
        if (hasValidMac && onu.hasValidMac && normalizedMac.equals(onu.normalizedMac, ignoreCase = true)) {
            return true
        }
        val cleanSerial = serialNumber.trim().replace(Regex("[^0-9A-Za-z]"), "").uppercase(Locale.ROOT)
        if (cleanSerial.length >= 6) {
            val onuMacHex = onu.normalizedMac.replace(Regex("[^0-9A-Fa-f]"), "").uppercase(Locale.ROOT)
            val onuDescClean = onu.displayDescription.replace(Regex("[^0-9A-Za-z]"), "").uppercase(Locale.ROOT)
            if (onuMacHex.length == 12 && cleanSerial.endsWith(onuMacHex.takeLast(8))) return true
            if (onuDescClean.contains(cleanSerial)) return true
        }
        return false
    }

    /**
     * Matches this GenieACS router against a registered Firestore customer record.
     */
    fun matchesCustomer(customer: UnifiedCustomerEntry): Boolean {
        val cSerial = customer.ontSerial.trim()
        if (cSerial.isNotBlank() && (
                cSerial.equals(serialNumber.trim(), ignoreCase = true) ||
                    cSerial.equals(deviceId.trim(), ignoreCase = true)
                )
        ) {
            return true
        }
        val cMac = OltOnuItem.normalizeMacAddress(customer.onuMac)
        if (hasValidMac && !cMac.equals("N/A", ignoreCase = true) && normalizedMac.equals(cMac, ignoreCase = true)) {
            return true
        }
        val cPppoe = customer.pppoeUsername.trim()
        if (cPppoe.isNotBlank() && pppoeUsername.trim().isNotBlank() && cPppoe.equals(pppoeUsername.trim(), ignoreCase = true)) {
            return true
        }
        val cUid = customer.userId.trim()
        if (cUid.isNotBlank() && pppoeUsername.trim().isNotBlank() && cUid.equals(pppoeUsername.trim(), ignoreCase = true)) {
            return true
        }
        return false
    }
}

data class GenieAcsDevicesSnapshot(
    val devices: List<GenieAcsDevice> = emptyList(),
    val lastUpdated: String = ""
) {
    val totalCount: Int
        get() = devices.size

    val onlineCount: Int
        get() = devices.count { it.isOnline }

    val offlineCount: Int
        get() = devices.count { !it.isOnline }
}
