package com.stickerforge.app.domain

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.min
import kotlin.math.roundToInt

data class ProcessedStickerAudio(
    val file: File,
    val durationMs: Long,
    val sizeBytes: Long
)

class NoAudioTrackException(message: String = "No audio track found") : Exception(message)

/**
 * Motor nativo de procesamiento, recorte, codificacion y validacion de audio para stickers de WhatsApp.
 *
 * Estrategia de codecs:
 * - Android 10+ (API 29+): Opus en contenedor Ogg (.opus), mono, 32 kbps, 48 kHz.
 * - Android 8-9 (API 26-28) o fallback: AAC-LC en contenedor MP4 (.m4a), mono, 64 kbps, 44.1 kHz,
 *   con sanitizacion binaria para garantizar ausencia de atomo edit list (edts/elst).
 */
object StickerAudioProcessor {

    const val SOUNDS_DIR_NAME = "sticker_sounds"
    const val MAX_WHATSAPP_AUDIO_DURATION_MS = 9600L
    const val HARD_WHATSAPP_AUDIO_DURATION_MS = 10000L
    const val MAX_AUDIO_SIZE_BYTES = 256L * 1024L
    const val OPUS_BITRATE_BPS = 32_000
    const val AAC_BITRATE_BPS = 64_000
    const val TARGET_SAMPLE_RATE_OPUS = 48_000
    const val TARGET_SAMPLE_RATE_AAC = 44_100
    private const val OPUS_FRAME_SAMPLES_20MS = 960
    private const val CODEC_TIMEOUT_US = 10_000L

