package com.stickerforge.app.model

import android.net.Uri
import java.io.File
import java.util.UUID

data class PackStickerItem(
    val id: String = UUID.randomUUID().toString(),
    val sourceUri: Uri,
    val processedSticker: ProcessedSticker,
    val cropParams: CropParameters = CropParameters(),
    val isAnimated: Boolean = false,
    val isPlaceholder: Boolean = false,
    val name: String = "",
    val emojis: List<String> = emptyList(),
    val accessibilityText: String = "",
    val soundFile: File? = null,
    val soundDurationMs: Long = 0L,
    val soundSizeBytes: Long = 0L
) {
    val hasSound: Boolean
        get() = !isPlaceholder && soundFile != null && soundFile.exists() && soundFile.length() > 0L

    val soundFileName: String?
        get() = if (hasSound) soundFile?.name else null

    val hasValidEmojis: Boolean
        get() = emojis.isNotEmpty() && emojis.size <= 3

    val effectiveSearchKeywords: String
        get() = accessibilityText.ifBlank { displayNameWithoutUrl() }.trim().take(125)

    fun displayNameWithoutUrl(): String {
        val idx = name.indexOf(" URL=")
        return if (idx >= 0) name.substring(0, idx).trim() else name
    }

    fun extractSourceUrl(): String? {
        val marker = "URL="
        val idx = name.indexOf(marker)
        if (idx < 0) return null
        val candidate = name.substring(idx + marker.length).trim()
        return candidate.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
    }
}
