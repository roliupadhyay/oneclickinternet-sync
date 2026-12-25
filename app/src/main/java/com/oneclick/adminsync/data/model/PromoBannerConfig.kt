package com.oneclick.adminsync.data.model

import com.google.firebase.Timestamp

data class PromoBannerConfig(
    val enabled: Boolean = true,
    val imageUrl: String = "",
    val storagePath: String = "",
    val isDefault: Boolean = true,
    val fileName: String = "",
    val mimeType: String = "image/jpeg",
    val updatedAt: Timestamp? = null,
    val updatedBy: String = "oneclicknet"
) {
    val hasCustomPoster: Boolean
        get() = !isDefault && imageUrl.isNotBlank()
}