    fun getSoundsDir(context: Context): File {
        return File(context.filesDir, SOUNDS_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun isSupportedAudioFileName(fileName: String): Boolean {
        return fileName.endsWith(".opus", ignoreCase = true) ||
            fileName.endsWith(".m4a", ignoreCase = true)
    }

    fun deleteAudioFile(file: File?) {
        if (file == null) return
        try {
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun processAudioFromUri(
        context: Context,
        sourceUri: Uri,
        maxDurationMs: Long = MAX_WHATSAPP_AUDIO_DURATION_MS
    ): Result<ProcessedStickerAudio> = withContext(Dispatchers.Default) {
        val effectiveMaxMs = maxDurationMs.coerceIn(500L, MAX_WHATSAPP_AUDIO_DURATION_MS)
        val soundsDir = getSoundsDir(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(12)

        try {
            val decoded = decodeAudioTrackToMonoPcm(context, sourceUri, effectiveMaxMs)
                ?: return@withContext Result.failure(NoAudioTrackException())

            if (decoded.pcmSamples.isEmpty() || decoded.durationMs <= 0L) {
                return@withContext Result.failure(IllegalStateException("Audio track produced no samples"))
            }

            // Ruta principal (compatible con Android 8-16): AAC-LC en MP4 (.m4a) sin edit list (edts/elst).
            // Evita los problemas de granule positions del OggWriter de Android MediaMuxer.
            val m4aFile = File(soundsDir, "sound_$token.m4a")
            val resampledAac = resampleMonoPcm(decoded.pcmSamples, decoded.sampleRate, TARGET_SAMPLE_RATE_AAC)
            val aacOk = try {
                encodeMonoPcmToAacM4a(resampledAac, TARGET_SAMPLE_RATE_AAC, m4aFile)
            } catch (_: Exception) {
                deleteAudioFile(m4aFile)
                false
            }

            if (aacOk && m4aFile.exists() && m4aFile.length() > 0L) {
                // Sanitizar edit list (edts/elst) y normalizar marca ftyp a "M4A " para compatibilidad estricta con WhatsApp
                val rawBytes = m4aFile.readBytes()
                val withoutElst = if (containsMp4EditList(rawBytes)) {
                    neutralizeMp4EditList(rawBytes)
                } else {
                    rawBytes
                }
                val sanitizedBytes = normalizeM4aBrand(withoutElst)
                m4aFile.writeBytes(sanitizedBytes)

                val finalM4aBytes = m4aFile.readBytes()
                val hasElst = containsMp4EditList(finalM4aBytes)
                val isValidMp4 = isMp4(finalM4aBytes)
                val measuredDurationMs = readMediaDurationMs(m4aFile).takeIf { it > 0L }
                    ?: decoded.durationMs.coerceAtMost(effectiveMaxMs)
                val issues = if (!isValidMp4) {
                    listOf("Invalid MP4/M4A header")
                } else {
                    validateAudioMetadata(m4aFile.name, m4aFile.length(), measuredDurationMs, hasEditList = hasElst)
                }
                if (issues.isEmpty()) {
                    return@withContext Result.success(
                        ProcessedStickerAudio(
                            file = m4aFile,
                            durationMs = measuredDurationMs,
                            sizeBytes = m4aFile.length()
                        )
                    )
                }
                deleteAudioFile(m4aFile)
            } else {
                deleteAudioFile(m4aFile)
            }

            // Fallback en Android 10+ (API 29+): Opus/Ogg (.opus)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val opusFile = File(soundsDir, "sound_$token.opus")
                val opusOk = try {
                    val resampled = resampleMonoPcm(decoded.pcmSamples, decoded.sampleRate, TARGET_SAMPLE_RATE_OPUS)
                    encodeMonoPcmToOpusOgg(resampled, TARGET_SAMPLE_RATE_OPUS, opusFile)
                } catch (_: Exception) {
                    deleteAudioFile(opusFile)
                    false
                }

                if (opusOk && opusFile.exists() && opusFile.length() in 1L..MAX_AUDIO_SIZE_BYTES) {
                    val opusBytes = opusFile.readBytes()
                    val oggValid = isOggOpus(opusBytes)
                    val oggDurationMs = if (oggValid) oggOpusDurationMs(opusBytes) else -1L
                    val issues = if (oggValid && oggDurationMs in 1L..HARD_WHATSAPP_AUDIO_DURATION_MS) {
                        validateAudioMetadata(opusFile.name, opusFile.length(), oggDurationMs, hasEditList = false)
                    } else {
                        listOf("Invalid Ogg Opus container or duration ($oggDurationMs ms)")
                    }
                    if (issues.isEmpty()) {
                        return@withContext Result.success(
                            ProcessedStickerAudio(
                                file = opusFile,
                                durationMs = oggDurationMs,
                                sizeBytes = opusFile.length()
                            )
                        )
                    }
                    deleteAudioFile(opusFile)
                } else {
                    deleteAudioFile(opusFile)
                }
            }

            Result.failure(IllegalStateException("Failed to encode sticker audio"))
        } catch (e: NoAudioTrackException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class DecodedMonoPcm(
        val pcmSamples: ShortArray,
        val sampleRate: Int,
        val durationMs: Long
    )

    private fun decodeAudioTrackToMonoPcm(
        context: Context,
        sourceUri: Uri,
        maxDurationMs: Long
    ): DecodedMonoPcm? {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, sourceUri, null)
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) {
                return null
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44_100
            }
            var channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                1
            }

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val maxDurationUs = maxDurationMs * 1000L
            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var totalMonoSamples = 0

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIndex >= 0) {
                        val inBuffer = decoder.getInputBuffer(inIndex)!!
                        val sampleSize = extractor.readSampleData(inBuffer, 0)
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleSize < 0 || sampleTimeUs > maxDurationUs + 500_000L) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, sampleSize, sampleTimeUs, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIndex = decoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = decoder.outputFormat
                        if (outFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIndex >= 0 -> {
                        val outBuffer = decoder.getOutputBuffer(outIndex)
                        if (outBuffer != null && bufferInfo.size > 0) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuffer.get(chunk)

                            val monoChunk = downmixPcm16ToMono(chunk, channelCount)
                            val currentMaxMonoSamples = ((sampleRate.toLong() * maxDurationMs) / 1000L).toInt().coerceAtLeast(1)
                            val remainingSamples = currentMaxMonoSamples - totalMonoSamples
                            val samplesToWrite = min(monoChunk.size, remainingSamples.coerceAtLeast(0))
                            if (samplesToWrite > 0) {
                                val bytesToWrite = ByteArray(samplesToWrite * 2)
                                val bb = ByteBuffer.wrap(bytesToWrite).order(ByteOrder.LITTLE_ENDIAN)
                                for (i in 0 until samplesToWrite) {
                                    bb.putShort(monoChunk[i])
                                }
                                pcmOut.write(bytesToWrite)
                                totalMonoSamples += samplesToWrite
                            }
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        val currentMaxMonoSamples = ((sampleRate.toLong() * maxDurationMs) / 1000L).toInt().coerceAtLeast(1)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                            totalMonoSamples >= currentMaxMonoSamples
                        ) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawMonoBytes = pcmOut.toByteArray()
            val sampleCount = rawMonoBytes.size / 2
            val samples = ShortArray(sampleCount)
            ByteBuffer.wrap(rawMonoBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
            val durationMs = if (sampleRate > 0) (sampleCount * 1000L) / sampleRate else 0L
            return DecodedMonoPcm(samples, sampleRate, durationMs)
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun encodeMonoPcmToOpusOgg(
        monoSamples: ShortArray,
        sampleRate: Int,
        outputFile: File
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, OPUS_BITRATE_BPS)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        return encodeMonoPcmWithMediaMuxer(
            monoSamples = monoSamples,
            sampleRate = sampleRate,
            mimeType = MediaFormat.MIMETYPE_AUDIO_OPUS,
            format = format,
            muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG,
            outputFile = outputFile,
            chunkSamples = OPUS_FRAME_SAMPLES_20MS
        )
    }

    private fun encodeMonoPcmToAacM4a(
        monoSamples: ShortArray,
        sampleRate: Int,
        outputFile: File
    ): Boolean {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AAC_BITRATE_BPS)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        return encodeMonoPcmWithMediaMuxer(
            monoSamples = monoSamples,
            sampleRate = sampleRate,
            mimeType = MediaFormat.MIMETYPE_AUDIO_AAC,
            format = format,
            muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
            outputFile = outputFile
        )
    }

    private fun encodeMonoPcmWithMediaMuxer(
        monoSamples: ShortArray,
        sampleRate: Int,
        mimeType: String,
        format: MediaFormat,
        muxerFormat: Int,
        outputFile: File,
        chunkSamples: Int = 1024
    ): Boolean {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            encoder = MediaCodec.createEncoderByType(mimeType)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            muxer = MediaMuxer(outputFile.absolutePath, muxerFormat)
            var trackIndex = -1

            val totalSamples = monoSamples.size
            var sampleOffset = 0
            var inputDone = false
            var outputDone = false
            val bufferInfo = MediaCodec.BufferInfo()

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = encoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIndex >= 0) {
                        val inBuffer = encoder.getInputBuffer(inIndex)!!
                        inBuffer.clear()
                        if (sampleOffset >= totalSamples) {
                            val ptsUs = (sampleOffset * 1_000_000L) / sampleRate
                            encoder.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxSamplesForBuffer = inBuffer.capacity() / 2
                            val count = min(min(chunkSamples, maxSamplesForBuffer), totalSamples - sampleOffset)
                            val ptsUs = (sampleOffset * 1_000_000L) / sampleRate
                            val bb = inBuffer.order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until count) {
                                bb.putShort(monoSamples[sampleOffset + i])
                            }
                            encoder.queueInputBuffer(inIndex, 0, count * 2, ptsUs, 0)
                            sampleOffset += count
                        }
                    }
                }

                val outIndex = encoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIndex >= 0 -> {
                        val outBuffer = encoder.getOutputBuffer(outIndex)
                        if (outBuffer != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                            muxerStarted && trackIndex >= 0
                        ) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, outBuffer, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            return muxerStarted
        } finally {
            try { encoder?.stop() } catch (_: Exception) {}
            try { encoder?.release() } catch (_: Exception) {}
            try {
                if (muxerStarted) muxer?.stop()
            } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    /**
     * Convierte PCM 16-bit little-endian de N canales a mono promediando canales.
     */
    fun downmixPcm16ToMono(pcmBytes: ByteArray, channelCount: Int): ShortArray {
        val channels = channelCount.coerceAtLeast(1)
        val totalShorts = pcmBytes.size / 2
        val frameCount = totalShorts / channels
        if (frameCount <= 0) return ShortArray(0)

        val bb = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        val mono = ShortArray(frameCount)
        if (channels == 1) {
            bb.asShortBuffer().get(mono, 0, frameCount)
            return mono
        }
        for (f in 0 until frameCount) {
            var sum = 0
            for (c in 0 until channels) {
                sum += bb.short.toInt()
            }
            mono[f] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return mono
    }

    /**
     * Remuestreo lineal de PCM 16-bit mono de [srcRate] a [dstRate].
     */
    fun resampleMonoPcm(samples: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (samples.isEmpty() || srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) {
            return samples
        }
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = ((samples.size.toDouble() * dstRate.toDouble()) / srcRate.toDouble()).roundToInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        val lastIdx = samples.size - 1
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, lastIdx)
            val idx1 = (idx0 + 1).coerceAtMost(lastIdx)
            val frac = srcPos - idx0
            val interpolated = samples[idx0] * (1.0 - frac) + samples[idx1] * frac
            out[i] = interpolated.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /**
     * Valida la firma oficial Ogg/Opus exigida por WhatsApp: "OggS" en offset 0 y "OpusHead" en offset 28.
     */
    fun isOggOpus(bytes: ByteArray): Boolean {
        return bytes.size >= 47 && startsWithAscii(bytes, 0, "OggS") && startsWithAscii(bytes, 28, "OpusHead")
    }

    /**
     * Calcula la duracion exacta de un archivo Ogg/Opus usando el mismo algoritmo que WhatsApp:
     * granulePosition de la ultima pagina Ogg menos preSkip de OpusHead, a 48 kHz.
     */
    fun oggOpusDurationMs(bytes: ByteArray): Long {
        if (!isOggOpus(bytes)) return -1L
        val preSkip = (bytes[38].toInt() and 0xFF) or ((bytes[39].toInt() and 0xFF) shl 8)
        for (i in (bytes.size - 27) downTo 0) {
            if (startsWithAscii(bytes, i, "OggS")) {
                var granulePosition = 0L
                for (b in 7 downTo 0) {
                    granulePosition = (granulePosition shl 8) or (bytes[i + 6 + b].toLong() and 0xFFL)
                }
                if (granulePosition <= preSkip) return -1L
                return ((granulePosition - preSkip) * 1000L) / TARGET_SAMPLE_RATE_OPUS
            }
        }
        return -1L
    }

    /**
     * Valida la firma oficial MP4/M4A exigida por WhatsApp ("ftyp" en offset 4).
     */
    fun isMp4(bytes: ByteArray): Boolean {
        return bytes.size >= 12 && startsWithAscii(bytes, 4, "ftyp")
    }

    private fun readMediaDurationMs(file: File): Long {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
        } catch (_: Exception) {
            -1L
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun startsWithAscii(bytes: ByteArray, offset: Int, ascii: String): Boolean {
        if (bytes.size < offset + ascii.length) return false
        for (i in ascii.indices) {
            if (bytes[offset + i] != ascii[i].code.toByte()) return false
        }
        return true
    }

    /**
     * Normaliza la marca principal del atomo 'ftyp' a "M4A " in-place para que WhatsApp reconozca
     * el contenedor generado por Android MediaMuxer (que escribe "mp42") como audio M4A valido.
     */
    fun normalizeM4aBrand(mp4Bytes: ByteArray): ByteArray {
        if (!isMp4(mp4Bytes) || mp4Bytes.size < 16) return mp4Bytes
        val copy = mp4Bytes.copyOf()
        val m4aTag = byteArrayOf('M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte())
        m4aTag.copyInto(copy, destinationOffset = 8)
        // Si existe una marca compatible "mp42" dentro de ftyp, reemplazarla tambien por "M4A "
        val ftypSize = readUint32(copy, 0).toInt().coerceAtMost(copy.size)
        var offset = 16
        while (offset + 4 <= ftypSize) {
            if (startsWithAscii(copy, offset, "mp42")) {
                m4aTag.copyInto(copy, destinationOffset = offset)
            }
            offset += 4
        }
        return copy
    }

    /**
     * Detecta si un archivo MP4/M4A contiene un atomo 'edts' o 'elst' (edit list),
     * replicando la validacion oficial de WhatsApp (StickerPackValidator.mp4HasEditList).
     */
    fun containsMp4EditList(mp4Bytes: ByteArray): Boolean {
        return findBoxOffset(mp4Bytes, 0, mp4Bytes.size, "edts") >= 0 ||
            findBoxOffset(mp4Bytes, 0, mp4Bytes.size, "elst") >= 0
    }

    /**
     * Neutraliza cualquier caja 'edts' en un archivo MP4/M4A reemplazando su tipo por 'free' in-place.
     * Al conservar exactamente el mismo tamano de caja, no desplaza offsets stco/co64.
     */
    fun neutralizeMp4EditList(mp4Bytes: ByteArray): ByteArray {
        val copy = mp4Bytes.copyOf()
        neutralizeEdtsBoxes(copy, 0, copy.size)
        return copy
    }

    private val CONTAINER_BOXES = setOf("moov", "trak", "edts", "mdia", "minf", "stbl")

    private fun findBoxOffset(data: ByteArray, start: Int, end: Int, targetType: String): Int {
        var offset = start
        while (offset + 8 <= end) {
            val size = readUint32(data, offset).toInt()
            if (size < 8 || offset + size > end) break
            val type = String(data, offset + 4, 4, Charsets.US_ASCII)
            if (type == targetType) return offset
            if (type in CONTAINER_BOXES) {
                val nested = findBoxOffset(data, offset + 8, offset + size, targetType)
                if (nested >= 0) return nested
            }
            offset += size
        }
        return -1
    }

    private fun neutralizeEdtsBoxes(data: ByteArray, start: Int, end: Int) {
        var offset = start
        while (offset + 8 <= end) {
            val size = readUint32(data, offset).toInt()
            if (size < 8 || offset + size > end) break
            val type = String(data, offset + 4, 4, Charsets.US_ASCII)
            if (type == "edts") {
                data[offset + 4] = 'f'.code.toByte()
                data[offset + 5] = 'r'.code.toByte()
                data[offset + 6] = 'e'.code.toByte()
                data[offset + 7] = 'e'.code.toByte()
            } else if (type in CONTAINER_BOXES) {
                neutralizeEdtsBoxes(data, offset + 8, offset + size)
            }
            offset += size
        }
    }

    private fun readUint32(data: ByteArray, offset: Int): Long {
        return ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
    }

    /**
     * Valida los metadatos y restricciones tecnicas de WhatsApp para un archivo de audio de sticker.
     */
    fun validateAudioMetadata(
        fileName: String,
        sizeBytes: Long,
        durationMs: Long,
        hasEditList: Boolean
    ): List<String> {
        val issues = mutableListOf<String>()
        if (!isSupportedAudioFileName(fileName)) {
            issues.add("Unsupported audio format: $fileName (expected .opus or .m4a)")
        }
        if (sizeBytes <= 0L) {
            issues.add("Audio file is empty")
        } else if (sizeBytes > MAX_AUDIO_SIZE_BYTES) {
            issues.add("Audio file exceeds max size (${sizeBytes / 1024} KB > ${MAX_AUDIO_SIZE_BYTES / 1024} KB)")
        }
        if (durationMs <= 0L) {
            issues.add("Audio duration must be > 0 ms")
        } else if (durationMs > HARD_WHATSAPP_AUDIO_DURATION_MS) {
            issues.add("Audio duration exceeds 10s limit ($durationMs ms)")
        }
        if (fileName.endsWith(".m4a", ignoreCase = true) && hasEditList) {
            issues.add("M4A audio contains forbidden MP4 edit list (elst)")
        }
        return issues
    }
}
