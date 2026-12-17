package com.stickerforge.app.model

import com.stickerforge.app.util.tr
import java.io.File
import java.util.UUID

data class StickerPack(
    val id: String = UUID.randomUUID().toString(),
    val identifier: String = sanitizeIdentifier(id),
    val name: String = "Mi Pack de Stickers",
    val publisher: String = "Stickers ZNK",
    val publisherEmail: String = "",
    val publisherWebsite: String = "",
    val privacyPolicyWebsite: String = "",
    val licenseAgreementWebsite: String = "",
    val isAnimated: Boolean = false,
    val isExportedToWhatsApp: Boolean = false,
    val imageDataVersion: String = "1",
    val trayImageFile: File? = null,
    val stickers: List<PackStickerItem> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val maxDurationMs: Long = 9600L
) {
    val effectiveMaxDurationMs: Long
        get() = maxDurationMs.coerceIn(1000L, 9600L)
    fun nextImageDataVersion(): String {
        val current = imageDataVersion.toIntOrNull() ?: 1
        return (current + 1).toString()
    }

    val count: Int
        get() = stickers.size

    val realStickers: List<PackStickerItem>
        get() = stickers.filter { !it.isPlaceholder }

    val realCount: Int
        get() = realStickers.size

    val placeholderCount: Int
        get() = stickers.count { it.isPlaceholder }

    val stickersWithSoundCount: Int
        get() = stickers.count { it.hasSound }

    val hasAnySound: Boolean
        get() = stickersWithSoundCount > 0

    val canExportCount: Boolean
        get() = stickers.size in 3..30

    val remainingToMin: Int
        get() = (3 - realCount).coerceAtLeast(0)

    val isFull: Boolean
        get() = stickers.size >= 30

    val typeLabel: String
        get() = if (isAnimated) tr("Animado", "Animated") else tr("Estatico", "Static")

    val hasValidIdentifier: Boolean
        get() = identifier.isNotBlank() && !identifier.contains(".")

    val allStickersHaveEmojis: Boolean
        get() = stickers.isNotEmpty() && stickers.all { it.hasValidEmojis }

    val stickersMissingEmojisCount: Int
        get() = stickers.count { !it.hasValidEmojis }

    val canExport: Boolean
        get() = canExportCount

    val isReadyForWhatsAppExport: Boolean
        get() = canExportCount && hasValidIdentifier && allStickersHaveEmojis && trayImageFile != null

    fun getValidationIssues(): List<String> {
        val issues = mutableListOf<String>()
        if (count < 3) {
            issues.add(
                tr(
                    "Faltan stickers: WhatsApp requiere al menos 3 (actual: $count)",
                    "Missing stickers: WhatsApp requires at least 3 (current: $count)"
                )
            )
        } else if (count > 30) {
            issues.add(
                tr(
                    "Exceso de stickers: WhatsApp permite maximo 30 (actual: $count)",
                    "Too many stickers: WhatsApp allows up to 30 (current: $count)"
                )
            )
        }
        if (!hasValidIdentifier) {
            issues.add(
                tr(
                    "El identificador del paquete contiene puntos o caracteres no permitidos",
                    "The pack identifier contains dots or disallowed characters"
                )
            )
        }
        val missingEmojis = stickersMissingEmojisCount
        if (missingEmojis > 0) {
            issues.add(
                tr(
                    "$missingEmojis sticker(s) no tienen entre 1 y 3 emojis asignados",
                    "$missingEmojis sticker(s) do not have 1 to 3 emojis assigned"
                )
            )
        }
        if (trayImageFile == null) {
            issues.add(
                tr(
                    "Falta generar el icono de bandeja (tray icon de 96x96 px)",
                    "Missing tray icon (96x96 px)"
                )
            )
        }
        return issues
    }

    companion object {
        fun sanitizeIdentifier(rawId: String): String {
            val clean = rawId.lowercase()
                .replace(".", "_")
                .replace("-", "_")
                .replace(" ", "_")
                .filter { it.isLetterOrDigit() || it == '_' }
            return if (clean.startsWith("znk_pack_") || clean.startsWith("zinko_pack_")) clean else "znk_pack_${clean.take(16)}"
        }
    }
}
