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
    val sizeBytes: Long,
    val primingDelayMs: Long = 0L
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
    private const val AAC_FRAME_SAMPLES = 1024
    private const val MAX_ENCODED_DURATION_MS = 9800L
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
        maxDurationMs: Long = MAX_WHATSAPP_AUDIO_DURATION_MS,
        videoStartPtsUs: Long = 0L,
        speedMultiplier: Float = 1.0f,
        padToTargetDuration: Boolean = false
    ): Result<ProcessedStickerAudio> = withContext(Dispatchers.Default) {
        val effectiveSpeed = speedMultiplier.coerceIn(0.5f, 3.0f)
        val effectiveMaxMs = maxDurationMs.coerceIn(500L, MAX_WHATSAPP_AUDIO_DURATION_MS)
        val sourceMaxMs = kotlin.math.round(effectiveMaxMs * effectiveSpeed.toDouble()).toLong().coerceAtLeast(500L)
        val soundsDir = getSoundsDir(context)
        val token = UUID.randomUUID().toString().replace("-", "").take(12)

        try {
            val decoded = decodeAudioTrackToMonoPcm(context, sourceUri, sourceMaxMs, videoStartPtsUs)
                ?: return@withContext Result.failure(NoAudioTrackException())

            if (decoded.pcmSamples.isEmpty() || decoded.durationMs <= 0L) {
                return@withContext Result.failure(IllegalStateException("Audio track produced no samples"))
            }

            // Ruta principal (compatible con Android 8-16): AAC-LC en MP4 (.m4a) sin edit list (edts/elst).
            // Evita los problemas de granule positions del OggWriter de Android MediaMuxer.
            val m4aFile = File(soundsDir, "sound_$token.m4a")
            val effectiveSrcRate = if (kotlin.math.abs(effectiveSpeed - 1.0f) > 0.01f) {
                kotlin.math.round(decoded.sampleRate * effectiveSpeed.toDouble()).toInt().coerceAtLeast(1000)
            } else {
                decoded.sampleRate
            }
            val resampledRaw = resampleMonoPcm(decoded.pcmSamples, effectiveSrcRate, TARGET_SAMPLE_RATE_AAC)
            val targetAacSamples = ((TARGET_SAMPLE_RATE_AAC.toLong() * effectiveMaxMs) / 1000L).toInt().coerceAtLeast(AAC_FRAME_SAMPLES)
            val preparedAac = padOrTrimMonoPcm(resampledRaw, targetAacSamples, padIfShorter = padToTargetDuration)
            val aacEncode = try {
                encodeMonoPcmToAacM4a(preparedAac, TARGET_SAMPLE_RATE_AAC, m4aFile)
            } catch (_: Exception) {
                deleteAudioFile(m4aFile)
                EncodeResult(false, 0)
            }

            if (aacEncode.success && aacEncode.writtenFrames > 0 && m4aFile.exists() && m4aFile.length() > 0L) {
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
                // Duracion exacta decodificada por ExoPlayer/MediaPlayer al reproducir en bucle sin edts/elst:
                // exactamente writtenFrames * 1024 muestras a 44100 Hz.
                val exactDecodedDurationMs = kotlin.math.round(
                    (aacEncode.writtenFrames.toDouble() * AAC_FRAME_SAMPLES * 1000.0) / TARGET_SAMPLE_RATE_AAC.toDouble()
                ).toLong()
                val containerDurationMs = readMp4TrackDurationMs(finalM4aBytes)
                val measuredDurationMs = exactDecodedDurationMs.takeIf { it > 0L }
                    ?: containerDurationMs.takeIf { it > 0L }
                    ?: readMediaDurationMs(m4aFile).takeIf { it > 0L }
                    ?: decoded.durationMs.coerceAtMost(effectiveMaxMs)

                val rawInputFrames = (preparedAac.size + AAC_FRAME_SAMPLES - 1) / AAC_FRAME_SAMPLES
                val extraPrimingFrames = (aacEncode.writtenFrames - rawInputFrames).coerceAtLeast(0)
                val primingDelayMs = ((extraPrimingFrames.toLong() * AAC_FRAME_SAMPLES * 1000L) / TARGET_SAMPLE_RATE_AAC)
                    .coerceIn(0L, 60L)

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
                            sizeBytes = m4aFile.length(),
                            primingDelayMs = primingDelayMs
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
                    val resampled = resampleMonoPcm(decoded.pcmSamples, effectiveSrcRate, TARGET_SAMPLE_RATE_OPUS)
                    val targetOpusSamples = ((TARGET_SAMPLE_RATE_OPUS.toLong() * effectiveMaxMs) / 1000L).toInt().coerceAtLeast(OPUS_FRAME_SAMPLES_20MS)
                    val preparedOpus = padOrTrimMonoPcm(resampled, targetOpusSamples, padIfShorter = padToTargetDuration)
                    encodeMonoPcmToOpusOgg(preparedOpus, TARGET_SAMPLE_RATE_OPUS, opusFile).success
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

    private data class EncodeResult(
        val success: Boolean,
        val writtenFrames: Int
    )

    private fun decodeAudioTrackToMonoPcm(
        context: Context,
        sourceUri: Uri,
        maxDurationMs: Long,
        videoStartPtsUs: Long = 0L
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
            var firstInputSampleTimeUs = -1L
            var alignmentResolved = false
            var leadingSamplesToSkip = 0

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIndex >= 0) {
                        val inBuffer = decoder.getInputBuffer(inIndex)!!
                        val sampleSize = extractor.readSampleData(inBuffer, 0)
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleSize >= 0 && firstInputSampleTimeUs < 0L) {
                            firstInputSampleTimeUs = sampleTimeUs
                        }
                        val relativeInputUs = if (firstInputSampleTimeUs >= 0L) {
                            (sampleTimeUs - firstInputSampleTimeUs).coerceAtLeast(0L)
                        } else {
                            0L
                        }
                        if (sampleSize < 0 || relativeInputUs > maxDurationUs + 600_000L) {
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

                            // Alinear el instante t=0 del audio con el PTS del primer cuadro de video mostrado
                            if (!alignmentResolved) {
                                alignmentResolved = true
                                val outPtsUs = bufferInfo.presentationTimeUs
                                val deltaPtsUs = outPtsUs - videoStartPtsUs
                                if (kotlin.math.abs(deltaPtsUs) <= 1_000_000L) {
                                    if (deltaPtsUs < -2_000L) {
                                        // Audio comienza antes del video (o muestras de priming negativas): descartar exceso inicial
                                        leadingSamplesToSkip = (((-deltaPtsUs) * sampleRate.toLong()) / 1_000_000L).toInt()
                                    } else if (deltaPtsUs > 2_000L) {
                                        // Audio comienza ligeramente despues del primer cuadro de video: anteponer silencio exacto
                                        val leadSilenceSamples = ((deltaPtsUs.coerceAtMost(500_000L) * sampleRate.toLong()) / 1_000_000L)
                                            .toInt()
                                            .coerceAtMost(currentMaxMonoSamples)
                                        if (leadSilenceSamples > 0) {
                                            pcmOut.write(ByteArray(leadSilenceSamples * 2))
                                            totalMonoSamples += leadSilenceSamples
                                        }
                                    }
                                }
                            }

                            var startOffset = 0
                            if (leadingSamplesToSkip > 0) {
                                val skipNow = min(leadingSamplesToSkip, monoChunk.size)
                                startOffset = skipNow
                                leadingSamplesToSkip -= skipNow
                            }

                            val availableInChunk = monoChunk.size - startOffset
                            val remainingSamples = currentMaxMonoSamples - totalMonoSamples
                            val samplesToWrite = min(availableInChunk, remainingSamples.coerceAtLeast(0))
                            if (samplesToWrite > 0) {
                                val bytesToWrite = ByteArray(samplesToWrite * 2)
                                val bb = ByteBuffer.wrap(bytesToWrite).order(ByteOrder.LITTLE_ENDIAN)
                                for (i in 0 until samplesToWrite) {
                                    bb.putShort(monoChunk[startOffset + i])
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
    ): EncodeResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return EncodeResult(false, 0)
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
    ): EncodeResult {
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
            outputFile = outputFile,
            chunkSamples = AAC_FRAME_SAMPLES
        )
    }

    private fun encodeMonoPcmWithMediaMuxer(
        monoSamples: ShortArray,
        sampleRate: Int,
        mimeType: String,
        format: MediaFormat,
        muxerFormat: Int,
        outputFile: File,
        chunkSamples: Int = AAC_FRAME_SAMPLES
    ): EncodeResult {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var writtenFrames = 0
        try {
            encoder = MediaCodec.createEncoderByType(mimeType)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            muxer = MediaMuxer(outputFile.absolutePath, muxerFormat)
            var trackIndex = -1

            val totalSamples = monoSamples.size
            val maxAllowedFrames = ((MAX_ENCODED_DURATION_MS * sampleRate.toLong()) / (1000L * chunkSamples.toLong())).toInt().coerceAtLeast(1)
            var sampleOffset = 0
            var inputDone = false
            var outputDone = false
            val bufferInfo = MediaCodec.BufferInfo()
            val writeInfo = MediaCodec.BufferInfo()

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = encoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIndex >= 0) {
                        val inBuffer = encoder.getInputBuffer(inIndex)!!
                        inBuffer.clear()
                        if (sampleOffset >= totalSamples) {
                            val ptsUs = (sampleOffset.toLong() * 1_000_000L) / sampleRate
                            encoder.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val maxSamplesForBuffer = inBuffer.capacity() / 2
                            val count = min(min(chunkSamples, maxSamplesForBuffer), totalSamples - sampleOffset)
                            val ptsUs = (sampleOffset.toLong() * 1_000_000L) / sampleRate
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
                            muxerStarted && trackIndex >= 0 &&
                            writtenFrames < maxAllowedFrames
                        ) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                            val cleanPtsUs = (writtenFrames.toLong() * chunkSamples.toLong() * 1_000_000L) / sampleRate
                            writeInfo.set(
                                bufferInfo.offset,
                                bufferInfo.size,
                                cleanPtsUs,
                                bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                            )
                            muxer.writeSampleData(trackIndex, outBuffer, writeInfo)
                            writtenFrames++
                        }
                        encoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
                            writtenFrames >= maxAllowedFrames
                        ) {
                            outputDone = true
                        }
                    }
                }
            }
            return EncodeResult(muxerStarted && writtenFrames > 0, writtenFrames)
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
     * Ajusta el arreglo PCM mono a exactamente [targetSamples] muestras:
     * recorta si excede, o rellena con silencio al final si [padIfShorter] es true
     * para que el audio complete exactamente el periodo del bucle del WebP animado.
     */
    fun padOrTrimMonoPcm(samples: ShortArray, targetSamples: Int, padIfShorter: Boolean): ShortArray {
        val safeTarget = targetSamples.coerceAtLeast(1)
        return when {
            samples.size > safeTarget -> samples.copyOf(safeTarget)
            padIfShorter && samples.size < safeTarget -> samples.copyOf(safeTarget)
            else -> samples
        }
    }

    /**
     * Lee la duracion exacta del track de audio en milisegundos desde el atomo 'mdhd' de un MP4/M4A.
     * Retorna -1L si no encuentra un atomo 'mdhd' valido.
     */
    fun readMp4TrackDurationMs(mp4Bytes: ByteArray): Long {
        val mdhdOffset = findBoxOffset(mp4Bytes, 0, mp4Bytes.size, "mdhd")
        if (mdhdOffset < 0 || mdhdOffset + 12 > mp4Bytes.size) return -1L
        val boxSize = readUint32(mp4Bytes, mdhdOffset).toInt()
        if (boxSize < 24 || mdhdOffset + boxSize > mp4Bytes.size) return -1L
        val version = mp4Bytes[mdhdOffset + 8].toInt() and 0xFF
        return when (version) {
            0 -> {
                if (boxSize < 32) return -1L
                val timescale = readUint32(mp4Bytes, mdhdOffset + 20)
                val duration = readUint32(mp4Bytes, mdhdOffset + 24)
                if (timescale <= 0L) -1L else kotlin.math.round((duration.toDouble() * 1000.0) / timescale.toDouble()).toLong()
            }
            1 -> {
                if (boxSize < 44) return -1L
                val timescale = readUint32(mp4Bytes, mdhdOffset + 28)
                val durationHi = readUint32(mp4Bytes, mdhdOffset + 32)
                val durationLo = readUint32(mp4Bytes, mdhdOffset + 36)
                val duration = (durationHi shl 32) or durationLo
                if (timescale <= 0L) -1L else kotlin.math.round((duration.toDouble() * 1000.0) / timescale.toDouble()).toLong()
            }
            else -> -1L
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
