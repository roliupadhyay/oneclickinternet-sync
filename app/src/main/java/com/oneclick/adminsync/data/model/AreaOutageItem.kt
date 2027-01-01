package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

data class AreaOutageItem(
    val id: String = "",
    val areaName: String = "All Areas",
    val isActive: Boolean = true,
    val issueType: String = "Main Fiber Cut", // Main Fiber Cut, MSEB Power Outage, OLT Maintenance
    val etaTime: String = "4:30 PM",
    val message: String = "Our engineers are working on it. Expected restoration by ETA. Please avoid raising duplicate tickets.",
    val timestamp: Timestamp = Timestamp.now(),
    val adminId: String = "oneclicknet"
) {
    val displayTitle: String
        get() = "⚠️ Service Alert ($areaName): $issueType"

    val displayMessage: String
        get() = "$message Expected restoration by $etaTime. Please avoid raising duplicate tickets."

    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "areaName" to areaName,
        "isActive" to isActive,
        "issueType" to issueType,
        "etaTime" to etaTime,
        "message" to message,
        "timestamp" to timestamp,
        "adminId" to adminId
    )

    companion object {
        val ZONES = listOf(
            "All Areas",
            "Vitthalwadi",
            "Ulhasnagar Camp 1",
            "Ulhasnagar Camp 2",
            "Ulhasnagar Camp 3",
            "Ulhasnagar Camp 4",
            "Ulhasnagar Camp 5",
            "Section 17",
            "Kalyan East"
        )

        val ISSUE_TYPES = listOf(
            "Main Fiber Cut",
            "MSEB Power Outage",
            "OLT Maintenance",
            "Fiber Bending / Splice Issue",
            "Core Switch Downtime"
        )

        fun fromMap(docId: String, data: Map<String, Any?>): AreaOutageItem {
            return AreaOutageItem(
                id = docId,
                areaName = data["areaName"]?.toString()?.ifBlank { "All Areas" } ?: "All Areas",
                isActive = (data["isActive"] as? Boolean) ?: true,
                issueType = data["issueType"]?.toString()?.ifBlank { "Main Fiber Cut" } ?: "Main Fiber Cut",
                etaTime = data["etaTime"]?.toString()?.ifBlank { "4:30 PM" } ?: "4:30 PM",
                message = data["message"]?.toString()?.ifBlank { "Our engineers are working on it." } ?: "Our engineers are working on it.",
                timestamp = data["timestamp"] as? Timestamp ?: Timestamp.now(),
                adminId = data["adminId"]?.toString()?.ifBlank { "oneclicknet" } ?: "oneclicknet"
            )
        }
    }
}
