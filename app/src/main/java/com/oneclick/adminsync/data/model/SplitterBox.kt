package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp
import java.util.Locale

/**
 * Represents a field Fiber Distribution / Splitter / FAT Box stored in Firestore `splitter_boxes`.
 * Keeps strictly zero OLT/VPS IP exposure — references only logical OLT name (`OLT-1` / `OLT-2`)
 * and PON port label (`PON-1`..`PON-8`).
 */
data class SplitterBox(
    val id: String = "",
    val boxCode: String = "",
    val landmark: String = "",
    val area: String = "",
    val olt: String = "OLT-1",
    val pon: String = "PON-1",
    val ratio: String = "1:8",
    val inputPower: String = "",
    val mapsUrl: String = "",
    val createdAt: Timestamp = Timestamp.now(),
    val updatedAt: Timestamp = Timestamp.now()
) {
    val displayRatio: String
        get() = if (ratio.contains("16")) "1:16" else "1:8"

    val totalPorts: Int
        get() = if (ratio.contains("16")) 16 else 8

    val displayCode: String
        get() = boxCode.trim().ifBlank { id.ifBlank { "FAT-BOX" } }

    val parentPortLabel: String
        get() = listOf(olt.trim(), pon.trim())
            .filter { it.isNotBlank() }
            .joinToString(" / ")
            .ifBlank { "OLT / PON N/A" }

    val displayInputPower: String
        get() = OltOnuItem.formatOpticalPower(inputPower)

    val hasInputPower: Boolean
        get() = !displayInputPower.equals("N/A", ignoreCase = true)

    val safeMapsUrl: String
        get() = UnifiedCustomerEntry.sanitizeHttpUrl(mapsUrl)

    val hasMapsUrl: Boolean
        get() = safeMapsUrl.isNotBlank()

    val locationSummary: String
        get() = listOf(landmark.trim(), area.trim())
            .filter { it.isNotBlank() }
            .joinToString(" • ")

    fun matchesCustomer(entry: UnifiedCustomerEntry): Boolean {
        if (id.isNotBlank() && entry.splitterBoxId.isNotBlank() && entry.splitterBoxId == id) {
            return true
        }
        val codeClean = boxCode.trim()
        return codeClean.isNotBlank() &&
            entry.splitterBoxCode.trim().equals(codeClean, ignoreCase = true)
    }

    fun matchesSearch(query: String): Boolean {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isBlank()) return true
        return boxCode.lowercase(Locale.ROOT).contains(q) ||
            landmark.lowercase(Locale.ROOT).contains(q) ||
            area.lowercase(Locale.ROOT).contains(q) ||
            olt.lowercase(Locale.ROOT).contains(q) ||
            pon.lowercase(Locale.ROOT).contains(q) ||
            ratio.lowercase(Locale.ROOT).contains(q)
    }

    companion object {
        val SUPPORTED_RATIOS = listOf("1:8", "1:16")
        val DEFAULT_OLTS = listOf("OLT-1", "OLT-2")
        val DEFAULT_PONS = (1..8).map { "PON-$it" }

        /**
         * Resolves the best matching live ONU from `olt_onus_v2` for a customer entry
         * so Splitter Box port lists show live `Online/Offline` status and `rxPower` (dBm).
         */
        fun matchLiveOnu(
            customer: UnifiedCustomerEntry,
            allOnus: List<OltOnuItem>
        ): OltOnuItem? {
            if (allOnus.isEmpty()) return null

            val custMac = OltOnuItem.normalizeMacAddress(customer.onuMac)
            if (!custMac.equals("N/A", ignoreCase = true)) {
                allOnus.firstOrNull { it.hasValidMac && it.normalizedMac == custMac }?.let { return it }
            }

            val custSerial = customer.ontSerial.trim().lowercase(Locale.ROOT)
            if (custSerial.length >= 6) {
                allOnus.firstOrNull {
                    it.mac.lowercase(Locale.ROOT).contains(custSerial) ||
                        it.displayDescription.lowercase(Locale.ROOT).contains(custSerial)
                }?.let { return it }
            }

            val uid = customer.userId.trim().lowercase(Locale.ROOT)
            val pppoe = customer.pppoeUsername.trim().lowercase(Locale.ROOT)
            val candidates = listOf(uid, pppoe).filter { it.length >= 3 }.distinct()
            if (candidates.isNotEmpty()) {
                allOnus.firstOrNull { onu ->
                    if (onu.isUnassignedDescription) return@firstOrNull false
                    val desc = onu.displayDescription.lowercase(Locale.ROOT)
                    candidates.any { desc == it }
                }?.let { return it }

                allOnus.firstOrNull { onu ->
                    if (onu.isUnassignedDescription) return@firstOrNull false
                    val desc = onu.displayDescription.lowercase(Locale.ROOT)
                    candidates.any { desc.contains(it) }
                }?.let { return it }
            }

            val nameLower = customer.name.trim().lowercase(Locale.ROOT)
            if (nameLower.length >= 4 && !nameLower.equals("customer", ignoreCase = true)) {
                allOnus.firstOrNull { onu ->
                    if (onu.isUnassignedDescription) return@firstOrNull false
                    val desc = onu.displayDescription.lowercase(Locale.ROOT)
                    desc == nameLower || desc.contains(nameLower)
                }?.let { return it }
            }

            return null
        }
    }
}
