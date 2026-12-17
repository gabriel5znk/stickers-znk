package com.stickerforge.app.domain

import com.stickerforge.app.model.VideoDurationMode
import com.stickerforge.app.model.VideoSpeedConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimatedWebpEncoderTest {

    @Test
    fun testAnimatedTargetDimensionsMatchWhatsAppSpecification() {
        assertEquals(512, AnimatedWebpEncoder.TARGET_SIZE_PX)
    }

    @Test
    fun testAnimatedMaxFileSizeCompliesWithWhatsApp500KBLimit() {
        assertEquals(500 * 1024, AnimatedWebpEncoder.MAX_ANIMATED_SIZE_BYTES)
        assertTrue(AnimatedWebpEncoder.MAX_ANIMATED_SIZE_BYTES <= 500 * 1024)
    }

    @Test
    fun testAnimatedMaxDurationIsStrictlyUnderWhatsAppTenSecondsRequirement() {
        assertTrue("La duracion maxima debe ser estrictamente menor a 10 segundos", AnimatedWebpEncoder.MAX_WHATSAPP_DURATION_MS < 10000L)
        assertEquals(9600L, AnimatedWebpEncoder.MAX_WHATSAPP_DURATION_MS)
    }

    @Test
    fun testExtractFramesFromAnimatedWebpRejectsInvalidOrNonWebpBytes() {
        org.junit.Assert.assertNull(AnimatedWebpEncoder.extractFramesFromAnimatedWebp(ByteArray(0)))
        org.junit.Assert.assertNull(AnimatedWebpEncoder.extractFramesFromAnimatedWebp(ByteArray(10)))
        val dummyBytes = "NOT_A_WEBP_FILE".toByteArray()
        org.junit.Assert.assertNull(AnimatedWebpEncoder.extractFramesFromAnimatedWebp(dummyBytes))
    }

    @Test
    fun testExtractFramesFromAnimatedWebpRejectsStaticWebp() {
        // Un archivo WebP estatico tiene RIFF...WEBP pero no tiene chunk VP8X animado ni ANMF
        val staticWebp = java.io.ByteArrayOutputStream()
        staticWebp.write("RIFF".toByteArray())
        staticWebp.write(byteArrayOf(20, 0, 0, 0)) // 20 bytes
        staticWebp.write("WEBP".toByteArray())
        staticWebp.write("VP8 ".toByteArray())
        staticWebp.write(byteArrayOf(4, 0, 0, 0)) // 4 bytes
        staticWebp.write(byteArrayOf(0, 0, 0, 0))
        val result = AnimatedWebpEncoder.extractFramesFromAnimatedWebp(staticWebp.toByteArray())
        org.junit.Assert.assertNull(result)
    }

    @Test
    fun testComputePlaybackPlanForSlowMoAndTruncatedDuration() {
        // 60 frames * 100ms = 6000ms source
        val slowPlan = AnimatedWebpEncoder.computePlaybackPlan(
            totalFrames = 60,
            baseFrameDurationMs = 100,
            speedConfig = VideoSpeedConfig(VideoDurationMode.CUSTOM_SPEED, speedMultiplier = 0.5f),
            packMaxDurationMs = 9600L
        )
        // A 0.5x en 9.6s toma hasta 4.8s de origen (48 frames) y los reproduce ~200ms/frame
        assertTrue(slowPlan.frameIndices.size in 40..50)
        assertTrue(slowPlan.frameDurationMs >= 180)
        assertTrue(slowPlan.frameIndices.size * slowPlan.frameDurationMs <= 9600)

        val shortPlan = AnimatedWebpEncoder.computePlaybackPlan(
            totalFrames = 60,
            baseFrameDurationMs = 100,
            speedConfig = VideoSpeedConfig(VideoDurationMode.TRUNCATE_AT_MAX, targetDurationMs = 3000L),
            packMaxDurationMs = 9600L
        )
        assertTrue(shortPlan.frameIndices.size <= 31)
        assertTrue(shortPlan.frameIndices.size * shortPlan.frameDurationMs <= 3000)
    }

    @Test
    fun testComputeExactFrameDurationsEliminatesFencepostAndTruncationDrift() {
        // 57 frames sampled across 5000ms (interval ~87.719ms, previously truncated to 86ms * 57 = 4902ms)
        val ptsUs = (0 until 57).map { i -> (i * 5_000_000L) / 57L }
        val durations = AnimatedWebpEncoder.computeExactFrameDurationsMs(
            framePtsUs = ptsUs,
            totalOutputDurationMs = 5000L,
            speedMultiplier = 1.0f
        )
        assertEquals(57, durations.size)
        assertEquals(5000L, durations.sumOf { it.toLong() })
        assertTrue(durations.all { it in 87..89 })

        // 70 frames over 9600ms (137.14ms per frame) must sum to 9600ms exactly
        val ptsLongUs = (0 until 70).map { i -> (i * 9_600_000L) / 70L }
        val longDurations = AnimatedWebpEncoder.computeExactFrameDurationsMs(
            framePtsUs = ptsLongUs,
            totalOutputDurationMs = 9600L,
            speedMultiplier = 1.0f
        )
        assertEquals(70, longDurations.size)
        assertEquals(9600L, longDurations.sumOf { it.toLong() })
    }

    @Test
    fun testMergeDecimatedFrameDurationsPreservesExactTotalDuration() {
        val original = List(60) { 100 } // 6000ms total
        val keptIndices = (0 until 40).map { k -> (k * 60f / 40f).toInt() }.distinct()
        val merged = AnimatedWebpEncoder.mergeDecimatedFrameDurations(original, keptIndices)
        assertEquals(keptIndices.size, merged.size)
        assertEquals(6000L, merged.sumOf { it.toLong() })
    }

    @Test
    fun testSyncAnimatedWebpDurationBytesLocksLoopPeriodAndAbsorbsPrimingInPlace() {
        // Build synthetic valid RIFF Animated WebP with 10 frames of 500ms each (= 5000ms)
        val originalBytes = buildSyntheticAnimatedWebp(List(10) { 500 })
        assertEquals(5000L, AnimatedWebpEncoder.readAnimatedWebpDurationMs(originalBytes))

        // Sync to 5062ms (AAC +36ms priming +26ms trailing padding)
        val syncedBytes = AnimatedWebpEncoder.syncAnimatedWebpDurationBytes(
            webpBytes = originalBytes,
            targetDurationMs = 5062L,
            leadingPrimingMs = 36L
        )
        assertTrue(syncedBytes != null)
        assertEquals(originalBytes.size, syncedBytes!!.size)
        assertEquals(5062L, AnimatedWebpEncoder.readAnimatedWebpDurationMs(syncedBytes))

        // Sync down to 4850ms
        val shrunkBytes = AnimatedWebpEncoder.syncAnimatedWebpDurationBytes(
            webpBytes = originalBytes,
            targetDurationMs = 4850L,
            leadingPrimingMs = 0L
        )
        assertTrue(shrunkBytes != null)
        assertEquals(originalBytes.size, shrunkBytes!!.size)
        assertEquals(4850L, AnimatedWebpEncoder.readAnimatedWebpDurationMs(shrunkBytes))
    }

    private fun buildSyntheticAnimatedWebp(frameDurationsMs: List<Int>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun writeU32LE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun writeU24LE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
        }
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeU32LE(0)
        out.write("WEBP".toByteArray(Charsets.US_ASCII))

        // VP8X
        out.write("VP8X".toByteArray(Charsets.US_ASCII))
        writeU32LE(10)
        out.write(0x12)
        out.write(byteArrayOf(0, 0, 0))
        writeU24LE(511)
        writeU24LE(511)

        // ANIM
        out.write("ANIM".toByteArray(Charsets.US_ASCII))
        writeU32LE(6)
        out.write(byteArrayOf(0, 0, 0, 0, 0, 0))

        // ANMF chunks with minimal dummy VP8 payload
        val dummyPayload = "VP8 ".toByteArray(Charsets.US_ASCII) + byteArrayOf(4, 0, 0, 0, 1, 2, 3, 4)
        for (dur in frameDurationsMs) {
            out.write("ANMF".toByteArray(Charsets.US_ASCII))
            writeU32LE(16 + dummyPayload.size)
            writeU24LE(0)
            writeU24LE(0)
            writeU24LE(511)
            writeU24LE(511)
            writeU24LE(dur)
            out.write(0x02)
            out.write(dummyPayload)
        }

        val bytes = out.toByteArray()
        val sizeMinus8 = bytes.size - 8
        bytes[4] = (sizeMinus8 and 0xFF).toByte()
        bytes[5] = ((sizeMinus8 shr 8) and 0xFF).toByte()
        bytes[6] = ((sizeMinus8 shr 16) and 0xFF).toByte()
        bytes[7] = ((sizeMinus8 shr 24) and 0xFF).toByte()
        return bytes
    }
}
