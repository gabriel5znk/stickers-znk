package com.stickerforge.app.domain

import android.net.Uri
import com.stickerforge.app.model.PackStickerItem
import com.stickerforge.app.model.ProcessedSticker
import com.stickerforge.app.model.StickerPack
import com.stickerforge.app.provider.StickerContentProviderConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory

class StickerAudioSupportTest {

    @Test
    fun `STICKERS_COLUMNS preserves official columns and appends sticker_sound_file_name`() {
        val cols = StickerContentProviderConstants.STICKERS_COLUMNS
        assertEquals(4, cols.size)
        assertEquals("sticker_file_name", cols[0])
        assertEquals("sticker_emoji", cols[1])
        assertEquals("sticker_accessibility_text", cols[2])
        assertEquals("sticker_sound_file_name", cols[3])
    }

    @Test
    fun `validateAudioMetadata accepts valid opus and m4a without edit list`() {
        assertTrue(
            StickerAudioProcessor.validateAudioMetadata(
                fileName = "sound_123.opus",
                sizeBytes = 40_000L,
                durationMs = 5_000L,
                hasEditList = false
            ).isEmpty()
        )
        assertTrue(
            StickerAudioProcessor.validateAudioMetadata(
                fileName = "sound_123.m4a",
                sizeBytes = 80_000L,
                durationMs = 9_600L,
                hasEditList = false
            ).isEmpty()
        )
    }

    @Test
    fun `validateAudioMetadata rejects over 10s, over 256KB, unsupported ext, and m4a edit list`() {
        val issuesDuration = StickerAudioProcessor.validateAudioMetadata("sound.opus", 10_000L, 10_001L, false)
        assertTrue(issuesDuration.any { it.contains("10s") })

        val issuesSize = StickerAudioProcessor.validateAudioMetadata("sound.opus", 257 * 1024L, 5_000L, false)
        assertTrue(issuesSize.any { it.contains("max size") })

        val issuesExt = StickerAudioProcessor.validateAudioMetadata("sound.mp3", 10_000L, 5_000L, false)
        assertTrue(issuesExt.any { it.contains("Unsupported") })

        val issuesElst = StickerAudioProcessor.validateAudioMetadata("sound.m4a", 10_000L, 5_000L, true)
        assertTrue(issuesElst.any { it.contains("elst") })
    }

    @Test
    fun `isOggOpus and oggOpusDurationMs match official WhatsApp validation`() {
        val page1 = ByteArray(47)
        "OggS".toByteArray(Charsets.US_ASCII).copyInto(page1, 0)
        "OpusHead".toByteArray(Charsets.US_ASCII).copyInto(page1, 28)
        // preSkip = 312 (little endian)
        page1[38] = (312 and 0xFF).toByte()
        page1[39] = ((312 shr 8) and 0xFF).toByte()

        val page2 = ByteArray(28)
        "OggS".toByteArray(Charsets.US_ASCII).copyInto(page2, 0)
        // granulePosition = 48000 * 2 + 312 = 96312 -> 2000 ms
        val granule = 96312L
        for (b in 0..7) {
            page2[6 + b] = ((granule shr (b * 8)) and 0xFFL).toByte()
        }

        val combined = page1 + page2
        assertTrue(StickerAudioProcessor.isOggOpus(combined))
        assertEquals(2000L, StickerAudioProcessor.oggOpusDurationMs(combined))
    }

    @Test
    fun `normalizeM4aBrand rewrites mp42 ftyp major brand to M4A in place`() {
        val ftypPayload = "mp42\u0000\u0000\u0000\u0000isommp42".toByteArray(Charsets.ISO_8859_1)
        val mp4 = buildBox("ftyp", ftypPayload)
        val normalized = StickerAudioProcessor.normalizeM4aBrand(mp4)
        assertEquals(mp4.size, normalized.size)
        assertEquals("M4A ", String(normalized, 8, 4, Charsets.US_ASCII))
        assertEquals("M4A ", String(normalized, 20, 4, Charsets.US_ASCII))
    }

    @Test
    fun `containsMp4EditList detects elst and neutralizeMp4EditList replaces edts with free in place`() {
        // Construir MP4 minimo: moov -> trak -> edts -> elst
        val elstBox = buildBox("elst", ByteArray(16))
        val edtsBox = buildBox("edts", elstBox)
        val trakBox = buildBox("trak", edtsBox)
        val moovBox = buildBox("moov", trakBox)

        assertTrue(StickerAudioProcessor.containsMp4EditList(moovBox))

        val sanitized = StickerAudioProcessor.neutralizeMp4EditList(moovBox)
        assertEquals(moovBox.size, sanitized.size)
        assertFalse(StickerAudioProcessor.containsMp4EditList(sanitized))
    }

    @Test
    fun `downmixPcm16ToMono averages stereo channels accurately`() {
        val bb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        bb.putShort(1000)
        bb.putShort(3000)
        bb.putShort(-2000)
        bb.putShort(2000)
        val mono = StickerAudioProcessor.downmixPcm16ToMono(bb.array(), channelCount = 2)
        assertEquals(2, mono.size)
        assertEquals(2000.toShort(), mono[0])
        assertEquals(0.toShort(), mono[1])
    }

    @Test
    fun `ContentsJsonGenerator includes sound_file only for stickers with audio`() {
        val tempDir = createTempDirectory("audio_contents_test").toFile()
        try {
            val webp1 = File(tempDir, "s1.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val webp2 = File(tempDir, "s2.webp").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            val sound1 = File(tempDir, "sound_1.opus").apply { writeBytes(byteArrayOf(7, 8, 9)) }

            val mockUri = Mockito.mock(Uri::class.java)
            val itemWithAudio = PackStickerItem(
                id = "1",
                sourceUri = mockUri,
                processedSticker = ProcessedSticker(file = webp1, uri = mockUri, sizeBytes = 3L),
                emojis = listOf("😀"),
                soundFile = sound1,
                soundDurationMs = 2500L,
                soundSizeBytes = 3L
            )
            val itemWithoutAudio = PackStickerItem(
                id = "2",
                sourceUri = mockUri,
                processedSticker = ProcessedSticker(file = webp2, uri = mockUri, sizeBytes = 3L),
                emojis = listOf("😎")
            )
            val pack = StickerPack(
                identifier = "znk_pack_audio_test",
                name = "Audio Pack",
                stickers = listOf(itemWithAudio, itemWithoutAudio)
            )

            val json = ContentsJsonGenerator.generateContentsJson(pack)
            assertTrue(json.contains("\"sound_file\": \"sound_1.opus\""))
            assertEquals(1, Regex("\"sound_file\"").findAll(json).count())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun buildBox(type: String, payload: ByteArray): ByteArray {
        val size = 8 + payload.size
        val out = ByteArrayOutputStream(size)
        out.write((size shr 24) and 0xFF)
        out.write((size shr 16) and 0xFF)
        out.write((size shr 8) and 0xFF)
        out.write(size and 0xFF)
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(payload)
        return out.toByteArray()
    }
}
