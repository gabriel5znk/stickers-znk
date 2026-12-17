package com.stickerforge.app.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.Image
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.stickerforge.app.model.CropParameters
import com.stickerforge.app.model.VideoDurationMode
import com.stickerforge.app.model.VideoSpeedConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object AnimatedWebpEncoder {

    const val TARGET_SIZE_PX = 512
    const val MAX_ANIMATED_SIZE_BYTES = 500 * 1024 // 500 KB (WhatsApp spec)
    private const val SAFETY_MARGIN_BYTES = 485 * 1024 // 485 KB para garantizar aceptacion estricta
    const val MAX_WHATSAPP_DURATION_MS = 9600L // WhatsApp spec: estrictamente < 10 segundos
    const val MAX_STICKER_FRAMES = 70 // Limite optimo y limite maximo de fotogramas bajo 485 KB con alta fidelidad
    private const val DEFAULT_FPS = 15

    data class AnimationFrames(
        val frames: List<Bitmap>,
        val frameDurationMs: Int,
        val frameDurationsMs: List<Int> = List(frames.size) { frameDurationMs },
        val firstVideoPtsUs: Long = 0L
    )

    /**
     * Calcula duraciones exactas por fotograma (en ms) usando redondeo acumulativo (Bresenham)
     * para que cada cuadro aparezca en su timestamp exacto del video original y la suma total
     * coincida al milisegundo con [totalOutputDurationMs], evitando deriva por truncamiento entero.
     */
    fun computeExactFrameDurationsMs(
        framePtsUs: List<Long>,
        totalOutputDurationMs: Long,
        speedMultiplier: Float = 1.0f,
        minFrameMs: Int = 20
    ): List<Int> {
        val count = framePtsUs.size
        if (count <= 0) return emptyList()
        val safeSpeed = speedMultiplier.coerceIn(0.25f, 4.0f).toDouble()
        val safeMinMs = minFrameMs.coerceAtLeast(10)
        val safeTotalMs = totalOutputDurationMs.coerceAtLeast((count * safeMinMs).toLong())
        if (count == 1) return listOf(safeTotalMs.toInt())

        val firstPtsUs = framePtsUs.first()
        val targetStartsMs = LongArray(count) { idx ->
            val relUs = (framePtsUs[idx] - firstPtsUs).coerceAtLeast(0L)
            kotlin.math.round(relUs / (1000.0 * safeSpeed)).toLong()
        }

        val result = IntArray(count)
        var cumulativeMs = 0L
        for (i in 0 until count) {
            val desiredEndMs = if (i < count - 1) targetStartsMs[i + 1] else safeTotalMs
            val minRemainingMs = (count - 1 - i) * safeMinMs.toLong()
            val maxAllowedEndMs = safeTotalMs - minRemainingMs
            val clampedEndMs = if (i == count - 1) {
                safeTotalMs
            } else {
                desiredEndMs.coerceIn(cumulativeMs + safeMinMs, maxAllowedEndMs)
            }
            result[i] = (clampedEndMs - cumulativeMs).toInt().coerceAtLeast(safeMinMs)
            cumulativeMs = clampedEndMs
        }
        return result.toList()
    }

    /**
     * Calcula duraciones uniformes con redondeo acumulativo cuya suma exacta es [totalDurationMs].
     */
    fun distributeUniformDurationsMs(
        frameCount: Int,
        totalDurationMs: Long,
        minFrameMs: Int = 20
    ): List<Int> {
        if (frameCount <= 0) return emptyList()
        val safeMinMs = minFrameMs.coerceAtLeast(10)
        val safeTotalMs = totalDurationMs.coerceAtLeast((frameCount * safeMinMs).toLong())
        val result = IntArray(frameCount)
        var cumulativeMs = 0L
        for (i in 0 until frameCount) {
            val desiredEndMs = if (i == frameCount - 1) {
                safeTotalMs
            } else {
                kotlin.math.round(((i + 1).toDouble() * safeTotalMs) / frameCount.toDouble()).toLong()
            }
            val minRemainingMs = (frameCount - 1 - i) * safeMinMs.toLong()
            val clampedEndMs = if (i == frameCount - 1) {
                safeTotalMs
            } else {
                desiredEndMs.coerceIn(cumulativeMs + safeMinMs, safeTotalMs - minRemainingMs)
            }
            result[i] = (clampedEndMs - cumulativeMs).toInt().coerceAtLeast(safeMinMs)
            cumulativeMs = clampedEndMs
        }
        return result.toList()
    }

    /**
     * Al diezmar fotogramas (Etapa 3), fusiona las duraciones de los cuadros omitidos en el cuadro
     * retenido anterior para conservar intacta la velocidad real 1.0x y la duracion total exacta.
     */
    fun mergeDecimatedFrameDurations(
        originalDurationsMs: List<Int>,
        keptIndices: List<Int>
    ): List<Int> {
        if (originalDurationsMs.isEmpty() || keptIndices.isEmpty()) return emptyList()
        val sortedUnique = keptIndices.filter { it in originalDurationsMs.indices }.distinct().sorted()
        if (sortedUnique.isEmpty()) return emptyList()

        val merged = mutableListOf<Int>()
        for (k in sortedUnique.indices) {
            val startIdx = if (k == 0) 0 else sortedUnique[k]
            val endExclusive = if (k + 1 < sortedUnique.size) sortedUnique[k + 1] else originalDurationsMs.size
            var sum = 0
            for (i in startIdx until endExclusive) {
                sum += originalDurationsMs[i].coerceAtLeast(10)
            }
            merged.add(sum.coerceAtLeast(10))
        }
        return merged
    }

    data class PlaybackPlan(
        val frameIndices: List<Int>,
        val frameDurationMs: Int
    )

    /**
     * Calcula que fotogramas y con que cadencia deben reproducirse o codificarse
     * segun la configuracion de velocidad (0.5x-3.0x) y el tope de duracion del paquete.
     */
    fun computePlaybackPlan(
        totalFrames: Int,
        baseFrameDurationMs: Int,
        speedConfig: VideoSpeedConfig,
        packMaxDurationMs: Long = MAX_WHATSAPP_DURATION_MS
    ): PlaybackPlan {
        if (totalFrames <= 0) return PlaybackPlan(emptyList(), 66)
        val safeBaseDurMs = baseFrameDurationMs.coerceAtLeast(10)
        val totalSourceMs = totalFrames * safeBaseDurMs.toLong()
        val maxOutputMs = speedConfig.effectiveMaxOutputMs(packMaxDurationMs)
        val effectiveSpeed = speedConfig.calculateEffectiveMultiplier(totalSourceMs, packMaxDurationMs)
        val rawFrameDurMs = (safeBaseDurMs / effectiveSpeed).toInt().coerceIn(30, 220)

        val indices = if (speedConfig.mode == VideoDurationMode.FIT_FULL_VIDEO) {
            val targetTotalOutMs = (totalSourceMs / effectiveSpeed).toLong().coerceIn(300L, maxOutputMs)
            val maxFramesForBudget = (targetTotalOutMs / rawFrameDurMs.coerceAtLeast(1)).toInt()
                .coerceIn(minOf(2, totalFrames), minOf(totalFrames, MAX_STICKER_FRAMES))
            if (maxFramesForBudget < totalFrames) {
                val step = totalFrames.toFloat() / maxFramesForBudget
                (0 until maxFramesForBudget).map { k ->
                    (k * step).toInt().coerceIn(0, totalFrames - 1)
                }.distinct()
            } else {
                (0 until totalFrames).toList()
            }
        } else {
            val maxSourceMs = (maxOutputMs * effectiveSpeed).toLong()
            val sourceUsedMs = minOf(totalSourceMs, maxSourceMs).coerceAtLeast(300L)
            val keepCount = (sourceUsedMs.toFloat() / safeBaseDurMs).toInt()
                .coerceIn(minOf(2, totalFrames), totalFrames)
            val targetTotalOutMs = (sourceUsedMs / effectiveSpeed).toLong().coerceIn(300L, maxOutputMs)
            val maxFramesForBudget = (targetTotalOutMs / rawFrameDurMs.coerceAtLeast(1)).toInt()
                .coerceIn(minOf(2, keepCount), minOf(keepCount, MAX_STICKER_FRAMES))
            if (maxFramesForBudget < keepCount) {
                val step = keepCount.toFloat() / maxFramesForBudget
                (0 until maxFramesForBudget).map { k ->
                    (k * step).toInt().coerceIn(0, keepCount - 1)
                }.distinct()
            } else {
                (0 until keepCount).toList()
            }
        }

        val usedSourceMs = (indices.size * safeBaseDurMs).toLong()
        val finalTotalOutMs = if (speedConfig.mode == VideoDurationMode.FIT_FULL_VIDEO) {
            (totalSourceMs / effectiveSpeed).toLong().coerceIn(300L, maxOutputMs)
        } else {
            (usedSourceMs / effectiveSpeed).toLong().coerceIn(300L, maxOutputMs)
        }
        val finalFrameDur = (finalTotalOutMs / indices.size.coerceAtLeast(1)).toInt().coerceIn(30, 220)
        return PlaybackPlan(indices, finalFrameDur)
    }

    /**
     * Extrae fotogramas de un video o GIF animado y genera un archivo WebP animado oficial de 512x512 px (<500 KB, <10s).
     * Mantiene una cadencia fluida de 15 FPS a velocidad real (1.0x).
     */
    fun processAnimatedMedia(
        context: Context,
        sourceUri: Uri,
        outputFile: File,
        cropParams: CropParameters = CropParameters(),
        speedConfig: VideoSpeedConfig = VideoSpeedConfig(),
        packMaxDurationMs: Long = MAX_WHATSAPP_DURATION_MS
    ): Boolean {
        val maxOutputMs = speedConfig.effectiveMaxOutputMs(packMaxDurationMs)
        DiagnosticLogger.log("WebpEncoder", "processAnimatedMedia iniciado para $sourceUri (mode=${speedConfig.mode}, speed=${speedConfig.speedMultiplier}, maxOutputMs=$maxOutputMs)")
        val animationData = extractFramesWithTiming(context, sourceUri, speedConfig, packMaxDurationMs)
        val frames = animationData.frames
        DiagnosticLogger.log("WebpEncoder", "extractFramesWithTiming retorno ${frames.size} cuadros (duracionPorCuadro=${animationData.frameDurationMs}ms)")
        if (frames.isEmpty()) {
            DiagnosticLogger.logError("WebpEncoder", "No se obtuvieron fotogramas de la fuente: $sourceUri")
            return false
        }

        return try {
            val initialDurations = if (animationData.frameDurationsMs.size == frames.size) {
                animationData.frameDurationsMs
            } else {
                List(frames.size) { animationData.frameDurationMs.coerceAtLeast(20) }
            }

            // 1. Ajustar cada fotograma a 512x512 transparente usando el renderizador compartido (soporta crop X/Y, escala, rotacion y offset)
            val processedBitmaps = frames.map { rawBitmap ->
                val canvasBitmap = StickerProcessor.renderFrameToStickerCanvas(rawBitmap, cropParams)
                rawBitmap.recycle()
                canvasBitmap
            }

            DiagnosticLogger.log("WebpEncoder", "Codificando ${processedBitmaps.size} cuadros a Animated WebP (duracionTotal=${initialDurations.sum()}ms)...")

            // 2. Comprimir fotogramas en WebP animado garantizando duracion exacta <= maxOutputMs y tamano < 485 KB
            val extraBitmapsToRecycle = mutableListOf<Bitmap>()
            var currentFrames = processedBitmaps
            var currentDurations = initialDurations.let { durs ->
                val sumMs = durs.sumOf { it.toLong() }
                if (sumMs > maxOutputMs && durs.isNotEmpty()) {
                    scaleDurationsToTarget(durs, maxOutputMs)
                } else {
                    durs.map { it.coerceAtLeast(20) }
                }
            }
            var quality = 70
            var webpBytes = encodeToAnimatedWebp(currentFrames, currentDurations, quality)

            // Etapa 1: Reduccion progresiva de calidad manteniendo el 100% de los fotogramas y tiempos exactos
            while (webpBytes.size > SAFETY_MARGIN_BYTES && quality > 16) {
                quality -= 6
                webpBytes = encodeToAnimatedWebp(currentFrames, currentDurations, quality)
            }

            // Etapa 2: Solo si NO hay recorte explicito del usuario, aplicar reescalado adaptativo (0.85x, luego 0.72x)
            // manteniendo 512x512 transparente, 100% de fotogramas y tiempos exactos para preservar sincronia A/V
            if (!cropParams.hasAnyTransformOrCrop && webpBytes.size > SAFETY_MARGIN_BYTES && currentFrames.size >= 2) {
                for (scaleFactor in listOf(0.85f, 0.72f)) {
                    if (webpBytes.size <= SAFETY_MARGIN_BYTES) break
                    val targetScaledSize = (TARGET_SIZE_PX * scaleFactor).toInt()
                    val offset = ((TARGET_SIZE_PX - targetScaledSize) / 2f)
                    val scaledBitmaps = processedBitmaps.map { bmp ->
                        val scaled = Bitmap.createScaledBitmap(bmp, targetScaledSize, targetScaledSize, true)
                        val padded = Bitmap.createBitmap(TARGET_SIZE_PX, TARGET_SIZE_PX, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(padded)
                        canvas.drawBitmap(scaled, offset, offset, Paint(Paint.FILTER_BITMAP_FLAG))
                        scaled.recycle()
                        padded
                    }
                    extraBitmapsToRecycle.addAll(scaledBitmaps)
                    quality = 50
                    var candidateBytes = encodeToAnimatedWebp(scaledBitmaps, currentDurations, quality)
                    while (candidateBytes.size > SAFETY_MARGIN_BYTES && quality > 14) {
                        quality -= 6
                        candidateBytes = encodeToAnimatedWebp(scaledBitmaps, currentDurations, quality)
                    }
                    if (candidateBytes.isNotEmpty() && candidateBytes.size < webpBytes.size) {
                        webpBytes = candidateBytes
                        currentFrames = scaledBitmaps
                    }
                }
            }

            // Etapa 3: Si aun supera 485 KB en videos con ruido masivo, diezmar cuadros FUSIONANDO duraciones
            // para preservar exactamente la velocidad 1.0x y la sincronia con el audio (sin acelerar el video)
            if (webpBytes.size > SAFETY_MARGIN_BYTES && currentFrames.size > 20) {
                val baseFrames = currentFrames
                val baseDurations = currentDurations
                val frameSteps = listOf(
                    (baseFrames.size * 0.78).toInt(),
                    (baseFrames.size * 0.65).toInt(),
                    (baseFrames.size * 0.52).toInt()
                )

                for (targetCount in frameSteps) {
                    if (webpBytes.size <= SAFETY_MARGIN_BYTES || targetCount < 14) break
                    val step = baseFrames.size.toFloat() / targetCount
                    val keptIndices = (0 until targetCount).map { k ->
                        (k * step).toInt().coerceIn(0, baseFrames.size - 1)
                    }.distinct()
                    val candidateDurations = mergeDecimatedFrameDurations(baseDurations, keptIndices)
                    if (candidateDurations.maxOrNull()?.let { it > 220 } == true) {
                        continue
                    }
                    val candidateFrames = keptIndices.map { baseFrames[it] }
                    quality = 45
                    var candidateBytes = encodeToAnimatedWebp(candidateFrames, candidateDurations, quality)
                    while (candidateBytes.size > SAFETY_MARGIN_BYTES && quality > 12) {
                        quality -= 5
                        candidateBytes = encodeToAnimatedWebp(candidateFrames, candidateDurations, quality)
                    }
                    if (candidateBytes.isNotEmpty() && candidateBytes.size < webpBytes.size) {
                        webpBytes = candidateBytes
                        currentFrames = candidateFrames
                        currentDurations = candidateDurations
                        if (candidateBytes.size <= SAFETY_MARGIN_BYTES) break
                    }
                }
            }

            // Etapa 4: Guarda final estricta (<485 KB) recortando desde el final (prefijo exacto a velocidad 1.0x)
            // para garantizar sincronia perfecta con el audio sin acelerar la reproduccion
            while (webpBytes.size > SAFETY_MARGIN_BYTES && currentFrames.size > 12) {
                val newCount = (currentFrames.size * 0.80).toInt().coerceAtLeast(10)
                val candidateFrames = currentFrames.take(newCount)
                val candidateDurations = currentDurations.take(newCount)
                val candidateBytes = encodeToAnimatedWebp(candidateFrames, candidateDurations, 12)
                if (candidateBytes.isNotEmpty() && candidateBytes.size < webpBytes.size) {
                    webpBytes = candidateBytes
                    currentFrames = candidateFrames
                    currentDurations = candidateDurations
                } else {
                    break
                }
            }

            // Liberar todos los bitmaps procesados y generados
            processedBitmaps.forEach { it.recycle() }
            extraBitmapsToRecycle.forEach { if (!it.isRecycled) it.recycle() }

            val finalTotalDurationMs = currentDurations.sumOf { it.toLong() }
            DiagnosticLogger.log("WebpEncoder", "encodeToAnimatedWebp resultado: ${webpBytes.size} bytes (calidad=$quality, cuadros=${currentFrames.size}, duracionTotal=${finalTotalDurationMs}ms)")
            if (webpBytes.isEmpty()) {
                DiagnosticLogger.logError("WebpEncoder", "encodeToAnimatedWebp devolvio 0 bytes!")
                return false
            }

            FileOutputStream(outputFile).use { fos ->
                fos.write(webpBytes)
                fos.flush()
            }
            DiagnosticLogger.log("WebpEncoder", "Archivo de salida escrito con exito: ${outputFile.name}, size=${outputFile.length()} bytes")
            true
        } catch (e: Exception) {
            DiagnosticLogger.logError("WebpEncoder", "Excepcion en processAnimatedMedia: ${e.message}", e)
            false
        }
    }

    /**
     * Extrae fotogramas equidistantes distribuidos por toda la duracion del video o GIF (hasta 9.6s).
     * Calcula la duracion exacta por cuadro para mantener la velocidad real 1.0x sin cortes prematuros.
     */
    @Suppress("DEPRECATION")
    fun extractFramesWithTiming(
        context: Context,
        uri: Uri,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig(),
        packMaxDurationMs: Long = MAX_WHATSAPP_DURATION_MS
    ): AnimationFrames {
        val frames = mutableListOf<Bitmap>()
        val mimeType = context.contentResolver.getType(uri)?.lowercase() ?: ""
        val maxOutputMs = speedConfig.effectiveMaxOutputMs(packMaxDurationMs)

        val localFile = if (uri.scheme == "file" && uri.path != null) {
            java.io.File(uri.path!!)
        } else null

        // 0. Detectar si el contenido es un archivo WebP animado (e.g. al recortar, rotar o editar stickers animados)
        val webpBytes = try {
            if (localFile != null && localFile.exists()) {
                localFile.readBytes()
            } else {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
        } catch (e: Exception) { null }

        if (webpBytes != null && webpBytes.size >= 12) {
            val isRiffWebp = webpBytes[0] == 'R'.code.toByte() && webpBytes[1] == 'I'.code.toByte() &&
                    webpBytes[2] == 'F'.code.toByte() && webpBytes[3] == 'F'.code.toByte() &&
                    webpBytes[8] == 'W'.code.toByte() && webpBytes[9] == 'E'.code.toByte() &&
                    webpBytes[10] == 'B'.code.toByte() && webpBytes[11] == 'P'.code.toByte()
            if (isRiffWebp) {
                val animatedWebpResult = extractFramesFromAnimatedWebp(webpBytes)
                if (animatedWebpResult != null && animatedWebpResult.frames.isNotEmpty()) {
                    val plan = computePlaybackPlan(
                        totalFrames = animatedWebpResult.frames.size,
                        baseFrameDurationMs = animatedWebpResult.frameDurationMs,
                        speedConfig = speedConfig,
                        packMaxDurationMs = packMaxDurationMs
                    )
                    val keepSet = plan.frameIndices.toSet()
                    animatedWebpResult.frames.forEachIndexed { idx, bmp ->
                        if (idx !in keepSet) bmp.recycle()
                    }
                    val selectedFrames = plan.frameIndices.map { animatedWebpResult.frames[it] }
                    val targetTotalMs = if (speedConfig.mode == VideoDurationMode.TRUNCATE_AT_MAX &&
                        kotlin.math.abs(speedConfig.speedMultiplier - 1.0f) < 0.01f &&
                        speedConfig.targetDurationMs == null &&
                        plan.frameIndices.size == animatedWebpResult.frames.size &&
                        animatedWebpResult.frameDurationsMs.size == selectedFrames.size
                    ) {
                        // Preservar duraciones exactas originales al recortar sin cambiar velocidad
                        val exactDurations = animatedWebpResult.frameDurationsMs
                        DiagnosticLogger.log("WebpEncoder", "extractFramesWithTiming decodifico ${selectedFrames.size} cuadros desde Animated WebP preservando duraciones exactas (total=${exactDurations.sum()}ms)")
                        return AnimationFrames(selectedFrames, plan.frameDurationMs, exactDurations)
                    } else {
                        val origTotalMs = animatedWebpResult.frameDurationsMs.sumOf { it.toLong() }
                        val effSpeed = speedConfig.calculateEffectiveMultiplier(origTotalMs, packMaxDurationMs)
                        val desiredOutMs = if (speedConfig.mode == VideoDurationMode.FIT_FULL_VIDEO) {
                            kotlin.math.round(origTotalMs / effSpeed.toDouble()).toLong().coerceIn(300L, maxOutputMs)
                        } else {
                            val selectedOrigMs = plan.frameIndices.sumOf { animatedWebpResult.frameDurationsMs.getOrElse(it) { animatedWebpResult.frameDurationMs }.toLong() }
                            kotlin.math.round(selectedOrigMs / effSpeed.toDouble()).toLong().coerceIn(300L, maxOutputMs)
                        }
                        desiredOutMs
                    }
                    val distributed = distributeUniformDurationsMs(selectedFrames.size, targetTotalMs)
                    DiagnosticLogger.log("WebpEncoder", "extractFramesWithTiming decodifico ${selectedFrames.size} cuadros desde Animated WebP a ${plan.frameDurationMs}ms/frame (total=${distributed.sum()}ms, maxOutputMs=$maxOutputMs)")
                    return AnimationFrames(selectedFrames, plan.frameDurationMs, distributed)
                }
            }
        }

        if (localFile != null && localFile.exists()) {
            TwitterMediaResolver.normalizeMp4Brands(localFile)
            TikTokMediaResolver.normalizeMp4Brands(localFile)
            InstagramMediaResolver.normalizeMp4Brands(localFile)
            YouTubeMediaResolver.normalizeMp4Brands(localFile)
        }

        // Detectar si el contenido es un GIF (por mime, extension o cabecera de bytes)
        var isGif = mimeType == "image/gif" ||
                uri.toString().contains(".gif", ignoreCase = true) ||
                (uri.path?.contains(".gif", ignoreCase = true) == true)

        if (localFile != null && localFile.exists() && localFile.length() >= 3) {
            try {
                java.io.FileInputStream(localFile).use { fis ->
                    val header = ByteArray(3)
                    if (fis.read(header) == 3 && header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte()) {
                        isGif = true
                    }
                }
            } catch (ignored: Exception) {}
        }

        // 1. Si es un archivo GIF animado, extraer los fotogramas con android.graphics.Movie
        if (isGif) {
            try {
                val stream = if (localFile != null && localFile.exists()) {
                    java.io.FileInputStream(localFile)
                } else {
                    context.contentResolver.openInputStream(uri)
                }
                stream?.use { inStream ->
                    val movie = android.graphics.Movie.decodeStream(inStream)
                    if (movie != null && movie.duration() > 0) {
                        val totalDurationMs = movie.duration().toLong()
                        val effectiveSpeed = speedConfig.calculateEffectiveMultiplier(totalDurationMs, packMaxDurationMs)
                        val maxSourceDurationMs = (maxOutputMs * effectiveSpeed).toLong()
                        val sourceDurationMs = minOf(totalDurationMs, maxSourceDurationMs).coerceAtLeast(300L)
                        val effectiveOutputDurationMs = (sourceDurationMs / effectiveSpeed).toLong().coerceIn(300L, maxOutputMs)

                        val targetFps = when {
                            effectiveOutputDurationMs <= 2500L -> 15.0
                            effectiveOutputDurationMs <= 4500L -> 13.5
                            effectiveOutputDurationMs <= 6500L -> 11.5
                            else -> 8.5
                        }
                        val idealFrameCount = ((effectiveOutputDurationMs * targetFps) / 1000.0).toInt()
                        val frameCount = idealFrameCount.coerceIn(16, MAX_STICKER_FRAMES)
                        val frameDurationMs = (effectiveOutputDurationMs / frameCount).toInt().coerceAtLeast(30)

                        val width = movie.width().coerceAtLeast(1)
                        val height = movie.height().coerceAtLeast(1)
                        val stepMs = sourceDurationMs.toFloat() / frameCount

                        for (i in 0 until frameCount) {
                            val timeMs = (i * stepMs).toInt()
                            movie.setTime(timeMs)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bitmap)
                            movie.draw(canvas, 0f, 0f)
                            frames.add(bitmap)
                        }
                        if (frames.isNotEmpty()) {
                            val exactDurations = distributeUniformDurationsMs(frames.size, effectiveOutputDurationMs)
                            return AnimationFrames(frames, frameDurationMs, exactDurations)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // 2. Si es video (MP4, WebM, etc.), prioridad 1: Decodificacion secuencial nativa por hardware con MediaCodec
        // MediaCodec decodifica correctamente cuadros B y P sin congelarse en keyframes distantes (crucial para videos de TikTok y Twitter)
        val codecResult = extractFramesViaMediaCodec(context, uri, localFile, speedConfig, packMaxDurationMs)
        if (codecResult != null && codecResult.frames.isNotEmpty()) {
            DiagnosticLogger.log("WebpEncoder", "extractFramesWithTiming decodifico ${codecResult.frames.size} cuadros via MediaCodec a ${codecResult.frameDurationMs}ms/frame")
            return codecResult
        }

        // 3. Fallback: Si MediaCodec falla o no encuentra pistas, intentar con MediaMetadataRetriever
        if (frames.isEmpty()) {
            DiagnosticLogger.log("WebpEncoder", "Intentando fallback con MediaMetadataRetriever...")
            val retrieverPair = createInitializedRetriever(context, uri, localFile)
            if (retrieverPair != null) {
                val retriever = retrieverPair.first
                val closeable = retrieverPair.second
                try {
                    val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    val countStr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
                    } else null
                    val videoWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val videoHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)

                    DiagnosticLogger.log(
                        "WebpEncoder",
                        "Retriever metadata: dur=$durationStr, frameCount=$countStr, w=$videoWidth, h=$videoHeight, mime=$mime"
                    )

                    val parsedDuration = durationStr?.toLongOrNull() ?: 0L
                    val totalDurationMs = if (parsedDuration > 0L) parsedDuration else maxOutputMs
                    val effectiveSpeed = speedConfig.calculateEffectiveMultiplier(totalDurationMs, packMaxDurationMs)
                    val maxSourceDurationMs = (maxOutputMs * effectiveSpeed).toLong()
                    val sourceClipDurationMs = minOf(totalDurationMs, maxSourceDurationMs).coerceAtLeast(400L)
                    val effectiveDurationMs = (sourceClipDurationMs / effectiveSpeed).toLong().coerceIn(300L, maxOutputMs)

                    val targetFps = when {
                        effectiveDurationMs <= 2500L -> 15.0
                        effectiveDurationMs <= 4500L -> 13.5
                        effectiveDurationMs <= 6500L -> 11.5
                        else -> 8.5
                    }
                    val idealFrameCount = ((effectiveDurationMs * targetFps) / 1000.0).toInt()
                    val frameCount = idealFrameCount.coerceIn(16, MAX_STICKER_FRAMES)
                    val frameDurationMs = (effectiveDurationMs / frameCount).toInt().coerceAtLeast(30)
                    val canUseScaled = videoWidth >= TARGET_SIZE_PX && videoHeight >= TARGET_SIZE_PX

                    // Estrategia A: Si API >= 28 y el video reporta METADATA_KEY_VIDEO_FRAME_COUNT, extraer por indice directo
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        try {
                            val totalVideoFrames = countStr?.toIntOrNull() ?: 0
                            if (totalVideoFrames > 0) {
                                val clipFramesCount = ((totalVideoFrames.toFloat() * sourceClipDurationMs) / totalDurationMs).toInt().coerceAtLeast(1)
                                val desiredFrames = frameCount.coerceAtMost(clipFramesCount)
                                val step = clipFramesCount.toFloat() / desiredFrames
                                for (k in 0 until desiredFrames) {
                                    val idx = (k * step).toInt().coerceIn(0, clipFramesCount - 1)
                                    val f = try {
                                        retriever.getFrameAtIndex(idx)
                                    } catch (e: Exception) {
                                        null
                                    }
                                    if (f != null) {
                                        frames.add(f)
                                    }
                                }
                                DiagnosticLogger.log("WebpEncoder", "Estrategia A (getFrameAtIndex): se obtuvieron ${frames.size}/$desiredFrames cuadros")
                            }
                        } catch (e: Exception) {
                            DiagnosticLogger.logError("WebpEncoder", "getFrameAtIndex fallo: ${e.message}", e)
                        }
                    }

                    // Estrategia B: Si getFrameAtIndex no extrajo fotogramas, extraer por timestamp
                    if (frames.isEmpty()) {
                        val stepUs = (sourceClipDurationMs * 1000L) / frameCount
                        DiagnosticLogger.log("WebpEncoder", "Iniciando Estrategia B (timestamp): framesObjetivo=$frameCount, stepUs=$stepUs")

                        for (i in 0 until frameCount) {
                            val timeUs = i * stepUs
                            val frame = try {
                                if (canUseScaled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                    retriever.getScaledFrameAtTime(
                                        timeUs,
                                        MediaMetadataRetriever.OPTION_CLOSEST,
                                        TARGET_SIZE_PX,
                                        TARGET_SIZE_PX
                                    )
                                } else null
                            } catch (e: Exception) {
                                null
                            } ?: try {
                                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                            } catch (e: Exception) {
                                null
                            } ?: try {
                                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            } catch (e: Exception) {
                                null
                            } ?: try {
                                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_PREVIOUS_SYNC)
                            } catch (e: Exception) {
                                null
                            } ?: try {
                                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_NEXT_SYNC)
                            } catch (e: Exception) {
                                null
                            } ?: try {
                                retriever.getFrameAtTime(timeUs)
                            } catch (e: Exception) {
                                null
                            }

                            if (frame != null) {
                                frames.add(frame)
                            }
                        }
                        DiagnosticLogger.log("WebpEncoder", "Estrategia B (timestamp): se obtuvieron ${frames.size}/$frameCount cuadros")
                    }

                    // Estrategia C: Fallback para recuperar al menos un cuadro representativo si frames sigue vacio
                    if (frames.isEmpty()) {
                        DiagnosticLogger.log("WebpEncoder", "Frames sigue vacio, probando Estrategia C (frame representativo)...")
                        val fallbackFrame = try {
                            retriever.frameAtTime
                        } catch (e: Exception) {
                            null
                        } ?: try {
                            retriever.getFrameAtTime(0L)
                        } catch (e: Exception) {
                            null
                        } ?: try {
                            retriever.getFrameAtTime(100_000L)
                        } catch (e: Exception) {
                            null
                        } ?: try {
                            retriever.getFrameAtTime(500_000L)
                        } catch (e: Exception) {
                            null
                        }

                        if (fallbackFrame != null) {
                            frames.add(fallbackFrame)
                            val copy = fallbackFrame.copy(Bitmap.Config.ARGB_8888, true)
                            if (copy != null) {
                                frames.add(copy)
                            }
                            DiagnosticLogger.log("WebpEncoder", "Estrategia C logro recuperar 1 cuadro representativo duplicado")
                        } else {
                            DiagnosticLogger.logError("WebpEncoder", "Estrategia C no pudo obtener ni un solo cuadro de MediaMetadataRetriever")
                        }
                    }

                    if (frames.size == 1) {
                        val copy = frames[0].copy(Bitmap.Config.ARGB_8888, true)
                        if (copy != null) {
                            frames.add(copy)
                        }
                    }

                    if (frames.isNotEmpty()) {
                        val exactDurations = distributeUniformDurationsMs(frames.size, effectiveDurationMs)
                        DiagnosticLogger.log("WebpEncoder", "MediaMetadataRetriever finalizo con exito: ${frames.size} cuadros (total=${exactDurations.sum()}ms)")
                        return AnimationFrames(frames, frameDurationMs, exactDurations)
                    }
                } catch (e: Exception) {
                    DiagnosticLogger.logError("WebpEncoder", "Excepcion durante lectura de MediaMetadataRetriever: ${e.message}", e)
                } finally {
                    try {
                        closeable?.close()
                    } catch (ignored: Exception) {}
                    try {
                        retriever.release()
                    } catch (ignored: Exception) {}
                }
            } else {
                DiagnosticLogger.logError("WebpEncoder", "createInitializedRetriever devolvio null para $uri (localFile=${localFile?.absolutePath})")
            }
        }

        // 4. Fallback si no se obtuvieron cuadros (ej. imagen estatica cargada en pack animado)
        if (frames.isEmpty()) {
            val fallback = StickerProcessor.loadSampledBitmap(context, uri, TARGET_SIZE_PX)
            if (fallback != null) {
                frames.add(fallback)
                val copy = fallback.copy(Bitmap.Config.ARGB_8888, true)
                if (copy != null) {
                    frames.add(copy)
                }
                return AnimationFrames(frames, 500)
            }
        }

        return AnimationFrames(frames, 1000 / DEFAULT_FPS)
    }

    /**
     * Mantiene compatibilidad con llamadas existentes devolviendo la lista simple de cuadros.
     */
    @Suppress("UNUSED_PARAMETER")
    fun extractFrames(
        context: Context,
        uri: Uri,
        maxFrames: Int = 36,
        fps: Int = 12
    ): List<Bitmap> {
        return extractFramesWithTiming(context, uri).frames.take(maxFrames)
    }

    /**
     * Muxea una lista de Bitmaps en un archivo Animated WebP estandar compatible con WhatsApp
     * usando una duracion fija por fotograma.
     */
    fun encodeToAnimatedWebp(
        bitmaps: List<Bitmap>,
        frameDurationMs: Int,
        quality: Int = 75
    ): ByteArray {
        return encodeToAnimatedWebp(bitmaps, List(bitmaps.size) { frameDurationMs }, quality)
    }

    /**
     * Muxea una lista de Bitmaps en un archivo Animated WebP estandar compatible con WhatsApp
     * respetando la duracion individual (en ms) de cada chunk ANMF para sincronia precisa A/V.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun encodeToAnimatedWebp(
        bitmaps: List<Bitmap>,
        frameDurationsMs: List<Int>,
        quality: Int = 75
    ): ByteArray {
        if (bitmaps.isEmpty()) return ByteArray(0)

        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        // 1. Comprimir cada bitmap en paralelo con corrutinas acotadas al CPU
        val maxParallelism = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
        val dispatcher = Dispatchers.Default.limitedParallelism(maxParallelism)

        val encodedFrames = runBlocking(dispatcher) {
            bitmaps.mapIndexed { idx, bitmap ->
                val durMs = frameDurationsMs.getOrElse(idx) {
                    frameDurationsMs.lastOrNull() ?: 66
                }.coerceAtLeast(10)
                async {
                    val baos = ByteArrayOutputStream()
                    bitmap.compress(format, quality, baos)
                    var singleWebp = baos.toByteArray()
                    var subchunks = extractPayloadSubchunks(singleWebp)
                    if (subchunks.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val fallbackBaos = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, fallbackBaos)
                        singleWebp = fallbackBaos.toByteArray()
                        subchunks = extractPayloadSubchunks(singleWebp)
                    }
                    Pair(subchunks, durMs)
                }
            }.awaitAll().filter { it.first.isNotEmpty() }
        }

        if (encodedFrames.isEmpty()) return ByteArray(0)

        // 2. Construir contenedor RIFF WebP Animado
        val output = ByteArrayOutputStream()

        // Placeholder para cabecera RIFF (12 bytes: 'RIFF', 4 bytes tamano, 'WEBP')
        output.write(byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte()))
        output.write(byteArrayOf(0, 0, 0, 0)) // Tamano se calculara al final
        output.write(byteArrayOf('W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte()))

        // Chunk VP8X (Extended WebP con flag de animacion 0x02 y alpha 0x10)
        output.write(byteArrayOf('V'.code.toByte(), 'P'.code.toByte(), '8'.code.toByte(), 'X'.code.toByte()))
        writeUInt32LE(output, 10) // Longitud de datos de VP8X
        output.write(0x12) // Flags: Animation (0x02) | Alpha (0x10)
        output.write(0x00) // Reserved
        output.write(0x00) // Reserved
        output.write(0x00) // Reserved
        writeUInt24LE(output, TARGET_SIZE_PX - 1) // Canvas width - 1 (511)
        writeUInt24LE(output, TARGET_SIZE_PX - 1) // Canvas height - 1 (511)

        // Chunk ANIM (Configuracion global de animacion: fondo transparente, loop infinito)
        output.write(byteArrayOf('A'.code.toByte(), 'N'.code.toByte(), 'I'.code.toByte(), 'M'.code.toByte()))
        writeUInt32LE(output, 6) // Longitud de datos de ANIM
        output.write(byteArrayOf(0, 0, 0, 0)) // Background color RGBA transparente (0)
        writeUInt16LE(output, 0) // Loop count = 0 (loop infinito para WhatsApp)

        // Chunks ANMF (Un chunk por cada fotograma)
        for ((subchunkData, durMs) in encodedFrames) {
            output.write(byteArrayOf('A'.code.toByte(), 'N'.code.toByte(), 'M'.code.toByte(), 'F'.code.toByte()))

            val anmfDataLength = 16 + subchunkData.size
            writeUInt32LE(output, anmfDataLength)

            writeUInt24LE(output, 0) // Frame X offset (0)
            writeUInt24LE(output, 0) // Frame Y offset (0)
            writeUInt24LE(output, TARGET_SIZE_PX - 1) // Frame Width - 1 (511)
            writeUInt24LE(output, TARGET_SIZE_PX - 1) // Frame Height - 1 (511)
            writeUInt24LE(output, durMs.coerceAtLeast(10)) // Duracion exacta en ms
            output.write(0x02) // Flags: blend method (alpha blend = 0, dispose = no dispose)

            output.write(subchunkData)

            // Padding si la longitud es impar
            if (anmfDataLength % 2 != 0) {
                output.write(0x00)
            }
        }

        val resultBytes = output.toByteArray()

        // Actualizar el tamano total del archivo en la cabecera RIFF (posicion 4..7 = fileSize - 8)
        val totalSizeMinus8 = resultBytes.size - 8
        val sizeBuffer = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        sizeBuffer.putInt(totalSizeMinus8)
        System.arraycopy(sizeBuffer.array(), 0, resultBytes, 4, 4)

        return resultBytes
    }

    /**
     * Genera los bytes de un archivo WebP animado 100% transparente (512x512 px, <500 KB, <10s)
     * con 2 fotogramas para cumplir estrictamente con los requisitos de WhatsApp para packs animados.
     */
    fun createTransparentAnimatedWebp(
        frameCount: Int = 2,
        frameDurationMs: Int = 500
    ): ByteArray {
        val bitmaps = mutableListOf<Bitmap>()
        try {
            for (i in 0 until frameCount.coerceAtLeast(2)) {
                val bmp = Bitmap.createBitmap(TARGET_SIZE_PX, TARGET_SIZE_PX, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.TRANSPARENT)
                bitmaps.add(bmp)
            }
            return encodeToAnimatedWebp(bitmaps, frameDurationMs, quality = 100)
        } finally {
            bitmaps.forEach {
                if (!it.isRecycled) it.recycle()
            }
        }
    }

    /**
     * Extrae los subchunks de imagen (ALPH, VP8, VP8L) de un archivo WebP simple ignorando cabeceras RIFF y VP8X globales.
     */
    private fun extractPayloadSubchunks(webpBytes: ByteArray): ByteArray {
        if (webpBytes.size < 12) return ByteArray(0)

        // Verificar 'RIFF' y 'WEBP'
        val isRiff = webpBytes[0] == 'R'.code.toByte() && webpBytes[1] == 'I'.code.toByte() &&
                webpBytes[2] == 'F'.code.toByte() && webpBytes[3] == 'F'.code.toByte()
        val isWebp = webpBytes[8] == 'W'.code.toByte() && webpBytes[9] == 'E'.code.toByte() &&
                webpBytes[10] == 'B'.code.toByte() && webpBytes[11] == 'P'.code.toByte()

        if (!isRiff || !isWebp) return ByteArray(0)

        val out = ByteArrayOutputStream()
        var offset = 12

        while (offset + 8 <= webpBytes.size) {
            val chunkHeader = String(webpBytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(webpBytes, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            val totalChunkSize = 8 + chunkSize + (if (chunkSize % 2 != 0) 1 else 0)

            if (offset + totalChunkSize > webpBytes.size) break

            // Solo incluir chunks validos de imagen dentro de ANMF (ALPH, VP8, VP8L)
            if (chunkHeader == "ALPH" || chunkHeader == "VP8 " || chunkHeader == "VP8L") {
                out.write(webpBytes, offset, totalChunkSize)
            }

            offset += totalChunkSize
        }

        return out.toByteArray()
    }

    private fun writeUInt16LE(stream: ByteArrayOutputStream, value: Int) {
        stream.write(value and 0xFF)
        stream.write((value shr 8) and 0xFF)
    }

    private fun writeUInt24LE(stream: ByteArrayOutputStream, value: Int) {
        stream.write(value and 0xFF)
        stream.write((value shr 8) and 0xFF)
        stream.write((value shr 16) and 0xFF)
    }

    private fun writeUInt32LE(stream: ByteArrayOutputStream, value: Int) {
        stream.write(value and 0xFF)
        stream.write((value shr 8) and 0xFF)
        stream.write((value shr 16) and 0xFF)
        stream.write((value shr 24) and 0xFF)
    }

    private fun readUInt24LE(bytes: ByteArray, offset: Int): Int {
        if (offset + 3 > bytes.size) return 0
        return (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16)
    }

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Int {
        if (offset + 4 > bytes.size) return 0
        return (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    /**
     * Lee la duracion total exacta en milisegundos de un WebP animado sumando los campos de duracion
     * (24-bit little-endian) de cada chunk ANMF. Retorna 0L si no es un WebP animado valido.
     */
    fun readAnimatedWebpDurationMs(webpFile: File): Long {
        if (!webpFile.exists() || webpFile.length() < 12L) return 0L
        return try {
            readAnimatedWebpDurationMs(webpFile.readBytes())
        } catch (_: Exception) {
            0L
        }
    }

    fun readAnimatedWebpDurationMs(bytes: ByteArray): Long {
        if (bytes.size < 12 ||
            String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(bytes, 8, 4, Charsets.US_ASCII) != "WEBP"
        ) {
            return 0L
        }
        var totalMs = 0L
        var offset = 12
        while (offset + 8 <= bytes.size) {
            val fourCc = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = readUInt32LE(bytes, offset + 4)
            if (chunkSize < 0) break
            val paddedSize = chunkSize + (chunkSize and 1)
            if (fourCc == "ANMF" && offset + 8 + 16 <= bytes.size) {
                val dOffset = offset + 8 + 12
                val frameDurationMs = (bytes[dOffset].toInt() and 0xFF) or
                    ((bytes[dOffset + 1].toInt() and 0xFF) shl 8) or
                    ((bytes[dOffset + 2].toInt() and 0xFF) shl 16)
                totalMs += frameDurationMs.toLong()
            }
            val next = offset + 8 + paddedSize
            if (next <= offset || next > bytes.size) break
            offset = next
        }
        return totalMs
    }

    private fun scaleDurationsToTarget(durations: List<Int>, targetTotalMs: Long): List<Int> {
        val count = durations.size
        if (count == 0) return emptyList()
        val currentTotalMs = durations.sumOf { it.toLong().coerceAtLeast(10L) }
        val safeTarget = targetTotalMs.coerceAtLeast(count * 10L)
        if (currentTotalMs == safeTarget) return durations.map { it.coerceAtLeast(10) }

        val result = IntArray(count)
        var cumulativeSrc = 0L
        var cumulativeDst = 0L
        for (i in 0 until count) {
            cumulativeSrc += durations[i].toLong().coerceAtLeast(10L)
            val desiredDst = if (i == count - 1) {
                safeTarget
            } else {
                ((cumulativeSrc * safeTarget) + currentTotalMs / 2L) / currentTotalMs
            }
            val minRemaining = (count - 1 - i) * 10L
            val clampedDst = if (i == count - 1) {
                safeTarget
            } else {
                desiredDst.coerceIn(cumulativeDst + 10L, safeTarget - minRemaining)
            }
            result[i] = (clampedDst - cumulativeDst).toInt().coerceAtLeast(10)
            cumulativeDst = clampedDst
        }
        return result.toList()
    }

    /**
     * Ajusta in-place los campos de duracion (24-bit LE) de los chunks ANMF de un WebP animado
     * para igualar al milisegundo exacto [targetDurationMs] (la duracion real de bucle del audio),
     * sin recodificar pixeles ni alterar el peso en bytes.
     *
     * Cuando el delta es pequeno y positivo (tipico de priming + padding del encoder AAC-LC),
     * absorbe [leadingPrimingMs] en el primer cuadro y el resto del padding en el ultimo cuadro,
     * manteniendo todos los cuadros intermedios alineados y eliminando la deriva acumulada en bucle.
     */
    fun syncAnimatedWebpDurationBytes(
        webpBytes: ByteArray,
        targetDurationMs: Long,
        leadingPrimingMs: Long = 0L
    ): ByteArray? {
        if (webpBytes.size < 12 ||
            String(webpBytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(webpBytes, 8, 4, Charsets.US_ASCII) != "WEBP"
        ) {
            return null
        }
        if (targetDurationMs <= 0L || targetDurationMs > 9900L) return null

        val durationOffsets = mutableListOf<Int>()
        val durations = mutableListOf<Int>()
        var offset = 12
        while (offset + 8 <= webpBytes.size) {
            val fourCc = String(webpBytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = readUInt32LE(webpBytes, offset + 4)
            if (chunkSize < 0) break
            val paddedSize = chunkSize + (chunkSize and 1)
            if (fourCc == "ANMF" && offset + 8 + 16 <= webpBytes.size) {
                val dOffset = offset + 8 + 12
                val frameDur = readUInt24LE(webpBytes, dOffset).coerceAtLeast(10)
                durationOffsets.add(dOffset)
                durations.add(frameDur)
            }
            val next = offset + 8 + paddedSize
            if (next <= offset || next > webpBytes.size) break
            offset = next
        }

        val count = durations.size
        if (count == 0 || targetDurationMs < count * 10L) return null

        val currentTotalMs = durations.sumOf { it.toLong() }
        val deltaMs = targetDurationMs - currentTotalMs
        if (deltaMs == 0L) return webpBytes.copyOf()

        val newDurations: List<Int> = if (deltaMs in 1L..160L && leadingPrimingMs > 0L) {
            val mutable = durations.toMutableList()
            val leadAdd = minOf(deltaMs, leadingPrimingMs.coerceIn(0L, 60L)).toInt()
            mutable[0] = mutable[0] + leadAdd
            val remaining = (deltaMs - leadAdd).toInt()
            if (remaining <= 60) {
                mutable[count - 1] = mutable[count - 1] + remaining
                mutable
            } else {
                val tailAdd = 40
                mutable[count - 1] = mutable[count - 1] + tailAdd
                scaleDurationsToTarget(mutable, targetDurationMs)
            }
        } else {
            scaleDurationsToTarget(durations, targetDurationMs)
        }

        val patched = webpBytes.copyOf()
        for (i in 0 until count) {
            val dOffset = durationOffsets[i]
            val dur = newDurations[i].coerceAtLeast(10)
            patched[dOffset] = (dur and 0xFF).toByte()
            patched[dOffset + 1] = ((dur shr 8) and 0xFF).toByte()
            patched[dOffset + 2] = ((dur shr 16) and 0xFF).toByte()
        }
        return patched
    }

    fun syncAnimatedWebpDurationMs(
        webpFile: File,
        targetDurationMs: Long,
        leadingPrimingMs: Long = 0L
    ): Boolean {
        if (!webpFile.exists() || webpFile.length() < 12L) return false
        return try {
            val original = webpFile.readBytes()
            val patched = syncAnimatedWebpDurationBytes(original, targetDurationMs, leadingPrimingMs)
                ?: return false
            webpFile.writeBytes(patched)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Obtiene el PTS de presentacion (en microsegundos) del primer cuadro de video mostrado,
     * examinando los primeros paquetes del track de video para tolerar reordenamiento de B-frames.
     */
    fun extractFirstVideoPtsUs(context: Context, sourceUri: Uri): Long {
        val extractor = MediaExtractor()
        var fis: java.io.FileInputStream? = null
        return try {
            val localFile = if (sourceUri.scheme == "file" && sourceUri.path != null) {
                File(sourceUri.path!!)
            } else null
            if (localFile != null && localFile.exists()) {
                fis = java.io.FileInputStream(localFile)
                extractor.setDataSource(fis.fd)
            } else {
                extractor.setDataSource(context, sourceUri, null)
            }
            var videoTrack = -1
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrack = i
                    break
                }
            }
            if (videoTrack < 0) return 0L
            extractor.selectTrack(videoTrack)
            var minPtsUs = Long.MAX_VALUE
            for (step in 0 until 8) {
                val pts = extractor.sampleTime
                if (pts < 0L) break
                if (pts < minPtsUs) minPtsUs = pts
                if (!extractor.advance()) break
            }
            if (minPtsUs == Long.MAX_VALUE) 0L else minPtsUs
        } catch (_: Exception) {
            0L
        } finally {
            try { extractor.release() } catch (_: Exception) {}
            try { fis?.close() } catch (_: Exception) {}
        }
    }

    /**
     * Extrae todos los fotogramas y la cadencia de tiempo de un archivo WebP animado (chunks RIFF / VP8X / ANMF).
     * Reconstruye de forma transparente cada cuadro compuesto con sus metodos de mezcla y descarte.
     */
    fun extractFramesFromAnimatedWebp(bytes: ByteArray): AnimationFrames? {
        if (bytes.size < 12) return null

        val isRiffWebp = bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        if (!isRiffWebp) return null

        var offset = 12
        var canvasWidth = TARGET_SIZE_PX
        var canvasHeight = TARGET_SIZE_PX
        var isAnimated = false

        while (offset + 8 <= bytes.size) {
            val fourCC = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = readUInt32LE(bytes, offset + 4)
            val paddedSize = 8 + chunkSize + (if (chunkSize % 2 != 0) 1 else 0)

            if (offset + 8 + chunkSize > bytes.size) break
            val dataOffset = offset + 8

            if (fourCC == "VP8X" && chunkSize >= 10) {
                val flags = bytes[dataOffset].toInt() and 0xFF
                if ((flags and 0x02) != 0) {
                    isAnimated = true
                }
                canvasWidth = 1 + readUInt24LE(bytes, dataOffset + 4)
                canvasHeight = 1 + readUInt24LE(bytes, dataOffset + 7)
            } else if (fourCC == "ANMF") {
                isAnimated = true
            }

            offset += paddedSize
        }

        if (!isAnimated) return null

        val frames = mutableListOf<Bitmap>()
        val durations = mutableListOf<Int>()

        offset = 12
        var canvasBitmap: Bitmap? = null
        var canvas: Canvas? = null

        while (offset + 8 <= bytes.size) {
            val fourCC = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = readUInt32LE(bytes, offset + 4)
            val paddedSize = 8 + chunkSize + (if (chunkSize % 2 != 0) 1 else 0)

            if (offset + 8 + chunkSize > bytes.size) break
            val dataOffset = offset + 8

            if (fourCC == "ANMF" && chunkSize >= 16) {
                val frameX = readUInt24LE(bytes, dataOffset)
                val frameY = readUInt24LE(bytes, dataOffset + 3)
                val frameW = (1 + readUInt24LE(bytes, dataOffset + 6)).coerceAtLeast(1)
                val frameH = (1 + readUInt24LE(bytes, dataOffset + 9)).coerceAtLeast(1)
                val durationMs = readUInt24LE(bytes, dataOffset + 12).coerceAtLeast(10)
                val flags = bytes[dataOffset + 15].toInt() and 0xFF

                val subchunksOffset = dataOffset + 16
                val subchunksSize = chunkSize - 16

                if (subchunksSize > 0 && subchunksOffset + subchunksSize <= bytes.size) {
                    val decodedFrame = decodeWebpFrameSubchunks(
                        bytes = bytes,
                        subchunksOffset = subchunksOffset,
                        subchunksSize = subchunksSize,
                        frameW = frameW,
                        frameH = frameH
                    )

                    if (decodedFrame != null) {
                        if (canvasBitmap == null) {
                            canvasBitmap = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
                            canvas = Canvas(canvasBitmap)
                        }

                        val blendMethod = (flags and 0x02) shr 1
                        val disposeMethod = (flags and 0x04) shr 2

                        if (blendMethod == 1 && canvas != null) {
                            val clearPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
                            canvas.drawRect(
                                frameX.toFloat(),
                                frameY.toFloat(),
                                (frameX + frameW).toFloat(),
                                (frameY + frameH).toFloat(),
                                clearPaint
                            )
                        }

                        canvas?.drawBitmap(decodedFrame, frameX.toFloat(), frameY.toFloat(), null)
                        decodedFrame.recycle()

                        val composedFrame = canvasBitmap.copy(Bitmap.Config.ARGB_8888, true)
                        frames.add(composedFrame)
                        durations.add(durationMs)

                        if (disposeMethod == 1 && canvas != null) {
                            val clearPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
                            canvas.drawRect(
                                frameX.toFloat(),
                                frameY.toFloat(),
                                (frameX + frameW).toFloat(),
                                (frameY + frameH).toFloat(),
                                clearPaint
                            )
                        }
                    }
                }
            }

            offset += paddedSize
        }

        canvasBitmap?.recycle()

        if (frames.isEmpty()) return null

        val avgDuration = if (durations.isNotEmpty()) durations.average().toInt().coerceIn(20, 220) else 66
        return AnimationFrames(frames, avgDuration, durations)
    }

    private fun decodeWebpFrameSubchunks(
        bytes: ByteArray,
        subchunksOffset: Int,
        subchunksSize: Int,
        frameW: Int,
        frameH: Int
    ): Bitmap? {
        if (subchunksSize < 8) return null

        var hasAlpha = false
        var offset = subchunksOffset
        val endOffset = subchunksOffset + subchunksSize

        while (offset + 8 <= endOffset) {
            val fourCC = String(bytes, offset, 4, Charsets.US_ASCII)
            val cSize = readUInt32LE(bytes, offset + 4)
            if (fourCC == "ALPH") {
                hasAlpha = true
                break
            }
            val paddedSize = 8 + cSize + (if (cSize % 2 != 0) 1 else 0)
            offset += paddedSize
        }

        val firstFourCC = String(bytes, subchunksOffset, 4, Charsets.US_ASCII)
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }

        if (firstFourCC == "VP8L") {
            val out = ByteArrayOutputStream(12 + subchunksSize)
            out.write("RIFF".toByteArray(Charsets.US_ASCII))
            writeUInt32LE(out, 4 + subchunksSize)
            out.write("WEBP".toByteArray(Charsets.US_ASCII))
            out.write(bytes, subchunksOffset, subchunksSize)
            val standalone = out.toByteArray()
            val bmp = BitmapFactory.decodeByteArray(standalone, 0, standalone.size, opts)
            if (bmp != null) return bmp
        }

        if (hasAlpha) {
            val vp8xPayloadSize = 10
            val vp8xTotalChunkSize = 8 + vp8xPayloadSize
            val totalRiffPayload = 4 + vp8xTotalChunkSize + subchunksSize

            val out = ByteArrayOutputStream(8 + totalRiffPayload)
            out.write("RIFF".toByteArray(Charsets.US_ASCII))
            writeUInt32LE(out, totalRiffPayload)
            out.write("WEBP".toByteArray(Charsets.US_ASCII))

            out.write("VP8X".toByteArray(Charsets.US_ASCII))
            writeUInt32LE(out, vp8xPayloadSize)
            out.write(0x10) // Bit 4: Alpha
            out.write(0x00)
            out.write(0x00)
            out.write(0x00)
            writeUInt24LE(out, frameW - 1)
            writeUInt24LE(out, frameH - 1)

            out.write(bytes, subchunksOffset, subchunksSize)

            val standalone = out.toByteArray()
            val bmp = BitmapFactory.decodeByteArray(standalone, 0, standalone.size, opts)
            if (bmp != null) return bmp
        }

        val outSimple = ByteArrayOutputStream(12 + subchunksSize)
        outSimple.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeUInt32LE(outSimple, 4 + subchunksSize)
        outSimple.write("WEBP".toByteArray(Charsets.US_ASCII))
        outSimple.write(bytes, subchunksOffset, subchunksSize)
        val standaloneSimple = outSimple.toByteArray()
        val bmpSimple = BitmapFactory.decodeByteArray(standaloneSimple, 0, standaloneSimple.size, opts)
        if (bmpSimple != null) return bmpSimple

        val vp8xPayloadSize = 10
        val vp8xTotalChunkSize = 8 + vp8xPayloadSize
        val totalRiffPayload = 4 + vp8xTotalChunkSize + subchunksSize

        val outVp8x = ByteArrayOutputStream(8 + totalRiffPayload)
        outVp8x.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeUInt32LE(outVp8x, totalRiffPayload)
        outVp8x.write("WEBP".toByteArray(Charsets.US_ASCII))
        outVp8x.write("VP8X".toByteArray(Charsets.US_ASCII))
        writeUInt32LE(outVp8x, vp8xPayloadSize)
        outVp8x.write(0x00)
        outVp8x.write(0x00)
        outVp8x.write(0x00)
        outVp8x.write(0x00)
        writeUInt24LE(outVp8x, frameW - 1)
        writeUInt24LE(outVp8x, frameH - 1)
        outVp8x.write(bytes, subchunksOffset, subchunksSize)
        val standaloneVp8x = outVp8x.toByteArray()
        return BitmapFactory.decodeByteArray(standaloneVp8x, 0, standaloneVp8x.size, opts)
    }

    private fun isRetrieverValid(retriever: MediaMetadataRetriever): Boolean {
        return try {
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            val durValid = dur?.toLongOrNull()?.let { it > 0 } ?: false
            val wValid = w?.toIntOrNull()?.let { it > 0 } ?: false
            val mimeValid = mime != null && mime.startsWith("video/")
            durValid || wValid || mimeValid || hasVideo == "yes"
        } catch (e: Exception) {
            false
        }
    }

    private fun createInitializedRetriever(
        context: Context,
        uri: Uri,
        localFile: File?
    ): Pair<MediaMetadataRetriever, java.io.Closeable?>? {
        // Estrategia 1: FileDescriptor con offset y longitud exactos via FileInputStream
        // Bypassea problemas de sandbox y permisos en rutas /data/user/0/
        if (localFile != null && localFile.exists()) {
            try {
                val fis = java.io.FileInputStream(localFile)
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(fis.fd, 0L, localFile.length())
                if (isRetrieverValid(retriever)) {
                    DiagnosticLogger.log("WebpEncoder", "createInitializedRetriever: Exito con FileInputStream.fd (len=${localFile.length()})")
                    return Pair(retriever, fis)
                } else {
                    DiagnosticLogger.log("WebpEncoder", "Retriever via fd(offset, len) no reporto metadata valida, probando fd simple")
                    retriever.release()
                    fis.close()
                }
            } catch (e: Exception) {
                DiagnosticLogger.log("WebpEncoder", "setDataSource(fd, 0, len) fallo: ${e.message}")
            }

            // Estrategia 1b: FileDescriptor simple sin offset y longitud
            try {
                val fis = java.io.FileInputStream(localFile)
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(fis.fd)
                if (isRetrieverValid(retriever)) {
                    DiagnosticLogger.log("WebpEncoder", "createInitializedRetriever: Exito con FileInputStream.fd simple")
                    return Pair(retriever, fis)
                } else {
                    DiagnosticLogger.log("WebpEncoder", "Retriever via fd simple no reporto metadata valida, probando siguiente estrategia")
                    retriever.release()
                    fis.close()
                }
            } catch (e: Exception) {
                DiagnosticLogger.log("WebpEncoder", "setDataSource(fd) simple fallo: ${e.message}")
            }

            // Estrategia 2: Ruta absoluta directa del archivo local
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(localFile.absolutePath)
                if (isRetrieverValid(retriever)) {
                    DiagnosticLogger.log("WebpEncoder", "createInitializedRetriever: Exito con absolutePath (${localFile.absolutePath})")
                    return Pair(retriever, null)
                } else {
                    DiagnosticLogger.log("WebpEncoder", "Retriever via absolutePath no reporto metadata valida, probando siguiente estrategia")
                    retriever.release()
                }
            } catch (e: Exception) {
                DiagnosticLogger.log("WebpEncoder", "setDataSource(path) fallo: ${e.message}")
            }
        }

        // Estrategia 3: Context y URI directo (maneja internamente content:// y file://)
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            if (isRetrieverValid(retriever)) {
                DiagnosticLogger.log("WebpEncoder", "createInitializedRetriever: Exito con context + uri ($uri)")
                return Pair(retriever, null)
            } else {
                DiagnosticLogger.log("WebpEncoder", "Retriever via context+uri no reporto metadata valida, probando siguiente estrategia")
                retriever.release()
            }
        } catch (e: Exception) {
            DiagnosticLogger.log("WebpEncoder", "setDataSource(context, uri) fallo: ${e.message}")
        }

        // Estrategia 4: ParcelFileDescriptor via ContentResolver
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            if (pfd != null) {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(pfd.fileDescriptor, 0L, pfd.statSize)
                if (isRetrieverValid(retriever)) {
                    DiagnosticLogger.log("WebpEncoder", "createInitializedRetriever: Exito con ParcelFileDescriptor")
                    return Pair(retriever, pfd)
                } else {
                    retriever.release()
                    pfd.close()
                }
            }
        } catch (e: Exception) {
            DiagnosticLogger.log("WebpEncoder", "setDataSource(pfd) fallo: ${e.message}")
        }

        // Estrategia 5: Fallback si ninguna estrategia paso la validacion estricta, pero se puede intentar extraer
        if (localFile != null && localFile.exists()) {
            try {
                val fis = java.io.FileInputStream(localFile)
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(fis.fd)
                DiagnosticLogger.log("WebpEncoder", "Retriever inicializado en modo fallback via fd simple")
                return Pair(retriever, fis)
            } catch (ignored: Exception) {}

            try {
                val fis = java.io.FileInputStream(localFile)
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(fis.fd, 0L, localFile.length())
                DiagnosticLogger.log("WebpEncoder", "Retriever inicializado en modo fallback via fd con offset")
                return Pair(retriever, fis)
            } catch (ignored: Exception) {}

            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(localFile.absolutePath)
                DiagnosticLogger.log("WebpEncoder", "Retriever inicializado en modo fallback via path")
                return Pair(retriever, null)
            } catch (ignored: Exception) {}
        }

        return null
    }

    /**
     * Decodifica directamente cuadros de video utilizando el framework nativo MediaExtractor + MediaCodec.
     * Esencial para archivos de video como los GIFs de Twitter (MP4s silenciosos de corta duracion),
     * donde la implementacion de MediaMetadataRetriever de ciertos fabricantes falla o devuelve metadatos nulos.
     */
    private fun extractFramesViaMediaCodec(
        context: Context,
        uri: Uri,
        localFile: File?,
        speedConfig: VideoSpeedConfig = VideoSpeedConfig(),
        packMaxDurationMs: Long = MAX_WHATSAPP_DURATION_MS
    ): AnimationFrames? {
        var extractor = MediaExtractor()
        var fis: java.io.FileInputStream? = null
        var codec: MediaCodec? = null
        val decodedBitmaps = mutableListOf<Bitmap>()

        return try {
            DiagnosticLogger.log("WebpEncoder", "Iniciando decodificacion nativa via MediaCodec...")

            var sourceSet = false
            if (localFile != null && localFile.exists()) {
                // Intento 1: FileDescriptor simple
                try {
                    fis = java.io.FileInputStream(localFile)
                    extractor.setDataSource(fis.fd)
                    DiagnosticLogger.log("WebpEncoder", "MediaExtractor(fd) tracks=${extractor.trackCount}")
                    if (extractor.trackCount > 0) sourceSet = true
                } catch (e: Exception) {
                    DiagnosticLogger.log("WebpEncoder", "MediaExtractor(fd) fallo: ${e.message}")
                }

                // Intento 2: FileDescriptor con offset y longitud
                if (!sourceSet) {
                    try {
                        extractor.release()
                        extractor = MediaExtractor()
                        fis?.close()
                        fis = java.io.FileInputStream(localFile)
                        extractor.setDataSource(fis.fd, 0L, localFile.length())
                        DiagnosticLogger.log("WebpEncoder", "MediaExtractor(fd, 0, len) tracks=${extractor.trackCount}")
                        if (extractor.trackCount > 0) sourceSet = true
                    } catch (e: Exception) {
                        DiagnosticLogger.log("WebpEncoder", "MediaExtractor(fd, 0, len) fallo: ${e.message}")
                    }
                }

                // Intento 3: Ruta absoluta directa
                if (!sourceSet) {
                    try {
                        extractor.release()
                        extractor = MediaExtractor()
                        extractor.setDataSource(localFile.absolutePath)
                        DiagnosticLogger.log("WebpEncoder", "MediaExtractor(path) tracks=${extractor.trackCount}")
                        if (extractor.trackCount > 0) sourceSet = true
                    } catch (e: Exception) {
                        DiagnosticLogger.log("WebpEncoder", "MediaExtractor(path) fallo: ${e.message}")
                    }
                }
            }

            // Intento 4: Context y URI
            if (!sourceSet) {
                try {
                    extractor.release()
                    extractor = MediaExtractor()
                    extractor.setDataSource(context, uri, null)
                    DiagnosticLogger.log("WebpEncoder", "MediaExtractor(context, uri) tracks=${extractor.trackCount}")
                } catch (e: Exception) {
                    DiagnosticLogger.log("WebpEncoder", "MediaExtractor(context, uri) fallo: ${e.message}")
                }
            }

            var videoTrack = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val m = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (m.startsWith("video/")) {
                    videoTrack = i
                    videoFormat = f
                    break
                }
            }

            if (videoTrack == -1 || videoFormat == null) {
                DiagnosticLogger.logError("WebpEncoder", "MediaExtractor no encontro pista de video en el archivo (tracks=${extractor.trackCount})")
                return null
            }

            extractor.selectTrack(videoTrack)
            val mime = videoFormat.getString(MediaFormat.KEY_MIME) ?: "video/avc"
            val width = videoFormat.getInteger(MediaFormat.KEY_WIDTH)
            val height = videoFormat.getInteger(MediaFormat.KEY_HEIGHT)
            var durationUs = if (videoFormat.containsKey(MediaFormat.KEY_DURATION)) {
                videoFormat.getLong(MediaFormat.KEY_DURATION)
            } else -1L

            if (durationUs <= 0L) {
                // Intentar recuperar duracion via MediaMetadataRetriever
                try {
                    val retriever = MediaMetadataRetriever()
                    if (localFile != null && localFile.exists()) {
                        retriever.setDataSource(localFile.absolutePath)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                    val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    val durMs = durStr?.toLongOrNull() ?: 0L
                    if (durMs > 0L) {
                        durationUs = durMs * 1000L
                    }
                    retriever.release()
                } catch (ignored: Exception) {}
            }

            // Si la duracion sigue sin detectarse (ej. streams fMP4 / DASH truncados),
            // se asume la duracion maxima oficial de WhatsApp (9.6s) para procesar el clip completo
            if (durationUs <= 0L) {
                durationUs = MAX_WHATSAPP_DURATION_MS * 1000L
            }

            val maxOutMs = speedConfig.effectiveMaxOutputMs(packMaxDurationMs)
            val effectiveSpeedMultiplier = speedConfig.calculateEffectiveMultiplier(durationUs / 1000L, packMaxDurationMs)
            DiagnosticLogger.log("WebpEncoder", "MediaCodec: track encontrado mime=$mime, $width x $height, dur=${durationUs / 1000}ms, speedMultiplier=$effectiveSpeedMultiplier, maxOutMs=$maxOutMs")

            // Duracion efectiva del clip para el sticker: hasta maxOutMs a la velocidad efectiva
            val maxSourceUs = (maxOutMs * 1000L * effectiveSpeedMultiplier).toLong()
            val clipDurationUs = minOf(durationUs, maxSourceUs).coerceAtLeast(400_000L)
            val sourceDurationMs = clipDurationUs / 1000L
            val targetStickerDurationMs = (sourceDurationMs / effectiveSpeedMultiplier).toLong().coerceIn(300L, maxOutMs)

            val targetFps = when {
                targetStickerDurationMs <= 2500L -> 15.0
                targetStickerDurationMs <= 4500L -> 13.5
                targetStickerDurationMs <= 6500L -> 11.5
                else -> 8.5
            }
            val idealFrameCount = ((targetStickerDurationMs * targetFps) / 1000.0).toInt()
            val targetFramesCount = idealFrameCount.coerceIn(16, MAX_STICKER_FRAMES)
            val frameIntervalUs = clipDurationUs / targetFramesCount

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(videoFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var isInputEOS = false
            var isOutputEOS = false
            val timeoutUs = 12_000L
            var consecutiveTimeouts = 0

            var firstPtsUs = -1L
            var lastPtsUs = -1L
            var lastSeenDecodedPtsUs = -1L
            var totalDecodedVideoFrames = 0
            var reachedClipLimit = false
            var nextTargetRelativePtsUs = 0L
            val framePtsUs = mutableListOf<Long>()

            while (!isOutputEOS && decodedBitmaps.size < targetFramesCount) {
                if (!isInputEOS) {
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                isInputEOS = true
                            } else {
                                val sampleTime = extractor.sampleTime
                                codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                if (outIdx >= 0) {
                    consecutiveTimeouts = 0
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        isOutputEOS = true
                    }
                    if (bufferInfo.size > 0) {
                        val currentPtsUs = bufferInfo.presentationTimeUs
                        if (firstPtsUs < 0L) {
                            firstPtsUs = currentPtsUs
                        }
                        val relativePtsUs = currentPtsUs - firstPtsUs

                        if (relativePtsUs >= clipDurationUs) {
                            reachedClipLimit = true
                            isOutputEOS = true
                        } else {
                            lastSeenDecodedPtsUs = currentPtsUs
                            totalDecodedVideoFrames++
                            if (relativePtsUs >= nextTargetRelativePtsUs - 10_000L) {
                                // Este cuadro califica para el muestreo uniforme
                                val image = try {
                                    codec.getOutputImage(outIdx)
                                } catch (e: Exception) {
                                    null
                                }
                                if (image != null) {
                                    try {
                                        val bmp = imageToBitmap(image)
                                        if (bmp != null) {
                                            decodedBitmaps.add(bmp)
                                            framePtsUs.add(currentPtsUs)
                                            lastPtsUs = currentPtsUs
                                            nextTargetRelativePtsUs += frameIntervalUs
                                            if (nextTargetRelativePtsUs <= relativePtsUs) {
                                                nextTargetRelativePtsUs = relativePtsUs + frameIntervalUs
                                            }
                                        }
                                    } finally {
                                        try { image.close() } catch (ignored: Exception) {}
                                    }
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (isInputEOS) {
                        consecutiveTimeouts++
                        if (consecutiveTimeouts > 15) {
                            break
                        }
                    }
                }
            }

            if (decodedBitmaps.isEmpty()) {
                return null
            }

            // Calcular la duracion real completa del clip (incluyendo el intervalo de visualizacion del ultimo cuadro)
            val clipEndSourceUs = when {
                reachedClipLimit || decodedBitmaps.size >= targetFramesCount -> clipDurationUs
                firstPtsUs >= 0L && lastSeenDecodedPtsUs > firstPtsUs -> {
                    val avgSourceStepUs = if (totalDecodedVideoFrames > 1) {
                        (lastSeenDecodedPtsUs - firstPtsUs) / (totalDecodedVideoFrames - 1)
                    } else {
                        frameIntervalUs
                    }
                    val estimatedSampleEndUs = if (framePtsUs.size > 1) {
                        val avgSampleStepUs = (lastPtsUs - firstPtsUs) / (framePtsUs.size - 1)
                        (lastPtsUs - firstPtsUs) + avgSampleStepUs
                    } else {
                        (lastSeenDecodedPtsUs - firstPtsUs) + avgSourceStepUs
                    }
                    val decodedSpanUs = maxOf(
                        (lastSeenDecodedPtsUs - firstPtsUs) + avgSourceStepUs,
                        estimatedSampleEndUs
                    )
                    // Si la metadata del contenedor coincide de cerca con el span decodificado, respetar su fin exacto
                    val metadataSpanUs = minOf(durationUs, clipDurationUs)
                    if (metadataSpanUs >= (lastSeenDecodedPtsUs - firstPtsUs) &&
                        kotlin.math.abs(metadataSpanUs - decodedSpanUs) <= 500_000L
                    ) {
                        metadataSpanUs
                    } else {
                        minOf(decodedSpanUs, clipDurationUs)
                    }
                }
                else -> clipDurationUs
            }.coerceAtLeast(300_000L)

            val actualDecodedDurationMs = kotlin.math.round(clipEndSourceUs / (1000.0 * effectiveSpeedMultiplier))
                .toLong()
                .coerceIn(300L, maxOutMs)

            if (decodedBitmaps.size == 1) {
                val copy = decodedBitmaps[0].copy(Bitmap.Config.ARGB_8888, true)
                if (copy != null) {
                    decodedBitmaps.add(copy)
                    framePtsUs.add(framePtsUs[0] + (clipEndSourceUs / 2L))
                }
            }

            val exactDurationsMs = computeExactFrameDurationsMs(
                framePtsUs = framePtsUs,
                totalOutputDurationMs = actualDecodedDurationMs,
                speedMultiplier = effectiveSpeedMultiplier,
                minFrameMs = 20
            )
            val avgFrameDurationMs = if (exactDurationsMs.isNotEmpty()) {
                kotlin.math.round(exactDurationsMs.average()).toInt().coerceIn(20, 220)
            } else {
                66
            }
            DiagnosticLogger.log("WebpEncoder", "MediaCodec decodifico exitosamente ${decodedBitmaps.size} cuadros exactos (duracionMedia=${avgFrameDurationMs}ms, duracionTotal=${exactDurationsMs.sum()}ms, firstPtsUs=$firstPtsUs)")

            AnimationFrames(
                frames = decodedBitmaps,
                frameDurationMs = avgFrameDurationMs,
                frameDurationsMs = exactDurationsMs,
                firstVideoPtsUs = firstPtsUs.coerceAtLeast(0L)
            )
        } catch (e: Exception) {
            DiagnosticLogger.logError("WebpEncoder", "Fallo decodificacion via MediaCodec: ${e.message}", e)
            null
        } finally {
            try { codec?.stop() } catch (ignored: Exception) {}
            try { codec?.release() } catch (ignored: Exception) {}
            try { extractor.release() } catch (ignored: Exception) {}
            try { fis?.close() } catch (ignored: Exception) {}
        }
    }

    private fun imageToNv21(image: Image): ByteArray {
        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = width * height / 2
        val nv21 = ByteArray(ySize + uvSize)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuffer = yPlane.buffer
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride

        var pos = 0
        if (yPixelStride == 1 && yRowStride == width) {
            yBuffer.get(nv21, 0, ySize)
            pos = ySize
        } else {
            for (row in 0 until height) {
                yBuffer.position(row * yRowStride)
                if (yPixelStride == 1) {
                    yBuffer.get(nv21, pos, width)
                    pos += width
                } else {
                    for (col in 0 until width) {
                        nv21[pos++] = yBuffer.get(row * yRowStride + col * yPixelStride)
                    }
                }
            }
        }

        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val uvHeight = height / 2
        val uvWidth = width / 2

        for (row in 0 until uvHeight) {
            val uRowStart = row * uRowStride
            val vRowStart = row * vRowStride
            for (col in 0 until uvWidth) {
                val vIndex = vRowStart + col * vPixelStride
                val uIndex = uRowStart + col * uPixelStride
                if (vIndex < vBuffer.limit() && uIndex < uBuffer.limit()) {
                    nv21[pos++] = vBuffer.get(vIndex)
                    nv21[pos++] = uBuffer.get(uIndex)
                }
            }
        }

        return nv21
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        return try {
            val nv21 = imageToNv21(image)
            val yuvImage = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
            val out = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 85, out)
            val jpegBytes = out.toByteArray()

            var sampleSize = 1
            while (image.width / (sampleSize * 2) >= TARGET_SIZE_PX || image.height / (sampleSize * 2) >= TARGET_SIZE_PX) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, decodeOptions)
        } catch (e: Exception) {
            DiagnosticLogger.logError("WebpEncoder", "imageToBitmap fallo: ${e.message}", e)
            null
        }
    }
}
