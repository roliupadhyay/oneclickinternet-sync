package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp
import java.util.Locale

data class CctvCameraItem(
    val id: String = "",
    val userId: String = "",
    val customerName: String = "",
    val cctvName: String = "IP Camera 1",
    val ipAddress: String = "",
    val port: Int = 554,
    val streamUrl: String = "",
    val username: String = "",
    val password: String = "",
    val channelNo: Int = 1,
    val cameraModel: String = "Hikvision / Dahua IP Camera",
    val status: String = "Active",
    val timestamp: Timestamp = Timestamp.now()
) {
    val displayTitle: String
        get() = cctvName.trim().ifBlank { "IP Camera Ch $channelNo" }

    val displayIpPort: String
        get() = if (port > 0) "$ipAddress:$port" else ipAddress.ifBlank { "N/A" }

    val displayModel: String
        get() = cameraModel.trim().ifBlank { "Wireless / DVR Camera" }

    val isActive: Boolean
        get() = status.trim().equals("Active", ignoreCase = true) ||
            status.trim().equals("Online", ignoreCase = true)

    val uniqueKey: String
        get() = id.ifBlank { "${userId}_${ipAddress}_${port}".hashCode().toString() }
}
